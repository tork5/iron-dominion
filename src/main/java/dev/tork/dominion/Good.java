package dev.tork.dominion;

/**
 * Stable recipe keys. Names and ordinals are kept for old orders, shipments and saves. Each key now
 * selects exactly one registry entry. Never turn a delivered item into a key.
 */
public enum Good {
    WOOD("minecraft:oak_log", "Дубовое бревно", "дуб. бревно"),
    STONE("minecraft:cobblestone", "Булыжник", "булыжник"),
    BREAD("minecraft:bread", "Хлеб", "хлеб"),
    ORE("minecraft:raw_iron", "Рудное железо", "рудн. железо"),
    COAL("minecraft:coal", "Уголь", "уголь"),
    STEEL("iron_dominion:steel_ingot", "Стальной слиток", "сталь"),
    FUEL("iron_dominion:fuel_can", "Канистра топлива", "канистра"),
    AMMO("iron_dominion:cartridge", "Патрон", "патрон"),
    COIN("iron_dominion:coin", "Монета", "мон.");
    public final String item, title, unit;

    Good(String item, String title, String unit) {
        this.item = item;
        this.title = title;
        this.unit = unit;
    }

    public static Good exact(String id) {
        for (var good : values()) if (good.item.equals(id)) return good;
        return null;
    }
}
