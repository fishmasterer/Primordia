package dev.primordia.core.wild.spawn;

import java.util.Locale;

/** Weather as spawn conditions see it. A niche that wants rain also spawns in a thunderstorm. */
public enum Weather {
    CLEAR, RAIN, THUNDER;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Whether the weather now satisfies a niche asking for {@code wanted}. */
    public boolean satisfies(Weather wanted) {
        return this == wanted || (wanted == RAIN && this == THUNDER);
    }
}
