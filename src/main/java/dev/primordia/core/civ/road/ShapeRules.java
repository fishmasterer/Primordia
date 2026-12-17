package dev.primordia.core.civ.road;

import java.util.Optional;

/**
 * The Shaper's Hall's earthwork orders (cities-shape-the-world design, step 7): you mark two corners with Shaper's
 * Stakes and pick an order, and the town's Earthworks crew does it over a few days. Level flattens a site to the
 * first stake's height; Raise and Lower move the marked ground up or down by 1 to 4 blocks. All of it on your own
 * claimed land, on natural ground only. Tunnels on a route line are paid at the road's marker once the Hall stands.
 */
public final class ShapeRules {
    private ShapeRules() {
    }

    /** The widest a marked site may be on either side. */
    public static final int MAX_SIDE = 16;
    /** The most a Raise or Lower order moves the ground. */
    public static final int MAX_DEPTH = 4;
    /** Blocks moved for one material. */
    public static final int BLOCKS_PER_MATERIAL = 8;
    /** Columns each Earthworks citizen shapes a day. */
    public static final int PACE = 64;
    /** The longest tunnel a Shaper's Hall can order. */
    public static final int MAX_TUNNEL = 48;
    /** A tunnel's timber frame every this many columns, with a lantern on every other one. */
    public static final int FRAME_EVERY = 4;

    public enum Kind {
        LEVEL("Level"), RAISE("Raise"), LOWER("Lower");

        public final String displayName;

        Kind(String displayName) {
            this.displayName = displayName;
        }
    }

    /** An order and its amount: Level has none, Raise and Lower move 1 to {@link #MAX_DEPTH} blocks. */
    public record Choice(Kind kind, int amount) {
        public static final Choice FIRST = new Choice(Kind.LEVEL, 0);

        /** The next choice in the list, wrapping: Level, Raise 1 to 4, Lower 1 to 4. */
        public Choice next() {
            return switch (kind) {
                case LEVEL -> new Choice(Kind.RAISE, 1);
                case RAISE -> amount < MAX_DEPTH ? new Choice(Kind.RAISE, amount + 1) : new Choice(Kind.LOWER, 1);
                case LOWER -> amount < MAX_DEPTH ? new Choice(Kind.LOWER, amount + 1) : FIRST;
            };
        }

        public String label() {
            return kind == Kind.LEVEL ? kind.displayName : kind.displayName + " " + amount;
        }

        public int index() {
            return kind == Kind.LEVEL ? 0 : kind == Kind.RAISE ? amount : MAX_DEPTH + amount;
        }

        public static Choice of(int index) {
            if (index <= 0 || index > 2 * MAX_DEPTH) return FIRST;
            return index <= MAX_DEPTH ? new Choice(Kind.RAISE, index) : new Choice(Kind.LOWER, index - MAX_DEPTH);
        }
    }

    /** A marked site: the two corners (inclusive) and the first stake's height. */
    public record Site(int x0, int z0, int x1, int z1, int y) {
        public int minX() { return Math.min(x0, x1); }
        public int maxX() { return Math.max(x0, x1); }
        public int minZ() { return Math.min(z0, z1); }
        public int maxZ() { return Math.max(z0, z1); }
        public int width() { return maxX() - minX() + 1; }
        public int depth() { return maxZ() - minZ() + 1; }
        public int columns() { return width() * depth(); }

        /** Column {@code i} in row order. */
        public int x(int i) { return minX() + i % width(); }
        public int z(int i) { return minZ() + i / width(); }

        public boolean tooBig() {
            return width() > MAX_SIDE || depth() > MAX_SIDE;
        }
    }

    /** The height the ground at a column should end at, given its height now. */
    public static int target(Choice c, Site site, int ground) {
        return switch (c.kind()) {
            case LEVEL -> site.y();
            case RAISE -> ground + c.amount();
            case LOWER -> ground - c.amount();
        };
    }

    /** What an order costs for {@code moved} blocks: 1 material per 8, at least 1. */
    public static int price(int moved) {
        return Math.max(1, (moved + BLOCKS_PER_MATERIAL - 1) / BLOCKS_PER_MATERIAL);
    }

    /** Columns shaped a day by {@code crew} Earthworks citizens. */
    public static int perDay(int crew) {
        return Math.max(0, crew) * PACE;
    }

    /** What a tunnel through a hill costs: 20 plus 4 a column, or nothing if it is longer than a Hall can dig. */
    public static Optional<Integer> tunnelPrice(int length) {
        if (length <= 0 || length > MAX_TUNNEL) return Optional.empty();
        return Optional.of(20 + 4 * length);
    }
}
