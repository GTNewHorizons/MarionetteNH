#!/usr/bin/env python3
"""Drives a running client through every v1 command using the real CLI and checks the answers.

    python scripts/verify.py --dir run/client

Run it with the game at the main menu or still loading. It leaves the game running unless --quit is given.
Exit code 0 means every check passed.
"""
import argparse
import json
import math
import os
import random
import string
import subprocess
import sys
import tempfile
import threading
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLI = os.path.join(ROOT, "build", "cli", "marionette.jar")

# Under Claude Code a command stops at 110 seconds and one that could take longer is refused, which fails checks here
os.environ.setdefault("MARIONETTE_MAX_BLOCK_SECONDS", "0")

failures = []
args = None


def mar(command, *rest, timeout=None):
    cmd = ["java", "-jar", CLI, "--dir", args.dir]
    if timeout:
        cmd += ["--timeout", str(timeout)]
    cmd += [command] + [str(r) for r in rest]
    done = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
    if not done.stdout.strip():
        return {"ok": False, "error": {"code": "cli", "message": done.stderr}}
    return json.loads(done.stdout)


def budgeted(seconds, command, *rest):
    """A command run with MARIONETTE_MAX_BLOCK_SECONDS, as under Claude Code but shorter."""
    env = dict(os.environ, MARIONETTE_MAX_BLOCK_SECONDS=str(seconds))
    cmd = ["java", "-jar", CLI, "--dir", args.dir, command] + [str(r) for r in rest]
    done = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", env=env)
    return json.loads(done.stdout.strip().splitlines()[-1]) if done.stdout.strip() else {"ok": False}


def must(command, *rest, timeout=None):
    reply = mar(command, *rest, timeout=timeout)
    if not reply.get("ok"):
        check(False, f"{command} {' '.join(map(str, rest))} failed: {json.dumps(reply)[:600]}")
        return {}
    return reply["result"]


def check(condition, label):
    print(("PASS " if condition else "FAIL ") + label, flush=True)
    if not condition:
        failures.append(label)


def has_attack(lines):
    return any("Attack Damage" in line or line == "7" for line in lines)


def find_slot(ui, item_id):
    for slot in ui.get("container", {}).get("slots", []):
        if slot["item"] and slot["item"]["id"] == item_id:
            return slot
    return None


def main():
    global args
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", default="run/client")
    parser.add_argument("--world", default=f"verify-{int(time.time())}")
    parser.add_argument("--load-timeout", type=int, default=900)
    parser.add_argument("--quit", action="store_true")
    parser.add_argument("--gt", action="store_true", help="also place and open a real GregTech machine")
    parser.add_argument("--gt-machine", type=int, default=301, help="metadata of a gregtech:gt.blockmachines item")
    parser.add_argument("--gt-only", action="store_true", help="only the GregTech checks, in the loaded world")
    parser.add_argument("--new-only", action="store_true",
                        help="only the 2026-11-14 wanted list commands, in the world that's loaded or a new one")
    parser.add_argument("--added-only", action="store_true",
                        help="only the 2026-11-16 additions (hotswap, poke, fill, entities, tp, give, diff, problems)")
    parser.add_argument("--responsive-only", action="store_true",
                        help="only the 2026-12-20 additions (early failing waits, fail fast sessions, targeted clicks, fields)")
    parser.add_argument("--alerts-only", action="store_true",
                        help="only the 2026-12-12 additions (trouble alerts, monitor, safe, mute, window-title, mods-in-use)")
    args = parser.parse_args()

    hello = must("hello")
    print(json.dumps(hello))
    check(bool(hello), "hello answers")
    if not hello:
        # Nothing to test, and waiting out the load timeout on a game that isn't there helps nobody.
        return finish()

    must("wait-for", "--ready", "--timeout", args.load_timeout, timeout=args.load_timeout + 30)
    if args.gt_only:
        verify_gregtech_machine()
        verify_multiblock()
        return finish()
    if args.new_only or args.added_only or args.alerts_only or args.responsive_only:
        if must("state").get("world") is None:
            must("world", "--name", args.world)
            must("wait-for", "--world", "true", "--timeout", 600, timeout=630)
            must("wait-for", "--screen", "none", "--timeout", 120, timeout=150)
            must("wait-for", "--ticks", 40, "--timeout", 60)
        # Slimes on the superflat kill an idle player between runs in a reused world.
        must("command", "--text", "difficulty 0")
        must("command", "--text", "gamerule doMobSpawning false")
        if args.new_only:
            verify_new()
        if args.added_only:
            verify_added()
        if args.alerts_only:
            verify_alerts()
        if args.responsive_only:
            verify_responsive()
        return finish()
    state = must("state")
    check(state.get("screen") is not None and state.get("world") is None, f"at a menu ({state.get('screen')})")
    print(json.dumps(state))

    ui = must("ui")
    check(len(ui.get("buttons", [])) > 0, f"ui lists main menu buttons ({len(ui.get('buttons', []))})")

    cursor = state.get("eventCursor", 0)
    must("world", "--name", args.world)
    must("wait-for", "--world", "true", "--timeout", 600, timeout=630)
    must("wait-for", "--screen", "none", "--timeout", 120, timeout=150)
    must("wait-for", "--ticks", 40, "--timeout", 60)
    # The pack's superflat spawns slimes that kill an idle survival player in the middle of a run.
    must("command", "--text", "difficulty 0")
    must("command", "--text", "gamerule doMobSpawning false")
    state = must("state")
    check(state.get("world") is not None, "in a world")
    print(json.dumps(state))
    check(state.get("player", {}).get("gameMode") == "survival", "survival mode")

    must("chat", "--text", "/give @p minecraft:stone 64")
    must("chat", "--text", "/give @p minecraft:diamond_sword 1")
    must("wait-for", "--event", "chat", "--since", cursor, "--timeout", 20)
    must("wait-for", "--ticks", 10, "--timeout", 30)

    pressed = must("key", "--key", "E")
    print(json.dumps(pressed))
    must("wait-for", "--screen", "GuiInventory", "--timeout", 10)
    check(True, "E opened the inventory through the real key path")

    ui = must("ui")
    stone = find_slot(ui, "minecraft:stone")
    sword = find_slot(ui, "minecraft:diamond_sword")
    check(stone is not None and stone["item"]["count"] == 64, "ui shows the given stone")
    check(sword is not None, "ui shows the given sword")
    if stone is None or sword is None:
        return finish()
    print(json.dumps(stone))
    stone_slot = stone["slot"]
    sword_slot = sword["slot"]

    tip = must("tooltip", "--slot", sword_slot)
    print(json.dumps(tip))
    check(tip.get("source") in ("nei", "chromatictooltips"), f"tooltip came from the real draw path ({tip.get('source')})")
    check(tip.get("landed") is True and tip.get("hoveredSlot") == sword_slot, "the real hover landed on the slot")
    check(any("Diamond Sword" in line for line in tip.get("plain", [])), "tooltip has the item name")
    # ChromaticTooltips draws attack damage as an icon next to a bare number, vanilla writes it out.
    check(has_attack(tip.get("plain", [])), "tooltip has the real extra lines")
    check(len(tip.get("lines", [])) >= len(tip.get("plain", [])) > 0, "tooltip has lines and plain text")

    tip = must("tooltip", "--x", 2, "--y", 2, "--frames", 3)
    check(tip.get("lines") == [], "empty space has no tooltip")

    click = must("click-slot", "--slot", stone_slot)
    print(json.dumps(click))
    check(click.get("slotAfter") is None, "left click took the stack out of the slot")
    check((click.get("cursorAfter") or {}).get("count") == 64, "the stack is on the cursor")
    click = must("click-slot", "--slot", stone_slot, "--button", "right")
    check((click.get("slotAfter") or {}).get("count") == 1, "right click placed one")
    check((click.get("cursorAfter") or {}).get("count") == 63, "63 left on the cursor")
    click = must("click-slot", "--slot", stone_slot)
    check((click.get("slotAfter") or {}).get("count") == 64, "left click put the rest back")
    check(click.get("cursorAfter") is None, "the cursor is empty again")

    click = must("click-slot", "--slot", stone_slot, "--shift")
    print(json.dumps(click))
    check(click.get("slotAfter") is None, "shift click moved the stack away")
    check(len(click.get("changed", [])) == 2, "shift click changed exactly two slots")

    ui = must("ui")
    check(find_slot(ui, "minecraft:stone")["slot"] != stone_slot, "ui sees the stack in its new slot")

    before = must("state")
    frozen = must("tick-freeze")
    check(frozen.get("frozen") is True, "freeze")
    must("wait-for", "--ticks", 5, "--timeout", 30)
    time1 = must("state")["world"]["time"]
    must("wait-for", "--ticks", 30, "--timeout", 30)
    time2 = must("state")["world"]["time"]
    check(time1 == time2, f"world time stands still while frozen ({time1} -> {time2})")
    click_while_frozen = must("tooltip", "--slot", sword_slot)
    check(len(click_while_frozen.get("plain", [])) > 0, "GUIs still work while frozen")
    stepped = must("tick-step", "--ticks", 10)
    print(json.dumps(stepped))
    check(stepped.get("serverTimeAfter", 0) - stepped.get("serverTimeBefore", 0) == 10,
          f"step ran exactly 10 server ticks ({stepped.get('serverTimeBefore')} -> {stepped.get('serverTimeAfter')})")
    must("wait-for", "--ticks", 3, "--timeout", 30)
    time3 = must("state")["world"]["time"]
    time3b = must("state")["world"]["time"]
    must("wait-for", "--ticks", 20, "--timeout", 30)
    check(must("state")["world"]["time"] == time3b, "frozen again after the step")
    must("tick-unfreeze")
    must("wait-for", "--ticks", 40, "--timeout", 30)
    time4 = must("state")["world"]["time"]
    check(time4 > time3b + 20, f"world runs again after unfreeze ({time3b} -> {time4})")

    shot = must("screenshot", "--name", "verify")
    print(json.dumps(shot))
    check(shot.get("bytes", 0) > 1000, "screenshot written")

    events = must("events", "--since", cursor)
    types = {e["type"] for e in events.get("events", [])}
    print(sorted(types))
    for wanted in ("gui_open", "chat", "world_load", "click", "tick_freeze", "screenshot"):
        check(wanted in types, f"event {wanted} recorded")
    later = must("events", "--since", events["next"])
    check(all(e["seq"] > events["next"] for e in later["events"]), "cursor only returns newer events")

    logs = must("logs", "--grep", "Marionette", "--lines", 5)
    check(any("control socket" in line for line in logs.get("lines", [])) or logs.get("total", 0) >= 0, "logs readable")
    print(json.dumps({k: logs[k] for k in ("path", "charset", "total")}))
    must("logs", "--source", "fml", "--lines", 3)
    crash = must("logs", "--source", "crash", "--lines", 3)
    check("source" in crash, "crash source answers")

    dump = must("dump-tooltips", "--filter", "^minecraft:(stone|diamond_sword)$", "--limit", 30, "--slot", sword_slot,
                "--out", "verify-hover.jsonl", timeout=120)
    print(json.dumps(dump))
    check(dump.get("count", 0) >= 2 and dump.get("errors", 1) == 0, "hover dump wrote rows")
    rows = [json.loads(line) for line in open(dump["path"], encoding="utf-8")]
    sword_rows = [r for r in rows if r["id"] == "minecraft:diamond_sword"]
    check(bool(sword_rows) and has_attack(sword_rows[0]["plain"]), "hover dump has real tooltip text")

    dump2 = must("dump-tooltips", "--mode", "nei", "--filter", "^minecraft:", "--out", "verify-nei.jsonl", timeout=120)
    print(json.dumps(dump2))
    check(dump2.get("count", 0) > 100, "nei dump covers the vanilla items")

    ui = must("ui")
    check(find_slot(ui, "minecraft:diamond_sword") is not None, "dump put the sword back")

    must("key", "--key", "ESCAPE")
    must("wait-for", "--screen", "none", "--timeout", 10)
    check(True, "escape closed the inventory")

    verify_world_interaction()
    verify_world_tools()
    verify_new()
    verify_added()
    verify_alerts()
    verify_responsive()
    verify_lag()
    verify_hold()
    if has_mod("OpenComputers"):
        verify_opencomputers()
    if args.gt:
        verify_gregtech_machine()
        verify_multiblock()

    bad = mar("click-slot", "--slot", 9999)
    check(not bad.get("ok") and bad["error"]["code"] in ("no_container", "bad_slot"), "bad slot is a clean error")
    bad = mar("tooltip")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "missing args is a clean error")
    still = must("state")
    check(still.get("clientTicks", 0) > before.get("clientTicks", 0), "game still healthy after all that")

    if args.quit:
        must("quit")
    return finish()


