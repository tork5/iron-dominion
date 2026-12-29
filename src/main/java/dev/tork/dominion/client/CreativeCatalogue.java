package dev.tork.dominion.client;

import dev.tork.dominion.Dominion;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Restrict only this mod's entries. The server independently checks all building and weapon use.
 */
final class CreativeCatalogue {
    private static final List<Item> modern = new ArrayList<>();
    private static final List<String> groups = List.of("colony", "construction");
    private static boolean limited;

    private CreativeCatalogue() {}

    static void register() {
        modern.add(Dominion.ISKRA);
        modern.add(Dominion.CARTRIDGE);
        Dominion.DRAWINGS.entrySet().stream()
                .filter(e -> e.getKey().modern())
                .map(Map.Entry::getValue)
                .forEach(modern::add);
        for (String name : groups) {
            var key = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Dominion.id(name));
            CreativeModeTabEvents.modifyOutputEvent(key)
                    .register(
                            output -> {
                                if (!limited) return;
                                output.getDisplayStacks()
                                        .removeIf(stack -> modern.contains(stack.getItem()));
                                output.getSearchTabStacks()
                                        .removeIf(stack -> modern.contains(stack.getItem()));
                            });
        }
    }

    static List<ItemStack> modernStacks() {
        return modern.stream().map(ItemStack::new).toList();
    }

    static void disconnect(Minecraft mc) {
        if (mc.level != null && mc.player != null) refresh(mc, false);
        limited = false;
    }

    static void refresh(Minecraft mc, boolean enabled) {
        if (limited == enabled || mc.level == null || mc.player == null) return;
        limited = enabled;
        if (CreativeModeTabs.searchTab().getDisplayItems().isEmpty()) return;
        var params =
                new CreativeModeTab.ItemDisplayParameters(
                        mc.level.enabledFeatures(),
                        mc.options.operatorItemsTab().get() && mc.player.canUseGameMasterBlocks(),
                        mc.level.registryAccess());
        for (String name : groups)
            BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Dominion.id(name)).buildContents(params);
        var search = CreativeModeTabs.searchTab();
        search.buildContents(params);
        var entries = List.copyOf(search.getDisplayItems());
        var trees = mc.player.connection.searchTrees();
        trees.updateCreativeTags(entries);
        trees.updateCreativeTooltips(mc.level.registryAccess(), entries);
    }
}
