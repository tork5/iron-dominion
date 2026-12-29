package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** One runner per live resident. All products and supplies pass through the real inventory. */
final class Husbandry {
    private int retry, activePost, lastVisit;
    private Entity visiting;
    private Point lane;
    private final Angling angling = new Angling();

    void checkLine(Citizen worker) {
        if (worker.tickCount - lastVisit > 6) angling.stop(worker);
    }

    boolean work(Citizen worker, ServerLevel w) {
        var p = worker.worker;
        if (!p.job.post.rural()) return false;
        Colony c = worker.city;
        var post = c.workplace(p);
        if (post == null || post.pending() || !post.active()) {
            p.activity = "Ждёт своё рабочее здание";
            return true;
        }
        if (post.id != activePost) {
            visiting = null;
            activePost = post.id;
            angling.clear(worker);
            retry = 0;
        }
        if (p.returning && !p.bag.isEmpty()) return Worksites.unload(w, worker, post);
        if (!Tools.required(p.job).isEmpty() && !Tools.usable(c, p)) {
            p.activity = "Выдай лично · " + Tools.required(p.job);
            worker.walk(post.door(), .85);
            return true;
        }
        if (c.civic.storm || c.night) {
            p.activity = "Ждёт подходящей погоды";
            worker.walk(post.door(), .9);
            return true;
        }
        var bin = Materials.bin(w, post);
        if (bin == null) {
            p.activity = "Восстанови бочку";
            return true;
        }
        if (worker.tickCount < retry) return true;
        if (p.job == Job.FISHER) {
            lastVisit = worker.tickCount;
            angling.work(w, worker, post);
            return true;
        }
        tend(w, worker, post, bin);
        return true;
    }

    static boolean product(Kind k, ItemStack item) {
        return switch (k) {
            case SHEEPFOLD -> item.is(ItemTags.WOOL);
            case COWSHED -> item.is(Items.MILK_BUCKET);
            case COOP -> item.is(ItemTags.EGGS);
            case FISHERY -> item.is(ItemTags.FISHES);
            default -> false;
        };
    }

    private static BlockPos local(Building b, Entity e) {
        return e.blockPosition()
                .subtract(b.origin.pos())
                .rotate(Rotation.values()[(4 - b.turn) & 3]);
    }

    private static int pen(Building b, Entity e) {
        double dx = e.getX() - b.origin.x() - .5, dz = e.getZ() - b.origin.z() - .5;
        int dir = b.turn & 3;
        double x =
                switch (dir) {
                    case 1 -> dz;
                    case 2 -> -dx;
                    case 3 -> -dz;
                    default -> dx;
                };
        double z =
                switch (dir) {
                    case 1 -> -dx;
                    case 2 -> -dz;
                    case 3 -> dx;
                    default -> dz;
                };
        double y = e.getY() - b.origin.y();
        if (y < -.1 || y > 2.65 || Math.abs(x) < 1.07 || Math.abs(x) > 4.93 || z < 1.07 || z > 4.93)
            return 0;
        return x < 0 ? -1 : 1;
    }

    private static boolean eligible(Building b, Animal a) {
        if (!a.isAlive()
                || a.isLeashed()
                || a.isPassenger()
                || a.isVehicle()
                || a.hasCustomName()
                || pen(b, a) == 0) return false;
        return switch (b.kind) {
            case SHEEPFOLD -> a instanceof Sheep;
            case COWSHED -> a instanceof Cow;
            case PIGSTY -> a instanceof Pig;
            case COOP -> a instanceof Chicken;
            case RABBITRY -> a instanceof Rabbit;
            default -> false;
        };
    }

    private static Item supply(Building b, ItemStack s, boolean milk) {
        if (s.isEmpty() || !Materials.plain(s)) return Items.AIR;
        if (milk) return s.is(Items.BUCKET) ? Items.BUCKET : Items.AIR;
        boolean good =
                switch (b.kind) {
                    case COWSHED, SHEEPFOLD -> s.is(Items.WHEAT);
                    case PIGSTY -> s.is(Items.CARROT) || s.is(Items.POTATO) || s.is(Items.BEETROOT);
                    case COOP -> s.is(ItemTags.CHICKEN_FOOD);
                    case RABBITRY -> s.is(Items.CARROT) || s.is(Items.DANDELION);
                    default -> false;
                };
        return good ? s.getItem() : Items.AIR;
    }

    private static int supplySlot(Building b, Container bin, boolean milk) {
        for (int i = 0; i < bin.getContainerSize(); i++)
            if (supply(b, bin.getItem(i), milk) != Items.AIR) return i;
        return -1;
    }

