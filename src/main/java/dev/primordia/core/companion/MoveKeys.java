package dev.primordia.core.companion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which move is on which of a player's six keys, in the set for a fight and in the one for everything else. A move is its word: one of those
 * below, or {@link #APEX} or {@link #MOB} and the name of one. The third set, the displays, is always the same and isn't kept.
 *
 * <p>The keys stand as on a keyboard, three over three: 0 to 2 are ` R G, and 3 to 5 are Z X C below them.
 *
 * @param fight   six words, "" for a free key
 * @param explore the same
 * @param off     moves that are left off on purpose, or that found no room: they are never put on a key unasked
 */
public record MoveKeys(List<String> fight, List<String> explore, Set<String> off) {
    public static final int KEYS = 6, FIGHT = 0, EXPLORE = 1, SETS = 2;
    public static final String LUNGE = "lunge", ROAR = "roar", THIRD = "third", SHOT = "shot", HEAVY = "heavy", STYLE = "style", HELPER = "helper", APEX = "apex:", MOB = "mob:";
    private static final List<String> FREE = List.of("", "", "", "", "", "");
    public static final MoveKeys NONE = new MoveKeys(FREE, FREE, Set.of());
    /** Where a move goes that has no key of its own: the keys no other move likes as much come first. */
    private static final int[] ORDER = {2, 1, 0, 5, 4, 3};

    public MoveKeys {
        fight = six(fight);
        explore = six(explore);
        off = Set.copyOf(off);
    }

    private static List<String> six(List<String> of) {
        List<String> out = new ArrayList<>(FREE);
        for (int i = 0; i < KEYS && i < of.size(); i++) if (!out.contains(of.get(i))) out.set(i, of.get(i));
        return List.copyOf(out);
    }

    /** After a look at what the player can do now. {@code noRoom}: the moves no key was left for. */
    public record Settled(MoveKeys keys, List<String> noRoom) {}

    public List<String> set(int set) { return set == EXPLORE ? explore : fight; }

    /** The key a move is on in a set, or -1. */
    public int keyOf(int set, String move) { return move.isEmpty() ? -1 : set(set).indexOf(move); }

    private boolean anywhere(String move) { return keyOf(FIGHT, move) >= 0 || keyOf(EXPLORE, move) >= 0; }

    /** The key a move had before they could be chosen, or -1. */
    static int likes(String move) {
        if (move.startsWith(APEX)) return 0;
        return switch (move) {
            case STYLE -> 1;
            case SHOT -> 2;
            case LUNGE -> 3;
            case ROAR -> 4;
            case HEAVY, THIRD -> 5;
            default -> -1;
        };
    }

    /**
     * Puts every move that is new on a key for a fight: its own one, or else a free one, or else one whose move the body has lost
     * (which comes back by itself when there is room again). A move on a key stays there when its part goes.
     */
    public Settled settle(Collection<String> has) {
        List<String> keys = new ArrayList<>(fight), none = new ArrayList<>();
        Set<String> out = new HashSet<>(off);
        for (String m : has) {
            if (out.contains(m) || keys.contains(m) || explore.contains(m)) continue;
            int k = room(keys, m, List.of(""), true);
            if (k < 0) k = room(keys, m, has, false);
            if (k >= 0) keys.set(k, m);
            else {
                out.add(m);
                none.add(m);
            }
        }
        return new Settled(new MoveKeys(keys, explore, out), List.copyOf(none));
    }

    /** The first key that holds one of these, or none of these. */
    private static int room(List<String> keys, String m, Collection<String> these, boolean one) {
        int like = likes(m);
        if (like >= 0 && these.contains(keys.get(like)) == one) return like;
        for (int k : ORDER) if (these.contains(keys.get(k)) == one) return k;
        return -1;
    }

    /** Puts a move on a key; if it was on another of that set, the two change places. Null for a key there isn't. */
    public MoveKeys put(int set, int key, String move) {
        if (set < 0 || set >= SETS || key < 0 || key >= KEYS) return null;
        List<String> keys = new ArrayList<>(set(set));
        String was = keys.get(key);
        int from = keyOf(set, move);
        if (from >= 0) keys.set(from, was);
        keys.set(key, move);
        return with(set, keys).tidy(move, was);
    }

    private MoveKeys with(int set, List<String> keys) { return set == EXPLORE ? new MoveKeys(fight, keys, off) : new MoveKeys(keys, explore, off); }

    /** What is on a key isn't off, and what was taken from its last one is. */
    private MoveKeys tidy(String... touched) {
        Set<String> out = new HashSet<>(off);
        for (String m : touched) {
            if (m.isEmpty()) continue;
            if (anywhere(m)) out.remove(m);
            else out.add(m);
        }
        return new MoveKeys(fight, explore, out);
    }
}
