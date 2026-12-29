package dev.tork.dominion;

import static dev.tork.dominion.Good.*;

import java.util.*;

/** The strategic clock runs in active colony time. Physical combat uses real server ticks. */
public final class Conflict {
    public enum Target {
        CAMP("Лагерь", "Отложить налёт и вернуть припасы."),
        WORKS("Завод", "Приостановить выпуск техники."),
        WAREHOUSE("Склад", "Отобрать у соперника топливо и сталь."),
        RESEARCH("Лаборатория", "Добыть чертежи для текущего исследования.");
        public final String title, hint;

        Target(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    public static final class Raider {
        public int id, grade;
        public float hp = 20;
        public Point pos;
        public boolean sentry, bandit, courier, escort;
        public Point routeStart, routeEnd;
        public transient UUID entity;
    }

    public int campHold, fortHold, campEmpty, fortEmpty;
    public boolean rebuildCamp, rebuildFort;
    public int age, stage = 1, supply, steel, delay, nextWave = 2700, waveNumber, battleSeconds;
    public int scoutDate = -1, scoutStage = 1, scoutSupply, campRecovery, fortRecovery;
    public int sortieTime, sortieChance, escortId, truce, enemyLosses;
    public Set<Tech> stolenPlans = EnumSet.noneOf(Tech.class);
    public boolean warned;
    public int campAnger, fortAnger, route, routeEscorts, nextConvoy = 380;
    public int convoyIncident;
    private int growthCarry;
    final RivalIndustry industry = new RivalIndustry();
    public String scoutIndustry = "";

    boolean defensive(Raider unit) {
        return unit.bandit ? campAnger > 0 : fortAnger > 0;
    }

    void provoke(Colony c, Raider unit) {
        if (unit.bandit) campAnger = 45;
        else fortAnger = 45;
    }

    void react(Colony c) {
        route = (route + 1) & 3;
        convoyIncident = c.clock;
        routeEscorts = Math.min(3, routeEscorts + 1);
        nextConvoy = Math.max(nextConvoy, c.clock + 170);
        supply = Math.max(0, supply - 6);
        for (var g : new ArrayList<>(units)) {
            if (g.sentry && !g.bandit && g.entity == null) {
                units.remove(g);
                break;
            }
        }
        if (c.hasLookout()) {
            intel(c);
            c.tell("Донесение · соперник перенёс обоз и усилил охрану маршрута.");
        }
    }

    public Point entry, scoutedConvoy;
    public Building camp, fort;
    public String enemyName;
    public Target mission;
    public final List<Raider> units = new ArrayList<>();
    private long random;

    public void init(UUID id) {
        random = id.getLeastSignificantBits();
        enemyName =
                List.of("Северный союз", "Медный кряж", "Вольные земли", "Западная марка")
                        .get(roll(4));
    }

    public int roll(int bound) {
        random = random * 6364136223846793005L + 1442695040888963407L;
        return Math.floorMod((int) (random >>> 32), bound);
    }

    public Raider unit(int id) {
        for (var u : units) if (u.id == id) return u;
        return null;
    }

    public boolean active() {
        return battleSeconds > 0;
    }

    public int left(Colony c) {
        return Math.max(0, nextWave - c.clock);
    }

    public int respite(Target t) {
        return t == Target.CAMP ? campRecovery : fortRecovery;
    }

    public int estimate(Colony c, Target t) {
        if (t != Target.CAMP && scoutDate < 0) return -1;
        return chanceAt(c, t, scoutStage);
    }

    public int chance(Colony c, Target t) {
        return chanceAt(c, t, stage);
    }

    private static int chanceAt(Colony c, Target t, int stage) {
        int troops = Math.min(5, c.army());
        int s = troops * 9 + c.count(Job.SCOUT) * 4 + Math.max(0, c.level(Kind.BARRACKS) - 1) * 4;
        if (c.tech.contains(Tech.RECON)) s += 7;
        if (c.tech.contains(Tech.SMALL_ARMS) && (c.traditional || c.stock.get(AMMO) >= 5)) s += 6;
        return Math.clamp((t == Target.CAMP ? 44 : 36 - stage * 5) + s, 10, 95);
    }

    public String raid(Colony c, Target target) {
        return raid(c, target, null);
    }

    public String raid(Colony c, Target target, Vehicle escort) {
        if (c.campaign.settled()) return "Кампания завершена";
        if (!c.rivalEnabled && target != Target.CAMP) return "В этом мире нет вражеской державы";
        if (mission != null) return "Отряд уже в пути";
        if (active())
            return c.knowsRaid() ? "Сначала отрази нападение" : "Вылазки временно недоступны";
        if (truce > 0) return "Идёт перемирие";
        if (respite(target) > 0) return "Объект восстанавливают. Повторный рейд не даст выгоды";
        if (c.army() < 2) return "Вооружи двух бойцов или разведчиков. Стрелкам выдай боезапас.";
        int units = Math.min(5, c.army());
        if (escort != null && (!c.fleet.contains(escort) || !escort.canEscort(c)))
            return "Проверь экипаж, состояние и запасы машины";
        int provisions = (units + (escort == null ? 0 : 1)) * 3;
        if (c.civic.operations.lendable(c, BREAD) < provisions
                || !c.stock.spend(new Cargo().add(BREAD, provisions)))
            return "В поход нужно по 3 хлеба на человека";
        mission = target;
        sortieTime = target == Target.CAMP ? 48 : 85;
        sortieChance = chance(c, target);
        escortId = 0;
        if (escort != null) {
            escortId = escort.id;
            escort.fuel -= 18;
            escort.ammo -= 4;
            escort.deployed = true;
            c.person(escort.driver).deployed = true;
            sortieChance = Math.min(95, sortieChance + escort.escortBonus());
            if (escort.model == Vehicle.Model.HELI) sortieTime = sortieTime * 2 / 3;
            c.log("В поход отправлена машина · " + escort.callSign());
        }
        for (var p : c.people)
            if (c.canDeploy(p)) {
                p.deployed = true;
                if (--units == 0) break;
            }
        c.log("Начало похода · " + target.title + ". Вероятность успеха " + sortieChance + "%.");
        return "";
    }

    public void retreat(Colony c) {
        for (var p : c.people)
            if (p.deployed) {
                p.deployed = false;
                p.rest = 15;
                p.pos = c.hall().door();
            }
        var v = c.vehicle(escortId);
        if (v != null) v.deployed = false;
        sortieTime = 0;
        mission = null;
        escortId = 0;
        c.log("Отряд отозван. Запасы потрачены.");
    }

    private void resolve(Colony c) {
        var squad = c.people.stream().filter(p -> p.deployed).toList();
        boolean won = roll(100) < sortieChance && !squad.isEmpty();
        if (won) reward(c, mission);
        else {
            c.defeats++;
            c.tell("Вылазка сорвалась. Отряд отступил без добычи.");
        }
        int casualty = roll(100);
        for (var p : squad) {
            p.deployed = false;
            p.pos = c.hall().door();
            p.learn(won ? 32 : 9);
        }
        if (!squad.isEmpty() && casualty < (won ? 30 : 87)) {
            Person p = squad.get(roll(squad.size()));
            if (casualty < (won ? 6 : 34) && !c.tech.contains(Tech.MEDICINE)) c.fallen(p);
            else {
                p.wounds = 95;
                p.injuryAt = c.clock;
                p.remember(c.clock, 0, "Вернулся раненым из похода", -2);
                p.health = 5;
                c.log(p.name + " ранен в походе.");
            }
        }
        var vehicle = c.vehicle(escortId);
        if (vehicle != null) {
            vehicle.deployed = false;
            int wear = (won ? 5 : 28) + roll(won ? 22 : 47);
            vehicle.hp = Math.max(0, vehicle.hp - wear);
            if (vehicle.hp <= 0 || !won && roll(100) < 23) {
                c.fleet.remove(vehicle);
                c.machineLosses++;
                c.tell("Машина потеряна в походе · " + vehicle.callSign());
            } else c.log("Вернулась " + vehicle.callSign() + " · повреждения " + wear);
        }
        sortieTime = 0;
        mission = null;
        escortId = 0;
    }

    public void reward(Colony c, Target target) {
        if (c.campaign.settled()
                || (!c.rivalEnabled && target != Target.CAMP)
                || respite(target) > 0) return;
        c.wins++;
        boolean camp = target == Target.CAMP;
        units.removeIf(r -> r.sentry && r.bandit == camp);
        if (camp) {
            rebuildCamp = true;
            campHold = campEmpty = 0;
        } else {
            rebuildFort = true;
            fortHold = fortEmpty = 0;
        }
        if (camp) {
            campRecovery = 390;
            nextWave = Math.max(nextWave, c.clock + 420);
            warned = false;
            c.stock.add(BREAD, 18).add(COIN, 12).add(WOOD, 20);
            c.tell(
                    "Лагерь разгромлен. Следующая атака отложена. Добыча · 18 хлеба, 12 монет и 20"
                            + " дубовых брёвен.");
        } else {
            fortRecovery = 450;
            if (c.civic.enabled) react(c);
            c.campaign.raids++;
            delay = Math.max(delay, target == Target.WORKS ? 270 : 145);
            var main = c.capital().conflict;
            main.delay = Math.max(main.delay, delay);
            main.steel = Math.max(0, main.steel - 12);
            if (c.civic.enabled) main.industry.damage(target);
            int gain = 0;
            if (target == Target.RESEARCH && c.studying != null && stolenPlans.add(c.studying)) {
                gain = Math.max(0, Math.min(50, c.studying.points - c.research - 1));
                c.research += gain;
            }
            if (target == Target.WAREHOUSE) {
                int f = Math.min(18, main.supply);
                main.supply -= f;
                c.stock.add(STEEL, 12).add(c.traditional ? BREAD : FUEL, f);
                c.tell(
                        "Взяты склады · +12 стали и "
                                + f
                                + (c.traditional ? " хлеба." : " канистр топлива.")
                                + " Развитие соперника замедлено.");
            } else {
                c.stock.add(COIN, 15);
                c.tell(
                        "Проект соперника задержан на "
                                + delay
                                + " с. Добыча · 15 монет"
                                + (gain > 0 ? ", +" + gain + " науки" : "")
                                + ".");
            }
        }
        c.influence = Math.min(100, c.influence + 5);
    }

    public void intel(Colony c) {
        scoutDate = c.clock;
        scoutStage = stage;
        var main = c.capital().conflict;
        scoutSupply = main.supply;
        if (c.civic.enabled)
            scoutIndustry =
                    "Рабочие "
                            + (main.industry.miners
                                    + main.industry.smiths
                                    + main.industry.engineers)
                            + " · Пополнение "
                            + main.industry.recruits
                            + (c.traditional
                                    ? ""
                                    : " · Техника "
                                            + (main.industry.tanks + main.industry.helicopters))
                            + (delay > 0 ? " · Восстановление " + delay + " с" : "");
    }

    public void second(Colony c) {
        if (c.campaign.settled()) return;
        if (campAnger > 0) campAnger--;
        if (fortAnger > 0) fortAnger--;
        if (truce > 0) truce--;
        if (campRecovery > 0) campRecovery--;
        if (fortRecovery > 0) fortRecovery--;
        if (sortieTime > 0 && --sortieTime == 0) resolve(c);
        boolean repairing = delay > 0;
        if (repairing) delay--;
        if (c.capital() != c) stage = c.capital().conflict.stage;
        else if (!repairing && c.rivalEnabled) {
            int prior = age;
            growthCarry += c.resistance.growthValue;
            age += growthCarry / c.resistance.growthBase;
            growthCarry %= c.resistance.growthBase;
            if (c.civic.enabled) industry.second(c, this);
            else if (age / 20 > prior / 20) {
                supply = Math.min(150, supply + stage + 1);
                steel = Math.min(130, steel + stage);
            }
            int advance =
                    switch (stage) {
                        case 1 -> 2100;
                        case 2 -> 4800;
                        case 3 -> 8500;
                        case 4 -> 12500;
                        case 5 -> 17400;
                        default -> Integer.MAX_VALUE;
                    };
            if (stage < 6
                    && age >= advance
                    && steel >= stage * 6
                    && (!c.civic.enabled || supply >= stage * 4)) {
                steel -= stage * 6;
                if (c.civic.enabled) supply -= stage * 4;
                stage++;
                if (c.hasLookout()) {
                    intel(c);
                    c.tell(
                            "Разведка · "
                                    + enemyName
                                    + " переходит в эпоху «"
                                    + Tech.era(c, stage)
                                    + "».");
                }
            }
        }
        if (c.rivalEnabled
                && c.clock % (60 / Math.max(1, c.level(Kind.RADAR))) == 0
                && (c.hasLookout())) intel(c);
        int warning =
                c.traditional && c.tech.contains(Tech.FLIGHT)
                        ? 180
                        : c.level(Kind.RADAR) > 0
                                ? 130 + c.level(Kind.RADAR) * 20
                                : c.tech.contains(Tech.RECON)
                                        ? 100
                                        : c.level(Kind.TOWER) > 0 ? 70 : 35;
        if (c.civic.wet) warning = Math.max(18, warning * 3 / 4);
        if (!c.hasLookout()) warned = false;
        if (c.hasLookout()
                && c.resistance != Resistance.PEACEFUL
                && !active()
                && truce == 0
                && !warned
                && left(c) <= warning) {
            warned = true;
            c.tell("Дозор заметил отряд. До подхода противника около " + left(c) + " с.");
        }
    }
}
