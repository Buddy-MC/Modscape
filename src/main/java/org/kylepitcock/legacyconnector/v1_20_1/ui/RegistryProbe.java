package org.kylepitcock.legacyconnector.v1_20_1.ui;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Counts the registered blocks, items, entity types and block entity types per namespace once, on a worker, and caches the snapshot.
 * The screen shows the counts of the selected mod's namespace; nothing is iterated on the render thread.
 */
public final class RegistryProbe {
    public record Counts(long blocks, long items, long entities, long blockEntities) {
        public long total() {
            return blocks + items + entities + blockEntities;
        }
    }

    private static volatile CompletableFuture<Map<String, Counts>> cache;

    private RegistryProbe() {
    }

    public static CompletableFuture<Map<String, Counts>> snapshot() {
        CompletableFuture<Map<String, Counts>> current = cache;
        if (current != null) return current;
        synchronized (RegistryProbe.class) {
            if (cache == null) cache = CompletableFuture.supplyAsync(RegistryProbe::count);
            return cache;
        }
    }

    /** A fresh count (F5). */
    public static CompletableFuture<Map<String, Counts>> reload() {
        synchronized (RegistryProbe.class) {
            cache = CompletableFuture.supplyAsync(RegistryProbe::count);
            return cache;
        }
    }

    private static Map<String, Counts> count() {
        Map<String, long[]> raw = new TreeMap<>();
        count(BuiltInRegistries.BLOCK, raw, 0);
        count(BuiltInRegistries.ITEM, raw, 1);
        count(BuiltInRegistries.ENTITY_TYPE, raw, 2);
        count(BuiltInRegistries.BLOCK_ENTITY_TYPE, raw, 3);
        Map<String, Counts> out = new TreeMap<>();
        raw.forEach((namespace, c) -> out.put(namespace, new Counts(c[0], c[1], c[2], c[3])));
        return out;
    }

    private static void count(Registry<?> registry, Map<String, long[]> raw, int slot) {
        for (var key : registry.keySet()) {
            raw.computeIfAbsent(key.getNamespace(), k -> new long[4])[slot]++;
        }
    }
}
