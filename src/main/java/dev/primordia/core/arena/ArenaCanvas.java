package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static dev.primordia.core.arena.ArenaPlan.HIGH;
import static dev.primordia.core.arena.ArenaPlan.LOW;

/** The blocks of an arena while it is being laid, and the brushes that lay them. */
final class ArenaCanvas {
    static final String AIR = "air";
    private static final int TALL = HIGH - LOW + 1;

    /** A block for each spot. */
    @FunctionalInterface
    interface Brush {
        String at(int x, int y, int z);
    }

    /** A number for each column. */
    @FunctionalInterface
    interface Lie {
        double at(int x, int z);
    }

    /** It reaches this far from its middle, along x and along z. */
    private final int half;
    private final byte[] cells;
    private final List<String> palette = new ArrayList<>(List.of(AIR));
    private final Map<String, Integer> numbers = new HashMap<>(Map.of(AIR, 0));
    /** Its own dice, so an arena comes out the same whoever asks for it. */
    final Random dice;
    private final int salt;

    ArenaCanvas(long seed) {
        this(seed, ArenaPlan.HALF);
    }

    ArenaCanvas(long seed, int half) {
        this.half = half;
        cells = new byte[half * 2 * half * 2 * TALL];
        dice = new Random(seed);
        salt = (int) (seed ^ seed >>> 32);
    }

    // ---- one block ---------------------------------------------------------------------------------------------

    private int cell(int x, int y, int z) {
        return x < -half || x >= half || z < -half || z >= half || y < LOW || y > HIGH ? -1 : ((x + half) * half * 2 + z + half) * TALL + y - LOW;
    }

    int number(int x, int y, int z) {
        int c = cell(x, y, z);
        return c < 0 ? 0 : cells[c] & 0xFF;
    }

    String get(int x, int y, int z) {
        return palette.get(number(x, y, z));
    }

    List<String> palette() {
        return Collections.unmodifiableList(palette);
    }

    boolean free(int x, int y, int z) {
        return number(x, y, z) == 0;
    }

    void set(int x, int y, int z, String block) {
        int c = cell(x, y, z);
        if (c < 0) return;
        Integer n = numbers.get(block);
        if (n == null) {
            n = palette.size();
            if (n > 255) throw new IllegalStateException("Too many kinds of block in one arena");
            palette.add(block);
            numbers.put(block, n);
        }
        cells[c] = n.byteValue();
    }

    /** Only where nothing stands yet. */
    void fill(int x, int y, int z, String block) {
        if (free(x, y, z)) set(x, y, z, block);
    }

    /** What nobody can stand on, by name or by how the name starts. */
    private static final Set<String> THIN = Set.of(AIR, "water", "vine", "short_grass", "tall_grass", "fern", "chain", "snow", "moss_carpet", "pointed_dripstone", "dead_bush", "wheat", "ladder", "kelp", "kelp_plant",
            "seagrass", "fire", "lily_pad", "rail", "hanging_roots", "cobweb", "sugar_cane", "leaf_litter", "brown_mushroom", "red_mushroom", "dandelion", "poppy", "cornflower");

    /** Whether somebody can stand on it: neither air, water, a plant nor a leaf. */
    static boolean solid(String block) {
        int state = block.indexOf('[');
        String name = state < 0 ? block : block.substring(0, state);
        return !(THIN.contains(name) || name.endsWith("_leaves") || name.endsWith("_fan") || name.endsWith("_coral"));
    }

    /** Set for an arena under the sea, where people stand in the water. */
    boolean drowned;

    private boolean open(int x, int y, int z) {
        String b = get(x, y, z);
        return !solid(b) && (drowned || !b.equals("water"));
    }

    /** The lowest dry height with three blocks of room over solid ground; 0 where there is none. */
    int ground(int x, int z) {
        for (int y = LOW + 1; y < HIGH - 3; y++)
            if (solid(get(x, y - 1, z)) && open(x, y, z) && open(x, y + 1, z) && open(x, y + 2, z)) return y;
        return 0;
    }

    // ---- noise -------------------------------------------------------------------------------------------------

    /** Smooth noise from 0 to 1; {@code often} is how many lumps there are to a block. */
    double noise(double x, double z, double often, int channel) {
        x *= often;
        z *= often;
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        fx *= fx * (3 - 2 * fx);
        fz *= fz * (3 - 2 * fz);
        double near = lump(ix, iz, channel) * (1 - fx) + lump(ix + 1, iz, channel) * fx, far = lump(ix, iz + 1, channel) * (1 - fx) + lump(ix + 1, iz + 1, channel) * fx;
        return near * (1 - fz) + far * fz;
    }

    private double lump(int x, int z, int channel) {
        int n = x * 374761393 + z * 668265263 + (channel + salt) * 982451653;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65535.0;
    }

    double roll(double from, double to) {
        return from + (to - from) * dice.nextDouble();
    }

    // ---- brushes -----------------------------------------------------------------------------------------------

