package com.gtnewhorizons.marionettenh.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.command.ArgSpec;
import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;
import com.gtnewhorizons.marionettenh.command.Docs;
import com.gtnewhorizons.marionettenh.command.Names;
import com.gtnewhorizons.marionettenh.util.Json;

/** The marionette command line. Prints one JSON object per command and exits non-zero when it says ok:false. */
public final class Main {

    private static final long DEFAULT_TIMEOUT_MS = 30_000;

    private final PrintStream out;
    private String dir;
    /** @client, @server or @folder given before the command, null for --dir and the usual search. */
    private String target;
    private long timeoutMs = DEFAULT_TIMEOUT_MS;
    /** Drive a game another session launched, see Owners. */
    private boolean takeOver;
    /** --fields before the command, for every reply. A command's own --fields wins. */
    private List<String> fields;

    Main(PrintStream out) {
        this.out = out;
    }

    public static void main(String[] argv) throws Exception {
        Budget.start();
        PrintStream utf8 = new PrintStream(System.out, true, "UTF-8");
        System.exit(new Main(utf8).run(Utf8Args.recover(argv)));
    }

    int run(List<String> args) throws Exception {
        if (!args.isEmpty() && asksForHelp(args.get(0))) return help(Collections.emptyList());
        while (!args.isEmpty() && (args.get(0)
            .startsWith("--") || Targets.isTarget(args.get(0)))) {
            if (Targets.isTarget(args.get(0))) {
                target = args.remove(0);
                continue;
            }
            String flag = args.remove(0);
            if ("--take-over".equals(flag)) {
                takeOver = true;
                continue;
            }
            if (args.isEmpty()) return usage("missing value for " + flag);
            String value = args.remove(0);
            if ("--dir".equals(flag)) {
                dir = MsysPaths.toNative(value);
            } else if ("--timeout".equals(flag) || "--stall".equals(flag)) {
                long ms = secondsToMs(value);
                if (ms < 0)
                    return printFailure("bad_args", flag + " needs a number of seconds, 0 or more, got " + value);
                if ("--timeout".equals(flag)) timeoutMs = ms;
                else Connection.stallLimitMs = ms;
            } else if ("--fields".equals(flag)) {
                try {
                    fields = Fields.parse(value);
                } catch (ArgException e) {
                    return printFailure("bad_args", e.getMessage());
                }
            } else {
                return usage("unknown option " + flag);
            }
        }
        if (args.isEmpty()) return usage(null);
        String command = args.remove(0);
        switch (command) {
            case "help":
                return help(args);
            case "docs":
                out.print(Docs.markdown());
                return 0;
            case "session":
                return session(args);
            case "mcp":
                Budget.stop();
                boolean allTools = args.remove("--all-tools");
                if (!args.isEmpty()) return usage("unknown argument for mcp: " + args.get(0));
                return new McpServer(
                    target == null ? dir : new Targets(dir, timeoutMs).dirFor(target),
                    timeoutMs,
                    takeOver,
                    allTools).run();
            default:
                return runOne(command, args);
        }
    }

