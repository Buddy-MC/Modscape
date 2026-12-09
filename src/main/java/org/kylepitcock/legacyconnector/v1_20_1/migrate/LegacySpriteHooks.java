package org.kylepitcock.legacyconnector.v1_20_1.migrate;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.neoforged.fml.ModList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.kylepitcock.legacyconnector.v1_20_1.Forge1201Runtime;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runtime side of the R rows: the loader moved a mixin handler for {@code SpriteLoader.loadSprite} (now
 * {@code SpriteResourceLoader.loadSprite}) into {@code META-INF/legacyconnector/mixin-hooks.json}; this class calls
 * those handlers at the new pipeline's equivalent point.
 */
public final class LegacySpriteHooks {
    private static final Logger LOG = LogManager.getLogger("LegacyConnector/SpriteHooks");
    private static final String MANIFEST = "META-INF/legacyconnector/mixin-hooks.json";
    private static volatile List<Method> hooks;
    private static final java.util.concurrent.atomic.AtomicBoolean FIRST_APPLY = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicBoolean FIRST_FAILURE = new java.util.concurrent.atomic.AtomicBoolean();
    /** The old handler reads only the animation metadata; a sprite already produced by the new pipeline needs no stream. */
    private static final Resource EMPTY_RESOURCE = new Resource(null,
            () -> InputStream.nullInputStream(),
            () -> ResourceMetadata.EMPTY);

    private LegacySpriteHooks() {
    }

    /** Calls every relocated sprite-load handler with the new pipeline's result; a handler may replace it. */
    public static SpriteContents apply(ResourceLocation location, Resource resource, SpriteContents value) {
        if (value == null) return null;
        for (Method hook : hooks()) {
            try {
                CallbackInfoReturnable<SpriteContents> cir = new CallbackInfoReturnable<>("loadSprite", false, value);
                hook.invoke(null, location, resource, cir);
                SpriteContents next = cir.getReturnValue();
                if (next != null) value = next;
            } catch (Throwable t) {
                if (FIRST_FAILURE.compareAndSet(false, true)) {
                    LOG.warn("A relocated sprite-load hook failed in " + hook.getDeclaringClass().getName(), t);
                } else {
                    LOG.debug("A relocated sprite-load hook failed in " + hook.getDeclaringClass().getName(), t);
                }
            }
        }
        return value;
    }

    /** Loads the manifests early (client init) so a broken hook is reported before the sprite atlas is stitched. */
    public static void warmUp() {
        LOG.info("Relocated sprite hooks ready: {}", hooks().size());
    }

    /** Applies the relocated handlers to every loaded sprite (the 1.21.1 per-sprite suppliers produce the list). */
    public static List<SpriteContents> applyAll(List<SpriteContents> contents) {
        if (hooks().isEmpty()) return contents;
        if (FIRST_APPLY.compareAndSet(false, true)) LOG.info("Sprite load hook reached runSpriteSuppliers ({} sprite(s))", contents.size());
        int changed = 0;
        List<SpriteContents> out = new ArrayList<>(contents.size());
        for (SpriteContents c : contents) {
            SpriteContents next = apply(c.name(), EMPTY_RESOURCE, c);
            if (next != c) changed++;
            out.add(next);
        }
        LOG.info("Sprite hooks: {} of {} sprite(s) processed", changed, contents.size());
        return out;
    }

