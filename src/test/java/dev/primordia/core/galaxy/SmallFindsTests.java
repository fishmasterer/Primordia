package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.SmallFinds.Deck;
import dev.primordia.core.galaxy.SmallFinds.Kind;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.Enclosure;
import dev.primordia.core.voyage.FindTasks;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.SurveyRules;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** What lies underfoot on a planet, whether a body is shut in, and where things lie on the compass strip. */
public final class SmallFindsTests {
    private SmallFindsTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        decks();
        chunks();
        walk();
        shut();
        compass();
        minerals();
        gifts();
        tasks();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void decks() {
        Set<Set<Kind>> seen = new HashSet<>();
        Set<Kind> all = new HashSet<>();
        for (long seed = 0; seed < 400; seed++) {
            boolean hazard = seed % 2 == 0, alive = seed % 3 != 0, weather = seed % 5 < 2;
            Deck d = SmallFinds.deal(seed, hazard, alive, alive, weather);
            seen.add(new HashSet<>(d.kinds()));
            all.addAll(d.kinds());
            check("six kinds, all different", d.kinds().size() == SmallFinds.KINDS && new HashSet<>(d.kinds()).size() == SmallFinds.KINDS);
            check("pods only where there is a hazard, first", d.kinds().contains(Kind.POD) == hazard && (!hazard || d.kinds().get(0) == Kind.POD));
            check("blooms only where there is weather", d.kinds().contains(Kind.BLOOM) == weather);
            check("no eggs where nothing lives", alive || !d.kinds().contains(Kind.CLUTCH));
            check("something to crack on every planet", d.kinds().contains(Kind.GEODE));
        }
        check("planets differ: " + seen.size(), seen.size() > 100);
        check("every kind is dealt somewhere", all.size() == Kind.values().length);
        check("the first of a kind pays, once each", SurveyRules.dna(SmallFinds.FIRST + "geode") == SmallFinds.FIRST_DNA && SurveyRules.dna(SmallFinds.ALL) == SmallFinds.ALL_DNA);
        check("they stop paying before they could be farmed", SmallFinds.dna(0) > 0 && SmallFinds.dna(SmallFinds.PAID) == 0);
    }

