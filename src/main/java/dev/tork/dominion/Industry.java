package dev.tork.dominion;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.*;

import java.util.*;

/** Food, trade and manufacturing. Machinery is placed around the worker and delivery routes. */
final class Industry extends PlanBuilder {
    Industry(Architecture.Design d) {
        super(d);
    }

    @Override
    void draw() {
        switch (kind) {
            case FARM -> farmstead();
            case FIELD -> farm();
            case GREENHOUSE -> glasshouse();
            case MARKET -> bazaar();
            case MILL, MINE, SMITH, REFINERY -> yard();
            case POWER, ARMORY, GARAGE -> factory();
            default -> throw new IllegalArgumentException(kind.name());
        }
    }

    /** The path through the kitchen garden stays clear from the street to the door. */
    private void farmstead() {
        box(-4, 0, -4, 4, 0, 4, stone);
        box(-2, 0, -3, 2, 0, -1, SPRUCE_PLANKS);
        for (int s : BOTH) {
            int x = s * 3;
            box(x, 1, -4, x, 3, 0, wall);
            box(-3, 1, s * 2 - 2, 3, 3, s * 2 - 2, wall);
        }
        for (int s : BOTH) {
            int x = s * 3;
            for (int z : new int[] {-4, 0}) pillar(x, 1, 3, z, beam);
            for (int z = -3; z <= -1; z++) log(x, 3, z, beam, Direction.Axis.Z);
            window(x, 2, -2, s < 0 ? WEST : EAST);
            window(s * 2, 2, 0, SOUTH);
            window(s, 2, -4, NORTH);
            for (int i = -2; i <= 2; i++) log(i, 3, s * 2 - 2, beam, Direction.Axis.X);
        }
        entry(0, 0);
        bed(-2, 1, -2, NORTH, bedding());
        at(2, 1, -3, CRAFTING_TABLE);
        table(2, 1, -2);
        stool(2, 1, -1, SOUTH);
        at(-2, 1, -1, tier == 1 ? SPRUCE_PLANKS : HAY_BLOCK);
        light(-2, 2, -1);
        rearRoof(3, 2, 4, -2);
        for (int z = 1; z <= 3; z++) {
            at(0, 0, z, z == 2 ? WATER : SPRUCE_PLANKS);
            if (z == 2) at(0, 1, z, SPRUCE_SLAB);
            for (int s : BOTH)
                for (int i = 1; i <= 3; i++) {
                    int x = s * i;
                    at(x, 0, z, FARMLAND.defaultBlockState().setValue(MOISTURE, 7));
                    at(
                            x,
                            1,
                            z,
                            (tier >= 2 && x > 0 ? CARROTS : WHEAT)
                                    .defaultBlockState()
                                    .setValue(
                                            AGE_7,
                                            Math.min(7, 3 + tier + Math.floorMod(x + z, 4))));
                }
        }
        face(0, 0, 4, stoneStep, NORTH);
        depot(1, 4);
        at(-1, 1, 4, COMPOSTER);
        for (int s : BOTH) {
            for (int i = 1; i <= 4; i++) {
                at(s * 4, 1, i, SPRUCE_FENCE);
                if (i >= 2) at(s * i, 1, 4, SPRUCE_FENCE);
            }
            lampPost(s * 4, 4, 3);
            if (tier >= 2) {
                at(s * 4, 1, -3, HAY_BLOCK);
                at(s * 4, 1, -1, HAY_BLOCK);
                pillar(s * 4, 1, 3, 0, beam);
                at(s * 4, 3, 1, lintel);
                hanging(s * 4, 2, 1);
            }
            if (tier >= 3) {
                pillar(s * 4, 1, 3, 3, beam);
                for (int z = 0; z <= 3; z++) log(s * 4, 4, z, beam, Direction.Axis.Z);
                for (int z = 2; z <= 3; z++) top(s * 3, 4, z, flat() ? cap : SPRUCE_SLAB);
            }
            if (tier >= 4) {
                for (int i = 1; i < 4; i++) log(s * i, 4, 3, beam, Direction.Axis.X);
                hanging(s * 2, 3, 3);
                at(s * 3, 5, 3, feature());
            }
        }
        if (tier >= 4) at(0, 4, 3, cloth);
        if (tier == 5) {
            for (int x = -4; x <= 4; x++) {
                at(x, 5, 3, Math.abs(x) % 2 == 0 ? COPPER_LIP : cloth);
                face(x, 4, 4, COPPER_STEPS, NORTH);
            }
            hanging(0, 3, 3);
        }
    }

