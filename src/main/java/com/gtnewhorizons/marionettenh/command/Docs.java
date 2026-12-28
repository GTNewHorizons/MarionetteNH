package com.gtnewhorizons.marionettenh.command;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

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

    public static String helpIndex() {
        StringBuilder out = new StringBuilder();
        out.append("marionette: drive a running GTNH client over its control socket\n\n");
        out.append(
            "Usage: marionette [--dir GAME_DIR] [--timeout SECONDS] [--stall SECONDS] [--take-over] [--fields PATHS] [@TARGET] <command> [--arg value ...]\n");
        out.append("       --fields player.x,screen, before the command or among its args, prints only those values\n");
        out.append("       of an ok reply, paths as expect takes them. A failure always prints whole.\n");
        out.append(
            "       marionette session     read commands from stdin, one JSON reply per line. It stops at the\n");
        out.append("       first failure, --keep-going runs on. --quiet prints only failures, lines with --fields\n");
        out.append("       and a last line with how many commands ran. Lines starting with # are comments.\n");
        out.append(
            "       MARIONETTE_MAX_BLOCK_SECONDS is the longest one run may block, for whoever runs it with a\n");
        out.append("       time limit of their own: launch and wait-for then answer still_waiting with the commands\n");
        out.append("       to carry on, a default --timeout shrinks to fit, and anything else that would block\n");
        out.append("       longer is refused with too_long. 0 is no limit. Under Claude Code it is 110 unless set,\n");
        out.append("       otherwise there is none.\n");
        out.append("       @client, @server or @GAME_DIR picks the game, also at the start of a session line.\n");
        out.append("       In a session, use @TARGET changes where lines without one go.\n");
        out.append(
            "       With MARIONETTE_SESSION set (Claude Code sessions have a name anyway) a game belongs to the\n");
        out.append("       session that launched it. Others are refused unless they pass --take-over, and launch\n");
        out.append("       --instance NAME starts a game of their own next to it.\n");
        out.append("       marionette mcp         serve the command table over MCP on stdio\n");
        out.append("       marionette help [command]\n");
        for (String group : CommandTable.groups()) {
            out.append('\n')
                .append(group)
                .append(":\n");
            for (CommandSpec spec : CommandTable.ALL) {
                if (spec.group.equals(group)) {
                    out.append(String.format(Locale.ROOT, "  %-16s %s%n", spec.name, spec.summary));
                }
            }
        }
        return out.toString();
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
                out.append(String.format(Locale.ROOT, "  --%-14s %s%s%n", a.name, a.help, suffix(a)));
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
            out.append("\nFails with:\n");
            for (Map.Entry<String, String> failure : spec.failures.entrySet()) {
                out.append("  ")
                    .append(failure.getKey())
                    .append(": ")
                    .append(failure.getValue())
                    .append('\n');
            }
        }
        if (!spec.example.isEmpty()) {
            out.append(spec.example.contains("\n") ? "\nExamples:\n  " : "\nExample: ")
                .append(spec.example.replace("\n", "\n  "))
                .append('\n');
        }
        String reply = reply(spec);
        if (reply != null) out.append("\nA reply, long lists cut short:\n  ")
            .append(reply.replace("\n", "\n  "))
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
