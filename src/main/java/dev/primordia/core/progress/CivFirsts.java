package dev.primordia.core.progress;

import dev.primordia.core.field.FieldLand;

import java.util.Set;
import java.util.UUID;

/**
 * What Civilization pays a creature in DNA: only for firsts, so there is nothing to farm. Each city won ({@link #CITIES} of
 * them), the first lord beaten, and the first battle won on each kind of land. In all it is about three fifths of what the stage
 * asks for in training its people (3,150, until bodies for jobs took its place). Kept as keys on the player beside those of {@link BodyGrowth}. Starting values, not playtested.
 */
public final class CivFirsts {
    private CivFirsts() {}

    /** DNA for a city, and how many pay: a town's own seven and a few of the conquest's, which has over fifty. */
    public static final int CITY_DNA = 120, CITIES = 10;
    /** DNA for the first lord whose army was beaten. */
    public static final int LORD_DNA = 200;
    /** DNA for the first battle won on a kind of land. */
    public static final int LAND_DNA = 60;
    /** All there is. */
    public static final int ALL = CITY_DNA * CITIES + LORD_DNA + LAND_DNA * FieldLand.values().length;

    public static final String LORD = "first:lord";
    private static final String CITY = "first:city:";

    public static String city(UUID city) { return CITY + city; }

    public static String land(FieldLand land) { return "first:land:" + land.id(); }

    /** DNA for this key, for a player with those they have; 0 if they had it before. */
    public static int pays(Set<String> had, String key) {
        if (had.contains(key)) return 0;
        if (key.startsWith(CITY)) return had.stream().filter(k -> k.startsWith(CITY)).count() < CITIES ? CITY_DNA : 0;
        return key.equals(LORD) ? LORD_DNA : LAND_DNA;
    }
}
