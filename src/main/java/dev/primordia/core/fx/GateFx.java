package dev.primordia.core.fx;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityFront.Kind;
import dev.primordia.core.civ.rival.RivalShow;

/**
 * Draws what stands before a city's gate: what tells one kind of rival from another ({@link dev.primordia.core.civ.rival.CityFront}), the
 * banner and token that warn of a rival's move, and the banner that is left when it was beaten back. Cut from the game's own blocks, and only
 * drawn, so nobody can take any of it and nothing is left behind. Lights are the caller's: {@link #flames} and {@link #lamps} say where.
 */
public final class GateFx {
    /** The height one stands at a place of the gate's, over the gate's own ground, or NaN where nothing can stand. */
    public interface Tops {
        double at(double x, double z);
    }

    private static final String POLE = "block/dark_oak_planks", OAK = "block/oak_planks", LOG = "block/stripped_oak_log", BARREL = "block/barrel_side", COBBLE = "block/cobblestone", BRICKS = "block/stone_bricks",
            GOLD = "block/gold_block", IRON = "block/iron_block", PAPER = "block/white_wool", ROPE = "block/brown_wool", MOSS = "block/moss_block", RED = "block/red_wool", LEATHER = "block/brown_terracotta",
            HIDE = "block/white_terracotta", LIGHT = "block/ochre_froglight_side", EMBER = "block/magma";
    private static final String[] GOODS = {"block/orange_wool", "block/red_wool", "block/purple_wool", "block/yellow_wool", "block/lime_wool"};

    private final FxPen pen;
    private final double ox, oy, oz, sin, cos, turn;
    private final Tops tops;
    private final double t;

    /**
     * @param x    the gate's middle on its ground, less the view's place
     * @param outX the way out of it, one of the four
     * @param t    seconds, for what moves
     */
    public GateFx(FxPen pen, double x, double y, double z, int outX, int outZ, Tops tops, double t) {
        this.pen = pen;
        ox = x;
        oy = y;
        oz = z;
        sin = outX;
        cos = outZ;
        turn = Math.atan2(outX, outZ);
        this.tops = tops;
        this.t = t;
    }

    // ---- shapes, in the gate's places -----------------------------------------------------------------------------------------

    private void box(String block, double x, double y, double z, double w, double h, double d, double yaw, int cut) { box(block, x, y, z, w, h, d, yaw, 0, cut, 1, false); }

    private void box(String block, double x, double y, double z, double w, double h, double d, double yaw, double pitch, int cut, double tone, boolean bright) {
        pen.box(block, ox + x * cos + z * sin, oy + y, oz - x * sin + z * cos, w, h, d, yaw + turn, pitch, cut, tone, bright);
    }

