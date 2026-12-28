package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * The numbers a change to the battle AI is judged by (docs/battle-ai.md): how long battles last, what better troops are worth, how often
 * a led army beats a mob, whether any battle stands still, and what the minds cost. Run with {@code ./gradlew battleTables}.
 */
public final class BattleTables {
    private static final String[] MIXES = {Fights.MIXED, Fights.RIDERS, Fights.SHOTS, Fights.WALL};
    private static final int PACE = 64, WAGE = 48, MOB = 192;
    /** Ticks without a blow or a shot that count as standing still, once there has been one; before that they may take MARCH to find each other. */
    private static final int STILL = 2400, MARCH = 3600;

    public static void main(String[] args) {
        List<Ground> grounds = List.of(Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5),
                Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3)).parallelStream().map(p -> Ground.of(FieldPlan.of(p), FieldSize.LARGE)).toList();
        List<String> want = args.length == 0 ? List.of("pace", "big", "mob", "wages") : List.of(args);
        if (want.contains("pace")) {
            pace(grounds, 24);
            pace(grounds, 48);
        }
        if (want.contains("big")) pace(grounds, 100); // as many as the biggest armies put on the field at once
        if (want.contains("mob")) mob(grounds);
        if (want.contains("wages")) wages(grounds);
        if (want.contains("works")) works();
    }

    /** What works are worth: how often each side wins by how many each lays, and how many chargers stakes catch. */
    private static void works() {
        List<FieldPlan> plans = List.of(Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3)).parallelStream().map(FieldPlan::of).toList();
        int[][] cases = {{3, 0, 0}, {3, 4, 0}, {3, 4, 4}, {5, 0, 0}, {5, 8, 0}, {5, 8, 4}}; // the level of the city attacked, what it lays and what the attacker does, the same battles each time
        int fights = 1008;
        for (int[] lays : cases) {
            long[] n = new long[5];
            IntStream.range(0, fights).parallel().forEach(i -> {
                BattleSim s = Fights.of(Ground.of(plans.get(i % 3), FieldSize.LARGE), side(MIXES[i / 3 % 4], true), new Fights.Side("b", MIXES[i / 12 % 4], lays[0], false, false), 9000 + i);
                Army a = s.battle.armies().get(0), d = s.battle.armies().get(1);
                List<dev.primordia.core.field.FieldWork> all = new ArrayList<>(Works.choose(d, lays[1]));
                all.addAll(Works.choose(a, lays[2]));
                all.forEach(s.battle::lay);
                while (!s.battle.over()) s.tick();
                synchronized (n) {
                    n[0] += s.battle.won() == a ? 1 : 0;
                    n[1] += s.battle.won() == d ? 1 : 0;
                    n[2] += s.staked;
                    n[3] += s.battle.now() / 20;
                    n[4] += all.size();
                }
            });
            System.out.printf("a city of level %d, works %d against %d: attacker wins %.1f%%, attacked %.1f%% of %d, %.1f chargers caught a battle, %d s, %.1f works%n", lays[0], lays[1], lays[2], 100.0 * n[0] / fights, 100.0 * n[1] / fights, fights, (double) n[2] / fights, n[3] / fights, (double) n[4] / fights);
        }
    }

    private static Fights.Side side(String troops, boolean attacks) {
        return new Fights.Side("a", troops, 5, attacks, false);
    }

    /** The same army with this share of each group. */
    private static String part(String troops, double share) {
        StringBuilder s = new StringBuilder();
        for (String t : troops.split(" ")) s.append(t.split(":")[0]).append(':').append(Math.max(1, (int) Math.round(Integer.parseInt(t.split(":")[1]) * share))).append(' ');
        return s.toString().trim();
    }

    private static void pace(List<Ground> grounds, int many) {
        List<Double> group = new ArrayList<>(), army = new ArrayList<>(), over = new ArrayList<>();
        Map<Plan, Integer> plans = new TreeMap<>();
        int[] sums = new int[5]; // draws, stood still, changes of plan, won by the attacker, the longest wait
        long[] mind = new long[2];
        IntStream.range(0, PACE).parallel().forEach(i -> {
            BattleSim s = Fights.of(grounds.get(i % 4), side(part(MIXES[i / 4 % 4], many / 48.0), true), side(part(MIXES[i / 16], many / 48.0), false), 5000 + i);
            Battle b = s.battle;
            int wait = 0;
            boolean still = false;
            Map<Plan, Integer> at = new TreeMap<>();
            while (!b.over()) {
                s.tick();
                wait = Math.max(wait, b.now() - b.lastBlow());
                still |= b.now() - b.lastBlow() > (b.lastBlow() > 0 ? STILL : MARCH);
                if (b.now() % 20 == 0) for (Army a : b.armies()) if (!a.broken()) at.merge(a.plan(), 1, Integer::sum);
            }
            synchronized (sums) {
                double met = b.metAt();
                b.notes().stream().filter(n -> n.kind().equals("broke")).findFirst().ifPresent(n -> group.add((n.tick() - met) / 20));
                b.notes().stream().filter(n -> n.kind().equals("rout")).findFirst().ifPresent(n -> army.add((n.tick() - met) / 20));
                over.add((b.now() - met) / 20);
                if (b.won() == null) sums[0]++;
                else if (b.won().id == 0) sums[3]++;
                if (still) sums[1]++;
                sums[4] = Math.max(sums[4], wait / 20);
                sums[2] += (int) b.notes().stream().filter(n -> n.kind().equals("plan")).count() - 2;
                at.forEach((k, v) -> plans.merge(k, v, Integer::sum));
                mind[0] += s.minds;
                mind[1] += b.now();
            }
        });
        System.out.printf("%d a side: first group runs %.0fs, army breaks %.0fs, over %.0fs after the lines meet (medians of %d)%n", many, median(group), median(army), median(over), PACE);
        System.out.printf("   %d drawn, attacker won %d, %d stood still (longest wait %ds), %.1f changes of plan a battle, minds %.3f ms a tick%n", sums[0], sums[3], sums[1], sums[4], sums[2] / (double) PACE, mind[0] / 1e6 / mind[1]);
        double all = plans.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder t = new StringBuilder("   time in each plan:");
        plans.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).forEach(e -> t.append(String.format(" %s %.0f%%,", e.getKey().displayName, 100 * e.getValue() / all)));
        System.out.println(t);
    }

    private static double median(List<Double> of) {
        double[] d = of.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return d.length == 0 ? Double.NaN : d[d.length / 2];
    }

    private static void mob(List<Ground> grounds) {
        boolean[] won = new boolean[MOB];
        IntStream.range(0, MOB).parallel().forEach(i -> {
            String mix = MIXES[i / 4 % 4];
            BattleSim s = Fights.of(grounds.get(i % 4), side(mix, i / 16 % 2 == 0), new Fights.Side("b", mix, 1, true, true), 7000 + i);
            while (!s.battle.over()) s.tick();
            won[i] = s.battle.won() != null && s.battle.won().id == 0;
        });
        int[] by = new int[4];
        int all = 0;
        for (int i = 0; i < MOB; i++) if (won[i]) {
            by[i / 4 % 4]++;
            all++;
        }
        System.out.printf("a led army beats a mob in %d of %d (mixed, riders, shots, wall: %s of %d each)%n", all, MOB, Arrays.toString(by), MOB / 4);
    }

    /** How many Levies each better troop holds, where either side wins half. */
    private static void wages(List<Ground> grounds) {
        Troop levy = Troop.byId("sand_levy").orElseThrow();
        for (int tier = 2; tier <= 6; tier++) {
            int at = tier;
            List<Troop> all = Troop.all().stream().filter(t -> t.tier() == at && t.lands().contains("desert")).toList();
            List<Troop> better = all.stream().anyMatch(t -> !t.elite()) ? all.stream().filter(t -> !t.elite()).limit(3).toList() : all.stream().limit(3).toList();
            double wage = BattleTuning.now().holds(tier), low = 1, high = wage * 2;
            int each = 3;
            String ours = String.join(" ", better.stream().map(t -> t.id() + ":" + each).toList());
            for (int step = 0; step < 6; step++) {
                double mid = (low + high) / 2;
                if (rate(grounds, ours, levy.id() + ":" + (int) Math.round(mid * each * better.size()), step) > 0.5) low = mid;
                else high = mid;
            }
            System.out.printf("tier %d holds %.1f Levies each, set down as %.2f (%+.0f%%)  %s%n", tier, (low + high) / 2, wage, 100 * ((low + high) / 2 / wage - 1), ours);
        }
    }

    private static double rate(List<Ground> grounds, String ours, String levies, int step) {
        return IntStream.range(0, WAGE).parallel().filter(i -> {
            BattleSim b = Fights.of(grounds.get(i % 4), side(ours, i / 4 % 2 == 0), side(levies, i / 4 % 2 == 1), 9000 + step * 100 + i);
            while (!b.battle.over()) b.tick();
            return b.battle.won() == b.battle.armies().getFirst();
        }).count() / (double) WAGE;
    }
}
