package dev.tork.dominion;

import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.Kind.*;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A headless test of the legacy stock and research graph with a manually staffed fixture. Simulates
 * daytime work shifts, with nights skipped by sleeping. Physical combat and placement in the world
 * are tested independently in a Minecraft client.
 */
final class ProgressionChecks {
    private final Colony c =
            new Colony("Порт", new UUID(33, 17), "TorK", new Point(0, 84, 0), 0, 0, 1);

    private void waitFor(String goal, BooleanSupplier ready) {
        int start = c.clock;
        while (!ready.getAsBoolean()) {
            if (c.clock - start > 1500)
                throw new AssertionError(
                        "Blocked at "
                                + goal
                                + " after "
                                + c.clock
                                + " s. Stocks "
                                + c.stock.label()
                                + " jobs "
                                + c.people.stream().map(p -> p.job).toList());
            Economy.second(c);
            c.conflict.second(c);
            c.campaign.second(c);
            Building order = c.current();
            if (order != null && !c.sleeping()) {
                order.progress += c.rate();
                if (order.progress >= order.duration) c.completed(order);
            }
        }
    }

    private void order(String goal, Supplier<String> submit) {
        waitFor(goal, () -> submit.get().isEmpty());
    }

    private void build(Kind kind) {
        int i = c.plots.size();
        var b = new Building(0, kind, new Point((i % 5) * 13 - 26, 84, (i / 5) * 13 - 26), 0, 0);
        if (b.origin.equals(c.hall().origin)) b.origin = new Point(-26, 84, -26);
        if (b.origin.distance(c.hall().origin) + kind.r > c.radius()
                || c.plots.stream().anyMatch(b::overlaps)) throw new AssertionError("plot layout");
        order("build " + kind, () -> c.schedule(b));
        waitFor("finish " + kind, () -> b.active() && !b.pending());
    }

    private void upgrade(Kind kind) {
        var b = c.best(kind);
        int target = b.tier + 1;
        order("upgrade " + kind + " " + target, () -> c.schedule(b));
        waitFor("finish upgrade " + kind, () -> b.tier == target);
    }

    private void staff(Job job, int number) {
        while (c.people.stream().filter(p -> p.job == job).count() < number) {
            if (c.count(Job.FREE) == 0) order("recruit " + job, c::recruit);
            var extra =
                    c.people.stream()
                            .filter(p -> p.ready() && p.job == Job.FREE)
                            .findFirst()
                            .orElseThrow();
            order("train " + job, () -> c.assign(extra.id, job));
        }
        waitFor("staff " + job, () -> c.count(job) >= number);
    }

    private void research(Tech tech) {
        order("research " + tech, () -> c.startStudy(tech));
        waitFor("learn " + tech, () -> c.tech.contains(tech));
    }

    private void machine(Vehicle.Model model) {
        order("order " + model, () -> c.commission(model));
        var v = c.fleet.getLast();
        waitFor("commission " + model, () -> v.remaining == 0 && v.driver != 0);
        if (c.stock.get(BREAD) <= 0 || c.count(Job.PORTER) == 0)
            throw new AssertionError("city cannot sustain the campaign");
        System.out.println(
                "Headless tech-graph fixture: "
                        + model
                        + " crew ready at "
                        + c.clock
                        + " s, rival era "
                        + c.conflict.stage);
    }

    static void run() {
        new ProgressionChecks().play();
    }

    private void play() {
        int i = 0;
        for (var j :
                java.util.List.of(
                        Job.BUILDER, Job.BUILDER, Job.LOGGER, Job.FARMER, Job.PORTER, Job.GUARD))
            c.people.get(i++).reassign(j);
        build(HOME);
        build(FARM);
        build(MINE);
        staff(Job.MINER, 1);
        build(MILL);
        build(LAB);
        staff(Job.SCIENTIST, 1);
        build(BARRACKS);
        build(TOWER);
        staff(Job.GUARD, 2);
        if (c.clock >= c.rules.firstRaidSeconds()) throw new AssertionError("late first defence");
        research(Tech.MASONRY);
        build(SMITH);
        staff(Job.SMITH, 1);
        upgrade(HALL);
        upgrade(HOME);
        staff(Job.MINER, 2);
        staff(Job.SCIENTIST, 2);
        upgrade(LAB);
        upgrade(FARM);
        upgrade(SMITH);
        upgrade(MINE);
        research(Tech.INDUSTRY);
        build(POWER);
        upgrade(HALL);
        upgrade(HOME);
        staff(Job.ENGINEER, 1);
        build(REFINERY);
        build(ARMORY);
        upgrade(BARRACKS);
        upgrade(BARRACKS);
        research(Tech.SMALL_ARMS);
        research(Tech.ARMOR);
        build(GARAGE);
        staff(Job.TANKER, 1);
        machine(Vehicle.Model.TANK);
        research(Tech.FLIGHT);
        build(HELIPAD);
        build(HOME);
        staff(Job.PILOT, 1);
        machine(Vehicle.Model.HELI);
        if (c.fleet.size() != 2
                || c.era() != 5
                || c.people.stream().anyMatch(p -> p.gear.supplied()))
            throw new AssertionError("incomplete progression");
    }
}
