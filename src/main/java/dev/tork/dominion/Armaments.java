package dev.tork.dominion;

import static net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;
import static net.minecraft.world.item.Item.BASE_ATTACK_DAMAGE_ID;
import static net.minecraft.world.item.Item.BASE_ATTACK_SPEED_ID;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.level.Level;

import java.util.*;
import java.util.function.Function;

/** The same registered weapons go into players' hands and onto the garrison models. */
public final class Armaments {
    private Armaments() {}

    private static final Map<FieldKit.Weapon, List<Item>> ARMS =
            new EnumMap<>(FieldKit.Weapon.class);
    private static final List<Item> DISPLAY = new ArrayList<>();
    private static final List<ToolMaterial> TIERS =
            List.of(
                    ToolMaterial.WOOD,
                    ToolMaterial.STONE,
                    ToolMaterial.COPPER,
                    ToolMaterial.IRON,
                    ToolMaterial.DIAMOND);
    public static final List<EquipmentSlot> ARMOR =
            List.of(
                    EquipmentSlot.HEAD,
                    EquipmentSlot.CHEST,
                    EquipmentSlot.LEGS,
                    EquipmentSlot.FEET);

    private static Item make(String name, Function<Item.Properties, Item> create) {
        var key = ResourceKey.create(Registries.ITEM, Dominion.id(name));
        var it =
                Registry.register(
                        BuiltInRegistries.ITEM,
                        key,
                        create.apply(new Item.Properties().setId(key)));
        DISPLAY.add(it);
        return it;
    }

    private static void line(
            FieldKit.Weapon role,
            String suffix,
            java.util.function.BiFunction<Item.Properties, ToolMaterial, Item> build) {
        var items = new ArrayList<Item>(5);
        for (int i = 0; i < TIERS.size(); i++) {
            var mat = TIERS.get(i);
            items.add(make(FieldKit.METALS.get(i) + "_" + suffix, p -> build.apply(p, mat)));
        }
        ARMS.put(role, List.copyOf(items));
    }

    private static Item mace(Item.Properties p, ToolMaterial mat, boolean axe) {
        var stats =
                ItemAttributeModifiers.builder()
                        .add(
                                Attributes.ATTACK_DAMAGE,
                                new AttributeModifier(
                                        BASE_ATTACK_DAMAGE_ID,
                                        (axe ? 4.65 : 5.7) + mat.attackDamageBonus(),
                                        ADD_VALUE),
                                MAINHAND)
                        .add(
                                Attributes.ATTACK_SPEED,
                                new AttributeModifier(
                                        BASE_ATTACK_SPEED_ID, axe ? -3.0 : -3.2, ADD_VALUE),
                                MAINHAND);
        if (!axe)
            stats.add(
                    Attributes.ATTACK_KNOCKBACK,
                    new AttributeModifier(Dominion.id("weight"), 1.15, ADD_VALUE),
                    MAINHAND);
        p.durability(mat.durability())
                .enchantable(mat.enchantmentValue())
                .repairable(mat.repairItems())
                .attributes(stats.build())
                .component(DataComponents.WEAPON, new Weapon(1, axe ? 3f : 0));
        return new Item(p) {
            @Override
            public float getAttackDamageBonus(Entity victim, float damage, DamageSource source) {
                return axe && victim instanceof LivingEntity living
                        ? FieldKit.bonus(living.getArmorValue())
                        : 0;
            }
        };
    }

