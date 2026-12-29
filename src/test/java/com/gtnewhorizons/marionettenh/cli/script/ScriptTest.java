package com.gtnewhorizons.marionettenh.cli.script;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.common.script.ScriptRunner;
import com.gtnewhorizons.marionettenh.network.CommandException;

/** Compiles scripts the way the CLI does and runs them the way the game does, with this JVM's classes as the game's. */
public class ScriptTest {

    private static final int JAVA = Scripts.major(System.getProperty("java.version"));

    /** Stands in for a vanilla class in a pack. */
    public static class Machine {

        private int field_1_a = 5;

        public int func_1_a() {
            return field_1_a;
        }

        public int func_2_b(int times) {
            return func_1_a() * times;
        }
    }

    public interface Job {

        int func_3_c(int value);
    }

    @Test
    void sourceNamesReachMembersThatOnlyHaveSrgNames() throws Exception {
        String code = "import com.gtnewhorizons.marionettenh.cli.script.ScriptTest.*;\n"
            + "class Better extends Machine { public int getHeat() { return super.getHeat() + 1; } }\n"
            + "Machine better = new Better();\n"
            + "Job job = value -> value * 100;\n"
            // An override is only called from getHeatTimes when it got the real name
            + "print(better.getHeatTimes(10));\n"
            + "print(job.apply(better.getHeat()));\n"
            + "set(better, \"heat\", 7);\n"
            + "print(get(better, \"heat\"));\n"
            + "return call(better, \"getHeatTimes\", 2);";
        Map<?, ?> result = run(code, null);
        assertEquals("60\n600\n7\n", result.get("printed"));
        assertEquals(16, result.get("value"));
    }

    @Test
    void codeIsAnExpressionOrStatementsWithOrWithoutAReturn() throws Exception {
        assertEquals(3, run("1 + 2 // three", null).get("value"));
        assertEquals(Arrays.asList(1, 2), run("new int[]{1,2}", null).get("value"));
        assertEquals(4, run("\"a;\\\"b\".length() + (';' - ';') /* c; */ // d; e", null).get("value"));
        assertEquals(Collections.singletonList(1), run("return new int[] { 1 };", null).get("value"));
        assertNull(run("print(arg(\"top\", 1) + arg(\"dim\", 0));", "top=5 dim=-1").get("value"));
        assertNull(run("while (true) { break; }", null).get("value"));
    }

    @Test
    void compileErrorsGiveTheLineAsTyped() throws Exception {
        List<?> errors = (List<?>) compile(ScriptSource.ofCode("int a = 1;\nint b = nothing;", false)).get("errors");
        Map<?, ?> error = (Map<?, ?>) errors.get(0);
        assertEquals(2L, error.get("line"));
        assertEquals("int b = nothing;", error.get("source"));
        errors = (List<?>) compile(ScriptSource.ofCode("nothing", false)).get("errors");
        assertEquals("return nothing", ((Map<?, ?>) errors.get(0)).get("source"));
    }

    @Test
    void aFailureKeepsWhatTheScriptSaidBeforeIt() {
        CommandException thrown = assertThrows(
            CommandException.class,
            () -> run("print(1);\nObject none = null;\nnone.hashCode();", null));
        assertEquals("script_failed", thrown.code);
        assertEquals("1\n", thrown.detail.get("printed"));
        List<?> trace = (List<?>) thrown.detail.get("trace");
        assertEquals(2, trace.size(), trace.toString());
        assertTrue(
            trace.get(1)
                .toString()
                .contains("Code.java:3"),
            trace.toString());

        thrown = assertThrows(
            CommandException.class,
            () -> run("check(\"a\", true); checkEquals(\"b\", 1, 2L); return 9;", null));
        assertEquals("check_failed", thrown.code);
        assertEquals("1 of 2 checks failed: b: expected 1, got 2", thrown.getMessage());
        assertEquals(9, thrown.detail.get("value"));
    }

    @Test
    void aLoopThatChecksTheTimeStopsAtTheTimeout() {
        CommandException thrown = assertThrows(
            CommandException.class,
            () -> run("while (true) checkTime();", null, 0.05));
        assertEquals("timeout", thrown.code);
    }

    @Test
    void timedCodeComesBackAsItsSpread() throws Exception {
        // Until the JIT gets to it each call allocates 16 bytes more, and 20 ms was too short on a busy machine
        Map<?, ?> samples = (Map<?, ?>) run("time(\"new\", () -> new byte[1000]);", "warmup=500 millis=20")
            .get("samples");
        Map<?, ?> bytes = (Map<?, ?>) samples.get("new allocated");
        assertEquals(1016.0, (Double) bytes.get("median"), 8);
        Map<?, ?> time = (Map<?, ?>) samples.get("new");
        double last = 0;
        for (String key : new String[] { "min", "median", "p95", "max" }) {
            assertTrue((Double) time.get(key) >= last, time.toString());
            last = (Double) time.get(key);
        }
    }

    @Test
    void bundledScriptsCompile() throws Exception {
        String[] scripts = new File("src/main/resources/assets/marionettenh/scripts").list();
        assertTrue(scripts.length > 0);
        for (String script : scripts) assertNull(compile(ScriptSource.ofFile(script)).get("errors"), script);
    }

    // ---- the CLI and the game without a socket between them ----

    private static Map<?, ?> run(String code, String args) throws Exception {
        return run(code, args, 60);
    }

    private static Map<?, ?> run(String code, String args, double timeout) throws Exception {
        ScriptSource source = ScriptSource.ofCode(code, false);
        Map<String, Object> built = compile(source);
        assertNull(built.get("errors"));
        built.put("key", source.key());
        ScriptRunner.store(built);
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("key", source.key());
        request.put("args", args);
        request.put("timeout", timeout);
        return (Map<?, ?>) ScriptRunner.runHere(request);
    }

    private static Map<String, Object> compile(ScriptSource source) throws IOException {
        McpNames names = new McpNames();
        names.add("field_1_a", "heat");
        names.add("func_1_a", "getHeat");
        names.add("func_2_b", "getHeatTimes");
        names.add("func_3_c", "apply");
        return new ScriptCompiler(new OwnClasses(), names, JAVA).compile(source, JAVA);
    }

    private static final class OwnClasses extends GameClasses {

        OwnClasses() {
            super(null);
        }

        @Override
        List<String> list(String packageName) throws IOException {
            List<String> out = new ArrayList<>();
            for (String entry : System.getProperty("java.class.path")
                .split(File.pathSeparator)) {
                File file = new File(entry);
                if (file.isDirectory()) {
                    String[] names = new File(file, packageName).list();
                    if (names != null) for (String name : names) add(packageName + "/" + name, packageName, out);
                } else if (file.isFile()) {
                    try (ZipFile zip = new ZipFile(file)) {
                        for (ZipEntry found : Collections.list(zip.entries())) add(found.getName(), packageName, out);
                    }
                }
            }
            return out;
        }

        private static void add(String path, String packageName, List<String> out) {
            if (path.endsWith(".class") && path.lastIndexOf('/') == packageName.length()
                && path.startsWith(packageName)) out.add(path.substring(0, path.length() - ".class".length()));
        }

        @Override
        byte[] read(String className) throws IOException {
            try (InputStream in = ScriptTest.class.getResourceAsStream("/" + className + ".class")) {
                if (in == null) return null;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                for (int b; (b = in.read()) != -1;) out.write(b);
                return out.toByteArray();
            }
        }
    }
}
