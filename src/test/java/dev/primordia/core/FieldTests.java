package dev.primordia.core;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldMap;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlaces;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldFeed;
import dev.primordia.core.field.FieldNews;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldTally;
import dev.primordia.core.field.GroupMood;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.field.PennantRows;
import dev.primordia.core.field.FieldScore;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.moment.FieldSweep;
import dev.primordia.core.moment.View;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-free checks for the battlefields (docs/battlefields.md). Run with {@code ./gradlew fieldTests}. */
public final class FieldTests {
    private static final AtomicInteger passed = new AtomicInteger(), failed = new AtomicInteger();

    public static void main(String[] args) {
        fit();
        same();
        sides();
        orders();
        meetings();
        map();
        moods();
        news();
        feed();
        pennants();
        zones();
        tally();
        sweep();
        places();
        System.out.println("Field tests: " + passed + " passed, " + failed + " failed");
        if (failed.get() > 0) System.exit(1);
    }

    /** The lines that say who fell. */
    private static void feed() {
        FieldFeed feed = new FieldFeed();
        var ours = new FieldFeed.Who("", Troop.Group.LINE, true);
        var theirs = new FieldFeed.Who("", Troop.Group.RIDERS, false);
        var hero = new FieldFeed.Who("Rook", Troop.Group.SHOCK, true);
        for (int i = 0; i < 5; i++) feed.told(ours, theirs, i * 100);
        check(feed.now(500).size() == 1 && feed.now(500).getFirst().count() == 5, "one group felling another is one line with a count");
        feed.told(theirs, hero, 600);
        for (Troop.Group g : Troop.Group.values()) feed.told(null, new FieldFeed.Who("", g, true), 700);
        check(feed.now(800).size() == FieldFeed.MOST, "no more than " + FieldFeed.MOST + " lines");
        check(feed.now(800).stream().anyMatch(l -> l.fell.equals(hero)), "a hero who fell keeps their line");
        check(feed.now(800).getLast().fell.sort() == Troop.Group.values()[Troop.Group.values().length - 1], "the newest is last");
        FieldFeed names = new FieldFeed();
        for (int i = 0; i < FieldFeed.MOST; i++) names.told(theirs, new FieldFeed.Who("H" + i, Troop.Group.LINE, true), i);
        names.told(ours, theirs, 50);
        check(names.now(60).stream().allMatch(l -> l.fell.named()), "a crowd pushes no name out");
        names.told(ours, new FieldFeed.Who("Lord", Troop.Group.LINE, false), 70);
        check(names.now(80).getLast().fell.name().equals("Lord") && names.now(80).size() == FieldFeed.MOST, "a name takes the place of the oldest");
        check(names.now(70 + FieldFeed.STAYS + 1).isEmpty(), "lines go");
    }

    /** Who stands on the field and who waits. */
    private static void places() {
        int[][] cases = {{150, 50, 150, 50}, {900, 300, 150, 50}, {170, 120, 117, 83}, {60, 70, 60, 70}, {1000, 10, 190, 10}, {10, 1000, 10, 190}, {500, 60, 150, 50}};
        for (int[] c : cases) {
            int[] is = FieldPlaces.sides(c[0], c[1], 200);
            check(is[0] == c[2] && is[1] == c[3], c[0] + " against " + c[1] + " stand as " + is[0] + " and " + is[1]);
        }
        for (int a = 1; a < 400; a += 7) for (int b = 1; b < 400; b += 11) {
            int[] is = FieldPlaces.sides(a, b, 200);
            check(is[0] <= a && is[1] <= b && is[0] + is[1] == Math.min(200, a + b), "Every place is filled and none twice: " + a + " " + b);
        }
        check(java.util.Arrays.equals(FieldPlaces.parties(new int[]{100, 50, 50}, 100), new int[]{50, 25, 25}), "Friends share by their size");
        check(java.util.Arrays.equals(FieldPlaces.parties(new int[]{1, 1, 1}, 2), new int[]{1, 1, 0}), "with none to waste");
        check(java.util.Arrays.equals(FieldPlaces.first(new int[]{1, 3, 1, 2}, new int[]{40, 10, 20, 15}, 40), new int[]{10, 10, 5, 15}), "The best go first");
        check(FieldPlaces.wave(100, 51, 70) == 0 && FieldPlaces.wave(100, 50, 70) == 50 && FieldPlaces.wave(100, 45, 20) == 20 && FieldPlaces.wave(100, 0, 0) == 0, "A wave comes when half have gone");
        check(FieldPlaces.free(200, 0) == 200 && FieldPlaces.free(200, 200) == 200 && FieldPlaces.free(400, 200) == 200 && FieldPlaces.free(200, 320) == 0, "All fields share a server's places");
    }

