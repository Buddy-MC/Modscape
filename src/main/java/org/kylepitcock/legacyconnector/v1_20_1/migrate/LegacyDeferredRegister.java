package org.kylepitcock.legacyconnector.v1_20_1.migrate;

import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The register a translated 1.20.1 mod gets from {@code DeferredRegister.create(...)}: values are adapted to their 1.21.1 form on registration (a
 * {@code RecordCodecBuilder} codec is registered as the {@code MapCodec} inside it; a decorated pot pattern string becomes the entry's {@code DecoratedPotPattern}).
 *
 * <p>The adaptation lives here instead of at the call site on purpose: translating {@code DeferredRegister.register(...)} into a helper changes the call
 * target, and a mod's mixin that injects into {@code register} with {@code @At(target=...)} then no longer applies (RevelationFix renames one of its item
 * entries that way to keep it from colliding with an added entry).
 */
public class LegacyDeferredRegister<T> extends DeferredRegister<T> {
    public LegacyDeferredRegister(ResourceKey<? extends Registry<T>> registryKey, String namespace) {
        super(registryKey, namespace);
    }

    @Override
    public <I extends T> DeferredHolder<T, I> register(String name, Supplier<? extends I> supplier) {
        return super.register(name, () -> convert(name, supplier.get()));
    }

    @Override
    public <I extends T> DeferredHolder<T, I> register(String name, Function<ResourceLocation, ? extends I> function) {
        return super.register(name, id -> convert(name, function.apply(id)));
    }

    @SuppressWarnings("unchecked")
    private <I extends T> I convert(String name, I value) {
        if (value == null) throw new NullPointerException("The supplier of " + getRegistryKey().location() + " entry '" + name + "' returned null");
        if (value instanceof com.mojang.serialization.MapCodec.MapCodecCodec<?> codec) return (I) codec.codec();
        if (value instanceof String && getRegistryKey().equals(net.minecraft.core.registries.Registries.DECORATED_POT_PATTERN)) {
            return (I) new net.minecraft.world.level.block.entity.DecoratedPotPattern(ResourceLocation.fromNamespaceAndPath(getNamespace(), name));
        }
        return value;
    }
}
