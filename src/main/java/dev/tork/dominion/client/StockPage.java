package dev.tork.dominion.client;

import static dev.tork.dominion.Good.*;
import static dev.tork.dominion.client.Desk.*;
import static dev.tork.dominion.client.DominionClient.send;

import dev.tork.dominion.*;
import dev.tork.dominion.Wire.Intent;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.*;

import java.util.*;

/**
 * Exact-id ledger for the town chests. Selection follows an item when another player moves a stack
 * and the incoming list is re-ordered.
 */
final class StockPage {
    private static final String[] TABS = {"Склад", "Еда", "Рынок", "Казна"};
    private static final List<String> MARKET =
            List.of(WOOD.item, STONE.item, COAL.item, BREAD.item);
    private int tab, scroll, page;
    private String selected = "";

    void show(int which) {
        tab = which;
        page = scroll = 0;
        selected = "";
    }

    private List<String> list(Colony c) {
        if (tab == 1) return new ArrayList<>(c.provisions.manifest().keySet());
        if (tab == 3) return List.of(COIN.item);
        if (tab == 2) return MARKET;
        var ids = new LinkedHashSet<>(c.stock.manifest().keySet());
        ids.addAll(c.outbound.manifest().keySet());
        ids.remove(COIN.item);
        return new ArrayList<>(ids);
    }

    private static ItemStack icon(String id) {
        return new ItemStack(Materials.item(id));
    }

    private static String display(String id) {
        var stack = icon(id);
        return stack.isEmpty() ? id : stack.getHoverName().getString();
    }

    private static String advice(String id, Colony c) {
        if (id.equals(COIN.item))
            return c.founding()
                    ? "Казна откроется после завершения ратуши."
                    : "При покупке сначала платит казна, остаток берётся у покупателя."
                          + " Автоматические расходы идут только из казны.";
        if (id.equals("minecraft:wheat"))
            return "На один хлеб нужно 3 пшеницы. Для работы повара оставь её в бочке столовой.";
        if (Rations.ready(id))
            return id.equals(BREAD.item)
                    ? "Хлеб нужен для найма, походов и обучения бойцов. Резерв настраивается в"
                          + " «Управлении»."
                    : "Жители могут съесть этот предмет. Для раздачи в столовой положи его в бочку"
                          + " повара.";
        Good exact = Good.exact(id);
        if (exact != null)
            return switch (exact) {
                case WOOD ->
                        "Для стройки открой смету и выбери «Со склада». Каждая порода учитывается"
                            + " отдельно.";
                case STONE ->
                        "Нужен для подсыпки и дорог. Обычный камень и булыжник хранятся отдельно.";
                case ORE -> "Кузнец переплавляет 2 рудных железа и 1 уголь в стальной слиток.";
                case COAL ->
                        "Уголь расходует кузница. Для доставки назначь логиста и включи вывоз из"
                            + " шахты.";
                case STEEL -> "Заготовка для снаряжения и ремонта. Поступает из кузницы.";
                case FUEL ->
                        "Канистры нужны технике. Инженер получает их на нефтепромысле при наличии"
                            + " тока.";
                case AMMO ->
                        "Патроны поступают с оружейного завода. Запас расходуется при стрельбе.";
                default -> "";
            };
        return "Из сметы можно передать предметы на стройку. Если предмет не указан в смете, он"
                   + " останется на складе.";
    }