    /** Every kind of land, flat to hilly, open to wooded, dry and with water, comes out fit to fight on. */
    private static void fit() {
        List<FieldPlace> places = new ArrayList<>();
        for (FieldLand land : FieldLand.values()) for (int i = 0; i < 8; i++) places.add(new FieldPlace(land, i % 4 / 3.0, i % 3 == 0, i % 5 / 4.0, 9001 + i * 7919L));
        Set<FieldPlan.Form> met = ConcurrentHashMap.newKeySet();
        places.parallelStream().forEach(place -> {
            FieldPlan p = FieldPlan.of(place);
            met.add(p.form());
            String who = place + " " + p.form();
            check(FieldScore.of(p).faults().isEmpty(), who + ": " + FieldScore.of(p).faults());
            check(p.features().size() >= 2, who + " has ground worth holding");
            check(Math.hypot(p.features().getFirst().x(), p.features().getFirst().z()) < 40 || p.form() == FieldPlan.Form.SHORE, who + " has something in the middle");
            boolean clear = true;
            for (int x = -160; x < 160; x += 16) for (int z = -160; z < 160; z += 16) for (FieldPlan.Tree t : p.trees(x, z)) clear &= !zone(p, t.x(), t.z());
            check(clear, who + ": no tree stands in a zone");
            for (int x = -140; x <= 140; x += 7) for (int z = -140; z <= 140; z += 7) if (zone(p, x, z)) clear &= p.pieces(x, z).stream().noneMatch(b -> b.up() > 1);
            check(clear, who + ": nothing is built in a zone");
            // Neighbouring battlefields share a world, so all end at one height.
            check(p.ground(511, 40) == p.ground(-512, 40) && p.ground(511, 40) == FieldPlan.WATER + 6, who + " ends level");
        });
        check(met.equals(EnumSet.allOf(FieldPlan.Form.class)), "every form is met: " + met);
    }

    /** Nerve comes down in words, and a word doesn't flicker when the number sways about its edge. */
    private static void moods() {
        GroupMood m = GroupMood.STEADY;
        List<GroupMood> met = new ArrayList<>();
        for (double nerve = 100; nerve > 0; nerve--) if (GroupMood.of(m, nerve, false) != m) met.add(m = GroupMood.of(m, nerve, false));
        check(met.equals(List.of(GroupMood.SHAKEN, GroupMood.WAVERING)), "a group is shaken, then wavers: " + met);
        for (double nerve : new double[]{34, 36, 34, 38, 34}) check(GroupMood.of(GroupMood.WAVERING, nerve, false) == GroupMood.WAVERING, "it wavers on at " + nerve);
        check(GroupMood.of(GroupMood.WAVERING, 50, false) == GroupMood.SHAKEN && GroupMood.of(GroupMood.WAVERING, 90, false) == GroupMood.STEADY, "and comes to itself");
        check(GroupMood.of(GroupMood.STEADY, 100, true) == GroupMood.RUNNING && GroupMood.of(GroupMood.RUNNING, 31, false) == GroupMood.WAVERING, "a broken one runs until it rallies");
    }

