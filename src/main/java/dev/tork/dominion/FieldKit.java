package dev.tork.dominion;

import static dev.tork.dominion.Kind.BARRACKS;

import java.util.List;

/** Combat profile derived from issued gear. The saved stacks live in Loadout, never here. */
public record FieldKit(Weapon weapon, Suit suit, Finish finish, int level) {
    public enum Weapon {
        AUTO("Резерв", 1, 0, 0, ""),
        SABRE(
                "Дуэлянт",
                1,
                2.38,
                20,
                "Короткий клинок и баклер. Быстрые удары и контратака после блока."),
        BRANDSWORD(
                "Латник",
                1,
                2.64,
                30,
                "Палаш и ростовой щит. Защищает от ударов спереди в широком секторе."),
        PIKE(
                "Копейщик",
                1,
                3.90,
                30,
                "Длинный выпад с дистанции около 3 блоков. Вплотную урон ниже."),
        BOW("Лучник", 2, 15, 30, "Частые выстрелы из изогнутого лука на 15 блоков."),
        AXE("Секироносец", 2, 2.76, 35, "Двуручная секира. Бонус к урону растёт с бронёй цели."),
        MAUL("Молотобоец", 3, 2.55, 40, "Боевой молот. Сильнее отбрасывает противника."),
        CROSSBOW(
                "Арбалетчик",
                3,
                18,
                45,
                "Тяжёлый арбалет. Мощный выстрел до 18 блоков, долгая перезарядка."),
        GUN("Стрелок", 3, 18, 30, "Карабин «Искра» расходует выданные стрелку патроны."),
        EMPTY("Без оружия", 0, 0, 0, "");
        public final String title, hint;
        public final int min, delay;
        public final double reach;

        Weapon(String title, int min, double reach, int delay, String hint) {
            this.title = title;
            this.min = min;
            this.reach = reach;
            this.delay = delay;
            this.hint = hint;
        }

        /** Approach close enough for the visible weapon to reach the near surface of the target. */
        public double contact(float targetWidth) {
            double blade =
                    switch (this) {
                        case SABRE -> 1.54;
                        case BRANDSWORD -> 1.84;
                        case PIKE -> 2.72;
                        case AXE -> 1.32;
                        case MAUL -> 1.23;
                        default -> reach;
                    };
            return Math.min(reach, blade + Math.max(0, targetWidth) * .5);
        }

        public boolean ranged() {
            return this == BOW || this == CROSSBOW;
        }

        public boolean shield() {
            return this == SABRE || this == BRANDSWORD;
        }
    }

    public enum Suit {
        MEDIUM("Средняя", 1, 0, "Стандартный комплект Minecraft. Обычная скорость."),
        LIGHT("Лёгкая", 1, 0, "Скорость +12%. Меньше защиты. Баклер выдай отдельно."),
        HEAVY(
                "Тяжёлая",
                2,
                0,
                "Скорость −12%. Сопротивление отбрасыванию +35%. Ростовой щит выдай отдельно."),
        ARCHER(
                "Стрелковая",
                2,
                0,
                "Для лука и арбалета. Разброс −35%, пауза между выстрелами короче на 5 тиков."),
        MINER("Проходчик", 1, 12, "Сила и выносливость шахтёра."),
        LOGGER("Лесник", 1, 10, "Сила и выносливость лесоруба."),
        BUILDER("Мастер", 1, 8, "Сила и ловкость строителя."),
        PLAIN("Повседневная", 0, 0, ""),
        FISHER("Рыбак", 1, 1, "Ловкость и внимание рыбака."),
        SHEPHERD("Пастух", 1, 1, "Внимание и выносливость пастуха."),
        COWHERD("Скотник", 1, 1, "Сила и выносливость скотника."),
        SWINEHERD("Свиновод", 1, 1, "Сила и выносливость свиновода."),
        POULTRY("Птицевод", 1, 1, "Ловкость и внимание птицевода."),
        RABBIT_KEEPER("Кроликовод", 1, 1, "Внимание и выносливость кроликовода."),
        FARMER("Фермер", 1, 1, "Выносливость и внимание фермера.");
        public final String title, hint;
        public final int min, work;

        Suit(String title, int min, int work, String hint) {
            this.title = title;
            this.min = min;
            this.work = work;
            this.hint = hint;
        }

        public static Suit uniform(Job job) {
            return switch (job) {
                case MINER,
                        LOGGER,
                        BUILDER,
                        FISHER,
                        SHEPHERD,
                        COWHERD,
                        SWINEHERD,
                        POULTRY,
                        RABBIT_KEEPER,
                        FARMER,
                        ARCHER ->
                        valueOf(job.name());
                default -> PLAIN;
            };
        }

        public Job job() {
            return work > 0 || this == ARCHER ? Job.valueOf(name()) : null;
        }
    }

    public enum Finish {
        AUTO("Авто", 1, 0, ""),
        LEATHER("Кожа", 1, 7, "leather"),
        COPPER("Медь", 2, 10, "copper"),
        IRON("Железо", 3, 15, "iron"),
        GOLD("Золото", 3, 11, "golden"),
        DIAMOND("Алмаз", 4, 20, "diamond"),
        NETHERITE("Незерит", 5, 20, "netherite");
        public final String title, key;
        public final int min, defense;

