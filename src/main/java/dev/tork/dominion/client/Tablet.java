package dev.tork.dominion.client;

import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.client.DominionClient.send;

import dev.tork.dominion.*;
import dev.tork.dominion.Colony.*;
import dev.tork.dominion.Wire.*;

import java.util.*;

/**
 * Server snapshots drive every page. Client selections are deliberately separate from game state.
 */
final class Tablet extends Desk {
    private enum Tab {
        HOME("Сводка"),
        MAP("Карта"),
        BUILD("Чертежи"),
        PLOTS("Постройки"),
        PEOPLE("Жители"),
        STOCK("Склад"),
        LAB("Наука"),
        DEFENSE("Оборона"),
        RAID("Походы"),
        FLEET("Техника"),
        POLICY("Указы"),
        TEAM("Совет"),
        LOG("Журнал"),
        STATE("Держава"),
        CIVIC("Город"),
        ORDERS("Отряды"),
        OPS("Управление"),
        CITIES("Города"),
        REQUESTS("Заявки");
        final String label;

        Tab(String name) {
            label = name;
        }
    }

    private static final int[][] MARKS = {
        {127, 65, 93, 65, 93, 65, 127},
        {34, 93, 85, 85, 85, 93, 34},
        {8, 28, 62, 127, 34, 42, 42},
        {62, 34, 62, 34, 62, 34, 127},
        {28, 28, 8, 62, 73, 73, 8},
        {8, 28, 62, 127, 73, 73, 62},
        {62, 20, 20, 34, 93, 65, 62},
        {127, 65, 73, 73, 34, 28, 8},
        {8, 42, 28, 8, 8, 28, 34},
        {28, 28, 127, 65, 127, 85, 127},
        {16, 62, 16, 16, 28, 16, 127},
        {34, 119, 42, 127, 65, 85, 85},
        {126, 66, 94, 66, 94, 66, 126},
        {8, 42, 107, 107, 62, 0, 62},
        {8, 28, 62, 107, 107, 127, 127},
        {36, 126, 126, 24, 36, 36, 102},
        {8, 28, 62, 107, 62, 28, 8},
        {8, 28, 62, 42, 127, 85, 127},
        {62, 107, 65, 93, 65, 93, 127}
    };
    private static final String[] TEMPO = {"×1", "×3", "×6"};
    private static final int[] SPEEDS = {1, 3, 6};
    private final StockPage stores = new StockPage();
    private boolean helping;
    private int helpTopic, boardId = -1, fieldsSite = -1, fieldPage;
    private static final List<Kind> PLANS =
            Arrays.stream(Kind.values()).filter(k -> !k.enemy() && k != Kind.HALL).toList();

    private record Row(String name, String meta, int color) {}

    private record Side(int x, int y, int width, int height) {
        int pad() {
            return x + 9;
        }

        int inner() {
            return width - 18;
        }

        int foot() {
            return y + height - 27;
        }
    }

    private View data;
    private Colony c;
    private Office role;
    private Tab tab = Tab.HOME;
    private int styleChoice;
    private boolean styleMenu;
    private HouseForm home = HouseForm.SQUARE;
    private java.util.List<Architecture.Voxel> startPlan;
    private Map<String, Integer> startBill;
    private int accent,
            pace,
            index,
            scroll,
            jobChoice = -1,
            detail = -1,
            choice,
            armedUntil,
            escort;
    private String armed = "";
    private boolean queueOnly;
    private boolean mapWide = true;
    private UUID selectedUser;
    private int civicTab, earthMode, earthBlock, orderTurn, orderShape;
    private boolean assault;
    private int opsTab, crewGroup = 1;
    private int cityPage, goodIndex, cargoAmount = 16;
    private static final String[] GROUP_NAMES = {"Поселение", "Экономика", "Гарнизон", "Держава"};
    private static final Tab[][] GROUPS = {
        {Tab.HOME, Tab.BUILD, Tab.PLOTS, Tab.PEOPLE, Tab.REQUESTS, Tab.MAP},
        {Tab.STOCK, Tab.CIVIC, Tab.LAB, Tab.OPS},
        {Tab.DEFENSE, Tab.ORDERS, Tab.RAID, Tab.FLEET},
        {Tab.STATE, Tab.POLICY, Tab.TEAM, Tab.CITIES, Tab.LOG}
    };
    private int linesPage, sheetSite = -1;
    private Kind sheetPlan;
    private Map<String, Integer> sheetQuote;
    private boolean inventorySheet, biography;

    private List<Kind> plans() {
        return c.traditional ? PLANS.stream().filter(k -> !k.modern()).toList() : PLANS;
    }

    private void depot(int which) {
        go(Tab.STOCK);
        stores.show(which);
    }

    private void resetSheet() {
        sheetSite = -1;
        sheetPlan = null;
        linesPage = 0;
        inventorySheet = false;
        sheetQuote = null;
    }

    private UUID cargoTarget;
    private List<Requests.Errand> openRequests = List.of();

    private List<Requests.Errand> requests() {
        return openRequests;
    }

    private final EnumMap<Kind, Map<String, Integer>> previews = new EnumMap<>(Kind.class);
    private final Set<Integer> selectedTroops = new LinkedHashSet<>();

    Tablet(View v) {
        updateState(v);
    }

    void selectPerson(int id, boolean assign) {
        var person = c == null ? null : c.person(id);
        if (person == null) return;
        go(Tab.PEOPLE);
        detail = id;
        index = Math.max(0, c.people.indexOf(person));
        scroll = Math.max(0, index - 2);
        if (assign && role.manage())
            jobChoice = person.job == Job.FREE ? Job.BUILDER.ordinal() : person.job.ordinal();
    }

    private void profile(Person p, int page, int post) {
        net.minecraft.client.Minecraft.getInstance()
                .gui
                .setScreen(new ResidentScreen(this, data, p.id, page, post));
    }

    void updateState(View v) {
        Colony prior = c;
        data = v;
        c = v.city();
        Warehouse.payer(c, net.minecraft.client.Minecraft.getInstance().player);
        if (prior == null
                || c == null
                || !prior.id.equals(c.id)
                || prior.hall().district() != c.hall().district()) previews.clear();
        if (prior != null && c != null && !prior.awaitingHall() && c.awaitingHall()) {
            choosePlot(c.hall());
            resetSheet();
        }
        openRequests = c == null ? List.of() : Requests.list(c);
        role = c == null ? null : c.office(v.self());
        if (prior == null && c != null || prior != null && c == null) {
            field = c == null ? "" : c.name;
            go(Tab.HOME);
        }
        if (prior != null && c != null && !prior.id.equals(c.id)) go(tab);
        if (!v.message().isEmpty()) toast(v.message(), v.event().equals("error"));
        if (v.event().startsWith("plan:") && c != null) {
            var kind = Kind.valueOf(v.event().substring(5));
            if (kind == Kind.HALL) choosePlot(c.hall());
            else if (plans().contains(kind)) {
                select(Tab.BUILD, plans().indexOf(kind));
                sheetPlan = kind;
            }
        }
        if (v.event().startsWith("board:") && c != null) {
            var site = c.plot(Integer.parseInt(v.event().substring(6)));
            if (site != null && site.pending()) {
                choosePlot(site);
                boardId = site.id;
                send("watch");
            }
        }
        if (boardId >= 0 && (c == null || c.plot(boardId) == null || !c.plot(boardId).pending()))
            boardId = -1;
        if (v.event().startsWith("person:") && c != null) {
            go(Tab.PEOPLE);
            detail = Integer.parseInt(v.event().substring(7));
            index = Math.max(0, c.people.indexOf(c.person(detail)));
            scroll = Math.max(0, index - 2);
            send("watch");
        }
        if (v.event().equals("updated") && v.message().isEmpty()) toast("Приказ принят", false);
        if (sheetSite > 0 && c != null) {
            var b = c.plot(sheetSite);
            if (b == null || !b.pending() && sheetQuote == null && !inventorySheet) resetSheet();
            else if (b.pending() && !inventorySheet) sheetQuote = null;
        }
    }

    private void go(Tab t) {
        resetSheet();
        biography = false;
        tab = t;
        boardId = fieldsSite = -1;
        fieldPage = 0;
        helping = false;
        if (t == Tab.STOCK) stores.show(0);
        index = scroll = choice = escort = 0;
        jobChoice = detail = -1;
        armed = "";
        focusName(false);
        selectedUser = null;
        queueOnly = false;
        if (t == Tab.TEAM && c != null) field = c.name;
        if (t == Tab.CITIES) field = "";
        if (t == Tab.POLICY && c != null) index = c.policy.ordinal();
        if (t == Tab.LAB && c != null && c.studying != null) {
            index = c.studying.ordinal();
            scroll = Math.max(0, index - 1);
        }
        if (t == Tab.FLEET && c != null && c.fleet.stream().anyMatch(v -> !v.enemy)) index = 2;
    }

    private void command(String action, int a) {
        send(new Intent(action, a, 0, ""));
    }

    private void select(Tab t, int n) {
        go(t);
        index = Math.max(0, n);
        scroll = Math.max(0, index - 1);
    }

    private void choosePlot(Building b) {
        select(Tab.PLOTS, c.plots.indexOf(b));
        detail = b.id;
    }

    private void confirm(String tag, String what, Runnable fn) {
        if (tag.equals(armed) && ticks < armedUntil) {
            armed = "";
            fn.run();
        } else {
            armed = tag;
            armedUntil = ticks + 75;
            toast("Ещё раз для подтверждения · " + what, true);
        }
    }

    private static String time(int sec) {
        int n = Math.max(0, sec);
        return (n >= 3600 ? n / 3600 + " ч " : "")
                + (n / 60 % 60 < 10 ? "0" : "")
                + n / 60 % 60
                + ":"
                + (n % 60 < 10 ? "0" : "")
                + n % 60;
    }

    private static String pct(int n, int d) {
        return Math.clamp(n * 100 / Math.max(1, d), 0, 100) + "%";
    }

    @Override
    void paint() {
        int ink = THREAD[c == null ? accent : c.color & 15];
        crest(10, 9, ink);
        txt(37, 8, "IRON DOMINION", ink, 120);
        txt(37, 20, c == null ? "Железная держава" : c.name, PAPER, Math.min(w / 3 - 10, 178));
        btn(w - 28, 8, 20, "×", this::onClose);
        if (c == null) {
            founding();
            return;
        }
        int dx = Math.min(226, w / 3 + 33), width = (w - dx - 37) / 4;
        for (int i = 0; i < 4; i++) {
            int slot = i, x = dx + i * width;
            boolean over = over(x, 4, width - 3, 27);
            box(x, 4, width - 3, 27, over ? PRESS : i == 3 ? WIN : ROW);
            if (i == 3) {
                mid(x, 13, width - 3, "? Помощь", MINT);
            } else {
                var item = i == 0 ? net.minecraft.world.item.Items.CHEST : Dominion.COIN;
                g.item(new net.minecraft.world.item.ItemStack(item), x + 3, 9);
                txt(x + 22, 8, i == 0 ? "Склад" : i == 1 ? "Казна" : "У тебя", SOFT, width - 25);
                String value =
                        switch (i) {
                            case 0 -> c.stock.used(false) + "/" + (Warehouse.pages(c, false) * 54);
                            case 1 -> "" + c.stock.get(COIN);
                            default -> "" + Warehouse.pocket(minecraft.player);
                        };
                txt(x + 22, 19, value, i == 0 ? PAPER : GOLD, width - 25);
            }
            tip(
                    x,
                    4,
                    width - 3,
                    27,
                    switch (i) {
                        case 0 ->
                                "Открыть склад · занятые ячейки из доступных. Каждый вид предмета"
                                        + " хранится отдельно.";
                        case 1 -> "Монеты ратуши. Сначала оплата идёт из казны. Открыть казну.";
                        case 2 ->
                                "Твои монеты в инвентаре и второй руке. Их можно потратить при"
                                        + " личной покупке или положить в казну.";
                        default ->
                                "Помощь по текущему разделу, подсказки для старта и ближайшая"
                                        + " задача.";
                    });
            hit(
                    x,
                    4,
                    width - 3,
                    27,
                    () -> {
                        if (slot < 3) depot(slot == 0 ? 0 : 3);
                        else {
                            helping = !helping;
                            helpTopic = 0;
                            focusName(false);
                        }
                    });
        }
        box(1, 36, 99, h - 61, BACK);
        line(100, 36, 1, h - 61, RULE);
        int group = 0;
        for (int i = 0; i < GROUPS.length; i++)
            if (Arrays.asList(GROUPS[i]).contains(tab)) group = i;
        int pitch = Math.min(29, (end - 51 - 4 * 23) / GROUPS[group].length);
        int y = 41;
        for (int section = 0; section < GROUPS.length; section++) {
            boolean active = section == group;
            final int id = section;
            boolean over = over(5, y, 91, 20);
            box(5, y, 91, 20, active ? ROW : over ? PRESS : INK);
            txt(10, y + 6, GROUP_NAMES[section], active ? GOLD : PAPER, 74);
            txt(85, y + 6, active ? "−" : "+", active ? GOLD : MUTED, 10);
            if (!active) hit(5, y, 91, 20, () -> go(GROUPS[id][0]));
            if (!active && section == 2 && c.knowsRaid()) line(3, y + 3, 2, 14, CORAL);
            y += 23;
            if (!active) continue;
            for (var page : GROUPS[section]) {
                if (page == Tab.FLEET && c.traditional
                        || page == Tab.CITIES
                                && data.towns().size() <= 1
                                && data.expansionIssue()
                                        .startsWith("Основание новых городов отключено")) continue;
                int i = page.ordinal();
                boolean selected = tab == page, hot = over(5, y, 91, pitch);
                if (selected || hot) box(5, y, 91, pitch - 1, selected ? SELECT : ROW);
                if (selected) line(4, y, 2, pitch - 1, ink);
                int color = selected ? ink : hot ? PAPER : SOFT, y1 = y + (pitch - 8) / 2;
                for (int j = 0; j < 7; j++)
                    for (int k = 0; k < 7; k++)
                        if ((MARKS[i][j] & (64 >> k)) != 0) line(12 + k, y1 + j, 1, 1, color);
                txt(25, y1, page.label, color, 68);
                if (page == Tab.DEFENSE && c.knowsRaid()) line(91, y + 4, 3, 3, CORAL);
                if (page == Tab.STATE && c.campaign.petition != null
                        || page == Tab.REQUESTS && !requests().isEmpty())
                    line(91, y + 4, 3, 3, GOLD);
                hit(5, y, 91, pitch, () -> go(page));
                y += pitch;
            }
            y += 4;
        }
        txt(10, h - 16, role.title, ink, 96);
        txt(LEFT, h - 16, c.title(), SOFT, cw / 2 - 2);
        String status =
                (c.sleeping() ? "Отдых" : "Работа") + "   ·   " + time(c.clock) + "   ×" + c.speed;
        right(w - 10, h - 16, status, MUTED, cw / 2);
        if (helping) {
            help();
            return;
        }
        if (sheetSite >= 0 || sheetPlan != null) {
            materials();
            return;
        }
        if (fieldsSite >= 0 && c.plot(fieldsSite) != null) {
            fieldLinks(c.plot(fieldsSite));
            return;
        }
        if (boardId >= 0 && c.plot(boardId) != null) {
            constructionPlan(c.plot(boardId));
            return;
        }
        if (tab == Tab.PEOPLE && jobChoice >= 0 && detail > 0 && c.person(detail) != null) {
            profession(c.person(detail));
            return;
        }
        switch (tab) {
            case REQUESTS -> board();
            case HOME -> overview();
            case MAP -> map();
            case BUILD -> build();
            case PLOTS -> plots();
            case PEOPLE -> people();
            case STOCK -> stores.paint(this, c, role);
            case LAB -> lab();
            case DEFENSE -> defense();
            case RAID -> raid();
            case FLEET -> fleet();
            case POLICY -> policy();
            case TEAM -> team();
            case LOG -> journal();
            case STATE -> state();
            case CIVIC -> civic();
            case ORDERS -> orders();
            case OPS -> operations();
            case CITIES -> cities();
        }
    }

    private void founding() {
        right(w - 40, 13, "ОСНОВАНИЕ  /  01", GOLD, w / 2);
        int x = 17, y = TOP + 3, bottom = end - 7, split = w / 2 - 3, leftWidth = split - x;
        tile(x, y, leftWidth, bottom - y);
        int inner = leftWidth - 22, px = x + 11;
        txt(px, y + 10, "НАЗВАНИЕ ДЕРЖАВЫ", SOFT, inner);
        editField(px, y + 25, inner, "Новая заря");
        txt(px, y + 51, "Цвет города", MUTED, inner - 99);
        right(px + inner, y + 51, CityColor.at(accent).title, THREAD[accent], 98);
        int[] order = {4, 5, 6, 7, 8, 9, 2, 10, 11, 12, 0, 13, 1, 3, 14, 15};
        int cell = inner / 8;
        for (int i = 0; i < 16; i++) {
            int id = order[i], xx = px + (i % 8) * cell, yy = y + 64 + (i / 8) * 22;
            var shade = CityColor.at(id);
            box(xx, yy, cell - 2, 20, accent == id ? SELECT : INK);
            g.item(
                    new net.minecraft.world.item.ItemStack(shade.wool()),
                    xx + (cell - 18) / 2,
                    yy + 2);
            if (accent == id || over(xx, yy, cell - 2, 20))
                edge(xx, yy, cell - 2, 20, accent == id ? GOLD : PAPER);
            hit(xx, yy, cell - 2, 20, () -> accent = id);
            tip(xx, yy, cell - 2, 20, shade.title);
        }
        txt(px, y + 112, "Темп города и соперника", SOFT, inner);
        for (int i = 0; i < 3; i++) {
            int slot = i, width = (inner - 6) / 3;
            on(px + i * (width + 3), y + 124, width, TEMPO[i], i == pace, () -> pace = slot);
        }
        wrap(
                px,
                y + 149,
                inner,
                switch (pace) {
                    case 1 -> "Экономика и развитие держав идут втрое быстрее.";
                    case 2 -> "Быстрая партия. Набеги в 6 раз чаще.";
                    default -> "Обычная партия. Больше времени на подготовку.";
                },
                SOFT,
                3);
        gold(
                px,
                bottom - 24,
                inner,
                "Выбрать место",
                () ->
                        DominionClient.place(
                                Kind.HALL, field, accent, pace, styleChoice, HouseForm.SQUARE));
        int rx = split + 15, rw = w - rx - 18;
        var here = new Point(minecraft.player.blockPosition());
        var natural = Region.at(minecraft.level, here);
        var selected = natural.choose(styleChoice);
        txt(rx, y + 5, "СТИЛЬ ГОРОДА", GOLD, rw - 75);
        right(rx + rw, y + 5, "Ратуша I", MUTED, 74);
        if (styleMenu) {
            on(
                    rx,
                    y + 20,
                    rw,
                    "Авто по биому · " + natural.style.title,
                    styleChoice == 0,
                    () -> selectStyle(0));
            int half = (rw - 4) / 2;
            for (int i = 1; i < Region.choices(); i++) {
                int id = i;
                on(
                        rx + ((i - 1) % 2) * (half + 4),
                        y + 44 + (i - 1) / 2 * 23,
                        half,
                        natural.choose(i).style.title,
                        styleChoice == i,
                        () -> selectStyle(id));
            }
            btn(rx, bottom - 24, rw, "Назад", () -> styleMenu = false);
        } else {
            btn(
                    rx,
                    y + 20,
                    22,
                    "‹",
                    () -> selectStyle((styleChoice + Region.choices() - 1) % Region.choices()));
            btn(
                    rx + 26,
                    y + 20,
                    rw - 52,
                    Region.label(styleChoice, natural) + "   ▾",
                    () -> {
                        focusName(false);
                        styleMenu = true;
                    });
            btn(
                    rx + rw - 22,
                    y + 20,
                    22,
                    "›",
                    () -> selectStyle((styleChoice + 1) % Region.choices()));
            tip(
                    rx + 25,
                    y + 20,
                    rw - 50,
                    19,
                    "Авто учитывает биом центра участка. Вручную можно выбрать любой стиль"
                            + " города.");
            var design =
                    Architecture.plan(Kind.HALL, 1, 0, false, accent, selected, HouseForm.SQUARE);
            if (startPlan != design) {
                startPlan = design;
                startBill = Materials.list(design);
            }
            int total = startBill.values().stream().mapToInt(Integer::intValue).sum();
            txt(
                    rx,
                    y + 49,
                    styleChoice == 0 ? "По месту · " + total + " шт." : "Смета · " + total + " шт.",
                    PAPER,
                    rw - 86);
            right(rx + rw, y + 49, selected.wood.title, GOLD, 85);
            icons(rx, y + 66, rw, startBill);
            wrap(
                    rx,
                    y + 91,
                    rw,
                    "Shift + "
                            + DominionClient.label(DominionClient.rotate)
                            + " меняет стиль при разметке. Удерживай Shift для сметы.",
                    SOFT,
                    3);
            wrap(
                    rx,
                    y + 130,
                    rw,
                    DominionClient.label(DominionClient.tablet)
                            + " ставит участок. Назначь строителя, выдай деревянный топор и передай"
                            + " материалы из сметы.",
                    PAPER,
                    4);
            if (!data.invitation().isBlank()) {
                txt(rx, bottom - 41, "Приглашение · " + data.invitation(), MINT, rw);
                gold(rx, bottom - 24, rw, "Вступить в колонию", () -> send("accept"));
            } else
                wrap(
                        rx,
                        bottom - 41,
                        rw,
                        "Первый строитель работает без хижины. Приглашай друзей через «Совет».",
                        MUTED,
                        3);
        }
        txt(16, h - 16, "Шаг 1 из 2    /    Настройка поселения", SOFT, w - 92);
        right(w - 14, h - 16, "Esc  выйти", MUTED, 68);
    }

