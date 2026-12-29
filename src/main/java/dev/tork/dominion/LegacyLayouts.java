package dev.tork.dominion;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.tork.dominion.Architecture.Voxel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Read-only map of the unrotated 0.4.1 and 0.5.0 templates, exported from each release. Blocks are
 * stored by registry name and properties, not environment-specific runtime IDs. Nothing is edited
 * in an existing world unless a council member orders a conversion.
 */
final class LegacyLayouts {
    private static final Map<String, List<Voxel>> ORIGINAL = load("041");
    private static final Map<String, List<Voxel>> PREVIOUS = load("050");
    private static final Map<String, List<Voxel>> ROTATIONS = new ConcurrentHashMap<>();

    private LegacyLayouts() {}

    private static Map<String, List<Voxel>> load(String version) {
        var templates = new HashMap<String, List<Voxel>>();
        try (var stream =
                        LegacyLayouts.class.getResourceAsStream("/legacy-" + version + ".dat.gz");
                var input =
                        new DataInputStream(new GZIPInputStream(Objects.requireNonNull(stream)))) {
            var palette = new BlockState[input.readInt()];
            for (int i = 0; i < palette.length; i++) {
                var json = JsonParser.parseString(input.readUTF());
                // Vanilla bootstrap tests have no Fabric block registry.
                String id =
                        json.isJsonPrimitive()
                                ? json.getAsString()
                                : json.getAsJsonObject().get("id").getAsString();
                if (id.equals("iron_dominion:supply_shelf")
                        && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
                                        net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                                "iron_dominion", "supply_shelf"))
                                == net.minecraft.world.level.block.Blocks.AIR)
                    palette[i] =
                            net.minecraft.world.level.block.Blocks.BOOKSHELF.defaultBlockState();
                else palette[i] = BlockState.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
            }
            for (int i = input.readInt(); i > 0; i--) {
                String id = input.readUTF();
                var parts = new ArrayList<Voxel>();
                for (int n = input.readInt(); n > 0; n--) {
                    var pos = new BlockPos(input.readByte(), input.readByte(), input.readByte());
                    parts.add(new Voxel(pos, palette[input.readUnsignedShort()]));
                }
                templates.put(id, List.copyOf(parts));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Map.copyOf(templates);
    }

    static List<Voxel> original(Building b, int tier, int colour) {
        return original(b, tier, colour, false);
    }

    static List<Voxel> original(Building b, int tier, int colour, boolean previous) {
        var templates = previous ? PREVIOUS : ORIGINAL;
        var style = previous && !b.kind.enemy() && b.timber != null ? b.timber : Timber.CLASSIC;
        String key =
                b.kind.name() + ":" + tier + ":" + (b.kind == Kind.GATE && b.closed ? 1 : 0) + ":";
        String base = key + (colour & (previous ? 15 : 3));
        String id = templates.containsKey(base) ? base : key + "0";
        var parts = templates.get(id);
        if (parts == null) throw new IllegalArgumentException("Unknown old blueprint " + id);
        int turn = b.turn & 3;
        if (turn == 0 && style == Timber.CLASSIC) return parts;
        return ROTATIONS.computeIfAbsent(
                previous + ":" + style + ":" + id + ":" + turn,
                unused -> {
                    var orientation = Rotation.values()[turn];
                    return parts.stream()
                            .map(
                                    v ->
                                            new Voxel(
                                                    v.offset().rotate(orientation),
                                                    style.apply(v.state()).rotate(orientation)))
                            .toList();
                });
    }
}
