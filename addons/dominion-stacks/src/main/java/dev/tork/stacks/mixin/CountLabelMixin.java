package dev.tork.stacks.mixin;

import dev.tork.stacks.DominionStacks;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fit large numbers in a single slot. Keep other mods' custom labels intact. */
@Mixin(GuiGraphicsExtractor.class)
abstract class CountLabelMixin {
    @Inject(method = "itemCount", at = @At("HEAD"), cancellable = true)
    private void dominionStacks$compactCount(
            Font font, ItemStack stack, int x, int y, String override, CallbackInfo ci) {
        int count = stack.getCount();
        if (override != null || count < 100 || count > DominionStacks.LIMIT) return;

        GuiGraphicsExtractor gui = (GuiGraphicsExtractor) (Object) this;
        String label = count == DominionStacks.LIMIT ? "1k" : Integer.toString(count);
        int width = font.width(label);
        int size = Math.min(14, width);
        if (size <= 0) return;

        int left = x + 16 - size;
        gui.fill(left - 1, y + 8, x + 17, y + 17, 0x93000000);
        var pose = gui.pose();
        pose.pushMatrix();
        try {
            pose.translate(left, y + 9);
            pose.scale((float) size / width, 1.0F);
            gui.text(font, label, 0, 0, 0xFFFFFFFF, true);
        } finally {
            pose.popMatrix();
        }
        ci.cancel();
    }
}
