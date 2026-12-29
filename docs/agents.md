# Marionette and agents

Any agent that can run a shell command or an MCP server can drive a game. Nothing here depends on which one it is.

## Two ways in

The CLI prints one JSON object per command and exits non-zero when it says `"ok":false`, so a shell tool is all it
takes. [AGENTS.md](../AGENTS.md) is the one page an agent needs, and `bin/marionette help <command>` the rest.

`bin/marionette mcp` serves the same commands over MCP on stdio, as two tools: `marionette` runs any command and
`marionette_help` explains them. Many clients put every tool they're offered in the model's context, which would be
about 65,000 tokens with a tool for each command. `mcp --all-tools` still gives one each, for a client that only loads
the ones it needs. Most take a config like this one:

```json
{
  "mcpServers": {
    "marionette": { "command": "/path/to/MarionetteNH/bin/marionette", "args": ["mcp"] }
  }
}
```

On Windows it's `bin\marionette.cmd`. Games are looked for under the folder the client starts it in, `--dir` before
`mcp` names another. Screenshots come back as pictures. Tools take `target` (`@client`, `@server` or a game folder) to
pick the game. The CLI does a little more: `session` runs a whole script in one call, and `--fields` keeps replies
short.

## Time limits

Most agents give up on a shell call after a while, and the reply is lost with it. Set `MARIONETTE_MAX_BLOCK_SECONDS` to
that limit less ten seconds, and a run of the CLI ends in time by itself:

- `launch` and `wait-for` answer `still_waiting` with `next`, the commands that carry on from there, and for `launch`
  `progress`, the last lines of its log. The game keeps loading meanwhile, and a file wait picks up where it stopped.
  Run `next` straight away, there's no need to sleep first.
- Anything else that would block longer is refused up front with `too_long`, though a default `--timeout` of two minutes
  or less shrinks to fit. `monitor` has no limit, so run it in the background or give it a `--timeout`.
- A `session` stops before a line it has no time for, with `out_of_time` and the lines it didn't run.

`0` is no limit, for a call in the background. Without the variable there's no limit either, except under an agent the
CLI knows (see Claude Code below).

## Sessions

Several sessions can work in one checkout at once, each with a game of its own. Give each a name in
`MARIONETTE_SESSION`, in the environment of every command it runs. `launch` writes the session into
`marionette/owner.json` in the game folder, and from then on:

- a command with no target goes to this session's own client under the current folder, instances included, before
  anything newer someone else started. A server needs `@server`, a game elsewhere `--dir`
- another session's commands to that game are refused with `other_session` (`hello`, `logs`, `monitor`, `mods-in-use`
  and `instances` still work), and so is their `launch` into that folder, `--restart` or not
- `--take-over` before the command drives it anyway and makes it theirs
- once the game is gone the folder is free again

A game started without `launch`, with a plain java command from a session's shell, writes that session as its owner
itself (`byHand` in the file), so a server started that way isn't nobody's.

So a second session starts its own game next to the first rather than over it:

```bash
bin/marionette launch --instance b --world test
bin/marionette state
bin/marionette @client:b state
```

With no session named (a person at a terminal) nothing is checked, and a launch there clears any session's claim.
Sub-agents that share an environment need a `MARIONETTE_SESSION` each, or they drive each other's games.

## Good habits

The ones in the [README](../README.md#habits-that-save-the-most-time), and:

- Send many commands as one `session --quiet` script. It stops at the first failure and prints only failures, alerts and
  a last line.
- Can't watch a video or hear a sound? `video` also makes one picture of frames side by side, and lists what was heard.
- Stop your games when you're done. `games` lists every one on the machine.

## Claude Code

It works as it is. The CLI knows it runs under Claude Code from its environment, so without any setup:

- one run blocks for 110 seconds at most, inside the Bash tool's default timeout of 120 (or `BASH_DEFAULT_TIMEOUT_MS`
  less ten seconds). For a call with a timeout of 600 set `MARIONETTE_MAX_BLOCK_SECONDS=540`, and 0 for one in the
  background
- the session's id names it, so sessions don't get at each other's games. Subagents share that id and still need a
  `MARIONETTE_SESSION` each
- window titles say `Claude: <session>`

`monitor` suits the Monitor tool, which turns each line into a notification. For work on Marionette itself, a Stop hook
running `scripts/commit_check.py` in `~/.claude/settings.json` keeps a session from ending its turn while files it
edited here sit uncommitted. `CLAUDE.md` pulls in `AGENTS.md`.

## Adding another agent

What the CLI knows about an agent is in one class, `session/AgentHost`: how to tell from the environment that it's the
one running, the session id it hands out and how long its shell calls get. Everything else goes by the two
`MARIONETTE_` variables.
