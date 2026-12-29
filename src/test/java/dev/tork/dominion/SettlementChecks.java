package dev.tork.dominion;

import static dev.tork.dominion.FieldKit.*;
import static dev.tork.dominion.Kind.*;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;

/** Behaviour shared by the solo screen and the remote co-owner. Runs after registry bootstrap. */
final class SettlementChecks {
    private static final UUID ID = new UUID(34, 81);
    private static final UUID PEER = new UUID(11, 24);
    private static final Point START = new Point(-200, 84, 108);

    private static void check(boolean yes, String what) {
        if (!yes) throw new AssertionError(what);
    }

    private static Wire.View view(Colony c, UUID recipient) {
        return new Wire.View(
                recipient,
                c,
                Map.of(ID, "TorK", PEER, "Guest"),
                "",
                "",
                "sync",
                List.of(),
                List.of(),
                "",
                false,
                false);
    }

    private static Colony clientCopy(Colony c) {
        return DominionData.JSON.fromJson(Control.snapshot(view(c, ID)), Wire.View.class).city();
    }

    private static void reject(byte[] data) {
        try {
            SnapshotBytes.decode(data);
        } catch (IllegalArgumentException ex) {
            return;
        }
        throw new AssertionError("Invalid snapshot accepted");
    }

    private static void damageAndEquipment() {
        var c = new Colony("Гарнизон", ID, "TorK", START, 0, 3, 1);
        c.id = ID;
        c.civic.enabled = true;
        var post = new Building(c.nextId++, BARRACKS, START.plus(25, 0, 0), 0, 1);
        c.plots.add(post);
        for (int i = 0; i <= 100; i++) {
            post.measured(i, 100);
            check(
                    post.integrity == i
                            && post.percent().equals(i + "%")
                            && post.active() == (i >= 50),
                    "block count " + i);
        }
        post.measured(51, 102);
        check(post.percent().equals("50%") && post.active(), "exactly half");
        post.measured(50, 102);
        check(post.percent().equals("49,02%") && !post.active(), "nearly half");
        post.measured(398, 415);
        check(post.percent().equals("95,9%") && post.active(), "missing 17");
        post.measured(1, 3);
        check(post.percent().equals("33,33%"), "third");
        post.measured(100, 100);
        var guard = c.people.getFirst();
        check(of(c, guard).equals(CIVIL), "unassigned has no gear");
        check(c.assign(guard.id, Job.GUARD).isEmpty(), "recruit at barracks");
        guard.training = 0;
        var gearRequest = "gear" + guard.id;
        check(
                Requests.list(c).stream()
                        .anyMatch(
                                e ->
                                        e.id().equals(gearRequest)
                                                && e.target() == guard.id
                                                && e.note().contains("оружие")),
                "empty guard requests weapon");
        for (Job special : java.util.List.of(Job.SHEPHERD, Job.FISHER, Job.RABBIT_KEEPER))
            check(
                    Tools.describe(special, 1).equals(Tools.required(special)),
                    "no wood required for " + special);
        for (int tier = 1; tier <= 5; tier++) {
            post.tier = tier;
            check(of(c, guard).equals(CIVIL) && !c.canDeploy(guard), "no equipment from levels");
            for (var w : Weapon.values())
                for (var suit : Suit.values())
                    for (var m : Finish.values()) {
                        var profile = new FieldKit(w, suit, m, tier);
                        for (int dye = 0; dye < 16; dye++)
                            check(
                                    fromVisual(profile.visual(dye) | (7 << 20)).equals(profile),
                                    "visual flags");
                    }
        }
        guard.gear.names.put(Loadout.Slot.HAND, "iron_dominion:iskra");
        check(!c.canDeploy(guard), "no ammo");
        guard.gear.names.put(Loadout.Slot.AMMO, "iron_dominion:cartridge");
        guard.gear.remainder.put(Loadout.Slot.AMMO, 3);
        check(of(c, guard).rifle() && c.canDeploy(guard), "manual rifle");
        c.traditional = true;
        check(!of(c, guard).rifle() && !c.canDeploy(guard), "era lock");
        check(guard.gear.need(c, guard.job).equals("оружие"), "replace locked rifle");
        var raider = new Conflict.Raider();
        for (raider.grade = 1; raider.grade <= 5; raider.grade++)
            for (raider.id = 1; raider.id <= 14; raider.id++)
                check(!enemy(c, raider).rifle(), "enemy era lock");
        guard.gear.names.put(Loadout.Slot.HAND, "iron_dominion:windlass");
        check(!c.canDeploy(guard), "wrong ammo");
        check(
                Requests.list(c).stream()
                        .anyMatch(e -> e.id().equals(gearRequest) && e.note().contains("стрелы")),
                "wrong ammo requests arrows");
        guard.gear.names.put(Loadout.Slot.CHEST, "iron_dominion:archer_diamond_chestplate");
        guard.gear.names.put(Loadout.Slot.AMMO, "minecraft:arrow");
        check(
                c.canDeploy(guard) && of(c, guard).weapon() == Weapon.CROSSBOW,
                "personal crossbow and arrows");
        check(
                Requests.list(c).stream().noneMatch(e -> e.id().equals(gearRequest)),
                "request clears when equipped");
        post.measured(49, 100);
        var data = new DominionData();
        data.cities.put(c.id, c);
        var restored = DominionData.read(DominionData.write(data)).cities.get(c.id);
        var p = restored.person(guard.id);
        var barracks = restored.plot(post.id);
        check(
                p.gear.names.equals(guard.gear.names)
                        && barracks.presentBlocks == 49
                        && barracks.structureBlocks == 100,
                "save loadout and ruin");
        barracks.measured(50, 100);
        check(
                of(restored, p)
                        .equals(new FieldKit(Weapon.CROSSBOW, Suit.ARCHER, Finish.DIAMOND, 5)),
                "repair preserves loadout");
        check(clientCopy(restored).person(p.id).gear.names.equals(p.gear.names), "co-op loadout");
        check(
                restored.assign(p.id, Job.FREE).isEmpty()
                        && of(restored, p).weapon() == Weapon.EMPTY
                        && p.gear.worn(Loadout.Slot.HAND),
                "store weapon when off duty");
        for (Job job : Job.values()) {
            var uniform = Suit.uniform(job);
            if (uniform == Suit.PLAIN) continue;
            var person = new Person(2, "A", 1, job, START);
            check(FieldKit.of(restored, person).equals(CIVIL), "no default uniform");
            for (var part : Loadout.Slot.values())
                if (part.armor()) {
                    var affected = Loadout.skill(uniform, part);
                    int initial = person.stat(affected);
                    person.gear.names.put(
                            part,
                            "iron_dominion:"
                                    + uniform.name().toLowerCase(java.util.Locale.ROOT)
                                    + "_test");
                    check(person.stat(affected) == initial + 1, "bonus from worn " + part);
                    person.gear.names.clear();
                    check(person.stat(affected) == initial, "removed bonus " + part);
                }
        }
        System.out.println(
                "Verified integrity, save, manual gear, personal ammo, per-piece stats and all"
                    + " visual flags");
    }

