package dev.tork.stacks;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;

/** Change the item defaults once, retaining explicit component overrides on individual stacks. */
public final class DominionStacks implements ModInitializer {
    public static final int LIMIT = 1_000;

    private static boolean eligible(Item item) {
        int initial = item.getDefaultMaxStackSize();
        return initial > 1
                && initial < LIMIT
                && !item.components().has(DataComponents.MAX_DAMAGE)
                && !item.components().has(DataComponents.DAMAGE);
    }

    @Override
    public void onInitialize() {
        DefaultItemComponentEvents.MODIFY.register(
                context ->
                        context.modify(
                                DominionStacks::eligible,
                                (components, item) ->
                                        components.set(DataComponents.MAX_STACK_SIZE, LIMIT)));
    }
}
