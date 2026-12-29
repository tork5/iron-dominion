package dev.tork.dominion.client;

import static dev.tork.dominion.FieldKit.*;
import static dev.tork.dominion.client.DominionClient.send;

import dev.tork.dominion.*;
import dev.tork.dominion.Wire.*;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.*;

import java.util.*;

/** A single resident inspector, shared by right click, the people list and the barracks. */
final class ResidentScreen extends Desk {
    private final Tablet parent;
    private final UUID town;
    private final int barracks;
    private View view;
    private Colony city;
    private int id, page, toolPage;
    private Citizen mannequin;
    private int sampleAt, sampleIndex;

    ResidentScreen(Tablet parent, View view, int id, int page, int post) {
        this.parent = parent;
        this.town = view.city().id;
        this.id = id;
        this.page = page;
        this.barracks = post;
        update(view);
    }

    void update(View next) {
        view = next;
        city = next.city();
        if (city == null || !town.equals(city.id) || city.person(id) == null) {
            Minecraft.getInstance().gui.setScreen(null);
            return;
        }
        if (!next.message().isEmpty()) {
            toast(next.message(), next.event().equals("error"));
        }
    }

    private List<Person> selection() {
        return barracks == 0
                ? city.people
                : city.people.stream()
                        .filter(
                                p ->
                                        p.job == Job.GUARD
                                                && (p.workplace == barracks || p.workplace == 0))
                        .toList();
    }

    private void cycle(int dir) {
        var people = selection();
        if (people.isEmpty()) return;
        int n = Math.floorMod(people.indexOf(city.person(id)) + dir, people.size());
        id = people.get(n).id;
        toolPage = 0;
        until = 0;
    }

    @Override
    public void onClose() {
        if (parent == null) {
            super.onClose();
            return;
        }
        parent.updateState(view);
        Minecraft.getInstance().gui.setScreen(parent);
    }

    private void profession() {
        Tablet screen = parent == null ? new Tablet(view) : parent;
        screen.updateState(view);
        screen.selectPerson(id, true);
        Minecraft.getInstance().gui.setScreen(screen);
    }

    private void meter(int x, int y, int u, String title, int amount, int max, int color) {
        txt(x, y, title, SOFT, u - 41);
        right(x + u, y, max == 100 ? amount + "%" : amount + "/" + max, color, 40);
        bar(x, y + 13, u, amount, max, color);
    }

    private void icons(int x, int y, int width, FieldKit kit, Person p) {
        int n = 0;
        List<Item> worn = new ArrayList<>(6);
        for (var slot : Loadout.Slot.values())
            if (slot != Loadout.Slot.AMMO && p.gear.worn(slot)) worn.add(p.gear.item(slot));
        if (!p.toolId.isEmpty()) worn.add(Materials.item(p.toolId));
        if (worn.isEmpty()) {
            mid(x, y + 6, width, "Обычная одежда", MUTED);
            return;
        }
        int start = x + (width - 20 * worn.size()) / 2;
        for (var item : worn) {
            int xx = start + n++ * 20;
            box(xx, y, 19, 19, INK);
            var stack = new ItemStack(item);
            g.item(stack, xx + 1, y + 1);
            tip(xx, y, 19, 19, stack.getHoverName().getString());
        }
    }

    private FieldKit preview(Person p) {
        return page != 2 && p.offDuty(city) ? CIVIL : FieldKit.of(city, p);
    }

