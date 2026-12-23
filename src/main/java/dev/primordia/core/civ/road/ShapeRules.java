package dev.primordia.core.civ.road;

import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.Sculpt.Mode;

import java.util.Optional;

/**
 * What a Shaper's Hall orders: a marked site is levelled, raised, lowered or smoothed by the town's Earthworks crew over
 * some days. The ground moves by the ship Shaper's own rules ({@link Sculpt#change}), pass after pass; this says where
 * it ends up, what that costs and how much a crew does in a day. The Hall also lets the crew tunnel through a hill a
 * road meets. The numbers are our own: Spore has no landshaping in its Civilization stage.
 */
public final class ShapeRules {
    private ShapeRules() {}

    /** The longest side of a site. */
    public static final int MAX_SIDE = 16;
    /** The most blocks one order raises or lowers the ground. */
    public static final int MAX_DEPTH = 4;
    /** Ground further than this from the height it would be levelled to stays as it is. */
    public static final int MAX_LEVEL = 12;
    /** How many times Smooth goes over the site. */
    public static final int SMOOTH_PASSES = 4;
    /** Blocks moved for one material. */
    public static final int BLOCKS_PER_MATERIAL = 8;
    /** Columns each Earthworks citizen shapes a day. */
    public static final int PACE = 64;
    /** The longest tunnel, and what one costs: a sum, and more for each column. */
    public static final int MAX_TUNNEL = 48, TUNNEL_BASE = 20, TUNNEL_PER_COLUMN = 4;
    /** A tunnel has a timber frame every this many columns, and a lantern on every other one. */
    public static final int FRAME_EVERY = 4;

    /** What is done to a site, and by how many blocks for Raise and Lower. */
    public record Choice(Mode mode, int amount) {
        public static final Choice FIRST = new Choice(Mode.LEVEL, 0);
        /** How many there are: Level, Smooth, Raise 1 to 4, Lower 1 to 4. */
        public static final int COUNT = 2 + 2 * MAX_DEPTH;

        /** The choice at a place in the list, which wraps. */
        public static Choice of(int index) {
            int i = Math.floorMod(index, COUNT);
            if (i == 0) return FIRST;
            if (i == 1) return new Choice(Mode.SMOOTH, 0);
            return i < 2 + MAX_DEPTH ? new Choice(Mode.RAISE, i - 1) : new Choice(Mode.LOWER, i - 1 - MAX_DEPTH);
        }

        public int index() {
            return switch (mode) {
                case LEVEL -> 0;
                case SMOOTH -> 1;
                case RAISE -> 1 + amount;
                case LOWER -> 1 + MAX_DEPTH + amount;
            };
        }

        public Choice next() {
            return of(index() + 1);
        }

        int passes() {
            return switch (mode) {
                case LEVEL -> MAX_LEVEL;
                case SMOOTH -> SMOOTH_PASSES;
                default -> amount;
            };
        }
    }

    /** A marked site: two corners, both inside it, and the height of the first, which Level brings the ground to. */
    public record Site(int x0, int z0, int x1, int z1, int y) {
        public int minX() { return Math.min(x0, x1); }
        public int minZ() { return Math.min(z0, z1); }
        public int width() { return Math.abs(x1 - x0) + 1; }
        public int depth() { return Math.abs(z1 - z0) + 1; }
        public int columns() { return width() * depth(); }
        public int midX() { return minX() + width() / 2; }
        public int midZ() { return minZ() + depth() / 2; }

        /** Column {@code i}, row by row. */
        public int x(int i) { return minX() + i % width(); }
        public int z(int i) { return minZ() + i / width(); }

        public boolean tooBig() {
            return width() > MAX_SIDE || depth() > MAX_SIDE;
        }
    }

    /**
     * The height each column of a site ends at, by {@link Site#x}'s numbering; {@link Sculpt#NONE} where there is no
     * ground to be seen.
     *
     * @param ground the height of the ground now, by world position, round the site as well as in it
     */
    public static int[] targets(Choice c, Site site, Sculpt.Ground ground) {
        int w = site.width() + 2, d = site.depth() + 2;
        int[] now = new int[w * d]; // with a rim, which Smooth looks at and nothing changes
        for (int i = 0; i < now.length; i++) now[i] = ground.at(site.minX() - 1 + i % w, site.minZ() - 1 + i / w);
        boolean[] still = new boolean[now.length];
        for (int i = 0; i < now.length; i++) still[i] = c.mode() == Mode.LEVEL && now[i] != Sculpt.NONE && Math.abs(now[i] - site.y()) > MAX_LEVEL;
        for (int pass = 0; pass < c.passes(); pass++) {
            int[] was = now.clone();
            for (int z = 1; z < d - 1; z++) for (int x = 1; x < w - 1; x++) {
                int at = z * w + x, px = x, pz = z;
                // Every column counts as the middle of the brush, so a site is raised evenly and not into a hill.
                if (!still[at]) now[at] += Sculpt.change(c.mode(), 0, 0, 1, pass, site.y(), (dx, dz) -> was[(pz + dz) * w + px + dx]);
            }
        }
        int[] out = new int[site.columns()];
        for (int i = 0; i < out.length; i++) out[i] = now[(i / site.width() + 1) * w + i % site.width() + 1];
        return out;
    }

    /** Materials for moving {@code blocks}: one for every 8, rounded up. */
    public static int price(int blocks) {
        return (blocks + BLOCKS_PER_MATERIAL - 1) / BLOCKS_PER_MATERIAL;
    }

    /** Columns a crew shapes in a day. */
    public static int perDay(int crew) {
        return Math.max(0, Math.min(crew, RoadRules.MAX_CREW)) * PACE;
    }

    /** What a tunnel costs, or empty if it is longer than a Hall can dig. */
    public static Optional<Integer> tunnelPrice(int length) {
        return length <= 0 || length > MAX_TUNNEL ? Optional.empty() : Optional.of(TUNNEL_BASE + TUNNEL_PER_COLUMN * length);
    }
}
