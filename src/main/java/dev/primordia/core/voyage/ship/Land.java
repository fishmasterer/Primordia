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
 * The land as it is seen from a ship's windows: a model of it, not its blocks. Heights and colours are taken every few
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
    /** Blocks between two samples in the innermost ring. */
    public static final int STEP = 4;
    /** Bytes a second one player inside may be sent for what is outside their windows. */
    public static final int BYTES = 16 * 1024;
    /** Nanoseconds a tick the server may spend on it, for everyone together. */
    public static final long NANOS = 1_000_000;
    /** Ticks after which a tile is looked at again, in the innermost ring and in the others. */
    public static final int FRESH = 100, FRESH_FAR = 600;
    /** Where the haze begins and where it hides everything, in blocks. */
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

    /** A tile's samples, row by row along x: how high the surface is and its colour. */
    public record Tile(int[] high, int[] rgb) {
        public Tile {
            if (high.length != ALL || rgb.length != ALL) throw new IllegalArgumentException("Not a tile: " + high.length + ", " + rgb.length);
        }

        public int high(int i, int k) {
            return high[k * POINTS + i];
        }

        public int rgb(int i, int k) {
            return rgb[k * POINTS + i];
        }

        /** As few bytes as is simple: heights as steps from their neighbour, colours as runs from a list. */
        public byte[] encode() {
            ByteArrayOutputStream out = new ByteArrayOutputStream(512);
            Map<Integer, Integer> colours = new LinkedHashMap<>();
            for (int c : rgb) colours.putIfAbsent(c & 0xFFFFFF, colours.size());
            number(out, colours.size());
            for (int c : colours.keySet()) {
                out.write(c >> 16);
                out.write(c >> 8);
                out.write(c);
            }
            for (int n = 0; n < ALL; n++) {
                int d = high[n] - (n % POINTS > 0 ? high[n - 1] : n > 0 ? high[n - POINTS] : 0);
                number(out, d << 1 ^ d >> 31);
            }
            for (int n = 0; n < ALL; ) {
                int c = rgb[n] & 0xFFFFFF, from = n;
                while (n < ALL && (rgb[n] & 0xFFFFFF) == c) n++;
                number(out, colours.get(c));
                number(out, n - from);
            }
            return out.toByteArray();
        }

        /** Back from {@link #encode}. Throws an IllegalArgumentException for anything else. */
        public static Tile decode(byte[] bytes) {
            ByteArrayInputStream in = new ByteArrayInputStream(bytes);
            int[] colours = new int[bounded(number(in), 1, ALL)], high = new int[ALL], rgb = new int[ALL];
            for (int i = 0; i < colours.length; i++) colours[i] = one(in) << 16 | one(in) << 8 | one(in);
            for (int n = 0; n < ALL; n++) {
                int z = number(in);
                high[n] = (n % POINTS > 0 ? high[n - 1] : n > 0 ? high[n - POINTS] : 0) + (z >>> 1 ^ -(z & 1));
            }
            for (int n = 0; n < ALL; ) {
                int c = colours[bounded(number(in), 0, colours.length - 1)];
                for (int run = bounded(number(in), 1, ALL - n); run > 0; run--) rgb[n++] = c;
            }
            return new Tile(high, rgb);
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
            double cell = ShipLayout.PIXELS / 16.0;
            return new Frame(new double[]{(p.x() - ShipClass.C.x0 + 0.5) * Rooms.ACROSS + 0.5, (p.y() + 0.5) * Rooms.UP + 0.5, (p.z() - ShipClass.C.z0 + 0.5) * Rooms.ACROSS + 0.5},
                    middle, cell / Rooms.ACROSS, cell / Rooms.UP);
        }

        public double[] at(double x, double y, double z) {
            return new double[]{hull[0] + (x - room[0]) * flat, hull[1] + (y - room[1]) * up, hull[2] + (z - room[2]) * flat};
        }
    }
}