    @Override
    void paint() {
        if (city == null || minecraft.level == null) return;
        var p = city.person(id);
        if (p == null) return;
        var access = city.office(view.self());
        int side = Math.clamp((w - 28) * 3 / 10, 144, 190);
        int x = side + 18, u = w - x - 11, top = 44, foot = end - 20;
        var kit = preview(p);
        line(1, 1, 4, 34, THREAD[city.color]);
        txt(13, 8, p.displayName(), PAPER, side + 20);
        txt(13, 21, p.job.title + "  ·  ур. " + p.skill(), GOLD, side + 10);
        int left = side + 31, tab = (w - left - 39) / 3;
        for (int i = 0; i < 3; i++) {
            int chosen = i;
            on(
                    left + i * tab,
                    8,
                    tab - 3,
                    switch (i) {
                        case 0 -> "Сводка";
                        case 1 -> "Характер";
                        default -> "Снаряжение";
                    },
                    page == i,
                    () -> page = chosen);
        }
        btn(w - 30, 8, 21, "×", this::onClose);
        tile(10, top, side - 1, foot - top - 6);
        int portraitH = foot - top - 63;
        box(14, top + 4, side - 9, portraitH, BACK);
        line(25, top + portraitH - 6, side - 31, 1, RULE);
        if (mannequin == null) {
            mannequin = new Citizen(Dominion.CITIZEN, minecraft.level);
            // ItemModelResolver uses getId() as a stable render seed even for offline GUI models.
            mannequin.setId(-37571);
        }
        mannequin.preview(p, kit, city.color, page != 2 && p.offDuty(city));
        portrait(14, top + 4, side - 9, portraitH, mannequin);
        icons(11, foot - 55, side - 2, kit, p);
        mid(
                14,
                foot - 27,
                side - 9,
                p.female()
                        ? "Женщина  ·  " + p.age(city.clock) + " г."
                        : "Мужчина  ·  " + p.age(city.clock) + " г.",
                SOFT);
        var people = selection();
        int at = people.indexOf(p);
        btn(10, foot, 27, "‹", people.size() > 1 ? () -> cycle(-1) : null);
        btn(side - 18, foot, 27, "›", people.size() > 1 ? () -> cycle(1) : null);
        mid(38, foot + 6, side - 57, at < 0 ? "—" : (at + 1) + "  /  " + people.size(), GOLD);
        scroller = this::cycle;
        {
            tile(x, top, u, foot - top - 6);
            if (page == 0) summary(p, x + 10, top + 10, u - 20, foot - 7);
            else if (page == 1) character(p, x + 10, top + 10, u - 20, foot - 7);
            else equipment(p, x + 8, top + 7, u - 16, foot - 7);
            int third = (u - 8) / 3;
            gold(x, foot, third, "Профессия", access.manage() ? this::profession : null);
            btn(
                    x + third + 4,
                    foot,
                    third,
                    "Вещи · " + p.carried(),
                    access.manage() ? () -> send(new Intent("bag", id, 0, "")) : null);
            tip(
                    x + third + 4,
                    foot,
                    third,
                    19,
                    "Подойди к жителю для обмена предметами. Shift + ПКМ пустой рукой сразу"
                            + " открывает рюкзак.");
            int last = x + 2 * third + 8;
            if (!Tools.required(p.job).isBlank()) {
                var post = city.plot(p.workplace);
                int max = Tools.limit(post, p.job);
                int pick = Tools.suggest(minecraft.player, p.job, max);
                var offered =
                        pick < 0 ? ItemStack.EMPTY : minecraft.player.getInventory().getItem(pick);
                String token = Tools.descriptor(offered);
                btn(
                        last,
                        foot,
                        u - 2 * third - 8,
                        p.toolId.isEmpty()
                                ? (pick < 0 ? "Инструменты" : Tools.giveLabel(p.job))
                                : "Забрать",
                        access.manage()
                                ? () -> {
                                    if (!p.toolId.isEmpty()) send(new Intent("tool", id, 1, ""));
                                    else if (pick < 0) page = 2;
                                    else send(new Intent("tool", id, 2 + pick, token));
                                }
                                : null);
                tip(
                        last,
                        foot,
                        u - 2 * third - 8,
                        p.toolId.isEmpty() ? 19 : 20,
                        p.toolId.isEmpty()
                                ? (pick < 0
                                        ? "Открой список в разделе «Снаряжение»."
                                        : offered.getHoverName().getString()
                                                + " · ячейка "
                                                + (pick + 1)
                                                + ". Другой инструмент можно выбрать во вкладке"
                                                + " «Снаряжение».")
                                : "Забрать инструмент с оставшейся прочностью.");
            } else
                btn(
                        last,
                        foot,
                        u - 2 * third - 8,
                        "Отдых",
                        access.manage() && p.ready()
                                ? () -> send(new Intent("rest", id, 0, ""))
                                : null);
        }
        btn(10, h - 22, 82, "Голос  ▷", ticks >= sampleAt ? this::listen : null);
        tip(
                10,
                h - 22,
                82,
                19,
                "Проверить голос на этом компьютере. Следующее нажатие сменит реплику. "
                        + volumeLabel());
        txt(
                101,
                h - 16,
                barracks == 0
                        ? "Колёсико · соседний житель     Esc · назад"
                        : "Казармы №" + barracks + "   Колёсико · другой боец",
                MUTED,
                w - 209);
        right(w - 11, h - 16, city.name, THREAD[city.color], 94);
    }

