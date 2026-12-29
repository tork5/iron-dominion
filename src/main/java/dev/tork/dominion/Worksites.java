package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * A work order describes a bounded patch of loaded terrain. No chunk tickets, synthetic ore or
 * passive timber.
 */
public final class Worksites {
    private Worksites() {}

    public static boolean inside(Building b, Point p) {
        var a = b.zoneStart;
        var z = b.zoneEnd;
        return a != null
                && z != null
                && p.x() >= Math.min(a.x(), z.x())
                && p.x() <= Math.max(a.x(), z.x())
                && p.z() >= Math.min(a.z(), z.z())
                && p.z() <= Math.max(a.z(), z.z());
    }

    static boolean areaPost(Building b) {
        return b != null && (b.kind == Kind.MILL || b.kind == Kind.FARM || b.kind == Kind.FIELD);
    }

    static String clearZone(ServerLevel w, Colony c, Building b) {
        if (!areaPost(b) || b.pending() || !b.active()) return "Нет рабочего участка";
        resize(w, c, b, null, null);
        c.log(b.kind.title + " №" + b.id + " · разметка снята");
        return "";
    }

    static String zone(ServerPlayer actor, Colony c, Building b, Point first, Point last) {
        var w = actor.level();
        if (!areaPost(b) || !b.active() || b.pending())
            return "Выбери лесопилку, дом фермера или ферму";
        if (w != w.getServer().overworld()
                || first == null
                || last == null
                || !last.equals(Construction.aim(actor, c.civic.overhead ? 64 : 16)))
            return "Укажи второй угол участка";
        // Only X/Z belong to an order. Surface heights are resolved when the worker visits.
        var left =
                new Point(
                        Math.min(first.x(), last.x()), b.origin.y(), Math.min(first.z(), last.z()));
        var right =
                new Point(
                        Math.max(first.x(), last.x()), b.origin.y(), Math.max(first.z(), last.z()));
        int reach = 24 + 4 * b.tier;
        if (!w.isInWorldBounds(left.pos())
                || !w.isInWorldBounds(right.pos())
                || Math.hypot(
                                Math.max(
                                        Math.abs((long) left.x() - b.origin.x()),
                                        Math.abs((long) right.x() - b.origin.x())),
                                Math.max(
                                        Math.abs((long) left.z() - b.origin.z()),
                                        Math.abs((long) right.z() - b.origin.z())))
                        > reach + .49)
            return "Весь участок должен быть не дальше " + reach + " м от рабочего здания";
        int dx = right.x() - left.x() + 1, dz = right.z() - left.z() + 1;
        if (dx * dz > 1024 || dx > 40 || dz > 40)
            return "Предел участка · 1024 столбца, до 40 по стороне";
        if (b.kind == Kind.MILL && Timber.nursery(w, c).seedlings() == 4 && (dx < 2 || dz < 2))
            return "Для этого леса нужен участок хотя бы 2×2";
        int free = 0;
        for (int x = left.x(); x <= right.x(); x++)
            for (int z = left.z(); z <= right.z(); z++) {
                var test = new BlockPos(x, b.origin.y(), z);
                if (c.hall().origin.distance(new Point(test)) > c.radius()
                        || !w.isLoaded(test)
                        || !actor.mayInteract(w, test)
                        || !w.getWorldBorder().isWithinBounds(test))
                    return "Отметь доступную территорию своей колонии";
                if (Terrain.protectedColumn(c, x, z) || c.civic.roadAt(x, z)) continue;
                for (var other : c.plots)
                    if (other != b && inside(other, new Point(test)))
                        return "Участок занят · " + other.kind.title + " №" + other.id;
                free++;
            }
        if (free == 0) return "Вся площадь занята постройками или дорогами";
        resize(w, c, b, left, right);
        c.log(
                b.kind.title
                        + " №"
                        + b.id
                        + " · участок "
                        + dx
                        + "×"
                        + dz
                        + " от "
                        + left.x()
                        + " / "
                        + left.z()
                        + (free < dx * dz ? " · пропуск занятых мест" : ""));
        return "";
    }

