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
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The MCP-over-Unix-socket requests of the end-to-end tests, sent directly to the runtime's {@code /mcp} endpoint
 * with its runtime token, as the harness protocol forms specify.
 */
final class UdsMcp {

    static final String SESSION_PROTOCOL = "2025-11-25";
    static final String STATELESS_PROTOCOL = "2026-07-28";

    private static final ObjectMapper JSON = new ObjectMapper();

    private UdsMcp() {
    }

    /**
     * @return a fresh JSON object node
     */
    static ObjectNode object() {
        return JSON.createObjectNode();
    }

    /**
     * @param id     the JSON-RPC id
     * @param method the JSON-RPC method
     * @return a message with empty params
     */
    static ObjectNode message(int id, String method) {
        var message = object();
        message.put("jsonrpc", "2.0");
        message.put("id", id);
        message.put("method", method);
        message.set("params", object());
        return message;
    }

    /**
     * @param id              the JSON-RPC id
     * @param protocolVersion the protocol version
     * @param clientName      the client name
     * @return a session-opening {@code initialize} message
     */
    static ObjectNode initialize(int id, String protocolVersion, String clientName) {
        var message = message(id, "initialize");
        var params = (ObjectNode) message.get("params");
        params.put("protocolVersion", protocolVersion);
        params.set("capabilities", object());
        params.set("clientInfo", object().put("name", clientName).put("version", "1"));
        return message;
    }

    /**
     * @param id        the JSON-RPC id
     * @param tool      the tool name
     * @param arguments the tool arguments
     * @return a {@code tools/call} message
     */
    static ObjectNode call(int id, String tool, ObjectNode arguments) {
        var message = message(id, "tools/call");
        var params = (ObjectNode) message.get("params");
        params.put("name", tool);
        params.set("arguments", arguments);
        return message;
    }

    /**
     * @param id     the JSON-RPC id
     * @param method the JSON-RPC method
     * @param name   the tool name, or {@code null}
     * @param args   the tool arguments, or {@code null}
     * @return a sessionless ({@value #STATELESS_PROTOCOL}) message carrying the protocol data in {@code params._meta}
     */
    static ObjectNode stateless(int id, String method, String name, ObjectNode args) {
        var message = message(id, method);
        var params = (ObjectNode) message.get("params");
        if (name != null) {
            params.put("name", name);
        }
        if (args != null) {
            params.set("arguments", args);
        }
        var meta = object();
        meta.put("io.modelcontextprotocol/protocolVersion", STATELESS_PROTOCOL);
        meta.set("io.modelcontextprotocol/clientCapabilities", object());
        meta.set("io.modelcontextprotocol/clientInfo", object().put("name", "e2e").put("version", "1"));
        params.set("_meta", meta);
        return message;
    }

    /**
     * Sends one MCP message to the runtime's {@code /mcp} endpoint over its Unix socket.
     *
     * @param socket          the runtime socket
     * @param token           the runtime token
     * @param message         the JSON-RPC message
     * @param protocolVersion the session protocol version to send as {@code MCP-Protocol-Version}, or {@code null}
     * @return the HTTP response
     * @throws IOException on a transport failure
     */
    static UdsHttp.Response post(Path socket, String token, ObjectNode message, String protocolVersion)
            throws IOException {
        var headers = new HashMap<String, String>();
        headers.put("Authorization", "Bearer " + token);
        headers.put("Accept", "application/json, text/event-stream");
        headers.put("Content-Type", "application/json");
        headers.put("Mcp-Method", message.path("method").asString());
        var params = message.path("params");
        if (params.has("name")) {
            headers.put("Mcp-Name", params.path("name").asString());
        }
        if (params.path("_meta").has("io.modelcontextprotocol/protocolVersion")) {
            headers.put("MCP-Protocol-Version", STATELESS_PROTOCOL);
        } else if (protocolVersion != null) {
            headers.put("MCP-Protocol-Version", protocolVersion);
        }
        return UdsHttp.request(socket, "POST", "/mcp", headers, JSON.writeValueAsString(message));
    }

    /**
     * Extracts the JSON-RPC response from a plain JSON or an SSE body: the last {@code data:} line carrying an id.
     *
     * @param body the response body
     * @return the response message
     */
    static JsonNode result(String body) {
        if (body.stripLeading().startsWith("{")) {
            return JSON.readTree(body);
        }
        JsonNode last = null;
        for (var line : body.split("\n")) {
            if (!line.startsWith("data:")) {
                continue;
            }
            var text = line.substring(5).strip();
            if (text.isEmpty()) {
                continue;
            }
            try {
                var message = JSON.readTree(text);
                if (message.has("id")) {
                    last = message;
                }
            } catch (JacksonException _) {
                // an SSE event that is not JSON-RPC is not the response
            }
        }
        if (last == null) {
            throw new IllegalStateException("no JSON-RPC response in body: " + body);
        }
        return last;
    }
}