    /** One line at a time, the gravest first, and nothing about what didn't change. */
    private static void news() {
        FieldNews n = new FieldNews();
        n.told(1, true, Troop.Group.LINE, GroupMood.STEADY, 0);
        n.told(2, false, Troop.Group.SHOCK, GroupMood.WAVERING, 0);
        check(n.now(0).isEmpty(), "first sight of a group is no news");
        n.told(1, true, Troop.Group.LINE, GroupMood.SHAKEN, 1000);
        check(n.now(1000).orElseThrow().mood() == GroupMood.SHAKEN, "a change is told at once");
        n.told(2, false, Troop.Group.SHOCK, GroupMood.RUNNING, 1100);
        check(n.now(1100).orElseThrow().mood() == GroupMood.RUNNING, "a graver one takes its place");
        n.told(1, true, Troop.Group.LINE, GroupMood.WAVERING, 1200);
        check(n.now(1200).orElseThrow().mood() == GroupMood.RUNNING, "a lesser one waits");
        n.told(2, false, Troop.Group.SHOCK, GroupMood.WAVERING, 1300);
        check(n.now(1300).orElseThrow().mood() == GroupMood.RUNNING, "good news too");
        check(n.now(1100 + FieldNews.STAYS + 1).isEmpty() || !n.now(1100 + FieldNews.STAYS + 1).orElseThrow().ours() || n.now(1100 + FieldNews.STAYS + 1).orElseThrow().mood() == GroupMood.WAVERING, "what waited is told next or is too old");
        check(n.now(20_000).isEmpty(), "and then it is quiet");
        n.told(1, true, Troop.Group.LINE, GroupMood.WAVERING, 21_000);
        check(n.now(21_000).isEmpty(), "the same again is no news");
        n.told(1, true, Troop.Group.LINE, GroupMood.SHAKEN, 22_000);
        check(n.now(22_000).orElseThrow().better(), "a group that comes to itself is");
        n.clear();
        check(n.now(22_001).isEmpty(), "a new battle starts with none");
    }

    /** Pennants never cover each other, whatever the crowd, and the nearest stays where it is. */
    private static void pennants() {
        java.util.Random dice = new java.util.Random(7);
        for (int round = 0; round < 200; round++) {
            List<PennantRows.Mark> marks = new ArrayList<>();
            int count = 1 + dice.nextInt(14);
            for (int i = 0; i < count; i++) marks.add(new PennantRows.Mark(dice.nextDouble() * 60, 100 + dice.nextDouble() * 20, 5 + dice.nextDouble() * 60));
            double[] y = PennantRows.lay(marks, 11, 21);
            boolean clear = true, up = true;
            int near = 0;
            for (int i = 0; i < count; i++) {
                up &= y[i] <= marks.get(i).y();
                if (marks.get(i).far() < marks.get(near).far()) near = i;
                for (int j = 0; j < i; j++) clear &= Math.abs(marks.get(i).x() - marks.get(j).x()) >= 11 || Math.abs(y[i] - y[j]) >= 21 - 1e-6;
            }
            check(clear && up && y[near] == marks.get(near).y(), count + " pennants lie clear of each other, slid upwards");
        }
    }

    /** The map a leader is sent says what the ground is, and one that isn't whole is known. */
    private static void map() {
        FieldPlan plan = FieldPlan.of(new FieldPlace(FieldLand.FOREST, 0.6, true, 0.6, 7));
        var ground = dev.primordia.core.battle.Ground.of(plan, FieldSize.SMALL);
        FieldMap m = FieldMap.of(ground, FieldSize.SMALL);
        check(m.sound() && m.wide() == 96 && m.half() == 96, "a small field has 96 cells a side");
        boolean same = true;
        for (int z = 0; z < m.wide(); z++) for (int x = 0; x < m.wide(); x++) {
            double bx = x * 2 - 95, bz = z * 2 - 95;
            FieldMap.What w = m.what(x, z);
            same &= (w == FieldMap.What.SOLID) == ground.solid(bx, bz) && (w == FieldMap.What.WOOD || !ground.wooded(bx, bz) || ground.solid(bx, bz) || ground.wet(bx, bz) || ground.deep(bx, bz)) && (x == 0 || Math.abs(m.height(x, z) - m.height(x - 1, z) - ground.height(bx, bz) + ground.height(bx - 2, bz)) < 1.01);
        }
        check(same, "each cell is as the ground is there");
        check(!new FieldMap(96, new byte[5]).sound() && !new FieldMap(1, new byte[]{-1}).sound() && !new FieldMap(0, new byte[0]).sound(), "nonsense is not a map");
        check(FieldCommand.PLANS.size() == Plan.values().length - 1 && !FieldCommand.PLANS.contains(Plan.LEAVE_TOGETHER), "every plan but leaving can be picked");
    }

