package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.Vec3;

/** The archer owns only his assigned perch. The stairs, door and ladder remain physical blocks. */
final class ArcherPost {
    private int since, retry;
    private boolean mounting;

    static boolean occupied(Building b, Person p) {
        return b != null
                && b.kind == Kind.ARCHER_TOWER
                && b.id == p.workplace
                && b.active()
                && !b.pending()
                && p.job == Job.ARCHER
                && p.ready()
                && !p.underPressure()
                && !p.inBed
                && p.gear.weapon().ranged()
                && p.gear.supplied();
    }

    boolean assigned(Citizen npc, Building b) {
        return occupied(b, npc.worker) && npc.tickCount >= retry && npc.armed();
    }

    static boolean up(Building b, Point at) {
        return at != null
                && b != null
                && b.contains(at.x(), at.z())
                && at.distance(b.origin) <= 2
                && at.y() == b.origin.y() + b.deck() + 1;
    }

    static Point front(Building b) {
        return b.origin.local(b.turn, 0, 1, 2);
    }

    private static Vec3 center(Point p) {
        return Vec3.atBottomCenterOf(p.pos());
    }

    private boolean blocked(ServerLevel w, Citizen npc, Building b) {
        retry = npc.tickCount + 120;
        mounting = false;
        npc.worker.routeBlocked = true;
        npc.worker.activity = "Проверь дверь и лестницу башни";
        if (TownTraffic.onTower(b, npc)) npc.reach.leaveTower(w, b);
        return false;
    }

    /** Vanilla navigation goes as far as the front step. Never climb an open shaft or a wall. */
    boolean climb(ServerLevel w, Citizen npc) {
        var b = npc.city.plot(npc.worker.workplace);
        if (!assigned(npc, b) || ResidentInventory.browsing(npc.worker)) {
            mounting = false;
            return false;
        }
        var feet = b.origin.plus(0, 1, 0);
        var middle = center(feet);
        var step = center(front(b));
        var pos = npc.position();
        double rise = pos.y - middle.y;
        double radial = pos.subtract(middle).horizontalDistanceSqr();
        var perch = center(feet.local(b.turn, 0, b.deck(), 1));
        if (up(b, new Point(npc.blockPosition()))
                && radial > .32
                && rise >= b.deck() - .02
                && !w.noBlockCollision(npc, npc.getBoundingBox().move(0, -.06, 0))) {
            mounting = false;
            npc.worker.routeBlocked = false;
            return false;
        }
        if (!mounting) {
            if (pos.distanceToSqr(step) > 1.75
                    && !(radial < .95 && rise >= -.06 && rise <= b.deck() + .3)
                    && !(b.origin.local(b.turn, 0, 1, 1).pos().equals(npc.blockPosition())))
                return false;
            since = npc.tickCount;
            mounting = true;
        }
        if (npc.tickCount - since > 140 || radial > 11 || rise < -1.35 || rise > b.deck() + .89)
            return blocked(w, npc, b);
        npc.getNavigation().stop();
        npc.getMoveControl().setWantedPosition(pos.x, pos.y, pos.z, 0);
        npc.worker.activity = "Поднимается на дозор";
        if (rise < 1.6) TownTraffic.admit(w, npc, b.origin.local(b.turn, 0, 1, 1).pos());
        Vec3 dest;
        if (rise >= b.deck() - .015) dest = perch.add(0, .026, 0);
        else if (rise < .035 && radial > .035) {
            dest =
                    pos.subtract(step).horizontalDistanceSqr() > .008 && radial >= 3.55
                            ? step.add(0, .018, 0)
                            : middle.add(0, .012, 0);
        } else {
            int rung = Math.clamp((int) Math.floor(rise), 0, b.deck() - 1);
            if (!w.getBlockState(feet.plus(0, rung, 0).pos()).is(BlockTags.CLIMBABLE))
                return blocked(w, npc, b);
            dest = middle.add(0, b.deck(), 0);
            npc.resetFallDistance();
        }
        Vec3 move = dest.subtract(pos);
        if (move.lengthSqr() > .175 * .175) move = move.normalize().scale(.175);
        npc.setDeltaMovement(move);
        if (move.horizontalDistanceSqr() > .001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-move.x, move.z));
            npc.setYRot(yaw);
            npc.setYBodyRot(yaw);
        }
        return true;
    }

    /** Local observation needs a real target in view. This never reveals a future wave. */
    static void scan(ServerLevel w, Citizen npc, Building b) {
        Colony c = npc.city;
        if (c.clock < b.nextWatch || c.clock % 2 == 1) return;
        b.nextWatch = c.clock + 2;
        var enemy = Combat.nearest(w, npc, c, false, b.lookoutRange());
        if (enemy == null) return;
        boolean raider = enemy instanceof Citizen || enemy instanceof Machine;
        if (raider && c.conflict.active()) c.sightedUntil = c.clock + 12;
        if (c.clock < b.nextReport && (!raider || c.clock < b.nextAlarm)) return;
        if (raider) b.nextAlarm = c.clock + 35;
        b.nextReport = c.clock + 50;
        c.tell(
                "Дозор · "
                        + npc.worker.name
                        + " · "
                        + (raider ? "противник" : "монстр")
                        + " в "
                        + (int) Math.round(npc.distanceTo(enemy))
                        + " м · "
                        + new Point(enemy.blockPosition()).coords());
    }
}
