package dev.tork.dominion;

import static dev.tork.dominion.Colony.*;
import static dev.tork.dominion.Wire.*;

import com.google.gson.ExclusionStrategy;
import com.google.gson.FieldAttributes;
import com.google.gson.Gson;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import java.util.*;

public final class Control {
    public interface Pilotable {
        void order(ServerPlayer player, int buttons);
    }

    private Control() {}

    private static final String DENIED = "Недостаточно прав для этого приказа";
    private static final String INVALID = "Проверь выбранный объект";

    private static String expansion(
            DominionData data, Colony c, ServerPlayer p, MinecraftServer s) {
        if (c == null) return "";
        var capital = c.capital();
        Warehouse.payer(capital, p);
        try {
            return CityNetwork.expansionIssue(
                    data, c, s.overworld().getGameRules().get(CityNetwork.Options.EXPANSION));
        } finally {
            Warehouse.payer(capital, null);
        }
    }

    public static void view(ServerPlayer p, String msg, String event) {
        if (!ServerPlayNetworking.canSend(p, Snapshot.TYPE)) return;
        MinecraftServer s = p.level().getServer();
        DominionData data = DominionData.get(s);
        UUID id = p.getUUID();
        Map<UUID, String> online = new LinkedHashMap<>();
        var c = data.member(id);
        for (var other : s.getPlayerList().getPlayers())
            if (online.size() < 64
                    && (data.member(other.getUUID()) == null
                            || (c != null && c.members.containsKey(other.getUUID()))))
                online.put(other.getUUID(), other.getPlainTextName());
        var invitation = data.cities.get(data.invitations.get(id));
        View state =
                new View(
                        id,
                        c,
                        online,
                        invitation == null ? "" : invitation.name,
                        msg,
                        event,
                        c == null ? List.of() : CityNetwork.summaries(data, c),
                        c == null ? List.of() : CityNetwork.shipments(data, c),
                        expansion(data, c, p, s),
                        c != null && c.capital().expeditions.contains(id),
                        !s.overworld().getGameRules().get(WorldConflict.Options.MODERN));
        ServerPlayNetworking.send(p, new Snapshot(snapshot(state)));
    }

    // Exclude the large server-only arrays before building a JSON tree. A town can contain
    // thousands of item components and several hundred thousand terrain coordinates.
    private static final Gson CLIENT_VIEW =
            DominionData.JSON
                    .newBuilder()
                    .addSerializationExclusionStrategy(
                            new ExclusionStrategy() {
                                @Override
                                public boolean shouldSkipClass(Class<?> type) {
                                    return false;
                                }

                                @Override
                                public boolean shouldSkipField(FieldAttributes f) {
                                    var type = f.getDeclaringClass();
                                    return switch (f.getName()) {
                                        case "tool", "slots", "trunk" -> type == Person.class;
                                        case "components" -> type == Loadout.class;
                                        case "fence", "manual", "fill" -> type == Building.class;
                                        case "cut" ->
                                                type == Building.class
                                                        || type == Terrain.Order.class;
                                        case "add" -> type == Terrain.Order.class;
                                        case "shipments", "expeditions", "cityFocus" ->
                                                type == Colony.class;
                                        case "fenceCleanup" -> type == Civic.class;
                                        case "random",
                                                "supply",
                                                "steel",
                                                "stage",
                                                "age",
                                                "units",
                                                "industry" ->
                                                type == Conflict.class;
                                        default -> false;
                                    };
                                }
                            })
                    .create();

    static String snapshot(View state) {
        Colony c = state.city();
        var json = CLIENT_VIEW.toJsonTree(state).getAsJsonObject();
        if (c != null) {
            var cityJson = json.getAsJsonObject("city");
            var works = cityJson.getAsJsonObject("civic").getAsJsonArray("works");
            for (int i = 0; i < works.size(); i++) {
                var record = works.get(i).getAsJsonObject();
                record.addProperty("total", c.civic.works.get(i).size());
                record.add("add", new com.google.gson.JsonArray());
                record.add("cut", new com.google.gson.JsonArray());
            }
            var conflict = cityJson.getAsJsonObject("conflict");
            if (!c.knowsRaid()) {
                conflict.addProperty("nextWave", 0);
                conflict.addProperty("battleSeconds", 0);
                conflict.addProperty("warned", false);
                conflict.remove("entry");
                // An undetected wave must not appear on the map by way of its vehicles.
                var fleet = cityJson.getAsJsonArray("fleet");
                for (int index = fleet.size() - 1; index >= 0; index--)
                    if (fleet.get(index).getAsJsonObject().get("enemy").getAsBoolean())
                        fleet.remove(index);
            }
            if (!c.hasLookout() && !c.knowsRaid()) conflict.addProperty("waveNumber", 0);
        }
        return CLIENT_VIEW.toJson(json);
    }

