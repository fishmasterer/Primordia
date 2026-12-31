package dev.primordia.core;

import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/** The empires' freighters: where one is by the clock, what its landing and its loss leave behind, and how many fly. Dependency-free. */
public final class ErrandTests {
    private static int passed, failed;

    public static void main(String[] args) {
        legs();
        jobs();
        landing();
        loss();
        held();
        prices();
        week();
        acts();
        captains();
        harbour();
        loads();
        ways();
        System.out.println("ErrandTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Errand trip(long id, int from, int to, boolean trouble) {
        return new Errand(id, "a", from, to, "moonsalt", ErrandRules.LOTS, 1000, trouble);
    }

    static void legs() {
        Errand e = trip(1, 5, 9, true);
        check("nowhere before it leaves", ErrandRules.leg(e, 999).isEmpty());
        check("it leaves from its own star", ErrandRules.leg(e, 1000).equals(Optional.of(new ErrandRules.Leg(5, true, 0))));
        check("between stars it is nowhere", ErrandRules.leg(e, 1000 + ErrandRules.LEG).isEmpty() && ErrandRules.leg(e, 1000 + ErrandRules.LEG + ErrandRules.BETWEEN - 1).isEmpty());
        check("then it comes in to the other", ErrandRules.leg(e, 1000 + ErrandRules.LEG + ErrandRules.BETWEEN).equals(Optional.of(new ErrandRules.Leg(9, false, 0))));
        check("and is gone once it is in", ErrandRules.leg(e, e.lands()).isEmpty() && ErrandRules.leg(e, e.lands() - 1).isPresent());
        check("raiders find it part of the way", !ErrandRules.found(e, 1000) && ErrandRules.found(e, 1000 + ErrandRules.LEG / 2) && !ErrandRules.found(e.calm(), 1000 + ErrandRules.LEG / 2));
        int away = 0;
        for (int i = 0; i < 1000; i++) if (ErrandRules.getsAway(trip(i, 1, 2, true))) away++;
        check("about half get away by themselves: " + away, away > 400 && away < 600);
    }

    static void landing() {
        ErrandBook b = ErrandBook.EMPTY.start(trip(0, 5, 9, false)).start(trip(0, 6, 9, false));
        check("numbers are given in turn", b.out().get(0).id() == 1 && b.out().get(1).id() == 2 && b.next() == 3);
        b = b.lose(1);
        check("a load that never came leaves the post short", b.isShort(9, "moonsalt") && b.out().size() == 1);
        b = b.land(2);
        check("the next one that lands ends it", !b.isShort(9, "moonsalt") && b.out().isEmpty() && b.landed().size() == 1);
        ErrandBook empty = ErrandBook.EMPTY.start(trip(0, 5, 9, false)).start(trip(0, 6, 9, false).with(0)).lose(1).land(2);
        check("an empty ship ends nothing", empty.isShort(9, "moonsalt"));
        check("called off, it leaves nothing", ErrandBook.EMPTY.start(trip(0, 5, 9, false)).drop(1).equals(new ErrandBook(0, 2, List.of(), List.of(), List.of())));
    }

    static void loss() {
        ErrandBook b = ErrandBook.EMPTY.start(trip(0, 5, 9, false)).start(trip(0, 6, 9, false)).lose(1).filled(9, "moonsalt").lose(2);
        check("a post can't run short twice in three days", !b.isShort(9, "moonsalt"));
        b = b.pass(ErrandRules.SHORT_LASTS, Set.of()).start(trip(0, 5, 9, false));
        b = b.lose(b.out().get(0).id());
        check("after them it can", b.isShort(9, "moonsalt"));
        check("and a shortage nobody ends is over in three days", !b.pass(ErrandRules.SHORT_LASTS, Set.of()).isShort(9, "moonsalt"));
    }

    static void held() {
        ErrandBook b = ErrandBook.EMPTY.start(trip(0, 5, 9, false)).start(trip(0, 5, 8, false)).pass(20, Set.of(1L));
        check("one held up is as much later, the other isn't", b.errand(1).orElseThrow().leaves() == 1020 && b.errand(2).orElseThrow().leaves() == 1000 && b.clock() == 20);
    }

    static void prices() {
        int lots = ErrandRules.counts(ErrandRules.LOTS, SpiceRules.GLUT_STEP);
        double down = 1 - SpiceRules.glutFactor(lots);
        check("a full load takes about a fifth off: " + down, down >= 0.15 && down <= 0.25);
        check("whatever a lot takes off", ErrandRules.counts(ErrandRules.LOTS, 0.04) == 5 && ErrandRules.counts(ErrandRules.LOTS, 0.1) == 2);
        check("less aboard, less off", ErrandRules.counts(0, 0.04) == 0 && ErrandRules.counts(2, 0.04) < 5 && ErrandRules.counts(1, 0.1) == 1);
        check("a short post pays a quarter more", ErrandRules.shortPrice(400, 200) == 500);
        check("and buys what it wouldn't today, at its worth and a quarter", ErrandRules.shortPrice(0, 200) == 250);
    }

    /** A week flown at one star among eight, of three empires: the caps hold, nothing lands twice a day, and there is mostly something to see. */
    static void week() {
        String[] spices = {"a", "b", "c", "d"};
        List<ErrandRules.Stop> stops = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) stops.add(new ErrandRules.Stop(i, "e" + i % 3, i % 3 * 10, i / 3 * 10, spices[i % 4], Set.of(spices[(i + 1) % 4], spices[(i + 2) % 4], spices[(i + 3) % 4])));
        stops.add(new ErrandRules.Stop(50, "e0", 500, 500, "a", Set.of("b", "c", "d")));
        Random r = new Random(7);
        ErrandBook b = ErrandBook.EMPTY;
        Map<Integer, Long> last = new HashMap<>();
        int most = 0, seen = 0, looks = 0, landed = 0;
        boolean each = true, war = true, day = true, reach = true, own = true;
        for (long t = 0; t < 7 * 24000; t += ErrandRules.LOOK) {
            for (Errand e : b.out()) if (b.clock() >= e.lands()) {
                Long was = last.put(e.to(), b.clock());
                day &= was == null || b.clock() - was >= ErrandRules.REST;
                b = b.land(e.id());
                landed++;
            }
            Errand next = ErrandRules.next(b, stops, Set.of(4), Set.of(), 26, (x, y) -> !(x + y).contains("e2"), r).orElse(null);
            if (next != null) {
                b = b.start(next);
                war &= next.empire().equals("e" + next.to() % 3) || !next.empire().equals("e2") && next.to() % 3 != 2;
                reach &= next.to() != 50 && next.from() != 50;
                own &= stops.get(next.from()).empire().equals(next.empire()) && stops.get(next.to()).buys().contains(next.spice());
            }
            Map<String, Integer> n = new HashMap<>();
            for (Errand e : b.out()) n.merge(e.empire(), 1, Integer::sum);
            each &= n.values().stream().allMatch(x -> x <= ErrandRules.EACH);
            most = Math.max(most, b.out().size());
            looks++;
            for (Errand e : b.out()) if (ErrandRules.leg(e, b.clock()).filter(l -> l.star() == 4).isPresent()) { seen++; break; }
            b = b.pass(ErrandRules.LOOK, Set.of());
        }
        check("never more than an empire's ships", each && most <= ErrandRules.MOST);
        check("nobody trades with an enemy", war);
        check("nor out of reach", reach);
        check("each carries its own star's spice to one that buys it", own);
        check("one load a day to a star", day && landed > 10);
        check("where a pilot is there is one two looks in five, beside the star's own merchant: " + seen + " of " + looks, seen * 5 >= looks * 2);
        ErrandBook full = ErrandBook.EMPTY;
        for (int i = 0; i < ErrandRules.MOST; i++) full = full.start(new Errand(0, "x" + i, 100 + i, 200 + i, "a", 4, 0, false));
        check("a full book starts nothing", ErrandRules.next(full, stops, Set.of(4), Set.of(), 26, (x, y) -> true, r).isEmpty());
    }

