package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.List;

/** The vehicles the editor has to start from, each one that can be built as it is. */
public enum VehicleStarter {
    CART_STARTER("Cart", "Light, with a crate and sacks",
            "flat_bed 1-3 0 2; low_timber 1-3 0 3; light_wheel 4 0 2; light_wheel 0 0 2 0f; small_wheel 4 0 3; small_wheel 0 0 3 0f; " +
            "crate 1 1 2; sacks 3 1 2; cushions 2 1 3; railing 3 1 3 1; post_lamp_copper 1 1 3; square_flag 2 1 2; " +
            "spare_wheel 2 0 1 2"),
    WAGON_STARTER("Great wagon", "A big steam wagon for cargo",
            "flat_bed 1-3 0 1-2; low_timber 1-3 0 3-4; great_wheel 4 0 1; great_wheel 0 0 1 0f; great_wheel 4 0 4; " +
            "great_wheel 0 0 4 0f; boiler 2 0 0; crate 1 1 1; barrels 3 1 1; sacks 1 1 2; crate 3 1 2; bench 2 1 3; " +
            "post_lamp_gilded 1 1 4; post_lamp_gilded 3 1 4; awning 2 1 1; square_flag 2 1 2; step_ladder 2 0 5; railing 1 1 3 3; " +
            "railing 3 1 3 1"),
    SKIFF_STARTER("Longship", "Light and fast, with a sail and oars",
            "hull 1-3 0 1-4; stern 1 0 0; stern 3 0 0; hull 2 0 0; hull 2 0 5; round_bow 1 0 5; round_bow 3 0 5; high_bow 2 0 6; " +
            "striped_sail 2 1 3; cushions 2 1 1; cushions 2 1 4; leaf_oars 4 0 3; leaf_oars 0 0 3 0f; shields 4 0 1 1; " +
            "shields 4 0 2 1; shields 4 0 4 1; shields 0 0 1 3; shields 0 0 2 3; shields 0 0 4 3; post_lamp_gilded 2 1 0; " +
            "pennant 1 1 0; pennant 3 1 0"),
    BARGE_STARTER("Paddle steamer", "A steamer that carries cargo",
            "planked_hull 1-3 0 1-4; stern 1 0 0; stern 2 0 0; stern 3 0 0; round_bow 1 0 5; round_bow 3 0 5; planked_hull 2 0 5; " +
            "high_bow 2 0 6; great_paddle 4 0 2; great_paddle 0 0 2 0f; boiler 2 1 2; twin_stack 2 2 2; wheelhouse_timber 2 1 4; " +
            "flat_bed 2 1 1; crate 2 2 1; pew 2 1 3 2; railing 1 1 1-4 3; railing 3 1 1-4 1; post_lamp_gilded 1 1 5; " +
            "post_lamp_gilded 3 1 5; square_flag 2 1 0"),
    RAM_WAGON("War wagon", "Opens gates",
            "low_timber 1-3 0 2-3; low_timber 1-3 0 4; low_timber 1 0 1; low_timber 3 0 1; boiler 2 0 1; iron_wheel 4 0 1; " +
            "iron_wheel 0 0 1 0f; iron_wheel 4 0 4; iron_wheel 0 0 4 0f; ram 2 0 5; iron_plate 1 0 5; iron_plate 3 0 5; " +
            "shields 4 0 3 1; shields 0 0 3 3; half_dome_timber 2 1 4; cushions 2 1 2; shields 4 0 2 1; shields 0 0 2 3; " +
            "railing 1 1 2-3 3; railing 3 1 2-3 1; square_flag 1 1 1; square_flag 3 1 1; twin_stack 2 1 1; spire 1 1 4; spire 3 1 4"),
    BANNER_CART("Parade cart", "Brings loyalty",
            "low_timber 1-3 0 2-3; low_timber 2 0 1; sun_wheel 4 0 2; sun_wheel 0 0 2 0f; light_wheel 3 0 1; light_wheel 1 0 1 0f; " +
            "twin_banner 2 1 2; cushions 2 1 3; orb_gilded 1 1 3; orb_gilded 3 1 3; bunting 1 0 4; bunting 2 0 4; bunting 3 0 4; " +
            "hanging_cloth 2 0 0 2; square_flag 1 1 2; square_flag 3 1 2; post_lamp_gilded 2 1 1"),
    TAP_WAGON("Tap wagon", "Works a Claim Post",
            "flat_bed 1-3 0 1; low_timber 1-3 0 2-3; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 3; iron_wheel 0 0 3 0f; " +
            "boiler 2 0 0; tap_rig 2 1 2; bench 2 1 3; barrels 1 1 1; barrels 3 1 1; twin_stack 2 1 0; railing 1 1 2 3; " +
            "railing 3 1 2 1; post_lamp_copper 1 1 3; post_lamp_copper 3 1 3"),
    CREW_WAGON("Coach", "Seats six",
            "low_timber 1-3 0 1-4; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 4; iron_wheel 0 0 4 0f; boiler 2 0 0; " +
            "glasshouse_timber 1 1 1-2; glasshouse_timber 3 1 1-2; bench 2 1 4; post_lamp_gilded 1 1 4; post_lamp_gilded 3 1 4; " +
            "railing 2 1 1 2; square_flag 2 1 2; twin_stack 2 1 0; railing 1 1 3 3; railing 3 1 3 1"),
    RAIL_CAR("Rail car", "Fast on rails with any load",
            "rail_truck 2 0 1; rail_truck 2 0 3; panel_timber 2 1 1-2; nose_timber 2 1 4; flat_bed 1 1 1; flat_bed 3 1 1; " +
            "small_crate 1 2 1; small_crate 3 2 1; tap_rig 2 2 1; wheelhouse_timber 2 2 2; boiler 2 1 3; twin_stack 2 2 3; " +
            "beacon_gilded 2 2 4; bell 2 1 0 2; bunting 1 1 2; bunting 3 1 2"),
    BORING_WAGON("Boring wagon", "Digs tunnels, and lays rails in them",
            "flat_bed 2 0 1-2; boiler 2 0 3; iron_frame 2 0 4; light_track 3 0 1; light_track 1 0 1 0f; light_track 3 0 3; " +
            "light_track 1 0 3 0f; crate 2 1 1; cab_timber 2 1 2; bench 2 1 3; bore_head 1 0 5; twin_stack 2 2 2; beacon_gilded 2 1 4"),
    FARM_WAGON("Farm wagon", "Reaps and sows a field",
            "flat_bed 1-3 0 1; low_timber 1-3 0 2-3; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 3; iron_wheel 0 0 3 0f; " +
            "reaper 1 0 4; seed_drill 1 0 0; boiler 2 1 2; twin_stack 2 2 2; bench 2 1 3; small_crate 1 1 1; small_crate 3 1 1; sacks 2 1 1; " +
            "railing 1 1 2 3; railing 3 1 2 1; post_lamp_copper 1 1 3; post_lamp_copper 3 1 3"),
    STOCK_WAGON("Stock wagon", "Carries 4 animals or village folk",
            "low_timber 1-3 0 1-4; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 4; iron_wheel 0 0 4 0f; boiler 2 0 0; twin_stack 2 1 0; " +
            "pen 1 1 1; bench 2 1 4; post_lamp_gilded 1 1 4; post_lamp_gilded 3 1 4; step_ladder 2 0 5"),
    LOGGING_WAGON("Logging wagon", "Fells trees and plants more",
            "flat_bed 1-3 0 1-2; low_timber 1-3 0 3; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 3; iron_wheel 0 0 3 0f; boiler 2 0 0; " +
            "twin_stack 2 1 0; saw 2 0 4; bench 2 1 3; crate 1 1 1; crate 3 1 1; railing 1 1 3 3; railing 3 1 3 1; post_lamp_copper 1 1 2; post_lamp_copper 3 1 2"),
    ROAD_WAGON("Road wagon", "Lays a road as it goes",
            "flat_bed 1-3 0 1-2; low_timber 1-3 0 3; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 3; iron_wheel 0 0 3 0f; boiler 2 0 0; " +
            "twin_stack 2 1 0; paver 1 0 4; bench 2 1 3; crate 1 1 1; crate 3 1 1; crate 2 1 1; post_lamp_copper 1 1 3; post_lamp_copper 3 1 3; beacon_gilded 2 1 2"),
    CARAVAN("Caravan", "Sleep, cook and craft on the way",
            "low_timber 1-2 0 1-4; low_timber 3 0 1; low_timber 3 0 3-4; flat_bed 3 0 2; iron_wheel 4 0 1; iron_wheel 0 0 1 0f; iron_wheel 4 0 4; iron_wheel 0 0 4 0f; boiler 2 0 0; twin_stack 2 1 0; " +
            "bunk 1 1 1; galley 3 1 1; glasshouse_iron 2 1 4; small_crate 3 1 2; railing 1 1 3 3; railing 3 1 3 1; post_lamp_gilded 1 1 4; post_lamp_gilded 3 1 4; step_ladder 2 0 5"),
    TRAWLER("Trawler", "Fills its net with fish as it sails",
            "hull 1-3 0 1-4; stern 1 0 0; stern 3 0 0; hull 2 0 0; hull 2 0 5; round_bow 1 0 5; round_bow 3 0 5; high_bow 2 0 6; trawl_net 2 1 0; " +
            "striped_sail 2 1 3; bench 2 1 4; flat_bed 2 1 1; crate 2 2 1; boiler 2 1 2; leaf_oars 4 0 3; leaf_oars 0 0 3 0f; post_lamp_gilded 1 1 4; post_lamp_gilded 3 1 4"),
    BALLOON("Airship", "Hovers, and goes anywhere",
            "deck 1-3 0 2; deck 2 0 1; deck 2 0 3-4; nose_timber 2 0 5; boiler 2 1 1; twin_burner 2 1 2; bench 2 1 4; long_bag 0 2 0; " +
            "long_bag 3 2 0; beam 2 2 1; gilded_propeller 2 1 0 2; horn 1 1 2; railing 3 1 2 1; post_lamp_gilded 2 1 5; " +
            "high_tail 2 0 0"),
    PLANE("Biplane", "Fast, and needs a road to take off",
            "long_timber 2 0 3; long_timber 2 0 1; twin_tail 2 0 0; boiler 2 1 4; bench 2 1 2; double_wing 3 0 4; " +
            "double_wing 1 0 4 0f; double_wing 3 1 4; double_wing 1 1 4 0f; light_wheel 3 0 3; light_wheel 1 0 3 0f; " +
            "light_wheel 3 0 1; light_wheel 1 0 1 0f; gilded_propeller 2 0 5; long_bolt 2 1 3; pennant 2 1 1");

