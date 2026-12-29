package com.gtnewhorizons.marionettenh.command;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import com.gtnewhorizons.marionettenh.util.Json;

/** Text generated from the command table: CLI help and docs/commands.md. */
public final class Docs {

    private static final String REPLIES = "/assets/marionettenh/replies/";

    private static final int ONE_LINE = 110;
    private static final int SHORTEST_LINE = 40;

    private Docs() {}

    /** A reply a real game gave, as scripts/capture_replies.py saved it, or null for a command without one. */
    static String reply(CommandSpec spec) {
        try (InputStream in = Docs.class.getResourceAsStream(REPLIES + spec.name + ".json")) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            return new String(out.toByteArray(), StandardCharsets.UTF_8).replace("\r\n", "\n")
                .trim();
        } catch (IOException e) {
            return null;
        }
    }

    /** Kept short, since an agent pays for every line of it: names only, the rest is one more help away. */
    public static String helpIndex() {
        StringBuilder out = new StringBuilder(
            "marionette drives a running GTNH game. Each command prints one JSON object, and exits non-zero when it"
                + " says \"ok\":false.\n\n"
                + "marionette [options] [@TARGET] <command> [--arg value ...]\n"
                + "marionette session [--quiet]     run commands from stdin, one a line\n"
                + "marionette help <command> ...    arguments, what it returns and a real reply, several at once is fine\n"
                + "marionette help <group>          what each command in it is for, help all for every group\n"
                + "marionette help options          --dir, --fields, @TARGET, sessions and time limits\n\n");
        out.append(commandNames());
        return out.toString();
    }

    /** Every command's name, a line for each group. */
    public static String commandNames() {
        StringBuilder out = new StringBuilder();
        for (String group : CommandTable.groups()) {
            String separator = group + ": ";
            for (CommandSpec spec : CommandTable.ALL) {
                if (!spec.group.equals(group)) continue;
                out.append(separator)
                    .append(spec.name);
                separator = ", ";
            }
            out.append('\n');
        }
        return out.toString();
    }

    public static String helpOptions() {
        return "marionette [--dir GAME_DIR] [--timeout SECONDS] [--stall SECONDS] [--take-over] [--fields PATHS] [@TARGET]"
            + " <command> [--arg value ...]\n\n"
            + "--fields player.x,screen  Print only those values of an ok reply, paths as expect takes them. Goes before\n"
            + "                          the command or among its args. A failure always prints whole.\n"
            + "@TARGET                   @client, @server or @GAME_DIR picks the game, also at the start of a session\n"
            + "                          line. In a session, use @TARGET changes where lines without one go.\n"
            + "session                   Reads commands from stdin, one JSON reply each with the line it answers, and\n"
            + "                          stops at the first failure. --keep-going runs on. --quiet prints only failures, lines with\n"
            + "                          --fields and a last line with how many ran. Lines starting with # are comments.\n"
            + "mcp                       Serves the commands over MCP on stdio, --all-tools as a tool each.\n\n"
            + "MARIONETTE_MAX_BLOCK_SECONDS is the longest one run may block, for whoever runs it with a time limit of\n"
            + "their own: launch and wait-for then answer still_waiting with the commands to carry on, a default\n"
            + "--timeout shrinks to fit, and anything else that would block longer is refused with too_long. 0 is no\n"
            + "limit. Under Claude Code it is 110 unless set, otherwise there is none.\n\n"
            + "With MARIONETTE_SESSION set (Claude Code sessions have a name anyway) a game belongs to the session that\n"
            + "launched it. Others are refused unless they pass --take-over, and launch --instance NAME starts a game of\n"
            + "their own next to it.\n";
    }

    /** A line for each command of a group, or of every group for all. Null when there's no such group. */
    public static String helpGroup(String name) {
        StringBuilder out = new StringBuilder();
        for (String group : CommandTable.groups()) {
            if (!"all".equalsIgnoreCase(name) && !group.equalsIgnoreCase(name)) continue;
            out.append(group)
                .append(":\n");
            for (CommandSpec spec : CommandTable.ALL) {
                if (spec.group.equals(group)) out.append("  ")
                    .append(spec.name)
                    .append(": ")
                    .append(oneLine(spec.summary))
                    .append('\n');
            }
        }
        return out.length() == 0 ? null : out.toString();
    }

    /** What help says about a word: a command, a group, both when they share a name, or null for neither. */
    public static String helpFor(String name) {
        if ("options".equals(name) || "session".equals(name) || "mcp".equals(name)) return helpOptions();
        CommandSpec spec = CommandTable.get(name);
        String group = helpGroup(name);
        if (spec == null) return group;
        return group == null ? help(spec) : help(spec) + "\n" + group;
    }

    public static String help(CommandSpec spec) {
        StringBuilder out = new StringBuilder();
        out.append("marionette ")
            .append(spec.name)
            .append(": ")
            .append(spec.summary)
            .append('\n');
        if (!spec.args.isEmpty()) {
            out.append("\nArguments:\n");
            for (ArgSpec a : spec.args) {
                out.append(String.format(Locale.ROOT, "  --%s: %s%s\n", a.name, a.help, suffix(a)));
            }
        }
        if (!spec.oneOf.isEmpty()) {
            out.append("\nGive ")
                .append(spec.oneOfRequired ? "exactly" : "at most")
                .append(" one of: ")
                .append(String.join(", ", spec.oneOf))
                .append('\n');
        }
        if (!spec.returns.isEmpty()) {
            out.append("\nReturns: ")
                .append(spec.returns)
                .append('\n');
        }
        if (!spec.failures.isEmpty()) {
            // Only the codes, an error says what it means when it happens
            out.append("\nFails with: ")
                .append(String.join(", ", spec.failures.keySet()))
                .append(". docs/commands.md says when.\n");
        }
        if (!spec.example.isEmpty()) {
            out.append(spec.example.contains("\n") ? "\nExamples:\n  " : "\nExample: ")
                .append(spec.example.replace("\n", "\n  "))
                .append('\n');
        }
        String reply = reply(spec);
        if (reply != null) out.append("\nA reply, long lists cut short:\n  ")
            .append(Json.write(((Map<?, ?>) Json.parse(reply)).get("result")))
            .append('\n');
        return out.toString();
    }

    private static String suffix(ArgSpec a) {
        StringBuilder s = new StringBuilder();
        if (a.required) s.append(" Required.");
        if (a.defaultValue != null) s.append(" Default ")
            .append(a.defaultValue)
            .append('.');
        if (!a.choices.isEmpty()) s.append(" One of ")
            .append(String.join(", ", a.choices))
            .append('.');
        return s.toString();
    }

    /** The full reference. Line endings are always \n so the staleness test is stable across platforms. */
    public static String markdown() {
        StringBuilder out = new StringBuilder();
        out.append("# marionette commands\n\n");
        out.append(
            "Generated from `CommandTable`. Do not edit by hand. Run `gradlew generateDocs` after changing it.\n"
                + "`marionette help <command>` prints the same for one command.\n\n"
                + "The replies shown are real ones, with long lists cut short. `expect --path` and `--fields` take paths"
                + " inside `result`,\nsuch as `slots[0].item.count`.\n\n## Index\n");
        for (String group : CommandTable.groups()) {
            out.append("\n**")
                .append(group)
                .append("**\n\n");
            for (CommandSpec spec : CommandTable.ALL) {
                if (spec.group.equals(group)) out.append("- [`")
                    .append(spec.name)
                    .append("`](#")
                    .append(spec.name)
                    .append(") ")
                    .append(oneLine(spec.summary))
                    .append('\n');
            }
        }
        for (String group : CommandTable.groups()) {
            out.append("\n## ")
                .append(group)
                .append('\n');
            for (CommandSpec spec : CommandTable.ALL) {
                if (spec.group.equals(group)) section(out, spec);
            }
        }
        return out.toString();
    }

    /** Up to the first full stop that ends a sentence, not the one in 1.7.10 or world.dat. */
    static String firstSentence(String text) {
        for (int i = 0; i < text.length() - 1; i++) {
            if (text.charAt(i) == '.' && text.charAt(i + 1) == ' ') return text.substring(0, i + 1);
        }
        return text;
    }

    /** The first sentence, or as much of a long one as makes sense by itself. */
    static String oneLine(String summary) {
        String sentence = firstSentence(summary);
        if (sentence.length() <= ONE_LINE) return sentence;
        int cut = sentence.length();
        for (String end : new String[] { ": ", ", ", " (" }) {
            int at = sentence.indexOf(end, SHORTEST_LINE);
            if (at >= 0) cut = Math.min(cut, at);
        }
        return cut == sentence.length() ? sentence : sentence.substring(0, cut) + ".";
    }

    private static void section(StringBuilder out, CommandSpec spec) {
        out.append("\n### `")
            .append(spec.name)
            .append("`\n\n")
            .append(spec.summary)
            .append("\n\nMCP tool: `")
            .append(spec.toolName())
            .append("`\n");
        if (spec.socketThread) out.append("\nAnswered on the socket thread, it never touches game state.\n");
        if (spec.offline)
            out.append("\nThe CLI can answer this from the game folder when the game is not reachable.\n");
        if (spec.cliOnly) out.append("\nAnswered by the CLI itself, no running game needed.\n");
        if (spec.onDedicated) out.append("\nAlso works on a dedicated server.\n");
        if (!spec.args.isEmpty()) {
            out.append("\n| Argument | Type | Required | Default | Description |\n");
            out.append("| --- | --- | --- | --- | --- |\n");
            for (ArgSpec a : spec.args) {
                String type = a.choices.isEmpty() ? a.type.jsonType : String.join(" \\| ", a.choices);
                out.append("| `--")
                    .append(a.name)
                    .append("` | ")
                    .append(type)
                    .append(" | ")
                    .append(a.required ? "yes" : "no")
                    .append(" | ")
                    .append(a.defaultValue == null ? "" : "`" + a.defaultValue + "`")
                    .append(" | ")
                    .append(a.help)
                    .append(" |\n");
            }
        }
        if (!spec.oneOf.isEmpty()) {
            out.append("\nGive ")
                .append(spec.oneOfRequired ? "exactly" : "at most")
                .append(" one of `")
                .append(String.join("`, `", spec.oneOf))
                .append("`.\n");
        }
        if (!spec.returns.isEmpty()) {
            out.append("\nReturns: ")
                .append(spec.returns)
                .append('\n');
        }
        if (!spec.failures.isEmpty()) {
            out.append("\nFails with:\n\n");
            for (Map.Entry<String, String> failure : spec.failures.entrySet()) {
                out.append("- `")
                    .append(failure.getKey())
                    .append("`: ")
                    .append(failure.getValue())
                    .append('\n');
            }
        }
        if (!spec.example.isEmpty()) {
            out.append("\n```bash\n")
                .append(spec.example)
                .append("\n```\n");
        }
        String reply = reply(spec);
        if (reply != null) out.append("\n```json\n")
            .append(reply)
            .append("\n```\n");
    }
}
