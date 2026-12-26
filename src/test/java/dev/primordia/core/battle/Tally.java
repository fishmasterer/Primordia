package dev.primordia.core.battle;
import dev.primordia.core.field.*;
import java.util.*;
import java.util.stream.*;
public final class Tally {
    public static void main(String[] v) {
        int seeds = Integer.parseInt(v[0]);
        FieldPlace[] places = {Fights.place(FieldLand.MEADOW, 0.4, false, 0.4, 11), Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5), Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8), Fights.place(FieldLand.DESERT, 0.5, false, 0, 13), Fights.place(FieldLand.SAVANNA, 0.2, false, 0.1, 14)};
        String[] mixes = {Fights.MIXED, Fights.RIDERS, Fights.SHOTS, Fights.WALL};
        String[] mn = {"mixed", "riders", "shots", "wall"};
        List<Ground> gs = Arrays.stream(places).parallel().map(p -> Ground.of(FieldPlan.of(p), FieldSize.LARGE)).toList();
        Map<String, double[]> t = Collections.synchronizedMap(new TreeMap<>());
        List<int[]> runs = new ArrayList<>();
        for (int g = 0; g < gs.size(); g++) for (int a = 0; a < 4; a++) for (int b = -1; b < 4; b++) for (int s = 0; s < seeds; s++) runs.add(new int[]{g, a, b, s});
        runs.parallelStream().forEach(r -> {
            Fights.Side a = new Fights.Side("a", mixes[r[1]], 5, 0.2 + 0.3 * (r[3] % 3), r[3] % 2 == 0, false);
            Fights.Side b = r[2] < 0 ? new Fights.Side("b", mixes[r[1]], 5, 0.5, true, true) : new Fights.Side("b", mixes[r[2]], 5, 0.5, r[3] % 2 == 1, false);
            BattleSim s = Fights.of(gs.get(r[0]), a, b, 100 + r[3]);
            Battle x = s.battle; Map<Plan, Integer> ap = new EnumMap<>(Plan.class), bp = new EnumMap<>(Plan.class);
            try { while (!x.over()) { s.tick(); if (x.now() % 20 == 0) { if (!x.armies().get(0).broken()) ap.merge(x.armies().get(0).plan(), 1, Integer::sum); if (r[2] >= 0 && !x.armies().get(1).broken()) bp.merge(x.armies().get(1).plan(), 1, Integer::sum); } } }
            catch (RuntimeException e) { System.out.println(Arrays.toString(r) + " " + x.now() + " " + e + " " + Arrays.stream(e.getStackTrace()).limit(5).map(q -> q.getMethodName() + q.getLineNumber()).toList()); return; }
            double w = x.won() == null ? 0.5 : x.won().id == 0 ? 1 : 0;
            if (r[2] < 0) { s.dealt.forEach((k, d) -> add(t, "dealt " + mn[r[1]] + " " + k, d / 100, x.now())); add(t, "vs mob " + mn[r[1]], w, x.now()); add(t, "vs mob all", w, x.now()); add(t, "vs mob on " + places[r[0]].land() + r[0], w, x.now()); }
            else { add(t, "mix " + mn[r[1]] + " v " + mn[r[2]], w, x.now()); if (x.won() == null) add(t, "draws", 1, x.now()); add(t, "battles", w, x.now());
                add(t, "attacks", r[3] % 2 == 0 ? w : 1 - w, x.now()); }
            for (var e : ap.entrySet()) if (e.getValue() > 15) add(t, "plan " + e.getKey(), w, e.getValue() * 20);
            for (var e : bp.entrySet()) if (e.getValue() > 15) add(t, "plan " + e.getKey(), 1 - w, e.getValue() * 20);
        });
        t.forEach((k, d) -> System.out.printf("%-32s %5.0f   won %3.0f%%   %4.0fs%n", k, d[0], 100 * d[1] / d[0], d[2] / d[0] / 20));
    }
    static void add(Map<String, double[]> t, String k, double w, double time) { synchronized (t) { double[] d = t.computeIfAbsent(k, x -> new double[3]); d[0]++; d[1] += w; d[2] += time; } }
}
