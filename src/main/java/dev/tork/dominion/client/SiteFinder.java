package dev.tork.dominion.client;

import dev.tork.dominion.*;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Preview only. Searches already visible terrain incrementally, never sends a placement request.
 */
final class SiteFinder {
    private Point start, found;
    private int ring, along;
    private boolean done;

    void reset() {
        start = found = null;
        done = false;
    }

    void scan(Player p) {
        reset();
        start = new Point(p.blockPosition());
        ring = 3;
        along = 0;
    }

    void tick(ClientLevel level, Player player, Colony city, Kind kind, int turn) {
        if (start == null || done) return;
        long deadline = System.nanoTime() + 1_300_000L;
        for (int count = 0; count < 105 && System.nanoTime() < deadline; count++) {
            if (ring > 44) {
                done = true;
                return;
            }
            int side = along / (ring * 2), offset = along % (ring * 2) - ring;
            Point col = start.local(side, offset, 0, ring);
            if (++along == ring * 8) {
                ring++;
                along = 0;
            }
            if ((ring > 18 && (col.x() + col.z()) % 2 != 0) || !level.isLoaded(col.pos())) continue;
            if (city != null && col.distance(city.hall().origin) + kind.r > city.radius()) continue;
            var site = new Building(0, kind, col, turn, 0);
            if (site.contains(start.x(), start.z()) || start.distance(col) <= kind.r + 1) continue;
            if (city != null && city.plots.stream().anyMatch(b -> b.overlaps(site))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.x(), col.z());
            if (Math.abs(y - start.y()) > 20) continue;
            var p = new Point(col.x(), y, col.z());
            var survey = Construction.survey(level, p, kind, turn, player);
            if (survey.ok()) {
                found = survey.origin();
                done = true;
                return;
            }
        }
    }

    String message(Player player) {
        if (start == null) return "";
        if (!done) return "Подбираю место в загруженных чанках…";
        if (found == null) return "Рядом нет места. Выровняй землю или поищи дальше.";
        int distance = found.distance(new Point(player.blockPosition()));
        float dir =
                (float)
                        Math.toDegrees(
                                Math.atan2(
                                        player.getX() - found.x() - .5,
                                        found.z() + .5 - player.getZ()));
        float diff = Mth.wrapDegrees(dir - player.getYRot());
        String hint =
                Math.abs(diff) < 8
                        ? "прямо"
                        : Math.abs(diff) > 154 ? "сзади" : diff < 0 ? "левее" : "правее";
        return "Площадка   " + found.coords() + "    ·   " + distance + " м   ·   " + hint;
    }

    void mark(ClientLevel level) {
        if (found == null) return;
        var point = new DustParticleOptions(0xFFCA64, 1.35f);
        for (int i = 0; i < 15; i++)
            level.addAlwaysVisibleParticle(
                    point, found.x() + .5, found.y() + .12 + i * .25, found.z() + .5, 0, .01, 0);
    }
}
