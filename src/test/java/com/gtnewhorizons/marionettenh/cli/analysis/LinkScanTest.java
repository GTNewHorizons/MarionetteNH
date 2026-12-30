package com.gtnewhorizons.marionettenh.cli.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gtnewhorizons.marionettenh.cli.launch.Jdks;
import com.gtnewhorizons.marionettenh.command.CommandTable;

class LinkScanTest {

    @TempDir
    Path temp;

    private static final String API_V1 = "package lib;\n" + "public class Api {\n"
        + "    public static int VALUE = 1;\n"
        + "    public static void call() {}\n"
        + "    public static void kept() {}\n"
        + "}\n";
    private static final String API_V2 = "package lib;\n" + "public class Api {\n"
        + "    public static void kept() {}\n"
        + "}\n";
    private static final String ITEMS_V1 = "package lib;\npublic enum Items { KEEP, GONE }\n";
    private static final String ITEMS_V2 = "package lib;\npublic enum Items { KEEP }\n";
    private static final String BASE = "package lib;\npublic class Base { public void inherited() {} }\n";
    private static final String CHILD = "package lib;\npublic class Child extends Base {}\n";
    private static final String REMOVED = "package lib;\npublic class Removed { public static void x() {} }\n";
    private static final String ABSENT = "package other;\npublic class Absent { public static void y() {} }\n";
    private static final String VANILLA = "package net.minecraft.item;\npublic class Item { public void z() {} }\n";
    private static final String USER = "package user;\n" + "public class User {\n"
        + "    void run() {\n"
        + "        int v = lib.Api.VALUE;\n"
        + "        lib.Api.call();\n"
        + "        lib.Api.kept();\n"
        + "        Object o = lib.Items.GONE;\n"
        + "        o = lib.Items.KEEP;\n"
        + "        new lib.Child().inherited();\n"
        + "        new lib.Child().hashCode();\n"
        + "        lib.Removed.x();\n"
        + "        other.Absent.y();\n"
        + "        new net.minecraft.item.Item().z();\n"
        + "    }\n"
        + "}\n";

    private static final List<String> EXPECTED = Arrays.asList(
        "class lib.Removed  (package from api-2.0.jar)",
        "field lib.Api.VALUE I  (api-2.0.jar)",
        "field lib.Items.GONE Llib/Items;  (api-2.0.jar)",
        "method lib.Api.call()V  (api-2.0.jar)");

    @Test
    void stemDropsTheVersion() {
        assertEquals("gregtech", LinkScan.stem("gregtech-5.09.55.36.jar"));
        assertEquals("notenoughitems", LinkScan.stem("NotEnoughItems-2.9.15-GTNH.jar"));
        assertEquals("modularui2", LinkScan.stem("modularui2-2.4.3-1.7.10.jar"));
        assertEquals("lwjgl3ify-forgepatches", LinkScan.stem("lwjgl3ify-forgePatches.jar"));
    }

    @Test
    void findsWhatTheNewerJarDropped() throws Exception {
        assumeTrue(ToolProvider.getSystemJavaCompiler() != null, "needs a JDK to compile the test jars");
        Path game = temp.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        buildJars(mods, mods, false);

        Map<String, Object> result = scan(game, null, false);
        assertEquals(EXPECTED.size(), ((Number) result.get("missing")).intValue(), String.valueOf(result));
        assertEquals(EXPECTED, refsOf(result, "user-1.0.jar"));
    }

    @Test
    void injectedJarTakesThePackJarsPlace() throws Exception {
        assumeTrue(ToolProvider.getSystemJavaCompiler() != null, "needs a JDK to compile the test jars");
        Path game = temp.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path build = Files.createDirectories(temp.resolve("build"));
        // The pack has the old api, which the user jar links against fine
        buildJars(mods, build, true);
        assertEquals(0, ((Number) scan(game, null, false).get("missing")).intValue());

        Map<String, Object> result = scan(
            game,
            build.resolve("api-2.0.jar")
                .toString(),
            false);
        assertEquals(Collections.singletonList("api-1.0.jar"), result.get("replaced"));
        assertEquals(EXPECTED, refsOf(result, "user-1.0.jar"));
    }

