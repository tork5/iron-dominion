package dev.tork.dominion;

import static dev.tork.dominion.Good.*;

import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * Item piles used by the town inventory, vault and orders. Each saved slot stores one exact
 * registry id and count. Only plain items can enter these stores. Player equipment and custom
 * stacks stay in their ordinary containers.
 */
public final class Cargo {
    private static final int CAP = 1_000_000;

    private static final class Pile {
        String item;
        int count;
        transient ItemStack live;

        Pile(String item, int count) {
            this.item = item;
            this.count = count;
        }

        void change(int n) {
            count = n;
            if (live != null) live.setCount(n);
        }

        ItemStack stack() {
            if (live == null) live = new ItemStack(Materials.item(item), count);
            return live;
        }
    }

    private final TreeMap<Integer, Pile> slots = new TreeMap<>();
    private final TreeMap<Integer, Pile> vault = new TreeMap<>();

    /** Only the reader for worlds created before 0.8 sees this field. */
    private EnumMap<Good, Integer> amounts;

    private transient Wallet wallet;
    private transient boolean live;
    private transient Map<String, Integer> totals;

    interface Wallet {
        int count();

        boolean debit(int n);
    }

    void wallet(Wallet source) {
        wallet = source;
    }

    public int availableCoins() {
        return get(COIN) + (wallet == null ? 0 : wallet.count());
    }

    boolean migrate() {
        if (amounts == null) return false;
        var old = amounts;
        amounts = null;
        old.forEach(
                (g, n) -> {
                    if (n != null && n > 0) add(g, n);
                });
        return true;
    }

    /**
     * The world-owned inventory can use a modded stack limit. Bills in tests and recipes need no
     * item registry and remain valid with the normal stack size.
     */
    void attach() {
        migrate();
        if (live) return;
        live = true;
        for (var bins : List.of(slots, vault)) {
            var excess = new LinkedHashMap<String, Integer>();
            for (var p : bins.values()) {
                var stack = p.stack();
                if (stack.isEmpty()) continue; // Keep a missing mod's slot intact.
                int max = stack.getMaxStackSize();
                if (p.count > max) {
                    excess.merge(p.item, p.count - max, Integer::sum);
                    p.change(max);
                }
            }
            totals = null;
            excess.forEach(this::add);
        }
    }

    private TreeMap<Integer, Pile> forItem(String id) {
        return COIN.item.equals(id) ? vault : slots;
    }

    private TreeMap<Integer, Pile> section(boolean cash) {
        migrate();
        return cash ? vault : slots;
    }

    private Map<String, Integer> counts() {
        migrate();
        if (totals == null) {
            totals = new LinkedHashMap<>();
            for (var bins : List.of(slots, vault))
                for (var p : bins.values())
                    if (p.count > 0) totals.merge(p.item, p.count, Integer::sum);
        }
        return totals;
    }

    public Map<String, Integer> manifest() {
        return Collections.unmodifiableMap(counts());
    }

    public int get(String item) {
        return counts().getOrDefault(item, 0);
    }

    public int get(Good good) {
        return get(good.item);
    }

    public int used(boolean cash) {
        return section(cash).size();
    }

    public int pages(boolean cash) {
        var bins = section(cash);
        return bins.isEmpty() ? 1 : bins.lastKey() / 54 + 1;
    }

    /**
     * Count only empty cells or room in a matching stack. A spruce log cannot use the spare space
     * in a stack of oak logs, even in a full warehouse.
     */
    int space(String id, int pages, int max) {
        var bins = section(COIN.item.equals(id));
        long free = Math.max(0, 54L * pages - bins.size()) * max;
        for (var pile : bins.values())
            if (id.equals(pile.item)) free += Math.max(0, max - pile.count);
        return (int) Math.clamp(free, 0L, (long) CAP - get(id));
    }

    int space(Good good, int pages) {
        int max = 64;
        if (live) {
            var item = Materials.item(good.item);
            if (item == net.minecraft.world.item.Items.AIR) return 0;
            max = new ItemStack(item).getMaxStackSize();
        }
        return space(good.item, pages, max);
    }

    /** Container access uses the very same stacks as the simulation. */
    ItemStack slot(boolean cash, int index) {
        var entry = section(cash).get(index);
        return entry == null ? ItemStack.EMPTY : entry.stack();
    }

    boolean missing(boolean cash, int index) {
        var entry = section(cash).get(index);
        return entry != null
                && entry.stack().isEmpty()
                && entry.count > 0
                && Materials.item(entry.item) == net.minecraft.world.item.Items.AIR;
    }

