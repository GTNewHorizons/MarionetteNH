# How it works

Everything is under `src/main/java/com/gtnewhorizons/marionettenh`:

| Package | What's in it |
| --- | --- |
| `command` | The commands' names, arguments and help, one class per group in `command/table`. The CLI's help, both sides' argument checks, `docs/commands.md` and the MCP tools all come from it |
| `cli` | `bin/marionette`: targets, sessions, `mcp`, `monitor`. Starting games is in `cli/launch`, `side-check` and `link-scan` in `cli/analysis`. `link-scan --inject` runs a pinned [ByteSearch](https://github.com/GTNewHorizons/ByteSearch), kept in `~/.marionette/tools` |
| `network` | The control socket. It binds to loopback only and wants the token on every request. The port and token are in `<game>/marionette/control.json`, written fresh each launch and removed on exit |
| `cli/script`, `common/script` | `run`'s two halves: the CLI finds and compiles scripts, the game hands out its classes, keeps the compiled scripts and runs them |
| `client` | The game side. `client/command` has a class per kind of command, listed in `GameCommands`. `client/input` feeds and locks the mouse and keyboard, `client/render` is RenderDoc and `render-list`, `client/video` the recorder |
| `common` | What also runs on a dedicated server: `command` (listed in `ServerCommands`), `world`, `inspect` (peek, poke, watch, record), `network` (packets), `profiling`, `hotswap` and `data` (dumps, SQLite) |
| `compat` | Everything that needs another mod, a package each. All of it is optional and checks the mod is there first |
| `session`, `log`, `util` | Plain Java the CLI and the game share: the files that say which game is running, log reading, JSON |
| `mixins` | A coremod with early mixins (UniMixins, already in every GTNH pack), see below |
| `agent` | The Java agent `hotswap` loads into the game. All it does is keep the `Instrumentation` it is handed. It ships in the CLI jar, which is also the agent jar |

- To add a command, add a row in its group's class in `command/table` and a handler in `GameCommands` or
  `ServerCommands`, then run `./gradlew generateDocs`. A test fails when the docs go stale.
- Client handlers run on the client thread, pumped from the tick and render events. Anything that spans frames (a click,
  a hover, a wait) is a `Deferred` polled each frame. Only `hello` and `threads` are answered on the socket thread, so
  you can tell a hung client from a dead one and see where it hangs.
- Commands that touch the world run on the server thread, pumped between ticks, and from a client they go to the
  integrated server's thread the same way. They still answer while the world is frozen.
- `agent`, `cli`, `command`, `log`, `session` and `util` make up the CLI jar, so they use no game classes, and `common`
  and `network` use nothing from `client`. `PackagesTest` checks both.
- The mixins are an inject on `TileEntityRendererDispatcher` for `render-list`, which costs a static boolean read per
  draw when nothing is recording, one on `MouseHelper` so `input-lock` can stop the game grabbing or warping the cursor,
  one on `GuiNewChat` so `events` has the lines client code prints, and one on `NetworkSystem` that fixes a vanilla race which now and then left a singleplayer world loading for ever.
  The coremod also loads RenderDoc before the window opens when `launch --renderdoc` asks for it.

## Real input

`click-slot`, `click-at`, `key` and `type` append real events to LWJGL's own input queues, so the game reads them with
`Mouse.next()` and `Keyboard.next()` like anything else and GuiScreen, NEI and KeyBinding all behave normally. Clicks
also hold `Mouse.isButtonDown` for a tick, since GuiSlot lists (languages, worlds, servers) poll that in `drawScreen`
and never look at the event. `scroll` sends wheel events the same way. `InputDriver` has one backend for LWJGL2 (Java 8)
and one for lwjgl3ify (Java 17+), because lwjgl3ify replaces those classes' internals.

`use` and `attack` with `--x --y --z` (and `--side`) aim at that block before pressing anything. They turn the player at
the face's selection box, the middle first and then points further out, and run the game's own raytrace after each try.
Only a crosshair that lands on that block and face gets a click. Otherwise it fails with `wrong_target`, saying what the
crosshair hit and whether the block is out of reach, behind something or facing away, and nothing is clicked. `--move`
teleports to a free spot in front of the face first when it can't be clicked from where you are.
`--expect-screen GuiChest` then waits for the screen it should open, and `click-at --text Done` clicks a button by its
label, so a GUI flow needs neither `ui` for coordinates nor a separate `wait-for`.

`input-lock` keeps your real mouse and keyboard out while Marionette drives, and `launch` turns it on from the first
frame (`--input-lock false` to skip it). On LWJGL2 the wrapper around LWJGL's input implementation reads the real events
and throws them away, freezes the polled cursor and wipes key and button state. On lwjgl3ify the real input arrives as
SDL events, so those event types get switched off in SDL. Marionette's own events never go through either path, so they
still land. A `MouseHelper` mixin stops the game grabbing the cursor or warping it to the middle of the window, so the
pointer stays yours for other windows. Closing the window still works. `input-lock --off` hands everything back.

`tooltip` moves the real mouse and reads back what actually gets drawn. On LWJGL2 the position is pinned at LWJGL's own
poll, because Angelica polls in the middle of a frame and would otherwise overwrite it. With ChromaticTooltips
installed, as in the pack, the text comes from its `TooltipContext` (`source: chromatictooltips`). Without it the text
comes from the end of NEI's handler chain (`source: nei`), which includes NEI's "Unnamed" fallback when `getTooltip`
throws. The reply's `landed` field says whether the mouse really reached the slot, so an empty tooltip means something.

## Quests

GTNH edits its quest book in game and saves it with `/bq_admin default save`, so the files always come out in
BetterQuesting's own format. The quest commands keep that: a change is made on a copy of the quest or line, the way the
editor makes it, and handed to the same server code the editor's packets reach (`NetQuestEdit` and the chapter
equivalent). `quest-save` is BetterQuesting's own save and waits for its IO threads to finish every file. Run them in a
singleplayer world, or against a server with `@server`.

