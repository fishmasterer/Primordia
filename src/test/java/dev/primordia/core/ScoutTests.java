package dev.primordia.core;

import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.ScoutRules.Fact;
import dev.primordia.core.skill.ScoutRules.Ground;
import dev.primordia.core.skill.ScoutRules.Look;
import dev.primordia.core.skill.ScoutRules.Notice;
import dev.primordia.core.wild.WildPool;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** What a party sees, hears, smells and reads by the bodies in it ({@link ScoutRules}, docs/scouting.md). Run by {@link CivTests}. */
final class ScoutTests {
    private ScoutTests() {}

    private static final Senses ORDINARY = ScoutRules.ORDINARY, NOSE = body(0, Sense.NOSE), BOTH = body(ScoutRules.PERCEPTION, Sense.EYES, Sense.NOSE),
            EARS = body(ScoutRules.PERCEPTION, Sense.EYES, Sense.EARS), HEAT = body(ScoutRules.PERCEPTION, Sense.EYES, Sense.HEAT), NOTHING = body(0),
            OWL = new Senses(ScoutRules.PERCEPTION, Set.of(Sense.EYES), true, false, false, ScoutRules.SIZE),
            BAT = new Senses(ScoutRules.PERCEPTION, Set.of(Sense.EARS, Sense.EYES), false, true, false, ScoutRules.SIZE);

    private static void check(String name, boolean ok) { CivTests.check("scouting: " + name, ok); }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static Senses body(double perception, Sense... has) { return new Senses(perception, Set.of(has), false, false, false, ScoutRules.SIZE); }

    private static Senses sized(double times, boolean hides) { return new Senses(ScoutRules.PERCEPTION, Set.of(Sense.EYES), false, false, hides, times * ScoutRules.SIZE); }

    static void run() {
        parts();
        sight();
        others();
        hideouts();
        tracks();
        facts();
        shown();
        measured();
    }