    private static boolean witness(Citizen worker, Entity animal) {
        if (worker.hasLineOfSight(animal)) return true;
        // Look over the fence when the animal or its egg is below the top rail.
        var end = new Vec3(animal.getX(), worker.getY() + 1.59, animal.getZ());
        return worker.level()
                        .clip(
                                new net.minecraft.world.level.ClipContext(
                                        worker.getEyePosition(),
                                        end,
                                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                                        net.minecraft.world.level.ClipContext.Fluid.NONE,
                                        worker))
                        .getType()
                == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private boolean arrive(Citizen worker, Building b, Entity animal) {
        var p = worker.worker;
        if (worker.distanceToSqr(animal) <= 3.65 * 3.65 && witness(worker, animal)) {
            worker.getNavigation().stop();
            worker.getLookControl().setLookAt(animal, 55, 50);
            p.stalled = 0;
            visiting = null;
            return true;
        }
        if (animal != visiting
                || lane == null
                || lane.distance(new Point(animal.blockPosition())) > 4) {
            var cell = local(b, animal);
            int x = cell.getX(), z = Math.clamp(cell.getZ(), 2, 4);
            var center = b.origin.local(b.turn, 0, 0, z);
            var south = b.origin.local(b.turn, x, 0, 6);
            var outside = b.origin.local(b.turn, Integer.signum(x) * 6, 0, z);
            lane = Math.abs(x) <= 3 ? center : z == 4 ? south : outside;
            visiting = animal;
        }
        p.activity = "Идёт к загону";
        worker.approach(lane, .52, .97);
        if (!p.pos.equals(p.stalledPos)) {
            p.stalledPos = p.pos;
            p.stalled = 0;
        } else if (++p.stalled > 42) {
            lane = null;
            visiting = null;
            p.stalled = 0;
            p.activity = "Освободи проход вдоль загона";
            retry = worker.tickCount + 45;
            worker.walk(b.door(), .9);
        }
        return false;
    }

    private void tend(ServerLevel w, Citizen worker, Building b, Container bin) {
        var p = worker.worker;
        var c = worker.city;
        var pack = ResidentInventory.of(w, p);
        var bounds = new AABB(b.origin.pos()).inflate(5, 2, 5);
        var animals = w.getEntitiesOfClass(Animal.class, bounds, a -> eligible(b, a));
        b.livestock = animals.size();
        var drops =
                w.getEntitiesOfClass(
                        ItemEntity.class,
                        bounds,
                        e ->
                                e.isAlive()
                                        && pen(b, e) != 0
                                        && product(b.kind, e.getItem())
                                        && e.getOwner() == null
                                        && Materials.plain(e.getItem()));
        if (!drops.isEmpty()) {
            drops.sort(
                    Comparator.comparingDouble(e -> e == visiting ? -1 : worker.distanceToSqr(e)));
            var first = drops.getFirst();
            if (!arrive(worker, b, first)) return;
            for (var e : drops)
                if (worker.distanceToSqr(e) < 13.4 && witness(worker, e)) {
                    var stack = e.getItem().copy();
                    int n = Math.min(stack.getCount(), pack.room(stack));
                    if (n <= 0) continue;
                    ResidentInventory.collect(w, p, stack.split(n));
                    if (stack.isEmpty()) e.discard();
                    else e.setItem(stack);
                }
            worker.animate(Motion.TRANSFER);
            p.returning = !p.bag.isEmpty();
            p.learn(1);
            return;
        }
        animals.sort(Comparator.comparingDouble(a -> a == visiting ? -1 : worker.distanceToSqr(a)));
        var adults = animals.stream().filter(a -> !a.isBaby()).toList();
        if (p.job == Job.SHEPHERD) {
            for (var animal : adults)
                if (animal instanceof Sheep sheep && sheep.readyForShearing()) {
                    if (!arrive(worker, b, animal)) return;
                    sheep.shear(w, SoundSource.NEUTRAL, Tools.stack(w, p));
                    Tools.wear(w, c, p);
                    worker.animate(Motion.CRAFT);
                    p.activity = "Стрижёт овцу";
                    worked(worker, b);
                    return;
                }
        }
        if (!adults.isEmpty() && p.job == Job.COWHERD && c.clock >= b.milkReady) {
            if (pack.plainCount(Items.BUCKET) > 0) {
                var cow = adults.getFirst();
                if (!arrive(worker, b, cow)) return;
                if (!pack.use(Items.BUCKET)) return;
                ResidentInventory.collect(w, p, new ItemStack(Items.MILK_BUCKET));
                worker.animate(Motion.SERVE, Items.MILK_BUCKET);
                w.playSound(
                        null,
                        cow.blockPosition(),
                        SoundEvents.COW_MILK,
                        SoundSource.NEUTRAL,
                        .38f,
                        1);
                p.returning = true;
                b.milkReady =
                        c.clock + Math.max(20, (int) ((105 - 10 * b.tier) / p.harvestPace(p.job)));
                p.activity = "Доит корову";
                worked(worker, b);
                return;
            }
            int slot = supplySlot(b, bin, true);
            if (slot >= 0) {
                fetch(w, worker, b, bin, slot, 1);
                return;
            }
        }
        // A courting pair already consumes the next free place. Finish one pairing
        // before feeding any other adult, even when both pens have eligible couples.
        Animal next = null;
        if (animals.size() < b.herdLimit()) {
            var courting = adults.stream().filter(Animal::isInLove).toList();
            if (courting.size() < 2) {
                for (var a : adults) {
                    if (a.getAge() != 0 || !a.canFallInLove()) continue;
                    var partners = courting.isEmpty() ? adults : courting;
                    if (partners.stream()
                            .anyMatch(
                                    partner ->
                                            partner != a
                                                    && partner.getAge() == 0
                                                    && pen(b, a) == pen(b, partner))) {
                        next = a;
                        break;
                    }
                }
            }
            // A calf matures even without feed. Do not spend the last pair of rations
            // on growth or keep fetching food every few ticks until the barrel is empty.
            if (next == null && courting.isEmpty() && c.clock >= b.nextCalfFeed) {
                int stock = 0;
                for (Container storage : List.of(bin, pack))
                    for (int i = 0; i < storage.getContainerSize() && stock < 3; i++) {
                        var item = storage.getItem(i);
                        if (supply(b, item, false) != Items.AIR) stock += item.getCount();
                    }
                if (stock >= 3)
                    next =
                            animals.stream()
                                    .filter(Animal::isBaby)
                                    .min(Comparator.comparingInt(Animal::getAge))
                                    .orElse(null);
            }
        }
        int food = supplySlot(b, pack, false);
        if (next != null) {
            if (food < 0) {
                int f = supplySlot(b, bin, false);
                if (f >= 0) {
                    fetch(w, worker, b, bin, f, next.isBaby() ? 1 : 2);
                    return;
                }
            } else {
                var held = pack.getItem(food);
                if (!arrive(worker, b, next)) return;
                Item item = held.getItem();
                if (!next.isFood(held) || !pack.use(item)) return;
                if (next.isBaby()) {
                    next.ageUp(Math.max(1, -next.getAge() / 200), true);
                    b.nextCalfFeed = c.clock + 120;
                } else next.setInLove(null);
                worker.animate(Motion.SERVE, item);
                if (!Tools.required(p.job).isEmpty() && p.job != Job.SHEPHERD) Tools.wear(w, c, p);
                p.activity = "Кормит животных";
                worked(worker, b);
                return;
            }
        }
        if (!p.bag.isEmpty()) {
            p.returning = true;
            return;
        }
        p.activity =
                animals.isEmpty()
                        ? "Приведи животных в загоны"
                        : b.kind == Kind.COWSHED
                                        && c.clock >= b.milkReady
                                        && supplySlot(b, bin, true) < 0
                                ? "Положи пустое ведро в бочку"
                                : next != null
                                        ? "В бочке закончился корм"
                                        : animals.size() >= b.herdLimit()
                                                ? "Загон заполнен · " + animals.size()
                                                : animals.size() == 1
                                                                || adults.size() == 2
                                                                        && pen(b, adults.get(0))
                                                                                != pen(
                                                                                        b,
                                                                                        adults.get(
                                                                                                1))
                                                        ? "Нужна пара в одном загоне"
                                                        : "Следит за стадом · " + animals.size();
        retry = worker.tickCount + 28;
        worker.walk(b.door(), .8);
    }

    /** Aim for a walkable aisle, not the solid barrel or a wall behind it. */
    static boolean atBin(Citizen worker, Building b) {
        if (!b.kind.rural()) return worker.approach(b.bin, 2.4, .94);
        var cell = local(b, worker);
        int x = cell.getX(), z = cell.getZ();
        if (b.kind.pasture()
                && (z < -3
                        || z > 6
                        || (x != 0 && (z >= 0 || Math.abs(x) > (b.tier < 3 ? 1 : 2))))) {
            worker.approach(b.door(), .43, .98);
            return false;
        }
        if (b.kind == Kind.FISHERY && (Math.abs(x) > (b.tier < 3 ? 1 : 2) || z < -3 || z >= 2)) {
            worker.approach(b.origin.local(b.turn, 0, 1, 1), .7, .98);
            return false;
        }
        if (z >= 1) {
            var entrance = b.origin.local(b.turn, 0, 1, 1);
            if (z >= 2) {
                worker.approach(entrance, .49, .98);
                return false;
            }
            TownTraffic.admit(
                    (ServerLevel) worker.level(), worker, b.origin.local(b.turn, 0, 1, 0).pos());
        }
        var aisle = b.origin.local(b.turn, 0, 1, -1);
        return worker.approach(aisle, .64, .98) && WorkReach.near(worker, b.bin.pos());
    }

    private void fetch(ServerLevel w, Citizen worker, Building b, Container bin, int i, int count) {
        var p = worker.worker;
        p.activity = "Берёт припасы в бочке";
        if (!atBin(worker, b)) return;
        count = Math.min(count, ResidentInventory.of(w, p).room(bin.getItem(i)));
        if (count == 0) {
            p.returning = true;
            return;
        }
        ResidentInventory.collect(w, p, bin.removeItem(i, count));
        bin.setChanged();
        worker.animate(Motion.TRANSFER);
    }

    private void worked(Citizen worker, Building b) {
        var p = worker.worker;
        p.learn(2);
        retry = worker.tickCount + (int) Math.max(15, (70 - 7 * b.tier) / p.harvestPace(p.job));
    }
}
