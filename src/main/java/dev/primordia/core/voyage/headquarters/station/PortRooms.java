package dev.primordia.core.voyage.headquarters.station;

import static dev.primordia.core.voyage.headquarters.station.PortStation.*;

/** What stands in the Port's rooms: stalls and goods, desks, benches, green things and lamps, and the marks for who stands where. */
final class PortRooms {
    private static final String MC = "minecraft:";
    private static final String[] CLOTH = {"orange", "red", "cyan", "lime", "magenta", "light_blue", "yellow", "purple"};
    /** What a stall may sell: two sorts of crate and what lies on top. */
    private static final String[][] GOODS = {
            {"honeycomb_block", "melon", "potted_orange_tulip"}, {"red_nether_bricks", "copper_block", "candle[candles=3,lit=true]"}, {"prismarine_bricks", "dark_prismarine", "sea_pickle[pickles=3,waterlogged=false]"},
            {"moss_block", "flowering_azalea_leaves[persistent=true]", "potted_fern"}, {"amethyst_block", "purpur_block", "amethyst_cluster[facing=up]"}, {"packed_ice", "blue_ice", "potted_blue_orchid"},
            {"hay_block[axis=y]", "pumpkin", "cake"}, {"bookshelf", "chiseled_bookshelf", "candle[candles=2,lit=true]"}};

    /** The seven spices by the powder that looks like each, in the order of their list: moonsalt, brinepearl, emberpepper, frostclove, glowmace, skyanise, dustroot. */
    private static final String[] SPICE = {"light_gray", "light_blue", "orange", "white", "lime", "yellow", "brown"};

    private final PortStation p;
    private final Canvas c;

    PortRooms(PortStation p) {
        this.p = p;
        this.c = p.c;
    }

    void furnish() {
        hub();
        pit();
        way();
        exchange();
        row();
        yard();
        guests();
        seat();
        arrivals();
        freight();
        people();
    }

    /** Whoever lives and works here, where they like to stand. */
    private void people() {
        double[][] at = {{52, 0, -2, 90}, {58, 0, 22, 200}, {74, 0, -6, 90}, {72, 0, 4, 300}, {31, 0, 1, 90}, {33, 0, 2, 270}, {19, 0, 10, 130}, {-6, 0, 19, 0}, {5, 0, 31, 270}, {-5, 0, 36, 90}, {5, 0, 42, 270}, {2, 0, 49, 0},
                {1, 0, -29, 200}, {-2, 0, -41, 20}, {-3, -4, 11.5, 170}, {2, -5, 10.5, 180}, {4, -3, 12.2, 200}, {0, -3, 12.8, 180}, {-1, -5, 10.5, 175}, {5, -7, 7, 120}, {-2, 0, 3, 0}, {3, 0, -3, 180}, {-5, -7, -7, 20}, {12, 9, -17, 0}, {-62, LOW, 3, 90}};
        for (int i = 0; i < at.length; i++) {
            double y = at[i][1];
            // Down in the pit, on whatever step is there.
            int x = (int) Math.floor(at[i][0]), z = (int) Math.floor(at[i][2]);
            if (y < 0 && y > -8) for (y = -1; !c.solid(x, (int) y - 1, z); ) y--;
            p.spot("person/" + (i + 1), at[i][0], y, at[i][2], (float) at[i][3]);
        }
    }

    private void put(int x, int y, int z, String b) {
        c.set(x, y, z, b.contains(":") ? b : MC + b);
    }

    // ---- small things -----------------------------------------------------------------------------------------

    /** A lamp post: a brass foot, a thin stem and a light. */
    private void post(int x, int y, int z, int high) {
        put(x, y, z, TRIM);
        for (int j = 1; j < high; j++) put(x, y + j, z, "polished_blackstone_wall[up=true]");
        put(x, y + high, z, LAMP);
    }

    private void planter(int x, int y, int z, int dx, int dz, int len) {
        for (int i = 0; i < len; i++) {
            put(x + dx * i, y, z + dz * i, i == 0 || i == len - 1 ? TRIM : "moss_block");
            if (i > 0 && i < len - 1) put(x + dx * i, y + 1, z + dz * i, i % 3 == 1 ? "flowering_azalea" : i % 3 == 2 ? "fern" : "azalea");
        }
    }