        Finish(String title, int min, int defense, String key) {
            this.title = title;
            this.min = min;
            this.defense = defense;
            this.key = key;
        }

        public static Finish best(int level) {
            return switch (level) {
                case 5 -> NETHERITE;
                case 4 -> DIAMOND;
                case 3 -> IRON;
                case 2 -> COPPER;
                default -> LEATHER;
            };
        }
    }

    public static final List<Weapon> WEAPONS =
            List.of(
                    Weapon.AUTO,
                    Weapon.SABRE,
                    Weapon.BRANDSWORD,
                    Weapon.PIKE,
                    Weapon.BOW,
                    Weapon.AXE,
                    Weapon.MAUL,
                    Weapon.CROSSBOW);
    public static final List<Finish> FINISHES = List.of(Finish.values());
    public static final List<String> METALS =
            List.of("wooden", "stone", "copper", "iron", "diamond");
    public static final FieldKit CIVIL = new FieldKit(Weapon.EMPTY, Suit.PLAIN, Finish.AUTO, 1);

    public static int post(Colony c, Person p) {
        var b = c.plot(p.workplace);
        Kind post = p.job == Job.ARCHER || p.job == Job.WATCH ? p.job.post : BARRACKS;
        return b != null && b.kind == post && b.active() ? b.tier : c.level(post);
    }

    public static FieldKit of(Colony town, Person person) {
        return person.gear.profile(town, person);
    }

    static FieldKit enemy(Colony city, Conflict.Raider r) {
        int lv = Math.clamp(r.grade, 1, 5);
        // Keep early raiders lightly equipped, and alternate the old archer slot with crossbows
        // later.
        boolean gun = !city.traditional && lv >= 3;
        Weapon w =
                gun
                        ? Weapon.GUN
                        : lv >= 2 && r.id % 2 == 0
                                ? (lv >= 3 && r.id % 4 == 0 ? Weapon.CROSSBOW : Weapon.BOW)
                                : switch (Math.floorMod(r.id, 8)) {
                                    case 3 -> Weapon.PIKE;
                                    case 5 -> lv >= 2 ? Weapon.AXE : Weapon.SABRE;
                                    case 7 -> lv >= 3 ? Weapon.MAUL : Weapon.SABRE;
                                    default -> lv >= 3 ? Weapon.BRANDSWORD : Weapon.SABRE;
                                };
        var s =
                w.ranged()
                        ? Suit.ARCHER
                        : !gun && lv >= 3 && r.id % 4 == 1 ? Suit.HEAVY : Suit.LIGHT;
        return new FieldKit(w, s, Finish.best(Math.max(1, lv - 1)), lv);
    }

    public boolean rifle() {
        return weapon == Weapon.GUN;
    }

    public int delay() {
        return weapon.delay - (suit == Suit.ARCHER && weapon.ranged() ? 5 : 0);
    }

    public float dispersion() {
        return (weapon == Weapon.CROSSBOW ? 2.45f : 3.4f) * (suit == Suit.ARCHER ? .65f : 1f);
    }

    public double speed() {
        double factor = suit == Suit.HEAVY ? .88 : suit == Suit.LIGHT ? 1.12 : 1;
        return factor + (finish == Finish.GOLD && suit != Suit.MEDIUM ? .04 : 0);
    }

    public double resistance() {
        if (suit == Suit.MEDIUM) return 0; // the equipped pieces supply their own attributes
        return (suit == Suit.HEAVY ? .35 : 0) + (finish == Finish.NETHERITE ? .24 : 0);
    }

    public double armor() {
        return switch (suit) {
            case HEAVY -> finish.defense + 3;
            case ARCHER -> Math.max(3, finish.defense - 4);
            case LIGHT -> Math.max(3, finish.defense - 3);
            default -> 0;
        };
    }

    public double toughness() {
        if (suit == Suit.MEDIUM || finish == Finish.AUTO) return 0;
        return (suit == Suit.HEAVY ? 3 : 0)
                + (finish == Finish.NETHERITE ? 8 : finish == Finish.DIAMOND ? 5 : 0);
    }

    public float melee(float amount, double distance, int armor) {
        return switch (weapon) {
            case SABRE -> amount * .90f;
            case BRANDSWORD -> amount * 1.22f;
            case PIKE -> amount * (distance < 1.6 ? .7f : 1.04f);
            case AXE -> amount * 1.18f + bonus(armor);
            case MAUL -> amount * 1.42f;
            default -> amount;
        };
    }

    static float bonus(int armor) {
        return Math.clamp(armor * .16f, 0f, 3.2f);
    }

    public int visual(int accent) {
        return weapon.ordinal()
                | suit.ordinal() << 4
                | finish.ordinal() << 8
                | level << 12
                | (accent & 15) << 16;
    }

    private static final Suit[] ALL_SUITS = Suit.values();
    private static final Weapon[] ALL_WEAPONS = Weapon.values();

    public static FieldKit fromVisual(int code) {
        int w = code & 15, s = (code >>> 4) & 15, f = (code >>> 8) & 15, lv = (code >>> 12) & 15;
        if (w >= ALL_WEAPONS.length
                || s >= ALL_SUITS.length
                || f >= FINISHES.size()
                || lv < 1
                || lv > 5) return CIVIL;
        return new FieldKit(ALL_WEAPONS[w], ALL_SUITS[s], FINISHES.get(f), lv);
    }
}
