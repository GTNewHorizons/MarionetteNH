package com.gtnewhorizons.marionettenh.cli.analysis;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.gtnewhorizons.marionettenh.cli.Connection;
import com.gtnewhorizons.marionettenh.cli.MsysPaths;
import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.cli.launch.ModJars;

/**
 * link-scan: finds the classes, fields and methods one mod uses from another that the other jar doesn't have, before a
 * launch rather than as a NoSuchFieldError six minutes into one. Only references from one jar into packages another
 * mod jar owns are checked, and a member only counts as missing when its whole parent chain could be read, so optional
 * integrations with absent mods and members inherited from vanilla classes don't show up.
 */
public final class LinkScan {

    private static final Pattern VERSION_START = Pattern.compile("-\\d");
    private static final ClassFile[] NONE = new ClassFile[0];

    /**
     * Packages the game gets from the launcher's own libraries, not from mods/. A mod shading a newer copy doesn't make
     * them the mod's, and the copy the game really loads isn't in any jar the scan reads.
     */
    private static final String[] LAUNCHER_PACKAGES = { "java/", "javax/", "sun/", "jdk/", "net/minecraft/",
        "com/google/", "org/apache/", "io/netty/", "org/lwjgl/", "com/mojang/", "paulscode/", "joptsimple/",
        "org/objectweb/asm/", "scala/", "gnu/trove/", "com/typesafe/", "akka/", "net/java/", "com/jcraft/", "ibxm/",
        "tv/twitch/", "org/bouncycastle/", "LZMA/", "argo/", "org/slf4j/", "oshi/" };

    /** Class name to every mod jar copy of it. Shaded copies of an API all count. */
    private final Map<String, List<ClassFile>> modClasses = new HashMap<>();
    private final Map<String, String> classJar = new HashMap<>();
    private final Map<String, String> packageJar = new HashMap<>();
    /** The classes each scanned jar refers to others through, kept apart so a report names the right jar. */
    private final Map<String, List<ClassFile>> jarClasses = new LinkedHashMap<>();
    /** Each jar's own classes and packages, so a jar's references to itself are left to that jar. */
    private final Map<String, Set<String>> jarClassNames = new HashMap<>();
    private final Map<String, Set<String>> jarPackages = new HashMap<>();
    /** When not empty, only problems involving these jars are reported. */
    private final Set<String> focus = new HashSet<>();

    private final Map<String, File> platformIndex = new HashMap<>();
    private final Set<String> platformPackages = new HashSet<>();
    private final Map<String, ClassFile[]> parentCache = new HashMap<>();
    private final Map<String, Boolean> memberCache = new HashMap<>();
    private final Set<String> unreadable = new LinkedHashSet<>();

    private int unresolved;

    // ---- the command ----

    public static Map<String, Object> run(Map<String, Object> args, String explicitDir) throws IOException {
        return run(args, explicitDir, true);
    }

