package dev.tork.dominion.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.tork.dominion.*;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

public final class DominionClient implements ClientModInitializer {
    static KeyMapping tablet, rotate, exit, fire, search, coordinates, pin, page;
    private static final SiteFinder sites = new SiteFinder();
    private static Wire.View state;
    static Runnable refreshCatalogue = () -> {};

    static boolean traditional() {
        return state != null && state.traditional();
    }

    static Colony viewedCity() {
        return state == null ? null : state.city();
    }

    private static Kind blueprint;
    private static boolean expansion, watching;
    private static int styleChoice;
    private static HouseForm home = HouseForm.SQUARE;
    private static java.util.List<Architecture.Voxel> lastDesign;
    private static java.util.List<java.util.Map.Entry<String, Integer>> shopping =
            java.util.List.of();
    private static int cost, fill, lastFill;

    private static int bits() {
        return CityColor.encode(turn, color, speedIndex)
                | Region.flags(styleChoice, home)
                | (fixed == null ? 0 : Region.FIXED);
    }

    private static int turn, color, speedIndex, time, confirm, previousBits;
    private static String name = "";
    private static Point target, origin, committed, fixed;
    private static int moveMask, repeatAt;
    private static String worldOrder, worldExtra;
    private static int worldA, worldB;
    private static Point corner, quoted;
    private static String quote = "";

    private record Shared(Wire.Preview data, int expires) {}

    private static final java.util.Map<java.util.UUID, Shared> guests =
            new java.util.LinkedHashMap<>();
    private static Wire.Intent sentPreview;
    private static int previewTick;

    private static void receivePreview(Wire.Preview v) {
        if (v.kind() < 0) {
            guests.remove(v.owner());
            Ghost.remove(v.owner());
            return;
        }
        if (v.kind() >= Kind.values().length
                || v.region() >= Region.values().length
                || v.form() >= HouseForm.values().length
                || v.turn() > 3
                || v.color() > 15) return;
        if (!guests.containsKey(v.owner()) && guests.size() >= 12) return;
        guests.put(v.owner(), new Shared(v, time + 34));
    }

    private static Region style(Minecraft mc) {
        return state == null || state.city() == null || blueprint == Kind.HALL
                ? Region.at(
                                mc.level,
                                origin == null ? new Point(mc.player.blockPosition()) : origin)
                        .choose(styleChoice)
                : state.city().hall().district();
    }

    private static void syncPlans(Minecraft mc, boolean free) {
        guests.entrySet()
                .removeIf(
                        e -> {
                            if (time < e.getValue().expires()) return false;
                            Ghost.remove(e.getKey());
                            return true;
                        });
        if (mc.level.dimension() != Level.OVERWORLD) {
            guests.clear();
            Ghost.clear();
        }
        if (!free
                || blueprint == null
                || origin == null
                || mc.level.dimension() != Level.OVERWORLD) {
            if (sentPreview != null) {
                send(new Wire.Intent("preview", -1, 0, ""));
                sentPreview = null;
            }
        } else if (time - previewTick >= 4) {
            var packet =
                    new Wire.Intent(
                            "preview",
                            blueprint.ordinal(),
                            bits() | (reason.isEmpty() ? 0 : 256),
                            "",
                            origin.pos());
            if (time - previewTick >= 16 || !packet.equals(sentPreview)) {
                send(packet);
                sentPreview = packet;
                previewTick = time;
            }
        }
        if (!free || time % 5 != 0) return;
        for (var peer : guests.values()) {
            var v = peer.data();
            border(
                    mc,
                    Kind.values()[v.kind()],
                    new Point(v.origin()),
                    v.turn(),
                    HouseForm.values()[v.form()],
                    v.valid(),
                    true);
        }
        if (worldOrder != null && (worldOrder.equals("zone") || worldOrder.equals("terrain"))) {
            var aim = Construction.aim(mc.player, reach());
            if (aim != null) markArea(mc, corner == null ? aim : corner, aim);
        }
    }

