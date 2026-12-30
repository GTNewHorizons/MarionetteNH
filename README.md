# MarionetteNH

Drive a running Minecraft 1.7.10 game from the command line. Marionette is a mod with a control socket, and a CLI that
talks to it: click, type, place and read blocks, run machines, take screenshots, record video, hot swap code, profile,
and hear about it when something breaks. It works on clients and dedicated servers, from a dev run to the full GTNH
pack, for people, scripts and agents alike.

It replaces the one-off harness: write a test class, rebuild, launch, read the log, exit, for every check.

> **Development only.** Any program running as you can drive the game through it, commands included. It listens on this
> machine only and wants a token from the game folder, but don't ship it in a pack.

## Quick start

It needs Forge and UniMixins, nothing else. Commands for GregTech, NEI, BetterQuesting, OpenComputers and the like say
so when the mod isn't there. The game can be on Java 8 or newer. Building needs Python 3 and any Java from 8 up as
`java` on the `PATH`: Gradle fetches the newer JDK it builds with by itself. After cloning, build a release (on Windows
`python` or `py` for `python3`):

```bash
python3 scripts/release.py --skip-tests
```

That's a minute or so, and a good deal longer the first time, while Gradle downloads and decompiles Minecraft. It says
what it's doing as it goes. Leave out `--skip-tests` to run the unit tests as well. Put this repo's `bin` on your
`PATH`, which works for `marionette.cmd` on Windows too, or call `bin/marionette` by its path.

Then go to the repo of the mod you're testing and start its dev client in a test world. `--install` puts Marionette in
that game's `mods/`. It answers once you're in: creative, muted, no mobs, and your own mouse and keyboard locked out of
the game.

```bash
marionette launch --task runClient --install --world test
```

Look round, do something, check it, take the mouse back if you want a go yourself, and close the game:

```bash
marionette state
marionette give --item minecraft:chest --hotbar 0
marionette screenshot --name first
marionette logs --problems --since-launch
marionette input-lock --off
marionette stop
```

Commands look for the game in the current folder and its `run/client` and `run/fullpack`. From anywhere else, or for a
server, say which with `--dir <game folder>` or `MARIONETTE_DIR`.

Every command prints one JSON object and exits non-zero when it says `"ok":false`, with what went wrong and usually
what to do next. `marionette help` lists them all, and `marionette help <command>` has one's arguments and, for the
common ones, a real reply.

A healthy game logs a few errors while it loads. `--since-launch` leaves those out, and `logs --problems` on its own
shows them. Two more from joining a world are harmless: NEI's `untranslator.cfg` line, and GTNHLib's "Unable to find
team for player", which it logs just before making a new player's team.

An agent only needs [AGENTS.md](AGENTS.md), so tell yours to start there rather than reading everything here.

## What it can do

| | |
| --- | --- |
| Play | `click-slot`, `click-at`, `key`, `type`, `use`, `attack`, and `play` to walk, jump and fight, through the game's own input, so GUIs, NEI and key bindings behave as they do for a player |
| See | `state`, `ui`, `tooltip`, `screenshot` with pixel counts and diffs, `video` with sound, `render-list` |
| Know | `block` and `peek` read any tile entity or field on both sides, `packets`, `recipes`, `events`, `logs --problems` |
| Change | `fill`, `give`, `tp`, `inv-set`, `poke`, `snapshot` and `restore`, quests |
| GregTech | `gt-place`, `gt-build` a multiblock, `gt-feed` it a recipe, `gt-machine --check` why it won't run |
| ME networks | `ae-network` what's stored and what a crafting CPU waits for, `ae-pattern`, `ae-craft --wait` |
| OpenComputers | `oc-run` a Lua script on a real computer and get its output back, `oc-screen` to read, type and touch |
| Races and lag | `hold` a thread at a method while the rest runs, `net-lag`, `drop-connection` |
| Compare | `compare` two servers, for whether a build or a setting makes a difference |
| Time | freeze, step, or run a test area at many times the speed |
| Your own code | `run` any Java inside the game, for whatever has no command: loops, custom checks, timing one call |
| Code | `hotswap` a changed method in seconds, `side-check` for client code on a server, `link-scan` jars before a launch, `perf`, `profile` and Angelica's `flyby` |
| Wait | `wait-for` a screen, log line, value or file, `sync` with the server, `monitor` for crashes and hangs |

## Habits that save the most time

1. Run a test as one script, not a command at a time: `session`, or a [few lines of
   Python](docs/guide.md#from-a-script).
2. Never sleep for a guessed time. `--sync` or `sync` for one round trip, `wait-for` for anything longer.
3. Run `monitor` next to anything over a minute, so a crash or a launch that died is heard about at once.
4. Changed some code? `hotswap` takes seconds. If it must be a relaunch, `launch --replay` skips Gradle.
5. Read `alerts` and `error` in every reply before carrying on.

## Documentation

- [Driving a game](docs/guide.md): launching, scripts, several games at once, recording, when things go wrong
- [Commands](docs/commands.md): every command and argument, generated from the code
- [What replaces what](docs/instead-of.md): the usual way of doing something, and the command for it
- [Agents](docs/agents.md): MCP, time limits, sessions, and setup for Claude Code and others
- [How it works](docs/internals.md): the packages, real input, hot swap, the full pack, releases

## Building

```bash
./gradlew build
```

`bin/marionette` runs the last commit on master that built and passed its tests, `bin/marionette-dev` this working
tree's own build (`./gradlew cliJar`). After changing the command table run `./gradlew generateDocs`.

If you commit here or pull often, `python3 scripts/release.py --install-hooks` has git build a new release in the
background after each commit or pull. To just use Marionette you don't need it, run `scripts/release.py` again after a
pull instead.

After `./gradlew cliJar`, `python3 scripts/verify.py --dir run/client` runs most of the commands against a live game and
checks the answers, with `--gt` when GregTech is there. `scripts/verify_server.py` does the same on a dedicated server.
