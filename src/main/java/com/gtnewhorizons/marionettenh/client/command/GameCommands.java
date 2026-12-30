package com.gtnewhorizons.marionettenh.client.command;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import com.gtnewhorizons.marionettenh.client.ClientRuntime;
import com.gtnewhorizons.marionettenh.common.ServerRuntime;
import com.gtnewhorizons.marionettenh.common.command.CommonCommands;
import com.gtnewhorizons.marionettenh.common.command.ServerCommands;
import com.gtnewhorizons.marionettenh.common.inspect.LiveArgs;
import com.gtnewhorizons.marionettenh.common.script.ScriptRunner;
import com.gtnewhorizons.marionettenh.compat.angelica.AngelicaF3;
import com.gtnewhorizons.marionettenh.compat.angelica.AngelicaFlyby;
import com.gtnewhorizons.marionettenh.log.LogReader;
import com.gtnewhorizons.marionettenh.log.WaitGuard;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Deferred;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Handler;
import com.gtnewhorizons.marionettenh.network.Dispatcher.Phase;

/** The handlers behind the command table. Everything in here runs on the client thread. */
public final class GameCommands extends ClientCommands {

    private final ServerSideCommands server;
    private final StateCommands state;
    private final TooltipCommands tooltips;
    private final WaitCommands waits;
    private final RenderCommands render;
    private final MouseCommands mouse;
    private final KeyboardCommands keyboard;
    private final AimCommands aim;
    private final PlayCommands play;
    private final ChatCommands chat;
    private final WorldCommands worlds;
    private final ControlCommands control;
    private final VideoCommands videos;

    public GameCommands(ClientRuntime runtime) {
        super(runtime);
        server = new ServerSideCommands(runtime);
        state = new StateCommands(runtime);
        tooltips = new TooltipCommands(runtime);
        waits = new WaitCommands(runtime, server);
        render = new RenderCommands(runtime);
        mouse = new MouseCommands(runtime);
        keyboard = new KeyboardCommands(runtime);
        aim = new AimCommands(runtime, server);
        play = new PlayCommands(runtime, keyboard);
        chat = new ChatCommands(runtime);
        worlds = new WorldCommands(runtime);
        control = new ControlCommands(runtime);
        videos = new VideoCommands(runtime);
        LiveArgs.client = new LiveArgs.ClientSide() {

            @Override
            public EntityPlayer player() {
                return mc.thePlayer;
            }

            @Override
            public World world() {
                return mc.theWorld;
            }
        };
    }

    public Map<String, Handler> handlers() {
        Map<String, Handler> h = new LinkedHashMap<>();
        h.put("quit", state::quit);
        h.put("keep", args -> ServerRuntime.keep(runtime.idle, args));
        h.put("state", state::state);
        h.put("ui", state::ui);
        h.put("tooltip", tooltips::tooltip);
        h.put("events", state::events);
        h.put("logs", args -> LogReader.read(mc.mcDataDir, args));
        h.put("wait-for", waits::waitFor);
        h.put("screenshot", render::screenshot);
        h.put("video", videos::video);
        h.put("sync", args -> new Sync(runtime, intArg(args, "ticks"), ((Number) args.get("timeout")).doubleValue()));
        h.put("click-slot", synced(mouse::clickSlot));
        h.put("click-at", synced(mouse::clickAt));
        h.put("drag", mouse::drag);
        h.put("chat-click", chat::chatClick);
        h.put("chat-print", chat::chatPrint);
        h.put("send-packet", synced(SendPacket::send));
        h.put("window-click", synced(WindowClick::send));
        h.put("click-list", mouse::clickList);
        h.put("scroll", mouse::scroll);
        h.put("connect", worlds::connect);
        h.put("language", worlds::language);
        h.put("key", synced(keyboard::key));
        h.put("close", keyboard::close);
        h.put("type", keyboard::type);
        h.put("look", aim::look);
        h.put("use", synced(args -> expectScreen(aim.new WorldClickTask(true, args), args)));
        h.put("attack", synced(args -> expectScreen(aim.new WorldClickTask(false, args), args)));
        h.put("play", synced(play::play));
        h.put("bind", new BindCommands(runtime)::bind);
        h.put("inventory", state::inventory);
        h.put("chat", chat::chat);
        h.put("world", worlds::world);
        h.put("tick-freeze", control::tickFreeze);
        h.put("input-lock", control::inputLock);
        h.put("window-title", control::windowTitle);
        h.put("tick-unfreeze", control::tickUnfreeze);
        h.put("tick-step", control::tickStep);
        h.put("dump-tooltips", tooltips::dumpTooltips);
        h.put("items", tooltips::items);
        h.putAll(new CommonCommands(() -> mc.mcDataDir, true, () -> mc.theWorld).handlers());
        for (String name : new ServerCommands().handlers()
            .keySet()) {
            h.put(name, server.onServer(name));
        }
        h.put("block", server::block);
        h.put("safe", server::safe);
        h.put("packets", server::packets);
        h.put("net-lag", server::netLag);
        h.put("peek", server::peek);
        h.put("poke", server::poke);
        h.put("tp", server::teleport);
        h.put("weather", server::weather);
        h.put("tick-warp", args -> server("tick-warp", args));
        h.put("run", this::run);
        h.put("render-list", render::renderList);
        h.put("f3", AngelicaF3::run);
        h.put("flyby", args -> AngelicaFlyby.run(args, mc.mcDataDir, runtime.ticks.frozen()));
        h.put("capture-frame", render::captureFrame);
        return h;
    }

    /** Scripts for the client's thread or their own run right here, so they also work with no world open. */
    private Object run(Map<String, Object> args) {
        return switch ((String) args.get("thread")) {
            case "own" -> ScriptRunner.runOnOwnThread(args);
            case "client" -> ScriptRunner.runHere(args);
            default -> server("run", args);
        };
    }

    /** With --sync, runs sync after the command and adds to its reply how that went and any new problem logged. */
    private Handler synced(Handler handler) {
        return args -> {
            if (!Boolean.TRUE.equals(args.get("sync"))) return handler.run(args);
            WaitGuard guard = CommonCommands.guard(mc.mcDataDir, args, true);
            Object started = handler.run(args);
            return new Deferred() {

                private Object done = started instanceof Deferred ? null : started;
                private Sync sync;

                @Override
                public Object poll(Phase phase) throws Exception {
                    if (done == null) done = ((Deferred) started).poll(phase);
                    if (done == null) return null;
                    if (sync == null) sync = new Sync(runtime, 1, SYNC_SECONDS);
                    Object synced = sync.poll(phase);
                    if (synced == null) return null;
                    Map<String, Object> out = map();
                    if (done instanceof Map) {
                        for (Map.Entry<?, ?> entry : ((Map<?, ?>) done).entrySet()) {
                            out.put(String.valueOf(entry.getKey()), entry.getValue());
                        }
                    }
                    out.put("screen", screenName());
                    out.put("sync", synced);
                    Map<String, Object> problem = guard.poll();
                    if (problem != null) out.put("problem", problem.get("problem"));
                    return out;
                }

                @Override
                public void cancel() {
                    if (started instanceof Deferred) ((Deferred) started).cancel();
                    if (sync != null) sync.cancel();
                }
            };
        };
    }

    private static final double SYNC_SECONDS = 10;
}