    private static void renderPlans(
            net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null
                || mc.player == null
                || mc.gui.screen() != null && !(mc.gui.screen() instanceof SiteCoordinates)
                || mc.level.dimension() != Level.OVERWORLD) return;
        ConstructionHud.boards(context);
        if (blueprint != null && origin != null && mc.level.isLoaded(origin.pos()))
            Ghost.draw(
                    context,
                    mc.player.getUUID(),
                    blueprint,
                    origin.pos(),
                    turn,
                    color,
                    style(mc),
                    home,
                    1,
                    false,
                    reason.isEmpty(),
                    null);
        for (var peer : guests.values()) {
            var v = peer.data();
            Ghost.draw(
                    context,
                    v.owner(),
                    Kind.values()[v.kind()],
                    v.origin(),
                    v.turn(),
                    v.color(),
                    Region.values()[v.region()],
                    HouseForm.values()[v.form()],
                    1,
                    true,
                    v.valid(),
                    null);
        }
        if (blueprint == null
                && worldOrder == null
                && mc.player.isShiftKeyDown()
                && state != null
                && state.city() != null) {
            var c = state.city();
            var b = c.current();
            if (b != null && b.origin.distance(new Point(mc.player.blockPosition())) <= 22)
                Ghost.draw(
                        context,
                        mc.player.getUUID(),
                        b.kind,
                        b.origin.pos(),
                        b.turn,
                        c.color,
                        b.district(),
                        b.form,
                        b.target,
                        false,
                        true,
                        b);
        }
    }

    static void target(String action, int a, int b, String extra) {
        worldOrder = action;
        worldA = a;
        worldB = b;
        worldExtra = extra;
        corner = null;
        quoted = null;
        quote = "";
        confirm = 0;
        blueprint = null;
        Minecraft.getInstance().gui.setScreen(null);
    }

    private static int reach() {
        var player = Minecraft.getInstance().player;
        return player != null
                        && player.isSpectator()
                        && state != null
                        && state.city() != null
                        && state.city().civic.overhead
                ? 64
                : 16;
    }

    private static String reason = "";
    private static final String[] DIR = {"Юг", "Запад", "Север", "Восток"};

    static KeyMapping key(String name, int code, KeyMapping.Category cat) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.iron_dominion." + name, code, cat));
    }

    @Override
    public void onInitializeClient() {
        ForgedModel.register();
        EngineSound.register();
        PackKeys.register();
        EquipmentHints.register();
        LanCoop.register();
        CreativeCatalogue.register();
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.BEFORE_GIZMOS.register(
                ctx -> ghost());
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.COLLECT_SUBMITS
                .register(DominionClient::renderPlans);
        ClientPlayNetworking.registerGlobalReceiver(
                Wire.Preview.TYPE, (v, ctx) -> receivePreview(v));
        var registry = net.minecraft.client.core.registries.BuiltInClientRegistries.ENTITY_RENDERER;
        UniformRenderer.register();
        EntityRenderers.register(registry, Dominion.CITIZEN, CitizenRenderer::new);
        EntityRenderers.register(registry, Dominion.TANK, c -> new MachineRenderer(c, false));
        EntityRenderers.register(registry, Dominion.HELICOPTER, c -> new MachineRenderer(c, true));
        var cat = KeyMapping.Category.register(Dominion.id("controls"));
        tablet = key("tablet", InputConstants.KEY_B, cat);
        rotate = key("rotate", InputConstants.KEY_R, cat);
        exit = key("cancel", InputConstants.KEY_X, cat);
        fire = key("fire", InputConstants.KEY_V, cat);
        search = key("search", InputConstants.KEY_G, cat);
        coordinates = key("coordinates", InputConstants.KEY_J, cat);
        pin = key("pin", InputConstants.KEY_HOME, cat);
        page = key("page", InputConstants.KEY_END, cat);
        BlueprintKeys.register(cat);
        ClientPlayNetworking.registerGlobalReceiver(
                Wire.Works.TYPE, (pkt, context) -> ConstructionHud.receive(pkt));
        ClientPlayNetworking.registerGlobalReceiver(
                Wire.Snapshot.TYPE, (pkt, context) -> accept(pkt));
        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, mc) -> {
                    sites.reset();
                    watching = false;
                    ConstructionHud.reset();
                    committed = null;
                    fixed = null;
                    moveMask = 0;
                    styleChoice = 0;
                    home = HouseForm.SQUARE;
                    lastDesign = null;
                    CreativeCatalogue.disconnect(mc);
                    state = null;
                    guests.clear();
                    sentPreview = null;
                    previewTick = 0;
                    Ghost.clear();
                    blueprint = null;
                    target = null;
                    origin = null;
                    confirm = 0;
                    previousBits = 0;
                    worldOrder = null;
                    corner = null;
                    name = "";
                });
        ClientTickEvents.END_CLIENT_TICK.register(DominionClient::tick);
        HudElementRegistry.addLast(Dominion.id("orders"), DominionClient::hud);
    }

    static void send(Wire.Intent i) {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() == null) return;
        if (ClientPlayNetworking.canSend(Wire.Intent.TYPE)) {
            var city = state == null ? null : state.city();
            ClientPlayNetworking.send(
                    new Wire.Intent(
                            i.action(),
                            i.a(),
                            i.b(),
                            i.extra(),
                            i.block(),
                            city == null ? null : city.id));
        } else if (mc.player != null)
            mc.player.sendOverlayMessage(Component.literal("На сервере нужен мод Iron Dominion"));
    }

    static void send(String action) {
        send(new Wire.Intent(action));
    }

    static String label(KeyMapping key) {
        String text = key.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT);
        String id = key.saveString();
        if (id.length() == 14
                && id.startsWith("key.keyboard.")
                && Character.isLetter(id.charAt(13))) {
            String latin = id.substring(id.length() - 1).toUpperCase(java.util.Locale.ROOT);
            if (!latin.equals(text) && text.length() == 1) return latin + "/" + text;
        }
        return text;
    }

    private static void accept(Wire.Snapshot pkt) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        var old = state == null ? null : state.city();
        state = DominionData.JSON.fromJson(pkt.data(), Wire.View.class);
        CreativeCatalogue.refresh(mc, traditional());
        if (old != null && (state.city() == null || !old.id.equals(state.city().id))) {
            sites.reset();
            blueprint = null;
            worldOrder = null;
            corner = null;
            confirm = 0;
        }
        refreshCatalogue.run();
        String event = state.event();
        boolean placed =
                event.equals("placed") || event.equals("founded") || event.equals("town_founded");
        ConstructionHud.sync(state, placed ? committed : null);
        if (placed || event.equals("error")) committed = null;
        if (placed) {
            fixed = null;
            blueprint = null;
            confirm = 0;
            mc.player.sendOverlayMessage(
                    Component.literal(
                            (event.equals("founded") || event.equals("town_founded"))
                                    ? "Участок ратуши · " + label(tablet) + " → Жители → Строитель"
                                    : "Задание добавлено в очередь"));
        }
        if (event.equals("quote")) {
            confirm = 0;
            quote = state.message();
            if (mc.gui.screen() == null) mc.player.sendOverlayMessage(Component.literal(quote));
        }
        if (event.equals("error")) {
            quoted = null;
            quote = "";
            confirm = 0;
            if (mc.gui.screen() == null && !state.message().isEmpty())
                mc.player.sendOverlayMessage(Component.literal(state.message()));
        }
        if (event.equals("updated") && worldOrder != null && confirm > time) {
            worldOrder = null;
            corner = null;
            confirm = 0;
            mc.player.sendOverlayMessage(Component.literal("Распоряжение принято"));
        }
        if (event.startsWith("resident:") && state.city() != null) {
            int id = Integer.parseInt(event.substring(9));
            if (state.city().person(id) != null) {
                blueprint = null;
                worldOrder = null;
                mc.gui.setScreen(new ResidentScreen(null, state, id, 0, 0));
            }
        } else if (mc.gui.screen() instanceof ResidentScreen dossier) dossier.update(state);
        else if (mc.gui.screen() instanceof Tablet ui) ui.updateState(state);
        else if (event.equals("open")
                || event.startsWith("board:")
                || event.startsWith("person:")
                || event.startsWith("plan:")) {
            blueprint = null;
            mc.gui.setScreen(new Tablet(state));
        }
    }

    static void place(Kind k, String cityName, int accent, int pace) {
        place(k, cityName, accent, pace, 0, HouseForm.SQUARE);
    }

    static void place(
            Kind k, String cityName, int accent, int pace, int choice, HouseForm selected) {
        place(k, cityName, accent, pace, false, choice, selected);
    }

    static void foundTown(String name, int color, int speed) {
        place(
                Kind.HALL,
                name,
                color,
                speed == 6 ? 2 : speed == 3 ? 1 : 0,
                true,
                0,
                HouseForm.SQUARE);
    }

    private static void place(
            Kind k,
            String cityName,
            int accent,
            int pace,
            boolean newTown,
            int choice,
            HouseForm selected) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.player.getVehicle() != null) {
            mc.player.sendOverlayMessage(Component.literal("Сначала выйди из транспорта"));
            return;
        }
        sites.reset();
        worldOrder = null;
        corner = null;
        blueprint = k;
        fixed = null;
        moveMask = 0;
        styleChoice = k == Kind.HALL ? choice : 0;
        home = k == Kind.HOME ? selected : HouseForm.SQUARE;
        expansion = newTown;
        target = null;
        origin = null;
        name = cityName;
        color = accent;
        speedIndex = pace;
        confirm = 0;
        turn = (Math.round(mc.player.getYRot() / 90f) + 2) & 3;
        mc.gui.setScreen(null);
        assess(mc);
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        time++;
        boolean free = mc.gui.screen() == null && mc.player.isAlive();
        boolean editing = mc.gui.screen() instanceof SiteCoordinates;
        if (editing && (blueprint == null || !mc.player.isAlive())) {
            mc.gui.setScreen(null);
            editing = false;
        }
        boolean wants =
                editing
                        || mc.gui.screen() instanceof ResidentScreen
                        || mc.gui.screen() instanceof Tablet
                        || (free
                                && state != null
                                && state.city() != null
                                && (blueprint != null
                                        || worldOrder != null
                                        || mc.player.isShiftKeyDown()
                                        || mc.player.isHolding(Dominion.LEDGER)));
        if (wants && (!watching || time % 80 == 0)) send("watch");
        if (watching && !wants) send("close");
        watching = wants;
        if (mc.player.getVehicle() instanceof Machine) {
            blueprint = null;
            var o = mc.options;
            int bits =
                    free
                            ? (o.keyUp.isDown() ? 1 : 0)
                                    | (o.keyDown.isDown() ? 2 : 0)
                                    | (o.keyLeft.isDown() ? 4 : 0)
                                    | (o.keyRight.isDown() ? 8 : 0)
                                    | (o.keyJump.isDown() ? 16 : 0)
                                    | (exit.isDown() ? 32 : 0)
                                    | (fire.isDown() ? 64 : 0)
                            : 0;
            if (time % 3 == 0 || bits != previousBits) send(new Wire.Intent("drive", bits, 0, ""));
            previousBits = bits;
        }
        while (fire.consumeClick()) {}
        if (ConstructionHud.hasPin() && time % 5 == 0) ConstructionHud.refresh(mc);
        while (page.consumeClick()) if (free) ConstructionHud.nextPage();
        while (pin.consumeClick())
            if (free) {
                if (blueprint != null) {
                    assess(mc);
                    var bill =
                            Materials.list(
                                    Architecture.plan(
                                            blueprint, 1, turn, false, color, style(mc), home));
                    if (fill > 0) bill.merge("minecraft:cobblestone", fill, Integer::sum);
                    ConstructionHud.toggle(null, blueprint, home, bill);
                } else if (ConstructionHud.hasPin()) ConstructionHud.unpin();
                else
                    mc.player.sendOverlayMessage(
                            Component.literal("Открой смету в планшете или выбери чертёж"));
            }
        while (coordinates.consumeClick())
            if (free && blueprint != null && confirm <= time) {
                var at = centre(mc);
                mc.gui.setScreen(new SiteCoordinates(fixed, at));
                free = false;
                editing = true;
            }
        int shifts = BlueprintKeys.pressed();
        if (free && blueprint != null && confirm <= time) nudge(mc, shifts);
        else moveMask = 0;
        while (search.consumeClick())
            if (free && blueprint != null) {
                fixed = null;
                assess(mc);
                sites.scan(mc.player);
            }
        while (exit.consumeClick())
            if (free && (blueprint != null || worldOrder != null)) {
                blueprint = null;
                worldOrder = null;
                corner = null;
                mc.player.sendOverlayMessage(Component.literal("Чертёж убран"));
            }
        while (rotate.consumeClick())
            if (free && blueprint != null) {
                if (mc.player.isShiftKeyDown() && blueprint == Kind.HALL)
                    styleChoice = (styleChoice + 1) % Region.choices();
                else if (mc.player.isShiftKeyDown() && blueprint == Kind.HOME) home = home.next();
                else turn = (turn + 1) & 3;
                sites.reset();
                assess(mc);
            }
        while (tablet.consumeClick())
            if (free) {
                if (worldOrder != null) {
                    if (confirm > time) continue;
                    var aim = Construction.aim(mc.player, reach());
                    if (aim == null) {
                        mc.player.sendOverlayMessage(Component.literal("Наведи прицел на участок"));
                        continue;
                    }
                    if ((worldOrder.equals("terrain") || worldOrder.equals("zone"))
                            && corner == null) {
                        corner = aim;
                        continue;
                    }
                    String args =
                            corner == null
                                    ? worldExtra
                                    : corner.x() + "," + corner.y() + "," + corner.z();
                    confirm = time + 30;
                    String packet = worldOrder;
                    if (worldOrder.equals("terrain") && (!aim.equals(quoted) || quote.isEmpty())) {
                        packet = "terrain_quote";
                        quoted = aim;
                        quote = "";
                    }
                    send(new Wire.Intent(packet, worldA, worldB, args, aim.pos()));
                } else if (blueprint == null) send("open");
                else if (confirm <= time) {
                    assess(mc);
                    if (reason.isEmpty() && target != null) {
                        confirm = time + 30;
                        committed = origin;
                        send(
                                new Wire.Intent(
                                        expansion ? "found_town" : "place",
                                        blueprint.ordinal(),
                                        bits(),
                                        name,
                                        target.pos()));
                    } else mc.player.sendOverlayMessage(Component.literal(reason));
                }
            }
        if (blueprint != null && free)
            sites.tick(
                    mc.level,
                    mc.player,
                    expansion || state == null ? null : state.city(),
                    blueprint,
                    turn);
        if (blueprint != null && (free || editing) && time % 4 == 0) {
            sites.mark(mc.level);
            assess(mc);
            if (origin != null) border(mc, blueprint, origin, turn, home, reason.isEmpty(), false);
        }
        syncPlans(mc, free || editing);
    }

    static String placementStatus() {
        return reason;
    }

    private static Point centre(Minecraft mc) {
        if (fixed != null) return fixed;
        Point aim = Construction.aim(mc.player, reach());
        if (aim != null) return aim;
        var pos = mc.player.blockPosition().relative(mc.player.getDirection(), blueprint.r + 3);
        return new Point(pos);
    }

    static void turnSite() {
        turn = (turn + 1) & 3;
        anchor(fixed);
    }

    static void anchor(Point pos) {
        var mc = Minecraft.getInstance();
        if (blueprint == null || mc.level == null || mc.player == null) return;
        fixed = pos;
        sites.reset();
        assess(mc);
    }

    static boolean placing() {
        return blueprint != null;
    }

    private static void nudge(Minecraft mc, int keys) {
        if (keys != 0 && (keys != moveMask || time >= repeatAt)) {
            repeatAt = time + (keys == moveMask ? 3 : 8);
            var from = centre(mc);
            var moved = BlueprintKeys.shift(from, keys, 1);
            if (!from.equals(moved)) anchor(moved);
        }
        moveMask = keys;
    }

    private static void assess(Minecraft mc) {
        target = fixed == null ? Construction.aim(mc.player, reach()) : fixed;
        if (fixed != null) {
            int range = reach() == 64 ? 64 : Construction.MANUAL_RANGE;
            if (!Construction.inPlacementRange(mc.player, fixed.pos(), range)) {
                fill = 0;
                origin = null;
                reason = "Выбери участок в пределах " + range + " блоков";
                return;
            }
        }
        var survey = Construction.survey(mc.level, target, blueprint, turn, mc.player);
        fill = survey.fill();
        origin = survey.ok() ? survey.origin() : target;
        reason = survey.reason();
        if (mc.level.dimension() != Level.OVERWORLD) reason = "Выбери участок в обычном мире";
        if (!reason.isEmpty()) return;
        var site = new Building(0, blueprint, origin, turn, 0);
        if (!mc.player.isSpectator()
                && site.contains(
                        mc.player.blockPosition().getX(), mc.player.blockPosition().getZ()))
            reason = "Выйди за границу участка";
        if (state == null || state.city() == null) return;
        Colony c = state.city();
        if (blueprint == Kind.HALL && c.awaitingHall() && !expansion) {
            if (origin.distance(c.hall().origin) > 64)
                reason = "Не дальше 64 блоков от прежнего участка";
            return;
        }
        if (expansion) {
            for (var town : state.towns())
                if (origin.distance(town.position()) < CityNetwork.SPACING)
                    reason =
                            "До города «"
                                    + town.name()
                                    + "» нужно "
                                    + CityNetwork.SPACING
                                    + " блоков";
            return;
        }
        if (origin.distance(c.hall().origin) + blueprint.r > c.radius())
            reason = "За границей города · радиус " + c.radius();
        for (var b : c.plots) if (b.overlaps(site)) reason = "Пересечение · " + b.kind.title;
    }

    private static void markArea(Minecraft mc, Point first, Point last) {
        int dx = last.x() - first.x(), dz = last.z() - first.z();
        int n = Math.clamp(Math.max(Math.abs(dx), Math.abs(dz)), 1, 44);
        var dust = new DustParticleOptions(0xFFCE73, 1f);
        for (int i = 0; i <= n; i++)
            for (int j = 0; j <= 1; j++) {
                if ("zone".equals(worldOrder)) {
                    markSurface(
                            mc,
                            dust,
                            first.x() + .5 + dx * i / (double) n,
                            first.z() + .5 + dz * j);
                    markSurface(
                            mc,
                            dust,
                            first.x() + .5 + dx * j,
                            first.z() + .5 + dz * i / (double) n);
                    continue;
                }
                mc.level.addAlwaysVisibleParticle(
                        dust,
                        first.x() + .5 + dx * i / (double) n,
                        first.y() + .21,
                        first.z() + .5 + dz * j,
                        0,
                        0,
                        0);
                mc.level.addAlwaysVisibleParticle(
                        dust,
                        first.x() + .5 + dx * j,
                        first.y() + .21,
                        first.z() + .5 + dz * i / (double) n,
                        0,
                        0,
                        0);
            }
    }

    private static void markSurface(Minecraft mc, DustParticleOptions dust, double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        if (!mc.level.isLoaded(new net.minecraft.core.BlockPos(ix, mc.level.getMinY(), iz))) return;
        int y =
                mc.level.getHeight(
                        net.minecraft.world.level.levelgen.Heightmap.Types
                                .MOTION_BLOCKING_NO_LEAVES,
                        ix,
                        iz);
        mc.level.addAlwaysVisibleParticle(dust, x, y + .21, z, 0, 0, 0);
    }

    private static void border(
            Minecraft mc,
            Kind blueprint,
            Point origin,
            int turn,
            HouseForm form,
            boolean valid,
            boolean friend) {
        int a = blueprint.sizeX(turn), b = blueprint.sizeZ(turn);
        var dots = new DustParticleOptions(valid ? (friend ? 0x71BFFF : 0x5EF2BE) : 0xFF684A, .87f);
        for (int i = 0; i < 2; i++) {
            int side = i * 2 - 1;
            for (double x = -a - .5; x <= a + .5; x += .5)
                mc.level.addAlwaysVisibleParticle(
                        dots,
                        origin.x() + .5 + x,
                        origin.y() + .13,
                        origin.z() + .5 + side * (b + .5),
                        0,
                        0,
                        0);
            for (double z = -b; z <= b; z += .5)
                mc.level.addAlwaysVisibleParticle(
                        dots,
                        origin.x() + .5 + side * (a + .5),
                        origin.y() + .13,
                        origin.z() + .5 + z,
                        0,
                        0,
                        0);
        }
        var front =
                origin.local(
                        turn, blueprint == Kind.HOME ? form.entry : 0, 0, blueprint.depth() + 1);
        for (int i = 0; i < 7; i++)
            mc.level.addAlwaysVisibleParticle(
                    new DustParticleOptions(0xFFD383, 1.3f),
                    front.x() + .5,
                    front.y() + .18 * i,
                    front.z() + .5,
                    0,
                    0,
                    0);
    }

    private static void ghost() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
        var style = net.minecraft.gizmos.GizmoStyle.strokeAndFill(0xBC58E3B0, .65f, 0x4058E3B0);
        if (blueprint != null) return;
        if (worldOrder != null) {
            var mark = Construction.aim(mc.player, reach());
            if (mark == null) return;
            var a = corner == null ? mark : corner;
            net.minecraft.gizmos.Gizmos.cuboid(
                    new net.minecraft.world.phys.AABB(
                            Math.min(a.x(), mark.x()),
                            Math.min(a.y(), mark.y()),
                            Math.min(a.z(), mark.z()),
                            Math.max(a.x(), mark.x()) + 1,
                            Math.max(a.y(), mark.y()) + 1,
                            Math.max(a.z(), mark.z()) + 1),
                    style);
            return;
        }
        if (state == null || state.city() == null || !mc.player.isHolding(Dominion.LEDGER)) return;
        var c = state.city();
        for (var e : c.civic.services.entrySet()) {
            var pos = e.getValue().pos();
            if (mc.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos.pos()))
                    > 25 * 25) continue;
            net.minecraft.gizmos.Gizmos.billboardTextOverBlock(
                    e.getKey().title,
                    pos.pos(),
                    32,
                    c.civic.ready(e.getKey(), c.clock) ? 0xFF82E0B0 : 0xFFFFD18B,
                    .025f);
        }
    }

    private static void hud(GuiGraphicsExtractor g) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) return;
        if (mc.gui.hud.isHidden()) return;
        ConstructionHud.draw(
                g,
                mc,
                blueprint != null || worldOrder != null,
                blueprint != null && mc.player.isShiftKeyDown());
        String primary, keys;
        int accent = 0xFF8AEBBF;
        if (worldOrder != null) {
            var at = Construction.aim(mc.player, reach());
            primary =
                    at == null
                            ? "Выбери участок"
                            : corner == null
                                    ? at.coords()
                                    : corner.coords()
                                            + " → "
                                            + at.coords()
                                            + "   ·   "
                                            + (Math.abs(at.x() - corner.x()) + 1)
                                            + "×"
                                            + (Math.abs(at.y() - corner.y()) + 1)
                                            + "×"
                                            + (Math.abs(at.z() - corner.z()) + 1);
            if (at != null && "zone".equals(worldOrder)) {
                primary =
                        "Участок X/Z · "
                                + (corner == null ? "" : corner.x() + " / " + corner.z() + " → ")
                                + at.x()
                                + " / "
                                + at.z()
                                + (corner == null
                                        ? ""
                                        : " · "
                                                + (Math.abs(at.x() - corner.x()) + 1)
                                                + "×"
                                                + (Math.abs(at.z() - corner.z()) + 1))
                                + " · высота авто";
            }
            keys =
                    label(tablet)
                            + ((worldOrder.equals("terrain") || worldOrder.equals("zone"))
                                    ? (corner == null ? " первый угол" : " второй угол")
                                    : " подтвердить")
                            + "   "
                            + label(exit)
                            + " отменить";
        } else if (blueprint != null) {
            primary =
                    blueprint.title
                            + "  "
                            + "Граница V · "
                            + (blueprint.sizeX(turn) * 2 + 1)
                            + "×"
                            + (blueprint.sizeZ(turn) * 2 + 1)
                            + "   ·   "
                            + DIR[turn]
                            + "   ·   "
                            + (reason.isEmpty() ? "Участок свободен" : reason);
            if (!reason.isEmpty()) accent = 0xFFFF9C7D;
            keys =
                    label(coordinates)
                            + " XYZ   "
                            + label(tablet)
                            + " поставить   "
                            + label(rotate)
                            + " поворот   "
                            + label(exit)
                            + " отмена   "
                            + label(search)
                            + " поиск";
        } else if (mc.player.getVehicle() instanceof Machine v) {
            primary =
                    (v.airborne() ? "Стриж" : "Бастион")
                            + "   ·   Броня "
                            + v.hull()
                            + "   Топливо "
                            + v.fuel()
                            + "%   Снаряды "
                            + v.rounds();
            if (v.fuel() < 12 || v.hull() < 30) accent = 0xFFFF9C7D;
            keys =
                    (v.airborne()
                                    ? label(mc.options.keyJump)
                                            + " вверх    "
                                            + label(exit)
                                            + " вниз    "
                                    : "")
                            + label(fire)
                            + " огонь    "
                            + label(mc.options.keyShift)
                            + " выйти";
        } else return;
        var font = mc.font;
        if (blueprint != null) {
            var region = style(mc);
            boolean hall = blueprint == Kind.HALL;
            var plan = Architecture.plan(blueprint, 1, turn, false, color, region, home);
            if (lastDesign != plan || lastFill != fill) {
                var bill = Materials.list(plan);
                if (fill > 0) bill.merge("minecraft:cobblestone", fill, Integer::sum);
                lastFill = fill;
                shopping = java.util.List.copyOf(bill.entrySet());
                lastDesign = plan;
                cost = bill.values().stream().mapToInt(Integer::intValue).sum();
            }
            String label =
                    (hall
                                    ? (styleChoice == 0 ? "Авто · " : "Стиль · ")
                                            + region.style.title
                                    : blueprint == Kind.HOME
                                            ? home.title + " · " + region.style.title
                                            : region.style.title)
                            + "   /   "
                            + cost
                            + " шт."
                            + (fill > 0 ? " (насыпь " + fill + ")" : "")
                            + "   /   "
                            + label(mc.options.keyShift)
                            + (hall
                                    ? "+" + label(rotate) + " стиль"
                                    : blueprint == Kind.HOME
                                            ? "+" + label(rotate) + " форма"
                                            : " смета");
            int width = Math.min(font.width(label) + 18, g.guiWidth() - 10);
            int top = g.guiHeight() - 82;
            g.fill(
                    (g.guiWidth() - width) / 2,
                    top,
                    (g.guiWidth() + width) / 2,
                    top + 14,
                    0xe9121f22);
            g.centeredText(
                    font,
                    font.plainSubstrByWidth(label, width - 6),
                    g.guiWidth() / 2,
                    top + 3,
                    0xffffd990);
            if (mc.player.isShiftKeyDown()) {
                int per = Math.clamp((g.guiWidth() - 16) / 43, 1, 10);
                for (int n = 0; n < shopping.size(); n++) {
                    int cells = Math.min(per, shopping.size() - n / per * per);
                    int left = (g.guiWidth() - cells * 43) / 2 + n % per * 43;
                    int y =
                            top
                                    - 22
                                    - 20
                                            * (shopping.size() / per
                                                    - n / per
                                                    - (shopping.size() % per == 0 ? 1 : 0));
                    var entry = shopping.get(n);
                    g.fill(left, y, left + 42, y + 19, 0xe9121f22);
                    g.item(
                            new net.minecraft.world.item.ItemStack(Materials.item(entry.getKey())),
                            left + 1,
                            y + 1);
                    g.text(font, "" + entry.getValue(), left + 19, y + 6, 0xfff8ecdb, false);
                }
            }
        }
        int w = Math.min(g.guiWidth() - 10, Math.max(font.width(primary), font.width(keys)) + 20),
                x = (g.guiWidth() - w) / 2;
        g.fill(x, 7, x + w, 37, 0xED102022);
        g.fill(x, 7, x + 2, 37, accent);
        g.centeredText(
                font, font.plainSubstrByWidth(primary, w - 10), g.guiWidth() / 2, 12, accent);
        g.centeredText(
                font, font.plainSubstrByWidth(keys, w - 10), g.guiWidth() / 2, 24, 0xFFE2E5D7);
        if (blueprint != null) {
            String hint = sites.message(mc.player);
            if (hint.isEmpty()) {
                hint =
                        (fixed == null
                                        ? (target == null ? "Прицел" : target.coords())
                                        : "Фикс.  " + fixed.coords())
                                + "   ·   "
                                + label(pin)
                                + (ConstructionHud.pinned(null, blueprint, home)
                                        ? " снять"
                                        : " смета")
                                + "   ·   "
                                + BlueprintKeys.horizontal()
                                + " по взгляду   "
                                + BlueprintKeys.vertical()
                                + " Y";
            }
            if (!hint.isEmpty()) {
                int size = Math.min(g.guiWidth() - 10, font.width(hint) + 14),
                        left = (g.guiWidth() - size) / 2;
                g.fill(left, 39, left + size, 54, 0xE5121F22);
                g.centeredText(
                        font,
                        font.plainSubstrByWidth(hint, size - 8),
                        g.guiWidth() / 2,
                        43,
                        0xFFFFD89B);
            }
        }
    }
}
