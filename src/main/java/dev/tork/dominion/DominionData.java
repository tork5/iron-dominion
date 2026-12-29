package dev.tork.dominion;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.serialization.Codec;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.*;

/** The world owns the complete simulation. No player files or global singleton gameplay state. */
public final class DominionData extends SavedData {
    public static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Codec<DominionData> CODEC =
            Codec.STRING
                    .listOf()
                    .fieldOf("cities_v1")
                    .codec()
                    .xmap(DominionData::read, DominionData::write);
    public static final SavedDataType<DominionData> TYPE =
            new SavedDataType<>(
                    Identifier.fromNamespaceAndPath(Dominion.MODID, "colonies"),
                    DominionData::new,
                    CODEC,
                    DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    public final Map<UUID, Colony> cities = new LinkedHashMap<>();
    // Invitations and per-connection UI state expire with the server.
    public final Map<UUID, UUID> invitations = new HashMap<>(), selected = new HashMap<>();
    transient Boolean catalogueModern;
    public final Map<UUID, Integer> viewers = new HashMap<>(), lastCommand = new HashMap<>();

    record WatchedPlot(UUID city, int id) {}

    final transient Map<UUID, WatchedPlot> pinned = new HashMap<>();
    final transient Map<UUID, Wire.Works> lastWorks = new HashMap<>();
    final Map<UUID, Integer> lastPreview = new HashMap<>();
    final Map<UUID, Set<UUID>> previewAudience = new HashMap<>();

    static List<String> write(DominionData data) {
        String encoded = JSON.toJson(data.cities.values());
        var chunks = new ArrayList<String>();
        // Keep each Unicode string below the NBT modified UTF length limit.
        for (int i = 0; i < encoded.length(); i += 12000)
            chunks.add(encoded.substring(i, Math.min(encoded.length(), i + 12000)));
        return chunks;
    }

    static DominionData read(List<String> strings) {
        var data = new DominionData();
        for (Colony c : JSON.fromJson(String.join("", strings), Colony[].class)) {
            if (!c.civic.enabled) {
                c.civic.enabled = true;
                c.civic.services.putIfAbsent(
                        Civic.Service.BUILDER, new Civic.Facility(c.hall().door(), c.clock));
            }
            if (c.format < 5) {
                c.format = 5;
                for (var b : c.plots) {
                    b.legacy = true;
                    b.legacyOrder = b.pending();
                }
                if (!c.conflict.active()) {
                    int old = c.conflict.left(c);
                    c.conflict.nextWave = c.clock + Math.max(c.resistance.delay(1200), old);
                    c.conflict.warned = false;
                }
                c.civic.refreshServices(c);
                for (var p : c.people) {
                    if (!c.requirement(p.job).isEmpty()) p.reassign(Job.FREE);
                    c.workplace(p);
                }
                c.log("Построй хижину строителя. Старые здания обновляются через смету по одному.");
            }
            if (c.format < 6) {
                for (var b : c.plots) {
                    b.previousLayout = !b.legacy;
                    b.previousOrder = b.pending() && !b.legacyOrder;
                    b.legacyOrder = b.pending();
                    b.legacy = b.tier > 0;
                }
                for (var b : new Building[] {c.conflict.camp, c.conflict.fort})
                    if (b != null) {
                        b.legacy = true;
                        b.previousLayout = true;
                    }
                c.format = 6;
            }
            if (c.format < 8) {
                boolean migrated = c.stock.migrate();
                c.outbound.migrate();
                for (var b : c.plots) {
                    if (b.kind == Kind.FARM) b.originalFarm = true;
                    if (b.paid != null) b.paid.migrate();
                }
                c.format = 8;
                if (migrated)
                    c.log(
                            "Старые запасы перенесены в ячейки. Открой «Склад». Деньги лежат в"
                                    + " казне ратуши.");
            }
            if (c.format < 9) {
                for (var b : c.plots) {
                    b.original08 = b.tier > 0 && !b.legacy;
                    b.order08 = b.pending() && !b.legacyOrder;
                    if (b.kind == Kind.MINE) {
                        b.zoneStart = b.zoneEnd = null;
                        b.tunnel = 0;
                    }
                }
                for (var b : new Building[] {c.conflict.camp, c.conflict.fort})
                    if (b != null && !b.legacy) b.original08 = true;
                for (var p : c.people)
                    if (p.job == Job.MINER) {
                        p.workTarget = null;
                        p.mining = 0;
                        p.blockedUntil = 0;
                        p.returning = !p.bag.isEmpty();
                    }
                c.format = 9;
            }
            data.cities.put(c.id, c);
        }
        for (var c : data.cities.values()) {
            if (c.capitalId == null) data.selected.putAll(c.cityFocus);
            var capital = data.cities.get(c.capitalId);
            if (capital != null && capital.capitalId == null) data.link(c, capital);
        }
        return data;
    }

    public static DominionData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Colony member(UUID who) {
        var active = cities.get(selected.get(who));
        if (active != null && active.office(who) != null) return active;
        for (var c : cities.values()) if (c.capitalId == null && c.office(who) != null) return c;
        return null;
    }

    void link(Colony city, Colony capital) {
        city.capitalId = capital.id;
        city.seat = capital;
        city.members = capital.members;
        city.civic.overhead = capital.civic.overhead;
        city.conflict.enemyName = capital.conflict.enemyName;
    }

    public List<Colony> towns(Colony city) {
        return cities.values().stream().filter(c -> c.capital() == city.capital()).toList();
    }

    boolean select(UUID who, Colony city) {
        if (city == null || city.office(who) == null) return false;
        selected.put(who, city.id);
        city.capital().cityFocus.put(who, city.id);
        setDirty();
        return true;
    }

    Colony local(net.minecraft.server.level.ServerPlayer player) {
        if (player.level() != player.level().getServer().overworld()) return null;
        var here = new Point(player.blockPosition());
        for (var city : cities.values())
            if (city.office(player.getUUID()) != null
                    && here.distance(city.hall().origin) <= city.radius()) return city;
        return null;
    }

    public boolean occupied(Building site) {
        return occupied(site, null);
    }

    boolean occupied(Building site, Building except) {
        for (var c : cities.values()) {
            for (var p : c.plots) if (p != except && p.overlaps(site)) return true;
            if (c.conflict.camp != null && c.conflict.camp.overlaps(site)) return true;
            if (c.conflict.fort != null && c.conflict.fort.overlaps(site)) return true;
        }
        return false;
    }
}
