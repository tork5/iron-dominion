package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;

import java.util.*;

public final class Civic {
    public enum Service {
        BUILDER("Хижина строителя", Kind.HALL, 12, 8),
        SCHOOL("Школа", Kind.HOME, 14, 6),
        CANTEEN("Столовая", Kind.FARM, 14, 6),
        WORKSHOP("Мастерская", Kind.SMITH, 18, 14),
        LIBRARY("Библиотека", Kind.LAB, 16, 12),
        STAFF("Военный штаб", Kind.BARRACKS, 16, 12),
        YARD("Тренировочная площадка", Kind.BARRACKS, 12, 8),
        GREENHOUSE("Теплица", Kind.FARM, 18, 8);

        public final String title;
        public final Kind requires;

        public Kind kind() {
            return Kind.valueOf(name());
        }

        public static Service of(Kind kind) {
            for (var service : values()) if (service.name().equals(kind.name())) return service;
            return null;
        }

        final int wood, stone;

        Service(String title, Kind requires, int wood, int stone) {
            this.title = title;
            this.requires = requires;
            this.wood = wood;
            this.stone = stone;
        }
    }

    public enum Upgrade {
        HOME_III("Чертёж дома III", Service.LIBRARY, 3, 35),
        HOME_IV("Чертёж дома IV", Service.LIBRARY, 4, 70),
        HOME_V("Чертёж дома V", Service.LIBRARY, 5, 120),
        LOG_FAST("Лесорубы · +5% древесины", Service.LIBRARY, 1, 40),
        LOG_EXTRA("Лесорубы · 1% на лишнее бревно", Service.LIBRARY, 2, 55),
        FARM_FAST("Фермеры · +10% урожая", Service.LIBRARY, 2, 55),
        PORT_FAST("Логисты · +15% вместимости смены", Service.LIBRARY, 2, 45),
        MEDIC("Врачи · быстрее лечение", Service.LIBRARY, 2, 55),
        HEART("Закалка · +1 сердце", null, 2, 45),
        POWER("Тренировка · +1 урона в ближнем бою", null, 2, 65),
        RESILIENCE("Живучесть · +2 брони", null, 3, 80),
        DRILL("Строевая подготовка · быстрее обучение", Service.STAFF, 2, 60),
        RALLY("Полевое снаряжение · +2 защиты бойцам", Service.STAFF, 3, 90);

        public final String title;
        public final Service service;
        final int tier, seconds;

        Upgrade(String title, Service service, int tier, int seconds) {
            this.title = title;
            this.service = service;
            this.tier = tier;
            this.seconds = seconds;
        }

        public boolean personal() {
            return service == null;
        }
    }

    public record Facility(Point pos, int readyAt) {}

    public record Study(Upgrade type, int remaining) {}

    public record Post(Point position, int facing, boolean hold) {}

    public enum Backup {
        TERRAIN("Земляные работы"),
        PREPARE("Подготовка материалов"),
        REST("Отдых");
        public final String title;

        Backup(String title) {
            this.title = title;
        }
    }

    public Backup backup = Backup.TERRAIN;
    public final Operations operations = new Operations();
    public boolean enabled, overhead;
    public final EnumMap<Service, Facility> services = new EnumMap<>(Service.class);
    public final EnumSet<Upgrade> unlocked = EnumSet.noneOf(Upgrade.class);
    public final Map<UUID, EnumSet<Upgrade>> personal = new HashMap<>();
    public final EnumMap<Job, Double> remainder = new EnumMap<>(Job.class);

    public record Route(Point first, Point last) {}

    public final List<Route> routes = new ArrayList<>();
    final List<Point> fenceCleanup = new ArrayList<>();
    transient double terrainFraction;
    public final List<Terrain.Order> works = new ArrayList<>();
    public final Map<Integer, Post> posts = new LinkedHashMap<>();
    public Study civilian, military;
    public int activeDays, lastWorldDay = -1;
    public boolean wet, storm;
    public int climate;

    public boolean ready(Service service, int clock) {
        var f = services.get(service);
        return f != null && clock >= f.readyAt();
    }

    public boolean blocked(Kind k, int clock) {
        return enabled && k != Kind.BUILDER && !ready(Service.BUILDER, clock) && !k.enemy();
    }

