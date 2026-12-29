package dev.tork.dominion;

import static dev.tork.dominion.Colony.Policy.*;
import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.Kind.*;

public final class Economy {
    private Economy() {}

    public static void second(Colony c) {
        second(c, person -> {});
    }

    static void second(Colony c, java.util.function.Consumer<Person> onRecovery) {
        c.clock++;
        var admitted = c.civic.operations.admitted(c);
        for (var p : c.people) {
            p.inBed = admitted.contains(p.id);
            if (p.convoy > 0) {
                if (--p.convoy == 0) {
                    p.pos = c.hall().door();
                    p.learn(12);
                }
                continue;
            }
            if (p.training > 0 && --p.training == 0)
                c.log(p.name + " приступает к работе · " + p.job.title);
            if (p.rest > 0) {
                p.rest--;
                p.energy = Math.min(100, p.energy + 3);
            }
            if (p.deployed) continue;
            if ((c.clock + 7 * p.id) % 24 == 0 && p.ready()) {
                if (c.sleeping() && !p.job.military()) p.energy = Math.min(100, p.energy + 6);
                else {
                    int expense = c.policy == SHIFTS ? 3 : 1;
                    if (p.missedMeals > 0) expense++;
                    if (c.civic.noisy(c, p)) expense += 2;
                    if (c.civic.enabled) {
                        if (c.civic.season() == Civic.Season.SUMMER
                                && c.civic.climate > 0
                                && p.job.basic()) expense++;
                        if (p.stat(Stats.STAMINA) >= 8) expense--;
                    }
                    if (p.trait() == Person.Trait.STURDY && (c.clock / 24) % 2 == 0) expense--;
                    p.energy = Math.max(0, p.energy - expense);
                    if (p.energy <= 10 && !c.conflict.active()) {
                        p.rest = 30;
                        p.activity = "Восстанавливает силы";
                    }
                }
            }
            if (p.wounds > 0) {
                int heal = p.trait() == Person.Trait.RESILIENT ? 2 : 1;
                if (p.inBed) {
                    heal += c.level(CLINIC) + (c.tech.contains(Tech.MEDICINE) ? 3 : 1);
                    if (c.civic.unlocked.contains(Civic.Upgrade.MEDIC)) heal += 2;
                }
                p.wounds = Math.max(0, p.wounds - heal);
                if (p.wounds == 0) {
                    p.health = 20;
                    p.inBed = false;
                    c.civic.operations.triage.remove((Integer) p.id);
                    p.remember(c.clock, 0, "Вернулся в строй после лечения", 1);
                    onRecovery.accept(p);
                    c.log(p.name + " возвращается в строй.");
                }
            }
        }
        if (c.clock % 12 == 0) shift(c);
        if (c.clock % 60 == 0) budget(c);
        if (c.clock % (c.civic.enabled && c.level(CANTEEN) == 0 ? 90 : 30) == 0) meals(c);
        if (c.clock % 4 == 0) pack(c);
        if (c.clock % 2 == 0
                && c.studying != null
                && c.count(Job.SCIENTIST) > 0
                && c.level(LAB) > 0) {
            c.research += Math.min(4, c.count(Job.SCIENTIST)) + c.level(LAB) - 1;
            if (c.research >= c.studying.points) {
                int old = c.era();
                c.tech.add(c.studying);
                c.tell(
                        "Изучено · "
                                + c.studying.title(c)
                                + (c.era() > old ? "   /   " + c.title() : ""));
                c.studying = null;
                c.research = 0;
                c.influence = Math.min(100, c.influence + 3);
            }
        }
        if (c.influence >= 45
                && Rations.servings(c.stock) >= 14
                && c.people.size() < c.capacity()) {
            if (++c.migrants >= (c.policy == RELIEF ? 60 : 95)) c.recruit();
        }
        if (c.people.size() < 3 && c.clock % 60 == 0) c.recruit();
        if (c.civic.enabled) c.civic.second(c);
        if (c.level(POWER) == 0) c.powered = false;
        if (c.traditional) return;
        for (var v : c.fleet) {
            if (v.enemy || v.deployed) continue;
            if (v.remaining > 0) {
                if (c.powered && c.count(Job.ENGINEER) > 0 && c.level(v.model.factory) > 0) {
                    v.remaining = Math.max(0, v.remaining - c.level(v.model.factory));
                    if (v.remaining == 0) c.tell("Сборка завершена · " + v.model.title);
                }
            } else if (v.driver == 0) {
                for (var p : c.people)
                    if (p.job == v.model.crew
                            && p.ready()
                            && c.fleet.stream().noneMatch(f -> f.driver == p.id)) {
                        v.driver = p.id;
                        break;
                    }
            }
        }
    }

