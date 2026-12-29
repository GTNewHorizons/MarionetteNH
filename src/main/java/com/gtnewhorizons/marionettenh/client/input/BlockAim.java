package com.gtnewhorizons.marionettenh.client.input;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.gtnewhorizons.marionettenh.network.CommandException;

import cpw.mods.fml.common.registry.GameData;

/**
 * Points the crosshair at one face of one block for use and attack. Aims at the face's selection box, which is what the
 * game's own raytrace hits, and checks the raytrace really lands there before anything gets clicked. Tries the middle
 * of
 * the face first, then points further out, so a lever or a slab in the way of the middle doesn't make it miss.
 */
public final class BlockAim {

    public static final String[] SIDES = { "down", "up", "north", "south", "west", "east" };
    private static final int[][] NORMALS = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };
    /** Points on a face to try, as fractions across it, the middle first. */
    private static final double[][] POINTS = { { 0.5, 0.5 }, { 0.3, 0.3 }, { 0.7, 0.3 }, { 0.3, 0.7 }, { 0.7, 0.7 },
        { 0.5, 0.15 }, { 0.5, 0.85 }, { 0.15, 0.5 }, { 0.85, 0.5 }, { 0.12, 0.12 }, { 0.88, 0.12 }, { 0.12, 0.88 },
        { 0.88, 0.88 } };
    /** How far out from the face --move puts the eye, the first that is free and in reach wins. */
    private static final double[] MOVE_DISTANCES = { 2.0, 2.5, 3.0, 1.5, 3.5, 4.0 };
    /** Eye heights over the middle of a side face to try, and over the end of the ray for the top and bottom. */
    private static final double[] SIDE_HEIGHTS = { 0, 0.6, 1.2, 1.8, -0.6, 2.4 };
    private static final double[] TOP_HEIGHTS = { 0 };

    private final Minecraft mc;
    public final int x, y, z;
    /** The face asked for, or -1 for any face that can be hit. */
    public final int side;

    public BlockAim(Minecraft mc, int x, int y, int z, int side) {
        this.mc = mc;
        this.x = x;
        this.y = y;
        this.z = z;
        this.side = side;
    }

    /** down, up, north, south, west, east or 0 to 5, as a target's side gives it. Null means any face. */
    public static int side(Object value) {
        if (value == null) return -1;
        String text = String.valueOf(value)
            .trim()
            .toLowerCase();
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i].equals(text) || String.valueOf(i)
                .equals(text)) return i;
        }
        throw new CommandException("bad_args", "side is down, up, north, south, west, east or 0 to 5, not " + value);
    }

    /** The block's selection box in world coordinates, the box the crosshair outline is drawn round. */
    AxisAlignedBB box() {
        World world = mc.theWorld;
        Block block = world.getBlock(x, y, z);
        if (block.isAir(world, x, y, z)) {
            throw new CommandException(
                "bad_target",
                world.getChunkFromBlockCoords(x, z)
                    .isEmpty() ? "the client has no chunk at " + x + " " + y + " " + z + ", tp the player near it first"
                        : "there is no block at " + x + " " + y + " " + z + ", only air",
                where(null));
        }
        block.setBlockBoundsBasedOnState(world, x, y, z);
        AxisAlignedBB box = block.getSelectedBoundingBoxFromPool(world, x, y, z);
        return box != null ? box : AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1);
    }

    /** Where the game's raytrace starts, which is not posY plus getEyeHeight on a client. */
    Vec3 eye() {
        return mc.thePlayer.getPosition(1.0F);
    }

    /** The faces to try from this eye: the one asked for, or every face turned towards it, most face on first. */
    List<Integer> faces(Vec3 eye, AxisAlignedBB box) {
        List<Integer> faces = new ArrayList<>();
        if (side >= 0) {
            faces.add(side);
            return faces;
        }
        double[] out = new double[6];
        out[0] = box.minY - eye.yCoord;
        out[1] = eye.yCoord - box.maxY;
        out[2] = box.minZ - eye.zCoord;
        out[3] = eye.zCoord - box.maxZ;
        out[4] = box.minX - eye.xCoord;
        out[5] = eye.xCoord - box.maxX;
        for (int i = 0; i < 6; i++) {
            if (out[i] > 0) faces.add(i);
        }
        faces.sort((a, b) -> Double.compare(out[b], out[a]));
        return faces;
    }

    /** True when the face can be seen from the eye at all, so aiming at it can work. */
    static boolean facing(int face, Vec3 eye, AxisAlignedBB box) {
        switch (face) {
            case 0:
                return eye.yCoord < box.minY;
            case 1:
                return eye.yCoord > box.maxY;
            case 2:
                return eye.zCoord < box.minZ;
            case 3:
                return eye.zCoord > box.maxZ;
            case 4:
                return eye.xCoord < box.minX;
            default:
                return eye.xCoord > box.maxX;
        }
    }

    /** A point on the face, u and v from 0 to 1 across it, a hair inside the box so rounding can't miss it. */
    static Vec3 point(AxisAlignedBB box, int face, double u, double v) {
        double inset = 0.01;
        double px, py, pz;
        switch (face) {
            case 0:
            case 1:
                px = box.minX + (box.maxX - box.minX) * u;
                pz = box.minZ + (box.maxZ - box.minZ) * v;
                py = face == 0 ? box.minY + inset : box.maxY - inset;
                break;
            case 2:
            case 3:
                px = box.minX + (box.maxX - box.minX) * u;
                py = box.minY + (box.maxY - box.minY) * v;
                pz = face == 2 ? box.minZ + inset : box.maxZ - inset;
                break;
            default:
                pz = box.minZ + (box.maxZ - box.minZ) * u;
                py = box.minY + (box.maxY - box.minY) * v;
                px = face == 4 ? box.minX + inset : box.maxX - inset;
        }
        return Vec3.createVectorHelper(px, py, pz);
    }

    /** Turns the player to look from the eye at the point, and runs the game's raytrace for it straight away. */
    void turnTo(Vec3 eye, Vec3 point) {
        double dx = point.xCoord - eye.xCoord;
        double dy = point.yCoord - eye.yCoord;
        double dz = point.zCoord - eye.zCoord;
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        EntityClientPlayerMP player = mc.thePlayer;
        player.rotationYaw = yaw;
        player.prevRotationYaw = yaw;
        player.rotationPitch = pitch;
        player.prevRotationPitch = pitch;
        player.rotationYawHead = yaw;
        player.prevRotationYawHead = yaw;
        mc.entityRenderer.getMouseOver(1.0F);
    }

    /** Whether the crosshair is on this block, and on the face asked for if one was. */
    boolean onTarget() {
        MovingObjectPosition hit = mc.objectMouseOver;
        return hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
            && hit.blockX == x
            && hit.blockY == y
            && hit.blockZ == z
            && (side < 0 || hit.sideHit == side);
    }

    double reach() {
        return mc.playerController.getBlockReachDistance();
    }

    /**
     * Aims at the block and leaves the crosshair on it. Null when it worked, otherwise why not: the details for the
     * error, with the crosshair left on the middle of the first face tried.
     */
    public Map<String, Object> aim() {
        AxisAlignedBB box = box();
        Vec3 eye = eye();
        List<Integer> faces = faces(eye, box);
        for (int face : faces) {
            if (!facing(face, eye, box)) continue;
            for (double[] uv : POINTS) {
                Vec3 point = point(box, face, uv[0], uv[1]);
                if (eye.distanceTo(point) > reach() + 0.5) continue;
                turnTo(eye, point);
                if (onTarget()) return null;
            }
        }
        Map<String, Object> miss = where(box);
        int first = faces.isEmpty() ? -1 : faces.get(0);
        if (first >= 0) turnTo(eye, point(box, first, 0.5, 0.5));
        miss.put("hit", hitView());
        if (faces.isEmpty() || !facing(first, eye, box)) {
            miss.put("reason", side >= 0 ? "the " + SIDES[side] + " face points away from you" : "you are inside it");
        } else if (distance(eye, box) > reach()) {
            miss.put("reason", "out of reach");
        } else {
            miss.put("reason", "something is in the way");
        }
        return miss;
    }

    /** The shortest distance from the eye to the box. */
    static double distance(Vec3 eye, AxisAlignedBB box) {
        double dx = Math.max(Math.max(box.minX - eye.xCoord, 0), eye.xCoord - box.maxX);
        double dy = Math.max(Math.max(box.minY - eye.yCoord, 0), eye.yCoord - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eye.zCoord, 0), eye.zCoord - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * For --move: an eye position out in front of the face, with room for the player and a clear view of the face, in
     * reach. Returns {eye x, eye y, eye z} or null when there is none.
     */
    public double[] spot() {
        // Clear of where a block placed on that face would go first. Standing in it, the server refuses to place one
        // there and says nothing, and use still looks like it worked.
        double[] clear = spot(false);
        return clear != null ? clear : spot(true);
    }

    private double[] spot(boolean inTheWay) {
        AxisAlignedBB box = box();
        Vec3 now = eye();
        List<Integer> faces = new ArrayList<>();
        if (side >= 0) {
            faces.add(side);
        } else {
            faces.addAll(faces(now, box));
            for (int face : new int[] { 1, 2, 3, 4, 5, 0 }) {
                if (!faces.contains(face)) faces.add(face);
            }
        }
        double eyeAboveFeet = mc.thePlayer.posY - mc.thePlayer.boundingBox.minY;
        for (int face : faces) {
            Vec3 middle = point(box, face, 0.5, 0.5);
            int[] n = NORMALS[face];
            for (double d : MOVE_DISTANCES) {
                if (d > reach() - 0.3) continue;
                // Level with a side face puts the feet in the ground in front of most blocks, so it tries higher too.
                for (double up : n[1] == 0 ? SIDE_HEIGHTS : TOP_HEIGHTS) {
                    double ex = middle.xCoord + n[0] * d;
                    double ey = middle.yCoord + n[1] * d + up;
                    double ez = middle.zCoord + n[2] * d;
                    if (Vec3.createVectorHelper(ex, ey, ez)
                        .distanceTo(middle) > reach() - 0.3) continue;
                    double feet = ey - eyeAboveFeet;
                    AxisAlignedBB room = AxisAlignedBB
                        .getBoundingBox(ex - 0.3, feet, ez - 0.3, ex + 0.3, feet + 1.8, ez + 0.3);
                    if (!mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, room)
                        .isEmpty()) continue;
                    AxisAlignedBB placed = AxisAlignedBB
                        .getBoundingBox(x + n[0], y + n[1], z + n[2], x + n[0] + 1, y + n[1] + 1, z + n[2] + 1);
                    if (!inTheWay && room.intersectsWith(placed)) continue;
                    // rayTraceBlocks moves the start vector as it steps, so it gets its own.
                    MovingObjectPosition seen = mc.theWorld.rayTraceBlocks(
                        Vec3.createVectorHelper(ex, ey, ez),
                        Vec3.createVectorHelper(middle.xCoord, middle.yCoord, middle.zCoord));
                    if (seen == null || seen.blockX != x
                        || seen.blockY != y
                        || seen.blockZ != z
                        || seen.sideHit != face) {
                        continue;
                    }
                    return new double[] { ex, ey, ez, eyeAboveFeet };
                }
            }
        }
        return null;
    }

    /** The block, the player and reach, for an error. */
    Map<String, Object> where(AxisAlignedBB box) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("x", (long) x);
        out.put("y", (long) y);
        out.put("z", (long) z);
        if (side >= 0) out.put("side", SIDES[side]);
        World world = mc.theWorld;
        out.put(
            "block",
            GameData.getBlockRegistry()
                .getNameForObject(world.getBlock(x, y, z)));
        Vec3 eye = eye();
        out.put("eye", Arrays.asList(round(eye.xCoord), round(eye.yCoord), round(eye.zCoord)));
        if (box != null) out.put("distance", round(distance(eye, box)));
        out.put("reach", round(reach()));
        return out;
    }

    private Map<String, Object> hitView() {
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit == MovingObjectPosition.MovingObjectType.MISS) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        if (hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            out.put("type", "entity");
            out.put("name", hit.entityHit == null ? null : hit.entityHit.getCommandSenderName());
            return out;
        }
        out.put("type", "block");
        out.put("x", (long) hit.blockX);
        out.put("y", (long) hit.blockY);
        out.put("z", (long) hit.blockZ);
        out.put("side", SIDES[hit.sideHit]);
        out.put(
            "block",
            GameData.getBlockRegistry()
                .getNameForObject(mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ)));
        return out;
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
