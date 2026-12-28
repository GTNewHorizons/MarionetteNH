package com.gtnewhorizons.marionettenh.cli.script;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.gtnewhorizons.marionettenh.cli.Connection;

/** The classes of a running game as it has them, after its coremods and mixins. Names have slashes. */
class GameClasses {

    /** Not in the command table, since only the compiler has a use for it. */
    private static final String COMMAND = "class-files";
    private static final long TIMEOUT_MS = 60_000;

    private final Connection game;
    private final Map<String, List<String>> packages = new HashMap<>();
    private final Map<String, byte[]> files = new HashMap<>();
    private final Map<String, ClassNames> parsed = new HashMap<>();

    GameClasses(Connection game) {
        this.game = game;
    }

    List<String> list(String packageName) throws IOException {
        List<String> known = packages.get(packageName);
        if (known != null) return known;
        List<String> names = new ArrayList<>();
        if (ask("package", packageName) instanceof List<?>listed) {
            for (Object name : listed) names.add((String) name);
        }
        packages.put(packageName, names);
        return names;
    }

    /** Null when there's no such class on this side of the game. */
    byte[] read(String className) throws IOException {
        if (files.containsKey(className)) return files.get(className);
        byte[] file = ask("class", className) instanceof String text ? Base64.getDecoder()
            .decode(text) : null;
        files.put(className, file);
        return file;
    }

    /** Null as for read, and for Java's own classes, whose names never differ. */
    final ClassNames names(String className) throws IOException {
        if (className.startsWith("java/") || className.startsWith("[")) return null;
        ClassNames known = parsed.get(className);
        if (known != null) return known;
        byte[] file = read(className);
        if (file == null) return null;
        ClassNames names = new ClassNames(file);
        parsed.put(className, names);
        return names;
    }

    private Object ask(String what, String name) throws IOException {
        Map<String, Object> reply = game.call(COMMAND, Collections.singletonMap(what, name), TIMEOUT_MS);
        if (!Boolean.TRUE.equals(reply.get("ok"))) throw new IOException(String.valueOf(reply.get("error")));
        return reply.get("result");
    }
}
