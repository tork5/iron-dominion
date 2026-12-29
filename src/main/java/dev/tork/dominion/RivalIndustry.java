package dev.tork.dominion;

final class RivalIndustry {
    boolean initialized;
    int miners = 4;
    int smiths = 2;
    int engineers = 1;
    int recruits = 10;
    int ore = 12, fuel = 6, parts;
    int tanks, helicopters;

    void second(Colony c, Conflict rival) {
        if (!initialized) {
            miners += rival.stage / 2;
            smiths += rival.stage / 3;
            engineers += rival.stage / 3;
            recruits += rival.stage;
            initialized = true;
        }
        if (c.clock % 20 != 0) return;
        ore = Math.min(120, ore + miners * 2);
        int batch = Math.min(ore, smiths * 2);
        ore -= batch;
        rival.steel = Math.min(130, rival.steel + batch);
        rival.supply = Math.min(150, rival.supply + 2 + rival.stage + miners / 2);
        if (c.clock % 60 == 0 && rival.supply >= 4) {
            rival.supply -= 4;
            if (miners < 4 + rival.stage / 2) miners++;
            else if (smiths < 2 + rival.stage / 3) smiths++;
            else if (engineers < 1 + rival.stage / 2) engineers++;
            else recruits = Math.min(8 + rival.stage * 3, recruits + 2);
        }
        if(c.traditional) return;
        if (rival.stage >= 3 && rival.supply >= 9) {
            rival.supply -= 3;
            fuel = Math.min(100, fuel + miners);
        }
        if (rival.stage < 4) return;
        int made = Math.min(engineers, rival.steel / 2);
        rival.steel -= made * 2;
        parts = Math.min(60, parts + made);
        if (parts >= 14
                && fuel >= 16
                && rival.steel >= 22
                && (tanks < 2 || rival.stage >= 5 && helicopters < 1)) {
            if (rival.stage >= 5 && tanks > helicopters) helicopters++;
            else tanks++;
            parts -= 14;
            fuel -= 16;
            rival.steel -= 22;
        }
    }

    int muster(Conflict rival, int wanted) {
        int count = Math.min(wanted, Math.min(recruits, rival.supply / 2));
        recruits -= count;
        rival.supply -= count * 2;
        return count;
    }

    void damage(Conflict.Target target) {
        switch (target) {
            case WORKS -> {
                smiths = Math.max(1, smiths - 1);
                parts /= 2;
            }
            case RESEARCH -> engineers = Math.max(1, engineers - 1);
            case WAREHOUSE -> {
                ore /= 2;
                fuel /= 2;
            }
            default -> recruits = Math.max(0, recruits - 2);
        }
    }
}
