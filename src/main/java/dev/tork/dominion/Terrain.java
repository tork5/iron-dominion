package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

public final class Terrain {
    public enum Mode {
        FILL("Заполнение объёма"),
        LEVEL("Подсыпка до плоскости"),
        CUT("Выравнивание со срезом"),
        ROAD("Дорога"),
        BRIDGE("Мост");
        public final String title;

        Mode(String title) {
            this.title = title;
        }
    }

    public enum Material {
        DIRT("Земля", "minecraft:dirt"),
        STONE("Булыжник", "minecraft:cobblestone"),
        WOOD("Дубовые доски", "minecraft:oak_planks"),
        SMOOTH("Камень", "minecraft:stone"),
        DEEP("Колотый глубинный сланец", "minecraft:cobbled_deepslate"),
        END("Эндерняк", "minecraft:end_stone"),
        SPRUCE("Еловые доски", "minecraft:spruce_planks"),
        BIRCH("Берёзовые доски", "minecraft:birch_planks");
        public final String title;
        public final String item;

        Material(String title, String item) {
            this.title = title;
            this.item = item;
        }

        Block block() {
            return Block.byItem(Materials.item(item));
        }
    }

    public record Order(
            Mode mode,
            Material material,
            Point first,
            Point last,
            List<Point> add,
            List<Point> cut,
            int cursor,
            int paid,
            String issue,
            int total) {
        public Order(
                Mode mode,
                Material material,
                Point first,
                Point last,
                List<Point> add,
                List<Point> cut,
                int cursor,
                int paid,
                String issue) {
            this(mode, material, first, last, add, cut, cursor, paid, issue, 0);
        }

        public int size() {
            return total > 0 ? total : add.size() + cut.size();
        }
    }

