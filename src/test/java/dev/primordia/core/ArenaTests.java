package dev.primordia.core;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ArenaEdge;
import dev.primordia.core.arena.GroundRules;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.ArenaWorks;
import dev.primordia.core.arena.ThingBody;
import dev.primordia.core.arena.ThingRule;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.arena.LairGround;
import dev.primordia.core.arena.LairStage;
import dev.primordia.core.arena.LairMapArt;
import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.crown.VictoryTune;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.core.tribe.CampShots;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the apexes' arenas (docs/arenas.md). Run with {@code ./gradlew arenaTests}. */
public final class ArenaTests {
    private static int passed, failed;
    private static final int R = ArenaPlan.RADIUS;

    public static void main(String[] args) {
        for (ArenaLand land : ArenaLand.values()) for (long seed : new long[]{1, 7, 20261228L, -5}) one(land, ArenaPlan.of(land, seed), seed);
        same();
        lair();
        stages();
        gathering();
        rules();
        grounds();
        works();
        lairMaps();
        victory();
        System.out.println("Arena tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED " + what);
        }
    }

    private static boolean solid(ArenaPlan p, int x, int y, int z) {
        String b = p.block(x, y, z);
        for (String s : new String[]{"air", "water", "leaves", "vine", "short_grass", "tall_grass", "fern", "chain", "snow[", "carpet", "pointed", "wheat", "dead_bush", "ladder", "kelp", "fire[", "bubble_column", "lily_pad", "rail", "mushroom[", "dandelion", "poppy", "cornflower"})
            if (b.equals(s) || b.contains(s) && !s.equals("air")) return false;
        return !b.equals("brown_mushroom") && !b.equals("red_mushroom");
    }

    /** Whether somebody two blocks tall fits with their feet here, on something. */
    private static boolean stands(ArenaPlan p, int x, int y, int z) {
        return solid(p, x, y - 1, z) && !solid(p, x, y, z) && !solid(p, x, y + 1, z);
    }

    private static void one(ArenaLand land, ArenaPlan p, long seed) {
        String of = land + " (seed " + seed + "): ";
        check(p.starts().size() == ArenaPlan.PLAYERS, of + "a start for each player");
        Set<List<Integer>> taken = new HashSet<>();
        List<ArenaPlan.Spot> all = new ArrayList<>(p.starts());
        for (int i = 0; i < ArenaPlan.PLAYERS; i++) all.addAll(p.pack(i));
        for (ArenaPlan.Spot s : all) {
            check(ArenaPlan.inside(s.x(), s.z()), of + "starts inside: " + s);
            check(stands(p, s.x(), s.y(), s.z()), of + "stands on the ground: " + s);
            check(taken.add(List.of(s.x(), s.z())), of + "nobody starts on somebody else: " + s);
        }

        // The apex has room: nothing within three blocks to the side, up to six blocks high.
        ArenaPlan.Spot a = p.apex();
        int in = 0;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 2; y < 8; y++) if (solid(p, a.x() + x, a.y() + y, a.z() + z)) in++;
        check(in == 0, of + "the apex wakes in the open, but " + in + " blocks are in it");

        // On foot, a step up at a time and a drop of three at most, from the first start.
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        ArenaPlan.Spot first = p.starts().getFirst();
        open.add(new int[]{first.x(), first.y(), first.z()});
        Set<Long> columns = new HashSet<>();
        while (!open.isEmpty()) {
            int[] at = open.poll();
            if (!ArenaPlan.inside(at[0], at[2]) || !seen.add(key(at[0], at[1], at[2]))) continue;
            columns.add(key(at[0], 0, at[2]));
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int y = at[1] + 1; y >= at[1] - 3; y--)
                if (stands(p, at[0] + d[0], y, at[2] + d[1])) {
                    open.add(new int[]{at[0] + d[0], y, at[2] + d[1]});
                    break;
                }
        }
        for (ArenaPlan.Spot s : all) check(columns.contains(key(s.x(), 0, s.z())), of + "everyone can walk to everyone: " + s);
        check(columns.contains(key(a.x(), 0, a.z())), of + "the apex can be walked to");
        // The grounds it takes later are places to fight in: inside, apart, open, and somewhere everyone can walk to.
        check(p.grounds().size() <= 2, of + "a ground for its second phase and its third at most");
        ArenaPlan.Spot was = a;
        for (ArenaPlan.Spot g : p.grounds()) {
            check(Math.hypot(g.x(), g.z()) <= ArenaPlan.RADIUS - 6, of + "its ground is well inside: " + g);
            check(stands(p, g.x(), g.y(), g.z()) && columns.contains(key(g.x(), 0, g.z())), of + "its ground can be walked to: " + g);
            check(Math.hypot(g.x() - was.x(), g.z() - was.z()) > GroundRules.HOLD, of + "its ground is new ground, not where it was: " + g);
            int blocked = 0, level = 0;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                for (int y = 2; y < 8; y++) if (solid(p, g.x() + x, g.y() + y, g.z() + z)) blocked++;
                if (Math.abs(p.ground(g.x() + x, g.z() + z) - g.y()) <= 1) level++;
            }
            check(blocked == 0 && level >= 20, of + "its ground is open and level: " + g + ", " + blocked + " in it, " + level + " of 25 level");
            double rise = GroundRules.rise(p, was.x(), was.y(), was.z(), g.x(), g.y(), g.z());
            boolean clear = rise < GroundRules.HIGHEST;
            for (int i = 5; i < 28 && clear; i++) {
                double t = i / 32.0;
                clear = GroundRules.height(was.y(), g.y(), rise, t) > p.ground((int) Math.floor(was.x() + (g.x() - was.x()) * t), (int) Math.floor(was.z() + (g.z() - was.z()) * t));
            }
            check(clear, of + "it bounds there over the ground, not through it: " + g + ", rising " + rise);
            was = g;
        }
        int near = 0, reached = 0;
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) if (x * x + z * z <= 900) {
            near++;
            if (columns.contains(key(x, 0, z))) reached++;
        }
        check(reached > near * 0.6, of + "most of the floor can be walked on: " + reached + " of " + near);

        // What is in it is inside it, in reach, and there is enough of it for everyone and for one alone.
        check(!p.things().isEmpty(), of + "something to use");
        for (ArenaThing t : p.things()) {
            check(ArenaPlan.inside(t.x(), t.z()), of + "inside: " + t);
            check(t.from() >= 1 && t.from() <= ArenaPlan.PLAYERS, of + "ready for some group: " + t);
        }
        for (ArenaThing.Kind k : ArenaThing.Kind.values()) {
            List<ArenaThing> of1 = p.things().stream().filter(t -> t.kind() == k).toList();
            if (!of1.isEmpty()) check(of1.stream().anyMatch(t -> t.ready(1)), of + "one player alone has a " + k);
        }

        // Nothing falls when a neighbour changes, and there is no hole in the floor to drop out of the arena by.
        int holes = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) if (ArenaPlan.inside(x, z)) {
            boolean floor = false;
            for (int y = ArenaPlan.LOW; y < 0 && !floor; y++) floor = solid(p, x, y, z);
            if (!floor) holes++;
        }
        check(holes == 0, of + holes + " holes in the floor");
        check(p.things().stream().map(ArenaThing::kind).collect(java.util.stream.Collectors.toSet()).equals(Set.copyOf(land.kinds)), of + "its kinds of things are the ones it names");
        java.util.Map<ArenaPlan.Spot, ArenaThing> whose = new java.util.HashMap<>();
        for (ArenaThing t : p.things()) {
            ThingRule r = ThingRule.of(t.kind());
            List<ArenaPlan.Spot> body = ThingBody.of(p, t);
            boolean touched = r.by().contains(ThingRule.Touch.STRUCK) || r.by().contains(ThingRule.Touch.USED) || r.by().contains(ThingRule.Touch.SHOT);
            check(!body.isEmpty() || !touched && ThingBody.motion(t.kind()) == ThingBody.Motion.STAY, of + "has blocks to touch: " + t);
            check(body.size() < 700, of + "takes no more than its own: " + t + " " + body.size());
            int shared = 0;
            for (ArenaPlan.Spot s : body) if (whose.put(s, t) != null) shared++;
            check(shared == 0, of + "shares no block with another thing: " + t + " " + shared);
        }
        check(p.palette().size() < 80, of + "few kinds of block");
        check(ArenaLand.of(land.design) == land, of + "found by its apex");
    }

    private static long key(int x, int y, int z) {
        return (x + 512L) << 40 | (y + 512L) << 20 | z + 512L;
    }

    private static void same() {
        for (ArenaLand land : ArenaLand.values()) {
            ArenaPlan a = ArenaPlan.of(land, 3), b = ArenaPlan.of(land, 3), c = ArenaPlan.of(land, 4);
            int off = 0, other = 0;
            for (int x = -ArenaPlan.HALF; x < ArenaPlan.HALF; x++) for (int z = -ArenaPlan.HALF; z < ArenaPlan.HALF; z++) for (int y = ArenaPlan.LOW; y <= ArenaPlan.HIGH; y++) {
                if (!a.block(x, y, z).equals(b.block(x, y, z))) off++;
                if (!a.block(x, y, z).equals(c.block(x, y, z))) other++;
            }
            check(off == 0, land + ": the same seed gives the same arena");
            check(other > 1000, land + ": another seed gives another");
            check(a.things().equals(b.things()), land + ": and the same things");
        }
        check(ArenaLand.of("nowhere") == null, "an apex with no arena has none");
    }

    /** Everyone at a lair stands apart from the others and from the fire, and is in the picture between the words, in a wide window and a narrow one. */
    private static void lair() {
        double[] fire = {0.5, 64, 0.5}, dir = {0, 1};
        for (int of = 1; of <= ArenaPlan.PLAYERS; of++) {
            int each = of == 1 ? 3 : of == 2 ? 2 : 1;
            List<double[]> all = new ArrayList<>();
            for (int i = 0; i < of; i++) {
                all.add(LairGround.player(i, of));
                List<double[]> pack = LairGround.pack(i, of, each);
                check(pack.size() == each, of + " at the lair: a place for each creature");
                all.addAll(pack);
            }
            for (int i = 0; i < all.size(); i++) {
                double[] a = all.get(i);
                check(Math.hypot(a[0], a[1]) >= 2.2, of + " at the lair: nobody stands in the fire");
                for (int k = 0; k < i; k++) check(Math.hypot(a[0] - all.get(k)[0], a[1] - all.get(k)[1]) >= 2.2, of + " at the lair: " + i + " and " + k + " stand apart");
            }
            for (double aspect : new double[]{16 / 9.0, 4 / 3.0}) {
                CampShots.Shot s = LairGround.shot(fire, dir, of, aspect);
                for (double[] a : all) {
                    double[] on = on(s, CampShots.spot(fire, dir, a[0], a[1]), aspect);
                    check(on[0] > 0.03 && on[0] < 0.97 && on[1] > 0.3 && on[1] < 0.86, of + " at the lair: in the picture " + on[0] + " " + on[1]);
                }
                double[] apex = on(s, CampShots.spot(fire, dir, LairGround.APEX[0], LairGround.APEX[1]), aspect);
                check(apex[1] > 0.2 && apex[1] < 0.6, of + " at the lair: the apex is in the picture " + apex[1]);
            }
        }
    }

    /** The ground the picture before a fight has of its own: level under everybody, nothing before anybody, and no end of it in sight. */
    private static void stages() {
        double[] fire = {0.5, 0, 0.5}, dir = {0, 1};
        for (ArenaLand land : ArenaLand.values()) {
            LairStage stage = LairStage.of(land);
            check(stage.palette().equals(LairStage.of(land).palette()), land + ": its stage is the same every time");
            for (int of = 1; of <= ArenaPlan.PLAYERS; of++) {
                String who = land + ", " + of + " players: ";
                List<double[]> firm = new ArrayList<>(), seen = new ArrayList<>();
                for (int i = 0; i < of; i++) {
                    firm.add(LairGround.player(i, of));
                    firm.addAll(LairGround.pack(i, of, of == 1 ? 3 : of == 2 ? 2 : 1));
                }
                seen.addAll(firm);
                seen.add(LairGround.APEX);
                firm.add(LairGround.APEX);
                for (double[][] pairs : new double[][][]{LairGround.TUSKS, LairGround.TORCHES}) for (double[] t : pairs) for (int side = -1; side <= 1; side += 2) firm.add(new double[]{t[0], side * t[1]});
                for (double[] f : firm) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    double[] at = CampShots.spot(fire, dir, f[0], f[1]);
                    int x = (int) Math.floor(at[0]) + dx, z = (int) Math.floor(at[2]) + dz;
                    check(stage.firm(x, -1, z), who + "firm ground at " + x + " " + z);
                    for (int y = 0; y < 4; y++) check(stage.number(x, y, z) == 0, who + "room at " + x + " " + y + " " + z);
                }
                for (double aspect : new double[]{21 / 9.0, 16 / 9.0, 4 / 3.0, 1}) {
                    CampShots.Shot s = LairGround.shot(fire, dir, of, aspect);
                    for (double[] f : seen) for (double up : new double[]{0.3, f == LairGround.APEX ? 6 : 1.8}) {
                        double[] at = CampShots.spot(fire, dir, f[0], f[1]);
                        check(!meets(stage, s.eye(), new double[]{at[0] - s.eye()[0], at[1] + up - s.eye()[1], at[2] - s.eye()[2]}, 1), who + "nothing before anybody");
                    }
                    // Whoever looks level or down sees something of the stage, right to the edges of the window.
                    double wide = Math.tan(Math.toRadians(s.fov() / 2)) * aspect;
                    for (double x = -1; x <= 1; x += 0.125) check(meets(stage, s.eye(), new double[]{x * wide, 0, -1}, 60), who + "no end of the ground in sight, " + aspect + " " + x);
                }
            }
        }
    }

    /** Whether a way from a spot, {@code far} times as long as it is given, meets a block. */
    private static boolean meets(LairStage stage, double[] from, double[] way, double far) {
        double step = 0.05 / Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
        for (double t = 0; t < far; t += step) {
            int y = (int) Math.floor(from[1] + way[1] * t);
            if (y >= LairStage.LOW && stage.number((int) Math.floor(from[0] + way[0] * t), y, (int) Math.floor(from[2] + way[2] * t)) != 0) return true;
        }
        return false;
    }

    /** Where a spot is in a shot, 0 to 1 each way from the top left. */
    private static double[] on(CampShots.Shot s, double[] p, double aspect) {
        double[] ahead = unit(s.at()[0] - s.eye()[0], s.at()[1] - s.eye()[1], s.at()[2] - s.eye()[2]), right = unit(-ahead[2], 0, ahead[0]);
        double[] up = {right[1] * ahead[2] - right[2] * ahead[1], right[2] * ahead[0] - right[0] * ahead[2], right[0] * ahead[1] - right[1] * ahead[0]};
        double[] v = {p[0] - s.eye()[0], p[1] - s.eye()[1], p[2] - s.eye()[2]};
        double tall = Math.tan(Math.toRadians(s.fov() / 2)) * dot(v, ahead);
        return new double[]{(1 + dot(v, right) / (tall * aspect)) / 2, (1 - dot(v, up) / tall) / 2};
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }

    /** What a click on a creature asks for. */
    private static void gathering() {
        UUID you = new UUID(0, 1);
        Gathering.Beast in = new Gathering.Beast(new UUID(0, 2), "Loox", null, true, ""), out = new Gathering.Beast(new UUID(0, 3), "Pip", null, false, ""),
                hurt = new Gathering.Beast(new UUID(0, 4), "Bramble", null, false, "downed");
        for (int each = 1; each <= 2; each++) {
            Gathering g = new Gathering(ArenaLand.GROVE, new Gathering.Apex(null, "Vinefang Stalker", null, 1), you, false, new Gathering.Strength(3, 220, each),
                    List.of(new Gathering.Guest(you, "Ash", null, true, List.of(in)), new Gathering.Guest(new UUID(0, 9), "Tam", null, false, List.of())), List.of(in, out, hurt), List.of(), 4, 12,
                    List.of(), 1, Gathering.Worth.NONE, new Gathering.Stops("", "", ""));
            check(g.ready() && g.readied() == 1, "one of the two is ready");
            check(g.swap(in).act() == Gathering.Act.LEAVE_BEHIND, "one who comes can be left behind");
            check((g.swap(out) == null) == (each == 1), "another can come only while there is room, with " + each + " each");
            check(g.swap(hurt) == null, "one who is hurt can't come");
        }
    }

    /** Every kind has a rule, whatever hurts gives time to get away, and nothing takes more than a tenth of an apex. */
    /** After a scene or without one, a whole tune fits before they go home, and the files are as long as they are said to be. */
    private static void victory() {
        int scene = (int) Math.round(GrantBeats.LENGTH * 20), late = 10;
        for (ApexMove m : ApexMove.values()) {
            int left = ArenaRules.WON - late - (m.helpful ? 30 : DeathMotion.ticks(m.body, true) + 2);
            int after = ArenaRules.WON - scene - (m.helpful ? 30 : DeathMotion.ticks(m.body, true) + 2);
            check(VictoryTune.ticks(VictoryTune.pick(left)) <= left, m + ": a tune fits without a scene");
            check(VictoryTune.ticks(VictoryTune.pick(after)) <= after, m + ": a tune fits after its scene");
        }
        check(VictoryTune.pick(50) < 0, "With next to no time left nothing starts");
        for (int i = 0; i < VictoryTune.lengths(); i++) try (var in = ArenaTests.class.getResourceAsStream("/assets/primordia/sounds/music/victory" + (i + 1) + ".ogg")) {
            byte[] all = in.readAllBytes();
            int page = all.length - 4;
            while (all[page] != 'O' || all[page + 1] != 'g' || all[page + 2] != 'g' || all[page + 3] != 'S') page--;
            long samples = java.nio.ByteBuffer.wrap(all).order(java.nio.ByteOrder.LITTLE_ENDIAN).getLong(page + 6); // the last page says how many there are
            check(Math.abs(samples / 44100.0 * 20 - VictoryTune.ticks(i)) < 1, "Tune " + (i + 1) + " is as long as it is said to be: " + samples / 44100.0 * 20);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void grounds() {
        ArenaPlan slope = ArenaPlan.of(ArenaLand.SLOPE, 1), grove = ArenaPlan.of(ArenaLand.GROVE, 1);
        check(slope.grounds().size() == 2, "the Screeback takes new ground twice");
        check(GroundRules.ground(slope, 1) == null && GroundRules.ground(slope, 2) == slope.grounds().get(0)
                && GroundRules.ground(slope, 3) == slope.grounds().get(1), "none to begin with, then one for each phase");
        check(slope.grounds().get(0).x() > 36 && slope.grounds().get(1).y() > 10, "over the gorge first, then up on the terraces: " + slope.grounds());
        check(GroundRules.ground(grove, 2) == null, "an arena that names none keeps its fight where it is");
        check(GroundRules.near(20, 10) && !GroundRules.near(20, 20), "it minds whoever is near its ground");
        check(GroundRules.ticks(3) == GroundRules.SHORTEST_TICKS && GroundRules.ticks(500) == GroundRules.LONGEST_TICKS, "a bound is neither a blink nor a wait");
        check(GroundRules.height(2, 9, 6, 0) == 2 && GroundRules.height(2, 9, 6, 1) == 9 && GroundRules.height(2, 9, 6, 0.5) == 11.5, "a bound starts and ends on the ground");
        check(GroundRules.MEND_TICKS > GroundRules.SHUT_TICKS && GroundRules.MEND * 60 < 0.3, "left alone it shuts first, and mends slowly");
        check(GroundRules.ceiling(2) == dev.primordia.core.companion.BossPhases.APEX_SECOND && GroundRules.ceiling(3) == dev.primordia.core.companion.BossPhases.APEX_THIRD, "it mends no further than where its phase began");

        // The edge shows before it is crossed, at the height of whoever comes, and a little way past it.
        check(ArenaEdge.motes(0, 0, 20, 0).isEmpty() && !ArenaEdge.shows(0, 30), "no curtain in the middle");
        for (double[] at : new double[][]{{40, 0, 0}, {0, -14, -45}, {-36, 22, 36}, {0, 3, 57}}) {
            List<double[]> motes = ArenaEdge.motes(at[0], at[1], at[2], 1);
            check(motes.size() > 40 && motes.size() < 200, "a curtain near the edge, of not too many motes: " + motes.size());
            double nearest = 99;
            for (double[] m : motes) {
                check(Math.abs(Math.hypot(m[0], m[2]) - ArenaPlan.RADIUS) < 1e-6, "every mote is on the edge");
                check(m[1] >= at[1] - ArenaEdge.BELOW && m[1] <= at[1] + ArenaEdge.ABOVE, "and at their height, under water too");
                nearest = Math.min(nearest, Math.hypot(m[0] - at[0], m[2] - at[2]));
            }
            check(nearest < Math.abs(ArenaEdge.inside(at[0], at[2])) + 2, "it is straight ahead of them");
        }
        check(ArenaEdge.told(45, 0) && !ArenaEdge.told(40, 0) && !ArenaEdge.told(52, 0), "they are told what it is just before it");
    }

    private static void rules() {
        for (ArenaThing.Kind k : ArenaThing.Kind.values()) {
            ThingRule r = ThingRule.of(k);
            check(r != null, k + " has a rule");
            if (r == null) continue;
            check(r.apex() <= 10 && r.others() <= 40, k + " never decides a fight by itself");
            check(r.others() <= 5 || r.warn() >= 6, k + " gives time to get away");
            check(!r.by().isEmpty() || r.zone() != null, k + " does something");
            check(r.zone() != null || r.shape() != ThingRule.Shape.NONE, k + " does something to somebody");
        }
    }

    /** Writes down what the things of an arena do. */
    private static final class Log implements ArenaWorks.Out {
        final List<String> all = new ArrayList<>();

        @Override
        public void state(int thing, ArenaThing what, ArenaWorks.State now) { all.add(thing + " " + now); }

        @Override
        public void strike(int thing, ArenaThing what, ArenaWorks.Body who, int by) { all.add(thing + " strikes " + who.id() + " for " + by); }

        @Override
        public void zone(int thing, ArenaThing what, ThingRule.Zone zone, ArenaWorks.Body who) { all.add(zone + " " + who.id()); }

        int count(String s) { return (int) all.stream().filter(s::equals).count(); }
    }

    private static ArenaWorks.Body at(int id, double x, double z, boolean charging) { return new ArenaWorks.Body(id, id == 9, x, 0, z, id == 9 ? 2 : 0.5, charging, false, false); }

    private static ArenaThing thing(ArenaThing.Kind k, int y, int reach, int turn, int from) { return new ArenaThing(k, 0, y, 0, reach, turn, from); }

    private static void works() {
        // A log is cut, swings after its warning at whoever is in its way, and comes back.
        ArenaWorks w = new ArenaWorks(List.of(thing(ArenaThing.Kind.LOG, 3, 3, 0, 1)), 1);
        Log log = new Log();
        List<ArenaWorks.Body> all = List.of(at(9, 1, 7, false), at(1, 6, 0, false));
        check(!w.touch(ThingRule.Touch.USED, 0, 3, 0, 1, log), "nobody swings a log by hand");
        check(!w.touch(ThingRule.Touch.STRUCK, 20, 3, 0, 1, log), "nor from far away");
        check(w.touch(ThingRule.Touch.STRUCK, 1, 3, 0, 1, log), "a blow cuts it loose");
        check(!w.touch(ThingRule.Touch.STRUCK, 1, 3, 0, 1, log), "but only once");
        for (int i = 0; i < 5; i++) w.tick(all, log);
        check(log.count("0 strikes 9 for 1") == 0, "it warns first");
        for (int i = 0; i < 20; i++) w.tick(all, log);
        check(log.count("0 strikes 9 for 1") == 1, "then it hits the apex, once, and says whose it was");
        check(log.count("0 strikes 1 for 1") == 0, "and nobody beside its way");
        for (int i = 0; i < 900; i++) w.tick(all, log);
        check(w.state(0) == ArenaWorks.State.READY, "a log comes back");

        // An apex that rolls into a stone fin is stopped by it. Walking past it does nothing.
        w = new ArenaWorks(List.of(thing(ArenaThing.Kind.FIN, 0, 3, 0, 1)), 1);
        log = new Log();
        w.tick(List.of(at(9, 0, 4, false)), log);
        check(w.state(0) == ArenaWorks.State.READY, "a fin does nothing when somebody walks past");
        w.tick(List.of(at(9, 0, 4, true)), log);
        check(w.state(0) == ArenaWorks.State.RESTING && log.count("0 strikes 9 for 9") == 1, "and stops whoever charges into it, also from close by");

        // A pillar comes down on whoever is beside it, after two blows or one charge.
        for (boolean ram : new boolean[]{false, true}) {
            w = new ArenaWorks(List.of(thing(ArenaThing.Kind.PILLAR, 0, 3, 0, 1)), 1);
            log = new Log();
            if (ram) {
                w.tick(List.of(at(9, 0, 12, true)), log);
                w.tick(List.of(at(9, 0, 3, true)), log);
            } else {
                w.touch(ThingRule.Touch.STRUCK, 0, 4, log);
                check(w.state(0) == ArenaWorks.State.READY, "a pillar holds after one blow");
                w.touch(ThingRule.Touch.STRUCK, 0, 4, log);
            }
            check(w.state(0) == ArenaWorks.State.WARNING, "a pillar gives way, charged: " + ram);
            for (int k = 0; k < 20; k++) w.tick(List.of(at(9, 0, 3, false)), log);
            check(w.state(0) == ArenaWorks.State.SPENT && log.count("0 strikes 9 for " + (ram ? 9 : 4)) == 1, "and comes down on whoever is beside it, charged: " + ram);
        }

        // A snapjaw shuts on whoever is still there, and not on somebody who jumped away.
        w = new ArenaWorks(List.of(thing(ArenaThing.Kind.SNAPJAW, 0, 2, 0, 1)), 1);
        log = new Log();
        w.tick(List.of(at(1, 0, 1, false)), log);
        for (int i = 0; i < 20; i++) w.tick(List.of(at(1, 0, 9, false)), log);
        check(log.all.stream().noneMatch(s -> s.contains("strikes")) && w.state(0) == ArenaWorks.State.RESTING, "a snapjaw can be tricked into shutting on nothing");

        // Things for a larger group are used up for a smaller one.
        List<ArenaThing> two = List.of(thing(ArenaThing.Kind.TOOTH, 20, 3, 0, 1), thing(ArenaThing.Kind.TOOTH, 20, 3, 0, 3));
        log = new Log();
        w = new ArenaWorks(two, 2);
        w.tick(List.of(), log);
        check(w.state(0) == ArenaWorks.State.READY && w.state(1) == ArenaWorks.State.SPENT && log.count("1 SPENT") == 1, "two players find what is for three used up");
        check(new ArenaWorks(two, 3).state(1) == ArenaWorks.State.READY, "three find it ready");
        check(w.over(ThingRule.Touch.SHAKEN, 5, 0, 10, 9, log) == 1, "a roar shakes loose what is left");
        for (int i = 0; i < 30; i++) w.tick(List.of(at(1, 0, 0, false), at(2, 9, 0, false)), log);
        check(log.count("0 strikes 1 for 9") == 1 && log.count("0 strikes 2 for 9") == 0, "a tooth falls on whoever is under it, however high it hung");

        // The tide comes and goes by itself. Places only work on those in them.
        w = new ArenaWorks(List.of(thing(ArenaThing.Kind.TIDE, -2, 50, 0, 1), thing(ArenaThing.Kind.HOT_POOL, -1, 3, 0, 1)), 1);
        log = new Log();
        for (int i = 0; i < 1000; i++) w.tick(List.of(at(1, 30, 0, false), at(2, 0, 0, false)), log);
        check(log.count("FLOOD 1") == 0, "the beach is dry at first");
        for (int i = 0; i < 3000; i++) w.tick(List.of(at(1, 30, 0, false), at(2, 0, 0, false)), log);
        check(log.count("0 ACTING") == 2 && log.count("FLOOD 1") > 400, "the tide comes in, and then comes again");
        check(log.count("WARM 1") == 0 && log.count("WARM 2") == 4000, "a pool warms whoever stands in it");

        // The heart root heals the apex until it is broken, wherever the apex is.
        w = new ArenaWorks(List.of(thing(ArenaThing.Kind.HEART_ROOT, 3, 3, 0, 1)), 1);
        log = new Log();
        w.tick(List.of(at(9, 30, 0, false)), log);
        check(log.count("HEAL 9") == 1, "the heart root heals the apex");
        for (int i = 0; i < 12; i++) w.touch(ThingRule.Touch.STRUCK, 0, 3, 0, 1, log);
        for (int i = 0; i < 5; i++) w.tick(List.of(at(9, 30, 0, false)), log);
        check(log.count("HEAL 9") == 1 && log.count("0 strikes 9 for 1") == 1 && w.state(0) == ArenaWorks.State.SPENT, "until twelve blows break it");

        // A gong only counts while the apex is under the sand.
        for (boolean dug : new boolean[]{false, true}) {
            w = new ArenaWorks(List.of(thing(ArenaThing.Kind.GONG, 0, 3, 0, 1)), 1);
            log = new Log();
            w.touch(ThingRule.Touch.USED, 0, 0, 0, 1, log);
            for (int i = 0; i < 10; i++) w.tick(List.of(new ArenaWorks.Body(9, true, 30, -3, 0, 2, false, false, dug)), log);
            check(log.count("0 strikes 9 for 1") == (dug ? 1 : 0), "a gong drives out what is under the sand, and nothing else");
        }

        // In every real arena each thing that can be set off reaches somebody who stands where it strikes.
        for (ArenaLand land : ArenaLand.values()) {
            List<ArenaThing> things = ArenaPlan.of(land, 1).things();
            for (int i = 0; i < things.size(); i++) {
                ArenaThing t = things.get(i);
                ThingRule r = ThingRule.of(t.kind());
                if (r.shape() == ThingRule.Shape.NONE || r.shape() == ThingRule.Shape.WHO || r.shape() == ThingRule.Shape.DUG_IN || r.by().isEmpty()) continue;
                w = new ArenaWorks(things, 4);
                log = new Log();
                ThingRule.Touch how = r.by().iterator().next();
                for (int n = 0; n < r.hits(); n++) w.touch(how, t.x(), t.y(), t.z(), 1, log);
                double[] way = ArenaWorks.way(t);
                double far = r.shape() == ThingRule.Shape.LINE ? 5 : 0, floor = t.kind() == ArenaThing.Kind.TOOTH || r.shape() == ThingRule.Shape.LINE || r.shape() == ThingRule.Shape.NEAREST ? 0 : t.y();
                List<ArenaWorks.Body> there = List.of(new ArenaWorks.Body(9, true, t.x() + way[0] * far, floor, t.z() + way[1] * far, 2, false, false, false));
                for (int n = 0; n < r.warn() + 2; n++) w.tick(there, log);
                check(log.count(i + " strikes 9 for 1") >= 1, land + ": thing " + i + " " + t + " strikes whoever is in its way");
            }
        }
    }

    /** Every land's lair map (docs/lair-maps.md): its picture is whole, its ground is all drawn, and it looks the same each time. */
    private static void lairMaps() {
        for (dev.primordia.core.crown.Crown.Land land : dev.primordia.core.crown.Crown.Land.values()) {
            int[] art;
            try {
                art = LairMapPreview.art(land);
            } catch (Exception e) {
                check(false, "lair map: the picture of " + land + ": " + e);
                continue;
            }
            int w = LairMapArt.WIDE, s = LairMapArt.SIZE, signs = LairMapArt.Sign.values().length;
            for (int n = 0; n <= signs; n++) {
                int drawn = 0;
                for (int j = 0; j < 10; j++) for (int i = 0; i < 14; i++) if (art[(s + n / 27 * 10 + j) * w + n % 27 * 14 + i] >>> 24 != 0) drawn++;
                check(drawn > 0 == n < signs, "lair map: " + land + " drawing " + n + " of " + signs + " has " + drawn + " pixels");
            }
            for (int n = 0; n <= LairMapArt.Ground.values().length; n++)
                check(art[n * w + 2 * s] >>> 24 > 0 == n < LairMapArt.Ground.values().length, "lair map: " + land + " paint for ground " + n);
            int[] dry = LairMapArt.compose(art, LairMapArt.all(LairMapArt.Ground.PLAINS), 3), wet = LairMapArt.compose(art, LairMapArt.all(LairMapArt.Ground.WATER), 3);
            int open = 0, changed = 0;
            boolean solid = true;
            for (int i = 0; i < dry.length; i++) {
                if (art[i / s * w + i % s] >>> 24 == 255) open++;
                if (dry[i] != wet[i]) changed++;
                solid &= dry[i] >>> 24 == 255 || dry[i] >>> 24 == 0;
            }
            check(open > 128 * 128 * 0.85, "lair map: " + land + " has room for " + open + " pixels of land");
            check(changed > open * 0.75, "lair map: " + land + " shows " + changed + " of them");
            check(solid, "lair map: " + land + " is nowhere half clear");
            int middle = (LairMapArt.MARGIN + 64) * s + LairMapArt.MARGIN + 64;
            check(art[middle / s * w + s + middle % s] >>> 24 == 255, "lair map: " + land + " has its lair marked in the middle");
            check(java.util.Arrays.equals(dry, LairMapArt.compose(art, LairMapArt.all(LairMapArt.Ground.PLAINS), 3)), "lair map: " + land + " looks the same each time");
        }
        LairMapArt.Ground a = LairMapArt.Ground.SNOW, b = LairMapArt.Ground.WATER;
        LairMapArt.Ground[] fine = LairMapArt.finer(new LairMapArt.Ground[]{a, b, a, b}, 2);
        for (int i = 0; i < 16; i++) check(fine[i] == (i % 4 < 2 ? a : b), "lair map: a straight shore stays straight, at " + i);
    }
}