    /** Ground: {@code height} is the first free block of a column, with one block of {@code cover} and three of {@code under}. */
    void land(Lie height, Brush cover, String under, String deep) {
        for (int x = -half; x < half; x++) for (int z = -half; z < half; z++) {
            int top = Math.min(HIGH, (int) Math.round(height.at(x, z)));
            for (int y = LOW; y < top - 4; y++) set(x, y, z, deep);
            for (int y = Math.max(LOW, top - 4); y < top - 1; y++) set(x, y, z, under);
            set(x, top - 1, z, cover.at(x, top - 1, z));
        }
    }

    /** A ball, flattened to {@code tall}, with a ragged skin: {@code ragged} of the outer blocks are left out. */
    void ball(double cx, double cy, double cz, double wide, double tall, double ragged, boolean over, Brush brush) {
        for (int x = (int) Math.floor(cx - wide); x <= cx + wide; x++) for (int y = (int) Math.floor(cy - tall); y <= cy + tall; y++) for (int z = (int) Math.floor(cz - wide); z <= cz + wide; z++) {
            double dx = (x - cx) / wide, dy = (y - cy) / tall, dz = (z - cz) / wide, d = dx * dx + dy * dy + dz * dz;
            if (d > 1 || d > 0.6 && dice.nextDouble() < ragged) continue;
            if (over || free(x, y, z)) set(x, y, z, brush.at(x, y, z));
        }
    }

    /** A round beam from one spot to another, {@code thick} at the start and {@code thin} at the end. */
    void beam(double ax, double ay, double az, double bx, double by, double bz, double thick, double thin, Brush brush) {
        int steps = (int) (Math.max(Math.abs(bx - ax), Math.max(Math.abs(by - ay), Math.abs(bz - az))) * 2) + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps, r = thick + (thin - thick) * t;
            int cx = (int) Math.round(ax + (bx - ax) * t), cy = (int) Math.round(ay + (by - ay) * t), cz = (int) Math.round(az + (bz - az) * t), q = (int) Math.ceil(r);
            for (int x = -q; x <= q; x++) for (int y = -q; y <= q; y++) for (int z = -q; z <= q; z++)
                if (x * x + y * y + z * z <= r * r + 0.3) set(cx + x, cy + y, cz + z, brush.at(cx + x, cy + y, cz + z));
        }
    }

    /** A flat round of blocks. */
    void disc(int cx, int y, int cz, double wide, String block) {
        int q = (int) Math.ceil(wide);
        for (int x = -q; x <= q; x++) for (int z = -q; z <= q; z++) if (Math.hypot(x, z) <= wide + 0.2) set(cx + x, y, cz + z, block);
    }

    /** Vines down from {@code top}, held by whatever they hang on: to the side if there is a wall, else from above. */
    void vine(int x, int top, int z, int bottom) {
        String side = solid(get(x, top, z - 1)) ? "north" : solid(get(x, top, z + 1)) ? "south" : solid(get(x - 1, top, z)) ? "west" : solid(get(x + 1, top, z)) ? "east" : null;
        if (side == null) {
            if (free(x, top + 1, z)) return;
            side = "north";
        }
        for (int y = top; y >= bottom && free(x, y, z); y--) set(x, y, z, "vine[" + side + "=true]");
    }

    /** Small plants on the open ground inside the arena and a little past it: one column in {@code every}. */
    void plants(int every, String soil, Lie bare, String... kinds) {
        for (int x = -62; x <= 62; x++) for (int z = -62; z <= 62; z++) {
            if (dice.nextInt(every) != 0 || bare.at(x, z) > 0) continue;
            int y = ground(x, z);
            if (free(x, y, z) && get(x, y - 1, z).startsWith(soil)) set(x, y, z, kinds[dice.nextInt(kinds.length)]);
        }
    }

    /** How far a block along an axis is written: logs lie the way they run. */
    static String along(String log, double dx, double dy, double dz) {
        double x = Math.abs(dx), y = Math.abs(dy), z = Math.abs(dz);
        return log + "[axis=" + (y >= x && y >= z ? "y" : x >= z ? "x" : "z") + "]";
    }

    /** Rock in bands by height, bent a little, under one block of {@code cover}. */
    void bands(Lie height, Brush cover, String... bands) {
        for (int x = -half; x < half; x++) for (int z = -half; z < half; z++) {
            int top = Math.min(HIGH, (int) Math.round(height.at(x, z))), bend = (int) (noise(x, z, 0.05, 90) * 3);
            for (int y = LOW; y < top - 1; y++) set(x, y, z, bands[Math.floorMod(y + bend, bands.length)]);
            set(x, top - 1, z, cover.at(x, top - 1, z));
        }
    }

    /** How flat to keep the ground here: 0 where the apex and the players start, 1 away from them. */
    static double calm(ArenaPlan.Layout out, double x, double z) {
        return Math.min(1, Math.min(Math.hypot(x - out.apexX, z - out.apexZ) / 9, Math.hypot(x / 2.2, z - out.startZ) / 8));
    }

    /** {@link #beam} of logs, laid the way it runs. */
    void trunk(String log, double ax, double ay, double az, double bx, double by, double bz, double thick, double thin) {
        String b = along(log, bx - ax, by - ay, bz - az);
        beam(ax, ay, az, bx, by, bz, thick, thin, (x, y, z) -> b);
    }
}
