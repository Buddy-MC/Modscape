package org.kylepitcock.legacyconnector.v1_20_1.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforgespi.language.IModInfo;

/** One translated (or native) mod as the status screen sees it: the loader's report, parsed defensively. */
public final class StatusReport {
    public record ModEntry(String id, String name, String version, String legacyId) {
    }

    public final String fileName;
    public final String sourceVersion;
    public final int classes;
    public final int compatRedirects;
    public final int virtualFieldRedirects;
    public final int softLinked;
    public final int unresolved;
    public final List<String> softSymbols;
    public final List<String> softMixinSymbols;
    public final List<String> notes;
    public final List<ModEntry> mods;
    public final String rawJson;
    public final boolean translated;
    public final boolean unreadable;

    private StatusReport(String fileName, String sourceVersion, int classes, int compatRedirects, int virtualFieldRedirects,
            int softLinked, int unresolved, List<String> softSymbols, List<String> softMixinSymbols, List<String> notes,
            List<ModEntry> mods, String rawJson, boolean translated, boolean unreadable) {
        this.fileName = fileName;
        this.sourceVersion = sourceVersion;
        this.classes = classes;
        this.compatRedirects = compatRedirects;
        this.virtualFieldRedirects = virtualFieldRedirects;
        this.softLinked = softLinked;
        this.unresolved = unresolved;
        this.softSymbols = softSymbols;
        this.softMixinSymbols = softMixinSymbols;
        this.notes = notes;
        this.mods = mods;
        this.rawJson = rawJson;
        this.translated = translated;
        this.unreadable = unreadable;
    }

    /** A jar with a readable report. Returns {@code null} when the JSON is not an object (the caller falls back to a native entry). */
    public static StatusReport parse(String rawJson) {
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(rawJson);
            if (!parsed.isJsonObject()) return null;
            root = parsed.getAsJsonObject();
        } catch (RuntimeException e) {
            return null;
        }
        List<ModEntry> mods = new ArrayList<>();
        JsonArray modArray = array(root, "mods");
        if (modArray != null) {
            for (JsonElement element : modArray) {
                if (!element.isJsonObject()) continue;
                JsonObject mod = element.getAsJsonObject();
                mods.add(new ModEntry(str(mod, "id", "?"), str(mod, "name", str(mod, "id", "?")),
                        str(mod, "version", ""), str(mod, "legacyId", "")));
            }
        }
        return new StatusReport(str(root, "fileName", ""), str(root, "sourceVersion", ""),
                integer(root, "classes"), integer(root, "compatRedirects"), integer(root, "virtualFieldRedirects"),
                integer(root, "softLinked"), integer(root, "unresolved"),
                strings(root, "softSymbols"), strings(root, "softMixinSymbols"), strings(root, "notes"),
                List.copyOf(mods), rawJson, true, false);
    }

    /** A mod without a translation report: a native 1.21.1 build, or the layer itself. */
    public static StatusReport nativeReport(IModInfo info) {
        String id = info.getModId();
        String name = info.getDisplayName();
        String version = info.getVersion() == null ? "" : info.getVersion().toString();
        Path path = null;
        try {
            path = info.getOwningFile().getFile().getFilePath();
        } catch (RuntimeException ignored) {
        }
        String file = path == null ? "" : path.getFileName().toString();
        return new StatusReport(file, "1.21.1", 0, 0, 0, 0, 0, List.of(), List.of(), List.of(),
                List.of(new ModEntry(id, name == null || name.isBlank() ? id : name, version, "")),
                "", false, false);
    }

    public String displayName() {
        return mods.isEmpty() || mods.get(0).name() == null || mods.get(0).name().isBlank()
                ? modId() : mods.get(0).name();
    }

    public String modId() {
        if (!mods.isEmpty()) return mods.get(0).id();
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    public String version() {
        return mods.isEmpty() ? "" : mods.get(0).version();
    }

    /** 0 clean, 1 warning, 2 error. */
    public int severity() {
        if (unreadable || unresolved > 0) return 2;
        if (softLinked > 0) return 1;
        return 0;
    }

    public boolean hasProblems() {
        return severity() > 0;
    }

    private static JsonArray array(JsonObject root, String key) {
        JsonElement element = root.get(key);
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
    }

    private static List<String> strings(JsonObject root, String key) {
        JsonArray array = array(root, key);
        if (array == null) return List.of();
        List<String> out = new ArrayList<>();
        for (JsonElement element : array) {
            if (element.isJsonPrimitive()) out.add(element.getAsString());
        }
        return List.copyOf(out);
    }

    private static String str(JsonObject root, String key, String fallback) {
        JsonElement element = root.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    private static int integer(JsonObject root, String key) {
        JsonElement element = root.get(key);
        try {
            return element == null || !element.isJsonPrimitive() ? 0 : element.getAsInt();
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
