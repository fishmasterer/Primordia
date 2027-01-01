package dev.primordia.core.civ;

import dev.primordia.core.civ.DoorShape.Block;
import dev.primordia.core.people.WayOfLife;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a land city keeps its home market (docs/doors.md): wing people up in a roost that only wings climb from perch to perch, burrowers in a
 * mound whose way in is stopped up with earth. x and z from its middle, y from the ground it stands on, whose own top is 0. Pure.
 */
public enum HomeShape {
    ROOST("Roost market", 7, 21), BURROW("Burrow market", 11, 9);

    /** Drawn as whatever the ground there is topped with. */
    public static final String TOP = "top";
    /** Between one perch and the next: more than anybody jumps, and less than three beats of the smallest wings carry one. */
    public static final int STEP = 4;
    /** The roost's floor, and how far it goes from the trunk. */
    public static final int FLOOR = 4 * STEP;
    private static final double RIM = 4.5, MOUND = 9, ROOM = 4.3;
    /** The stopped up part of a burrow's way in: from, to, and half its width. It is as high as a body is, and a bit. */
    public static final int PLUG_FROM = 5, PLUG_TO = 8, PLUG_HALF = 1, PLUG_HIGH = 3;
    public static final String EARTH = "coarse_dirt";

    /** What players call it, how far from its middle its ground goes, and how high over that it needs to be open. */
    public final String title;
    public final int yard, high;

    HomeShape(String title, int yard, int high) {
        this.title = title;
        this.yard = yard;
        this.high = high;
    }

    /** That of a people of the land, if their bodies take them anywhere others don't go. */
    public static Optional<HomeShape> of(WayOfLife way) {
        return switch (way) {
            case WING -> Optional.of(ROOST);
            case BURROWER -> Optional.of(BURROW);
            default -> Optional.empty();
        };
    }

    public static Optional<HomeShape> byName(String name) {
        for (HomeShape s : values()) if (s.name().equals(name)) return Optional.of(s);
        return Optional.empty();
    }

    /** Where its keeper stands. */
    public int[] keeper() {
        return this == ROOST ? new int[] {0, FLOOR + 1, 2} : new int[] {0, 1, -3};
    }

    /** Where one who comes to trade stands. */
    public int[] customer() {
        return this == ROOST ? new int[] {0, FLOOR + 1, -2} : new int[] {0, 1, 1};
    }

    /** Whether whoever is this far from its keeper is in the market, not under it or outside. */
    public boolean in(double dx, double dy, double dz) {
        int[] k = keeper();
        return Math.hypot(dx + k[0], dz + k[2]) <= (this == ROOST ? RIM + 1 : ROOM + 0.7) && dy > -1.5 && dy < 5;
    }

    /** A block that shows whether it stands. */
    public Block mark() {
        return this == ROOST ? new Block(2, FLOOR + 1, 1, "barrel[facing=up]") : new Block(2, 1, -2, "barrel[facing=up]");
    }

    public boolean onYard(int x, int z) {
        return x * x + z * z <= (yard + 0.5) * (yard + 0.5);
    }

    public List<Block> blocks() {
        List<Block> out = new ArrayList<>();
        if (this == ROOST) roost(out);
        else burrow(out);
        return out;
    }

    /** What stops up a burrow's way in. */
    public static List<Block> plug() {
        List<Block> out = new ArrayList<>();
        for (int z = PLUG_FROM; z <= PLUG_TO; z++) for (int x = -PLUG_HALF; x <= PLUG_HALF; x++) for (int y = 1; y <= PLUG_HIGH; y++) out.add(new Block(x, y, z, EARTH));
        return out;
    }

    /** The three perches of a roost, from the lowest: the block in the middle of where one lands. */
    public static List<int[]> perches() {
        return List.of(new int[] {3, STEP, 0}, new int[] {0, 2 * STEP, 3}, new int[] {-6, 3 * STEP, 0});
    }

    private static void roost(List<Block> out) {
        String wood = "stripped_spruce_log";
        for (int y = 1; y < FLOOR; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (x == 0 || z == 0) out.add(new Block(x, y, z, wood + "[axis=y]"));
        // Round the trunk, each a flight over the last. The third reaches out past the rim, so that one rises beside it.
        for (int a = 2; a <= 4; a++) for (int b = -1; b <= 1; b++) {
            out.add(new Block(a, STEP, b, "spruce_planks"));
            out.add(new Block(b, 2 * STEP, a, "spruce_planks"));
        }
        for (int a = 2; a <= 7; a++) for (int b = -1; b <= 1; b++) out.add(new Block(-a, 3 * STEP, b, a < 5 && b == 0 ? wood + "[axis=x]" : "spruce_planks"));
        out.add(new Block(4, STEP + 1, -1, "lantern"));
        out.add(new Block(-1, 2 * STEP + 1, 4, "lantern"));
        out.add(new Block(-7, 3 * STEP + 1, 1, "lantern"));
        int r = (int) RIM;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!floor(x, z)) continue;
            out.add(new Block(x, FLOOR, z, "spruce_planks"));
            boolean rim = !floor(x + 1, z) || !floor(x - 1, z) || !floor(x, z + 1) || !floor(x, z - 1), post = Math.abs(x) == 3 && Math.abs(z) == 3;
            if (rim && !post && (x > -r || Math.abs(z) > 1)) out.add(new Block(x, FLOOR + 1, z, "spruce_fence"));
            for (int y = 1; post && y <= 3; y++) out.add(new Block(x, FLOOR + y, z, "spruce_fence"));
            if (Math.abs(x) <= 3 && Math.abs(z) <= 3) out.add(new Block(x, FLOOR + 4, z, (x & 1) == 0 ? "light_blue_wool" : "white_wool"));
        }
        ROOST.stall(out);
    }

    private static boolean floor(int x, int z) {
        return x * x + z * z <= RIM * RIM;
    }

    private static void burrow(List<Block> out) {
        int r = (int) MOUND;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.hypot(x, z);
            int high = d >= MOUND ? 0 : (int) Math.round(6.5 * Math.sqrt(1 - d * d / (MOUND * MOUND)));
            for (int y = 1; y <= high; y++) {
                if (way(x, y, z) || room(x, y, z)) continue;
                out.add(new Block(x, y, z, y == high ? TOP : EARTH));
            }
        }
        out.addAll(plug());
        for (int side : new int[] {-2, 2}) {
            out.add(new Block(side, 1, MOUTH, "mud_brick_wall"));
            out.add(new Block(side, 2, MOUTH, "lantern"));
        }
        BURROW.stall(out);
    }

    /** Where the two lights stand that show the way in: a step before it, as burrowing stops near anything built that isn't behind one. */
    private static final int MOUTH = PLUG_TO + 2;

    private static boolean way(int x, int y, int z) {
        return Math.abs(x) <= PLUG_HALF && z >= 0 && y <= PLUG_HIGH;
    }

    private static boolean room(int x, int y, int z) {
        double d = Math.hypot(x, z);
        return d <= ROOM && y <= 3 || d <= ROOM - 1.3 && y <= 4;
    }

    /** Two barrels with a light on each, and room between them to talk over. */
    private void stall(List<Block> out) {
        Block mark = mark();
        for (int side : new int[] {-1, 1}) {
            out.add(new Block(side * mark.x(), mark.y(), mark.z(), mark.state()));
            out.add(new Block(side * mark.x(), mark.y() + 1, mark.z(), "lantern"));
        }
    }
}
