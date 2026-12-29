package dev.tork.dominion.client;

import dev.tork.dominion.*;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/** Per-piece effects match Wardrobe's equipped modifiers. Vanilla keeps its own attribute lines. */
final class EquipmentHints {
    static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, flags, lines) -> append(stack, lines));
    }

    static void append(ItemStack item, List<Component> lines) {
        var equip = item.get(DataComponents.EQUIPPABLE);
        if (equip == null || item.is(Items.ELYTRA) || !item.isDamageableItem()) return;
        var slot = Loadout.from(equip.slot());
        if (slot == null || !slot.armor()) return;
        if (!(item.getItem() instanceof Wardrobe.Piece piece)) {
            if (!Materials.id(item.getItem()).startsWith("minecraft:")) return;
            lines.add(Component.literal("§6Средняя броня §8· §7Игрок и житель"));
            lines.add(Component.literal("§7Защита по параметрам вещи. Без бонуса профессии."));
            return;
        }
        var suit = piece.style;
        var job = suit.job();
        var stat = Loadout.skill(suit, slot);
        if (job != null && stat != null)
            lines.add(Component.literal("§6" + job.title + " §8· §a+1 §f" + stat.title));
        else lines.add(Component.literal("§6" + suit.title + " броня §8· §7Игрок и житель"));
        String player =
                switch (suit) {
                    case MINER -> "скорость добычи блоков +3%";
                    case LOGGER -> "скорость добычи блоков +2,5%";
                    case BUILDER -> "скорость добычи блоков +2%";
                    case FISHER -> "удача +0,25. Ожидание клёва −1 тик за 10 тиков";
                    case SHEPHERD -> "дальность взаимодействия с существами +0,25 м";
                    case COWHERD -> "макс. здоровье +1";
                    case SWINEHERD -> "урон атаки +0,375";
                    case POULTRY -> "скорость передвижения +2,5%";
                    case RABBIT_KEEPER -> "дистанция падения без урона +0,75 м";
                    case FARMER -> "дальность взаимодействия с блоками +0,15 м";
                    case ARCHER -> "стрелковое оружие Державы · зарядка −1 тик";
                    default -> "";
                };
        if (!player.isEmpty()) lines.add(Component.literal("§bИгрок §8· §7" + player));
        if (suit == FieldKit.Suit.ARCHER)
            lines.add(Component.literal("§7Разброс −8,75% · у стрелков и с оружием Державы"));
        if (suit == FieldKit.Suit.HEAVY)
            lines.add(Component.literal("§7Для ближнего боя · устойчивость ценой скорости"));
        if (suit == FieldKit.Suit.LIGHT)
            lines.add(Component.literal("§7Для манёвров · повышает скорость передвижения"));
    }
}
