package com.gtnewhorizons.marionettenh.cli.analysis;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import com.gtnewhorizons.marionettenh.cli.Release;
import com.gtnewhorizons.marionettenh.cli.launch.Jdks;
import com.gtnewhorizons.marionettenh.util.Json;

/**
 * Runs GTNewHorizons/ByteSearch for link-scan --inject. It compares the pack with the old jar against the pack with the
 * new one, so it also sees mixins, reflection and changed modifiers. Its own report repeats itself a lot, so the reply
 * has one line per broken thing. Anything that stops it from running is an IOException, and link-scan does its own
 * check instead.
 */
final class ByteSearch {

    static final String VERSION = "0.2";
    private static final String FILE = "bytesearch-" + VERSION + "-all.jar";
    private static final String SOURCE = "https://github.com/GTNewHorizons/ByteSearch/releases/download/" + VERSION
        + "/"
        + FILE;
    private static final String SHA256 = "5eecd88593aa6d87ebd235057623287b233a35f32d95d32e7c718ab67e5e9615";
    private static final int JAVA = 17;
    private static final long TIMEOUT_SECONDS = 80;
    /** How many places one broken thing is listed at. */
    private static final int MAX_PLACES = 4;
    private static final String MINECRAFT = "build/rfg/srg_merged_minecraft.jar";

    private ByteSearch() {}

    /**
     * What swapping the injected jars in breaks. Every injected jar has to replace one of the pack's, ByteSearch has
     * nothing to compare a mod the pack doesn't have with.
     */
    static Map<String, Object> check(File gameDir, List<File> packJars, List<File> replaced, List<File> injected,
        List<File> platform, Pattern from, Pattern to, int limit) throws IOException {
        File java = Jdks.executable(Jdks.oldest(JAVA, "java"), "java");
        if (java == null) throw new IOException("ByteSearch needs Java " + JAVA + " or newer and none was found");
        File jar = jar(new File(System.getProperty("user.home"), ".marionette/tools"));

        List<File> runtime = new ArrayList<>(platform);
        File minecraft = minecraft(gameDir);
        if (minecraft != null) runtime.add(minecraft);

        Path args = Files.createTempFile("marionette-bytesearch", ".args");
        Path report = Files.createTempFile("marionette-bytesearch", ".json");
        Path log = Files.createTempFile("marionette-bytesearch", ".log");
        try {
            String encoding = System.getProperty("sun.jnu.encoding");
            Files.write(
                args,
                arguments(jar, packJars, replaced, injected, runtime, report.toFile()),
                encoding == null ? Charset.defaultCharset() : Charset.forName(encoding));
            Process process = new ProcessBuilder(java.getPath(), "@" + args).redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
            process.getOutputStream()
                .close();
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                    .waitFor();
                throw new IOException("ByteSearch took over " + TIMEOUT_SECONDS + " seconds");
            }
            // 1 is a report with problems in it
            if (process.exitValue() > 1) {
                String said = new String(Files.readAllBytes(log), StandardCharsets.UTF_8).trim();
                throw new IOException("ByteSearch failed: " + said.split("\\R", 2)[0]);
            }
            Map<String, Object> result = summary(
                (Map<?, ?>) Json.parse(new String(Files.readAllBytes(report), StandardCharsets.UTF_8)),
                newNames(replaced, injected),
                from,
                to,
                limit);
            if (minecraft == null) {
                result.put(
                    "note",
                    "no " + MINECRAFT
                        + " above the game folder, so PLATFORM_UNKNOWN members may still come from Minecraft");
            }
            return result;
        } catch (RuntimeException e) {
            throw new IOException("ByteSearch's report couldn't be read: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            throw new IOException("interrupted while ByteSearch ran", e);
        } finally {
            Files.deleteIfExists(args);
            Files.deleteIfExists(report);
            Files.deleteIfExists(log);
        }
    }

    /** In a file for java @file, since a pack's jars come close to the longest command line Windows takes. */
    static List<String> arguments(File jar, List<File> packJars, List<File> replaced, List<File> injected,
        List<File> platform, File report) {
        List<String> lines = new ArrayList<>();
        lines.add("-jar");
        lines.add(quoted(jar.getPath()));
        lines.add("check-linkage");
        lines.add("--classpath");
        for (File each : packJars) lines.add(quoted(each.getPath()));
        if (!platform.isEmpty()) {
            lines.add("--platform");
            for (File each : platform) lines.add(quoted(each.getPath()));
        }
        for (File each : replaced) {
            lines.add("--target");
            lines.add(quoted(artifact(each)));
        }
        lines.add("--new");
        for (File each : injected) lines.add(quoted(each.getPath()));
        lines.add("--mixins");
        lines.add("--reflection");
        lines.add("--no-log");
        lines.add("--format");
        lines.add("json");
        lines.add("--output");
        lines.add(quoted(report.getPath()));
        return lines;
    }

    /** A backslash is an escape in there. */
    private static String quoted(String value) {
        return '"' + value.replace("\\", "\\\\") + '"';
    }

    /** ByteSearch names a jar by its file, without the extension. */
    private static String artifact(File jar) {
        return jar.getName()
            .replaceFirst("(?i)\\.jar$", "");
    }

    /** ByteSearch calls the new jar by the name of the one it replaces. */
    private static Map<String, String> newNames(List<File> replaced, List<File> injected) {
        Map<String, String> names = new HashMap<>();
        for (File old : replaced) {
            for (File jar : injected) {
                if (LinkScan.replacedBy(old, Collections.singletonList(jar))) names.put(artifact(old), jar.getName());
            }
        }
        return names;
    }

    // ---- the reply ----

