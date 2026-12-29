package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.*;

/** Scan loaded shoreline only. A cast is cancelled if work stops or the water is drained. */
final class Angling {
    private record Spot(Point shore, BlockPos pool) {}

    private Spot spot;
    private int scan, waitUntil, reelAt, stuck;
    private Point last;

    private static Vec3 surface(BlockPos pool) {
        return Vec3.atBottomCenterOf(pool.above());
    }

    void stop(Citizen worker) {
        if (reelAt > 0) worker.hook(null);
        reelAt = 0;
    }

    void clear(Citizen worker) {
        stop(worker);
        spot = null;
        scan = stuck = waitUntil = 0;
    }

    private static boolean water(ServerLevel w, BlockPos at) {
        return w.isLoaded(at)
                && w.getBlockState(at).is(Blocks.WATER)
                && w.getFluidState(at).isSource()
                && w.getBlockState(at.above()).isAir()
                && w.getBlockState(at.above(2)).isAir();
    }

    private static boolean pool(ServerLevel w, BlockPos at) {
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) if (!water(w, at.offset(x, 0, z))) return false;
        return true;
    }

    private static boolean bank(ServerLevel w, Point q) {
        var at = q.pos();
        return w.isLoaded(at)
                && w.getWorldBorder().isWithinBounds(at)
                && w.getBlockState(at).getCollisionShape(w, at).isEmpty()
                && w.getFluidState(at).isEmpty()
                && w.getBlockState(at.above()).isAir()
                && w.getBlockState(at.below()).isFaceSturdy(w, at.below(), Direction.UP);
    }

    private Spot search(ServerLevel w, Citizen worker, Building b) {
        int radius = b.fishingRange(), width = 2 * radius + 1;
        // Visit concentric square rings in small batches to avoid full-radius searches per tick.
        for (int i = 0; i < 176; i++) {
            int t = scan++;
            if (t >= width * width) {
                scan = 0;
                waitUntil = worker.tickCount + 120;
                worker.worker.activity = "Рядом нужен открытый водоём 3×3 и подход к берегу";
                return null;
            }
            int ring = (int) Math.floor((Math.sqrt(t) + 1) * .5);
            if (ring < 1) continue;
            int edge = ring * 2,
                    delta = t - (edge - 1) * (edge - 1),
                    side = delta / edge,
                    step = delta % edge;
            int x =
                    switch (side) {
                        case 0 -> -ring + step;
                        case 1 -> ring;
                        case 2 -> ring - step;
                        default -> -ring;
                    };
            int z =
                    switch (side) {
                        case 0 -> -ring;
                        case 1 -> -ring + step;
                        case 2 -> ring;
                        default -> ring - step;
                    };
            if (x * x + z * z > radius * radius) continue;
            var q = Construction.surface(w, b.origin.x() + x, b.origin.z() + z);
            if (q == null
                    || Math.abs(q.y() - b.origin.y()) > 12
                    || !bank(w, q)
                    || Terrain.protectedColumn(worker.city, q.x(), q.z())) continue;
            for (var dir : Direction.Plane.HORIZONTAL) {
                var edgePos = q.pos().relative(dir);
                if (!w.isLoaded(edgePos)) continue;
                for (int drop = 1; drop <= 3; drop++) {
                    if (!water(w, edgePos.below(drop))) continue;
                    var pool = edgePos.below(drop).relative(dir);
                    if (!pool(w, pool)) continue;
                    var path = worker.getNavigation().createPath(q.pos(), 0);
                    if (path != null && path.canReach()) return new Spot(q, pool);
                }
            }
        }
        worker.worker.activity = "Ищет берег до " + radius + " м";
        return null;
    }

    void work(ServerLevel w, Citizen worker, Building b) {
        Person p = worker.worker;
        if (worker.tickCount < waitUntil) return;
        if (spot == null) spot = search(w, worker, b);
        if (spot == null) return;
        var q = spot.shore();
        var pool = spot.pool();
        if (!bank(w, q) || !pool(w, pool)) {
            stop(worker);
            spot = null;
            return;
        }
        if (!worker.approach(q, .76, .98)) {
            stop(worker);
            p.activity = "Идёт с удочкой к воде";
            if (p.pos.equals(last)) {
                if (++stuck > 50) {
                    spot = null;
                    stuck = 0;
                }
            } else {
                stuck = 0;
                last = p.pos;
            }
            return;
        }
        Vec3 at = surface(pool);
        var hit =
                w.clip(
                        new ClipContext(
                                worker.getEyePosition(),
                                at,
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                worker));
        if (hit.getType() != HitResult.Type.MISS) {
            stop(worker);
            spot = null;
            return;
        }
        worker.getLookControl().setLookAt(at.x, at.y + .7, at.z, 65, 35);
        worker.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
        var rod = Tools.stack(w, p);
        if (rod.isEmpty()) {
            stop(worker);
            return;
        }
        if (reelAt == 0) {
            worker.animate(Motion.CAST);
            int wait = 160 + w.getRandom().nextInt(140) - b.tier * 14;
            wait -= Math.round(20 * EnchantmentHelper.getFishingTimeReduction(w, rod, worker));
            reelAt =
                    worker.tickCount
                            + Math.clamp(
                                    (int)
                                            (wait
                                                    * (w.isRainingAt(pool.above()) ? .78 : 1)
                                                    / p.harvestPace(p.job)),
                                    55,
                                    400);
            worker.hook(pool);
            w.playSound(
                    null,
                    q.pos(),
                    SoundEvents.FISHING_BOBBER_THROW,
                    SoundSource.NEUTRAL,
                    .34f,
                    .95f);
        }
        p.activity = "Ждёт поклёвки · " + Math.max(1, (reelAt - worker.tickCount + 19) / 20) + " с";
        if (worker.tickCount < reelAt) {
            if ((reelAt - worker.tickCount) < 35 || worker.tickCount % 4 == 0)
                w.sendParticles(
                        ParticleTypes.FISHING, at.x, at.y + .02, at.z, 3, .18, .01, .18, .025);
            return;
        }
        var params =
                new LootParams.Builder(w)
                        .withParameter(LootContextParams.ORIGIN, at)
                        .withParameter(LootContextParams.TOOL, rod)
                        .withParameter(LootContextParams.THIS_ENTITY, worker)
                        .withLuck(EnchantmentHelper.getFishingLuckBonus(w, rod, worker))
                        .create(LootContextParamSets.FISHING);
        var fish =
                w.getServer()
                        .reloadableRegistries()
                        .getLootTable(BuiltInLootTables.FISHING_FISH)
                        .getRandomItems(params);
        w.playSound(null, pool, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, .4f, 1);
        w.sendParticles(ParticleTypes.SPLASH, at.x, at.y + .1, at.z, 10, .21, .08, .21, .035);
        for (var item : fish) ResidentInventory.collect(w, p, item);
        stop(worker);
        worker.animate(Motion.REEL);
        Tools.wear(w, worker.city, p);
        p.learn(3);
        p.returning = !p.bag.isEmpty();
        p.activity = "Вытягивает улов";
    }
}
