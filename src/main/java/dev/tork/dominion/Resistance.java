package dev.tork.dominion;

public enum Resistance {
    PEACEFUL("Мирная", 1, 1, 1, 2, 1, -1),
    RELAXED("Щадящая", .72, .60, 1.9, 5, 3, -2),
    EASY("Лёгкая", .85, .80, 1.5, 4, 3, -1),
    NORMAL("Обычная", 1, 1, 1, 1, 1, 0),
    HARD("Сложная", 1.15, 1.2, .75, 4, 5, 1),
    BRUTAL("Суровая", 1.35, 1.45, .60, 3, 5, 2),
    NIGHTMARE("Кошмарная", 1.55, 1.65, .45, 1, 2, 4);

    public final String title;
    public final double health, damage, interval;
    final int growthBase, growthValue, sizeModifier;

    Resistance(
            String title,
            double health,
            double damage,
            double interval,
            int growthBase,
            int growthValue,
            int sizeModifier) {
        this.title = title;
        this.health = health;
        this.damage = damage;
        this.interval = interval;
        this.growthBase = growthBase;
        this.growthValue = growthValue;
        this.sizeModifier = sizeModifier;
    }

    int delay(int seconds) {
        return (int) Math.round(interval * seconds);
    }

    int groupSize(Colony c, boolean bandits) {
        int base =
                bandits
                        ? 2
                                + (!c.rivalEnabled
                                        ? Math.min(5, Math.max(0, c.conflict.waveNumber - 1) / 2)
                                        : 0)
                        : 1 + c.conflict.stage;
        return Math.clamp(base + sizeModifier + Math.min(2, c.members.size() - 1), 1, 14);
    }
}
