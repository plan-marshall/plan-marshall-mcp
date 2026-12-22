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

import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The sessionless harness form (MCP {@code 2026-07-28}, as Claude Code and Antigravity send it) sent directly to
 * the staged daemon's Unix socket: {@code server/discover}, {@code tools/list} and {@code tools/call hello}, each
 * request carrying the protocol data in {@code params._meta} and no session (plan-marshall-documentation:
 * doc/specification/runtime-model/01-processes-and-transport.adoc, Harness Protocol Forms at the Runtime). The
 * runtime's transport refuses a sessionless request without its protocol headers, so this proves the runtime
 * accepts the self-describing form without a session. Writes
 * {@code target/verification-results/e2e-sessionless-mcp-<mode>.json}.
 */
@DisplayName("Sessionless harness form over the Unix socket")
class SessionlessMcpIT {

    @ParameterizedTest(name = "{0}")
    @EnumSource(ReleaseLayout.Mode.class)
    @DisplayName("discovers, lists the tools and calls hello without an initialize")
    void shouldServeSessionlessHarness(ReleaseLayout.Mode mode) throws Exception {
        try (var layout = ReleaseLayout.stage(mode)) {
            var start = layout.operator("runtime", "start");
            assertEquals(0, start.exit(), start.stderr() + layout.daemonLog());
            var token = Files.readString(layout.base().resolve("run/runtime.token")).strip();
            var values = new LinkedHashMap<String, Object>();
            values.put("mode", mode.label());

            var discoverResponse = UdsMcp.post(layout.socket(), token,
                    UdsMcp.stateless(1, "server/discover", null, null), null);
            assertEquals(200, discoverResponse.status(), discoverResponse.body());
            var discover = UdsMcp.result(discoverResponse.body());

            var listResponse = UdsMcp.post(layout.socket(), token,
                    UdsMcp.stateless(2, "tools/list", null, null), null);
            assertEquals(200, listResponse.status(), listResponse.body());
            var list = UdsMcp.result(listResponse.body());

            var callResponse = UdsMcp.post(layout.socket(), token,
                    UdsMcp.stateless(3, "tools/call", "hello", UdsMcp.object().put("name", "Sessionless")), null);
            assertEquals(200, callResponse.status(), callResponse.body());
            var call = UdsMcp.result(callResponse.body());

            assertEquals("plan-marshall-mcp", discover.path("result").path("_meta")
                    .path("io.modelcontextprotocol/serverInfo").path("name").asString(), discover.toString());
            var tools = new TreeSet<String>();
            list.path("result").path("tools").forEach(tool -> tools.add(tool.path("name").asString()));
            assertTrue(tools.contains("hello"), list.toString());
            assertEquals("Hello, Sessionless!",
                    call.path("result").path("content").path(0).path("text").asString(), call.toString());
            values.put("tools_listed", tools.size());
            VerificationResults.write("e2e-sessionless-mcp-" + mode.label(), values, true);
        }
    }
}
