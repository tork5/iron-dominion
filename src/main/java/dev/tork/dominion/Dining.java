package dev.tork.dominion;

import static net.minecraft.world.item.Items.*;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.*;

final class Dining {
    private Dining() {}

    static boolean hasCook(Colony c) {
        return c.people.stream()
                .anyMatch(p -> p.job == Job.COOK && p.ready() && c.workplace(p) != null);
    }

    static int servings(Container bin) {
        if (bin == null) return 0;
        int n = 0, wheat = 0;
        for (int i = 0; i < bin.getContainerSize(); i++) {
            var stack = bin.getItem(i);
            if (!Materials.plain(stack)) continue;
            if (Rations.ready(Materials.id(stack.getItem()))) n += stack.getCount();
            if (stack.is(WHEAT)) wheat += stack.getCount();
        }
        return n + wheat / 3;
    }

    static String take(Container bin) {
        if (bin != null) {
            int grain = 0;
            for (int i = 0; i < bin.getContainerSize(); i++) {
                var food = bin.getItem(i);
                if (!Materials.plain(food)) continue;
                if (Rations.ready(Materials.id(food.getItem()))) {
                    var result = bin.removeItem(i, 1);
                    bin.setChanged();
                    return Materials.id(result.getItem());
                }
                if (food.is(WHEAT)) grain += food.getCount();
            }
            if (grain >= 3) {
                for (int i = 0, left = 3; i < bin.getContainerSize() && left > 0; i++) {
                    var wheat = bin.getItem(i);
                    if (wheat.is(WHEAT) && Materials.plain(wheat))
                        left -= bin.removeItem(i, left).getCount();
                }
                bin.setChanged();
                return Materials.id(BREAD);
            }
        }
        return "";
    }

    static Building kitchen(Colony c) {
        Building best = null;
        for (var site : c.plots)
            if (site.kind == Kind.CANTEEN
                    && site.active()
                    && !site.pending()
                    && (best == null || site.tier > best.tier)) best = site;
        return best;
    }

    static void update(ServerLevel w, Colony c) {
        var b = kitchen(c);
        var bin = Materials.bin(w, b);
        boolean service = b != null && hasCook(c);
        boolean crate = ProvisionCrate.available(w, c);
        if (crate) c.provisions.attach();
        c.portions = servings(bin);
        // Keep the existing provision for cooks and on-duty guards who cannot abandon a post.
        // Debit only actual ingredients at the serving point. Never debit the town warehouse.
        for (var p : c.people)
            if ((p.job == Job.COOK || p.job.military())
                    && p.ready()
                    && p.nextMeal <= c.clock
                    && p.serving.isBlank()
                    && p.entity != null
                    && !p.deployed
                    && p.convoy == 0) {
                String food = (p.job == Job.COOK || service) && c.portions > 0 ? take(bin) : "";
                if (!food.isEmpty()) c.portions--;
                else if (crate) food = Rations.take(c.provisions);
                if (!food.isEmpty()) {
                    p.missedMeals = 0;
                    p.nextMeal = c.clock + 180;
                }
            }
        // Keep the physical meal in the resident's hand even if a kitchen is closed mid-service.
        if (b == null)
            for (var p : c.people)
                if (!p.serving.isBlank() && p.seatNumber >= 0) {
                    p.seatNumber = -1;
                    p.seated = false;
                }
        int available =
                service && c.portions > 0 ? c.portions : crate ? Rations.servings(c.provisions) : 0;
        int capacity = Math.min(available, service && c.portions > 0 ? 4 : 2);
        if (c.conflict.active() || c.night || capacity == 0) {
            c.mealLine.clear();
            return;
        }
        c.mealLine.removeIf(
                id -> {
                    var p = c.person(id);
                    if (p == null) return true;
                    if (c.clock - p.joinedQueue > 70 * Math.max(1, c.speed)) {
                        p.nextMeal = c.clock + 40;
                        return true;
                    }
                    return !p.ready()
                            || p.job == Job.COOK
                            || p.panicUntil > c.clock
                            || !p.serving.isBlank()
                            || p.entity == null;
                });
        while (c.mealLine.size() > capacity) c.mealLine.removeLast();
        if (c.mealLine.size() >= capacity) return;
        for (var p : c.people) {
            if (p.job == Job.COOK
                    || p.job.military()
                    || p.deliverySite != 0
                    || p.returning
                    || !p.ready()
                    || p.entity == null
                    || !p.serving.isBlank()
                    || p.panicUntil > c.clock
                    || p.nextMeal > c.clock
                    || c.mealLine.contains(p.id)
                    || !w.isLoaded(p.pos.pos())) continue;
            p.joinedQueue = c.clock;
            c.mealLine.add(p.id);
            if (c.mealLine.size() >= capacity) break;
        }
    }

