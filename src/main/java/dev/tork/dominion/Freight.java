package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;

/**
 * Optional physical hauling. Collected blocks remain available to the player unless export is
 * enabled.
 */
final class Freight {
    private Freight() {}

    private static boolean accepted(Colony c, Building depot, ItemStack stack) {
        if (!Warehouse.accepted(stack) || stack.is(Dominion.COIN)) return false;
        return switch (depot.kind) {
            case FARM -> stack.is(Items.WHEAT) || Rations.ready(Materials.id(stack.getItem()));
            case FISHERY, SHEEPFOLD, COWSHED, COOP -> Husbandry.product(depot.kind, stack);
            case MILL -> stack.is(net.minecraft.tags.ItemTags.LOGS);
            case MINE ->
                    stack.getItem() instanceof BlockItem
                            || stack.is(Items.RAW_IRON)
                            || stack.is(Items.RAW_GOLD)
                            || stack.is(Items.RAW_COPPER)
                            || stack.is(Items.COAL)
                            || stack.is(Items.REDSTONE)
                            || stack.is(Items.DIAMOND)
                            || stack.is(Items.LAPIS_LAZULI)
                            || stack.is(Items.EMERALD)
                            || stack.is(Items.FLINT);
            default -> false;
        };
    }

    private static int slot(Colony c, Building depot, Container box) {
        if (box == null || !box.getEntitiesWithContainerOpen().isEmpty()) return -1;
        for (int i = 0; i < box.getContainerSize(); i++) {
            var stack = box.getItem(i);
            if (accepted(c, depot, stack) && (!stack.is(Items.WHEAT) || stack.getCount() >= 3))
                return i;
        }
        return -1;
    }

    private static Building destination(ServerLevel w, Colony c) {
        var kitchen = Dining.kitchen(c);
        if (kitchen != null) return Materials.bin(w, kitchen) != null ? kitchen : null;
        return ProvisionCrate.available(w, c) ? c.hall() : null;
    }

    private static int available(Colony c, String id) {
        return id.equals(Good.BREAD.item)
                ? c.civic.operations.lendable(c, Good.BREAD)
                : c.stock.get(id);
    }

    private static int room(Container bin, ItemStack parcel) {
        int n = 0;
        for (int i = 0; i < bin.getContainerSize(); i++) {
            if (!bin.canPlaceItem(i, parcel)) continue;
            var old = bin.getItem(i);
            if (old.isEmpty()) return n + bin.getMaxStackSize(parcel);
            if (ItemStack.isSameItemSameComponents(old, parcel))
                n += Math.max(0, bin.getMaxStackSize(parcel) - old.getCount());
        }
        return n;
    }

    private static int carry(Colony c, Building store) {
        return 8 + 4 * store.tier + (c.civic.unlocked.contains(Civic.Upgrade.PORT_FAST) ? 4 : 0);
    }

    private static boolean resupply(Citizen citizen, ServerLevel w, Building store) {
        var c = citizen.city;
        var p = citizen.worker;
        var to = destination(w, c);
        if (to == null || store.pending() || store.bin == null || Materials.bin(w, store) == null)
            return false;
        int goal = Math.clamp(c.people.size() * 2, 6, 36);
        var bin = to.kind == Kind.HALL ? Warehouse.pantry(w, c) : Materials.bin(w, to);
        if (bin == null) return false;
        int portions = Dining.servings(bin);
        if (portions >= Math.max(3, goal / 2)) return false;
        // A shipment is reserved only after the porter reaches the depot. Recheck
        // both ends on each trip, including concurrent hand transfers by players.
        for (var who : c.people)
            if (who != p
                    && who.job == Job.PORTER
                    && who.ready()
                    && who.freightTarget == to.id
                    && who.returning
                    && !who.bag.isEmpty()) return false;
        var ids = new java.util.ArrayList<>(c.stock.manifest().keySet());
        ids.remove(Good.BREAD.item);
        ids.add(Good.BREAD.item);
        for (String id : ids) {
            if (!Rations.accepts(id)) continue;
            int units = id.equals("minecraft:wheat") ? 3 : 1;
            int n =
                    Math.min(
                            available(c, id), Math.min((goal - portions) * units, carry(c, store)));
            if (n < units) continue;
            var stack = new ItemStack(Materials.item(id));
            n = Math.min(n, Math.min(stack.getMaxStackSize(), room(bin, stack)));
            n -= n % units;
            if (n == 0) continue;
            p.freightFrom = store.id;
            p.activity = "Забирает еду со склада";
            if (!citizen.approach(store.bin, 2.4, .94)) return true;
            stack.setCount(n);
            c.stock.add(id, -n);
            ResidentInventory.collect(w, p, stack);
            p.freightTarget = to.id;
            p.returning = true;
            citizen.dress();
            return true;
        }
        return false;
    }

