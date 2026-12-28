package com.gtnewhorizons.marionettenh.common.world;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.server.MinecraftServer;

import com.gtnewhorizons.marionettenh.MarionetteNH;
import com.gtnewhorizons.marionettenh.network.CommandException;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Runs whole extra server ticks after each real one, so slow processes (reactors, crops, long recipes) play out
 * faster. Every extra tick is a full MinecraftServer.tick(), FML tick events included, so tick handler driven systems
 * (AE2 grids, EnderIO conduit networks, ProjectRed gates) speed up together with tile entities and keep their timing
 * relative to each other. Works on a dedicated server and the integrated one.
 */
public final class TickWarp {

    /** A real tick stops adding extra ticks once it has spent this long, so the server still answers. */
    static final long BUDGET_NANOS = 45_000_000L;

    private static TickWarp instance;

    private volatile int speed = 1;
    /** The server the warp was set on. Another one is another world, which starts at normal speed. */
    private volatile MinecraftServer warpedServer;
    private boolean inWarp;
    private long ticksRun;
    private long extraNanos;
    private long windowStart = System.nanoTime();
    private long windowTicks;
    /** Negative until a whole window has been measured since the speed changed. */
    private volatile double tps = -1;

    private TickWarp() {}

    static synchronized TickWarp get() {
        if (instance == null) {
            instance = new TickWarp();
            FMLCommonHandler.instance()
                .bus()
                .register(instance);
        }
        return instance;
    }

    public static Object run(Map<String, Object> args) {
        TickWarp warp = get();
        if (args.containsKey("speed")) {
            int speed = ((Long) args.get("speed")).intValue();
            if (speed < 0) throw new CommandException("bad_args", "speed is 0 (as fast as possible) or more");
            warp.speed = speed;
            warp.warpedServer = MinecraftServer.getServer();
            warp.windowStart = System.nanoTime();
            warp.windowTicks = 0;
            warp.tps = -1;
            MarionetteNH.LOG.info("tick-warp speed {}", speed == 0 ? "max" : speed);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("speed", warp.speed == 0 ? "max" : warp.speed);
        // Null rather than 0 until two seconds have been measured, so a fresh setting doesn't read as a stall
        out.put("ticksPerSecond", warp.tps < 0 ? null : Math.round(warp.tps * 10) / 10.0);
        out.put("extraTicksRun", warp.ticksRun);
        out.put("msPerExtraTick", warp.ticksRun == 0 ? 0 : Math.round(warp.extraNanos / 1e4 / warp.ticksRun) / 100.0);
        return out;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        windowTicks++;
        long now = System.nanoTime();
        if (now - windowStart >= 2_000_000_000L) {
            tps = windowTicks * 1e9 / (now - windowStart);
            windowStart = now;
            windowTicks = 0;
        }
        // A step is exactly the ticks it was asked for
        if (inWarp || speed == 1 || TickFreeze.frozen()) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || !server.isServerRunning()) return;
        if (server != warpedServer) {
            // Left over from the last world, which nobody asked to warp this one
            speed = 1;
            MarionetteNH.LOG.info("tick-warp back to normal speed for a new server");
            return;
        }
        inWarp = true;
        long start = System.nanoTime();
        try {
            int max = speed == 0 ? Integer.MAX_VALUE : speed - 1;
            for (int i = 0; i < max && System.nanoTime() - start < BUDGET_NANOS; i++) {
                server.tick();
                ticksRun++;
            }
        } catch (Throwable t) {
            // Same as the pump: never be the thing that takes the server down.
            MarionetteNH.LOG.error("tick-warp failed, back to normal speed", t);
            speed = 1;
        } finally {
            extraNanos += System.nanoTime() - start;
            inWarp = false;
        }
    }
}
