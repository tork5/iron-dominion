package dev.tork.dominion;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

import java.util.Comparator;

/**
 * A single temporary object occupies two vertical cells outside the gate. Ownership is saved with
 * the order. The board contains no duplicate materials.
 */
public final class SiteBoard extends Block {
    private static final VoxelShape NS = Block.box(0, 0, 6, 16, 16, 10),
            EW = Block.box(6, 0, 0, 10, 16, 16);
    private static final int FLAGS = Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS;

    static SiteBoard register() {
        var key = ResourceKey.create(Registries.BLOCK, Dominion.id("site_board"));
        return Registry.register(
                BuiltInRegistries.BLOCK,
                key,
                new SiteBoard(
                        BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS)
                                .setId(key)
                                .strength(.5f)
                                .noCollision()
                                .noOcclusion()
                                .noLootTable()
                                .pushReaction(PushReaction.IMMOVEABLE)));
    }

    private SiteBoard(Properties properties) {
        super(properties);
        registerDefaultState(
                stateDefinition
                        .any()
                        .setValue(HORIZONTAL_FACING, Direction.SOUTH)
                        .setValue(DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, DOUBLE_BLOCK_HALF);
    }

    @Override
    protected VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return state.getValue(HORIZONTAL_FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player user, BlockHitResult hit) {
        if (user instanceof ServerPlayer player) {
            var data = DominionData.get(player.level().getServer());
            var town = data.member(player.getUUID());
            if (town != null && level == player.level().getServer().overworld()) {
                var bottom =
                        state.getValue(DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                                ? pos.below()
                                : pos;
                for (var b : town.plots)
                    if (b.pending() && b.board != null && b.board.pos().equals(bottom)) {
                        Control.view(player, "", "board:" + b.id);
                        return InteractionResult.SUCCESS_SERVER;
                    }
            }
            player.sendOverlayMessage(
                    Component.literal("Открой планшет города, которому принадлежит участок."));
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean clear(ServerLevel w, Colony town, Point point) {
        var at = point.pos();
        return w.isLoaded(at)
                && w.getWorldBorder().isWithinBounds(at)
                && w.isInsideBuildHeight(at.above())
                && w.getBlockState(at).isAir()
                && w.getBlockState(at.above()).isAir()
                && w.getBlockState(at.below()).isFaceSturdy(w, at.below(), Direction.UP)
                && !town.civic.roadAt(point.x(), point.z())
                && town.plots.stream()
                        .noneMatch(b -> b.contains(point.x(), point.z()) || point.equals(b.board));
    }

    private static Point find(ServerLevel w, Colony c, Building b) {
        for (int ahead = 2; ahead <= 3; ahead++)
            for (int j = 2; j <= b.kind.r + 2; j++)
                for (int sign : new int[] {-1, 1}) {
                    int x = b.entranceX() + sign * j;
                    if (Math.abs(x) > b.kind.r + 1) continue;
                    var near = b.origin.local(b.turn, x, 0, b.kind.depth() + ahead);
                    if (!w.isLoaded(near.pos())) continue;
                    var spot = Construction.surface(w, near.x(), near.z());
                    if (spot != null && Math.abs(spot.y() - near.y()) <= 2 && clear(w, c, spot))
                        return spot;
                }
        return null;
    }

    private static BlockState state(Building b, DoubleBlockHalf half) {
        return Dominion.SITE_BOARD
                .defaultBlockState()
                .setValue(HORIZONTAL_FACING, Direction.from2DDataValue(b.turn))
                .setValue(DOUBLE_BLOCK_HALF, half);
    }

    static void inspect(ServerLevel w, Colony c, Building b) {
        if (b.board != null) {
            var pos = b.board.pos();
            if (!w.isLoaded(pos)
                    || w.getBlockState(pos) == state(b, DoubleBlockHalf.LOWER)
                            && w.getBlockState(pos.above()) == state(b, DoubleBlockHalf.UPPER))
                return;
            remove(w, c, b);
        }
        if (b.boardSpot == null && w.getServer().getTickCount() >= b.boardRetry) {
            b.boardSpot = find(w, c, b);
            b.boardRetry = w.getServer().getTickCount() + 120;
        }
    }

    static void remove(ServerLevel w, Colony c, Building b) {
        if (b.board != null) {
            c.civic.fenceCleanup.add(b.board);
            c.civic.fenceCleanup.add(b.board.plus(0, 1, 0));
            b.board = null;
            SiteFence.cleanup(w, c);
        }
        b.boardSpot = null;
        b.boardWorker = b.boardSince = b.boardRetry = b.boardSwing = 0;
    }

    private static boolean waiting(Building b) {
        return b != null && b.pending() && b.board == null && b.boardSpot != null;
    }

    static boolean preparing(ServerLevel w, Building b) {
        return waiting(b)
                && b.boardWorker != 0
                && w.getServer().getTickCount() - b.boardSince < 280;
    }

    /**
     * The builder visits the sign even while supplies are being collected. A blocked spot will be
     * re-evaluated, and never holds the build queue indefinitely.
     */
    static boolean work(Citizen citizen, ServerLevel w) {
        var p = citizen.worker;
        var c = citizen.city;
        if (p.job != Job.BUILDER
                || !c.civic.enabled
                || p.shelfSite > 0
                || p.deliverySite > 0
                || c.conflict.active()
                || c.night
                || c.civic.operations.inClass(c, p)
                || ResidentInventory.browsing(p)) return false;
        var site = c.civic.operations.work(c, p);
        if (site == null) {
            for (var id : c.queue) {
                var b = c.plot(id);
                if (waiting(b)
                        && (b.boardWorker == 0 || b.boardWorker == p.id || !preparing(w, b))) {
                    site = b;
                    break;
                }
            }
        }
        if (!waiting(site)) return false;
        int now = w.getServer().getTickCount();
        if (site.boardWorker != 0 && !preparing(w, site)) {
            site.boardWorker = 0;
            site.boardSwing = 0;
            site.boardSpot = null;
            site.boardRetry = now + 400;
            return false;
        }
        if (site.boardWorker != 0 && site.boardWorker != p.id) return false;
        if (site.boardWorker == 0) {
            site.boardWorker = p.id;
            site.boardSince = now;
        }
        Point spot = site.boardSpot;
        var at = spot.pos();
        if (!clear(w, c, spot)) {
            site.boardWorker = site.boardSwing = 0;
            site.boardSpot = null;
            site.boardRetry = now + 20;
            return false;
        }
        p.activity = "Ставит стенд · " + site.kind.title;
        if (!citizen.reach.request(w, at, at.above())) return true;
        citizen.getLookControl().setLookAt(at.getX() + .5, at.getY() + 1.3, at.getZ() + .5, 50, 45);
        if (site.boardSwing == 0) {
            site.boardSwing = now + Math.max(1, Motion.BUILD.impact);
            citizen.animate(Motion.BUILD);
            return true;
        }
        if (now < site.boardSwing || !WorkReach.can(citizen, at, at.above())) return true;
        if (w.setBlock(at, state(site, DoubleBlockHalf.LOWER), FLAGS)) {
            if (w.setBlock(at.above(), state(site, DoubleBlockHalf.UPPER), FLAGS)) {
                site.board = spot;
                site.boardSpot = null;
                site.boardWorker = site.boardSwing = 0;
                citizen.contact(Motion.BUILD, net.minecraft.world.item.Items.OAK_SIGN);
                c.log(p.name + " · стенд «" + site.kind.title + "» у входа · " + spot.coords());
            } else if (w.getBlockState(at).is(Dominion.SITE_BOARD))
                w.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        return true;
    }

    public static Job job(Kind kind) {
        for (Job job : Job.values()) if (job != Job.FREE && job.post == kind) return job;
        return null;
    }

    public static Person candidate(Colony c, Job job) {
        if (job == null) return null;
        return c.people.stream()
                .filter(
                        p ->
                                p.job == Job.FREE
                                        && p.ready()
                                        && p.bag.isEmpty()
                                        && p.toolId.isEmpty()
                                        && p.serving.isBlank()
                                        && !c.mealLine.contains(p.id))
                .max(
                        Comparator.<Person>comparingDouble(p -> p.aptitude(job))
                                .thenComparingInt(p -> p.experience.getOrDefault(job, 0))
                                .thenComparingInt(p -> -p.id))
                .orElse(null);
    }

    public static String stats(Job job) {
        if (job == null) return "";
        var keys = Stats.forJob(job);
        return keys[0].title + " · " + keys[1].title;
    }
}
