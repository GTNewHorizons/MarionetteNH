package com.gtnewhorizons.marionettenh.cli.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.gtnewhorizons.marionettenh.util.Json;

class ByteSearchTest {

    private static final String REPORT = "{\"findings\":["
        + finding("WARNING", "OVERRIDE_LOST", "crops", "a/Farm", "", "lib/Base.info (Ljava/util/List;)V", false)
        + ","
        + finding("ERROR", "MISSING_CLASS", "ae2", "a/GT", "116", "lib/Gone.<init> (J)V", false)
        + ","
        + finding("ERROR", "MISSING_CLASS", "ae2", "a/GT", "118", "lib/Gone", false)
        + ","
        + finding("ERROR", "MISSING_METHOD", "crops", "a/Farm", "7,9", "lib/Api$In.call (I)V", false)
        + ","
        + finding("ERROR", "MIXIN_SHADOW_TARGET_NOT_FOUND", "api-1.0", "a/SomeMixin", "", "lib/Api.radius I", false)
        + ","
        + finding("ERROR", "MISSING_FIELD", "old", "a/Old", "1", "lib/Api.was I", true)
        + ","
        + finding("ERROR", "MIXIN_TARGET_METHOD_NOT_FOUND", "vp", "a/M", "", "net/minecraft/item/Item", false)
        + ","
        + finding("INFO", "MIXIN_SELECTOR_INVALID", "old", "a/Old", "", "lib/Api", false)
        + "]}";

    @Test
    void oneLineForEachBrokenThing() {
        Map<String, Object> result = summary(null, null, 200);
        assertEquals(3, result.get("missing"));
        assertEquals(1, result.get("warnings"));
        assertFalse(result.containsKey("truncated"));
        // Both uses of the missing class are one line. What the pack already had and Minecraft's own aren't there, and
        // the new jar goes by its own name.
        assertEquals(
            "{\"ae2.jar\":[\"MISSING_CLASS lib.Gone @ GT:116, GT:118\"],"
                + "\"api-2.0.jar\":[\"MIXIN_SHADOW_TARGET_NOT_FOUND lib.Api.radius I @ SomeMixin\"],"
                + "\"crops.jar\":[\"MISSING_METHOD lib.Api$In.call(I)V @ Farm:7,9\","
                + "\"OVERRIDE_LOST lib.Base.info(Ljava/util/List;)V @ Farm\"]}",
            Json.write(result.get("byJar")));
    }

    @Test
    void filtersAndTheLimitApply() {
        assertEquals(1, summary(Pattern.compile("^api-2"), null, 200).get("missing"));
        assertEquals(1, summary(null, Pattern.compile("^lib\\.Gone"), 200).get("missing"));
        Map<String, Object> cut = summary(null, null, 1);
        assertEquals(3, cut.get("missing"));
        assertEquals(Boolean.TRUE, cut.get("truncated"));
        assertEquals(1, ((Map<?, ?>) cut.get("byJar")).size());
    }

    @Test
    void aTargetReadsLikeJava() {
        assertEquals("a.b.Api.call(La/b/C;)V", ByteSearch.target("MISSING_METHOD", "a/b/Api.call (La/b/C;)V"));
        assertEquals("a.b.Api.count I", ByteSearch.target("MISSING_FIELD", "a/b/Api.count I"));
        assertEquals("La/b/Api;call()V", ByteSearch.target("MIXIN_AT_TARGET_NOT_FOUND", "La/b/Api;call()V"));
        assertEquals("Loader.run()V", ByteSearch.target("MISSING_METHOD", "Loader.run ()V"));
    }

    @Test
    void pathsAreQuotedForAnArgumentFile() {
        List<File> none = Collections.emptyList();
        List<String> lines = ByteSearch.arguments(
            new File("tool.jar"),
            Collections.singletonList(new File("C:\\my mods\\api-1.0.jar")),
            Collections.singletonList(new File("api-1.0.jar")),
            Collections.singletonList(new File("api-2.0.jar")),
            none,
            new File("out.json"));
        assertTrue(lines.contains("\"C:\\\\my mods\\\\api-1.0.jar\""), String.valueOf(lines));
        assertEquals("\"api-1.0\"", lines.get(lines.indexOf("--target") + 1));
        assertFalse(lines.contains("--platform"));
    }

    private static Map<String, Object> summary(Pattern from, Pattern to, int limit) {
        return ByteSearch.summary(
            (Map<?, ?>) Json.parse(REPORT),
            Collections.singletonMap("api-1.0", "api-2.0.jar"),
            from,
            to,
            limit);
    }

    private static String finding(String severity, String code, String jar, String user, String lines, String member,
        boolean preexisting) {
        return String.join(
            ",",
            Arrays.asList(
                "{\"severity\":\"" + severity + "\"",
                "\"code\":\"" + code + "\"",
                "\"preexisting\":" + preexisting,
                "\"ignored\":false",
                "\"consumerArtifact\":\"" + jar + "\"",
                "\"consumerClass\":\"" + user + "\"",
                "\"lines\":[" + lines + "]",
                "\"targetMember\":\"" + member + "\"}"));
    }
}
