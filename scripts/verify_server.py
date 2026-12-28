#!/usr/bin/env python3
"""Checks a running dedicated server through the real CLI.

    python scripts/verify_server.py --dir run/server

Exit code 0 means every check passed. Add --gt on a server with GregTech, --quit to stop it afterwards.
"""
import argparse
import json
import os
import subprocess
import sys
import threading
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLI = os.path.join(ROOT, "build", "cli", "marionette.jar")

# Under Claude Code a command stops at 110 seconds and one that could take longer is refused, which fails checks here
os.environ.setdefault("MARIONETTE_MAX_BLOCK_SECONDS", "0")

failures = []
args = None


def mar(command, *rest):
    done = subprocess.run(["java", "-jar", CLI, "--dir", args.dir, command] + [str(r) for r in rest],
                          capture_output=True, text=True, encoding="utf-8")
    if not done.stdout.strip():
        return {"ok": False, "error": {"code": "cli", "message": done.stderr}}
    return json.loads(done.stdout)


def must(command, *rest):
    reply = mar(command, *rest)
    if not reply.get("ok"):
        check(False, f"{command} {' '.join(map(str, rest))} failed: {json.dumps(reply)[:600]}")
        return {}
    return reply["result"]


def check(condition, label):
    print(("PASS " if condition else "FAIL ") + label, flush=True)
    if not condition:
        failures.append(label)


