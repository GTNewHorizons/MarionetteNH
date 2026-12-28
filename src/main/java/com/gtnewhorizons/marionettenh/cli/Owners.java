package com.gtnewhorizons.marionettenh.cli;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.gtnewhorizons.marionettenh.cli.launch.Launcher;
import com.gtnewhorizons.marionettenh.session.AgentHost;
import com.gtnewhorizons.marionettenh.session.ControlFile;
import com.gtnewhorizons.marionettenh.session.OwnerFile;
import com.gtnewhorizons.marionettenh.util.Json;

/**
 * Which agent session launched the game in a folder, so several sessions on one machine can each drive a game of their
 * own without picking up someone else's by accident. Marionette finds a game by its folder, so without this a second
 * session launching into the same folder takes over the control file and the first one's commands land in the wrong
 * game.
 * <p>
 * A session is named by MARIONETTE_SESSION, or else by the id its agent gives every command it runs, when it gives one
 * (AgentHost). With neither (a person at a terminal) nothing is checked and every game can be driven as before.
 */
public final class Owners {

    private static final boolean WINDOWS = System.getProperty("os.name", "")
        .toLowerCase()
        .contains("win");

    static final String SESSION_ENV = OwnerFile.SESSION_ENV;

    /** Commands that only read, so any session may send them to any game. */
    private static final Set<String> READ_ONLY = new HashSet<>(
        Arrays.asList("hello", "logs", "monitor", "mods-in-use", "instances"));

    private Owners() {}

    public static final class Owner {

        public final String session;
        /** The CLI doing the launch, or what it started once it's gone. Only looked at while launching is true. */
        final long launcherPid;
        final boolean launching;
        /** The game it launched. A different game in the folder later on isn't theirs. */
        final long gamePid;
        final long since;
        /** Started without launch, so the game wrote this itself. */
        final boolean byHand;
        /** The agent session that started it by hand, whatever it calls itself to the CLI. */
        final String agentSession;

        Owner(String session, long launcherPid, boolean launching, long gamePid, long since) {
            this(session, launcherPid, launching, gamePid, since, false, null);
        }

        Owner(String session, long launcherPid, boolean launching, long gamePid, long since, boolean byHand,
            String agentSession) {
            this.session = session;
            this.launcherPid = launcherPid;
            this.launching = launching;
            this.gamePid = gamePid;
            this.since = since;
            this.byHand = byHand;
            this.agentSession = agentSession;
        }

        /**
         * Whether the game is the caller's. A script that names its session for the CLI often doesn't for a plain
         * java command, so one started by hand is also theirs when it came from the same agent session.
         */
        public boolean is(String caller, String callersAgentSession) {
            if (caller == null) return false;
            return caller.equals(session) || byHand && agentSession != null && agentSession.equals(callersAgentSession);
        }

        public boolean is(String caller) {
            return is(caller, AgentHost.session(System.getenv()));
        }
    }

    /** The session running this CLI, or null when nothing names one. */
    public static String caller() {
        return caller(System.getenv());
    }

    public static String caller(Map<String, String> env) {
        return OwnerFile.session(env);
    }

    static File location(File gameDir) {
        return OwnerFile.location(gameDir);
    }

