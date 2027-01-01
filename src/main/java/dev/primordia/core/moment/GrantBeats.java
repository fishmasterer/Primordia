package dev.primordia.core.moment;

import java.util.List;
import java.util.Map;

/**
 * The ten seconds after an apex is won over or beaten, in which its own move becomes the player's: it bows or lies there, its light
 * goes over to them, and they do its move. Places are counted from where the apex stands, z towards whoever it faces, and turn and
 * grow with the stage ({@link Stage}). The sounds in {@code tools/sounds/grants.py} are laid to the same beats.
 */
public final class GrantBeats {
    private GrantBeats() {}

    /** Seconds: its light sets out; the power lands and the move is made; the card comes; the end. */
    public static final double FLOWS = 2.6, LANDS = 5.6, CARD = 6.9, LENGTH = 10;
    /** Where the short version begins. */
    public static final double SHORT_FROM = 3.8;
    /** Most players who stand in one. */
    public static final int MOST = 4;

    /** Bright, middle and deep, RGB, and the colour of the card's edge. */
    public record Colours(int hot, int mid, int cold, int card) {}

    /**
     * How one apex's scene is laid out.
     * @param big    how large the apex was when the places were chosen; one drawn larger spreads them ({@link #grown})
     * @param friend where it stands from the player who makes its move, over x and z, and its and their yaw; then the same when beaten
     */
    private record Cast(double big, Colours helped, Colours fought, double[] friend, double[] beaten) {}

    private static final Map<String, Cast> CASTS = new java.util.HashMap<>(Map.of(
            "mire", new Cast(2, new Colours(0xF2FFB0, 0xA8E060, 0x4FA83C, 0xA8E060), new Colours(0xE4FF9A, 0x8ED04A, 0x2E8A50, 0x8ED04A),
                    new double[]{2.8, -5.1, 16, 38}, new double[]{1.7, -5.7, -24, -66}),
            "ravager", new Cast(2, new Colours(0xFFF0B0, 0xFFC060, 0xE8803A, 0xFFC060), new Colours(0xFFD890, 0xFF6A30, 0xB82A18, 0xFF7A3A),
                    new double[]{4.2, -2.1, 12, -8}, new double[]{3.4, -5.4, -4, -62}),
            "scree", new Cast(1.55, new Colours(0xFFF0C0, 0xFFB850, 0xE08A30, 0xFFB850), new Colours(0xFFE0A0, 0xFF9A22, 0xB0561A, 0xFF9A22),
                    new double[]{4.1, -2.6, 14, -16}, new double[]{3.1, -6.6, -8, 26}),
            "wreck", new Cast(1.5, new Colours(0xC4FFF6, 0x58E4E0, 0x1C9CC4, 0x6FE8F0), new Colours(0xD0FFF8, 0x46D8E0, 0x1C6AA0, 0x46D8E0),
                    new double[]{4.1, -4.6, 10, -26}, new double[]{2.9, -6.4, -4, -14})));

