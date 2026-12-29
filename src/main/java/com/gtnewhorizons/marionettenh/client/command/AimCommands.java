package com.gtnewhorizons.marionettenh.client.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.client.input.BlockAim;
import com.gtnewhorizons.marionettenh.common.world.Coordinates;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** Looking around, and use and attack on what the crosshair is on. */
final class AimCommands extends ClientCommands {

    private final ServerSideCommands server;

    AimCommands(ClientRuntime runtime, ServerSideCommands server) {
        super(runtime);
        this.server = server;
    }

    Object look(Map<String, Object> args) {
        if (mc.thePlayer == null) throw new CommandException("no_player", "not in a world");
        float yaw = mc.thePlayer.rotationYaw;
        float pitch = mc.thePlayer.rotationPitch;
        if (args.containsKey("x") || args.containsKey("y") || args.containsKey("z")) {
            if (!args.containsKey("x") || !args.containsKey("y") || !args.containsKey("z")) {
                throw new CommandException("bad_args", "x, y and z go together");
            }
            // From where the game's raytrace starts, which on a client is posY already.
            net.minecraft.util.Vec3 eye = mc.thePlayer.getPosition(1.0F);
            double dx = (Double) args.get("x") - eye.xCoord;
            double dy = (Double) args.get("y") - eye.yCoord;
            double dz = (Double) args.get("z") - eye.zCoord;
            yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
            pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        }
        if (args.containsKey("yaw")) yaw = Coordinates.yaw((Double) args.get("yaw"));
        if (args.containsKey("pitch")) pitch = ((Double) args.get("pitch")).floatValue();
        mc.thePlayer.rotationYaw = yaw;
        mc.thePlayer.prevRotationYaw = yaw;
        mc.thePlayer.rotationPitch = pitch;
        mc.thePlayer.prevRotationPitch = pitch;
        long waitUntil = runtime.clientTicks() + 2;
        float finalYaw = yaw;
        float finalPitch = pitch;
        return (Deferred) phase -> {
            if (phase != Phase.RENDER_END || runtime.clientTicks() < waitUntil) return null;
            Map<String, Object> out = map("yaw", (double) finalYaw);
            out.put("pitch", (double) finalPitch);
            out.put("target", target());
            return out;
        };
    }

    final class WorldClickTask implements Deferred {

        private static final int WITH_SETTLE_TICKS = 4;
        /** Long enough for the slow ticks of a big pack that has only just loaded. */
        private static final double SETTLE_SECONDS = 30;

        private final boolean use;
        /** What the game's controls have it on: a key, or a mouse button below zero. */
        private final int code;
        private final int holdTicks;
        /** The block to click, or null to click whatever the crosshair is on. */
        private final BlockAim aim;
        private final boolean move;
        private int stage;
        private long waitUntil;
        private boolean forcedFocus;
        private Map<String, Object> targetBefore;
        private Deferred moving;
        private double[] spot;
        private Map<String, Object> moved;
        private long arriveBy;
        private final List<String> withNames = new ArrayList<>();
        private final List<Integer> withCodes = new ArrayList<>();
        private boolean withHeld;
        /** Waits for the server to catch up before the click, null when there is nothing to wait for. */
        private Sync settling;
        private Object settledMs;

        WorldClickTask(boolean use, Map<String, Object> args) {
            if (mc.thePlayer == null) throw new CommandException("no_player", "not in a world");
            if (mc.currentScreen != null)
                throw new CommandException("screen_open", "close " + screenName() + " first, with close");
            this.use = use;
            net.minecraft.client.settings.KeyBinding binding = !use ? mc.gameSettings.keyBindAttack
                : Boolean.TRUE.equals(args.get("pick")) ? mc.gameSettings.keyBindPickBlock
                    : mc.gameSettings.keyBindUseItem;
            code = binding.getKeyCode();
            if (code == 0) {
                throw new CommandException(
                    "unbound",
                    binding.getKeyDescription() + " has no key in this game's controls, bind gives it one");
            }
            this.holdTicks = intArg(args, "ticks");
            boolean any = args.containsKey("x") || args.containsKey("y") || args.containsKey("z");
            if (any && !(args.containsKey("x") && args.containsKey("y") && args.containsKey("z"))) {
                throw new CommandException("bad_args", "x, y and z go together");
            }
            if (!any && (args.containsKey("side") || Boolean.TRUE.equals(args.get("move")))) {
                throw new CommandException("bad_args", "side and move need the block's x, y and z");
            }
            this.aim = any
                ? new BlockAim(
                    mc,
                    intArg(args, "x"),
                    intArg(args, "y"),
                    intArg(args, "z"),
                    BlockAim.side(args.get("side")))
                : null;
            this.move = Boolean.TRUE.equals(args.get("move"));
            ClickTask.parseWith(args, withNames, withCodes);
            // Another program may have changed a dedicated server, which this end can't know. A frozen or paused server
            // never answers, and tick-step wants the click queued before it.
            boolean wanted = Boolean.TRUE.equals(args.get("settle"))
                && (runtime.settling.needed() || !mc.isSingleplayer());
            if (wanted && !runtime.ticks.frozen() && !mc.isGamePaused())
                settling = new Sync(runtime, 1, SETTLE_SECONDS);
        }

