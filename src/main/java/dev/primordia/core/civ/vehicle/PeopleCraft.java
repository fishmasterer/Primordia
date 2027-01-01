package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.List;

/**
 * What a people drives is built round its own body (docs/vehicles.md, "Built around your body"): herds pull broad carts themselves, tank
 * people creep about in iron, wing people sit in the open on next to nothing. The driver's seat is the one their body fits, so one that is
 * captured may not fit yours.
 */
public final class PeopleCraft {
    private PeopleCraft() {}

    /** How much of what it can carry stands on a trade cart. */
    public enum Load {
        NONE(""), LIGHT("small_crate 2 1 1"), USUAL("crate 2 1 1"), HEAVY("stacked_crates 2 1 1"), FULL("great_crate 2 1 1");

        private final String parts;

        Load(String parts) {
            this.parts = parts;
        }

        /** That of a cart with this many crates, where {@code room} is all it takes. */
        public static Load of(int crates, int room) {
            if (crates <= 0) return NONE;
            if (crates >= room) return FULL;
            return crates * 3 <= room ? LIGHT : crates * 3 <= room * 2 ? USUAL : HEAVY;
        }
    }

    /** The cart of a people for this errand, in its city's colour. Only who made it and why make a difference, so it looks the same everywhere. */
    public static VehicleDesign cart(RoadParties.Kind kind, WayOfLife way, Rider body, int colour) {
        return cart(kind, way, body, colour, Load.USUAL);
    }

    /** The same with this much on it, if it is a trade cart. */
    public static VehicleDesign cart(RoadParties.Kind kind, WayOfLife way, Rider body, int colour, Load load) {
        int accent = switch (kind) {
            case TRADE, GOODS -> 0xE9C46A;
            case PREACH -> 0xF4EFE2;
            case RAID -> 0x9B2F2F;
        };
        String title = switch (kind) {
            case TRADE, GOODS -> "Trade cart";
            case PREACH -> "Preachers' cart";
            case RAID -> "War cart";
        };
        String on = load(kind, way, load), all = frame(way) + (on.isEmpty() ? "" : "; " + on) + mate(way);
        if (kind == RoadParties.Kind.RAID) all += way == WayOfLife.TANK ? "; iron_plate 1 0 4; iron_plate 3 0 4; shields 4 0 2 1; shields 0 0 2 3" : narrow(way) ? "; shields 3 0 2 1; shields 1 0 2 3" : "; shields 4 0 2 1; shields 0 0 2 3";
        all += "; " + seat(body, way);
        VehicleDesign made = framed(title, all + "; " + looks(way), colour, accent);
        // One of a herd walks ahead and pulls. One that is heavy has a harness too, in the place of what is there to look at on its front.
        return way == WayOfLife.HERD || made.frame().stats().needsPull() ? framed(title, all + "; harness 2 0 4", colour, accent) : made;
    }

    private static VehicleDesign framed(String title, String parts, int colour, int accent) {
        return VehicleDesign.framed(new ShipLayout(title, VehicleStarter.read(parts), List.of(), colour, accent));
    }

    private static String looks(WayOfLife way) {
        return switch (way) {
            case PACK -> "tusks 2 0 4";
            case BURROWER -> "teeth 2 0 4";
            case STALKER -> "wedge_timber 2 0 4";
            case SCHOOL -> "nose_timber 2 0 4";
            default -> "lantern 2 0 4";
        };
    }

    /** Where the second of the two aboard goes: behind the driver, or on a step at the back. */
    private static String mate(WayOfLife way) {
        return switch (way) {
            case PACK, STALKER, WING -> "; stool 2 1 2";
            case SCAVENGER, SCHOOL, BURROWER -> "; stirrup 2 0 0 2";
            case TANK -> "; stirrup 3 0 0 2";
            case HERD -> ""; // it wears the harness
        };
    }

    private static boolean narrow(WayOfLife way) {
        return way == WayOfLife.PACK || way == WayOfLife.STALKER || way == WayOfLife.WING;
    }

