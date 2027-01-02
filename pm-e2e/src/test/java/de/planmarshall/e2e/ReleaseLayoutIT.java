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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The release layout end to end: {@code pm-operator runtime start} brings {@code pm-mcpd} up on demand,
 * {@code pm-operator status --json} reports it, a session-opening MCP round trip over the runtime's Unix socket
 * (initialize, tools/list, tools/call {@code hello}) answers correctly, {@code pm-operator runtime stop} is refused
 * without an interactive terminal (an operator act), and the daemon stops on its termination signal. Writes
 * {@code target/verification-results/e2e-release-layout-<mode>.json}.
 */
@DisplayName("Release layout: operator and daemon")
class ReleaseLayoutIT {

    private static final Duration WAIT = Duration.ofSeconds(30);
    /** The result line of {@code pm-operator runtime start}: the runtime runs, in which version and since when. */
    private static final Pattern RUNNING = Pattern.compile("^\u2713 Runtime pm-mcpd \\S+ running since \\S",
            Pattern.MULTILINE);
    /** The exit code of an operator act refused by the operator checks of pm-operator. */
    private static final int OPERATOR_CHECKS_REFUSED = 4;
    private static final Set<String> CORE_TOOLS = Set.of("pm_state", "pm_do", "pm_wait", "pm_plans", "pm_epics",
            "pm_build", "pm_lsp", "pm_skills", "pm_skill", "pm_skill_file");

    @ParameterizedTest(name = "{0}")
    @EnumSource(ReleaseLayout.Mode.class)
    @DisplayName("starts on demand, reports status, serves MCP over the socket, and stops")
    void shouldRunReleaseLayout(ReleaseLayout.Mode mode) throws Exception {
        try (var layout = ReleaseLayout.stage(mode)) {
            var values = new LinkedHashMap<String, Object>();
            values.put("mode", mode.label());
            values.put("home_from", mode == ReleaseLayout.Mode.JVM ? "PM_MCP_HOME" : "executable");
            values.put("transport_library_staged", layout.transportLibrary() != null);

            var before = layout.operator("status", "--json");
            assertEquals(0, before.exit(), before.stderr());
            assertFalse(ReleaseLayout.json(before).path("running").asBoolean(true), before.stdout());

            var start = layout.operator("runtime", "start");
            assertEquals(0, start.exit(), start.stderr() + layout.daemonLog());
            assertTrue(RUNNING.matcher(start.stdout()).find(), start.stdout());
            values.put("runtime_start_ms", start.millis());

            var status = layout.operator("status", "--json");
            assertEquals(0, status.exit(), status.stderr());
            var json = ReleaseLayout.json(status);
            var pid = layout.runtimePid().orElseThrow();
            assertEquals(pid, json.path("pid").asLong(), status.stdout());
            assertEquals("unix", json.path("listener").asString(), status.stdout());
            assertEquals(layout.socket().toString(), json.path("socket_path").asString(), status.stdout());
            assertFalse(json.path("version").asString().isBlank(), status.stdout());
            assertFalse(json.path("web").path("enabled").asBoolean(true), status.stdout());
            values.put("status_ms", status.millis());
            values.put("daemon_pid", pid);

            var token = Files.readString(layout.base().resolve("run/runtime.token")).strip();
            var t0 = System.nanoTime();
            var initResponse = UdsMcp.post(layout.socket(), token,
                    UdsMcp.initialize(1, UdsMcp.SESSION_PROTOCOL, "e2e"), null);
            var initialize = UdsMcp.result(initResponse.body());
            var t1 = System.nanoTime();
            assertEquals(200, initResponse.status(), initResponse.body());
            var listResponse = UdsMcp.post(layout.socket(), token, UdsMcp.message(2, "tools/list"),
                    UdsMcp.SESSION_PROTOCOL);
            var list = UdsMcp.result(listResponse.body());
            var t2 = System.nanoTime();
            assertEquals(200, listResponse.status(), listResponse.body());
            var callResponse = UdsMcp.post(layout.socket(), token,
                    UdsMcp.call(3, "hello", UdsMcp.object().put("name", "Release")), UdsMcp.SESSION_PROTOCOL);
            var call = UdsMcp.result(callResponse.body());
            var t3 = System.nanoTime();
            assertEquals(200, callResponse.status(), callResponse.body());

            assertEquals("plan-marshall-mcp", initialize.path("result").path("serverInfo").path("name").asString(),
                    initialize.toString());
            var tools = new TreeSet<String>();
            list.path("result").path("tools").forEach(tool -> tools.add(tool.path("name").asString()));
            assertTrue(tools.contains("hello"), tools.toString());
            assertTrue(tools.containsAll(CORE_TOOLS), tools.toString());
            assertEquals("Hello, Release!", call.path("result").path("content").path(0).path("text").asString(),
                    call.toString());
            values.put("mcp_initialize_ms", (t1 - t0) / 1_000_000);
            values.put("mcp_tools_list_ms", (t2 - t1) / 1_000_000);
            values.put("mcp_hello_call_ms", (t3 - t2) / 1_000_000);
            values.put("tools_listed", tools.size());

            // runtime stop is an operator act: without an interactive terminal it is refused, and the daemon
            // is stopped by its termination signal instead
            var stop = layout.operator("runtime", "stop");
            assertEquals(OPERATOR_CHECKS_REFUSED, stop.exit(), stop.stdout() + stop.stderr());
            assertTrue(stop.stderr().contains("not attached to an interactive terminal"), stop.stderr());
            values.put("stop_refused_without_terminal", true);
            var stopStart = System.nanoTime();
            assertTrue(ProcessHandle.of(pid).map(ProcessHandle::destroy).orElse(false), "daemon " + pid + " gone");
            assertTrue(ReleaseLayout.awaitGone(pid, WAIT), "daemon " + pid + " still running");
            values.put("stop_to_exit_ms", (System.nanoTime() - stopStart) / 1_000_000);
            var after = layout.operator("status", "--json");
            assertFalse(ReleaseLayout.json(after).path("running").asBoolean(true), after.stdout());
            values.put("socket_removed", !Files.exists(layout.socket()));
            VerificationResults.write("e2e-release-layout-" + mode.label(), values, true);
        }
    }
}