    private void selectStyle(int index) {
        focusName(false);
        styleChoice = index;
        styleMenu = false;
    }

    private void heading(String name, String info) {
        int right = Math.min(cw * 3 / 5, font.width(info) + 2);
        txt(LEFT, TOP, name, PAPER, cw - right - 5);
        right(w - 11, TOP, info, MUTED, right);
    }

    private void overview() {
        if (c.civic.overhead && (minecraft.player.isSpectator() || data.expedition())) {
            boolean topView = minecraft.player.isSpectator();
            txt(
                    LEFT,
                    TOP,
                    "СВОДКА   /   " + c.hall().origin.coords() + "    ·    " + c.radius() + " м",
                    PAPER,
                    cw - 145);
            gold(
                    w - 147,
                    TOP - 5,
                    136,
                    topView ? "Спуститься к ратуше" : "Вид сверху",
                    () -> send(topView ? "on_foot" : "return_camera"));
            tip(
                    w - 147,
                    TOP - 5,
                    136,
                    19,
                    topView
                            ? "На земле можно выдать инструменты, передать блоки и открыть полку."
                            : "Вернуться к управлению с высоты.");
        } else heading("СВОДКА", c.hall().origin.coords() + "    /    радиус " + c.radius());
        int top = TOP + 17, col = (cw - 12) / 4;
        var e = c.conflict;
        String[] labels = {
            "Население",
            "Доверие",
            "В строю",
            c.resistance == Resistance.PEACEFUL
                    ? "Налёты"
                    : e.truce > 0 ? "Перемирие" : c.knowsRaid() ? "До налёта" : "Дозор"
        };
        String[] values = {
            c.people.size() + " / " + c.capacity(),
            c.influence + "%",
            c.army() + " бойц.",
            e.active()
                    ? "В бою"
                    : c.resistance == Resistance.PEACEFUL
                            ? "Отключены"
                            : e.truce > 0
                                    ? time(e.truce)
                                    : c.knowsRaid()
                                            ? time(e.left(c))
                                            : c.hasLookout() ? "Спокойно" : "Нет данных"
        };
        Tab[] dest = {Tab.PEOPLE, Tab.POLICY, Tab.DEFENSE, Tab.DEFENSE};
        for (int i = 0; i < 4; i++) {
            int x = LEFT + i * (col + 4);
            var t = dest[i];
            box(x, top, col, 35, over(x, top, col, 35) ? PRESS : PANEL);
            line(x, top, col, 1, i == 3 && (e.active() || e.warned) ? CORAL : RULE);
            txt(x + 7, top + 7, labels[i], MUTED, col - 10);
            txt(
                    x + 7,
                    top + 20,
                    values[i],
                    i == 3 && (e.active() || e.warned) ? CORAL : i == 1 ? MINT : PAPER,
                    col - 9);
            hit(x, top, col, 35, () -> go(t));
        }
        int y = top + 41;
        box(LEFT, y, cw, 43, WIN);
        line(LEFT, y, 2, 43, MINT);
        var step = Guidance.next(c);
        txt(LEFT + 9, y + 6, "Сейчас · " + step.title(), MINT, cw - 115);
        wrap(LEFT + 9, y + 20, cw - 117, step.text(), PAPER, 2);
        var next = c.current();
        gold(w - 110, y + 12, 90, step.button(), this::guide);
        tip(LEFT, y, cw, 43, step.text() + "\nОткрыть нужный раздел");
        hit(LEFT, y, cw - 106, 43, this::guide);
        int half = (cw - 6) / 2;
        y += 49;
        for (int i = 0; i < 2; i++) {
            int x = LEFT + i * (half + 6);
            tile(x, y, half, 52);
            boolean works = i == 0 ? next != null : c.studying != null;
            String title =
                    i == 0
                            ? "СТРОЙКА  /  " + c.queue.size()
                            : "НАУКА  /  " + c.tech.size() + " из " + Tech.values().length;
            String subtitle =
                    i == 0
                            ? (works ? next.kind.title : "Выбрать чертёж")
                            : (works ? c.studying.title(c) : "Выбрать исследование");
            txt(x + 8, y + 7, title, MUTED, half - 16);
            int n = i == 0 ? (works ? next.buildDone : 0) : c.research;
            int d =
                    i == 0
                            ? (works ? Math.max(1, next.buildTotal) : 1)
                            : (works ? c.studying.points : 1);
            txt(x + 8, y + 22, subtitle, PAPER, half - (works ? 54 : 16));
            if (works) right(x + half - 8, y + 22, pct(n, d), MINT, 37);
            bar(x + 8, y + 39, half - 16, n, d, i == 0 ? GOLD : BLUE);
            if (over(x, y, half, 52)) edge(x, y, half, 52, MUTED);
            if (i == 0)
                hit(
                        x,
                        y,
                        half,
                        52,
                        () -> {
                            if (next == null) go(Tab.BUILD);
                            else choosePlot(next);
                        });
            else hit(x, y, half, 52, () -> go(Tab.LAB));
        }
        y += 59;
        txt(LEFT, y, "ПОСЛЕДНИЕ СОБЫТИЯ", GOLD, cw - 84);
        right(w - 11, y, "Журнал  >", SOFT, 78);
        hit(LEFT, y - 2, cw, end - y + 2, () -> go(Tab.LOG));
        y += 14;
        for (Entry item : c.journal) {
            if (y + 10 > end) break;
            txt(LEFT, y, time(item.when()), MUTED, 62);
            txt(LEFT + 62, y, item.text(), SOFT, cw - 64);
            y += 13;
        }
    }

    private void guide() {
        helping = false;
        var step = Guidance.next(c);
        switch (step.action()) {
            case SITE, BILL -> {
                var b = c.plot(step.id());
                if (b == null) return;
                choosePlot(b);
                if (step.action() == Guidance.Action.BILL) openSheet(b, false);
            }
            case PLAN -> select(Tab.BUILD, plans().indexOf(step.plan()));
            case PEOPLE -> go(Tab.PEOPLE);
            case JOB -> {
                selectPerson(step.id(), false);
                if (role.manage()) jobChoice = step.job().ordinal();
                else toast("Назначает глава или управляющий · Держава → Совет", true);
            }
            case TOOL -> {
                var p = c.person(step.id());
                if (p != null) profile(p, 2, 0);
            }
            case FOOD -> depot(1);
            case DEFEND -> go(Tab.DEFENSE);
            case SCIENCE -> go(Tab.LAB);
            case REQUESTS -> go(Tab.REQUESTS);
        }
    }

    private String contextTip() {
        if (inventorySheet)
            return "Это содержимое бочки конкретного рабочего здания. Забери предметы в мире по"
                    + " координатам внизу. Для рейсов на склад включи вывоз и назначь логиста.";
        if (sheetSite >= 0 || sheetPlan != null)
            return "Строка передаёт один вид из инвентаря. Кнопка «Со склада» собирает всё"
                    + " подходящее. Сначала поставь чертёж. Цифры в смете зависят от местности."
                    + " Закрепи её на экране для сбора материалов.";
        return switch (tab) {
            case HOME ->
                    "Зелёный блок показывает ближайшую задачу. Кнопка справа открывает нужное"
                        + " место. Нажми на показатели сверху, чтобы проверить население, доверие"
                        + " или гарнизон.";
            case MAP ->
                    "Выбери участок на карте, чтобы увидеть его состояние. Координаты входов"
                            + " помогают найти рабочие здания. Для управления строителями открой"
                            + " «Постройки».";
            case BUILD ->
                    "Нажми «Выбрать место». "
                            + BlueprintKeys.horizontal()
                            + " — сдвиг по взгляду. "
                            + BlueprintKeys.vertical()
                            + " — высота. "
                            + DominionClient.label(DominionClient.coordinates)
                            + " открывает ввод координат, "
                            + DominionClient.label(DominionClient.rotate)
                            + " поворачивает, "
                            + DominionClient.label(DominionClient.tablet)
                            + " ставит, "
                            + DominionClient.label(DominionClient.exit)
                            + " отменяет.";
            case PLOTS ->
                    "Нажми на стройку, открой смету и передай материалы. Если груз собран, подойди"
                        + " ко входу и доставь вручную либо дождись доставки. У дома фермера и"
                        + " лесопилки разметь участок двумя углами.";
            case PEOPLE ->
                    "Выбери жителя и нажми «Профессия». Зелёные характеристики показывают, что"
                        + " помогает работе. Открой карточку и вкладку «Снаряжение», чтобы выбрать"
                        + " инструмент.";
            case REQUESTS ->
                    "Выбери задачу и нажми «Беру на себя». Друг увидит твоё имя. Кнопка «Открыть»"
                        + " ведёт к работнику или смете. После выполнения заявка исчезнет сама.";
            case STOCK ->
                    "Открой ячейки и перенеси предметы с Shift. Во вкладке «Еда» — ящик припасов"
                        + " ратуши, во вкладке «Казна» — монеты. Чтобы положить одну стопку, возьми"
                        + " её в руку.";
            case LAB ->
                    "Построй научный центр и назначь учёного. Выбери доступную тему. Требования и"
                        + " причина блокировки видны справа. Военные исследования требуют штаба.";
            case DEFENSE ->
                    "Построй казармы, назначь бойцов и выбери приказ. Дозорный с башни или"
                        + " разведчик может предупредить о налёте. Проверь оружие через карточку"
                        + " бойца.";
            case RAID ->
                    "Подготовь хотя бы двух бойцов и отложи хлеб на складе. Проверь цель и риск"
                            + " потерь. Победа задержит развитие противника.";
            case FLEET ->
                    "Выбери машину и проверь требования. Нужны завод, инженер, материалы и горючее."
                            + " Экипаж обучается в казармах.";
            case POLICY ->
                    "Выбери указ слева. Справа указаны его последствия и кнопка принятия. Проверь,"
                            + " как меняются доверие и нагрузка на жителей.";
            case TEAM ->
                    "Пригласи игрока в совет. Друг открывает планшет и принимает приглашение. Роль"
                            + " «Управляющий» разрешает назначать профессии и забирать предметы из"
                            + " ячеек.";
            case LOG ->
                    "Здесь остаются сообщения о работах, расходах и происшествиях. Начни с самых"
                            + " свежих записей, затем проверь «Заявки» и нужную постройку.";
            case STATE ->
                    "Следи за просьбами и условиями победы. Предметы для договоров списываются со"
                            + " склада. Монеты берутся из казны, остаток платит покупатель.";
            case CIVIC ->
                    "Выбери службу или улучшение. Проверь требуемое здание и его уровень. В разделе"
                        + " работ можно разметить дорогу либо выровнять участок выбранным блоком.";
            case ORDERS ->
                    "Выдели бойцов, выбери строй и задай приказ. Если нужна точка в мире, наведи"
                            + " прицел и подтверди клавишей "
                            + DominionClient.label(DominionClient.tablet)
                            + ".";
            case OPS ->
                    "Проверь бригады и назначение заказов. Резерв защищает хлеб от продажи и"
                            + " походов. Для общей трапезы потребуется запас сверх резерва.";
            case CITIES ->
                    "Выбери город перед приказом. У каждого поселения свой склад и своя казна. В"
                            + " караване проверь город назначения, товар и количество.";
        };
    }

    private void help() {
        String[] topics = {"Этот экран", "Начало", "Рабочие", "Предметы", "Вместе"};
        int cell = cw / topics.length;
        for (int i = 0; i < topics.length; i++) {
            int t = i;
            on(LEFT + i * cell, TOP - 5, cell - 3, topics[i], i == helpTopic, () -> helpTopic = t);
        }
        scroller = n -> helpTopic = Math.clamp(helpTopic + n, 0, topics.length - 1);
        var step = Guidance.next(c);
        int y = TOP + 21, x = LEFT + 10, inner = cw - 20;
        String heading, body, link;
        Runnable action;
        switch (helpTopic) {
            case 1 -> {
                heading = "Первый день · ратуша и хижина";
                body =
                        "1. В «Жителях» выбери свободного человека и назначь строителем. Дай"
                            + " деревянный топор.\n"
                            + "2. Открой «Постройки» → «Ратуша» → «Смета». Передай блоки или помоги"
                            + " на месте.\n"
                            + "3. После ратуши разметь хижину строителя. Затем построй жилой дом и"
                            + " дом фермера.";
                link = "К жителям";
                action = () -> go(Tab.PEOPLE);
            }
            case 2 -> {
                heading = "Место работы и инструмент";
                body =
                        "Построй рабочее здание, выбери профессию. ПКМ по жителю открывает"
                                + " карточку. Shift + ПКМ с инструментом выдаёт его, пустой рукой"
                                + " открывает вещи.\n"
                                + "Шахтёр роет сам. Лес и посевы → «Участок». Два угла клавишей "
                                + DominionClient.label(DominionClient.tablet)
                                + ". Для доставки включи вывоз и назначь логиста.";
                link = "К постройкам";
                action = () -> go(Tab.PLOTS);
            }
            case 3 -> {
                heading = "Склад, рабочие бочки и монеты";
                body =
                        "Shift + ПКМ по бочке склада открывает ячейки, по бочке ратуши — казну. Для"
                            + " покупки сначала тратятся монеты из казны, затем из кармана.\n"
                            + "«Склад → Еда» открывает ящик припасов ратуши. Без столовой его"
                            + " пополняет логист. Чтобы угостить голодного жителя, брось ему еду"
                            + " под ноги.";
                link = "На склад";
                action = () -> depot(0);
            }
            case 4 -> {
                heading = "Один город для всей команды";
                body =
                        "Открой «Держава» → «Совет» и пригласи друга. Он принимает приглашение"
                                + " через "
                                + DominionClient.label(DominionClient.tablet)
                                + ". Дай ему роль управляющего для доступа к складу. Раздел"
                                + " «Заявки» показывает, кому чего не хватает. Возьмите разные"
                                + " задачи, чтобы не носить одни и те же материалы.";
                link = "В совет";
                action = () -> go(Tab.TEAM);
            }
            default -> {
                heading =
                        "Как пользоваться · "
                                + (sheetSite >= 0 || sheetPlan != null
                                        ? inventorySheet ? "Бочка" : "Смета"
                                        : tab.label);
                body = contextTip();
                link = "Заявки · " + requests().size();
                action = () -> go(Tab.REQUESTS);
            }
        }
        int next = end - 95;
        tile(LEFT, y, cw, next - y - 5);
        txt(x, y + 9, heading, GOLD, inner);
        wrap(x, y + 25, inner, body, PAPER, Math.max(1, (next - y - 31) / 11));
        box(LEFT, next, cw, 65, WIN);
        line(LEFT, next, 2, 65, MINT);
        txt(x, next + 8, "Сейчас · " + step.title(), MINT, inner - 99);
        gold(w - 110, next + 5, 90, step.button(), this::guide);
        wrap(x, next + 29, inner, step.text(), PAPER, 3);
        btn(LEFT, end - 22, 92, "‹  Назад", () -> helping = false);
        btn(LEFT + 96, end - 22, cw - 230, link, action);
        btn(w - 141, end - 22, 130, "Карта города", () -> go(Tab.MAP));
    }

    private Side rows(String title, List<Row> entries, String action, Runnable run) {
        int x = LEFT, y = TOP + 21, width = Math.min(193, cw * 39 / 100), size = entries.size();
        int room = end - y - (action == null ? 0 : 24);
        int count = Math.max(1, room / 25), row = Math.min(31, room / count);
        index = Math.clamp(index, 0, Math.max(0, size - 1));
        scroll = Math.clamp(scroll, 0, Math.max(0, size - count));
        if (index < scroll) scroll = index;
        if (index >= scroll + count) scroll = index - count + 1;
        txt(x, TOP, title, PAPER, width - 6);
        if (size > 0) {
            scroller =
                    n -> {
                        int prev = index;
                        index = Math.clamp(index + n, 0, size - 1);
                        if (index != prev) {
                            jobChoice = detail = -1;
                            selectedUser = null;
                            armed = "";
                        }
                    };
            right(w - 61, TOP, (index + 1) + " / " + size, MUTED, 62);
            btn(w - 55, TOP - 6, 20, "<", index == 0 ? null : () -> scroller.accept(-1));
            btn(w - 32, TOP - 6, 20, ">", index == size - 1 ? null : () -> scroller.accept(1));
        }
        for (int i = scroll; i < Math.min(size, scroll + count); i++) {
            int j = i, yy = y + (i - scroll) * row;
            var r = entries.get(i);
            boolean current = index == i, hov = over(x, yy, width - 4, row - 2);
            box(x, yy, width - 4, row - 2, current ? SELECT : hov ? PRESS : PANEL);
            if (current) line(x, yy, 2, row - 2, MINT);
            int base = yy + (row - 20) / 2;
            txt(x + 7, base + 1, r.name, current ? PAPER : SOFT, width - 17);
            txt(x + 7, base + 12, r.meta, r.color, width - 17);
            hit(
                    x,
                    yy,
                    width - 3,
                    row - 2,
                    () -> {
                        if (index != j) {
                            jobChoice = detail = -1;
                            selectedUser = null;
                            armed = "";
                        }
                        index = j;
                    });
        }
        if (size > count) {
            line(x + width - 2, y, 2, room, ROW);
            line(
                    x + width - 2,
                    y + scroll * room / size,
                    2,
                    Math.max(5, count * room / size),
                    MINT);
        }
        if (action != null) btn(x, end - 20, width - 4, action, run);
        int sx = x + width + 4, sw = cw - width - 4;
        tile(sx, y, sw, end - y);
        return new Side(sx, y, sw, end - y);
    }

