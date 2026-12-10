package org.kylepitcock.legacyconnector.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Temporary diagnostic: NeoForge stores the mod loading issues in a private field and never logs them on the client (it shows a screen instead). Log the
 * message so a translated pack's startup failure can be read from latest.log.
 */
@Mixin(net.neoforged.neoforge.client.loading.ClientModLoader.class)
public abstract class ClientLoadingErrorLogMixin {
    @Shadow private static net.neoforged.fml.ModLoadingException error;

    @Inject(method = "begin", at = @At("RETURN"), require = 0)
    private static void legacyconnector$logLoadingIssues(Minecraft mc, PackRepository packs, ReloadableResourceManager resources, CallbackInfo ci) {
        if (error != null) {
            org.slf4j.LoggerFactory.getLogger("LegacyConnector/Diagnostic").error("Mod loading issues: {}", error.getMessage());
        }
    }
}
