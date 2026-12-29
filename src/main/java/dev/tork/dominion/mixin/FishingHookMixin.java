package dev.tork.dominion.mixin;

import dev.tork.dominion.FieldKit;
import dev.tork.dominion.Wardrobe;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.FishingHook;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FishingHook.class)
abstract class FishingHookMixin {
    @Shadow private int timeUntilLured;

    /**
     * Only accelerate the waiting phase. Preserve vanilla bite timing, weather and enchantments.
     */
    @Inject(method = "catchingFish", at = @At("HEAD"))
    private void dominionReduceFishingWait(BlockPos pos, CallbackInfo info) {
        FishingHook bobber = (FishingHook) (Object) this;
        if (timeUntilLured > 1
                && bobber.tickCount % 10 == 0
                && bobber.getPlayerOwner() instanceof ServerPlayer player) {
            int pieces = Wardrobe.wearing(player, FieldKit.Suit.FISHER);
            if (pieces > 0) timeUntilLured = Math.max(1, timeUntilLured - pieces);
        }
    }
}
