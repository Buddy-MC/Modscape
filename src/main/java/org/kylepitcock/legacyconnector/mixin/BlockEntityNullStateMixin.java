package org.kylepitcock.legacyconnector.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.kylepitcock.legacyconnector.v1_20_1.Forge1201Runtime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.20.1 block entity constructors took a null state without checking it (mods probe a block entity type with {@code type.create(pos, null)} to learn
 * its class or default values); 1.21.1 validates the state in the constructor and throws a NullPointerException. A null state has nothing to validate.
 *
 * <p>1.20.1 also did not check that the block state is one of the type's valid blocks. Legacy mods relied on that (one block entity type shared by
 * several coloured/variant blocks, e.g. a sauce bowl per sauce type). Skip the strict 1.21.1 check for block entity types registered under a legacy
 * mod's namespace; modern mods and vanilla keep the check.</p>
 */
@Mixin(BlockEntity.class)
public abstract class BlockEntityNullStateMixin {
    @Inject(method = "validateBlockState", at = @At("HEAD"), cancellable = true, require = 0)
    private void legacyconnector$allowLegacyState(BlockState state, CallbackInfo ci) {
        if (state == null) {
            ci.cancel();
            return;
        }
        BlockEntity self = (BlockEntity) (Object) this;
        var typeKey = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(self.getType());
        if (typeKey != null && Forge1201Runtime.isLegacyMod(typeKey.getNamespace())) {
            ci.cancel();
        }
    }
}
