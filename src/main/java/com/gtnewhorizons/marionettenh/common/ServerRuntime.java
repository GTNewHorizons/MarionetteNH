package com.gtnewhorizons.marionettenh.common;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizons.marionettenh.Tags;
import com.gtnewhorizons.marionettenh.command.Durations;
import com.gtnewhorizons.marionettenh.common.command.CommonCommands;
import com.gtnewhorizons.marionettenh.common.command.ServerCommands;
import com.gtnewhorizons.marionettenh.common.debug.Holds;
import com.gtnewhorizons.marionettenh.common.hotswap.Hotswap;
import com.gtnewhorizons.marionettenh.common.inspect.PeekWait;
import com.gtnewhorizons.marionettenh.common.script.ClassFiles;
import com.gtnewhorizons.marionettenh.common.script.GameThread;
import com.gtnewhorizons.marionettenh.common.script.ScriptRunner;
import com.gtnewhorizons.marionettenh.common.world.Freeze;
import com.gtnewhorizons.marionettenh.common.world.PlayerInfo;
import com.gtnewhorizons.marionettenh.common.world.TickFreeze;
import com.gtnewhorizons.marionettenh.log.LogReader;
import com.gtnewhorizons.marionettenh.log.LogTail;
import com.gtnewhorizons.marionettenh.log.WaitGuard;
import com.gtnewhorizons.marionettenh.network.CommandException;
import com.gtnewhorizons.marionettenh.network.ControlServer;
import com.gtnewhorizons.marionettenh.network.Dispatcher;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Handler;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;
import com.gtnewhorizons.marionettenh.session.GameRegistry;
import com.gtnewhorizons.marionettenh.session.IdleClosed;
import com.gtnewhorizons.marionettenh.session.IdleTimer;
import com.gtnewhorizons.marionettenh.session.LaunchRecord;
import com.gtnewhorizons.marionettenh.session.OwnerFile;
import com.gtnewhorizons.marionettenh.session.WaitHistory;
import com.gtnewhorizons.marionettenh.util.Clock;
import com.gtnewhorizons.marionettenh.util.FileWait;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** The control socket on a dedicated server. Handlers run on the server thread, between ticks. */
public final class ServerRuntime {

    private static final Logger LOG = LogManager.getLogger("marionettenh");

    private final File gameDir;
    private final Dispatcher dispatcher;
    private final ControlServer server;
    private volatile long ticks;
    private volatile Thread serverThread;
    private final IdleTimer idle = IdleTimer.fromEnvironment(System.getenv());
    private volatile int players;
    private boolean closing;
    /** A command is running on the server thread. */
    private boolean pumping;
    private boolean saidClosing;
    private boolean idleFailureLogged;
    private static final long STALL_MS = 2000;
    private static final int STACK_FRAMES = 64;

    public ServerRuntime(File gameDir) {
        this.gameDir = gameDir;
        dispatcher = new Dispatcher(handlers());
        server = new ControlServer(dispatcher, this::hello, gameDir);
        server.setIdleTimer(idle);
        server.setOffThread("hold", Holds::run);
        server.setStuck(Holds::held);
        setScriptCommands(server);
        server.setUnlisted("unfreeze-on-hang-up", TickFreeze::unfreezeOnHangUp);
    }

    /** What the CLI's compiler asks for, the same on both sides. */
    public static void setScriptCommands(ControlServer server) {
        server.setUnlisted("class-files", ClassFiles::run);
        server.setUnlisted("store-script", ScriptRunner::store);
    }

    /** Everything a dedicated server answers. The table's onDedicated flags are tested against this. */
    public Map<String, Handler> handlers() {
        Map<String, Handler> h = new LinkedHashMap<>();
        h.put("quit", this::quit);
        h.put("keep", args -> keep(idle, args));
        h.put("state", this::state);
        h.put("logs", args -> LogReader.read(gameDir, args));
        h.put("wait-for", this::waitFor);
        h.put("tick-freeze", TickFreeze::freeze);
        h.put("tick-unfreeze", TickFreeze::unfreeze);
        h.put("tick-step", TickFreeze::step);
        h.putAll(new ServerCommands().handlers());
        h.putAll(new CommonCommands(() -> gameDir, false, ServerRuntime::overworld).handlers());
        return h;
    }

    private static WorldServer overworld() {
        MinecraftServer server = MinecraftServer.getServer();
        return server == null || server.worldServers.length == 0 ? null : server.worldServers[0];
    }

