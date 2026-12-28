package com.gtnewhorizons.marionettenh.common.hotswap;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import net.minecraft.launchwrapper.LaunchClassLoader;

import com.gtnewhorizons.marionettenh.agent.Agent;
import com.gtnewhorizons.marionettenh.common.command.CommonCommands;
import com.gtnewhorizons.marionettenh.common.script.ClassFiles;
import com.gtnewhorizons.marionettenh.network.CommandException;

/**
 * Swaps rebuilt classes into the running game, so a code change doesn't cost a relaunch. New bytes go through the
 * same transformer chain a normal load does (deobfuscation, access transformers, coremods, mixins) and are then handed
 * to the JVM's class redefinition. A changed mixin is reloaded into Mixin and its targets are rebuilt.
 */
public final class Hotswap {

    private static final int MAX_NAMES = 200;
    private static final String MIXIN_ANNOTATION = "Lorg/spongepowered/asm/mixin/Mixin;";

    /** Digest of the untransformed bytes that are live for a class, once this has swapped it. */
    private static final Map<String, String> APPLIED = new HashMap<>();
    /** Those bytes themselves, for rebuilding a class when a mixin on it changes later. */
    private static final Map<String, byte[]> LIVE = new HashMap<>();
    private static final Set<String> ADDED_ROOTS = new HashSet<>();
    private static int copies;

    private Hotswap() {}

    /** Where classes come from: a jar, or a folder of .class files. */
    static final class Source {

        final File file;
        final boolean jar;
        /** A folder the game already loads from, so the files in it are what an unloaded class will get. */
        boolean onClasspath;
        int classes;

        Source(File file, boolean jar) {
            this.file = file;
            this.jar = jar;
        }
    }

    private static final class Candidate {

        final String name;
        final byte[] bytes;
        final Source source;
        /** No older version anywhere the game can load from. */
        boolean brandNew;

        Candidate(String name, byte[] bytes, Source source) {
            this.name = name;
            this.bytes = bytes;
            this.source = source;
        }
    }

