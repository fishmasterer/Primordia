package dev.primordia.core.galaxy;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a planet is like beyond its ground (docs/generated-planets.md, "Character"): who lives there, how its day
 * turns, what hangs in its sky, its weather, and how much lives there. Dealt round the stars by
 * {@link PlanetCharacters} and kept in the recipe; plain data that later work draws, peoples and fills.
 *
 * @param tech    who lives there: Spore's tech level, short of space
 * @param people  the people and where they live; present exactly when {@code tech} is a peopled one
 * @param day     how long a day is, and whether the sun moves
 * @param sky     moons, a ring, a second sun, a giant overhead
 * @param weather what falls or blows there, and how often
 * @param grade   how much lives there
 * @param giant   whether a roaming giant lives there
 * @param ecology an odd way its life is arranged, or {@link Ecology#PLAIN}
 */
public record PlanetCharacter(Tech tech, Optional<People> people, Day day, Sky sky, Weather weather, Grade grade, boolean giant, Ecology ecology) {
    public PlanetCharacter {
        if (tech.peopled() != people.isPresent()) throw new IllegalArgumentException(tech + " with people " + people.isPresent());
    }

    /** The character of a planet dealt none: one saved before planets had any. Everything reads it as it always was. */
    public static PlanetCharacter none(PlanetRecipe.Life life) {
        return new PlanetCharacter(life.isNone() ? Tech.NONE : Tech.WILD, Optional.empty(), Day.HOME_DAY, Sky.EMPTY, Weather.CLEAR, Grade.FAIR, false, Ecology.PLAIN);
    }

    public PlanetCharacter withPeople(Tech t, Optional<People> p) {
        return new PlanetCharacter(t, p, day, sky, weather, grade, giant, ecology);
    }

    public PlanetCharacter withDay(Day d) {
        return new PlanetCharacter(tech, people, d, sky, weather, grade, giant, ecology);
    }

    public PlanetCharacter withSky(Sky s) {
        return new PlanetCharacter(tech, people, day, s, weather, grade, giant, ecology);
    }

    public PlanetCharacter withWeather(Weather w) {
        return new PlanetCharacter(tech, people, day, sky, w, grade, giant, ecology);
    }

    public PlanetCharacter withLife(Grade g, boolean roams, Ecology e) {
        return new PlanetCharacter(tech, people, day, sky, weather, g, roams, e);
    }

    /** Spore's tech levels ({@code eTechLevel}): none, creature, tribe, city, civ. Its "space" is our empires. */
    public enum Tech {
        NONE, WILD, TRIBE, CITY, NATIONS;

        public boolean peopled() {
            return this == TRIBE || this == CITY || this == NATIONS;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A planet's people: one species, everywhere it lives.
     *
     * @param seed   what the species and its places are made from
     * @param body   the {@link dev.primordia.core.wild.AlienBody} it wears, one with hands
     * @param coat   its colours, an index into {@link dev.primordia.core.wild.Coats#ALL} no wild species there wears
     * @param places its camps or cities
     */
    public record People(long seed, String body, int coat, List<Place> places) {
        public People {
            places = List.copyOf(places);
            if (places.isEmpty()) throw new IllegalArgumentException("a people with nowhere to live");
        }
    }

    /**
     * A camp or a city.
     *
     * @param x      its middle
     * @param turn   quarter turns, 0 to 3
     * @param size   its radius in blocks
     * @param nation which of the planet's nations holds it, from 0; always 0 but on a {@link Tech#NATIONS} world
     */
    public record Place(int x, int z, int turn, int size, int nation) {
        public Place {
            turn = Math.floorMod(turn, 4);
        }
    }

    /**
     * @param length ticks from one dawn to the next; 24,000 is the home world's
     * @param spin   whether the sun crosses the sky, or stands where it is
     */
    public record Day(int length, Spin spin) {
        public static final int HOME = 24_000, SHORTEST = 12_000, LONGEST = 48_000;
        public static final Day HOME_DAY = new Day(HOME, Spin.TURNING);

        public Day {
            if (length < SHORTEST || length > LONGEST) throw new IllegalArgumentException("a day of " + length + " ticks");
        }

        public boolean locked() {
            return spin != Spin.TURNING;
        }
    }

    /** A sun that never sets is high at noon, low at dusk, or on the far side for good. */
    public enum Spin {
        TURNING, NOON, DUSK, NIGHT;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What hangs in the sky besides its sun.
     *
     * @param moons     up to three
     * @param ring      a ring round the planet, or {@link Ring#NONE}
     * @param secondSun whether a second sun crosses with the first (every planet of a binary star)
     * @param giant     the giant it circles, for a planet dealt as a giant's moon
     */
    public record Sky(List<Moon> moons, Ring ring, boolean secondSun, Optional<Giant> giant) {
        public static final int MOST_MOONS = 3;
        public static final Sky EMPTY = new Sky(List.of(), Ring.NONE, false, Optional.empty());

        public Sky {
            moons = List.copyOf(moons);
            if (moons.size() > MOST_MOONS) throw new IllegalArgumentException(moons.size() + " moons");
        }

        /** The same sky over a world that goes round this giant, or round none. */
        public Sky round(Optional<Giant> g) {
            return new Sky(moons, ring, secondSun, g);
        }
    }

    /**
     * @param size how big it looks, 1 being the home world's moon
     * @param days how many of the planet's days it takes to go round
     */
    public record Moon(double size, int colour, int days) {
        /** What it is made of. It follows from the other numbers, so that a planet saved before moons had kinds has them too. One like the home world's is as the home world's. */
        public MoonKind kind() {
            if (size == 1 && days == 8) return MoonKind.CRATERED;
            int roll = (int) Math.floorMod(mixed(Math.round(size * 100) * 1009 + colour * 31L + days), 100);
            if (roll < 28) return MoonKind.CRATERED;
            if (roll < 50) return MoonKind.ICY;
            if (roll < 66) return MoonKind.VOLCANIC;
            // Only a small moon is too light to pull itself round.
            return roll < 80 || size > 0.95 ? MoonKind.CRACKED : MoonKind.LUMPY;
        }

        /** What its marks are drawn from; {@code index}, its place among its planet's moons, keeps two alike moons' apart. */
        public long seed(int index) {
            return colour * 31L + days + index * 977L;
        }

        private static long mixed(long z) {
            z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
            z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
            return z ^ z >>> 31;
        }
    }

    /** What a moon in a sky is like. */
    public enum MoonKind {
        /** Grey and pocked, as the home world's. */
        CRATERED,
        /** Bright ice, scored with long lines. */
        ICY,
        /** Yellow with sulphur, with glowing vents. */
        VOLCANIC,
        /** Split into plates by dark chasms. */
        CRACKED,
        /** A captured rock, not round. */
        LUMPY
    }

    /** @param tilt degrees from flat across the sky */
    public record Ring(RingKind kind, int colour, int tilt) {
        public static final Ring NONE = new Ring(RingKind.NONE, 0, 0);
    }

    public enum RingKind {
        NONE, THIN, BROAD;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The giant a moon circles, filling part of its sky.
     *
     * @param colour its main colour
     * @param bands  the colour of its bands
     * @param size   how much of the sky it fills, 1 being the most
     */
    public record Giant(int colour, int bands, double size) {}

    /**
     * @param kind   what falls or blows
     * @param share  how much of the time, 0 to {@link #MOST}
     * @param aurora whether a cold world's nights have aurora
     */
    public record Weather(WeatherKind kind, double share, boolean aurora) {
        public static final double MOST = 0.6;
        public static final Weather CLEAR = new Weather(WeatherKind.CLEAR, 0, false);

        public Weather {
            if (share < 0 || share > MOST) throw new IllegalArgumentException("weather " + share + " of the time");
        }
    }

    /** From Spore's grid of air by heat ({@code cWeatherManager}). */
    public enum WeatherKind {
        CLEAR, RAIN, SNOW, DUST, ASH, FOG, THUNDER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How much lives there: Spore's poor, fair and rich rows of life. */
    public enum Grade {
        POOR, FAIR, RICH;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** How a planet's life is arranged, when not the plain way: a swarm, a garden, life by night, life in the sea. */
    public enum Ecology {
        PLAIN, SWARM, GARDEN, NIGHT, SEA;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Reads an enum constant by its lower-case id. */
    public static <E extends Enum<E>> Optional<E> byId(Class<E> of, String id) {
        for (E e : of.getEnumConstants()) if (e.name().toLowerCase(Locale.ROOT).equals(id)) return Optional.of(e);
        return Optional.empty();
    }
}
