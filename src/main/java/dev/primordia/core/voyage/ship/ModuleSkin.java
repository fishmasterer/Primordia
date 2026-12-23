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
    /** A neck of plates is cut from this far into its patch, clear of the dark rim. */
    private static final int RIM = 4;
    private final Map<String, List<Face>> faces = new LinkedHashMap<>();

    private ModuleSkin(int version) {
        this.version = version;
        List<Box> all = new ArrayList<>();
        Map<String, Integer> starts = new LinkedHashMap<>();
        for (var known : List.of(Modules.all(), VehicleParts.looks())) known.forEach((id, v) -> {
            starts.put(Modules.shortId(id), all.size());
            for (Box b : boxes(id)) all.add(known == Modules.all() ? b.inCell() : b.scaled());
        });
        int neck = all.size();
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.ENGINE).inCell());
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.HULL).inCell());
        all.add(new Box(0, 0, 0, 16, 16, 16, Mat.TRIM).inCell());
        List<Face> laid = shared(ShipMesh.layout(all), starts);
        faces.put(NECK, List.copyOf(laid.subList(neck * 6, neck * 6 + 6)));
        faces.put(PLATES, List.copyOf(laid.subList(neck * 6 + 6, neck * 6 + 12)));
        faces.put(STRIPE, List.copyOf(laid.subList(neck * 6 + 12, neck * 6 + 18)));
        starts.forEach((id, at) -> faces.put(id, List.copyOf(laid.subList(at * 6, (at + boxes(id).size()) * 6))));
        height = (laid.stream().mapToInt(f -> f.v() + f.h()).max().orElse(1) + 63) / 64 * 64;
    }

    /** What decides how a face is painted: two that agree in all of it are painted once and share the spot. */
    private record Look(Maker.Skin skin, Mat mat, int w, int h, char side) {}

    /**
     * The same faces with a new place each, one for every {@link Look}, the highest first so that rows fill well. With hundreds
     * of modules a spot for every face would need a texture no graphics card takes.
     */
    private static List<Face> shared(List<Face> all, Map<String, Integer> starts) {
        List<Look> looks = new ArrayList<>();
        java.util.TreeMap<Integer, String> at = new java.util.TreeMap<>();
        starts.forEach((id, n) -> at.put(n, id));
        int own = starts.entrySet().stream().mapToInt(e -> e.getValue() + boxes(e.getKey()).size()).max().orElse(0);
        for (int i = 0; i < all.size(); i++) {
            Face f = all.get(i);
            var of = i / 6 < own ? at.floorEntry(i / 6) : null; // past the modules' own come the necks' patches
            looks.add(new Look(of == null ? null : skin(of.getValue()), f.box().mat(), f.w(), f.h(), "ud".indexOf(f.side()) >= 0 ? f.side() : 's'));
        }
        List<Look> order = looks.stream().distinct().sorted(java.util.Comparator.comparingInt((Look l) -> -l.h()).thenComparingInt(l -> -l.w())).toList();
        Map<Look, int[]> spots = new java.util.HashMap<>();
        int u = 0, v = 0, row = 0;
        for (Look l : order) {
            if (u + l.w() > WIDTH) {
                u = 0;
                v += row;
                row = 0;
            }
            spots.put(l, new int[]{u, v});
            u += l.w();
            row = Math.max(row, l.h());
        }
        List<Face> out = new ArrayList<>(all.size());
        for (int i = 0; i < all.size(); i++) {
            Face f = all.get(i);
            int[] to = spots.get(looks.get(i));
            out.add(new Face(f.box(), f.side(), f.corners(), f.w(), f.h(), to[0], to[1]));
        }
        return out;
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
        return faces.get(PLATES).stream().map(f -> new Face(f.box(), f.side(), f.corners(), f.w() - 2 * RIM, f.h() - 2 * RIM, f.u() + RIM, f.v() + RIM)).toList();
    }

    /** As above, for a plain painted plate, or a stripe in the ship's second colour. */
    public List<Face> plate(boolean stripe) {
        return faces.get(stripe ? STRIPE : PLATES);
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    /** The texture, {@link #WIDTH} wide, row by row in ARGB. */
    public int[] paint() {
        int[] out = new int[WIDTH * height];
        java.util.Set<Integer> done = new java.util.HashSet<>();
        for (var some : faces.entrySet()) for (Face f : some.getValue()) {
            int at = f.v() * WIDTH + f.u();
            if (!done.add(at)) continue;
            int[][] px = face(base(f.box().mat(), skin(some.getKey())), f.box().mat(), f.w(), f.h(), f.side(), at * 31L + 7);
            for (int y = 0; y < f.h(); y++) for (int x = 0; x < f.w(); x++) out[(f.v() + y) * WIDTH + f.u() + x] = 0xFF000000 | px[y][x];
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
            case GLASS -> mix(base(m), s.glow(), 0.35);
            case WOOD, CLOTH -> base(m);
        };
    }

    private static int base(Mat m) {
        return switch (m) {
            case HULL -> 0xE8E8E2;
            case TRIM -> 0xD6D6D6;
            case ENGINE -> 0x464A54;
            case GLASS -> 0x96D6F0;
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
