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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A minimal HTTP/1.1 client over a Unix domain socket for the end-to-end tests: one request per connection
 * ({@code Connection: close}), chunked and fixed-length bodies.
 */
final class UdsHttp {

    private UdsHttp() {
    }

    /**
     * A complete response.
     *
     * @param status  the status code
     * @param headers the headers, names in lower case
     * @param body    the body as UTF-8
     */
    record Response(int status, Map<String, String> headers, String body) {
    }

    /**
     * Sends one request and reads the whole response.
     *
     * @param socket  the socket path
     * @param method  the HTTP method
     * @param path    the request target
     * @param headers additional headers
     * @param body    the body, or {@code null}
     * @return the response
     * @throws IOException if the exchange fails
     */
    static Response request(Path socket, String method, String path, Map<String, String> headers, String body)
            throws IOException {
        try (var channel = SocketChannel.open(UnixDomainSocketAddress.of(socket))) {
            var bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            var request = new StringBuilder(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                    .append("Connection: close\r\n");
            if (!headers.containsKey("Host")) {
                request.append("Host: localhost\r\n");
            }
            headers.forEach((name, value) -> request.append(name).append(": ").append(value).append("\r\n"));
            if (body != null) {
                request.append("Content-Length: ").append(bytes.length).append("\r\n");
            }
            request.append("\r\n");
            var out = Channels.newOutputStream(channel);
            out.write(request.toString().getBytes(StandardCharsets.UTF_8));
            out.write(bytes);
            out.flush();
            var in = Channels.newInputStream(channel);
            var statusLine = line(in);
            var status = Integer.parseInt(statusLine.split(" ")[1]);
            var responseHeaders = new LinkedHashMap<String, String>();
            for (var line = line(in); !line.isEmpty(); line = line(in)) {
                var colon = line.indexOf(':');
                responseHeaders.put(line.substring(0, colon).strip().toLowerCase(Locale.ROOT),
                        line.substring(colon + 1).strip());
            }
            InputStream bodyStream;
            if ("chunked".equalsIgnoreCase(responseHeaders.get("transfer-encoding"))) {
                bodyStream = new Chunked(in);
            } else if (responseHeaders.containsKey("content-length")) {
                bodyStream = new ByteArrayInputStream(
                        in.readNBytes(Integer.parseInt(responseHeaders.get("content-length"))));
            } else {
                bodyStream = in;
            }
            return new Response(status, responseHeaders, new String(bodyStream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static String line(InputStream in) throws IOException {
        var buffer = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != '\n') {
            if (b < 0) {
                throw new EOFException("connection closed in the response head");
            }
            if (b != '\r') {
                buffer.write(b);
            }
        }
        return buffer.toString(StandardCharsets.ISO_8859_1);
    }

    /** Decodes a chunked body, returning bytes as they arrive. */
    private static final class Chunked extends InputStream {

        private final InputStream in;
        private long remaining;
        private boolean done;

        Chunked(InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            var one = new byte[1];
            var n = read(one, 0, 1);
            return n < 0 ? -1 : one[0] & 0xFF;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (done) {
                return -1;
            }
            if (remaining == 0) {
                var size = line(in);
                var semicolon = size.indexOf(';');
                remaining = Long.parseLong((semicolon < 0 ? size : size.substring(0, semicolon)).strip(), 16);
                if (remaining == 0) {
                    done = true;
                    return -1;
                }
            }
            var n = in.read(buffer, offset, (int) Math.min(length, remaining));
            if (n < 0) {
                done = true;
                return -1;
            }
            remaining -= n;
            if (remaining == 0) {
                line(in);
            }
            return n;
        }
    }
}
