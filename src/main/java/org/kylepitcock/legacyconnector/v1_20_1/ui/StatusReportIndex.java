package org.kylepitcock.legacyconnector.v1_20_1.ui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * Reads every loaded mod's {@code META-INF/legacyconnector/report.json} from the file FML loaded, on a worker thread. A file with a report
 * contributes one entry (the report names every mod of that file); a file without one is a native 1.21.1 build (or the layer itself).
 * The result is cached for the session; a second open does not re-read anything.
 */
public final class StatusReportIndex {
    private static final String REPORT = "META-INF/legacyconnector/report.json";
    private static volatile CompletableFuture<List<StatusReport>> cache;

    private StatusReportIndex() {
    }

    public static CompletableFuture<List<StatusReport>> loadAsync() {
        CompletableFuture<List<StatusReport>> current = cache;
        if (current != null) return current;
        synchronized (StatusReportIndex.class) {
            if (cache == null) {
                cache = CompletableFuture.supplyAsync(StatusReportIndex::readAll);
            }
            return cache;
        }
    }

    /** A fresh read (the screen's refresh path in a later milestone). */
    public static CompletableFuture<List<StatusReport>> reloadAsync() {
        synchronized (StatusReportIndex.class) {
            cache = CompletableFuture.supplyAsync(StatusReportIndex::readAll);
            return cache;
        }
    }

    private static List<StatusReport> readAll() {
        List<StatusReport> out = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        for (IModInfo info : ModList.get().getMods()) {
            Path path = null;
            try {
                path = info.getOwningFile().getFile().getFilePath();
            } catch (RuntimeException ignored) {
            }
            if (path == null || !seen.add(path)) continue;
            String json = read(path);
            StatusReport report = json == null ? null : StatusReport.parse(json);
            if (report == null) report = StatusReport.nativeReport(info);
            report.cache = cacheInfo(path);
            out.add(report);
        }
        out.sort(Comparator.comparing(StatusReport::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(StatusReport::modId, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(out);
    }

    /**
     * The cache/diagnostic facts of one loaded file: where it is, whether the report sidecar is there, whether it is older than the jar
     * (the "old translation survived a cache delete" trap), and the provenance the loader wrote into the translated jar. Worker thread only.
     */
    private static StatusReport.CacheInfo cacheInfo(Path jar) {
        Path sidecar = jar.resolveSibling(jar.getFileName() + ".report.json");
        boolean sidecarPresent = java.nio.file.Files.isRegularFile(sidecar);
        long size = 0;
        long modified = 0;
        try {
            size = java.nio.file.Files.size(jar);
            modified = java.nio.file.Files.getLastModifiedTime(jar).toMillis();
        } catch (IOException | RuntimeException ignored) {
        }
        boolean stale = false;
        if (sidecarPresent && modified > 0) {
            try {
                long sidecarModified = java.nio.file.Files.getLastModifiedTime(sidecar).toMillis();
                stale = sidecarModified + 2000 < modified;
            } catch (IOException | RuntimeException ignored) {
            }
        }
        String digest = null;
        if (sidecarPresent && size > 0 && size <= 128L * 1024 * 1024) {
            try {
                digest = sha256Prefix(jar);
            } catch (IOException | RuntimeException ignored) {
            }
        }
        String translatedAt = null;
        String translatorVersion = null;
        String originalSha256 = null;
        if (sidecarPresent) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                ZipEntry entry = zip.getEntry("META-INF/legacyconnector/provenance.json");
                if (entry != null) {
                    try (InputStream in = zip.getInputStream(entry)) {
                        var root = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                        if (root.isJsonObject()) {
                            var o = root.getAsJsonObject();
                            translatedAt = string(o, "translatedAt");
                            translatorVersion = string(o, "translatorVersion");
                            originalSha256 = string(o, "originalSha256");
                        }
                    }
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        return new StatusReport.CacheInfo(jar, sidecar, sidecarPresent, size, modified, stale, digest, translatedAt,
                translatorVersion, originalSha256);
    }

    private static String string(com.google.gson.JsonObject o, String key) {
        var e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    private static String sha256Prefix(Path file) throws IOException {
        java.security.MessageDigest md;
        try {
            md = java.security.MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            return null;
        }
        try (InputStream in = java.nio.file.Files.newInputStream(file)) {
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) md.update(buffer, 0, n);
        }
        return java.util.HexFormat.of().formatHex(md.digest()).substring(0, 16);
    }

    private static String read(Path file) {
        // The loader writes the report beside the translated jar (next to .links/.synth); older caches may carry it inside instead.
        Path sidecar = file.resolveSibling(file.getFileName() + ".report.json");
        try {
            if (java.nio.file.Files.isRegularFile(sidecar) && java.nio.file.Files.size(sidecar) <= 1_048_576) {
                return java.nio.file.Files.readString(sidecar, StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ignored) {
        }
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry(REPORT);
            if (entry == null) return null;
            try (InputStream in = zip.getInputStream(entry)) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