    /** Which sense each part gives, as docs/scouting.md lists them. */
    private static void parts() {
        Map<Sense, List<String>> by = new TreeMap<>();
        for (PartDefinition d : RealParts.ALL.values()) if (dev.primordia.core.part.PartTiers.tierOf(d.id()) == 1) for (Sense s : Sense.of(d)) by.computeIfAbsent(s, k -> new ArrayList<>()).add(d.id().replace("primordia:", ""));
        by.forEach((s, l) -> { if (s != Sense.EYES) System.out.println("Parts for " + s.id() + ": " + String.join(", ", l)); });
        check("eyes are whatever is in their place", by.get(Sense.EYES).stream().allMatch(x -> x.startsWith("eyes_")) && by.get(Sense.EYES).size() > 10);
        check("echo hears, and sails that rise on warm air feel it", by.get(Sense.EARS).contains("antennae") && by.get(Sense.HEAT).contains("thermal_sails"));
        check("noses are found in more than one place on a body", RealParts.ALL.values().stream().filter(d -> d.senses().contains(Sense.NOSE)).map(d -> d.slot()).distinct().count() >= 3);
        check("a name nothing knows is left out", Sense.parse(List.of("nose", "humbug")).equals(Set.of(Sense.NOSE)) && Sense.parse(List.of()).isEmpty());
        String doc;
        try {
            doc = java.nio.file.Files.readString(java.nio.file.Path.of("docs/scouting.md"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (Sense s : List.of(Sense.NOSE, Sense.EARS, Sense.HEAT)) for (String id : by.get(s)) check("the page lists " + id, doc.contains("`" + id + "`"));
    }

    private static void sight() {
        check("ordinary eyes by day, by night and at the top", near(ScoutRules.sight(ORDINARY, 0, false, 0), 96) && near(ScoutRules.sight(ORDINARY, 0, true, 0), 48)
                && near(ScoutRules.sight(ORDINARY, 300, false, 0), 240) && ScoutRules.sight(ORDINARY, 300, false, 9_999) == 480);
        check("no eyes, the keenest, and no more than that", near(ScoutRules.eyes(NOTHING), 0.6) && near(ScoutRules.eyes(body(100, Sense.EYES)), 1.6) && ScoutRules.eyes(body(ScoutRules.PERCEPTION * 2, Sense.EYES)) == 1.4);
        check("perception without eyes sees nothing more", near(ScoutRules.eyes(body(30, Sense.NOSE)), 0.6));
        check("night eyes lose nothing", ScoutRules.sight(OWL, 100, true, 0) == ScoutRules.sight(OWL, 100, false, 0));
        check("height counts from the fifth block to the 68th", ScoutRules.height(0) == 0 && ScoutRules.height(4) == 0 && ScoutRules.height(5) == 1 && ScoutRules.height(68) == 64 && ScoutRules.height(300) == 64);
        check("a few stay hidden longer, and the woods hide everyone", ScoutRules.shows(100, 1, false) < ScoutRules.shows(100, 100, false) && ScoutRules.shows(100, 100_000, false) == 100 && ScoutRules.shows(100, 100_000, true) == 70);
        Senses two = NOSE.and(OWL);
        check("a party has the best of each, and is seen as its leader is", two.has().equals(Set.of(Sense.EYES, Sense.NOSE)) && two.nightEyes() && two.perception() == ScoutRules.PERCEPTION
                && sized(3, true).and(sized(1, false)).size() == 3 * ScoutRules.SIZE && sized(3, true).and(sized(1, false)).stealth() && !sized(1, false).and(sized(3, true)).stealth());
    }

    private static Notice notices(Senses s, double scouting, boolean night, boolean rain, int size, boolean woods, double far) {
        return ScoutRules.notices(Look.of(s, scouting, night, rain, 0), size, woods, far);
    }

    private static void others() {
        check("ears hear so far, echo further, rain hushes it, and no ears hear nothing", ScoutRules.hearing(EARS, 0, false) == 64 && ScoutRules.hearing(EARS, 100, false) == 88
                && ScoutRules.hearing(BAT, 100, false) == 132 && ScoutRules.hearing(BAT, 100, true) == 66 && ScoutRules.hearing(ORDINARY, 300, false) == 0);
        check("who is heard and not seen is only heard", notices(EARS, 0, true, false, 100_000, false, 60) == Notice.HEARD && notices(EARS, 0, true, false, 100_000, false, 48) == Notice.SEEN
                && notices(EARS, 0, true, false, 100_000, false, 65) == Notice.NONE && notices(ORDINARY, 0, true, false, 100_000, false, 60) == Notice.NONE);
        check("woods hide from eyes and not from ears", notices(EARS, 0, true, false, 100_000, true, 40) == Notice.HEARD);
        check("heat shows who is near at night as by day, and no further", notices(HEAT, 0, true, false, 1, false, 47) == Notice.SEEN && notices(ORDINARY, 0, true, false, 1, false, 47) == Notice.NONE
                && notices(HEAT, 0, true, false, 100_000, true, 48) == Notice.SEEN && notices(HEAT, 0, true, false, 100_000, false, 49) == Notice.NONE);
        check("and by day it adds nothing", Look.of(HEAT, 50, false, false, 0).equals(Look.of(ORDINARY, 50, false, false, 0)));
    }

    private static double seeks(Senses s, Ground g, boolean night) { return ScoutRules.seeks(Look.of(s, 0, night, false, 0), s, g, night); }

    private static void hideouts() {
        check("a hideout is spotted close by and never past the reach", ScoutRules.hideout(100, 0) == 1 && ScoutRules.hideout(100, 120) == 0 && ScoutRules.hideout(100, 60) == 0.75);
        check("ordinary eyes look as far as they see", near(seeks(ORDINARY, Ground.OPEN, false), 96) && near(seeks(ORDINARY, Ground.WOODS, false), 96) && near(seeks(ORDINARY, Ground.UNDER, true), 48));
        check("a nose in the woods, ears under the ground", near(seeks(BOTH, Ground.WOODS, false), 144) && near(seeks(BOTH, Ground.UNDER, false), 96) && near(seeks(EARS, Ground.UNDER, false), 144) && near(seeks(EARS, Ground.WOODS, false), 96));
        check("sharp eyes in the open by day only", near(seeks(body(1.5 * ScoutRules.PERCEPTION, Sense.EYES), Ground.OPEN, false), 96 * 1.2 * 1.5) && near(seeks(body(1.5 * ScoutRules.PERCEPTION, Sense.EYES), Ground.OPEN, true), 48 * 1.2));
        check("heat at night, with the sight of day", near(seeks(HEAT, Ground.OPEN, true), 144) && near(seeks(HEAT, Ground.OPEN, false), 96));
    }

    private static Optional<Sense> finds(Senses s, double scouting, long age, double far, int size, boolean night, boolean rain) { return ScoutRules.finds(s, scouting, 0, age, far, size, night, rain); }

    private static void tracks() {
        Optional<Sense> eyes = Optional.of(Sense.EYES), nose = Optional.of(Sense.NOSE), none = Optional.empty();
        double reach = ScoutRules.reach(50);
        check("many leave tracks more often, and longer; snow covers them", ScoutRules.leavesNone(50) == 0 && ScoutRules.lasts(10, 0, false) < ScoutRules.lasts(100, 0, false) && ScoutRules.lasts(9_999, 1, false) == ScoutRules.LONGEST && ScoutRules.lasts(9_999, 1, true) == ScoutRules.LONGEST / 2);
        check("nobody finds tracks without the skill", finds(BOTH, 0, 0, 0, 100, false, false).equals(none) && finds(ORDINARY, 50, 0, 10, 60, false, false).equals(eyes));
        check("a talent looks further, but teaches nobody to find tracks", finds(ORDINARY, 50, 0, reach * 1.1, 100, false, false).isEmpty() && ScoutRules.finds(ORDINARY, 50, 0.2, 0, reach * 1.1, 100, false, false).equals(eyes) && ScoutRules.finds(BOTH, 0, 0.5, 0, 1, 100, false, false).isEmpty());
        check("old, far, small and at night are harder", finds(ORDINARY, 50, 0, 41, 60, false, false).isEmpty() && finds(ORDINARY, 50, ScoutRules.LONGEST, 10, 60, false, false).isEmpty() && finds(ORDINARY, 50, 0, 10, 60, true, false).isEmpty() && finds(ORDINARY, 300, ScoutRules.LONGEST, 100, 20, false, false).equals(eyes));
        check("night eyes read prints as by day", finds(OWL, 50, 0, 10, 60, true, false).equals(eyes));
        check("a nose finds at night what eyes miss, and prints come first by day", finds(BOTH, 50, 0, 10, 60, true, false).equals(nose) && finds(BOTH, 50, 0, 10, 60, false, false).equals(eyes));
        check("it finds them further off, and never in rain", finds(BOTH, 50, 0, reach * 1.2, 100, false, false).equals(nose) && finds(BOTH, 50, 0, reach * 1.3, 100, false, false).isEmpty() && finds(BOTH, 50, 0, 10, 60, true, true).isEmpty());
        check("without eyes prints are found from nearer", finds(NOTHING, 50, 0, reach * 0.55, 100, false, false).equals(eyes) && finds(NOTHING, 50, 0, reach * 0.65, 100, false, false).isEmpty()
                && finds(NOSE, 50, 0, reach * 0.55, 100, false, true).equals(eyes) && finds(NOSE, 50, 0, reach, 100, false, false).equals(nose));
    }

    private static List<Fact> told(Senses s, double scouting) { return Arrays.stream(Fact.values()).filter(f -> ScoutRules.tells(s, scouting, f)).toList(); }

    private static void facts() {
        check("a fact for each 25 points, with both senses", told(BOTH, 24).isEmpty() && told(BOTH, 25).equals(List.of(Fact.SIZE)) && told(BOTH, 249).size() == 9 && told(BOTH, 250).size() == 10);
        check("half as many points again without the sense", !ScoutRules.tells(NOSE, 37, Fact.SIZE) && ScoutRules.tells(NOSE, 37.5, Fact.SIZE) && !ScoutRules.tells(ORDINARY, 74, Fact.AGE) && ScoutRules.tells(ORDINARY, 75, Fact.AGE));
        check("so who it was is never told by prints alone", !told(ORDINARY, 300).contains(Fact.NAME) && !told(ORDINARY, 300).contains(Fact.PEOPLE) && told(ORDINARY, 300).size() == 8 && told(NOSE, 300).size() == 10);
        boolean within = true;
        for (int v = 0; v <= 300; v += 10) for (long seed = -20; seed < 20; seed++) for (int n = 0; n < 40; n++) {
            int[] a = ScoutRules.about(v, n, seed);
            within &= a[0] >= 0 && a[0] <= n && n <= a[1] && a[1] - a[0] <= 10;
        }
        check("a guess holds the truth, and the top knows it", within && ScoutRules.about(300, 17, 5)[0] == 17 && ScoutRules.about(300, 17, 5)[1] == 17 && ScoutRules.about(0, 17, 5)[1] - ScoutRules.about(0, 17, 5)[0] == 10);
        check("a lord's track teaches more than a friend's, and standing still nothing", ScoutRules.found(0, 30, ScoutRules.LORD) == 10 * ScoutRules.found(0, 30, 1) && ScoutRules.travelled(0.1, 20, false) == 0 && ScoutRules.travelled(4.3, 30, true) > ScoutRules.travelled(4.3, 30, false));
    }

    private static void shown() {
        check("an ordinary body is noticed as ever, a small one later, a huge one sooner", near(ScoutRules.shown(sized(1, false)), 1) && near(ScoutRules.shown(sized(0.2, false)), 0.8) && near(ScoutRules.shown(sized(5, false)), 1.25) && near(ScoutRules.shown(sized(1.25, false)), 1.1));
        check("whoever hides is noticed a fifth later", near(ScoutRules.shown(sized(1, true)), 0.8) && near(ScoutRules.shown(sized(0.2, true)), 0.64));
        check("a people of the day sees as ever", near(ScoutRules.rival(Rhythm.DIURNAL, 6_000, false), 1) && near(ScoutRules.rival(Rhythm.DIURNAL, 18_000, true), 1) && near(ScoutRules.rival(Rhythm.RESTLESS, 18_000, true), 1));
        check("a night people further by night and less by day", near(ScoutRules.rival(Rhythm.NOCTURNAL, 18_000, true) * PartyWits.SEES, 96) && near(ScoutRules.rival(Rhythm.NOCTURNAL, 6_000, false) * PartyWits.SEES, 48));
        for (long t : new long[]{23_000, 0, 24_000 * 9 + 12_500}) check("dusk and dawn: " + t, near(ScoutRules.rival(Rhythm.CREPUSCULAR, t, false) * PartyWits.SEES, 96));
        for (long t : new long[]{6_000, 18_000}) check("and between them: " + t, near(ScoutRules.rival(Rhythm.CREPUSCULAR, t, t > 12_000), 1));
    }

    /** The middle of the wild species, and what five bodies make of it all. */
    private static void measured() {
        List<Genome> wild = new ArrayList<>();
        for (long world = 1; world <= 100; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) wild.add(PeopleTests.people(world, row, i, WildPool.THIRD));
        List<Senses> all = wild.stream().map(g -> Senses.of(g, RealParts.PARTS)).toList();
        double perception = middle(all.stream().map(Senses::perception).toList()), size = middle(all.stream().map(Senses::size).toList());
        StringBuilder has = new StringBuilder(String.format(Locale.ROOT, "Senses of %d wild species: perception %.2f and size %.2f in the middle;", all.size(), perception, size));
        for (Sense s : Sense.values()) has.append(String.format(Locale.ROOT, " %s %.1f%%", s.id(), 100.0 * all.stream().filter(x -> x.has(s)).count() / all.size()));
        has.append(String.format(Locale.ROOT, "; night eyes %.1f%%, hides %.1f%%", 100.0 * all.stream().filter(Senses::nightEyes).count() / all.size(), 100.0 * all.stream().filter(Senses::stealth).count() / all.size()));
        System.out.println(has);
        check("the size in the middle is as written: " + size, Math.abs(size / ScoutRules.SIZE - 1) < 0.05);
        // The one nearest the middle, with no sense but eyes, for there are more of those than of any others.
        Senses median = all.stream().filter(s -> s.has().equals(Set.of(Sense.EYES)) && !s.nightEyes()).min(Comparator.comparingDouble(s -> Math.abs(s.perception() - perception))).orElseThrow();
        Genome first = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(new java.util.UUID(1, 2));
        Senses starter = Senses.of(first, RealParts.PARTS);
        // The starter with two pairs of compound eyes in place of its own.
        List<PartPlacement> worn = new ArrayList<>(first.parts().stream().filter(p -> !p.partId().equals("primordia:eyes_basic")).toList());
        for (double angle : new double[]{30, 60}) worn.add(new PartPlacement("primordia:eyes_compound", 0.95, angle, null, 1, true));
        Senses keen = Senses.of(first.withParts(worn), RealParts.PARTS);
        check("four compound eyes are sharp enough to find hideouts in the open: " + keen.perception(), ScoutRules.fits(keen, Ground.OPEN, false) && !ScoutRules.fits(starter, Ground.OPEN, false));
        check("the starter body has eyes and nothing else", starter.has().equals(Set.of(Sense.EYES)));
        Map<String, Senses> bodies = new java.util.LinkedHashMap<>();
        bodies.put("starter", starter);
        bodies.put("median wild", median);
        bodies.put("keen eyes", keen);
        bodies.put("keenest", body(3 * ScoutRules.PERCEPTION, Sense.EYES));
        bodies.put("nose only", NOSE);
        bodies.put("eyes and nose", BOTH);
        bodies.put("no senses", NOTHING);
        bodies.forEach((name, s) -> {
            for (int v = 0; v <= 300; v += 100) {
                double day = ScoutRules.sight(s, v, false, 0), night = ScoutRules.sight(s, v, true, 0);
                System.out.printf(Locale.ROOT, "%-13s (perception %4.1f, size %.2f) Scouting %3d: sees %5.1f by day, %5.1f by night; reads %s%n", name, s.perception(), s.size(), v, day, night, told(s, v).isEmpty() ? "nothing" : told(s, v).stream().map(f -> f.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", ")));
            }
        });
        for (int v = 0; v <= 300; v++) {
            double was = 96 + 0.48 * v;
            if (Math.abs(ScoutRules.sight(median, v, false, 0) / was - 1) > 0.05) check("the body in the middle sees as far as before at " + v, false);
            for (Senses s : bodies.values()) if (ScoutRules.sight(s, v, false, 0) < 57 || ScoutRules.sight(s, v, true, 0) < 28 || ScoutRules.sight(s, v, false, 64) > 480) check("nobody is blind, and nobody sees for ever: " + v, false);
        }
        check("the body in the middle sees 96 blocks by day", Math.abs(ScoutRules.sight(median, 0, false, 0) / 96 - 1) < 0.05 && Math.abs(perception / ScoutRules.PERCEPTION - 1) < 0.05);
    }

    private static double middle(List<Double> of) { return of.stream().sorted().toList().get(of.size() / 2); }
}