    private static void jobs() {
        Errand e = new Errand(7, "a", 1, 2, "x", 4, 100, true);
        check("it can be joined until it is out", ErrandRules.joinable(e, 99) && ErrandRules.joinable(e, 100) && !ErrandRules.joinable(e, 100 + ErrandRules.LEG)
                && !ErrandRules.joinable(e, e.lands() - 1));
        check("a job names the star and the trip", ErrandRules.trip(ErrandRules.target(2, 7)).equals(java.util.Optional.of(7L)));
        check("other jobs name no trip", ErrandRules.trip("2").isEmpty() && ErrandRules.trip("a|b").isEmpty() && ErrandRules.trip("2#x").isEmpty());
        check("how long it waited is kept", e.waiting(20).later(20).calm().with(2).waited() == 20 && ErrandBook.EMPTY.start(e.waiting(20)).out().get(0).waited() == 20);
        ErrandRules.Radio all = ErrandRules.Radio.ALL, help = ErrandRules.Radio.HELP, mine = ErrandRules.Radio.MINE;
        check("the radio: anyone, those in need and allies, or only what was taken on", all.hears(false, false, false) && !help.hears(false, false, false)
                && help.hears(true, false, false) && help.hears(false, true, false) && !mine.hears(true, true, false) && mine.hears(false, false, true));
    }