```bash
bin/marionette quest-load --from ../GT-New-Horizons-Modpack/config/betterquesting/DefaultQuests --edit-mode true
bin/marionette quest --quest "Baked Potatoes"
bin/marionette quest-edit --quest "Baked Potatoes" --desc "First line.\n\nSecond paragraph." --dry-run
bin/marionette quest-edit --quest "Baked Potatoes" --task-add bq_standard:retrieval --task-items minecraft:carrot*3
bin/marionette quest-save --to ../GT-New-Horizons-Modpack/config/betterquesting/DefaultQuests
```

`quest-save --to` makes the checkout's folder exactly what the save wrote, writing only files that changed, and says
which. On Windows a quest whose name only changed case keeps its old file name, the same as git there would, and
line endings don't count as a change. Bigger edits are easiest as a file: `quest --out q.json`, edit it, then
`quest-edit --from q.json`, which reads it back the way loading DefaultQuests does.

BetterQuesting is a compile time dependency only (3.9.4-GTNH). Without it the quest commands answer
`no_betterquesting`.

## Hot swap

`hotswap` puts rebuilt classes into the running game through the JVM's class redefinition, so trying a changed method
doesn't cost a relaunch. That needs a Java agent, and the game can't give itself one, so the first `hotswap` has the CLI
attach to the game and load its own jar as the agent (through a JDK from `~/.gradle/jdks` when the CLI's
own Java is a bare JRE).

New bytes don't go to the JVM as they are. They go through `LaunchClassLoader`'s transformer chain first, the same as
a normal load, so the swapped class is deobfuscated, access transformed and has its mixins applied. On Java 17+ the
RetroFuturaBootstrap chain runs as well. A changed mixin class is handed to Mixin's own `reload`, and the classes it
targets are rebuilt from their original bytes and swapped.

What counts as changed: for a jar, any class whose bytes differ from what the game loads (or from the last swap). For
the class folders a dev run loads from, any class file written since the game started. From a jar, a changed class that
wasn't loaded yet is loaded and then swapped, so it can't turn up later with stale code. A dev run reads its class
folders when it gets to them.

