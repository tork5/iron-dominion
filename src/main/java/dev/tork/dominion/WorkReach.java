package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Work is always authorized from the live entity's eye, never from a building centre. The normal
 * navigator handles travel. On site a builder or logger can extend a portable scaffold and move
 * along clear cells, one short step per physical tick. No temporary blocks, drops or flight flags
 * are written to the world.
 */
final class WorkReach {
    static final double REACH = 4.5;
    private static final double SQUARE = REACH * REACH;
    private final Citizen mob;
    private final ArrayDeque<BlockPos> path = new ArrayDeque<>();
    private BlockPos target, mate, landing;
    private int renewed, retry, stuck, lastPlan, descendUntil;
    private final Set<BlockPos> avoid = new HashSet<>();
    private BlockPos waypoint;
    private int waypointSince;
    private Vec3 anchor;
    private Vec3 travelAnchor;
    private int travelTick;
    private boolean guiding, returning;
    private int originY;
    private Building exitTower;

    // A worker who is already standing on the deck may have lost the platform state on reload.
    // Rebuild a return path to street level. A supported position inside the shaft is not an exit.
    boolean leaveTower(ServerLevel w, Building tower) {
        if (tower == null || returning) return false;
        Point ground = Simulation.safe(w, tower.door(), false);
        if (ground == null || tower.contains(ground.x(), ground.z()))
            ground = Simulation.evacuate(w, tower, mob);
        if (ground == null) return false;
        reset();
        exitTower = tower;
        originY = tower.origin.y();
        landing = target = ground.pos();
        returning = true;
        renewed = mob.tickCount;
        descendUntil = mob.tickCount + 260;
        mob.getNavigation().stop();
        return true;
    }

    WorkReach(Citizen citizen) {
        mob = citizen;
    }

    static boolean near(Citizen mob, BlockPos at) {
        return mob.getEyePosition().distanceToSqr(Vec3.atCenterOf(at)) <= SQUARE;
    }

    private static boolean clear(Citizen mob, BlockPos pos) {
        return near(mob, pos)
                && (mob.worker.job != Job.BUILDER
                        || !mob.getBoundingBox().intersects(new AABB(pos).deflate(.001)));
    }

    static boolean can(Citizen mob, BlockPos at, BlockPos other) {
        return mob.isAlive()
                && !mob.isPassenger()
                && !mob.isSleeping()
                && clear(mob, at)
                && (other == null || clear(mob, other));
    }

    boolean request(ServerLevel w, BlockPos at, BlockPos other) {
        if (returning || !w.isLoaded(at) || !w.getWorldBorder().isWithinBounds(at)) return false;
        if (target == null) {
            originY = mob.getBlockY();
            landing = mob.blockPosition();
        }
        renewed = mob.tickCount;
        if (!at.equals(target) || !Objects.equals(other, mate)) {
            target = at.immutable();
            mate = other;
            travelAnchor = null;
            avoid.clear();
            waypoint = null;
            path.clear();
            retry = stuck = 0;
            anchor = null;
        }
        if (!can(mob, at, other)) return false;
        path.clear();
        mob.getNavigation().stop();
        mob.worker.routeBlocked = false;
        mob.worker.routeLength = 0;
        return true;
    }

    boolean moving() {
        return returning || (target != null && mob.tickCount - renewed <= 7);
    }

    // On leaving a roof or crown, bring the platform to a reachable surface first.
    void leave(ServerLevel w, Point exit) {
        if (returning || target == null) return;
        for (var site : mob.city.plots)
            if (TownTraffic.onTower(site, mob) && leaveTower(w, site)) return;
        if (mob.getY() <= originY + 1.2 && mob.platformHeight() == 0) {
            reset();
            return;
        }
        if (exit != null) {
            var safe = Simulation.safe(w, exit, false);
            if (safe != null) landing = safe.pos();
        }
        avoid.clear();
        waypoint = null;
        returning = true;
        target = landing;
        mate = null;
        descendUntil = mob.tickCount + 220;
        path.clear();
        retry = stuck = 0;
        anchor = null;
    }

    private void reset() {
        target = mate = landing = null;
        exitTower = null;
        avoid.clear();
        waypoint = null;
        travelAnchor = null;
        path.clear();
        if (guiding) mob.setDeltaMovement(Vec3.ZERO);
        guiding = returning = false;
        mob.platformHeight(0);
        retry = stuck = 0;
        anchor = null;
    }

    private boolean arrived() {
        if (!returning) return can(mob, target, mate);
        if (exitTower != null)
            return supported()
                    && !exitTower.contains(mob.getBlockX(), mob.getBlockZ())
                    && mob.getY() <= target.getY() + .65;
        return (mob.getY() <= originY + 1.15 && supported())
                || (mob.distanceToSqr(Vec3.atBottomCenterOf(target)) < 2.8 && supported());
    }

