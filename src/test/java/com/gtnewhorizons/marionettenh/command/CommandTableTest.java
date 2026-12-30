package com.gtnewhorizons.marionettenh.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.client.command.GameCommands;
import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.common.ServerRuntime;

class CommandTableTest {

    private static File projectFile(String relative) {
        for (File dir = new File("").getAbsoluteFile(); dir != null; dir = dir.getParentFile()) {
            File candidate = new File(dir, relative);
            if (candidate.isFile()) return candidate;
        }
        throw new AssertionError("could not find " + relative + " above " + new File("").getAbsolutePath());
    }

    /** Two rows for one name each parse it their own way and the docs show both. */
    @Test
    void noCommandHasTheSameArgumentTwice() {
        for (CommandSpec spec : CommandTable.ALL) {
            Set<String> seen = new HashSet<>();
            for (ArgSpec arg : spec.args) assertTrue(seen.add(arg.name), spec.name + " has --" + arg.name + " twice");
        }
    }

    @Test
    void cursorsAndSeedsCanBeAnyLong() {
        assertEquals(
            1L << 40,
            CommandTable.get("logs")
                .arg("cursor")
                .coerce(1L << 40));
        assertEquals(
            1L << 40,
            CommandTable.get("events")
                .arg("since")
                .coerce(1L << 40));
        assertEquals(
            Long.MIN_VALUE,
            CommandTable.get("world")
                .arg("seed")
                .coerce(Long.MIN_VALUE));
    }

    @Test
    void generatedDocsAreUpToDate() throws Exception {
        String onDisk = new String(Files.readAllBytes(projectFile("docs/commands.md").toPath()), StandardCharsets.UTF_8)
            .replace("\r\n", "\n");
        assertEquals(Docs.markdown(), onDisk, "docs/commands.md is stale, run gradlew generateDocs");
    }

    @Test
    void everyGameCommandHasAHandlerAndNoHandlerIsOrphaned() {
        Set<String> expected = new HashSet<>();
        for (CommandSpec spec : CommandTable.ALL) {
            if (!spec.socketThread && !spec.cliOnly) expected.add(spec.name);
        }
        assertEquals(
            expected,
            new GameCommands(null).handlers()
                .keySet());
    }

    /** A renamed command would leave its example reply behind, shown nowhere. */
    @Test
    void everyExampleReplyIsAnOkReplyOfARealCommand() throws Exception {
        java.io.File[] files = projectFile("src/main/resources/assets/marionettenh/replies/state.json").getParentFile()
            .listFiles();
        assertTrue(files != null && files.length > 0);
        for (java.io.File file : files) {
            CommandSpec spec = CommandTable.get(
                file.getName()
                    .replace(".json", ""));
            assertTrue(spec != null, file.getName());
            Object reply = com.gtnewhorizons.marionettenh.util.Json.parse(Docs.reply(spec));
            assertEquals(Boolean.TRUE, ((Map<?, ?>) reply).get("ok"), file.getName());
        }
    }

    @Test
    void theIndexTakesTheFirstSentence() {
        assertEquals("Reads 1.7.10 worlds.", Docs.firstSentence("Reads 1.7.10 worlds. And more."));
        assertEquals("No full stop", Docs.firstSentence("No full stop"));
        String start = "List every game with Marionette in it running on this machine";
        assertEquals(
            start + ".",
            Docs.oneLine(start + ", whichever session, project or folder it belongs to and whoever started it."));
    }

    @Test
    void everyCommandIsDocumented() {
        for (CommandSpec spec : CommandTable.ALL) {
            assertFalse(spec.summary.isEmpty(), spec.name);
            assertFalse(spec.returns.isEmpty(), spec.name + " does not say what it returns");
        }
    }

    @Test
    void argsAreCoercedAndDefaulted() {
        CommandSpec spec = CommandTable.get("click-slot");
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("slot", "9");
        Map<String, Object> args = spec.validate(raw);
        assertEquals(9L, args.get("slot"));
        assertEquals("left", args.get("button"));
        assertEquals(Boolean.FALSE, args.get("shift"));
    }

    @Test
    void badArgsAreRejected() {
        CommandSpec spec = CommandTable.get("click-slot");
        assertThrows(ArgException.class, () -> spec.validate(new LinkedHashMap<>()));
        Map<String, Object> notNumber = new LinkedHashMap<>();
        notNumber.put("slot", "nine");
        assertThrows(ArgException.class, () -> spec.validate(notNumber));
        Map<String, Object> unknown = new LinkedHashMap<>();
        unknown.put("slot", 1L);
        unknown.put("nope", 1L);
        assertThrows(ArgException.class, () -> spec.validate(unknown));
        Map<String, Object> badChoice = new LinkedHashMap<>();
        badChoice.put("slot", 1L);
        badChoice.put("button", "side");
        assertThrows(ArgException.class, () -> spec.validate(badChoice));
    }

    @Test
    void oneOfIsEnforced() {
        CommandSpec spec = CommandTable.get("wait-for");
        assertThrows(ArgException.class, () -> spec.validate(new LinkedHashMap<>()));
        Map<String, Object> both = new LinkedHashMap<>();
        both.put("screen", "none");
        both.put("ticks", 1L);
        assertThrows(ArgException.class, () -> spec.validate(both));
    }

    @Test
    void schemaComesFromTheTable() {
        Map<String, Object> schema = CommandTable.get("click-slot")
            .inputSchema();
        assertNotNull(((Map<?, ?>) schema.get("properties")).get("slot"));
        assertTrue(
            schema.get("required")
                .toString()
                .contains("slot"));
    }

    @Test
    void anUnknownArgumentListsTheRealOnes() {
        String items = CommandTable.get("items")
            .unknownArgument("query");
        assertTrue(items.startsWith("unknown argument --query for items"), items);
        assertTrue(items.contains("--search"), items);
        String key = CommandTable.get("key")
            .unknownArgument("ticks");
        assertTrue(key.contains("did you mean --hold-ticks?"), key);
        assertEquals(
            "--dir goes before the command: marionette --dir <game folder> link-scan",
            CommandTable.get("link-scan")
                .unknownArgument("dir"));
        assertEquals(
            "unknown argument --x for hello, which takes none",
            CommandTable.get("hello")
                .unknownArgument("x"));
    }

    @Test
    void theDedicatedFlagsMatchWhatADedicatedServerAnswers() {
        Set<String> expected = new HashSet<>();
        for (CommandSpec spec : CommandTable.ALL) {
            if (spec.onDedicated && !spec.socketThread) expected.add(spec.name);
        }
        assertEquals(
            expected,
            new ServerRuntime(new File(".")).handlers()
                .keySet());
    }

    @Test
    void cliOnlyCommandsAreNeverGameHandlers() {
        assertTrue(CommandTable.get("launch").cliOnly);
        assertTrue(CommandTable.get("stop").cliOnly);
        assertFalse(CommandTable.get("launch").onDedicated);
    }

    @Test
    void theNewCommandsWorkOnADedicatedServer() {
        for (String name : new String[] { "redstone", "inv", "inv-set", "watch", "snapshot", "restore" }) {
            assertTrue(CommandTable.get(name).onDedicated, name);
        }
    }

    @Test
    void worldLeaveHasItsOwnTimeout() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("leave", Boolean.TRUE);
        Map<String, Object> args = CommandTable.get("world")
            .validate(raw);
        assertTrue(CommandTable.ownWaitMs(args) >= 120_000, "leave waits up to two minutes, past the 30s default");
    }
}
