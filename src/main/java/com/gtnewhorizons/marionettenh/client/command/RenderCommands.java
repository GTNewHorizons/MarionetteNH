package com.gtnewhorizons.marionettenh.client.command;

import java.io.File;
import java.util.Map;
import java.util.regex.Pattern;

import net.minecraft.inventory.Slot;
import net.minecraft.util.ScreenShotHelper;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.client.render.RenderDocCapture;
import com.gtnewhorizons.marionettenh.client.render.RenderTrace;
import com.gtnewhorizons.marionettenh.common.command.CommonCommands;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;
import com.gtnewhorizons.marionettenh.util.ImageDiff;
import com.gtnewhorizons.marionettenh.util.PixelCount;

/** screenshot, render-list and capture-frame. */
final class RenderCommands extends ClientCommands {

    RenderCommands(ClientRuntime runtime) {
        super(runtime);
    }

    private static final int HOVER_SETTLE_FRAMES = 4;

    static int[] hoverPoint(String arg) {
        if (arg == null) return null;
        String[] parts = arg.split(",");
        try {
            if (parts.length == 2)
                return new int[] { Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()) };
        } catch (NumberFormatException ignored) {}
        throw new CommandException("bad_args", "hover wants x,y in GUI pixels, got " + arg);
    }

    Object screenshot(Map<String, Object> args) {
        String name = (String) args.get("name");
        if (name == null) name = "marionette-" + CommonCommands.uniqueStamp();
        if (!SAFE_NAME.matcher(name)
            .matches()) throw new CommandException("bad_args", "bad screenshot name: " + name);
        String fileName = name + ".png";
        File file = new File(new File(mc.mcDataDir, "screenshots"), fileName);
        boolean clean = Boolean.TRUE.equals(args.get("clean"));
        String diffName = (String) args.get("diff");
        File against = null;
        if (diffName != null) {
            if (!SAFE_NAME.matcher(diffName)
                .matches()) throw new CommandException("bad_args", "bad screenshot name: " + diffName);
            against = new File(new File(mc.mcDataDir, "screenshots"), diffName + ".png");
            if (against.equals(file))
                throw new CommandException("bad_args", "diff against a different name than this shot's");
            if (!against.isFile()) throw new CommandException("not_found", "no earlier screenshot at " + against);
        }
        final File againstFile = against;
        final int[] hover = Boolean.TRUE.equals(args.get("no-hover")) ? new int[] { 0, 0 }
            : hoverPoint((String) args.get("hover"));
        PixelCount.Spec counting;
        try {
            counting = PixelCount.spec(args);
        } catch (IllegalArgumentException e) {
            throw new CommandException("bad_args", e.getMessage());
        }
        return new Deferred() {

            private boolean saved;
            private int waited;
            private int settleFrames = clean ? 2 : 0;
            private boolean hudWasHidden;
            private boolean hudChanged;
            private String screen;
            private boolean menuOpen;
            private Slot hovered;
            private boolean hovering;
            // The first frames after a move can still draw the mouse where it was.
            private int hoverFrames = HOVER_SETTLE_FRAMES;

            private void restoreHud() {
                if (!hudChanged) return;
                hudChanged = false;
                mc.gameSettings.hideGUI = hudWasHidden;
            }

            private void stopHovering() {
                if (!hovering) return;
                hovering = false;
                runtime.input.release(this);
            }

            @Override
            public void cancel() {
                restoreHud();
                stopHovering();
            }

            @Override
            public Object poll(Phase phase) {
                if (hover != null && !hovering && !saved) {
                    if (phase != Phase.RENDER_START || !runtime.input.acquire(this)) return null;
                    if (mc.currentScreen == null) throw new CommandException("no_screen", "hover needs an open screen");
                    hovering = true;
                    runtime.input.pin(rawX(hover[0]), rawY(hover[1]));
                    return null;
                }
                if (phase != Phase.RENDER_END) return null;
                if (hovering && hoverFrames > 0) {
                    hoverFrames--;
                    return null;
                }
                if (clean && !saved && settleFrames > 0) {
                    if (!hudChanged) {
                        hudChanged = true;
                        hudWasHidden = mc.gameSettings.hideGUI;
                        mc.gameSettings.hideGUI = true;
                    }
                    settleFrames--;
                    return null;
                }
                if (!saved) {
                    saved = true;
                    screen = screenName();
                    menuOpen = mc.currentScreen instanceof net.minecraft.client.gui.GuiChat
                        || mc.currentScreen instanceof net.minecraft.client.gui.GuiIngameMenu;
                    hovered = StateCommands.hoveredSlot(mc.currentScreen);
                    file.delete();
                    ScreenShotHelper
                        .saveScreenshot(mc.mcDataDir, fileName, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
                    restoreHud();
                    stopHovering();
                    runtime.event("screenshot", map("path", file.getAbsolutePath()));
                }
                if (!file.isFile() || file.length() == 0) {
                    // Some packs write screenshots on another thread.
                    if (++waited > 600) throw new CommandException("failed", "no screenshot file appeared: " + file);
                    return null;
                }
                Map<String, Object> out = map("path", file.getAbsolutePath());
                out.put("width", (long) mc.displayWidth);
                out.put("height", (long) mc.displayHeight);
                out.put("bytes", file.length());
                out.put("screen", screen);
                // A chat or menu left open by accident spoils a whole batch of comparison shots, and a click leaves the
                // mouse on its slot, where the tooltip hides the stack the shot was for. Any other screen was most
                // likely the point of the shot, and screen names it.
                if (hovered != null && hovered.getHasStack()) {
                    out.put("hoveredSlot", (long) hovered.slotNumber);
                    out.put(
                        "warning",
                        "the mouse is on slot " + hovered.slotNumber
                            + ", so its tooltip is in the shot, --no-hover moves it off first");
                } else if (menuOpen) {
                    out.put("warning", screen + " was open, so it's in the shot");
                }
                if (counting != null) {
                    java.awt.image.BufferedImage image;
                    try {
                        image = javax.imageio.ImageIO.read(file);
                    } catch (java.io.IOException e) {
                        image = null;
                    }
                    // Written on another thread in some packs, so a half written file reads as broken. Try again.
                    if (image == null) {
                        if (++waited > 600) throw new CommandException("failed", "could not read the screenshot back");
                        return null;
                    }
                    try {
                        out.put("count", PixelCount.count(image, counting));
                    } catch (IllegalArgumentException e) {
                        throw new CommandException("bad_args", e.getMessage());
                    }
                }
                if (againstFile != null) {
                    java.awt.image.BufferedImage now;
                    java.awt.image.BufferedImage before;
                    try {
                        now = javax.imageio.ImageIO.read(file);
                        before = javax.imageio.ImageIO.read(againstFile);
                    } catch (java.io.IOException e) {
                        now = null;
                        before = null;
                    }
                    if (now == null) {
                        if (++waited > 600) throw new CommandException("failed", "could not read the screenshot back");
                        return null;
                    }
                    if (before == null) throw new CommandException("failed", "could not read " + againstFile);
                    boolean sameSize = now.getWidth() == before.getWidth() && now.getHeight() == before.getHeight();
                    java.awt.image.BufferedImage marked = sameSize
                        ? new java.awt.image.BufferedImage(
                            now.getWidth(),
                            now.getHeight(),
                            java.awt.image.BufferedImage.TYPE_INT_RGB)
                        : null;
                    Map<String, Object> diff = ImageDiff.compare(
                        now,
                        before,
                        intArg(args, "tolerance"),
                        marked,
                        ImageDiff.boxes((String) args.get("ignore"), "ignore"),
                        args.get("diff-region") == null ? null
                            : ImageDiff.boxes((String) args.get("diff-region"), "diff-region")
                                .get(0));
                    diff.put("against", againstFile.getAbsolutePath());
                    if (marked != null && !Boolean.TRUE.equals(diff.get("same"))) {
                        File image = new File(file.getParentFile(), fileName.replace(".png", "-diff.png"));
                        try {
                            javax.imageio.ImageIO.write(marked, "png", image);
                            diff.put("image", image.getAbsolutePath());
                        } catch (java.io.IOException e) {
                            diff.put("imageError", e.toString());
                        }
                    }
                    out.put("diff", diff);
                }
                return out;
            }
        };
    }

    Object renderList(Map<String, Object> args) {
        if (mc.theWorld == null) throw new CommandException("no_world", "not in a world");
        if (RenderTrace.active) throw new CommandException("busy", "a render-list is already recording");
        Pattern filter = CommonCommands.pattern(args, "class", 0);
        Double radius = (Double) args.get("radius");
        boolean stacks = Boolean.TRUE.equals(args.get("stack"));
        int frames = intArg(args, "frames");
        int limit = intArg(args, "limit");
        long deadline = System.currentTimeMillis() + (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        return new Deferred() {

            private boolean started;
            private int seen;

            @Override
            public Object poll(Phase phase) {
                // Whole frames only, from one frame's start to another's end.
                if (!started) {
                    if (phase != Phase.RENDER_START) return null;
                    RenderTrace.start(filter, radius, stacks);
                    started = true;
                    return null;
                }
                if (phase != Phase.RENDER_END) return null;
                if (++seen < frames) {
                    if (System.currentTimeMillis() > deadline) {
                        cancel();
                        throw new CommandException("timeout", "only " + seen + " frames were drawn");
                    }
                    return null;
                }
                RenderTrace.stop();
                return RenderTrace.result(seen, limit);
            }

            @Override
            public void cancel() {
                if (started) RenderTrace.stop();
            }
        };
    }

    Object captureFrame(Map<String, Object> args) throws ReflectiveOperationException {
        String name = (String) args.get("name");
        if (name == null) name = "marionette-" + CommonCommands.uniqueStamp();
        if (!SAFE_NAME.matcher(name)
            .matches()) throw new CommandException("bad_args", "bad capture name: " + name);
        RenderDocCapture renderDoc = RenderDocCapture.get();
        int frames = intArg(args, "frames");
        File dir = new File(new File(mc.mcDataDir, "marionette"), "captures");
        int before = renderDoc.trigger(dir, name, frames);
        long deadline = System.currentTimeMillis() + (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        return (Deferred) phase -> {
            if (phase != Phase.RENDER_END) return null;
            int now = renderDoc.count();
            if (now < before + frames) {
                if (System.currentTimeMillis() > deadline) {
                    throw new CommandException(
                        "timeout",
                        "RenderDoc made " + (now - before) + " of " + frames + " captures. Is the window minimised?");
                }
                return null;
            }
            Map<String, Object> out = map("paths", renderDoc.paths(before, now));
            out.put("frames", (long) frames);
            out.put("renderdoc", renderDoc.version);
            runtime.event("capture", out);
            return out;
        };
    }
}
