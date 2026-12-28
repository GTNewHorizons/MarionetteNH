package com.gtnewhorizons.marionettenh.common.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.marionettenh.common.inspect.Peek;

/**
 * What the server has down for a player. The client keeps its own copy of most of this and shows it as true even when
 * the server refused it: a screen can be open with no container behind it, and the two can disagree on the held slot.
 */
public final class PlayerInfo {

    private PlayerInfo() {}

    public static Object run(Map<String, Object> args) {
        EntityPlayerMP player = WorldTools.player(args);
        Map<String, Object> out = describe(player);
        if (Boolean.TRUE.equals(args.get("inventory"))) {
            out.put("armor", slots(player.inventory.armorInventory));
            out.put("main", slots(player.inventory.mainInventory));
        }
        return out;
    }

    /** The occupied slots, in the shape the client's inventory command gives. */
    private static List<Object> slots(ItemStack[] stacks) {
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < stacks.length; i++) {
            if (stacks[i] == null) continue;
            Map<String, Object> slot = new LinkedHashMap<>();
            slot.put("index", (long) i);
            slot.put("item", Peek.view(stacks[i], 1));
            out.add(slot);
        }
        return out;
    }

    public static Map<String, Object> describe(EntityPlayerMP player) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", player.getCommandSenderName());
        out.put("dimension", (long) player.dimension);
        out.put("x", player.posX);
        out.put("y", player.posY);
        out.put("z", player.posZ);
        out.put("yaw", (double) player.rotationYaw);
        out.put("pitch", (double) player.rotationPitch);
        out.put(
            "gameMode",
            player.theItemInWorldManager.getGameType()
                .getName());
        out.put("health", (double) player.getHealth());
        out.put(
            "food",
            (long) player.getFoodStats()
                .getFoodLevel());
        out.put("dead", player.isDead || player.getHealth() <= 0);
        out.put("onGround", player.onGround);
        out.put("flying", player.capabilities.isFlying);
        out.put("sneaking", player.isSneaking());
        out.put("hotbarSlot", (long) player.inventory.currentItem);
        out.put("held", Peek.view(player.getHeldItem(), 1));
        out.put("cursor", Peek.view(player.inventory.getItemStack(), 1));
        out.put("container", container(player));
        out.put("riding", entity(player.ridingEntity));
        return out;
    }

    /** The container the server has open for them, null when it's only their own inventory. */
    private static Map<String, Object> container(EntityPlayerMP player) {
        Container open = player.openContainer;
        if (open == null || open == player.inventoryContainer) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(
            "class",
            open.getClass()
                .getName());
        out.put("window", (long) open.windowId);
        out.put("slots", (long) open.inventorySlots.size());
        return out;
    }

    private static Map<String, Object> entity(Entity entity) {
        if (entity == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(
            "class",
            entity.getClass()
                .getName());
        out.put("id", (long) entity.getEntityId());
        return out;
    }
}