    @Test
    void injectOnlyListsWhatTheInjectedJarsTouchUnlessAll() throws Exception {
        assumeTrue(ToolProvider.getSystemJavaCompiler() != null, "needs a JDK to compile the test jars");
        Path game = temp.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path build = Files.createDirectories(temp.resolve("build"));
        buildJars(mods, build, true);
        // A problem the pack already has, between two jars the injection doesn't touch
        Path yOld = compile(
            "y1",
            null,
            source("ylib/Y", "package ylib;\npublic class Y { public static int gone; }\n"));
        Path yNew = compile("y2", null, source("ylib/Y", "package ylib;\npublic class Y {}\n"));
        Path x = compile("x", yOld, source("xlib/X", "package xlib;\npublic class X { int v = ylib.Y.gone; }\n"));
        jar(mods.resolve("x-1.0.jar"), x, "x", "xlib/");
        jar(mods.resolve("y-2.0.jar"), yNew, "y", "ylib/");
        String inject = build.resolve("api-2.0.jar")
            .toString();

        Map<String, Object> focused = scan(game, inject, false);
        assertEquals("injected", focused.get("scope"));
        assertEquals(EXPECTED.size(), ((Number) focused.get("missing")).intValue(), String.valueOf(focused));

        Map<String, Object> all = scan(game, inject, true);
        assertEquals(EXPECTED.size() + 1, ((Number) all.get("missing")).intValue(), String.valueOf(all));
        assertEquals(Collections.singletonList("field ylib.Y.gone I  (y-2.0.jar)"), refsOf(all, "x-1.0.jar"));
    }

    /** Only where the jar has been downloaded before, a test shouldn't need the network. */
    @Test
    void byteSearchSaysWhereEachBrokenThingIsUsed() throws Exception {
        assumeTrue(ToolProvider.getSystemJavaCompiler() != null, "needs a JDK to compile the test jars");
        assumeTrue(Jdks.oldest(17, "java") != null, "needs a Java 17");
        assumeTrue(
            new File(System.getProperty("user.home"), ".marionette/tools/bytesearch-" + ByteSearch.VERSION + "-all.jar")
                .isFile(),
            "ByteSearch isn't here");
        Path game = temp.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path build = Files.createDirectories(temp.resolve("build"));
        buildJars(mods, build, true);

        Map<String, Object> result = scan(
            game,
            build.resolve("api-2.0.jar")
                .toString(),
            false,
            true);
        assertEquals("ByteSearch " + ByteSearch.VERSION, result.get("engine"), String.valueOf(result));
        assertEquals(Collections.singletonList("api-1.0.jar"), result.get("replaced"));
        List<String> refs = new ArrayList<>(refsOf(result, "user-1.0.jar"));
        Collections.sort(refs);
        assertEquals(
            Arrays.asList(
                "MISSING_CLASS lib.Removed @ User:11",
                "MISSING_FIELD lib.Api.VALUE I @ User:4",
                "MISSING_FIELD lib.Items.GONE Llib/Items; @ User:7",
                "MISSING_METHOD lib.Api.call()V @ User:5"),
            refs);
        assertEquals(4, ((Number) result.get("missing")).intValue());
    }

    @Test
    void aModThePackDoesNotHaveGetsTheBuiltInScan() throws Exception {
        assumeTrue(ToolProvider.getSystemJavaCompiler() != null, "needs a JDK to compile the test jars");
        Path game = temp.resolve("game");
        Path mods = Files.createDirectories(game.resolve("mods"));
        Path build = Files.createDirectories(temp.resolve("build"));
        buildJars(mods, build, false);
        Map<String, Object> result = scan(
            game,
            build.resolve("api-2.0.jar")
                .toString(),
            false,
            true);
        assertEquals("built-in", result.get("engine"));
        assertTrue(
            String.valueOf(result.get("note"))
                .startsWith("api-2.0.jar replaces nothing in mods/"),
            String.valueOf(result));
        assertEquals(EXPECTED, refsOf(result, "user-1.0.jar"));
    }

