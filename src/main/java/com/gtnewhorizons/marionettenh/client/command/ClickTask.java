package com.gtnewhorizons.marionettenh.client.command;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;

import org.lwjgl.input.Keyboard;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.client.input.KeyNames;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;
import com.gtnewhorizons.marionettenh.util.Json;

/** One click at a point on a screen, spread over the frames the game needs to see it. */
final class ClickTask extends ClientCommands implements Deferred {

    private static final int LSHIFT = 42;

    private final GuiScreen screen;
    private final Slot target;
    private final int guiX;
    private final int guiY;
    private final int button;
    private final boolean shift;
    private final int settleTicks;
    private final int clicks;
    /** Down and up in the same frame, so one tick reads both. */
    private final boolean quick;
    private final List<String> withNames = new ArrayList<>();
    private final List<Integer> withCodes = new ArrayList<>();
    private int clicksDone;
    private int stage;
    private long waitUntilTick;
    private int frames;
    private Map<Integer, String> before;
    private Object cursorBefore;
    private Object slotBefore;
    private String screenBefore;

    ClickTask(ClientRuntime runtime, GuiScreen screen, Slot target, int guiX, int guiY, int button, boolean shift,
        int settleTicks) {
        this(runtime, screen, target, guiX, guiY, button, shift, settleTicks, 1);
    }

    ClickTask(ClientRuntime runtime, GuiScreen screen, Slot target, int guiX, int guiY, int button, boolean shift,
        int settleTicks, int clicks) {
        this(runtime, screen, target, guiX, guiY, button, shift, settleTicks, clicks, false);
    }

    ClickTask(ClientRuntime runtime, GuiScreen screen, Slot target, int guiX, int guiY, int button, boolean shift,
        int settleTicks, int clicks, boolean quick) {
        super(runtime);
        this.screen = screen;
        this.target = target;
        this.guiX = guiX;
        this.guiY = guiY;
        this.button = button;
        this.shift = shift;
        this.settleTicks = settleTicks;
        this.clicks = clicks;
        this.quick = quick;
    }

    /** Holds the command's --with keys during the click. release lets go of them. */
    ClickTask with(Map<String, Object> args) {
        parseWith(args, withNames, withCodes);
        return this;
    }

    @Override
    public Object poll(Phase phase) throws Exception {
        if (phase != Phase.RENDER_START) return null;
        long tick = runtime.clientTicks();
        switch (stage) {
            case 0:
                if (!runtime.input.acquire(this)) return null;
                if (mc.currentScreen != screen) throw new CommandException("screen_changed", "the screen closed");
                screenBefore = screenName();
                if (target != null) {
                    before = slotSnapshot();
                    cursorBefore = item(mc.thePlayer.inventory.getItemStack());
                    slotBefore = item(target.getStack());
                }
                if (shift) runtime.input.hold(LSHIFT);
                for (int code : withCodes) runtime.input.hold(code);
                runtime.input.pin(rawX(guiX), rawY(guiY));
                stage = 1;
                return null;
            case 1:
                // Let a frame draw with the mouse there first, things like NEI update their hover state in draw.
                if (++frames < 2) return null;
                if (quick) {
                    // Both go in before the next tick reads the queue, and the button never shows as held
                    runtime.input.button(button, true);
                    runtime.input.button(button, false);
                    waitUntilTick = tick + 1;
                    stage = 3;
                    return null;
                }
                // Held as well as sent, GuiSlot lists poll Mouse.isButtonDown in drawScreen and ignore the event
                runtime.input.button(button, true);
                runtime.input.holdButton(button);
                waitUntilTick = tick + 1;
                stage = 2;
                return null;
            case 2:
                if (tick < waitUntilTick) return null;
                runtime.input.button(button, false);
                runtime.input.releaseButton(button);
                waitUntilTick = tick + 1;
                stage = 3;
                return null;
            case 3:
                // The frame that released already drew with the button up, which is all a double click needs
                if (++clicksDone < clicks) {
                    stage = 1;
                    return null;
                }
                if (tick < waitUntilTick) return null;
                waitUntilTick = tick + settleTicks;
                runtime.input.release(this);
                stage = 4;
                return null;
            default:
                if (tick < waitUntilTick) return null;
                return finish();
        }
    }

    private Object finish() {
        Map<String, Object> out = map();
        out.put("x", (long) guiX);
        out.put("y", (long) guiY);
        out.put("button", (long) button);
        out.put("shift", shift);
        if (!withNames.isEmpty()) out.put("with", withNames);
        if (clicks > 1) out.put("clicks", (long) clicks);
        out.put("screenBefore", screenBefore);
        out.put("screenAfter", screenName());
        if (target != null && mc.thePlayer != null) {
            out.put("slot", (long) target.slotNumber);
            out.put("slotBefore", slotBefore);
            out.put("slotAfter", item(target.getStack()));
            out.put("cursorBefore", cursorBefore);
            out.put("cursorAfter", item(mc.thePlayer.inventory.getItemStack()));
            if (mc.currentScreen == screen) out.put("changed", changedSlots());
        }
        runtime.event("click", out);
        return out;
    }

    private Map<Integer, String> slotSnapshot() {
        Map<Integer, String> snapshot = new LinkedHashMap<>();
        List<?> slots = ((GuiContainer) screen).inventorySlots.inventorySlots;
        for (int i = 0; i < slots.size(); i++) {
            snapshot.put(i, Json.write(item(((Slot) slots.get(i)).getStack())));
        }
        return snapshot;
    }

    private List<Object> changedSlots() {
        List<Object> changed = new ArrayList<>();
        Map<Integer, String> after = slotSnapshot();
        List<?> slots = ((GuiContainer) screen).inventorySlots.inventorySlots;
        for (Map.Entry<Integer, String> entry : after.entrySet()) {
            if (!entry.getValue()
                .equals(before.get(entry.getKey()))) {
                Map<String, Object> json = map("slot", (long) entry.getKey());
                json.put("item", item(((Slot) slots.get(entry.getKey())).getStack()));
                changed.add(json);
            }
        }
        return changed;
    }

    @Override
    public void cancel() {
        runtime.input.release(this);
    }

    /** The keys in a command's --with, as upper case names and as codes in the same order. */
    static void parseWith(Map<String, Object> args, List<String> names, List<Integer> codes) {
        if (!args.containsKey("with")) return;
        for (String part : ((String) args.get("with")).split(",")) {
            String modifier = part.trim()
                .toUpperCase(java.util.Locale.ROOT);
            if (modifier.isEmpty()) continue;
            int code = KeyNames.code(modifier);
            if (code == Keyboard.KEY_NONE) {
                throw new CommandException("bad_args", "unknown key in with: " + modifier);
            }
            names.add(modifier);
            codes.add(code);
        }
    }
}
