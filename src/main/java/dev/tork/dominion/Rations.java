package dev.tork.dominion;

import java.util.List;

/**
 * Pick an actual dish, preserving its identity all the way to the diner. A serving count is a meal
 * forecast, never a currency or a stored resource.
 */
public final class Rations {
    private Rations() {}

    private static final String GRAIN = "minecraft:wheat";
    private static final List<String> MEALS =
            List.of(
                            "apple",
                            "carrot",
                            "baked_potato",
                            "cooked_beef",
                            "cooked_chicken",
                            "cooked_porkchop",
                            "cooked_cod",
                            "cooked_salmon",
                            "cooked_mutton",
                            "cooked_rabbit",
                            "dried_kelp",
                            "melon_slice",
                            "beetroot",
                            "sweet_berries",
                            "glow_berries",
                            "pumpkin_pie",
                            "cookie",
                            "bread")
                    .stream()
                    .map(s -> "minecraft:" + s)
                    .toList();

    public static boolean accepts(String id) {
        return GRAIN.equals(id) || ready(id);
    }

    public static boolean ready(String id) {
        return MEALS.contains(id);
    }

    public static int servings(Cargo stock) {
        int n = stock.get(GRAIN) / 3;
        for (var id : MEALS) n += stock.get(id);
        return n;
    }

    static String take(Cargo stock) {
        for (var id : MEALS)
            if (stock.get(id) > 0) {
                stock.add(id, -1);
                return id;
            }
        if (stock.get(GRAIN) >= 3) {
            stock.add(GRAIN, -3);
            return Good.BREAD.item;
        }
        return "";
    }

    static void eat(Cargo stock, int n) {
        for (int i = 0; i < n; i++) if (take(stock).isEmpty()) break;
    }
}