    private static void constructionAndSkills() {
        var c = new Colony("Город у реки", ID, "TorK", START, 1, 1, 1);
        c.civic.enabled = true;
        c.stakeHall(START, 2, Timber.OAK, Region.FOREST);
        var b = c.hall();
        b.buildTotal = 425;
        b.placed = 375;
        b.buildDone = 212;
        b.buildHeight = 5;
        check(b.constructionPercent() == 49, "count physical blocks, not paid work");
        b.buildDone = 424;
        check(b.constructionPercent() == 99, "no premature 100%");
        b.buildDone = 425;
        check(b.constructionPercent() == 100, "last block counts");
        b.buildDone = 213;
        b.workAt = START.pos();
        b.assignedBuilder = 3;
        c.report("поломка");
        c.report("второе событие");
        var data = new DominionData();
        data.cities.put(c.id, c);
        var saved = DominionData.read(DominionData.write(data)).cities.get(c.id);
        check(
                saved.reports != null && saved.reports.isEmpty() && c.reports.size() == 2,
                "one-shot notifications");
        check(
                saved.hall().constructionPercent() == 50
                        && saved.hall().buildHeight == 5
                        && saved.hall().placed == 375
                        && saved.hall().assignedBuilder == 0
                        && saved.hall().workAt == null,
                "restore counters without entity references");
        check(clientCopy(c).hall().constructionPercent() == 50, "same count on client");
        var person = c.people.getFirst();
        for (var stat : Stats.values()) person.stats.put(stat, 0);
        check(Math.abs(person.buildPace() - .35) < 1e-8, "zero aptitude can still work");
        for (var job : Job.values()) {
            String guide = Stats.guide(person, job, false);
            check(!guide.isBlank(), "profession help");
            if (job == Job.FREE) continue;
            for (var key : Stats.forJob(job)) {
                check(guide.contains(key.title), "missing key attribute");
                person.stats.put(key, 1);
                check(Math.abs(person.aptitude(job) - .05) < 1e-8, "equal weight");
                person.stats.put(key, 0);
            }
        }
        for (var stat : Stats.values()) person.stats.put(stat, 10);
        check(
                Math.abs(person.buildPace() - 1.25) < 1e-8
                        && person.fuelBonus() == 2
                        && Math.abs(person.routePace(Job.PORTER) - 1.10) < 1e-8,
                "skill calculation");
        for (var stat : Stats.values()) check(!stat.explain(person, true).isBlank(), "stat help");
        check(
                !Region.valid(Region.FIXED | 3 << 13) && !Region.valid(1 << 16),
                "invalid coordinate flags");
    }

