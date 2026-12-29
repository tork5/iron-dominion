package dev.tork.dominion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;

final class BarracksOrders {
    private BarracksOrders() {}

    static String place(ServerPlayer player, Colony c, Wire.Intent packet) {
        if (!c.office(player.getUUID()).army()) return "Нет доступа к приказам гарнизону";
        var w = player.level();
        if (w != w.getServer().overworld()) return "Открой карту в обычном мире";
        Point anchor = new Point(packet.block());
        if (player.distanceToSqr(Vec3.atCenterOf(anchor.pos())) > 180 * 180
                || anchor.distance(c.hall().origin) > 128
                || packet.a() > 3
                || (packet.b() & 3) > 2
                || packet.b() > 6) return "Позиция вне зоны приказа";
        int shape = packet.b() & 3;
        boolean hold = (packet.b() & 4) == 0;
        if (packet.action().equals("formation_map")) {
            var surface = Construction.surface(w, anchor.x(), anchor.z());
            if (surface == null) return "Подойди к метке";
            anchor = surface;
        }
        var units = new ArrayList<Person>();
        var seen = new HashSet<Integer>();
        for (var id : packet.extra().split(",")) {
            int key;
            try {
                key = Integer.parseInt(id);
            } catch (NumberFormatException e) {
                return "Нужен список бойцов";
            }
            var p = c.person(key);
            if (p == null || !p.job.military() || p.deployed || p.convoy > 0 || !seen.add(key))
                return "Проверь выбранных бойцов";
            units.add(p);
            if (units.size() > 12) return "До 12 бойцов за один приказ";
        }
        var posts = new ArrayList<Civic.Post>();
        for (int j = 0; j < units.size(); j++) {
            int across = shape == 1 ? j % 3 - 1 : j - units.size() / 2;
            int behind = shape == 1 ? j / 3 : shape == 2 ? Math.abs(across) / 2 : 0;
            var point = anchor.local(packet.a(), across * 2, 0, -behind * 2);
            if (!w.isLoaded(point.pos())) return "Подойди к позиции отряда";
            Point safe = null;
            for (int y : new int[] {0, 1, -1, 2, -2, 3, -3}) {
                var pos = point.plus(0, y, 0);
                if (!w.isLoaded(pos.pos())
                        || !w.getBlockState(pos.pos().below()).isSolidRender()
                        || !w.getBlockState(pos.pos()).getFluidState().isEmpty()
                        || !w.noCollision(
                                new AABB(
                                        pos.x() + .16,
                                        pos.y() + .01,
                                        pos.z() + .16,
                                        pos.x() + .84,
                                        pos.y() + 1.89,
                                        pos.z() + .84))) continue;
                safe = pos;
                break;
            }
            if (safe == null) return "Нет прохода к позиции · " + point.coords();
            posts.add(new Civic.Post(safe, packet.a(), hold));
        }
        for (int i = 0; i < units.size(); i++) c.civic.posts.put(units.get(i).id, posts.get(i));
        c.log("Расстановка · " + units.size() + " · " + anchor.coords());
        return "";
    }
}
