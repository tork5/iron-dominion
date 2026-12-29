package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Each marked column is a possible planting spot. No rectangular fill or free seeds. */
final class Tillage {
    private Tillage() {}

    static final List<Item> SEEDS =
            List.of(Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BEETROOT_SEEDS);

    static boolean ripe(BlockState s) {
        return (s.is(WHEAT) || s.is(CARROTS) || s.is(POTATOES) || s.is(BEETROOTS))
                && s.getBlock() instanceof CropBlock crop
                && crop.isMaxAge(s);
    }

    static Item seed(CropBlock crop) {
        if (crop == BEETROOTS) return Items.BEETROOT_SEEDS;
        if (crop == POTATOES) return Items.POTATO;
        if (crop == CARROTS) return Items.CARROT;
        return Items.WHEAT_SEEDS;
    }

    private static Block crop(Item seed) {
        if (seed == Items.BEETROOT_SEEDS) return BEETROOTS;
        if (seed == Items.POTATO) return POTATOES;
        if (seed == Items.CARROT) return CARROTS;
        return WHEAT;
    }

    static boolean selected(Colony c, Building home, Point q) {
        for (var b : FarmLinks.gardens(c, home)) if (Worksites.inside(b, q)) return true;
        return false;
    }

    private static boolean empty(ServerLevel w, Point q) {
        var at = q.pos();
        var state = w.getBlockState(at);
        if (!state.isAir() && !state.is(SHORT_GRASS) && !state.is(FERN)) return false;
        var ground = w.getBlockState(at.below());
        return (ground.is(DIRT) || ground.is(GRASS_BLOCK) || ground.is(FARMLAND))
                && w.getRawBrightness(at, 0) >= 8;
    }

    private static int first(Container bin) {
        if (bin != null)
            for (int i = 0; i < bin.getContainerSize(); i++) {
                ItemStack s = bin.getItem(i);
                if (!s.isEmpty() && SEEDS.contains(s.getItem()) && Materials.plain(s)) return i;
            }
        return -1;
    }

    static Point find(ServerLevel w, Colony c, Building home, Building b, Person p) {
        int area = Worksites.area(b);
        if (area == 0) return null;
        int width = Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1;
        boolean supply =
                first(ResidentInventory.of(w, p)) >= 0 || first(Materials.bin(w, home)) >= 0;
        boolean need = false;
        for (int i = 0; i < Math.min(area, 96); i++) {
            int index = Math.floorMod(b.fieldCursor++, area);
            if (((index / width) & 1) != 0)
                index = index / width * width + width - 1 - index % width;
            var q = Worksites.column(w, b, index);
            if (q == null || !Worksites.openColumn(w, c, q) || Worksites.taken(c, p, q)) continue;
            if (ripe(w.getBlockState(q.pos()))) return q;
            if (!empty(w, q)) continue;
            if (supply) return q;
            need = true;
        }
        if (need) {
            p.activity = "В бочку нужны семена, морковь или картофель";
            p.blockedUntil = c.clock + 3;
        }
        return null;
    }

    static boolean approach(Citizen worker, Point q) {
        if (WorkReach.near(worker, q.pos())
                && worker.distanceToSqr(q.x() + .5, q.y(), q.z() + .5) < 2.65 * 2.65) {
            worker.getNavigation().stop();
            return true;
        }
        worker.approach(q, 1.4, .95);
        return false;
    }

    private static void waitAt(ServerLevel w, Person p, Point dest) {
        if (!p.pos.equals(p.stalledPos)) {
            p.stalledPos = p.pos;
            p.stalled = 0;
        } else if (++p.stalled > 46) {
            p.stalled = 0;
            Worksites.reset(w, p);
            p.activity = "Нет пути · " + dest.coords();
        }
    }

    static boolean plant(Citizen worker, ServerLevel w, Building home, Point q) {
        var p = worker.worker;
        var c = worker.city;
        var pack = ResidentInventory.of(w, p);
        var at = q.pos();
        if (!Worksites.openColumn(w, c, q)
                || !empty(w, q)
                || !q.equals(Construction.surface(w, q.x(), q.z()))) {
            Worksites.reset(w, p);
            return true;
        }
        int slot = first(pack);
        if (slot < 0) {
            var bin = Materials.bin(w, home);
            int i = first(bin);
            if (i < 0) {
                Worksites.reset(w, p);
                p.activity = "Положи семена в бочку дома фермера";
                p.blockedUntil = c.clock + 3;
                return true;
            }
            if (!worker.approach(home.bin, 2.4, .98)) {
                p.activity = "Идёт за семенами к бочке";
                waitAt(w, p, home.bin);
                return true;
            }
            int amount = Math.min(8, pack.room(bin.getItem(i)));
            if (amount == 0) {
                p.returning = true;
                return true;
            }
            ResidentInventory.collect(w, p, bin.removeItem(i, amount));
            bin.setChanged();
            p.stalled = 0;
            worker.animate(Motion.TRANSFER);
            return true;
        }
        if (!approach(worker, q)) {
            p.activity = "Идёт к грядке";
            waitAt(w, p, q);
            return true;
        }
        p.stalled = 0;
        p.activity = "Готовит землю и сеет";
        Item seed = pack.getItem(slot).getItem();
        worker.getLookControl().setLookAt(q.x() + .5, q.y() - .35, q.z() + .5, 50, 45);
        if (p.mining == 0) worker.animate(Motion.HOE);
        p.mining += 5;
        if (p.mining < Math.clamp(16 / p.harvestPace(Job.FARMER), 8, 32)) return true;
        BlockPos ground = at.below();
        var soil = w.getBlockState(ground);
        var grass = w.getBlockState(at);
        boolean till = !soil.is(FARMLAND);
        var sprout = crop(seed).defaultBlockState();
        if (till && !w.setBlock(ground, FARMLAND.defaultBlockState(), 3)) {
            Worksites.reset(w, p);
            return true;
        }
        if (sprout.canSurvive(w, at) && w.setBlock(at, sprout, 3)) {
            pack.use(seed);
            worker.planting(seed);
            if (till) {
                w.playSound(null, ground, SoundEvents.HOE_TILL, SoundSource.BLOCKS, .38f, 1);
                Tools.wear(w, c, p);
            }
            p.learn(1);
            FarmLinks.harvested(c, home, q);
        } else {
            if (till) w.setBlock(ground, soil, 3);
            if (!grass.isAir() && w.getBlockState(at).isAir()) w.setBlock(at, grass, 3);
        }
        Worksites.reset(w, p);
        return true;
    }
}
