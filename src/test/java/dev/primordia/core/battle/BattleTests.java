package dev.primordia.core.battle;

import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

/** Dependency-free checks for how armies fight (docs/battle-ai.md). Run with {@code ./gradlew battleTests}. */
public final class BattleTests {
    private static final AtomicInteger passed = new AtomicInteger(), failed = new AtomicInteger();
    private static final Ground LEVEL = Ground.level(FieldSize.LARGE);
    private static final String[] MIXES = {Fights.MIXED, Fights.RIDERS, Fights.SHOTS, Fights.WALL};

    public static void main(String[] args) {
        same();
        skill();
        orders();
        fallen();
        nerve();
        fog();
        List<Ground> grounds = List.of(Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5),
                Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3)).parallelStream().map(p -> Ground.of(FieldPlan.of(p), FieldSize.LARGE)).toList();
        plans(grounds);
        betterThanAMob(grounds);
        System.out.println("Battle tests: " + passed + " passed, " + failed + " failed");
        if (failed.get() > 0) System.exit(1);
    }

    private static Fights.Side side(String troops, boolean attacks) {
        return new Fights.Side("a", troops, 5, 0.5, attacks, false);
    }

    /** A battle is the same each time from the same start, so a fault in one can be looked at again. */
    private static void same() {
        String[] ends = new String[2];
        for (int i = 0; i < 2; i++) {
            BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.RIDERS, false), 9);
            while (!s.battle.over()) s.tick();
            ends[i] = s.battle.now() + " " + s.blows + " " + s.battle.armies().get(0).up() + " " + s.battle.armies().get(1).up() + " " + s.battle.notes().size();
        }
        check("the same start gives the same battle", ends[0].equals(ends[1]));
    }

    /** Skill is which plans a commander knows, and never what its troops can do. */
    private static void skill() {
        check("a small city's commander knows no hammer", !Plan.Nature.city(1, 0.5).knows().contains(Plan.HAMMER_AND_ANVIL));
        check("a great city's knows them all", Plan.Nature.city(5, 0.5).knows().size() == Plan.values().length);
        for (Plan.Nature n : new Plan.Nature[]{Plan.Nature.RAIDERS, Plan.Nature.HUNTERS, Plan.Nature.GRAZERS, Plan.Nature.city(1, 0.5)}) {
            Battle b = new Battle(LEVEL, FieldSize.LARGE, 4);
            Army a = b.army(FieldSide.SOUTH, true, n);
            Fights.bring(b, a, Fights.MIXED);
            Fights.bring(b, side(Fights.MIXED, false), FieldSide.NORTH);
            b.deploy();
            BattleSim s = new BattleSim(b, 4);
            boolean known = true;
            while (!b.over()) {
                s.tick();
                known &= n.knows().contains(a.plan());
            }
            check("only plans it knows: " + n.knows(), known);
        }
    }

    /** A player's order is kept to until they give the group back to its captain. */
    private static void orders() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, false), side(Fights.MIXED, false), 2);
        Battle b = s.battle;
        Group g = b.armies().get(0).groups().get(0);
        s.tick();
        double x = g.x + 12, z = g.z + 10;
        b.give(g, Order.goTo(x, z, 1, 0, Shape.TIGHT));
        for (int i = 0; i < 600; i++) s.tick();
        check("goes where it is told", g.off(x, z) < 2);
        check("faces as it is told", g.faceX > 0.95);
        check("takes the shape it is told", g.shape() == Shape.TIGHT);
        b.give(g, Order.of(Order.Kind.YOUR_CALL, null, null));
        for (int i = 0; i < 400; i++) s.tick();
        check("its captain has it back", g.off(x, z) > 3);
        b.plan(b.armies().get(0), Plan.WALL_AND_SHOOT);
        boolean stays = true;
        for (int i = 0; i < 2400; i++) {
            s.tick();
            stays &= b.armies().get(0).plan() == Plan.WALL_AND_SHOOT;
        }
        check("a picked plan stays", stays);
    }

    /** Whoever is down, dead or knocked out, is nobody's foe, and a player's body may go on moving after its leader has fallen. */
    private static void fallen() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.MIXED, true), 5);
        Battle b = s.battle;
        while (b.metAt() > b.now()) s.tick();
        Fighter leader = b.armies().get(0).leader();
        b.fell(leader, true);
        int notes = b.notes().size();
        b.fell(leader, true);
        check("falls once", b.notes().size() == notes);
        boolean clean = true;
        while (!b.over()) {
            leader.x += 0.05;
            b.tick(); // only the minds: before a blow is dealt, nobody may have a fallen one for a foe
            for (Army a : b.armies()) for (Fighter f : a.fighters()) if (f.up() && f.foe != null) clean &= !f.foe.fallen();
            s.tick();
        }
        check("the fallen are left alone", clean);
    }

    /** Groups break by nerve, not by the last of them falling. */
    private static void nerve() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.WALL, true), 6);
        while (!s.battle.over()) s.tick();
        Army lost = s.battle.won().enemy;
        check("the beaten side ran", lost.broken() && lost.fighters().stream().anyMatch(Fighter::away));
        check("before it was all cut down", lost.fighters().stream().filter(Fighter::fallen).count() < lost.fighters().size() * 0.9);
    }

    /** An army that hasn't been seen isn't known. */
    private static void fog() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, false), side(Fights.MIXED, false), 3);
        s.tick();
        Army a = s.battle.armies().get(0);
        boolean unseen = true, seen = false;
        for (Group e : a.enemy.groups()) unseen &= !s.battle.sees(a, e);
        while (!s.battle.over() && !seen) {
            s.tick();
            for (Group e : a.enemy.groups()) seen |= s.battle.sees(a, e);
        }
        check("too far to see at the start", unseen);
        check("seen when near", seen);
    }

    /** Every plan can be fought on every ground: it ends, everyone stays on the field, and no sum goes wrong. */
    private static void plans(List<Ground> grounds) {
        int many = Plan.values().length;
        IntStream.range(0, many * grounds.size()).parallel().forEach(i -> {
            Plan p = Plan.values()[i % many];
            BattleSim s = Fights.of(grounds.get(i / many), side(MIXES[(i + i / many) % 4], true), side(MIXES[(i + 1) % 4], false), i);
            s.battle.plan(s.battle.armies().get(0), p);
            boolean sane = true;
            double edge = s.battle.size.half() + 8;
            while (!s.battle.over()) {
                s.tick();
                if (s.battle.now() % 20 == 0) for (Army a : s.battle.armies()) for (Fighter f : a.fighters()) if (f.up())
                    sane &= Math.abs(f.x) < edge && Math.abs(f.z) < edge && Double.isFinite(f.goX + f.goZ + f.pace + f.lookX + f.lookZ);
            }
            check(p + " on ground " + i / many + " is sane", sane);
            // Two armies that both wait may never meet, and one that leaves needn't.
            if (!p.waits() && p != Plan.WEAR_THEM_DOWN && p != Plan.LEAVE_TOGETHER) check(p + " on ground " + i / many + " comes to blows", s.blows > 50);
            if (p == Plan.LEAVE_TOGETHER) check("most get away from ground " + i / many, s.battle.armies().get(0).fighters().stream().filter(Fighter::away).count() > 24);
        });
    }

    /** What it is all for: the same troops beat as many who each run at the nearest. And it costs next to nothing. */
    private static void betterThanAMob(List<Ground> grounds) {
        AtomicInteger won = new AtomicInteger();
        long[] time = new long[2];
        int n = grounds.size() * MIXES.length * 2;
        IntStream.range(0, n).parallel().forEach(i -> {
            String mix = MIXES[i % 4];
            BattleSim s = Fights.of(grounds.get(i / 8), side(mix, true), new Fights.Side("b", mix, 1, 0.5, true, true), 40 + i);
            while (!s.battle.over()) s.tick();
            if (s.battle.won() != null && s.battle.won().id == 0) won.incrementAndGet();
            synchronized (time) {
                time[0] += s.minds;
                time[1] += s.battle.now();
            }
        });
        System.out.printf("  beat a mob in %d of %d, %.3f ms a tick for 48 a side%n", won.get(), n, time[0] / 1e6 / time[1]);
        check("beats a mob far more often than not", won.get() >= n * 0.55);
        check("well under a millisecond a tick", time[0] / 1e6 / time[1] < 1);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed.incrementAndGet();
        else {
            failed.incrementAndGet();
            System.out.println("FAILED: " + what);
        }
    }
}