    private void title(Side s, String line1, String line2) {
        txt(s.pad(), s.y + 9, line1, PAPER, s.inner());
        txt(s.pad(), s.y + 23, line2, GOLD, s.inner());
        line(s.pad(), s.y + 38, s.inner(), 1, RULE);
    }

    private void issue(Side s, String why, String ok) {
        wrap(
                s.pad(),
                s.foot() - 26,
                s.inner(),
                why.isEmpty() ? ok : why,
                why.isEmpty() ? MINT : CORAL,
                2);
    }

    private net.minecraft.world.item.ItemStack stack(String name) {
        return new net.minecraft.world.item.ItemStack(Materials.item(name));
    }

    private String itemName(String name) {
        return stack(name).getHoverName().getString();
    }

    private void icons(int x, int y, int width, Map<String, Integer> counts) {
        int max = Math.max(2, width / 43), i = 0;
        for (var e : counts.entrySet()) {
            if (i == max - 1 && counts.size() > max) {
                txt(x + i * 43 + 1, y + 4, "+" + (counts.size() - i), MUTED, 41);
                break;
            }
            int off = x + i * 43;
            box(off, y - 2, 41, 20, INK);
            var stack = stack(e.getKey());
            g.item(stack, off + 1, y);
            txt(off + 19, y + 4, "" + e.getValue(), PAPER, 22);
            tip(off, y - 2, 41, 20, stack.getHoverName().getString() + " × " + e.getValue());
            i++;
        }
    }

    private void changeForm() {
        home = home.next();
        previews.remove(Kind.HOME);
        linesPage = 0;
    }

    private void mark(Kind k) {
        DominionClient.place(k, "", c.color, 0, 0, k == Kind.HOME ? home : HouseForm.SQUARE);
    }

    private Map<String, Integer> bill(Kind k) {
        return previews.computeIfAbsent(
                k,
                kind ->
                        Materials.list(
                                Architecture.plan(
                                        kind,
                                        1,
                                        0,
                                        false,
                                        c.color,
                                        c.hall().district(),
                                        kind == Kind.HOME ? home : HouseForm.SQUARE)));
    }

    private void openSheet(Building site, boolean inventory) {
        resetSheet();
        sheetSite = site.id;
        inventorySheet = inventory;
        if (!site.pending() && !inventory)
            sheetQuote =
                    Materials.quote(
                            minecraft.level,
                            site,
                            site.integrity < 100 || site.legacy
                                    ? site.tier
                                    : Math.min(5, site.tier + 1),
                            c.color);
    }

    private void materials() {
        var b = c.plot(sheetSite);
        if (b == null && sheetPlan == null) {
            resetSheet();
            return;
        }
        boolean order = b != null && b.pending() && !inventorySheet;
        boolean design = sheetPlan != null;
        var name = design ? sheetPlan.title : b.caption() + "   №" + b.id;
        var entries =
                design
                        ? bill(sheetPlan)
                        : inventorySheet ? b.inventory : order ? b.need : sheetQuote;
        if (entries == null) {
            resetSheet();
            return;
        }
        int total = entries.values().stream().mapToInt(Integer::intValue).sum();
        int x = LEFT, y = TOP + 43, colX = x + cw * (inventorySheet ? 62 : 46) / 100;
        int n = Math.max(1, (end - y - 36) / 22), pages = Math.max(1, (entries.size() + n - 1) / n);
        linesPage = Math.clamp(linesPage, 0, pages - 1);
        scroller = step -> linesPage = Math.clamp(linesPage + step, 0, pages - 1);
        txt(
                x,
                TOP,
                (inventorySheet ? "БОЧКА  /  " : "СМЕТА  /  ") + name,
                PAPER,
                cw - (inventorySheet ? 115 : 210));
        if (!inventorySheet) {
            boolean pinned = ConstructionHud.pinned(b, sheetPlan, home);
            btn(
                    w - 210,
                    TOP - 5,
                    90,
                    pinned ? "Снять с HUD" : "Закрепить",
                    pinned || !entries.isEmpty()
                            ? () -> {
                                ConstructionHud.toggle(b, sheetPlan, home, entries);
                                toast(
                                        pinned
                                                ? "Смета снята"
                                                : "Смета на экране · "
                                                        + DominionClient.label(DominionClient.page)
                                                        + " листать, "
                                                        + DominionClient.label(DominionClient.pin)
                                                        + " снять",
                                        false);
                            }
                            : null);
            tip(
                    w - 210,
                    TOP - 5,
                    90,
                    19,
                    "Показать на экране игры, сколько предметов есть в инвентаре и сколько остаётся"
                            + " принести.");
        }
        btn(w - 115, TOP - 5, 20, "‹", linesPage > 0 ? () -> linesPage-- : null);
        mid(w - 94, TOP, 58, (linesPage + 1) + " / " + pages, SOFT);
        btn(w - 32, TOP - 5, 20, "›", linesPage + 1 < pages ? () -> linesPage++ : null);
        txt(
                x,
                TOP + 16,
                inventorySheet
                        ? "Запас в рабочем здании. Чтобы забрать вещи, открой бочку."
                        : design
                                ? "Уровень I · "
                                        + c.hall().district().style.title
                                        + " · подсыпка грунта считается на участке."
                                : order
                                        ? "Осталось "
                                                + b.remaining()
                                                + " из "
                                                + total
                                                + " шт.  ·  Клик по строке передаёт этот вид из"
                                                + " рюкзака"
                                        : "Нужны только замены и новые блоки. Итог уточняется после"
                                                + " осмотра.",
                MUTED,
                cw);
        txt(x + 6, y - 12, "Предмет", MUTED, colX - x - 8);
        txt(
                colX,
                y - 12,
                inventorySheet ? "В бочке" : order ? "Сдано / нужно" : "Нужно",
                MUTED,
                89);
        if (!inventorySheet) {
            right(w - 79, y - 12, "Склад", MUTED, 54);
            right(w - 19, y - 12, "У тебя", MUTED, 54);
        }
        if (entries.isEmpty())
            mid(
                    x,
                    y + 21,
                    cw,
                    inventorySheet ? "Бочка пуста" : "Дополнительные предметы не требуются",
                    SOFT);
        int row = 0;
        for (var e : entries.entrySet()) {
            int off = row++ - linesPage * n;
            if (off < 0 || off >= n) continue;
            int yy = y + off * 22;
            String id = e.getKey();
            var icon = stack(id);
            int have = Materials.available(minecraft.player, id);
            int sent = order ? (b.sponsored ? e.getValue() : b.supplied.getOrDefault(id, 0)) : 0;
            int left = Math.max(0, e.getValue() - sent);
            boolean give =
                    order && role.build() && have > 0 && left > 0 && !minecraft.player.isCreative();
            box(x, yy, cw, 20, give && over(x, yy, cw, 20) ? PRESS : off % 2 == 0 ? ROW : PANEL);
            g.item(icon, x + 4, yy + 2);
            txt(x + 26, yy + 6, icon.getHoverName().getString(), PAPER, colX - x - 31);
            txt(
                    colX,
                    yy + 6,
                    (order ? sent + " / " : "") + e.getValue(),
                    left == 0 ? MINT : GOLD,
                    85);
            if (!inventorySheet) {
                int stored = c.stock.get(id);
                right(
                        w - 79,
                        yy + 6,
                        "" + stored,
                        stored >= left ? MINT : stored > 0 ? BLUE : MUTED,
                        54);
                right(w - 19, yy + 6, "" + have, have >= left ? MINT : SOFT, 54);
                tip(
                        x,
                        yy,
                        cw,
                        20,
                        icon.getHoverName().getString()
                                + " · не хватает "
                                + Math.max(0, left - have - stored)
                                + " шт. с учётом склада и рюкзака.");
            }
            if (give) {
                hit(x, yy, cw, 20, () -> send(new Intent("materials", b.id, 0, id)));
                tip(
                        x,
                        yy,
                        cw,
                        20,
                        "Передать · "
                                + icon.getHoverName().getString()
                                + " × "
                                + Math.min(have, left));
            }
        }
        btn(x, end - 23, 90, "Назад", this::resetSheet);
        if (inventorySheet) {
            txt(
                    x + 101,
                    end - 17,
                    b.bin == null ? "Здесь нет бочки" : "Бочка · " + b.bin.coords(),
                    SOFT,
                    cw - 103);
        } else if (design) {
            Kind k = sheetPlan;
            int offset = 95;
            if (k == Kind.HOME) {
                btn(x + offset, end - 23, 121, home.title + "   ›", this::changeForm);
                offset += 126;
            }
            gold(
                    x + offset,
                    end - 23,
                    cw - offset,
                    "Выбрать место",
                    role.build() && c.buildIssue(k).isEmpty() ? () -> mark(k) : null);
        } else if (order) {
            if (b.remaining() == 0)
                btn(
                        x + 95,
                        end - 23,
                        cw - 95,
                        b.delivery == Operations.DeliveryStage.READY
                                ? "Доставлено"
                                : "Доставить лично у входа",
                        b.delivery != Operations.DeliveryStage.READY && role.build()
                                ? () -> command("supply", b.id)
                                : null);
            else {
                int split = (cw - 100) / 2;
                int available =
                        entries.entrySet().stream()
                                .mapToInt(
                                        line ->
                                                Math.min(
                                                        c.stock.get(line.getKey()),
                                                        Math.max(
                                                                0,
                                                                line.getValue()
                                                                        - b.supplied.getOrDefault(
                                                                                line.getKey(), 0))))
                                .sum();
                boolean canSupply =
                        role.manage()
                                && Warehouse.nearby(minecraft.player, c)
                                && !minecraft.player.isSpectator();
                btn(
                        x + 95,
                        end - 23,
                        split,
                        "Со склада · " + available,
                        canSupply && available > 0 ? () -> command("stock_build", b.id) : null);
                tip(
                        x + 95,
                        end - 23,
                        split,
                        19,
                        !canSupply
                                ? "Доступно главе и управляющему в городе."
                                : available > 0
                                        ? "Списать только совпадающие предметы со склада в эту"
                                                + " смету."
                                        : "На складе нет недостающих материалов. Проверь породу"
                                                + " дерева и тип камня.");
                gold(
                        x + 100 + split,
                        end - 23,
                        cw - 100 - split,
                        minecraft.player.isCreative() ? "Творчество · всё" : "Из инвентаря",
                        role.build() ? () -> command("materials", b.id) : null);
                tip(
                        x + 100 + split,
                        end - 23,
                        cw - 100 - split,
                        19,
                        minecraft.player.isCreative()
                                ? "Завершить сбор материалов без списания."
                                : "Передать всё нужное из своего инвентаря. Для одного вида нажми"
                                        + " на строку.");
            }
        } else {
            String reason = c.upgradeIssue(b);
            gold(
                    x + 95,
                    end - 23,
                    cw - 95,
                    reason.isEmpty()
                            ? (b.legacy
                                    ? "Обновить старое здание"
                                    : b.integrity < 100 ? "Заказать ремонт" : "Заказать улучшение")
                            : reason,
                    reason.isEmpty() && role.build() ? () -> command("upgrade", b.id) : null);
        }
    }

    private void build() {
        var list = plans();
        var rows = new ArrayList<Row>();
        for (var k : list) {
            String issue = c.buildIssue(k);
            rows.add(
                    new Row(
                            k.title,
                            k.size()
                                    + "  ·  "
                                    + (k.era > c.era()
                                            ? "Эпоха " + Tech.ROMAN[k.era]
                                            : issue.isEmpty() ? "Доступно" : "Условие"),
                            issue.isEmpty() ? MINT : k.era > c.era() ? MUTED : GOLD));
        }
        var s =
                rows(
                        "ЧЕРТЕЖИ",
                        rows,
                        "Очередь  ·  " + c.queue.size(),
                        () -> {
                            go(Tab.PLOTS);
                            queueOnly = !c.queue.isEmpty();
                        });
        Kind k = list.get(index);
        String why = c.buildIssue(k);
        title(s, k.title, "Граница V · " + k.size() + "   /   " + c.hall().district().style.title);
        int x = s.pad(), y = s.y + 46, u = s.inner();
        if (k == Kind.HOME) btn(x, y + 3, u, "Форма · " + home.title + "   ›", this::changeForm);
        else wrap(x, y, u, k.hint(c), SOFT, 3);
        var bill = bill(k);
        icons(x, y + 37, u, bill);
        btn(
                x,
                y + 61,
                u,
                "Смета  ·  " + bill.size() + " видов",
                () -> {
                    resetSheet();
                    sheetPlan = k;
                });
        if (s.height > 246) {
            txt(
                    x,
                    y + 92,
                    "Всего  ·  "
                            + bill.values().stream().mapToInt(Integer::intValue).sum()
                            + " шт.",
                    PAPER,
                    u);
            wrap(
                    x,
                    y + 108,
                    u,
                    "Подсыпка и расчистка зависят от места. Строитель подготовит площадку.",
                    MUTED,
                    3);
        }
        issue(s, why, "Можно разметить участок до сбора материалов.");
        gold(x, s.foot(), u, "Выбрать место", role.build() && why.isEmpty() ? () -> mark(k) : null);
    }

    private void constructionPlan(Building b) {
        int x = LEFT + 9, u = cw - 18;
        int top = TOP + 18;
        txt(
                LEFT,
                TOP,
                "ПЛАН  №" + b.id + "   /   " + b.kind.title + "  " + Tech.ROMAN[b.target],
                PAPER,
                cw - 80);
        right(w - 13, TOP, b.constructionPercent() + "%", MINT, 70);
        tile(LEFT, top, cw, 70);
        txt(x, top + 7, "Блоки · " + b.buildDone + " из " + b.buildTotal, SOFT, u / 2);
        right(x + u, top + 7, "Вход · " + b.door().coords(), GOLD, u / 2 - 3);
        bar(x, top + 21, u, b.buildDone, b.buildTotal, MINT);
        wrap(x, top + 33, u, b.kind.hint(c), PAPER, 3);
        int y = top + 76;
        tile(LEFT, y, cw, end - y - 27);
        Job job = SiteBoard.job(b.kind);
        Person best = SiteBoard.candidate(c, job);
        if (job != null) {
            txt(x, y + 8, "Профессия · " + job.title, GOLD, u);
            txt(x, y + 23, "Важны · " + SiteBoard.stats(job), SOFT, u);
            if (best != null) {
                var keys = Stats.forJob(job);
                txt(x, y + 39, "Лучший из свободных · " + best.displayName(), MINT, u);
                txt(
                        x,
                        y + 54,
                        keys[0].title
                                + " "
                                + best.stat(keys[0])
                                + "/10     "
                                + keys[1].title
                                + " "
                                + best.stat(keys[1])
                                + "/10",
                        PAPER,
                        u);
                tip(
                        x,
                        y + 36,
                        u,
                        32,
                        "Сравниваем сумму двух характеристик. При равной сумме выбираем более"
                                + " опытного. "
                                + Stats.guide(best, job, c.traditional));
                txt(x, y + 69, Stats.output(best, job), SOFT, u);
            } else
                wrap(
                        x,
                        y + 42,
                        u,
                        "Свободных кандидатов пока нет. Прими жителя или освободи занятого"
                                + " работника.",
                        MUTED,
                        3);
            if (end - y >= 131)
                txt(
                        x,
                        y + 87,
                        "Назначение через «Жители» после открытия рабочего места.",
                        MUTED,
                        u);
        } else {
            txt(x, y + 8, "Назначение и ход работ", GOLD, u);
            wrap(
                    x,
                    y + 24,
                    u,
                    b.kind == Kind.HALL && c.founding()
                            ? "Открой «Жители», назначь строителя и дай ему деревянный топор. Для"
                                    + " первой ратуши хижина не требуется."
                            : "Отдельная профессия здесь не требуется. Материалы и их количество"
                                    + " есть в смете.",
                    PAPER,
                    3);
            wrap(
                    x,
                    y + 62,
                    u,
                    b.issue.isEmpty() ? "Строитель работает на участке." : b.issue,
                    MINT,
                    2);
        }
        int cell = (cw - 8) / 3;
        btn(LEFT, end - 21, cell, "Постройка", () -> choosePlot(b));
        btn(
                LEFT + cell + 4,
                end - 21,
                cell,
                best != null ? "Кандидат" : "Жители",
                () -> {
                    if (best != null) profile(best, 0, 0);
                    else go(Tab.PEOPLE);
                });
        gold(
                LEFT + 2 * cell + 8,
                end - 21,
                cell,
                "Смета · " + b.remaining(),
                b.detailed ? () -> openSheet(b, false) : null);
    }

    private void fieldLinks(Building site) {
        boolean house = site.kind == Kind.FARM;
        var list =
                c.plots.stream()
                        .filter(b -> b.kind == (house ? Kind.FIELD : Kind.FARM))
                        .sorted(
                                Comparator.comparingInt(
                                        b ->
                                                (house
                                                                ? b.farmhouse == site.id
                                                                : site.farmhouse == b.id)
                                                        ? 0
                                                        : 1))
                        .toList();
        txt(LEFT, TOP, site.caption() + "  №" + site.id, GOLD, cw - 95);
        right(
                w - 13,
                TOP,
                house
                        ? "Поля  " + FarmLinks.count(c, site) + " / " + FarmLinks.capacity(site)
                        : "Назначение",
                MINT,
                92);
        int y = TOP + 17;
        tile(LEFT, y, cw, 47);
        wrap(
                LEFT + 8,
                y + 7,
                cw - 16,
                house
                        ? "Свои грядки работают сразу. Со II уровня каждый уровень открывает место"
                                + " для ещё одной фермы. Дай фермеру мотыгу. Урожай будет в бочке у"
                                + " дома."
                        : "Выбери дом фермера II уровня или выше. Его работники засеют поле и"
                              + " унесут урожай к себе. Свободное поле можно обрабатывать вручную.",
                PAPER,
                3);
        y += 52;
        int n = Math.max(1, (end - y - 24) / 36), pages = Math.max(1, (list.size() + n - 1) / n);
        fieldPage = Math.clamp(fieldPage, 0, pages - 1);
        if (list.isEmpty()) {
            wrap(
                    LEFT + 8,
                    y + 9,
                    cw - 16,
                    house
                            ? "Свободные участки появятся здесь, когда заложишь отдельную ферму."
                            : "Сначала построй дом фермера. Одна ферма не открывает профессию.",
                    SOFT,
                    3);
            gold(
                    LEFT + 8,
                    y + 48,
                    Math.min(190, cw - 16),
                    house ? "Чертёж фермы" : "Чертёж дома фермера",
                    () -> {
                        Kind k = house ? Kind.FIELD : Kind.FARM;
                        go(Tab.BUILD);
                        mark(k);
                    });
        }
        for (int i = 0; i < n && i + n * fieldPage < list.size(); i++) {
            var other = list.get(i + n * fieldPage);
            var home = house ? site : other;
            var field = house ? other : site;
            boolean linked = field.farmhouse == home.id;
            String issue = FarmLinks.issue(c, home, field, !linked);
            int row = y + 36 * i;
            int wid = Math.min(105, cw / 3);
            int label = cw - wid - 20;
            tile(LEFT, row, cw, 33);
            txt(
                    LEFT + 7,
                    row + 6,
                    other.caption() + " №" + other.id + "   ·   " + other.door().coords(),
                    linked ? MINT : PAPER,
                    label);
            String state = linked ? "Привязано" : issue.isEmpty() ? "Можно привязать" : issue;
            if (!house)
                state += "  ·  " + FarmLinks.count(c, home) + "/" + FarmLinks.capacity(home);
            if (!role.manage()) state += "  ·  нет прав";
            txt(LEFT + 7, row + 19, state, linked ? MINT : issue.isEmpty() ? SOFT : GOLD, label);
            tip(
                    LEFT + 5,
                    row + 3,
                    label,
                    27,
                    other.caption()
                            + " · Вход "
                            + other.door().coords()
                            + " · "
                            + state
                            + ". Нажми, чтобы перейти к постройке.");
            hit(LEFT + 5, row + 3, label, 27, () -> choosePlot(other));
            on(
                    LEFT + cw - wid - 6,
                    row + 7,
                    wid,
                    linked ? "Отвязать" : "Привязать",
                    linked,
                    role.manage() && issue.isEmpty()
                            ? () ->
                                    send(
                                            new Intent(
                                                    "field",
                                                    home.id,
                                                    field.id,
                                                    linked ? "detach" : "attach"))
                            : null);
        }
        btn(LEFT, end - 21, Math.min(cw - 135, 135), "К постройке", () -> choosePlot(site));
        btn(LEFT + cw - 123, end - 21, 31, "<", fieldPage > 0 ? () -> fieldPage-- : null);
        txt(LEFT + cw - 85, end - 15, (fieldPage + 1) + " / " + pages, SOFT, 52);
        btn(LEFT + cw - 31, end - 21, 31, ">", fieldPage + 1 < pages ? () -> fieldPage++ : null);
    }

