package com.gtnewhorizons.marionettenh.common.script;

import java.lang.reflect.InvocationTargetException;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.gtnewhorizons.marionettenh.common.world.TickFreeze;
import com.gtnewhorizons.marionettenh.network.CommandException;

/** One of the game's own threads, for a script on a thread of its own to run code on and wait for. */
public final class GameThread {

    /** A pass is a tick. */
    public static final GameThread SERVER = new GameThread("server");
    /** A pass is a frame. */
    public static final GameThread CLIENT = new GameThread("client");

    private final String name;
    private final Queue<FutureTask<?>> queue = new ConcurrentLinkedQueue<>();
    private volatile Thread thread;
    private long passes;

    private GameThread(String name) {
        this.name = name;
    }

    /** On the thread itself, wherever it's safe for a script to touch the game. */
    public void runQueued() {
        FutureTask<?> task;
        while ((task = queue.poll()) != null) task.run();
    }

    /** On the thread itself, once a tick or frame, before anything else here. */
    public synchronized void passed() {
        thread = Thread.currentThread();
        passes++;
        notifyAll();
    }

    boolean isCurrent() {
        return Thread.currentThread() == thread;
    }

    <T> T call(Script.Body<T> body, long deadlineMs) throws Throwable {
        if (isCurrent()) return body.call();
        requireOther();
        FutureTask<T> task = new FutureTask<>(() -> {
            try {
                return body.call();
            } catch (Throwable t) {
                throw new InvocationTargetException(t);
            }
        });
        queue.add(task);
        try {
            return task.get(Math.max(1, deadlineMs - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw e.getCause()
                .getCause();
        } catch (TimeoutException e) {
            throw new CommandException("timeout", "the " + name + " thread didn't get to it in time");
        } finally {
            // Nothing to do once it has run. One still waiting must not run after the script is over
            task.cancel(false);
        }
    }

    synchronized void await(int count, long deadlineMs) throws InterruptedException {
        requireOther();
        long target = passes + count;
        while (passes < target) {
            long left = deadlineMs - System.currentTimeMillis();
            if (left <= 0) {
                throw new CommandException(
                    "timeout",
                    "the " + name
                        + " thread still had "
                        + (target - passes)
                        + " of "
                        + count
                        + " to go"
                        + (this == SERVER && TickFreeze.frozen() ? ", " + TickFreeze.HINT : ""));
            }
            wait(left);
        }
    }

    /**
     * One game thread waiting on another can hang both, as the client waits on the singleplayer server now and then.
     */
    private void requireOther() {
        if (thread == null || !thread.isAlive()) {
            throw new IllegalStateException("this game has no " + name + " thread running");
        }
        if (SERVER.isCurrent() || CLIENT.isCurrent()) {
            throw new IllegalStateException(
                "a script on a game thread can't wait for the " + name + " thread, run it with --thread own");
        }
    }
}
