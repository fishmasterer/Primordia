package dev.primordia.core.battle;

import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

/**
 * A battlefield as the battle AI sees it: height, water, wood and solid things, read once into a grid (docs/battle-ai.md).
 * Spots are in blocks from the field's middle. It is made off the server's thread, and afterwards only the works laid on it change ({@link #lay}).
 */
public final class Ground {
    /** Blocks past the edge that are read too, for whoever steps out. */
    private static final int SPARE = 8;
    /** How wide a square of the way-finding grid is. */
    static final int CELL = 4;
    /** How far a body's eyes are over its feet. */
    private static final double EYES = 1.6;

    private static final byte WET = 1, DEEP = 2, WOOD = 4, SOLID = 8, STAKES = 16, COVER = 32, MUD = 64, HARD = (byte) 128;

    private final int half, wide, cells;
    private final short[] high;
    private final byte[] what;
    /** For each square of the way-finding grid, what crossing it costs beside open ground; 0 where nobody can. */
    private final float[] cost;
    /** The same for those whom water doesn't slow. */
    private final float[] swum;
    private final List<FieldPlan.Feature> features;

    private Ground(int half, List<FieldPlan.Feature> features, Reader at) {
        this.half = half + SPARE;
        this.wide = this.half * 2;
        this.features = features;
        high = new short[wide * wide];
        what = new byte[wide * wide];
        for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) at.read(x - this.half, z - this.half, x + z * wide);
        cells = wide / CELL;
        cost = new float[cells * cells];
        swum = new float[cells * cells];
    }

    private interface Reader {
        void read(int x, int z, int into);
    }

    /** The ground of a battlefield. Takes a while: make it before the battle, not on the server's thread. */
    public static Ground of(FieldPlan plan, FieldSize size) {
        Ground g = new Ground(size.half(), plan.features(), (x, z, i) -> {});
        for (int z = -g.half; z < g.half; z++) for (int x = -g.half; x < g.half; x++) {
            int i = g.at(x, z), y = plan.ground(x, z);
            byte w = 0;
            if (y < FieldPlan.WATER && !plan.frozen(x, z)) w |= y < FieldPlan.WATER - 1 ? WET | DEEP : WET;
            if (plan.wooded(x + 0.5, z + 0.5)) w |= WOOD;
            String top = plan.block(x, z, y, 0, 0);
            if (top.equals("mud")) w |= MUD;
            else if (!earth(top)) w |= HARD;
            for (FieldPlan.Piece p : plan.pieces(x, z)) if (p.up() == 2) w |= SOLID; // what is one block high is stepped over
            g.high[i] = (short) Math.max(y, w == 0 ? y : Math.min(y, FieldPlan.WATER));
            g.what[i] = w;
        }
        for (int z = -g.half; z < g.half; z += 16) for (int x = -g.half; x < g.half; x += 16)
            for (FieldPlan.Tree t : plan.trees(x, z)) if (g.inside(t.x(), t.z())) g.what[g.at(t.x(), t.z())] |= SOLID;
        g.fill();
        g.weigh();
        return g;
    }

    /** Whether a block can be dug through with claws. */
    private static boolean earth(String block) {
        return block.endsWith("sand") || block.endsWith("dirt") || block.endsWith("grass_block") || block.equals("podzol") || block.equals("gravel") || block.equals("clay") || block.startsWith("snow") || block.equals("mycelium") || block.equals("moss_block");
    }

    /** Whatever is walled in all round, such as the inside of a ruin, counts as solid: nobody can get in, and whoever is thrown in is let out. */
    private void fill() {
        boolean[] open = new boolean[what.length];
        int[] next = new int[what.length];
        int from = 0, to = 0;
        for (int i = 0; i < what.length; i++) {
            int x = i % wide, z = i / wide;
            if ((x == 0 || z == 0 || x == wide - 1 || z == wide - 1) && (what[i] & SOLID) == 0) {
                open[i] = true;
                next[to++] = i;
            }
        }
        while (from < to) {
            int i = next[from++], x = i % wide, z = i / wide;
            for (int side = 0; side < 4; side++) {
                int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0), nz = z + (side == 2 ? 1 : side == 3 ? -1 : 0), n = nx + nz * wide;
                if (nx < 0 || nz < 0 || nx >= wide || nz >= wide || open[n] || (what[n] & SOLID) != 0) continue;
                open[n] = true;
                next[to++] = n;
            }
        }
        for (int i = 0; i < what.length; i++) if (!open[i]) what[i] |= SOLID;
    }

    /** Level, open ground, for tests. */
    public static Ground level(FieldSize size) {
        Ground g = new Ground(size.half(), List.of(), (x, z, i) -> {});
        g.weigh();
        return g;
    }

    private void weigh() {
        for (int cz = 0; cz < cells; cz++) for (int cx = 0; cx < cells; cx++) weigh(cx, cz);
    }

    private void weigh(int cx, int cz) {
        int solid = 0, wet = 0, deep = 0, wood = 0, stakes = 0, low = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (int z = 0; z < CELL; z++) for (int x = 0; x < CELL; x++) {
            int i = cx * CELL + x + (cz * CELL + z) * wide;
            if ((what[i] & SOLID) != 0) solid++;
            if ((what[i] & WET) != 0) wet++;
            if ((what[i] & DEEP) != 0) deep++;
            if ((what[i] & WOOD) != 0) wood++;
            if ((what[i] & STAKES) != 0) stakes++;
            low = Math.min(low, high[i]);
            top = Math.max(top, high[i]);
        }
        int all = CELL * CELL;
        float dry = 0.5f * wood / all + 0.25f * solid + 0.5f * stakes + 0.15f * Math.max(0, top - low - 1);
        cost[cx + cz * cells] = solid * 3 > all ? 0 : 1 + 1.6f * wet / all + 4f * deep / all + dry;
        swum[cx + cz * cells] = solid * 3 > all ? 0 : 1 + dry;
    }

    // ---- works -------------------------------------------------------------------------------------------------

    /** Puts a work on the ground, or takes it off again, and weighs only the squares it stands in anew. */
    void lay(FieldWork w, boolean stands) {
        byte is = w.kind() == FieldWork.Kind.STAKES ? STAKES : SOLID | COVER;
        for (int i = 0; i < FieldWork.LONG; i++) if (inside(w.x(i), w.z(i))) {
            int at = at(w.x(i), w.z(i));
            what[at] = (byte) (stands ? what[at] | is : what[at] & ~is);
        }
        for (int i = 0; i < FieldWork.LONG; i++) if (inside(w.x(i), w.z(i))) weigh((w.x(i) + half) / CELL, (w.z(i) + half) / CELL);
    }

    /** Whether stakes stand here. */
    public boolean staked(double x, double z) {
        return is(x, z, STAKES);
    }

    /** Whether a barricade stands here, which is shot over. */
    public boolean covers(double x, double z) {
        return is(x, z, COVER);
    }

    public boolean muddy(double x, double z) {
        return is(x, z, MUD);
    }

    /** Whether there is earth or sand under one that can be dug into: no stone, no road and no water. */
    public boolean diggable(double x, double z) {
        return !is(x, z, HARD | MUD | WET | SOLID);
    }

    /** Whether one is right behind a barricade from there. */
    public boolean covered(double x, double z, double fromX, double fromZ) {
        double dx = fromX - x, dz = fromZ - z, d = Math.hypot(dx, dz);
        for (double s = 0.75; s < Math.min(d, 3.2); s += 0.75) if (covers(x + dx / d * s, z + dz / d * s)) return true;
        return false;
    }

    private int at(int x, int z) {
        return x + half + (z + half) * wide;
    }

    private boolean inside(int x, int z) {
        return x >= -half && z >= -half && x < half && z < half;
    }

    private int in(double v) {
        return Math.max(-half, Math.min(half - 1, (int) Math.floor(v)));
    }

    private boolean is(double x, double z, int flag) {
        return (what[at(in(x), in(z))] & flag) != 0;
    }

    /** What there is to hold, the one in the middle first. */
    public List<FieldPlan.Feature> features() {
        return features;
    }

    public double height(double x, double z) {
        return high[at(in(x), in(z))];
    }

    public boolean wet(double x, double z) {
        return is(x, z, WET);
    }

    public boolean deep(double x, double z) {
        return is(x, z, DEEP);
    }

    public boolean wooded(double x, double z) {
        return is(x, z, WOOD);
    }

    /** Whether something too high to step over stands here. */
    public boolean solid(double x, double z) {
        return is(x, z, SOLID);
    }

    /** How fast one walks here beside open ground. */
    public double pace(double x, double z) {
        byte w = what[at(in(x), in(z))];
        return (w & DEEP) != 0 ? 0.35 : (w & WET) != 0 ? 0.5 : (w & WOOD) != 0 ? 0.85 : 1;
    }

    /** The same for a body: water doesn't slow one that swims, and mud slows a heavy one most. Nobody in particular goes by the other. */
    public double pace(double x, double z, Breed breed, double bulk) {
        double n = breed.swims() && wet(x, z) ? 1 : pace(x, z);
        return breed.known() && !wet(x, z) ? n * sinks(x, z, breed, bulk) : n;
    }

    /** What mud leaves of the pace of a body. */
    public double sinks(double x, double z, Breed breed, double bulk) {
        return !breed.known() || !muddy(x, z) ? 1 : BreedTuning.now(bulk >= BreedTuning.now(BreedTuning.Key.HEAVY) ? BreedTuning.Key.MUD_HEAVY : BreedTuning.Key.MUD);
    }

    /** Whether someone standing at one spot sees someone at another over the land between. Woods are for {@link Sight}. */
    public boolean over(double x, double z, double tx, double tz) {
        double from = height(x, z) + EYES, to = height(tx, tz) + EYES, d = Math.hypot(tx - x, tz - z);
        for (double s = 3; s < d - 2; s += 3) {
            double t = s / d;
            if (height(x + (tx - x) * t, z + (tz - z) * t) > from + (to - from) * t) return false;
        }
        return true;
    }

    /** Whether the line between two spots goes through wood. */
    public boolean throughWood(double x, double z, double tx, double tz) {
        double d = Math.hypot(tx - x, tz - z);
        int in = 0;
        for (double s = 3; s < d - 2; s += 3) if (wooded(x + (tx - x) * s / d, z + (tz - z) * s / d) && ++in >= 2) return true;
        return false;
    }

    /** How good a spot is to stand on and be attacked at from a side: high over what lies before it, dry, level and open. */
    public double worth(double x, double z, double fx, double fz, double wide) {
        return worth(x, z, fx, fz, wide, 1, false);
    }

    /** The same, where only this share of those who come are slowed by water, and for those who stand in water gladly. */
    double worth(double x, double z, double fx, double fz, double wide, double slowed, boolean swims) {
        double here = 0, low = 1e9, top = -1e9, before = 0, bad = 0, wetBefore = 0;
        int n = 0;
        for (int i = -2; i <= 2; i++) {
            double sx = x - fz * wide * i / 4, sz = z + fx * wide * i / 4, h = height(sx, sz);
            here += h / 5;
            low = Math.min(low, h);
            top = Math.max(top, h);
            if (wet(sx, sz)) bad += swims ? -0.3 * slowed : 1.2;
            if (solid(sx, sz)) bad += 0.3;
            if (wooded(sx, sz)) bad += 0.5;
            for (int d = 10; d <= 26; d += 8) {
                before += height(sx + fx * d, sz + fz * d);
                if (wet(sx + fx * d, sz + fz * d)) wetBefore++;
                n++;
            }
        }
        return Math.min(6, here - before / n) * 0.35 + wetBefore / n * 1.5 * slowed - bad - (top - low) * 0.12;
    }

    // ---- ways --------------------------------------------------------------------------------------------------

    /** What makes a stretch of ground dearer to cross than it is by itself, such as being near the enemy or in their sight. */
    public interface Fear {
        double at(double x, double z);
    }

    /** One way over the ground: spots to walk to in turn, the last where it ends. */
    public double[][] way(double x, double z, double tx, double tz, Fear fears) {
        return way(x, z, tx, tz, fears, false);
    }

    /** The same for those who swim, or don't. */
    double[][] way(double x, double z, double tx, double tz, Fear fears, boolean swims) {
        float[] cost = swims ? swum : this.cost;
        // What there is to fear is asked once for each square: it can mean looking over every ridge between.
        float[] known = fears == null ? null : new float[cells * cells];
        if (known != null) Arrays.fill(known, -1);
        Fear fear = fears == null ? null : (fx, fz) -> {
            int c = cell(fx, fz);
            if (known[c] < 0) known[c] = (float) fears.at(mid(c % cells), mid(c / cells));
            return known[c];
        };
        int from = cell(x, z), to = cell(tx, tz);
        if (from == to) return new double[][]{{tx, tz}};
        float[] best = new float[cells * cells];
        int[] by = new int[cells * cells];
        Arrays.fill(best, Float.MAX_VALUE);
        record Open(int cell, float cost, float guess) {}
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Float.compare(a.guess, b.guess));
        best[from] = 0;
        by[from] = -1;
        open.add(new Open(from, 0, 0));
        while (!open.isEmpty()) {
            Open o = open.poll();
            if (o.cell == to) break;
            if (o.cost > best[o.cell]) continue;
            int cx = o.cell % cells, cz = o.cell / cells;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int nx = cx + dx, nz = cz + dz, n = nx + nz * cells;
                if (dx == 0 && dz == 0 || nx < 0 || nz < 0 || nx >= cells || nz >= cells) continue;
                float c = cost[n];
                if (c == 0) {
                    if (n != to) continue;
                    c = 4;
                }
                if (dx != 0 && dz != 0 && (cost[cx + nz * cells] == 0 || cost[nx + cz * cells] == 0)) continue;
                double feared = fear == null ? 0 : fear.at(mid(nx), mid(nz));
                float g = o.cost + (float) ((dx != 0 && dz != 0 ? 1.4142 : 1) * (c + feared));
                if (g >= best[n]) continue;
                best[n] = g;
                by[n] = o.cell;
                open.add(new Open(n, g, g + (float) Math.hypot(nx - to % cells, nz - to / cells)));
            }
        }
        if (best[to] == Float.MAX_VALUE) return new double[][]{{tx, tz}};
        List<double[]> back = new ArrayList<>();
        back.add(new double[]{tx, tz});
        for (int c = by[to]; c != from && c >= 0; c = by[c]) back.add(new double[]{mid(c % cells), mid(c / cells)});
        List<double[]> out = new ArrayList<>();
        // Corners only: a spot that can be walked to straight, at no more cost, needs none between.
        double px = x, pz = z;
        for (int i = back.size() - 1; i > 0; i--) if (!plain(px, pz, back.get(i - 1)[0], back.get(i - 1)[1], fear, cost)) {
            out.add(back.get(i));
            px = back.get(i)[0];
            pz = back.get(i)[1];
        }
        out.add(back.getFirst());
        return out.toArray(new double[0][]);
    }

    private boolean plain(double x, double z, double tx, double tz, Fear fear, float[] cost) {
        double d = Math.hypot(tx - x, tz - z), first = -1;
        for (double s = 0; s <= d; s += 2) {
            double wx = x + (tx - x) * s / Math.max(1, d), wz = z + (tz - z) * s / Math.max(1, d), c = cost[cell(wx, wz)];
            if (c == 0) return false;
            if (fear != null) c += fear.at(wx, wz);
            if (first < 0) first = c;
            if (c > Math.max(first, 1) + 0.6) return false;
        }
        return true;
    }

    private int cell(double x, double z) {
        return Math.min(cells - 1, (in(x) + half) / CELL) + Math.min(cells - 1, (in(z) + half) / CELL) * cells;
    }

    private double mid(int cell) {
        return cell * CELL - half + CELL / 2.0;
    }

    /** How much room there is to either side of a spot, up to {@code most}: a ford or a gap is narrow. */
    public double room(double x, double z, double sideX, double sideZ, double most) {
        return room(x, z, sideX, sideZ, most, false);
    }

    /** The same for those who swim: water is no bank to them. */
    double room(double x, double z, double sideX, double sideZ, double most, boolean swims) {
        boolean wet = swims || wet(x, z);
        double all = 0;
        for (int s = -1; s <= 1; s += 2) {
            double d = 0;
            while (d < most / 2) {
                double wx = x + sideX * s * (d + 1), wz = z + sideZ * s * (d + 1);
                if (!swims && deep(wx, wz) || !wet && wet(wx, wz) || cost[cell(wx, wz)] == 0) break;
                d++;
            }
            all += d;
        }
        return all;
    }

    /** Which way to walk to get from one spot toward another past what stands in the way: a unit step, turned to {@code hand}'s side when it has to go round. */
    public double[] step(double x, double z, double tx, double tz, int hand) {
        return step(x, z, tx, tz, hand, false);
    }

    /** The same, and with {@code wary} round stakes too. */
    double[] step(double x, double z, double tx, double tz, int hand, boolean wary) {
        int shuns = wary ? SOLID | STAKES : SOLID;
        double dx = tx - x, dz = tz - z, d = Math.hypot(dx, dz);
        if (d < 1e-6) return new double[]{0, 0};
        dx /= d;
        dz /= d;
        double look = Math.min(1.6, d);
        for (int turn = 0; turn <= 5; turn++) {
            double a = Math.toRadians(turn * 28) * hand;
            double wx = dx * Math.cos(a) - dz * Math.sin(a), wz = dx * Math.sin(a) + dz * Math.cos(a);
            if (!is(x + wx * look, z + wz * look, shuns) && !is(x + wx * 0.8, z + wz * 0.8, shuns)) return new double[]{wx, wz};
        }
        return new double[]{-dx, -dz};
    }
}
