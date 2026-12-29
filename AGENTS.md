# MarionetteNH

Drives a running GTNH 1.7.10 client or server from the shell: `bin/marionette <command>`, one JSON object back.

**To drive a game, this page and `bin/marionette help <command>` are all you need.** Don't read `docs/commands.md`
through (170,000 characters, `help` prints the part you want), nor `docs/guide.md` or the source. When `help` isn't
enough, grep the guide for the word you're after. Changing Marionette itself? See "Working on it" in
`docs/internals.md`.

## Set up

`bin/marionette version` answers when there's a release. If not, build one: `python3 scripts/release.py --skip-tests`,
about a minute, or many the first time, so run it in the background. On Windows it's `python`. Any Java from 8 up on the `PATH` will do.

## A test, start to finish

From the repo of the mod you're testing (`marionette` is this repo's `bin/marionette`):

```bash
marionette launch --task runClient --install --world test --label "Claude: furnace" --fields ready,safe.gameMode,safe.x,safe.y,safe.z
marionette help fill use click-slot inv
marionette session <<'E'
tp --x 3 --y 5 --z 3
fill --x 3 --y 5 --z 0 --x2 3 --y2 5 --z2 0 --block minecraft:furnace
use --x 3 --y 5 --z 0 --move --sync --expect-screen GuiFurnace --fields screen
give --item minecraft:coal --count 8 --slot 9
click-slot --slot 3 --shift --sync --fields slotAfter,changed
screenshot --name furnace --no-hover --fields path
inv --x 3 --y 5 --z 0
player --inventory --fields main
close
logs --problems --since-launch
E
marionette stop
```

- `launch --world` returns once you're in: creative, flying, muted, no mobs, your real mouse and keyboard locked out.
- `use`, `attack`, `key`, `click-slot` and `click-at` are real input. `--sync` waits until the server has handled it.
- The client can show what the server never accepted. `player`, `block`, `inv` and `peek` read the server, `state`, `ui`
  and `inventory` the client.
- Your own code: `run --code 'world(0).loadedTileEntityList.size()'`, or `--file` for a whole class.
- After changing the mod's code, `./gradlew classes` and `marionette hotswap`, no relaunch.
- `--fields a,b[0].c` prints only those parts of a reply, `session --quiet` only failures. Both keep your context small.
  `help` shows a real reply for the common commands, so you can pick fields before running one.

## What catches people out

- One call blocks 110 seconds at most under Claude Code. Then `launch` and `wait-for` answer `still_waiting` with
  `next`, the commands that carry on: run those straight away. With a longer shell limit set
  `MARIONETTE_MAX_BLOCK_SECONDS` to it less ten seconds, and 0 for a call in the background. Never `sleep` and poll.
- Next to a long step run `marionette --dir <game folder> monitor --until trouble,exited` in the background, started
  before `launch`. It says at once when a launch dies, or the game crashes, hangs or sits idle.
- `alerts` on a reply means a death, crash, disconnect or error screen. Read it before carrying on.
- Two logged errors are harmless: NEI's `untranslator.cfg` and GTNHLib's "Unable to find team for player".
- A script has to stop at a failed `launch`. A `session` stops at its first failure by itself.
- After a click the mouse stays on that slot, and its tooltip covers the stack. `screenshot --no-hover` moves it off.
- A server with nobody on it stops ticking tile entities after a minute. `chunk-load` keeps a test area going.
- `stalled` means no frame for 60 seconds, with the stuck threads' stacks. Read those rather than relaunching.
- Sessions sharing a checkout each need a game of their own, `launch --instance NAME`, and subagents a
  `MARIONETTE_SESSION` each. Don't `--take-over` someone else's.
- `stop` your games. An idle one closes itself after 30 minutes, `keep --for 3h` holds it.
