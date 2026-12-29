package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;

import java.util.*;

/** A raider can only hit the actual fortification or a closed entrance it can reach. */
final class Siege {
    record Target(Building site, BlockPos pos, BlockState expected, Point approach, boolean door) {}

    private Target target;
    private int blows, nextBlow, scan, started;

    private static boolean allowed(ServerLevel w, Colony c) {
        return w.getGameRules().get(GameRules.MOB_GRIEFING)
                && c.conflict.truce == 0
                && c.resistance != Resistance.PEACEFUL;
    }

    private static boolean valid(ServerLevel w, Target t) {
        if (t == null || !w.isLoaded(t.pos) || t.site.tier == 0 || t.site.pending()) return false;
        BlockState now = w.getBlockState(t.pos);
        if (!now.is(t.expected.getBlock())
                || now.hasBlockEntity()
                || !now.getFluidState().isEmpty()) return false;
        if (t.door) {
            var top = w.getBlockState(t.pos.above());
            return now.getBlock() instanceof DoorBlock
                    && !now.getValue(DoorBlock.OPEN)
                    && !Materials.secondary(now)
                    && top.is(now.getBlock())
                    && Materials.secondary(top)
                    && !top.getValue(DoorBlock.OPEN)
                    && now.getValue(DoorBlock.FACING) == t.expected.getValue(DoorBlock.FACING);
        }
        if (t.site.kind == Kind.GATE)
            return t.site.closed
                    && t.pos.equals(t.site.origin.pos().above())
                    && w.getBlockState(t.pos.below()).is(t.expected.getBlock());
        return t.site.kind == Kind.WALL && Construction.exposed(w, t.pos, t.expected);
    }

    private static boolean visible(ServerLevel w, Entity e, Target t) {
        Vec3 end = Vec3.atCenterOf(t.pos);
        var ray =
                w.clip(
                        new ClipContext(
                                e.getEyePosition(),
                                end,
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                e));
        return ray.getType() == HitResult.Type.MISS
                || ray.getBlockPos().equals(t.pos)
                || t.door && ray.getBlockPos().equals(t.pos.above());
    }

