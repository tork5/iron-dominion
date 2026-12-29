package dev.tork.dominion;

import net.minecraft.world.level.Level;

import java.util.*;

/**
 * The founding biome gives the architectural vocabulary of a town. The region is persisted by name.
 * Ordinals are used only between clients running the same protocol.
 */
public enum Region {
    DESERT(Style.DESERT, Timber.ACACIA, 0),
    BADLANDS(Style.MESA, Timber.ACACIA, 0),
    ERODED_BADLANDS(Style.MESA, Timber.ACACIA, 1),
    WOODED_BADLANDS(Style.MESA, Timber.ACACIA, 2),
    SAVANNA(Style.SAVANNA, Timber.ACACIA, 0),
    SAVANNA_PLATEAU(Style.SAVANNA, Timber.ACACIA, 1),
    WINDSWEPT_SAVANNA(Style.SAVANNA, Timber.ACACIA, 2),
    PLAINS(Style.MEADOW, Timber.OAK, 0),
    SUNFLOWER_PLAINS(Style.MEADOW, Timber.OAK, 1),
    MEADOW(Style.MEADOW, Timber.OAK, 2),
    FLOWER_FOREST(Style.MEADOW, Timber.OAK, 3),
    FOREST(Style.FOREST, Timber.OAK, 0),
    BIRCH_FOREST(Style.FOREST, Timber.BIRCH, 1),
    OLD_GROWTH_BIRCH_FOREST(Style.FOREST, Timber.BIRCH, 2),
    DARK_FOREST(Style.FOREST, Timber.DARK_OAK, 3),
    DAPPLED_FOREST(Style.FOREST, Timber.OAK, 4),
    CHERRY_GROVE(Style.GARDEN, Timber.CHERRY, 0),
    PALE_GARDEN(Style.GARDEN, Timber.PALE_OAK, 1),
    MUSHROOM_FIELDS(Style.GARDEN, Timber.OAK, 2),
    TAIGA(Style.NORTH, Timber.SPRUCE, 0),
    OLD_GROWTH_PINE_TAIGA(Style.NORTH, Timber.SPRUCE, 1),
    OLD_GROWTH_SPRUCE_TAIGA(Style.NORTH, Timber.SPRUCE, 2),
    SNOWY_TAIGA(Style.NORTH, Timber.SPRUCE, 3),
    GROVE(Style.NORTH, Timber.SPRUCE, 4),
    SNOWY_PLAINS(Style.NORTH, Timber.SPRUCE, 5),
    ICE_SPIKES(Style.NORTH, Timber.OAK, 6),
    WINDSWEPT_FOREST(Style.ALPINE, Timber.OAK, 0),
    WINDSWEPT_GRAVELLY_HILLS(Style.ALPINE, Timber.OAK, 1),
    WINDSWEPT_HILLS(Style.ALPINE, Timber.OAK, 2),
    FROZEN_PEAKS(Style.ALPINE, Timber.SPRUCE, 3),
    JAGGED_PEAKS(Style.ALPINE, Timber.OAK, 4),
    STONY_PEAKS(Style.ALPINE, Timber.OAK, 5),
    SNOWY_SLOPES(Style.ALPINE, Timber.SPRUCE, 6),
    BEACH(Style.COAST, Timber.OAK, 0),
    SNOWY_BEACH(Style.COAST, Timber.SPRUCE, 1),
    STONY_SHORE(Style.COAST, Timber.OAK, 2),
    RIVER(Style.COAST, Timber.OAK, 3),
    FROZEN_RIVER(Style.COAST, Timber.SPRUCE, 4),
    OCEAN(Style.COAST, Timber.OAK, 5),
    DEEP_OCEAN(Style.COAST, Timber.OAK, 6),
    WARM_OCEAN(Style.COAST, Timber.OAK, 7),
    LUKEWARM_OCEAN(Style.COAST, Timber.OAK, 8),
    DEEP_LUKEWARM_OCEAN(Style.COAST, Timber.OAK, 9),
    COLD_OCEAN(Style.COAST, Timber.OAK, 10),
    DEEP_COLD_OCEAN(Style.COAST, Timber.OAK, 11),
    FROZEN_OCEAN(Style.COAST, Timber.SPRUCE, 12),
    DEEP_FROZEN_OCEAN(Style.COAST, Timber.SPRUCE, 13),
    SWAMP(Style.MARSH, Timber.OAK, 0),
    MANGROVE_SWAMP(Style.MARSH, Timber.MANGROVE, 1),
    JUNGLE(Style.TROPICS, Timber.JUNGLE, 0),
    BAMBOO_JUNGLE(Style.TROPICS, Timber.JUNGLE, 1),
    SPARSE_JUNGLE(Style.TROPICS, Timber.JUNGLE, 2),
    LUSH_CAVES(Style.CAVES, Timber.OAK, 0),
    DRIPSTONE_CAVES(Style.CAVES, Timber.OAK, 1),
    DEEP_DARK(Style.CAVES, Timber.OAK, 2),
    ICE_CAVES(Style.CAVES, Timber.OAK, 3),
    SULFUR_CAVES(Style.CAVES, Timber.OAK, 4);

