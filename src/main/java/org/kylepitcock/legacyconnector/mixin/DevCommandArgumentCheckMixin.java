package org.kylepitcock.legacyconnector.mixin;

import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NeoForge 1.21.1 runs its dev-only command-tree validation ({@code Commands.validate}, guarded by {@code SharedConstants.IS_RUNNING_IN_IDE}) before
 * mods are initialized; Forge 1.20.1 initialized them first. A 1.20.1 mod whose mixin adds a command argument to a vanilla command (an optional
 * argument added to {@code give}, for instance) therefore has that argument in the tree while its own {@code ArgumentTypeInfos.registerByClass} call
 * has not run yet, and the development launch aborts with "Unregistered argument types". Production never runs the check, so a mod's own argument
 * class counts as recognized here; the vanilla argument types (the ones a translation error really could leave unregistered) are still checked.
 *
 * <p>The check is also the only caller of {@code isClassRecognized}, so this changes nothing outside the development bootstrap validation.
 */
@Mixin(ArgumentTypeInfos.class)
public abstract class DevCommandArgumentCheckMixin {
    @Inject(method = "isClassRecognized", at = @At("HEAD"), cancellable = true, require = 0)
    private static void legacyconnector$recognizeModArguments(Class<?> clazz, CallbackInfoReturnable<Boolean> cir) {
        if (clazz == null) return;
        String name = clazz.getName();
        if (name.startsWith("net.minecraft.") || name.startsWith("com.mojang.")) return;
        cir.setReturnValue(true);
    }
}
