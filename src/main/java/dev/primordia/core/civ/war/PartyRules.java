package dev.primordia.core.civ.war;

import java.util.List;

/** How a {@link Party} travels: as fast as its slowest troop, after its leader or home. */
public final class PartyRules {
    private PartyRules() {}

    /** The most full squads' worth of troops a rival city sends out together. */
    public static final int MOST = 25;
    /** Its place moves this often, in ticks. */
    public static final int STEP = 40;
    /** Blocks a second a party of plain troops makes: a player's walk, and faster while its leader is ahead. */
    public static final double WALK = 4.3, HURRY = 1.3;
    /** It has caught up with its leader this near, and hurries from the second on. */
    public static final int CLOSE = 5, BEHIND = 12;
    /** It is with its leader within this many blocks: near enough to fight beside them. */
    public static final int WITH = 64;
    /** Squads set out and come in this near their town's Hall. */
    public static final int GATE = 96, ARRIVED = 24;
    /** Ticks a party waits for a leader who has left the game before it goes home. */
    public static final int PATIENCE = 5 * 60 * 20;

    /** How fast one of these goes by themselves, a plain troop's walk being 1. */
    public static double pace(Squad s) {
        return s.troop().map(t -> t.role().speed()).orElse(1.0);
    }

    /** How fast these go together: as fast as the slowest of them, and the slower the more they are. */
    public static double pace(List<Squad> squads) {
        return squads.stream().filter(s -> s.size() > 0).mapToDouble(PartyRules::pace).min().orElse(1) * crowd(squads.stream().mapToInt(Squad::size).sum());
    }

    /** What so many in one column do to its pace, as in Bannerlord: 100 are 15 in a hundred slower than a few. */
    public static double crowd(int troops) {
        return Math.pow(200.0 / (200 + troops), 0.4);
    }

    /** What a pace is called. */
    public enum Gait { SLOW, STEADY, FAST }

    public static Gait gait(List<Squad> squads) {
        double pace = pace(squads);
        return pace < 0.9 ? Gait.SLOW : pace <= 1.05 ? Gait.STEADY : Gait.FAST;
    }

    /** Where it is after one step towards a place, stopping {@code short} of it. */
    public static Party step(Party p, double pace, double tx, double tz, double shortOf) {
        return step(p, pace, tx, tz, shortOf, true);
    }

    /** The same for one that may not {@code hurry} after anybody. */
    public static Party step(Party p, double pace, double tx, double tz, double shortOf, boolean hurry) {
        double far = p.from(tx, tz);
        double go = Math.min(far - shortOf, WALK * (hurry && far > BEHIND ? HURRY : 1) * pace * STEP / 20);
        return go <= 0 ? p : p.at(p.x() + (tx - p.x()) * go / far, p.z() + (tz - p.z()) * go / far);
    }

    /** Blocks a second a rival's army makes on its own march: a troop's walk, so that whoever runs gets away from it. */
    public static double march(List<Squad> squads) {
        return WALK * pace(squads);
    }

    /** The ways it tries, in turns off the straight one: always round the same side first, so that it never walks to and fro. */
    private static final double[] ROUND = {0, Math.PI / 4, Math.PI / 2, Math.PI * 3 / 4, -Math.PI / 4, -Math.PI / 2, -Math.PI * 3 / 4};

    /**
     * Where a march of {@code go} blocks from one place towards another ends, going round what {@code shut} says: straight on
     * where every way is shut.
     */
    public static double[] round(double x, double z, double tx, double tz, double go, java.util.function.BiPredicate<Double, Double> shut) {
        double far = Math.hypot(tx - x, tz - z);
        if (far <= go) return new double[]{tx, tz};
        double way = Math.atan2(tz - z, tx - x);
        for (double turn : ROUND) {
            double nx = x + Math.cos(way + turn) * go, nz = z + Math.sin(way + turn) * go;
            if (!shut.test(nx, nz)) return new double[]{nx, nz};
        }
        return new double[]{x + Math.cos(way) * go, z + Math.sin(way) * go};
    }

    /** Which squads a city sends to bring this many: its strongest, never more troops than {@link #MOST} full ones have, and one stays at home if it has two. */
    public static List<Squad> sent(List<Squad> garrison, int want, long day) {
        List<Squad> fit = garrison.stream().filter(s -> s.fit(day) > 0)
                .sorted(java.util.Comparator.comparing(Squad::rank).reversed().thenComparing(s -> -s.fit(day))).toList();
        List<Squad> out = new java.util.ArrayList<>();
        int have = 0;
        for (Squad s : fit) {
            if (have >= want || out.size() >= Math.max(1, garrison.size() - 1)) break;
            if (!out.isEmpty() && have + s.fit(day) > MOST * SquadTuning.now().size()) continue;
            out.add(s);
            have += s.fit(day);
        }
        return out;
    }

    /** Whether it is close enough to its leader to fight with them. */
    public static boolean with(Party p, double x, double z) {
        return p.state() != Party.State.HOME && p.from(x, z) <= WITH;
    }
}
