package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Felling follows a real tree inside the surveyed plot. Replanting follows the hall's biome. */
final class Forestry {
    private Forestry() {}

    static void reset(Person p) {
        p.treeRoot = null;
        p.trunk.clear();
        p.plantAt = null;
        p.seedCount = 0;
        p.sapling = "";
    }

    private static boolean ground(BlockState state) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.GRASS_BLOCKS)
                || state.is(MOSS_BLOCK)
                || state.is(PALE_MOSS_BLOCK)
                || state.is(MUD);
    }

    private static boolean usable(ServerLevel w, Colony c, Building b, BlockPos pos) {
        var q = new Point(pos);
        return Worksites.inside(b, q)
                && w.isLoaded(pos)
                && w.isInWorldBounds(pos)
                && w.getWorldBorder().isWithinBounds(pos)
                && !Terrain.protectedColumn(c, q.x(), q.z())
                && !c.civic.roadAt(q.x(), q.z())
                && !PlacedBlocks.get(w).marked(pos);
    }

    private static boolean claimed(Colony c, Person worker, Point q) {
        for (var other : c.people)
            if (other != worker
                    && (q.equals(other.workTarget)
                            || q.equals(other.treeRoot)
                            || q.equals(other.plantAt)
                            || other.trunk.contains(q))) return true;
        return false;
    }

    static boolean wood(BlockState state) {
        return SiteWorks.timber(state)
                || state.is(MANGROVE_ROOTS) && state.getFluidState().isEmpty();
    }

    private static boolean gather(ServerLevel w, Colony c, Building b, Person p, BlockPos base) {
        var trunk = w.getBlockState(base);
        if (!SiteWorks.timber(trunk)) return false;
        String id =
                net.minecraft.core.registries.BuiltInRegistries.BLOCK
                        .getKey(trunk.getBlock())
                        .getPath();
        if (id.startsWith("stripped_") || !id.endsWith("_log")) return false;
        var planting = base;
        boolean mangrove =
                trunk.is(MANGROVE_LOG) && w.getBlockState(base.below()).is(MANGROVE_ROOTS);
        if (mangrove) {
            // A branch one block above the central stem may also sit on a stilt root.
            // Start the job at the central column so its higher branches belong to one order.
            for (var side : Direction.Plane.HORIZONTAL) {
                var lower = base.below().relative(side);
                if (w.isLoaded(lower)
                        && w.getBlockState(lower).is(MANGROVE_LOG)
                        && w.getBlockState(lower.below()).is(MANGROVE_ROOTS)) return false;
            }
            for (int i = 0; i < 10; i++) {
                var below = w.getBlockState(planting.below());
                if (!below.isAir() && !below.is(MANGROVE_ROOTS)) break;
                planting = planting.below();
            }
        }
        if (!ground(w.getBlockState(planting.below()))
                || !usable(w, c, b, planting)
                || claimed(c, p, new Point(planting))) return false;
        // A 2 by 2 trunk belongs to one worker. Never include a neighbouring single tree in the
        // cut.
        List<BlockPos> roots = List.of(base);
        for (int dx : new int[] {1, -1})
            for (int dz : new int[] {1, -1}) {
                var group =
                        List.of(
                                base,
                                base.offset(dx, 0, 0),
                                base.offset(0, 0, dz),
                                base.offset(dx, 0, dz));
                if (group.stream()
                        .allMatch(
                                pos ->
                                        w.isLoaded(pos)
                                                && w.getBlockState(pos).is(trunk.getBlock())
                                                && w.getBlockState(pos.above()).is(trunk.getBlock())
                                                && ground(w.getBlockState(pos.below()))))
                    roots = group;
            }
        var wood = new LinkedHashSet<BlockPos>();
        for (var root : roots) {
            for (int up = 0; up < 36; up++) {
                var at = root.above(up);
                if (!w.isLoaded(at) || !w.getBlockState(at).is(trunk.getBlock())) break;
                if (!usable(w, c, b, at) || claimed(c, p, new Point(at))) return false;
                wood.add(at);
            }
        }
        // A savanna or cherry crown can bend diagonally. Never follow a branch down into
        // a separate rooted trunk. The search stays bounded even in a dense forest.
        var queue = new ArrayDeque<>(wood);
        var visited = new HashSet<>(wood);
        while (!queue.isEmpty() && wood.size() < 192) {
            var pos = queue.remove();
            for (var cursor : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
                if (cursor.getY() <= base.getY()
                        || cursor.getY() > base.getY() + 36
                        || Math.abs(cursor.getX() - base.getX()) > 6
                        || Math.abs(cursor.getZ() - base.getZ()) > 6
                        || !w.isLoaded(cursor)
                        || !w.getBlockState(cursor).is(trunk.getBlock())) continue;
                var q = cursor.immutable();
                if (!visited.add(q) || !usable(w, c, b, q) || claimed(c, p, new Point(q))) continue;
                var column = q;
                while (column.getY() > base.getY() - 8
                        && w.getBlockState(column.below()).is(trunk.getBlock()))
                    column = column.below();
                var support = w.getBlockState(column.below());
                boolean stiltBranch =
                        mangrove
                                && column.getY() == base.getY() + 1
                                && column.distManhattan(base) == 2;
                if (!wood.contains(column)
                        && (ground(support) || support.is(MANGROVE_ROOTS) && !stiltBranch))
                    continue;
                wood.add(q);
                queue.add(q);
            }
        }
        if (!queue.isEmpty()
                || wood.stream()
                        .sorted(Comparator.comparingInt((BlockPos at) -> at.getY()).reversed())
                        .noneMatch(at -> SiteWorks.naturalTree(w, at))) return false;
        if (mangrove) {
            // Elevated mangrove logs have a dry, branching root system under the trunk.
            // Waterlogged roots are left intact. The planting position is on soil below the trunk.
            for (var log : wood) if (log.getY() <= base.getY() + 1) queue.add(log);
            while (!queue.isEmpty() && wood.size() < 256) {
                var pos = queue.remove();
                for (var dir : Direction.values()) {
                    var q = pos.relative(dir);
                    if (Math.abs(q.getX() - base.getX()) > 6
                            || Math.abs(q.getZ() - base.getZ()) > 6
                            || q.getY() < planting.getY()
                            || q.getY() > base.getY()
                            || !w.isLoaded(q)
                            || !w.getBlockState(q).is(MANGROVE_ROOTS)
                            || !visited.add(q)
                            || !wood(w.getBlockState(q))
                            || !usable(w, c, b, q)
                            || claimed(c, p, new Point(q))) continue;
                    wood.add(q);
                    queue.add(q);
                }
            }
        }
        p.trunk.clear();
        for (var q : wood) p.trunk.add(new Point(q));
        p.trunk.sort(Comparator.comparingInt(Point::y).reversed());
        p.treeRoot = new Point(planting);
        return true;
    }

    private static boolean search(ServerLevel w, Colony c, Building b, Person p) {
        int area = Worksites.area(b);
        for (int i = 0; i < Math.min(area, 64); i++) {
            int index = Math.floorMod(b.fieldCursor++, area);
            var top = Worksites.column(w, b, index);
            if (top == null || !Worksites.openColumn(w, c, top)) continue;
            var at = top.pos().below();
            // The first solid block may be the crown of a tree, not the forest floor.
            for (int j = 0; j < 52 && w.isInWorldBounds(at); j++, at = at.below()) {
                var s = w.getBlockState(at);
                if (ground(s)) break;
                if (SiteWorks.timber(s)) {
                    var below = w.getBlockState(at.below());
                    if ((ground(below) || below.is(MANGROVE_ROOTS)) && gather(w, c, b, p, at))
                        return true;
                } else if (!s.isAir()
                        && !s.is(BlockTags.LEAVES)
                        && !s.is(MANGROVE_ROOTS)
                        && !s.canBeReplaced()) break;
            }
        }
        return false;
    }

    private static int spacing(Timber style) {
        return switch (style) {
            case CHERRY, MANGROVE, DARK_OAK, PALE_OAK -> 7;
            case SPRUCE, JUNGLE, ACACIA -> 6;
            default -> 5;
        };
    }

    /** Keep room for trunks and crowns, even when two workers reach the same patch. */
    private static boolean room(ServerLevel w, Colony c, Person p, BlockPos start, int size) {
        int gap = spacing(Timber.nursery(w, c)) / 2;
        for (var other : c.people)
            if (other != p
                    && other.plantAt != null
                    && other.plantAt.distance(new Point(start)) <= gap + 1) return false;
        int pad = size == 4 ? 1 : 0;
        for (int dx = -gap; dx <= gap + pad; dx++)
            for (int dz = -gap; dz <= gap + pad; dz++) {
                var foot = start.offset(dx, 0, dz);
                if (!w.isLoaded(foot)) return false;
                for (int dy = -1; dy <= 2; dy++) {
                    var state = w.getBlockState(foot.above(dy));
                    if (wood(state) || state.is(BlockTags.SAPLINGS) || state.is(MANGROVE_PROPAGULE))
                        return false;
                }
            }
        return true;
    }

    private static boolean nursery(ServerLevel w, Colony c, Building b, Person p) {
        var style = Timber.nursery(w, c);
        if (!(Materials.item(style.seed()) instanceof BlockItem seed)) return false;
        int size = style.seedlings() == 4 ? 2 : 1, step = spacing(style);
        int sx = Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1 - size,
                sz = Math.abs(b.zoneEnd.z() - b.zoneStart.z()) + 1 - size;
        if (sx < 0 || sz < 0) return false;
        int nx = 1 + sx / step, nz = 1 + sz / step;
        int x0 = Math.min(b.zoneStart.x(), b.zoneEnd.x()) + sx % step / 2;
        int z0 = Math.min(b.zoneStart.z(), b.zoneEnd.z()) + sz % step / 2;
        for (int i = 0; i < Math.min(nx * nz, 8); i++) {
            int index = Math.floorMod(b.nurseryCursor++, nx * nz);
            var root = Construction.surface(w, x0 + index % nx * step, z0 + index / nx * step);
            if (root == null || !usable(w, c, b, root.pos())) continue;
            p.plantAt = root;
            var cells = patch(w, c, b, p, seed, style.seedlings());
            if (cells.isEmpty()) {
                p.plantAt = null;
                continue;
            }
            p.plantAt = new Point(cells.getFirst());
            p.sapling = style.seed();
            p.seedCount = style.seedlings();
            p.activity = "Размечает посадки · " + style.planting();
            return true;
        }
        return false;
    }

    static Point find(ServerLevel w, Colony c, Building b, Person p) {
        if (p.treeRoot == null && !search(w, c, b, p)) {
            if (!nursery(w, c, b, p)) {
                p.activity = "Ищет деревья и свободную землю";
                p.blockedUntil = c.clock + 2;
            }
            return null;
        }
        while (!p.trunk.isEmpty()) {
            var q = p.trunk.getFirst();
            if (!usable(w, c, b, q.pos())) {
                reset(p);
                return null;
            }
            if (wood(w.getBlockState(q.pos()))) return q;
            p.trunk.removeFirst();
        }
        reset(p);
        return null;
    }

    static void cut(ServerLevel w, Colony c, Person p, Point target) {
        p.trunk.remove(target);
        if (!p.trunk.isEmpty()) return;
        p.plantAt = p.treeRoot;
        p.treeRoot = null;
        var style = Timber.nursery(w, c);
        p.sapling = style.seed();
        p.seedCount = style.seedlings();
    }

    private static boolean plantable(ServerLevel w, BlockPos at) {
        var s = w.getBlockState(at);
        if (!s.isAir() && !s.is(SHORT_GRASS) && !s.is(FERN)) return false;
        for (int i = 1; i <= 5; i++) {
            var above = w.getBlockState(at.above(i));
            if (!above.isAir() && !above.is(BlockTags.LEAVES) && !above.canBeReplaced())
                return false;
        }
        return true;
    }

    static List<BlockPos> patch(
            ServerLevel w, Colony c, Building b, Person p, BlockItem seed, int size) {
        var origin = p.plantAt.pos();
        for (int r = 0; r <= 2; r++)
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                    var corner = origin.offset(x, 0, z);
                    var positions =
                            size == 1
                                    ? List.of(corner)
                                    : List.of(
                                            corner,
                                            corner.east(),
                                            corner.south(),
                                            corner.east().south());
                    boolean ok = true;
                    for (var at : positions) {
                        if (!usable(w, c, b, at)
                                || claimed(c, p, new Point(at))
                                || !plantable(w, at)
                                || !seed.getBlock().defaultBlockState().canSurvive(w, at)) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok && room(w, c, p, corner, size)) return positions;
                }
        return List.of();
    }

    private static int groundSeeds(
            Citizen worker, ServerLevel w, Building b, Item sap, int missing) {
        if (missing < 1) return 0;
        var p = worker.worker;
        ItemEntity closest = null;
        for (var e :
                w.getEntitiesOfClass(
                        ItemEntity.class,
                        new AABB(p.plantAt.pos()).inflate(6, 4, 6),
                        i ->
                                i.isAlive()
                                        && i.getItem().is(sap)
                                        && Materials.plain(i.getItem())
                                        && Worksites.inside(b, new Point(i.blockPosition())))) {
            if (worker.distanceToSqr(e) > 9) {
                if ((closest == null || worker.distanceToSqr(closest) > worker.distanceToSqr(e))
                        && e.getY() <= p.plantAt.y() + 2
                        && ResidentInventory.of(w, p).room(e.getItem()) > 0) closest = e;
                continue;
            }
            int n =
                    Math.min(
                            Math.min(missing, e.getItem().getCount()),
                            ResidentInventory.of(w, p).room(e.getItem()));
            if (n <= 0) continue;
            var stack = e.getItem().copy();
            ResidentInventory.collect(w, p, stack.split(n));
            if (stack.isEmpty()) e.discard();
            else e.setItem(stack);
            missing -= n;
            if (missing == 0) break;
        }
        if (missing > 0 && closest != null && !p.routeBlocked) {
            worker.approach(new Point(closest.blockPosition()), 1.75, 1.0);
            if (!p.routeBlocked) {
                p.activity = "Собирает саженцы · " + Timber.nursery(w, worker.city).title;
                return -1;
            }
        }
        return missing;
    }

    static void plant(Citizen worker, ServerLevel w, Building b) {
        var p = worker.worker;
        var c = worker.city;
        var style = Timber.nursery(w, c);
        p.sapling = style.seed();
        p.seedCount = style.seedlings();
        var sap = Materials.item(p.sapling);
        if (!Worksites.inside(b, p.plantAt) || !(sap instanceof BlockItem seed)) {
            reset(p);
            p.returning = !p.bag.isEmpty();
            return;
        }
        if (!w.isLoaded(p.plantAt.pos())) {
            p.plantAt = null;
            p.blockedUntil = c.clock + 5;
            p.activity = "Ждёт загрузки участка";
            return;
        }
        var pack = ResidentInventory.of(w, p);
        int missing = groundSeeds(worker, w, b, sap, p.seedCount - pack.plainCount(sap));
        if (missing < 0) return;
        if (missing > 0) {
            var bin = Materials.bin(w, b);
            if (bin == null) {
                p.activity = "Восстанови бочку лесопилки";
                return;
            }
            if (!worker.approach(b.bin, 2.4, .95)) {
                p.activity = "За саженцами · " + style.title;
                return;
            }
            for (int i = 0; i < pack.getContainerSize(); i++) {
                var held = pack.getItem(i);
                if (!held.isEmpty() && !held.is(sap)) Materials.insert(bin, held);
            }
            pack.setChanged();
            p.nextUnload = 0;
            for (int i = 0; i < bin.getContainerSize() && missing > 0; i++) {
                var stack = bin.getItem(i);
                if (!stack.is(sap) || !Materials.plain(stack)) continue;
                int n =
                        Math.min(
                                Math.min(
                                        stack.getCount(),
                                        Math.max(missing, 8 - pack.plainCount(sap))),
                                pack.room(stack));
                if (n > 0) {
                    ResidentInventory.collect(w, p, bin.removeItem(i, n));
                    bin.setChanged();
                    missing -= n;
                }
            }
            if (missing > 0) {
                if (search(w, c, b, p)) {
                    p.plantAt = null;
                    p.activity = "Продолжает рубку · в бочку нужны саженцы";
                    return;
                }
                p.activity = "Ждёт саженцы · " + style.title + " × " + missing;
                p.blockedUntil = c.clock + 3;
                return;
            }
        }
        var cells = patch(w, c, b, p, seed, p.seedCount);
        if (cells.isEmpty()) {
            p.plantAt = null;
            p.returning = !p.bag.isEmpty();
            p.activity =
                    p.seedCount == 4 ? "Освободи ровную площадку 2×2" : "Нет земли под саженец";
            p.blockedUntil = c.clock + 5;
            return;
        }
        if (!worker.approach(new Point(cells.getFirst()), 2.8, .96)) {
            p.activity = "Возвращается с саженцами";
            if (p.pos.equals(p.stalledPos)) {
                if (++p.stalled > 45) {
                    reset(p);
                    p.stalled = 0;
                    p.activity = "Нет прохода к месту посадки";
                }
            } else {
                p.stalled = 0;
                p.stalledPos = p.pos;
            }
            return;
        }
        // Validate the whole patch first and charge only a completed planting.
        if (pack.plainCount(sap) < cells.size()) return;
        for (var pos : cells)
            if (!WorkReach.near(worker, pos)) {
                worker.approach(new Point(pos), 1.25, .98);
                return;
            }
        var placed = new ArrayList<BlockPos>();
        for (var pos : cells) {
            if (plantable(w, pos) && w.setBlock(pos, seed.getBlock().defaultBlockState(), 3)) {
                placed.add(pos);
            } else {
                for (var old : placed)
                    if (w.getBlockState(old).is(seed.getBlock())) w.removeBlock(old, false);
                return;
            }
        }
        for (var pos : cells) pack.use(sap);
        worker.planting(sap);
        p.activity = "Посадка · " + style.title;
        reset(p);
        p.returning = p.carried() > pack.plainCount(sap);
    }
}
