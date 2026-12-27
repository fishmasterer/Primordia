package dev.primordia.core.civ.rival;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Paints the Atlas: explored land in soft colours with little trees, hills and waves, blank paper where nobody has
 * been, each nation's borders, roads, and a small picture for everything marked. One pixel is one GUI pixel. Pure, so
 * tests can paint a map without the game; the screen uploads the pixels and draws the names over them.
 */
public final class AtlasPainter {
    private AtlasPainter() {}

    /** What part of the world is on show: {@code scale} blocks to a pixel, (x, z) in the middle. */
    public record View(int w, int h, double scale, double x, double z) {
        public int px(double bx) { return (int) Math.round((bx - x) / scale + w / 2.0); }
        public int py(double bz) { return (int) Math.round((bz - z) / scale + h / 2.0); }
        public double bx(double px) { return (px - w / 2.0) * scale + x; }
        public double bz(double py) { return (py - h / 2.0) * scale + z; }
    }

    /** One city's or Hall's part of a nation's land. The same {@code nation} number joins up, with no border between. */
    public record Realm(int x, int z, int reach, int nation, int colour) {}

    /** A picture on the map standing on (x, z). {@code edge} is the line round it. */
    public record Mark(String icon, int x, int z, int colour, int edge) {}

    /** A road: the first {@code paved} points paved, the rest dashed. */
    public record Way(List<Integer> xs, List<Integer> zs, int paved, boolean red) {}

    public static final int INK = 0xFF2E1C10, PAPER = 0xFFEEDFB6, CREAM = 0xFFF6EBCB;
    private static final int COAST = 0xFF6B5538, PAVED = 0xFFD9B67C, PAVED_EDGE = 0xFF5E4426, SURVEYED = 0xFF7A5634, RED = 0xFFB03A3A;

    private static final int[] LAND = new int[AtlasLand.Kind.values().length];
    static {
        set(AtlasLand.Kind.DEEP, 0x5F8FA6); set(AtlasLand.Kind.WATER, 0x86B3BC); set(AtlasLand.Kind.MEADOW, 0xBFC583);
        set(AtlasLand.Kind.FOREST, 0x8EA766); set(AtlasLand.Kind.CONIFER, 0x7F9A72); set(AtlasLand.Kind.JUNGLE, 0x79A558);
        set(AtlasLand.Kind.SWAMP, 0x98A070); set(AtlasLand.Kind.SAVANNA, 0xCFC07A); set(AtlasLand.Kind.DESERT, 0xE3C98A);
        set(AtlasLand.Kind.BADLANDS, 0xD49A66); set(AtlasLand.Kind.SNOW, 0xE9EBE4); set(AtlasLand.Kind.ROCK, 0xB9A78C);
        set(AtlasLand.Kind.SAND, 0xE8D7A2);
    }
    private static void set(AtlasLand.Kind k, int c) { LAND[k.ordinal()] = c; }

    private static final String[] TREE = {"..#..", ".###.", ".#o#.", "#ooo#", "..#.."}, PINE = {"..#..", ".#o#.", ".###.", "#ooo#", "..#.."},
            MOUNT = {"....#....", "...#o#...", "..#oo##..", ".#ooo###.", "#oooo####"}, DUNE = {"..##...", ".#..##.", "#.....#"},
            WAVE = {".#...#.", "#.#.#.#"}, REED = {"#...#", ".#.#.", ".#.#."};

