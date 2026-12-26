package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What a town's war map holds: the plans its members pin on it, and how each rival civilization stands to it ({@code docs/civilizations.md}). Pure. */
public final class WarMap {
    private WarMap() {}

    /** The most plans on a town's map at once, and the longest one. */
    public static final int PINS = 12, TEXT = 40;

    /** A plan pinned at a place. {@code id} counts up for each town. */
    public record Pin(int id, String dim, int x, int z, String text, UUID by, String byName) {}

    /** What a player wrote, on one line and without formatting codes; empty if nothing is left. */
    public static String clean(String text) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00a7') i++;
            else b.append(Character.isISOControl(c) ? ' ' : c);
        }
        String s = b.toString().strip().replaceAll("\\s+", " ");
        return s.length() <= TEXT ? s : s.substring(0, TEXT).strip();
    }

    /**
     * A civilization's lines on the map.
     *
     * @param ruler the capital's name, or "" if the town hasn't met it; {@code others} its other cities the town has met
     * @param lost  its cities that answer to a town now
     * @param stand how it stands to the town, or ""
     */
    public static List<String> lines(String ruler, List<String> others, int unmet, List<String> lost, boolean fallen, String stand) {
        List<String> out = new ArrayList<>();
        if (fallen) out.add("Fallen.");
        else {
            out.add(ruler.isEmpty() ? "You haven't met its ruler." : "Ruled from " + ruler + ".");
            List<String> with = new ArrayList<>(others);
            if (unmet > 0) with.add(unmet + " you haven't met");
            if (!with.isEmpty()) out.add("Also: " + String.join(", ", with) + ".");
        }
        if (!lost.isEmpty()) out.add("Lost: " + String.join(", ", lost) + ".");
        if (!stand.isEmpty() && !fallen) out.add(stand);
        return out;
    }
}
