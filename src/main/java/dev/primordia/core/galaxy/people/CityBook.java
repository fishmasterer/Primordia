package dev.primordia.core.galaxy.people;

import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * What a city keeps of its dealings with each team (docs/planet-peoples.md, "Dealing with a city"), beside what it
 * remembers: the request a team took and the last it did, the bands it has rewarded, the market's lots sold today, terms
 * of peace being carried, and tribute owed. Empty for a city nobody has dealt with, and saved as nothing then.
 *
 * @param deals   by team
 * @param tribute by team: a city taken by a team pays it for some dawns, then is free again
 * @param burnt   buildings standing burnt, rebuilt one a dawn
 * @param ruin    whether it was destroyed for good, as an empire's city can be: nobody lives there and nothing is held
 */
public record CityBook(Map<String, Deal> deals, Map<String, Tribute> tribute, int burnt, boolean ruin) {
    public static final CityBook EMPTY = new CityBook(Map.of(), Map.of(), 0, false);
    /** Dawns of tribute from a city that is a town's for good. */
    public static final int FOREVER = Integer.MAX_VALUE;

    public CityBook {
        deals = Map.copyOf(deals);
        tribute = Map.copyOf(tribute);
        burnt = Math.max(0, burnt);
    }

    /**
     * One team's dealings with one city.
     *
     * @param taken    the day the team took the day's request, or -1
     * @param ask      which kind of request it took, as {@link CityDeals.Ask#ordinal()}
     * @param done     the day it last did one, or -1: one a day
     * @param rewarded the highest band paid, as {@link PeopleMood.Band#ordinal()}, or -1
     * @param crew     whether a citizen has joined the team
     * @param soldDay  the day of {@code sold}
     * @param sold     lots the market sold the team that day
     * @param stoleDay the day the team last took spice from the city's vent, or -1
     * @param spiceDay the day the market last sold the team its spice, or -1: it buys none back that day
     * @param terms    the city of the other side the team carries terms of peace to and from, or -1
     * @param trips    the trips made with them so far
     */
    public record Deal(long taken, int ask, long done, int rewarded, boolean crew, long soldDay, int sold, long stoleDay, long spiceDay, int terms, int trips) {
        public static final Deal NONE = new Deal(-1, 0, -1, -1, false, -1, 0, -1, -1, -1, 0);

        public Deal withTaken(long d, int kind) { return new Deal(d, kind, done, rewarded, crew, soldDay, sold, stoleDay, spiceDay, terms, trips); }

        public Deal withDone(long d) { return new Deal(-1, 0, d, rewarded, crew, soldDay, sold, stoleDay, spiceDay, terms, trips); }

        public Deal withRewarded(int b) { return new Deal(taken, ask, done, b, crew, soldDay, sold, stoleDay, spiceDay, terms, trips); }

        public Deal withCrew() { return new Deal(taken, ask, done, rewarded, true, soldDay, sold, stoleDay, spiceDay, terms, trips); }

        public Deal withSold(long day, int n) { return new Deal(taken, ask, done, rewarded, crew, day, n, stoleDay, spiceDay, terms, trips); }

        public Deal withSpice(long d) { return new Deal(taken, ask, done, rewarded, crew, soldDay, sold, stoleDay, d, terms, trips); }

        public Deal withStole(long d) { return new Deal(taken, ask, done, rewarded, crew, soldDay, sold, d, spiceDay, terms, trips); }

        public Deal withTerms(int city, int n) { return new Deal(taken, ask, done, rewarded, crew, soldDay, sold, stoleDay, spiceDay, city, n); }

        /** Lots sold the team on {@code day}. */
        public int soldOn(long day) {
            return soldDay == day ? sold : 0;
        }
    }

    /** @param left dawns of tribute still owed; @param paid the last day it was paid */
    public record Tribute(int left, long paid) {}

    public Deal deal(String team) {
        return deals.getOrDefault(team, Deal.NONE);
    }

    public CityBook deal(String team, UnaryOperator<Deal> change) {
        Map<String, Deal> d = new HashMap<>(deals);
        Deal now = change.apply(deal(team));
        if (now.equals(Deal.NONE)) d.remove(team);
        else d.put(team, now);
        return new CityBook(d, tribute, burnt, ruin);
    }

    public CityBook withTribute(String team, Tribute t) {
        Map<String, Tribute> m = new HashMap<>(tribute);
        if (t == null) m.remove(team);
        else m.put(team, t);
        return new CityBook(deals, m, burnt, ruin);
    }

    public CityBook ruined() {
        return new CityBook(Map.of(), Map.of(), 0, true);
    }

    /** The team whose city this is for good, if it is one's. */
    public java.util.Optional<String> owner() {
        return tribute.entrySet().stream().filter(e -> e.getValue().left() == FOREVER).map(Map.Entry::getKey).findFirst();
    }

    public CityBook withBurnt(int n) {
        return new CityBook(deals, tribute, n, ruin);
    }

    /** The book with a team's key folded into another's: the later request, the higher reward, and both teams' tribute kept. */
    CityBook rekey(String from, String to) {
        if (!deals.containsKey(from) && !tribute.containsKey(from)) return this;
        Map<String, Deal> d = new HashMap<>(deals);
        Deal old = d.remove(from);
        if (old != null) {
            Deal into = d.getOrDefault(to, Deal.NONE);
            Deal later = old.taken() >= into.taken() ? old : into;
            d.put(to, new Deal(later.taken(), later.ask(), Math.max(old.done(), into.done()), Math.max(old.rewarded(), into.rewarded()),
                    old.crew() || into.crew(), Math.max(old.soldDay(), into.soldDay()), old.soldDay() >= into.soldDay() ? old.sold() : into.sold(),
                    Math.max(old.stoleDay(), into.stoleDay()), Math.max(old.spiceDay(), into.spiceDay()), into.terms() >= 0 ? into.terms() : old.terms(), into.terms() >= 0 ? into.trips() : old.trips()));
        }
        Map<String, Tribute> t = new HashMap<>(tribute);
        Tribute owed = t.remove(from);
        if (owed != null) t.merge(to, owed, (a, b) -> a.left() >= b.left() ? a : b);
        return new CityBook(d, t, burnt, ruin);
    }
}
