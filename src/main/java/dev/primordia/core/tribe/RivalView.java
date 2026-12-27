package dev.primordia.core.tribe;

import dev.primordia.core.tribe.RivalRules.Mood;
import dev.primordia.core.tribe.RivalTribe.Route;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What the Totem screens and HUD show for one rival: plain values only, so the client needs no rival logic.
 *
 * @param route    the route won by, or the one furthest along (empty if none started)
 * @param progress progress on {@code route}, out of {@code target}
 * @param trait    its fixed trait, readable from its body
 * @param hidden   its hidden trait, once the player has dealt with it
 */
public record RivalView(String name, int colour, Mood mood, Optional<Route> route, int progress, int target,
                        boolean won, int members, String trait, Optional<String> hidden, int meter) {

    public static RivalView of(RivalTribe r, int meter) {
        // A raid under way shows its two steps; else the one meter, as far as it is up.
        boolean raid = r.wonBy().map(Route.RAID::equals).orElse(r.raidSteps() > 0);
        Optional<Route> route = raid ? Optional.of(Route.RAID) : r.won() ? r.wonBy() : meter > 0 ? Optional.of(r.peaceRoute()) : Optional.empty();
        int p = raid ? r.raidSteps() : r.won() ? RivalWants.JOIN : RivalWants.along(meter), t = raid ? RivalTribe.RAID_STEPS : route.isPresent() ? RivalWants.JOIN : 0;
        RivalPersonality pers = r.personality();
        return new RivalView(r.name(), r.colour(), RivalRules.mood(meter), route, p, t, r.won(), r.members(),
                pers.fixed().label, r.hiddenKnown() ? Optional.of(pers.hidden().label) : Optional.empty(), meter);
    }

    /**
     * The whole board for a tribe: one view per rival, the won count against the total and against the wins the town
     * needs ({@link RivalsConfig#winsNeeded}), and the most members the tribe has had, for the goal line.
     */
    public record Board(List<RivalView> rivals, int won, int total, int needed, int peak) {
        public Board(List<RivalView> rivals, int won, int total, int peak) {
            this(rivals, won, total, total, peak);
        }

        /** Enough rivals won for the town (all of them under the old rule). */
        public boolean rivalsWon() { return needed > 0 && won >= needed; }

        /**
         * "Ready to found a town": enough rivals won and the tribe has reached {@link TribeRules#TOWN_MEMBERS} members at
         * least once (the 14 latches, so losing a member afterwards does not undo it).
         */
        public boolean readyForTown() { return rivalsWon() && peak >= TribeRules.TOWN_MEMBERS; }
    }

    /**
     * Builds the board. {@code meters} gives the ledger meter for each rival, in the same order; {@code peak} is the
     * tribe's {@link Tribe#peak}.
     */
    public static Board board(List<RivalTribe> rivals, List<Integer> meters, RivalsConfig config, int peak) {
        List<RivalView> out = new ArrayList<>(rivals.size());
        int won = 0;
        for (int i = 0; i < rivals.size(); i++) {
            RivalTribe r = rivals.get(i);
            out.add(of(r, i < meters.size() ? meters.get(i) : 0));
            if (r.won()) won++;
        }
        return new Board(List.copyOf(out), won, config.count(), config.winsNeeded(), peak);
    }

    /** How each rival was won, for Civilization's starting style (Spore set the next archetype this way). */
    public static Map<Route, Integer> routesRecord(List<RivalTribe> rivals) {
        Map<Route, Integer> m = new EnumMap<>(Route.class);
        for (RivalTribe r : rivals) r.wonBy().ifPresent(route -> m.merge(route, 1, Integer::sum));
        return m;
    }
}