def test_tools(sx, sz):
    """inv, inv-set, redstone, watch, snapshot, restore, and multipart parts in block when ProjectRed is there."""
    y = 210
    x = sx + 4
    setblock = lambda bx, by, bz, block: must("command", "--text", f"/setblock {bx} {by} {bz} {block}")
    # Only what this test places, so it runs with just the commands in this repo.
    placed = [(x, y, sz), (x + 1, y, sz), (x + 2, y, sz), (x + 3, y, sz + 2), (x + 4, y, sz + 2), (x + 1, y, sz + 1), (x + 2, y, sz + 1)]
    # Not must: vanilla calls it a failure when there's air there already
    clear = lambda: [mar("command", "--text", f"/setblock {bx} {by} {bz} minecraft:air") for bx, by, bz in placed]
    clear()
    # Still there from the last run, which vanilla calls a failure too
    floor = lambda bx, by, bz, block: mar("command", "--text", f"/setblock {bx} {by} {bz} {block}")
    floor(x + 3, y - 1, sz + 2, "minecraft:stone")
    floor(x + 4, y - 1, sz + 2, "minecraft:stone")

    setblock(x, y, sz, "minecraft:chest")
    put = must("inv-set", "--x", x, "--y", y, "--z", sz, "--slot", 3, "--item", "minecraft:diamond", "--count", 5,
               "--nbt", '{display:{Name:"marionette"}}')
    check(put.get("before") is None and (put.get("after") or {}).get("count") == 5, f"inv-set puts an exact stack ({put.get('after')})")
    listed = must("inv", "--x", x, "--y", y, "--z", sz)
    slot = (listed.get("slots") or [{}])[0]
    check(listed.get("size") == 27 and slot.get("slot") == 3 and "marionette" in json.dumps(slot), "inv lists the slot with its NBT")
    bad = mar("inv-set", "--x", x, "--y", y, "--z", sz, "--slot", 99, "--clear", "true")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "inv-set refuses a slot that isn't there")

    lamp = (x + 2, y, sz)
    setblock(*lamp, "minecraft:redstone_lamp")
    watch = must("watch", "--name", "lamp", "--power", "true", "--x", lamp[0], "--y", lamp[1], "--z", lamp[2])
    # A pack server only knows vanilla methods by their SRG names.
    slot_path = "getStackInSlot(3)" if mar("peek", "--x", x, "--y", y, "--z", sz, "--path", "getStackInSlot(3)").get("ok") else "func_70301_a(3)"
    stack = must("watch", "--name", "diamonds", "--x", x, "--y", y, "--z", sz, "--path", slot_path)
    count_of = lambda value: json.loads(value).get("count") if value.startswith("{") else None
    check(watch.get("value") == "0" and count_of(stack.get("value", "")) == 5, f"watch starts with the current values ({watch.get('value')}, {stack.get('value')})")
    setblock(x + 1, y, sz, "minecraft:redstone_block")
    must("wait-for", "--ticks", 3, "--timeout", 20)
    power = must("redstone", "--x", lamp[0], "--y", lamp[1], "--z", lamp[2])
    check(power.get("powered") is True and power.get("power") == 15 and "west" in power.get("inputs", {}), f"redstone sees the block west of the lamp ({power.get('inputs')})")
    box = must("redstone", "--x", x, "--y", y, "--z", sz, "--x2", x + 4, "--y2", y, "--z2", sz + 2)
    check(any(p.get("x") == lamp[0] for p in box.get("powered", [])), "redstone over a box lists the powered lamp")
    source = must("redstone", "--x", x + 1, "--y", y, "--z", sz)
    check(source.get("outputs", {}).get("east", {}).get("power") == 15, "redstone shows what a block gives out")
    must("inv-set", "--x", x, "--y", y, "--z", sz, "--slot", 3, "--item", "minecraft:diamond", "--count", 7)
    setblock(x + 1, y, sz, "minecraft:air")
    must("wait-for", "--ticks", 3, "--timeout", 20)
    stopped = must("watch", "--stop", "true")
    log_path = watch.get("file", "")
    lines = [l.split(" ", 2) for l in open(log_path, encoding="utf-8").read().splitlines() if l and not l.startswith("#")] if os.path.isfile(log_path) else []
    lamp_values = [l[2] for l in lines if l[1] == "lamp"]
    stack_values = [count_of(l[2]) for l in lines if l[1] == "diamonds"]
    check(lamp_values[-3:] == ["0", "15", "0"], f"watch logs the power each time it changes ({lamp_values[-3:]})")
    check(stack_values[-2:] == [5, 7], f"watch logs a path each time it changes ({stack_values[-2:]})")
    check(len(stopped.get("stopped", [])) == 2 and must("watch").get("watches") == [], "watch --stop stops them all")

    projectred = must("mods", "--filter", "ProjRed").get("count", 0) > 0
    if projectred:
        wire = must("use-item", "--item", "ProjRed|Transmission:projectred.transmission.wire@1", "--x", x + 3, "--y", y - 1, "--z", sz + 2)
        gate = must("use-item", "--item", "ProjRed|Integration:projectred.integration.gate@2", "--x", x + 4, "--y", y - 1, "--z", sz + 2)
        check(wire.get("used") and gate.get("used"), "use-item places a ProjectRed wire and gate")
        parts = must("block", "--x", x + 3, "--y", y, "--z", sz + 2, "--nbt", "false").get("parts", [])
        check(len(parts) == 1 and parts[0].get("colour") == "white" and parts[0].get("on") == "down", f"block decodes a wire ({parts})")
        gparts = must("block", "--x", x + 4, "--y", y, "--z", sz + 2, "--nbt", "false").get("parts", [])
        check(len(gparts) == 1 and gparts[0].get("gate") == "NOT" and gparts[0].get("front") in ("north", "south", "east", "west")
              and len(gparts[0].get("inputs", [])) == 1 and gparts[0].get("inputsOn") == [], f"block decodes a gate ({gparts})")

    # A wall torch on the west face of a stone block. Restore reaches the torch before the stone, so it only stays
    # if restore places it again once the stone is in.
    setblock(x + 2, y, sz + 1, "minecraft:stone")
    setblock(x + 1, y, sz + 1, "minecraft:torch 2")
    snap = must("snapshot", "--name", "verify-tools", "--x", x, "--y", y - 1, "--z", sz, "--x2", x + 4, "--y2", y + 1, "--z2", sz + 2)
    check(snap.get("volume") == 45 and snap.get("tiles", 0) >= 1 and os.path.isfile(snap.get("file", "")), f"snapshot saves the box ({snap.get('tiles')} tiles)")
    check(any(s.get("name") == "verify-tools" for s in must("snapshot").get("snapshots", [])), "snapshot without a name lists it")
    clear()
    gone = mar("inv", "--x", x, "--y", y, "--z", sz)
    check(not gone.get("ok"), "the chest is gone before restore")
    back = must("restore", "--name", "verify-tools")
    check(back.get("tilesRestored", 0) == snap.get("tiles") and "tilesFailed" not in back, f"restore puts every tile back ({back})")
    torch = must("block", "--x", x + 1, "--y", y, "--z", sz + 1, "--nbt", "false")
    check(torch.get("block") == "minecraft:torch" and torch.get("meta") == 2 and "blocksThatWouldNotStay" not in back,
          f"restore keeps a torch whose wall comes after it ({torch.get('block')}@{torch.get('meta')})")
    again = must("inv", "--x", x, "--y", y, "--z", sz)
    check(((again.get("slots") or [{}])[0].get("item") or {}).get("count") == 7, "the chest has its diamonds again")
    if projectred:
        parts = must("block", "--x", x + 3, "--y", y, "--z", sz + 2, "--nbt", "false").get("parts", [])
        check(len(parts) == 1 and parts[0].get("colour") == "white", f"restore brings a multipart back ({parts})")
    clear()


