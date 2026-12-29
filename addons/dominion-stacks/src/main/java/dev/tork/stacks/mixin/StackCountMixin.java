package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Persistent item counts, including inventories and validated network payloads. */
@Mixin(ItemStack.class)
abstract class StackCountMixin {
    @ModifyConstant(method = "lambda$static$1", constant = @Constant(intValue = 99), allow = 1)
    private static int dominionStacks$stackCountLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