    private static void shaftAndOrderCompatibility() {
        for (int turn = 0; turn < 4; turn++) {
            var mine = new Building(76, Kind.MINE, START, turn, 1);
            mine.region = Region.PLAINS;
            mine.timber = Timber.OAK;
            check(!Worksites.areaPost(mine), "no survey required for a mine");
            var earlier = Minework.plan(mine).path;
            for (int tier = 1; tier <= 5; tier++) {
                mine.tier = mine.target = tier;
                var layout = Minework.plan(mine);
                check(
                        layout.path.subList(0, earlier.size()).equals(earlier),
                        "shaft route changed on upgrade");
                check(
                        layout.path.getFirst().pos().equals(START.local(turn, 0, 1, 1)),
                        "entrance under roof");
                var seen = new HashSet<Point>();
                var left = new HashSet<Integer>();
                var right = new HashSet<Integer>();
                int previous = 0;
                for (int i = 0; i < layout.path.size(); i++) {
                    var cell = layout.path.get(i);
                    check(seen.add(cell.pos()), "duplicate waypoint");
                    if (i == 0) continue;
                    if (cell.arm() == -1) left.add(cell.floor());
                    if (cell.arm() == 1) right.add(cell.floor());
                    check(cell.parent() >= 0 && cell.parent() < i, "route is a tree");
                    var from = layout.path.get(cell.parent()).pos();
                    var to = cell.pos();
                    check(
                            Math.abs(from.x() - to.x()) + Math.abs(from.z() - to.z()) == 1
                                    && from.y() - to.y() >= 0
                                    && from.y() - to.y() <= 1,
                            "jump or diagonal");
                    int cur = previous;
                    for (int limit = 0; cur != cell.parent(); limit++) {
                        check(limit < layout.path.size(), "cannot reach next face");
                        int n = layout.next(cur, cell.parent());
                        check(
                                layout.path.get(n).parent() == cur
                                        || layout.path.get(cur).parent() == n,
                                "nonadjacent move");
                        cur = n;
                    }
                    previous = i;
                    check(layout.next(i, 0) == cell.parent(), "no route home");
                }
                check(
                        left.equals(right) && left.size() == layout.levels,
                        "missing lateral galleries");
                earlier = layout.path;
            }
            mine.tier = mine.target = 1;
            mine.asBuilt = Architecture.Edition.V08;
            var old = mine.existing(0);
            mine.shaftMouth = 3;
            var excavated = mine.existing(0);
            check(old.size() == excavated.size() + 3, "do not repair an entrance made by a miner");
            mine.integrity = 75;
            mine.start(new Cargo());
            check(mine.asOrdered == Architecture.Edition.V08 && mine.plan(1, 0).equals(excavated), "repair changed plan");
            mine.complete();
            mine.tunnel = 21;
            mine.start(new Cargo());
            check(mine.asOrdered == Architecture.CURRENT && mine.existing(0).equals(excavated), "old layout during upgrade");
            check(
                    mine.plan(2, 0).equals(Architecture.plan(Kind.MINE, 2, turn, false, 0)),
                    "new mine layout");
            mine.completeAfterCancellation();
            check(
                    mine.asBuilt == Architecture.Edition.V08 && mine.existing(0).equals(excavated),
                    "cancel lost the original layout");
            mine.start(new Cargo());
            mine.complete();
            check(mine.asBuilt == Architecture.CURRENT && mine.tunnel == 21, "upgrade reset shaft");
        }
        for (var kind : List.of(Kind.MILL, Kind.FIELD, Kind.FARM)) {
            var post = new Building(104, kind, START, 3, 1);
            post.zoneStart = START.plus(-3, 75, 0);
            post.zoneEnd = START.plus(2, -28, 3);
            check(Worksites.areaPost(post) && Worksites.area(post) == 24, "wrong survey bounds");
            for (int y : new int[] {-300, 0, 123, 340}) {
                check(
                        Worksites.inside(post, START.plus(1, y, 2))
                                && !Worksites.inside(post, START.plus(3, y, 2)),
                        "survey height leaked");
            }
        }
        System.out.println(
                "Verified 4 shaft orientations x 5 tiers, continuity, repair, upgrade, cancellation"
                    + " and three X/Z area types");
    }

