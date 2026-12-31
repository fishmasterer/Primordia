package dev.primordia.core.voyage.headquarters.station;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What every station is put together from: its canvas and spots, its gates and guns, and what stands about in its rooms. */
abstract class Kit {
    static final String S = "primordia:station_";
    static final String HULL = S + "hull", RIB = S + "rib[axis=y]", RIBX = S + "rib[axis=x]", RIBZ = S + "rib[axis=z]", TRIM = S + "trim", BAND = S + "band",
            STRIP = S + "strip[upright=false]", POST = S + "strip[upright=true]", COOL = S + "strip_cool[upright=true]", LAMP = S + "lamp", GLASS = S + "glass", DECK = S + "deck",
            DARK = S + "deck_dark", GLOWX = S + "deck_lit[axis=x]", GLOWZ = S + "deck_lit[axis=z]", PANEL = S + "panel", SKIRT = S + "skirting",
            TRUSS = S + "truss", GRATE = S + "grate", PRICES = S + "prices", RAIL = S + "railing";
    static final String LANTERN = "minecraft:lantern[hanging=true]", CHAIN = "minecraft:chain[axis=y]";

    static final String MC = "minecraft:";
    /** What a light turns to when they are attacked. */
    static final String ALARM = S + "alarm";
    static final String[] CLOTH = {"orange", "red", "cyan", "lime", "magenta", "light_blue", "yellow", "purple"};
    /** What a stall may sell: two sorts of crate and what lies on top. */
    static final String[][] GOODS = {
            {"honeycomb_block", "melon", "potted_orange_tulip"}, {"red_nether_bricks", "copper_block", "candle[candles=3,lit=true]"}, {"prismarine_bricks", "dark_prismarine", "sea_pickle[pickles=3,waterlogged=false]"},
            {"moss_block", "flowering_azalea_leaves[persistent=true]", "potted_fern"}, {"amethyst_block", "purpur_block", "amethyst_cluster[facing=up]"}, {"packed_ice", "blue_ice", "potted_blue_orchid"},
            {"hay_block[axis=y]", "pumpkin", "cake"}, {"bookshelf", "chiseled_bookshelf", "candle[candles=2,lit=true]"}};

    /** The seven spices by the powder that looks like each, in the order of their list: moonsalt, brinepearl, emberpepper, frostclove, glowmace, skyanise, dustroot. */
    static final String[] SPICE = {"light_gray", "light_blue", "orange", "white", "lime", "yellow", "brown"};

    /** What an empire builds with. */
    record Skin(String hull, String trim, String rib, String panel) {}

    static final Skin PORT = new Skin(HULL, TRIM, RIB, PANEL);

    public final Canvas c;
    public final List<Spot> spots;
    /** The dye of the empire's cloth, or of whoever has taken the place. */
    final String dye;
    final Look look;
    /** What burns white by the leader's window once the last gun is out: a flag that can be seen from a ship. */
    private final List<int[]> white;
    private int flags;

    /**
     * How a station is to be drawn.
     *
     * @param other whose colour it is won by or shared with; unused while it is neither
     * @param out   which of the four guns are knocked out, by their order among the spots
     */
    record Look(String own, String other, HqState state, Set<Integer> out) {
        Look(HqModels.Dress dress) {
            this(dress.colour(), dress.colour(), HqState.BUSY, Set.of());
        }

        /** It gives up when the last of its guns is out: the doors open and the lights by the leader turn white. */
        boolean beaten() {
            return state == HqState.ATTACKED && out.size() >= 4;
        }
    }

    Kit(Look look) {
        c = new Canvas(-108, -76, -96, 108, 92, 96);
        spots = new ArrayList<>();
        this.look = look;
        dye = look.state == HqState.CONQUERED ? look.other : look.own;
        white = new ArrayList<>();
    }

    /** More of the same station. */
    Kit(Kit of) {
        c = of.c;
        spots = of.spots;
        dye = of.dye;
        look = of.look;
        white = of.white;
    }

