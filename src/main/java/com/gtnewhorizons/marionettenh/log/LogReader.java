package com.gtnewhorizons.marionettenh.log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.gtnewhorizons.marionettenh.command.ArgSpec;

/**
 * Reads game logs and crash reports. No game classes, so the CLI can run the same code when the game is gone or hung,
 * which is exactly when a crash report matters.
 */
public final class LogReader {

    /** Only the end of a log is read, a full-pack log can be hundreds of megabytes. */
    private static final long MAX_TAIL_BYTES = 32L * 1024 * 1024;

    private LogReader() {}

    private static String fmlLogName(File gameDir) {
        return new File(new File(gameDir, "logs"), "fml-server-latest.log").isFile()
            && !new File(new File(gameDir, "logs"), "fml-client-latest.log").isFile() ? "fml-server-latest.log"
                : "fml-client-latest.log";
    }

    /**
     * Neither log has everything. Mods' debug lines only reach the FML one, a server's chat only reaches latest.log.
     */
    public static List<File> liveLogs(File gameDir) {
        File logs = new File(gameDir, "logs");
        return Arrays.asList(new File(logs, fmlLogName(gameDir)), new File(logs, "latest.log"));
    }

    public static Map<String, Object> read(File gameDir, Map<String, Object> args) throws IOException {
        boolean problems = Boolean.TRUE.equals(args.get("problems"));
        String source = (String) args.get("source");
        // A pack's latest.log can be a few dozen lines, the FML one has everything.
        if (source == null) source = problems ? "fml" : "latest";
        int limit = ((Long) args.get("lines")).intValue();
        Pattern grep = compile((String) args.get("grep"));
        if ("crash".equals(source)) {
            File newest = newestCrashReport(gameDir);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("source", source);
            if (newest == null) {
                out.put("path", null);
                out.put("lines", new ArrayList<String>());
                out.put("total", 0L);
                return out;
            }
            return result(source, newest, limit, grep, true);
        }
        String name = "fml".equals(source) ? fmlLogName(gameDir) : "latest.log";
        File file = new File(new File(gameDir, "logs"), name);
        if (!file.isFile()) {
            throw new IOException("no such log: " + file);
        }
        if (problems) {
            Long cursor = (Long) args.get("cursor");
            boolean sinceLaunch = Boolean.TRUE.equals(args.get("since-launch"));
            if (sinceLaunch) cursor = launchCursor(gameDir, file);
            Map<String, Object> out = problems(
                source,
                file,
                limit,
                grep,
                Boolean.TRUE.equals(args.get("warnings")),
                cursor,
                (String) args.get("baseline"),
                (String) args.get("save-baseline"));
            if (sinceLaunch && cursor == null) {
                out.put("note", "no launch of this game is recorded for this log, so this is everything in it");
            }
            return out;
        }
        return result(source, file, limit, grep, false);
    }

    /** Errors and stack traces logged since the cursor, which is a byte offset that always sits at a line start. */
    private static Map<String, Object> problems(String source, File file, int limit, Pattern grep, boolean warnings,
        Long cursor, String baseline, String saveBaseline) throws IOException {
        java.util.Set<String> skip = new java.util.HashSet<>();
        if (baseline != null) {
            File known = new File(baseline);
            if (!known.isFile()) throw new IOException("no baseline file " + known);
            for (String line : Files.readAllLines(known.toPath(), StandardCharsets.UTF_8)) {
                if (!line.trim()
                    .isEmpty()) skip.add(line);
            }
        }
        byte[] data;
        long start;
        long from;
        long firstLine = 1;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            // A cursor past the end is from the log of an earlier launch.
            from = cursor == null || cursor > length ? 0 : cursor;
            start = Math.max(from, length - MAX_TAIL_BYTES);
            byte[] buffer = new byte[1 << 16];
            long left = start;
            while (left > 0) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (read <= 0) break;
                for (int i = 0; i < read; i++) {
                    if (buffer[i] == '\n') firstLine++;
                }
                left -= read;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            data = out.toByteArray();
        }
        // Cut to the last 32 MB, the read starts part way through a line, and half a stack trace line can pass for a
        // problem of its own. Start at the next whole line instead.
        if (start > from) {
            int newline = 0;
            while (newline < data.length && data[newline] != '\n') newline++;
            int partLine = Math.min(data.length, newline + 1);
            data = Arrays.copyOfRange(data, partLine, data.length);
            start += partLine;
            firstLine++;
        }
        // Stop at the last whole line, the game may be half way through writing the next one.
        int end = data.length;
        while (end > 0 && data[end - 1] != '\n') end--;
        Decoded decoded = decode(Arrays.copyOf(data, end));
        List<String> lines = new ArrayList<>(Arrays.asList(decoded.text.split("\\r?\\n", -1)));
        if (!lines.isEmpty() && lines.get(lines.size() - 1)
            .isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", source);
        out.put("path", file.getAbsolutePath());
        out.put("fromLine", firstLine);
        out.put("linesRead", (long) lines.size());
        List<String> keys = saveBaseline == null ? null : new ArrayList<String>();
        out.putAll(LogProblems.find(lines, firstLine, warnings, grep, limit, skip, keys));
        out.put("cursor", start + end);
        if (saveBaseline != null) {
            // What was skipped stays known, so a baseline built in steps keeps everything it has seen.
            java.util.Set<String> all = new java.util.TreeSet<>(skip);
            all.addAll(keys);
            File target = new File(saveBaseline);
            if (target.getParentFile() != null) target.getParentFile()
                .mkdirs();
            Files.write(target.toPath(), all, StandardCharsets.UTF_8);
            out.put("savedBaseline", target.getAbsolutePath());
            out.put("baselineSize", (long) all.size());
        }
        return out;
    }

