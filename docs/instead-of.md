# What replaces what

The usual way of doing something in a GTNH dev setup, and the command that does it.

| Instead of | Use |
| --- | --- |
| a throwaway class to read a tile entity or field | `block`, `peek` |
| a throwaway mod or a dozen `peek` calls for something no command does | `run --code '...'`, or `run --file` for a longer one |
| a stopwatch around a method, or a JMH project | `time()` in a `run` script, which gives nanoseconds and bytes per call |
| `setBlock` loops to build a test multiblock | `gt-place`, `gt-build`, `gt-machine` |
| reading a save's NBT to see why a machine stopped | `gt-machine --check` in the loaded world |
| powering and filling a machine by hand to test a recipe | `gt-feed --item ... --fluid ... --fix --run` |
| clicking through an ME terminal to see what's stored or order a craft | `ae-network`, `ae-craft --item ... --wait` |
| encoding patterns in a pattern terminal | `ae-pattern --in ... --out ... --crafting` |
| `javap` on pack jars | `class-info`, mixins included |
| a six minute launch that dies with NoSuchFieldError or a mixin that no longer applies, because a branch jar is newer or older than the pack | `link-scan --inject <jars>` first, a few seconds |
| singleplayer tests to show server code never calls client only code, which they can't (singleplayer strips nothing) | `side-check` in the mod's repo, offline in seconds, `--diff origin/master...` for a review |
| grep the log in a loop | `wait-for --log REGEX` |
| wondering if the client got the NBT | `block` shows both sides and the keys that differ |
| typing `/angelica flyby pan` and copying the numbers out of the log | `flyby`, to compare rendering before and after a change |
| hand-parsing JFR to see what's slow | `profile`, and `perf` for quick frame and tick times |
| grepping source for a recipe | `items`, then `recipes` |
| clicking Multiplayer, Direct Connect and Join by coordinates | `connect --address localhost`, or `launch --server` |
| editing options.txt and restarting for another language | `language --code ru_RU` |
| `command --text "op Name"` on an offline server | `op --player Name` |
| clicking a language, world or server list row | `ui` lists the rows, then `click-list --index n` |
| two `--dir` calls to test a server and its client | `@server` and `@client`, in `session` as well |
| moving a mod's jar out of `mods/` for a "client without the mod" test | `launch --without-mod tempora`, `stop` puts it back |
| opening the inventory to read the held item's tooltip | `tooltip --held` or `tooltip --hotbar 3` |
| a hand rolled PNG decoder to check a colour is on screen | `screenshot --count x0,y0,x1,y1 --rgb-min r,g,b --rgb-max r,g,b` |
| rain or nightfall spoiling a batch of screenshots | `weather --set clear --time 6000` (holds by default) |
| a player logged in so machines on a server keep ticking (an empty dimension stops a minute after it empties) | `chunk-load --x .. --z .. --radius 1`, `--release` when done |
| `/kill` as an operator, a cliff or lava to test a death or a respawn | `hurt`, `hurt --source fall --amount 5` |
| flying off and waiting to see what a chunk unload does | `chunk --x .. --z .. --unload`, it says what loaded the chunk again, with the stack |
| relogging to see what a chunk resend does to multiparts | `chunk --resend` |
| changing the controls by hand to reproduce someone's bug | `bind --action attack --key F`, `bind --undo` |
| opening a mod's SQLite log from Python | `sqlite --file <db> --query "..."`, read only |
| GL probing to find which tile entity drew something | `render-list --frames 3 --class Portal --stack` |
| F3 combos and Angelica's visualisers by hand | `key --key G --with F3`, `f3 --id minecraft:visualize_solid_faces --status alwaysOn` |
| attaching RenderDoc and pressing F12 at the right moment | `launch --renderdoc true`, then `capture-frame` (Java 17+) |
| keeping hands off the mouse while a screenshot run goes | nothing, `launch` locks your input out of the game. `input-lock --off` to take it back |
| relaunching the pack to try a changed method | `hotswap --build`, in a dev run or a pack |
| a rebuild to flip a debug flag or config field | `poke --root class --class x.Config --path flag --value true` |
| a `/setblock` loop to clear or floor a test area (1.7.10 has no `/fill`) | `fill --x .. --y .. --z .. --x2 .. --y2 .. --z2 .. --block minecraft:stone` |
| rockets and portals to test something in another dimension | `tp --dim -1` |
| swapping a fixed jar into `mods/` by hand to compare it with the shipped one | `launch --replay --with-mod <jar>`, `stop` puts the pack's own back. `hotswap --from` is quicker for method bodies |
| a sleep after a click or a packet, so the server has time to handle it | `sync`, or `--sync` on the command |
| `peek` calls for a player's held slot, open container or health on the server | `player`, `--player Name` for one of several |
| a `finally` that pokes the old values back | `poke --undo`, `poke --list` shows them |
| `/give`, then shuffling the item into the hand | `give --item modid:name@meta --hotbar 0`, `--nbt` for a tag |
| mobs and dropped items left over from the last test | `entities --kill`, or `--class EntityItem` to see what dropped |
| scrolling the log for exceptions after a change | `logs --problems`, then `--cursor` from its reply to see only new ones |
| a screen recorder pointed at the game's window, or a row of screenshots to see something move | `video --seconds 10` |
| diffing two screenshots in Python | `screenshot --name after --diff before` |
| `key --hold-ticks` and sleeps to walk, jump a gap or fight a mob | `play --steps "hold forward sprint, until z > 9.4, jump, until ground, release"`, timed inside the game |
| waiting out a slow reactor, crop or long recipe in real time | `tick-warp --speed 0`, which also speeds up AE2, conduits and gates |
| a client and a player to place ProjectRed wires, gates or covers | `use-item --item ... --x .. --y .. --z ..` as a fake player |
| a throwaway mod logging a field or redstone every tick | `watch --path heat` or `watch --power`, one line per change |
| decoding ProjectRed wire and gate NBT by hand | `block`, its `parts` have colours, signals, directions and gate inputs |
| reflection to see what power a block gets | `redstone`, per side, or `--x2 ..` for a whole box |
| a hopper or a GUI to reset a machine's contents | `inv`, then `inv-set --slot n --item ... --nbt ...` |
| relaunching or rebuilding a test area after each run | `snapshot` once, `restore` before every run |
| editing a quest in the GUI, `/bq_admin default save`, then copying DefaultQuests by hand | `quest-edit ... --save`, or `quest-save --to <modpack>/config/betterquesting/DefaultQuests` |
| hand editing a quest's JSON file, and its formatting drifting from BetterQuesting's | `quest --out q.json`, edit it, `quest-edit --from q.json` |
| `key --key ESCAPE` to close a screen, which opens the pause menu and pauses a singleplayer server when none is open | `close`, which does nothing with no screen open. A bare Escape is refused (`would_pause`), and server commands fail with `game_paused` while the pause menu is up |
| a loop of `peek` calls waiting for a value | `wait-for --peek path --equals value`, or `--changes` |
| Python around a session to check its replies | `expect --path player.gameMode --equals creative` lines in the session file |
| guessing what crosses the wire | `packets --seconds 5`, `--class` to dump fields |
| a fresh world and a rebuilt test setup every run | `world --leave`, `world --snapshot base` once, `world --restore base` |
| a second machine or account for a two player test | `world --lan`, then `launch --username Other --server localhost:<port from the reply>` and `@client:Other` |
| two sessions sharing `run/client`, one's commands landing in the other's game | nothing, each session's commands go to its own game, and `launch --instance <name>` gives the second one a game of its own |
| copying the Marionette jar into another repo's `mods/` | `launch --install` |
| sitting out `launch`'s whole timeout on a game that came up without Marionette, or stuck on FML's duplicate or missing mods screen | nothing, a dev run with no Marionette jar in `mods/` is refused with `no_marionette` (pass `--install`), FML's screen fails at once with `fml_error`, and a game that loads without Marionette fails with `loaded_without_marionette`. launch closes the game in both |
| `-XX` flags by hand so hotswap takes more than method bodies | `launch --structural`, and `--java jbr` for any change |
| timing two builds one after the other and guessing whether the gap is noise | `compare --old .. --new .. --command ".."`, which alternates between them and gives the difference with a margin of error |
| going through Gradle to relaunch a game | `launch --replay`, which also picks up a dev run's newest build from `build/libs` |
| reading every load error again after each launch | `logs --problems --since-launch`, or `--baseline file` |
| copying a jar into a `mods/` folder another session's game is running from | `mods-in-use` first, and `launch --install`, which won't change a jar under a running game |
| looking through java processes for a server someone forgot | `games`, and `games --stop-idle` to close the unused ones |
| a game that closed itself in the middle of a long quiet test | `keep --for 3h`, or `launch --keep 3h` |
| deleting an `--instance` folder by hand | `instances --remove`, which never follows a link into the base |
| sitting out a command's timeout on a hung game | nothing, a call stops with `stalled` and the stuck threads' stacks after 60 seconds without a frame |
| `until [ -s report.log ]; do sleep 10; done` after a chat command | `wait-for --file report.log`, `--matches REGEX` for a line in a file written bit by bit |
| sitting out a wait's timeout when the command behind it threw | nothing, waits stop with `problem_logged` and the stack. `--fail-log REGEX` for your own failure line, `--stuck 30` for a value or file that stops moving |
| reading chat replies to see whether a command worked | nothing, `chat` and `command` fail with `unknown_command`, `command_usage` or `command_failed` when it answered in red |
| reading a whole session's output for the first failure, and the failures that followed from it | nothing, `session` stops at the first one with `session_stopped`. `--keep-going` for the old way |
| a `state` call after a failed click or wait to see where the player ended up | nothing, the failure has `error.context` |
| `look --x 962.5 --y 4.5 --z -598.5` then `use`, which can land on the block next to it and carry on | `use --x 962 --y 4 --z -598`, which checks the raytrace first and fails `wrong_target` without clicking |
| `tp` close, `look`, `use`, then `wait-for --screen` | `use --x .. --y .. --z .. --move --expect-screen GuiChest` |
| `ui` to find a button's x and y, then `click-at` | `click-at --text Done` |
| piping a reply through python, jq or grep for two values | `--fields a.b,c` |
| a session's whole output read back for a run that worked | `session --quiet` |
| a launch or long wait killed with the shell call it ran in, or a background call left for ten minutes, then guessing where it got to | `MARIONETTE_MAX_BLOCK_SECONDS`, and it stops in time with `still_waiting`, how far it got and the commands that carry on |
| `./gradlew runFullPackClient` and a few minutes' wait | `--task runFullPackClient17`, in a world in about a third of the time |
| a dozen commands after every launch to mute the game and make the player creative and peaceful, with names that differ between a dev run and a pack | nothing, `launch` mutes it and `--world` runs `safe`. `safe` again after a respawn or a dimension change |
| `poke mWorks true` before `gt-feed --run` | nothing, `--run` switches it on, or `gt-feed --enable` |
| polling `state` to spot a death, disconnect or crash screen, or a wait sitting out its timeout on one | nothing, waits stop with code `trouble` and replies carry `alerts`. `monitor --until trouble` to be told while doing something else |
| ores placed with `use-item`, which miners ignore | `gt-ores --material Copper`, natural like world gen's |
