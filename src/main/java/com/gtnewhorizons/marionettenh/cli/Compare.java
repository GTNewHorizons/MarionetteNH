package com.gtnewhorizons.marionettenh.cli;

import java.io.Closeable;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/**
 * Runs one command on two servers in turns and compares every number in the replies. Each server is frozen while the
 * other one works, and each round gives one ratio, so whatever slows the computer down for a while hits both sides.
 */
final class Compare {

    private static final int MIN_ROUNDS = 3;
    /** Ticks the server that is behind may be stepped, about what one that came up five minutes later lacks. */
    private static final long MAX_CATCH_UP = 6000;
    private static final double CATCH_UP_SECONDS = 30;
    /** Two-sided 95% quantiles of the t distribution, by degrees of freedom from 1. */
    private static final double[] T = { 12.706, 4.303, 3.182, 2.776, 2.571, 2.447, 2.365, 2.306, 2.262, 2.228, 2.201,
        2.179, 2.160, 2.145, 2.131, 2.120, 2.110, 2.101, 2.093, 2.086, 2.080, 2.074, 2.069, 2.064, 2.060, 2.056, 2.052,
        2.048, 2.045, 2.042 };
    private static final double T_MANY = 1.96;
    static final String LAUNCH_NOTE = "percentLow to percentHigh is only about these two launches. The same server"
        + " launched twice can differ by up to 10 percent, so relaunch both to confirm a small difference";

    /** Runs a command on one of the two servers. */
    interface Caller {

        Map<String, Object> call(String target, CommandSpec spec, Map<String, Object> args) throws InterruptedException;
    }

    /** Has a server unfreeze by itself once what this returns is closed, or this process is gone. */
    interface Guard {

        Closeable unfreezeOnExit(String target) throws IOException;
    }

    /** A command failed on one side, which ends the comparison with that reply. */
    private static final class FailedException extends Exception {

        private static final long serialVersionUID = 1L;

        final transient Map<String, Object> reply;

        FailedException(String side, String command, Map<String, Object> reply) {
            this.reply = new LinkedHashMap<>(reply);
            Map<String, Object> error = new LinkedHashMap<>();
            if (reply.get("error") instanceof Map<?, ?>given) {
                given.forEach((key, value) -> error.put(String.valueOf(key), value));
            }
            error.put("message", command + " on " + side + ": " + error.get("message"));
            error.put("side", side);
            this.reply.put("error", error);
        }
    }

    private static final class Side {

        final String name;
        final String target;
        final List<Map<String, Double>> rounds = new ArrayList<>();
        /** Null when it was frozen already, and stays so. */
        Closeable guard;

        Side(String name, String target) {
            this.name = name;
            this.target = target.startsWith("@") ? target : "@" + target;
        }
    }

    private final Caller caller;
    private final Guard guard;
    private final Side old;
    private final Side fresh;
    private final List<Object> notes = new ArrayList<>();
    private final Set<String> noted = new HashSet<>();

    private Compare(Caller caller, Guard guard, String old, String fresh) {
        this.caller = caller;
        this.guard = guard;
        this.old = new Side("old", old);
        this.fresh = new Side("new", fresh);
    }

    static Map<String, Object> run(Map<String, Object> args, Caller caller, Guard guard) throws InterruptedException {
        List<String> tokens = Main.tokenize((String) args.get("command"));
        CommandSpec spec = tokens.isEmpty() ? null : CommandTable.get(tokens.remove(0));
        if (spec == null) return Launcher.failure("bad_args", "command takes one of Marionette's commands");
        if (spec.cliOnly || !spec.onDedicated) {
            return Launcher.failure("bad_args", spec.name + " doesn't run on a server, so there's nothing to compare");
        }
        if ("perf".equals(spec.name)) {
            return Launcher.failure(
                "bad_args",
                "both servers are frozen, and perf only measures one that runs. tick-step --ticks 200 times its ticks");
        }
        List<String> paths;
        Map<String, Object> commandArgs;
        try {
            paths = Fields.take(tokens);
            commandArgs = spec.validate(Main.parseArgs(spec, tokens));
        } catch (ArgException e) {
            return Launcher.failure("bad_args", "in command: " + e.getMessage());
        }
        Compare compare = new Compare(caller, guard, (String) args.get("old"), (String) args.get("new"));
        try {
            return compare.measure(spec, commandArgs, paths, args);
        } catch (FailedException e) {
            return e.reply;
        } finally {
            compare.release();
        }
    }

