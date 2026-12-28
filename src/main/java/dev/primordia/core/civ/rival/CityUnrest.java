package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.HeldRules;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How firmly the people of a rival city stand by the ruler over them (docs/unrest.md). As in Bannerlord a city that was conquered resents
 * its new ruler, one that is hungry and unsafe blames whoever rules it, and one that has had enough rises. Only a city ruled from another
 * has this: a capital, a lone city and a castle don't, and a city a town holds has its own loyalty ({@link RivalCityRules}). Pure.
 */
public final class CityUnrest {
    private CityUnrest() {}

    /** Loyalty of a city that has only now come under a ruler: one of their own, and one taken by force, by what the victors did to it ({@link #start}): spared, it is as loyal at first as any other. */
    public static final double OWN = 60, SPARED = OWN, TAKEN = 40, WRECKED = 34;
    /** How much of the way to where its mood would have it loyalty goes in a day. */
    static final double DRIFT = 0.1;
    /** What being conquered takes off at first, and the days until nobody holds it against the ruler. */
    static final double RESENTS = 35;
    public static final int SETTLED = 30;
    /** From here down its people are restless, and below this they rise: the same as a city a town took by force. */
    public static final int RESTLESS = RivalCityRules.RESTLESS, RISES = RivalCityRules.REBEL_BELOW;
    /** The chance each day that they do once they would. */
    static final double CHANCE = RivalCityRules.REBELS;
    /** A lord of the ruler's this near keeps it quiet, for its garrison is of its own people. */
    public static final double KEPT = 160;
    /** The share of its garrison that stays true to the ruler and falls, before its people take up arms until it is as full as it fills itself. */
    public static final double FALLS = 0.25;
    /** A city that rose doesn't do so again for this many days, and for as long it knows where it belongs. */
    public static final int ONCE = 30;

    /**
     * One city's loyalty to its ruler.
     *
     * @param ruler the side that rules it: whenever that is another, this begins anew
     * @param home  the side it was conquered from, if it was, and {@code town} if that is a town of players
     * @param since the day it was conquered, or -1
     */
    public record City(double loyalty, UUID ruler, Optional<UUID> home, boolean town, long since) {
        public City {
            loyalty = Math.max(0, Math.min(100, loyalty));
        }

        public boolean restless() {
            return loyalty <= RESTLESS;
        }

        /** Whether it would rise if nothing kept it from that. */
        public boolean ready() {
            return loyalty < RISES;
        }

        /** What is left of its anger at being conquered, 1 to 0. */
        public double resents(long day) {
            return since < 0 ? 0 : Math.max(0, Math.min(1, 1 - (double) (day - since) / SETTLED));
        }
    }

    public static City own(UUID ruler) {
        return new City(OWN, ruler, Optional.empty(), false, -1);
    }

    /** What a conquered city's loyalty begins at: more if the victors spared it, and if they wrecked it its people are restless at once. */
    public static double start(HeldRules.Spoils how) {
        return switch (how) {
            case MERCY -> SPARED;
            case PILLAGE -> TAKEN;
            case DEVASTATE -> WRECKED;
        };
    }

    /**
     * Lords took a city for {@code ruler}. One that comes back to the side it was conquered from, before it had settled, is glad of it.
     *
     * @param was what it was before, and {@code from} the side it was taken from, if it had one, {@code town} if that is a town of players
     */
    public static City taken(Optional<City> was, Optional<UUID> from, boolean town, UUID ruler, HeldRules.Spoils how, long day) {
        Optional<City> first = was.filter(c -> c.resents(day) > 0 && c.home().isPresent());
        Optional<UUID> home = first.flatMap(City::home).or(() -> from);
        return home.filter(ruler::equals).isPresent() ? own(ruler) : new City(start(how), ruler, home, first.map(City::town).orElse(town), day);
    }

    /** Its next day, by its people's {@code mood}, 0 to 100, in which are its food, its homes and how safe it is. */
    public static City dawn(City c, double mood, long day) {
        double to = mood - RESENTS * c.resents(day);
        boolean over = c.since() >= 0 && c.resents(day) <= 0;
        return new City(c.loyalty() + DRIFT * (to - c.loyalty()), c.ruler(), over ? Optional.empty() : c.home(), !over && c.town(), over ? -1 : c.since());
    }

    /** Whether it rises today. {@code kept}: it is besieged, one of the ruler's lords is near, or it rose lately. */
    public static boolean rises(City c, boolean kept, double luck) {
        return c.ready() && !kept && luck < CHANCE;
    }

    /**
     * A city that rose.
     *
     * @param ruler the side it threw out, and {@code day} when
     * @param home  where it belongs but is not yet: a side that has a truce with that ruler, or a {@code town} of players, who have to ask for it
     */
    public record Rose(long day, UUID ruler, Optional<UUID> home, boolean town) {
        public boolean over(long today) {
            return today - day >= ONCE;
        }
    }

    /** What is kept of every city that is ruled from another, and of those that rose lately. */
    public record State(Map<UUID, City> cities, Map<UUID, Rose> rose) {
        public static final State NONE = new State(Map.of(), Map.of());

        public State {
            cities = Map.copyOf(cities);
            rose = Map.copyOf(rose);
        }

        public State rose(UUID city, Rose r) {
            Map<UUID, Rose> m = new HashMap<>(rose);
            if (r == null) m.remove(city);
            else m.put(city, r);
            return m.equals(rose) ? this : new State(cities, m);
        }

        public State with(UUID city, City c) {
            Map<UUID, City> m = new HashMap<>(cities);
            m.put(city, c);
            return new State(m, rose);
        }

        public State without(UUID city) {
            if (!cities.containsKey(city)) return this;
            Map<UUID, City> m = new HashMap<>(cities);
            m.remove(city);
            return new State(m, rose);
        }
    }
}
