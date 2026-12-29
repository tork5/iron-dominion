package dev.tork.dominion;

import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRule;

/** The world settings govern the colony. Vanilla's Peaceful setting always suppresses invasions. */
public final class WorldConflict {
    public static final class Options {
        public static final GameRule<Boolean> RIVAL =
                GameRuleBuilder.forBoolean(true).buildAndRegister(Dominion.id("rival_state"));
        public static final GameRule<Integer> THREAT =
                GameRuleBuilder.forInteger(Resistance.NORMAL.ordinal())
                        .range(0, Resistance.values().length - 1)
                        .buildAndRegister(Dominion.id("enemy_difficulty"));

        public static final GameRule<Boolean> MODERN =
                GameRuleBuilder.forBoolean(true).buildAndRegister(Dominion.id("modern_arms"));

        private Options() {}
    }

    private WorldConflict() {}

    public static Resistance preset(int value) {
        return Resistance.values()[Math.clamp(value, 0, Resistance.values().length - 1)];
    }

    static Resistance effective(Difficulty mobs, Resistance enemy) {
        return mobs == Difficulty.PEACEFUL ? Resistance.PEACEFUL : enemy;
    }

    static void initialize(ServerLevel w, Colony c) {
        var rules = w.getGameRules();
        c.traditional = !rules.get(Options.MODERN);
        c.rivalEnabled = rules.get(Options.RIVAL);
        c.enemyPreset = preset(rules.get(Options.THREAT));
        c.resistance = effective(w.getDifficulty(), c.enemyPreset);
        c.conflict.nextWave = c.clock + c.resistance.delay(c.rules.firstRaidSeconds());
    }

    static void refresh(ServerLevel w, Colony c) {
        var rules = w.getGameRules();
        boolean traditional = !rules.get(Options.MODERN);
        if (c.traditional != traditional) {
            c.traditional = traditional;
            if (traditional) {
                for (var v : c.fleet)
                    if (v.entity != null && w.getEntity(v.entity) instanceof Machine m) {
                        m.ejectPassengers();
                        m.discard();
                        v.entity = null;
                    }
                c.fleet.removeIf(v -> v.enemy);

                c.powered = false;
                c.conflict.scoutIndustry = "";
                if (c.conflict.escortId != 0 && c.conflict.mission != null) c.conflict.retreat(c);
            }
            c.tell(
                    traditional
                            ? "Вооружение · без современной техники и огнестрела"
                            : "Вооружение · все эпохи");
        }
        apply(c, rules.get(Options.RIVAL), preset(rules.get(Options.THREAT)), w.getDifficulty());
    }

    static void apply(Colony c, boolean rival, Resistance selected, Difficulty mobs) {
        c.enemyPreset = selected;
        var mode = effective(mobs, selected);
        var previous = c.resistance;
        boolean scenarioChanged = c.rivalEnabled != rival;
        if (!scenarioChanged && previous == mode) return;
        c.rivalEnabled = rival;
        c.resistance = mode;
        var e = c.conflict;
        if (scenarioChanged) {
            e.scoutedConvoy = null;
            e.scoutDate = -1;
            e.truce = 0;
            e.fortHold = 0;
            e.fortEmpty = 0;
            if (!rival) {
                e.units.removeIf(unit -> !unit.bandit);
                c.fleet.removeIf(vehicle -> vehicle.enemy);
                if (e.mission != null && e.mission != Conflict.Target.CAMP) e.retreat(c);
                if (e.active() && e.units.stream().allMatch(unit -> unit.sentry)) stopWave(c);
            } else if (e.fort != null) e.rebuildFort = true;
        }
        if (mode == Resistance.PEACEFUL) {
            stopWave(c);
            if (e.mission != null) e.retreat(c);
        }
        int remaining =
                previous == Resistance.PEACEFUL
                        ? mode.delay(c.rules.firstRaidSeconds())
                        : (int) Math.round(e.left(c) * mode.interval / previous.interval);
        e.nextWave = c.clock + Math.max(60, remaining);
        e.warned = false;
    }

    private static void stopWave(Colony c) {
        var e = c.conflict;
        e.battleSeconds = 0;
        e.entry = null;
        e.units.removeIf(unit -> !unit.sentry && !unit.escort && !unit.courier);
        c.fleet.removeIf(vehicle -> vehicle.enemy);
    }
}
