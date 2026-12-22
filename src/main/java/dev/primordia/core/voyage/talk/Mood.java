package dev.primordia.core.voyage.talk;

import java.util.Locale;

/** How an empire's speaker feels about the town it is talking to: it shows on the face, in the stance and in what is said. */
public enum Mood {
    PLEASED, WARM, WARY, COLD, HOSTILE, AFRAID;

    public final String id = name().toLowerCase(Locale.ROOT);
}
