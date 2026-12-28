package dev.primordia.core.civ.rival;

import java.util.UUID;

/**
 * What a town is thanked for that it did on the road, without anybody having asked (docs/thanks.md): a caravan or a tribe's cart that
 * robbers were after, a tribe or a city that a lord had come for. As in Bannerlord, whoever was saved thinks better of the town, and so
 * do those they belong to. Pure.
 */
public final class Thanks {
    private Thanks() {}

    /** Kept by {@link #id}: add at the end, never rename. */
    public enum Kind {
        /** Robbers were after a city's caravan or its trader. */
        CARAVAN(3, Voice.Role.KEEPER, 6, 0),
        /** Robbers were after a cart of one of its tribes. */
        CART(2, null, 0, 4),
        /** A lord had come to raid one of its tribes. */
        TRIBE(3, Voice.Role.SPEAKER, 5, 8),
        /** A lord had come to raid or besiege it. */
        CITY(5, Voice.Role.CAPTAIN, 10, 0);

        /** How much better the city thinks of the town. */
        public final int city;
        /** Who there remembers it, or null, and how much better they think of the town beside their city. */
        public final Voice.Role who;
        public final int person;
        /** How much better the tribe itself thinks of the town. */
        public final int tribe;

        Kind(int city, Voice.Role who, int person, int tribe) {
            this.city = city;
            this.who = who;
            this.person = person;
            this.tribe = tribe;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** The loyalty of a city the town holds, which thinks nothing of it apart from that: half as much. */
        public int loyalty() {
            return (city + 1) / 2;
        }
    }

    /**
     * One that was in danger.
     *
     * @param place the tribe it is about, or the city
     */
    public record Saved(Kind kind, UUID city, UUID place) {}

    /** The standing's progress route that keeps the day of the last one of each kind, one more than it was so that 0 is never. */
    public static final String ROUTE = "thanks";
    /** Robbers this near a caravan or a cart are a danger to it, and a lord this near the place they came for. */
    public static final int ROAD = 96, PLACE = 128;
    /** Days in which the city's people speak of it. */
    public static final int SPOKEN_OF = CityTroubles.SPOKEN_OF;

    public static int kept(long day) {
        return (int) day + 1;
    }

    /** Whether people still speak of one that was {@link #kept} so. */
    public static boolean spokenOf(int kept, long day) {
        return kept > 0 && day - (kept - 1) < SPOKEN_OF;
    }
}
