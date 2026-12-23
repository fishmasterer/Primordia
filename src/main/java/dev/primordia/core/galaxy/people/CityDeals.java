package dev.primordia.core.galaxy.people;

import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.BiPredicate;

/**
 * A team's dealings with a planet's cities on foot (docs/planet-peoples.md, "Dealing with a city"): the gate, the
 * market, the chief's requests, terms of peace, tribute, rewards, and the floors between teams. Spore's pilot never goes
 * in; all of this is ours, beside Spore's memories of harm. Pure: the game asks it and keeps the answer in the record.
 */
public final class CityDeals {
    private CityDeals() {}

    // ---- the gate ---------------------------------------------------------------------------------------------

    /** What a city's gate does for a visitor. */
    public enum Gate { OPEN, WARN, ATTACK, SHUT }

    /**
     * The gate for one of a team: shut to everyone while the city is assaulted; the guards attack at Hated and warn at
     * Disliked; from Neutral it opens to anyone who comes without a weapon drawn, and the guards warn one who does.
     */
    public static Gate gate(City c, String team, boolean armed, boolean assault) {
        if (assault) return Gate.SHUT;
        PeopleMood.Band b = band(c, team);
        if (b == PeopleMood.Band.HATED) return Gate.ATTACK;
        if (b == PeopleMood.Band.DISLIKED || armed) return Gate.WARN;
        return Gate.OPEN;
    }

    /**
     * Whether a gate's portcullis drops: always in an assault; else only when someone it turns away is at it and nobody
     * it would let in is at it or inside the wall. Nobody inside shuts a gate: the guards deal with them, and one may flee.
     *
     * @param outside how the gate takes each player at it, outside the wall
     * @param inside  how it would take each player inside the wall
     */
    public static boolean drops(java.util.Collection<Gate> outside, java.util.Collection<Gate> inside, boolean assault) {
        if (assault) return true;
        if (outside.contains(Gate.OPEN) || inside.contains(Gate.OPEN)) return false;
        return !outside.isEmpty();
    }

    public static PeopleMood.Band band(City c, String team) {
        return PeopleMood.Band.of(c.mood(team));
    }

    // ---- the market -------------------------------------------------------------------------------------------

    /** Lots the market sells a team a day, and how many of a good make a lot. */
    public static final int LOTS = 4, LOT = 8;
    /** Goods a city may sell, one to each city of a planet, with a lot's price in credits. */
    public static final List<Good> GOODS = List.of(
            new Good("minecraft:glass", 200), new Good("minecraft:iron_ingot", 300), new Good("minecraft:copper_ingot", 200),
            new Good("minecraft:leather", 200), new Good("minecraft:paper", 150), new Good("minecraft:bricks", 150),
            new Good("minecraft:honeycomb", 250), new Good("minecraft:candle", 200), new Good("minecraft:lantern", 300),
            new Good("minecraft:dried_kelp", 100), new Good("minecraft:string", 150), new Good("minecraft:amethyst_shard", 300));

    public record Good(String item, int price) {}

    /** Whether a city's market deals with a team: from Liked, and not while it is assaulted. */
    public static boolean trades(City c, String team, boolean assault) {
        return !assault && band(c, team).atLeast(PeopleMood.Band.LIKED);
    }

    /** The good this city sells and no other city of its planet does: each city a different one, dealt by the planet's seed. */
    public static Good good(Cities all, City c, long seed) {
        List<Good> deck = new ArrayList<>(GOODS);
        Collections.shuffle(deck, new Random(new SplittableRandom(seed ^ 0x474F4F44L).nextLong()));
        return deck.get(Math.floorMod(c.index(), deck.size()));
    }

    /** What a lot of the planet's own spice costs at its source: what a Trade Post asks for its own spice, undrifted. */
    public static int spicePrice(Spice s) {
        return Math.max(1, (int) Math.round(s.base * SpiceRules.NATIVE)) + SpiceRules.MARKUP;
    }

    /** What a Friendly city pays for a lot of its planet's spice from a team's colony: its whole worth. */
    public static int spiceBuys(Spice s) {
        return s.base;
    }