    private void plots() {
        List<Building> view =
                queueOnly
                        ? c.queue.stream().map(c::plot).filter(Objects::nonNull).toList()
                        : c.plots;
        if (detail != -1) {
            Building focus = c.plot(detail);
            if (focus != null && view.contains(focus)) index = view.indexOf(focus);
        }
        List<Row> items = new ArrayList<>();
        for (var b : view) {
            String meta =
                    b.pending()
                            ? (b.repairing ? "Ремонт" : "Стройка")
                                    + "  "
                                    + b.constructionPercent()
                                    + "%"
                            : b.percent() + "   ·   " + b.origin.x() + "  " + b.origin.z();
            items.add(
                    new Row(
                            b.caption(),
                            meta,
                            b.pending() ? GOLD : b.integrity < 75 ? CORAL : MUTED));
        }
        var s =
                rows(
                        queueOnly ? "ОЧЕРЕДЬ" : "ПОСТРОЙКИ",
                        items,
                        queueOnly ? "Все участки" : "Очередь  ·  " + c.queue.size(),
                        () -> {
                            queueOnly = !queueOnly;
                            index = scroll = 0;
                            detail = -1;
                        });
        int x = s.pad(), u = s.inner(), y = s.y + 49;
        if (view.isEmpty()) {
            title(s, "Очередь пуста", "Строители свободны");
            btn(x, y, u, "Выбрать чертёж", () -> go(Tab.BUILD));
            return;
        }
        Building b = view.get(index);
        detail = b.id;
        title(s, b.caption(), "Участок " + b.id + "   /   " + b.origin.coords());
        y = s.y + 46;
        int half = (u - 4) / 2;
        if (b.kind == Kind.HALL && c.awaitingHall()) {
            wrap(
                    x,
                    y,
                    u,
                    "Выбери участок в пределах 64 блоков. Жители и их вещи сохранены. Для смены"
                            + " стиля нажимай Shift + "
                            + DominionClient.label(DominionClient.rotate)
                            + ".",
                    PAPER,
                    6);
            gold(
                    x,
                    s.foot(),
                    u,
                    "Выбрать новое место",
                    role == Office.LEADER ? () -> mark(Kind.HALL) : null);
            return;
        }
        if (b.pending()) {
            txt(
                    x,
                    y,
                    (b.repairing ? "Ремонт" : "Уровень " + Tech.ROMAN[b.target])
                            + "   ·   "
                            + b.constructionPercent()
                            + "%"
                            + "   /   Заказ "
                            + (1 + c.queue.indexOf(b.id)),
                    PAPER,
                    u);
            bar(x, y + 13, u, b.buildDone, Math.max(1, b.buildTotal), MINT);
            tip(
                    x,
                    y - 2,
                    u,
                    21,
                    "Установлено блоков · "
                            + b.buildDone
                            + " из "
                            + b.buildTotal
                            + ". Расчистка и временное ограждение учитываются отдельно.");
            hit(x, y - 2, u, 21, () -> boardId = b.id);
            tip(
                    x,
                    y - 2,
                    u,
                    21,
                    "Открыть план и подобрать работника."
                            + (b.board == null
                                    ? " Строитель поставит стенд у входа."
                                    : " Стенд · " + b.board.coords()));
            String activity =
                    !b.issue.isEmpty()
                            ? b.issue
                            : c.sleeping()
                                    ? "Работы приостановлены до утра"
                                    : c.count(Job.BUILDER) == 0
                                            ? "Назначь строителя в разделе «Жители»"
                                            : c.people.stream()
                                                            .noneMatch(
                                                                    p ->
                                                                            p.job == Job.BUILDER
                                                                                    && !p.toolId
                                                                                            .isEmpty())
                                                    ? "Выдай строителю топор"
                                                    : "Работы на площадке";
            wrap(x, y + 23, u, activity, b.issue.isEmpty() ? SOFT : GOLD, 2);
            if (b.detailed) {
                icons(x, y + 50, u, b.need);
                gold(
                        x,
                        s.foot() - 48,
                        u,
                        "Смета  ·  "
                                + (b.remaining() > 0
                                        ? "осталось " + b.remaining() + " шт."
                                        : "всё собрано"),
                        () -> openSheet(b, false));
            } else {
                txt(x, y + 48, b.paid.label(), SOFT, u);
                btn(
                        x,
                        s.foot() - 48,
                        u,
                        "Доставить вручную",
                        role.build() ? () -> command("supply", b.id) : null);
            }
            if (s.height > 265)
                txt(x, y + 81, "Снято · " + b.cleared + "    Подсыпано · " + b.filled, SOFT, u);
            if (c.founding())
                btn(x, s.foot() - 24, u, "Назначение и инструменты", () -> go(Tab.PEOPLE));
            else
                btn(
                        x,
                        s.foot() - 24,
                        u,
                        "Строить первым",
                        role.build() && c.queue.indexOf(b.id) > 0
                                ? () -> command("priority", b.id)
                                : null);
            btn(x, s.foot(), half, "Заявки", () -> go(Tab.REQUESTS));
            btn(
                    x + half + 4,
                    s.foot(),
                    u - half - 4,
                    "Отменить",
                    role.build()
                                    && (!c.founding() || role == Office.LEADER)
                                    && b.progress == 0
                                    && b.placed == 0
                                    && b.cleared + b.filled + b.dismantled == 0
                            ? () ->
                                    confirm(
                                            "cancel" + b.id,
                                            "отменить стройку и вернуть материалы",
                                            () -> command("cancel", b.id))
                            : null);
            return;
        }
        String design = b.kind == Kind.HOME && !b.legacy ? b.form.title : b.district().style.title;
        String stats = "Прочность  " + b.condition();
        txt(x, y, stats, PAPER, u);
        if (b.structureBlocks > 0)
            bar(x, y + 12, u, b.presentBlocks, b.structureBlocks, b.integrity >= 50 ? MINT : CORAL);
        else bar(x, y + 12, u, b.integrity, 100, b.integrity >= 50 ? MINT : CORAL);
        tip(
                x,
                y,
                u,
                17,
                design
                        + " · "
                        + stats
                        + (b.structureBlocks == 0
                                ? " · подойди для проверки"
                                : " блоков. Не хватает "
                                        + (b.structureBlocks - b.presentBlocks)
                                        + "."));
        boolean zone = b.kind == Kind.MILL || b.kind == Kind.FARM || b.kind == Kind.FIELD;
        boolean hauls =
                b.kind == Kind.FISHERY
                        || b.kind == Kind.COWSHED
                        || b.kind == Kind.SHEEPFOLD
                        || b.kind == Kind.COOP
                        || b.kind == Kind.MILL
                        || b.kind == Kind.MINE
                        || b.kind == Kind.FARM;
        boolean shelter = b.kind == Kind.HALL || b.kind == Kind.HOME;
        String note = b.effect().isEmpty() ? b.kind.hint(c) : b.effect();
        if (b.kind == Kind.BUILDER)
            note = "Материалы положи на полку. Топор выдавай строителю лично.";
        if (b.kind == Kind.CANTEEN)
            note =
                    "Поваров · "
                            + c.count(Job.COOK)
                            + "    Очередь · "
                            + c.mealLine.size()
                            + (c.portions == 0 ? "    Нужны продукты" : "    Продукты в бочке");
        if (zone && b.zoneStart != null)
            note =
                    "Участок · "
                            + (Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1)
                            + "×"
                            + (Math.abs(b.zoneEnd.z() - b.zoneStart.z()) + 1)
                            + " от "
                            + b.zoneStart.x()
                            + " / "
                            + b.zoneStart.z()
                            + " · семена в бочку дома";
        if (b.kind == Kind.MILL)
            note =
                    (b.zoneStart == null
                                    ? "Задай участок"
                                    : "Участок "
                                            + (Math.abs(b.zoneEnd.x() - b.zoneStart.x()) + 1)
                                            + "×"
                                            + (Math.abs(b.zoneEnd.z() - b.zoneStart.z()) + 1))
                            + " · посадка · "
                            + c.hall().timber.planting();
        if (b.legacy) note = "Старый проект · обнови через смету, уровень сохранится.";
        wrap(x, y + 21, u, note, GOLD, 2);
        if (b.kind == Kind.GATE)
            btn(
                    x,
                    y + 48,
                    u,
                    b.closed ? "Открыть ворота" : "Закрыть ворота",
                    role.army() || role.build() ? () -> command("gate", b.id) : null);
        else if (shelter)
            on(
                    x,
                    y + 48,
                    u,
                    c.fallbackShelter == b.id
                            ? "Запасное укрытие · да"
                            : "Сделать запасным укрытием",
                    c.fallbackShelter == b.id,
                    role.manage() && b.active() ? () -> command("shelter", b.id) : null);
        else if (zone) {
            int zx = b.kind == Kind.MILL ? x : x + half + 4,
                    zy = b.kind == Kind.FARM ? y + 71 : y + 48;
            int zw = b.kind == Kind.MILL ? half : u - half - 4;
            int space = zw - (b.zoneStart == null ? 0 : 22);
            gold(
                    zx,
                    zy,
                    space,
                    b.zoneStart == null ? "Участок" : "Изменить",
                    role.build() && b.active() && !b.pending()
                            ? () -> DominionClient.target("zone", b.id, 0, "")
                            : null);
            String selection = "Отметь два угла по X/Z. Высоту работник найдёт сам. ";
            tip(
                    zx,
                    zy,
                    space,
                    19,
                    selection
                            + (b.kind == Kind.MILL
                                    ? "В бочку лесопилки нужны "
                                            + itemName(c.hall().timber.seed())
                                            + " × "
                                            + c.hall().timber.seedlings()
                                            + " на дерево."
                                    : "В бочку дома фермера положи семена пшеницы, свёклы, морковь"
                                          + " или картофель. Оставь место под воду."));
            if (b.zoneStart != null) {
                btn(
                        zx + space + 3,
                        zy,
                        19,
                        "×",
                        role.build() && b.active() && !b.pending()
                                ? () -> command("clear_zone", b.id)
                                : null);
                tip(zx + space + 3, zy, 19, 19, "Убрать разметку. Деревья и посевы останутся.");
            }
        }
        if (b.kind == Kind.FIELD || b.kind == Kind.FARM) {
            String label =
                    b.kind == Kind.FARM
                            ? "Поля · " + FarmLinks.count(c, b) + "/" + FarmLinks.capacity(b)
                            : b.farmhouse == 0 ? "Привязать к дому" : "Дом фермера №" + b.farmhouse;
            gold(
                    x,
                    y + 48,
                    half,
                    label,
                    () -> {
                        fieldsSite = b.id;
                        fieldPage = 0;
                    });
        }
        if (hauls) {
            int off = half + 4;
            on(
                    x + off,
                    y + 48,
                    u - off,
                    b.export ? "Вывоз · да" : "Вывоз · нет",
                    b.export,
                    role.manage() && b.active() ? () -> command("export", b.id) : null);
            tip(
                    x + off,
                    y + 48,
                    u - off,
                    19,
                    b.kind == Kind.FARM
                            ? "Логист несёт урожай повару. Пока столовой нет, он пополняет ящик"
                                    + " припасов в ратуше."
                            : "Логист отнесёт добычу на склад для пополнения запасов города. При"
                                    + " выключенном вывозе добыча останется в бочке.");
        }
        if (b.kind == Kind.BARRACKS) {
            var guards =
                    c.people.stream()
                            .filter(
                                    p ->
                                            p.job == Job.GUARD
                                                    && (p.workplace == b.id || p.workplace == 0))
                            .toList();
            var free = c.people.stream().filter(p -> p.job == Job.FREE).findFirst().orElse(null);
            gold(
                    x,
                    y + 48,
                    u,
                    guards.isEmpty()
                            ? "Назначить бойца"
                            : "Снаряжение  ·  " + guards.size() + " бойц.",
                    !guards.isEmpty()
                            ? () -> profile(guards.getFirst(), 2, b.id)
                            : role.manage() && free != null
                                    ? () -> {
                                        selectPerson(free.id, true);
                                        jobChoice = Job.GUARD.ordinal();
                                    }
                                    : null);
            tip(
                    x,
                    y + 48,
                    u,
                    19,
                    guards.isEmpty()
                            ? "Назначь жителя бойцом в этих казармах."
                            : "Передай оружие, щит, броню и боеприпасы из своего инвентаря.");
        }
        if (b.kind == Kind.BUILDER) {
            btn(x, y + 48, u, "Полка  ·  " + b.shelfCount + " шт.", () -> go(Tab.REQUESTS));
            tip(
                    x,
                    y + 48,
                    u,
                    19,
                    "Полка внутри хижины. Открой ПКМ. Вторая половина соединяется сбоку. Для первой"
                            + " хижины передай материалы из сметы.");
        }
        if (b.kind == Kind.CANTEEN) {
            btn(x, y + 48, u, "Общий обед", role.manage() ? () -> send("feast") : null);
            tip(
                    x,
                    y + 48,
                    u,
                    19,
                    "Положи хлеб или пшеницу в бочку. Повар выдаёт порции по очереди у стойки.");
        }
        if (b.kind == Kind.HALL)
            gold(x + half + 4, y + 71, u - half - 4, "Припасы", () -> depot(1));
        if (b.bin != null)
            btn(
                    x,
                    y + 71,
                    b.kind == Kind.HALL || b.kind == Kind.FARM ? half : u,
                    "Бочка   ·   "
                            + b.inventory.values().stream().mapToInt(Integer::intValue).sum()
                            + " шт.",
                    () -> openSheet(b, true));
        else if (!hauls
                && !shelter
                && b.kind != Kind.FIELD
                && b.kind != Kind.GATE
                && b.kind != Kind.BARRACKS) wrap(x, y + 53, u, b.kind.hint(c), SOFT, 3);
        String why = c.upgradeIssue(b);
        issue(s, why, "Открой смету перед заказом.");
        boolean canInspect = b.legacy || b.integrity < 100 || b.tier < 5;
        gold(
                x,
                s.foot(),
                u,
                b.legacy
                        ? "Обновить старый проект"
                        : b.integrity < 100
                                ? "Смета ремонта"
                                : b.tier == 5
                                        ? "Максимальный уровень"
                                        : "Смета улучшения до " + Tech.ROMAN[b.tier + 1],
                canInspect ? () -> openSheet(b, false) : null);
    }

    private void board() {
        var tasks = requests();
        List<Row> lines = new ArrayList<>();
        for (var e : tasks) {
            UUID actor = c.errands.get(e.id());
            String title = e.item().isBlank() ? e.title() : itemName(e.item()) + " × " + e.count();
            String hint =
                    actor == null
                            ? "Свободно"
                            : actor.equals(data.self())
                                    ? "Твоя заявка"
                                    : c.members.containsKey(actor)
                                            ? c.members.get(actor).name()
                                            : "Занято";
            lines.add(
                    new Row(
                            title,
                            hint,
                            actor == null ? GOLD : actor.equals(data.self()) ? MINT : SOFT));
        }
        var side =
                rows(
                        "ЗАЯВКИ  ·  " + tasks.size(),
                        lines,
                        "Перейти к участкам",
                        () -> go(Tab.PLOTS));
        if (tasks.isEmpty()) {
            title(side, "Задач пока нет", "Здесь работает весь совет");
            wrap(
                    side.pad(),
                    side.y + 53,
                    side.inner(),
                    "Появятся запросы на строительные материалы, инструменты, работников, еду и"
                            + " саженцы.",
                    SOFT,
                    5);
            return;
        }
        var e = tasks.get(index);
        int x = side.pad(), y = side.y + 47, u = side.inner();
        title(side, e.title(), e.note());
        var actor = c.errands.get(e.id());
        if (!e.item().isEmpty()) {
            g.item(stack(e.item()), x, y);
            txt(x + 22, y + 4, itemName(e.item()) + " × " + e.count(), PAPER, u - 23);
            txt(
                    x,
                    y + 22,
                    "В инвентаре · " + Materials.available(minecraft.player, e.item()),
                    SOFT,
                    u);
        }
        txt(
                x,
                y + 42,
                actor == null
                        ? "Никто не взял"
                        : actor.equals(data.self())
                                ? "Ты взял эту заявку"
                                : "Взял · "
                                        + (c.members.containsKey(actor)
                                                ? c.members.get(actor).name()
                                                : "участник"),
                actor == null ? GOLD : MINT,
                u);
        wrap(
                x,
                y + 60,
                u,
                "Заявка исчезнет сама после выполнения. Метка помогает договориться, кто чем"
                        + " занят.",
                SOFT,
                4);
        btn(
                x,
                side.foot() - 24,
                u,
                actor == null ? "Беру на себя" : "Освободить",
                role.build() && (actor == null || actor.equals(data.self()) || role.manage())
                        ? () -> send(new Intent("claim", actor == null ? 1 : 0, 0, e.id()))
                        : null);
        gold(
                x,
                side.foot(),
                u,
                "Открыть",
                () -> {
                    switch (e.link()) {
                        case PERSON -> {
                            var resident = c.person(e.target());
                            if (resident != null
                                    && (e.id().startsWith("gear") || e.id().startsWith("tool"))) {
                                profile(resident, 2, 0);
                                return;
                            }
                            go(Tab.PEOPLE);
                            detail = e.target();
                            if (e.id().startsWith("hire") && detail > 0) {
                                var post = c.plot(Integer.parseInt(e.id().substring(4)));
                                if (post != null && post.kind == Kind.HALL && c.founding())
                                    jobChoice = Job.BUILDER.ordinal();
                                else if (post != null)
                                    for (Job j : Job.values())
                                        if (j.post == post.kind) {
                                            jobChoice = j.ordinal();
                                            break;
                                        }
                            }
                        }
                        case PLAN -> select(Tab.BUILD, plans().indexOf(Kind.values()[e.target()]));
                        case SITE -> {
                            var b = c.plot(e.target());
                            if (b != null) {
                                choosePlot(b);
                                if (b.pending()) openSheet(b, false);
                            }
                        }
                    }
                });
    }

