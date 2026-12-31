package dev.primordia.core;

import dev.primordia.core.voyage.SpiceRules;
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
            Errand next = ErrandRules.next(b, stops, Set.of(4), 26, (x, y) -> !(x + y).contains("e2"), r).orElse(null);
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
        check("a full book starts nothing", ErrandRules.next(full, stops, Set.of(4), 26, (x, y) -> true, r).isEmpty());
    }

    private static void jobs() {
        Errand e = new Errand(7, "a", 1, 2, "x", 4, 100, true);
        check("it can be joined on its way out only", !ErrandRules.joinable(e, 99) && ErrandRules.joinable(e, 100) && !ErrandRules.joinable(e, 100 + ErrandRules.LEG)
                && !ErrandRules.joinable(e, e.lands() - 1));
        check("a job names the star and the trip", ErrandRules.trip(ErrandRules.target(2, 7)).equals(java.util.Optional.of(7L)));
        check("other jobs name no trip", ErrandRules.trip("2").isEmpty() && ErrandRules.trip("a|b").isEmpty() && ErrandRules.trip("2#x").isEmpty());
        check("how long it waited is kept", e.waiting(20).later(20).calm().with(2).waited() == 20 && ErrandBook.EMPTY.start(e.waiting(20)).out().get(0).waited() == 20);
        ErrandRules.Radio all = ErrandRules.Radio.ALL, help = ErrandRules.Radio.HELP, mine = ErrandRules.Radio.MINE;
        check("the radio: anyone, those in need and allies, or only what was taken on", all.hears(false, false, false) && !help.hears(false, false, false)
                && help.hears(true, false, false) && help.hears(false, true, false) && !mine.hears(true, true, false) && mine.hears(false, false, true));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("  FAILED: " + what);
        }
    }
}
