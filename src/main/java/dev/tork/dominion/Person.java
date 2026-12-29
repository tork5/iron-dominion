package dev.tork.dominion;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class Person {
    public enum Trait {
        STURDY("Выносливость", "Медленнее устаёт на длинных сменах."),
        QUICK("Способности", "Быстрее учится и осваивает новую работу."),
        RESOURCEFUL("Смекалка", "Иногда приносит дополнительное сырьё."),
        RESILIENT("Стойкость", "Быстрее восстанавливается после ранения.");
        public final String title, hint;

        Trait(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    public int id, look, xp, wounds, training, rest, kills, arrival, home;

    public enum Temper {
        TIMID("Тревожный"),
        BOLD("Храбрый"),
        FIERY("Вспыльчивый"),
        CALM("Спокойный"),
        SOCIAL("Общительный");
        public final String title;

        Temper(String title) {
            this.title = title;
        }
    }

    public Map<Stats, Integer> stats = new EnumMap<>(Stats.class);
    public EnumMap<Job, Integer> experience = new EnumMap<>(Job.class);
    public Map<Integer, Integer> bond = new LinkedHashMap<>();
    public int attachment, fear, lastFight = -180;
    public int crew, deliverySite, injuryAt, fightPartner;
    public int workplace, mining, panicUntil, blockedUntil, freightFrom, freightTarget;
    public int mineBase, mineNode;
    public int nextMeal, seatNumber = -1, eatingUntil, joinedQueue;
    public String serving = "";
    public boolean seated, atCrate;
    public transient int voiceAfter, thanksAfter, ambientAfter;
    public transient net.minecraft.world.item.ItemStack liveTool;
    public boolean returning;
    public Point workTarget, treeRoot, plantAt, stalledPos;
    public String sapling = "";
    public int seedCount;
    public java.util.List<Point> trunk = new java.util.ArrayList<>();
    public int stalled, nextUnload, swings;

    public Map<Integer, String> slots = new LinkedHashMap<>();
    public transient ResidentInventory pack;
    public int shelfSite;
    public transient int nextShelfSearch;
    public transient Point shelfTarget;
    public Map<String, Integer> bag = new LinkedHashMap<>();
    // The full stack, including components and durability, is saved once in the world ledger.
    public String tool = "", toolId = "";
    public int durability, maxDurability;

    public int carried() {
        return bag.values().stream().mapToInt(Integer::intValue).sum();
    }

    public Point bedSpot;
    public boolean inBed;
    public int routeLength;
    public boolean routeBlocked;
    public final java.util.List<Memory> memories = new java.util.ArrayList<>();

    public record Memory(int clock, int subject, String text, int weight) {}

    public void remember(int clock, int subject, String detail, int weight) {
        if (!memories.isEmpty()) {
            var prior = memories.getFirst();
            if (prior.subject() == subject
                    && prior.text().equals(detail)
                    && clock - prior.clock() < 160) return;
        }
        memory = detail;
        memories.addFirst(new Memory(clock, subject, detail, weight));
        if (memories.size() > 8) memories.removeLast();
    }

    public String memory = "";

    public Temper temper() {
        return Temper.values()[Math.floorMod(id * 13 + look * 7, Temper.values().length)];
    }

    public int stat(Stats key) {
        return baseStat(key) + gear.bonus(this, key);
    }

    public int baseStat(Stats key) {
        if (stats.isEmpty()) stats.putAll(Stats.generate(id, look));
        return stats.getOrDefault(key, 0);
    }

    public double aptitude() {
        return aptitude(job);
    }

    public double aptitude(Job as) {
        var key = Stats.forJob(as);
        return (stat(key[0]) + stat(key[1])) / 20.0;
    }

    public double buildPace() {
        return .35 + .9 * aptitude(Job.BUILDER);
    }

    public double harvestPace(Job as) {
        int level = as == job ? skill() : Math.min(5, 1 + experience.getOrDefault(as, 0) / 120);
        return .55 + .72 * aptitude(as) + .04 * level;
    }

    public int fuelBonus() {
        return (int) Math.floor(3 * aptitude(Job.ENGINEER)) - 1;
    }

    public double routePace(Job as) {
        return switch (as) {
            case BUILDER, LOGGER, MINER, FARMER, FREE -> 1;
            default -> 1 + .10 * aptitude(as);
        };
    }

    public void learn(int amount) {
        xp += amount;
        experience.put(job, xp);
    }

    public void reassign(Job to) {
        experience.put(job, xp);
        job = to;
        xp = experience.getOrDefault(to, 0);
    }

    public void relate(Person other, int value) {
        if (bond.size() >= 8 && !bond.containsKey(other.id)) {
            var weak =
                    bond.entrySet().stream()
                            .min(java.util.Comparator.comparingInt(e -> Math.abs(e.getValue())))
                            .orElseThrow();
            bond.remove(weak.getKey());
        }
        bond.put(other.id, value);
    }

    public boolean underPressure() {
        return temper() == Temper.TIMID && fear > 60;
    }

    public int energy = 100, missedMeals, convoy;
    public String name, activity = "";
    public Job job;
    public Point pos;
    public float health = 20;
    public boolean deployed;
    public final Loadout gear = new Loadout();
    public transient UUID entity;

    public Person() {}

    public Person(int id, String name, int look, Job job, Point where) {
        this.id = id;
        this.name = name;
        this.look = look;
        this.job = job;
        this.pos = where;
    }

    /** The name generator and the portrait index have shared this parity since 0.5. */
    public boolean female() {
        return (look & 1) != 0;
    }

    public String sign() {
        return female() ? "♀" : "♂";
    }

    public String displayName() {
        return sign() + " " + name;
    }

    public boolean offDuty(Colony c) {
        return job == Job.FREE || rest > 0 || inBed || wounds > 0 || (!job.military() && c.night);
    }

    /** Personal mood derives from events the city actually recorded for this resident. */
    public int spirits(int clock) {
        int value = 49 + energy / 4 - Math.min(32, missedMeals * 9) - Math.max(0, fear) / 3;
        if (wounds > 0) value -= 21;
        if (panicUntil > clock) value -= 13;
        if (attachment != 0) value += 5;
        for (var e : memories) {
            int age = clock - e.clock;
            if (age >= 0 && age < 720) value += e.weight * (720 - age) / 120;
        }
        return Math.clamp(value, 0, 100);
    }

    public String mood(int clock) {
        if (panicUntil > clock || fear >= 70) return female() ? "Напугана" : "Напуган";
        if (wounds > 0) return "Восстанавливается";
        if (missedMeals > 0) return female() ? "Голодна" : "Голоден";
        if (energy <= 20) return female() ? "Устала" : "Устал";
        int score = spirits(clock);
        if (score >= 82) return female() ? "Счастлива" : "Счастлив";
        if (score >= 65) return "В хорошем настроении";
        if (score >= 45) return female() ? "Спокойна" : "Спокоен";
        if (score >= 27) return "Встревожен" + (female() ? "а" : "");
        return female() ? "Подавлена" : "Подавлен";
    }

    public boolean ready() {
        return wounds == 0 && training == 0 && rest == 0 && convoy == 0 && !deployed;
    }

    public Trait trait() {
        return Trait.values()[Math.floorMod(id * 7 + look * 2, 4)];
    }

    public int age(int clock) {
        return 19
                + Math.floorMod(id * 7 + look * 13, 29)
                + Math.min(32, Math.max(0, clock - arrival) / 24000);
    }

    public int skill() {
        return Math.min(5, 1 + xp / 120);
    }

    public String status() {
        if (wounds > 0) return "Лечение · " + wounds + " с";
        if (training > 0) return "Учёба · " + training + " с";
        if (rest > 0) return "Отдых · " + rest + " с";
        if (deployed) return "В походе";
        if (convoy > 0) return "С караваном · " + convoy + " с";
        if (missedMeals > 0) return "Пропущено обедов · " + missedMeals;
        return activity.isEmpty() ? job.title : activity;
    }
}
