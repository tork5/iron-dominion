package dev.tork.dominion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** The proposed id and amount are re-checked against the actual selected stack. */
public record Delivery(int amount, String item) {
    public static Delivery offer(Colony c, ItemStack held) {
        if (!Warehouse.accepted(held)) return null;
        String id = Materials.id(held.getItem());
        boolean coins = id.equals(Good.COIN.item);
        int n =
                Math.min(
                        held.getCount(),
                        c.stock.space(id, Warehouse.pages(c, coins), held.getMaxStackSize()));
        return n <= 0 || id.length() > 256 ? null : new Delivery(n, id);
    }

    public static Delivery provisions(Colony c, ItemStack held) {
        if (!Warehouse.accepted(held)
                || c.crate == null
                || !c.hall().active()
                || c.hall().pending()) return null;
        String id = Materials.id(held.getItem());
        if (!Rations.accepts(id)) return null;
        int n =
                Math.min(
                        held.getCount(),
                        c.provisions.space(id, c.provisions.pages(false), held.getMaxStackSize()));
        return n <= 0 ? null : new Delivery(n, id);
    }

    static String feed(ServerPlayer p, Colony c, Wire.Intent request) {
        var role = c.office(p.getUUID());
        if (role == null
                || role == Colony.Office.OBSERVER
                || p.isSpectator()
                || p.gameMode() == GameType.ADVENTURE
                || !p.isAlive()
                || !Warehouse.nearby(p, c)) return "Пополнить ящик можно в своём городе";
        if (!ProvisionCrate.available(p.level(), c)) return "Проверь ящик припасов в ратуше";
        c.provisions.attach();
        var held = p.getMainHandItem();
        var offer = provisions(c, held);
        if (offer == null || !offer.item.equals(request.extra()) || offer.amount != request.b())
            return "Содержимое руки или ящика изменилось";
        String label = held.getHoverName().getString();
        c.provisions.add(offer.item, offer.amount);
        held.shrink(offer.amount);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        c.log(p.getPlainTextName() + " · в припасы · " + label + " ×" + offer.amount);
        return "";
    }

    public static String donate(ServerPlayer p, Colony c, Wire.Intent request) {
        if (c.office(p.getUUID()) == null
                || c.office(p.getUUID()) == Colony.Office.OBSERVER
                || p.isSpectator()
                || p.gameMode() == GameType.ADVENTURE) return "Нет доступа к складу";
        if (!Warehouse.nearby(p, c)) return "Для поставки вернись в город";
        var held = p.getMainHandItem();
        var offer = offer(c, held);
        if (offer == null || !offer.item.equals(request.extra()) || offer.amount != request.b())
            return "В руке другой предмет или изменилось место на складе";
        if (c.founding() && held.is(Dominion.COIN)) return "Сначала дострой ратушу";
        String label = held.getHoverName().getString();
        c.stock.add(offer.item, offer.amount);
        held.shrink(offer.amount);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        c.log(
                p.getPlainTextName()
                        + " · "
                        + (offer.item.equals(Good.COIN.item) ? "в казну" : "на склад")
                        + " · "
                        + label
                        + " ×"
                        + offer.amount);
        return "";
    }
}