def test_ae2(x, z):
    """A processing pattern into a chest, with what a machine would make handed back by ae-network."""
    y = 200
    blocks = {(0, 0, 0): "appliedenergistics2:tile.BlockCreativeEnergyCell", (1, 0, 0): "appliedenergistics2:tile.BlockDrive",
              (0, 1, 0): "appliedenergistics2:tile.BlockInterface", (0, 0, 1): "appliedenergistics2:tile.BlockCraftingStorage@1",
              (0, 2, 0): "minecraft:chest"}
    at = lambda dx, dy, dz: ["--x", x + dx, "--y", y + dy, "--z", z + dz]
    place = lambda dx, dy, dz, block: must("fill", *at(dx, dy, dz), "--x2", x + dx, "--y2", y + dy, "--z2", z + dz, "--block", block)
    # Nobody is on, and a network with no ticks never comes up
    must("chunk-load", "--x", x, "--z", z, "--radius", 1)
    try:
        for spot, block in blocks.items():
            place(*spot, block)
        must("inv-set", *at(1, 0, 0), "--slot", 0, "--item", "appliedenergistics2:item.ItemBasicStorageCell.4k")
        must("ae-pattern", *at(0, 1, 0), "--in", "minecraft:cobblestone*10", "--out", "minecraft:stone*10")
        must("wait-for", "--ticks", 20, "--timeout", 30)
        must("ae-network", *at(1, 0, 0), "--insert", "minecraft:cobblestone", "--count", 20)
        made = []
        order = threading.Thread(target=lambda: made.append(
            mar("ae-craft", *at(1, 0, 0), "--item", "minecraft:stone", "--count", 20, "--wait", "--timeout", 30)))
        order.start()
        until = time.time() + 20
        while time.time() < until and sum((s["item"] or {}).get("count", 0) for s in must("inv", *at(0, 2, 0)).get("slots", [])) < 20:
            pass
        busy = (must("ae-network", *at(1, 0, 0)).get("cpus") or [{}])[0]
        check(busy.get("busy") is True and busy.get("active") == [{"item": "minecraft:stone@0", "count": 20}],
              f"ae-network says what a crafting CPU waits for ({busy.get('active')})")
        must("ae-network", *at(1, 0, 0), "--insert", "minecraft:stone", "--count", 20)
        order.join()
        check(made and made[0].get("ok") and made[0]["result"].get("done"), f"ae-craft --wait ends when it comes back ({json.dumps(made)[:300]})")
    finally:
        for spot in blocks:
            place(*spot, "minecraft:air")
        must("chunk-load", "--x", x, "--z", z, "--radius", 1, "--release")
        must("entities", "--kill", "--class", "EntityItem", *at(0, 0, 0))


