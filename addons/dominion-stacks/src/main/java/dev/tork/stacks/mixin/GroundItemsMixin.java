package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.world.entity.item.ItemEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The vanilla merge routine otherwise calculates negative space in stacks over 64. */
@Mixin(ItemEntity.class)
abstract class GroundItemsMixin {
    @ModifyConstant(
            method =
                    "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V",
            constant = @Constant(intValue = 64),
            allow = 1)
    private static int dominionStacks$groundItemsLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
