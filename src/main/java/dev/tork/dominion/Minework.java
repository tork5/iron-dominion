package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** Walkable switchbacks under the mine. Each node has a single route back to the entrance. */
final class Minework {
    private static final int[][] STAIRS = {
        {0, 0}, {1, 0}, {1, -1}, {1, -2}, {0, -2}, {-1, -2}, {-1, -1}, {-1, 0}
    };

    private Minework() {}

    static List<Architecture.Voxel> opened(Building b, List<Architecture.Voxel> plan) {
        var skip = new HashSet<BlockPos>();
        for (int i = 0; i < Math.min(3, b.shaftMouth); i++)
            skip.add(new Point(0, 0, 0).local(b.turn, STAIRS[i][0], 0, STAIRS[i][1]).pos());
        return plan.stream().filter(v -> !skip.contains(v.offset())).toList();
    }

    record Cell(Point pos, int parent, int floor, int arm) {}

    static final class Layout {
        final ArrayList<Cell> path = new ArrayList<>();
        final int levels;
        final int turn, tier;
        final Point origin;

        Layout(Building b) {
            turn = b.turn;
            tier = b.tier;
            origin = b.origin;
            levels =
                    switch (b.tier) {
                        case 1 -> 2;
                        case 2 -> 4;
                        case 3 -> 7;
                        case 4 -> 11;
                        default -> Math.max(1, (origin.y() + 64) / 8);
                    };
            path.add(new Cell(origin.local(turn, 0, 1, 1), -1, 0, 0));
            int parent = 0;
            for (int floor = 1; floor <= levels; floor++) {
                for (int s = 0; s < 8; s++) {
                    int[] xy = STAIRS[s];
                    path.add(
                            new Cell(
                                    origin.local(turn, xy[0], 8 - floor * 8 - s, xy[1]),
                                    parent,
                                    floor,
                                    0));
                    parent = path.size() - 1;
                }
                int junction = parent;
                for (int z = 1; z <= 3; z++) {
                    path.add(
                            new Cell(origin.local(turn, -1, 1 - floor * 8, z), junction, floor, 0));
                    junction = path.size() - 1;
                }
                // Do not reorder or lengthen old arms upon upgrading a mine.
                for (int arm : new int[] {-1, 1}) {
                    int last = junction;
                    for (int step = 1; step <= Math.min(14, 5 + floor); step++) {
                        path.add(
                                new Cell(
                                        origin.local(turn, -1 + arm * step, 1 - floor * 8, 3),
                                        last,
                                        floor,
                                        arm));
                        last = path.size() - 1;
                    }
                }
            }
        }

        int next(int from, int to) {
            if (from == to) return from;
            if (from > to) return path.get(from).parent;
            for (int i = to; i > from; i = path.get(i).parent)
                if (path.get(i).parent == from) return i;
            return path.get(from).parent;
        }
    }

    static Layout plan(Building b) {
        if (b.galleries == null
                || b.galleries.tier != b.tier
                || b.galleries.turn != b.turn
                || !b.galleries.origin.equals(b.origin)) b.galleries = new Layout(b);
        return b.galleries;
    }

    static String summary(Building b) {
        if (b.tier == 0) return "Вход внутри. Шахтёру нужна кирка.";
        var layout = plan(b);
        int n = Math.clamp(b.tunnel, 0, layout.path.size() - 1);
        var at = layout.path.get(n);
        return "Ярус "
                + Math.max(1, at.floor)
                + " из "
                + layout.levels
                + " · глубина "
                + Math.max(0, b.origin.y() - at.pos.y())
                + " м"
                + (n == layout.path.size() - 1 ? " · пройдено" : "");
    }

    static boolean start(Citizen worker, ServerLevel w, Building b) {
        var p = worker.worker;
        if (b.legacy) {
            p.activity = "Обнови старое здание шахты";
            return true;
        }
        if (p.blockedUntil > worker.city.clock) return true;
        var layout = plan(b);
        if (b.tunnel >= layout.path.size() - 1) {
            p.activity =
                    b.tier == 5
                            ? "Шахта пройдена до коренной породы"
                            : "Ярусы пройдены · улучши шахту";
            return true;
        }
        if (worker.getY() > b.origin.y() + 2.1
                && b.contains(worker.getBlockX(), worker.getBlockZ())) {
            p.activity = "Спускается ко входу в шахту";
            worker.reach.leaveTower(w, b);
            return true;
        }
        Point start = layout.path.getFirst().pos;
        if (!b.contains(worker.getBlockX(), worker.getBlockZ()) && p.pos.distance(b.door()) > 2) {
            p.activity = "К входу в шахту";
            worker.approach(b.door(), .82, 1);
            return true;
        }
        p.activity = "Заходит в шахту";
        if (!worker.approach(start, .66, .85)) return true;
        p.mineBase = b.id;
        p.mineNode = 0;
        p.stalled = 0;
        Worksites.reset(w, p);
        return true;
    }

