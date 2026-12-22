/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.TreeSet;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The sessionless harness form (MCP {@code 2026-07-28}, as Claude Code and Antigravity send it) through
 * {@code pm-mcp serve --client neutral} in front of the staged daemon: {@code server/discover}, {@code tools/list}
 * and {@code tools/call hello}, each request carrying the protocol data in {@code params._meta} and no session
 * (plan-marshall-documentation: doc/specification/runtime-model/01-processes-and-transport.adoc, Harness Protocol
 * Forms at the Runtime). The runtime's transport refuses a sessionless request without its protocol headers, so
 * this proves the relay derives them from each message. Writes
 * {@code target/verification-results/e2e-sessionless-relay-<mode>.json}.
 */
@DisplayName("Sessionless harness form through the relay")
class SessionlessRelayIT {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final String META = "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\","
            + "\"io.modelcontextprotocol/clientInfo\":{\"name\":\"e2e\",\"version\":\"1\"},"
            + "\"io.modelcontextprotocol/clientCapabilities\":{}}";

    @ParameterizedTest(name = "{0}")
    @EnumSource(ReleaseLayout.Mode.class)
    @DisplayName("discovers, lists the tools and calls hello without an initialize")
    void shouldServeSessionlessHarness(ReleaseLayout.Mode mode, @TempDir Path workspace) throws Exception {
        try (var layout = ReleaseLayout.stage(mode)) {
            var start = layout.operator("runtime", "start");
            assertEquals(0, start.exit(), start.stderr() + layout.daemonLog());
            var values = new LinkedHashMap<String, Object>();
            values.put("mode", mode.label());

            try (var relay = StdioPeer.start(layout.command("pm-mcp", "serve", "--client", "neutral"),
                         layout.environment(), workspace)) {
                relay.send("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"server/discover\",\"params\":{" + META + "}}");
                var discover = relay.response(1, WAIT);
                relay.send("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{" + META + "}}");
                var list = relay.response(2, WAIT);
                relay.send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"hello\","
                        + "\"arguments\":{\"name\":\"Sessionless\"}," + META + "}}");
                var call = relay.response(3, WAIT);

                assertEquals("plan-marshall-mcp", discover.path("result").path("_meta")
                        .path("io.modelcontextprotocol/serverInfo").path("name").asString(), discover.toString());
                var tools = new TreeSet<String>();
                list.path("result").path("tools").forEach(tool -> tools.add(tool.path("name").asString()));
                assertTrue(tools.contains("hello"), list.toString());
                assertEquals("Hello, Sessionless!", call.path("result").path("content").path(0).path("text").asString(),
                        call.toString());
                assertEquals(0, relay.closeAndWait(WAIT), relay.stderr().toString());
                values.put("tools_listed", tools.size());
            }
            VerificationResults.write("e2e-sessionless-relay-" + mode.label(), values, true);
        }
    }
}
