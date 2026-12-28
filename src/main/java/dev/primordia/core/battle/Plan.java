package dev.primordia.core.battle;

import java.util.EnumSet;
import java.util.Set;

/** What a whole army means to do. A {@link Commander} scores the ones it knows and may change its mind. */
public enum Plan {
    WALL_AND_SHOOT("Wall and shoot"),
    TAKE_THE_HILL("Take the hill"),
    HOLD_THE_CROSSING("Hold the crossing"),
    RING("Stand in a ring"),
    PUSH_TOGETHER("Push together"),
    RIDERS_FIRST("Riders first"),
    WEAR_THEM_DOWN("Wear them down"),
    ALL_FORWARD("All forward"),
    LEAVE_TOGETHER("Leave together");

    public final String displayName;

    Plan(String displayName) {
        this.displayName = displayName;
    }

    /** Whether it waits for the enemy rather than going to them. */
    public boolean waits() {
        return switch (this) {
            case WALL_AND_SHOOT, TAKE_THE_HILL, HOLD_THE_CROSSING, RING -> true;
            default -> false;
        };
    }

    /** Whether an army of this sort may think of it: only who was attacked waits, and only who attacked wears them down or leaves again. So two armies never wait for each other. */
    public boolean openTo(boolean attacks) {
        return waits() ? !attacks : attacks || this != WEAR_THEM_DOWN && this != LEAVE_TOGETHER;
    }

    /** What a commander is like: which plans it knows, and nothing else. Its troops are no better for its skill. */
    public record Nature(Set<Plan> knows) {
        public Nature {
            knows = Set.copyOf(knows);
        }

        /** Raiders and wild packs know nothing but to run at them. */
        public static final Nature RAIDERS = city(1);

        /** The commander of a city of this level, 1 to 5. */
        public static Nature city(int level) {
            Set<Plan> known = EnumSet.of(ALL_FORWARD);
            if (level >= 2) known.addAll(Set.of(PUSH_TOGETHER, TAKE_THE_HILL, WALL_AND_SHOOT, WEAR_THEM_DOWN));
            if (level >= 4) known.addAll(Set.of(RIDERS_FIRST, RING, HOLD_THE_CROSSING, LEAVE_TOGETHER));
            return new Nature(known);
        }

        /** Whether this is the commander of a strong city, level 4 or 5, who knows every plan. */
        public boolean masters() {
            return knows.contains(HOLD_THE_CROSSING);
        }

        /** A player's captains: they know every plan, and never leave the field by themselves, which is the player's to say. */
        public static Nature player() {
            Set<Plan> known = EnumSet.copyOf(city(5).knows);
            known.remove(LEAVE_TOGETHER);
            return new Nature(known);
        }
    }
}