    static void hunger(Colony c) {
        for (var p : c.people) {
            if (p.deployed || p.convoy > 0 || p.nextMeal > c.clock || !p.serving.isEmpty())
                continue;
            if (c.founding() || c.night || c.conflict.active()) continue;
            if (c.clock - p.nextMeal >= 60) p.missedMeals = Math.min(10, p.missedMeals + 1);
        }
    }

    private static int freeSeat(Colony c) {
        for (int i = 0; i < 6; i++) {
            boolean free = true;
            for (var p : c.people)
                if (!p.serving.isEmpty() && p.seatNumber == i) {
                    free = false;
                    break;
                }
            if (free) return i;
        }
        return -1;
    }

    private static boolean inside(Citizen person, Building hall) {
        return person.getBlockY() >= hall.origin.y() + 1
                && person.getBlockY() <= hall.origin.y() + 2
                && Math.abs(person.getBlockX() - hall.origin.x()) < 3
                && Math.abs(person.getBlockZ() - hall.origin.z()) < 3;
    }

    private static boolean enter(Citizen person, Building hall) {
        if (inside(person, hall)) return true;
        var porch = hall.origin.local(hall.turn, 0, 1, 4);
        var aisle = hall.origin.local(hall.turn, 0, 1, 2);
        // Get to the front first. A route to the counter can end against the rear wall.
        boolean atDoor =
                person.distanceToSqr(porch.x() + .5, porch.y(), porch.z() + .5) < 2.7 * 2.7;
        person.approach(atDoor ? aisle : porch, atDoor ? .62 : 1.04, .98);
        return false;
    }

    /**
     * Only fresh food explicitly thrown from a member's hand, within arm's reach. Mined drops,
     * death loot, custom stacks and unattended items are not meals.
     */
    private static String gift(Citizen person, ServerLevel w) {
        for (var drop :
                w.getEntitiesOfClass(
                        ItemEntity.class, person.getBoundingBox().inflate(1.6, .65, 1.6))) {
            if (!drop.isAlive()
                    || drop.getAge() > 140
                    || drop.hasPickUpDelay()
                    || person.distanceToSqr(drop) > 3.24
                    || !(drop.getOwner() instanceof ServerPlayer player)
                    || !player.isAlive()
                    || !person.city.members.containsKey(player.getUUID())
                    || !person.hasLineOfSight(drop)) continue;
            var stack = drop.getItem();
            if (!Materials.plain(stack)) continue;
            String id = Materials.id(stack.getItem());
            if (!Rations.ready(id)) continue;
            var remaining = stack.copy();
            remaining.shrink(1);
            person.take(drop, 1);
            if (remaining.isEmpty()) drop.discard();
            else drop.setItem(remaining);
            return id;
        }
        return "";
    }