    private static void resize(ServerLevel w, Colony c, Building b, Point left, Point right) {
        b.zoneStart = left;
        b.zoneEnd = right;
        b.fieldCursor = 0;
        b.nurseryCursor = 0;
        for (var p : c.people)
            if (p.workplace == b.id
                    || b.kind == Kind.FIELD && b.farmhouse != 0 && p.workplace == b.farmhouse) {
                reset(w, p);
                Forestry.reset(p);
                p.blockedUntil = 0;
                p.stalled = 0;
                if (!p.bag.isEmpty()) p.returning = true;
            }
    }

    static Point column(ServerLevel w, Building b, int index) {
        int width = Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1;
        int x = Math.min(b.zoneStart.x(), b.zoneEnd.x()) + index % width;
        int z = Math.min(b.zoneStart.z(), b.zoneEnd.z()) + index / width;
        return Construction.surface(w, x, z);
    }

    static int area(Building b) {
        if (b.zoneStart == null || b.zoneEnd == null) return 0;
        return (Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1)
                * (Math.abs(b.zoneEnd.z() - b.zoneStart.z()) + 1);
    }

    static boolean openColumn(ServerLevel w, Colony c, Point q) {
        return w.isInWorldBounds(q.pos())
                && w.isLoaded(q.pos())
                && w.getWorldBorder().isWithinBounds(q.pos())
                && !Terrain.protectedColumn(c, q.x(), q.z())
                && !c.civic.roadAt(q.x(), q.z());
    }

    static void reset(ServerLevel w, Person p) {
        if (p.workTarget != null
                && p.entity != null
                && w.getEntity(p.entity) instanceof Citizen citizen)
            w.destroyBlockProgress(citizen.getId(), p.workTarget.pos(), -1);
        p.workTarget = null;
        p.mining = 0;
    }

    static void inspectBins(ServerLevel w, Colony c) {
        for (var b : c.plots) {
            if (b.bin == null) continue;
            var bin = Materials.bin(w, b);
            if (!w.isLoaded(b.bin.pos())) continue;
            b.inventory.clear();
            if (b.kind == Kind.BUILDER) {
                b.shelfCount = 0;
                for (var shelf : BuilderSupply.shelves(w, b))
                    for (int j = 0; j < shelf.getContainerSize(); j++)
                        b.shelfCount += shelf.getItem(j).getCount();
            }
            if (bin == null) continue;
            for (int i = 0; i < bin.getContainerSize(); i++) {
                var stack = bin.getItem(i);
                if (!stack.isEmpty())
                    b.inventory.merge(
                            Materials.id(stack.getItem()), stack.getCount(), Integer::sum);
            }
        }
    }

    static boolean physical(Job job) {
        return job == Job.MINER || job == Job.LOGGER || job == Job.FARMER;
    }

    static boolean unload(ServerLevel w, Citizen worker, Building post) {
        var p = worker.worker;
        var bin = Materials.bin(w, post);
        if (bin == null) {
            p.activity = "Восстанови бочку в здании";
            return true;
        }
        p.activity = "Несёт добычу · " + p.carried() + " шт.";
        if (!Husbandry.atBin(worker, post)) return true;
        ResidentInventory.of(w, p).unload(bin);
        if (!p.bag.isEmpty()) {
            p.activity = "Бочка заполнена · освободи место";
            return true;
        }
        post.lastHarvest = worker.city.clock;
        p.returning = false;
        p.nextUnload = 0;
        worker.animate(Motion.TRANSFER);
        p.activity = "Добыча в бочке";
        return true;
    }

