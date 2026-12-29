package dev.tork.dominion;

import net.minecraft.core.BlockPos;

public record Point(int x, int y, int z) {
    public Point(BlockPos pos) {
        this(pos.getX(), pos.getY(), pos.getZ());
    }

    public BlockPos pos() {
        return new BlockPos(x, y, z);
    }

    public Point plus(int dx, int dy, int dz) {
        return new Point(x + dx, y + dy, z + dz);
    }

    public Point local(int turn, int dx, int dy, int dz) {
        return switch (turn & 3) {
            case 1 -> plus(-dz, dy, dx);
            case 2 -> plus(-dx, dy, -dz);
            case 3 -> plus(dz, dy, -dx);
            default -> plus(dx, dy, dz);
        };
    }

    public int distance(Point p) {
        return (int) Math.round(Math.hypot((double) x - p.x, (double) z - p.z));
    }

    public String coords() {
        return x + "  " + y + "  " + z;
    }
}
