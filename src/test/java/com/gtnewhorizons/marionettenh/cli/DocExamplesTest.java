package com.gtnewhorizons.marionettenh.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.command.ArgSpec.ArgException;
import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Whoever finds this repo copies the commands in its docs, so each one has to be one the CLI takes. */
class DocExamplesTest {

    private static final Pattern BLOCK = Pattern.compile("```bash\\n(.*?)```", Pattern.DOTALL);

    private static final Pattern CALL = Pattern.compile("(^|/)marionette ");

    @Test
    void everyCommandInTheDocsParses() throws Exception {
        StringBuilder docs = new StringBuilder();
        for (String page : new String[] { "README.md", "AGENTS.md", "docs/guide.md", "docs/agents.md",
            "docs/internals.md", "docs/commands.md" }) {
            docs.append(new String(Files.readAllBytes(new File(page).toPath()), StandardCharsets.UTF_8))
                .append('\n');
        }
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        Matcher block = BLOCK.matcher(
            docs.toString()
                .replace("\r", ""));
        while (block.find()) {
            for (String line : block.group(1)
                .split("\n")) {
                Matcher call = CALL.matcher(line);
                if (!call.find()) continue;
                String command = line.substring(call.end())
                    .replaceAll("\\s+# .*", "");
                List<String> tokens = new ArrayList<>(Main.tokenize(command));
                // The options that come before the command
                while (!tokens.isEmpty() && (tokens.get(0)
                    .startsWith("--")
                    || tokens.get(0)
                        .startsWith("@"))) {
                    boolean option = tokens.remove(0)
                        .startsWith("--");
                    if (option) tokens.remove(0);
                }
                CommandSpec spec = tokens.isEmpty() ? null : CommandTable.get(tokens.get(0));
                // help, session and mcp are the CLI's own
                if (spec == null) continue;
                List<String> args = tokens.subList(1, tokens.size());
                try {
                    Fields.take(args);
                    spec.validate(Main.parseArgs(spec, args));
                    checked++;
                } catch (ArgException e) {
                    wrong.add(line + ": " + e.getMessage());
                }
            }
        }
        assertEquals(Collections.emptyList(), wrong);
        assertTrue(checked > 30, "only found " + checked);
    }
}