    public String issue(Colony c, Upgrade u) {
        if (unlocked.contains(u)) return "Уже изучено";
        if ((u.service == Service.STAFF ? military : civilian) != null)
            return "Исследователи заняты";
        if (c.hall().tier < u.tier) return "Требуется ратуша " + Tech.ROMAN[u.tier];
        if (u == Upgrade.HOME_IV && !unlocked.contains(Upgrade.HOME_III)
                || u == Upgrade.HOME_V && !unlocked.contains(Upgrade.HOME_IV))
            return "Сначала изучи чертёж предыдущего уровня";
        if (u.service == null) {
            if (c.level(Kind.LAB) == 0) return "Нужна лаборатория";
        } else if (!ready(u.service, c.clock)) return "Требуется · " + u.service.title;
        if (c.count(u.service == Service.STAFF ? Job.GUARD : Job.SCIENTIST) == 0)
            return u.service == Service.STAFF ? "Нужен боец для подготовки" : "Назначь учёного";
        var price = price(u);
        return c.stock.covers(price) ? "" : "Нужно · " + c.stock.shortage(price);
    }

    private static Cargo price(Upgrade u) {
        return new Cargo().add(Good.COIN, 5 + u.tier * 4).add(Good.WOOD, u.tier * 2);
    }

    public String study(Colony c, Upgrade u) {
        var issue = issue(c, u);
        if (!issue.isEmpty()) return issue;
        c.stock.spend(price(u));
        Study s = new Study(u, u.seconds);
        if (u.service == Service.STAFF) military = s;
        else civilian = s;
        return "";
    }

    void refreshServices(Colony c) {
        for (var service : Service.values()) {
            var b = c.best(service.kind());
            if (b == null) services.remove(service);
            else services.put(service, new Facility(b.origin.plus(0, 1, 0), 0));
        }
    }

    void second(Colony c) {
        refreshServices(c);
        civilian = advance(c, civilian, Job.SCIENTIST);
        military = advance(c, military, Job.GUARD);
        if (!enabled) return;
        operations.prepare(c);
        if (c.clock % 12 == 0) operations.teach(c);
        if (c.clock % 15 == 0) operations.daily(c);
        if (c.clock % 48 != 0) return;
        Social.second(c);
    }

    private Study advance(Colony c, Study s, Job job) {
        if (s == null) return null;
        int workers = c.count(job);
        if (workers == 0) return s;
        var u = s.type();
        if (u.service == null ? c.level(Kind.LAB) == 0 : !ready(u.service, c.clock)) return s;
        int remaining = s.remaining() - Math.min(3, workers);
        if (remaining > 0) return new Study(u, remaining);
        unlocked.add(u);
        c.tell("Разработка завершена · " + u.title);
        return null;
    }

    public int homeChart(int level) {
        return switch (level) {
            case 3 -> unlocked.contains(Upgrade.HOME_III) ? 1 : 0;
            case 4 -> unlocked.contains(Upgrade.HOME_IV) ? 1 : 0;
            case 5 -> unlocked.contains(Upgrade.HOME_V) ? 1 : 0;
            default -> 1;
        };
    }

    public int harvestBonus(Job job, int base, int clock, int person) {
        double n =
                switch (job) {
                    case LOGGER -> unlocked.contains(Upgrade.LOG_FAST) ? .05 : 0;
                    case FARMER ->
                            seasonYield(clock) + (unlocked.contains(Upgrade.FARM_FAST) ? .1 : 0);
                    default -> 0;
                };
        double estimate = base * n + remainder.getOrDefault(job, 0.0);
        int delta = (int) Math.floor(estimate + 1e-8);
        remainder.put(job, estimate - delta);
        if (job == Job.LOGGER && unlocked.contains(Upgrade.LOG_EXTRA)) {
            var rnd = new Random(31L * clock + person * 7919L);
            for (int i = 0; i < base; i++) if (rnd.nextInt(100) == 0) delta++;
        }
        return Math.max(0, base + delta);
    }

    public enum Season {
        SPRING("Весна"),
        SUMMER("Лето"),
        AUTUMN("Осень"),
        WINTER("Зима");
        public final String title;

        Season(String title) {
            this.title = title;
        }
    }

