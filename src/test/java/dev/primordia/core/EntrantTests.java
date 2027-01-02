package dev.primordia.core;

import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.contest.GuestRules;
import dev.primordia.core.contest.GuestRules.Candidate;
import dev.primordia.core.contest.GuestRules.Guest;
import dev.primordia.core.contest.RaceRules.Medium;
import dev.primordia.core.contest.StandIns;
import dev.primordia.core.contest.StandIns.Suits;
import dev.primordia.core.people.Contest;
import dev.primordia.core.weapon.WeaponBook;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/** Who else is in a championship (docs/championships.md, "A hero in your place" and "Guests"). Run by {@link ContestTests}. */
final class EntrantTests {
    private EntrantTests() {}

    private static void check(boolean ok, String what) { ContestTests.check(ok, what); }

    static void run() {
        standIns();
        fits();
        chosen();
        places();
        classes();
        reached();
    }

    private static UUID id(int n) { return new UUID(7, n); }

    private static Build build(double ground, double air, double water) { return new Build(20, 4, 6, 1.5, ground, air, water, 50); }

    private static StandIns.Hero hero(int n, int skill, double ground, double air) { return new StandIns.Hero(id(n), skill, build(ground, air, .1)); }

    private static List<UUID> ids(List<StandIns.Hero> of) { return of.stream().map(StandIns.Hero::id).toList(); }

    private static void standIns() {
        List<StandIns.Hero> by = List.of(hero(1, 10, .30, 0), hero(2, 200, .20, 0), hero(3, 100, .25, 0), hero(4, 0, .22, .5));
        check(ids(StandIns.offered(by, Contest.FIGHT, Medium.GROUND)).equals(List.of(id(2), id(3), id(1))), "the three best fighters can be sent to a fight");
        check(ids(StandIns.offered(by, Contest.AIR_COURSE, Medium.AIR)).equals(List.of(id(4), id(1), id(3))), "and the three fastest to a race, whoever flies before whoever can't");
        check(ids(StandIns.offered(by, Contest.SEA_RACE, Medium.GROUND)).equals(List.of(id(1), id(3), id(4))), "by the way it is run in");
        check(StandIns.offered(List.of(), Contest.FIGHT, Medium.GROUND).isEmpty(), "nobody without heroes");
        check(ids(StandIns.beside(by, Optional.empty())).equals(List.of(id(2), id(3), id(1))), "three take soldiers' places");
        check(ids(StandIns.beside(by, Optional.of(id(2)))).equals(List.of(id(3), id(1))), "two beside one who stands in, who is never there twice");
        check(ids(StandIns.beside(by, Optional.of(id(4)))).equals(List.of(id(2), id(3))), "three in all, whoever stands in");
    }

    private static void fits() {
        Build flies = build(.3, .5, .2), runs = build(.3, 0, .1);
        check(StandIns.fit(Contest.FIGHT, Medium.GROUND, flies).equals(new StandIns.Fit(Suits.FIGHTS, List.of(20.0, 4.0))) && StandIns.fit(Contest.LONG_BOUT, Medium.AIR, flies).what() == Suits.FIGHTS, "health and attack for a fight");
        check(StandIns.fit(Contest.STAND, Medium.GROUND, flies).equals(new StandIns.Fit(Suits.STANDS, List.of(1.5, 6.0))), "size and defence for the stand");
        check(StandIns.fit(Contest.AIR_COURSE, Medium.AIR, flies).equals(new StandIns.Fit(Suits.FLIES, List.of(10.0))), "how fast it flies");
        check(StandIns.fit(Contest.AIR_COURSE, Medium.AIR, runs).equals(new StandIns.Fit(Suits.UNDER, List.of(6.0))), "or that it can't");
        check(StandIns.fit(Contest.AIR_COURSE, Medium.WATER, flies).equals(new StandIns.Fit(Suits.SWIMS, List.of(4.0))) && StandIns.fit(Contest.SEA_RACE, Medium.GROUND, runs).what() == Suits.RUNS, "in what the race is run in there");
        for (Suits s : Suits.values()) check(ContestTests.lang().contains("\"primordia.msg.contest.fit." + s.id() + "\""), "there are words for " + s);
    }

    private static void chosen() {
        List<Candidate> all = List.of(new Candidate(id(1), true, 900), new Candidate(id(2), true, 100), new Candidate(id(3), false, 10), new Candidate(id(4), true, 400), new Candidate(id(2), true, 50), new Candidate(id(5), true, 5));
        check(GuestRules.choose(all, id(5), 3).equals(List.of(id(2), id(4))), "the nearest towns that have met the city, nobody twice, and never the one who enters");
        check(GuestRules.choose(all.subList(2, 3), id(5), 3).isEmpty(), "nobody whose town hasn't met it");
        check(GuestRules.choose(List.of(new Candidate(id(5), true, 5)), id(5), 3).isEmpty(), "the one who enters is never their own guest");
        List<Candidate> town = IntStream.range(0, 6).mapToObj(i -> new Candidate(id(i), true, 70)).toList();
        Set<List<UUID>> seen = new HashSet<>();
        for (long seed = 0; seed < 60; seed++) {
            List<UUID> now = GuestRules.choose(town, id(0), seed), turned = GuestRules.choose(new ArrayList<>(town).reversed(), id(0), seed);
            check(now.size() == GuestRules.MOST && !now.contains(id(0)) && now.equals(turned), "two at most, the same for a seed whatever order they come in: " + now + " " + turned);
            seen.add(now);
        }
        check(seen.size() > 5, "by lot among those of one town: " + seen.size());
        check(GuestRules.draw(List.of("a"), 1).equals(List.of("a")) && GuestRules.draw(List.of(), 1).isEmpty() && new HashSet<>(GuestRules.draw(List.of("a", "b", "c", "d"), 1)).size() == 2, "two different designs of the shelf at most");
    }