        @Override
        public Object poll(Phase phase) throws Exception {
            if (settling != null) {
                Map<String, Object> done = (Map<String, Object>) settling.poll(phase);
                if (done == null) return null;
                settling = null;
                settledMs = done.get("ms");
                // What came before can have opened one by now, and the click would go to it instead of the world
                if (mc.currentScreen != null) {
                    throw new CommandException("screen_open", "close " + screenName() + " first, with close");
                }
            }
            if (moving != null) {
                Object done = moving.poll(phase);
                if (done == null) return null;
                moving = null;
                moved = (Map<String, Object>) done;
                arriveBy = runtime.clientTicks() + 40;
            }
            if (phase != Phase.RENDER_START) return null;
            long tick = runtime.clientTicks();
            switch (stage) {
                case 0:
                    if (!runtime.input.acquire(this)) return null;
                    if (aim != null && !aimed(tick)) return null;
                    if (!withCodes.isEmpty() && !withHeld) {
                        // Let the server hear about the sneak before the click, then aim again from the lower eyes.
                        holdWith(true);
                        waitUntil = tick + WITH_SETTLE_TICKS;
                        return null;
                    }
                    if (tick < waitUntil) return null;
                    targetBefore = target();
                    // Holding attack only counts while the game thinks it has focus, and an agent's window often
                    // doesn't.
                    if (!mc.inGameHasFocus) {
                        forcedFocus = true;
                        mc.inGameHasFocus = true;
                    }
                    press(true);
                    waitUntil = tick + holdTicks;
                    stage = 1;
                    return null;
                case 1:
                    if (tick < waitUntil) return null;
                    press(false);
                    waitUntil = tick + 2;
                    stage = 2;
                    return null;
                default:
                    if (tick < waitUntil) return null;
                    cancel();
                    Map<String, Object> out = map("targetBefore", targetBefore);
                    out.put("targetAfter", target());
                    out.put("screen", screenName());
                    if (!withNames.isEmpty()) out.put("with", withNames);
                    if (settledMs != null) out.put("settledMs", settledMs);
                    if (moved != null)
                        out.put("movedTo", Arrays.asList(moved.get("x"), moved.get("y"), moved.get("z")));
                    runtime.event(use ? "use" : "attack", out);
                    return out;
            }
        }

        /**
         * Puts the crosshair on the block, moving the player first with --move when it can't be clicked from here.
         * False while a move is still under way. Throws wrong_target when it can't be done.
         */
        private boolean aimed(long tick) {
            if (spot != null) {
                if (moved == null) return false;
                boolean there = Math.abs(mc.thePlayer.posX - spot[0]) < 0.01
                    && Math.abs(mc.thePlayer.posY - spot[1]) < 0.01
                    && Math.abs(mc.thePlayer.posZ - spot[2]) < 0.01;
                if (!there && tick < arriveBy) return false;
            }
            Map<String, Object> miss = aim.aim();
            if (miss == null) return true;
            if (move && spot == null) {
                spot = aim.spot();
                if (spot != null) {
                    if (mc.thePlayer.capabilities.allowFlying && !mc.thePlayer.capabilities.isFlying) {
                        mc.thePlayer.capabilities.isFlying = true;
                        mc.thePlayer.sendPlayerAbilities();
                    }
                    Map<String, Object> to = map("x", spot[0]);
                    to.put("y", spot[1] - spot[3]);
                    to.put("z", spot[2]);
                    moving = (Deferred) server.teleport(to);
                    return false;
                }
                miss.put("reason", miss.get("reason") + ", and there is no free spot in reach with a clear view of it");
            }
            throw new CommandException("wrong_target", missMessage(miss), miss);
        }

        private String missMessage(Map<String, Object> miss) {
            String block = miss.get("block") + " at " + aim.x + " " + aim.y + " " + aim.z;
            if (aim.side >= 0) block = "the " + BlockAim.SIDES[aim.side] + " face of " + block;
            Object hit = miss.get("hit");
            String on = hit == null ? "nothing"
                : ((Map<?, ?>) hit).get("block") != null ? ((Map<?, ?>) hit).get("block") + " at "
                    + ((Map<?, ?>) hit).get("x")
                    + " "
                    + ((Map<?, ?>) hit).get("y")
                    + " "
                    + ((Map<?, ?>) hit).get("z")
                    + " ("
                    + ((Map<?, ?>) hit).get("side")
                    + ")" : "the entity " + ((Map<?, ?>) hit).get("name");
            String message = "can't put the crosshair on " + block + ", it lands on " + on + ": " + miss.get("reason");
            if ("out of reach".equals(miss.get("reason"))) {
                message += " (" + miss.get("distance") + " blocks, reach " + miss.get("reach") + ")";
            }
            return move ? message + ". Nothing was clicked"
                : message + ". Nothing was clicked, --move goes somewhere it can be";
        }

        private void press(boolean down) {
            if (code < 0) runtime.input.button(code + 100, down);
            else runtime.input.key(code, '\0', down);
        }

        private void holdWith(boolean down) {
            withHeld = down;
            for (int code : withCodes) {
                if (!down) runtime.input.unhold(code);
                runtime.input.key(code, '\0', down);
                if (down) runtime.input.hold(code);
            }
        }

        @Override
        public void cancel() {
            if (settling != null) {
                settling.cancel();
                settling = null;
            }
            if (moving != null) {
                moving.cancel();
                moving = null;
            }
            if (stage == 1) {
                // Given up on mid click: with no button up the player goes on mining or using for good
                press(false);
                stage = 2;
            }
            if (withHeld) holdWith(false);
            if (forcedFocus) {
                mc.inGameHasFocus = false;
                forcedFocus = false;
            }
            runtime.input.release(this);
        }
    }
}