    private static void startEating(Citizen citizen) {
        var c = citizen.city;
        var p = citizen.worker;
        p.seated = true;
        p.eatingUntil = c.clock + Math.max(3, 3 * c.speed);
        citizen.getNavigation().stop();
        citizen.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Materials.item(p.serving)));
        citizen.startUsingItem(InteractionHand.MAIN_HAND);
    }

    private static void finishEating(Citizen citizen) {
        var p = citizen.worker;
        var c = citizen.city;
        citizen.stopUsingItem();
        p.serving = "";
        p.seatNumber = -1;
        p.seated = false;
        p.energy = Math.min(100, p.energy + 16);
        p.missedMeals = 0;
        p.fear = Math.max(0, p.fear - 6);
        p.nextMeal =
                c.clock
                        + (c.policy == Colony.Policy.RATIONS ? 245 : 180)
                        + Math.floorMod(7 * p.id, 50);
        citizen.heal(1.5f);
        citizen.dress();
    }

    static boolean work(Citizen citizen, ServerLevel w) {
        var c = citizen.city;
        var p = citizen.worker;
        var b = kitchen(c);
        if (p.serving.isBlank()
                && p.job != Job.COOK
                && p.nextMeal <= c.clock
                && !p.returning
                && p.deliverySite == 0) {
            String dish = gift(citizen, w);
            if (!dish.isEmpty()) {
                c.mealLine.remove((Integer) p.id);
                p.seatNumber = -1;
                p.seated = false;
                p.serving = dish;
                p.atCrate = false;
            }
        }
        if (!p.serving.isEmpty() && (p.seatNumber < 0 || b == null)) {
            if (!p.seated) startEating(citizen);
            p.activity = p.atCrate ? "Ест у ящика припасов" : "Ест угощение";
            if (c.clock >= p.eatingUntil) {
                finishEating(citizen);
                p.atCrate = false;
            }
            return true;
        }
        if (p.serving.isBlank()
                && c.mealLine.contains(p.id)
                && (b == null || c.portions <= 0 || !hasCook(c))) {
            if (!ProvisionCrate.available(w, c) || Rations.servings(c.provisions) == 0) {
                c.mealLine.remove((Integer) p.id);
                return false;
            }
            p.activity = "Идёт за едой в ратушу";
            if (!ProvisionCrate.approach(citizen)) return true;
            String dish = Rations.take(c.provisions);
            c.mealLine.remove((Integer) p.id);
            if (dish.isEmpty()) return false;
            p.seatNumber = -1;
            p.atCrate = true;
            p.serving = dish;
            p.activity = "Берёт еду из припасов";
            startEating(citizen);
            return true;
        }
        if (b == null) return false;
        if (!p.serving.isEmpty()) {
            var seat =
                    b.origin.local(b.turn, p.seatNumber % 2 == 0 ? 1 : -1, 1, 1 - p.seatNumber / 2);
            if (!p.seated) {
                p.activity = "Идёт к столу";
                if (!enter(citizen, b)) return true;
                if (!citizen.approach(seat, 1.12, .85)) {
                    // When a particular chair is obstructed, eat inside near the table.
                    if (c.clock - p.joinedQueue < 40 * Math.max(1, c.speed) || !inside(citizen, b))
                        return true;
                }
                startEating(citizen);
            }
            p.activity = "Обедает в столовой";
            var table =
                    b.origin.local(b.turn, p.seatNumber % 2 == 0 ? 2 : -2, 1, 1 - p.seatNumber / 2);
            citizen.getLookControl().setLookAt(table.x() + .5, table.y() + .8, table.z() + .5);
            if (c.clock >= p.eatingUntil) {
                if (c.civic.operations.feastUntil > c.clock) {
                    p.remember(c.clock, 0, "Общий обед в столовой", 1);
                    p.energy = Math.min(100, p.energy + 9);
                    p.fear = Math.max(0, p.fear - 14);
                    for (var q : c.people)
                        if (q != p && q.seated && p.bond.getOrDefault(q.id, 0) < 0) {
                            int bond = Math.min(0, p.bond.get(q.id) + 10);
                            p.relate(q, bond);
                            q.relate(p, bond);
                        }
                }
                finishEating(citizen);
            }
            return true;
        }
        var counter = b.origin.local(b.turn, 0, 1, 0);
        if (p.job == Job.COOK) {
            if (!enter(citizen, b)) {
                p.activity = p.routeBlocked ? "Нет пути к столовой" : "Идёт на кухню";
                return true;
            }
            p.activity =
                    c.portions == 0
                            ? "Нет продуктов"
                            : c.mealLine.isEmpty() ? "Готовит обед" : "Выдаёт порции";
            var station = b.origin.local(b.turn, 0, 1, -2);
            // The serving counter is a top slab. Route through a free aisle, never over the
            // counter.
            var side = b.origin.local(b.turn, 1, 1, -1);
            if (citizen.distanceToSqr(station.x() + .5, station.y(), station.z() + .5) > 1.95 * 1.95
                    && !citizen.approach(side, .69, .95)) return true;
            if (!citizen.approach(station, .82, .95)
                    || c.clock < c.nextServing
                    || c.mealLine.isEmpty()) return true;
            var next = c.person(c.mealLine.getFirst());
            int seat = freeSeat(c);
            if (next == null
                    || seat < 0
                    || next.entity == null
                    || !(w.getEntity(next.entity) instanceof Citizen guest)
                    || !inside(guest, b)
                    || guest.distanceToSqr(counter.x() + .5, counter.y(), counter.z() + .5) > 2.8
                    || guest.distanceToSqr(citizen) > 10
                    || !next.ready()
                    || !next.serving.isEmpty()) return true;
            String food = take(Materials.bin(w, b));
            if (food.isBlank()) return true;
            next.seatNumber = seat;
            next.serving = food;
            next.atCrate = false;
            next.seated = false;
            c.mealLine.removeFirst();
            c.nextServing = c.clock + Math.max(1, 4 - b.tier);
            c.portions = Math.max(0, c.portions - 1);
            citizen.getLookControl().setLookAt(guest, 40, 30);
            citizen.animate(Motion.SERVE, Materials.item(food));
            guest.dress();
            p.learn(2);
            return true;
        }
        int i = c.mealLine.indexOf(p.id);
        if (i < 0) return false;
        p.activity = i == 0 ? "Получает обед" : "Очередь в столовой · " + (i + 1);
        if (i < 3 && !enter(citizen, b)) return true;
        var place = b.origin.local(b.turn, 0, 1, i == 3 ? 4 : i);
        citizen.approach(place, i == 3 ? 1.08 : .74, .98);
        return true;
    }
}