    /** A lot of the planet's spice sold to a team: a trade, and the market buys none back from it that day. */
    public static City soldSpice(City c, String team, long day) {
        return traded(c, team, day).deal(team, d -> d.withSpice(day));
    }

    /**
     * Whether a city buys a lot of the planet's spice from a team now: Friendly, out of the same lots a day, and never on a
     * day it sold that team spice, so buying and selling back is no loop.
     */
    public static boolean buysSpice(City c, String team, long day, boolean assault) {
        return !assault && band(c, team).atLeast(PeopleMood.Band.FRIENDLY) && left(c, team, day) > 0 && c.book().deal(team).spiceDay() != day;
    }

    /** Lots left for a team today. */
    public static int left(City c, String team, long day) {
        return Math.max(0, LOTS - c.book().deal(team).soldOn(day));
    }

    /** A lot sold to the team, or bought from it: counted, and remembered as trade done. */
    public static City traded(City c, String team, long day) {
        int sold = c.book().deal(team).soldOn(day);
        return c.deal(team, d -> d.withSold(day, sold + 1)).remember(team, PeopleMemory.TRADE_DONE, day);
    }

    /** Spice is taken from a vent a city works by a team that doesn't trade for it: once a day, and remembered. */
    public static Optional<City> stole(City c, String team, long day) {
        if (c.book().deal(team).stoleDay() == day) return Optional.empty();
        return Optional.of(c.deal(team, d -> d.withStole(day)).remember(team, PeopleMemory.SPICE_STOLEN, day));
    }

    // ---- requests ---------------------------------------------------------------------------------------------

    /** The kinds of request a chief gives. */
    public enum Ask {
        /** Carry its goods to a city of a nation it trades with. */
        CARRY,
        /** Bring something this planet lacks. */
        BRING,
        /** Clear a hunter pack from its fields. */
        CLEAR,
        /** Side with us: ride with the next war party, or break a siege. */
        SIDE
    }

    /**
     * One request.
     *
     * @param to    the city goods are carried to ({@link Ask#CARRY}), or the enemy city of the war ({@link Ask#SIDE}); else -1
     * @param item  what to bring ({@link Ask#BRING}), else ""
     * @param count how many to bring, or hunters in a pack
     */
    public record Request(Ask ask, int city, int to, String item, int count) {}

    /** Things a planet's cities lack, and how many a chief asks for. */
    public static final List<Lack> LACKS = List.of(new Lack("minecraft:iron_ingot", 8), new Lack("minecraft:copper_ingot", 16),
            new Lack("minecraft:coal", 16), new Lack("minecraft:redstone", 8), new Lack("minecraft:leather", 8), new Lack("minecraft:glass", 16));

    public record Lack(String item, int count) {}
    /** Hunters in a pack a chief asks to be rid of. */
    public static final int PACK = 3;
    /** Dawns a taken request stays open. */
    public static final int OPEN_DAYS = 3;

    /**
     * The request a city's chief has for a team today, if any: from Neutral, one a day, seeded by city, team and day so two
     * teams never race for one errand. "Side with us" is never offered against a nation in {@code spared}: one another
     * team online, not at war with this one, is Friendly with.
     *
     * @param hunters whether the planet has hunters to make a pack of
     */
    public static Optional<Request> offer(Cities all, City c, String team, long day, boolean hunters, Set<Integer> spared) {
        if (!band(c, team).atLeast(PeopleMood.Band.NEUTRAL) || c.book().deal(team).done() == day) return Optional.empty();
        CityBook.Deal d = c.book().deal(team);
        if (d.taken() >= 0 && day - d.taken() < OPEN_DAYS) {
            // The one it took stands, whatever has changed since: the same kind, made again from the day it was taken.
            Ask kind = Ask.values()[Math.floorMod(d.ask(), Ask.values().length)];
            return choose(all, c, team, d.taken(), true, Set.of()).filter(q -> q.ask() == kind)
                    .or(() -> ofKind(all, c, team, d.taken(), kind));
        }
        return choose(all, c, team, day, hunters, spared);
    }

    /** The request of one kind a city would give a team on a day, if it can give that kind at all. */
    static Optional<Request> ofKind(Cities all, City c, String team, long day, Ask kind) {
        return candidates(all, c, team, day, true, Set.of()).stream().filter(q -> q.ask() == kind).findFirst();
    }

