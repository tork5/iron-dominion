package dev.tork.dominion;

import static dev.tork.dominion.Architecture.Voxel;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_7;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.*;

/** Reserves the maximum footprint at order time. Player orders carry a measured terrain plan. */
public final class Construction {
    private Construction() {}

    private static final int PLACING =
            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int AIR_FLAGS = PLACING | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    public record Survey(Point origin, String reason, int fill) {
        public Survey(Point origin, String reason) {
            this(origin, reason, 0);
        }

        public boolean ok() {
            return reason.isEmpty();
        }
    }

    public static final int MANUAL_RANGE = 48;

    public static boolean inPlacementRange(Player actor, BlockPos at, int distance) {
        return actor.distanceToSqr(at.getX() + .5, at.getY() + .5, at.getZ() + .5)
                        <= distance * (double) distance
                && actor.level().isInWorldBounds(at)
                && actor.level().isLoaded(at);
    }

    public static Point aim(Player p) {
        return aim(p, 16);
    }

    public static Point aim(Player p, int distance) {
        var hit = p.pick(distance, 1, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK)
            return null;
        var pos = block.getBlockPos();
        return new Point(soft(p.level().getBlockState(pos)) ? pos : pos.above());
    }

    public static boolean soft(BlockState s) {
        return s.isAir()
                || (s.getFluidState().isEmpty()
                        && !s.hasBlockEntity()
                        && (s.is(SHORT_GRASS)
                                || s.is(TALL_GRASS)
                                || s.is(FERN)
                                || s.is(LARGE_FERN)
                                || s.is(SNOW)
                                || s.is(BlockTags.SMALL_FLOWERS)
                                || s.is(BUSH)
                                || s.is(SHORT_DRY_GRASS)
                                || s.is(TALL_DRY_GRASS)
                                || s.is(DEAD_BUSH)
                                || s.is(PINK_PETALS)
                                || s.is(WILDFLOWERS)
                                || s.is(LEAF_LITTER)));
    }

    private static boolean ground(BlockState s) {
        return s.getFluidState().isEmpty()
                && !s.hasBlockEntity()
                && (s.is(BlockTags.DIRT)
                        || s.is(BlockTags.GRASS_BLOCKS)
                        || s.is(PODZOL)
                        || s.is(MYCELIUM)
                        || s.is(BlockTags.BASE_STONE_OVERWORLD)
                        || s.is(SAND)
                        || s.is(GRAVEL)
                        || s.is(RED_SAND)
                        || s.is(SNOW_BLOCK)
                        || s.is(DIRT_PATH)
                        || s.is(MUD)
                        || s.is(COBBLESTONE)
                        || s.is(STONE_BRICKS)
                        || s.is(TERRACOTTA)
                        || s.is(SANDSTONE)
                        || s.is(CLAY)
                        || s.is(ANDESITE)
                        || s.is(GRANITE)
                        || s.is(DIORITE));
    }

    private static Survey error(String msg) {
        return new Survey(null, msg);
    }

    public static Survey survey(Level w, Point p, Kind k, int turn, Player actor) {
        if (p == null) return error("Наведи прицел на землю в пределах 16 блоков");
        if (!k.enemy()) return SiteWorks.survey(w, p, k, turn, actor);
        int a = k.sizeX(turn), b = k.sizeZ(turn);
        int highest = Integer.MIN_VALUE, lowest = Integer.MAX_VALUE;
        for (int dx = -a; dx <= a; dx++)
            for (int dz = -b; dz <= b; dz++) {
                BlockPos at = p.pos().offset(dx, 2, dz);
                if (!w.isInWorldBounds(at) || !w.isLoaded(at)) return error("Участок не загружен");
                if (w instanceof ServerLevel sw
                        && (!sw.getWorldBorder().isWithinBounds(at)
                                || (actor != null && !actor.mayInteract(sw, at))))
                    return error("Нет прав на строительство в этой зоне");
                while (at.getY() >= p.y() - 4 && soft(w.getBlockState(at))) at = at.below();
                BlockState s = w.getBlockState(at);
                if (at.getY() < p.y() - 4 || !ground(s))
                    return error(
                            "Освободи участок "
                                    + k.size()
                                    + " · "
                                    + at.getX()
                                    + " "
                                    + at.getY()
                                    + " "
                                    + at.getZ());
                int y = at.getY() + 1;
                highest = Math.max(highest, y);
                lowest = Math.min(lowest, y);
                if (highest - lowest > 2)
                    return error("Перепад больше двух блоков. Выровняй участок");
            }
        if (Math.abs(p.y() - highest) > 2) return error("Выбери участок на поверхности");
        int ceiling = SiteWorks.height(k);
        Point out = new Point(p.x(), highest, p.z());
        if (!w.isInWorldBounds(out.pos().above(ceiling))) return error("Не хватает высоты");
        for (int dx = -a; dx <= a; dx++)
            for (int dz = -b; dz <= b; dz++) {
                var base = out.pos().offset(dx, 0, dz);
                for (int y = 0; y <= ceiling; y++) {
                    var test = base.above(y);
                    if (!soft(w.getBlockState(test)))
                        return error(
                                "Мешает блок · "
                                        + test.getX()
                                        + " "
                                        + test.getY()
                                        + " "
                                        + test.getZ());
                }
            }
        return new Survey(out, "");
    }

