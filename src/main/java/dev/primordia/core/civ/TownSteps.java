package dev.primordia.core.civ;

import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.ArrayList;
import java.util.List;

/**
 * The town's goals on the HUD goal tracker: exactly one next thing to do, as research section 9.2 asks ("there is
 * always exactly one next goal on the existing goal tracker"). The order follows the first hour (section 9.3): fill
 * the Town Chest, ring the bell for level 1, then each day's intake. Later steps (the house, the bell, the first Claim Post) join as they ship.
 */
public final class TownSteps {
    private TownSteps() {}

    /** Materials for the first house (section 9.4: a house costs 30 materials), the first chest goal. */
    public static final int FIRST_HOUSE_MATERIALS = 30;

    /**
     * What the tracker needs to know about a town.
     *
     * @param starving       the citizens couldn't eat in full last dusk
     * @param materials      materials in the stockpile
     * @param materialsToday materials the Town Chests took in today, of {@code materialsCap}
     */
    public record State(boolean starving, int citizens, long materials, int materialsToday, int materialsCap, int level) {
        public State(boolean starving, int citizens, long materials, int materialsToday, int materialsCap) {
            this(starving, citizens, materials, materialsToday, materialsCap, 1);
        }
    }

    public static List<Goal> goals(State s) {
        List<Goal> out = new ArrayList<>(firstHour(s));
        if (out.isEmpty()) intake(s).ifPresent(out::add);
        return out.isEmpty() ? out : List.of(out.get(0));
    }

    /** The first hour, one step at a time: food if they went hungry, the first chest, then the bell for level 1. */
    public static List<Goal> firstHour(State s) {
        if (s.starving()) return List.of(new Goal("Feed your citizens: put food in a Town Chest", 0, 0));
        if (s.materials() < FIRST_HOUSE_MATERIALS)
            return List.of(new Goal("Fill a Town Chest: materials for your first house", (int) s.materials(), FIRST_HOUSE_MATERIALS));
        if (s.level() == 0) return List.of(new Goal("Ring the Town Hall's bell: carry 16 logs for level 1", 0, 0));
        return List.of();
    }

    /** The daily chore once the first hour is done: today's Town Chest intake, until it is full. */
    public static java.util.Optional<Goal> intake(State s) {
        if (s.materials() < FIRST_HOUSE_MATERIALS || s.level() == 0) return java.util.Optional.empty();
        return s.materialsCap() > 0 && s.materialsToday() < s.materialsCap()
                ? java.util.Optional.of(new Goal("Fill today's Town Chest intake", s.materialsToday(), s.materialsCap())) : java.util.Optional.empty();
    }
}
