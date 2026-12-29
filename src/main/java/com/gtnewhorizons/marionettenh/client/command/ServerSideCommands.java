package com.gtnewhorizons.marionettenh.client.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.EnumDifficulty;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.common.command.ServerCommands;
import com.gtnewhorizons.marionettenh.common.inspect.Peek;
import com.gtnewhorizons.marionettenh.common.network.NetLag;
import com.gtnewhorizons.marionettenh.common.world.Weather;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Handler;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** Commands about the world, run on the integrated server or sent on to the dedicated one the client is on. */
final class ServerSideCommands extends ClientCommands {

    ServerSideCommands(ClientRuntime runtime) {
        super(runtime);
    }

    Handler onServer(String name) {
        return args -> server(name, withTarget(name, args));
    }

    /** Fills in the position and dimension from where the player is looking, or standing for a scan. */
    Map<String, Object> withTarget(String name, Map<String, Object> args) {
        com.gtnewhorizons.marionettenh.command.CommandSpec spec = CommandTable.get(name);
        // A quest's x and y are its place in a quest line, nothing to do with the crosshair, and a snapshot goes back
        // where it was taken unless told otherwise.
        if (mc.thePlayer == null || CommandTable.QUESTS.equals(spec.group) || "restore".equals(name)) return args;
        Map<String, Object> out = new LinkedHashMap<>(args);
        // tp without a dimension means the one that player is in, which the server knows best.
        boolean tp = "tp".equals(name);
        if (spec.arg("dim") != null && !tp && !out.containsKey("dim")) out.put("dim", (long) mc.thePlayer.dimension);
        if (spec.arg("player") != null && !"op".equals(name) && !out.containsKey("player")) {
            out.put("player", mc.thePlayer.getCommandSenderName());
        }
        boolean takesPosition = spec.arg("x") != null && !spec.arg("x").required && !tp;
        if (!takesPosition) return out;
        boolean rooted = !("peek".equals(name) || "poke".equals(name)) || "tile".equals(args.get("root"));
        if ("watch".equals(name)) {
            // Listing and stopping need no block, and nor does a path from the world, server, player or a class
            boolean power = Boolean.TRUE.equals(args.get("power"));
            boolean adding = power || args.get("path") != null;
            rooted = adding && !Boolean.TRUE.equals(args.get("stop"))
                && (power || args.get("root") == null || "tile".equals(args.get("root")));
        }
        // Neither is about a block, and undo is the last step of a test, wherever the player looks by then
        if ("poke".equals(name) && (Boolean.TRUE.equals(args.get("undo")) || Boolean.TRUE.equals(args.get("list")))) {
            rooted = false;
        }
        // snapshot without a name lists the saved ones, nothing to aim at
        if ("snapshot".equals(name) && args.get("name") == null) rooted = false;
        if (out.containsKey("x") || !rooted) return out;
        if ("chunk-load".equals(name) || "chunk".equals(name)) {
            // A bare release lets everything go and a list needs no place, only holding defaults to where you stand.
            if (Boolean.TRUE.equals(out.get("release")) || Boolean.TRUE.equals(out.get("list"))) return out;
            out.put("x", (long) Math.floor(mc.thePlayer.posX));
            out.put("z", (long) Math.floor(mc.thePlayer.posZ));
            return out;
        }
        if ("scan".equals(name) || "entities".equals(name)) {
            out.put("x", (long) Math.floor(mc.thePlayer.posX));
            out.put("y", (long) Math.floor(mc.thePlayer.posY));
            out.put("z", (long) Math.floor(mc.thePlayer.posZ));
            return out;
        }
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            throw new CommandException("no_target", "give x, y and z, or look at a block");
        }
        out.put("x", (long) hit.blockX);
        out.put("y", (long) hit.blockY);
        out.put("z", (long) hit.blockZ);
        return out;
    }

    /** How long safe waits for this client to hear what the server did. */
    private static final long CATCH_UP_MS = 10_000;

    /**
     * The server's safe, then a wait until this client has caught up. Just after joining a full pack it can be seconds
     * behind, and a state read then still said survival.
     */
    Object safe(Map<String, Object> args) {
        Deferred fromServer = server("safe", withTarget("safe", args));
        // A singleplayer server takes the client's own difficulty option each time the player changes dimension
        if (mc.isIntegratedServerRunning()) mc.gameSettings.difficulty = EnumDifficulty.PEACEFUL;
        return new Deferred() {

            private Map<String, Object> reply;
            private long giveUpAt;

            @Override
            @SuppressWarnings("unchecked")
            public Object poll(Phase phase) throws Exception {
                if (reply == null) {
                    reply = (Map<String, Object>) fromServer.poll(phase);
                    if (reply == null) return null;
                    giveUpAt = System.currentTimeMillis() + CATCH_UP_MS;
                }
                if (caughtUp(reply)) return reply;
                // Neither of these lets the client read what the server sent
                boolean stopped = mc.isGamePaused() || runtime.ticks.frozen();
                if (!stopped && System.currentTimeMillis() < giveUpAt) return null;
                List<Object> warnings = new ArrayList<>();
                if (reply.get("warnings") instanceof List<?>already) warnings.addAll(already);
                warnings.add(
                    "the server has done this but the client hasn't caught up yet, so state can still show the old game"
                        + " mode or health");
                reply.put("warnings", warnings);
                return reply;
            }

            @Override
            public void cancel() {
                fromServer.cancel();
            }
        };
    }

    /** Whether this client shows the game mode and health safe gave its player. True for anyone else's player. */
    private boolean caughtUp(Map<String, Object> safe) {
        if (mc.thePlayer == null || mc.playerController == null) return true;
        if (!mc.thePlayer.getCommandSenderName()
            .equals(safe.get("player"))) return true;
        return mc.playerController.isInCreativeMode()
            && mc.thePlayer.getHealth() >= ((Number) safe.get("health")).doubleValue() - 0.01;
    }

    Object packets(Map<String, Object> args) {
        if ("server".equals(args.get("side"))) return server("packets", args);
        net.minecraft.client.network.NetHandlerPlayClient handler = mc.getNetHandler();
        if (handler == null) throw new CommandException("no_connection", "not connected to a world or server");
        return com.gtnewhorizons.marionettenh.common.network.Packets
            .watch(Collections.singletonList(handler.getNetworkManager()), "client", args);
    }

    Object netLag(Map<String, Object> args) {
        // Naming a player means their connection, and only the server has everybody's
        if ("server".equals(args.get("side")) || args.get("side") == null && args.get("player") != null) {
            return server("net-lag", args);
        }
        if (args.get("player") != null) {
            throw new CommandException(
                "bad_args",
                "player goes with side server, a client only has its own connection");
        }
        net.minecraft.client.network.NetHandlerPlayClient handler = mc.getNetHandler();
        if (handler == null || mc.thePlayer == null) {
            throw new CommandException("no_connection", "not connected to a world or server");
        }
        return NetLag.run(
            Collections.singletonMap(mc.thePlayer.getCommandSenderName(), handler.getNetworkManager()),
            "client",
            args);
    }

    /** The server's view plus the client's, which is what tells you whether something synced. */
    @SuppressWarnings("unchecked")
    Object block(Map<String, Object> args) {
        Map<String, Object> target = withTarget("block", args);
        Deferred fromServer = server("block", target);
        return (Deferred) phase -> {
            Map<String, Object> out = (Map<String, Object>) fromServer.poll(phase);
            if (out == null) return null;
            if (mc.theWorld != null && mc.theWorld.provider.dimensionId == ((Long) out.get("dim")).intValue()) {
                int x = ((Long) out.get("x")).intValue(), z = ((Long) out.get("z")).intValue();
                if (mc.theWorld.getChunkFromBlockCoords(x, z)
                    .isEmpty()) {
                    // Too far away to have been sent. Its stand-in would say air
                    out.put("client", map("loaded", false));
                    return out;
                }
                Map<String, Object> client = ServerCommands.describe(
                    mc.theWorld,
                    x,
                    ((Long) out.get("y")).intValue(),
                    z,
                    Boolean.TRUE.equals(args.get("nbt")));
                out.put("client", client);
                if (out.get("nbt") instanceof Map && client.get("nbt") instanceof Map) {
                    out.put(
                        "sync",
                        syncDiff((Map<String, Object>) out.get("nbt"), (Map<String, Object>) client.get("nbt")));
                }
            }
            return out;
        };
    }

    static Map<String, Object> syncDiff(Map<String, Object> server, Map<String, Object> client) {
        List<Object> differing = new ArrayList<>();
        List<Object> onlyServer = new ArrayList<>();
        List<Object> onlyClient = new ArrayList<>();
        for (Map.Entry<String, Object> entry : server.entrySet()) {
            if (!client.containsKey(entry.getKey())) onlyServer.add(entry.getKey());
            else if (!String.valueOf(entry.getValue())
                .equals(String.valueOf(client.get(entry.getKey())))) differing.add(entry.getKey());
        }
        for (String key : client.keySet()) {
            if (!server.containsKey(key)) onlyClient.add(key);
        }
        Map<String, Object> out = map();
        out.put("same", differing.isEmpty() && onlyServer.isEmpty() && onlyClient.isEmpty());
        out.put("differing", differing);
        out.put("onlyServer", onlyServer);
        out.put("onlyClient", onlyClient);
        return out;
    }

    Object peek(Map<String, Object> args) throws ReflectiveOperationException, ClassNotFoundException {
        if (!"client".equals(args.get("side"))) return server("peek", withTarget("peek", args));
        return Peek.read(clientRoot(args), (String) args.get("path"), intArg(args, "depth"));
    }

    Object poke(Map<String, Object> args) throws ReflectiveOperationException, ClassNotFoundException {
        if (!"client".equals(args.get("side"))) return server("poke", withTarget("poke", args));
        Map<String, Object> history = ServerCommands.pokeHistory(args, "client");
        if (history != null) return history;
        return Peek.write(
            clientRoot(args),
            (String) args.get("path"),
            (String) args.get("value"),
            intArg(args, "depth"),
            "client");
    }

    /** The server moves the player at once, the client takes a few ticks to load the other world. */
    @SuppressWarnings("unchecked")
    Object teleport(Map<String, Object> args) {
        Deferred fromServer = server("tp", withTarget("tp", args));
        String me = mc.thePlayer == null ? null : mc.thePlayer.getCommandSenderName();
        long deadline = System.currentTimeMillis() + 30_000;
        return new Deferred() {

            private Map<String, Object> moved;

            @Override
            public Object poll(Phase phase) throws Exception {
                if (moved == null) {
                    moved = (Map<String, Object>) fromServer.poll(phase);
                    if (moved == null) return null;
                }
                if (phase != Phase.CLIENT_END || !String.valueOf(moved.get("player"))
                    .equals(me)) return phase == Phase.CLIENT_END ? moved : null;
                int dim = ((Long) moved.get("dim")).intValue();
                boolean there = mc.thePlayer != null && mc.theWorld != null
                    && mc.thePlayer.dimension == dim
                    && !(mc.currentScreen instanceof GuiDownloadTerrain)
                    && Math.abs(mc.thePlayer.posX - ((Number) moved.get("x")).doubleValue()) < 2
                    && Math.abs(mc.thePlayer.posZ - ((Number) moved.get("z")).doubleValue()) < 2;
                if (there) {
                    moved.put("clientDim", (long) mc.thePlayer.dimension);
                    return moved;
                }
                if (System.currentTimeMillis() > deadline) {
                    moved.put("warning", "the server moved the player but the client hasn't caught up after 30s");
                    return moved;
                }
                return null;
            }

            @Override
            public void cancel() {
                fromServer.cancel();
            }
        };
    }

    Object clientRoot(Map<String, Object> args) throws ClassNotFoundException {
        String root = (String) args.get("root");
        switch (root) {
            case "mc":
                return mc;
            case "player":
                return mc.thePlayer;
            case "world":
                return mc.theWorld;
            case "screen":
                return mc.currentScreen;
            case "class":
                return ServerCommands.staticsRoot(args);
            case "tile": {
                Map<String, Object> target = withTarget("peek", args);
                if (!(target.containsKey("x") && target.containsKey("y") && target.containsKey("z"))) {
                    throw new CommandException("bad_args", "x, y and z go together");
                }
                TileEntity tile = mc.theWorld == null ? null
                    : mc.theWorld.getTileEntity(intArg(target, "x"), intArg(target, "y"), intArg(target, "z"));
                if (tile == null) throw new CommandException("not_found", "no tile entity there on the client");
                return tile;
            }
            default:
                throw new CommandException("bad_args", "root " + root + " is server only, use --side server");
        }
    }

    /** The server changes the world, then the client skips its own fade so the next frame already shows it. */
    @SuppressWarnings("unchecked")
    Object weather(Map<String, Object> args) {
        Deferred fromServer = server("weather", args);
        String set = (String) args.get("set");
        return new Deferred() {

            private Map<String, Object> out;
            private long until;

            @Override
            public Object poll(Phase phase) throws Exception {
                if (out == null) {
                    out = (Map<String, Object>) fromServer.poll(phase);
                    if (out == null) return null;
                    // The server's own rain flip sends a packet that restarts the client's fade, sometimes after
                    // this. Snapping again for a few ticks outlasts it.
                    until = runtime.clientTicks() + 10;
                    if (mc.theWorld != null && args.containsKey("time")) {
                        long now = mc.theWorld.getWorldTime();
                        mc.theWorld.setWorldTime(now - Math.floorMod(now, 24000L) + (Long) args.get("time"));
                    }
                }
                if (mc.theWorld == null) return out;
                if (set != null) snapClient(set);
                if (set != null && runtime.clientTicks() < until) return null;
                // What the sky draws with, rather than flags the client never gets told about.
                float rain = mc.theWorld.getRainStrength(1F);
                float thunder = mc.theWorld.getWeightedThunderStrength(1F);
                out.put("clientWeather", thunder > 0.9F ? "thunder" : rain > 0.2F ? "rain" : "clear");
                out.put("clientRainStrength", (double) rain);
                return out;
            }

            @Override
            public void cancel() {
                fromServer.cancel();
            }
        };
    }

    void snapClient(String set) {
        boolean rain = !"clear".equals(set);
        boolean thunder = "thunder".equals(set);
        mc.theWorld.getWorldInfo()
            .setRaining(rain);
        mc.theWorld.getWorldInfo()
            .setThundering(thunder);
        Weather.snap(mc.theWorld, rain, thunder);
    }
}
