# Driving a game

How to start games, send them commands and hear about it when something goes wrong. The [README](../README.md) has the
short version, [commands.md](commands.md) every argument, and [agents.md](agents.md) what's different when an agent
does the driving.

## Starting a game

`bin/marionette launch` starts the game from a Gradle task and blocks until it has loaded, in any GTNH repo whose game
has this mod in it, on the runtime classpath or in `mods/`. `--project` launches another repo's, and later commands then
need `--dir` with that game's folder:

```bash
bin/marionette launch --task runFullPackClient --world mytest --restart
```

Another repo's dev run loads it from `mods/`, and `--install` puts the release's `-dev` jar there. It takes any other
Marionette jar out of `mods/` first, whatever it's called, so two can't load as duplicates. Without it, and with nothing
in that repo's build naming Marionette, `launch` refuses with `no_marionette` before Gradle starts, since the game would
load without it and nothing would ever answer. A game Marionette can't start in fails fast instead of at `--timeout`:
`fml_error` as soon as FML stops on its own error screen before any mod's preInit (duplicate mods, a missing
dependency), and `loaded_without_marionette` ten seconds after FML has loaded with nothing answering. Either way
`launch` closes that game, since nothing can drive it.

```bash
bin/marionette launch --project ../MatterManipulator --install --world test
```

It fails straight away with the end of the log and the newest crash report if the launch dies. `bin/marionette stop`
quits and waits for the process to end, and kills it if it hangs. Both also work on a dedicated server (`--task
runServer` or `runFullPackServer`, EULA accepted for you), which `@server stop` aims at. After 600 seconds `launch`
gives up and leaves the game running, so give a first Gradle set-up a longer `--timeout`.

The Gradle daemon a launch started outlives `stop`, as after any Gradle build, and goes by itself after three idle
hours. `launch --replay` doesn't use Gradle at all. `./gradlew --stop` ends every daemon of that Gradle version, other
people's builds included.

Any game with Marionette in it answers FML's questions while starting with yes, missing blocks included, and doesn't
pause when its window loses focus. `--jvm -Dfml.queryResult=cancel` answers no.

A full pack launched from this repo (`runFullPackClient17` and the rest) gets the release's own reobfuscated jar through
`-PfullPack.selfJar`, rather than building whatever the working tree holds. Launch's reply says so in `selfJar`.

`bin/marionette session` keeps one connection open and takes commands on stdin, which is the cheap way for an agent to
stay attached. It stops at the first command that fails or expect that doesn't hold, with a last `session_stopped` line
saying where, so one miss doesn't turn into a run of failures that all follow from it. An expect straight after a failed
command still gets to check it, for a failure the script wants. `session --keep-going` runs on past failures. A failed
action, wait or expect carries `error.context`: the open screen, where the player is and looks, what they hold and what
the crosshair is on. `session --quiet` prints only failures, alerts, lines that ask for `--fields`, and a last line
saying how it went. `bin/marionette mcp` serves the same commands as MCP tools on stdio.

## Picking a game and what to print

`--fields player.x,screen`, before the command or among its args, prints only those values of an ok reply, with paths
as `expect` takes them and any that aren't there listed under `missing`. A failure always prints whole:

```sh
bin/marionette state --fields screen,player.target.block
{"ok":true,"result":{"screen":null,"player.target.block":"minecraft:grass"}}
```

`@client`, `@server` or `@<game folder>` in front of a command picks the game, so a server and its client can be driven
side by side without juggling `--dir`. In a session it goes at the start of a line, and `use @server` changes where
lines without one go. MCP tools take it as `target`. A client playing on a server on the same machine passes on what
only a server can do (`tp`, `give`, `fill`, `peek` and so on) by itself, and the reply says `ranOn`.

```bash
bin/marionette @server launch --task runServer
bin/marionette @client launch --task runClient --server localhost
bin/marionette @server op --player Developer
```

Arguments that aren't ASCII (Cyrillic, CJK) get through on Windows too. Java reads its command line in the ANSI code
page, so `bin/marionette` also hands them over in an environment variable, and from anywhere else the CLI asks Windows
for its real command line when an argument has a `?` in it.

