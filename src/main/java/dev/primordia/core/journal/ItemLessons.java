package dev.primordia.core.journal;

import dev.primordia.core.voyage.headquarters.Livery;

import java.util.Map;
import java.util.Optional;

/**
 * Which How-to page teaches each Primordia item (feature-discovery plan, step 2). Holding the journal key over an
 * item in any inventory opens its page, and its tooltip says so, the way Create's Ponder and AE2's guide do it.
 * Keyed by the item's path ("bone_whistle"). {@code FeatureDiscoveryGameTests} fails the build when a registered
 * item is in neither map, so a new item can't ship untaught.
 */
public final class ItemLessons {
    private ItemLessons() {}

    /** Item path to the guide page that teaches it. */
    public static final Map<String, String> PAGES = withBlocks(Map.ofEntries(
            // Tide Pool
            Map.entry("drift_meat", "tidepool_grow"),
            Map.entry("drift_plant", "tidepool_grow"),
            // Creature
            Map.entry("nest", "nest"),
            Map.entry("fossil", "editor"),
            Map.entry("genetic_sample", "editor"),
            Map.entry("nether_fossil", "nether"),
            Map.entry("bone_whistle", "pack"),
            Map.entry("goal_scent", "growing"),
            Map.entry("journal", "journal"),
            Map.entry("migration_scent", "migration"),
            Map.entry("herd_nest", "herd_nests"),
            Map.entry("creature_egg", "eggs"),
            Map.entry("scent_post", "territory"),
            Map.entry("species_banner", "territory"),
            Map.entry("feeding_trough", "territory"),
            Map.entry("feast_cake", "territory"),
            // Tribe
            Map.entry("species_card", "tribe"),
            Map.entry("seam_pick", "handy"),
            Map.entry("fossil_bench", "handy"),
            Map.entry("lair_rumour", "handy"),
            Map.entry("ration_mash", "creature_care"),
            Map.entry("pack_ration", "creature_care"),
            Map.entry("totem", "tribe"),
            Map.entry("pen_post", "creature_care"),
            Map.entry("hut_stake", "huts"),
            Map.entry("building_plans", "huts"),
            Map.entry("painted_planks", "huts"),
            Map.entry("tribe_pennant", "huts"),
            Map.entry("straw_bed", "huts"),
            Map.entry("kelp_bed", "nest"),
            Map.entry("moss_bed", "nest"),
            Map.entry("air_sac", "meeting_stones"),
            Map.entry("kelp_wrap", "meeting_stones"),
            Map.entry("glow_jar", "meeting_stones"),
            Map.entry("shell_bed", "sea"),
            Map.entry("shell_meat", "sea"),
            Map.entry("teal_anemone", "sea"),
            Map.entry("rose_anemone", "sea"),
            Map.entry("amber_anemone", "sea"),
            Map.entry("violet_anemone", "sea"),
            Map.entry("gold_tube_sponge", "sea"),
            Map.entry("violet_tube_sponge", "sea"),
            Map.entry("grub_nest", "caves"),
            Map.entry("grubs", "caves"),
            Map.entry("gift_bundle", "gifts"),
            Map.entry("hide_drum", "rival_music"),
            Map.entry("reed_flute", "rival_music"),
            Map.entry("tusk_horn", "rival_music"),
            Map.entry("barter_stump", "gifts"),
            // Role tools and the Job Board: the jobs page will take these over when it lands.
            Map.entry("hide_headdress", "outfits"),
            Map.entry("hide_mantle", "outfits"),
            Map.entry("hide_kilt", "outfits"),
            Map.entry("hide_wraps", "outfits"),
            Map.entry("fang_bead", "outfits"),
            Map.entry("feather_bead", "outfits"),
            Map.entry("seed_bead", "outfits"),
            Map.entry("stone_bead", "outfits"),
            Map.entry("tribe_basket", "jobs"),
            Map.entry("tribe_mallet", "jobs"),
            Map.entry("tribe_spear", "jobs"),
            Map.entry("tribe_shield", "jobs"),
            Map.entry("giant_bone", "giants"),
            Map.entry("giant_club", "giants"),
            Map.entry("giant_axe", "giants"),
            Map.entry("giant_war_spear", "giants"),
            Map.entry("tribe_club", "huts"),
            Map.entry("tribe_axe", "huts"),
            Map.entry("tribe_war_spear", "huts"),
            Map.entry("tribe_fishing_spear", "jobs"),
            Map.entry("tribe_chief_staff", "tribe_tools"),
            Map.entry("alarm_drum", "tribe_tools"),
            Map.entry("tribe_pack", "jobs"),
            Map.entry("tribe_bow", "jobs"),
            Map.entry("trade_tally", "jobs"),
            Map.entry("job_board", "jobs"),
            // Civilization
            Map.entry("town_hall", "town_hall"),
            Map.entry("world_monument", "conquest"),
            Map.entry("hall_desk", "town"),
            Map.entry("town_chest", "goods"),
            Map.entry("town_blueprint", "own_buildings"),
            Map.entry("cheer", "building"),
            Map.entry("protest_sign", "mood"),
            Map.entry("atlas", "cities"),
            Map.entry("claim_post", "cities"),
            Map.entry("signal_post", "travel"),
            Map.entry("anthem_stand", "anthem"),
            Map.entry("scene_stand", "scenes"),
            Map.entry("waystation", "travel"),
            Map.entry("survey_flag", "travel"),
            Map.entry("shaper_stake", "travel"),
            Map.entry("vehicle_workshop", "vehicles"),
            Map.entry("field_workshop", "own_vehicles"),
            Map.entry("loading_post", "hauling"),
            Map.entry("charter", "charters"),
            Map.entry("guard_post", "defence"),
            Map.entry("war_banner", "siege"),
            Map.entry("field_stakes", "battle_defences"),
            Map.entry("field_barricade", "battle_defences"),
            Map.entry("siege_ladder", "siege_vehicles"),
            Map.entry("ballista", "defence"),
            Map.entry("wall_catapult", "defence"),
            Map.entry("fire_pots", "defence"),
            Map.entry("spire_stone", "spire"),
            Map.entry("star_core", "spire"),
            // Voyage
            Map.entry("launch_pad", "voyage"),
            Map.entry("deck_plate", "voyage"),
            Map.entry("dock_panel", "voyage"),
            Map.entry("survey_lens", "planets"),
            Map.entry("ship_plan", "dry_dock"),
            Map.entry("starseed", "kiln"),
            Map.entry("kiln_fire", "kiln"),
            Map.entry("gear_shield_band", "gear"),
            Map.entry("gear_jump_pack", "gear"),
            Map.entry("gear_glider", "gear"),
            Map.entry("gear_striders", "gear"),
            Map.entry("gear_mender", "gear"),
            Map.entry("gear_pack_caller", "gear"),
            Map.entry("relic", "planets"),
            Map.entry("relic_case", "planets"),
            Map.entry("waymark_rubbing", "planets"),
            Map.entry("monolith", "planet_peoples"),
            Map.entry("breaker_charge", "world_breaker"),
            Map.entry("ship_locker", "ship_inside"),
            Map.entry("spice_rack", "ship_inside"),
            Map.entry("cold_box", "ship_inside"),
            Map.entry("stock_pot", "ship_inside"),
            Map.entry("mender", "ship_inside"),
            Map.entry("parts_bin", "ship_inside"),
            Map.entry("welding_arm", "ship_inside"),
            Map.entry("coolant_tank", "ship_inside"),
            Map.entry("fuse_box", "ship_inside"),
            Map.entry("flywheel", "ship_inside"),
            Map.entry("healing_lamp", "ship_inside"),
            Map.entry("herb_cabinet", "ship_inside"),
            Map.entry("tide_cradle", "ship_inside"),
            Map.entry("recorder", "ship_inside"),
            Map.entry("sample_fridge", "ship_inside"),
            Map.entry("study_lens", "ship_inside"),
            Map.entry("watch_bell", "ship_inside"),
            Map.entry("star_glass", "ship_inside"),
            Map.entry("price_radio", "ship_inside"),
            Map.entry("aiming_scope", "ship_inside"),
            Map.entry("range_finder", "ship_inside"),
            Map.entry("shell_hoist", "ship_inside"),
            Map.entry("outpost_kit", "colonies"),
            Map.entry("uber_turret", "raiders"),
            Map.entry("embassy", "diplomacy"),
            Map.entry("emitter", "terraforming"),
            Map.entry("air_pump", "terraforming"),
            Map.entry("air_vent", "terraforming"),
            Map.entry("heater", "terraforming"),
            Map.entry("cooler", "terraforming"),
            Map.entry("water_pump", "terraforming"),
            Map.entry("drain", "terraforming"),
            Map.entry("lost_cargo", "empires"),
            Map.entry("ship_log", "empires"),
            Map.entry("moonsalt", "empires"),
            Map.entry("brinepearl", "empires"),
            Map.entry("emberpepper", "empires"),
            Map.entry("frostclove", "empires"),
            Map.entry("glowmace", "empires"),
            Map.entry("skyanise", "empires"),
            Map.entry("dustroot", "empires")));