    /** The pictures. # ink, r/R roof light and dark, w wall, d door, s stone, g/G gold, c/C cloth, b/B water, n/N crystal. */
    static final Map<String, String[]> ICONS = Map.ofEntries(
            Map.entry("village", new String[]{"....#......", "...#r#.....", "..#rRR#....", ".#rrRRR#...", "..#wwd#....", "..#wdd#....", "..#####...."}),
            Map.entry("town", new String[]{"......#......", ".....#r#.....", "..#.#rRR#.#..", ".#r##rRR##r#.", "#rRR#www#rRR#", "#rRR#wdw#rRR#", ".#w##wdw##w#.", ".#w#wwdww#w#.", ".###########."}),
            Map.entry("city", new String[]{".......#.......", "......#r#......", ".....#rRR#.....", ".#.#.#www#.#.#.", "#r##.#wdw#.##r#", "#rR#######.#rR#", "#ww#rrRRR###ww#",
                    "#wd#wwwww#w#dw#", "#ww#sssssss#ww#", "#wwssssdssssww#", "#ssssssdsssss##", "###############"}),
            Map.entry("hall", new String[]{"......#......", "......#gg....", "......#ggg...", ".....###.....", "....#ggG#....", "...#ggGGG#...", "..#gggGGGG#..", ".###########.",
                    "..#w#wdw#w#..", "..#w#wdw#w#..", ".#wwwwdwwww#.", ".###########."}),
            Map.entry("castle", new String[]{"....#cc....", "....#cc....", "#.#.#...#.#", "###.###.###", "#s#######s#", "#sssssssss#", "#sss###sss#", "#sss#d#sss#", "###########"}),
            Map.entry("tent", new String[]{"...#...", "..#c#..", "..#c#..", ".#cCC#.", ".#cdC#.", "#ccdCC#", "#######"}),
            Map.entry("spring", new String[]{"...#...", "..#b#..", ".#bBb#.", "#bBBbb#", "#bBbbb#", ".#bbb#.", "..###.."}),
            Map.entry("spring_closed", new String[]{"...#...", "..#b#..", ".#bbb#.", "#bdddb#", "#bdddb#", ".#bbb#.", "..###.."}),
            Map.entry("spring_open", new String[]{"...#...", "..#b#..", ".#bbb#.", "#bdddb#", "#bdgdb#", ".#bbb#.", "..###.."}),
            Map.entry("post", new String[]{"#cc..", "#cccc", "#cc..", "#....", "#....", "#...."}),
            Map.entry("node", new String[]{"..#..", ".#n#.", "#nNn#", ".#n#.", "..#.."}),
            Map.entry("rumour", new String[]{".####.", "##..##", "...##.", "..##..", "......", "..##.."}),
            Map.entry("pin", new String[]{".###.", "#ccc#", "#ccc#", ".###.", "..#..", "..#.."}),
            Map.entry("band", new String[]{"#######", "#ccgcc#", "#cgggc#", "#CCgCC#", "#######", "#......", "#......"}),
            Map.entry("member", new String[]{".##.", "#cc#", ".##.", "#cc#", "#cc#"}),
            Map.entry("due", new String[]{"#.....#", "##...##", ".##.##.", "..###..", ".##.##.", "#.#.#.#", ".#...#."}),
            Map.entry("wreck", new String[]{"..###....", ".#ccc#...", "#cwcw#.#.", "#wwcw##c#", "#ccccccc#", "#wwcwwwc#", "#cwcwwcc#", ".#ccccc#.", "..#####.."}),
            Map.entry("stop", new String[]{"#...#", ".#.#.", "..#..", ".#.#.", "#...#"}));

    public static int iconHeight(String icon) { return ICONS.get(icon).length; }

    public static int iconWidth(String icon) { return ICONS.get(icon)[0].length(); }

    /** Paints everything; the pixels are ARGB, row by row, every one of them solid. */
    public static int[] paint(View v, AtlasLand.Grid land, List<Realm> realms, List<Way> ways, List<Mark> marks) {
        // A margin round the view, so coasts and the paper's edge don't change as they come into it.
        int m = 10, w = v.w() + 2 * m, h = v.h() + 2 * m;
        View wide = new View(w, h, v.scale(), v.x(), v.z());
        int[] px = land(wide, land, marks);
        borders(px, wide, realms);
        for (Way way : ways) way(px, wide, way);
        for (Mark k : marks) stamp(px, w, h, k.icon(), wide.px(k.x()), wide.py(k.z()), k.colour(), k.edge());
        int[] out = new int[v.w() * v.h()];
        for (int y = 0; y < v.h(); y++) System.arraycopy(px, (y + m) * w + m, out, y * v.w(), v.w());
        return out;
    }

