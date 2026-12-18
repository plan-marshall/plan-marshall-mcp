/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.mcp.server.corpus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import de.planmarshall.core.role.corpus.CorpusValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The corpus the release ships (PM-WORK-6): {@code pm-corpus} of {@code pm-mcp-core} is on the class path below
 * {@code corpus/}, every item of it is valid, and it holds no source manifest, overlay or attribution of a public set,
 * so that no public dataset reaches an operator's machine with the release.
 */
// This class carries no datum of its own: the packaged corpus is the only input.
@DisplayName("The packaged model verification corpus")
class PackagedCorpusTest {

    private static final String CORPUS = "corpus";
    /** A context file every corpus holds, which marks the root of the packaged corpus. */
    private static final String MARKER = CORPUS + "/context/grading/judge.md";

    /** Runs the action on the root of the packaged corpus, whether the class path holds a directory or a JAR. */
    private static <T> T onCorpus(CorpusAction<T> action) throws IOException, URISyntaxException {
        var marker = PackagedCorpusTest.class.getClassLoader().getResource(MARKER);
        assertNotNull(marker, "the corpus is packaged below corpus/");
        var uri = marker.toURI();
        if ("jar".equals(uri.getScheme())) {
            var jar = URI.create(uri.toString().substring(0, uri.toString().indexOf("!/")));
            try (FileSystem fs = FileSystems.newFileSystem(jar, Map.of())) {
                return action.run(fs.getPath(CORPUS));
            }
        }
        // <classes>/corpus/context/grading/judge.md: three levels below the corpus root
        return action.run(Path.of(uri).getParent().getParent());
    }

    @Test
    @DisplayName("every packaged item is valid")
    void everyPackagedItemIsValid() throws Exception {
        var violations = onCorpus(root -> new CorpusValidator(root).validate());

        assertEquals(List.of(), violations, "the packaged corpus reports no violation");
    }

    @Test
    @DisplayName("the packaged corpus holds items")
    void packagedCorpusHoldsItems() throws Exception {
        var items = onCorpus(root -> {
            try (Stream<Path> files = Files.walk(root)) {
                return files.filter(file -> file.toString().endsWith(".json"))
                        .filter(file -> !root.relativize(file).startsWith("context")).count();
            }
        });

        assertFalse(items == 0, "the validation above is not vacuous");
    }

    @Test
    @DisplayName("the item schema is the resource of pm-core, not a file of the corpus")
    void itemSchemaIsNotPackagedWithTheCorpus() {
        var loader = PackagedCorpusTest.class.getClassLoader();

        assertNull(loader.getResource(CORPUS + "/schema"), "the corpus holds no schema directory");
        assertNotNull(CorpusValidator.class.getResource("verification-item.schema.json"),
                "pm-core carries the item schema");
    }

    @Test
    @DisplayName("no file of a public set is packaged")
    void noPublicSetIsPackaged() throws Exception {
        var found = onCorpus(root -> {
            try (Stream<Path> files = Files.walk(root)) {
                return files.map(file -> file.getFileName().toString())
                        .filter(name -> "manifest.json".equals(name) || "overlay.json".equals(name)
                                || "ATTRIBUTION.md".equals(name) || "sources".equals(name))
                        .toList();
            }
        });

        assertEquals(List.of(), found, "the packaged corpus holds no manifest, overlay or attribution");
    }

    /** One read of the packaged corpus. */
    @FunctionalInterface
    private interface CorpusAction<T> {

        T run(Path corpusRoot) throws IOException;
    }
}