    private void profession(Person p) {
        var jobs =
                Arrays.stream(Job.values())
                        .filter(j -> !c.traditional || !j.post.modern())
                        .toList();
        var chosen = Job.values()[jobChoice];
        int columns = jobs.size() > 18 ? 4 : 3;
        int x = LEFT, y = TOP + 21, width = (cw - (columns - 1) * 4) / columns;
        txt(x, TOP, p.name + "   /   Выбор профессии", PAPER, cw);
        for (int i = 0; i < jobs.size(); i++) {
            int xx = x + (i % columns) * (width + 4), yy = y + (i / columns) * 22;
            var j = jobs.get(i);
            boolean active = j == chosen;
            String why = c.requirement(j);
            box(
                    xx,
                    yy,
                    width,
                    19,
                    active ? SELECT : over(xx, yy, width, 19) ? PRESS : why.isEmpty() ? ROW : BACK);
            if (active) edge(xx, yy, width, 19, MINT);
            mid(
                    xx + 2,
                    yy + 6,
                    width - 4,
                    j.title,
                    active ? MINT : j == p.job ? GOLD : why.isEmpty() ? PAPER : MUTED);
            hit(xx, yy, width, 19, () -> jobChoice = j.ordinal());
            tip(
                    xx,
                    yy,
                    width,
                    19,
                    Stats.guide(p, j, c.traditional) + "\n" + (why.isEmpty() ? j.hint : why));
        }
        y += ((jobs.size() + columns - 1) / columns) * 22 + 5;
        var stats = Stats.forJob(chosen);
        String stat =
                chosen == Job.FREE
                        ? "Снимет назначение"
                        : stats[0].title
                                + " "
                                + p.stat(stats[0])
                                + "    "
                                + stats[1].title
                                + " "
                                + p.stat(stats[1]);
        txt(x, y, stat + (chosen.military() ? "   /   3 хлеба" : ""), GOLD, cw);
        tip(x, y - 2, cw, 13, Stats.guide(p, chosen, c.traditional));
        if (end - y >= 64) {
            y += 13;
            txt(x, y, Stats.output(p, chosen), MINT, cw);
            tip(x, y - 2, cw, 13, Stats.guide(p, chosen, c.traditional));
        }
        String why = c.requirement(chosen);
        if (!p.toolId.isEmpty()) why = "Сначала забери инструмент.";
        else if (!p.bag.isEmpty()) why = "Дождись разгрузки или забери вещи жителя.";
        else if (!p.serving.isBlank() || c.mealLine.contains(p.id)) why = "Дождись конца обеда.";
        else if (!p.ready()) why = "Житель сейчас занят.";
        wrap(
                x,
                y + 14,
                cw,
                why.isEmpty() ? chosen.hint : why,
                why.isEmpty() ? SOFT : CORAL,
                Math.max(1, (end - 27 - y - 14) / 11));
        btn(x, end - 21, cw / 3, "Назад", () -> jobChoice = -1);
        gold(
                x + cw / 3 + 5,
                end - 21,
                cw - cw / 3 - 5,
                chosen == p.job ? "Текущая профессия" : "Назначить · " + chosen.title,
                role.manage() && why.isEmpty() && chosen != p.job
                        ? () -> {
                            send(new Intent("profession", p.id, chosen.ordinal(), ""));
                            jobChoice = -1;
                            biography = false;
                        }
                        : null);
    }

    private void people() {
        List<Row> ls = new ArrayList<>();
        if (detail != -1) {
            var person = c.person(detail);
            if (person != null) index = c.people.indexOf(person);
            else jobChoice = -1;
        }
        for (var p : c.people)
            ls.add(
                    new Row(
                            p.displayName(),
                            p.job.title
                                    + "  ·  "
                                    + (p.ready() ? Tech.ROMAN[p.skill()] : p.status()),
                            p.ready() ? MUTED : GOLD));
        var s =
                rows(
                        "ЖИТЕЛИ  " + c.people.size() + "/" + c.capacity(),
                        ls,
                        "Принять жителя",
                        role.manage() ? () -> send("hire") : null);
        int x = s.pad(), u = s.inner(), y = s.y + 8;
        tip(
                LEFT,
                end - 20,
                x - LEFT - 16,
                20,
                c.people.size() < 3
                        ? "Помощь после потерь бесплатна"
                        : "Потребуется 8 хлеба и 5 монет. Нужна свободная кровать.");
        if (c.people.isEmpty()) {
            title(s, "Поселение опустело", "Пригласи переселенцев");
            return;
        }
        var p = c.people.get(index);
        detail = p.id;
        var id =
                Dominion.id(
                        "textures/entity/citizen/" + (Job.FREE.outfit() * 100 + p.look) + ".png");
        var pipeline = net.minecraft.client.gui.GuiPipeline.TEXTURED;
        box(x, y, 28, 28, INK);
        for (int off : new int[] {8, 40})
            g.blit(pipeline, id, x + 2, y + 2, off, 8, 24, 24, 8, 8, 128, 64);
        txt(x + 36, y + 3, p.displayName(), PAPER, u - 37);
        txt(x + 36, y + 17, p.job.title + "  ·  ур. " + p.skill(), GOLD, u - 37);
        y += 35;
        int split = (u - 4) / 2;
        int third = (u - 6) / 3;
        on(x, y, third, "Работа", !biography, () -> biography = false);
        on(x + third + 3, y, third, "Данные", biography, () -> biography = true);
        btn(
                x + 2 * third + 6,
                y,
                u - 2 * third - 6,
                p.job.military() ? "Снаряж." : "Досье",
                () -> profile(p, p.job == Job.GUARD ? 2 : 0, 0));
        tip(
                x + 2 * third + 6,
                y,
                u - 2 * third - 6,
                19,
                "Карточка жителя, настроение, отношения и снаряжение");
        y += 26;
        String status = p.status();
        txt(x, y, status, p.ready() ? MINT : GOLD, u);
        if (biography) {
            txt(
                    x,
                    y + 15,
                    "Здоровье  " + (int) Math.ceil(p.health) + "/20     Силы  " + p.energy + "%",
                    PAPER,
                    u);
            bar(x, y + 27, u, (int) Math.ceil(p.health), 20, p.health > 8 ? MINT : CORAL);
            String home =
                    p.home == c.hall().id ? "Ратуша" : p.home == 0 ? "Нет места" : "Дом №" + p.home;
            txt(
                    x,
                    y + 37,
                    home + "   ·   " + p.age(c.clock) + " лет   ·   " + p.temper().title,
                    SOFT,
                    u);
            txt(
                    x,
                    y + 51,
                    p.trait().title
                            + "   ·   Опыт "
                            + p.xp
                            + (p.job.military() ? "   Победы " + p.kills : ""),
                    GOLD,
                    u);
            tip(x, y + 50, u, 12, p.trait().hint);
            int i = 0;
            for (var stat : Stats.values()) {
                txt(
                        x + (i % 2) * (split + 3),
                        y + 66 + i / 2 * 12,
                        stat.title + " " + p.stat(stat),
                        p.job != Job.FREE && java.util.List.of(Stats.forJob(p.job)).contains(stat)
                                ? MINT
                                : SOFT,
                        split);
                tip(
                        x + (i % 2) * (split + 3),
                        y + 66 + i / 2 * 12,
                        split,
                        12,
                        stat.explain(p, c.traditional));
                i++;
            }
            if (s.foot() - y >= 147)
                wrap(
                        x,
                        y + 109,
                        u,
                        p.memory.isBlank() ? "Новых воспоминаний нет" : p.memory,
                        MUTED,
                        Math.min(3, (s.foot() - y - 111) / 11));
        } else {
            txt(
                    x,
                    y + 14,
                    p.pos == null
                            ? "Путь в город"
                            : "Позиция  ·  " + p.pos.coords() + "   /   " + p.energy + "% сил",
                    SOFT,
                    u);
            var post = c.plot(p.workplace);
            var posts =
                    c.plots.stream()
                            .filter(
                                    b ->
                                            b.kind == p.job.post
                                                    && (b.active() || p.job == Job.BUILDER))
                            .toList();
            if (p.job == Job.FREE) {
                wrap(
                        x,
                        y + 37,
                        u,
                        c.founding()
                                ? "Назначь строителя и дай ему деревянный топор. Для первой ратуши"
                                        + " хижина не требуется."
                                : c.plots.stream().noneMatch(b -> b.kind == Kind.BUILDER)
                                        ? "Сначала разметь хижину строителя в «Чертежах». Затем"
                                                + " назначь жителя и передай ему деревянный топор."
                                        : "Выбери профессию внизу. На скорость влияют"
                                                + " характеристики, опыт и рабочее здание.",
                        SOFT,
                        5);
            } else {
                String label =
                        post == null ? "Нет рабочего места" : post.caption() + "  №" + post.id;
                if (posts.size() <= 1) txt(x, y + 30, label, GOLD, u);
                else {
                    btn(
                            x,
                            y + 27,
                            u,
                            label + "   ›",
                            role.manage()
                                    ? () ->
                                            send(
                                                    new Intent(
                                                            "workplace",
                                                            p.id,
                                                            posts.get(
                                                                            (posts.indexOf(post)
                                                                                            + 1)
                                                                                    % posts.size())
                                                                    .id,
                                                            ""))
                                    : null);
                    tip(x, y + 27, u, 19, "Переключить место работы");
                }
                int yy = y + 49;
                if (!Tools.required(p.job).isBlank()) {
                    int level = Tools.limit(post, p.job);
                    if (p.toolId.isEmpty()) {
                        txt(x, yy + 4, Tools.describe(p.job, level), GOLD, u);
                    } else {
                        g.item(stack(p.toolId), x, yy - 2);
                        txt(
                                x + 22,
                                yy + 3,
                                itemName(p.toolId) + "   " + p.durability + "/" + p.maxDurability,
                                PAPER,
                                u - 23);
                    }
                    int slot = Tools.suggest(minecraft.player, p.job, level);
                    var suggested =
                            slot < 0
                                    ? net.minecraft.world.item.ItemStack.EMPTY
                                    : minecraft.player.getInventory().getItem(slot);
                    String token = Tools.descriptor(suggested);
                    int pick = split - 25;
                    btn(
                            x,
                            yy + 19,
                            pick,
                            p.toolId.isEmpty() ? (slot < 0 ? "Подбор" : "Выдать") : "Забрать",
                            role.manage()
                                    ? () -> {
                                        if (!p.toolId.isEmpty())
                                            send(new Intent("tool", p.id, 1, ""));
                                        else if (slot < 0) profile(p, 2, 0);
                                        else send(new Intent("tool", p.id, slot + 2, token));
                                    }
                                    : null);
                    tip(
                            x,
                            yy + 19,
                            pick,
                            19,
                            p.toolId.isEmpty()
                                    ? slot < 0
                                            ? "Посмотреть требования и предметы в инвентаре"
                                            : suggested.getHoverName().getString()
                                                    + " · ячейка "
                                                    + (slot + 1)
                                                    + ". В первую очередь выбирается подходящий"
                                                    + " предмет в руке."
                                    : "Вернуть инструмент с оставшейся прочностью.");
                    btn(x + pick + 3, yy + 19, 22, "…", () -> profile(p, 2, 0));
                    tip(
                            x + pick + 3,
                            yy + 19,
                            22,
                            19,
                            "Выбрать или заменить инструмент из инвентаря");
                } else if (p.job.military()) {
                    String need = p.gear.need(c, p.job);
                    txt(
                            x,
                            yy + 3,
                            need.isEmpty()
                                    ? p.gear.weapon().title
                                            + " · "
                                            + p.gear.namesForArmor()
                                            + " / 4 доспехов"
                                    : "Выдай · " + need,
                            need.isEmpty() ? GOLD : CORAL,
                            u);
                    btn(x, yy + 19, split, "Оснастить", () -> profile(p, 2, 0));
                } else if (p.job == Job.COOK)
                    txt(
                            x,
                            yy + 3,
                            "В очереди · "
                                    + c.mealLine.size()
                                    + (c.portions == 0 ? " · Нужна еда" : " · Есть продукты"),
                            GOLD,
                            u);
                else if (p.job == Job.WATCH || p.job == Job.SCOUT)
                    txt(x, yy + 3, c.hasLookout() ? "Дозор действует" : "Ожидание дозора", GOLD, u);
                else
                    txt(
                            x,
                            yy + 3,
                            "Опыт · " + p.xp + (p.job.military() ? "    Победы · " + p.kills : ""),
                            GOLD,
                            u);
                btn(
                        x + split + 4,
                        yy + 19,
                        u - split - 4,
                        "Вещи · " + p.carried(),
                        role.manage() ? () -> command("bag", p.id) : null);
                tip(
                        x + split + 4,
                        yy + 19,
                        u - split - 4,
                        19,
                        "Подойди к жителю, чтобы положить или забрать вещи. Быстрый доступ · Shift"
                                + " + ПКМ пустой рукой. "
                                + String.join(
                                        ", ",
                                        p.bag.entrySet().stream()
                                                .map(
                                                        e ->
                                                                itemName(e.getKey())
                                                                        + " × "
                                                                        + e.getValue())
                                                .toList()));
                if (s.foot() - y >= 125) {
                    if (!p.bag.isEmpty()) icons(x, yy + 46, u, p.bag);
                    else
                        wrap(
                                x,
                                yy + 45,
                                u,
                                p.job.hint,
                                SOFT,
                                Math.min(4, (s.foot() - yy - 46) / 11));
                }
            }
        }
        gold(
                x,
                s.foot(),
                split,
                "Профессия",
                role.manage()
                        ? () ->
                                jobChoice =
                                        p.job == Job.FREE ? Job.BUILDER.ordinal() : p.job.ordinal()
                        : null);
        btn(
                x + split + 4,
                s.foot(),
                u - split - 4,
                "Отдых",
                role.manage() && p.ready() ? () -> command("rest", p.id) : null);
    }

    private void lab() {
        var ls = new ArrayList<Row>();
        for (var t : Tech.values()) {
            boolean done = c.tech.contains(t);
            ls.add(
                    new Row(
                            t.title(c),
                            done
                                    ? "Изучено"
                                    : t == c.studying
                                            ? "Работа  " + pct(c.research, t.points)
                                            : "Эпоха "
                                                    + Tech.ROMAN[t.era]
                                                    + "   ·   "
                                                    + t.points
                                                    + " очк.",
                            done ? MINT : t == c.studying ? GOLD : MUTED));
        }
        var s = rows("НАУКА", ls, "Учёных  ·  " + c.count(Job.SCIENTIST), () -> go(Tab.PEOPLE));
        var t = Tech.values()[index];
        String why = c.researchIssue(t);
        title(s, t.title(c), "Нужно · " + t.needs(c).title);
        int x = s.pad(), u = s.inner(), y = s.y + 47;
        wrap(x, y, u, t.hint(c), PAPER, 4);
        boolean done = c.tech.contains(t), active = t == c.studying;
        int n = done ? t.points : active ? c.research : 0;
        txt(x, y + 54, "Прогресс   " + n + " / " + t.points, SOFT, u);
        bar(x, y + 70, u, n, t.points, BLUE);
        int step = Math.min(4, c.count(Job.SCIENTIST)) + c.level(Kind.LAB) - 1;
        if (active)
            why =
                    c.count(Job.SCIENTIST) == 0
                            ? "Назначь учёного"
                            : c.level(Kind.LAB) == 0 ? "Восстанови научный центр" : "";
        issue(
                s,
                done ? "" : why,
                done
                        ? "Доступно в городе"
                        : active
                                ? "Осталось около "
                                        + time(2 * ((t.points - n + step - 1) / Math.max(1, step)))
                                : "Можно начинать");
        gold(
                x,
                s.foot(),
                u,
                done ? "Изучено" : active ? "Идёт работа" : "Исследовать",
                role.build() && !done && !active && why.isEmpty()
                        ? () -> command("research", t.ordinal())
                        : null);
    }

    private void defense() {
        var e = c.conflict;
        heading(
                "ОБОРОНА",
                e.active()
                        ? "В городе противник"
                        : e.truce > 0
                                ? "Перемирие  " + time(e.truce)
                                : c.resistance == Resistance.PEACEFUL
                                        ? "Налёты отключены"
                                        : c.knowsRaid()
                                                ? "До нападения  " + time(e.left(c))
                                                : c.hasLookout()
                                                        ? "Дозор на посту"
                                                        : "Нет разведчика или дозорного");
        int top = TOP + 19, pw = (cw - 6) / 2, x = LEFT + 9, r = LEFT + pw + 15, u = pw - 18;
        tile(LEFT, top, pw, end - top);
        tile(r - 9, top, pw, end - top);
        txt(x, top + 9, "ГАРНИЗОН", GOLD, u);
        txt(
                x,
                top + 26,
                "Бойцы  " + c.count(Job.GUARD) + "   /   Разведка  " + c.count(Job.SCOUT),
                PAPER,
                u);
        txt(
                x,
                top + 40,
                (c.traditional ? "Дозор  " + c.count(Job.WATCH) : "Боезапас  " + c.stock.get(AMMO))
                        + "   /   Потери  "
                        + c.losses,
                SOFT,
                u);
        txt(x, top + 61, "Приказ   ·   " + c.order.title, MINT, u);
        for (int i = 0; i < 4; i++) {
            int id = i;
            var order = Order.values()[i];
            on(
                    x,
                    top + 76 + i * 23,
                    u,
                    order.title,
                    order == c.order,
                    role.army() ? () -> command("order", id) : null);
        }
        wrap(x, top + 172, u, "Приказ «Держать точку» закрепит отряд на твоей позиции.", MUTED, 3);
        txt(r, top + 9, c.rivalEnabled ? e.enemyName : "НАБЕГИ РАЗБОЙНИКОВ", GOLD, u);
        txt(
                r,
                top + 26,
                !c.rivalEnabled
                        ? c.hasLookout() ? "Волна · " + e.waveNumber : "Нет донесений"
                        : e.scoutDate < 0
                                ? "Нет донесений"
                                : Tech.era(c, e.scoutStage) + "  ·  " + time(e.scoutDate),
                PAPER,
                u);
        txt(
                r,
                top + 40,
                !c.rivalEnabled
                        ? c.resistance.title
                        : e.scoutDate < 0
                                ? "Назначь разведчика"
                                : "Снабжение врага  " + e.scoutSupply,
                SOFT,
                u);
        wrap(
                r,
                top + 61,
                u,
                e.active()
                        ? (e.entry == null ? "Отрази атаку!" : "Подход врага · " + e.entry.coords())
                        : c.hasLookout()
                                ? "При обнаружении противника дозор пришлёт донесение."
                                : "Для предупреждений назначь дозорного у башни или разведчика в"
                                        + " казармах.",
                e.active() ? CORAL : MUTED,
                4);
        btn(r, end - 98, u, "Карта обороны", () -> go(Tab.MAP));
        btn(r, end - 74, u, "Вылазки", () -> go(Tab.RAID));
        btn(
                r,
                end - 50,
                u,
                "Перемирие  ·  40 мон.",
                c.rivalEnabled
                                && c.resistance != Resistance.PEACEFUL
                                && role.manage()
                                && e.truce == 0
                                && !e.active()
                        ? () -> confirm("truce", "40 монет", () -> send("truce"))
                        : null);
        danger(
                r,
                end - 26,
                u,
                "Вызвать нападение",
                c.resistance != Resistance.PEACEFUL
                                && role == Office.LEADER
                                && e.truce == 0
                                && !e.active()
                        ? () ->
                                confirm(
                                        "challenge",
                                        "атака через 25 игровых секунд",
                                        () -> send("challenge"))
                        : null);
    }

