package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * Named weapons (brief T, extras: "a hunter's weapon gains a name after 10 hunts, shown on the member card"). A hunter
 * that has made {@link #HUNTS} kills carries a weapon with a name of its own, made from its id so it never changes.
 * The name is for show only: it changes no fight number. Our extra, not Spore's.
 */
public final class NamedWeapons {
    private NamedWeapons() {}

    /** Kills before a hunter's weapon has a name. */
    public static final int HUNTS = 10;
    /** The kill count stops here; the card has no use for more. */
    public static final int MAX_COUNT = 999;

    private static final String[] FIRST = {"Red", "Bone", "Swift", "Grim", "Storm", "Moss", "Ash", "Tide", "Thorn", "Sun",
            "Night", "Frost", "Ember", "Stone", "Old", "Quick"};
    private static final String[] LAST = {"fang", "bite", "tooth", "claw", "horn", "spine", "talon", "sting", "maw", "tusk",
            "song", "wind"};

    /** The name this member's weapon has, whatever weapon it holds. */
    public static String name(UUID member) {
        long h = member.getMostSignificantBits() ^ Long.rotateLeft(member.getLeastSignificantBits(), 17);
        int a = (int) Math.floorMod(h, (long) FIRST.length);
        int b = (int) Math.floorMod(h / FIRST.length, (long) LAST.length);
        return FIRST[a] + LAST[b];
    }

    /** Whether a hunter with this many kills has a named weapon. */
    public static boolean named(int hunts) {
        return hunts >= HUNTS;
    }
}
