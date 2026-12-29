package dev.tork.dominion;

import java.util.EnumMap;

public enum Stats {
    STRENGTH("Сила"),
    AGILITY("Ловкость"),
    STAMINA("Выносливость"),
    AWARENESS("Внимание"),
    INTELLECT("Интеллект"),
    COMPOSURE("Самообладание");

    public final String title;

    Stats(String title) {
        this.title = title;
    }

    public static Stats[] forJob(Job job) {
        return switch (job) {
            case FISHER, POULTRY -> pair(AGILITY, AWARENESS);
            case SHEPHERD, RABBIT_KEEPER -> pair(AWARENESS, STAMINA);
            case COWHERD, SWINEHERD -> pair(STRENGTH, STAMINA);
            case ARCHER -> pair(AWARENESS, COMPOSURE);
            case BUILDER -> pair(STRENGTH, AGILITY);
            case LOGGER, MINER -> pair(STRENGTH, STAMINA);
            case COOK, FREE, FARMER, PORTER -> pair(STAMINA, AWARENESS);
            case SCIENTIST -> pair(INTELLECT, AWARENESS);
            case SMITH, ENGINEER, DOCTOR -> pair(INTELLECT, AGILITY);
            case TRADER, SCOUT, WATCH -> pair(AWARENESS, COMPOSURE);
            case GUARD, TANKER, PILOT -> pair(COMPOSURE, AGILITY);
        };
    }

    private static String percent(double multiplier) {
        long tenths = Math.round(multiplier * 1000);
        return (tenths / 10) + (tenths % 10 == 0 ? "" : "," + (tenths % 10)) + "%";
    }

    public static String output(Person p, Job job) {
        if (job == Job.FREE) return "Для любой профессии подходят даже нулевые значения.";
        return switch (job) {
            case BUILDER -> "Темп стройки и земляных работ · " + percent(p.buildPace());
            case LOGGER -> "Скорость рубки · " + percent(p.harvestPace(job));
            case FARMER -> "Скорость сбора урожая · " + percent(p.harvestPace(job));
            case MINER -> "Скорость проходки · " + percent(p.harvestPace(job));
            case FISHER -> "Темп рыбалки · " + percent(p.harvestPace(job));
            case SHEPHERD, COWHERD, SWINEHERD, POULTRY, RABBIT_KEEPER ->
                    "Темп ухода · " + percent(p.harvestPace(job));
            default -> "Ходьба по маршруту · +" + percent(p.routePace(job) - 1);
        };
    }

    public static String guide(Person p, Job job, boolean traditional) {
        if (job == Job.FREE)
            return "Профессия не выбрана. Наведи на работу, чтобы сравнить её показатели."
                    + " Ограничений по характеристикам нет.";
        var keys = forJob(job);
        String effect =
                switch (job) {
                    case BUILDER ->
                            "Каждое очко добавляет 4,5% базового темпа. Бонус формы уже в"
                                + " показателях. Инструмент и погода учитываются отдельно.";
                    case FISHER ->
                            "Каждое очко добавляет 3,6% базового темпа ловли. Уровень хижины"
                                + " расширяет поиск берега.";
                    case SHEPHERD, COWHERD, SWINEHERD, POULTRY, RABBIT_KEEPER ->
                            "Каждое очко добавляет 3,6% базового темпа ухода за животными. Уровень"
                                + " здания повышает предел стада.";
                    case MINER, LOGGER, FARMER ->
                            "Каждое очко добавляет 3,6% базового темпа. В расчёт входит опыт по"
                                + " этой профессии. Инструмент, прочность блока, одежда и погода"
                                + " меняют время работы.";
                    case ARCHER ->
                            "Выше темп стрельбы из башни и скорость ходьбы. Выдай лук или арбалет и"
                                + " стрелы.";
                    case WATCH ->
                            "Больше урон в ближнем бою и скорость ходьбы. Выдай оружие, щит и"
                                + " броню.";
                    default -> "Каждое очко даёт +0,5% к скорости ходьбы по маршруту, до +10%.";
                };
        if (job == Job.ENGINEER && !traditional)
            effect +=
                    " Топливо за цикл НПЗ: "
                            + (p.fuelBonus() >= 0 ? "+" : "")
                            + p.fuelBonus()
                            + " ед. Пороги по сумме очков: 7, 14 и 20.";
        return job.title
                + " · "
                + keys[0].title
                + " "
                + p.stat(keys[0])
                + " + "
                + keys[1].title
                + " "
                + p.stat(keys[1])
                + "\n"
                + output(p, job)
                + "\n"
                + effect
                + " Обе характеристики равноценны. Минимума нет.";
    }

    public String explain(Person p, boolean traditional) {
        var names = new java.util.StringJoiner(", ");
        boolean relevant = false;
        for (var j : Job.values()) {
            if (j == Job.FREE || traditional && j.post.modern()) continue;
            var pair = forJob(j);
            if (pair[0] == this || pair[1] == this) {
                names.add(j.title);
                if (j == p.job) relevant = true;
            }
        }
        int bonus = p.stat(this) - p.baseStat(this);
        String score = p.baseStat(this) + "/10" + (bonus > 0 ? "  +" + bonus + " от формы" : "");
        String text = title + " · " + score + "\n" + names + ".";
        if (this == STAMINA) text += " При 8 и выше расход сил за цикл снижается на 1.";
        if (relevant) text += "\n" + guide(p, p.job, traditional);
        return text;
    }

    private static Stats[] pair(Stats a, Stats b) {
        return new Stats[] {a, b};
    }

    static EnumMap<Stats, Integer> generate(int id, int look) {
        var result = new EnumMap<Stats, Integer>(Stats.class);
        var random = new java.util.Random(id * 0x78581L + (look + 1L) * 0x4bd23L);
        for (var stat : values()) result.put(stat, random.nextInt(11));
        return result;
    }
}