    /** The request a team was given on {@code day}, whatever came of it. */
    static Optional<Request> choose(Cities all, City c, String team, long day, boolean hunters, Set<Integer> spared) {
        List<Request> can = candidates(all, c, team, day, hunters, spared);
        return Optional.of(can.get(random(c, team, day).nextInt(can.size())));
    }

    private static SplittableRandom random(City c, String team, long day) {
        return new SplittableRandom(c.index() * 0x9E3779B97F4A7C15L ^ team.hashCode() * 0xC2B2AE3D27D4EB4FL ^ day * 0x632BE59BD9B4E019L);
    }

    /** Every request a city could give a team on a day; never empty, since something is always lacking. */
    static List<Request> candidates(Cities all, City c, String team, long day, boolean hunters, Set<Integer> spared) {
        List<Request> can = new ArrayList<>();
        SplittableRandom r = random(c, team, day ^ 0x4C41434BL);
        Lack lack = LACKS.get(r.nextInt(LACKS.size()));
        all.nearest(c, o -> o.nation() != c.nation() && all.state(o.nation(), c.nation()) == Cities.State.TRADE)
                .ifPresent(o -> can.add(new Request(Ask.CARRY, c.index(), o.index(), "", 1)));
        can.add(new Request(Ask.BRING, c.index(), -1, lack.item(), lack.count()));
        if (hunters) can.add(new Request(Ask.CLEAR, c.index(), -1, "", PACK));
        all.nearest(c, o -> all.state(o.nation(), c.nation()) == Cities.State.WAR && !spared.contains(o.nation()))
                .ifPresent(o -> can.add(new Request(Ask.SIDE, c.index(), o.index(), "", 1)));
        return can;
    }

    public static City take(City c, Request q, String team, long day) {
        return c.deal(team, d -> d.withTaken(day, q.ask().ordinal()));
    }

    /** Whether a team has taken a request of this city that is still open. */
    public static boolean taken(City c, String team, long day) {
        long t = c.book().deal(team).taken();
        return t >= 0 && day - t < OPEN_DAYS;
    }

    /**
     * A request done. Its city remembers; one of siding with it is fighting for its nation, and every city of the enemy
     * nation takes it as a side taken, half the size.
     */
    public static Cities done(Cities all, Request q, String team, long day) {
        City c = all.cities().get(q.city());
        all = all.city(c.index(), x -> x.deal(team, d -> d.withDone(day)).remember(team, PeopleMemory.REQUEST_DONE, day));
        if (q.ask() == Ask.SIDE) all = sided(all, c.index(), team, day);
        return all;
    }

    /** The team fought for a city's nation: it and its nation's cities remember, and the nations it is at war with half as badly. */
    public static Cities sided(Cities all, int city, String team, long day) {
        int nation = all.cities().get(city).nation();
        for (City o : all.cities()) {
            if (o.nation() == nation) {
                double before = o.mood(team);
                City after = o.remember(team, PeopleMemory.FOUGHT_FOR, day);
                all = all.city(o.index(), x -> after);
                if (o.index() != city) continue;
                double good = after.mood(team) - before;
                if (good <= 0) continue;
                for (City e : all.cities())
                    if (all.state(e.nation(), nation) == Cities.State.WAR)
                        all = all.city(e.index(), x -> x.remember(team, PeopleMemory.TOOK_SIDES, good / 2, day));
            }
        }
        return all;
    }

    /**
     * The nations "side with us" spares for a team: those another team now online, not at war with this one, is
     * Friendly with in any city.
     */
    public static Set<Integer> spared(Cities all, String team, Set<String> online, BiPredicate<String, String> atWar) {
        Set<Integer> out = new HashSet<>();
        for (City c : all.cities())
            for (String other : c.memories().keySet())
                if (!other.equals(team) && online.contains(other) && !atWar.test(team, other) && band(c, other).atLeast(PeopleMood.Band.FRIENDLY))
                    out.add(c.nation());
        return out;
    }

    // ---- peace ------------------------------------------------------------------------------------------------

