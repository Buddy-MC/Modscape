package org.kylepitcock.legacyconnector.v1_20_1.migrate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.server.packs.PackType;
import net.neoforged.fml.ModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.kylepitcock.legacyconnector.core.pack.GeneratedPack;
import org.kylepitcock.legacyconnector.v1_20_1.Forge1201Runtime;

/**
 * Serves the 1.20.1 recipes the loader moved out of the translated jars (marker prefix) through the bottom
 * legacy recipe pack, after the native mods' own registration. A translated addon's recipes no longer populate a
 * native registry (e.g. Cookery's soup bases) before the native code registers the built-in entries.
 */
public final class LateRecipes1201 implements GeneratedPack.Contributor {
    private static final Logger LOG = LogManager.getLogger("LegacyConnector/LateRecipes");
    private static final String PREFIX = "legacyconnector-late-recipes/";

    @Override
    public void contribute(PackType type, Map<String, Supplier<byte[]>> out) {
        if (type != PackType.SERVER_DATA) return;
        int count = 0;
        for (String id : Forge1201Runtime.legacyModIds()) {
            try {
                var info = ModList.get() == null ? null : ModList.get().getModFileById(id);
                if (info == null || info.getFile() == null) continue;
                Path path = info.getFile().getFilePath();
                count += add(path, out);
            } catch (IOException | RuntimeException e) {
                LOG.warn("Could not read the late recipes of {}: {}", id, e.toString());
            }
        }
        if (count > 0) LOG.info("Serving {} translated 1.20.1 recipe file(s) from the late recipe pack", count);
    }

    private static int add(Path root, Map<String, Supplier<byte[]>> out) throws IOException {
        if (Files.isDirectory(root)) {
            Path dir = root.resolve(PREFIX);
            if (!Files.isDirectory(dir)) return 0;
            int count = 0;
            try (var walk = Files.walk(dir)) {
                for (Path p : walk.filter(Files::isRegularFile).toList()) {
                    String rel = dir.relativize(p).toString().replace('\\', '/');
                    byte[] data = Files.readAllBytes(p);
                    out.put(rel, () -> data);
                    count++;
                }
            }
            return count;
        }
        int count = 0;
        try (ZipFile zip = new ZipFile(root.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(PREFIX)) continue;
                byte[] data;
                try (InputStream in = zip.getInputStream(entry)) {
                    data = in.readAllBytes();
                }
                out.put(entry.getName().substring(PREFIX.length()), () -> data);
                count++;
            }
        }
        return count;
    }
}
