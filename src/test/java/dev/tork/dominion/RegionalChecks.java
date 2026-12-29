package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Cross-product checks are separate from replays of the live game clients. */
public final class RegionalChecks {
    private static final Map<String, Integer> errors = new LinkedHashMap<>();
    private static final Map<String, Set<String>> shapes = new TreeMap<>();
    private static final Map<String, Set<Integer>> profiles = new TreeMap<>();
    private static int checked, homes, volume;

    private static void problem(String key, String label, Object detail) {
        if (errors.merge(key, 1, Integer::sum) <= 3)
            System.out.println("BAD " + key + " " + label + " " + detail);
    }

    private static void check(
            Kind k, Region r, HouseForm form, int tier, int turn, boolean closed) {
        int color = 8;
        String lab = k + " " + r + " " + form + " " + tier + " " + turn;
        try {
            var plan = Architecture.plan(k, tier, turn, closed, color, r, form);
            var bill = Materials.list(plan);
            var voxels = new HashMap<BlockPos, BlockState>();
            var queue = new ArrayDeque<BlockPos>();
            int high = 0, beds = 0, doors = 0;
            for (var v : plan) {
                var pos = v.offset();
                var s = v.state();
                if (Math.abs(pos.getX()) > k.sizeX(turn)
                        || Math.abs(pos.getZ()) > k.sizeZ(turn)
                        || pos.getY() < high
                        || pos.getY() > SiteWorks.height(k)
                        || s.isAir()
                        || voxels.put(pos, s) != null) problem("invalid-volume:" + k, lab, v);
                if (pos.getY() == 0) queue.add(pos);
                high = pos.getY();
                if (!Materials.secondary(s) && s.getBlock() instanceof BedBlock) beds++;
                if (!Materials.secondary(s) && s.getBlock() instanceof DoorBlock) doors++;
            }
            if (turn == 0 && plan.stream().noneMatch(v -> v.state().getLightEmission() > 0))
                problem("dark:" + k, lab, tier);
            if (!k.enemy() && tier <= 2) {
                for (var entry : bill.keySet()) {
                    if (entry.contains("prismarine")
                            || entry.contains("waxed_")
                            || entry.endsWith(":end_rod")
                            || entry.endsWith(":sea_lantern")
                            || entry.endsWith(":anvil")
                            || entry.endsWith(":iron_block")
                            || entry.endsWith(":cauldron")) problem("starter-budget", lab, entry);
                }
                if (tier == 1
                        && (k == Kind.LAB || k == Kind.MINE || k == Kind.LIBRARY)
                        && plan.size() > 225) problem("starter-size", lab, plan.size());
            }
            if (k == Kind.MINE) {
                for (int[] at : new int[][] {{0, 0}, {1, 0}, {1, -1}}) {
                    var hole = new Point(0, 0, 0).local(turn, at[0], 0, at[1]).pos();
                    if (voxels.containsKey(hole)) problem("shaft-sealed", lab, hole);
                }
            }
            if (k == Kind.HOME) {
                homes++;
                if (beds != 2 + 2 * tier) problem("home-beds:" + form, lab, beds);
            }
            if (k.specialist() != null) {
                if (beds != (k.pasture() ? 1 : 0)) problem("employee-bed:" + k, lab, beds);
                long bins = voxels.values().stream().filter(v -> v.is(BARREL)).count();
                if (bins != (k.rural() ? 1 : 0)) problem("employee-bin:" + k, lab, bins);
                if (k.pasture()) {
                    long gates =
                            voxels.values().stream()
                                    .filter(
                                            s ->
                                                    s.getBlock()
                                                            instanceof
                                                            net.minecraft.world.level.block
                                                                    .FenceGateBlock)
                                    .count();
                    if (gates != 2) problem("pen-gates:" + k, lab, gates);
                    for (int z = 1; z <= 5; z++)
                        for (int y = 1; y <= 2; y++) {
                            var cell = voxels.get(new Point(0, 0, 0).local(turn, 0, y, z).pos());
                            if (cell != null && cell.canOcclude())
                                problem("pen-lane:" + k, lab, cell);
                        }
                }
            }
            if (k == Kind.FARM || k == Kind.FIELD) {
                if (beds != (k == Kind.FARM ? 1 : 0)
                        || plan.stream()
                                        .filter(v -> v.state().getBlock() instanceof CropBlock)
                                        .count()
                                != (k == Kind.FARM ? 18 : 42)
                        || plan.stream().filter(v -> v.state().is(WATER)).count() != 1
                        || plan.stream().filter(v -> v.state().is(BARREL)).count() != 1)
                    problem("field-layout", lab, bill);
            }
            if (k == Kind.HALL) {
                var nook = new Point(0, 0, 0).local(turn, 2, 1, 0).pos();
                if (voxels.containsKey(nook)
                        || voxels.containsKey(nook.above())
                        || !voxels.containsKey(nook.below())) problem("crate-clearance", lab, nook);
            }
            if (k == Kind.HALL && beds != 6) problem("hall-beds", lab, beds);
            if ((k == Kind.HOME || k == Kind.HALL)
                    && bill.getOrDefault(
                                    "minecraft:"
                                            + (tier == 1
                                                    ? "white"
                                                    : CityColor.at(color).dye.getName())
                                            + "_bed",
                                    0)
                            != beds) problem("bad-bed-cost:" + k, lab, bill);
            for (var v : plan) {
                var pos = v.offset();
                var s = v.state();
                var other = Materials.other(s, pos);
                if (other != null && voxels.get(other) != Materials.partner(s))
                    problem("half:" + k + ":" + s.getBlock(), lab, v);
                if (s.getBlock() instanceof BedBlock && !voxels.containsKey(pos.below()))
                    problem("floating-bed:" + k, lab, v);
                if (s.getBlock() instanceof DoorBlock) {
                    for (Direction d :
                            List.of(
                                    s.getValue(HORIZONTAL_FACING),
                                    s.getValue(HORIZONTAL_FACING).getOpposite())) {
                        var cell = voxels.get(pos.relative(d));
                        if (cell != null && cell.canOcclude())
                            problem("door-clearance:" + k, lab, v + " " + cell);
                    }
                }
                if (s.is(LANTERN) || s.is(TORCH) || s.getBlock() instanceof FlowerPotBlock) {
                    BlockPos base =
                            s.is(LANTERN) && s.getValue(HANGING) ? pos.above() : pos.below();
                    if (!voxels.containsKey(base)) problem("light:" + k, lab, v);
                }
                if (s.is(GLASS_PANE)) {
                    boolean clear = false;
                    for (var dir : List.of(Direction.EAST, Direction.SOUTH)) {
                        var a = voxels.get(pos.relative(dir));
                        var b = voxels.get(pos.relative(dir.getOpposite()));
                        if ((a == null || !a.canOcclude()) && (b == null || !b.canOcclude()))
                            clear = true;
                    }
                    if (!clear) problem("blind:" + k, lab, pos);
                }
            }
            if (k == Kind.GATE)
                for (int y = 0; y < 3; y++)
                    for (int x = -1; x <= 1; x++) {
                        var pos = new Point(0, 0, 0).local(turn, x, y, 0).pos();
                        if (voxels.containsKey(pos) != closed) problem("portcullis", lab, pos);
                    }
            if (switch (k) {
                        case HELIPAD, FIELD, YARD, MARKET, WALL, GATE, CAMP, FORT -> false;
                        default -> true;
                    }
                    && doors < 1) problem("missing-door:" + k, lab, doors);
            if (tier > 1) {
                var before = Architecture.plan(k, tier - 1, turn, closed, color, r, form);
                int changes = voxels.size();
                for (var prior : before) {
                    var current = voxels.get(prior.offset());
                    if (current == prior.state()) changes--;
                    else if (current == null) changes++;
                    else if (current.getBlock() == prior.state().getBlock()
                            && Construction.reconcile(prior.state(), current) != current)
                        problem(
                                "reconcile:" + k + ":" + current.getBlock(),
                                lab,
                                prior + " -> " + current);
                }
                if (changes < 12) problem("weak-tier:" + k + "-" + tier, lab, changes);
            }
            if (turn == 0 && !closed) {
                String label = k + "-" + form + "-" + tier;
                profiles.computeIfAbsent(label, key -> new HashSet<>()).add(plan.hashCode());
                StringBuilder shape = new StringBuilder();
                for (var v : plan) {
                    var off = v.offset();
                    shape.append(
                            (char)
                                    ((off.getX() + 16) * 1024
                                            + (off.getZ() + 16) * 32
                                            + off.getY()));
                }
                shapes.computeIfAbsent(label, key -> new HashSet<>()).add(shape.toString());
            }
            while (!queue.isEmpty()) {
                var q = queue.remove();
                if (voxels.remove(q) != null)
                    for (var d : Direction.values()) {
                        var at = q.relative(d);
                        if (voxels.containsKey(at)) queue.add(at);
                    }
            }
            if (!voxels.isEmpty())
                problem(
                        "detached:" + k,
                        lab,
                        voxels.size() + " " + voxels.entrySet().stream().limit(2).toList());
            checked++;
            volume += plan.size();
        } catch (Exception e) {
            problem("exception:" + k, lab, e.toString());
        }
    }

