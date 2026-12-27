package dev.primordia.core.text;

import java.util.Set;

/**
 * How a pop-up looks and how long it stays, worked out from what it says (playtest 0.25.5: toasts vanished before
 * they could be read, and every kind of news looked the same).
 *
 * <p>Its {@link Kind} comes from its group and gives the ground it is written on: danger, your own body and people, a
 * town or city, or the voyage. Its {@link Rank} says where it shows and how long: its time grows with its length, at an
 * easy reading pace.
 */
public final class Notice {
    private Notice() {}

    /** What a pop-up is about; the client gives each kind its own ground. */
    public enum Kind { ALERT, BODY, CIV, VOYAGE }

    /** How much it matters: a line of news, something earned, a new level, danger. */
    public enum Rank { NEWS, FIND, LEVEL, DANGER }

    /** The groups of {@code Notify.event}: their titles only name the group, so the message is all that shows. */
    public static final Set<String> NEWS = Set.of("creature", "pack", "nest", "tidepool", "tribe", "town", "rival", "voyage");
    private static final Set<String> CIVIC = Set.of("town", "rival"), AWAY = Set.of("voyage", "gear", "relics", "badge", "rank", "adventures");

    public static Kind kind(String group, boolean alert) {
        if (alert || group.equals("alert") || group.startsWith("alert.")) return Kind.ALERT;
        if (group.startsWith("civ.") || CIVIC.contains(group)) return Kind.CIV;
        if (group.startsWith("voyage.") || group.startsWith("planet") || AWAY.contains(group)) return Kind.VOYAGE;
        return Kind.BODY;
    }

    public static Rank rank(String group, boolean alert) {
        if (kind(group, alert) == Kind.ALERT) return Rank.DANGER;
        if (group.equals("evolution_level")) return Rank.LEVEL;
        return NEWS.contains(group) ? Rank.NEWS : Rank.FIND;
    }

    /** The least and most a pop-up stays, and how long a character takes to read (about 200 words a minute). */
    public static final long NEWS_MS = 4000, MIN_MS = 6000, MAX_MS = 16000, PER_CHAR_MS = 60, ALERT_EXTRA_MS = 3000;

    /** How long a pop-up of {@code chars} characters stays on screen. */
    public static long showMs(int chars, Rank rank) {
        long least = rank == Rank.NEWS ? NEWS_MS : MIN_MS, start = rank == Rank.NEWS ? 1800 : 2500;
        long ms = Math.clamp(start + chars * PER_CHAR_MS, least, MAX_MS);
        return rank == Rank.DANGER ? ms + ALERT_EXTRA_MS : ms;
    }

    /** The longest first sentence that still makes a headline. */
    public static final int HEADLINE = 60;

    /** A message as a headline and the rest: its first sentence, if that is short enough. Otherwise the headline is empty. */
    public static String[] headline(String text) {
        String s = text.strip();
        int end = s.length();
        for (int i = 0; i < s.length() - 1; i++)
            if (".!?".indexOf(s.charAt(i)) >= 0 && s.charAt(i + 1) == ' ') { // the end of a sentence, not a decimal point
                end = i + 1;
                break;
            }
        if (end > HEADLINE) return new String[]{"", s};
        String head = s.substring(0, end);
        return new String[]{head.endsWith(".") && !head.endsWith("..") ? head.substring(0, head.length() - 1) : head, s.substring(end).strip()};
    }
}