    /** Seconds as typed to milliseconds, or -1 for anything that isn't a finite number of seconds, 0 or more. */
    static long secondsToMs(String value) {
        try {
            double seconds = Double.parseDouble(value.trim());
            if (Double.isNaN(seconds) || Double.isInfinite(seconds) || seconds < 0) return -1;
            return (long) Math.min(seconds * 1000, 7.0 * 24 * 3600 * 1000);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * What to say about a command that doesn't exist: the nearest names, not the whole usage text, which runs to tens
     * of kilobytes and only buried the mistake.
     */
    static String unknownCommand(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        List<CommandSpec> near = new java.util.ArrayList<>();
        for (CommandSpec spec : CommandTable.ALL) {
            if (Names.score(lower, spec.name) <= 2) near.add(spec);
        }
        near.sort(java.util.Comparator.comparingInt(spec -> Names.score(lower, spec.name)));
        List<String> names = new java.util.ArrayList<>();
        for (CommandSpec spec : near.subList(0, Math.min(near.size(), 5))) names.add(spec.name);
        return "unknown command " + name
            + (names.isEmpty() ? "." : ", did you mean " + String.join(", ", names) + "?")
            + " marionette help lists them all";
    }

    private int usage(String problem) {
        // Only the problem. The whole index on top of a typo buries it, and is a lot for an agent to read.
        if (problem != null) {
            printFailure("usage", problem + ". marionette help lists the options and commands");
            return 2;
        }
        System.err.print(Docs.helpIndex());
        return 2;
    }

    private static boolean asksForHelp(String token) {
        return "--help".equals(token) || "-h".equals(token);
    }

    private int help(List<String> args) {
        if (args.isEmpty()) {
            out.print(Docs.helpIndex());
            return 0;
        }
        List<String> pages = new java.util.ArrayList<>();
        for (String name : args) {
            String page = Docs.helpFor(name);
            if (page == null) return printFailure("unknown_command", unknownCommand(name));
            pages.add(page);
        }
        out.print(String.join("\n", pages));
        return 0;
    }

    /** Turns --name value pairs into raw arguments. A boolean may stand alone. */
    static Map<String, Object> parseArgs(CommandSpec spec, List<String> tokens) {
        Map<String, Object> raw = new LinkedHashMap<>();
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (!token.startsWith("--")) throw new ArgException("unexpected argument: " + token);
            String name = token.substring(2);
            String value = null;
            int equals = name.indexOf('=');
            if (equals >= 0) {
                value = name.substring(equals + 1);
                name = name.substring(0, equals);
            }
            ArgSpec arg = spec.arg(name);
            if (arg == null) throw new ArgException(spec.unknownArgument(name));
            if (value == null) {
                // No argument's name has a space in it, so --server-args "--port 25566" can only be a value
                boolean nextIsValue = i + 1 < tokens.size() && (!tokens.get(i + 1)
                    .startsWith("--")
                    || tokens.get(i + 1)
                        .split("=", 2)[0].indexOf(' ') > 0);
                if (arg.type == ArgSpec.Type.BOOL && !nextIsValue) {
                    value = "true";
                } else if (nextIsValue) {
                    value = tokens.get(++i);
                } else {
                    throw new ArgException("--" + name + " needs a value");
                }
            }
            raw.put(name, value);
        }
        return raw;
    }

    private int runOne(String command, List<String> tokens) throws InterruptedException {
        CommandSpec spec = CommandTable.get(command);
        if (spec == null) return printFailure("unknown_command", unknownCommand(command));
        // Only straight after the command, further on it could be some argument's value
        if (!tokens.isEmpty() && asksForHelp(tokens.get(0))) return help(Collections.singletonList(command));
        Map<String, Object> args;
        List<String> paths;
        try {
            paths = Fields.take(tokens);
            args = spec.validate(parseArgs(spec, tokens));
        } catch (ArgException e) {
            return printFailure("bad_args", e.getMessage());
        }
        if (paths == null) paths = fields;
        if ("expect".equals(command)) return print(Expectations.check(null, args));
        try (Targets targets = new Targets(dir, timeoutMs, takeOver)) {
            targets.streamTo(line -> out.println(Json.write(line)));
            return print(withoutId(Fields.pick(targets.call(target, spec, args), paths)));
        }
    }

    /** The socket's request id is no use to a reader: one command can take several requests. */
    private static Map<String, Object> withoutId(Map<String, Object> reply) {
        Map<String, Object> out = new LinkedHashMap<>(reply);
        out.remove("id");
        return out;
    }

    /** A session's reply, starting with the input line it answers. */
    private static Map<String, Object> numbered(Map<String, Object> reply, long line) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("line", line);
        out.putAll(withoutId(reply));
        return out;
    }

    private int printFailure(String code, String message) {
        return print(failure(code, message));
    }

    private static Map<String, Object> failure(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("ok", Boolean.FALSE);
        reply.put("error", error);
        return reply;
    }

    private int print(Map<String, Object> reply) {
        out.println(Json.write(reply));
        return Boolean.TRUE.equals(reply.get("ok")) ? 0 : 1;
    }

