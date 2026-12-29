#!/usr/bin/env python3
"""
Saves a real reply of the commands people script most, for docs/commands.md and marionette help to show.

    ./gradlew cliJar
    python scripts/capture_replies.py [--dir run/client]
    ./gradlew generateDocs

It launches the dev client in a throwaway flat world, runs a small chest test there and closes the game again. Run it
after changing what one of these commands answers.
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLI = os.path.join(ROOT, "build", "cli", "marionette.jar")
OUT = os.path.join(ROOT, "src", "main", "resources", "assets", "marionettenh", "replies")
WORLD = "marionette-replies"
LONGEST_LIST = 2
WIDTH = 100

os.environ["MARIONETTE_MAX_BLOCK_SECONDS"] = "0"


def tidy(value, game):
    """Shortens lists and stack traces, and takes this machine's paths out."""
    if isinstance(value, dict):
        return {k: tidy(v, game) for k, v in value.items()}
    if isinstance(value, list):
        return [tidy(v, game) for v in value[:LONGEST_LIST]]
    if isinstance(value, float):
        return round(value, 3)
    if isinstance(value, str):
        # A build of a branch has its name and more in the version, the commit is enough
        value = re.sub(r"^([0-9a-f]{7,10})[-+][-+.\w]*$", r"\1", value)
        for folder in (game, ROOT, os.path.expanduser("~")):
            value = re.sub(re.escape(folder), lambda _: "/path/to" if folder != game else "/path/to/run/client", value,
                           flags=re.IGNORECASE)
        if "/path/to" in value:
            value = value.replace("\\", "/")
    return value


def pretty(value, indent=0):
    """JSON with anything that fits on a line kept on one."""
    flat = json.dumps(value, ensure_ascii=False)
    if len(flat) + indent <= WIDTH or not isinstance(value, (dict, list)) or not value:
        return flat
    pad = " " * (indent + 2)
    if isinstance(value, list):
        rows = [pad + pretty(v, indent + 2) for v in value]
        return "[\n" + ",\n".join(rows) + "\n" + " " * indent + "]"
    rows = [pad + json.dumps(k) + ": " + pretty(v, indent + 2) for k, v in value.items()]
    return "{\n" + ",\n".join(rows) + "\n" + " " * indent + "}"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dir", default=os.path.join(ROOT, "run", "client"))
    game = os.path.abspath(parser.parse_args().dir)
    saved = {}

    def mar(command, *rest, save=True):
        cmd = ["java", "-jar", CLI, "--dir", game, command] + [str(r) for r in rest]
        done = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", cwd=ROOT)
        reply = json.loads(done.stdout.strip().splitlines()[-1]) if done.stdout.strip() else {"error": done.stderr}
        if not reply.get("ok"):
            raise SystemExit(command + " failed: " + json.dumps(reply)[:2000])
        if save:
            reply.pop("id", None)
            if command == "launch":
                # All of it is in hello's own reply
                hello = reply["result"]["hello"]
                reply["result"]["hello"] = {k: hello[k] for k in ("mod", "side", "inputLocked", "label", "muted")}
            saved.setdefault(command, tidy(reply, game))
        return reply["result"]

    shutil.rmtree(os.path.join(game, "saves", WORLD), ignore_errors=True)
    mar("launch", "--task", "runClient", "--world", WORLD, "--label", "capture_replies.py")
    try:
        me = mar("state", save=False)["player"]
        x, y, z = int(me["x"] // 1) + 3, int(me["feetY"] // 1), int(me["z"] // 1)
        at = ("--x", x, "--y", y, "--z", z)
        mar("give", "--item", "minecraft:chest", "--hotbar", 0)
        mar("use", "--x", x, "--y", y - 1, "--z", z, "--side", "up", "--move", "--sync", save=False)
        mar("block", *at)
        mar("inv-set", *at, "--slot", 0, "--item", "minecraft:diamond", "--count", 5)
        mar("use", *at, "--move", "--expect-screen", "GuiChest", "--sync")
        mar("state")
        mar("tooltip", "--slot", 0)
        mar("click-slot", "--slot", 0, "--sync", save=False)
        mar("click-slot", "--slot", 27, "--button", "right", "--sync")
        mar("click-slot", "--slot", 0, "--sync", save=False)
        mar("inv", *at)
        mar("player")
        mar("ui")
        mar("screenshot", "--name", "chest", "--no-hover")
        mar("close")
        mar("inventory")
        mar("run", "--code", "world(0).loadedTileEntityList.size()")
        mar("peek", *at, "--path", "getSizeInventory()")
        mar("fill", "--x", x, "--y", y, "--z", z + 3, "--x2", x + 1, "--y2", y, "--z2", z + 4, "--block",
            "minecraft:stone")
        mar("scan", "--radius", 4)
        mar("entities", "--radius", 16)
        mar("sync")
        mar("command", "--text", "time set 1000")
        mar("wait-for", "--ticks", 5)
        mar("events", "--type", "click")
        mar("logs", "--problems", "--since-launch")
        mar("tp", *at)
        mar("mods", "--filter", "marionette")
        mar("perf", "--seconds", 1)
        mar("hello")
    finally:
        mar("stop")
        shutil.rmtree(os.path.join(game, "saves", WORLD), ignore_errors=True)

    os.makedirs(OUT, exist_ok=True)
    for name in os.listdir(OUT):
        os.remove(os.path.join(OUT, name))
    for command, reply in saved.items():
        with open(os.path.join(OUT, command + ".json"), "w", encoding="utf-8", newline="\n") as out:
            out.write(pretty(reply) + "\n")
    print("saved", len(saved), "replies in", OUT)


if __name__ == "__main__":
    sys.exit(main())
