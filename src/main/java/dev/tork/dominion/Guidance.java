package dev.tork.dominion;

import static dev.tork.dominion.Kind.*;

/**
 * A suggestion and its destination are computed together from the same snapshot. Only the player
 * decides whether to execute the proposed action.
 */
public record Guidance(
        String title, String text, String button, Action action, int id, Job job, Kind plan) {
    public enum Action {
        DEFEND,
        SITE,
        PLAN,
        PEOPLE,
        JOB,
        TOOL,
        BILL,
        FOOD,
        SCIENCE,
        REQUESTS
    }

    private static Guidance step(String title, String text, String button, Action action) {
        return new Guidance(title, text, button, action, 0, null, null);
    }

    private static Guidance site(Building b, String text, boolean bill) {
        return new Guidance(
                b.caption() + "  ·  №" + b.id,
                text,
                bill ? "Смета" : "К участку",
                bill ? Action.BILL : Action.SITE,
                b.id,
                null,
                null);
    }

    private static Guidance build(Kind kind, String text) {
        return new Guidance(kind.title, text, "Чертёж", Action.PLAN, 0, null, kind);
    }

    private static Guidance hire(Colony c, Job job) {
        var free =
                c.people.stream()
                        .filter(p -> p.job == Job.FREE && p.ready() && p.bag.isEmpty())
                        .findFirst()
                        .orElse(null);
        if (free == null) {
            String msg =
                    c.people.size() < c.capacity()
                            ? c.people.size() < 3
                                    ? "Прими жителя бесплатно. Затем выбери профессию."
                                    : "Прими жителя за 8 хлеба и 5 монет или смени кому-то работу."
                            : "Смени профессию жителя или подготовь новое жильё.";
            return step("Требуется · " + job.title, msg, "Жители", Action.PEOPLE);
        }
        String text =
                switch (job) {
                    case BUILDER ->
                            c.founding()
                                    ? "Назначь строителя. Для ратуши хватит деревянного топора."
                                    : "Назначь строителя. После назначения выдай ему топор.";
                    case FARMER -> "Назначь фермера и дай мотыгу. Урожай в бочке дома фермера.";
                    case PORTER -> "Назначь логиста. В постройках включи вывоз из рабочих бочек.";
                    case MINER -> "Выдай кирку. Шахтёр начнёт спуск из своего здания без разметки.";
                    case LOGGER -> "Назначь работника и выдай инструмент. Затем укажи зону работы.";
                    case COOK -> "Назначь повара и оставь еду в бочке столовой.";
                    default -> job.hint;
                };
        return new Guidance(
                job.title + " · " + free.displayName(),
                text,
                "Назначить",
                Action.JOB,
                free.id,
                job,
                null);
    }

    private static Guidance equip(Colony c, Person p) {
        int tier = Tools.limit(c.plot(p.workplace), p.job);
        String msg =
                "Нужен инструмент · "
                        + Tools.describe(p.job, Math.max(1, tier))
                        + ". Выбери в «Снаряжении».";
        return new Guidance(
                p.displayName() + " · " + p.job.title,
                msg,
                "Выдать",
                Action.TOOL,
                p.id,
                p.job,
                null);
    }

    public static Guidance next(Colony c) {
        if (c.awaitingHall())
            return site(c.hall(), "Выбери новое место для ратуши. Вещи и жители сохранены.", false);
        if (c.knowsRaid() && c.conflict.active())
            return step(
                    "Дозор",
                    "Идёт бой. Проверь гарнизон и отдай приказ защитникам.",
                    "Оборона",
                    Action.DEFEND);
        if (!c.founding() && c.civic.enabled && c.plots.stream().noneMatch(b -> b.kind == BUILDER))
            return build(BUILDER, "Разметь хижину строителя. Она откроет остальные постройки.");
        if (c.count(Job.BUILDER) == 0) return hire(c, Job.BUILDER);
        if (c.civic.enabled
                && c.people.stream()
                        .noneMatch(
                                p ->
                                        p.ready()
                                                && p.job == Job.BUILDER
                                                && !p.toolId.isEmpty()
                                                && p.durability > 0))
            for (var p : c.people) if (p.job == Job.BUILDER && p.ready()) return equip(c, p);
        Building b = c.current();
        if (b != null && b.pending()) {
            if (b.detailed && b.remaining() > 0) {
                int here = 0;
                for (var line : b.need.entrySet())
                    here +=
                            Math.min(
                                    c.stock.get(line.getKey()),
                                    Math.max(
                                            0,
                                            line.getValue()
                                                    - b.supplied.getOrDefault(line.getKey(), 0)));
                return site(
                        b,
                        "Нужно ещё "
                                + b.remaining()
                                + " шт. "
                                + (here > 0
                                        ? "В смете нажми «Со склада» · " + here + " шт."
                                        : "Открой смету и передай предметы из рюкзака."),
                        true);
            }
            if (c.sleeping())
                return site(b, "Ночью строители отдыхают. Работы продолжатся утром.", false);
            if (b.delivery != Operations.DeliveryStage.READY && b.detailed && !c.founding())
                return site(
                        b,
                        "Груз собран. Подойди ко входу "
                                + b.door().coords()
                                + " и нажми «Доставить лично» или дождись доставки.",
                        true);
            if (b.delivery == Operations.DeliveryStage.READY && !b.issue.isBlank())
                return site(b, b.issue, false);
            return site(
                    b,
                    "Построено "
                            + b.constructionPercent()
                            + "%. Вход · "
                            + b.door().coords()
                            + ". Помоги, ставя блоки по чертежу.",
                    false);
        }
        if (!c.founding()
                && c.hall().active()
                && !c.hall().pending()
                && c.level(CANTEEN) == 0
                && Rations.servings(c.provisions) < Math.min(6, c.people.size()))
            return step(
                    "Пополнить ящик в ратуше",
                    "Положи хлеб, яблоки, морковь или 3 пшеницы. Логист носит еду со склада."
                            + " Голодному жителю можно бросить еду рядом.",
                    "К еде",
                    Action.FOOD);
        if (c.civic.enabled) {
            for (var p : c.people)
                if (p.ready()
                        && p.job != Job.BUILDER
                        && !Tools.required(p.job).isEmpty()
                        && p.toolId.isEmpty()
                        && c.level(p.job.post) > 0) return equip(c, p);
            for (var plot : c.plots)
                if (plot.active() && !plot.pending() && plot.kind == MILL && plot.zoneStart == null)
                    return site(plot, "Нажми «Участок» и отметь два угла. Высота не важна.", false);
        }
        for (var job :
                new Job[] {Job.FARMER, Job.COOK, Job.PORTER, Job.LOGGER, Job.MINER, Job.SCIENTIST})
            if (c.level(job.post) > 0 && c.count(job) == 0) return hire(c, job);
        if (c.level(HOME) == 0 && c.buildIssue(HOME).isEmpty())
            return build(HOME, "Подготовь кровати для новых жителей. Выбери форму дома и место.");
        if (c.level(FARM) == 0 && c.buildIssue(FARM).isEmpty())
            return build(FARM, "Фермер соберёт урожай. Строитель зальёт воду в конце работ.");
        if (c.people.size() < c.capacity() && c.people.size() < 9)
            return step(
                    "Свободные кровати",
                    "Прими нового жителя в разделе «Жители» и назначь ему работу.",
                    "Жители",
                    Action.PEOPLE);
        if (c.hall().tier < Math.min(c.era(), 5) && c.upgradeIssue(c.hall()).isEmpty())
            return site(c.hall(), "Улучши ратушу, чтобы расширить границы города.", false);
        for (Kind k :
                new Kind[] {
                    MILL, STORE, MINE, CANTEEN, BARRACKS, LAB, SMITH, POWER, GARAGE, HELIPAD
                })
            if (c.level(k) == 0 && (!c.traditional || !k.modern()) && c.buildIssue(k).isEmpty())
                return build(k, k.hint(c));
        if (c.tech.size() == Tech.values().length)
            return step(
                    "Совет города",
                    "Открой заявки жителей и распредели задачи между друзьями.",
                    "Заявки",
                    Action.REQUESTS);
        return step(
                "Научный центр",
                c.studying != null
                        ? "Идёт исследование · " + c.studying.title(c)
                        : "Выбери исследование. Для научной работы нужен учёный.",
                "Наука",
                Action.SCIENCE);
    }
}