    public final String title, about;
    private final List<Placed> parts;

    /**
     * @param parts each part's id without its {@code v_}, and where it goes across, up and along: a number or a range of them, then its
     *              turn if it has one, with an {@code f} for a part mirrored to the left side
     */
    VehicleStarter(String title, String about, String parts) {
        this.title = title;
        this.about = about;
        this.parts = read(parts);
    }

    private static List<Placed> read(String all) {
        List<Placed> out = new ArrayList<>();
        for (String one : all.split(";")) {
            String[] w = one.strip().split(" ");
            int[] x = range(w[1]), y = range(w[2]), z = range(w[3]);
            boolean flip = w.length > 4 && w[4].endsWith("f");
            int turn = w.length > 4 ? w[4].charAt(0) - '0' : 0;
            for (int j = y[0]; j <= y[1]; j++) for (int k = z[0]; k <= z[1]; k++) for (int i = x[0]; i <= x[1]; i++) out.add(new Placed("v_" + w[0], i, j, k, turn, flip));
        }
        return List.copyOf(out);
    }

    private static int[] range(String s) {
        int from = s.charAt(0) - '0';
        return new int[]{from, s.length() > 1 ? s.charAt(2) - '0' : from};
    }

    /** Whether it flies, which a town has to earn. */
    public boolean flies() {
        return this == BALLOON || this == PLANE;
    }

    /** The parts of it, in these colours. */
    public ShipLayout layout(VehicleLooks looks) {
        return new ShipLayout(title, parts, List.of(), looks.paint(), looks.accent());
    }
}
