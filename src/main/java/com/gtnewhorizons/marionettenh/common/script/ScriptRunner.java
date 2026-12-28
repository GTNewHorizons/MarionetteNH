package com.gtnewhorizons.marionettenh.common.script;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** The run command's half inside the game: keeps the compiled scripts and runs them. */
public final class ScriptRunner {

    private static final int MAX_STORED = 100;
    /** Deeper than any result meant to be read, and it ends a list that contains itself. */
    private static final int MAX_DEPTH = 12;

    /** Everything compiled in this game, the least recently used dropped first. */
    private static final Map<String, Stored> STORED = new LinkedHashMap<>(16, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Stored> eldest) {
            return size() > MAX_STORED;
        }
    };

    private static final class Stored {

        final Class<? extends Script> type;
        final Map<String, List<String>> srgNames;
        boolean ran;

        Stored(Class<? extends Script> type, Map<String, List<String>> srgNames) {
            this.type = type;
            this.srgNames = srgNames;
        }
    }

    private ScriptRunner() {}

    // ---- from the CLI's compiler, on the socket thread ----

    @SuppressWarnings("unchecked")
    public static Object store(Map<String, Object> args) throws ClassNotFoundException {
        Map<String, byte[]> files = new HashMap<>();
        ((Map<String, String>) args.get("classes")).forEach(
            (name, file) -> files.put(
                name,
                Base64.getDecoder()
                    .decode(file)));
        String main = (String) args.get("main");
        Class<?> type = new Loader(files).loadClass(main);
        if (!Script.class.isAssignableFrom(type)) {
            throw new CommandException("bad_args", main + " has to extend " + Script.class.getName());
        }
        synchronized (STORED) {
            STORED.put(
                (String) args.get("key"),
                new Stored(type.asSubclass(Script.class), (Map<String, List<String>>) args.get("names")));
        }
        return Collections.singletonMap("stored", main);
    }

    private static final class Loader extends ClassLoader {

        private final Map<String, byte[]> files;

        Loader(Map<String, byte[]> files) {
            super(ScriptRunner.class.getClassLoader());
            this.files = files;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            byte[] file = files.get(name);
            if (file == null) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                return loaded != null ? loaded : defineClass(name, file, 0, file.length);
            }
        }
    }

    // ---- running ----

    /** Runs the script right here, on the game thread the command came in on. */
    public static Object runHere(Map<String, Object> args) {
        return execute(create(args));
    }

    /** Runs the script on a thread of its own while the game carries on. */
    public static Deferred runOnOwnThread(Map<String, Object> args) {
        Script script = create(args);
        return new Deferred() {

            private volatile Object result;
            private volatile CommandException failure;
            private final Thread thread = start();

            private Thread start() {
                Thread started = new Thread(() -> {
                    try {
                        result = execute(script);
                    } catch (CommandException e) {
                        failure = e;
                    }
                }, "Marionette-script");
                started.setDaemon(true);
                started.start();
                return started;
            }

            @Override
            public Object poll(Phase phase) {
                if (failure != null) throw failure;
                return result;
            }

            @Override
            public void cancel() {
                script.cancelled = true;
                thread.interrupt();
            }
        };
    }

    private static Script create(Map<String, Object> args) {
        String key = (String) args.get("key");
        Stored stored;
        synchronized (STORED) {
            stored = key == null ? null : STORED.get(key);
        }
        if (stored == null) {
            throw new CommandException(
                "needs_script",
                "this game doesn't have the script. The marionette CLI compiles and sends it, a bare socket client can't");
        }
        Map<String, String> scriptArgs = parseArgs((String) args.get("args"));
        Script script;
        try {
            script = stored.type.getDeclaredConstructor()
                .newInstance();
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new CommandException("script_failed", "could not create the script: " + e + ", " + e.getCause());
        }
        script.args = scriptArgs;
        script.srgNames = stored.srgNames;
        script.deadlineMs = System.currentTimeMillis() + (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        script.warm = stored.ran;
        stored.ran = true;
        return script;
    }

    /** From dim=180 top=5. */
    static Map<String, String> parseArgs(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null) return out;
        for (String pair : text.trim()
            .split("\\s+")) {
            if (pair.isEmpty()) continue;
            int equals = pair.indexOf('=');
            if (equals < 1) throw new CommandException("bad_args", "args takes name=value pairs, got " + pair);
            out.put(pair.substring(0, equals), pair.substring(equals + 1));
        }
        return out;
    }

    private static Object execute(Script script) {
        Thread thread = Thread.currentThread();
        ClassLoader before = thread.getContextClassLoader();
        thread.setContextClassLoader(
            script.getClass()
                .getClassLoader());
        long started = System.nanoTime();
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            out.put("value", toJson(script.run(), 0));
        } catch (Throwable t) {
            Map<String, Object> detail = report(script, started);
            detail.put("trace", trace(t));
            String code = t instanceof CommandException e ? e.code : "script_failed";
            throw new CommandException(code, t instanceof CommandException ? t.getMessage() : t.toString(), detail);
        } finally {
            thread.setContextClassLoader(before);
        }
        out.putAll(report(script, started));
        if (!script.failedChecks.isEmpty()) {
            throw new CommandException(
                "check_failed",
                script.failedChecks.size() + " of "
                    + script.checks.size()
                    + " checks failed: "
                    + String.join("; ", script.failedChecks),
                out);
        }
        return out;
    }

    private static Map<String, Object> report(Script script, long started) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (script.printed.length() > 0) out.put("printed", script.printed.toString());
        if (!script.checks.isEmpty()) out.put("checks", script.checks);
        if (!script.samples.isEmpty()) {
            Map<String, Object> samples = new LinkedHashMap<>();
            script.samples.forEach((name, values) -> samples.put(name, summary(script.units.get(name), values)));
            out.put("samples", samples);
        }
        out.put("ms", (System.nanoTime() - started) / 10_000 / 100.0);
        return out;
    }

    static Map<String, Object> summary(String unit, List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int count = sorted.size();
        double total = 0;
        for (double value : sorted) total += value;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("unit", unit);
        out.put("count", (long) count);
        out.put("median", (sorted.get((count - 1) / 2) + sorted.get(count / 2)) / 2);
        out.put("mean", total / count);
        out.put("min", sorted.get(0));
        out.put("p95", sorted.get((int) ((count - 1) * 0.95)));
        out.put("max", sorted.get(count - 1));
        return out;
    }

    /** The causes and their frames, down to where Marionette called the script. */
    private static List<Object> trace(Throwable error) {
        List<Object> out = new ArrayList<>();
        for (Throwable t = error; t != null; t = t.getCause()) {
            out.add((t == error ? "" : "caused by ") + t);
            for (StackTraceElement frame : t.getStackTrace()) {
                if (frame.getClassName()
                    .equals(ScriptRunner.class.getName())) break;
                out.add("  at " + frame);
            }
        }
        return out;
    }

    static Object toJson(Object value, int depth) {
        if (value == null || value instanceof Number || value instanceof Boolean) return value;
        if (depth < MAX_DEPTH) {
            if (value instanceof Map<?, ?>map) {
                Map<String, Object> out = new LinkedHashMap<>();
                map.forEach((key, item) -> out.put(String.valueOf(key), toJson(item, depth + 1)));
                return out;
            }
            if (value instanceof Iterable<?>items) {
                List<Object> out = new ArrayList<>();
                for (Object item : items) out.add(toJson(item, depth + 1));
                return out;
            }
            if (value.getClass()
                .isArray()) {
                List<Object> out = new ArrayList<>();
                for (int i = 0; i < Array.getLength(value); i++) out.add(toJson(Array.get(value, i), depth + 1));
                return out;
            }
            return value.toString();
        }
        return value.getClass()
            .getName();
    }
}
