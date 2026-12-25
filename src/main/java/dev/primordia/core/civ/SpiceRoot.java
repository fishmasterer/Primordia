package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * The cave under a Spice wellspring, where more of its spice lies: its state, its shape, and the ramp a rival city digs down
 * to it over a few days. Our own: Spore has nothing underground. Pure; the blocks are {@code home.SpiceRoots}.
 *
 * @param state   whether the cave is there yet
 * @param y       the height of the air just over its floor
 * @param store   what there is to fetch in it
 * @param reached whether anybody has got into it, by a tunnel of their own or by a city's
 * @param dug     days a city has dug toward it
 * @param spin    which of the four ways round the ramp goes down, or -1 before one is chosen
 * @param steps   how many {@link #ramp} steps lie between the cave and the ground above
 * @param cut     how many of them are open, counted from the top
 * @param parked  whether a vehicle has stood in it to load, and where, which is where crews go
 */
public record SpiceRoot(State state, int y, int store, boolean reached, int dug, int spin, int steps, int cut, boolean parked, double parkX, double parkY, double parkZ) {
    public enum State {
        /** This wellspring has no cave: it isn't a spice one, or there was no room. */
        NONE,
        /** Its land hasn't been loaded since it got one, or somebody stands in the way. */
        WAITING,
        OPEN;

        public static State byId(String id) {
            for (State s : values()) if (s.name().equalsIgnoreCase(id)) return s;
            return NONE;
        }
    }

    public static final SpiceRoot NONE = new SpiceRoot(State.NONE, 0, 0, false, 0, -1, 0, 0, false, 0, 0, 0);

    /** How far under the ground its floor is, the deeper tries when something is in the way, and the lowest it may be. */
    public static final int[] DEPTHS = {40, 48, 56};
    public static final int LOWEST = -50;
    /** The hollow reaches this far from its middle, and the shell round it one more. */
    public static final int REACH = 4, SHELL = REACH + 1;
    /** The highest the hollow is, over its floor. */
    public static final int TALL = 5;
    /** A vehicle this near its middle loads from it. */
    public static final int LOAD_RANGE = 8;
    /** The ramp's middle line runs this far from the wellspring's middle, and its outer side one more. */
    public static final int RING = 7, RAMP_REACH = RING + 1;
    /** The clear height over the ramp, which leaves room for a vehicle that is on its way up a step. */
    public static final int HEADROOM = 4;
    /** The most steps a ramp may have. */
    public static final int MOST_STEPS = 400;

    /** What a wellspring of this kind starts with. */
    public static SpiceRoot fresh(Wellsprings.Kind kind) {
        return kind == Wellsprings.Kind.GOLD ? new SpiceRoot(State.WAITING, 0, WellspringTuning.now().caveStore(), false, 0, -1, 0, 0, false, 0, 0, 0) : NONE;
    }

    public boolean open() {
        return state == State.OPEN;
    }

    public SpiceRoot withStore(int n) {
        return new SpiceRoot(state, y, Math.max(0, n), reached, dug, spin, steps, cut, parked, parkX, parkY, parkZ);
    }

    public SpiceRoot opened(int floor) {
        return new SpiceRoot(State.OPEN, floor, store, reached, dug, spin, steps, cut, parked, parkX, parkY, parkZ);
    }

    public SpiceRoot found() {
        return new SpiceRoot(state, y, store, true, dug, spin, steps, cut, parked, parkX, parkY, parkZ);
    }

    public SpiceRoot ramped(int way, int long_) {
        return new SpiceRoot(state, y, store, reached, dug, way, long_, 0, parked, parkX, parkY, parkZ);
    }

    public SpiceRoot cutTo(int n) {
        return new SpiceRoot(state, y, store, reached || steps > 0 && n >= steps, dug, spin, steps, n, parked, parkX, parkY, parkZ);
    }

    public SpiceRoot parkedAt(double px, double py, double pz) {
        return new SpiceRoot(state, y, store, reached, dug, spin, steps, cut, true, px, py, pz);
    }

    public SpiceRoot unparked() {
        return new SpiceRoot(state, y, store, reached, dug, spin, steps, cut, false, 0, 0, 0);
    }

    /** After a dawn: its store gains a little. */
    public SpiceRoot refilled() {
        if (state == State.NONE) return this;
        WellspringTuning t = WellspringTuning.now();
        return withStore(Math.max(store, Math.min(t.caveStore(), store + t.caveRefill())));
    }

    /** After a dawn on which a city held the wellspring. */
    public SpiceRoot dugOn() {
        int most = WellspringTuning.now().digDays();
        return state == State.NONE || dug >= most ? this : new SpiceRoot(state, y, store, reached, dug + 1, spin, steps, cut, parked, parkX, parkY, parkZ);
    }

    /** How many steps of the ramp should be open by now. A city that has dug all its days is through. */
    public int due() {
        int days = WellspringTuning.now().digDays();
        return days <= 0 ? dug > 0 ? steps : 0 : (int) Math.min(steps, (long) steps * dug / days);
    }

    // ---- shape --------------------------------------------------------------------------------------------------

    /** How high the hollow is over the floor here, or 0 outside it: highest in the middle, with its corners off. */
    public static int hollow(int dx, int dz) {
        if (Math.abs(dx) > REACH || Math.abs(dz) > REACH) return 0;
        double d = Math.sqrt(dx * dx + dz * dz);
        return d > 5 ? 0 : d > 4 ? 3 : d > 2.5 ? 4 : TALL;
    }

    /** One column of a step: where it is from the wellspring's middle. */
    public record Column(int dx, int dz) {}

    /** One step of the ramp: its columns, and how high its floor is over the cave's, in half blocks. */
    public record Step(List<Column> columns, int half) {
        /** The height of the block or slab that is walked on, from the cave's lowest air: -1 is level with its floor. */
        public int floor() {
            return half % 2 == 0 ? half / 2 - 1 : half / 2;
        }

        public boolean slab() {
            return half % 2 != 0;
        }

        /** The lowest block over that which is open. */
        public int air() {
            return floor() + 1;
        }

        /** The highest open one. */
        public int top() {
            return half / 2 + HEADROOM - 1;
        }
    }

    /**
     * The ramp's {@code n} lowest steps, from the cave up: out through its wall, then round and round it, 3 wide, half a block a
     * step so that wheels can climb it, and flat at the corners. {@code spin} turns the whole of it by quarters.
     */
    public static List<Step> ramp(int spin, int n) {
        List<Step> out = new ArrayList<>();
        // Out of the cave: from its edge to the ring's outer side.
        List<Column> door = new ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int z = REACH; z <= RAMP_REACH; z++) door.add(turned(x, -z, spin));
        out.add(new Step(List.copyOf(door), 0));
        int half = 0, side = 0, along = 2;
        while (out.size() < n) {
            List<Column> c = new ArrayList<>();
            if (along < RING - 1) {
                half++;
                for (int w = RING - 1; w <= RAMP_REACH; w++) c.add(turned(along, -w, spin + side));
                along++;
            } else {
                for (int a = RING - 1; a <= RAMP_REACH; a++) for (int w = RING - 1; w <= RAMP_REACH; w++) c.add(turned(a, -w, spin + side));
                side++;
                along = -(RING - 2);
            }
            out.add(new Step(List.copyOf(c), half));
        }
        return n <= 0 ? List.of() : out;
    }

    private static Column turned(int x, int z, int quarters) {
        return switch (Math.floorMod(quarters, 4)) {
            case 1 -> new Column(-z, x);
            case 2 -> new Column(-x, -z);
            case 3 -> new Column(z, -x);
            default -> new Column(x, z);
        };
    }
}
