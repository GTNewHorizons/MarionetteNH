package com.gtnewhorizons.marionettenh.compat.angelica;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;

import com.gtnewhorizons.marionettenh.log.LineFollower;
import com.gtnewhorizons.marionettenh.log.LogReader;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/**
 * Runs Angelica's own Flyby benchmark and hands back what it measured. By reflection so Marionette loads without
 * Angelica. The methods used are the same in 2.2.15, 2.2.32 and 2.2.52. The numbers only go to the log, so they are
 * read from there.
 */
public final class AngelicaFlyby implements Deferred {

    private static final String RUNNER = "com.gtnewhorizons.angelica.debug.flyby.FlybyRunner";
    private static final String ROUTE = "com.gtnewhorizons.angelica.debug.flyby.FlybyRoute";
    private static final String PROPERTIES = "com.gtnewhorizons.angelica.config.SystemProperties";
    /** Ticks Flyby holds still for after the run, before it puts the player back. */
    private static final int SETTLE_TICKS = 40;
    /** How long the summary may take to reach the log once Flyby is done. */
    private static final long LOG_GRACE_MS = 3_000;
    private static final int READ_BYTES = 4 * 1024 * 1024;

    private final Object runner;
    private final Method isActive;
    private final LineFollower log;
    private final FlybySummary summary = new FlybySummary();
    private final Map<String, Object> out = new LinkedHashMap<>();
    private final long deadline;
    private final EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
    private final double x = player.posX;
    private final double y = player.posY;
    private final double z = player.posZ;
    private final float yaw = player.rotationYaw;
    private final float pitch = player.rotationPitch;
    private long doneAt;

    private AngelicaFlyby(Map<String, Object> args, File gameDir) throws ReflectiveOperationException {
        ClassLoader loader = AngelicaFlyby.class.getClassLoader();
        Class<?> runnerClass;
        try {
            runnerClass = Class.forName(RUNNER, true, loader);
        } catch (ClassNotFoundException e) {
            throw new CommandException(
                "needs_angelica",
                "Angelica is not loaded, or it is too old to have Flyby. perf measures without it");
        }
        if (!Boolean.TRUE.equals(
            Class.forName(PROPERTIES, true, loader)
                .getMethod("debugTooling")
                .invoke(null))) {
            throw new CommandException(
                "tooling_off",
                "Angelica's debug tooling is off, which Flyby is part of. Relaunch with --jvm -Dangelica.debug.tooling=true");
        }
        runner = runnerClass.getField("INSTANCE")
            .get(null);
        isActive = runnerClass.getMethod("isActive");
        if (active()) throw new CommandException("busy", "a flyby is already running");

        Class<?> routeClass = Class.forName(ROUTE, true, loader);
        String id = (String) args.get("route");
        Object route = routeClass.getMethod("byId", String.class)
            .invoke(null, id);
        if (route == null) throw new CommandException("bad_args", "this Angelica has no route " + id);
        int length = args.containsKey("length") ? ((Number) args.get("length")).intValue()
            : (Integer) routeClass.getMethod("defaultLength")
                .invoke(route);
        double speed = args.containsKey("speed") ? ((Number) args.get("speed")).doubleValue() : 0;
        int warmup = ((Number) args.get("warmup")).intValue();
        double timeout = ((Number) args.get("timeout")).doubleValue();
        int ticks = (Integer) routeClass.getMethod("toTicks", int.class, double.class)
            .invoke(route, length, speed);
        // It goes by ticks, so how long it takes is known now rather than when the timeout has gone by
        double seconds = ((double) warmup + ticks + SETTLE_TICKS) / 20;
        if (seconds >= timeout) {
            throw new CommandException(
                "bad_args",
                "this flyby takes about " + Math.round(seconds)
                    + "s and has "
                    + Math.round(timeout)
                    + "s. Give it a shorter --length or --warmup, or a longer --timeout, in the background if your shell call has a limit");
        }

        out.put("route", id);
        out.put("length", (long) length);
        out.put(
            "unit",
            routeClass.getMethod("lengthUnit")
                .invoke(route));
        out.put("ticks", (long) ticks);
        out.put("warmupTicks", (long) warmup);
        log = new LineFollower(
            LogReader.liveLogs(gameDir)
                .get(0),
            LogReader.cursor(gameDir));
        deadline = System.currentTimeMillis() + (long) (timeout * 1000);
        runnerClass.getMethod("start", routeClass, int.class, int.class, double.class)
            .invoke(runner, route, length, warmup, speed);
    }

    public static Deferred run(Map<String, Object> args, File gameDir, boolean frozen)
        throws ReflectiveOperationException {
        if (Minecraft.getMinecraft().theWorld == null) throw new CommandException("no_world", "not in a world");
        if (frozen) throw new CommandException("frozen", "flyby moves by ticks, so run tick-unfreeze first");
        return new AngelicaFlyby(args, gameDir);
    }

    private boolean active() throws ReflectiveOperationException {
        return (Boolean) isActive.invoke(runner);
    }

    /** Only looks once a tick, and at the log only after the run, so it adds nothing to the frames being measured. */
    @Override
    public Object poll(Phase phase) throws ReflectiveOperationException, IOException {
        if (phase != Phase.CLIENT_END) return null;
        long now = System.currentTimeMillis();
        if (active()) {
            if (now > deadline) throw new CommandException("timeout", "the flyby did not finish in time");
            return null;
        }
        if (doneAt == 0) doneAt = now;
        readLog();
        if (!summary.complete()) {
            if (now - doneAt < LOG_GRACE_MS) return null;
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("warnings", summary.warnings());
            throw new CommandException(
                "cancelled",
                "the flyby stopped without a summary, it was cancelled or the world was left",
                detail);
        }
        out.putAll(summary.toReply());
        out.put(
            "worldSavingOff",
            runner.getClass()
                .getMethod("worldChangesDiscarded")
                .invoke(null));
        return out;
    }

    private void readLog() throws IOException {
        long before;
        do {
            before = log.offset();
            for (String line : log.read(READ_BYTES)) summary.add(line);
        } while (log.offset() > before);
    }

    /**
     * Flyby puts back the camera, the frame cap and the rest it changed, but leaves the player where it got to. The
     * next run has to start from the same spot to compare.
     */
    @Override
    public void cancel() {
        try {
            if (!active()) return;
            runner.getClass()
                .getMethod("cancel")
                .invoke(runner);
            if (Minecraft.getMinecraft().thePlayer != player) return;
            player.motionX = player.motionY = player.motionZ = 0;
            player.setPositionAndRotation(x, y, z, yaw, pitch);
        } catch (ReflectiveOperationException e) {
            // Nothing more to do, it ends by itself
        }
    }
}