    private Map<String, Object> measure(CommandSpec spec, Map<String, Object> commandArgs, List<String> paths,
        Map<String, Object> args) throws FailedException, InterruptedException {
        long started = System.nanoTime();
        double limit = ((Number) args.get("timeout")).doubleValue();
        int wanted = ((Number) args.get("rounds")).intValue();
        Map<?, ?> oldHello = call(old, "hello");
        Map<?, ?> newHello = call(fresh, "hello");
        if (Objects.equals(oldHello.get("pid"), newHello.get("pid"))) {
            return Launcher.failure("bad_args", "old and new are the same game");
        }
        for (Map<?, ?> hello : Arrays.asList(oldHello, newHello)) {
            if (!"server".equals(hello.get("side"))) {
                return Launcher.failure("bad_args", hello.get("gameDir") + " is a client, compare takes two servers");
            }
        }
        noteSwaps(old, oldHello);
        noteSwaps(fresh, newHello);
        freeze(old, oldHello);
        freeze(fresh, newHello);
        alignWorlds();

        // The first round compiles scripts and warms the code up, so it doesn't count
        double longest = 0;
        int counted = 0;
        for (int round = 0; round <= wanted; round++) {
            double before = seconds(started);
            if (round > 0 && before + longest > limit) break;
            Side first = round % 2 == 0 ? old : fresh;
            for (Side side : Arrays.asList(first, first == old ? fresh : old)) {
                Map<String, Object> reply = caller.call(side.target, spec, commandArgs);
                if (!Boolean.TRUE.equals(reply.get("ok"))) throw new FailedException(side.name, spec.name, reply);
                Map<String, Double> numbers = new LinkedHashMap<>();
                collect(
                    "",
                    Fields.pick(reply, paths)
                        .get("result"),
                    numbers);
                if (round > 0) side.rounds.add(numbers);
            }
            if (round > 0) counted++;
            longest = Math.max(longest, seconds(started) - before);
        }
        if (counted < MIN_ROUNDS) {
            return Launcher.failure(
                "too_slow",
                "only " + counted
                    + " rounds fit in "
                    + limit
                    + "s, and it takes "
                    + MIN_ROUNDS
                    + ". Give it a longer --timeout or the command less to do");
        }
        noteWorlds("After the last round");

        Map<String, Object> out = new LinkedHashMap<>();
        notes.add(LAUNCH_NOTE);
        out.put("notes", notes);
        out.put("rounds", (long) counted);
        out.put("seconds", round(seconds(started), 1));
        addNumbers(out, Boolean.TRUE.equals(args.get("values")));
        return Launcher.success(out);
    }

    private static double seconds(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1e9;
    }

