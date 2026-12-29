package dev.tork.dominion;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.concurrent.ConcurrentHashMap;

/** Assigned once at the town hall. A plot never chooses its own biome palette. */
public enum Timber {
    CLASSIC("Прежний"), OAK("Дуб"), SPRUCE("Ель"), BIRCH("Берёза"), DARK_OAK("Тёмный дуб"),
    ACACIA("Акация"), JUNGLE("Тропическое дерево"), CHERRY("Вишня"), MANGROVE("Мангр"),
    PALE_OAK("Бледный дуб");
    public final String title;
    private final String prefix;
    private final ConcurrentHashMap<BlockState,BlockState> mapped = new ConcurrentHashMap<>();
    Timber(String title) { this.title = title; this.prefix = name().toLowerCase(java.util.Locale.ROOT); }

    public static Timber at(Level level, Point hall) {
        var key = level.getBiome(hall.pos()).unwrapKey();
        var biome = key.isPresent() ? key.get().identifier().getPath() : "";
        if (biome.contains("cherry")) return CHERRY;
        if (biome.contains("pale_garden")) return PALE_OAK;
        if (biome.contains("mangrove")) return MANGROVE;
        if (biome.contains("birch")) return BIRCH;
        if (biome.contains("dark_forest")) return DARK_OAK;
        if (biome.contains("jungle")) return JUNGLE;
        if (biome.contains("savanna") || biome.contains("badlands") || biome.contains("desert")) return ACACIA;
        if (biome.contains("taiga") || biome.contains("snow") || biome.contains("grove") || biome.contains("frozen")) return SPRUCE;
        return OAK;
    }

    /** One planting policy per town, resolved at the hall even when the mill spans two biomes. */
    public String seed() {
        return "minecraft:"+(this==MANGROVE?"mangrove_propagule":(this==CLASSIC?"oak":prefix)+"_sapling");
    }
    public int seedlings() {return this==DARK_OAK || this==PALE_OAK ? 4 : 1;}
    public String planting() {return title+(seedlings()==4?" · 2×2":"");}
    static Timber nursery(Level level,Colony town){
        var style=town.hall().timber;
        return style==null || style==CLASSIC ? at(level,town.hall().origin) : style;
    }

    BlockState apply(BlockState state) {
        return this == CLASSIC ? state : mapped.computeIfAbsent(state,this::adapt);
    }

    private BlockState adapt(BlockState state) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        var path = id.getPath();
        String key = path.startsWith("stripped_") ? "stripped_" : "";
        String stem = path.substring(key.length());
        for (String material : new String[]{"spruce_", "dark_oak_", "birch_", "oak_"}) {
            if (!stem.startsWith(material)) continue;
            var target = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(
                    key + prefix + "_" + stem.substring(material.length())));
            if (target != null) return target.withPropertiesOf(state);
        }
        return state;
    }
}
