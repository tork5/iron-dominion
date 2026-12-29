package dev.tork.dominion;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A hall fixture. Its slots belong to this town, so breaking the casing cannot duplicate the
 * contents, destroy rations, or change a saved construction bill.
 */
public final class ProvisionCrate extends Block {
    static ProvisionCrate register() {
        var key = ResourceKey.create(Registries.BLOCK, Dominion.id("provision_crate"));
        return Registry.register(
                BuiltInRegistries.BLOCK,
                key,
                new ProvisionCrate(
                        BlockBehaviour.Properties.ofFullCopy(Blocks.BARREL)
                                .setId(key)
                                .strength(2)
                                .noOcclusion()
                                .noLootTable()
                                .pushReaction(PushReaction.IMMOVEABLE)));
    }

    private ProvisionCrate(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player user, BlockHitResult hit) {
        if (user instanceof ServerPlayer player) {
            var town = DominionData.get(player.level().getServer()).member(player.getUUID());
            String error =
                    town != null && town.crate != null && town.crate.pos().equals(pos)
                            ? Warehouse.openPantry(player, town, 0)
                            : "Это ящик припасов другого города.";
            if (!error.isEmpty()) player.sendOverlayMessage(Component.literal(error));
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.SUCCESS;
    }

    static boolean available(ServerLevel w, Colony c) {
        return c.crate != null
                && c.hall().active()
                && !c.hall().pending()
                && w.isLoaded(c.crate.pos())
                && w.getBlockState(c.crate.pos()).is(Dominion.PROVISIONS);
    }

    private static final int[][] NOOKS = {{2, 0}, {-2, 0}, {3, 1}, {-3, 1}, {2, 2}, {-2, 2}};

    static void ensure(ServerLevel w, Colony c) {
        var b = c.hall();
        if (b.pending() || !b.active() || !w.isLoaded(b.origin.pos())) return;
        if (c.crate != null) {
            if (!w.isLoaded(c.crate.pos()) || available(w, c)) return;
            c.crate = null;
        }
        // Only use empty corners next to existing furniture. Never clear a player's chest,
        // displace a villager, touch beds or put a full block on the centre aisle.
        for (int[] local : NOOKS) {
            var at = b.origin.local(b.turn, local[0], 1, local[1]);
            var pos = at.pos();
            if (!w.isLoaded(pos)
                    || !w.getWorldBorder().isWithinBounds(pos)
                    || !w.getBlockState(pos).isAir()
                    || !w.getBlockState(pos.above()).isAir()
                    || !w.getBlockState(pos.below()).isFaceSturdy(w, pos.below(), Direction.UP)
                    || !w.getEntities(
                                    (net.minecraft.world.entity.Entity) null,
                                    new AABB(pos),
                                    e -> e instanceof net.minecraft.world.entity.LivingEntity)
                            .isEmpty()) continue;
            var state =
                    Dominion.PROVISIONS
                            .defaultBlockState()
                            .setValue(HORIZONTAL_FACING, Direction.SOUTH)
                            .rotate(Rotation.values()[b.turn & 3]);
            if (w.setBlock(pos, state, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
                c.crate = at;
                c.provisions.attach();
                c.log(
                        "Ящик припасов · "
                                + at.coords()
                                + ". ПКМ или «Склад → Еда». Положи хлеб, яблоки, морковь или 3"
                                + " пшеницы.");
                break;
            }
        }
    }

    /** Face the entrance before traversing the central aisle. */
    static boolean approach(Citizen citizen) {
        var c = citizen.city;
        var hall = c.hall();
        var box = c.crate;
        if (box == null) return false;
        int x = hall.origin.x(), z = hall.origin.z();
        if (Math.abs(citizen.getX() - x - .5) >= 3.6
                || Math.abs(citizen.getZ() - z - .5) >= 2.7
                || citizen.getY() < hall.origin.y() + .8
                || citizen.getY() > hall.origin.y() + 2.1) {
            var outside = hall.origin.local(hall.turn, 0, 1, 4);
            var aisle = hall.origin.local(hall.turn, 0, 1, 2);
            boolean atDoor =
                    citizen.distanceToSqr(outside.x() + .5, outside.y(), outside.z() + .5)
                            < 2.7 * 2.7;
            citizen.approach(atDoor ? aisle : outside, atDoor ? .68 : 1.04, .98);
            return false;
        }
        if (!citizen.approach(box, 2.1, .94)) return false;
        citizen.getLookControl().setLookAt(box.x() + .5, box.y() + .8, box.z() + .5);
        return true;
    }
}
