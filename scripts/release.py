#!/usr/bin/env python3
"""
Builds the Marionette release for master's commit, so bin/marionette runs what's on master and never a working tree
someone is half way through changing.

A release is releases/<short commit>/ with the CLI jar, the -dev and reobfuscated mod jars and release.json.
releases/current names the one bin/marionette runs. Each is built in releases/build, a clone of this repo checked out
at the commit, with the tests run, and only switched to once all of that passes. Releases are never changed once
built, so a CLI or a game reading one is never pulled out from under. The git hooks start this after every commit,
merge or rewrite, in the background.

    python scripts/release.py                  build master's commit if it has no release yet, then switch to it
    python scripts/release.py --background     the same in a detached process, what the git hooks run
    python scripts/release.py --skip-tests     the same without running the unit tests, about a third of the time
    python scripts/release.py --retry          the same, trying again a commit whose build failed
    python scripts/release.py --status         what's current, what master is, and any build running or failed
    python scripts/release.py --install-hooks  put the post-commit, post-merge and post-rewrite hooks in .git/hooks
"""

import datetime
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
RELEASES = REPO / "releases"
BUILD = RELEASES / "build"
CURRENT = RELEASES / "current"
LOCK = RELEASES / "build.lock"
LOG = RELEASES / "build.log"
FAILED = RELEASES / "failed.json"
# Old releases kept around, on top of the current one and any still in use
KEEP = 5
WINDOWS = os.name == "nt"
# The builder runs detached with no console, so on Windows every console program it starts would get a window of its
# own, flashing up on screen, and Gradle's got closed under it. CREATE_NO_WINDOW gives them a console with no window.
QUIET = {"creationflags": 0x08000000} if WINDOWS else {}
HOOK_MARK = "# marionette release hook"
HOOKS = ("post-commit", "post-merge", "post-rewrite")

# A hook runs with GIT_DIR and friends pointing at the repo that committed, which is a linked worktree's own git folder
# when the commit was made in one. Left in the environment, the build's fetch and checkout, and any git the tests run,
# act on that worktree: its HEAD ends up detached on master with the tests' commits on top (2026-12-21).
for _name in ("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_PREFIX", "GIT_COMMON_DIR", "GIT_OBJECT_DIRECTORY",
              "GIT_ALTERNATE_OBJECT_DIRECTORIES", "GIT_NAMESPACE"):
    os.environ.pop(_name, None)


def git(*args, cwd=REPO):
    return subprocess.run(
        ["git", *args], cwd=cwd, capture_output=True, text=True, check=True, **QUIET).stdout.strip()


def master():
    return git("rev-parse", "refs/heads/master")


