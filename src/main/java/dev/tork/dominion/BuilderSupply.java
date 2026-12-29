package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Only collectors in the builder's own workshop can withdraw goods. On the way the items remain in
 * ordinary resident slots, so a player can inspect, take or replace them.
 */
final class BuilderSupply {
    private BuilderSupply() {}

    static List<SupplyShelf.Storage> shelves(ServerLevel w, Building post) {
        var list = new ArrayList<SupplyShelf.Storage>();
        if (post == null
                || post.kind != Kind.BUILDER
                || post.tier < 1
                || !Construction.loaded(w, post)) return list;
        // The buildable ground-floor interior, including player-mounted extra shelves.
        for (int y = 1; y <= 3; y++)
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++) {
                    var pos = post.origin.local(post.turn, x, y, z).pos();
                    if (w.getBlockState(pos).getBlock() instanceof SupplyShelf
                            && w.getBlockEntity(pos) instanceof SupplyShelf.Storage storage
                            && !storage.isLocked()) list.add(storage);
                }
        return list;
    }

    private static boolean waiting(Building b) {
        return b != null
                && b.pending()
                && b.detailed
                && b.delivery == Operations.DeliveryStage.WAITING
                && b.remaining() > 0;
    }

    private static int wanted(Colony c, Building b, Person p, String id) {
        int need = b.need.getOrDefault(id, 0) - b.supplied.getOrDefault(id, 0);
        if (need <= 0) return 0;
        for (var other : c.people)
            if (other != p && other.shelfSite == b.id && !other.deployed && other.convoy == 0)
                need -= other.bag.getOrDefault(id, 0);
        return Math.max(0, need);
    }

    private static boolean useful(Colony c, Building b, Person p, Container inv) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var stack = inv.getItem(i);
            if (!Materials.plain(stack)) continue;
            String id = Materials.id(stack.getItem());
            int n = wanted(c, b, p, id);
            if (n <= 0) continue;
            if (inv instanceof ResidentInventory
                    || n > p.bag.getOrDefault(id, 0) && p.pack.room(stack) > 0) return true;
        }
        return false;
    }

    private static boolean pickup(
            ServerLevel w, Citizen worker, Building site, SupplyShelf.Storage shelf) {
        var p = worker.worker;
        var pos = shelf.getBlockPos();
        var post = worker.city.workplace(p);
        var aisle = post.origin.plus(0, 1, 0);
        p.activity = "Идёт к полке · " + site.kind.title;
        boolean inside =
                Math.abs(worker.getBlockX() - aisle.x()) <= 1
                        && Math.abs(worker.getBlockZ() - aisle.z()) <= 1
                        && worker.getBlockY() == aisle.y();
        if (!inside
                || worker.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > 10) {
            worker.approach(aisle, .84, .91);
            if (p.routeBlocked) p.activity = "Нет прохода к полке";
            return true;
        }
        worker.getNavigation().stop();
        // Recompute after the walk. Never reserve items that another builder took first.
        int moved = 0;
        var pack = ResidentInventory.of(w, p);
        for (int i = 0; i < shelf.getContainerSize(); i++) {
            ItemStack stack = shelf.getItem(i);
            if (!Materials.plain(stack)) continue;
            String id = Materials.id(stack.getItem());
            int missing = wanted(worker.city, site, p, id) - p.bag.getOrDefault(id, 0);
            int amount = Math.min(Math.min(missing, stack.getCount()), pack.room(stack));
            if (amount <= 0) continue;
            var parcel = shelf.removeItem(i, amount);
            Materials.insert(pack, parcel);
            moved += amount - parcel.getCount();
            if (!parcel.isEmpty()) Materials.putBack(w, pos, shelf, parcel);
        }
        if (moved > 0) {
            shelf.setChanged();
            p.shelfSite = site.id;
            p.shelfTarget = null;
            worker.animate(Motion.TRANSFER);
            worker.dress();
            p.activity = "Забирает с полки · " + moved + " шт.";
            return true;
        }
        return false;
    }

    private static boolean deliver(ServerLevel w, Citizen worker, Building site) {
        var p = worker.worker;
        var pack = ResidentInventory.of(w, p);
        if (!waiting(site) || !useful(worker.city, site, p, pack)) {
            p.shelfSite = 0;
            worker.dress();
            return false;
        }
        p.activity = "Несёт материалы · " + site.kind.title;
        var target = Operations.deliveryPoint(site);
        if (!worker.approach(target, 2.1, .98)) {
            if (p.routeBlocked) p.activity = "Нет пути к стройке";
            return true;
        }
        int got = Materials.intake(site, pack, pack.getContainerSize(), "");
        p.shelfSite = 0;
        if (got > 0) {
            if (site.remaining() == 0) worker.city.civic.operations.delivered(worker.city, site);
            else site.issue = "Строитель доставил " + got + " шт. · нужно ещё " + site.remaining();
            p.learn(1);
            worker.animate(Motion.TRANSFER);
        }
        worker.dress();
        return true;
    }

    static boolean work(Citizen worker, ServerLevel w) {
        var c = worker.city;
        var p = worker.worker;
        if (p.job != Job.BUILDER || !c.civic.enabled || p.deliverySite != 0 || !Tools.usable(c, p))
            return false;
        if (p.shelfSite != 0 && deliver(w, worker, c.plot(p.shelfSite))) return true;
        var active = c.civic.operations.work(c, p);
        if (active != null && active.delivery == Operations.DeliveryStage.READY) return false;
        if (c.queue.isEmpty() || worker.tickCount < p.nextShelfSearch) return false;
        var post = c.workplace(p);
        if (post == null) return false;
        var pack = ResidentInventory.of(w, p);
        List<SupplyShelf.Storage> available = null;
        for (var id : c.queue) {
            var site = c.plot(id);
            if (!waiting(site) || active != null && active != site || !Construction.loaded(w, site))
                continue;
            if (!p.bag.isEmpty() && useful(c, site, p, pack)) {
                p.shelfSite = site.id;
                return deliver(w, worker, site);
            }
            if (available == null) available = shelves(w, post);
            for (var shelf : available) {
                if (!useful(c, site, p, shelf)) continue;
                p.shelfTarget = new Point(shelf.getBlockPos());
                if (pickup(w, worker, site, shelf)) return true;
            }
        }
        p.shelfTarget = null;
        p.nextShelfSearch = worker.tickCount + 25;
        return false;
    }
}
