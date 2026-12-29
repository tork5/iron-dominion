package dev.tork.dominion;

/** The impact tick is shared with the animation timeline. Only new actions cross the network. */
public enum Motion {
    STILL(0, 0),
    SLASH(5, 13),
    CUT(9, 20),
    THRUST(7, 17),
    CLEAVE(10, 22),
    HAMMER(13, 25),
    DRAW(17, 24),
    CRANK(30, 40),
    BUILD(2, 7),
    MINE(5, 10),
    CHOP(5, 10),
    HOE(5, 10),
    PLANT(4, 10),
    TRANSFER(4, 10),
    CRAFT(6, 16),
    SERVE(6, 15),
    TREAT(6, 17),
    WRITE(8, 21),
    SCRAMBLE(3, 10),
    FIRE(4, 12),
    CAST(10, 20),
    REEL(7, 17);
    public final int impact, duration;

    Motion(int impact, int duration) {
        this.impact = impact;
        this.duration = duration;
    }

    public static Motion combat(FieldKit.Weapon w) {
        return switch (w) {
            case SABRE -> SLASH;
            case BRANDSWORD -> CUT;
            case PIKE -> THRUST;
            case AXE -> CLEAVE;
            case MAUL -> HAMMER;
            case BOW -> DRAW;
            case CROSSBOW -> CRANK;
            case GUN -> FIRE;
            default -> STILL;
        };
    }

    private static final Motion[] ALL = values();

    public static Motion get(int code) {
        return code >= 0 && code < ALL.length ? ALL[code] : STILL;
    }
}
