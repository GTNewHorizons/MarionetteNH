package com.gtnewhorizons.marionettenh.client;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Mouse;

import com.gtnewhorizons.marionettenh.Tags;
import com.gtnewhorizons.marionettenh.client.command.GameCommands;
import com.gtnewhorizons.marionettenh.client.input.InputDriver;
import com.gtnewhorizons.marionettenh.client.input.InputLock;
import com.gtnewhorizons.marionettenh.client.input.RealInput;
import com.gtnewhorizons.marionettenh.client.video.VideoRecorder;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.command.Durations;
import com.gtnewhorizons.marionettenh.common.ServerRuntime;
import com.gtnewhorizons.marionettenh.common.command.ServerCommands;
import com.gtnewhorizons.marionettenh.common.debug.Holds;
import com.gtnewhorizons.marionettenh.common.hotswap.Hotswap;
import com.gtnewhorizons.marionettenh.common.script.GameThread;
import com.gtnewhorizons.marionettenh.network.ControlServer;
import com.gtnewhorizons.marionettenh.network.Dispatcher;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;
import com.gtnewhorizons.marionettenh.session.IdleClosed;
import com.gtnewhorizons.marionettenh.session.IdleTimer;
import com.gtnewhorizons.marionettenh.session.LaunchRecord;
import com.gtnewhorizons.marionettenh.util.Clock;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

/** Owns everything Marionette does in the client and hooks it into the game loop. */
public final class ClientRuntime {

    private static final Logger LOG = LogManager.getLogger("marionettenh");
    private static final long STALL_MS = 2000;
    private static final int STACK_FRAMES = 64;

    private final Minecraft mc = Minecraft.getMinecraft();
    public final EventLog events = new EventLog();
    /** The chat event whose line the chat window prints next. */
    private ClientChatReceivedEvent lastChat;
    public final TickControl ticks = new TickControl(this::pumpServerSide);
    public final InputDriver input = new InputDriver();
    public final Trouble trouble = new Trouble(mc, events);
    public final Settling settling = new Settling();
    private final Dispatcher dispatcher;
    private final Dispatcher serverSide = new Dispatcher(new ServerCommands().handlers());
    private final ControlServer server;
    private final Deque<Runnable> nextTick = new ArrayDeque<>();
    private volatile Thread clientThread;
    private volatile long clientTicks;
    private volatile Thread integratedServerThread;
    private volatile long lastClientTick;
    /** When the integrated server last had a reason not to tick: none running, or the pause menu. */
    private volatile long serverExcusedAt;
    private boolean firstTick = true;
    private long fpsWindowStart;
    private int fpsFrames;
    private volatile long fps;
    public final IdleTimer idle = IdleTimer.fromEnvironment(System.getenv());
    private final IdleCountdown countdown = new IdleCountdown();
    private final RealInput realInput = new RealInput();
    private boolean closing;
    /** The recording that's going, or the last one. */
    public VideoRecorder video;
    private boolean idleFailureLogged;

    public ClientRuntime() {
        dispatcher = new Dispatcher(settling.counting(new GameCommands(this).handlers()));
        server = new ControlServer(dispatcher, this::hello, mc.mcDataDir);
        dispatcher.setWatchdog(trouble);
        server.setIdleTimer(idle);
        server.setOffThread("hold", Holds::run);
        server.setStuck(Holds::held);
        ServerRuntime.setScriptCommands(server);
        server.setAlerts(trouble::drain);
        server.setOpenTrouble(() -> trouble.open);
        ChatTrace.listen(this::onChatPrinted);
    }

    public void start() {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(ticks);
        MinecraftForge.EVENT_BUS.register(this);
        if (InputLock.on) setInputLock(true);
        WindowTitle.applyFromEnvironment();
        LaunchRecord.write(mc.mcDataDir);
        try {
            server.start(Integer.getInteger("marionette.port", 0));
        } catch (IOException e) {
            LOG.error("Could not open the Marionette control socket", e);
        }
        ServerRuntime.announce(mc.mcDataDir, idle);
    }

    public long clientTicks() {
        return clientTicks;
    }

    /** Client thread only. */
    public void setInputLock(boolean value) {
        InputLock.on = value;
        input.setLocked(value);
        if (value) {
            if (Mouse.isGrabbed()) Mouse.setGrabbed(false);
        } else if (mc.inGameHasFocus && mc.currentScreen == null) {
            // Never grab here, the user may be typing in another window. Their next click into the game grabs it.
            mc.inGameHasFocus = false;
        }
    }

