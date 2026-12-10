package org.kylepitcock.legacyconnector.mixin;

import net.neoforged.neoforge.registries.GameData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 1.20.1 filled {@code @ObjectHolder} fields after every registry event, before the client/server setup events read them. The layer's own listener runs
 * on its mod bus, i.e. wherever its mod sits in the load order, so a holder of a mod loaded after it could still be null when another mod's client setup uses it
 * (RevelationFix reads a halo item in its Curios renderer registration). NeoForge's {@code GameData.postRegisterEvents} runs once all mods have registered;
 * inject the holders there.
 */
@Mixin(GameData.class)
public abstract class ObjectHolderSyncMixin {
    @Inject(method = "postRegisterEvents", at = @At("RETURN"), require = 0)
    private static void legacyconnector$applyObjectHolders(CallbackInfo ci) {
        org.kylepitcock.legacyconnector.v1_20_1.ObjectHolders1201.inject();
    }
}
