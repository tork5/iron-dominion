package dev.tork.dominion;

import static dev.tork.dominion.FieldKit.*;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;

import java.util.*;

/**
 * The ledger owns each stack once, including damage, names and components. The visible ids are
 * sufficient for the tablet. Equipping the entity never removes an item from the ledger.
 */
public final class Loadout {
    public enum Slot {
        HAND("Оружие"),
        SHIELD("Щит"),
        HEAD("Голова"),
        CHEST("Корпус"),
        LEGS("Ноги"),
        FEET("Обувь"),
        AMMO("Боезапас");
        public final String title;

        Slot(String title) {
            this.title = title;
        }

        public boolean armor() {
            return ordinal() >= HEAD.ordinal() && ordinal() <= FEET.ordinal();
        }
    }

    private final Map<Slot, String> components = new EnumMap<>(Slot.class);
    final Map<Slot, String> names = new EnumMap<>(Slot.class);
    final Map<Slot, Integer> remainder = new EnumMap<>(Slot.class);
    private transient Map<Slot, ItemStack> live = new EnumMap<>(Slot.class);

    public String id(Slot s) {
        return names.getOrDefault(s, "");
    }

    public int left(Slot s) {
        return remainder.getOrDefault(s, 0);
    }

    public String token(Slot s) {
        return id(s) + "@" + left(s);
    }

    public boolean worn(Slot s) {
        return names.containsKey(s);
    }

    public Item item(Slot s) {
        return worn(s) ? Materials.item(id(s)) : Items.AIR;
    }