    public Season season() {
        return Season.values()[(activeDays / 7) % 4];
    }

    public record Forecast(String next, int ticks) {}

    public Forecast forecast;

    public boolean roadAt(int x, int z) {
        for (var road : routes)
            if (x >= Math.min(road.first().x(), road.last().x())
                    && x <= Math.max(road.first().x(), road.last().x())
                    && z >= Math.min(road.first().z(), road.last().z())
                    && z <= Math.max(road.first().z(), road.last().z())) return true;
        return false;
    }

    public String weather() {
        return storm
                ? (season() == Season.WINTER && climate < 1 ? "Метель" : "Гроза")
                : wet ? "Дождь" : season() == Season.SUMMER && climate > 0 ? "Жара" : "Ясно";
    }

    boolean noisy(Colony c, Person p) {
        if (!enabled || !c.night || c.policy != Colony.Policy.SHIFTS || p.home == 0) return false;
        var house = c.plot(p.home);
        if (house == null) return false;
        for (var kind : List.of(Kind.SMITH, Kind.ARMORY, Kind.GARAGE)) {
            var plant = c.best(kind);
            if (plant != null && plant.origin.distance(house.origin) < 14) return true;
        }
        var shop = services.get(Service.WORKSHOP);
        return shop != null
                && ready(Service.WORKSHOP, c.clock)
                && shop.pos().distance(house.origin) < 12;
    }

    int commutePenalty(Colony c, Person p) {
        if (!enabled || p.home == 0) return 0;
        var house = c.plot(p.home);
        var office = c.best(p.job.post);
        if (house == null || office == null) return 0;
        int distance = house.door().distance(office.door());
        int threshold = wet ? 25 : 38;
        if (p.routeLength > 0 && !p.routeBlocked) distance = Math.max(distance, p.routeLength - 3);
        return distance > threshold ? 1 : 0;
    }

    public double seasonYield(int clock) {
        if (!enabled) return 0;
        return switch (season()) {
            case SPRING -> .2 + (wet && !storm ? .15 : 0);
            case SUMMER -> climate > 0 ? -.12 : .12;
            case AUTUMN -> wet ? .06 : .18;
            case WINTER -> ready(Service.GREENHOUSE, clock) ? 0 : climate > 0 ? -.3 : -.7;
        };
    }

    void weather(ServerLevel w, Colony c) {
        int now = (int) Math.floorDiv(w.getOverworldClockTime(), 24000);
        if (lastWorldDay >= 0 && now > lastWorldDay)
            activeDays += (int) Math.min(1L, (long) now - lastWorldDay);
        lastWorldDay = now;
        var biome = w.getBiome(c.hall().origin.pos()).value();
        wet = w.isRaining() && biome.hasPrecipitation();
        forecast = null;
        if (biome.hasPrecipitation()
                && w.dimensionType().hasSkyLight()
                && w.getGameRules()
                        .get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER)) {
            var data = w.getWeatherData();
            if (data.getClearWeatherTime() > 0) {
                forecast = new Forecast("Конец периода ясной погоды", data.getClearWeatherTime());
            } else if (data.getRainTime() > 0) {
                forecast =
                        new Forecast(
                                wet ? "Прекращение осадков" : "Начало осадков", data.getRainTime());
                if (wet && data.getThunderTime() > 0 && data.getThunderTime() < data.getRainTime())
                    forecast =
                            new Forecast(
                                    w.isThundering() ? "Ослабление грозы" : "Усиление осадков",
                                    data.getThunderTime());
            }
        }
        storm = w.isThundering() && wet;
        float t = biome.getBaseTemperature();
        climate = t > .91f ? 1 : t < .25f ? -1 : 0;
    }

    public boolean installPlayer(Colony c, UUID id, Upgrade upgrade) {
        if (!upgrade.personal() || !unlocked.contains(upgrade)) return false;
        var owned = personal.computeIfAbsent(id, k -> EnumSet.noneOf(Upgrade.class));
        if (owned.contains(upgrade) || !c.stock.spend(new Cargo().add(Good.COIN, 8))) return false;
        return owned.add(upgrade);
    }

    public boolean has(UUID id, Upgrade type) {
        var owned = personal.get(id);
        return owned != null && owned.contains(type);
    }
}
