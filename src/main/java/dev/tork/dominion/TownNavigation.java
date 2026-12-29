package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

final class TownNavigation extends GroundPathNavigation {
    TownNavigation(Citizen citizen, Level level) {
        super(citizen, level);
    }

    @Override
    protected PathFinder createPathFinder(int nodes) {
        nodeEvaluator = new RoadEvaluator();
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, nodes);
    }

    private static final class RoadEvaluator extends WalkNodeEvaluator {
        private PathNavigationRegion region;
        private Civic town;
        private Citizen resident;
        // A ladder shaft has no through route. Pathfinder shortcuts here cause endless climbing.
        private final Set<Long> shafts = new java.util.HashSet<>();
        private final Set<Node> priced = Collections.newSetFromMap(new IdentityHashMap<>());

        @Override
        public void prepare(PathNavigationRegion region, Mob mob) {
            super.prepare(region, mob);
            this.region = region;
            resident = (Citizen) mob;
            var colony = resident.roadColony();
            town = colony == null || !colony.civic.enabled ? null : colony.civic;
            if (town != null && !resident.hostile())
                for (var site : colony.plots) {
                    if (!TownTraffic.tower(site)
                            || TownTraffic.onTower(site, resident)
                            || resident.perch.assigned(resident, site)) continue;
                    shafts.add(site.origin.pos().asLong());
                    shafts.add(site.origin.local(site.turn, 0, 0, 1).pos().asLong());
                }
        }

        @Override
        public void done() {
            super.done();
            region = null;
            town = null;
            resident = null;
            priced.clear();
            shafts.clear();
        }

        @Override
        public PathType getPathType(
                net.minecraft.world.level.pathfinder.PathfindingContext context,
                int x,
                int y,
                int z) {
            var result = super.getPathType(context, x, y, z);
            if ((result == PathType.FENCE || result == PathType.BLOCKED)
                    && SiteFence.boundary(context.getBlockState(new BlockPos(x, y, z))))
                return PathType.WALKABLE;
            return result;
        }

        @Override
        public int getNeighbors(Node[] neighbors, Node origin) {
            int count = super.getNeighbors(neighbors, origin);
            if (town == null) return count;
            if (!shafts.isEmpty()) {
                int keep = 0;
                for (int i = 0; i < count; i++) {
                    var n = neighbors[i];
                    if (!shafts.contains(BlockPos.asLong(n.x, n.y - 1, n.z))
                            && !shafts.contains(BlockPos.asLong(n.x, n.y, n.z)))
                        neighbors[keep++] = n;
                }
                count = keep;
            }
            if (!resident.city.queue.isEmpty()) {
                // Starting inside must allow evacuation. Once outside, do not path through a site.
                var inside =
                        TownTraffic.restricted(
                                resident, resident.getBlockX(), resident.getBlockZ());
                int kept = 0;
                for (int i = 0; i < count; i++) {
                    var n = neighbors[i];
                    var block = TownTraffic.restricted(resident, n.x, n.z);
                    if (block != null && block != inside) continue;
                    // A diagonal shortcut can still clip the corner between two allowed cells.
                    if (inside == null
                            && n.x != origin.x
                            && n.z != origin.z
                            && (TownTraffic.restricted(resident, n.x, origin.z) != null
                                    || TownTraffic.restricted(resident, origin.x, n.z) != null))
                        continue;
                    neighbors[kept++] = n;
                }
                count = kept;
            }
            if (town.routes.isEmpty() && !town.wet) return count;
            for (int i = 0; i < count; i++) {
                var node = neighbors[i];
                if (node.type != PathType.WALKABLE || !priced.add(node)) continue;
                var floor = region.getBlockState(new BlockPos(node.x, node.y - 1, node.z));
                if (town.roadAt(node.x, node.z)
                        && (floor.is(Blocks.COBBLESTONE) || floor.is(Blocks.OAK_PLANKS))) continue;
                node.costMalus += .18f;
                if (town.wet
                        && (floor.is(Blocks.GRASS_BLOCK)
                                || floor.is(Blocks.DIRT)
                                || floor.is(Blocks.MUD)
                                || floor.is(Blocks.COARSE_DIRT)))
                    node.costMalus += town.storm ? .9f : .45f;
            }
            return count;
        }
    }
}
