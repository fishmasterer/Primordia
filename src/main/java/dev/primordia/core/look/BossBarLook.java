package dev.primordia.core.look;

import java.util.Map;

/**
 * How an apex's own health bar looks beside its picture ({@code textures/gui/boss/<body>.png}, made by tools/art/make_boss_bars.py): the colour
 * of its name, the bright line at the end of what is left, and how many dots each of the six rows of the fill stops short there. By the
 * apex's body ({@link ApexLook#of}). It also names the bars on their way to the players: a boss bar's name carries a mark that nobody sees.
 */
public record BossBarLook(int name, int bright, int... edge) {
    /** The picture, in dots: the empty frame with the full fill under it. The bar runs from {@link #PAD} on, {@link #LONG} dots. */
    public static final int WIDE = 392, HIGH = 24, ROWS = 6, PAD = 14, TOP = 8, LONG = 364;
    /** The frame is ten dots high from {@link #TOP} on, its fill begins two dots down and four in. */
    public static final int FRAME = 10, IN = 4;

    private static final Map<String, BossBarLook> ALL = Map.ofEntries(
            Map.entry("colossus", new BossBarLook(0xEEF7FF, 0xFFFFFF, 3, 1, 4, 2, 0, 2)),
            Map.entry("mantis", new BossBarLook(0xF4DFA7, 0xFFF0C0, 5, 4, 3, 2, 1, 0)),
            Map.entry("mire", new BossBarLook(0xC7D4AE, 0xFFD830, 0, 2, 3, 3, 2, 0)),
            Map.entry("ravager", new BossBarLook(0xECD8C4, 0xFFF4C8, 1, 3, 2, 0, 2, 1)),
            Map.entry("rime", new BossBarLook(0xCACFE0, 0x8CDCFF, 0, 1, 2, 2, 1, 0)),
            Map.entry("bellow", new BossBarLook(0xE2DBDD, 0xFFE6EC, 2, 0, 1, 3, 1, 2)),
            Map.entry("wreck", new BossBarLook(0xE8DCBE, 0xE8FFFC, 4, 3, 2, 1, 0, 0)),
            Map.entry("dune", new BossBarLook(0xF0D6A7, 0xF0FFFA, 1, 3, 2, 0, 2, 1)),
            Map.entry("hart", new BossBarLook(0xD4C4B8, 0xC6FF3A, 0, 1, 2, 2, 1, 0)),
            Map.entry("scree", new BossBarLook(0xCED0DC, 0xFF9A22, 2, 0, 1, 3, 1, 2)),
            Map.entry("warden", new BossBarLook(0xD6D8E0, 0xE6FCFF, 4, 3, 2, 1, 0, 0)),
            Map.entry("stalker", new BossBarLook(0xC6E0A4, 0xFF8A12, 1, 3, 2, 0, 2, 1)),
            Map.entry("keeper", new BossBarLook(0xE2D6B8, 0xFFFBE4, 0, 1, 2, 2, 1, 0)),
            Map.entry("highwing", new BossBarLook(0xD4DAEB, 0xFFF0F6, 2, 0, 1, 3, 1, 2)),
            Map.entry("elder", new BossBarLook(0xECE2BE, 0xFFC860, 4, 3, 2, 1, 0, 0)),
            Map.entry("sun", new BossBarLook(0xF5DFB3, 0xFFFFFF, 1, 3, 2, 0, 2, 1)),
            Map.entry("cinder", new BossBarLook(0xC6BAB4, 0xFFE9A0, 0, 1, 2, 2, 1, 0)),
            Map.entry("undertow", new BossBarLook(0xD3DDE6, 0xF0FFFA, 2, 0, 1, 3, 1, 2)),
            Map.entry("ribwalker", new BossBarLook(0xEBE3CF, 0xF4F0DC, 4, 3, 2, 1, 0, 0)),
            Map.entry("gloam", new BossBarLook(0xE0D9BB, 0xFFFFE0, 1, 3, 2, 0, 2, 1)));

    /** The look for an apex's body, or null when it has none of its own: then Minecraft's bar does. */
    public static BossBarLook of(String body) { return body == null ? null : ALL.get(body); }

    /** Where the fill ends at a share of health, in dots of the picture. All of it is empty only at nothing. */
    public static int fill(double share) {
        int all = LONG - 2 * IN;
        return PAD + IN + (share <= 0 ? 0 : Math.clamp(Math.round(all * share), 1, all));
    }

    private static final String HEALTH = "primordia:boss/", STAGGER = "primordia:stagger/";

    /** The mark on a health bar's name: whose body it is. */
    public static String health(String body) { return HEALTH + body; }

    /** The mark on a stagger bar's name: the id of the health bar it goes with, and whether the boss is down. */
    public static String stagger(java.util.UUID bar, boolean down) { return STAGGER + bar + (down ? "/down" : ""); }

    /** The body a mark names, or null. */
    public static String body(String mark) { return mark != null && mark.startsWith(HEALTH) ? mark.substring(HEALTH.length()) : null; }

    /** Whether a mark is that of the stagger bar of this health bar. */
    public static boolean staggers(String mark, java.util.UUID bar) { return mark != null && mark.startsWith(STAGGER + bar); }

    public static boolean isStagger(String mark) { return mark != null && mark.startsWith(STAGGER); }

    public static boolean down(String mark) { return isStagger(mark) && mark.endsWith("/down"); }

    /** How many screen pixels a dot is at a GUI scale: half a GUI pixel, in whole ones unless that would make the bar much smaller. */
    public static double dot(double scale) {
        double half = scale / 2, whole = Math.max(1, Math.floor(half));
        return whole >= half * 0.75 ? whole : half;
    }
}
