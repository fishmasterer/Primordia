package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.LandForm;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A planet's real ground from edge to edge, small enough to send: how high it stands and what it is made of, one
 * spot in every {@code 2 * half / WIDE} blocks. Its ball in the Deep is drawn from it, so the canyon seen from space is
 * the canyon a ship comes down beside. It is laid on the ball as {@link SystemLayout#ground} has it. Pure, and slow
 * enough (tens of milliseconds, seconds for a {@link BallSurvey world the game makes}) to be made away from the game's
 * own thread.
 */
public final class BallMap {
    /** Spots round the ball, and from pole to pole. */
    public static final int WIDE = 128, TALL = 64;
    /** The most kinds of ground told apart. */
    public static final int KINDS = 8;
    /** Land that rises less than this from end to end, in blocks, looks as flat as it is. */
    private static final double LEAST = 60;
    /** The share of the way round, at each side, over which the map's two ends are worked into each other. */
    static final double SEAM = 0.07;

    /** How high each spot stands, 0 to 255, row by row from the north. */
    private final byte[] heights;
    /** Which of {@link #colours} each spot is. */
    private final byte[] kinds;
    private final int[] colours;
    /** The two as they are drawn: broad shapes, with the specks and small bumps smoothed out of them. */
    private final double[] smooth;
    private final byte[] broad;
    /** The sea's height as {@link #heights} count it; under 0 for no sea. */
    private final double sea;
    /** The heights few spots are below and above, and the mean one. */
    private final double low, top, mean;
    private final int hash;

    private BallMap(byte[] heights, byte[] kinds, int[] colours, double sea) {
        this.heights = heights;
        this.kinds = kinds;
        this.colours = colours;
        this.sea = sea;
        smooth = smoothed(heights);
        broad = broadened(broadened(kinds, colours.length), colours.length);
        // Rows near a pole are shorter, so their spots count for less.
        double[] many = spread();
        low = at(many, 0.02);
        top = at(many, 0.985);
        double sum = 0;
        for (int i = 0; i < 256; i++) sum += i * many[i];
        mean = sum;
        hash = (Arrays.hashCode(heights) * 31 + Arrays.hashCode(kinds)) * 31 + Arrays.hashCode(colours);
    }

    private static int row(int j) { return Math.max(0, Math.min(TALL - 1, j)); }

    private static double[] smoothed(byte[] heights) {
        double[] now = new double[heights.length];
        for (int i = 0; i < now.length; i++) now[i] = heights[i] & 255;
        for (int pass = 0; pass < 2; pass++) {
            double[] next = new double[now.length];
            for (int j = 0; j < TALL; j++) for (int i = 0; i < WIDE; i++) {
                double sum = 0;
                for (int b = -1; b <= 1; b++) for (int a = -1; a <= 1; a++) sum += now[row(j + b) * WIDE + Math.floorMod(i + a, WIDE)];
                next[j * WIDE + i] = sum / 9;
            }
            now = next;
        }
        return now;
    }

    /** Each spot made of what most of the ground round it is made of. */
    private static byte[] broadened(byte[] kinds, int most) {
        byte[] out = new byte[kinds.length];
        for (int j = 0; j < TALL; j++) for (int i = 0; i < WIDE; i++) {
            int[] many = new int[most];
            for (int b = -2; b <= 2; b++) for (int a = -2; a <= 2; a++) many[kinds[row(j + b) * WIDE + Math.floorMod(i + a, WIDE)]]++;
            int best = kinds[j * WIDE + i];
            for (int k = 0; k < most; k++) if (many[k] > many[best]) best = k;
            out[j * WIDE + i] = (byte) best;
        }
        return out;
    }

    /** The share of the ball at each height. */
    private double[] spread() {
        double[] many = new double[256];
        double all = 0;
        for (int j = 0; j < TALL; j++) {
            double w = Math.cos(((j + 0.5) / TALL - 0.5) * Math.PI);
            all += w * WIDE;
            for (int i = 0; i < WIDE; i++) many[(int) smooth[j * WIDE + i]] += w;
        }
        for (int i = 0; i < 256; i++) many[i] /= all;
        return many;
    }

    private static double at(double[] many, double share) {
        double sum = 0;
        for (int i = 0; i < 256; i++) if ((sum += many[i]) >= share) return i;
        return 255;
    }

    /**
     * A planet's map, or empty where its ground is not its own to work out.
     *
     * @param colour a block's colour from afar, by region (0 for the planet's own ground) and id
     */
    public static Optional<BallMap> of(PlanetRecipe r, Colours colour) {
        if (r.script().land() == null) return Optional.empty();
        Ground ground = new Ground(r.script());
        DressingField dress = new DressingField(ground.field());
        double half = SystemLayout.half(PlanetRecipe.EDGE);
        boolean dry = BallLooks.dry(r);
        // Towers and pits are narrower than a spot of the map: each takes the one of a few places in it that stands out most.
        LandForm.Kind form = r.script().land().form().kind();
        boolean narrow = form == LandForm.Kind.NEEDLES || form == LandForm.Kind.MAZE || form == LandForm.Kind.SINKS;
        double[] h = new double[WIDE * TALL];
        String[] tops = new String[WIDE * TALL];
        Map<String, Integer> many = new HashMap<>();
        for (int j = 0; j < TALL; j++) for (int i = 0; i < WIDE; i++) {
            double u = (i + 0.5) / WIDE, x = (u * 2 - 1) * half, z = ((j + 0.5) / TALL * 2 - 1) * half;
            // Past one end of the map lies more land: the ends are worked into each other there, so they meet on the ball.
            double near = Math.min(u, 1 - u), over = near < SEAM ? 0.5 * (1 - near / SEAM) : 0;
            double here = height(ground, x, z, narrow, r.script().land().mid());
            if (over > 0) {
                double there = u < 0.5 ? x + 2 * half : x - 2 * half;
                here += (height(ground, there, z, narrow, r.script().land().mid()) - here) * over;
                if (Grain.unit(i * 7919L + j * 104729L + r.seed()) < over) x = there;
            }
            h[j * WIDE + i] = here;
            int bx = (int) Math.round(x), bz = (int) Math.round(z);
            double own = ground.height(bx, bz);
            var s = dress.surface(bx, bz, own, ground.slope(bx, bz));
            String block = s.top().equals(Dressing.BANDS) ? dress.band(s.region(), bx, (int) own, bz) : s.top();
            if (block.isEmpty()) block = r.palette().surface();
            String key = s.region() + " " + block;
            tops[j * WIDE + i] = key;
            if (dry || here >= r.seaLevel()) many.merge(key, 1, Integer::sum);
        }
        List<String> most = common(many);
        if (most.isEmpty()) most = List.of("0 " + r.palette().surface()); // all sea
        int[] colours = most.stream().mapToInt(k -> colour.of(Integer.parseInt(k.substring(0, k.indexOf(' '))), k.substring(k.indexOf(' ') + 1))).toArray();
        List<String> known = most;
        return Optional.of(of(h, i -> known.indexOf(tops[i]), colours, dry ? Double.NaN : r.seaLevel()));
    }

    /** The {@link #KINDS} commonest, the commonest first. */
    static <K extends Comparable<K>> List<K> common(Map<K, Integer> many) {
        return many.entrySet().stream().sorted(Comparator.comparingInt((Map.Entry<K, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey))
                .limit(KINDS).map(Map.Entry::getKey).toList();
    }

    /**
     * A map of heights in blocks.
     *
     * @param kind which of the colours each spot is, or under 0 for one too rare to have its own
     * @param sea  the sea's level, or NaN for none
     */
    static BallMap of(double[] h, java.util.function.IntUnaryOperator kind, int[] colours, double sea) {
        double[] sorted = h.clone();
        Arrays.sort(sorted);
        double from = sorted[0], to = sorted[sorted.length - 1], want = Math.max(LEAST, to - from);
        from -= (want - (to - from)) / 2;
        byte[] heights = new byte[h.length], kinds = new byte[h.length];
        for (int i = 0; i < h.length; i++) {
            heights[i] = (byte) (int) Math.max(0, Math.min(255, Math.round((h[i] - from) / want * 255)));
            kinds[i] = (byte) Math.max(0, kind.applyAsInt(i));
        }
        return new BallMap(heights, kinds, colours, Double.isNaN(sea) ? -1 : Math.max(0, Math.min(255, (sea - 0.5 - from) / want * 255)));
    }

    /** A block's colour from afar in a region of the planet. */
    @FunctionalInterface
    public interface Colours {
        int of(int region, String block);
    }

    private static double height(Ground g, double x, double z, boolean narrow, double mid) {
        double best = g.height((int) Math.round(x), (int) Math.round(z));
        if (narrow) for (int k = 0; k < 3; k++) {
            double h = g.height((int) Math.round(x + (k - 1) * 5), (int) Math.round(z + (k == 1 ? 9 : -6)));
            if (Math.abs(h - mid) > Math.abs(best - mid)) best = h;
        }
        return best;
    }

    /** The share of the ball under the sea. */
    public double seaShare() {
        double[] many = spread();
        double sum = 0;
        for (int i = 0; i < sea; i++) sum += many[i];
        return sum;
    }

    /** The same ground with this share of it under water. */
    BallMap flooded(double share) {
        return new BallMap(heights, kinds, colours, share <= 0 ? -1 : at(spread(), share) + 0.5);
    }

    /** The same ground in other colours. */
    BallMap painted(java.util.function.IntUnaryOperator paint) {
        return new BallMap(heights, kinds, Arrays.stream(colours).map(paint).toArray(), sea);
    }

    /** Whether a way out from the ball's middle meets it over its sea. */
    public boolean wet(double[] way) {
        return height(Math.atan2(way[2], way[0]) / (2 * Math.PI) + 0.5, 0.5 - Math.asin(Math.max(-1, Math.min(1, way[1]))) / Math.PI) < sea;
    }

    /** The same ground is the same map, so a planet told of twice isn't drawn afresh. */
    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof BallMap m && hash == m.hash && sea == m.sea && Arrays.equals(colours, m.colours) && Arrays.equals(heights, m.heights) && Arrays.equals(kinds, m.kinds);
    }

    @Override
    public int hashCode() { return hash; }

    double sea() { return sea; }

    double low() { return low; }

    double top() { return top; }

    double mean() { return mean; }

    /** How high the land stands, {@code u} of the way round and {@code v} of the way from the north pole, 0 to 1 each. */
    double height(double u, double v) {
        double x = u * WIDE - 0.5, y = Math.max(0, Math.min(TALL - 1, v * TALL - 0.5));
        int i = (int) Math.floor(x), j = (int) y;
        double fx = x - i, fy = y - j;
        return (spot(i, j) * (1 - fx) + spot(i + 1, j) * fx) * (1 - fy) + (spot(i, j + 1) * (1 - fx) + spot(i + 1, j + 1) * fx) * fy;
    }

    private double spot(int i, int j) {
        return smooth[Math.min(TALL - 1, j) * WIDE + Math.floorMod(i, WIDE)];
    }

    /** What the ground there is made of, as its colour. */
    int colour(double u, double v) {
        return colours[broad[Math.max(0, Math.min(TALL - 1, (int) (v * TALL))) * WIDE + Math.floorMod((int) Math.floor(u * WIDE), WIDE)]];
    }

    // ---- as the server sends it -------------------------------------------------------------------------------

    /** The sea's height (two bytes), how many colours, the colours, the heights, and the kinds of ground two to a byte. */
    public byte[] pack() {
        byte[] out = new byte[3 + colours.length * 3 + heights.length + kinds.length / 2];
        int s = sea < 0 ? 0xFFFF : (int) Math.round(sea * 100), at = 0;
        out[at++] = (byte) (s >> 8);
        out[at++] = (byte) s;
        out[at++] = (byte) colours.length;
        for (int c : colours) for (int k = 16; k >= 0; k -= 8) out[at++] = (byte) (c >> k);
        System.arraycopy(heights, 0, out, at, heights.length);
        at += heights.length;
        for (int i = 0; i < kinds.length; i += 2) out[at++] = (byte) (kinds[i] | kinds[i + 1] << 4);
        return out;
    }

    /** What {@link #pack} made, or empty for anything else. */
    public static Optional<BallMap> unpack(byte[] a) {
        int spots = WIDE * TALL;
        if (a.length < 6 || a[2] < 1 || a[2] > KINDS || a.length != 3 + a[2] * 3 + spots + spots / 2) return Optional.empty();
        int s = (a[0] & 255) << 8 | a[1] & 255, at = 3;
        int[] colours = new int[a[2]];
        for (int i = 0; i < colours.length; i++, at += 3) colours[i] = (a[at] & 255) << 16 | (a[at + 1] & 255) << 8 | a[at + 2] & 255;
        byte[] heights = Arrays.copyOfRange(a, at, at += spots), kinds = new byte[spots];
        for (int i = 0; i < spots; i += 2) {
            byte two = a[at++];
            kinds[i] = (byte) Math.min(colours.length - 1, two & 15);
            kinds[i + 1] = (byte) Math.min(colours.length - 1, two >> 4 & 15);
        }
        return Optional.of(new BallMap(heights, kinds, colours, s == 0xFFFF ? -1 : s / 100.0));
    }
}
