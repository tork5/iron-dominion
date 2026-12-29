package dev.tork.dominion;

import static dev.tork.dominion.FieldKit.*;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.*;

import java.util.*;

/** Each piece is equippable. A mixed set grants the sum of the pieces actually worn. */
public final class Wardrobe {
    private Wardrobe() {}

    public static final List<ArmorType> PARTS =
            List.of(ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS);
    private static final Map<Key, Piece> INDEX = new HashMap<>();

    private record Key(Suit style, Finish finish, EquipmentSlot slot) {}

    public static final class Piece extends Item {
        public final Suit style;
        public final Finish finish;
        public final ArmorType part;

        Piece(Properties settings, Suit style, Finish finish, ArmorType part) {
            super(settings);
            this.style = style;
            this.finish = finish;
            this.part = part;
        }
    }

    private static ArmorMaterial base(Finish finish) {
        return switch (finish) {
            case COPPER -> ArmorMaterials.COPPER;
            case IRON -> ArmorMaterials.IRON;
            case GOLD -> ArmorMaterials.GOLD;
            case DIAMOND -> ArmorMaterials.DIAMOND;
            case NETHERITE -> ArmorMaterials.NETHERITE;
            default -> ArmorMaterials.LEATHER;
        };
    }

    public static String id(Suit suit, Finish finish, ArmorType part) {
        return suit.name().toLowerCase(Locale.ROOT)
                + "_"
                + (finish == Finish.AUTO ? "" : finish.key + "_")
                + part.getName();
    }

    private static ItemAttributeModifiers modifiers(Suit style, Finish finish, ArmorType part) {
        var profile = new FieldKit(Weapon.EMPTY, style, finish, 1);
        var set = ItemAttributeModifiers.builder();
        var id = Dominion.id("plate_" + part.getName());
        var slot = EquipmentSlotGroup.bySlot(part.getSlot());
        int full = style.work > 0 ? 7 : (int) profile.armor();
        // Allocate whole armor points with the most on the chest and at least one per piece when
        // possible.
        int head = full >= 10 ? Math.max(1, full / 6) : full >= 4 ? 1 : 0;
        int feet = full >= 12 ? full / 6 : 1;
        int legs = full >= 5 ? Math.max(1, full * 3 / 10) : 1;
        int defense =
                switch (part) {
                    case HELMET -> head;
                    case BOOTS -> feet;
                    case LEGGINGS -> legs;
                    default -> full - head - legs - feet;
                };
        if (defense > 0)
            set.add(Attributes.ARMOR, new AttributeModifier(id, defense, ADD_VALUE), slot);
        if (profile.toughness() > 0)
            set.add(
                    Attributes.ARMOR_TOUGHNESS,
                    new AttributeModifier(id, profile.toughness() / 4, ADD_VALUE),
                    slot);
        if (profile.resistance() > 0)
            set.add(
                    Attributes.KNOCKBACK_RESISTANCE,
                    new AttributeModifier(id, profile.resistance() / 4, ADD_VALUE),
                    slot);
        if (profile.speed() != 1)
            set.add(
                    Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(id, (profile.speed() - 1) / 4, ADD_MULTIPLIED_BASE),
                    slot);
        switch (style) {
            case MINER, LOGGER, BUILDER ->
                    set.add(
                            Attributes.BLOCK_BREAK_SPEED,
                            new AttributeModifier(id, style.work / 400.0, ADD_MULTIPLIED_BASE),
                            slot);
            case FISHER ->
                    set.add(Attributes.LUCK, new AttributeModifier(id, .25, ADD_VALUE), slot);
            case SHEPHERD ->
                    set.add(
                            Attributes.ENTITY_INTERACTION_RANGE,
                            new AttributeModifier(id, .25, ADD_VALUE),
                            slot);
            case COWHERD ->
                    set.add(Attributes.MAX_HEALTH, new AttributeModifier(id, 1, ADD_VALUE), slot);
            case SWINEHERD ->
                    set.add(
                            Attributes.ATTACK_DAMAGE,
                            new AttributeModifier(id, .375, ADD_VALUE),
                            slot);
            case POULTRY ->
                    set.add(
                            Attributes.MOVEMENT_SPEED,
                            new AttributeModifier(id, .025, ADD_MULTIPLIED_BASE),
                            slot);
            case RABBIT_KEEPER ->
                    set.add(
                            Attributes.SAFE_FALL_DISTANCE,
                            new AttributeModifier(id, .75, ADD_VALUE),
                            slot);
            case FARMER ->
                    set.add(
                            Attributes.BLOCK_INTERACTION_RANGE,
                            new AttributeModifier(id, .15, ADD_VALUE),
                            slot);
            default -> {}
        }
        return set.build();
    }

    static List<Item> register() {
        var all = new ArrayList<Item>();
        for (var style : Suit.values()) {
            if (style == Suit.MEDIUM || style == Suit.PLAIN) continue;
            for (var finish : FINISHES) {
                if ((style.work > 0) != (finish == Finish.AUTO)) continue;
                for (var part : PARTS) {
                    var key =
                            ResourceKey.create(
                                    Registries.ITEM, Dominion.id(id(style, finish, part)));
                    var base = base(finish);
                    var settings =
                            new Item.Properties()
                                    .setId(key)
                                    .humanoidArmor(base, part)
                                    .attributes(modifiers(style, finish, part));
                    if (finish == Finish.NETHERITE) settings.fireResistant();
                    var piece = new Piece(settings, style, finish, part);
                    Registry.register(BuiltInRegistries.ITEM, key, piece);
                    INDEX.put(new Key(style, finish, part.getSlot()), piece);
                    all.add(piece);
                }
            }
        }
        return List.copyOf(all);
    }

    public static Item armor(FieldKit kit, EquipmentSlot slot) {
        if (kit.suit() == Suit.MEDIUM) return Armaments.medium(kit, slot);
        if (kit.suit() == Suit.PLAIN) return Items.AIR;
        var found = INDEX.get(new Key(kit.suit(), kit.finish(), slot));
        return found == null ? Items.AIR : found;
    }

    public static int archery(LivingEntity entity) {
        return wearing(entity, Suit.ARCHER);
    }

    public static int wearing(LivingEntity entity, Suit style) {
        int count = 0;
        for (var s : Armaments.ARMOR)
            if (entity.getItemBySlot(s).getItem() instanceof Piece p && p.style == style) count++;
        return count;
    }
}
