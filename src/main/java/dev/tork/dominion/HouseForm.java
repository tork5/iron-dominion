package dev.tork.dominion;

public enum HouseForm {
    SQUARE("Квадратный", 4, 4, 0),
    CORNER("Угловой", 5, 4, -1),
    WIDE("Широкий", 5, 3, 0);
    public final String title;
    public final int side, front, entry;

    HouseForm(String title, int side, int front, int entry) {
        this.title = title;
        this.side = side;
        this.front = front;
        this.entry = entry;
    }

    public static HouseForm of(int flags) {
        int n = (flags >>> 13) & 3;
        return n < values().length ? values()[n] : SQUARE;
    }

    public HouseForm next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public boolean inside(int x, int z) {
        if (Math.abs(x) >= side || Math.abs(z) >= front) return false;
        return this != CORNER || x < 1 || z < 1;
    }
}
