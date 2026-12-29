package dev.tork.dominion;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

import java.util.*;

/**
 * Each chest page views the same town-owned slots used by the server simulation. The hall and the
 * depot keep their ordinary barrel inventories separate, including anything a player left inside
 * before the update.
 */
public final class Warehouse implements Container {
    private final ServerLevel level;
    private final Colony town;
    private final boolean cash, pantry;
    private final Cargo goods;
    private final int page;

    private Warehouse(ServerLevel level, Colony town, boolean cash, int page) {
        this(level, town, cash, page, false);
    }

    private Warehouse(ServerLevel level, Colony town, boolean cash, int page, boolean pantry) {
        this.level = level;
        this.town = town;
        this.cash = cash;
        this.page = page;
        this.pantry = pantry;
        goods = pantry ? town.provisions : town.stock;
        goods.attach();
    }

    public static boolean accepted(ItemStack stack) {
        return Materials.plain(stack)
                && stack.getMaxStackSize() > 1
                && !stack.has(DataComponents.CONTAINER)
                && !stack.has(DataComponents.BUNDLE_CONTENTS)
                && !stack.has(DataComponents.BLOCK_ENTITY_DATA);
    }

    public static boolean nearby(Player player, Colony c) {
        return player.level().dimension() == Level.OVERWORLD
                && new Point(player.blockPosition()).distance(c.hall().origin) <= c.radius();
    }

    private static boolean allowed(ServerPlayer player, Colony c) {
        var role = c.office(player.getUUID());
        return role != null
                && role.manage()
                && !player.isSpectator()
                && player.gameMode() != GameType.ADVENTURE
                && player.isAlive()
                && nearby(player, c);
    }

    public static int pages(Colony c, boolean cash) {
        return Math.max(c.stock.pages(cash), cash ? 1 : 1 + c.level(Kind.STORE));
    }

    static String open(ServerPlayer player, Colony c, boolean cash, int page) {
        if (!allowed(player, c))
            return "Открывать запасы могут глава и управляющий в границах города";
        if (cash && c.founding()) return "Казна откроется после завершения ратуши";
        if (page < 0 || page >= pages(c, cash)) return "Страница недоступна";
        var which = cash ? "Ратуша · Казна" : c.level(Kind.STORE) > 0 ? "Склад" : "Запасы ратуши";
        var bin = new Warehouse(player.level(), c, cash, page);
        String title = which + (pages(c, cash) > 1 ? "  " + (page + 1) + "/" + pages(c, cash) : "");
        if (player.openMenu(
                        new SimpleMenuProvider(
                                (id, inv, p) -> new Menu(id, inv, bin), Component.literal(title)))
                .isEmpty()) return "Закрой другое хранилище";
        player.sendOverlayMessage(
                Component.literal(
                        cash
                                ? "Сюда кладут монеты. Их можно забрать."
                                : "Shift + клик · перенос стопки. Только обычные предметы без"
                                      + " особых свойств."));
        return "";
    }

    static Warehouse pantry(ServerLevel w, Colony c) {
        return ProvisionCrate.available(w, c) ? new Warehouse(w, c, false, 0, true) : null;
    }

    static String openPantry(ServerPlayer player, Colony c, int page) {
        if (!allowed(player, c)) return "Доступно главе и управляющему в границах города";
        if (!ProvisionCrate.available(player.level(), c))
            return c.hall().pending()
                    ? "Дождись завершения ратуши"
                    : "Проверь место у бочки и верстака в ратуше";
        c.provisions.attach();
        int pages = c.provisions.pages(false);
        if (page < 0 || page >= pages) return "Страница недоступна";
        var crate = new Warehouse(player.level(), c, false, page, true);
        String title =
                "Ратуша · Ящик припасов" + (pages > 1 ? "  " + (page + 1) + "/" + pages : "");
        if (player.openMenu(
                        new SimpleMenuProvider(
                                (id, inv, p) -> new Menu(id, inv, crate), Component.literal(title)))
                .isEmpty()) return "Закрой другое хранилище";
        player.sendOverlayMessage(
                Component.literal(
                        "Припасы · готовая еда или пшеница по 3 шт. Зажми Shift для переноса."));
        return "";
    }

