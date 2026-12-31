package dev.primordia.core.voyage;

import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The goals of the Voyage stage, one for each beat, each a town's: sell a first load of spice, make a friend and
 * raise a world to Settled, hold four stars, rekindle the Kiln, and last, wake five of the Gloam's worlds. A town never goes back a beat, whatever it loses, and
 * one that has met a later goal is past the earlier ones. Also which stars count as a town's, and which jobs help the
 * goal it is on. Pure.
 */
public final class Beats {
    private Beats() {}

    /** Stars to hold for the third goal. */
    public static final int STARS = 4;
    /** A job worth at least this much standing brings its giver closer: it helps where the goal needs a friend. */
    public static final int WARMS = 6;
    /** What raising one of the town's own worlds to Sheltered or Settled pays, until the balance of the stage says. */
    public static final int SHELTER_PAY = 1_000, SETTLE_PAY = 1_500;

    /** The ids are saved. */
    public enum Beat {
        COLONY("colony"), NEIGHBOURS("neighbours"), EMPIRE("empire"), CROSSING("crossing"), WAKING("waking");

        public final String id;

        Beat(String id) {
            this.id = id;
        }

        public static Optional<Beat> byId(String id) {
            for (Beat b : values()) if (b.id.equals(id)) return Optional.of(b);
            return Optional.empty();
        }

        public Beat or(Beat o) {
            return compareTo(o) >= 0 ? this : o;
        }
    }

    /**
     * How a town stands by the four goals now.
     *
     * @param sold     it has sold a load of spice
     * @param friend   an empire is Friendly with it or better, and not at war
     * @param standing its best standing with any empire it is not at war with
     * @param best     the level of the best world it has a colony on; Barren with none
     * @param stars    the stars that count as its own ({@link #STARS})
     * @param spices   the spices its colonies' worlds give
     * @param bare     the name of a Barren world of its whose star would count at Sheltered, or ""
     * @param ally     the name of an ally it has no embassy with, or ""
     * @param lit      it has lit the Kiln and holds the Kindling
     * @param woken    worlds in the Gloam's space it has woken ({@link Kindling#WAKE})
     * @param living   every Living world there counts for it now ({@link Kindling#livingCount})
     */
    public record Now(boolean sold, boolean friend, int standing, TerraRules.Stage best, int stars, Set<String> spices, String bare, String ally,
                      boolean lit, int woken, boolean living) {
        public static final Now NOTHING = new Now(false, false, 0, TerraRules.Stage.BARREN, 0, Set.of(), "", "", false, 0, false);

        public boolean settled() {
            return best.compareTo(TerraRules.Stage.SETTLED) >= 0;
        }
    }

    /** The beat a town is on, having once been on {@code kept}. */
    public static Beat reached(Now n, Beat kept) {
        return kept.or(n.lit() ? Beat.WAKING : n.stars() >= STARS ? Beat.CROSSING : n.friend() && n.settled() ? Beat.EMPIRE : n.sold() ? Beat.NEIGHBOURS : Beat.COLONY);
    }

    /** The pinned line of a beat. */
    public static Goal goal(Beat b, Now n) {
        return switch (b) {
            case COLONY -> new Goal("Goal 1 of 5: sell your first load of spice", n.sold() ? 1 : 0, 1);
            case NEIGHBOURS -> new Goal("Goal 2 of 5: be Friendly with one empire and raise one world to Settled", (n.friend() ? 1 : 0) + (n.settled() ? 1 : 0), 2);
            case EMPIRE -> new Goal("Goal 3 of 5: hold four stars", Math.min(STARS, n.stars()), STARS);
            case CROSSING -> new Goal("Goal 4 of 5: cross the Gloam's space to the Kiln and rekindle it", 0, 1);
            case WAKING -> new Goal("Last goal: wake five worlds in the Gloam's space with the Kindling", Math.min(Kindling.WAKE, n.woken()), Kindling.WAKE);
        };
    }

    // ---- stars ------------------------------------------------------------------------------------------------

    /** A colony, as the count of stars sees it: its star's address, its town, its world's level and the day it was founded. */
    public record Colony(int star, UUID town, TerraRules.Stage stage, long founded) {}

    /** Whose star each is by its colonies: the town with the most developed world there, and of two alike the first to come. */
    public static Map<Integer, UUID> settled(Collection<Colony> colonies) {
        Map<Integer, Colony> first = new HashMap<>();
        for (Colony c : colonies) {
            if (c.stage().compareTo(TerraRules.Stage.SHELTERED) < 0) continue;
            first.merge(c.star(), c, (a, b) -> {
                int by = a.stage().compareTo(b.stage());
                return by > 0 || by == 0 && a.founded() <= b.founded() ? a : b;
            });
        }
        Map<Integer, UUID> out = new HashMap<>();
        first.forEach((star, c) -> out.put(star, c.town()));
        return out;
    }

    // ---- jobs that help ---------------------------------------------------------------------------------------

    /**
     * Who offers a job, as the goals see them.
     *
     * @param town   the town itself, no empire
     * @param friend Friendly with the town or better
     * @param allied an ally of the town
     */
    public record Giver(boolean town, boolean friend, boolean allied) {}

    /** The level the town's own best hope should be raised to for its goal, if raising one would help. */
    public static Optional<TerraRules.Stage> raiseTo(Beat b, Now n) {
        return switch (b) {
            case NEIGHBOURS -> n.settled() ? Optional.empty() : Optional.of(TerraRules.Stage.SETTLED);
            case EMPIRE -> n.stars() >= STARS ? Optional.empty() : Optional.of(TerraRules.Stage.SHELTERED);
            case COLONY, CROSSING, WAKING -> Optional.empty();
        };
    }

    /**
     * Whether doing this job brings the town nearer the goal of its beat.
     *
     * @param core the id of the empire round the Kiln, or ""
     */
    public static boolean helps(Beat b, Now n, Giver g, EmpireJob j, String core) {
        boolean warms = !g.town() && j.standing() >= WARMS;
        boolean meets = g.town() && j.kind() == EmpireJob.Kind.CONTACT;
        return switch (b) {
            // Handing over a load for pay is a sale.
            case COLONY -> j.kind() == EmpireJob.Kind.DELIVER && (n.spices().isEmpty() || n.spices().contains(j.target()));
            case NEIGHBOURS -> !n.settled() && j.raisesOwn() || !n.friend() && (warms || meets);
            // A star to settle, or a giver on the way to being an ally.
            case EMPIRE -> j.raisesOwn() || j.kind() == EmpireJob.Kind.CHART || meets || warms && !g.allied();
            // Stars and allies earn the drive, allies lend ships, and the Gloam beaten are fewer.
            case CROSSING -> j.kind() == EmpireJob.Kind.CHART || meets || warms && !g.allied() || fights(j, core);
            // The drive is earned and the way is free.
            case WAKING -> warms && !g.allied() || fights(j, core);
        };
    }

    /** A job against the empire round the Kiln. */
    private static boolean fights(EmpireJob j, String core) {
        return (j.kind() == EmpireJob.Kind.DEFEND || j.kind() == EmpireJob.Kind.STRIKE) && !core.isEmpty() && j.target().endsWith("|" + core);
    }
}