    void slot(boolean cash, int index, ItemStack stack) {
        var bins = section(cash);
        if (missing(cash, index)) return;
        if (stack.isEmpty()) bins.remove(index);
        else {
            var entry = new Pile(Materials.id(stack.getItem()), stack.getCount());
            entry.live = stack;
            bins.put(index, entry);
        }
        totals = null;
    }

    void changed(boolean cash, int page) {
        var bins = section(cash).subMap(page * 54, true, page * 54 + 54, false);
        for (var it = bins.values().iterator(); it.hasNext(); ) {
            var p = it.next();
            if (p.live == null || p.live.getCount() == p.count) continue;
            if (p.live.isEmpty() && Materials.item(p.item) == net.minecraft.world.item.Items.AIR)
                continue;
            p.count = p.live.getCount();
            if (p.count == 0) it.remove();
            totals = null;
        }
    }

    public Cargo add(Good good, int amount) {
        return add(good.item, amount);
    }

    public Cargo add(String id, int amount) {
        if (amount == 0) return this;
        int was = get(id);
        int target = Math.clamp((long) was + amount, 0, CAP);
        if (target == was) return this;
        var bins = forItem(id);
        if (target < was) {
            int left = was - target;
            for (var it = bins.descendingMap().values().iterator(); it.hasNext() && left > 0; ) {
                var pile = it.next();
                if (!id.equals(pile.item)) continue;
                int n = Math.min(left, pile.count);
                pile.change(pile.count - n);
                left -= n;
                if (pile.count == 0) it.remove();
            }
        } else {
            int left = target - was;
            int max = 64;
            if (live) {
                var item = Materials.item(id);
                if (item != net.minecraft.world.item.Items.AIR)
                    max = new ItemStack(item).getMaxStackSize();
            }
            max = Math.max(1, max);
            for (var p : bins.values()) {
                if (!id.equals(p.item) || p.count >= max) continue;
                int n = Math.min(left, max - p.count);
                p.change(p.count + n);
                left -= n;
                if (left == 0) break;
            }
            for (int index = 0; left > 0; index++) {
                if (bins.containsKey(index)) continue;
                var pile = new Pile(id, Math.min(left, max));
                if (live) pile.stack();
                bins.put(index, pile);
                left -= pile.count;
            }
        }
        if (target == 0) totals.remove(id);
        else totals.put(id, target);
        return this;
    }

    public Cargo add(Cargo other) {
        new LinkedHashMap<>(other.counts()).forEach(this::add);
        return this;
    }

    public Cargo scale(double factor) {
        var c = new Cargo();
        counts().forEach((id, n) -> c.add(id, (int) Math.ceil(n * factor)));
        return c;
    }

    private int available(String id) {
        return id.equals(COIN.item) ? availableCoins() : get(id);
    }

    public boolean covers(Cargo cost) {
        for (var line : cost.counts().entrySet())
            if (available(line.getKey()) < line.getValue()) return false;
        return true;
    }

    /** Check every line before touching either the player's wallet or a town slot. */
    public boolean spend(Cargo cost) {
        if (!covers(cost)) return false;
        int fromPocket = Math.max(0, cost.get(COIN) - get(COIN));
        if (fromPocket > 0 && (wallet == null || !wallet.debit(fromPocket))) return false;
        cost.counts().forEach((id, n) -> add(id, -n));
        return true;
    }

    public String shortage(Cargo cost) {
        var c = new Cargo();
        cost.counts().forEach((id, n) -> c.add(id, Math.max(0, n - available(id))));
        return c.label();
    }

    public static String title(String id) {
        var exact = Good.exact(id);
        if (exact != null) return exact.title;
        return switch (id) {
            case "minecraft:stone" -> "Камень";
            case "minecraft:oak_planks" -> "Дубовые доски";
            case "minecraft:dirt" -> "Земля";
            case "minecraft:end_stone" -> "Эндерняк";
            default -> id;
        };
    }

    public String label() {
        var s = new StringJoiner("   ");
        counts().forEach(
                        (id, n) -> {
                            if (n > 0) s.add(title(id) + " ×" + n);
                        });
        return s.toString();
    }

    public static Cargo build(Kind k, int tier) {
        if (k == Kind.HALL)
            return tier == 1
                    ? new Cargo()
                    : supplies(21 * tier, 15 * tier, Math.max(0, tier - 2) * 9);
        return supplies(k.wood, k.stone, k.steel)
                .scale(1 + (tier - 1) * .45)
                .add(STEEL, Math.max(0, tier - 2) * 3);
    }

    public static Cargo supplies(int w, int s, int m) {
        return new Cargo().add(WOOD, w).add(STONE, s).add(STEEL, m);
    }
}
