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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The relay's contract on the staged client binaries: {@code pm-mcp serve} opens only for workers, and refuses a
 * missing {@code --job}, a missing socket or missing job credentials before connecting to the runtime. Writes
 * {@code target/verification-results/relay-contract-<mode>.json}.
 */
@DisplayName("Relay contract: pm-mcp serve open only for workers")
class RelayContractIT {

    @ParameterizedTest(name = "{0}")
    @EnumSource(ReleaseLayout.Mode.class)
    @DisplayName("refuses a host session start without a worker job")
    void shouldRefuseNonWorkerStart(ReleaseLayout.Mode mode) throws Exception {
        try (var layout = ReleaseLayout.stage(mode)) {
            var values = new LinkedHashMap<String, Object>();
            values.put("mode", mode.label());

            var withoutJob = run(layout, layout.environment(), "serve");
            assertEquals(2, withoutJob.exit, withoutJob.stderr);
            assertTrue(withoutJob.stderr.contains("serve requires --job"), withoutJob.stderr);

            var environment = layout.environment();
            environment.put("PM_MCP_JOB_TOKEN", ReleaseLayout.JOB_TOKEN);
            environment.put("PM_MCP_JOB_ID", ReleaseLayout.JOB_ID);
            var withoutSocket = run(layout, environment, "serve", "--job");
            assertEquals(2, withoutSocket.exit, withoutSocket.stderr);
            assertTrue(withoutSocket.stderr.contains("--job needs --socket"), withoutSocket.stderr);

            values.put("without_job_refused", true);
            values.put("without_socket_refused", true);
            VerificationResults.write("relay-contract-" + mode.label(), values, true);
        }
    }

    private record Completed(int exit, String stdout, String stderr) {
    }

    private static Completed run(ReleaseLayout layout, Map<String, String> environment, String... arguments)
            throws IOException, InterruptedException {
        var builder = new ProcessBuilder(layout.command("pm-mcp", arguments)).directory(layout.home().toFile());
        builder.environment().clear();
        builder.environment().putAll(environment);
        var process = builder.start();
        process.getOutputStream().close();
        var stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        var stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(ReleaseLayout.WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new IOException("pm-mcp " + List.of(arguments) + " did not finish within " + ReleaseLayout.WAIT);
        }
        return new Completed(process.exitValue(), stdout, stderr);
    }
}