    static Map<String, Object> run(Map<String, Object> args, String explicitDir, boolean byteSearch)
        throws IOException {
        long start = System.nanoTime();
        File gameDir = Connection.findGameDir(explicitDir)
            .getCanonicalFile();
        File mods = new File(gameDir, "mods");
        if (!mods.isDirectory()) return Launcher.failure("bad_args", "no mods folder in " + gameDir);

        List<File> injected = new ArrayList<>();
        for (String part : split((String) args.get("inject"))) {
            File jar = new File(MsysPaths.toNative(part)).getCanonicalFile();
            if (!jar.isFile()) return Launcher.failure("bad_args", "no jar at " + jar);
            injected.add(jar);
        }

        List<File> packJars = jars(mods);
        List<File> replacedJars = new ArrayList<>();
        List<String> replaced = new ArrayList<>();
        List<File> scanned = new ArrayList<>();
        for (File jar : packJars) {
            if (replacedBy(jar, injected)) {
                replacedJars.add(jar);
                replaced.add(relative(mods, jar));
            } else {
                scanned.add(jar);
            }
        }
        scanned.addAll(injected);

        Pattern from;
        Pattern to;
        try {
            from = compile((String) args.get("from"));
            to = compile((String) args.get("to"));
        } catch (PatternSyntaxException e) {
            return Launcher.failure("bad_args", e.getMessage());
        }
        int limit = ((Number) args.get("limit")).intValue();
        List<File> platform = platformJars(gameDir, (String) args.get("libs"));

        String fallback = null;
        if (byteSearch && !injected.isEmpty() && !Boolean.TRUE.equals(args.get("all"))) {
            File added = notInPack(packJars, injected);
            if (added != null) {
                fallback = added.getName() + " replaces nothing in mods/, so ByteSearch has nothing to compare it with";
            } else {
                try {
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("gameDir", gameDir.getPath());
                    result.put("engine", "ByteSearch " + ByteSearch.VERSION);
                    result
                        .putAll(ByteSearch.check(gameDir, packJars, replacedJars, injected, platform, from, to, limit));
                    result.put("injected", names(injected));
                    result.put("replaced", replaced);
                    result.put("seconds", seconds(start));
                    return Launcher.success(result);
                } catch (IOException e) {
                    fallback = e.getMessage();
                }
            }
        }

        LinkScan scan = new LinkScan();
        for (File jar : platform) scan.indexPlatform(jar);
        for (File jar : scanned) scan.indexMod(jar);
        if (!Boolean.TRUE.equals(args.get("all"))) {
            for (File jar : injected) scan.focus.add(jar.getName());
        }

        Map<String, Set<String>> found = scan.check(from, to);

        int missing = 0;
        int listed = 0;
        Map<String, Object> byJar = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : found.entrySet()) {
            missing += entry.getValue()
                .size();
            List<String> refs = new ArrayList<>();
            for (String ref : entry.getValue()) {
                if (listed >= limit) break;
                refs.add(ref);
                listed++;
            }
            if (!refs.isEmpty()) byJar.put(entry.getKey(), refs);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("gameDir", gameDir.getPath());
        result.put("engine", "built-in");
        if (fallback != null) result.put("note", fallback + ". Mixins and changed modifiers weren't checked");
        result.put("missing", missing);
        result.put("byJar", byJar);
        if (listed < missing) result.put("truncated", Boolean.TRUE);
        result.put("unresolved", scan.unresolved);
        result.put("jars", scanned.size());
        result.put("classes", scan.classJar.size());
        if (!injected.isEmpty()) {
            result.put("injected", names(injected));
            result.put("replaced", replaced);
            result.put("scope", scan.focus.isEmpty() ? "all" : "injected");
        }
        List<String> platformNames = new ArrayList<>();
        for (File jar : platform) platformNames.add(jar.getName());
        result.put("platformJars", platformNames);
        if (!scan.unreadable.isEmpty()) result.put("unreadable", new ArrayList<>(scan.unreadable));
        result.put("seconds", seconds(start));
        return Launcher.success(result);
    }

    private static double seconds(long start) {
        return Math.round((System.nanoTime() - start) / 1e7) / 100.0;
    }

    private static List<String> names(List<File> jars) {
        List<String> names = new ArrayList<>();
        for (File jar : jars) names.add(jar.getName());
        return names;
    }

    /** An injected jar that doesn't take the place of any in the pack, or null. */
    private static File notInPack(List<File> packJars, List<File> injected) {
        for (File jar : injected) {
            boolean found = false;
            for (File packJar : packJars) {
                if (replacedBy(packJar, Collections.singletonList(jar))) found = true;
            }
            if (!found) return jar;
        }
        return null;
    }

    private static List<String> split(String list) {
        List<String> out = new ArrayList<>();
        if (list == null) return out;
        for (String part : list.split(",")) {
            if (!part.trim()
                .isEmpty()) out.add(part.trim());
        }
        return out;
    }

    private static Pattern compile(String regex) {
        return regex == null || regex.isEmpty() ? null : Pattern.compile(regex);
    }