    static String schedule(
            ServerLevel w,
            ServerPlayer p,
            Colony c,
            Mode mode,
            Material m,
            Point a,
            Point b,
            boolean preview) {
        if (!c.civic.ready(Civic.Service.BUILDER, c.clock))
            return "Сначала устрой хижину строителя";
        if ((mode == Mode.ROAD || mode == Mode.BRIDGE) && c.civic.routes.size() >= 96)
            return "Предел дорожных участков";
        if (c.civic.works.size() >= 4) return "В очереди уже четыре участка";
        int x0 = Math.min(a.x(), b.x()), x1 = Math.max(a.x(), b.x());
        int z0 = Math.min(a.z(), b.z()), z1 = Math.max(a.z(), b.z());
        long width = (long) x1 - x0 + 1, depth = (long) z1 - z0 + 1;
        if (width > 32 || depth > 32 || width * depth > 441 || Math.abs((long) a.y() - b.y()) > 12)
            return "Предел участка · 32 по стороне, 441 по площади и 13 по высоте";
        var lay = new ArrayList<Point>();
        var cut = new ArrayList<Point>();
        boolean road = mode == Mode.ROAD, bridge = mode == Mode.BRIDGE;
        int target =
                bridge
                        ? a.y()
                        : mode == Mode.LEVEL || mode == Mode.CUT
                                ? a.y() - 1
                                : Math.min(a.y(), b.y());
        int bottom = mode == Mode.FILL ? target : target - 6,
                top = mode == Mode.FILL ? Math.max(a.y(), b.y()) : target;
        if (road || bridge) {
            if (x0 != x1 && z0 != z1) return "Дорога или мост должны идти вдоль одной оси";
            m = bridge ? Material.WOOD : Material.STONE;
        }
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                Point col = new Point(x, target, z);
                if (col.distance(c.hall().origin) > c.radius()
                        || col.distance(new Point(p.blockPosition())) > 70)
                    return "Участок должен быть рядом и в границах города";
                if (protectedColumn(c, x, z))
                    return "В границах построек земляные работы запрещены";
                var surface = Construction.surface(w, x, z);
                if (surface == null) return "Участок не загружен";
                int lo = bottom, hi = top;
                if (road) {
                    if (Math.abs(surface.y() - a.y()) > 2) return "Сначала выровняй дорогу";
                    lo = hi = surface.y() - 1;
                } else if (bridge) {
                    lo = hi = a.y() - 1;
                    if (surface.y() > a.y() + 1) return "Мост пересекает возвышение";
                    if ((x == a.x() && z == a.z() || x == b.x() && z == b.z())
                            && w.getBlockState(new BlockPos(x, lo, z)).isSolidRender()) continue;
                } else if (mode != Mode.FILL) {
                    if (surface.y() < target - 5) return "Яма глубже 6 блоков";
                    lo = Math.min(top, Math.max(bottom, surface.y()));
                    if (surface.y() > target + 1) {
                        if (mode != Mode.CUT)
                            return "Укажи более высокую плоскость или разреши срез";
                        if (surface.y() > target + 7) return "Срез ограничен шестью блоками";
                        for (int y = surface.y() - 1; y > target; y--) cut.add(new Point(x, y, z));
                    }
                }
                for (int y = lo; y <= hi; y++) lay.add(new Point(x, y, z));
            }
        var selected = m;
        lay.removeIf(at -> w.getBlockState(at.pos()).is(selected.block()));
        if (lay.size() + cut.size() > 4096) return "Заказ ограничен 4096 блоками";
        if (lay.isEmpty() && cut.isEmpty()) return "Здесь уже всё готово";
        for (var at : cut)
            if (!valid(w, c, p, at, mode, true)) return "Нельзя срезать · " + at.coords();
        for (var at : lay)
            if (!valid(w, c, p, at, mode, false)) return "Мешает блок · " + at.coords();
        lay.sort(java.util.Comparator.comparingInt(Point::y));
        int price = lay.size();
        var cost = new Cargo().add(m.item, price);
        if (preview)
            return "Смета · "
                    + price
                    + " поставить, "
                    + cut.size()
                    + " убрать · "
                    + (c.stock.covers(cost)
                            ? "готово · B заказать"
                            : "не хватает " + c.stock.shortage(cost));
        if (!c.stock.spend(cost)) return "Нужно " + price + " шт. · " + m.title + " на складе";
        c.civic.works.add(
                new Order(mode, m, a, b, List.copyOf(lay), List.copyOf(cut), 0, price, ""));
        c.tell(
                mode.title
                        + " · в очередь "
                        + lay.size()
                        + " поставить / "
                        + cut.size()
                        + " убрать");
        return "";
    }

    static boolean protectedColumn(Colony c, int x, int z) {
        for (var plot : c.plots) if (plot.contains(x, z)) return true;
        var camp = c.conflict.camp;
        var fort = c.conflict.fort;
        return camp != null && camp.contains(x, z) || fort != null && fort.contains(x, z);
    }

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT)
                || s.is(BlockTags.GRASS_BLOCKS)
                || s.is(Blocks.SAND)
                || s.is(Blocks.GRAVEL)
                || s.is(Blocks.STONE)
                || s.is(Blocks.ANDESITE);
    }

    private static boolean valid(
            ServerLevel w, Colony c, ServerPlayer owner, Point p, Mode mode, boolean cut) {
        var at = p.pos();
        if (!w.isInWorldBounds(at)
                || !w.isPositionEntityTicking(at)
                || !w.getWorldBorder().isWithinBounds(at)
                || protectedColumn(c, p.x(), p.z())
                || owner != null && !owner.mayInteract(w, at)) return false;
        var state = w.getBlockState(at);
        if (state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        if (cut || mode == Mode.ROAD || mode == Mode.CUT)
            return natural(state) || Construction.soft(state);
        return Construction.soft(state);
    }

    static Point workplace(Colony c) {
        if (c.civic.works.isEmpty()) return null;
        var o = c.civic.works.getFirst();
        return o.cursor < o.cut.size()
                ? o.cut.get(o.cursor)
                : o.cursor < o.size() ? o.add.get(o.cursor - o.cut.size()) : o.first;
    }

    static void step(ServerLevel w, Colony c) {
        if (c.civic.works.isEmpty() || c.sleeping()) return;
        int rate = c.civic.operations.terrainRate(c);
        if (rate == 0) return;
        var o = c.civic.works.getFirst();
        var target = workplace(c);
        Citizen builder = null;
        double nearest = Double.MAX_VALUE;
        for (var p : c.people)
            if (p.entity != null
                    && c.civic.operations.onTerrain(c, p)
                    && w.getEntity(p.entity) instanceof Citizen actual
                    && actual.worker == p
                    && actual.city == c
                    && actual.isAlive()
                    && !actual.isPassenger()
                    && !actual.isSleeping()) {
                double d =
                        actual.getEyePosition()
                                .distanceToSqr(
                                        net.minecraft.world.phys.Vec3.atCenterOf(target.pos()));
                if (d < nearest) {
                    nearest = d;
                    builder = actual;
                }
            }
        if (builder == null || !builder.reach.request(w, target.pos(), null)) return;
        int i = o.cursor, paid = o.paid;
        String issue = "";
        ServerPlayer owner = w.getServer().getPlayerList().getPlayer(c.owner);
        c.civic.terrainFraction += Math.min(.25, rate * c.speed / 20.0);
        if (c.civic.terrainFraction < 1) return;
        c.civic.terrainFraction -= 1;
        int limit = Math.min(o.size(), i + 1);
        for (; i < limit; i++) {
            boolean remove = i < o.cut.size();
            Point point = remove ? o.cut.get(i) : o.add.get(i - o.cut.size());
            var at = point.pos();
            if (!w.isLoaded(at)) {
                issue = "Подойди к участку";
                break;
            }
            var state = w.getBlockState(at);
            if (!remove && state.is(o.material.block())) continue;
            if (remove && state.isAir()) continue;
            if (!valid(w, c, owner, point, o.mode, remove)) {
                issue = "Препятствие · " + point.coords();
                break;
            }
            if (!w.getEntities(
                            (net.minecraft.world.entity.Entity) null,
                            new AABB(at),
                            e ->
                                    e instanceof net.minecraft.world.entity.LivingEntity
                                            || e instanceof Machine)
                    .isEmpty()) {
                issue = "Освободи точку · " + point.coords();
                break;
            }
            if (!WorkReach.can(builder, at, null)) break;
            if (remove)
                w.setBlock(
                        at,
                        Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            else {
                var result = o.mode == Mode.ROAD ? Blocks.COBBLESTONE : o.material.block();
                w.setBlock(
                        at,
                        result.defaultBlockState(),
                        Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                paid--;
            }
            builder.getLookControl()
                    .setLookAt(at.getX() + .5, at.getY() + .5, at.getZ() + .5, 50, 45);
            builder.contact(Motion.BUILD, w.getBlockState(at).getBlock().asItem());
            if ((i + 1) % 9 == 0) Tools.wear(w, c, builder.worker);
        }
        if (i == o.size()) {
            c.stock.add(o.material.item, paid);
            if (o.mode == Mode.ROAD || o.mode == Mode.BRIDGE)
                c.civic.routes.add(new Civic.Route(o.first, o.last));
            c.civic.works.removeFirst();
            c.tell("Готово · " + o.mode.title);
        } else
            c.civic.works.set(
                    0,
                    new Order(o.mode, o.material, o.first, o.last, o.add, o.cut, i, paid, issue));
    }

    static String cancel(Colony c) {
        if (c.civic.works.isEmpty()) return "Нет заказа";
        var o = c.civic.works.removeFirst();
        c.stock.add(o.material.item, o.paid);
        return "";
    }
}