    private static void chunks() {
        for (boolean alive : new boolean[]{true, false}) {
            Deck d = SmallFinds.deal(77, true, alive, alive, true);
            Map<Kind, Integer> n = new EnumMap<>(Kind.class);
            int any = 0, size = 120;
            for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
                var k = SmallFinds.in(d, x - 60, z - 60);
                check("the same chunk is dealt the same", k.equals(SmallFinds.in(d, x - 60, z - 60)));
                if (k.isEmpty()) continue;
                any++;
                n.merge(k.get(), 1, Integer::sum);
                for (int[] s : SmallFinds.spots(d, x - 60, z - 60)) check("inside its own chunk", s[0] >= 0 && s[0] < 16 && s[1] >= 0 && s[1] < 16);
            }
            check("about its share of chunks: " + any, Math.abs(any / (double) (size * size) - d.share()) < 0.02);
            check("every kind it has turns up: " + n, n.size() == d.kinds().size());
        }
    }

    /** With nothing on, a straight walk past pods it bends to within a few steps lasts, and one without them doesn't. */
    private static void walk() {
        Deck d = SmallFinds.deal(5, true, true, true, false);
        double pace = 4.3; // blocks a second
        for (boolean pods : new boolean[]{true, false}) {
            double meter = 0;
            int full = -1;
            Set<Long> used = new HashSet<>();
            for (int s = 0; s < 600 && full < 0; s++) {
                meter = PlanetRules.expose(meter, 0, false);
                int cx = (int) (s * pace) >> 4;
                for (int cz = -2; pods && meter > 0.35 && cz <= 2; cz++)
                    if (SmallFinds.in(d, cx, cz).equals(java.util.Optional.of(Kind.POD)) && used.add(cx * 1000L + cz)) {
                        meter = Math.max(0, meter - SmallFinds.POD_FILL);
                        break;
                    }
                if (meter >= 1) full = s;
            }
            check(pods ? "pods keep a captain out for ten minutes: " + full : "without them it is two minutes: " + full, pods ? full < 0 : full > 110 && full < 130);
        }
    }

    /** A little world of one kind of place. */
    private interface Place {
        boolean solid(int x, int y, int z);
    }

    private static boolean shut(Place p) {
        return Enclosure.shut(new Enclosure.Ground() {
            @Override
            public boolean solid(int x, int y, int z) {
                return p.solid(x, y, z);
            }

            @Override
            public boolean sky(int x, int y, int z) {
                for (int up = y; up < 40; up++) if (p.solid(x, up, z)) return false;
                return true;
            }
        }, 0.5, 1.6, 0.5);
    }

    private static void shut() {
        check("open ground is not shut", !shut((x, y, z) -> y < 0));
        check("a lone roof is not", !shut((x, y, z) -> y < 0 || y == 4 && Math.abs(x) <= 2 && Math.abs(z) <= 2));
        check("a tree is not", !shut((x, y, z) -> y < 0 || y >= 4 && y < 8 && Math.hypot(x, z) < 4));
        check("a one-deep trench is not", !shut((x, y, z) -> y < 0 || y < 2 && x != 0));
        Place room = (x, y, z) -> y < 0 || y == 3 && Math.abs(x) <= 2 && Math.abs(z) <= 2 || y < 3 && Math.max(Math.abs(x), Math.abs(z)) == 2;
        check("a room is", shut(room));
        check("a room with its door open is", shut((x, y, z) -> room.solid(x, y, z) && !(x == 2 && z == 0 && y < 2 && y >= 0)));
        check("a room with a wall gone is not", !shut((x, y, z) -> room.solid(x, y, z) && !(x == 2 && y >= 0 && y < 3)));
        check("a hole dug in a hill with one end open is", shut((x, y, z) -> !(z == 0 && (y == 0 || y == 1) && x >= 0 && x < 12) && y < 12 && x < 5));
        check("a wide cave is", shut((x, y, z) -> y < 0 || y > 8 && y < 20));
    }

    private static void compass() {
        check("south is ahead at yaw 0", near(Bearings.off(0, 10, 0), 0));
        check("west is right of south", near(Bearings.off(-10, 0, 0), 90));
        check("east is ahead at yaw -90", near(Bearings.off(10, 0, -90), 0));
        check("behind is a half turn", near(Math.abs(Bearings.off(0, -10, 0)), 180));
        check("turning past a round changes nothing", near(Bearings.off(3, 7, 725), Bearings.off(3, 7, 5)));
        check("the strip shows what is ahead", Bearings.shown(80) && !Bearings.shown(-140));
        check("its middle is its middle, and its end its end", Bearings.at(0, 180) == 0 && Bearings.at(Bearings.SPAN / 2, 180) == 90);
    }

    private static void minerals() {
        Set<String> looks = new HashSet<>();
        for (int l = 0; l < dev.primordia.core.planetgen.PlanetRoller.looks(); l++) looks.add(dev.primordia.core.planetgen.PlanetRoller.ofLook(l, 7).kind());
        Set<String> worlds = new HashSet<>(), stories = new HashSet<>();
        for (PlanetMinerals.Mineral m : PlanetMinerals.Mineral.values()) {
            check(m + " is of a real kind of world, and its only mineral", looks.contains(m.world) && worlds.add(m.world));
            check(m + " has a story planet of its own", m.story.isEmpty() || stories.add(m.story) && PlanetMinerals.ofStory("primordia:" + m.story).get() == m);
        }
        for (String k : looks) check(k + " has a mineral", worlds.contains(k) || k.equals("Anomaly"));
        check("the Kiln has none", PlanetMinerals.ofStory("primordia:kiln").isEmpty() && PlanetMinerals.ofStory("").isEmpty());
    }

    /** What each kind of world is good for. */
    private static void gifts() {
        Set<WorldGifts> all = new HashSet<>();
        for (PlanetMinerals.Mineral m : PlanetMinerals.Mineral.values()) all.add(WorldGifts.of(m));
        check("Every kind of world has a gift of its own", all.size() == WorldGifts.values().length);
        check("Story planets go by their kind", WorldGifts.ofStory("primordia:scald").orElse(null) == WorldGifts.VOLCANO && WorldGifts.ofStory("primordia:kiln").isEmpty());
        check("It reaches 48 blocks, as climate devices do", WorldGifts.near(0, 0, 48, 0) && !WorldGifts.near(0, 0, 40, 40));
        int ticks = 0;
        for (int done = 1; done < 200; done = WorldGifts.sooner(done, 200) + 1) ticks++;
        check("A furnace is four times as fast: " + ticks, ticks >= 48 && ticks <= 52);
        check("And the game takes the last step itself", WorldGifts.sooner(199, 200) == 199 && WorldGifts.sooner(0, 200) == 0);
    }

    private static void tasks() {
        int shut = 0;
        for (Site.Kind k : Site.Kind.values()) {
            if (FindTasks.of(k) != FindTasks.Task.NONE) shut++;
            check(k + " either has something to do or does something, never both", FindTasks.of(k) == FindTasks.Task.NONE || dev.primordia.core.voyage.FindRules.use(k).isEmpty());
            check(k + " has pieces if it wants pieces", FindTasks.of(k) == FindTasks.Task.PIECES == FindTasks.pieces(k) > 0);
            for (int turn = 0; turn < 4; turn++) for (long seed = 0; seed < 40; seed++) {
                Site s = new Site(k, 300, -200, turn, seed);
                for (int[] at : FindTasks.spots(s)) {
                    double far = Math.hypot(at[0] - s.x(), at[1] - s.z());
                    check(k + "'s pieces lie near it, clear of it unless they are part of it", k == Site.Kind.BONES ? far <= k.radius + 2 : far > k.radius + 8 && far < k.radius + 34);
                }
            }
        }
        check("eight finds keep their chest shut", shut == 8);
        Site road = new Site(Site.Kind.CAUSEWAY, 0, 0, 1, 7);
        int[] end = SiteShapes.where(road, SiteShapes.Role.CHEST), from = FindTasks.start(road);
        double run = Math.hypot(end[0] - from[0], end[2] - from[1]);
        check("a run is as long as the road, and a sprint makes it with time in hand", run > 105 && run / 5.6 < FindTasks.RUN * 0.75);
        int waves = 0;
        for (int i = 0; i <= FindTasks.HOLD; i++) if (FindTasks.wave(i)) waves++;
        check("hunters come twice while the stones wake, with time to deal with them", waves == 2 && !FindTasks.wave(FindTasks.HOLD - 5));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
