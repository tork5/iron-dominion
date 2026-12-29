package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/**
 * Military and outdoor sites reserve their functional clearance even after a level-five upgrade.
 */
final class Fortifications extends PlanBuilder {
    Fortifications(Architecture.Design d) {
        super(d);
    }

    @Override
    void draw() {
        switch (kind) {
            case WALL, GATE -> curtain();
            case RADAR, TOWER -> lookout();
            case YARD -> training();
            case HELIPAD -> airfield();
            case CAMP -> encampment();
            case FORT -> citadel();
            default -> throw new IllegalArgumentException(kind.name());
        }
    }

    private void curtain() {
        int h = tier + 2;
        boolean gate = kind == Kind.GATE;
        for (int x = -2; x <= 2; x++) {
            boolean end = Math.abs(x) == 2;
            if (gate && !end) {
                if (design.shut()) pillar(x, 0, 2, 0, SPRUCE_PLANKS);
                pillar(x, 3, h, 0, x == 0 ? stone : beam);
            } else {
                pillar(x, 0, h, 0, end && tier < 3 ? beam : stone);
                if (!end && tier < 3) pillar(x, 1, h - 1, 0, SPRUCE_LOG);
                if (end) {
                    for (int s : BOTH) {
                        pillar(x, 0, h - 2, s, stone);
                        face(x, h - 1, s, stoneStep, s == 1 ? NORTH : SOUTH);
                    }
                } else if (tier >= 3) {
                    at(x, h - 2, 0, x == 0 ? feature() : IRON_BARS);
                }
            }
            if (tier >= 2 || gate) {
                for (int s : BOTH) {
                    top(x, h, s, cap);
                    if (end || tier > 2 && x == 0) at(x, h + 1, s, end ? stone : cap);
                }
            }
            if (end || x == 0) at(x, h + 1, 0, end ? feature() : cap);
        }
        if (!gate) for (int s : BOTH) light(2 * s, h + 2, 0);
        if (gate) {
            for (int s : BOTH) {
                pillar(s * 2, 0, 3, 1, beam);
                corbel(s, 3, 1, stoneStep, s > 0 ? EAST : WEST);
                if (tier >= 2) at(2 * s, h + 1, 0, stone);
                light(2 * s, h + 2, 0);
            }
            at(0, 3, 1, lintel);
            if (tier >= 3) at(0, h - 1, 1, cloth);
        }
        if (tier >= 4) {
            for (int s : BOTH) {
                for (int z : new int[] {-1, 1}) pillar(2 * s, h + 1, h + 2, z, beam);
            }
            for (int x = -2; x <= 2; x++) {
                for (int z = -1; z <= 1; z++) {
                    if (flat() || z == 0) at(x, h + 3, z, arid ? stone : SPRUCE_PLANKS);
                    else face(x, h + 3, z, SPRUCE_STAIRS, z == 1 ? NORTH : SOUTH);
                }
                if (tier == 5) at(x, h + 4, 0, x == 0 ? feature() : cap);
            }
        }
        windbreak(2, -1, tier >= 4 ? h + 3 : h + 1);
        if (style == Region.Style.NORTH || style == Region.Style.ALPINE) {
            for (int x : new int[] {-2, 2}) face(x, 0, 1, stoneStep, NORTH);
        }
    }