    private void farm() {
        box(-4, 0, -4, 4, 0, 4, arid ? stone : SPRUCE_LOG);
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                if (x == 0) {
                    at(x, 0, z, z == 0 ? WATER : SPRUCE_PLANKS);
                    if (z == 0) at(x, 1, z, SPRUCE_SLAB);
                } else {
                    at(x, 0, z, FARMLAND.defaultBlockState().setValue(MOISTURE, 7));
                    at(
                            x,
                            1,
                            z,
                            (tier >= 2 && x > 0 ? CARROTS : WHEAT)
                                    .defaultBlockState()
                                    .setValue(
                                            AGE_7,
                                            Math.min(7, 3 + tier + Math.floorMod(x + z, 4))));
                }
            }
        for (int i = -4; i <= 4; i++)
            for (int s : BOTH) {
                at(s * 4, 1, i, SPRUCE_FENCE);
                at(i, 1, s * 4, SPRUCE_FENCE);
            }
        face(0, 0, 4, stoneStep, NORTH);
        at(
                0,
                1,
                4,
                SPRUCE_FENCE_GATE
                        .defaultBlockState()
                        .setValue(HORIZONTAL_FACING, NORTH)
                        .setValue(OPEN, true));
        depot(1, 4);
        at(-1, 1, 4, COMPOSTER);
        for (int s : BOTH) {
            lampPost(4 * s, 4, 3);
            lampPost(4 * s, -1, 2);
            lampPost(2 * s, -4, 2);
            int y =
                    flat()
                            ? 3
                            : style == Region.Style.TROPICS || style == Region.Style.MARSH ? 5 : 4;
            pillar(s * 4, 1, y, -4, beam);
            if (tier >= 2) {
                pillar(s * 4, 1, y, -2, beam);
                at(s * 4, 2, -3, HAY_BLOCK);
                top(s * 4, y, -3, arid ? cap : SPRUCE_SLAB);
            }
            if (tier >= 3) {
                pillar(s * 4, 1, 4, 1, beam);
                pillar(s * 4, 1, 4, 3, beam);
                for (int z = -2; z <= 3; z++) log(s * 4, 4, z, beam, Direction.Axis.Z);
                for (int z = -1; z <= 3; z += 2) top(s * 3, 4, z, arid ? cap : SPRUCE_SLAB);
            }
        }
        int eave =
                flat() ? 3 : style == Region.Style.TROPICS || style == Region.Style.MARSH ? 5 : 4;
        for (int x = -4; x <= 4; x++) {
            log(x, eave, -4, beam, Direction.Axis.X);
            if (tier >= 2) {
                top(x, eave, -3, arid ? cap : SPRUCE_SLAB);
                if (!flat()) face(x, eave, -2, SPRUCE_STAIRS, NORTH);
                else at(x, eave, -2, cap);
            }
        }
        windbreak(2, -4, eave);
        if (tier >= 4) {
            for (int z = -3; z <= 3; z += 2) {
                for (int x = -4; x <= 4; x++) top(x, 4, z, arid ? cap : SPRUCE_SLAB);
                at(0, 4, z, beam);
                hanging(0, 3, z);
            }
        }
        if (tier == 5) {
            for (int x : new int[] {-4, -3}) {
                for (int z = -4; z <= -3; z++) {
                    pillar(x, 4, 6, z, beam);
                    at(x, 7, z, COPPER);
                }
            }
            // Small windpump with four staggered vanes.
            pillar(-3, 6, 9, -3, stone);
            at(-3, 8, -2, feature());
            for (int s : BOTH) {
                at(-3 + s, 8, -2, SPRUCE_FENCE);
                at(-3 + s, 8 + s, -2, WOOL.white());
                at(-3, 8 + s, -2, beam);
                at(-3, 8 + 2 * s, -2, WOOL.white());
            }
        }
    }

    private void glasshouse() {
        // Replace the opaque roof surface with panes of full glass between load-bearing ribs.
        shell(3, 3, 1, 0, false);
        roof(3, 3, 4);
        if(tailored)for(int x=-2;x<=2;x++)log(x,4,0,beam,Direction.Axis.X);
        for (var e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            int x = p.getX(), y = p.getY(), z = p.getZ();
            if (y >= 4 && Math.abs(z) < 3 && Math.abs(x) < 3 && z != 0) {
                if (tier >= 3 && y == 4 && !flat()) continue;
                e.setValue(
                        (tier >= 4 && Math.abs(z) == 2 ? STAINED_GLASS.lightBlue() : GLASS)
                                .defaultBlockState());
            } else if (y > 0
                    && y < 4
                    && (Math.abs(x) == 3 && Math.abs(z) < 3 && z != 0
                            || Math.abs(z) == 3 && Math.abs(x) == 2))
                e.setValue(
                        (tier == 5 && y == 2 ? STAINED_GLASS.lime() : GLASS).defaultBlockState());
        }
        for (int s : BOTH) {
            for (int z = -2; z <= 2; z++) {
                at(2 * s, 0, z, FARMLAND.defaultBlockState().setValue(MOISTURE, 7));
                at(2 * s, 1, z, (s == 1 ? WHEAT : CARROTS).defaultBlockState().setValue(AGE_7, 3));
                if (tier >= 2) {
                    at(4 * s, 0, z, stone);
                    bush(4 * s, 1, z, z == 0);
                }
            }
            if (tier >= 3) {
                for (int z = -3; z <= 3; z++) {
                    if (Math.abs(z) == 3) pillar(s * 4, 1, 3, z, beam);
                    if (z % 2 == 0) at(s * 4, 3, z, GLASS);
                    else at(s * 4, 3, z, SPRUCE_PLANKS);
                }
            }
            if (tier >= 4) {
                for (int z : new int[] {-3, 3}) {
                    pillar(s * 4, 0, 4, z, COPPER);
                    light(s * 4, 5, z);
                }
            }
        }
        at(0, 0, -2, WATER);
        at(0, 1, -2, SPRUCE_SLAB);
        depot(-1, 2);
        at(1, 1, 2, COMPOSTER);
        // Keep both crop rows above the light threshold under a snowy or opaque roof.
        for (int s : BOTH) {
            at(s, 1, 0, SPRUCE_PLANKS);
            light(s, 2, 0);
        }
        if (tier >= 2) {
            at(0, 4, 0, lintel);
            hanging(0, 3, 0);
        }
        if (tier == 5) {
            for (int z = -3; z <= 3; z++) {
                int high = Roof.peak(this, 3, 3, 4, 0, z) + 1;
                pillar(0, 4, high - 1, z, STAINED_GLASS.lightBlue());
                at(0, high, z, z % 2 == 0 ? COPPER : SEA_LANTERN);
                at(0, high + 1, z, COPPER_LIP);
            }
        }
    }

    private void bazaar() {
        int h = tier >= 4 ? 5 : 4;
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                if (Math.abs(x) < 3 || Math.abs(z) < 3)
                    at(x, 0, z, Math.abs(x) == 3 || Math.abs(z) == 3 ? stone : SPRUCE_PLANKS);
                if (Math.abs(x) == 2 && Math.abs(z) == 2) pillar(x, 1, h, z, beam);
                int side = 3 - Math.abs(x), end = 3 - Math.abs(z);
                int rise =
                        switch (style) {
                            case DESERT -> 0;
                            case MESA -> x < 0 && end > 0 ? 1 : 0;
                            case SAVANNA -> side > 0 && end > 0 ? 1 : 0;
                            case MEADOW -> Math.max(0, end - 1);
                            case FOREST -> side;
                            case GARDEN ->
                                    (side == 0 && end == 0 ? 1 : 0)
                                            + Math.max(0, Math.min(side, end) - 1);
                            case NORTH -> Math.max(0, 2 * end - 2);
                            case ALPINE -> Math.min(side, end);
                            case COAST -> cold() ? end : (z < 0 ? 1 : 0);
                            case MARSH -> Math.max(0, side - 1);
                            case TROPICS ->
                                    (side > 0 && end > 0 ? 1 : 0)
                                            + Math.max(0, Math.min(side, end) - 1);
                            case CAVES -> Math.min(2, side);
                        };
                if (rise > 0) {
                    int layers = style == Region.Style.NORTH ? 2 : 1;
                    pillar(
                            x,
                            h + Math.max(0, rise - layers),
                            h + rise - 1,
                            z,
                            flat() ? stone : SPRUCE_PLANKS);
                }
                Block canvas = x % 2 == 0 ? WOOL.white() : cloth;
                if (!design.original()
                        && tier <= 2
                        && !(Math.abs(z) == 3 && Math.abs(x) < tier + 1)) {
                    if (x % 2 == 0) at(x, h + rise, z, lintel);
                    else at(x, h + rise, z, arid ? cap : SPRUCE_SLAB);
                } else at(x, h + rise, z, canvas);
                if (Math.abs(z) == 3 && x % 2 == 0)
                    top(x, h + Math.max(0, rise - 1) - 1, z, arid ? cap : SPRUCE_SLAB);
            }
        for (int s : BOTH) {
            for (int z = -2; z <= 2; z++) log(s * 2, h - 1, z, beam, Direction.Axis.Z);
            at(s, 1, 1, SPRUCE_PLANKS);
            at(s, 2, 1, s < 0 ? PUMPKIN : MELON);
            at(s * 2, 1, 1, stone);
            light(s * 2, 2, 1);
            if (tier >= 2) {
                for (int z = -2; z <= 1; z++) {
                    at(3 * s, 1, z, z == -2 ? HAY_BLOCK : SPRUCE_PLANKS);
                    if (z == 0) at(s * 3, 2, z, s < 0 ? PUMPKIN : MELON);
                }
            }
            if (tier >= 3) {
                pillar(3 * s, 1, 3, 2, SPRUCE_FENCE);
                log(s * 3, 4, 2, beam, Direction.Axis.Z);
                at(s * 3, 1, -2, HAY_BLOCK);
                at(s * 3, 2, -2, HAY_BLOCK);
                at(s * 3, 3, -2, SPRUCE_SLAB);
            }
            if (tier >= 4) {
                for (int x = -2; x <= 2; x++) at(x, h - 1, s * 2, beam);
                hanging(s, h - 2, -2);
                at(s * 2, 1, 2, stone);
            }
        }
        depot(-1, -1);
        at(0, 1, 1, CARTOGRAPHY_TABLE);
        if (tier == 5) {
            int peak = h + (flat() ? 1 : 3);
            for (int x = -2; x <= 2; x++) {
                pillar(x, h, peak, 0, beam);
                at(x, peak + 1, 0, x % 2 == 0 ? COPPER : COPPER_LIP);
            }
            at(0, peak + 2, 0, LANTERN);
        }
        for (int x = -1; x <= 1; x++) face(x, 0, 3, stoneStep, NORTH);
    }

    private void yard() {
        int h = tier >= 4 ? 8 : 4;
        shell(2, 2, h / 4, 0, false);
        roof(2, 2, h);
        frontage(2, 2, h, 0, false);
        depot(1, 1);
        if (tier >= 2) {
            for (int zz = -2; zz <= 1; zz++) {
                at(-3, 0, zz, stone);
                if (zz == -2 || zz == 1) pillar(-3, 1, 3, zz, beam);
                else top(-3, 3, zz, arid ? cap : SPRUCE_SLAB);
            }
        }
        if (tier >= 3) {
            for (int s : BOTH) {
                for (int x = -2; x <= 2; x++) {
                    if (x != 0) at(x, 0, s * 3, stone);
                    if (Math.abs(x) == 2) pillar(x, 1, 3, s * 3, beam);
                    if (s < 0) at(x, 3, -3, arid ? stone : SPRUCE_PLANKS);
                }
                at(s * 2, 3, 3, feature());
            }
        }
        if (tier >= 4) {
            ladder(0, -1, 4, SOUTH);
            for (int s : BOTH) {
                at(s, 5, 1, s < 0 ? BOOKSHELF : SPRUCE_PLANKS);
                light(s, 6, 1);
            }
        }
        if (tier == 5) {
            for (int s : BOTH) {
                for (int z = -2; z <= 2; z++) {
                    at(s * 3, 4, z, stone);
                    at(s * 3, 5, z, SPRUCE_FENCE);
                    if (Math.abs(z) == 2) {
                        pillar(s * 3, 0, 3, z, beam);
                        at(s * 3, 5, z, stone);
                        light(s * 3, 6, z);
                    }
                }
            }
        }
        switch (kind) {
            case MILL -> lumber(h);
            case MINE -> headframe(h);
            case SMITH -> forge(h);
            case REFINERY -> refinery(h);
            default -> throw new AssertionError();
        }
    }

    private void lumber(int h) {
        at(-1, 1, -1, tier == 1 ? CRAFTING_TABLE : STONECUTTER);
        at(1, 1, -1, SPRUCE_PLANKS);
        light(1, 2, -1);
        for (int i = -2; i <= 2; i++) {
            at(3, 0, i, stone);
            log(3, 1, i, SPRUCE_LOG, Direction.Axis.X);
            if (Math.abs(i) < 2 && tier >= 2) log(3, 2, i, STRIPPED_SPRUCE_LOG, Direction.Axis.X);
            if (tier >= 3) top(3, 3, i, SPRUCE_SLAB);
        }
        if (tier >= 2) at(-1, 1, 1, CRAFTING_TABLE);
        if (tier >= 3) {
            int height = Roof.peak(this, 2, 2, h, 0, 0) + 1;
            pillar(0, h, height, 0, beam);
            for (int x = -1; x <= 1; x++) log(x, height, 0, beam, Direction.Axis.X);
            for (int x : new int[] {-1, 1}) {
                pillar(x, h, height - 1, 0, SPRUCE_PLANKS);
                at(x, height + 1, 0, SPRUCE_SLAB);
            }
            light(0, height + 1, 0);
        }
    }

    private void headframe(int h) {
        if (design.original()) at(-1, 1, 1, COMPOSTER);
        else {
            // The first three headroom cells are intentionally left clear over the stairwell.
            clear(0, 0, 0);
            clear(1, 0, 0);
            clear(1, 0, -1);
            at(-1, 1, 1, SPRUCE_FENCE);
            light(-1, 2, 1);
            at(-1, 1, 0, SPRUCE_FENCE);
            if (tier < 4) at(0, 1, -1, SPRUCE_FENCE);
        }
        at(-1, 1, -1, CRAFTING_TABLE);
        light(-1, 2, -1);
        int height = h + (tier >= 3 ? 4 : 2);
        for (int s : BOTH) {
            pillar(2 * s, 0, height, 2, beam);
            if (tier > 1) pillar(2 * s, height - 1, height, 3, beam);
        }
        for (int x = -2; x <= 2; x++) {
            log(x, height, 2, beam, Direction.Axis.X);
            if (tier >= 2) log(x, height, 3, beam, Direction.Axis.X);
        }
        if (tier >= 2) {
            pillar(0, height - 2, height - 1, 3, IRON_CHAIN);
            hanging(0, height - 3, 3);
            at(3, 0, 0, stone);
            at(3, 1, 0, CAULDRON);
        }
        if (tier >= 3) {
            for (int z = -2; z <= 2; z++) at(3, 0, z, stone);
            for (int z = 1; z <= 2; z++) at(3, 1, z, RAIL);
            for (int x = -2; x <= 2; x++) top(x, height + 1, 3, cap);
        }
        if (tier == 5) {
            for (int s : BOTH) {
                at(s * 2, height + 1, 2, COPPER);
                light(2 * s, height + 2, 2);
            }
        }
    }

    private void forge(int h) {
        at(-1, 1, 1, tier == 1 ? CRAFTING_TABLE : SMITHING_TABLE);
        light(-1, 2, 1);
        at(1, 1, -1, ANVIL);
        face(-1, 1, -1, tier >= 3 ? BLAST_FURNACE : FURNACE, SOUTH);
        flue(-1, -2, 1, Roof.peak(this, 2, 2, h, -1, -2) + 1);
        at(3, 0, 1, stone);
        at(3, 1, 1, CAULDRON);
        if (tier >= 2) {
            face(-3, 1, -1, FURNACE, WEST);
            face(-3, 1, 0, FURNACE, WEST);
            at(-3, 2, -1, BRICKS);
            at(-3, 2, 0, BRICKS);
        }
        if (tier >= 3) {
            flue(-3, -1, 2, h + 1);
            at(3, 0, 0, stone);
            at(3, 1, 0, SMITHING_TABLE);
        }
    }

    private void refinery(int h) {
        face(-1, 1, -1, BLAST_FURNACE, SOUTH);
        at(1, 1, -1, CAULDRON);
        for (int s : BOTH) {
            int height = h + 2 + (s > 0 ? tier : 0);
            pillar(3 * s, 0, height, -2, IRON_BARS);
            for (int y = 0; y < height; y += 2) at(s * 3, y, -2, y % 4 == 0 ? COPPER : feature());
            at(3 * s, height, -2, COPPER);
            light(3 * s, height + 1, -2);
            for (int z = -1; z <= 1; z++) at(3 * s, 0, z, stone);
            if (tier >= 2) for (int z = -1; z <= 0; z++) pillar(3 * s, 1, 2, z, COPPER);
            if (tier >= 3) for (int z = -2; z <= 1; z++) at(3 * s, 3, z, IRON_BARS);
        }
        if (tier >= 4) for (int x = -3; x <= 3; x++) at(x, h + 2, -2, COPPER);
    }

    private void firstFactory() {
        boolean garage = kind == Kind.GARAGE;
        int a = garage ? 3 : 2;
        shell(a, a, 1, garage ? -2 : 0, false);
        roof(a, a, 4);
        if (garage) {
            for (int x = -1; x <= 1; x++) {
                face(x, 0, 4, stoneStep, NORTH);
                for (int y = 1; y <= 3; y++) {
                    clear(x, y, 3);
                    clear(x, y, 4);
                }
            }
            entry(-2, 3);
            face(-2, 0, 4, stoneStep, NORTH);
            for (int s : BOTH) {
                pillar(s < 0 ? -3 : 2, 1, 3, 2, beam);
                at(s * 2, 1, -2, s < 0 ? CRAFTING_TABLE : FURNACE);
                at(s * 2, 2, -2, TORCH);
                for (int zz = -1; zz <= 0; zz++) top(s * 2, 1, zz, cap);
                for (int zz = -2; zz <= 2; zz++) at(s, 0, zz, stone);
            }
            for (int x = -3; x <= 2; x++) log(x, 4, 2, beam, Direction.Axis.X);
            depot(2, 1);
        } else {
            frontage(2, 2, 4, 0, false);
            depot(1, 1);
            at(-1, 1, 1, CRAFTING_TABLE);
            at(-1, 2, 1, TORCH);
            face(1, 1, -1, FURNACE, SOUTH);
            flue(1, -2, 1, Roof.peak(this, 2, 2, 4, 1, -2) + 1);
            if (kind == Kind.POWER) {
                face(-1, 1, -1, FURNACE, SOUTH);
                at(0, 1, -1, stone);
                pillar(-3, 0, 3, -1, stone);
                at(-3, 4, -1, TORCH);
            } else {
                at(-1, 1, -1, CRAFTING_TABLE);
                for (int s : BOTH) {
                    at(s * 3, 0, 0, stone);
                    at(s * 3, 1, 0, beam);
                    at(s * 3, 2, 0, SPRUCE_FENCE);
                    top(s * 3, 3, 0, SPRUCE_SLAB);
                }
            }
        }
    }

    private void factory() {
        if (tier == 1 && !design.original()) {
            firstFactory();
            return;
        }
        int a = kind.r - 1;
        int height = tier >= 4 ? 8 : 4;
        boolean garage = kind == Kind.GARAGE;
        shell(a, a, height / 4, 0, false);
        roof(a, a, height);
        // Keep the passage for equipment and the separate personnel door clear.
        if (garage) {
            for (int x = -1; x <= 1; x++) {
                face(x, 0, a + 1, POLISHED_ANDESITE_STAIRS, NORTH);
                for (int y = 1; y <= 3; y++) {
                    clear(x, y, a);
                    clear(x, y, a + 1);
                }
            }
            for (int y = 1; y <= 2; y++) clear(-3, y, 5);
            entry(-3, 4);
        }
        for (int x = -a + 1; x < a; x++)
            for (int z = -a + 1; z < a; z++) {
                at(x, 0, z, Math.abs(x) == 2 ? DYED_TERRACOTTA.yellow() : POLISHED_ANDESITE);
                if (height == 8 && Math.abs(x) < a - 1 && z > 1 - a && z < a - 1) clear(x, 4, z);
            }
        for (int s : BOTH) {
            for (int z = -a; z <= a; z++)
                if ((z & 1) == 0) {
                    pillar(s * a, 1, height - 1, z, DEEPSLATE_BRICKS);
                    if (tier >= 2) {
                        pillar(s * (a + 1), 0, 2, z, POLISHED_ANDESITE);
                        face(s * (a + 1), 3, z, stoneStep, s > 0 ? WEST : EAST);
                    }
                }
            for (int x = -a; x <= a; x++)
                at(x, 4, s * a, x % 2 == 0 ? DEEPSLATE_BRICKS : POLISHED_ANDESITE);
            if (tier >= 3) {
                for (int z = -a; z <= a; z++) {
                    at(s * (a + 1), 4, z, stone);
                    if (z % 2 == 0) at(s * (a + 1), 5, z, IRON_BARS);
                }
            }
            if (tier >= 4) {
                for (int z = -a; z <= a; z++) at(s * (a + 1), 5, z, IRON_BARS);
                at(s * (a + 1), 6, 0, LANTERN);
            }
            if (tier == 5) {
                for (int z = -a; z <= a; z++) {
                    if (Math.abs(z) == a) pillar(s * (a + 1), 5, 7, z, QUARTZ_PILLAR);
                    at(s * (a + 1), 8, z, COPPER_LIP);
                }
            }
        }
        if (!garage) entry(0, a);
        else {
            // Door at -3. Reserve the entire step in front of it even after installing the canopy.
            face(-3, 0, 5, POLISHED_ANDESITE_STAIRS, NORTH);
        }
        if (height > 4) ladder(0, 1 - a, 4, SOUTH);
        depot(a - 1, a - 1);
        at(1 - a, 1, 1 - a, CRAFTING_TABLE);
        switch (kind) {
            case POWER -> {
                for (int s : BOTH) {
                    face(s * 2, 1, -1, BLAST_FURNACE, SOUTH);
                    flue(s * 2, -3, 1, height + 2 + (s > 0 ? 1 : 0));
                    pillar(2 * s, 1, 2, 1, COPPER);
                    at(2 * s, 3, 1, SEA_LANTERN);
                    if (tier >= 3) {
                        for (int x = 1; x <= 2; x++) at(s * x, 3, 0, IRON_BARS);
                        at(s, 2, 0, IRON_BARS);
                    }
                }
            }
            case ARMORY -> {
                for (int x = -2; x <= 2; x++) log(x, 4, 0, beam, Direction.Axis.X);
                hanging(0, 3, 0);
                for (int s : BOTH) {
                    for (int z = -1; z <= 1; z++) at(s * 2, 1, z, z == 0 ? ANVIL : SMITHING_TABLE);
                    for (int x = 1; x <= 2; x++) at(x * s, 2, -2, IRON_BARS);
                    if (tier >= 2) at(2 * s, 2, 0, LANTERN);
                }
                flue(1, -3, 1, height + 3);
                face(1, 1, -2, BLAST_FURNACE, SOUTH);
            }
            case GARAGE -> {
                for (int s : BOTH) {
                    for (int z = -2; z <= 2; z++) {
                        at(s * 2, 1, z, z == 2 ? SMITHING_TABLE : POLISHED_ANDESITE_SLAB);
                        at(s * 2, 4, z, IRON_BLOCK);
                    }
                    pillar(s * 2, 2, 3, -2, IRON_BARS);
                }
                for (int x = -2; x <= 2; x++) at(x, 4, 0, DYED_TERRACOTTA.yellow());
                hanging(0, 3, 0);
                if (tier >= 3)
                    for (int z = -2; z <= 2; z++) at(3, 1, z, z % 2 == 0 ? PISTON : SMOOTH_STONE);
            }
            default -> throw new AssertionError();
        }
    }
}