    public static Object run(File gameDir, Map<String, Object> args) throws Exception {
        Instrumentation instrumentation = instrumentation();
        if (instrumentation == null) {
            throw new CommandException(
                "needs_agent",
                "no agent in this game yet. The marionette CLI loads one by itself, a bare socket client can't");
        }
        if (!instrumentation.isRedefineClassesSupported()) {
            throw new CommandException("unsupported", "this JVM does not allow redefining classes");
        }
        ClassLoader loader = Hotswap.class.getClassLoader();
        boolean dryRun = Boolean.TRUE.equals(args.get("dry-run"));
        Pattern filter = CommonCommands.pattern(args, "class", 0);

        String from = (String) args.get("from");
        List<Source> sources = sources(from, loader);
        if (sources.isEmpty() && from == null && isDev()) {
            String built = buildClasses(gameDir);
            if (built != null) sources = sources(built, loader);
        }
        if (sources.isEmpty()) {
            throw new CommandException(
                "bad_args",
                "this game loads no classes from folders, so say where the rebuilt ones are with --from <jar or folder>");
        }
        List<Candidate> changed = new ArrayList<>();
        long scanned = 0;
        for (Source source : sources) {
            scanned += source.jar ? scanJar(source, loader, filter, changed)
                : scanFolder(source, loader, filter, changed);
        }

        List<Candidate> mixins = new ArrayList<>();
        List<Candidate> plain = new ArrayList<>();
        for (Candidate candidate : changed) {
            (isMixin(candidate.bytes) ? mixins : plain).add(candidate);
        }

        List<Object> failed = new ArrayList<>();
        // Mixins go first, so a class swapped below is already built with the new ones.
        Map<String, Object> mixinReport = new LinkedHashMap<>();
        Map<Candidate, Set<String>> reloaded = mixins.isEmpty() ? Collections.<Candidate, Set<String>>emptyMap()
            : reloadMixins(mixins, loader, dryRun, failed, mixinReport);

        Map<String, List<Class<?>>> loaded = loadedClasses(instrumentation, plain);
        List<Object> redefined = new ArrayList<>();
        List<Object> loadedToSwap = new ArrayList<>();
        List<Object> added = new ArrayList<>();
        List<Object> notLoadedYet = new ArrayList<>();
        List<Object> notLoadable = new ArrayList<>();
        List<ClassDefinition> definitions = new ArrayList<>();
        Map<Class<?>, Candidate> owners = new HashMap<>();
        List<Object> staticChanged = new ArrayList<>();

        for (Candidate candidate : plain) {
            List<Class<?>> live = loaded.get(candidate.name);
            if (live != null) {
                // Already loaded, so already initialised, and a swap won't run its static setup again.
                try {
                    byte[] before = LIVE.get(candidate.name);
                    if (before == null) before = originalBytes(loader, candidate.name);
                    Map<String, Object> change = before == null ? null
                        : StaticInit.compare(candidate.name, before, candidate.bytes);
                    if (change != null) staticChanged.add(change);
                } catch (Throwable t) {
                    // Only a warning, never a reason not to swap.
                }
            }
            if (live == null && candidate.brandNew) {
                added.add(candidate.name);
                if (!dryRun) {
                    makeLoadable(candidate.source, gameDir, loader);
                    remember(candidate);
                }
                continue;
            }
            if (live == null && candidate.source.onClasspath) {
                // Nothing to do, the first load reads the new file.
                notLoadedYet.add(candidate.name);
                continue;
            }
            if (live == null) {
                // An old copy would load later and quietly run stale code, so load it now and swap it.
                if (dryRun) {
                    loadedToSwap.add(candidate.name);
                    continue;
                }
                try {
                    live = Collections.<Class<?>>singletonList(Class.forName(candidate.name, false, loader));
                    loadedToSwap.add(candidate.name);
                } catch (Throwable t) {
                    // A client class on a server and the like. If it can't load now it can't load stale later.
                    notLoadable.add(failure(candidate.name, brief(t)));
                    continue;
                }
            }
            for (Class<?> type : live) {
                if (dryRun) continue;
                try {
                    definitions.add(
                        new ClassDefinition(type, transform(type.getClassLoader(), candidate.name, candidate.bytes)));
                    owners.put(type, candidate);
                } catch (Throwable t) {
                    failed.add(failure(candidate.name, "transformers failed: " + brief(unwrap(t))));
                }
            }
            if (dryRun) redefined.add(candidate.name);
        }

        if (!dryRun) {
            for (ClassDefinition done : redefine(instrumentation, definitions, owners, failed)) {
                Candidate candidate = owners.get(done.getDefinitionClass());
                remember(candidate);
                if (!redefined.contains(candidate.name)) redefined.add(candidate.name);
            }
            Set<String> left = new LinkedHashSet<>();
            for (Set<String> targets : reloaded.values()) left.addAll(targets);
            Set<String> refused = Collections.emptySet();
            if (!left.isEmpty()) {
                left.removeAll(redefined);
                refused = redefineTargets(instrumentation, left, loader, failed, mixinReport);
            }
            // One that isn't in everywhere stays changed, so the next hotswap tries it, and says so, again
            for (Map.Entry<Candidate, Set<String>> mixin : reloaded.entrySet()) {
                if (Collections.disjoint(mixin.getValue(), refused)) remember(mixin.getKey());
            }
        }

        if (!dryRun) ClassFiles.forgetPackages();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dryRun", dryRun);
        List<Object> sourceRows = new ArrayList<>();
        for (Source source : sources) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", source.file.getPath());
            row.put("kind", source.jar ? "jar" : "classes");
            row.put("classes", (long) source.classes);
            sourceRows.add(row);
        }
        out.put("sources", sourceRows);
        out.put("scanned", scanned);
        out.put("changed", (long) changed.size());
        out.put("redefined", clip(redefined));
        if (!loadedToSwap.isEmpty()) out.put("loadedToSwap", clip(loadedToSwap));
        if (!added.isEmpty()) out.put("added", clip(added));
        if (!notLoadedYet.isEmpty()) out.put("notLoadedYet", clip(notLoadedYet));
        if (!notLoadable.isEmpty()) out.put("notLoadable", clip(notLoadable));
        if (!mixins.isEmpty()) out.put("mixins", mixinReport);
        if (!staticChanged.isEmpty()) {
            out.put("staticInitChanged", clip(staticChanged));
            out.put(
                "relaunchFor",
                "these classes' static initialisers or constants changed. A swap never runs a static initialiser again"
                    + " and leaves static fields alone, so the old values stay until a relaunch");
        }
        // A jar from another version of the mod can fail by the thousand.
        out.put("failed", clip(failed));
        if (failed.size() > MAX_NAMES) out.put("failedCount", (long) failed.size());
        if (!failed.isEmpty()) {
            out.put(
                "hint",
                "the JVM swaps method bodies, and on Java 8 to 12 new private static methods, which covers lambdas. A new"
                    + " field or any other new or removed method needs a relaunch. On Java 13+ launching with"
                    + " -XX:+AllowRedefinitionToAddDeleteMethods gets the private methods back, and a JetBrains Runtime"
                    + " with -XX:+AllowEnhancedClassRedefinition takes anything");
        }
        return out;
    }

    // ---- finding what changed ----

    static List<Source> sources(String from, ClassLoader loader) throws IOException {
        Set<String> classpath = new HashSet<>();
        List<File> folders = new ArrayList<>();
        if (loader instanceof LaunchClassLoader) {
            for (URL url : ((LaunchClassLoader) loader).getSources()) {
                if (!"file".equals(url.getProtocol())) continue;
                try {
                    File file = new File(url.toURI()).getCanonicalFile();
                    classpath.add(file.getPath());
                    if (file.isDirectory()) folders.add(file);
                } catch (Exception e) {
                    // not a plain file, so not somewhere a build writes classes
                }
            }
        }
        List<Source> out = new ArrayList<>();
        if (from == null) {
            for (File folder : folders) {
                Source source = new Source(folder, false);
                source.onClasspath = true;
                out.add(source);
            }
            return out;
        }
        for (String part : from.split(",")) {
            if (part.trim()
                .isEmpty()) continue;
            File file = new File(part.trim()).getCanonicalFile();
            if (!file.exists()) throw new CommandException("not_found", "nothing at " + file);
            if (file.isDirectory()) {
                File jar = newestJar(file);
                if (jar != null) file = jar;
            }
            Source source = new Source(file, file.isFile());
            source.onClasspath = classpath.contains(file.getPath());
            out.add(source);
        }
        return out;
    }

    /**
     * A Java 17+ dev run loads its classes through RetroFuturaBootstrap, not from folders the launch loader lists, so
     * with no --from look where gradlew classes writes them: build/classes/<language>/main next to the run folder (the
     * project is the game folder's grandparent, as in run/client). Null when there are none.
     */
    static String buildClasses(File gameDir) {
        File project = gameDir.getAbsoluteFile()
            .getParentFile();
        project = project == null ? null : project.getParentFile();
        if (project == null) return null;
        StringBuilder out = new StringBuilder();
        for (String language : new String[] { "java", "scala", "kotlin" }) {
            File folder = new File(project, "build/classes/" + language + "/main");
            if (!folder.isDirectory()) continue;
            if (out.length() > 0) out.append(',');
            out.append(folder.getPath());
        }
        return out.length() == 0 ? null : out.toString();
    }

    /**
     * A build/libs folder holds a jar for every version built, in dev and reobfuscated flavours. Picks the newest one
     * of
     * the flavour this game runs. Null when the folder holds classes rather than jars.
     */
    static File newestJar(File folder) {
        File[] files = folder.listFiles();
        if (files == null) return null;
        boolean dev = isDev();
        File newest = null;
        for (File file : files) {
            String name = file.getName();
            if (file.isDirectory() || name.endsWith(".class")) return null;
            if (!name.endsWith(".jar") || name.endsWith("-sources.jar") || name.endsWith("-api.jar")) continue;
            if (name.endsWith("-dev.jar") != dev) continue;
            if (newest == null || file.lastModified() > newest.lastModified()) newest = file;
        }
        return newest;
    }

    public static boolean isDev() {
        try {
            Object flag = net.minecraft.launchwrapper.Launch.blackboard.get("fml.deobfuscatedEnvironment");
            return Boolean.TRUE.equals(flag);
        } catch (Throwable t) {
            return false;
        }
    }

    private static long scanJar(Source source, ClassLoader loader, Pattern filter, List<Candidate> changed)
        throws IOException {
        long scanned = 0;
        try (ZipFile zip = new ZipFile(source.file)) {
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                ZipEntry entry = entries.nextElement();
                String path = entry.getName();
                if (entry.isDirectory() || !path.endsWith(".class") || path.startsWith("META-INF/")) continue;
                String name = className(path);
                if (filter != null && !filter.matcher(name)
                    .find()) continue;
                scanned++;
                source.classes++;
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = readAll(in);
                }
                Candidate candidate = compare(name, path, bytes, source, loader);
                if (candidate != null) changed.add(candidate);
            }
        }
        return scanned;
    }

    private static long scanFolder(Source source, ClassLoader loader, Pattern filter, List<Candidate> changed)
        throws IOException {
        long started = ManagementFactory.getRuntimeMXBean()
            .getStartTime();
        List<File> files = new ArrayList<>();
        collect(source.file, files);
        String root = source.file.getPath();
        long scanned = 0;
        for (File file : files) {
            String path = file.getPath()
                .substring(root.length() + 1)
                .replace(File.separatorChar, '/');
            String name = className(path);
            if (filter != null && !filter.matcher(name)
                .find()) continue;
            scanned++;
            source.classes++;
            if (source.onClasspath) {
                // The game reads these same files, so there is no old copy to compare with. Anything written since the
                // game started is new, unless it's what the last swap already put in.
                if (file.lastModified() <= started) continue;
                byte[] bytes = Files.readAllBytes(file.toPath());
                if (digest(bytes).equals(APPLIED.get(name))) continue;
                changed.add(new Candidate(name, bytes, source));
                continue;
            }
            Candidate candidate = compare(name, path, Files.readAllBytes(file.toPath()), source, loader);
            if (candidate != null) changed.add(candidate);
        }
        return scanned;
    }

    private static void collect(File folder, List<File> out) {
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) collect(file, out);
            else if (file.getName()
                .endsWith(".class")) out.add(file);
        }
    }

    /** Null when these bytes are already what the game has. */
    private static Candidate compare(String name, String path, byte[] bytes, Source source, ClassLoader loader)
        throws IOException {
        String now = digest(bytes);
        String applied = APPLIED.get(name);
        if (applied != null) return applied.equals(now) ? null : new Candidate(name, bytes, source);
        byte[] old = null;
        try (InputStream in = loader.getResourceAsStream(path)) {
            if (in != null) old = readAll(in);
        }
        if (old != null && digest(old).equals(now)) return null;
        Candidate candidate = new Candidate(name, bytes, source);
        candidate.brandNew = old == null;
        return candidate;
    }

    static String className(String path) {
        return path.substring(0, path.length() - ".class".length())
            .replace('/', '.');
    }

    /**
     * Whether the class itself carries @Mixin. Read from the class file's own annotations, since the name alone also
     * turns up as a string in classes that only talk about mixins, this one included.
     */
    static boolean isMixin(byte[] bytes) {
        // Cheap way out for nearly every class.
        if (!new String(bytes, StandardCharsets.ISO_8859_1).contains(MIXIN_ANNOTATION)) return false;
        try {
            java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes));
            if (in.readInt() != 0xCAFEBABE) return false;
            in.skipBytes(4);
            int count = in.readUnsignedShort();
            String[] text = new String[count];
            for (int i = 1; i < count; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1:
                        text[i] = in.readUTF();
                        break;
                    case 3:
                    case 4:
                    case 9:
                    case 10:
                    case 11:
                    case 12:
                    case 17:
                    case 18:
                        in.skipBytes(4);
                        break;
                    case 5:
                    case 6:
                        in.skipBytes(8);
                        i++;
                        break;
                    case 7:
                    case 8:
                    case 16:
                    case 19:
                    case 20:
                        in.skipBytes(2);
                        break;
                    case 15:
                        in.skipBytes(3);
                        break;
                    default:
                        return false;
                }
            }
            in.skipBytes(6);
            in.skipBytes(2 * in.readUnsignedShort());
            // Fields, then methods: each is access, name, descriptor and its attributes.
            for (int kind = 0; kind < 2; kind++) {
                for (int members = in.readUnsignedShort(); members > 0; members--) {
                    in.skipBytes(6);
                    for (int attributes = in.readUnsignedShort(); attributes > 0; attributes--) {
                        in.skipBytes(2);
                        in.skipBytes(in.readInt());
                    }
                }
            }
            for (int attributes = in.readUnsignedShort(); attributes > 0; attributes--) {
                String name = text[in.readUnsignedShort()];
                int length = in.readInt();
                if (!"RuntimeInvisibleAnnotations".equals(name) && !"RuntimeVisibleAnnotations".equals(name)) {
                    in.skipBytes(length);
                    continue;
                }
                for (int annotations = in.readUnsignedShort(); annotations > 0; annotations--) {
                    if (MIXIN_ANNOTATION.equals(text[in.readUnsignedShort()])) return true;
                    for (int pairs = in.readUnsignedShort(); pairs > 0; pairs--) {
                        in.skipBytes(2);
                        skipAnnotationValue(in);
                    }
                }
            }
            return false;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void skipAnnotationValue(java.io.DataInputStream in) throws IOException {
        int tag = in.readUnsignedByte();
        switch (tag) {
            case 'e':
                in.skipBytes(4);
                break;
            case '@':
                in.skipBytes(2);
                for (int pairs = in.readUnsignedShort(); pairs > 0; pairs--) {
                    in.skipBytes(2);
                    skipAnnotationValue(in);
                }
                break;
            case '[':
                for (int values = in.readUnsignedShort(); values > 0; values--) {
                    skipAnnotationValue(in);
                }
                break;
            default:
                in.skipBytes(2);
        }
    }

    private static Map<String, List<Class<?>>> loadedClasses(Instrumentation instrumentation, List<Candidate> wanted) {
        Set<String> names = new HashSet<>();
        for (Candidate candidate : wanted) names.add(candidate.name);
        Map<String, List<Class<?>>> out = new HashMap<>();
        if (names.isEmpty()) return out;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (!names.contains(type.getName())) continue;
            out.computeIfAbsent(type.getName(), k -> new ArrayList<>())
                .add(type);
        }
        return out;
    }

    // ---- loading and redefining ----

    /** A class that didn't exist when the game started has to be somewhere the game's class loader looks. */
    private static void makeLoadable(Source source, File gameDir, ClassLoader loader) throws IOException {
        if (source.onClasspath || !(loader instanceof LaunchClassLoader)) return;
        if (!ADDED_ROOTS.add(source.file.getPath() + "@" + source.file.lastModified())) return;
        File root = source.file;
        if (source.jar) {
            // A copy, so the next build can overwrite the original while the game holds this one open.
            File folder = new File(new File(gameDir, "marionette"), "hotswap");
            folder.mkdirs();
            root = new File(folder, (++copies) + "-" + source.file.getName());
            Files.copy(source.file.toPath(), root.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            root.deleteOnExit();
        }
        ((LaunchClassLoader) loader).addURL(
            root.toURI()
                .toURL());
    }

    /** The class file of a loaded class as the game has it. Null when there's no such class. */
    @SuppressWarnings("unchecked")
    public static byte[] liveBytes(ClassLoader loader, String name) throws Exception {
        byte[] bytes = originalBytes(loader, name);
        if (bytes == null || !(loader instanceof LaunchClassLoader)) return bytes;
        // Those come from the loader above it, as they are
        for (String prefix : (Set<String>) field(loader, "classLoaderExceptions").get(loader)) {
            if (name.startsWith(prefix)) return bytes;
        }
        return transform(loader, name, bytes);
    }

    /** The name a class goes by in the game, for one from vanilla's obfuscated jar. */
    public static String transformedName(LaunchClassLoader loader, String name) throws ReflectiveOperationException {
        return (String) method(loader, "transformName", 1).invoke(loader, name);
    }

    /** What a normal load would have produced from these bytes. */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static byte[] transform(ClassLoader loader, String name, byte[] raw) throws Exception {
        if (!(loader instanceof LaunchClassLoader)) return raw;
        boolean run = true;
        for (String prefix : (Set<String>) field(loader, "transformerExceptions").get(loader)) {
            if (name.startsWith(prefix)) run = false;
        }
        String untransformed = (String) method(loader, "untransformName", 1).invoke(loader, name);
        String transformed = (String) method(loader, "transformName", 1).invoke(loader, name);
        byte[] out = raw;
        if (run) out = (byte[]) method(loader, "runTransformers", 3).invoke(loader, untransformed, transformed, out);
        // RetroFuturaBootstrap (Java 17+) has a second chain, which is where lwjgl3ify redirects LWJGL calls.
        Method rfb = method(loader, "runRfbTransformers", 5);
        if (rfb != null) {
            ClassLoader rfbLoader = loader.getClass()
                .getClassLoader();
            Object handles = Class.forName("com.gtnewhorizons.retrofuturabootstrap.Main", true, rfbLoader)
                .getMethod("getRfbTransformers")
                .invoke(null);
            Class context = Class
                .forName("com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer$Context", true, rfbLoader);
            Object which = Enum.valueOf(context, run ? "LCL_WITH_TRANSFORMS" : "LCL_NO_TRANSFORMS");
            out = (byte[]) rfb.invoke(loader, handles, which, null, transformed, out);
        }
        if (out == null) throw new IllegalStateException("the transformers returned nothing for " + name);
        return out;
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                // superclass next
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Method method(Object target, String name, int parameters) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.getName()
                    .equals(name) && method.getParameterCount() == parameters) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        return null;
    }

    /** All at once so classes that changed together stay consistent, then one at a time to find the one that can't. */
    private static List<ClassDefinition> redefine(Instrumentation instrumentation, List<ClassDefinition> definitions,
        Map<Class<?>, Candidate> owners, List<Object> failed) {
        List<ClassDefinition> done = new ArrayList<>();
        if (definitions.isEmpty()) return done;
        try {
            instrumentation.redefineClasses(definitions.toArray(new ClassDefinition[0]));
            return definitions;
        } catch (Throwable all) {
            if (definitions.size() == 1) {
                failed.add(
                    failure(
                        owners.get(
                            definitions.get(0)
                                .getDefinitionClass()).name,
                        brief(all)));
                return done;
            }
        }
        // One at a time, only to find out which ones the JVM refuses
        List<String> refused = new ArrayList<>();
        for (ClassDefinition definition : definitions) {
            try {
                instrumentation.redefineClasses(definition);
                done.add(definition);
            } catch (Throwable t) {
                String name = owners.get(definition.getDefinitionClass()).name;
                refused.add(name);
                failed.add(failure(name, brief(t)));
            }
        }
        if (refused.isEmpty() || done.isEmpty()) return done;
        // Then all of it or none: a class swapped without one it calls into runs code that isn't there, a
        // NoSuchMethodError the first time it does. Those that went in go back to what was running before.
        List<ClassDefinition> back = new ArrayList<>();
        List<ClassDefinition> kept = new ArrayList<>();
        ClassLoader loader = Hotswap.class.getClassLoader();
        for (ClassDefinition definition : done) {
            Class<?> type = definition.getDefinitionClass();
            String name = owners.get(type).name;
            try {
                byte[] before = LIVE.get(name);
                if (before == null) before = originalBytes(loader, name);
                if (before == null) throw new IllegalStateException("its old bytes are gone");
                back.add(new ClassDefinition(type, transform(type.getClassLoader(), name, before)));
            } catch (Throwable t) {
                kept.add(definition);
            }
        }
        try {
            if (!back.isEmpty()) instrumentation.redefineClasses(back.toArray(new ClassDefinition[0]));
        } catch (Throwable t) {
            com.gtnewhorizons.marionettenh.MarionetteNH.LOG.warn("hotswap could not undo a partial swap", t);
            return done;
        }
        for (ClassDefinition undone : back) {
            failed.add(
                failure(
                    owners.get(undone.getDefinitionClass()).name,
                    "put back as it was: it swapped, but " + refused
                        + " couldn't, and half a change can call code that isn't there"));
        }
        return kept;
    }

    // ---- mixins ----

    /**
     * A changed mixin is handed to Mixin's own reload, which answers with the classes it applies to. Those are rebuilt
     * afterwards from their original bytes through the whole transformer chain and swapped in.
     */
    private static Map<Candidate, Set<String>> reloadMixins(List<Candidate> mixins, ClassLoader loader, boolean dryRun,
        List<Object> failed, Map<String, Object> report) {
        List<Object> names = new ArrayList<>();
        for (Candidate mixin : mixins) names.add(mixin.name);
        report.put("changed", clip(names));
        Map<Candidate, Set<String>> applied = new LinkedHashMap<>();
        if (dryRun) return applied;
        List<Object> reloaded = new ArrayList<>();
        try {
            Object transformer = mixinTransformer(loader);
            Method reload = method(transformer, "reload", 2);
            if (reload == null) throw new IllegalStateException("this Mixin has no reload");
            Class<?> nodeType = reload.getParameterTypes()[1];
            for (Candidate mixin : mixins) {
                try {
                    Object result = reload.invoke(transformer, mixin.name, classNode(nodeType, mixin.bytes));
                    Set<String> targets = new LinkedHashSet<>();
                    if (result instanceof List) {
                        for (Object target : (List<?>) result) {
                            targets.add(
                                String.valueOf(target)
                                    .replace('/', '.'));
                        }
                    }
                    reloaded.add(mixin.name);
                    applied.put(mixin, targets);
                } catch (Throwable t) {
                    failed.add(failure(mixin.name, "Mixin would not reload it: " + brief(unwrap(t))));
                }
            }
        } catch (Throwable t) {
            failed.add(failure("mixins", "could not reach the Mixin transformer: " + brief(unwrap(t))));
        }
        report.put("reloaded", clip(reloaded));
        return applied;
    }

    /** The targets that wouldn't take it. */
    private static Set<String> redefineTargets(Instrumentation instrumentation, Set<String> targets, ClassLoader loader,
        List<Object> failed, Map<String, Object> report) {
        Map<String, Class<?>> live = new HashMap<>();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (targets.contains(type.getName()) && type.getClassLoader() == loader) live.put(type.getName(), type);
        }
        List<Object> swapped = new ArrayList<>();
        List<Object> waiting = new ArrayList<>();
        Set<String> refused = new LinkedHashSet<>();
        for (String target : targets) {
            Class<?> type = live.get(target);
            if (type == null) {
                // Not loaded yet, so it gets the reloaded mixin when it is.
                waiting.add(target);
                continue;
            }
            try {
                byte[] original = originalBytes(loader, target);
                if (original == null) throw new IllegalStateException("its class file is gone");
                instrumentation.redefineClasses(new ClassDefinition(type, transform(loader, target, original)));
                swapped.add(target);
            } catch (Throwable t) {
                refused.add(target);
                failed.add(failure(target, "mixin target: " + brief(unwrap(t))));
            }
        }
        report.put("targetsRedefined", clip(swapped));
        if (!waiting.isEmpty()) report.put("targetsNotLoadedYet", clip(waiting));
        return refused;
    }

    /** The class file a target was first loaded from, under its obfuscated name in a real pack. */
    private static byte[] originalBytes(ClassLoader loader, String name) throws Exception {
        // A target that was itself swapped has to keep its new code.
        byte[] swapped = LIVE.get(name);
        if (swapped != null) return swapped;
        if (loader instanceof LaunchClassLoader) {
            String untransformed = (String) method(loader, "untransformName", 1).invoke(loader, name);
            return ((LaunchClassLoader) loader).getClassBytes(untransformed);
        }
        try (InputStream in = loader.getResourceAsStream(name.replace('.', '/') + ".class")) {
            return in == null ? null : readAll(in);
        }
    }

    private static Object mixinTransformer(ClassLoader loader) throws Exception {
        if (!(loader instanceof LaunchClassLoader)) throw new IllegalStateException("not a LaunchClassLoader");
        for (Object transformer : ((LaunchClassLoader) loader).getTransformers()) {
            if (!transformer.getClass()
                .getName()
                .equals("org.spongepowered.asm.mixin.transformer.Proxy")) continue;
            Field field = transformer.getClass()
                .getDeclaredField("transformer");
            field.setAccessible(true);
            Object real = field.get(null);
            if (real != null) return real;
        }
        throw new IllegalStateException("no Mixin transformer in the chain");
    }

    /** Mixin bundles its own copy of ASM under another package, so the node is built through whatever reload takes. */
    private static Object classNode(Class<?> nodeType, byte[] bytes) throws Exception {
        String asm = nodeType.getName()
            .substring(
                0,
                nodeType.getName()
                    .length() - ".tree.ClassNode".length());
        Class<?> readerType = Class.forName(asm + ".ClassReader", true, nodeType.getClassLoader());
        Object reader = readerType.getConstructor(byte[].class)
            .newInstance((Object) bytes);
        Object node = nodeType.getConstructor()
            .newInstance();
        for (Method accept : readerType.getMethods()) {
            if (accept.getName()
                .equals("accept") && accept.getParameterCount() == 2) {
                accept.invoke(reader, node, 0);
                return node;
            }
        }
        throw new IllegalStateException("no ClassReader.accept in " + asm);
    }

    // ---- small things ----

    private static void remember(Candidate candidate) {
        APPLIED.put(candidate.name, digest(candidate.bytes));
        if (!isMixin(candidate.bytes)) LIVE.put(candidate.name, candidate.bytes);
    }

    /**
     * The agent jar is on the system class loader, the mod is on the game's. Asking the system loader for the agent
     * class gets the copy the JVM handed the Instrumentation to.
     */
    static Instrumentation instrumentation() {
        try {
            Class<?> agent = ClassLoader.getSystemClassLoader()
                .loadClass(Agent.class.getName());
            return (Instrumentation) agent.getField("instrumentation")
                .get(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    private static Map<String, Object> failure(String name, String why) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("class", name);
        row.put("error", why);
        return row;
    }

    private static Throwable unwrap(Throwable t) {
        return t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
    }

    private static String brief(Throwable t) {
        String message = t.getMessage();
        String text = t.getClass()
            .getSimpleName() + (message == null ? "" : ": " + message);
        return text.length() > 300 ? text.substring(0, 300) + "..." : text;
    }

    private static List<Object> clip(List<Object> names) {
        if (names.size() <= MAX_NAMES) return names;
        List<Object> out = new ArrayList<>(names.subList(0, MAX_NAMES));
        out.add("... " + (names.size() - MAX_NAMES) + " more");
        return out;
    }

    static String digest(byte[] bytes) {
        try {
            StringBuilder out = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1")
                .digest(bytes)) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 14];
        int read;
        while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    /** For the status line of hello: whether a swap can happen without attaching first. */
    public static Map<String, Object> status() {
        Map<String, Object> out = new TreeMap<>();
        out.put("agent", instrumentation() != null);
        out.put("swapped", (long) APPLIED.size());
        return out;
    }
}