    public static boolean loaded(ServerLevel w, Building b) {
        for (int x : new int[] {-b.rx(), b.rx()})
            for (int z : new int[] {-b.rz(), b.rz()})
                if (!w.isLoaded(b.origin.pos().offset(x, 0, z))) return false;
        return true;
    }

    private static AABB footprint(Building b) {
        Point q = b.origin;
        return new AABB(
                q.x() - b.rx(),
                q.y() - 2,
                q.z() - b.rz(),
                q.x() + b.rx() + 1,
                q.y() + 21,
                q.z() + b.rz() + 1);
    }

    static String obstructions(ServerLevel w, Building b, Colony owner) {
        var area = footprint(b);
        for (var e :
                w.getEntities(
                        (net.minecraft.world.entity.Entity) null,
                        area,
                        v ->
                                !v.isSpectator()
                                        && v.isAlive()
                                        && (v instanceof LivingEntity
                                                || v instanceof Machine
                                                || v.isVehicle()))) {
            if (e instanceof Player) return "Игрок на участке. Выйди за границу";
            if (e instanceof Machine || e.isVehicle() || e.isPassenger())
                return "Перемести транспорт за границу участка";
            if (owner != null
                    && e instanceof Citizen resident
                    && resident.city == owner
                    && !resident.hostile()) {
                // Residents leave the site through the nearest clear side before blocks are set.
                Point to = Simulation.evacuate(w, b, resident);
                if (to != null) {
                    if (resident.isSleeping()) resident.stopSleeping();
                    resident.getNavigation().stop();
                    resident.snapTo(to.x() + .5, to.y() + .02, to.z() + .5, resident.getYRot(), 0);
                    resident.worker.pos = to;
                    continue;
                }
            }
            return "Освободи участок · " + e.getName().getString();
        }
        return "";
    }

    public static String check(ServerLevel w, Building b, int color) {
        if (!loaded(w, b)) return "Подойди к стройке";
        String obstruction = obstructions(w, b, null);
        if (!obstruction.isEmpty()) return obstruction;
        return checkPlot(w, b, color);
    }

    private static String checkPlot(ServerLevel w, Building b, int color) {
        if (b.tier == 0 && !b.prepared) {
            var survey = survey(w, b.origin, b.kind, b.turn, null);
            if (!survey.ok()) return survey.reason();
            if (survey.origin().y() != b.origin.y())
                return "Площадка изменилась. Восстанови высоту земли";
        }
        var old = b.tier == 0 ? List.<Voxel>of() : b.existing(color);
        Map<BlockPos, Block> previous = new HashMap<>();
        if (b.tier > 0) for (var v : old) previous.put(v.offset(), v.state().getBlock());
        var next = b.plan(b.target, color);
        for (var v : next) {
            var p = b.origin.pos().offset(v.offset());
            var s = w.getBlockState(p);
            if (!soft(s)
                    && previous.get(v.offset()) != s.getBlock()
                    && !(b.tier > 0 && s.getBlock() == v.state().getBlock())
                    && !((b.kind.irrigated()) && (s.is(DIRT) || flowing(s))))
                return "Убери блок · " + new Point(p).coords();
            if (s.hasBlockEntity()
                    && s.getBlock() != v.state().getBlock()
                    && w.getBlockEntity(p) instanceof net.minecraft.world.Container inv
                    && !inv.isEmpty()) return "Освободи содержимое · " + new Point(p).coords();
        }
        for (var v : old)
            if (b.tier > 0
                    && v.state().hasBlockEntity()
                    && next.stream()
                            .noneMatch(
                                    n ->
                                            n.offset().equals(v.offset())
                                                    && n.state().getBlock()
                                                            == v.state().getBlock())) {
                var p = b.origin.pos().offset(v.offset());
                if (w.getBlockEntity(p) instanceof net.minecraft.world.Container inv
                        && !inv.isEmpty())
                    return "Забери вещи из здания · " + new Point(p).coords();
            }
        return "";
    }

    private static void foundation(ServerLevel w, Building b, List<Voxel> plan) {
        for (var v : plan) {
            if (v.offset().getY() != 0) break;
            BlockPos floor = b.origin.pos().offset(v.offset());
            for (int i = 1; i <= 3; i++) {
                var p = floor.below(i);
                var s = w.getBlockState(p);
                if (!soft(s)) break;
                put(w, p, COBBLESTONE.defaultBlockState());
            }
            if (soft(w.getBlockState(floor.above())) && !w.getBlockState(floor.above()).isAir())
                put(w, floor.above(), AIR.defaultBlockState());
        }
    }

    private static void put(ServerLevel w, BlockPos p, BlockState s) {
        w.setBlock(p, s, s.isAir() ? AIR_FLAGS : PLACING);
    }