    /** A straight piece from one place to another, in lengths of a block so that its grain isn't stretched. */
    private void beam(String block, double[] a, double[] b, double thick, int cut) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], far = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (far < 0.01) return;
        int n = Math.max(1, (int) Math.ceil(far));
        double yaw = Math.atan2(dx, dz), pitch = -Math.asin(dy / far);
        for (int i = 0; i < n; i++) {
            double u = (i + 0.5) / n;
            box(block, a[0] + dx * u, a[1] + dy * u, a[2] + dz * u, thick, thick, far / n * 1.002, yaw, pitch, cut + i, 1, false);
        }
    }

    private static double[] at(double... p) { return p; }

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private static String wool(String colour) { return "block/" + colour + "_wool"; }

    /** The ground there, or NaN where it lies too far from the gate's to look right. */
    private double top(double x, double z) {
        double y = tops.at(x, z);
        return Math.abs(y) <= 3 ? y : Double.NaN;
    }

    // ---- pieces ------------------------------------------------------------------------------------------------------------------

    private void brazier(double x, double z) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        box(COBBLE, x, y + 0.4, z, 0.8, 0.8, 0.8, 0, 1);
        box(EMBER, x, y + 0.84, z, 0.6, 0.1, 0.6, 0, 0, 2, 1, true);
        beam(LOG, at(x - 0.3, y + 0.92, z - 0.2), at(x + 0.3, y + 1.05, z + 0.2), 0.14, 3);
        beam(LOG, at(x + 0.3, y + 0.92, z - 0.2), at(x - 0.3, y + 1.1, z + 0.15), 0.14, 5);
    }

    private void spear(double x, double z, double high, double lean) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        beam(OAK, at(x, y, z), at(x + lean, y + high, z), 0.1, 2);
        box(IRON, x + lean * 1.06, y + high + 0.2, z, 0.16, 0.42, 0.07, 0, 1);
    }

    private void drum(double x, double z, int nth) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        double beat = Math.pow(Math.max(0, Math.sin(t * Math.PI + nth * Math.PI / 2)), 24);
        box(BARREL, x, y + 0.5, z, 1, 1, 1, 0.3 * nth, nth);
        box(HIDE, x, y + 1.03 - 0.03 * beat, z, 1.08, 0.08, 1.08, 0.3 * nth, 1);
    }

    /** A flag on its pole, with a pale stripe, blown to the right. */
    private void flag(double x, double y, double z, double high, double wide, double deep, String cloth, int seed) {
        for (int i = 0; i < high; i++) box(POLE, x, y + Math.min(i + 0.5, high - 0.5), z, 0.17, 1, 0.17, 0, i);
        box(GOLD, x, y + high + 0.1, z, 0.26, 0.26, 0.26, 0.78, 3);
        int n = 9;
        for (int i = 0; i < n; i++) {
            double w = wide / n, u = (i + 0.5) / n, wave = 0.3 * u * Math.sin(t * 4 - i * 0.75 + seed);
            box(i / 3 == 1 ? PAPER : cloth, x + 0.09 + (i + 0.5) * w, y + high - deep / 2 - 0.1 - 0.12 * u, z + wave, w * 1.04, deep, 0.07, -0.3 * Math.cos(t * 4 - i * 0.75 + seed) * u, i);
        }
    }

    private void flagAt(double x, double z, double high, double wide, double deep, String cloth, int seed) {
        double y = top(x, z);
        if (!Double.isNaN(y)) flag(x, y, z, high, wide, deep, cloth, seed);
    }

    private void bell(double x, double y, double z, double s, int seed) {
        double sway = 0.05 * Math.sin(t * 2 + seed);
        box(POLE, x, y + s * 0.62, z, s * 0.2, s * 0.24, s * 0.2, 0, 1);
        box(GOLD, x + sway * 0.4, y, z, s, s, s, 0, 0, 1, 0.92, false);
        box(GOLD, x + sway, y - s * 0.55, z, s * 1.36, s * 0.2, s * 1.36, 0, 0, 2, 0.8, false);
        box(POLE, x + sway * 1.6, y - s * 0.74, z, s * 0.25, s * 0.25, s * 0.25, 0, 3);
    }

    /** A string with small cloths on it, that sags and stirs. */
    private void streamer(double[] a, double[] b, int n, String... cloths) {
        double[] was = a;
        for (int i = 1; i <= n; i++) {
            double u = (double) i / n, stir = 0.08 * Math.sin(t * 2.2 + i);
            double[] now = at(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u - Math.sin(u * Math.PI) * 1.4, a[2] + (b[2] - a[2]) * u + stir * Math.sin(u * Math.PI));
            beam(ROPE, was, now, 0.045, i);
            box(cloths[i % cloths.length], (was[0] + now[0]) / 2, (was[1] + now[1]) / 2 - 0.25, (was[2] + now[2]) / 2, 0.34, 0.42, 0.045, Math.atan2(-(b[2] - a[2]), b[0] - a[0]), i);
            was = now;
        }
    }

    private void stall(double x, double z, String cloth, int seed) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) beam(POLE, at(x + a * 1.3, y, z + b * 0.9), at(x + a * 1.3, y + 2.35, z + b * 0.9), 0.14, 3);
        for (int i = 0; i < 6; i++) for (int j = 0; j < 2; j++) box(i % 2 == 0 ? cloth : PAPER, x - 1.35 + i * 0.54, y + 2.5 - 0.1 * j, z - 0.6 + 1.2 * j, 0.54, 0.1, 1.2, 0, 0.09, i, 1, false);
        for (int i = 0; i < 3; i++) box(OAK, x - 0.8 + i * 0.8, y + 0.47, z + 0.4, 0.8, 0.9, 0.7, 0, i);
        for (int i = 0; i < 5; i++) box(GOODS[(i + seed) % GOODS.length], x - 0.9 + i * 0.45, y + 1.06, z + 0.4, 0.28, 0.28, 0.28, i, i);
        box(LIGHT, x, y + 2.15, z + 0.95, 0.26, 0.32, 0.26, 0, 0, 1, 1, true);
    }

    private void crates(double x, double z, int n) {
        for (int i = 0; i < n; i++) {
            double cx = x + (i % 3 == 2 ? 0.5 : i % 3) * 0.95 + i / 3 * 0.3, cz = z + i / 3 * 1.0, y = top(cx, cz);
            if (!Double.isNaN(y)) box(i % 2 == 0 ? BARREL : OAK, cx, y + 0.42 + (i % 3 == 2 ? 0.84 : 0), cz, 0.84, 0.84, 0.84, hash(i, 1) * 0.5 - 0.25, i);
        }
    }

    /** A post with a light on it. */
    private void lamp(double[] l) {
        beam(POLE, at(l[0], l[1] - l[3], l[2]), at(l[0], l[1] - 0.2, l[2]), 0.13, 1);
        box(LIGHT, l[0], l[1], l[2], 0.34, 0.4, 0.34, 0, 0, 1, 1, true);
        box(POLE, l[0], l[1] + 0.24, l[2], 0.44, 0.08, 0.44, 0, 2);
    }

    // ---- what a kind of rival has ---------------------------------------------------------------------------------------------

    /**
     * @param extra  what a Builder's leaning adds beside its crane, or null
     * @param colour the dye of the city's banners
     */
    public void front(Kind kind, Kind extra, String colour) {
        String cloth = wool(colour);
        switch (kind) {
            case RAIDER -> {
                for (int s = -1; s <= 1; s += 2) brazier(s * 4.6, 2);
                drum(-5.6, 4.4, 0);
                drum(-7, 5.6, 1);
                spears(5);
                flagAt(-7.4, 1.6, 6.2, 2.6, 1.7, cloth, 1);
                flagAt(8, 1.6, 6.2, 2.6, 1.7, cloth, 2);
            }
            case PREACHER -> {
                bells();
                for (int s = -1; s <= 1; s += 2) {
                    double x = s < 0 ? -12.6 : 13.4, y = top(x, 9);
                    if (Double.isNaN(y)) continue;
                    beam(LOG, at(x, y, 9), at(x, y + 4.4, 9), 0.18, 1);
                    streamer(at(s * 3.6, 6.3, 2), at(x, y + 4.2, 9), 17, cloth, PAPER, "block/yellow_wool");
                }
            }
            case TRADER -> {
                stall(6.2, 5, cloth, 0);
                stall(6.8, 10.4, "block/cyan_wool", 2);
                stall(-6.6, 4, "block/pink_wool", 3);
                crates(8.8, 6.4, 5);
                crates(-10.4, 5, 5);
            }
            case BUILDER -> {
                scaffold();
                wall();
                crane();
                crates(-13.4, 8, 4);
                if (extra == Kind.RAIDER) spears(3);
                if (extra == Kind.PREACHER) bells();
                if (extra == Kind.TRADER) stall(-9, 12.2, cloth, 1);
            }
            case HERMIT -> {
                for (int i = 0; i < 26; i++) {
                    double x = (i % 13 + 3.6) * (i < 13 ? -0.8 : 0.8) - (i < 13 ? 0.6 : -0.6), z = 3 + hash(i, 4) * 1.8, y = top(x, z);
                    if (!Double.isNaN(y)) thorns(x, y, z, i);
                }
            }
        }
        for (double[] l : lamps(kind)) lamp(l);
    }

    /** A Hermit's gate: its two leaves stand ajar with room for one to walk through, or wide open for a friend. Only where there is a gatehouse. */
    public void leaves(boolean open) {
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 5; i++) for (int j = 0; j < 4; j++) {
            double u = (i + 0.5) * 0.44, a = open ? 0 : 0.75, x = s * (2.45 - Math.sin(a) * u), z = -1 - Math.cos(a) * u;
            box(j == 0 || j == 3 ? POLE : "block/spruce_planks", x, j + 0.5, z, 0.14, 1, 0.45, s * a, i);
        }
    }

    private void spears(int n) { for (int i = 0; i < n; i++) spear(-8.8 - i * 1.1, 1.8, 3.4, 0.1); }

    /** Three bells on a beam of their own before the gate, as not every city has a gatehouse to hang them from. */
    private void bells() {
        double a = top(-3.6, 2), b = top(3.6, 2);
        if (Double.isNaN(a) || Double.isNaN(b)) return;
        beam(LOG, at(-3.6, a, 2), at(-3.6, 6.6, 2), 0.3, 1);
        beam(LOG, at(3.6, b, 2), at(3.6, 6.6, 2), 0.3, 4);
        beam(LOG, at(-4.2, 6.6, 2), at(4.2, 6.6, 2), 0.3, 2);
        for (int i = -1; i <= 1; i++) bell(i * 2.1, 5.7, 2, 0.8, i);
    }

    private void scaffold() {
        double y = top(8, 4);
        if (Double.isNaN(y)) return;
        for (int i = 0; i < 3; i++) for (int j = 0; j < 2; j++) beam(OAK, at(5 + i * 3, y - 1, 3 + j * 2), at(5 + i * 3, y + 8.4, 3 + j * 2), 0.16, i);
        for (int f = 1; f <= 2; f++) {
            for (int i = 0; i < 6; i++) box(OAK, 5.5 + i, y + f * 4, 4, 1, 0.14, 2.2, 0, i);
            for (int j = 0; j < 2; j++) beam(OAK, at(5, y + f * 4 - 3.8, 3 + j * 2), at(11, y + f * 4 - 0.1, 3 + j * 2), 0.1, j);
        }
    }

    private void wall() {
        for (int i = 0; i < 7; i++) {
            double x = -11.5 + i, y = top(x, 4);
            if (!Double.isNaN(y)) for (int j = 0; j < (i < 4 ? 4 : i < 6 ? 2 : 1); j++) box(BRICKS, x, y + j + 0.5, 4, 1, 1, 1, 0, 0);
        }
    }

    /** It turns slowly to and fro with a load of stone on its rope. */
    private void crane() {
        double x = -4.6, z = 6, y = top(x, z);
        if (Double.isNaN(y)) return;
        double a = 0.5 * Math.sin(t * 0.18), dx = Math.cos(a), dz = Math.sin(a), h = y + 10.4, hangs = y + 4.6 + 1.6 * Math.sin(t * 0.11);
        beam(LOG, at(x, y, z), at(x, h + 2, z), 0.42, 1);
        beam(LOG, at(x - 2 * dx, h, z - 2 * dz), at(x + 8.4 * dx, h + 0.4, z + 8.4 * dz), 0.34, 2);
        beam(ROPE, at(x, h + 2, z), at(x + 8 * dx, h + 0.4, z + 8 * dz), 0.08, 3);
        beam(ROPE, at(x + 7 * dx, h + 0.2, z + 7 * dz), at(x + 7 * dx, hangs + 1, z + 7 * dz), 0.07, 4);
        for (int i = 0; i < 4; i++) box(BRICKS, x + 7 * dx + (i % 2 - 0.5) * 0.9 * dx, hangs - i / 2 * 0.9 + 0.5, z + 7 * dz + (i % 2 - 0.5) * 0.9 * dz, 0.88, 0.88, 0.88, -a, i);
    }

    private void thorns(double x, double y, double z, int i) {
        for (int j = 0; j < 4; j++) beam(j == 3 ? POLE : MOSS, at(x, y, z), at(x + (hash(i, j) - 0.5) * 1.3, y + 0.5 + 0.5 * hash(i, j + 5), z + (hash(i, j + 9) - 0.5) * 1.1), 0.12, i + j);
        box(MOSS, x, y + 0.35, z, 0.66, 0.5, 0.6, i, 0, i, 0.75, false);
        for (int j = 0; j < 3; j++) box(RED, x + (hash(i, j + 20) - 0.5) * 0.7, y + 0.3 + 0.4 * hash(i, j + 30), z + (hash(i, j + 40) - 0.5) * 0.7, 0.11, 0.11, 0.11, 0, j);
    }

    // ---- light -------------------------------------------------------------------------------------------------------------------

    /** Where its fires burn: x, y and z. */
    public double[][] flames(Kind kind) { return kind != Kind.RAIDER ? new double[0][] : level(new double[][]{{-4.6, 0.95, 2, 0}, {4.6, 0.95, 2, 0}}); }

    /** Where its lamps hang, each with how high its post is: x, y, z and that. */
    public double[][] lamps(Kind kind) {
        if (kind == Kind.HERMIT) return level(new double[][]{{3.6, 3, 2, 3}});
        if (kind != Kind.TRADER) return new double[0][];
        double[][] out = new double[8][];
        for (int i = 0; i < 8; i++) out[i] = at(i < 4 ? -3.7 : 3.7, 2.6, 2.4 + i % 4 * 3.6, 2.6);
        return level(out);
    }

    /** Those of them that stand on ground, lifted onto it. */
    private double[][] level(double[][] of) {
        return java.util.Arrays.stream(of).filter(p -> !Double.isNaN(top(p[0], p[2]))).map(p -> at(p[0], p[1] + top(p[0], p[2]), p[2], p[3])).toArray(double[][]::new);
    }

    // ---- a rival's move ------------------------------------------------------------------------------------------------------------

    /** Where the banner of the first, second and third move against a city stands. */
    public static final double[][] WARNS = {{-5.4, 8.4}, {5.6, 8.4}, {-9.4, 11}};

    /** A rival's banner before the gate of the city it goes for, a day ahead, and under it what it will come with. */
    public void warning(int nth, Bar way, String colour) {
        double x = WARNS[nth % WARNS.length][0], z = WARNS[nth % WARNS.length][1], y = top(x, z);
        if (Double.isNaN(y)) return;
        flag(x, y, z, 5.4, 2.4, 1.6, wool(colour), nth);
        token(way, x - 0.1, y, z + 0.5);
    }

    /** Crossed spears for Force, a bell for Influence, a purse for Trade. Its foot stands there. */
    public void token(Bar way, double x, double y, double z) {
        switch (way) {
            case FORCE -> {
                for (int s = -1; s <= 1; s += 2) {
                    beam(OAK, at(x + s * 0.75, y, z), at(x - s * 0.55, y + 2.7, z + 0.06 * s), 0.11, s + 2);
                    beam(IRON, at(x - s * 0.55, y + 2.7, z + 0.06 * s), at(x - s * 0.76, y + 3.15, z + 0.06 * s), 0.18, 2);
                }
                box(ROPE, x, y + 1.55, z, 0.34, 0.24, 0.3, 0, 1);
            }
            case SWAY -> {
                beam(LOG, at(x - 0.75, y, z), at(x - 0.75, y + 2.5, z), 0.15, 1);
                beam(LOG, at(x + 0.75, y, z), at(x + 0.75, y + 2.5, z), 0.15, 4);
                beam(LOG, at(x - 0.95, y + 2.5, z), at(x + 0.95, y + 2.5, z), 0.17, 2);
                bell(x, y + 1.8, z, 0.72, 0);
            }
            case TRADE -> {
                box(LEATHER, x, y + 0.42, z, 0.95, 0.84, 0.85, 0.4, 1);
                box(LEATHER, x, y + 1.02, z, 0.45, 0.4, 0.4, 0.4, 0, 2, 0.8, false);
                box(GOLD, x, y + 0.88, z, 0.66, 0.12, 0.6, 0.4, 3);
                for (int i = 0; i < 9; i++) {
                    double a = i * 0.9, r = 0.8 + 0.14 * (i % 3);
                    box(GOLD, x + Math.cos(a) * r, y + 0.05, z + Math.sin(a) * r, 0.24, 0.08, 0.24, a, i);
                }
            }
        }
    }

    /** A banner broken and thrown down in the road. */
    public void broken(double x, double z, String colour) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        for (int i = 0; i < 7; i++) box(i > 1 && i < 5 ? PAPER : wool(colour), x - 1.1 + i * 0.36, y + 0.05 + 0.02 * (i % 2), z + (i * 37 % 5) * 0.05, 0.35, 0.06, 0.9 + 0.24 * (i * 13 % 4), 0, i);
        beam(POLE, at(x - 1.4, y + 0.12, z - 0.3), at(x + 1, y + 0.12, z + 0.75), 0.13, 1);
        beam(POLE, at(x + 1.25, y + 0.1, z + 0.6), at(x + 2.2, y + 0.1, z + 0.15), 0.13, 3);
    }

    /** What goes with a rival's move and with whatever else {@link RivalShow} has, but for people and carts.
     * @param colour the rival's dye, and {@code own} the place's
     * @param since  seconds since it began, for what takes a while
     */
    public void show(RivalShow.What what, Bar way, Kind kind, int nth, int amount, String colour, String own, java.util.List<double[]> spots, double since) {
        switch (what) {
            case EYES, FLEES -> flagAt(-2.2, 0.8, 3, 1.3, 0.8, wool(colour), nth);
            case CHOSEN -> warning(nth, way, colour);
            case LEADING, LAST_PUSH -> settled(way, amount, colour, spots);
            case BEATEN, BROKEN -> broken(-0.6, 9.4, colour);
            case NEMESIS, SCORNED -> scorn(kind, colour, own, what == RivalShow.What.SCORNED ? 99 : since);
            case SHORED -> { for (int k = 0; k < Math.min(RivalShow.STACKS, amount); k++) shored(way, k); }
            case GIVES_IN -> broken(-0.6, 2.4, colour);
        }
    }

    private void settled(Bar way, int amount, String colour, java.util.List<double[]> spots) {
        for (int i = 0; i < Math.min(RivalShow.PIECES, amount); i++) {
            if (way == Bar.FORCE) {
                double[] c = RivalShow.CAMP[i];
                tent(c[0] - Math.signum(c[0]) * -2.6, c[1] + 1.6, wool(colour));
                campfire(c[0], c[1]);
                continue;
            }
            if (i >= spots.size()) return;
            double x = spots.get(i)[0], z = spots.get(i)[1], y = top(x, z);
            if (way == Bar.TRADE) stall(x, z, wool(colour), i);
            else if (!Double.isNaN(y)) { // a bell on a post and a strip of cloth
                for (int s = -1; s <= 1; s += 2) beam(LOG, at(x + s * 1.3, y, z - 1), at(x + s * 1.3, y + 2.7, z - 1), 0.15, s + 2);
                beam(LOG, at(x - 1.5, y + 2.7, z - 1), at(x + 1.5, y + 2.7, z - 1), 0.16, 2);
                bell(x, y + 2.1, z - 1, 0.55, i);
                for (int s = -1; s <= 1; s += 2) box(wool(colour), x + s * 0.85, y + 2.15, z - 0.98 + 0.03 * Math.sin(t * 2 + i + s), 0.5, 1, 0.06, 0, i);
            }
        }
    }

    private void campfire(double x, double z) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        for (int i = 0; i < 8; i++) box(COBBLE, x + Math.cos(i * 0.785) * 0.7, y + 0.12, z + Math.sin(i * 0.785) * 0.7, 0.3, 0.26, 0.3, i, i);
        for (int i = 0; i < 3; i++) beam(LOG, at(x + Math.cos(i * 1.047) * 0.55, y + 0.12, z + Math.sin(i * 1.047) * 0.55), at(x - Math.cos(i * 1.047) * 0.55, y + 0.2, z - Math.sin(i * 1.047) * 0.55), 0.16, i);
        box(EMBER, x, y + 0.14, z, 0.6, 0.1, 0.6, 0.4, 0, 2, 1, true);
    }

    /** Two slopes of cloth over a ridge pole, open to the road. */
    private void tent(double x, double z, String cloth) {
        double y = top(x, z);
        if (Double.isNaN(y)) return;
        beam(OAK, at(x, y + 1.95, z - 1.5), at(x, y + 1.95, z + 1.5), 0.1, 1);
        for (int e = -1; e <= 1; e += 2) beam(OAK, at(x, y, z + e * 1.4), at(x, y + 2.1, z + e * 1.4), 0.1, 3);
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 5; i++) for (int j = 0; j < 3; j++) {
            double u = (i + 0.5) / 5;
            box(j == 1 ? PAPER : cloth, x + s * 1.35 * u, y + 1.95 * (1 - u) + 0.05, z - 1 + j, 0.32, 0.44, 1, 0, i + j);
        }
    }

    private void shored(Bar way, int k) {
        switch (way) {
            case FORCE -> {
                for (int i = 0; i < 14; i++) {
                    double x = (i < 7 ? -1 : 1) * (3.4 + i % 7 * 1.2), z = 7 + k * 2, y = top(x, z);
                    if (Double.isNaN(y)) continue;
                    beam(LOG, at(x, y - 0.2, z), at(x + 0.1, y + 1.1, z + 1), 0.24, i);
                    beam(OAK, at(x + 0.1, y + 1.1, z + 1), at(x + 0.13, y + 1.45, z + 1.27), 0.12, i);
                }
            }
            case SWAY -> { for (double[] l : shoredLamps(k)) lamp(l); }
            case TRADE -> crates(k == 0 ? -12 : 10.4, 7, 5);
        }
    }

    /** Where the lanterns of a neighbour who digs in with a feast hang, as {@link #lamps} says it. */
    public double[][] shoredLamps(int k) {
        double[][] out = new double[4][];
        for (int i = 0; i < 4; i++) out[i] = at((k == 0 ? -7 : 7.5) + (i % 2 * 2 - 1) * 3.2, 2.5, 6.4 + (i / 2 * 2 - 1) * 2.8, 2.5);
        return level(out);
    }

    /** Where the fires of a camp burn. */
    public double[][] campfires(int amount) {
        double[][] out = new double[Math.min(RivalShow.PIECES, amount)][];
        for (int i = 0; i < out.length; i++) out[i] = at(RivalShow.CAMP[i][0], 0.3, RivalShow.CAMP[i][1], 0);
        return level(out);
    }

    /** One of the town's banners is broken and thrown down, and another is planted by it. */
    private void scorn(Kind kind, String colour, String own, double s) {
        double x = -1.6, z = 4.2, y = top(x, z);
        if (Double.isNaN(y)) return;
        if (s < RivalShow.SNAPS) flag(x, y, z, 4.4, 1.8, 1.2, wool(own), 1);
        else if (s < RivalShow.THROWS + 0.5) { // it comes down over the stump
            double k = Math.min(1, (s - RivalShow.SNAPS) / (RivalShow.THROWS + 0.5 - RivalShow.SNAPS)), a = k * k * Math.PI / 2;
            beam(POLE, at(x, y, z), at(x, y + 1.1, z), 0.17, 1);
            double[] foot = at(x, y + 1.1 - k, z + 0.2), head = at(x + Math.sin(a) * 3, y + 1.1 - k + Math.cos(a) * 3, z + 0.2 + 1.4 * k);
            beam(POLE, foot, head, 0.15, 2);
            for (int i = 0; i < 4; i++) box(wool(own), foot[0] + (head[0] - foot[0]) * (0.6 + 0.1 * i) + 0.3, foot[1] + (head[1] - foot[1]) * (0.6 + 0.1 * i), foot[2] + (head[2] - foot[2]) * (0.6 + 0.1 * i), 0.7, 0.34, 0.08, k, i);
        } else {
            beam(POLE, at(x, y, z), at(x, y + 1.1, z), 0.17, 1);
            broken(x + 1.6, z + 2.6, own);
        }
        double up = Math.clamp((s - RivalShow.PLANTS + 0.5) / 0.5, 0, 1), px = RivalShow.PLANTED[0], pz = RivalShow.PLANTED[1], py = top(px, pz);
        if (up > 0 && !Double.isNaN(py)) flag(px, py + 2 * (1 - up), pz, 5.4, 2.4, 1.6, wool(colour), 2);
        if (kind == Kind.TRADER && s > RivalShow.ROARS) for (int i = 0; i < 18; i++) { // a purse emptied on the doorstep
            double k = Math.min(1, (s - RivalShow.ROARS - i * 0.06) / 0.5), a = i * 2.4, r = 0.25 * Math.sqrt(i), cx = 0.6 + Math.cos(a) * r, cz = 3.6 + Math.sin(a) * r, cy = top(cx, cz);
            if (k > 0 && !Double.isNaN(cy)) box(GOLD, cx, cy + 0.05 + 1.6 * (1 - k * k), cz, 0.24, 0.08, 0.24, a, i);
        }
    }

    /** Both banners of two who stand together, on one pole by the gate. */
    public void allied(String a, String b) {
        double y = top(-4.4, 1.2);
        if (Double.isNaN(y)) return;
        flag(-4.4, y, 1.2, 6.6, 2.2, 1.3, wool(a), 1);
        for (int i = 0; i < 7; i++) box(i / 3 == 1 ? PAPER : wool(b), -4.2 + i * 0.3, y + 4.6, 1.2 + 0.04 * i * Math.sin(t * 4 - i * 0.75), 0.31, 1.3, 0.07, 0, i);
    }
}
