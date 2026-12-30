package com.gtnewhorizons.marionettenh.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;

/** One row of the command table. Help, argument checks, docs and MCP tools are all derived from this. */
public final class CommandSpec {

    public final String name;
    public final String group;
    public final String summary;
    public final String returns;
    /** Failures worth knowing about beforehand, code to what it means. */
    public final Map<String, String> failures;
    public final List<ArgSpec> args;
    /** At most one, or exactly one when oneOfRequired, of these argument names may be given. */
    public final List<String> oneOf;
    public final boolean oneOfRequired;
    /** Answered on the socket thread. Only for commands that never touch game state. */
    public final boolean socketThread;
    /** The CLI can answer this by reading the game folder when the game is gone or hung. */
    public final boolean offline;
    /** Answered by the CLI alone, for when the game isn't up yet or is about to go away. */
    public final boolean cliOnly;
    /** Also works on a dedicated server, not just in a client. */
    public final boolean onDedicated;
    public final String example;

    private CommandSpec(Builder b) {
        name = b.name;
        group = b.group;
        summary = b.summary;
        returns = b.returns;
        failures = Collections.unmodifiableMap(new LinkedHashMap<>(b.failures));
        args = Collections.unmodifiableList(new ArrayList<>(b.args));
        oneOf = Collections.unmodifiableList(new ArrayList<>(b.oneOf));
        oneOfRequired = b.oneOfRequired;
        socketThread = b.socketThread;
        offline = b.offline;
        cliOnly = b.cliOnly;
        onDedicated = b.onDedicated;
        example = b.example;
    }

    public static Builder of(String name, String group, String summary) {
        return new Builder(name, group, summary);
    }

    public ArgSpec arg(String argName) {
        for (ArgSpec a : args) {
            if (a.name.equals(argName)) return a;
        }
        return null;
    }

    /** The name MCP clients see. MCP tool names may not contain dashes on some clients. */
    public String toolName() {
        return name.replace('-', '_');
    }

    /**
     * What to say about an argument that doesn't exist: the ones there are, the nearest first. Guessing the name of an
     * argument was the commonest mistake in a whole test job, and the answer was a trip to the docs each time.
     */
    public String unknownArgument(String key) {
        if ("dir".equals(key)) return "--dir goes before the command: marionette --dir <game folder> " + name;
        if (args.isEmpty()) return "unknown argument --" + key + " for " + name + ", which takes none";
        String typed = key.toLowerCase(java.util.Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (ArgSpec a : args) names.add(a.name);
        names.sort(java.util.Comparator.comparingInt(option -> Names.score(typed, option)));
        StringBuilder out = new StringBuilder("unknown argument --").append(key)
            .append(" for ")
            .append(name);
        if (Names.score(typed, names.get(0)) <= 2) out.append(", did you mean --")
            .append(names.get(0))
            .append('?');
        else out.append('.');
        return out.append(" It takes --")
            .append(String.join(", --", names))
            .toString();
    }

    /** Checks raw arguments against this spec and returns them coerced, with defaults filled in. */
    public Map<String, Object> validate(Map<String, Object> raw) {
        for (String key : raw.keySet()) {
            if (arg(key) == null) {
                throw new ArgException(unknownArgument(key));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (ArgSpec a : args) {
            Object value = raw.get(a.name);
            if (value == null) {
                if (a.required) throw new ArgException("missing required argument '" + a.name + "' for " + name);
                if (a.defaultValue != null) out.put(a.name, a.coerce(a.defaultValue));
            } else {
                out.put(a.name, a.coerce(value));
            }
        }
        if (!oneOf.isEmpty()) {
            List<String> given = new ArrayList<>();
            for (String option : oneOf) {
                // An argument at its own default, as a caller that filled the defaults in sends it, wasn't given.
                Object value = out.get(option);
                ArgSpec spec = arg(option);
                if (raw.get(option) != null
                    && !(spec.defaultValue != null && value.equals(spec.coerce(spec.defaultValue)))) {
                    given.add(option);
                }
            }
            if (given.size() > 1) {
                throw new ArgException(name + " takes only one of " + oneOf + ", got " + given);
            }
            if (oneOfRequired && given.isEmpty()) {
                throw new ArgException(name + " needs one of " + oneOf);
            }
        }
        return out;
    }

    /** JSON Schema for the arguments, the shape MCP wants for a tool's inputSchema. */
    public Map<String, Object> inputSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (ArgSpec a : args) {
            Map<String, Object> property = new LinkedHashMap<>();
            property.put("type", a.type.jsonType);
            property.put("description", a.help);
            if (!a.choices.isEmpty()) property.put("enum", a.choices);
            if (a.defaultValue != null) property.put("default", a.defaultValue);
            if (a.min != null) property.put("minimum", a.min);
            if (a.max != null) property.put("maximum", a.max);
            properties.put(a.name, property);
            if (a.required) required.add(a.name);
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) schema.put("required", required);
        schema.put("additionalProperties", Boolean.FALSE);
        return schema;
    }

    public static final class Builder {

        private final String name;
        private final String group;
        private final String summary;
        private String returns = "";
        private String example = "";
        private final Map<String, String> failures = new LinkedHashMap<>();
        private final List<ArgSpec> args = new ArrayList<>();
        private final List<String> oneOf = new ArrayList<>();
        private boolean oneOfRequired;
        private boolean socketThread;
        private boolean offline;
        private boolean cliOnly;
        private boolean onDedicated;

        private Builder(String name, String group, String summary) {
            this.name = name;
            this.group = group;
            this.summary = summary;
        }

        public Builder returns(String text) {
            returns = text;
            return this;
        }

        public Builder fails(String code, String when) {
            failures.put(code, when);
            return this;
        }

        /** Called again, the examples go one a line. */
        public Builder example(String text) {
            example = example.isEmpty() ? text : example + "\n" + text;
            return this;
        }

        public Builder arg(ArgSpec spec) {
            args.add(spec);
            return this;
        }

        public Builder args(ArgSpec... specs) {
            args.addAll(Arrays.asList(specs));
            return this;
        }

        public Builder atMostOneOf(String... names) {
            oneOf.addAll(Arrays.asList(names));
            return this;
        }

        public Builder exactlyOneOf(String... names) {
            oneOf.addAll(Arrays.asList(names));
            oneOfRequired = true;
            return this;
        }

        public Builder socketThread() {
            socketThread = true;
            return this;
        }

        public Builder offline() {
            offline = true;
            return this;
        }

        public Builder cliOnly() {
            cliOnly = true;
            return this;
        }

        public Builder onDedicated() {
            onDedicated = true;
            return this;
        }

        public CommandSpec build() {
            return new CommandSpec(this);
        }
    }
}
