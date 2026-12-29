package dev.tork.dominion;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Headless validation of the real Minecraft block states used by every blueprint. */
public final class StructureChecks {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var colors = new HashSet<net.minecraft.world.level.block.Block>();
        for (var shade : CityColor.values()) {
            if (!colors.add(shade.wool())) throw new AssertionError("duplicate city wool");
            for (int t = 0; t < 4; t++)
                for (int speed = 0; speed < 3; speed++) {
                    int flags = CityColor.encode(t, shade.ordinal(), speed);
                    if ((flags & 3) != t
                            || (flags >> 4 & 3) != speed
                            || CityColor.decode(flags) != shade.ordinal())
                        throw new AssertionError("invalid packing " + shade);
                }
        }
        if (colors.size() != 16) throw new AssertionError("palette size");
        int inspected = 0, blocks = 0, weak = 0;
        for (var kind : Kind.values())
            for (int color = 0; color < 16; color++)
                for (int turn = 0; turn < 4; turn++)
                    for (boolean shut :
                            kind == Kind.GATE
                                    ? new boolean[] {false, true}
                                    : new boolean[] {false}) {
                        Map<BlockPos, BlockState> previous = Map.of();
                        for (int tier = 1; tier <= 5; tier++) {
                            String label = kind + " level " + tier + " rotation " + turn;
                            var plan = Architecture.plan(kind, tier, turn, shut, color);
                            var bill = Materials.list(plan);
                            if (bill.isEmpty()
                                    || bill.containsKey("minecraft:air")
                                    || bill.values().stream().anyMatch(i -> i < 1))
                                throw new AssertionError(label + " materials");
                            var current = new HashMap<BlockPos, BlockState>();
                            var starts = new ArrayDeque<BlockPos>();
                            int height = -1;
                            for (var v : plan) {
                                var pos = v.offset();
                                if (Math.abs(pos.getX()) > kind.sizeX(turn)
                                        || Math.abs(pos.getZ()) > kind.sizeZ(turn)
                                        || pos.getY() < 0
                                        || pos.getY() < height
                                        || pos.getY() > 20
                                        || v.state().isAir())
                                    throw new AssertionError(label + " extent or ordering " + pos);
                                if (current.put(pos, v.state()) != null)
                                    throw new AssertionError(label + " duplicate " + pos);
                                var prior = previous.get(pos);
                                if (prior != null
                                        && prior.getBlock() == v.state().getBlock()
                                        && prior != v.state()) {
                                    var upgraded = Construction.reconcile(prior, v.state());
                                    if (upgraded != v.state())
                                        throw new AssertionError(label + " stale state " + pos);
                                }
                                height = pos.getY();
                                if (height == 0) starts.add(pos);
                            }
                            int beds = 0;
                            for (var entry : current.entrySet()) {
                                var state = entry.getValue();
                                if (state.getBlock()
                                        instanceof net.minecraft.world.level.block.BedBlock) {
                                    var mate = current.get(Materials.other(state, entry.getKey()));
                                    if (mate != Materials.partner(state)
                                            || !current.containsKey(entry.getKey().below()))
                                        throw new AssertionError(label + " bed halves " + entry);
                                    if (!Materials.secondary(state)) beds++;
                                }
                                if ((kind == Kind.HALL || kind == Kind.HOME)
                                        && Architecture.glass(state)) {
                                    var local =
                                            entry.getKey()
                                                    .rotate(
                                                            net.minecraft.world.level.block.Rotation
                                                                    .values()[(4 - turn) % 4]);
                                    int a = 4, b = kind == Kind.HOME ? 4 : 3;
                                    if (Math.abs(local.getX()) != a && Math.abs(local.getZ()) != b)
                                        continue;
                                    var axis =
                                            net.minecraft.world.level.block.Rotation.values()[turn]
                                                    .rotate(
                                                            Math.abs(local.getZ()) == b
                                                                    ? Direction.NORTH
                                                                    : Direction.EAST);
                                    for (var dir : new Direction[] {axis, axis.getOpposite()}) {
                                        var face = current.get(entry.getKey().relative(dir));
                                        if (face != null && face.canOcclude())
                                            throw new AssertionError(
                                                    label
                                                            + " blind window "
                                                            + entry.getKey()
                                                            + " "
                                                            + face);
                                    }
                                }
                            }
                            if (kind == Kind.HALL && beds != 6
                                    || kind == Kind.HOME && beds != 2 + tier * 2)
                                throw new AssertionError(label + " beds " + beds);
                            if (kind == Kind.HALL || kind == Kind.HOME) {
                                var bed = tier == 1 ? "white" : CityColor.at(color).dye.getName();
                                if (bill.getOrDefault("minecraft:" + bed + "_bed", 0) != beds)
                                    throw new AssertionError(label + " bill " + bill);
                            }
                            boolean indoors =
                                    switch (kind) {
                                        case FIELD, WALL, GATE, MARKET, HELIPAD, CAMP, FORT, YARD ->
                                                false;
                                        default -> true;
                                    };
                            if (indoors
                                    && current.values().stream()
                                            .noneMatch(
                                                    s ->
                                                            s.getBlock()
                                                                    instanceof
                                                                    net.minecraft.world.level.block
                                                                            .DoorBlock))
                                throw new AssertionError(label + " missing entrance");
                            for (var entry : current.entrySet())
                                if (entry.getValue().getBlock()
                                        instanceof net.minecraft.world.level.block.DoorBlock) {
                                    var half =
                                            net.minecraft.world.level.block.state.properties
                                                    .BlockStateProperties.DOUBLE_BLOCK_HALF;
                                    boolean bottom =
                                            entry.getValue().getValue(half)
                                                    == net.minecraft.world.level.block.state
                                                            .properties.DoubleBlockHalf.LOWER;
                                    var other =
                                            current.get(
                                                    bottom
                                                            ? entry.getKey().above()
                                                            : entry.getKey().below());
                                    if (other == null
                                            || other.getBlock() != entry.getValue().getBlock()
                                            || other.getValue(half)
                                                    == entry.getValue().getValue(half))
                                        throw new AssertionError(label + " door halves");
                                }
                            if (starts.isEmpty())
                                throw new AssertionError(label + " has no foundation");
                            var rest = new HashSet<>(current.keySet());
                            while (!starts.isEmpty()) {
                                var pos = starts.removeFirst();
                                if (rest.remove(pos))
                                    for (var side : Direction.values())
                                        starts.add(pos.relative(side));
                            }
                            if (!rest.isEmpty())
                                throw new AssertionError(
                                        label
                                                + " floating blocks "
                                                + rest.stream().limit(9).toList());
                            if (tier > 1 && !kind.enemy()) {
                                int changes = 0;
                                for (var p : current.keySet())
                                    if (previous.get(p) != current.get(p)) changes++;
                                for (var p : previous.keySet())
                                    if (!current.containsKey(p)) changes++;
                                if (changes < 12 && turn == 0 && color == 0 && !shut)
                                    System.out.println("Small delta " + label + " = " + changes);
                                if (changes < 12) weak++;
                            }
                            if (kind == Kind.GATE)
                                for (int dy = 0; dy < 3; dy++)
                                    for (int dx = -1; dx <= 1; dx++) {
                                        var p = new Point(0, 0, 0).local(turn, dx, dy, 0).pos();
                                        if (current.containsKey(p) != shut)
                                            throw new AssertionError(label + " blocked gate");
                                    }
                            inspected++;
                            blocks += plan.size();
                            previous = current;
                        }
                    }
        for (var style : Timber.values())
            for (var kind : Kind.values())
                for (int tier = 1; tier <= 5; tier++) {
                    var colored = Architecture.plan(kind, tier, 0, false, 3, style);
                    var need = Materials.list(colored);
                    if (need.isEmpty())
                        throw new AssertionError("style lost resources " + style + " " + kind);
                    if (style != Timber.CLASSIC && (kind == Kind.BUILDER || kind == Kind.HOME)) {
                        var door =
                                "minecraft:"
                                        + style.name().toLowerCase(java.util.Locale.ROOT)
                                        + "_door";
                        // At III a second door opens onto the recessed upstairs gallery.
                        int entrances=kind==Kind.HOME && tier>=3 ? 2 : 1;
                        if (need.getOrDefault(door, 0) != entrances)
                            throw new AssertionError(
                                    "door counted or styled incorrectly "
                                            + style
                                            + " "
                                            + kind
                                            + " "
                                            + need);
                    }
                }
        var wheat = net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState();
        var ripe =
                wheat.setValue(
                        net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_7,
                        7);
        if (Construction.reconcile(ripe, wheat) != ripe)
            throw new AssertionError("crop growth lost");
        System.out.println("Verified " + inspected + " variants, " + blocks + " inspected blocks");
        if (weak != 0) throw new AssertionError(weak + " insufficiently distinct levels");
    }
}
