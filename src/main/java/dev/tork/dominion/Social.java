package dev.tork.dominion;

import java.util.*;

final class Social {
    private Social() {}

    static void second(Colony c) {
        if (c.people.size() < 2) return;
        for (int i = 0; i < c.people.size(); i++) {
            Person p = c.people.get(i);
            if (!p.ready()) continue;
            if (c.conflict.active() && p.temper() == Person.Temper.TIMID && !p.job.military()) {
                p.fear = Math.min(100, p.fear + 22);
                continue;
            }
            p.fear = Math.max(0, p.fear - 14);
            Person q = c.people.get(Math.floorMod(i + 1 + c.clock / 48, c.people.size()));
            if (p == q || !q.ready() || p.id > q.id || p.pos.distance(q.pos) > 12) continue;
            if (p.home == q.home && p.home != 0 || p.job == q.job) {
                boolean strain =
                        p.missedMeals + q.missedMeals > 0
                                || p.energy + q.energy < 80
                                || c.policy == Colony.Policy.SHIFTS
                                        && p.temper() == Person.Temper.FIERY;
                int dx = strain ? -14 : p.temper() == Person.Temper.SOCIAL ? 7 : 4;
                int value = Math.clamp(p.bond.getOrDefault(q.id, 0) + dx, -100, 100);
                p.relate(q, value);
                q.relate(p, value);
                if (value <= -52
                        && p.lastFight + 180 < c.clock
                        && q.lastFight + 180 < c.clock
                        && (p.temper() == Person.Temper.FIERY
                                || q.temper() == Person.Temper.FIERY)) {
                    p.lastFight = q.lastFight = c.clock;
                    p.rest = q.rest = 12;
                    p.energy = Math.max(0, p.energy - 10);
                    q.energy = Math.max(0, q.energy - 10);
                    p.fightPartner = q.id;
                    q.fightPartner = p.id;
                    p.remember(c.clock, q.id, "Поссорился с " + q.name, -2);
                    q.remember(c.clock, p.id, "Поссорился с " + p.name, -2);
                    c.log("Ссора · " + p.name + " и " + q.name);
                } else if (value >= 70 && p.attachment == 0 && q.attachment == 0) {
                    p.attachment = q.id;
                    q.attachment = p.id;
                    p.remember(c.clock, q.id, "Сблизился с " + q.name, 2);
                    q.remember(c.clock, p.id, "Сблизился с " + p.name, 2);
                    c.log("Сблизились · " + p.name + " и " + q.name);
                }
            }
        }
    }
}
