package dev.primordia.core.civ.rival.atlas;

import dev.primordia.core.civ.rival.AtlasLand;
import dev.primordia.core.civ.rival.AtlasLand.Kind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Atlas's land as block columns: hills, woods, water, roads and borders, with clouds over what the town hasn't seen.
 * Seen from farther off a column stands for more blocks ({@link #wide}), so the land always looks as finely made. All
 * lengths here are in columns, unless they say blocks. Pure, and once made it never changes, so any thread may ask it.
 */
public final class Ground {
    /** Columns along a tile's side; the levels of coarseness; and how high the highest land stands. */
    public static final int TILE = 32, LEVELS = 13;
    private static final double HIGHEST = 17, SEA = 63;
    /** How far down a cliff at the edge of the clouds goes, and the clouds with it. */
    private static final double DEEP = -5;
    /** Where a place's flat ground ends, how far the land takes to rise to its own height again. */
    private static final double SLOPE = 9;
    /** Water lies this much lower than the land's edge. */
    private static final double SUNK = 0.38;

    /** Blocks a column of a level stands for: twice as many every other level. */
    public static double wide(int level) { return AtlasLand.CELL * Math.pow(2, level / 2.0); }

    /** A place as a level shows it: {@code size} is how much smaller than whole it is drawn, {@code y} the height of its ground, and {@code soil} what that is. */
    public record Stand(int site, double x, double z, double size, double y, Kind soil) {
        /** How far its ground reaches when it is seen from the farthest off that this level is for. */
        double room(Site s) { return s.kind().room * size * Lens.LARGEST; }
    }

    private record Level(List<Stand> stands, Map<Long, Integer> roads) {}

    private final AtlasLand.Grid land;
    private final List<Site> sites;
    private final List<Realm> realms;
    private final List<Way> ways;
    /** Each cell's height in blocks over the sea. */
    private final float[] rises;
    private final Level[] levels = new Level[LEVELS];

    public Ground(AtlasLand.Grid land, List<Site> sites, List<Realm> realms, List<Way> ways) {
        this.land = land;
        this.sites = List.copyOf(sites);
        this.realms = List.copyOf(realms);
        this.ways = List.copyOf(ways);
        rises = rises(land);
        for (int i = 0; i < LEVELS; i++) levels[i] = new Level(stands(i), roads(i));
    }

    public List<Site> sites() { return sites; }

    /** What stands on the land at a level. */
    public List<Stand> shown(int level) { return levels[level].stands; }

    // ---- heights --------------------------------------------------------------------------------------------------

    private static float[] rises(AtlasLand.Grid g) {
        int n = g.side();
        float[] out = new float[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            Kind k = AtlasLand.kind(g.cells()[j * n + i]);
            int y = AtlasLand.heightOf(g.heights()[j * n + i]);
            out[j * n + i] = k == null ? 0 : (float) (y != AtlasLand.UNKNOWN ? y - SEA : usual(k, g.x0() + i * g.step(), g.z0() + j * g.step()));
        }
        // Where heights are not known, one kind of land rises into the next instead of standing over it like a wall.
        float[] soft = out.clone();
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            if (g.cells()[j * n + i] == 0 || g.heights()[j * n + i] != 0) continue;
            double sum = 0;
            int many = 0;
            for (int b = Math.max(0, j - 2); b <= Math.min(n - 1, j + 2); b++) for (int a = Math.max(0, i - 2); a <= Math.min(n - 1, i + 2); a++)
                if (g.cells()[b * n + a] != 0) {
                    sum += out[b * n + a];
                    many++;
                }
            soft[j * n + i] = (float) (sum / many);
        }
        return soft;
    }

    /** About how high such land lies, for land seen before the Atlas kept heights. */
    private static double usual(Kind k, int x, int z) {
        double hill = Mesh.rough(x, z, 190, 3);
        return switch (k) {
            case DEEP, WATER -> 0;
            case SAND -> 1.5;
            case SWAMP -> 1 + hill * 2;
            case MEADOW, SAVANNA, DESERT -> 3 + hill * 16;
            case FOREST, JUNGLE -> 4 + hill * 22;
            case CONIFER, BADLANDS -> 8 + hill * 34;
            case SNOW -> 16 + hill * 60;
            case ROCK -> 40 + hill * 90;
        };
    }

    /** Heights are drawn a little taller the farther off the land is seen from, or it would look flat. */
    private static double tall(int level, double blocks) {
        double h = blocks * Math.pow(0.84, level) / AtlasLand.CELL;
        return h <= 6 ? h : 6 + (HIGHEST - 6) * (1 - Math.exp((6 - h) / (HIGHEST - 6)));
    }

    /** The land's own height at the middle of a column, before any place levels it. */
    private double raw(int level, double x, double z) {
        double w = wide(level);
        int n = land.side();
        if (n == 0) return 0;
        double u = (x * w - land.x0()) / land.step() - 0.5, v = (z * w - land.z0()) / land.step() - 0.5;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double sum = 0, much = 0;
        for (int b = 0; b < 2; b++) for (int a = 0; a < 2; a++) {
            int p = i + a, q = j + b;
            if (p < 0 || q < 0 || p >= n || q >= n || land.cells()[q * n + p] == 0) continue;
            double k = (a == 0 ? 1 - (u - i) : u - i) * (b == 0 ? 1 - (v - j) : v - j);
            sum += rises[q * n + p] * k;
            much += k;
        }
        return much < 1e-6 ? 0 : tall(level, sum / much);
    }

    /** How high the ground is there, places' own ground and all. */
    public double high(int level, double x, double z) {
        double h = raw(level, x, z);
        for (Stand s : levels[level].stands) h = levelled(s, x, z, h);
        return Math.round(h * 2) / 2.0;
    }

    private double levelled(Stand s, double x, double z, double h) {
        double room = s.room(sites.get(s.site)) + 1, slope = Math.min(SLOPE, room);
        double dx = Math.abs(x - s.x), dz = Math.abs(z - s.z);
        if (dx > room + slope || dz > room + slope) return h;
        double k = Math.max(0, Math.min(1, (room + slope - Math.hypot(dx, dz)) / slope));
        k = k * k * (3 - 2 * k);
        return h + (s.y - h) * k;
    }

    // ---- places ---------------------------------------------------------------------------------------------------

    private static final double[] SIZES = {1, 0.75, 0.55};
    private static final double LEAST = 0.4;

    /** The places a level has room for: those that matter most whole, others smaller where they stand close, and the least of them not at all. */
    private List<Stand> stands(int level) {
        double w = wide(level);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < sites.size(); i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> sites.get(i).kind().ordinal()));
        List<Stand> out = new ArrayList<>();
        for (int i : order) {
            Site s = sites.get(i);
            double x = s.x() / w, z = s.z() / w, size = 0;
            for (double q : SIZES) if (clear(out, x, z, s.kind().room * q)) {
                size = q;
                break;
            }
            if (size == 0) {
                if (!s.kind().stays()) continue;
                size = LEAST;
            }
            Kind soil = kind(level, (int) Math.floor(x), (int) Math.floor(z));
            out.add(new Stand(i, x, z, size, Math.max(0.5, Math.round(raw(level, x, z) * 2) / 2.0), soil == null || soil.water() ? Kind.MEADOW : soil));
        }
        return out;
    }

    private boolean clear(List<Stand> taken, double x, double z, double room) {
        for (Stand t : taken) if (Math.hypot(t.x - x, t.z - z) < (t.room(sites.get(t.site)) + room * Lens.LARGEST)) return false;
        return true;
    }

    // ---- where things are among the places ------------------------------------------------------------------------

    /** How far out within a place's drawn ground its real edge comes: at its walls. */
    private static final double WALLS = 0.75;

    /** How far a place's ground goes as it is drawn from this far, in blocks. */
    private double wide(Stand s, double far) { return sites.get(s.site).kind().room * s.size * Lens.blocks(far); }

    /** The place a level shows whose real ground a spot in blocks is on, the one it is deepest in, or null. */
    public Stand in(int level, double x, double z) {
        Stand best = null;
        double least = 1;
        for (Stand s : levels[level].stands) {
            Site at = sites.get(s.site);
            double deep = Math.max(Math.abs(x - at.x()), Math.abs(z - at.z())) / at.reach();
            if (deep > least) continue;
            least = deep;
            best = s;
        }
        return best;
    }

    /**
     * Where to draw what is at a spot, in blocks. Places are drawn much larger than they are, over land that isn't theirs: what is
     * really within one is drawn within it, and what is outside but would be hidden under it stands just past its edge,
     * the way it lies. Everywhere else it is the very spot.
     */
    public double[] drawn(int level, double far, double x, double z) {
        Stand s = in(level, x, z);
        if (s == null) return outside(level, far, x, z, 1);
        Site at = sites.get(s.site);
        double dx = x - at.x(), dz = z - at.z(), off = Math.hypot(dx, dz);
        if (off < 1e-6) return new double[]{x, z};
        double k = Math.max(Math.abs(dx), Math.abs(dz)) / at.reach() * WALLS * wide(s, far) / off;
        return new double[]{at.x() + dx * k, at.z() + dz * k};
    }

    /** The same for what is within no place: {@code gap} is how far past a place's edge it stands, in columns of a place drawn whole. */
    public double[] outside(int level, double far, double x, double z, double gap) {
        double[] out = {x, z};
        for (int i = 0; i < 4; i++) { // past one place it may be under the next
            Stand over = null;
            double most = 1 - 1e-6;
            for (Stand s : levels[level].stands) {
                Site at = sites.get(s.site);
                double deep = Math.hypot(out[0] - at.x(), out[1] - at.z()) / (wide(s, far) + gap * Lens.blocks(far));
                if (deep >= most) continue;
                most = deep;
                over = s;
            }
            if (over == null) break;
            Site at = sites.get(over.site);
            double dx = out[0] - at.x(), dz = out[1] - at.z(), off = Math.hypot(dx, dz);
            if (off < 1e-6) break;
            double k = (wide(over, far) + gap * Lens.blocks(far)) / off;
            out = new double[]{at.x() + dx * k, at.z() + dz * k};
        }
        return out;
    }

    /** The spot that is meant by one on the land as it is drawn, in blocks: on a place's drawn ground it is within the real place. */
    public double[] meant(int level, double far, double x, double z) {
        for (Stand s : levels[level].stands) {
            Site at = sites.get(s.site);
            double dx = x - at.x(), dz = z - at.z(), wide = wide(s, far);
            if (Math.hypot(dx, dz) >= wide) continue;
            double k = Math.min(1, at.reach() / wide);
            return new double[]{at.x() + dx * k, at.z() + dz * k};
        }
        return new double[]{x, z};
    }

    // ---- beside one place ------------------------------------------------------------------------------------------

    /** The view from beside a place, over whatever land rises before it. */
    public Lens beside(int level, double far, Stand s) {
        double room = sites.get(s.site).kind().room * s.size, y = s.y + room * 0.22, w = wide(level), lean = Lens.LOW;
        double off = new Lens(level, s.x * w, s.z * w, far, y, 1, room, lean).off();
        for (double d = room * 1.3; d < off; d += 1.5) lean = Math.max(lean, Math.min(Math.toRadians(50), Math.atan2(high(level, s.x, s.z + d) + 2.5 - y, d)));
        return new Lens(level, s.x * w, s.z * w, far, y, 1, room, lean);
    }

    /** The sites that would stand before a place, its leader or its names in the view from {@link #beside} it, or close before the eye. */
    public Set<Integer> before(Lens lens, Stand s) {
        Set<Integer> out = new HashSet<>();
        double room = lens.room() * lens.size();
        for (Stand o : levels[lens.level()].stands) if (o.site != s.site && hides(lens, s, room, o)) out.add(o.site);
        return out;
    }

    /** Whether something at a spot, in columns, that reaches so far each way and is so tall would hide a place. */
    public boolean hides(Lens lens, Stand s, double x, double y, double z, double wide, double tall) {
        return hides(lens, s, lens.room() * lens.size(), new double[]{x - wide, y, z - wide}, new double[]{x + wide, y + tall, z + wide});
    }

    private boolean hides(Lens lens, Stand s, double room, Stand o) {
        Site.Kind k = sites.get(o.site).kind();
        double size = o.size * lens.size(), wide = k.room * size, tall = k.tall * size;
        return hides(lens, s, room, new double[]{o.x - wide, o.y, o.z - wide}, new double[]{o.x + wide, o.y + tall, o.z + wide});
    }

    private static boolean hides(Lens lens, Stand s, double room, double[] low, double[] high) {
        double[] eye = {lens.eyeX(), lens.eyeY(), lens.eyeZ()};
        double near = 0;
        for (int i = 0; i < 3; i++) near += Math.pow(Math.max(0, Math.max(low[i] - eye[i], eye[i] - high[i])), 2);
        if (near < room * room) return true;
        for (double a = -1.2; a < 1.3; a += 0.3) for (double up = 0.05; up < 0.9; up += 0.2) for (double b = -0.6; b < 1; b += 0.5)
            if (meets(eye, new double[]{s.x + a * room, s.y + up * room, s.z + b * room}, low, high)) return true;
        return false;
    }

    /** Whether the way from one spot to another goes through a box. */
    private static boolean meets(double[] from, double[] to, double[] low, double[] high) {
        double in = 0, out = 1;
        for (int i = 0; i < 3; i++) {
            double step = to[i] - from[i];
            if (Math.abs(step) < 1e-9) {
                if (from[i] < low[i] || from[i] > high[i]) return false;
                continue;
            }
            double a = (low[i] - from[i]) / step, b = (high[i] - from[i]) / step;
            in = Math.max(in, Math.min(a, b));
            out = Math.min(out, Math.max(a, b));
        }
        return in < out;
    }

    // ---- roads and borders ----------------------------------------------------------------------------------------

    private static final int PAVED = 1, MARKED = 2, RED = 4;

    private static long key(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    private Map<Long, Integer> roads(int level) {
        Map<Long, Integer> out = new HashMap<>();
        double w = wide(level);
        for (Way r : ways) {
            int many = 0;
            for (int i = 0; i + 1 < r.xs().size(); i++) {
                double x0 = r.xs().get(i) / w, z0 = r.zs().get(i) / w, x1 = r.xs().get(i + 1) / w, z1 = r.zs().get(i + 1) / w;
                int steps = Math.max(1, (int) Math.ceil(Math.hypot(x1 - x0, z1 - z0) * 1.5)), look = (i + 1 < r.paved() ? PAVED : MARKED) | (r.red() ? RED : 0);
                for (int k = 0; k < steps; k++) {
                    double x = x0 + (x1 - x0) * k / steps, z = z0 + (z1 - z0) * k / steps;
                    if ((look & PAVED) == 0 && many++ / 3 % 2 == 1) continue; // a road that is only marked out has gaps
                    int cx = (int) Math.floor(x), cz = (int) Math.floor(z);
                    out.merge(key(cx, cz), look, Math::min);
                    if ((look & PAVED) != 0) out.merge(key(Math.abs(x1 - x0) > Math.abs(z1 - z0) ? cx : cx + 1, Math.abs(x1 - x0) > Math.abs(z1 - z0) ? cz + 1 : cz), look, Math::min);
                }
            }
        }
        return out;
    }

    private Realm realm(int level, int x, int z) {
        double w = wide(level), bx = (x + 0.5) * w, bz = (z + 0.5) * w;
        return Realm.at(realms, bx + (Mesh.noise(bx, bz, 60, 41) - 0.5) * 50, bz + (Mesh.noise(bx, bz, 60, 43) - 0.5) * 50);
    }

    // ---- laying a tile --------------------------------------------------------------------------------------------

    /** What a column is, or null where clouds lie. */
    private Kind kind(int level, int x, int z) {
        double w = wide(level), bx = (x + 0.5) * w, bz = (z + 0.5) * w;
        Kind here = AtlasLand.kind(land.at((int) Math.floor(bx), (int) Math.floor(bz)));
        if (here == null || w >= land.step()) return here;
        // Columns finer than what is kept: the edges between kinds are ragged, not square.
        double far = land.step() * 0.9;
        Kind there = AtlasLand.kind(land.at((int) Math.floor(bx + (Mesh.noise(x, z, 3.1, 51) - 0.5) * far * 2), (int) Math.floor(bz + (Mesh.noise(x, z, 3.1, 52) - 0.5) * far * 2)));
        return there == null ? here : there;
    }

    private static final double[] WHITE = {1, 1, 1};

    /** One tile's land being laid: its columns and two more all round. */
    private final class Laying {
        static final int PAD = 14, N = TILE + 2 * PAD;
        final int level, x0, z0;
        final Kind[] kinds = new Kind[N * N];
        final double[] high = new double[N * N], shade = new double[N * N];
        final boolean[] taken = new boolean[N * N];
        final Mesh out = new Mesh();

        Laying(int level, int tx, int tz) {
            this.level = level;
            x0 = tx * TILE;
            z0 = tz * TILE;
        }

        int at(int x, int z) { return (z - z0 + PAD) * N + x - x0 + PAD; }

        Mesh lay() {
            boolean any = false;
            List<Stand> near = new ArrayList<>();
            for (Stand s : levels[level].stands) {
                double reach = 2 * s.room(sites.get(s.site)) + SLOPE + PAD;
                if (s.x > x0 - reach && s.x < x0 + TILE + reach && s.z > z0 - reach && s.z < z0 + TILE + reach) near.add(s);
            }
            for (int z = z0 - PAD; z < z0 + TILE + PAD; z++) for (int x = x0 - PAD; x < x0 + TILE + PAD; x++) {
                int a = at(x, z);
                kinds[a] = kind(level, x, z);
                for (Stand s : near) if (Math.hypot(x + 0.5 - s.x, z + 0.5 - s.z) < s.room(sites.get(s.site)) + 1) {
                    taken[a] = true;
                    if (kinds[a] == null || kinds[a].water()) kinds[a] = s.soil;
                }
                if (kinds[a] == null) {
                    high[a] = shade[a] = DEEP;
                    continue;
                }
                any = true;
                double h = raw(level, x + 0.5, z + 0.5);
                if (taken[a] || !kinds[a].water()) for (Stand s : near) h = levelled(s, x + 0.5, z + 0.5, h);
                high[a] = Math.round(h * 2) / 2.0;
                shade[a] = high[a] + (tree(x, z, a) != null ? 1.9 : 0);
            }
            if (any) for (int z = z0; z < z0 + TILE; z++) for (int x = x0; x < x0 + TILE; x++) if (kinds[at(x, z)] != null) column(x, z);
            clouds();
            return out;
        }

        /** How much sun reaches a spot at a height, 0 to 1. */
        double sun(double x, double y, double z) {
            double least = 1;
            for (double k = 0.5; k < 12; k += 0.75) {
                double px = x + Mesh.SUN_X * k, pz = z + Mesh.SUN_Z * k;
                int a = at((int) Math.floor(px), (int) Math.floor(pz));
                if (a < 0 || a >= shade.length) break;
                least = Math.min(least, 1 - (shade[a] - (y + Mesh.SUN_Y * k)) * 1.6);
                if (least <= 0) return 0;
            }
            return Math.min(1, least);
        }

        void column(int x, int z) {
            int a = at(x, z);
            Kind k = kinds[a];
            double h = high[a], n = Mesh.chance(x, z, 5), v = 0.93 + n * 0.12;
            Integer way = levels[level].roads.get(key(x, z));
            boolean wet = k.water(), road = way != null;
            Soil soil = Soil.of(k);
            Skin top = k == Kind.ROCK && h > 11.5 ? Skin.SNOW : soil.top(), side = soil.side(), under = soil.under();
            double q = top.turns && soil.top() == Skin.GRASS ? 0.88 + Mesh.rough(x, z, 24, 12) * 0.28 : 1;
            double[] tint = {v, v, v}, up = Mesh.times(soil.tint(), v * q);
            if (road && !wet) {
                if ((way & PAVED) != 0) {
                    top = Mesh.chance(x, z, 8) < 0.25 ? Skin.COBBLE : Skin.PATH;
                    up = tint;
                } else up = new double[]{0.95 * v, 0.80 * v, 0.55 * v};
                if ((way & RED) != 0) up = new double[]{v, 0.42 * v, 0.36 * v};
            }
            double y = wet ? h - SUNK : h;
            if (wet) {
                top = Skin.WATER;
                up = k == Kind.DEEP ? Mesh.times(new double[]{0.24, 0.42, 0.78}, 0.95 + n * 0.06) : Mesh.times(new double[]{0.29, 0.54, 0.92}, 0.95 + n * 0.06);
            }
            double lx = x - x0, lz = z - z0;
            out.face(new double[][]{{lx, y, lz}, {lx + 1, y, lz}, {lx + 1, y, lz + 1}, {lx, y, lz + 1}}, 1, 1, top, new int[]{
                    Mesh.light(up, sun(x + 0.02, y, z + 0.02), 1), Mesh.light(up, sun(x + 0.98, y, z + 0.02), 1),
                    Mesh.light(up, sun(x + 0.98, y, z + 0.98), 1), Mesh.light(up, sun(x + 0.02, y, z + 0.98), 1)});
            if (side == Skin.GRASS_SIDE && k == Kind.SWAMP) tint = Mesh.times(tint, 0.8);
            for (int i = 0; i < 4; i++) side(x, z, y, i, side, under, tint);
            if (wet) {
                if (road) bridge(x, z, lx, y, lz);
                return;
            }
            border(x, z, lx, y, lz);
            Tree t = tree(x, z, a);
            if (t != null) t.grow(out, lx, y, lz, Mesh.chance(x, z, 2), this, x, z);
        }

        /** The way each side looks, and how much light it has of what falls there. */
        private static final int[][] SIDES = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
        private static final double[] FACING = {0.88, 0.95, 0.86, 0.92};

        void side(int x, int z, double y, int way, Skin side, Skin under, double[] tint) {
            int b = at(x + SIDES[way][0], z + SIDES[way][1]);
            double to = kinds[b] == null ? DEEP : kinds[b].water() ? high[b] - SUNK : high[b];
            if (to >= y - 1e-6) return;
            boolean sunny = way == 0 || way == 3;
            double from = y;
            for (int part = 0; from > to + 1e-6; part++) {
                double end = part == 0 ? Math.max(to, y - 1) : to;
                double lx = x - x0, lz = z - z0;
                double[][] p = switch (way) {
                    case 0 -> new double[][]{{lx, from, lz + 1}, {lx + 1, from, lz + 1}, {lx + 1, end, lz + 1}, {lx, end, lz + 1}};
                    case 1 -> new double[][]{{lx + 1, from, lz}, {lx, from, lz}, {lx, end, lz}, {lx + 1, end, lz}};
                    case 2 -> new double[][]{{lx + 1, from, lz + 1}, {lx + 1, from, lz}, {lx + 1, end, lz}, {lx + 1, end, lz + 1}};
                    default -> new double[][]{{lx, from, lz}, {lx, from, lz + 1}, {lx, end, lz + 1}, {lx, end, lz}};
                };
                int[] rgb = new int[4];
                for (int i = 0; i < 4; i++) {
                    double sun = sunny ? sun(x0 + p[i][0] + SIDES[way][0] * 0.05, p[i][1], z0 + p[i][2] + SIDES[way][1] * 0.05) : 0;
                    rgb[i] = Mesh.light(tint, sun, FACING[way] * (i >= 2 && end == to ? 0.82 : 1)); // darker in the corner at its foot
                }
                out.face(p, 1, from - end, part == 0 ? side : under, rgb);
                from = end;
            }
        }

        void bridge(int x, int z, double lx, double y, double lz) {
            Block b = new Block(out, null);
            b.box(lx, y + 0.12, lz, 1, 0.26, 1, Skin.PLANKS, Skin.PLANKS, WHITE);
            if ((x + z) % 2 == 0) b.box(lx + 0.4, y - 0.3, lz + 0.4, 0.2, 0.9, 0.2, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
        }

        /** A strip of a nation's cloth along the edge of its land. */
        void border(int x, int z, double lx, double y, double lz) {
            if (realms.isEmpty() || taken[at(x, z)]) return;
            Realm r = realm(level, x, z);
            if (r == null) return;
            boolean edge = false;
            for (int[] s : SIDES) {
                Realm o = realm(level, x + s[0], z + s[1]);
                edge |= o == null || o.nation() != r.nation();
            }
            if (edge) new Block(out, null).box(lx + 0.12, y, lz + 0.12, 0.76, 0.16, 0.76, Skin.WOOL, Skin.WOOL, Mesh.tint(r.colour()));
        }

        Tree tree(int x, int z, int a) {
            if (kinds[a] == null || taken[a] || levels[level].roads.containsKey(key(x, z))) return null;
            double n = Mesh.chance(x, z, 7), thick = Mesh.rough(x + 50, z - 70, 26, 21), at;
            Tree t;
            switch (kinds[a]) {
                case FOREST -> { t = Tree.OAK; at = thick > 0.62 ? 0.12 : 0.40; }
                case CONIFER -> { t = Tree.PINE; at = thick > 0.62 ? 0.14 : 0.42; }
                case JUNGLE -> { t = Tree.TALL; at = 0.5; }
                case SWAMP -> { t = Tree.DARK; at = 0.16; }
                case MEADOW -> { t = Tree.OAK; at = thick > 0.6 ? 0.12 : 0.012; }
                case SAVANNA -> { t = Tree.FLAT; at = 0.035; }
                case SNOW -> { t = Tree.PINE; at = thick > 0.5 ? 0.10 : 0.02; }
                case DESERT -> { t = Tree.CACTUS; at = 0.015; }
                default -> { return null; }
            }
            if (n >= at) return null;
            for (int[] s : SIDES) if (levels[level].roads.containsKey(key(x + s[0], z + s[1]))) return null;
            return t;
        }

        // ---- clouds ---------------------------------------------------------------------------------------------

        private static final int PUFF = 2;

        /** Blocks of cloud over every corner of the tile nobody has seen. */
        void clouds() {
            for (int z = z0; z < z0 + TILE; z += PUFF) for (int x = x0; x < x0 + TILE; x += PUFF) {
                int open = 0;
                for (int j = 0; j < PUFF; j++) for (int i = 0; i < PUFF; i++) if (kinds[at(x + i, z + j)] == null) open++;
                if (open == 0) continue;
                boolean whole = open == PUFF * PUFF;
                double y = whole ? puff(x, z) : 0.3;
                // Clouds let light through: their sides are only a little darker than their tops, whichever way they face.
                Block b = new Block(out, null).glows(true);
                double[] top = Mesh.times(new double[]{0.83, 0.92, 1.09}, Math.min(1, 0.84 + 0.04 * y)), side = Mesh.times(new double[]{0.70, 0.80, 1.0}, 0.95);
                if (whole) {
                    b.box(x - x0, DEEP, z - z0, PUFF, y - DEEP, PUFF, Skin.SNOW, Skin.SNOW, side, top);
                    continue;
                }
                for (int j = 0; j < PUFF; j++) for (int i = 0; i < PUFF; i++) if (kinds[at(x + i, z + j)] == null)
                    b.box(x - x0 + i, DEEP, z - z0 + j, 1, y - DEEP, 1, Skin.SNOW, Skin.SNOW, side, top);
            }
        }

        private static double puff(int x, int z) {
            return 0.5 + Math.floor(Math.max(0, Mesh.rough(x, z, 15, 41) * 0.65 + Mesh.rough(x, z, 44, 47) * 0.35 - 0.25) * 11) * 0.7;
        }
    }

    enum Tree {
        OAK, PINE, TALL, DARK, FLAT, CACTUS;

        void grow(Mesh out, double x, double y, double z, double n, Laying land, int wx, int wz) {
            Block b = new Block(out, (px, py, pz) -> land.sun(wx + px - x, py, wz + pz - z));
            double v = 0.85 + n * 0.3;
            double[] oak = {0.52 * v, 0.80 * v, 0.32 * v}, pine = {0.48 * v, 0.71 * v, 0.46 * v};
            switch (this) {
                case OAK, DARK -> {
                    double[] c = this == OAK ? oak : new double[]{0.40 * v, 0.47 * v, 0.23 * v};
                    b.box(x + 0.36, y, z + 0.36, 0.28, 0.9, 0.28, Skin.OAK_LOG, Skin.OAK_LOG, WHITE);
                    b.box(x - 0.22, y + 0.8, z - 0.22, 1.44, 0.9, 1.44, Skin.OAK_LEAVES, Skin.OAK_LEAVES, c);
                    b.box(x + 0.1, y + 1.7, z + 0.1, 0.8, 0.5, 0.8, Skin.OAK_LEAVES, Skin.OAK_LEAVES, c);
                }
                case TALL -> {
                    b.box(x + 0.36, y, z + 0.36, 0.28, 1.9, 0.28, Skin.OAK_LOG, Skin.OAK_LOG, WHITE);
                    b.box(x - 0.28, y + 1.7 + n * 0.5, z - 0.28, 1.56, 0.9, 1.56, Skin.OAK_LEAVES, Skin.OAK_LEAVES, new double[]{0.36 * v, 0.76 * v, 0.22 * v});
                }
                case PINE -> {
                    b.box(x + 0.38, y, z + 0.38, 0.24, 0.8, 0.24, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
                    b.box(x - 0.15, y + 0.6, z - 0.15, 1.3, 0.75, 1.3, Skin.SPRUCE_LEAVES, Skin.SPRUCE_LEAVES, pine);
                    b.box(x + 0.1, y + 1.35, z + 0.1, 0.8, 0.65, 0.8, Skin.SPRUCE_LEAVES, Skin.SPRUCE_LEAVES, pine);
                    b.box(x + 0.3, y + 2, z + 0.3, 0.4, 0.55, 0.4, Skin.SPRUCE_LEAVES, Skin.SPRUCE_LEAVES, pine);
                }
                case FLAT -> {
                    b.box(x + 0.38, y, z + 0.38, 0.24, 1.3, 0.24, Skin.OAK_LOG, Skin.OAK_LOG, WHITE);
                    b.box(x - 0.35, y + 1.3, z - 0.35, 1.7, 0.45, 1.7, Skin.OAK_LEAVES, Skin.OAK_LEAVES, new double[]{0.62 * v, 0.66 * v, 0.26 * v});
                }
                case CACTUS -> b.box(x + 0.32, y, z + 0.32, 0.36, 0.9 + n * 0.5, 0.36, Skin.CACTUS, Skin.CACTUS, WHITE);
            }
        }
    }

    /** One tile, its corner at the origin. */
    public Mesh tile(int level, int tx, int tz) {
        return new Laying(level, tx, tz).lay();
    }
}
