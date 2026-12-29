package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Price the new design by changing what actually gets built. Saved 0.8 jobs keep their paid bill.
 */
final class EarlyMaterials {
    private EarlyMaterials() {}

    static void apply(PlanBuilder p) {
        if (p.design.original() || p.tier > 2 || p.kind.enemy() || p.kind == Kind.HALL) return;
        p.blocks.replaceAll((pos, state) -> affordable(p, pos, state));
    }

    private static BlockState affordable(PlanBuilder p, BlockPos pos, BlockState s) {
        Block b = s.getBlock();
        boolean first = p.tier == 1;
        Block next;
        if (b == PlanBuilder.COPPER || b == IRON_BLOCK || b == QUARTZ_PILLAR)
            next = p.kind == Kind.RADAR ? p.stone : p.beam;
        else if (b == PlanBuilder.COPPER_STEPS
                || b == POLISHED_ANDESITE_STAIRS
                || b == STONE_BRICK_STAIRS && first) next = p.stoneStep;
        else if (b == PlanBuilder.COPPER_LIP || b == POLISHED_ANDESITE_SLAB) next = p.cap;
        else if (b == SMOOTH_QUARTZ)
            next = p.kind == Kind.HELIPAD || p.kind == Kind.RADAR ? SMOOTH_STONE : p.lintel;
        else if (b == DYED_TERRACOTTA.yellow() && p.kind != Kind.HOME) next = p.lintel;
        else if (b == POLISHED_ANDESITE || b == DEEPSLATE_BRICKS)
            next = p.kind == Kind.HELIPAD ? STONE : p.stone;
        else if (b == SEA_LANTERN) next = JACK_O_LANTERN;
        else if (b == END_ROD && p.kind == Kind.RADAR)
            return WALL_TORCH.defaultBlockState().setValue(HORIZONTAL_FACING, Direction.SOUTH);
        else if (b == BOOKSHELF && p.kind != Kind.BUILDER && p.kind != Kind.HOME) {
            if (!first
                    && (p.kind == Kind.LIBRARY || p.kind == Kind.LAB)
                    && pos.getZ() == -2
                    && pos.getX() == -1
                    && pos.getY() == 1) return s;
            next = CHISELED_BOOKSHELF;
        } else if (b == LECTERN && (first || p.kind == Kind.LIBRARY || p.kind == Kind.STAFF))
            next = CRAFTING_TABLE;
        else if (b == ANVIL)
            next = first ? CRAFTING_TABLE : p.kind == Kind.ARMORY ? SMITHING_TABLE : STONECUTTER;
        else if (b == CAULDRON) next = COMPOSTER;
        else if (b == BLAST_FURNACE) next = FURNACE;
        else if (b == SMITHING_TABLE && (first || p.kind != Kind.SMITH)) next = CRAFTING_TABLE;
        else if (b == TARGET && first) next = p.beam;
        else if (b == HAY_BLOCK && first) next = p.lintel;
        else if ((b == MELON || b == PUMPKIN) && first) next = COMPOSTER;
        else if (b == IRON_BARS && first) next = SPRUCE_FENCE;
        else if (b == SMOKER && first) next = FURNACE;
        else if (b == LANTERN && first && !s.getValue(HANGING)) next = TORCH;
        else if (b == STAINED_GLASS.lightBlue()) next = GLASS;
        else return s;
        return next.withPropertiesOf(s);
    }
}
