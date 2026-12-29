package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

class MainTest {

    @Test
    void ownWaitNeverOverflowsADeadline() {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("timeout", 1e300);
        long wait = CommandTable.ownWaitMs(args);
        assertTrue(System.currentTimeMillis() + wait + 15_000 > System.currentTimeMillis());
    }

    @Test
    void helpAsAFlagIsTheSameAsTheHelpCommand() throws Exception {
        assertEquals(printed("help"), printed("--help"));
        assertEquals(printed("help", "wait-for"), printed("wait-for", "--help"));
        assertEquals(printed("help", "wait-for"), printed("wait-for", "-h"));
    }

    @Test
    void theIndexIsShortAndHasEveryCommand() throws Exception {
        String index = printed("help");
        assertTrue(index.length() < 3000, index.length() + " characters");
        for (com.gtnewhorizons.marionettenh.command.CommandSpec spec : com.gtnewhorizons.marionettenh.command.CommandTable.ALL)
            assertTrue(index.contains(spec.name), spec.name);
        assertTrue(printed("help", "gregtech").contains("gt-machine: "));
        assertTrue(printed("help", "all").contains("gt-machine: "));
        assertTrue(printed("help", "options").contains("--fields"));
        assertEquals(printed("help", "options"), printed("help", "session"));
        // Both a command and a group
        assertTrue(printed("help", "profile").contains("Profile:"));
        assertEquals(printed("help", "give") + "\n" + printed("help", "use"), printed("help", "give", "use"));
    }

    private static String printed(String... args) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(0, new Main(new PrintStream(bytes, true, "UTF-8")).run(new ArrayList<>(Arrays.asList(args))));
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    void badGlobalSecondsAreAJsonFailureNotAStackTrace() throws Exception {
        for (String flag : new String[] { "--timeout", "--stall" }) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            int code = new Main(new PrintStream(bytes, true, "UTF-8"))
                .run(new ArrayList<>(Arrays.asList(flag, "soon", "state")));
            String printed = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            assertEquals(1, code, printed);
            assertTrue(printed.contains("\"bad_args\""), printed);
        }
        assertEquals(-1, Main.secondsToMs("-3"));
        assertEquals(-1, Main.secondsToMs("NaN"));
        assertEquals(2500, Main.secondsToMs("2.5"));
    }

    @Test
    void parsesFlagsAndBooleans() {
        CommandSpec spec = CommandTable.get("click-slot");
        Map<String, Object> raw = Main.parseArgs(spec, Arrays.asList("--slot", "9", "--shift", "--button=right"));
        assertEquals("9", raw.get("slot"));
        assertEquals("true", raw.get("shift"));
        assertEquals("right", raw.get("button"));
    }

    @Test
    void rejectsUnknownFlagsAndStrayWords() {
        CommandSpec spec = CommandTable.get("click-slot");
        assertThrows(ArgException.class, () -> Main.parseArgs(spec, Arrays.asList("--nope", "1")));
        assertThrows(ArgException.class, () -> Main.parseArgs(spec, Arrays.asList("9")));
        assertThrows(ArgException.class, () -> Main.parseArgs(spec, Arrays.asList("--slot")));
        CommandSpec launch = CommandTable.get("launch");
        Map<String, Object> args = Main.parseArgs(launch, Arrays.asList("--server-args", "--port 25566", "--replay"));
        assertEquals("--port 25566", args.get("server-args"));
        assertEquals("true", args.get("replay"));
        assertThrows(
            ArgException.class,
            () -> Main.parseArgs(launch, Arrays.asList("--server-args", "--label=my game")));
    }

    @Test
    void tokenizerHandlesQuotes() {
        assertEquals(
            Arrays.asList("chat", "--text", "/give @p stone"),
            Main.tokenize("chat --text \"/give @p stone\""));
        assertEquals(Arrays.asList("a", ""), Main.tokenize("a \"\""));
        assertEquals(
            Arrays.asList("send-packet", "--parts", "[\"byte:1\", \"utf:it's\"]", "--sync"),
            Main.tokenize("send-packet --parts '[\"byte:1\", \"utf:it's\"]' --sync"));
        assertEquals(Arrays.asList("don't", "'open", "x"), Main.tokenize("don't 'open x"));
    }
}
