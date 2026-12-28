package com.gtnewhorizons.marionettenh.client.command;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.client.input.InputLock;
import com.gtnewhorizons.marionettenh.common.ReflectNames;
import com.gtnewhorizons.marionettenh.compat.modularui.ModularWidgets;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.util.Clock;

/** What the game is showing: state, the open screen, the inventory and recorded events. */
final class StateCommands extends ClientCommands {

    StateCommands(ClientRuntime runtime) {
        super(runtime);
    }

    Object quit(Map<String, Object> args) {
        mc.shutdown();
        return map("stopping", Boolean.TRUE);
    }

    Object state(Map<String, Object> args) {
        Map<String, Object> out = map();
        out.put("screen", screenName());
        ScaledResolution scaled = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        Map<String, Object> display = map();
        display.put("width", (long) mc.displayWidth);
        display.put("height", (long) mc.displayHeight);
        display.put("scale", (long) scaled.getScaleFactor());
        out.put("display", display);
        out.put("fps", runtime.fps());
        out.put("clientTicks", runtime.clientTicks());
        out.put("frozen", runtime.ticks.frozen());
        out.put("inputLocked", InputLock.on);
        out.put("eventCursor", runtime.events.head());
        out.put("singleplayer", mc.isSingleplayer());
        out.put("hudHidden", mc.gameSettings.hideGUI);
        Clock.stamp(out);
        if (mc.theWorld != null) {
            Map<String, Object> world = map();
            world.put("dimension", (long) mc.theWorld.provider.dimensionId);
            world.put("time", mc.theWorld.getTotalWorldTime());
            world.put("remote", mc.theWorld.isRemote);
            Long serverTime = serverWorldTime();
            if (serverTime != null) world.put("serverTime", serverTime);
            out.put("world", world);
        }
        if (mc.thePlayer != null) {
            Map<String, Object> player = map();
            player.put("name", mc.thePlayer.getCommandSenderName());
            player.put("x", mc.thePlayer.posX);
            player.put("y", mc.thePlayer.posY);
            player.put("z", mc.thePlayer.posZ);
            // A client's own posY is at the eyes, a server's is at the feet
            player.put("feetY", mc.thePlayer.boundingBox.minY);
            player.put("yaw", (double) mc.thePlayer.rotationYaw);
            player.put("pitch", (double) mc.thePlayer.rotationPitch);
            player.put("health", (double) mc.thePlayer.getHealth());
            player.put("hotbarSlot", (long) mc.thePlayer.inventory.currentItem);
            player.put("held", item(mc.thePlayer.getHeldItem()));
            if (mc.playerController != null) {
                player.put("gameMode", mc.playerController.isInCreativeMode() ? "creative" : "survival");
            }
            player.put("target", target());
            out.put("player", player);
        }
        return out;
    }

    Object inventory(Map<String, Object> args) {
        if (mc.thePlayer == null) throw new CommandException("no_player", "not in a world");
        InventoryPlayer inventory = mc.thePlayer.inventory;
        Map<String, Object> out = map("hotbarSlot", (long) inventory.currentItem);
        out.put("held", item(inventory.getCurrentItem()));
        out.put("cursor", item(inventory.getItemStack()));
        out.put("armor", slotList(inventory.armorInventory));
        out.put("main", slotList(inventory.mainInventory));
        return out;
    }

    static List<Object> slotList(ItemStack[] stacks) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < stacks.length; i++) {
            if (stacks[i] == null) continue;
            Map<String, Object> json = map("index", (long) i);
            json.put("item", item(stacks[i]));
            out.add(json);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    Object ui(Map<String, Object> args) throws IllegalAccessException {
        GuiScreen screen = mc.currentScreen;
        Map<String, Object> out = map();
        out.put("screen", screenName());
        if (screen == null) return out;
        out.put("width", (long) screen.width);
        out.put("height", (long) screen.height);
        List<Object> buttons = new ArrayList<>();
        for (GuiButton button : (List<GuiButton>) ReflectNames.BUTTON_LIST.get(screen)) {
            Map<String, Object> json = map();
            json.put("id", (long) button.id);
            json.put("text", button.displayString);
            json.put("x", (long) button.xPosition);
            json.put("y", (long) button.yPosition);
            json.put("w", (long) ReflectNames.BUTTON_WIDTH.getInt(button));
            json.put("h", (long) ReflectNames.BUTTON_HEIGHT.getInt(button));
            json.put("enabled", button.enabled);
            json.put("visible", button.visible);
            buttons.add(json);
        }
        out.put("buttons", buttons);
        out.put("textFields", textFields(screen));
        List<GuiSlot> lists = GuiLists.guiSlots(screen);
        if (!lists.isEmpty()) {
            List<Object> views = new ArrayList<>();
            for (int i = 0; i < lists.size(); i++) {
                views.add(GuiLists.listView(lists.get(i), i));
            }
            out.put("lists", views);
        }
        List<Object> widgets = ModularWidgets.of(screen);
        if (widgets != null) out.put("widgets", widgets);
        if (screen instanceof GuiContainer) {
            out.put("container", containerView((GuiContainer) screen, (Boolean) args.get("empty-slots")));
        }
        return out;
    }

    static List<Object> textFields(GuiScreen screen) throws IllegalAccessException {
        List<Object> fields = new ArrayList<>();
        for (Class<?> c = screen.getClass(); c != null && c != GuiScreen.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!GuiTextField.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                GuiTextField field = (GuiTextField) f.get(screen);
                if (field == null) continue;
                Map<String, Object> json = map();
                json.put("field", f.getName());
                json.put("text", field.getText());
                json.put("focused", field.isFocused());
                json.put("visible", field.getVisible());
                fields.add(json);
            }
        }
        return fields;
    }

    /** The slot the mouse was on when the screen last drew, null for none or a screen with no slots. */
    static Slot hoveredSlot(GuiScreen screen) {
        if (!(screen instanceof GuiContainer)) return null;
        try {
            return (Slot) ReflectNames.THE_SLOT.get(screen);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    Map<String, Object> containerView(GuiContainer gui, boolean includeEmpty) throws IllegalAccessException {
        Map<String, Object> out = map();
        out.put(
            "class",
            gui.inventorySlots.getClass()
                .getName());
        out.put("guiLeft", (long) ReflectNames.GUI_LEFT.getInt(gui));
        out.put("guiTop", (long) ReflectNames.GUI_TOP.getInt(gui));
        out.put("xSize", (long) ReflectNames.X_SIZE.getInt(gui));
        out.put("ySize", (long) ReflectNames.Y_SIZE.getInt(gui));
        out.put("cursor", item(mc.thePlayer.inventory.getItemStack()));
        Slot hovered = hoveredSlot(gui);
        out.put("hoveredSlot", hovered == null ? null : (long) hovered.slotNumber);
        List<?> raw = gui.inventorySlots.inventorySlots;
        out.put("slotCount", (long) raw.size());
        List<Object> slots = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            Slot slot = (Slot) raw.get(i);
            ItemStack stack = slot.getStack();
            if (stack == null && !includeEmpty) continue;
            Map<String, Object> json = map();
            json.put("slot", (long) i);
            json.put("x", (long) slotGuiX(gui, slot));
            json.put("y", (long) slotGuiY(gui, slot));
            json.put(
                "inventory",
                slot.inventory.getClass()
                    .getSimpleName());
            json.put("item", item(stack));
            slots.add(json);
        }
        out.put("slots", slots);
        return out;
    }

    Object events(Map<String, Object> args) {
        return runtime.events.read((Long) args.get("since"), intArg(args, "limit"), (String) args.get("type"));
    }
}