    static boolean work(Citizen worker, ServerLevel w) {
        var p = worker.worker;
        var c = worker.city;
        if (!physical(p.job) && p.job != Job.BUILDER) return false;
        var b = c.workplace(p);
        if (b == null || (!b.active() && p.job != Job.BUILDER)) {
            p.activity = "Нет рабочего здания";
            return true;
        }
        if (p.job == Job.LOGGER
                && Tools.usable(c, p)
                && p.plantAt != null
                && !b.pending()
                && !c.civic.storm
                && !c.night) {
            if (p.blockedUntil <= c.clock) Forestry.plant(worker, w, b);
            return true;
        }

        if (p.job != Job.BUILDER
                && !p.bag.isEmpty()
                && (p.returning
                        || p.carried() >= 12 + 4 * b.tier
                        || !Tools.usable(c, p)
                        || p.nextUnload > 0 && c.clock >= p.nextUnload && p.treeRoot == null)) {
            p.returning = true;
            return unload(w, worker, b);
        }
        if (!Tools.usable(c, p)) {
            p.activity = "Нужно выдать · " + Tools.describe(p.job, Tools.limit(c, p));
            if (p.job != Job.BUILDER || b.active()) worker.walk(b.door(), .78);
            return true;
        }
        if (p.job == Job.BUILDER) return false;
        if (b.pending() || c.civic.storm || c.night) {
            p.activity = "Ждёт возобновления работ";
            worker.walk(b.door(), .83);
            return true;
        }
        if (p.job == Job.MINER) return Minework.start(worker, w, b);
        if (p.job == Job.LOGGER && b.zoneStart == null) {
            p.activity = "Выдели участок в разделе «Постройки»";
            worker.walk(b.door(), .84);
            return true;
        }
        if (p.blockedUntil > c.clock) return true;
        if (p.workTarget == null) {
            p.workTarget =
                    switch (p.job) {
                        case LOGGER -> Forestry.find(w, c, b, p);
                        case FARMER -> crop(w, c, b, p);
                        default -> null;
                    };
            p.mining = 0;
            if (p.workTarget == null) {
                if (p.plantAt != null) return true;
                if (!p.bag.isEmpty()) p.returning = true;
                else if (p.blockedUntil <= c.clock) {
                    p.activity =
                            p.job == Job.LOGGER
                                    ? "Нет подходящих деревьев"
                                    : p.job == Job.FARMER ? "Урожай зреет" : "Нет задания";
                    p.blockedUntil = c.clock + 5;
                }
                return true;
            }
        }
        var target = p.workTarget;
        var at = target.pos();
        if (!w.isLoaded(at) || !w.getWorldBorder().isWithinBounds(at)) {
            if (p.job == Job.FARMER) reset(w, p);
            return true;
        }
        var state = w.getBlockState(at);
        if (p.job == Job.FARMER && Tillage.selected(c, b, target)) {
            if (!Tillage.ripe(state)) return Tillage.plant(worker, w, b, target);
        }
        if (!valid(w, c, b, p, target, state)) {
            reset(w, p);
            return true;
        }
        var stand = p.job == Job.LOGGER ? p.treeRoot : target;
        if (stand == null) {
            reset(w, p);
            return true;
        }
        double reach = 2.9;
        boolean inReach =
                p.job == Job.LOGGER
                        ? worker.reach.request(w, at, null)
                        : p.job == Job.FARMER
                                ? walkRow(worker, w, b, target)
                                : worker.approach(stand, reach, .93);
        if (!inReach) {
            p.activity = "Идёт к месту работы";
            if (p.pos.equals(p.stalledPos)) p.stalled++;
            else {
                p.stalled = 0;
                p.stalledPos = p.pos;
            }
            if (p.stalled > 46) {
                p.stalled = 0;
                p.activity = "Нет пути · " + stand.coords();
                p.blockedUntil = c.clock + 8;
                reset(w, p);
                Forestry.reset(p);
            }
            return true;
        }
        p.stalled = 0;
        if (!WorkReach.near(worker, at)) {
            p.activity = p.job == Job.MINER ? "Спускается в шахту" : "Подходит к блоку";
            worker.approach(stand, .84, .83);
            return true;
        }
        return stroke(worker, w, b, target, state);
    }

