package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * The tunnel a boring wagon digs: 3 wide, level or half a block up or down for each block ahead, a slice at a time. Pure; what may be
 * dug, and by whom, is {@code civ.vehicle.Boring}.
 */
public final class BoreRules {
    private BoreRules() {}

    /** Ticks for a slice, a block of tunnel. */
    public static final int SLICE_TICKS = 60;
    /** Slices for one coal. */
    public static final int A_COAL = 8;
    /** Its driver is told where the nearest spice cave of their town is, this near a wellspring it holds. */
    public static final int TELLS_OF_WELL = 96;
    /** Blocks between the torches it hangs. */
    public static final int TORCHES = 8;
    /** It stops this far short of land that somebody else has claimed. */
    public static final int CLEAR_OF_LAND = 8;
    /** It stops this far short of anything built. */
    public static final int CLEAR_OF_BUILT = 3;
    /** Looking further up or down than this, in degrees, digs up or down. */
    public static final double LOOK = 25;
    /** The clear height of a level tunnel, and of one that slopes. */
    public static final int TALL = 3, TALL_SLOPE = 4;

    /** The four ways a tunnel goes. */
    public enum Way {
        SOUTH(0, 1), WEST(-1, 0), NORTH(0, -1), EAST(1, 0);

        public final int dx, dz;

        Way(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        /** The one a vehicle faces, by its yaw. */
        public static Way of(double yaw) {
            return values()[Math.floorMod((int) Math.round(yaw / 90), 4)];
        }

        public float yaw() {
            return CrewOrders.wrap(ordinal() * 90);
        }
    }

    /** What digging goes by: 1 up, -1 down, 0 level, for whoever looks this far down in degrees. */
    public static int grade(double pitch) {
        return pitch < -LOOK ? 1 : pitch > LOOK ? -1 : 0;
    }

    /** A block in a slice. */
    public record Cell(int x, int y, int z) {}

    /**
     * A slice of tunnel.
     *
     * @param x     its middle block
     * @param half  how high its floor is walked on, in half blocks
     * @param grade how it got there from the slice before
     */
    public record Slice(int x, int z, Way way, int half, int grade) {
        /** The next one on. */
        public Slice next(int up) {
            return new Slice(x + way.dx, z + way.dz, way, half + up, up);
        }

        public boolean slab() {
            return Math.floorMod(half, 2) != 0;
        }

        /** The block walked on, or the slab. */
        public int floor() {
            return slab() ? Math.floorDiv(half, 2) : Math.floorDiv(half, 2) - 1;
        }

        /** The lowest open block, and the highest. */
        public int air() {
            return floor() + 1;
        }

        public int top() {
            return air() + (grade == 0 && !slab() ? TALL : TALL_SLOPE) - 1;
        }

        /** Its three columns, the middle one first. */
        public List<Cell> across(int y) {
            return List.of(new Cell(x, y, z), new Cell(x - way.dz, y, z + way.dx), new Cell(x + way.dz, y, z - way.dx));
        }

        /** All that has to be open: from the floor's slab, where there is one, to the roof. */
        public List<Cell> open() {
            List<Cell> out = new ArrayList<>();
            for (int y = slab() ? floor() : air(); y <= top(); y++) out.addAll(across(y));
            return out;
        }

        /** What must hold the floor up. */
        public List<Cell> under() {
            return across(slab() ? floor() - 1 : floor());
        }

        /** Whether anything within {@code far} of the slice is in this place: beside it, over and under it and ahead, but not behind, where its own tunnel is. */
        public List<Cell> round(int far) {
            List<Cell> out = new ArrayList<>();
            for (int a = 0; a <= far; a++)
                for (int w = -1 - far; w <= 1 + far; w++)
                    for (int y = floor() - far; y <= top() + far; y++) out.add(new Cell(x + way.dx * a - way.dz * w, y, z + way.dz * a + way.dx * w));
            return out;
        }

        /** How far ahead of a place its middle is. */
        public double ahead(double px, double pz) {
            return (x + 0.5 - px) * way.dx + (z + 0.5 - pz) * way.dz;
        }
    }

    /**
     * The slice a wagon digs next. A slope is changed only from a whole block, so that rails fit on it: from a slab it goes on as it went.
     *
     * @param last the one it dug before, or null
     * @param half how high the wagon stands, in half blocks
     * @param wide half of how wide the box it moves as is, and {@code front} how far its head reaches: it digs from the one to the other
     * @return null while the tunnel is open as far as its head reaches
     */
    public static Slice next(Slice last, double x, double z, int half, Way way, int grade, double wide, double front) {
        if (last != null && last.way == way) {
            double far = last.ahead(x, z);
            boolean inLine = Math.abs((last.x + 0.5 - x) * way.dz) + Math.abs((last.z + 0.5 - z) * way.dx) < 1.5;
            if (inLine && far > wide - 1.5 && far < front + 3) return far + 0.5 >= front ? null : last.next(last.slab() ? last.grade < 0 ? -1 : 1 : grade);
        }
        double a = wide + 0.3;
        if (Math.floorMod(half, 2) != 0 && grade == 0) grade = -1;
        return new Slice((int) Math.floor(x + way.dx * a), (int) Math.floor(z + way.dz * a), way, half + grade, grade);
    }

    /** Whether a torch belongs in this slice: every eighth along the way it goes, wherever it began. */
    public static boolean lit(Slice s) {
        return Math.floorMod(s.way().dx != 0 ? s.x() : s.z(), TORCHES) == 0;
    }

    /**
     * Along the tunnel's middle, the way the rail in a slice goes up: 1 ahead, -1 back, 0 on the level. A slope is a block for two slices, so
     * the rail climbs it in the one with a slab, and lies flat in the other.
     */
    public static int climbs(Slice s) {
        return s.slab() ? s.grade() >= 0 ? 1 : -1 : 0;
    }

    /** The height of the block the rail is in. On a slope it stands where the slab would. */
    public static int railY(Slice s) {
        return s.slab() ? s.floor() : s.air();
    }
}
