package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.PlanetCharacter.Place;
import dev.primordia.core.voyage.Spice;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;

/** Runs without Minecraft: dealing with a planet's cities on foot (P6-b): memories, the gate, requests, peace, force and the floors. */
public final class CityDealsTests {
    private static int passed, failed;

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    static final String A = "town:aaaaaaaa-0000-0000-0000-000000000001", B = "town:bbbbbbbb-0000-0000-0000-000000000002";
    static final BiPredicate<String, String> PEACE = (x, y) -> false, WAR = (x, y) -> true;

    /** Five cities of three nations: 0 and 1 at war, 0 and 2 trading, 1 and 2 at peace. Cities 0, 3 are nation 0; 1, 4 nation 1; 2 nation 2. */
    static Cities world() {
        List<Place> at = new ArrayList<>();
        int[] nation = {0, 1, 2, 0, 1};
        for (int i = 0; i < 5; i++) at.add(new Place(i * 320 - 600, (i % 2) * 90, i, 42, nation[i]));
        Cities all = CityRules.found("primordia:galaxy/s1/0", 7, at);
        return all.withState(0, 1, Cities.State.WAR).withState(0, 2, Cities.State.TRADE).withState(1, 2, Cities.State.PEACE);
    }

    static City liked(City c, String team, long day) {
        for (int i = 0; i < 3; i++) c = c.remember(team, PeopleMemory.REQUEST_DONE, day);
        return c;
    }

    static City friendly(City c, String team, long day) {
        c = liked(c, team, day);
        for (int i = 0; i < 2; i++) c = c.remember(team, PeopleMemory.FOUGHT_FOR, day);
        return c;
    }

    static Cities all(Cities all, java.util.function.UnaryOperator<City> f) {
        for (City c : all.cities()) all = all.city(c.index(), f);
        return all;
    }