    public enum Style {
        DESERT("Пустыня"),
        MESA("Пустоши"),
        SAVANNA("Саванна"),
        MEADOW("Равнины"),
        FOREST("Лес"),
        GARDEN("Сады"),
        NORTH("Север"),
        ALPINE("Горы"),
        COAST("Побережье"),
        MARSH("Болота"),
        TROPICS("Джунгли"),
        CAVES("Пещеры");

        public final String title;

        Style(String label) {
            title = label;
        }

        public Region representative() {
            for (Region b : REGIONS) if (b.style == this) return b;
            throw new IllegalStateException(name());
        }
    }

    private static final Region[] REGIONS = values();
    private static final Style[] STYLES = Style.values();
    private static final Map<String, Region> IDS = new HashMap<>();

    static {
        for (Region r : REGIONS) IDS.put(r.name().toLowerCase(Locale.ROOT), r);
    }

    public final Style style;
    public final Timber wood;
    public final int variation;

    Region(Style style, Timber wood, int variation) {
        this.style = style;
        this.wood = wood;
        this.variation = variation;
    }

    public static Region of(Timber fallback) {
        return switch (fallback == null ? Timber.CLASSIC : fallback) {
            case SPRUCE -> TAIGA;
            case ACACIA -> SAVANNA;
            case MANGROVE -> MANGROVE_SWAMP;
            case BIRCH -> BIRCH_FOREST;
            case DARK_OAK -> DARK_FOREST;
            case CHERRY -> CHERRY_GROVE;
            case PALE_OAK -> PALE_GARDEN;
            case JUNGLE -> JUNGLE;
            default -> PLAINS;
        };
    }

    public static Region at(Level level, Point center) {
        if (level == null || center == null) return PLAINS;
        var key = level.getBiome(center.pos()).unwrapKey().orElse(null);
        if (key == null) return PLAINS;
        Region r = IDS.get(key.identifier().getPath());
        return r == null ? of(Timber.at(level, center)) : r;
    }

    public static int choices() {
        return STYLES.length + 1;
    }

    public Region choose(int choice) {
        if (choice <= 0 || choice > STYLES.length || style == STYLES[choice - 1]) return this;
        return STYLES[choice - 1].representative();
    }

    /** Bits 0..7 hold city colour, speed and rotation. Bit 8 is the invalid preview flag. */
    public static int flags(int choice, HouseForm form) {
        return (choice & 15) << 9 | (form.ordinal() & 3) << 13;
    }

    public static int choice(int flags) {
        return flags >>> 9 & 15;
    }

    /** Optional bit, independent of style and rotation. Old placement packets retain ray checks. */
    public static final int FIXED = 1 << 15;

    public static boolean valid(int flags) {
        return choice(flags) < choices() && ((flags & ~FIXED) >>> 13) < HouseForm.values().length;
    }

    public static String label(int choice, Region natural) {
        return choice == 0 ? "Авто · " + natural.style.title : natural.choose(choice).style.title;
    }
}
