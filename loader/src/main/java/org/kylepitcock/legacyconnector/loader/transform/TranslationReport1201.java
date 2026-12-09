package org.kylepitcock.legacyconnector.loader.transform;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import org.kylepitcock.legacyconnector.loader.LegacyJar;
import org.kylepitcock.legacyconnector.loader.LegacyModDecl;

/**
 * The machine-readable report the in-game status screen reads: one {@code META-INF/legacyconnector/report.json} per translated jar.
 * Counts are exact; detail lists are capped so a large mod cannot bloat its translated jar. The runtime treats the file as untrusted input
 * (unknown fields ignored, parse failures shown as an unreadable report).
 */
public final class TranslationReport1201 {
    static final String RESOURCE = "META-INF/legacyconnector/report.json";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final int MAX_SYMBOLS = 100;
    private static final int MAX_NOTES = 200;
    private static final int MAX_NOTE_CHARS = 600;

    private TranslationReport1201() {
    }

    public static byte[] json(LegacyJar jar, LegacyJarTransformer.Result result) {
        JsonObject root = new JsonObject();
        root.addProperty("schema", 1);
        root.addProperty("fileName", jar.fileName());
        root.addProperty("sourceVersion", jar.sourceVersion != null ? jar.sourceVersion.id()
                : jar.version != null ? jar.version.id() : "1.20.1");
        root.addProperty("classes", result.classes);
        root.addProperty("compatRedirects", result.compatRedirects);
        root.addProperty("virtualFieldRedirects", result.virtualFieldRedirects);
        root.addProperty("softLinked", result.softLinked);
        root.addProperty("unresolved", result.links.errorCount());

        JsonArray mods = new JsonArray();
        for (LegacyModDecl mod : jar.mods) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", mod.modernId());
            entry.addProperty("legacyId", mod.legacyId);
            if (mod.name != null) entry.addProperty("name", mod.name);
            if (mod.version != null) entry.addProperty("version", mod.version);
            mods.add(entry);
        }
        root.add("mods", mods);
        root.add("softSymbols", capped(result.softSymbols, MAX_SYMBOLS));
        root.add("softMixinSymbols", capped(result.softMixinSymbols, MAX_SYMBOLS));
        JsonArray notes = new JsonArray();
        for (int i = 0; i < result.notes.size() && i < MAX_NOTES; i++) {
            String note = result.notes.get(i);
            notes.add(note.length() <= MAX_NOTE_CHARS ? note : note.substring(0, MAX_NOTE_CHARS) + "...");
        }
        root.add("notes", notes);
        return GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
    }

    private static JsonArray capped(java.util.List<String> values, int max) {
        JsonArray array = new JsonArray();
        for (int i = 0; i < values.size() && i < max; i++) array.add(values.get(i));
        return array;
    }
}