    /** What holds it up and what moves it. The load stands over its back row, and whoever drives over its front ones. */
    private static String frame(WayOfLife way) {
        return switch (way) {
            // Broad, plain and pulled by hand.
            case HERD -> "low_timber 1 0 1; flat_bed 2 0 1; low_timber 3 0 1; low_timber 1-3 0 2; low_timber 2 0 3; hoof_leg 4 0 1; hoof_leg 0 0 1 0f; hoof_leg 3 0 3; hoof_leg 1 0 3 0f";
            // Long and lean.
            case PACK -> "flat_bed 2 0 1; low_timber 2 0 2-3; claw_leg 3 0 1; claw_leg 1 0 1 0f; claw_leg 3 0 3; claw_leg 1 0 3 0f";
            // Low on long thin legs, and nothing that shines.
            case STALKER -> "flat_bed 2 0 1; low_timber 2 0 2-3; spider_leg 3 0 1; spider_leg 1 0 1 0f; spider_leg 3 0 3; spider_leg 1 0 3 0f";
            // Iron all round, with a boiler behind, and it hardly gets on.
            case TANK -> "low_timber 1 0 1; flat_bed 2 0 1; low_timber 3 0 1; low_iron 1-3 0 2-3; boiler 2 0 0; twin_stack 2 1 0; leg 4 0 1; leg 0 0 1 0f; leg 4 0 3; leg 0 0 3 0f";
            // A few boards on springs, with streamers.
            case WING -> "flat_bed 2 0 1; deck 2 0 2-3; spring_leg 3 0 1; spring_leg 1 0 1 0f; spring_leg 3 0 3; spring_leg 1 0 3 0f; streamers 2 0 0 2";
            // Rounded over, like the back of something that digs.
            case BURROWER -> "low_timber 1 0 1; flat_bed 2 0 1; low_timber 3 0 1; ribbed_timber 1 0 2; low_timber 2 0 2; ribbed_timber 3 0 2; low_timber 2 0 3; claw_leg 4 0 1; claw_leg 0 0 1 0f; claw_leg 3 0 3; claw_leg 1 0 3 0f";
            // Whatever was lying about.
            case SCAVENGER -> "vent_timber 1 0 1; flat_bed 2 0 1; low_timber 3 0 1; low_timber 1 0 2; deck 2 0 2; panel_timber 3 0 2; low_timber 2 0 3; hoof_leg 4 0 1; leg 0 0 1 0f; spring_leg 3 0 3; claw_leg 1 0 3 0f; spare_wheel 3 0 0 2; rope_coil 1 1 2";
            // Sea people on land go about in something like a boat.
            case SCHOOL -> "low_timber 1 0 1; flat_bed 2 0 1; low_timber 3 0 1; ribbed_timber 1 0 2; low_timber 2 0 2; ribbed_timber 3 0 2; low_timber 2 0 3; hoof_leg 4 0 1; hoof_leg 0 0 1 0f; hoof_leg 3 0 3; hoof_leg 1 0 3 0f";
        };
    }

    private static String load(RoadParties.Kind kind, WayOfLife way, Load load) {
        boolean narrow = narrow(way);
        return switch (kind) {
            case TRADE, GOODS -> load.parts;
            case PREACH -> narrow ? "banner_mast 2 1 1; bunting 3 0 2 1; bunting 1 0 2 3" : "banner_mast 2 1 1; bunting 4 0 2 1; bunting 0 0 2 3";
            case RAID -> narrow ? "square_flag 2 1 1" : "square_flag 1 1 1; square_flag 3 1 1";
        };
    }

    /** The seat that holds their body, over the front of the frame: open, unless they dig or go in iron. */
    private static String seat(Rider body, WayOfLife way) {
        boolean closed = way == WayOfLife.BURROWER || way == WayOfLife.TANK;
        int z = narrow(way) ? 3 : 2;
        for (String id : closed ? List.of("half_dome_timber", "pod", "box_seat", "broad_seat", "howdah") : way == WayOfLife.WING ? List.of("saddle", "stool", "broad_seat", "howdah") : List.of("box_seat", "broad_seat", "howdah"))
            if (SeatFit.place("v_" + id).filter(p -> !CraftRules.cramped(body.share(p))).isPresent()) return put(id, z);
        return put("howdah", z);
    }

    private static String put(String id, int z) {
        return switch (id) {
            case "broad_seat" -> "broad_seat 2 1 " + z;
            case "howdah" -> "howdah 2 1 " + z;
            default -> id + " 2 1 " + z;
        };
    }

    /** How a people's boat is built: sea people's is shut in like a shell, tank people's is iron, and wing people's is reeds. */
    public static VehicleDesign boat(WayOfLife way, Rider body, int colour) {
        boolean closed = way == WayOfLife.SCHOOL;
        String helm = null;
        for (String id : closed ? List.of("glasshouse_timber", "great_cabin") : List.of("box_seat", "broad_seat", "howdah"))
            if (helm == null && SeatFit.place("v_" + id).filter(p -> !CraftRules.cramped(body.share(p))).isPresent()) helm = id;
        if (helm == null) helm = closed ? "great_cabin" : "howdah";
        boolean broad = helm.equals("broad_seat") || helm.equals("howdah") || helm.equals("great_cabin");
        // Only as broad as its helm: a small people's is a dart.
        String rows = broad ? "1-3" : "2", timber = switch (way) {
            case TANK -> "iron_hull";
            case SCHOOL, BURROWER -> "planked_hull";
            case WING -> "reed_hull";
            default -> "hull";
        };
        String bow = switch (way) {
            case TANK -> "iron_bow";
            case WING -> "reed_hull";
            default -> "round_bow";
        };
        String hull = timber + " " + rows + " 0 1-3; " + (!broad ? bow + " 2 0 4" : (way == WayOfLife.WING ? "" : bow + " 1 0 4; " + bow + " 3 0 4; ") + timber + " 2 0 4; iron_plate 2 0 5");
        String oars = way == WayOfLife.WING ? "leaf_oars" : "oars";
        hull += broad ? "; " + oars + " 4 0 2; " + oars + " 0 0 2 0f" : "; " + oars + " 3 0 2; " + oars + " 1 0 2 0f";
        if (way == WayOfLife.WING) hull += "; streamers 2 0 0 2";
        String at = helm.equals("great_cabin") ? "great_cabin 1 1 2" : put(helm, 2);
        return VehicleDesign.framed(new ShipLayout("Patrol skiff", VehicleStarter.read(hull + "; cushions 2 1 1; " + at), List.of(), colour, 0x9B2F2F));
    }
}