    private static boolean insideWorld(ServerLevel w, BlockPos pos) {
        return w.isInWorldBounds(pos) && w.isLoaded(pos) && w.getWorldBorder().isWithinBounds(pos);
    }

    private static boolean allowed(ServerLevel w, Colony c, Building b, BlockPos q, BlockState s) {
        if (!insideWorld(w, q)
                || q.getY() >= b.origin.y()
                || s.hasBlockEntity()
                || !s.getFluidState().isEmpty()
                || PlacedBlocks.get(w).marked(q)
                || s.getDestroySpeed(w, q) < 0) return false;
        if (!(SiteWorks.raw(s)
                || s.is(BlockTags.ORES)
                || s.is(COBBLESTONE)
                        && b.contains(q.getX(), q.getZ())
                        && q.getY() >= b.origin.y() - 5
                || s.is(TUFF)
                || s.is(CALCITE)
                || s.is(DRIPSTONE_BLOCK))) return false;
        for (var site : c.plots)
            if (site != b && site.contains(q.getX(), q.getZ()) && q.getY() >= site.origin.y() - 5)
                return false;
        for (var side : Direction.values()) {
            BlockPos neighbor = q.relative(side);
            if (!insideWorld(w, neighbor)) return false;
            BlockState border = w.getBlockState(neighbor);
            if (!border.getFluidState().isEmpty()
                    || side == Direction.UP && border.getBlock() instanceof FallingBlock)
                return false;
        }
        return w.getEntitiesOfClass(
                        LivingEntity.class,
                        new AABB(q.above()),
                        e -> e.isAlive() && !e.isSpectator())
                .isEmpty();
    }

    private static void hold(Citizen worker, ServerLevel w, String why) {
        var p = worker.worker;
        Worksites.reset(w, p);
        p.returning = true;
        p.activity = why;
        p.blockedUntil = worker.city.clock + 12;
    }

