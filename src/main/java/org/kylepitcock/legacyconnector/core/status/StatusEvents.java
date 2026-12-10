package org.kylepitcock.legacyconnector.core.status;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * The live health events of the status screen: a bounded, thread-safe ring of deduplicated facts the layer, the mixin audit, the problem
 * collector and the key-conflict detector report while the game runs. Unlike the per-jar translation report (static, written by the
 * loader), an event is created the first time something happens and its count grows afterwards.
 *
 * <p>Side-neutral on purpose: this class imports nothing from Minecraft or the client, so the shared producers ({@code Degraded},
 * {@code LegacyProblems}, the soft-link runtime, the mixin self check) can feed it from a dedicated server too. Only the 1.20.1 status
 * screen reads it; nothing here is sent over the network.
 *
 * <p>Bounded: at most {@link #MAX_EVENTS} distinct events are kept (the oldest is evicted), strings are capped, and the whole class
 * swallows its own failures: recording must never break the caller. Events are identified by (mod, code, symbol); recording the same
 * key again only increments the count (or, with {@code update}, refreshes the summary).
 */
public final class StatusEvents {
    /** How bad an event is; {@link #rank} orders them. */
    public enum Severity {
        INFO(0),
        WARN(1),
        ERROR(2),
        FATAL(3);

        public final int rank;

        Severity(int rank) {
            this.rank = rank;
        }
    }

    public static final String CATEGORY_LAYER_TRANSLATION = "layer-translation";
    public static final String CATEGORY_LAYER_RUNTIME = "layer-runtime";
    public static final String CATEGORY_MOD_RESOURCES = "mod-resources";
    public static final String CATEGORY_ENVIRONMENT = "environment";
    public static final String CATEGORY_UNKNOWN = "unknown";

    /** The layer's own bucket for events that are not about one mod. */
    public static final String LAYER = "legacyconnector";

    public static final int MAX_EVENTS = 512;
    private static final int MAX_SUMMARY = 400;
    private static final int MAX_DETAIL = 800;
    private static final int MAX_SYMBOL = 300;

    /** One immutable event as the screen sees it. */
    public static final class Event {
        public final Severity severity;
        public final String category;
        /** Mod id the event belongs to, or {@link #LAYER} / a class name for layer-wide events. */
        public final String mod;
        public final String code;
        public final String summary;
        public final String detail;
        public final String symbol;
        public final long firstSeen;
        public final int count;

        Event(Severity severity, String category, String mod, String code, String summary, String detail, String symbol,
                long firstSeen, int count) {
            this.severity = severity;
            this.category = category;
            this.mod = mod;
            this.code = code;
            this.summary = summary;
            this.detail = detail;
            this.symbol = symbol;
            this.firstSeen = firstSeen;
            this.count = count;
        }

        public boolean isLayerWide() {
            return mod == null || mod.isEmpty() || LAYER.equals(mod) || mod.startsWith("(");
        }
    }

    private static final class Entry {
        Severity severity;
        final String category;
        final String mod;
        final String code;
        final String symbol;
        String summary;
        String detail;
        final long firstSeen = System.currentTimeMillis();
        int count;

        Entry(Severity severity, String category, String mod, String code, String summary, String detail, String symbol) {
            this.severity = severity;
            this.category = category;
            this.mod = mod;
            this.code = code;
            this.summary = summary;
            this.detail = detail;
            this.symbol = symbol;
        }
    }

    /** Insertion order, so eviction drops the oldest event. Guarded by itself. */
    private static final LinkedHashMap<String, Entry> ENTRIES = new LinkedHashMap<>();
    private static final Comparator<Event> ORDER = Comparator
            .comparingInt((Event e) -> -e.severity.rank)
            .thenComparingLong(e -> e.firstSeen)
            .thenComparing(e -> e.mod, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(e -> e.code);

    private StatusEvents() {
    }

    /** Records one occurrence; a duplicate only increments the count. Safe from any thread; never throws. */
    public static void record(Severity severity, String category, String mod, String code, String summary, String detail, String symbol) {
        record(severity, category, mod, code, summary, detail, symbol, false);
    }

    /** As {@link #record}, but a duplicate refreshes the summary, detail and severity (for events whose state moves, such as the audit). */
    public static void update(Severity severity, String category, String mod, String code, String summary, String detail, String symbol) {
        record(severity, category, mod, code, summary, detail, symbol, true);
    }

    private static void record(Severity severity, String category, String mod, String code, String summary, String detail,
            String symbol, boolean update) {
        try {
            if (severity == null || code == null) return;
            String owner = mod == null ? "" : mod;
            String key = owner + '\u0000' + code + '\u0000' + (symbol == null ? "" : symbol);
            synchronized (ENTRIES) {
                Entry existing = ENTRIES.get(key);
                if (existing != null) {
                    existing.count++;
                    if (update) {
                        existing.severity = severity;
                        existing.summary = cap(summary, MAX_SUMMARY);
                        existing.detail = cap(detail, MAX_DETAIL);
                    }
                    return;
                }
                if (ENTRIES.size() >= MAX_EVENTS) {
                    var it = ENTRIES.entrySet().iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
                Entry entry = new Entry(severity, category == null ? CATEGORY_UNKNOWN : category, owner, code,
                        cap(summary, MAX_SUMMARY), cap(detail, MAX_DETAIL), cap(symbol, MAX_SYMBOL));
                entry.count = 1;
                ENTRIES.put(key, entry);
            }
        } catch (RuntimeException ignored) {
            // diagnostics must never break the caller
        }
    }

    private static String cap(String value, int max) {
        if (value == null) return "";
        value = value.replace('\r', ' ').strip();
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    /** A stable snapshot, most severe first, then oldest first. */
    public static List<Event> snapshot() {
        List<Event> out = new ArrayList<>();
        synchronized (ENTRIES) {
            for (Entry e : ENTRIES.values()) {
                out.add(new Event(e.severity, e.category, e.mod, e.code, e.summary, e.detail, e.symbol, e.firstSeen, e.count));
            }
        }
        out.sort(ORDER);
        return out;
    }

    /** Distinct events (not occurrences). */
    public static int distinct() {
        synchronized (ENTRIES) {
            return ENTRIES.size();
        }
    }

    /** Clears everything (tests). */
    public static void clear() {
        synchronized (ENTRIES) {
            ENTRIES.clear();
        }
    }
}
