package dev.tork.dominion;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class Simulation {
    private Simulation() {}

    private static void workTick(ServerLevel w, Colony c, DominionData data) {
        // Spread the inspections over 20 ticks, even at x6. Never query unloaded chunks.
        for (int i = w.getServer().getTickCount() % 20; i < c.plots.size(); i += 20) {
            var b = c.plots.get(i);
            int old = b.presentBlocks, total = b.structureBlocks;
            Construction.inspect(w, b, c.color);
            if (old != b.presentBlocks || total != b.structureBlocks) data.setDirty();
        }
        if (c.queue.isEmpty() && c.civic.works.isEmpty()) return;
        if (!c.queue.isEmpty()) Construction.pulse(w, c);
        if (!c.founding() && !c.civic.works.isEmpty()) Terrain.step(w, c);
        data.setDirty();
    }

    public static void tick(MinecraftServer server) {
        var data = DominionData.get(server);
        var w = server.overworld();
        TownTraffic.close(w);
        if (server.getTickCount() % 20 != 0) {
            for (var c : data.cities.values()) if (c.awake) workTick(w, c, data);
            return;
        }
        boolean modern = w.getGameRules().get(WorldConflict.Options.MODERN);
        boolean ruleChanged = data.catalogueModern != null && data.catalogueModern != modern;
        data.catalogueModern = modern;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ruleChanged) data.viewers.merge(p.getUUID(), server.getTickCount() + 40, Math::max);
            var city = data.member(p.getUUID());
            PersonalTraining.apply(p, city == null ? List.of() : data.towns(city));
            if (city != null && city.civic.overhead && p.isSpectator()) CommandView.safety(p, city);
        }
        for (Colony c : data.cities.values()) {
            c.stock.attach();
            c.outbound.attach();
            c.awake = false;
            c.loaded = w.isPositionEntityTicking(c.hall().origin.pos());
            boolean nearby = false;
            for (var id : c.members.keySet()) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) {
                    c.awake = true;
                    if (p.level() == w
                            && c.hall().origin.distance(new Point(p.blockPosition())) <= 150)
                        nearby = true;
                }
            }
            if (!c.awake) {
                if (c.civic.enabled)
                    c.civic.lastWorldDay = (int) Math.floorDiv(w.getOverworldClockTime(), 24000);
                continue;
            }
            if (c.loaded && c.hall().region == null) {
                Timber trees = Timber.at(w, c.hall().origin);
                Region region = Region.at(w, c.hall().origin);
                for (var b : c.plots) {
                    b.region = region;
                    if (b.timber == Timber.CLASSIC && !b.previousLayout && !b.previousOrder)
                        b.timber = trees;
                }
            }
            c.night = !w.isBrightOutside();
            if (c.civic.enabled) c.civic.weather(w, c);
            WorldConflict.refresh(w, c);
            SiteFence.cleanup(w, c);
            for (int id : c.queue) {
                var site = c.plot(id);
                if (site != null && site.pending()) SiteFence.mark(w, c, site);
            }
            for (int i = 0; i < c.speed; i++) {
                Economy.second(
                        c,
                        patient -> {
                            // A loaded entity is sampled again by bodies() below. Reflect the
                            // recovery
                            // there immediately so the last injured health value cannot overwrite
                            // it.
                            if (patient.entity != null
                                    && w.getEntity(patient.entity) instanceof Citizen resident
                                    && resident.isAlive()
                                    && resident.worker == patient)
                                resident.setHealth(patient.health);
                        });
                Construction.step(w, c);
                if (c.founding()) {
                    // No hidden countdown while the six settlers are still putting up their hall.
                    if (c.conflict.nextWave < Integer.MAX_VALUE) c.conflict.nextWave++;
                    continue;
                }
                c.conflict.second(c);
                c.campaign.second(c);
            }
            workTick(w, c, data);
            CityNetwork.deliver(data, c);
            if (nearby && !c.founding()) {
                if (!c.campaign.settled() && server.getTickCount() % 100 == 0)
                    locateBases(w, c, data);
                EnemyConvoy.start(w, c);
                field(w, c);
            }
            bodies(w, c);
            if (c.civic.enabled) {
                ProvisionCrate.ensure(w, c);
                Dining.update(w, c);
                if (server.getTickCount() % 60 == 0) Worksites.inspectBins(w, c);
                Requests.clean(c);
            }
            data.setDirty();
            while (!c.reports.isEmpty()) {
                var report = Component.literal("§6" + c.name + "   §f" + c.reports.removeFirst());
                for (var id : c.members.keySet()) {
                    var member = server.getPlayerList().getPlayer(id);
                    if (member != null) member.sendSystemMessage(report);
                }
            }
            if (c.notice != null) {
                for (UUID id : c.members.keySet()) {
                    var p = server.getPlayerList().getPlayer(id);
                    if (p != null)
                        p.sendSystemMessage(Component.literal("§6" + c.name + "   §f" + c.notice));
                }
                c.notice = null;
            }
        }
        for (var player : server.getPlayerList().getPlayers()) reportSites(data, player);
        data.viewers.entrySet().removeIf(e -> e.getValue() < server.getTickCount());
        for (var id : data.viewers.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) Control.view(p, "", "sync");
        }
    }

    // Only the player's current city is visible. Copy mutable counters before comparing or sending.
    private static void reportSites(DominionData data, ServerPlayer player) {
        var id = player.getUUID();
        var c = data.member(id);
        var pin = data.pinned.get(id);
        if (pin != null && !pin.city().equals(c == null ? null : c.id)) {
            data.pinned.remove(id);
            pin = null;
        }
        if (c == null) {
            data.lastWorks.remove(id);
            return;
        }
        if (c.queue.isEmpty() && pin == null && !data.lastWorks.containsKey(id)) return;
        if (!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(
                player, Wire.Works.TYPE)) return;
        List<Wire.Site> markers = new ArrayList<>();
        if (player.level() == player.level().getServer().overworld())
            for (int plot : c.queue) {
                var b = c.plot(plot);
                if (b == null
                        || !b.pending()
                        || b.board == null
                        || !b.board.pos().closerToCenterThan(player.position(), 48)) continue;
                var candidate = SiteBoard.candidate(c, SiteBoard.job(b.kind));
                markers.add(
                        new Wire.Site(
                                b.id,
                                b.kind.ordinal(),
                                b.board.pos(),
                                b.turn,
                                b.target,
                                b.constructionPercent(),
                                candidate == null ? "" : candidate.name));
                if (markers.size() == 256) break;
            }
        if (markers.isEmpty() && pin == null && !data.lastWorks.containsKey(id)) return;
        var site = pin == null ? null : c.plot(pin.id());
        boolean pending = site != null && site.pending();
        var counts =
                pending
                        ? Map.copyOf(site.sponsored ? site.need : site.supplied)
                        : Map.<String, Integer>of();
        var pulse = new Wire.Works(c.id, markers, pin == null ? 0 : pin.id(), pending, counts);
        if (!pulse.equals(data.lastWorks.get(id))) {
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, pulse);
            data.lastWorks.put(id, pulse);
        }
        if (markers.isEmpty() && pin == null) data.lastWorks.remove(id);
    }

    private static final int[] NEAR_FLOORS = {0, 1, -1}, OTHER_FLOORS = {2, -2, 3, -3};

    static Point safe(ServerLevel w, Point desired, boolean large) {
        if (desired == null || !w.isPositionEntityTicking(desired.pos())) return null;
        // A saved position can be on a stair, bed or threshold. Search adjacent floor cells
        // before upper storeys. Previously the canopy won over the street after a reload.
        for (int pass = 0; pass < 2; pass++)
            for (int radius = 0; radius <= 2; radius++)
                for (int dz = -radius; dz <= radius; dz++)
                    for (int dx = -radius; dx <= radius; dx++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                        var col = desired.pos().offset(dx, 0, dz);
                        for (int dy : pass == 0 ? NEAR_FLOORS : OTHER_FLOORS) {
                            var pos = col.above(dy);
                            if (!w.isInWorldBounds(pos)
                                    || !w.isLoaded(pos)
                                    || !w.getBlockState(pos.below())
                                            .isFaceSturdy(w, pos.below(), Direction.UP)) continue;
                            if (!w.getBlockState(pos).getFluidState().isEmpty()) continue;
                            var box =
                                    large
                                            ? new AABB(
                                                    pos.getX() - 1,
                                                    pos.getY(),
                                                    pos.getZ() - 1,
                                                    pos.getX() + 2,
                                                    pos.getY() + 2.3,
                                                    pos.getZ() + 2)
                                            : new AABB(
                                                    pos.getX() + .18,
                                                    pos.getY(),
                                                    pos.getZ() + .18,
                                                    pos.getX() + .82,
                                                    pos.getY() + 1.89,
                                                    pos.getZ() + .82);
                            if (w.noCollision(box)) return new Point(pos);
                        }
                    }
        return null;
    }

    static Point evacuate(ServerLevel w, Building site, Citizen person) {
        Point best = null;
        double distance = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            int turn = (site.turn + i) & 3;
            int gap = ((turn & 1) == 0 ? site.rz() : site.rx()) + 2;
            Point to = safe(w, site.origin.local(turn, 0, 0, gap), false);
            if (to == null || site.contains(to.x(), to.z())) continue;
            double d = person.distanceToSqr(to.x() + .5, to.y(), to.z() + .5);
            if (d < distance) {
                distance = d;
                best = to;
            }
        }
        return best;
    }

    private static boolean present(ServerLevel w, UUID id) {
        return id != null && w.getEntity(id) != null && !w.getEntity(id).isRemoved();
    }

    private static void bodies(ServerLevel w, Colony c) {
        for (Person p : c.people) {
            if (p.bedSpot != null && !present(w, p.entity)) Rest.release(w, p);
            if (p.deployed || p.convoy > 0) {
                if (present(w, p.entity)
                        && w.getEntity(p.entity) instanceof Citizen resident
                        && resident.isSleeping()) resident.stopSleeping();
                if (present(w, p.entity)) w.getEntity(p.entity).discard();
                p.entity = null;
                continue;
            }
            if (present(w, p.entity)) {
                var e = w.getEntity(p.entity);
                p.health = e instanceof Citizen citizen ? citizen.getHealth() : p.health;
                if (!e.isPassenger()
                        && new Point(e.blockPosition()).distance(c.hall().origin) > 190) {
                    e.discard();
                    p.pos = c.hall().door();
                    p.entity = null;
                }
                continue;
            }
            Point point = safe(w, p.pos, false);
            if (point == null) {
                if (!w.isPositionEntityTicking(c.hall().origin.pos())) continue;
                point = safe(w, c.hall().door(), false);
            }
            if (point != null) spawn(w, c, p, null, point);
        }
        for (var u : c.conflict.units) {
            if (present(w, u.entity)) continue;
            Point point = safe(w, u.pos, false);
            if (point != null) spawn(w, c, null, u, point);
        }
        if (c.traditional) return;
        for (Vehicle v : c.fleet) {
            if (v.deployed) {
                if (present(w, v.entity)) {
                    var machine = w.getEntity(v.entity);
                    machine.ejectPassengers();
                    machine.discard();
                }
                v.entity = null;
                continue;
            }
            if (v.remaining > 0 || present(w, v.entity) || !w.isPositionEntityTicking(v.pos.pos()))
                continue;
            boolean air = v.model == Vehicle.Model.HELI;
            Point pos = safe(w, v.pos, true);
            if (air
                    && w.noCollision(
                            new AABB(v.pos.pos()).inflate(.75, 0, .75).expandTowards(0, 1.3, 0)))
                pos = v.pos;
            if (pos == null) continue;
            var machine =
                    (air ? Dominion.HELICOPTER : Dominion.TANK).create(w, EntitySpawnReason.EVENT);
            if (machine == null) continue;
            machine.snapTo(pos.x() + .5, pos.y() + .02, pos.z() + .5, v.yaw, 0);
            machine.bind(c, v);
            if (!w.addFreshEntity(machine)) v.entity = null;
        }
    }

    private static void spawn(ServerLevel w, Colony c, Person p, Conflict.Raider r, Point pos) {
        var entity = Dominion.CITIZEN.create(w, EntitySpawnReason.EVENT);
        if (entity == null) return;
        entity.snapTo(pos.x() + .5, pos.y() + .04, pos.z() + .5, 0, 0);
        entity.bind(c, p, r);
        if (!w.addFreshEntity(entity)) {
            if (p == null) r.entity = null;
            else p.entity = null;
        }
    }

    private static void locateBases(ServerLevel w, Colony c, DominionData data) {
        Conflict e = c.conflict;
        if (e.camp != null && (e.fort != null || !c.rivalEnabled)) return;
        boolean camp = !c.rivalEnabled || e.camp == null && (e.fort != null || e.roll(2) == 0);
        Kind k = camp ? Kind.CAMP : Kind.FORT;
        Point hall = c.hall().origin;
        for (int n = 0; n < 18; n++) {
            double theta = e.roll(628) * .01;
            int range = (camp ? 67 : 88) + e.roll(21);
            int x = hall.x() + (int) (range * Math.cos(theta)),
                    z = hall.z() + (int) (range * Math.sin(theta));
            Point spot = Construction.surface(w, x, z);
            if (spot == null) continue;
            var other = camp ? e.fort : e.camp;
            if (other != null && spot.distance(other.origin) < 43) continue;
            if (Math.abs(spot.y() - hall.y()) > 24) continue;
            int turn = e.roll(4);
            var check = Construction.survey(w, spot, k, turn, null);
            if (!check.ok()) continue;
            Building base =
                    new Building(
                            c.nextId, k, check.origin(), turn, camp ? 1 : Math.min(5, e.stage));
            base.region = Region.at(w, base.origin);
            base.timber = Timber.at(w, base.origin);
            if (data.occupied(base) || !Construction.check(w, base, 0).isEmpty()) continue;
            // Do not build enemy forts on existing roads or artificial foundations.
            if (!natural(w, base)) continue;
            c.nextId++;
            Construction.commission(w, base, 0);
            if (camp) e.camp = base;
            else e.fort = base;
            guards(c, camp);
            if (c.hasLookout())
                c.log("Получены сведения · " + k.title + " · " + base.origin.coords());
            return;
        }
    }

    private static boolean natural(ServerLevel w, Building b) {
        for (int dx = -b.rx(); dx <= b.rx(); dx++)
            for (int dz = -b.rz(); dz <= b.rz(); dz++) {
                var p = b.origin.pos().offset(dx, -1, dz);
                for (int i = 0; i < 3 && Construction.soft(w.getBlockState(p)); i++) p = p.below();
                var block = w.getBlockState(p);
                if (!(block.is(net.minecraft.tags.BlockTags.DIRT)
                        || block.is(net.minecraft.tags.BlockTags.GRASS_BLOCKS)
                        || block.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                        || block.is(net.minecraft.world.level.block.Blocks.SAND))) return false;
            }
        return true;
    }

    private static void guards(Colony c, boolean bandits) {
        var e = c.conflict;
        var base = bandits ? e.camp : e.fort;
        if (base == null
                || c.conflict.units.stream().anyMatch(r -> r.sentry && r.bandit == bandits)) return;
        for (int i = 0; i < (bandits ? 2 : 3); i++)
            enemy(c, base.origin.local(base.turn, i - 1, 0, base.kind.r + 1), true, bandits);
    }

    private static void enemy(Colony c, Point pos, boolean sentry, boolean bandit) {
        var r = new Conflict.Raider();
        r.id = c.nextId++;
        r.pos = pos;
        r.bandit = bandit;
        r.grade =
                bandit
                        ? (!c.rivalEnabled
                                        && (c.conflict.waveNumber >= 3
                                                || c.resistance.sizeModifier >= 2)
                                ? 2
                                : 1)
                        : c.conflict.stage;
        r.hp = (float) (20 * c.resistance.health);
        r.sentry = sentry;
        c.conflict.units.add(r);
    }

    private static void field(ServerLevel w, Colony c) {
        if (c.campaign.settled()) return;
        Conflict e = c.conflict;
        if (c.rivalEnabled
                && e.fort != null
                && e.fortRecovery <= 0
                && e.delay <= 0
                && e.fort.tier < Math.min(5, e.stage)
                && w.isPositionEntityTicking(e.fort.origin.pos())) {
            if (Construction.upgradeFort(w, e.fort, Math.min(5, e.stage)) && (c.hasLookout()))
                c.log("Донесение · соперник укрепил передовую базу.");
        }
        if (c.rivalEnabled && e.fortRecovery <= 0 && e.delay <= 0) {
            for (var guard : e.units) if (guard.sentry && !guard.bandit) guard.grade = e.stage;
        }
        if (e.truce <= 0) {
            inspectBase(w, c, e.camp, true);
            if (c.rivalEnabled) inspectBase(w, c, e.fort, false);
        }
        if (c.resistance != Resistance.PEACEFUL && !e.active() && e.left(c) == 0 && e.truce <= 0)
            startWave(w, c);
        if (!e.active()) return;
        if (!w.isPositionEntityTicking(c.hall().origin.pos())) return;
        // All allied damage comes from armed residents or crewed vehicles.
        boolean empty =
                e.units.stream().allMatch(r -> r.sentry || r.courier || r.escort)
                        && c.fleet.stream().noneMatch(v -> v.enemy);
        boolean lost = !c.hall().active() || c.people.isEmpty();
        if (empty || lost || ++e.battleSeconds > 165) {
            e.battleSeconds = 0;
            e.units.removeIf(r -> !r.sentry && !r.courier && !r.escort);
            c.fleet.removeIf(v -> v.enemy);
            e.nextWave =
                    c.clock + Math.max(110, c.resistance.delay((lost ? 3000 : 2100) + e.roll(601)));
            e.warned = false;
            if (lost) {
                c.defeats++;
                c.stock.add(Good.BREAD, -10).add(Good.COIN, -8);
                if (c.hasLookout())
                    c.tell("Враг ушёл с добычей. Восстанови ратушу и проверь гарнизон.");
            } else if (empty) {
                c.wins++;
                c.campaign.defended++;
                for (var p : c.people)
                    if (p.job.military() && p.ready())
                        p.remember(c.clock, 0, "Устоял в обороне города", 2);
                c.stock.add(Good.COIN, 9);
                if (c.hasLookout()) c.tell("Нападение отбито. Казна пополнилась на 9 монет.");
            } else if (c.hasLookout()) c.tell("Враг отступил. Гарнизон возвращается.");
        }
    }

    private static void inspectBase(ServerLevel w, Colony c, Building b, boolean camp) {
        var e = c.conflict;
        if (b == null || !Construction.loaded(w, b) || (camp ? e.campRecovery : e.fortRecovery) > 0)
            return;
        if (camp ? e.rebuildCamp : e.rebuildFort) {
            if (w.isPositionEntityTicking(b.origin.pos())) {
                guards(c, camp);
                if (camp) e.rebuildCamp = false;
                else e.rebuildFort = false;
            }
            return;
        }
        var near =
                w.players().stream()
                        .filter(
                                p ->
                                        c.members.containsKey(p.getUUID())
                                                && !p.isSpectator()
                                                && p.distanceToSqr(Vec3.atCenterOf(b.origin.pos()))
                                                        <= 64)
                        .findFirst();
        if (e.units.stream().anyMatch(u -> u.sentry && u.bandit == camp)) {
            if (near.isPresent())
                near.get()
                        .sendOverlayMessage(
                                Component.literal("Отбей точку у гарнизона · " + b.kind.title));
            return;
        }
        if (near.isPresent()
                && (c.resistance != Resistance.PEACEFUL
                        || (camp ? e.campAnger : e.fortAnger) > 0)) {
            int time = camp ? ++e.campHold : ++e.fortHold;
            near.get()
                    .sendOverlayMessage(Component.literal("Удержание позиции · " + time + " / 6"));
            if (time >= 6) {
                e.reward(c, camp ? Conflict.Target.CAMP : Conflict.Target.RESEARCH);
                if (camp) e.campHold = 0;
                else e.fortHold = 0;
            }
        } else {
            if (camp) e.campHold = 0;
            else e.fortHold = 0;
            int vacant = camp ? ++e.campEmpty : ++e.fortEmpty;
            if (vacant >= 50 && w.isPositionEntityTicking(b.origin.pos())) {
                guards(c, camp);
                if (camp) e.campEmpty = 0;
                else e.fortEmpty = 0;
            }
        }
    }

    static void startWave(ServerLevel w, Colony c) {
        var e = c.conflict;
        if (c.campaign.settled()
                || c.resistance == Resistance.PEACEFUL
                || !w.isPositionEntityTicking(c.hall().origin.pos())) return;
        Point spot = null;
        for (int i = 0; i < 80 && spot == null; i++) {
            int r = 32 + e.roll(15);
            double a = e.roll(628) * .01;
            Point p =
                    Construction.surface(
                            w,
                            c.hall().origin.x() + (int) (r * Math.sin(a)),
                            c.hall().origin.z() + (int) (r * Math.cos(a)));
            if (p == null
                    || Math.abs(p.y() - c.hall().origin.y()) > 12
                    || !w.isPositionEntityTicking(p.pos())) continue;
            boolean close = false;
            for (var plot : c.plots)
                if (plot.origin.distance(p) < plot.kind.r + 5) {
                    close = true;
                    break;
                }
            if (close) continue;
            spot = safe(w, p, false);
        }
        if (spot == null) {
            e.nextWave = c.clock + 16;
            return;
        }
        boolean bandit = !c.rivalEnabled || e.waveNumber == 0 || e.stage < 2;
        var arsenal = c.capital().conflict;
        int n = c.resistance.groupSize(c, bandit);
        if (!bandit && c.civic.enabled) {
            n = arsenal.industry.muster(arsenal, n);
            if (n == 0) {
                e.nextWave = c.clock + 90;
                e.warned = false;
                return;
            }
        }
        e.entry = spot;
        e.waveNumber++;
        e.battleSeconds = 1;
        for (int i = 0; i < n; i++) enemy(c, spot, false, bandit);
        if (!c.traditional
                && c.rivalEnabled
                && !bandit
                && e.stage >= 4
                && arsenal.supply >= 18
                && (c.civic.enabled
                        ? arsenal.industry.tanks + arsenal.industry.helicopters > 0
                        : arsenal.steel >= 28)
                && e.delay == 0) {
            boolean air =
                    c.civic.enabled
                            ? arsenal.industry.helicopters > 0
                                    && (arsenal.industry.tanks == 0 || e.waveNumber % 2 == 1)
                            : e.stage >= 5 && e.waveNumber % 2 == 1;
            var pos = air ? spot.plus(0, 7, 0) : safe(w, spot, true);
            if (pos != null) {
                if (!c.civic.enabled) arsenal.steel -= 28;
                else if (air) arsenal.industry.helicopters--;
                else arsenal.industry.tanks--;
                arsenal.supply -= 18;
                var machine =
                        new Vehicle(
                                c.nextId++,
                                air ? Vehicle.Model.HELI : Vehicle.Model.TANK,
                                pos,
                                true);
                machine.hp *= (float) c.resistance.health;
                c.fleet.add(machine);
            }
        }
        if (c.order != Colony.Order.HOLD) c.order = Colony.Order.DEFEND;
        if (!c.hasLookout()) return;
        if (c.rivalEnabled) e.intel(c);
        c.tell(
                "Тревога · "
                        + (bandit ? "разбойники" : e.enemyName)
                        + " наступают со стороны "
                        + spot.coords()
                        + ".");
    }
}
