package dev.tork.dominion;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.io.*;
import java.util.*;

/** TorK's four accepted edits are local deltas, preserving the selected town dye and inventory. */
final class StudioEdits {
    private StudioEdits() {}

    private record Edit(BlockPos cell, BlockState value) {}

    private static final Map<Integer, List<Edit>> HALL = read();

    private static Map<Integer, List<Edit>> read() {
        var result = new HashMap<Integer, List<Edit>>();
        try (var r =
                new InputStreamReader(
                        Objects.requireNonNull(
                                StudioEdits.class.getResourceAsStream(
                                        "/iron_dominion_hall_edits.json")),
                        java.nio.charset.StandardCharsets.UTF_8)) {
            var json = JsonParser.parseReader(r).getAsJsonObject();
            for (String key : json.keySet()) {
                var list = new ArrayList<Edit>();
                for (var entry : json.getAsJsonArray(key)) {
                    var row = entry.getAsJsonArray();
                    var pos =
                            new BlockPos(
                                    row.get(0).getAsInt(),
                                    row.get(1).getAsInt(),
                                    row.get(2).getAsInt());
                    list.add(
                            new Edit(
                                    pos,
                                    row.get(3).isJsonNull()
                                            ? null
                                            : BlockState.CODEC
                                                    .parse(JsonOps.INSTANCE, row.get(3))
                                                    .getOrThrow()));
                }
                result.put(Integer.parseInt(key), List.copyOf(list));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return Map.copyOf(result);
    }

    static void apply(PlanBuilder b) {
        if (b.kind != Kind.HALL || b.design.original() || b.region != Region.PLAINS) return;
        for (var e : HALL.getOrDefault(b.tier, List.of())) {
            if (e.value == null) b.blocks.remove(e.cell);
            else b.blocks.put(e.cell, e.value);
        }
        // Only the shaft of the left porch column changes. Keep both masonry capitals and eaves.
        if (b.design.revised() && b.tier == 4) {
            for (int y = 0; y <= 6; y++) {
                b.at(-4, y, 5, Objects.requireNonNull(b.blocks.get(new BlockPos(4, y, 5))));
            }
        }
    }
}