    public static Owner read(File gameDir) {
        File file = location(gameDir);
        if (!file.isFile()) return null;
        try {
            Object parsed = Json.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            if (!(parsed instanceof Map)) return null;
            Map<?, ?> json = (Map<?, ?>) parsed;
            Object session = json.get("session");
            if (!(session instanceof String)) return null;
            return new Owner(
                (String) session,
                number(json.get("launcherPid")),
                Boolean.TRUE.equals(json.get("launching")),
                number(json.get("gamePid")),
                number(json.get("since")),
                Boolean.TRUE.equals(json.get("byHand")),
                json.get("agentSession") instanceof String agent ? agent : null);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : -1;
    }

    static void write(File gameDir, String session, boolean launching, long gamePid) throws IOException {
        write(gameDir, session, launching, gamePid, currentPid());
    }

    private static void write(File gameDir, String session, boolean launching, long gamePid, long launcherPid)
        throws IOException {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("session", session);
        json.put("launcherPid", launcherPid);
        json.put("launching", launching);
        json.put("gamePid", gamePid);
        json.put("since", System.currentTimeMillis());
        OwnerFile.write(gameDir, json);
    }

    /**
     * Whether the owner still has a claim: a launch of theirs is still going, or the game they launched is still up.
     * Once both are gone the folder is free for anyone.
     */
    static boolean active(File gameDir, Owner owner) {
        if (owner.gamePid > 0) {
            ControlFile control = Targets.readControl(gameDir);
            if (control != null && control.pid == owner.gamePid && listening(control)) return true;
        }
        return stillLaunching(owner);
    }

    /** Whether the launch, or the Gradle or shell it started and left to load, is still there. */
    private static boolean stillLaunching(Owner owner) {
        if (!owner.launching) return false;
        try {
            return Launcher.isLauncherProcess(owner.launcherPid);
        } catch (IOException e) {
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            return true;
        }
    }

    /**
     * Whether something accepts on the game's control port. A game that's up, even a hung one, does, and one that has
     * crashed doesn't. Far quicker than asking the OS about the pid, which matters since every command looks.
     */
    public static boolean listening(ControlFile control) {
        if (control == null || control.port <= 0) return false;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), control.port), 500);
            return true;
        } catch (ConnectException refused) {
            // Only Windows refuses for a hung game whose queue is full, with a CLI on Java 17 and up
            return WINDOWS && processThere(control) && portInUse(control.port);
        } catch (IOException e) {
            // Otherwise a hung game's full queue makes connections time out, or on a Mac get reset. Windows can be slow
            // to refuse a dead port too, and the pid can be another JVM's by now, so there the port has to be in use
            return processThere(control) && (!WINDOWS || portInUse(control.port));
        }
    }

    /** Whether the game's pid is a JVM, and true when there's no telling. */
    private static boolean processThere(ControlFile control) {
        try {
            return Launcher.isJavaProcess(control.pid);
        } catch (IOException unknown) {
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread()
                .interrupt();
            return true;
        }
    }

    private static boolean portInUse(int port) {
        // Not a ServerSocket, which would take connections and look like the game to another CLI
        try (Socket probe = new Socket()) {
            probe.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * Whether a game is on its way up in that folder: a launch is at it now, or ran out of time and left it to load.
     */
    public static boolean loading(File gameDir) {
        if (launching(gameDir)) return true;
        Owner owner = read(gameDir);
        return owner != null && owner.launching && active(gameDir, owner);
    }

    /** Whether a session other than the caller has a live claim on this folder. Never for a caller with no session. */
    static boolean heldByOther(File gameDir, String caller) {
        if (caller == null) return false;
        Owner owner = read(gameDir);
        return owner != null && !owner.is(caller) && active(gameDir, owner);
    }

    /**
     * Null when the caller may send this command to the game in that folder, otherwise the failure to hand back. With
     * takeOver the caller claims the game first.
     */
    static Map<String, Object> check(File gameDir, String caller, boolean takeOver, String command) throws IOException {
        if (caller == null) return null;
        Owner owner = read(gameDir);
        if (owner == null || owner.is(caller)) return null;
        if (takeOver) {
            ControlFile control = Targets.readControl(gameDir);
            write(gameDir, caller, false, control == null ? -1 : control.pid);
            return null;
        }
        if (READ_ONLY.contains(command) || !active(gameDir, owner)) return null;
        return refusal(gameDir, owner);
    }

    /**
     * The folder, among these and the -name folders next to them that launch --instance and --username make, holding a
     * live game this session launched. The newest if there are several, null if none.
     */
    static File ownedBy(String caller, String... bases) {
        if (caller == null) return null;
        File best = null;
        long bestSince = Long.MIN_VALUE;
        for (String base : bases) {
            for (File folder : withSiblings(base)) {
                Owner owner = read(folder);
                if (owner == null || !owner.is(caller) || owner.since <= bestSince) continue;
                if (!active(folder, owner)) continue;
                best = folder;
                bestSince = owner.since;
            }
        }
        return best;
    }

    /** The folder and the base-name folders next to it, keeping the folder's relative spelling. */
    public static List<File> withSiblings(String base) {
        List<File> out = new ArrayList<>();
        File folder = new File(base);
        out.add(folder);
        if (".".equals(base)) return out;
        File absolute = folder.getAbsoluteFile();
        File parent = absolute.getParentFile();
        File[] siblings = parent == null ? null : parent.listFiles(File::isDirectory);
        if (siblings == null) return out;
        // listFiles has no order of its own (sorted on Windows, hash order on Linux), so sort for a stable list
        Arrays.sort(
            siblings,
            (a, b) -> a.getName()
                .compareTo(b.getName()));
        String prefix = absolute.getName() + "-";
        for (File sibling : siblings) {
            String name = sibling.getName();
            if (name.startsWith(prefix) && name.length() > prefix.length()) {
                out.add(new File(folder.getParentFile(), name));
            }
        }
        return out;
    }

    private static Map<String, Object> refusal(File gameDir, Owner owner) {
        Map<String, Object> failed = Launcher.failure(
            "other_session",
            "the game in " + gameDir
                + " belongs to another session ("
                + owner.session
                + "). Start one of your own next to it with launch --instance <name>, or put --take-over before the"
                + " command to drive this one anyway");
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) failed.get("error");
        error.put("owner", owner.session);
        error.put("ownerSince", owner.since);
        error.put("launching", owner.launching);
        return failed;
    }

    static long currentPid() {
        String name = ManagementFactory.getRuntimeMXBean()
            .getName();
        int at = name.indexOf('@');
        try {
            return Long.parseLong(at < 0 ? name : name.substring(0, at));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Whether a launch is starting a game in that folder right now: something holds its launch lock. */
    static boolean launching(File gameDir) {
        File lockFile = new File(location(gameDir).getParentFile(), "launch.lock");
        if (!lockFile.isFile()) return false;
        try (java.nio.channels.FileChannel channel = new RandomAccessFile(lockFile, "rw").getChannel()) {
            java.nio.channels.FileLock lock = channel.tryLock();
            if (lock == null) return true;
            lock.release();
            return false;
        } catch (java.nio.channels.OverlappingFileLockException e) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * A launch's hold on its folder. Taken before anything is stopped or started, so a second session launching into
     * the same folder is told no instead of starting a game over this one. If the game never comes up the folder goes
     * back to how it was.
     */
    public static final class Claim implements Closeable {

        private final String caller;
        private File gameDir;
        private byte[] previous;
        private byte[] written;
        private boolean launched;
        private FileChannel launchChannel;
        private FileLock launchLock;

        public Claim(String caller) {
            this.caller = caller;
        }

        /** Null once the folder is the caller's, otherwise the failure to hand back. */
        public Map<String, Object> take(File gameDir, boolean takeOver) throws IOException {
            if (caller == null) return null;
            File file = location(gameDir);
            File lockFile = new File(file.getParentFile(), "owner.lock");
            if (!lockFile.getParentFile()
                .isDirectory()
                && !lockFile.getParentFile()
                    .mkdirs())
                throw new IOException("could not create " + lockFile.getParentFile());
            // Read, check and write under one lock, so two sessions launching here at once can't both get it
            try (RandomAccessFile raw = new RandomAccessFile(lockFile, "rw");
                FileChannel channel = raw.getChannel();
                FileLock ignored = channel.lock()) {
                Owner owner = read(gameDir);
                if (owner != null && !owner.is(caller) && !takeOver && active(gameDir, owner)) {
                    return refusal(gameDir, owner);
                }
                // Also the caller's own, from a launch that answered still_waiting. Nothing answers in there yet, so
                // it would look free and a second game would start on the same saves
                if (owner != null && owner.launcherPid != currentPid() && stillLaunching(owner)) {
                    return Launcher.failure(
                        "already_launching",
                        "a game is still loading in " + gameDir
                            + ". wait-for --ready waits for it, and stop waits for it and then stops it");
                }
                previous = file.isFile() ? Files.readAllBytes(file.toPath()) : null;
                write(gameDir, caller, true, owner != null && owner.is(caller) ? owner.gamePid : -1);
                written = Files.readAllBytes(file.toPath());
                this.gameDir = gameDir;
                return null;
            }
        }

        /**
         * The game is up, so it's the caller's from now on. A launch with no session clears any claim instead, the
         * game that's there now belongs to nobody in particular.
         */
        public void launched(File gameDir) {
            launched = true;
            try {
                if (caller == null) {
                    Files.deleteIfExists(location(gameDir).toPath());
                    return;
                }
                ControlFile control = Targets.readControl(gameDir);
                write(gameDir, caller, false, control == null ? -1 : control.pid);
            } catch (IOException ignored) {
                // The launching flag dies with this CLI anyway
            }
        }

        /**
         * This launch is out of time but the game isn't up yet. It's still the caller's, and still loading as long as
         * the process the launch started runs, so nobody changes its mods/ or launches over it. The game writes the
         * owner again itself once its socket is open.
         */
        public void stillLoading(File gameDir, long pid) {
            launched = true;
            try {
                if (caller == null) Files.deleteIfExists(location(gameDir).toPath());
                else if (Targets.readControl(gameDir) != null || pid <= 0) launched(gameDir);
                else write(gameDir, caller, true, -1, pid);
            } catch (IOException ignored) {
                // The launching flag dies with this CLI anyway
            }
        }

        /**
         * Held from the check that no game is up until this launch returns, so two launches of one folder at once
         * can't both find it free and start two games on one save. False when another launch holds it.
         */
        public boolean lockLaunch(File gameDir) throws IOException {
            File lockFile = new File(location(gameDir).getParentFile(), "launch.lock");
            if (!lockFile.getParentFile()
                .isDirectory()
                && !lockFile.getParentFile()
                    .mkdirs())
                throw new IOException("could not create " + lockFile.getParentFile());
            launchChannel = new RandomAccessFile(lockFile, "rw").getChannel();
            // Whoever only looks whether a launch is on, as monitor and games do, holds the lock for an instant too
            for (int tries = 0; tries < 10; tries++) {
                try {
                    launchLock = launchChannel.tryLock();
                } catch (java.nio.channels.OverlappingFileLockException e) {
                    // Another launch in this same CLI, a session or MCP server
                    launchLock = null;
                }
                if (launchLock != null) return true;
                try {
                    Thread.sleep(30);
                } catch (InterruptedException e) {
                    Thread.currentThread()
                        .interrupt();
                    return false;
                }
            }
            return false;
        }

        @Override
        public void close() {
            try {
                if (launchChannel != null) launchChannel.close();
            } catch (IOException ignored) {
                // Closing the channel lets the lock go, and the process exiting does too
            }
            if (gameDir == null || launched) return;
            try {
                Path file = location(gameDir).toPath();
                // The game writes its own once it's up, and a launch can still fail after that
                if (!Files.isRegularFile(file) || !Arrays.equals(written, Files.readAllBytes(file))) return;
                if (previous == null) {
                    Files.deleteIfExists(file);
                    return;
                }
                Path temp = file.resolveSibling("owner.json.tmp");
                Files.write(temp, previous);
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // The launching flag dies with this CLI anyway
            }
        }
    }
}
