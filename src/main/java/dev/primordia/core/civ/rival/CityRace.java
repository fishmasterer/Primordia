package dev.primordia.core.civ.rival;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How far anybody has come in winning one city: three numbers, one for each {@link Bar}, that belong to the city and not
 * to whoever fills them, as in Spore. Each has one leader or none. What the leader does raises it, and what anybody else
 * does pulls it down first and takes the lead with whatever is left over. Immutable.
 *
 * <p>A leader is a nation, by its id: a player town, or a rival civilization (a city that stands alone goes by its own
 * id). The nation that has the city never leads there; what it does only pulls the leader down.
 */
public record CityRace(Map<Bar, Lead> leads) {
    /** Numbers are kept in hundredths of a point, since much of what fills a bar is less than a whole one. */
    public static final int POINT = 100, FULL = RivalCityRules.JOIN * POINT;

    public static final CityRace NONE = new CityRace(Map.of());

    /** Who leads and how far, 1 to {@link #FULL}. */
    public record Lead(UUID who, int at) {
        public Lead {
            if (who == null) throw new IllegalArgumentException("nobody leads");
            at = Math.max(1, Math.min(FULL, at));
        }

        /** In whole points, as every screen shows it. */
        public int points() {
            return at / POINT;
        }
    }

    public CityRace {
        Map<Bar, Lead> m = new EnumMap<>(Bar.class);
        m.putAll(leads);
        leads = java.util.Collections.unmodifiableMap(m);
    }

    /**
     * What a push did, in hundredths of a point.
     *
     * @param off    how far it pulled somebody else down
     * @param gained how far it raised its own
     * @param passed who lost the lead to it, if anybody did: one pulled down to nothing has lost it to nobody
     * @param filled whether it has just filled the bar
     */
    public record Push(CityRace race, int off, int gained, Optional<UUID> passed, boolean filled) {
        /** All of it in whole points, for the log and what a player is told. */
        public int points() {
            return Math.round((off + gained) / (float) POINT);
        }
    }

    public Optional<Lead> lead(Bar b) {
        return Optional.ofNullable(leads.get(b));
    }

    /** How far {@code who} has come on a bar: 0 unless they lead it. */
    public int at(Bar b, UUID who) {
        return lead(b).filter(l -> l.who().equals(who)).map(Lead::at).orElse(0);
    }

    /** The three bars as {@code who} has them, in whole points. */
    public Bars bars(UUID who) {
        return leads.isEmpty() ? Bars.NONE : new Bars(at(Bar.TRADE, who) / POINT, at(Bar.SWAY, who) / POINT, at(Bar.FORCE, who) / POINT);
    }

    /**
     * {@code who} does something worth {@code amount} for a bar. Their own number stops at {@code cap}, but is never lowered to it.
     * Pulling somebody else down is not capped.
     */
    public Push push(Bar b, UUID who, int amount, int cap) {
        if (amount <= 0) return new Push(this, 0, 0, Optional.empty(), false);
        Lead was = leads.get(b);
        boolean mine = was != null && was.who().equals(who);
        int off = was == null || mine ? 0 : Math.min(was.at(), amount), had = mine ? was.at() : 0;
        if (was != null && !mine && off < was.at()) return new Push(set(b, was.who(), was.at() - off), off, 0, Optional.empty(), false);
        int now = Math.min(had + amount - off, Math.max(had, Math.min(FULL, cap)));
        return new Push(set(b, who, now), off, now - had, was == null || mine || now == 0 ? Optional.empty() : Optional.of(was.who()), now >= FULL && had < FULL);
    }

    /** The nation that has the city does something worth {@code amount} there: whoever leads falls back, and nobody takes the lead. */
    public CityRace defend(Bar b, int amount) {
        Lead l = leads.get(b);
        return l == null || amount <= 0 ? this : set(b, l.who(), l.at() - amount);
    }

    /** {@code who} falls back by so much, if they lead. */
    public CityRace fall(Bar b, UUID who, int amount) {
        return at(b, who) == 0 ? this : defend(b, amount);
    }

    /** {@code who} leads a bar at {@code at}, whoever did before; at 0 nobody does. */
    public CityRace set(Bar b, UUID who, int at) {
        Map<Bar, Lead> m = new EnumMap<>(Bar.class);
        m.putAll(leads);
        if (at <= 0) m.remove(b);
        else m.put(b, new Lead(who, at));
        return new CityRace(m);
    }

    /** Without everything {@code who} leads. */
    public CityRace without(UUID who) {
        return keep(w -> !w.equals(who));
    }

    /** With only the leads of those {@code stays} says yes to. */
    public CityRace keep(java.util.function.Predicate<UUID> stays) {
        if (leads.values().stream().allMatch(l -> stays.test(l.who()))) return this;
        Map<Bar, Lead> m = new EnumMap<>(Bar.class);
        leads.forEach((b, l) -> { if (stays.test(l.who())) m.put(b, l); });
        return new CityRace(m);
    }

    /** One town's bars and nobody else's. */
    public static CityRace of(UUID who, Bars bars) {
        CityRace r = NONE;
        for (Bar b : Bar.values()) if (bars.get(b) > 0) r = r.set(b, who, bars.get(b) * POINT);
        return r;
    }
}