    private static Errand act(Errand.Kind kind, String empire, int from, int to) {
        return Errand.of(kind, empire, from, to, kind == Errand.Kind.FLEET || kind == Errand.Kind.ENVOY ? "z" : "", 0, false);
    }

    /** Settlers, builders, war fleets, envoys and patrols. */
    private static void acts() {
        ErrandBook b = ErrandBook.EMPTY.start(act(Errand.Kind.SETTLERS, "a", 1, 2));
        check("the same thing isn't sent for twice, by the same empire", ErrandRules.under(b, Errand.Kind.SETTLERS, "a", 2) && !ErrandRules.under(b, Errand.Kind.SETTLERS, "c", 2) && !ErrandRules.under(b, Errand.Kind.BUILDERS, "a", 2));
        check("two at a time, and freighters and patrols don't count", ErrandRules.room(b.start(trip(0, 1, 3, false)).start(act(Errand.Kind.PATROL, "a", 1, 3)), "a")
                && !ErrandRules.room(b.start(act(Errand.Kind.ENVOY, "a", 1, 4)), "a") && ErrandRules.room(b.start(act(Errand.Kind.ENVOY, "a", 1, 4)), "c"));
        check("one that isn't a freighter leaves no post short, and none landed", b.lose(1).shorts().isEmpty() && b.land(1).landed().isEmpty());
        ErrandBook once = b.lose(1), twice = once.start(act(Errand.Kind.SETTLERS, "a", 1, 2)).lose(2);
        check("settlers fly alone until two were lost, wherever they were bound", once.ships(act(Errand.Kind.SETTLERS, "a", 1, 2)) == 1 && twice.ships(act(Errand.Kind.SETTLERS, "a", 1, 2)) == 3
                && twice.ships(act(Errand.Kind.SETTLERS, "a", 1, 5)) == 3 && twice.ships(act(Errand.Kind.BUILDERS, "a", 1, 2)) == 1 && twice.ships(act(Errand.Kind.SETTLERS, "c", 1, 2)) == 1);
        check("and alone again once some got there", twice.done("a", Errand.Kind.SETTLERS).losses().isEmpty() && twice.done("a", Errand.Kind.BUILDERS).equals(twice));
        ErrandBook full = ErrandBook.EMPTY;
        for (int i = 0; i < ErrandRules.MOST; i++) full = full.start(trip(0, i, 100 + i, false));
        check("a server full of freighters still has ships for what empires do", ErrandRules.full(full) && ErrandRules.room(full, "a"));
        for (int i = 0; i < ErrandRules.MOST_ACTS; i++) full = full.start(act(Errand.Kind.BUILDERS, "e" + i, i, 100 + i));
        check("up to a number", !ErrandRules.room(full, "a"));
        check("a fleet is three, a patrol two, an envoy one", b.ships(act(Errand.Kind.FLEET, "a", 1, 2)) == 3 && b.ships(act(Errand.Kind.PATROL, "a", 1, 2)) == 2 && b.ships(act(Errand.Kind.ENVOY, "a", 1, 2)) == 1);
        Random r = new Random(3);
        int met = 0, fleet = 0;
        for (int i = 0; i < 1000; i++) {
            if (ErrandRules.troubled(b, act(Errand.Kind.ENVOY, "a", 1, 2), r)) met++;
            if (ErrandRules.troubled(b, act(Errand.Kind.FLEET, "a", 1, 2), r) || ErrandRules.troubled(twice, act(Errand.Kind.SETTLERS, "a", 1, 2), r)) fleet++;
        }
        check("raiders find one in four, never those who fight or are seen in: " + met, met > 200 && met < 300 && fleet == 0);
        ErrandBook p = ErrandBook.EMPTY.start(act(Errand.Kind.PATROL, "a", 1, 2));
        check("a patrol keeps one star, then the other", ErrandRules.patrolled(p, 1) && !ErrandRules.patrolled(p, 2)
                && ErrandRules.patrolled(p.pass(ErrandRules.TRIP - 20, Set.of()), 2) && !ErrandRules.patrolled(p.pass(ErrandRules.TRIP, Set.of()), 2) && !ErrandRules.patrolled(b, 1));
        Errand s = b.out().get(0);
        check("settlers are met on their way in", !ErrandRules.met(s, 0) && !ErrandRules.met(s, ErrandRules.LEG + ErrandRules.BETWEEN) && ErrandRules.met(s, ErrandRules.TRIP - 20));
        check("and can be stopped until they land, as a fleet can and an envoy can't", ErrandRules.stoppable(s, 0) && !ErrandRules.stoppable(s, ErrandRules.TRIP)
                && ErrandRules.stoppable(act(Errand.Kind.FLEET, "a", 1, 2), 0) && !ErrandRules.stoppable(act(Errand.Kind.ENVOY, "a", 1, 2), 0));
        check("what it is out for is kept", s.waiting(20).later(20).calm().with(2).kind() == Errand.Kind.SETTLERS && act(Errand.Kind.FLEET, "a", 1, 2).later(5).other().equals("z"));
    }

