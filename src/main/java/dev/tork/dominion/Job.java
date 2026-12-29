package dev.tork.dominion;

import static dev.tork.dominion.Kind.*;

public enum Job {
    BUILDER("Строитель", Kind.BUILDER, "Строит здания из очереди и восстанавливает повреждения."),
    LOGGER(
            "Лесоруб",
            MILL,
            "Рубит лес и сажает деревья по сетке. Дай топор, положи саженцы в бочку."),
    FARMER("Фермер", FARM, "Вспахивает участок, сеет и собирает урожай. Дай мотыгу и семена."),
    PORTER("Логист", STORE, "Переносит заказы между складом и стройками."),
    GUARD("Боец", BARRACKS, "Защищает колонию и участвует в походах."),
    MINER("Шахтёр", MINE, "Спускается из своей шахты, роет ярусы и боковые штреки. Нужна кирка."),
    SCIENTIST("Учёный", LAB, "Продвигает выбранное исследование в научном центре."),
    SMITH("Кузнец", Kind.SMITH, "Плавит сталь из руды и угля. Снабжает оружейный завод."),
    DOCTOR("Врач", CLINIC, "Ускоряет лечение в больнице и помогает раненым в бою."),
    TRADER("Торговец", MARKET, "Приносит доход за счёт торговли излишками."),
    SCOUT("Разведчик", BARRACKS, "Следит за соперником и повышает шанс успеха вылазки."),
    ENGINEER("Инженер", POWER, "Обслуживает заводы, выпускает топливо и собирает технику."),
    TANKER("Танкист", GARAGE, "Управляет танком. Подготовка в казармах."),
    PILOT("Пилот", HELIPAD, "Управляет вертолётом. Подготовка в казармах."),
    FREE(
            "Без профессии",
            HALL,
            "Назначь работу в открытом здании. Профессию можно сменить в любое время."),
    COOK(
            "Повар",
            CANTEEN,
            "Собирает очередь у стойки, выдаёт по одной порции и следит за запасами."),
    WATCH(
            "Дозорный",
            TOWER,
            "Дежурит у башни и предупреждает о приближении врагов. Выдай оружие и щит."),
    FISHER("Рыбак", FISHERY, "Ищет берег у хижины. Забрасывает удочку и относит улов в бочку."),
    SHEPHERD("Пастух", SHEEPFOLD, "Стрижёт взрослых овец ножницами и кормит их пшеницей."),
    COWHERD("Скотник", COWSHED, "Кормит коров пшеницей. Для молока нужны пустые вёдра в бочке."),
    SWINEHERD("Свиновод", PIGSTY, "Разводит свиней. Нужны кормовой совок и корнеплоды в бочке."),
    POULTRY("Птицевод", COOP, "Собирает яйца и разводит кур. Дай совок и семена."),
    RABBIT_KEEPER(
            "Кроликовод", RABBITRY, "Разводит кроликов. Дай совок, оставь морковь или одуванчики."),
    ARCHER(
            "Лучник",
            ARCHER_TOWER,
            "Дежурит наверху. Выдай лук или арбалет и стрелы. Кровать нужна в другом доме.");

    public int outfit() {
        if (post.rural()) return FARMER.ordinal();
        if (this == ARCHER) return SCOUT.ordinal();
        return this == FREE ? 16 : this == COOK ? 17 : this == WATCH ? GUARD.ordinal() : ordinal();
    }

    public final String title, hint;
    public final Kind post;

    Job(String title, Kind work, String hint) {
        this.title = title;
        post = work;
        this.hint = hint;
    }

    public boolean military() {
        return this == GUARD || this == SCOUT || this == WATCH || this == ARCHER || crew();
    }

    public boolean crew() {
        return this == TANKER || this == PILOT;
    }

    public boolean basic() {
        return this == BUILDER
                || this == LOGGER
                || this == FARMER
                || this == PORTER
                || this == MINER;
    }
}
