package dev.tork.dominion;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;

import java.util.Comparator;

final class Combat {
    private Combat() {}

    static boolean opponent(Entity target, Colony c, boolean hostile) {
        if (!target.isAlive() || target.isSpectator()) return false;
        if (c.conflict.truce > 0
                && (hostile || target instanceof Citizen || target instanceof Machine))
            return false;
        if (target instanceof Citizen citizen)
            return citizen.city == c
                    && citizen.hostile() != hostile
                    && !citizen.isPassenger()
                    && (c.resistance != Resistance.PEACEFUL
                            || hostile
                            || c.conflict.defensive(citizen.foe));
        if (target instanceof Machine machine)
            return machine.city == c && machine.unit != null && machine.unit.enemy != hostile;
        if (target instanceof ServerPlayer player)
            return hostile && !player.isCreative() && c.members.containsKey(player.getUUID());
        return !hostile && target instanceof Enemy && target instanceof LivingEntity;
    }

    static boolean clear(ServerLevel w, Entity shooter, Vec3 from, Vec3 to) {
        return w.clip(
                                new ClipContext(
                                        from,
                                        to,
                                        ClipContext.Block.COLLIDER,
                                        ClipContext.Fluid.NONE,
                                        shooter))
                        .getType()
                == HitResult.Type.MISS;
    }

    static Entity nearest(ServerLevel w, Entity source, Colony c, boolean hostile, double radius) {
        return w
                .getEntities(
                        source,
                        source.getBoundingBox().inflate(radius),
                        e -> opponent(e, c, hostile) && source.distanceToSqr(e) <= radius * radius)
                .stream()
                .filter(
                        e ->
                                clear(
                                        w,
                                        source,
                                        source.getEyePosition(),
                                        e.getBoundingBox().getCenter()))
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(source)))
                .orElse(null);
    }

    static void trail(ServerLevel w, Vec3 from, Vec3 to, boolean heavy) {
        Vec3 delta = to.subtract(from);
        int n = Math.min(heavy ? 18 : 10, (int) (delta.length() / 1.2) + 1);
        for (int i = 1; i <= n; i++) {
            var p = from.add(delta.scale((double) i / n));
            w.sendParticles(
                    heavy ? ParticleTypes.FLAME : ParticleTypes.CRIT,
                    p.x,
                    p.y,
                    p.z,
                    1,
                    .025,
                    .025,
                    .025,
                    0);
        }
        w.sendParticles(
                heavy ? ParticleTypes.EXPLOSION : ParticleTypes.ELECTRIC_SPARK,
                to.x,
                to.y,
                to.z,
                heavy ? 1 : 4,
                .13,
                .14,
                .13,
                .04);
    }

    static void shot(ServerLevel w, Entity shooter, Entity victim, DamageSource source, float dmg) {
        var end = victim.getBoundingBox().getCenter();
        trail(w, shooter.getEyePosition(), end, false);
        shooter.playSound(Dominion.SHOT, .72f, 1.09f);
        victim.hurtServer(w, source, dmg);
    }

    // Acquire the sighted point from the driver's eyes. The actual shot still has to clear
    // any cover in front of the vehicle, even when the driver can see over it.
    static Vec3 aim(ServerLevel w, Machine v, ServerPlayer driver) {
        Vec3 start = driver.getEyePosition();
        Vec3 far = start.add(driver.getViewVector(1).scale(66));
        Vec3 end =
                w.clip(
                                new ClipContext(
                                        start,
                                        far,
                                        ClipContext.Block.COLLIDER,
                                        ClipContext.Fluid.NONE,
                                        driver))
                        .getLocation();
        for (Entity e :
                w.getEntities(
                        v, new AABB(start, end).inflate(1.0), e -> opponent(e, v.city, false))) {
            var hit = e.getBoundingBox().inflate(.12).clip(start, end);
            if (hit.isPresent()) end = hit.get();
        }
        return end;
    }

    static void blast(ServerLevel w, Machine v, Vec3 start, Vec3 target, ServerPlayer pilot) {
        var ray =
                w.clip(
                        new ClipContext(
                                start,
                                target,
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                v));
        Vec3 end = ray.getLocation();
        for (Entity e :
                w.getEntities(
                        v,
                        new AABB(start, end).inflate(1.7),
                        e -> opponent(e, v.city, v.unit.enemy))) {
            var hit = e.getBoundingBox().inflate(.35).clip(start, end);
            if (hit.isPresent()) end = hit.get();
        }
        trail(w, start, end, true);
        v.playSound(Dominion.IMPACT, .95f, v.airborne() ? 1.28f : .93f);
        var source =
                pilot != null
                        ? v.damageSources().playerAttack(pilot)
                        : v.damageSources().thrown(v, v);
        for (Entity e :
                w.getEntities(
                        v, new AABB(end, end).inflate(3), e -> opponent(e, v.city, v.unit.enemy))) {
            double distance = e.getBoundingBox().getCenter().distanceTo(end);
            if (distance < 3.6 && clear(w, v, end.lerp(start, .01), e.getBoundingBox().getCenter()))
                e.hurtServer(
                        w,
                        source,
                        (float) (v.unit.model == Vehicle.Model.TANK ? 18 : 10)
                                * (float) Math.max(.34, 1 - distance * .17)
                                * (v.unit.enemy ? (float) v.city.resistance.damage : 1f));
        }
    }
}