A typical run:

```bash
bin/marionette launch --task runFullPackClient --world mytest
bin/marionette give --item minecraft:diamond_sword --hotbar 0
bin/marionette key --key E
bin/marionette ui
bin/marionette tooltip --slot 45
bin/marionette click-slot --slot 45
```

A game Marionette launches starts muted, saved in `options.txt` as well, and `hello` says `muted`. Vanilla doesn't start
sounds at all at volume 0, so a bug that needs one playing needs `--sound`, or a `video` recording, which plays them too
quietly to hear. With `--world` the player is made safe the moment they're in: `safe` makes them creative, flying if in
the air, full health, peaceful everywhere with mob spawning off, and kills hostile mobs nearby, and its reply in `safe`
says so, with a warning when there's no ground under them. `--safe false` is for a test that needs survival or mobs. Run
`safe` again after a respawn, a dimension change or a long teleport. It runs on the server thread, so it works the same
in a dev run, a full pack and on a dedicated server, with no field names to get right.

## From a script

Every CLI call starts a JVM, a tenth of a second or a few depending on the machine. A script that makes more than a few
should keep one `session` open on a pipe rather than call the CLI each time or talk to the socket itself:

```python
import json, os, subprocess

# The full path to this repo's bin, Windows won't start a relative one
CLI = os.path.abspath("bin/marionette" + (".cmd" if os.name == "nt" else ""))

class Game:
    def __init__(self, target):
        # No limit on how long it may run, for a script in the background
        env = dict(os.environ, MARIONETTE_MAX_BLOCK_SECONDS="0")
        self.cli = subprocess.Popen([CLI, "session", "--keep-going"], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                    text=True, encoding="utf-8", env=env)
        self.target = target

    def __call__(self, line):
        self.cli.stdin.write(self.target + " " + line + "\n")
        self.cli.stdin.flush()
        reply = json.loads(self.cli.stdout.readline())
        if not reply["ok"]:
            raise RuntimeError(line + ": " + reply["error"]["message"])
        return reply["result"]

client = Game("@client")
client("give --item minecraft:chest --hotbar 0")
client("use --x 10 --y 3 --z 10 --side up --move --sync")
client("use --x 10 --y 4 --z 10 --expect-screen GuiChest --sync")
print(client("player")["container"])
```

What saves the most time and wrong results in a script like that:

- `sync`, or `--sync` on `use`, `attack`, `key`, `click-slot`, `click-at`, `window-click` and `send-packet`, instead of
  a sleep. It answers once the server has handled what was sent and run a tick, usually in 0.2 seconds. A sleep that's
  too short looks just like "nothing happened".
- `player` for what the server thinks: the held item, the open container, health, what they ride. A client can show a
  screen the server refused to open.
- `use --expect-screen GuiChest` when a screen should open, and `wait-for --peek` when something takes a while.
- `use` and `attack` wait for the server and client to catch up by themselves when something changed just before, so a
  click straight after a `fill` or on a machine placed a moment ago isn't lost. `--settle false` clicks at once. Other
  commands don't, so `sync` between `give` and `click-slot`, say.
- `tp` rather than `command --text "tp ..."`, which adds half a block to whole numbers and leaves the player falling.
- `give --slot` when a screen is open. `--hotbar` also changes the held slot.
- `poke --undo` at the end, or at the start of the next run after one that was killed. `bind --undo` for controls.
- `block`, `inv` and `peek` load the chunk they look at, which can undo what a chunk test just did. `--load false`
  fails with `not_loaded` instead.

## Your own code in the game

`run` executes Java inside the game, for whatever has no command of its own. An expression comes back as the reply's
`value`:

```bash
bin/marionette run --code 'world(0).loadedTileEntityList.size()'
```

Names are the ones in GTNH's sources, in a dev run and a pack alike, and any mod's classes work. Several statements work
too, with a `return` if there's something to return. Anything longer is easier as a file:

```java
import net.minecraft.init.Blocks;
import net.minecraft.world.WorldServer;

import com.gtnewhorizons.marionettenh.common.script.Script;

public class StoneStays extends Script {

    @Override
    public Object run() throws Throwable {
        WorldServer world = world(arg("dim", 0));
        world.setBlock(0, 200, 0, Blocks.stone);
        runTicks(20);
        checkEquals("stone stays", Blocks.stone, world.getBlock(0, 200, 0));
        time("getBlock", () -> world.getBlock(0, 200, 0));
        world.setBlockToAir(0, 200, 0);
        return null;
    }
}
```

```bash
bin/marionette run --file StoneStays.java --args "dim=0"
```

- `check` and `checkEquals` carry on after a miss, and the command fails at the end with `check_failed`.
- `time` gives nanoseconds and bytes allocated per call. `sample` adds a measurement of your own.
- `get`, `set` and `call` reach private members.
- A script runs on the server thread, and the world waits until it's done. `runTicks` runs whole ticks back to back, and
  other commands can run between those. `--thread client` is the same for the client.
- `--thread own` lets the game carry on. `waitTicks` and `waitFrames` wait for it, and anything that touches the game goes
  in `onServer(() -> ...)` or `onClient(() -> ...)`.
- `--timeout` can only stop a script that calls `runTicks`, `time`, a wait or `checkTime`. A loop without any of them
  hangs the game.
- Keep a project's scripts in its `marionette` folder and `--file` finds them by name.

## Stopping time

`tick-freeze` stops the world and `tick-step --ticks 20` lets exactly that many ticks through, in singleplayer and on a
dedicated server. Commands still work in between, so a machine can be set up, stepped and read with nothing else moving:

```bash
bin/marionette @server tick-freeze
bin/marionette @server tick-step --ticks 100
bin/marionette @server tick-unfreeze
```

A client playing on a server on the same machine passes these on to it. Players lose their connection after 20 seconds
of a frozen server, and its console waits as well. Two servers with the same world stay on the same tick this way, for
comparing them.

## Comparing two servers

`compare` runs one command on two servers in turns and says how much every number in the replies differs. For whether a
build, a config or a JVM flag makes anything faster:

```bash
bin/marionette compare --old run/old --new run/new --command "tick-step --ticks 100"
```

Two launches of the same server, on a base with 2,400 tile entities:

```json
{"notes":["Before the first round dimension 0 had 680 entities on old and 684 on new"],"rounds":10,"seconds":31.1,
"changes":{"ms":{"old":1071.4,"new":1087.9,"percent":1.81,"percentLow":-2.24,"percentHigh":6.02}},
"same":["ticks","serverTimeBefore","serverTimeAfter"]}
```

`percent` is how much higher `new` is. `percentLow` to `percentHigh` is where that lies 95% of the time, going by how
much the rounds vary. With 0 in between, the rounds don't show a difference. More `--rounds` narrow it.

Most wrong answers come from two servers that aren't alike:

1. Give each a folder of its own, with its own `mods`, a fresh copy of the same world and its own port. An `--instance`
   shares its base's mods, so that only does for comparing configs or JVM flags.
2. `tick-freeze` both as soon as they're up. A base that was loaded a thousand ticks later isn't the same base.
3. `chunk-load` the same places on both, in the same order. Nothing ticks unless something is loaded.
4. Let machines and the JIT settle. `run --file Settle` on one server returns `ticks`, and `tick-step --timeout 100` runs
   the same number on the other. If `level` is false, `Settle` ran out of time. Run `Settle` again and add up the `ticks`.

`notes` says what still isn't alike. The JIT also compiles each launch a little differently, and a whole base is noisy:
the same server launched twice came out up to 9% apart. For a difference that small, relaunch both and compare again, or
compare a script that times only the code in question. That gets well under 1%:

```bash
bin/marionette compare --old run/old --new run/new --command "run --file MyTest.java --fields samples"
```

Any number works, not only times: packets, entities or whatever a script returns.

## Chunks

`chunk --x --z` says whether the chunk at those block coordinates is loaded and what keeps it that way: players,
tickets or spawn. It never loads it. `--unload` puts it through the game's own unload, saving included, then watches
for 20 ticks (`--settle-ticks`) and lists what happened. If something loads it again the reply has the stack, so a tile
entity that keeps its own chunk loaded names itself:

```bash
bin/marionette chunk --x 3000 --z 3000 --unload --settle-ticks 100
```

A chunk the game has only just generated takes up to 30 seconds in a pack with Hodgepodge, which holds on to those. One
a player can see, or one with a ticket, is refused with `chunk_in_use`. `--resend` sends a chunk to the players
watching it again. `--follow` notes every load and unload from then on, a later `chunk` lists them and `--forget` stops
it.

## Moving and fighting

A command each for "walk", "jump" and "stop" costs a few frames between them, never quite the same number. `play` takes
the whole list and runs it inside the game, a tick at a time, so the same steps on the same ground land in the same
place:

```bash
bin/marionette play --steps "look 0 0, hold forward sprint, until z > 409.4, jump, until ground, release"
bin/marionette play --steps "go 410.5 405.5 sprint, look-at 412.5 201 405.5 5, use, until screen GuiChest"
bin/marionette play --steps "slot 0, track Zombie, hold forward, repeat until gone, until distance < 3, attack, wait 10, end"
```

Keys are named for what they do (`forward`, `jump`, `attack`) and go through whatever the controls bind them to, or by
their LWJGL name. `jump` presses one for a tick, `forward 20` for 20, and `hold` keeps one down until `release`.
`until` waits for something rather than a guessed time, and the command fails, naming the step, when it doesn't happen.
However it ends, every key is let go. The reply says where each step left the player, `--trace 1` where they were every
tick. `help play` has all the steps.

A creative player who jumps twice starts flying, as anyone would.

When a key does nothing, `key` says what the game made of it: `actions` it took as pressed, and `actionsNotPressed` for
those on the same key that another one beat. `bind --filter "CONTROL\+D"` finds who has a key. In a pack with Controlling
a combo wins over the plain key, in the world too unless its `context` says otherwise.

## Races, lag and lost connections

A bug that needs bad timing can be made to happen every time.

- `net-lag --ms 150 --jitter 50` makes every packet wait, in singleplayer too. `--off` takes it away.
- `drop-connection --how reset` breaks a player's connection off, `--how silence` is a pulled cable that both ends only
  notice after about 20 seconds. Both need a dedicated server.
- `hold` stops the next thread that gets to a method, and only that thread, while the rest of the game runs. The game
  has to be started for it, with `launch --replay --debugger`:

```bash
marionette launch --replay --debugger --world test
marionette hold --class com.example.Cache --method rebuild --thread "Server thread" --for 20
# do what makes the server call rebuild
marionette hold --timeout 10
# now do what the other thread should do meanwhile
marionette hold --release
```

  A held thread answers nothing, so commands that need it time out until it goes on, which it does by itself after
  `--for` seconds. `hold` and `threads` always answer. In a full pack vanilla methods have SRG names. The JVM takes one
  debugger at a time, so an IDE has to disconnect first.

## OpenComputers

`oc-run` runs a Lua script on a real computer and gives back what it printed and returned. Point it at an empty spot
next to an adapter or cable and it builds the computer, which takes about four seconds to start OpenOS. `--bare` skips
OpenOS. It works on a server with nobody on it.

```bash
marionette oc-run --x 10 --y 4 --z 10 --code 'return require("component").gt_machine.getName()'
```

`oc-screen` reads a screen's text, and `--type`, `--paste` and `--touch` use it.

## Recording video and sound

```bash
bin/marionette video --seconds 10 --name portal        # records, then answers with the file
bin/marionette video --start --name flow               # or around a few commands
bin/marionette video --stop
```

Recordings go in `<game>/marionette/videos`, with a `-sheet.png` next to each one: frames side by side with their
times, for whoever can look at a picture but not play a video. The reply lists every sound that was heard, how often,
when it first played and how loud, so "did it make a noise" needs no ears.

It's recorded inside the game with nothing but Java and OpenGL, so it works the same on Windows, Linux and macOS and on
Java 8 and newer, and the window can be behind others. The sound is the game's own: Marionette watches what the game's
sound engine plays and mixes the same samples again. That needs no loopback device, leaves other programs out, and works
in a muted game without making a noise.