    static {
        CASTS.put("mantis", new Cast(2, new Colours(0xFFF6B0, 0xF4CC4A, 0x9AA83A, 0xF4CC4A), new Colours(0xFFF0A0, 0xE8B82E, 0xA85A1E, 0xE8B82E),
                new double[]{3.8, -4.4, 14, 6}, new double[]{3.2, -5.6, -8, -56}));
        CASTS.put("hart", new Cast(2, new Colours(0xF0FFC0, 0x9CDC62, 0x3F8A48, 0x9CDC62), new Colours(0xE8FFB0, 0x7CC24A, 0x6A4A26, 0x8CD05A),
                new double[]{4, -3.6, 12, 30}, new double[]{3.2, -5.8, -10, -60}));
        CASTS.put("sun", new Cast(2, new Colours(0xFFF4C0, 0xFFC24A, 0xE87A2A, 0xFFC24A), new Colours(0xFFE69A, 0xFF7A2A, 0xC2301A, 0xFF8A3A),
                new double[]{3.8, -4, 12, 4}, new double[]{3.2, -5.6, -8, -70}));
        CASTS.put("dune", new Cast(2, new Colours(0xFFF2C4, 0xF0B860, 0xB8702E, 0xF0B860), new Colours(0xFFE2A0, 0xF08A2E, 0x8A2E1A, 0xF0983A),
                new double[]{4.1, -3.4, 12, 14}, new double[]{2.8, -6, -10, -58}));
        CASTS.put("colossus", new Cast(2, new Colours(0xFFFFFF, 0xB4E4FF, 0x5A9CE0, 0xB4E4FF), new Colours(0xF4FCFF, 0x86CCF8, 0x3A6AC0, 0x86CCF8),
                new double[]{4.4, -3.4, 10, 24}, new double[]{3.4, -6.2, -8, -58}));
        CASTS.put("stalker", new Cast(2, new Colours(0xE8FFB4, 0x7EDC5A, 0x2A8A52, 0x7EDC5A), new Colours(0xDCFF9A, 0x58C04A, 0x1A5E3C, 0x6AD05A),
                new double[]{4, -3.2, 14, 26}, new double[]{3.2, -5.6, -10, -40}));
        CASTS.put("bellow", new Cast(2, new Colours(0xE8F8FF, 0x8CC8F0, 0x5A5AC0, 0x9CD0F4), new Colours(0xE0D4FF, 0x8A6AD8, 0x2E2458, 0x9C80E4),
                new double[]{4.2, -2.8, 12, 20}, new double[]{3.2, -5.8, -8, -30}));
        CASTS.put("elder", new Cast(2, new Colours(0xE4FFFA, 0x7CE8D8, 0x2A9CC4, 0x7CE8D8), new Colours(0xDCFFFF, 0x4CC4E8, 0x1C4CA8, 0x5CCCEC),
                new double[]{4.2, -3.8, 12, 0}, new double[]{3.4, -6, -8, -30}));
        CASTS.put("ribwalker", new Cast(2, new Colours(0xE6FFFF, 0x7CE4EC, 0x2A8C9C, 0x7CE4EC), new Colours(0xE0FFFC, 0x50D0DC, 0x3A3A48, 0x60D8E4),
                new double[]{4.2, -3.2, 12, 24}, new double[]{3.2, -5.8, -8, -54}));
    }

    public static boolean known(String body) { return CASTS.containsKey(body); }

    public static Colours colours(String body, boolean friend) { return friend ? CASTS.get(body).helped : CASTS.get(body).fought; }

    /** How much further apart everything stands for an apex drawn this large. */
    public static double grown(String body, double size) { return Math.clamp(size / CASTS.get(body).big * 1.12, 1, 1.8); }

    /** The apex behind the one who makes its move: x and z from them, and its yaw and theirs from the stage's. */
    public static double[] beside(String body, boolean friend) { return friend ? CASTS.get(body).friend : CASTS.get(body).beaten; }

    /**
     * Where one that was beaten lies, over x and z, and its yaw from the stage's: across the picture, with its face to the view. One with great
     * antlers or blades lies further from the player, who would be hidden behind them.
     */
    public static double[] lies(String body) {
        return switch (body) {
            case "hart" -> new double[]{1.4, -1.8, -65};
            case "mantis" -> new double[]{1.7, -2.1, -65};
            default -> new double[]{0, 0, -65};
        };
    }

    private static final double[][][] MARKS = {{{0, 4.9}}, {{-1.8, 5}, {1.8, 5}}, {{-3.1, 4.8}, {0, 5.7}, {3.1, 4.8}}, {{-4, 4.6}, {-1.5, 5.9}, {1.6, 5.9}, {4.1, 4.6}}};

    /** Where each of so many players stands. */
    public static double[][] marks(int players) { return MARKS[Math.clamp(players, 1, MOST) - 1]; }

    /** Where in the world the stage is, which way it faces (Minecraft's yaw) and how much it is grown. */
    public record Stage(double x, double y, double z, double yaw, double grown) {
        public double[] at(double lx, double ly, double lz) {
            double a = Math.toRadians(yaw), s = Math.sin(a), c = Math.cos(a);
            return new double[]{x + (c * lx - s * lz) * grown, y + ly * grown, z + (s * lx + c * lz) * grown};
        }

        /** Which way one looks from a place on it to another, in the world's yaw. */
        public double facing(double[] from, double[] to) { return yaw + Math.toDegrees(Math.atan2(-(to[0] - from[0]), to[1] - from[1])); }
    }

    /** Where the view stands and looks, and how wide: numbers on the stage. */
    record Shot(double[] eye, double[] to, double fov) {}