    private boolean supported() {
        return !mob.level().noBlockCollision(mob, mob.getBoundingBox().move(0, -.12, 0));
    }

    private void platform(ServerLevel w) {
        if (supported()) {
            mob.platformHeight(0);
            return;
        }
        var pos = mob.blockPosition();
        for (int i = 0; i < 26 && pos.getY() >= w.getMinY(); i++, pos = pos.below()) {
            var state = w.getBlockState(pos);
            var shape = state.getCollisionShape(w, pos);
            if (shape.isEmpty()) continue;
            double height = mob.getY() - pos.getY() - shape.max(Direction.Axis.Y);
            mob.platformHeight(
                    height > .10 ? Math.clamp((int) Math.round(height * 16), 1, 400) : 0);
            return;
        }
        mob.platformHeight(0);
    }

    /** Called at every physical tick, including the intervals between decisions and strikes. */
    boolean tick(ServerLevel w) {
        if (target == null) return false;
        if (mob.worker == null
                || mob.city == null
                || mob.isPassenger()
                || mob.isSleeping()
                || !mob.isAlive()) {
            reset();
            return false;
        }
        if (!returning
                && (mob.tickCount - renewed > 7
                        || mob.city.night
                        || mob.city.conflict.active()
                        || mob.worker.panicUntil > mob.city.clock
                        || mob.worker.underPressure()
                        || !mob.worker.ready())) {
            var site = mob.city.civic.operations.work(mob.city, mob.worker);
            leave(w, site == null ? null : site.door());
        }
        if (target == null) return false;
        if (returning && exitTower != null && mob.tickCount >= descendUntil && !arrived()) {
            // A sealed shaft can have no navigable cell. Emergency evacuation only after a full
            // attempt to walk down, and only onto a loaded, unobstructed space outside the tower.
            Point ground = Simulation.evacuate(w, exitTower, mob);
            if (ground != null) {
                mob.snapTo(ground.x() + .5, ground.y(), ground.z() + .5, mob.getYRot(), 0);
                mob.resetFallDistance();
                mob.worker.pos = ground;
            }
        }
        if (returning && (arrived() || mob.tickCount >= descendUntil)) {
            reset();
            return false;
        }
        if (!w.isLoaded(target)) {
            if (guiding && mob.platformHeight() > 0) descend(w);
            else reset();
            return false;
        }
        if (!returning && arrived()) {
            path.clear();
            mob.worker.routeBlocked = false;
            if (guiding) {
                stop();
                platform(w);
            }
            return false;
        }
        var delta = Vec3.atBottomCenterOf(target).subtract(mob.position());
        if (!guiding && !returning && delta.horizontalDistanceSqr() > 13 * 13) {
            if (travelAnchor == null || travelAnchor.distanceToSqr(mob.position()) > 1) {
                travelAnchor = mob.position();
                travelTick = mob.tickCount;
            }
            // A completed site can leave the worker amid rows, slabs or closed gates.
            // If vanilla navigation cannot get out, walk a short local detour first.
            if (mob.tickCount - travelTick >= 36) guiding = true;
            else if (mob.tickCount % 5 == 0
                    || mob.getNavigation().isDone() && mob.tickCount >= retry) {
                var site = mob.city.civic.operations.work(mob.city, mob.worker);
                var walk =
                        site != null && site.contains(target.getX(), target.getZ())
                                ? site.door()
                                : new Point(
                                        target.getX(),
                                        Math.min(target.getY(), mob.getBlockY() + 1),
                                        target.getZ());
                if (walk.distance(new Point(mob.blockPosition())) <= 2) walk = new Point(target);
                mob.approach(walk, 1.3, 1.01);
                retry = mob.tickCount + 5;
            }
            return false;
        }
        guiding = true;
        stop();
        platform(w);
        if (anchor == null || anchor.distanceToSqr(mob.position()) > .045) {
            anchor = mob.position();
            stuck = 0;
        } else if (++stuck > 14) {
            if (!path.isEmpty()) avoid.add(path.peekFirst());
            path.clear();
            retry = mob.tickCount;
            stuck = 0;
        }
        if (path.isEmpty() && mob.tickCount >= retry) {
            plan(w);
            retry = mob.tickCount + (path.isEmpty() ? 18 : 2);
            lastPlan = mob.tickCount;
            mob.worker.routeBlocked = path.isEmpty();
        }
        while (!path.isEmpty()
                && mob.distanceToSqr(Vec3.atBottomCenterOf(path.peekFirst())) < .0016)
            path.removeFirst();
        if (path.isEmpty()) {
            if (returning && mob.tickCount - lastPlan > 10) descend(w);
            return returning;
        }
        var next = path.peekFirst();
        if (!next.equals(waypoint)) {
            waypoint = next;
            waypointSince = mob.tickCount;
        } else if (mob.tickCount - waypointSince > 16) {
            // Moving doors and extending collision shapes can invalidate an otherwise free node.
            avoid.add(next);
            waypoint = null;
            path.clear();
            retry = mob.tickCount;
            return returning;
        }
        TownTraffic.admit(w, mob, next);
        var step = Vec3.atBottomCenterOf(next).subtract(mob.position());
        double max = Math.abs(step.y) > .07 ? .175 : .215;
        if (step.lengthSqr() > max * max) step = step.normalize().scale(max);
        // Minecraft discards very small vertical motion. On the outer half of a stair
        // this used to strand the worker just below the next tread for every new route.
        if (step.y > 1.0e-7 && step.y < .01 && step.horizontalDistanceSqr() > .001)
            step = new Vec3(step.x, .01, step.z);
        mob.setDeltaMovement(step);
        if (step.horizontalDistanceSqr() > .0001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-step.x, step.z)) + 0f;
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            mob.getLookControl()
                    .setLookAt(next.getX() + .5, mob.getEyeY(), next.getZ() + .5, 50, 45);
        }
        mob.worker.routeLength = path.size();
        return returning;
    }

    private void stop() {
        mob.getNavigation().stop();
        mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0);
        mob.setDeltaMovement(Vec3.ZERO);
        mob.resetFallDistance();
    }

    private void descend(ServerLevel w) {
        if (supported()) {
            if (exitTower != null) return;
            reset();
            return;
        }
        mob.resetFallDistance();
        mob.setDeltaMovement(0, -.16, 0);
        platform(w);
    }

    private record Node(BlockPos point, Node parent, double cost, double score) {}

    private boolean stand(ServerLevel w, BlockPos cell) {
        var below = cell.below();
        return !w.getBlockState(below).getCollisionShape(w, below).isEmpty();
    }

    private boolean candidate(ServerLevel w, BlockPos at) {
        if (exitTower != null)
            return !exitTower.contains(at.getX(), at.getZ())
                    && at.getY() <= target.getY()
                    && at.getY() >= target.getY() - 1
                    && stand(w, at);
        if (returning)
            return at.getY() <= Math.max(originY, target.getY()) + 1
                    && at.getY() >= Math.min(originY, target.getY()) - 2
                    && stand(w, at);
        var eye = Vec3.atBottomCenterOf(at).add(0, mob.getEyeHeight(), 0);
        if (!reaches(eye, at, target) || mate != null && !reaches(eye, at, mate)) return false;
        return true;
    }

    private boolean reaches(Vec3 eye, BlockPos foot, BlockPos goal) {
        return eye.distanceToSqr(Vec3.atCenterOf(goal)) <= (REACH - .12) * (REACH - .12)
                && !goal.equals(foot)
                && !goal.equals(foot.above());
    }

    private boolean clearCell(ServerLevel w, BlockPos pos) {
        if (!w.isLoaded(pos)
                || !w.isInWorldBounds(pos.above())
                || !w.getWorldBorder().isWithinBounds(pos)) return false;
        if (!mob.city.queue.isEmpty()
                && TownTraffic.restricted(mob, pos.getX(), pos.getZ()) != null
                && !returning) return false;
        var state = w.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return false;
        if (state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()) {
            return state.getValue(DoorBlock.HALF)
                            == net.minecraft.world.level.block.state.properties.DoubleBlockHalf
                                    .LOWER
                    && w.getBlockState(pos.above()).is(door);
        }
        // A ladder projects 3/16 of a block from its wall. The former 0.18 margin
        // rejected every rung even for a resident whose body fits the shaft.
        double inset = .5 - mob.getBbWidth() * .5;
        return w.noBlockCollision(
                mob,
                new AABB(
                        pos.getX() + inset,
                        pos.getY() + .005,
                        pos.getZ() + inset,
                        pos.getX() + 1 - inset,
                        pos.getY() + mob.getBbHeight(),
                        pos.getZ() + 1 - inset));
    }

    private double toGo(BlockPos p) {
        int dx = target.getX() - p.getX(),
                dy = target.getY() - p.getY(),
                dz = target.getZ() - p.getZ();
        if (exitTower != null) return Math.abs(dy) + .85 * (Math.abs(dx) + Math.abs(dz));
        return returning
                ? Math.max(0, p.getY() - Math.max(originY, target.getY())) * 1.15
                        + .08 * (Math.abs(dx) + Math.abs(dz))
                : Math.max(0, Math.sqrt(dx * dx + dz * dz + (dy - 1.08) * (dy - 1.08)) - 4.3);
    }

    // A worker can stand in the empty edge of a cell while the centre is occupied by
    // a fence, a new connecting rail or a low slab. Recentring there would keep
    // re-creating the same blocked first waypoint, even after marking it as avoided.
    private BlockPos pathStart(ServerLevel w, BlockPos current) {
        if (!avoid.contains(current) && clearCell(w, current)) return current;
        BlockPos best = current;
        double distance = Double.POSITIVE_INFINITY;
        var body = mob.getBoundingBox();
        for (Direction side : Direction.values()) {
            var adjacent = current.relative(side);
            if (avoid.contains(adjacent) || !clearCell(w, adjacent)) continue;
            var step = Vec3.atBottomCenterOf(adjacent).subtract(mob.position());
            if (step.lengthSqr() >= distance) continue;
            // Collision shapes can extend into a worker from the block below.
            // Use the same axis clipping as vanilla movement. An overlapping rail
            // may let us step OUT even when the swept box itself is not empty.
            Vec3 possible = Entity.collideBoundingBox(mob, step, body, w, List.of());
            if (possible.distanceToSqr(step) > 1e-6) continue;
            best = adjacent;
            distance = step.lengthSqr();
        }
        // No clear straight step yet. Let the scaffold lift the worker vertically
        // before centring over a wall, provided there is room above the actual body.
        if (best.equals(current)
                && !avoid.contains(current.above())
                && clearCell(w, current.above())
                && Entity.collideBoundingBox(
                                        mob,
                                        new Vec3(0, current.getY() + 1 - mob.getY(), 0),
                                        body,
                                        w,
                                        List.of())
                                .y
                        > .15) return current.above();
        return best;
    }

    // Only the last few metres use the local search. Never load a chunk to look for a perch.
    private void plan(ServerLevel w) {
        BlockPos start =
                pathStart(
                        w,
                        BlockPos.containing(mob.getX(), Math.ceil(mob.getY() - .03), mob.getZ()));
        var open = new PriorityQueue<Node>(Comparator.comparingDouble(Node::score));
        var cost = new HashMap<BlockPos, Double>();
        var blocked = new HashSet<BlockPos>(avoid);
        cost.put(start, 0.0);
        open.add(new Node(start, null, 0, toGo(start)));
        if (avoid.size() > 8) avoid.clear();
        boolean leg =
                !returning
                        && Math.max(
                                        Math.abs(start.getX() - target.getX()),
                                        Math.abs(start.getZ() - target.getZ()))
                                > 13;
        double initial = toGo(start);
        // A roof task may require descending to the front door first. The target and
        // the work platform can both be several floors above that door.
        int floor = Math.min(start.getY(), target.getY()) - 3;
        var site =
                mob.worker.job == Job.BUILDER
                        ? mob.city.civic.operations.work(mob.city, mob.worker)
                        : null;
        if (site != null && site.contains(start.getX(), start.getZ()))
            floor = Math.min(floor, site.origin.y() - 1);
        int budget = 2400;
        while (!open.isEmpty() && budget-- > 0) {
            Node node = open.poll();
            BlockPos pos = node.point;
            if (node.cost > cost.getOrDefault(pos, Double.MAX_VALUE)) continue;
            if ((candidate(w, pos) || (leg && initial - toGo(pos) >= 7 && stand(w, pos)))
                    && clearCell(w, pos)) {
                for (var n = node; n != null; n = n.parent) path.addFirst(n.point);
                return;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = pos.relative(dir);
                if (next.getY() < floor
                        || next.getY() > Math.max(start.getY(), target.getY()) + 3
                        || Math.abs(next.getX() - start.getX()) > 17
                        || Math.abs(next.getZ() - start.getZ()) > 17
                        || blocked.contains(next)) continue;
                double before = cost.getOrDefault(next, Double.MAX_VALUE);
                if (node.cost + 1 >= before) continue;
                if (!clearCell(w, next)) {
                    blocked.add(next);
                    continue;
                }
                if (leg && next.getY() > start.getY() + 2) continue;
                boolean grounded = stand(w, next);
                double g = node.cost + 1 + (dir == Direction.UP ? .38 : 0) + (grounded ? 0 : .14);
                if (g >= before) continue;
                cost.put(next, g);
                open.add(new Node(next, node, g, g + 1.55 * toGo(next)));
            }
        }
        // An open door or moving obstruction can make a skipped cell usable again.
        avoid.clear();
        waypoint = null;
    }
}
