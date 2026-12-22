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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;


import tools.jackson.databind.ObjectMapper;

/**
 * Writes the figures an IT measured to {@code target/verification-results/<item>.json}.
 */
final class VerificationResults {

    private static final ObjectMapper JSON = new ObjectMapper();

    private VerificationResults() {
    }

    /**
     * @param item   the verification item, the file name
     * @param values the measured values (strings, numbers, booleans, {@code null})
     * @param pass   whether the item passed
     * @throws IOException on a write failure
     */
    static void write(String item, Map<String, Object> values, boolean pass) throws IOException {
        var root = JSON.createObjectNode();
        root.put("item", item);
        root.put("os", System.getProperty("os.name"));
        root.put("arch", System.getProperty("os.arch"));
        var valueNode = root.putObject("values");
        for (var entry : values.entrySet()) {
            switch (entry.getValue()) {
                case null -> valueNode.putNull(entry.getKey());
                case Boolean b -> valueNode.put(entry.getKey(), b);
                case Long l -> valueNode.put(entry.getKey(), l);
                case Integer i -> valueNode.put(entry.getKey(), i);
                default -> valueNode.put(entry.getKey(), entry.getValue().toString());
            }
        }
        root.put("pass", pass);
        var json = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        var directory = Files.createDirectories(Path.of("target", "verification-results"));
        Files.writeString(directory.resolve(item + ".json"), json + "\n");
    }
}