    public void start() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        LaunchRecord.write(gameDir);
        try {
            server.start(Integer.getInteger("marionette.port", 0));
        } catch (IOException e) {
            LOG.error("Could not open the Marionette control socket", e);
        }
        announce(gameDir, idle);
    }

    /** Both sides, once the socket is open: whose game this is, and that it's running at all. */
    public static void announce(File gameDir, IdleTimer idle) {
        IdleClosed.clear(gameDir);
        // Only a game some session started may close itself, or one a command drives later on
        if (OwnerFile.claimForGame(gameDir, System.getenv(), pid()) != null) idle.arm();
        GameRegistry.register(gameDir, pid());
    }

    /** The keep command, the same on both sides. */
    public static Object keep(IdleTimer idle, Map<String, Object> args) {
        if (args.containsKey("for")) {
            long ms = Durations.parse((String) args.get("for"));
            if (ms <= 0) throw new CommandException("bad_args", "keep --for needs some time, --off lets it go");
            idle.keep(ms);
        } else if (Boolean.TRUE.equals(args.get("off"))) {
            idle.keep(0);
        }
        return idle.describe();
    }

    public static long pid() {
        String name = ManagementFactory.getRuntimeMXBean()
            .getName();
        int at = name.indexOf('@');
        try {
            return Long.parseLong(at < 0 ? name : name.substring(0, at));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private Map<String, Object> hello() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mod", Tags.VERSION);
        out.put("side", "server");
        out.put("pid", pid());
        out.put("minecraft", "1.7.10");
        out.put("java", System.getProperty("java.version"));
        out.put("fileEncoding", System.getProperty("file.encoding"));
        out.put("gameDir", gameDir.getAbsolutePath());
        out.put("gregtech", Loader.isModLoaded("gregtech"));
        out.put("deobf", Hotswap.isDev());
        out.put("redefinition", Clock.redefinition());
        Clock.stamp(out);
        out.put("idle", idle.describe());
        out.put("players", (long) players);
        MinecraftServer server = MinecraftServer.getServer();
        // How a client's CLI finds the server that client is on
        if (server != null) out.put("serverPort", (long) server.getPort());
        long lastPump = dispatcher.lastPumpMs();
        out.put("serverThreadRunning", lastPump != 0);
        out.put("hotswap", Hotswap.status());
        out.put("frozen", TickFreeze.frozen());
        long age = lastPump == 0 ? -1 : System.currentTimeMillis() - lastPump;
        out.put("lastTickMsAgo", age);
        // As the client does, so the CLI can tell a server busy with a Marionette command from a hung one
        Thread thread = serverThread;
        if (thread != null && age > STALL_MS) {
            List<String> stack = new ArrayList<>();
            StackTraceElement[] frames = thread.getStackTrace();
            for (int i = 0; i < Math.min(STACK_FRAMES, frames.length); i++) {
                stack.add(frames[i].toString());
            }
            out.put("serverThreadStack", stack);
        }
        return out;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (serverThread == null) serverThread = Thread.currentThread();
        if (event.phase == TickEvent.Phase.START) {
            pump(Phase.CLIENT_START);
            // Ticks that a command runs itself, tick-step or a script, go through
            if (!pumping) TickFreeze.holdTick(this::betweenTicks);
            return;
        }
        ticks++;
        GameThread.SERVER.passed();
        betweenTicks();
    }

    private void betweenTicks() {
        pump(Phase.CLIENT_END);
        try {
            closeWhenIdle();
        } catch (Throwable t) {
            // Must never take the server down, or not this way
            if (!idleFailureLogged) LOG.error("Marionette could not check how long the server has been idle", t);
            idleFailureLogged = true;
        }
    }

    private void closeWhenIdle() {
        MinecraftServer minecraft = MinecraftServer.getServer();
        if (minecraft == null || closing) return;
        players = minecraft.getConfigurationManager().playerEntityList.size();
        boolean due = idle.step(System.currentTimeMillis(), players > 0, false);
        if (due) {
            closing = true;
            LOG.warn(
                "Nothing has used this server for {}, so Marionette is saving and closing it. keep --for 3h holds one"
                    + " open",
                Durations.format(idle.idleMs()));
            IdleClosed.write(gameDir, idle.idleMs());
            minecraft.initiateShutdown();
            return;
        }
        boolean soon = idle.closingSoon();
        if (soon && !saidClosing) {
            LOG.warn(
                "Nothing is using this server, so Marionette closes it in {}",
                Durations.format(idle.closesInMs()));
        }
        saidClosing = soon;
    }

    private void pump(Phase phase) {
        boolean nested = pumping;
        pumping = true;
        try {
            dispatcher.pump(phase);
            if (phase == Phase.CLIENT_END) GameThread.SERVER.runQueued();
        } catch (Throwable t) {
            // A control tool must never be the thing that takes the server down.
            LOG.error("Marionette pump failed", t);
        } finally {
            pumping = nested;
        }
    }

    private Object quit(Map<String, Object> args) {
        MinecraftServer.getServer()
            .initiateShutdown();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stopping", Boolean.TRUE);
        return out;
    }

    private Object state(Map<String, Object> args) {
        Map<String, Object> out = new LinkedHashMap<>();
        MinecraftServer server = MinecraftServer.getServer();
        out.put("side", "server");
        out.put("ticks", ticks);
        out.put("frozen", TickFreeze.frozen());
        Clock.stamp(out);
        List<Object> players = new ArrayList<>();
        for (Object player : server.getConfigurationManager().playerEntityList) {
            players.add(PlayerInfo.describe((EntityPlayerMP) player));
        }
        out.put("players", players);
        List<Object> worlds = new ArrayList<>();
        for (WorldServer world : server.worldServers) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("dimension", (long) world.provider.dimensionId);
            Map<String, Object> spawn = new LinkedHashMap<>();
            spawn.put("x", (long) world.getSpawnPoint().posX);
            spawn.put("y", (long) world.getSpawnPoint().posY);
            spawn.put("z", (long) world.getSpawnPoint().posZ);
            row.put("spawn", spawn);
            row.put("time", world.getTotalWorldTime());
            row.put("entities", (long) world.loadedEntityList.size());
            row.put("tileEntities", (long) world.loadedTileEntityList.size());
            if (Freeze.frozen(world)) row.put("frozen", Boolean.TRUE);
            worlds.add(row);
        }
        out.put("worlds", worlds);
        return out;
    }

    private Object waitFor(Map<String, Object> args) {
        if (args.containsKey("peek")) return new PeekWait(
            new ServerCommands().handlers()
                .get("peek"),
            args,
            gameDir);
        String key = WaitHistory.key(args);
        long started = System.currentTimeMillis();
        long deadline = started + (long) (((Number) args.get("timeout")).doubleValue() * 1000);
        LogTail tail = args.containsKey("log")
            ? new LogTail(
                LogReader.liveLogs(gameDir),
                CommonCommands.pattern(args, "log", 0),
                Boolean.TRUE.equals(args.get("log-from-start")))
            : null;
        FileWait file = CommonCommands.fileWait(args);
        long target = args.containsKey("ticks") ? ticks + (Long) args.get("ticks") : -1;
        if (tail == null && file == null && target < 0 && !args.containsKey("ready")) {
            throw new CommandException(
                "needs_client",
                "a dedicated server can only wait for ready, ticks, log, file or peek");
        }
        WaitGuard guard = CommonCommands.guard(gameDir, args, tail != null || file != null);
        long stuckMs = CommonCommands.stuckMs(args);
        int show = ((Number) args.get("show")).intValue();
        return (Deferred) phase -> {
            if (phase != Phase.CLIENT_END) return null;
            boolean holds = tail != null ? tail.poll() : file != null ? file.poll() : target < 0 || ticks >= target;
            if (holds) {
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("matched", Boolean.TRUE);
                long waited = System.currentTimeMillis() - started;
                out.put("waitedMs", waited);
                if (waited > 100) WaitHistory.record(gameDir, key, waited);
                if (tail != null) out.put("line", tail.matched());
                if (file != null) out.putAll(file.result(show));
                return out;
            }
            CommonCommands.failIfGuarded(guard, System.currentTimeMillis() - started);
            if (file != null) CommonCommands.failIfFileStuck(file, stuckMs);
            if (System.currentTimeMillis() > deadline) {
                throw new CommandException(
                    "timeout",
                    "condition never held" + (file != null ? ": " + file.describe() : "")
                        + WaitHistory.hint(gameDir, key)
                        + (TickFreeze.frozen() ? ". " + TickFreeze.HINT : ""),
                    file != null ? java.util.Collections.<String, Object>singletonMap("resume", file.resume()) : null);
            }
            return null;
        };
    }
}