def main():
    global args
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dir", default="run/server")
    parser.add_argument("--gt", action="store_true")
    parser.add_argument("--quit", action="store_true")
    args = parser.parse_args()

    hello = must("hello")
    print(json.dumps(hello))
    check(hello.get("side") == "server" and hello.get("pid", 0) > 0, "hello says it is a server")
    if not hello:
        print(f"\n{len(failures)} failed")
        return 1
    must("wait-for", "--ready", "--timeout", 60)
    state = must("state")
    check(state.get("side") == "server" and len(state.get("worlds", [])) > 0, "state lists the worlds")
    ticks = must("wait-for", "--ticks", 5, "--timeout", 20)
    check(ticks.get("matched") is True, "wait-for counts server ticks")

    needs_client = mar("ui")
    check(not needs_client.get("ok") and needs_client["error"]["code"] == "not_on_this_side", "client commands say why they can't run")
    screen = mar("wait-for", "--screen", "none", "--timeout", 1)
    check(not screen.get("ok") and screen["error"]["code"] == "needs_client", "wait-for only offers what a server has")

    done = must("command", "--text", "/time set 6000")
    check(done.get("result") == 1 and any("6000" in line for line in done.get("output", [])), "command returns its output")
    # Only spawn chunks are loaded with nobody online, and /setblock refuses anywhere else.
    spawn = state["worlds"][0]["spawn"]
    sx, sz = spawn["x"], spawn["z"]
    world_y = 200
    placed_block = must("command", "--text", f"/setblock {sx} {world_y} {sz} minecraft:furnace")
    check(placed_block.get("result") == 1, f"setblock works in a spawn chunk ({placed_block.get('output')})")
    block = must("block", "--x", sx, "--y", world_y, "--z", sz)
    check(block.get("block") == "minecraft:furnace" and "nbt" in block, "block reads the server's world")
    check("client" not in block, "block has no client side here")
    scan = must("scan", "--x", sx, "--y", world_y, "--z", sz, "--radius", 2)
    check(scan.get("tileCount") == 1, "scan finds the tile entity")
    must("command", "--text", f"/setblock {sx} {world_y} {sz} minecraft:air")
    furnace = mar("block", "--x", sx, "--y", world_y, "--z", sz, "--nbt", "false")
    check(furnace.get("result", {}).get("block") == "minecraft:air", "the block is gone again")
    missing_coord = mar("block")
    check(not missing_coord.get("ok") and missing_coord["error"]["code"] == "bad_args", "no crosshair on a server is a clean error")
    server = must("peek", "--root", "server", "--depth", 0)
    check("DedicatedServer" in server.get("class", ""), "peek reads the server")

    result = {}
    waiter = threading.Thread(target=lambda: result.update(mar("wait-for", "--log", "marionette-log-check", "--timeout", 15)))
    waiter.start()
    time.sleep(1)
    must("command", "--text", "/say marionette-log-check")
    waiter.join()
    check(result.get("ok") and "marionette-log-check" in result["result"].get("line", ""), "wait-for sees a new log line")

    mods = must("mods", "--filter", "marionettenh")
    check(mods.get("count") == 1, "mods lists this mod")
    info = must("class-info", "--name", "com.gtnewhorizons.marionettenh.MarionetteNH", "--member", "preInit")
    check(any("preInit" in m for m in info.get("methods", [])), "class-info reads a loaded class")
    recipes = must("recipes", "--source", "vanilla", "--output", "minecraft:stick", "--limit", 2)
    check(recipes.get("matched", 0) >= 1, "recipes works without a client")
    dump = must("dump-ores", "--filter", "^ingotIron$", "--out", "verify-server-ores.jsonl")
    check(dump.get("count", 0) >= 0 and os.path.isfile(dump.get("path", "")), "dumps work without a client")
    logs = must("logs", "--lines", 5)
    check(len(logs.get("lines", [])) > 0, "logs reads the server log")
    fml = must("logs", "--source", "fml", "--lines", 5)
    check("fml-server" in fml.get("path", ""), "logs finds the server's fml log")

    # The 2026-11-16 additions that make sense with nobody online.
    fx, fy, fz = sx + 3, 210, sz + 3
    box = ["--x", fx, "--y", fy, "--z", fz, "--x2", fx + 1, "--y2", fy + 1, "--z2", fz + 1]
    filled = must("fill", *box, "--block", "minecraft:stone")
    check(filled.get("changed") == 8 and filled.get("dim") == 0, f"fill works on a server ({filled.get('changed')})")
    must("command", "--text", f"/summon Pig {fx} {fy + 3} {fz}")
    pigs = must("entities", "--x", fx, "--y", fy, "--z", fz, "--radius", 8, "--class", "EntityPig", "--kill")
    check(pigs.get("count", 0) >= 1 and pigs.get("killed") == pigs.get("count"), f"entities lists and removes on a server ({pigs.get('count')})")
    must("fill", *box)
    nobody = mar("give", "--item", "minecraft:stone")
    check(not nobody.get("ok") and nobody["error"]["code"] == "no_player", "give with nobody online is a clean error")
    poked = must("poke", "--root", "class", "--class", "com.gtnewhorizons.marionettenh.agent.Agent", "--path", "instrumentation", "--value", "null")
    check(poked.get("after") is None and "Instrumentation" in poked.get("type", ""), "poke sets a static on a server")
    problems = must("logs", "--problems", "true")
    check("fml-server" in problems.get("path", "") and isinstance(problems.get("cursor"), int),
          f"logs --problems reads the server's fml log ({problems.get('distinct')} kinds)")
    info = must("class-info", "--name", "com.gtnewhorizons.marionettenh.MarionetteNH", "--limit", 1)
    source = (info.get("jar") or "").replace("jar:", "").replace("file:", "").split("!")[0]
    if os.name == "nt":
        source = source.lstrip("/")
    import urllib.parse
    swap = mar("hotswap", "--dry-run", "true", "--from", urllib.parse.unquote(source))
    check(swap.get("ok") and swap["result"].get("scanned", 0) > 0,
          f"hotswap gets its agent into a server ({json.dumps(swap)[:200]})")

    # A script that isn't in this game yet, so it's compiled against its classes
    code = f"long before = world(0).getTotalWorldTime(); runTicks(10); return world(0).getTotalWorldTime() - before; // {time.time()}"
    ran = must("run", "--code", code)
    check(ran.get("value") == 10 and "compileSeconds" in ran, f"run compiles a script and runs ticks ({ran})")
    check("compileSeconds" not in must("run", "--code", code), "the same script again needs no compiling")

    frozen = must("tick-freeze")
    time.sleep(1)
    step = must("tick-step", "--ticks", 30)
    check(step.get("serverTimeBefore") == frozen.get("worldTime"), f"tick-freeze stops the server ({frozen}, {step})")
    check(step.get("serverTimeAfter") == frozen.get("worldTime", 0) + 30, f"tick-step runs exactly its ticks ({step})")
    ran = must("run", "--code", "runTicks(5); return world(0).getTotalWorldTime();")
    check(ran.get("value") == frozen.get("worldTime", 0) + 35, f"a script can run ticks while frozen ({ran})")
    waited = mar("wait-for", "--ticks", 5, "--timeout", 1)
    check(must("state").get("frozen") is True and "is frozen" in json.dumps(waited),
          f"state and a failed wait say the server is frozen ({waited})")
    must("tick-unfreeze")
    must("wait-for", "--ticks", 10, "--timeout", 10)
    check(not mar("tick-step").get("ok"), "tick-step needs a freeze")

    perf = must("perf", "--seconds", 2)
    check(perf.get("ticks", {}).get("count", 0) > 0 and "server" in perf, "perf measures ticks")
    profile = must("profile", "--seconds", 3, "--top", 5, "--timeout", 60)
    check(profile.get("thread") == "Server thread" and profile.get("mode") == "wall" and profile.get("states") and os.path.isfile(profile.get("path", "")), f"profile samples the server thread's wall clock ({profile.get('samples')} samples)")
    cpu = must("profile", "--mode", "cpu", "--seconds", 3, "--top", 5, "--timeout", 60)
    check(cpu.get("thread") == "Server thread" and os.path.isfile(cpu.get("path", "")), f"profile records the server thread with JFR ({cpu.get('samples')} samples, {cpu.get('nativeSamples')} native)")

    test_tools(sx, sz)

    if args.gt:
        # The world survives between runs, so each run builds somewhere the last one didn't. Below y 200, which is
        # where the checks above want nothing else around.
        y = 100 + int(time.time()) % 15 * 5
        placed = must("gt-place", "--id", 1000, "--x", sx, "--y", y, "--z", sz, "--facing", 2)
        check(placed.get("placed") is True, "gt-place works on a server")
        built = must("gt-build", "--x", sx, "--y", y, "--z", sz)
        check(len(built.get("structureErrors", [])) > 0, f"gt-build works on a server ({built.get('structureErrors')})")
        for machine, dx, dy, dz in ((41, -1, 0, 1), (71, 1, 0, 1), (81, 0, 0, 2), (90, -1, 0, 2), (91, 0, 3, 1)):
            must("gt-place", "--id", machine, "--x", sx + dx, "--y", y + dy, "--z", sz + dz, "--facing", 4)
        machine = must("gt-machine", "--x", sx, "--y", y, "--z", sz, "--check")
        check(machine.get("formed") is True, f"the furnace forms on a server ({machine.get('structureErrors')})")
        fed = must("gt-feed", "--x", sx, "--y", y, "--z", sz, "--power", "--fix")
        check(fed.get("power", {}).get("storedEU", 0) > 0 and fed.get("fixed") is True, "gt-feed works on a server")
        mx = sx + 6
        must("gt-place", "--id", 301, "--x", mx, "--y", y, "--z", sz, "--facing", 2)
        must("wait-for", "--ticks", 10, "--timeout", 30)
        ran = must("gt-feed", "--x", mx, "--y", y, "--z", sz, "--item", "minecraft:cobblestone", "--run", "--timeout", 30)
        check(ran.get("run", {}).get("finished") is True, f"a whole recipe runs on a server ({ran.get('run')})")

    if must("mods", "--filter", "^OpenComputers$").get("mods"):
        note = ["--x", sx, "--y", 200, "--z", sz]
        must("fill", *note, "--x2", sx, "--y2", 200, "--z2", sz, "--block", "minecraft:noteblock")
        must("oc-call", *note, "--method", "setPitch", "--args", "[7]")
        pitch = must("oc-call", *note, "--method", "getPitch").get("result")
        check(pitch == [7], f"oc-call passes arguments ({pitch})")
        wrong = mar("oc-call", *note, "--method", "setPitch", "--args", '["high"]')
        check(not wrong.get("ok") and wrong["error"]["code"] == "callback_error", f"and says what the callback threw ({wrong.get('error')})")
        # Next to an adapter by the note block, so the script reaches it as a component
        case = ["--x", sx + 2, "--y", 200, "--z", sz]
        must("fill", "--x", sx + 1, "--y", 200, "--z", sz, "--x2", sx + 1, "--y2", 200, "--z2", sz, "--block", "OpenComputers:adapter")
        ran = must("oc-run", *case, "--code", 'local n = require("component").note_block n.setPitch(9) return n.getPitch()')
        check(ran.get("result") == [9], f"oc-run drives a block through an adapter, with nobody online ({ran.get('result')}, {ran.get('seconds')}s)")
        must("fill", "--x", sx + 1, "--y", 200, "--z", sz, "--x2", sx + 2, "--y2", 200, "--z2", sz, "--block", "minecraft:air")
        must("fill", *note, "--x2", sx, "--y2", 200, "--z2", sz, "--block", "minecraft:air")

    if must("mods", "--filter", "^appliedenergistics2$").get("mods"):
        test_ae2(sx + 40, sz)

    held = mar("hold", "--class", "net.minecraft.server.MinecraftServer", "--method",
               "tick" if must("hello").get("deobf") else "func_71217_p", "--for", 20, "--timeout", 10)
    if (held.get("error") or {}).get("code") == "needs_debugger":
        check(True, "hold says it needs launch --debugger")
    else:
        row = (held.get("result", {}).get("holds") or [{}])[0]
        check(row.get("state") == "held" and row.get("thread") == "Server thread", f"hold stops the server thread ({row.get('state')})")
        must("hold", "--release")
        check(must("state") != {}, "hold --release lets it go on")

    if args.quit:
        must("quit")
    print(f"\n{len(failures)} failed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