    // Recompute only local connecting shapes. Full neighbour notifications on an unfinished
    // floor can drop attached blocks and update fluids before their supports have been built.
    static void refresh(ServerLevel w, BlockPos changed) {
        join(w, changed);
        for (var dir : net.minecraft.core.Direction.values()) join(w, changed.relative(dir));
    }

    private static void join(ServerLevel w, BlockPos at) {
        if (!w.isLoaded(at)) return;
        var state = w.getBlockState(at);
        var block = state.getBlock();
        if (!(block instanceof CrossCollisionBlock
                || block instanceof WallBlock
                || block instanceof FenceGateBlock
                || block instanceof StairBlock)) return;
        var shape = Block.updateFromNeighbourShapes(state, w, at);
        if (!shape.isAir() && shape != state) put(w, at, shape);
    }

    static void measure(ServerLevel w, Building b, int color) {
        if (!b.pending() || !loaded(w, b)) return;
        var plan = b.plan(b.target, color);
        int done = 0, top = 0;
        var origin = b.origin.pos();
        for (var voxel : plan) {
            var at = origin.offset(voxel.offset());
            if (!b.shapesChecked) join(w, at);
            if (Materials.installed(w, at, voxel.state())
                    && (!voxel.state().is(WATER)
                            || w.getBlockState(at).getFluidState().isSource())) {
                done++;
                top = Math.max(top, voxel.offset().getY() + 1);
            }
        }
        b.shapesChecked = true;
        b.buildTotal = plan.size();
        b.buildDone = done;
        b.buildHeight = top;
    }

    private static void adjust(ServerLevel w, Building b, List<Voxel> plan) {
        for (var v : plan) {
            var p = b.origin.pos().offset(v.offset());
            var state = w.getBlockState(p);
            if (state.getBlock() != v.state().getBlock()) continue;
            var shaped = Block.updateFromNeighbourShapes(state, w, p);
            if (!shaped.isAir() && state != shaped) put(w, p, shaped);
        }
    }

    /** Used only after a successful survey, also for enemy bases. */
    public static void commission(ServerLevel w, Building b, int color) {
        var plan = b.existing(color);
        foundation(w, b, plan);
        for (var v : plan) put(w, b.origin.pos().offset(v.offset()), v.state());
        adjust(w, b, plan);
        locateBin(b, plan);
        inspect(w, b, color);
    }

    static void locateBin(Building b, List<Voxel> plan) {
        b.bin = null;
        for (var v : plan)
            if (v.state().is(BARREL)) {
                b.bin = new Point(b.origin.pos().offset(v.offset()));
                return;
            }
    }

    // Rival construction follows the same checks as a player's upgrade. Do not pave over
    // storage, people, vehicles or player additions, even when the footprint is reserved.
    static boolean upgradeFort(ServerLevel w, Building fort, int tier) {
        if (fort.kind != Kind.FORT || tier <= fort.tier || tier > 5 || !loaded(w, fort))
            return false;
        if (fort.region == null) fort.region = Region.at(w, fort.origin);
        int goal = fort.target;
        fort.target = tier;
        if (!check(w, fort, 0).isEmpty()) {
            fort.target = goal;
            return false;
        }
        var plan = fort.plan(tier, 0);
        clearOld(w, fort, 0, plan);
        fort.complete();
        commission(w, fort, 0);
        return true;
    }

    private static void clearOld(ServerLevel w, Building b, int color, List<Voxel> next) {
        if (b.tier == 0 || b.repairing && (!b.legacy || b.legacyOrder && !b.previousOrder)) return;
        Set<BlockPos> keep = new HashSet<>();
        for (var v : next) keep.add(v.offset());
        for (var v : b.existing(color).reversed()) {
            var p = b.origin.pos().offset(v.offset());
            if (!keep.contains(v.offset()) && w.getBlockState(p).getBlock() == v.state().getBlock())
                put(w, p, AIR.defaultBlockState());
        }
    }

    // An upgrade can turn an existing post without changing the block type. Keep other
    // live state (doors, connections, stored items) and never undo a season of crop growth.
    static BlockState reconcile(BlockState state, BlockState next) {
        if (state == next || state.getBlock() != next.getBlock()) return next;
        if (next.getBlock() instanceof BedBlock || next.getBlock() instanceof DoorBlock) {
            var facing =
                    net.minecraft.world.level.block.state.properties.BlockStateProperties
                            .HORIZONTAL_FACING;
            if (Materials.secondary(next) != Materials.secondary(state)
                    || next.getValue(facing) != state.getValue(facing)) return next;
        }
        if (next.getBlock() instanceof SupplyShelf
                && next.getValue(
                                net.minecraft.world.level.block.state.properties
                                        .BlockStateProperties.CHEST_TYPE)
                        != net.minecraft.world.level.block.state.properties.ChestType.SINGLE)
            return next;
        if (next.hasProperty(AXIS)) return state.setValue(AXIS, next.getValue(AXIS));
        if (next.getBlock() instanceof StairBlock
                || next.getBlock() instanceof SlabBlock
                || next.getBlock() instanceof LadderBlock
                || next.getBlock() instanceof LanternBlock
                || next.getBlock() instanceof TrapDoorBlock) return next;
        if ((next.is(WHEAT) || next.is(CARROTS)) && next.hasProperty(AGE_7))
            return state.setValue(AGE_7, Math.max(state.getValue(AGE_7), next.getValue(AGE_7)));
        return state;
    }