    /** The station as the rules want it. */
    final HqPlan plan(List<HqPlan.Room> rooms, List<HqPlan.Box> air) {
        dress(rooms);
        CityBuilder.Plan blocks = new CityBuilder.Plan(108);
        c.each(blocks::set);
        List<HqPlan.Spot> named = new ArrayList<>();
        // The two by the leader come first: the rules look for them there.
        for (Spot s : spots.stream().sorted(java.util.Comparator.comparing(s -> !s.id().startsWith("guard/seat"))).toList()) {
            HqPlan.Use use = switch (s.kind()) {
                case "berth" -> HqPlan.Use.BERTH;
                case "waiting" -> HqPlan.Use.WAITING;
                case "leader" -> HqPlan.Use.LEADER;
                case "keeper", "dockmaster" -> HqPlan.Use.KEEPER;
                case "guard" -> HqPlan.Use.GUARD;
                case "courtier", "person" -> HqPlan.Use.PERSON;
                case "envoy" -> HqPlan.Use.ENVOY;
                case "board" -> HqPlan.Use.BOARD;
                case "gun" -> HqPlan.Use.GUN;
                case "embassy" -> HqPlan.Use.EMBASSY;
                case "banner" -> HqPlan.Use.BANNER;
                case "flag" -> HqPlan.Use.FLAG;
                default -> throw new IllegalStateException("no use for " + s.id());
            };
            named.add(new HqPlan.Spot(use, s.x(), s.y(), s.z(), s.yaw()));
        }
        HqPlan made = new HqPlan(HqKind.Form.STATION, blocks, named, rooms, air);
        Field.close(made, blocks);
        return made;
    }

    /** Changes the lights and the painted bands for how things stand. The shapes stay as they are, so everyone still finds their way. */
    private void dress(List<HqPlan.Room> rooms) {
        if (look.state == HqState.BUSY || look.state == HqState.PARTNERED) return;
        HqPlan.Box own = rooms.stream().filter(r -> r.place() == HqPlace.OWN).findFirst().orElseThrow().box();
        Map<int[], String> next = new HashMap<>();
        c.each((x, y, z, b) -> {
            boolean strip = b.startsWith(S + "strip"), lamp = b.equals(LAMP);
            if (look.state == HqState.ATTACKED) {
                if (strip || lamp && (x + y + z & 1) == 0) next.put(new int[]{x, y, z}, ALARM);
            } else if (b.equals(BAND)) next.put(new int[]{x, y, z}, MC + look.other + "_concrete");
            else if (x >= own.x0() - 1 && x <= own.x1() + 1 && y >= own.y0() - 2 && y <= own.y1() + 2 && z >= own.z0() - 1 && z <= own.z1() + 1) {
                String dark = strip || lamp || b.equals(MC + "shroomlight") ? RIB : b.startsWith(S + "deck_lit") ? DARK : b.equals(LANTERN) ? CHAIN : b.contains("lit=true") ? b.replace("lit=true", "lit=false") : null;
                if (dark != null) next.put(new int[]{x, y, z}, dark);
            }
        });
        next.forEach((at, b) -> c.set(at[0], at[1], at[2], b));
        if (look.beaten()) for (int[] at : white) c.set(at[0], at[1], at[2], COOL);
    }

    /** A block by the leader's window that burns white once they give up. */
    void white(int x, int y, int z) {
        white.add(new int[]{c.x(x), y, c.z(z)});
    }

