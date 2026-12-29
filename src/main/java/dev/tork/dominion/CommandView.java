package dev.tork.dominion;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRule;

import java.util.Set;

public final class CommandView {
    public static final GameRule<Boolean> TOP =
            GameRuleBuilder.forBoolean(false).buildAndRegister(Dominion.id("commander_view"));
    static final int RANGE = 64;

    private CommandView() {}

    static boolean allowed(ServerPlayer p, Colony c) {
        return c != null && c.civic.overhead && c.office(p.getUUID()) != null;
    }

    static void join(ServerPlayer p, Colony c) {
        if (!allowed(p, c) || c.capital().expeditions.contains(p.getUUID())) return;
        if (p.getVehicle() != null) p.stopRiding();
        p.setGameMode(GameType.SPECTATOR);
        safety(p, c);
    }

    static void safety(ServerPlayer p, Colony c) {
        var level = p.level().getServer().overworld();
        Point hall = c.hall().origin;
        Point here = new Point(p.blockPosition());
        if (p.level() != level
                || here.distance(hall) > Math.min(c.radius() + 6, RANGE)
                || here.y() > hall.y() + 62
                || here.y() < hall.y() + 5) {
            p.teleportTo(
                    level,
                    hall.x() + .5,
                    hall.y() + 30,
                    hall.z() + .5,
                    Set.of(),
                    p.getYRot(),
                    75,
                    true);
        }
    }

    static void exit(ServerPlayer p, Colony c) {
        if (!c.civic.overhead || !p.isSpectator()) return;
        var w = p.level().getServer().overworld();
        Point d = c.hall().door();
        Point pos = Construction.surface(w, d.x(), d.z());
        if (pos == null) pos = d;
        p.teleportTo(w, pos.x() + .5, pos.y(), pos.z() + .5, Set.of(), p.getYRot(), 0, true);
        var previous=p.gameMode.getPreviousGameModeForPlayer();
        p.setGameMode(previous==GameType.CREATIVE || previous==GameType.ADVENTURE ? previous:GameType.SURVIVAL);
    }
}