    public static void receive(ServerPlayer p, Intent i) {
        var s = p.level().getServer();
        var data = DominionData.get(s);
        var who = p.getUUID();
        if (!p.isAlive()) return;
        int now = s.getTickCount();
        String action = i.action();
        if (action.equals("preview")) {
            Plans.relay(p, data, i);
            return;
        }
        if (action.equals("refresh_pin")) {
            if (data.pinned.containsKey(who)) data.viewers.merge(who, now + 20, Math::max);
            return;
        }
        if (action.equals("pin")) {
            var city = data.member(who);
            if (city != null && city.id.equals(i.city()) && i.a() > 0 && city.plot(i.a()) != null)
                data.pinned.put(who, new DominionData.WatchedPlot(city.id, i.a()));
            else data.pinned.remove(who);
            return;
        }
        if (action.equals("close")) {
            data.viewers.remove(who);
            return;
        }
        if (action.equals("drive")) {
            if (p.getVehicle() instanceof Pilotable machine) machine.order(p, i.a());
            return;
        }
        if (action.equals("watch")) {
            data.viewers.put(who, now + 240);
            return;
        }
        if (now == data.lastCommand.getOrDefault(who, -1)) return;
        data.lastCommand.put(who, now);
        if (action.equals("open")) {
            data.viewers.put(who, now + 240);
            view(p, "", "open");
            return;
        }
        if (p.isSpectator() && !CommandView.allowed(p, data.member(who))) {
            view(p, "Наблюдатели не отдают приказы", "error");
            return;
        }
        Colony c = data.member(who);
        if (c != null && !c.id.equals(i.city())) {
            view(p, "Город сменился. Повтори приказ в открытом городе", "error");
            return;
        }
        if (action.equals("terrain_quote")) {
            if (c == null) return;
            String result = apply(p, data, c, i);
            view(p, result, result.startsWith("Смета · ") ? "quote" : "error");
            return;
        }
        if (action.equals("bag") && c != null) {
            var why = ResidentInventory.open(p, c, c.person(i.a()));
            if (!why.isEmpty()) view(p, why, "error");
            return;
        }
        if (action.equals("pantry") && c != null) {
            var why = Warehouse.openPantry(p, c, i.b());
            if (!why.isEmpty()) view(p, why, "error");
            return;
        }
        if (action.equals("storage") && c != null) {
            var why = Warehouse.open(p, c, i.a() == 1, i.b());
            if (!why.isEmpty()) view(p, why, "error");
            return;
        }
        String msg;
        var source = c == null ? null : action.equals("found_town") ? c.capital() : c;
        if (source != null) source.stock.attach();
        Warehouse.payer(source, p);
        try {
            if (action.equals("accept")) msg = accept(p, data);
            else if (action.equals("place") || action.equals("found_town"))
                msg = place(p, data, c, i);
            else if (c == null) msg = "Сначала основай поселение";
            else msg = apply(p, data, c, i);
        } finally {
            Warehouse.payer(source, null);
        }
        if (msg.isEmpty()) {
            if (action.equals("place") || action.equals("found_town")) Plans.cancel(p, data);
            data.setDirty();
            if (c != null
                    && c.members.size() > 1
                    && !Set.of("invite", "withdraw", "donate", "stock_build", "feed", "field")
                            .contains(action)) c.log(p.getPlainTextName() + " · " + label(action));
        }
        if (action.equals("place") && !msg.isEmpty()) p.sendOverlayMessage(Component.literal(msg));
        String status =
                msg.isEmpty()
                        ? (action.equals("found_town")
                                ? "town_founded"
                                : action.equals("place")
                                        ? (c == null ? "founded" : "placed")
                                        : "updated")
                        : "error";
        view(p, msg, status);
    }

    private static String label(String s) {
        return switch (s) {
            case "order", "recall", "mission" -> "Приказ гарнизону";
            case "place", "upgrade", "priority", "cancel", "gate" -> "Распоряжение о строительстве";
            case "gear", "tool", "bag", "workplace", "profession", "rest", "hire" ->
                    "Изменения в штате";
            case "claim" -> "Обновлены заявки";
            case "materials", "supply" -> "Поставка на стройку";
            case "zone" -> "Новая рабочая зона";
            case "clear_zone" -> "Разметка снята";
            case "field" -> "Назначение полей";
            case "research" -> "Работа научного центра";
            case "vehicle", "service" -> "Приказ инженерам";
            case "trade" -> "Торговый договор";
            default -> "Решение совета";
        };
    }

