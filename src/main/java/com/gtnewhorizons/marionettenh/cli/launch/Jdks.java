package com.gtnewhorizons.marionettenh.cli.launch;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** The JDKs Gradle has downloaded, wherever in its folder each one's home really is. */
public final class Jdks {

    private Jdks() {}

    public static File folder() {
        return new File(System.getProperty("user.home"), ".gradle/jdks");
    }

    /**
     * The home of the JDK in a folder, or null. Some hold it one level down, and a macOS build has it in
     * Contents/Home, so a JetBrains Runtime there is jdks/name/jbrsdk-.../Contents/Home.
     */
    static File home(File folder) {
        if (isHome(folder)) return folder;
        File bundled = new File(folder, "Contents/Home");
        if (isHome(bundled)) return bundled;
        File[] inside = folder.listFiles(File::isDirectory);
        if (inside == null) return null;
        for (File child : inside) {
            if (isHome(child)) return child;
            bundled = new File(child, "Contents/Home");
            if (isHome(bundled)) return bundled;
        }
        return null;
    }

    private static boolean isHome(File folder) {
        return new File(folder, "release").isFile();
    }

    /** The home of every JDK under the folder, each with the name of the folder Gradle gave it. */
    public static List<Installed> installed(File folder) {
        List<Installed> out = new ArrayList<>();
        File[] folders = folder.listFiles(File::isDirectory);
        if (folders == null) return out;
        java.util.Arrays.sort(folders);
        for (File each : folders) {
            File home = home(each);
            if (home != null) out.add(new Installed(each.getName(), home));
        }
        return out;
    }

    /** The oldest Java that is new enough and has the tool: the CLI's own, JAVA_HOME's or one of Gradle's. */
    public static File oldest(int major, String tool) {
        List<File> homes = new ArrayList<>();
        homes.add(new File(System.getProperty("java.home")));
        if (System.getenv("JAVA_HOME") != null) homes.add(new File(System.getenv("JAVA_HOME")));
        for (Installed jdk : installed(folder())) homes.add(jdk.home);
        File best = null;
        int bestMajor = Integer.MAX_VALUE;
        for (File home : homes) {
            int found = Launcher.majorVersion(home);
            if (found < major || found >= bestMajor || executable(home, tool) == null) continue;
            best = home;
            bestMajor = found;
        }
        return best;
    }

    /** One of a Java's programs, or null when it doesn't have it. */
    public static File executable(File home, String name) {
        if (home == null) return null;
        for (String file : new String[] { "bin/" + name + ".exe", "bin/" + name }) {
            File found = new File(home, file);
            if (found.isFile()) return found;
        }
        return null;
    }

    public static final class Installed {

        final String name;
        public final File home;

        Installed(String name, File home) {
            this.name = name;
            this.home = home;
        }
    }
}