    static boolean stroke(
            Citizen worker, ServerLevel w, Building b, Point target, BlockState state) {
        var p = worker.worker;
        var c = worker.city;
        var at = target.pos();
        var held = Tools.stack(w, p);
        if (held.isEmpty()) {
            p.activity = "Нужен инструмент";
            return true;
        }
        if (state.requiresCorrectToolForDrops() && !held.isCorrectToolForDrops(state)) {
            p.activity = "Нужна кирка прочнее · " + target.coords();
            p.blockedUntil = c.clock + 5;
            return true;
        }
        p.activity =
                switch (p.job) {
                    case LOGGER -> "Рубит дерево";
                    case FARMER -> "Собирает урожай";
                    default -> "Прокладывает шахту";
                };
        worker.getLookControl().setLookAt(at.getX() + .5, at.getY() + .5, at.getZ() + .5, 45, 45);
        Motion stroke =
                switch (p.job) {
                    case MINER -> Motion.MINE;
                    case LOGGER -> Motion.CHOP;
                    default -> Motion.HOE;
                };
        double speed = p.harvestPace(p.job) * (c.civic.wet ? .86 : 1);
        if (p.job == Job.LOGGER && c.civic.unlocked.contains(Civic.Upgrade.LOG_FAST)) speed *= 1.05;
        int ticks =
                (int)
                        Math.clamp(
                                Math.ceil(
                                        (8 + Math.max(0, state.getDestroySpeed(w, at)) * 21)
                                                / Math.sqrt(
                                                        Math.max(1, held.getDestroySpeed(state)))
                                                / speed),
                                8,
                                110);
        p.mining += 5;
        w.destroyBlockProgress(worker.getId(), at, Math.min(9, p.mining * 10 / ticks));
        if (p.mining < ticks) {
            // Decisions are five ticks apart. Wind up on the last decision before impact.
            int left = (ticks - p.mining + 4) / 5;
            if ((left & 1) == 1) worker.animate(stroke);
            return true;
        }
        var drops = Block.getDrops(state, w, at, null, worker, held);
        if (WorkReach.near(worker, at) && w.destroyBlock(at, false, worker)) {
            worker.contact(stroke, Items.AIR);
            if (p.job == Job.FARMER && state.getBlock() instanceof CropBlock crop) {
                harvest(worker, w, at, crop, drops);
                FarmLinks.harvested(c, b, target);
            } else {
                for (var stack : drops) ResidentInventory.collect(w, p, stack);
            }
            if (p.nextUnload == 0) p.nextUnload = c.clock + 24;
            if (p.job == Job.LOGGER) {
                if (SiteWorks.timber(state)
                        && c.civic.unlocked.contains(Civic.Upgrade.LOG_EXTRA)
                        && w.getRandom().nextInt(100) == 0
                        && !drops.isEmpty())
                    ResidentInventory.collect(w, p, drops.getFirst().copyWithCount(1));
                Forestry.cut(w, c, p, target);
            }
            Tools.wear(w, c, p);
            p.learn(2);
            if (p.job == Job.LOGGER && p.plantAt != null) Forestry.plant(worker, w, b);
        }
        reset(w, p);
        return true;
    }

    /** Replant using a real seed before applying the seasonal factor to edible produce only. */
    static void harvest(
            Citizen worker, ServerLevel w, BlockPos at, CropBlock crop, List<ItemStack> drops) {
        var c = worker.city;
        var p = worker.worker;
        Item seed = Tillage.seed(crop);
        Item food = crop == WHEAT ? Items.WHEAT : crop == BEETROOTS ? Items.BEETROOT : seed;
        var seedDrop =
                drops.stream()
                        .filter(s -> s.is(seed) && Materials.plain(s))
                        .findFirst()
                        .orElse(ItemStack.EMPTY);
        var pack = ResidentInventory.of(w, p);
        var planting = crop.getStateForAge(0);
        if ((!seedDrop.isEmpty() || pack.plainCount(seed) > 0)
                && w.getBlockState(at).isAir()
                && WorkReach.near(worker, at)
                && planting.canSurvive(w, at)
                && w.setBlock(at, planting, 3)) {
            worker.planting(seed);
            if (!seedDrop.isEmpty()) seedDrop.shrink(1);
            else pack.use(seed);
        }
        int edible = 0;
        for (var stack : drops) {
            if (stack.is(food) && Materials.plain(stack)) edible += stack.getCount();
            else ResidentInventory.collect(w, p, stack);
        }
        if (edible == 0) return;
        if (c.tech.contains(Tech.AGRICULTURE) && w.getRandom().nextBoolean()) edible++;
        int gathered = c.civic.harvestBonus(Job.FARMER, edible, c.clock, p.id);
        if (gathered > 0) ResidentInventory.collect(w, p, new ItemStack(food, gathered));
    }

