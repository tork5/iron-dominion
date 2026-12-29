package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.core.component.DataComponents;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Allow explicit max_stack_size values in the same range as our new item defaults. */
@Mixin(DataComponents.class)
abstract class MaxStackComponentMixin {
    @ModifyConstant(method = "lambda$static$1", constant = @Constant(intValue = 99), allow = 1)
    private static int dominionStacks$maxStackComponentLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
