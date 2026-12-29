package dev.tork.dominion;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

final class Plans {
    private Plans() {}

    static void cancel(ServerPlayer player, DominionData data) {
        UUID owner = player.getUUID();
        data.lastPreview.remove(owner);
        var previous = data.previewAudience.remove(owner);
        if (previous == null) return;
        var clear = new Wire.Preview(owner, -1, BlockPos.ZERO, 0, 0, 0, 0, false);
        for (UUID id : previous) {
            var peer = player.level().getServer().getPlayerList().getPlayer(id);
            if (peer != null && ServerPlayNetworking.canSend(peer, Wire.Preview.TYPE))
                ServerPlayNetworking.send(peer, clear);
        }
    }

    static void relay(ServerPlayer host, DominionData data, Wire.Intent order) {
        UUID owner = host.getUUID();
        var w = host.level();
        var server = w.getServer();
        var city = data.member(owner);
        int now = server.getTickCount();
        if (order.a() < 0) {
            cancel(host, data);
            return;
        }
        if (now - data.lastPreview.getOrDefault(owner, -10) < 3) return;
        data.lastPreview.put(owner, now);
        if (w != server.overworld()
                || !Region.valid(order.b())
                || order.a() >= Kind.values().length
                || !Objects.equals(city == null ? null : city.id, order.city())
                || host.isSpectator() && !CommandView.allowed(host, city)) return;
        Kind k = Kind.values()[order.a()];
        if (k.enemy()) return;
        boolean first = city == null;
        if (first) {
            if (k != Kind.HALL || !data.cities.isEmpty()) return;
        } else if (!city.office(owner).build() || k.modern() && city.traditional) return;
        var pos = order.block();
        int max =
                host.isSpectator()
                        ? 68
                        : (order.b() & Region.FIXED) != 0 ? Construction.MANUAL_RANGE : 21;
        if (host.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) > max * max
                || !w.isInWorldBounds(pos)
                || !w.isLoaded(pos)
                || !w.getWorldBorder().isWithinBounds(pos)) return;
        boolean foundation = k == Kind.HALL;
        int color = foundation ? CityColor.decode(order.b()) : city.color;
        var style =
                foundation
                        ? Region.at(w, new Point(pos)).choose(Region.choice(order.b()))
                        : city.hall().district();
        var form = k == Kind.HOME ? HouseForm.of(order.b()) : HouseForm.SQUARE;
        var view =
                new Wire.Preview(
                        owner,
                        k.ordinal(),
                        pos,
                        order.b() & 3,
                        color,
                        style.ordinal(),
                        form.ordinal(),
                        (order.b() & 256) == 0);
        Set<UUID> audience = new HashSet<>();
        for (var peer : server.getPlayerList().getPlayers()) {
            if (peer == host
                    || peer.level() != w
                    || !ServerPlayNetworking.canSend(peer, Wire.Preview.TYPE)) continue;
            if (first
                    ? data.member(peer.getUUID()) != null
                    : !city.members.containsKey(peer.getUUID())) continue;
            if (peer.distanceToSqr(pos.getX() + .5, pos.getY(), pos.getZ() + .5)
                    > (first ? 64 * 64 : 96 * 96)) continue;
            ServerPlayNetworking.send(peer, view);
            audience.add(peer.getUUID());
        }
        var previous = data.previewAudience.put(owner, audience);
        if (previous != null)
            for (var id : previous)
                if (!audience.contains(id)) {
                    var peer = server.getPlayerList().getPlayer(id);
                    if (peer != null && ServerPlayNetworking.canSend(peer, Wire.Preview.TYPE))
                        ServerPlayNetworking.send(
                                peer,
                                new Wire.Preview(owner, -1, BlockPos.ZERO, 0, 0, 0, 0, false));
                }
    }
}
