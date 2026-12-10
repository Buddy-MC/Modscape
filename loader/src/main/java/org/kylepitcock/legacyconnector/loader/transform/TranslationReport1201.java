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
    private static final int MAX_MIXIN_LINES = 60;

    private TranslationReport1201() {
    }

    /** Data and resource conversion counts of one jar, for the status screen's Data tab. */
    public static final class DataReport {
        public int total;
        public java.util.Map<String, Integer> counts = java.util.Map.of();

        public static DataReport from(org.kylepitcock.legacyconnector.loader.resource.DataConverter1201.Stats stats) {
            DataReport r = new DataReport();
            r.total = stats.total();
            r.counts = java.util.Map.copyOf(stats.counts);
            return r;
        }
    }

    /**
     * The mixin health of one jar, for the status screen's Mixins tab. Built from {@link Mixin1201.Stats} while the jar is translated;
     * counts are exact, detail lists are capped. Null on {@code Result} for jars translated before this field existed.
     */
    public static final class MixinReport {
        public int classes;
        public int stringsMoved;
        public int requireRelaxed;
        public int localsFailsoft;
        public int exact;
        public int repaired;
        public int dropped;
        public int relocated;
        public int unproven;
        public int atExact;
        public int atRepaired;
        public int atDropped;
        public int membersRenamed;
        public int shadowsRetargeted;
        public int shadowsRemoved;
        public java.util.List<String> droppedClasses = java.util.List.of();
        public java.util.List<String> droppedTargets = java.util.List.of();
        public java.util.List<String> hooks = java.util.List.of();
        public java.util.List<String> notes = java.util.List.of();

        public static MixinReport from(Mixin1201.Stats stats) {
            MixinReport r = new MixinReport();
            r.classes = stats.mixinClasses;
            r.stringsMoved = stats.stringsMoved;
            r.requireRelaxed = stats.requireRemoved;
            r.localsFailsoft = stats.localsRelaxed;
            r.exact = stats.repair.exact;
            r.repaired = stats.repair.repaired;
            r.dropped = stats.repair.dropped;
            r.relocated = stats.repair.relocated;
            r.unproven = stats.repair.unproven;
            r.atExact = stats.repair.atExact;
            r.atRepaired = stats.repair.atRepaired;
            r.atDropped = stats.repair.atDropped;
            r.membersRenamed = stats.membersRenamed;
            r.shadowsRetargeted = stats.shadowsRetargeted;
            r.shadowsRemoved = stats.unusedShadowsRemoved;
            r.droppedClasses = java.util.List.copyOf(stats.droppedClasses);
            r.droppedTargets = java.util.List.copyOf(stats.repair.droppedTargets);
            java.util.List<String> hooks = new java.util.ArrayList<>();
            for (var hook : stats.repair.hooks) {
                hooks.add(hook.className().replace('/', '.') + "." + hook.methodName() + " " + hook.descriptor() + " -> " + hook.type());
            }
            r.hooks = java.util.List.copyOf(hooks);
            r.notes = java.util.List.copyOf(stats.repair.notes);
            return r;
        }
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
        if (result.mixins != null) root.add("mixins", mixins(result.mixins));
        if (result.data != null) root.add("data", data(result.data));
        JsonArray notes = new JsonArray();
        for (int i = 0; i < result.notes.size() && i < MAX_NOTES; i++) {
            String note = result.notes.get(i);
            notes.add(note.length() <= MAX_NOTE_CHARS ? note : note.substring(0, MAX_NOTE_CHARS) + "...");
        }
        root.add("notes", notes);
        return GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
    }

    private static JsonObject data(DataReport d) {
        JsonObject o = new JsonObject();
        o.addProperty("total", d.total);
        JsonObject counts = new JsonObject();
        for (var e : new java.util.TreeMap<>(d.counts).entrySet()) counts.addProperty(e.getKey(), e.getValue());
        o.add("counts", counts);
        return o;
    }

    private static JsonObject mixins(MixinReport m) {
        JsonObject o = new JsonObject();
        o.addProperty("classes", m.classes);
        o.addProperty("stringsMoved", m.stringsMoved);
        o.addProperty("requireRelaxed", m.requireRelaxed);
        o.addProperty("localsFailsoft", m.localsFailsoft);
        o.addProperty("exact", m.exact);
        o.addProperty("repaired", m.repaired);
        o.addProperty("dropped", m.dropped);
        o.addProperty("relocated", m.relocated);
        o.addProperty("unproven", m.unproven);
        o.addProperty("atExact", m.atExact);
        o.addProperty("atRepaired", m.atRepaired);
        o.addProperty("atDropped", m.atDropped);
        o.addProperty("membersRenamed", m.membersRenamed);
        o.addProperty("shadowsRetargeted", m.shadowsRetargeted);
        o.addProperty("shadowsRemoved", m.shadowsRemoved);
        o.add("droppedClasses", capped(m.droppedClasses, MAX_MIXIN_LINES));
        o.add("droppedTargets", capped(m.droppedTargets, MAX_MIXIN_LINES));
        o.add("hooks", capped(m.hooks, MAX_MIXIN_LINES));
        o.add("notes", capped(m.notes, MAX_MIXIN_LINES));
        return o;
    }

    private static JsonArray capped(java.util.List<String> values, int max) {
        JsonArray array = new JsonArray();
        for (int i = 0; i < values.size() && i < max; i++) array.add(values.get(i));
        return array;
    }
}