    /** @param t seconds; @param mark where the one who watches stands; @param players how many are given it together */
    static Shot shot(boolean friend, double[] mark, int players, double t) {
        if (t < FLOWS) return friend ? new Shot(new double[]{6.8, 1.7, 6.4}, new double[]{-0.6, 1.5, 0.9}, 44) : new Shot(new double[]{5.8, 1.6, 6.2}, new double[]{-0.4, 1.1, 1.4}, 46);
        if (t < LANDS) return players > 1 ? new Shot(new double[]{0.6, 2.5, 14.2}, new double[]{0.1, 1.75, 2}, 45)
                : new Shot(new double[]{6.9, 1.6, 6.2}, new double[]{-0.3, friend ? 1.75 : 1.45, 1.9}, 45);
        return friend ? new Shot(new double[]{mark[0] + 1.6, 1.4, mark[1] + 7.9}, new double[]{mark[0] + 1.3, 1.35, mark[1] - 2.2}, 46)
                : new Shot(new double[]{mark[0] + 2, 1.5, mark[1] + 8.4}, new double[]{mark[0] + 1.7, 1.65, mark[1] - 2.5}, 52);
    }

    /** What the screen shows. Every shot creeps in a little; the last one starts with the blow, so it shakes. */
    public static View view(Stage at, boolean friend, double[] mark, int players, double t, double from) {
        Shot s = shot(friend, mark, players, t);
        double start = t < FLOWS ? 0 : t < LANDS ? FLOWS : LANDS, in = 0.05 * Ease.line(start, t < FLOWS ? FLOWS : t < LANDS ? LANDS : LENGTH, t);
        // The blow throws the view back a hand's breadth, and it settles.
        if (t >= LANDS) in += 0.07 * (1 - Ease.out(LANDS, LANDS + 0.9, t)) * (t - LANDS < 0.06 ? 0 : 1);
        double[] eye = s.eye.clone();
        for (int i = 0; i < 3; i++) eye[i] += (s.to[i] - eye[i]) * in;
        double black = Math.max(1 - Ease.soft(from, from + 0.5, t), Ease.soft(LENGTH - 0.45, LENGTH - 0.1, t));
        double shake = t >= LANDS ? 1.6 * Math.exp(-(t - LANDS) * 4.5) : 0.14 * Ease.in(FLOWS, LANDS, t);
        return View.at(at.at(eye[0], eye[1], eye[2]), at.at(s.to[0], s.to[1], s.to[2]), s.fov).outside().bars(1).faded(black, 0).shaken(shake);
    }

    /** How dark the land goes round the light, 0 to 1. */
    public static double dim(boolean friend, double t) { return dim("", friend, t); }

    /** The Nightbellow's is darker: that is its move. */
    public static double dim(String body, boolean friend, double t) {
        if (body.equals("bellow") && t >= LANDS) return friend ? 0.26 : 0.36 + 0.14 * Ease.soft(LANDS, LANDS + 0.6, t);
        double k = friend ? 0.12 + 0.2 * Ease.soft(FLOWS - 0.3, FLOWS + 0.8, t) : 0.34 + 0.18 * Ease.soft(FLOWS - 0.3, FLOWS + 0.8, t);
        return t < LANDS ? k : friend ? 0.1 : 0.42;
    }

    // ---- where in an arena ------------------------------------------------------------------------------------------------

    /** The ground a stage is looked for on. */
    public interface Ground {
        /** The height one stands at there, or NaN where one can't. */
        double top(int x, int z);

        /** Whether nothing is in the way there. */
        boolean open(double x, double y, double z);
    }

    /** Where feet have to be. */
    private static final double[][] FEET = {{0, 0}, {1.6, 0}, {-1.6, 0}, {0, 1.8}, {0, -1.8}, {0, 4.9}, {0, 3.4}, {-1.5, 4.9}, {1.5, 4.9}, {2.8, 0}, {4.1, 2.4}, {3, -1.4}, {-3.1, 4.8}, {3.1, 4.8}, {0, 7}, {2, 8}, {0, 4.1}, {1, 5.8}, {-1, 4.1}, {2.6, 5.4}, {4, 5.6}};
    /** What has to be seen in a scene, before and after the move: middle and half sizes over x and z, and how high, on the stage. */
    private record Seen(double x, double z, double rx, double rz, double high) {}