    /** Trips between the two halls that make peace. */
    public static final int TRIPS = 3;

    /** Whether a team may carry terms between the halls of two cities: their nations at war, and the team Friendly with every city of both. */
    public static boolean canCarry(Cities all, String team, int a, int b) {
        int na = all.cities().get(a).nation(), nb = all.cities().get(b).nation();
        if (na == nb || all.state(na, nb) != Cities.State.WAR) return false;
        for (City c : all.cities())
            if ((c.nation() == na || c.nation() == nb) && !band(c, team).atLeast(PeopleMood.Band.FRIENDLY)) return false;
        return true;
    }

    /** A team takes terms from city {@code a}'s hall to {@code b}'s. */
    public static Cities startTerms(Cities all, String team, int a, int b) {
        return all.city(a, x -> x.deal(team, d -> d.withTerms(b, 0)));
    }

    /** The city whose terms a team carries that are due at {@code at}'s hall next, if any: to the other side, back, and there again. */
    public static Optional<Integer> carrying(Cities all, String team, int at) {
        for (City c : all.cities()) {
            CityBook.Deal d = c.book().deal(team);
            if (d.terms() < 0) continue;
            int due = d.trips() % 2 == 0 ? d.terms() : c.index();
            if (due == at) return Optional.of(c.index());
        }
        return Optional.empty();
    }

    /** What a trip came to. */
    public record Trip(Cities cities, boolean peace, boolean dropped) {}

    /**
     * Terms carried into the hall they were due at. The third trip makes peace between the two nations, and every city of
     * both remembers. Terms the team no longer may carry (the war over, or a city cooled) are dropped.
     */
    public static Trip trip(Cities all, String team, int from, long day) {
        CityBook.Deal d = all.cities().get(from).book().deal(team);
        int other = d.terms();
        if (other < 0) return new Trip(all, false, false);
        if (!canCarry(all, team, from, other)) return new Trip(all.city(from, x -> x.deal(team, e -> e.withTerms(-1, 0))), false, true);
        int trips = d.trips() + 1;
        if (trips < TRIPS) return new Trip(all.city(from, x -> x.deal(team, e -> e.withTerms(other, trips))), false, false);
        int na = all.cities().get(from).nation(), nb = all.cities().get(other).nation();
        all = all.city(from, x -> x.deal(team, e -> e.withTerms(-1, 0))).withState(na, nb, Cities.State.PEACE);
        for (City c : all.cities())
            if (c.nation() == na || c.nation() == nb) all = all.city(c.index(), x -> x.remember(team, PeopleMemory.PEACE_MADE, day));
        return new Trip(all, true, false);
    }

    // ---- force ------------------------------------------------------------------------------------------------

    /** Dawns a city taken by a team pays it tribute. */
    public static final int TRIBUTE_DAWNS = 10;

    /** What a dawn of tribute pays, in credits, from a city's wealth. */
    public static int tribute(City c) {
        return 250 + 10 * c.wealth();
    }

    /**
     * The floor between teams: a city at Liked or better with any other team not at war with this one can't be taken,
     * flooded or have its hall destroyed by this team. The walls hold at their last quarter.
     */
    public static boolean shielded(City c, String team, BiPredicate<String, String> atWar) {
        for (String other : c.memories().keySet())
            if (!other.equals(team) && band(c, other).atLeast(PeopleMood.Band.LIKED) && !atWar.test(team, other)) return true;
        return false;
    }

    /** How far an assault's square meter may go on a city the floor shields: the walls hold at their last quarter. */
    public static final double HOLDS_AT = 0.75;

    /** Why a team may not assault a city now, if it may not. */
    public enum NoAssault { FLOOR, PAYING, BUILDING }

    public static Optional<NoAssault> assaultRefusal(City c, String team, BiPredicate<String, String> atWar) {
        if (!c.built()) return Optional.of(NoAssault.BUILDING);
        if (!c.book().tribute().isEmpty()) return Optional.of(NoAssault.PAYING);
        if (shielded(c, team, atWar)) return Optional.of(NoAssault.FLOOR);
        return Optional.empty();
    }

