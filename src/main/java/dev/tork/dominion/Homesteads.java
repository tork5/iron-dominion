package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.Direction;

/** Small holdings share a sheltered lane. The pens deliberately keep the original grass. */
final class Homesteads extends PlanBuilder {
    Homesteads(Architecture.Design design) {
        super(design);
    }

    @Override
    void draw() {
        if (kind == Kind.ARCHER_TOWER) {
            eyrie();
            return;
        }
        lodge();
        if (kind == Kind.FISHERY) landing();
        else {
            for (int side : BOTH) paddock(side);
            face(0, 0, 1, stoneStep, NORTH);
            if (tier >= 3) {
                for (int s : BOTH) pillar(s, 0, 3, 5, beam);
                box(-1, 3, 5, 1, 3, 5, lintel);
                at(0, 4, 5, feature());
                for (int s : BOTH) face(s, 4, 5, stoneStep, s < 0 ? EAST : WEST);
                if (tier >= 4) hanging(0, 2, 5);
            }
        }
    }

    private void lodge() {
        int width = tier < 3 ? 2 : 3;
        int eave = tier == 5 ? 5 : 4;
        box(-width, 0, -4, width, 0, 0, stone);
        box(-width + 1, 0, -3, width - 1, 0, -1, SPRUCE_PLANKS);
        for (int s : BOTH) {
            int x = s * width;
            box(x, 1, -4, x, eave - 1, 0, wall);
            box(-width, 1, 2 * s - 2, width, eave - 1, 2 * s - 2, wall);
        }
        for (int s : BOTH) {
            int x = s * width;
            for (int z : new int[] {-4, 0}) pillar(x, 1, eave - 1, z, beam);
            for (int z = -3; z <= -1; z++) log(x, eave - 1, z, beam, Direction.Axis.Z);
            window(x, 2, -2, s < 0 ? WEST : EAST);
            window(s * (width - 1), 2, 0, SOUTH);
            if (width > 2) window(s, 2, -4, NORTH);
        }
        for (int z : new int[] {-4, 0})
            for (int x = 1 - width; x < width; x++) log(x, eave - 1, z, beam, Direction.Axis.X);
        window(0, 2, -4, NORTH);
        entry(0, 0);
        if (kind.pasture()) bed(1 - width, 1, -2, NORTH, bedding());
        else {
            at(1 - width, 1, -3, tier == 1 ? FURNACE : SMOKER);
            stool(1 - width, 1, -1, SOUTH);
        }
        depot(width - 1, -1);
        at(width - 1, 1, -3, tier < 3 ? CRAFTING_TABLE : kind == Kind.COOP ? COMPOSTER : HAY_BLOCK);
        if (kind == Kind.COOP && tier >= 3) {
            at(width - 1, 3, -3, lintel);
            hanging(width - 1, 2, -3);
        } else light(width - 1, 2, -3);
        rearRoof(width, 2, eave, -2);
        if (tier >= 2) {
            for (int s : BOTH) {
                pillar(s * (width + 1), 0, 1, -1, stone);
                at(s * (width + 1), 2, -1, tier == 2 ? SPRUCE_SLAB : FLOWER_POT);
            }
        }
        if (tier >= 4) {
            for (int s : BOTH) {
                at(s, 3, 0, cloth);
                corbel(s * width, 3, 1, stoneStep, NORTH);
            }
            flue(-width, -3, 1, eave + 2);
        }
        if (tier == 5) {
            for (int x = -2; x <= 2; x++) if (x != 0) face(x, 3, -4, SPRUCE_TRAPDOOR, NORTH);
            at(0, 3, 0, feature());
            hanging(0, 3, -2);
            at(0, 4, -2, beam);
        }
    }

