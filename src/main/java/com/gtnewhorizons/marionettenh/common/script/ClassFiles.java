package com.gtnewhorizons.marionettenh.common.script;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import net.minecraft.launchwrapper.LaunchClassLoader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnewhorizons.marionettenh.common.hotswap.Hotswap;

/**
 * The game's class files for the CLI's compiler, as the transformers and mixins leave them. Runs on the socket thread,
 * so it works on a game that is frozen or busy.
 */
public final class ClassFiles {

    private static final Logger LOG = LogManager.getLogger("marionettenh");
    private static final String SUFFIX = ".class";

    /** Class names by package, with slashes. Null until someone asks. */
    private static Map<String, Set<String>> packages;

    private ClassFiles() {}

    /** After a hotswap, which can add classes. */
    public static synchronized void forgetPackages() {
        packages = null;
    }

    /** The names in a package, or one class in Base64, null when this side can't load it. */
    public static synchronized Object run(Map<String, Object> args) {
        ClassLoader loader = ClassFiles.class.getClassLoader();
        if (args.get("package") instanceof String name) {
            if (packages == null) packages = index((LaunchClassLoader) loader);
            return packages.getOrDefault(name, Collections.emptySet());
        }
        byte[] file = read(loader, ((String) args.get("class")).replace('/', '.'));
        return file == null ? null
            : Base64.getEncoder()
                .encodeToString(file);
    }

    private static byte[] read(ClassLoader loader, String name) {
        try {
            // A transformer can patch a class only the first time it sees it, so the game's own copy goes first
            Class.forName(name, false, loader);
            // What the loader itself holds while it loads a class. Mixin gives up on a class when two threads are in it
            synchronized (loader) {
                return Hotswap.liveBytes(loader, name);
            }
        } catch (Throwable t) {
            // FML refuses a client class on a server this way, and Mixin a mixin
            LOG.debug("No class file for {}: {}", name, t.toString());
            return null;
        }
    }

    private static Map<String, Set<String>> index(LaunchClassLoader loader) {
        Map<String, Set<String>> out = new HashMap<>();
        for (File source : sources(loader)) {
            try {
                for (String path : source.isDirectory() ? inFolder(source.toPath()) : inJar(source)) {
                    if (!path.endsWith(SUFFIX) || path.startsWith("META-INF/")) continue;
                    String name = path.substring(0, path.length() - SUFFIX.length());
                    // Only vanilla's own jar has classes outside a package, under their obfuscated names
                    if (name.indexOf('/') < 0) name = Hotswap.transformedName(loader, name)
                        .replace('.', '/');
                    int end = name.lastIndexOf('/');
                    if (end < 0) continue;
                    out.computeIfAbsent(name.substring(0, end), key -> new TreeSet<>())
                        .add(name);
                }
            } catch (IOException | ReflectiveOperationException e) {
                LOG.warn("Scripts can't use the classes in {}: {}", source, e.toString());
            }
        }
        return out;
    }

    /**
     * Every jar and folder the game loads from. A server on Java 17+ has vanilla and its libraries only in the manifest
     * of the jar it was started from.
     */
    private static Set<File> sources(LaunchClassLoader loader) {
        Set<File> out = new LinkedHashSet<>();
        for (URL source : loader.getSources()) add(source.toString(), out);
        for (String entry : System.getProperty("java.class.path")
            .split(File.pathSeparator)) addWithManifest(new File(entry), out);
        return out;
    }

    private static void add(String url, Set<File> out) {
        if (!url.startsWith("file:")) return;
        try {
            out.add(new File(URI.create(url.replace(" ", "%20"))).getAbsoluteFile());
        } catch (IllegalArgumentException e) {
            LOG.warn("Scripts can't use the classes in {}: {}", url, e.toString());
        }
    }

    private static void addWithManifest(File file, Set<File> out) {
        File jar = file.getAbsoluteFile();
        out.add(jar);
        if (!jar.isFile()) return;
        try (JarFile opened = new JarFile(jar)) {
            Manifest manifest = opened.getManifest();
            String classPath = manifest == null ? null
                : manifest.getMainAttributes()
                    .getValue(Attributes.Name.CLASS_PATH);
            if (classPath == null) return;
            for (String entry : classPath.trim()
                .split("\\s+"))
                add(
                    jar.toURI()
                        .resolve(entry)
                        .toString(),
                    out);
        } catch (IOException | IllegalArgumentException e) {
            LOG.warn("Scripts can't use what the manifest of {} names: {}", jar, e.toString());
        }
    }

    private static List<String> inFolder(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.map(
                file -> folder.relativize(file)
                    .toString()
                    .replace(File.separatorChar, '/'))
                .collect(Collectors.toList());
        }
    }

    private static List<String> inJar(File jar) throws IOException {
        if (!jar.isFile()) return Collections.emptyList();
        try (ZipFile zip = new ZipFile(jar)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            return Collections.list(entries)
                .stream()
                .map(ZipEntry::getName)
                .collect(Collectors.toList());
        }
    }
}
