package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.Reefs;
import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.PoolFinds;
import dev.primordia.core.tidepool.PoolLife;
import dev.primordia.core.tidepool.PoolLight;
import dev.primordia.core.tidepool.OpenSea;
import dev.primordia.core.tidepool.PoolSenses;
import dev.primordia.core.tidepool.SeaSurface;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.MicroSwimmers.Role;
import dev.primordia.core.tidepool.SeaFlora;
import dev.primordia.core.tidepool.PoolJoy;
import dev.primordia.core.tidepool.SeaSculpt;
import dev.primordia.core.tidepool.SeaZoom;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolRules;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the life of the sea: the roster by growth step, feeding spots and micro-flora. Run with {@code ./gradlew seaLifeTests}. */
public final class SeaLifeTests {
    private static int passed, failed;

    public static void main(String[] args) {
        everyStepBringsSomethingNew();
        theGulperStaysBigger();
        newKindsAreValidSwimBodies();
        rollsFollowTheStep();
        feedingSpotsReward();
        floraIsStableAndVaried();
        theShowIsSoftAndSized();
        theSeabedShrinksAsYouGrow();
        floraIsBuiltAsShapes();
        plantEatersCanDefendThemselves();
        theViewGrowsWithYou();
        theWaterClearsAndIsLit();
        thePoolIsHeard();
        everyKindYouMeetIsExplained();
        crawlingOutTakesABreath();
        crawlingOutShakesAndRuns();
        smallLifeStaysInItsPlace();
        theOpenSeaDeepensAndStaysClear();
        theSurfaceGoesOnUnderBanks();
        theSurfaceIsDrawnInFewSquares();
        theSameWaterFromBothSides();
        everySeaHasReefs();
        aReefIsSolidAndOpen();
        whatIsOpenedInThePool();
        System.out.println("Sea life tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Past the Tide Pool: whole daylight near the top, less the deeper, and a swimmer always sees something. */
    static void whatIsOpenedInThePool() {
        var plain = MicroSwimmers.design(Kind.GRAZER, new Random(1));
        var fangs = MicroSwimmers.design(Kind.HUNTER, new Random(1));
        var LUMP = PoolFinds.Find.LUMP; var EGGS = PoolFinds.Find.EGGS; var ICE = PoolFinds.Find.ICE;
        check("a lump is too big for a hatchling", PoolFinds.bite(LUMP, 0, false, plain) == 0 && PoolFinds.bite(LUMP, 1, false, plain) == 0);
        check("unless it charges or has fangs", PoolFinds.bite(LUMP, 0, true, plain) == 1 && PoolFinds.bite(LUMP, 0, false, fangs) == 1 && PoolFinds.bite(LUMP, 0, true, fangs) == 2);
        check("and not from step 2", PoolFinds.bite(LUMP, 2, false, plain) == 1);
        check("ice takes a charge, and size or fangs", PoolFinds.bite(ICE, 4, false, fangs) == 0 && PoolFinds.bite(ICE, 3, true, plain) == 0 && PoolFinds.bite(ICE, 4, true, plain) == 3 && PoolFinds.bite(ICE, 1, true, fangs) == 3);
        check("anybody can eat eggs", PoolFinds.bite(EGGS, 1, false, plain) == 1);
        check("a hatchling finds lumps only, and ice is for cold water", PoolFinds.at(0, true).equals(List.of(LUMP)) && PoolFinds.at(4, false).equals(List.of(LUMP, EGGS)) && PoolFinds.at(1, true).size() == 3);
        check("two zaps melt it", 2 * PoolFinds.ZAP_MELT >= ICE.tough && PoolFinds.ZAP_MELT < ICE.tough);
        Random rng = new Random(7);
        Set<Kind> eggs = new java.util.HashSet<>(), ice = new java.util.HashSet<>();
        boolean calm = true, wears = true, known = true;
        for (int i = 0; i < 400; i++) {
            int step = i % 5;
            Kind e = PoolFinds.eggsOf(step, rng), f = PoolFinds.frozen(step, rng);
            eggs.add(e);
            ice.add(f);
            calm &= !e.mind().attacksSpawnlings();
            known &= f.fromStep <= step + 1 && e.fromStep <= step;
            for (Kind k : List.of(e, f)) {
                boolean any = false;
                for (int n = 0; n < 12 && !any; n++) any = dev.primordia.core.tidepool.SwimParts.dropFrom(MicroSwimmers.design(k, rng), Set.of(), 0, 0).isPresent();
                wears &= any;
            }
        }
        check("eggs are of kinds that hurt nobody", calm && eggs.size() == 3);
        check("what is in them, and in the ice, has a part to find: " + ice, wears && ice.size() >= 6);
        check("and is of this water", known);
        // Two minutes apart at least, so it is a third at most of what is eaten meanwhile, at 45 growth a minute and more.
        int most = Math.max(LUMP.tough * PoolFinds.CRACK_BITS + PoolFinds.BROKEN_BITS, Math.max(EGGS.tough * PoolFinds.EGG_BITS, PoolFinds.ICE_BITS)) * dev.primordia.core.tidepool.TidePoolRules.PLANT_GROWTH;
        check("it changes the pace little: " + most, most <= 0.35 * 45 * PoolFinds.WAIT_TICKS / 1200.0);
    }

    static void theOpenSeaDeepensAndStaysClear() {
        check("daylight is whole near the surface", OpenSea.daylight(0) == 1 && OpenSea.daylight(10) == 1);
        boolean falls = true;
        for (int d = 1; d <= OpenSea.LOOK_UP; d++) falls &= OpenSea.daylight(d) <= OpenSea.daylight(d - 1) && OpenSea.daylight(d) > 0.3;
        check("it fades with depth and never goes out in open water", falls && OpenSea.daylight(40) < 0.8);
        check("a creature sees further than the biggest Spawnling by day", OpenSea.murk(1, 1, true) > PoolSenses.murk(5, 0));
        check("less far by night, less still with no light at all", OpenSea.murk(1, 1, true) > OpenSea.murk(0, 1, true) && OpenSea.murk(0, 1, true) > OpenSea.murk(0, 0, true) && OpenSea.murk(0, 0, true) >= 40);
        check("a body that swims sees further and brighter than one that doesn't", OpenSea.murk(0, 0, true) > OpenSea.murk(0, 0, false) && OpenSea.sight(0, 0, true) > OpenSea.sight(0, 0, false));
        check("its sight in dark water never fails", OpenSea.sight(0, 0, true) > 0.2 && OpenSea.sight(1, 1, true) <= 1);
    }

    /** Water under a block is lit from the open water beside it, less the further in, and only at the same height. */
    static void theSurfaceGoesOnUnderBanks() {
        int n = 20;
        float[] height = new float[n * n], lit = new float[n * n];
        // Open water in the first four rows, a roof over the rest, and in the last column the underside of a ledge deep down.
        for (int i = 0; i < n * n; i++) {
            height[i] = i % n == n - 1 ? 40 : 62.9f;
            lit[i] = i / n < 4 ? 1 : 0;
            if (i % n == n - 1) lit[i] = 0;
        }
        height[10 * n + 5] = Float.NaN;
        SeaSurface.spread(height, lit, n);
        boolean falls = true;
        for (int x = 4; x < n; x++) falls &= lit[x * n + 9] <= lit[(x - 1) * n + 9] && lit[(x - 1) * n + 9] - lit[x * n + 9] < 0.1;
        check("the first block under a bank is nearly as bright as open water, and no step is a hard edge", lit[4 * n + 9] > 0.9 && falls);
        check("far in under a roof there is none", lit[18 * n + 9] == 0);
        check("it goes round a pillar", lit[11 * n + 5] > 0.2);
        check("a ledge at another height stays dark", lit[2 * n + n - 1] == 0 && lit[8 * n + n - 1] == 0);
        check("the edge between open and covered water has one brightness from both sides",
                SeaSurface.corner(height, lit, n, 4, 9, 62.9f) == 1 && SeaSurface.corner(height, lit, n, 5, 9, 62.9f) == lit[4 * n + 9]);
        boolean same = true;
        for (int in = 1; in <= 12; in++) same &= Math.abs(SeaSurface.covered(14 - in) - lit[(3 + in) * n + 9]) < 1e-3;
        check("the game's own light under a bank gives the same as counting blocks", same && SeaSurface.covered(15) == 1 && SeaSurface.covered(0) == 0);
    }

    static void theSurfaceIsDrawnInFewSquares() {
        int n = OpenSea.CELL;
        float[] height = new float[n * n], lit = new float[n * n];
        java.util.Arrays.fill(height, 62.9f);
        java.util.Arrays.fill(lit, 1);
        check("open sea is one square a cell", SeaSurface.pieces(height, lit, n).length == 1);
        java.util.Random r = new java.util.Random(4);
        boolean whole = true;
        for (int run = 0; run < 50; run++) {
            for (int i = 0; i < n * n; i++) {
                int k = r.nextInt(4);
                height[i] = k == 0 ? Float.NaN : k == 1 ? 60.9f : 62.9f;
                lit[i] = r.nextInt(3) / 2f;
            }
            int[] times = new int[n * n];
            for (SeaSurface.Piece p : SeaSurface.pieces(height, lit, n))
                for (int x = p.x(); x < p.x() + p.wide(); x++) for (int z = p.z(); z < p.z() + p.wide(); z++) {
                    times[x * n + z]++;
                    whole &= height[x * n + z] == p.y() && lit[x * n + z] == p.lit();
                }
            for (int i = 0; i < n * n; i++) whole &= times[i] == (Float.isNaN(height[i]) || lit[i] <= 0 ? 0 : 1);
        }
        check("by a coast every block of water is drawn once, at its own height and light, and no land is", whole);
    }

    static void theSameWaterFromBothSides() {
        check("the surface is drawn as far as anyone sees", OpenSea.SURFACE >= OpenSea.murk(1, 1, true));
        check("overhead the world above shows, and along the surface the water does", OpenSea.seen(1) == 1 && OpenSea.seen(0) == 0 && OpenSea.veil(1) < 0.15 && OpenSea.veil(0) > 0.5);
        check("the shimmer stays when one sees through it", OpenSea.ripples(1) > 0.3 && OpenSea.ripples(1) < OpenSea.ripples(0));
        check("crossing the surface changes nothing at once, and it ends whole on both sides", OpenSea.dipped(0, true) == OpenSea.dipped(1, false) && OpenSea.dipped(1, true) == 1 && OpenSea.dipped(0, false) == 0);
        check("it ends without an edge", OpenSea.fade(0, 100) == 1 && OpenSea.fade(100, 100) == 0 && OpenSea.fade(98, 100) < 0.05);
        boolean even = true;
        double was = OpenSea.between(256, 67, 0);
        for (int i = 1; i * OpenSea.DIP <= 1; i++) {
            double now = OpenSea.between(256, 67, i * OpenSea.DIP);
            even &= now < was && now > was * 0.8;
            was = now;
        }
        check("going under, the view closes in step by step", Math.abs(OpenSea.between(256, 67, 0) - 256) < 1e-6 && Math.abs(was - 67) < 1e-6 && even);
    }

    static void everySeaHasReefs() {
        boolean all = true;
        for (String sea : List.of("ocean", "warm_ocean", "lukewarm_ocean", "cold_ocean", "frozen_ocean", "deep_ocean", "deep_lukewarm_ocean", "deep_cold_ocean", "deep_frozen_ocean")) all &= Reefs.of(sea) != null;
        check("every sea has a reef of its own, and no other place", all && Reefs.of("beach") == null && Reefs.of("river") == null);
        Set<Reefs.Spot> spots = new java.util.HashSet<>();
        boolean named = true;
        for (int x = -640; x < 640; x += 16) for (int z = -640; z < 640; z += 16) spots.addAll(Reefs.near(7, x, z));
        double nearest = Double.MAX_VALUE;
        for (Reefs.Spot a : spots) {
            for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2)
                named &= Reefs.near(7, Math.floorDiv(a.x() + dx * 18, 16) * 16, Math.floorDiv(a.z() + dz * 18, 16) * 16).contains(a);
            for (Reefs.Spot b : spots) if (a != b) nearest = Math.min(nearest, Math.max(Math.abs(a.x() - b.x()), Math.abs(a.z() - b.z())));
        }
        check("three squares in four have one: " + spots.size(), spots.size() > 160 && spots.size() < 230);
        check("every chunk under a reef knows of it", named);
        check("two reefs never touch: " + nearest, nearest >= 2 * Reefs.REACH);
    }

    static void aReefIsSolidAndOpen() {
        int n = Reefs.REACH, most = 0, least = Integer.MAX_VALUE, loose = 0, rock = 0, glow = 0, high = 0;
        boolean kept = true, same = true;
        for (Reefs.Kind kind : Reefs.Kind.values()) for (int room : new int[]{Reefs.LEAST, 16, 30}) for (long seed = 1; seed <= 8; seed++) {
            var reef = new Reefs.Reef(seed * 977, kind, room);
            var again = new Reefs.Reef(seed * 977, kind, room);
            boolean[][][] there = new boolean[2 * n + 3][room + 2][2 * n + 3], held = new boolean[2 * n + 3][room + 2][2 * n + 3];
            var walk = new java.util.ArrayDeque<int[]>();
            int count = 0;
            for (int x = -n - 1; x <= n + 1; x++) for (int z = -n - 1; z <= n + 1; z++) for (int y = 0; y <= room; y++) {
                boolean r = there[x + n + 1][y][z + n + 1] = reef.rock(x, y, z);
                same &= r == again.rock(x, y, z);
                if (r) {
                    count++;
                    high = Math.max(high, y);
                    kept &= y < room - Reefs.OVER && Math.abs(x) <= n && Math.abs(z) <= n;
                    if (y == 0) walk.add(new int[]{x + n + 1, 0, z + n + 1});
                } else if (y > 0 && there[x + n + 1][y - 1][z + n + 1]) {
                    String on = reef.growth(x, y, z, true);
                    if (on != null && on.endsWith("anemone")) glow++;
                }
            }
            int reached = 0;
            while (!walk.isEmpty()) {
                int[] p = walk.poll();
                if (p[0] < 0 || p[1] < 0 || p[2] < 0 || p[0] >= there.length || p[1] > room || p[2] >= there.length || !there[p[0]][p[1]][p[2]] || held[p[0]][p[1]][p[2]]) continue;
                held[p[0]][p[1]][p[2]] = true;
                reached++;
                for (int i = 0; i < 6; i++) walk.add(new int[]{p[0] + (i == 0 ? 1 : i == 1 ? -1 : 0), p[1] + (i == 2 ? 1 : i == 3 ? -1 : 0), p[2] + (i == 4 ? 1 : i == 5 ? -1 : 0)});
            }
            loose += count - reached;
            rock += count;
            most = Math.max(most, count);
            least = Math.min(least, count);
        }
        check("the same reef twice", same);
        check("it stays in its place and under the surface", kept);
        check("it stands up in deep water: " + high, high >= 12);
        check("hardly a block of it floats: " + loose + " of " + rock, loose < rock * 0.01);
        check("there is room to swim in it, and rock to hide in: " + least + " to " + most, least > 250 && most < 9000);
        check("anemones grow on it", glow > 100);
    }

    static void crawlingOutShakesAndRuns() {
        check("the view is still before the first pull and after the last", PoolSenses.heave(0)[0] == 0 && PoolSenses.heave(PoolSenses.RISE_TICKS)[0] == 0 && PoolSenses.heave(PoolSenses.RISE_TICKS)[1] == 0);
        double early = 0, late = 0;
        for (int t = 0; t <= PoolSenses.RISE_TICKS; t++) {
            double by = Math.abs(PoolSenses.heave(t)[0]);
            if (t < PoolSenses.RISE_TICKS / 3) early = Math.max(early, by);
            if (t > PoolSenses.RISE_TICKS * 2 / 3) late = Math.max(late, by);
        }
        check("each pull is weaker than the last", early > 3 && early < 10 && late < early / 3);
        check("the sea slides off the view", PoolSenses.sheet(0) == 1 && PoolSenses.sheet(6) > 0 && PoolSenses.sheet(12) == 0);
        boolean seen = false, falls = true, gone = true;
        for (int i = 0; i < PoolSenses.DROPS; i++) {
            seen |= PoolSenses.drop(i, 5).solid() > 0.5;
            falls &= PoolSenses.drop(i, 50).y() > PoolSenses.drop(i, 5).y();
            gone &= PoolSenses.drop(i, PoolSenses.RUN_TICKS).solid() == 0;
        }
        check("drops run down the view and are gone in the end", seen && falls && gone);
    }

    static void smallLifeStaysInItsPlace() {
        boolean inside = true, steady = true;
        int specks = 0, motes = 0, blocks = 0;
        for (int x = -12; x < 12; x++) for (int z = -12; z < 12; z++) for (int t = 0; t < 200; t += 40) {
            PoolLife.Speck k = PoolLife.speck(x, 40, z, t, 1);
            blocks++;
            steady &= (k == null) == (PoolLife.speck(x, 40, z, t + 7, 0) == null);
            if (k == null) continue;
            specks++;
            if (k.mote()) motes++;
            inside &= k.x() >= x && k.x() <= x + 1 && k.y() >= 40 && k.y() <= 41 && k.z() >= z && k.z() <= z + 1;
        }
        check("plankton wanders inside its own block of water", inside && steady);
        check("most water has plankton, and a little of it is bright", specks > blocks * 0.7 && motes > 0 && motes < specks / 4);
        boolean climbs = true, over = true, fades = true;
        for (int i = 0; i < PoolLife.BUBBLES; i++) for (double t = 0; t < 12; t += 0.25) {
            PoolLife.Bubble a = PoolLife.bubble(3, 50, -4, i, t), b = PoolLife.bubble(3, 50, -4, i, t + 0.05);
            climbs &= b.y() > a.y() || a.y() > 51 + PoolLife.CLIMB * 0.9;
            over &= Math.abs(a.x() - 3.5) < 0.2 && Math.abs(a.z() + 3.5) < 0.2 && a.y() >= 51 && a.y() <= 51 + PoolLife.CLIMB;
            fades &= a.bright() >= 0 && a.bright() <= 1;
        }
        check("bubbles climb from their vent and stay over it", climbs && over && fades);
        check("a shape turns away before it is close enough to make out", PoolLife.PASS_SHY < PoolLife.PASS_AT && PoolLife.PASS_LEAST < PoolLife.PASS_MOST);
        shapesSwim();
        // A shoal keeps together, but no two of it keep their distance as if they were one body.
        boolean together = true, loose = true;
        for (int i = 0; i < 11; i++) for (int j = 0; j < i; j++) {
            double least = 99, most = 0;
            for (double t = 0; t < 12; t += 0.1) {
                double[] p = PoolLife.place(i, t), q = PoolLife.place(j, t);
                double d = Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
                least = Math.min(least, d);
                most = Math.max(most, d);
            }
            together &= most < 4;
            loose &= most - least > 0.1;
        }
        check("a passing shoal keeps together", together);
        check("a passing shoal does not move as one body", loose);
    }

    /** The shapes at the edge of the murk are never ticked by the game, so all that moves their bodies is {@link PoolLife#swim}. */
    private static void shapesSwim() {
        for (Kind kind : List.of(Kind.GRAZER, Kind.GULPER)) {
            boolean swims = true, own = true;
            for (int n = 0; n < 12; n++) {
                var g = MicroSwimmers.design(kind, new Random(n));
                var rig = new dev.primordia.core.anim.CreatureRig(g, LookPreview.PARTS);
                var one = new dev.primordia.core.anim.RigAnimator();
                var other = new dev.primordia.core.anim.RigAnimator();
                for (int t = PoolLife.swum(0); t > 0; t--) PoolLife.swim(one, rig.plan(), g.spineLength(), PoolLife.PASS_SPEED, 0, 0, 0);
                for (int t = PoolLife.swum(1); t > 0; t--) PoolLife.swim(other, rig.plan(), g.spineLength(), PoolLife.PASS_SPEED, 0, 0, 0);
                own &= tail(rig, one).sub(tail(rig, other)).length() > 0.02 * g.spineLength();
                double least = 9, most = -9;
                for (int t = 0; t < 20; t++) {
                    PoolLife.swim(one, rig.plan(), g.spineLength(), PoolLife.PASS_SPEED, 0, 0, 0);
                    double x = tail(rig, one).x();
                    least = Math.min(least, x);
                    most = Math.max(most, x);
                }
                swims &= most - least > 0.08 * g.spineLength();
            }
            check("a passing " + kind + " beats its tail", swims);
            if (kind == Kind.GRAZER) check("two of a shoal don't beat as one", own); // a Gulper passes alone
        }
    }

    private static dev.primordia.core.anim.Vec3 tail(dev.primordia.core.anim.CreatureRig rig, dev.primordia.core.anim.RigAnimator body) {
        return rig.pose(body.motion(1), dev.primordia.core.anim.CreatureRig.FLAT).spine().get(0);
    }

    static void theViewGrowsWithYou() {
        boolean further = true, wider = true;
        for (int s = 1; s <= TidePoolRules.STEPS; s++) {
            further &= PoolSenses.murk(s, 0) > PoolSenses.murk(s - 1, 0);
            wider &= PoolSenses.view(s) > PoolSenses.view(s - 1);
        }
        check("every step pushes the murk back and widens the view", further && wider);
        check("full size has the player's own field of view", PoolSenses.view(TidePoolRules.STEPS) == 1 && PoolSenses.view(9) == 1);
        check("a hatchling's feeding spot is inside its murk", PoolSenses.murk(0, PoolSenses.clarity(FeedingSpots.SENSE_BASE + 6)) > FeedingSpots.maxDistance(0));
        check("most new swimmers come out of a hatchling's murk", PoolSenses.murk(0, 2) <= MicroSwimmers.SPAWN_MAX);
        check("better eyes see further", PoolSenses.clarity(FeedingSpots.SENSE_BASE + 14) > PoolSenses.clarity(FeedingSpots.SENSE_BASE + 6) && PoolSenses.clarity(0) == 0);
        double v = 0;
        for (int i = 0; i < PoolSenses.WIDEN_TICKS + 1; i++) v = PoolSenses.widen(v, 1);
        check("the view eases to a new step and stops there", v == 1 && PoolSenses.widen(0, 1) < 0.1);
        check("a new hatchling's view closes at once", PoolSenses.widen(5, 0) == 0);
    }

    static void theWaterClearsAndIsLit() {
        PoolLight.Water young = PoolLight.water(0, 1, 1, 0x3F76E4), grown = PoolLight.water(1, 1, 1, 0x3F76E4), night = PoolLight.water(0, 0, 1, 0x3F76E4), cave = PoolLight.water(1, 1, 0, 0x3F76E4);
        check("a hatchling's murk is green, a grown Spawnling's water blue", young.level()[1] >= young.level()[2] * 0.95 && grown.level()[2] > grown.level()[1]);
        check("night and caves are darker than day", sum(night.level()) < sum(young.level()) * 0.6 && sum(cave.level()) < sum(night.level()));
        check("it is lighter above and darker below", sum(PoolLight.murk(young, 1, 0, 1)) > sum(young.level()) && sum(PoolLight.murk(young, -1, 0, 1)) < sum(young.level()));
        check("the horizon is the colour far land fades to", java.util.Arrays.equals(PoolLight.murk(young, 0, 1, 1), young.level()));
        check("the sky shows overhead only", PoolLight.window(1) == 1 && PoolLight.window(0.2) == 0);
        byte[] net = PoolLight.net(0);
        long lit = 0, seam = 0, inside = 0;
        for (int i = 0; i < PoolLight.NET; i++) {
            for (int k = 0; k < PoolLight.NET; k++) lit += net[i * PoolLight.NET + k] & 255;
            seam += Math.abs((net[i * PoolLight.NET] & 255) - (net[i * PoolLight.NET + PoolLight.NET - 1] & 255));
            inside += Math.abs((net[i * PoolLight.NET + 20] & 255) - (net[i * PoolLight.NET + 21] & 255));
        }
        double mean = lit / 255.0 / net.length;
        check("the net of light is lines on a dark ground (" + mean + ")", mean > 0.02 && mean < 0.5);
        check("the net repeats without a seam (" + seam + ", " + inside + ")", seam < inside * 3 + 400);
        check("the net's last picture leads back to the first", java.util.Arrays.equals(net, PoolLight.net(PoolLight.FRAMES)));
        int shafts = 0;
        for (int x = 0; x < 40; x++) for (int z = 0; z < 40; z++) if (PoolLight.shaft(x, z) != null) shafts++;
        check("some cells have a shaft of sun, most don't (" + shafts + ")", shafts > 500 && shafts < 1100);
        check("light goes down", PoolLight.slant(0.2)[1] < 0 && PoolLight.slant(0.8)[1] < 0);
    }

    private static float sum(float[] c) {
        return c[0] + c[1] + c[2];
    }

    static void thePoolIsHeard() {
        check("the pulse quickens and grows louder as a hunter closes", PoolSenses.pulseTicks(1) < PoolSenses.pulseTicks(5) && PoolSenses.pulseTicks(5) < PoolSenses.pulseTicks(10)
                && PoolSenses.pulseVolume(1) > PoolSenses.pulseVolume(10) && PoolSenses.pulseVolume(99) > 0);
        check("bigger is deeper, within what the game can play", PoolSenses.giantPitch(2) > PoolSenses.giantPitch(8) && PoolSenses.giantPitch(1000) >= 0.5f && PoolSenses.giantPitch(0) <= 2);
        check("one layer of music for a hatchling, one more each step", PoolSenses.layers(0) == 1 && PoolSenses.layers(TidePoolRules.STEPS) == 6 && PoolSenses.layers(99) == 6);
    }

    /** The Journal says what every kind does once it is met, so no kind may lack its line. */
    static void everyKindYouMeetIsExplained() {
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        for (Kind k : Kind.values())
            if (PoolSenses.met(k)) check("the Journal explains " + k.name, lang.contains("\"primordia.msg.tidepool.about." + k.name().toLowerCase(java.util.Locale.ROOT) + "\""));
        check("a Linkworm's segments are not met by themselves", !PoolSenses.met(Kind.LINK_SEGMENT));
    }

    static void crawlingOutTakesABreath() {
        check("the eyes rise from the water's edge to land height", PoolSenses.rise(0) == 0 && PoolSenses.rise(PoolSenses.RISE_TICKS) == 1 && PoolSenses.rise(10) < PoolSenses.rise(30));
        check("the light dazzles, then clears", PoolSenses.dazzle(0) == 1 && PoolSenses.dazzle(PoolSenses.DAZZLE_TICKS) == 0 && PoolSenses.dazzle(10) > PoolSenses.dazzle(40));
    }

    static void everyStepBringsSomethingNew() {
        boolean each = true;
        for (int s = 1; s < TidePoolRules.STEPS; s++) each &= !MicroSwimmers.newAt(s).isEmpty();
        check("each growth step from 1 to 4 brings a new kind", each);
        check("a hatchling meets Glimmerfry, Needlemaws, Driftjaws and Pebbleshells", MicroSwimmers.kindsAt(0).equals(List.of(Kind.GRAZER, Kind.HUNTER, Kind.DRIFTJAW, Kind.PEBBLESHELL)));
        check("by step 4 every kind lives in the water (segments come with their Linkworm; the Old One is sent, not rolled)", MicroSwimmers.kindsAt(4).size() == Kind.values().length - 2);
        check("the water fills up as you grow", MicroSwimmers.maxNearby(4) > MicroSwimmers.maxNearby(0));
        Set<Role> threats = EnumSet.noneOf(Role.class);
        for (Kind k : Kind.values()) if (k.threat()) threats.add(k.role);
        check("prey and three kinds of threat", threats.containsAll(List.of(Role.HUNTER, Role.DRIFTER, Role.AMBUSH, Role.APEX)));
    }

    static void theGulperStaysBigger() {
        check("the Gulper is bigger than a full-grown Spawnling", Kind.GULPER.height > TidePoolRules.height(TidePoolRules.STEPS));
        check("the Gulper hunts Spawnlings from its own step on, never a hatchling",
                !Kind.GULPER.chases(0) && !Kind.GULPER.chases(3) && Kind.GULPER.chases(4) && Kind.GULPER.chases(TidePoolRules.STEPS));
        check("a Lurkjaw leaves Spawnlings below its step alone", !Kind.LURKJAW.chases(2) && Kind.LURKJAW.chases(3));
        check("it only turns up late", Kind.GULPER.fromStep >= 4);
        check("a second apex hunts the weeds", Kind.KELPCOIL.role == Role.APEX && Kind.KELPCOIL.weedHunter() && !Kind.GULPER.weedHunter());
        check("the Kelpcoil only turns up at step 4", Kind.KELPCOIL.fromStep == 4 && !Kind.KELPCOIL.chases(3) && Kind.KELPCOIL.chases(4));
        check("the Kelpcoil is a smaller, weaker apex than the Gulper", Kind.KELPCOIL.health < Kind.GULPER.health && Kind.KELPCOIL.dna < Kind.GULPER.dna);
        check("Needlemaws still behave as before", MicroSwimmers.hunts(1) && !MicroSwimmers.hunts(2));
        check("Needlemaws flee once outgrown", Kind.HUNTER.flees(2) && !Kind.HUNTER.flees(1));
        check("each step outgrows its hunters", MicroSwimmers.outgrownAt(0).isEmpty() && MicroSwimmers.outgrownAt(1).equals(java.util.List.of(Kind.DRIFTJAW))
                && MicroSwimmers.outgrownAt(2).equals(java.util.List.of(Kind.HUNTER)) && MicroSwimmers.outgrownAt(3).equals(java.util.List.of(Kind.RINGFIN))
                && EnumSet.copyOf(MicroSwimmers.outgrownAt(4)).equals(EnumSet.of(Kind.NIPPER, Kind.SPITFRY, Kind.LEECHLING))
                && EnumSet.copyOf(MicroSwimmers.outgrownAt(5)).equals(EnumSet.of(Kind.LURKJAW, Kind.LINKWORM)));
        check("a parasite isn't fooled by a dorsal fin", Kind.LEECHLING.chases(3, 4) && !Kind.LEECHLING.flees(3, 4) && Kind.SPITFRY.flees(3, 4));
        check("a Lurkjaw strikes until full size", Kind.LURKJAW.chases(4) && !Kind.LURKJAW.chases(TidePoolRules.STEPS));
        check("Stingbells never chase", !Kind.STINGBELL.chases(0) && Kind.STINGBELL.attack > 0);
        check("Shellmites are tougher prey with more meat", Kind.SHELLMITE.health > Kind.GRAZER.health && Kind.SHELLMITE.meat > Kind.GRAZER.meat);
        check("the Gulper is worth the most", Kind.GULPER.dna > Kind.LURKJAW.dna && Kind.GULPER.meat >= 6);
        check("kinds save and load by name", MicroSwimmers.kindNamed("LURKJAW") == Kind.LURKJAW && MicroSwimmers.kindNamed("?") == Kind.GRAZER);
    }

    static void newKindsAreValidSwimBodies() {
        Random rng = new Random(3);
        boolean valid = true, swim = true, diet = true;
        for (Kind k : Kind.values())
            for (int i = 0; i < 60; i++) {
                Genome g = MicroSwimmers.design(k, rng);
                valid &= TidePoolTests.valid(g);
                swim &= SwimParts.allowed(g, TidePoolRules.STEPS, SwimParts.FOUND_ON.keySet());
                Diet d = Diet.of(g, TidePoolTests.PARTS);
                diet &= k.grazes() ? d.eatsPlants() : d.eatsMeat();
                if (!TidePoolTests.valid(g) && i == 0) System.out.println("  invalid " + k);
            }
        check("every kind's designs are valid bodies", valid);
        String bell = dev.primordia.core.tidepool.SwimNames.of(MicroSwimmers.design(Kind.STINGBELL, rng));
        check("new kinds keep their name with a colour (" + bell + ")", bell.endsWith(" Stingbell") && bell.split(" ").length == 2);
        check("the Gulper is just the Gulper", dev.primordia.core.tidepool.SwimNames.of(MicroSwimmers.design(Kind.GULPER, rng)).equals("Gulper"));
        check("every kind is made only of swim parts", swim);
        check("grazers eat plants, hunters eat meat", diet);
    }

    static void rollsFollowTheStep() {
        Random rng = new Random(9);
        Map<Kind, Integer> at0 = new EnumMap<>(Kind.class), at4 = new EnumMap<>(Kind.class);
        for (int i = 0; i < 2000; i++) {
            at0.merge(MicroSwimmers.roll(0, rng), 1, Integer::sum);
            at4.merge(MicroSwimmers.roll(4, rng), 1, Integer::sum);
        }
        check("a hatchling's water has only its four kinds", at0.keySet().equals(EnumSet.of(Kind.GRAZER, Kind.HUNTER, Kind.DRIFTJAW, Kind.PEBBLESHELL)));
        check("Glimmerfry stay the commonest", at4.get(Kind.GRAZER) > at4.get(Kind.HUNTER));
        check("Gulpers are rare (" + at4.getOrDefault(Kind.GULPER, 0) + " of 2000)", at4.getOrDefault(Kind.GULPER, 0) > 50 && at4.getOrDefault(Kind.GULPER, 0) < 300);
        check("one Needlemaw and one Driftjaw in a hatchling's water, then Glimmerfry", MicroSwimmers.calmed(Kind.HUNTER, 1, 0) == Kind.HUNTER
                && MicroSwimmers.calmed(Kind.HUNTER, 1, 1) == Kind.GRAZER && MicroSwimmers.calmed(Kind.DRIFTJAW, 0, 1) == Kind.GRAZER
                && MicroSwimmers.calmed(Kind.HUNTER, 2, 3) == Kind.HUNTER && MicroSwimmers.calmed(Kind.PEBBLESHELL, 0, 1) == Kind.PEBBLESHELL);
        int schools = 0;
        for (int i = 0; i < 200; i++) if (MicroSwimmers.groupSize(Kind.GRAZER, rng) > 1) schools++;
        check("Glimmerfry come in schools", schools > 100 && MicroSwimmers.groupSize(Kind.GULPER, rng) == 1);
    }

    static Genome withEyes(String... eyes) {
        Genome g = SwimParts.starter(UUID.randomUUID(), "S");
        List<PartPlacement> parts = new java.util.ArrayList<>();
        for (PartPlacement p : g.parts()) if (!p.partId().startsWith("primordia:eyes")) parts.add(p);
        for (String e : eyes) parts.add(new PartPlacement(e, 0.9, 40, Vec3.ZERO, 1.0, true));
        return g.withParts(parts);
    }

    static void feedingSpotsReward() {
        double none = FeedingSpots.senseRange(withEyes()), basic = FeedingSpots.senseRange(withEyes("primordia:eyes_basic")),
                stalk = FeedingSpots.senseRange(withEyes("primordia:eyes_stalk")), compound = FeedingSpots.senseRange(withEyes("primordia:eyes_compound")),
                two = FeedingSpots.senseRange(withEyes("primordia:eyes_compound", "primordia:eyes_stalk"));
        check("better eyes see feeding spots from further (" + none + " < " + basic + " < " + stalk + " < " + compound + ")",
                none < basic && basic < stalk && stalk < compound);
        check("a second pair of eyes helps a little", two > compound && two < compound + 6.01);
        check("basic eyes can see a spot at its nearest placement", basic >= FeedingSpots.MIN_DISTANCE + 4);
        Random rng = new Random(1);
        check("herbivores get blooms, carnivores carcasses", FeedingSpots.next(true, false, rng) == FeedingSpots.Kind.BLOOM
                && FeedingSpots.next(false, true, rng) == FeedingSpots.Kind.CARCASS && FeedingSpots.next(false, false, rng) == null);
        int carcass = 0;
        for (int i = 0; i < 300; i++) if (FeedingSpots.next(true, true, rng) == FeedingSpots.Kind.CARCASS) carcass++;
        check("omnivores get both (" + carcass + " carcasses of 300)", carcass > 60 && carcass < 140);
        check("a thick kelp bed sheds more than one plant", FeedingSpots.bedShed(1) == 1 && FeedingSpots.bedShed(5) == FeedingSpots.BED_SHED_MAX && FeedingSpots.bedShed(0) == 0);
        check("a spot moves on when old, eaten out or left behind", FeedingSpots.spent(FeedingSpots.Kind.BLOOM, FeedingSpots.LIFE_TICKS, 0, 5)
                && FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, FeedingSpots.FOOD_TOTAL, 5) && FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, 0, 100)
                && !FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 10, 3, 15));
        check("a carcass gives less than a bloom", FeedingSpots.spent(FeedingSpots.Kind.CARCASS, 0, 12, 5) && !FeedingSpots.spent(FeedingSpots.Kind.BLOOM, 0, 12, 5));
        check("open water always keeps a few plant bits in reach", FeedingSpots.planktonChance(0) == 1.0
                && FeedingSpots.planktonChance(FeedingSpots.OPEN_WATER_MIN - 1) == 1.0 && FeedingSpots.planktonChance(FeedingSpots.OPEN_WATER_MIN) < 0.5);
        check("a hatchling's first spot is close", FeedingSpots.maxDistance(0) < FeedingSpots.maxDistance(3) && FeedingSpots.minDistance(1) <= 6);
        check("a spot is worth more than the drift around you", FeedingSpots.FOOD_HELD * TidePoolRules.PLANT_GROWTH >= 20);
    }

    static void floraIsStableAndVaried() {
        check("the same block always grows the same garden", SeaFlora.tufts(10, 40, -7).equals(SeaFlora.tufts(10, 40, -7)));
        Set<SeaFlora.Kind> kinds = EnumSet.noneOf(SeaFlora.Kind.class);
        int grown = 0, vents = 0, total = 0;
        boolean inBlock = true, sized = true;
        for (int x = -40; x < 40; x++)
            for (int z = -40; z < 40; z++) {
                total++;
                List<SeaFlora.Tuft> t = SeaFlora.tufts(x, 50, z);
                if (!t.isEmpty()) grown++;
                if (SeaFlora.vent(x, 50, z)) {
                    vents++;
                    inBlock &= t.isEmpty();
                }
                for (SeaFlora.Tuft f : t) {
                    kinds.add(f.kind());
                    inBlock &= f.dx() >= 0 && f.dx() <= 1 && f.dz() >= 0 && f.dz() <= 1;
                    sized &= f.height() >= f.kind().minHeight && f.height() <= f.kind().maxHeight && f.height() < 1;
                }
            }
        double share = grown / (double) total;
        check("most of the seabed grows something (" + Math.round(share * 100) + "%)", share > 0.6 && share < 0.8);
        check("every kind of flora grows", kinds.size() == SeaFlora.Kind.values().length);
        check("tufts sit on their own block and only vents are bare", inBlock);
        check("tufts are Spawnling-sized", sized);
        check("a few vents bubble (" + vents + " of " + total + ")", vents > total / 100 && vents < total / 15);
    }

    static void theShowIsSoftAndSized() {
        PoolJoy.Moment[] up = {PoolJoy.Moment.PLANT, PoolJoy.Moment.KILL, PoolJoy.Moment.SIZE, PoolJoy.Moment.GLOW, PoolJoy.Moment.STEP};
        boolean bigger = true;
        for (int i = 1; i < up.length; i++) bigger &= up[i].sparks > up[i - 1].sparks && up[i].swell > up[i - 1].swell && up[i].edge > up[i - 1].edge && up[i].wide > up[i - 1].wide;
        check("each bigger moment is a bigger show", bigger);
        int run = 0;
        for (int i = 0; i < 20; i++) run = PoolJoy.run(run, 20);
        check("bites close together run on, up to a limit", run == PoolJoy.RUN_MOST && PoolJoy.run(0, 20) == 1);
        check("a run ends when bites are far apart", PoolJoy.run(run, PoolJoy.RUN_TICKS + 1) == 0);
        boolean rising = true;
        for (int i = 1; i < PoolJoy.RUN_MOST; i++) rising &= PoolJoy.note(i) > PoolJoy.note(i - 1);
        check("notes rise", rising && PoolJoy.note(99) == PoolJoy.note(PoolJoy.RUN_MOST - 1));
        // The worst that can be thrown at the screen's edge: something every tick. It must never flicker.
        PoolJoy.Ease e = PoolJoy.Ease.REST;
        double most = 0, was = 0, jump = 0, top = 0, dip = 0;
        for (int t = 0; t < 260; t++) {
            if (t < 100 && t % 3 == 0) e = e.push(t % 2 == 0 ? 1 : 0.3);
            e = e.tick(PoolJoy.EDGE_QUICK, PoolJoy.EDGE_FADE);
            jump = Math.max(jump, Math.abs(e.now() - was));
            was = e.now();
            top = Math.max(top, was);
            if (t < 100) dip = Math.max(dip, top - was); // how far it ever falls back before the last push
            most = Math.max(most, was);
        }
        check("the edge glow eases (" + jump + " a tick at most) and stays one glow (falls back " + dip + ")", jump < 0.15 && dip < 0.1 && most <= 1);
        check("and goes out", was < 0.01);
        double x = 0, v = PoolJoy.push(PoolJoy.Moment.STEP.swell), high = 0;
        for (int t = 0; t < 60; t++) { double[] n = PoolJoy.spring(x, v); x = n[0]; v = n[1]; high = Math.max(high, x); }
        check("a step swells the body by about its share (" + high + ") and it comes back", high > 0.15 && high < 0.5 && Math.abs(x) < 0.005);
        check("sparks start and end dark", PoolJoy.bright(1) == 0 && PoolJoy.bright(-0.1) == 0 && PoolJoy.bright(0.15) > 0.7);
        check("a spark before the eye is small, and further off its own size", PoolJoy.sized(0.2, 0.5) < 0.05 && PoolJoy.sized(0.2, 3) == 0.2);
        int steps = 0;
        boolean known = true;
        for (int s = 0; s < TidePoolRules.STEPS; s++) {
            int lo = TidePoolRules.growthFor(s), n = 0;
            for (int g = lo; g < TidePoolRules.growthFor(s + 1); g++) { known &= PoolJoy.glowsBy(g) >= n; n = PoolJoy.glowsBy(g); }
            steps += n;
        }
        check("two glowing morsels in every step, always at the same points", known && steps == 2 * TidePoolRules.STEPS && PoolJoy.glowsBy(TidePoolRules.fullGrowth()) == 0);
        check("weeds shaken give no more than they would have shed", PoolJoy.WEED_BITS <= 3 * PoolJoy.WEED_HOLD / 40 && PoolJoy.WEED_REST > PoolJoy.WEED_HOLD);
    }

    static void theSeabedShrinksAsYouGrow() {
        check("nearly three times as big to a hatchling", SeaZoom.scale(0) > 2.6 && SeaZoom.scale(0) < 2.9);
        check("its own size at full growth", Math.abs(SeaZoom.scale(TidePoolRules.STEPS) - 1) < 1e-9 && SeaZoom.share(1) == 1);
        boolean down = true, more = true;
        for (double s = 0.02; s <= TidePoolRules.STEPS; s += 0.02) {
            double a = SeaZoom.scale(s - 0.02), b = SeaZoom.scale(s);
            down &= b <= a && a - b < 0.05;
            for (int r = 0; r < SeaZoom.RANKS; r++) more &= SeaZoom.grown(SeaZoom.share(b), r) >= SeaZoom.grown(SeaZoom.share(a), r);
        }
        check("it only ever shrinks, smoothly", down);
        check("and pieces only ever come up, never go", more);
        check("some stand at every size, and all of them at the last", SeaZoom.grown(SeaZoom.share(SeaZoom.scale(0)), 0) == 1 && SeaZoom.grown(1, SeaZoom.RANKS - 1) == 1);
        SeaSculpt s = new SeaSculpt();
        s.sand(0, 1, 0, 0, 0xE4D6A8, 0);
        int sand = s.corners().length;
        s.root(3.9, 4, 3.9, 7);
        s.tuft(SeaFlora.tufts(1, 50, 1).isEmpty() ? new SeaFlora.Tuft(SeaFlora.Kind.ROCK, 0, 0, 0.1, 0x888888, 0) : SeaFlora.tufts(1, 50, 1).get(0), 3.9, 4, 3.9, 0, true);
        float[] c = s.corners();
        int a = (int) c[c.length - 2], b = (int) c[c.length - 1];
        check("sand has no root", (int) c[sand - 2] >> 12 == SeaSculpt.NO_ROOT);
        check("a root comes through the two shorts whole", a <= Short.MAX_VALUE && b <= Short.MAX_VALUE && a >> 12 == 4 && (a & 4095) == 3900 && b >> 12 == 7 && (b & 4095) == 3900);
    }

    static void floraIsBuiltAsShapes() {
        int fine = 0, plain = 0;
        boolean whole = true, near = true, still = true;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++)
                for (SeaFlora.Tuft t : SeaFlora.tufts(x, 50, z)) {
                    SeaSculpt a = new SeaSculpt(), b = new SeaSculpt();
                    a.tuft(t, 0, 0, 0, 0, true);
                    b.tuft(t, 0, 0, 0, 0, false);
                    fine += a.faces();
                    plain += b.faces();
                    float[] c = a.corners();
                    for (int i = 0; i < c.length; i += SeaSculpt.STRIDE) {
                        for (int k = 0; k < SeaSculpt.STRIDE; k++) whole &= Float.isFinite(c[i + k]);
                        near &= Math.abs(c[i]) < 1.2 && Math.abs(c[i + 2]) < 1.2 && c[i + 1] > -0.1 && c[i + 1] < 1.3;
                        if (t.kind() == SeaFlora.Kind.ROCK) still &= c[i + 9] == 0;
                    }
                    SeaSculpt again = new SeaSculpt();
                    again.tuft(t, 0, 0, 0, 0, true);
                    whole &= java.util.Arrays.equals(c, again.corners());
                }
        check("every tuft is a whole shape, the same each time", whole);
        check("a tuft stays by its foot", near);
        check("stones don't sway", still);
        check("far tufts are much simpler (" + fine / 256 + " and " + plain / 256 + " faces a block)", plain * 2 < fine && fine / 256 < 500);
    }

    static void plantEatersCanDefendThemselves() {
        Genome plain = SwimParts.starter(UUID.randomUUID(), "S");
        List<PartPlacement> parts = new java.util.ArrayList<>(plain.parts());
        parts.add(new PartPlacement("primordia:spikes_back", 0.4, 0, Vec3.ZERO, 1.0, false));
        Genome spiky = plain.withParts(parts);
        parts.add(new PartPlacement("primordia:detail_quills", 0.6, 0, Vec3.ZERO, 1.0, false));
        Genome quilled = plain.withParts(parts);
        check("a plain body has no thorns or poison", dev.primordia.core.tidepool.SwimDefence.thorns(plain) == 0 && dev.primordia.core.tidepool.SwimDefence.poison(plain) == 0);
        check("back spikes prick biters", dev.primordia.core.tidepool.SwimDefence.thorns(spiky) > 0);
        check("quills poison hunters close by", dev.primordia.core.tidepool.SwimDefence.poison(quilled) > 0);
        check("cover hides you unless a hunter is right there", !dev.primordia.core.tidepool.SwimDefence.seen(true, 3) && dev.primordia.core.tidepool.SwimDefence.seen(true, 1)
                && dev.primordia.core.tidepool.SwimDefence.seen(false, 9));
        check("blooms are guarded, but not for hatchlings or at full size", dev.primordia.core.tidepool.SwimDefence.bloomGuard(0) == null
                && dev.primordia.core.tidepool.SwimDefence.bloomGuard(1) == Kind.HUNTER && dev.primordia.core.tidepool.SwimDefence.bloomGuard(2) == Kind.RINGFIN && dev.primordia.core.tidepool.SwimDefence.bloomGuard(4) == Kind.LURKJAW
                && dev.primordia.core.tidepool.SwimDefence.bloomGuard(TidePoolRules.STEPS) == null);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
}
