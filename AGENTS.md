# MarionetteNH

A control socket inside a running GTNH 1.7.10 client or server, driven by `bin/marionette` (JSON in, JSON out).
README.md is the way in, `docs/guide.md` has the detail, `docs/agents.md` what matters to agents, and
`docs/commands.md` is the full command reference (generated, don't edit it).

## Driving a game without waiting around

- `bin/marionette` runs the release built from master. `bin/marionette-dev` runs this working tree's build
  (`./gradlew cliJar` first). `bin/marionette version` says which release you're on and whether master's is building.
- If your shell calls have a time limit, set `MARIONETTE_MAX_BLOCK_SECONDS` to it less ten seconds. `launch` and
  `wait-for` then answer `still_waiting` with `next`, the exact commands that carry on, and launch adds `progress` (the
  last log lines). Most others that would run longer are refused with `too_long`. Run `next` straight away rather than
  sleeping or polling. Don't wrap the CLI in `sleep` loops.
- For a wait you know is long (a cold full pack launch, a long `wait-for --file`), run it in the background with
  `MARIONETTE_MAX_BLOCK_SECONDS=0` and get on with something else.
- Many commands in a row: `bin/marionette session --quiet` with one command per stdin line. It keeps one connection
  open, stops at the first failure, and prints only failures and a summary.
- Next to any long step, run `bin/marionette --dir <game folder> monitor --until trouble,exited`.
  Start it before `launch` (that's what `--dir` is for, with no game up yet it can't find one itself). It says at once
  when the launch dies, the game crashes or hangs, or nothing has used it for a minute (`idle`, which means your script
  ended or got stuck, so go and look).
- A script stops at the first failed `launch`. Don't let it run on into a game that isn't there.
- A server with nobody on it stops ticking tile entities after a minute. `chunk-load` keeps a test area going, and
  `frozen` in `gt-machine`, `state` or a failed `wait-for --peek` says it has happened.
- A hung game ends a call with `stalled` after 60s without a frame, with the stuck threads' stacks. Marionette's own
  long commands (dumps, profiles, hotswap) don't count as a hang. `--stall SECONDS` changes the limit.
- Trouble (death, crash, disconnect, error screens) stops waits at once and rides along on the next reply as `alerts`.
  Read them before carrying on.
- After a click the mouse stays on that slot, and its tooltip covers the stack. `screenshot --no-hover` moves it off.
- Stop your games when you're done with them. One nothing has used for 30 minutes saves and closes itself (2 hours for a
  client with its input unlocked). For a longer quiet spell use `keep --for 3h`, or `launch --keep 3h`. `games` lists
  every game on the machine, `games --stop-idle` closes the forgotten ones.
- Several sessions can share this checkout, each named by `MARIONETTE_SESSION`: a game belongs to the session that
  launched it. Use `launch --instance NAME` for a game of your own rather than `--take-over`.

## Working on Marionette itself

- Any Java from 8 up runs Gradle, which fetches the JDK it builds with. The mod and CLI target Java 8. `./gradlew build`
  builds and runs the unit tests.
- Every command is a row in its group's class in `command/table/` plus a handler, listed in
  `client/command/GameCommands` or, for server-thread commands, `common/command/ServerCommands`. After changing a row
  run `./gradlew generateDocs`. A test fails when `docs/commands.md` is stale. The example replies in it come from a
  live game: after changing what a command answers, run `scripts/capture_replies.py` first.
- Code that needs another mod goes in `compat/<mod>`. The CLI jar's packages use no game classes and server code uses no
  client ones (`PackagesTest`). `docs/internals.md` has the package map.
- `./gradlew spotlessApply` before committing.
- Game-side code must never throw out of a tick, render or FML event: a control tool must not take the game down.
  Anything that waits across frames is a `Deferred` with a deadline, and releases what it holds in `cancel()`.
- With the hooks from `scripts/release.py --install-hooks`, each commit on master starts a release build in the
  background, and `bin/marionette` moves to it once its tests pass.
