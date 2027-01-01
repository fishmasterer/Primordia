package dev.primordia.core.people;

import dev.primordia.core.people.ChainTuning.Key;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Taste;

/** A talk opens with body language: what a people makes of the display somebody greets it with, by its {@link Taste} (docs/city-dealings.md, "Before a talk"). Pure. */
public final class Greeting {
    private Greeting() {}

    public enum How {
        /** Something they like, shown as strongly as they could themselves. */
        LIKED,
        /** Something they like, shown too weakly to impress. */
        WEAK,
        /** Neither liked nor disliked. */
        PLAIN,
        DISLIKED,
        /** Nothing was shown. Nobody holds that against anyone. */
        SILENT;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** @param shown the display, or null for none, and {@code power} how strongly the body shows it */
    public static How judge(Taste taste, Display shown, int power) {
        if (shown == null || power <= 0) return How.SILENT;
        if (taste.likes(shown)) return power >= taste.power() ? How.LIKED : How.WEAK;
        return shown == taste.dislike() ? How.DISLIKED : How.PLAIN;
    }

    /** What it does to the standing. */
    public static int worth(How how) {
        return (int) Math.round(switch (how) {
            case LIKED -> ChainTuning.now(Key.GREET_LIKED);
            case WEAK -> ChainTuning.now(Key.GREET_WEAK);
            case DISLIKED -> ChainTuning.now(Key.GREET_DISLIKED);
            case PLAIN, SILENT -> 0;
        });
    }

    /** The mood somebody of this people faces you in: what it would like to see itself. */
    public static Display mood(Taste taste) {
        return taste.likes().isEmpty() ? Display.CALL : taste.likes().get(0);
    }

    /** What is kept of a greeting on a day with somebody of the town on, 0 being never. */
    public static int kept(long online) {
        return (int) online + 1;
    }

    /** Whether they wait to be greeted again, by what was {@link #kept}. */
    public static boolean due(int kept, long online) {
        return kept <= 0 || online >= kept - 1 + Math.round(ChainTuning.now(Key.GREET_DAYS));
    }
}