    private void raid() {
        var e = c.conflict;
        List<Row> ls = new ArrayList<>();
        var targets =
                c.rivalEnabled ? List.of(Conflict.Target.values()) : List.of(Conflict.Target.CAMP);
        for (var t : targets) {
            boolean out = e.mission == t;
            ls.add(
                    new Row(
                            t.title,
                            out
                                    ? "В пути · " + time(e.sortieTime)
                                    : e.respite(t) > 0
                                            ? "Отдых · " + time(e.respite(t))
                                            : "Цель доступна",
                            out ? GOLD : e.respite(t) > 0 ? MUTED : SOFT));
        }
        var s = rows("ПОХОДЫ", ls, "Карта  >", () -> go(Tab.MAP));
        var t = targets.get(index);
        boolean out = e.mission != null;
        int n = Math.min(5, c.army()), x = s.pad(), u = s.inner(), y = s.y + 47;
        title(s, t.title, t == Conflict.Target.CAMP ? "Разбойники" : e.enemyName);
        wrap(x, y, u, t.hint, PAPER, 2);
        if (out) {
            txt(x, y + 30, "Цель отряда · " + e.mission.title, GOLD, u);
            txt(
                    x,
                    y + 46,
                    "В пути  " + time(e.sortieTime) + "    Шанс  " + e.sortieChance + "%",
                    SOFT,
                    u);
            bar(x, y + 63, u, e.sortieTime, e.mission == Conflict.Target.CAMP ? 48 : 85, GOLD);
            var car = c.vehicle(e.escortId);
            wrap(
                    x,
                    y + 77,
                    u,
                    (car == null ? "Пеший отряд" : car.callSign())
                            + ". При отзыве потраченные запасы не вернутся.",
                    MUTED,
                    4);
            danger(x, s.foot(), u, "Отозвать отряд", role.army() ? () -> send("recall") : null);
        } else {
            int chance = t == Conflict.Target.CAMP ? e.chance(c, t) : e.estimate(c, t);
            List<Vehicle> options =
                    c.traditional
                            ? List.of()
                            : c.fleet.stream().filter(v -> v.canEscort(c)).toList();
            Vehicle chosen = c.vehicle(escort);
            if (chosen == null || !options.contains(chosen)) escort = 0;
            final Vehicle support = escort == 0 ? null : chosen;
            if (chance >= 0 && support != null)
                chance = Math.min(95, chance + support.escortBonus());
            txt(
                    x,
                    y + 30,
                    "Отряд  " + n + " / 5    Хлеб  " + (n + (support == null ? 0 : 1)) * 3,
                    SOFT,
                    u);
            txt(
                    x,
                    y + 45,
                    "Шанс успеха  " + (chance < 0 ? "нет разведданных" : "около " + chance + "%"),
                    GOLD,
                    u);
            if (c.traditional) txt(x, y + 64, "Пеший отряд · мечи и луки", PAPER, u);
            else
                btn(
                        x,
                        y + 60,
                        u,
                        support == null
                                ? "Пешком  ·  Сменить"
                                : support.callSign() + "  +" + support.escortBonus() + "%",
                        options.isEmpty()
                                ? null
                                : () -> {
                                    int next = support == null ? 0 : options.indexOf(support) + 1;
                                    escort = next == options.size() ? 0 : options.get(next).id;
                                });
            if (!c.traditional)
                tip(
                        x,
                        y + 60,
                        u,
                        19,
                        "Для поддержки нужен экипаж и машина в городе. Броня от 50%, расход 18"
                                + " топлива и 4 снаряда.");
            wrap(
                    x,
                    y + 84,
                    u,
                    support == null
                            ? "Даже победа может стоить жизни бойцов."
                            : "Риск потери машины и людей! Расход 18 топлива и 4 снаряда.",
                    support == null ? SOFT : CORAL,
                    3);
            var why =
                    e.respite(t) > 0
                            ? "Объект восстанавливают"
                            : e.truce > 0
                                    ? "Идёт перемирие"
                                    : e.active()
                                            ? "Сначала отрази нападение"
                                            : n < 2
                                                    ? "Подготовь хотя бы двух бойцов"
                                                    : c.stock.get(BREAD)
                                                                    < (n
                                                                                    + (support
                                                                                                    == null
                                                                                            ? 0
                                                                                            : 1))
                                                                            * 3
                                                            ? "Нужно больше хлеба"
                                                            : "";
            issue(
                    s,
                    why,
                    "Срок · "
                            + ((t == Conflict.Target.CAMP ? 48 : 85)
                                    * (support != null && support.model == Vehicle.Model.HELI
                                            ? 2
                                            : 3)
                                    / 3)
                            + " с");
            gold(
                    x,
                    s.foot(),
                    u,
                    "Отправить отряд",
                    role.army() && why.isEmpty()
                            ? () ->
                                    confirm(
                                            "raid" + index + "-" + escort,
                                            support == null
                                                    ? "выход в поход"
                                                    : "риск потери " + support.callSign(),
                                            () ->
                                                    send(
                                                            new Intent(
                                                                    "mission",
                                                                    t.ordinal(),
                                                                    escort,
                                                                    "")))
                            : null);
        }
    }

    private void fleet() {
        List<Row> ls = new ArrayList<>();
        for (var type : Vehicle.Model.values()) ls.add(new Row(type.title, "+  Заказать", GOLD));
        var cars = c.fleet.stream().filter(v -> !v.enemy).toList();
        if (detail != -1 && cars.contains(c.vehicle(detail)))
            index = 2 + cars.indexOf(c.vehicle(detail));
        for (var v : cars)
            ls.add(
                    new Row(
                            "№"
                                    + v.id
                                    + "   "
                                    + (v.model == Vehicle.Model.HELI ? "Стриж" : "Бастион"),
                            v.status(),
                            v.remaining > 0 ? GOLD : MINT));
        var s =
                rows(
                        "ТЕХНИКА",
                        ls,
                        "Карабин  ·  5 ст.",
                        role.army()
                                ? () -> confirm("iskra", "5 стали и 3 монеты", () -> send("rifle"))
                                : null);
        tip(
                LEFT,
                end - 20,
                s.x - LEFT - 8,
                20,
                "Карабин «Искра». Нужны стрелковое дело, работающий оружейный завод, инженер, 5"
                        + " стали и 3 монеты. ПКМ — огонь. Боезапас общий.");
        boolean auth = role.build() || role.army();
        int x = s.pad(), u = s.inner(), y = s.y + 47;
        if (index < 2) {
            Vehicle.Model m = Vehicle.Model.values()[index];
            title(s, m.title, m.factory.title + "  /  " + m.seconds + " с");
            txt(x, y, "Броня  " + m.hp + "   ·   Мест  2", PAPER, u);
            wrap(x, y + 17, u, m.cost.label(), GOLD, 3);
            wrap(
                    x,
                    y + 57,
                    u,
                    "Для сборки нужны инженер и питание. Для автономной работы нужен "
                            + m.crew.title.toLowerCase(Locale.ROOT)
                            + ".",
                    SOFT,
                    4);
            String why = c.vehicleIssue(m);
            issue(s, why, "Цех свободен");
            gold(
                    x,
                    s.foot(),
                    u,
                    "Заказать сборку",
                    auth && why.isEmpty() ? () -> command("vehicle", m.ordinal()) : null);
        } else {
            var v = cars.get(index - 2);
            detail = v.id;
            title(s, v.model.title + "   №" + v.id, v.pos.coords());
            if (v.deployed) {
                wrap(
                        x,
                        y,
                        u,
                        "Экипаж в походе. Сведения об операции доступны в разделе «Походы».",
                        SOFT,
                        4);
                btn(x, s.foot(), u, "Перейти к отряду", () -> go(Tab.RAID));
                return;
            }
            boolean ready = v.remaining == 0;
            txt(x, y, v.status(), MINT, u);
            if (!ready) {
                bar(x, y + 19, u, v.model.seconds - v.remaining, v.model.seconds, GOLD);
                wrap(
                        x,
                        y + 37,
                        u,
                        c.powered && c.count(Job.ENGINEER) > 0
                                ? "Можно назначить экипаж заранее."
                                : "Для продолжения работ нужны электричество и инженер.",
                        SOFT,
                        4);
                return;
            }
            txt(
                    x,
                    y + 16,
                    "Броня  "
                            + (int) Math.ceil(v.hp)
                            + " / "
                            + v.model.hp
                            + "    Топливо  "
                            + v.fuel
                            + "%",
                    SOFT,
                    u);
            txt(x, y + 32, "Снаряды   " + v.ammo + " / 24", SOFT, u);
            Person driver = c.person(v.driver);
            txt(x, y + 49, driver == null ? "Посадка · ПКМ" : "Экипаж · " + driver.name, PAPER, u);
            wrap(
                    x,
                    y + 67,
                    u,
                    "ПКМ — сесть. Заправка и ремонт в пределах города расходуют сталь, топливо и"
                            + " снаряды.",
                    MUTED,
                    5);
            gold(
                    x,
                    s.foot(),
                    u,
                    "Пополнить и починить",
                    auth ? () -> command("service", v.id) : null);
        }
    }

    private void policy() {
        var list = new ArrayList<Row>();
        for (var rule : Policy.values())
            list.add(
                    new Row(
                            rule.title,
                            c.policy == rule ? "Действует" : "Указ",
                            c.policy == rule ? MINT : MUTED));
        var s = rows("УКАЗЫ", list, "Журнал  >", () -> go(Tab.LOG));
        var rule = Policy.values()[index];
        title(s, rule.title, "Доверие   " + c.influence + "%");
        int x = s.pad(), u = s.inner(), y = s.y + 47;
        wrap(x, y, u, rule.hint, SOFT, 4);
        gold(
                x,
                y + 49,
                u,
                rule == c.policy ? "Уже действует" : "Принять указ",
                role.manage() && rule != c.policy ? () -> command("policy", rule.ordinal()) : null);
        txt(x, s.foot() - 43, "СКОРОСТЬ ПАРТИИ", GOLD, u);
        wrap(x, s.foot() - 28, u, "Меняет темп колонии и соперника.", MUTED, 2);
        int width = (u - 6) / 3;
        for (int i = 0; i < 3; i++) {
            int speed = SPEEDS[i];
            on(
                    x + i * (width + 3),
                    s.foot(),
                    width,
                    TEMPO[i],
                    speed == c.speed,
                    role == Office.LEADER ? () -> command("speed", speed) : null);
        }
    }

    private void team() {
        var ids = new ArrayList<>(c.members.keySet());
        for (var id : data.online().keySet()) if (!ids.contains(id)) ids.add(id);
        if (selectedUser != null && ids.contains(selectedUser)) index = ids.indexOf(selectedUser);
        var ls = new ArrayList<Row>();
        for (var id : ids) {
            var member = c.members.get(id);
            if (member == null) ls.add(new Row(data.online().get(id), "Пригласить", GOLD));
            else
                ls.add(
                        new Row(
                                member.name(),
                                member.role().title,
                                data.online().containsKey(id) ? MINT : MUTED));
        }
        boolean leader = role == Office.LEADER;
        var s =
                rows(
                        "СОВЕТ",
                        ls,
                        leader ? "Обновить список" : "Покинуть колонию",
                        leader
                                ? () -> send("open")
                                : () -> confirm("leave", "выход из совета", () -> send("leave")));
        int x = s.pad(), u = s.inner(), y = s.y + 46;
        UUID id = ids.get(index);
        var member = c.members.get(id);
        String uuid = id.toString();
        if (member == null) {
            title(s, data.online().get(id), "В сети  ·  Свободен");
            wrap(
                    x,
                    y,
                    u,
                    "Друг получит приглашение в планшете. После вступления можно изменить его"
                            + " права.",
                    SOFT,
                    5);
            gold(
                    x,
                    y + 60,
                    u,
                    "Отправить приглашение",
                    leader ? () -> send(new Intent("invite", 0, 0, uuid)) : null);
        } else {
            if (!id.equals(selectedUser)) choice = member.role().ordinal();
            boolean assignable = leader && !id.equals(c.owner);
            title(
                    s,
                    member.name(),
                    member.role().title
                            + "   ·   "
                            + (data.online().containsKey(id) ? "В сети" : "Не в сети"));
            if (assignable) {
                btn(
                        x,
                        y,
                        21,
                        "<",
                        () -> choice = choice == 1 ? Office.values().length - 1 : choice - 1);
                mid(x + 22, y + 6, u - 44, Office.values()[choice].title, PAPER);
                btn(
                        x + u - 21,
                        y,
                        21,
                        ">",
                        () -> choice = choice == Office.values().length - 1 ? 1 : choice + 1);
                wrap(
                        x,
                        y + 26,
                        u,
                        switch (Office.values()[choice]) {
                            case STEWARD -> "Все дела города, кроме состава совета и смены темпа.";
                            case COMMANDER ->
                                    c.traditional
                                            ? "Оборона, вылазки и ворота."
                                            : "Оборона, походы, парк техники и ворота.";
                            case ENGINEER ->
                                    c.traditional
                                            ? "Стройка и наука."
                                            : "Стройка, наука, сборка и ремонт техники.";
                            default -> "Просмотр сводки без права приказов.";
                        },
                        SOFT,
                        3);
                int half = (u - 4) / 2;
                btn(
                        x,
                        y + 65,
                        half,
                        "Назначить",
                        choice == member.role().ordinal()
                                ? null
                                : () -> send(new Intent("role", choice, 0, uuid)));
                danger(
                        x + half + 4,
                        y + 65,
                        half,
                        "Исключить",
                        () ->
                                confirm(
                                        "kick" + uuid,
                                        "исключить из совета",
                                        () -> send(new Intent("kick", 0, 0, uuid))));
            } else {
                wrap(
                        x,
                        y,
                        u,
                        leader
                                ? "Друзья без своей колонии появятся слева, когда войдут в мир."
                                        + " Выбери имя друга и отправь приглашение."
                                : "Полномочия участников меняет глава колонии.",
                        SOFT,
                        6);
            }
        }
        selectedUser = id;
        if (leader) {
            editField(x, s.foot() - 25, u, c.name);
            btn(
                    x,
                    s.foot(),
                    u,
                    "Переименовать город",
                    field.equals(c.name) || field.isBlank()
                            ? null
                            : () -> send(new Intent("name", 0, 0, field)));
        }
    }

    private void state() {
        var v = c.campaign;
        heading(
                "ДЕРЖАВА",
                "Цели  " + v.medals.size() + " / 4    ·    Союзы  " + v.allies() + " / 3");
        int x = LEFT, y = TOP + 18, u = cw, k = x + 8, inner = u - 16;
        int info = end - y - 103;
        tile(x, y, u, info);
        if (v.petition != null) {
            var req = v.petition;
            int serial = v.serial;
            String name = Campaign.PARTNERS.get(v.partner);
            txt(k, y + 8, name + "   /   " + req.title, GOLD, inner - 65);
            right(k + inner, y + 8, time(v.expires - c.clock), MINT, 60);
            wrap(k, y + 23, inner, req.story, PAPER, 3);
            String why = v.issue(c);
            txt(
                    k,
                    y + 59,
                    why.isEmpty() ? req.cost.label() + "    ·    Доверие +2" : why,
                    why.isEmpty() ? SOFT : CORAL,
                    inner);
            int split = (inner - 8) / 3, at = y + info - 27;
            gold(
                    k,
                    at,
                    split,
                    "Помочь",
                    role.manage() && why.isEmpty()
                            ? () -> send(new Intent("decision", serial, 0, ""))
                            : null);
            btn(
                    k + split + 4,
                    at,
                    split,
                    "Послать дар",
                    role.manage()
                            ? () ->
                                    confirm(
                                            "gift" + serial,
                                            "8 хлеба и 3 монеты",
                                            () -> send(new Intent("decision", serial, 1, "")))
                            : null);
            tip(
                    k + split + 4,
                    at,
                    split,
                    19,
                    "Альтернатива просьбе. Подарок за 8 хлеба и 3 монеты даёт 1 доверие.");
            btn(
                    k + 2 * (split + 4),
                    at,
                    split,
                    "Отказать",
                    role.manage() ? () -> send(new Intent("decision", serial, 2, "")) : null);
        } else {
            txt(k, y + 9, "СОСЕДНИЕ ОБЩИНЫ", GOLD, inner - 88);
            right(k + inner, y + 9, time(v.next - c.clock), SOFT, 75);
            for (int i = 0; i < Campaign.PARTNERS.size(); i++) {
                int yy = y + 27 + i * 16;
                txt(k, yy, Campaign.PARTNERS.get(i), PAPER, inner / 2 - 5);
                bar(k + inner / 2, yy + 2, inner / 2 - 57, v.trust[i], 4, MINT);
                right(
                        k + inner,
                        yy,
                        v.trust[i] == 4 ? "Союз" : v.trust[i] + " / 4",
                        v.trust[i] == 4 ? MINT : SOFT,
                        52);
            }
            wrap(
                    k,
                    y + info - 29,
                    inner,
                    "Выполняй просьбы общин. Следующее обращение придёт после отсчёта, когда город"
                            + " будет в безопасности.",
                    MUTED,
                    2);
        }
        int yy = end - 96;
        for (var path : Campaign.Path.values()) {
            boolean met = v.medals.contains(path);
            box(x, yy, u, 22, met ? WIN : over(x, yy, u, 22) ? ROW : BACK);
            txt(k, yy + 7, path.title, met ? MINT : GOLD, 94);
            txt(k + 98, yy + 7, v.status(c, path), met ? MINT : PAPER, u - 201);
            tip(
                    x,
                    yy,
                    u - 80,
                    22,
                    path == Campaign.Path.MILITARY && !c.rivalEnabled
                            ? "Отрази пять волн разбойников."
                            : path.hint);
            if (path == Campaign.Path.RESEARCH && !met) {
                var why = v.projectIssue(c);
                btn(
                        x + u - 82,
                        yy + 1,
                        78,
                        "Горизонт",
                        role == Office.LEADER && why.isEmpty()
                                ? () ->
                                        confirm(
                                                "horizon",
                                                Campaign.projectCost(c).label(),
                                                () -> send("horizon"))
                                : null);
                tip(
                        x + u - 82,
                        yy + 1,
                        78,
                        19,
                        v.project > 0
                                ? "Сохраняй питание и штат исследователей."
                                : why.isEmpty()
                                        ? "Запустить проект на 8 минут. "
                                                + Campaign.projectCost(c).label()
                                        : why);
            } else right(k + inner, yy + 7, met ? "Готово" : "Условия", met ? MINT : MUTED, 65);
            if (path != Campaign.Path.RESEARCH || met) tip(x + u - 80, yy, 80, 22, path.hint);
            yy += 24;
        }
    }

    private void journal() {
        var list = new ArrayList<Row>();
        for (var item : c.journal) list.add(new Row(item.text(), time(item.when()), MUTED));
        var s = rows("ЖУРНАЛ", list, "Сводка  >", () -> go(Tab.HOME));
        if (c.journal.isEmpty()) return;
        var e = c.journal.get(index);
        title(s, "Хроника города", time(e.when()) + "    /    " + c.name);
        int x = s.pad(), u = s.inner(), y = s.y + 50;
        wrap(x, y, u, e.text(), PAPER, 8);
        txt(x, s.foot() - 21, "Победы  " + c.wins + "   /   Поражения  " + c.defeats, SOFT, u);
        txt(
                x,
                s.foot() + 4,
                "Потери  " + c.losses + "    ·    Враг  " + c.conflict.enemyLosses,
                MUTED,
                u);
    }