    private static String place(ServerPlayer p, DominionData data, Colony city, Intent i) {
        var w = p.level();
        if (w != w.getServer().overworld()) return "Поселения доступны в обычном мире";
        if (p.gameMode() == GameType.ADVENTURE)
            return "В режиме приключения строительство отключено";
        if (i.a() < 0 || i.a() >= Kind.values().length || !Region.valid(i.b())) return INVALID;
        Kind k = Kind.values()[i.a()];
        if (k.enemy()) return DENIED;
        if (city == null && k != Kind.HALL) return "Сначала поставь ратушу";
        if (city == null && !data.cities.isEmpty())
            return "В этом мире уже есть держава игрока. Попроси приглашение в совет.";
        boolean expansion = i.action().equals("found_town");
        boolean resite = !expansion && city != null && k == Kind.HALL && city.awaitingHall();
        if (resite) {
            if (city.office(p.getUUID()) != Office.LEADER) return DENIED;
        } else if (expansion) {
            if (city == null || k != Kind.HALL || city.office(p.getUUID()) != Office.LEADER)
                return DENIED;
            String why =
                    CityNetwork.expansionIssue(
                            data, city, w.getGameRules().get(CityNetwork.Options.EXPANSION));
            if (!why.isEmpty()) return why;
            String name = cleanName(i.extra());
            if (name.isEmpty()) return "Введи название нового города";
            if (data.towns(city).stream().anyMatch(town -> town.name.equalsIgnoreCase(name)))
                return "Город с таким названием уже есть";
        } else if (city != null) {
            if (!city.office(p.getUUID()).build()) return DENIED;
            String why = city.buildIssue(k);
            if (!why.isEmpty()) return why;
        }
        int turn = i.b() & 3, color = CityColor.decode(i.b());
        int speed =
                switch ((i.b() >> 4) & 3) {
                    case 1 -> 3;
                    case 2 -> 6;
                    default -> 1;
                };
        boolean overhead = p.isSpectator() && CommandView.allowed(p, city);
        if ((i.b() & Region.FIXED) != 0) {
            int range = overhead ? 64 : Construction.MANUAL_RANGE;
            if (!Construction.inPlacementRange(p, i.block(), range))
                return "Выбери загруженный участок в пределах " + range + " блоков";
        } else {
            Point aim = Construction.aim(p, overhead ? 64 : 16);
            if (aim == null
                    || aim.distance(new Point(i.block())) > 1
                    || Math.abs(aim.y() - i.block().getY()) > 1)
                return "Прицел сместился. Наведи его на землю";
        }
        var check = Construction.survey(w, new Point(i.block()), k, turn, p);
        if (!check.ok()) return check.reason();
        Point origin = check.origin();
        var site = new Building(0, k, origin, turn, 0);
        if (data.occupied(site, resite ? city.hall() : null))
            return "Участок пересекается с другой постройкой";
        for (var other : data.cities.values()) {
            if (other == city && !expansion) continue;
            int spacing = expansion ? CityNetwork.SPACING : other.radius() + k.r + 5;
            if (origin.distance(other.hall().origin) < spacing)
                return "Слишком близко к городу «"
                        + other.name
                        + "» · нужно "
                        + spacing
                        + " блоков";
        }
        if (resite) {
            if (origin.distance(city.hall().origin) > 64)
                return "Перенеси ратушу не дальше 64 блоков от жителей";
            String why = Construction.obstructions(w, site, city);
            if (!why.isEmpty()) return why;
            city.stakeHall(
                    origin,
                    turn,
                    Timber.at(w, origin),
                    Region.at(w, origin).choose(Region.choice(i.b())));
            Materials.order(w, city, city.hall());
            city.tell("Новый участок ратуши. Материалы можно передать через смету.");
            return "";
        }
        if (city == null || expansion) {
            String name = cleanName(i.extra());
            if (name.isEmpty()) name = "Новая заря";
            var c = new Colony(name, p.getUUID(), p.getPlainTextName(), origin, turn, color, speed);
            c.rules = expansion ? city.capital().rules : Rules.read();
            c.civic.enabled = true;
            c.stakeHall(
                    origin,
                    turn,
                    Timber.at(w, origin),
                    Region.at(w, origin).choose(Region.choice(i.b())));
            c.civic.overhead = w.getGameRules().get(CommandView.TOP);
            c.stock.attach();
            WorldConflict.initialize(w, c);
            var why = Construction.obstructions(w, c.hall(), null);
            // The hall is new, so test for obstructing players and a clear plot above.
            if (!why.isEmpty()) return why;
            if (expansion) {
                var capital = city.capital();
                if (!capital.stock.spend(CityNetwork.FOUNDING))
                    return "Столице не хватает припасов";
                data.link(c, capital);
                capital.expeditions.remove(p.getUUID());
                capital.log("Основан город «" + c.name + "»");
                if (capital.campaign.settled()) c.campaign.outcome = capital.campaign.outcome;
            }
            Materials.order(w, c, c.hall());
            data.cities.put(c.id, c);
            data.select(p.getUUID(), c);
            data.invitations.remove(p.getUUID());
            c.tell(
                    "Поселение «"
                            + name
                            + "» · участок ратуши размечен. Назначь строителя в «Жителях» и выдай"
                            + " деревянный топор.");
            CommandView.join(p, c);
            return "";
        }
        if (origin.distance(city.hall().origin) + k.r > city.radius())
            return "Снаружи границы · радиус " + city.radius() + " блоков";
        site.inherit(city.hall(), HouseForm.of(i.b()));
        String result = city.schedule(site);
        if (result.isEmpty()) Materials.order(w, city, site);
        return result;
    }

