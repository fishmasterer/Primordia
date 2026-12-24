package dev.primordia.core.tribe;

/**
 * The Smoke Rack (brief T, extras: "fish and meat kept at the firepit last twice as long"). The tribe's store has no
 * spoiling, so "lasting longer" is made two ways: meat and fish that hunters and fishers bring home to a full store are
 * smoked and kept on the rack instead of being lost, and smoked food goes twice as far when the dusk meal comes up
 * short. Smoking needs the firepit stoked that night (its logs), as the rack hangs over it. Smoked food is eaten only
 * when the store runs out, and raiders and thieves take from the store, never from the rack.
 *
 * <p>Our extra, not Spore's. All numbers are ours and checked at the next play-test.
 */
public final class SmokeRules {
    private SmokeRules() {}

    /** Food points the rack holds. At the upkeep of 6 a member, that is 120 points of meals: two nights for ten. */
    public static final int CAP = 60;
    /** Food points of meal one smoked point stands for. */
    public static final int FEEDS = 2;

    /** What smoking left: the rack's new stock and the food that still did not fit. */
    public record Smoked(int stock, int lost) {}

    /** Hangs {@code over} food (what a full store turned away) on a rack holding {@code stock}. */
    public static Smoked smoke(int stock, int over) {
        int room = Math.max(0, CAP - stock);
        int took = Math.max(0, Math.min(room, over));
        return new Smoked(stock + took, Math.max(0, over) - took);
    }

    /** What the dusk meal takes from the rack: smoked points eaten, and the meal they make. */
    public record Cover(int eaten, int meal) {}

    /** The rack tops up a meal of {@code need} from a store holding {@code food}: smoked points go {@link #FEEDS} times as far. */
    public static Cover cover(int food, int need, int stock) {
        int short_ = need - food;
        if (short_ <= 0 || stock <= 0) return new Cover(0, 0);
        int eaten = Math.min(stock, (short_ + FEEDS - 1) / FEEDS);
        return new Cover(eaten, eaten * FEEDS);
    }
}
