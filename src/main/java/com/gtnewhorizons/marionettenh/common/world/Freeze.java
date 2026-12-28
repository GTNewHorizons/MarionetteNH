package com.gtnewhorizons.marionettenh.common.world;

import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import cpw.mods.fml.relauncher.ReflectionHelper;

/**
 * Vanilla stops ticking a dimension's entities and tile entities a minute after its last player and chunk ticket are
 * gone. Everything still answers, so a machine there looks broken rather than paused.
 */
public final class Freeze {

    /** WorldServer.updateEntities' own limit, in ticks. */
    private static final int LIMIT = 1200;
    static final String HINT = "dimension %d has no players and no chunk tickets, so its entities and tile entities"
        + " stopped ticking. chunk-load keeps it going";

    private Freeze() {}

    public static boolean frozen(World world) {
        if (!(world instanceof WorldServer server)) return false;
        if (!server.playerEntities.isEmpty() || !server.getPersistentChunks()
            .isEmpty()) return false;
        try {
            Integer idle = ReflectionHelper
                .getPrivateValue(WorldServer.class, server, "updateEntityTick", "field_80004_Q");
            return idle != null && idle >= LIMIT;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** What to tell the caller about a frozen dimension, or null when it's ticking. */
    public static String hint(World world) {
        if (TickFreeze.frozen()) return TickFreeze.HINT;
        return frozen(world) ? String.format(HINT, world.provider.dimensionId) : null;
    }

    /** Called each tick by a command that waits on something in the world, so it doesn't stop halfway. */
    public static void keepTicking(World world) {
        if (world instanceof WorldServer server) server.resetUpdateEntityTick();
    }
}