    /**
     * Commands on stdin, replies on stdout, one connection kept open per game. Cheap for an agent that wants to stay
     * attached. A line can start with @client, @server or @folder to aim at another game, and use @target changes
     * where unaimed lines go.
     * <p>
     * It stops at the first command that fails, or expect that doesn't hold, so one miss doesn't turn into a run of
     * failures that all follow from it. An expect straight after a failed command still gets to check it, for a
     * failure the script wants. --keep-going runs on past failures instead.
     */
    private int session(List<String> options) throws IOException, InterruptedException {
        boolean keepGoing = false;
        boolean quiet = false;
        for (String option : options) {
            if ("--keep-going".equals(option)) keepGoing = true;
            else if ("--quiet".equals(option)) quiet = true;
            else return usage("unknown session option " + option + ", it takes --keep-going and --quiet");
        }
        String current = target;
        Map<String, Object> last = null;
        int failures = 0;
        int number = 0;
        int commands = 0;
        long started = System.currentTimeMillis();
        try (Targets targets = new Targets(dir, timeoutMs, takeOver);
            BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            targets.streamTo(watched -> out.println(Json.write(watched)));
            String pending = null;
            while (true) {
                String line = pending != null ? pending : stdin.readLine();
                pending = null;
                if (line == null) break;
                number++;
                // A # line is a comment, so a saved script can say what its steps are for
                if (line.trim()
                    .startsWith("#")) continue;
                List<String> tokens = tokenize(line);
                if (tokens.isEmpty()) continue;
                if (Budget.roomMs() <= 0) return outOfTime(number, line, current, stdin);
                commands++;
                String target = Targets.isTarget(tokens.get(0)) ? tokens.remove(0) : current;
                int failed;
                boolean wasExpect = false;
                List<String> paths = null;
                String badFields = null;
                try {
                    paths = Fields.take(tokens);
                } catch (ArgException e) {
                    badFields = e.getMessage();
                }
                // A quiet session prints a reply only when it failed or the line asked for some of it.
                Emitter printer = quiet && paths == null ? this::quietly : this::print;
                long at = number;
                Emitter emitter = reply -> printer.emit(numbered(reply, at));
                if (paths == null) paths = fields;
                if (badFields != null) {
                    failed = print(numbered(last = failure("bad_args", badFields), at));
                } else if (tokens.isEmpty()) {
                    failed = print(numbered(last = failure("bad_args", "no command after " + target), at));
                } else {
                    String command = tokens.remove(0);
                    if ("exit".equals(command) || "quit-session".equals(command)) {
                        commands--;
                        return finish(quiet, commands, failures, started);
                    }
                    CommandSpec spec = CommandTable.get(command);
                    // use @target is the directive. use on its own or with --ticks is the right click command.
                    if ("use".equals(command) && !tokens.isEmpty() && Targets.isTarget(tokens.get(0))) {
                        if (tokens.size() != 1) {
                            failed = print(
                                numbered(
                                    last = failure("bad_args", "use @client, use @server or use @<game folder>"),
                                    at));
                        } else {
                            current = tokens.get(0);
                            Map<String, Object> result = new LinkedHashMap<>();
                            result.put("target", current);
                            result.put("dir", String.valueOf(Connection.findGameDir(targets.dirFor(current))));
                            failed = emitter.emit(Launcher.success(result));
                        }
                    } else if (spec == null) {
                        failed = emitter.emit(last = failure("unknown_command", unknownCommand(command)));
                    } else {
                        Map<String, Object> args = null;
                        String badArgs = null;
                        try {
                            args = spec.validate(parseArgs(spec, tokens));
                        } catch (ArgException e) {
                            badArgs = e.getMessage();
                        }
                        if (args == null) {
                            failed = emitter.emit(last = failure("bad_args", badArgs));
                        } else if ("expect".equals(command)) {
                            // Checks the reply before it and leaves that as the last reply, so several expects can
                            // look at it.
                            wasExpect = true;
                            Map<String, Object> checked = Expectations.check(last, args);
                            targets.addContext(target, checked);
                            failed = emitter.emit(Fields.pick(checked, paths));
                        } else {
                            last = targets.call(target, spec, args);
                            failed = emitter.emit(Fields.pick(last, paths));
                        }
                    }
                }
                if (failed == 0) continue;
                if (!wasExpect) {
                    // The script may expect this failure, so an expect right after it has the last word.
                    pending = stdin.readLine();
                    if (pending != null && isExpect(pending)) continue;
                }
                failures++;
                if (keepGoing) continue;
                return stopped(number, line);
            }
        }
        return finish(quiet, commands, failures, started);
    }

    private interface Emitter {

        int emit(Map<String, Object> reply);
    }

    /** The trouble screen a quiet session last printed, so a death prints once rather than on every line after it. */
    private Object quietTrouble;