    void paint(Desk d, Colony c, Colony.Office role) {
        int w = d.w, cw = d.cw, end = d.end, y = TOP - 5;
        int cell = cw / 4;
        for (int i = 0; i < TABS.length; i++) {
            int t = i;
            d.on(LEFT + i * cell, y, cell - 3, TABS[i], i == tab, () -> show(t));
        }
        var p = Minecraft.getInstance().player;
        boolean cash = tab == 3, market = tab == 2, food = tab == 1;
        var stock = food ? c.provisions : c.stock;
        var kitchen = c.best(Kind.CANTEEN);
        boolean hasKitchen = kitchen != null && !kitchen.pending();
        String foodHelp =
                hasKitchen
                        ? "Повар берёт еду из бочки столовой. Ящик в ратуше служит запасом. Логист"
                              + " носит продукты повару."
                        : "Голодный житель берёт еду здесь. 3 пшеницы дают 1 хлеб. Назначь логиста"
                              + " для доставки со склада или брось еду рядом с жителем.";
        String disabled =
                !role.manage()
                        ? "Только глава или управляющий может забирать вещи."
                        : p.isSpectator()
                                ? "Спустись на землю для доступа к вещам."
                                : !Warehouse.nearby(p, c)
                                        ? "Вернись в город к ратуше · " + c.hall().origin.coords()
                                        : food && (c.hall().pending() || !c.hall().active())
                                                ? "Заверши работы в ратуше."
                                                : food && c.crate == null
                                                        ? "Проверь место у бочки и верстака в"
                                                              + " ратуше."
                                                        : cash && c.founding()
                                                                ? "Казна откроется после завершения"
                                                                      + " ратуши."
                                                                : "";
        var ids = list(c);
        int start = y + 41, width = cw * 44 / 100;
        int rows = Math.max(1, (end - start - 24) / 22);
        int focus = Math.max(0, ids.indexOf(selected));
        if (!ids.isEmpty()) selected = ids.get(focus);
        scroll = Math.clamp(scroll, 0, Math.max(0, ids.size() - rows));
        if (focus < scroll) scroll = focus;
        if (focus >= scroll + rows) scroll = focus - rows + 1;
        if (!ids.isEmpty()) {
            d.scroller = n -> selected = ids.get(Math.clamp(focus + n, 0, ids.size() - 1));
            d.btn(
                    LEFT + width - 49,
                    y + 21,
                    21,
                    "‹",
                    focus > 0 ? () -> d.scroller.accept(-1) : null);
            d.btn(
                    LEFT + width - 25,
                    y + 21,
                    21,
                    "›",
                    focus + 1 < ids.size() ? () -> d.scroller.accept(1) : null);
        }
        d.txt(
                LEFT + 3,
                y + 27,
                ids.isEmpty() ? "Пусто" : "Позиция  " + (focus + 1) + " / " + ids.size(),
                MUTED,
                width - 55);
        for (int i = scroll; i < Math.min(ids.size(), scroll + rows); i++) {
            int yy = start + (i - scroll) * 22;
            String id = ids.get(i);
            int held = stock.get(id), travel = food ? 0 : c.outbound.get(id);
            d.box(
                    LEFT,
                    yy,
                    width - 4,
                    20,
                    i == focus ? SELECT : d.over(LEFT, yy, width - 4, 20) ? PRESS : ROW);
            if (i == focus) d.line(LEFT, yy, 2, 20, MINT);
            d.g.item(icon(id), LEFT + 4, yy + 2);
            d.txt(LEFT + 24, yy + 6, display(id), PAPER, width - 75);
            d.right(
                    LEFT + width - 10,
                    yy + 6,
                    String.valueOf(held),
                    held == 0 ? MUTED : cash ? GOLD : MINT,
                    43);
            d.hit(LEFT, yy, width - 4, 20, () -> selected = id);
            d.tip(
                    LEFT,
                    yy,
                    width - 4,
                    20,
                    display(id)
                            + " ×"
                            + held
                            + (travel == 0 ? "" : " · в пути " + travel)
                            + "\n"
                            + id);
        }
        if (ids.size() > rows) {
            int height = rows * 22 - 2;
            d.line(LEFT + width - 3, start, 2, height, RULE);
            d.line(
                    LEFT + width - 3,
                    start + scroll * height / ids.size(),
                    2,
                    Math.max(3, rows * height / ids.size()),
                    MINT);
        }
        if (ids.isEmpty())
            d.wrap(
                    LEFT + 4,
                    start + 6,
                    width - 11,
                    tab == 1
                            ? "В ящике пусто. Положи хлеб, яблоки, морковь или 3 пшеницы. Склад и"
                                  + " ящик открываются отдельно."
                            : "Открой ячейки или возьми предмет в руку и нажми «Внести».",
                    SOFT,
                    6);
        var hand = p.getMainHandItem();
        var offer = food ? Delivery.provisions(c, hand) : Delivery.offer(c, hand);
        boolean coin = hand.is(Dominion.COIN);
        String noOffer =
                role == Colony.Office.OBSERVER || p.isSpectator()
                        ? "Поставка недоступна в этой роли."
                        : !Warehouse.nearby(p, c)
                                ? "Для поставки вернись в город."
                                : food && c.hall().pending()
                                        ? "Дождись завершения ратуши."
                                        : food && c.crate == null
                                                ? "Освободи место в ратуше рядом с бочкой."
                                                : food
                                                                && !hand.isEmpty()
                                                                && !Rations.accepts(
                                                                        Materials.id(
                                                                                hand.getItem()))
                                                        ? "Подойдёт обычная готовая еда или"
                                                              + " пшеница. Клади монеты в казну."
                                                        : coin && c.founding()
                                                                ? "Сначала закончи ратушу."
                                                                : hand.isEmpty()
                                                                        ? "Возьми стопку в основную"
                                                                              + " руку или открой"
                                                                              + " ячейки справа."
                                                                        : !Warehouse.accepted(hand)
                                                                                ? "Нужна обычная"
                                                                                      + " стопка"
                                                                                      + " без особых"
                                                                                      + " свойств."
                                                                                      + " Снаряжение"
                                                                                      + " и контейнеры"
                                                                                      + " храни в"
                                                                                      + " обычных"
                                                                                      + " сундуках."
                                                                                : offer == null
                                                                                                && food
                                                                                        ? "Ящик полон."
                                                                                              + " Освободи"
                                                                                              + " место."
                                                                                        : offer
                                                                                                        == null
                                                                                                ? "Закончилось"
                                                                                                      + " место."
                                                                                                      + " Освободи"
                                                                                                      + " ячейку"
                                                                                                      + " или улучши"
                                                                                                      + " склад."
                                                                                                : "";
        d.btn(
                LEFT,
                end - 20,
                width - 4,
                offer == null
                        ? "Внести из руки"
                        : (food ? "В припасы ×" : coin ? "В казну ×" : "На склад ×")
                                + offer.amount(),
                noOffer.isEmpty()
                        ? () -> {
                            send(
                                    new Intent(
                                            food ? "feed" : "donate",
                                            0,
                                            offer.amount(),
                                            offer.item()));
                            show(food ? 1 : coin ? 3 : 0);
                            selected = offer.item();
                        }
                        : null);
        d.tip(
                LEFT,
                end - 20,
                width - 4,
                19,
                noOffer.isEmpty()
                        ? hand.getHoverName().getString()
                                + " ×"
                                + offer.amount()
                                + " → "
                                + (food ? "ящик припасов" : coin ? "казна" : "склад")
                                + ". Забрать можно через ячейки."
                        : noOffer);
        int sx = LEFT + width + 4, sw = cw - width - 4;
        int x = sx + 9, u = sw - 18;
        int pages = food ? stock.pages(false) : Warehouse.pages(c, cash);
        page = Math.clamp(page, 0, pages - 1);
        d.txt(
                sx + 2,
                y + 27,
                (food ? "Припасы" : cash ? "Казна" : "Ячейки")
                        + "   "
                        + stock.used(cash)
                        + " / "
                        + pages * 54,
                SOFT,
                sw);
        d.tile(sx, start, sw, end - start);
        int half = (u - 4) / 2, foot = end - 26;
        if (ids.isEmpty()) {
            d.txt(x, start + 10, food ? "Еда в ратуше" : "Как пополнить склад", GOLD, u);
            d.wrap(
                    x,
                    start + 26,
                    u,
                    food
                            ? foodHelp
                            : "Нажми «Открыть ячейки». Перенеси стопку с зажатым Shift. В казне"
                                  + " хранятся монеты. Для обмена нужен глава или управляющий в"
                                  + " городе.",
                    SOFT,
                    Math.min(7, Math.max(3, (foot - 51 - (start + 26)) / 11)));
            if (food) d.btn(x, foot - 46, u, "Перейти на склад", () -> show(0));
        } else {
            String id = ids.get(focus);
            var icon = icon(id);
            int held = stock.get(id);
            d.g.item(icon, x, start + 5);
            d.txt(x + 21, start + 9, display(id), PAPER, u - 21);
            d.tip(x, start + 4, u, 19, display(id) + "\n" + id);
            d.txt(
                    x,
                    start + 26,
                    (food ? "В ящике  " : cash ? "В казне  " : "На складе  ")
                            + held
                            + (food
                                    ? "    ·    На складе  " + c.stock.get(id)
                                    : market || cash
                                            ? "    ·    У тебя  "
                                                    + (cash
                                                            ? Warehouse.pocket(p)
                                                            : Materials.available(p, id))
                                            : c.outbound.get(id) > 0
                                                    ? "    ·    В пути  " + c.outbound.get(id)
                                                    : "    ·    У тебя  "
                                                            + Materials.available(p, id)),
                    cash ? GOLD : MINT,
                    u);
            d.line(x, start + 40, u, 1, RULE);
            int hintRows = Math.max(2, (foot - 51 - (start + 47)) / 11);
            String text =
                    food
                            ? foodHelp
                            : market
                                    ? (c.level(Kind.MARKET) == 0
                                            ? "Построй рынок, чтобы покупать и продавать партии по"
                                                  + " 10 штук."
                                            : "Партия — 10 шт. Цена в монетах. Выручка поступит в"
                                                  + " казну. Для продажи нужен запас сверх"
                                                  + " резерва.")
                                    : advice(id, c);
            d.wrap(x, start + 47, u, text, SOFT, hintRows);
            if (food) {
                d.btn(
                        x,
                        foot - 46,
                        u,
                        "Перейти на склад",
                        () -> {
                            show(0);
                            selected = id;
                        });
                d.tip(
                        x,
                        foot - 46,
                        u,
                        19,
                        "На складе найди нужную стопку и забери её. Для переноса открой ящик"
                            + " припасов и нажми Shift + клик.");
            } else if (market) {
                Good good = Good.exact(id);
                boolean can = role.manage() && c.level(Kind.MARKET) > 0;
                d.btn(
                        x,
                        foot - 46,
                        half,
                        "Купить  " + c.buyPrice(),
                        can ? () -> send(new Intent("trade", good.ordinal(), 1, "")) : null);
                d.btn(
                        x + half + 4,
                        foot - 46,
                        half,
                        "Продать  " + c.sellPrice(),
                        can ? () -> send(new Intent("trade", good.ordinal(), 0, "")) : null);
            } else {
                int n = Math.min(held, icon.getMaxStackSize());
                boolean can = disabled.isEmpty() && n > 0 && !icon.isEmpty() && id.length() <= 256;
                d.btn(
                        x,
                        foot - 46,
                        half,
                        "Взять 1",
                        can ? () -> send(new Intent("withdraw", 1, 0, id)) : null);
                d.btn(
                        x + half + 4,
                        foot - 46,
                        half,
                        "Взять " + n,
                        can && n > 1 ? () -> send(new Intent("withdraw", n, 0, id)) : null);
                d.tip(
                        x,
                        foot - 46,
                        u,
                        19,
                        !disabled.isEmpty()
                                ? disabled
                                : "Перенести предметы в твой инвентарь. Если места мало, остаток"
                                      + " останется в ячейках.");
            }
        }
        int labelWidth = u;
        if (pages > 1) {
            labelWidth -= 52;
            d.btn(x + labelWidth, foot - 23, 24, "‹", page > 0 ? () -> page-- : null);
            d.btn(x + labelWidth + 26, foot - 23, 24, "›", page + 1 < pages ? () -> page++ : null);
        }
        var depot = c.best(cash ? Kind.HALL : Kind.STORE);
        String place =
                food && c.crate != null
                        ? "Ящик · " + c.crate.coords()
                        : depot != null && depot.bin != null
                                ? "Shift + ПКМ · " + depot.bin.coords()
                                : cash
                                        ? "Ратуша · " + c.hall().origin.coords()
                                        : "Перенос стопки · Shift + клик";
        d.txt(
                x,
                foot - 17,
                pages > 1
                        ? "Страница " + (page + 1) + " / " + pages
                        : disabled.isEmpty() ? place : disabled,
                disabled.isEmpty() ? MUTED : CORAL,
                labelWidth);
        d.gold(
                x,
                foot,
                u,
                food ? "Ящик припасов" : cash ? "Открыть казну" : "Открыть ячейки",
                disabled.isEmpty()
                        ? () ->
                                send(
                                        new Intent(
                                                food ? "pantry" : "storage",
                                                cash ? 1 : 0,
                                                page,
                                                ""))
                        : null);
        d.tip(
                x,
                foot,
                u,
                19,
                disabled.isEmpty()
                        ? place
                                + "\n"
                                + (food
                                        ? foodHelp
                                        : cash
                                                ? "Казна принимает только монеты."
                                                : "Склад принимает обычные стопки. Для монет выбери"
                                                      + " «Казна».")
                        : disabled);
    }
}
