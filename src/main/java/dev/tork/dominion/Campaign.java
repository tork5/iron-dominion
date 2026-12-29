package dev.tork.dominion;

import static dev.tork.dominion.Good.*;

import java.util.*;

/** Shared decisions. A proposal has a serial so two councillors cannot pay for it twice. */
public final class Campaign {
    public enum Proposal {
        FAMILIES(
                "Переселенцы у ворот",
                "Люди потеряли дом в набеге. Дай им кров и прими одного работника.",
                Cargo.supplies(8, 0, 0).add(BREAD, 10)),
        BRIDGE(
                "Размыло переправу",
                "Артель предлагает 24 монеты за материалы для моста. Сделка идёт в торговый зачёт.",
                Cargo.supplies(24, 12, 0)),
        HEALERS(
                "Лекарства для соседей",
                "Местный врач просит хлеб для выезда. За помощь посёлок пришлёт 18 монет.",
                new Cargo().add(BREAD, 12)),
        PROSPECT(
                "Новая жила",
                "Выдели лес на крепи. Соседи поделятся добычей — 32 руды и 20 угля.",
                Cargo.supplies(16, 0, 0).add(COIN, 6)),
        SCHOLAR(
                "Странствующий учёный",
                "Пригласи учёного на 40 очков исследований. Накопленные идеи сохранятся для"
                        + " следующего проекта.",
                new Cargo().add(COIN, 18)),
        CONVOY(
                "Караван под угрозой",
                "Выдели двух бойцов на 45 с. За сопровождение купцы отдадут 12 стали и 15 монет.",
                new Cargo().add(BREAD, 12));
        public final String title, story;
        public final Cargo cost;

        Proposal(String title, String story, Cargo cost) {
            this.title = title;
            this.story = story;
            this.cost = cost;
        }
    }

    public enum Path {
        MILITARY("Военная", "Отразить три нападения и дважды сорвать работу вражеской базы."),
        TRADE("Торговая", "Продать 300 единиц, построить рынок III и накопить 150 монет."),
        ALLIANCE(
                "Дипломатия",
                "Заключить соглашения со всеми тремя общинами, получив по четыре очка доверия."),
        RESEARCH(
                "Научная",
                "Изучить все технологии, улучшить ратушу до V и завершить государственный проект.");
        public final String title, hint;

        Path(String name, String hint) {
            title = name;
            this.hint = hint;
        }
    }

    public static final List<String> PARTNERS =
            List.of("Речные дворы", "Три ключа", "Старая пристань");
    public static final Cargo GIFT = new Cargo().add(BREAD, 8).add(COIN, 3);
    public static final Cargo PROJECT = Cargo.supplies(0, 0, 80).add(FUEL, 36).add(COIN, 50);

    public static Cargo projectCost(Colony c) {
        return c.traditional ? Cargo.supplies(0, 60, 80).add(COIN, 50) : PROJECT;
    }

    public record Outcome(Path path, int clock, int defended, int raids, int losses) {}

    public Outcome outcome;

    public boolean settled() {
        return outcome != null;
    }

    public String conclude(Colony c, Path path) {
        if (settled()) return "Кампания уже завершена";
        if (!medals.contains(path)) return "Сначала выполни условия выбранной цели";
        if (c.conflict.active() || c.conflict.mission != null)
            return "Дождись завершения боя и возвращения отряда";
        settle(c, new Outcome(path, c.clock, defended, raids, c.losses));
        c.tell("Кампания завершена · " + path.title + ". Держава переходит к мирному развитию.");
        return "";
    }

    void settle(Colony c, Outcome result) {
        outcome = result;
        c.conflict.warned = false;
        c.conflict.units.clear();
        c.conflict.scoutedConvoy = null;
        c.conflict.campAnger = c.conflict.fortAnger = 0;
        c.fleet.removeIf(v -> v.enemy);
    }

    public Proposal petition;
    public int serial, partner, expires, next = 260, defended, raids, sold, ideas, project = -1;
    public int[] trust = {0, 0, 0};
    public Set<Path> medals = EnumSet.noneOf(Path.class);

    public String issue(Colony c) {
        if (petition == null) return "Сейчас нет обращений";
        String need =
                switch (petition) {
                    case FAMILIES -> c.people.size() >= c.capacity() ? "Нужно свободное жильё" : "";
                    case BRIDGE -> "";
                    case HEALERS ->
                            c.level(Kind.CLINIC) == 0 || c.count(Job.DOCTOR) == 0
                                    ? "Нужна больница с врачом"
                                    : "";
                    case PROSPECT ->
                            c.level(Kind.MINE) == 0 || c.count(Job.MINER) == 0
                                    ? "Нужна шахта с работником"
                                    : "";
                    case SCHOLAR -> c.level(Kind.LAB) == 0 ? "Построй научный центр" : "";
                    case CONVOY ->
                            c.conflict.active()
                                            || c.people.stream()
                                                            .filter(
                                                                    p ->
                                                                            p.job == Job.GUARD
                                                                                    && c.canDeploy(
                                                                                            p))
                                                            .count()
                                                    < 2
                                    ? "Нужны два свободных бойца"
                                    : "";
                };
        if (!need.isEmpty()) return need;
        return c.stock.covers(petition.cost)
                ? ""
                : "Не хватает · " + c.stock.shortage(petition.cost);
    }

    private void close(Colony c) {
        petition = null;
        expires = 0;
        next = c.clock + 330;
    }