    private static void budget(Colony c) {
        c.stock.add(COIN, c.people.size() / 3);
        if (Rations.servings(c.stock) > 20) c.influence++;
        if (c.policy == SHIFTS) c.influence -= 4;
        if (c.policy == RATIONS) c.influence -= 3;
        if (c.policy == RELIEF) {
            if (c.stock.spend(new Cargo().add(COIN, 3))) c.influence += 5;
            else {
                c.policy = BALANCED;
                c.tell("В казне нет денег на выплаты. Восстановлен обычный график.");
            }
        }
        c.influence = Math.clamp(c.influence, 10, 100);
        if (c.level(MARKET) > 0 && c.count(Job.TRADER) > 0) {
            for (var g : new Good[] {WOOD, STONE, BREAD, COAL})
                if (c.stock.get(g) >= 75 && c.civic.operations.lendable(c, g) >= 10) {
                    c.stock.add(g, -10).add(COIN, c.sellPrice() * c.count(Job.TRADER));
                    c.campaign.sold += 10;
                    break;
                }
        }
    }

    private static void meals(Colony c) {
        c.houseResidents();
        if (c.civic.enabled) {
            Dining.hunger(c);
            if (c.clock % 180 == 0
                    && !c.founding()
                    && !c.night
                    && c.portions == 0
                    && Rations.servings(c.provisions) == 0
                    && c.people.stream().anyMatch(p -> p.missedMeals > 0))
                c.tell(
                        c.level(CANTEEN) > 0
                                ? "Нет обеда. Проверь повара и бочку в столовой."
                                : "Горожане голодны. Открой «Склад → Еда → Ящик припасов» или"
                                        + " назначь логиста.");
            return;
        }
        int perServing = c.policy == RATIONS ? 6 : 4;
        int need = (c.people.size() + perServing - 1) / perServing;
        int available = Math.min(need, Rations.servings(c.stock)) * perServing;
        for (int i = 0; i < c.people.size(); i++) {
            var p = c.people.get((i + c.clock / 30) % c.people.size());
            if (p.deployed) continue;
            p.missedMeals = i < available ? 0 : Math.min(10, p.missedMeals + 1);
        }
        if (Rations.servings(c.stock) < need) {
            if (c.influence > 15) c.influence -= 4;
            if (c.clock % 90 == 0) c.tell("Не хватает еды. Назначь фермера и логиста.");
        }
        Rations.eat(c.stock, need);
    }

    private static void harvest(Colony c, Good g, int amount) {
        int free = c.space(g) - c.outbound.get(g);
        if (free > 0) c.outbound.add(g, Math.min(free, amount));
    }

    private static void pack(Colony c) {
        int porters =
                (int)
                        c.people.stream()
                                .filter(
                                        p ->
                                                p.job == Job.PORTER
                                                        && p.ready()
                                                        && p.deliverySite == 0
                                                        && !c.civic.operations.inClass(c, p))
                                .count();
        int capacity =
                porters * (8 + 4 * c.level(STORE)) + (c.tech.contains(Tech.AUTOMATION) ? 12 : 0);
        if (c.civic.unlocked.contains(Civic.Upgrade.PORT_FAST))
            capacity += Math.max(1, capacity * 15 / 100);
        if (c.civic.enabled && c.civic.wet && c.civic.routes.isEmpty()) capacity = capacity * 3 / 4;
        // Round-robin allocation keeps a busy lumber yard from starving the bakery.
        for (int i = 0; capacity > 0 && i < 64; i++) {
            int old = capacity;
            for (var g : Good.values()) {
                if (c.outbound.get(g) > 0 && c.space(g) > 0) {
                    c.outbound.add(g, -1);
                    c.stock.add(g, 1);
                    if (--capacity == 0) break;
                }
            }
            if (old == capacity) break;
        }
    }

