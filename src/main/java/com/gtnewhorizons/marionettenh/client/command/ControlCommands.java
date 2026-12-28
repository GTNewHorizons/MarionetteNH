package com.gtnewhorizons.marionettenh.client.command;

import java.util.Map;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.client.WindowTitle;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** Freezing and stepping time, the input lock and the window title. */
final class ControlCommands extends ClientCommands {

    ControlCommands(ClientRuntime runtime) {
        super(runtime);
    }

    /** Playing on a server, whose world is the one to freeze. */
    private boolean onServer() {
        return mc.theWorld != null && !mc.isSingleplayer();
    }

    private void requireWorld() {
        if (mc.theWorld == null) {
            throw new CommandException("needs_singleplayer", "tick control needs a world");
        }
    }

    Object tickFreeze(Map<String, Object> args) {
        if (onServer()) return server("tick-freeze", args);
        requireWorld();
        runtime.ticks.freeze();
        Map<String, Object> out = map("frozen", Boolean.TRUE);
        out.put("worldTime", mc.theWorld.getTotalWorldTime());
        runtime.event("tick_freeze", out);
        return out;
    }

    Object inputLock(Map<String, Object> args) {
        boolean on = !Boolean.TRUE.equals(args.get("off"));
        runtime.setInputLock(on);
        runtime.event(on ? "input_lock" : "input_unlock", map());
        Map<String, Object> out = map("inputLocked", on);
        out.put("mouseGrabbed", org.lwjgl.input.Mouse.isGrabbed());
        return out;
    }

    Object windowTitle(Map<String, Object> args) {
        String before = org.lwjgl.opengl.Display.getTitle();
        String text = (String) args.get("text");
        if (text == null) return map("title", before);
        if (text.trim()
            .isEmpty()) throw new CommandException("bad_args", "an empty title can't tell anyone whose game it is");
        WindowTitle.set(text.trim());
        Map<String, Object> out = map("title", org.lwjgl.opengl.Display.getTitle());
        out.put("before", before);
        return out;
    }

    Object tickUnfreeze(Map<String, Object> args) {
        if (onServer()) return server("tick-unfreeze", args);
        runtime.ticks.unfreeze();
        runtime.event("tick_unfreeze", map());
        return map("frozen", Boolean.FALSE);
    }

    Object tickStep(Map<String, Object> args) {
        if (onServer()) return server("tick-step", args);
        requireWorld();
        if (!runtime.ticks.frozen()) throw new CommandException("not_frozen", "call tick-freeze first");
        if (mc.currentScreen != null && mc.currentScreen.doesGuiPauseGame()) {
            throw new CommandException("game_paused", "close the pause screen first, a paused server does not tick");
        }
        int ticks = intArg(args, "ticks");
        int serverStart = runtime.ticks.serverTicksDone();
        int clientStart = runtime.ticks.clientTicksDone();
        Long before = serverWorldTime();
        long deadline = System.currentTimeMillis() + (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        runtime.ticks.step(ticks);
        return (Deferred) phase -> {
            if (phase != Phase.CLIENT_END) return null;
            boolean done = runtime.ticks.serverTicksDone() - serverStart >= ticks
                && runtime.ticks.clientTicksDone() - clientStart >= ticks;
            if (!done) {
                if (System.currentTimeMillis() > deadline) throw new CommandException("timeout", "step did not finish");
                return null;
            }
            Map<String, Object> out = map("ticks", (long) ticks);
            out.put("serverTimeBefore", before);
            out.put("serverTimeAfter", serverWorldTime());
            return out;
        };
    }
}
