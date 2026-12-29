package dev.tork.dominion;

import net.minecraft.server.level.ServerLevel;

final class EnemyConvoy {
    private EnemyConvoy() {}

    static void start(ServerLevel w, Colony c) {
        var e = c.conflict;
        if (!c.civic.enabled
                || !c.rivalEnabled
                || c.campaign.settled()
                || e.fort == null
                || e.truce > 0
                || e.active()
                || c.clock < e.nextConvoy
                || e.units.stream().anyMatch(r -> r.courier)) return;
        var start = e.fort.door();
        Point goal = null;
        for (int i = 0; i < 4; i++) {
            int route = (e.route + i) & 3;
            var near = start.local(route, 0, 0, 24);
            var p = Construction.surface(w, near.x(), near.z());
            if (p != null
                    && Math.abs(p.y() - start.y()) <= 5
                    && w.isPositionEntityTicking(p.pos())
                    && p.distance(c.hall().origin) > c.radius() + 8) {
                goal = p;
                break;
            }
        }
        if (goal == null || !w.isPositionEntityTicking(start.pos())) {
            e.nextConvoy = c.clock + 25;
            return;
        }
        add(c, start, goal, true);
        int guards = Math.min(3, 1 + e.routeEscorts);
        int moved = 0;
        for (var unit : e.units) {
            if (moved >= guards) break;
            if (!unit.sentry || unit.bandit || unit.escort) continue;
            unit.sentry = false;
            unit.escort = true;
            unit.routeStart = start;
            unit.routeEnd = goal;
            moved++;
        }
        e.nextConvoy = c.clock + 225;
        if (c.count(Job.SCOUT) > 0 || c.level(Kind.RADAR) > 0) {
            e.scoutedConvoy = goal;
            c.tell("Донесение · обоз замечен у " + start.coords() + ". Маршрут отмечен на карте.");
        }
    }

    private static void add(Colony c, Point start, Point end, boolean goods) {
        var r = new Conflict.Raider();
        r.id = c.nextId++;
        r.pos = start;
        r.routeStart = start;
        r.routeEnd = end;
        r.grade = c.conflict.stage;
        r.courier = goods;
        r.hp = 16;
        c.conflict.units.add(r);
    }

    static void delivered(Colony c, Conflict.Raider r) {
        var e = c.conflict;
        if (!e.units.remove(r)) return;
        var main = c.capital().conflict;
        main.supply = Math.min(150, main.supply + 18);
        main.steel = Math.min(130, main.steel + 8);
        main.industry.ore = Math.min(120, main.industry.ore + 12);
        main.industry.fuel = Math.min(100, main.industry.fuel + 6);
        restore(c);
    }

    static void defeated(Colony c, Conflict.Raider r) {
        if (!c.conflict.units.remove(r)) return;
        if (c.conflict.nextConvoy < c.clock + 30) c.conflict.nextConvoy = c.clock + 30;
        c.stock.add(Good.ORE, 12).add(Good.COIN, 5);
        c.conflict.delay = Math.max(c.conflict.delay, 90);
        var main = c.capital().conflict;
        main.delay = Math.max(main.delay, 90);
        restore(c);
        c.conflict.react(c);
        c.tell("Обоз перехвачен · добыча 12 руды и 5 монет. Исследования соперника задержаны.");
    }

    static void restore(Colony c) {
        var e = c.conflict;
        e.scoutedConvoy = null;
        for (var guard : e.units)
            if (guard.escort) {
                guard.escort = false;
                guard.sentry = true;
                guard.routeStart = null;
                guard.routeEnd = null;
            }
    }
}
