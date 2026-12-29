package dev.tork.dominion.client;

import dev.tork.dominion.*;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Only explicitly pinned bills are drawn in screen space. Site details stay on the physical board.
 */
final class ConstructionHud {
    private ConstructionHud() {}

    private static final int PAPER = 0xFFEBF0E7,
            SOFT = 0xFFB6C7C4,
            GOLD = 0xFFFFCF84,
            MINT = 0xFF8AEBBF;
    private static final int PANEL = 0xEB101F24, ROW = 0xDA1B3137;

    private record Pin(
            Kind kind, HouseForm form, int plot, boolean order, Map<String, Integer> cost) {}

    private record Line(ItemStack icon, String title, int amount, int carried) {}

    private static UUID city;
    private static Wire.Works arriving;
    private static Pin pin;
    private static List<Wire.Site> sites = List.of();
    private static Map<String, Integer> delivered = Map.of();
    private static final List<Line> lines = new ArrayList<>();
    private static int page, pages = 1;
    private static boolean dirty;

    static void reset() {
        city = null;
        arriving = null;
        pin = null;
        pages = 1;
        page = 0;
        delivered = Map.of();
        sites = List.of();
        lines.clear();
    }

    private static Path file() {
        return FabricLoader.getInstance()
                .getConfigDir()
                .resolve("iron_dominion")
                .resolve("pins")
                .resolve(city + ".json");
    }