    static InteractionResult interact(
            Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND
                || !player.isShiftKeyDown()
                || !level.getBlockState(hit.getBlockPos()).is(Blocks.BARREL)
                || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
        var city = DominionData.get(p.level().getServer()).member(p.getUUID());
        if (city == null || !nearby(player, city)) return InteractionResult.PASS;
        for (var b : city.plots) {
            if ((b.kind != Kind.HALL && b.kind != Kind.STORE)
                    || !b.active()
                    || b.bin == null
                    || !b.bin.pos().equals(hit.getBlockPos())) continue;
            var why = open(p, city, b.kind == Kind.HALL, 0);
            if (!why.isEmpty()) p.sendOverlayMessage(Component.literal(why));
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.PASS;
    }

    private static final class Menu extends ChestMenu {
        Menu(int id, Inventory inv, Warehouse box) {
            super(MenuType.GENERIC_9x6, id, inv, box, 6);
        }

        @Override
        protected Slot addSlot(Slot s) {
            if (!(s.container instanceof Warehouse box)) return super.addSlot(s);
            return super.addSlot(
                    new Slot(box, s.getContainerSlot(), s.x, s.y, s.getSection()) {
                        @Override
                        public boolean mayPlace(ItemStack stack) {
                            return box.canPlaceItem(getContainerSlot(), stack);
                        }

                        @Override
                        public boolean mayPickup(Player p) {
                            return box.stillValid(p);
                        }
                    });
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            if (!stillValid(player) || slot < 0 || slot >= slots.size()) return ItemStack.EMPTY;
            if (slot >= 54) {
                var stack = slots.get(slot).getItem();
                var box = (Warehouse) getContainer();
                if (!box.matches(stack)) return ItemStack.EMPTY;
            }
            return super.quickMoveStack(player, slot);
        }
    }

    private boolean matches(ItemStack stack) {
        return accepted(stack)
                && (pantry
                        ? Rations.accepts(Materials.id(stack.getItem()))
                        : stack.is(Dominion.COIN) == cash);
    }

    private int index(int i) {
        return Math.addExact(54 * page, i);
    }

    @Override
    public boolean canPlaceItem(int i, ItemStack stack) {
        return i >= 0 && i < 54 && !goods.missing(cash, index(i)) && matches(stack);
    }

    @Override
    public boolean stillValid(Player player) {
        return player instanceof ServerPlayer p
                && p.level() == level
                && allowed(p, town)
                && (!pantry || ProvisionCrate.available(level, town))
                && DominionData.get(level.getServer()).member(p.getUUID()) == town;
    }

    @Override
    public int getContainerSize() {
        return 54;
    }

    @Override
    public boolean isEmpty() {
        for (int i = 0; i < 54; i++) if (!getItem(i).isEmpty()) return false;
        return true;
    }

    @Override
    public ItemStack getItem(int i) {
        return i < 0 || i >= 54 ? ItemStack.EMPTY : goods.slot(cash, index(i));
    }

    @Override
    public ItemStack removeItem(int i, int n) {
        var stack = getItem(i);
        if (n <= 0 || stack.isEmpty()) return ItemStack.EMPTY;
        var result = stack.split(n);
        setChanged();
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int i) {
        var stack = getItem(i);
        if (!stack.isEmpty()) setItem(i, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int i, ItemStack stack) {
        if (i < 0 || i >= 54 || !stack.isEmpty() && !canPlaceItem(i, stack)) return;
        goods.slot(cash, index(i), stack);
        setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return 1000;
    }

    @Override
    public void setChanged() {
        goods.changed(cash, page);
        DominionData.get(level.getServer()).setDirty();
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < 54; i++) goods.slot(cash, index(i), ItemStack.EMPTY);
        setChanged();
    }

    public static int pocket(Player p) {
        if (p == null || p.isSpectator()) return 0;
        int n = 0;
        for (var stack : p.getInventory().getNonEquipmentItems())
            if (coin(stack)) n += stack.getCount();
        var off = p.getOffhandItem();
        if (coin(off)) n += off.getCount();
        return n;
    }

    private static boolean coin(ItemStack stack) {
        return stack.is(Dominion.COIN) && Materials.plain(stack);
    }

    // Install only for the duration of a command. Automatic payroll, attacks and
    // food consumption never get access to a player inventory.
    public static void payer(Colony c, Player p) {
        if (c == null) return;
        c.stock.wallet(
                p == null
                        ? null
                        : new Cargo.Wallet() {
                            @Override
                            public int count() {
                                return pocket(p);
                            }

                            @Override
                            public boolean debit(int n) {
                                if (!(p instanceof ServerPlayer player) || n < 0 || pocket(p) < n)
                                    return false;
                                for (var stack : p.getInventory().getNonEquipmentItems()) {
                                    if (n == 0) break;
                                    if (!coin(stack)) continue;
                                    int taken = Math.min(n, stack.getCount());
                                    stack.shrink(taken);
                                    n -= taken;
                                }
                                if (n > 0) p.getOffhandItem().shrink(n);
                                p.getInventory().setChanged();
                                player.containerMenu.broadcastChanges();
                                player.sendOverlayMessage(
                                        Component.literal(
                                                "Оплата монетами · в кармане " + pocket(p)));
                                return true;
                            }
                        });
    }

    static String withdraw(ServerPlayer player, Colony c, String id, int requested) {
        if (!allowed(player, c)) return "Для выдачи нужен глава или управляющий в городе";
        if (Good.COIN.item.equals(id) && c.founding()) return "Сначала дострой ратушу";
        if (requested <= 0 || requested > 1000) return "Неверное количество";
        var stock = c.stock;
        int n = Math.min(requested, stock.get(id));
        if (n <= 0) return "Запас уже забрали";
        var item = Materials.item(id);
        if (item == Items.AIR) return "Предмет недоступен. Проверь состав сборки.";
        var stack = new ItemStack(item);
        n = Math.min(n, stack.getMaxStackSize());
        stack.setCount(n);
        var inv = player.getInventory();
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (int i = 0; i < inv.getNonEquipmentItems().size() && !stack.isEmpty(); i++) {
                var held = inv.getItem(i);
                if (pass == 0) {
                    if (!ItemStack.isSameItemSameComponents(held, stack)) continue;
                    int move = Math.min(stack.getCount(), held.getMaxStackSize() - held.getCount());
                    if (move > 0) {
                        held.grow(move);
                        stack.shrink(move);
                    }
                } else if (held.isEmpty()) inv.setItem(i, stack.split(stack.getCount()));
            }
        }
        int given = n - stack.getCount();
        if (given <= 0) return "Освободи место в инвентаре";
        stock.add(id, -given);
        player.getInventory().setChanged();
        c.log(player.getPlainTextName() + " забирает · " + Cargo.title(id) + " ×" + given);
        return "";
    }

    static String supply(ServerPlayer player, Colony c, Building b) {
        if (!allowed(player, c)) return "Для выдачи нужен глава или управляющий в городе";
        if (b == null
                || !b.detailed
                || !b.pending()
                || b.sponsored
                || b.delivery != Operations.DeliveryStage.WAITING)
            return "Активная смета не найдена";
        int provided = 0;
        for (var e : b.need.entrySet()) {
            var id = e.getKey();
            int left = Math.max(0, e.getValue() - b.supplied.getOrDefault(id, 0));
            int n = Math.min(c.stock.get(id), left);
            if (n <= 0) continue;
            c.stock.add(id, -n);
            b.supplied.merge(id, n, Integer::sum);
            provided += n;
        }
        if (provided == 0) return "На складе нет нужных предметов. Проверь вид и породу.";
        b.issue =
                b.remaining() == 0
                        ? "Заказ собран · ждём доставки"
                        : "Не хватает " + b.remaining() + " шт.";
        c.log(
                player.getPlainTextName()
                        + " · со склада на стройку «"
                        + b.kind.title
                        + "» передано "
                        + provided);
        return "";
    }
}
