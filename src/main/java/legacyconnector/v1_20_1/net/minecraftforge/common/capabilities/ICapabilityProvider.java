package legacyconnector.v1_20_1.net.minecraftforge.common.capabilities;

import legacyconnector.v1_20_1.net.minecraftforge.common.util.LazyOptional;
import net.minecraft.core.Direction;

/**
 * Forge 1.20.1's capability provider. NeoForge 1.21.1's block entities, entities and stacks have no {@code getCapability}; the translator adds this
 * interface to every legacy class that declares one and routes calls through {@code Caps1201}.
 */
public interface ICapabilityProvider {
    /**
     * A class that only implements this interface (a 1.20.1 mixin that used to inherit Forge's {@code CapabilityProvider}, or one the translator added the
     * interface to) gets the layer's lookup: capabilities attached by legacy mods, then the native NeoForge capability of the object.
     */
    default <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        return legacyconnector.v1_20_1.Caps1201.defaultGetCapability(this, cap, side);
    }

    default <T> LazyOptional<T> getCapability(Capability<T> cap) {
        return getCapability(cap, null);
    }
}