    static boolean work(Citizen citizen, ServerLevel w) {
        var c = citizen.city;
        var p = citizen.worker;
        if (p.job != Job.PORTER) return false;
        if (p.blockedUntil > c.clock) return true;
        var store = c.workplace(p);
        if (store == null) return false;
        if (p.bag.isEmpty()) {
            p.returning = false;
            p.freightTarget = 0;
            if (resupply(citizen, w, store)) return true;
            var from = c.plot(p.freightFrom);
            if (from == null
                    || !from.export
                    || !from.active()
                    || from.pending()
                    || slot(c, from, Materials.bin(w, from)) < 0) {
                from = null;
                for (int offset = 0; offset < c.plots.size(); offset++) {
                    var b =
                            c.plots.get(
                                    Math.floorMod(offset + p.id + c.clock / 30, c.plots.size()));
                    if (b.export
                            && b.active()
                            && !b.pending()
                            && slot(c, b, Materials.bin(w, b)) >= 0) {
                        from = b;
                        break;
                    }
                }
            }
            if (from == null) {
                p.freightFrom = 0;
                p.activity = "Ожидает груз у склада";
                citizen.walk(store.door(), .8);
                p.blockedUntil = c.clock + 4;
                return true;
            }
            p.freightFrom = from.id;
            p.activity = "Идёт за грузом · " + from.kind.title;
            if (!Husbandry.atBin(citizen, from)) return true;
            var inv = Materials.bin(w, from);
            int i = slot(c, from, inv);
            if (i < 0) {
                p.freightFrom = 0;
                return true;
            }
            var food = destination(w, c);
            p.freightTarget = from.kind == Kind.FARM && food != null ? food.id : store.id;
            int n = Math.min(carry(c, store), inv.getItem(i).getCount());
            if (inv.getItem(i).is(Items.WHEAT)) n -= n % 3;
            var parcel = inv.removeItem(i, n);
            inv.setChanged();
            ResidentInventory.collect(w, p, parcel);
            p.returning = true;
            citizen.dress();
            return true;
        }
        var depot = c.plot(p.freightTarget);
        if (depot != null && (depot.kind == Kind.HALL || depot.kind == Kind.CANTEEN))
            depot = destination(w, c);
        if (depot == null || !depot.active() || depot.pending()) depot = store;
        p.freightTarget = depot.id;
        boolean pantry = depot.kind == Kind.HALL;
        boolean meals = pantry || depot.kind == Kind.CANTEEN;
        p.activity =
                pantry
                        ? "Пополняет припасы ратуши"
                        : meals ? "Несёт еду повару" : "Везёт добычу на склад";
        if (pantry) {
            if (!ProvisionCrate.approach(citizen)) return true;
        } else if (!citizen.approach(depot.bin == null ? depot.door() : depot.bin, 2.4, .94))
            return true;
        var bin = pantry ? Warehouse.pantry(w, c) : Materials.bin(w, depot);
        var pack = ResidentInventory.of(w, p);
        for (int i = 0; i < pack.getContainerSize(); i++) {
            var stack = pack.getItem(i);
            if (stack.isEmpty()) continue;
            if (!meals && Materials.plain(stack) && p.freightFrom != 0) {
                var quote = Delivery.offer(c, stack);
                if (quote != null) {
                    c.stock.add(quote.item(), quote.amount());
                    stack.shrink(quote.amount());
                }
            }
            if (!stack.isEmpty() && bin != null) Materials.insert(bin, stack);
        }
        pack.setChanged();
        if (!p.bag.isEmpty()) {
            if (meals) {
                p.freightTarget = store.id;
                p.activity = "Нет места · возвращает остаток на склад";
            } else {
                p.activity = "Нет места · освободи бочку";
                p.blockedUntil = c.clock + 4;
            }
            return true;
        }
        p.learn(2);
        p.returning = false;
        p.freightFrom = 0;
        p.freightTarget = 0;
        citizen.dress();
        return true;
    }
}
