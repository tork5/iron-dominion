package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.world.item.crafting.TransmuteResult;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Keep transmutation results consistent with the normal item count range. */
@Mixin(TransmuteResult.class)
abstract class TransmuteCountMixin {
    @ModifyConstant(method = "lambda$static$0", constant = @Constant(intValue = 99), allow = 1)
    private static int dominionStacks$transmuteCountLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
