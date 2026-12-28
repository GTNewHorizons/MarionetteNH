package com.gtnewhorizons.marionettenh.common.script;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.network.CommandException;

class GameThreadTest {

    private volatile boolean stopped;
    private volatile boolean queueRuns = true;
    private final Thread server = new Thread(() -> {
        while (!stopped) {
            GameThread.SERVER.passed();
            if (queueRuns) GameThread.SERVER.runQueued();
            Thread.yield();
        }
    }, "test server");

    @BeforeEach
    void start() throws Exception {
        server.start();
        while (!onServer(() -> true)) Thread.yield();
    }

    @AfterEach
    void stop() throws InterruptedException {
        stopped = true;
        server.join();
    }

    private static boolean onServer(Script.Body<Boolean> body) {
        try {
            return GameThread.SERVER.call(body, soon());
        } catch (Throwable t) {
            return false;
        }
    }

    private static long soon() {
        return System.currentTimeMillis() + 5000;
    }

    @Test
    void codeRunsOnTheThreadAndItsFailureComesBack() throws Throwable {
        assertEquals(
            server,
            GameThread.SERVER.call(() -> GameThread.SERVER.call(Thread::currentThread, soon()), soon()));
        assertThrows(ArithmeticException.class, () -> GameThread.SERVER.call(() -> 1 / 0, soon()));
        GameThread.SERVER.await(3, soon());
    }

    @Test
    void codeThatCameTooLateNeverRuns() throws Throwable {
        AtomicBoolean ran = new AtomicBoolean();
        queueRuns = false;
        GameThread.SERVER.await(2, soon());
        CommandException thrown = assertThrows(
            CommandException.class,
            () -> GameThread.SERVER.call(() -> ran.getAndSet(true), System.currentTimeMillis() + 20));
        assertEquals("timeout", thrown.code);
        queueRuns = true;
        GameThread.SERVER.call(() -> true, soon());
        assertFalse(ran.get());
    }

    @Test
    void aGameThreadNeverWaitsForOneOrForItself() {
        assertThrows(IllegalStateException.class, () -> GameThread.SERVER.call(() -> {
            GameThread.SERVER.await(1, soon());
            return null;
        }, soon()));
        assertThrows(IllegalStateException.class, () -> GameThread.CLIENT.call(() -> null, soon()));
    }
}