    private void paddock(int s) {
        for (int i = 1; i <= 5; i++) {
            for (int z : new int[] {1, 5}) at(s * i, 0, z, SPRUCE_FENCE);
            for (int x : new int[] {1, 5}) at(s * x, 0, i, SPRUCE_FENCE);
        }
        face(s * 3, 0, 5, SPRUCE_FENCE_GATE, SOUTH);
        // Keep the entire front and middle rows clear for the animals and the keeper.
        for (int x : new int[] {1, 5}) {
            pillar(x * s, 0, 2, 1, beam);
            if (tier >= 2) pillar(x * s, 0, 2, 3, beam);
        }
        at(s * 5, 0, 5, beam);
        at(s * 5, 1, 5, SPRUCE_FENCE);
        light(s * 5, 2, 5);

        int span = tier < 2 ? 2 : tier < 5 ? 3 : 4;
        canopy(s, span);
        switch (kind) {
            case SHEEPFOLD -> {
                at(s * 2, 2, 1, tier == 1 ? SPRUCE_SLAB : WOOL.white());
                at(s * 4, 2, 1, tier == 1 ? SPRUCE_SLAB : cloth);
                if (tier >= 2) at(s * 5, 1, 2, HAY_BLOCK);
                if (tier >= 4) at(s * 3, 2, 1, WOOL.lightGray());
            }
            case COWSHED -> {
                for (int x = 2; x <= 4; x++) {
                    at(s * x, 0, 1, SPRUCE_PLANKS);
                    face(s * x, 1, 1, SPRUCE_STAIRS, NORTH);
                }
                at(s * 3, 1, 1, SPRUCE_FENCE);
                if (tier >= 2) {
                    for (int x : new int[] {2, 4}) at(s * x, 1, 1, HAY_BLOCK);
                    if (tier >= 3) hanging(s * 3, 2, 2);
                }
            }
            case PIGSTY -> {
                for (int x = 2; x <= 4; x++) at(s * x, 0, 1, tier == 1 ? stone : PACKED_MUD);
                for (int x = 2; x <= 4; x++) at(s * x, 1, 1, SPRUCE_FENCE);
                at(s * 5, 0, 3, SPRUCE_PLANKS);
                at(s * 5, 1, 3, SPRUCE_FENCE);
                if (tier >= 3) at(s * 4, 1, 1, HAY_BLOCK);
            }
            case COOP -> {
                for (int x = 2; x <= 4; x++) {
                    at(s * x, 0, 1, SPRUCE_PLANKS);
                    at(s * x, 1, 1, x == 3 ? SPRUCE_FENCE : tier <= 1 ? SPRUCE_PLANKS : HAY_BLOCK);
                }
                face(s * 3, 2, 1, SPRUCE_TRAPDOOR, SOUTH);
                if (tier >= 2) for (int z = 2; z <= 4; z++) at(s * 5, 1, z, SPRUCE_FENCE);
                if (tier >= 3 && tier < 5)
                    for (int x = 1; x <= 5; x++) at(s * x, 3, 4, SPRUCE_TRAPDOOR);
            }
            case RABBITRY -> {
                for (int x = 2; x <= 4; x++) {
                    at(s * x, 0, 1, SPRUCE_PLANKS);
                    at(s * x, 1, 1, x == 3 ? SPRUCE_FENCE : SPRUCE_PLANKS);
                }
                for (int x : new int[] {2, 4}) face(x * s, 2, 1, SPRUCE_TRAPDOOR, SOUTH);
                for (int z = 2; z <= 4; z++) at(5 * s, 1, z, SPRUCE_FENCE);
                if (tier >= 2) for (int z = 2; z <= 4; z++) at(5 * s, 2, z, SPRUCE_SLAB);
            }
            default -> throw new IllegalStateException(kind.name());
        }
        if (tier >= 4) {
            for (int z : new int[] {1, 3}) at(5 * s, 3, z, feature());
            if (tier == 5 && kind != Kind.PIGSTY) hanging(s * 3, 2, 3);
        }
    }