    private static void remember() {
        if (city == null) return;
        try {
            var path = file();
            if (pin == null) {
                Files.deleteIfExists(path);
                return;
            }
            Files.createDirectories(path.getParent());
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, DominionData.JSON.toJson(pin));
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            /* Session tracking still works with a read-only config. */
        }
    }

    private static Pin restore() {
        try {
            var path = file();
            if (Files.isRegularFile(path) && Files.size(path) < 65536) {
                var p = DominionData.JSON.fromJson(Files.readString(path), Pin.class);
                if (p != null
                        && p.kind != null
                        && p.form != null
                        && p.cost != null
                        && p.cost.size() <= 512
                        && p.plot >= 0
                        && p.cost.entrySet().stream()
                                .allMatch(
                                        e ->
                                                e.getKey() != null
                                                        && e.getValue() != null
                                                        && e.getValue() > 0)) return p;
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    static boolean pinned(Building b, Kind kind, HouseForm form) {
        if (pin == null) return false;
        if (b != null) return pin.plot == b.id;
        return pin.plot == 0 && pin.kind == kind && (kind != Kind.HOME || pin.form == form);
    }

    static void toggle(Building b, Kind kind, HouseForm form, Map<String, Integer> bill) {
        if (pinned(b, kind, form)) {
            unpin();
            return;
        }
        if (bill == null || bill.isEmpty()) return;
        if (b == null) set(new Pin(kind, form, 0, false, new LinkedHashMap<>(bill)), Map.of());
        else bind(b, bill);
    }

    static boolean hasPin() {
        return pin != null;
    }

    static void unpin() {
        set(null, Map.of());
    }

    static void nextPage() {
        page = (page + 1) % pages;
    }

    private static void bind(Building b, Map<String, Integer> bill) {
        set(
                new Pin(b.kind, b.form, b.id, b.pending(), new LinkedHashMap<>(bill)),
                !b.pending() ? Map.of() : b.sponsored ? b.need : b.supplied);
    }

    private static void set(Pin selected, Map<String, Integer> sent) {
        pin = selected;
        delivered = sent;
        dirty = true;
        page = 0;
        pages = 1;
        remember();
        if (city != null)
            DominionClient.send(new Wire.Intent("pin", pin == null ? 0 : pin.plot, 0, ""));
    }

    static void sync(Wire.View v, Point placed) {
        var c = v.city();
        if (c == null) {
            if (city != null) reset();
            return;
        }
        boolean changed = !c.id.equals(city);
        if (changed) {
            var preview = city == null && pin != null && pin.plot == 0 ? pin : null;
            // On joining an existing world, the compact update may precede the full city view.
            var early = arriving;
            reset();
            city = c.id;
            if (early != null && early.city().equals(city)) sites = early.sites();
            pin = preview == null ? restore() : preview;
            dirty = true;
        }
        if (pin == null) return;
        if (pin.plot == 0) {
            if (placed != null)
                for (var b : c.plots) {
                    if (b.pending()
                            && b.kind == pin.kind
                            && b.origin.equals(placed)
                            && (b.kind != Kind.HOME || pin.form == b.form)) {
                        bind(b, b.need);
                        break;
                    }
                }
            return;
        }
        var b = c.plot(pin.plot);
        if (b == null || b.kind != pin.kind || pin.order && !b.pending()) {
            unpin();
            return;
        }
        if (b.pending() && (!pin.order || !pin.cost.equals(b.need))) bind(b, b.need);
        else {
            if (changed) DominionClient.send(new Wire.Intent("pin", pin.plot, 0, ""));
            if (pin.order) {
                delivered = b.sponsored ? b.need : b.supplied;
                dirty = true;
            }
        }
    }

    static void receive(Wire.Works packet) {
        if (!packet.city().equals(city)) {
            arriving = packet;
            return;
        }
        sites = packet.sites();
        if (pin == null || pin.plot <= 0 || pin.plot != packet.pin()) return;
        if (pin.order && !packet.pending()) {
            unpin();
            return;
        }
        if (packet.pending()) {
            delivered = packet.delivered();
            dirty = true;
            if (!pin.order) {
                // A teammate started the upgrade. Request the exact quote once.
                DominionClient.send("refresh_pin");
            }
        }
    }

    static void refresh(Minecraft mc) {
        lines.clear();
        dirty = false;
        if (pin == null || mc.player == null) return;
        for (var e : pin.cost.entrySet()) {
            int missing = e.getValue() - delivered.getOrDefault(e.getKey(), 0);
            if (missing <= 0) continue;
            var icon = new ItemStack(Materials.item(e.getKey()));
            if (icon.isEmpty()) continue;
            lines.add(
                    new Line(
                            icon,
                            icon.getHoverName().getString(),
                            missing,
                            Materials.available(mc.player, e.getKey())));
        }
    }

    static void draw(GuiGraphicsExtractor g, Minecraft mc, boolean placement, boolean compact) {
        if (mc.gui.hud.isHidden() || mc.level == null || pin == null || compact) return;
        if (dirty) refresh(mc);
        drawPin(g, mc, placement);
    }

    static void boards(
            net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext context) {
        if (!sites.isEmpty()) BoardText.draw(context, sites);
    }

    private static void drawPin(GuiGraphicsExtractor g, Minecraft mc, boolean placement) {
        var font = mc.font;
        int available = g.guiHeight() - (placement ? 147 : 78);
        int n = Math.max(1, Math.min(10, (available - 42) / 17));
        pages = Math.max(1, (lines.size() + n - 1) / n);
        page = Math.min(page, pages - 1);
        int count = Math.min(n, lines.size() - page * n);
        int columns = Math.clamp(g.guiWidth() / 3, 126, 185);
        int x = 5,
                y =
                        Math.max(
                                placement ? 60 : 8,
                                g.guiHeight()
                                        - (placement ? 91 : 58)
                                        - (Math.max(1, count) * 17 + 42));
        int right = x + columns, bottom = y + Math.max(1, count) * 17 + 42;
        g.fill(x, y, right, bottom, PANEL);
        g.fill(x, y, x + 2, y + 15, GOLD);
        String title = pin.kind.title + (pin.plot > 0 ? " №" + pin.plot : " · проект");
        String pager = pages > 1 ? (page + 1) + "/" + pages : "";
        g.text(
                font,
                font.plainSubstrByWidth(title, columns - font.width(pager) - 15),
                x + 6,
                y + 4,
                GOLD,
                false);
        g.text(font, pager, right - 5 - font.width(pager), y + 4, SOFT, false);
        if (count == 0) g.text(font, "Всё передано", x + 7, y + 28, MINT, false);
        else {
            g.text(font, "С собой / осталось", x + 6, y + 16, SOFT, false);
            for (int i = 0; i < count; i++) {
                var l = lines.get(page * n + i);
                int yy = y + 26 + 17 * i;
                if ((i & 1) == 0) g.fill(x + 2, yy, right, yy + 17, ROW);
                g.item(l.icon, x + 4, yy);
                String numbers = l.carried + "/" + l.amount;
                int left = right - 5 - font.width(numbers);
                String label = font.plainSubstrByWidth(l.title, left - x - 26);
                g.text(font, label, x + 22, yy + 5, PAPER, false);
                g.text(font, numbers, left, yy + 5, l.carried >= l.amount ? MINT : GOLD, false);
            }
        }
        String controls =
                (pages > 1 ? DominionClient.label(DominionClient.page) + " ›   " : "")
                        + DominionClient.label(DominionClient.pin)
                        + " снять";
        g.text(
                font,
                font.plainSubstrByWidth(controls, columns - 9),
                x + 6,
                bottom - 11,
                SOFT,
                false);
    }
}