    private static void captains() {
        for (long seed = 0; seed < 50; seed++) {
            Set<String> names = new java.util.HashSet<>();
            for (int i = 0; i < Captains.EACH; i++) names.add(Captains.name(seed, "primordia:vashti", i));
            if (names.size() != Captains.EACH || !Captains.name(seed, "primordia:vashti", 1).equals(Captains.name(seed, "primordia:vashti", 1))) check("three captains, three names, always the same", false);
        }
        ErrandBook b = ErrandBook.EMPTY;
        Errand mine = act(Errand.Kind.ENVOY, "a", 1, 2), same = new Errand(Captains.EACH, "a", 5, 6, "x", 4, 0, false), next = new Errand(1, "a", 5, 6, "x", 4, 0, false);
        b = b.remember("t", mine, Captains.Deed.HELPED).remember("t", mine, Captains.Deed.ROBBED);
        check("a captain remembers the last thing, on every trip they fly", b.words().size() == 1 && b.remembered("t", same).equals(Optional.of(Captains.Deed.ROBBED)));
        check("of that town, and no other captain does", b.remembered("u", same).isEmpty() && b.remembered("t", next).isEmpty());
        check("and time passing doesn't change it", b.pass(ErrandRules.SHORT_LASTS * 2, Set.of()).words().equals(b.words()));
    }

    /** Captains at their headquarters: home, out, or missing. */
    private static void harbour() {
        ErrandBook b = ErrandBook.EMPTY.start(act(Errand.Kind.ENVOY, "a", 1, 2));
        Errand e = b.out().get(0);
        check("a captain who is out isn't home, the others are", !b.home("a", 1) && b.home("a", 0) && b.home("a", 2) && b.home("b", 1));
        ErrandBook lost = b.miss(e, 2).lose(e.id());
        check("one who was lost is missing", lost.out().isEmpty() && !lost.home("a", 1) && lost.missing("a", 1).orElseThrow().star() == 2);
        ErrandBook on = lost;
        for (int i = 0; i < 6; i++) on = on.start(act(Errand.Kind.ENVOY, "a", 1, 2));
        check("and flies nothing until found", on.out().stream().noneMatch(x -> Captains.of(x) == 1) && on.out().stream().map(Errand::id).distinct().count() == 6);
        check("found, or missed for long enough, they are home", lost.found("a", 1).home("a", 1) && !lost.pass(ErrandRules.MISSED - 20, Set.of()).home("a", 1) && lost.pass(ErrandRules.MISSED, Set.of()).home("a", 1));
        ErrandBook none = lost;
        for (int i = 0; i < Captains.EACH; i++) none = none.missing(new ErrandBook.Missing("a", i, Errand.Kind.ENVOY, 1, 2, 2, 0));
        check("with all of them missing somebody flies all the same", none.missing().size() == Captains.EACH && none.start(e).out().size() == 1);
        ErrandBook back = b.land(e.id()).start(Errand.of(Errand.Kind.HOME, "a", 2, 1, "", 0, false), Captains.of(e));
        check("the same captain flies back", Captains.of(back.out().get(0)) == 1 && back.next() > back.out().get(0).id());
        check("what set out from a headquarters goes back, once", ErrandRules.returns(e, true) && !ErrandRules.returns(e, false) && !ErrandRules.returns(back.out().get(0), true));
        check("before it leaves it can be promised company", ErrandRules.joinable(e.later(50), 0) && !ErrandRules.joinable(e, ErrandRules.TRIP));
        ErrandBook many = ErrandBook.EMPTY;
        for (int i = 0; i < ErrandRules.MOST; i++) many = many.start(Errand.of(Errand.Kind.HOME, "a", 2, 1, "", 0, false));
        ErrandBook some = ErrandBook.EMPTY.start(act(Errand.Kind.FLEET, "a", 1, 2)).start(act(Errand.Kind.ENVOY, "a", 1, 2).later(500)).start(act(Errand.Kind.ENVOY, "b", 1, 2)).scatter("a", 7);
        check("with its headquarters gone an empire's ships turn for another star, or stay", some.out().size() == 2 && some.out().get(0).kind() == Errand.Kind.HOME && some.out().get(0).to() == 7
                && some.out().get(1).kind() == Errand.Kind.ENVOY && some.scatter("a", 9).equals(some) && some.gone("a").out().size() == 1);
        check("one that is nearly there flies on", ErrandBook.EMPTY.start(act(Errand.Kind.FLEET, "a", 1, 2)).pass(ErrandRules.TRIP - 20, Set.of()).scatter("a", 7).out().get(0).to() == 2);
        check("ships going home take no freighter's place", !ErrandRules.full(many));
    }