    /** user-1.0.jar compiled against api v1 goes in mods, with api v2 in apiV2Dir. keepOld puts v1 in mods too. */
    private void buildJars(Path mods, Path apiV2Dir, boolean keepOld) throws IOException {
        Path v1 = compile(
            "v1",
            null,
            source("lib/Api", API_V1),
            source("lib/Items", ITEMS_V1),
            source("lib/Base", BASE),
            source("lib/Child", CHILD),
            source("lib/Removed", REMOVED),
            source("other/Absent", ABSENT),
            source("net/minecraft/item/Item", VANILLA));
        Path v2 = compile(
            "v2",
            null,
            source("lib/Api", API_V2),
            source("lib/Items", ITEMS_V2),
            source("lib/Base", BASE),
            source("lib/Child", CHILD));
        Path user = compile("user", v1, source("user/User", USER));
        jar(mods.resolve("user-1.0.jar"), user, "user", "user/");
        jar(apiV2Dir.resolve("api-2.0.jar"), v2, "api", "lib/");
        if (keepOld) jar(mods.resolve("api-1.0.jar"), v1, "api", "lib/");
    }

    private Map<String, Object> scan(Path game, String inject, boolean all) throws IOException {
        return scan(game, inject, all, false);
    }

    private Map<String, Object> scan(Path game, String inject, boolean all, boolean byteSearch) throws IOException {
        Map<String, Object> raw = new LinkedHashMap<>();
        if (inject != null) raw.put("inject", inject);
        if (all) raw.put("all", "true");
        Map<String, Object> reply = LinkScan.run(
            CommandTable.get("link-scan")
                .validate(raw),
            game.toString(),
            byteSearch);
        assertEquals(Boolean.TRUE, reply.get("ok"), String.valueOf(reply));
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) reply.get("result");
        return result;
    }

    @SuppressWarnings("unchecked")
    private static List<String> refsOf(Map<String, Object> result, String jar) {
        Map<String, Object> byJar = (Map<String, Object>) result.get("byJar");
        assertTrue(byJar.containsKey(jar), String.valueOf(byJar));
        return (List<String>) byJar.get(jar);
    }

    private static String[] source(String path, String code) {
        return new String[] { path, code };
    }

    private Path compile(String name, Path classpath, String[]... sources) throws IOException {
        Path src = Files.createDirectories(temp.resolve("src-" + name));
        Path out = Files.createDirectories(temp.resolve("out-" + name));
        List<String> args = new ArrayList<>(Arrays.asList("-d", out.toString(), "-nowarn"));
        if (classpath != null) args.addAll(Arrays.asList("-cp", classpath.toString()));
        for (String[] source : sources) {
            Path file = src.resolve(source[0] + ".java");
            Files.createDirectories(file.getParent());
            Files.write(file, source[1].getBytes(StandardCharsets.UTF_8));
            args.add(file.toString());
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertEquals(0, compiler.run(null, null, null, args.toArray(new String[0])), "compiling " + name);
        return out;
    }

    /** A jar of the classes under one package folder, with an mcmod.info naming the modid. */
    private static void jar(Path jar, Path classes, String modId, String prefix) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(classes)) {
            files = walk.filter(Files::isRegularFile)
                .collect(Collectors.toList());
        }
        try (OutputStream file = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(file)) {
            out.putNextEntry(new JarEntry("mcmod.info"));
            out.write(("[{\"modid\": \"" + modId + "\"}]").getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            for (Path path : files) {
                String name = classes.relativize(path)
                    .toString()
                    .replace(File.separatorChar, '/');
                if (!name.startsWith(prefix)) continue;
                out.putNextEntry(new JarEntry(name));
                out.write(Files.readAllBytes(path));
                out.closeEntry();
            }
        }
    }
}