    private static List<Method> hooks() {
        List<Method> out = hooks;
        if (out != null) return out;
        synchronized (LegacySpriteHooks.class) {
            out = hooks;
            if (out != null) return out;
            out = new ArrayList<>();
            for (String id : Forge1201Runtime.legacyModIds()) {
                try {
                    var info = ModList.get() == null ? null : ModList.get().getModFileById(id);
                    if (info == null || info.getFile() == null) continue;
                    Path path = info.getFile().getFilePath();
                    if (!Files.isRegularFile(path)) continue;
                    try (ZipFile zip = new ZipFile(path.toFile())) {
                        ZipEntry entry = zip.getEntry(MANIFEST);
                        if (entry == null) continue;
                        String json;
                        try (InputStream in = zip.getInputStream(entry)) {
                            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        }
                        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                        JsonArray arr = root.has("sprite_load") ? root.getAsJsonArray("sprite_load") : null;
                        if (arr == null) continue;
                        for (var e : arr) {
                            JsonObject o = e.getAsJsonObject();
                            String className = o.get("class").getAsString().replace('/', '.');
                            String methodName = o.get("method").getAsString();
                            Class<?> cls = load(className, id);
                            if (cls == null) {
                                LOG.warn("Relocated sprite hook class {} is not loadable", className);
                                continue;
                            }
                            Method m = cls.getDeclaredMethod(methodName, ResourceLocation.class, Resource.class, CallbackInfoReturnable.class);
                            if (!Modifier.isStatic(m.getModifiers())) {
                                LOG.warn("Relocated sprite hook {}.{} is not static; skipping it", className, methodName);
                                continue;
                            }
                            m.setAccessible(true);
                            out.add(m);
                        }
                    }
                } catch (Throwable t) {
                    LOG.warn("Could not read the relocated sprite hooks of {}: {}", id, t.toString());
                }
            }
            if (!out.isEmpty()) {
                hooks = out;
                LOG.info("Loaded {} relocated sprite-load hook(s)", out.size());
            }
            // An empty result at client init (the mod file list is not ready yet) is not cached: the sprite stage retries.
            return out;
        }
    }

    private static void addLayer(List<ModuleLayer> layers, ModuleLayer layer) {
        if (layer == null || layers.contains(layer)) return;
        layers.add(layer);
        for (ModuleLayer parent : layer.parents()) addLayer(layers, parent);
    }

    private static Class<?> load(String name, String modId) {
        // The game's classloader is the transforming loader; mod classes live in a ModuleClassLoader. Walk every
        // parent chain first, then every module layer rooted at the game's layer and the boot layer.
        List<ClassLoader> loaders = new ArrayList<>();
        for (ClassLoader l = Minecraft.class.getClassLoader(); l != null; l = l.getParent()) loaders.add(l);
        for (ClassLoader l = Thread.currentThread().getContextClassLoader(); l != null; l = l.getParent()) if (!loaders.contains(l)) loaders.add(l);
        for (ClassLoader l = LegacySpriteHooks.class.getClassLoader(); l != null; l = l.getParent()) if (!loaders.contains(l)) loaders.add(l);
        for (ClassLoader loader : loaders) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException | LinkageError ignored) {
                // next loader
            }
        }
        List<ModuleLayer> layers = new ArrayList<>();
        addLayer(layers, Minecraft.class.getModule().getLayer());
        addLayer(layers, ModuleLayer.boot());
        // The module name may carry the loader's version suffix; use the name the mod's SecureJar declares.
        String moduleName = null;
        try {
            var container = ModList.get() == null ? null : ModList.get().getModContainerById(modId).orElse(null);
            if (container != null) {
                Object file = container.getModInfo().getOwningFile().getFile();
                Object jar = file.getClass().getMethod("getSecureJar").invoke(file);
                Object provider = jar.getClass().getMethod("moduleDataProvider").invoke(jar);
                moduleName = String.valueOf(provider.getClass().getMethod("name").invoke(provider));
            }
        } catch (Throwable ignored) {
            // fall back to the mod id below
        }
        for (ModuleLayer layer : layers) {
            if (moduleName != null) {
                var found = layer.findModule(moduleName);
                if (found.isPresent()) {
                    try {
                        return Class.forName(name, true, found.get().getClassLoader());
                    } catch (ClassNotFoundException | LinkageError ignored) {
                        // next layer
                    }
                }
            }
            for (Module module : layer.modules()) {
                String candidate = module.getName();
                if (!candidate.equals(modId) && !candidate.startsWith(modId + "@") && !candidate.contains(modId)) continue;
                try {
                    return Class.forName(name, false, module.getClassLoader());
                } catch (ClassNotFoundException | LinkageError e) {
                    LOG.warn("Could not load {} via module {}: {} cause={}", name, candidate, e, e.getCause());
                }
            }
        }
        LOG.warn("Could not load {} for {}; module={}, layers={}", name, modId, moduleName,
                layers.stream().flatMap(l -> l.modules().stream()).map(Module::getName).toList());
        return null;
    }
}
