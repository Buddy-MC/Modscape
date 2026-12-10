package org.kylepitcock.legacyconnector.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 1.20.1 let an item's {@code initializeClient} accept several client extensions and kept the last one (an override that calls {@code super} and
 * then adds its own, as Goety's staff does). NeoForge 1.21.1's {@code ClientExtensionsManager.register} throws on the second registration for the same
 * target. For targets of a legacy mod (the mod ids the layer hosts) the Forge rule applies: the later extension replaces the earlier one. Modern mods keep
 * NeoForge's duplicate check.
 */
@Mixin(targets = "net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager")
public abstract class ClientExtensionsDuplicateMixin {
    @Inject(method = "register", at = @At("HEAD"), cancellable = true, require = 0)
    private static void legacyconnector$legacyOverwrite(Object extension, java.util.Map<Object, Object> map, Object[] targets, CallbackInfo ci) {
        if (extension == null || targets == null || targets.length == 0) return;
        boolean legacy = false;
        for (Object target : targets) {
            if (target == null) return;
            net.minecraft.resources.ResourceLocation id = keyOf(target);
            if (id != null && org.kylepitcock.legacyconnector.v1_20_1.Forge1201Runtime.modIds().contains(id.getNamespace())) {
                legacy = true;
                break;
            }
        }
        if (!legacy) return;
        for (Object target : targets) map.put(target, extension);
        ci.cancel();
    }

    private static net.minecraft.resources.ResourceLocation keyOf(Object target) {
        if (target instanceof net.minecraft.world.item.Item item) return BuiltInRegistries.ITEM.getKey(item);
        if (target instanceof net.minecraft.world.level.block.Block block) return BuiltInRegistries.BLOCK.getKey(block);
        if (target instanceof net.minecraft.world.effect.MobEffect effect) return BuiltInRegistries.MOB_EFFECT.getKey(effect);
        return null;
    }
}
