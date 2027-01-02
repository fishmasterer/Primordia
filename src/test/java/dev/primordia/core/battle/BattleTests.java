package dev.primordia.core.battle;

import dev.primordia.core.anim.FightAccent;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldWork;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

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
        commanders();
        groups();
        orders();
        fallen();
        nerve();
        blows();
        impacts();
        kinds();
        playersOwn();
        lessons();
        answers();
        levels();
        ranks();
        fear();
        courage();
        waves();
        fog();
        longBodies();
        clueless();
        shots();
        works();
        leaderFalls();
        hours();
        footing();
        peoples();
        crossings();
        List<Ground> grounds = List.of(Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.place(FieldLand.FOREST, 0.5, false, 0.8, 5),
                Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8), Fights.place(FieldLand.SNOW, 0.6, false, 0.2, 3)).parallelStream().map(p -> Ground.of(FieldPlan.of(p), FieldSize.LARGE)).toList();
        plans(grounds);
        ends(grounds.getLast());
        betterThanAMob(grounds);
        wages(grounds);
        arms();
        bouts();
        hands();
        turns();
        System.out.println("Battle tests: " + passed + " passed, " + failed + " failed");
        if (failed.get() > 0) System.exit(1);
    }

    /** Stakes stop a charge and break, a barricade is walked round and shot over, and captains lay what suits who comes. */
    private static void works() {
        FieldWork w = new FieldWork(FieldWork.Kind.STAKES, FieldSide.NORTH, 10, -90, FieldSide.SOUTH), turned = new FieldWork(FieldWork.Kind.STAKES, FieldSide.EAST, 90, 5, FieldSide.WEST);
        check("a row lies across the way it faces, from the left", w.x(0) == 11 && w.x(2) == 9 && w.z(0) == -90 && turned.x(1) == 90 && turned.z(0) == 6 && turned.z(2) == 4);
        check("a row belongs in its side's zone or just before it", new FieldWork(FieldWork.Kind.STAKES, FieldSide.NORTH, 0, -96, FieldSide.SOUTH).inZone(FieldSize.LARGE) && !new FieldWork(FieldWork.Kind.STAKES, FieldSide.NORTH, 0, -88, FieldSide.SOUTH).inZone(FieldSize.LARGE)
                && !new FieldWork(FieldWork.Kind.STAKES, FieldSide.NORTH, 0, 96, FieldSide.SOUTH).inZone(FieldSize.LARGE));

        // Riders told to charge a line behind a whole row of stakes, against the same with none, and with stakes of the riders' own.
        double[] lost = new double[3];
        int[] caught = new int[3];
        for (int seed = 0; seed < 12; seed++) for (int how = 0; how < 3; how++) {
            BattleSim s = Fights.of(Ground.level(FieldSize.LARGE), side("harriers:24", true), side("platebearers:24", false), seed);
            if (how > 0) for (int x = -24; x <= 24; x += 3) s.battle.lay(new FieldWork(FieldWork.Kind.STAKES, how == 1 ? FieldSide.NORTH : FieldSide.SOUTH, x, 2 - s.battle.size.between / 2, FieldSide.SOUTH));
            Group riders = s.battle.armies().get(0).groups().getFirst(), line = s.battle.armies().get(1).groups().getFirst();
            s.battle.give(line, Order.of(Order.Kind.HOLD, null, null));
            s.battle.give(riders, Order.of(Order.Kind.CHARGE, null, line));
            for (int i = 0; i < 1000 && !s.battle.over(); i++) s.tick();
            for (Fighter f : s.battle.armies().get(0).fighters()) lost[how] += 1 - Math.max(0, f.health) / f.whole;
            caught[how] += s.staked;
        }
        check("a charge runs onto stakes, and never onto its own: " + java.util.Arrays.toString(caught), caught[0] == 0 && caught[1] > 24 && caught[2] == 0);
        check("and it costs the riders: " + java.util.Arrays.toString(lost), lost[1] > lost[0] + 3);

        Ground g = Ground.level(FieldSize.LARGE);
        Battle b = new Battle(g, FieldSize.LARGE, 1);
        Army a = b.army(FieldSide.SOUTH, true, Plan.Nature.city(5)), d = b.army(FieldSide.NORTH, false, Plan.Nature.city(5));
        Fighter rider = b.group(a, Troop.byId("harriers").orElseThrow(), 1, BattleSim.BODY, false).members().getFirst(), shooter = b.group(d, Troop.byId("sharpeyes").orElseThrow(), 1, BattleSim.BODY, false).members().getFirst();
        b.lay(w);
        for (int i = 0; i < FieldWork.STOPS; i++) {
            check("a row stands until it has stopped enough: " + i, b.works().contains(w) && g.staked(10.5, -89.5) && b.brokenWorks().isEmpty());
            rider.x = 10.5;
            rider.z = -88.4;
            rider.goX = 0;
            rider.goZ = -1;
            rider.run = 10;
            b.stakes(rider);
            check("the charger is stopped and hurt", rider.staked == FieldWork.HURTS && rider.run == 0);
            b.stakes(rider);
            check("once", rider.staked == 0);
        }
        check("and then it is gone, and told of once", b.works().isEmpty() && !g.staked(10.5, -89.5) && b.brokenWorks().equals(List.of(w)) && b.brokenWorks().isEmpty());

        FieldWork wall = new FieldWork(FieldWork.Kind.BARRICADE, FieldSide.NORTH, 0, -90, FieldSide.SOUTH);
        rider.x = 0.5;
        rider.z = -70;
        shooter.x = 0.5;
        shooter.z = -91.5;
        shooter.faceX = 0;
        shooter.faceZ = 1;
        double open = Blows.shot(rider, shooter, g);
        b.lay(wall);
        check("a barricade takes half of a shot at whoever is right behind it", Math.abs(Blows.shot(rider, shooter, g) - open * FieldWork.COVER) < 1e-9);
        shooter.z = -96;
        check("and of none at who stands further back", Blows.shot(rider, shooter, g) == open);
        check("it can't be walked through", g.solid(0.5, -89.5) && g.solid(1.5, -89.5) && !g.solid(2.5, -89.5));
        double[] at = {0.5, -95};
        for (int i = 0; i < 200 && at[1] < -86; i++) { // as a body goes: along what it touches
            double[] way = g.step(at[0], at[1], 0.5, -70, 1);
            if (!g.solid(at[0] + way[0] * 0.1, at[1])) at[0] += way[0] * 0.1;
            if (!g.solid(at[0], at[1] + way[1] * 0.1)) at[1] += way[1] * 0.1;
        }
        check("and is walked round", at[1] >= -86);

        for (String foe : new String[]{"harriers:20 platebearers:20", "sharpeyes:20 platebearers:20", "harriers:10 sharpeyes:10 platebearers:20", "platebearers:40"}) for (boolean came : new boolean[]{true, false}) {
            BattleSim s = Fights.of(Ground.level(FieldSize.LARGE), side(foe, !came), side(Fights.MIXED, came), 1);
            Army us = s.battle.armies().get(1);
            int[] k = Works.kinds(us, Works.many(us));
            List<FieldWork> laid = Works.choose(us);
            check("the right works against " + foe + ": " + k[0] + " stakes, " + k[1] + " barricades", k[0] > 0 == foe.contains("harriers") && k[1] > 0 == (foe.contains("sharpeyes") || !foe.contains("harriers")) && laid.size() == k[0] + k[1]
                    && laid.size() <= FieldWork.most(FieldSize.LARGE) / (came ? 2 : 1) && laid.stream().allMatch(l -> l.side() == us.home && l.inZone(FieldSize.LARGE)) && laid.stream().distinct().count() == laid.size());
        }
    }

    private static Fights.Side side(String troops, boolean attacks) {
        return new Fights.Side("a", troops, 5, attacks, false);
    }

    /** A battle is the same each time from the same start, so a fault in one can be looked at again. */
    /** A lord or ruler who fights among their troops, and falls (docs/leaders.md, "On the field"). */
    private static Battle.Body of(WayOfLife way, Rhythm waking, boolean swims, double wide, double deep) {
        Battle.Body b = BattleSim.BODY;
        return new Battle.Body(b.health(), b.damage(), b.speed(), b.reach(), wide, deep, new Breed(way, waking, false, swims, true));
    }

    private static Battle.Body of(WayOfLife way) {
        return of(way, Rhythm.DIURNAL, false, 0.9, 0.9);
    }

    /** Who is awake when, and what being out of one's hours does to eyes and aim. */
    private static void hours() {
        check("noon is day, and midnight night, on any day", Hour.at(6000) == Hour.DAY && Hour.at(18000) == Hour.NIGHT && Hour.at(24_000L * 7 + 18000) == Hour.NIGHT);
        check("dusk and dawn are neither", Hour.at(12500) == Hour.TWILIGHT && Hour.at(23500) == Hour.TWILIGHT && Hour.at(100) == Hour.TWILIGHT);
        check("each has its own hours", Hour.DAY.off(Rhythm.DIURNAL) == 0 && Hour.DAY.off(Rhythm.NOCTURNAL) == 1 && Hour.NIGHT.off(Rhythm.NOCTURNAL) == 0 && Hour.NIGHT.off(Rhythm.DIURNAL) == 1 && Hour.TWILIGHT.off(Rhythm.CREPUSCULAR) == 0);
        Duel d = new Duel(LEVEL, of(WayOfLife.HERD), BattleSim.BODY);
        double day = d.b.sight(d.one), aim = d.b.strays(d.one);
        d.b.hour(Hour.NIGHT);
        check("out of its hours one sees half as far and shoots worse", day == 1 && d.b.sight(d.one) == 0.5 && d.b.strays(d.one) > aim);
        check("nobody in particular doesn't care what hour it is", d.b.sight(d.two) == 1);
        d.one.breed = new Breed(WayOfLife.HERD, Rhythm.DIURNAL, true, false, false);
        check("nor do night eyes", d.b.sight(d.one) == 1);
    }

    /** Two groups of twelve, and one of each. */
    private static final class Duel {
        final Battle b;
        final Army a, e;
        final Group ours, theirs;
        final Fighter one, two;

        Duel(Ground g, Battle.Body x, Battle.Body y) {
            b = new Battle(g, FieldSize.LARGE, 1);
            a = b.army(FieldSide.SOUTH, true, Plan.Nature.city(5));
            e = b.army(FieldSide.NORTH, false, Plan.Nature.city(5));
            Troop line = Troop.byId("maulers").orElseThrow();
            ours = b.group(a, line, 12, x, true);
            theirs = b.group(e, line, 12, y, true);
            b.leader(a, x);
            b.leader(e, y);
            b.deploy();
            one = ours.members().get(5);
            two = theirs.members().get(5);
        }

        /** What a friend's fall costs the one beside it. */
        double fall() {
            double was = one.nerve;
            Fighter f = ours.members().get(6);
            f.x = one.x + 1;
            f.z = one.z;
            b.fell(f, true);
            return was - one.nerve;
        }
    }

    /** Water, mud and trees, by body. */
    private static void footing() {
        Ground g = Ground.of(FieldPlan.of(Fights.place(FieldLand.SWAMP, 0.2, true, 0.4, 8)), FieldSize.LARGE);
        Breed walks = new Breed(WayOfLife.HERD, Rhythm.DIURNAL, false, false, false), swims = new Breed(WayOfLife.HERD, Rhythm.DIURNAL, false, true, false);
        int wet = 0, mud = 0, dug = 0;
        boolean free = true, slowed = true, heavy = true, plain = true;
        for (int x = -90; x < 90; x++) for (int z = -90; z < 90; z++) {
            if (g.wet(x, z)) {
                wet++;
                free &= g.pace(x, z, swims, 1) == 1;
                slowed &= g.pace(x, z, walks, 1) < 1;
            } else if (g.muddy(x, z)) {
                mud++;
                heavy &= g.pace(x, z, walks, 4) < g.pace(x, z, walks, 1);
                plain &= g.pace(x, z, Breed.NONE, 4) == g.pace(x, z);
            }
            if (g.diggable(x, z)) dug++;
        }
        check("a marsh has water, mud and earth: " + wet + ", " + mud + ", " + dug, wet > 100 && mud > 100 && dug > 100);
        check("water slows who walks and not who swims", free && slowed);
        check("mud holds a heavy body more than a light one, and nobody in particular", heavy && plain);
        double[][] by = {{-80, -60, 80, 60}, {-80, 60, 80, -60}, {0, -85, 0, 85}};
        double swum = 0, walked = 0;
        for (double[] w : by) {
            swum += wades(g, w, true);
            walked += wades(g, w, false);
        }
        check("those who swim go straight through water: " + swum + " against " + walked, swum > walked);
    }

    private static double wades(Ground g, double[] w, boolean swims) {
        double n = 0, x = w[0], z = w[1];
        for (double[] to : g.way(w[0], w[1], w[2], w[3], null, swims)) {
            double d = Math.hypot(to[0] - x, to[1] - z);
            for (double s = 0; s < d; s++) if (g.wet(x + (to[0] - x) * s / d, z + (to[1] - z) * s / d)) n++;
            x = to[0];
            z = to[1];
        }
        return n;
    }

    /** How each people holds and breaks. */
    private static void peoples() {
        // A herd runs as one when its leader falls, and never where it lives.
        for (boolean home : new boolean[]{false, true}) {
            Duel d = new Duel(LEVEL, of(WayOfLife.HERD), BattleSim.BODY);
            if (home) d.b.atHome(d.a);
            d.b.tick();
            double was = d.one.nerve;
            d.b.fell(d.a.leader(), true);
            check("a herd far from its leader " + (home ? "holds at home" : "feels its fall"), home ? d.one.nerve > was * 0.8 : d.one.nerve < was * 0.8);
            d.one.nerve = 0.01;
            d.fall();
            for (int i = 0; i < 4; i++) d.b.tick();
            check("out of courage a herd runs, but not at home: " + home, d.one.runs() != home);
        }
        Duel plain = new Duel(LEVEL, BattleSim.BODY, BattleSim.BODY), night = new Duel(LEVEL, of(WayOfLife.PACK), BattleSim.BODY), day = new Duel(LEVEL, of(WayOfLife.PACK), BattleSim.BODY);
        night.b.hour(Hour.NIGHT);
        check("a fall costs a pack what it costs anybody, and more out of its hours", Math.abs(day.fall() - plain.fall()) < 1e-9 && night.fall() > 0 && new Duel(LEVEL, of(WayOfLife.PACK), BattleSim.BODY).fall() < nightFall());

        Duel tank = new Duel(LEVEL, of(WayOfLife.TANK), BattleSim.BODY);
        tank.b.tick();
        tank.one.nerve = 0.01;
        tank.fall();
        for (int i = 0; i < 8; i++) tank.b.tick();
        check("a tank doesn't run, and strikes weaker", !tank.one.runs() && tank.one.vigour < 1 && tank.two.vigour == 1);

        Duel hides = new Duel(LEVEL, of(WayOfLife.STALKER), BattleSim.BODY);
        hides.b.tick();
        hides.one.nerve = hides.one.heart * 0.41;
        hides.fall();
        for (int i = 0; i < 4; i++) hides.b.tick();
        check("a hidden hunter slips away early, and hasn't run", hides.one.slips && !hides.one.runs() && !hides.ours.standing.contains(hides.one) && hides.a.stands());
        for (int i = 0; i < 20 * 16; i++) hides.b.tick();
        check("and comes back with heart, once", !hides.one.slips && hides.one.slipped && hides.ours.standing.contains(hides.one) && hides.one.nerve >= hides.one.heart * 0.69);

        Duel roar = new Duel(LEVEL, of(WayOfLife.PACK, Rhythm.DIURNAL, false, 2, 3), BattleSim.BODY);
        roar.b.tick();
        Fighter lead = roar.a.leader();
        lead.played = true;
        lead.x = roar.two.x + 3;
        lead.z = roar.two.z;
        double before = roar.two.nerve;
        roar.b.roar(lead);
        double after = roar.two.nerve;
        lead.roaredAt = -10_000;
        roar.b.roar(lead);
        check("a big one's roar frightens a foe, once", after < before && roar.two.nerve == after);
    }

    private record Crossed(int aloft, int under, boolean behind, double hurt) {}

    /** Eight of one line told to go round a line that holds: how many were in the air and underground at once, whether they then were past it, and what blows did to them on the way. */
    private static Crossed crossed(String troop, Ground g, boolean rain) {
        BattleSim s = Fights.of(g, side(troop + ":8", true), side("platebearers:16", false), 4);
        s.battle.rains(rain);
        Group us = s.battle.armies().get(0).groups().getFirst(), them = s.battle.armies().get(1).groups().getFirst();
        s.battle.give(them, Order.of(Order.Kind.HOLD, null, null));
        s.battle.give(us, Order.of(Order.Kind.GO_ROUND_LEFT, null, them));
        int aloft = 0, under = 0;
        boolean behind = false;
        double hurt = 0;
        var at = new java.util.HashMap<Fighter, Double>();
        for (int i = 0; i < 1600 && !s.battle.over(); i++) {
            for (Fighter f : us.members()) at.put(f, f.health);
            s.tick();
            int a = (int) us.members().stream().filter(Fighter::aloft).count(), u = (int) us.members().stream().filter(Fighter::under).count();
            for (Fighter f : us.members()) if (f.aloft() || f.under()) hurt += at.get(f) - f.health;
            if (aloft + under > 0 && a + u == 0 && us.members().stream().anyMatch(f -> f.up() && (f.x - them.x) * them.faceX + (f.z - them.z) * them.faceZ < 0)) behind = true;
            aloft = Math.max(aloft, a);
            under = Math.max(under, u);
        }
        return new Crossed(aloft, under, behind, hurt);
    }

    /** Fliers go over and diggers under a line, where sky and earth let them. */
    private static void crossings() {
        Ground open = Ground.level(FieldSize.LARGE);
        Crossed fly = crossed("swoopers", open, false), rain = crossed("swoopers", open, true), dig = crossed("delvers", open, false), walk = crossed("harriers", open, false);
        check("fliers cross over a line and come down behind it: " + fly, fly.aloft >= 6 && fly.under == 0 && fly.behind);
        check("no blow reaches them from a line that doesn't shoot: " + fly, fly.hurt <= 0);
        check("in the rain they stay down: " + rain, rain.aloft == 0);
        check("diggers go under it and come up behind: " + dig, dig.under >= 6 && dig.aloft == 0 && dig.behind && dig.hurt <= 0);
        check("nobody else does either: " + walk, walk.aloft == 0 && walk.under == 0);
    }

    private static double nightFall() {
        Duel d = new Duel(LEVEL, of(WayOfLife.PACK), BattleSim.BODY);
        d.b.hour(Hour.NIGHT);
        return d.fall();
    }

    private static void leaderFalls() {
        Battle b = new Battle(Ground.level(FieldSize.LARGE), FieldSize.LARGE, 1);
        Army a = b.army(FieldSide.SOUTH, true, Plan.Nature.city(5)), d = b.army(FieldSide.NORTH, false, Plan.Nature.city(5));
        Troop line = Troop.byId("maulers").orElseThrow();
        Group own = b.group(a, line, 12, BattleSim.BODY, true), far = b.group(a, line, 12, BattleSim.BODY, true), foes = b.group(d, line, 12, BattleSim.BODY, true);
        Fighter lord = b.hero(own, line, 5, BattleSim.BODY);
        b.deploy();
        b.fell(lord, true);
        java.util.Map<Fighter, Double> was = new java.util.HashMap<>();
        for (Group g : List.of(own, far, foes)) for (Fighter f : g.members()) was.put(f, f.nerve);
        b.leaderFell(lord);
        boolean all = true, heart = true;
        for (Group g : List.of(own, far)) for (Fighter f : g.members()) if (f != lord) all &= f.nerve < was.get(f);
        for (Fighter f : foes.members()) heart &= f.nerve >= was.get(f);
        check("when a side's lord falls among them, all of theirs lose heart, far off too", all);
        check("and nobody of the other side does", heart);
    }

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
        check("a small city's commander knows nothing but forward", Plan.Nature.city(1).knows().equals(java.util.Set.of(Plan.ALL_FORWARD)));
        check("a great city's knows them all", Plan.Nature.city(5).knows().size() == Plan.values().length);
        for (Plan.Nature n : new Plan.Nature[]{Plan.Nature.RAIDERS, Plan.Nature.city(2), Plan.Nature.city(4), Plan.Nature.player()}) {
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

    /** The commander weighs as the source does: the stronger go, the weaker wait if they may, and a plan lasts until another is half as good again. */
    private static void commanders() {
        for (Plan p : Plan.values()) check(p + " isn't for both sides to wait by", !p.waits() || p.openTo(false) && !p.openTo(true));
        check("the weaker of two waits when it was attacked", chosen("longhorns:12 sharpeyes:12", "maulers:36", false).waits());
        check("but not when it came to fight", !chosen("longhorns:12 sharpeyes:12", "maulers:36", true).waits());
        check("the stronger goes, attacked or not", !chosen("longhorns:36 sharpeyes:4", "maulers:12", false).waits());
        check("riders go first where there are most of them", chosen("harriers:30 longhorns:8", "maulers:30", true) == Plan.RIDERS_FIRST);
        check("shooters wear them down where there are most of them", chosen("sharpeyes:30 longhorns:8", "maulers:30", true) == Plan.WEAR_THEM_DOWN);

        BattleSim s = Fights.of(LEVEL, side("sharpeyes:30 longhorns:18", true), side("longhorns:12 maulers:4 sharpeyes:4", false), 3);
        Army a = s.battle.armies().get(1);
        s.tick();
        check("few against many wait", a.plan().waits());
        for (Fighter f : a.groups().getFirst().members()) f.shotAt = f.army.groups().getLast().members().getFirst().shotAt = 60;
        for (Fighter f : a.groups().get(1).members()) f.shotAt = 60;
        for (int i = 0; i < 200; i++) s.battle.tick();
        check("but not while they are shot at worse than they shoot: " + a.plan(), !a.plan().waits());

        s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.MIXED, false), 7);
        boolean blind = true, left = false;
        while (s.battle.metAt() > s.battle.now()) {
            s.tick();
            if (s.battle.now() == 1) for (Group g : s.battle.armies().get(1).groups()) blind &= !s.battle.sees(s.battle.armies().getFirst(), g);
            left |= s.battle.armies().getFirst().plan() == Plan.LEAVE_TOGETHER;
        }
        check("an attacker who sees nobody at first doesn't leave when it sees its equal", blind && !left);

        s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.WALL, false), 5);
        boolean earned = true;
        Plan[] was = new Plan[2];
        while (!s.battle.over()) {
            s.tick();
            for (Army o : s.battle.armies()) {
                Commander c = o.commander;
                if (was[o.id] != null && was[o.id] != o.plan()) earned &= c.scores().get(o.plan()) > 1.5 * c.scores().get(was[o.id]);
                was[o.id] = o.plan();
            }
        }
        check("a new plan has to be half as good again", earned);

        var problems = new java.util.ArrayList<String>();
        try (var in = BattleTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var section = new java.util.HashMap<String, Double>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("battles").entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            var brave = new java.util.HashMap<String, Double>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(BattleTests.class.getResourceAsStream("/data/primordia/civ_tuning.json"))).getAsJsonObject().getAsJsonObject("courage").entrySet().forEach(e -> brave.put(e.getKey(), e.getValue().getAsDouble()));
            check("and for courage", CourageTuning.read(brave, problems).equals(CourageTuning.USUAL) && problems.isEmpty() && brave.size() == CourageTuning.class.getRecordComponents().length);
            var skill = new java.util.HashMap<String, Double>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(BattleTests.class.getResourceAsStream("/data/primordia/civ_tuning.json"))).getAsJsonObject().getAsJsonObject("skill").entrySet().forEach(e -> skill.put(e.getKey(), e.getValue().getAsDouble()));
            check("and for skill", SkillTuning.read(skill, problems).equals(SkillTuning.USUAL) && problems.isEmpty() && skill.size() == SkillTuning.class.getRecordComponents().length);
            check("the mod's own file says the usual numbers for battles", BattleTuning.read(section, problems).equals(BattleTuning.USUAL) && problems.isEmpty() && section.size() == BattleTuning.class.getRecordComponents().length);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** What groups do by themselves in each part of a plan. */
    private static void groups() {
        check("a sum runs straight between its ends and no further", GroupMind.line(3, 4, 1, 10, 0.1) == 1 && Math.abs(GroupMind.line(7, 4, 1, 10, 0.1) - 0.55) < 1e-9 && Math.abs(GroupMind.line(20, 4, 1, 10, 0.1) - 0.1) < 1e-9);
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.WALL, false), 4);
        Army a = s.battle.armies().getFirst();
        s.battle.plan(a, Plan.PUSH_TOGETHER);
        Group line = a.groups().getFirst(), shots = a.groups().stream().filter(Group::shotsOnFoot).findFirst().orElseThrow(), riders = a.groups().stream().filter(Group::riders).findFirst().orElseThrow();
        boolean before = false, early = false, behind = false, shape = true, guard = true, rode = false;
        while (s.battle.metAt() > s.battle.now() && s.battle.now() < 6000) {
            s.tick();
            before |= shots.job() == Job.SCREEN;
            Group at = riders.job() == Job.GUARD_SIDE && riders.order().kind() == Order.Kind.CHARGE ? riders.order().target() : null;
            rode |= at != null;
            guard &= at == null || Math.hypot(at.x() - riders.postX, at.z() - riders.postZ) < 60;
            early |= !a.commander.joined && (riders.job() == Job.CHARGE || riders.job() == Job.GO_ROUND);
        }
        for (int i = 0; i < 300; i++) {
            s.tick();
            behind |= shots.job() == Job.SHOOT_BEHIND || shots.job() == Job.SKIRMISH;
            shape &= !line.fights() || line.job() != Job.CHARGE || line.order().kind() == Order.Kind.ADVANCE || line.order().kind() == Order.Kind.HOLD;
        }
        check("shooters go before the line while the enemy is far", before);
        check("and are out of its way when the lines meet", behind);
        check("riders guard the sides until then", !early);
        check("and ride at whoever comes close to their post, and nobody else", rode && guard);
        check("a line that goes in keeps its shape", shape);
        s.battle.plan(a, Plan.ALL_FORWARD);
        for (int i = 0; i < 20; i++) s.tick();
        check("all forward is for everybody", a.groups().stream().filter(Group::fights).allMatch(g -> g.job() == Job.CHARGE || g.job() == Job.CHASE));
    }

    /** The plan an army takes first against another on open ground. */
    private static Plan chosen(String ours, String theirs, boolean attacks) {
        BattleSim s = Fights.of(LEVEL, side(ours, attacks), side(theirs, !attacks), 3);
        s.tick();
        return s.battle.armies().getFirst().plan();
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

    /** A blow is wound up before it lands, so it can be seen coming, and a turned one leaves its striker open. */
    private static void blows() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.WALL, true), 11);
        java.util.Map<Fighter, Integer> since = new java.util.HashMap<>();
        boolean seen = true, held = true;
        while (!s.battle.over()) {
            s.battle.tick();
            int now = s.battle.now();
            for (Army a : s.battle.armies()) for (Fighter f : a.fighters()) {
                if (f.lands) seen &= now - since.getOrDefault(f, now) >= Melee.BACK - 1;
                if (f.winding(now) > 0) since.putIfAbsent(f, now);
                else since.remove(f);
                held &= !(f.guards(now) && f.winding(now) > 0);
            }
            s.act();
        }
        check("no blow lands without a wind-up", seen);
        check("nobody guards and winds up at once", held);
        // Only some kinds can be guarded, and the good ones make another when they see that theirs will be.
        double could = 0, turned = 0;
        for (var e : s.met.entrySet()) if (!e.getKey().startsWith("HEAVY") && !e.getKey().startsWith("SHOVE")) {
            could += e.getValue();
            if (e.getKey().endsWith("GUARDED")) turned += e.getValue();
        }
        check("some of those that can be guarded are: " + turned / could, turned / could > 0.12 && turned / could < 0.45);
    }

    /** Courage goes from one to the next: some run while the rest still hold, none of those comes back, and whoever is hurt is relieved. */
    private static void fear() {
        boolean back = false;
        int alone = 0, relieved = 0, groups = 0;
        for (int seed = 0; seed < 6; seed++) {
            BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.WALL, true), 20 + seed);
            java.util.Set<Group> some = new java.util.HashSet<>();
            java.util.Set<Fighter> ran = new java.util.HashSet<>();
            while (!s.battle.over()) {
                s.tick();
                for (Army a : s.battle.armies()) for (Fighter f : a.fighters()) if (f.runs()) ran.add(f);
                for (Fighter f : ran) back |= !f.runs() || f.group.standing.contains(f);
                for (Army a : s.battle.armies()) for (Fighter f : a.fighters()) if (f.runs() && !f.group.broken()) some.add(f.group);
            }
            groups += some.size();
            for (Army a : s.battle.armies()) for (Fighter f : a.fighters()) {
                if (f.runs) alone++;
                if (f.restUntil > 0) relieved++;
            }
        }
        System.out.printf("  in 6 battles %d ran, %d were relieved%n", alone, relieved);
        check("some run while the rest hold", alone > 20 && groups > 12);
        check("and nobody comes back", !back);
        check("the badly hurt are relieved", relieved > 12);
    }

    /** Whoever falls in the front rank is replaced from behind, and nobody else in it moves. */
    private static void ranks() {
        Battle b = Fights.of(LEVEL, side(Fights.WALL, true), side(Fights.WALL, true), 1).battle;
        Group g = b.armies().get(0).groups().getFirst();
        List<Fighter> before = List.copyOf(g.standing);
        int files = g.count() / 2;
        b.fell(before.get(1), true);
        boolean same = true;
        for (int i = 0; i < files; i++) if (i != 1) same &= g.standing.get(i) == before.get(i);
        check("the front rank keeps its places", same);
        check("one from behind steps up", before.indexOf(g.standing.get(1)) >= files);
    }

    /** An army that hasn't been seen isn't known. */
    private static void fog() {
        BattleSim s = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.MIXED, false), 3);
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
        Group e = a.enemy.groups().stream().filter(g -> s.battle.sees(a, g) && g.count() > 1).findFirst().orElseThrow();
        a.sight.look(s.battle.now());
        int count = e.count();
        a.sight.of(e).now = false;
        s.battle.fell(e.standing.getFirst(), true);
        check("nobody hears who falls out of sight", e.count() == count - 1 && s.battle.lastSeen(a, e).orElseThrow().count() == count);
    }

    /** Long bodies keep out of one another, in the ranks and when the lines meet, and still fight it out. */
    private static void longBodies() {
        Battle b = new Battle(LEVEL, FieldSize.LARGE, 12);
        for (FieldSide side : List.of(FieldSide.SOUTH, FieldSide.NORTH)) {
            Army a = b.army(side, side == FieldSide.SOUTH, Plan.Nature.city(3));
            for (String t : Fights.MIXED.split(" ")) b.group(a, dev.primordia.core.civ.war.Troop.byId(t.split(":")[0]).orElseThrow(), Integer.parseInt(t.split(":")[1]),
                    new Battle.Body(20, 2.4, 0.11, 1.5, 1.1, 2.8), true);
        }
        b.deploy();
        BattleSim s = new BattleSim(b, 12);
        long in = 0, all = 0;
        while (!b.over() && b.now() < 12_000) {
            s.tick();
            if (b.now() % 20 != 0) continue;
            List<Fighter> up = b.armies().stream().flatMap(a -> a.fighters().stream()).filter(Fighter::up).toList();
            for (Fighter f : up) {
                all++;
                if (up.stream().anyMatch(o -> o != f && o.off(f) < 0.6 * (f.half(o.x, o.z) + o.half(f.x, f.z)))) in++;
            }
        }
        check("long bodies fight it out", b.over() && s.blows > 30);
        check("and hardly ever stand deep in one another: " + in + " of " + all, in < all * 0.03);
    }

    /** A commander who knows nothing stands where it is. */
    private static void clueless() {
        Battle none = new Battle(LEVEL, FieldSize.LARGE, 8);
        Army lost = none.army(FieldSide.SOUTH, false, new Plan.Nature(java.util.Set.of()));
        Fights.bring(none, lost, Fights.WALL);
        Fights.bring(none, side(Fights.WALL, true), FieldSide.NORTH);
        none.deploy();
        none.tick();
        check("a commander who knows nothing still has a plan", lost.plan() != null);
    }

    /** A blow or shot gets the largest edge it has a right to, so nobody is safer with their back turned. */
    private static void shots() {
        Battle b = Fights.of(LEVEL, side(Fights.MIXED, true), side(Fights.MIXED, true), 1).battle;
        Fighter by = b.armies().get(0).fighters().getFirst();
        by.x = 0;
        by.z = 10;
        for (Group g : b.armies().get(1).groups()) {
            Fighter to = g.members().getFirst();
            to.x = to.z = to.faceX = 0;
            to.faceZ = 1;
            double front = Blows.shot(by, to, LEVEL);
            to.faceZ = -1;
            check("a shot into the back of " + g.type + " does no less", Blows.shot(by, to, LEVEL) >= front);
        }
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

    /** Nobody stays behind a rock for ever: on rough ground too a battle is won and lost. */
    private static void ends(Ground rough) {
        AtomicInteger drawn = new AtomicInteger();
        IntStream.range(0, 48).parallel().forEach(i -> {
            BattleSim s = Fights.of(rough, side(MIXES[i % 4], true), side(MIXES[(i / 4 + i) % 4], false), 200 + i);
            while (!s.battle.over()) s.tick();
            if (s.battle.won() == null) drawn.incrementAndGet();
        });
        check("battles on rough ground come to an end: " + drawn + " drawn of 48", drawn.get() <= 1);
    }

    /** What it is all for: the same troops beat as many who each run at the nearest. And it costs next to nothing. */
    private static void betterThanAMob(List<Ground> grounds) {
        AtomicInteger won = new AtomicInteger();
        long[] time = new long[2];
        double[] lost = new double[3];
        int n = grounds.size() * MIXES.length * 2;
        IntStream.range(0, n).parallel().forEach(i -> {
            String mix = MIXES[i % 4];
            BattleSim s = Fights.of(grounds.get(i / 8), side(mix, true), new Fights.Side("b", mix, 1, true, true), 40 + i);
            while (!s.battle.over()) s.tick();
            if (s.battle.won() != null) synchronized (lost) {
                for (Fighter f : s.battle.won().enemy.fighters()) if (!f.leader()) {
                    lost[0]++;
                    if (f.fallen()) lost[1]++;
                    if (f.runs()) lost[2]++;
                }
            }
            if (s.battle.won() != null && s.battle.won().id == 0) won.incrementAndGet();
            synchronized (time) {
                time[0] += s.minds;
                time[1] += s.battle.now();
            }
        });
        System.out.printf("  beat a mob in %d of %d, %.3f ms a tick for 48 a side%n", won.get(), n, time[0] / 1e6 / time[1]);
        System.out.printf("  of the beaten %.0f%% fell and %.0f%% ran%n", 100 * lost[1] / lost[0], 100 * lost[2] / lost[0]);
        check("the beaten don't stand to the last", lost[1] / lost[0] < 0.8 && lost[2] / lost[0] > 0.25);
        check("beats a mob far more often than not", won.get() >= n * 0.55);
        check("well under a millisecond a tick", time[0] / 1e6 / time[1] < 1);
    }

    /** What a fall and a flight are worth to whom. */
    private static void courage() {
        Fighter[] f = duel(BlowKind.QUICK, 0.9, 0.9);
        check("better soldiers feel less", Fear.resists(f[0]) == 1 + f[0].tier / 2.0);
        check("in a group as big as the figures were made for each counts once, and for more in a smaller one", Fear.weighs(100) == 1 && Fear.weighs(200) == 1 && Fear.weighs(8) > 4 && Fear.weighs(8) < 4.3);
        double least = 100, most = 0;
        BattleSim s = Fights.of(LEVEL, side("sand_levy:60", true), side("sand_levy:30", true), 3);
        check("before the horn nobody has lost any courage", s.battle.armies().stream().flatMap(a -> a.groups().stream()).allMatch(g -> g.nerve() > 99.9));
        s.battle.hearten(s.battle.armies().get(1).groups().getFirst(), 25);
        s.tick();
        for (Fighter o : s.battle.armies().get(0).groups().getFirst().all) {
            least = Math.min(least, o.nerve);
            most = Math.max(most, o.nerve);
        }
        check("they begin with 35 and up to 29 more, and a little for being more: " + least + " to " + most, least >= 36.6 && least < 42 && most > 60 && most <= 65.7);
        check("and for the morale of their army", s.battle.armies().get(1).groups().getFirst().all.stream().allMatch(o -> o.heart >= 58 && o.heart <= 88));

        Group us = s.battle.armies().get(0).groups().getFirst(), them = s.battle.armies().get(1).groups().getFirst();
        double[] fall = shaken(s, us, them, false), shot = shaken(s, us, them, true);
        check("a fall touches ten of either side: " + fall[0] + ", " + fall[1], fall[0] == 10 && fall[1] == 10);
        check("friends lose more than enemies gain", Math.abs(fall[2] / Fear.weighs(60) / (-fall[3] / Fear.weighs(30)) - 4 / 3.0) < 0.1);
        check("and a shot counts for two thirds", Math.abs(shot[2] / fall[2] - 2 / 3.0) < 0.05);

        Fighter low = us.standing.getFirst();
        low.nerve = low.heart / 2 - 3;
        double was = low.nerve;
        for (int i = 0; i < 20; i++) s.battle.tick();
        check("under half of what they had they find a little again", Math.abs(low.nerve - was - 0.4) < 0.1);
        for (int i = 0; i < 400; i++) s.battle.tick();
        check("up to that half", Math.abs(low.nerve - low.heart / 2) < 1e-6);
        low.nerve = 0;
        low.breaking = true;
        for (int i = 0; i < 4; i++) s.battle.tick();
        check("at nothing one runs, and its group holds", low.runs() && !us.standing.contains(low) && us.fights() && !us.broken());
    }

    /** One of a group falls: how many of each side feel it, and how much the first of those does. */
    private static double[] shaken(BattleSim s, Group us, Group them, boolean shot) {
        java.util.Map<Fighter, Double> was = new java.util.HashMap<>();
        for (Group g : List.of(us, them)) for (Fighter o : g.standing) was.put(o, o.nerve = 50);
        Fighter f = us.standing.stream().filter(o -> !o.captain).findFirst().orElseThrow(), by = them.standing.stream().filter(o -> !o.captain).findFirst().orElseThrow();
        s.battle.struck(by, f, 100, shot);
        s.battle.fell(f, false);
        double[] n = new double[4];
        for (Group g : List.of(us, them)) for (Fighter o : g.standing) if (Math.abs(o.nerve - was.get(o)) > 1e-9) {
            n[g == us ? 0 : 1]++;
            n[g == us ? 2 : 3] = was.get(o) - o.nerve;
        }
        return n;
    }

    /** Those who wait for a place on the field keep their side in it, and find their way to their group. */
    private static void waves() {
        BattleSim s = Fights.of(LEVEL, side("sand_levy:12", true), side(Fights.WALL, true), 8);
        Army few = s.battle.armies().getFirst();
        few.reserve(20);
        Group g = few.groups().getFirst();
        Troop levy = Troop.byId("sand_levy").orElseThrow();
        for (int i = 0; i < 1000; i++) s.tick();
        int stood = g.count();
        List<Fighter> come = s.battle.join(g, levy, 5, BattleSim.BODY);
        few.reserve(15);
        check("newcomers come in at their own edge, and count once they are with their group", g.count() == stood && g.came() == 17 && come.stream().allMatch(f -> f.x * few.home.x + f.z * few.home.z > s.battle.size.half() - 25));
        boolean with = false;
        for (int i = 0; i < 2400; i++) {
            s.tick();
            with |= come.stream().anyMatch(g.standing::contains);
        }
        check("they find their way to it", with);
        while (few.stands() && few.up() > 0 && s.battle.now() < 9000) s.tick();
        for (int i = 0; i < 700; i++) s.tick();
        check("a side with some still waiting isn't beaten", !s.battle.over() && !few.broken() && few.stands());
        s.battle.join(g, levy, 15, BattleSim.BODY);
        few.reserve(0);
        check("a group nobody was left of forms up again", g.fights() && !g.broken() && g.x() * few.home.x + g.z() * few.home.z > s.battle.size.half() - 25);
        while (!s.battle.over()) s.tick();
        check("and once the last wave is beaten it is over", s.battle.won() == few.enemy);
    }

    /** One of the attackers, one of the defenders and their battle, face to face, with a blow of that kind about to land. */
    private static Fighter[] duel(BlowKind kind, double wideBy, double wideTo) {
        return duel(kind, wideBy, wideTo, 3);
    }

    private static Fighter[] duel(BlowKind kind, double wideBy, double wideTo, long seed) {
        Battle b = new Battle(LEVEL, FieldSize.LARGE, seed);
        Army a = b.army(FieldSide.SOUTH, true, Plan.Nature.city(3)), e = b.army(FieldSide.NORTH, false, Plan.Nature.city(3));
        Troop t = Troop.byId("longhorns").orElseThrow();
        Fighter by = b.group(a, t, 1, new Battle.Body(20, 2.4, 0.11, 1.5, wideBy), false).members().getFirst();
        List<Fighter> them = b.group(e, t, 4, new Battle.Body(20, 2.4, 0.11, 1.5, wideTo), false).members();
        by.x = by.z = 0;
        by.faceX = 0;
        by.faceZ = 1;
        for (int i = 0; i < 4; i++) {
            Fighter o = them.get(i);
            o.x = new double[] {0, 1, -1, 0}[i];
            o.z = i == 3 ? -1.2 : 1.2; // two beside it, and one behind the striker
            o.faceX = 0;
            o.faceZ = -1;
        }
        by.foe = them.getFirst();
        by.blow = kind;
        fought = b;
        return new Fighter[] {by, them.get(0), them.get(1), them.get(2), them.get(3)};
    }

    private static Battle fought;

    /** What a player's own blows, charges and roars do. */
    private static void playersOwn() {
        int guarded = 0, many = 400;
        for (int i = 0; i < many; i++) {
            Fighter[] f = duel(BlowKind.QUICK, 0.9, 0.9, 3 + i);
            Fighter p = player(f[1], 0, 0);
            Battle.Blow blow = fought.played(p, f[1]);
            if (blow.met() == Battle.Met.GUARDED) guarded++;
            else if (blow.met() != Battle.Met.HIT || blow.times() != 1 || blow.knocks()) check("a plain blow from the front is a plain blow: " + blow, false);
        }
        check("about half of a player's blows from the front are turned aside: " + guarded, guarded > many * 0.35 && guarded < many * 0.75);

        Fighter[] f = duel(BlowKind.QUICK, 0.9, 0.9);
        Fighter p = player(f[1], 0, 0);
        f[1].guardUntil = 10;
        check("a guard that is up turns it aside", fought.played(p, f[1]).met() == Battle.Met.GUARDED && f[1].guardUntil == 0);
        check("and hits back at whoever struck", f[1].foe == p && f[1].answerUntil > 0);
        check("the rest of that swing still counts", fought.mayStrike(p));
        fought.tick();
        check("and then the player can't strike for a moment", !fought.mayStrike(p));
        for (int i = 0; i < Melee.TURNED; i++) fought.tick();
        check("but soon can again", fought.mayStrike(p));

        for (int how = 0; how < 3; how++) for (int seed = 0; seed < 20; seed++) {
            f = duel(BlowKind.QUICK, 0.9, 0.9, seed);
            p = player(f[1], 0, how == 0 ? 2.4 : 0);
            if (how == 1) f[1].openUntil = 10;
            if (how == 2) f[1].downUntil = 10;
            Battle.Blow blow = fought.played(p, f[1]);
            if (blow.met() != Battle.Met.HIT || blow.times() != 1.5) check("from behind, off its balance or down, it can't answer and is hurt more: " + how + " " + blow, false);
        }

        f = duel(BlowKind.QUICK, 0.9, 0.9);
        p = player(f[1], 0, 0);
        for (int i = 0; i < 40; i++) fought.moved(p, 0.28, true);
        Battle.Blow charge = fought.played(p, f[1]);
        check("a long sprint knocks down whoever it meets", charge.met() == Battle.Met.HIT && charge.knocks());
        p.bulk = 0.4;
        for (int i = 0; i < 40; i++) fought.moved(p, 0.28, true);
        charge = fought.played(p, f[3]);
        check("but not one much bigger, which is hurt as much", charge.met() == Battle.Met.HIT && !charge.knocks() && charge.times() == 1.5);
        p.bulk = 0.8;
        check("once", !fought.played(p, f[2]).knocks());
        for (int i = 0; i < 20; i++) fought.moved(p, 0.28, true);
        check("a short one doesn't", !fought.played(p, f[2]).knocks());
        for (int i = 0; i < 40; i++) fought.moved(p, 0.28, true);
        fought.moved(p, 0.2, false);
        check("nor does a walk after one", !fought.played(p, f[2]).knocks());
        for (int i = 0; i < 40; i++) fought.moved(p, 0.28, true);
        f[1].still = Blows.BRACE;
        check("a horn set against it stops it", Blows.braced(f[1]) && fought.played(p, f[1]).met() == Battle.Met.STOPPED);

        f = duel(BlowKind.QUICK, 0.9, 0.9);
        p = fought.leader(f[0].army, new Battle.Body(20, 2, 0.2, 2.5, 0.6));
        p.played = true;
        p.x = f[0].x + 5;
        p.z = f[0].z;
        check("one near the player who leads it is steadied", f[0].group.steadied(f[0]));
        f[0].nerve = f[1].nerve = 30;
        double heard = 30 + 25 / Fear.resists(f[0]);
        check("a roar steadies", fought.roar(p) && f[0].nerve == heard && f[1].nerve == 30);
        check("but not again so soon", !fought.roar(p) && f[0].nerve == heard);
        p.x = f[0].x + 20;
        check("and none of it from far off", !f[0].group.steadied(f[0]));
    }

    /** What a player taught their troops works in a battle, by size and once in ten seconds for each foe, and wins none by itself. */
    private static void lessons() {
        var all = java.util.Set.of(Talent.KIN_TRIP, Talent.KIN_HOLD, Talent.TWO_PIN);
        Fighter[] f = duel(BlowKind.QUICK, 0.9, 0.9);
        check("a plain blow holds nobody by itself", fought.lessons().landed(f[0], f[1], null, java.util.Set.of()) == Lessons.Came.NOTHING && !f[1].pinned(0));
        check("one who was taught the grip holds with it", fought.lessons().landed(f[0], f[1], null, java.util.Set.of(Talent.KIN_HOLD)) == Lessons.Came.HELD && f[1].held(19) && f[1].pinned(19) && !f[1].pinned(20) && !f[0].pinned(0));
        f[1].landsAt = 2;
        fought.tick();
        check("and the one held strikes nobody", f[1].landsAt < 0 && !f[1].lands);
        check("nor is it held again so soon", fought.lessons().landed(f[0], f[1], null, all) == Lessons.Came.NOTHING);
        for (int i = 0; i < 200; i++) fought.tick();
        f[0].blow = BlowKind.QUICK;
        f[1].downUntil = 0;
        check("but again in ten seconds", fought.lessons().landed(f[0], f[1], null, java.util.Set.of(Talent.KIN_HOLD)) == Lessons.Came.HELD);
        f = duel(BlowKind.QUICK, 0.9, 1.5);
        check("nobody bigger than they are", fought.lessons().landed(f[0], f[1], null, all) == Lessons.Came.NOTHING);
        f = duel(BlowKind.SWEEP, 0.9, 0.9);
        check("a sweep trips", fought.lessons().landed(f[0], f[1], null, all) == Lessons.Came.DOWN && f[1].downUntil == 30);
        check("and doesn't bite", fought.lessons().landed(f[0], f[2], null, java.util.Set.of(Talent.KIN_HOLD)) == Lessons.Came.NOTHING);
        f = duel(BlowKind.HEAVY, 0.9, 0.9);
        check("the second of two pins it, with any blow", fought.lessons().landed(f[0], f[1], f[0], all) == Lessons.Came.NOTHING && fought.lessons().landed(f[0], f[1], f[2], all) == Lessons.Came.HELD && f[1].pinned(39));
        Fighter p = player(f[1], 0, 0);
        check("nobody who leads", fought.lessons().landed(f[1], p, null, all) == Lessons.Came.NOTHING && !fought.lessons().trips(p, 30));

        f = duel(BlowKind.QUICK, 0.9, 0.9);
        p = player(f[1], 0, 0);
        f[0].foe = f[1];
        check("those who have hurt nobody yet go for whom their player strikes", fought.lessons().sends(p, f[3], x -> true, false) == 1 && f[0].foe == f[3]);
        f[3].health--;
        check("those who have stay at theirs", fought.lessons().sends(p, f[2], x -> true, false) == 0 && f[0].foe == f[3]);
        check("but turn on one who is down", fought.lessons().sends(p, f[2], x -> true, true) == 1 && f[0].foe == f[2]);
        check("and only theirs", fought.lessons().sends(p, f[1], x -> false, true) == 0 && f[0].foe == f[2]);
        f[0].z = -4;
        check("they leap at one, no further than it is", fought.lessons().leaps(p, f[1], x -> true).size() == 1 && f[0].foe == f[1] && f[0].thrownZ > 2 && f[0].z + f[0].thrownZ < f[1].z);
        f[0].foe = null;
        f[1].foe = p;
        check("whoever is after their player turns on them", fought.lessons().drawsOff(p, x -> true) == 1 && f[1].foe == f[0] && f[0].foe == f[1]);

        // As many as stand near a player: a third of an army of forty-eight.
        int[] won = new int[2];
        for (boolean taught : new boolean[] {false, true}) won[taught ? 1 : 0] = IntStream.range(0, 120).parallel().map(i -> {
            BattleSim s = Fights.of(LEVEL, side(MIXES[i % 4], true), side(MIXES[i % 4], false), 700 + i);
            Army a = s.battle.armies().get(i / 4 % 2);
            if (taught) s.taught = x -> x.army == a && x.id % 3 == 0;
            while (!s.battle.over()) s.tick();
            return s.battle.won() == a ? 1 : 0;
        }).sum();
        System.out.println("  taught what a player can teach, a third of an army wins " + won[1] + " of 120 even battles, and untaught " + won[0]);
        check("what is taught helps and doesn't win a battle alone", won[1] >= won[0] && won[1] <= 96);
    }

    /** A player on the other side of one, at a place. */
    private static Fighter player(Fighter against, double x, double z) {
        Fighter p = fought.leader(against.army.enemy, new Battle.Body(20, 2, 0.2, 2.5, 0.6));
        p.played = true;
        p.bulk = 0.8;
        p.x = x;
        p.z = z;
        return p;
    }

    /** Each kind of blow does what is said of it. */
    private static void kinds() {
        for (BlowKind k : BlowKind.values()) {
            Fighter[] f = duel(k, 0.9, 0.9);
            f[1].guardUntil = 5;
            Battle.Blow blow = fought.land(f[0]);
            check(k + " meets a guard: " + blow, blow.met() == (k.guarded() ? Battle.Met.GUARDED : k == BlowKind.HEAVY ? Battle.Met.BROKEN : Battle.Met.HIT));
            check(k + (k.guarded() ? " turned aside leaves its striker open" : " leaves whoever guards against it open"), (k.guarded() ? f[0] : f[1]).open(1));
            check("only a sweep reaches those beside", fought.swept(f[0]).size() == (k == BlowKind.SWEEP ? 2 : 0) && !fought.swept(f[0]).contains(f[4]));
        }
        Fighter[] f = duel(BlowKind.SHOVE, 0.9, 0.9);
        Battle.Blow blow = fought.land(f[0]);
        check("a shove throws one of the same size a block and a half back", Math.abs(f[1].thrownZ - 1.5) < 1e-6 && !blow.knocks());
        f = duel(BlowKind.SHOVE, 1.5, 0.9);
        check("and a lighter one goes down", fought.land(f[0]).knocks());
        f = duel(BlowKind.SHOVE, 0.9, 1.7);
        fought.land(f[0]);
        check("a much bigger one stays", f[1].thrownZ == 0 && !f[1].open(1));
        f = duel(BlowKind.SHOVE, 0.9, 0.9);
        f[1].still = 1000;
        fought.land(f[0]);
        check("and so does one with its horns set", f[1].thrownZ == 0 && !f[1].open(1));
        f = duel(BlowKind.HOLD, 0.9, 0.9);
        fought.land(f[0]);
        check("a hold pins both", f[0].holding(5) && f[1].held(5) && f[0].pinned(5) && f[1].pinned(5) && !f[1].pinned(40));
        fought.struck(f[1], f[0], 1, false);
        check("the one held can't free itself", f[1].held(5));
        fought.struck(f[2], f[0], 1, false);
        check("its neighbour can", !f[1].pinned(5) && !f[0].pinned(5));
        f = duel(BlowKind.QUICK, 0.9, 0.9);
        f[1].landsAt = 9;
        fought.struck(f[0], f[1], f[1].whole * 0.02, false);
        check("a light blow breaks off nothing", f[1].landsAt == 9);
        fought.struck(f[0], f[1], f[1].whole * 0.2, true);
        check("nor does a shot", f[1].landsAt == 9);
        fought.struck(f[0], f[1], f[1].whole * 0.2, false);
        check("a hard one does, and leaves it open", f[1].landsAt < 0 && f[1].open(1) && f[1].broken(0));
        f = duel(BlowKind.QUICK, 0.9, 0.9);
        f[1].landsAt = 9;
        f[1].blow = BlowKind.HEAVY;
        fought.struck(f[0], f[1], f[1].whole * 0.02, false);
        check("a quick one breaks off a slow one, however light", f[1].landsAt < 0 && f[1].open(1));
        for (Troop t : Troop.all()) check(t.id() + " has more than one kind of blow", dev.primordia.core.anim.FightStyle.of(t).kinds().size() > 1);
    }

    /** Which answers a troop knows goes by its tier, and all kinds of blow are made. */
    private static void answers() {
        java.util.Map<String, Integer> green = met("sand_levy:24"), best = met("sunwall:8 sunmaul:8 spire_horn:8");
        check("a Levy never steps aside: " + green, green.keySet().stream().noneMatch(k -> k.endsWith("DODGED")));
        int heavy = 0;
        for (var e : best.entrySet()) if (e.getKey().startsWith("HEAVY")) heavy += e.getValue();
        check("tier V steps aside from some heavy blows: " + best, best.getOrDefault("HEAVY DODGED", 0) > heavy * 0.05);
        check("and back from some sweeps", best.getOrDefault("SWEEP DODGED", 0) > 0);
        // Good ones guard more, and strike through more guards, so how many are caught on one says little. What changing a blow does shows without it.
        SkillTuning u = SkillTuning.now();
        java.util.Map<String, Integer> never;
        try {
            SkillTuning.use(SkillTuning.read(new java.util.HashMap<>(java.util.Map.of("changes_less", 1.0)), new java.util.ArrayList<>()));
            never = met("sunwall:8 sunmaul:8 spire_horn:8");
        } finally {
            SkillTuning.use(u);
        }
        check("tier V goes through more guards for changing its blow", share(best, "HEAVY BROKEN") > share(never, "HEAVY BROKEN") * 1.2);
        for (BlowKind k : List.of(BlowKind.QUICK, BlowKind.HEAVY, BlowKind.SHOVE, BlowKind.SWEEP)) check(k + " is made", best.getOrDefault(k + " HIT", 0) > 20);
    }

    /** What came of the blows of such an army against its like, over a few battles. */
    private static double share(java.util.Map<String, Integer> met, String what) {
        return met.getOrDefault(what, 0) / (double) met.values().stream().mapToInt(n -> n).sum();
    }

    private static java.util.Map<String, Integer> met(String troops) {
        java.util.Map<String, Integer> all = new java.util.TreeMap<>();
        IntStream.range(0, 4).parallel().forEach(i -> {
            BattleSim s = Fights.of(LEVEL, side(troops, true), side(troops, false), 40 + i);
            while (!s.battle.over()) s.tick();
            synchronized (all) {
                s.met.forEach((k, v) -> all.merge(k, v, Integer::sum));
            }
        });
        return all;
    }

    /** What is seen and heard of a blow says how hard it was. */
    private static void impacts() {
        Battle b = new Battle(LEVEL, FieldSize.LARGE, 1);
        Army a = b.army(FieldSide.SOUTH, true, Plan.Nature.city(3)), e = b.army(FieldSide.NORTH, false, Plan.Nature.city(3));
        Troop t = Troop.byId("longhorns").orElseThrow();
        Fighter small = b.group(a, t, 2, new Battle.Body(20, 2.4, 0.11, 1.5, 0.7), false).members().getFirst(), big = b.group(e, t, 2, new Battle.Body(20, 2.4, 0.11, 1.5, 1.8), false).members().getFirst();
        double hit = small.whole * 0.1 / SquadTuning.now().fieldHealth();
        Impact up = Impact.of(small, big, Impact.Kind.HIT, hit), down = Impact.of(big, small, Impact.Kind.HIT, hit), hard = Impact.of(big, small, Impact.Kind.HIT, hit * 4);
        check("a small striker moves a big one less than the other way round", up.shove() < down.shove() * 0.6);
        check("a hard blow throws further, up to half a block, and holds longer", hard.shove() > down.shove() && hard.shove() <= 0.5 && hard.hold() == 3 && down.hold() == 2 && hard.heavy() && !down.heavy());
        check("a guard is pushed back half as far", Math.abs(Impact.of(big, small, Impact.Kind.GUARDED, hit).shove() * 2 - down.shove()) < 1e-9);
        check("a charge throws hardest, and those beside it are pushed", Impact.of(small, big, Impact.Kind.CHARGED, hit).shove() == 0.5 && Impact.of(small, big, Impact.Kind.PUSHED, 0).shove() < 0.3);
    }

    /** What follows from how good a soldier is. */
    private static void levels() {
        BattleSim s = Fights.of(LEVEL, side("sand_levy:4", true), side("sunwall:4", true), 5);
        Fighter green = s.battle.armies().get(0).fighters().getFirst(), good = s.battle.armies().get(1).fighters().stream().filter(f -> f.tier == 5).findFirst().orElseThrow();
        check("a better one sees more blows", Skill.sees(green) > 0.5 && Skill.sees(good) > Skill.sees(green) && Skill.sees(good) < 1);
        check("and answers them better", Skill.answers(good) > Skill.answers(green) + 0.2 && Skill.answers(good) < 1);
        check("only a good one changes its blow", Skill.changes(green) == 0 && Skill.changes(good) > 0.2);
        check("and has its shield up more often", Skill.shields(good) > Skill.shields(green) && Skill.shields(good) < 1);
        boolean rises = true;
        for (int t = 2; t <= 6; t++) rises &= Skill.level(t) > Skill.level(t - 1) && Skill.takes(t) < Skill.takes(t - 1) && Skill.strays(t) < Skill.strays(t - 1);
        check("each tier shoots faster and straighter than the one below, and tier III as before", rises && Skill.takes(3) == 1 && Skill.strays(3) == 1);
    }

    private static Arms with(FightStyle... parts) {
        return Arms.of(new FightStyle.Kit(parts[0], List.of(parts), List.of(), 1, false, FightAccent.NONE));
    }

    /** What a fighter is armed with. */
    private static void arms() {
        Arms horn = with(FightStyle.HORN), club = with(FightStyle.CLUB), blade = with(FightStyle.BLADE), jaws = with(FightStyle.JAWS), shield = with(FightStyle.HORN, FightStyle.SHIELD);
        check("a horn reaches further than a club or a blade, and those further than jaws", horn.reach() > club.reach() && horn.reach() > blade.reach() && club.reach() > jaws.reach() && blade.reach() > jaws.reach());
        check("a club is slower and hits harder", club.slow() > blade.slow() && club.hits() > blade.hits() && club.crushes() && !blade.crushes());
        check("only a long point holds others off", horn.wards() && !club.wards() && !jaws.wards());
        check("a shield is held beside the weapon, at some cost", shield.shield() && shield.reach() == horn.reach() && shield.hits() < horn.hits() && shield.slow() > horn.slow());
        double bare = Arms.through(blade.kind(), 0) - Arms.through(club.kind(), 0);
        boolean falls = true;
        for (double a = 1; a < 40; a++) falls &= Arms.through(blade.kind(), a) < Arms.through(blade.kind(), a - 1) && Arms.through(club.kind(), a) > Arms.through(club.kind(), a - 1);
        check("bare, a cut does what a club does; the thicker the hide, the less of it and the more of the club", Math.abs(bare) < 1e-9 && falls);
    }

    /** Few against few: every fight ends, by whatever weapons, and a club beats a shield. */
    private static void bouts() {
        java.util.Set<BlowKind> knows = java.util.EnumSet.of(BlowKind.QUICK, BlowKind.SWEEP, BlowKind.HEAVY, BlowKind.SHOVE);
        FightStyle[] all = {FightStyle.HORN, FightStyle.CLUB, FightStyle.BLADE, FightStyle.SHIELD, FightStyle.JAWS};
        int never = 0, clubs = 0, runs = 100;
        for (int i = 0; i < runs; i++) {
            BoutSim b = new BoutSim(12, 400 + i);
            for (int k = 0; k < 6; k++) b.add(k % 2, 1 + i % 6, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), knows, with(all[(i + k) % all.length]), (k % 2 * 2 - 1) * 6, (k / 2 - 1) * 2.5);
            while (!b.over() && b.bout.now() < 6000) b.tick();
            if (!b.over()) never++;
            BoutSim d = new BoutSim(12, 900 + i);
            for (int k = 0; k < 2; k++) d.add(k, 5, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), knows, with(k == i % 2 ? FightStyle.CLUB : FightStyle.SHIELD), k * 12 - 6, 0);
            while (!d.over() && d.bout.now() < 6000) d.tick();
            if (d.bout.fighters().get(i % 2).up()) clubs++;
        }
        check("every bout of three against three ends: " + never + " didn't", never == 0);
        check("a club mostly beats a shield: " + clubs + " of " + runs, clubs > 50 && clubs < 90);
    }

    /** A player draws a blow to a side, holds it, lets go, changes it, and is guarded against and guards by sides. */
    private static void hands() {
        Hand h = new Hand();
        check("a blow is drawn to a side", h.draw(Side.LEFT, 4, 100) && h.drawn() && h.side() == Side.LEFT && h.least() == Hand.LEAST);
        check("a tap lands by itself once it has been drawn", h.loose() && !h.tick(100 + Hand.LEAST - 1) && !h.tick(100 + Hand.LEAST) && h.lands() && !h.away() && h.tick(100 + Hand.LEAST + Hand.LANDS));
        check("a quick weapon's blow makes up for the clicks it replaces", h.makes() == 1.5 && Hand.makes(1.2) == 1 && Hand.least(1) == 16);
        h.done();
        h.draw(Side.LEFT, 1.6, 200);
        double plain = h.makes();
        h.loose();
        h.tick(240);
        check("held for long it does more", h.makes() == plain * Hand.HELD);
        check("one asked for meanwhile waits its turn", h.draw(Side.HIGH, 1.6, 241) && h.side() == Side.LEFT && h.tick(244));
        h.done();
        h.tick(245);
        check("and is drawn then", h.drawn() && h.side() == Side.HIGH && h.away() && h.side() == null);
        h.draw(Side.LOW, 1.6, 300);
        check("a scratch breaks nothing off", !h.felt(0.04, 302) && h.drawn());
        check("a hit does", h.felt(0.06, 303) && !h.drawn());
        h.draw(Side.LOW, 1.6, 320);
        h.tick(320);
        check("but not twice in a row", !h.felt(0.3, 325) && h.drawn());
        h.away();
        h.guard(Side.LEFT, 400);
        h.guard(Side.HIGH, 420);
        check("a guard takes a moment to go over", h.guard(421, 0) == Side.LEFT && h.guard(421, 2) == Side.HIGH && h.guard(423, 0) == Side.HIGH);

        Aim aim = new Aim();
        aim.turned(3, 0.2);
        check("a flick to the right", aim.flicked(1) == Side.RIGHT && aim.flicked(4) == null);
        for (int i = 0; i < 3; i++) aim.turned(0, 0);
        check("is soon forgotten", aim.flicked(1) == null);
        aim.turned(0.5, -4);
        check("one up", aim.flicked(1) == Side.HIGH);
        aim.turned(-6, 0);
        check("one across says neither", aim.flicked(1) == null);
        check("the way they walk", Aim.pushed(-1, 0, false) == Side.LEFT && Aim.pushed(0, 1, false) == null && Aim.pushed(0, -1, true) == Side.LOW);

        int[] guarded = new int[7], fooled = new int[7];
        for (int tier = 1; tier <= 6; tier++) for (int i = 0; i < 400; i++) for (int how = 0; how < 2; how++) {
            Bout b = new Bout(12, 12, i * 7L + tier);
            Fighter p = b.add(0, 1, new Battle.Body(20, 1, 0.2, 2.5, 0.6), java.util.Set.of(), Arms.NONE), f = b.add(1, tier, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), java.util.Set.of(), Arms.NONE);
            p.played = true;
            p.faceZ = 1;
            f.z = 2;
            f.faceZ = -1;
            f.readyAt = 1000;
            p.own.draw(Side.LEFT, 1.6, 0);
            for (int t = 0; t < 40 && !p.lands; t++) {
                if (t == 9 && how == 1) p.own.draw(Side.HIGH, 1.6, b.now());
                if (t == (how == 1 ? 10 : 0)) p.own.loose();
                b.tick();
            }
            if (!p.lands) continue;
            boolean met = b.played(p, f).met() == Battle.Met.GUARDED;
            if (how == 0 && met) guarded[tier]++;
            if (how == 1 && met) fooled[tier]++;
        }
        check("the better ones guard more of what a player draws: " + java.util.Arrays.toString(guarded), guarded[1] > 40 && guarded[6] > guarded[1] + 60 && guarded[6] < 380);
        check("fewer follow it to another side, and the green hardly ever: " + java.util.Arrays.toString(fooled), fooled[1] < guarded[1] * 0.6 && fooled[3] < guarded[3] * 0.85 && fooled[6] > guarded[6] * 0.7);

        Bout b = new Bout(12, 12, 5);
        Fighter p = b.add(0, 1, new Battle.Body(20, 1, 0.2, 2.5, 0.6), java.util.Set.of(), Arms.NONE), f = b.add(1, 3, new Battle.Body(95, 3.5, 0.13, 1.5, 0.9, 1.6), java.util.Set.of(), Arms.NONE);
        p.played = true;
        p.faceZ = 1;
        f.z = 2;
        f.faceZ = -1;
        f.blow = BlowKind.QUICK;
        f.side = Side.LEFT;
        f.readyAt = 1000;
        p.own.draw(Side.RIGHT, 4, 0);
        p.own.loose();
        while (!p.own.lands()) b.tick();
        check("two blows from the same side cross", b.crossed(f, p) && f.open(b.now() + Melee.CROSSED - 1) && !f.open(b.now() + Melee.CROSSED) && p.own.side() == null && !b.crossed(f, p));
    }

    /** A line told to face right about: each takes a new place by a short way, and no end of it swings round. */
    private static void turns() {
        BattleSim s = Fights.of(Fights.place(FieldLand.MEADOW, 0, false, 0, 21), new Fights.Side("a", "frillwall:32", 5, true, false), new Fights.Side("b", "frillwall:4", 5, false, false), 7);
        Army a = s.battle.armies().get(0), b = s.battle.armies().get(1);
        Group g = a.fighters.getFirst().group;
        double x = g.x(), z = g.z(), fx = g.faceX, fz = g.faceZ;
        java.util.function.IntConsumer run = ticks -> {
            for (int t = 0; t < ticks; t++) {
                s.battle.tick();
                s.act();
                for (Fighter f : b.fighters) { // nowhere near
                    f.x = x + 500;
                    f.z = z + 500;
                }
            }
        };
        s.battle.give(g, Order.goTo(x, z, fx, fz, Shape.LINE));
        run.accept(160);
        double[][] from = g.all.stream().map(f -> new double[] {f.x, f.z}).toArray(double[][]::new);
        s.battle.give(g, Order.goTo(x, z, -fx, -fz, Shape.LINE));
        run.accept(160);
        double most = 0;
        boolean faces = true;
        for (int i = 0; i < from.length; i++) {
            Fighter f = g.all.get(i);
            most = Math.max(most, Math.hypot(f.x - from[i][0], f.z - from[i][1]));
            faces &= f.faceX * -fx + f.faceZ * -fz > 0.8;
        }
        check("a line that turns about faces the other way, and nobody in it has gone far: " + Math.round(most * 10) / 10.0 + " blocks", faces && most < 8);
    }

    /** Each tier is worth as many Levies as is set down for it: as many of it as that makes win about as often. Its wage is more from tier III, as in Bannerlord: what it saves is room in a party, and food. */
    private static void wages(List<Ground> grounds) {
        Troop levy = Troop.byId("sand_levy").orElseThrow();
        int n = 48;
        for (int tier : new int[] {3, 4, 5}) {
            double worth = BattleTuning.now().holds(tier);
            check("tier " + tier + " earns more than it is worth", Squad.Rank.at(tier).wage() > worth);
            List<Troop> better = Troop.all().stream().filter(t -> t.tier() == tier && !t.elite() && t.lands().contains("desert")).limit(3).toList();
            int many = (int) Math.round(24 / worth), levies = (int) Math.round(many * worth), each = Math.max(1, many / better.size());
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < better.size(); i++) s.append(better.get(i).id()).append(':').append(i == 0 ? many - each * (better.size() - 1) : each).append(' ');
            AtomicInteger won = new AtomicInteger();
            IntStream.range(0, n).parallel().forEach(i -> {
                BattleSim b = Fights.of(grounds.get(i % grounds.size()), side(s.toString().trim(), i % 2 == 0), side(levy.id() + ":" + levies, i % 2 == 1), 1000 + i);
                while (!b.battle.over()) b.tick();
                if (b.battle.won() == b.battle.armies().getFirst()) won.incrementAndGet();
            });
            check(many + " of tier " + tier + " are a match for " + levies + " Levies: they won " + won + " of " + n, won.get() > n * 0.15 && won.get() < n * 0.85);
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) passed.incrementAndGet();
        else {
            failed.incrementAndGet();
            System.out.println("FAILED: " + what);
        }
    }
}
