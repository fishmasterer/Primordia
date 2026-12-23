package dev.primordia.core.journal;

import dev.primordia.core.journal.InstinctPrompts.Prompt;

import java.util.Optional;

/** When a pilot new to space is stuck, and which instinct prompt helps. Pure. */
public final class SpacePrompts {
    private SpacePrompts() {}

    /**
     * What a pilot is doing now.
     *
     * @param helm     at a ship's helm
     * @param grounded the ship stands on the ground
     * @param climbs   the sky here leads up into space
     * @param space    in space
     * @param course   a course is set
     * @param school   still flying over the town for the first flights
     * @param drive    the ship's drive has the reach for another star
     * @param charted  has been to another star
     * @param waymark  on foot on a planet with a Waymark, a Survey Lens to hand, and no mark taken yet
     */
    public record Moment(boolean helm, boolean grounded, boolean climbs, boolean space, boolean course, boolean school,
                         boolean drive, boolean charted, boolean waymark) {}

    /** What would help if this goes on for {@link #seconds}, the first thing first. */
    public static Optional<Prompt> stuck(Moment m, java.util.function.Predicate<Prompt> retired) {
        Prompt p = m.waymark ? Prompt.WAYMARK
                : !m.helm ? null
                : m.space ? m.course ? null : !retired.test(Prompt.PICK) ? Prompt.PICK : m.drive && !m.charted ? Prompt.WARP : null
                : m.grounded ? Prompt.TAKE_OFF
                : m.climbs && !m.school ? Prompt.CLIMB : null;
        return Optional.ofNullable(p).filter(x -> !retired.test(x));
    }

    /** How long a pilot is left to work it out alone. */
    public static int seconds(Prompt p) {
        return switch (p) {
            case TAKE_OFF -> 8;
            case CLIMB, WARP -> 25;
            case WAYMARK -> 60;
            default -> 10;
        };
    }
}
