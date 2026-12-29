package dev.tork.dominion;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.CHEST_TYPE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;

/** Each half owns its own 27 slots. Joining or separating shelves only changes the view. */
public final class SupplyShelf extends BaseEntityBlock {
    private static SupplyShelf installed;
    private static BlockEntityType<Storage> storageType;

    public static SupplyShelf register(){
        var key=ResourceKey.create(Registries.BLOCK,Dominion.id("supply_shelf"));
        installed=Registry.register(BuiltInRegistries.BLOCK,key,new SupplyShelf(
                BlockBehaviour.Properties.ofFullCopy(Blocks.BARREL).setId(key).noOcclusion()));
        storageType=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,Dominion.id("supply_shelf"),
                FabricBlockEntityTypeBuilder.<Storage>create(Storage::new,installed).build());
        return installed;
    }

    private SupplyShelf(BlockBehaviour.Properties properties){
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(HORIZONTAL_FACING,Direction.NORTH)
                .setValue(CHEST_TYPE,ChestType.SINGLE));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(HORIZONTAL_FACING,CHEST_TYPE);
    }
    // Vanilla-only layout tests run without Fabric registries. The in-game test verifies both real halves.
    static BlockState design(Direction front, ChestType side){
        if(installed==null)return Blocks.BOOKSHELF.defaultBlockState();
        return installed.defaultBlockState().setValue(HORIZONTAL_FACING,front).setValue(CHEST_TYPE,side);
    }
    static Direction partner(BlockState state){
        Direction facing=state.getValue(HORIZONTAL_FACING);
        return state.getValue(CHEST_TYPE)==ChestType.LEFT?facing.getClockWise():facing.getCounterClockWise();
    }
    static BlockState placement(Level level,BlockPos pos,Direction facing,Direction explicit){
        for (var side:new ChestType[]{ChestType.LEFT,ChestType.RIGHT}){
            BlockState expected=design(facing,side);
            Direction direction=partner(expected);
            if(explicit!=null && direction!=explicit)continue;
            BlockState adjacent=level.getBlockState(pos.relative(direction));
            if(adjacent.is(installed) && adjacent.getValue(CHEST_TYPE)==ChestType.SINGLE &&
                    adjacent.getValue(HORIZONTAL_FACING)==facing)return expected;
        }
        return design(facing,ChestType.SINGLE);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        Direction facing=context.getHorizontalDirection().getOpposite();
        Direction explicit=null;
        if(context.isSecondaryUseActive()){
            explicit=context.getClickedFace().getOpposite();
            var along=context.getLevel().getBlockState(context.getClickedPos().relative(explicit));
            if(along.is(this))facing=along.getValue(HORIZONTAL_FACING);
        }
        return placement(context.getLevel(),context.getClickedPos(),facing,explicit);
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,
            BlockPos pos,Direction toward,BlockPos neighbour,BlockState other,RandomSource random){
        var half=state.getValue(CHEST_TYPE);
        boolean matches=other.is(this) && state.getValue(HORIZONTAL_FACING)==other.getValue(HORIZONTAL_FACING)
                && other.getValue(CHEST_TYPE)!=ChestType.SINGLE && partner(other)==toward.getOpposite();
        if(half==ChestType.SINGLE && matches)return state.setValue(CHEST_TYPE,other.getValue(CHEST_TYPE).getOpposite());
        if(half!=ChestType.SINGLE && partner(state)==toward && !matches)return state.setValue(CHEST_TYPE,ChestType.SINGLE);
        return state;
    }
    @Override protected BlockState rotate(BlockState state,Rotation rotation){
        return state.setValue(HORIZONTAL_FACING,rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }
    @Override protected BlockState mirror(BlockState state,Mirror mirror){
        if(mirror==Mirror.NONE)return state;
        return state.rotate(mirror.getRotation(state.getValue(HORIZONTAL_FACING)))
                .setValue(CHEST_TYPE,state.getValue(CHEST_TYPE).getOpposite());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Storage(pos,state);}
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Storage storage) {
            if(player.openMenu(storage).isPresent())
                server.playSound(null,pos,SoundEvents.BARREL_OPEN,SoundSource.BLOCKS,.24f,1.14f);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean piston){
        Containers.updateNeighboursAfterDestroy(state,level,pos);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state){return true;}
    @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side){
        return level.getBlockEntity(pos) instanceof Storage storage?
                AbstractContainerMenu.getRedstoneSignalFromContainer(storage.joined()):0;
    }

    public static final class Storage extends BaseContainerBlockEntity {
        private NonNullList<ItemStack> contents=NonNullList.withSize(27,ItemStack.EMPTY);
        private Storage(BlockPos pos,BlockState state){super(storageType,pos,state);}
        @Override public int getContainerSize(){return 27;}
        @Override protected NonNullList<ItemStack> getItems(){return contents;}
        @Override protected void setItems(NonNullList<ItemStack> value){contents=value;}
        @Override protected void saveAdditional(ValueOutput out){
            super.saveAdditional(out);
            ContainerHelper.saveAllItems(out,contents);
        }
        @Override protected void loadAdditional(ValueInput in){
            super.loadAdditional(in);
            contents=NonNullList.withSize(27,ItemStack.EMPTY);
            ContainerHelper.loadAllItems(in,contents);
        }
        Storage neighbour(){
            var state=getBlockState();
            if(level==null || !state.is(installed) || state.getValue(CHEST_TYPE)==ChestType.SINGLE)return null;
            var target=getBlockPos().relative(partner(state));
            if(!level.isLoaded(target) || !(level.getBlockEntity(target) instanceof Storage other))return null;
            var o=other.getBlockState();
            if(o.getValue(CHEST_TYPE)!=state.getValue(CHEST_TYPE).getOpposite()
                    || o.getValue(HORIZONTAL_FACING)!=state.getValue(HORIZONTAL_FACING))return null;
            return other;
        }
        Container joined(){
            var other=neighbour();
            if(other==null)return this;
            return getBlockState().getValue(CHEST_TYPE)==ChestType.LEFT?
                    new CompoundContainer(this,other):new CompoundContainer(other,this);
        }
        @Override protected Component getDefaultName(){
            return Component.translatable(neighbour()==null?"block.iron_dominion.supply_shelf":"container.iron_dominion.double_shelf");
        }
        @Override protected AbstractContainerMenu createMenu(int id,Inventory inventory){
            var other=neighbour();
            if(other==null)return ChestMenu.threeRows(id,inventory,this);
            if(!other.canOpen(inventory.player))return null;
            return ChestMenu.sixRows(id,inventory,joined());
        }
    }
}