    private void tree(int x, int y, int z) {
        for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) put(x + i, y, z + k, i == 0 && k == 0 ? "rooted_dirt" : i == 0 || k == 0 ? "moss_block" : TRIM);
        for (int j = 1; j <= 5; j++) put(x, y + j, z, "stripped_birch_log[axis=y]");
        for (int i = -3; i <= 3; i++) for (int j = 4; j <= 8; j++) for (int k = -3; k <= 3; k++) {
            double r = Math.sqrt(i * i + k * k + (j - 6) * (j - 6) * 2.2);
            if (r <= 3.1) c.add(x + i, y + j, z + k, MC + ((i * 7 + j * 3 + k * 5 & 3) == 0 ? "flowering_azalea_leaves" : "azalea_leaves") + "[persistent=true]");
        }
    }

    private void bench(int x, int y, int z, int dx, int dz, int len, String back) {
        for (int i = 0; i < len; i++) put(x + dx * i, y, z + dz * i, "quartz_stairs[facing=" + back + ",half=bottom,shape=straight]");
    }

    /** A stall with its back to a wall: a counter, crates of goods, and a striped awning. {@code dx, dz}: which way it faces. */
    private void stall(int x, int y, int z, int dx, int dz, int which) {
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
    private void crates(int x, int y, int z, int wide, int deep, int high, int seed) {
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
    private void flag(int x, int top, int z, int long_, boolean alongX) {
        for (int j = 0; j < long_; j++) for (int w = 0; w < 2; w++) put(x + (alongX ? w : 0), top - j, z + (alongX ? 0 : w), j == 0 || j == long_ - 1 ? TRIM : j == 2 ? "white_wool" : BAND);
    }

    // ---- the hub ----------------------------------------------------------------------------------------------

    private void hub() {
        // A gallery half way up the drum, over the north and the south side, on brackets.
        for (int x = -23; x <= 23; x++) for (int z = -23; z <= 23; z++) {
            double r = Math.hypot(x, z);
            if (r > 22.4 || r < 17.6 || Math.abs(z) < 13) continue;
            c.set(x, 8, z, r < 18.6 ? TRIM : DECK);
            if (r < 18.6 && Math.abs(x) > 1) c.set(x, 9, z, RAIL);
            if (Math.floorMod((int) Math.round(Canvas.angle(x, z) / 7.5), 3) == 0 && r > 21.4) c.set(x, 7, z, LAMP);
        }
        for (int s = -1; s <= 1; s += 2) {
            for (int x = -23; x <= 23; x++) for (int z = 12; z <= 13; z++) {
                double r = Math.hypot(x, z);
                if (r >= 17.6 && r <= 22.4) c.set(x, 9, 13 * s, RAIL);
            }
            // Its stair: a flight with nothing under it.
            for (int i = 0; i < 9; i++) for (int w = 17; w <= 18; w++) {
                put(9 - i, i, w * s, "quartz_stairs[facing=west,half=bottom,shape=straight]");
                put(9 - i, i - 1, w * s, i > 0 ? "quartz_stairs[facing=east,half=top,shape=straight]" : "minecraft:air");
                if (i == 0) c.set(9, -1, w * s, DARK);
            }
            // Little shops along the gallery.
            for (int x = -15; x <= 15; x += 6) if (Math.abs(x) > 4) {
                int z = (int) Math.round(Math.sqrt(21.6 * 21.6 - x * x)) * s;
                put(x, 9, z, "barrel[facing=up]");
                put(x, 10, z, "lantern");
                put(x + 1, 9, z, x > 0 ? "cartography_table" : "loom[facing=north]");
            }
            // Benches and green under it.
            for (int e = -1; e <= 1; e += 2) {
                planter(11 * e, 0, 19 * s, e, 0, 3);
                bench(15 * e, 0, 15 * s, e, 0, 2, s > 0 ? "south" : "north");
            }
        }
        // Lamps on the ribs of the drum, high and low.
        for (int i = 0; i < 32; i++) {
            double a = Math.toRadians(i * 11.25);
            for (int y : new int[]{4, 13}) {
                int x = (int) Math.round(Math.cos(a) * 21.9), z = (int) Math.round(Math.sin(a) * 21.9);
                if (i % 2 == 0 && !(Math.abs(z) < 12 && x < 0) && Math.abs(z) > 5 && Math.abs(x) > 5) c.set(x, y, z, LAMP);
            }
        }
        // The crown of light, hung in the dome.
        for (int i = 0; i < 72; i++) {
            double a = Math.toRadians(i * 5);
            int x = (int) Math.round(Math.cos(a) * 11), z = (int) Math.round(Math.sin(a) * 11);
            c.set(x, 19, z, i % 6 == 0 ? TRIM : LAMP);
            c.set(x, 20, z, TRIM);
            if (i % 12 == 0) for (int y = 21; y <= 30; y++) c.add(x, y, z, CHAIN);
        }
        // The price column: it comes down through the pillar and hangs over the floor, read from everywhere.
        for (int y = 14; y <= 52; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            c.set(x, y, z, y % 8 == 6 ? TRIM : PRICES);
        // The board: four faces, thirteen wide, with the lots of the day. Nothing else on the station is as big or as bright.
        for (int y = 9; y <= 18; y++) for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            int m = Math.max(Math.abs(x), Math.abs(z));
            boolean corner = Math.abs(x) >= 6 && Math.abs(z) >= 6, edge = y == 9 || y == 18;
            if (m == 7 && !corner) c.set(x, y, z, edge ? TRIM : PRICES);
            else if (m == 6 && corner) c.set(x, y, z, edge ? TRIM : LAMP);
            else if (m < 7 && y == 18) c.set(x, y, z, m == 4 ? STRIP : RIB);
            else if (m < 7 && y == 10) c.set(x, y, z, m == 5 || m == 2 ? LAMP : TRUSS);
        }
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) flag(13 * e, 18, 14 * s, 7, true);
    }

    private void pit() {
        // Four stairs down between the rings of steps.
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) for (int d = 0; d < 7; d++) for (int w = -1; w <= 1; w++) {
            double a = Math.PI / 4, r = 15.6 - d;
            int x = (int) Math.round((Math.cos(a) * r - w * 0.7) * e), z = (int) Math.round((Math.sin(a) * r + w * 0.7) * s);
            c.set(x, -2 - d, z, S + "deck_lit[axis=x]");
        }
        // Lights in the risers.
        for (int i = 0; i < 48; i++) {
            double a = Math.toRadians(i * 7.5);
            int x = (int) Math.round(Math.cos(a) * 12.9), z = (int) Math.round(Math.sin(a) * 12.9);
            if (i % 2 == 0 && c.solid(x, -5, z)) c.set(x, -5, z, LAMP);
        }
        // The caller's stand, clear of the bridge: two steps up, a desk with a bell, and the lot now on sale in front of it.
        c.box(-2, -7, 5, 2, -7, 7, TRIM);
        for (int x = -2; x <= 2; x++) put(x, -7, 4, "quartz_stairs[facing=south,half=bottom,shape=straight]");
        for (int x = -2; x <= 2; x++) put(x, -6, 7, Math.abs(x) == 2 ? TRIM : SKIRT);
        put(0, -5, 7, "bell[attachment=floor,facing=south]");
        for (int s = -1; s <= 1; s += 2) put(2 * s, -5, 7, "lantern");
        p.spot("keeper/floor", 0, -6, 5.5, 0);
        // The great scale every lot goes over, under the bridge.
        c.disc(0, -1, 3, 3, -8, GRATE);
        for (int s = -1; s <= 1; s += 2) c.box(4 * s, -7, -1, 4 * s, -5, -1, RIB);
        for (int x = -4; x <= 4; x++) c.set(x, -4, -1, TRIM);
        c.box(0, -7, -1, 0, -7, -1, MC + "gold_block");
        // Lots, stacked on the steps on both sides of the bridge, each on a lit plinth with its sort on top.
        int n = 0;
        for (int s = -1; s <= 1; s += 2) for (int deg : new int[]{-29, -14, 0, 14, 29}) for (int d = 0; d < 6; d += 2) {
            if (s > 0 && Math.abs(deg) < 20 || d == 4 && Math.abs(deg) == 14) continue; // the bidders stand there
            double a = Math.toRadians(90 + deg), r = 14.9 - d;
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r) * s;
            lot(x, z, n++);
        }
        for (int e = -1; e <= 1; e += 2) {
            crates(6 * e - (e < 0 ? 1 : 0), -7, -6, 2, 2, 4, n++);
            put(7 * e, -7, 2, "barrel[facing=up]");
            put(7 * e, -6, 2, "lantern");
        }
    }

    /** One lot on the steps: two or three high, of one sort of goods, so that it can be told from across the pit. */
    private void lot(int x, int z, int which) {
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

    private void way() {
        for (int x = 28; x <= 48; x += 5) {
            c.set(x, 8, 0, LAMP);
            for (int s = -1; s <= 1; s += 2) c.set(x, 3, 5 * s, LAMP);
        }
        for (int s = -1; s <= 1; s += 2) {
            planter(28, 0, 4 * s, 1, 0, 4);
            planter(43, 0, 4 * s, 1, 0, 5);
        }
    }

    // ---- the Exchange -----------------------------------------------------------------------------------------

    private void exchange() {
        for (int z = 26; z <= 56; z += 6) {
            c.set(0, 11, z, LAMP);
            c.set(0, 10, z, CHAIN);
            c.set(0, 9, z, LANTERN);
        }
        for (int z = 27; z <= 54; z++) for (int x = -1; x <= 1; x++) c.set(x, -1, z, x == 0 ? DARK : GLOWZ);
        // West: seven bins, one for each spice, heaped to the back wall. A brass post and a lamp between each two.
        for (int i = 0; i <= 7; i++) {
            int z = 28 + 3 * i;
            c.box(-9, 0, z, -8, 3, z, PANEL);
            c.box(-7, 0, z, -7, 3, z, TRIM);
            c.set(-7, 4, z, LAMP);
            if (i == 7) break;
            String heap = SPICE[i] + "_concrete_powder";
            for (int w = 1; w <= 2; w++) {
                put(-9, 0, z + w, heap);
                put(-9, 1, z + w, heap);
                if (w == 1 + i % 2) put(-9, 2, z + w, heap);
                put(-8, 0, z + w, heap);
                if (w == 2 - i % 2) put(-8, 1, z + w, heap);
                c.set(-7, 0, z + w, SKIRT);
                c.set(-7, 4, z + w, TRIM);
            }
        }
        // The one long counter before them, with the scales on it, under one long cloth.
        for (int z = 29; z <= 48; z++) {
            c.set(-4, 0, z, z == 29 || z == 48 || (z - 29) % 6 == 0 ? TRIM : SKIRT);
            c.set(-4, 5, z, (z - 29) % 4 < 2 ? BAND : MC + "white_wool");
            if ((z - 29) % 6 == 3) put(-4, 1, z, "heavy_weighted_pressure_plate");
            if ((z - 29) % 6 == 0) put(-4, 1, z, "lantern");
        }
        for (int z : new int[]{29, 48}) c.box(-4, 1, z, -4, 4, z, RIB);
        put(-4, 1, 38, "gold_block");
        p.spot("keeper/exchange", -5.5, 0, 38, 270);
        // East: windows, and somewhere to sit and think about a price.
        for (int z = 30; z <= 48; z += 9) {
            planter(9, 0, z - 2, 0, 1, 4);
            bench(8, 0, z + 3, 0, 1, 3, "east");
        }
        // The end: what is waiting to be fetched, under a small board.
        for (int x = -3; x <= 3; x++) for (int y = 6; y <= 8; y++) c.set(x, y, 56, PRICES);
        crates(-8, 0, 53, 3, 3, 4, 1);
        crates(6, 0, 53, 3, 3, 3, 2);
    }

    // ---- Envoys' Row ------------------------------------------------------------------------------------------

    private void row() {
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
            p.spot("envoy/" + (n + 1), 9.0 * s, 0, mid, s > 0 ? 90 : 270);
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
        p.spot("embassy", 0, 0, -53.5, 0);
        // Who shows a guest to the right door.
        for (int z = -29; z <= -27; z++) c.set(-3, 0, z, z == -28 ? SKIRT : TRIM);
        put(-3, 1, -27, "lantern");
        p.spot("keeper/row", -4, 0, -28, 270);
    }

    // ---- the pods ---------------------------------------------------------------------------------------------

    private void yard() {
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
        p.spot("keeper/yard", cx - 5, 0, cz + 6, 180);
        for (int s = -1; s <= 1; s += 2) c.set(cx + 8 * s, 6, cz, LAMP);
    }

    private void guests() {
        int cx = 37, cz = 18;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) if (Math.hypot(x, z) <= 4.3) put(cx + x, 0, cz + z, Math.hypot(x, z) > 3.2 ? "white_carpet" : p.dye + "_carpet");
        put(cx, 0, cz, "dark_oak_slab[type=top]");
        put(cx + 1, 0, cz, "dark_oak_slab[type=top]");
        put(cx, 1, cz, "cake");
        bench(cx, 0, cz + 2, 1, 0, 2, "south");
        bench(cx, 0, cz - 2, 1, 0, 2, "north");
        for (int i = 0; i < 4; i++) {
            int bx = cx + new int[]{-6, 6, -3, 3}[i], bz = cz + new int[]{4, 4, 7, 7}[i];
            put(bx, 0, bz, p.dye + "_bed[facing=south,part=foot]");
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

    // ---- the Seat ---------------------------------------------------------------------------------------------

    private void seat() {
        int f = 4;
        // The runner, and the dais it leads to.
        for (int x = -39; x <= -21; x++) for (int z = -2; z <= 2; z++) put(x, f, z, Math.abs(z) == 2 ? "white_carpet" : p.dye + "_carpet");
        for (int i = 0; i < 2; i++) for (int x = -48; x <= -39 - i; x++) for (int z = -8 + i; z <= 8 - i; z++) {
            boolean front = x == -39 - i;
            put(x, f + i, z, front ? "quartz_stairs[facing=west,half=bottom,shape=straight]" : Math.abs(z) == 8 - i ? TRIM : DECK);
        }
        int d = f + 2;
        // The leader's chair, with the desk where every account is closed.
        for (int z = -3; z <= 3; z++) if (Math.abs(z) > 1) {
            put(-42, d, z, SKIRT);
            put(-42, d + 1, z, Math.abs(z) == 3 ? "lantern" : z == 2 ? "gold_block" : "heavy_weighted_pressure_plate");
        }
        c.box(-45, d, -1, -45, d + 3, 1, TRIM);
        c.box(-45, d + 1, 0, -45, d + 4, 0, BAND);
        put(-44, d, 0, "quartz_stairs[facing=west,half=bottom,shape=straight]");
        p.spot("leader", -43.0, d, 0, 270);
        // The great balance behind it, black against the window.
        for (int y = d; y <= 20; y++) c.set(-47, y, 0, y == d || y == 20 ? TRIM : MC + "gold_block");
        for (int z = -7; z <= 7; z++) c.set(-47, 18 + (z > 3 ? 1 : z < -3 ? -1 : 0), z, MC + "gold_block");
        for (int s = -1; s <= 1; s += 2) {
            int top = 18 + s;
            for (int y = top - 5; y < top; y++) c.set(-47, y, 7 * s, CHAIN);
            for (int z = -2; z <= 2; z++) for (int x = -1; x <= 0; x++) c.set(-47 - x, top - 6, 7 * s + z, Math.abs(z) == 2 ? TRIM : MC + "gold_block");
            c.set(-47, top - 5, 7 * s, s > 0 ? LAMP : MC + "amethyst_block");
        }
        // Columns down both sides, each with a light, and the empire's cloth between them.
        for (int x = -44; x <= -28; x += 6) for (int s = -1; s <= 1; s += 2) {
            c.box(x, f, 10 * s, x, 15, 10 * s, RIB);
            c.box(x, f, 10 * s, x, f, 10 * s, TRIM);
            c.set(x, 9, 10 * s, LAMP);
            c.set(x, 15, 10 * s, TRIM);
            c.set(x, 16, 10 * s, LAMP);
            if (x > -44) flag(x - 3, 17, 9 * s, 6, true);
            c.set(x, 22, 4 * s, LAMP);
        }
        for (int x = -44; x <= -28; x += 4) for (int s = -1; s <= 1; s += 2) c.set(x, 23, 2 * s, LAMP);
        // The board, north: what is out, where to, how it goes. The books, south.
        for (int x = -36; x <= -30; x++) for (int y = f + 1; y <= f + 5; y++) {
            boolean e = x == -36 || x == -30 || y == f + 1 || y == f + 5;
            c.set(x, y, -12, e ? TRIM : PRICES);
            put(x, y, 12, x == -36 || x == -30 ? TRIM : "bookshelf");
        }
        p.spot("board", -33, f, -10.5, 180);
        for (int s = -1; s <= 1; s += 2) {
            p.spot("guard/seat" + (s < 0 ? 1 : 2), -36.5, f, 4 * s, 270);
            p.spot("courtier/" + (s < 0 ? 1 : 2), -34, f, 5 * s, 270);
            p.spot("banner/seat" + (s < 0 ? 1 : 2), -46, 16, 6 * s, 270);
        }
        // What the house has weighed and kept.
        put(-46, d, 4, "gold_block");
        put(-46, d, 5, "chest[facing=east]");
        put(-46, d, -4, "gold_block");
        put(-46, d + 1, -4, "gold_block");
        put(-46, d, -5, "amethyst_block");
    }

    // ---- the docks --------------------------------------------------------------------------------------------

    private void arrivals() {
        int cx = DOCK;
        // The dock master's round desk, under a sign that lists the berths.
        for (int i = 0; i < 28; i++) {
            double a = Math.toRadians(i * 360.0 / 28);
            int x = (int) Math.round(Math.cos(a) * 2.6), z = (int) Math.round(Math.sin(a) * 2.6);
            if (x > -2) c.set(cx - 9 + x, 0, z + 11, i % 3 == 0 ? TRIM : SKIRT);
        }
        c.box(cx - 9, 0, 11, cx - 9, 3, 11, RIB);
        for (int z = 9; z <= 13; z++) for (int y = 4; y <= 6; y++) for (int x = -1; x <= 0; x++) c.set(cx - 9 + x, y, z, z == 9 || z == 13 ? TRIM : PRICES);
        c.box(cx - 10, 7, 9, cx - 9, 7, 13, BAND);
        p.spot("dockmaster", cx - 8, 0, 11, 270);
        for (int s = -1; s <= 1; s += 2) {
            tree(cx - 6, 0, 22 * s);
            tree(cx + 7, 0, 9 * s);
            planter(cx + 5, 0, 28 * s, 1, 0, 5);
            planter(cx - 12, 0, 6 * s - (s < 0 ? 4 : 0) + (s > 0 ? 9 : -9), 0, 1, 5);
            bench(cx + 4, 0, 13 * s, 1, 0, 4, s > 0 ? "south" : "north");
            bench(cx - 4, 0, 26 * s, 1, 0, 3, s > 0 ? "south" : "north");
            crates(cx + 9, 0, 13 * s - 1, 3, 2, 3, 2 + s);
            crates(cx - 10, 0, 31 * s - 1, 3, 3, 3, 5 + s);
            for (int z = 6; z <= 34; z += 14) {
                post(cx + 4, 0, z * s, 4);
                post(cx - 4, 0, z * s, 4);
            }
            flagpole(cx - 13, 0, 9 * s);
            p.spot("guard/dock" + (s < 0 ? 1 : 2), cx - 12.5, 0, 4.5 * s, 270);
        }
        // Two carts for whoever steps off a ship hungry.
        stall(cx + 13, 0, -4, -1, 0, 0);
        stall(cx + 13, 0, 5, -1, 0, 6);
    }

    private void flagpole(int x, int y, int z) {
        put(x, y, z, TRIM);
        for (int j = 1; j <= 11; j++) c.set(x, y + j, z, RIB);
        c.set(x, y + 12, z, LAMP);
        for (int j = 4; j <= 10; j++) for (int w = 1; w <= 3; w++) if (j > 4 || w == 2) c.set(x + w, y + j, z, j == 9 ? MC + "white_wool" : BAND);
        p.spot("banner/dock" + (z < 0 ? 1 : 2), x + 2, y + 7, z, 0);
    }

    /** The empire's own dock: goods in stacks under two gantries, a road between them. */
    private void freight() {
        int cx = -DOCK, f = LOW;
        for (int s = -1; s <= 1; s += 2) {
            for (int e = -1; e <= 1; e++) if (e != 0) {
                crates(cx + 7 * e - 2, f, 9 * s - 2, 5, 5, 5, 3 * e + s);
                crates(cx + 7 * e - 2, f, 27 * s - 2, 4, 5, 4, 5 * e + s);
            }
            // A gantry: two legs, a bridge, a hook with a crate on it.
            int z = 17 * s;
            for (int e = -1; e <= 1; e += 2) {
                c.box(cx + 11 * e, f, z, cx + 11 * e, f + 10, z, RIB);
                c.set(cx + 11 * e, f, z, TRIM);
                c.set(cx + 11 * e, f + 5, z, LAMP);
                c.line(cx + 11 * e, f + 7, z, cx + 8 * e, f + 10, z, 0.5, t -> TRIM);
            }
            for (int x = -12; x <= 12; x++) for (int w = -1; w <= 1; w++) c.set(cx + x, f + 11, z + w, Math.abs(x) == 12 ? TRIM : w == 0 ? TRUSS : HULL);
            for (int y = f + 7; y <= f + 10; y++) c.set(cx + 3 * s, y, z, CHAIN);
            c.box(cx + 3 * s - 1, f + 5, z - 1, cx + 3 * s + 1, f + 6, z + 1, MC + "orange_terracotta");
            for (int x = -8; x <= 8; x += 8) c.set(cx + x, f + 10, z, LAMP);
            for (int e = -1; e <= 1; e += 2) post(cx + 4 * e, f, 34 * s, 4);
        }
        p.spot("guard/freight", cx + 12, f, 4, 90);
    }
}