    /** What two armies that meet may do, and where they fight. */
    private static void meetings() {
        check(MeetingRules.battlefield(8, 8) && MeetingRules.battlefield(6, 10), "sixteen in all go to a battlefield");
        check(!MeetingRules.battlefield(5, 24) && !MeetingRules.battlefield(7, 8), "a handful fights where it stands");
        check(MeetingRules.yields(9, 3, false) && !MeetingRules.yields(8, 3, false) && !MeetingRules.yields(90, 3, true), "three to one gives way, but for a martial city");
        check(MeetingRules.passage(10, 10, 1000) == 75 && MeetingRules.passage(5, 10, 1000) == 225 && MeetingRules.passage(0, 10, 1000) == 375, "safe passage costs more of a purse the weaker one is");
        check(MeetingRules.passage(5, 10, 0) == MeetingRules.PASSAGE_LEAST && MeetingRules.passage(20, 10, 1000) == 75, "and never nothing");
        check(MeetingRules.toll(0, 10, 1000) == 31 && MeetingRules.toll(5, 10, 1000) == 19 && MeetingRules.toll(5, 10, 0) == MeetingRules.TOLL_LEAST, "robbers ask an eighth of what a lord would, and never nothing");
        check(MeetingRules.caravanPays(3000) == 150 && MeetingRules.caravanPays(100_000) == MeetingRules.CARAVAN_BRIBE_MOST && MeetingRules.caravanPays(-5) == 0, "a caravan pays a twentieth of what it has, and no more than the most");
        check(Math.abs(MeetingRules.gives(10, 3, MeetingRules.CARAVAN_SURRENDERS) - 0.5) < 1e-6 && MeetingRules.gives(10, 5.2, MeetingRules.CARAVAN_BRIBES) > MeetingRules.gives(10, 5.2, MeetingRules.CARAVAN_SURRENDERS) && MeetingRules.gives(10, 10, MeetingRules.CARAVAN_BRIBES) == 0, "a caravan pays sooner than it hands its goods over, and does neither when as strong");
        check(dev.primordia.core.civ.roam.CaptiveLord.ransom(1, false, 0) == 300 && dev.primordia.core.civ.roam.CaptiveLord.ransom(5, false, 0) == 700 && dev.primordia.core.civ.roam.CaptiveLord.ransom(5, true, 0) == 1680, "a captive leader's ransom goes by their city's level, and a ruler's is worth more");
        check(dev.primordia.core.civ.roam.CaptiveLord.ransom(1, false, 6) == 300 && dev.primordia.core.civ.roam.CaptiveLord.ransom(1, false, 7) == 390 && dev.primordia.core.civ.roam.CaptiveLord.ransom(1, false, 1000) == 1020, "it grows by three tenths a week held, eight times at most");
        check(MeetingRules.robbed(1000) == 100 && MeetingRules.robbed(0) == 0, "and take a tenth from one they bring down");
        check(MeetingRules.alone(20, 0, 1) == 20 && Math.abs(MeetingRules.alone(20, 20, 8) - 800) < 1e-6 && MeetingRules.alone(20, 40, 8) == MeetingRules.alone(20, 20, 8), "one alone is worth their health behind their armour times their blow");
        check(MeetingRules.gives(100, 10, MeetingRules.BAND_SURRENDERS) == 0.5 && MeetingRules.gives(100, 20, MeetingRules.BAND_BRIBES) == 0.5, "robbers give in at even odds where the rule says");
        check(MeetingRules.gives(100, 2, MeetingRules.BAND_SURRENDERS) > 0.75 && MeetingRules.gives(100, 30, MeetingRules.BAND_SURRENDERS) < 0.06 && MeetingRules.gives(10, 10, MeetingRules.BAND_BRIBES) == 0 && MeetingRules.gives(0, 0, MeetingRules.BAND_BRIBES) == 0,
                "more surely the weaker they are, and never to one no stronger");
        check(MeetingRules.wants(10, 10, false) && !MeetingRules.wants(10, 9, false) && MeetingRules.wants(10, 8, true) && !MeetingRules.wants(10, 7, true), "a weaker army doesn't attack, and a martial city is bolder");
        check(MeetingRules.getsAway(1.2, 1, 1, 9, false) && !MeetingRules.getsAway(1, 1, 1, 9, false) && MeetingRules.getsAway(0.8, 1, 10, 5, false), "the faster gets away, and whoever nobody follows");
        check(!MeetingRules.beaten(5, 4) && MeetingRules.beaten(5, 5) && !MeetingRules.beaten(9, 7) && MeetingRules.beaten(9, 8) && !MeetingRules.beaten(40, 19) && MeetingRules.beaten(40, 20), "a handful fights to the last, more until half have fallen");
        check(!Plan.Nature.player().knows().contains(Plan.LEAVE_TOGETHER), "a player's army leaves when the player says so");
    }

