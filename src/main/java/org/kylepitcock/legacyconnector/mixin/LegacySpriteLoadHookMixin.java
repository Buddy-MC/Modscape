package org.kylepitcock.legacyconnector.mixin;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import org.kylepitcock.legacyconnector.v1_20_1.migrate.LegacySpriteHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.20.1 {@code SpriteLoader.loadSprite} moved to the 1.21.1 {@code SpriteResourceLoader} per-sprite suppliers.
 * The loader extracts legacy handlers for that target (R row {@code sprite_load}); this hook applies them to the
 * {@code SpriteContents} list produced by {@code SpriteLoader.runSpriteSuppliers}.
 */
@Mixin(SpriteLoader.class)
public abstract class LegacySpriteLoadHookMixin {
    @Inject(method = "runSpriteSuppliers", at = @At("RETURN"), cancellable = true, require = 0)
    private static void legacyconnector$runSpriteHooks(
            SpriteResourceLoader loader,
            List<Function<SpriteResourceLoader, SpriteContents>> suppliers,
            Executor executor,
            CallbackInfoReturnable<CompletableFuture<List<SpriteContents>>> cir) {
        CompletableFuture<List<SpriteContents>> future = cir.getReturnValue();
        if (future == null) return;
        cir.setReturnValue(future.thenApply(LegacySpriteHooks::applyAll));
    }
}