    private Map<?, ?> call(Side side, String command, Object... args) throws FailedException, InterruptedException {
        CommandSpec spec = CommandTable.get(command);
        Map<String, Object> raw = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) raw.put((String) args[i], args[i + 1]);
        Map<String, Object> reply = caller.call(side.target, spec, spec.validate(raw));
        if (reply.get("result") instanceof Map<?, ?>result) return result;
        throw new FailedException(side.name, command, reply);
    }

    // ---- making the two alike ----

    private void noteSwaps(Side side, Map<?, ?> hello) {
        if (hello.get("hotswap") instanceof Map<?, ?>status && status.get("swapped") instanceof Number swapped
            && swapped.longValue() > 0) {
            notes.add(
                side.name + " has "
                    + swapped
                    + " hot swapped classes. Their code starts cold, and on Java 8 all of the game gets slower");
        }
    }

    private void freeze(Side side, Map<?, ?> hello) throws FailedException, InterruptedException {
        if (Boolean.TRUE.equals(hello.get("frozen"))) return;
        call(side, "tick-freeze");
        try {
            side.guard = guard.unfreezeOnExit(side.target);
        } catch (IOException e) {
            side.guard = () -> {};
            notes.add(side.name + " stays frozen if this gets killed: " + e.getMessage());
        }
    }

    /** Leaves each server running or frozen as it was. */
    private void release() throws InterruptedException {
        for (Side side : Arrays.asList(old, fresh)) {
            if (side.guard == null) continue;
            CommandSpec unfreeze = CommandTable.get("tick-unfreeze");
            caller.call(side.target, unfreeze, unfreeze.validate(new LinkedHashMap<>()));
            try {
                side.guard.close();
            } catch (IOException e) {
                // Closed either way
            }
        }
    }

    /** Steps the server that is behind until both worlds are on the same tick, when that isn't too far. */
    private void alignWorlds() throws FailedException, InterruptedException {
        long ahead = worldTime(worlds(old)) - worldTime(worlds(fresh));
        if (ahead != 0 && Math.abs(ahead) <= MAX_CATCH_UP) {
            Side behind = ahead < 0 ? old : fresh;
            try {
                call(behind, "tick-step", "ticks", Math.abs(ahead), "timeout", CATCH_UP_SECONDS);
            } catch (FailedException e) {
                // Too slow to get there. The note below says how far apart they still are
            }
        }
        noteWorlds("Before the first round");
    }

    private List<?> worlds(Side side) throws FailedException, InterruptedException {
        return call(side, "state").get("worlds") instanceof List<?>worlds ? worlds : Collections.emptyList();
    }

    private static long worldTime(List<?> worlds) {
        return worlds.isEmpty() ? 0 : ((Number) ((Map<?, ?>) worlds.get(0)).get("time")).longValue();
    }

    /**
     * What differs between the worlds, as different worlds give different numbers whatever the jars. Later calls only
     * note what was alike before.
     */
    private void noteWorlds(String when) throws FailedException, InterruptedException {
        List<?> ours = worlds(old);
        List<?> theirs = worlds(fresh);
        long apart = Math.abs(worldTime(theirs) - worldTime(ours));
        if (apart != 0) note("time", when + " the worlds were " + apart + " ticks apart");
        Map<Object, Map<?, ?>> byDimension = new LinkedHashMap<>();
        for (Object world : theirs) byDimension.put(((Map<?, ?>) world).get("dimension"), (Map<?, ?>) world);
        for (Object world : ours) {
            Map<?, ?> row = (Map<?, ?>) world;
            String dimension = "dimension " + row.get("dimension");
            Map<?, ?> other = byDimension.remove(row.get("dimension"));
            if (other == null) {
                note(dimension, when + " only old had " + dimension + " loaded");
                continue;
            }
            for (String what : new String[] { "tileEntities", "entities" }) {
                if (Objects.equals(row.get(what), other.get(what))) continue;
                note(
                    dimension + what,
                    when + " "
                        + dimension
                        + " had "
                        + row.get(what)
                        + " "
                        + what
                        + " on old and "
                        + other.get(what)
                        + " on new");
            }
        }
        for (Object dimension : byDimension.keySet()) {
            note("dimension " + dimension, when + " only new had dimension " + dimension + " loaded");
        }
    }

    private void note(String about, String text) {
        if (noted.add(about)) notes.add(text);
    }

    // ---- the numbers ----

    /** Every number in a reply by its path. A list of numbers counts as its mean. */
    static void collect(String path, Object value, Map<String, Double> out) {
        if (value instanceof Number number) {
            out.put(path, number.doubleValue());
        } else if (value instanceof Map<?, ?>map) {
            map.forEach((key, item) -> collect(path.isEmpty() ? String.valueOf(key) : path + "." + key, item, out));
        } else if (value instanceof List<?>list && !list.isEmpty()) {
            double total = 0;
            boolean numbers = true;
            for (Object item : list) {
                if (item instanceof Number number) total += number.doubleValue();
                else numbers = false;
            }
            if (numbers) out.put(path, total / list.size());
            else for (int i = 0; i < list.size(); i++) collect(path + "[" + i + "]", list.get(i), out);
        }
    }

    private void addNumbers(Map<String, Object> out, boolean withValues) {
        Map<String, Object> changes = new LinkedHashMap<>();
        List<Object> same = new ArrayList<>();
        List<Object> notOnBoth = new ArrayList<>();
        Map<String, Double> names = new LinkedHashMap<>();
        for (Side side : Arrays.asList(old, fresh)) side.rounds.forEach(names::putAll);
        for (String name : names.keySet()) {
            List<Double> before = values(old, name);
            List<Double> after = values(fresh, name);
            if (before == null || after == null) {
                notOnBoth.add(name);
            } else if (before.equals(after)) {
                same.add(name);
            } else {
                Map<String, Object> change = change(before, after);
                if (withValues) {
                    change.put("oldValues", before);
                    change.put("newValues", after);
                }
                changes.put(name, change);
            }
        }
        out.put("changes", changes);
        if (!same.isEmpty()) out.put("same", same);
        if (!notOnBoth.isEmpty()) out.put("notInEveryReply", notOnBoth);
    }

    /** One per round, or null when a round lacks it. */
    private static List<Double> values(Side side, String name) {
        List<Double> out = new ArrayList<>();
        for (Map<String, Double> round : side.rounds) {
            Double value = round.get(name);
            if (value == null) return null;
            out.add(value);
        }
        return out;
    }

    /**
     * The medians, and how much new differs from old with the 95% interval of that over the rounds. In percent, or in
     * the number's own unit when some value isn't above zero and there's no ratio.
     */
    static Map<String, Object> change(List<Double> before, List<Double> after) {
        boolean ratios = Collections.min(before) > 0 && Collections.min(after) > 0;
        int count = before.size();
        double[] steps = new double[count];
        double mean = 0;
        for (int i = 0; i < count; i++) {
            steps[i] = ratios ? Math.log(after.get(i) / before.get(i)) : after.get(i) - before.get(i);
            mean += steps[i] / count;
        }
        double squares = 0;
        for (double step : steps) squares += (step - mean) * (step - mean);
        double quantile = count - 1 <= T.length ? T[count - 2] : T_MANY;
        double margin = quantile * Math.sqrt(squares / (count - 1) / count);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("old", significant(median(before)));
        out.put("new", significant(median(after)));
        String[] keys = ratios ? new String[] { "percent", "percentLow", "percentHigh" }
            : new String[] { "difference", "differenceLow", "differenceHigh" };
        double[] ends = { mean, mean - margin, mean + margin };
        for (int i = 0; i < keys.length; i++) {
            out.put(keys[i], ratios ? round(Math.expm1(ends[i]) * 100, 2) : significant(ends[i]));
        }
        return out;
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int count = sorted.size();
        return (sorted.get((count - 1) / 2) + sorted.get(count / 2)) / 2;
    }

    private static double round(double value, int decimals) {
        double scale = Math.pow(10, decimals);
        return Math.round(value * scale) / scale;
    }

    /** Five digits, whatever the size of the number. */
    private static double significant(double value) {
        if (value == 0 || Double.isNaN(value) || Double.isInfinite(value)) return value;
        return new BigDecimal(value).round(new MathContext(5))
            .doubleValue();
    }
}