    private static boolean mine(Citizen worker, ServerLevel w, Building b, BlockPos at) {
        var p = worker.worker;
        var c = worker.city;
        var state = w.getBlockState(at);
        var stack = Tools.stack(w, p);
        if (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)) {
            hold(worker, w, "Нужна кирка прочнее · " + new Point(at).coords());
            return false;
        }
        if (!WorkReach.near(worker, at)) {
            hold(worker, w, "Нет доступа к забою · " + new Point(at).coords());
            return false;
        }
        var point = new Point(at);
        if (!point.equals(p.workTarget)) {
            Worksites.reset(w, p);
            if (Worksites.taken(c, p, point)) {
                p.activity = "Ждёт у забоя";
                return false;
            }
            p.workTarget = point;
        }
        Worksites.stroke(worker, w, b, point, state);
        return w.getBlockState(at).isAir();
    }

    private static void dig(Citizen worker, ServerLevel w, Building b, Cell next) {
        var c = worker.city;
        var p = worker.worker;
        if (b.asBuilt == Architecture.Edition.V08 && b.shaftMouth < 3) {
            var cell = STAIRS[b.shaftMouth];
            var at = b.origin.local(b.turn, cell[0], 0, cell[1]).pos();
            var state = w.getBlockState(at);
            if (!state.isAir()) {
                boolean expected =
                        b.existing(c.color).stream()
                                .anyMatch(
                                        v ->
                                                b.origin.pos().offset(v.offset()).equals(at)
                                                        && state.is(v.state().getBlock()));
                if (!expected || state.hasBlockEntity() || PlacedBlocks.get(w).marked(at)) {
                    hold(worker, w, "Занят вход в шахту · " + new Point(at).coords());
                    return;
                }
                if (!mine(worker, w, b, at)) return;
            }
            b.shaftMouth++;
            Construction.inspect(w, b, c.color);
            return;
        }
        var foot = next.pos.pos();
        BlockPos floor = foot.below();
        if (!insideWorld(w, floor) || !insideWorld(w, foot.above(2))) {
            hold(worker, w, "Граница шахты · " + next.pos.coords());
            return;
        }
        if (!w.getBlockState(floor).isFaceSturdy(w, floor, Direction.UP)
                || !w.getBlockState(floor).getFluidState().isEmpty()) {
            skipOrWait(worker, w, b, next, "Обрыв или вода");
            return;
        }
        // Three high leaves jump clearance on the staircase.
        for (int dy = 2; dy >= 0; dy--) {
            var at = foot.above(dy);
            var state = w.getBlockState(at);
            if (state.isAir()) continue;
            if (!allowed(w, c, b, at, state)) {
                skipOrWait(worker, w, b, next, "Опасный или защищённый блок");
                return;
            }
            mine(worker, w, b, at);
            return;
        }
        if (next.arm != 0) {
            for (var side : Direction.Plane.HORIZONTAL)
                for (int y = 0; y < 2; y++) {
                    var at = foot.above(y).relative(side);
                    if (!insideWorld(w, at)) continue;
                    var state = w.getBlockState(at);
                    if (state.is(BlockTags.ORES)
                            && allowed(w, c, b, at, state)
                            && Tools.stack(w, p).isCorrectToolForDrops(state)
                            && WorkReach.near(worker, at)) {
                        mine(worker, w, b, at);
                        return;
                    }
                }
        }
        Worksites.reset(w, p);
        b.tunnel++;
    }

    private static void skipOrWait(
            Citizen worker, ServerLevel w, Building b, Cell next, String reason) {
        // A blocked side heading need not block the rest of the mine.
        if (next.arm != 0) {
            var path = plan(b).path;
            while (b.tunnel + 1 < path.size()
                    && path.get(b.tunnel + 1).floor == next.floor
                    && path.get(b.tunnel + 1).arm == next.arm) b.tunnel++;
            Worksites.reset(w, worker.worker);
            worker.worker.activity = "Обходит опасный штрек";
        } else hold(worker, w, reason + " · " + next.pos.coords());
    }

    private static boolean near(Citizen mob, Point point) {
        return mob.distanceToSqr(point.x() + .5, point.y(), point.z() + .5) < .065;
    }

    private static void step(Citizen mob, Point q) {
        // Follow adjacent steps only. Vertical motion is a normal jump or fall.
        mob.getNavigation().stop();
        mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0);
        mob.setZza(0);
        mob.setXxa(0);
        double x = q.x() + .5 - mob.getX(), z = q.z() + .5 - mob.getZ();
        double up = q.y() - mob.getY(), dist = Math.hypot(x, z);
        var delta = mob.getDeltaMovement();
        double y = delta.y;
        if (up > .52 && mob.onGround()) y = .42;
        double rate = Math.min(1, (up > .20 ? .10 : .185) / Math.max(.001, dist));
        mob.setDeltaMovement(x * rate, y, z * rate);
        if (dist > .12) {
            float turn = (float) Math.toDegrees(Math.atan2(-x, z));
            mob.setYRot(turn);
            mob.setYBodyRot(turn);
            mob.getLookControl().setLookAt(q.x() + .5, q.y() + 1.3, q.z() + .5, 52, 40);
        }
    }

    private static boolean footing(ServerLevel w, Point at) {
        BlockPos floor = at.pos().below();
        return insideWorld(w, floor)
                && w.getBlockState(floor).isFaceSturdy(w, floor, Direction.UP)
                && w.getBlockState(at.pos()).getFluidState().isEmpty();
    }

    /**
     * Last resort for an impassable return route. Keep the excavated path and the inventory intact.
     * Safe checks also exclude unloaded cells and other occupants.
     */
    private static void rescue(Citizen mob, ServerLevel w, Building mine, Point fault) {
        Person p = mob.worker;
        hold(mob, w, "Нет пути в шахте · " + fault.coords());
        p.stalled = 0;
        Point outside = Simulation.safe(w, mine.door(), false);
        if (outside == null || mine.contains(outside.x(), outside.z()))
            outside = Simulation.evacuate(w, mine, mob);
        if (outside == null) return;
        mob.getNavigation().stop();
        mob.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        mob.snapTo(outside.x() + .5, outside.y(), outside.z() + .5, mob.getYRot(), 0);
        mob.resetFallDistance();
        p.mineNode = p.mineBase = 0;
        p.pos = outside;
        p.returning = !p.bag.isEmpty();
        mob.city.log(p.name + " · выведен из шахты. Проверь проход у " + fault.coords());
    }

    static boolean tick(Citizen mob, ServerLevel w) {
        var p = mob.worker;
        if (p == null || p.mineBase == 0) return false;
        var c = mob.city;
        var b = c.plot(p.mineBase);
        if (b == null || b.kind != Kind.MINE) {
            p.mineBase = p.mineNode = 0;
            Worksites.reset(w, p);
            return false;
        }
        if (ResidentInventory.browsing(p)) {
            mob.getNavigation().stop();
            Worksites.reset(w, p);
            return true;
        }
        Layout layout = plan(b);
        int limit = layout.path.size() - 1;
        p.mineNode = Math.clamp(p.mineNode, 0, Math.min(limit, Math.max(0, b.tunnel)));
        b.tunnel = Math.clamp(b.tunnel, 0, limit);
        if (p.carried() >= 12 + b.tier * 4
                || p.nextUnload > 0 && c.clock >= p.nextUnload && !p.bag.isEmpty())
            p.returning = true;
        boolean leave =
                p.job != Job.MINER
                        || p.workplace != b.id
                        || !b.active()
                        || b.pending()
                        || p.returning
                        || c.mealLine.contains(p.id)
                        || !Tools.usable(c, p)
                        || !p.ready()
                        || p.underPressure()
                        || c.night
                        || c.civic.storm
                        || c.conflict.active()
                        || p.panicUntil > c.clock
                        || b.tunnel >= limit;
        var next = layout.path.get(Math.min(limit, b.tunnel + 1));
        int dest = leave ? 0 : next.parent;
        if (p.mineNode != dest || !near(mob, layout.path.get(dest).pos)) {
            if (p.workTarget != null) Worksites.reset(w, p);
            int step = layout.next(p.mineNode, dest);
            var to = layout.path.get(step).pos;
            var here = layout.path.get(p.mineNode).pos;
            if (mob.distanceToSqr(here.x() + .5, here.y(), here.z() + .5) > 16) {
                // If displaced by combat or a reload, recover the closest excavated waypoint.
                double best = Double.MAX_VALUE;
                int nearest = 0;
                for (int i = 0; i <= b.tunnel; i++) {
                    var q = layout.path.get(i).pos;
                    double d = mob.distanceToSqr(q.x() + .5, q.y(), q.z() + .5);
                    if (d < best) {
                        best = d;
                        nearest = i;
                    }
                }
                p.mineNode = nearest;
                if (best > 9 && mob.getY() >= b.origin.y()) {
                    p.mineNode = p.mineBase = p.stalled = 0;
                } else if (best > 16) {
                    // A cave-in can leave the nearest waypoint several metres overhead.
                    // Give ordinary navigation a chance to find an alternate way out.
                    var lost = layout.path.get(nearest).pos;
                    p.activity = "Ищет выход из шахты · " + lost.coords();
                    if (p.stalled % 20 == 0 && insideWorld(w, lost.pos()))
                        mob.getNavigation().moveTo(lost.x() + .5, lost.y(), lost.z() + .5, .9);
                    if (++p.stalled > 115) rescue(mob, w, b, lost);
                } else p.stalled = 0;
                return true;
            }
            if (!insideWorld(w, to.pos())) {
                p.activity = "Путь не загружен";
                return true;
            }
            // The player may have removed the ground on a previously cleared route.
            // Stop before the gap even when returning to work after an evacuation.
            if (!footing(w, to)) {
                mob.getNavigation().stop();
                mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
                if (!leave) hold(mob, w, "Повреждён пол шахты · " + to.coords());
                else if (++p.stalled > 115) rescue(mob, w, b, to);
                return true;
            }
            p.activity = leave ? "Поднимается из шахты" : "Ярус " + next.floor + " · идёт к забою";
            step(mob, to);
            if (near(mob, to)) {
                p.mineNode = step;
                p.stalled = 0;
            } else if (++p.stalled > 115) {
                p.stalled = 0;
                hold(mob, w, "Нет пути в шахте · " + to.coords());
                if (leave) rescue(mob, w, b, to);
            }
            return true;
        }
        mob.setDeltaMovement(0, mob.getDeltaMovement().y, 0);
        mob.getNavigation().stop();
        p.stalled = 0;
        if (leave) {
            p.mineBase = p.mineNode = 0;
            if (p.bag.isEmpty()) p.returning = false;
            else p.returning = true;
            Worksites.reset(w, p);
            return false;
        }
        if ((mob.tickCount + mob.getId()) % 5 == 0) dig(mob, w, b, next);
        return true;
    }
}
