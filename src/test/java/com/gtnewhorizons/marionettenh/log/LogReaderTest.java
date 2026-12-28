package com.gtnewhorizons.marionettenh.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.command.CommandTable;

class LogReaderTest {

    @TempDir
    Path temp;

    private Map<String, Object> args(String source, long lines, String grep) {
        Map<String, Object> raw = new LinkedHashMap<>();
        if (source != null) raw.put("source", source);
        raw.put("lines", lines);
        if (grep != null) raw.put("grep", grep);
        return CommandTable.get("logs")
            .validate(raw);
    }

    private File log(String name) {
        File dir = temp.resolve("logs")
            .toFile();
        dir.mkdirs();
        return new File(dir, name);
    }

    @Test
    void sinceLaunchLeavesOutWhatWasLoggedWhileLoading() throws Exception {
        File log = log("fml-client-latest.log");
        temp.resolve("marionette")
            .toFile()
            .mkdirs();
        String load = "[10:00:01] [main/ERROR] [FML/]: load noise";
        Files.write(log.toPath(), Arrays.asList("[10:00:00] [main/INFO] [FML/]: start", load));
        LogReader.markLaunched(temp.toFile());
        Files.write(
            log.toPath(),
            Collections.singletonList("[10:05:00] [Client thread/ERROR] [Mod/]: broke"),
            java.nio.file.StandardOpenOption.APPEND);
        Map<String, Object> args = args(null, 10, null);
        args.put("problems", true);
        assertEquals(
            2L,
            LogReader.read(temp.toFile(), args)
                .get("distinct"));
        args.put("since-launch", true);
        Map<String, Object> since = LogReader.read(temp.toFile(), args);
        assertEquals(1L, since.get("distinct"));
        assertEquals(null, since.get("note"));
        // Started by hand since, so the mark is for a log that's gone
        Files.write(log.toPath(), Arrays.asList("[11:00:00] [main/INFO] [FML/]: start", load));
        Map<String, Object> other = LogReader.read(temp.toFile(), args);
        assertEquals(1L, other.get("distinct"));
        assertTrue(other.get("note") != null);
    }

    @Test
    void tailsAndGreps() throws Exception {
        Files.write(log("latest.log").toPath(), Arrays.asList("one", "two ERROR", "three", "four ERROR"));
        Map<String, Object> tail = LogReader.read(temp.toFile(), args("latest", 2, null));
        assertEquals(Arrays.asList("three", "four ERROR"), tail.get("lines"));
        assertEquals(4L, tail.get("total"));
        Map<String, Object> grep = LogReader.read(temp.toFile(), args("latest", 100, "ERROR"));
        assertEquals(Arrays.asList("two ERROR", "four ERROR"), grep.get("lines"));
    }

    @Test
    void cp1252LogIsDecodedProperly() throws Exception {
        byte[] bytes = "§cHot café\n".getBytes(Charset.forName("windows-1252"));
        Files.write(log("latest.log").toPath(), bytes);
        Map<String, Object> out = LogReader.read(temp.toFile(), args("latest", 10, null));
        assertEquals(Collections.singletonList("§cHot café"), out.get("lines"));
        assertEquals("windows-1252", out.get("charset"));
    }

    @Test
    void utf8LogIsDecodedProperly() throws Exception {
        Files.write(log("latest.log").toPath(), "温度 §c\n".getBytes(StandardCharsets.UTF_8));
        Map<String, Object> out = LogReader.read(temp.toFile(), args("latest", 10, null));
        assertEquals(Collections.singletonList("温度 §c"), out.get("lines"));
        assertEquals("UTF-8", out.get("charset"));
    }

    @Test
    void newestCrashReportWinsAndIsReadFromTheTop() throws Exception {
        File dir = temp.resolve("crash-reports")
            .toFile();
        dir.mkdirs();
        File older = new File(dir, "crash-1-client.txt");
        File newer = new File(dir, "crash-2-client.txt");
        Files.write(older.toPath(), Collections.singletonList("old"));
        Files.write(newer.toPath(), Arrays.asList("---- Minecraft Crash Report ----", "line2", "line3"));
        older.setLastModified(1000);
        newer.setLastModified(2000000);
        Map<String, Object> out = LogReader.read(temp.toFile(), args("crash", 2, null));
        assertEquals(Arrays.asList("---- Minecraft Crash Report ----", "line2"), out.get("lines"));
        assertTrue(((String) out.get("path")).endsWith("crash-2-client.txt"));
    }

    @Test
    void noCrashReportsIsNotAnError() throws Exception {
        Map<String, Object> out = LogReader.read(temp.toFile(), args("crash", 10, null));
        assertEquals(Collections.emptyList(), out.get("lines"));
    }

    /** Over the 32 MB tail, with the cut landing inside a two byte character. */
    @Test
    void aLogCutMidCharacterStillReadsAsUtf8(@TempDir File game) throws Exception {
        File logs = new File(game, "logs");
        logs.mkdirs();
        byte[] line = "[12:00:00] [Client thread/INFO]: \u0436\u0435\u043b\u0435\u0437\u043e\n"
            .getBytes(StandardCharsets.UTF_8);
        long size = 33L * 1024 * 1024;
        try (OutputStream out = new FileOutputStream(new File(logs, "latest.log"))) {
            // An odd offset so the 32 MB mark falls between the bytes of a letter
            out.write('x');
            for (long written = 1; written < size; written += line.length) out.write(line);
            // Half written by the game: the first byte of a letter and no newline yet
            out.write(new byte[] { (byte) 0xd0 });
        }
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("source", "latest");
        raw.put("lines", 1L);
        Map<String, Object> read = LogReader.read(
            game,
            CommandTable.get("logs")
                .validate(raw));
        assertEquals("UTF-8", read.get("charset"));
        assertEquals(
            Arrays.asList("[12:00:00] [Client thread/INFO]: \u0436\u0435\u043b\u0435\u0437\u043e"),
            (List<?>) read.get("lines"));
    }
}