    private static ShieldItem shield(Item.Properties p, boolean large) {
        return new ShieldItem(
                p.durability(large ? 520 : 224)
                        .repairable(large ? Items.IRON_INGOT : Items.COPPER_INGOT)
                        .equippableUnswappable(EquipmentSlot.OFFHAND)
                        .component(
                                DataComponents.USE_EFFECTS,
                                new UseEffects(false, false, large ? .16f : .46f))
                        .delayedComponent(
                                DataComponents.BLOCKS_ATTACKS,
                                ctx ->
                                        new BlocksAttacks(
                                                large ? .30f : .10f,
                                                large ? .78f : .66f,
                                                List.of(
                                                        new BlocksAttacks.DamageReduction(
                                                                large ? 102f : 63f,
                                                                Optional.empty(),
                                                                0,
                                                                large ? 1f : .82f)),
                                                new BlocksAttacks.ItemDamageFunction(
                                                        large ? 3f : 1f, 1f, 1f),
                                                Optional.of(
                                                        ctx.getOrThrow(
                                                                DamageTypeTags.BYPASSES_SHIELD)),
                                                Optional.of(SoundEvents.SHIELD_BLOCK),
                                                Optional.of(SoundEvents.SHIELD_BREAK)))
                        .component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK));
    }

    public static final Item BUCKLER = make("buckler", p -> shield(p, false));
    public static final Item KITE = make("kite_shield", p -> shield(p, true));
    public static final Item RECURVE =
            make(
                    "recurve",
                    p ->
                            new BowItem(
                                    p.durability(344)
                                            .repairable(ItemTags.WOODEN_TOOL_MATERIALS)
                                            .enchantable(2)) {
                                @Override
                                public boolean releaseUsing(
                                        ItemStack stack,
                                        Level level,
                                        LivingEntity entity,
                                        int remaining) {
                                    int duration = getUseDuration(stack, entity);
                                    int held = Math.max(0, duration - remaining);
                                    // 17 ticks to full draw. Never turn a tap into a charged shot.
                                    return super.releaseUsing(
                                            stack,
                                            level,
                                            entity,
                                            duration
                                                    - Math.min(
                                                            duration,
                                                            held
                                                                    * 20
                                                                    / (17
                                                                            - Wardrobe.archery(
                                                                                    entity))));
                                }

                                @Override
                                protected void shootProjectile(
                                        LivingEntity user,
                                        Projectile proj,
                                        int i,
                                        float speed,
                                        float spread,
                                        float angle,
                                        LivingEntity target) {
                                    super.shootProjectile(
                                            user,
                                            proj,
                                            i,
                                            speed * .96f,
                                            spread * .85f * (1 - Wardrobe.archery(user) * .0875f),
                                            angle,
                                            target);
                                }
                            });
    public static final Item WINDLASS =
            make(
                    "windlass",
                    p ->
                            new CrossbowItem(
                                    p.durability(532)
                                            .repairable(Items.IRON_INGOT)
                                            .component(
                                                    DataComponents.CHARGED_PROJECTILES,
                                                    ChargedProjectiles.EMPTY)
                                            .enchantable(1)) {
                                @Override
                                public void onUseTick(
                                        Level level,
                                        LivingEntity living,
                                        ItemStack stack,
                                        int remaining) {
                                    int duration = getUseDuration(stack, living);
                                    // Scale elapsed time, preserving Quick Charge and the normal
                                    // ammunition transaction.
                                    super.onUseTick(
                                            level,
                                            living,
                                            stack,
                                            duration
                                                    - Math.max(0, duration - remaining)
                                                            * 25
                                                            / (30 - Wardrobe.archery(living)));
                                }

                                @Override
                                protected void shootProjectile(
                                        LivingEntity user,
                                        Projectile proj,
                                        int i,
                                        float speed,
                                        float spread,
                                        float angle,
                                        LivingEntity target) {
                                    super.shootProjectile(
                                            user,
                                            proj,
                                            i,
                                            speed * 1.14f,
                                            spread * .8f * (1 - Wardrobe.archery(user) * .0875f),
                                            angle,
                                            target);
                                }
                            });

    static {
        line(FieldKit.Weapon.SABRE, "sabre", (p, mat) -> new Item(p.sword(mat, 2.4f, -2.05f)));
        line(
                FieldKit.Weapon.BRANDSWORD,
                "broadsword",
                (p, mat) -> new Item(p.sword(mat, 4.35f, -2.78f)));
        line(
                FieldKit.Weapon.PIKE,
                "pike",
                (p, mat) -> {
                    int tier = TIERS.indexOf(mat);
                    return new Item(
                            p.spear(
                                            mat,
                                            .76f + tier * .08f,
                                            .75f + tier * .085f,
                                            .72f - tier * .045f,
                                            4f,
                                            12f,
                                            8f,
                                            5.3f,
                                            11.5f,
                                            4.7f)
                                    .component(
                                            DataComponents.ATTACK_RANGE,
                                            new AttackRange(
                                                    2.15f, 4.95f, 2.15f, 6.95f, .11f, .58f)));
                });
        line(FieldKit.Weapon.AXE, "battleaxe", (p, mat) -> mace(p, mat, true));
        line(FieldKit.Weapon.MAUL, "warhammer", (p, mat) -> mace(p, mat, false));
    }

    static List<Item> register() {
        return List.copyOf(DISPLAY);
    }

    /** Two-handed player stance. Pikes retain Minecraft's own mounted charge and thrust. */
    public static FieldKit.Weapon twoHanded(ItemStack stack) {
        if (stack.isEmpty()) return FieldKit.Weapon.EMPTY;
        var item = stack.getItem();
        if (item == Dominion.ISKRA) return FieldKit.Weapon.GUN;
        if (item == RECURVE) return FieldKit.Weapon.BOW;
        if (item == WINDLASS) return FieldKit.Weapon.CROSSBOW;
        if (ARMS.get(FieldKit.Weapon.AXE).contains(item)) return FieldKit.Weapon.AXE;
        if (ARMS.get(FieldKit.Weapon.MAUL).contains(item)) return FieldKit.Weapon.MAUL;
        return FieldKit.Weapon.EMPTY;
    }

    public static boolean blade(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        return ARMS.get(FieldKit.Weapon.SABRE).contains(item)
                || ARMS.get(FieldKit.Weapon.BRANDSWORD).contains(item);
    }

    public static Item main(FieldKit kit) {
        return switch (kit.weapon()) {
            case EMPTY, AUTO -> Items.AIR;
            case GUN -> Dominion.ISKRA;
            case BOW -> RECURVE;
            case CROSSBOW -> WINDLASS;
            default -> ARMS.get(kit.weapon()).get(kit.level() - 1);
        };
    }

    public static Item off(FieldKit kit) {
        return switch (kit.weapon()) {
            case SABRE -> BUCKLER;
            case BRANDSWORD -> KITE;
            default -> Items.AIR;
        };
    }

    public static Item medium(FieldKit kit, EquipmentSlot slot) {
        if (kit.suit() != FieldKit.Suit.MEDIUM) return Items.AIR;
        String suffix =
                switch (slot) {
                    case HEAD -> "_helmet";
                    case CHEST -> "_chestplate";
                    case LEGS -> "_leggings";
                    case FEET -> "_boots";
                    default -> throw new IllegalArgumentException("Expected armor slot");
                };
        return Materials.item("minecraft:" + kit.finish().key + suffix);
    }
}
