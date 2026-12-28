package dev.primordia.core.battle;

import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeMap;

/** Stands in for the game in a {@link Bout}: moves the bodies and deals their blows. Whoever is down to {@link #YIELD} of their health is out. */
public final class BoutSim {
    static final double YIELD = 0.3;
    /** The share of the way a body still has from the tick before, as creatures slide a little, and how fast one turns, in degrees a tick, and more for each tier. */
    private static final double DRIFT = 0.45, TURNS = 11, TURNS_TIER = 2;

    public final Bout bout;
    /** What came of each blow, by its kind; and blows landed on each. */
    public final Map<String, Integer> met = new TreeMap<>();
    final double[] vx = new double[64], vz = new double[64];
    /** When each was last hit, and turned a blow aside. */
    final int[] hitAt = new int[64], turnedAt = new int[64];
    int blows, fooled;
    private final java.util.List<Hit> hits = new java.util.ArrayList<>();

    /** A blow that came to something in this tick, for the film. */
    public record Hit(Fighter by, Fighter to, Impact impact) {}

    public java.util.List<Hit> hits() {
        return hits;
    }

    public boolean hit(Fighter f) {
        return hitAt[f.id] == bout.now();
    }

    public boolean turned(Fighter f) {
        return turnedAt[f.id] == bout.now();
    }

    public BoutSim(double radius, long seed) {
        bout = new Bout(radius, radius, seed);
        java.util.Arrays.fill(hitAt, -1000);
        java.util.Arrays.fill(turnedAt, -1000);
    }

    public Fighter add(int side, int tier, Battle.Body body, java.util.Set<BlowKind> knows, Arms arms, double x, double z) {
        Fighter f = bout.add(side, tier, body, knows, arms);
        f.x = f.lastX = x;
        f.z = f.lastZ = z;
        double l = Math.max(1e-6, Math.hypot(x, z));
        f.faceX = -x / l;
        f.faceZ = -z / l;
        return f;
    }

    /** Whether only one side is left. */
    public boolean over() {
        return bout.fighters().stream().filter(Fighter::up).map(f -> f.army).distinct().count() < 2;
    }

    public void tick() {
        hits.clear();
        bout.tick();
        int now = bout.now();
        for (Fighter f : bout.fighters()) {
            if (!f.up()) continue;
            double go = now < f.downUntil ? 0 : f.pace * f.speed;
            vx[f.id] = vx[f.id] * DRIFT + f.goX * go * (1 - DRIFT);
            vz[f.id] = vz[f.id] * DRIFT + f.goZ * go * (1 - DRIFT);
            f.x += vx[f.id] + f.pushX + f.thrownX;
            f.z += vz[f.id] + f.pushZ + f.thrownZ;
            f.thrownX = f.thrownZ = 0;
            double l = Math.hypot(f.lookX, f.lookZ);
            if (l > 1e-6 && now >= f.downUntil) {
                double c = f.faceX * f.lookX / l + f.faceZ * f.lookZ / l, s = f.faceX * f.lookZ / l - f.faceZ * f.lookX / l;
                double turn = Math.toRadians(TURNS + TURNS_TIER * f.tier), by = Math.max(-turn, Math.min(turn, Math.atan2(s, c))), x = f.faceX;
                f.faceX = x * Math.cos(by) - f.faceZ * Math.sin(by);
                f.faceZ = x * Math.sin(by) + f.faceZ * Math.cos(by);
            }
        }
        for (Fighter f : bout.fighters()) {
            if (f.fooled(now) && f.fooledFrom == now) fooled++;
            if (!f.lands || !f.up() || f.foe == null || !f.foe.up()) continue;
            Fighter to = f.foe;
            blows++;
            var swept = bout.swept(f);
            came(f, to, bout.land(f));
            for (Fighter o : swept) if (o.up()) came(f, o, bout.sweeps(f, o));
        }
    }

    private void came(Fighter f, Fighter to, Battle.Blow b) {
        met.merge((f.blow == null ? "plain" : f.blow.name()) + " " + b.met(), 1, Integer::sum);
        if (b.met() == Battle.Met.GUARDED) {
            turnedAt[to.id] = bout.now();
            hits.add(new Hit(f, to, Impact.of(f, to, Impact.Kind.GUARDED, f.damage)));
        }
        if (b.met() == Battle.Met.HIT || b.met() == Battle.Met.BROKEN) {
            double damage = f.damage * b.times() * Bout.TELLS;
            to.health -= damage;
            hitAt[to.id] = bout.now();
            hits.add(new Hit(f, to, Impact.of(f, to, b.met() == Battle.Met.BROKEN ? Impact.Kind.BROKEN : Impact.Kind.HIT, damage)));
            bout.struck(f, to, damage);
            if (to.health <= to.whole * YIELD) bout.out(to);
        }
    }

