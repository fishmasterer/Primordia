package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How a vehicle looks (civilization-stage-research.md 14.3, vehicle-design-review.md 3.2): two paint colours, the
 * tribe crest on the sail and the Banner mast, and up to {@link #MAX_TRIMS} trims, each placed on an anchor you pick.
 * None of it changes a stat, and stat parts look the same on every vehicle so a ram or plating reads from a distance.
 *
 * @param paint  body colour, 0xRRGGBB
 * @param accent second colour (sail and banner cloth, trim), 0xRRGGBB
 * @param crest  whether the crest shows on the sail and the Banner mast
 * @param trims  at most three, one per anchor, each on an anchor it fits
 */
public record VehicleLooks(int paint, int accent, boolean crest, List<Placed> trims) {
    public static final int MAX_TRIMS = 3;

    public VehicleLooks {
        paint &= 0xFFFFFF;
        accent &= 0xFFFFFF;
        List<Placed> ok = new ArrayList<>();
        if (trims != null) for (Placed t : trims) {
            if (t == null || t.trim() == Trim.NONE || !t.trim().anchors.contains(t.anchor())) continue;
            if (ok.size() >= MAX_TRIMS || ok.stream().anyMatch(o -> o.anchor() == t.anchor())) continue;
            ok.add(t);
        }
        trims = List.copyOf(ok);
    }

    /** One trim on its first anchor (or none). */
    public VehicleLooks(int paint, int accent, boolean crest, Trim trim) {
        this(paint, accent, crest, trim == null || trim == Trim.NONE ? List.of() : List.of(new Placed(trim, trim.anchors.get(0))));
    }

    public static final VehicleLooks DEFAULT = new VehicleLooks(0x9C6B3C, 0xE8DCC0, true, List.of());

    public boolean has(Trim t) {
        return trims.stream().anyMatch(p -> p.trim() == t);
    }

    /** The trim on an anchor, or {@link Trim#NONE}. */
    public Trim at(Anchor a) {
        for (Placed p : trims) if (p.anchor() == a) return p.trim();
        return Trim.NONE;
    }

    /** These looks with {@code t} on anchor {@code a} (NONE clears it). */
    public VehicleLooks with(Anchor a, Trim t) {
        List<Placed> next = new ArrayList<>();
        for (Placed p : trims) if (p.anchor() != a) next.add(p);
        if (t != Trim.NONE) next.add(new Placed(t, a));
        return new VehicleLooks(paint, accent, crest, next);
    }

    public VehicleLooks withPaint(int p) { return new VehicleLooks(p, accent, crest, trims); }

    public VehicleLooks withAccent(int a) { return new VehicleLooks(paint, a, crest, trims); }

    public VehicleLooks withCrest(boolean c) { return new VehicleLooks(paint, accent, c, trims); }

    /** Where a trim can hang. */
    public enum Anchor {
        FRONT("front", "Front"), BACK("back", "Back"), LEFT("left", "Left"), RIGHT("right", "Right"), TOP("top", "Top");

        public final String id, title;

        Anchor(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public static java.util.Optional<Anchor> byId(String id) {
            for (Anchor a : values()) if (a.id.equals(id)) return java.util.Optional.of(a);
            return java.util.Optional.empty();
        }
    }

    public record Placed(Trim trim, Anchor anchor) {}

    /** Trims: looks only, each with a small cost and the anchors it fits. */
    public enum Trim {
        NONE("none", "No trim", Map.of(), List.of()),
        FIGUREHEAD("figurehead", "Figurehead", VehiclePart.cost("#minecraft:planks", 2), List.of(Anchor.FRONT, Anchor.BACK)),
        LANTERN("lantern", "Lantern", VehiclePart.cost("minecraft:lantern", 1), List.of(Anchor.FRONT, Anchor.BACK, Anchor.LEFT, Anchor.RIGHT)),
        AWNING("awning", "Awning", VehiclePart.cost("#minecraft:wool", 3), List.of(Anchor.TOP)),
        BUNTING("bunting", "Bunting", VehiclePart.cost("#minecraft:wool", 2, "minecraft:string", 2), List.of(Anchor.TOP, Anchor.LEFT, Anchor.RIGHT)),
        SHIELDS("shields", "Shield row", VehiclePart.cost("#minecraft:planks", 3, "minecraft:iron_nugget", 4), List.of(Anchor.LEFT, Anchor.RIGHT)),
        BELL("bell", "Bell", VehiclePart.cost("minecraft:gold_ingot", 2), List.of(Anchor.FRONT, Anchor.BACK));

        public final String id, title;
        public final Map<String, Integer> cost;
        public final List<Anchor> anchors;

        Trim(String id, String title, Map<String, Integer> cost, List<Anchor> anchors) {
            this.id = id;
            this.title = title;
            this.cost = cost;
            this.anchors = anchors;
        }

        public static Trim byId(String id) {
            for (Trim t : values()) if (t.id.equals(id)) return t;
            return NONE;
        }

        /** The trims that fit an anchor, NONE first. */
        public static List<Trim> fitting(Anchor a) {
            List<Trim> out = new ArrayList<>();
            for (Trim t : values()) if (t == NONE || t.anchors.contains(a)) out.add(t);
            return out;
        }
    }
}
