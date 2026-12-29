package dev.tork.dominion;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.AABB;

import java.util.Objects;

/** Keep bed ownership in the colony ledger because resident bodies are not saved to chunk NBT. */
final class Rest {
    private Rest() {}

    static BlockPos assigned(Colony c, Building home, Person p) {
        if (home == null || !home.active() || home.pending() || p.home != home.id) return null;
        int n = 0;
        for (var other : c.people) {
            if (other == p) break;
            if (other.home == p.home) n++;
        }
        for (var v : home.existing(c.color)) {
            if (v.state().getBlock() instanceof BedBlock
                    && Materials.secondary(v.state())
                    && n-- == 0) return home.origin.pos().offset(v.offset());
        }
        return null;
    }

    static boolean indoors(Citizen worker, Building b) {
        if (b.kind.pasture()) {
            var local =
                    worker.blockPosition()
                            .subtract(b.origin.pos())
                            .rotate(
                                    net.minecraft.world.level.block.Rotation.values()[
                                            (4 - b.turn) & 3]);
            return local.getY() >= 1
                    && local.getY() <= 3
                    && local.getZ() >= -3
                    && local.getZ() <= -1
                    && Math.abs(local.getX()) <= (b.tier < 3 ? 1 : 2);
        }
        if (b.kind == Kind.HOME && !b.legacy) {
            var local =
                    worker.blockPosition()
                            .subtract(b.origin.pos())
                            .rotate(
                                    net.minecraft.world.level.block.Rotation.values()[
                                            (4 - b.turn) & 3]);
            return local.getY() >= 1
                    && local.getY() <= 6
                    && b.form.inside(local.getX(), local.getZ())
                    && (!b.cottage()
                            || Math.abs(local.getX()) < b.form.side - 1
                                    && Math.abs(local.getZ()) < b.form.front - 1
                                    && local.getY() <= 3);
        }
        int dx = Math.abs(worker.getBlockX() - b.origin.x()),
                dz = Math.abs(worker.getBlockZ() - b.origin.z());
        int width = b.kind == Kind.HOME && b.tier < 3 ? 3 : 4;
        return worker.getBlockY() >= b.origin.y() + 1
                && worker.getBlockY() <= b.origin.y() + 6
                && ((b.turn & 1) == 0 ? dx < width && dz < 3 : dz < width && dx < 3);
    }

    static boolean seek(Citizen citizen, ServerLevel w, Building home) {
        Person p = citizen.worker;
        if (!indoors(citizen, home)) return false;
        var head = assigned(citizen.city, home, p);
        if (head == null || !w.isLoaded(head)) return false;
        var state = w.getBlockState(head);
        if (!(state.getBlock() instanceof BedBlock)
                || !Materials.secondary(state)
                || state.getValue(BedBlock.OCCUPIED)
                || !Materials.installed(w, head, state)) return false;
        var inward = state.getValue(HORIZONTAL_FACING).getOpposite();
        var foot = head.relative(inward);
        var aisle = foot.relative(inward);
        if (home.kind == Kind.HALL) {
            int dx = aisle.getX() - home.origin.x(), dz = aisle.getZ() - home.origin.z();
            if (Math.abs(dx) + Math.abs(dz) > 2)
                aisle = aisle.offset(-Integer.signum(dx), 0, -Integer.signum(dz));
        }
        p.activity = "Идёт к своей кровати";
        if (head.getY() >= home.origin.y() + 5 && citizen.getY() < head.getY() - .6) {
            p.activity = "Поднимается на второй этаж";
            var start = home.origin.local(home.turn, -3, 1, -2);
            var landing = home.origin.local(home.turn, 2, 5, -2);
            if (citizen.getY() < start.y() + .4 && !citizen.approach(start, .54, .88))
                return !p.routeBlocked;
            // Keep the approach aligned with the ascending side of the stair, not the side wall.
            citizen.climbTo(landing);
            return true;
        }
        if (!citizen.approach(new Point(aisle), 1.16, .98)) return !p.routeBlocked;
        if (Math.abs(citizen.getY() - head.getY()) > 1
                || citizen.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(foot)) > 8)
            return false;
        if (!citizen.startSleeping(head)) return false;
        p.bedSpot = new Point(head);
        p.activity = "Спит · " + home.kind.title;
        p.pos = p.bedSpot;
        return true;
    }

    static void release(ServerLevel w, Person p) {
        if (p.bedSpot == null) return;
        var pos = p.bedSpot.pos();
        if (!w.isLoaded(pos)) return;
        var state = w.getBlockState(pos);
        if (state.getBlock() instanceof BedBlock
                && state.getValue(BedBlock.OCCUPIED)
                && w.getEntitiesOfClass(
                                LivingEntity.class,
                                new AABB(pos).inflate(2),
                                sleeper -> sleeper.getSleepingPos().filter(pos::equals).isPresent())
                        .isEmpty()) {
            w.setBlockAndUpdate(pos, state.setValue(BedBlock.OCCUPIED, false));
        }
        p.bedSpot = null;
    }

    static void update(Citizen citizen, ServerLevel w) {
        var p = citizen.worker;
        var c = citizen.city;
        if (p == null || c == null) return;
        if (!citizen.isSleeping()) {
            if (p.bedSpot != null) release(w, p);
            return;
        }
        if (!c.night
                || p.panicUntil > c.clock
                || c.conflict.active()
                || p.job.military()
                || p.inBed
                || p.deployed
                || p.convoy > 0
                || !Objects.equals(
                        citizen.getSleepingPos().orElse(null), assigned(c, c.plot(p.home), p))) {
            citizen.stopSleeping();
            p.bedSpot = null;
            p.pos = new Point(citizen.blockPosition());
        }
    }
}
