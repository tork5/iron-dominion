package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Counts placeable items, not just voxels. All item movement happens on the server thread. */
public final class Materials {
    private Materials() {}

    public static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static Item item(String id) {
        var key = Identifier.tryParse(id);
        var found = key == null ? null : BuiltInRegistries.ITEM.getValue(key);
        return found == null ? Items.AIR : found;
    }

    static void add(Map<String, Integer> out, Item item, int amount) {
        if (item == Items.AIR) throw new IllegalArgumentException("Unobtainable material");
        if (amount > 0) out.merge(id(item), amount, Integer::sum);
    }

    public static void count(Map<String, Integer> out, BlockState state) {
        if (state.hasProperty(DOUBLE_BLOCK_HALF)
                && state.getValue(DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return;
        if (state.getBlock() instanceof BedBlock && state.getValue(BED_PART) == BedPart.HEAD)
            return;
        if (state.getBlock() instanceof FlowerPotBlock pot) {
            add(out, Items.FLOWER_POT, 1);
            if (pot.getPotted() != AIR) add(out, pot.getPotted().asItem(), 1);
            return;
        }
        if (state.is(FARMLAND) || state.is(DIRT_PATH)) {
            add(out, Items.DIRT, 1);
            return;
        }
        if (state.is(WHEAT)) {
            add(out, Items.WHEAT_SEEDS, 1);
            return;
        }
        if (state.is(CARROTS)) {
            add(out, Items.CARROT, 1);
            return;
        }
        if (state.is(WATER)) {
            add(out, Items.WATER_BUCKET, 1);
            return;
        }
        int n =
                (state.hasProperty(SLAB_TYPE) && state.getValue(SLAB_TYPE) == SlabType.DOUBLE)
                        ? 2
                        : 1;
        if (state.hasProperty(WATERLOGGED) && state.getValue(WATERLOGGED))
            add(out, Items.WATER_BUCKET, 1);
        var item = state.getBlock().asItem();
        if (item == Items.AIR) throw new IllegalStateException("Missing item mapping for " + state);
        add(out, item, n);
    }

    public static Map<String, Integer> list(List<Architecture.Voxel> plan) {
        var out = new LinkedHashMap<String, Integer>();
        for (var v : plan) count(out, v.state());
        return out;
    }

    static boolean secondary(BlockState state) {
        return state.getBlock() instanceof BedBlock && state.getValue(BED_PART) == BedPart.HEAD
                || state.getBlock() instanceof DoorBlock
                        && state.getValue(DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
    }

    static BlockPos other(BlockState state, BlockPos pos) {
        if (state.getBlock() instanceof DoorBlock)
            return secondary(state) ? pos.below() : pos.above();
        if (state.getBlock() instanceof BedBlock) {
            var dir = state.getValue(HORIZONTAL_FACING);
            return pos.relative(secondary(state) ? dir.getOpposite() : dir);
        }
        return null;
    }

    static BlockState partner(BlockState state) {
        if (state.getBlock() instanceof BedBlock)
            return state.setValue(BED_PART, secondary(state) ? BedPart.FOOT : BedPart.HEAD);
        return state.setValue(
                DOUBLE_BLOCK_HALF,
                secondary(state) ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
    }

    static boolean installed(Level level, BlockPos pos, BlockState state) {
        if (!level.isLoaded(pos) || !level.getBlockState(pos).is(state.getBlock())) return false;
        var other = other(state, pos);
        if (other == null) return true;
        var current = level.getBlockState(pos);
        if (secondary(current) != secondary(state)
                || current.getValue(HORIZONTAL_FACING) != state.getValue(HORIZONTAL_FACING))
            return false;
        if (!level.isLoaded(other)) return false;
        var mate = level.getBlockState(other);
        return mate.is(state.getBlock())
                && secondary(mate) != secondary(state)
                && mate.getValue(HORIZONTAL_FACING) == state.getValue(HORIZONTAL_FACING);
    }

    public static Map<String, Integer> quote(Level level, Building b, int target, int color) {
        var out = new LinkedHashMap<String, Integer>();
        for (var v : b.plan(target, color)) {
            var pos = b.origin.pos().offset(v.offset());
            if (b.tier > 0 && level != null && installed(level, pos, v.state())) continue;
            count(out, v.state());
        }
        return out;
    }

    static void order(ServerLevel w, Colony c, Building b) {
        b.detailed = true;
        var plan = b.plan(b.target, c.color);
        b.need.putAll(quote(w, b, b.target, c.color));
        if (b.tier == 0) SiteWorks.measure(w, b);
        add(b.need, Items.COBBLESTONE, b.fill.size());
        b.duration =
                Math.max(
                        15,
                        (int)
                                Math.ceil(
                                        (b.tier == 0
                                                        ? plan.size()
                                                        : Math.max(
                                                                plan.size() * .18, b.remaining()))
                                                * .86));
        b.issue = "Материалы · не хватает " + b.remaining() + " шт.";
        if (b.remaining() == 0) b.delivery = Operations.DeliveryStage.READY;
        SiteFence.mark(w, c, b);
        Construction.measure(w, b, c.color);
    }

    static Container bin(ServerLevel w, Building b) {
        if (b == null
                || b.bin == null
                || !w.isLoaded(b.bin.pos())
                || !w.getBlockState(b.bin.pos()).is(BARREL)) return null;
        return w.getBlockEntity(b.bin.pos()) instanceof Container inv ? inv : null;
    }

    static boolean plain(ItemStack stack) {
        return !stack.isEmpty()
                && ItemStack.isSameItemSameComponents(stack, new ItemStack(stack.getItem()));
    }

    public static int available(net.minecraft.world.entity.player.Player p, String key) {
        int n = 0;
        var wanted = item(key);
        for (var stack : p.getInventory().getNonEquipmentItems())
            if (stack.is(wanted) && plain(stack)) n += stack.getCount();
        return n;
    }

    static int intake(Building b, Container inv, int limit, String only) {
        int n = 0;
        for (int i = 0; i < Math.min(limit, inv.getContainerSize()); i++) {
            var stack = inv.getItem(i);
            if (!plain(stack)) continue;
            var key = id(stack.getItem());
            if (!only.isEmpty() && !only.equals(key)) continue;
            int missing = b.need.getOrDefault(key, 0) - b.supplied.getOrDefault(key, 0);
            if (missing < 1) continue;
            var taken = inv.removeItem(i, Math.min(missing, stack.getCount()));
            if (taken.isEmpty()) continue;
            n += taken.getCount();
            b.supplied.merge(key, taken.getCount(), Integer::sum);
        }
        if (n > 0) inv.setChanged();
        return n;
    }

    static String give(ServerPlayer p, Colony c, Building b, String only) {
        if (b == null
                || !b.pending()
                || !b.detailed
                || b.delivery != Operations.DeliveryStage.WAITING
                || b.remaining() == 0) return "Проверь, остались ли заявки на участке";
        if (p.isSpectator()
                || p.level() != p.level().getServer().overworld()
                || new Point(p.blockPosition()).distance(c.hall().origin) > c.radius() + 8)
            return "Для поставки вернись в город";
        int n;
        if (p.isCreative()) {
            n = b.remaining();
            b.sponsored = true;
        } else {
            n = intake(b, p.getInventory(), p.getInventory().getNonEquipmentItems().size(), only);
            if (n == 0) return "В рюкзаке нет нужных предметов без особых свойств";
            p.inventoryMenu.broadcastChanges();
        }
        c.log(p.getPlainTextName() + " передаёт на участок №" + b.id + " · " + n + " шт.");
        b.issue =
                b.remaining() == 0
                        ? "Заказ собран · ждём доставки"
                        : "Не хватает " + b.remaining() + " шт.";
        return "";
    }

    static void putBack(ServerLevel w, BlockPos drop, Container bin, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (bin != null) insert(bin, stack);
        if (!stack.isEmpty()) Block.popResource(w, drop, stack);
    }

    static void insert(Container inv, ItemStack stack) {
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int i = 0; i < inv.getContainerSize() && !stack.isEmpty(); i++) {
                ItemStack old = inv.getItem(i);
                if (!inv.canPlaceItem(i, stack)) continue;
                if (pass == 0 && !old.isEmpty() && ItemStack.isSameItemSameComponents(stack, old)) {
                    int take =
                            Math.min(stack.getCount(), inv.getMaxStackSize(old) - old.getCount());
                    if (take > 0) {
                        old.grow(take);
                        stack.shrink(take);
                        inv.setChanged();
                    }
                } else if (pass == 1 && old.isEmpty()) {
                    inv.setItem(
                            i, stack.split(Math.min(inv.getMaxStackSize(stack), stack.getCount())));
                    inv.setChanged();
                }
            }
        }
    }

    static void refund(ServerLevel w, Colony c, Building b, ServerPlayer player) {
        if (!b.detailed) return;
        for (var e : b.supplied.entrySet()) {
            var item = item(e.getKey());
            if (item == Items.AIR) continue;
            int n = e.getValue();
            while (n > 0) {
                var stack = new ItemStack(item);
                int chunk = Math.min(n, stack.getMaxStackSize());
                stack.setCount(chunk);
                n -= chunk;
                if (!player.isSpectator()) player.getInventory().add(stack);
                if (!stack.isEmpty()) putBack(w, player.blockPosition(), bin(w, c.hall()), stack);
            }
        }
        b.supplied.clear();
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    static void settle(ServerLevel w, Colony c, Building b, List<Architecture.Voxel> plan) {
        if (!b.detailed) return;
        Map<String, Integer> refund = new HashMap<>();
        for (int idx : b.manual)
            if (idx >= 0 && idx < plan.size()) count(refund, plan.get(idx).state());
        for (var e : refund.entrySet()) {
            int amount = Math.min(e.getValue(), b.supplied.getOrDefault(e.getKey(), 0));
            while (amount > 0) {
                var stack = new ItemStack(item(e.getKey()));
                int n = Math.min(stack.getMaxStackSize(), amount);
                stack.setCount(n);
                amount -= n;
                putBack(w, b.door().pos(), bin(w, c.hall()), stack);
            }
        }
        int buckets = b.supplied.getOrDefault(id(Items.WATER_BUCKET), 0);
        if (buckets > 0)
            putBack(w, b.door().pos(), bin(w, c.hall()), new ItemStack(Items.BUCKET, buckets));
    }
}
