# marionette commands

Generated from `CommandTable`. Do not edit by hand. Run `gradlew generateDocs` after changing it.
`marionette help <command>` prints the same for one command.

The replies shown are real ones, with long lists cut short. `expect --path` and `--fields` take paths inside `result`,
such as `slots[0].item.count`.

## Index

**Session**

- [`version`](#version) Which Marionette this CLI is.
- [`hello`](#hello) Check the connection and see which game is on the other end.
- [`launch`](#launch) Start the game from a Gradle task and block until it has loaded.
- [`stop`](#stop) Quit the game and wait until it has gone.
- [`keep`](#keep) Hold this game open, or see when it would close.
- [`games`](#games) List every game with Marionette in it running on this machine.
- [`mods-in-use`](#mods-in-use) List the live games loading their mods from this game folder's mods/.
- [`instances`](#instances) List the folders launch --instance and --username made next to this game folder, or remove some.
- [`monitor`](#monitor) Print a JSON line for each thing worth knowing about the game the moment it happens.
- [`expect`](#expect) Fail when the reply before this one isn't what it should be.
- [`quit`](#quit) Close the game cleanly, through mc.shutdown() or the server's own shutdown.
- [`window-title`](#window-title) Read or set the game window's title bar, so someone with several games open can tell whose this one is.

**Observe**

- [`state`](#state) Snapshot of the client: screen, world, player, ticks, fps, event cursor.
- [`threads`](#threads) Show what the game's threads are doing.
- [`packets`](#packets) Watch what crosses the wire for a few seconds.
- [`player`](#player) What the server has down for a player, which isn't always what their client shows.
- [`inventory`](#inventory) The player's inventory as the client has it, without needing a screen open.
- [`ui`](#ui) Widgets of the open screen: buttons, text fields, container slots, lists.
- [`tooltip`](#tooltip) Hover the real mouse over a slot or point and capture what NEI actually draws.
- [`events`](#events) Read the event log from a cursor.
- [`logs`](#logs) Tail a game log, or read the newest crash report.
- [`wait-for`](#wait-for) Block until a condition holds.
- [`screenshot`](#screenshot) Save a screenshot of the finished frame through the game's own path.
- [`video`](#video) Record the game's picture and sound to a file.

**Act**

- [`click-slot`](#click-slot) Click a container slot with a real mouse event, through the normal GUI and NEI handling.
- [`click-at`](#click-at) Click a GUI point with a real mouse event.
- [`drag`](#drag) Press a mouse button at one GUI point, move to another a step a frame while it's held, and let go.
- [`click-list`](#click-list) Click a row of a scrolling list (GuiSlot) by index with a real mouse click, scrolling it into view first.
- [`scroll`](#scroll) Turn the mouse wheel with real events.
- [`key`](#key) Press a key with a real keyboard event.
- [`close`](#close) Close the open screen with a real Escape, the way a player would.
- [`type`](#type) Type text with real keyboard events, into whatever has focus.
- [`chat-click`](#chat-click) Click a piece of chat text with a real mouse event, the way a player would.
- [`chat-print`](#chat-print) Print a chat component into your own chat from JSON.
- [`send-packet`](#send-packet) Send the server a payload written by hand on a mod's FML channel.
- [`sync`](#sync) Wait until the server has handled everything this client has sent.
- [`window-click`](#window-click) Send the server a vanilla slot click written by hand.
- [`look`](#look) Turn the player, by angles or towards a world position.
- [`use`](#use) Right click in the world with a real mouse event, or whatever the controls have use on (see bind).
- [`attack`](#attack) Left click in the world with a real mouse event.
- [`bind`](#bind) See what the game's controls are bound to, or bind an action to another key for a test.
- [`play`](#play) Run a list of timed inputs inside the game, a tick at a time: walk, jump, turn, mine, fight.
- [`chat`](#chat) Send a chat message or /command as the player would.
- [`world`](#world) Create or load a singleplayer world from the main menu.
- [`connect`](#connect) Join a multiplayer server from the menus, the same way Direct Connect does, and wait until in the world.
- [`language`](#language) Switch the game's language and reload resources, the same as picking it in the language screen.
- [`input-lock`](#input-lock) Lock your real mouse and keyboard out of the game, so only Marionette drives it.

**Time**

- [`tick-freeze`](#tick-freeze) Stop the world, in singleplayer or on a dedicated server.
- [`tick-unfreeze`](#tick-unfreeze) Let the world run again.
- [`tick-step`](#tick-step) While frozen, run exactly N ticks and stop again.
- [`tick-warp`](#tick-warp) Run the server faster than 20 ticks a second by adding whole extra ticks after each real one.

**World**

- [`command`](#command) Run a server command as the console and get its output back directly.
- [`op`](#op) Op or deop a player with the UUID they really join with.
- [`push-packet`](#push-packet) Send a player's client a payload written by hand on a mod's FML channel.
- [`weather`](#weather) Set the weather and time of day, and hold them so rain or nightfall can't spoil a run of screenshots.
- [`safe`](#safe) Make a test player safe in one go: creative.
- [`drop-connection`](#drop-connection) Cut a player's connection from the server's end.
- [`net-lag`](#net-lag) Give a connection the lag of a real one, singleplayer included.
- [`hurt`](#hurt) Damage or kill a player through the game's own damage code, armour, charms, graves and all.
- [`chunk-load`](#chunk-load) Hold chunks loaded with a Forge chunk ticket, so machines keep running on a server with nobody online.
- [`chunk`](#chunk) Look at one chunk on the server without loading it: whether it's loaded and what keeps it so.
- [`block`](#block) Read a block and its tile entity from the server, and in a client compare it with what the client has.
- [`scan`](#scan) Count the blocks in a cube and list its tile entities.
- [`peek`](#peek) Read any field or call a getter on a live object by path.
- [`poke`](#poke) Set a field on a live object by path: flip a config flag.
- [`fill`](#fill) Fill a box with a block, which 1.7.10 has no command for.
- [`entities`](#entities) List the entities in a cube, and optionally remove them.
- [`tp`](#tp) Move a player anywhere, other dimensions included, with no portal or rocket.
- [`give`](#give) Put an exact stack in an exact slot, NBT included, and optionally in the hand.
- [`use-item`](#use-item) Right-click a block face with an item as a fake player on the server.
- [`redstone`](#redstone) Redstone power at a block as machines and conduits see it.
- [`inv`](#inv) List the slots of any tile entity's inventory, NBT included.
- [`inv-set`](#inv-set) Put an exact stack, NBT included, in one slot of any tile entity's inventory, or empty it.
- [`watch`](#watch) Record a value every server tick and write a line only when it changes.
- [`record`](#record) Write a CSV row for every server tick until stopped.
- [`snapshot`](#snapshot) Save a box of blocks and tile entities to a file, to put back with restore.
- [`restore`](#restore) Put a snapshot back: every block, its meta and its tile entity, multipart tiles included.
- [`items`](#items) Find items by display name or registry id, including every GT meta item.
- [`recipes`](#recipes) Look recipes up in the live game and return them directly.
- [`oc-analyze`](#oc-analyze) What an OpenComputers geolyzer's analyze() reports for a block, without building a computer.
- [`oc-call`](#oc-call) Call a callback on the component OpenComputers gives a computer for a block face.
- [`oc-run`](#oc-run) Run a Lua script on a real OpenComputers computer in the world and get back what it printed and returned.
- [`oc-screen`](#oc-screen) Read the text on an OpenComputers screen.

**GregTech**

- [`gt-machine`](#gt-machine) Everything about a GT machine: scanner text.
- [`gt-build`](#gt-build) Build a GT multiblock's casings around its controller through StructureLib.
- [`gt-place`](#gt-place) Place a GT machine or hatch at a position through the item's own placement code, replacing what's there.
- [`gt-feed`](#gt-feed) Give a GT machine power, items, fluid or maintenance, and optionally wait for a recipe to run.
- [`gt-ores`](#gt-ores) Place GregTech ores the way world gen does.

**AE2**

- [`ae-network`](#ae-network) An ME network from any block on it, without opening a terminal.
- [`ae-pattern`](#ae-pattern) Encode a pattern and put it in an ME interface, with no pattern terminal and no blank patterns.
- [`ae-craft`](#ae-craft) Order something from an ME network's autocrafting, as a terminal would, and optionally wait for it.

**Quests**

- [`quests`](#quests) List the BetterQuesting quest lines, or find quests by name, text or quest line in the live quest database.
- [`quest`](#quest) Show one quest the way the quest book holds it.
- [`quest-edit`](#quest-edit) Change a quest through the same server path the in-game editor uses.
- [`quest-create`](#quest-create) Make a new quest like the designer's New Quest tool.
- [`quest-delete`](#quest-delete) Delete a quest the way the editor does, which also takes it out of every quest line and every other quest's prerequisites.
- [`quest-line`](#quest-line) Show a quest line or change it like the designer and line editor do.
- [`quest-save`](#quest-save) Write the quest database out with BetterQuesting's own /bq_admin default save and wait until every file is on disk.
- [`quest-load`](#quest-load) Load the quest database from DefaultQuests like /bq_admin default load.

**Code**

- [`mods`](#mods) List the loaded mods with versions and jars.
- [`class-info`](#class-info) Show a class as it really is at runtime, mixins included, and which jar it came from.
- [`link-scan`](#link-scan) Check before a launch that the jars in mods/ still link.
- [`run`](#run) Run Java of your own inside the game.
- [`side-check`](#side-check) Find code that can run on a dedicated server but uses something client only.
- [`hotswap`](#hotswap) Swap rebuilt classes into the running game, so a code change doesn't cost a relaunch.
- [`sqlite`](#sqlite) Run a query on a SQLite file in the game folder.
- [`hold`](#hold) Stop the next thread that gets to a method and keep it there for a few seconds while the rest of the game runs.

**Profile**

- [`perf`](#perf) Measure the running game for a few seconds: frame times, server tick times, GC, allocation and what's loaded.
- [`profile`](#profile) Sample where a thread spends its time and return the hottest methods.
- [`flyby`](#flyby) Run Angelica's Flyby, a fixed camera path from where the player stands, and return its frame times.
- [`compare`](#compare) Run one command on two servers in turns and compare every number in the replies.

**Render**

- [`render-list`](#render-list) Record the tile entities the client draws with a special renderer over the next frames.
- [`f3`](#f3) Angelica's F3 screen: list its entries, switch one, or open and close the overlay.
- [`capture-frame`](#capture-frame) Take a RenderDoc capture of the next frames.

**Dump**

- [`dump-tooltips`](#dump-tooltips) Write the tooltip of every NEI item to a file.
- [`dump-recipes`](#dump-recipes) Write recipes to a file: crafting, furnace, GregTech maps and NEI handlers.
- [`dump-ores`](#dump-ores) Write the ore dictionary to a file.
- [`dump-blocks`](#dump-blocks) Write every registered block to a file with its class chain.
- [`dump-config`](#dump-config) Write every file in the config folder to a file, with each Forge .cfg setting as its own row.

## Session

### `version`

Which Marionette this CLI is. bin/marionette runs the release built from master's last commit that built and passed its tests (scripts/release.py, started by the git hooks after every commit), bin/marionette-dev the working tree's build/cli. Needs no game.

MCP tool: `version`

Answered by the CLI itself, no running game needed.

Returns: cli (the jar), release, commit, subject and built, or release null with a note for a working tree build. master is master's commit now and upToDate whether this release is it, and when it isn't, current (a newer release the next call runs), failed (master's commit didn't build, with its log) or building, and a hint.

```bash
marionette version
```

### `hello`

Check the connection and see which game is on the other end.

MCP tool: `hello`

Answered on the socket thread, it never touches game state.

Also works on a dedicated server.

Returns: Mod, Minecraft and Java versions, game folder, input backend, whether the client thread is pumping, how long since its last frame, and its stack when it looks stuck. label is what Marionette put in the title bar, trouble the death, crash or error screen open now (see monitor). idle says how long nothing has used the game and when it closes because of that, see keep, and a server adds players.

```bash
marionette hello
```

```json
{
  "ok": true,
  "result": {
    "mod": "0a2e115",
    "side": "client",
    "pid": 23304,
    "minecraft": "1.7.10",
    "java": "1.8.0_512",
    "fileEncoding": "UTF-8",
    "gameDir": "/path/to/run/client",
    "input": "lwjgl2",
    "nei": true,
    "frozen": false,
    "inputLocked": true,
    "label": "capture_replies.py",
    "muted": true,
    "idle": {"idleSeconds": 0, "limitSeconds": 1800, "keptSeconds": 0, "closesInSeconds": 1799},
    "trouble": null,
    "deobf": true,
    "redefinition": {"newPrivateMethods": true, "anyChange": false, "vm": "OpenJDK 64-Bit Server VM 25.512-b09"},
    "uptimeMs": 34706,
    "wallClock": "2026-12-28T23:00:15Z",
    "clientThreadRunning": true,
    "lastFrameMsAgo": 7,
    "lastTickMsAgo": 32
  }
}
```

### `launch`

Start the game from a Gradle task and block until it has loaded. Fails straight away if the launch dies. FML's missing blocks/items screen and other startup questions get answered yes (pass --jvm -Dfml.queryResult=cancel for no).

MCP tool: `launch`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--task` | string | no | `runClient` | Gradle task to run. |
| `--command` | string | no |  | Run this shell command instead of Gradle. Needs --dir. |
| `--gradle-args` | string | no |  | More Gradle arguments, space separated. To test another repo's mod in this repo's Java 17 pack: --task runFullPackClient17 --gradle-args -PfullPack.extraMods=../GT5-Unofficial/build/libs/gregtech.jar |
| `--project` | string | no |  | Folder with gradlew in it. Default is the current folder. |
| `--world` | string | no |  | Load or create this world, wait until you're in it, then run safe. |
| `--safe` | boolean | no | `true` | With --world: creative, flying, peaceful, no mob spawning and no hostile mob near. false for a test that needs survival or mobs. |
| `--sound` | boolean | no | `false` | Keep the sound on. By default the game is muted, live and in options.txt. |
| `--server-args` | string | no |  | Arguments for a dedicated server itself, space separated, such as --port 25566 or --world bench. A later --replay keeps them. |
| `--server` | string | no |  | Join this server, host or host:port, and wait until you are in. |
| `--restart` | boolean | no | `false` | Stop a game already running in that folder first. |
| `--keep` | string | no |  | Hold the game open this long even if nothing uses it, such as 3h. See keep. |
| `--jvm` | string | no |  | Extra JVM arguments, such as -Duser.language=de. A later --replay leaves them out. |
| `--without-mod` | string | no |  | Modids, comma separated, whose jars in mods/ sit out this run. They go back on stop or the next launch. |
| `--with-mod` | string | no |  | With replay: jars, comma separated, to load in place of the pack's own of the same mods. Those go back on stop or the next launch. For a server and a client, launch each with it. For changed method bodies alone, hotswap --from is quicker. |
| `--renderdoc` | string | no |  | Load RenderDoc before the window opens, for capture-frame. Path to renderdoc.dll or librenderdoc.so, or true for the usual install folder. |
| `--input-lock` | boolean | no | `true` | Lock the real mouse and keyboard out from the first frame, see input-lock. |
| `--label` | string | no |  | Put this in the window's title bar, so you can tell whose game it is. Under an agent session it defaults to the agent and the session's name. |
| `--install` | boolean | no | `false` | Put this CLI's Marionette jar in the game's mods/ first and take any other Marionette jar out. Leaves an identical one alone. Needed the first time in another repo's dev run. |
| `--structural` | boolean | no | `false` | Let hotswap take more than method bodies: new private methods on Java 13+, any change on a JetBrains Runtime (see java). Java 8 takes new private static methods anyway. |
| `--debugger` | boolean | no | `false` | With replay: start the JVM with its debugger listening, on this machine only, which hold needs. The port is in launch.log, for an IDE. |
| `--replay` | boolean | no | `false` | Start from the command recorded on the last launch, skipping Gradle and any build. A jar from a project's build/libs is swapped for its newest build. |
| `--username` | string | no |  | Start a second player under this name from the recorded command, in a folder of their own that shares mods and config. Aim at it with @client:<name>. |
| `--instance` | string | no |  | Start another game next to the usual one, in a folder of its own that shares mods and config, so two sessions can each drive one. Aim at it with the target in the reply. |
| `--java` | string | no |  | Replay on this JVM: a JDK folder, its java, or jbr for a JetBrains Runtime of the same Java version from ~/.gradle/jdks. |
| `--timeout` | number | no | `600` | Give up after this many seconds. The game is left running. |

Give at most one of `world`, `server`.

Returns: ready, seconds and usualSeconds (how long it has taken here before), inWorldSeconds with --world (also counted from the start of launch), gameDir, log, logCursor (where loading ended in the log), hello (that command's reply) and safe (with --world). installed, withMods, withoutMods, replayed, newerBuilds, instance and target say what those options did, selfJar that this repo's full pack got the release's jar. A failure also says whether the process is alive, its exit code, the end of its log and the newest crash report.

Fails with:

- `still_waiting`: The shell call it runs in is nearly out of time (MARIONETTE_MAX_BLOCK_SECONDS, see help). The game carries on loading, next has the commands that finish what was left and progress the last lines of its log.
- `no_marionette`: A Gradle dev run with no Marionette jar in mods/ and nothing in the project's build or --gradle-args naming it. Refused before Gradle starts, pass --install.
- `other_session`: Another session's game is in that folder.
- `mods_in_use`: --install, --without-mod, --with-mod or a Gradle full pack task would change the jars in a mods/ folder another live game loads from, which --instance folders share with their base. Refused before touching anything.
- `crashed`: The game wrote a crash report while loading, even if it stays up on a crash screen.
- `trouble`: It came up on a death, crash or error screen, or its --world join is stuck for a minute.
- `fml_error`: FML stopped before any mod's preInit: duplicate mods, a missing dependency, wrong Minecraft version, a dependency cycle. fmlErrors says which. launch closes the game (closedGame), nothing can drive it.
- `loaded_without_marionette`: FML said it had loaded and nothing answered for ten seconds. loadedLine is that line, and launch closes the game.

```bash
marionette launch --task runFullPackClient --world mytest --restart
```

```json
{
  "ok": true,
  "result": {
    "ready": true,
    "seconds": 9.627,
    "usualSeconds": 11.004,
    "gameDir": "/path/to/run/client",
    "log": "/path/to/run/client/marionette/launch.log",
    "logCursor": 199391,
    "hello": {
      "mod": "0a2e115",
      "side": "client",
      "inputLocked": true,
      "label": "capture_replies.py",
      "muted": true
    },
    "world": "marionette-replies",
    "inWorldSeconds": 10.927,
    "safe": {
      "player": "Developer",
      "gameMode": "creative",
      "flying": true,
      "onGround": false,
      "health": 20.0,
      "difficulty": "PEACEFUL",
      "mobSpawning": false,
      "killed": [],
      "dimension": 0,
      "x": 960.5,
      "y": 4.0,
      "z": -604.5,
      "airBelow": 0,
      "overVoid": false
    }
  }
}
```

### `stop`

Quit the game and wait until it has gone. Kills it if it won't quit or answer. A game a launch is still starting is waited for, then stopped.

MCP tool: `stop`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--timeout` | number | no | `30` | Seconds to wait before killing it. |

Returns: stopped, forced and seconds, and restoredMods when launch --without-mod had set jars aside. The Gradle daemon a launch started isn't part of the game and stays for up to three idle hours.

```bash
marionette stop
```

```json
{
  "ok": true,
  "result": {"gameDir": "/path/to/run/client", "stopped": true, "forced": false, "seconds": 0.728}
}
```

### `keep`

Hold this game open, or see when it would close. A game a session started, or a command has driven, saves and closes itself once nothing has used it for 30 minutes: no commands, no players on a server. A client whose mouse and keyboard are unlocked gets 2 hours without a key, click or mouse move. The title bar and the log count down the last 5 minutes. monitor and hello don't count as use, a command that is still running does, and a client driven only through its server needs this. A game you start yourself and never drive stays open. -Dmarionette.idle=1h (or MARIONETTE_IDLE) changes both limits, 0 turns them off.

MCP tool: `keep`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--for` | string | no |  | How long from now, such as 45m, 3h or 1h30m, at most a week. |
| `--off` | boolean | no | `false` | Take back an earlier keep. The usual limit starts over. |

Give at most one of `for`, `off`.

Returns: idleSeconds, limitSeconds, keptSeconds and closesInSeconds, which is null when it won't close by itself. closingSoon in the last 5 minutes.

```bash
marionette keep --for 3h
```

### `games`

List every game with Marionette in it running on this machine, whichever session, project or folder it belongs to, dedicated servers included, and close the ones nobody uses.

MCP tool: `games`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--stop-idle` | boolean | no | `false` | Save and close every game that nothing has used for --idle-for, whichever session it belongs to. It asks and never kills. Leaves alone one with players on, one being kept, one no session started and an unlocked client someone may be looking at. |
| `--idle-for` | string | no | `10m` | How long unused counts as idle for --stop-idle. |

Returns: games, the largest first, each with dir, side, pid, label, session and mine, byHand when it wasn't started with launch, ramMb, upSeconds, idleSeconds, keptSeconds and closesInSeconds, players on a server, and loading, trouble, inputLocked false or answering false when that's so. idleTimer says when its Marionette is too old to have one. ramMb is all of them together. With stop-idle, stopped, and leftOpen with a reason each.

```bash
marionette games
marionette games --stop-idle --idle-for 20m
```

### `mods-in-use`

List the live games loading their mods from this game folder's mods/, which --instance and --username folders share with their base, whichever session they belong to. Run it before copying a jar into a mods/ folder by hand: a jar changed under a running game breaks it.

MCP tool: `mods_in_use`

Answered by the CLI itself, no running game needed.

Returns: mods (the real folder, links followed), games with dir, session, pid and mine for each, and free when none is running.

```bash
marionette --dir run/fullpack/Client mods-in-use
```

### `instances`

List the folders launch --instance and --username made next to this game folder, or remove some. Most of such a folder is links into the base (mods, config and more), so never delete one by hand: --remove takes the links away first and only then deletes what's left.

MCP tool: `instances`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--remove` | string | no |  | Instance names, comma separated, to remove. Refused while a game runs in one. |
| `--force` | boolean | no | `false` | Also remove one another session launched last, saves and all. |

Returns: base, and instances with name, dir, session and mine (who launched it last), live, pid, lastUsed and ownBytes (not counting what's behind a link). With remove, removed (freedBytes each) and refused with a reason, or code refused when nothing could go.

```bash
marionette --dir run/fullpack/Client instances --remove titletest
```

### `monitor`

Print a JSON line for each thing worth knowing about the game the moment it happens: trouble (a death, disconnect, crash or error screen, or a singleplayer join stuck for a minute), ready when a load finishes, world_load, world_unload, connected, disconnected, crash_report for a new report, stalled when the client thread stops drawing or the server stops ticking for 10 seconds, idle when nothing has used the game for a minute (see idle), closing_soon when an idle game is about to close itself (see keep), log for --log matches, and exited, also when a launch dies before its game is up, with the end of its log. Made for a tool that turns each line into a notification, or a background run with --until that ends on the first one. Only reads, so it also works on another session's game, and it never takes the alerts meant for whoever drives it. Over MCP the lines come back together at the end.

MCP tool: `monitor`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--until` | string | no |  | Stop at the first line of these types, comma separated, such as trouble,exited. Default: run until the game exits or the timeout. |
| `--timeout` | number | no | `0` | Stop after this many seconds. 0 for no limit. |
| `--events` | string | no |  | More event log types to pass on, comma separated, such as chat,gui_open. |
| `--idle` | integer | no | `60` | Print an idle line once nothing has sent the game a command for this many seconds, so a script that ended early is noticed. Not while the game's input is unlocked for a person. 0 for never. |
| `--log` | string | no |  | Also print each new FML log line matching this regex. |

Returns: One line per thing that happened, each with type and atSeconds. Then stopped (the type it stopped at, timeout or exited), lines and seconds, and events with every line over MCP.

```bash
marionette monitor --until trouble,exited
```

### `expect`

Fail when the reply before this one isn't what it should be. A session file of commands and expects is a test: session exits non-zero at the end when any expect failed.

MCP tool: `expect`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--path` | string | no |  | Where in that reply to look, dotted with [n] for list items, such as player.gameMode or quests[0].name. It starts in the result, unless it starts with ok, error or result. |
| `--equals` | string | no |  | The value is this: the same text, number or JSON. |
| `--not-equals` | string | no |  | The value is anything but this. |
| `--matches` | string | no |  | The value matches this regex. |
| `--min` | number | no |  | The value is a number of at least this. |
| `--max` | number | no |  | The value is a number of at most this. |
| `--contains` | string | no |  | A list holds this, text has it in it, or an object has this key. |
| `--exists` | boolean | no |  | The path is there (true) or isn't (false). |
| `--ok` | boolean | no |  | The reply was ok (true) or a failure (false). |
| `--label` | string | no |  | A name for this check, put in front of the failure message. |

Returns: held, path and value. When it doesn't hold, ok:false with code expect_failed, the value and why.

```bash
marionette expect --path player.gameMode --equals creative
```

### `quit`

Close the game cleanly, through mc.shutdown() or the server's own shutdown.

MCP tool: `quit`

Also works on a dedicated server.

Returns: {stopping:true}. The socket closes shortly after.

### `window-title`

Read or set the game window's title bar, so someone with several games open can tell whose this one is. launch sets it from --label already, this is for a game that's already up or one you took over. It lasts until the game closes.

MCP tool: `window_title`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--text` | string | no |  | The new title. Leave out to read it. |

Returns: title, and before when it was set.

```bash
marionette window-title --text "GT5U pr 9062 review"
```

## Observe

### `state`

Snapshot of the client: screen, world, player, ticks, fps, event cursor.

MCP tool: `state`

Also works on a dedicated server.

Returns: Screen, world, player, what the crosshair is on, tick counters, fps and the event cursor. The player's y is at the eyes, feetY is the feet. On a dedicated server: worlds (frozen on one that stopped ticking its entities and tile entities because it has no players and no chunk tickets), and players as the player command gives them.

```bash
marionette state
```

```json
{
  "ok": true,
  "result": {
    "screen": "net.minecraft.client.gui.inventory.GuiChest",
    "display": {"width": 854, "height": 480, "scale": 2},
    "fps": 118,
    "clientTicks": 131,
    "frozen": false,
    "inputLocked": true,
    "eventCursor": 10,
    "singleplayer": true,
    "hudHidden": false,
    "uptimeMs": 15362,
    "wallClock": "2026-12-28T22:59:56Z",
    "world": {"dimension": 0, "time": 135, "remote": true, "serverTime": 136},
    "player": {
      "name": "Developer",
      "x": 960.5,
      "y": 5.62,
      "z": -604.5,
      "feetY": 4.0,
      "yaw": -90.0,
      "pitch": 24.687,
      "health": 20.0,
      "hotbarSlot": 0,
      "held": {"id": "minecraft:chest", "meta": 0, "count": 1, "name": "Chest"},
      "gameMode": "creative",
      "target": {
        "type": "block",
        "x": 963,
        "y": 4,
        "z": -605,
        "side": 4,
        "block": "minecraft:chest",
        "meta": 2,
        "tile": "net.minecraft.tileentity.TileEntityChest"
      }
    }
  }
}
```

### `threads`

Show what the game's threads are doing. Still answers when the game is hung.

MCP tool: `threads`

Answered on the socket thread, it never touches game state.

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--filter` | string | no |  | Only threads whose name matches this regex. |
| `--frames` | integer | no | `20` | Most stack frames per thread. |

Returns: count, and threads with name, state and stack, sorted by name.

```bash
marionette threads --filter "Server thread"
```

### `packets`

Watch what crosses the wire for a few seconds: every packet by class and FML channel, how many and how many bytes each way. For when the server has something and the client doesn't.

MCP tool: `packets`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--seconds` | number | no | `5` | How long to watch. |
| `--side` | client \| server | no |  | Whose connection. client is this client's own, server is every player's on the server (the integrated one in singleplayer). Default is client in a client. |
| `--class` | string | no |  | Also dump the fields of packets whose class or channel matches this regex. |
| `--limit` | integer | no | `20` | Most packets to dump. |

Returns: side, seconds, connections, received and sent (packet, count, bytes) busiest first, totals, and with class the dumps (direction, packet, msAfterStart, fields). Bytes are the frame sizes on a real connection. Singleplayer never encodes packets, so there only custom payloads have bytes.

```bash
marionette packets --seconds 5 --class gregtech
```

### `player`

What the server has down for a player, which isn't always what their client shows: a screen can be open on the client after the server refused it, or the held slots can differ.

MCP tool: `player`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | no |  | Player name. Default is you, or the only player on a server. |
| `--inventory` | boolean | no | `false` | Add armor and main, every occupied slot as the server has it. |

Returns: name, dimension, x, y (the feet), z, yaw, pitch, gameMode, health, food, dead, onGround, flying, sneaking, hotbarSlot, held, cursor (the stack on the mouse), container (class, window and slots of what the server has open for them, null for only their inventory) and riding. With inventory also armor and main, each slot's index and item.

```bash
marionette player --inventory
marionette @server player --player Developer
```

```json
{
  "ok": true,
  "result": {
    "name": "Developer",
    "dimension": 0,
    "x": 960.5,
    "y": 4.0,
    "z": -604.5,
    "yaw": -90.0,
    "pitch": 24.687,
    "gameMode": "creative",
    "health": 20.0,
    "food": 20,
    "dead": false,
    "onGround": true,
    "flying": false,
    "sneaking": false,
    "hotbarSlot": 0,
    "held": {"id": "minecraft:chest", "meta": 0, "count": 1},
    "cursor": null,
    "container": {"class": "net.minecraft.inventory.ContainerChest", "window": 1, "slots": 63},
    "riding": null
  }
}
```

### `inventory`

The player's inventory as the client has it, without needing a screen open. For what the server has, use player --inventory.

MCP tool: `inventory`

Returns: hotbarSlot, held (the item in the hand), cursor (the stack on the mouse), armor and main, the last two with the index and item of every occupied slot.

```bash
marionette inventory
```

```json
{
  "ok": true,
  "result": {
    "hotbarSlot": 0,
    "held": {"id": "minecraft:chest", "meta": 0, "count": 1, "name": "Chest"},
    "cursor": null,
    "armor": [],
    "main": [
      {"index": 0, "item": {"id": "minecraft:chest", "meta": 0, "count": 1, "name": "Chest"}},
      {"index": 9, "item": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"}}
    ]
  }
}
```

### `ui`

Widgets of the open screen: buttons, text fields, container slots, lists.

MCP tool: `ui`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--empty-slots` | boolean | no | `false` | Include empty container slots. |

Returns: Screen class and size. Buttons and fields with GUI coordinates, slots with their contents, cursor (the stack on the mouse), ModularUI widgets as well. Scrolling lists (GuiSlot, like languages, worlds and servers) with size, selection, scroll and where each visible row is.

```bash
marionette ui
```

```json
{
  "ok": true,
  "result": {
    "screen": "net.minecraft.client.gui.inventory.GuiChest",
    "width": 427,
    "height": 240,
    "buttons": [],
    "textFields": [],
    "container": {
      "class": "net.minecraft.inventory.ContainerChest",
      "guiLeft": 125,
      "guiTop": 36,
      "xSize": 176,
      "ySize": 168,
      "cursor": null,
      "hoveredSlot": 0,
      "slotCount": 63,
      "slots": [
        {
          "slot": 0,
          "x": 141,
          "y": 62,
          "inventory": "InventoryBasic",
          "item": {"id": "minecraft:diamond", "meta": 0, "count": 4, "name": "Diamond"}
        },
        {
          "slot": 27,
          "x": 141,
          "y": 129,
          "inventory": "InventoryPlayer",
          "item": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"}
        }
      ]
    }
  }
}
```

### `tooltip`

Hover the real mouse over a slot or point and capture what NEI actually draws. Or read the tooltip of the held or a hotbar item with no screen open.

MCP tool: `tooltip`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--slot` | integer | no |  | Container slot index, as listed by ui. |
| `--x` | integer | no |  | GUI x to hover, with y. |
| `--y` | integer | no |  | GUI y to hover, with x. |
| `--held` | boolean | no |  | The item in the player's hand. No screen needed. |
| `--hotbar` | integer | no |  | Hotbar slot 0 to 8. No screen needed. |
| `--frames` | integer | no | `5` | Frames to hover before giving up on a tooltip. |

Give exactly one of `slot`, `x`, `held`, `hotbar`.

Returns: Lines with formatting codes, the same lines as plain text, and the hovered item. For held and hotbar also glint, rarity and lore, built the way the pack's tooltip mod would draw them.

```bash
marionette tooltip --slot 9
```

```json
{
  "ok": true,
  "result": {
    "x": 141,
    "y": 62,
    "frames": 1,
    "hoveredSlot": 0,
    "slot": 0,
    "landed": true,
    "item": {"id": "minecraft:diamond", "meta": 0, "count": 5, "name": "Diamond"},
    "lines": ["§fDiamond 264§h"],
    "plain": ["Diamond 264"],
    "source": "nei",
    "mouseX": 141,
    "mouseY": 62
  }
}
```

### `events`

Read the event log from a cursor. Screen changes, chat, world changes, input, and trouble: a death, disconnect, crash or error screen opening, or a singleplayer join stuck for a minute.

MCP tool: `events`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--since` | integer | no | `0` | Return events after this sequence number. state's eventCursor is the newest, to see only what comes after it. |
| `--limit` | integer | no | `200` | Most events to return. |
| `--type` | string | no |  | Only this event type. |

Returns: events, next (pass as since to continue) and dropped (true when the ring buffer overran your cursor). A chat event has local when client code printed the line rather than the server sending it.

```bash
marionette events --since 42
```

```json
{
  "ok": true,
  "result": {
    "events": [
      {
        "seq": 11,
        "timeMs": 1798498798208,
        "type": "click",
        "data": {
          "x": 141,
          "y": 62,
          "button": 0,
          "shift": false,
          "screenBefore": "net.minecraft.client.gui.inventory.GuiChest",
          "screenAfter": "net.minecraft.client.gui.inventory.GuiChest",
          "slot": 0,
          "slotBefore": {"id": "minecraft:diamond", "meta": 0, "count": 5, "name": "Diamond"},
          "slotAfter": null,
          "cursorBefore": null,
          "cursorAfter": {"id": "minecraft:diamond", "meta": 0, "count": 5, "name": "Diamond"},
          "changed": [{"slot": 0, "item": null}]
        }
      },
      {
        "seq": 12,
        "timeMs": 1798498799392,
        "type": "click",
        "data": {
          "x": 141,
          "y": 129,
          "button": 1,
          "shift": false,
          "screenBefore": "net.minecraft.client.gui.inventory.GuiChest",
          "screenAfter": "net.minecraft.client.gui.inventory.GuiChest",
          "slot": 27,
          "slotBefore": null,
          "slotAfter": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"},
          "cursorBefore": {"id": "minecraft:diamond", "meta": 0, "count": 5, "name": "Diamond"},
          "cursorAfter": {"id": "minecraft:diamond", "meta": 0, "count": 4, "name": "Diamond"},
          "changed": [
            {
              "slot": 27,
              "item": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"}
            }
          ]
        }
      }
    ],
    "next": 17,
    "dropped": false
  }
}
```

### `logs`

Tail a game log, or read the newest crash report.

MCP tool: `logs`

The CLI can answer this from the game folder when the game is not reachable.

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--source` | latest \| fml \| crash | no |  | Which log to read. Default is latest, or with problems fml, which has every mod's lines. |
| `--lines` | integer | no | `200` | Most lines to return. |
| `--grep` | string | no |  | Only lines matching this regex. |
| `--problems` | boolean | no | `false` | Instead of lines, list the errors, fatals and stack traces, repeats folded together. |
| `--warnings` | boolean | no | `false` | With problems, count WARN lines too. |
| `--cursor` | integer | no |  | With problems, only look at what was logged after this cursor, as returned by an earlier call or by launch. |
| `--since-launch` | boolean | no | `false` | With problems, leave out what was logged while the game launch started was loading, when even a healthy one logs a few errors. Errors from joining a world still show. |
| `--baseline` | string | no |  | With problems, leave out the ones listed in this file, as save-baseline wrote it. For the errors a pack always logs while loading. |
| `--save-baseline` | string | no |  | With problems, write every problem found (and any baseline's) to this file, to pass as baseline next time. |

Give at most one of `cursor`, `since-launch`.

Returns: path, lines, total line count and the charset it was decoded with. When the game is gone the CLI reads the files itself and marks the reply offline:true. With problems: distinct, occurrences, problems (level, logger, thread, message, count, line, stack) and cursor, to pass back next time so only new ones show. since-launch adds a note when launch didn't start this game, and then lists everything.

```bash
marionette logs --problems --since-launch
marionette logs --source crash
```

```json
{
  "ok": true,
  "result": {
    "source": "fml",
    "path": "/path/to/run/client/logs/fml-client-latest.log",
    "fromLine": 1339,
    "linesRead": 241,
    "distinct": 1,
    "occurrences": 1,
    "problems": [
      {
        "level": "ERROR",
        "logger": "NotEnoughItems/",
        "thread": "Client thread",
        "message": "Failed to load 'untranslator.cfg' file nei:untranslator.cfg",
        "count": 1,
        "line": 1562
      }
    ],
    "cursor": 227101
  }
}
```

### `wait-for`

Block until a condition holds. Time passes in the game while this waits, other commands still run.

MCP tool: `wait_for`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ready` | boolean | no |  | Wait until the game has finished loading. Works before the socket is up, and with any pack's menu. |
| `--screen` | string | no |  | Screen class simple name, or none for no screen. |
| `--world` | boolean | no |  | Wait until in a world (true) or out of one (false). |
| `--ticks` | integer | no |  | Wait this many client ticks. |
| `--event` | string | no |  | Wait for an event of this type after since. |
| `--item` | string | no |  | Wait for this registry name in the slot given by slot. |
| `--log` | string | no |  | Wait for a new log line matching this regex. |
| `--log-from-start` | boolean | no | `false` | With log, also search what is already in the log. |
| `--slot` | integer | no |  | Container slot index for item. |
| `--peek` | string | no |  | Wait on a value read like peek reads it, a path such as mMetaTileEntity.mMaxProgresstime. Give equals, changes or another check with it. |
| `--file` | string | no |  | Wait until this file is written: created or changed after the wait starts, then left alone for half a second. Relative to the folder the command runs in. For a report a command writes when it's done, instead of a sleep loop. |
| `--exists` | boolean | no |  | With file, an old copy counts too: wait until it exists and isn't empty. Delete it first for a fresh result. |
| `--show` | integer | no | `0` | With file, put this many of its last lines in the reply. |
| `--equals` | string | no |  | With peek, wait until the value is this: the same text, number or JSON. |
| `--not-equals` | string | no |  | With peek, wait until the value is anything but this. |
| `--matches` | string | no |  | With peek, wait until the value matches this regex. With file, until a line of the file does, for a file written bit by bit. |
| `--min` | number | no |  | With peek, wait until the value is at least this. |
| `--max` | number | no |  | With peek, wait until the value is at most this. |
| `--changes` | boolean | no | `false` | With peek, wait until the value is different from what it is now. |
| `--root` | tile \| world \| server \| player \| mc \| screen \| class | no | `tile` | With peek, where the path starts, as in peek. |
| `--class` | string | no |  | With peek and root class, the class whose statics to read. |
| `--side` | server \| client | no | `server` | With peek, which side to read. |
| `--x` | integer | no |  | With peek, block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | With peek, block y. |
| `--z` | integer | no |  | With peek, block z. |
| `--dim` | integer | no |  | With peek, dimension. Default is the player's. |
| `--stuck` | number | no |  | With peek or file, fail with code stuck once the value (or the file, after it first changes) hasn't changed for this many seconds. For a machine or job that stops making progress. |
| `--fail-on-problems` | boolean | no |  | Fail at once with code problem_logged when a new exception (a stack trace, or a FATAL) is logged during the wait. Ones that kept repeating before the wait started don't count. On by default for screen, event, item, log, peek and file, off for ready, world and ticks. |
| `--fail-log` | string | no |  | Also fail at once, with code fail_log, on a new log line matching this regex. |
| `--ignore-log` | string | no |  | Leave log problems whose message matches this regex out of fail-on-problems. |
| `--since` | number | no |  | With event: the event cursor to look from. Default is the current cursor. With file: a copy written since this time, in epoch milliseconds, counts as if the wait had started then. still_waiting's next command sets it, to pick a file wait back up. |
| `--from-byte` | integer | no |  | With file and matches: read on from this byte. still_waiting sets it too. |
| `--player` | string | no |  | With root player on the server, which one. Default is you, or the only player on a server. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Give exactly one of `ready`, `screen`, `world`, `ticks`, `event`, `item`, `log`, `peek`, `file`.

Returns: matched:true, waitedMs and the screen now open, with peek also value, first and polls, and with file its path, bytes, modified, the matching line and tail. Fails with code timeout when the condition never held, says which screen is open, what the value was or what the file looks like, and how long the same wait has taken here before. Fails early with code stuck, with problem_logged and the problem (message and stack) when something threw, and with fail_log and the line. A wait that would outlast the shell call it runs in, where that has a limit (see launch) fails with still_waiting and next, the command that waits the rest. Fails at once with code trouble when a death, disconnect, crash or error screen opens meanwhile, unless that screen is what it waits for, or a singleplayer join is stuck for a minute, and so does every other command that takes a while.

```bash
marionette wait-for --peek mMetaTileEntity.mMaxProgresstime --equals 0 --x 10 --y 4 --z 10
marionette wait-for --file run/client/report.log --matches "^Checked \d+" --timeout 600
```

```json
{"ok": true, "result": {"matched": true, "waitedMs": 207, "screen": null}}
```

### `screenshot`

Save a screenshot of the finished frame through the game's own path.

MCP tool: `screenshot`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | no |  | File name without .png. Letters, digits, dot, dash and underscore. |
| `--clean` | boolean | no | `false` | Hide the HUD and chat for this shot, like F1. |
| `--count` | string | no |  | Count pixels in this region, x0,y0,x1,y1 in image pixels from the top left, ends included. Whole image when only colours are given. |
| `--rgb-min` | string | no |  | Lowest r,g,b a counted pixel may have, 0 to 255 each. Default 0,0,0. |
| `--rgb-max` | string | no |  | Highest r,g,b a counted pixel may have. Default 255,255,255. |
| `--diff` | string | no |  | Compare with an earlier screenshot of this name (no .png) and say how many pixels differ. |
| `--tolerance` | integer | no | `0` | With diff, how far apart a colour channel may be before a pixel counts. |
| `--ignore` | string | no |  | With diff, regions to leave out, x0,y0,x1,y1 each, separated by ;. For clouds, the held item's bob or the HUD, which move between two shots of the same scene. |
| `--diff-region` | string | no |  | With diff, only compare inside this region, x0,y0,x1,y1. |
| `--hover` | string | no |  | Hold the mouse at this GUI point, x,y, for a few frames first and during the shot. Works on any open screen, for chat hovers and button tooltips that tooltip can't reach. |
| `--no-hover` | boolean | no | `false` | Take the mouse off everything first, to the screen's top left corner. A click leaves it where it clicked, and that slot's tooltip then covers the stack count. |

Give at most one of `hover`, `no-hover`.

Returns: path, width, height, bytes and the open screen, hoveredSlot when the mouse is on a stack, and a warning when a tooltip, the chat or the pause menu got into the shot. With count or a colour: region, total, matched, fraction and the mean colour of the region. With diff: same, different, fraction, maxDelta, meanDelta, the box around what changed, and image, a copy with the changed pixels in magenta.

```bash
marionette screenshot --name after-click
```

```json
{
  "ok": true,
  "result": {
    "path": "/path/to/run/client/screenshots/chest.png",
    "width": 854,
    "height": 480,
    "bytes": 104179,
    "screen": "net.minecraft.client.gui.inventory.GuiChest"
  }
}
```

### `video`

Record the game's picture and sound to a file. --seconds records that long and answers when the file is ready, --start answers at once and --stop ends it. The sound is the game's own, mixed again inside the game, so it needs no loopback device, leaves out every other program and works in a muted game. Without any of them, says how a recording is getting on.

MCP tool: `video`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--seconds` | number | no |  | How long to record. With --start, when to stop by itself. Default there is 600. |
| `--start` | boolean | no | `false` | Start recording and carry on, for the commands that come next. |
| `--stop` | boolean | no | `false` | Stop recording and wait for the file. |
| `--name` | string | no |  | File name without its ending, inside marionette/videos. Letters, digits, dot, dash and underscore. |
| `--fps` | integer | no | `30` | Most frames a second. A frame the game never drew isn't made up. |
| `--width` | integer | no | `1280` | Width in pixels, the height follows. Never bigger than the window. |
| `--audio` | boolean | no | `true` | Record the sound too. |
| `--format` | mp4 \| mov | no | `mp4` | mp4 is H.264, made by the ffmpeg on the PATH or in MARIONETTE_FFMPEG, or by macOS itself. With neither it stays the mov it's recorded as, Motion JPEG, which needs nothing but is up to ten times the size and which VLC and mpv play. |
| `--sheet` | integer | no | `12` | Frames to put side by side in one PNG with their times, to look at. 0 for none. |

Give at most one of `start`, `stop`.

Returns: file, seconds, width, height, frames, fps, dropped (frames left out because compressing them fell behind), bytes, sheet, grabMs and worstGrabMs (what a frame costs the game), and audio with every sound heard: its name, times, firstAt in seconds and volume. audio.none says why there's no sound. Sounds a mod plays through OpenAL itself aren't in it.

```bash
marionette video --seconds 10 --name portal
```

## Act

### `click-slot`

Click a container slot with a real mouse event, through the normal GUI and NEI handling. The mouse stays on the slot afterwards.

MCP tool: `click_slot`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--slot` | integer | yes |  | Container slot index, as listed by ui. |
| `--button` | left \| right \| middle | no | `left` | Mouse button. |
| `--shift` | boolean | no | `false` | Hold shift during the click. |
| `--with` | string | no |  | Other keys held during the click, comma separated, such as LCONTROL. |
| `--settle-ticks` | integer | no | `5` | Client ticks to wait for the server's answer afterwards. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: slotBefore and slotAfter, cursorBefore and cursorAfter (the stack on the mouse), and changed, every slot that changed.

```bash
marionette click-slot --slot 36 --button right
```

```json
{
  "ok": true,
  "result": {
    "x": 141,
    "y": 129,
    "button": 1,
    "shift": false,
    "screenBefore": "net.minecraft.client.gui.inventory.GuiChest",
    "screenAfter": "net.minecraft.client.gui.inventory.GuiChest",
    "slot": 27,
    "slotBefore": null,
    "slotAfter": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"},
    "cursorBefore": {"id": "minecraft:diamond", "meta": 0, "count": 5, "name": "Diamond"},
    "cursorAfter": {"id": "minecraft:diamond", "meta": 0, "count": 4, "name": "Diamond"},
    "changed": [{"slot": 27, "item": {"id": "minecraft:diamond", "meta": 0, "count": 1, "name": "Diamond"}}],
    "screen": "net.minecraft.client.gui.inventory.GuiChest",
    "sync": {"synced": true, "serverTicks": 1, "ms": 200}
  }
}
```

### `click-at`

Click a GUI point with a real mouse event. For buttons, NEI panels and lists. The button stays down for a tick, as a real one does.

MCP tool: `click_at`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | GUI x, as listed by ui, with y. A point off the screen is refused. |
| `--y` | integer | no |  | GUI y, as listed by ui, with x. |
| `--text` | string | no |  | Click the middle of the button with this label instead, ignoring case and colour codes. Part of a label is enough when only one button has it. Fails with no_button and the labels there are, ambiguous, or button_disabled when it stays greyed out for 2s (Respawn is grey for its first second, so clicking it straight after a death waits). |
| `--button` | left \| right \| middle | no | `left` | Mouse button. |
| `--shift` | boolean | no | `false` | Hold shift during the click. |
| `--with` | string | no |  | Other keys held during the click, comma separated, such as LCONTROL. |
| `--double` | boolean | no | `false` | Double click, which joins a server or opens a world in a list. |
| `--quick` | boolean | no | `false` | Press and let go in the same frame, so the game reads both in one tick, the way a fast real click often lands. Catches screens that open another from a click and break on the events left in that tick. |
| `--settle-ticks` | integer | no | `2` | Client ticks to wait afterwards. |
| `--expect-screen` | string | no |  | After the click, wait for this screen to open, as wait-for --screen takes it (none for a screen to close). Fails with screen_not_opened when it doesn't, or problem_logged when something threw meanwhile. |
| `--screen-ticks` | integer | no | `100` | Client ticks to wait for --expect-screen. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Give exactly one of `x`, `text`.

Returns: The point clicked and the screen before and after.

```bash
marionette click-at --x 200 --y 120
marionette click-at --text "Singleplayer" --expect-screen GuiSelectWorld
```

### `drag`

Press a mouse button at one GUI point, move to another a step a frame while it's held, and let go. Drags panels, sliders, item stacks and 3D views.

MCP tool: `drag`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | GUI x to press at, as listed by ui. |
| `--y` | integer | yes |  | GUI y to press at. |
| `--x2` | integer | yes |  | GUI x to let go at. |
| `--y2` | integer | yes |  | GUI y to let go at. |
| `--button` | left \| right \| middle | no | `left` | Mouse button. |
| `--steps` | integer | no | `10` | How many frames the move takes. |
| `--with` | string | no |  | Keys held meanwhile, comma separated, such as LSHIFT. |
| `--settle-ticks` | integer | no | `2` | Client ticks to wait afterwards. |

Returns: Where it pressed and let go, and the screen before and after.

```bash
marionette drag --x 200 --y 120 --x2 260 --y2 120
```

### `click-list`

Click a row of a scrolling list (GuiSlot) by index with a real mouse click, scrolling it into view first.

MCP tool: `click_list`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--index` | integer | yes |  | Row, as listed by ui under lists. |
| `--list` | integer | no | `0` | Which list when the screen has more than one. |
| `--double` | boolean | no | `false` | Double click, which joins a server or opens a world. |
| `--settle-ticks` | integer | no | `2` | Client ticks to wait afterwards. |

Returns: The row, where it clicked, the selected row before and after, and the screen before and after.

```bash
marionette click-list --index 3
```

### `scroll`

Turn the mouse wheel with real events. Scrolls lists, NEI and chat, or the hotbar with no screen open.

MCP tool: `scroll`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--amount` | integer | yes |  | Notches, positive scrolls up (away from you), negative down. |
| `--x` | integer | no |  | GUI x to scroll at, with y. Default is where the mouse is. |
| `--y` | integer | no |  | GUI y to scroll at, with x. |
| `--with` | string | no |  | Keys held meanwhile, comma separated, such as LSHIFT. |
| `--settle-ticks` | integer | no | `2` | Client ticks to wait afterwards. |

Returns: The screen, the hotbar slot before and after with no screen, and each list's scroll before and after.

```bash
marionette scroll --amount -3 --x 200 --y 100
```

### `key`

Press a key with a real keyboard event. KeyBindings and GUIs see it normally. To close a screen use close: Escape with no screen open is refused, since it opens the pause menu and that pauses a singleplayer server.

MCP tool: `key`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--key` | string | yes |  | LWJGL key name such as E, ESCAPE, RETURN or LSHIFT. The keyboard layout's name, such as LEFT SHIFT, works too. |
| `--with` | string | no |  | Keys held around it, comma separated, such as F3 for F3+G or LSHIFT,LCONTROL. Pressed first, let go last. |
| `--hold-ticks` | integer | no | `1` | Client ticks to hold it down. |
| `--allow-pause` | boolean | no | `false` | Press Escape even with no screen open, to open the pause menu on purpose. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: key, code, the keys held with it, the screen afterwards, and in the world actions, the bindings the game took as pressed, and actionsNotPressed, those on this key that something else beat to it.

```bash
marionette key --key G --with F3
```

### `close`

Close the open screen with a real Escape, the way a player would. Does nothing when no screen is open, so unlike key --key ESCAPE it can never open the pause menu.

MCP tool: `close`

Returns: closed, the screen it closed (null when none was open), and screen, what's open afterwards. Fails with not_closed when the screen ignores Escape, as the death screen does.

```bash
marionette close
```

```json
{"ok": true, "result": {"closed": "net.minecraft.client.gui.inventory.GuiChest", "screen": null}}
```

### `type`

Type text with real keyboard events, into whatever has focus.

MCP tool: `type`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--text` | string | yes |  | ASCII letters, digits, space and common punctuation. |

Returns: typed count, the screen, and fieldText, what the focused text field holds afterwards, so text that didn't land shows.

```bash
marionette type --text iron
```

### `chat-click`

Click a piece of chat text with a real mouse event, the way a player would.

MCP tool: `chat_click`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--text` | string | yes |  | Regex on the clickable chat text. |
| `--nth` | integer | no | `0` | Which match to click, 0 is the newest. |
| `--button` | left \| right \| middle | no | `left` | Mouse button. |
| `--settle-ticks` | integer | no | `2` | Client ticks to wait afterwards. |

Returns: The text, its click action and value if vanilla can see one, where it clicked, and the screen before and after. Leaves chat open, as a real click does.

```bash
marionette chat-click --text "-605"
```

### `chat-print`

Print a chat component into your own chat from JSON, read the same way a chat packet is, to check how custom components (GTNHLib's and other mods') deserialise and draw.

MCP tool: `chat_print`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--json` | string | yes |  | The component as /tellraw JSON, custom components included. |
| `--client-click` | boolean | no | `false` | Also give it GTNHLib's ClientClickEvent, which adds a client_click event when the text is clicked (try chat-click). |

Returns: class, the formatted and plain text as the client draws it, and clientClick when one was attached.

```bash
marionette chat-print --json '{"text":"hello"}' --client-click true
```

### `send-packet`

Send the server a payload written by hand on a mod's FML channel, the way a modified client would, to prove what a packet handler accepts. It goes out through the channel's own pipeline, so the server decodes and handles it like one the mod sent.

MCP tool: `send_packet`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--channel` | string | yes |  | FML channel name, such as modularui or LogisticsPipes. |
| `--parts` | string | yes |  | JSON array of the payload in order. Each part is "type:value": byte, short, int and long (a number, #modid:name for an item's id or #block:modid:name for a block's), float, double, bool, varint, utf (varint length and UTF-8), text (UTF-8 bytes alone), hex, item (vanilla PacketBuffer stack, modid:name@meta{nbt}*count or null), nbt (vanilla compressed compound with its short length, or null) and gzipnbt (the gzip bytes alone). ["varlen", parts...], shortlen and intlen put the inner parts after their length in bytes. |
| `--count` | integer | no | `1` | How many times to send it. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: channel, bytes (payload size), sent, and hex, the payload's first 256 bytes.

```bash
marionette send-packet --channel examplemod --parts '["byte:1","utf:hello","int:42","bool:true"]'
```

### `sync`

Wait until the server has handled everything this client has sent, run a tick on it, and its answers have arrived. Use it instead of a sleep between doing something and checking what came of it, most of all to show that nothing did. Works on any server, it asks for an ordinary tab completion.

MCP tool: `sync`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ticks` | integer | no | `1` | Whole server ticks to let pass at least, after it has handled what was sent. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: synced, serverTicks and ms. Doesn't wait for work the server put off for longer than those ticks. Fails with frozen, game_paused or timeout when the server isn't answering.

```bash
marionette sync
```

```json
{"ok": true, "result": {"synced": true, "serverTicks": 1, "ms": 174}}
```

### `window-click`

Send the server a vanilla slot click written by hand, the way a modified client would, to prove what a container accepts. It skips the open screen and its checks, and no screen has to be open. For a click like a real player's use click-slot.

MCP tool: `window_click`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--slot` | integer | yes |  | Slot number in the server's container, -999 for outside the window. |
| `--button` | integer | no | `0` | Mouse button. With mode 2 the hotbar slot 0 to 8, with mode 4 0 drops one and 1 the stack. |
| `--mode` | integer | no | `0` | 0 click, 1 shift click, 2 hotbar number key, 3 middle click, 4 drop, 5 drag, 6 double click. |
| `--window` | integer | no |  | Window id. Default is the open container's, 0 being the player's inventory. The server counts up by one for each window it opens, 1 to 100, so the next one can be guessed. |
| `--count` | integer | no | `1` | How many times to send it. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: window, slot, button, mode and sent. Without --sync the server's answer isn't waited for. Read the container afterwards with ui or peek.

```bash
marionette window-click --slot 0 --button 0 --mode 2
```

### `look`

Turn the player, by angles or towards a world position.

MCP tool: `look`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--yaw` | number | no |  | Yaw in degrees. |
| `--pitch` | number | no |  | Pitch in degrees, 90 is straight down. |
| `--x` | number | no |  | World x to look at, with y and z. |
| `--y` | number | no |  | World y to look at, with x and z. |
| `--z` | number | no |  | World z to look at, with x and y. |

Returns: yaw, pitch and what the crosshair is on afterwards.

```bash
marionette look --pitch 90
```

### `use`

Right click in the world with a real mouse event, or whatever the controls have use on (see bind). Places blocks, opens machines. With --x --y --z it aims at that block first, so a click a little off can't land on the block next to it.

MCP tool: `use`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ticks` | integer | no | `1` | Client ticks to hold the button. |
| `--x` | integer | no |  | Block x to use, with y and z. The crosshair is put on it and checked with the game's own raytrace before anything is pressed, and nothing is pressed when it lands elsewhere (wrong_target, with what it hit, the distance and reach). |
| `--y` | integer | no |  | Block y, with x and z. |
| `--z` | integer | no |  | Block z, with x and y. |
| `--side` | string | no |  | Face to use: down, up, north, south, west, east or 0 to 5. Default is any face you can see. |
| `--move` | boolean | no | `false` | When the block can't be clicked from here (out of reach, behind something, or the face points away), teleport to a free spot in front of the face first, flying if you can. Singleplayer only. |
| `--pick` | boolean | no | `false` | Middle click (pick block) instead, which some tools act on. |
| `--with` | string | no |  | Keys held during the click, comma separated, such as LSHIFT to sneak. |
| `--expect-screen` | string | no |  | After the click, wait for this screen to open, as wait-for --screen takes it (none for a screen to close). Fails with screen_not_opened when it doesn't, or problem_logged when something threw meanwhile. |
| `--screen-ticks` | integer | no | `100` | Client ticks to wait for --expect-screen. |
| `--settle` | boolean | no | `true` | First wait for the server and client to catch up, when something changed since they last did (a command, a click, or anything at all on a dedicated server). About 0.2s. Without it a click straight after placing a block can miss it, or be ignored by a GT machine that hasn't ticked yet, and nothing says so. Skipped while the world is frozen. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: What the crosshair was on before and after and the screen afterwards, movedTo after a --move and settledMs when it waited first.

```bash
marionette use
marionette use --x 10 --y 4 --z 10 --side up --move --expect-screen GuiContainer
```

```json
{
  "ok": true,
  "result": {
    "targetBefore": {
      "type": "block",
      "x": 963,
      "y": 4,
      "z": -605,
      "side": 4,
      "block": "minecraft:chest",
      "meta": 2,
      "tile": "net.minecraft.tileentity.TileEntityChest"
    },
    "targetAfter": {
      "type": "block",
      "x": 963,
      "y": 4,
      "z": -605,
      "side": 4,
      "block": "minecraft:chest",
      "meta": 2,
      "tile": "net.minecraft.tileentity.TileEntityChest"
    },
    "screen": "net.minecraft.client.gui.inventory.GuiChest",
    "settledMs": 175,
    "sync": {"synced": true, "serverTicks": 1, "ms": 158}
  }
}
```

### `attack`

Left click in the world with a real mouse event, or whatever the controls have attack on (see bind), held long enough to break things. With --x --y --z it aims at that block first.

MCP tool: `attack`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ticks` | integer | no | `1` | Client ticks to hold the button. |
| `--x` | integer | no |  | Block x to attack, with y and z. The crosshair is put on it and checked with the game's own raytrace before anything is pressed, and nothing is pressed when it lands elsewhere (wrong_target, with what it hit, the distance and reach). |
| `--y` | integer | no |  | Block y, with x and z. |
| `--z` | integer | no |  | Block z, with x and y. |
| `--side` | string | no |  | Face to attack: down, up, north, south, west, east or 0 to 5. Default is any face you can see. |
| `--move` | boolean | no | `false` | When the block can't be clicked from here (out of reach, behind something, or the face points away), teleport to a free spot in front of the face first, flying if you can. Singleplayer only. |
| `--with` | string | no |  | Keys held during the click, comma separated, such as LSHIFT to sneak. |
| `--expect-screen` | string | no |  | After the click, wait for this screen to open, as wait-for --screen takes it (none for a screen to close). Fails with screen_not_opened when it doesn't, or problem_logged when something threw meanwhile. |
| `--screen-ticks` | integer | no | `100` | Client ticks to wait for --expect-screen. |
| `--settle` | boolean | no | `true` | First wait for the server and client to catch up, when something changed since they last did (a command, a click, or anything at all on a dedicated server). About 0.2s. Without it a click straight after placing a block can miss it, or be ignored by a GT machine that hasn't ticked yet, and nothing says so. Skipped while the world is frozen. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: What the crosshair was on before and after, movedTo after a --move and settledMs when it waited first.

```bash
marionette attack --ticks 40
```

### `bind`

See what the game's controls are bound to, or bind an action to another key for a test. use, attack and play press whatever is bound. For bugs that only show with someone's own controls, or with an action on a mouse button or a key two mods share.

MCP tool: `bind`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--action` | string | no |  | The action: attack, key.attack or its name in the controls menu. |
| `--key` | string | no |  | What to bind it to: an LWJGL key name such as F or LCONTROL, BUTTON0 for the left mouse button, BUTTON1 for the right, or NONE. |
| `--with` | string | no |  | CONTROL, SHIFT or ALT to bind the key together with, where the game has Controlling. Left out, the key counts alone. |
| `--filter` | string | no |  | Only list actions whose id, name or key, such as CONTROL+D, matches this regex. |
| `--undo` | boolean | no | `false` | Put back every binding this changed since the game started. |

Returns: bindings with action, label, category, key, with for a combo, default when it isn't on that, and with Controlling context, where it counts. After binding also before, and alsoOn when other actions have the same key. undone with undo.

```bash
marionette bind --action attack --key F
```

### `play`

Run a list of timed inputs inside the game, a tick at a time: walk, jump, turn, mine, fight. Every step lasts exactly the ticks it says (20 a second), where a command each would cost a few frames between them. Keys go through whatever the game's controls bind them to.

MCP tool: `play`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--steps` | string | yes |  | Steps split by commas or new lines. Keys: forward, back, left, right, jump, sneak, sprint, attack, use, pick, drop, inventory or an LWJGL key name. `jump` or `forward sprint 20` holds them together for that many ticks (1 when left out), then lets go. `hold forward` keeps one down over the steps after it, `release forward` lets go, `release` lets go of everything. `wait 10`. `slot 3` picks a hotbar slot (0 to 8). `look YAW PITCH 10`, `turn DYAW DPITCH 10` and `look-at X Y Z 10` turn over that many ticks. `track Zombie` keeps the crosshair on the nearest one (a class, entity or player name), `track off` stops. `go X Z` walks there, jumping up steps, and takes sprint or sneak after it. `until ground` waits, for ground, air, water, blocked, hurt, gone (what was tracked), screen NAME, target NAME (none for neither), or x, y, z, health, food, speed (blocks a second), distance (to what is tracked) or fall with <, <=, > or >= and a number, for 200 ticks unless `within TICKS` follows. `repeat 5` or `repeat until gone` does the steps up to `end` again. |
| `--trace` | integer | no | `0` | Note the position and angles every this many ticks, 0 for never. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |
| `--sync` | boolean | no | `false` | Then wait as the sync command does, until the server has handled it and its answers are in. Adds sync to the reply, the screen open by then, and problem when an exception was logged in this game meanwhile. |

Returns: ticks, from and to (x, y of the feet, z), highestY, onGround, health, damageTaken, target, the screen, and steps, each with the tick it began, how many it took and where it left the player (the first 200). trace has tick, x, y, z, yaw, pitch and onGround. A failure says the same up to there and which step: condition_not_met, stuck when go gets no closer for 60 ticks, no_entity, timeout. Whatever happens every key is let go.

```bash
marionette play --steps "look 0 0, hold forward sprint, wait 10, jump, until ground, release"
marionette play --steps "slot 0, track Zombie, repeat until gone, until distance < 3, attack, wait 10, end"
```

### `chat`

Send a chat message or /command as the player would.

MCP tool: `chat`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--text` | string | yes |  | Message, or a command with its leading slash. |
| `--reply-ticks` | integer | no | `3` | Client ticks to collect the answer for. |
| `--fail-on-problems` | boolean | no |  | With a /command, also fail when a new exception is logged during the reply ticks. On by default, see wait-for. |

Returns: {sent:true} and replies, the chat lines that arrived in those ticks. A /command fails when it answers in red, the way vanilla and Forge say a command failed: code unknown_command, no_permission, command_usage or command_failed, with the replies and its translation key. It also fails with command_failed when it threw (the problem and its stack are in the error), or a client command failed. Give enough reply-ticks for the server's answer to arrive.

```bash
marionette chat --text "/give @p minecraft:stone 64"
```

### `world`

Create or load a singleplayer world from the main menu.

MCP tool: `world`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | no | `marionette-test` | Save folder name. Letters, digits, spaces, dash and underscore. |
| `--seed` | integer | no | `1` | World seed. |
| `--mode` | survival \| creative | no | `survival` | Game mode. Survival by default, creative redirects the inventory screen. |
| `--flat` | boolean | no | `true` | Superflat world. |
| `--cheats` | boolean | no | `true` | Allow commands, needed for /give. |
| `--leave` | boolean | no | `false` | Leave the world you are in for the main menu, and wait until it has saved and stopped. Also shuts down the server of a singleplayer join that got stuck. |
| `--timeout` | number | no | `120` | With --leave, give up after this many seconds. A full pack can take a while to save. |
| `--snapshot` | string | no |  | Copy the save called name aside under this snapshot name, for restore. The world can't be loaded. |
| `--restore` | string | no |  | Put this snapshot back as the save called name, then load it, for a known starting state. |
| `--snapshots` | boolean | no | `false` | List the snapshots. |
| `--lan` | boolean | no | `false` | Open the world you are in to LAN for a second player (see launch --username), with account checks off so a dev client gets in. Players joining start in creative. |

Give at most one of `leave`, `snapshot`, `restore`, `snapshots`, `lan`.

Returns: {starting:true}, follow with wait-for --world true. leave: left and seconds. snapshot: files and bytes. restore: what came back, then starting. snapshots: the list. lan: port.

```bash
marionette world --name mytest
```

### `connect`

Join a multiplayer server from the menus, the same way Direct Connect does, and wait until in the world.

MCP tool: `connect`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--address` | string | yes |  | host or host:port. |
| `--timeout` | number | no | `120` | Give up after this many seconds. A server that says it is still starting is tried again until then. |

Returns: connected, address, seconds, the screen, and tries when it took more than one. Fails with code disconnected and the server's reason when it won't let you in.

```bash
marionette connect --address localhost:25565
```

### `language`

Switch the game's language and reload resources, the same as picking it in the language screen.

MCP tool: `language`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--code` | string | no |  | Language code such as ru_RU or zh_CN. Leave out to list them. |
| `--timeout` | number | no | `600` | Give up after this many seconds, a full pack reload is slow. |

Returns: current, previous, unicode, bidirectional and seconds the reload took. Without code: current and every available language.

```bash
marionette language --code ru_RU
```

### `input-lock`

Lock your real mouse and keyboard out of the game, so only Marionette drives it. No keys, chat, Escape, looking or clicks get through, and the game never grabs the cursor. On by default after launch.

MCP tool: `input_lock`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--off` | boolean | no | `false` | Give the game back to the real mouse and keyboard. |

Returns: inputLocked, and mouseGrabbed, which is false while locked.

```bash
marionette input-lock --off
```

## Time

### `tick-freeze`

Stop the world, in singleplayer or on a dedicated server. In singleplayer GUIs and rendering keep running. A server still answers commands, but players on it lose their connection after 20 seconds. Waits for ticks or a changing value only time out meanwhile.

MCP tool: `tick_freeze`

Also works on a dedicated server.

Returns: frozen:true and the world time it stopped at. A warning when players are on the server.

```bash
marionette tick-freeze
```

### `tick-unfreeze`

Let the world run again. A dedicated server first catches up on up to two seconds of ticks, as after any lag.

MCP tool: `tick_unfreeze`

Also works on a dedicated server.

Returns: frozen:false.

### `tick-step`

While frozen, run exactly N ticks and stop again.

MCP tool: `tick_step`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ticks` | integer | no | `1` | Ticks to run. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: ticks and the server's world time before and after. A dedicated server runs them back to back and adds ms, how long they took.

```bash
marionette tick-step --ticks 20
```

### `tick-warp`

Run the server faster than 20 ticks a second by adding whole extra ticks after each real one, FML tick events included, so AE2, conduits and gates keep their timing relative to tile entities.

MCP tool: `tick_warp`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--speed` | integer | no |  | Ticks per real tick. 1 is normal, 0 runs as many as fit in each real tick. |

Returns: speed, ticksPerSecond actually reached, extraTicksRun and msPerExtraTick. Without --speed it only reports.

```bash
marionette tick-warp --speed 0
```

## World

### `command`

Run a server command as the console and get its output back directly. No player needed.

MCP tool: `command`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--text` | string | yes |  | Command, with or without the leading slash. |

Returns: result and output, the lines it printed. A warning when op or deop would pick the wrong UUID on an offline server. Fails when the command answered in red with result 0, the way vanilla and Forge say it failed: code unknown_command, no_permission, command_usage or command_failed, with output, result and the translation key.

```bash
marionette command --text "/setblock 10 4 10 minecraft:stone"
```

```json
{"ok": true, "result": {"result": 1, "output": ["Set the time to 1000"]}}
```

### `op`

Op or deop a player with the UUID they really join with, which on an offline server is not the one vanilla op looks up.

MCP tool: `op`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | yes |  | Player name. |
| `--remove` | boolean | no | `false` | Deop instead. |
| `--timeout` | number | no | `0` | Wait this many seconds for the player to join first. 0 does it now. |

Returns: player, uuid, online, onlineMode, op, and removed, older entries for that name with another UUID.

```bash
marionette op --player Developer --timeout 120
```

### `push-packet`

Send a player's client a payload written by hand on a mod's FML channel, the way any server they join could, to prove what the client's handler accepts. The other direction of send-packet.

MCP tool: `push_packet`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | yes |  | Player name. |
| `--channel` | string | yes |  | FML channel name. |
| `--parts` | string | yes |  | JSON array of the payload in order, as send-packet takes it. |
| `--count` | integer | no | `1` | How many times to send it. |

Returns: channel, bytes (payload size), sent, and hex, the payload's first 256 bytes.

```bash
marionette push-packet --player Developer --channel examplemod --parts '["byte:1","utf:hello"]'
```

### `weather`

Set the weather and time of day, and hold them so rain or nightfall can't spoil a run of screenshots. With neither, holds what's there now.

MCP tool: `weather`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--set` | clear \| rain \| thunder | no |  | Weather to switch to. |
| `--time` | integer | no |  | Time of day in ticks, 0 to 23999. 6000 is noon, 18000 midnight. |
| `--hold` | boolean | no | `true` | Keep it this way: the daylight cycle stops and the weather timers can't run out. false lets both run again. |

Returns: weather, time, held, and per dimension raining, thundering and the ticks left on each timer. A client snaps its own sky to match instead of fading. With time, timeNow read back a few ticks later, and a warning when something set it back.

```bash
marionette weather --set clear --time 6000
```

### `safe`

Make a test player safe in one go: creative, flying, full health, peaceful in every dimension, mob spawning off, and every hostile mob within the radius gone. Run it before driving a player, after a dimension change or respawn, and whenever state looks off. Same in a dev run, a full pack and on a dedicated server, no field names to get right.

MCP tool: `safe`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | no |  | Player name. Default is the only player on. |
| `--radius` | integer | no | `64` | Kill hostile mobs this many blocks round the player. |
| `--fly` | boolean | no | `true` | Turn flying on when the player is in the air. On the ground the game turns it off by itself. |

Returns: player, gameMode, flying, onGround, health, difficulty, mobSpawning, killed (the mobs it removed), dimension, x, y, z, airBelow and overVoid, and warnings when there is no ground under the player. A client answers once its own state shows it too, or warns after 10 seconds. Fails with dead when they have to respawn first.

```bash
marionette safe
```

### `drop-connection`

Cut a player's connection from the server's end, the way a lost network does, with whatever window they have open left open. The server then runs its normal log out code. world --leave doesn't in singleplayer, it stops the server instead, so use this to test what a log out saves.

MCP tool: `drop_connection`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | no |  | Player name. Default is the only player on. |
| `--how` | close \| reset \| silence | no | `close` | close ends it cleanly. reset breaks it off, so the client gets a connection error. silence is a pulled cable: nothing gets through any more and neither end is told, until each times out by itself after about 20 seconds. Those two need a dedicated server. |

Returns: player, how, window (the container class they had open) and closed, false after silence. In singleplayer the world stops straight after, so load it again with world.

```bash
marionette drop-connection
marionette @server drop-connection --player Developer --how silence
```

### `net-lag`

Give a connection the lag of a real one, singleplayer included, for the bugs that need a slow answer: double clicks, windows that close too late, ghost blocks and items. Every packet waits, and they stay in order. With no arguments it says what's set. It lasts until off or the player leaves.

MCP tool: `net_lag`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--ms` | integer | no |  | How long each packet waits. Both ways wait by default, so an answer takes twice this longer. |
| `--jitter` | integer | no |  | Up to this many ms more, different for every packet. They then arrive in bunches. |
| `--way` | both \| received \| sent | no | `both` | Lag only what this side has received, or sent. |
| `--off` | boolean | no | `false` | Take the lag away. Whatever is still waiting goes through at once. |
| `--side` | client \| server | no |  | Which end does the waiting. client is this client's own connection, server is every player's, or the one player's. Default is client in a client, and server with player. |
| `--player` | string | no |  | On the server, only this player's connection. |

Returns: side, and connections with player, ms and jitter, and while there's lag way and held (packets waiting right now).

```bash
marionette net-lag --ms 150 --jitter 50
marionette @server net-lag --player Developer --ms 300 --way sent
marionette net-lag --off
```

### `hurt`

Damage or kill a player through the game's own damage code, armour, charms, graves and all. For death and respawn bugs. The game's /kill only works on whoever sends it, and only for an operator.

MCP tool: `hurt`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--player` | string | no |  | Player name. Default is the only player on. |
| `--amount` | number | no |  | Half hearts, before armour. Left out, enough to kill. |
| `--source` | outOfWorld \| generic \| fall \| lava \| onFire \| drown \| starve \| magic \| wither \| cactus | no | `outOfWorld` | What did it. Creative players only take outOfWorld, the void, which nothing protects from. |

Returns: player, source, taken, healthBefore, health and dead. taken is false when something cancelled it, as the game does for 3 seconds after joining or respawning, except for fall and outOfWorld. A dead player's client opens the death screen, click-at --text Respawn leaves it.

```bash
marionette hurt --source fall --amount 5
```

### `chunk-load`

Hold chunks loaded with a Forge chunk ticket, so machines keep running on a server with nobody online. A dimension with no players and no tickets stops ticking entities and tile entities a minute after it empties, and one ticket keeps every loaded chunk in that dimension ticking. Tickets are saved with the world and come back after a restart, until released.

MCP tool: `chunk_load`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x inside the chunk to hold, with z. Default is where the player stands. |
| `--z` | integer | no |  | Block z, with x. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--radius` | integer | no | `0` | Also hold this many chunks out on every side. |
| `--release` | boolean | no | `false` | Let the chunks go instead. Without x and z, everything Marionette holds, in every dimension. |
| `--list` | boolean | no | `false` | Only list what Marionette holds. |

Give at most one of `release`, `list`.

Returns: dim, chunk (the centre chunk), forced and alreadyHeld, or released, and held: per dimension the tickets and chunks Marionette holds.

```bash
marionette chunk-load --x -1560 --z 350 --radius 1
```

### `chunk`

Look at one chunk on the server without loading it: whether it's loaded and what keeps it so. Unload it, send it to the client again, or note what loads it. For bugs that need a chunk to go away and come back.

MCP tool: `chunk`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x inside the chunk, with z. Default is where the player stands. |
| `--z` | integer | no |  | Block z, with x. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--unload` | boolean | no | `false` | Save and unload it the way the game does, then wait to see whether something loads it again. Refused with chunk_in_use while a player has it in view or a ticket holds it. |
| `--settle-ticks` | integer | no | `20` | With unload, how long to watch for it coming back. |
| `--timeout` | number | no | `45` | With unload, give up after this many seconds. A pack with Hodgepodge holds on to a chunk for 30 seconds after generating it, one that was saved before goes at once. |
| `--resend` | boolean | no | `false` | Send it to every player who has it in view, tile entities included, as if they had just come near. |
| `--follow` | boolean | no | `false` | Keep a log of each time it loads, with the code that asked for it, and unloads. |
| `--forget` | boolean | no | `false` | Stop following it. |

Give at most one of `unload`, `resend`, `follow`, `forget`.

Returns: loaded, populated, tiles, unloading, keptBy (players, tickets by mod, spawn) and log when it's followed. With unload: unloaded, loadedNow and log, where a load has the stack that asked for it. With resend: players and sent.

```bash
marionette chunk --x 3000 --z 3000 --unload
```

### `block`

Read a block and its tile entity from the server, and in a client compare it with what the client has.

MCP tool: `block`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--nbt` | boolean | no | `true` | Include tile entity NBT. |
| `--load` | boolean | no | `true` | Load the chunk if it isn't. With false, an unloaded one fails with not_loaded. |

Returns: block, meta, tile class, nbt, a gt summary when it's a GT machine and parts for a multipart, with ProjectRed wires and gates decoded: colour, signal or bundled channels, connections as directions, gate type, front and which inputs and outputs are on. In a client also client and sync, the NBT keys that differ between the two sides. A container's Items usually do, since a client is only sent those through an open screen.

```bash
marionette block --x 10 --y 4 --z 10
```

```json
{
  "ok": true,
  "result": {
    "x": 963,
    "y": 4,
    "z": -605,
    "dim": 0,
    "block": "minecraft:chest",
    "meta": 2,
    "tile": "net.minecraft.tileentity.TileEntityChest",
    "nbt": {"Items": [], "id": "Chest", "x": 963, "y": 4, "z": -605},
    "client": {
      "block": "minecraft:chest",
      "meta": 2,
      "tile": "net.minecraft.tileentity.TileEntityChest",
      "nbt": {"Items": [], "id": "Chest", "x": 963, "y": 4, "z": -605}
    },
    "sync": {"same": true, "differing": [], "onlyServer": [], "onlyClient": []}
  }
}
```

### `scan`

Count the blocks in a cube and list its tile entities. Doesn't load chunks.

MCP tool: `scan`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Centre x. Default is the player. |
| `--y` | integer | no |  | Centre y. |
| `--z` | integer | no |  | Centre z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--radius` | integer | no | `8` | Half the side of the cube. |
| `--limit` | integer | no | `60` | Most block types and most tile entities to list. |

Returns: counts by block@meta, tiles with positions, and how many columns were in unloaded chunks.

```bash
marionette scan --radius 16
```

```json
{
  "ok": true,
  "result": {
    "dim": 0,
    "distinct": 4,
    "counts": {
      "minecraft:dirt@0": 162,
      "minecraft:grass@0": 81,
      "minecraft:stone@0": 4,
      "minecraft:chest@2": 1
    },
    "tileCount": 1,
    "tiles": [{"x": 963, "y": 4, "z": -605, "tile": "net.minecraft.tileentity.TileEntityChest"}],
    "unloadedColumns": 0
  }
}
```

### `peek`

Read any field or call a getter on a live object by path. Replaces writing a one-off probe class.

MCP tool: `peek`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--load` | boolean | no | `true` | Load the chunk if it isn't. With false, an unloaded one fails with not_loaded. |
| `--path` | string | no |  | Dotted path such as mMetaTileEntity.mEfficiency, list[0] or getStackInSlot(1). Call arguments are numbers, true or false, null, "quoted text", enum names, fluid:amount or a quoted modid:name@meta{nbt}*count for an item, and a varargs method takes its extra arguments as they are, like openRecipeGui("id") or format("key", 5). For a method that wants a live object there are @player, @player:Name, @world, @world:dim, @tile:x:y:z, @tile:x:y:z:dim, @server, @class:full.Name and @root, each with a path after it if need be: canInteractWith(@player), get(@root.field) or @class:full.Name#FIELD. 5b, 5s and 5L are a byte, short and long for a map key. Empty shows the root. |
| `--root` | tile \| world \| server \| player \| mc \| screen \| class | no | `tile` | Where the path starts. |
| `--class` | string | no |  | For root class, the class whose static members to read. |
| `--side` | server \| client | no | `server` | Which thread and world to read. |
| `--depth` | integer | no | `1` | How many levels of object fields to expand. |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--player` | string | no |  | With root player on the server, which one. Default is you, or the only player on a server. |

Returns: value and its class. In the pack vanilla members have SRG names like field_71439_g, mod members keep theirs.

```bash
marionette peek --path mMetaTileEntity.mEfficiency
```

```json
{"ok": true, "result": {"path": "getSizeInventory()", "class": "java.lang.Integer", "value": 27}}
```

### `poke`

Set a field on a live object by path: flip a config flag, force a machine's state, change a constant a test depends on. The write half of peek.

MCP tool: `poke`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--path` | string | no |  | Dotted path to a field, array slot, list element or map value, such as mMetaTileEntity.mEfficiency or stacks[2]. |
| `--value` | string | no |  | New value as text: a number, true or false, a string, an enum constant's name, a fluid as name:amount (water:1000), an item as modid:name@meta{nbt}*count, or null. |
| `--undo` | boolean | no |  | Put everything poked on this side back to what it was before its first poke, newest first. |
| `--list` | boolean | no |  | List what --undo would put back. |
| `--root` | tile \| world \| server \| player \| mc \| screen \| class | no | `tile` | Where the path starts. |
| `--class` | string | no |  | For root class, the class whose static members to set. |
| `--side` | server \| client | no | `server` | Which thread and world to write on. |
| `--depth` | integer | no | `1` | How many levels of object fields to expand in before and after. |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--player` | string | no |  | With root player on the server, which one. Default is you, or the only player on a server. |

Give exactly one of `path`, `undo`, `list`.

Returns: owner, type, before and after. A warning for a static final field, whose users may have the old value compiled in. --list: pokes, each path and its value before. --undo: undone, and gone for owners that no longer exist.

```bash
marionette poke --root class --class com.example.Config --path debugRender --value true
```

### `fill`

Fill a box with a block, which 1.7.10 has no command for. Clears a test area or builds a floor or room in one go.

MCP tool: `fill`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | One corner's x. |
| `--y` | integer | yes |  | One corner's y. |
| `--z` | integer | yes |  | One corner's z. |
| `--x2` | integer | yes |  | The opposite corner's x. |
| `--y2` | integer | yes |  | The opposite corner's y. |
| `--z2` | integer | yes |  | The opposite corner's z. |
| `--block` | string | no | `minecraft:air` | Block as modid:name or modid:name@meta. air clears. |
| `--replace` | string | no |  | Only replace blocks whose id@meta matches this regex. |
| `--hollow` | boolean | no | `false` | Only the outer shell gets the block, the inside becomes air. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--update` | boolean | no | `false` | Then tell the blocks placed and their neighbours, as placing by hand does, so torches drop and redstone reacts. |

Returns: dim, block, meta, volume and changed. Neighbours aren't updated without update, so a torch stays up with its wall gone.

```bash
marionette fill --x 0 --y 4 --z 0 --x2 15 --y2 20 --z2 15
```

```json
{"ok": true, "result": {"dim": 0, "block": "minecraft:stone", "meta": 0, "volume": 4, "changed": 4}}
```

### `entities`

List the entities in a cube, and optionally remove them. scan only sees blocks.

MCP tool: `entities`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Centre x. Default is the player. |
| `--y` | integer | no |  | Centre y. |
| `--z` | integer | no |  | Centre z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--radius` | number | no | `16` | Half the side of the cube. |
| `--class` | string | no |  | Only entities whose class or registered name matches this regex. |
| `--nbt` | boolean | no | `false` | Include each entity's NBT. |
| `--kill` | boolean | no | `false` | Remove the matching entities, players excepted. |
| `--limit` | integer | no | `100` | Most entities to list. |

Returns: count, byClass and entities with id, class, type, name, position, health, the stack of a dropped item and nbt. killed with kill.

```bash
marionette entities --class EntityItem --kill
```

```json
{
  "ok": true,
  "result": {
    "dim": 0,
    "count": 1,
    "byClass": {"net.minecraft.entity.player.EntityPlayerMP": 1},
    "entities": [
      {
        "id": 1,
        "class": "net.minecraft.entity.player.EntityPlayerMP",
        "name": "Developer",
        "x": 960.5,
        "y": 4.0,
        "z": -604.5,
        "health": 20.0,
        "maxHealth": 20.0
      }
    ]
  }
}
```

### `tp`

Move a player anywhere, other dimensions included, with no portal or rocket. With only a dimension it goes to where a portal brings you there (the End's platform), else that world's spawn.

MCP tool: `tp`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | number | no |  | World x, with z. Default is the dimension's spawn. |
| `--y` | number | no |  | World y. Default is the highest spot with a floor and room to stand, under the roof in the nether. Fails with no_ground over the void rather than dropping the player. |
| `--z` | number | no |  | World z, with x. |
| `--dim` | integer | no |  | Dimension to go to. Default is where the player is. |
| `--yaw` | number | no |  | Yaw in degrees. |
| `--pitch` | number | no |  | Pitch in degrees. |
| `--player` | string | no |  | Player name. Default is you, or the only player on a server. |

Returns: player, from, dim, x, y, z, yaw and pitch. In a client it answers once the client is in the new world.

```bash
marionette tp --dim -1
```

```json
{
  "ok": true,
  "result": {
    "player": "Developer",
    "from": 0,
    "dim": 0,
    "x": 963.0,
    "y": 4.0,
    "z": -605.0,
    "yaw": -90.0,
    "pitch": 24.687,
    "clientDim": 0
  }
}
```

### `give`

Put an exact stack in an exact slot, NBT included, and optionally in the hand. /give only finds the first free slot.

MCP tool: `give`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--item` | string | yes |  | Item as modid:name or modid:name@meta, as items prints it. |
| `--count` | integer | no | `1` | Stack size. |
| `--nbt` | string | no |  | Tag as /give writes it, such as {display:{Name:"Test"}}. A byte array is [B;1,2,3]. |
| `--hotbar` | integer | no |  | Hotbar slot 0 to 8 to put it in, which also selects it. |
| `--slot` | integer | no |  | Inventory slot 0 to 35 to put it in, 0 to 8 being the hotbar. |
| `--player` | string | no |  | Player name. Default is you, or the only player on a server. |

Give at most one of `hotbar`, `slot`.

Returns: player, item, and slot and replaced when a slot was named, otherwise added and noRoomFor. With hotbar also held, whether the server has that slot selected, and clientKnows, whether the client has caught up with it (it waits up to 2s for that). A warning when they have a screen open.

```bash
marionette give --item gregtech:gt.metaitem.01@32600 --hotbar 0
```

```json
{
  "ok": true,
  "result": {
    "player": "Developer",
    "slot": 0,
    "item": {"id": "minecraft:chest", "meta": 0, "count": 1},
    "held": true,
    "clientKnows": true
  }
}
```

### `use-item`

Right-click a block face with an item as a fake player on the server. Places multiparts like ProjectRed wires and gates, and anything else with its own placement logic, with no player in the world.

MCP tool: `use_item`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--item` | string | yes |  | Item as modid:name or modid:name@meta, as items prints it. |
| `--x` | integer | yes |  | Clicked block x. |
| `--y` | integer | yes |  | Clicked block y. |
| `--z` | integer | yes |  | Clicked block z. |
| `--side` | down \| up \| north \| south \| west \| east | no | `up` | Face clicked. A wire on the floor is placed by clicking the up face of the block under it. |
| `--yaw` | number | no | `0` | Player yaw in degrees, for placement that follows the player's facing. 0 faces south. |
| `--pitch` | number | no | `0` | Player pitch in degrees. |
| `--sneak` | boolean | no | `false` | Sneak, so the clicked block isn't activated first. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Returns: used, consumed, the clicked block and placedAt, the block next to the clicked face, with block, meta and tile class.

```bash
marionette use-item --item ProjRed|Transmission:projectred.transmission.wire@9 --x 47 --y 95 --z 16 --dim 180
```

### `redstone`

Redstone power at a block as machines and conduits see it: what reaches it from each side and what it gives out. With a second corner, every powered block in the box.

MCP tool: `redstone`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x, or one corner. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--x2` | integer | no |  | Opposite corner x, to list every powered block in a box. |
| `--y2` | integer | no |  | Opposite corner y. |
| `--z2` | integer | no |  | Opposite corner z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Returns: For a block: powered, power (strongest input), strongPower, inputs per side with the block it comes from, and outputs per side. For a box: powered blocks with their power.

```bash
marionette redstone --x 28 --y 92 --z 11 --dim 180
```

### `inv`

List the slots of any tile entity's inventory, NBT included.

MCP tool: `inv`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--from` | integer | no |  | First slot to list. |
| `--to` | integer | no |  | Last slot to list. |
| `--all` | boolean | no | `false` | Include empty slots. |
| `--load` | boolean | no | `true` | Load the chunk if it isn't. With false, an unloaded one fails with not_loaded. |
| `--side` | down \| up \| north \| south \| west \| east | no |  | Also list the slots open from this side. |

Returns: tile, size, stackLimit, filled, and slots, each with slot and item (id, meta, count and nbt). sideSlots with --side.

```bash
marionette inv --x 28 --y 92 --z 9 --dim 180
```

```json
{
  "ok": true,
  "result": {
    "tile": "net.minecraft.tileentity.TileEntityChest",
    "size": 27,
    "stackLimit": 64,
    "filled": 1,
    "slots": [{"slot": 0, "item": {"id": "minecraft:diamond", "meta": 0, "count": 4}}]
  }
}
```

### `inv-set`

Put an exact stack, NBT included, in one slot of any tile entity's inventory, or empty it. Resets a machine between test runs without a player.

MCP tool: `inv_set`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--slot` | integer | yes |  | Slot number, as inv lists them. |
| `--item` | string | no |  | Item as modid:name or modid:name@meta. |
| `--count` | integer | no | `1` | Stack size. The inventory's own limit is not applied. |
| `--nbt` | string | no |  | Tag as /give writes it, such as {heat:0}. A byte array is [B;1,2,3]. |
| `--clear` | boolean | no |  | Empty the slot. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Give exactly one of `item`, `clear`.

Returns: slot, before and after.

```bash
marionette inv-set --x 28 --y 92 --z 9 --dim 180 --slot 0 --item gregtech:gt.540k_Space_Coolantcell --nbt {heat:0}
```

```json
{
  "ok": true,
  "result": {"slot": 0, "before": null, "after": {"id": "minecraft:diamond", "meta": 0, "count": 5}}
}
```

### `watch`

Record a value every server tick and write a line only when it changes, to read a race between machines tick by tick afterwards. Lines are: server tick, watch name, value. Keeps going through tick-warp's extra ticks.

MCP tool: `watch`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--path` | string | no |  | What to record, a peek path from the root, such as heat or getStackInSlot(4). Empty records the root itself. |
| `--power` | boolean | no | `false` | Record the redstone power at x y z instead of a path. |
| `--root` | tile \| world \| server \| player \| class | no | `tile` | Where the path starts, as in peek. |
| `--class` | string | no |  | For root class, the class whose static members to read. |
| `--x` | integer | no |  | Block x for root tile or power. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--name` | string | no |  | Name in the log and for --stop. Default w1, w2 and so on. Reusing a name replaces that watch. |
| `--depth` | integer | no | `0` | How deep to expand an object value, as in peek. |
| `--every` | integer | no | `1` | Only look every this many ticks. |
| `--file` | string | no | `marionette/watch.log` | Log file, relative to the game folder. |
| `--max-lines` | integer | no | `200000` | Stop writing after this many lines. |
| `--stop` | boolean | no | `false` | Stop the watch called --name, or every watch. |
| `--player` | string | no |  | With root player on the server, which one. Default is you, or the only player on a server. |

Returns: Adding: name, file and the first value. --stop: what stopped with its line counts. Neither path nor power: every running watch.

```bash
marionette watch --name heat --dim 180 --x 28 --y 92 --z 9 --path heat
```

### `record`

Write a CSV row for every server tick until stopped, for a long run or a graph where perf's few seconds are too short. Columns: tick, ms since the start, tickMs, heapMb, gcCount and gcMs since the last row, players, then one for each watch running when it starts and one for each --threads regex. A recording doesn't count as using the game, so for a long one use keep.

MCP tool: `record`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--start` | boolean | no | `false` | Start recording with the defaults. |
| `--file` | string | no |  | CSV file, relative to the game folder. Default is marionette/record.csv. Written over. |
| `--threads` | string | no |  | Comma separated regexes of thread names. Each gets a cpuMs column, the CPU time its threads used in that tick. On Windows that only moves in 15.6 ms steps, so add up a few seconds. |
| `--max-rows` | integer | no | `1000000` | Stop after this many ticks. |
| `--stop` | boolean | no | `false` | Stop recording. |

Give at most one of `start`, `stop`.

Returns: file, rows, watches, threads with how many match, and tickMs with mean, p50, p95, p99 and max so far. With no start, file or threads: the same for what's being recorded, and recording.

```bash
marionette record --start --threads "Server thread"
```

### `snapshot`

Save a box of blocks and tile entities to a file, to put back with restore. Without a name, lists the saved ones.

MCP tool: `snapshot`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | no |  | Snapshot name, letters, digits, dot, dash and underscore. |
| `--x` | integer | no |  | One corner's x. |
| `--y` | integer | no |  | One corner's y. |
| `--z` | integer | no |  | One corner's z. |
| `--x2` | integer | no |  | The opposite corner's x. |
| `--y2` | integer | no |  | The opposite corner's y. |
| `--z2` | integer | no |  | The opposite corner's z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Returns: name, file, dim, from, to, volume, blocks (not air), tiles and bytes. Without a name: dir and snapshots.

```bash
marionette snapshot --name gates --dim 180 --x 26 --y 90 --z 3 --x2 48 --y2 101 --z2 20
```

### `restore`

Put a snapshot back: every block, its meta and its tile entity, multipart tiles included. Blocks that hang off a neighbour are placed again until they stay, without dropping items. Neighbours are updated at the end and again two ticks later, once tile entities have set themselves up, and the reply waits for that. Entities are not touched.

MCP tool: `restore`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | yes |  | Snapshot name. |
| `--x` | integer | no |  | Put it here instead, lowest corner x. |
| `--y` | integer | no |  | Lowest corner y. |
| `--z` | integer | no |  | Lowest corner z. |
| `--dim` | integer | no |  | Dimension. Default is the one it was saved in. |

Returns: name, dim, from, to, blocksChanged, tilesRestored, and tilesFailed, missingBlocks or blocksThatWouldNotStay when something couldn't go back.

```bash
marionette restore --name gates
```

### `items`

Find items by display name or registry id, including every GT meta item.

MCP tool: `items`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--search` | string | no |  | Regex on the display name, case insensitive. |
| `--id` | string | no |  | Regex on the registry name. |
| `--limit` | integer | no | `30` | Most items to return. |
| `--offset` | integer | no | `0` | Skip this many matches first, for paging through a long list. |

Give at most one of `search`, `id`.

Returns: matched (every match, before offset and limit) and items with key (id@meta, which is what recipes matches on), id, meta and name.

```bash
marionette items --search "Electric Piston"
```

### `recipes`

Look recipes up in the live game and return them directly.

MCP tool: `recipes`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--output` | string | no |  | Regex on the outputs, matched against id@meta and fluid names. |
| `--input` | string | no |  | Regex on the inputs. |
| `--map` | string | no |  | Regex on the GT recipe map name. |
| `--source` | fast \| all \| vanilla \| furnace \| gt \| nei | no | `fast` | Which recipes. fast is everything except NEI's handlers. |
| `--limit` | integer | no | `30` | Most recipes to return. |

Returns: recipes, matched (the total before limit) and problems.

```bash
marionette recipes --output gt.metaitem.01@32642
```

### `oc-analyze`

What an OpenComputers geolyzer's analyze() reports for a block, without building a computer. Fires the same event the geolyzer does, so every mod's handler adds its fields.

MCP tool: `oc_analyze`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Returns: cancelled and data, the table a Lua script would get.

```bash
marionette oc-analyze --x 10 --y 4 --z 10
```

### `oc-call`

Call a callback on the component OpenComputers gives a computer for a block face, such as getSensorInformation on a GT machine. It runs as for a computer that is on no network, so one that needs its neighbours on it won't work.

MCP tool: `oc_call`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--side` | down \| up \| north \| south \| west \| east | no | `up` | Face the computer touches. |
| `--method` | string | yes |  | Callback name. |
| `--args` | string | no |  | What to pass it, a JSON list. Objects and lists in it become tables. |

Returns: environment (the class that answered), result as a script would see it, signals it sent the computer, and the callbacks the block has. Fails with callback_error and what it threw.

```bash
marionette oc-call --x 10 --y 4 --z 10 --method getSensorInformation
marionette oc-call --x 10 --y 4 --z 10 --method getStackInSlot --args '[1]'
```

### `oc-run`

Run a Lua script on a real OpenComputers computer in the world and get back what it printed and returned. Point it at an empty spot next to a cable or adapter and it puts a creative computer with OpenOS there, or at a computer you already have. The script has everything OpenOS has, require and all.

MCP tool: `oc_run`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x of the computer case, or of an empty spot for one. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--code` | string | no |  | The script itself. |
| `--file` | string | no |  | The script, from this file. |
| `--args` | string | no |  | What the script gets as ..., a JSON list. Objects and lists in it become tables. |
| `--parts` | string | no |  | More parts to put in first, comma separated, by OpenComputers' own names: redstoneCard1, internetCard, dataCard3. A computer it builds already has the best CPU, memory and graphics card. |
| `--bare` | boolean | no | `false` | Don't start OpenOS. The script then has only component, computer and unicode, as one on an EEPROM does, and starts at once. |
| `--restart` | boolean | no | `false` | Run it on a computer that's on, which ends whatever that was doing. |
| `--timeout` | number | no | `60` | Give up after this many seconds, OpenOS starting included. |

Give exactly one of `code`, `file`.

Returns: built (whether it put the computer there, which stays, switched off), seconds, components (what kinds the script could reach), output (the lines it printed), screens (what the screens it has showed at the end, as oc-screen gives them) and result, the values it returned. The computer's own EEPROM is put back after, and OpenOS taken out again if it had to be lent. Fails with script_error and the Lua traceback, crashed when the computer itself went down, no_start, or timeout, all with the output so far.

```bash
marionette oc-run --x 10 --y 4 --z 10 --code 'return require("component").gt_machine.getName()'
marionette oc-run --x 10 --y 4 --z 10 --file monitor.lua --args '["once"]'
```

### `oc-screen`

Read the text on an OpenComputers screen, and type on its keyboard or touch it, from anywhere and without opening it. Any block of a bigger screen will do.

MCP tool: `oc_screen`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | yes |  | Block x of the screen. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--type` | string | no |  | Type this first, a key at a time. A new line is Enter. Needs a keyboard next to it. |
| `--paste` | string | no |  | Paste this, all at once. For long text, which is a tick a letter typed. Not every program takes a paste. |
| `--touch` | string | no |  | Touch it first, a column and a row from 1, such as "12,5". |

Returns: width, height, on, and lines, without the empty ones at the bottom. After type, paste or touch it waits until the text has stood still for half a second, 10 seconds at most.

```bash
marionette oc-screen --x 10 --y 5 --z 10
marionette oc-screen --x 10 --y 5 --z 10 --type $'ls\n'
```

## GregTech

### `gt-machine`

Everything about a GT machine: scanner text, power, progress, why it isn't running, and for a multiblock its structure errors and hatches.

MCP tool: `gt_machine`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--check` | boolean | no | `false` | Force a structure check first. |

Returns: class, name, power and progress, scanner lines, and for a multiblock formed, structureErrors, checkRecipeResult, efficiency, maintenance and hatches with their contents. frozen when a server with nobody on has stopped ticking it, see chunk-load.

```bash
marionette gt-machine --check
```

### `gt-build`

Build a GT multiblock's casings around its controller through StructureLib, the same as a creative hologram projector.

MCP tool: `gt_build`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--size` | integer | no | `1` | Stack size given to the projector, which sets tier or length on most machines. |

Returns: formed and structureErrors after a forced check. Hatches are not placed, use gt-place for those.

```bash
marionette gt-build
```

### `gt-place`

Place a GT machine or hatch at a position through the item's own placement code, replacing what's there.

MCP tool: `gt_place`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--id` | integer | yes |  | MetaTileEntity id, the meta of gregtech:gt.blockmachines. |
| `--x` | integer | yes |  | Block x. |
| `--y` | integer | yes |  | Block y. |
| `--z` | integer | yes |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--facing` | integer | no |  | Front facing, 0 down, 1 up, 2 north, 3 south, 4 west, 5 east. |

Returns: placed, the block and the machine's class and name.

```bash
marionette gt-place --id 301 --x 10 --y 4 --z 10 --facing 2
```

### `gt-feed`

Give a GT machine power, items, fluid or maintenance, and optionally wait for a recipe to run. Items and fluid go in the way a conveyor or pipe would, so the machine can refuse them.

MCP tool: `gt_feed`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--power` | boolean | no | `false` | Fill its energy buffer, or the energy hatches on a multiblock. |
| `--item` | string | no |  | Item to put in, modid:name or modid:name@meta, as items prints it. |
| `--count` | integer | no | `1` | How many of the item. |
| `--fluid` | string | no |  | Fluid name to pump in. |
| `--amount` | integer | no | `1000` | Millibuckets of the fluid. |
| `--fix` | boolean | no | `false` | Clear every maintenance problem on a multiblock. |
| `--enable` | boolean | no | `false` | Switch it on, as a soft mallet would. A machine that shut down on power loss stays off until then. run does this too. |
| `--run` | boolean | no | `false` | Switch it on, keep it powered and wait for one recipe to start and finish. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: What went in (item inserted, fluid filled, power), inventory, the same machine view as gt-machine, and with run: started, finished, recipeTicks and ticksWaited.

```bash
marionette gt-feed --x 10 --y 4 --z 10 --item minecraft:cobblestone --run
```

### `gt-ores`

Place GregTech ores the way world gen does, so they count as natural and an ore drilling plant or miner takes them. One block, or a box with x2, y2 and z2.

MCP tool: `gt_ores`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--material` | string | yes |  | Ore material by internal name, such as Copper or BandedIron. GT's own come first, bw: or gtpp: in front picks a bartworks or GT++ one. |
| `--small` | boolean | no | `false` | Small ores instead. |
| `--stone` | string | no | `Stone` | Stone type for blocks that aren't a stone already, air included, such as Stone, Netherrack or Endstone. Where there is stone, the ore takes on that stone like world gen does. |
| `--x` | integer | no |  | Block x. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--x2` | integer | no |  | Opposite corner x, for a box. |
| `--y2` | integer | no |  | Opposite corner y. |
| `--z2` | integer | no |  | Opposite corner z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |

Returns: material, small, placed, skipped, the block and meta at x, y, z, and natural, isSmall and stone as GT reads that ore back.

```bash
marionette gt-ores --material Copper --x 0 --y 10 --z 0 --x2 15 --y2 20 --z2 15
```

## AE2

### `ae-network`

An ME network from any block on it, without opening a terminal: machines, power, what's stored, patterns and crafting CPUs with what each job still waits for. Can put items in and take them out too.

MCP tool: `ae_network`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x of anything on the network. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--side` | down \| up \| north \| south \| west \| east | no |  | The part on this side of a cable, when it's on another network than the cable. |
| `--filter` | string | no |  | Only list stored things and patterns whose id@meta matches this regex. |
| `--limit` | integer | no | `20` | The most to list of each. |
| `--insert` | string | no |  | First put count of this item in, modid:name@meta, as a machine on it would. |
| `--extract` | string | no |  | First take count of this item out. It's gone, not handed to anybody. |
| `--count` | integer | no | `1` | How many to insert or extract. |

Give at most one of `insert`, `extract`.

Returns: nodes, machines by class with how many are active, booting, controller, power, items and fluids (types and stored), patterns (count and list with in and out) and cpus. A busy CPU has making, remaining, active (what it waits for from machines), pending (what it hasn't sent out yet) and storage. inserted or extracted says how many went.

```bash
marionette ae-network --x 10 --y 4 --z 10 --filter iron
```

### `ae-pattern`

Encode a pattern and put it in an ME interface, with no pattern terminal and no blank patterns.

MCP tool: `ae_pattern`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x of anything on the network. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--side` | down \| up \| north \| south \| west \| east | no |  | The part on this side of a cable, when it's on another network than the cable. |
| `--in` | string | no |  | What goes in, comma separated as modid:name@meta*count. With crafting the grid row by row, - for an empty slot. |
| `--out` | string | no |  | What comes out, the same way. The main output first. |
| `--crafting` | boolean | no | `false` | A crafting table recipe for a molecular assembler, not a processing one. |
| `--substitute` | boolean | no | `false` | Allow ore dictionary substitutes. |
| `--clear` | boolean | no | `false` | Take every pattern out of the interface instead. |

Returns: slot, in and out as AE2 read them. Fails with bad_pattern when no recipe matches, and full when there is no free slot. cleared with clear.

```bash
marionette ae-pattern --x 10 --y 4 --z 10 --in minecraft:log --out minecraft:planks*4 --crafting
```

### `ae-craft`

Order something from an ME network's autocrafting, as a terminal would, and optionally wait for it.

MCP tool: `ae_craft`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--x` | integer | no |  | Block x of anything on the network. Default is what the crosshair is on. |
| `--y` | integer | no |  | Block y. |
| `--z` | integer | no |  | Block z. |
| `--dim` | integer | no |  | Dimension. Default is the player's, or the overworld for a command sent straight to a server. |
| `--side` | down \| up \| north \| south \| west \| east | no |  | The part on this side of a cable, when it's on another network than the cable. |
| `--item` | string | yes |  | What to craft, modid:name@meta. Some pattern on the network has to make it. |
| `--count` | integer | no | `1` | How many. |
| `--cpu` | string | no |  | The name of the crafting CPU to use. Default is whichever AE2 picks. |
| `--plan` | boolean | no | `false` | Only work the plan out, don't start it. |
| `--wait` | boolean | no | `false` | Wait until it's done. |
| `--timeout` | number | no | `60` | Give up waiting after this many seconds. The job goes on. |

Returns: making, bytes, plan (each item with fromStorage and toCraft), then enough with plan, or started, done and ms. Fails with no_pattern, missing_items, no_cpu, cancelled, cpu_gone, or timeout with the busy cpus and what they wait for.

```bash
marionette ae-craft --x 10 --y 4 --z 10 --item minecraft:piston --count 16 --wait
```

## Quests

### `quests`

List the BetterQuesting quest lines, or find quests by name, text or quest line in the live quest database.

MCP tool: `quests`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--search` | string | no |  | Regex on the quest name, formatting codes stripped, case insensitive. |
| `--text` | string | no |  | Regex on the name or the description, case insensitive. |
| `--line` | string | no |  | Only quests in this quest line, by id or a regex on its name. |
| `--limit` | integer | no | `100` | Most quests to return. |
| `--offset` | integer | no | `0` | Skip this many matches first, for paging. |

Returns: Without search, text or line: lines (id, name, quests) and the quest total. Otherwise matched and quests with id, name, lines, main and how many tasks, rewards and prerequisites it has, plus x, y and size when line is given.

```bash
marionette quests --search "Baked Potatoes"
```

### `quest`

Show one quest the way the quest book holds it: name, description, icon, properties, prerequisites, tasks, rewards and where it sits in each quest line.

MCP tool: `quest`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--quest` | string | yes |  | Quest id as Copy Quest ID gives it (the == is optional), an old number id, or the exact name. |
| `--json` | boolean | no | `false` | Also return the quest as its DefaultQuests file has it, typed keys and all. |
| `--out` | string | no |  | Write the quest in its DefaultQuests file form to this path, to edit and give back with quest-edit --from. |

Returns: id, name, desc, icon, props, prerequisites (id, name, type), tasks and rewards (index, type, items and their other settings), lines (id, name, x, y, size) and file, where quest-save writes it.

```bash
marionette quest --quest AAAAAAAAAAAAAAAAAAABug==
```

### `quest-edit`

Change a quest through the same server path the in-game editor uses, so quest-save writes it exactly as /bq_admin default save would after an edit in the GUI.

MCP tool: `quest_edit`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--quest` | string | yes |  | Quest id as Copy Quest ID gives it (the == is optional), an old number id, or the exact name. |
| `--name` | string | no |  | New name, with section sign formatting codes if it has colours. |
| `--desc` | string | no |  | New description. \n in it becomes a new line. |
| `--desc-file` | string | no |  | Read the new description from this UTF-8 file instead. |
| `--icon` | string | no |  | Icon item, modid:name@meta as items prints it. |
| `--props` | string | no |  | JSON object of quest properties to set, such as {"isMain":true,"visibility":"ALWAYS"}. A property keeps the type it already has. |
| `--prereq-add` | string | no |  | Quests to add as prerequisites, ids or exact names, comma separated. |
| `--prereq-type` | normal \| implicit \| hidden | no |  | How prereq-add's lines show. |
| `--prereq-remove` | string | no |  | Prerequisites to take out, comma separated. |
| `--task-add` | string | no |  | Add a task of this type, such as bq_standard:retrieval. |
| `--task-items` | string | no |  | The added task's items, comma separated: modid:name@meta*count, ore:name*count, and {nbt} after the meta for a tag. @* is any meta. |
| `--task-remove` | string | no |  | Task indexes to take out, comma separated, as quest lists them. |
| `--reward-add` | string | no |  | Add a reward of this type, such as bq_standard:item or bq_standard:choice. |
| `--reward-items` | string | no |  | The added reward's items, written like task-items. |
| `--reward-remove` | string | no |  | Reward indexes to take out, comma separated. |
| `--patch` | string | no |  | JSON merged into the quest's file form, keys with or without their :type suffix. null takes a key out and a list is patched by index, such as {"tasks":{"0":{"consume":1}}}. |
| `--from` | string | no |  | Replace the whole quest with this file, in the DefaultQuests form quest --out writes. |
| `--dry-run` | boolean | no | `false` | Say what would change and change nothing. |
| `--save` | boolean | no | `false` | Run quest-save afterwards. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: id, name, changes (path, before, after, in the file form) and file. With save, the quest-save reply as saved.

```bash
marionette quest-edit --quest "Baked Potatoes" --props {"isMain":true} --save
```

### `quest-create`

Make a new quest like the designer's New Quest tool: a blank quest (or a copy of one) placed in a quest line, then any of quest-edit's changes on top.

MCP tool: `quest_create`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | yes |  | Name of the new quest. |
| `--desc` | string | no |  | New description. \n in it becomes a new line. |
| `--desc-file` | string | no |  | Read the new description from this UTF-8 file instead. |
| `--icon` | string | no |  | Icon item, modid:name@meta as items prints it. |
| `--props` | string | no |  | JSON object of quest properties to set, such as {"isMain":true,"visibility":"ALWAYS"}. A property keeps the type it already has. |
| `--prereq-add` | string | no |  | Quests to add as prerequisites, ids or exact names, comma separated. |
| `--prereq-type` | normal \| implicit \| hidden | no |  | How prereq-add's lines show. |
| `--prereq-remove` | string | no |  | Prerequisites to take out, comma separated. |
| `--task-add` | string | no |  | Add a task of this type, such as bq_standard:retrieval. |
| `--task-items` | string | no |  | The added task's items, comma separated: modid:name@meta*count, ore:name*count, and {nbt} after the meta for a tag. @* is any meta. |
| `--task-remove` | string | no |  | Task indexes to take out, comma separated, as quest lists them. |
| `--reward-add` | string | no |  | Add a reward of this type, such as bq_standard:item or bq_standard:choice. |
| `--reward-items` | string | no |  | The added reward's items, written like task-items. |
| `--reward-remove` | string | no |  | Reward indexes to take out, comma separated. |
| `--patch` | string | no |  | JSON merged into the quest's file form, keys with or without their :type suffix. null takes a key out and a list is patched by index, such as {"tasks":{"0":{"consume":1}}}. |
| `--line` | string | no |  | Quest line to place it in, by id or a regex on its name. |
| `--x` | integer | no | `0` | Its x in the line. |
| `--y` | integer | no | `0` | Its y in the line. |
| `--size` | integer | no | `24` | Its icon size in the line. |
| `--copy-of` | string | no |  | Start from a copy of this quest instead of a blank one. |
| `--save` | boolean | no | `false` | Run quest-save afterwards. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: id, name, line, changes on top of the blank quest and file. With save, the quest-save reply.

```bash
marionette quest-create --name "New Quest" --line "So, It Begins" --x 48 --y 96 --task-add bq_standard:retrieval --task-items minecraft:potato
```

### `quest-delete`

Delete a quest the way the editor does, which also takes it out of every quest line and every other quest's prerequisites.

MCP tool: `quest_delete`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--quest` | string | yes |  | Quest id as Copy Quest ID gives it (the == is optional), an old number id, or the exact name. |
| `--save` | boolean | no | `false` | Run quest-save afterwards. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: id, name and the lines it was in. With save, the quest-save reply.

```bash
marionette quest-delete --quest AAAAAAAAAAAAAAAAAAABug==
```

### `quest-line`

Show a quest line or change it like the designer and line editor do: place, move or take out a quest, rename the line, move it in the list, or make a new one.

MCP tool: `quest_line`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--line` | string | no |  | Quest line id, or a regex on its name. |
| `--create` | boolean | no | `false` | Make a new quest line called --name at the end of the list. |
| `--quest` | string | no |  | Quest to place, move or take out of the line. |
| `--x` | integer | no |  | Where to put the quest. |
| `--y` | integer | no |  | Where to put the quest. |
| `--size` | integer | no |  | The quest's icon size. Default 24 for a quest new to the line, else what it has. |
| `--remove` | boolean | no | `false` | Take --quest out of this line. The quest itself stays. |
| `--name` | string | no |  | New name for the line. |
| `--desc` | string | no |  | New description for the line. \n becomes a new line. |
| `--icon` | string | no |  | New icon item for the line, modid:name@meta. |
| `--order` | integer | no |  | Move the line to this place in the list, 0 is the top. |
| `--save` | boolean | no | `false` | Run quest-save afterwards. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: id, name, desc, icon, order and quests (id, name, x, y, size), plus changes when something changed. With save, the quest-save reply.

```bash
marionette quest-line --line "So, It Begins" --quest "Baked Potatoes" --x 120 --y 48
```

### `quest-save`

Write the quest database out with BetterQuesting's own /bq_admin default save and wait until every file is on disk. Optionally mirror the result into a modpack checkout.

MCP tool: `quest_save`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--to` | string | no |  | Then replace this DefaultQuests folder with the result, such as a modpack checkout's config/betterquesting/DefaultQuests. It has to hold a quest database already, or be empty. |
| `--lang` | boolean | no | `false` | Also export template.lang like /bq_admin default exportlang. It stays in the game folder, to never copies it. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: dir, quests, lines, files and seconds, langFile with lang, and with to: target, added, removed, changed and the first changed files.

```bash
marionette quest-save --to C:/code/GT-New-Horizons-Modpack/config/betterquesting/DefaultQuests
```

### `quest-load`

Load the quest database from DefaultQuests like /bq_admin default load, after copying another DefaultQuests folder over it when from is given. Player progress stays.

MCP tool: `quest_load`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--from` | string | no |  | DefaultQuests folder to copy in first, such as a modpack checkout's. |
| `--edit-mode` | boolean | no |  | Also switch the quest book's edit mode on or off, like /bq_admin edit. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: dir, quests, lines and editMode.

```bash
marionette quest-load --from C:/code/GT-New-Horizons-Modpack/config/betterquesting/DefaultQuests --edit-mode true
```

## Code

### `mods`

List the loaded mods with versions and jars.

MCP tool: `mods`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--filter` | string | no |  | Only mods whose id or name matches this regex. |

Returns: count and mods with modid, name, version and jar.

```bash
marionette mods --filter gregtech
```

```json
{
  "ok": true,
  "result": {
    "count": 1,
    "mods": [
      {
        "modid": "marionettenh",
        "name": "MarionetteNH",
        "version": "0a2e115",
        "jar": "marionettenh-0a2e115-dev.jar"
      }
    ]
  }
}
```

### `class-info`

Show a class as it really is at runtime, mixins included, and which jar it came from. Replaces javap on pack jars.

MCP tool: `class_info`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--name` | string | yes |  | Fully qualified class name. |
| `--member` | string | no |  | Only members whose name matches this regex. |
| `--inherited` | boolean | no | `false` | Include members from superclasses. |
| `--limit` | integer | no | `300` | Most members to return. |

Returns: jar, superclass chain, interfaces, fields and methods.

```bash
marionette class-info --name gregtech.api.util.GTRecipe --member ^m
```

### `link-scan`

Check before a launch that the jars in mods/ still link: the classes, fields and methods one mod uses from another that the other jar doesn't have. Catches a NoSuchFieldError from a branch build that's newer or older than the pack in seconds instead of a failed launch. --inject runs ByteSearch, which sees broken mixins, reflection and changed modifiers too and says where each is used. Without it only the pack itself is checked, by a simpler built-in scan that skips integrations with absent mods and a jar's own leftovers.

MCP tool: `link_scan`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--inject` | string | no |  | Jars, comma separated, to check as if launch had injected them. Each takes the place of the pack jars sharing its modid or file name stem, as in runFullPackClient. Only what breaks compared with those is listed, so a pack already holding the same build comes back clean. |
| `--all` | boolean | no | `false` | With --inject, also list problems the pack already had. Built-in scan only. |
| `--from` | string | no |  | Only references made by jars whose file name matches this regex. |
| `--to` | string | no |  | Only references to classes whose name matches this regex, such as ^gregtech\. |
| `--libs` | string | no |  | Extra jars or folders, comma separated, to read parent classes from. The game folder's own jars, libraries/ and Forge from the Gradle cache are always used. |
| `--limit` | integer | no | `200` | Most references to list. The count covers them all. |

Returns: missing, the count, and byJar, each referring jar with what it can't link. engine says which check ran. ByteSearch gives its finding code, the member and where it's used, as in MISSING_METHOD a.Api.call()V @ User:12, with warnings counting the less certain ones. It needs Java 17 or newer, Gradle's will do, and is downloaded once. Without either, or for a mod the pack doesn't have, the built-in scan runs and note says why. That one gives the jar that should have the member, and unresolved counts what it couldn't decide.

```bash
marionette --dir run/fullpack/Client link-scan --inject ../GT5-Unofficial/build/libs/gregtech-5.09.55.38.jar
```

### `run`

Run Java of your own inside the game. For whatever no other command does: read or change anything, test something in a loop, time a piece of code. It's compiled against the classes the running game has, mixins included, with the names GTNH's sources use, on a pack as well. The same script again starts at once.

MCP tool: `run`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--code` | string | no |  | An expression whose value to return, or statements that may return one. The common vanilla and Forge packages are imported, start with imports of your own for others. |
| `--file` | string | no |  | A .java file with a class of the same name that extends com.gtnewhorizons.marionettenh.common.script.Script. A bare name is looked for in the current folder's marionette folder, then among Marionette's own scripts. MachineCost lists which machines take the most time. Settle runs ticks until they stop getting faster. |
| `--args` | string | no |  | What the script reads with arg(), such as "dim=180 top=5". |
| `--thread` | server \| client \| own | no | `server` | Where it runs. server and client are the game's own threads, which wait for it, so nothing changes meanwhile unless the script calls runTicks. own lets the game run, for scripts that wait for ticks or frames and touch the game through onServer and onClient. |
| `--timeout` | number | no | `60` | Give up after this many seconds. It can't stop a loop that never calls checkTime, which hangs the thread it runs on. |
| `--key` | string | no |  | Which compiled script to run. The CLI fills it in by itself. |

Give exactly one of `code`, `file`.

Returns: value (what the script returned), printed, checks, samples (from time and sample: median, mean, min, p95, max), ms, and compileSeconds when it had to be compiled. Fails with compile_failed and the errors by line, script_failed and the trace, or check_failed.

```bash
cat > Count.java <<'E'
import com.gtnewhorizons.marionettenh.common.script.Script;
public class Count extends Script {
    public Object run() {
        return world(0).loadedTileEntityList.size();
    }
}
E
marionette run --file Count.java
marionette run --code 'world(0).loadedTileEntityList.size()'
marionette run --file MachineCost --args 'dim=0 top=5'
```

```json
{"ok": true, "result": {"value": 1, "ms": 0.04, "compileSeconds": 0.34}}
```

### `side-check`

Find code that can run on a dedicated server but uses something client only. A server strips every @SideOnly(CLIENT) method and field as a class loads and won't load a @SideOnly(CLIENT) class, so that line throws NoSuchMethodError, NoSuchFieldError or NoClassDefFoundError the first time it runs there. Singleplayer strips nothing, so no singleplayer test catches it. Reads the mod's bytecode offline, no game needed. Code counts as client only, and isn't checked, when the method, its class or a class it's nested in is @SideOnly(CLIENT), it's a lambda, local class or other synthetic code only used from such code, or (unless --strict) its class extends a client only class or Forge's client API, it's the @SidedProxy client class, it overrides a @SideOnly(CLIENT) method, it takes a client only type, or its class is only ever used from client only code. Code that only runs on the client by convention (a tooltip helper, GT's getTexture) still shows up, see --assume. With --diff, calls from a changed method into the mod's own methods are followed three deep, so a helper doing it shows up with via.

MCP tool: `side_check`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--from` | string | no |  | Jars or class folders to check, comma separated. Default is the project's newest -dev jar in build/libs or its build/classes, whichever was built last. |
| `--project` | string | no |  | The mod's repo, for its build, its Gradle classpath and --diff. Default is the current folder. |
| `--classpath` | string | no |  | More jars or class folders, comma separated, to read @SideOnly from. They come first, then Minecraft and Forge (build/classes/java/patchedMc, or ForgeGradle's forgeBin jar), then the project's Gradle classpath. |
| `--gradle` | boolean | no | `true` | Ask Gradle for the project's compile and runtime classpath, so other mods' @SideOnly count too. Cached in build/marionette until a build file changes. |
| `--side` | client \| server | no | `client` | client finds client only things used from code that can run on a server. server is the reverse, @SideOnly(SERVER) things used from code that can run on a client. |
| `--diff` | string | no |  | Only methods changed since this git ref, working tree and untracked files included. origin/master... compares the merge base with HEAD, for a review. |
| `--class` | string | no |  | Only check classes whose name matches this regex. |
| `--assume` | string | no |  | Also count methods whose Class.method name matches this regex as client only (server only with --side server), for code that only runs there by convention, such as \.getTexture$. |
| `--strict` | boolean | no | `false` | Only count code as client only through @SideOnly on it or what it's nested in, and lambdas and local classes used from such code. None of the rules marked unless --strict above. |
| `--limit` | integer | no | `200` | Most findings to list. count covers them all. |

Returns: count and findings, each with class, method, line, source, kind (method, field or class), target (what it uses), why that is client only and, for a helper's use with --diff, via (the calls that get there). targets counts uses per target, most first. clientOnlyMethods says how many methods were skipped as client only and why, checked how many were checked. Also input, classpath (where @SideOnly came from), classes, methods (with --diff, the changed ones), diff and seconds.

```bash
marionette side-check --diff origin/master...
```

### `hotswap`

Swap rebuilt classes into the running game, so a code change doesn't cost a relaunch. They go through the same transformers a normal load does, and changed mixins are reloaded and their targets rebuilt. Method bodies, plus new private static methods and lambdas on Java 8. A new field or other new method still needs a relaunch. Classes only, not lang files or textures.

MCP tool: `hotswap`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--from` | string | no |  | Where the rebuilt classes are, comma separated: a jar, a classes folder, or a build/libs folder (newest jar of the right kind). Default is the class folders the game runs from, or in a Java 17+ dev run the project's build/classes/<language>/main, so a dev run after gradlew classes needs none. |
| `--class` | string | no |  | Only classes whose name matches this regex. |
| `--dry-run` | boolean | no | `false` | Say what would be swapped and change nothing. |
| `--build` | boolean | no | `false` | Build first, with the task that fits the game it talks to: gradlew classes for a dev run, gradlew reobfJar and its build/libs for a pack. Fails with the compiler's errors when the build breaks. |
| `--project` | string | no |  | With build, the folder with gradlew in it. Default is the current folder. |

Returns: sources, scanned, changed, redefined, loadedToSwap (changed classes that weren't loaded yet), added (new classes), notLoadedYet, notLoadable (the other side's classes), mixins (changed, reloaded, targetsRedefined) and failed with the JVM's reason for each class it refused. staticInitChanged lists swapped classes whose static initialiser or constants changed, which need a relaunch to take effect. Don't time anything after a swap: on Java 8 Thread.getStackTrace stays several times slower until a relaunch. With build, build (task and seconds).

```bash
marionette hotswap --build
```

### `sqlite`

Run a query on a SQLite file in the game folder, read only, with the SQLite driver a mod already brought (Tempora and the like).

MCP tool: `sqlite`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--file` | string | yes |  | Database file, relative to the game folder. |
| `--query` | string | yes |  | SQL to run. The file is opened read only, so writes fail. |
| `--limit` | integer | no | `200` | Most rows to return. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: columns, rows (each a list in column order), count, truncated and the driver it used.

```bash
marionette sqlite --file World/logs.db --query "select name from sqlite_master"
```

### `hold`

Stop the next thread that gets to a method and keep it there for a few seconds while the rest of the game runs, so a race between two threads happens every time instead of once in a hundred. Set it, do what leads there, wait for it with --timeout, do what the other thread should do meanwhile, then let go with --release. Needs a game started with launch --replay --debugger. It changes no code.

MCP tool: `hold`

Answered on the socket thread, it never touches game state.

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--class` | string | no |  | The class with the method, by its full name. An inner class has a $ in it. |
| `--method` | string | no |  | Stop where this method starts. <init> is a constructor. With several of the name, any of them. In a full pack vanilla's have SRG names. |
| `--line` | integer | no |  | Stop at this line of the source instead, in the method if one is given. |
| `--thread` | string | no |  | Only a thread whose name matches this regex, such as "Server thread". |
| `--skip` | integer | no | `0` | Let this many go by first. |
| `--for` | number | no | `10` | Let the thread go by itself after this many seconds, 300 at most. |
| `--timeout` | number | no |  | Wait up to this many seconds for a thread to be held. Left out, the reply comes at once. |
| `--release` | boolean | no | `false` | Let every held thread go on, and drop the holds nothing got to. |
| `--port` | integer | no |  | The JVM's debugger port. The CLI finds it by itself. |

Returns: holds, the one just set or without class the last 20: id, at, state (waiting, held, released or dropped), and once a thread got there thread, heldMs and its stack. Each holds one thread, once. A command that needs the held thread gets no answer until it goes on, threads and hold itself always do. Fails with needs_debugger, debugger_busy when an IDE is attached, not_found, or timeout.

```bash
marionette hold --class net.minecraft.network.NetworkManager --method channelRead0 --thread Netty
marionette hold --timeout 5
marionette hold --release
```

## Profile

### `perf`

Measure the running game for a few seconds: frame times, server tick times, GC, allocation and what's loaded.

MCP tool: `perf`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--seconds` | number | no | `5` | How long to measure. |

Returns: frames with fps and percentile ms, server mspt and tps over the ticks meanwhile (the last 100 at most), gc, allocation rate, heap, and the top entity and tile entity classes.

```bash
marionette perf --seconds 10
```

```json
{
  "ok": true,
  "result": {
    "seconds": 1.008,
    "frames": {
      "count": 121,
      "perSecond": 119.997,
      "avgMs": 8.326,
      "p50Ms": 8.393,
      "p95Ms": 9.43,
      "p99Ms": 9.947,
      "maxMs": 10.111
    },
    "server": {"ticksSampled": 20, "msptAvg": 0.556, "msptMax": 0.641, "tps": 20.0},
    "gc": {"collections": 0, "ms": 0},
    "mainThreadAllocMBPerSecond": 5.113,
    "heap": {"usedMB": 406, "maxMB": 5461},
    "entities": {"total": 1, "top": {"net.minecraft.client.entity.EntityClientPlayerMP": 1}},
    "tileEntities": {"total": 1, "top": {"net.minecraft.tileentity.TileEntityChest": 1}}
  }
}
```

### `profile`

Sample where a thread spends its time and return the hottest methods. Wall clock by default, so time in file IO, sleeping, parked or blocked counts too. The file is kept for anything deeper.

MCP tool: `profile`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--seconds` | number | no | `15` | How long to record. |
| `--thread` | string | no |  | Only samples from this thread. Default is the main game thread, use all for every thread. |
| `--mode` | wall \| cpu | no | `wall` | wall samples the thread every interval whatever it is doing, labelled running, native, blocked, waiting, sleeping or parked. cpu is a JFR recording, which only sees Java and native code: better for pure CPU hot spots, blind to waiting. |
| `--interval` | number | no | `2` | With mode wall, milliseconds between samples. Each sample stops the thread briefly, so use 10 or more with thread all. |
| `--top` | integer | no | `25` | How many methods to list. |
| `--timeout` | number | no | `180` | Give up after this many seconds, counting parsing the file. |

Returns: mode, path to the file (folded stacks for wall, .jfr for cpu), samples, self (hottest top frames) and inclusive (methods anywhere on the stack). wall adds states (share of samples running, native, blocked, waiting, sleeping, parked), seconds and sweeps. cpu adds javaSamples and nativeSamples.

```bash
marionette profile --seconds 20
```

### `flyby`

Run Angelica's Flyby, a fixed camera path from where the player stands, and return its frame times. For whether a change makes rendering faster: every run flies the same path with time and weather frozen, so run it on each build from the same spot. Runs on one build still vary, by 20 percent when tried with other games open, so close those and compare several runs of each. perf measures the game as it is instead. In singleplayer the world stops saving until you leave it.

MCP tool: `flyby`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--route` | pan \| straight \| circuit \| static | no | `pan` | pan turns on the spot, straight flies ahead, circuit flies a square and static stands still. |
| `--length` | integer | no |  | How far: degrees for pan (720 if left out), blocks for straight (512), blocks a side for circuit (128), ticks for static (600). |
| `--speed` | number | no |  | Blocks a tick for straight and circuit, 0.5 if left out. |
| `--warmup` | integer | no | `400` | Ticks to wait at the start before measuring, for chunks to load and build. |
| `--timeout` | number | no | `120` | Cancel it after this many seconds. One that can't finish in time is refused before it starts. |

Returns: route, length, unit, ticks and warmupTicks. frames (count, seconds, perSecond, avgMs, p50Ms, p99Ms, maxMs), legs with the same for each side and turn of a circuit, alloc and cpu per frame, for the client thread and the whole process, gc, config (render backend, frame pacing, vsync), worldSavingOff, warnings (what makes runs hard to compare, such as not being in creative) and summary, the line Angelica logged. An older Angelica measures less.

Fails with:

- `needs_angelica`: Angelica isn't loaded, or is older than Flyby.
- `tooling_off`: Outside a dev run Flyby needs launch --jvm -Dangelica.debug.tooling=true.
- `cancelled`: It stopped early: someone cancelled it or left the world.

```bash
marionette flyby --route straight --length 256
```

### `compare`

Run one command on two servers in turns and compare every number in the replies. For whether a build, a config or a JVM flag makes a difference. Both are frozen, so one stands still while the other works, and the one that's behind is stepped until both worlds are on the same tick. Give both a copy of the same world and the same things to load. Two launches of the same server can differ by up to 10 percent on a big base, so relaunch and compare again before trusting a small change.

MCP tool: `compare`

Answered by the CLI itself, no running game needed.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--old` | string | yes |  | The server to compare with, as a game folder or @server. |
| `--new` | string | yes |  | The server that has the change, the same way. |
| `--command` | string | yes |  | What to run, written as a line in a session. tick-step times ticks, run times whatever a script does, --fields keeps only some of the numbers. |
| `--rounds` | integer | no | `10` | How many times each runs it, after one round that doesn't count. |
| `--timeout` | number | no | `100` | Stop after this many seconds with the rounds done by then, at least three. |
| `--values` | boolean | no | `false` | Also list each number's value in every round. |

Returns: changes, for each number that differed: old and new (medians), percent (how much higher new is, over pairs of rounds) and percentLow to percentHigh, its 95% interval. With 0 inside it the rounds don't show a difference. difference in place of percent for numbers that aren't all above zero. A list of numbers counts as its mean. Also same (numbers that never differed), notInEveryReply, rounds and notes on what isn't alike between the two.

```bash
marionette compare --old run/old --new run/new --command 'tick-step --ticks 200' --fields changes.ms
```

## Render

### `render-list`

Record the tile entities the client draws with a special renderer over the next frames: pass, position, classes and whether the tile is stale.

MCP tool: `render_list`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--frames` | integer | no | `1` | Frames to record. |
| `--class` | string | no |  | Only tiles or renderers whose class matches this regex. |
| `--radius` | number | no |  | Only tiles within this many blocks of the camera. |
| `--stack` | boolean | no | `false` | Also say where each draw was called from, one stack per call site. |
| `--limit` | integer | no | `200` | Most tiles to list. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: frames, draws, byPass and byRenderer counts, and tiles with position, pass, tile and renderer class, distance, draws, invalid, stale (the world has a different tile or none there), shadow (drawn by a shader pack's shadow pass) and stack. Tiles drawn from a baked mesh never reach a renderer and don't show up.

```bash
marionette render-list --frames 5 --class Portal --stack
```

### `f3`

Angelica's F3 screen: list its entries, switch one, or open and close the overlay. The world visualisers (solid faces, light levels, section visibility) live here.

MCP tool: `f3`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--id` | string | no |  | Entry id such as minecraft:visualize_solid_faces. |
| `--status` | alwaysOn \| inOverlay \| never | no |  | What to set the entry to. |
| `--filter` | string | no |  | Only list entries whose id matches this regex. |
| `--show` | boolean | no |  | Open (true) or close (false) the F3 overlay. |
| `--save` | boolean | no | `false` | Keep the change in Angelica's config. Without it the change lasts this session. |

Returns: overlay, and entries with id, name, status, enabled and whether they can be alwaysOn.

```bash
marionette f3 --id minecraft:visualize_solid_faces --status alwaysOn
```

### `capture-frame`

Take a RenderDoc capture of the next frames. The game has to have RenderDoc loaded from the start (launch --renderdoc), run on LWJGL3 (Java 17+) and use a core profile context, which in GTNH means Angelica. In the full pack the game has crashed shortly after every capture so far, so expect to relaunch.

MCP tool: `capture_frame`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--frames` | integer | no | `1` | Frames to capture. |
| `--name` | string | no |  | Capture file name prefix, inside marionette/captures. Letters, digits, dot, dash and underscore. |
| `--timeout` | number | no | `30` | Give up after this many seconds. |

Returns: paths of the new .rdc files, frames and the RenderDoc API version.

```bash
marionette capture-frame --name portal
```

## Dump

### `dump-tooltips`

Write the tooltip of every NEI item to a file. Needs an open container screen.

MCP tool: `dump_tooltips`

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--mode` | hover \| nei | no | `hover` | hover uses the real mouse, one item per frame. nei calls NEI's tooltip path directly, which is much faster for a whole pack. |
| `--filter` | string | no |  | Only items whose registry name matches this regex. |
| `--limit` | integer | no |  | Stop after this many items. |
| `--out` | string | no |  | Output file name, inside marionette/dumps. |
| `--slot` | integer | no |  | Slot to place items in for hover mode. Default is the first slot. |
| `--timeout` | number | no | `1800` | Give up after this many seconds. |

Returns: path, count, mode, and errors for items whose tooltip threw.

```bash
marionette dump-tooltips --filter ^minecraft: --out vanilla.jsonl
```

### `dump-recipes`

Write recipes to a file: crafting, furnace, GregTech maps and NEI handlers. The game stalls while it runs.

MCP tool: `dump_recipes`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--source` | all \| vanilla \| furnace \| gt \| nei | no | `all` | Which recipes. |
| `--out` | string | no |  | Output file name, inside marionette/dumps. |
| `--timeout` | number | no | `600` | Give up after this many seconds. |

Returns: path, count, rows per source, and problems for any GT map or NEI handler that threw.

```bash
marionette dump-recipes --source gt --out gt.jsonl
```

### `dump-ores`

Write the ore dictionary to a file.

MCP tool: `dump_ores`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--filter` | string | no |  | Only ore names matching this regex. |
| `--out` | string | no |  | Output file name, inside marionette/dumps. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: path and count.

```bash
marionette dump-ores --filter ^ingot
```

### `dump-blocks`

Write every registered block to a file with its class chain, material, render type, light and plant interfaces. On a client it adds the icon name per meta.

MCP tool: `dump_blocks`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--filter` | string | no |  | Only block names matching this regex. |
| `--out` | string | no |  | Output file name, inside marionette/dumps. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: path and count.

```bash
marionette dump-blocks --filter ^BiomesOPlenty:
```

### `dump-config`

Write every file in the config folder to a file, with each Forge .cfg setting as its own row.

MCP tool: `dump_config`

Also works on a dedicated server.

| Argument | Type | Required | Default | Description |
| --- | --- | --- | --- | --- |
| `--filter` | string | no |  | Only config paths matching this regex. |
| `--out` | string | no |  | Output file name, inside marionette/dumps. |
| `--timeout` | number | no | `120` | Give up after this many seconds. |

Returns: path and count.

```bash
marionette dump-config --filter gregtech
```
