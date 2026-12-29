package com.gtnewhorizons.marionettenh.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.command.table.ActSpecs;
import com.gtnewhorizons.marionettenh.command.table.Ae2Specs;
import com.gtnewhorizons.marionettenh.command.table.CodeSpecs;
import com.gtnewhorizons.marionettenh.command.table.DumpSpecs;
import com.gtnewhorizons.marionettenh.command.table.GregTechSpecs;
import com.gtnewhorizons.marionettenh.command.table.ObserveSpecs;
import com.gtnewhorizons.marionettenh.command.table.OcSpecs;
import com.gtnewhorizons.marionettenh.command.table.ProfileSpecs;
import com.gtnewhorizons.marionettenh.command.table.QuestSpecs;
import com.gtnewhorizons.marionettenh.command.table.RenderSpecs;
import com.gtnewhorizons.marionettenh.command.table.SessionSpecs;
import com.gtnewhorizons.marionettenh.command.table.TimeSpecs;
import com.gtnewhorizons.marionettenh.command.table.WorldSpecs;

/**
 * The one table of commands. The CLI's help and argument checks, the socket's validation, docs/commands.md and the MCP
 * tools are all generated from it, so a row in its group's class in table/ and a handler in GameCommands or
 * ServerCommands is all a command needs.
 */
public final class CommandTable {

    public static final String SESSION = "Session";
    public static final String OBSERVE = "Observe";
    public static final String ACT = "Act";
    public static final String TIME = "Time";
    public static final String WORLD = "World";
    public static final String GREGTECH = "GregTech";
    public static final String AE2 = "AE2";
    public static final String CODE = "Code";
    public static final String PROFILE = "Profile";
    public static final String DUMP = "Dump";
    public static final String RENDER = "Render";
    public static final String QUESTS = "Quests";

    /** Every command, group by group. A new one goes in its group's class in table/. */
    public static final List<CommandSpec> ALL = all();

    private static final Map<String, CommandSpec> BY_NAME = new LinkedHashMap<>();

    static {
        for (CommandSpec spec : ALL) {
            if (BY_NAME.put(spec.name, spec) != null) {
                throw new IllegalStateException("duplicate command " + spec.name);
            }
        }
    }

    private CommandTable() {}

    private static List<CommandSpec> all() {
        List<CommandSpec> all = new ArrayList<>();
        all.addAll(SessionSpecs.ALL);
        all.addAll(ObserveSpecs.ALL);
        all.addAll(ActSpecs.ALL);
        all.addAll(TimeSpecs.ALL);
        all.addAll(WorldSpecs.ALL);
        all.addAll(GregTechSpecs.ALL);
        all.addAll(Ae2Specs.ALL);
        all.addAll(OcSpecs.ALL);
        all.addAll(QuestSpecs.ALL);
        all.addAll(CodeSpecs.ALL);
        all.addAll(ProfileSpecs.ALL);
        all.addAll(RenderSpecs.ALL);
        all.addAll(DumpSpecs.ALL);
        return Collections.unmodifiableList(all);
    }

    /** A week. No wait is meant to be longer, and adding to Long.MAX_VALUE wraps round to a deadline long gone. */
    public static final long MAX_WAIT_MS = 7L * 24 * 3600 * 1000;

    /**
     * How long a command says it will take, beyond the default wait for a reply. perf and profile run for seconds,
     * others
     * have a timeout.
     */
    public static long ownWaitMs(Map<String, Object> args) {
        long wait = 0;
        for (String name : new String[] { "timeout", "seconds" }) {
            Object value = args.get(name);
            if (value instanceof Number) wait = Math.max(wait, (long) (((Number) value).doubleValue() * 1000));
        }
        // Callers add their own grace to it, so keep well clear of overflowing into a deadline in the past.
        return Math.min(wait, MAX_WAIT_MS);
    }

    public static CommandSpec get(String name) {
        return BY_NAME.get(name);
    }

    /** Groups in table order. */
    public static List<String> groups() {
        List<String> groups = new ArrayList<>();
        for (CommandSpec spec : ALL) {
            if (!groups.contains(spec.group)) groups.add(spec.group);
        }
        return groups;
    }
}