    static String cleanName(String name) {
        return name.replaceAll("[^\\p{L}\\p{N} ._\\-]", "")
                .trim()
                .replaceAll(" +", " ")
                .codePoints()
                .limit(24)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    private static String accept(ServerPlayer p, DominionData data) {
        if (data.member(p.getUUID()) != null) return "Ты уже состоишь в колонии";
        var invited = data.cities.get(data.invitations.remove(p.getUUID()));
        var city = invited == null ? null : invited.capital();
        if (city == null || city.members.size() >= 16) return "Приглашение недоступно";
        city.members.put(p.getUUID(), new Friend(p.getPlainTextName(), Office.STEWARD));
        city.tell(p.getPlainTextName() + " вступает в совет.");
        CommandView.join(p, city);
        return "";
    }

    private static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String apply(ServerPlayer p, DominionData data, Colony c, Intent i) {
        UUID who = p.getUUID();
        Office role = c.office(who);
        int a = i.a(), b = i.b();
        if (a < 0 || b < 0) return INVALID;
        var s = p.level().getServer();
        if (c.founding()
                && !switch (i.action()) {
                    case "invite",
                            "accept",
                            "role",
                            "kick",
                            "leave",
                            "name",
                            "speed",
                            "policy",
                            "focus_city",
                            "on_foot",
                            "return_camera",
                            "claim",
                            "tool",
                            "gear",
                            "materials",
                            "donate",
                            "withdraw",
                            "stock_build",
                            "supply",
                            "cancel",
                            "profession",
                            "rest",
                            "hire",
                            "crew_assign",
                            "crew_site",
                            "crew_backup",
                            "map_pin",
                            "map_clear",
                            "dismiss_notice" ->
                            true;
                    default -> false;
                }) return "Заверши строительство ратуши";
        switch (i.action()) {
            case "focus_city" -> {
                var town = data.cities.get(uuid(i.extra()));
                if (town == null || town.capital() != c.capital() || !data.select(who, town))
                    return DENIED;
                if (p.isSpectator()) CommandView.join(p, town);
            }
            case "on_foot" -> {
                if (!c.civic.overhead || !p.isSpectator() || !CommandView.allowed(p, c))
                    return DENIED;
                if (!Construction.loaded(s.overworld(), c.hall())) return "Дождись загрузки ратуши";
                c.capital().expeditions.add(who);
                CommandView.exit(p, c);
                return "";
            }
            case "expedition" -> {
                if (role != Office.LEADER || !c.civic.overhead || !p.isSpectator()) return DENIED;
                String why =
                        CityNetwork.expansionIssue(
                                data,
                                c,
                                s.overworld().getGameRules().get(CityNetwork.Options.EXPANSION));
                if (!why.isEmpty()) return why;
                c.capital().expeditions.add(who);
                CommandView.exit(p, c);
            }
            case "return_camera" -> {
                if (!c.civic.overhead
                        || p.level() != s.overworld()
                        || !p.isAlive()
                        || !c.capital().expeditions.remove(who)) return DENIED;
                CommandView.join(p, c);
            }
            case "send_cargo" -> {
                if (!role.manage() || a >= Good.values().length) return DENIED;
                return CityNetwork.send(
                        data, c, data.cities.get(uuid(i.extra())), Good.values()[a], b);
            }
            case "recall_cargo" -> {
                return role.manage() ? CityNetwork.cancel(c, a) : DENIED;
            }
            case "terrain", "terrain_quote" -> {
                if (!role.build()
                        || a >= Terrain.Mode.values().length
                        || b >= Terrain.Material.values().length
                        || p.level() != s.overworld()
                        || p.gameMode() == GameType.ADVENTURE) return DENIED;
                String[] xyz = i.extra().split(",");
                if (xyz.length != 3) return INVALID;
                Point first;
                try {
                    first =
                            new Point(
                                    Integer.parseInt(xyz[0]),
                                    Integer.parseInt(xyz[1]),
                                    Integer.parseInt(xyz[2]));
                } catch (NumberFormatException ex) {
                    return INVALID;
                }
                Point end = new Point(i.block());
                if (!end.equals(Construction.aim(p, c.civic.overhead ? 64 : 16)))
                    return "Укажи второй угол прицелом";
                return Terrain.schedule(
                        s.overworld(),
                        p,
                        c,
                        Terrain.Mode.values()[a],
                        Terrain.Material.values()[b],
                        first,
                        end,
                        i.action().equals("terrain_quote"));
            }
            case "feast" -> {
                return role.manage() ? c.civic.operations.feast(c) : DENIED;
            }
            case "dismiss_notice" -> {
                if (!role.manage()
                        || c.civic.operations.residentNotice == null
                        || c.civic.operations.residentNotice.opened() != a) return DENIED;
                c.civic.operations.dismissNotice(c);
            }
            case "enroll" -> {
                return role.manage() ? c.civic.operations.enroll(c, a) : DENIED;
            }
            case "conclude" -> {
                return role == Office.LEADER && a >= 0 && a < Campaign.Path.values().length
                        ? CityNetwork.conclude(data, c, Campaign.Path.values()[a])
                        : DENIED;
            }
            case "crew_assign" -> {
                return role.manage() ? c.civic.operations.assignCrew(c, a, b) : DENIED;
            }
            case "crew_site" -> {
                return role.build() ? c.civic.operations.assignSite(c, a, b) : DENIED;
            }
            case "crew_backup" -> {
                if (!role.manage() || a > Operations.GROUPS || b >= Civic.Backup.values().length)
                    return DENIED;
                c.civic.operations.backup(c, a, Civic.Backup.values()[b]);
            }
            case "claim" -> {
                return Requests.toggle(c, who, i.extra(), a);
            }
            case "gear" -> {
                return Loadout.transfer(p, c, c.person(a), b, i.extra());
            }
            case "tool" -> {
                if (!role.manage()) return DENIED;
                var worker = c.person(a);
                return Tools.issue(p, c, worker, b, i.extra());
            }
            case "workplace" -> {
                if (!role.manage()) return DENIED;
                var worker = c.person(a);
                var post = c.plot(b);
                if (worker == null
                        || worker.job == Job.FREE
                        || post == null
                        || worker.job.post != post.kind
                        || (!post.active() && worker.job != Job.BUILDER)) return INVALID;
                if (!worker.ready()
                        || worker.deliverySite != 0
                        || !worker.bag.isEmpty()
                        || !worker.serving.isBlank()) return "Дождись завершения текущего задания";
                if (!worker.toolId.isEmpty() && Tools.tier(worker.toolId) > Math.max(1, post.tier))
                    return "Сначала забери инструмент высокого уровня";
                Worksites.reset(s.overworld(), worker);
                if (post.kind.specialist() != null
                        && c.people.stream()
                                .anyMatch(a2 -> a2 != worker && a2.workplace == post.id))
                    return "Это место уже занято";
                worker.workplace = post.id;
                c.houseResidents();
                Forestry.reset(worker);
                worker.blockedUntil = 0;
                worker.freightFrom = worker.freightTarget = 0;
            }
            case "shelter" -> {
                var place = c.plot(a);
                if (!role.manage()) return DENIED;
                if (place == null
                        || (place.kind != Kind.HOME && place.kind != Kind.HALL)
                        || !place.active()
                        || place.pending()) return INVALID;
                c.fallbackShelter = c.fallbackShelter == a ? 0 : a;
                c.log(
                        c.fallbackShelter == 0
                                ? "Запасное укрытие выбирается автоматически"
                                : "Запасное укрытие · " + place.caption() + " №" + a);
            }
            case "field" -> {
                if (!role.manage()) return DENIED;
                if (!"attach".equals(i.extra()) && !"detach".equals(i.extra())) return INVALID;
                return FarmLinks.change(c, a, b, "attach".equals(i.extra()));
            }
            case "export" -> {
                var place = c.plot(a);
                if (!role.manage()) return DENIED;
                if (place == null
                        || !(place.kind == Kind.MILL
                                || place.kind == Kind.FISHERY
                                || place.kind == Kind.SHEEPFOLD
                                || place.kind == Kind.COOP
                                || place.kind == Kind.COWSHED
                                || place.kind == Kind.MINE
                                || place.kind == Kind.FARM)
                        || !place.active()) return INVALID;
                place.export = !place.export;
            }
            case "clear_zone" -> {
                if (!role.build()
                        || p.level() != s.overworld()
                        || p.gameMode() == GameType.ADVENTURE) return DENIED;
                return Worksites.clearZone(s.overworld(), c, c.plot(a));
            }
            case "zone" -> {
                if (!role.build()
                        || p.level() != s.overworld()
                        || p.gameMode() == GameType.ADVENTURE) return DENIED;
                var xyz = i.extra().split(",");
                if (xyz.length != 3) return INVALID;
                try {
                    var first =
                            new Point(
                                    Integer.parseInt(xyz[0]),
                                    Integer.parseInt(xyz[1]),
                                    Integer.parseInt(xyz[2]));
                    return Worksites.zone(p, c, c.plot(a), first, new Point(i.block()));
                } catch (NumberFormatException ex) {
                    return INVALID;
                }
            }
            case "materials" -> {
                if (!role.build() || p.level() != s.overworld()) return DENIED;
                return Materials.give(p, c, c.plot(a), i.extra());
            }
            case "supply" -> {
                if (!role.build() || p.level() != s.overworld()) return DENIED;
                var plot = c.plot(a);
                if (plot == null) return INVALID;
                return c.civic.operations.deliverByPlayer(
                        s.overworld(), c, plot, new Point(p.blockPosition()));
            }
            case "triage" -> {
                return role.manage() ? c.civic.operations.prioritize(c, a) : DENIED;
            }
            case "mentor" -> {
                return role.manage() ? c.civic.operations.mentor(c, a, b) : DENIED;
            }
            case "reserve" -> {
                if (!role.manage() || a > 200 || b > 200) return DENIED;
                c.civic.operations.foodReserve = a;
                c.civic.operations.fuelReserve = b;
            }
            case "backup" -> {
                if (!role.manage() || a >= Civic.Backup.values().length) return DENIED;
                c.civic.backup = Civic.Backup.values()[a];
            }
            case "cancel_terrain" -> {
                return role.build() ? Terrain.cancel(c) : DENIED;
            }
            case "civic_study" -> {
                if (a >= Civic.Upgrade.values().length) return INVALID;
                var type = Civic.Upgrade.values()[a];
                if (!(type.service == Civic.Service.STAFF ? role.army() : role.build()))
                    return DENIED;
                return c.civic.study(c, type);
            }
            case "personal" -> {
                if (role == Office.OBSERVER) return DENIED;
                if (a >= Civic.Upgrade.values().length) return INVALID;
                var type = Civic.Upgrade.values()[a];
                return c.civic.installPlayer(c, who, type)
                        ? ""
                        : "Нужна открытая программа, 8 монет и свободная ступень";
            }
            case "formation", "formation_map" -> {
                return BarracksOrders.place(p, c, i);
            }
            case "clear_formation" -> {
                if (!role.army()) return DENIED;
                if (a == 0) c.civic.posts.clear();
                else c.civic.posts.remove(a);
            }
            case "decision" -> {
                return role.manage() ? c.campaign.decide(c, a, b) : DENIED;
            }
            case "horizon" -> {
                return role == Office.LEADER ? c.campaign.start(c) : DENIED;
            }
            case "invite" -> {
                if (role != Office.LEADER) return DENIED;
                UUID target = uuid(i.extra());
                if (target == null || c.members.size() >= 16 || data.member(target) != null)
                    return "Игрок уже в колонии или совет заполнен";
                var other = s.getPlayerList().getPlayer(target);
                if (other == null) return "Игрок вышел";
                data.invitations.put(target, c.capital().id);
                other.sendSystemMessage(
                        Component.literal(
                                "§6"
                                        + p.getPlainTextName()
                                        + "§f приглашает в «"
                                        + c.name
                                        + "». Открой планшет [B] и прими приглашение."));
                view(other, "", "invited");
                c.log("Отправлено приглашение · " + other.getPlainTextName());
            }
            case "role", "kick", "leave" -> {
                boolean leave = i.action().equals("leave");
                UUID target = leave ? who : uuid(i.extra());
                if (target == null
                        || target.equals(c.owner)
                        || !c.members.containsKey(target)
                        || (!leave && role != Office.LEADER)) return DENIED;
                var member = c.members.get(target);
                if (i.action().equals("role")) {
                    if (a == 0 || a >= Office.values().length) return INVALID;
                    var office = Office.values()[a];
                    c.members.put(target, new Friend(member.name(), office));
                    c.log(member.name() + " · " + office.title);
                    if (!office.army())
                        for (var city : data.towns(c)) CityNetwork.resetCommander(city, target);
                } else {
                    var removed = s.getPlayerList().getPlayer(target);
                    if (removed != null) CommandView.exit(removed, data.member(target));
                    c.members.remove(target);
                    c.tell(member.name() + " покидает колонию.");
                    data.selected.remove(target);
                    c.capital().cityFocus.remove(target);
                    for (var city : data.towns(c)) CityNetwork.resetCommander(city, target);
                }
                var other = s.getPlayerList().getPlayer(target);
                if (other != null && other != p) view(other, "Права в совете изменены", "updated");
            }
            case "name" -> {
                if (role != Office.LEADER) return DENIED;
                String name = cleanName(i.extra());
                if (name.isEmpty()) return "Напиши название";
                c.log("Новое имя города · " + name);
                c.name = name;
            }
            case "speed" -> {
                if (role != Office.LEADER) return DENIED;
                if (a != 1 && a != 3 && a != 6) return INVALID;
                c.speed = a;
                c.tell("Скорость поселения и соперника · ×" + a);
            }
            case "policy" -> {
                if (!role.manage()) return DENIED;
                if (a >= Policy.values().length) return INVALID;
                c.policy = Policy.values()[a];
                c.log("Указ · " + c.policy.title);
            }
            case "hire" -> {
                return role.manage() ? c.recruit() : DENIED;
            }
            case "profession" -> {
                if (!role.manage()) return DENIED;
                return b < Job.values().length ? c.assign(a, Job.values()[b]) : INVALID;
            }
            case "rest" -> {
                if (!role.manage()) return DENIED;
                var worker = c.person(a);
                if (worker == null || !worker.ready()) return "Житель сейчас занят";
                worker.rest = 35;
                c.log(worker.name + " отдыхает.");
                return "";
            }
            case "research" -> {
                if (!role.build()) return DENIED;
                return a < Tech.values().length ? c.startStudy(Tech.values()[a]) : INVALID;
            }
            case "withdraw" -> {
                return Warehouse.withdraw(p, c, i.extra(), a);
            }
            case "stock_build" -> {
                return Warehouse.supply(p, c, c.plot(a));
            }
            case "feed" -> {
                return Delivery.feed(p, c, i);
            }
            case "donate" -> {
                return Delivery.donate(p, c, i);
            }
            case "trade" -> {
                if (!role.manage()) return DENIED;
                return a < Good.values().length ? c.trade(Good.values()[a], b == 1) : INVALID;
            }

            case "upgrade", "priority", "cancel", "gate" -> {
                if (!role.build() && !(role.army() && i.action().equals("gate"))) return DENIED;
                var plot = c.plot(a);
                if (plot == null) return INVALID;
                if (i.action().equals("gate")) {
                    String message = Construction.gate(s.overworld(), plot);
                    if (message.isEmpty()) Construction.inspect(s.overworld(), plot, c.color);
                    return message;
                }
                if (i.action().equals("upgrade")) {
                    if (plot.legacy && plot.kind == Kind.HOME && data.occupied(plot, plot))
                        return "Для расширения дома нужен свободный участок " + plot.kind.size();
                    if (!plot.pending()) Construction.inspect(s.overworld(), plot, c.color);
                    if (!Construction.loaded(s.overworld(), plot))
                        return "Подойди к зданию для проверки сметы";
                    String result = c.schedule(plot);
                    if (result.isEmpty()) Materials.order(s.overworld(), c, plot);
                    return result;
                }
                if (!plot.pending()) return "Стройка уже завершена";
                if (i.action().equals("cancel")) {
                    boolean firstHall = plot.kind == Kind.HALL && plot.tier == 0;
                    if (firstHall && role != Office.LEADER) return DENIED;
                    if (plot.progress != 0
                            || plot.placed != 0
                            || plot.cleared != 0
                            || plot.filled != 0
                            || plot.dismantled != 0
                            || !plot.manual.isEmpty()) return "Строители уже начали работу";
                    c.queue.remove((Integer) a);
                    SiteFence.remove(s.overworld(), c, plot);
                    Materials.refund(s.overworld(), c, plot, p);
                    c.civic.operations.cancel(c, plot);
                    if (firstHall) {
                        plot.completeAfterCancellation();
                        c.tell("Разметка снята · Постройки → Ратуша → Выбрать новое место");
                    } else if (plot.tier == 0) c.plots.remove(plot);
                    else plot.completeAfterCancellation();
                    c.log("Заказ отменён · " + plot.kind.title);
                } else {
                    c.queue.remove((Integer) a);
                    c.queue.addFirst(a);
                }
            }
            case "rifle" -> {
                return Iskra.issue(p, c);
            }
            case "vehicle" -> {
                if (!role.army() && !role.build()) return DENIED;
                return a < Vehicle.Model.values().length
                        ? c.commission(Vehicle.Model.values()[a])
                        : INVALID;
            }
            case "service" -> {
                return role.army() || role.build() ? c.service(c.vehicle(a)) : DENIED;
            }
            case "map_pin", "map_clear" -> {
                if (!role.manage() && !role.army()) return DENIED;
                if (i.action().equals("map_pin")) {
                    var q = i.block();
                    if (Math.abs((long) q.getX() - c.hall().origin.x()) > 128
                            || Math.abs((long) q.getZ() - c.hall().origin.z()) > 128)
                        return INVALID;
                    c.marker = new Point(q.getX(), c.hall().origin.y(), q.getZ());
                    c.tell(p.getPlainTextName() + " ставит метку · " + q.getX() + "  " + q.getZ());
                } else c.marker = null;
            }
            case "order" -> {
                if (!role.army() || p.level() != s.overworld()) return DENIED;
                if (a >= Order.values().length || Order.values()[a] == Order.RAID) return INVALID;
                if (new Point(p.blockPosition()).distance(c.hall().origin) > 180)
                    return "Отряд действует в пределах 180 блоков от города";
                if (Order.values()[a] == Order.RETURN) c.civic.posts.clear();
                if (Order.values()[a] == Order.ADVANCE && c.marker == null)
                    return "Поставь метку на карте";
                c.order = Order.values()[a];
                c.commander = who;
                c.rally = c.order == Order.HOLD ? new Point(p.blockPosition()) : c.hall().door();
                if (c.order == Order.ADVANCE) {
                    var position = Construction.surface(s.overworld(), c.marker.x(), c.marker.z());
                    c.rally = position != null ? position : c.marker;
                }
                c.tell("Приказ отряду · " + c.order.title);
            }
            case "mission" -> {
                if (!role.army()) return DENIED;
                if (a >= Conflict.Target.values().length) return INVALID;
                Vehicle v = b == 0 ? null : c.vehicle(b);
                if (b > 0) {
                    if (v == null
                            || v.enemy
                            || v.entity == null
                            || !(s.overworld().getEntity(v.entity) instanceof Machine m))
                        return "Вернись к технике, чтобы отправить её с отрядом";
                    if (m.getPassengers().stream()
                            .anyMatch(passenger -> passenger instanceof ServerPlayer))
                        return "Попроси игроков выйти из машины";
                }
                return c.conflict.raid(c, Conflict.Target.values()[a], v);
            }
            case "recall" -> {
                if (!role.army() || c.conflict.mission == null) return INVALID;
                c.conflict.retreat(c);
            }
            case "truce" -> {
                if (!role.manage()) return DENIED;
                if (!c.rivalEnabled) return "В этом мире нет вражеской державы";
                if (c.resistance == Resistance.PEACEFUL)
                    return "Волны уже отключены мирным режимом";
                var towns = data.towns(c);
                if (c.campaign.settled()
                        || towns.stream()
                                .map(town -> town.conflict)
                                .anyMatch(e -> e.active() || e.truce > 0 || e.mission != null))
                    return "Дождись завершения текущего события";
                if (!c.stock.spend(new Cargo().add(Good.COIN, 40)))
                    return "Для переговоров нужно 40 монет";
                for (var town : towns) {
                    var enemy = town.conflict;
                    enemy.truce = 360;
                    enemy.nextWave = Math.max(enemy.nextWave + 250, town.clock + 445);
                    enemy.warned = false;
                }
                c.tell("Заключено перемирие на 6 минут. Соперник продолжает исследования.");
            }
            case "challenge" -> {
                if (role != Office.LEADER) return DENIED;
                var e = c.conflict;
                if (c.campaign.settled()
                        || c.resistance == Resistance.PEACEFUL
                        || e.active()
                        || e.left(c) < 25
                        || e.truce > 0) return "Сейчас нельзя бросить вызов";
                e.nextWave = c.clock + 25;
                e.warned = false;
            }
            default -> {
                return INVALID;
            }
        }
        return "";
    }
}
