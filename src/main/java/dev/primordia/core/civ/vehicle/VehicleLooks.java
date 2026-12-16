package dev.primordia.core.civ.vehicle;

import java.util.Map;

/**
 * How a vehicle looks (civilization-stage-research.md 14.3): two paint colours (starting from the species'), the
 * tribe crest on the sail and the Banner mast, and one trim. None of it changes a stat, and stat parts look the same
 * on every vehicle so a ram or plating can be read from a distance.
 *
 * @param paint  body colour, 0xRRGGBB
 * @param accent second colour (sail and banner cloth, trim), 0xRRGGBB
 * @param crest  whether the crest shows on the sail and the Banner mast
 */
public record VehicleLooks(int paint, int accent, boolean crest, Trim trim) {
    public VehicleLooks {
        paint &= 0xFFFFFF;
        accent &= 0xFFFFFF;
        trim = trim == null ? Trim.NONE : trim;
    }

    public static final VehicleLooks DEFAULT = new VehicleLooks(0x9C6B3C, 0xE8DCC0, true, Trim.NONE);

    /** One trim slot per vehicle, with no stats. */
    public enum Trim {
        NONE("none", "No trim", Map.of()),
        FIGUREHEAD("figurehead", "Figurehead", VehiclePart.cost("#minecraft:planks", 2)),
        LANTERN("lantern", "Lantern", VehiclePart.cost("minecraft:lantern", 1)),
        AWNING("awning", "Awning", VehiclePart.cost("#minecraft:wool", 3));

        public final String id, title;
        public final Map<String, Integer> cost;

        Trim(String id, String title, Map<String, Integer> cost) {
            this.id = id;
            this.title = title;
            this.cost = cost;
        }

        public static Trim byId(String id) {
            for (Trim t : values()) if (t.id.equals(id)) return t;
            return NONE;
        }
    }
}
