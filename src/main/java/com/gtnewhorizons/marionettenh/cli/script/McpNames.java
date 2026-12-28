package com.gtnewhorizons.marionettenh.cli.script;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The names GTNH's sources use for vanilla's methods and fields, which a real pack only knows as func_ and field_. */
final class McpNames {

    /** build.gradle.kts puts them in the CLI jar. */
    private static final String[] FILES = { "/mcp/methods.csv", "/mcp/fields.csv" };
    private static final Pattern SRG_NAME = Pattern.compile("\\b(?:func|field)_\\d+_\\w+");

    private final Map<String, String> readable = new HashMap<>();
    private final Map<String, List<String>> srg = new HashMap<>();

    static McpNames load() throws IOException {
        McpNames names = new McpNames();
        for (String file : FILES) {
            InputStream in = McpNames.class.getResourceAsStream(file);
            if (in == null) throw new IOException("the CLI jar has no " + file + ", build it with gradlew cliJar");
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    String[] cells = line.split(",", 3);
                    names.add(cells[0], cells[1]);
                }
            }
        }
        return names;
    }

    void add(String srgName, String mcpName) {
        readable.put(srgName, mcpName);
        srg.computeIfAbsent(mcpName, key -> new ArrayList<>())
            .add(srgName);
    }

    /** The MCP name of an SRG name. Any other name comes back as it is. */
    String readable(String name) {
        return readable.getOrDefault(name, name);
    }

    /** Every SRG name that has this MCP name, which can be members of unrelated classes. Null when none has. */
    List<String> srg(String mcpName) {
        return srg.get(mcpName);
    }

    static boolean hasSrgName(String text) {
        return SRG_NAME.matcher(text)
            .find();
    }

    /** Text such as a stack trace, with MCP names in it. */
    String readableText(String text) {
        Matcher matcher = SRG_NAME.matcher(text);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) matcher.appendReplacement(out, Matcher.quoteReplacement(readable(matcher.group())));
        return matcher.appendTail(out)
            .toString();
    }
}
