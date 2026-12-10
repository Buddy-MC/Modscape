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

    /** Structured mixin translation health from the loader's report; null on reports written before this field existed. */
    public static final class MixinInfo {
        public final int classes;
        public final int stringsMoved;
        public final int requireRelaxed;
        public final int localsFailsoft;
        public final int exact;
        public final int repaired;
        public final int dropped;
        public final int relocated;
        public final int unproven;
        public final int atExact;
        public final int atRepaired;
        public final int atDropped;
        public final int membersRenamed;
        public final int shadowsRetargeted;
        public final int shadowsRemoved;
        public final List<String> droppedClasses;
        public final List<String> droppedTargets;
        public final List<String> hooks;
        public final List<String> notes;

        private MixinInfo(JsonObject o) {
            classes = integer(o, "classes");
            stringsMoved = integer(o, "stringsMoved");
            requireRelaxed = integer(o, "requireRelaxed");
            localsFailsoft = integer(o, "localsFailsoft");
            exact = integer(o, "exact");
            repaired = integer(o, "repaired");
            dropped = integer(o, "dropped");
            relocated = integer(o, "relocated");
            unproven = integer(o, "unproven");
            atExact = integer(o, "atExact");
            atRepaired = integer(o, "atRepaired");
            atDropped = integer(o, "atDropped");
            membersRenamed = integer(o, "membersRenamed");
            shadowsRetargeted = integer(o, "shadowsRetargeted");
            shadowsRemoved = integer(o, "shadowsRemoved");
            droppedClasses = List.copyOf(strings(o, "droppedClasses"));
            droppedTargets = List.copyOf(strings(o, "droppedTargets"));
            hooks = List.copyOf(strings(o, "hooks"));
            notes = List.copyOf(strings(o, "notes"));
        }

        /** True when the jar declares at least one mixin (an empty object is still useful: it says "none"). */
        public boolean present() {
            return classes > 0;
        }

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
    /** Data and resource conversion counts of the jar (null on older reports). */
    public static final class DataInfo {
        public final int total;
        public final java.util.Map<String, Integer> counts;

        private DataInfo(JsonObject o) {
            total = integer(o, "total");
            java.util.Map<String, Integer> map = new java.util.TreeMap<>();
            JsonElement element = o.get("counts");
            if (element != null && element.isJsonObject()) {
                JsonObject c = element.getAsJsonObject();
                for (var e : c.entrySet()) map.put(e.getKey(), integer(c, e.getKey()));
            }
            counts = java.util.Collections.unmodifiableMap(map);
        }
    }

    /** Where the runtime read this report and what the cached jar looks like. Filled by the index on its worker. */
    public static final class CacheInfo {
        public final Path jarPath;
        public final Path sidecarPath;
        public final boolean sidecarPresent;
        public final long size;
        public final long modified;
        public final boolean stale;
        public final String digest;
        public final String translatedAt;
        public final String translatorVersion;
        public final String originalSha256;

        public CacheInfo(Path jarPath, Path sidecarPath, boolean sidecarPresent, long size, long modified, boolean stale,
                String digest, String translatedAt, String translatorVersion, String originalSha256) {
            this.jarPath = jarPath;
            this.sidecarPath = sidecarPath;
            this.sidecarPresent = sidecarPresent;
            this.size = size;
            this.modified = modified;
            this.stale = stale;
            this.digest = digest;
            this.translatedAt = translatedAt;
            this.translatorVersion = translatorVersion;
            this.originalSha256 = originalSha256;
        }
    }

    public final List<ModEntry> mods;
    public final String rawJson;
    public final boolean translated;
    public final boolean unreadable;
    public final MixinInfo mixins;
    public final DataInfo data;
    /** Set by {@link StatusReportIndex} before the list is published; null for entries built without a file. */
    public CacheInfo cache;

    private StatusReport(String fileName, String sourceVersion, int classes, int compatRedirects, int virtualFieldRedirects,
            int softLinked, int unresolved, List<String> softSymbols, List<String> softMixinSymbols, List<String> notes,
            List<ModEntry> mods, String rawJson, boolean translated, boolean unreadable, MixinInfo mixins, DataInfo data) {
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
        this.mixins = mixins;
        this.data = data;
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
        JsonElement mixinElement = root.get("mixins");
        MixinInfo mixins = mixinElement != null && mixinElement.isJsonObject() ? new MixinInfo(mixinElement.getAsJsonObject()) : null;
        JsonElement dataElement = root.get("data");
        DataInfo data = dataElement != null && dataElement.isJsonObject() ? new DataInfo(dataElement.getAsJsonObject()) : null;
        return new StatusReport(str(root, "fileName", ""), str(root, "sourceVersion", ""),
                integer(root, "classes"), integer(root, "compatRedirects"), integer(root, "virtualFieldRedirects"),
                integer(root, "softLinked"), integer(root, "unresolved"),
                strings(root, "softSymbols"), strings(root, "softMixinSymbols"), strings(root, "notes"),
                List.copyOf(mods), rawJson, true, false, mixins, data);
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
                "", false, false, null, null);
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

    /** 0 loaded, 2 failed to load: the jar is unreadable or has references that could not be linked. Not about feature health. */
    public int loadStatus() {
        if (unreadable) return 2;
        if (translated && unresolved > 0) return 2;
        return 0;
    }

    /** 0 complete, 1 degraded, 2 damaged: how much of the translated behaviour actually works once the jar loaded. */
    public int featureSeverity() {
        if (mixins != null && (mixins.dropped > 0 || mixins.atDropped > 0)) return 2;
        if (softLinked > 0) return 1;
        if (mixins != null && (mixins.relocated > 0 || mixins.unproven > 0 || mixins.repaired > 0 || mixins.atRepaired > 0)) return 1;
        return 0;
    }

    /** Every id this report declares (modern and legacy), for matching live events. */
    public java.util.Set<String> ids() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (ModEntry mod : mods) {
            if (mod.id() != null && !mod.id().isBlank()) out.add(mod.id().toLowerCase(java.util.Locale.ROOT));
            if (mod.legacyId() != null && !mod.legacyId().isBlank()) out.add(mod.legacyId().toLowerCase(java.util.Locale.ROOT));
        }
        if (out.isEmpty()) out.add(modId().toLowerCase(java.util.Locale.ROOT));
        return out;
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
