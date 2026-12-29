package dev.tork.dominion;

import static net.minecraft.world.level.block.Blocks.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.Comparator;

/**
 * Plans only surface work on the reserved plot. Unsupported cliffs, structures, ore and fluids stop
 * an order.
 */
final class SiteWorks {
    private SiteWorks() {}

    static final int DEPTH = 6;

    static boolean raw(BlockState s) {
        return !s.hasBlockEntity()
                && s.getFluidState().isEmpty()
                && (s.is(BlockTags.DIRT)
                        || s.is(BlockTags.GRASS_BLOCKS)
                        || s.is(BlockTags.BASE_STONE_OVERWORLD)
                        || s.is(GRAVEL)
                        || s.is(SAND)
                        || s.is(RED_SAND)
                        || s.is(SNOW_BLOCK)
                        || s.is(MUD)
                        || s.is(CLAY)
                        || s.is(SANDSTONE)
                        || s.is(RED_SANDSTONE));
    }

    static boolean canopy(BlockState s) {
        return s.is(BlockTags.LEAVES)
                && s.getFluidState().isEmpty()
                && (!s.hasProperty(BlockStateProperties.PERSISTENT)
                        || !s.getValue(BlockStateProperties.PERSISTENT));
    }

    static boolean timber(BlockState s) {
        return s.is(BlockTags.LOGS) && !s.hasBlockEntity() && s.getFluidState().isEmpty();
    }

    static boolean naturalTree(Level w, BlockPos log) {
        var top = log;
        for (int i = 0; i < 24 && timber(w.getBlockState(top.above())); i++) top = top.above();
        int leaves = 0;
        for (int dy = 0; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) {
                    var p = top.offset(dx, dy, dz);
                    if (w.isLoaded(p) && canopy(w.getBlockState(p)) && ++leaves >= 3) return true;
                }
        return false;
    }

    static int height(Kind k) {
        // The tall gables of the northern regions include a ridge above the ordinary roof.
        return switch (k) {
            case WALL, GATE -> 14;
            case FARM, FIELD, MARKET, YARD, HELIPAD -> 12;
            case HALL, LAB, SCHOOL, STAFF, TOWER, RADAR, ARCHER_TOWER, HOME -> 20;
            default -> 19;
        };
    }

    static Construction.Survey survey(Level w, Point p, Kind k, int turn, Player actor) {
        var start = p.pos();
        int ceiling = height(k);
        if (!w.isInWorldBounds(start.above(ceiling)) || !w.isInWorldBounds(start.below(DEPTH + 1)))
            return error("За пределами высоты мира");
        var marks = w instanceof ServerLevel sw ? PlacedBlocks.get(sw) : null;
        int fill = 0;
        for (int x = -k.sizeX(turn); x <= k.sizeX(turn); x++)
            for (int z = -k.sizeZ(turn); z <= k.sizeZ(turn); z++) {
                var floor = start.offset(x, 0, z);
                if (!w.isLoaded(floor)) return error("Участок не загружен");
                if (w instanceof ServerLevel sw
                        && (!sw.getWorldBorder().isWithinBounds(floor)
                                || actor != null && !actor.mayInteract(sw, floor)))
                    return error("Нет прав на участок");
                int drop = 0;
                BlockPos under = floor.below();
                while (Construction.soft(w.getBlockState(under)) && drop <= DEPTH) {
                    under = under.below();
                    drop++;
                }
                if (drop > DEPTH) return error("Под площадкой обрыв глубже " + DEPTH + " блоков");
                fill += drop;
                var ground = w.getBlockState(under);
                if (ground.hasBlockEntity()
                        || !ground.getFluidState().isEmpty()
                        || !ground.isFaceSturdy(w, under, Direction.UP))
                    return error("Нужна твёрдая опора · " + new Point(under).coords());
                boolean tree = false;
                for (int y = 0; y <= ceiling; y++) {
                    var at = floor.above(y);
                    var state = w.getBlockState(at);
                    if (Construction.soft(state) || canopy(state)) continue;
                    if (marks != null && marks.marked(at))
                        return error("Постройка игрока · " + new Point(at).coords());
                    if (y < DEPTH && raw(state)) continue;
                    if (timber(state) && (tree || naturalTree(w, at))) {
                        tree = true;
                        continue;
                    }
                    return error("Защищённый блок · " + new Point(at).coords());
                }
            }
        return new Construction.Survey(p, "", fill);
    }

    private static Construction.Survey error(String text) {
        return new Construction.Survey(null, text);
    }

    static void measure(Level w, Building b) {
        b.cut.clear();
        b.fill.clear();
        b.cleared = 0;
        b.filled = 0;
        int ceiling = height(b.kind);
        for (int x = -b.rx(); x <= b.rx(); x++)
            for (int z = -b.rz(); z <= b.rz(); z++) {
                var base = b.origin.pos().offset(x, 0, z);
                for (int i = ceiling; i >= 0; i--) {
                    var at = base.above(i);
                    if (!w.getBlockState(at).isAir()) b.cut.add(new Point(at));
                }
                for (int i = 1; i <= DEPTH; i++) {
                    var at = base.below(i);
                    if (!Construction.soft(w.getBlockState(at))) break;
                    b.fill.add(new Point(at));
                }
            }
        b.cut.sort(Comparator.comparingInt(Point::y).reversed());
        b.fill.sort(Comparator.comparingInt(Point::y));
    }

    static boolean prepare(ServerLevel w, Building b) {
        var marks = PlacedBlocks.get(w);
        if (b.cleared < b.cut.size()) {
            var at = b.cut.get(b.cleared).pos();
            var state = w.getBlockState(at);
            if (!w.getWorldBorder().isWithinBounds(at)
                    || !w.isLoaded(at)
                    || marks.marked(at)
                    || !(Construction.soft(state)
                            || raw(state)
                            || canopy(state)
                            || timber(state))) {
                b.issue = "Работы остановлены · " + new Point(at).coords();
                return false;
            }
            if (!state.isAir()) {
                if (!w.setBlock(
                        at,
                        AIR.defaultBlockState(),
                        Block.UPDATE_CLIENTS
                                | Block.UPDATE_KNOWN_SHAPE
                                | Block.UPDATE_SUPPRESS_DROPS)) return false;
                w.addDestroyBlockEffect(at, state);
            }
            b.cleared++;

            b.issue = "Расчистка · " + b.cleared + " / " + b.cut.size();
            return false;
        }
        if (b.filled < b.fill.size()) {
            var at = b.fill.get(b.filled).pos();
            if (!w.isLoaded(at)
                    || !w.getWorldBorder().isWithinBounds(at)
                    || !Construction.soft(w.getBlockState(at))) {
                b.issue = "Насыпь заблокирована · " + new Point(at).coords();
                return false;
            }
            if (!w.setBlock(
                    at,
                    COBBLESTONE.defaultBlockState(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return false;
            b.filled++;

            b.issue = "Фундамент · " + b.filled + " / " + b.fill.size();
            return false;
        }
        b.prepared = true;
        return true;
    }
}