    private static Target find(ServerLevel w, Entity e, Colony c, boolean artillery) {
        Target best = null;
        double score = Double.MAX_VALUE;
        var here = new Point(e.blockPosition());
        for (var site : c.plots) {
            if (site.pending()
                    || site.tier == 0
                    || site.kind.enemy()
                    || !Construction.loaded(w, site)) continue;
            boolean gate = site.kind == Kind.GATE, wall = site.kind == Kind.WALL;
            if (artillery && !wall || gate && !site.closed) continue;
            if (here.distance(site.origin) > (artillery ? 20 : wall || gate ? 9 : site.kind.r + 12))
                continue;
            // Do not keep chewing through a section once a person can walk through it.
            if (wall) {
                boolean gap = false;
                for (int dx = -1; dx <= 1; dx++) {
                    var p = site.origin.local(site.turn, dx, 0, 0).pos();
                    if (w.getBlockState(p.above()).getCollisionShape(w, p.above()).isEmpty()
                            && (w.getBlockState(p).getCollisionShape(w, p).isEmpty()
                                    || w.getBlockState(p.above(2))
                                            .getCollisionShape(w, p.above(2))
                                            .isEmpty())) gap = true;
                }
                if (gap) continue;
            }
            for (var v : site.existing(c.color)) {
                var rel = v.offset();
                boolean door =
                        v.state().getBlock() instanceof DoorBlock
                                && !Materials.secondary(v.state());
                if (!door && !wall && !gate) continue;
                if (gate && !rel.equals(new BlockPos(0, 1, 0))) continue;
                if (wall
                        && (rel.getY() > 2
                                || rel.getY() < 0
                                || Math.abs(rel.getX()) + Math.abs(rel.getZ()) > 1)) continue;
                var pos = site.origin.pos().offset(rel);
                var contact =
                        door
                                ? new Point(
                                        pos.relative(
                                                v.state().getValue(DoorBlock.FACING).getOpposite()))
                                : site.origin.local(
                                        site.turn,
                                        0,
                                        0,
                                        here.distance(site.origin.local(site.turn, 0, 0, 2))
                                                        <= here.distance(
                                                                site.origin.local(
                                                                        site.turn, 0, 0, -2))
                                                ? 2
                                                : -2);
                double cost =
                        e.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))
                                + (gate ? -4 : door ? 10 : rel.getY() == 1 ? 0 : 2);
                if (wall) {
                    var waist = site.origin.pos().offset(rel.getX(), 1, rel.getZ());
                    // Complete a walkable opening in one column before choosing another one.
                    if (w.getBlockState(waist).getCollisionShape(w, waist).isEmpty()
                            || rel.getY() == 1
                                    && (w.getBlockState(waist.below())
                                                    .getCollisionShape(w, waist.below())
                                                    .isEmpty()
                                            || w.getBlockState(waist.above())
                                                    .getCollisionShape(w, waist.above())
                                                    .isEmpty())) cost -= 16;
                    if (rel.getY() == 0) cost -= .15;
                }
                if (cost >= score) continue;
                Target t = new Target(site, pos, v.state(), contact, door);
                if (!valid(w, t)) continue;
                boolean sight = visible(w, e, t);
                if (!sight && (artillery || !door)) continue;
                if (!sight) cost += 90;
                if (cost < score) {
                    score = cost;
                    best = t;
                }
            }
        }
        return best;
    }

    void clear(ServerLevel w, Citizen mob) {
        if (target != null && blows > 0) w.destroyBlockProgress(mob.getId(), target.pos, -1);
        target = null;
        blows = 0;
    }

    boolean act(ServerLevel w, Citizen mob) {
        var city = mob.city;
        int now = mob.tickCount;
        if (!allowed(w, city)) {
            clear(w, mob);
            return false;
        }
        if (!valid(w, target) || now - started > 320) {
            clear(w, mob);
            if (now < scan) return false;
            target = find(w, mob, city, false);
            scan = now + 15;
            started = now;
        }
        if (target == null) return false;
        var pos = target.pos;
        Vec3 aim = Vec3.atCenterOf(pos);
        if (mob.getEyePosition().distanceToSqr(aim) > 2.85 * 2.85 || !visible(w, mob, target)) {
            mob.approach(target.approach, .56, 1.04);
            return true;
        }
        mob.getNavigation().stop();
        mob.getLookControl().setLookAt(aim.x, aim.y, aim.z, 55, 42);
        if (now < nextBlow) return true;
        nextBlow = now + 18;
        mob.swingForAttack(InteractionHand.MAIN_HAND);
        mob.playSound(
                target.door
                        ? SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR
                        : SoundEvents.ZOMBIE_ATTACK_IRON_DOOR,
                .52f,
                1.02f);
        int required =
                (target.door
                                ? (w.getBlockState(pos).is(Blocks.IRON_DOOR) ? 7 : 3)
                                : target.site.kind == Kind.GATE ? 6 : 4)
                        + target.site.tier
                        - 1;
        if (++blows < required) {
            w.destroyBlockProgress(mob.getId(), pos, Math.min(9, blows * 10 / required));
            return true;
        }
        if (target.door) mob.playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, .65f, .96f);
        breach(w, city, target);
        clear(w, mob);
        return true;
    }

    static void bombard(ServerLevel w, Machine unit, Colony c) {
        if (!allowed(w, c)) return;
        var barrier = find(w, unit, c, true);
        if (barrier == null) return;
        Combat.trail(w, unit.getEyePosition(), Vec3.atCenterOf(barrier.pos), true);
        breach(w, c, barrier);
    }

    private static void breach(ServerLevel w, Colony c, Target t) {
        if (!valid(w, t) || !allowed(w, c)) return;
        // Only a plan's exact door halves, central gate leaf or an exposed curtain-wall block.
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        var q = t.pos;
        w.levelEvent(2001, q, Block.getId(w.getBlockState(q)));
        if (t.door) w.setBlock(q.above(), Blocks.AIR.defaultBlockState(), flags);
        if (t.site.kind == Kind.GATE) w.setBlock(q.below(), Blocks.AIR.defaultBlockState(), flags);
        w.setBlock(q, Blocks.AIR.defaultBlockState(), flags);
        w.updateNeighborsAt(q, t.expected.getBlock());
        Construction.inspect(w, t.site, c.color);
        if (t.door || t.site.kind == Kind.GATE)
            c.tell("Выломан вход · " + t.site.kind.title + " №" + t.site.id + " · доступен ремонт");
    }
}