    /** Scratch figures. */
    public static void main(String[] a) {
        double[][] g = {{50, 2.5}, {70, 3}, {95, 3.5}, {120, 4}, {150, 5}, {185, 6}};
        var knows = java.util.EnumSet.of(BlowKind.QUICK, BlowKind.SWEEP, BlowKind.HEAVY, BlowKind.SHOVE);
        for (int tier = 1; tier <= 6; tier++) for (int[] n : new int[][]{{1, 1}, {4, 4}, {8, 8}}) {
            double t = 0, blows = 0, hits = 0, circ = 0;
            int runs = 200, slow = 0;
            Map<String, Integer> met = new TreeMap<>();
            for (int s = 0; s < runs; s++) {
                BoutSim b = new BoutSim(14, s * 77L + tier);
                for (int i = 0; i < n[0] + n[1]; i++) b.add(i % 2, tier, new Battle.Body(g[tier - 1][0], g[tier - 1][1], 0.13, 1.5, 0.9, 1.6), knows, Arms.NONE, (i % 2 * 2 - 1) * 9, (i / 2 - n[0] / 2) * 1.8);
                while (!b.over() && b.bout.now() < 6000) b.tick();
                if (b.bout.now() >= 6000) slow++;
                t += b.bout.now(); blows += b.blows / (double) b.bout.now() / n[0] * 1; b.met.forEach((k, v) -> met.merge(k, v, Integer::sum));
            }
            int all = met.values().stream().mapToInt(i -> i).sum();
            System.out.printf("tier %d %dv%d: %.0f ticks (plain clicks %.0f), %d never ended, each strikes every %.0f ticks; ", tier, n[0], n[1], t / runs, 20 * Math.ceil(g[tier - 1][0] * .7 / g[tier - 1][1]), slow, 2 / (blows / runs));
            met.forEach((k, v) -> System.out.printf("%s %d%%, ", k, 100 * v / all));
            System.out.println();
        }
        System.out.println("one tier better wins:");
        for (int tier = 1; tier < 6; tier++) {
            int won = 0;
            for (int s = 0; s < 400; s++) {
                BoutSim b = new BoutSim(14, s * 31L + tier);
                for (int i = 0; i < 2; i++) b.add(i, tier + i, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), knows, Arms.NONE, i * 12 - 6, 0);
                while (!b.over() && b.bout.now() < 6000) b.tick();
                if (b.bout.fighters().get(1).up()) won++;
            }
            System.out.print(" " + won / 4 + "%");
        }
        System.out.println();
        arms(knows);
    }

    /** How often each weapon wins against each other one, of two fighters else alike: low and high tiers, where hides are thin and thick. */
    private static void arms(java.util.Set<BlowKind> knows) {
        java.util.List<dev.primordia.core.anim.FightStyle> with = java.util.List.of(dev.primordia.core.anim.FightStyle.JAWS, dev.primordia.core.anim.FightStyle.BLADE, dev.primordia.core.anim.FightStyle.HORN, dev.primordia.core.anim.FightStyle.CLUB,
                dev.primordia.core.anim.FightStyle.TUSK, dev.primordia.core.anim.FightStyle.SHIELD);
        for (int tier : new int[]{1, 3, 6}) for (var a : with) {
            StringBuilder line = new StringBuilder(String.format("tier %d %-6s wins", tier, a));
            for (var b : with) {
                int won = 0, runs = 120;
                for (int s = 0; s < runs; s++) {
                    BoutSim sim = new BoutSim(14, s * 53L + tier);
                    int first = s % 2;
                    for (int i = 0; i < 2; i++) sim.add(i, tier, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), knows, Arms.of(new dev.primordia.core.anim.FightStyle.Kit(i == first ? a : b, java.util.List.of(i == first ? a : b), java.util.List.of(), 1, false, dev.primordia.core.anim.FightAccent.NONE)), i * 12 - 6, 0);
                    while (!sim.over() && sim.bout.now() < 6000) sim.tick();
                    if (sim.bout.fighters().get(first).up()) won++;
                }
                line.append(String.format(" %s %d%%", b, 100 * won / runs));
            }
            System.out.println(line);
        }
    }
}
