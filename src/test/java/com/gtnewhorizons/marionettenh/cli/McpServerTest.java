package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.util.Json;

class McpServerTest {

    @TempDir
    Path dir;

    private McpServer server;

    @BeforeEach
    void start() throws IOException {
        server = new McpServer(dir.toString(), 1000, false, true);
    }

    /** The error a failed tool call carries, parsed, so a reply that isn't JSON fails here. */
    private Map<String, Object> failure(String name, String arguments) {
        Map<String, Object> reply = server.handleLine(
            "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{\"name\":\"" + name
                + "\",\"arguments\":"
                + arguments
                + "}}");
        assertEquals(7L, reply.get("id"));
        Map<String, Object> result = (Map<String, Object>) reply.get("result");
        assertEquals(Boolean.TRUE, result.get("isError"));
        Map<String, Object> content = (Map<String, Object>) ((List<Object>) result.get("content")).get(0);
        return (Map<String, Object>) Json.parse((String) content.get("text"));
    }

    @Test
    void everyFailureIsJsonWithACode() {
        assertEquals("bad_args", failure("scan", "{\"limit\":-5}").get("code"));
        assertEquals("bad_args", failure("scan", "{\"nonsense\":1}").get("code"));
        assertEquals("bad_args", failure("state", "{\"target\":\"client\"}").get("code"));
        assertEquals("unknown_command", failure("no_such_tool", "{}").get("code"));
        assertEquals("not_running", failure("state", "{}").get("code"));
    }

    @Test
    void anArgumentErrorSaysWhatIsAllowed() {
        assertTrue(
            String.valueOf(failure("scan", "{\"limit\":-5}").get("message"))
                .contains("limit must be between"));
    }

    @Test
    void listsEveryCommandOnceWithATarget() {
        Map<String, Object> reply = server.handleLine("{\"id\":1,\"method\":\"tools/list\"}");
        List<Object> tools = (List<Object>) ((Map<String, Object>) reply.get("result")).get("tools");
        Set<Object> names = new HashSet<>();
        for (Object tool : tools) {
            Map<String, Object> row = (Map<String, Object>) tool;
            assertTrue(names.add(row.get("name")), "twice: " + row.get("name"));
            assertFalse(
                String.valueOf(row.get("name"))
                    .contains("-"));
            Map<String, Object> schema = (Map<String, Object>) row.get("inputSchema");
            assertTrue(((Map<String, Object>) schema.get("properties")).containsKey("target"));
        }
        assertEquals(CommandTable.ALL.size(), names.size());
    }

    /** The whole list goes in a model's context before its first call, so it has to stay small. */
    @Test
    void twoSmallToolsUnlessAskedForThemAll() throws IOException {
        server = new McpServer(dir.toString(), 1000, false, false);
        String list = Json.write(server.handleLine("{\"id\":1,\"method\":\"tools/list\"}"));
        assertTrue(list.length() < 5000, list.length() + " characters");
        assertTrue(list.contains("click-slot"));
        assertEquals("not_running", failure("marionette", "{\"command\":\"state\"}").get("code"));
        assertEquals(
            "not_running",
            failure("marionette", "{\"command\":\"wait_for\",\"args\":{\"ticks\":1}}").get("code"));
        assertEquals("bad_args", failure("marionette", "{\"command\":\"scan\",\"args\":{\"nonsense\":1}}").get("code"));
        assertEquals("bad_args", failure("marionette", "{\"command\":\"scan\",\"args\":3}").get("code"));
        assertEquals("unknown_command", failure("marionette", "{\"command\":\"stat\"}").get("code"));
        assertEquals("unknown_command", failure("marionette_help", "{\"topic\":\"nope\"}").get("code"));
        String help = Json.write(
            server.handleLine(
                "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"marionette_help\",\"arguments\":{\"topic\":\"state logs\"}}}"));
        assertTrue(help.contains("marionette state:") && help.contains("marionette logs:"), help);
    }

    @Test
    void notificationsGetNoReplyAndUnknownMethodsAnError() {
        assertNull(server.handleLine("{\"method\":\"notifications/initialized\"}"));
        assertTrue(
            server.handleLine("{\"id\":1,\"method\":\"nope\"}")
                .containsKey("error"));
        assertTrue(
            server.handleLine("not json")
                .containsKey("error"));
        assertTrue(
            server.handleLine("[1]")
                .containsKey("error"));
    }

    @Test
    void mcpListsEveryCommand() {
        List<?> tools = (List<?>) McpServer.toolsList()
            .get("tools");
        assertEquals(CommandTable.ALL.size(), tools.size());
        for (Object tool : tools) {
            String name = (String) ((Map<?, ?>) tool).get("name");
            assertTrue(name.matches("[a-z0-9_]+"), name);
            assertNotNull(((Map<?, ?>) tool).get("inputSchema"));
        }
    }

    @Test
    void mcpSpeaksJsonRpc() throws Exception {
        McpServer server = new McpServer("does-not-exist", 100, false, false);
        Map<String, Object> init = server
            .handleLine("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        assertNotNull(((Map<?, ?>) init.get("result")).get("protocolVersion"));
        assertNull(server.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        Map<String, Object> unknown = server.handleLine("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"nope\"}");
        assertNotNull(unknown.get("error"));
        Map<String, Object> call = server.handleLine(
            "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"state\",\"arguments\":{}}}");
        Map<?, ?> result = (Map<?, ?>) call.get("result");
        assertEquals(Boolean.TRUE, result.get("isError"), Json.write(call));
    }
}
