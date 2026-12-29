package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.world.item.ItemStackTemplate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Item templates used by recipes and container data must round-trip full stacks. */
@Mixin(ItemStackTemplate.class)
abstract class TemplateCountMixin {
    @ModifyConstant(method = "lambda$static$0", constant = @Constant(intValue = 99), allow = 1)
    private static int dominionStacks$templateCountLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
