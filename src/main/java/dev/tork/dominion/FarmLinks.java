package dev.tork.dominion;

import java.util.ArrayList;
import java.util.List;

/** A separate field never owns a job. Only its farmhouse assigns people and holds their tools. */
public final class FarmLinks {
    private FarmLinks() {}

    public static int capacity(Building home) {
        return home == null || home.kind != Kind.FARM ? 0 : Math.clamp(home.tier - 1, 0, 4);
    }

    public static int count(Colony c, Building home) {
        int n = 0;
        for (var b : c.plots) if (b.kind == Kind.FIELD && b.farmhouse == home.id) n++;
        return n;
    }

    public static String issue(Colony c, Building home, Building field, boolean attach) {
        if (home == null
                || field == null
                || home.kind != Kind.FARM
                || field.kind != Kind.FIELD
                || c.plot(home.id) != home
                || c.plot(field.id) != field) return "Такой пары участков нет";
        if (!attach) return field.farmhouse == home.id ? "" : "Поле уже отвязано";
        if (field.farmhouse == home.id) return "Поле уже привязано";
        if (field.farmhouse != 0) return "Занято домом №" + field.farmhouse;
        if (home.pending() || field.pending()) return "Дождись конца стройки";
        if (!home.active() || !field.active()) return "Нужен ремонт";
        if (capacity(home) == 0) return "Нужен дом II уровня";
        if (count(c, home) >= capacity(home)) return "Все места заняты";
        return "";
    }

    static String change(Colony c, int houseId, int fieldId, boolean attach) {
        var home = c.plot(houseId);
        var field = c.plot(fieldId);
        String error = issue(c, home, field, attach);
        if (!error.isEmpty()) return error;
        field.farmhouse = attach ? houseId : 0;
        if (!attach && home.harvestSite == fieldId) {
            home.harvestSite = 0;
            home.harvestBatch = 0;
        }
        for (var p : c.people)
            if (p.job == Job.FARMER && p.workplace == houseId) p.blockedUntil = 0;
        c.log(
                "Ферма №"
                        + field.id
                        + (attach ? " привязана к дому №" : " отвязана от дома №")
                        + home.id);
        return "";
    }

    /** Include the native garden even on a level I house. Work is suspended during repairs. */
    static List<Building> gardens(Colony c, Building home) {
        var result = new ArrayList<Building>();
        if (home == null || home.kind != Kind.FARM || !home.active() || home.pending())
            return result;
        result.add(home);
        for (var b : c.plots)
            if (b.kind == Kind.FIELD
                    && b.farmhouse == home.id
                    && b.active()
                    && !b.pending()
                    && result.size() <= capacity(home)) result.add(b);
        return result;
    }

    static boolean contains(Colony c, Building home, Point q) {
        for (var b : gardens(c, home))
            if (q.y() == b.origin.y() + 1
                    && Math.abs(q.x() - b.origin.x()) <= 3
                    && Math.abs(q.z() - b.origin.z()) <= 3) return true;
        return false;
    }

    /** Work in short batches so a fast-growing bed cannot starve the other linked fields. */
    static void harvested(Colony c, Building home, Point q) {
        var gardens = gardens(c, home);
        for (int i = 0; i < gardens.size(); i++) {
            var b = gardens.get(i);
            if (!b.contains(q.x(), q.z()) && !Worksites.inside(b, q)) continue;
            if (home.harvestSite != b.id) {
                home.harvestSite = b.id;
                home.harvestBatch = 0;
            }
            if (++home.harvestBatch >= (Worksites.inside(b, q) ? 10 : 5)) {
                b.nativeFirst = Worksites.inside(b, q);
                home.harvestSite = gardens.get((i + 1) % gardens.size()).id;
                home.harvestBatch = 0;
            }
            return;
        }
    }
}