    /**
     * Assign crews and sample productivity on the colony clock. This can run up to six times in one
     * server tick. It never writes to the world.
     */
    public static void step(ServerLevel w, Colony c) {
        if (!c.civic.enabled) {
            var plot = c.current();
            if (plot != null) plot.buildRate = c.rate();
            return;
        }
        var operations = c.civic.operations;
        operations.dispatch(w, c);
        operations.allocate(c);
        for (var site : operations.sites(c))
            site.buildRate =
                    site.delivery == Operations.DeliveryStage.READY
                            ? operations.rate(c, site.id)
                            : 0;
    }

    /**
     * Work is paced by real game ticks, independently of time acceleration. Each site can install
     * one item per swing, with at least four game ticks between swings.
     */
    static void pulse(ServerLevel w, Colony c) {
        if (!c.civic.enabled) {
            var site = c.current();
            if (site != null) tickSite(w, c, site);
            return;
        }
        for (var site : new LinkedHashSet<>(c.civic.operations.sites(c)))
            if (site.pending() && site.delivery == Operations.DeliveryStage.READY)
                tickSite(w, c, site);
    }

    private static void tickSite(ServerLevel w, Colony c, Building b) {
        if (c.conflict.active() && c.civic.enabled) {
            b.issue = c.knowsRaid() ? "Тревога · стройка приостановлена" : "Строители укрылись";
            return;
        }
        if (c.sleeping() || c.civic.enabled && c.night) {
            b.issue = "Ночная смена отдыхает";
            return;
        }
        if (c.civic.enabled && c.civic.storm && b.placed > 0) {
            b.issue = "Гроза · высотные работы отложены";
            return;
        }
        if (SiteBoard.preparing(w, b)) return;
        if (b.buildRate <= 0) {
            noWorker(c, b);
            return;
        }
        if (!loaded(w, b)) {
            b.issue = "Подойди к стройке";
            return;
        }
        var plan = b.plan(b.target, c.color);
        Task task = next(w, c, b, plan);
        if (task == null) return;

        // Fences and walls project half a block into the cell above. Ask the builder
        // to step off the future rail without billing or installing an extra block.
        BlockPos headroom = task.mate;
        if (headroom == null
                && task.phase == Phase.INSTALL
                && task.state.getCollisionShape(w, task.at).max(net.minecraft.core.Direction.Axis.Y)
                        > 1) headroom = task.at.above();

        // Sample actual bodies, not the last rounded position in the settlement ledger.
        Citizen worker = null;
        double nearest = Double.MAX_VALUE;
        boolean close = false;
        for (var person : c.people) {
            if (person.entity == null
                    || person.job != Job.BUILDER
                    || !person.ready()
                    || c.civic.enabled && !c.civic.operations.building(c, person, b)
                    || !(w.getEntity(person.entity) instanceof Citizen resident)
                    || !resident.isAlive()
                    || resident.isPassenger()
                    || resident.isSleeping()
                    || resident.worker != person
                    || resident.city != c) continue;
            boolean reaches = WorkReach.can(resident, task.at, headroom);
            double distance =
                    resident.getEyePosition()
                            .distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(task.at));
            if (b.assignedBuilder == person.id) distance -= 1.5;
            if (worker == null || reaches && !close || reaches == close && distance < nearest) {
                nearest = distance;
                worker = resident;
                close = reaches;
            }
        }
        if (worker == null) {
            noWorker(c, b);
            return;
        }
        b.workAt = task.at;
        b.workMate = headroom;
        b.assignedBuilder = worker.worker.id;
        if (!worker.reach.request(w, task.at, headroom)) {
            b.issue =
                    worker.worker.routeBlocked
                            ? "Нет пути к блоку · " + new Point(task.at).coords()
                            : "Строитель подходит к блоку";
            return;
        }
        if (busy(w, task.at, worker) || headroom != null && busy(w, headroom, worker)) {
            b.issue = "Освободи точку · " + new Point(task.at).coords();
            return;
        }

