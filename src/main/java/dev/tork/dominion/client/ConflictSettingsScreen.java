package dev.tork.dominion.client;

import dev.tork.dominion.CityNetwork;
import dev.tork.dominion.Resistance;
import dev.tork.dominion.WorldConflict;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;

public final class ConflictSettingsScreen extends Screen {
    private final CreateWorldScreen parent;

    public ConflictSettingsScreen(CreateWorldScreen parent) {
        super(Component.translatable("iron_dominion.conflict.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int width = Math.min(this.width - 24, 320);
        int x = (this.width - width) / 2;
        int y = Math.max(27, height / 2 - 92);
        var settings = parent.getUiState();
        var scenario =
                CycleButton.booleanBuilder(
                                Component.translatable("iron_dominion.conflict.rival"),
                                Component.translatable("iron_dominion.conflict.solo"),
                                settings.getGameRules().get(WorldConflict.Options.RIVAL))
                        .create(
                                x,
                                y,
                                width,
                                20,
                                Component.translatable("iron_dominion.conflict.scenario"),
                                (button, value) ->
                                        settings.getGameRules()
                                                .set(WorldConflict.Options.RIVAL, value, null));
        scenario.setTooltip(
                Tooltip.create(Component.translatable("iron_dominion.conflict.scenario.tip")));
        var expansion =
                CycleButton.booleanBuilder(
                                Component.translatable("iron_dominion.cities.multiple"),
                                Component.translatable("iron_dominion.cities.single"),
                                settings.getGameRules().get(CityNetwork.Options.EXPANSION))
                        .create(
                                x,
                                y + 43,
                                width,
                                20,
                                Component.translatable("iron_dominion.cities.expansion"),
                                (button, value) ->
                                        settings.getGameRules()
                                                .set(CityNetwork.Options.EXPANSION, value, null));
        expansion.setTooltip(
                Tooltip.create(Component.translatable("iron_dominion.cities.expansion.tip")));
        var mobs =
                CycleButton.builder(
                                Difficulty::getDisplayName,
                                settings.isHardcore() ? Difficulty.HARD : settings.getDifficulty())
                        .withValues(Difficulty.values())
                        .create(
                                x,
                                y + 69,
                                width,
                                20,
                                Component.translatable("iron_dominion.conflict.mobs"),
                                (button, value) -> settings.setDifficulty(value));
        mobs.active = !settings.isHardcore();
        var threat =
                CycleButton.builder(
                                ConflictSettingsScreen::name,
                                WorldConflict.preset(
                                        settings.getGameRules().get(WorldConflict.Options.THREAT)))
                        .withValues(Resistance.values())
                        .create(
                                x,
                                y + 95,
                                width,
                                20,
                                Component.translatable("iron_dominion.conflict.enemy"),
                                (button, value) ->
                                        settings.getGameRules()
                                                .set(
                                                        WorldConflict.Options.THREAT,
                                                        value.ordinal(),
                                                        null));
        threat.setTooltip(
                Tooltip.create(Component.translatable("iron_dominion.conflict.enemy.tip")));
        addRenderableWidget(scenario);
        addRenderableWidget(expansion);
        addRenderableWidget(mobs);
        addRenderableWidget(threat);
        var arms=CycleButton.booleanBuilder(
                Component.translatable("iron_dominion.arms.modern"),
                Component.translatable("iron_dominion.arms.classic"),
                settings.getGameRules().get(WorldConflict.Options.MODERN))
                .create(x,y+136,width,20,Component.translatable("iron_dominion.arms.title"),
                    (button,value)->settings.getGameRules().set(WorldConflict.Options.MODERN,value,null));
        arms.setTooltip(Tooltip.create(Component.translatable("iron_dominion.arms.tip")));
        addRenderableWidget(arms);
        addRenderableWidget(
                Button.builder(Component.translatable("gui.done"), button -> onClose())
                        .bounds(x, y + 160, width, 20)
                        .build());
    }

    private static Component name(Resistance value) {
        return Component.translatable(
                "iron_dominion.conflict.level." + value.name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        int y = Math.max(27, height / 2 - 92);
        graphics.centeredText(font, title, width / 2, y - 20, 0xFFF6D69F);
        var ui = parent.getUiState();
        var preset = WorldConflict.preset(ui.getGameRules().get(WorldConflict.Options.THREAT));
        var mobs = ui.isHardcore() ? Difficulty.HARD : ui.getDifficulty();
        graphics.centeredText(
                font,
                Component.translatable(
                        ui.getGameRules().get(WorldConflict.Options.RIVAL)
                                ? "iron_dominion.conflict.rival.note"
                                : "iron_dominion.conflict.solo.note"),
                width / 2,
                y + 26,
                0xFFC6DDD5);
        boolean peace = mobs == Difficulty.PEACEFUL || preset == Resistance.PEACEFUL;
        graphics.centeredText(
                font,
                Component.translatable(
                        peace
                                ? "iron_dominion.conflict.no_waves"
                                : "iron_dominion.conflict.adjustment"),
                width / 2,
                y + 121,
                peace ? 0xFF9FE1BA : 0xFFC6DDD5);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
