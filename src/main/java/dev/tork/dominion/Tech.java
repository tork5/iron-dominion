package dev.tork.dominion;

import static dev.tork.dominion.Kind.*;

/** Projects are independent choices. Era gates are milestones, never a timer. */
public enum Tech {
    MASONRY(
            "Каменное дело",
            80,
            1,
            MINE,
            "II эпоха. Открывает кузницу, ратушу II и стальную броню."),
    AGRICULTURE("Селекция", 65, 1, FARM, "Урожайность ферм возрастает на 50 процентов."),
    MEDICINE(
            "Полевой госпиталь",
            90,
            1,
            CLINIC,
            "Врачи лечат быстрее. Риск гибели в вылазке снижается."),
    INDUSTRY(
            "Промышленность",
            155,
            2,
            SMITH,
            "III эпоха. Открывает электростанцию, оружейный завод и нефтепромысел."),
    POWER_GRID("Энергетика", 110, 3, POWER, "Двойная эффективность угля в генераторе."),
    SMALL_ARMS(
            "Стрелковое дело",
            130,
            3,
            ARMORY,
            "Открывает карабины. Бойцу из казарм III выдай карабин и патроны лично."),
    RECON("Связь", 95, 2, TOWER, "Лучшая разведка и раннее предупреждение о набегах."),
    ARMOR("Бронетехника", 240, 3, REFINERY, "IV эпоха. Танковый завод, подготовка экипажей."),
    FLIGHT("Авиация", 360, 4, GARAGE, "V эпоха. Вертолёты, пилоты и радиолокация."),
    AUTOMATION(
            "Автоматизация",
            450,
            5,
            POWER,
            "VI эпоха. Автоматическое снабжение и удвоенный выпуск стали.");
    public final String title, hint;
    public final int points, era;
    public final Kind needs;

    Tech(String title, int points, int era, Kind needs, String hint) {
        this.title = title;
        this.points = points;
        this.era = era;
        this.needs = needs;
        this.hint = hint;
    }

    public Kind needs(Colony c) {
        if (!c.traditional) return needs;
        return switch (this) {
            case POWER_GRID, INDUSTRY -> SMITH;
            case SMALL_ARMS, ARMOR -> BARRACKS;
            case FLIGHT -> TOWER;
            case AUTOMATION -> LIBRARY;
            default -> needs;
        };
    }

    public String title(Colony c) {
        if (!c.traditional) return title;
        return switch (this) {
            case INDUSTRY -> "Гильдии ремесленников";
            case POWER_GRID -> "Угольные горны";
            case SMALL_ARMS -> "Лучное дело";
            case ARMOR -> "Кольчужное плетение";
            case FLIGHT -> "Пограничная стража";
            case AUTOMATION -> "Высшая школа ремёсел";
            default -> title;
        };
    }

    public String hint(Colony c) {
        if (!c.traditional) return hint;
        return switch (this) {
            case INDUSTRY -> "III эпоха. Развивай гражданские здания и ремёсла.";
            case POWER_GRID -> "Чётные плавки в кузнице не расходуют уголь.";
            case SMALL_ARMS -> "Лучники бьют на 20% сильнее.";
            case ARMOR -> "IV эпоха. Бойцы получают ещё две единицы защиты.";
            case FLIGHT -> "V эпоха. Дозор сообщает об атаке за три минуты.";
            case AUTOMATION -> "VI эпоха. Мастера удваивают выпуск стали.";
            default -> hint;
        };
    }

    public static String era(Colony c, int i) {
        return c.traditional
                ? new String[] {
                            "",
                            "Поселение",
                            "Крепость",
                            "Гильдии",
                            "Цитадель",
                            "Княжество",
                            "Держава"
                        }
                        [i]
                : ERAS[i];
    }

    public static final String[] ERAS = {
        "", "Поселение", "Крепость", "Индустриализация", "Механизация", "Современность", "Держава"
    };
    public static final String[] ROMAN = {"–", "I", "II", "III", "IV", "V", "VI"};
}
