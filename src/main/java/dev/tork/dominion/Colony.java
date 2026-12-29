package dev.tork.dominion;

import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.Kind.*;

import java.util.*;

/**
 * Durable rules, independent of chunks, client and wall-clock time. Unit of time is an active
 * second.
 */
public final class Colony {
    public enum Office {
        LEADER("Глава"),
        STEWARD("Управляющий"),
        ENGINEER("Инженер"),
        COMMANDER("Командир"),
        OBSERVER("Наблюдатель");
        public final String title;

        Office(String title) {
            this.title = title;
        }

        public boolean build() {
            return this == LEADER || this == STEWARD || this == ENGINEER;
        }

        public boolean army() {
            return this == LEADER || this == STEWARD || this == COMMANDER;
        }

        public boolean manage() {
            return this == LEADER || this == STEWARD;
        }
    }

    public enum Order {
        DEFEND("Оборона"),
        FOLLOW("За мной"),
        HOLD("Держать точку"),
        RETURN("Назад"),
        ADVANCE("К метке"),
        RAID("Вылазка");
        public final String title;

        Order(String title) {
            this.title = title;
        }
    }

    public enum Policy {
        BALANCED("Обычный день", "Работа и отдых по графику."),
        SHIFTS(
                "Вторая смена",
                "Стройки быстрее, но доверие падает. Ночью производство продолжается."),
        RATIONS("Экономия еды", "Интервал между обедами дольше на 65 секунд. Влияние снижается."),
        RELIEF("Выплаты", "За 3 монеты в минуту растут доверие и приток переселенцев.");
        public final String title, hint;

