package dev.primordia.core;

import dev.primordia.core.social.Feeling;
import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.rival.HeldKind;
import com.google.gson.JsonParser;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.MoodState.Kind;
import dev.primordia.core.civ.mood.MoodState.News;
import dev.primordia.core.civ.mood.MoodTuning;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.mood.TownMood.Band;
import dev.primordia.core.civ.mood.TownMood.Civic;
import dev.primordia.core.civ.mood.TownMood.Faces;
import dev.primordia.core.civ.mood.TownMood.Needs;
import dev.primordia.core.civ.mood.TownMood.Row;
import dev.primordia.core.civ.mood.TownMood.Source;
import dev.primordia.core.sim.Resource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dependency-free checks for a town's mood ({@code core.civ.mood}). Run with {@code ./gradlew moodTests}. */
public final class MoodTests {
    private static int passed, failed;

    /** Fed, housed, at work, but with nothing else. */
    private static final Needs PLAIN = new Needs(new Faces(0, 0), 2, 6, 0, 0, false, 0, Civic.NONE, false);
    /** Ten citizens with no food, no homes past the camp's, two idle and nothing to do. */
    private static final Needs BLEAK = new Needs(new Faces(0, 4), 0, 10, 0, 2, true, 0, Civic.NONE, false);

    public static void main(String[] args) throws Exception {
        tuningFile();
        bands();
        rows();
        links();
        pay();
        approach();
        protestAndRiot();
        promises();
        partiesFestivalsRaids();
        smallParts();
        income();
        System.out.println("Mood tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tuningFile() throws Exception {
        Map<String, Double> section = new LinkedHashMap<>();
        JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/primordia/civ_tuning.json"))).getAsJsonObject()
                .getAsJsonObject("mood").entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
        List<String> problems = new ArrayList<>();
        MoodTuning file = MoodTuning.read(section, problems);
        check("the data file names only known numbers: " + problems, problems.isEmpty());
        check("the data file gives every number: missing " + file.missing(), file.missing().isEmpty());
        boolean same = true;
        for (MoodValue v : MoodValue.values()) same &= file.of(v) == v.usual;
        check("the usual numbers are the file's", same);

        MoodTuning bad = MoodTuning.read(Map.of("happiness", 3.0, "party_pay", Double.NaN, "riot_pay", 0.25), problems);
        check("an unknown name and a number that is none are reported and left out", problems.size() == 2 && bad.of(MoodValue.PARTY_PAY) == 2);
        MoodTuning.use(bad);
        check("a pack's number is used", MoodValue.RIOT_PAY.get() == 0.25);
        MoodTuning.use(MoodTuning.USUAL);
    }

    static void bands() {
        check("the words start where they should", TownMood.band(100) == Band.JOYFUL && TownMood.band(80) == Band.JOYFUL && TownMood.band(79.9) == Band.CONTENT
                && TownMood.band(50) == Band.CONTENT && TownMood.band(49.9) == Band.RESTLESS && TownMood.band(35) == Band.RESTLESS
                && TownMood.band(34) == Band.WEARY && TownMood.band(20) == Band.WEARY && TownMood.band(19) == Band.ANGRY && TownMood.band(0) == Band.ANGRY);
        boolean falls = true;
        for (int i = 1; i < Band.values().length; i++)
            falls &= Band.values()[i].pay() < Band.values()[i - 1].pay() && Band.values()[i].work() < Band.values()[i - 1].work();
        check("the lower the mood, the less money and the slower the work", falls);
        check("a content town is the town as it was", Band.CONTENT.pay() == 1 && Band.CONTENT.work() == 1);
        check("a new town is content", MoodState.NEW.band() == Band.CONTENT && MoodState.NEW.pay(0, false) == 1);
        check("mood stays in 0 to 100, whatever a save says", MoodState.of(400).mood() == 100 && MoodState.of(-3).mood() == 0 && MoodState.of(Double.NaN).mood() == 50);
    }

    private static int value(Needs n, Source s) {
        return value(n, MoodState.NEW, 0, s);
    }

    private static int value(Needs n, MoodState st, long online, Source s) {
        return TownMood.rows(n, st, online).stream().filter(r -> r.source() == s).findFirst().orElseThrow().value();
    }

    private static Needs people(int citizens, int beds, int leisure, Civic civic) {
        return new Needs(new Faces(0, 0), 2, citizens, beds, 0, false, leisure, civic, false);
    }

    static void rows() {
        check("a town with nothing special stays neutral", TownMood.target(TownMood.rows(PLAIN, MoodState.NEW, 0)) == 50);
        check("food: none, under a day, some, plenty", foodAt(0) == -15 && foodAt(0.5) == -8 && foodAt(2) == 0 && foodAt(3) == 8);
        check("homes: each citizen without a bed counts, and spare room a little", value(people(8, 0, 1, Civic.NONE), Source.HOMES) == -6
                && value(people(8, 4, 1, Civic.NONE), Source.HOMES) == 4 && value(people(30, 0, 9, Civic.NONE), Source.HOMES) == -20);
        check("homes: a big town that houses everyone is proud of it", value(people(94, 88, 0, Civic.NONE), Source.HOMES) == 20 && value(people(14, 8, 1, Civic.NONE), Source.HOMES) == 0);
        check("a big town needs entertainment for half of those past 40", value(people(100, 94, 7, Civic.NONE), Source.LEISURE) == 20 && value(people(100, 94, 6, Civic.NONE), Source.LEISURE) == -5);
        check("work: the idle, and plans with no builder", value(BLEAK, Source.WORK) == -7
                && value(new Needs(new Faces(0, 0), 2, 14, 8, 14, false, 2, Civic.NONE, false), Source.WORK) == -10);
        check("entertainment: one for every ten citizens, or it only hurts", value(people(20, 14, 0, Civic.NONE), Source.LEISURE) == -10
                && value(people(20, 14, 1, Civic.NONE), Source.LEISURE) == -5 && value(people(20, 14, 2, Civic.NONE), Source.LEISURE) == 10);
        check("a small town needs none", value(people(6, 0, 0, Civic.NONE), Source.LEISURE) == 0);
        check("civic objects: one for every five citizens, five of a kind count", TownMood.civicCount(9, 2, 0).equals(new Civic(11, 7))
                && value(people(20, 14, 2, new Civic(3, 3)), Source.CIVIC) == 0 && value(people(20, 14, 2, new Civic(4, 4)), Source.CIVIC) == 4);
        // Spore weighs them the same, so none may outweigh the others.
        Needs best = new Needs(new Faces(50, 0), 99, 1, 90, 0, false, 40, new Civic(900, 900), true), worst = new Needs(new Faces(0, 50), 0, 90, 0, 90, true, 0, Civic.NONE, false);
        check("links, homes, entertainment and civic objects give 20 at most", value(best, Source.LINKS) == 20 && value(best, Source.HOMES) == 20
                && value(best, Source.LEISURE) == 20 && value(best, Source.CIVIC) == 20);
        check("and take 20 at most", value(worst, Source.LINKS) == -20 && value(worst, Source.HOMES) == -20 && value(worst, Source.LEISURE) == -20 && value(worst, Source.CIVIC) == 0);
        check("the mood heads no further than 0 and 100", TownMood.target(TownMood.rows(best, MoodState.NEW, 0)) == 100 && TownMood.target(TownMood.rows(worst, MoodState.NEW, 0)) == 0);
        check("an empty town has no wants", TownMood.target(TownMood.rows(new Needs(new Faces(0, 0), 0, 0, 0, 0, false, 0, Civic.NONE, false), MoodState.NEW, 0)) >= 50);
        check("every line is there once, in order", TownMood.rows(PLAIN, MoodState.NEW, 0).stream().map(Row::source).toList()
                .equals(List.of(Source.LINKS, Source.FOOD, Source.HOMES, Source.WORK, Source.LEISURE, Source.CIVIC, Source.SAFETY, Source.FESTIVAL, Source.PARTY, Source.ANTHEM)));
        check("golems add one safety each, three at most", TownMood.golemSafety(0) == 0 && TownMood.golemSafety(2) == 2 && TownMood.golemSafety(9) == 3
                && value(new Needs(new Faces(0, 0), 2, 6, 0, 0, false, 0, Civic.NONE, false, false, 2), Source.SAFETY) == 2);
        check("a tune of its own lifts it by 2", value(PLAIN, Source.ANTHEM) == 0 && value(new Needs(new Faces(0, 0), 2, 6, 0, 0, false, 0, Civic.NONE, false, true), Source.ANTHEM) == 2);
    }

    private static int foodAt(double days) {
        return value(new Needs(new Faces(0, 0), days, 6, 0, 0, false, 0, Civic.NONE, false), Source.FOOD);
    }

    static void links() {
        CityPlan.Plot a = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 0), b = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1);
        CityPlan.Plot far = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 1);
        check("a Market and a House earn, whichever comes first", money(TownBuilding.HOUSE, a, TownBuilding.MARKET, b) == 50 && money(TownBuilding.MARKET, a, TownBuilding.HOUSE, b) == 50);
        check("so do a Workshop and a Market", money(TownBuilding.WORKSHOP, a, TownBuilding.MARKET, b) == 50 && money(TownBuilding.MARKET, a, TownBuilding.WORKSHOP, b) == 50);
        check("a Temple and a House earn nothing", money(TownBuilding.TEMPLE, a, TownBuilding.HOUSE, b) == 0);
        check("a Temple minds a Workshop next door", TownEffects.links(town(TownBuilding.WORKSHOP, a), b, TownBuilding.TEMPLE, 3).stream().anyMatch(l -> l.cheer() == -1)
                && TownEffects.links(town(TownBuilding.TEMPLE, a), b, TownBuilding.WORKSHOP, 3).stream().anyMatch(l -> l.cheer() == -1));
        check("a Works and a House earn, whichever comes first, and the Works is one unhappy point by itself", works(TownBuilding.WORKS, far, TownBuilding.HOUSE, b) == 400 && works(TownBuilding.HOUSE, far, TownBuilding.WORKS, b) == 400
                && cheer(TownBuilding.WORKS, a, TownBuilding.HOUSE, b) == -1 && cheer(TownBuilding.HOUSE, a, TownBuilding.WORKS, b) == -1);
        check("a Playhouse and a House lift the mood", cheer(TownBuilding.PLAYHOUSE, far, TownBuilding.HOUSE, b) == 1 && cheer(TownBuilding.HOUSE, far, TownBuilding.PLAYHOUSE, b) == 1);
        check("a Works and a Playhouse lower it, beside the Works' own", cheer(TownBuilding.WORKS, far, TownBuilding.PLAYHOUSE, b) == -2 && cheer(TownBuilding.PLAYHOUSE, far, TownBuilding.WORKS, b) == -2);
        check("a Playhouse beside the Hall lifts it too", cheer(TownBuilding.PLAYHOUSE, a, TownBuilding.HOUSE, b) == 2);
        CityPlan.Plot anchor = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 0, 2), beside = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 2);
        List<TownBuilding.Placed> wide = new ArrayList<>(town(TownBuilding.HOUSE, beside));
        wide.add(new TownBuilding.Placed(TownBuilding.WORKS, anchor, UUID.randomUUID(), true, true));
        check("one that fills its ward links from all four plots, whichever came first", dev.primordia.core.civ.TownIncome.works(wide, 4, 5) == dev.primordia.core.civ.TownIncome.works(List.of(wide.get(1), wide.get(0)), 4, 5)
                && dev.primordia.core.civ.TownIncome.works(wide, 4, 5) >= 400);
        neighbours();
        draft();
        wards();
        check("a finished Works gives five citizens a job", TownEffects.jobs(town(TownBuilding.WORKS, a)) == 5 && TownEffects.jobs(town(TownBuilding.HOUSE, a)) == 0);
        check("a Playhouse entertains", TownEffects.leisure(town(TownBuilding.PLAYHOUSE, a)) == 1 && TownEffects.leisure(town(TownBuilding.WORKS, a)) == 0);
        List<TownBuilding.Placed> pretty = new ArrayList<>(town(TownBuilding.FOUNTAIN, a));
        pretty.addAll(town(TownBuilding.GARDEN, b));
        Civic lit = new Civic(2, 2).plus(TownMood.civicCount(TownEffects.civic(pretty)));
        check("each civic object keeps five citizens content, beside the lamps", lit.equals(new Civic(4, 4)) && value(people(20, 14, 2, lit), Source.CIVIC) == 4
                && value(people(21, 14, 2, lit), Source.CIVIC) == 0);
        check("happy and unhappy points are counted apart", TownMood.faces(List.of(new TownEffects.Link("", 2), new TownEffects.Link("", -1), new TownEffects.Link("", 0, 1))).equals(new Faces(2, 1)));
        check("pips are the difference, five at most", new Faces(4, 1).pips() == 3 && new Faces(9, 0).pips() == 5 && new Faces(0, 9).pips() == -5);
        check("other lines give a face for every 3 mood", Faces.of(new Faces(2, 0), List.of(new Row(Source.LINKS, 6, 0, 0), new Row(Source.FOOD, 8, 0, 0), new Row(Source.HOMES, -6, 0, 0)))
                .equals(new Faces(5, 2)));
    }

    /** What two buildings give each other never depends on which came first, and the preview is what the town then gets. */
    static void neighbours() {
        List<TownBuilding> kinds = List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.BARRACKS, TownBuilding.TEMPLE, TownBuilding.PLAYHOUSE, TownBuilding.WORKS);
        java.util.Random r = new java.util.Random(7);
        List<CityPlan.Plot> plots = CityPlan.plots(4);
        boolean same = true, told = true;
        for (int i = 0; i < 60; i++) {
            List<CityPlan.Plot> free = new ArrayList<>(plots);
            java.util.Collections.shuffle(free, r);
            List<TownBuilding.Placed> t = new ArrayList<>(List.of(new TownBuilding.Placed(TownBuilding.HOUSE, plots.get(0), UUID.randomUUID(), true)));
            free.remove(plots.get(0));
            for (CityPlan.Quarter q : CityPlan.Quarter.values()) t.add(new TownBuilding.Placed(TownBuilding.HOUSE, take(free, q), UUID.randomUUID(), true)); // the quarters keep their names
            int named = t.size();
            for (int n = 0; n < 24; n++) t.add(new TownBuilding.Placed(kinds.get(r.nextInt(kinds.size())), free.remove(0), UUID.randomUUID(), true));
            List<TownBuilding.Placed> mixed = new ArrayList<>(t.subList(named, t.size()));
            java.util.Collections.shuffle(mixed, r);
            mixed.addAll(0, t.subList(0, named));
            same &= Arrays.equals(sums(TownEffects.links(t, 4)), sums(TownEffects.links(mixed, 4)));
            TownBuilding kind = kinds.get(r.nextInt(kinds.size()));
            double[] before = sums(TownEffects.links(t, 4)), adds = sums(TownEffects.links(t, free.get(0), kind, 4));
            t.add(new TownBuilding.Placed(kind, free.get(0), UUID.randomUUID(), true));
            double[] after = sums(TownEffects.links(t, 4));
            for (int k = 0; k < 3; k++) told &= Math.abs(before[k] + adds[k] - after[k]) < 1e-6;
        }
        check("a town's links are the same in whatever order it was built", same);
        check("what the plan says a building adds is what it adds", told);
        CityPlan.Plot a = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 0), b = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1);
        check("a Market and a House lift the mood, whichever comes first", cheer(TownBuilding.HOUSE, a, TownBuilding.MARKET, b) == 1 && cheer(TownBuilding.MARKET, a, TownBuilding.HOUSE, b) == 1);

        for (int rings = 1; rings <= CityPlan.MAX_RINGS; rings++) {
            dev.primordia.core.civ.PlanMap m = new dev.primordia.core.civ.PlanMap(rings, 176);
            boolean apart = m.half <= 88, found = true;
            List<CityPlan.Plot> all = CityPlan.plots(rings);
            for (CityPlan.Plot p : all) {
                var x = m.box(p);
                found &= p.equals(m.at(x.x(), x.y())) && p.equals(m.at(x.x() + x.size() - 1, x.y() + x.size() - 1));
                apart &= Math.abs(x.cx()) + x.size() / 2 <= m.half && (p.minX() > 0) == (x.x() > 0) && (p.minZ() > 0) == (x.y() > 0);
            }
            check("the map of " + rings + " rings fits, and each plot is found where it is drawn", apart && found);
        }
        overhead();
    }

    /** The planner's view from above: the pointer finds the ground that is drawn under it, and a town fits however its player's screen and view distance are. */
    private static void overhead() {
        var v = new dev.primordia.core.civ.PlanView(100, 64, -40, 135, 48, 90, 45);
        double[] eye = v.eye(), middle = v.onScreen(100, 64, -40, 1.8);
        check("the planner's eye stands above the town, south-east of it", eye[0] > 100 && eye[1] > 64 && eye[2] > -40);
        check("what it looks at is in the middle", Math.abs(middle[0]) < 1e-9 && Math.abs(middle[1]) < 1e-9);
        double[] east = v.onScreen(120, 64, -40, 1.8), north = v.onScreen(100, 64, -60, 1.8), high = v.onScreen(100, 74, -40, 1.8);
        check("east is right and nearer, north is right and further off, and up is up", east[0] > 0 && east[1] < 0 && north[0] > 0 && north[1] > 0 && high[1] > 0);
        boolean same = true;
        for (double x = -0.9; x <= 0.9; x += 0.3) for (double y = -0.9; y <= 0.9; y += 0.3) {
            double[] d = v.ray(x, y, 1.8);
            double far = (64 - eye[1]) / d[1];
            double[] back = v.onScreen(eye[0] + d[0] * far, 64, eye[2] + d[2] * far, 1.8);
            same &= Math.abs(back[0] - x) < 1e-9 && Math.abs(back[1] - y) < 1e-9;
        }
        check("the pointer finds what is drawn under it", same);
        check("what is behind the eye is nowhere", v.onScreen(eye[0] + 50, eye[1] + 50, eye[2] + 50, 1.8) == null);
        for (int rings = 1; rings <= CityPlan.MAX_RINGS; rings++) for (double aspect : new double[]{4 / 3.0, 16 / 9.0, 21 / 9.0}) {
            int edge = CityPlan.edge(rings) + 2;
            var w = dev.primordia.core.civ.PlanView.whole(0, 64, 0, edge, aspect, rings > dev.primordia.core.civ.CitySize.GREAT_CITY.rings ? 288 : 192);
            boolean fits = w != null;
            for (int i = 0; fits && i < 4; i++) {
                double[] s = w.onScreen((i & 1) == 0 ? -edge : edge, 64, (i & 2) == 0 ? -edge : edge, aspect);
                fits = s != null && Math.abs(s[0]) <= 1 && s[1] <= 1 && s[1] >= -0.7;
            }
            check("a town of " + rings + " rings fits a screen " + Math.round(aspect * 100) + " wide, clear of the buildings to pick from", fits);
        }
        int edge = CityPlan.edge(4) + 2;
        var far = dev.primordia.core.civ.PlanView.whole(0, 64, 0, edge, 16 / 9.0, 256);
        var near = dev.primordia.core.civ.PlanView.whole(0, 64, 0, edge, 16 / 9.0, far.reach(0, 0, edge) - 8);
        check("a shorter view distance looks further down", near != null && near.pitch() > far.pitch() && near.reach(0, 0, edge) < far.reach(0, 0, edge));
        check("one too short for the town shows none of it", dev.primordia.core.civ.PlanView.whole(0, 64, 0, edge, 16 / 9.0, 32) == null);
    }

    /** A draft keeps its order, refuses what can't stand, and hands the builders the first building the town is large enough for. */
    private static void draft() {
        CityPlan.Quarter q = CityPlan.Quarter.SOUTH_EAST;
        CityPlan.Plot a = new CityPlan.Plot(q, 1, 1), b = new CityPlan.Plot(q, 1, 0), c = new CityPlan.Plot(q, 3, 3), d = new CityPlan.Plot(CityPlan.Quarter.NORTH_WEST, 1, 1);
        var none = dev.primordia.core.civ.TownDraft.NONE;
        java.util.function.BiFunction<TownBuilding, CityPlan.Plot, dev.primordia.core.civ.TownDraft.Entry> on = (k, p) -> new dev.primordia.core.civ.TownDraft.Entry(k, p, false);
        var t = none.with(on.apply(TownBuilding.MARKET, c)).with(on.apply(TownBuilding.HOUSE, a)).with(on.apply(TownBuilding.HOUSE, b)).with(on.apply(TownBuilding.WORKS, d));
        check("runs of one kind go together", t.runs().size() == 3 && t.runs().get(1).size() == 2 && t.runs().get(1).from() == 1);
        check("a plot past the edge waits, the next one doesn't", t.next(2).get().plot().equals(a) && t.next(4).get().plot().equals(c));
        check("a run moves whole", t.moved(b, -1).entries().get(0).plot().equals(a) && t.moved(b, -1).entries().get(2).plot().equals(c) && t.moved(c, -1).equals(t) && t.moved(d, 1).equals(t));
        check("a plot is pencilled once", t.refusal(on.apply(TownBuilding.HOUSE, a), List.of()).equals(java.util.Optional.of(TownBuilding.Refusal.TAKEN)));
        var spire = none.with(on.apply(TownBuilding.SPIRE, a));
        check("one spire", spire.refusal(on.apply(TownBuilding.SPIRE, b), List.of()).equals(java.util.Optional.of(TownBuilding.Refusal.ONE_ONLY)));
        check("the square and past the last ring hold nothing", t.refusal(on.apply(TownBuilding.HOUSE, new CityPlan.Plot(q, CityPlan.MAX_RINGS, 0)), List.of()).isPresent());
        var stands = new TownBuilding.Placed(TownBuilding.STATUE, a, UUID.randomUUID(), true);
        check("what is built over is forgotten", t.fitting(List.of(stands)).entries().size() == 3 && t.fitting(List.of()) == t);
        check("the queue stops when it is empty", none.building(true).equals(none) && !spire.building(true).without(a).building());
        check("the price of it all", t.materials() == TownBuilding.MARKET.materials + 2 * TownBuilding.HOUSE.materials + TownBuilding.WORKS.materials);
    }

    /** What the citizens put up in a painted ward, and what counts as a district. */
    private static void wards() {
        var se = CityPlan.Quarter.SOUTH_EAST;
        java.util.function.BiFunction<Integer, Integer, CityPlan.Plot> at = (x, z) -> new CityPlan.Plot(se, x, z);
        java.util.function.Function<WardPlan.Purpose, WardPlan.Ward> fill = p -> new WardPlan.Ward(p, true);
        List<TownBuilding.Placed> t = new ArrayList<>();
        java.util.function.BiConsumer<TownBuilding, CityPlan.Plot> put = (k, p) -> t.add(new TownBuilding.Placed(k, p, UUID.randomUUID(), true));
        var none = WardPlan.NONE;
        var homes = none.with(at.apply(3, 1), fill.apply(WardPlan.Purpose.HOMES));
        check("a ward is one, whichever plot is painted", homes.equals(none.with(at.apply(2, 0), fill.apply(WardPlan.Purpose.HOMES))) && homes.at(at.apply(3, 0)).isPresent() && homes.with(at.apply(2, 1), null).equals(none));
        check("the plots round the square are no ward", none.with(at.apply(1, 1), fill.apply(WardPlan.Purpose.HOMES)) == none);
        check("nothing goes up past the edge", homes.next(t, List.of(), 2, 20).isEmpty());
        List<TownBuilding> kinds = new ArrayList<>();
        for (int i = 0; i < 5; i++) homes.next(t, List.of(), 4, 20).ifPresent(e -> {
            kinds.add(e.kind());
            put.accept(e.kind(), e.plot());
        });
        check("three Houses and a decoration fill Homes", kinds.equals(List.of(TownBuilding.HOUSE, TownBuilding.HOUSE, TownBuilding.HOUSE, TownBuilding.GARDEN)));
        t.clear();
        var next = homes.next(t, homes.wards().keySet().iterator().next().ward().orElseThrow().subList(0, 3), 4, 20);
        check("a plot spoken for is left free", next.isPresent() && next.get().plot().equals(at.apply(3, 1)));
        // Complete wards.
        CityPlan.Plot home = at.apply(2, 0);
        List<CityPlan.Plot> four = home.ward().orElseThrow();
        WardPlan rowPlan = none.with(home, new WardPlan.Ward(WardPlan.Purpose.HOMES, false));
        java.util.function.BiFunction<TownBuilding, Integer, TownBuilding.Placed> on = (k, i) -> new TownBuilding.Placed(k, four.get(i), new java.util.UUID(7, i), true);
        List<TownBuilding.Placed> row = List.of(on.apply(TownBuilding.HOUSE, 0), on.apply(TownBuilding.HOUSE, 1), on.apply(TownBuilding.HOUSE, 2), on.apply(TownBuilding.GARDEN, 3));
        check("four plots that suit it, or a decoration, complete a ward", rowPlan.complete(home, row) && rowPlan.helped(four.get(3), WardPlan.Purpose.HOMES, row));
        check("three don't", !rowPlan.complete(home, row.subList(0, 3)));
        check("nor something else among them", !rowPlan.complete(home, List.of(row.get(0), row.get(1), row.get(2), on.apply(TownBuilding.WATCHTOWER, 3))));
        check("nor one still going up", !rowPlan.complete(home, List.of(row.get(0), row.get(1), row.get(2), new TownBuilding.Placed(TownBuilding.HOUSE, four.get(3), new java.util.UUID(7, 9), false))));
        check("nor decorations alone", !rowPlan.complete(home, java.util.stream.IntStream.range(0, 4).mapToObj(i -> on.apply(TownBuilding.GARDEN, i)).toList()));
        WardPlan yardPlan = WardPlan.NONE;
        List<TownBuilding.Placed> yards = new java.util.ArrayList<>();
        for (CityPlan.Plot k : List.of(at.apply(2, 0), at.apply(0, 2), at.apply(2, 2))) {
            yardPlan = yardPlan.with(k, new WardPlan.Ward(WardPlan.Purpose.CRAFT, true));
            yards.add(new TownBuilding.Placed(TownBuilding.WORKS, k, new java.util.UUID(8, yards.size()), true, true));
        }
        check("one big building completes a ward, and only two of a kind help", yardPlan.helping(WardPlan.Purpose.CRAFT, yards).size() == 2
                && !yardPlan.helping(WardPlan.Purpose.CRAFT, yards).contains(at.apply(2, 2)) && yardPlan.complete(at.apply(2, 2), yards));
        check("their Works need a hand less each", dev.primordia.core.civ.TownEffects.jobs(yards, yardPlan) == dev.primordia.core.civ.TownEffects.jobs(yards) - 2);
        java.util.Set<String> words = new java.util.HashSet<>();
        int all = 0;
        for (CityPlan.Plot p : CityPlan.plots(CityPlan.MAX_RINGS)) if (WardPlan.key(p).filter(p::equals).isPresent()) {
            all++;
            words.add(WardPlan.word(p));
        }
        check("every ward of the greatest city has a name of its own", all == 84 && words.size() == all);
        check("only a ward left to them is filled", none.with(at.apply(2, 0), new WardPlan.Ward(WardPlan.Purpose.HOMES, false)).next(t, List.of(), 4, 20).isEmpty());
        var craft = none.with(at.apply(2, 0), fill.apply(WardPlan.Purpose.CRAFT));
        check("a Works takes the whole ward", craft.next(t, List.of(), 4, 20).filter(e -> e.kind() == TownBuilding.WORKS && e.ward()).isPresent());
        check("no Works without citizens for it", craft.next(t, List.of(), 4, 0).isEmpty());
        put.accept(TownBuilding.HOUSE, at.apply(3, 3));
        var green = none.with(at.apply(2, 0), fill.apply(WardPlan.Purpose.GREEN)).with(at.apply(2, 2), fill.apply(WardPlan.Purpose.HOMES));
        check("the ward nearest the Hall comes first", green.next(t, List.of(), 4, 20).get().plot().equals(at.apply(2, 0)));
        t.clear();
        put.accept(TownBuilding.HOUSE, at.apply(2, 0));
        put.accept(TownBuilding.MARKET, at.apply(2, 2));
        put.accept(TownBuilding.HOUSE, at.apply(0, 2));
        var three = homes.with(at.apply(2, 2), fill.apply(WardPlan.Purpose.TRADE)).with(at.apply(0, 2), fill.apply(WardPlan.Purpose.ARMS));
        check("a ward counts as a district once something that suits it stands", three.districts(t) == 2);
        t.add(new TownBuilding.Placed(TownBuilding.GARDEN, at.apply(2, 1), UUID.randomUUID(), true));
        check("decorations alone make no district", three.with(at.apply(2, 0), fill.apply(WardPlan.Purpose.GREEN)).districts(t) == 1);
        t.remove(3);
        check("a town without wards keeps the districts it had", none.districts(t) == TownEffects.namedDistricts(t));
        double quiet = sums(TownEffects.links(t, 4))[0], loud = sums(TownEffects.links(t, 4, three))[0];
        check("a House in a loud ward costs one mood", loud == quiet - 1);
        check("the reserve stays in bounds", none.reserve(-50).reserve() == 0 && none.reserve(5000).reserve() == WardPlan.MOST);
    }

    private static CityPlan.Plot take(List<CityPlan.Plot> free, CityPlan.Quarter q) {
        CityPlan.Plot p = free.stream().filter(x -> x.quarter() == q).findFirst().orElseThrow();
        free.remove(p);
        return p;
    }

    private static double[] sums(List<TownEffects.Link> links) {
        double[] n = new double[3];
        for (TownEffects.Link l : links) {
            n[0] += l.cheer();
            n[1] += l.trade();
            n[2] += l.credits();
        }
        return n;
    }

    /** The money a town makes by itself: Spore's 400 a link, with a day for its minute. */
    static void income() throws Exception {
        Map<String, Double> section = new LinkedHashMap<>();
        JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/primordia/civ_tuning.json"))).getAsJsonObject()
                .getAsJsonObject("income").entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
        List<String> problems = new ArrayList<>();
        check("the usual income is the file's", IncomeTuning.read(section, problems).equals(IncomeTuning.USUAL) && problems.isEmpty() && section.size() == 11);
        IncomeTuning bad = IncomeTuning.read(Map.of("gold", 3.0, "start", Double.NaN, "crate", -5.0), problems);
        check("an unknown name is reported, a number that is none left out, and none is below 0", problems.size() == 1 && bad.start() == 1000 && bad.crate() == 0);

        CityPlan.Plot hall = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 0), b = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1),
                c = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 1), d = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 2);
        check("a Works alone earns nothing", TownIncome.works(town(TownBuilding.WORKS, b), 3, 20) == 0);
        check("beside the Hall it earns one link", TownIncome.works(town(TownBuilding.WORKS, hall), 3, 20) == 400);
        List<TownBuilding.Placed> works = town(TownBuilding.WORKS, b);
        List<TownBuilding.Placed> homes = new ArrayList<>(town(TownBuilding.HOUSE, c));
        homes.addAll(town(TownBuilding.HOUSE, d));
        List<TownBuilding.Placed> before = new ArrayList<>(works), after = new ArrayList<>(homes);
        before.addAll(homes);
        after.addAll(works);
        check("each House beside it is a link, whichever came first", TownIncome.works(before, 3, 20) == 800 && TownIncome.works(after, 3, 20) == 800);
        check("a level 2 Works earns half again", TownIncome.works(List.of(works.get(0).atLevel(2), homes.get(0)), 3, 20) == 600);
        check("too few citizens staff it in part", TownIncome.works(before, 3, 2) == 320 && TownIncome.works(before, 3, 0) == 0);
        check("the mood's share stays between a half and double", TownIncome.paid(800, 0.25) == 400 && TownIncome.paid(800, 1.2) == 960 && TownIncome.paid(800, 2.4) == 1600);

        check("a held city pays by its level and how it joined", TownIncome.city(HeldKind.KINDRED, 2, 9, 0) == 400 && TownIncome.city(HeldKind.PARTNER, 2, 9, 0) == 1200
                && TownIncome.city(HeldKind.OCCUPIED, 2, 0, 0) == 400 && TownIncome.city(HeldKind.OCCUPIED, 2, 9, 0) == 800);
        check("and less for each city over the cap, never below nothing", TownIncome.city(HeldKind.OCCUPIED, 1, 9, 2) == 320 && TownIncome.city(HeldKind.OCCUPIED, 1, 9, 30) == 0);
        check("a crate is worth its good", TownIncome.crate("minecraft:oak_log") == 100 && TownIncome.crate("minecraft:iron_ingot") == 200 && TownIncome.crate("minecraft:dirt") == 50);
        Map<String, Double> market = new LinkedHashMap<>();
        JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/primordia/civ_tuning.json"))).getAsJsonObject()
                .getAsJsonObject("market").entrySet().forEach(e -> market.put(e.getKey(), e.getValue().getAsDouble()));
        List<String> wrong = new ArrayList<>();
        var usual = dev.primordia.core.civ.rival.MarketTuning.USUAL;
        check("the usual market is the file's", dev.primordia.core.civ.rival.MarketTuning.read(market, wrong).equals(usual) && wrong.isEmpty() && market.size() == usual.getClass().getRecordComponents().length);
        check("a full harvest brings Spore's 1,000, the smallest 100", TownIncome.goods(20) == 1000 && TownIncome.goods(2) == 100);
    }

    private static List<TownBuilding.Placed> town(TownBuilding k, CityPlan.Plot p) {
        return List.of(new TownBuilding.Placed(k, p, UUID.randomUUID(), true));
    }

    private static int cheer(TownBuilding k, CityPlan.Plot p, TownBuilding l, CityPlan.Plot q) {
        List<TownBuilding.Placed> t = new ArrayList<>(town(k, p));
        t.addAll(town(l, q));
        return TownEffects.cheer(t, 3);
    }

    private static int money(TownBuilding k, CityPlan.Plot p, TownBuilding l, CityPlan.Plot q) {
        List<TownBuilding.Placed> t = new ArrayList<>(town(k, p));
        t.addAll(town(l, q));
        return dev.primordia.core.civ.TownIncome.trade(t, 3);
    }

    private static int works(TownBuilding k, CityPlan.Plot p, TownBuilding l, CityPlan.Plot q) {
        List<TownBuilding.Placed> t = new ArrayList<>(town(k, p));
        t.addAll(town(l, q));
        return dev.primordia.core.civ.TownIncome.works(t, 3, 5);
    }

    static void pay() {
        MoodState happy = MoodState.of(60).party(4), sad = MoodState.of(40).party(4);
        check("a party doubles the day's money over 50", happy.pay(4, false) == 2 && happy.pay(5, false) == 1);
        check("but not at 50 or under", MoodState.of(50).party(4).pay(4, false) == 1 && sad.pay(4, false) == Band.RESTLESS.pay());
        check("a festival does the same", MoodState.of(60).festival(4, 3).pay(4, false) == 2);
        MoodState riot = riot(10, 30);
        check("a riot halves it under 50", riot.pay(10, false) == Band.WEARY.pay() * 0.5);
        check("until the second dusk", riot.rioting(10, true) && riot.rioting(11, false) && !riot.rioting(11, true) && riot.pay(11, true) == Band.WEARY.pay());
        check("but not over 50", riot(10, 60).pay(10, false) == 1);
        check("the chests' daily money follows, their materials don't", TownGoods.dailyCap(Resource.WEALTH, 10, 1, 2) == 2 * TownGoods.dailyCap(Resource.WEALTH, 10, 1)
                && TownGoods.dailyCap(Resource.MATERIALS, 10, 1, 2) == TownGoods.dailyCap(Resource.MATERIALS, 10, 1));
        check("an angry town still takes some", TownGoods.dailyCap(Resource.WEALTH, 1, 1, 0.01) >= 1);
        check("a joyful town is spoken of, and a riot too", MoodState.of(90).renown(0, false) == 2 && riot.renown(10, false) == -5 && MoodState.NEW.renown(0, false) == 0);
        check("a mood's face goes from angry to joyful, a relation's from hostile to allied", Feeling.of(TownMood.Band.ANGRY) == Feeling.FURIOUS && Feeling.of(TownMood.Band.JOYFUL) == Feeling.DELIGHTED
                && Feeling.of(TownMood.Band.RESTLESS) == Feeling.CALM && Feeling.of(-100) == Feeling.FURIOUS && Feeling.of(0) == Feeling.CALM && Feeling.of(100) == Feeling.DELIGHTED);
        check("Renown shows it in a line", InfluenceRules.town(List.of(), 3, 0, 0).withMood(2).total() == InfluenceRules.town(List.of(), 3, 0, 0).total() + 2);
    }

    private static MoodState riot(long since, double mood) {
        return new MoodState(mood, 0, 0, Civic.NONE, false, MoodState.Timed.NONE, new MoodState.Unrest(Kind.RIOT, since, 3, false, Source.FOOD, -15), java.util.Optional.empty());
    }

    static void approach() {
        double target = TownMood.target(TownMood.rows(BLEAK, MoodState.NEW, 1));
        MoodState s = MoodState.NEW.dawn(BLEAK, 1).state();
        check("a fifth of the way each dawn", Math.abs(s.mood() - (50 + (target - 50) * 0.2)) < 1e-9);
        MoodState up = MoodState.of(20);
        for (int d = 1; d < 60; d++) up = up.dawn(PLAIN, d).state();
        check("it settles at its target", Math.abs(up.mood() - 50) < 0.1);
        MoodState seen = MoodState.NEW.dawn(new Needs(new Faces(0, 0), 2, 6, 0, 0, false, 0, new Civic(7, 5), true), 1).state();
        check("what was seen of the town is kept", seen.civic().equals(new Civic(7, 5)) && seen.walls());
    }

    static void protestAndRiot() {
        MoodState s = MoodState.NEW;
        long day = 0;
        while (s.band().atLeast(Band.RESTLESS)) s = s.dawn(BLEAK, ++day).state();
        long low = day;
        News news = News.NONE;
        while (news != News.PROTEST && day < 100) {
            var d = s.dawn(BLEAK, ++day);
            s = d.state();
            news = d.news();
        }
        check("weary for three whole days, or angry for one: they protest", s.unrest().kind() == Kind.PROTEST && day - low <= 3 && day > low);
        check("for what is worst", s.unrest().cause() == MoodState.worst(TownMood.rows(BLEAK, s, day)).orElseThrow().source());
        check("a protest nobody saw doesn't turn into a riot", unseen(s, day).unrest().kind() == Kind.PROTEST);

        MoodState held = s;
        long d = day;
        for (int i = 0; i < 3; i++) held = held.stood().dawn(BLEAK, ++d).state();
        check("three days of standing there do", held.unrest().kind() == Kind.RIOT && held.unrest().since() == d && held.rioting(d, false));
        check("a party doesn't end a riot", held.calmed().unrest().kind() == Kind.RIOT);
        held = held.dawn(BLEAK, ++d).state();
        check("it goes on the day after", held.rioting(d, false));
        var over = held.dawn(BLEAK, ++d);
        check("and is over at the third dawn", over.news() == News.RIOT_OVER && over.state().unrest().kind() == Kind.CALM);

        Source cause = s.unrest().cause();
        Needs fixed = new Needs(new Faces(0, 0), 5, 10, 8, 0, false, 1, Civic.NONE, false);
        check("putting it right sends them home at once", s.seen(TownMood.rows(fixed, s, day)).unrest().kind() == Kind.CALM
                && s.seen(TownMood.rows(BLEAK, s, day)) == s && cause.asked);
        check("a party or a festival does too", s.party(day).unrest().kind() == Kind.CALM && s.festival(day, 2).unrest().kind() == Kind.CALM);
        check("nobody protests in a town that only lacks luck", MoodState.worst(TownMood.rows(PLAIN, MoodState.NEW, 0)).isEmpty());
        check("a fifth of the citizens, two at least, no more than may", MoodState.protesters(20, 18) == 4 && MoodState.protesters(6, 5) == 2 && MoodState.protesters(6, 1) == 1);
    }

    private static MoodState unseen(MoodState s, long day) {
        for (int i = 0; i < 10; i++) s = s.dawn(BLEAK, ++day).state();
        return s;
    }

    static void promises() {
        MoodState protest = new MoodState(30, 0, 4, Civic.NONE, false, MoodState.Timed.NONE, new MoodState.Unrest(Kind.PROTEST, 5, 1, true, Source.FOOD, -15), java.util.Optional.empty());
        check("there is nothing to promise a calm town", MoodState.NEW.promised(5).isEmpty() && riot(5, 30).promised(5).isEmpty());
        MoodState s = protest.promised(5).orElseThrow();
        check("a promise sends them home", s.unrest().kind() == Kind.CALM && s.promise().orElseThrow().source() == Source.FOOD);
        MoodState waiting = s.dawn(BLEAK, 6).state();
        check("they wait, and don't protest meanwhile", waiting.promise().isPresent() && waiting.unrest().kind() == Kind.CALM);
        var broken = waiting.dawn(BLEAK, 7);
        double plain = waiting.mood() + (TownMood.target(TownMood.rows(BLEAK, waiting, 7)) - waiting.mood()) * 0.2;
        check("a broken promise costs 10", broken.news() == News.PROMISE_BROKEN && Math.abs(broken.state().mood() - (plain - 10)) < 1e-9 && broken.state().promise().isEmpty());
        var kept = waiting.dawn(PLAIN, 7);
        check("a kept one costs nothing", kept.news() == News.PROMISE_KEPT && kept.state().mood() > waiting.mood());
    }

    static void partiesFestivalsRaids() {
        MoodState p = MoodState.NEW.party(3);
        check("a party lifts the mood by 5 for two days", value(PLAIN, p, 3, Source.PARTY) == 5 && value(PLAIN, p, 4, Source.PARTY) == 5 && value(PLAIN, p, 5, Source.PARTY) == 0);
        check("one every three days", MoodState.NEW.partyWait(0) == 0 && p.partyWait(3) == 3 && p.partyWait(5) == 1 && p.partyWait(6) == 0);
        MoodState f = MoodState.NEW.festival(3, 5);
        check("a festival by its stars, for three days", value(PLAIN, f, 5, Source.FESTIVAL) == 10 && value(PLAIN, f, 6, Source.FESTIVAL) == 0
                && value(PLAIN, MoodState.NEW.festival(3, 2), 3, Source.FESTIVAL) == 4);
        check("a raid lost hurts for three days, one beaten helps for two", value(PLAIN, MoodState.NEW.raid(3, false), 5, Source.SAFETY) == -10
                && value(PLAIN, MoodState.NEW.raid(3, false), 6, Source.SAFETY) == 0 && value(PLAIN, MoodState.NEW.raid(3, true), 4, Source.SAFETY) == 5
                && value(PLAIN, MoodState.NEW.raid(3, true), 5, Source.SAFETY) == 0);
        check("a wall helps", value(new Needs(new Faces(0, 0), 2, 6, 0, 0, false, 0, Civic.NONE, true), Source.SAFETY) == 3);
    }

    static void smallParts() {
        check("an angry city is easier to sway than a happy one", TownMood.sway(0) == 1.5 && TownMood.sway(50) == 1 && TownMood.sway(100) == 0.5);
        double colony = TownMood.target(TownMood.forColony(5, 4, 0, false, 1)), hard = TownMood.target(TownMood.forColony(0, 12, 0, true, 0));
        check("a colony has a shorter list by the same rules", colony > 50 && hard < 20 && TownMood.forColony(5, 4, 0, false, 1).size() == 4);
        check("sources and numbers keep their names", Source.byId("leisure").orElseThrow() == Source.LEISURE && Source.byId("nope").isEmpty()
                && MoodValue.byId("party_pay").orElseThrow() == MoodValue.PARTY_PAY);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
