package com.gtnewhorizons.marionettenh.cli.script;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** Compiles a script against the classes of a running game, on a JVM with a compiler at least as new as the game's. */
final class ScriptCompiler {

    private final GameClasses game;
    /** Null in a dev run, which has MCP names itself. */
    private final McpNames names;
    private final int gameJava;

    ScriptCompiler(GameClasses game, McpNames names, int gameJava) {
        this.game = game;
        this.names = names;
        this.gameJava = gameJava;
    }

    /**
     * What the game needs to run the script: classes in Base64 by name, main, and in names the SRG names of the MCP
     * names it has as strings, for get, set and call. Or errors, when it doesn't compile.
     */
    Map<String, Object> compile(ScriptSource source, int compilerJava) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        GameFiles files = new GameFiles(compiler.getStandardFileManager(diagnostics, null, null));
        List<String> options = new ArrayList<>(Arrays.asList("-g", "-proc:none", "-nowarn", "-Xlint:none"));
        if (compilerJava > gameJava) options.addAll(Arrays.asList("--release", Integer.toString(gameJava)));
        boolean compiled = compiler
            .getTask(null, files, diagnostics, options, null, Collections.singletonList(new SourceFile(source)))
            .call();
        Map<String, Object> out = new LinkedHashMap<>();
        if (!compiled) {
            out.put("errors", errors(source, diagnostics.getDiagnostics()));
            return out;
        }

        Map<String, byte[]> built = new LinkedHashMap<>();
        files.output.forEach((name, bytes) -> built.put(name, bytes.toByteArray()));
        NameResolver resolver = names == null ? null : new NameResolver(game, names, built);
        Map<String, Object> classes = new LinkedHashMap<>();
        Map<String, Object> strings = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> entry : built.entrySet()) {
            String name = entry.getKey();
            byte[] file = resolver == null ? entry.getValue() : resolver.resolve(entry.getValue());
            if (names != null) collectNames(new ClassNames(entry.getValue()), strings);
            classes.put(
                name.replace('/', '.'),
                Base64.getEncoder()
                    .encodeToString(file));
            if (name.substring(name.lastIndexOf('/') + 1)
                .equals(source.name)) out.put("main", name.replace('/', '.'));
        }
        out.put("classes", classes);
        out.put("names", strings);
        return out;
    }

    private void collectNames(ClassNames file, Map<String, Object> out) {
        for (int i = 1; i < file.size(); i++) {
            if (file.tag(i) != ClassNames.UTF8) continue;
            String text = file.text(i);
            List<String> srg = names.srg(text);
            if (srg != null) out.put(text, srg);
        }
    }

    private static List<Object> errors(ScriptSource source, List<Diagnostic<? extends JavaFileObject>> diagnostics) {
        String[] lines = source.text.split("\r?\n", -1);
        List<Object> out = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics) {
            if (diagnostic.getKind() != Diagnostic.Kind.ERROR) continue;
            Map<String, Object> error = new LinkedHashMap<>();
            int line = (int) diagnostic.getLineNumber();
            if (diagnostic.getSource() instanceof SourceFile && line > 0) {
                error.put("line", (long) line);
                // The first line of --code has the class around it in front
                String text = lines[line - 1];
                int wrapper = text.indexOf("run() throws Throwable { ");
                error.put("source", (wrapper < 0 ? text : text.substring(text.indexOf('{', wrapper) + 1)).trim());
            }
            error.put("message", diagnostic.getMessage(null));
            out.add(error);
        }
        return out;
    }

    /** A StandardJavaFileManager because Java 9's javac takes no other kind together with --release. */
    private final class GameFiles extends ForwardingJavaFileManager<StandardJavaFileManager>
        implements StandardJavaFileManager {

        private final Map<String, ByteArrayOutputStream> output = new LinkedHashMap<>();
        private final Map<String, JavaFileObject> read = new HashMap<>();

        GameFiles(StandardJavaFileManager jdk) {
            super(jdk);
        }

        @Override
        public Iterable<JavaFileObject> list(Location location, String packageName, Set<JavaFileObject.Kind> kinds,
            boolean recurse) throws IOException {
            if (location != StandardLocation.CLASS_PATH) return super.list(location, packageName, kinds, recurse);
            List<JavaFileObject> out = new ArrayList<>();
            if (!kinds.contains(JavaFileObject.Kind.CLASS)) return out;
            for (String name : game.list(packageName.replace('.', '/'))) {
                out.add(read.computeIfAbsent(name, GameClassFile::new));
            }
            return out;
        }

        @Override
        public String inferBinaryName(Location location, JavaFileObject file) {
            return file instanceof GameClassFile ? ((GameClassFile) file).className.replace('/', '.')
                : super.inferBinaryName(location, file);
        }

        @Override
        public boolean isSameFile(FileObject first, FileObject second) {
            return first.toUri()
                .equals(second.toUri());
        }

        @Override
        public JavaFileObject getJavaFileForOutput(Location location, String className, JavaFileObject.Kind kind,
            FileObject sibling) {
            String name = className.replace('.', '/');
            return new SimpleJavaFileObject(URI.create("script:///" + name + ".class"), kind) {

                @Override
                public OutputStream openOutputStream() {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    output.put(name, bytes);
                    return bytes;
                }
            };
        }

        @Override
        public Iterable<? extends JavaFileObject> getJavaFileObjectsFromFiles(Iterable<? extends java.io.File> files) {
            return fileManager.getJavaFileObjectsFromFiles(files);
        }

        @Override
        public Iterable<? extends JavaFileObject> getJavaFileObjects(java.io.File... files) {
            return fileManager.getJavaFileObjects(files);
        }

        @Override
        public Iterable<? extends JavaFileObject> getJavaFileObjectsFromStrings(Iterable<String> names) {
            return fileManager.getJavaFileObjectsFromStrings(names);
        }

        @Override
        public Iterable<? extends JavaFileObject> getJavaFileObjects(String... names) {
            return fileManager.getJavaFileObjects(names);
        }

        @Override
        public void setLocation(Location location, Iterable<? extends java.io.File> path) throws IOException {
            fileManager.setLocation(location, path);
        }

        @Override
        public Iterable<? extends java.io.File> getLocation(Location location) {
            return fileManager.getLocation(location);
        }
    }

    private final class GameClassFile extends SimpleJavaFileObject {

        private final String className;

        GameClassFile(String className) {
            super(URI.create("game:///" + className + ".class"), Kind.CLASS);
            this.className = className;
        }

        @Override
        public InputStream openInputStream() throws IOException {
            byte[] file = game.read(className);
            if (file == null) throw new IOException("this side of the game can't load it");
            return new ByteArrayInputStream(names == null ? file : new ClassNames(file).renamed(names::readable));
        }
    }

    private static final class SourceFile extends SimpleJavaFileObject {

        private final ScriptSource source;

        SourceFile(ScriptSource source) {
            super(URI.create("source:///" + source.name + ".java"), Kind.SOURCE);
            this.source = source;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source.text;
        }
    }
}