    /** Doors across a way: shut while the station is attacked and still has a gun. Only what is open in the box is closed. */
    void shut(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (look.state != HqState.ATTACKED || look.beaten()) return;
        boolean alongX = x1 - x0 < z1 - z0;
        int mid = alongX ? z0 + z1 : x0 + x1;
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
            String was = c.get(x, y, z);
            if (!was.equals(Canvas.AIR) && !was.endsWith("_carpet")) continue;
            int w = Math.abs(2 * (alongX ? z : x) - mid);
            c.set(x, y, z, y == y0 ? (alongX ? z : x) % 2 == 0 ? MC + "yellow_concrete" : MC + "black_concrete" : w <= 1 ? TRIM : y == y0 + 3 ? ALARM : (y - y0) % 2 == 0 ? RIB : PANEL);
        }
    }

    /** What the next piece of cloth is made of: where two share a place, theirs and the other's by turns. */
    private String cloth() {
        return look.state == HqState.PARTNERED && flags++ % 2 == 1 ? MC + look.other + "_wool" : BAND;
    }

    /** Whether a gun is knocked out. */
    boolean out(String id) {
        return look.state == HqState.ATTACKED && look.out.contains(Integer.parseInt(id.substring(4)) - 1);
    }

    /** What is left where a gun was. */
    void wreck(int x, int y, int z) {
        for (int i = -4; i <= 4; i++) for (int k = -4; k <= 4; k++) for (int j = 0; j <= 3; j++) {
            double r = Math.hypot(i, k);
            if (r > 4.3 - j * 0.6 || Math.floorMod(i * 7 + k * 5 + j * 3, 5) < j) continue;
            c.set(x + i, y + j, z + k, MC + switch (Math.floorMod(i * 3 + k * 7 + j, 4)) { case 0 -> "cracked_polished_blackstone_bricks"; case 1 -> "polished_basalt[axis=y]"; case 2 -> "blackstone"; default -> "coal_block"; });
        }
        for (int s = -1; s <= 1; s += 2) {
            c.set(x + s, y + 3, z, MC + "hay_block[axis=y]");
            c.set(x + s, y + 4, z, MC + "campfire[facing=north,lit=true,signal_fire=true,waterlogged=false]");
        }
    }

    /** Marks the middle of a block. */
    void spot(String id, double x, double y, double z, float yaw) {
        spots.add(new Spot(id, c.x((int) Math.floor(x)) + 0.5, y, c.z((int) Math.floor(z)) + 0.5, yaw));
    }

    /** Whether an angle is on one of {@code n} ribs, each {@code wide} degrees. */
    static boolean rib(double angle, int n, double wide) {
        double step = 360.0 / n, off = (angle + step / 2) % step - step / 2;
        return Math.abs(off) <= wide / 2;
    }

    /** Joins each rail to what stands beside it. In a world, blocks laid one after another only do that by half. */
    void joinRails() {
        List<int[]> rails = new ArrayList<>();
        c.each((x, y, z, b) -> { if (b.equals(RAIL)) rails.add(new int[]{x, y, z}); });
        for (int[] r : rails)
            c.set(r[0], r[1], r[2], RAIL + "[east=" + joins(r[0] + 1, r[1], r[2]) + ",north=" + joins(r[0], r[1], r[2] - 1) + ",south=" + joins(r[0], r[1], r[2] + 1) + ",west=" + joins(r[0] - 1, r[1], r[2]) + "]");
    }

    boolean joins(int x, int y, int z) {
        return c.get(x, y, z).startsWith(S); // other rails, and the whole blocks all the rest are
    }

    /** A gate a ship docks at, and the sleeve that meets its collar. {@code dx} and {@code dz}: which way is out. */
    void berth(String id, int x, int f, int z, int dx, int dz) {
        berth(id, x, f, z, dx, dz, PORT);
    }

    void berth(String id, int x, int f, int z, int dx, int dz, Skin k) {
        for (int d = 0; d <= 7; d++) for (int w = -4; w <= 4; w++) for (int y = -2; y <= 6; y++) {
            int px = x + dx * d + dz * w, pz = z + dz * d + dx * w, aw = Math.abs(w);
            boolean corner = aw == 4 && (y == 6 || y == -2);
            if (corner || d >= 5 && (aw > 3 || y > 5)) continue;
            boolean room = y >= 0 && y <= 4 && aw <= 2, wall = d >= 5;
            if (d >= 6 && !(aw <= 2 && y >= -1 && y <= 4)) { if (d == 7) continue; }
            String b = room ? Canvas.AIR : y == -1 && aw <= 2 ? aw == 2 ? (dx != 0 ? GLOWX : GLOWZ) : DARK
                    : d == 0 || d == 4 ? k.trim() : aw == 4 && y >= 1 && y <= 3 ? d == 2 ? LAMP : k.hull() : y == 6 ? aw <= 1 ? k.trim() : k.hull() : d >= 5 ? k.rib() : aw == 3 ? k.panel() : k.hull();
            if (wall && y >= 0 && y <= 4 && d == 7) b = (w == 0 || w == 1) && y <= 2 ? Canvas.AIR : k.trim(); // the doorway itself, two wide as a ship's is
            c.set(px, y + f, pz, b);
        }
        float yaw = dx > 0 ? 270 : dx < 0 ? 90 : dz > 0 ? 0 : 180;
        // The middle of its sill, on the outer face.
        spots.add(new Spot(id, x + 0.5 + dx * 7.5 + dz * 0.5, f, z + 0.5 + dz * 7.5 + dx * 0.5, yaw));
        // Two clamps that close on the ship.
        for (int s = -1; s <= 1; s += 2) c.line(x + dx * 5 + dz * 5 * s, f + 2, z + dz * 5 + dx * 5 * s, x + dx * 10 + dz * 4 * s, f + 2, z + dz * 10 + dx * 4 * s, 0.75, t -> t > 0.8 ? LAMP : t > 0.65 ? k.trim() : k.rib());
    }

    /** A dark turret on a brass foot; every one is the same, so that who has seen one knows the rest. */
    void gun(String id, int x, int y, int z) {
        c.disc(x, z, 4, 4, y - 1, TRIM);
        c.disc(x, z, 3, 3, y, RIB);
        c.disc(x, z, 3, 3, y + 1, RIB);
        c.disc(x, z, 4, 4, y + 2, TRIM);
        if (out(id)) wreck(x, y, z);
        spot(id, x, y + 2, z, x > 0 ? 270 : x < 0 ? 90 : z > 0 ? 0 : 180);
    }

    void put(int x, int y, int z, String b) {
        c.set(x, y, z, b.contains(":") ? b : MC + b);
    }

    /** A lamp post: a brass foot, a thin stem and a light. */
    void post(int x, int y, int z, int high) {
        put(x, y, z, TRIM);
        for (int j = 1; j < high; j++) put(x, y + j, z, "polished_blackstone_wall[up=true]");
        put(x, y + high, z, LAMP);
    }

    void planter(int x, int y, int z, int dx, int dz, int len) {
        for (int i = 0; i < len; i++) {
            put(x + dx * i, y, z + dz * i, i == 0 || i == len - 1 ? TRIM : "moss_block");
            if (i > 0 && i < len - 1) put(x + dx * i, y + 1, z + dz * i, i % 3 == 1 ? "flowering_azalea" : i % 3 == 2 ? "fern" : "azalea");
        }
    }

    void tree(int x, int y, int z) {
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) put(x + i, y, z + k, i == 0 && k == 0 ? "rooted_dirt" : i == 0 || k == 0 ? "moss_block" : TRIM);
        for (int j = 1; j <= 5; j++) put(x, y + j, z, "stripped_birch_log[axis=y]");
        for (int i = -3; i <= 3; i++) for (int j = 4; j <= 8; j++) for (int k = -3; k <= 3; k++) {
            double r = Math.sqrt(i * i + k * k + (j - 6) * (j - 6) * 2.2);
            if (r <= 3.1) c.add(x + i, y + j, z + k, MC + ((i * 7 + j * 3 + k * 5 & 3) == 0 ? "flowering_azalea_leaves" : "azalea_leaves") + "[persistent=true]");
        }
    }

    void bench(int x, int y, int z, int dx, int dz, int len, String back) {
        for (int i = 0; i < len; i++) put(x + dx * i, y, z + dz * i, "quartz_stairs[facing=" + back + ",half=bottom,shape=straight]");
    }

    /** A stall with its back to a wall: a counter, crates of goods, and a striped awning. {@code dx, dz}: which way it faces. */
    void stall(int x, int y, int z, int dx, int dz, int which) {
        String cloth = CLOTH[Math.floorMod(which, CLOTH.length)];
        String[] g = GOODS[Math.floorMod(which, GOODS.length)];
        int sx = Math.abs(dz), sz = Math.abs(dx);
        String away = dx > 0 ? "west" : dx < 0 ? "east" : dz > 0 ? "north" : "south";
        for (int w = -2; w <= 2; w++) {
            int px = x + sx * w, pz = z + sz * w;
            boolean end = Math.abs(w) == 2;
            put(px + dx * 2, y, pz + dz * 2, end ? "stripped_dark_oak_log[axis=y]" : "barrel[facing=up]");
            if (end) {
                for (int j = 1; j <= 2; j++) put(px + dx * 2, y + j, pz + dz * 2, "dark_oak_fence");
                put(px, y, pz, g[0]);
                put(px, y + 1, pz, w < 0 ? g[1] : g[0]);
            } else {
                put(px + dx * 2, y + 1, pz + dz * 2, w == 0 ? g[2] : w < 0 ? g[1].contains("shelf") ? "candle[candles=4,lit=true]" : "heavy_weighted_pressure_plate" : "lantern");
            }
            for (int d = 0; d <= 2; d++) put(px + dx * d, y + (d == 2 ? 3 : 4), pz + dz * d, (w & 1) == 0 ? cloth + "_wool" : "white_wool");
        }
        put(x + dx, y + 3, z + dz, LANTERN);
        put(x, y, z, "chest[facing=" + (dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north") + "]");
    }

    /** A pile of crates that looks as if somebody stacked it. */
    void crates(int x, int y, int z, int wide, int deep, int high, int seed) {
        for (int i = 0; i < wide; i++) for (int k = 0; k < deep; k++) {
            int h = high - Math.floorMod(i * 31 + k * 17 + seed * 13, 3);
            for (int j = 0; j < h; j++) {
                int r = Math.floorMod((i / 2) * 3 + (j / 2) * 5 + (k / 2) * 4 + seed * 3, 7);
                put(x + i, y + j, z + k, switch (r) {
                    case 0 -> "orange_terracotta";
                    case 1 -> "barrel[facing=up]";
                    case 2 -> "cyan_terracotta";
                    case 3 -> "stripped_spruce_wood[axis=y]";
                    case 4 -> "waxed_cut_copper";
                    case 5 -> "white_terracotta";
                    default -> "yellow_terracotta";
                });
            }
        }
    }

    /** A long flag of the empire's cloth, hung from above, a brass weight at its foot. */
    void flag(int x, int top, int z, int long_, boolean alongX) {
        String cloth = cloth();
        for (int j = 0; j < long_; j++) for (int w = 0; w < 2; w++) put(x + (alongX ? w : 0), top - j, z + (alongX ? 0 : w), j == 0 || j == long_ - 1 ? TRIM : j == 2 ? "white_wool" : cloth);
    }

    void flagpole(int x, int y, int z) {
        String cloth = cloth();
        put(x, y, z, TRIM);
        for (int j = 1; j <= 11; j++) c.set(x, y + j, z, RIB);
        c.set(x, y + 12, z, LAMP);
        for (int j = 4; j <= 10; j++) for (int w = 1; w <= 3; w++) if (j > 4 || w == 2) c.set(x + w, y + j, z, j == 9 ? MC + "white_wool" : cloth);
        spot("banner/dock" + (z < 0 ? 1 : 2), x + 2, y + 7, z, 0);
    }

    /** One lot on the steps: two or three high, of one sort of goods, so that it can be told from across the pit. */
    void lot(int x, int z, int which) {
        int y = 0;
        while (y > -8 && !c.solid(x, y - 1, z)) y--;
        String[] g = GOODS[Math.floorMod(which, GOODS.length)];
        String spice = SPICE[Math.floorMod(which, SPICE.length)] + "_concrete_powder";
        boolean dust = which % 2 == 0;
        for (int i = 0; i <= 1; i++) {
            int h = 1 + Math.floorMod(which + i, 2);
            int px = x + (x > 0 ? -i : i), at = y;
            while (at > -8 && !c.solid(px, at - 1, z)) at--;
            if (at < y) h += y - at;
            for (int j = 0; j < h; j++) put(px, at + j, z, dust ? j == h - 1 ? spice : "barrel[facing=up]" : i == 0 ? g[0] : g[1].contains("[") ? g[0] : g[1]);
            if (i == 0) c.set(px, at + h, z, MC + "lantern");
        }
    }

    void row() {
        int n = 0;
        for (int i = 0; i < 4; i++) for (int s = -1; s <= 1; s += 2) {
            int a = -26 - i * 6, b = a - 5; // the room runs from a to b along z
            String cloth = CLOTH[n % CLOTH.length];
            for (int z = b - 1; z <= a + 1; z++) for (int y = 0; y <= 12; y++) for (int x = 5; x <= 11; x++) {
                if (!c.get(x * s, y, z).equals(Canvas.AIR)) continue;
                boolean front = x == 5, side = z == b - 1 || z == a + 1;
                if (y == 6) c.set(x * s, y, z, front ? TRIM : PANEL);
                else if (y < 6 && (front || side)) c.set(x * s, y, z, y == 0 ? SKIRT : side && front ? RIB : front && y <= 4 && z != a && z != b ? GLASS : PANEL);
            }
            int mid = (a + b) / 2;
            for (int z = mid - 1; z <= mid + 1; z++) for (int y = 0; y <= 4; y++) c.set(5 * s, y, z, y <= 2 && z != mid + 1 ? Canvas.AIR : y == 3 || z == mid + 1 ? TRIM : c.get(5 * s, y, z));
            c.set(5 * s, 4, mid, LAMP);
            // The colours of whoever sits there, over the door and on the floor.
            for (int z = mid - 1; z <= mid; z++) put(5 * s, 5, z, cloth + "_wool");
            for (int z = b + 1; z <= a - 1; z++) for (int x = 6; x <= 9; x++) put(x * s, 0, z, cloth + "_carpet");
            put(8 * s, 0, mid - 1, "dark_oak_slab[type=top]");
            put(8 * s, 0, mid, "dark_oak_slab[type=top]");
            put(8 * s, 1, mid - 1, "lantern");
            put(9 * s, 0, b + 1, n % 2 == 0 ? "bookshelf" : "decorated_pot");
            put(9 * s, 1, b + 1, "potted_azalea_bush");
            put(9 * s, 5, mid, LANTERN);
            spot("envoy/" + (n + 1), 9.0 * s, 0, mid, s > 0 ? 90 : 270);
            n++;
        }
        for (int z = -50; z <= -25; z += 6) {
            c.set(0, 11, z - 2, LAMP);
            c.set(0, 10, z - 2, CHAIN);
            c.set(0, 9, z - 2, LANTERN);
        }
        for (int z = -49; z <= -25; z++) for (int x = -2; x <= 2; x++) c.set(x, -1, z, Math.abs(x) == 2 ? GLOWZ : DARK);
        // The Embassy plot: a clear square under the end window, edged in light, for a town's own.
        for (int x = -4; x <= 4; x++) for (int z = -56; z <= -51; z++) c.set(x, -1, z, Math.abs(x) == 4 || z == -56 || z == -51 ? TRIM : S + "deck_dark");
        for (int s = -1; s <= 1; s += 2) {
            post(6 * s, 0, -52, 3);
            planter(8 * s, 0, -56, 0, 1, 4);
        }
        spot("embassy", 0, 0, -53.5, 0);
        // Who shows a guest to the right door.
        for (int z = -29; z <= -27; z++) c.set(-3, 0, z, z == -28 ? SKIRT : TRIM);
        put(-3, 1, -27, "lantern");
        spot("keeper/row", -4, 0, -28, 270);
    }

    void yard() {
        int cx = 37, cz = -18;
        // A small hull in a cradle, lit from under.
        for (int z = -4; z <= 4; z++) for (int s = -1; s <= 1; s += 2) if (Math.abs(z) == 3) c.box(cx + 2 * s, 0, cz + z, cx + 2 * s, 1, cz + z, TRIM);
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (Math.hypot(x, z) <= 5.4) c.set(cx + x, -1, cz + z, Math.hypot(x, z) > 4.4 ? GLOWX : S + "grate");
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (Math.hypot(x, z) <= 4.4) c.set(cx + x, -2, cz + z, LAMP);
        // The hoist over it.
        for (int x = -8; x <= 8; x++) c.set(cx + x, 7, cz, Math.abs(x) == 8 ? TRIM : RIBX);
        String[] tools = {"smithing_table", "anvil[facing=north]", "blast_furnace[facing=east,lit=true]", "grindstone[face=floor,facing=north]", "stonecutter[facing=east]", "lodestone"};
        for (int i = 0; i < tools.length; i++) {
            double a = Math.toRadians(150 + i * 24);
            put(cx + (int) Math.round(Math.cos(a) * 8), 0, cz + (int) Math.round(Math.sin(a) * 8), tools[i]);
        }
        crates(cx + 5, 0, cz - 7, 2, 2, 3, 4);
        for (int i = 0; i < 4; i++) c.set(cx - 7, 0, cz + 2 + i, i == 0 || i == 3 ? TRIM : SKIRT);
        put(cx - 7, 1, cz + 3, "lantern");
        spot("keeper/yard", cx - 5, 0, cz + 6, 180);
        for (int s = -1; s <= 1; s += 2) c.set(cx + 8 * s, 6, cz, LAMP);
    }

    void guests() {
        int cx = 37, cz = 18;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.hypot(x, z) <= 4.3) put(cx + x, 0, cz + z, Math.hypot(x, z) > 3.2 ? "white_carpet" : dye + "_carpet");
        put(cx, 0, cz, "dark_oak_slab[type=top]");
        put(cx + 1, 0, cz, "dark_oak_slab[type=top]");
        put(cx, 1, cz, "cake");
        bench(cx, 0, cz + 2, 1, 0, 2, "south");
        bench(cx, 0, cz - 2, 1, 0, 2, "north");
        for (int i = 0; i < 4; i++) {
            int bx = cx + new int[]{-6, 6, -3, 3}[i], bz = cz + new int[]{4, 4, 7, 7}[i];
            put(bx, 0, bz, dye + "_bed[facing=south,part=foot]");
            put(bx, 0, bz + 1, dye + "_bed[facing=south,part=head]");
            put(bx + (i % 2 == 0 ? 1 : -1), 0, bz + 1, "barrel[facing=up]");
            put(bx + (i % 2 == 0 ? 1 : -1), 1, bz + 1, "lantern");
        }
        put(cx - 8, 0, cz, "smoker[facing=east,lit=true]");
        put(cx - 8, 0, cz + 1, "barrel[facing=up]");
        put(cx - 8, 1, cz + 1, "potted_fern");
        put(cx + 8, 0, cz, "bookshelf");
        put(cx + 8, 1, cz, "bookshelf");
        for (int y = 9; y <= 12; y++) c.set(cx, y, cz, CHAIN);
        c.set(cx, 8, cz, LAMP);
        c.set(cx, 7, cz, LANTERN);
    }

    // ---- halls --------------------------------------------------------------------------------------------------

    /**
     * A square hall with everything round it: a floor with a lit walk down its longer way, framed walls with windows, and lamps in
     * its ceiling. Given by the room in it.
     */
    void hall(int x0, int y0, int z0, int x1, int y1, int z1, Skin k, boolean windows) {
        boolean alongX = x1 - x0 >= z1 - z0;
        int mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int y = y0 - 3; y <= y1 + 2; y++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            int e = (x < x0 || x > x1 ? 1 : 0) + (z < z0 || z > z1 ? 1 : 0), way = alongX ? Math.abs(z - mz) : Math.abs(x - mx), on = Math.floorMod((alongX ? x : z) * (e == 1 ? 0 : 1) + (e == 1 ? x < x0 || x > x1 ? z : x : 0), 6);
            String b;
            if (y == y0 - 1) b = e > 0 ? k.trim() : way < 2 ? DARK : way == 2 ? alongX ? GLOWX : GLOWZ : DECK;
            else if (y < y0 - 1) b = e == 2 ? k.rib() : y == y0 - 2 && e == 1 ? STRIP : k.hull();
            else if (y > y1) b = e > 0 ? k.trim() : y == y1 + 1 && on == 3 && way % 4 == 0 ? LAMP : k.hull();
            else if (e == 0) b = Canvas.AIR;
            else if (e == 2 || on == 0) b = k.rib();
            else if (y == y0) b = SKIRT;
            else if (y == y1) b = k.trim();
            else b = windows && y >= y0 + 1 && y <= Math.max(y0 + 3, y1 - 2) ? GLASS : y == y0 + 4 && on == 3 ? LAMP : k.panel();
            c.set(x, y, z, b);
        }
    }

    /** A way through whatever is in its box, with a floor, and framed at both ends. */
    void way(int x0, int y0, int z0, int x1, int y1, int z1, boolean alongX, Skin k) {
        for (int x = x0 - (alongX ? 0 : 1); x <= x1 + (alongX ? 0 : 1); x++) for (int y = y0 - 1; y <= y1 + 1; y++) for (int z = z0 - (alongX ? 1 : 0); z <= z1 + (alongX ? 1 : 0); z++) {
            boolean in = x >= x0 && x <= x1 && z >= z0 && z <= z1 && y >= y0 && y <= y1, end = alongX ? x == x0 || x == x1 : z == z0 || z == z1;
            int w = alongX ? Math.abs(2 * z - z0 - z1) : Math.abs(2 * x - x0 - x1);
            c.set(x, y, z, in ? Canvas.AIR : y == y0 - 1 ? w <= 4 ? DARK : DECK : end ? k.trim() : (alongX ? x : z) % 4 == 0 ? LAMP : k.panel());
        }
    }

    /** A long capsule that runs north or south from a hub, with a floor at 0 and a glass end. */
    void capsule(int cx, int from, int end, int s, int half, Skin k, boolean windows) {
        for (int z = from; z <= end; z++) for (int x = -half - 1; x <= half + 1; x++) for (int y = -6; y <= 13; y++) {
            double w = half + 0.4, tip = z > end - 5 ? Math.sqrt(1 - Math.pow((z - end + 5) / 6.5, 2)) : 1;
            double r = (y < 0 ? Math.hypot(x / w, (y + 1) / 5.0) : y < 5 ? Math.abs(x) / w : Math.hypot(x / w, (y - 5) / 7.4)) / tip, in = y < 0 ? 2 : (y < 5 ? Math.abs(x) / (w - 1) : Math.hypot(x / (w - 1), (y - 5) / 6.4)) / tip;
            if (r > 1) continue;
            boolean rib = z % 6 == 3, cap = z >= end - 1;
            c.set(cx + x, y, z * s, y == -1 ? DECK : y >= 0 && in <= 1 && !cap ? Canvas.AIR : cap && y >= 1 && r < 0.8 ? x == 0 ? k.rib() : GLASS : rib ? k.rib() : y == -4 ? S + "strip_cool[upright=false]" : y == 5 ? k.trim()
                    : y >= 1 && y <= 3 && z % 6 != 2 && z % 6 != 4 && windows ? GLASS : y >= 9 && y <= 10 && Math.abs(x) > 2 ? GLASS : k.hull());
        }
    }

    /** One of a crowd, on the floor of wherever that is. */
    void person(double x, double y, double z, float yaw) {
        long n = spots.stream().filter(s -> s.kind().equals("person")).count();
        spot("person/" + (n + 1), x, y, z, yaw);
    }

    /** A round desk with someone behind it, open to one side, and the board of berths over it. */
    void desk(String id, int x, int y, int z, float yaw, Skin k) {
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            double r = Math.hypot(i, j);
            if (r < 1.9 || r > 2.5) continue;
            c.set(x + i, y, z + j, (i + j) % 2 == 0 ? k.trim() : SKIRT);
        }
        double a = Math.toRadians(yaw);
        int bx = x + (int) Math.round(Math.sin(a) * 2), bz = z - (int) Math.round(Math.cos(a) * 2);
        for (int w = -1; w <= 1; w++) c.set(bx + (int) Math.round(Math.cos(a) * w), y, bz + (int) Math.round(Math.sin(a) * w), Canvas.AIR);
        put(x + (int) Math.round(Math.cos(a) * 2), y + 1, z + (int) Math.round(Math.sin(a) * 2), "lantern");
        spot(id, x, y, z, yaw);
    }
}
