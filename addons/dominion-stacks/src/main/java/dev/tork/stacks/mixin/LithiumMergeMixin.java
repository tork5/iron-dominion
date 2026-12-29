package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Lithium 0.27.1 predicts ground merges using the same fixed ceiling as vanilla. */
@Pseudo
@Mixin(
        targets = "net.caffeinemc.mods.lithium.common.entity.item.ItemEntityLazyIterationConsumer",
        remap = false)
abstract class LithiumMergeMixin {
    @ModifyConstant(
            method = "getTransferAmount(III)I",
            constant = @Constant(intValue = 64),
            require = 0,
            remap = false,
            allow = 1)
    private static int dominionStacks$lithiumMergeLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