    private static Championship open(int lords, long seed, Contest how) {
        var who = new ContestRules.Guest("Redcrag", new UUID(1, 1), "Kerrak");
        return ColosseumRules.open(new UUID(8, 8), 40, java.util.Collections.nCopies(lords, who), IntStream.range(0, lords).mapToObj(i -> "Lord " + i).toList(), List.of(who), Set.of(), WeaponBook.EMPTY.known(), seed, how).in(BodyClass.LIGHT);
    }

    private static Guest guest(int n) { return new Guest(id(n), true, id(n), "Guest " + n, "Home", PeopleTests.people(7, 0, 3, dev.primordia.core.wild.WildPool.THIRD)); }

    private static void places() {
        List<Fighter> heroes = IntStream.range(0, 3).mapToObj(i -> new Fighter("Hero " + i, "Home", id(50 + i), 3)).toList();
        for (int lords = 0; lords <= ColosseumRules.MOST_LORDS; lords++) {
            Championship was = open(lords, 5, Contest.FIGHT), c = was.inviting(List.of(guest(1), guest(2)));
            check(c.rivals().equals(was.rivals()), "asked, they have no place yet");
            Championship in = c.received().with(heroes);
            check(in.whole() && in.guests().equals(c.guests()) && in.held().equals(was.held()) && in.in(BodyClass.HEAVY).guests().size() == 2, "sixteen all the same");
            for (int i = 0; i < 2; i++) check(in.at(GuestRules.place(i)).equals(new Fighter("Guest " + (i + 1), "Home", id(i + 1), GuestRules.GRADE)), "a guest has its place: " + in.at(GuestRules.place(i)));
            check(in.rivals().subList(0, lords).equals(was.rivals().subList(0, lords)), "never a lord's");
            check(new HashSet<>(in.rivals()).containsAll(heroes), "nor a hero's");
            check(in.rivals().stream().filter(f -> was.rivals().contains(f)).count() == 15 - 5, "only soldiers' places, one each");
            check(was.received().equals(was), "and with nobody asked nothing changes");
        }
    }

    /** One who is heavier than the class pays for it in the matches nobody watches too. */
    private static void classes() {
        int plain = 0, heavy = 0, n = 800, number = GuestRules.place(0);
        for (long seed = 0; seed < n; seed++) for (boolean race : new boolean[] {false, true}) {
            Championship c = open(0, seed, race ? Contest.SEA_RACE : Contest.FIGHT);
            for (var m : c.round(0, Championship.everybody())) if (m.side(number) >= 0) {
                if (c.settle(0, m, new Championship.Field(Medium.GROUND, f -> Build.PLAIN)).contains(number)) plain++;
                if (c.settle(0, m, new Championship.Field(Medium.GROUND, f -> Build.PLAIN, f -> f == number ? 2 : 0)).contains(number)) heavy++;
            }
        }
        check(heavy < plain * .9, "two classes above, they go on less often: " + heavy + " and " + plain);
    }

    private static void reached() {
        int number = GuestRules.place(1), won = 0;
        int[] ended = new int[Championship.ROUNDS + 2];
        for (long seed = 0; seed < 300; seed++) {
            Championship c = open(1, seed, Contest.FIGHT).inviting(List.of(guest(1), guest(2))).received();
            int to = c.reached(0, Championship.everybody(), Championship.Field.PLAIN, number);
            ended[to]++;
            boolean champion = c.champion(0, Championship.everybody()).equals(c.at(number));
            check(champion == (to == Championship.ROUNDS + 1), "the champion is who won the last round: " + to);
            if (champion) won++;
        }
        check(ended[0] == 0 && ended[1] > ended[2] && ended[2] > ended[3] && ended[4] > 0 && won > 0, "most are out early: " + java.util.Arrays.toString(ended));
        Championship c = open(1, 1, Contest.FIGHT);
        check(c.reached(2, List.of(1, 2, 3, 4), Championship.Field.PLAIN, number) == 0, "one who was out before isn't counted again");
        check(c.reached(4, List.of(number), Championship.Field.PLAIN, number) == Championship.ROUNDS + 1, "and the last one left has won");
        check(GuestRules.influence(1) == 0 && GuestRules.influence(3) == 0 && GuestRules.influence(4) == 2 && GuestRules.influence(5) == 5, "Influence for the last round and for winning");
    }
}