def verify_world_tools():
    """Commands that read the server side, tested from a client."""
    # Back on flat, undug ground, because the earlier checks dig.
    must("chat", "--text", "/tp @p ~5 4 ~")
    must("wait-for", "--ticks", 20, "--timeout", 30)
    hello = must("hello")
    check(hello.get("side") == "client" and hello.get("pid", 0) > 0, "hello reports side and pid")

    done = must("command", "--text", "/time set 6000")
    check(done.get("result") == 1 and any("6000" in line for line in done.get("output", [])), "command returns its output")
    check(code_of(mar("command", "--text", "/thisisnotacommand")) == "unknown_command",
          "command reports an unknown command")
    said = must("chat", "--text", "/time set 6001")
    check(any("6001" in line for line in said.get("replies", [])), "chat returns the replies")

    state = must("state")
    x, y, z = int(state["player"]["x"] // 1), int(state["player"]["y"] - 1.62), int(state["player"]["z"] // 1)
    must("command", "--text", f"/setblock {x + 3} {y} {z} minecraft:furnace")
    must("wait-for", "--ticks", 5, "--timeout", 10)
    block = must("block", "--x", x + 3, "--y", y, "--z", z)
    check(block.get("block") == "minecraft:furnace" and "tile" in block, "block reads a tile entity from the server")
    check(block.get("client", {}).get("block") == "minecraft:furnace", "block also reads the client side")
    check("sync" in block and "differing" in block["sync"], f"block compares the two sides ({block.get('sync')})")
    must("look", "--x", x + 3.5, "--y", y + 0.5, "--z", z + 0.5)
    aimed = must("block")
    check(aimed.get("x") == x + 3, "block defaults to the crosshair")

    scan = must("scan", "--radius", 6)
    check(scan.get("counts", {}).get("minecraft:furnace@0", 0) >= 1 or scan.get("tileCount", 0) >= 1, "scan finds the furnace")
    missing_tile = mar("peek", "--x", x + 3, "--y", y + 10, "--z", z)
    check(not missing_tile.get("ok"), "peek on nothing is a clean error")
    furnace = must("peek", "--x", x + 3, "--y", y, "--z", z, "--depth", 1)
    check(furnace.get("value", {}).get("class", "").endswith("TileEntityFurnace"), "peek reads a live tile entity")
    client_player = must("peek", "--root", "player", "--side", "client", "--depth", 0)
    check(client_player.get("class", "").endswith("EntityClientPlayerMP"), "peek reads the client side")
    statics = must("peek", "--root", "class", "--class", "cpw.mods.fml.common.Loader", "--path", "MC_VERSION")
    check(statics.get("value") == "1.7.10", "peek reads static fields")

    must("tick-freeze")
    frozen = must("block", "--x", x + 3, "--y", y, "--z", z, "--nbt", "false")
    check(frozen.get("block") == "minecraft:furnace", "server commands still answer while frozen")
    must("tick-unfreeze")

    result = {}
    waiter = threading.Thread(target=lambda: result.update(mar("wait-for", "--log", "marionette-log-check", "--timeout", 15)))
    waiter.start()
    time.sleep(1)
    must("command", "--text", "/say marionette-log-check")
    waiter.join()
    check(result.get("ok") and "marionette-log-check" in result["result"].get("line", ""), "wait-for sees a new log line")

    mods = must("mods", "--filter", "marionettenh")
    check(mods.get("count") == 1 and mods["mods"][0]["version"], "mods lists this mod")
    check(must("mods", "--filter", "^marionettenh$").get("count") == 1, "and its filter can match the whole id")
    info = must("class-info", "--name", "com.gtnewhorizons.marionettenh.MarionetteNH", "--member", "preInit")
    check(info.get("jar") and any("preInit" in m for m in info.get("methods", [])), "class-info reads a loaded class")
    found = must("items", "--search", "^Stick$")
    check(found.get("matched", 0) >= 1 and found["items"][0]["id"] == "minecraft:stick", "items finds an item by name")
    recipes = must("recipes", "--source", "vanilla", "--output", "minecraft:stick", "--limit", 3)
    check(recipes.get("matched", 0) >= 1 and recipes.get("recipes"), "recipes finds a vanilla recipe")

    perf = must("perf", "--seconds", 2)
    check(perf.get("frames", {}).get("count", 0) > 0 and perf.get("gc") is not None, "perf measures frames")
    profile = must("profile", "--seconds", 3, "--top", 5, "--timeout", 60)
    check(profile.get("mode") == "wall" and profile.get("samples", 0) > 0 and profile.get("self") and profile.get("states") and os.path.isfile(profile.get("path", "")), f"profile samples the wall clock ({profile.get('samples')} samples, {[s['state'] for s in profile.get('states', [])]})")
    cpu = must("profile", "--mode", "cpu", "--seconds", 3, "--top", 5, "--timeout", 60)
    check(cpu.get("samples", 0) > 0 and cpu.get("self") and os.path.isfile(cpu.get("path", "")), f"profile records with JFR ({cpu.get('samples')} samples, {cpu.get('nativeSamples')} native)")
    clean = must("screenshot", "--name", "verify-clean", "--clean")
    check(clean.get("bytes", 0) > 0, "screenshot --clean saves a file")
    check(must("state").get("hudHidden") is False, "screenshot --clean puts the HUD back")


def advanced_tooltips():
    """gameSettings.advancedItemTooltips, under its MCP name in a dev run and its SRG name in a pack."""
    for path in ("gameSettings.advancedItemTooltips", "field_71474_y.field_82882_x"):
        got = mar("peek", "--root", "mc", "--side", "client", "--path", path, "--depth", 0)
        if got.get("ok"):
            return got["result"].get("value")
    return None


def verify_new():
    """The commands from the 2026-11-14 wanted list, and render-side ones for Angelica."""
    must("key", "--key", "ESCAPE") if must("state").get("screen") else None
    must("wait-for", "--screen", "none", "--timeout", 10)
    mods = {m["modid"].lower() for m in must("mods").get("mods", [])}
    angelica = "angelica" in mods

    # --dir in Git Bash form, as bin/marionette hands it over with path conversion off.
    if os.name == "nt":
        absolute = os.path.abspath(args.dir).replace("\\", "/")
        msys = "/" + absolute[0].lower() + absolute[2:]
        cmd = ["java", "-jar", CLI, "--dir", msys, "hello"]
        done = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8")
        reply = json.loads(done.stdout) if done.stdout.strip() else {}
        check(reply.get("ok") is True, f"--dir takes a Git Bash path ({msys})")
        reply = json.loads(subprocess.run(["java", "-jar", CLI, "@" + msys, "hello"], capture_output=True,
                                          text=True, encoding="utf-8").stdout or "{}")
        check(reply.get("ok") is True, "an @ target takes a Git Bash path")

    # tooltip of the held and a hotbar item, no screen open
    must("chat", "--text", "/give @p minecraft:diamond_sword 1")
    must("wait-for", "--ticks", 5, "--timeout", 10)
    inv = must("inventory")
    sword = next((s for s in inv.get("main", []) if s["item"]["id"] == "minecraft:diamond_sword" and s["index"] < 9), None)
    check(sword is not None, "the sword landed in the hotbar")
    if sword:
        tip = must("tooltip", "--hotbar", sword["index"])
        check(any("Diamond Sword" in line for line in tip.get("plain", [])), f"tooltip --hotbar reads the name ({tip.get('source')})")
        check(tip.get("glint") is False and tip.get("rarity"), "tooltip --hotbar has glint and rarity")
        for _ in range(9):
            if must("inventory").get("hotbarSlot") == sword["index"]:
                break
            must("scroll", "--amount", -1)
        held = must("tooltip", "--held")
        check(held.get("held") is True and any("Diamond Sword" in line for line in held.get("plain", [])), "tooltip --held reads the item in hand")
        check(must("state").get("screen") is None, "no screen was opened for it")

    # key chords: F3+H flips advanced tooltips in vanilla 1.7.10
    before = advanced_tooltips()
    chord = must("key", "--key", "H", "--with", "F3")
    after = advanced_tooltips()
    check(chord.get("with") == ["F3"], "key --with reports the held keys")
    check(before is not None and after is not None and before != after, f"F3+H toggled advanced tooltips ({before} -> {after})")
    must("key", "--key", "H", "--with", "F3")
    check(advanced_tooltips() == before, "a second F3+H put it back")
    bad = mar("key", "--key", "H", "--with", "NOTAKEY")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "an unknown key in --with is a clean error")

    # weather and time that hold
    held_weather = must("weather", "--set", "rain", "--time", 18000)
    check(held_weather.get("weather") == "rain" and held_weather.get("time") == 18000 and held_weather.get("held") is True,
          f"weather sets rain at 18000 ({held_weather.get('weather')}, {held_weather.get('time')})")
    check(held_weather.get("clientWeather") == "rain", "the client sky switched with it")
    check(all(d["rainTime"] > 1_000_000_000 and d["doDaylightCycle"] is False for d in held_weather.get("dims", [])),
          "the weather timers and daylight cycle are held")
    must("wait-for", "--ticks", 60, "--timeout", 30)
    still = must("weather", "--hold", "true")
    check(still.get("time") == 18000 and still.get("weather") == "rain", f"three seconds later it's still rain at 18000 ({still.get('time')})")
    let_go = must("weather", "--set", "clear", "--time", 6000, "--hold", "false")
    check(let_go.get("weather") == "clear" and all(d["doDaylightCycle"] for d in let_go.get("dims", [])), "hold false lets time run again")
    must("weather", "--set", "clear", "--time", 6000)
    pinned = must("weather")
    check(pinned.get("held") is True and pinned.get("weather") == "clear", "weather on its own holds what's there")

    # a recording with one sound in it that we know of
    must("video", "--start", "--name", "verify", "--format", "mov")
    must("command", "--text", f"playsound note.harp {must('player')['name']} ~ ~ ~")
    must("wait-for", "--ticks", 20)
    video = must("video", "--stop", timeout=60)
    heard = [row["sound"] for row in video.get("audio", {}).get("heard", [])]
    check(video.get("frames", 0) > 5 and os.path.getsize(video["file"]) > 10000 and os.path.isfile(video["sheet"]),
          f"video records frames and a sheet ({video.get('frames')} frames, {video.get('grabMs')} ms each)")
    check(video["audio"].get("none") is not None or "minecraft:sounds/note/harp.ogg" in heard and video["audio"]["peak"] > 0,
          f"video hears the sound ({video['audio'].get('none') or heard})")
    check("missed" not in video["audio"], "video reads every sound's samples")
    os.remove(video["file"])
    os.remove(video["sheet"])

    # screenshot pixel counting
    full = must("screenshot", "--name", "verify-count", "--count", "0,0,99999,99999", "--rgb-min", "0,0,0")
    count = full.get("count", {})
    check(count.get("total") == full.get("width", 0) * full.get("height", 0) and count.get("matched") == count.get("total"),
          f"screenshot --count covers the whole image ({count.get('total')})")
    box = must("screenshot", "--name", "verify-count-box", "--count", "0,0,9,9", "--rgb-min", "255,255,255")
    check(box.get("count", {}).get("total") == 100 and len(box["count"].get("mean", [])) == 3, "screenshot --count reads a 10x10 box and its mean colour")
    bad = mar("screenshot", "--count", "1,2,3")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "a bad region is a clean error")

    # render-list: a chest has a special renderer
    state = must("state")
    x, y, z = int(state["player"]["x"] // 1), int(state["player"]["y"] - 1.62), int(state["player"]["z"] // 1)
    must("command", "--text", f"/setblock {x + 2} {y} {z} minecraft:chest")
    must("look", "--x", x + 2.5, "--y", y + 0.5, "--z", z + 0.5)
    must("wait-for", "--ticks", 10, "--timeout", 10)
    listed = must("render-list", "--frames", 3, "--class", "Chest", "--stack")
    chest = next((t for t in listed.get("tiles", []) if t["x"] == x + 2 and t["y"] == y and t["z"] == z), None)
    check(chest is not None, f"render-list sees the chest's TESR draw ({listed.get('draws')} draws, {listed.get('byRenderer')})")
    if chest:
        check(chest.get("stale") is False and chest.get("invalid") is False, "the chest is neither stale nor invalid")
        check(chest.get("pass") in (0, 1) and chest.get("draws", 0) >= 3, f"the chest was drawn every frame in a forge pass ({chest.get('draws')})")
        check(isinstance(chest.get("stack"), int) and listed.get("stacks"), "render-list --stack says where the draw came from")
        print("render-list call site:", (listed.get("stacks") or [{}])[0].get("frames", [])[:6])
    none = must("render-list", "--frames", 2, "--class", "NoSuchRendererAnywhere")
    check(none.get("draws") == 0 and none.get("tiles") == [], "a class filter that matches nothing lists nothing")
    must("command", "--text", f"/setblock {x + 2} {y} {z} minecraft:air")

    # sqlite needs a driver some mod brings, so either it reads the file or says there is none.
    db = os.path.join(args.dir, "marionette", "verify.db")
    os.makedirs(os.path.dirname(db), exist_ok=True)
    import sqlite3
    if os.path.exists(db):
        os.remove(db)
    with sqlite3.connect(db) as conn:
        conn.execute("create table logs (id integer, what text)")
        conn.executemany("insert into logs values (?, ?)", [(1, "click"), (2, "break"), (3, "place")])
    rows = mar("sqlite", "--file", "marionette/verify.db", "--query", "select * from logs order by id", "--limit", 2)
    if rows.get("ok"):
        r = rows["result"]
        check(r.get("columns") == ["id", "what"] and r.get("rows") == [[1, "click"], [2, "break"]] and r.get("truncated") is True,
              f"sqlite reads rows ({r.get('driver')})")
        write = mar("sqlite", "--file", "marionette/verify.db", "--query", "delete from logs")
        check(not write.get("ok"), "sqlite refuses to write")
    else:
        check(rows.get("error", {}).get("code") == "no_driver", f"no driver is a clean error ({rows.get('error')})")
    outside = mar("sqlite", "--file", "../../outside.db", "--query", "select 1")
    check(not outside.get("ok") and outside["error"]["code"] in ("bad_args", "not_found"), "sqlite stays inside the game folder")

    # Angelica's F3 screen
    if angelica:
        listing = must("f3", "--filter", "visualize")
        ids = [e["id"] for e in listing.get("entries", [])]
        check("minecraft:visualize_solid_faces" in ids, f"f3 lists the visualisers ({len(ids)})")
        old = next((e["status"] for e in listing["entries"] if e["id"] == "minecraft:visualize_solid_faces"), "never")
        on = must("f3", "--id", "minecraft:visualize_solid_faces", "--status", "alwaysOn")
        check(on["entries"][0]["status"] == "alwaysOn" and on["entries"][0]["enabled"] is True, "f3 switches an entry on")
        shot = must("screenshot", "--name", "verify-solid-faces")
        check(shot.get("bytes", 0) > 0, "a screenshot with the visualiser on")
        back = must("f3", "--id", "minecraft:visualize_solid_faces", "--status", old)
        check(back["entries"][0]["status"] == old, "f3 puts it back")
        shown = must("f3", "--show", "true", "--filter", "^$")
        check(shown.get("overlay") is True, "f3 --show opens the overlay")
        must("f3", "--show", "false", "--filter", "^$")
        borders_before = must("f3", "--id", "minecraft:chunk_borders")["entries"][0]["enabled"]
        must("key", "--key", "G", "--with", "F3")
        borders_after = must("f3", "--id", "minecraft:chunk_borders")["entries"][0]["enabled"]
        check(borders_before != borders_after, f"F3+G through key --with toggles Angelica's chunk borders ({borders_before} -> {borders_after})")
        must("key", "--key", "G", "--with", "F3")
        flown = mar("flyby", "--route", "static", "--length", 40, "--warmup", 20)
        if flown.get("ok"):
            run = flown["result"]
            check(run["frames"]["count"] > 0 and run["frames"]["p99Ms"] > 0, f"flyby measures frames ({run['summary']})")
        else:
            check(flown["error"]["code"] == "tooling_off", f"flyby says when Angelica's tooling is off ({flown['error']})")
    else:
        check(mar("flyby").get("error", {}).get("code") == "needs_angelica", "flyby without Angelica is a clean error")
        missing = mar("f3")
        check(not missing.get("ok") and missing["error"]["code"] == "needs_angelica", "f3 without Angelica is a clean error")

    # capture-frame without RenderDoc in the process says why
    cap = mar("capture-frame", "--name", "verify")
    if cap.get("ok"):
        check(all(os.path.isfile(p) for p in cap["result"].get("paths", [])), f"capture-frame wrote {cap['result'].get('paths')}")
    else:
        check(cap["error"]["code"] in ("renderdoc_not_loaded", "needs_lwjgl3"), f"capture-frame without RenderDoc is a clean error ({cap['error']['code']})")


def verify_added():
    """What was added on 2026-11-16: fill, give, entities, poke, tp, screenshot --diff, logs --problems and hotswap."""
    close_screens()
    state = must("state")
    x, y, z = int(state["player"]["x"] // 1), int(state["player"]["y"] - 1.62), int(state["player"]["z"] // 1)

    # fill: 1.7.10 has no /fill
    bx, by, bz = x + 6, y, z + 6
    box = ["--x", bx, "--y", by, "--z", bz, "--x2", bx + 2, "--y2", by + 2, "--z2", bz + 2]
    made = must("fill", *box, "--block", "minecraft:stone")
    check(made.get("volume") == 27 and made.get("changed") == 27, f"fill sets a 3x3x3 box ({made.get('changed')})")
    check(must("block", "--x", bx + 1, "--y", by + 1, "--z", bz + 1).get("block") == "minecraft:stone", "the middle is stone")
    must("fill", *box, "--block", "minecraft:glass", "--hollow")
    check(must("block", "--x", bx + 1, "--y", by + 1, "--z", bz + 1).get("block") == "minecraft:air", "fill --hollow empties the middle")
    check(must("block", "--x", bx, "--y", by, "--z", bz).get("block") == "minecraft:glass", "and leaves the shell")
    only = must("fill", *box, "--block", "minecraft:wool@14", "--replace", "^minecraft:glass@")
    check(only.get("changed") == 26, f"fill --replace only touches what matches ({only.get('changed')})")
    corner = must("block", "--x", bx, "--y", by, "--z", bz)
    check(corner.get("block") == "minecraft:wool" and corner.get("meta") == 14, "fill takes a meta")
    must("fill", *box)
    check(must("block", "--x", bx, "--y", by, "--z", bz).get("block") == "minecraft:air", "fill with no block clears")
    bad = mar("fill", *box, "--block", "minecraft:nosuchblock")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "an unknown block is a clean error")

    # give: an exact stack in an exact slot, in the hand
    given = must("give", "--item", "minecraft:diamond_pickaxe", "--hotbar", 4, "--nbt", '{display:{Name:"Probe"}}')
    check(given.get("held") is True and given.get("slot") == 4, "give --hotbar puts it in that slot")
    must("wait-for", "--ticks", 5, "--timeout", 10)
    check(must("inventory").get("hotbarSlot") == 4, "and selects it on the client")
    tip = must("tooltip", "--held")
    check(any("Probe" in line for line in tip.get("plain", [])), f"the nbt came with it ({tip.get('plain', [])[:1]})")
    loose = must("give", "--item", "minecraft:wool@14", "--count", 3)
    check(loose.get("added") == 3, "give without a slot adds to the inventory")
    bad = mar("give", "--item", "minecraft:nosuchitem")
    check(not bad.get("ok") and bad["error"]["code"] == "bad_args", "an unknown item is a clean error")

    # entities
    must("entities", "--class", "EntityPig", "--radius", 16, "--kill")
    must("command", "--text", f"/summon Pig {x + 3} {y + 1} {z}")
    must("wait-for", "--ticks", 3, "--timeout", 10)
    pigs = must("entities", "--class", "EntityPig", "--radius", 16, "--nbt")
    check(pigs.get("count") == 1 and pigs["entities"][0].get("health", 0) > 0, f"entities lists the pig ({pigs.get('byClass')})")
    check("nbt" in (pigs.get("entities") or [{}])[0], "with its nbt")
    killed = must("entities", "--class", "EntityPig", "--radius", 16, "--kill")
    must("wait-for", "--ticks", 3, "--timeout", 10)
    check(killed.get("killed") == 1 and must("entities", "--class", "EntityPig", "--radius", 16).get("count") == 0, "entities --kill removes it")
    everyone = must("entities", "--radius", 4, "--kill")
    check(must("state").get("player") is not None and everyone.get("count", 0) >= 1, "the player survives a --kill")

    # poke: advanced tooltips again, by assignment this time
    before = advanced_tooltips()
    poked = None
    for path in ("gameSettings.advancedItemTooltips", "field_71474_y.field_82882_x"):
        reply = mar("poke", "--root", "mc", "--side", "client", "--path", path, "--value", str(not before).lower())
        if reply.get("ok"):
            poked = (path, reply["result"])
            break
    check(poked is not None and poked[1].get("before") == before and poked[1].get("after") == (not before),
          f"poke flips a field ({before} -> {not before})")
    check(advanced_tooltips() == (not before), "and peek reads the new value")
    if poked:
        must("poke", "--root", "mc", "--side", "client", "--path", poked[0], "--value", str(before).lower())
    bad = mar("poke", "--root", "mc", "--side", "client", "--path", "nosuchfield", "--value", "1")
    check(not bad.get("ok") and bad["error"]["code"] == "not_found", "poke on a missing field is a clean error")

    # tp: another dimension and back, no portal
    away = must("tp", "--dim", -1, timeout=90)
    check(away.get("dim") == -1 and away.get("clientDim") == -1, f"tp --dim -1 lands in the nether ({away.get('dim')}, client {away.get('clientDim')})")
    home = must("tp", "--dim", 0, "--x", x + 0.5, "--y", y, "--z", z + 0.5, timeout=90)
    there = must("state").get("player", {})
    check(home.get("clientDim") == 0 and abs(there.get("x", 1e9) - (x + 0.5)) < 1.5 and abs(there.get("z", 1e9) - (z + 0.5)) < 1.5,
          f"tp back puts the player where it was ({there.get('x')}, {there.get('z')})")
    bad = mar("tp", "--dim", 123456)
    check(not bad.get("ok") and bad["error"]["code"] == "bad_dimension", "an unregistered dimension is a clean error")
    must("wait-for", "--ticks", 20, "--timeout", 30)

    # screenshot --diff
    must("look", "--yaw", 0, "--pitch", 0)
    must("wait-for", "--ticks", 5, "--timeout", 10)
    must("screenshot", "--name", "verify-diff-a")
    loose = must("screenshot", "--name", "verify-diff-b", "--diff", "verify-diff-a", "--tolerance", 255)
    check(loose.get("diff", {}).get("same") is True and loose["diff"].get("total") == loose.get("width", 0) * loose.get("height", 0),
          "screenshot --diff compares every pixel, and at tolerance 255 nothing differs")
    must("look", "--yaw", 90, "--pitch", 60)
    must("wait-for", "--ticks", 5, "--timeout", 10)
    turned = must("screenshot", "--name", "verify-diff-c", "--diff", "verify-diff-a")
    diff = turned.get("diff", {})
    check(diff.get("same") is False and diff.get("different", 0) > 0 and len(diff.get("box", [])) == 4,
          f"looking somewhere else changes pixels ({diff.get('fraction')})")
    check(os.path.isfile(diff.get("image", "")), "and the changed pixels are written out as an image")
    bad = mar("screenshot", "--name", "verify-diff-d", "--diff", "no-such-shot")
    check(not bad.get("ok") and bad["error"]["code"] == "not_found", "a missing earlier shot is a clean error")
    must("look", "--yaw", 0, "--pitch", 0)

    # logs --problems, with a cursor so only what's new shows
    first = must("logs", "--problems", "true", "--source", "fml")
    check(isinstance(first.get("cursor"), int) and "problems" in first, f"logs --problems lists {first.get('distinct')} kinds of problem")
    must("peek", "--root", "class", "--class", "org.apache.logging.log4j.LogManager", "--depth", 0,
         "--path", 'getLogger("marionette-verify").error("verify problem 12345")')
    must("wait-for", "--ticks", 5, "--timeout", 10)
    new = must("logs", "--problems", "true", "--source", "fml", "--cursor", first.get("cursor", 0))
    ours = [p for p in new.get("problems", []) if "verify problem" in p.get("message", "")]
    check(len(ours) == 1 and ours[0].get("level") == "ERROR", f"a logged error shows up after the cursor ({new.get('distinct')} new)")
    check(new.get("cursor", 0) > first.get("cursor", 0), "and the cursor moves on")
    quiet = must("logs", "--problems", "true", "--source", "fml", "--cursor", new.get("cursor", 0), "--grep", "verify problem")
    check(quiet.get("distinct") == 0, "nothing new after that")

    # hotswap: the agent goes in, and the game's own jar or class folder has nothing new in it
    info = must("class-info", "--name", "com.gtnewhorizons.marionettenh.MarionetteNH", "--limit", 1)
    source = info.get("jar") or ""
    for prefix in ("jar:", "file:"):
        if source.startswith(prefix):
            source = source[len(prefix):]
    source = source.split("!")[0]
    if os.name == "nt":
        source = source.lstrip("/")
    import urllib.parse
    source = urllib.parse.unquote(source)
    swap = mar("hotswap", "--dry-run", "true", "--from", source, timeout=120)
    # changed is 0 in a fresh game. One that has been swapped into would go back to its jar, which is right too.
    check(swap.get("ok") and swap["result"].get("scanned", 0) > 0 and swap["result"].get("failed") == [],
          f"hotswap loads its agent and reads what the game runs ({json.dumps(swap.get('result', swap))[-160:]})")
    bad = mar("hotswap", "--from", os.path.join(args.dir, "no-such-build"))
    check(not bad.get("ok") and bad["error"]["code"] == "not_found", "a missing --from is a clean error")


def verify_multiblock():
    """Builds a real Electric Blast Furnace with no player interaction and checks it forms."""
    state = must("state")
    x = int(state["player"]["x"] // 1) + 12
    y = int(state["player"]["y"] - 1.62)
    z = int(state["player"]["z"] // 1) + 12
    placed = must("gt-place", "--id", 1000, "--x", x, "--y", y, "--z", z, "--facing", 2)
    check(placed.get("placed") is True, "gt-place puts down a controller")
    built = must("gt-build", "--x", x, "--y", y, "--z", z)
    check(built.get("formed") is False and len(built.get("structureErrors", [])) > 0, f"gt-build reports what's missing ({built.get('structureErrors')})")
    for machine, dx, dy, dz in ((41, -1, 0, 1), (71, 1, 0, 1), (81, 0, 0, 2), (90, -1, 0, 2), (91, 0, 3, 1)):
        must("gt-place", "--id", machine, "--x", x + dx, "--y", y + dy, "--z", z + dz, "--facing", 4)
    machine = must("gt-machine", "--x", x, "--y", y, "--z", z, "--check")
    check(machine.get("formed") is True, f"the furnace forms ({machine.get('structureErrors')})")
    check(len(machine.get("hatches", {}).get("EnergyHatches", [])) == 1, "gt-machine lists the hatches")
    check(len(machine.get("scanner", [])) > 0, "gt-machine returns the scanner text")
    bad = mar("gt-machine", "--x", x + 30, "--y", y, "--z", z)
    check(not bad.get("ok") and bad["error"]["code"] == "not_gt", "gt-machine on nothing is a clean error")
    no_hatch = mar("gt-feed", "--x", x, "--y", y, "--z", z, "--fix", "--fluid", "water")
    check(not no_hatch.get("ok") and no_hatch["error"]["code"] == "no_input", "gt-feed says when a hatch is missing")
    untouched = must("gt-machine", "--x", x, "--y", y, "--z", z)
    check(len(untouched["maintenance"]["needs"]) > 0, "a refused gt-feed changes nothing")
    fed = must("gt-feed", "--x", x, "--y", y, "--z", z, "--power", "--fix", "--item", "minecraft:cobblestone", "--count", 4)
    check(fed.get("power", {}).get("storedEU", 0) > 0, f"gt-feed fills the energy hatch ({fed.get('power')})")
    check(fed.get("fixed") is True and fed["machine"]["maintenance"]["needs"] == [], "gt-feed clears maintenance")
    check(fed["item"]["inserted"] == 4, "gt-feed fills the input bus")
    mx = x + 6
    must("gt-place", "--id", 301, "--x", mx, "--y", y, "--z", z, "--facing", 2)
    must("wait-for", "--ticks", 10, "--timeout", 30)
    ran = must("gt-feed", "--x", mx, "--y", y, "--z", z, "--item", "minecraft:cobblestone", "--run", "--timeout", 30)
    check(ran["item"]["inserted"] == 1, "gt-feed puts the item in")
    check(ran.get("run", {}).get("finished") is True, f"gt-feed runs a whole recipe ({ran.get('run')})")
    outputs = [v for v in ran.get("inventory", {}).values() if "cobblestone" not in v]
    check(len(outputs) > 0 and not any("cobblestone" in v for v in ran["inventory"].values()), f"the recipe used the input and made something ({ran.get('inventory')})")
    bad_item = mar("gt-feed", "--x", mx, "--y", y, "--z", z, "--item", "minecraft:nosuchitem")
    check(not bad_item.get("ok") and bad_item["error"]["code"] == "bad_args", "gt-feed on an unknown item is a clean error")
    nothing = mar("gt-feed", "--x", mx, "--y", y, "--z", z)
    check(not nothing.get("ok") and nothing["error"]["code"] == "bad_args", "gt-feed with nothing to do is a clean error")


def verify_world_interaction():
    must("chat", "--text", "/setblock ~ ~-1 ~ minecraft:crafting_table")
    must("wait-for", "--ticks", 10, "--timeout", 30)
    looked = must("look", "--pitch", 90)
    print(json.dumps(looked))
    target = looked.get("target") or {}
    check(target.get("block") == "minecraft:crafting_table", "look puts the crosshair on the placed block")
    used = must("use")
    print(json.dumps(used))
    must("wait-for", "--screen", "GuiCrafting", "--timeout", 10)
    check(True, "use opened the crafting table through the real mouse path")
    must("key", "--key", "ESCAPE")
    must("wait-for", "--screen", "none", "--timeout", 10)

    since = must("state")["eventCursor"]
    must("chat-print", "--json", '{"text":"printed here"}')
    must("command", "--text", "say from the server")
    must("sync")
    lines = [e["data"] for e in must("events", "--since", since, "--type", "chat")["events"]]
    check([line.get("local", False) for line in lines if "printed here" in line["text"]] == [True],
          "events has a line client code printed, once and marked local")
    check([line.get("local", False) for line in lines if "from the server" in line["text"]] == [False],
          "events has a line from the server once, not marked local")

    must("chat", "--text", "/setblock ~ ~-1 ~ minecraft:dirt")
    must("wait-for", "--ticks", 10, "--timeout", 30)
    before = must("look", "--pitch", 90).get("target") or {}
    # Grass next to it can have spread onto it by now
    check(before.get("block") in ("minecraft:dirt", "minecraft:grass"), "the dirt is there to break")
    # Bare hands take about 15 ticks a block, any longer digs a pit under the player.
    attacked = must("attack", "--ticks", 20)
    print(json.dumps(attacked))
    after = attacked.get("targetAfter") or {}
    check(after.get("y") != before.get("y") or after.get("block") != "minecraft:dirt", "attack broke the block")
    state = must("state")
    check(state.get("player", {}).get("target") is not None, "state reports the crosshair target")
    inventory = must("inventory")
    check(any(i["item"]["id"] == "minecraft:stone" for i in inventory.get("main", [])), "inventory works with no screen open")


def verify_alerts():
    """What was added on 2026-12-12: safe, hello's muted and label, window-title, trouble alerts, monitor, mods-in-use."""
    close_screens()
    hello = must("hello")
    check("muted" in hello and "label" in hello and "trouble" in hello, "hello has muted, label and trouble")

    # window-title: read, set, put back, and a blank one is refused
    before = must("window-title").get("title")
    check(bool(before), f"window-title reads the title ({before})")
    must("window-title", "--text", "verify: window title")
    check(must("window-title").get("title") == "verify: window title", "window-title sets it")
    must("window-title", "--text", before)
    blank = mar("window-title", "--text", " ")
    check(not blank.get("ok") and blank["error"]["code"] == "bad_args", "a blank title is refused")

    # safe: creative, peaceful, nothing spawning, and a hostile mob next to the player is gone
    must("command", "--text", "difficulty 1")
    must("command", "--text", "summon Zombie ~4 ~ ~")
    safe = must("safe")
    check(safe.get("gameMode") == "creative", f"safe makes the player creative ({safe.get('gameMode')})")
    check(safe.get("difficulty") == "PEACEFUL" and safe.get("mobSpawning") is False, "safe sets peaceful, no spawning")
    # The full pack swaps some zombies for its own kind
    check(any("Zombie" in name for name in safe.get("killed", [])), f"safe kills the zombie ({safe.get('killed')})")
    check(must("state")["player"]["gameMode"] == "creative", "the client sees creative too")

    # trouble: a death stops a long wait at once, the alert comes once, and Respawn works
    mar("state")  # anything waiting goes now, so the next alert is this test's
    must("command", "--text", "tp @p ~ -80 ~")
    started = time.time()
    died = mar("wait-for", "--ticks", 2000, "--timeout", 120, timeout=150)
    waited = time.time() - started
    error = died.get("error") or {}
    check(error.get("code") == "trouble" and waited < 30, f"a death stops the wait ({error.get('code')}, {waited:.1f}s)")
    check((error.get("trouble") or {}).get("kind") == "died", "the error says the player died")
    check(any(a.get("kind") == "died" for a in died.get("alerts", [])), "the reply carries the alert")
    again = mar("state")
    check(not again.get("alerts"), "and only that reply")
    check((must("hello").get("trouble") or {}).get("kind") == "died", "hello has the open trouble")
    must("wait-for", "--ticks", 25, "--timeout", 30)
    buttons = [b for b in must("ui").get("buttons", []) if b.get("text") == "Respawn"]
    check(len(buttons) == 1, "the death screen has Respawn")
    if buttons:
        b = buttons[0]
        clicked = mar("click-at", "--x", b["x"] + b["w"] // 2, "--y", b["y"] + b["h"] // 2)
        check(clicked.get("ok"), f"clicking Respawn isn't taken for a second death ({json.dumps(clicked)[:200]})")
        must("wait-for", "--screen", "none", "--timeout", 30)
    safe = must("safe")
    player = must("state")["player"]
    check(player["health"] > 0 and player["gameMode"] == "creative", "alive and creative again")
    check(must("hello").get("trouble") is None, "no trouble open after the respawn")

    # monitor: one JSON line each, and it ends on its timeout
    done = subprocess.run(["java", "-jar", CLI, "--dir", args.dir, "monitor", "--timeout", "3"],
                          capture_output=True, text=True, encoding="utf-8")
    lines = [json.loads(line) for line in done.stdout.splitlines() if line.strip()]
    types = [line.get("type") for line in lines]
    check(types[:2] == ["monitoring", "connected_to_game"], f"monitor connects ({types[:3]})")
    check(lines and (lines[-1].get("result") or {}).get("stopped") == "timeout", "monitor stops on its timeout")

    # stalled: a server asleep for 8s a tick under a client that goes on drawing stops a command at a 4s limit, with the stack
    must("watch", "--root", "class", "--class", "java.lang.Thread", "--path", "sleep(8000)", "--name", "hang")
    started = time.time()
    stalled = mar("--stall", 4, "player")
    took = time.time() - started
    error = stalled.get("error") or {}
    check(error.get("code") == "stalled" and took < 12, f"a hung server stops a command ({error.get('code')}, {took:.1f}s)")
    server = [t for t in error.get("threads", []) if t.get("name") == "Server thread"]
    check(bool(server) and any("sleep" in frame for frame in server[0].get("stack", [])), "with the server thread's stack")
    check(mar("--stall", 4, "state").get("ok"), "the client still answers meanwhile")
    must("watch", "--stop", "--name", "hang")
    server = must("player", "--inventory")
    check(server.get("health", 0) > 0, "the server runs again after the stall")
    check([s["index"] for s in server["main"]] == [s["index"] for s in must("inventory")["main"]],
          "player --inventory lists the same slots as the client")

    # a client busy with one of Marionette's own commands isn't hung, the next command waits its turn
    sleeper = subprocess.Popen(["java", "-jar", CLI, "--dir", args.dir, "--stall", "3", "peek", "--root", "class",
                                "--class", "java.lang.Thread", "--side", "client", "--path", "sleep(6000)"],
                               stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, encoding="utf-8")
    time.sleep(1)
    waited = mar("--stall", 3, "state")
    check(waited.get("ok"), f"a busy client isn't taken for a hung one ({code_of(waited)})")
    sleeper.communicate(timeout=60)

    # mods-in-use: this game is listed, so its mods folder isn't free
    used = must("mods-in-use")
    check(used.get("free") is False and len(used.get("games", [])) >= 1, f"mods-in-use lists this game ({used.get('games')})")


def later(seconds, command, *rest):
    """Runs a command on its own after a delay, for something to happen while another command waits."""
    timer = threading.Timer(seconds, lambda: mar(command, *rest))
    timer.start()
    return timer


def timed(command, *rest, timeout=None):
    started = time.time()
    reply = mar(command, *rest, timeout=timeout)
    return reply, time.time() - started


def code_of(reply):
    return (reply.get("error") or {}).get("code")


def session(lines, *options):
    """Runs a session file through the real CLI. The exit code and every reply it printed."""
    cmd = ["java", "-jar", CLI, "--dir", args.dir, "session"] + list(options)
    done = subprocess.run(cmd, input="\n".join(lines) + "\n", capture_output=True, text=True, encoding="utf-8")
    return done.returncode, [json.loads(line) for line in done.stdout.splitlines() if line.strip()]


def verify_responsive():
    """What was added on 2026-12-20, so a wait or a script stops at the first sign of failure."""
    close_screens()
    scratch = tempfile.mkdtemp(prefix="marionette-verify-")
    report = os.path.join(scratch, "report.txt")
    never = os.path.join(scratch, "never.txt")

    # wait-for --file: a report written while waiting, a line in it, and last run's copy
    timer = threading.Timer(1.5, lambda: open(report, "w").write("Checked 5 cases\nall good\n"))
    timer.start()
    waited = must("wait-for", "--file", report, "--matches", "^Checked", "--show", 2, "--timeout", 30)
    timer.join()
    check(waited.get("line") == "Checked 5 cases" and waited.get("tail") == ["Checked 5 cases", "all good"],
          f"wait-for --file finds the line and the tail ({waited.get('line')}, {waited.get('tail')})")
    old = mar("wait-for", "--file", report, "--timeout", 2)
    check(code_of(old) == "timeout" and "--exists" in old["error"]["message"],
          "an old copy doesn't count, and the timeout says --exists")
    check(mar("wait-for", "--file", report, "--exists", "--timeout", 5).get("ok") is True, "with --exists it does")

    # a new problem in the log stops the wait well before its timeout, unless asked not to. Each run logs its own
    # message, since one logged three times counts as the pack's own noise
    tag = "".join(random.choice(string.ascii_lowercase) for _ in range(12))
    dump = ("peek", "--root", "class", "--class", "java.lang.System", "--side", "client", "--path",
            f'err.println("java.lang.IllegalStateException: verify problem {tag}")')
    timer = later(1.5, *dump)
    reply, took = timed("wait-for", "--file", never, "--timeout", 60)
    timer.join()
    problem = (reply.get("error") or {}).get("problem") or {}
    check(code_of(reply) == "problem_logged" and took < 15,
          f"a new problem in the log stops a 60s wait ({code_of(reply)} after {took:.1f}s)")
    check(tag in str(problem.get("message")), f"the error has the problem ({problem.get('message')})")
    timer = later(1.5, *dump)
    reply = mar("wait-for", "--file", never, "--timeout", 4, "--fail-on-problems", "false")
    timer.join()
    check(code_of(reply) == "timeout", f"--fail-on-problems false sits it out ({code_of(reply)})")
    timer = later(1.5, *dump)
    reply = mar("wait-for", "--file", never, "--timeout", 30, "--fail-log", tag, "--fail-on-problems", "false")
    timer.join()
    check(code_of(reply) == "fail_log", f"--fail-log stops it on a matching line ({code_of(reply)})")

    # --stuck on a value that never moves, and a peek wait that holds still holds
    fov = ("--peek", "gameSettings.fovSetting", "--root", "mc", "--side", "client")
    if args.dir and "fullpack" in args.dir.replace("\\", "/"):
        fov = ("--peek", "field_71474_y.field_74334_X", "--root", "mc", "--side", "client")
    now = must("wait-for", *fov, "--changes", "false", "--min", -1, "--timeout", 5).get("value")
    reply, took = timed("wait-for", *fov, "--equals", 999, "--stuck", 2, "--timeout", 60)
    check(code_of(reply) == "stuck" and took < 15, f"--stuck stops a value that never moves ({code_of(reply)}, {took:.1f}s)")
    check(mar("wait-for", *fov, "--equals", now, "--timeout", 5).get("ok") is True, "a peek wait that holds still holds")

    # a command that answers in red fails, both ways in
    for way in (("chat", "--text", "/nosuchcommand"), ("command", "--text", "nosuchcommand")):
        check(code_of(mar(*way)) == "unknown_command", f"{way[0]} of an unknown command fails with unknown_command")
    check(code_of(mar("chat", "--text", "/give")) == "command_usage", "a usage error fails with command_usage")
    check(code_of(mar("chat", "--text", "/give @p minecraft:nosuchitem")) == "command_failed",
          "a red answer fails with command_failed")
    check(mar("chat", "--text", "/time set 6000").get("ok") is True, "a command that works is still ok")

    # session stops at the first failure, with a snapshot, and an expect right after one still checks it
    code, replies = session(["look --pitch 90", "key --key E", "wait-for --screen GuiContainer --timeout 5", "use",
                             "chat --text \"/say verify: should not run\""])
    last = replies[-1].get("error") or {}
    check(code == 1 and last.get("code") == "session_stopped" and last.get("line") == 4,
          f"session stops at the line that failed ({code}, {last.get('code')}, line {last.get('line')})")
    context = (replies[-2].get("error") or {}).get("context") or {}
    check("GuiContainer" in str(context.get("screen")) and "x" in (context.get("player") or {}),
          f"the failure has the screen and player in it ({json.dumps(context)[:200]})")
    code, replies = session(["use", "expect --path error.code --equals screen_open", "close", "state",
                             "expect --path screen --equals GuiChest", "state"])
    check(code == 1 and len(replies) == 6 and replies[1].get("ok") is True,
          f"an expect after a wanted failure lets it carry on, a failed one stops it ({code}, {len(replies)} replies)")
    check("context" in (replies[4].get("error") or {}), "a failed expect has the snapshot too")
    code, replies = session(["frobnicate", "state"], "--keep-going")
    check(code == 1 and len(replies) == 2 and replies[1].get("ok") is True, "--keep-going runs past a failure")
    said = must("events", "--type", "chat").get("events", [])
    check(not any("should not run" in json.dumps(e) for e in said), "nothing after the failed line ran")

    # --fields and session --quiet
    picked = mar("state", "--fields", "screen,player.x,nope")
    check(picked.get("ok") and set(picked["result"]) == {"screen", "player.x"} and picked.get("missing") == ["nope"],
          f"--fields prints only those values and lists the missing ones ({json.dumps(picked)[:160]})")
    whole = mar("--fields", "screen", "wait-for", "--screen", "GuiNoSuchScreen", "--timeout", 1)
    check(code_of(whole) == "timeout" and "message" in whole["error"], "a failure still prints whole")
    code, replies = session(["state", "state --fields player.x", "state"], "--quiet")
    check(code == 0 and len(replies) == 2 and replies[-1]["result"].get("commands") == 3,
          f"session --quiet prints the asked for line and a summary ({len(replies)} lines)")

    # a wait longer than the run has left stops in time and says how to carry on, a file wait picks up where it was
    slow = os.path.join(scratch, "slow.txt")
    with open(slow, "w") as f:
        f.write("Done old\n")
    cut = budgeted(8, "wait-for", "--file", slow, "--matches", "^Done", "--timeout", 60)
    nxt = (cut.get("error") or {}).get("next", "")
    check(code_of(cut) == "still_waiting" and "--since" in nxt and "--from-byte" in nxt,
          f"a wait past the run's time is still_waiting with the command to carry on ({nxt[:160]})")
    with open(slow, "a") as f:
        f.write("Done new\n")
    picked = mar("wait-for", "--file", slow, "--matches", "^Done", "--timeout", 10,
                 "--since", nxt.split("--since ")[1].split()[0], "--from-byte", nxt.split("--from-byte ")[1].split()[0])
    check(picked.get("ok") and picked["result"].get("line") == "Done new",
          f"picking it up finds the line written in between, not the old one ({(picked.get('result') or {}).get('line')})")
    refused = budgeted(20, "stop", "--timeout", 120)
    check(code_of(refused) == "too_long", f"a command that would outlast the run is refused first ({code_of(refused)})")

    verify_chunk()
    verify_bind()
    verify_restore_place()
    verify_hurt()
    verify_limits()
    if has_mod("appliedenergistics2"):
        verify_ae2()
    verify_targeted_clicks()
    verify_play()


def verify_play():
    """play, on a floor of its own in the air with a gap three wide in it."""
    close_screens()
    me = must("state").get("player") or {}
    x, y, z = math.floor(me["x"]), 220, math.floor(me["z"])
    floor = ["--x", x - 1, "--y", y - 1, "--x2", x + 1, "--y2", y - 1]

    def play(steps, *more):
        must("tp", "--x", x + 0.5, "--y", y, "--z", z + 0.5, "--yaw", 0, "--pitch", 0)
        return mar("play", "--steps", steps, *more)

    try:
        must("fill", *floor, "--z", z - 1, "--z2", z + 9, "--block", "stone")
        must("fill", *floor, "--z", z + 13, "--z2", z + 20, "--block", "stone")
        must("tp", "--x", x + 0.5, "--y", y, "--z", z + 0.5)
        # A creative player may be flying, and one that flies walks over any gap
        must("command", "--text", f"gamemode 0 {me['name']}")
        walks = [play("until ground, look 0 0, forward 20, wait 10") for _ in range(2)]
        ends = [(walk.get("result") or {}).get("to") for walk in walks]
        check(ends[0] and ends[0] == ends[1] and ends[0][2] > z + 3, f"play walks, to the same place twice ({ends})")
        jumped = play(f"until ground, hold forward sprint, until z>{z + 9.4}, jump, until ground, release, wait 5", "--sync")
        at = (jumped.get("result") or {}).get("to") or [0, 0, 0]
        check(at[1] == y and at[2] > z + 13, f"play jumps a gap three wide ({at}, {code_of(jumped)})")
        there = must("player")
        check(abs(there.get("z", 0) - at[2]) < 0.1, "and the server has the player there too")
        never = play("until ground, hold forward, until y > 300 within 5")
        still = [must("play", "--steps", "wait 10").get("to") for _ in range(2)]
        check(code_of(never) == "condition_not_met" and still[0] == still[1],
              f"play that fails says why and lets go of the keys ({code_of(never)})")
        check(code_of(mar("play", "--steps", "forwards 5")) == "bad_args", "play refuses a step it doesn't know")
        stuck = mar("play", "--steps", "repeat until health < 1, repeat until ground, wait 1, end, end")
        check(code_of(stuck) == "no_time_passes", f"and repeats that never take a tick ({code_of(stuck)})")
    finally:
        must("command", "--text", f"gamemode 1 {me['name']}")
        mar("fill", *floor, "--z", z - 1, "--z2", z + 20, "--block", "air")
        mar("tp", "--x", me["x"], "--y", me["y"] - 1.62, "--z", me["z"])


def verify_chunk():
    """chunk, on one far from any player, and --load false."""
    far = ["--x", 6000, "--z", 6000]
    looked = must("chunk", *far)
    unread = mar("block", *far, "--y", 60, "--load", "false")
    check(looked.get("loaded") is False and code_of(unread) == "not_loaded" and must("chunk", *far)["loaded"] is False,
          f"looking at an unloaded chunk leaves it alone ({code_of(unread)})")
    must("chunk", *far, "--follow")
    must("block", *far, "--y", 60)
    log = must("chunk", *far).get("log") or [{}]
    check(log[-1].get("event") == "load" and "loadChunk" in str(log[-1].get("stack")),
          "chunk --follow says what loaded it")
    gone = mar("chunk", *far, "--unload")
    check(gone.get("ok") and gone["result"].get("loadedNow") is False, f"chunk --unload unloads it ({code_of(gone)})")
    must("chunk", *far, "--forget")
    here = mar("chunk", "--unload")
    check(code_of(here) == "chunk_in_use" and here["error"].get("players"), f"not one in view ({code_of(here)})")
    check(must("chunk", "--resend").get("sent") is True, "chunk --resend sends it again")


def verify_bind():
    """bind, with attack on a key instead of a mouse button."""
    close_screens()
    me = must("state").get("player") or {}
    x, y, z = math.floor(me["x"]), math.floor(me["y"] - 1.62), math.floor(me["z"])
    stone = ["--x", x + 1, "--y", y, "--z", z + 2]
    must("fill", *stone, "--x2", x + 1, "--y2", y, "--z2", z + 2, "--block", "stone")
    must("sync")
    try:
        bound = must("bind", "--action", "attack", "--key", "F")
        check(bound.get("before") == "BUTTON0" and bound.get("key") == "F", f"bind changes a key ({bound.get('key')})")
        hit = mar("attack", *stone, "--sync")
        check(hit.get("ok") and must("block", *stone).get("block") == "minecraft:air",
              f"attack presses what it's bound to ({code_of(hit)})")
        plain = must("key", "--key", "D", "--hold-ticks", 3)
        check("key.right" in plain.get("actions", []), f"key says which actions it pressed ({plain.get('actions')})")
        if must("bind", "--action", "jump").get("context"):
            must("bind", "--action", "jump", "--key", "D", "--with", "CONTROL")
            combo = must("key", "--key", "D", "--with", "LCONTROL", "--hold-ticks", 3)
            check("key.right" in combo.get("actionsNotPressed", []), f"and which a combo beat ({combo.get('actions')})")
    finally:
        must("bind", "--undo")
    check(must("bind", "--action", "attack").get("key") == "BUTTON0", "bind --undo puts it back")


def verify_restore_place():
    """restore goes back where the snapshot was taken, wherever the crosshair is."""
    me = must("state").get("player") or {}
    x, z = math.floor(me["x"]), math.floor(me["z"])
    box = ["--x", x + 2, "--y", 230, "--z", z, "--x2", x + 3, "--y2", 230, "--z2", z]
    must("fill", *box, "--block", "gold_block")
    must("snapshot", "--name", "verify_place", *box)
    must("fill", *box, "--block", "air")
    must("look", "--yaw", 0, "--pitch", 90)
    back = must("restore", "--name", "verify_place")
    check(back.get("from") == [x + 2, 230, z], f"restore goes back to its own place ({back.get('from')})")
    must("fill", *box, "--block", "air")


def verify_hurt():
    """hurt, without dying, on a player safe has made creative."""
    refused = mar("hurt", "--source", "fall", "--amount", 2)
    check(code_of(refused) == "creative", f"hurt says creative players don't take a fall ({code_of(refused)})")
    hit = must("hurt", "--amount", 2)
    check(hit.get("taken") and hit["healthBefore"] - hit["health"] == 2, f"hurt takes health off ({hit})")
    must("safe")


def verify_limits():
    """Things that used to hang the client for good, or leave it broken."""
    far = mar("play", "--steps", "turn 1e10 0")
    check(code_of(far) == "bad_args", f"play refuses to turn for ever ({code_of(far)})")
    must("key", "--key", "E", "--sync")
    off = mar("drag", "--x", 600000000, "--y", 100, "--x2", 200, "--y2", 100)
    check(code_of(off) == "bad_args", f"drag refuses a point far off the screen ({code_of(off)})")
    must("close")
    must("tick-freeze")
    stats = must("perf", "--seconds", 1).get("server", {})
    must("tick-unfreeze")
    check(stats.get("ticksSampled") == 0, f"perf has no ticks from a frozen server ({stats})")


def verify_lag():
    """net-lag, on the connection singleplayer has to its own server."""
    try:
        before = must("sync").get("ms", 0)
        lag = must("net-lag", "--ms", 300)
        check((lag.get("connections") or [{}])[0].get("ms") == 300, f"net-lag says what it set ({lag})")
        slow = must("sync").get("ms", 0)
        check(slow >= 600, f"net-lag makes an answer take longer ({before}ms, then {slow}ms)")
        # safe on a client well behind waits for it, where state used to say survival straight after
        must("net-lag", "--ms", 1500)
        must("command", "--text", "gamemode 0 @p")
        must("sync", "--timeout", 30)
        check(must("state")["player"]["gameMode"] == "survival", "a lagged client is in survival before safe")
        safe = must("safe")
        now = must("state")["player"]["gameMode"]
        check(now == "creative" and not safe.get("warnings"), f"safe waits until a lagged client is creative too ({now})")
    finally:
        must("net-lag", "--off")
    after = must("sync").get("ms", 9999)
    check(after < 600, f"net-lag --off takes it away ({after}ms)")
    refused = mar("drop-connection", "--how", "reset")
    check(code_of(refused) == "singleplayer", f"drop-connection --how reset needs a dedicated server ({code_of(refused)})")


def verify_hold():
    """hold, on a game started with launch --debugger. On any other it only has to say so."""
    dev = must("hello").get("deobf")
    tick = ["--class", "net.minecraft.server.MinecraftServer", "--method", "tick" if dev else "func_71217_p"]
    held = mar("hold", *tick, "--for", 20, "--timeout", 10)
    if code_of(held) == "needs_debugger":
        check(True, "hold says it needs launch --debugger")
        return
    try:
        row = (held.get("result", {}).get("holds") or [{}])[0]
        check(row.get("state") == "held" and row.get("thread") == "Server thread",
              f"hold stops the server thread ({row.get('state')}, {row.get('thread')})")
        stuck = mar("sync", "--timeout", 1)
        check(not stuck.get("ok") and must("state").get("fps", 0) > 0, "the server stands still while the client runs")
    finally:
        must("hold", "--release")
    check(must("sync").get("synced") is True, "hold --release lets it go on")
    wrong = mar("hold", "--class", tick[1], "--method", "noSuchMethod")
    check(code_of(wrong) == "not_found", f"hold says when there's no such method ({code_of(wrong)})")


def verify_opencomputers():
    """oc-run and oc-screen, on a computer it builds in the air."""
    me = must("state").get("player") or {}
    x, y, z = math.floor(me["x"]) - 4, 225, math.floor(me["z"])
    at = ["--x", x, "--y", y, "--z", z]
    try:
        ran = must("oc-run", *at, "--code", 'print("hi", ...) return 6 * 7, os.getenv("HOME")', "--args", '["there"]')
        check(ran.get("built") is True and ran.get("result") == [42, "/home"],
              f"oc-run builds a computer and runs a script on OpenOS ({ran.get('result')}, {ran.get('seconds')}s)")
        check(any("there" in line for line in ran.get("output", [])), f"and gives what it printed ({ran.get('output')})")
        bad = mar("oc-run", *at, "--bare", "--code", 'error("oops")')
        check(code_of(bad) == "script_error" and "oops" in json.dumps(bad), f"oc-run says what went wrong ({code_of(bad)})")
        nothing = mar("oc-screen", "--x", x, "--y", y + 3, "--z", z)
        check(not nothing.get("ok"), f"oc-screen refuses a block that isn't a screen ({code_of(nothing)})")
    finally:
        must("fill", *at, "--x2", x, "--y2", y, "--z2", z, "--block", "minecraft:air")


def has_mod(mod):
    return bool(must("mods", "--filter", f"^{mod}$").get("mods"))


def verify_ae2():
    """ae-network, ae-pattern and ae-craft, on a network of five blocks in the air."""
    me = must("state").get("player") or {}
    x, y, z = math.floor(me["x"]) + 3, 225, math.floor(me["z"])
    blocks = {(0, 0, 0): "CreativeEnergyCell", (1, 0, 0): "Drive", (0, 1, 0): "Interface",
              (0, 2, 0): "MolecularAssembler", (0, 0, 1): "CraftingStorage@1"}

    def at(dx, dy, dz):
        return ["--x", x + dx, "--y", y + dy, "--z", z + dz]

    def place(dx, dy, dz, block):
        must("fill", *at(dx, dy, dz), "--x2", x + dx, "--y2", y + dy, "--z2", z + dz, "--block", block)

    try:
        for spot, block in blocks.items():
            place(*spot, "appliedenergistics2:tile.Block" + block)
        must("inv-set", *at(1, 0, 0), "--slot", 0, "--item", "appliedenergistics2:item.ItemBasicStorageCell.4k")
        must("wait-for", "--ticks", 20)
        put = must("ae-network", *at(1, 0, 0), "--insert", "minecraft:log", "--count", 40)
        check(put.get("inserted", {}).get("count") == 40 and put.get("nodes") == 5,
              f"ae-network sees the network and puts items in ({put.get('nodes')} nodes, {put.get('inserted')})")
        none = mar("ae-craft", *at(1, 0, 0), "--item", "minecraft:planks", "--count", 8)
        check(code_of(none) == "no_pattern", f"ae-craft says when nothing makes it ({code_of(none)})")
        must("ae-pattern", *at(0, 1, 0), "--in", "minecraft:log", "--out", "minecraft:planks", "--crafting")
        must("wait-for", "--ticks", 20)
        made = mar("ae-craft", *at(1, 0, 0), "--item", "minecraft:planks", "--count", 8, "--wait")
        stored = must("ae-network", *at(1, 0, 0), "--filter", "planks")["items"]["stored"]
        check(made.get("ok") and stored and stored[0]["count"] >= 8, f"ae-craft --wait has it crafted ({stored})")
        short = mar("ae-craft", *at(1, 0, 0), "--item", "minecraft:planks", "--count", 4000)
        check(code_of(short) == "missing_items", f"and says what's missing ({code_of(short)})")
    finally:
        for spot in blocks:
            place(*spot, "minecraft:air")
        must("entities", "--kill", "--class", "EntityItem")


def verify_targeted_clicks():
    """use and attack aimed at a block, --move and --expect-screen, and click-at --text."""
    close_screens()
    me = must("state").get("player") or {}
    x, z = math.floor(me["x"]), math.floor(me["z"])
    y = math.floor(me["y"] - 1.62)
    chest, far, stone = (x + 3, y, z), (x + 16, y, z), (x + 1, y, z + 2)
    placed = [chest, far, stone, (x + 3, y, z - 1), (x + 3, y, z + 1)]
    for at, block in zip(placed, ["chest", "chest", "stone", "stone", "stone"]):
        must("command", "--text", f"setblock {at[0]} {at[1]} {at[2]} minecraft:{block}")
    try:
        def at(block):
            return ["--x", block[0], "--y", block[1], "--z", block[2]]
        must("look", "--yaw", 180, "--pitch", -30)
        used = mar("use", *at(chest), "--expect-screen", "GuiChest")
        check(used.get("ok") and "GuiChest" in str(used["result"].get("screen")),
              f"use --x --y --z opens the chest between two stones ({code_of(used)})")
        close_screens()
        missed = mar("use", *at(chest), "--side", "east")
        check(code_of(missed) == "wrong_target" and "points away" in missed["error"].get("reason", ""),
              f"a face that points away is wrong_target ({code_of(missed)})")
        check(must("state").get("screen") is None, "and nothing was clicked")
        missed = mar("use", *at(far))
        check(code_of(missed) == "wrong_target" and missed["error"].get("reason") == "out of reach"
              and missed["error"].get("reach"), f"out of reach says so, with the reach ({code_of(missed)})")
        moved = mar("use", *at(far), "--move", "--expect-screen", "GuiChest")
        check(moved.get("ok") and moved["result"].get("movedTo"), f"--move gets in reach and opens it ({code_of(moved)})")
        close_screens()
        moved = mar("use", *at(chest), "--side", "east", "--move", "--expect-screen", "GuiChest")
        check(moved.get("ok") and (moved["result"].get("targetBefore") or {}).get("side") == 5,
              f"--move goes round to the face asked for ({code_of(moved)})")
        close_screens()
        must("tp", "--x", x + 0.5, "--y", y, "--z", z + 0.5)
        hit = mar("attack", *at(stone))
        check(hit.get("ok") and must("block", *at(stone)).get("block") == "minecraft:air",
              f"attack breaks the block it was aimed at ({code_of(hit)})")
        nothing = mar("use", "--x", x, "--y", y + 30, "--z", z)
        check(code_of(nothing) == "bad_target", f"aiming at air is bad_target ({code_of(nothing)})")
        never = mar("use", *at(placed[3]), "--expect-screen", "GuiChest", "--screen-ticks", 20)
        check(code_of(never) == "screen_not_opened", f"a screen that never opens fails ({code_of(never)})")
    finally:
        close_screens()
        for spot in placed:
            mar("command", "--text", f"setblock {spot[0]} {spot[1]} {spot[2]} minecraft:air")
        mar("tp", "--x", me["x"], "--y", me["y"] - 1.62, "--z", me["z"])

    # click-at --text through the pause menu and back
    must("key", "--key", "ESCAPE", "--allow-pause")
    try:
        check(code_of(mar("click-at", "--text", "no such button")) == "no_button", "an unknown label is no_button")
        options = mar("click-at", "--text", "options", "--expect-screen", "GuiOptions")
        check(options.get("ok") is True, f"--text options picks Options..., not Mod Options... ({code_of(options)})")
        done = mar("click-at", "--text", "Done", "--expect-screen", "GuiIngameMenu")
        check(done.get("ok") is True, f"--text Done goes back ({code_of(done)})")
        back = mar("click-at", "--text", "back to game", "--expect-screen", "none")
        check(back.get("ok") is True, f"--expect-screen none waits for it to close ({code_of(back)})")
    finally:
        close_screens()


def close_screens():
    """Some dailies open a screen on their own after joining (GuideNH's welcome screen), which blocks world clicks."""
    for _ in range(3):
        if must("state").get("screen") is None:
            return
        must("key", "--key", "ESCAPE")
        mar("wait-for", "--screen", "none", "--timeout", 5)


def verify_gregtech_machine():
    """Places a real GT machine with the real right-click path and opens its GUI."""
    machine = args.gt_machine
    close_screens()
    # Back on flat, undug ground. The superflat surface is y=4.
    must("chat", "--text", "/tp @p ~5 4 ~")
    must("wait-for", "--ticks", 20, "--timeout", 30)
    must("chat", "--text", f"/give @p gregtech:gt.blockmachines 1 {machine}")
    must("wait-for", "--ticks", 10, "--timeout", 30)
    held_slot = None
    for entry in must("inventory").get("main", []):
        if entry["item"]["id"] == "gregtech:gt.blockmachines" and entry["index"] < 9:
            held_slot = entry["index"]
    check(held_slot is not None, "the machine is on the hotbar")
    if held_slot is None:
        return
    must("key", "--key", str(held_slot + 1))
    state = must("state")
    print(json.dumps(state))
    check(state["player"]["held"] is not None and state["player"]["held"]["id"] == "gregtech:gt.blockmachines",
          "the machine is in hand")
    px, py, pz = state["player"]["x"], state["player"]["y"], state["player"]["z"]
    feet = int(py - 1.62)
    east = int(px // 1) + 2
    south = int(pz // 1)
    aim = must("look", "--x", east + 0.5, "--y", feet - 0.1, "--z", south + 0.5)
    print(json.dumps(aim))
    used = must("use")
    print(json.dumps(used))
    must("wait-for", "--ticks", 10, "--timeout", 30)
    aim = must("look", "--x", east + 0.5, "--y", feet + 0.5, "--z", south + 0.5)
    print(json.dumps(aim))
    target = aim.get("target") or {}
    check(target.get("block") == "gregtech:gt.blockmachines", "the machine is placed and under the crosshair")
    must("use")
    must("wait-for", "--screen", "GuiContainer", "--timeout", 15)
    ui = must("ui", "--empty-slots")
    print(json.dumps({k: ui.get(k) for k in ("screen", "width", "height")}))
    print("slots", ui.get("container", {}).get("slotCount"), "buttons", len(ui.get("buttons", [])))
    check(ui.get("container", {}).get("slotCount", 0) > 0, "the GT machine GUI opened with slots")
    must("screenshot", "--name", "verify-gt")
    # Slots are spread over the whole GUI, so some of them sit under widgets that have tooltips.
    found = 0
    stale = 0
    seen_text = []
    for slot in ui["container"]["slots"][:40]:
        tip = must("tooltip", "--slot", slot["slot"], "--frames", 3)
        if tip.get("landed") is not True:
            stale += 1
            print("did not land", json.dumps(tip)[:400])
        if tip.get("lines"):
            found += 1
            seen_text.append(tip["plain"][0])
            if found <= 3:
                print(json.dumps(tip)[:600])
    print("gt tooltips found", found, seen_text[:12])
    check(found > 0, "tooltip reads text inside the GT GUI")
    check(stale == 0, f"every GT hover landed before reading text ({stale} did not)")
    toggles = [w for w in must("ui").get("widgets", []) if w.get("type") == "ToggleButton"]
    check(len(toggles) >= 2, f"ui lists ModularUI widgets ({len(toggles)} toggle buttons)")
    power = None
    # Round and round on purpose, a hover that returns the last widget's text shows up as two answers for one button.
    answers = {}
    for _ in range(3):
        for toggle in toggles:
            tip = must("tooltip", "--x", toggle["x"] + toggle["w"] // 2, "--y", toggle["y"] + toggle["h"] // 2, "--frames", 3)
            text = (tip.get("plain") or [""])[0]
            answers.setdefault((toggle["x"], toggle["y"]), set()).add(text)
            if text == "Power Switch":
                power = toggle
    check(all(len(texts) == 1 for texts in answers.values()), f"hovering by position never returns the last widget's text ({answers})")
    check(power is not None, "the power switch is found by its tooltip")
    if power:
        before_power = must("gt-machine", "--x", east, "--y", feet, "--z", south).get("allowedToWork")
        cx, cy = power["x"] + power["w"] // 2, power["y"] + power["h"] // 2
        must("click-at", "--x", cx, "--y", cy, "--settle-ticks", 6)
        must("wait-for", "--ticks", 8, "--timeout", 10)
        after_power = must("gt-machine", "--x", east, "--y", feet, "--z", south).get("allowedToWork")
        check(before_power is True and after_power is False, "clicking the ModularUI power button turned the machine off")
        must("click-at", "--x", cx, "--y", cy, "--settle-ticks", 6)
        must("wait-for", "--ticks", 8, "--timeout", 10)
    must("key", "--key", "ESCAPE")
    must("wait-for", "--screen", "none", "--timeout", 10)


def finish():
    print(f"\n{len(failures)} failures")
    for failure in failures:
        print("  " + failure)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