    private static final Map<String, double[][]> SIGHTS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Every place on the stage, half a block apart, that has to be empty: all that is between each view and those it shows, and where their bodies
     * are. A cactus is one block wide, so a few lines here and there would miss it. Those right before a view come first, with a 1 behind them.
     */
    public static double[][] sight(String body, boolean friend, int players) {
        return SIGHTS.computeIfAbsent(body + friend + Math.clamp(players, 1, MOST), k -> {
            java.util.Set<List<Integer>> near = new java.util.LinkedHashSet<>(), far = new java.util.LinkedHashSet<>();
            double[][] marks = marks(players);
            double[] lies = friend ? new double[3] : lies(body);
            for (double[] mark : marks) for (double t : new double[]{0, FLOWS, LANDS}) {
                List<Seen> seen = new java.util.ArrayList<>();
                if (t < LANDS) {
                    for (double[] m : marks) seen.add(new Seen(m[0], m[1], 1, 1.1, 2.2));
                    seen.add(new Seen(lies[0], lies[1], 2.1, 1.9, 2.6));
                } else {
                    double[] b = beside(body, friend);
                    seen.add(new Seen(mark[0], mark[1], 1, 1.1, 2.2));
                    seen.add(new Seen(mark[0] + b[0], mark[1] + b[1], 1.6, 1.5, 3.2));
                    seen.add(new Seen(mark[0] + b[0] / 2, mark[1] + b[1] / 2, 1.4, 1, 1.6)); // foes, and what the move does
                }
                double[] eye = shot(friend, mark, players, t).eye;
                for (Seen s : seen) for (double x = -1; x <= 1.01; x += 0.25) for (double z = -1; z <= 1.01; z += 0.25) for (double y = 0.7; y <= s.high; y += 0.5) {
                    double[] to = {s.x + x * s.rx, y, s.z + z * s.rz};
                    double long_ = Math.hypot(to[0] - eye[0], to[2] - eye[2]);
                    for (double u = 0; u <= 1; u += 0.35 / long_) {
                        List<Integer> at = new java.util.ArrayList<>(3);
                        for (int i = 0; i < 3; i++) at.add((int) Math.round(2 * (eye[i] + (to[i] - eye[i]) * u)));
                        (u * long_ < 2.5 ? near : far).add(at);
                    }
                }
            }
            far.removeAll(near);
            List<List<Integer>> rest = new java.util.ArrayList<>(far);
            java.util.Collections.shuffle(rest, new java.util.Random(7)); // so that a bad place is soon known to be one
            List<double[]> out = new java.util.ArrayList<>();
            for (var a : near) out.add(new double[]{a.get(0) / 2.0, a.get(1) / 2.0, a.get(2) / 2.0, 1});
            for (var a : rest) out.add(new double[]{a.get(0) / 2.0, a.get(1) / 2.0, a.get(2) / 2.0, 0});
            return out.toArray(new double[0][]);
        });
    }

    /**
     * The best place for one within {@code far} of here: flat, with nothing before the view, and near. Null if nowhere will do; the best of what
     * there is comes with how bad it is in {@code cost[0]}.
     * @param sight what has to be empty ({@link #sight})
     */
    public static Stage find(Ground g, double[][] sight, double x, double z, double cx, double cz, double far, double grown, double[] cost) {
        Stage best = null;
        double least = 400;
        for (int dx = -36; dx <= 36; dx += 2) for (int dz = -36; dz <= 36; dz += 2) {
            double sx = Math.floor(x) + dx + 0.5, sz = Math.floor(z) + dz + 0.5, away = 0.1 * Math.hypot(dx, dz);
            if (Math.hypot(sx - cx, sz - cz) > far || away >= least) continue;
            double y = g.top((int) Math.floor(sx), (int) Math.floor(sz));
            if (Double.isNaN(y)) continue;
            for (int turn = 0; turn < 360; turn += 15) {
                Stage s = new Stage(sx, y, sz, turn, grown);
                double bad = away;
                for (int i = 0; i < FEET.length && bad < least; i++) {
                    double[] p = s.at(FEET[i][0], 0, FEET[i][1]);
                    double h = g.top((int) Math.floor(p[0]), (int) Math.floor(p[2]));
                    bad += Double.isNaN(h) ? 9 : Math.min(9, 2 * Math.abs(h - y) * Math.max(1, Math.abs(h - y)));
                }
                for (int i = 0; i < sight.length && bad < least; i++) {
                    double[] p = s.at(sight[i][0], sight[i][1], sight[i][2]);
                    if (!g.open(p[0], p[1], p[2])) bad += sight[i][3] > 0 ? 6 : 2; // right before the view is worst
                }
                if (bad < least) {
                    least = bad;
                    best = s;
                }
            }
        }
        cost[0] = least;
        return best;
    }
}
