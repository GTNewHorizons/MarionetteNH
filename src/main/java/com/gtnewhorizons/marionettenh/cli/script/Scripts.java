package com.gtnewhorizons.marionettenh.cli.script;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.cli.Connection;
import com.gtnewhorizons.marionettenh.cli.MsysPaths;
import com.gtnewhorizons.marionettenh.cli.launch.Jdks;
import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.util.Json;

/** The run command's half outside the game: finds the script, compiles it when the game doesn't have it yet. */
public final class Scripts {

    private static final long TIMEOUT_MS = 60_000;

    /** Sends the run command to the game. */
    public interface Game {

        Map<String, Object> run(Map<String, Object> args);
    }

    private Scripts() {}

    public static Map<String, Object> run(File gameDir, Map<String, Object> args, Game game)
        throws IOException, InterruptedException {
        Connection opened;
        try {
            opened = new Connection(ControlFile.read(ControlFile.location(gameDir)));
        } catch (IOException | RuntimeException e) {
            // Not running, or crashed and left its control file. This says which, as for any other command
            return game.run(args);
        }
        try (Connection connection = opened) {
            Map<?, ?> hello = result(connection.call("hello", new LinkedHashMap<>(), TIMEOUT_MS));
            ScriptSource source;
            try {
                source = args.get("code") != null
                    ? ScriptSource.ofCode((String) args.get("code"), "client".equals(hello.get("side")))
                    : ScriptSource.ofFile(MsysPaths.toNative((String) args.get("file")));
            } catch (IOException e) {
                return Launcher.failure("not_found", e.getMessage());
            }
            Map<String, Object> sent = new LinkedHashMap<>(args);
            sent.put("key", source.key());
            Map<String, Object> reply = game.run(sent);
            if (reply.get("error") instanceof Map<?, ?>error && "needs_script".equals(error.get("code"))) {
                long started = System.nanoTime();
                Map<String, Object> failed = upload(gameDir, connection, hello, source);
                if (failed != null) return failed;
                double seconds = Math.round((System.nanoTime() - started) / 1e7) / 100.0;
                reply = game.run(sent);
                if (reply.get("result") instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> result = (Map<String, Object>) reply.get("result");
                    result.put("compileSeconds", seconds);
                }
            }
            return Boolean.TRUE.equals(hello.get("deobf")) ? reply : readable(reply);
        }
    }

    /** Compiles the script and hands it to the game. Null when that went well, else the reply to give. */
    private static Map<String, Object> upload(File gameDir, Connection connection, Map<?, ?> hello, ScriptSource source)
        throws IOException, InterruptedException {
        int gameJava = major(String.valueOf(hello.get("java")));
        boolean dev = Boolean.TRUE.equals(hello.get("deobf"));
        int ownJava = major(System.getProperty("java.version"));
        Map<String, Object> built;
        if (ownJava >= gameJava && hasCompiler()) {
            built = new ScriptCompiler(new GameClasses(connection), dev ? null : McpNames.load(), gameJava)
                .compile(source, ownJava);
        } else {
            File jdk = jdkFor(gameJava);
            if (jdk == null) {
                return Launcher.failure(
                    "no_compiler",
                    "compiling for this game takes a JDK " + gameJava
                        + " or newer. Run the CLI on one, set JAVA_HOME to one, or let Gradle download one");
            }
            built = compileOn(jdk, gameDir, source, gameJava, dev);
        }
        if (built.get("errors") instanceof List<?>errors) {
            Map<?, ?> first = errors.isEmpty() ? new LinkedHashMap<>() : (Map<?, ?>) errors.get(0);
            Map<String, Object> failure = Launcher.failure(
                "compile_failed",
                source.name + ".java"
                    + (first.get("line") == null ? "" : ":" + first.get("line"))
                    + ": "
                    + first.get("message"));
            @SuppressWarnings("unchecked")
            Map<String, Object> error = (Map<String, Object>) failure.get("error");
            error.put("errors", errors);
            return failure;
        }
        if (built.get("main") == null) {
            return Launcher.failure("bad_args", "the file has no class called " + source.name + ", as its name says");
        }
        built.put("key", source.key());
        Map<String, Object> stored = connection.call("store-script", built, TIMEOUT_MS);
        return Boolean.TRUE.equals(stored.get("ok")) ? null : stored;
    }