    /** Groups sent to one spot stand side by side on it, within the line that was drawn, those who shoot behind. */
    private static void orders() {
        var line = new FieldCommand.Part(8, 1, dev.primordia.core.battle.Shape.LINE, false);
        var shots = new FieldCommand.Part(4, 1, dev.primordia.core.battle.Shape.LINE, true);
        var one = FieldCommand.lay(List.of(line), 5, 7, 0, 1, 0);
        check(one.size() == 1 && Math.abs(one.getFirst().x() - 5) < 1e-9 && Math.abs(one.getFirst().z() - 7) < 1e-9 && one.getFirst().width() == 0, "one group stands on the spot: " + one);
        var three = FieldCommand.lay(List.of(line, line, shots), 0, 0, 0, 1, 20);
        check(Math.abs(three.get(0).x() + three.get(1).x()) < 1e-9 && three.get(0).x() > three.get(1).x() && three.get(0).z() == 0, "two share the line, the first on the left: " + three);
        check(three.get(0).x() + three.get(0).width() / 2 <= 10.01 && three.get(2).z() < -5 && Math.abs(three.get(2).x()) < 1e-9, "within it, and shooters behind: " + three);
        check(FieldCommand.lay(List.of(shots), 0, 0, 0, 1, 0).getFirst().z() == 0, "alone, shooters stand on the spot too");
        double[] left = FieldCommand.stand(one.getFirst(), new double[]{2, 1}, 0, 1);
        check(Math.abs(left[0] - 7) < 1e-9 && Math.abs(left[1] - 8) < 1e-9, "facing south, left is east");
        check(FieldCommand.turn(dev.primordia.core.battle.Shape.LINE, -1) == dev.primordia.core.battle.Shape.RING, "the wheel goes round");
    }

    private static boolean zone(FieldPlan p, int x, int z) {
        for (FieldSide s : FieldSide.values()) for (FieldSize size : FieldSize.values()) {
            int out = x * s.x + z * s.z - size.between / 2, side = x * s.z + z * s.x;
            if (p.open(s) && out >= 0 && out < FieldSize.ZONE_DEEP && Math.abs(side) <= FieldSize.ZONE_HALF) return true;
        }
        return false;
    }

    /** One place has one battlefield, however often it is asked for. */
    private static void same() {
        FieldPlace place = new FieldPlace(FieldLand.FOREST, 0.6, false, 0.7, 42);
        FieldPlan a = FieldPlan.of(place), b = FieldPlan.of(place), c = FieldPlan.of(new FieldPlace(FieldLand.FOREST, 0.6, false, 0.7, 43));
        boolean same = a.features().equals(b.features()), other = false;
        for (int x = -300; x < 300; x += 13) for (int z = -300; z < 300; z += 13) {
            same &= a.ground(x, z) == b.ground(x, z) && a.pieces(x, z).equals(b.pieces(x, z));
            other |= a.ground(x, z) != c.ground(x, z);
        }
        check(same && a.trees(-64, 32).equals(b.trees(-64, 32)), "the same place gives the same ground");
        check(other, "another place gives other ground");
    }

    private static void sides() {
        check(FieldSide.from(5, -60) == FieldSide.NORTH && FieldSide.from(-70, 20) == FieldSide.WEST, "a side is where a party came from");
        check(FieldSide.EAST.across() == FieldSide.WEST && FieldSide.NORTH.across() == FieldSide.SOUTH, "sides face each other");
        FieldPlan shore = FieldPlan.of(new FieldPlace(FieldLand.COAST, 0.3, true, 0.3, 5));
        int open = 0;
        for (FieldSide s : FieldSide.values()) {
            if (shore.open(s)) open++;
            check(shore.open(shore.side(s.x * 50, s.z * 50)), "nobody deploys in the sea");
        }
        check(open == 2, "a shore is fought along");
        check(FieldSize.of(39) == FieldSize.SMALL && FieldSize.of(80) == FieldSize.MEDIUM && FieldSize.of(81) == FieldSize.LARGE, "size follows the armies");
    }