    /** What towns are paid for when it lands, and what they took. */
    private static void loads() {
        Errand e = new Errand(0, "a", 1, 2, "x", 3, 0, false);
        ErrandBook b = ErrandBook.EMPTY.load(e, "t", "p", "q", 90);
        long id = b.out().get(0).id();
        check("a route's load is known by its trip", b.loaded(id).equals(Optional.of(new ErrandBook.Load(id, "t", "p", "q", "x", 3, 90))) && b.settled(id).loads().isEmpty());
        check("landed or lost it moves no price, and is owed until settled", b.land(id).landed().isEmpty() && b.lose(id).shorts().isEmpty() && b.lose(id).loaded(id).isPresent());
        ErrandBook took = b.took("t", "a", "x", 6).took("t", "a", "x", 4).took("t", "b", "x", 1);
        check("what a town took adds up, by empire", took.taken("t", "a").size() == 1 && took.taken("t", "a").get(0).count() == 10 && took.taken("u", "a").isEmpty());
        check("part of it back leaves the rest", took.gave("t", "a", "x", 7).taken("t", "a").get(0).count() == 3 && took.gave("t", "a", "x", 10).taken("t", "a").isEmpty() && took.gave("t", "a", "x", 10).taken("t", "b").size() == 1);
        check("they look for it no longer than they say", took.pass(ErrandRules.WANTED - 20, Set.of()).taken().size() == 2 && took.pass(ErrandRules.WANTED, Set.of()).taken().isEmpty());
        check("and beaten, or paid, not at all", took.forgave("t", "a").taken().size() == 1 && took.back("t", "a", "x").taken().size() == 1);
    }

    /** The way through a system: round the sun, and where a pilot can follow. */
    private static void ways() {
        boolean ends = true, clear = true, low = true, slow = true;
        for (int i = 0; i < 24; i++) for (double near : new double[]{500, 2300}) {
            double t = i * Math.PI / 12;
            double[] a = {100 + near, 160, 50}, b = {100 + Math.cos(t) * 3900, 0, 50 + Math.sin(t) * 3900}, was = a;
            for (int k = 0; k <= 300; k++) {
                double[] at = dev.primordia.core.voyage.fight.FleetRules.way(100, 50, a, b, k / 300.0);
                clear &= Math.hypot(at[0] - 100, at[2] - 50) >= near - 1;
                low &= Math.abs(at[1]) < dev.primordia.core.galaxy.SystemLayout.HEIGHT;
                slow &= Math.hypot(at[0] - was[0], at[2] - was[2]) < 3 * ErrandRules.LEG / 300.0; // a ship on its way does 3 blocks a tick at most
                if (k == 0 || k == 300) ends &= Math.hypot(at[0] - (k == 0 ? a : b)[0], at[2] - (k == 0 ? a : b)[2]) < 0.01 && Math.abs(at[1] - (k == 0 ? a : b)[1]) < 0.01;
                was = at;
            }
        }
        check("a ship starts and ends where it should", ends);
        check("it goes round the sun", clear);
        check("a pilot can follow it all the way", low);
        check("at a speed it can keep", slow);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("  FAILED: " + what);
        }
    }
}