    public static void verify(boolean complete) {
        for (var k : Kind.values())
            for (int tier = 1; tier <= 5; tier++) {
                var previous = new Building(1, k, new Point(0, 0, 0), tier & 3, tier);
                previous.timber = Timber.BIRCH;
                for (boolean v5 : new boolean[] {false, true}) {
                    if (k == Kind.FIELD || k.specialist() != null)
                        continue; // Introduced after the two legacy catalogues
                    if (!v5
                            && (k == Kind.BUILDER
                                    || k.ordinal() >= Kind.SCHOOL.ordinal() && !k.enemy()))
                        continue;
                    if (LegacyLayouts.original(previous, tier, 12, v5).isEmpty())
                        throw new AssertionError(k + " missing archive");
                }
            }
        for (var r : Region.values())
            for (var k : Kind.values())
                for (var form : HouseForm.values()) {
                    if (k != Kind.HOME && form != HouseForm.SQUARE) continue;
                    for (int tier = 1; tier <= 5; tier++)
                        for (int turn = 0; turn < (complete ? 4 : 1); turn++) {
                            check(k, r, form, tier, turn, false);
                            if (k == Kind.GATE) check(k, r, form, tier, turn, true);
                        }
                }
        for (var e : shapes.entrySet()) {
            int required = e.getKey().startsWith("HOME") ? 57 : 12;
            if (e.getValue().size() < required)
                problem("repeated-shape", e.getKey(), e.getValue().size());
        }
        var unique =
                profiles.entrySet().stream()
                        .filter(e -> e.getKey().startsWith("HOME"))
                        .map(
                                e ->
                                        e.getKey()
                                                + "="
                                                + e.getValue().size()
                                                + "/"
                                                + shapes.get(e.getKey()).size())
                        .toList();
        System.out.println(
                "REGIONAL checked "
                        + checked
                        + " homes "
                        + homes
                        + " blocks "
                        + volume
                        + " failures "
                        + errors);
        System.out.println("REGIONAL distinct homes " + unique);
        System.out.println(
                "REGIONAL shapes "
                        + shapes.entrySet().stream()
                                .filter(e -> e.getKey().endsWith("-1"))
                                .map(e -> e.getKey() + "=" + e.getValue().size())
                                .toList());
        if (!errors.isEmpty() || Region.values().length != 57 || homes != 855 * (complete ? 4 : 1))
            throw new AssertionError(errors);
    }

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        SettlementChecks.run();
        verify(args.length > 0);
    }
}
