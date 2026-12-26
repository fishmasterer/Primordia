package dev.primordia.core.civ.war;

import java.util.List;

/** How a {@link Party} travels: as fast as its slowest troop, after its leader or home. */
public final class PartyRules {
    private PartyRules() {}

    /** The most squads in one party. */
    public static final int MOST = 3;
    /** Its place moves this often, in ticks. */
    public static final int STEP = 40;
    /** Blocks a second a party of plain troops makes: a player's walk, and faster while its leader is ahead. */
    public static final double WALK = 4.3, HURRY = 1.3;
    /** It has caught up with its leader this near, and hurries from the second on. */
    public static final int CLOSE = 5, BEHIND = 12;
    /** It is with its leader within this many blocks: near enough to fight beside them. */
    public static final int WITH = 64;
    /** Squads set out and come in this near their town's Hall. */
    public static final int GATE = 96, ARRIVED = 24;
    /** Ticks a party waits for a leader who has left the game before it goes home. */
    public static final int PATIENCE = 5 * 60 * 20;

    /** How fast these go together, a plain troop's walk being 1: as fast as the slowest of them. */
    public static double pace(List<Squad> squads) {
        return squads.stream().filter(s -> s.size() > 0).mapToDouble(s -> s.troop().map(t -> t.role().speed()).orElse(1.0)).min().orElse(1);
    }

    /** Where it is after one step towards a place, stopping {@code short} of it. */
    public static Party step(Party p, double pace, double tx, double tz, double shortOf) {
        double far = p.from(tx, tz);
        double go = Math.min(far - shortOf, WALK * (far > BEHIND ? HURRY : 1) * pace * STEP / 20);
        return go <= 0 ? p : p.at(p.x() + (tx - p.x()) * go / far, p.z() + (tz - p.z()) * go / far);
    }

    /** Whether it is close enough to its leader to fight with them. */
    public static boolean with(Party p, double x, double z) {
        return p.state() != Party.State.HOME && p.from(x, z) <= WITH;
    }
}