    private void lookout() {
        boolean radar = kind == Kind.RADAR;
        int deck = 4 + tier + (radar ? 0 : 1);
        box(-1, 0, -1, 1, 0, 1, stone);
        for (int s : BOTH) {
            for (int z : new int[] {-1, 1}) {
                pillar(s, 1, deck, z, beam);
                if (tier >= 2) {
                    pillar(s * 2, 0, 2, z, stone);
                    face(s * 2, 3, z, stoneStep, s > 0 ? WEST : EAST);
                }
            }
            for (int i = 1; i < deck; i++) {
                at(s, i, 0, i % 3 == 0 ? IRON_BARS : stone);
                at(0, i, -1, stone);
                if (i >= 3) at(0, i, 1, i % 3 == 0 ? lintel : stone);
            }
            if (tier >= 3) {
                for (int z = -2; z <= 2; z++) at(2 * s, deck - 2, z, SPRUCE_FENCE);
                for (int z : new int[] {-2, 2}) pillar(s * 2, deck - 3, deck - 1, z, beam);
            }
        }
        face(0, 0, 2, stoneStep, NORTH);
        entry(0, 1);
        box(-2, deck, -2, 2, deck, 2, arid ? stone : SPRUCE_PLANKS);
        ladder(0, 0, deck, SOUTH);
        for (int s : BOTH) {
            for (int i = -2; i <= 2; i++) {
                at(s * 2, deck + 1, i, arid ? cap : SPRUCE_FENCE);
                at(i, deck + 1, s * 2, arid ? cap : SPRUCE_FENCE);
            }
            for (int z : new int[] {-1, 1})
                corbel(s * 2, deck - 1, z, stoneStep, s > 0 ? WEST : EAST);
        }
        if (tier >= 2)
            for (int s : BOTH) {
                at(s, deck + 1, 2, beam);
                light(s, deck + 2, 2);
            }
        if (radar) {
            windbreak(2, -2, deck + 1);
            int center = deck + 5;
            pillar(0, deck + 1, -1 + center, -1, POLISHED_ANDESITE);
            for (int x = -2; x <= 2; x++)
                for (int j = -2; j <= 2; j++) {
                    if (x * x + j * j > 5) continue;
                    if (x * x + j * j == 4) at(x, center + j, -1, IRON_BLOCK);
                    int depth = x * x + j * j >= 4 ? 0 : -1;
                    at(x, center + j, depth, Math.abs(x) == 2 ? QUARTZ_PILLAR : SMOOTH_QUARTZ);
                }
            at(0, center, 0, IRON_BLOCK);
            at(0, center, 1, END_ROD.defaultBlockState().setValue(FACING, SOUTH));
            if (tier >= 4)
                for (int s : BOTH) {
                    pillar(s * 2, deck + 1, center, -1, IRON_BARS);
                    at(s * 2, center + 1, -1, SEA_LANTERN);
                }
            if (tier == 5) at(0, center + 3, 0, LANTERN);
        } else {
            for (int s : BOTH)
                for (int z : new int[] {-1, 1}) pillar(s, deck + 1, deck + 3, z, beam);
            roof(1, 1, deck + 4);
            at(0, deck + 4, 0, lintel);
            if (!starter) hanging(0, deck + 3, 0);
            else {
                at(-1, deck + 1, 0, SPRUCE_PLANKS);
                light(-1, deck + 2, 0);
            }
            if (tier >= 4) {
                for (int s : BOTH) {
                    at(s, deck + 3, 1, cloth);
                    at(s, deck + 3, 0, beam);
                    top(s * 2, deck + 3, 0, cap);
                }
            }
        }
    }