        Policy(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    public record Entry(int when, String text) {}

    public record Friend(String name, Office role) {}

    public UUID id, owner, capitalId;
    transient Colony seat;
    public final Set<UUID> expeditions = new HashSet<>();
    final Map<UUID, UUID> cityFocus = new HashMap<>();
    final List<CityNetwork.Shipment> shipments = new ArrayList<>();

    Colony capital() {
        return seat == null ? this : seat;
    }

    public String name, ownerName;
    public int machineLosses;
    public int color,
            clock,
            speed = 1,
            influence = 72,
            nextId = 1,
            generation,
            migrants,
            losses,
            wins,
            defeats;
    public Map<UUID, Friend> members = new LinkedHashMap<>();
    public List<Building> plots = new ArrayList<>();
    public List<Person> people = new ArrayList<>();
    public List<Vehicle> fleet = new ArrayList<>();
    public List<Entry> journal = new ArrayList<>();
    public List<Integer> queue = new ArrayList<>();
    public Point crate;
    public Cargo provisions = new Cargo();
    public Cargo stock = Cargo.supplies(105, 75, 0).add(BREAD, 56).add(COIN, 35),
            outbound = new Cargo();
    public Set<Tech> tech = EnumSet.noneOf(Tech.class);
    public Tech studying;
    public int research;
    public Policy policy = Policy.BALANCED;
    public boolean powered, night;
    public Order order = Order.DEFEND;
    public Point rally, marker;
    public UUID commander;
    public Conflict conflict = new Conflict();
    public Campaign campaign = new Campaign();
    public Rules rules = Rules.DEFAULT;
    public Civic civic = new Civic();
    public transient double labor;
    public int format;
    public int fallbackShelter;
    public int sightedUntil;
    public int portions, nextServing;
    public transient int voiceAt, fearAt;
    public List<Integer> mealLine = new ArrayList<>();
    public final Map<String, UUID> errands = new LinkedHashMap<>();

    public boolean hasLookout() {
        for (var p : people)
            if (p.ready() && p.panicUntil <= clock && !p.underPressure() && p.pos != null) {
                if (p.job == Job.SCOUT && level(BARRACKS) > 0) return true;
                if (p.job == Job.WATCH) {
                    var tower = plot(p.workplace);
                    if (tower != null
                            && tower.kind == p.job.post
                            && tower.active()
                            && p.pos.distance(tower.origin) <= 5) return true;
                }
            }
        return false;
    }

    public boolean knowsRaid() {
        return hasLookout() && (conflict.active() || conflict.warned)
                || sightedUntil > clock && conflict.active();
    }

    public boolean traditional;
    public boolean rivalEnabled = true;
    public Resistance enemyPreset = Resistance.NORMAL;
    public Resistance resistance = Resistance.NORMAL;
    public transient boolean awake, loaded;
    public transient String notice;
    // Keep distinct loss reports if more than one reaches the town in the same second.
    final transient ArrayDeque<String> reports = new ArrayDeque<>();

    void report(String text) {
        log(text);
        reports.addLast(text);
    }

    public Colony() {}

    public Colony(
            String name, UUID owner, String ownerName, Point pos, int turn, int color, int speed) {
        this.id = UUID.randomUUID();
        format = 10;
        this.owner = owner;
        this.ownerName = ownerName;
        this.name = name;
        this.color = color;
        this.speed = speed;
        members.put(owner, new Friend(ownerName, Office.LEADER));
        Building hall = new Building(nextId++, HALL, pos, turn, 1);
        plots.add(hall);
        rally = hall.door();
        commander = owner;
        for (int i = 0; i < 6; i++) arrive(Job.FREE);
        conflict.init(id);
        log(
                "На месте будущей ратуши заложен первый камень. "
                        + ownerName
                        + " основал поселение «"
                        + name
                        + "».");
    }

    public Office office(UUID p) {
        var f = members.get(p);
        return f == null ? null : f.role();
    }

    /** The plot and council exist as soon as the player accepts the survey. */
    public boolean founding() {
        return !plots.isEmpty() && hall().tier == 0;
    }

    public boolean awaitingHall() {
        return founding() && !hall().pending();
    }

    public void stakeHall(Point origin, int turn, Timber trees, Region region) {
        Building b = hall();
        b.tier = b.target = 0;
        b.turn = turn & 3;
        b.origin = origin;
        b.timber = trees;
        b.region = region;
        b.start(new Cargo());
        b.delivery = Operations.DeliveryStage.WAITING;
        queue.remove((Integer) b.id);
        queue.addFirst(b.id);
        rally = b.door();
        houseResidents();
    }

    public Building hall() {
        return plots.getFirst();
    }

    public Building plot(int id) {
        for (var p : plots) if (p.id == id) return p;
        return null;
    }

    public Person person(int id) {
        for (var p : people) if (p.id == id) return p;
        return null;
    }

    public Vehicle vehicle(int id) {
        for (var v : fleet) if (v.id == id) return v;
        return null;
    }

    public Building best(Kind kind) {
        Building out = null;
        for (var p : plots)
            if (p.kind == kind && p.active() && (out == null || out.tier < p.tier)) out = p;
        return out;
    }

    public int level(Kind k) {
        var b = best(k);
        return b == null ? 0 : b.tier;
    }

    /** Keep a stable assignment when multiple buildings have the same profession. */
    public Building workplace(Person p) {
        if (p.job == Job.FREE) return null;
        if (p.job == Job.BUILDER && founding()) {
            p.workplace = hall().id;
            return hall();
        }
        var current = plot(p.workplace);
        if (current != null
                && current.kind == p.job.post
                && (current.active() || p.job == Job.BUILDER)) return current;
        var found =
                plots.stream()
                        .filter(b -> b.kind == p.job.post && (b.active() || p.job == Job.BUILDER))
                        .filter(
                                b ->
                                        b.kind.specialist() == null
                                                || people.stream()
                                                        .noneMatch(
                                                                other ->
                                                                        other != p
                                                                                && other.workplace
                                                                                        == b.id))
                        .min(
                                Comparator.comparingLong(
                                                (Building b) ->
                                                        people.stream()
                                                                .filter(
                                                                        other ->
                                                                                other != p
                                                                                        && other.workplace
                                                                                                == b.id)
                                                                .count())
                                        .thenComparingInt(b -> -b.tier))
                        .orElse(null);
        p.workplace = found == null ? 0 : found.id;
        return found;
    }

    public int count(Job j) {
        int n = 0;
        for (var p : people) if (p.job == j && p.ready()) n++;
        return n;
    }

    public int radius() {
        return 48 + hall().tier * 9;
    }

    public int capacity() {
        int n = 6;
        for (var p : plots)
            if (p.kind == HOME && p.active()) n += 2 + p.tier * 2;
            else if (p.kind.pasture()
                    && p.active()
                    && people.stream()
                            .anyMatch(a -> a.workplace == p.id && a.job == p.kind.specialist()))
                n++;
        return Math.min(rules.residents(), n);
    }

    public int space(Good good) {
        return stock.space(good, Warehouse.pages(this, good == COIN));
    }

    public boolean canDeploy(Person p) {
        return p.ready()
                && (p.job == Job.GUARD || p.job == Job.SCOUT)
                && p.gear.supplied()
                && (!traditional || p.gear.weapon() != FieldKit.Weapon.GUN);
    }

    public int army() {
        return (int) people.stream().filter(this::canDeploy).count();
    }

    public int era() {
        return tech.contains(Tech.AUTOMATION)
                ? 6
                : tech.contains(Tech.FLIGHT)
                        ? 5
                        : tech.contains(Tech.ARMOR)
                                ? 4
                                : tech.contains(Tech.INDUSTRY)
                                        ? 3
                                        : tech.contains(Tech.MASONRY) ? 2 : 1;
    }

    public String title() {
        return Tech.ROMAN[era()] + " · " + Tech.era(this, era());
    }

    public void log(String message) {
        journal.addFirst(new Entry(clock, message));
        if (journal.size() > 36) journal.removeLast();
    }

    public void tell(String message) {
        log(message);
        notice = message;
    }

    public void arrive(Job job) {
        int n = generation++;
        String fullname = CitizenNames.next(this, n);
        var p = new Person(nextId++, fullname, n % 12, job, hall().door());
        p.arrival = clock;
        p.nextMeal = clock + 90 + Math.floorMod(p.id * 11, 90);
        p.energy = 86 + (int) Math.floorMod(7L * p.id, 15);
        people.add(p);
        houseResidents();
        if (n >= 6) log("К колонии присоединился новый житель — " + p.name + ".");
    }

    /** Prefer a private home, then the six original bunks, then provisional shelter. */
    public void houseResidents() {
        if (plots.isEmpty()) return;
        var residents = new ArrayList<Person>();
        var occupied = new HashSet<Integer>();
        for (var person : people) {
            var post = plot(person.workplace);
            if (post != null
                    && post.active()
                    && post.kind.pasture()
                    && post.kind.specialist() == person.job
                    && occupied.add(post.id)) person.home = post.id;
            else residents.add(person);
        }
        int n = 0;
        for (var b : plots)
            if (b.kind == HOME && b.active()) {
                int m = 2 + b.tier * 2;
                while (n < residents.size() && m-- > 0) residents.get(n++).home = b.id;
            }
        int berths = founding() ? 0 : 6;
        while (n < residents.size()) residents.get(n++).home = berths-- > 0 ? hall().id : 0;
    }

    public void fallen(Person p) {
        fallen(p, "бой во время вылазки");
    }

    public void fallen(Person p, String cause) {
        if (!people.remove(p)) return;
        mealLine.remove((Integer) p.id);
        civic.posts.remove(p.id);
        civic.operations.forget(p.id);
        for (var other : people) {
            other.bond.remove(p.id);
            if (other.attachment == p.id) {
                other.attachment = 0;
                other.remember(clock, p.id, "Потеря близкого · " + p.name, -3);
                other.energy = Math.max(0, other.energy - 20);
            }
        }
        houseResidents();
        for (var v : fleet) if (v.driver == p.id) v.driver = 0;
        influence = Math.max(15, influence - 4);
        losses++;
        report("§cПотеря · §f" + p.displayName() + " (" + p.job.title + ") — " + cause + ".");
    }

    public String requirement(Job job) {
        if (traditional && job.post.modern())
            return "В этом мире нет современной техники и огнестрела";
        if (job == Job.FREE) return "";
        if (job == Job.BUILDER && (founding() || plots.stream().anyMatch(b -> b.kind == BUILDER)))
            return "";
        if (!civic.enabled && job.basic()) return "";
        if (job.crew() && level(BARRACKS) < 3) return "Нужны казармы III уровня";
        if (level(job.post) == 0) return "Требуется · " + job.post.title;
        if (job.post.specialist() != null
                && plots.stream()
                        .noneMatch(
                                b ->
                                        b.kind == job.post
                                                && b.active()
                                                && !b.pending()
                                                && people.stream()
                                                        .noneMatch(q -> q.workplace == b.id)))
            return "Все места заняты · " + job.post.title;
        return "";
    }

    public String assign(int who, Job to) {
        var p = person(who);
        if (p == null || !p.ready()) return "Житель сейчас занят";
        if (p.job == to) return "Уже назначен";
        if (!p.serving.isEmpty() || mealLine.contains(p.id)) return "Дождись конца обеда";
        if (!p.bag.isEmpty()) return "Дождись разгрузки или забери вещи жителя";
        if (!p.tool.isEmpty()) return "Сначала забери инструмент жителя";
        var why = requirement(to);
        if (!why.isEmpty()) return why;
        if (to.military()
                && !p.job.military()
                && people.stream().filter(a -> a.job.military()).count() >= rules.soldiers())
            return "Предел военного состава · " + rules.soldiers();
        if (to.military() && !stock.spend(new Cargo().add(BREAD, 3)))
            return "Нужно 3 хлеба на складе";
        for (var v : fleet) if (v.driver == p.id) v.driver = 0;
        p.reassign(to);
        p.workplace = 0;
        p.workTarget = null;
        p.freightFrom = p.freightTarget = 0;
        Forestry.reset(p);
        p.shelfSite = 0;
        p.shelfTarget = null;
        p.blockedUntil = 0;
        p.mining = 0;
        p.returning = false;
        workplace(p);
        houseResidents();
        civic.operations.forget(p.id);
        if (to != Job.BUILDER) p.crew = 0;
        if (!to.military()) civic.posts.remove(p.id);
        p.training = to.crew() ? 30 : to.military() ? 14 : 3;
        if (p.trait() == Person.Trait.QUICK) p.training = Math.max(2, p.training * 2 / 3);
        if (to.military()
                && (civic.unlocked.contains(Civic.Upgrade.DRILL)
                        || civic.ready(Civic.Service.YARD, clock)))
            p.training = Math.max(2, p.training * 2 / 3);
        if (to == Job.FREE) p.training = 0;

        p.activity = "";
        log(p.name + " · новая профессия — " + to.title + ".");
        return "";
    }

    public String upgradeIssue(Building p) {
        if (p == null || p.pending()) return "Здание уже в очереди";
        if (founding()) return "Сначала разметь ратушу";
        if (traditional && p.kind.modern()) return "Современные здания отключены";
        if (civic.blocked(p.kind, clock)) return "Сначала устрой хижину строителя";
        if (p.legacy && p.kind == HOME) {
            for (var neighbor : plots)
                if (neighbor != p && neighbor.overlaps(p))
                    return "Для дома нужно " + p.kind.size() + " · рядом участок №" + neighbor.id;
            for (int x = p.origin.x() - p.rx(); x <= p.origin.x() + p.rx(); x++)
                for (int z = p.origin.z() - p.rz(); z <= p.origin.z() + p.rz(); z++)
                    if (civic.roadAt(x, z)) return "На месте расширения проходит дорога";
        }
        if (p.integrity == 100 && !p.legacy) {
            if (p.tier == 5) return "Высший уровень";
            if (civic.enabled && p.kind == HOME && civic.homeChart(p.tier + 1) == 0)
                return "Изучи чертёж дома " + Tech.ROMAN[p.tier + 1] + " в библиотеке";
            if (era() <= p.tier) return "Требуется эпоха " + Tech.ROMAN[p.tier + 1];
            if (p.kind != HALL && hall().tier <= p.tier)
                return "Требуется ратуша " + Tech.ROMAN[p.tier + 1];
        }
        Cargo cost = p.nextCost();
        return civic.enabled || stock.covers(cost) ? "" : "Не хватает · " + stock.shortage(cost);
    }

    public String buildIssue(Kind k) {
        if (k == null || k.enemy() || k == HALL) return "Недоступный чертёж";
        if (founding())
            return awaitingHall() ? "Разметь ратушу заново" : "Заверши строительство ратуши";
        if (traditional && k.modern()) return "Современные здания отключены";
        if (civic.blocked(k, clock)) return "Сначала построй хижину строителя";
        var service = Civic.Service.of(k);
        if (service != null && level(service.requires) == 0 && k != BUILDER)
            return "Сначала построй · " + service.requires.title;
        if (k == BUILDER && level(BUILDER) == 0 && plots.stream().anyMatch(b -> b.kind == BUILDER))
            return "Первая хижина уже в очереди";
        if (plots.size() >= rules.plots() && !(k == BUILDER && level(BUILDER) == 0))
            return "Достигнут предел участков";
        if (k.era > era()) return "Нужна эпоха " + Tech.ROMAN[k.era];
        Cargo cost = Cargo.build(k, 1);
        return civic.enabled || stock.covers(cost) ? "" : "Не хватает · " + stock.shortage(cost);
    }

    public String schedule(Building b) {
        if (b == null || b.pending() || queue.contains(b.id)) return "Этот заказ уже в очереди";
        boolean fresh = b.tier == 0;
        if (fresh == plots.contains(b)) return "Участок больше недоступен";
        var why = fresh ? buildIssue(b.kind) : upgradeIssue(b);
        if (!why.isEmpty()) return why;
        var cost = civic.enabled ? new Cargo() : b.nextCost();
        if (!civic.enabled && !stock.spend(cost)) return "На складе мало ресурсов";
        if (fresh) {
            b.id = nextId++;
            plots.add(b);
        }
        b.start(cost);
        if (civic.enabled) {
            b.delivery = Operations.DeliveryStage.WAITING;
            b.issue = "Заявка на материалы";
        }
        queue.add(b.id);
        log(
                (b.repairing ? "Ремонт · " : "Заказ · ")
                        + b.kind.title
                        + (civic.enabled
                                ? " · смета в разделе «Постройки»"
                                : " · " + cost.label()));
        return "";
    }

    public Building current() {
        return queue.isEmpty() ? null : plot(queue.getFirst());
    }

    public void completed(Building b) {
        boolean repair = b.repairing;
        b.complete();
        queue.remove((Integer) b.id);
        if (b.kind == HOME || b.kind == HALL || b.kind.pasture()) houseResidents();
        if (b.kind == HALL && b.tier == 1)
            for (var p : people) if (p.job == Job.BUILDER) workplace(p);
        if (civic.enabled) civic.refreshServices(this);
        tell((repair ? "Восстановлено · " : "Завершено · ") + b.caption());
    }

    public String researchIssue(Tech project) {
        if (tech.contains(project)) return "Изучено";
        if (studying != null) return "Сначала заверши текущее исследование";
        if (project.era > era()) return "Нужна эпоха " + Tech.ROMAN[project.era];
        if (civic.enabled
                && (project == Tech.SMALL_ARMS || project == Tech.ARMOR || project == Tech.FLIGHT)
                && !civic.ready(Civic.Service.STAFF, clock))
            return "Устрой военный штаб в разделе «Город»";
        if (level(LAB) == 0) return "Нужен научный центр";
        if (level(project.needs(this)) == 0)
            return "Сначала построй · " + project.needs(this).title;
        if (count(Job.SCIENTIST) == 0) return "Назначь учёного";
        return "";
    }

    public String startStudy(Tech project) {
        String issue = researchIssue(project);
        if (!issue.isEmpty()) return issue;
        studying = project;
        research = 0;
        log("Начато исследование · " + project.title(this));
        return "";
    }

    public String vehicleIssue(Vehicle.Model model) {
        if (traditional) return "Техника в этом мире отключена";
        Building b = best(model.factory);
        if (b == null) return "Требуется · " + model.factory.title;
        if (!powered) return "Электростанция не работает";
        if (count(Job.ENGINEER) == 0) return "Назначь инженера";
        if (fleet.stream().filter(v -> !v.enemy).count() >= rules.vehicles())
            return "Предел парка · " + rules.vehicles();
        if (fleet.stream().anyMatch(v -> !v.enemy && v.remaining > 0 && v.model == model))
            return "Цех занят";
        if (civic.operations.lendable(this, FUEL) < model.cost.get(FUEL)
                && stock.covers(model.cost)) return "Для сборки нужно топливо сверх резерва";
        return stock.covers(model.cost) ? "" : "Не хватает · " + stock.shortage(model.cost);
    }

    public String commission(Vehicle.Model model) {
        var why = vehicleIssue(model);
        if (!why.isEmpty()) return why;
        var b = best(model.factory);
        if (!stock.spend(model.cost)) return "На складе мало ресурсов";
        var v =
                new Vehicle(
                        nextId++,
                        model,
                        model == Vehicle.Model.HELI
                                ? b.origin.plus(0, 1, 0)
                                : b.origin.local(b.turn, 0, 0, b.kind.depth() + 3),
                        false);
        v.factoryId = b.id;
        fleet.add(v);
        log("На сборке · " + model.title);
        return "";
    }

    public String service(Vehicle v) {
        if (traditional || v == null || v.enemy || v.remaining > 0 || v.deployed)
            return "Машина недоступна";
        if (count(Job.ENGINEER) < 1) return "Нужен инженер";
        if (v.pos.distance(hall().origin) > radius()) return "Верни технику в город";
        int units = Math.min(civic.operations.lendable(this, FUEL), (100 - v.fuel + 4) / 5);
        int ammo = Math.min(stock.get(AMMO), 24 - v.ammo);
        int parts = Math.min(stock.get(STEEL), (int) Math.ceil((v.model.hp - v.hp) / 10.0));
        if (units + ammo + parts == 0) return "Машина готова или склад пуст";
        stock.add(FUEL, -units).add(AMMO, -ammo).add(STEEL, -parts);
        v.fuel = Math.min(100, v.fuel + units * 5);
        v.ammo += ammo;
        v.hp = Math.min(v.model.hp, v.hp + parts * 10);
        log(
                v.model.title
                        + " · топливо +"
                        + units * 5
                        + ", снаряды +"
                        + ammo
                        + ", запчасти "
                        + parts
                        + ".");
        return "";
    }

    public String recruit() {
        if (people.size() >= rules.residents()) return "Предел населения · " + rules.residents();
        if (people.size() >= capacity()) return "Построй жилой дом";
        boolean emergency = people.size() < 3;
        if (!emergency && !stock.spend(new Cargo().add(BREAD, 8).add(COIN, 5)))
            return "Нужно 8 хлеба и 5 монет";
        arrive(Job.FREE);
        migrants = 0;
        return "";
    }

    public int buyPrice() {
        return level(MARKET) >= 4 ? 7 : 8;
    }

    public int sellPrice() {
        return 5 + Math.max(0, level(MARKET) - 1) / 2;
    }

    public String trade(Good good, boolean buy) {
        if (level(MARKET) == 0) return "Нужен рынок";
        if (good != BREAD && good != WOOD && good != STONE && good != COAL)
            return "Этот товар недоступен";
        if (buy) {
            if (space(good) < 10) return "Нет места на складе";
            if (!stock.spend(new Cargo().add(COIN, buyPrice())))
                return "Нужно монет · " + buyPrice();
            stock.add(good, 10);
        } else {
            if (space(COIN) < sellPrice()) return "В казне нет свободной ячейки";
            if (civic.operations.lendable(this, good) < 10
                    || !stock.spend(new Cargo().add(good, 10)))
                return "На продажу нужно 10 ед. сверх запаса";
            stock.add(COIN, sellPrice());
            campaign.sold += 10;
        }
        log((buy ? "Покупка · " : "Продажа · ") + good.title + " ×10");
        return "";
    }

    public int rate() {
        if (count(Job.BUILDER) == 0) return 0;
        int n = Math.min(5, count(Job.BUILDER));
        return policy == Policy.SHIFTS ? n + 1 : influence < 30 ? 1 : n;
    }

    double workRate() {
        if (!civic.enabled) return rate();
        double result = 0;
        for (var p : people)
            if (p.job == Job.BUILDER && p.ready() && !p.underPressure()) result += p.buildPace();
        if (result == 0) return 0;
        if (policy == Policy.SHIFTS) result += .65;
        if (civic.wet) result *= .82;
        return Math.min(6, result);
    }

    public boolean sleeping() {
        return night && (civic.enabled || policy != Policy.SHIFTS);
    }

    public String next() {
        return Guidance.next(this).text();
    }
}