    /** The same rule runFullPackClient uses: a pack jar sharing a modid or a file name stem with an injected one. */
    static boolean replacedBy(File packJar, List<File> injected) {
        if (injected.isEmpty()) return false;
        Set<String> ids = ModJars.modIds(packJar);
        String stem = stem(packJar.getName());
        for (File jar : injected) {
            if (stem.equals(stem(jar.getName()))) return true;
            for (String id : ModJars.modIds(jar)) {
                if (ids.contains(id)) return true;
            }
        }
        return false;
    }

    /** The file name up to the version, lower case: gregtech-5.09.55.36.jar is gregtech. */
    static String stem(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".jar")) name = name.substring(0, name.length() - 4);
        Matcher m = VERSION_START.matcher(name);
        return m.find() ? name.substring(0, m.start()) : name;
    }

    /**
     * Jars that give the parents mods inherit from: the game folder's own jars and libraries/, --libs, and Forge's
     * universal jar from the Gradle cache when nothing else brought Forge along.
     */
    static List<File> platformJars(File gameDir, String libs) {
        List<File> out = new ArrayList<>();
        File[] top = gameDir.listFiles();
        if (top != null) {
            for (File file : top) {
                if (file.isFile() && file.getName()
                    .endsWith(".jar")) out.add(file);
            }
        }
        out.addAll(jars(new File(gameDir, "libraries")));
        for (String part : split(libs)) {
            File file = new File(MsysPaths.toNative(part));
            if (file.isDirectory()) out.addAll(jars(file));
            else if (file.isFile()) out.add(file);
        }
        boolean hasForge = false;
        for (File jar : out) {
            if (isForgeUniversal(jar)) hasForge = true;
        }
        if (!hasForge) {
            File forge = gradleForge();
            if (forge != null) out.add(forge);
        }
        return out;
    }

    private static boolean isForgeUniversal(File jar) {
        String name = jar.getName()
            .toLowerCase(Locale.ROOT);
        return name.startsWith("forge-") && name.contains("universal");
    }

    private static File gradleForge() {
        String home = System.getenv("GRADLE_USER_HOME");
        File gradle = home != null && !home.isEmpty() ? new File(home)
            : new File(System.getProperty("user.home"), ".gradle");
        File dir = new File(gradle, "caches/modules-2/files-2.1/net.minecraftforge/forge");
        File newest = null;
        for (File jar : jars(dir)) {
            String name = jar.getName();
            if (!name.startsWith("forge-1.7.10-") || !isForgeUniversal(jar)) continue;
            if (newest == null || jar.lastModified() > newest.lastModified()) newest = jar;
        }
        return newest;
    }

    static List<File> jars(File dir) {
        List<File> out = new ArrayList<>();
        File[] children = dir.listFiles();
        if (children == null) return out;
        List<File> sorted = new ArrayList<>();
        Collections.addAll(sorted, children);
        sorted.sort(
            (a, b) -> a.getName()
                .compareToIgnoreCase(b.getName()));
        for (File child : sorted) {
            if (child.isDirectory()) out.addAll(jars(child));
            else if (child.getName()
                .toLowerCase(Locale.ROOT)
                .endsWith(".jar")) out.add(child);
        }
        return out;
    }

    private static String relative(File base, File file) {
        return base.toPath()
            .relativize(file.toPath())
            .toString()
            .replace('\\', '/');
    }

    // ---- indexing ----

    void indexMod(File jar) {
        List<ClassFile> classes = new ArrayList<>();
        try (ZipFile zip = new ZipFile(jar)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!isClass(entry)) continue;
                ClassFile file;
                try (InputStream in = zip.getInputStream(entry)) {
                    file = ClassFile.read(readAll(in), true);
                } catch (IOException | RuntimeException e) {
                    unreadable.add(jar.getName() + "!" + entry.getName());
                    continue;
                }
                classes.add(file);
                modClasses.computeIfAbsent(file.name, k -> new ArrayList<>(1))
                    .add(file);
                classJar.putIfAbsent(file.name, jar.getName());
                packageJar.putIfAbsent(packageOf(file.name), jar.getName());
                jarClassNames.computeIfAbsent(jar.getName(), k -> new HashSet<>())
                    .add(file.name);
                jarPackages.computeIfAbsent(jar.getName(), k -> new HashSet<>())
                    .add(packageOf(file.name));
            }
        } catch (IOException e) {
            unreadable.add(jar.getName());
        }
        jarClasses.put(jar.getName(), classes);
    }

    void indexPlatform(File jar) {
        try (ZipFile zip = new ZipFile(jar)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!isClass(entry)) continue;
                String name = entry.getName()
                    .substring(
                        0,
                        entry.getName()
                            .length() - 6);
                platformIndex.putIfAbsent(name, jar);
                platformPackages.add(packageOf(name));
            }
        } catch (IOException e) {
            unreadable.add(jar.getName());
        }
    }

    private static boolean isClass(ZipEntry entry) {
        String name = entry.getName();
        return !entry.isDirectory() && name.endsWith(".class")
            && !name.startsWith("META-INF/")
            && !name.endsWith("module-info.class")
            && !name.endsWith("package-info.class");
    }

    private static String packageOf(String className) {
        int slash = className.lastIndexOf('/');
        return slash < 0 ? "" : className.substring(0, slash);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    // ---- lookups ----

    /**
     * Every copy of a class: the mods' copies, plus the platform jar's or the JDK's. A mod shading an old Forge or
     * library class doesn't hide the real one. Empty when nobody has it.
     */
    private ClassFile[] lookup(String name) {
        ClassFile[] cached = parentCache.get(name);
        if (cached != null) return cached;
        List<ClassFile> copies = new ArrayList<>();
        List<ClassFile> mod = modClasses.get(name);
        if (mod != null) copies.addAll(mod);
        try {
            byte[] bytes = null;
            boolean platform = false;
            File jar = platformIndex.get(name);
            if (jar != null) {
                try (ZipFile zip = new ZipFile(jar);
                    InputStream in = zip.getInputStream(zip.getEntry(name + ".class"))) {
                    bytes = readAll(in);
                    platform = true;
                }
            } else {
                try (InputStream in = ClassLoader.getSystemResourceAsStream(name + ".class")) {
                    if (in != null) bytes = readAll(in);
                }
            }
            if (bytes != null) {
                ClassFile file = ClassFile.read(bytes, false);
                file.namesOnly = platform;
                copies.add(file);
            }
        } catch (IOException | RuntimeException e) {
            // Unreadable counts as absent
        }
        ClassFile[] found = copies.toArray(NONE);
        parentCache.put(name, found);
        return found;
    }

    private static boolean launcherPackage(String className) {
        for (String prefix : LAUNCHER_PACKAGES) {
            if (className.startsWith(prefix)) return true;
        }
        return false;
    }

    /** True when a jar in the scan, not the JDK, Forge, vanilla or a launcher library, decides what it holds. */
    private boolean modOwnsPackage(String className) {
        String pkg = packageOf(className);
        return packageJar.containsKey(pkg) && !platformPackages.contains(pkg) && !launcherPackage(className);
    }

    /** With --inject, only problems a focused jar makes or should be answering are worth listing. */
    private boolean inFocus(String jar, String owner) {
        if (focus.isEmpty() || focus.contains(jar)) return true;
        String pkg = packageOf(owner);
        for (String focused : focus) {
            Set<String> packages = jarPackages.get(focused);
            if (packages != null && packages.contains(pkg)) return true;
        }
        return false;
    }

    /** A jar's references into its own packages are its own business, not skew between two mods. */
    private boolean ownReference(String jar, String owner) {
        Set<String> names = jarClassNames.get(jar);
        if (names != null && names.contains(owner)) return true;
        Set<String> packages = jarPackages.get(jar);
        return packages != null && packages.contains(packageOf(owner));
    }

    /** TRUE found, FALSE not there anywhere, null when part of the parent chain couldn't be read. */
    private Boolean has(String owner, boolean field, String name, String key) {
        String cacheKey = owner + '#' + key;
        if (memberCache.containsKey(cacheKey)) return memberCache.get(cacheKey);
        Boolean result = has(owner, field, name, key, new HashSet<>());
        memberCache.put(cacheKey, result);
        return result;
    }

    private Boolean has(String owner, boolean field, String name, String key, Set<String> seen) {
        if (!seen.add(owner)) return Boolean.FALSE;
        ClassFile[] copies = lookup(owner);
        if (copies.length == 0) return null;
        Boolean result = Boolean.FALSE;
        for (ClassFile copy : copies) {
            if (copy.declares(field, name, key)) return Boolean.TRUE;
            List<String> parents = new ArrayList<>(copy.interfaces.size() + 1);
            if (copy.superName != null) parents.add(copy.superName);
            parents.addAll(copy.interfaces);
            for (String parent : parents) {
                Boolean r = has(parent, field, name, key, seen);
                if (Boolean.TRUE.equals(r)) return Boolean.TRUE;
                if (r == null) result = null;
            }
        }
        return result;
    }

    // ---- checking ----

    /** Referring jar to the references it makes that can't be linked, in a stable order. */
    Map<String, Set<String>> check(Pattern from, Pattern to) {
        Map<String, Set<String>> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, List<ClassFile>> entry : jarClasses.entrySet()) {
            String jar = entry.getKey();
            if (from != null && !from.matcher(jar)
                .find()) continue;
            for (ClassFile file : entry.getValue()) {
                for (String ref : file.classRefs) {
                    String owner = elementClass(ref);
                    if (owner == null || !wanted(owner, to) || ownReference(jar, owner) || !inFocus(jar, owner)) {
                        continue;
                    }
                    if (lookup(owner).length == 0 && modOwnsPackage(owner)) {
                        report(
                            found,
                            jar,
                            "class " + dotted(owner) + "  (package from " + packageJar.get(packageOf(owner)) + ")");
                    }
                }
                for (ClassFile.Ref ref : file.memberRefs) {
                    if (ref.owner.startsWith("[") || !wanted(ref.owner, to)
                        || ownReference(jar, ref.owner)
                        || !inFocus(jar, ref.owner)) continue;
                    if (!modClasses.containsKey(ref.owner) || launcherPackage(ref.owner)) {
                        // Classes the mods don't have were handled above, and members of JDK, Forge, vanilla or
                        // launcher library classes are the game's business, not version skew between mods.
                        continue;
                    }
                    Boolean has = has(ref.owner, ref.field, ref.name, ref.key());
                    if (has == null) {
                        unresolved++;
                    } else if (!has) {
                        report(
                            found,
                            jar,
                            (ref.field ? "field " : "method ") + dotted(ref.owner)
                                + "."
                                + ref.name
                                + (ref.field ? " " + ref.desc : ref.desc)
                                + "  ("
                                + classJar.get(ref.owner)
                                + ")");
                    }
                }
            }
        }
        return found;
    }

    private static boolean wanted(String owner, Pattern to) {
        return to == null || to.matcher(dotted(owner))
            .find();
    }

    private static void report(Map<String, Set<String>> found, String jar, String line) {
        found.computeIfAbsent(jar, k -> new TreeSet<>())
            .add(line);
    }

    /** The class an array or plain class constant stands for, null for arrays of primitives. */
    private static String elementClass(String ref) {
        if (!ref.startsWith("[")) return ref;
        int i = 0;
        while (i < ref.length() && ref.charAt(i) == '[') i++;
        if (i < ref.length() && ref.charAt(i) == 'L' && ref.endsWith(";"))
            return ref.substring(i + 1, ref.length() - 1);
        return null;
    }

    private static String dotted(String internalName) {
        return internalName.replace('/', '.');
    }
}
