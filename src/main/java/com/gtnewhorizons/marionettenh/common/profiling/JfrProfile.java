package com.gtnewhorizons.marionettenh.common.profiling;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/**
 * A JFR recording driven through reflection, since the mod compiles against Java 8 API and JFR isn't on every JVM.
 * Parsing the file happens off the game thread so it doesn't show up as a stall in what was just measured.
 * <p>
 * JFR samples a thread only while it runs Java code (execution samples) or sits in a native method (native samples).
 * Both are counted. Time sleeping, parked or blocked on a lock is never sampled, so for where a thread's time goes use
 * {@link WallProfile} (mode wall) instead.
 */
public final class JfrProfile implements Deferred {

    private final Object recording;
    private final File file;
    private final long stopAt;
    private final long deadline;
    private final String thread;
    private final int top;
    private volatile Object parsed;
    private boolean stopped;

    public JfrProfile(File gameDir, double seconds, String thread, int top, double timeout)
        throws ReflectiveOperationException {
        this.thread = thread;
        this.top = top;
        long now = System.currentTimeMillis();
        deadline = now + (long) (timeout * 1000);
        File folder = new File(new File(gameDir, "marionette"), "profiles");
        folder.mkdirs();
        file = new File(folder, "profile-" + now + ".jfr");
        Class<?> configuration;
        Class<?> recordingClass;
        try {
            configuration = Class.forName("jdk.jfr.Configuration");
            recordingClass = Class.forName("jdk.jfr.Recording");
        } catch (ClassNotFoundException e) {
            throw new CommandException("no_jfr", "this JVM has no JFR");
        }
        Object profile = configuration.getMethod("getConfiguration", String.class)
            .invoke(null, "profile");
        recording = recordingClass.getConstructor(configuration)
            .newInstance(profile);
        // JFR's sampler only visits a few threads each period, and a pack has around a hundred of them, so the default
        // 10 ms leaves the one thread anyone cares about with a handful of samples.
        Method enable = recordingClass.getMethod("enable", String.class);
        Method withPeriod = Class.forName("jdk.jfr.EventSettings")
            .getMethod("withPeriod", Duration.class);
        withPeriod.invoke(enable.invoke(recording, "jdk.ExecutionSample"), Duration.ofMillis(1));
        // Without these, a thread in a native call (file opens and writes, path checks, sockets) is invisible and the
        // Java code around it looks like all of the time.
        withPeriod.invoke(enable.invoke(recording, "jdk.NativeMethodSample"), Duration.ofMillis(1));
        recordingClass.getMethod("start")
            .invoke(recording);
        // The first recording in a JVM can take seconds to start, which would use up a short one before it sampled
        // anything
        stopAt = System.currentTimeMillis() + (long) (seconds * 1000);
    }

    @Override
    public Object poll(Phase phase) throws Exception {
        long now = System.currentTimeMillis();
        if (now >= deadline) {
            cancel();
            throw new CommandException("timeout", "the profile did not finish in time");
        }
        if (!stopped) {
            if (now < stopAt) return null;
            stopped = true;
            Class<?> type = Class.forName("jdk.jfr.Recording");
            try {
                type.getMethod("stop")
                    .invoke(recording);
                type.getMethod("dump", Path.class)
                    .invoke(recording, file.toPath());
            } finally {
                type.getMethod("close")
                    .invoke(recording);
            }
            Thread worker = new Thread(this::parse, "Marionette-jfr");
            worker.setDaemon(true);
            worker.start();
            return null;
        }
        Object done = parsed;
        if (done instanceof Exception) throw (Exception) done;
        return done;
    }

    @Override
    public void cancel() {
        if (stopped) return;
        stopped = true;
        try {
            Class.forName("jdk.jfr.Recording")
                .getMethod("close")
                .invoke(recording);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // the recording is abandoned either way
        }
    }

