package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * Village, town, city (civilization-stage-research.md section 12, "Village, town, city"). Placing the Town Hall makes
 * a village. Each size has a gate; the size shown is the largest whose gate is met.
 *
 * @param rings plot rings out from the square in each quarter ({@link CityPlan}): a village has the frame lots, a
 *              town and a city the whole plan
 */
public enum CitySize {
    VILLAGE("Village", 0, 0, 0, 0, 2),
    TOWN("Town", 2, 24, 3, 0, 4),
    CITY("City", 4, 40, 4, 1, 4);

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
        if (s.landmarks() < landmarks) out.add(landmarks + " landmark (" + s.landmarks() + ")");
        return out;
    }

    public static CitySize of(State s) {
        CitySize best = VILLAGE;
        for (CitySize c : values()) if (c.blockers(s).isEmpty()) best = c;
        return best;
    }

    /** The next size up, or this one at the top. */
    public CitySize next() {
        return this == CITY ? CITY : values()[ordinal() + 1];
    }
}