    public static Slot from(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> Slot.HEAD;
            case CHEST -> Slot.CHEST;
            case LEGS -> Slot.LEGS;
            case FEET -> Slot.FEET;
            case MAINHAND -> Slot.HAND;
            case OFFHAND -> Slot.SHIELD;
            default -> null;
        };
    }

    static String base(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    public static Weapon weapon(String id) {
        if (!id.startsWith("iron_dominion:") && !id.startsWith("minecraft:")) return Weapon.EMPTY;
        String path = base(id);
        if (path.equals("recurve") || path.equals("bow")) return Weapon.BOW;
        if (path.equals("windlass") || path.equals("crossbow")) return Weapon.CROSSBOW;
        if (path.equals("iskra")) return Weapon.GUN;
        if (path.endsWith("_sabre") || path.endsWith("_sword")) return Weapon.SABRE;
        if (path.endsWith("_broadsword")) return Weapon.BRANDSWORD;
        if (path.endsWith("_pike") || path.endsWith("_spear") || path.equals("trident"))
            return Weapon.PIKE;
        if (path.endsWith("_battleaxe") || path.endsWith("_axe")) return Weapon.AXE;
        if (path.endsWith("_warhammer") || path.equals("mace")) return Weapon.MAUL;
        return Weapon.EMPTY;
    }

    public static Slot classify(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (stack.is(Items.ARROW) || stack.is(Dominion.CARTRIDGE)) return Slot.AMMO;
        if (!stack.isDamageableItem()
                || stack.getCount() != 1
                || stack.getDamageValue() >= stack.getMaxDamage()) return null;
        if (stack.is(Items.SHIELD) || stack.is(Armaments.KITE) || stack.is(Armaments.BUCKLER))
            return Slot.SHIELD;
        if (weapon(Materials.id(stack.getItem())) != Weapon.EMPTY) return Slot.HAND;
        var piece = stack.get(DataComponents.EQUIPPABLE);
        if (piece == null || stack.is(Items.ELYTRA)) return null;
        Slot slot = from(piece.slot());
        return slot != null && slot.armor() ? slot : null;
    }

    private static Suit style(String id) {
        if (id.isEmpty()) return Suit.PLAIN;
        if (id.startsWith("iron_dominion:")) {
            String key = base(id);
            for (Suit s : Suit.values())
                if (key.startsWith(s.name().toLowerCase(Locale.ROOT) + "_")) return s;
        }
        return Suit.MEDIUM;
    }

    static Finish material(String id) {
        for (Finish f : FINISHES)
            if (f != Finish.AUTO && ("_" + base(id)).contains("_" + f.key + "_")) return f;
        return Finish.AUTO;
    }

    static int quality(String id) {
        if (id.contains("netherite_") || id.contains("diamond_")) return 5;
        if (id.contains("iron_") || id.contains("golden_")) return 4;
        if (id.contains("copper_")) return 3;
        if (id.contains("stone_")) return 2;
        return 1;
    }

    public int namesForArmor() {
        return (int) names.keySet().stream().filter(Slot::armor).count();
    }

    public int count(Suit suit) {
        int n = 0;
        for (var e : names.entrySet()) if (e.getKey().armor() && style(e.getValue()) == suit) n++;
        return n;
    }

    public static Stats skill(Suit suit, Slot slot) {
        Job job = suit.job();
        if (job == null || !slot.armor()) return null;
        return Stats.forJob(job)[slot == Slot.HEAD || slot == Slot.LEGS ? 1 : 0];
    }

    int bonus(Person p, Stats stat) {
        if (names.isEmpty() || p.job == Job.FREE || p.inBed || p.rest > 0 || p.wounds > 0) return 0;
        var desired = Suit.uniform(p.job);
        int score = 0;
        for (var entry : names.entrySet()) {
            Slot slot = entry.getKey();
            if (!slot.armor()) continue;
            Suit suit = style(entry.getValue());
            if (suit == desired && skill(suit, slot) == stat) score++;
        }
        return score;
    }

    public Weapon weapon() {
        return weapon(id(Slot.HAND));
    }

    public boolean supplied() {
        return switch (weapon()) {
            case BOW, CROSSBOW -> id(Slot.AMMO).equals("minecraft:arrow") && left(Slot.AMMO) > 0;
            case GUN -> id(Slot.AMMO).equals("iron_dominion:cartridge") && left(Slot.AMMO) > 0;
            case EMPTY, AUTO -> false;
            default -> true;
        };
    }

    public String need(Colony town, Job job) {
        if (!job.military() || job.crew()) return "";
        if (town.traditional && weapon() == Weapon.GUN)
            return job == Job.ARCHER ? "лук или арбалет" : "оружие";
        return need(job);
    }

    public String need(Job job) {
        if (!job.military()) return "";
        if (weapon() == Weapon.EMPTY) return job == Job.ARCHER ? "лук или арбалет" : "оружие";
        if (job == Job.ARCHER && !weapon().ranged()) return "лук или арбалет";
        return supplied() ? "" : weapon() == Weapon.GUN ? "патроны" : "стрелы";
    }

    FieldKit profile(Colony c, Person p) {
        if (names.isEmpty()) return CIVIL;
        String chest = id(Slot.CHEST);
        Suit suit = style(chest);
        var weapon = p.job.military() ? weapon() : Weapon.EMPTY;
        if (c.traditional && weapon == Weapon.GUN || p.job == Job.ARCHER && !weapon.ranged())
            weapon = Weapon.EMPTY;
        int tier =
                weapon.ranged() || weapon == Weapon.GUN
                        ? Math.clamp(post(c, p), 1, 5)
                        : quality(id(Slot.HAND));
        return new FieldKit(weapon, suit, material(chest), tier);
    }

    public String check(Colony c, Person p, ItemStack stack) {
        Slot slot = classify(stack);
        if (slot == null) return "Здесь можно выдать оружие, броню, щит или боеприпасы";
        if (p.job == Job.FREE) return "Сначала назначь профессию";
        if (slot.armor()) return "";
        if (!p.job.military()) return "Оружие и боеприпасы предназначены для гарнизона";
        if (c.traditional && (stack.is(Dominion.ISKRA) || stack.is(Dominion.CARTRIDGE)))
            return "В этом мире огнестрельное оружие отключено";
        if (slot == Slot.HAND) {
            var kind = weapon(Materials.id(stack.getItem()));
            if (p.job == Job.ARCHER && !kind.ranged()) return "Лучнику нужен лук или арбалет";
            if (kind == Weapon.GUN && (!c.tech.contains(Tech.SMALL_ARMS) || post(c, p) < 3))
                return "Для карабина нужны исследование и казармы III уровня";
            if (worn(Slot.SHIELD) && !kind.shield()) return "Сначала сними щит · нужны две руки";
            if (stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack))
                return "Сначала разряди арбалет";
        }
        if (slot == Slot.SHIELD && (p.job == Job.ARCHER || !weapon().shield() && worn(Slot.HAND)))
            return "Щит совместим с мечом, палашом и саблей";
        if (slot == Slot.AMMO
                && (p.job == Job.ARCHER || weapon().ranged())
                && !stack.is(Items.ARROW)) return "Для стрельбы из лука нужны стрелы";
        return "";
    }

    ItemStack stack(ServerLevel w, Slot slot) {
        if (!components.containsKey(slot)) return ItemStack.EMPTY;
        if (live == null) live = new EnumMap<>(Slot.class);
        if (live.containsKey(slot)) return live.get(slot);
        try {
            var data = JsonParser.parseString(components.get(slot));
            var item =
                    ItemStack.CODEC
                            .parse(
                                    w.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                                    data)
                            .getOrThrow();
            live.put(slot, item);
            return item;
        } catch (RuntimeException ignored) {
            // Preserve equipment from a temporarily missing mod, just like backpack contents.
            return ItemStack.EMPTY;
        }
    }

    private void save(ServerLevel w, Slot slot, ItemStack item) {
        if (live == null) live = new EnumMap<>(Slot.class);
        if (item.isEmpty()) {
            components.remove(slot);
            names.remove(slot);
            remainder.remove(slot);
            live.remove(slot);
        } else {
            String encoded =
                    ItemStack.CODEC
                            .encodeStart(
                                    w.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                                    item)
                            .getOrThrow()
                            .toString();
            components.put(slot, encoded);
            names.put(slot, Materials.id(item.getItem()));
            remainder.put(
                    slot,
                    slot == Slot.AMMO
                            ? item.getCount()
                            : item.getMaxDamage() - item.getDamageValue());
            live.put(slot, item);
        }
        DominionData.get(w.getServer()).setDirty();
    }

    public static String offer(Person p, ItemStack candidate) {
        var slot = classify(candidate);
        return slot == null
                ? ""
                : Tools.descriptor(candidate)
                        + "@"
                        + candidate.getCount()
                        + "/"
                        + p.gear.token(slot);
    }

    /** Actions 0–35 move one inventory slot. 36–42 return the corresponding worn item. */
    static String transfer(
            ServerPlayer player, Colony town, Person p, int action, String expected) {
        if (p == null || action < 0 || action >= 36 + Slot.values().length)
            return "Неверная ячейка";
        var office = town.office(player.getUUID());
        if (!town.members.containsKey(player.getUUID())
                || !(office.manage() || p.job.military() && office.army()))
            return "Нет права выдачи";
        var level = player.level();
        if (p.convoy != 0
                || p.deployed
                || player.isSpectator()
                || player.gameMode() == GameType.ADVENTURE
                || level != level.getServer().overworld()
                || new Point(player.blockPosition()).distance(town.hall().origin)
                        > town.radius() + 8) return "Для обмена вернись с жителем в город";
        if (player.containerMenu != player.inventoryMenu) return "Сначала закрой контейнер";
        var inv = player.getInventory();
        var gear = p.gear;
        boolean take = action >= 36;
        ItemStack offer = take ? ItemStack.EMPTY : inv.getItem(action);
        Slot slot = take ? Slot.values()[action - 36] : classify(offer);
        if (slot == null || !(take ? gear.token(slot) : offer(p, offer)).equals(expected))
            return "Вещи изменились. Обнови выбор";
        ItemStack previous = gear.stack(level, slot);
        if (previous.isEmpty() && gear.worn(slot)) return "Не удалось прочитать прежний предмет";
        if (take) {
            if (previous.isEmpty()) return "Вещь уже снята";
            int dest = inv.getFreeSlot();
            if (dest < 0) return "Освободи место в инвентаре";
            gear.save(level, slot, ItemStack.EMPTY);
            inv.setItem(dest, previous.copy());
        } else {
            String why = gear.check(town, p, offer);
            if (!why.isBlank()) return why;
            boolean creative = player.isCreative();
            if (slot == Slot.AMMO
                    && !previous.isEmpty()
                    && ItemStack.isSameItemSameComponents(previous, offer)) {
                int n =
                        Math.min(
                                offer.getCount(), previous.getMaxStackSize() - previous.getCount());
                if (n <= 0) return "Боезапас заполнен";
                gear.save(level, slot, previous.copyWithCount(previous.getCount() + n));
                if (!creative) inv.removeItem(action, n);
            } else {
                int dest = creative ? inv.getFreeSlot() : action;
                if (!previous.isEmpty() && dest < 0) return "Освободи место для замены";
                gear.save(level, slot, offer.copy());
                if (!creative || !previous.isEmpty()) inv.setItem(dest, previous.copy());
            }
        }
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        if (p.entity != null && level.getEntity(p.entity) instanceof Citizen resident) {
            resident.changeGear();
            if (!take) resident.voice(Dominion.THANKS);
        }
        p.blockedUntil = 0;
        town.log(p.name + " · " + slot.title + " · " + (take ? "возвращено" : "выдано"));
        return "";
    }

    boolean fire(ServerLevel w, Person owner, Colony town) {
        if (!supplied()) return false;
        var arrows = stack(w, Slot.AMMO);
        if (arrows.isEmpty()) return false;
        arrows.shrink(1);
        save(w, Slot.AMMO, arrows);
        if (arrows.isEmpty())
            town.report("§e" + owner.name + " §f· закончились " + need(owner.job) + ".");
        return true;
    }

    void wear(ServerLevel w, Colony town, Person owner, Slot slot, int loss) {
        ItemStack item = stack(w, slot);
        if (item.isEmpty() || !item.isDamageableItem() || loss < 1) return;
        String label = item.getHoverName().getString();
        item.hurtAndBreak(
                loss,
                w,
                null,
                broken -> town.report("§e" + owner.name + " §f· поломка · " + label));
        save(w, slot, item);
        if (item.isEmpty()
                && owner.entity != null
                && w.getEntity(owner.entity) instanceof Citizen npc) npc.dress();
    }

    void drop(ServerLevel w, BlockPos at) {
        for (Slot slot : Slot.values()) {
            var item = stack(w, slot);
            if (!item.isEmpty()) {
                Block.popResource(w, at, item.copy());
                save(w, slot, ItemStack.EMPTY);
            }
        }
    }
}
