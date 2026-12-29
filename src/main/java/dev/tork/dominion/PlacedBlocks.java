package dev.tork.dominion;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.*;
import net.minecraft.util.datafix.DataFixTypes;
import java.util.*;

/** Locations of natural-looking building blocks placed by hand, separate from city network data. */
public final class PlacedBlocks extends SavedData {
    private static final SavedDataType<PlacedBlocks> TYPE=new SavedDataType<>(
            Dominion.id("hand_placed"),PlacedBlocks::new,
            Codec.LONG_STREAM.fieldOf("blocks").codec().xmap(stream -> {
                PlacedBlocks data=new PlacedBlocks();
                stream.forEach(data.entries::add); return data;
            },data -> data.entries.stream().mapToLong(Long::longValue)), DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Set<Long> entries=new HashSet<>();
    static PlacedBlocks get(ServerLevel w){ return w.getDataStorage().computeIfAbsent(TYPE); }
    boolean marked(BlockPos p){ return entries.contains(p.asLong()); }
    public static void record(ServerLevel w,BlockPos p) {
        if(w!=w.getServer().overworld())return;
        var state=w.getBlockState(p);
        if(!SiteWorks.raw(state) && !state.is(net.minecraft.tags.BlockTags.LOGS) && !state.is(net.minecraft.world.level.block.Blocks.MANGROVE_ROOTS))return;
        var data=get(w);
        if(data.entries.add(p.asLong()))data.setDirty();
    }
    static void remove(ServerLevel w, BlockPos p) {
        if(w!=w.getServer().overworld())return;
        var data=get(w);
        if(data.entries.remove(p.asLong()))data.setDirty();
    }
}