    private static void shift(Colony c) {
        if (!c.traditional && (c.clock % (24 + 12 * c.level(POWER)) == 0 || !c.powered)) {
            c.powered =
                    c.level(POWER) > 0
                            && c.stock.spend(
                                    new Cargo()
                                            .add(COAL, c.tech.contains(Tech.POWER_GRID) ? 1 : 2));
        }
        if (c.sleeping() || c.civic.enabled && c.conflict.active()) return;
        for (var p : c.people) {
            if (p.job == Job.FREE
                    || p.job == Job.COOK
                    || c.civic.enabled
                            && (Worksites.physical(p.job)
                                    || p.job == Job.BUILDER
                                    || p.job == Job.PORTER
                                    || p.panicUntil > c.clock
                                    || !p.serving.isBlank()
                                    || c.mealLine.contains(p.id))) continue;
            if (!p.ready()
                    || p.job.military()
                    || p.underPressure()
                    || c.civic.operations.inClass(c, p)
                    || c.civic.operations.onBreak(c, p)) continue;
            int k = c.level(p.job.post);
            if (!p.job.basic() && k == 0) continue;
            p.learn(p.trait() == Person.Trait.QUICK && c.clock % 36 == 0 ? 2 : 1);
            int boost = (p.skill() - 1) / 2;
            if (p.trait() == Person.Trait.RESOURCEFUL && c.clock % 48 == 0) boost++;
            if (p.missedMeals >= 2 || p.energy < 20) boost--;
            if (c.civic.operations.mentoring(c, p)) boost--;
            if (c.civic.enabled)
                boost +=
                        (p.job == Job.ENGINEER
                                        ? p.fuelBonus()
                                        : (int) Math.floor(3 * p.aptitude()) - 1)
                                - c.civic.commutePenalty(c, p);
            switch (p.job) {
                case LOGGER ->
                        harvest(
                                c,
                                WOOD,
                                c.civic.harvestBonus(
                                        Job.LOGGER, Math.max(1, 2 + k * 3 + boost), c.clock, p.id));
                case FARMER -> {
                    int base =
                            Math.max(
                                    1,
                                    (2 + k * 3 + boost)
                                            * (c.tech.contains(Tech.AGRICULTURE) ? 3 : 2)
                                            / 2);
                    harvest(c, BREAD, c.civic.harvestBonus(Job.FARMER, base, c.clock, p.id));
                }
                case MINER -> {
                    harvest(c, STONE, 2 + 2 * k + boost);
                    if (k > 0) {
                        harvest(c, ORE, 2 + k + boost);
                        harvest(c, COAL, 2 + k);
                    }
                }
                case SMITH -> {
                    for (int i = 0;
                            i < k
                                    && c.space(STEEL) - c.outbound.get(STEEL)
                                            >= (c.tech.contains(Tech.AUTOMATION) ? 4 : 2);
                            i++) {
                        if (!c.stock.spend(
                                new Cargo()
                                        .add(ORE, 2)
                                        .add(
                                                COAL,
                                                c.traditional
                                                                && c.tech.contains(Tech.POWER_GRID)
                                                                && c.clock % 24 == 0
                                                        ? 0
                                                        : 1))) break;
                        harvest(c, STEEL, c.tech.contains(Tech.AUTOMATION) ? 4 : 2);
                    }
                }
                case ENGINEER -> {
                    if (c.traditional) continue;
                    if (c.powered && c.level(REFINERY) > 0)
                        harvest(c, FUEL, 3 * c.level(REFINERY) + boost);
                    if (c.powered
                            && c.level(ARMORY) > 0
                            && c.stock.get(AMMO) + c.outbound.get(AMMO) < 80
                            && c.stock.spend(new Cargo().add(STEEL, 1)))
                        harvest(c, AMMO, 8 * c.level(ARMORY));
                }
                default -> {}
            }
        }
    }
}
