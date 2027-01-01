package dev.primordia.core.body;

import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.Barding;
import dev.primordia.core.look.CoatStrip;
import dev.primordia.core.look.Img;
import dev.primordia.core.genome.PaintColours;
import dev.primordia.core.look.Quirks;

import java.util.List;

/**
 * Your own body as the bar over the hotbar: its hide is your health, and where the hide is gone your bones show; its belly is your
 * hunger, filled with what you ate; what armour you wear lies along its back. Paints one picture, two dots to a GUI pixel, and knows
 * nothing of the game. The head, and what the tail ends in, are the creature's own model and drawn by the client at {@link #NECK_X}
 * and {@link #TIP_X}.
 *
 * <p>Everything reads from the head on: what is left is at the head's side, as the last of you to go.
 */
public final class BodyBar {
    private BodyBar() {}

    /** The picture's size, and where the trunk begins and ends. The rest of its length is the tail. */
    public static final int W = 364, H = 42, FROM = 34, TO = 326;
    /** The back's line, where hide ends and belly begins, and how deep a full belly hangs. */
    public static final int BACK = 10, FLANK = 27, HANG = 11;
    /** Where the head is joined on and where the tail ends, in dots. */
    public static final int NECK_X = FROM + 3, NECK_Y = 18, TIP_X = 360, TIP_Y = 13;
    /** Two points of health to a vertebra; a body with more than this many has them closer and no more of them. */
    public static final int MOST_BONES = 30, MORSELS = 10, PLATES = 10;

    /** The body's own colours and marking. */
    public record Coat(Paint paint, long seed) {}

    /** What a morsel in the belly was. {@code ODD} is what this body can hardly use. */
    public enum Food { PLANT, MEAT, ODD }

    /** What ails the body, drawn into the hide itself. */
    public enum Ail { NONE, POISON, WITHER, FROST, FIRE }

    /** One plate of armour along the back: how it is made, its six tones from dark to light, and whether it is nearly through. */
    public record Plate(Barding.Style style, int[] tones, boolean worn) {}

    /**
     * How the body is doing.
     *
     * @param health  how much of its hide is left, 0 to 1
     * @param raw     where the hide was before what just tore it, 0 to 1: raw until it is gone
     * @param bones   how many vertebrae
     * @param spare   health over the most it can have (absorption), as a share of the most
     * @param food    0 to 20
     * @param would   what {@code food} would be after eating what is in hand, or the same
     * @param stored  whether there is fat on it, so that it isn't getting hungry yet
     * @param eaten   what is in the belly, from the head on; short lists go on with their last
     * @param offered what is in hand
     * @param armour  one plate for two points, from the head on
     * @param half    whether the last of them is only half a plate
     * @param mends   whether it is healing by itself
     * @param beat    0 to 1, the heart's beat when there is little left; 0 is at rest
     * @param tick    a slow clock for what moves, about ten a second
     */
    public record State(double health, double raw, int bones, double spare, double food, double would, boolean stored, List<Food> eaten, Food offered,
                        List<Plate> armour, boolean half, Ail ail, boolean mends, double beat, int tick) {}

    public static int bones(double most) { return (int) Math.clamp(Math.ceil(most / 2), 1, MOST_BONES); }

    /** How far along the trunk a share of it reaches, in dots from the picture's left. */
    public static int at(double share) {
        return FROM + (int) Math.round(Math.clamp(share, 0, 1) * (TO - FROM));
    }

    /** How big a head is drawn, in dots to a block: as high as there is room for with its horns, and no longer than the hotbar leaves it. */
    public static double headScale(BodyEnds head) {
        return Math.min(50 / Math.max(0.05, head.high()), 58 / Math.max(0.05, head.wide()));
    }

    /** The same for what a tail ends in. */
    public static double tailScale(BodyEnds tail) {
        return Math.min(44 / Math.max(0.05, tail.wide()), 34 / Math.max(0.05, tail.high()));
    }

    // ---- the body's shape --------------------------------------------------------------------------------------------

