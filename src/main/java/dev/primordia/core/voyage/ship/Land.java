package dev.primordia.core.voyage.ship;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The land as it is seen from a ship's windows: a model of it, not its blocks ({@link LandShape} makes blocks of it again).
 * Heights, blocks and trees are taken every few
 * blocks round the ship, in three rings that each reach four times as far as the one before with four times fewer
 * samples, and sent a tile at a time. What it may cost is capped here too: {@link Purse} and {@link Turn}.
 */
public final class Land {
    private Land() {}

    public static final int RINGS = 3;
    /** Squares along a tile's side, and tiles along a ring's. */
    public static final int SIDE = 16, ACROSS = 6;
    /** Samples along a tile's side, and in all of it. Tiles share their edges, so each can be drawn without its neighbours. */
    public static final int POINTS = SIDE + 1, ALL = POINTS * POINTS;
    /** The height of a sample with nothing below it, as beside a floating island. */
    public static final int NOTHING = -30_000;
    /** Looks a tile may have, so that the worst of them still fits in a message, and how tall a tree on it may be. */
    public static final int LOOKS = 40, MOST_TALL = 60;
    /** Blocks between two samples in the innermost ring. */
    public static final int STEP = 4;
    /** Bytes a second one player inside may be sent for what is outside their windows. */
    public static final int BYTES = 16 * 1024;
    /** Nanoseconds a tick the server may spend on it, for everyone together. */
    public static final long NANOS = 1_000_000;
    /** Ticks after which a tile is looked at again, in the innermost ring and in the others. */
    public static final int FRESH = 100, FRESH_FAR = 600;
    /** Where the haze begins to hide ships and where it hides everything, in blocks. */
    public static final float HAZE = 700, END = 2500;
    /** How far off other ships are shown, and how many. */
    public static final int SHIPS = 128, MOST_SHIPS = 8;

    public static int step(int ring) {
        return STEP << 2 * ring;
    }

    /** Blocks along a tile's side. */
    public static int wide(int ring) {
        return SIDE * step(ring);
    }

    /** A tile's place: which ring it belongs to and how many tiles from the middle of the world it is. */
    public record Spot(int ring, int x, int z) {
        public int x0() {
            return x * wide(ring);
        }

        public int z0() {
            return z * wide(ring);
        }

        /** Whether a ship at a place sees it, with {@code more} tiles to spare on each side. */
        public boolean near(double x, double z, int more) {
            int cx = first(ring, x), cz = first(ring, z);
            return this.x >= cx - more && this.x < cx + ACROSS + more && this.z >= cz - more && this.z < cz + ACROSS + more;
        }
    }

    /** The lowest tile of a ring round a place, on one axis. */
    private static int first(int ring, double at) {
        return (int) Math.round(at / wide(ring)) - ACROSS / 2;
    }

    /** The tiles a ship at a place sees, the ones to send first at the front. */
    public static List<Spot> round(double x, double z) {
        List<Spot> out = new ArrayList<>();
        for (int ring = 0; ring < RINGS; ring++) {
            int fx = first(ring, x), fz = first(ring, z), wide = wide(ring);
            List<Spot> own = new ArrayList<>();
            for (int i = 0; i < ACROSS; i++) for (int k = 0; k < ACROSS; k++) own.add(new Spot(ring, fx + i, fz + k));
            own.sort(Comparator.comparingDouble(s -> Math.hypot((s.x + 0.5) * wide - x, (s.z + 0.5) * wide - z)));
            out.addAll(own);
        }
        return out;
    }

    /**
     * What a spot is made of, by the numbers the game sends blocks and biomes with: the block on top, the one under it and
     * the one far below, whose biome colours them, and the colours of a planet's own grass and leaves or -1 for the biome's.
     */
    public record Look(int top, int under, int deep, int biome, int grass, int leaves) {
        public Look {
            if (top < 0 || under < 0 || deep < 0 || biome < 0) throw new IllegalArgumentException("Not a look");
        }
    }