    /**
     * One line per broken thing, with where it's used: MISSING_METHOD a.b.Api.call()V @ User:12, Other:40. Nothing
     * about Minecraft's own classes: the jar for them is without Forge's patches, and they aren't what two mods
     * disagree over.
     */
    static Map<String, Object> summary(Map<?, ?> report, Map<String, String> newNames, Pattern from, Pattern to,
        int limit) {
        Map<String, Map<String, Set<String>>> errors = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Map<String, Set<String>>> warnings = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Object each : (List<?>) report.get("findings")) {
            Map<?, ?> finding = (Map<?, ?>) each;
            String severity = String.valueOf(finding.get("severity"));
            if (Boolean.TRUE.equals(finding.get("preexisting")) || Boolean.TRUE.equals(finding.get("ignored"))
                || "INFO".equals(severity)) continue;
            String artifact = String.valueOf(finding.get("consumerArtifact"));
            String jar = newNames.getOrDefault(artifact, artifact + ".jar");
            String code = String.valueOf(finding.get("code"));
            String target = target(code, String.valueOf(finding.get("targetMember")));
            if (target.startsWith("net.minecraft.")) continue;
            if (from != null && !from.matcher(jar)
                .find()) continue;
            if (to != null && !to.matcher(target)
                .find()) continue;
            ("ERROR".equals(severity) ? errors : warnings).computeIfAbsent(jar, k -> new LinkedHashMap<>())
                .computeIfAbsent(code + " " + target, k -> new LinkedHashSet<>())
                .add(place(finding));
        }
        Map<String, Object> byJar = new LinkedHashMap<>();
        int listed = list(errors, byJar, limit, 0);
        listed = list(warnings, byJar, limit, listed);
        int missing = count(errors);
        int warned = count(warnings);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("missing", missing);
        result.put("warnings", warned);
        result.put("byJar", byJar);
        if (listed < missing + warned) result.put("truncated", Boolean.TRUE);
        return result;
    }

    private static int count(Map<String, Map<String, Set<String>>> found) {
        int count = 0;
        for (Map<String, Set<String>> lines : found.values()) count += lines.size();
        return count;
    }

    @SuppressWarnings("unchecked")
    private static int list(Map<String, Map<String, Set<String>>> found, Map<String, Object> byJar, int limit,
        int listed) {
        for (Map.Entry<String, Map<String, Set<String>>> jar : found.entrySet()) {
            for (Map.Entry<String, Set<String>> line : jar.getValue()
                .entrySet()) {
                if (listed >= limit) return listed;
                ((List<String>) byJar.computeIfAbsent(jar.getKey(), k -> new ArrayList<String>()))
                    .add(line.getKey() + " @ " + places(line.getValue()));
                listed++;
            }
        }
        return listed;
    }

    private static String places(Set<String> places) {
        List<String> all = new ArrayList<>(places);
        if (all.size() <= MAX_PLACES) return String.join(", ", all);
        return String.join(", ", all.subList(0, MAX_PLACES)) + " and " + (all.size() - MAX_PLACES) + " more";
    }

    /** User:12,14, or only the class for a mixin or an override, which have no line. */
    private static String place(Map<?, ?> finding) {
        String name = String.valueOf(finding.get("consumerClass"));
        name = name.substring(name.lastIndexOf('/') + 1);
        if (!(finding.get("lines") instanceof List<?>lines) || lines.isEmpty()) return name;
        StringBuilder out = new StringBuilder(name);
        char separator = ':';
        for (Object line : lines) {
            out.append(separator)
                .append(line);
            separator = ',';
        }
        return out.toString();
    }

    /** From a/b/Api.call (I)V to a.b.Api.call(I)V. For a missing class what was used of it says nothing more. */
    static String target(String code, String member) {
        // A mixin's @At target, as it's written there: La/b/Api;call()V
        if (member.startsWith("L") && member.indexOf(';') > 0 && member.indexOf(' ') < 0) return member;
        int end = 0;
        while (end < member.length() && member.charAt(end) != '.' && member.charAt(end) != ' ') end++;
        String owner = member.substring(0, end)
            .replace('/', '.');
        return "MISSING_CLASS".equals(code) ? owner
            : owner + member.substring(end)
                .replace(" (", "(");
    }

    // ---- what it needs ----

    /**
     * Vanilla with the names a pack's jars use, which ForgeGradle leaves in the project the game folder is in. Without
     * Forge's patches, but what they add is missing from both sides of the comparison.
     */
    private static File minecraft(File gameDir) {
        for (File dir = gameDir; dir != null; dir = dir.getParentFile()) {
            File jar = new File(dir, MINECRAFT);
            if (jar.isFile()) return jar;
        }
        File repo = Release.repoOf(Release.cliJar());
        File jar = repo == null ? null : new File(repo, MINECRAFT);
        return jar != null && jar.isFile() ? jar : null;
    }

    /** The jar, downloaded the first time. Only ever the exact file this was written against. */
    static File jar(File folder) throws IOException {
        File jar = new File(folder, FILE);
        if (jar.isFile() && SHA256.equals(sha256(jar.toPath()))) return jar;
        Files.createDirectories(folder.toPath());
        Path download = Files.createTempFile(folder.toPath(), "bytesearch", ".part");
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(SOURCE).openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(20_000);
            try (InputStream in = connection.getInputStream()) {
                Files.copy(in, download, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                connection.disconnect();
            }
            if (!SHA256.equals(sha256(download))) {
                throw new IOException("the file at " + SOURCE + " isn't the one expected");
            }
            Files.move(download, jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IOException("ByteSearch couldn't be downloaded: " + e, e);
        } finally {
            Files.deleteIfExists(download);
        }
        return jar;
    }

    private static String sha256(Path file) throws IOException {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(file))) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
