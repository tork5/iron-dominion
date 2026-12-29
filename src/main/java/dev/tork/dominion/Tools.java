package dev.tork.dominion;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;

import java.util.*;

public final class Tools {
    private Tools() {}

    public static String required(Job job) {
        return switch (job) {
            case BUILDER, LOGGER -> "топор";
            case MINER -> "кирка";
            case FARMER -> "мотыга";
            case FISHER -> "удочка";
            case SHEPHERD -> "ножницы";
            case SWINEHERD, POULTRY, RABBIT_KEEPER -> "кормовой совок";
            default -> "";
        };
    }

    public static String giveLabel(Job job) {
        return switch (job) {
            case BUILDER, LOGGER -> "Выдать топор";
            case MINER -> "Выдать кирку";
            case FARMER -> "Выдать мотыгу";
            case FISHER -> "Выдать удочку";
            case SHEPHERD -> "Выдать ножницы";
            case SWINEHERD, POULTRY, RABBIT_KEEPER -> "Выдать совок";
            default -> "Выдать";
        };
    }

    public static String describe(Job job, int level) {
        String tool = required(job);
        return switch (job) {
            case BUILDER, LOGGER, MINER, FARMER -> tool + " · " + tierName(level);
            default -> tool;
        };
    }

    public static String tierName(int tier) {
        return switch (tier) {
            case 1 -> "дерево";
            case 2 -> "камень / медь";
            case 3 -> "железо / золото";
            case 4 -> "алмаз";
            case 5 -> "незерит";
            default -> "нет доступа";
        };
    }

    static int tier(String id) {
        if (id.equals("minecraft:fishing_rod")
                || id.equals("minecraft:shears")
                || id.equals("iron_dominion:feed_scoop")) return 1;
        if (id.startsWith("minecraft:wooden_")) return 1;
        if (id.startsWith("minecraft:stone_") || id.startsWith("minecraft:copper_")) return 2;
        if (id.startsWith("minecraft:iron_") || id.startsWith("minecraft:golden_")) return 3;
        if (id.startsWith("minecraft:diamond_")) return 4;
        if (id.startsWith("minecraft:netherite_")) return 5;
        return 99;
    }

    static double speed(Person p) {
        return 1 + .17 * (Math.clamp(tier(p.toolId), 1, 5) - 1);
    }

