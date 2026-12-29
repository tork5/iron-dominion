package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Operations {
    public static final int GROUPS = 3;

    public record Crew(int target, Civic.Backup backup) {}

    public enum DeliveryStage {
        WAITING,
        TO_WAREHOUSE,
        TO_SITE,
        READY
    }

    public final Map<Integer, Crew> crews = new LinkedHashMap<>();
    public final Map<Integer, Integer> mentors = new LinkedHashMap<>();
    public final List<Integer> triage = new ArrayList<>();
    public final List<Integer> students = new ArrayList<>();
    public int foodReserve;
    public int fuelReserve;
    public int feastUntil, nextFeast, lastWinterWarning = -1;
    public int residentNoticeAfter;
    public ResidentNotice residentNotice;
    public final Map<Integer, Integer> prepared = new LinkedHashMap<>();

    public enum Need {
        MENTOR,
        SUPPLIES,
        RATIONS
    }

    public record ResidentNotice(int person, Need need, int opened, int deadline) {}

    private final transient Map<Integer, Integer> active = new LinkedHashMap<>();

    public Crew crew(Colony c, int group) {
        return crews.getOrDefault(group, new Crew(0, c.civic.backup));
    }

    public String assignCrew(Colony c, int resident, int group) {
        var p = c.person(resident);
        if (p == null || p.job != Job.BUILDER || group < 0 || group > GROUPS)
            return "Выбери строителя и бригаду";
        p.crew = group;
        return "";
    }

    public String assignSite(Colony c, int group, int plot) {
        if (group <= 0 || group > GROUPS) return "Выбери бригаду";
        if (plot != 0) {
            var site = c.plot(plot);
            if (site == null || !site.pending()) return "Заказ уже недоступен";
            for (var entry : crews.entrySet())
                if (entry.getKey() != group && entry.getValue().target() == plot)
                    return "Здесь уже назначена другая бригада";
        }
        crews.put(group, new Crew(plot, crew(c, group).backup()));
        return "";
    }

    public void backup(Colony c, int group, Civic.Backup value) {
        if (group == 0) c.civic.backup = value;
        else crews.put(group, new Crew(crew(c, group).target(), value));
    }

    void allocate(Colony c) {
        active.clear();
        for (int group = 1; group <= GROUPS; group++) {
            var configured = crew(c, group);
            if (configured.target() != 0 && hasWorkers(c, group)) {
                var site = c.plot(configured.target());
                if (site != null && site.pending()) active.put(group, site.id);
            }
        }
        for (int group = 0; group <= GROUPS; group++) {
            if (active.containsKey(group) || !hasWorkers(c, group)) continue;
            for (var id : c.queue) {
                if (active.containsValue(id)) continue;
                var b = c.plot(id);
                if (b != null && b.pending() && b.delivery == DeliveryStage.READY) {
                    active.put(group, id);
                    break;
                }
            }
        }
    }

    private boolean hasWorkers(Colony c, int group) {
        return c.people.stream()
                .anyMatch(
                        p ->
                                p.job == Job.BUILDER
                                        && p.crew == group
                                        && p.ready()
                                        && !p.underPressure());
    }

    Building work(Colony c, Person p) {
        return c.plot(active.getOrDefault(p.crew, 0));
    }

    boolean onBreak(Colony c, Person p) {
        return (c.civic.enabled
                        ? c.mealLine.contains(p.id) || !p.serving.isBlank()
                        : feastUntil > c.clock)
                && !p.job.military()
                && p.job != Job.DOCTOR
                && p.deliverySite == 0;
    }

    boolean preparing(Colony c, Person p) {
        if (p.job != Job.BUILDER
                || !p.ready()
                || p.underPressure()
                || p.deliverySite > 0
                || inClass(c, p)
                || onBreak(c, p)
                || crew(c, p.crew).backup() != Civic.Backup.PREPARE) return false;
        var site = work(c, p);
        return (site == null || site.delivery != DeliveryStage.READY || c.civic.storm)
                && c.civic.ready(Civic.Service.WORKSHOP, c.clock);
    }

    void prepare(Colony c) {
        if (c.conflict.active() || c.sleeping() || c.clock % 8 != 0) return;
        for (var p : c.people)
            if (preparing(c, p))
                prepared.merge(p.crew, 2, (left, added) -> Math.min(24, left + added));
    }

    public int mealCost(Colony c) {
        if (c.civic.enabled)
            return (int)
                    c.people.stream()
                            .filter(p -> p.ready() && !p.job.military() && p.job != Job.COOK)
                            .count();
        return 2 * ((c.people.size() + 3) / 4) + 2;
    }

    String feast(Colony c) {
        if (!c.civic.ready(Civic.Service.CANTEEN, c.clock)) return "Сначала открой столовую";
        if (c.conflict.active()) return "Дождись конца тревоги";
        if (c.clock < nextFeast) return "Столовой нужно время до следующего обеда";
        if (c.civic.enabled) {
            if (!Dining.hasCook(c)) return "Назначь повара";
            if (c.night) return "Дождись утра";
            if (c.portions < mealCost(c)) return "Нужно порций · " + mealCost(c);
            feastUntil = c.clock + 110;
            nextFeast = c.clock + 240;
            for (var p : c.people)
                if (p.ready() && !p.job.military() && p.job != Job.COOK) p.nextMeal = c.clock;
            c.tell("Столовая открыта · горожане собираются на обед");
            return "";
        }
        if (lendable(c, Good.BREAD) < mealCost(c)) return "Для обеда нужен хлеб сверх резерва";
        c.stock.add(Good.BREAD, -mealCost(c));
        feastUntil = c.clock + 35;
        nextFeast = c.clock + 240;
        for (var p : c.people) {
            if (p.deployed || p.convoy > 0) continue;
            p.energy = Math.min(100, p.energy + 25);
            p.fear = Math.max(0, p.fear - 28);
            p.missedMeals = 0;
            p.remember(c.clock, 0, "Общий обед в столовой", 1);
            for (var q : c.people)
                if (q.id > p.id
                        && p.bond.getOrDefault(q.id, 0) < 0
                        && !q.deployed
                        && q.convoy == 0) {
                    int bond = Math.min(0, p.bond.get(q.id) + 10);
                    p.relate(q, bond);
                    q.relate(p, bond);
                }
        }
        c.tell("Общий обед · горожане взяли короткий перерыв");
        return "";
    }

    public int reserveMeals(Colony c) {
        int portion = c.policy == Colony.Policy.RATIONS ? 6 : 4;
        return Math.min(foodReserve, c.stock.get(Good.BREAD))
                / Math.max(1, (c.people.size() + portion - 1) / portion);
    }

    void daily(Colony c) {
        if (c.civic.activeDays % 7 >= 5
                && c.civic.season() == Civic.Season.AUTUMN
                && lastWinterWarning != c.civic.activeDays / 7
                && reserveMeals(c) < 6) {
            lastWinterWarning = c.civic.activeDays / 7;
            c.tell("До зимы осталось мало времени. Резерв еды меньше шести приёмов пищи.");
        }
        updateNotice(c);
    }

    private void updateNotice(Colony c) {
        if (residentNotice != null) {
            var n = residentNotice;
            var p = c.person(n.person());
            boolean done =
                    p != null
                            && switch (n.need()) {
                                case MENTOR -> mentors.containsKey(p.id);
                                case SUPPLIES ->
                                        c.queue.stream()
                                                .map(c::plot)
                                                .filter(java.util.Objects::nonNull)
                                                .noneMatch(
                                                        b -> b.delivery == DeliveryStage.WAITING);
                                case RATIONS -> feastUntil > c.clock || p.missedMeals == 0;
                            };
            if (done) {
                p.remember(c.clock, 0, "Совет откликнулся на мою просьбу", 2);
                c.influence = Math.min(100, c.influence + 3);
            }
            if (done || p == null || c.clock >= n.deadline()) dismissNotice(c);
            return;
        }
        if (c.clock < residentNoticeAfter || c.conflict.active()) return;
        for (var p : c.people) {
            Need need = null;
            if (p.missedMeals >= 2 && !p.deployed) need = Need.RATIONS;
            else if (p.job == Job.BUILDER
                    && c.queue.stream()
                            .map(c::plot)
                            .filter(java.util.Objects::nonNull)
                            .anyMatch(
                                    b ->
                                            b.delivery == DeliveryStage.WAITING
                                                    && (b.detailed
                                                            ? b.remaining() > 0
                                                            : !c.stock.covers(b.paid))))
                need = Need.SUPPLIES;
            else if (p.ready()
                    && p.xp < 12
                    && !mentors.containsKey(p.id)
                    && c.people.stream()
                            .anyMatch(
                                    q ->
                                            q.job == p.job
                                                    && q.xp >= p.xp + 20
                                                    && !mentors.containsKey(q.id)
                                                    && !mentors.containsValue(q.id)))
                need = Need.MENTOR;
            if (need == null) continue;
            residentNotice = new ResidentNotice(p.id, need, c.clock, c.clock + 180);
            break;
        }
        residentNoticeAfter = c.clock + 240;
    }

    void dismissNotice(Colony c) {
        residentNotice = null;
        residentNoticeAfter = c.clock + 240;
    }

    boolean building(Colony c, Person p, Building site) {
        return site != null
                && p.job == Job.BUILDER
                && p.ready()
                && !p.underPressure()
                && p.deliverySite == 0
                && !inClass(c, p)
                && !onBreak(c, p)
                && active.getOrDefault(p.crew, 0) == site.id
                && (!site.detailed
                        || (p.entity != null
                                && Tools.usable(c, p)
                                && !ResidentInventory.browsing(p)
                                && p.shelfSite <= 0
                                && p.panicUntil <= c.clock
                                && p.pos != null));
    }

    double rate(Colony c, int plot) {
        if (!c.civic.enabled) return c.rate();
        if (c.conflict.active() || c.night) return 0;
        double rate = 0;
        var site = c.plot(plot);
        for (var p : c.people)
            if (building(c, p, site))
                rate += (p.buildPace()) * (site.detailed ? Tools.speed(p) : 1);
        if (rate > 0 && !c.civic.storm && !c.sleeping()) {
            for (var assignment : active.entrySet())
                if (assignment.getValue() == plot
                        && prepared.getOrDefault(assignment.getKey(), 0) > 0) {
                    prepared.computeIfPresent(assignment.getKey(), (group, value) -> value - 1);
                    rate += .45;
                }
        }
        if (rate > 0 && c.policy == Colony.Policy.SHIFTS) rate += .45;
        return Math.min(6, c.civic.wet ? rate * .82 : rate);
    }

    List<Building> sites(Colony c) {
        var result = new ArrayList<Building>();
        for (int id : active.values()) {
            var p = c.plot(id);
            if (p != null) result.add(p);
        }
        return result;
    }

    boolean onTerrain(Colony c, Person p) {
        if (c.civic.enabled
                        && (!Tools.usable(c, p)
                                || p.panicUntil > c.clock
                                || p.shelfSite > 0
                                || ResidentInventory.browsing(p))
                || c.civic.works.isEmpty()
                || p.job != Job.BUILDER
                || !p.ready()
                || p.underPressure()
                || p.deliverySite != 0
                || inClass(c, p)
                || onBreak(c, p)) return false;
        var site = work(c, p);
        return (site == null || site.delivery != DeliveryStage.READY || c.civic.storm)
                && crew(c, p.crew).backup() == Civic.Backup.TERRAIN;
    }

    int terrainRate(Colony c) {
        if (!c.civic.enabled) return c.current() == null ? c.rate() * 3 : 0;
        if (c.conflict.active() || c.sleeping()) return 0;
        double total = 0;
        for (var p : c.people) if (onTerrain(c, p)) total += (p.buildPace());
        return total == 0 ? 0 : Math.clamp((int) Math.round(total * 3), 1, 18);
    }

    static Point warehouse(Colony c) {
        var store = c.best(Kind.STORE);
        return (store == null ? c.hall() : store).door();
    }

    static Point deliveryPoint(Building b) {
        return b.origin.local(b.turn, 0, 0, b.kind.depth() + 2);
    }

    Building delivery(Colony c, Person p) {
        var b = c.plot(p.deliverySite);
        return b != null && b.pending() && b.carrier == p.id && b.delivery != DeliveryStage.READY
                ? b
                : null;
    }

    void dispatch(ServerLevel w, Colony c) {
        for (var p : c.people)
            if (p.deliverySite != 0 && delivery(c, p) == null) p.deliverySite = 0;
        if (!c.civic.enabled || c.sleeping() || c.conflict.active()) return;
        for (var id : c.queue) {
            var b = c.plot(id);
            if (b == null || !b.pending() || b.delivery == DeliveryStage.READY) continue;
            if (!Construction.loaded(w, b)) {
                b.issue = "Подойди к участку";
                continue;
            }
            if (b.delivery == DeliveryStage.WAITING) {
                if (b.detailed) {
                    if (b.remaining() > 0) {
                        b.issue = "Нужно ещё " + b.remaining() + " шт. · открой смету";
                        continue;
                    }
                } else if (!c.stock.spend(b.paid)) {
                    b.issue = "Запрошено · " + c.stock.shortage(b.paid);
                    continue;
                }
                if (b.detailed && b.kind == Kind.HALL && b.tier == 0) {
                    delivered(c, b);
                    continue;
                }
                b.delivery = DeliveryStage.TO_WAREHOUSE;
            }
            var p = c.person(b.carrier);
            if (p != null
                    && p.ready()
                    && p.deliverySite == b.id
                    && (p.job == Job.PORTER || p.job == Job.BUILDER)) continue;
            if (p != null && p.deliverySite == b.id) p.deliverySite = 0;
            b.carrier = 0;
            // Keep at most one shipment per available worker. A builder can fetch the order in a
            // small village.
            p =
                    c.people.stream()
                            .filter(
                                    a ->
                                            a.job == Job.PORTER
                                                    && a.ready()
                                                    && a.bag.isEmpty()
                                                    && !onBreak(c, a)
                                                    && a.deliverySite == 0)
                            .findFirst()
                            .orElse(null);
            if (p == null && c.count(Job.PORTER) == 0)
                p =
                        c.people.stream()
                                .filter(
                                        a ->
                                                a.job == Job.BUILDER
                                                        && a.ready()
                                                        && !onBreak(c, a)
                                                        && a.deliverySite == 0
                                                        && a.shelfSite == 0)
                                .findFirst()
                                .orElse(null);
            if (p != null) {
                p.deliverySite = b.id;
                b.carrier = p.id;
                if (b.detailed && b.kind == Kind.HALL && b.tier == 0) {
                    delivered(c, b);
                    continue;
                }
                b.delivery = DeliveryStage.TO_WAREHOUSE;
                b.issue = "Поставка · " + p.name + " идёт на склад";
            } else b.issue = "Материалы зарезервированы · ждём логиста";
        }
    }

    String deliverByPlayer(ServerLevel w, Colony c, Building b, Point here) {
        if (!b.pending() || b.delivery == DeliveryStage.READY) return "Участок уже снабжён";
        if (here.distance(b.door()) > 8
                || Math.abs(here.y() - b.origin.y()) > 5
                || !Construction.loaded(w, b)) return "Для ручной доставки подойди к входу участка";
        if (b.detailed && b.remaining() > 0) return "Сначала передай материалы из сметы";
        if (!b.detailed && b.delivery == DeliveryStage.WAITING && !c.stock.spend(b.paid))
            return "Не хватает · " + c.stock.shortage(b.paid);
        delivered(c, b);
        return "";
    }

    void delivered(Colony c, Building b) {
        var p = c.person(b.carrier);
        if (p != null) p.deliverySite = 0;
        b.carrier = 0;
        b.delivery = DeliveryStage.READY;
        b.issue = "";
        c.log("Доставлены материалы · " + b.kind.title);
    }

    void cancel(Colony c, Building b) {
        active.values().removeIf(id -> id == b.id);
        if (!b.detailed && b.delivery != DeliveryStage.WAITING) c.stock.add(b.paid);
        var p = c.person(b.carrier);
        if (p != null) p.deliverySite = 0;
        b.carrier = 0;
    }

    public String mentor(Colony c, int student, int teacher) {
        var p = c.person(student);
        if (p == null) return "Житель недоступен";
        if (teacher == 0) {
            mentors.remove(student);
            return "";
        }
        var q = c.person(teacher);
        if (q == null
                || q == p
                || p.job != q.job
                || q.xp < p.xp + 20
                || mentors.containsKey(q.id)
                || mentors.containsValue(p.id)
                || mentors.containsValue(q.id))
            return "Нужен свободный наставник той же профессии с большим опытом";
        mentors.put(p.id, q.id);
        return "";
    }

    boolean mentoring(Colony c, Person p) {
        if (!p.ready() || !mentors.containsValue(p.id)) return false;
        for (var e : mentors.entrySet())
            if (e.getValue() == p.id) {
                var apprentice = c.person(e.getKey());
                return apprentice != null && apprentice.ready() && apprentice.job == p.job;
            }
        return false;
    }

    String enroll(Colony c, int id) {
        var p = c.person(id);
        if (p == null) return "Житель недоступен";
        if (students.remove((Integer) id)) return "";
        if (p.job.military()) return "Военные тренируются в казарме";
        if (!c.civic.ready(Civic.Service.SCHOOL, c.clock)) return "Сначала открой школу";
        if (students.size() >= 4) return "В классе четыре места";
        students.add(id);
        return "";
    }

    boolean inClass(Colony c, Person p) {
        return c.civic.ready(Civic.Service.SCHOOL, c.clock)
                && c.clock % 96 < 24
                && students.contains(p.id)
                && !p.job.military()
                && p.deliverySite == 0
                && !c.sleeping()
                && !c.conflict.active();
    }

    void teach(Colony c) {
        for (int id : students) {
            var p = c.person(id);
            if (p != null && p.ready() && inClass(c, p)) {
                var school = c.civic.services.get(Civic.Service.SCHOOL);
                if (p.pos.distance(school.pos()) <= 7) {
                    p.learn(4);
                    if (c.clock % 96 == 0) p.remember(c.clock, 0, "Занятие в школе", 1);
                }
            }
        }
        for (var e : mentors.entrySet()) {
            var p = c.person(e.getKey());
            var teacher = c.person(e.getValue());
            if (p == null
                    || teacher == null
                    || !p.ready()
                    || !teacher.ready()
                    || p.job != teacher.job
                    || c.sleeping()) continue;
            if (onBreak(c, p)
                    || onBreak(c, teacher)
                    || p.underPressure()
                    || teacher.underPressure()) continue;
            p.learn(c.civic.ready(Civic.Service.SCHOOL, c.clock) ? 7 : 4);
            p.remember(c.clock, teacher.id, "Наставник помог освоить работу", 1);
            int bond = Math.min(100, p.bond.getOrDefault(teacher.id, 0) + 1);
            p.relate(teacher, bond);
            teacher.relate(p, bond);
        }
    }

    public List<Person> patients(Colony c) {
        var injured = new ArrayList<Person>();
        for (int id : triage) {
            var p = c.person(id);
            if (p != null && p.wounds > 0 && !p.deployed && p.convoy == 0) injured.add(p);
        }
        c.people.stream()
                .filter(p -> p.wounds > 0 && !p.deployed && p.convoy == 0 && !injured.contains(p))
                .sorted(
                        java.util.Comparator.comparingInt((Person p) -> p.injuryAt)
                                .thenComparingInt(p -> p.id))
                .forEach(injured::add);
        return injured;
    }

    public int beds(Colony c) {
        return c.level(Kind.CLINIC) * 2 * Math.min(3, c.count(Job.DOCTOR));
    }

    java.util.Set<Integer> admitted(Colony c) {
        var result = new java.util.HashSet<Integer>();
        for (var p : patients(c)) {
            if (result.size() >= beds(c)) break;
            if (!p.deployed && p.convoy == 0) result.add(p.id);
        }
        return result;
    }

    String prioritize(Colony c, int id) {
        var p = c.person(id);
        if (p == null || p.wounds == 0) return "Этот житель не в очереди";
        if (!triage.remove((Integer) id)) triage.addFirst(id);
        return "";
    }

    void forget(int id) {
        triage.remove((Integer) id);
        students.remove((Integer) id);
        mentors.remove(id);
        mentors.values().removeIf(value -> value == id);
    }

    public int lendable(Colony c, Good good) {
        int reserve = good == Good.BREAD ? foodReserve : good == Good.FUEL ? fuelReserve : 0;
        return Math.max(0, c.stock.get(good) - reserve);
    }
}
