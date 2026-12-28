package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * Village, town, city (civilization-stage-research.md section 12, "Village, town, city"). Placing the Town Hall makes
 * a village. Each size has a gate; the size shown is the largest whose gate is met.
 *
 * <p>A Great City is for a player's own town only: a ring of wards outside the old wall, and a new wall round those.
 * Rival cities and the cities of other planets stop at {@link #CITY}, which is why {@link #of} does too. A town grows
 * into it once and stays one ({@code Town.great}), so its outer wards never fall outside the plan again. A Great City
 * grows into a Capital the same way.
 *
 * @param rings plot rings out from the square in each quarter ({@link CityPlan}): a village has the frame lots, a
 *              town and a city the wards round them, a Great City a second round of wards, a Capital a third and a fourth
 */
public enum CitySize {
    VILLAGE("Village", 0, 0, 0, 0, 2),
    TOWN("Town", 2, 24, 3, 0, 4),
    CITY("City", 4, 40, 4, 1, 4),
    GREAT_CITY("Great City", 5, 80, 4, 2, 6),
    /** No size of town at all: a fort of a rival civilization ({@link CastlePlan}). It never grows into anything else, and no town is one. */
    CASTLE("Castle", 0, 0, 0, 0, 2),
    /** A player's own town at its largest, two rounds of wards wider than a Great City. It comes after the castle because saved cities go by a size's place in this list. */
    CAPITAL("Capital", 5, 120, 4, 4, 10);

    /** The sizes a town or a city can be, smallest first: every one but {@link #CASTLE}. */
    public static final List<CitySize> TOWNS = List.of(VILLAGE, TOWN, CITY, GREAT_CITY, CAPITAL);

    public final String displayName;
    public final int level, citizens, districts, landmarks, rings;

    CitySize(String displayName, int level, int citizens, int districts, int landmarks, int rings) {
        this.displayName = displayName;
        this.level = level;
        this.citizens = citizens;
        this.districts = districts;
        this.landmarks = landmarks;
        this.rings = rings;
    }

    /** What the gate looks at. */
    public record State(int level, int citizens, int districts, int landmarks) {}

    /** Why a town of this state isn't this size yet, one line each; empty when it is (or is bigger). */
    public List<String> blockers(State s) {
        List<String> out = new ArrayList<>();
        if (s.level() < level) out.add("Town level " + level + " (" + s.level() + ")");
        if (s.citizens() < citizens) out.add(citizens + " citizens (" + s.citizens() + ")");
        if (s.districts() < districts) out.add(districts + " districts (" + s.districts() + ")");
        if (s.landmarks() < landmarks) out.add(landmarks + (landmarks == 1 ? " landmark (" : " landmarks (") + s.landmarks() + ")");
        return out;
    }

    /** The size any city can have by its state: up to {@link #CITY}. */
    public static CitySize of(State s) {
        CitySize best = VILLAGE;
        for (CitySize c : TOWNS) if (!c.ownOnly() && c.blockers(s).isEmpty()) best = c;
        return best;
    }

    /** The citizens that count for a town's size: its townsfolk, and with its own troops as many as the size it {@code was} asks for. All of them when that isn't known yet. */
    public static int counted(int townsfolk, int withTroops, java.util.Optional<CitySize> was) {
        return was.map(s -> Math.max(townsfolk, Math.min(withTroops, s.citizens))).orElse(withTroops);
    }

    /** Whether only a player's own town can be this large. It grows into it once and stays so. */
    public boolean ownOnly() {
        return this == GREAT_CITY || this == CAPITAL;
    }

    /** Whether this is {@code size} or bigger. A castle stands in stone as a city does, so it passes for one. */
    public boolean atLeast(CitySize size) {
        return ordinal() >= size.ordinal();
    }

    /** The next size up for a player's town, or this one at the top. */
    public CitySize next() {
        int at = TOWNS.indexOf(this);
        return at < 0 || at == TOWNS.size() - 1 ? this : TOWNS.get(at + 1);
    }
}
