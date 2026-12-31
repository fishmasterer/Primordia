package dev.primordia.core.voyage.headquarters;

/** How things stand at a headquarters, and so how it looks. */
public enum HqState {
    BUSY,
    /** Its lights burn red and its doors are shut until its four guns are out. */
    ATTACKED,
    /** Won by force: it wears the winner's colour, and its own place is dark. */
    CONQUERED,
    /** Won by trade or as a friend: both colours hang there. */
    PARTNERED
}
