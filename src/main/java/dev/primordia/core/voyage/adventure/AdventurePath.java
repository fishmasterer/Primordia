package dev.primordia.core.voyage.adventure;

import dev.primordia.core.voyage.adventure.Adventure.Act;

import java.util.Locale;
import java.util.Optional;

/**
 * The game's three paths, in an adventure: every goal can be met by what a body is to others (green), by wit and by one another (blue),
 * or by force (red). Which one it was is told from what the party did ({@link Tally}). All pay the same. Pure.
 */
public enum AdventurePath {
    GREEN, BLUE, RED;

    public final String id = name().toLowerCase(Locale.ROOT);

    /**
     * What a party did at one goal.
     *
     * @param calmed   beasts won over, {@code stunned} ones knocked out and {@code killed} ones that fell
     * @param scared   foes a roar drove off
     * @param fooled   foes that came for a thing and found it gone
     * @param ridden   seconds somebody was carried on a back, and {@code walked} seconds they went on their own feet
     * @param handed   how often a thing went from one to another
     * @param noticed  whether a foe ever saw who carries it
     */
    public record Tally(int calmed, int stunned, int killed, int scared, int fooled, int ridden, int walked, int handed, boolean noticed) {
        public static final Tally NONE = new Tally(0, 0, 0, 0, 0, 0, 0, 0, false);

        public Tally calm() { return new Tally(calmed + 1, stunned, killed, scared, fooled, ridden, walked, handed, noticed); }
        public Tally stun() { return new Tally(calmed, stunned + 1, killed, scared, fooled, ridden, walked, handed, noticed); }
        public Tally kill() { return new Tally(calmed, stunned, killed + 1, scared, fooled, ridden, walked, handed, noticed); }
        public Tally scare() { return new Tally(calmed, stunned, killed, scared + 1, fooled, ridden, walked, handed, noticed); }
        public Tally fool(int n) { return new Tally(calmed, stunned, killed, scared, fooled + n, ridden, walked, handed, noticed); }
        public Tally went(boolean onBack) { return new Tally(calmed, stunned, killed, scared, fooled, ridden + (onBack ? 1 : 0), walked + (onBack ? 0 : 1), handed, noticed); }
        public Tally hand() { return new Tally(calmed, stunned, killed, scared, fooled, ridden, walked, handed + 1, noticed); }
        public Tally notice() { return noticed ? this : new Tally(calmed, stunned, killed, scared, fooled, ridden, walked, handed, true); }
    }

    /** The path a goal was met by; none for only getting there. For a beast it is how it ended, so the tally holds one thing. */
    public static Optional<AdventurePath> of(Act act, Tally t) {
        int fought = t.killed() + t.stunned();
        return Optional.ofNullable(switch (act) {
            case REACH -> null;
            case DEFEAT -> t.calmed() > 0 ? GREEN : t.stunned() > 0 ? BLUE : RED;
            case DEFEND -> t.scared() + t.calmed() >= Math.max(1, Math.max(t.fooled(), fought)) ? GREEN : t.fooled() >= Math.max(1, fought) ? BLUE : RED;
            case ESCORT -> t.ridden() > 0 && t.ridden() >= t.walked() ? GREEN : fought > 0 ? RED : BLUE;
            case CARRY -> t.handed() > 0 ? BLUE : !t.noticed() && fought == 0 ? GREEN : RED;
        });
    }
}