    private void cities() {
        var capital =
                data.towns().stream().filter(CityNetwork.Town::capital).findFirst().orElseThrow();
        heading("ГОРОДА", "Столица · " + capital.name());
        String[] pages = {"Список", "Караваны", "Основание"};
        int width = (cw - 6) / 3;
        for (int i = 0; i < pages.length; i++) {
            int page = i;
            on(
                    LEFT + i * (width + 3),
                    TOP + 19,
                    width,
                    pages[i],
                    cityPage == i,
                    () -> {
                        cityPage = page;
                        scroll = 0;
                        focusName(false);
                    });
        }
        int x = LEFT + 4, u = cw - 8, y = TOP + 45;
        switch (cityPage) {
            case 0 -> {
                for (int i : visibleOpsRows(data.towns().size(), y, 39)) {
                    var town = data.towns().get(i);
                    int row = y + (i - scroll) * 39;
                    boolean active = town.id().equals(c.id);
                    String status =
                            town.underAttack()
                                    ? " · АТАКА"
                                    : town.warning() == 0
                                            ? " · ожидается налёт"
                                            : town.warning() > 0
                                                    ? " · налёт через " + time(town.warning())
                                                    : "";
                    txt(
                            x,
                            row + 2,
                            town.name() + " · " + town.people() + " жит." + status,
                            status.isEmpty() ? PAPER : CORAL,
                            u - 97);
                    txt(
                            x,
                            row + 13,
                            town.position().coords() + " · " + town.supplies(),
                            SOFT,
                            u - 97);
                    txt(
                            x,
                            row + 24,
                            town.loaded() ? "Участок загружен" : "Участок вне зоны загрузки",
                            MUTED,
                            u - 97);
                    btn(
                            x + u - 94,
                            row + 8,
                            94,
                            active ? "Открыт" : "Управлять",
                            active
                                    ? null
                                    : () ->
                                            send(
                                                    new Intent(
                                                            "focus_city",
                                                            0,
                                                            0,
                                                            town.id().toString())));
                }
            }
            case 1 -> cityCargo(x, y, u);
            case 2 -> {
                var why = data.expansionIssue();
                txt(
                        x,
                        y + 3,
                        "Смета столицы · 120 дуб. брёвен, 100 булыжника, 36 хлеба, 40 монет",
                        GOLD,
                        u);
                wrap(
                        x,
                        y + 22,
                        u,
                        "Глава основывает новый город минимум в 220 блоках от других городов."
                                + " Ратуша III открывает второй город, IV — третий, V — четвёртый.",
                        SOFT,
                        4);
                if (role != Office.LEADER) return;
                editField(x, y + 60, u, "Название города");
                var player = net.minecraft.client.Minecraft.getInstance().player;
                boolean top = player != null && player.isSpectator() && c.civic.overhead;
                btn(
                        x,
                        y + 87,
                        u,
                        top ? "Выйти на разведку" : "Выбрать участок",
                        !why.isEmpty() || !top && field.isBlank()
                                ? null
                                : top
                                        ? () -> send("expedition")
                                        : () -> DominionClient.foundTown(field, c.color, c.speed));
                if (!why.isEmpty()) wrap(x, y + 111, u, why, CORAL, 4);
                if (data.expedition())
                    btn(x, end - 24, u, "Вернуться к виду сверху", () -> send("return_camera"));
            }
        }
    }

    private void cityCargo(int x, int y, int width) {
        var targets = data.towns().stream().filter(t -> !t.id().equals(c.id)).toList();
        if (targets.isEmpty()) {
            txt(x, y + 5, "Караваны доступны после основания второго города", MUTED, width);
            return;
        }
        var target =
                targets.stream()
                        .filter(t -> t.id().equals(cargoTarget))
                        .findFirst()
                        .orElse(targets.getFirst());
        btn(
                x,
                y,
                width,
                c.name + " → " + target.name(),
                () ->
                        cargoTarget =
                                targets.get((targets.indexOf(target) + 1) % targets.size()).id());
        var good = Good.values()[goodIndex];
        int half = width / 2;
        btn(
                x,
                y + 23,
                half - 3,
                good.title + " · " + c.stock.get(good),
                () -> goodIndex = (goodIndex + 1) % Good.values().length);
        btn(
                x + half,
                y + 23,
                half,
                "Количество · " + cargoAmount,
                () ->
                        cargoAmount =
                                cargoAmount == 64
                                        ? 1
                                        : cargoAmount == 1
                                                ? 8
                                                : cargoAmount == 8 ? 16 : cargoAmount + 16);
        btn(
                x,
                y + 46,
                width,
                "Отправить груз",
                role.manage()
                        ? () ->
                                confirm(
                                        "caravan" + target.id() + goodIndex + ":" + cargoAmount,
                                        "отправить в «" + target.name() + "»",
                                        () ->
                                                send(
                                                        new Intent(
                                                                "send_cargo",
                                                                goodIndex,
                                                                cargoAmount,
                                                                target.id().toString())))
                        : null);
        var loads = data.shipments();
        for (int i : visibleOpsRows(loads.size(), y + 72, 32)) {
            var load = loads.get(i);
            int row = y + 72 + (i - scroll) * 32;
            txt(x, row + 2, load.from() + " → " + load.to(), PAPER, width - 95);
            String eta = load.blocked() ? "ждёт разгрузки" : time(load.seconds());
            txt(
                    x,
                    row + 13,
                    load.good().title + " ×" + load.amount() + " · " + eta,
                    SOFT,
                    width - 95);
            if (load.source().equals(c.id) && role.manage())
                btn(
                        x + width - 91,
                        row + 4,
                        91,
                        "Вернуть",
                        () -> command("recall_cargo", load.id()));
        }
    }

    private void operations() {
        var ops = c.civic.operations;
        heading("УПРАВЛЕНИЕ", "");
        on(
                w - 154,
                TOP - 6,
                143,
                "Клавиши чертежа",
                opsTab == 7,
                () -> opsTab = opsTab == 7 ? 0 : 7);
        String[] pages = {"Бригады", "Заявки", "Врачи", "Школа", "Погода", "Итог", "Быт"};
        int width = (cw - (pages.length - 1) * 3) / pages.length;
        for (int i = 0; i < pages.length; i++) {
            int page = i;
            on(
                    LEFT + i * (width + 3),
                    TOP + 19,
                    width,
                    pages[i],
                    opsTab == i,
                    () -> {
                        opsTab = page;
                        index = scroll = 0;
                    });
        }
        int x = LEFT + 4, u = cw - 8, y = TOP + 46;
        boolean manage = role.manage();
        switch (opsTab) {
            case 7 -> {
                txt(x, y + 3, "ПЕРЕМЕЩЕНИЕ ЧЕРТЕЖА", GOLD, u);
                String[] moves = {"Вправо", "Влево", "Выше", "Ниже", "Вперёд", "Назад"};
                int[] order = {1, 0, 4, 5, 2, 3};
                int col = (u - 6) / 2;
                for (int i = 0; i < 6; i++) {
                    int a = order[i], xx = x + (i % 2) * (col + 6), yy = y + 18 + (i / 2) * 22;
                    box(xx, yy, col, 20, ROW);
                    txt(xx + 6, yy + 6, moves[a], PAPER, col / 2 - 5);
                    right(xx + col - 6, yy + 6, BlueprintKeys.label(a), MINT, col / 2 - 7);
                }
                wrap(
                        x,
                        y + 90,
                        u,
                        "По земле — относительно взгляда, шаг 1 блок. Зажми для повтора. Высоту"
                                + " меняют клавиши цифрового блока.",
                        SOFT,
                        3);
                txt(
                        x,
                        y + 127,
                        DominionClient.label(DominionClient.coordinates)
                                + " · координаты     "
                                + DominionClient.label(DominionClient.rotate)
                                + " · поворот     "
                                + DominionClient.label(DominionClient.tablet)
                                + " · поставить     "
                                + DominionClient.label(DominionClient.exit)
                                + " · убрать",
                        GOLD,
                        u);
                wrap(
                        x,
                        y + 146,
                        u,
                        "Переназначить клавиши можно в настройках Minecraft → Управление → Железная"
                                + " держава.",
                        SOFT,
                        3);
            }
            case 0 -> {
                var crew = ops.crew(c, crewGroup);
                var site = c.plot(crew.target());
                btn(
                        x,
                        y,
                        u / 3,
                        "Бригада " + crewGroup,
                        () -> {
                            crewGroup = crewGroup % Operations.GROUPS + 1;
                            index = scroll = 0;
                        });
                btn(
                        x + u / 3 + 3,
                        y,
                        u - u / 3 - 3,
                        "Запас · " + crew.backup().title,
                        manage
                                ? () ->
                                        opsOrder(
                                                "crew_backup",
                                                crewGroup,
                                                (crew.backup().ordinal() + 1)
                                                        % Civic.Backup.values().length)
                                : null);
                txt(
                        x,
                        y + 24,
                        "Заказ · "
                                + (site == null || !site.pending()
                                        ? "авто"
                                        : site.kind.title + " #" + site.id),
                        GOLD,
                        u);
                btn(
                        x,
                        y + 38,
                        u,
                        "Автоназначение заказа",
                        role.build() && crew.target() != 0
                                ? () -> opsOrder("crew_site", crewGroup, 0)
                                : null);
                var builders = c.people.stream().filter(p -> p.job == Job.BUILDER).toList();
                for (int i : visibleOpsRows(builders.size(), y + 63, 23)) {
                    var p = builders.get(i);
                    int row = y + 63 + (i - scroll) * 23;
                    txt(
                            x,
                            row + 5,
                            p.name + " · " + (p.crew == 0 ? "авто" : "бригада " + p.crew),
                            PAPER,
                            u - 103);
                    btn(
                            x + u - 99,
                            row,
                            99,
                            p.crew == crewGroup ? "Снять" : "В бригаду",
                            manage
                                    ? () ->
                                            opsOrder(
                                                    "crew_assign",
                                                    p.id,
                                                    p.crew == crewGroup ? 0 : crewGroup)
                                    : null);
                }
            }
            case 1 -> {
                btn(
                        x,
                        y,
                        u / 2 - 3,
                        "Запас хлеба · " + ops.foodReserve,
                        manage
                                ? () ->
                                        opsOrder(
                                                "reserve",
                                                (ops.foodReserve + 10) % 110,
                                                ops.fuelReserve)
                                : null);
                if (!c.traditional)
                    btn(
                            x + u / 2,
                            y,
                            u / 2,
                            "Запас топлива · " + ops.fuelReserve,
                            manage
                                    ? () ->
                                            opsOrder(
                                                    "reserve",
                                                    ops.foodReserve,
                                                    (ops.fuelReserve + 10) % 110)
                                    : null);
                var jobs =
                        c.queue.stream()
                                .map(c::plot)
                                .filter(b -> b != null && b.pending())
                                .toList();
                txt(
                        x,
                        y + 23,
                        "Хлеба в резерве на " + ops.reserveMeals(c) + " общих приёмов пищи",
                        SOFT,
                        u);
                if (jobs.isEmpty()) txt(x, y + 39, "Заявок сейчас нет", MUTED, u);
                for (int i : visibleOpsRows(jobs.size(), y + 36, 54)) {
                    var b = jobs.get(i);
                    int row = y + 36 + (i - scroll) * 54;
                    String status =
                            switch (b.delivery) {
                                case WAITING -> "ожидает материалов";
                                case TO_WAREHOUSE -> "сбор груза";
                                case TO_SITE -> "в пути";
                                case READY -> "доставлено";
                            };
                    txt(x, row + 2, b.kind.title + " #" + b.id + " · " + status, PAPER, u);
                    txt(x, row + 13, (b.detailed ? "" : b.paid.label() + "  ") + b.issue, SOFT, u);
                    btn(
                            x,
                            row + 25,
                            u / 3 - 3,
                            "Бригаде " + crewGroup,
                            role.build() ? () -> opsOrder("crew_site", crewGroup, b.id) : null);
                    btn(
                            x + u / 3,
                            row + 25,
                            u / 3 - 3,
                            "В начало",
                            role.build() && i != 0 ? () -> command("priority", b.id) : null);
                    btn(
                            x + 2 * u / 3,
                            row + 25,
                            u / 3,
                            "Доставить",
                            role.build() && b.delivery != Operations.DeliveryStage.READY
                                    ? () -> command("supply", b.id)
                                    : null);
                }
            }
            case 2 -> {
                var patients = ops.patients(c);
                txt(
                        x,
                        y + 5,
                        "Койки · "
                                + patients.stream().filter(p -> p.inBed).count()
                                + " / "
                                + ops.beds(c),
                        GOLD,
                        u);
                if (patients.isEmpty()) txt(x, y + 27, "Очередь пуста", MUTED, u);
                for (int i : visibleOpsRows(patients.size(), y + 20, 23)) {
                    var p = patients.get(i);
                    int row = y + 20 + (i - scroll) * 23;
                    txt(
                            x,
                            row + 5,
                            p.name + (p.inBed ? " · лечится" : " · ожидает"),
                            PAPER,
                            u - 116);
                    btn(
                            x + u - 112,
                            row,
                            112,
                            ops.triage.contains(p.id) ? "Обычная очередь" : "Приоритет",
                            manage ? () -> command("triage", p.id) : null);
                }
            }
            case 3 -> education(x, y, u, ops, manage);
            case 4 -> {
                var civic = c.civic;
                txt(
                        x,
                        y + 4,
                        civic.season().title
                                + " · смена через "
                                + (7 - civic.activeDays % 7)
                                + " дн.",
                        GOLD,
                        u);
                txt(x, y + 20, "Сейчас · " + civic.weather(), PAPER, u);
                var prediction = civic.forecast;
                if (prediction != null)
                    txt(
                            x,
                            y + 34,
                            prediction.next() + " · около " + time(prediction.ticks() / 20),
                            PAPER,
                            u);
                else txt(x, y + 34, "Прогноз осадков недоступен", SOFT, u);
                int harvest = (int) Math.round(100 * civic.seasonYield(c.clock));
                txt(
                        x,
                        y + 51,
                        "Влияние сезона на урожай · " + (harvest > 0 ? "+" : "") + harvest + "%",
                        SOFT,
                        u);
                wrap(
                        x,
                        y + 68,
                        u,
                        "На мокром грунте жители предпочитают мощёные пути. При грозе бригады"
                                + " приостанавливают стройку и переключаются на запасную работу.",
                        SOFT,
                        4);
                if (c.rivalEnabled && !c.conflict.scoutIndustry.isEmpty())
                    wrap(
                            x,
                            y + 116,
                            u,
                            "Последнее донесение · "
                                    + time(c.conflict.scoutDate)
                                    + " · "
                                    + c.conflict.scoutIndustry,
                            GOLD,
                            4);
            }
            case 5 -> {
                var result = c.campaign.outcome;
                if (result != null) {
                    txt(x, y + 5, "Кампания завершена · " + result.path().title, MINT, u);
                    txt(x, y + 23, "Время · " + time(result.clock()), SOFT, u);
                    txt(
                            x,
                            y + 39,
                            "Отбито "
                                    + result.defended()
                                    + " · Рейды "
                                    + result.raids()
                                    + " · Потери "
                                    + result.losses(),
                            PAPER,
                            u);
                    return;
                }
                for (var path : Campaign.Path.values()) {
                    int row = y + path.ordinal() * 37;
                    boolean ready = c.campaign.medals.contains(path);
                    txt(x, row + 2, path.title, ready ? MINT : GOLD, u);
                    txt(x, row + 14, c.campaign.status(c, path), SOFT, u - 105);
                    btn(
                            x + u - 102,
                            row + 8,
                            102,
                            "Завершить",
                            ready && role == Office.LEADER
                                    ? () ->
                                            confirm(
                                                    "conclude" + path.ordinal(),
                                                    path.title,
                                                    () -> command("conclude", path.ordinal()))
                                    : null);
                }
            }
            case 6 -> {
                txt(x, y + 5, "Столовая", GOLD, u);
                boolean canEat =
                        c.civic.ready(Civic.Service.CANTEEN, c.clock)
                                && c.clock >= ops.nextFeast
                                && !c.conflict.active();
                String meal =
                        ops.feastUntil > c.clock
                                ? "Обед идёт"
                                : !c.civic.ready(Civic.Service.CANTEEN, c.clock)
                                        ? "Сначала открой столовую"
                                        : c.clock < ops.nextFeast
                                                ? "Следующий обед через "
                                                        + time(ops.nextFeast - c.clock)
                                                : "Общий обед · " + ops.mealCost(c) + " хлеба";
                btn(x, y + 18, u, meal, manage && canEat ? () -> send("feast") : null);
                txt(x, y + 51, "Доска объявлений", GOLD, u);
                var request = ops.residentNotice;
                var resident = request == null ? null : c.person(request.person());
                if (resident == null) {
                    txt(x, y + 68, "Новых просьб нет", MUTED, u);
                    return;
                }
                String line =
                        switch (request.need()) {
                            case MENTOR -> "Ищу наставника по профессии " + resident.job.title;
                            case SUPPLIES -> "Пополните склад, чтобы мы смогли начать стройку";
                            case RATIONS ->
                                    "На смене не хватает еды. Пополните запасы или устройте обед";
                        };
                txt(x, y + 68, resident.name, PAPER, u);
                wrap(x, y + 82, u, line, SOFT, 3);
                btn(
                        x,
                        y + 119,
                        u / 2 - 3,
                        "Посмотреть задачу",
                        () -> {
                            opsTab =
                                    switch (request.need()) {
                                        case MENTOR -> 3;
                                        case SUPPLIES -> 1;
                                        case RATIONS -> 6;
                                    };
                            index =
                                    request.need() == Operations.Need.MENTOR
                                            ? c.people.indexOf(resident)
                                            : 0;
                            scroll = 0;
                        });
                btn(
                        x + u / 2,
                        y + 119,
                        u / 2,
                        "Отложить",
                        manage ? () -> command("dismiss_notice", request.opened()) : null);
            }
        }
    }

    private void education(int x, int y, int width, Operations ops, boolean manage) {
        if (c.people.isEmpty()) return;
        index = Math.clamp(index, 0, c.people.size() - 1);
        var p = c.people.get(index);
        btn(x, y, 22, "<", () -> index = Math.floorMod(index - 1, c.people.size()));
        String route =
                p.routeBlocked
                        ? " · путь закрыт"
                        : p.routeLength > 0 ? " · путь " + p.routeLength + " бл." : "";
        txt(
                x + 27,
                y + 5,
                p.name + " · " + p.job.title + route,
                p.routeBlocked ? CORAL : PAPER,
                width - 58);
        btn(x + width - 22, y, 22, ">", () -> index = (index + 1) % c.people.size());
        String school = "Школа · " + ops.students.size() + "/4";
        txt(x, y + 29, school, GOLD, width - 115);
        btn(
                x + width - 108,
                y + 24,
                108,
                ops.students.contains(p.id) ? "Выписать" : "Записать",
                manage
                                && (ops.students.contains(p.id)
                                        || !p.job.military()
                                                && c.civic.ready(Civic.Service.SCHOOL, c.clock))
                        ? () -> command("enroll", p.id)
                        : null);
        var teacher = c.person(ops.mentors.getOrDefault(p.id, 0));
        var candidates =
                c.people.stream()
                        .filter(
                                q ->
                                        q != p
                                                && q.job == p.job
                                                && q.xp >= p.xp + 20
                                                && !ops.mentors.containsKey(q.id)
                                                && !ops.mentors.containsValue(q.id))
                        .toList();
        var next =
                candidates.isEmpty()
                        ? null
                        : candidates.get(Math.floorMod(choice, candidates.size()));
        txt(
                x,
                y + 53,
                teacher != null
                        ? "Наставник · " + teacher.name
                        : next != null ? "Кандидат · " + next.name : "Свободных наставников нет",
                SOFT,
                width - 154);
        btn(
                x + width - 151,
                y + 48,
                34,
                ">",
                teacher == null && candidates.size() > 1 ? () -> choice++ : null);
        btn(
                x + width - 113,
                y + 48,
                113,
                teacher == null ? "Назначить" : "Освободить",
                manage && (teacher != null || next != null)
                        ? () -> opsOrder("mentor", p.id, teacher == null ? next.id : 0)
                        : null);
        txt(x, y + 79, "Память жителя", GOLD, width);
        for (int i : visibleOpsRows(p.memories.size(), y + 94, 15)) {
            var event = p.memories.get(i);
            txt(
                    x,
                    y + 94 + (i - scroll) * 15,
                    time(event.clock()) + " · " + event.text(),
                    event.weight() < 0 ? CORAL : PAPER,
                    width);
        }
    }

