package dev.primordia.core.text;

/**
 * How a toast looks and how long it stays, worked out from what it says (playtest 0.25.5: toasts vanished before
 * they could be read, and every kind of news looked the same).
 *
 * <p>A toast's {@link Kind} comes from its group: danger, a find for your body (parts, growth, evolution), news of a
 * town or city, or the voyage. Its time on screen grows with its length, at an easy reading pace.
 */
public final class Notice {
    private Notice() {}

    /** What a toast is about; the client gives each kind its own plate, accent and gem. */
    public enum Kind { ALERT, BODY, CIV, VOYAGE }

    public static Kind kind(String group, boolean alert) {
        if (alert || group.equals("alert") || group.startsWith("alert.")) return Kind.ALERT;
        if (group.startsWith("civ.")) return Kind.CIV;
        if (group.startsWith("voyage.") || group.startsWith("planet")) return Kind.VOYAGE;
        return Kind.BODY;
    }

    /** The least and most a toast stays, and how long a character takes to read (about 200 words a minute). */
    public static final long MIN_MS = 6000, MAX_MS = 16000, PER_CHAR_MS = 60, ALERT_EXTRA_MS = 3000;

    /** How long a toast of {@code chars} characters stays on screen. */
    public static long showMs(int chars, boolean alert) {
        long ms = Math.max(MIN_MS, Math.min(MAX_MS, 2500 + chars * PER_CHAR_MS));
        return alert ? ms + ALERT_EXTRA_MS : ms;
    }
}
