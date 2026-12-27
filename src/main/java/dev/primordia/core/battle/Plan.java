package dev.primordia.core.battle;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** What a whole army means to do. A {@link Commander} scores the ones it knows and may change its mind. */
public enum Plan {
    WALL_AND_SHOOT("Wall and shoot"),
    TAKE_THE_HILL("Take the hill"),
    HOLD_THE_CROSSING("Hold the crossing"),
    RING("Stand in a ring"),
    PUSH_TOGETHER("Push together"),
    HAMMER_AND_ANVIL("Hammer and anvil"),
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

    /**
     * What a commander is like. Skill sets which plans it knows and how well it judges them, and nothing else: its troops are no better for it.
     *
     * @param boldness 0 careful to 1 rash
     * @param noise    how far off it judges a plan, at most
     */
    public record Nature(double boldness, double noise, Set<Plan> knows) {
        public Nature {
            knows = Set.copyOf(knows);
        }

        public static final Nature RAIDERS = new Nature(0.9, 0.25, EnumSet.of(ALL_FORWARD, LEAVE_TOGETHER));
        /** Wild packs that eat meat, and those that don't. */
        public static final Nature HUNTERS = new Nature(0.8, 0.25, EnumSet.of(ALL_FORWARD, LEAVE_TOGETHER));
        public static final Nature GRAZERS = new Nature(0.1, 0.25, EnumSet.of(RING, LEAVE_TOGETHER));

        private static final Map<Integer, Plan[]> LEARNT = Map.of(
                1, new Plan[]{WALL_AND_SHOOT, PUSH_TOGETHER, ALL_FORWARD, LEAVE_TOGETHER},
                2, new Plan[]{TAKE_THE_HILL},
                3, new Plan[]{HAMMER_AND_ANVIL, HOLD_THE_CROSSING},
                4, new Plan[]{RIDERS_FIRST, RING},
                5, new Plan[]{WEAR_THEM_DOWN});

        /** The commander of a city of this level, 1 to 5, or a player's captains at their best. */
        public static Nature city(int level, double boldness) {
            Set<Plan> known = EnumSet.noneOf(Plan.class);
            LEARNT.forEach((at, plans) -> {
                if (at <= level) known.addAll(Set.of(plans));
            });
            return new Nature(boldness, 0.05 * (5 - Math.max(1, Math.min(5, level))), known);
        }

        /** A player's captains: they know every plan, and take no wild risks with a player's people. They never leave the field by themselves: that is the player's to say. */
        public static Nature player() {
            Nature all = city(5, 0.5);
            Set<Plan> known = EnumSet.copyOf(all.knows);
            known.remove(LEAVE_TOGETHER);
            return new Nature(all.boldness, all.noise, known);
        }
    }
}