    // Each trade owns a recognisable roofline even in a row of otherwise similar smallholds.
    // The full 3 × 3 exercise area in each pen stays clear at animal height.
    private void canopy(int s, int span) {
        int end = kind == Kind.PIGSTY || kind == Kind.RABBITRY ? Math.max(2, span - 1) : span;
        for (int z = 1; z <= end; z++) {
            for (int x = 1; x <= 5; x++) at(s * x, 3, z, lintel);
            switch (kind) {
                case SHEEPFOLD -> {
                    if (z == end) {
                        for (int x = 1; x <= 5; x++) {
                            if ((x == 2 || x == 4) && tier >= 2) at(s * x, 3, z, WOOL.white());
                            else if (x == 3) at(s * x, 3, z, tier == 1 ? WOOL.white() : cloth);
                            else if (!arid) face(s * x, 3, z, SPRUCE_STAIRS, NORTH);
                        }
                    } else if (z == 1)
                        for (int x = 1; x <= 5; x++) at(s * x, 4, z, arid ? cap : SPRUCE_SLAB);
                    if (z == 1 && tier >= 3) {
                        for (int x : new int[] {1, 5}) at(s * x, 4, z, beam);
                        for (int x : new int[] {2, 3, 4})
                            at(s * x, 4, z, x == 3 ? WOOL.white() : cloth);
                    }
                }
                case COWSHED -> {
                    // Two broad haylofts over the feeding aisles.
                    for (int i : BOTH) {
                        if (!arid) {
                            face(
                                    s * (3 + 2 * i),
                                    3,
                                    z,
                                    tier < 3 ? SPRUCE_STAIRS : stoneStep,
                                    s * i < 0 ? EAST : WEST);
                            face(
                                    s * (3 + i),
                                    4,
                                    z,
                                    tier < 3 ? SPRUCE_STAIRS : stoneStep,
                                    s * i < 0 ? EAST : WEST);
                        } else at(s * (3 + i), 4, z, z == end ? cap : lintel);
                    }
                    at(s * 3, 4, z, tier >= 2 && z == end ? HAY_BLOCK : beam);
                    if (!arid) at(s * 3, 5, z, tier < 3 ? SPRUCE_SLAB : cap);
                    if (tier >= 3 && z == end) for (int i : BOTH) at(s * (3 + i), 3, z, beam);
                }
                case PIGSTY -> {
                    for (int x = 1; x <= 5; x++) {
                        if (z == 1) {
                            at(s * x, 3, z, tier == 1 ? stone : PACKED_MUD);
                            if (x == 1 || x == 5) at(s * x, 4, z, cap);
                            else if (tier >= 3) at(s * x, 4, z, BRICK_SLAB);
                        } else face(s * x, 3, z, tier >= 3 ? BRICK_STAIRS : stoneStep, NORTH);
                    }
                    if (tier >= 2 && z == end)
                        for (int x : new int[] {1, 5}) at(s * x, 3, z + 1, cap);
                }
                case COOP -> {
                    // Small raised hen houses. Their shuttered openings face the gates.
                    int mid = s * 4;
                    if (z > end - 1 && tier < 3)
                        for (int x = 1; x < 3; x++) at(s * x, 3, z, SPRUCE_SLAB);
                    else if (z > 1) for (int x = 1; x <= 2; x++) at(s * x, 3, z, SPRUCE_TRAPDOOR);
                    at(mid, 4, z, z == end ? SPRUCE_FENCE : tier >= 2 ? HAY_BLOCK : lintel);
                    if (!arid) {
                        face(mid - 1, 4, z, SPRUCE_STAIRS, EAST);
                        face(mid + 1, 4, z, SPRUCE_STAIRS, WEST);
                    }
                    at(mid, 5, z, arid ? cap : tier >= 3 ? BRICK_SLAB : SPRUCE_SLAB);
                    if (z == end && z < 5) face(mid, 4, z + 1, SPRUCE_TRAPDOOR, SOUTH);
                }
                case RABBITRY -> {
                    // Twin cubbies. Slatted warm roof and plant boxes above the outer rail.
                    for (int x = 1; x <= 5; x++) {
                        if (x % 2 == 1) at(s * x, 4, z, beam);
                        else if (z == end) face(s * x, 4, z, SPRUCE_TRAPDOOR, SOUTH);
                        else at(s * x, 4, z, lintel);
                        at(s * x, 5, z, arid ? cap : SPRUCE_SLAB);
                    }
                    if (z == end && tier >= 3) {
                        at(s * 3, 5, z, lintel);
                        at(s * 3, 6, z, POTTED_DANDELION);
                    }
                }
                default -> throw new IllegalStateException(kind.name());
            }
        }
        if (kind == Kind.RABBITRY && tier >= 2)
            for (int x : new int[] {2, 4}) at(s * x, 3, end + 1, SPRUCE_SLAB);
    }

