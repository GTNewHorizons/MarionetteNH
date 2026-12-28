package com.gtnewhorizons.marionettenh.common.command;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.block.Block;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.server.management.UserListOps;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizons.marionettenh.common.data.Nbt;
import com.gtnewhorizons.marionettenh.common.inspect.Peek;
import com.gtnewhorizons.marionettenh.common.inspect.Pokes;
import com.gtnewhorizons.marionettenh.common.inspect.TickRecorder;
import com.gtnewhorizons.marionettenh.common.inspect.Watch;
import com.gtnewhorizons.marionettenh.common.network.DropConnection;
import com.gtnewhorizons.marionettenh.common.network.NetLag;
import com.gtnewhorizons.marionettenh.common.network.PacketParts;
import com.gtnewhorizons.marionettenh.common.network.Packets;
import com.gtnewhorizons.marionettenh.common.script.ScriptRunner;
import com.gtnewhorizons.marionettenh.common.world.ChunkLoading;
import com.gtnewhorizons.marionettenh.common.world.ChunkTools;
import com.gtnewhorizons.marionettenh.common.world.Chunks;
import com.gtnewhorizons.marionettenh.common.world.Coordinates;
import com.gtnewhorizons.marionettenh.common.world.Hurt;
import com.gtnewhorizons.marionettenh.common.world.Inventories;
import com.gtnewhorizons.marionettenh.common.world.PlayerInfo;
import com.gtnewhorizons.marionettenh.common.world.Redstone;
import com.gtnewhorizons.marionettenh.common.world.Safety;
import com.gtnewhorizons.marionettenh.common.world.Snapshots;
import com.gtnewhorizons.marionettenh.common.world.TickWarp;
import com.gtnewhorizons.marionettenh.common.world.UseItem;
import com.gtnewhorizons.marionettenh.common.world.Weather;
import com.gtnewhorizons.marionettenh.common.world.WorldTools;
import com.gtnewhorizons.marionettenh.compat.ae2.AeNetworks;
import com.gtnewhorizons.marionettenh.compat.betterquesting.QuestCommands;
import com.gtnewhorizons.marionettenh.compat.forgemultipart.Multiparts;
import com.gtnewhorizons.marionettenh.compat.gregtech.GtFeed;
import com.gtnewhorizons.marionettenh.compat.gregtech.GtMachines;
import com.gtnewhorizons.marionettenh.compat.gregtech.GtOres;
import com.gtnewhorizons.marionettenh.compat.opencomputers.OcCommands;
import com.gtnewhorizons.marionettenh.compat.opencomputers.OcComputers;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Handler;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameData;
import cpw.mods.fml.common.registry.GameRegistry;

/** Commands that read or change the server's world. Every handler here runs on the server thread. */
public final class ServerCommands {

    private static final int MAX_Y = 255;

    private static Object run(Map<String, Object> args) {
        return switch ((String) args.get("thread")) {
            case "own" -> ScriptRunner.runOnOwnThread(args);
            case "client" -> throw new CommandException("needs_client", "a dedicated server has no client thread");
            default -> ScriptRunner.runHere(args);
        };
    }

    public Map<String, Handler> handlers() {
        Map<String, Handler> h = new LinkedHashMap<>();
        h.put("command", this::command);
        h.put("op", this::op);
        h.put("weather", Weather::run);
        h.put("chunk-load", ChunkLoading::run);
        h.put("chunk", ChunkTools::run);
        h.put("safe", Safety::run);
        h.put("player", PlayerInfo::run);
        h.put("drop-connection", DropConnection::run);
        h.put("hurt", Hurt::run);
        h.put("tick-warp", TickWarp::run);
        h.put("run", ServerCommands::run);
        h.put("use-item", UseItem::run);
        h.put("block", asLoaded(this::block));
        h.put("scan", this::scan);
        h.put("peek", asLoaded(this::peek));
        h.put("poke", this::poke);
        h.put("fill", WorldTools::fill);
        h.put("entities", WorldTools::entities);
        h.put("tp", WorldTools::teleport);
        h.put("give", WorldTools::give);
        h.put("gt-machine", this::gtMachine);
        h.put("gt-build", this::gtBuild);
        h.put("gt-place", this::gtPlace);
        h.put("gt-feed", this::gtFeed);
        h.put("oc-analyze", this::ocAnalyze);
        h.put("oc-call", this::ocCall);
        h.put("oc-run", OcComputers::run);
        h.put("oc-screen", OcComputers::screen);
        h.put("ae-network", args -> AeNetworks.network(Chunks.tile(args), args));
        h.put("ae-pattern", args -> AeNetworks.pattern(Chunks.tile(args), args));
        h.put("ae-craft", args -> AeNetworks.craft(Chunks.tile(args), args));
        h.put("redstone", Redstone::run);
        h.put("inv", asLoaded(Inventories::list));
        h.put("inv-set", Inventories::set);
        h.put("watch", Watch::run);
        h.put("record", TickRecorder::run);
        h.put("snapshot", Snapshots::snapshot);
        h.put("restore", Snapshots::restore);
        h.put("gt-ores", GtOres::run);
        h.put("packets", Packets::server);
        h.put("net-lag", NetLag::server);
        h.put("push-packet", PacketParts::push);
        h.putAll(QuestCommands.handlers());
        return h;
    }

