package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Voyage stage's guidance, as {@link dev.primordia.core.civ.CivGuide} is the town's: the goal of the
 * town's beat ({@link Beats}) in one pinned line, and under it the next few things to do for it. Everything counts for
 * the team: a step one teammate has done is done for all, so a crew reads the same road. What feeds no goal (surveys,
 * Waymarks, relics, badges) is a side activity and gets no line. Pure. See {@code docs/guidance.md}.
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
     * @param beat        the beat their town is on
     * @param now         how their town stands by the goals
     * @param done        this player has finished the stage: the galaxy is theirs to play in
     */
    public record State(boolean pad, boolean ship, boolean lens, int drive, int landed, int surveyed, int outposts, int empiresMet, int spiceSold,
                        int jobsDone, int charted, int stars, Rift rift, int kindling, int rank, Beats.Beat beat, Beats.Now now, boolean done) {}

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

    /** The pinned line: the goal of the town's beat. Empty before the pad, and once the stage is finished. */
    public static Optional<Goal> stageGoal(State s) {
        if (s.done() || !s.pad()) return Optional.empty();
        return Optional.of(Beats.goal(s.beat(), s.now()));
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
        Beats.Now n = s.now();
        switch (s.beat()) {
            case COLONY -> {
                if (s.landed() == 0) out.add(new Goal("Land on a planet: at the helm, open the galaxy map and pick one", 0, 1));
                else if (s.outposts() == 0) out.add(FOUND);
                if (s.empiresMet() == 0) out.add(new Goal(meetEmpire(s.drive()), 0, 1));
                out.add(new Goal("Load your colony's spice into your ship and sell it to an envoy at a Trade Post", 0, 1));
            }
            case NEIGHBOURS -> {
                if (s.empiresMet() == 0) out.add(new Goal(meetEmpire(s.drive()), 0, 1));
                else if (!n.friend()) out.add(new Goal("Get an empire to Friendly: do its jobs, bring gifts and sell it spice",
                        Math.max(0, Math.min(FRIENDLY, n.standing())), FRIENDLY));
                if (s.outposts() == 0) out.add(FOUND);
                else if (!n.settled()) out.add(new Goal("Raise a colony's world to Settled: its climate, then plants and animals", n.best().ordinal(), TerraRules.Stage.SETTLED.ordinal()));
                if (s.charted() == 0) out.add(firstWarp(s));
            }
            case EMPIRE -> {
                if (!n.bare().isEmpty()) out.add(new Goal("Raise " + n.bare() + " to Sheltered: then its star is yours", 0, 1));
                if (!n.ally().isEmpty()) out.add(new Goal("Open an embassy with " + n.ally() + ": then their home star counts too", 0, 1));
                if (s.charted() == 0) out.add(firstWarp(s));
                else if (n.bare().isEmpty()) out.add(new Goal("Found a colony at another star and raise its world to Sheltered", 0, 1));
                out.add(new Goal("Or buy a star: sign a trade pact, and make an offer when its bar is full", 0, 1));
            }
            case CROSSING -> out.add(toTheKiln(s));
            case WAKING -> {
                if (s.kindling() > 0 || !n.living()) out.add(new Goal("Fly to a planet of one of the Gloam's stars and use the Kindling over it", 0, 1));
                if (n.living()) out.add(new Goal("Raise a planet of the Gloam's stars to Living: every Living one counts now", 0, 1));
            }
        }
        // The drive is the only lock: whoever has it may go, whatever the beat.
        if (s.rift() == Rift.FITTED && s.beat().compareTo(Beats.Beat.CROSSING) < 0) {
            while (out.size() >= MAX_STEPS) out.remove(out.size() - 1);
            out.add(toTheKiln(s));
        }
        return out.size() > MAX_STEPS ? List.copyOf(out.subList(0, MAX_STEPS)) : out;
    }

    private static final Goal FOUND = new Goal("Found an outpost: craft an Outpost Kit and use it on a planet", 0, 1);
    private static final int FRIENDLY = dev.primordia.core.social.Reputation.Band.FRIENDLY.floor();

    private static Goal firstWarp(State s) {
        return new Goal(s.drive() < 2 ? FAR_DRIVE : "Warp to a dim star to chart it", 0, 1);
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

    /** What there is to do once the stage is finished: as in Spore, the galaxy stays open and the forge's gift is for using. */
    static List<Goal> after(State s) {
        List<Goal> out = new ArrayList<>();
        if (s.kindling() > 0) out.add(new Goal("Wake worlds: use the Kindling over a planet", Kindling.CHARGES - s.kindling(), Kindling.CHARGES));
        if (s.drive() < DriveRange.MAX_LEVEL) out.add(new Goal("Fly further: earn the Heart drive", 0, 1));
        if (s.rank() < Ranks.MAX) out.add(new Goal("Rise to pilot rank " + (s.rank() + 1) + ": earn badges", s.rank(), Ranks.MAX));
        return out;
    }
}
