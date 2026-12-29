package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Temporary passage reservations belong to a doorway, not to the first resident who uses it. */
final class TownTraffic {
    private TownTraffic() {}

    private static final Map<ServerLevel, Map<BlockPos, Integer>> doors = new WeakHashMap<>();

    static void admit(ServerLevel w, Citizen citizen, BlockPos pos) {
        if (citizen.hostile()) return;
        var state = w.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock door) || !door.type().canOpenByHand()) return;
        if (state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
            state = w.getBlockState(pos);
            if (!state.is(door)) return;
        }
        var pending = doors.computeIfAbsent(w, key -> new HashMap<>());
        if (!door.isOpen(state)) door.setOpen(citizen, w, state, pos, true);
        else if (!pending.containsKey(pos)) return; // Don't close a door left open by a player.
        pending.put(pos.immutable(), w.getServer().getTickCount() + 36);
    }

    static void approach(ServerLevel w, Citizen citizen) {
        var path = citizen.getNavigation().getPath();
        if (path == null || path.isDone()) return;
        for (int i = Math.max(0, path.getNextNodeIndex() - 1);
                i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 4);
                i++) {
            var pos = path.getNodePos(i);
            if (citizen.distanceToSqr(Vec3.atBottomCenterOf(pos)) <= 6.25) admit(w, citizen, pos);
        }
    }

    static void close(ServerLevel w) {
        int now = w.getServer().getTickCount();
        if (now % 5 != 0) return;
        var pending = doors.get(w);
        if (pending == null || pending.isEmpty()) return;
        for (var it = pending.entrySet().iterator(); it.hasNext(); ) {
            var held = it.next();
            if (now < held.getValue()) continue;
            var at = held.getKey();
            if (!w.isLoaded(at)) {
                it.remove();
                continue;
            }
            var state = w.getBlockState(at);
            if (!(state.getBlock() instanceof DoorBlock door)
                    || !door.isOpen(state)
                    || state.getValue(DoorBlock.POWERED)) {
                it.remove();
                continue;
            }
            var box = new AABB(at).expandTowards(0, 1, 0).inflate(.64, .02, .64);
            if (!w.getEntitiesOfClass(
                            LivingEntity.class,
                            box,
                            e -> e.isAlive() && !e.isSpectator() && !e.isSleeping())
                    .isEmpty()) {
                held.setValue(now + 12);
                continue;
            }
            door.setOpen(null, w, state, at, false);
            it.remove();
        }
    }

    static boolean atDoor(Citizen citizen) {
        var at = citizen.blockPosition();
        for (Direction side : Direction.Plane.HORIZONTAL)
            if (citizen.level().getBlockState(at.relative(side)).getBlock() instanceof DoorBlock)
                return true;
        return citizen.level().getBlockState(at).getBlock() instanceof DoorBlock;
    }

    static boolean tower(Building b) {
        return b.kind == Kind.TOWER || b.kind == Kind.RADAR || b.kind == Kind.ARCHER_TOWER;
    }

    static boolean onTower(Building b, Citizen mob) {
        if (!tower(b) || !b.contains(mob.getBlockX(), mob.getBlockZ())) return false;
        int x = mob.getBlockX(), z = mob.getBlockZ();
        return mob.getY() > b.origin.y() + 1.25
                || (x == b.origin.x() && z == b.origin.z())
                || b.origin.local(b.turn, 0, 0, 1).distance(new Point(mob.blockPosition())) == 0;
    }

    static Building trapped(Citizen mob) {
        for (Building b : mob.city.plots)
            if (onTower(b, mob)) {
                if (mob.perch.assigned(mob, b)) continue;
                if (b.pending()
                        && mob.worker.job == Job.BUILDER
                        && mob.city.civic.operations.work(mob.city, mob.worker) == b
                        && Tools.usable(mob.city, mob.worker)
                        && mob.worker.ready()
                        && !mob.city.night
                        && !mob.city.conflict.active()
                        && mob.worker.panicUntil <= mob.city.clock) continue;
                return b;
            }
        return null;
    }

    static Building restricted(Citizen citizen, int x, int z) {
        if (citizen.city == null || citizen.worker == null || citizen.hostile()) return null;
        var city = citizen.city;
        for (int id : city.queue) {
            var b = city.plot(id);
            if (b == null || !b.pending() || !b.contains(x, z)) continue;
            if (citizen.worker.job == Job.BUILDER
                    && b.delivery == Operations.DeliveryStage.READY
                    && city.civic.operations.work(city, citizen.worker) == b
                    && Tools.usable(city, citizen.worker)
                    && !city.night
                    && !city.conflict.active()
                    && citizen.worker.panicUntil <= city.clock) continue;
            return b;
        }
        return null;
    }

    /** Pick a distinct, walkable position outside all reservations, clear of the delivery lane. */
    static Point outside(ServerLevel w, Citizen citizen, Building site) {
        Point best = null;
        double score = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            int side = (i + citizen.worker.id) & 3;
            int width = (side & 1) == 0 ? site.rx() : site.rz(),
                    gap = ((side & 1) == 0 ? site.rz() : site.rx()) + 3;
            int offset = Math.floorMod(citizen.worker.id * 5 + i * 3, 2 * width + 1) - width;
            if (Math.abs(offset) < 2) offset = offset < 0 ? -2 : 2;
            Point base = site.origin.local(side, offset, 0, gap);
            if (restricted(citizen, base.x(), base.z()) != null) continue;
            var point = Simulation.safe(w, base, false);
            if (point == null
                    || site.contains(point.x(), point.z())
                    || restricted(citizen, point.x(), point.z()) != null) continue;
            double distance = citizen.distanceToSqr(Vec3.atBottomCenterOf(point.pos()));
            if (distance < score) {
                score = distance;
                best = point;
            }
        }
        return best;
    }
}
