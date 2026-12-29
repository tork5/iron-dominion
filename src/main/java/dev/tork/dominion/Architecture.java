package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** One source of truth for the server, the placement ghost and both bill-of-materials screens. */
public final class Architecture {
    public record Voxel(BlockPos offset, BlockState state) {}

    // Both the completed building and its outstanding order are saved by edition.
    // These names are persistent identifiers in world saves.
    public enum Edition { V08, V09, V10 }
    static final Edition CURRENT = Edition.V10;

    record Design(
            Kind kind,
            int tier,
            int turn,
            boolean shut,
            int color,
            Region region,
            HouseForm form,
            Edition edition) {
        boolean original() { return edition == Edition.V08; }
        boolean revised() { return edition == Edition.V10; }
    }

    private Architecture() {}

    // The full cartesian product of biomes, dyes, rotations and tiers is very large. Keep only the
    // active town, the open catalogue and recent ghost rotations in memory.
    private static final Map<Design, List<Voxel>> CACHE =
            Collections.synchronizedMap(
                    new LinkedHashMap<>(512, .75f, true) {
                        protected boolean removeEldestEntry(Map.Entry<Design, List<Voxel>> entry) {
                            return size() > 640;
                        }
                    });

    public static List<Voxel> plan(Kind kind, int tier, int turn, boolean shut, int color) {
        return plan(kind, tier, turn, shut, color, Region.PLAINS, HouseForm.SQUARE);
    }

    public static List<Voxel> plan(
            Kind kind, int tier, int turn, boolean shut, int color, Timber wood) {
        return plan(kind, tier, turn, shut, color, Region.of(wood), HouseForm.SQUARE);
    }

    public static List<Voxel> plan(
            Kind kind, int tier, int turn, boolean shut, int color, Region region, HouseForm form) {
        return plan(kind, tier, turn, shut, color, region, form, CURRENT);
    }

    static List<Voxel> plan(
            Kind kind,
            int tier,
            int turn,
            boolean shut,
            int color,
            Region region,
            HouseForm form,
            Edition edition) {
        if (tier < 1 || tier > 5)
            throw new IllegalArgumentException("Invalid level " + tier + " of " + kind);
        Design design =
                new Design(
                        kind,
                        tier,
                        turn & 3,
                        kind == Kind.GATE && shut,
                        kind.enemy() ? 9 : color & 15,
                        Objects.requireNonNull(region),
                        kind == Kind.HOME ? Objects.requireNonNull(form) : HouseForm.SQUARE,
                        Objects.requireNonNull(edition));
        var cached = CACHE.get(design);
        if (cached != null) return cached;
        List<Voxel> result;
        if (design.turn == 0) {
            PlanBuilder builder =
                    switch (kind) {
                        case HALL, HOME -> new Residences(design);
                        case FISHERY, SHEEPFOLD, COWSHED, PIGSTY, COOP, RABBITRY, ARCHER_TOWER ->
                                new Homesteads(design);
                        case WALL, GATE, TOWER, RADAR, CAMP, FORT, YARD, HELIPAD ->
                                new Fortifications(design);
                        case MILL,
                                MINE,
                                FARM,
                                FIELD,
                                GREENHOUSE,
                                SMITH,
                                POWER,
                                ARMORY,
                                REFINERY,
                                GARAGE,
                                MARKET ->
                                new Industry(design);
                        case BUILDER,
                                WORKSHOP,
                                LIBRARY,
                                SCHOOL,
                                CANTEEN,
                                LAB,
                                CLINIC,
                                BARRACKS,
                                STAFF,
                                STORE ->
                                new PublicBuildings(design);
                    };
            result = builder.bake();
        } else {
            Rotation transform = Rotation.values()[design.turn];
            result =
                    plan(kind, tier, 0, shut, color, region, form, edition).stream()
                            .map(
                                    v ->
                                            new Voxel(
                                                    v.offset.rotate(transform),
                                                    v.state.rotate(transform)))
                            .toList();
        }
        var previous = CACHE.putIfAbsent(design, result);
        return previous == null ? result : previous;
    }

    static boolean glass(BlockState s) {
        return s != null
                && (s.is(GLASS)
                        || s.is(GLASS_PANE)
                        || STAINED_GLASS.asList().contains(s.getBlock()));
    }
}