    /** With --load false, refuses to load the chunk it would read from. */
    private static Handler asLoaded(Handler handler) {
        return args -> {
            boolean aimed = args.get("x") != null && args.get("z") != null
                && (args.get("root") == null || "tile".equals(args.get("root")));
            if (aimed && Boolean.FALSE.equals(args.get("load")) && !Chunks.loaded(args)) {
                throw new CommandException("not_loaded", "that chunk isn't loaded, and load is false");
            }
            return handler.run(args);
        };
    }

    /** EnumChatFormatting has this too, but only in a client. */
    public static String plain(String text) {
        return text == null ? null : text.replaceAll("\u00a7.", "");
    }

    private static MinecraftServer server() {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) throw new CommandException("no_server", "no server is running");
        return server;
    }

    public static WorldServer world(Map<String, Object> args) {
        int dim = args.containsKey("dim") ? ((Long) args.get("dim")).intValue() : 0;
        WorldServer world = DimensionManager.getWorld(dim);
        if (world == null) world = server().worldServerForDimension(dim);
        if (world == null) throw new CommandException("bad_dimension", "no dimension " + dim);
        return world;
    }

    private static int coordinate(Map<String, Object> args, String name) {
        return Coordinates.block(args, name);
    }

    // ---- command ----

    /** Collects what a command prints. Acts as the console, so permissions never get in the way. */
    private static final class Capture implements ICommandSender {

        final List<Object> lines = new ArrayList<>();
        private final World world;

        Capture(World world) {
            this.world = world;
        }

        @Override
        public String getCommandSenderName() {
            return "Marionette";
        }

        @Override
        public IChatComponent func_145748_c_() {
            return new net.minecraft.util.ChatComponentText("Marionette");
        }

        /** The first red message, how a command says it failed: its translation key, or "red". */
        String failure;

        @Override
        public void addChatMessage(IChatComponent message) {
            lines.add(plain(message.getUnformattedText()));
            if (failure == null && message.getChatStyle()
                .getColor() == net.minecraft.util.EnumChatFormatting.RED) {
                failure = message instanceof net.minecraft.util.ChatComponentTranslation
                    ? ((net.minecraft.util.ChatComponentTranslation) message).getKey()
                    : "red";
            }
        }

        @Override
        public boolean canCommandSenderUseCommand(int level, String command) {
            return true;
        }

        @Override
        public ChunkCoordinates getPlayerCoordinates() {
            return world.getSpawnPoint();
        }

        @Override
        public World getEntityWorld() {
            return world;
        }
    }

    private Object command(Map<String, Object> args) {
        String text = (String) args.get("text");
        String warning = opWarning(text);
        if (warning == null) warning = tpWarning(text);
        Capture capture = new Capture(server().worldServers[0]);
        int result = server().getCommandManager()
            .executeCommand(capture, text);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("result", (long) result);
        out.put("output", capture.lines);
        if (warning != null) out.put("warning", warning);
        if (result == 0 && capture.failure != null) {
            out.put("key", capture.failure);
            String code = commandFailureCode(capture.failure);
            StringBuilder message = new StringBuilder(text).append(" failed:");
            for (Object line : capture.lines) message.append(' ')
                .append(line);
            throw new CommandException(code, message.toString(), out);
        }
        return out;
    }

    /** The error code for a failed command's translation key. */
    public static String commandFailureCode(String key) {
        if ("commands.generic.notFound".equals(key)) return "unknown_command";
        // A Brigadier-style command handler (Java 17+ dev runs) answers with plain text, not vanilla's key
        if (key != null && key.startsWith("Unknown command")) return "unknown_command";
        if ("commands.generic.permission".equals(key)) return "no_permission";
        if (key != null && key.endsWith(".usage")) return "command_usage";
        return "command_failed";
    }

    private static final Pattern OP_COMMAND = Pattern.compile("^/?(op|deop)\\s+(\\S+)\\s*$", Pattern.CASE_INSENSITIVE);

    /** Vanilla op asks Mojang for the name's UUID, an offline player joins with a made-up one. */
    private static String opWarning(String text) {
        Matcher m = OP_COMMAND.matcher(text.trim());
        if (!m.matches() || server().isServerInOnlineMode()) return null;
        if (server().getConfigurationManager()
            .func_152612_a(m.group(2)) != null) return null;
        return "this server is offline and " + m.group(2)
            + " isn't on, so vanilla "
            + m.group(1)
                .toLowerCase()
            + " uses their online UUID and won't match when they join. Use marionette op --player "
            + m.group(2)
            + ("deop".equalsIgnoreCase(m.group(1)) ? " --remove" : "")
            + " instead";
    }

    private static final Pattern TP_COMMAND = Pattern
        .compile("^/?tp\\s+(?:(\\S+)\\s+)?(\\S+)\\s+(-?\\d+)\\s+(\\S+)\\s*$", Pattern.CASE_INSENSITIVE);

    /**
     * Vanilla adds half a block to a whole number, y included, so the player starts in the air and a check straight
     * after finds them out of place. It works on the second go, which makes it look like a flaky setup step.
     */
    public static String tpWarning(String text) {
        Matcher m = TP_COMMAND.matcher(text.trim());
        if (!m.matches()) return null;
        String y = m.group(3);
        return "vanilla tp adds half a block to a whole number, so this puts them at y " + y
            + ".5 and they fall the rest. marionette tp"
            + (m.group(1) == null ? "" : " --player " + m.group(1))
            + " --x "
            + centred(m.group(2))
            + " --y "
            + y
            + " --z "
            + centred(m.group(4))
            + " puts their feet exactly there, or write "
            + y
            + ".0";
    }

    /** A whole number as vanilla's tp takes it, the middle of the block. */
    private static String centred(String coordinate) {
        return coordinate.matches("-?\\d{1,9}") ? String.valueOf(Integer.parseInt(coordinate) + 0.5) : coordinate;
    }

    // ---- op ----

    private Object op(Map<String, Object> args) {
        String name = (String) args.get("player");
        boolean remove = Boolean.TRUE.equals(args.get("remove"));
        long waitMs = (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        if (waitMs <= 0 || online(name) != null) return applyOp(name, remove);
        long deadline = System.currentTimeMillis() + waitMs;
        return (Deferred) phase -> {
            if (online(name) != null) return applyOp(name, remove);
            if (System.currentTimeMillis() > deadline) {
                throw new CommandException("timeout", name + " did not join in " + waitMs / 1000 + "s");
            }
            return null;
        };
    }

    private static EntityPlayerMP online(String name) {
        return server().getConfigurationManager()
            .func_152612_a(name);
    }

    private static Map<String, Object> applyOp(String name, boolean remove) {
        MinecraftServer server = server();
        ServerConfigurationManager players = server.getConfigurationManager();
        EntityPlayerMP player = players.func_152612_a(name);
        GameProfile profile;
        if (player != null) {
            profile = player.getGameProfile();
        } else if (!server.isServerInOnlineMode()) {
            // Same sum as NetHandlerLoginServer for a player an offline server lets in
            profile = new GameProfile(
                UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)),
                name);
        } else {
            profile = server.func_152358_ax()
                .func_152655_a(name);
            if (profile == null) throw new CommandException("not_found", "no Mojang account called " + name);
        }
        // Clear every entry for the name first, a stale online UUID from vanilla op would stay behind otherwise
        List<Object> removed = new ArrayList<>();
        UserListOps ops = players.func_152603_m();
        for (int i = 0; i < 100; i++) {
            GameProfile old = ops.func_152700_a(profile.getName());
            if (old == null) break;
            players.func_152610_b(old);
            if (!old.getId()
                .equals(profile.getId()))
                removed.add(
                    old.getId()
                        .toString());
        }
        if (!remove) players.func_152605_a(profile);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("player", profile.getName());
        out.put(
            "uuid",
            profile.getId()
                .toString());
        out.put("online", player != null);
        out.put("onlineMode", server.isServerInOnlineMode());
        out.put("op", players.func_152596_g(profile));
        out.put("removed", removed);
        return out;
    }

    // ---- block ----

    /** One side's view of a block. Also used for the client's world, so it stays free of anything server only. */
    public static Map<String, Object> describe(World world, int x, int y, int z, boolean withNbt) {
        Map<String, Object> out = new LinkedHashMap<>();
        Block block = world.getBlock(x, y, z);
        out.put(
            "block",
            GameData.getBlockRegistry()
                .getNameForObject(block));
        out.put("meta", (long) world.getBlockMetadata(x, y, z));
        TileEntity tile = world.getTileEntity(x, y, z);
        if (tile != null) {
            out.put(
                "tile",
                tile.getClass()
                    .getName());
            if (withNbt) {
                try {
                    NBTTagCompound tag = new NBTTagCompound();
                    tile.writeToNBT(tag);
                    out.put("nbt", Nbt.json(tag));
                } catch (Throwable t) {
                    // Some mods assume writeToNBT only ever runs on the server. That's useful to know, not fatal.
                    out.put("nbtError", t.toString());
                }
            }
        }
        return out;
    }

    private Object block(Map<String, Object> args) {
        int x = coordinate(args, "x");
        int y = coordinate(args, "y");
        int z = coordinate(args, "z");
        WorldServer world = world(args);
        Chunks.load(world, x, z);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("x", (long) x);
        out.put("y", (long) y);
        out.put("z", (long) z);
        out.put("dim", (long) world.provider.dimensionId);
        out.putAll(describe(world, x, y, z, Boolean.TRUE.equals(args.get("nbt"))));
        Map<String, Object> gt = GtMachines.brief(world.getTileEntity(x, y, z));
        if (gt != null) out.put("gt", gt);
        List<Object> parts = Multiparts.describe(world.getTileEntity(x, y, z));
        if (parts != null) out.put("parts", parts);
        return out;
    }

    private Object scan(Map<String, Object> args) {
        WorldServer world = world(args);
        int cx = coordinate(args, "x");
        int cy = coordinate(args, "y");
        int cz = coordinate(args, "z");
        int radius = ((Long) args.get("radius")).intValue();
        int limit = ((Long) args.get("limit")).intValue();
        Map<String, Long> counts = new TreeMap<>();
        List<Object> tiles = new ArrayList<>();
        long unloaded = 0;
        long tileTotal = 0;
        int minY = Math.max(0, cy - radius);
        int maxY = Math.min(MAX_Y, cy + radius);
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                if (!world.getChunkProvider()
                    .chunkExists(x >> 4, z >> 4)) {
                    unloaded++;
                    continue;
                }
                for (int y = minY; y <= maxY; y++) {
                    Block block = world.getBlock(x, y, z);
                    if (block.isAir(world, x, y, z)) continue;
                    counts.merge(
                        GameData.getBlockRegistry()
                            .getNameForObject(block) + "@"
                            + world.getBlockMetadata(x, y, z),
                        1L,
                        Long::sum);
                    if (block.hasTileEntity(world.getBlockMetadata(x, y, z))) {
                        tileTotal++;
                        if (tiles.size() < limit) tiles.add(tileRow(world, x, y, z));
                    }
                }
            }
        }
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()));
        Map<String, Object> top = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : sorted.subList(0, Math.min(limit, sorted.size()))) {
            top.put(entry.getKey(), entry.getValue());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dim", (long) world.provider.dimensionId);
        out.put("distinct", (long) counts.size());
        out.put("counts", top);
        out.put("tileCount", tileTotal);
        out.put("tiles", tiles);
        out.put("unloadedColumns", unloaded);
        return out;
    }

    private static Map<String, Object> tileRow(World world, int x, int y, int z) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("x", (long) x);
        row.put("y", (long) y);
        row.put("z", (long) z);
        TileEntity tile = world.getTileEntity(x, y, z);
        row.put(
            "tile",
            tile == null ? null
                : tile.getClass()
                    .getName());
        Map<String, Object> gt = GtMachines.brief(tile);
        if (gt != null) row.put("gt", gt);
        return row;
    }

    // ---- peek ----

    private Object peek(Map<String, Object> args) throws ReflectiveOperationException {
        return Peek.read(root(args), (String) args.get("path"), ((Long) args.get("depth")).intValue());
    }

    /** poke --list and --undo for one side, or null when it's a poke. */
    public static Map<String, Object> pokeHistory(Map<String, Object> args, String side) {
        if (Boolean.TRUE.equals(args.get("undo"))) return Pokes.undo(side);
        if (Boolean.TRUE.equals(args.get("list"))) return Pokes.list(side);
        if (args.get("path") == null) throw new CommandException("bad_args", "poke needs path and value");
        if (args.get("value") == null) throw new CommandException("bad_args", "poke needs a value for the path");
        return null;
    }

    private Object poke(Map<String, Object> args) throws ReflectiveOperationException {
        Map<String, Object> history = pokeHistory(args, "server");
        if (history != null) return history;
        return Peek.write(
            root(args),
            (String) args.get("path"),
            (String) args.get("value"),
            ((Long) args.get("depth")).intValue(),
            "server");
    }

    public static Object root(Map<String, Object> args) {
        String root = (String) args.get("root");
        switch (root) {
            case "tile": {
                TileEntity tile = Chunks.tile(args);
                if (tile == null) throw new CommandException("not_found", "no tile entity there");
                return tile;
            }
            case "world":
                return world(args);
            case "server":
                return server();
            case "player":
                return WorldTools.player(args);
            case "class":
                return staticsRoot(args);
            default:
                throw new CommandException("bad_args", "root " + root + " is client only, use --side client");
        }
    }

    public static Peek.Statics staticsRoot(Map<String, Object> args) {
        String name = (String) args.get("class");
        if (name == null) throw new CommandException("bad_args", "root class needs --class");
        try {
            return new Peek.Statics(Class.forName(name, false, ServerCommands.class.getClassLoader()));
        } catch (ClassNotFoundException e) {
            throw new CommandException(
                "not_found",
                "no class called " + name + ", give it in full, with $ before an inner class");
        }
    }

    // ---- GregTech ----

    private static void requireGt() {
        if (!Loader.isModLoaded("gregtech")) throw new CommandException("needs_gt", "GregTech is not loaded");
    }

    private Object gtMachine(Map<String, Object> args) throws ReflectiveOperationException {
        requireGt();
        TileEntity tile = Chunks.tile(args);
        return GtMachines.describe(tile, Boolean.TRUE.equals(args.get("check")));
    }

    private Object ocAnalyze(Map<String, Object> args) throws ReflectiveOperationException {
        Chunks.load(world(args), coordinate(args, "x"), coordinate(args, "z"));
        return OcCommands.analyze(world(args), coordinate(args, "x"), coordinate(args, "y"), coordinate(args, "z"));
    }

    private Object ocCall(Map<String, Object> args) throws ReflectiveOperationException {
        ForgeDirection side = ForgeDirection.valueOf(((String) args.get("side")).toUpperCase(java.util.Locale.ROOT));
        Chunks.load(world(args), coordinate(args, "x"), coordinate(args, "z"));
        return OcCommands.call(
            world(args),
            coordinate(args, "x"),
            coordinate(args, "y"),
            coordinate(args, "z"),
            side,
            (String) args.get("method"),
            (String) args.get("args"));
    }

    private Object gtBuild(Map<String, Object> args) throws ReflectiveOperationException {
        requireGt();
        TileEntity tile = Chunks.tile(args);
        return GtMachines.build(tile, ((Long) args.get("size")).intValue(), new ItemStack(Items.stick));
    }

    private Object gtFeed(Map<String, Object> args) throws ReflectiveOperationException {
        requireGt();
        TileEntity tile = Chunks.tile(args);
        return GtFeed.start(tile, args);
    }

    private Object gtPlace(Map<String, Object> args) throws ReflectiveOperationException {
        requireGt();
        WorldServer world = world(args);
        int x = coordinate(args, "x");
        int y = coordinate(args, "y");
        int z = coordinate(args, "z");
        Block block = GameRegistry.findBlock("gregtech", "gt.blockmachines");
        if (block == null) throw new CommandException("needs_gt", "no gt.blockmachines block");
        int id = ((Long) args.get("id")).intValue();
        Chunks.load(world, x, z);
        // Placing onto the same block type changes nothing and leaves the old machine there.
        world.setBlock(x, y, z, Blocks.air, 0, 2);
        ItemStack stack = new ItemStack(block, 1, id);
        if (!(stack.getItem() instanceof ItemBlock))
            throw new CommandException("needs_gt", "the machine item isn't a block item");
        boolean placed;
        try {
            placed = ((ItemBlock) stack.getItem())
                .placeBlockAt(stack, FakePlayerFactory.getMinecraft(world), world, x, y, z, 1, 0.5f, 1.0f, 0.5f, 0);
        } catch (RuntimeException e) {
            // GregTech throws a page of advice about Bukkit when the block isn't there after it placed it
            throw new CommandException(
                "failed",
                "GregTech couldn't place " + id + " at " + x + ", " + y + ", " + z + ", is it a real machine id?");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("placed", placed);
        out.put(
            "block",
            GameData.getBlockRegistry()
                .getNameForObject(world.getBlock(x, y, z)));
        TileEntity tile = world.getTileEntity(x, y, z);
        if (GtMachines.metaTile(tile) == null) {
            throw new CommandException("failed", "nothing valid was placed, is " + id + " a real machine id?");
        }
        if (args.containsKey("facing")) GtMachines.setFacing(tile, ((Long) args.get("facing")).intValue());
        out.put("gt", GtMachines.brief(tile));
        return out;
    }
}
