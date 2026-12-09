package org.kylepitcock.legacyconnector.v1_20_1.migrate;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * The 1.21.1 {@code BaseContainerBlockEntity.getItems()} view over a 1.20.1 container: before 1.20.2 the block entity
 * kept its items in its own field and the inherited {@code getItem}/{@code setItem}/{@code getContainerSize} methods
 * were the only accessors. 1.21.1 added the abstract {@code getItems()}/{@code setItems(NonNullList)} for the
 * component-based container transfer, so the loader gives a legacy subclass this live list (the generated methods
 * call the two static members here).
 */
public final class LegacyContainerItems extends NonNullList<ItemStack> {
    private final Container container;

    public LegacyContainerItems(Container container) {
        super(new ArrayList<>(), ItemStack.EMPTY);
        this.container = container;
    }

    @Override
    public int size() {
        return container.getContainerSize();
    }

    @Override
    public ItemStack get(int index) {
        return container.getItem(index);
    }

    @Override
    public ItemStack set(int index, ItemStack stack) {
        ItemStack previous = container.getItem(index);
        container.setItem(index, stack);
        return previous;
    }

    @Override
    public boolean isEmpty() {
        return container.isEmpty();
    }

    @Override
    public void clear() {
        for (int i = 0; i < size(); i++) container.setItem(i, ItemStack.EMPTY);
    }

    /** The generated {@code setItems(NonNullList)} copies the vanilla component data into the container. */
    public static void copyInto(Container container, List<ItemStack> items) {
        int n = Math.min(container.getContainerSize(), items.size());
        for (int i = 0; i < n; i++) container.setItem(i, items.get(i));
    }

    /**
     * The generated {@code getItems()} of a container that does not override {@code getItem} itself: 1.20.1 kept the
     * items in the base class, so a live view that calls {@code getItem} would loop (RandomizableContainerBlockEntity's
     * {@code getItem} calls {@code super.getItem}, which reads {@code getItems()}). Such a class owns a real list instead.
     */
    public static NonNullList<ItemStack> stored(Container container, NonNullList<ItemStack> items) {
        return items != null ? items : NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
    }
}