    /**
     * A tile's samples, row by row along x.
     *
     * @param high  how high the solid ground is, under water too, or {@link #NOTHING}
     * @param water how high the water over it stands, or {@link #NOTHING} for dry land
     * @param look  which of the looks the spot has: the water's, where there is some
     * @param tall  how far over the ground the tree there reaches, or 0 for none, and {@code leaf} which look its leaves have
     */
    public record Tile(int[] high, int[] water, int[] look, int[] tall, int[] leaf, List<Look> looks) {
        public Tile {
            for (int[] a : new int[][]{high, water, look, tall, leaf}) if (a.length != ALL) throw new IllegalArgumentException("Not a tile: " + a.length);
            if (looks.isEmpty() || looks.size() > LOOKS) throw new IllegalArgumentException("Not a tile: " + looks.size() + " looks");
        }

        /** From the look of each sample and of the leaves over it. A spot of one look too many gets the first one. */
        public static Tile of(int[] high, int[] water, Look[] look, int[] tall, Look[] leaf) {
            Map<Look, Integer> all = new LinkedHashMap<>();
            int[] looks = new int[ALL], leaves = new int[ALL], trees = new int[ALL];
            for (int n = 0; n < ALL; n++) {
                looks[n] = index(all, look[n]);
                trees[n] = leaf[n] == null ? 0 : Math.max(0, Math.min(MOST_TALL, tall[n]));
                if (trees[n] > 0) leaves[n] = index(all, leaf[n]);
            }
            return new Tile(high.clone(), water.clone(), looks, trees, leaves, List.copyOf(all.keySet()));
        }

        private static int index(Map<Look, Integer> all, Look l) {
            Integer at = all.get(l);
            if (at != null) return at;
            if (all.size() >= LOOKS) return 0;
            all.put(l, all.size());
            return all.size() - 1;
        }

        /** As few bytes as is simple: heights as steps from their neighbour, the rest as runs. */
        public byte[] encode() {
            ByteArrayOutputStream out = new ByteArrayOutputStream(512);
            number(out, looks.size());
            for (Look l : looks) {
                number(out, l.top);
                number(out, l.under);
                number(out, l.deep);
                number(out, l.biome);
                out.write(l.grass < 0 && l.leaves < 0 ? 0 : 1);
                if (l.grass >= 0 || l.leaves >= 0) for (int c : new int[]{l.grass, l.leaves}) {
                    out.write(c >> 16);
                    out.write(c >> 8);
                    out.write(c);
                }
            }
            for (int n = 0; n < ALL; n++) {
                int d = high[n] - (n % POINTS > 0 ? high[n - 1] : n > 0 ? high[n - POINTS] : 0);
                number(out, d << 1 ^ d >> 31);
            }
            for (int[] a : new int[][]{water, look}) for (int n = 0; n < ALL; ) {
                int v = a[n], from = n;
                while (n < ALL && a[n] == v) n++;
                number(out, a == look ? v : v == NOTHING ? 0 : (v << 1 ^ v >> 31) + 1);
                number(out, n - from);
            }
            for (int n = 0; n < ALL; ) {
                int t = tall[n], l = leaf[n], from = n;
                while (n < ALL && tall[n] == t && (t == 0 || leaf[n] == l)) n++;
                out.write(t);
                if (t > 0) number(out, l);
                number(out, n - from);
            }
            return out.toByteArray();
        }

