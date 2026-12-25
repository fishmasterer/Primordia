package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;

import java.util.Locale;
import java.util.Set;

/**
 * The headings the editor puts over parts of a list that do the same job, in the order they stand. Its words are
 * {@code vehicle.section.<key>} and, for what they do, {@code .hint}.
 */
public enum PartSection {
    BEDS, DECKS, TIMBER, IRON,
    SEATS, CABINS,
    PLATES,
    WHEELS, TRACKS, RAILS, LEGS,
    HULLS, OARS, SAILS, PADDLES,
    BAGS, BURNERS, WINGS, PROPELLERS, TAILS,
    ENGINES,
    RAMS, CATAPULTS, BOLTS, TOWERS,
    LOADS,
    MASTS, MUSIC,
    RIGS, BORES,
    FLAGS, BEASTS, FITTINGS, SHAPES,
    FLAMES, LAMPS;

    private static final Set<String> CLOTH = Set.of("v_awning", "v_bunting", "v_hanging_cloth", "v_kite_tail", "v_pennant", "v_square_flag", "v_streamers");
    private static final Set<String> ANIMAL = Set.of("v_antlers", "v_back_fin", "v_beak", "v_curled_horns", "v_ears", "v_feelers", "v_figurehead", "v_painted_eye", "v_scales", "v_side_fin",
            "v_spine_ridge", "v_straight_horn", "v_teeth", "v_tusks");
    private static final Set<String> PLAIN = Set.of("v_ball", "v_cube", "v_cylinder", "v_spire", "v_strut");

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The list a part is looked for in. What floats stands with the oars and sails, though it is a piece of a body. */
    public static Group list(VehiclePartSpec s) {
        return s.group() == Group.BODY && s.floats() > 0 ? Group.BOAT : s.group();
    }

    public static PartSection of(String id, VehiclePartSpec s) {
        return switch (list(s)) {
            case BODY -> s.bed() ? BEDS : s.deck() ? DECKS : id.contains("iron") ? IRON : TIMBER;
            case SEATS -> id.endsWith("_iron") || id.endsWith("_timber") ? CABINS : SEATS;
            case ARMOUR -> PLATES;
            case WHEELS -> s.step() ? LEGS : s.rail() ? RAILS : id.contains("track") ? TRACKS : WHEELS;
            case BOAT -> s.floats() > 0 ? HULLS : s.row() ? OARS : s.driven() ? PADDLES : SAILS;
            case AIR -> s.bag() > 0 ? BAGS : s.burner() ? BURNERS : s.wing() > 0 ? WINGS : s.driven() ? PROPELLERS : TAILS;
            case ENGINES -> ENGINES;
            case FIGHT -> switch (s.kin()) {
                case "ram" -> RAMS;
                case "catapult" -> CATAPULTS;
                case "siege_tower" -> TOWERS;
                default -> BOLTS;
            };
            case TRADE -> LOADS;
            case SWAY -> s.voice() > 0 ? MUSIC : MASTS;
            case HARVEST -> s.bore() ? BORES : RIGS;
            case LIGHTS -> id.equals("v_torch") || id.equals("v_lantern") || id.startsWith("v_candle") ? FLAMES : LAMPS;
            case LOOKS -> CLOTH.contains(id) ? FLAGS : ANIMAL.contains(id) ? BEASTS : PLAIN.contains(id) ? SHAPES : FITTINGS;
        };
    }
}
