package dev.tork.dominion;

import java.util.*;

public final class Requests {
    private Requests() {}

    public enum Link {
        PERSON,
        SITE,
        PLAN
    }

    public record Errand(
            String id, String title, String note, Link link, int target, String item, int count) {}

    public static List<Errand> list(Colony c) {
        var list = new ArrayList<Errand>();
        if (c.awaitingHall()) {
            list.add(
                    new Errand(
                            "resite",
                            "Ратуша",
                            "Выбрать новое место",
                            Link.SITE,
                            c.hall().id,
                            "",
                            0));
            return list;
        }
        if (!c.founding() && c.plots.stream().noneMatch(b -> b.kind == Kind.BUILDER))
            list.add(
                    new Errand(
                            "start",
                            "Хижина строителя",
                            "Разметить первый участок",
                            Link.PLAN,
                            Kind.BUILDER.ordinal(),
                            "",
                            0));
        for (var b : c.plots) {
            final String site = b.kind.title + "  №" + b.id;
            if (b.pending() && b.detailed && b.remaining() > 0) {
                for (var entry : b.need.entrySet()) {
                    int n = entry.getValue() - b.supplied.getOrDefault(entry.getKey(), 0);
                    if (n > 0)
                        list.add(
                                new Errand(
                                        "b" + b.id + "." + entry.getKey(),
                                        site,
                                        "Нужно на стройку",
                                        Link.SITE,
                                        b.id,
                                        entry.getKey(),
                                        n));
                }
            }
            boolean starting = b.kind == Kind.HALL && c.founding();
            if (!starting && !b.active() && b.kind != Kind.BUILDER) continue;
            if (b.active() && !b.pending() && b.kind == Kind.MILL && b.zoneStart == null)
                list.add(
                        new Errand(
                                "z" + b.id, site, "Выделить рабочую зону", Link.SITE, b.id, "", 0));
            Job job =
                    switch (b.kind) {
                        case MILL -> Job.LOGGER;
                        case FISHERY, SHEEPFOLD, COWSHED, PIGSTY, COOP, RABBITRY, ARCHER_TOWER ->
                                b.kind.specialist();
                        case MINE -> Job.MINER;
                        case TOWER -> Job.WATCH;
                        case FARM -> Job.FARMER;
                        case CANTEEN -> Job.COOK;
                        case HALL -> starting ? Job.BUILDER : null;
                        case BUILDER -> Job.BUILDER;
                        case STORE -> Job.PORTER;
                        default -> null;
                    };
            if (job != null
                    && c.people.stream().noneMatch(p -> p.job == job && p.workplace == b.id)) {
                var free =
                        c.people.stream()
                                .filter(p -> p.job == Job.FREE && p.ready())
                                .findFirst()
                                .orElse(null);
                list.add(
                        new Errand(
                                "hire" + b.id,
                                site,
                                "Назначить · " + job.title,
                                Link.PERSON,
                                free == null ? 0 : free.id,
                                "",
                                0));
            }
            if (b.kind == Kind.FIELD && b.active() && !b.pending() && b.farmhouse == 0)
                list.add(
                        new Errand(
                                "link" + b.id,
                                site,
                                "Привязать к дому фермера",
                                Link.SITE,
                                b.id,
                                "",
                                0));
            if (b.kind == Kind.HALL
                    && b.active()
                    && !b.pending()
                    && c.level(Kind.CANTEEN) == 0
                    && Rations.servings(c.provisions) < Math.min(6, c.people.size()))
                list.add(
                        new Errand(
                                "pantry" + b.id,
                                site,
                                "Пополнить ящик припасов",
                                Link.SITE,
                                b.id,
                                "",
                                0));
            if (b.kind == Kind.CANTEEN && c.portions < Math.min(c.people.size(), 6))
                list.add(
                        new Errand(
                                "food" + b.id,
                                site,
                                "Положить еду в бочку",
                                Link.SITE,
                                b.id,
                                "minecraft:bread",
                                Math.max(1, c.people.size() - c.portions)));
        }
        for (var p : c.people) {
            String needed = p.gear.need(c, p.job);
            if (!needed.isEmpty() && !p.job.crew() && !p.deployed && p.convoy == 0)
                list.add(
                        new Errand(
                                "gear" + p.id,
                                p.name,
                                "Выдать · " + needed,
                                Link.PERSON,
                                p.id,
                                "",
                                0));
            if (!Tools.required(p.job).isBlank()
                    && p.toolId.isEmpty()
                    && c.plot(p.workplace) != null)
                list.add(
                        new Errand(
                                "tool" + p.id,
                                p.name,
                                Tools.describe(p.job, Tools.limit(c, p)),
                                Link.PERSON,
                                p.id,
                                "",
                                0));
            if (p.job == Job.LOGGER && !p.sapling.isEmpty()) {
                var saw = c.plot(p.workplace);
                if (saw == null) continue;
                int missing =
                        Math.max(1, p.seedCount)
                                - p.bag.getOrDefault(p.sapling, 0)
                                - saw.inventory.getOrDefault(p.sapling, 0);
                if (missing > 0)
                    list.add(
                            new Errand(
                                    "tree" + p.id,
                                    p.name,
                                    "В бочку лесопилки"
                                            + (p.seedCount == 4 ? " · посадка 2×2" : ""),
                                    Link.SITE,
                                    saw.id,
                                    p.sapling,
                                    missing));
            }
        }
        return list;
    }

    static void clean(Colony c) {
        if (c.errands.isEmpty()) return;
        var keep = new HashSet<String>();
        for (var e : list(c)) keep.add(e.id());
        c.errands
                .entrySet()
                .removeIf(e -> !keep.contains(e.getKey()) || !c.members.containsKey(e.getValue()));
    }

    static String toggle(Colony c, UUID who, String key, int action) {
        if (!c.office(who).build()) return "Нет доступа к заявкам";
        if (list(c).stream().noneMatch(e -> e.id().equals(key))) return "Эта заявка закрыта";
        var holder = c.errands.get(key);
        if (action == 1) {
            if (holder != null && !holder.equals(who))
                return "Уже взял · " + c.members.get(holder).name();
            c.errands.put(key, who);
        } else if (holder != null && (holder.equals(who) || c.office(who).manage()))
            c.errands.remove(key);
        else return "Заявка закреплена за другим участником";
        return "";
    }
}