    public static boolean fits(Job job, ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem() || stack.getCount() != 1) return false;
        return switch (job) {
            case BUILDER, LOGGER -> stack.is(ItemTags.AXES);
            case MINER -> stack.is(ItemTags.PICKAXES);
            case FARMER -> stack.is(ItemTags.HOES);
            case FISHER -> stack.is(Items.FISHING_ROD);
            case SHEPHERD -> stack.is(Items.SHEARS);
            case SWINEHERD, POULTRY, RABBIT_KEEPER -> stack.is(Dominion.SCOOP);
            default -> false;
        };
    }

    public static int limit(Colony c, Person p) {
        return limit(c.workplace(p), p.job);
    }

    public static int limit(Building post, Job job) {
        if (post == null) return 0;
        return post.active() ? post.tier : job == Job.BUILDER ? 1 : 0;
    }

    static boolean usable(Colony c, Person p) {
        return !p.toolId.isEmpty() && tier(p.toolId) <= limit(c, p) && p.durability > 0;
    }

    static ItemStack stack(ServerLevel w, Person p) {
        if (p.liveTool != null) return p.liveTool;
        if (p.tool.isEmpty()) return ItemStack.EMPTY;
        try {
            p.liveTool =
                    ItemStack.CODEC
                            .parse(
                                    w.registryAccess().createSerializationContext(JsonOps.INSTANCE),
                                    JsonParser.parseString(p.tool))
                            .getOrThrow();
            return p.liveTool;
        } catch (RuntimeException badData) {
            return ItemStack.EMPTY;
        }
    }

    static void set(ServerLevel w, Person p, ItemStack stack) {
        p.tool =
                stack.isEmpty()
                        ? ""
                        : ItemStack.CODEC
                                .encodeStart(
                                        w.registryAccess()
                                                .createSerializationContext(JsonOps.INSTANCE),
                                        stack)
                                .getOrThrow()
                                .toString();
        p.liveTool = stack;
        p.toolId = stack.isEmpty() ? "" : Materials.id(stack.getItem());
        p.maxDurability = stack.isEmpty() ? 0 : stack.getMaxDamage();
        p.durability = p.maxDurability - (stack.isEmpty() ? 0 : stack.getDamageValue());
    }

    public static boolean allowed(Job job, ItemStack stack, int level) {
        return fits(job, stack)
                && stack.getDamageValue() < stack.getMaxDamage()
                && tier(Materials.id(stack.getItem())) <= level;
    }

    /** Prefer a tool intentionally held, then the best allowed tier and most remaining uses. */
    public static int suggest(net.minecraft.world.entity.player.Player player, Job job, int level) {
        var inv = player.getInventory();
        if (allowed(job, inv.getSelectedItem(), level)) return inv.getSelectedSlot();
        int slot = -1, best = 0;
        for (int i = 0; i < inv.getNonEquipmentItems().size(); i++) {
            var stack = inv.getItem(i);
            if (!allowed(job, stack, level)) continue;
            int score =
                    tier(Materials.id(stack.getItem())) * 10000
                            + stack.getMaxDamage()
                            - stack.getDamageValue();
            if (score > best) {
                best = score;
                slot = i;
            }
        }
        return slot;
    }

    // Only a slot number crosses the trust boundary. The short description catches stale clicks.
    public static String descriptor(ItemStack item) {
        return item.isEmpty()
                ? ""
                : Materials.id(item.getItem())
                        + "@"
                        + item.getDamageValue()
                        + "@"
                        + item.isEnchanted();
    }

    static String transfer(ServerPlayer player, Colony c, Person p, boolean take) {
        return issue(player, c, p, take ? 1 : 0, "");
    }

    static String issue(ServerPlayer player, Colony c, Person p, int action, String expected) {
        var w = player.level();
        if (p == null || required(p.job).isEmpty()) return "Этой профессии инструмент не нужен";
        if (!c.members.containsKey(player.getUUID()) || !c.office(player.getUUID()).manage())
            return "Нет права выдачи";
        if (p.deployed
                || p.convoy > 0
                || player.isSpectator()
                || w != w.getServer().overworld()
                || new Point(player.blockPosition()).distance(c.hall().origin) > c.radius() + 8)
            return "Для выдачи инструмента вернись в город";
        var inv = player.getInventory();
        var current = stack(w, p);
        if (!p.tool.isEmpty() && current.isEmpty())
            return "Не удалось прочитать прежний инструмент";
        int slot = inv.getFreeSlot();
        boolean take = action == 1;
        if (take) {
            if (current.isEmpty()) return "Инструмента нет";
            if (slot < 0) return "Освободи место в инвентаре";
            inv.setItem(slot, current.copy());
            set(w, p, ItemStack.EMPTY);
            p.activity = "Ждёт инструмент";
        } else {
            int level = limit(c, p);
            if (action == 0) {
                if (!current.isEmpty())
                    return "Инструмент уже выдан. Для замены открой «Снаряжение»";
                slot = suggest(player, p.job, level);
                if (slot < 0) return "Нет подходящего инструмента · " + describe(p.job, level);
            } else {
                slot = action - 2;
                if (action < 2 || slot >= inv.getNonEquipmentItems().size() || slot < 0)
                    return "Выбери инструмент заново";
                if (!descriptor(inv.getItem(slot)).equals(expected))
                    return "Содержимое ячейки изменилось";
            }
            var held = inv.getItem(slot);
            if (!fits(p.job, held)) return "Для этой работы нужен другой инструмент";
            if (!allowed(p.job, held, level)) return "Допустимый материал · " + tierName(level);
            // A replacement in survival uses the selected slot, even in a full inventory.
            int back = player.isCreative() ? inv.getFreeSlot() : slot;
            if (!current.isEmpty() && back < 0) return "Освободи место для старого инструмента";
            set(w, p, held.copy());
            if (!player.isCreative()) inv.setItem(slot, ItemStack.EMPTY);
            if (!current.isEmpty()) inv.setItem(back, current.copy());
            p.blockedUntil = 0;
            p.activity = "Получен инструмент";
        }
        Worksites.reset(w, p);
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();
        if (p.entity != null && w.getEntity(p.entity) instanceof Citizen citizen) {
            citizen.dress();
            if (!take) citizen.voice(Dominion.THANKS);
        }
        c.log(
                p.name
                        + (take
                                ? " · инструмент возвращён"
                                : current.isEmpty()
                                        ? " · инструмент выдан"
                                        : " · инструмент заменён"));
        return "";
    }

    static void wear(ServerLevel w, Colony c, Person p) {
        ItemStack held = stack(w, p);
        if (held.isEmpty()) return;
        String tool = required(p.job);
        held.hurtAndBreak(
                1,
                w,
                null,
                broken ->
                        c.report(
                                "§e"
                                        + p.displayName()
                                        + " §f· "
                                        + (tool.equals("ножницы")
                                                ? "сломались "
                                                : tool.equals("топор") || tool.endsWith("совок")
                                                        ? "сломался "
                                                        : "сломалась ")
                                        + tool
                                        + ". Нужен запасной инструмент."));
        set(w, p, held);
        if (held.isEmpty() && p.entity != null && w.getEntity(p.entity) instanceof Citizen resident)
            resident.dress();
    }

    static void drop(ServerLevel w, Person p, BlockPos at) {
        ItemStack held = stack(w, p);
        if (!held.isEmpty()) Block.popResource(w, at, held.copy());
        set(w, p, ItemStack.EMPTY);
        ResidentInventory.of(w, p).spill(at);
        p.gear.drop(w, at);
        if (!p.serving.isBlank())
            Block.popResource(w, at, new ItemStack(Materials.item(p.serving)));
    }
}