    private static void savedDesigns() {
        for(int format: new int[] {8,9}) {
            var c=new Colony("Город у реки",ID,"TorK",START,2,1,1);
            c.civic.enabled=true;
            c.format=format;
            c.hall().tier=c.hall().target=4;
            c.hall().region=Region.PLAINS;
            var order=new Building(55,BUILDER,START.plus(25,0,0),1,0);
            order.start(new Cargo());
            order.placed=38;
            order.need.put("minecraft:oak_planks",100);
            order.supplied.put("minecraft:oak_planks",18);
            c.plots.add(order);
            c.conflict.fort=new Building(56,FORT,START.plus(65,0,0),1,3);
            // Remove all the new fields, just as on disk before 0.10.
            var stored=DominionData.JSON.toJsonTree(List.of(c)).getAsJsonArray();
            for(var plot:stored.get(0).getAsJsonObject().getAsJsonArray("plots")){
                var fields=plot.getAsJsonObject();
                fields.remove("asBuilt");fields.remove("asOrdered");
                if(format==9) {
                    fields.addProperty("original08",false);
                    fields.addProperty("order08",false);
                }
            }
            var restored=DominionData.read(List.of(stored.toString()));
            c=restored.cities.get(c.id);
            var prior=format==8 ? Architecture.Edition.V08 : Architecture.Edition.V09;
            var hall=c.hall();
            var ref=Architecture.plan(HALL,4,hall.turn,false,c.color,Region.PLAINS,HouseForm.SQUARE,prior);
            check(c.format==10 && hall.asBuilt==prior && hall.existing(c.color).equals(ref),"new roof charged on load");
            check(c.conflict.fort.asBuilt==prior,"fort lost its original layout");
            order=c.plots.get(1);
            check(order.asOrdered==prior && order.placed==38 && order.remaining()==82,"paid order changed on load");
            order.complete();
            check(order.asBuilt==prior,"old order completed in different style");
            hall.integrity=89;hall.start(new Cargo());
            check(hall.asOrdered==prior && hall.plan(4,c.color).equals(ref),"new plan charged for repair");
            hall.complete();
            hall.start(new Cargo());
            var remote=clientCopy(c).hall();
            check(remote.existing(c.color).equals(ref) && remote.plan(5,c.color).equals(Architecture.plan(HALL,5,hall.turn,false,c.color,Region.PLAINS,HouseForm.SQUARE)),"coop preview");
            var reload=DominionData.read(DominionData.write(restored)).cities.get(c.id).hall();
            check(reload.asOrdered==Architecture.CURRENT && reload.asBuilt==prior,"second load lost active upgrade");
            reload.completeAfterCancellation();
            check(reload.existing(c.color).equals(ref),"cancellation changed paid structure");
            reload.start(new Cargo());
            reload.complete();
            check(reload.asBuilt==Architecture.CURRENT && reload.tier==5,"did not adopt new plan");
            if(format==9) {
                var old=stored.get(0).getAsJsonObject().getAsJsonArray("plots");
                old.get(0).getAsJsonObject().addProperty("original08",true);
                old.get(1).getAsJsonObject().addProperty("order08",true);
                var mixed=DominionData.read(List.of(stored.toString())).cities.get(c.id);
                check(mixed.hall().asBuilt==Architecture.Edition.V08 && mixed.plots.get(1).asOrdered==Architecture.Edition.V08 && mixed.conflict.fort.asBuilt==prior,"0.8 colony saved in 0.9");
            }
        }
        for(int turn=0;turn<4;turn++)for(int color=0;color<16;color++)for(int tier=1;tier<=4;tier++){
            var before=Architecture.plan(HALL,tier,turn,false,color,Region.PLAINS,HouseForm.SQUARE,Architecture.Edition.V09);
            var after=Architecture.plan(HALL,tier,turn,false,color,Region.PLAINS,HouseForm.SQUARE);
            int edits=0;
            check(before.size()==after.size(),"unexpected edits to imported hall");
            for(int i=0;i<before.size();i++) {
                var v=after.get(i);
                if(v.equals(before.get(i)))continue;
                var p=v.offset().rotate(net.minecraft.world.level.block.Rotation.values()[(4-turn)&3]);
                check(tier==4 && p.getX()==-4 && p.getZ()==5 && p.getY()>=0 && p.getY()<7 && v.state()==net.minecraft.world.level.block.Blocks.STRIPPED_OAK_LOG.defaultBlockState(),"only the oaken column can change");
                var right=new net.minecraft.core.BlockPos(4,p.getY(),5).rotate(net.minecraft.world.level.block.Rotation.values()[turn]);
                check(after.contains(new Architecture.Voxel(right,v.state())),"column symmetry");
                edits++;
            }
            check(edits==(tier==4?7:0),"unexpected imported hall changes");
        }
    }

