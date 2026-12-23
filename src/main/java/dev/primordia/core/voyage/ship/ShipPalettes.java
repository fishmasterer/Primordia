package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipDesign;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The paints a player keeps to use again in the Shipyard: {@link #SLOTS} of them, each a ship's plates, trim and glow. Saved
 * with the player's ships as {@code pal:<slot>=<plates>,<trim>,<glow>}, six hex digits or {@code -} for what comes with it.
 */
public final class ShipPalettes {
    private ShipPalettes() {}

    public static final int SLOTS = 8;
    /** What a kept palette's line starts with. */
    public static final String KEY = "pal:";

    /** A kept palette. {@link ShipLayout#STOCK} in any of them is what a ship comes with. */
    public record Palette(int plates, int trim, int glow) {
        public Palette {
            plates = plates < 0 ? ShipLayout.STOCK : plates & 0xFFFFFF;
            trim = trim < 0 ? ShipLayout.STOCK : trim & 0xFFFFFF;
            glow = glow < 0 ? ShipLayout.STOCK : glow & 0xFFFFFF;
        }

        /** A ship's own three colours. */
        public static Palette of(ShipLayout l) {
            return new Palette(l.hullPaint(), l.trimPaint(), l.glowPaint());
        }

        /** The ship painted with it; its sections painted their own way stay as they are. */
        public ShipLayout on(ShipLayout l) {
            return l.withPaint(plates, trim, glow);
        }

        public String encode() {
            return hex(plates) + "," + hex(trim) + "," + hex(glow);
        }

        public static Optional<Palette> decode(String s) {
            if (s == null) return Optional.empty();
            String[] c = s.split(",", -1);
            if (c.length != 3) return Optional.empty();
            Optional<Integer> p = ShipDesign.unhex(c[0]), t = ShipDesign.unhex(c[1]), g = ShipDesign.unhex(c[2]);
            if (p.isEmpty() || t.isEmpty() || g.isEmpty()) return Optional.empty();
            return Optional.of(new Palette(p.get(), t.get(), g.get()));
        }
    }

    /** The slots from what a player has kept, an empty one where nothing is. */
    public static List<Optional<Palette>> read(Iterable<String> kept) {
        List<Optional<Palette>> out = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) out.add(Optional.empty());
        for (String s : kept) {
            if (!s.startsWith(KEY)) continue;
            int eq = s.indexOf('=');
            if (eq < 0) continue;
            int slot = slot(s.substring(KEY.length(), eq));
            if (slot >= 0) out.set(slot, Palette.decode(s.substring(eq + 1)));
        }
        return out;
    }

    /** The line kept for a palette in a slot. */
    public static String line(int slot, Palette p) {
        return KEY + slot + "=" + p.encode();
    }

    /**
     * Reads what the Shipyard asks to keep: {@code <slot>=<palette>}, or {@code <slot>=} to empty the slot.
     *
     * @return the slot, and the palette or empty to clear it; nothing when it isn't that
     */
    public static Optional<Keep> keep(String asked) {
        if (asked == null) return Optional.empty();
        int eq = asked.indexOf('=');
        if (eq < 0) return Optional.empty();
        int slot = slot(asked.substring(0, eq));
        if (slot < 0) return Optional.empty();
        String rest = asked.substring(eq + 1);
        if (rest.isEmpty()) return Optional.of(new Keep(slot, Optional.empty()));
        return Palette.decode(rest).map(p -> new Keep(slot, Optional.of(p)));
    }

    /** A slot to keep a palette in, or to empty. */
    public record Keep(int slot, Optional<Palette> palette) {}

    private static int slot(String s) {
        if (s.length() != 1 || !Character.isDigit(s.charAt(0))) return -1;
        int n = s.charAt(0) - '0';
        return n < SLOTS ? n : -1;
    }

    private static String hex(int paint) {
        return paint < 0 ? "-" : String.format(Locale.ROOT, "%06x", paint);
    }
}