    private void training() {
        box(-4, 0, -4, 4, 0, 4, stone);
        box(
                -3,
                0,
                -3,
                3,
                0,
                3,
                tier <= 2
                        ? DIRT
                        : tier == 3 ? COARSE_DIRT : tier == 4 ? POLISHED_ANDESITE : SMOOTH_STONE);
        for (int s : BOTH) {
            for (int x = -4; x <= 4; x++) {
                at(4 * s, 1, x, SPRUCE_FENCE);
                if (s == -1 || Math.abs(x) > 1) at(x, 1, 4 * s, SPRUCE_FENCE);
            }
            for (int z : new int[] {-4, 4}) lampPost(4 * s, z, 4);
            pillar(s * 3, 1, 3, -2, beam);
            pillar(s * 3, 1, 3, -4, beam);
            at(2 * s, 1, -3, HAY_BLOCK);
            at(2 * s, 2, -3, TARGET);
            if (tier >= 2) {
                pillar(2 * s, 1, 2, 1, SPRUCE_FENCE);
                at(2 * s, 3, 1, CARVED_PUMPKIN);
                log(s * 3, 2, 1, SPRUCE_LOG, Direction.Axis.X);
                at(2 * s, 0, 1, stone);
                for (int i = 0; i < 3; i++) at(s * 3, 0, i, SPRUCE_PLANKS);
            }
            if (tier >= 3) {
                for (int z = -1; z <= 3; z++) {
                    at(4 * s, 1, z, stone);
                    at(4 * s, 2, z, IRON_BARS);
                }
            }
        }
        at(0, 1, -3, HAY_BLOCK);
        at(0, 2, -3, TARGET);
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= -2; z++) {
                if (flat()) at(x, 4, z, stone);
                else if (z == -3) {
                    at(x, 4, z, lintel);
                    at(x, 5, z, SPRUCE_SLAB);
                } else face(x, 4, z, SPRUCE_STAIRS, z == -4 ? SOUTH : NORTH);
            }
        windbreak(3, -4, 4);
        for (int x = -1; x <= 1; x++) face(x, 0, 4, stoneStep, NORTH);
        if (tier >= 4) {
            for (int x = -4; x <= 4; x++) {
                if (Math.abs(x) == 2) pillar(x, 1, 4, 4, beam);
                at(x, 4, 4, lintel);
                if (tier == 5) at(x, 5, 4, x % 2 == 0 ? feature() : cap);
            }
            hanging(0, 3, 4);
        }
        if (tier == 5) {
            for (int s : BOTH)
                for (int z = -2; z <= 4; z++) {
                    pillar(s * 4, 2, 3, z, IRON_BARS);
                    at(s * 4, 4, z, stone);
                    at(s * 4, 5, z, SPRUCE_FENCE);
                }
        }
    }

    private void airfield() {
        // All service equipment stays outside the 9x9 central rotor clearance.
        for (int x = -5; x <= 5; x++)
            for (int z = -5; z <= 5; z++) {
                double d = Math.hypot(x, z);
                Block pad = Math.abs(x) == 5 || Math.abs(z) == 5 ? stone : POLISHED_ANDESITE;
                if (d >= 3.65 && d < 4.6) pad = DYED_TERRACOTTA.yellow();
                if (Math.abs(x) == 1 && Math.abs(z) <= 2 || z == 0 && x == 0) pad = SMOOTH_QUARTZ;
                at(x, 0, z, pad);
            }
        for (int s : BOTH) {
            for (int j : BOTH) {
                at(5 * s, 0, 5 * j, SEA_LANTERN);
                if (tier >= 2) {
                    for (int i = 1; i <= 2; i++) {
                        at(5 * s, 0, (5 - i) * j, SMOOTH_STONE);
                        at((5 - i) * s, 0, 5 * j, SMOOTH_STONE);
                    }
                    at(5 * s, 1, 5 * j, IRON_BARS);
                }
                if (tier >= 3) {
                    pillar(5 * s, 1, 2, 5 * j, beam);
                    light(5 * s, 3, 5 * j);
                    for (int i = 1; i <= 2; i++) at(5 * s, 1, (5 - i) * j, IRON_BARS);
                }
            }
        }
        for (int i = -2; i <= 2; i++) face(i, 0, 5, stoneStep, NORTH);
        // Screen the maintenance area on the far edge. The centre remains free to fly over.
        if (tier < 4) windbreak(2, -5, 1);
        else windbreak(2, -5, 4);
        if (tier >= 4) {
            for (int x = -3; x <= 3; x++) {
                at(x, 0, -5, stone);
                at(x, 1, -5, x == 0 ? CRAFTING_TABLE : COPPER);
                if (Math.abs(x) == 3) pillar(x, 2, 3, -5, beam);
                at(x, 4, -5, arid ? stone : SPRUCE_SLAB);
            }
            depot(2, -5);
        }
        if (tier == 5) {
            for (int s : BOTH) {
                pillar(s * 5, 1, 5, -5, POLISHED_ANDESITE);
                light(s * 5, 6, -5);
                for (int z = -3; z <= 3; z++)
                    at(s * 5, 0, z, z % 2 == 0 ? SEA_LANTERN : IRON_BLOCK);
                for (int x = 1; x <= 4; x++) top(x * s, 4, -5, cap);
            }
        }
    }

    private void encampment() {
        // Two sleeping lean-tos look toward a common fire and a gap in the palisade.
        box(-4, 0, -4, 4, 0, 4, arid ? stone : COARSE_DIRT);
        for (int s : BOTH) {
            int lean = s * 3;
            for (int z = -3; z <= 1; z++) {
                pillar(4 * s, 1, 2, z, beam);
                at(lean, 3, z, WOOL.gray());
                at(4 * s, 3, z, arid ? cap : SPRUCE_SLAB);
                at(2 * s, 3, z, z == -3 || z == 1 ? cloth : WOOL.lightGray());
                if (!flat()) {
                    at(2 * s, 4, z, WOOL.gray());
                    at(lean, 4, z, SPRUCE_SLAB);
                }
                if (z == -3 || z == 1) pillar(2 * s, 1, 2, z, SPRUCE_FENCE);
            }
            bed(lean, 1, 0, NORTH, BED.red());
            if (tier >= 2) {
                for (int z = 2; z <= 4; z++) pillar(4 * s, 1, 2, z, beam);
                for (int x = 2; x <= 4; x++) pillar(x * s, 1, 2, 4, beam);
                at(3 * s, 1, 2, HAY_BLOCK);
            }
            if (tier >= 3) {
                pillar(s * 2, 1, 4, 4, beam);
                light(s * 2, 5, 4);
                at(s * 2, 1, 3, TARGET);
            }
            if (tier >= 4) {
                for (int z = -4; z <= -2; z++)
                    for (int x = 2; x <= 4; x++) at(s * x, 5, z, SPRUCE_PLANKS);
                for (int z : new int[] {-4, -2}) pillar(s * 4, 1, 6, z, beam);
                for (int x = 2; x <= 4; x++) at(x * s, 6, -4, SPRUCE_FENCE);
            }
        }
        at(0, 1, 1, CAMPFIRE);
        for (int x = -4; x <= 4; x++) {
            pillar(x, 1, 2, -4, beam);
            if (tier >= 2) at(x, 3, -4, x % 2 == 0 ? beam : SPRUCE_SLAB);
        }
        if (tier >= 3) {
            for (int x = -2; x <= 2; x++) at(x, 4, 4, stone);
            at(0, 3, 4, cloth);
        }
        if (tier == 5) {
            for (int s : BOTH) {
                for (int z : new int[] {-4, -2})
                    for (int x : new int[] {2, 4}) pillar(s * x, 5, 8, z, beam);
                for (int z = -4; z <= -2; z++)
                    for (int x = 2; x <= 4; x++) at(x * s, 9, z, arid ? stone : SPRUCE_SLAB);
            }
        }
        windbreak(2, -4, tier >= 2 ? 3 : 2);
        at(0, 1, -3, CRAFTING_TABLE);
    }

    private void citadel() {
        box(-5, 0, -5, 5, 0, 5, stone);
        int parapet = 3 + tier;
        for (int s : BOTH) {
            for (int i = -3; i <= 3; i++) {
                pillar(4 * s, 1, parapet - 1, i, stone);
                if (s == -1 || Math.abs(i) > 1) pillar(i, 1, parapet - 1, s * 4, stone);
                else pillar(i, 3, parapet - 1, 4, beam);
                at(4 * s, parapet, i, i % 2 == 0 ? feature() : cap);
                at(i, parapet, s * 4, i % 2 == 0 ? feature() : cap);
                if (tier >= 2) {
                    at(s * 3, parapet - 1, i, lintel);
                    at(i, parapet - 1, 3 * s, lintel);
                }
            }
            if (tier >= 3)
                for (int z = -2; z <= 2; z += 2) {
                    at(4 * s, 2, z, IRON_BARS);
                    pillar(s * 5, 1, 2, z, beam);
                    face(5 * s, 3, z, stoneStep, s > 0 ? WEST : EAST);
                }
            for (int j : BOTH) {
                int h = parapet + (j == -1 ? tier >= 4 ? 3 : 2 : 1);
                for (int x = 3; x <= 5; x++)
                    for (int z = 3; z <= 5; z++) {
                        if (x == 4 && z == 4) continue;
                        pillar(s * x, 1, h - 1, j * z, (x == 4 || z == 4) ? stone : beam);
                        if (z == 4 || x == 4) at(x * s, h - 2, z * j, IRON_BARS);
                        at(s * x, h, j * z, x % 2 == 1 && z % 2 == 1 ? feature() : cap);
                    }
                at(4 * s, h - 1, 4 * j, SEA_LANTERN);
                if (tier >= 4 && j == -1 || tier == 5) {
                    for (int x = 3; x <= 5; x++)
                        for (int z = 3; z <= 5; z++) {
                            at(s * x, h + 1, j * z, arid ? stone : DEEPSLATE_TILES);
                            if (x == 4 || z == 4)
                                at(s * x, h + 2, j * z, arid ? cap : DEEPSLATE_TILE_SLAB);
                        }
                }
            }
        }
        for (int s : BOTH) {
            at(s * 2, 2, 5, beam);
            light(s * 2, 3, 5);
        }
        for (int x = -1; x <= 1; x++) {
            face(x, 0, 5, stoneStep, NORTH);
            at(x, 3, 5, lintel);
        }
        at(0, 4, 5, cloth);
        windbreak(2, -4, tier == 5 ? parapet + 5 : parapet);
        at(0, 1, -2, CARTOGRAPHY_TABLE);
        at(-2, 1, -2, SMITHING_TABLE);
        at(2, 1, -2, CRAFTING_TABLE);
        if (tier >= 3) {
            for (int x = -2; x <= 2; x++)
                for (int z = -3; z <= -1; z++) at(x, 4, z, arid ? stone : SPRUCE_PLANKS);
            for (int x : new int[] {-2, 2}) pillar(x, 1, 3, -1, beam);
            hanging(0, 3, -2);
        }
        if (tier == 5) {
            for (int x = -2; x <= 2; x++) {
                pillar(x, parapet, 4 + parapet, -4, stone);
                at(x, parapet + 5, -4, x % 2 == 0 ? feature() : cap);
                if (x % 2 != 0) at(x, parapet + 3, -4, IRON_BARS);
            }
        }
    }
}
