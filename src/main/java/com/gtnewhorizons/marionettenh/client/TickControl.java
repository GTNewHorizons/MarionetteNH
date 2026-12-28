package com.gtnewhorizons.marionettenh.client;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;

import com.gtnewhorizons.marionettenh.common.ReflectNames;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Freezes the world the way the pause menu does. The client gets the game's own paused flag, which leaves GUIs and
 * rendering alive. The integrated server thread parks at the start of its tick, the same place a paused singleplayer
 * game stops, so it also stops handling packets until a step or unfreeze.
 */
public final class TickControl {

    private final Minecraft mc = Minecraft.getMinecraft();
    private volatile boolean frozen;
    /** The integrated server the freeze is for, null when frozen in multiplayer. */
    private volatile MinecraftServer frozenServer;
    private final AtomicInteger serverBudget = new AtomicInteger();
    private final AtomicInteger clientBudget = new AtomicInteger();
    private final AtomicInteger serverDone = new AtomicInteger();
    private final AtomicInteger clientDone = new AtomicInteger();
    private final Runnable whileParked;
    /** Server thread only. */
    private boolean parked;

    /** whileParked runs on the server thread as it waits, so commands can still read the frozen world. */
    TickControl(Runnable whileParked) {
        this.whileParked = whileParked;
    }

    public boolean frozen() {
        return frozen;
    }

    public void freeze() {
        serverBudget.set(0);
        clientBudget.set(0);
        frozenServer = mc.getIntegratedServer();
        frozen = true;
    }

    public void unfreeze() {
        frozen = false;
    }

    /** Lets n more ticks through on both sides. */
    public void step(int n) {
        clientBudget.addAndGet(n);
        serverBudget.addAndGet(n);
    }

    public int serverTicksDone() {
        return serverDone.get();
    }

    public int clientTicksDone() {
        return clientDone.get();
    }

    /** Runs before the game looks at the paused flag in this tick. */
    public void onClientTickStart() {
        if (!frozen) return;
        if (mc.getIntegratedServer() != frozenServer) {
            // The world it froze is gone. Kept on, the next world's server never ticks and its join stalls
            unfreeze();
            return;
        }
        try {
            if (clientBudget.get() > 0) {
                clientBudget.decrementAndGet();
                ReflectNames.GAME_PAUSED.setBoolean(mc, false);
                clientDone.incrementAndGet();
            } else {
                ReflectNames.GAME_PAUSED.setBoolean(mc, true);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            if (frozen) serverDone.incrementAndGet();
            return;
        }
        // A tick that a script runs from in here must not wait for itself
        if (parked) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (frozen && server != frozenServer) unfreeze();
        while (frozen && serverBudget.get() <= 0 && server != null && server.isServerRunning()) {
            parked = true;
            try {
                whileParked.run();
            } finally {
                parked = false;
            }
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                Thread.currentThread()
                    .interrupt();
                return;
            }
        }
        if (frozen && serverBudget.get() > 0) serverBudget.decrementAndGet();
    }
}
