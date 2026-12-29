package dev.tork.dominion;

import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.Kind.*;

import com.google.gson.Gson;

import java.util.*;

/** Fast, deterministic checks. No external test framework or server installation needed. */
public final class SimulationChecks {
    private static int total;
    private static final UUID ID = new UUID(34, 81);
    private static final Gson JSON = new Gson();
    private static final Point START = new Point(-200, 84, 108);

    private static void check(boolean yes, String what) {
        total++;
        if (!yes) throw new AssertionError(what);
    }

    private static void giveSword(Person p) {
        p.gear.names.put(Loadout.Slot.HAND, "minecraft:iron_sword");
    }

    private static Colony fresh() {
        var c = new Colony("Город у реки", ID, "TorK", START, 1, 1, 1);
        // The pre-sited economy fixtures below use an explicitly staffed workforce.
        // New-world rules and physical work have separate checks.
        int i = 0;
        for (var j :
                List.of(Job.BUILDER, Job.BUILDER, Job.LOGGER, Job.FARMER, Job.PORTER, Job.GUARD))
            c.people.get(i++).reassign(j);
        giveSword(c.people.getLast());
        c.id = ID;
        c.conflict.init(c.id);
        return c;
    }

    private static Building add(Colony c, Kind k, int tier) {
        var b =
                new Building(
                        c.nextId++,
                        k,
                        START.plus((c.plots.size() % 4) * 13, 0, (c.plots.size() / 4) * 13),
                        2,
                        tier);
        c.plots.add(b);
        return b;
    }

    private static void run(Colony c, int steps) {
        for (int i = 0; i < steps; i++) {
            Economy.second(c);
            c.conflict.second(c);
            c.campaign.second(c);
            if (c.current() != null && !c.sleeping() && c.rate() > 0) {
                var b = c.current();
                b.progress += c.rate();
                if (b.progress >= b.duration) c.completed(b);
            }
        }
    }