    /** The line of the back: a neck that rises out of the shoulders, a long level back, and a tail that runs out. */
    static double top(int x) {
        if (x < FROM + 26) return BACK + 3 * Math.pow(1 - (x - FROM) / 26.0, 2);
        if (x <= TO) return BACK - 2.4 * swell(x, FROM + 46, 24) - 2.2 * swell(x, TO - 30, 30);
        double t = (x - TO) / (double) (W - TO);
        return BACK + 2.5 * t * t;
    }

    /** The shoulders and the rump stand a little over the back. */
    private static double swell(int x, int at, int wide) {
        double d = Math.abs(x - at) / (double) wide;
        return d >= 1 ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * d);
    }

    /** Where the hide ends below. */
    static double low(int x) {
        if (x < FROM + 20) return FLANK - 2 * Math.pow(1 - (x - FROM) / 20.0, 2);
        if (x <= TO) return FLANK;
        double t = (x - TO) / (double) (W - TO);
        return FLANK + (BACK + 5 - FLANK) * (1 - Math.pow(1 - t, 1.6));
    }

    /** How full the belly is at a place along it, 0 to 1, a little smoothed so that it hangs and doesn't step. */
    static double filled(double food, int x) {
        double sum = 0;
        int n = 0;
        for (int d = -12; d <= 12; d += 4, n++) sum += Math.clamp(food / 2 - (x + d - FROM) * (double) MORSELS / (TO - FROM) + 0.5, 0, 1);
        return sum / n;
    }

    /** The belly's line: it hangs where there is food in it and is drawn up to the ribs where there is none. */
    static double belly(double food, int x) {
        double ends = Math.min(1, Math.min(x - FROM, TO - x) / 14.0);
        if (ends <= 0) return FLANK;
        return FLANK + (3 + (HANG - 3) * filled(food, x)) * Math.sqrt(ends);
    }

    // ---- painting --------------------------------------------------------------------------------------------------

    private static final int LINE = 0x140D0B, VOID = 0x1C120F, BONE = 0xE9DFC6, BONE_LIT = 0xFBF5E4, BONE_DARK = 0xA8977A, BONE_DEEP = 0x6A5A48,
            FLESH = 0xC8352B, FLESH_LIT = 0xF0705A, FLESH_DARK = 0x7C1A1A;
    private static final int[] PLANT = {0x2A4720, 0x40692B, 0x5F8F38, 0x86B24C, 0xB6D67E}, MEAT = {0x561818, 0x842620, 0xB4402F, 0xD66C4C, 0xF2AE8A},
            ODD = {0x3A332E, 0x564C44, 0x776B5F, 0x968A7B, 0xB8AC9C}, FAT = {0x8A5A12, 0xC98A1E, 0xF2B93A, 0xFFDC78, 0xFFF3C2};

    private static int mix(int a, int b, double k) {
        k = Math.clamp(k, 0, 1);
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    private static double light(int c) { return ((c >> 16 & 255) * 0.3 + (c >> 8 & 255) * 0.59 + (c & 255) * 0.11) / 255; }

    /** Six tones of a colour from dark to light, cooler in the shade and warmer in the light. Very dark and very pale coats are drawn in a little, so that both stand out. */
    public static int[] tones(int rgb) {
        double[] hsv = PaintColours.toHsv(rgb);
        double v = Math.clamp(hsv[2], 0.34, 0.9), s = hsv[1];
        double[] lit = {0.4, 0.58, 0.78, 0.96, 1.12, 1.26}, rich = {1.1, 1.14, 1.1, 1.04, 0.94, 0.76}, turn = {-0.03, -0.02, -0.01, 0, 0.008, 0.015};
        boolean warm = hsv[0] < 0.17 || hsv[0] > 0.9;
        int[] out = new int[6];
        for (int i = 0; i < 6; i++) out[i] = PaintColours.fromHsv((hsv[0] + (warm ? turn[i] : -turn[i]) + 1) % 1, Math.clamp(s * rich[i], 0, 1), Math.clamp(v * lit[i], 0, 1)) & 0xFFFFFF;
        return out;
    }

    private static final class Canvas {
        final Img img;

        Canvas(Img img) { this.img = img; }

        void dot(int x, int y, int rgb) { dot(x, y, rgb, 255); }

        void dot(int x, int y, int rgb, int alpha) {
            if (x < 0 || y < 0 || x >= img.w() || y >= img.h() || alpha <= 0) return;
            int was = img.get(x, y), a0 = was >>> 24;
            if (alpha >= 255 || a0 == 0) {
                img.set(x, y, Math.min(255, alpha) << 24 | rgb & 0xFFFFFF);
                return;
            }
            int a = alpha + a0 * (255 - alpha) / 255;
            img.set(x, y, a << 24 | mix(was & 0xFFFFFF, rgb, alpha / (double) a));
        }

        boolean bare(int x, int y) { return x < 0 || y < 0 || x >= W || y >= H || img.get(x, y) >>> 24 == 0; }
    }

    public static Img paint(Coat coat, State s) {
        Canvas c = new Canvas(new Img(W, H));
        int edge = at(s.health), torn = Math.max(edge, at(s.raw));
        boolean whole = s.health >= 0.9995;
        for (int x = FROM; x < W; x++) {
            int top = (int) Math.round(top(x)), low = (int) Math.round(low(x));
            for (int y = top; y < low; y++) c.dot(x, y, VOID, 205); // the hollow the hide leaves
        }
        belly(c, coat, s);
        bones(c, s, whole, edge - 4);
        hide(c, coat, s, edge, torn, whole);
        outline(c);
        plates(c, s);
        if (s.spare > 0) spare(c, s);
        return c.img;
    }

    /** How high the strip of breath over the body is, in dots, and from one bubble to the next. */
    public static final int BREATH_H = 14, BUBBLE = 15;

    /** The breath a body under water has left, as the bubbles it still holds, from the mouth on; the one it is letting go of is bursting. */
    public static Img breath(double share, int tick) {
        Canvas c = new Canvas(new Img(10 * BUBBLE, BREATH_H));
        double left = Math.clamp(share, 0, 1) * 10;
        for (int i = 0; i < 10; i++) {
            if (left <= i) break;
            boolean bursts = left - i < 0.35;
            double r = 4.3 - 0.9 * (i % 3) * 0.6, x0 = i * BUBBLE + 7, y0 = 7 + Math.sin(tick * 0.35 + i * 1.9) * 1.2;
            for (int x = (int) x0 - 7; x <= x0 + 7; x++) for (int y = 0; y < BREATH_H; y++) {
                double dx = x + 0.5 - x0, dy = y + 0.5 - y0, d = Math.hypot(dx, dy);
                if (bursts) {
                    double a = Math.atan2(dy, dx) * 4 / Math.PI;
                    if (d > r && d < r + 2.2 && Math.abs(a - Math.round(a)) < 0.28) c.dot(x, y, 0xD9F6FF);
                    continue;
                }
                if (d < r + 1 && d >= r) c.dot(x, y, 0x0E2433, 200);
                else if (d < r) c.dot(x, y, d > r - 1.1 ? (dy < 0 ? 0xC9F0FF : 0x5FB4DC) : Math.hypot(dx + 1.3, dy + 1.4) < 1.2 ? 0xFFFFFF : 0x3C86B8, d > r - 1.1 ? 255 : 150);
            }
        }
        return c.img;
    }

    /** The same picture with each dot {@code by} across, for a screen whose pixels don't fall on whole dots: drawn smaller from there it stays sharp. */
    public static Img bigger(Img of, int by) {
        if (by <= 1) return of;
        Img o = new Img(of.w() * by, of.h() * by);
        for (int y = 0; y < o.h(); y++) for (int x = 0; x < o.w(); x++) o.set(x, y, of.get(x / by, y / by));
        return o;
    }

    // ---- hide ------------------------------------------------------------------------------------------------------

    /** How far a torn edge runs past its place at a height: ragged, and the same wherever it is. */
    private static int rag(int y, int seed) {
        int v = Math.floorDiv(y, 2);
        return (int) Math.round(3.4 * Quirks.hash(seed, v, 11, 2) - 1.7 + (v % 3 == 0 ? 1.5 : 0));
    }

    /** The coat's marking on every dot of the hide, kept: the marks are far slower to work out than all the rest, and only a new design changes them. */
    private record Worn(Coat coat, byte[] kind, float[] shade) {}

    private static volatile Worn kept;

    private static Worn worn(Coat coat) {
        Worn w = kept;
        if (w != null && w.coat.equals(coat)) return w;
        w = new Worn(coat, new byte[W * H], new float[W * H]);
        CoatStrip marks = new CoatStrip(coat.paint, coat.seed, W - FROM, FLANK - BACK);
        for (int x = FROM; x < W; x++) {
            double top = Math.round(top(x)), tall = Math.max(1, Math.round(low(x)) - top);
            for (int y = (int) top; y < top + tall; y++) {
                w.kind[y * W + x] = (byte) marks.at(W - x / 2 * 2, (Math.floorDiv(y, 2) * 2 + 1 - top) / tall); // as coarse as the body's own pixels
                w.shade[y * W + x] = (float) (0.55 * marks.shade() + 0.5 * (Quirks.hash(coat.seed, x / 3, y / 2, 9) - 0.5));
            }
        }
        return kept = w;
    }

    private static final int[] DITHER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    private static void hide(Canvas c, Coat coat, State s, int edge, int torn, boolean whole) {
        int[][] ink = {tones(coat.paint.base()), tones(coat.paint.accent()), tones(coat.paint.detail())};
        for (int i = 1; i < 3; i++) if (Math.abs(light(ink[0][3]) - light(ink[i][3])) < 0.1) // a marking that can be told from the coat
            ink[i] = tones(mix(i == 1 ? coat.paint.accent() : coat.paint.detail(), light(ink[0][3]) > 0.36 ? 0x1A1210 : 0xF2E6CC, 0.4));
        Worn worn = worn(coat);
        double step = (TO - FROM) / (double) s.bones;
        boolean counted = s.bones <= 20;
        int end = whole ? W : torn + 4;
        for (int x = FROM; x < end; x++) {
            double top = Math.round(top(x)), low = Math.round(low(x)), tall = Math.max(1, low - top);
            double along = (x - FROM) / step, in = (along - Math.floor(along)) * step;
            for (int y = (int) top; y < low; y++) {
                int far = x - (edge + (whole ? W : rag(y, 5)));
                if (far >= 0) {
                    if (edge == torn || x >= torn + rag(y, 5)) continue;
                    double wet = Quirks.hash(77, x / 2, y / 2, s.tick / 3); // raw, until it is gone
                    c.dot(x, y, wet > 0.8 ? FLESH_LIT : wet < 0.25 ? FLESH_DARK : FLESH);
                    continue;
                }
                double v = (y + 0.5 - top) / tall;
                double lit = 4.05 - 3.5 * Math.pow(Math.abs(v - 0.16), 1.25); // round: the light comes from above
                // The muscle of the shoulder and the haunch, and a fold over each joint so that they can be counted.
                lit += limb(x, y, FROM + 48, 15) + limb(x, y, TO - 28, 19);
                if (counted && x > FROM + 6 && x < TO - 2 && v > 0.1) lit += in < 1 ? -1.3 : in < 2 ? -0.7 : in < 4 ? 0.55 * (1 - v) : 0;
                int kind = worn.kind[y * W + x];
                lit += worn.shade[y * W + x] + (DITHER[(y & 3) * 4 + (x & 3)] / 15.0 - 0.5) * 0.45;
                if (y == (int) top) lit = Math.max(lit, 4.6);
                int rgb = ink[kind][(int) Math.clamp(Math.round(lit), 0, 5)];
                rgb = ail(s, rgb, x, y, v, edge);
                if (s.mends) { // a shine that runs from the head on
                    double run = Math.floorMod(s.tick * 9, TO - FROM + 90) + FROM - 30 - v * 12;
                    double near = 1 - Math.abs(x - run) / 13;
                    if (near > 0) rgb = mix(rgb, 0xFFF0D0, 0.55 * near);
                }
                if (!whole && far >= -4) rgb = far >= -1 ? FLESH_LIT : far >= -3 ? FLESH : FLESH_DARK; // the edge of the wound
                if (s.beat > 0) rgb = mix(rgb, 0xFF4A34, 0.42 * s.beat * (0.5 + 0.5 * v));
                c.dot(x, y, rgb);
            }
        }
    }

    /** The round of a leg's muscle on the flank: lit in front and above, and dark along its back edge. */
    private static double limb(int x, int y, int at, int r) {
        double lean = (y - BACK) * 0.35; // it slants as a thigh does, down and forward
        double dx = (x - at + lean) / (double) r, dy = (y - FLANK - 3) / 17.0, d = Math.hypot(dx, dy);
        if (d > 1.1) return 0;
        if (d > 0.95) return dx > 0.25 ? -1.3 : 0; // only its back edge throws a shade
        return 0.9 * (1 - d) - 0.45 * dx * d;
    }

    private static int ail(State s, int rgb, int x, int y, double v, int edge) {
        double n = Quirks.hash(31, x / 2, y / 2, 4), cloud = 0.5 + 0.5 * Math.sin(x * 0.11 + s.tick * 0.16 + 3 * Quirks.hash(8, x / 14, y / 6, 1));
        return switch (s.ail) {
            case NONE -> rgb;
            case POISON -> {
                boolean vein = Math.abs((y - BACK) - (8 + 3.4 * Math.sin(x * 0.13) + 2.6 * Math.sin(x * 0.071 + 2))) < 1.1
                        || Math.floorMod(x, 48) < 15 && Math.abs((y - BACK) - (8 + 3.4 * Math.sin(x * 0.13) + 2.6 * Math.sin(x * 0.071 + 2)) - (Math.floorMod(x, 48)) * (x / 48 % 2 == 0 ? 0.7 : -0.7)) < 0.8;
                yield vein ? mix(0x9BE03A, 0xE4FF8A, cloud) : mix(rgb, 0x4F8F2A, 0.38 + 0.2 * cloud);
            }
            case WITHER -> mix(rgb, n < 0.14 ? 0x59505E : 0x17131A, n < 0.14 ? 0.9 : 0.62 + 0.2 * cloud);
            case FROST -> v < 0.34 + 0.22 * n + 0.1 * cloud ? mix(0xBFE6F7, 0xFFFFFF, n) : mix(rgb, 0x6FB2DC, 0.42);
            case FIRE -> { // tongues that lick up from the belly over charred hide
                int u = x / 2;
                double high = 0.3 + 0.26 * Math.sin(u * 0.55 + s.tick * 0.5) * Math.sin(u * 0.23 - s.tick * 0.31) + 0.22 * Quirks.hash(12, u / 2, 0, s.tick / 2);
                double in = (v - (1 - high)) / Math.max(0.05, high);
                yield in > 0.62 ? 0xFFE27A : in > 0.3 ? 0xFFAE35 : in > 0 ? 0xE8601A : Quirks.hash(12, u, y / 2, s.tick / 3) > 0.965 ? 0xFFB040 : mix(mix(rgb, 0x2A1410, 0.5), 0xC8401A, 0.3 * v);
            }
        };
    }

    // ---- bones -----------------------------------------------------------------------------------------------------

    private static void bones(Canvas c, State s, boolean whole, int seen) {
        if (whole) return;
        double step = (TO - FROM) / (double) s.bones;
        int line = BACK + 2;
        for (int x = FROM; x < TO; x++) for (int y = 0; y < 2; y++) c.dot(x, line + 2 + y, y == 0 ? BONE_DARK : BONE_DEEP); // the cord between them
        for (int i = 0; i < s.bones; i++) {
            double from = FROM + i * step;
            if (from + step < seen) continue;
            int ribs = step > 11 ? 2 : 1, wide = step > 9 ? 2 : 1;
            double deep = i < s.bones * 0.62 ? 1 : 1 - 0.75 * (i - s.bones * 0.62) / (s.bones * 0.38); // a cage in front, and short ones behind it
            for (int r = ribs * 2 - 1; r >= 0; r--) { // the far side's lie between the near ones, in the dark
                boolean near = r % 2 == 1 || ribs == 1 && r == 1;
                double at = from + step * (r + 0.6) / (ribs * 2.0);
                int top = line + 5, low = (int) Math.round(top + (FLANK - 1 - top) * deep * (near ? 1 : 0.9));
                for (int y = top; y < low; y++) {
                    double t = (y - top) / (double) (FLANK - 1 - top);
                    int out = (int) Math.round(at + Math.min(step * 0.3, 4.5) * Math.sin(Math.PI * (0.08 + 0.78 * t)));
                    for (int w = 0; w < wide; w++) c.dot(out + w, y, !near ? BONE_DEEP : w == wide - 1 && wide > 1 ? BONE_DARK : t > 0.8 ? BONE_DARK : t < 0.25 ? BONE_LIT : BONE);
                }
            }
            int a = (int) Math.round(from + step * 0.14), b = (int) Math.round(from + step * 0.86);
            for (int x = a; x < b; x++) for (int y = 0; y < 7; y++) { // a spool, thicker at its ends
                int end = Math.min(x - a, b - 1 - x);
                if (step > 7 && end > 1 && (y == 0 || y == 6) || end == 0 && step > 5 && (y == 0 || y == 6)) continue;
                c.dot(x, line - 1 + y, y <= 1 ? BONE_LIT : y >= 5 || x == b - 1 ? BONE_DARK : end > 1 && y == 4 ? BONE_DARK : BONE);
            }
            int mid = (a + b) / 2, rise = s.bones > 20 ? 2 : 3;
            if (mid > seen) for (int y = 0; y < rise; y++) for (int w = 0; w < Math.max(1, Math.min(4, step / 4)); w++) // its spine, which leans back
                c.dot(mid + w + y * 2 / 3, line - 1 - y, y == rise - 1 ? BONE_LIT : w == 0 ? BONE_LIT : BONE);
        }
        for (int i = 0, x = TO + 1; x < W - 3; i++) { // and the tail's, each smaller than the last
            int tall = Math.max(2, 6 - i * 3 / 4), y0 = line + 2 - tall / 2 + i / 5, wide = Math.max(2, 5 - i / 2);
            for (int dx = 0; dx < wide; dx++) for (int dy = 0; dy < tall; dy++) c.dot(x + dx, y0 + dy, dy == 0 ? BONE_LIT : dy == tall - 1 ? BONE_DARK : BONE);
            x += wide + 1;
        }
    }

    // ---- belly -----------------------------------------------------------------------------------------------------

    private static void belly(Canvas c, Coat coat, State s) {
        int[] skin = tones(mix(coat.paint.accent(), 0xE8D3AE, 0.45));
        double step = (TO - FROM) / (double) MORSELS;
        boolean starving = s.food <= 6;
        for (int x = FROM + 1; x < TO; x++) {
            int low = (int) Math.round(belly(s.food, x));
            for (int y = FLANK; y < low; y++) c.dot(x, y, y >= low - 2 ? (s.stored ? FAT[y == low - 1 ? 1 : 2] : skin[y == low - 1 ? 1 : 3]) : mix(0x2A1214, 0x451C1C, (y - FLANK) / (double) HANG), 255);
        }
        double k = 0.5 + 0.5 * Math.sin(s.tick * 0.42);
        if (s.would > s.food) for (int x = FROM + 1; x < TO; x++) // how the belly would hang with what is in hand
            for (int y = (int) Math.round(belly(s.food, x)), low = (int) Math.round(belly(s.would, x)); y < low; y++) c.dot(x, y, y == low - 1 ? skin[3] : 0x3A1818, (int) (120 + 110 * k));
        for (int i = 0; i < MORSELS; i++) {
            double have = Math.clamp(s.food - 2 * i, 0, 2), may = Math.clamp(s.would - 2 * i, 0, 2);
            double mid = FROM + (i + 0.5) * step;
            if (have > 0) morsel(c, mid, step, have, s.eaten.isEmpty() ? Food.PLANT : s.eaten.get(Math.min(i, s.eaten.size() - 1)), i, 255, s);
            if (may > have) { // what the food in hand would add, which comes and goes
                morsel(c, mid, step, may, s.offered == null ? Food.PLANT : s.offered, i, (int) (70 + 150 * k), s);
                if (have > 0) morsel(c, mid, step, have, s.eaten.isEmpty() ? Food.PLANT : s.eaten.get(Math.min(i, s.eaten.size() - 1)), i, 255, s);
            }
        }
        if (starving) for (int x = at(s.food / 20) + 6; x < TO - 8; x += 9) for (int y = FLANK + 1; y < FLANK + 3; y++) c.dot(x, y, 0x7A2A24); // it cramps where it is empty
    }

    private static void morsel(Canvas c, double mid, double step, double points, Food kind, int i, int alpha, State s) {
        int[] ink = switch (kind) { case PLANT -> PLANT; case MEAT -> MEAT; case ODD -> ODD; };
        double half = step * 0.5 - 2, from = mid - half, to = points > 1 ? mid + half : mid - 0.5;
        int y0 = FLANK + 1, tall = HANG - 4;
        for (int x = (int) Math.ceil(from); x < to; x++) for (int y = 0; y < tall; y++) {
            double u = (x - from) / (to - from), v = (y + 0.5) / tall, n = Quirks.hash(40 + i, x / 2, y / 2, kind.ordinal());
            int lump = (int) Math.floor((x - mid + half) / 6.5); // a heap of a few bites, each round on its own
            double lx = (x - mid + half) / 6.5 - lump - 0.5, rise = 1.4 * Quirks.hash(40 + i, lump, 3, kind.ordinal());
            if (y < rise + 2.6 * lx * lx * 2 - 0.4 || Math.min(u, 1 - u) * (to - from) < 1.5 && y == tall - 1) continue;
            double lit = 3.3 - 2.7 * v + 0.9 * (n - 0.5) - (Math.abs(lx) > 0.42 ? 1.1 : 0);
            if (kind == Food.PLANT && Math.abs(lx + (v - 0.5) * 0.5) < 0.09) lit = 3.6; // the rib of a leaf
            if (kind == Food.MEAT && Math.abs(v - 0.5 - 0.16 * Math.sin(x * 0.45 + i)) < 0.1) lit = 4; // its fat
            if (y < rise + 1.2 && lit < 3) lit = 3;
            c.dot(x, y0 + y, ink[(int) Math.clamp(Math.round(lit), 0, 4)], alpha);
        }
    }

    // ---- over it ---------------------------------------------------------------------------------------------------

    /** A dark line round the whole body, so that it stands out from any land behind it. */
    private static void outline(Canvas c) {
        boolean[] on = new boolean[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) on[y * W + x] = !c.bare(x, y);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            if (on[y * W + x]) continue;
            boolean by = x > 0 && on[y * W + x - 1] || x < W - 1 && on[y * W + x + 1] || y > 0 && on[(y - 1) * W + x] || y < H - 1 && on[(y + 1) * W + x];
            if (by) c.dot(x, y, LINE);
            else if (y > 1 && on[(y - 2) * W + x]) c.dot(x, y, LINE, 120); // and a soft shade under it
        }
    }

    private static void plates(Canvas c, State s) {
        double step = (TO - FROM - 10) / (double) PLATES;
        int n = Math.min(PLATES, s.armour.size());
        for (int i = n - 1; i >= 0; i--) { // each laps over the next, as they lie on a back
            Plate p = s.armour.get(i);
            boolean half = s.half && i == n - 1;
            double from = FROM + 8 + i * step, to = from + (half ? step * 0.55 : step + 3);
            plate(c, p, from, to, i);
        }
    }

    private static void plate(Canvas c, Plate p, double from, double to, int i) {
        int x0 = (int) Math.round(from), x1 = (int) Math.round(to), wide = x1 - x0, tall = 12, y0 = BACK - 4;
        int[] t = p.tones;
        for (int x = x0 - 1; x <= x1; x++) for (int y = -1; y <= tall; y++) {
            int dx = x - x0;
            double u = (dx + 0.5) / wide, arch = 2.2 * Math.pow(Math.abs(2 * u - 1), 3); // a back's round
            double foot = switch (p.style) {
                case LEATHER, HIDE -> tall - 1 - (p.style == Barding.Style.HIDE ? dx / 2 % 2 * 2 : 0);
                case CHAIN -> tall - 1 - dx / 2 % 2;
                case SHELL -> tall - 1 - 3 * Math.pow(Math.abs(2 * u - 1), 2);
                case GEM -> tall - 4 * Math.abs(2 * u - 1);
                default -> tall - 1 - (u > 0.86 || u < 0.08 ? 2 : 0);
            };
            boolean in = dx >= 0 && dx < wide && y >= Math.round(arch) && y < foot;
            if (!in) {
                boolean by = dx >= -1 && dx <= wide && y >= Math.round(arch) - 1 && y <= foot;
                if (by) c.dot(x, y0 + y, LINE);
                continue;
            }
            double v = (y - arch) / Math.max(1, foot - arch), lit = 4.4 - 3.4 * v - 0.8 * Math.max(0, u - 0.55);
            int top = (int) (y - Math.round(arch));
            switch (p.style) {
                case CHAIN -> lit = ((dx / 2 + y / 2) % 2 == 0 ? 4.2 : 1.6) - 1.2 * v;
                case LEATHER -> { if (y == (int) foot - 2 && dx % 4 < 2) lit = 5; }
                case HIDE -> { if (top == 4 || top == 5) { c.dot(x, y0 + y, dx / 2 % 3 == 0 ? 0xC8402C : dx / 2 % 3 == 1 ? 0xE9DDBF : 0x4A9AD0); continue; } }
                case GEM -> lit = (dx + y * 2) % 14 < 3 ? 4.6 : (dx + y * 2) % 14 < 9 ? 3.2 : 2.1;
                case DARK -> lit -= 0.6;
                case SHELL -> { if (Math.abs(u - 0.5) < 0.05 || Math.abs(v - 0.55) < 0.07) lit = 0.8; }
                default -> { if ((dx == 3 || dx == wide - 5) && top == 5) lit = 5; if ((dx == 3 || dx == wide - 5) && top == 6) lit = 0; }
            }
            if (top == 0) lit = 5;
            if (dx == wide - 1) lit = Math.min(lit, 1);
            int rgb = t[(int) Math.clamp(Math.round(lit), 0, 5)];
            if (p.worn) { // cracked, and a bite out of its edge
                double crack = Math.abs(dx - wide * 0.45 - 2.4 * Math.sin(y * 1.1 + i));
                if (crack < 0.9) rgb = LINE;
                if (y > foot - 4 && Math.abs(dx - wide * 0.72) < 2.6 - (foot - y) * 0.5) { c.dot(x, y0 + y, VOID); continue; }
            }
            c.dot(x, y0 + y, rgb);
        }
        if (p.style == Barding.Style.DARK || p.style == Barding.Style.GOLD) for (int k = 0; k < 4; k++) { // a horn, or a crown's tooth, on the ridge
            int x = x0 + wide / 2 - 1, w = k < 2 ? 2 : 1;
            for (int d = 0; d < w; d++) c.dot(x + d, y0 - 1 - k, t[k == 3 ? 5 : 4 - k / 2]);
        }
    }

    /** Health over the most: a skin of amber over the back. */
    private static void spare(Canvas c, State s) {
        int to = at(s.spare);
        for (int x = FROM + 4; x < to; x++) {
            for (int y = 0; y < 4; y++) {
                double n = Quirks.hash(61, x / 3, y, 1) + 0.25 * Math.sin(x * 0.2 + s.tick * 0.2);
                c.dot(x, FLANK - 7 + y, FAT[y == 0 ? 4 : n > 0.7 ? 3 : 2], y == 3 ? 150 : 225);
            }
        }
    }
}
