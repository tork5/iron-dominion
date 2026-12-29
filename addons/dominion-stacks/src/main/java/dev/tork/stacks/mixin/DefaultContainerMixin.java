package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.world.Container;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Raise only the default ceiling. Item and slot-specific restrictions still apply. */
@Mixin(Container.class)
interface DefaultContainerMixin {
    @ModifyConstant(method = "getMaxStackSize()I", constant = @Constant(intValue = 99), allow = 1)
    private int dominionStacks$defaultContainerLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