    private static void start() {
        var c = fresh();
        check(c.people.size() == 6 && c.capacity() == 6, "six settlers");
        check(c.rate() == 2 && c.army() == 1, "initial staffing");
        check(c.office(ID) == Colony.Office.LEADER, "founder");
        check(!c.recruit().isEmpty() && c.people.size() == 6, "beds");
        check(
                !c.buildIssue(HALL).isEmpty() && !c.buildIssue(FORT).isEmpty(),
                "reserved blueprints");
        check(!c.buildIssue(HELIPAD).isEmpty(), "era gate");
        var plot = new Building(0, HOME, START.plus(14, 0, 0), 0, 0);
        int wood = c.stock.get(WOOD);
        check(
                c.schedule(plot).isEmpty() && c.stock.get(WOOD) == wood - HOME.wood,
                "reserved up front");
        check(c.current() == plot && plot.target == 1 && plot.tier == 0, "queued");
        int token = plot.id;
        check(
                !c.schedule(plot).isEmpty()
                        && plot.id == token
                        && c.queue.size() == 1
                        && c.stock.get(WOOD) == wood - HOME.wood,
                "double order rejected");
        run(c, Math.ceilDiv(plot.duration, c.rate()));
        check(c.capacity() == 10 && c.current() == null, "home");
        check(c.recruit().isEmpty() && c.people.getLast().job == Job.FREE, "immigration");
        check(!c.assign(c.people.getFirst().id, Job.PILOT).isEmpty(), "pilot before airfield");
        check(c.assign(c.people.getFirst().id, Job.FARMER).isEmpty(), "retrain");
        check(
                c.assign(c.people.get(1).id, Job.FARMER).isEmpty() && c.count(Job.BUILDER) == 0,
                "last builder may change career");
        check(c.researchIssue(Tech.MASONRY).length() > 0, "research prerequisites");
        check(c.upgradeIssue(plot).length() > 0, "era required for building");
        check(c.capacity() < 11, "beds invariant");
        var copy = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                copy.name.equals(c.name) && copy.people.size() == 7 && copy.office(ID).build(),
                "save identity");
        check(
                copy.hall().origin.equals(START) && copy.hall().door().equals(START.plus(-6, 0, 0)),
                "orientation");
        check(copy.stock.get(WOOD) == c.stock.get(WOOD), "cargo saved");
        run(c, 400);
        run(copy, 400);
        check(JSON.toJson(c).equals(JSON.toJson(copy)), "deterministic continuation");
    }

    private static void supply() {
        var c = fresh();
        Person porter = c.people.get(4);
        porter.rest = 40;
        run(c, 24);
        check(c.outbound.get(WOOD) == 4 && c.stock.get(WOOD) == 105, "uncollected inventory");
        run(c, 16);
        check(c.outbound.get(WOOD) + c.outbound.get(BREAD) == 4, "porter capacity");
        run(c, 4);
        check(c.outbound.get(WOOD) == 0 && c.stock.get(WOOD) > 105, "porter");
        check(!c.trade(WOOD, true).isEmpty(), "trade requires market");
        add(c, MARKET, 1);
        int money = c.stock.get(COIN), wood = c.stock.get(WOOD);
        check(
                c.trade(WOOD, true).isEmpty()
                        && c.stock.get(WOOD) == wood + 10
                        && c.stock.get(COIN) == money - 8,
                "buy");
        check(
                c.trade(WOOD, false).isEmpty()
                        && c.stock.get(WOOD) == wood
                        && c.stock.get(COIN) == money - 3,
                "sell");
        c.stock.add(COIN, -100);
        check(!c.trade(WOOD, true).isEmpty() && c.stock.get(WOOD) == wood, "atomic trade");
        var treasury = Cargo.supplies(8, 12, 0);
        check(
                !treasury.spend(Cargo.supplies(9, 2, 0)) && treasury.get(STONE) == 12,
                "atomic cargo");
        int prev = c.stock.get(WOOD);
        c.night = true;
        run(c, 120);
        check(prev == c.stock.get(WOOD), "night");
        c.policy = Colony.Policy.SHIFTS;
        run(c, 36);
        check(prev < c.stock.get(WOOD), "night shift");
        c.stock.add(WOOD, 1_000_000);
        run(c, 500);
        check(c.stock.get(WOOD) <= 1_000_000 && c.outbound.get(WOOD) == 0, "limits");
    }

    private static void advancement() {
        var c = fresh();
        add(c, LAB, 1);
        add(c, MINE, 1);
        c.arrive(Job.SCIENTIST);
        check(c.startStudy(Tech.MASONRY).isEmpty(), "study starts");
        check(!c.startStudy(Tech.MASONRY).isEmpty(), "single study");
        run(c, 160);
        check(c.era() == 2 && c.tech.contains(Tech.MASONRY), "new era");
        check(c.schedule(c.hall()).isEmpty(), "hall upgrade");
        run(c, 30);
        check(c.hall().tier == 2 && c.radius() == 66, "area");
        c.stock.add(Cargo.supplies(250, 250, 180)).add(COAL, 190).add(ORE, 180);
        add(c, SMITH, 1);
        add(c, REFINERY, 1);
        add(c, GARAGE, 1);
        add(c, POWER, 1);
        add(c, HELIPAD, 1);
        add(c, BARRACKS, 3);
        add(c, ARMORY, 1);
        add(c, HOME, 4);
        add(c, FARM, 3);
        add(c, STORE, 3);
        c.arrive(Job.ENGINEER);
        c.arrive(Job.SMITH);
        c.arrive(Job.MINER);
        for (var tech :
                List.of(Tech.INDUSTRY, Tech.SMALL_ARMS, Tech.ARMOR, Tech.FLIGHT, Tech.AUTOMATION)) {
            check(c.startStudy(tech).isEmpty(), "start " + tech);
            int elapsed = 0;
            while (c.studying != null && elapsed < tech.points * 2 + 32) {
                run(c, 1);
                elapsed++;
            }
            check(Math.abs(elapsed - tech.points * 2) <= 30, "at most one rest window per study");
            check(c.tech.contains(tech), "finish " + tech);
        }
        check(c.era() == 6 && c.powered && c.stock.get(STEEL) > 0, "industry");
        check(
                c.people.stream().noneMatch(a -> a.gear.weapon() == FieldKit.Weapon.GUN),
                "industry never arms soldiers automatically");
        for (var m : Vehicle.Model.values()) {
            c.arrive(m.crew);
            check(c.commission(m).isEmpty(), "commission " + m);
            check(!c.commission(m).isEmpty(), "assembly reserved");
            run(c, m.seconds + 1);
            var v = c.fleet.getLast();
            check(v.remaining == 0 && v.driver != 0, "crew " + m);
            v.fuel = 40;
            v.hp = 50;
            v.ammo = 0;
            check(
                    c.service(v).isEmpty() && v.fuel == 100 && v.hp == m.hp && v.ammo == 24,
                    "maintenance");
        }
        check(!c.researchIssue(Tech.AUTOMATION).isEmpty(), "no duplicates");
    }

    private static void politics() {
        var c = fresh();
        run(c, 501);
        check(c.conflict.stage == 1, "slower first era");
        run(c, 1600);
        check(c.conflict.stage == 2, "enemy advance");
        check(c.conflict.scoutDate < 0, "fog of war");
        add(c, BARRACKS, 1);
        c.arrive(Job.SCOUT);
        giveSword(c.people.getLast());
        run(c, 60);
        check(c.conflict.scoutStage == 2, "intel");
        var e = c.conflict;
        int age = e.age;
        e.reward(c, Conflict.Target.WORKS);
        run(c, 270);
        check(e.age == age, "production sabotage");
        run(c, 1);
        check(e.age == age + 1, "sabotage is temporary");
        int win = c.wins;
        e.reward(c, Conflict.Target.WAREHOUSE);
        check(win == c.wins, "no double reward");
        check(e.raid(c, Conflict.Target.CAMP).isEmpty() && c.army() == 0, "sortie");
        check(!e.raid(c, Conflict.Target.CAMP).isEmpty(), "concurrent sortie");
        e.retreat(c);
        run(c, 15);
        check(c.army() == 2 && e.mission == null, "retreat");
        int won = 0, lost = 0, deaths = 0;
        for (int i = 1; i <= 200; i++) {
            c = fresh();
            c.arrive(Job.GUARD);
            giveSword(c.people.getLast());
            e = c.conflict;
            e.init(new UUID(1000, i));
            check(e.raid(c, Conflict.Target.RESEARCH).isEmpty(), "send " + i);
            run(c, 85);
            won += c.wins;
            lost += c.defeats;
            deaths += c.losses;
            check(c.people.stream().noneMatch(p -> p.deployed) && e.mission == null, "return");
            check((c.wins == 1) == (e.delay > 0), "only winners delay opponent");
        }
        check(won > 0 && lost > 0 && deaths > 0 && deaths < lost, "risk and reward");
        System.out.println(
                "200 raids: "
                        + won
                        + " successes, "
                        + lost
                        + " failures, "
                        + deaths
                        + " casualties");
    }

    private static void recovery() {
        var c = fresh();
        var patient = c.people.getFirst();
        patient.wounds = 1;
        patient.health = 3;
        var events = new ArrayList<Person>();
        Economy.second(c, events::add);
        Economy.second(c, events::add);
        check(
                events.equals(List.of(patient)) && patient.health == 20 && patient.ready(),
                "one recovery for the live entity");
        var restored = JSON.fromJson(JSON.toJson(c), Colony.class).person(patient.id);
        check(restored.health == 20 && restored.wounds == 0, "recovery survives a reload");
    }

    private static void residents() {
        var c = fresh();
        var home = add(c, HOME, 1);
        c.houseResidents();
        check(c.people.stream().filter(p -> p.home == home.id).count() == 4, "family housing");
        home.integrity = 30;
        c.houseResidents();
        check(c.people.stream().allMatch(p -> p.home == c.hall().id), "return to bunks");
        c.stock.add(BREAD, -100);
        c.night = true;
        run(c, 60);
        check(c.people.stream().allMatch(p -> p.missedMeals > 0), "food shortage");
        c.stock.add(BREAD, 20);
        run(c, 30);
        check(c.people.stream().allMatch(p -> p.missedMeals == 0), "food restored");
        var p = c.people.getFirst();
        p.energy = 10;
        c.policy = Colony.Policy.SHIFTS;
        run(c, 24);
        check(!p.ready() && p.rest > 0, "tired workers rest");
        run(c, 31);
        check(p.ready() && p.energy >= 80, "worker recovered");
    }

    private static void armoredSorties() {
        int wins = 0, losses = 0, machines = 0;
        for (int i = 1; i <= 180; i++) {
            var c = fresh();
            c.conflict.init(new UUID(512, 17L * i));
            c.arrive(Job.GUARD);
            giveSword(c.people.getLast());
            var model = Vehicle.Model.values()[i % 2];
            c.arrive(model.crew);
            Person driver = c.people.getLast();
            var vehicle = new Vehicle(c.nextId++, model, c.hall().door(), false);
            vehicle.remaining = 0;
            vehicle.driver = driver.id;
            c.fleet.add(vehicle);
            var e = c.conflict;
            int bread = c.stock.get(BREAD);
            int raw = e.chance(c, Conflict.Target.WORKS);
            vehicle.hp = 1;
            check(
                    !e.raid(c, Conflict.Target.WORKS, vehicle).isEmpty()
                            && c.stock.get(BREAD) == bread,
                    "no broken escort");
            vehicle.hp = model.hp;
            check(e.raid(c, Conflict.Target.WORKS, vehicle).isEmpty(), "attach escort");
            check(
                    vehicle.deployed
                            && driver.deployed
                            && e.sortieChance == Math.min(95, raw + vehicle.escortBonus()),
                    "escort bonus and commitment");
            check(
                    vehicle.fuel == 82 && vehicle.ammo == 8 && c.stock.get(BREAD) == bread - 9,
                    "expedition cost");
            check(!c.service(vehicle).isEmpty(), "no remote maintenance");
            run(c, 12);
            var saved = JSON.fromJson(JSON.toJson(c), Colony.class);
            run(c, 90);
            run(saved, 90);
            check(JSON.toJson(c).equals(JSON.toJson(saved)), "sortie persisted");
            check(
                    e.mission == null
                            && c.people.stream().noneMatch(p -> p.deployed)
                            && c.fleet.stream().noneMatch(v -> v.deployed),
                    "return");
            check(c.fleet.isEmpty() == (c.machineLosses != 0), "loss ledger");
            wins += c.wins;
            losses += c.defeats;
            machines += c.machineLosses;
        }
        check(wins > 0 && losses > 0 && machines > 0, "escort is not a guaranteed win");
        System.out.println(
                "180 escorted raids: "
                        + wins
                        + " successes, "
                        + losses
                        + " failures, "
                        + machines
                        + " lost machines");
        var c = fresh();
        c.studying = Tech.FLIGHT;
        c.conflict.reward(c, Conflict.Target.RESEARCH);
        int income = c.research;
        c.conflict.fortRecovery = 0;
        c.conflict.reward(c, Conflict.Target.RESEARCH);
        check(income > 0 && income == c.research, "a single boost per research project");
    }

    private static void settings() {
        var c = fresh();
        c.rules =
                Rules.parse(
                        com.google.gson.JsonParser.parseString(
                                        "{\"residents\":10,\"soldiers\":1,\"plots\":999}")
                                .getAsJsonObject());
        add(c, HOME, 5);
        add(c, BARRACKS, 1);
        check(
                c.capacity() == 10 && c.rules.plots() == 160 && c.rules.vehicles() == 8,
                "configuration defaults and bounds");
        check(!c.assign(c.people.get(2).id, Job.GUARD).isEmpty(), "military cap");
        check(
                JSON.fromJson(JSON.toJson(c), Colony.class).rules.equals(c.rules),
                "settings survive reload");
    }

    private static void diplomacy() {
        var c = fresh();
        run(c, 260);
        var plan = c.campaign;
        check(plan.petition == Campaign.Proposal.FAMILIES, "first petition");
        int stock = c.stock.get(BREAD);
        check(
                !plan.decide(c, plan.serial, 0).isEmpty() && c.stock.get(BREAD) == stock,
                "check homes before paying");
        add(c, HOME, 2);
        check(plan.decide(c, plan.serial, 0).isEmpty() && c.people.size() == 7, "help settlers");
        int after = c.stock.get(BREAD);
        check(
                !plan.decide(c, plan.serial, 0).isEmpty() && c.stock.get(BREAD) == after,
                "second vote rejected");
        run(c, 330);
        check(plan.petition != null && plan.serial == 2, "next proposal");
        check(!plan.decide(c, 1, 1).isEmpty(), "old packet rejected");
        run(c, 185);
        check(plan.petition == null, "expiry");
        for (var g : Good.values()) c.stock.add(g, 600);
        add(c, HOME, 5);
        add(c, CLINIC, 1);
        add(c, MINE, 2);
        add(c, LAB, 3);
        add(c, POWER, 3);
        add(c, MARKET, 3);
        for (var j :
                List.of(
                        Job.SCIENTIST,
                        Job.SCIENTIST,
                        Job.GUARD,
                        Job.MINER,
                        Job.DOCTOR,
                        Job.ENGINEER)) c.arrive(j);
        c.people.stream().filter(p -> p.job == Job.GUARD).forEach(SimulationChecks::giveSword);
        c.tech.addAll(List.of(Tech.values()));
        c.hall().tier = 5;
        c.powered = true;
        for (var p : Campaign.Proposal.values()) {
            plan.petition = p;
            plan.partner = p.ordinal() % 3;
            plan.serial++;
            check(plan.decide(c, plan.serial, 0).isEmpty(), "resolve " + p);
        }
        check(c.people.stream().filter(p -> p.convoy > 0).count() == 2, "convoy staffing");
        check(plan.start(c).isEmpty(), "project begins");
        c.powered = false;
        plan.second(c);
        check(plan.project == 480, "blackout");
        c.powered = true;
        plan.defended = 3;
        plan.raids = 2;
        plan.sold = 300;
        run(c, 480);
        check(plan.medals.size() == 4 && plan.allies() == 3, "all four distinctions");
        check(!plan.start(c).isEmpty() && plan.project == 0, "one final project");
    }

    private static void endurance() {
        var c = fresh();
        for (int i = 1; i <= 5; i++) add(c, HOME, 5);
        for (var kind : Kind.values()) if (kind != HALL && !kind.enemy()) add(c, kind, 5);
        while (c.people.size() < c.capacity())
            c.arrive(Job.values()[c.people.size() % Job.values().length]);
        c.tech.addAll(List.of(Tech.values()));
        c.hall().tier = 5;
        c.stock.add(COAL, 200).add(ORE, 100);
        for (int i = 0; i < 96; i++) {
            c.night = i % 3 == 2;
            c.policy = Colony.Policy.values()[i / 5 % 4];
            run(c, 200);
            check(c.people.size() == 60 && c.clock == (i + 1) * 200, "long simulation");
            check(
                    c.influence >= 10 && c.influence <= 100 && c.journal.size() <= 36,
                    "bounded history");
            for (var p : c.people)
                check(p.energy >= 0 && p.energy <= 100 && p.home > 0, "resident bounds");
            for (var g : Good.values())
                check(c.stock.get(g) >= 0 && c.outbound.get(g) >= 0, "no shortages below zero");
            if (i % 10 == 0) c = JSON.fromJson(JSON.toJson(c), Colony.class);
        }
        check(
                c.conflict.stage == 6 && c.people.stream().anyMatch(a -> a.skill() == 5),
                "long-term progression");
        System.out.println(
                "60 residents for 19200 seconds, snapshot "
                        + JSON.toJson(c).length()
                        + " characters");
    }

    private static void civicSystems() {
        var c = fresh();
        c.civic.enabled = true;
        check(!c.buildIssue(HOME).isEmpty(), "new city requires building service");
        add(c, BUILDER, 1);
        c.civic.refreshServices(c);
        check(c.buildIssue(HOME).isEmpty(), "ready building service unlocks housing");
        var builder = c.people.getFirst();
        double old = c.workRate();
        for (var stat : Stats.forJob(Job.BUILDER)) builder.stats.put(stat, 0);
        check(c.workRate() > 0, "zero aptitude can build");
        double poor = c.workRate();
        for (var stat : Stats.forJob(Job.BUILDER)) builder.stats.put(stat, 10);
        check(c.workRate() > poor, "aptitude changes construction speed");
        builder.learn(34);
        builder.reassign(Job.MINER);
        check(builder.xp == 0, "separate profession experience");
        builder.reassign(Job.BUILDER);
        check(builder.xp == 34, "profession experience kept");
        c.civic.activeDays = 25;
        check(
                c.civic.season() == Civic.Season.WINTER && c.civic.seasonYield(c.clock) < 0,
                "winter yield");
        add(c, GREENHOUSE, 1);
        c.civic.refreshServices(c);
        check(c.civic.seasonYield(c.clock) == 0, "greenhouse mitigates winter");
        c.hall().tier = 2;
        add(c, LAB, 1);
        c.arrive(Job.SCIENTIST);
        check(c.civic.study(c, Civic.Upgrade.HEART).isEmpty(), "civic research starts");
        for (int i = 0; i < 60; i++) Economy.second(c);
        check(c.civic.unlocked.contains(Civic.Upgrade.HEART), "civic research completes");
        check(c.civic.installPlayer(c, c.owner, Civic.Upgrade.HEART), "personal study activates");
        check(
                !c.civic.installPlayer(c, c.owner, Civic.Upgrade.HEART),
                "personal study charged once");
        c.resistance = Resistance.PEACEFUL;
        check(!c.conflict.raid(c, Conflict.Target.CAMP).isEmpty(), "no automatic peaceful sortie");
        var route = new Civic.Route(START, START.plus(8, 0, 0));
        c.civic.routes.add(route);
        var terrain =
                new Terrain.Order(
                        Terrain.Mode.FILL,
                        Terrain.Material.WOOD,
                        START,
                        START,
                        List.of(START),
                        List.of(),
                        0,
                        1,
                        "");
        c.civic.works.add(terrain);
        c.civic.posts.put(builder.id, new Civic.Post(START, 1, true));
        var after = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                after.civic.routes.getFirst().equals(route)
                        && after.civic.works.getFirst().equals(terrain)
                        && after.civic.posts.get(builder.id).facing() == 1,
                "construction and post persistence");
        check(
                after.civic.has(c.owner, Civic.Upgrade.HEART) && after.civic.activeDays == 25,
                "calendar and upgrade persistence");
        var easy = fresh();
        easy.resistance = Resistance.EASY;
        var hard = fresh();
        hard.resistance = Resistance.HARD;
        for (int i = 0; i < 2100; i++) {
            easy.clock++;
            hard.clock++;
            easy.conflict.second(easy);
            hard.conflict.second(hard);
        }
        check(
                hard.conflict.age > easy.conflict.age && hard.conflict.stage > easy.conflict.stage,
                "difficulty changes rival growth");
        check(
                Resistance.HARD.delay(540) < Resistance.NORMAL.delay(540)
                        && Resistance.EASY.delay(540) > Resistance.NORMAL.delay(540),
                "difficulty changes raid spacing");
    }

    private static void scenarios() {
        var c = fresh();
        var e = c.conflict;
        e.age = 700;
        e.stage = 2;
        e.units.add(new Conflict.Raider());
        var bandit = new Conflict.Raider();
        bandit.bandit = bandit.sentry = true;
        e.units.add(bandit);
        c.fleet.add(new Vehicle(31, Vehicle.Model.TANK, START, true));
        e.mission = Conflict.Target.WORKS;
        WorldConflict.apply(c, false, Resistance.NIGHTMARE, net.minecraft.world.Difficulty.EASY);
        check(
                !c.rivalEnabled
                        && c.resistance == Resistance.NIGHTMARE
                        && e.units.equals(List.of(bandit)),
                "solo removes rival forces and keeps bandit guards at independent difficulty");
        check(c.fleet.isEmpty() && e.mission == null, "rival vehicle and sortie removed");
        run(c, 240);
        check(e.age == 700 && e.stage == 2, "no rival research in one-nation scenario");
        int count = c.resistance.groupSize(c, true);
        e.waveNumber = 11;
        check(c.resistance.groupSize(c, true) > count, "later waves grow");
        e.battleSeconds = 2;
        var wave = new Conflict.Raider();
        wave.bandit = true;
        e.units.add(wave);
        WorldConflict.apply(
                c, false, Resistance.NIGHTMARE, net.minecraft.world.Difficulty.PEACEFUL);
        check(
                c.resistance == Resistance.PEACEFUL && c.enemyPreset == Resistance.NIGHTMARE,
                "peaceful mobs suppress waves without changing saved choice");
        check(
                !e.active() && e.units.equals(List.of(bandit)),
                "peaceful stops active wave, leaves guards");
        WorldConflict.apply(c, false, Resistance.NIGHTMARE, net.minecraft.world.Difficulty.EASY);
        check(
                c.resistance == Resistance.NIGHTMARE && e.left(c) > 0,
                "unpausing gives a warning interval");
        e.campRecovery = 0;
        int raids = c.campaign.raids;
        e.reward(c, Conflict.Target.RESEARCH);
        check(c.campaign.raids == raids, "no hidden rival rewards while disabled");
        c.campaign.defended = 5;
        c.campaign.second(c);
        check(c.campaign.medals.contains(Campaign.Path.MILITARY), "solo defense goal");
        WorldConflict.apply(c, true, Resistance.PEACEFUL, net.minecraft.world.Difficulty.HARD);
        check(
                c.rivalEnabled && c.resistance == Resistance.PEACEFUL,
                "peaceful enemies suppress waves even with hard vanilla mobs");
        var restored = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                restored.rivalEnabled && restored.enemyPreset == Resistance.PEACEFUL,
                "scenario and preset survive save");
    }

    private static void operations() {
        var c = fresh();
        c.civic.enabled = true;
        var ops = c.civic.operations;
        var first = c.people.stream().filter(p -> p.job == Job.BUILDER).findFirst().orElseThrow();
        c.arrive(Job.BUILDER);
        var second = c.people.getLast();
        second.training = 0;
        var a = add(c, HOME, 0);
        var b = add(c, STORE, 0);
        a.target = b.target = 1;
        a.delivery = Operations.DeliveryStage.WAITING;
        c.queue.add(a.id);
        c.queue.add(b.id);
        check(ops.assignCrew(c, first.id, 1).isEmpty(), "first crew");
        check(ops.assignCrew(c, second.id, 2).isEmpty(), "second crew");
        check(ops.assignSite(c, 1, a.id).isEmpty(), "assign pending shipment");
        check(!ops.assignSite(c, 2, a.id).isEmpty(), "one crew per assigned order");
        check(ops.assignSite(c, 2, b.id).isEmpty(), "assign concurrent project");
        ops.allocate(c);
        check(ops.work(c, first) == a && ops.work(c, second) == b, "parallel project allocation");
        a.paid = Cargo.supplies(9, 0, 0);
        int wood = c.stock.get(WOOD);
        ops.cancel(c, a);
        check(c.stock.get(WOOD) == wood, "unfunded order cancellation cannot mint goods");
        a.delivery = Operations.DeliveryStage.TO_WAREHOUSE;
        c.stock.add(WOOD, -9);
        ops.cancel(c, a);
        check(c.stock.get(WOOD) == wood, "reserved order cancellation refunds goods");

        first.learn(30);
        check(ops.mentor(c, second.id, first.id).isEmpty(), "mentor appointment");
        ops.teach(c);
        check(
                second.xp > 0 && second.memories.getFirst().subject() == first.id,
                "training and memory");
        add(c, CLINIC, 1);
        c.arrive(Job.DOCTOR);
        c.people.getLast().training = 0;
        first.wounds = second.wounds = 100;
        var third =
                c.people.stream()
                        .filter(p -> p != first && p != second && p.job != Job.DOCTOR)
                        .findFirst()
                        .orElseThrow();
        third.wounds = 100;
        third.injuryAt = c.clock + 1;
        check(
                ops.admitted(c).size() == 2 && !ops.admitted(c).contains(third.id),
                "clinic capacity and order");
        ops.prioritize(c, third.id);
        check(ops.admitted(c).contains(third.id), "clinic prioritization");

        var rival = c.conflict;
        for (c.clock = 1; c.clock <= 18500; c.clock++) rival.second(c);
        check(
                rival.stage >= 5 && rival.industry.tanks + rival.industry.helicopters > 0,
                "rival industry funds eras and builds vehicles");
        int recruits = rival.industry.recruits;
        int supply = rival.supply;
        int wave = rival.industry.muster(rival, 4);
        check(
                wave > 0
                        && rival.industry.recruits == recruits - wave
                        && rival.supply == supply - wave * 2,
                "rival units cost workforce and provisions");
        check(
                !c.campaign.conclude(c, Campaign.Path.RESEARCH).isEmpty(),
                "conclusion requires a goal");
        c.campaign.medals.add(Campaign.Path.RESEARCH);
        check(
                c.campaign.conclude(c, Campaign.Path.RESEARCH).isEmpty(),
                "leader can end the campaign");
        int age = rival.age;
        rival.second(c);
        check(rival.age == age, "armistice ends escalation");
        var loaded = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                loaded.campaign.settled()
                        && loaded.civic.operations.crew(loaded, 1).target() == a.id
                        && loaded.conflict.industry.recruits == rival.industry.recruits,
                "new mechanics survive serialization");
    }

    private static void cities() {
        var capital = fresh();
        var legacy = new DominionData();
        legacy.cities.put(capital.id, capital);
        var data = DominionData.read(DominionData.write(legacy));
        capital = data.member(ID);
        check(capital != null && data.towns(capital).size() == 1, "old capital remains selectable");
        check(
                !CityNetwork.expansionIssue(data, capital, true).isEmpty(),
                "capital tier gates expansion");
        capital.hall().tier = 3;
        capital.stock.add(WOOD, 150).add(STONE, 150).add(COIN, 80);
        check(
                CityNetwork.expansionIssue(data, capital, true).isEmpty(),
                "tier three opens second city");
        check(
                !CityNetwork.expansionIssue(data, capital, false).isEmpty(),
                "world rule blocks a qualified capital");
        var shore = new Colony("Пристань", ID, "TorK", START.plus(320, 0, 0), 0, 1, 1);
        data.link(shore, capital);
        data.cities.put(shore.id, shore);
        check(
                !CityNetwork.expansionIssue(data, shore, true).isEmpty(),
                "capital tier limits city count");
        var peer = new UUID(6, 19);
        capital.members.put(peer, new Colony.Friend("Friend", Colony.Office.STEWARD));
        check(
                data.select(peer, shore)
                        && data.member(peer) == shore
                        && data.member(ID) == capital,
                "every council member has an independent active city");
        capital.members.put(peer, new Colony.Friend("Friend", Colony.Office.OBSERVER));
        check(shore.office(peer) == Colony.Office.OBSERVER, "roles apply across all cities");
        capital.civic.operations.foodReserve = capital.stock.get(BREAD) - 2;
        check(
                !CityNetwork.send(data, capital, shore, BREAD, 8).isEmpty(),
                "caravan cannot spend food reserve");
        capital.stock.add(WOOD, 150 - capital.stock.get(WOOD));
        int left = capital.stock.get(WOOD);
        int right = shore.stock.get(WOOD);
        check(CityNetwork.send(data, capital, shore, WOOD, 32).isEmpty(), "dispatch a caravan");
        check(
                capital.stock.get(WOOD) == left - 32 && shore.stock.get(WOOD) == right,
                "stock is reserved at dispatch");
        CityNetwork.deliver(data, capital);
        check(shore.stock.get(WOOD) == right, "distance delays delivery");
        var loaded = DominionData.read(DominionData.write(data));
        capital = loaded.cities.get(capital.id);
        shore = loaded.cities.get(shore.id);
        check(
                shore.capital() == capital
                        && shore.members == capital.members
                        && capital.shipments.size() == 1
                        && loaded.member(peer) == shore,
                "network, shared council and shipment survive loading");
        capital.clock += 120;
        shore.conflict.battleSeconds = 1;
        CityNetwork.deliver(loaded, capital);
        check(shore.stock.get(WOOD) == right, "caravan waits outside an occupied city");
        shore.conflict.battleSeconds = 0;
        CityNetwork.deliver(loaded, capital);
        CityNetwork.deliver(loaded, capital);
        check(
                shore.stock.get(WOOD) == right + 32 && capital.shipments.isEmpty(),
                "caravan unloads exactly once");
        check(
                CityNetwork.send(loaded, capital, shore, WOOD, 16).isEmpty(),
                "dispatch second caravan");
        int id = capital.shipments.getFirst().id();
        check(
                CityNetwork.cancel(capital, id).isEmpty() && capital.stock.get(WOOD) == left - 32,
                "returning a caravan restores reserved stock");
        check(!CityNetwork.cancel(capital, id).isEmpty(), "return is idempotent");
        shore.campaign.medals.add(Campaign.Path.ALLIANCE);
        check(
                CityNetwork.conclude(loaded, shore, Campaign.Path.ALLIANCE).isEmpty()
                        && capital.campaign.settled()
                        && shore.campaign.settled(),
                "campaign concludes in every city");
        capital.members.remove(peer);
        check(
                !loaded.select(peer, shore) && loaded.member(peer) == null,
                "removed member cannot switch to any city");
    }

    private static void physicalRules() {
        var c = new Colony("Город у реки", ID, "TorK", START, 1, 1, 1);
        c.civic.enabled = true;
        check(
                c.people.stream()
                        .allMatch(p -> p.job == Job.FREE && p.toolId.isEmpty() && p.bag.isEmpty()),
                "unemployed settlers");
        check(
                c.people.stream().map(p -> p.name).distinct().count() == 6,
                "distinct resident names");
        var p = c.people.getFirst();
        for (Job job : Job.values())
            if (job != Job.FREE) check(!c.assign(p.id, job).isEmpty(), "job without post " + job);
        var b = new Building(0, BUILDER, START.plus(15, 0, 0), 0, 0);
        int wood = c.stock.get(WOOD);
        check(
                c.schedule(b).isEmpty() && c.stock.get(WOOD) == wood,
                "first job site no abstract cost");
        check(
                c.assign(p.id, Job.BUILDER).isEmpty()
                        && p.workplace == b.id
                        && Tools.limit(c, p) == 1,
                "first builder can construct own post");
        check(!c.buildIssue(HOME).isEmpty(), "other plans locked until builder hut");
        b.detailed = true;
        b.need.put("minecraft:oak_planks", 30);
        b.supplied.put("minecraft:oak_planks", 4);
        check(b.remaining() == 26, "only request difference");
        var task =
                Requests.list(c).stream()
                        .filter(e -> e.item().equals("minecraft:oak_planks"))
                        .findFirst()
                        .orElseThrow();
        var peer = new UUID(7, 8);
        c.members.put(peer, new Colony.Friend("Friend", Colony.Office.STEWARD));
        check(
                Requests.toggle(c, ID, task.id(), 1).isEmpty()
                        && !Requests.toggle(c, peer, task.id(), 1).isEmpty(),
                "exclusive claim");
        b.supplied.put("minecraft:oak_planks", 30);
        Requests.clean(c);
        check(c.errands.isEmpty(), "completed task auto released");
        c.completed(b);
        check(c.buildIssue(HOME).isEmpty(), "hut completed");
        var logger = c.people.get(1);
        var mill = add(c, MILL, 2);
        check(
                c.assign(logger.id, Job.LOGGER).isEmpty() && Tools.limit(c, logger) == 2,
                "mill supplies job level");
        check(
                Tools.tier("minecraft:wooden_axe") == 1
                        && Tools.tier("minecraft:diamond_axe") == 4
                        && Tools.tier("minecraft:netherite_pickaxe") == 5,
                "tier progression");
        for (int i = 0; i < 60; i++) Economy.second(c);
        check(c.outbound.get(WOOD) == 0 && c.stock.get(WOOD) == wood, "no phantom harvesting");
        check(c.conflict.nextWave > 2000, "initial preparation window");
        c.conflict.nextWave = c.clock + 16;
        c.conflict.second(c);
        check(!c.knowsRaid() && !c.conflict.warned, "no automatic warning");
        var tower = add(c, TOWER, 1);
        var watch = c.people.get(2);
        check(c.assign(watch.id, Job.WATCH).isEmpty(), "hire watchman");
        watch.training = 0;
        watch.pos = c.hall().origin;
        c.conflict.second(c);
        check(!c.knowsRaid(), "watchman must reach post");
        watch.pos = tower.door();
        c.conflict.second(c);
        check(c.knowsRaid() && c.conflict.warned, "watchman spots wave");
        watch.rest = 4;
        c.conflict.second(c);
        check(!c.knowsRaid(), "no reports while resting");
        mill.zoneStart = START;
        mill.zoneEnd = START.plus(-9, 0, 6);
        p.bag.put("minecraft:apple", 3);
        c.fallbackShelter = c.hall().id;
        var copy = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                copy.person(p.id).carried() == 3
                        && copy.plot(mill.id).zoneEnd.equals(mill.zoneEnd)
                        && copy.fallbackShelter == copy.hall().id,
                "physical state survives reload");
        c.traditional = true;
        check(
                !c.buildIssue(GARAGE).isEmpty() && !c.requirement(Job.TANKER).isEmpty(),
                "classic mode post gate");
        for (var tech : Tech.values())
            check(!tech.needs(c).modern(), "classic mode reachable tech " + tech);
        check(Campaign.projectCost(c).get(FUEL) == 0, "classic mode fuel-free goal");
    }

    private static void storageAndFields() {
        var cargo =
                JSON.fromJson(
                        "{\"amounts\":{\"WOOD\":243,\"STONE\":41,\"BREAD\":9,\"COIN\":18}}",
                        Cargo.class);
        check(cargo.migrate() && !cargo.migrate(), "convert abstract counters exactly once");
        check(
                cargo.get("minecraft:oak_log") == 243
                        && cargo.get("minecraft:cobblestone") == 41
                        && cargo.get("minecraft:bread") == 9
                        && cargo.get("iron_dominion:coin") == 18,
                "legacy default types");
        cargo.add("minecraft:birch_log", 24)
                .add("minecraft:stone", 7)
                .add("minecraft:end_stone", 8)
                .add("minecraft:apple", 4);
        var copy = JSON.fromJson(JSON.toJson(cargo), Cargo.class);
        check(
                !copy.migrate() && copy.manifest().equals(cargo.manifest()),
                "exact item persistence");
        check(
                !copy.covers(new Cargo().add(WOOD, 244))
                        && !copy.covers(new Cargo().add(STONE, 42))
                        && !copy.covers(new Cargo().add(BREAD, 10)),
                "other variants never substitute");
        int[] pocket = {5};
        copy.wallet(
                new Cargo.Wallet() {
                    public int count() {
                        return pocket[0];
                    }

                    public boolean debit(int n) {
                        if (n > pocket[0]) return false;
                        pocket[0] -= n;
                        return true;
                    }
                });
        check(
                !copy.spend(new Cargo().add(COIN, 22).add("minecraft:andesite", 1))
                        && pocket[0] == 5
                        && copy.get(COIN) == 18,
                "material preflight precedes debit");
        check(
                !copy.spend(new Cargo().add(COIN, 24)) && pocket[0] == 5 && copy.get(COIN) == 18,
                "insufficient funds atomic");
        check(
                copy.spend(new Cargo().add(COIN, 22)) && pocket[0] == 1 && copy.get(COIN) == 0,
                "treasury before owner's purse");
        copy.wallet(null);
        check(
                !copy.spend(new Cargo().add(COIN, 1)) && pocket[0] == 1,
                "orders cannot spend player inventory later");
        var room = new Cargo().add(WOOD, 63).add(COIN, 64);
        for (int i = 1; i < 54; i++) room.add("example:stock_" + i, 64);
        check(
                room.space("minecraft:oak_log", 1, 64) == 1
                        && room.space("minecraft:spruce_log", 1, 64) == 0,
                "last slot holds only identical logs");
        check(room.space("minecraft:spruce_log", 2, 64) == 54 * 64, "second warehouse page");
        var food =
                new Cargo()
                        .add("minecraft:apple", 1)
                        .add("minecraft:wheat", 5)
                        .add("minecraft:poisonous_potato", 4);
        check(
                Rations.servings(food) == 2
                        && Rations.take(food).equals("minecraft:apple")
                        && Rations.take(food).equals("minecraft:bread")
                        && Rations.take(food).isBlank(),
                "one food identity per meal");
        check(
                food.get("minecraft:wheat") == 2 && food.get("minecraft:poisonous_potato") == 4,
                "leftover grain and unsafe food untouched");

        var c = fresh();
        c.civic.enabled = true;
        var field = add(c, FIELD, 1);
        check(!c.requirement(Job.FARMER).isEmpty(), "field never grants a farmer job");
        var home = add(c, FARM, 1);
        var other = add(c, FARM, 5);
        check(
                c.requirement(Job.FARMER).isEmpty() && FarmLinks.gardens(c, home).size() == 1,
                "home grants farmer and native garden");
        check(
                !FarmLinks.change(c, home.id, field.id, true).isEmpty(),
                "level I blocks extra field");
        var plots = new ArrayList<Building>();
        plots.add(field);
        for (int i = 1; i <= 4; i++) plots.add(add(c, FIELD, 1));
        for (int level = 2; level <= 5; level++) {
            home.tier = home.target = level;
            check(
                    FarmLinks.change(c, home.id, plots.get(level - 2).id, true).isEmpty(),
                    "field attached at " + level);
            check(
                    FarmLinks.count(c, home) == level - 1
                            && FarmLinks.gardens(c, home).size() == level,
                    "home level capacity " + level);
            check(
                    !FarmLinks.change(c, home.id, plots.get(level - 1).id, true).isEmpty(),
                    "cannot exceed limit " + level);
            check(
                    !FarmLinks.change(c, other.id, plots.get(level - 2).id, true).isEmpty(),
                    "one owner " + level);
        }
        var target = field.origin.plus(1, 1, 1);
        check(
                FarmLinks.contains(c, home, target)
                        && !FarmLinks.contains(c, other, target)
                        && !FarmLinks.contains(c, home, target.plus(0, 1, 0)),
                "target boundaries");
        for (int i = 0; i < 5; i++) FarmLinks.harvested(c, home, target);
        check(home.harvestSite != field.id, "rotate between plots");
        var restored = JSON.fromJson(JSON.toJson(c), Colony.class);
        check(
                restored.plot(field.id).farmhouse == home.id
                        && restored.plot(home.id).harvestSite == home.harvestSite,
                "plot and rotation persist");
        field.repairing = true;
        check(!FarmLinks.contains(c, home, target), "no harvesting during repairs");
        check(
                FarmLinks.change(c, home.id, field.id, false).isEmpty()
                        && !FarmLinks.contains(c, home, target),
                "stop work on detach");
        check(
                !FarmLinks.change(c, other.id, field.id, true).isEmpty(),
                "repair required before reattachment");
        field.repairing = false;
        check(
                FarmLinks.change(c, other.id, field.id, true).isEmpty()
                        && FarmLinks.contains(c, other, target),
                "transfer to different farmhouse");
        check(
                !FarmLinks.change(c, home.id, field.id, false).isEmpty()
                        && field.farmhouse == other.id,
                "stale client cannot unlink new owner");
    }

    public static void main(String[] args) {
        storageAndFields();
        physicalRules();
        start();
        supply();
        advancement();
        ProgressionChecks.run();
        politics();
        residents();
        recovery();
        armoredSorties();
        settings();
        diplomacy();
        endurance();
        civicSystems();
        scenarios();
        operations();
        cities();
        System.out.println("Verified " + total + " colony invariants");
    }
}
