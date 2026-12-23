package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Voyage stage's guidance, as {@link dev.primordia.core.civ.CivGuide} is the town's: the whole stage in one pinned
 * line (the Kiln), and under it the next few things a new pilot hasn't done yet, in the
 * order the stage teaches them. Everything counts for the team: a step one teammate has done is done for all, so a
 * crew reads the same road. On a planet with life, the planet's own firsts take over the tracker (in {@code Voyage}).
 * Pure.
 *
 * <p>Steps that wait on features still landing (sick planets, more empire jobs, wild events) get a line here when
 * they merge; see {@code docs/guidance.md}.
 */
public final class VoyageGuide {
    private VoyageGuide() {}

    /** At most this many next steps at once. */
    public static final int MAX_STEPS = 3;

    /** How far a pilot is toward the Rift drive ({@link DriveLicences}). At war with every empire, nobody will sell it. */
    public enum Rift { FAR, ON_SALE, AT_WAR, LICENSED, FITTED }

    /**
     * What the guide needs to know, counted for the whole team.
     *
     * @param pad         the town has a Launch Pad
     * @param ship        the player has a ship made (not only a record)
     * @param lens        the player has a Survey Lens, or the team has surveyed with one
     * @param drive       the level of the ship's drive: 1 never leaves the home star
     * @param landed      planets landed on
     * @param surveyed    species surveyed
     * @param outposts    colonies the town has founded
     * @param empiresMet  empires the team has met
     * @param spiceSold   lots of spice sold
     * @param jobsDone    empire or town jobs finished
     * @param charted     stars charted
     * @param stars       stars this pilot has charted themselves, which is what puts a drive on sale to them
     * @param rift        how far they are toward the drive the heart of the galaxy opens to
     * @param kindling    uses of the Kindling they have left
     * @param rank        their pilot rank
     * @param done        the Kiln is rekindled for this player: the galaxy is theirs to play in
     */
    public record State(boolean pad, boolean ship, boolean lens, int drive, int landed, int surveyed, int outposts, int empiresMet, int spiceSold,
                        int jobsDone, int charted, int stars, Rift rift, int kindling, int rank, boolean done) {}

    /**
     * A sick planet the team must cure: it goes above every other step, wherever the pilot is.
     *
     * @param planet    its name
     * @param destroyed sick creatures destroyed so far, of {@code need}
     * @param daysLeft  online days left before the species is lost
     */
    public record Sick(String planet, int destroyed, int need, int daysLeft) {}

    /** The line for a sick planet: what to do, how far along, and how long is left. */
    public static Goal sickStep(Sick s) {
        String days = s.daysLeft() == 1 ? "1 day left" : s.daysLeft() + " days left";
        return new Goal("Cure " + s.planet() + ": destroy its sick creatures with ship weapons (" + days + ")", s.destroyed(), Math.max(1, s.need()));
    }

    /** The pinned line: the point of the stage. Empty before the pad, and once the Kiln is lit. */
    public static Optional<Goal> stageGoal(State s) {
        if (s.done() || !s.pad()) return Optional.empty();
        return Optional.of(new Goal("Goal: reach the Kiln at the heart of the galaxy and rekindle it", 0, 1));
    }

    /** How a pilot gets past their own star. */
    public static final String FAR_DRIVE = "Fit a Far drive in the Shipyard: land on two of your home star's planets to learn it";

    /** Where the first empire is: their envoy on Hush is by home, and their stars are past a first drive. */
    public static String meetEmpire(int drive) {
        return drive < 2 ? "Meet an empire: visit the envoy at the Trade Post on Hush"
                : "Meet an empire: visit the envoy on Hush, or hail one from the galaxy map at its star";
    }

    /** The next steps, first things first. */
    public static List<Goal> steps(State s) {
        List<Goal> out = new ArrayList<>();
        if (!s.pad()) {
            out.add(new Goal("Craft a Launch Pad from your Star Core and place it in your town", 0, 1));
            return out;
        }
        if (!s.ship()) {
            out.add(new Goal("Make your ship: use the Launch Pad", 0, 1));
            return out;
        }
        if (s.done()) return after(s);
        if (s.landed() == 0) out.add(new Goal("Land on a planet: at the helm, open the galaxy map and pick one", 0, 1));
        if (s.surveyed() == 0) out.add(new Goal(s.lens() ? "Survey a planet's creature: look at it and use the Survey Lens"
                : "Craft a Survey Lens: a spyglass, an amethyst shard and 3 copper ingots", 0, 1));
        if (s.landed() > 0 && s.outposts() == 0) out.add(new Goal("Found an outpost: craft an Outpost Kit and use it on a planet", 0, 1));
        if (s.empiresMet() == 0) out.add(new Goal(meetEmpire(s.drive()), 0, 1));
        if (s.spiceSold() == 0) out.add(new Goal("Sell spice to an envoy at a Trade Post", 0, 1));
        if (s.empiresMet() > 0 && s.jobsDone() == 0) out.add(new Goal("Do a job for an empire: Jobs, when you hail it", 0, 1));
        if (s.charted() == 0) out.add(new Goal(s.drive() < 2 ? FAR_DRIVE : "Warp to a dim star to chart it", 0, 1));
        out.add(toTheKiln(s));
        return out.size() > MAX_STEPS ? List.copyOf(out.subList(0, MAX_STEPS)) : out;
    }

    /** The road to the heart of the galaxy: earn the Rift drive, fit it, go. */
    static Goal toTheKiln(State s) {
        DriveLicences.Licence rift = DriveLicences.RIFT;
        return switch (s.rift()) {
            case FAR -> new Goal("Earn a Rift drive to reach the Kiln: chart " + rift.stars() + " stars, or ally with an empire", Math.min(s.stars(), rift.stars()), rift.stars());
            case ON_SALE -> new Goal("Buy the Rift drive's licence: hail an empire at its star and see its Shipyard", 0, 1);
            case AT_WAR -> new Goal("Earn a Rift drive: make peace with an empire that will sell it, or chart 100 stars", Math.min(s.stars(), 100), 100);
            case LICENSED -> new Goal("Fit a Rift drive in the Shipyard: the heart of the galaxy opens to nothing weaker", 0, 1);
            case FITTED -> new Goal("Rekindle the Kiln: warp star by star through the Gloam's space to the centre", 0, 1);
        };
    }

    /** What there is to do once the Kiln burns: as in Spore, the galaxy stays open and the forge's gift is for using. */
    static List<Goal> after(State s) {
        List<Goal> out = new ArrayList<>();
        if (s.kindling() > 0) out.add(new Goal("Wake worlds: use the Kindling over a planet", Kindling.CHARGES - s.kindling(), Kindling.CHARGES));
        if (s.drive() < DriveRange.MAX_LEVEL) out.add(new Goal("Fly further: earn the Heart drive", 0, 1));
        if (s.rank() < Ranks.MAX) out.add(new Goal("Rise to pilot rank " + (s.rank() + 1) + ": earn badges", s.rank(), Ranks.MAX));
        return out;
    }
}
