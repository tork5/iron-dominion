package dev.tork.dominion.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.tork.dominion.client.Grips;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.HumanoidArm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerBladeMixin {
    @Inject(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V",
            at = @At("TAIL"))
    private void ironDominionArm(AvatarRenderState state, CallbackInfo ci) {
        Grips.player((PlayerModel) (Object) this, state);
    }

    @Inject(
            method =
                    "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("TAIL"))
    private void ironDominionGrip(
            AvatarRenderState state, HumanoidArm arm, PoseStack pose, CallbackInfo ci) {
        Grips.playerGrip((PlayerModel) (Object) this, state, arm, pose);
    }
}