    private static void zones() {
        for (FieldSize size : FieldSize.values()) for (FieldSide side : FieldSide.values()) {
            List<double[]> rim = FieldRules.rim(side, size);
            boolean on = true, near = true;
            for (int i = 0; i < rim.size(); i++) {
                double[] a = rim.get(i), b = rim.get((i + 1) % rim.size());
                on &= FieldRules.inZone(side, size, a[0], a[1], 0.5) && !FieldRules.inZone(side, size, a[0], a[1], -0.5);
                near &= Math.hypot(a[0] - b[0], a[1] - b[1]) <= FieldRules.RIM + 1;
            }
            check(on && near && rim.size() >= 20, "banners stand on the rim of a zone, all the way round: " + side + " " + size + " " + rim.size());
        }
    }

    private static void tally() {
        FieldTally.Count c = new FieldTally.Count();
        for (int i = 0; i < 5; i++) c.one(Troop.Group.SHOTS, FieldTally.Fate.STANDS);
        c.one(Troop.Group.LINE, FieldTally.Fate.HURT);
        c.one(Troop.Group.LINE, FieldTally.Fate.DEAD);
        c.one(Troop.Group.LINE, FieldTally.Fate.RAN);
        c.ready(Troop.Group.LINE, 3);
        c.ready(Troop.Group.LINE, 5);
        FieldTally t = c.end(FieldTally.End.WON, 2);
        check(t.rows().equals(List.of(new FieldTally.Row(Troop.Group.LINE, 0, 1, 1, 1, 8), new FieldTally.Row(Troop.Group.SHOTS, 5, 0, 0, 0, 0))), "each sort of troop is counted, the line first: " + t);
        check(t.rows().getFirst().came() == 3 && t.felled() == 2, "and nobody is left out");
    }

    private static void sweep() {
        double[] ground = {70, 70, 74, 96, 80, 70, 68, 90, 70, 70};
        FieldSweep s = new FieldSweep(new double[]{10, -80}, new double[]{10, 45}, new double[]{10, 71, 71}, ground);
        boolean over = true, on = true;
        double last = -100;
        for (double t = 0; t < FieldSweep.ACROSS; t += 0.02) {
            View v = s.view(t);
            double at = Math.max(0, Math.min(1, (v.z() + 80) / 125)) * (ground.length - 1);
            int i = Math.min((int) at, ground.length - 2);
            over &= v.y() > ground[i] + (ground[i + 1] - ground[i]) * (at - i) + 3;
            on &= v.z() >= last - 1e-9 && v.own() == 0 && Math.abs(v.yaw()) < 40;
            last = v.z();
        }
        check(over, "the look across never goes through a hill");
        check(on && last > 44, "and goes one way, to where the enemy stands, looking ahead: " + last);
        // Rough ground with a tree here and there: at 60 frames a second no frame may jerk the view.
        java.util.Random luck = new java.util.Random(4);
        double[] rough = new double[33];
        for (int i = 0; i < rough.length; i++) rough[i] = 70 + 4 * Math.sin(i * 0.25) + (luck.nextInt(4) == 0 ? 6 : 0);
        FieldSweep r = new FieldSweep(new double[]{0, -90}, new double[]{0, 70}, new double[]{0, 71, 96}, rough);
        double jerk = 0, nod = 0;
        for (double t = 0.1; t < FieldSweep.ACROSS - 0.1; t += 1 / 60.0) {
            View a = r.view(t - 1 / 60.0), b = r.view(t), c = r.view(t + 1 / 60.0);
            jerk = Math.max(jerk, Math.abs(a.y() - 2 * b.y() + c.y()) * 3600);
            nod = Math.max(nod, Math.abs(c.pitch() - a.pitch()) * 30);
        }
        check(jerk < 20 && nod < 15, "it rises and sinks evenly over rough ground: " + jerk + " blocks a second faster each second, " + nod + " degrees a second");
        View end = s.view(FieldSweep.ACROSS + 0.01);
        check(end.own() == 1 && Math.abs(end.yaw()) < 1e-6 && Math.abs(end.pitch()) < 1e-6 && end.black() > 0.9 && s.view(FieldSweep.LENGTH).black() < 1e-6, "then the leader looks out of their own eyes at the enemy");
    }

    private static void check(boolean ok, String what) {
        if (ok) passed.incrementAndGet();
        else {
            failed.incrementAndGet();
            System.out.println("FAILED: " + what);
        }
    }
}
