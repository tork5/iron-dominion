package dev.tork.dominion;

import java.util.UUID;

/** Persistent hull state. The live entity is an in-world view of this particular vehicle. */
public final class Vehicle {
    public enum Model {
        TANK(
                "Танк «Бастион»",
                Kind.GARAGE,
                Job.TANKER,
                150,
                90,
                Cargo.supplies(10, 6, 36).add(Good.FUEL, 18).add(Good.AMMO, 12)),
        HELI(
                "Вертолёт «Стриж»",
                Kind.HELIPAD,
                Job.PILOT,
                95,
                120,
                Cargo.supplies(14, 0, 44).add(Good.FUEL, 24).add(Good.AMMO, 12));
        public final String title;
        public final Kind factory;
        public final Job crew;
        public final int hp, seconds;
        public final Cargo cost;

        Model(String title, Kind factory, Job crew, int hp, int sec, Cargo cost) {
            this.title = title;
            this.factory = factory;
            this.crew = crew;
            this.hp = hp;
            seconds = sec;
            this.cost = cost;
        }
    }

    public int id, remaining, driver, factoryId, ammo = 12, fuel = 100;
    public Model model;
    public float hp, yaw, turret;
    public Point pos;
    public boolean enemy, deployed;

    public boolean canEscort(Colony c) {
        Person seat = c.person(driver);
        return !c.traditional && !enemy
                && !deployed
                && remaining == 0
                && hp >= model.hp * .5f
                && fuel >= 18
                && ammo >= 4
                && seat != null
                && seat.ready()
                && seat.job == model.crew
                && pos.distance(c.hall().origin) <= c.radius();
    }

    public int escortBonus() {
        return model == Model.HELI ? 12 : 17;
    }

    public String callSign() {
        return "№" + id + "  " + (model == Model.HELI ? "Стриж" : "Бастион");
    }

    public transient UUID entity;

    public Vehicle() {}

    public Vehicle(int id, Model model, Point p, boolean enemy) {
        this.id = id;
        this.model = model;
        this.pos = p;
        this.enemy = enemy;
        hp = model.hp;
        if (!enemy) remaining = model.seconds;
    }

    public String status() {
        if (deployed) return "В походе";
        if (remaining > 0) return "Сборка · " + remaining + " с";
        if (hp <= 0) return "Уничтожен";
        if (fuel == 0) return "Нет топлива";
        if (ammo == 0) return "Нет снарядов";
        return driver == 0 ? "Нет экипажа" : "В строю";
    }
}
