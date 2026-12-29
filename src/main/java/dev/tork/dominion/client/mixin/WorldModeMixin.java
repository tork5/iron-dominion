package dev.tork.dominion.client.mixin;

import dev.tork.dominion.CommandView;
import dev.tork.dominion.client.ConflictSettingsScreen;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.GridLayoutTab;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.screens.worldselection.CreateWorldScreen$GameTab")
abstract class WorldModeMixin extends GridLayoutTab {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void ironDominionMode(CreateWorldScreen screen, CallbackInfo ci) {
        var settings = screen.getUiState();
        var button =
                CycleButton.booleanBuilder(
                                Component.translatable("iron_dominion.view.top"),
                                Component.translatable("iron_dominion.view.first"),
                                settings.getGameRules().get(CommandView.TOP))
                        .create(
                                0,
                                0,
                                210,
                                20,
                                Component.translatable("iron_dominion.view"),
                                (widget, value) ->
                                        settings.getGameRules().set(CommandView.TOP, value, null));
        button.setTooltip(Tooltip.create(Component.translatable("iron_dominion.view.tooltip")));
        settings.addListener(state -> button.setValue(state.getGameRules().get(CommandView.TOP)));
        int row = SharedConstants.getCurrentVersion().stable() ? 4 : 5;
        layout.addChild(button, row, 0);
        layout.addChild(
                Button.builder(
                                Component.translatable("iron_dominion.conflict.title"),
                                b ->
                                        Minecraft.getInstance()
                                                .gui
                                                .setScreen(new ConflictSettingsScreen(screen)))
                        .width(210)
                        .build(),
                row + 1,
                0);
    }
}
