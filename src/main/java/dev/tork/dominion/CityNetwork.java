package dev.tork.dominion;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.world.level.gamerules.GameRule;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CityNetwork {
    public static final class Options {
        public static final GameRule<Boolean> EXPANSION =
                GameRuleBuilder.forBoolean(true).buildAndRegister(Dominion.id("city_expansion"));

        private Options() {}
    }

    public static final int SPACING = 220;
    static final Cargo FOUNDING =
            Cargo.supplies(120, 100, 0).add(Good.BREAD, 36).add(Good.COIN, 40);
    public static final int MAX_LOAD = 64;

    public record Town(
            UUID id,
            String name,
            Point position,
            boolean capital,
            int tier,
            int people,
            boolean underAttack,
            int warning,
            boolean loaded,
            String supplies) {}

    record Shipment(int id, UUID target, Good good, int amount, int arrival) {}

    public record ShipmentView(
            int id,
            UUID source,
            String from,
            String to,
            Good good,
            int amount,
            int seconds,
            boolean blocked) {}

    private CityNetwork() {}

    static String expansionIssue(DominionData data, Colony city, boolean enabled) {
        if (!enabled) return "Основание новых городов отключено в правилах мира";
        var capital = city.capital();
        if (!capital.hall().active() || capital.hall().tier < 3)
            return "Нужна действующая ратуша столицы III";
        if (data.towns(city).size() >= capital.hall().tier - 1)
            return "Достигнут предел городов для уровня столицы";
        if (capital.conflict.active())
            return capital.knowsRaid()
                    ? "Сначала отрази нападение на столицу"
                    : "Экспедиции временно недоступны";
        if (!capital.stock.covers(FOUNDING))
            return "Столице не хватает · " + capital.stock.shortage(FOUNDING);
        if (capital.civic.operations.lendable(capital, Good.BREAD) < FOUNDING.get(Good.BREAD))
            return "Для основания нужен хлеб сверх резерва столицы";
        return "";
    }

    static List<Town> summaries(DominionData data, Colony c) {
        return data.towns(c).stream()
                .map(
                        town ->
                                new Town(
                                        town.id,
                                        town.name,
                                        town.hall().origin,
                                        town.capitalId == null,
                                        town.hall().tier,
                                        town.people.size(),
                                        town.knowsRaid() && town.conflict.active(),
                                        town.knowsRaid() && town.conflict.warned
                                                ? town.conflict.left(town)
                                                : -1,
                                        town.loaded,
                                        town.stock.get(Good.WOOD)
                                                + " дуб. бр. · "
                                                + town.stock.get(Good.STONE)
                                                + " бул. · "
                                                + town.stock.get(Good.BREAD)
                                                + " хлеба"))
                .toList();
    }

    static List<ShipmentView> shipments(DominionData data, Colony c) {
        var result = new ArrayList<ShipmentView>();
        for (var from : data.towns(c))
            for (var load : from.shipments) {
                var to = data.cities.get(load.target());
                if (to == null) continue;
                result.add(
                        new ShipmentView(
                                load.id(),
                                from.id,
                                from.name,
                                to.name,
                                load.good(),
                                load.amount(),
                                Math.max(0, load.arrival() - from.clock),
                                load.arrival() <= from.clock));
            }
        return result;
    }

    static String send(DominionData data, Colony from, Colony to, Good good, int amount) {
        if (to == null || from == to || from.capital() != to.capital())
            return "Выбери другой город державы";
        if (amount < 1 || amount > MAX_LOAD) return "В партии от 1 до 64 единиц";
        if (from.conflict.active())
            return from.knowsRaid()
                    ? "Из атакованного города нельзя отправить груз"
                    : "Перевозки временно недоступны";
        if (from.shipments.size() >= Math.min(4, from.count(Job.PORTER)))
            return "Для каравана нужен свободный логист";
        if (from.civic.operations.lendable(from, good) < amount)
            return "Не хватает припасов сверх резерва";
        if (free(to, good) - incoming(data, to, good) < amount)
            return "На складе получателя мало места";
        int distance = from.hall().origin.distance(to.hall().origin);
        from.stock.add(good, -amount);
        from.shipments.add(
                new Shipment(from.nextId++, to.id, good, amount, from.clock + 25 + distance / 4));
        from.log("Караван в «" + to.name + "» · " + good.title + " ×" + amount);
        return "";
    }

    private static int incoming(DominionData data, Colony to, Good good) {
        return data.towns(to).stream()
                .flatMap(c -> c.shipments.stream())
                .filter(s -> s.target().equals(to.id) && s.good() == good)
                .mapToInt(Shipment::amount)
                .sum();
    }

    private static int free(Colony city, Good good) {
        return Math.max(0, city.space(good) - city.outbound.get(good));
    }

    static String cancel(Colony from, int id) {
        var it = from.shipments.iterator();
        while (it.hasNext()) {
            var load = it.next();
            if (load.id() != id) continue;
            if (free(from, load.good()) < load.amount())
                return "Освободи место на складе отправителя";
            from.stock.add(load.good(), load.amount());
            it.remove();
            from.log("Караван возвращён · " + load.good().title + " ×" + load.amount());
            return "";
        }
        return "Груз уже доставлен или возвращён";
    }

    static void deliver(DominionData data, Colony from) {
        var it = from.shipments.iterator();
        while (it.hasNext()) {
            var load = it.next();
            if (load.arrival() > from.clock) continue;
            var target = data.cities.get(load.target());
            if (target == null
                    || target.capital() != from.capital()
                    || target.conflict.active()
                    || free(target, load.good()) < load.amount()) continue;
            target.stock.add(load.good(), load.amount());
            target.tell(
                    "Караван из «" + from.name + "» · " + load.good().title + " ×" + load.amount());
            from.log("Груз доставлен в «" + target.name + "»");
            it.remove();
        }
    }

    static String conclude(DominionData data, Colony city, Campaign.Path goal) {
        var towns = data.towns(city);
        if (towns.stream().anyMatch(t -> t.conflict.active() || t.conflict.mission != null))
            return "Дождись завершения боёв и возвращения отрядов во всех городах";
        String message = city.campaign.conclude(city, goal);
        if (!message.isEmpty()) return message;
        var result =
                new Campaign.Outcome(
                        goal,
                        city.capital().clock,
                        towns.stream().mapToInt(t -> t.campaign.defended).sum(),
                        towns.stream().mapToInt(t -> t.campaign.raids).sum(),
                        towns.stream().mapToInt(t -> t.losses).sum());
        for (var town : towns) town.campaign.settle(town, result);
        return "";
    }

    static void resetCommander(Colony city, UUID who) {
        if (!who.equals(city.commander)) return;
        city.commander = city.owner;
        city.order = Colony.Order.DEFEND;
    }
}
