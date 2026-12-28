package com.gtnewhorizons.marionettenh.network;

import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.PatternSyntaxException;

import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;

/**
 * Moves commands from socket threads onto the client thread and back. Nothing here touches the game, the client thread
 * calls pump() from its tick and render hooks and everything a handler does happens inside that call.
 */
public final class Dispatcher {

    /** Where in the game loop a pump is happening. Commands that need a finished frame wait for RENDER_END. */
    public enum Phase {
        CLIENT_START,
        CLIENT_END,
        RENDER_START,
        RENDER_END
    }

    /** Runs a command on the client thread. Returns a JSON-able result, or a Deferred to keep going over frames. */
    public interface Handler {

        Object run(Map<String, Object> args) throws Exception;
    }

    /** Polled on the client thread at every phase until it returns a non-null result. */
    public interface Deferred {

        Object poll(Phase phase) throws Exception;

        /** Called once when the caller timed out or disconnected, so held resources get released. */
        default void cancel() {}
    }

    /**
     * Stops a command that is waiting when the game hits trouble, a death or crash screen say, rather than letting it
     * sit until its timeout. Only a client has one.
     */
    public interface Watchdog {

        /** Where the trouble stands as a command starts. Trouble its caller hasn't been told about counts as new. */
        long mark();

        /** The failure for trouble newer than the mark, or null. */
        CommandException troubleSince(long mark);
    }

    private static final class Job {

        final CommandSpec spec;
        final Map<String, Object> args;
        final CompletableFuture<Object> future = new CompletableFuture<>();
        Deferred deferred;
        long troubleMark;

        Job(CommandSpec spec, Map<String, Object> args) {
            this.spec = spec;
            this.args = args;
        }
    }

    /** The job whose handler is running on this thread. */
    private static final ThreadLocal<Job> RUNNING = new ThreadLocal<>();

    private final Map<String, Handler> handlers;
    private final ConcurrentLinkedQueue<Job> inbox = new ConcurrentLinkedQueue<>();
    private final List<Job> active = new ArrayList<>();
    private volatile long lastPumpMs;
    private Watchdog watchdog;

    public Dispatcher(Map<String, Handler> handlers) {
        this.handlers = new LinkedHashMap<>(handlers);
    }

    /** Before the first pump. */
    public void setWatchdog(Watchdog watchdog) {
        this.watchdog = watchdog;
    }

    public long lastPumpMs() {
        return lastPumpMs;
    }

    public CompletableFuture<Object> submit(CommandSpec spec, Map<String, Object> args) {
        Job job = new Job(spec, args);
        inbox.add(job);
        return job.future;
    }

    /** Client thread only. */
    public void pump(Phase phase) {
        lastPumpMs = System.currentTimeMillis();
        if (phase == Phase.RENDER_START || phase == Phase.CLIENT_END) {
            Job job;
            while ((job = inbox.poll()) != null) {
                start(job, phase);
            }
        }
        // poll() may start nothing new, but a deferred can finish and release the mouse for the next one in this pass.
        for (Iterator<Job> it = new ArrayList<>(active).iterator(); it.hasNext();) {
            Job job = it.next();
            if (job.future.isDone()) {
                cancelQuietly(job);
                active.remove(job);
                continue;
            }
            try {
                Object result = job.deferred.poll(phase);
                if (result != null) {
                    job.future.complete(result);
                    active.remove(job);
                    continue;
                }
                // After the poll, so a wait for the very screen that counts as trouble still gets its answer. Only on
                // the phases wait-for checks in, for the same reason.
                if (watchdog != null && (phase == Phase.CLIENT_END || phase == Phase.RENDER_START)) {
                    CommandException trouble = watchdog.troubleSince(job.troubleMark);
                    if (trouble != null) {
                        cancelQuietly(job);
                        job.future.completeExceptionally(trouble);
                        active.remove(job);
                    }
                }
            } catch (Throwable t) {
                cancelQuietly(job);
                job.future.completeExceptionally(t);
                active.remove(job);
            }
        }
    }

    private void start(Job job, Phase phase) {
        if (job.future.isDone()) return;
        Handler handler = handlers.get(job.spec.name);
        if (handler == null) {
            job.future.completeExceptionally(
                new CommandException(
                    "not_on_this_side",
                    job.spec.name + " needs a client, this is a dedicated server"));
            return;
        }
        // A handler that runs ticks pumps, which can start other jobs inside this one
        Job outer = RUNNING.get();
        RUNNING.set(job);
        try {
            if (watchdog != null) job.troubleMark = watchdog.mark();
            Object result = handler.run(job.args);
            if (result instanceof Deferred) {
                job.deferred = (Deferred) result;
                active.add(job);
            } else {
                job.future.complete(result);
            }
        } catch (Throwable t) {
            job.future.completeExceptionally(plain(t));
        } finally {
            if (outer == null) RUNNING.remove();
            else RUNNING.set(outer);
        }
    }

    /** Whether nobody waits for the handler running on this thread any more. For one with a long loop to stop. */
    public static boolean callerGone() {
        Job job = RUNNING.get();
        return job != null && job.future.isDone();
    }

    /** What the caller got wrong, rather than an internal error with a stack trace. */
    static Throwable plain(Throwable t) {
        if (t instanceof ArgException) return new CommandException("bad_args", t.getMessage());
        if (t instanceof PatternSyntaxException e) {
            return new CommandException("bad_args", "bad regex " + e.getPattern() + ": " + e.getDescription());
        }
        if (t instanceof NoSuchFileException e) return new CommandException("not_found", "no file " + e.getFile());
        if (t instanceof FileSystemException) return new CommandException("bad_file", t.getMessage());
        return t;
    }

    private static void cancelQuietly(Job job) {
        try {
            job.deferred.cancel();
        } catch (Throwable ignored) {
            // nothing more can be done for a job that is already going away
        }
    }
}