    private static Map<?, ?> result(Map<String, Object> reply) throws IOException {
        if (reply.get("result") instanceof Map<?, ?>result) return result;
        throw new IOException(String.valueOf(reply.get("error")));
    }

    /** From 1.8.0_502 or 21.0.12. */
    static int major(String version) {
        String[] parts = version.split("\\D+");
        int first = Integer.parseInt(parts[0]);
        return first == 1 ? Integer.parseInt(parts[1]) : first;
    }

    private static boolean hasCompiler() {
        try {
            return javax.tools.ToolProvider.getSystemJavaCompiler() != null;
        } catch (LinkageError e) {
            // A runtime without the java.compiler module
            return false;
        }
    }

    // ---- compiling on another JDK ----

    /** The oldest JDK that is new enough, as the nearest to the game's own Java. */
    private static File jdkFor(int gameJava) {
        List<File> homes = new ArrayList<>();
        homes.add(new File(System.getProperty("java.home")));
        if (System.getenv("JAVA_HOME") != null) homes.add(new File(System.getenv("JAVA_HOME")));
        for (Jdks.Installed jdk : Jdks.installed(Jdks.folder())) homes.add(jdk.home);
        File best = null;
        int bestMajor = Integer.MAX_VALUE;
        for (File home : homes) {
            int major = Launcher.majorVersion(home);
            if (major < gameJava || major >= bestMajor || executable(home, "javac") == null) continue;
            best = home;
            bestMajor = major;
        }
        return best;
    }

    private static File executable(File jdk, String name) {
        for (String file : new String[] { "bin/" + name + ".exe", "bin/" + name }) {
            File found = new File(jdk, file);
            if (found.isFile()) return found;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compileOn(File jdk, File gameDir, ScriptSource source, int gameJava, boolean dev)
        throws IOException, InterruptedException {
        Map<String, Object> job = new LinkedHashMap<>();
        job.put("gameDir", gameDir.getAbsolutePath());
        job.put("name", source.name);
        job.put("text", source.text);
        job.put("gameJava", (long) gameJava);
        job.put("dev", dev);
        String classpath = System.getProperty("java.class.path");
        Process child = new ProcessBuilder(
            executable(jdk, "java").getAbsolutePath(),
            "-cp",
            classpath,
            Scripts.class.getName()).redirectErrorStream(true)
                .start();
        try (OutputStream out = child.getOutputStream()) {
            out.write((Json.write(job) + "\n").getBytes(StandardCharsets.US_ASCII));
        }
        String last = null;
        StringBuilder all = new StringBuilder();
        try (BufferedReader in = new BufferedReader(
            new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) all.append(last = line)
                .append('\n');
        }
        if (child.waitFor() != 0 || last == null) throw new IOException("the compiler on " + jdk + " failed: " + all);
        return (Map<String, Object>) Json.parse(last);
    }

    /** Compiles the one job on stdin, for a CLI whose own Java can't. */
    public static void main(String[] argv) throws IOException {
        Map<?, ?> job = (Map<?, ?>) Json
            .parse(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.US_ASCII)).readLine());
        ControlFile control = ControlFile.read(ControlFile.location(new File((String) job.get("gameDir"))));
        try (Connection connection = new Connection(control)) {
            McpNames names = Boolean.TRUE.equals(job.get("dev")) ? null : McpNames.load();
            int gameJava = ((Number) job.get("gameJava")).intValue();
            ScriptSource source = new ScriptSource((String) job.get("name"), (String) job.get("text"));
            System.out.println(
                Json.write(
                    new ScriptCompiler(new GameClasses(connection), names, gameJava)
                        .compile(source, major(System.getProperty("java.version")))));
        }
    }

    // ---- names in the reply ----

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readable(Map<String, Object> reply) throws IOException {
        if (!McpNames.hasSrgName(Json.write(reply))) return reply;
        return (Map<String, Object>) readable(reply, McpNames.load());
    }

    private static Object readable(Object value, McpNames names) {
        if (value instanceof String text) return names.readableText(text);
        if (value instanceof List<?>list) {
            List<Object> out = new ArrayList<>();
            for (Object item : list) out.add(readable(item, names));
            return out;
        }
        if (value instanceof Map<?, ?>map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(names.readableText((String) entry.getKey()), readable(entry.getValue(), names));
            }
            return out;
        }
        return value;
    }
}
