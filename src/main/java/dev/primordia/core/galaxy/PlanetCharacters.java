package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Ecology;
import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Grade;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.People;
import dev.primordia.core.galaxy.PlanetCharacter.Place;
import dev.primordia.core.galaxy.PlanetCharacter.Ring;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.galaxy.PlanetCharacter.Tech;
import dev.primordia.core.galaxy.PlanetCharacter.Weather;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.wild.PlanetNatives;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Deals each planet its {@link PlanetCharacter} (docs/generated-planets.md, "Character"). Dealt, not rolled: every axis
 * is a deck that goes round the stars by their {@link Star#turn}, each from its own place in it, so the stars a pilot
 * meets one after another differ and a kind comes back only some stars on. A plain chance per planet gives streaks of
 * like planets, and streaks are what made the fifth planet feel like the first. Only how big, what colour and how
 * often come from the planet's own seed.
 */
public final class PlanetCharacters {
    private PlanetCharacters() {}

    /**
     * What the server's settings say about dealing.
     *
     * @param empire      whether an empire holds the star: its planets get no people of their own
     * @param peopleShare how many living worlds have people, 1 being the usual
     * @param hazards     whether hazards beyond no air are dealt
     */
    public record Deal(boolean empire, double peopleShare, boolean hazards) {
        public static final Deal USUAL = new Deal(false, 1, true);
    }

    // ---- the decks ---------------------------------------------------------------------------------------------

    /** Each axis starts from its own place in its deck. */
    private static final int TECH = 0, DAY = 1, LOCK = 2, SPIN = 3, MOONS = 4, GIANT_MOON = 6, WEATHER = 7, CLEAR = 8,
            AURORA = 9, GRADE = 10, ROAMER = 11, ECOLOGY = 12, HAZARD = 13, PRESSURE = 14;

    /**
     * One living planet in this many, counted out from home, brings its star a people: about Spore's two tribe stars
     * and one city or nations star in every eight with life. Of each three peoples, the middle one has cities.
     */
    static final int LIVING_EACH = 4, PEOPLED = 3;
    static final List<Integer> DAYS = List.of(12_000, 16_000, 24_000, 32_000, 48_000);
    /** Where a locked world's sun stands over its pads, in turn: three, so no two locked worlds near each other match. */
    static final List<Spin> LOCKED = List.of(Spin.DUSK, Spin.NIGHT, Spin.NOON);
    /**
     * Moons and rings are one deck, so that no two planets within five of each other have the same sky: three in ten
     * have no moon, three one, two two and two three, and one in five has a ring. A ring is the {@code -1}.
     */
    static final List<Integer> SKY_DECK = List.of(0, 1, 2, 3, -1, 0, 1, 2, 3, -2);
    /** One planet beyond {@link #GIANT_ORBIT} in this many is a giant's moon. */
    static final int GIANT_MOONS = 7, GIANT_ORBIT = 3;
    /** One airy planet in this many is clear. */
    static final int CLEAR_SKIES = 4;
    /**
     * A quarter of the living planets are poor, a quarter rich and the rest fair. The order is one that keeps near
     * planets with little else to tell them apart (no air, clear skies) off the same grade.
     */
    static final List<Grade> GRADES = List.of(Grade.FAIR, Grade.POOR, Grade.FAIR, Grade.POOR, Grade.FAIR, Grade.RICH, Grade.POOR, Grade.RICH, Grade.FAIR, Grade.RICH,
            Grade.FAIR, Grade.FAIR, Grade.POOR, Grade.FAIR, Grade.RICH, Grade.POOR, Grade.FAIR, Grade.FAIR, Grade.FAIR, Grade.RICH);
    /** One living planet in this many has a roaming giant. */
    static final int ROAMERS = 10;
    static final List<Ecology> ECOLOGIES = List.of(Ecology.PLAIN, Ecology.SWARM, Ecology.PLAIN, Ecology.PLAIN, Ecology.GARDEN,
            Ecology.PLAIN, Ecology.NIGHT, Ecology.PLAIN, Ecology.SEA, Ecology.PLAIN);
    /** Gravity over this can be dealt pressure, on one planet in {@link #PRESSURES}. */
    static final double HEAVY = 1.15;
    static final int PRESSURES = 3;

    /** How much further on: of the numbers tried, the one that leaves the fewest neighbours alike (PlanetVarietyTest). */
    private static final int LATER = 45;

    /**
     * A planet's place among all counted out from home. The worlds added to stars later ({@link StarSystem}) aren't in
     * that count, or every planet past them would change: they take cards from further on.
     */
    static int turn(Star star, int index) {
        if (star.turn() < 0) return index < star.planets().size() ? index : Math.floorMod(star.address() * 3, 1_000_000) + index;
        return star.turn() + index + (index < star.planets().size() ? 0 : LATER);
    }

    /**
     * A planet's card in a deck of {@code size}: its place among all planets counted out from home, from the axis's
     * own start. The planets a pilot meets one after another take the cards one after another.
     */
    static int card(Star star, int index, int axis, int size) {
        return card(star, index, axis, size, 1);
    }

    /**
     * The same, turning a card only every {@code every} planets: a deck that is only drawn from on every other planet
     * (a red star's locked ones) still goes round, and two small decks don't keep step with each other.
     */
    static int card(Star star, int index, int axis, int size, int every) {
        return (int) Math.floorMod(Math.floorDiv(turn(star, index) + axis * 7L, every), size);
    }

    // ---- dealt before life -------------------------------------------------------------------------------------

    /**
     * A planet's day. Half a red star's planets are locked, its sun standing at dusk or behind it for good; so are half
     * of a double red dwarf's.
     */
    public static Day day(Star star, int index) {
        if (StarPairs.lightOf(star) == Star.Kind.RED && card(star, index, LOCK, 2) == 0)
            return new Day(Day.HOME, LOCKED.get(card(star, index, SPIN, LOCKED.size(), 2)));
        return new Day(DAYS.get(card(star, index, DAY, DAYS.size())), Spin.TURNING);
    }

    /**
     * A planet's hazards: what its look gave (no air), and one more dealt from its warmth, day and pull, never two.
     * Dealt before life, so that its life is a family that keeps them off ({@link PlanetLives#families}).
     */
    public static List<String> hazards(Star star, int index, Climate climate, List<String> rolled, double gravity, Day day, Deal deal) {
        if (!rolled.isEmpty() || !deal.hazards() || firstLiving(star, index)) return rolled;
        Hazard h = null;
        if (day.spin() == Spin.NIGHT) h = Hazard.DARK;
        else if (climate == Climate.MOLTEN || climate == Climate.HOT && card(star, index, HAZARD, 2, 3) == 0) h = Hazard.HEAT;
        else if (climate == Climate.COLD && card(star, index, HAZARD, 2, 3) == 0) h = Hazard.COLD;
        else if (gravity > HEAVY && card(star, index, PRESSURE, PRESSURES) == 0) h = Hazard.PRESSURE;
        return h == null ? rolled : List.of(h.id);
    }

    /** Whether this is the living planet nearest home, which is dealt no hazard: the first a pilot meets is a kind one. */
    static boolean firstLiving(Star star, int index) {
        if (star.living() != 0) return false;
        for (int i = 0; i < star.planets().size(); i++) if (PlanetLives.alive(star.planets().get(i).seed())) return i == index;
        return false;
    }

    // ---- dealt once a star's planets are rolled ----------------------------------------------------------------

    /** Every planet of a star with its character, in the same order. Called at the end of {@link StarPlanets#roll}. */
    public static List<PlanetRecipe> deal(Star star, StarSystem system, List<PlanetRecipe> planets, Deal deal) {
        Tech tech = deal.empire() || star.role() != Star.Role.NONE ? Tech.WILD : tech(star, deal.peopleShare());
        // At most one peopled planet a star: the living one the deal fell on, unless another has twice its level dry ground.
        int peopled = -1;
        if (tech.peopled()) {
            int most = 0, dealt = dealtTo(star, deal.peopleShare());
            int[] room = new int[planets.size()];
            for (int i = 0; i < star.planets().size(); i++) {
                if (planets.get(i).life().isNone()) continue;
                room[i] = PeoplePlaces.room(planets.get(i));
                if (room[i] > most) {
                    most = room[i];
                    peopled = i;
                }
            }
            if (dealt >= 0 && room[dealt] > 0 && room[dealt] * 2 >= most) peopled = dealt;
        }
        List<PlanetRecipe> out = new ArrayList<>();
        for (int i = 0; i < planets.size(); i++) {
            PlanetRecipe p = planets.get(i);
            StarSystem.World world = system.worlds().get(i);
            Star.Stub stub = world.stub();
            Climate climate = StarPlanets.climate(star.kind(), stub);
            PlanetCharacter c = PlanetCharacter.none(p.life())
                    .withDay(day(star, i))
                    .withSky(i < star.planets().size() ? sky(star, i, stub, p.seed()) : sky(star, i, stub, p.seed()).round(world.giant() < 0 ? Optional.empty() : Optional.of(giant(system.giants().get(world.giant())))))
                    .withWeather(weather(star, i, climate, p));
            if (!p.life().isNone()) {
                Grade grade = GRADES.get(card(star, i, GRADE, GRADES.size()));
                Ecology e = ECOLOGIES.get(card(star, i, ECOLOGY, ECOLOGIES.size()));
                boolean fits = switch (e) {
                    case SEA -> p.life().homes().contains(PlanetNatives.SEA);
                    case NIGHT -> !c.day().locked();
                    case GARDEN -> i != peopled && !p.life().apex(); // no animals at all
                    default -> true;
                };
                c = c.withLife(grade, false, fits ? e : Ecology.PLAIN);
                // Its people come after its life: they wear a body and a coat that none of its species does.
                if (i == peopled) c = people(c, p.withCharacter(c), tech, p.seed() ^ 0x7137449123EF65CDL);
                // A giant is one of the land's plant eaters.
                boolean giant = card(star, i, ROAMER, ROAMERS) == 0 && !p.life().apex() && !c.tech().peopled()
                        && c.ecology() != Ecology.GARDEN && c.ecology() != Ecology.SEA;
                c = c.withLife(c.grade(), giant, c.ecology());
            }
            PlanetRecipe dealt = p.withCharacter(c);
            if (c.ecology() == Ecology.GARDEN) dealt = PlanetGarden.grow(dealt);
            out.add(p.life().homes().isEmpty() ? dealt : dealt.withLife(p.life().with(PlanetNatives.of(dealt).size())));
        }
        return out;
    }

    /**
     * The tech of a star's peopled planet, if it has one: a star whose living planets take one of every
     * {@link #LIVING_EACH} living places out from home has people, at most one planet of them.
     */
    static Tech tech(Star star, double share) {
        int s = slot(star, share);
        if (s < 0) return Tech.WILD;
        int people = s / each(share);
        if (people % PEOPLED != 1) return Tech.TRIBE;
        return (people / PEOPLED) % 2 == 0 ? Tech.CITY : Tech.NATIONS;
    }

    private static int each(double share) {
        return (int) Math.max(1, Math.round(LIVING_EACH / share));
    }

    /** The living place out from home that brings this star its people, or -1. */
    private static int slot(Star star, double share) {
        if (share <= 0 || star.living() < 0) return -1;
        int each = each(share);
        long alive = star.planets().stream().filter(p -> PlanetLives.alive(p.seed())).count();
        for (int s = star.living(); s < star.living() + alive; s++) if (Math.floorMod(s, each) == each / 2) return s;
        return -1;
    }

    /** Which of a star's planets the people's place fell on, or -1. */
    static int dealtTo(Star star, double share) {
        int s = slot(star, share);
        if (s < 0) return -1;
        int n = star.living();
        for (int i = 0; i < star.planets().size(); i++) {
            if (!PlanetLives.alive(star.planets().get(i).seed())) continue;
            if (n++ == s) return i;
        }
        return -1;
    }

    /** The people of a planet and their places; camps where there is no room for a city, and wild where none for a camp. */
    static PlanetCharacter people(PlanetCharacter c, PlanetRecipe p, Tech tech, long seed) {
        for (Tech t = tech; t.peopled(); t = t == Tech.TRIBE ? Tech.WILD : Tech.TRIBE) {
            List<Place> places = PeoplePlaces.roll(p, t, seed);
            if (!places.isEmpty())
                return c.withPeople(t, Optional.of(new People(seed, PlanetNatives.peopleBody(p, seed), PlanetNatives.peopleCoat(p, seed), places)));
        }
        return c.withPeople(Tech.WILD, Optional.empty());
    }

    private static final int[] MOON_COLOURS = {0xD8D4CC, 0xB8B0A4, 0xC9A27A, 0x9FB4C8, 0xE0C890, 0xA89CB8, 0x8C8C8C};
    private static final int[] RING_COLOURS = {0xD8CCB0, 0xB0A8A0, 0xC8B898, 0x98A8B8, 0xE0D0C0};
    static final int[][] GIANTS = {{0xD8A870, 0xA86838}, {0x88A8D0, 0x506890}, {0xC8B890, 0x988060}, {0xB088C0, 0x705088}, {0x98C0A8, 0x587868}};

    /** Its moons, ring, second sun and the giant it may circle. Kinds are dealt; sizes and colours are the planet's own. */
    static Sky sky(Star star, int index, Star.Stub stub, long seed) {
        SplittableRandom r = new SplittableRandom(seed ^ 0x6C44198C4A475817L);
        int card = SKY_DECK.get(card(star, index, MOONS, SKY_DECK.size()));
        int count = card < 0 ? -1 - card : card;
        List<Moon> moons = new ArrayList<>();
        for (int i = 0; i < count; i++)
            moons.add(new Moon(Math.round((0.4 + r.nextDouble() * 1.2) * 100) / 100.0, MOON_COLOURS[r.nextInt(MOON_COLOURS.length)], 4 + r.nextInt(27)));
        Ring ring = card >= 0 ? Ring.NONE
                : new Ring(r.nextBoolean() ? RingKind.THIN : RingKind.BROAD, RING_COLOURS[r.nextInt(RING_COLOURS.length)], r.nextInt(41));
        Optional<Giant> giant = Optional.empty();
        if (stub.orbit() > GIANT_ORBIT && card(star, index, GIANT_MOON, GIANT_MOONS) == 0) {
            int[] g = GIANTS[r.nextInt(GIANTS.length)];
            giant = Optional.of(new Giant(g[0], g[1], Math.round((0.4 + r.nextDouble() * 0.6) * 100) / 100.0));
        }
        return new Sky(moons, ring, star.kind() == Star.Kind.BINARY, giant);
    }

    /** A gas giant as its moons see it. */
    private static Giant giant(StarSystem.Giant g) {
        int[] c = GIANTS[g.look()];
        return new Giant(c[0], c[1], Math.round((0.6 + 0.4 * SystemLayout.unit(SystemLayout.mix(g.seed() + 1))) * 100) / 100.0);
    }

    /** Which of {@link #GIANTS} a giant in a sky is. */
    static int look(Giant g) {
        for (int i = 0; i < GIANTS.length; i++) if (GIANTS[i][0] == g.colour()) return i;
        return 0;
    }

    /** Its weather, from Spore's grid of air by heat: none without air, and one airy planet in four clear. */
    static Weather weather(Star star, int index, Climate climate, PlanetRecipe p) {
        if (p.airless()) return Weather.CLEAR;
        SplittableRandom r = new SplittableRandom(p.seed() ^ 0x5FCB6FAB3AD6FAECL);
        double share = Math.round((0.15 + r.nextDouble() * (Weather.MOST - 0.15)) * 100) / 100.0;
        boolean aurora = climate == Climate.COLD && card(star, index, AURORA, 2, 3) == 0;
        if (card(star, index, CLEAR, CLEAR_SKIES) == 0) return new Weather(WeatherKind.CLEAR, 0, aurora);
        List<WeatherKind> deck = switch (climate) {
            case MOLTEN -> List.of(WeatherKind.ASH);
            case HOT -> List.of(WeatherKind.DUST, WeatherKind.ASH, WeatherKind.THUNDER);
            case MILD -> List.of(WeatherKind.RAIN, WeatherKind.FOG, WeatherKind.THUNDER);
            case COLD -> List.of(WeatherKind.SNOW, WeatherKind.FOG);
        };
        return new Weather(deck.get(card(star, index, WEATHER, deck.size())), share, aurora);
    }

    // ---- planets saved before there were characters ------------------------------------------------------------

    /**
     * The character a planet saved before characters gains when it next opens: the people, day, sky and weather its
     * star would deal it today, fitted to the ground it has. Its hazards, grade, giant and ecology stay as they were
     * ({@link PlanetCharacter#none}'s), and nothing about its ground changes.
     *
     * @param fresh what the star deals the planet in that place today
     */
    public static PlanetCharacter upgrade(PlanetRecipe saved, PlanetCharacter fresh) {
        // A kept planet never gets a standing sun: its colonies were built under a turning one, and a world locked at
        // night would want the dark hazard, which a landed planet is never given.
        Day day = fresh.day().locked() ? Day.HOME_DAY : fresh.day();
        PlanetCharacter c = PlanetCharacter.none(saved.life()).withDay(day).withSky(fresh.sky())
                .withWeather(saved.airless() ? Weather.CLEAR : fresh.weather());
        if (!fresh.tech().peopled() || saved.life().isNone()) return c;
        return people(c, saved, fresh.tech(), fresh.people().map(People::seed).orElse(saved.seed()));
    }

    /** The same character without the places that {@code keep} turns down: the planet is wild if none is left. */
    public static PlanetCharacter without(PlanetCharacter c, java.util.function.Predicate<Place> keep) {
        if (c.people().isEmpty()) return c;
        People p = c.people().get();
        List<Place> left = p.places().stream().filter(keep).toList();
        if (left.size() == p.places().size()) return c;
        if (left.isEmpty()) return c.withPeople(Tech.WILD, Optional.empty());
        // A city world that lost cities is still one people; a nations world left with one nation is a city world.
        Tech t = c.tech() == Tech.NATIONS && left.stream().map(Place::nation).distinct().count() < 2 ? Tech.CITY : c.tech();
        return c.withPeople(t, Optional.of(new People(p.seed(), p.body(), p.coat(), left)));
    }
}