The JVM swaps method bodies. Java 8 to 12, so the Java 8 pack, also takes new private static methods, which is what a
new lambda compiles to. A new field or any other new or removed method is refused, and the rest of that swap is put
back. The reply's `failed` says which class and why, and it needs a relaunch. On Java 13+ `launch --jvm
-XX:+AllowRedefinitionToAddDeleteMethods` gets the private methods back, and a JetBrains Runtime with
`-XX:+AllowEnhancedClassRedefinition` takes anything.

Redefinition never runs a static initialiser again, so code that only runs once stays as it was: a changed constant,
a table built in a static block, a recipe or block registered at load. That needs a relaunch too.

Checked in the Java 8 full pack on 2026-11-16: a changed handler, a changed mixin body (its vanilla target rebuilt and
swapped) and a new private static method all went live in about six seconds of `reobfJar` plus the swap, against two
and a half minutes for a relaunch. A new field came back in `failed` with the JVM's reason.

`hotswap --build` runs the right Gradle task for the game first. `staticInitChanged` in the reply lists swapped classes
whose static initialiser or constants changed, which keep their old values until a relaunch. `launch --structural`
starts a Java 9+ JVM with the flags above, and `launch --java jbr` replays the game on a JetBrains Runtime from
`~/.gradle/jdks`, where a new field or method goes in too (checked 2026-11-27 with `runClient21`).

## Scripts

`run` compiles in the CLI, since a pack's Java 8 is usually a bare JRE. It uses the CLI's own Java when that has a
compiler and is as new as the game's, and otherwise the oldest JDK in `JAVA_HOME` or `~/.gradle/jdks` that will do.

The compiler asks the running game for each class it needs, over the control socket, with two commands that are in no
list (`class-files` and `store-script`). The game answers with what its transformers and mixins make of the class, so a
script sees access transformers and mixed in methods. It loads the class first, so a transformer that patches a class
only once has done it to the real one.

In a pack those classes have SRG names. The compiler is shown the MCP names GTNH's sources use, from the csv files the
build puts in the CLI jar, and `NameResolver` puts the SRG names back in the script afterwards. An MCP name alone isn't
enough for that, as unrelated classes share them, so it looks up which class declares each member. `get`, `set` and
`call` take names as text, so the game also gets the SRG names of the script's strings. The reply goes back to MCP names.

The game keeps the last 100 scripts by a hash of their text. The same one again skips the compiler, and its code is
already warm for the JIT.

## Tick freeze

In singleplayer `tick-freeze` is the same thing the pause menu does. The client gets the game's paused flag set at the start of each
tick, and the integrated server thread parks at the start of its tick. GUIs and rendering keep going. The server also
stops processing packets, so a slot click while frozen shows up on the client but only lands on the server at the next
step or unfreeze, same as clicking while paused.

A dedicated server has no pause, so `TickFreeze` holds its thread at the start of a tick and runs commands from there.
`tick-step` calls the server's own `tick()` in that loop, so the ticks run back to back and it's exactly as many as
asked for. Vanilla makes up for lost time after an unfreeze, and `TickFreeze` keeps that to two seconds.

## Full pack

```bash
./gradlew runFullPackClient
./gradlew runFullPackClient17
```

`gradle/fullpack.gradle.kts` (from GT5-Unofficial) downloads a GTNH daily, swaps this mod's reobfuscated jar in and runs
the whole pack. Instances live in `run/fullpack`. Everything reflective goes through `Reflect` with MCP and SRG names,
since a real pack only has SRG.

`runFullPackClient` runs the Java 8 pack in `run/fullpack/Client`. `runFullPackClient17` runs the Java 17+ pack in
`run/fullpack/Client17` on Java 21 (`-PfullPack.clientJava`), started the way Prism would from the patches in the
daily's zip, with the libraries they name downloaded once into Gradle's cache. A `launch --replay` of it is in a world
in about a third of the time the Java 8 pack takes. With `launch --structural --java jbr` it takes any class change in a
hot swap. Use the Java 8 one when a bug might be Java 8's or LWJGL 2's.

## Releases

`bin/marionette` runs the release built from master. Every commit, merge or amend that moves master starts
`scripts/release.py` in the background, which builds that commit in `releases/build` (a clone, so nobody's half done
working tree gets in), runs the tests, and puts the CLI and both mod jars in `releases/<commit>/`. Once it passes,
`releases/current` points at it and the next `bin/marionette` call runs it. A commit that fails keeps the last good
release, and `bin/marionette version` says which release this is, whether master has moved on, and why it hasn't moved
yet (building, or failed with the log). Releases are never changed once built, so a running CLI or game is never pulled
out from under. `scripts/release.py --status` says what is current, and `--retry` tries a commit that failed again.

## Working on it

- `bin/marionette` runs the release built from master, `bin/marionette-dev` this working tree's build (`./gradlew
  cliJar` first). `bin/marionette version` says which release you're on and whether master's is building.
- `AGENTS.md` and `help` are read into an agent's context every time, so keep them short. Detail goes in the guide.
- Any Java from 8 up runs Gradle, which fetches the JDK it builds with. The mod and CLI target Java 8. `./gradlew build`
  builds and runs the unit tests.
- Every command is a row in its group's class in `command/table/` plus a handler, listed in
  `client/command/GameCommands` or, for server-thread commands, `common/command/ServerCommands`. After changing a row
  run `./gradlew generateDocs`. A test fails when `docs/commands.md` is stale. The example replies in it come from a
  live game: after changing what a command answers, run `scripts/capture_replies.py` first.
- Code that needs another mod goes in `compat/<mod>`. The CLI jar's packages use no game classes and server code uses no
  client ones (`PackagesTest`). The table at the top has the packages.
- `./gradlew spotlessApply` before committing.
- Game-side code must never throw out of a tick, render or FML event: a control tool must not take the game down.
  Anything that waits across frames is a `Deferred` with a deadline, and releases what it holds in `cancel()`.
- With the hooks from `scripts/release.py --install-hooks`, each commit on master starts a release build in the
  background, and `bin/marionette` moves to it once its tests pass.