        /** Back from {@link #encode}. Throws an IllegalArgumentException for anything else. */
        public static Tile decode(byte[] bytes) {
            ByteArrayInputStream in = new ByteArrayInputStream(bytes);
            List<Look> looks = new ArrayList<>();
            for (int left = bounded(number(in), 1, LOOKS); left > 0; left--) {
                int top = number(in), under = number(in), deep = number(in), biome = number(in);
                boolean own = bounded(one(in), 0, 1) == 1;
                looks.add(new Look(top, under, deep, biome, own ? one(in) << 16 | one(in) << 8 | one(in) : -1, own ? one(in) << 16 | one(in) << 8 | one(in) : -1));
            }
            int[] high = new int[ALL], water = new int[ALL], look = new int[ALL], tall = new int[ALL], leaf = new int[ALL];
            for (int n = 0; n < ALL; n++) {
                int z = number(in);
                high[n] = (n % POINTS > 0 ? high[n - 1] : n > 0 ? high[n - POINTS] : 0) + (z >>> 1 ^ -(z & 1));
            }
            for (int[] a : new int[][]{water, look}) for (int n = 0; n < ALL; ) {
                int v = number(in), z = v - 1;
                if (a == look) bounded(v, 0, looks.size() - 1);
                else v = v == 0 ? NOTHING : z >>> 1 ^ -(z & 1);
                for (int run = bounded(number(in), 1, ALL - n); run > 0; run--) a[n++] = v;
            }
            for (int n = 0; n < ALL; ) {
                int t = bounded(one(in), 0, MOST_TALL), l = t == 0 ? 0 : bounded(number(in), 0, looks.size() - 1);
                for (int run = bounded(number(in), 1, ALL - n); run > 0; run--) {
                    tall[n] = t;
                    leaf[n++] = l;
                }
            }
            return new Tile(high, water, look, tall, leaf, List.copyOf(looks));
        }

        private static int bounded(int n, int lo, int hi) {
            if (n < lo || n > hi) throw new IllegalArgumentException("Not a tile");
            return n;
        }

        private static int one(ByteArrayInputStream in) {
            return bounded(in.read(), 0, 255);
        }

        private static void number(ByteArrayOutputStream out, int n) {
            for (; (n & ~127) != 0; n >>>= 7) out.write(n & 127 | 128);
            out.write(n);
        }

        private static int number(ByteArrayInputStream in) {
            int n = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = one(in);
                n |= (b & 127) << shift;
                if (b < 128) return n;
            }
            throw new IllegalArgumentException("Not a tile");
        }
    }

    /** What one player may still be sent: a share comes in each tick, and no more than a second's worth is kept. */
    public static final class Purse {
        private final int second;
        private double left;

        public Purse(int second) {
            this.second = second;
            left = second / 20.0;
        }

        public void tick() {
            left = Math.min(second, left + second / 20.0);
        }

        /** Takes that many bytes, or none and says no. */
        public boolean spend(int bytes) {
            if (bytes > left) return false;
            left -= bytes;
            return true;
        }
    }

    /** The server's time for this in one tick: work goes on piece by piece while there is {@link #more}. */
    public static final class Turn {
        private final long most;
        private final LongSupplier clock;
        private long began;

        public Turn(long most, LongSupplier clock) {
            this.most = most;
            this.clock = clock;
            began = clock.getAsLong();
        }

        public void begin() {
            began = clock.getAsLong();
        }

        public boolean more() {
            return clock.getAsLong() - began < most;
        }
    }

    /**
     * From a place in a ship's rooms to the same place in the ship that flies: the rooms are bigger than the hull, so an
     * eye at a cabin's window sees out from where that window is on the ship.
     *
     * @param room  a point in the rooms, counted from the plot's corner, and {@code hull} the same point on the ship, in blocks from its foot
     * @param flat  how many blocks of the ship one block of the rooms is, along the floor, and {@code up} the same for height
     */
    public record Frame(double[] room, double[] hull, double flat, double up) {
        /** @param middle the middle of a module on the ship, in blocks from its foot */
        public static Frame of(ShipLayout.Placed of, double[] middle) {
            ShipLayout.Placed p = of.heart(); // as ShipMesh.middle
            return new Frame(new double[]{(p.x() - Rooms.CELL_X + 0.5) * Rooms.ACROSS + 0.5, (p.y() + 0.5) * Rooms.UP + 0.5, (p.z() - Rooms.CELL_Z + 0.5) * Rooms.ACROSS + 0.5},
                    middle, ShipLayout.ACROSS / Rooms.ACROSS, ShipLayout.UP / Rooms.UP);
        }

        public double[] at(double x, double y, double z) {
            return new double[]{hull[0] + (x - room[0]) * flat, hull[1] + (y - room[1]) * up, hull[2] + (z - room[2]) * flat};
        }
    }
}
