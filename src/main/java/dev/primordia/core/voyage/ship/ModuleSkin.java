package dev.primordia.core.voyage.ship;

import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipMesh.Box;
import dev.primordia.core.voyage.ShipMesh.Face;
import dev.primordia.core.voyage.ShipMesh.Mat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The one texture every module and vehicle part is drawn from: each module's faces, their places on it, and the paint. It is painted here
 * and not kept as a picture, so a module added by a datapack has its texture too. The materials are the ones
 * {@code tools/ship-preview/paint.py} gives the ship parts.
 */
public final class ModuleSkin {
    private static volatile ModuleSkin current;

    /** Wider than the parts' texture: it has many hundreds of modules on it. */
    public static final int WIDTH = 4096;
    public final int version, height;
    /** The faces that what joins two modules is cut from: no module's id has a space in it. */
    private static final String NECK = " neck", PLATES = " plates", STRIPE = " stripe";
    private final Map<String, List<Face>> faces = new LinkedHashMap<>();
    /** What is painted, and where. */
    private final List<Sheet> sheets = new ArrayList<>();

    private record Sheet(Look look, int u, int v, int w, int h) {}

    private ModuleSkin(int version) {
        this.version = version;
        List<Box> all = new ArrayList<>();
        Map<String, Integer> starts = new LinkedHashMap<>();
        for (var known : List.of(Modules.all(), VehicleParts.looks())) known.forEach((id, v) -> {
            starts.put(Modules.shortId(id), all.size());
            for (Box b : boxes(id)) all.add(known == Modules.all() ? b.inCell().of(metal(id)) : b.scaled());
        });
        int neck = all.size(), ships = Modules.all().keySet().stream().mapToInt(id -> boxes(id).size()).sum();
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.ENGINE).inCell());
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.HULL).inCell());
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.TRIM).inCell());
        List<Face> laid = shared(ShipMesh.layout(all), starts, ships, sheets);
        faces.put(NECK, List.copyOf(laid.subList(neck * 6, neck * 6 + 6)));
        faces.put(PLATES, List.copyOf(laid.subList(neck * 6 + 6, neck * 6 + 12)));
        faces.put(STRIPE, List.copyOf(laid.subList(neck * 6 + 12, neck * 6 + 18)));
        starts.forEach((id, at) -> faces.put(id, List.copyOf(laid.subList(at * 6, (at + boxes(id).size()) * 6))));
        height = (laid.stream().mapToInt(f -> f.v() + f.h()).max().orElse(1) + 63) / 64 * 64;
    }

    /**
     * What decides how a face is painted: two that agree in all of it are painted once and share the spot. The faces of a ship's
     * modules have no size here: they are cut from one sheet of blocks for each material, a pixel a texel, so that the blocks'
     * edges meet from face to face and from cell to cell as they do in a wall.
     */
    private record Look(Maker.Skin skin, Mat mat, int w, int h, char side) {
        boolean blocks() { return w == 0; }
    }

    /** Whether it takes a coat, so that a ship's own blocks of it are painted white and coloured as they are drawn. */
    private static boolean worn(Mat m) {
        return m == Mat.HULL || m == Mat.TRIM;
    }

    /** The blocks' pattern starts again after this many pixels: a cell, four blocks. */
    private static final int AGAIN = ShipLayout.WIDE;

    /** Where on its sheet of blocks a face starts, by where its box is in its cell. */
    private static int[] start(Face f) {
        float[] c = f.corners()[0];
        float along = switch (f.side()) {
            case 'n' -> -c[0];
            case 'e' -> -c[2];
            case 'w' -> c[2];
            default -> c[0];
        }, down = f.side() == 'u' ? c[2] : f.side() == 'd' ? -c[2] : -c[1];
        return new int[]{Math.floorMod(Math.round(along), AGAIN), Math.floorMod(Math.round(down), AGAIN)};
    }

    /**
     * The same faces with a new place each, one for every {@link Look}, the highest first so that rows fill well. With hundreds
     * of modules a spot for every face would need a texture no graphics card takes.
     */
    private static List<Face> shared(List<Face> all, Map<String, Integer> starts, int ships, List<Sheet> sheets) {
        List<Look> looks = new ArrayList<>();
        java.util.TreeMap<Integer, String> at = new java.util.TreeMap<>();
        starts.forEach((id, n) -> at.put(n, id));
        int own = starts.entrySet().stream().mapToInt(e -> e.getValue() + boxes(e.getKey()).size()).max().orElse(0);
        Map<Look, int[]> sizes = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) {
            Face f = all.get(i);
            var of = i / 6 < own ? at.floorEntry(i / 6) : null; // past the modules' own come the necks' patches
            char side = "ud".indexOf(f.side()) >= 0 ? f.side() : 's';
            Look look = i / 6 >= ships && of != null
                    ? new Look(skin(of.getValue()), f.box().mat(), f.w(), f.h(), side) : new Look(of == null || worn(f.box().mat()) ? null : skin(of.getValue()), f.box().mat(), 0, 0, side);
            looks.add(look);
            int[] from = look.blocks() ? start(f) : new int[2], most = sizes.computeIfAbsent(look, l -> new int[2]);
            most[0] = Math.max(most[0], from[0] + f.w());
            most[1] = Math.max(most[1], from[1] + f.h());
        }
        List<Look> order = sizes.keySet().stream().sorted(java.util.Comparator.comparingInt((Look l) -> -sizes.get(l)[1]).thenComparingInt(l -> -sizes.get(l)[0])).toList();
        Map<Look, int[]> spots = new java.util.HashMap<>();
        int u = 0, v = 0, row = 0;
        for (Look l : order) {
            int[] size = sizes.get(l);
            if (u + size[0] > WIDTH) {
                u = 0;
                v += row;
                row = 0;
            }
            spots.put(l, new int[]{u, v});
            sheets.add(new Sheet(l, u, v, size[0], size[1]));
            u += size[0];
            row = Math.max(row, size[1]);
        }
        List<Face> out = new ArrayList<>(all.size());
        for (int i = 0; i < all.size(); i++) {
            Face f = all.get(i);
            int[] to = spots.get(looks.get(i)), from = looks.get(i).blocks() ? start(f) : new int[2];
            out.add(new Face(f.box(), f.side(), f.corners(), f.w(), f.h(), to[0] + from[0], to[1] + from[1]));
        }
        return out;
    }

    /** What a ship's plain plates and trim are made of. */
    private static final Maker.Skin PLAIN = new Maker.Skin(base(Mat.HULL), base(Mat.TRIM), base(Mat.ENGINE), base(Mat.GLOW));

    /** What a ship's module is made of: its own metal, its maker's, or the plain one. */
    public static Maker.Skin metal(String id) {
        Maker.Skin s = id == null ? null : skin(id);
        return s == null ? PLAIN : s;
    }

    /** The metal a module comes in: its own, else its maker's, or null for the plain one. */
    private static Maker.Skin skin(String id) {
        ModuleVariant v = Modules.get(id).orElse(null);
        return v == null ? null : v.skin() != null ? v.skin() : v.maker().isEmpty() ? null : Makers.get(v.maker()).map(Maker::skin).orElse(null);
    }

    /** The skin for the modules as they are loaded now. */
    public static ModuleSkin current() {
        ModuleSkin s = current;
        if (s == null || s.version != Modules.version()) current = s = new ModuleSkin(Modules.version());
        return s;
    }

    /** The texture's size. */
    public ShipMesh.Sheet sheet() {
        return new ShipMesh.Sheet(WIDTH, height);
    }

    /** A module's own boxes, then those of each of its joints in turn. */
    private static List<Box> boxes(String id) {
        List<Box> out = new ArrayList<>(Modules.get(id).map(ModuleVariant::boxes).orElse(List.of()));
        for (ModuleVariant.Joint j : Modules.joints(id)) out.addAll(j.boxes());
        return out;
    }

    /** A module's faces in its own cell with nothing beside it, or none for one nobody knows. */
    public List<Face> faces(String id) {
        List<Face> all = faces.getOrDefault(id, List.of());
        return all.isEmpty() ? all : all.subList(0, Modules.get(id).orElseThrow().boxes().size() * 6);
    }

    /** The six faces of one of a module's boxes: its own first, then those of its joints in turn. */
    public List<Face> box(String id, int at) {
        return faces.get(id).subList(at * 6, at * 6 + 6);
    }

    /** The six faces a neck between two modules takes its texture from, a cell on a side: dark, or plates. */
    public List<Face> neck(Mat m) {
        if (m != Mat.HULL) return faces.get(NECK);
        return faces.get(PLATES);
    }

    /** As above, for a plain painted plate, or a stripe in the ship's second colour. */
    public List<Face> plate(boolean stripe) {
        return faces.get(stripe ? STRIPE : PLATES);
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    /** The texture, {@link #WIDTH} wide, row by row in ARGB. */
    public int[] paint() {
        int[] out = new int[WIDTH * height];
        for (Sheet s : sheets) {
            Look l = s.look();
            int base = l.blocks() && worn(l.mat()) ? 0xEEEEEE : base(l.mat(), l.skin());
            int[][] px = l.blocks() ? blocks(base, l.mat(), s.w(), s.h(), l.side()) : face(base, l.mat(), s.w(), s.h(), l.side(), (s.v() * WIDTH + s.u()) * 31L + 7);
            for (int y = 0; y < s.h(); y++) for (int x = 0; x < s.w(); x++) out[(s.v() + y) * WIDTH + s.u() + x] = 0xFF000000 | px[y][x];
        }
        return out;
    }

    private static final int GLASS_DARK = 0x346096, WHITE = 0xFFFFFF;

    /** A material's colour, in a line's or a maker's metal. */
    private static int base(Mat m, Maker.Skin s) {
        return s == null ? base(m) : switch (m) {
            case HULL -> s.hull();
            case TRIM -> s.trim();
            case ENGINE -> s.engine();
            case GLOW, CORE, FLAME -> s.glow();
            case GLASS -> mix(0x223C50, s.glow(), 0.08);
            case WOOD, CLOTH -> base(m);
        };
    }

    private static int base(Mat m) {
        return switch (m) {
            case HULL -> 0xE8E8E2;
            case TRIM -> 0xD6D6D6;
            case ENGINE -> 0x464A54;
            case GLASS -> 0x2E5068;
            case GLOW, FLAME -> 0x78DCFF;
            case CORE -> 0xFFD65A;
            case WOOD -> 0x8E6A42;
            case CLOTH -> 0xE4E0D6;
        };
    }

    private static int mix(int a, int b, double t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * t) << s;
        return out;
    }

    private static int shade(int c, double k) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.max(0, Math.min(255, (c >> s & 255) * k)) << s;
        return out;
    }

    private static int grain(int c, int by) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= Math.max(0, Math.min(255, (c >> s & 255) + by)) << s;
        return out;
    }

    /** The side of a block, in pixels. */
    private static final int BLOCK = 16;

    /** A plate of hull or grating: where it starts and how large it is, in blocks, how bright it is, and what is on it. */
    private record Plate(int x, int y, int w, int h, double tone, char on) {}

    /** How plates lie on a cell's four by four blocks: large and small ones, a few with a vent (v), rivets (r), a hatch (h) or a groove (g). */
    private static final List<Plate> PLATING = List.of(new Plate(0, 0, 2, 1, 1, ' '), new Plate(2, 0, 1, 1, 0.94, 'r'), new Plate(3, 0, 1, 2, 1.02, ' '),
            new Plate(0, 1, 1, 1, 0.91, 'v'), new Plate(1, 1, 2, 1, 1.01, 'g'), new Plate(0, 2, 1, 2, 1.02, ' '), new Plate(1, 2, 2, 1, 0.96, ' '),
            new Plate(3, 2, 1, 1, 1, 'r'), new Plate(1, 3, 1, 1, 1.01, ' '), new Plate(2, 3, 2, 1, 0.92, 'h'));

    /**
     * A wall of blocks, a pixel a texel and a few flat tones each, as the game's own are: metal plates of several sizes with a
     * lit upper edge, smooth painted trim, dark ribbed grating, and framed panes of dark glass.
     */
    private static int[][] blocks(int base, Mat m, int w, int h, char side) {
        int[][] px = new int[h][w];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int ax = x % AGAIN, ay = y % AGAIN, bx = ax / BLOCK, by = ay / BLOCK, i = ax % BLOCK, j = ay % BLOCK;
            // Flecks two pixels wide, the same wherever the pattern comes round.
            int fleck = new Random(ax / 2 * 7919L + ay * 104729L + m.ordinal() * 31L).nextInt(97) % 14;
            double speck = fleck == 0 ? 0.965 : fleck == 1 ? 1.025 : 1;
            boolean top = j == 0, left = i == 0, foot = j == BLOCK - 1, right = i == BLOCK - 1;
            px[y][x] = switch (m) {
                case HULL -> shade(base, plate(ax, ay) * speck);
                case ENGINE -> {
                    boolean ribs = (bx + 2 * by) % 4 == 0;
                    double k = foot || right ? 0.7 : top || left ? 1.18 : ribs && i > 1 && i < 14 && j > 1 && j < 14 ? j % 3 == 0 ? 0.72 : j % 3 == 1 ? 1.1 : 1 : speck;
                    yield shade(base, k);
                }
                case GLASS -> {
                    boolean frame = top || left || foot || right;
                    boolean glint = (bx + by) % 2 == 0 && j < 8 && (i + j == 10 || i + j == 11) && j > 2;
                    yield frame ? shade(base, top || left ? 1.45 : 0.55) : glint ? mix(base, WHITE, 0.4) : shade(base, 1.12 - 0.03 * (j / 3 * 3));
                }
                case GLOW, CORE, FLAME -> mix(base, WHITE, 0.42 + 0.06 * ((i / 2 + j / 2) % 2) + (i / 4 + j / 4) % 2 * 0.08);
                default -> shade(base, (foot || right ? 0.88 : top || left ? 1.06 : 1) * speck);
            };
        }
        return px;
    }

    /** How bright a pixel of a cell's plating is, from 0, 0 at its top left. */
    private static double plate(int x, int y) {
        for (Plate p : PLATING) {
            int i = x - p.x * BLOCK, j = y - p.y * BLOCK, w = p.w * BLOCK, h = p.h * BLOCK;
            if (i < 0 || j < 0 || i >= w || j >= h) continue;
            if (i == w - 1 || j == h - 1) return 0.78; // the seam, and the light on the edge beside it
            if (i == 0 || j == 0) return 1.07;
            boolean corner = (i == 2 || i == w - 4) && (j == 2 || j == h - 4);
            if (p.on == 'r' && corner) return 0.7;
            if (p.on == 'v' && i > 2 && i < w - 4 && j > 3 && j < h - 4) return j % 2 == 0 ? 0.55 : 0.85;
            if (p.on == 'g' && j == h / 2) return 0.82;
            if (p.on == 'h' && i >= 4 && i < w - 5 && j >= 3 && j < h - 4) {
                boolean edge = i == 4 || i == w - 6 || j == 3 || j == h - 5;
                return edge ? 0.76 : i > w - 11 && j == h / 2 ? 0.6 : p.tone + 0.05;
            }
            return p.tone;
        }
        return 1;
    }

    /** One face: grain and a fall of shade on walls, a rim, plate seams and rivets on hull, ribs on engine, a glint on glass. */
    private static int[][] face(int base, Mat m, int w, int h, char side, long seed) {
        Random rnd = new Random(seed);
        boolean solid = m == Mat.HULL || m == Mat.TRIM || m == Mat.ENGINE || m == Mat.WOOD || m == Mat.CLOTH;
        int[][] px = new int[h][w];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c;
            if (solid) {
                c = grain(base, rnd.nextInt(9) - 4);
                if (side != 'u' && side != 'd' && h > 2) c = mix(c, shade(c, 0.88), y / (h - 1.0));
            } else if (m == Mat.GLASS) {
                c = mix(base, GLASS_DARK, y / Math.max(1.0, h - 1) * 0.7);
                if (Math.floorMod(x - y, 7) < 2 && x < w * 0.6) c = mix(c, WHITE, 0.5);
            } else {
                double cx = (w - 1) / 2.0, cy = (h - 1) / 2.0;
                c = mix(0xFFFFEB, base, Math.min(1, Math.hypot((x - cx) / Math.max(1, cx + 0.5), (y - cy) / Math.max(1, cy + 0.5))));
            }
            px[y][x] = c;
        }
        if (!solid || w <= 2 || h <= 1) return px;
        if (m == Mat.CLOTH) { // a weave and a hem, no metal rim
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (y == 0 || y == h - 1 || x % 6 == 5) px[y][x] = shade(px[y][x], 0.9);
            return px;
        }
        int dark = shade(base, 0.62), light = shade(base, 1.12);
        for (int x = 0; x < w; x++) {
            px[h - 1][x] = dark;
            if (h > 2 && side != 'u') px[0][x] = light;
        }
        for (int[] row : px) row[0] = row[w - 1] = dark;
        if (m == Mat.HULL && w >= 12) for (int x = 8; x < w - 2; x += 8) for (int y = 1; y < h - 1; y++) px[y][x] = dark;
        if (m == Mat.HULL && w >= 6 && h >= 5) for (int x : new int[]{2, w - 3}) for (int y : new int[]{2, h - 3}) px[y][x] = shade(base, 0.8);
        if (m == Mat.WOOD) { // boards along the longer way, with a joint here and there
            boolean along = w >= h;
            for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
                int across = along ? y : x, down = along ? x : y;
                if (across % 4 == 3 || (down + across / 4 * 7) % 19 == 9) px[y][x] = shade(px[y][x], 0.78);
            }
        }
        if (m == Mat.ENGINE && h >= 4) for (int y = 2; y < h - 1; y += 3) for (int x = 1; x < w - 1; x++) px[y][x] = shade(base, 0.75);
        return px;
    }
}