    private static boolean valid(
            ServerLevel w, Colony c, Building b, Person p, Point target, BlockState s) {
        if (s.isAir()
                || s.hasBlockEntity()
                || !s.getFluidState().isEmpty()
                || PlacedBlocks.get(w).marked(target.pos())) return false;
        if (p.job == Job.FARMER)
            return (FarmLinks.contains(c, b, target)
                            || Tillage.selected(c, b, target) && openColumn(w, c, target))
                    && Tillage.ripe(s);
        if (!inside(b, target)
                || Terrain.protectedColumn(c, target.x(), target.z())
                || c.civic.roadAt(target.x(), target.z())) return false;
        if (p.job == Job.LOGGER)
            return Forestry.wood(s) && p.treeRoot != null && p.trunk.contains(target);
        return false;
    }

    static boolean taken(Colony c, Person p, Point point) {
        return c.people.stream()
                .anyMatch(
                        other ->
                                other != p
                                        && (point.equals(other.workTarget)
                                                || point.equals(other.treeRoot)));
    }

    /**
     * Enter the plot through its front, never path to a crop through the fence. Each row is within
     * reach from the paved aisle, avoiding trampling the tilled soil.
     */
    private static boolean walkRow(Citizen worker, ServerLevel w, Building home, Point q) {
        if (Tillage.selected(worker.city, home, q)) return Tillage.approach(worker, q);
        for (var bed : FarmLinks.gardens(worker.city, home)) {
            if (!bed.contains(q.x(), q.z())) continue;
            var center = bed.origin;
            var gate = center.local(bed.turn, 0, 1, 4);
            var inside = center.local(bed.turn, 0, 1, 3);
            var approach = bed.door();
            boolean within =
                    Math.abs(worker.getX() - center.x() - .5) < 3.8
                            && Math.abs(worker.getZ() - center.z() - .5) < 3.8;
            if (!within) {
                double distance = worker.distanceToSqr(gate.x() + .5, gate.y(), gate.z() + .5);
                if (distance > 2.65 * 2.65) {
                    worker.approach(approach, .78, .96);
                    return false;
                }
                var state = w.getBlockState(gate.pos());
                var open =
                        net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
                if (state.getBlock() instanceof FenceGateBlock
                        && !state.getValue(open)
                        && !PlacedBlocks.get(w).marked(gate.pos()))
                    w.setBlock(gate.pos(), state.setValue(open, true), 3);
                worker.approach(inside, .7, .92);
                return false;
            }
            var row =
                    (bed.turn & 1) == 0
                            ? new Point(center.x(), q.y(), q.z())
                            : new Point(q.x(), q.y(), center.z());
            return worker.approach(row, 1.3, .91) && WorkReach.near(worker, q.pos());
        }
        return false;
    }

    private static Point crop(ServerLevel w, Colony c, Building home, Person p) {
        var beds = FarmLinks.gardens(c, home);
        int start = 0;
        for (int i = 0; i < beds.size(); i++) if (beds.get(i).id == home.harvestSite) start = i;
        for (int i = 0; i < beds.size(); i++) {
            var bed = beds.get((start + i) % beds.size());
            var target = (!bed.nativeFirst) ? Tillage.find(w, c, home, bed, p) : null;
            if (target == null) target = ripe(w, c, bed, p);
            if (target == null && bed.nativeFirst) target = Tillage.find(w, c, home, bed, p);
            if (target != null) return target;
        }
        return null;
    }

    private static Point ripe(ServerLevel w, Colony c, Building b, Person p) {
        Point best = null;
        int dist = Integer.MAX_VALUE;
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                var q = b.origin.local(b.turn, x, 1, z);
                if (!w.isLoaded(q.pos())) continue;
                var s = w.getBlockState(q.pos());
                if (!Tillage.ripe(s) || PlacedBlocks.get(w).marked(q.pos()) || taken(c, p, q))
                    continue;
                if (q.distance(p.pos) < dist) {
                    dist = q.distance(p.pos);
                    best = q;
                }
            }
        return best;
    }
}