    static void run() {
        savedDesigns();
        shaftAndOrderCompatibility();
        constructionAndSkills();
        damageAndEquipment();
        var c = new Colony("Город у реки", ID, "TorK", START, 1, 1, 1);
        c.id = ID;
        c.civic.enabled = true;
        c.stakeHall(START, 2, Timber.BIRCH, Region.DESERT);
        var h = c.hall();
        check(
                c.founding()
                        && h.pending()
                        && !h.active()
                        && h.tier == 0
                        && h.target == 1
                        && c.current() == h,
                "first hall not ordered");
        check(
                c.people.stream()
                        .allMatch(p -> p.job == Job.FREE && p.home == 0 && p.toolId.isEmpty()),
                "unemployed and homeless");
        check(
                Requests.list(c).stream().anyMatch(e -> e.id().equals("hire" + h.id))
                        && Requests.list(c).stream().noneMatch(e -> e.id().equals("start")),
                "premature hut request");
        check(
                !c.buildIssue(HOME).isEmpty() && !c.buildIssue(BUILDER).isEmpty(),
                "construction unlocked too soon");
        var builder = c.people.getFirst();
        check(
                c.assign(builder.id, Job.BUILDER).isBlank()
                        && c.workplace(builder) == h
                        && Tools.limit(c, builder) == 1,
                "start builder");
        check(!c.assign(c.people.get(1).id, Job.MINER).isBlank(), "miners require post");
        check(clientCopy(c).founding(), "first order in co-op");
        c.completed(h);
        check(
                !c.founding()
                        && h.active()
                        && c.buildIssue(BUILDER).isBlank()
                        && !c.buildIssue(HOME).isBlank(),
                "bootstrap hut gate");
        var hut = new Building(0, BUILDER, START.plus(17, 0, 0), 0, 0);
        hut.inherit(h, HouseForm.SQUARE);
        check(
                c.schedule(hut).isEmpty()
                        && c.workplace(builder) == hut
                        && Tools.limit(c, builder) == 1,
                "hut construction");
        c.completed(hut);
        check(
                c.buildIssue(HOME).isBlank()
                        && hut.district() == Region.DESERT
                        && hut.timber == Timber.BIRCH,
                "separate wood and district");
        for (var region : Region.values()) {
            check(region.choose(0) == region, "auto");
            for (int i = 1; i < Region.choices(); i++) {
                check(region.choose(i).style.ordinal() == i - 1, "manual region");
                for (var shape : HouseForm.values()) {
                    int flags = Region.flags(i, shape) | 255 | 256;
                    int fixed = flags | Region.FIXED;
                    check(
                            Region.valid(fixed)
                                    && Region.choice(fixed) == i
                                    && HouseForm.of(fixed) == shape
                                    && CityColor.decode(flags) == CityColor.decode(fixed),
                            "fixed preview flags");
                    check(
                            Region.valid(flags)
                                    && Region.choice(flags) == i
                                    && HouseForm.of(flags) == shape,
                            "preview flags");
                }
            }
        }
        check(!Region.valid(13 << 9) && !Region.valid(3 << 13), "invalid preview flags");
        var conflict = c.conflict;
        c.rivalEnabled = false;
        conflict.battleSeconds = 8;
        conflict.warned = true;
        conflict.waveNumber = 7;
        conflict.entry = START.plus(60, 0, 25);
        conflict.nextWave = 12345;
        c.fleet.add(new Vehicle(10001, Vehicle.Model.HELI, START, true));
        c.fleet.add(new Vehicle(10002, Vehicle.Model.TANK, START, false));
        var hidden = clientCopy(c);
        check(
                !hidden.conflict.active()
                        && !hidden.conflict.warned
                        && hidden.conflict.nextWave == 0
                        && hidden.conflict.entry == null
                        && hidden.conflict.waveNumber == 0
                        && hidden.fleet.size() == 1
                        && !hidden.fleet.getFirst().enemy,
                "undetected attack information");
        check(
                conflict.active() && conflict.entry != null && c.fleet.size() == 2,
                "server keeps fighting");
        var tower = new Building(c.nextId++, TOWER, START.plus(40, 0, 20), 0, 2);
        c.plots.add(tower);
        var watch = c.people.get(1);
        check(c.assign(watch.id, Job.WATCH).isEmpty(), "watchman");
        watch.training = 0;
        watch.pos = START;
        check(!clientCopy(c).conflict.active(), "report from inactive post");
        watch.pos = tower.door();
        var report = clientCopy(c);
        check(
                report.conflict.active()
                        && report.conflict.warned
                        && report.conflict.entry.equals(conflict.entry)
                        && report.fleet.size() == 2
                        && report.conflict.waveNumber == 7,
                "missing report on duty");
        watch.rest = 4;
        check(!clientCopy(c).conflict.active(), "report while resting");
        var tiny = Control.snapshot(view(null, ID));
        check(tiny.equals(SnapshotBytes.decode(SnapshotBytes.encode(tiny))), "small packet");
        c.rules = new Rules(120, 120, 16, 160, 2700);
        while (c.people.size() < c.rules.residents()) c.arrive(Job.FREE);
        var ids =
                BuiltInRegistries.ITEM.stream()
                        .filter(i -> i != Items.AIR)
                        .map(Materials::id)
                        .filter(key -> key.startsWith("minecraft:"))
                        .toList();
        var random = new Random(110715);
        int i = 0;
        for (var p : c.people) {
            p.tool = "components-hidden";
            for (int j = 0; j < 27; j++) {
                p.slots.put(j, "private component " + "0123456789".repeat(12));
                p.bag.put(ids.get((j + i * 27) % ids.size()), 1 + random.nextInt(64));
                p.trunk.add(START.plus(i, j, i));
            }
            i++;
        }
        while (c.plots.size() < c.rules.plots()) {
            int n = c.plots.size();
            var plot =
                    new Building(
                            c.nextId++, HOME, START.plus(n % 15 * 15, 0, n / 15 * 15), n % 4, 4);
            plot.inherit(h, HouseForm.values()[n % 3]);
            plot.start(new Cargo());
            plot.detailed = true;
            plot.cut.add(START);
            plot.fill.add(START);
            plot.manual.add(1);
            for (int j = 0; j < 27; j++) {
                String key = ids.get((n * 27 + j) % ids.size());
                plot.inventory.put(key, random.nextInt(64) + 1);
                plot.need.put(key, random.nextInt(120) + 65);
                plot.supplied.put(key, random.nextInt(64) + 1);
            }
            c.plots.add(plot);
            c.queue.add(plot.id);
        }
        c.civic.works.add(
                new Terrain.Order(
                        Terrain.Mode.LEVEL,
                        Terrain.Material.STONE,
                        START,
                        START,
                        Collections.nCopies(3000, START),
                        Collections.nCopies(2000, START),
                        200,
                        101,
                        ""));
        var orders = Requests.list(c);
        for (var errand : orders) c.errands.put(errand.id(), random.nextBoolean() ? ID : PEER);
        for (var who : List.of(ID, PEER)) {
            String raw = Control.snapshot(view(c, who));
            byte[] data = SnapshotBytes.encode(raw);
            String restored = SnapshotBytes.decode(data);
            check(
                    raw.equals(restored) && data.length < SnapshotBytes.WIRE_LIMIT,
                    "oversized or changed packet");
            check(
                    !raw.contains("private component") && !raw.contains("components-hidden"),
                    "raw items leaked");
            var snapshot = DominionData.JSON.fromJson(restored, Wire.View.class);
            var town = snapshot.city();
            check(
                    snapshot.self().equals(who)
                            && town.people.size() == 120
                            && town.plots.size() == 160
                            && town.errands.equals(c.errands)
                            && Requests.list(town).size() == orders.size()
                            && town.people.getFirst().slots.isEmpty(),
                    "incomplete city");
            check(
                    town.civic.works.getFirst().size() == 5000
                            && town.civic.works.getFirst().add().isEmpty(),
                    "compact terrain");
            reject(Arrays.copyOf(data, data.length - 9));
            System.out.println(
                    "SNAPSHOT "
                            + (who.equals(ID) ? "host" : "peer")
                            + " 120 people 160 plots "
                            + orders.size()
                            + " requests "
                            + raw.getBytes(StandardCharsets.UTF_8).length
                            + " B -> "
                            + data.length
                            + " B");
        }
        reject(new byte[0]);
        reject(new byte[SnapshotBytes.WIRE_LIMIT + 1]);
        try {
            var output = new ByteArrayOutputStream();
            try (var stream = new GZIPOutputStream(output)) {
                stream.write(new byte[SnapshotBytes.DECODE_LIMIT + 1]);
            }
            reject(output.toByteArray());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
