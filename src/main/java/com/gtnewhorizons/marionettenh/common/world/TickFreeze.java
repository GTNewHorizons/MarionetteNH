package com.gtnewhorizons.marionettenh.common.world;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.server.MinecraftServer;

import com.gtnewhorizons.marionettenh.common.Reflect;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.ControlServer;
import com.gtnewhorizons.marionettenh.network.Dispatcher;

/**
 * Stops a dedicated server between two ticks. It has no pause menu to borrow, so its thread waits at the start of a
 * tick and only runs commands. Singleplayer has a freeze of its own that stops the client as well.
 */
public final class TickFreeze {

    public static final String HINT = "the server is frozen, tick-unfreeze lets it run again";

    private static final long SLEEP_MS = 2;

    private static volatile boolean frozen;

    private TickFreeze() {}

    public static boolean frozen() {
        return frozen;
    }

    /** On the server thread at the start of a tick. Comes back once the server may go on, or is stopping. */
    public static void holdTick(Runnable whileHeld) {
        MinecraftServer server = MinecraftServer.getServer();
        if (!frozen) return;
        while (frozen && server.isServerRunning()) {
            whileHeld.run();
            try {
                Thread.sleep(SLEEP_MS);
            } catch (InterruptedException e) {
                Thread.currentThread()
                    .interrupt();
                break;
            }
        }
        limitCatchingUp(server);
    }

    /** Vanilla makes up for lost time, but no more than two seconds of it unless it did so moments ago. */
    private static void limitCatchingUp(MinecraftServer server) {
        try {
            Field last = Reflect.field(MinecraftServer.class, "timeOfLastWarning", "field_71299_R");
            last.setLong(server, 0);
        } catch (IllegalAccessException | IllegalStateException e) {
            // Then it makes up for up to 15 seconds
        }
    }

    public static Object freeze(Map<String, Object> args) {
        frozen = true;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("frozen", Boolean.TRUE);
        out.put("worldTime", worldTime());
        int players = MinecraftServer.getServer()
            .getCurrentPlayerCount();
        if (players > 0) {
            out.put(
                "warning",
                players + " online. The server sends them nothing while it's frozen, so their games drop the"
                    + " connection after 20 seconds");
        }
        return out;
    }

    public static Object unfreeze(Map<String, Object> args) {
        frozen = false;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("frozen", Boolean.FALSE);
        return out;
    }

    /** Ties a freeze to the connection this comes in on. */
    public static Object unfreezeOnHangUp(Map<String, Object> args) {
        ControlServer.whenCallerHangsUp(() -> frozen = false);
        return Collections.emptyMap();
    }

    public static Object step(Map<String, Object> args) {
        if (!frozen) throw new CommandException("not_frozen", "call tick-freeze first");
        MinecraftServer server = MinecraftServer.getServer();
        int ticks = ((Long) args.get("ticks")).intValue();
        long before = worldTime();
        long started = System.nanoTime();
        double limitMs = ((Number) args.get("timeout")).doubleValue() * 1000;
        for (int done = 0; done < ticks; done++) {
            if (Dispatcher.callerGone()) throw new CommandException("cancelled", "the caller hung up");
            if ((System.nanoTime() - started) / 1e6 > limitMs) {
                throw new CommandException("timeout", "only " + done + " of " + ticks + " ticks ran in time");
            }
            server.tick();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ticks", (long) ticks);
        out.put("serverTimeBefore", before);
        out.put("serverTimeAfter", worldTime());
        out.put("ms", (System.nanoTime() - started) / 10_000 / 100.0);
        return out;
    }

    private static long worldTime() {
        return MinecraftServer.getServer().worldServers[0].getTotalWorldTime();
    }
}
