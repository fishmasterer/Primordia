package dev.primordia.core.moment;

import java.util.Set;

/**
 * What takes the top middle of the screen, one at a time ("The top middle" in docs/ui-kit.md). The first of those that want it has it, and
 * the others wait with all of their time left. Boss bars and dangers aren't in here: they never wait, and what has its turn goes under them.
 */
public enum Turn {
    /** A staged scene that holds the controls. */
    SCENE,
    /** Any open screen but the chat. */
    SCREEN,
    SONG,
    /** The player's own doing, and it runs on whether they look or not. */
    BEFRIENDING,
    /** Large words across the middle, such as a new goal. Their time runs whatever we do. */
    TITLE,
    RECAP,
    /** The small card a scene ends on. */
    MOMENT,
    FOUNDING,
    /** The keys of a ship, just after sitting down. */
    SHIP_KEYS,
    /** A siege, a raid or a boss, as long as its red bar is up. It covers nothing itself: only a call waits for it. */
    FIGHT,
    /** An empire that calls. */
    CALL;

    /** Whether nothing that goes before it wants the place. */
    public boolean may(Set<Turn> wanting) {
        for (Turn t : wanting) if (t.ordinal() < ordinal()) return false;
        return true;
    }

    /** Whether it has the place. */
    public boolean has(Set<Turn> wanting) { return wanting.contains(this) && may(wanting); }

    /** Whether something to read has the place, so that news, new levels and a new friend wait too. */
    public static boolean reading(Set<Turn> wanting) {
        return RECAP.has(wanting) || MOMENT.has(wanting) || FOUNDING.has(wanting) || SHIP_KEYS.has(wanting);
    }
}
