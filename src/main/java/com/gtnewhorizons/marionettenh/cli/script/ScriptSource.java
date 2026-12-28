package com.gtnewhorizons.marionettenh.cli.script;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A script as text, from --code or --file. */
final class ScriptSource {

    static final String SCRIPT_CLASS = "com.gtnewhorizons.marionettenh.common.script.Script";

    /** Where a project keeps scripts that --file finds by name alone. */
    private static final String PROJECT_FOLDER = "marionette";
    private static final String BUNDLED_FOLDER = "/assets/marionettenh/scripts/";
    private static final String SUFFIX = ".java";
    private static final String CODE_NAME = "Code";
    private static final Pattern IMPORT = Pattern.compile("\\G\\s*import\\s[^;]+;");
    /** Where a ; doesn't end a statement: "a;b", ';' and // a; b */
    private static final Pattern TEXT_OR_COMMENT = Pattern.compile(
        "\"\"\"[\\s\\S]*?\"\"\"|\"[^\"\\\\]*(?:\\\\.[^\"\\\\]*)*\"|'[^'\\\\]*(?:\\\\.[^'\\\\]*)*'|//.*|/\\*[\\s\\S]*?\\*/");
    private static final String[] IMPORTS = { SCRIPT_CLASS, "java.util.*", "net.minecraft.block.Block",
        "net.minecraft.entity.*", "net.minecraft.entity.player.*", "net.minecraft.init.*", "net.minecraft.item.*",
        "net.minecraft.nbt.*", "net.minecraft.server.MinecraftServer", "net.minecraft.tileentity.*",
        "net.minecraft.util.*", "net.minecraft.world.*", "net.minecraftforge.common.*", "cpw.mods.fml.common.*" };
    private static final String[] CLIENT_IMPORTS = { "net.minecraft.client.Minecraft", "net.minecraft.client.gui.*" };

    /** Of the script's class, without its package. */
    final String name;
    final String text;

    ScriptSource(String name, String text) {
        this.name = name;
        this.text = text;
    }

    /** The body of a run method, or a single expression to return. Its lines keep their numbers. */
    static ScriptSource ofCode(String code, boolean onClient) {
        StringBuilder out = new StringBuilder();
        for (String name : IMPORTS) out.append("import ")
            .append(name)
            .append("; ");
        if (onClient) for (String name : CLIENT_IMPORTS) out.append("import ")
            .append(name)
            .append("; ");
        Matcher own = IMPORT.matcher(code);
        int bodyStart = 0;
        while (own.find()) bodyStart = own.end();
        String body = code.substring(bodyStart);
        out.append(code, 0, bodyStart)
            .append(" public class " + CODE_NAME + " extends Script { public Object run() throws Throwable { ");
        if (TEXT_OR_COMMENT.matcher(body)
            .replaceAll("")
            .indexOf(';') < 0)
            out.append("return ")
                .append(body)
                .append("\n; }}");
        // javac takes code after an if for reachable, so the body can end in a return of its own or not
        else out.append("if (true) { ")
            .append(body)
            .append("\n} return null; }}");
        return new ScriptSource(CODE_NAME, out.toString());
    }

    /** A path, or a name to look for in the project's marionette folder and then among Marionette's own scripts. */
    static ScriptSource ofFile(String file) throws IOException {
        File path = new File(file);
        String base = path.getName();
        if (!base.endsWith(SUFFIX)) base += SUFFIX;
        String name = base.substring(0, base.length() - SUFFIX.length());
        if (path.isFile()) return new ScriptSource(name, read(path));
        if (path.getParent() == null) {
            File own = new File(PROJECT_FOLDER, base);
            if (own.isFile()) return new ScriptSource(name, read(own));
            try (InputStream in = ScriptSource.class.getResourceAsStream(BUNDLED_FOLDER + base)) {
                if (in != null) return new ScriptSource(name, new String(readAll(in), StandardCharsets.UTF_8));
            }
        }
        throw new IOException(
            "no script at " + path.getAbsolutePath()
                + (path.getParent() == null
                    ? ", in " + new File(PROJECT_FOLDER).getAbsolutePath() + " or among Marionette's own scripts"
                    : ""));
    }

    /** The same text always has the same key, so a game that has the script already needs nothing compiled. */
    String key() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest((name + "\n" + text).getBytes(StandardCharsets.UTF_8));
            return new BigInteger(1, digest).toString(16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
