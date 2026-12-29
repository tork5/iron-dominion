package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class SiteFence {
    static Block register() {
        var key = ResourceKey.create(Registries.BLOCK, Dominion.id("site_fence"));
        return Registry.register(
                BuiltInRegistries.BLOCK,
                key,
                new FenceBlock(
                        BlockBehaviour.Properties.of()
                                .setId(key)
                                .strength(.3f)
                                .noCollision()
                                .noOcclusion()
                                .noLootTable()) {
                    @Override
                    protected VoxelShape getCollisionShape(
                            BlockState state,
                            BlockGetter level,
                            BlockPos pos,
                            CollisionContext ctx) {
                        return Shapes.empty();
                    }

                    @Override
                    protected boolean isPathfindable(BlockState state, PathComputationType type) {
                        return true;
                    }
                });
    }

    static Block registerGate() {
        var key = ResourceKey.create(Registries.BLOCK, Dominion.id("site_gate"));
        return Registry.register(
                BuiltInRegistries.BLOCK,
                key,
                new FenceGateBlock(
                        WoodType.OAK,
                        BlockBehaviour.Properties.of()
                                .setId(key)
                                .strength(.3f)
                                .noCollision()
                                .noOcclusion()
                                .noLootTable()) {
                    @Override
                    protected VoxelShape getCollisionShape(
                            BlockState state,
                            BlockGetter level,
                            BlockPos pos,
                            CollisionContext ctx) {
                        return Shapes.empty();
                    }

                    @Override
                    protected boolean isPathfindable(BlockState state, PathComputationType type) {
                        return true;
                    }
                });
    }

    private SiteFence() {}

    // A lap starts at the entrance. Only the installed panels have to be persisted.
    private static java.util.ArrayDeque<Point> outline(Building b) {
        var line = new java.util.ArrayList<Point>();
        int rx = b.rx() + 1, rz = b.rz() + 1;
        for (int x = -rx; x < rx; x++) line.add(b.origin.plus(x, 0, -rz));
        for (int z = -rz; z < rz; z++) line.add(b.origin.plus(rx, 0, z));
        for (int x = rx; x > -rx; x--) line.add(b.origin.plus(x, 0, rz));
        for (int z = rz; z > -rz; z--) line.add(b.origin.plus(-rx, 0, z));
        java.util.Collections.rotate(line, -line.indexOf(b.door()));
        return new java.util.ArrayDeque<>(line);
    }

    /** One visual boundary at order time, including sites waiting for supplies. No paid actions. */
    static void mark(ServerLevel w, Colony c, Building b) {
        if (!c.civic.enabled || !b.pending() || !Construction.loaded(w, b)) return;
        SiteBoard.inspect(w, c, b);
        if (b.fenceChecked) return;
        // An older save can have a partly installed perimeter or a closed gate.
        var entrance = b.door();
        for (var it = b.fence.iterator(); it.hasNext(); ) {
            var point = it.next();
            if (!w.isLoaded(point.pos())) continue;
            var state = w.getBlockState(point.pos());
            if (!boundary(state)) {
                it.remove();
                continue;
            }
            if (point.distance(entrance) <= 1 && state.is(Dominion.SITE_FENCE)) {
                w.setBlock(
                        point.pos(),
                        Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                it.remove();
            } else if (state.is(Dominion.SITE_GATE) && !state.getValue(BlockStateProperties.OPEN))
                w.setBlock(
                        point.pos(),
                        state.setValue(BlockStateProperties.OPEN, true),
                        Block.UPDATE_ALL);
        }
        while (surround(w, c, b) != null) {
            /* bounded by the maximum rectangular perimeter */
        }
        b.fenceChecked = true;
    }

    static boolean boundary(BlockState state) {
        return state.is(Dominion.SITE_GATE) || state.is(Dominion.SITE_FENCE);
    }

    private static BlockPos surround(ServerLevel w, Colony c, Building b) {
        if (!c.civic.enabled || b.enclosed) return null;
        if (b.enclosure == null) b.enclosure = outline(b);
        while (!b.enclosure.isEmpty()) {
            Point point = b.enclosure.removeFirst();
            int x = point.x(), z = point.z();
            if (!point.equals(b.door()) && point.distance(b.door()) <= 1) continue;
            if (b.fence.stream().anyMatch(old -> old.x() == x && old.z() == z)) continue;
            if (c.plots.stream().anyMatch(plot -> plot != b && plot.contains(x, z))) continue;
            if (c.civic.roadAt(x, z)
                    || !w.isLoaded(point.pos())
                    || !w.getWorldBorder().isWithinBounds(point.pos())) continue;
            Point surface = Construction.surface(w, x, z);
            if (surface == null || Math.abs(surface.y() - point.y()) > 2) continue;
            var at = surface.pos();
            if (!w.getBlockState(at).isAir() || !w.getBlockState(at.below()).isSolidRender())
                continue;
            var state =
                    point.equals(b.door())
                            ? Dominion.SITE_GATE
                                    .defaultBlockState()
                                    .setValue(
                                            BlockStateProperties.HORIZONTAL_FACING,
                                            Direction.from2DDataValue(b.turn))
                                    .setValue(BlockStateProperties.OPEN, true)
                            : Dominion.SITE_FENCE.defaultBlockState();
            state = Block.updateFromNeighbourShapes(state, w, at);
            if (w.setBlock(at, state, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                b.fence.add(surface);
                return at;
            }
        }
        b.enclosed = true;
        b.enclosure = null;
        return null;
    }

    static void remove(ServerLevel w, Colony c, Building b) {
        SiteBoard.remove(w, c, b);
        c.civic.fenceCleanup.addAll(b.fence);
        b.fence.clear();
        cleanup(w, c);
    }

    static void cleanup(ServerLevel w, Colony c) {
        c.civic.fenceCleanup.removeIf(
                point -> {
                    var at = point.pos();
                    if (!w.isLoaded(at)) return false;
                    if (w.getBlockState(at).is(Dominion.SITE_BOARD)
                            || w.getBlockState(at).is(Dominion.SITE_FENCE)
                            || w.getBlockState(at).is(Dominion.SITE_GATE))
                        w.setBlock(
                                at,
                                Blocks.AIR.defaultBlockState(),
                                Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                    return true;
                });
    }
}
