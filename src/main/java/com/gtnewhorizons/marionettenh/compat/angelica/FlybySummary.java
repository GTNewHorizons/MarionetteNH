package com.gtnewhorizons.marionettenh.compat.angelica;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the lines Angelica's Flyby logs into numbers. What it says has grown from version to version, so anything a
 * line doesn't have is left out of the reply, and the summary itself is always in there as it was logged.
 */
final class FlybySummary {

    /** Some log setups put a slash after the logger's name. */
    private static final Pattern LINE = Pattern.compile("/(\\w+)\\].*?Angelica/Flyby/?[\\])]:? ?(.*)$");
    private static final Pattern SUMMARY = Pattern.compile("^Flyby \\w+: (\\d+) frames in ([\\d.,]+)s");
    private static final Pattern LEG = Pattern.compile("^((?:leg|turn) \\d+): (\\d+) frames");
    private static final Pattern CONFIG = Pattern.compile("(\\w+)=(.*?)(?= \\w+=|$)");
    private static final String MEASURING = "Flyby measuring: ";

    private final Set<String> warnings = new LinkedHashSet<>();
    private String config;
    private String summary;

    /** Takes any line of the log, and leaves the ones that aren't Flyby's. */
    void add(String line) {
        Matcher matcher = LINE.matcher(line);
        if (!matcher.find()) return;
        String level = matcher.group(1);
        String text = matcher.group(2);
        if ("WARN".equals(level) || "ERROR".equals(level)) warnings.add(text);
        else if (text.startsWith(MEASURING)) config = text.substring(MEASURING.length());
        else if (SUMMARY.matcher(text)
            .find()) summary = text;
    }

    boolean complete() {
        return summary != null;
    }

    List<Object> warnings() {
        return new ArrayList<>(warnings);
    }

    Map<String, Object> toReply() {
        Map<String, Object> out = new LinkedHashMap<>();
        // The whole run comes first, then each leg and turn of the route
        String[] parts = summary.split("; ");
        String run = parts[0];
        Matcher head = SUMMARY.matcher(run);
        if (head.find()) {
            long count = Long.parseLong(head.group(1));
            double seconds = decimal(head.group(2));
            Map<String, Object> frames = new LinkedHashMap<>();
            frames.put("count", count);
            frames.put("seconds", seconds);
            if (seconds > 0) frames.put("perSecond", count / seconds);
            frameTimes(frames, run);
            out.put("frames", frames);
        }

        Map<String, Object> alloc = new LinkedHashMap<>();
        put(alloc, "clientBytesPerFrame", run, "alloc client avg ([\\d.,]+)B/frame");
        put(alloc, "clientP50Bytes", run, "p50 (\\d+)B");
        put(alloc, "clientP99Bytes", run, "p99 (\\d+)B");
        put(alloc, "processBytesPerFrame", run, "alloc process ([\\d.,]+)B/frame");
        if (!alloc.isEmpty()) out.put("alloc", alloc);

        Map<String, Object> cpu = new LinkedHashMap<>();
        put(cpu, "clientMsPerFrame", run, "cpu client ([\\d.,]+)ms/frame");
        put(cpu, "processMsPerFrame", run, "cpu client [\\d.,]+ms/frame, process ([\\d.,]+)ms/frame");
        if (!cpu.isEmpty()) out.put("cpu", cpu);

        Map<String, Object> gc = new LinkedHashMap<>();
        put(gc, "collections", run, "gc (\\d+) collections");
        put(gc, "ms", run, "gc \\d+ collections (\\d+)ms");
        if (!gc.isEmpty()) out.put("gc", gc);

        List<Object> legs = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            Matcher leg = LEG.matcher(parts[i]);
            if (!leg.find()) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", leg.group(1));
            row.put("count", Long.parseLong(leg.group(2)));
            frameTimes(row, parts[i]);
            legs.add(row);
        }
        // One leg is the whole run over again
        if (legs.size() > 1) out.put("legs", legs);

        if (config != null) {
            Map<String, Object> settings = new LinkedHashMap<>();
            Matcher pair = CONFIG.matcher(config);
            while (pair.find()) settings.put(pair.group(1), pair.group(2));
            out.put("config", settings);
        }
        if (!warnings.isEmpty()) out.put("warnings", warnings());
        out.put("summary", summary);
        return out;
    }

    private static void frameTimes(Map<String, Object> out, String part) {
        put(out, "avgMs", part, ", avg ([\\d.,]+)ms");
        put(out, "p50Ms", part, "p50 ([\\d.,]+)ms");
        put(out, "p99Ms", part, "p99 ([\\d.,]+)ms");
        put(out, "maxMs", part, "max ([\\d.,]+)ms");
    }

    private static void put(Map<String, Object> out, String name, String part, String regex) {
        Matcher matcher = Pattern.compile(regex)
            .matcher(part);
        if (!matcher.find()) return;
        String number = matcher.group(1);
        if (number.matches("\\d+")) out.put(name, Long.parseLong(number));
        else out.put(name, decimal(number));
    }

    /** Angelica formats with the system's locale, so on a German one it's 8,32. */
    private static double decimal(String number) {
        return Double.parseDouble(number.replace(',', '.'));
    }
}
