package dev.primordia.core.voyage.ship;

import java.util.Locale;
import java.util.Optional;

/** A face of a grid cell. Forward is +z, up is +y and right is +x, as in a ship's own space ({@code ShipMesh}). */
public enum Side {
    BACK(0, 0, -1), FRONT(0, 0, 1), LEFT(-1, 0, 0), RIGHT(1, 0, 0), UP(0, 1, 0), DOWN(0, -1, 0);

    /** Quarter turns to the right from FRONT, for the four sides that turn. */
    private static final Side[] ROUND = {FRONT, RIGHT, BACK, LEFT};

    public final int x, y, z;

    Side(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public Side opposite() {
        return switch (this) {
            case BACK -> FRONT;
            case FRONT -> BACK;
            case LEFT -> RIGHT;
            case RIGHT -> LEFT;
            case UP -> DOWN;
            case DOWN -> UP;
        };
    }

    /** Where this side of a module ends up once the module is flipped left to right and then turned to the right. */
    public Side placed(int turn, boolean flip) {
        if (y != 0) return this;
        Side s = flip && x != 0 ? opposite() : this;
        for (int i = 0; i < 4; i++) if (ROUND[i] == s) return ROUND[Math.floorMod(i + turn, 4)];
        throw new AssertionError(this);
    }

    public static Optional<Side> byId(String id) {
        for (Side s : values()) if (s.name().toLowerCase(Locale.ROOT).equals(id)) return Optional.of(s);
        return Optional.empty();
    }
}