    private static int[] land(View v, AtlasLand.Grid g, List<Mark> marks) {
        int w = v.w(), h = v.h();
        byte[] kind = new byte[w * h];
        float[] shade = new float[w * h];
        int n = Math.max(1, Math.min(4, (int) Math.round(v.scale() / g.step())));
        int kinds = LAND.length;
        int[] votes = new int[kinds];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double bx = v.bx(x), bz = v.bz(y);
                if (n == 1) { // close in, cells are bigger than a pixel: bend their straight sides
                    bx += (noise(bx, bz, 7, 11) - 0.5) * 5;
                    bz += (noise(bx, bz, 7, 23) - 0.5) * 5;
                }
                Arrays.fill(votes, 0);
                int seen = 0, light = 0, best = -1;
                for (int j = 0; j < n; j++)
                    for (int i = 0; i < n; i++) {
                        byte c = g.at((int) Math.floor(bx + i * v.scale() / n), (int) Math.floor(bz + j * v.scale() / n));
                        AtlasLand.Kind k = AtlasLand.kind(c);
                        if (k == null) continue;
                        seen++;
                        light += AtlasLand.shade(c);
                        votes[k.ordinal()] += k.water() ? 3 : 2; // thin rivers survive zooming out
                    }
                for (int k = 0; k < kinds; k++) if (votes[k] > 0 && (best < 0 || votes[k] > votes[best])) best = k;
                int at = y * w + x;
                kind[at] = (byte) best;
                shade[at] = seen == 0 ? 0 : (float) light / seen - AtlasLand.FLAT;
            }
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int at = y * w + x;
                if (kind[at] < 0) continue;
                boolean wet = wet(kind[at]);
                int c = LAND[kind[at]];
                boolean edge = false, near = false;
                for (int j = -2; j <= 2; j++)
                    for (int i = -2; i <= 2; i++) {
                        int xx = x + i, yy = y + j;
                        if (xx < 0 || yy < 0 || xx >= w || yy >= h || kind[yy * w + xx] < 0) continue;
                        boolean other = wet(kind[yy * w + xx]) != wet;
                        near |= other;
                        edge |= other && Math.abs(i) + Math.abs(j) == 1;
                    }
                if (!wet && edge) c = COAST & 0xFFFFFF;
                else if (wet) c = near ? mix(c, 0xD4E6DC, 0.3) : c;
                else c = scale(c, 1 + shade[at] * 0.05);
                px[at] = 0xFF000000 | c;
            }
        scenery(px, kind, v, marks);
        paper(px, kind, v);
        return px;
    }

    private static boolean wet(int kind) {
        return kind == AtlasLand.Kind.DEEP.ordinal() || kind == AtlasLand.Kind.WATER.ordinal();
    }

    /** Trees, hills, dunes and waves on a jittered grid tied to the world, so they stay put as the map moves. */
    private static void scenery(int[] px, byte[] kind, View v, List<Mark> marks) {
        int w = v.w(), h = v.h();
        double step = 11 * v.scale();
        int gx0 = (int) Math.floor(v.bx(0) / step) - 1, gx1 = (int) Math.floor(v.bx(w) / step) + 1;
        int gz0 = (int) Math.floor(v.bz(0) / step) - 1, gz1 = (int) Math.floor(v.bz(h) / step) + 1;
        for (int gz = gz0; gz <= gz1; gz++)
            for (int gx = gx0; gx <= gx1; gx++) {
                int x = v.px((gx + hash(gx, gz, 5) * 0.8) * step), y = v.py((gz + hash(gx, gz, 6) * 0.5) * step);
                if (x < 4 || y < 5 || x >= w - 4 || y >= h - 1 || hash(gx, gz, 7) < 0.12) continue;
                int k = kind[y * w + x];
                boolean clear = k >= 0;
                for (int j = -4; j <= 0 && clear; j++) for (int i = -3; i <= 3 && clear; i++) clear = kind[(y + j) * w + x + i] == k;
                for (Mark q : marks) if (Math.abs(v.px(q.x()) - x) < 10 && Math.abs(v.py(q.z()) - y) < 9) { clear = false; break; }
                if (!clear) continue;
                switch (AtlasLand.Kind.values()[k]) {
                    case FOREST -> glyph(px, w, TREE, x, y, 0x4A663A, 0x6F8F4E);
                    case JUNGLE -> glyph(px, w, TREE, x, y, 0x34602C, 0x5E9440);
                    case CONIFER -> glyph(px, w, PINE, x, y, 0x3F5C46, 0x628262);
                    case SNOW -> glyph(px, w, PINE, x, y, 0x5E7A78, 0xF8FAF6);
                    case ROCK -> glyph(px, w, MOUNT, x, y, 0x6E5C48, 0xDDD0B8);
                    case BADLANDS -> glyph(px, w, MOUNT, x, y, 0x96552F, 0xE8B380);
                    case DESERT -> glyph(px, w, DUNE, x, y, 0xC09C58, 0);
                    case SWAMP -> glyph(px, w, REED, x, y, 0x66704A, 0);
                    case SAVANNA -> { if (hash(gx, gz, 8) < 0.4) glyph(px, w, TREE, x, y, 0x7E7A3C, 0xA8A257); }
                    case DEEP -> glyph(px, w, WAVE, x, y, 0x7FABBC, 0);
                    default -> { }
                }
            }
    }

    private static void glyph(int[] px, int w, String[] g, int cx, int cy, int ink, int light) {
        for (int j = 0; j < g.length; j++)
            for (int i = 0; i < g[j].length(); i++) {
                char ch = g[j].charAt(i);
                int x = cx - g[j].length() / 2 + i, y = cy - g.length + 1 + j;
                if (ch != '.' && x >= 0 && y >= 0 && x < w && y * w + x < px.length) px[y * w + x] = 0xFF000000 | (ch == 'o' ? light : ink);
            }
    }

    /** Blank paper over unseen land, eating raggedly into the explored edge and thinning out in a stipple. */
    private static void paper(int[] px, byte[] kind, View v) {
        int w = v.w(), h = v.h();
        float[] d = new float[w * h]; // pixels from unseen land
        for (int i = 0; i < d.length; i++) d[i] = kind[i] < 0 ? 0 : 99;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (x > 0) d[i] = Math.min(d[i], d[i - 1] + 1);
                if (y > 0) d[i] = Math.min(d[i], d[i - w] + 1);
                if (x > 0 && y > 0) d[i] = Math.min(d[i], d[i - w - 1] + 1.41f);
                if (x < w - 1 && y > 0) d[i] = Math.min(d[i], d[i - w + 1] + 1.41f);
            }
        for (int y = h - 1; y >= 0; y--)
            for (int x = w - 1; x >= 0; x--) {
                int i = y * w + x;
                if (x < w - 1) d[i] = Math.min(d[i], d[i + 1] + 1);
                if (y < h - 1) d[i] = Math.min(d[i], d[i + w] + 1);
                if (x < w - 1 && y < h - 1) d[i] = Math.min(d[i], d[i + w + 1] + 1.41f);
                if (x > 0 && y < h - 1) d[i] = Math.min(d[i], d[i + w - 1] + 1.41f);
            }
        double bite = Math.min(5, 24 / v.scale());
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (d[i] > 9) continue;
                double in = d[i] <= 0 ? 0 : (d[i] - noise(v.bx(x), v.bz(y), 40, 31) * bite) / 3;
                if (in <= BAYER[(y & 3) * 4 + (x & 3)]) px[i] = 0xFF000000 | scale(PAPER & 0xFFFFFF, 0.985 + hash(x, y, 3) * 0.03);
            }
    }

    private static final double[] BAYER = new double[16];
    static {
        int[] b = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
        for (int i = 0; i < 16; i++) BAYER[i] = (b[i] + 0.5) / 16;
    }

    /**
     * Which nation's land a place is in: that of the city it lies deepest inside, or -1 outside them all. Where two
     * nations meet, the border runs between them.
     */
    public static int nation(List<Realm> realms, double x, double z) {
        int best = -1;
        double most = 0;
        for (Realm r : realms) {
            double in = r.reach() - Math.hypot(x - r.x(), z - r.z());
            if (in > most) { most = in; best = r.nation(); }
        }
        return best;
    }

    /** Each nation's land washed in its colour, strongest along a solid border line. */
    private static void borders(int[] px, View v, List<Realm> realms) {
        if (realms.isEmpty()) return;
        int w = v.w(), h = v.h();
        int[] who = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double bx = v.bx(x), bz = v.bz(y);
                boolean any = false;
                for (Realm r : realms) if (Math.abs(bx - r.x()) < r.reach() + 30 && Math.abs(bz - r.z()) < r.reach() + 30) { any = true; break; }
                who[y * w + x] = any ? nation(realms, bx + (noise(bx, bz, 60, 41) - 0.5) * 50, bz + (noise(bx, bz, 60, 43) - 0.5) * 50) : -1;
            }
        Map<Integer, Integer> colours = new java.util.HashMap<>();
        for (Realm r : realms) colours.putIfAbsent(r.nation(), r.colour() & 0xFFFFFF);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x, k = who[i];
                if (k < 0) continue;
                int near = 9;
                for (int s = 1; s <= 4 && near == 9; s++)
                    if (x >= s && who[i - s] != k || x + s < w && who[i + s] != k || y >= s && who[i - s * w] != k || y + s < h && who[i + s * w] != k) near = s;
                int c = colours.get(k);
                px[i] = 0xFF000000 | (near == 1 ? scale(c, 0.8) : mix(px[i] & 0xFFFFFF, c, near == 9 ? 0.1 : 0.5 - near * 0.09));
            }
    }

    private static void way(int[] px, View v, Way r) {
        int n = Math.min(r.xs().size(), r.zs().size());
        for (int pass = 0; pass < 2; pass++)
            for (int i = 1; i < n; i++) {
                boolean paved = i < r.paved();
                if (pass == 1 && !paved) continue;
                int x0 = v.px(r.xs().get(i - 1)), y0 = v.py(r.zs().get(i - 1)), x1 = v.px(r.xs().get(i)), y1 = v.py(r.zs().get(i));
                int len = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
                if (len > 4 * (v.w() + v.h())) continue;
                for (int s = 0; s <= len; s++) {
                    int x = x0 + Math.round((float) (x1 - x0) * s / len), y = y0 + Math.round((float) (y1 - y0) * s / len);
                    if (!paved && Math.floorMod(x + y, 6) >= 3) continue;
                    int size = paved && pass == 0 ? 3 : 2, off = pass == 0 && paved ? -1 : 0;
                    int c = pass == 1 ? PAVED : paved ? r.red() ? RED : PAVED_EDGE : r.red() ? RED : SURVEYED;
                    for (int b = 0; b < size; b++) for (int a = 0; a < size; a++) dot(px, v.w(), v.h(), x + a + off, y + b + off, c);
                }
            }
    }

    private static void dot(int[] px, int w, int h, int x, int y, int c) {
        if (x >= 0 && y >= 0 && x < w && y < h) px[y * w + x] = c;
    }

    /** A picture with its middle on (cx, cy) and a line of {@code edge} round it. Pixels outside are left alone. */
    public static void stamp(int[] px, int w, int h, String icon, int cx, int cy, int colour, int edge) {
        String[] g = ICONS.get(icon);
        int x0 = cx - g[0].length() / 2, y0 = cy - g.length / 2;
        for (int pass = 0; pass < 2; pass++)
            for (int j = 0; j < g.length; j++)
                for (int i = 0; i < g[j].length(); i++) {
                    char ch = g[j].charAt(i);
                    if (ch == '.') continue;
                    int x = x0 + i, y = y0 + j;
                    if (pass == 0) {
                        dot(px, w, h, x - 1, y, edge);
                        dot(px, w, h, x + 1, y, edge);
                        dot(px, w, h, x, y - 1, edge);
                        dot(px, w, h, x, y + 1, edge);
                    } else dot(px, w, h, x, y, ink(ch, colour, icon));
                }
    }

    private static int ink(char ch, int colour, String icon) {
        int c = colour & 0xFFFFFF;
        return 0xFF000000 | switch (ch) {
            case 'r', 'c' -> scale(c, 1.12);
            case 'R', 'C' -> scale(c, 0.82);
            case 'b' -> c;
            case 'B' -> 0xFFFFFF;
            case 'w' -> 0xECDDB8;
            case 'd' -> 0x5A4028;
            case 's' -> 0xB8AA8E;
            case 'g' -> 0xE6BC3C;
            case 'G' -> 0xB88A20;
            case 'n' -> 0x2F7F9F;
            case 'N' -> 0x9ADCEC;
            default -> icon.equals("rumour") || icon.equals("stop") || icon.equals("due") ? c : INK & 0xFFFFFF;
        };
    }

    private static int scale(int c, double f) {
        return ch(c >> 16, f) << 16 | ch(c >> 8, f) << 8 | ch(c, f);
    }

    private static int ch(int c, double f) {
        return Math.max(0, Math.min(255, (int) ((c & 255) * f)));
    }

    private static int mix(int a, int b, double t) {
        int r = 0;
        for (int s = 0; s <= 16; s += 8) r |= (int) ((a >> s & 255) * (1 - t) + (b >> s & 255) * t) << s;
        return r;
    }

    private static double hash(int x, int z, int seed) {
        int n = x * 374761393 + z * 668265263 + seed * 1442695041;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFF) / 65536.0;
    }

    private static double noise(double x, double z, double size, int seed) {
        double gx = x / size, gz = z / size;
        int ix = (int) Math.floor(gx), iz = (int) Math.floor(gz);
        double fx = gx - ix, fz = gz - iz;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(ix, iz, seed) * (1 - fx) + hash(ix + 1, iz, seed) * fx, b = hash(ix, iz + 1, seed) * (1 - fx) + hash(ix + 1, iz + 1, seed) * fx;
        return a * (1 - fz) + b * fz;
    }
}