    /** Runs a command on the integrated server's thread. */
    public CompletableFuture<Object> onServerThread(String command, Map<String, Object> args) {
        return serverSide.submit(CommandTable.get(command), args);
    }

    private void pumpServerSide() {
        try {
            serverSide.pump(Phase.CLIENT_END);
        } catch (Throwable t) {
            LOG.error("Marionette server pump failed", t);
        }
        GameThread.SERVER.runQueued();
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        integratedServerThread = Thread.currentThread();
        GameThread.SERVER.passed();
        pumpServerSide();
    }

    public long fps() {
        return fps;
    }

    public void event(String type, Map<String, Object> data) {
        events.add(type, data);
    }

    public void runNextTick(Runnable action) {
        nextTick.add(action);
    }

    /** Answered on a socket thread. Reads only volatile fields and system properties, never game state. */
    private Map<String, Object> hello() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mod", Tags.VERSION);
        out.put("side", "client");
        out.put("pid", ServerRuntime.pid());
        out.put("minecraft", "1.7.10");
        out.put("java", System.getProperty("java.version"));
        out.put("fileEncoding", System.getProperty("file.encoding"));
        out.put("gameDir", mc.mcDataDir.getAbsolutePath());
        out.put("input", input.backendName());
        out.put("nei", Loader.isModLoaded("NotEnoughItems"));
        out.put("frozen", ticks.frozen());
        out.put("inputLocked", InputLock.on);
        out.put("label", WindowTitle.label);
        out.put("muted", Mute.muted(mc));
        out.put("idle", idle.describe());
        out.put("trouble", trouble.open);
        out.put("deobf", Hotswap.isDev());
        out.put("redefinition", Clock.redefinition());
        Clock.stamp(out);
        long lastPump = dispatcher.lastPumpMs();
        boolean pumping = lastPump != 0;
        out.put("clientThreadRunning", pumping);
        long age = pumping ? System.currentTimeMillis() - lastPump : -1;
        out.put("lastFrameMsAgo", age);
        Thread thread = clientThread;
        if (thread != null && age > STALL_MS) {
            List<String> stack = new ArrayList<>();
            StackTraceElement[] frames = thread.getStackTrace();
            // Deep enough to reach the pump under a command's own work, which tells the CLI it isn't a hang
            for (int i = 0; i < Math.min(STACK_FRAMES, frames.length); i++) {
                stack.add(frames[i].toString());
            }
            out.put("clientThreadStack", stack);
        }
        describeIntegratedServer(out);
        return out;
    }

    /**
     * How long the singleplayer server hasn't run a tick, when it should have. Its thread can hang while the client
     * goes on drawing, which looks like a world where nothing happens. Pumped while frozen as well, so a freeze isn't
     * one.
     */
    private void describeIntegratedServer(Map<String, Object> out) {
        Thread thread = integratedServerThread;
        long excused = serverExcusedAt;
        // Without a client tick nothing says whether the server has a world to run, and the client's own silence is
        // reported already
        if (thread == null || !thread.isAlive()
            || excused == 0
            || System.currentTimeMillis() - lastClientTick > STALL_MS) return;
        long age = System.currentTimeMillis() - Math.max(serverSide.lastPumpMs(), excused);
        out.put("lastTickMsAgo", age);
        if (age <= STALL_MS) return;
        List<String> stack = new ArrayList<>();
        StackTraceElement[] frames = thread.getStackTrace();
        for (int i = 0; i < Math.min(STACK_FRAMES, frames.length); i++) stack.add(frames[i].toString());
        out.put("serverThreadStack", stack);
    }

    /** Each client tick, so the server's silence only counts while it has a world to run. */
    private void excuseServer() {
        lastClientTick = System.currentTimeMillis();
        if (mc.theWorld == null || !mc.isIntegratedServerRunning() || mc.isGamePaused() && !ticks.frozen())
            serverExcusedAt = System.currentTimeMillis();
    }

    private boolean pinFailureLogged;

    /** Outside pump's own guard, so a backend that breaks mid-run is logged once and not a crash every frame. */
    private void applyPins() {
        try {
            input.applyPins();
        } catch (Throwable t) {
            if (!pinFailureLogged) LOG.error("Marionette could not apply held input", t);
            pinFailureLogged = true;
        }
    }

    private void pump(Phase phase) {
        try {
            // First, so a wait that would only time out on a death or crash screen is stopped in this same pump
            if (phase == Phase.CLIENT_END || phase == Phase.RENDER_START) trouble.check();
            dispatcher.pump(phase);
        } catch (Throwable t) {
            // A control tool must never be the thing that takes the game down.
            LOG.error("Marionette pump failed", t);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            if (firstTick) {
                firstTick = false;
                clientThread = Thread.currentThread();
                if (Mute.wanted()) Mute.apply(mc);
            }
            // An agent's game window is rarely the focused one, and a paused world looks like a hang. Every tick since
            // the options get reloaded later on and would turn it back on
            mc.gameSettings.pauseOnLostFocus = false;
            excuseServer();
            ticks.onClientTickStart();
            applyPins();
            pump(Phase.CLIENT_START);
            return;
        }
        clientTicks++;
        pump(Phase.CLIENT_END);
        Runnable action;
        while ((action = nextTick.poll()) != null) {
            try {
                action.run();
            } catch (Throwable t) {
                // Out here a throw would go up through FML's tick event and crash the game.
                LOG.error("Marionette next-tick action failed", t);
            }
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            applyPins();
            pump(Phase.RENDER_START);
            return;
        }
        GameThread.CLIENT.passed();
        pump(Phase.RENDER_END);
        GameThread.CLIENT.runQueued();
        if (video != null) video.frameDrawn();
        try {
            closeWhenIdle();
        } catch (Throwable t) {
            if (!idleFailureLogged) LOG.error("Marionette could not check how long the game has been idle", t);
            idleFailureLogged = true;
        }
        fpsFrames++;
        long now = System.currentTimeMillis();
        if (now - fpsWindowStart >= 1000) {
            fps = fpsWindowStart == 0 ? 0 : fpsFrames * 1000L / (now - fpsWindowStart);
            fpsFrames = 0;
            fpsWindowStart = now;
        }
    }

    /** Every frame rather than every tick, since the title screen and a frozen world count as well. */
    private void closeWhenIdle() {
        if (closing) return;
        boolean handedOver = !InputLock.on;
        // A recording has a limit of its own
        boolean inUse = realInput.happened() && handedOver || othersOnLan() || video != null && video.running();
        if (idle.step(System.currentTimeMillis(), inUse, handedOver)) {
            closing = true;
            LOG.warn(
                "Nothing has used this game for {}, so Marionette is saving and closing it. keep --for 3h holds one open",
                Durations.format(idle.idleMs()));
            IdleClosed.write(mc.mcDataDir, idle.idleMs());
            mc.shutdown();
            return;
        }
        countdown.show(idle.closingSoon() ? idle.closesInMs() : -1, handedOver);
    }

    /** Someone else is playing in this client's world. */
    private boolean othersOnLan() {
        net.minecraft.server.integrated.IntegratedServer world = mc.getIntegratedServer();
        return world != null && world.getPublic() && world.getCurrentPlayerCount() > 1;
    }

    private static Map<String, Object> data(String key, Object value) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(key, value);
        return out;
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        event(
            "gui_open",
            data(
                "screen",
                event.gui == null ? null
                    : event.gui.getClass()
                        .getName()));
    }

    /** A line printed by client code. One from the server has been through onChat just before. */
    private void onChatPrinted(net.minecraft.util.IChatComponent line) {
        ClientChatReceivedEvent received = lastChat;
        lastChat = null;
        if (received != null && received.message == line) return;
        Map<String, Object> data = data(
            "text",
            EnumChatFormatting.getTextWithoutFormattingCodes(line.getUnformattedText()));
        data.put("local", Boolean.TRUE);
        event("chat", data);
    }

    @SubscribeEvent
    public void onChat(ClientChatReceivedEvent event) {
        lastChat = event;
        String text = event.message == null ? "" : event.message.getUnformattedText();
        Map<String, Object> data = data("text", EnumChatFormatting.getTextWithoutFormattingCodes(text));
        String failure = commandFailure(event.message);
        if (failure != null) data.put("commandError", failure);
        event("chat", data);
    }

    /**
     * Vanilla and Forge answer a failed command with a red message, so a red message is a command saying it failed.
     * The translation key when there is one (commands.generic.notFound and the like), else "red".
     */
    static String commandFailure(net.minecraft.util.IChatComponent message) {
        if (message == null || message.getChatStyle()
            .getColor() != EnumChatFormatting.RED) return null;
        if (message instanceof net.minecraft.util.ChatComponentTranslation)
            return ((net.minecraft.util.ChatComponentTranslation) message).getKey();
        return "red";
    }

    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.world.isRemote) event("world_load", data("dimension", (long) event.world.provider.dimensionId));
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world.isRemote) event("world_unload", data("dimension", (long) event.world.provider.dimensionId));
    }

    @SubscribeEvent
    public void onConnect(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        event("connected", data("local", event.isLocal));
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        event("disconnected", new LinkedHashMap<String, Object>());
    }
}