    private List<Integer> visibleOpsRows(int size, int y, int pitch) {
        int count = Math.max(0, (end - y) / pitch);
        int limit = Math.max(0, size - count);
        scroll = Math.clamp(scroll, 0, limit);
        scroller = delta -> scroll = Math.clamp(scroll + delta, 0, limit);
        return java.util.stream.IntStream.range(scroll, Math.min(size, scroll + count))
                .boxed()
                .toList();
    }

    private void opsOrder(String action, int a, int b) {
        send(new Intent(action, a, b, ""));
    }

    private void civic() {
        var x = c.civic;
        heading(
                "ГОРОД",
                x.season().title
                        + " · День "
                        + (x.activeDays % 7 + 1)
                        + "/7 · "
                        + x.weather()
                        + " · "
                        + c.resistance.title);
        int y = TOP + 19;
        String[] parts = {"Службы", "Работы", "Развитие", "Рабочие"};
        int width = (cw - 9) / 4;
        for (int i = 0; i < parts.length; i++) {
            int t = i;
            on(
                    LEFT + i * (width + 3),
                    y,
                    width,
                    parts[i],
                    civicTab == i,
                    () -> {
                        civicTab = t;
                        index = scroll = 0;
                    });
        }
        int px = LEFT + 5, u = cw - 10, base = y + 27;
        boolean canBuild = role.build();
        switch (civicTab) {
            case 0 -> {
                var ls = Civic.Service.values();
                for (int i = 0; i < ls.length; i++) {
                    var k = ls[i];
                    int yy = base + i * Math.min(26, (end - base) / ls.length);
                    var b =
                            c.plots.stream()
                                    .filter(p -> p.kind == k.kind())
                                    .findFirst()
                                    .orElse(null);
                    boolean ready = x.ready(k, c.clock);
                    txt(px, yy + 5, k.title, ready ? MINT : PAPER, u - 139);
                    btn(
                            px + u - 132,
                            yy,
                            132,
                            b == null ? "Чертёж" : ready ? "Перейти к зданию" : "Открыть стройку",
                            b != null
                                    ? () -> choosePlot(b)
                                    : () -> select(Tab.BUILD, plans().indexOf(k.kind())));
                    if (b != null) tip(px, yy, u - 135, 18, b.origin.coords());
                }
            }
            case 1 -> {
                var mode = Terrain.Mode.values()[earthMode];
                var material = Terrain.Material.values()[earthBlock];
                btn(
                        px,
                        base,
                        u / 2 - 3,
                        mode.title,
                        () -> earthMode = (earthMode + 1) % Terrain.Mode.values().length);
                btn(
                        px + u / 2,
                        base,
                        u / 2,
                        mode == Terrain.Mode.ROAD
                                ? "Камень"
                                : mode == Terrain.Mode.BRIDGE ? "Доски" : material.title,
                        mode == Terrain.Mode.ROAD || mode == Terrain.Mode.BRIDGE
                                ? null
                                : () ->
                                        earthBlock =
                                                (earthBlock + 1)
                                                        % Terrain.Material.values().length);
                gold(
                        px,
                        base + 25,
                        u,
                        "Указать два угла",
                        canBuild
                                ? () -> DominionClient.target("terrain", earthMode, earthBlock, "")
                                : null);
                wrap(
                        px,
                        base + 54,
                        u,
                        "B отмечает первый угол, затем показывает смету на втором. Повторный B"
                                + " заказывает работы. X отменяет выбор.",
                        SOFT,
                        3);
                btn(
                        px,
                        base + 86,
                        u,
                        "Запасная работа · " + x.backup.title,
                        role.manage()
                                ? () ->
                                        command(
                                                "backup",
                                                (x.backup.ordinal() + 1)
                                                        % Civic.Backup.values().length)
                                : null);
                txt(px, base + 111, "Очередь участков · " + x.works.size(), GOLD, u);
                if (!x.works.isEmpty()) {
                    var work = x.works.getFirst();
                    txt(
                            px,
                            base + 124,
                            work.mode().title + " · " + work.cursor() + " / " + work.size(),
                            PAPER,
                            u);
                    if (!work.issue().isEmpty()) txt(px, base + 137, work.issue(), CORAL, u);
                    btn(
                            px,
                            end - 22,
                            u,
                            "Снять первый заказ",
                            canBuild
                                    ? () ->
                                            confirm(
                                                    "earthCancel",
                                                    "отмена работ",
                                                    () -> send("cancel_terrain"))
                                    : null);
                }
            }
            case 2 -> {
                var ls = Civic.Upgrade.values();
                int count = Math.max(1, (end - base - 28) / 21);
                int max = Math.max(0, ls.length - count);
                scroll = Math.clamp(scroll, 0, max);
                scroller = delta -> scroll = Math.clamp(scroll + delta, 0, max);
                for (int i = 0; i < count && scroll + i < ls.length; i++) {
                    var u2 = ls[scroll + i];
                    int id = u2.ordinal(), yy = base + 21 * i;
                    boolean open = x.unlocked.contains(u2);
                    var why = x.issue(c, u2);
                    txt(px, yy + 5, u2.title, open ? MINT : PAPER, u - 95);
                    var study = u2.service == Civic.Service.STAFF ? x.military : x.civilian;
                    boolean own = u2.personal() && x.has(data.self(), u2);
                    boolean active = study != null && study.type() == u2;
                    btn(
                            px + u - 90,
                            yy,
                            90,
                            own
                                    ? "Активно"
                                    : active
                                            ? time(study.remaining())
                                            : open
                                                    ? (u2.personal() ? "Взять · 8 мон." : "Изучено")
                                                    : "Изучить",
                            own
                                    ? null
                                    : open && u2.personal()
                                            ? () -> command("personal", id)
                                            : !open
                                                            && why.isEmpty()
                                                            && (u2.service == Civic.Service.STAFF
                                                                    ? role.army()
                                                                    : canBuild)
                                                    ? () -> command("civic_study", id)
                                                    : null);
                    if (!open && !why.isEmpty()) tip(px, yy, u, 20, why);
                }
                txt(
                        px,
                        end - 14,
                        "Колесо прокручивает исследования · " + (scroll + 1) + "/" + ls.length,
                        MUTED,
                        u);
            }
            case 3 -> {
                var people = c.people;
                if (people.isEmpty()) return;
                int at = Math.clamp(index, 0, people.size() - 1);
                var p = people.get(at);
                btn(px, base, 24, "<", at > 0 ? () -> index = at - 1 : null);
                btn(
                        px + u - 24,
                        base,
                        24,
                        ">",
                        at + 1 < people.size() ? () -> index = at + 1 : null);
                txt(px + 29, base + 5, p.name + " · " + p.job.title, GOLD, u - 58);
                txt(px, base + 26, p.temper().title + " · Испуг " + p.fear + "%", MINT, u);
                var relevant = Stats.forJob(p.job);
                for (var s : Stats.values()) {
                    txt(
                            px,
                            base + 43 + s.ordinal() * 12,
                            s.title
                                    + "  "
                                    + p.baseStat(s)
                                    + (p.stat(s) > p.baseStat(s)
                                            ? " +" + (p.stat(s) - p.baseStat(s))
                                            : "/10"),
                            p.job != Job.FREE && (s == relevant[0] || s == relevant[1])
                                    ? GOLD
                                    : PAPER,
                            u / 2);
                    tip(px, base + 43 + s.ordinal() * 12, u / 2, 12, s.explain(p, c.traditional));
                }
                if (!p.memory.isEmpty()) txt(px, base + 119, p.memory, SOFT, u);
                int side = px + u / 2;
                txt(side, base + 43, "ОТНОШЕНИЯ", MUTED, u / 2);
                int i = 0;
                for (var e : p.bond.entrySet()) {
                    var other = c.person(e.getKey());
                    if (other == null || i >= 5) continue;
                    String mood =
                            e.getValue() > 65
                                    ? "близость"
                                    : e.getValue() > 25
                                            ? "дружба"
                                            : e.getValue() < -38 ? "неприязнь" : "знакомы";
                    txt(
                            side,
                            base + 56 + i++ * 11,
                            other.name.split(" ")[0] + " · " + mood,
                            PAPER,
                            u / 2);
                }
            }
            default -> {}
        }
    }

    private void orders() {
        heading("ОТРЯДЫ", "Выбрано " + selectedTroops.size() + " / 12");
        var roster =
                c.people.stream()
                        .filter(p -> p.job.military() && !p.deployed && p.convoy == 0)
                        .toList();
        selectedTroops.removeIf(id -> roster.stream().noneMatch(p -> p.id == id));
        int x = LEFT + 5, y = TOP + 22, u = cw - 10, list = u - 146;
        int count = Math.max(1, (end - y - 24) / 19), max = Math.max(0, roster.size() - count);
        scroll = Math.clamp(scroll, 0, max);
        scroller = delta -> scroll = Math.clamp(scroll + delta, 0, max);
        for (int i = 0; i < count && scroll + i < roster.size(); i++) {
            var p = roster.get(scroll + i);
            boolean selected = selectedTroops.contains(p.id);
            var held = c.civic.posts.get(p.id);
            int yy = y + i * 19;
            on(
                    x,
                    yy,
                    list,
                    (selected ? "✓ " : "")
                            + p.name
                            + " · "
                            + (held == null ? p.job.title : "на посту"),
                    selected,
                    () -> {
                        if (!selectedTroops.remove(p.id) && selectedTroops.size() < 12)
                            selectedTroops.add(p.id);
                    });
            if (held != null) tip(x, yy, list, 19, held.position().coords());
        }
        int right = x + list + 7, w2 = u - list - 7;
        String[] direction = {"Юг", "Запад", "Север", "Восток"};
        String[] shape = {"Линия", "Колонна", "Клин"};
        btn(right, y, w2, "Лицом · " + direction[orderTurn], () -> orderTurn = (orderTurn + 1) & 3);
        btn(right, y + 24, w2, shape[orderShape], () -> orderShape = (orderShape + 1) % 3);
        String ids =
                selectedTroops.stream()
                        .map(String::valueOf)
                        .collect(java.util.stream.Collectors.joining(","));
        btn(
                right,
                y + 47,
                w2,
                assault ? "Действие · штурм" : "Действие · пост",
                () -> assault = !assault);
        gold(
                right,
                y + 71,
                w2,
                "Указать позицию",
                ids.isEmpty() || !role.army() || ids.length() > 64
                        ? null
                        : () ->
                                DominionClient.target(
                                        "formation",
                                        orderTurn,
                                        orderShape | (assault ? 4 : 0),
                                        ids));
        btn(right, y + 96, w2, "На точку карты", ids.isEmpty() ? null : () -> go(Tab.MAP));
        btn(
                right,
                y + 121,
                w2,
                "Снять посты",
                !role.army()
                        ? null
                        : () ->
                                confirm(
                                        "clear_posts",
                                        "все назначения",
                                        () -> command("clear_formation", 0)));
        wrap(
                right,
                y + 148,
                w2,
                "Один боец занимает точку. Несколько выстраиваются рядом.",
                SOFT,
                3);
    }

    /**
     * One map click has one destination. Prefer the actual footprint over a neighbour's one-pixel
     * hover margin, then the closer centre.
     */
    record PlotMark(Building site, int x, int y, int width, int height) {
        long score(int px, int py) {
            int dx = Math.abs(2 * (px - x) + 1 - width);
            int dy = Math.abs(2 * (py - y) + 1 - height);
            if (dx > width + 2 || dy > height + 2) return Long.MAX_VALUE;
            return (dx > width || dy > height ? 1L << 40 : 0) + (long) dx * dx + (long) dy * dy;
        }
    }

    static PlotMark pointed(List<PlotMark> plots, int px, int py) {
        PlotMark selected = null;
        long best = Long.MAX_VALUE;
        for (var mark : plots) {
            long score = mark.score(px, py);
            if (score < best) {
                best = score;
                selected = mark;
            }
        }
        return selected;
    }

    private void map() {
        var e = c.conflict;
        heading("КАРТА", mapWide ? "Регион   /   Север вверху" : "Город   /   Север вверху");
        int x = LEFT, y = TOP + 19, d = Math.min(cw - 146, end - y), ox = x + d / 2, oy = y + d / 2;
        Point hall = c.hall().origin;
        int range = mapWide ? 118 : c.radius() + 3;
        float unit = (d - 10) / (range * 2f);
        int rx = x + d + 8, rw = cw - d - 8;
        box(x, y, d, d, 0xFF132D30);
        edge(x, y, d, d, RULE);
        for (int i = -range / 16; i <= range / 16; i++) {
            int u = Math.round(i * 16 * unit);
            line(ox + u, y + 1, 1, d - 2, 0xFF1E393B);
            line(x + 1, oy + u, d - 2, 1, 0xFF1E393B);
        }
        for (int i = 0; i < 180; i++) {
            double a = 2 * Math.PI * i / 180;
            line(
                    ox + (int) Math.round(Math.cos(a) * unit * c.radius()),
                    oy + (int) Math.round(Math.sin(a) * unit * c.radius()),
                    1,
                    1,
                    0xFF4F9687);
        }
        var marks = new ArrayList<PlotMark>();
        var objects = new ArrayList<>(c.plots);
        if (e.camp != null) objects.add(e.camp);
        if (c.rivalEnabled && e.fort != null) objects.add(e.fort);
        for (var b : objects) {
            int dx = Math.round((b.origin.x() - hall.x()) * unit),
                    dz = Math.round((b.origin.z() - hall.z()) * unit);
            if (Math.abs(dx) > d / 2 - 5 || Math.abs(dz) > d / 2 - 5) continue;
            int a = Math.max(2, Math.round((b.rx() + .5f) * unit)),
                    z = Math.max(2, Math.round((b.rz() + .5f) * unit));
            int bx = ox + dx, bz = oy + dz;
            int color =
                    b.kind.enemy()
                            ? CORAL
                            : b == c.hall()
                                    ? GOLD
                                    : b.pending()
                                            ? BLUE
                                            : b.integrity < 60 ? 0xFFFF7F67 : 0xFF589C8E;
            int left = Math.max(x + 1, bx - a), top = Math.max(y + 1, bz - z);
            int mw = Math.min(x + d - 1, bx + a) - left, mh = Math.min(y + d - 1, bz + z) - top;
            var mark = new PlotMark(b, left, top, mw, mh);
            marks.add(mark);
            box(left, top, mw, mh, color);
        }
        var hovered = over(x, y, d, d) ? pointed(marks, mx, my) : null;
        if (hovered != null) {
            edge(hovered.x - 1, hovered.y - 1, hovered.width + 2, hovered.height + 2, PAPER);
            var b = hovered.site;
            tip(x, y, d, d, b.kind.title + "  " + b.origin.coords());
        }
        hit(
                x,
                y,
                d,
                d,
                () -> {
                    var marker = pointed(marks, mx, my);
                    if (marker != null) {
                        if (marker.site.kind.enemy()) go(Tab.RAID);
                        else choosePlot(marker.site);
                    } else if (role.manage() || role.army()) {
                        int tx = Math.round((mx - ox) / unit) + hall.x(),
                                tz = Math.round((my - oy) / unit) + hall.z();
                        send(
                                new Intent(
                                        "map_pin",
                                        0,
                                        0,
                                        "",
                                        new net.minecraft.core.BlockPos(tx, hall.y(), tz)));
                    }
                });
        for (var p : c.people)
            if (!p.deployed && p.convoy == 0 && p.pos != null)
                dot(ox, oy, d, hall, p.pos, unit, p.job.military() ? GOLD : MINT, 1);
        for (var v : c.fleet)
            if (v.remaining == 0 && !v.deployed && (!v.enemy || c.knowsRaid()))
                dot(ox, oy, d, hall, v.pos, unit, v.enemy ? CORAL : BLUE, 2);
        if (c.marker != null) dot(ox, oy, d, hall, c.marker, unit, 0xFFFFCE5B, 3);
        if (c.knowsRaid() && e.active() && e.entry != null)
            dot(ox, oy, d, hall, e.entry, unit, CORAL, 3);
        if (e.scoutedConvoy != null) dot(ox, oy, d, hall, e.scoutedConvoy, unit, GOLD, 4);
        for (var post : c.civic.posts.values())
            dot(ox, oy, d, hall, post.position(), unit, BLUE, 2);
        for (var route : c.civic.routes) {
            var a = route.first();
            var b = route.last();
            int len = Math.max(1, a.distance(b));
            for (int i = 0; i <= len; i += 2) {
                double k = (double) i / len;
                dot(
                        ox,
                        oy,
                        d,
                        hall,
                        new Point(
                                (int) Math.round(a.x() + (b.x() - a.x()) * k),
                                a.y(),
                                (int) Math.round(a.z() + (b.z() - a.z()) * k)),
                        unit,
                        SOFT,
                        0);
            }
        }
        if (minecraft.player != null
                && minecraft.level.dimension() == net.minecraft.world.level.Level.OVERWORLD)
            dot(ox, oy, d, hall, new Point(minecraft.player.blockPosition()), unit, PAPER, 2);
        btn(rx, y, rw, mapWide ? "Приблизить" : "Весь регион", () -> mapWide = !mapWide);
        txt(rx, y + 29, "Я  /  белый", PAPER, rw);
        txt(rx, y + 43, "Город  /  бирюза", MINT, rw);
        txt(rx, y + 57, "Противник", CORAL, rw);
        txt(rx, y + 76, "Лагерь", MUTED, rw);
        txt(rx, y + 88, e.camp == null ? "Идёт поиск" : e.camp.origin.coords(), PAPER, rw);
        txt(rx, y + 105, c.rivalEnabled ? "База соперника" : "Сценарий", MUTED, rw);
        txt(
                rx,
                y + 117,
                !c.rivalEnabled
                        ? "Одна держава"
                        : e.fort == null ? "Идёт поиск" : e.fort.origin.coords(),
                PAPER,
                rw);
        if (c.marker != null) {
            txt(rx, y + 139, "Метка  " + c.marker.x() + "  " + c.marker.z(), GOLD, rw);
            btn(
                    rx,
                    y + 151,
                    rw,
                    "Снять метку",
                    role.manage() || role.army() ? () -> send("map_clear") : null);
        } else wrap(rx, y + 139, rw, "Кликни в пустой точке карты для общей метки.", SOFT, 4);
        if (c.marker != null)
            gold(
                    rx,
                    end - 20,
                    rw,
                    selectedTroops.isEmpty() ? "Отряд к метке" : "Посты у метки",
                    role.army()
                            ? () -> {
                                if (selectedTroops.isEmpty())
                                    command("order", Order.ADVANCE.ordinal());
                                else {
                                    String ids =
                                            selectedTroops.stream()
                                                    .map(String::valueOf)
                                                    .collect(
                                                            java.util.stream.Collectors.joining(
                                                                    ","));
                                    if (ids.length() <= 64)
                                        send(
                                                new Intent(
                                                        "formation_map",
                                                        orderTurn,
                                                        orderShape | (assault ? 4 : 0),
                                                        ids,
                                                        c.marker.pos()));
                                }
                            }
                            : null);
        else btn(rx, end - 20, rw, "Гарнизон", () -> go(Tab.DEFENSE));
    }

    void dot(int ox, int oy, int d, Point center, Point p, float unit, int color, int r) {
        int dx = Math.round((p.x() - center.x()) * unit),
                dy = Math.round((p.z() - center.z()) * unit);
        if (Math.max(Math.abs(dx), Math.abs(dy)) >= d / 2 - r - 2) return;
        if (r >= 2) edge(ox + dx - r - 1, oy + dy - r - 1, r * 2 + 3, r * 2 + 3, INK);
        box(ox + dx - r, oy + dy - r, r * 2 + 1, r * 2 + 1, color);
    }
}