    private void parse() {
        try {
            parsed = summarise();
        } catch (Exception e) {
            parsed = new CommandException("failed", "could not read the recording: " + e);
        }
    }

    private Map<String, Object> summarise() throws ReflectiveOperationException {
        Class<?> recordingFile = Class.forName("jdk.jfr.consumer.RecordingFile");
        Class<?> event = Class.forName("jdk.jfr.consumer.RecordedEvent");
        Class<?> recordedObject = Class.forName("jdk.jfr.consumer.RecordedObject");
        Class<?> trace = Class.forName("jdk.jfr.consumer.RecordedStackTrace");
        Class<?> frame = Class.forName("jdk.jfr.consumer.RecordedFrame");
        Class<?> method = Class.forName("jdk.jfr.consumer.RecordedMethod");
        Class<?> recordedClass = Class.forName("jdk.jfr.consumer.RecordedClass");
        Class<?> recordedThread = Class.forName("jdk.jfr.consumer.RecordedThread");
        Class<?> eventType = Class.forName("jdk.jfr.EventType");
        Method readAll = recordingFile.getMethod("readAllEvents", Path.class);
        Method getEventType = event.getMethod("getEventType");
        Method typeName = eventType.getMethod("getName");
        Method getThread = recordedObject.getMethod("getThread", String.class);
        Method javaName = recordedThread.getMethod("getJavaName");
        Method stackTrace = event.getMethod("getStackTrace");
        Method frames = trace.getMethod("getFrames");
        Method getMethod = frame.getMethod("getMethod");
        Method methodName = method.getMethod("getName");
        Method methodType = method.getMethod("getType");
        Method className = recordedClass.getMethod("getName");

        Map<String, Long> self = new HashMap<>();
        Map<String, Long> inclusive = new HashMap<>();
        long samples = 0, javaSamples = 0, nativeSamples = 0;
        for (Object record : (List<?>) readAll.invoke(null, file.toPath())) {
            Object type = typeName.invoke(getEventType.invoke(record));
            boolean isNative = "jdk.NativeMethodSample".equals(type);
            if (!isNative && !"jdk.ExecutionSample".equals(type)) continue;
            if (thread != null) {
                Object sampled = getThread.invoke(record, "sampledThread");
                if (sampled == null || !thread.equals(javaName.invoke(sampled))) continue;
            }
            Object stack = stackTrace.invoke(record);
            if (stack == null) continue;
            samples++;
            if (isNative) nativeSamples++;
            else javaSamples++;
            Set<String> onThisStack = new HashSet<>();
            boolean first = true;
            for (Object f : (List<?>) frames.invoke(stack)) {
                Object m = getMethod.invoke(f);
                String name = className.invoke(methodType.invoke(m)) + "." + methodName.invoke(m);
                if (first) self.merge(name, 1L, Long::sum);
                first = false;
                if (onThisStack.add(name)) inclusive.merge(name, 1L, Long::sum);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", "cpu");
        out.put("path", file.getAbsolutePath());
        out.put("thread", thread == null ? "all" : thread);
        out.put("samples", samples);
        out.put("javaSamples", javaSamples);
        out.put("nativeSamples", nativeSamples);
        out.put(
            "note",
            "JFR only samples threads running Java or native code. Time sleeping, parked or blocked isn't counted, use mode wall for where the time goes.");
        out.put("self", ranked(self, samples, top));
        out.put("inclusive", ranked(inclusive, samples, top));
        return out;
    }

    static List<Object> ranked(Map<String, Long> counts, long samples, int top) {
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()));
        List<Object> out = new ArrayList<>();
        for (Map.Entry<String, Long> entry : sorted.subList(0, Math.min(top, sorted.size()))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("method", entry.getKey());
            row.put("samples", entry.getValue());
            row.put("percent", samples == 0 ? 0.0 : entry.getValue() * 100.0 / samples);
            out.add(row);
        }
        return out;
    }
}
