package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Camp.Meeting;
import dev.primordia.core.galaxy.people.PlanetPeople.Bond;
import dev.primordia.core.galaxy.people.PlanetPeople.Tie;
import dev.primordia.core.species.GivenNames;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.tribe.RivalPersonality.Trait;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * The numbers and choices of a planet's people (docs/planet-peoples.md): founding the record, how two camps get on, how
 * a camp meets a ship, and the ranges the game works at. Every number is a starting value.
 */
public final class PeopleRules {
    private PeopleRules() {}

    /** How many a camp starts with, by seed, and the fewest hunger or fighting leave it. */
    public static final int FEWEST = 6, MOST = 14, FLOOR = 3;
    /** Huts and tool racks a camp has (CampPlan's five huts, one rack). */
    public static final int HUTS = 5, TOOLS = 1;
    /** In blocks: a camp is built when a player first comes this near; its ground is held this far from its fire. */
    public static final int BUILD_RANGE = 160, GROUND = 16;
    /** In blocks: no colony may be founded this near a camp. */
    public static final int NO_COLONY = 64;
    /** In blocks: members are real entities only this near a player, and go again past {@link #HIDE}. At most {@link #SHOWN} a camp. */
    public static final int SHOW = 96, HIDE = 112, SHOWN = 12;
    /** In blocks: a ship that comes down this near a camp is met; a camp is seen this near. */
    public static final int SHIP_RANGE = 120, SEEN = 64;
    /** In blocks: a camp fishes when a sea is this near. */
    public static final int FISHING = 60;
    /** Dawns a camp catches up on, at most, when someone comes back to its star. */
    public static final int CATCH_UP = 3;
    /** Seconds without being struck back after which spears stop. */
    public static final int SPEARS_CALM = 60;
    /** What each memory a ship brings weighs. Returning one lifted takes half the grudge back. */
    public static final int FROM_SKY = 10, SPEARS = -5, STOLE_ONE = -20, RETURNED = -STOLE_ONE / 2;

    /** The record for a planet's people, as P1 dealt them, camps or cities; empty when the planet has none. */
    public static Optional<PlanetPeople> found(PlanetRecipe planet) {
        PlanetCharacter c = planet.character();
        Optional<Cities> cities = CityRules.found(planet);
        if (cities.isPresent()) return Optional.of(new PlanetPeople(planet.id().dimension(), c.people().orElseThrow().seed(), -1, List.of(), List.of(), cities));
        if (c.tech() != PlanetCharacter.Tech.TRIBE || c.people().isEmpty()) return Optional.empty();
        PlanetCharacter.People p = c.people().get();
        List<Camp> camps = new ArrayList<>();
        List<String> taken = new ArrayList<>();
        for (int i = 0; i < p.places().size(); i++) {
            PlanetCharacter.Place at = p.places().get(i);
            SplittableRandom r = new SplittableRandom(p.seed() * 31 + i * 0x9E3779B97F4A7C15L);
            String name = GivenNames.pick(planet.id().dimension(), r.nextLong(), taken);
            taken.add(name);
            Trait trait = Trait.values()[r.nextInt(Trait.values().length)];
            int pop = FEWEST + r.nextInt(MOST - FEWEST + 1);
            camps.add(new Camp(i, at.x(), at.z(), at.turn(), name, trait, pop, pop, pop * 2, HUTS, TOOLS, 0, false, 0,
                    List.of(), Map.of(), List.of(), Map.of()));
        }
        return Optional.of(new PlanetPeople(planet.id().dimension(), p.seed(), -1, camps, bonds(camps.size(), p.seed())));
    }

    /**
     * How each two of {@code n} camps get on, by seed: friends one time in three, a feud one in three, wary the rest. A
     * planet with three or more camps has at least one feud.
     */
    public static List<Bond> bonds(int n, long seed) {
        SplittableRandom r = new SplittableRandom(seed ^ 0x5DEECE66DL);
        List<Bond> out = new ArrayList<>();
        boolean feud = false;
        for (int a = 0; a < n; a++)
            for (int b = a + 1; b < n; b++) {
                Tie t = Tie.values()[r.nextInt(3)];
                feud |= t == Tie.FEUD;
                out.add(new Bond(a, b, t));
            }
        if (n >= 3 && !feud) {
            int i = r.nextInt(out.size());
            Bond x = out.get(i);
            out.set(i, new Bond(x.a(), x.b(), Tie.FEUD));
        }
        return out;
    }

    /**
     * How a camp of this temper meets a team's first ship: awe (Curious, Forgiving, Greedy, and Cautious half the
     * time), fear (Austere, Cautious the other half, Stubborn half the time) or spears (Warlike, Proud, Stubborn the
     * other half). Decided by planet, camp and team, so each team gets a first meeting of its own.
     */
    public static Meeting meeting(Trait trait, long seed, int camp, String team) {
        boolean half = (mix(seed * 31 + camp * 0x632BE59BD9B4E019L + team.hashCode()) & 1) == 0;
        return switch (trait) {
            case CURIOUS, FORGIVING, GREEDY -> Meeting.AWE;
            case CAUTIOUS -> half ? Meeting.AWE : Meeting.FEAR;
            case AUSTERE -> Meeting.FEAR;
            case STUBBORN -> half ? Meeting.FEAR : Meeting.SPEARS;
            case WARLIKE, PROUD -> Meeting.SPEARS;
        };
    }

    /** What a first meeting is remembered as, if anything: fear leaves nothing. */
    public static Optional<Memory> memoryOf(Meeting m, long day) {
        return switch (m) {
            case AWE -> Optional.of(new Memory(Memory.FROM_SKY, FROM_SKY, day));
            case SPEARS -> Optional.of(new Memory(Memory.SPEARS, SPEARS, day));
            case FEAR -> Optional.empty();
        };
    }

    /** What a camp has to live on that it can't get everywhere: a sea to fish within {@link #FISHING} blocks, herds to hunt. */
    public record Land(boolean sea, boolean herds) {}

    /** What each camp of a planet has to live on, read from its recipe. */
    public static List<Land> lands(PlanetRecipe planet, PlanetPeople people) {
        Ground ground = new Ground(planet.script());
        boolean herds = !planet.life().isNone();
        List<Land> out = new ArrayList<>();
        for (Camp c : people.camps()) out.add(new Land(planet.sea() && seaNear(planet, ground, c.x(), c.z()), herds));
        return out;
    }

    private static boolean seaNear(PlanetRecipe planet, Ground ground, int x, int z) {
        for (int dx = -FISHING; dx <= FISHING; dx += 10)
            for (int dz = -FISHING; dz <= FISHING; dz += 10)
                if (dx * dx + dz * dz <= FISHING * FISHING && ground.height(x + dx, z + dz) < planet.seaLevel() - 1) return true;
        return false;
    }

    /** Whether a spot is within a camp's held ground. */
    public static boolean held(Camp c, double x, double z) {
        double dx = x - c.x(), dz = z - c.z();
        return dx * dx + dz * dz <= (double) GROUND * GROUND;
    }

    static long mix(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
