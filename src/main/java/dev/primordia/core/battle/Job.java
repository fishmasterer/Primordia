package dev.primordia.core.battle;

/** What a group finds itself to do, when nobody gives it an order. {@link GroupMind} scores them and does the best. */
public enum Job {
    HOLD("Hold"),
    /** Walk at the enemy in shape, no faster than the slowest of the line. */
    WALK_UP("Walk up"),
    CHARGE("Charge"),
    /** Against whoever presses the group beside it, in shape. */
    HELP("Help a neighbour"),
    /** Before the line, to shoot first, and back through it when the enemy comes. */
    SCREEN("Screen"),
    SHOOT_BEHIND("Shoot from behind"),
    /** Keep the enemy at the end of their reach and give ground. */
    SKIRMISH("Skirmish"),
    /** Shoot while circling. */
    HARRY("Harry"),
    GUARD_SIDE("Guard the side"),
    GO_ROUND("Go round"),
    /** Ride ahead to the ground worth holding. */
    VANGUARD("Ride ahead"),
    RESERVE("Wait in reserve"),
    PULL_BACK("Pull back"),
    /** Out of the fight, until its nerve is back. */
    REGROUP("Regroup"),
    CHASE("Chase"),
    RUN("Run");

    public final String displayName;

    Job(String displayName) {
        this.displayName = displayName;
    }
}