- An mp4 is made with the `ffmpeg` on the `PATH` (or in `MARIONETTE_FFMPEG`), or with macOS's own converter. With
  neither it stays a `.mov` of Motion JPEG, which is up to ten times the size and plays in VLC and mpv.
- A machine with no sound device still gets sound with `ALSOFT_DRIVERS=null` in the game's environment, on Java 17+.
- Sounds a mod plays through OpenAL directly, past Minecraft's sound engine, aren't in it. OpenComputers' beeps are one.
- A frame costs the game about a millisecond (`grabMs`). When compressing falls behind, frames are left out (`dropped`)
  and the sound stays in step.
- If the game crashes, the `.mov` still plays up to the last few seconds.

## When it goes wrong

A client notices the screens that mean something went wrong the moment they open: the death screen, a disconnect, a
crash screen (BetterCrashes' in GTNH), FML's load error screens and vanilla's error and out of memory screens. A
singleplayer join that is still waiting a minute after its server came up is trouble too (`join_stalled`), since a
local connection never times out on its own. Each one is trouble, and three things happen:

- Any command that takes a while (`wait-for`, `world`, `connect`, `tick-step` and the rest) stops at once with code
  `trouble` and the details, rather than sitting out its timeout on a death screen. A wait for that very screen still
  gets its answer.
- The next reply carries it in `alerts`, once, so nobody carries on blind. Trouble nobody has been told about stops the
  next wait straight away too.
- It goes in the event log as `trouble`.

`launch` fails with code `crashed` as soon as the game writes a crash report while loading, even when it stays up on a
crash screen, and with `trouble` when it comes up on one. Nearly every reply has `trouble` while such a screen is open.

A game that hangs is caught too. A hung client thread never gets to a command or its timeout, so while a command waits
for its reply the CLI checks every few seconds that the game still runs frames, and that its server still runs ticks. A
singleplayer server can hang on its own while the client goes on drawing. Once it hasn't for 60 seconds, the command
stops with code `stalled` and the stacks of the client and server threads, which is usually enough to see the deadlock.
Loading a world or reloading resources gets 300 seconds, since both run no frames for a while in a full pack, and a
thread busy with one of Marionette's own commands (a dump, a profile) isn't hung at all, so that command's own timeout
is what ends the wait. `--stall SECONDS` or `MARIONETTE_STALL_SECONDS` changes the limit, 0 turns it off. The command
may still run if the game comes back, and its late reply is dropped rather than taken for the next one.

A wait also stops when what it waits on has failed. `wait-for` on a screen, event, item, log line, peek value or
file fails with `problem_logged` as soon as a new exception (a stack trace, or a FATAL) lands in the log, with the
message and the top of the stack in the error. Exceptions that kept repeating before the wait started count as noise and
are left alone, `--ignore-log REGEX` leaves out more and `--fail-on-problems false` turns it off. `--fail-log REGEX`
stops on a line of your own, and `--stuck SECONDS` stops a peek value or a file that has stopped moving. `chat` with a
/command and `command` fail when the command answers in red, the way vanilla and Forge say it failed:
`unknown_command`, `no_permission`, `command_usage` or `command_failed`.

```bash
bin/marionette chat --text "/multicalc_parity full"
bin/marionette wait-for --file run/client/multicalc-parity.log --matches "^Checked \d+" --timeout 600
```

To hear about it without asking, `monitor` prints a JSON line for each thing worth knowing as it happens: trouble,
`ready` when a load finishes, world changes, a new crash report, `stalled` when the client stops drawing or the server
stops ticking for 10 seconds, log lines matching `--log`, `idle` once nothing has sent the game a command for a minute
(`--idle SECONDS`), and `exited`, which also covers a launch that died before its game was up and has the end of its
log. Started before the launch, it needs `--dir`, as there's no game to find yet. Run it with whatever your agent has
for turning a program's lines into notifications, or in the background with `--until` so it ends on the first one. It
only reads, so it works on another session's game and never takes the alerts meant for whoever drives it. Alerts belong
to the game they happened in, so with several sessions each one only hears about its own games, and `monitor` with no
`--dir` picks the caller's own game like every other command.

```bash
bin/marionette monitor --until trouble,exited
bin/marionette monitor --log "Exception|ERROR.*gregtech" --timeout 600
```

## Several games from one folder

`--instance b` makes `run/client-b` on first use, sharing `mods/` and `config/` with `run/client` but with its own
saves, logs and options. It builds and starts through Gradle like a plain launch (an init script moves the task's
working folder), or from the recorded command with `--replay`. Both games run off the same build, so rebuilding while
the other one runs can still break it.

Every game records how it was started in its own folder, so once each session launches an instance of its own, the
base folder's record falls behind. `--replay` starts from the newest record among the folder and its instances, and
swaps any jar from a project's `build/libs` for the newest build of the same mod there, so a dev run replays what is
built now. The reply's `replayRecord` and `newerBuilds` say which record it used and what it swapped. A full pack's
mods live in `mods/`, which a replay leaves alone, so a new Marionette jar there needs `--install`.

A jar changed under a running game breaks it, sometimes much later, on the next class it loads from that jar. So
`launch` refuses with `mods_in_use`, before touching anything, when `--install`, `--without-mod`, `--with-mod` or a
Gradle full pack task would change the jars in a `mods/` that another live game loads from, whichever session it belongs
to. A second game next to a running one goes in with `--replay`, and `--install` of the same jar is fine. Before copying
a jar into `mods/` by hand, `mods-in-use` lists who is using it:

```bash
bin/marionette --dir run/fullpack/Client mods-in-use
```

Instance and `--username` folders stay after their game stops. Most of one is links into its base folder, so deleting
it by hand can delete through a link into the base's `mods/` or `config/`. `instances` lists them with who launched
each last and how much is their own, and `--remove` takes the links away first and only then deletes the rest. It
won't touch a folder a game is running in, or one another session launched last unless `--force`:

```bash
bin/marionette --dir run/fullpack/Client instances
bin/marionette --dir run/fullpack/Client instances --remove titletest
```

With several games open their windows all have the same title, so a session's game says whose it is in its title bar.
`launch` puts the agent and session there (`Agent: <session>`) as soon as the mod loads, with the instance or
`--username` after it, and `--label` picks the text instead. `window-title --text` changes it on a game that's already
up, such as one you took over. A person launching with no session gets the pack's usual title.

```bash
bin/marionette launch --label "GT5U pr 9062 review" --world test
bin/marionette window-title --text "GT5U pr 9062 review (second try)"
```

## Games nobody uses any more

A game closes itself, saving first, once nothing has used it for 30 minutes. Use is a command, a player on a dedicated
server, or someone at the keyboard of a client whose input is unlocked, which gets 2 hours since it was probably handed
over for a look. `hello`, `threads` and `monitor` don't count, so a monitor left behind doesn't hold its game open, but
a command that is still running does. For the last 5 minutes the title bar and the log count down, and `monitor` prints
`closing_soon`. The next command into that folder says that it closed itself and when. Jars that
`--with-mod` or `--without-mod` swapped go back at the next `stop` or `launch` there.

```bash
bin/marionette keep --for 3h     # hold this game open, --off takes it back
bin/marionette keep              # when does it close?
bin/marionette launch --replay --keep 3h
```

Use `keep` for a long test nothing sends commands to, and on a client that is only driven through its server, since
commands to one don't count for the other. Only a game some session started, or one a command has driven, closes
itself. One you start and play yourself never does. `-Dmarionette.idle=1h`, or `MARIONETTE_IDLE`, sets another limit
for a game as it starts, and 0 turns it off. A server started through a script that restarts it, such as the pack's own
`startserver`, only comes back up, so run the java line itself.

`games` lists every game with Marionette in it on the machine, with its session, RAM and how long it has been idle,
dedicated servers included, which have no window to spot them by.

```bash
bin/marionette games
bin/marionette games --stop-idle              # close those unused for 10 minutes, whoever's they are
bin/marionette games --stop-idle --idle-for 25m
```

`--stop-idle` asks a game to save and close and never kills it. It leaves alone a game with players on, one being kept,
one no session started, one with its idle timer off, an unlocked client within its 2 hours and any it can't tell about,
and says why for each.
