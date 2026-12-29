package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.server.commands.item.ItemCommands;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Accept full stacks in the count argument of the item command. */
@Mixin(ItemCommands.class)
abstract class ItemCommandsMixin {
    @ModifyConstant(
            method = "lambda$wrapSetItems$0",
            constant = @Constant(intValue = 99),
            allow = 1)
    private static int dominionStacks$itemCommandsLimit(int original) {
        return DominionStacks.LIMIT;
    }
}