    private void landing() {
        for (int x = -3; x <= 3; x++)
            for (int z = 1; z <= 3; z++) at(x, 0, z, Math.abs(x) == 3 ? beam : SPRUCE_PLANKS);
        for (int x = -1; x <= 1; x++) face(x, 0, 4, SPRUCE_STAIRS, NORTH);
        for (int s : BOTH) {
            for (int z = 1; z <= 3; z++) at(3 * s, 1, z, SPRUCE_FENCE);
            at(3 * s, 1, 3, beam);
            at(2 * s, 1, 3, SPRUCE_FENCE);
            light(3 * s, 2, 3);
            pillar(3 * s, 1, 3, 1, beam);
        }
        // Boathouse racks, a drying screen and a small covered landing.
        for (int x = 1; x <= 3; x++) at(-x, 3, 1, lintel);
        pillar(-1, 1, 2, 1, SPRUCE_FENCE);
        for (int x = 1; x <= 2; x++) face(-x, 1, 2, SPRUCE_TRAPDOOR, NORTH);
        face(2, 1, 2, SPRUCE_STAIRS, EAST);
        if (tier >= 2) {
            for (int x = -2; x <= 2; x++) at(x, 3, 1, lintel);
            for (int x = 1; x <= 3; x++) at(x, 3, 2, arid ? cap : SPRUCE_SLAB);
            at(2, 1, 1, CRAFTING_TABLE);
            if (tier >= 3) {
                for (int s : BOTH) {
                    pillar(3 * s, 2, 3, 3, beam);
                    hanging(2 * s, 2, 2);
                    for (int x = 1; x <= 3; x++) {
                        at(x * s, 3, 2, lintel);
                        at(x * s, 3, 3, x == 2 ? cloth : WOOL.white());
                    }
                }
                at(0, 3, 2, lintel);
                at(0, 3, 3, cloth);
            }
            if (tier >= 4) {
                for (int x : new int[] {-4, 4}) {
                    pillar(x, 0, 3, 3, beam);
                    light(x, 4, 3);
                }
                if (tier == 5)
                    for (int x = -3; x <= 3; x++) at(x, 4, 3, Math.abs(x) == 3 ? stone : cap);
            }
        }
    }

    private void eyrie() {
        int deck = 5 + tier;
        box(-1, 0, -1, 1, 0, 1, stone);
        for (int s : BOTH) {
            for (int z : new int[] {-1, 1}) pillar(s, 1, deck, z, beam);
            for (int i = 1; i < deck; i++) {
                at(s, i, 0, i % 3 == 0 ? SPRUCE_FENCE : stone);
                if (i >= 3) at(0, i, 1, i % 3 == 0 ? lintel : stone);
            }
            if (tier >= 2) {
                for (int z : new int[] {-1, 1}) {
                    pillar(2 * s, 0, 2, z, stone);
                    face(2 * s, 3, z, stoneStep, s > 0 ? WEST : EAST);
                    corbel(2 * s, deck - 1, z, stoneStep, s > 0 ? WEST : EAST);
                }
            }
        }
        entry(0, 1);
        face(0, 0, 2, stoneStep, NORTH);
        box(-2, deck, -2, 2, deck, 2, arid ? stone : SPRUCE_PLANKS);
        ladder(0, 0, deck, SOUTH);
        for (int s : BOTH) {
            for (int z : new int[] {-2, 2}) pillar(s * 2, deck + 1, deck + 3, z, beam);
            for (int i = -1; i <= 1; i++) {
                at(2 * s, deck + 1, i, cap);
                at(i, deck + 1, 2 * s, cap);
                at(2 * s, deck + 3, i, lintel);
                at(i, deck + 3, 2 * s, lintel);
            }
            if (tier >= 3) {
                for (int z : new int[] {-2, 2}) {
                    at(2 * s, deck - 1, z, feature());
                    corbel(2 * s, deck - 1, z - Integer.signum(z), stoneStep, s > 0 ? WEST : EAST);
                }
                at(2 * s, deck, 0, cloth);
            }
            if (tier >= 4)
                for (int i = -2; i <= 2; i++) {
                    at(3 * s, deck, i, cap);
                    at(i, deck, 3 * s, cap);
                }
            if (tier == 5) {
                for (int z : new int[] {-2, 2}) at(s * 3, deck + 1, z, feature());
                hanging(s * 2, deck + 2, -s);
            }
        }
        roof(2, 2, deck + 4);
        for (int i = -2; i <= 2; i++) log(i, deck + 4, 0, lintel, Direction.Axis.X);
        if (tier > 1) hanging(0, deck + 3, 0);
        else {
            at(-1, deck + 1, -1, lintel);
            light(-1, deck + 2, -1);
        }
    }
}