        double blocksPerTick = Math.min(.25, b.buildRate * c.speed / (20 * .86));
        b.workFraction += blocksPerTick;
        if (b.workFraction < 1) {
            if (b.workFraction + Motion.BUILD.impact * blocksPerTick >= 1
                    && b.workFraction + (Motion.BUILD.impact - 1) * blocksPerTick < 1) {
                worker.getLookControl()
                        .setLookAt(
                                task.at.getX() + .5,
                                task.at.getY() + .5,
                                task.at.getZ() + .5,
                                50,
                                45);
                worker.animate(Motion.BUILD, task.state.getBlock().asItem());
            }
            return;
        }
        b.workFraction = Math.min(blocksPerTick, b.workFraction - 1);
        if (!WorkReach.can(worker, task.at, headroom)) return;
        apply(w, c, b, plan, task, worker);
    }

    private static boolean busy(ServerLevel w, BlockPos pos, Citizen worker) {
        return !w.getEntities(
                        worker,
                        new AABB(pos).deflate(.001),
                        e ->
                                e.isAlive()
                                        && !e.isSpectator()
                                        && (e instanceof LivingEntity || e instanceof Machine))
                .isEmpty();
    }

    private static void noWorker(Colony c, Building b) {
        b.issue =
                c.count(Job.BUILDER) == 0
                        ? "Назначь строителя"
                        : c.people.stream()
                                        .noneMatch(p -> p.job == Job.BUILDER && !p.toolId.isEmpty())
                                ? "Строителю нужен топор"
                                : "Строитель идёт к участку";
    }

    private static void swing(
            ServerLevel w, Colony c, Building b, Citizen worker, BlockPos at, boolean useTool) {
        if (worker != null) {
            if (useTool) {
                b.strokes++;
                if (b.strokes % 9 == 0) Tools.wear(w, c, worker.worker);
                if (b.strokes % 4 == 0) worker.worker.learn(1);
            }
            worker.getLookControl()
                    .setLookAt(at.getX() + .5, at.getY() + .5, at.getZ() + .5, 50, 45);
            worker.contact(Motion.BUILD, w.getBlockState(at).getBlock().asItem());
        }
        w.sendParticles(
                ParticleTypes.CLOUD,
                at.getX() + .5,
                at.getY() + .8,
                at.getZ() + .5,
                3,
                .25,
                .15,
                .25,
                .01);
    }

    private static boolean replaceable(
            ServerLevel w,
            BlockState s,
            BlockPos at,
            Building b,
            BlockState next,
            List<Voxel> old) {
        if (soft(s) || s.is(next.getBlock())) return true;
        if (s.hasBlockEntity()
                && !(s.getBlock() instanceof BedBlock)
                && (!(w.getBlockEntity(at) instanceof net.minecraft.world.Container inv)
                        || !inv.isEmpty())) return false;
        BlockPos offset = at.subtract(b.origin.pos());
        return old.stream().anyMatch(v -> v.offset().equals(offset) && s.is(v.state().getBlock()));
    }

    private enum Phase {
        CUT,
        FILL,
        DISMANTLE,
        DRAIN,
        INSTALL,
        IRRIGATE
    }

    private record Task(Phase phase, BlockPos at, BlockPos mate, BlockState state) {}

    /** Keep the original plan indices intact for 0.6 saves and the item refund ledger. */
    private static Task next(ServerLevel w, Colony c, Building b, List<Voxel> plan) {
        if (b.placed == 0) {
            if (b.detailed && !b.prepared) {
                if (b.cleared < b.cut.size())
                    return new Task(
                            Phase.CUT, b.cut.get(b.cleared).pos(), null, AIR.defaultBlockState());
                if (b.filled < b.fill.size())
                    return new Task(
                            Phase.FILL,
                            b.fill.get(b.filled).pos(),
                            null,
                            COBBLESTONE.defaultBlockState());
                b.prepared = true;
            }
            if (!b.checked) {
                String issue = checkPlot(w, b, c.color);
                if (!issue.isEmpty()) {
                    b.issue = issue;
                    return null;
                }
                b.checked = true;
            }
            if (b.tier > 0 && (!b.repairing || b.legacy && (!b.legacyOrder || b.previousOrder))) {
                if (b.removals == null) {
                    var keep = new HashSet<BlockPos>();
                    for (var v : plan) keep.add(v.offset());
                    b.removals = new ArrayDeque<>();
                    for (var v : b.existing(c.color).reversed())
                        if (!keep.contains(v.offset())) b.removals.add(v);
                }
                while (!b.removals.isEmpty()) {
                    var old = b.removals.getFirst();
                    var pos = b.origin.pos().offset(old.offset());
                    if (!w.getBlockState(pos).is(old.state().getBlock())) {
                        b.removals.removeFirst();
                        continue;
                    }
                    if (w.getBlockEntity(pos) instanceof net.minecraft.world.Container inv
                            && !inv.isEmpty()) {
                        b.issue = "Забери вещи из здания · " + new Point(pos).coords();
                        return null;
                    }
                    return new Task(Phase.DISMANTLE, pos, null, AIR.defaultBlockState());
                }
            }
        }
        var old = b.tier == 0 ? List.<Voxel>of() : b.existing(c.color);
        boolean irrigation = b.kind.irrigated();
        if (irrigation
                && b.tier == 0
                && b.placed > 0
                && b.placed < plan.size()
                && !b.irrigationChecked) {
            // Old in-progress farms could have poured the project's source before its banks.
            for (int i = 0; i < b.placed; i++) {
                var v = plan.get(i);
                if (!v.state().is(WATER)) continue;
                var source = b.origin.pos().offset(v.offset());
                if (w.getBlockState(source).is(WATER)
                        && w.getBlockState(source).getFluidState().isSource())
                    return new Task(Phase.DRAIN, source, null, AIR.defaultBlockState());
            }
            b.irrigationChecked = true;
        }
        for (; b.placed < plan.size(); b.placed++) {
            var v = plan.get(b.placed);
            var expected = v.state();
            if (Materials.secondary(expected) || irrigation && expected.is(WATER)) continue;
            var at = b.origin.pos().offset(v.offset());
            var current = w.getBlockState(at);
            var partner = Materials.other(expected, at);
            if (partner != null) {
                if (Materials.installed(w, at, expected)) continue;
                if (!replaceable(w, current, at, b, expected, old)
                        || !replaceable(w, w.getBlockState(partner), partner, b, expected, old)) {
                    b.issue =
                            "Освободи место для "
                                    + (expected.getBlock() instanceof BedBlock
                                            ? "кровати"
                                            : "двери")
                                    + " · "
                                    + new Point(at).coords();
                    return null;
                }
                return new Task(Phase.INSTALL, at, partner, expected);
            }
            if (current.is(expected.getBlock())) {
                if (!b.repairing || b.legacy && !b.legacyOrder) {
                    var desired = reconcile(current, expected);
                    if (desired != current) return new Task(Phase.INSTALL, at, null, desired);
                }
                continue;
            }
            if (!soft(current)
                    && !(irrigation && (current.is(DIRT) || flowing(current)))
                    && old.stream()
                            .noneMatch(
                                    o ->
                                            o.offset().equals(v.offset())
                                                    && current.is(o.state().getBlock()))) {
                b.issue = "Мешает блок · " + new Point(at).coords();
                return null;
            }
            if (current.hasBlockEntity()
                    && w.getBlockEntity(at) instanceof net.minecraft.world.Container inv
                    && !inv.isEmpty()) {
                b.issue = "Освободи содержимое · " + new Point(at).coords();
                return null;
            }
            return new Task(Phase.INSTALL, at, null, expected);
        }
        if (irrigation) {
            for (var v : plan)
                if (v.state().is(WATER)) {
                    var source = b.origin.pos().offset(v.offset());
                    var now = w.getBlockState(source);
                    if (now.is(WATER) && now.getFluidState().isSource()) continue;
                    if (!soft(now) && !flowing(now)) {
                        b.issue = "Освободи канал · " + new Point(source).coords();
                        return null;
                    }
                    for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                        var bank = source.relative(side);
                        var rim = w.getBlockState(bank);
                        if (soft(rim) || flowing(rim)) {
                            b.issue = "Восстанови борт канала · " + new Point(bank).coords();
                            return null;
                        }
                    }
                    return new Task(Phase.IRRIGATE, source, null, v.state());
                }
        }
        finish(w, c, b, plan);
        return null;
    }

    private static boolean flowing(BlockState state) {
        return state.is(WATER) && !state.getFluidState().isSource();
    }

    private static void apply(
            ServerLevel w, Colony c, Building b, List<Voxel> plan, Task task, Citizen worker) {
        if (!w.isLoaded(task.at) || !w.getWorldBorder().isWithinBounds(task.at)) return;
        b.issue = "";
        switch (task.phase) {
            case CUT, FILL -> {
                int cleared = b.cleared, filled = b.filled;
                boolean empty = task.phase == Phase.CUT && w.getBlockState(task.at).isAir();
                SiteWorks.prepare(w, b);
                if (empty || cleared == b.cleared && filled == b.filled) return;
            }
            case DISMANTLE -> {
                put(w, task.at, AIR.defaultBlockState());
                b.removals.removeFirst();
                b.dismantled++;
                b.issue = "Разборка · осталось " + b.removals.size();
            }
            case DRAIN -> {
                w.setBlock(
                        task.at,
                        AIR.defaultBlockState(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                b.issue = "Осушает канал перед укладкой грядок";
            }
            case INSTALL, IRRIGATE -> {
                put(w, task.at, task.state);
                if (task.mate != null) put(w, task.mate, Materials.partner(task.state));
                if (!Materials.installed(w, task.at, task.state)) {
                    b.issue = "Проверь место · " + new Point(task.at).coords();
                    return;
                }
                if (task.phase == Phase.INSTALL) {
                    b.buildHeight =
                            Math.max(
                                    b.buildHeight,
                                    1
                                            + Math.max(
                                                    task.at.getY(),
                                                    task.mate == null
                                                            ? task.at.getY()
                                                            : task.mate.getY())
                                            - b.origin.y());
                    b.placed++;
                    while (b.placed < plan.size()
                            && Materials.secondary(plan.get(b.placed).state())) b.placed++;
                }
            }
        }
        refresh(w, task.at);
        if (task.mate != null) refresh(w, task.mate);
        swing(w, c, b, worker, task.at, true);
        b.workAt = b.workMate = null;
        b.progress =
                Math.max(
                        b.progress,
                        (int) ((long) b.duration * Math.min(plan.size(), b.placed) / plan.size()));
        if (b.placed >= plan.size() && (task.phase == Phase.IRRIGATE || !b.kind.irrigated())) {
            if (task.phase == Phase.IRRIGATE) {
                for (var v : plan)
                    if (v.state().is(WATER)
                            && !w.getBlockState(b.origin.pos().offset(v.offset()))
                                    .getFluidState()
                                    .isSource()) return;
            }
            finish(w, c, b, plan);
        }
    }

    private static void finish(ServerLevel w, Colony c, Building b, List<Voxel> plan) {
        adjust(w, b, plan);
        if (b.detailed) Materials.settle(w, c, b, plan);
        if (!b.detailed && !b.manual.isEmpty()) {
            double fraction = (double) b.manual.size() / plan.size();
            for (var amount : Good.values())
                c.stock.add(amount, (int) Math.floor(b.paid.get(amount) * fraction));
        }
        for (var p : c.people)
            if (p.id == b.assignedBuilder
                    && p.entity != null
                    && w.getEntity(p.entity) instanceof Citizen resident)
                resident.reach.leave(w, b.door());
        SiteFence.remove(w, c, b);
        locateBin(b, plan);
        c.completed(b);
        inspect(w, b, c.color);
        w.sendParticles(
                ParticleTypes.HAPPY_VILLAGER,
                b.origin.x() + .5,
                b.origin.y() + 4,
                b.origin.z() + .5,
                25,
                2,
                1.3,
                2,
                .04);
    }

    static net.minecraft.world.InteractionResult assist(
            Player p, Level level, net.minecraft.world.InteractionHand hand, BlockHitResult click) {
        var pass = net.minecraft.world.InteractionResult.PASS;
        if (!p.isShiftKeyDown()
                || hand != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(p.getItemInHand(hand).getItem()
                        instanceof net.minecraft.world.item.BlockItem item)) return pass;
        if (!(p instanceof net.minecraft.server.level.ServerPlayer server)
                || !(level instanceof ServerLevel w)) return pass;
        if (w != w.getServer().overworld()
                || server.isSpectator()
                || server.gameMode() == net.minecraft.world.level.GameType.ADVENTURE) return pass;
        var data = DominionData.get(w.getServer());
        var city = data.local(server);
        if (city == null || !city.office(p.getUUID()).build()) return pass;
        var at = click.getBlockPos().relative(click.getDirection());
        Building b = null;
        for (var candidate : city.plots)
            if (candidate.pending()
                    && candidate.placed > 0
                    && candidate.contains(at.getX(), at.getZ())) {
                b = candidate;
                break;
            }
        if (b == null || !loaded(w, b)) return pass;
        if (!b.contains(at.getX(), at.getZ())
                || !w.getWorldBorder().isWithinBounds(at)
                || !p.mayInteract(w, at)
                || p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(at)) > 36
                || !w.getBlockState(at).isAir()) return pass;
        var offset = at.subtract(b.origin.pos());
        var plan = b.plan(b.target, city.color);
        for (int i = b.placed; i < plan.size(); i++) {
            var voxel = plan.get(i);
            if (!voxel.offset().equals(offset)) continue;
            var state = voxel.state();
            if (state.getBlock() instanceof DoorBlock
                    || state.getBlock() instanceof BedBlock
                    || state.getBlock() != item.getBlock()
                    || state.hasBlockEntity()
                    || !state.getFluidState().isEmpty()
                    || !state.canSurvive(w, at)) return pass;
            if (!state.getCollisionShape(w, at).isEmpty()
                    && !w.getEntities(
                                    (net.minecraft.world.entity.Entity) null,
                                    new AABB(at),
                                    e -> e instanceof LivingEntity || e instanceof Machine)
                            .isEmpty()) return net.minecraft.world.InteractionResult.FAIL;
            if (!w.setBlock(at, state, PLACING)) return net.minecraft.world.InteractionResult.FAIL;
            refresh(w, at);
            b.buildHeight = Math.max(b.buildHeight, 1 + voxel.offset().getY());
            if (!p.isCreative()) p.getItemInHand(hand).shrink(1);
            if (!p.isCreative()) b.manual.add(i);
            data.setDirty();
            p.sendOverlayMessage(
                    net.minecraft.network.chat.Component.literal(
                            "В зачёт стройки · " + b.manual.size()));
            return net.minecraft.world.InteractionResult.SUCCESS_SERVER;
        }
        return pass;
    }

    public static String gate(ServerLevel w, Building b) {
        if (b == null || b.kind != Kind.GATE || b.pending() || !loaded(w, b))
            return "Ворота недоступны";
        if (!b.closed && !obstructions(w, b, null).isEmpty()) return "Кто-то стоит в воротах";
        var pos = new ArrayList<BlockPos>();
        for (int x = -1; x <= 1; x++)
            for (int y = 0; y < 3; y++) {
                var p = b.origin.local(b.turn, x, y, 0).pos();
                if (!b.closed && !soft(w.getBlockState(p))) return "Проход занят";
                pos.add(p);
            }
        var timber = b.legacy ? (b.previousLayout ? b.timber : Timber.CLASSIC) : b.district().wood;
        var plank = timber.apply(SPRUCE_PLANKS.defaultBlockState());
        if (b.closed && pos.stream().anyMatch(at -> !w.getBlockState(at).is(plank.getBlock())))
            return "Створка повреждена · сначала отремонтируй ворота";
        for (var p : pos)
            if (!b.closed || w.getBlockState(p).getBlock() == plank.getBlock())
                put(w, p, b.closed ? AIR.defaultBlockState() : plank);
        b.closed = !b.closed;
        return "";
    }

    // Food is harvested and water flows. Both are different from permanent building blocks.
    static boolean structural(BlockState state) {
        return !(state.getBlock() instanceof CropBlock) && !state.is(WATER);
    }

    private static boolean present(BlockState actual, BlockState expected) {
        if (!actual.is(expected.getBlock())) return false;
        if (expected.getBlock() instanceof DoorBlock || expected.getBlock() instanceof BedBlock) {
            var facing =
                    net.minecraft.world.level.block.state.properties.BlockStateProperties
                            .HORIZONTAL_FACING;
            return Materials.secondary(actual) == Materials.secondary(expected)
                    && actual.getValue(facing) == expected.getValue(facing);
        }
        // Lighting, waterlogging, open doors, growth and neighbour connections are live properties.
        return true;
    }

    /** The existing blueprint is authoritative, including after player repairs and old saves. */
    public static void inspect(ServerLevel w, Building b, int color) {
        if (b.pending()) {
            measure(w, b, color);
            return;
        }
        if (b.tier <= 0 || !loaded(w, b)) return;
        int found = 0, total = 0;
        var origin = b.origin.pos();
        var cursor = new BlockPos.MutableBlockPos();
        for (var v : b.existing(color)) {
            if (!structural(v.state())) continue;
            total++;
            cursor.setWithOffset(origin, v.offset());
            if (present(w.getBlockState(cursor), v.state())) found++;
        }
        if (total > 0) b.measured(found, total);
    }

    static boolean exposed(ServerLevel w, BlockPos p, BlockState expected) {
        if (!structural(expected)
                || expected.hasBlockEntity()
                || expected.getBlock() instanceof DoorBlock
                || expected.getBlock() instanceof BedBlock) return false;
        var actual = w.getBlockState(p);
        if (!present(actual, expected)
                || !actual.getFluidState().isEmpty()
                || actual.hasBlockEntity()) return false;
        var above = w.getBlockState(p.above());
        return !above.hasBlockEntity()
                && !(above.getBlock() instanceof DoorBlock)
                && !(above.getBlock() instanceof BedBlock)
                && !(above.getBlock() instanceof CropBlock)
                && !(above.getBlock() instanceof FallingBlock)
                && above.getFluidState().isEmpty();
    }

    /** A hit opens a small breach. Never deduct abstract HP or remove player containers. */
    public static void damage(ServerLevel w, Colony c, Building b, int amount) {
        if (b.kind != Kind.WALL || amount <= 0 || b.tier <= 0 || b.pending() || !loaded(w, b))
            return;
        inspect(w, b, c.color);
        boolean active = b.active();
        int budget = Math.max(1, amount - b.tier);
        var origin = b.origin.pos();
        var candidates = new ArrayList<BlockPos>();
        for (var v : b.existing(c.color)) {
            if (v.offset().getY() < 0) continue;
            var at = origin.offset(v.offset());
            if (exposed(w, at, v.state())) candidates.add(at);
        }
        if (candidates.isEmpty()) return;
        // Prefer visible breaches above the floor. Adjacent losses are easier to spot and fix.
        var upper = candidates.stream().filter(p -> p.getY() > origin.getY()).toList();
        var area = upper.isEmpty() ? candidates : upper;
        var first = area.get(c.conflict.roll(area.size()));
        candidates.sort(
                Comparator.comparingDouble(
                        p -> p.distSqr(first) + (p.getY() == origin.getY() ? 10000 : 0)));
        int removed = 0;
        for (var at : candidates) {
            if (!w.setBlock(at, AIR.defaultBlockState(), AIR_FLAGS)) continue;
            if (removed < 4)
                w.sendParticles(
                        ParticleTypes.SMOKE,
                        at.getX() + .5,
                        at.getY() + .3,
                        at.getZ() + .5,
                        5,
                        .35,
                        .2,
                        .35,
                        .03);
            if (++removed >= budget) break;
        }
        inspect(w, b, c.color);
        if (active && !b.active())
            c.tell("Повреждено · " + b.kind.title + " · " + b.condition() + ". Требуется ремонт.");
    }

    public static Point surface(ServerLevel w, int x, int z) {
        if (!w.isLoaded(new BlockPos(x, w.getMinY(), z))) return null;
        return new Point(x, w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }
}
