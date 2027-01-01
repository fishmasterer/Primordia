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
        String with = System.getProperty("peoples", ""); // figures to try, as herd_close=0.8,mud=0.7
        if (!with.isEmpty()) {
            Map<String, Double> tries = new TreeMap<>();
            for (String t : with.split(",")) tries.put(t.split("=")[0], Double.parseDouble(t.split("=")[1]));
            List<String> problems = new ArrayList<>();
            BreedTuning.use(BreedTuning.read(tries, problems));
            if (!problems.isEmpty()) throw new IllegalArgumentException(problems.toString());
        }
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
        if (want.contains("ways")) ways(grounds);
        if (want.contains("ground")) ground(grounds);
        if (want.contains("kinds")) kinds(grounds);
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

    // ---- peoples, ground and hour ------------------------------------------------------------------------------

    private static final int PEOPLES = 128;

    private static Battle.Body body(dev.primordia.core.people.WayOfLife way, dev.primordia.core.wild.spawn.Niche.Rhythm waking, boolean swims, double wide, double deep) {
        Battle.Body b = BattleSim.BODY;
        return new Battle.Body(b.health(), b.damage(), b.speed(), b.reach(), wide, deep, new Breed(way, waking, false, swims, false));
    }

    private static Battle.Body body(dev.primordia.core.people.WayOfLife way) {
        return body(way, dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL, false, BattleSim.BODY.wide(), BattleSim.BODY.deep());
    }

    /** Two like armies, one of each body, from either side of the field and attacking or not: how often the first wins, how long it takes from the lines' meeting, and how many of each fell. */
    private static String duel(List<Ground> grounds, Battle.Body a, Battle.Body b, Hour hour, boolean home, int leaderFalls) {
        double[] n = new double[6];
        IntStream.range(0, PEOPLES).parallel().forEach(i -> {
            int k = i / 2, g = k % grounds.size(), us = i % 2; // each battle twice, with the sides changed
            String mix = MIXES[k / grounds.size() % 4];
            boolean first = k / grounds.size() / 4 % 2 == 0;
            BattleSim s = Fights.of(grounds.get(g), side(mix, first), us == 0 ? a : b, side(mix, !first), us == 0 ? b : a, hour, 11000 + k);
            Battle x = s.battle;
            Army ours = x.armies().get(us), theirs = x.armies().get(1 - us);
            if (home) x.atHome(ours);
            while (!x.over()) {
                s.tick();
                if (leaderFalls > 0 && x.now() == x.metAt() + leaderFalls * 20) x.fell(ours.leader(), true);
            }
            synchronized (n) {
                n[0] += x.won() == ours ? 1 : 0;
                n[1] += x.won() == null ? 1 : 0;
                n[2] += Math.max(0, x.now() - x.metAt()) / 20.0;
                n[3] += ours.fighters().stream().filter(Fighter::fallen).count() / (double) ours.fighters().size();
                n[4] += theirs.fighters().stream().filter(Fighter::fallen).count() / (double) theirs.fighters().size();
                n[5] = Math.max(n[5], x.now() / 20.0);
            }
        });
        int f = PEOPLES;
        return String.format("wins %3.0f%%, drawn %2.0f%%, %3.0f s, %2.0f%% and %2.0f%% fell (longest %.0f s)", 100 * n[0] / f, 100 * n[1] / f, n[2] / f, 100 * n[3] / f, 100 * n[4] / f, n[5]);
    }

    /** What a people, an hour and a kind of ground are worth: the same troops on both sides, so that 50% is no difference. */
    private static void ways(List<Ground> grounds) {
        var ways = dev.primordia.core.people.WayOfLife.values();
        var herd = dev.primordia.core.people.WayOfLife.HERD;
        Battle.Body plain = BattleSim.BODY;
        System.out.println("nobody against nobody: " + duel(grounds, plain, plain, Hour.DAY, false, 0));
        for (var w : ways) System.out.printf("%-10s against nobody: %s%n", w, duel(grounds, body(w), plain, Hour.DAY, false, 0));
        System.out.println("herd at home: " + duel(grounds, body(herd), plain, Hour.DAY, true, 0));
        System.out.println("herd, leader falls after 20 s: " + duel(grounds, body(herd), plain, Hour.DAY, false, 20));
        System.out.println("pack, leader falls after 20 s: " + duel(grounds, body(dev.primordia.core.people.WayOfLife.PACK), plain, Hour.DAY, false, 20));
    }

    /** The same for the hour and for kinds of ground. */
    private static void ground(List<Ground> grounds) {
        var day = dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL;
        var herd = dev.primordia.core.people.WayOfLife.HERD;
        for (Hour h : Hour.values()) System.out.printf("herd by day against a herd by night, %s: %s%n", h, duel(grounds, body(herd), body(herd, dev.primordia.core.wild.spawn.Niche.Rhythm.NOCTURNAL, false, 0.9, 0.9), h, false, 0));
        List<Ground> river = List.of(Ground.of(FieldPlan.of(Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21)), FieldSize.LARGE), Ground.of(FieldPlan.of(Fights.place(FieldLand.SNOW, 0.2, true, 0.3, 77)), FieldSize.LARGE));
        List<Ground> marsh = List.of(Ground.of(FieldPlan.of(Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8)), FieldSize.LARGE), Ground.of(FieldPlan.of(Fights.place(FieldLand.SWAMP, 0.3, true, 0.5, 31)), FieldSize.LARGE));
        System.out.println("herd that swims against one that doesn't, river: " + duel(river, body(herd, day, true, 0.9, 0.9), body(herd), Hour.DAY, false, 0));
        System.out.println("herd that swims against one that doesn't, marsh: " + duel(marsh, body(herd, day, true, 0.9, 0.9), body(herd), Hour.DAY, false, 0));
        System.out.println("light herd against a heavy one, marsh: " + duel(marsh, body(herd), body(herd, day, false, 1.6, 2.2), Hour.DAY, false, 0));
        System.out.println("light herd against a heavy one, elsewhere: " + duel(river, body(herd), body(herd, day, false, 1.6, 2.2), Hour.DAY, false, 0));
    }

    /** What fliers, diggers and swimmers are worth: an army with eight or sixteen of them against one with as many runners or grapplers of their tier in their place. 50% is no difference. */
    private static void kinds(List<Ground> grounds) {
        List<Ground> open = List.of(grounds.get(0), grounds.get(3)), wood = List.of(grounds.get(1));
        List<Ground> marsh = List.of(grounds.get(2), Ground.of(FieldPlan.of(Fights.place(FieldLand.SWAMP, 0.3, true, 0.5, 31)), FieldSize.LARGE));
        List<Ground> river = List.of(grounds.get(0), Ground.of(FieldPlan.of(Fights.place(FieldLand.SNOW, 0.2, true, 0.3, 77)), FieldSize.LARGE));
        String only = System.getProperty("kinds", ""); // part of a line's name, as "delvers 16, open": only those lines
        for (String[] k : new String[][]{{"swoopers", "strider"}, {"delvers", "grasper"}, {"lurkers", "grasper"}, {"stormwings", "drift_runner"}, {"underminers", "grappler"}}) for (int many : new int[]{8, 16}) {
            boolean flies = k[0].equals("swoopers") || k[0].equals("stormwings"), swims = k[0].equals("lurkers");
            String[] names = {"open", swims ? "river" : "wood", flies ? "open in rain" : "marsh"};
            List<List<Ground>> where = List.of(open, swims ? river : wood, flies ? open : marsh);
            for (int i = 0; i < 3; i++) {
                String name = k[0] + " " + many + ", " + names[i];
                if (name.contains(only)) System.out.println(name + ": " + kind(where.get(i), k[0], k[1], many, flies && i == 2));
            }
        }
    }

    private static String kind(List<Ground> grounds, String one, String other, int many, boolean rain) {
        String[] rest = {"platebearers:12 longhorns:8 sharpeyes:8 maulers:8 ", "platebearers:8 sharpeyes:8 sharpeyes:8 darters:8 ", "platebearers:12 platebearers:12 longhorns:8 "};
        double[] n = new double[10];
        int fights = Integer.getInteger("sample", PEOPLES); // fewer for a first look
        IntStream.range(0, fights).parallel().forEach(i -> {
            int k = i / 2, us = i % 2;
            String mix = rest[k / grounds.size() % 3];
            boolean first = k / grounds.size() / 3 % 2 == 0;
            Battle.Body body = one.equals("lurkers") ? body(dev.primordia.core.people.WayOfLife.SCAVENGER) : BattleSim.BODY; // whom water troubles
            BattleSim s = Fights.of(grounds.get(k % grounds.size()), side(mix + (us == 0 ? one : other) + ":" + many, first), body, side(mix + (us == 0 ? other : one) + ":" + many, !first), body, Hour.DAY, 13000 + k);
            Battle x = s.battle;
            x.rains(rain);
            Army ours = x.armies().get(us);
            Group g = ours.groups().getLast();
            int crossed = 0, wet = 0, ford = 0;
            boolean was = false;
            while (!x.over()) {
                s.tick();
                boolean is = g.members().stream().anyMatch(f -> f.aloft() || f.under());
                if (is && !was) crossed++;
                if (x.now() % 20 == 0) for (Fighter f : g.members()) if (f.up() && x.ground.wet(f.x, f.z)) wet++;
                if (x.now() % 100 == 0 && ours.plan().waits()) ford++;
                was = is;
            }
            synchronized (n) {
                n[0] += x.won() == ours ? 1 : 0;
                n[1] += x.won() == null ? 1 : 0;
                n[2] += Math.max(0, x.now() - x.metAt()) / 20.0;
                n[3] += g.members().stream().filter(Fighter::fallen).count() / (double) g.members().size();
                Group o = x.armies().get(1 - us).groups().getLast();
                n[4] += o.members().stream().filter(Fighter::fallen).count() / (double) o.members().size();
                n[5] += crossed;
                n[7] += wet / (double) g.members().size();
                n[8] += ford > 0 ? 1 : 0;
                n[9] += x.won() == ours && !ours.attacks ? 1 : 0;
                n[6] = Math.max(n[6], x.now() / 20.0);
            }
        });
        return String.format("wins %3.0f%%, drawn %2.0f%%, %3.0f s, %2.0f%% of them fell and %2.0f%% of the others, crossed %.1f times, %.0f s each in water, stood and waited in %.0f%%, wins %.0f%% of those it defends (longest %.0f s)", 100 * n[0] / fights, 100 * n[1] / fights, n[2] / fights, 100 * n[3] / fights, 100 * n[4] / fights, n[5] / fights, n[7] / fights, 100 * n[8] / fights, 200 * n[9] / fights, n[6]);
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