    public static void main(String[] args) {
        kinds();
        gate();
        market();
        requests();
        sides();
        peace();
        tribute();
        floors();
        rewards();
        book();
        System.out.println("City deals tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void kinds() {
        City c = world().cities().get(0);
        for (String k : List.of(PeopleMemory.DESTROYED, PeopleMemory.FLOODED, PeopleMemory.ABDUCTED, PeopleMemory.SPICE_STOLEN, PeopleMemory.BAD_TOOL,
                PeopleMemory.FOUGHT_AGAINST, PeopleMemory.TAKEN, PeopleMemory.PANICKED, PeopleMemory.CITY_HARMED))
            check(k + " is a bad memory", c.remember(A, k, 5).mood(A) < 0);
        for (String k : List.of(PeopleMemory.GOOD_TOOL, PeopleMemory.TRADE_DONE, PeopleMemory.REQUEST_DONE, PeopleMemory.FOUGHT_FOR,
                PeopleMemory.PEACE_MADE, PeopleMemory.UPLIFTED, PeopleMemory.FROM_SKY))
            check(k + " is a good memory", c.remember(A, k, 5).mood(A) > 0);
        check("A gift is a good memory, more for more", c.remember(A, PeopleMemory.GIFT, 16, 5).mood(A) > c.remember(A, PeopleMemory.GIFT, 4, 5).mood(A)
                && c.remember(A, PeopleMemory.GIFT, 4, 5).mood(A) > 0);
        for (String k : List.of(PeopleMemory.DESTROYED, PeopleMemory.ABDUCTED, PeopleMemory.SPICE_STOLEN, PeopleMemory.FOUGHT_AGAINST))
            check(k + " brings the guns", CityRules.welcome(c.remember(A, k, 5), dev.primordia.core.civ.rival.RivalTrait.values()[0], A, 6) == CityRules.Welcome.GUNS);
        check("A flood or a bad tool frightens but brings no guns", !CityRules.harm(PeopleMemory.FLOODED) && !CityRules.harm(PeopleMemory.BAD_TOOL));
        // Once a day for kinds that count once a day.
        City twice = c.remember(A, PeopleMemory.FLOODED, 5).remember(A, PeopleMemory.FLOODED, 5);
        check("A flood counts once a day", twice.mood(A) == c.remember(A, PeopleMemory.FLOODED, 5).mood(A));
        // A bomb: a building burns, unless the floor spares it; rebuilt one a dawn.
        City burnt = CityDeals.destroyed(c, A, 5, false);
        check("A bomb burns a building", burnt.book().burnt() == 1 && burnt.mood(A) < 0);
        check("Spared by the floor, nothing burns but it is remembered", CityDeals.destroyed(c, A, 5, true).book().burnt() == 0 && CityDeals.destroyed(c, A, 5, true).mood(A) < 0);
        Cities w = world().city(0, x -> burnt);
        Cities after = CitySim.dawn(w, 7, 6, new boolean[5], false, false).cities();
        check("A dawn builds a burnt building again", after.cities().get(0).book().burnt() == 0);
        City many = c;
        for (int i = 0; i < 10; i++) many = CityDeals.destroyed(many, A, 5 + i, false);
        check("Burnt buildings are bounded", many.book().burnt() == CityDeals.MOST_BURNT);
    }

    private static void gate() {
        City c = world().cities().get(0);
        check("A stranger without a weapon is let in", CityDeals.gate(c, A, false, false) == CityDeals.Gate.OPEN);
        check("A stranger with a weapon drawn is warned", CityDeals.gate(c, A, true, false) == CityDeals.Gate.WARN);
        City disliked = c.remember(A, PeopleMemory.PANICKED, 1);
        check("Disliked: the guards warn", CityDeals.band(disliked, A) == PeopleMood.Band.DISLIKED && CityDeals.gate(disliked, A, false, false) == CityDeals.Gate.WARN);
        City hated = c;
        for (int i = 0; i < 3; i++) hated = hated.remember(A, PeopleMemory.CITY_HARMED, 1 + i);
        check("Hated: the guards attack", CityDeals.band(hated, A) == PeopleMood.Band.HATED && CityDeals.gate(hated, A, false, false) == CityDeals.Gate.ATTACK);
        City friend = friendly(c, A, 1);
        check("In an assault the gate is shut to everyone, friends too", CityDeals.gate(friend, A, false, true) == CityDeals.Gate.SHUT
                && CityDeals.gate(c, B, false, true) == CityDeals.Gate.SHUT);
        check("A friend is let in", CityDeals.gate(friend, A, false, false) == CityDeals.Gate.OPEN);
        check("One team's standing is not another's", CityDeals.gate(hated, B, false, false) == CityDeals.Gate.OPEN);
        // One portcullis for everyone: two teams at one gate.
        var open = CityDeals.Gate.OPEN; var warn = CityDeals.Gate.WARN; var attack = CityDeals.Gate.ATTACK;
        check("Nobody at the gate: it stays up", !CityDeals.drops(List.of(), List.of(), false));
        check("Only a team it turns away at the gate: it drops", CityDeals.drops(List.of(attack), List.of(), false) && CityDeals.drops(List.of(warn), List.of(), false));
        check("A hated team and a welcome one at the gate: it stays up for the welcome one", !CityDeals.drops(List.of(attack, open), List.of(), false));
        check("Someone welcome inside keeps it up, so nobody is trapped", !CityDeals.drops(List.of(attack), List.of(open), false));
        check("Someone hated inside shuts nothing", !CityDeals.drops(List.of(), List.of(attack), false) && !CityDeals.drops(List.of(open), List.of(attack), false));
        check("An assault shuts it whoever is there", CityDeals.drops(List.of(open), List.of(open), true));
    }

    private static void market() {
        Cities w = world();
        City c = w.cities().get(0);
        check("The market won't deal with a stranger", !CityDeals.trades(c, A, false));
        City l = liked(c, A, 1);
        check("Liked: the market deals", CityDeals.trades(l, A, false));
        check("The market is shut during an assault", !CityDeals.trades(l, A, true));
        Set<String> goods = new HashSet<>();
        for (City x : w.cities()) goods.add(CityDeals.good(w, x, 99).item());
        check("Each city sells a good no other city of its planet does", goods.size() == w.cities().size());
        check("The good is the same each time", CityDeals.good(w, c, 99).equals(CityDeals.good(w, c, 99)));
        City sold = l;
        for (int i = 0; i < CityDeals.LOTS; i++) sold = CityDeals.traded(sold, A, 4);
        check("Lots run out for the day", CityDeals.left(sold, A, 4) == 0 && CityDeals.left(sold, A, 5) == CityDeals.LOTS);
        check("Trade is remembered", sold.remembers(A, PeopleMemory.TRADE_DONE));
        check("Another team has its own lots", CityDeals.left(sold, B, 4) == CityDeals.LOTS);
        for (Spice s : Spice.values()) check(s + " sells at its source price and is bought back at its worth", CityDeals.spicePrice(s) <= s.base + 1 && CityDeals.spiceBuys(s) == s.base);
        // Selling spice back: Friendly, out of the same lots, and never on a day it sold the team spice.
        City f = friendly(c, A, 1);
        check("Liked doesn't buy spice; Friendly does", !CityDeals.buysSpice(l, A, 4, false) && CityDeals.buysSpice(f, A, 4, false));
        check("Nor in an assault", !CityDeals.buysSpice(f, A, 4, true));
        City boughtSpice = CityDeals.soldSpice(f, A, 4);
        check("A day it sold the team spice it buys none back", !CityDeals.buysSpice(boughtSpice, A, 4, false) && CityDeals.buysSpice(boughtSpice, A, 5, false));
        check("Selling spice to it counts against the lots", CityDeals.left(boughtSpice, A, 4) == CityDeals.LOTS - 1);
        City sells = f;
        for (int i = 0; i < CityDeals.LOTS; i++) sells = CityDeals.traded(sells, A, 6);
        check("Its lots spent, it buys no more that day", !CityDeals.buysSpice(sells, A, 6, false) && CityDeals.buysSpice(sells, A, 7, false));
        Optional<City> stole = CityDeals.stole(c, A, 3);
        check("Stealing spice is remembered", stole.isPresent() && stole.get().remembers(A, PeopleMemory.SPICE_STOLEN));
        check("Spice is stolen once a day", CityDeals.stole(stole.get(), A, 3).isEmpty() && CityDeals.stole(stole.get(), A, 4).isPresent());
    }

    private static void requests() {
        Cities w = world();
        City c = w.cities().get(0);
        Optional<CityDeals.Request> q = CityDeals.offer(w, c, A, 10, true, Set.of());
        check("A stranger is given a request", q.isPresent());
        check("The same request all day", q.equals(CityDeals.offer(w, c, A, 10, true, Set.of())));
        City disliked = c.remember(A, PeopleMemory.PANICKED, 1);
        check("Disliked: no request", CityDeals.offer(w.city(0, x -> disliked), disliked, A, 10, true, Set.of()).isEmpty());
        // Each team its own: over a month, the two teams are given different errands some days.
        boolean differ = false;
        Set<CityDeals.Ask> seen = new HashSet<>();
        for (long d = 0; d < 60; d++) {
            CityDeals.Request a = CityDeals.offer(w, c, A, d, true, Set.of()).orElseThrow(), b = CityDeals.offer(w, c, B, d, true, Set.of()).orElseThrow();
            differ |= !a.equals(b);
            seen.add(a.ask());
        }
        check("Two teams are given their own errands", differ);
        check("Every kind of request comes up (" + seen + ")", seen.size() == CityDeals.Ask.values().length);
        // Kinds only where they can be.
        for (long d = 0; d < 60; d++) {
            for (City x : w.cities()) {
                CityDeals.Request r = CityDeals.offer(w, x, A, d, false, Set.of()).orElseThrow();
                check("No pack without hunters", r.ask() != CityDeals.Ask.CLEAR);
                if (r.ask() == CityDeals.Ask.CARRY) check("Goods go to a city its nation trades with", w.state(x.nation(), w.cities().get(r.to()).nation()) == Cities.State.TRADE);
                if (r.ask() == CityDeals.Ask.SIDE) check("Side with us is against a nation at war with it", w.state(x.nation(), w.cities().get(r.to()).nation()) == Cities.State.WAR);
                if (r.ask() == CityDeals.Ask.BRING) check("Something to bring, and how many", !r.item().isEmpty() && r.count() > 0);
            }
            check("Nation 1 is never sided against while spared", CityDeals.offer(w, c, A, d, true, Set.of(1)).orElseThrow().ask() != CityDeals.Ask.SIDE);
        }
        // Taken, it stands for some days as the same kind; done, there is no other until the next day.
        long day = 0;
        while (CityDeals.offer(w, c, A, day, true, Set.of()).orElseThrow().ask() != CityDeals.Ask.BRING) day++;
        CityDeals.Request bring = CityDeals.offer(w, c, A, day, true, Set.of()).orElseThrow();
        City took = CityDeals.take(c, bring, A, day);
        Cities tw = w.city(0, x -> took);
        check("A taken request is open", CityDeals.taken(took, A, day + 1) && !CityDeals.taken(took, A, day + CityDeals.OPEN_DAYS));
        check("A taken request stands the next day", CityDeals.offer(tw, took, A, day + 1, true, Set.of()).equals(Optional.of(bring)));
        check("It stands even if the world has changed", CityDeals.offer(tw, took, A, day + 1, false, Set.of(1)).equals(Optional.of(bring)));
        check("Its days over, a new one is given", CityDeals.offer(tw, took, A, day + CityDeals.OPEN_DAYS, true, Set.of()).isPresent());
        Cities done = CityDeals.done(tw, bring, A, day);
        City d0 = done.cities().get(0);
        check("A request done is remembered", d0.remembers(A, PeopleMemory.REQUEST_DONE) && !CityDeals.taken(d0, A, day));
        check("One a day", CityDeals.offer(done, d0, A, day, true, Set.of()).isEmpty() && CityDeals.offer(done, d0, A, day + 1, true, Set.of()).isPresent());
        check("Another team may still do one", CityDeals.offer(done, d0, B, day, true, Set.of()).isPresent());
    }

    private static void sides() {
        Cities w = world();
        CityDeals.Request side = new CityDeals.Request(CityDeals.Ask.SIDE, 0, 1, "", 1);
        Cities after = CityDeals.done(w, side, A, 3);
        check("Siding with a city is fighting for its nation", after.cities().get(0).remembers(A, PeopleMemory.FOUGHT_FOR)
                && after.cities().get(3).remembers(A, PeopleMemory.FOUGHT_FOR));
        double good = after.cities().get(0).mood(A) - w.cities().get(0).mood(A) - PeopleMemory.row(PeopleMemory.REQUEST_DONE).base();
        double bad = after.cities().get(1).mood(A);
        check("Its enemy's cities remember it, half the size (" + good + ", " + bad + ")", bad < 0 && Math.abs(Math.abs(bad) - good / 2) <= 1
                && after.cities().get(4).mood(A) < 0);
        check("A nation at peace with both minds nothing", after.cities().get(2).mood(A) == 0);
        // Spared: a nation another team online, not at war with this one, is Friendly with.
        Cities fr = w.city(1, x -> friendly(x, B, 1));
        check("Spared while B is on and Friendly with nation 1", CityDeals.spared(fr, A, Set.of(A, B), PEACE).contains(1));
        check("Not spared while B is off", !CityDeals.spared(fr, A, Set.of(A), PEACE).contains(1));
        check("Not spared from a team at war with it", !CityDeals.spared(fr, A, Set.of(A, B), WAR).contains(1));
    }

    private static void peace() {
        Cities w = world();
        check("A stranger can't carry terms", !CityDeals.canCarry(w, A, 0, 1));
        Cities f = w;
        for (City c : w.cities()) if (c.nation() == 0 || c.nation() == 1) f = f.city(c.index(), x -> friendly(x, A, 1));
        Cities half = w.city(0, x -> friendly(x, A, 1)).city(1, x -> friendly(x, A, 1));
        check("Friendly with every city of both sides is needed", !CityDeals.canCarry(half, A, 0, 1) && CityDeals.canCarry(f, A, 0, 1));
        check("No terms between nations not at war", !CityDeals.canCarry(f, A, 0, 2));
        Cities t = CityDeals.startTerms(f, A, 0, 1);
        check("Terms are due at the other hall first", CityDeals.carrying(t, A, 1).equals(Optional.of(0)) && CityDeals.carrying(t, A, 0).isEmpty());
        CityDeals.Trip one = CityDeals.trip(t, A, 0, 5);
        check("Then back", !one.peace() && CityDeals.carrying(one.cities(), A, 0).equals(Optional.of(0)));
        CityDeals.Trip two = CityDeals.trip(one.cities(), A, 0, 5);
        check("Then there again", !two.peace() && CityDeals.carrying(two.cities(), A, 1).equals(Optional.of(0)));
        CityDeals.Trip three = CityDeals.trip(two.cities(), A, 0, 5);
        check("Three trips make peace", three.peace() && three.cities().state(0, 1) == Cities.State.PEACE);
        check("Both sides remember the peace", three.cities().cities().get(1).remembers(A, PeopleMemory.PEACE_MADE)
                && three.cities().cities().get(3).remembers(A, PeopleMemory.PEACE_MADE));
        check("The terms are done with", CityDeals.carrying(three.cities(), A, 1).isEmpty() && CityDeals.carrying(three.cities(), A, 0).isEmpty());
        Cities over = t.withState(0, 1, Cities.State.PEACE);
        CityDeals.Trip dropped = CityDeals.trip(over, A, 0, 5);
        check("Terms of a war that is over are dropped", dropped.dropped() && CityDeals.carrying(dropped.cities(), A, 1).isEmpty());
    }

    private static void tribute() {
        Cities w = world();
        Cities taken = w.city(2, x -> CityDeals.conquered(x, A, 5));
        check("A city taken pays tribute and is not the team's", taken.cities().get(2).book().tribute().get(A).left() == CityDeals.TRIBUTE_DAWNS
                && taken.cities().get(2).nation() == w.cities().get(2).nation());
        CityDeals.Paid off = CityDeals.tribute(taken, Set.of(), 6);
        check("Nothing is paid while the team is off, and nothing is lost", off.pay().isEmpty() && off.cities().equals(taken));
        CityDeals.Paid on = CityDeals.tribute(taken, Set.of(A), 6);
        check("A day a member is on pays the fund", on.pay().getOrDefault(A, 0) == CityDeals.tribute(taken.cities().get(2)));
        check("Once a day", CityDeals.tribute(on.cities(), Set.of(A), 6).pay().isEmpty());
        Cities now = on.cities();
        int days = 1;
        for (long d = 7; d < 40 && !now.cities().get(2).book().tribute().isEmpty(); d++) {
            now = CityDeals.tribute(now, Set.of(A), d).cities();
            days++;
        }
        check("Ten days of tribute (" + days + ")", days == CityDeals.TRIBUTE_DAWNS);
        check("Then it is free and remembers it was taken", now.cities().get(2).book().tribute().isEmpty() && now.cities().get(2).remembers(A, PeopleMemory.TAKEN));
        check("A city paying tribute can't be assaulted again", CityDeals.assaultRefusal(built(taken.cities().get(2)), B, PEACE).equals(Optional.of(CityDeals.NoAssault.PAYING)));
    }

    static City built(City c) {
        return c.builtTo(64, City.DONE);
    }

    private static void floors() {
        City c = built(world().cities().get(0));
        check("An unbuilt city can't be assaulted", CityDeals.assaultRefusal(world().cities().get(0), A, PEACE).equals(Optional.of(CityDeals.NoAssault.BUILDING)));
        check("A city nobody counts a friend may be assaulted", CityDeals.assaultRefusal(c, A, PEACE).isEmpty());
        City liked = liked(c, B, 1);
        check("Liked by B: A can't assault it", CityDeals.assaultRefusal(liked, A, PEACE).equals(Optional.of(CityDeals.NoAssault.FLOOR)));
        check("Unless A and B are at war", CityDeals.assaultRefusal(liked, A, WAR).isEmpty());
        check("B's own standing doesn't shield it from B", !CityDeals.shielded(liked, B, PEACE));
        check("Neutral with B shields nothing", !CityDeals.shielded(c.remember(B, PeopleMemory.FROM_SKY, 1), A, PEACE));
        check("The walls hold at their last quarter", CityDeals.HOLDS_AT == 0.75);
        City assaulted = CityDeals.assaulted(c, A, 3);
        check("An assault is remembered", assaulted.mood(A) < 0 && assaulted.remembers(A, PeopleMemory.FOUGHT_AGAINST));
    }

    private static void rewards() {
        City c = world().cities().get(0);
        check("A stranger is owed nothing", CityDeals.owed(c, A).isEmpty());
        City l = liked(c, A, 1);
        check("Liked is owed once", CityDeals.owed(l, A).equals(List.of(PeopleMood.Band.LIKED)) && CityDeals.owed(CityDeals.rewardedTo(l, A), A).isEmpty());
        City f = friendly(CityDeals.rewardedTo(l, A), A, 2);
        check("Then Friendly", CityDeals.owed(f, A).equals(List.of(PeopleMood.Band.FRIENDLY)));
        City fresh = friendly(c, A, 1);
        check("Both at once when it jumps", CityDeals.owed(fresh, A).equals(List.of(PeopleMood.Band.LIKED, PeopleMood.Band.FRIENDLY)));
        check("A citizen joins at Friendly, once", CityDeals.mayJoin(fresh, A) && !CityDeals.mayJoin(fresh.deal(A, CityBook.Deal::withCrew), A) && !CityDeals.mayJoin(l, A));
        Cities w = world();
        check("Not all Friendly", !CityDeals.allFriendly(w.city(0, x -> friendly(x, A, 1)), A));
        check("All Friendly", CityDeals.allFriendly(all(w, x -> friendly(x, A, 1)), A));
    }

    private static void book() {
        City c = world().cities().get(0);
        check("A city nobody dealt with has an empty book", c.book().equals(CityBook.EMPTY));
        String me = "player:cccccccc-0000-0000-0000-000000000003";
        City dealt = CityDeals.traded(CityDeals.conquered(c, me, 2), me, 2);
        PlanetPeople p = new PlanetPeople("primordia:galaxy/s1/0", 7, 1, List.of(), List.of(), List.of(), Uplift.NONE, Optional.of(world().city(0, x -> dealt)));
        PlanetPeople moved = PeopleMood.rekey(p, me, A);
        City m = moved.cities().orElseThrow().cities().get(0);
        check("A player who joins a town brings their dealings along", m.book().deals().containsKey(A) && !m.book().deals().containsKey(me)
                && m.book().tribute().containsKey(A) && m.book().deal(A).sold() == 1);
        check("The book's deal for nobody is none", c.book().deal(B).equals(CityBook.Deal.NONE));
        CityBook b = c.book().deal(A, d -> d.withSold(3, 1)).deal(A, d -> CityBook.Deal.NONE);
        check("A deal back at none is gone", b.deals().isEmpty());
        check("Maps are as given", Map.copyOf(c.book().tribute()).isEmpty());
    }
}
