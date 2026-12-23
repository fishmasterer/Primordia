package dev.primordia.core.galaxy;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.Temperament;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * An empire that began in this world: a planet's people who reached space (docs/planet-peoples.md, "Reaching space").
 * Unlike the ones {@link EmpireGen} makes from the seed, it is kept in the save, and never moves or changes after.
 *
 * @param planet the dimension id of the planet its people come from; there is one empire for each at most
 * @param name   shown everywhere ("the Sarveth Archive")
 * @param trait  a {@link Temperament} id
 * @param colour its nation's colour, as RRGGBB
 * @param craves a {@link Spice} id
 * @param home   the address of its home star
 * @param raised the side of the town whose Monolith brought them there, or "" for one that got there alone
 * @param day    the day it began
 */
public record YoungEmpire(String planet, String name, String trait, int colour, String craves, int home, String raised, long day) {
    /** Ids of young empires are this and their planet's star and number. */
    public static final String ID = "primordia:young_";

    public String id() {
        return id(planet);
    }

    /** The id of the empire a planet's people would have. */
    public static String id(String planet) {
        return ID + planet.substring(planet.indexOf(':') + 1).replaceAll("[^a-z0-9_.-]", "_");
    }

    public static boolean is(String empireId) {
        return empireId.startsWith(ID);
    }

    public EmpireGen.Realm realm() {
        Empire e = new Empire(name, trait, colour, "", craves, List.of(), 0, Temperament.of(trait).blurb());
        return new EmpireGen.Realm(id(), e, home, List.of(home), planet.hashCode() | 1L);
    }

    /** How a nation of this trait deals with others once it is in space. */
    public static String temperament(RivalTrait t) {
        return switch (t) {
            case MARTIAL -> "warlike";
            case MERCHANT -> "trader";
            case DEVOUT -> "devout";
            case BUILDER -> "builder";
            case HERMIT -> "scholar";
        };
    }

    /**
     * A new empire of a planet's people.
     *
     * @param people the seed its people are made from
     * @param city   the city the ship left from: the empire is called after it
     * @param names  the names other empires have
     */
    public static YoungEmpire of(String planet, long people, String city, RivalTrait nation, int colour, int home, String raised, long day, Set<String> names) {
        SplittableRandom r = new SplittableRandom(people ^ 0x59E1C6B1D2F3A407L);
        String trait = temperament(nation);
        List<String> titles = new java.util.ArrayList<>(Temperament.of(trait).titles());
        if (titles.isEmpty()) titles.add("Empire");
        java.util.Collections.shuffle(titles, new Random(r.nextLong()));
        String craves = Spice.values()[r.nextInt(Spice.values().length)].id;
        String name = titles.stream().map(t -> "the " + city + " " + t).filter(n -> !names.contains(n)).findFirst().orElse("the New " + city + " " + titles.get(0));
        return new YoungEmpire(planet, name, trait, colour, craves, home, raised, day);
    }

    /**
     * Its home star: the one its planet goes round if an empire may hold that and nobody does, else the nearest such
     * star to it with planets. Empty when the galaxy has none left.
     *
     * @param taken the stars somebody holds or has a colony at
     */
    public static Optional<Integer> home(Galaxy g, int from, Set<Integer> taken) {
        Star at = g.star(from).orElse(g.home());
        if (EmpireGen.holdable(g, at) && !taken.contains(at.address())) return Optional.of(at.address());
        return g.stars().stream().filter(s -> EmpireGen.holdable(g, s) && !taken.contains(s.address()) && !s.planets().isEmpty())
                .min(Comparator.comparingDouble((Star s) -> s.distance(at)).thenComparingInt(Star::address)).map(Star::address);
    }
}
