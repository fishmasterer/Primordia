package dev.primordia.core.voyage;

import dev.primordia.core.voyage.Climate.Gauge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The marks fighting and tools leave on one planet's climate ({@link SideEffect}). Hits add up here through the day,
 * and at dawn the whole points of the sum move the gauges; what is left over waits. Spore has no limit on this. Ours
 * keeps any one team to {@link #CAP} points a gauge a day and a planet to {@link #PLANET_CAP}, and off a gauge that
 * another team's colony depends on. Pure.
 */
public final class Marks {
    /** The most one team may move one gauge in a day, in points. */
    public static final double CAP = 2;
    /** The most all teams together may move one gauge of a planet in a day, in points. */
    public static final double PLANET_CAP = 4;
    private static final int GAUGES = Gauge.values().length;

    /** What has been done and not yet laid on the gauges, by {@link Gauge}. */
    private final double[] owed = new double[GAUGES];
    /** What each team has done since the last dawn. */
    private final Map<UUID, double[]> today = new LinkedHashMap<>();
    /** What the last dawn laid on the gauges, for the colony's screen. */
    private int[] last = new int[GAUGES];

    /**
     * A team's shot landed.
     *
     * @param spared whether another team lives here whose work this one may not undo ({@link Climate#spares}): then
     *               nothing moves a gauge away from the middle
     * @param shared whether another team lives here at all: then nothing brings its water past {@link WaterRules#FLOOD}, war or not
     * @return whether anything was added
     */
    public boolean add(UUID team, SideEffect.Change by, Climate now, boolean spared, boolean shared) {
        boolean any = false;
        for (Gauge g : Gauge.values()) {
            double d = by.of(g);
            if (d == 0) continue;
            double from = now.gauge(g) + owed[g.ordinal()] - Climate.BEST;
            if (spared) {
                if (d * from >= 0) continue; // on from the middle, or away from it
                d = Math.copySign(Math.min(Math.abs(d), Math.abs(from)), d);
            }
            if (shared && g == Gauge.WATER && d > 0) {
                d = Math.min(d, WaterRules.FLOOD - now.water() - owed[g.ordinal()]);
                if (d <= 0) continue;
            }
            double[] sum = today.computeIfAbsent(team, t -> new double[GAUGES]);
            double was = sum[g.ordinal()], to = Math.max(-CAP, Math.min(CAP, was + d));
            double all = 0;
            for (double[] t : today.values()) all += t[g.ordinal()];
            to = was + Math.max(-PLANET_CAP - all, Math.min(PLANET_CAP - all, to - was));
            if (to == was) continue;
            sum[g.ordinal()] = to;
            owed[g.ordinal()] += to - was;
            any = true;
        }
        return any;
    }

    /** What came of a dawn: whole points by {@link Gauge}, and the teams whose doing it was. */
    public record Dawn(int[] by, List<UUID> teams) {}

    /** A new day: the whole points come off the sum, and every team may begin again. */
    public Dawn dawn() {
        int[] by = new int[GAUGES];
        List<UUID> teams = new ArrayList<>();
        for (int i = 0; i < GAUGES; i++) {
            // A thousand hits of a thousandth are a point, whatever their sum in binary.
            by[i] = (int) (owed[i] + Math.copySign(1e-6, owed[i]));
            owed[i] -= by[i];
            if (Math.abs(owed[i]) < 1e-6) owed[i] = 0;
        }
        today.forEach((team, sum) -> {
            for (int i = 0; i < GAUGES; i++) if (by[i] * sum[i] > 0 && !teams.contains(team)) teams.add(team);
        });
        today.clear();
        last = by;
        return new Dawn(by.clone(), teams);
    }

    /** What the last dawn laid on the gauges, by {@link Gauge}. */
    public int[] last() {
        return last.clone();
    }

    // ---- for saving -------------------------------------------------------------------------------------------

    public double[] owed() {
        return owed.clone();
    }

    public Map<UUID, double[]> today() {
        return today;
    }

    public static Marks of(double[] owed, Map<UUID, double[]> today, int[] last) {
        Marks m = new Marks();
        for (int i = 0; i < GAUGES; i++) {
            if (i < owed.length) m.owed[i] = owed[i];
            if (i < last.length) m.last[i] = last[i];
        }
        today.forEach((t, sum) -> m.today.put(t, java.util.Arrays.copyOf(sum, GAUGES)));
        return m;
    }
}
