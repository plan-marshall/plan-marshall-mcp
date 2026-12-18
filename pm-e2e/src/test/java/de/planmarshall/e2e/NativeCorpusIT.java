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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipFile;


import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The model verification corpus in the native binary (PM-WORK-6, PM-WATCH-MOD-9): every file of the {@code pm-corpus}
 * JAR the native build of {@code pm-mcp-server} used, and the item schema of {@code pm-core}, is a resource the build
 * embedded in {@code pm-mcpd}, with the size it has in its JAR. The native build writes the list of the embedded
 * resources ({@code embedded-resources.json} beside its native-image source JAR; the native profile of
 * {@code pm-mcp-server} switches it on), and a native image has no directory listing, so this report is what says
 * which files the binary holds. The test is skipped, with its reason, when there is no native build; with the
 * {@code corpus/**} entry removed from {@code quarkus.native.resources.includes} it fails.
 */
@DisplayName("The model verification corpus in the native binary")
class NativeCorpusIT {

    private static final Path SERVER_TARGET = Path.of("").toAbsolutePath().getParent().resolve("pm-mcp-server/target");
    private static final String CORPUS = "corpus/";
    private static final String ITEM_SCHEMA = "de/planmarshall/core/role/corpus/verification-item.schema.json";

    @Test
    @DisplayName("embeds every file of pm-corpus and the item schema of pm-core, with its size")
    void embedsTheCorpusAndItsSchema() throws Exception {
        var sourceJar = nativeSourceJar();
        assumeTrue(sourceJar != null, "no native build of pm-mcp-server: run verify -Pnative first");
        var report = sourceJar.resolve("embedded-resources.json");
        assumeTrue(Files.isRegularFile(report), "the native build wrote no list of its embedded resources");

        var expected = new TreeMap<String, Long>();
        expected.putAll(filesBelow(jar(sourceJar, "pm-corpus"), CORPUS));
        expected.putAll(filesBelow(jar(sourceJar, "pm-core"), ITEM_SCHEMA));
        var embedded = embeddedFiles(report);
        var actual = new TreeMap<String, Long>();
        embedded.forEach((name, size) -> {
            if (name.startsWith(CORPUS) || ITEM_SCHEMA.equals(name)) {
                actual.put(name, size);
            }
        });

        assertFalse(expected.isEmpty(), "the JARs the binary was built from hold the corpus");
        assertEquals(expected, actual, "the binary embeds every file of the corpus and the item schema, and no more");
    }

    private static Path nativeSourceJar() throws IOException {
        if (!Files.isDirectory(SERVER_TARGET)) {
            return null;
        }
        try (var files = Files.list(SERVER_TARGET)) {
            return files.filter(file -> file.getFileName().toString().endsWith("-native-image-source-jar"))
                    .findFirst().orElse(null);
        }
    }

    /** The JAR of the module that the native build put on the class path of the image. */
    private static Path jar(Path sourceJar, String module) throws IOException {
        try (var files = Files.list(sourceJar.resolve("lib"))) {
            return files.filter(file -> file.getFileName().toString().startsWith("de.planmarshall." + module + "-"))
                    .findFirst().orElseThrow(() -> new IOException("the native build holds no JAR of " + module));
        }
    }

    /** The files of the JAR whose path starts with the prefix, by path, with their size; directories are no file. */
    private static Map<String, Long> filesBelow(Path jar, String prefix) throws IOException {
        var files = new TreeMap<String, Long>();
        try (var zip = new ZipFile(jar.toFile())) {
            zip.stream().filter(entry -> !entry.isDirectory() && entry.getName().startsWith(prefix))
                    .forEach(entry -> files.put(entry.getName(), entry.getSize()));
        }
        return files;
    }

    /** The files the native build embedded, by path, with their size. */
    private static Map<String, Long> embeddedFiles(Path report) throws IOException {
        var files = new TreeMap<String, Long>();
        for (var resource : new ObjectMapper().readTree(report.toFile())) {
            if (resource.path("is_directory").asBoolean(false) || resource.path("is_missing").asBoolean(false)
                    || resource.path("entries").isEmpty()) {
                continue;
            }
            files.put(resource.path("name").asText(), resource.path("entries").get(0).path("size").asLong());
        }
        return files;
    }
}