    private String volumeLabel() {
        var opts = minecraft.options;
        int master =
                Math.round(
                        100 * opts.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER));
        int neutral =
                Math.round(
                        100 * opts.getSoundSourceVolume(net.minecraft.sounds.SoundSource.NEUTRAL));
        return "Общая громкость " + master + "% · Дружелюбные существа " + neutral + "%";
    }

    private void listen() {
        sampleAt = ticks + 20;
        var sound =
                switch (sampleIndex++ % 3) {
                    case 0 -> Dominion.HELLO;
                    case 1 -> Dominion.THANKS;
                    default -> Dominion.FEAR;
                };
        var source = net.minecraft.sounds.SoundSource.NEUTRAL;
        var opts = minecraft.options;
        boolean muted =
                opts.getSoundSourceVolume(source) <= 0
                        || opts.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) <= 0;
        if (!muted)
            minecraft
                    .getSoundManager()
                    .play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forPreview(
                                    sound, source, .68f));
        toast((muted ? "Включи звук · " : "") + volumeLabel(), muted);
    }

    private String request(Person p) {
        if (p.inBed || p.underPressure() || !p.ready() || p.seated || p.panicUntil > city.clock)
            return "";
        if (p.job == Job.FREE)
            return city.count(Job.BUILDER) == 0 && city.requirement(Job.BUILDER).isEmpty()
                    ? "Могу строить. Назначь меня через «Профессия»."
                    : "Ищу работу. Выбери «Профессия».";
        var post = city.plot(p.workplace);
        if (post == null && city.level(p.job.post) == 0 && !city.founding())
            return "Мне нужно рабочее место · " + p.job.post.title + ".";
        if (!p.gear.need(city, p.job).isBlank())
            return "Мне нужны предметы · " + p.gear.need(city, p.job) + ". Открой «Снаряжение».";
        if (!Tools.required(p.job).isEmpty() && p.toolId.isEmpty())
            return "Мне нужен инструмент · " + Tools.required(p.job) + ". Открой «Снаряжение».";
        if (p.job == Job.LOGGER && post != null && post.zoneStart == null)
            return "Укажи два угла · «Постройки» → "
                    + post.kind.title
                    + " №"
                    + post.id
                    + " → «Участок».";
        var site = city.current();
        if (p.job == Job.BUILDER && site != null && site.remaining() > 0)
            return "Жду материалы · "
                    + site.kind.title
                    + " → «Смета». Осталось "
                    + site.remaining()
                    + " шт.";
        return "";
    }

    private void summary(Person p, int x, int y, int u, int end) {
        int half = (u - 14) / 2;
        int spirit = p.spirits(city.clock);
        txt(
                x,
                y,
                p.mood(city.clock) + "  ·  " + spirit + "%",
                spirit >= 58 ? MINT : spirit < 38 ? CORAL : GOLD,
                u);
        tip(
                x,
                y,
                u,
                12,
                "Настроение зависит от сил, пропущенных обедов, недавних событий, привязанности,"
                        + " страха и травм.");
        String request = request(p);
        txt(
                x,
                y + 15,
                request.isEmpty() ? p.status() : "«" + request + "»",
                request.isEmpty() ? SOFT : MINT,
                u);
        String place = p.pos == null ? "" : " · " + p.pos.coords();
        tip(x, y + 13, u, 13, (request.isEmpty() ? "" : request + "\n") + p.status() + place);
        meter(x, y + 34, half, "Здоровье", (int) Math.ceil(p.health), 20, CORAL);
        meter(x + half + 14, y + 34, half, "Силы", p.energy, 100, MINT);
        line(x, y + 59, u, 1, RULE);
        txt(x, y + 68, "ХАРАКТЕРИСТИКИ", GOLD, half + 8);
        right(x + u, y + 68, "Опыт  " + p.xp, SOFT, half);
        tip(x, y + 66, u, 14, Stats.guide(p, p.job, city.traditional));
        var important = List.of(Stats.forJob(p.job));
        for (var stat : Stats.values()) {
            int k = stat.ordinal(), xx = x + (k % 2) * (half + 14), yy = y + 85 + (k / 2) * 19;
            int value = p.stat(stat);
            boolean relevant = p.job != Job.FREE && important.contains(stat);
            txt(xx, yy, stat.title, relevant ? MINT : PAPER, half - 23);
            right(xx + half, yy, Integer.toString(value), relevant ? MINT : SOFT, 22);
            line(xx, yy + 11, half, 2, INK);
            int base = p.baseStat(stat);
            int scale = Math.max(10, value);
            int natural = Math.clamp(base * half / scale, 0, half);
            if (natural > 0) line(xx, yy + 11, natural, 2, relevant ? MINT : RULE);
            if (value > base) line(xx + natural, yy + 11, value * half / scale - natural, 2, GOLD);
            tip(xx, yy, half, 16, stat.explain(p, city.traditional));
        }
        var post = city.plot(p.workplace);
        String home =
                p.home == 0 ? "Нет места" : p.home == city.hall().id ? "Ратуша" : "Дом №" + p.home;
        txt(
                x,
                y + 146,
                home
                        + "   ·   "
                        + (post == null ? "Нет рабочего места" : post.kind.title + " №" + post.id),
                PAPER,
                u);
        txt(
                x,
                y + 162,
                "Боевой дух  ·  "
                        + (p.underPressure() ? "Ищет укрытие" : "Страх " + p.fear + "%")
                        + "     Победы  "
                        + p.kills,
                SOFT,
                u);
        if (end - y >= 194) {
            txt(x, y + 182, Stats.output(p, p.job), MINT, u);
            tip(x, y + 179, u, 15, Stats.guide(p, p.job, city.traditional));
        }
        if (end - y >= 210)
            wrap(
                    x,
                    y + 199,
                    u,
                    p.memory.isBlank() ? p.job.hint : p.memory,
                    MUTED,
                    Math.min(3, (end - y - 199) / 11));
    }

    private void character(Person p, int x, int y, int u, int end) {
        txt(x, y, p.temper().title + "    ·    " + p.trait().title, GOLD, u);
        wrap(x, y + 16, u, p.trait().hint, PAPER, 2);
        line(x, y + 44, u, 1, RULE);
        txt(x, y + 52, "ОТНОШЕНИЯ", GOLD, u);
        int row = 0;
        var links =
                p.bond.entrySet().stream()
                        .filter(e -> city.person(e.getKey()) != null)
                        .sorted(
                                Comparator.comparingInt(
                                        (Map.Entry<Integer, Integer> e) -> -Math.abs(e.getValue())))
                        .limit(3)
                        .toList();
        for (var e : links) {
            var other = city.person(e.getKey());
            int yy = y + 69 + row++ * 14;
            txt(x, yy, other.name, PAPER, u - 95);
            int value = e.getValue();
            String label =
                    p.attachment == other.id
                            ? "Привязанность"
                            : value >= 30
                                    ? "Дружба"
                                    : value <= -30
                                            ? "Вражда"
                                            : value < 0 ? "Неприязнь" : "Симпатия";
            right(x + u, yy, label, value < 0 ? CORAL : MINT, 94);
            tip(x, yy, u, 13, "Отношение · " + value);
        }
        if (row == 0) txt(x, y + 69, "Пока нет близких связей", MUTED, u);
        txt(x, y + 118, "ПОСЛЕДНИЕ СОБЫТИЯ", GOLD, u);
        int yy = y + 134;
        if (p.memories.isEmpty()) txt(x, yy, "Пока нет воспоминаний", MUTED, u);
        for (var memory : p.memories) {
            if (yy + 11 > end) break;
            txt(
                    x,
                    yy,
                    memory.text(),
                    memory.weight() < 0 ? CORAL : memory.weight() > 0 ? MINT : SOFT,
                    u);
            tip(x, yy, u, 13, memory.text());
            yy += 15;
        }
    }

    private void equipment(Person p, int x, int y, int u, int end) {
        var inv = minecraft.player.getInventory();
        var role = city.office(view.self());
        boolean allowed = role.manage() || p.job.military() && role.army();
        var post = city.plot(p.workplace);
        int level = Tools.limit(post, p.job);
        var slots = new ArrayList<Loadout.Slot>();
        for (var slot : Loadout.Slot.values())
            if (p.job.military() || slot.armor() || p.gear.worn(slot)) slots.add(slot);
        boolean hasTool = !Tools.required(p.job).isBlank() || !p.toolId.isEmpty();
        int cells = slots.size() + (hasTool ? 1 : 0), width = Math.min(68, (u + 3) / cells);
        txt(x, y, "Надето   ·   нажми на вещь, чтобы снять", GOLD, u);
        for (int i = 0; i < cells; i++) {
            int xx = x + i * width;
            boolean tool = i == slots.size();
            var slot = tool ? null : slots.get(i);
            String key = tool ? p.toolId : p.gear.id(slot);
            int left = tool ? p.durability : p.gear.left(slot);
            String title = tool ? "Инстр." : slot == Loadout.Slot.AMMO ? "Запас" : slot.title;
            box(
                    xx,
                    y + 14,
                    width - 3,
                    36,
                    key.isBlank() ? INK : over(xx, y + 14, width - 3, 36) ? PRESS : SELECT);
            mid(xx, y + 38, width - 3, title, key.isBlank() ? MUTED : PAPER);
            if (!key.isEmpty()) {
                var icon = new ItemStack(Materials.item(key));
                g.item(icon, xx + (width - 19) / 2, y + 17);
                boolean ammo = slot == Loadout.Slot.AMMO;
                String value = ammo ? " × " + left : " · " + left + " / " + icon.getMaxDamage();
                if (ammo) right(xx + width - 4, y + 27, "" + left, GOLD, width - 6);
                if (allowed)
                    hit(
                            xx,
                            y + 14,
                            width - 3,
                            36,
                            () -> {
                                if (tool) send(new Intent("tool", p.id, 1, ""));
                                else
                                    send(
                                            new Intent(
                                                    "gear",
                                                    p.id,
                                                    36 + slot.ordinal(),
                                                    p.gear.token(slot)));
                            });
                tip(
                        xx,
                        y + 14,
                        width - 3,
                        36,
                        icon.getHoverName().getString()
                                + value
                                + "\n"
                                + (allowed
                                        ? "Нажми, чтобы вернуть в свой инвентарь."
                                        : "Нет полномочий."));
            } else {
                mid(xx, y + 22, width - 3, "–", MUTED);
                tip(
                        xx,
                        y + 14,
                        width - 3,
                        36,
                        tool ? Tools.required(p.job) : slot.title + " · пусто");
            }
        }
        String missing = p.gear.need(city, p.job);
        if (hasTool && p.toolId.isEmpty()) missing = Tools.required(p.job);
        String note;
        if (!missing.isEmpty()) note = "Нужно выдать · " + missing;
        else if (p.job == Job.FREE) note = "Сначала назначь профессию.";
        else {
            var pair = Stats.forJob(p.job);
            int a = p.stat(pair[0]) - p.baseStat(pair[0]),
                    b = p.stat(pair[1]) - p.baseStat(pair[1]);
            note =
                    a + b > 0
                            ? "От формы · "
                                    + pair[0].title
                                    + " +"
                                    + a
                                    + "    "
                                    + pair[1].title
                                    + " +"
                                    + b
                            : p.job.military()
                                    ? p.gear.weapon().title
                                            + " · "
                                            + (p.gear.worn(Loadout.Slot.SHIELD)
                                                    ? "со щитом"
                                                    : "без щита")
                                    : "Форма по профессии даёт бонус к навыкам.";
        }
        txt(x, y + 57, note, missing.isBlank() ? MINT : CORAL, u);
        y += 74;
        var options = new ArrayList<Integer>();
        for (int i = 0; i < 36; i++) {
            var stack = inv.getItem(i);
            var slot = Loadout.classify(stack);
            if (Tools.fits(p.job, stack) || slot != null && (p.job.military() || slot.armor()))
                options.add(i);
        }
        int rows = Math.max(1, (end - y - 24) / 24);
        int pages = Math.max(1, (options.size() + rows - 1) / rows);
        toolPage = Math.clamp(toolPage, 0, pages - 1);
        txt(x, y + 4, "Твой инвентарь", GOLD, u - 96);
        if (pages > 1) {
            btn(x + u - 88, y - 2, 21, "‹", toolPage > 0 ? () -> toolPage-- : null);
            mid(x + u - 67, y + 4, 46, (toolPage + 1) + " / " + pages, PAPER);
            btn(x + u - 21, y - 2, 21, "›", toolPage < pages - 1 ? () -> toolPage++ : null);
        }
        y += 20;
        if (options.isEmpty()) {
            wrap(
                    x,
                    y + 4,
                    u,
                    p.job.military()
                            ? "Положи оружие, щит, доспехи или стрелы в свой инвентарь. Для быстрой"
                                  + " выдачи возьми вещь и нажми Shift + ПКМ по жителю."
                            : "Возьми одежду или рабочий инструмент в свой инвентарь. Предмет в"
                                  + " руке можно передать через Shift + ПКМ.",
                    SOFT,
                    4);
        }
        for (int i = 0; i < rows && i + toolPage * rows < options.size(); i++) {
            int n = options.get(toolPage * rows + i), yy = y + 24 * i;
            var stack = inv.getItem(n);
            boolean tool = Tools.fits(p.job, stack);
            var slot = tool ? null : Loadout.classify(stack);
            String why =
                    tool
                            ? (Tools.allowed(p.job, stack, level)
                                    ? ""
                                    : "Нужен уровень выше · доступно " + Tools.tierName(level))
                            : p.gear.check(city, p, stack);
            String token = tool ? Tools.descriptor(stack) : Loadout.offer(p, stack);
            boolean swap = tool ? !p.toolId.isBlank() : p.gear.worn(slot);
            String name = stack.getHoverName().getString();
            String info =
                    (tool ? "Инструмент" : slot.title)
                            + " · "
                            + (slot == Loadout.Slot.AMMO
                                    ? stack.getCount() + " шт."
                                    : (stack.getMaxDamage() - stack.getDamageValue())
                                            + " / "
                                            + stack.getMaxDamage());
            box(x, yy, u, 22, ROW);
            g.item(stack, x + 3, yy + 3);
            txt(x + 23, yy + 3, name, stack.isEnchanted() ? BLUE : PAPER, u - 100);
            txt(x + 23, yy + 13, why.isEmpty() ? info : why, why.isEmpty() ? SOFT : CORAL, u - 100);
            btn(
                    x + u - 74,
                    yy + 1,
                    73,
                    swap
                            ? (slot == Loadout.Slot.AMMO
                                            && p.gear.id(slot).equals(Materials.id(stack.getItem()))
                                    ? "Добавить"
                                    : "Заменить")
                            : "Выдать",
                    allowed && why.isEmpty()
                            ? () ->
                                    send(
                                            new Intent(
                                                    tool ? "tool" : "gear",
                                                    p.id,
                                                    tool ? n + 2 : n,
                                                    token))
                            : null);
            tip(
                    x,
                    yy,
                    u,
                    22,
                    name
                            + " · ячейка "
                            + (n + 1)
                            + "\n"
                            + (why.isEmpty()
                                    ? info + (swap ? " · старая вещь вернётся в инвентарь" : "")
                                    : why));
        }
    }
}