    /**
     * Prints a reply only when it failed, brought an alert, or shows a trouble screen it hasn't shown yet, and says how
     * it went either way. Before, an ok reply was never printed, so a death mid-session went unseen until something
     * failed.
     */
    private int quietly(Map<String, Object> reply) {
        Object trouble = reply.get("trouble");
        boolean newTrouble = trouble != null && !trouble.equals(quietTrouble);
        quietTrouble = trouble;
        if (Boolean.TRUE.equals(reply.get("ok")) && reply.get("alerts") == null && !newTrouble) return 0;
        return print(reply);
    }

    /** The end of a session. A quiet one ends with a line saying how many commands ran and failed. */
    private int finish(boolean quiet, int commands, int failures, long started) {
        if (quiet) {
            double seconds = Math.round((System.currentTimeMillis() - started) / 100.0) / 10.0;
            if (failures == 0) {
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("commands", (long) commands);
                result.put("seconds", seconds);
                print(Launcher.success(result));
            } else {
                Map<String, Object> reply = failure(
                    "session_failed",
                    failures + " of " + commands + " commands failed, their replies are above");
                Map<String, Object> error = (Map<String, Object>) reply.get("error");
                error.put("failures", (long) failures);
                error.put("commands", (long) commands);
                error.put("seconds", seconds);
                print(reply);
            }
        }
        return failures > 0 ? 1 : 0;
    }

    /**
     * A session that has used all the time a Bash call gets stops before the next line, rather than be killed in the
     * middle of one. The lines it didn't run come back in rest, as far as they are already there to read.
     */
    private int outOfTime(int number, String line, String current, BufferedReader stdin) throws IOException {
        List<String> rest = new ArrayList<>();
        // Where a use line before it sent the ones that don't say
        if (current != null && !current.equals(target)) rest.add("use " + current);
        long more = 0;
        rest.add(line);
        while (stdin.ready()) {
            String next = stdin.readLine();
            if (next == null) break;
            if (next.trim()
                .isEmpty()) continue;
            if (rest.size() < 200) rest.add(next);
            else more++;
        }
        Map<String, Object> reply = failure(
            "out_of_time",
            "stopped before line " + number
                + ", this session has used its "
                + Budget.usedSeconds()
                + "s ("
                + Budget.why()
                + "). Nothing from that line on ran, run the lines in rest in another call");
        Map<String, Object> error = (Map<String, Object>) reply.get("error");
        error.put("line", (long) number);
        error.put("rest", rest);
        // Too many to repeat, they follow the last one in rest
        if (more > 0) error.put("moreLines", more);
        print(reply);
        return 1;
    }

    /** Whether a session line is an expect, which may be checking that the command before it failed. */
    static boolean isExpect(String line) {
        List<String> tokens = tokenize(line);
        if (!tokens.isEmpty() && Targets.isTarget(tokens.get(0))) tokens.remove(0);
        return !tokens.isEmpty() && "expect".equals(tokens.get(0));
    }

    /** The last line a session prints when it stops at a failure. */
    private int stopped(int number, String line) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", "session_stopped");
        error.put(
            "message",
            "stopped at line " + number
                + " because it failed, nothing after it ran. session --keep-going runs on past failures");
        error.put("line", (long) number);
        error.put("command", line.trim());
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("ok", Boolean.FALSE);
        reply.put("error", error);
        print(reply);
        return 1;
    }

    /**
     * Splits on spaces, with double quotes grouping. Single quotes group too and keep double ones inside as they are,
     * so an example written for a shell works as a session line. Only around a whole argument, which leaves the
     * apostrophe in a word alone.
     */
    static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean any = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            int close = c == '\'' && !inQuotes && !any ? closingQuote(line, i) : -1;
            if (close > 0) {
                current.append(line, i + 1, close);
                any = true;
                i = close;
            } else if (c == '"') {
                inQuotes = !inQuotes;
                any = true;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (any) tokens.add(current.toString());
                current.setLength(0);
                any = false;
            } else {
                current.append(c);
                any = true;
            }
        }
        if (any) tokens.add(current.toString());
        return tokens;
    }

    /** Where the single quote opened at this index ends its argument, or -1 when it never does. */
    private static int closingQuote(String line, int open) {
        for (int i = open + 1; i < line.length(); i++) {
            boolean ends = i + 1 == line.length() || Character.isWhitespace(line.charAt(i + 1));
            if (line.charAt(i) == '\'' && ends) return i;
        }
        return -1;
    }
}