    public String decide(Colony c, int id, int choice) {
        if (petition == null || serial != id) return "Другой участник уже ответил или срок вышел";
        if (choice == 2) {
            c.log("Совет отклонил просьбу · " + petition.title);
            close(c);
            return "";
        }
        if (choice < 0 || choice > 1) return "Неверное решение";
        if (choice == 0) {
            String issue = issue(c);
            if (!issue.isEmpty()) return issue;
        }
        var cost = choice == 0 ? petition.cost : GIFT;
        if (!c.stock.spend(cost)) return "Не хватает · " + c.stock.shortage(cost);
        if (choice == 0)
            switch (petition) {
                case FAMILIES -> {
                    c.arrive(Job.FREE);
                    c.migrants = 0;
                }
                case BRIDGE -> {
                    c.stock.add(COIN, 24);
                    sold += 36;
                }
                case HEALERS -> {
                    c.stock.add(COIN, 18);
                    c.influence = Math.min(100, c.influence + 5);
                }
                case PROSPECT -> c.stock.add(ORE, 32).add(COAL, 20);
                case SCHOLAR -> ideas += 40;
                case CONVOY -> {
                    int need = 2;
                    for (var p : c.people)
                        if (p.job == Job.GUARD && c.canDeploy(p)) {
                            p.convoy = 45;
                            if (--need == 0) break;
                        }
                    c.stock.add(STEEL, 12).add(COIN, 15);
                }
            }
        int prior = trust[partner];
        trust[partner] = Math.min(4, prior + (choice == 0 ? 2 : 1));
        String status = prior < 4 && trust[partner] == 4 ? "Заключён союз" : "Помощь доставлена";
        c.tell(status + " · " + PARTNERS.get(partner) + "   " + trust[partner] + "/4");
        close(c);
        return "";
    }

    public String projectIssue(Colony c) {
        if (project == 0) return "Проект завершён";
        if (project > 0) return "Проект уже запущен";
        if (c.tech.size() != Tech.values().length || c.hall().tier != 5)
            return "Нужны все исследования и ратуша V";
        if (!researchReady(c))
            return c.traditional
                    ? "Нужны библиотека, двое учёных и кузнец"
                    : "Нужны питание, лаборатория, двое учёных и инженер";
        return c.stock.covers(projectCost(c))
                ? ""
                : "Не хватает · " + c.stock.shortage(projectCost(c));
    }

    private boolean researchReady(Colony c) {
        if (c.traditional)
            return c.level(Kind.LIBRARY) > 0
                    && c.level(Kind.LAB) > 0
                    && c.count(Job.SCIENTIST) >= 2
                    && c.count(Job.SMITH) > 0;
        return c.powered
                && c.level(Kind.LAB) > 0
                && c.count(Job.SCIENTIST) >= 2
                && c.count(Job.ENGINEER) > 0;
    }

    public String start(Colony c) {
        var why = projectIssue(c);
        if (!why.isEmpty()) return why;
        if (!c.stock.spend(projectCost(c))) return "Нет ресурсов для запуска";
        project = 480;
        c.tell("Начат государственный проект «Горизонт».");
        return "";
    }

    public int allies() {
        return (int) Arrays.stream(trust).filter(n -> n == 4).count();
    }

    public String status(Colony c, Path goal) {
        if (medals.contains(goal)) return "Достигнута цель";
        return switch (goal) {
            case MILITARY ->
                    c.resistance == Resistance.PEACEFUL
                            ? "Налёты отключены"
                            : c.rivalEnabled
                                    ? "Оборона " + defended + "/3  ·  База " + raids + "/2"
                                    : "Отражено волн  " + defended + "/5";
            case TRADE -> "Продано " + sold + "/300  ·  " + c.stock.get(COIN) + " мон.";
            case ALLIANCE -> "Соглашения  " + allies() + " / 3";
            case RESEARCH ->
                    project < 0
                            ? "Технологии  " + c.tech.size() + " / " + Tech.values().length
                            : researchReady(c)
                                    ? "Горизонт  ·  " + project + " с"
                                    : "Проект на паузе";
        };
    }

    private void achieve(Colony c, Path path) {
        if (medals.add(path)) c.tell("Цель достигнута · " + path.title + ". Партия продолжается.");
    }

    public void second(Colony c) {
        if (petition != null && c.clock >= expires) {
            c.log("Время ответа истекло · " + petition.title);
            close(c);
        }
        if (petition == null && c.clock >= next && !c.conflict.active()) {
            partner = serial % PARTNERS.size();
            int pick = (serial + serial / 6) % Proposal.values().length;
            petition = Proposal.values()[pick];
            if (petition == Proposal.CONVOY && c.era() < 2) petition = Proposal.BRIDGE;
            serial++;
            expires = c.clock + 185;
            c.tell(
                    PARTNERS.get(partner)
                            + " · "
                            + petition.title
                            + ". Ответь в разделе «Держава».");
        }
        if (ideas > 0
                && c.studying != null
                && c.level(Kind.LAB) > 0
                && c.count(Job.SCIENTIST) > 0) {
            int n = Math.clamp(c.studying.points - c.research - 1, 0, ideas);
            ideas -= n;
            c.research += n;
        }
        if (project > 0 && researchReady(c)) project--;
        if (project == 0) achieve(c, Path.RESEARCH);
        if (c.rivalEnabled ? defended >= 3 && raids >= 2 : defended >= 5) achieve(c, Path.MILITARY);
        if (sold >= 300 && c.stock.get(COIN) >= 150 && c.level(Kind.MARKET) >= 3)
            achieve(c, Path.TRADE);
        if (allies() == 3) achieve(c, Path.ALLIANCE);
    }
}