def read_json(path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None


def write_atomic(path, text):
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_text(text, encoding="utf-8", newline="\n")
    os.replace(tmp, path)


def current():
    """The release bin/marionette runs, as its release.json, or None."""
    try:
        name = CURRENT.read_text(encoding="utf-8").strip()
    except OSError:
        return None
    info = read_json(RELEASES / name / "release.json")
    return info if info and (RELEASES / name / "marionette.jar").is_file() else None


def release_for(commit):
    info = read_json(RELEASES / commit[:10] / "release.json")
    return info if info and info.get("commit") == commit else None


def failed_for(commit):
    info = read_json(FAILED)
    return info if info and info.get("commit") == commit else None


def pid_alive(pid):
    if WINDOWS:
        import ctypes
        kernel = ctypes.windll.kernel32
        # PROCESS_QUERY_LIMITED_INFORMATION, never os.kill, which on Windows terminates the process
        handle = kernel.OpenProcess(0x1000, False, pid)
        if not handle:
            return False
        code = ctypes.c_ulong()
        try:
            return kernel.GetExitCodeProcess(handle, ctypes.byref(code)) != 0 and code.value == 259
        finally:
            kernel.CloseHandle(handle)
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def lock_age():
    try:
        return time.time() - LOCK.stat().st_mtime
    except OSError:
        return 0


def lock():
    """Takes the build lock, or returns False when a live builder has it."""
    RELEASES.mkdir(exist_ok=True)
    for _ in range(2):
        try:
            fd = os.open(LOCK, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
        except FileExistsError:
            holder = read_json(LOCK)
            if not holder and lock_age() < 10:
                # Made an instant ago by a builder that hasn't written its pid yet
                return False
            holder = holder or {}
            pid = holder.get("pid")
            young = time.time() - holder.get("since", 0) < 3600
            if isinstance(pid, int) and pid_alive(pid) and young:
                return False
            # Left by a builder that died
            try:
                LOCK.unlink()
            except OSError:
                return False
            continue
        with os.fdopen(fd, "w") as f:
            json.dump({"pid": os.getpid(), "since": time.time()}, f)
        return True
    return False


def unlock():
    try:
        LOCK.unlink()
    except OSError:
        pass


def gradle_env():
    env = dict(os.environ)
    if java_major(env.get("JAVA_HOME")) >= 17:
        return env
    best = None
    jdks = Path.home() / ".gradle" / "jdks"
    # The home itself, one level down, or a macOS build's Contents/Home
    homes = [release.parent for pattern in ("*", "*/*", "*/Contents/Home", "*/*/Contents/Home")
             for release in sorted(jdks.glob(pattern + "/release"))]
    for jdk in homes:
        major = java_major(jdk)
        # 21 is what this workspace's Gradle runs on, anything else 17+ is only a fallback
        if major == 21:
            best = jdk
            break
        if major >= 17 and best is None:
            best = jdk
    if best is not None:
        env["JAVA_HOME"] = str(best)
    return env


def java_major(home):
    if not home:
        return 0
    try:
        for line in (Path(home) / "release").read_text(encoding="utf-8", errors="replace").splitlines():
            if line.startswith("JAVA_VERSION="):
                version = line.split("=", 1)[1].strip().strip('"')
                parts = version.split(".")
                return int(parts[1]) if parts[0] == "1" else int(parts[0])
    except (OSError, ValueError, IndexError):
        pass
    return 0


def say(message):
    print("marionette release: " + message, flush=True)


# Said once each as Gradle gets to them, since a first build can sit there for many minutes
STAGES = (
    ("Downloading http", "downloading Gradle, only the first time"),
    ("> Task :decompileSrgJar", "setting Minecraft up"),
    ("> Task :compileJava", "compiling"),
    ("> Task :reobfJar", "making the jars"),
    ("> Task :test\n", "running the unit tests"),
)


def follow(process, log_path, start):
    """Says which stage the build has got to. Reads the log rather than a pipe, which the Gradle daemon would inherit
    and hold open long after the build is done."""
    said = set()
    with open(log_path, encoding="utf-8", errors="replace") as log:
        log.seek(start)
        while True:
            running = process.poll() is None
            text = log.read()
            for marker, message in STAGES:
                if marker not in said and marker in text:
                    said.add(marker)
                    say(message)
            if not running:
                return process.returncode
            time.sleep(0.5)


def build(commit, log, tests=True):
    """Builds and tests commit in releases/build and adds it as releases/<commit>. True when it's there."""
    def run(args, cwd):
        log.write("\n$ " + " ".join(args) + "\n")
        log.flush()
        return subprocess.run(
            args, cwd=cwd, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT, env=gradle_env(),
            **QUIET).returncode

    if not (BUILD / ".git").is_dir():
        if BUILD.exists():
            shutil.rmtree(BUILD)
        if run(["git", "clone", "--quiet", "--no-checkout", str(REPO), str(BUILD)], RELEASES) != 0:
            return False
    # Every branch, so a commit master has since lost to an amend is still there to check out
    if run(["git", "fetch", "--quiet", "--force", "origin", "+refs/heads/*:refs/remotes/origin/*"], BUILD) != 0:
        return False
    if run(["git", "checkout", "--quiet", "--force", "--detach", commit], BUILD) != 0:
        return False
    run(["git", "clean", "-fdq"], BUILD)
    started = time.time()
    gradlew = str(BUILD / ("gradlew.bat" if WINDOWS else "gradlew"))
    tasks = (["test"] if tests else []) + ["jar", "reobfJar", "cliJar"]
    args = [gradlew, "--console=plain", *tasks]
    log.write("\n$ " + " ".join(args) + "\n")
    log.flush()
    process = subprocess.Popen(args, cwd=BUILD, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                               env=gradle_env(), **QUIET)
    if follow(process, LOG, LOG.stat().st_size) != 0:
        return False
    libs = BUILD / "build" / "libs"
    fresh = [p for p in libs.glob("*.jar") if p.stat().st_mtime >= started - 2
             and not p.name.endswith(("-sources.jar", "-api.jar"))]
    dev = [p for p in fresh if p.name.endswith("-dev.jar")]
    obf = [p for p in fresh if not p.name.endswith("-dev.jar")]
    cli = BUILD / "build" / "cli" / "marionette.jar"
    if len(dev) != 1 or len(obf) != 1 or not cli.is_file():
        log.write("\nexpected one new -dev jar, one new reobfuscated jar and build/cli/marionette.jar, found %s\n"
                  % [p.name for p in fresh])
        return False
    name = commit[:10]
    staging = RELEASES / (name + ".new")
    if staging.exists():
        shutil.rmtree(staging)
    staging.mkdir()
    shutil.copy2(cli, staging / "marionette.jar")
    shutil.copy2(dev[0], staging / dev[0].name)
    shutil.copy2(obf[0], staging / obf[0].name)
    info = {
        "name": name,
        "commit": commit,
        "subject": git("log", "-1", "--format=%s", commit),
        "committed": git("log", "-1", "--format=%cI", commit),
        "built": datetime.datetime.now().astimezone().isoformat(timespec="seconds"),
        "devJar": dev[0].name,
        "jar": obf[0].name,
        "tested": tests,
    }
    (staging / "release.json").write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8")
    final = RELEASES / name
    if final.exists():
        # Half made by a builder that died, nothing can be running from it since release.json is written last
        shutil.rmtree(final, ignore_errors=True)
    os.replace(staging, final)
    return True


def switch(info):
    write_atomic(CURRENT, info["name"])
    try:
        FAILED.unlink()
    except OSError:
        pass


def in_use(folder):
    """Whether a long session or mcp still runs from it. Windows tells by refusing the rename."""
    if os.name == "nt":
        return False
    try:
        running = subprocess.run(["ps", "-axo", "command"], capture_output=True, text=True, timeout=20).stdout
    except (OSError, subprocess.SubprocessError):
        return True
    return str(folder) + os.sep in running


def prune():
    """Removes old releases, keeping the newest few and any a running CLI or game still holds open."""
    keep = set()
    cur = current()
    if cur:
        keep.add(cur["name"])
    releases = []
    for folder in RELEASES.iterdir():
        info = read_json(folder / "release.json") if folder.is_dir() else None
        if info and folder.name not in keep:
            releases.append((info.get("built", ""), folder))
    releases.sort(reverse=True)
    for _, folder in releases[KEEP:]:
        if in_use(folder):
            continue
        trash = folder.with_name(folder.name + ".old")
        try:
            # Windows won't rename a folder with an open file in it, so one still in use stays
            os.replace(folder, trash)
        except OSError:
            continue
        shutil.rmtree(trash, ignore_errors=True)


def update(tests=True):
    """Builds releases until the current one is master's commit, or master's commit has failed."""
    RELEASES.mkdir(exist_ok=True)
    while True:
        if not lock():
            say("another build is running, it picks up master when it's done")
            return 0
        result = 0
        try:
            while True:
                commit = master()
                done = release_for(commit)
                if done:
                    cur = current()
                    if not cur or cur["commit"] != commit:
                        switch(done)
                        say("switched to " + done["name"] + " " + done["subject"])
                    break
                if failed_for(commit):
                    result = 1
                    break
                say("building " + commit[:10] + ", a few minutes, or a good deal longer the first time while Gradle"
                    " downloads Minecraft. Log in " + str(LOG))
                with open(LOG, "w", encoding="utf-8", errors="replace") as log:
                    log.write("Release build of %s, %s\n" % (commit, time.strftime("%Y-%m-%d %H:%M:%S")))
                    ok = build(commit, log, tests)
                if not ok:
                    write_atomic(FAILED, json.dumps({
                        "commit": commit,
                        "subject": git("log", "-1", "--format=%s", commit),
                        "at": datetime.datetime.now().astimezone().isoformat(timespec="seconds"),
                        "log": str(LOG),
                    }, indent=2) + "\n")
                    say("build of " + commit[:10] + " failed, still on the last release. See " + str(LOG))
                    result = 1
                    break
                # Round again, master may have moved on while that built
            prune()
        finally:
            unlock()
        # A commit that came in while the lock was held found it taken, so look once more now it's free
        commit = master()
        if release_for(commit) and (current() or {}).get("commit") == commit:
            return result
        if failed_for(commit):
            return 1


def background():
    commit = master()
    cur = current()
    if cur and cur["commit"] == commit:
        return 0
    if failed_for(commit):
        return 0
    args = [sys.executable, str(Path(__file__).resolve())]
    kwargs = dict(cwd=str(REPO), stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                  close_fds=True)
    if WINDOWS:
        # DETACHED_PROCESS | CREATE_NEW_PROCESS_GROUP, and out of the caller's job where it may, so the build
        # outlives a terminal or tool that kills its process tree when the command ends
        flags = 0x00000008 | 0x00000200
        try:
            subprocess.Popen(args, creationflags=flags | 0x01000000, **kwargs)
        except OSError:
            subprocess.Popen(args, creationflags=flags, **kwargs)
    else:
        subprocess.Popen(args, start_new_session=True, **kwargs)
    say("building " + commit[:10] + " in the background, bin/marionette moves to it once it builds and passes"
        " its tests. Log in " + str(LOG))
    return 0


def status():
    commit = master()
    cur = current()
    holder = read_json(LOCK) or {}
    out = {
        "current": cur,
        "master": commit,
        "upToDate": bool(cur and cur["commit"] == commit),
        "building": bool(holder.get("pid") and pid_alive(holder["pid"])),
        "failed": failed_for(commit),
        "releases": sorted(p.name for p in RELEASES.iterdir() if (p / "release.json").is_file())
        if RELEASES.is_dir() else [],
    }
    print(json.dumps(out, indent=2))
    return 0


def install_hooks():
    hooks = Path(git("rev-parse", "--git-common-dir"))
    if not hooks.is_absolute():
        hooks = REPO / hooks
    hooks = hooks / "hooks"
    hooks.mkdir(exist_ok=True)
    for name in HOOKS:
        path = hooks / name
        if path.exists() and HOOK_MARK not in path.read_text(encoding="utf-8", errors="replace"):
            say(str(path) + " is someone else's, left alone. Have it run: python scripts/release.py --background")
            continue
        path.write_text(
            "#!/bin/sh\n"
            + HOOK_MARK + ", from scripts/release.py --install-hooks.\n"
            "# Builds master's release in the background when master has moved.\n"
            "root=\"$(cd \"$(git rev-parse --git-common-dir)/..\" && pwd)\"\n"
            "[ -f \"$root/scripts/release.py\" ] || exit 0\n"
            "for py in python python3; do\n"
            "    if \"$py\" -c 'import sys; sys.exit(sys.version_info < (3, 8))' 2>/dev/null; then\n"
            "        \"$py\" \"$root/scripts/release.py\" --background\n"
            "        exit 0\n"
            "    fi\n"
            "done\n",
            encoding="utf-8", newline="\n")
        path.chmod(0o755)
        say("installed " + str(path))
    return 0


def main(argv):
    if "--help" in argv or "-h" in argv:
        print(__doc__.strip())
        return 0
    known = {"--install-hooks", "--status", "--background", "--retry", "--skip-tests"}
    unknown = [arg for arg in argv if arg not in known]
    if unknown:
        say("unknown argument " + " ".join(unknown) + ", --help lists them")
        return 2
    if "--install-hooks" in argv:
        return install_hooks()
    if "--status" in argv:
        return status()
    if "--background" in argv:
        return background()
    if "--retry" in argv:
        try:
            FAILED.unlink()
        except OSError:
            pass
    return update(tests="--skip-tests" not in argv)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