    /** Remembers where the FML log ends as launch answers, for logs --since-launch, and returns it. */
    public static long markLaunched(File gameDir) {
        long cursor = cursor(gameDir);
        try {
            Files.write(
                launchMark(gameDir).toPath(),
                Arrays
                    .asList(Long.toString(cursor), firstLine(new File(new File(gameDir, "logs"), fmlLogName(gameDir)))),
                StandardCharsets.UTF_8);
        } catch (IOException e) {
            // Only costs since-launch, which then says so
        }
        return cursor;
    }

    /** Null when that log is another game's, started since by hand. Its first line has the time it started. */
    private static Long launchCursor(File gameDir, File log) {
        try {
            List<String> mark = Files.readAllLines(launchMark(gameDir).toPath(), StandardCharsets.UTF_8);
            return mark.size() == 2 && mark.get(1)
                .equals(firstLine(log)) ? Long.valueOf(mark.get(0)) : null;
        } catch (IOException | NumberFormatException e) {
            return null;
        }
    }

    private static File launchMark(File gameDir) {
        return new File(gameDir, "marionette/launch.cursor");
    }

    /** Latin-1, which takes any bytes and gives the same text for them each time. */
    private static String firstLine(File log) throws IOException {
        try (java.io.BufferedReader in = Files.newBufferedReader(log.toPath(), StandardCharsets.ISO_8859_1)) {
            String line = in.readLine();
            return line == null ? "" : line;
        }
    }

    /**
     * Where the FML log ends right now, at a line start. Passed back as logs --cursor it shows only what is logged
     * after this moment.
     */
    public static long cursor(File gameDir) {
        File file = new File(new File(gameDir, "logs"), fmlLogName(gameDir));
        if (!file.isFile()) return 0;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            long at = Math.max(0, length - 65536);
            byte[] tail = new byte[(int) (length - at)];
            in.seek(at);
            in.readFully(tail);
            for (int i = tail.length - 1; i >= 0; i--) {
                if (tail[i] == 10) return at + i + 1;
            }
            return at;
        } catch (IOException e) {
            return 0;
        }
    }

    private static Pattern compile(String regex) {
        if (regex == null) return null;
        try {
            return Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            throw new ArgSpec.ArgException("grep is not a valid regex: " + e.getDescription());
        }
    }

    public static File newestCrashReport(File gameDir) {
        File[] reports = new File(gameDir, "crash-reports").listFiles();
        if (reports == null) return null;
        File newest = null;
        for (File report : reports) {
            if (report.isFile() && report.getName()
                .startsWith("crash-") && (newest == null || report.lastModified() > newest.lastModified())) {
                newest = report;
            }
        }
        return newest;
    }

    private static Map<String, Object> result(String source, File file, int limit, Pattern grep, boolean fromTop)
        throws IOException {
        Decoded decoded = decode(readTail(file));
        List<String> lines = new ArrayList<>(Arrays.asList(decoded.text.split("\\r?\\n", -1)));
        if (!lines.isEmpty() && lines.get(lines.size() - 1)
            .isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        if (grep != null) {
            List<String> matched = new ArrayList<>();
            for (String line : lines) {
                if (grep.matcher(line)
                    .find()) matched.add(line);
            }
            lines = matched;
        }
        int total = lines.size();
        // A crash report's useful part is the top, a log's is the end.
        List<String> window = fromTop ? lines.subList(0, Math.min(limit, total))
            : lines.subList(Math.max(0, total - limit), total);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", source);
        out.put("path", file.getAbsolutePath());
        out.put("modifiedMs", file.lastModified());
        out.put("charset", decoded.charset);
        out.put("total", (long) total);
        out.put("lines", new ArrayList<>(window));
        return out;
    }

    private static byte[] readTail(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long start = Math.max(0, in.length() - MAX_TAIL_BYTES);
            in.seek(start);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1 << 16];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            byte[] bytes = out.toByteArray();
            // A last line the game is half way through writing can end in half a character as well
            int end = bytes.length;
            while (end > 0 && bytes[end - 1] != '\n') end--;
            if (end > 0 && end < bytes.length) bytes = Arrays.copyOf(bytes, end);
            if (start == 0) return bytes;
            // Cut part way through a line, and maybe a character: one broken UTF-8 character there would fail the
            // strict decode and turn all 32 MB into Cp1252 mojibake. Start at the next whole line.
            int newline = 0;
            while (newline < bytes.length && bytes[newline] != '\n') newline++;
            return Arrays.copyOfRange(bytes, Math.min(bytes.length, newline + 1), bytes.length);
        }
    }

    /** What a Windows dev launch writes its logs in when it isn't UTF-8. */
    static final Charset FALLBACK = Charset.isSupported("windows-1252") ? Charset.forName("windows-1252")
        : StandardCharsets.ISO_8859_1;

    /** A log's bytes as text, in whichever charset it was written. */
    public static String text(byte[] bytes) {
        return decode(bytes).text;
    }

    static final class Decoded {

        final String text;
        final String charset;

        Decoded(String text, String charset) {
            this.text = text;
            this.charset = charset;
        }
    }

    /**
     * Log files are written in whatever file.encoding the game ran with, and that is not recorded anywhere. Strict
     * UTF-8
     * almost never passes by accident on Cp1252 text with accents or section signs, so try that first and otherwise use
     * Cp1252, the encoding Windows dev launches actually fall back to.
     */
    static Decoded decode(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
            return new Decoded(text, "UTF-8");
        } catch (CharacterCodingException e) {
            return new Decoded(new String(bytes, FALLBACK), FALLBACK.name());
        }
    }
}
