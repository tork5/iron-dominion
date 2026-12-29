package dev.tork.dominion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;

import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The host chooses bounds for new settlements. Existing worlds retain their original limits. */
public record Rules(int residents, int soldiers, int vehicles, int plots, int firstRaidSeconds) {
    public static final Rules DEFAULT = new Rules(60, 60, 8, 96, 2700);

    public Rules {
        residents = Math.clamp(residents, 8, 120);
        soldiers = Math.clamp(soldiers, 1, residents);
        vehicles = Math.clamp(vehicles, 1, 16);
        plots = Math.clamp(plots, 24, 160);
        firstRaidSeconds = Math.clamp(firstRaidSeconds, 60, 86400);
    }

    static Rules read() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("iron_dominion.json");
        if (!Files.isRegularFile(file)) return DEFAULT;
        try (var stream = Files.newBufferedReader(file)) {
            return parse(JsonParser.parseReader(stream).getAsJsonObject());
        } catch (IOException | RuntimeException bad) {
            LoggerFactory.getLogger("iron_dominion")
                    .warn("Cannot read {}. Using the standard city settings.", file, bad);
            return DEFAULT;
        }
    }

    static Rules parse(JsonObject doc) {
        return new Rules(
                num(doc, "residents", DEFAULT.residents),
                num(doc, "soldiers", DEFAULT.soldiers),
                num(doc, "vehicles", DEFAULT.vehicles),
                num(doc, "plots", DEFAULT.plots),
                num(doc, "firstRaidSeconds", DEFAULT.firstRaidSeconds));
    }

    private static int num(JsonObject doc, String key, int fallback) {
        return doc.has(key) ? doc.get(key).getAsBigDecimal().intValueExact() : fallback;
    }
}