    /** Each planet mineral and all that is made of it, and the blocks each empire builds its capital of. */
    private static Map<String, String> withBlocks(Map<String, String> pages) {
        Map<String, String> all = new java.util.HashMap<>(pages);
        for (var m : dev.primordia.core.galaxy.PlanetMinerals.Mineral.values()) for (String of : java.util.List.of("", "_seam", "_block", "_bricks", "_brick_stairs", "_brick_slab", "_lamp")) all.put(m.id + of, "small_finds");
        for (String set : Livery.SETS.values()) for (String piece : Livery.PIECES) all.put(set + "_" + piece, "empires");
        return Map.copyOf(all);
    }

    /** Items with no page on purpose, and why. */
    public static final Map<String, String> NO_PAGE = Map.of(
            "raid_torch", "what a rival's raiders carry at night, never held by a player",
            "wish_call", "an icon a wild creature shows over its head, never held",
            "wish_dance", "an icon a wild creature shows over its head, never held",
            "wish_flare", "an icon a wild creature shows over its head, never held",
            "wish_glow", "an icon a wild creature shows over its head, never held",
            "call_horn", "retired: the Bone Whistle calls your team now; kept for old saves");

    /** The page that teaches this item ("pack" for "bone_whistle"), if any. */
    public static Optional<String> pageFor(String itemPath) {
        return Optional.ofNullable(PAGES.get(itemPath));
    }
}