    /** An assault begins: the city remembers it as fought against. */
    public static City assaulted(City c, String team, long day) {
        return c.remember(team, PeopleMemory.FOUGHT_AGAINST, day);
    }

    /** A team took the city: it pays tribute for {@link #TRIBUTE_DAWNS} dawns. It is never the team's. */
    public static City conquered(City c, String team, long day) {
        return c.withBook(c.book().withTribute(team, new CityBook.Tribute(TRIBUTE_DAWNS, day)));
    }

    /** An empire's city taken by a town: it is the town's for good, and pays it every dawn. */
    public static City keeps(City c, String team, long day) {
        return c.withBook(c.book().withTribute(team, new CityBook.Tribute(CityBook.FOREVER, day)));
    }

    /** An empire's city destroyed: its rows are laid again as a ruin, and nobody is left in it. */
    public static City ruined(City c) {
        City out = c.with(0, 0, 0, 0).withBook(c.book().ruined());
        return out.started() ? out.builtTo(out.y(), 0) : out;
    }

    /** A dawn's tribute: what each team is paid, and the cities after. */
    public record Paid(Cities cities, Map<String, Integer> pay) {}

    /**
     * A day of tribute: each team owed it with a member online is paid once, and a city whose last dawn is paid is free
     * again and remembers it was taken. A team with nobody on is owed it still.
     */
    public static Paid tribute(Cities all, Set<String> online, long day) {
        Map<String, Integer> pay = new java.util.HashMap<>();
        for (City c : all.cities())
            for (var e : c.book().tribute().entrySet()) {
                String team = e.getKey();
                CityBook.Tribute t = e.getValue();
                if (!online.contains(team) || t.paid() >= day) continue;
                pay.merge(team, tribute(c), Integer::sum);
                int left = t.left() == CityBook.FOREVER ? CityBook.FOREVER : t.left() - 1;
                all = all.city(c.index(), x -> left <= 0
                        ? x.withBook(x.book().withTribute(team, null)).remember(team, PeopleMemory.TAKEN, day)
                        : x.withBook(x.book().withTribute(team, new CityBook.Tribute(left, day))));
            }
        return new Paid(all, pay);
    }

    /** A dawn: one burnt building is built again. */
    public static City rebuilt(City c) {
        return c.book().burnt() > 0 ? c.withBook(c.book().withBurnt(c.book().burnt() - 1)) : c;
    }

    /** The most buildings shown burnt at once. */
    public static final int MOST_BURNT = 6;

    /** A bomb burnt one of its buildings: remembered of the team, and one more burnt unless the floor between teams spares it. */
    public static City destroyed(City c, String team, long day, boolean spared) {
        City out = c.remember(team, PeopleMemory.DESTROYED, day);
        return spared ? out : out.withBook(out.book().withBurnt(Math.min(MOST_BURNT, out.book().burnt() + 1)));
    }

    // ---- rewards ----------------------------------------------------------------------------------------------

    /** The bands a city's mood toward a team has newly reached and not yet rewarded, from Liked up. */
    public static List<PeopleMood.Band> owed(City c, String team) {
        List<PeopleMood.Band> out = new ArrayList<>();
        int paid = c.book().deal(team).rewarded();
        PeopleMood.Band now = band(c, team);
        for (PeopleMood.Band b : List.of(PeopleMood.Band.LIKED, PeopleMood.Band.FRIENDLY))
            if (now.atLeast(b) && b.ordinal() > paid) out.add(b);
        return out;
    }

    public static City rewardedTo(City c, String team) {
        int now = band(c, team).ordinal();
        return now > c.book().deal(team).rewarded() ? c.deal(team, d -> d.withRewarded(now)) : c;
    }

    /** Whether every city of a planet is Friendly with a team. */
    public static boolean allFriendly(Cities all, String team) {
        return !all.cities().isEmpty() && all.cities().stream().allMatch(c -> band(c, team).atLeast(PeopleMood.Band.FRIENDLY));
    }

    /** Whether a citizen may join a team as crew: Friendly, one a city, and never one the city can't spare. */
    public static boolean mayJoin(City c, String team) {
        return band(c, team).atLeast(PeopleMood.Band.FRIENDLY) && !c.book().deal(team).crew();
    }
}
