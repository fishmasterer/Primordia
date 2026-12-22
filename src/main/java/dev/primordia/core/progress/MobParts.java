package dev.primordia.core.progress;

import java.util.List;
import java.util.Map;

/**
 * Parts you can learn from ordinary Minecraft animals and monsters (0.25.6): an evolved player who kills one now
 * and then finds a Genetic Sample of a part that animal is known for, one they don't have yet. Keyed by entity id.
 */
public final class MobParts {
    private MobParts() {}

    /** Chance per kill (credited to you or your pack) that a vanilla mob leaves a sample, when it has a part you lack. */
    public static final double SAMPLE_CHANCE = 0.15;

    private static String p(String id) { return "primordia:" + id; }

    private static final Map<String, List<String>> BY_MOB = Map.ofEntries(
            Map.entry("minecraft:cow", List.of(p("mouth_grazer"), p("detail_horns"), p("torso_belly"))),
            Map.entry("minecraft:mooshroom", List.of(p("mouth_grazer"), p("fungal_maw"), p("detail_horns"))),
            Map.entry("minecraft:sheep", List.of(p("body_fur"), p("mouth_grazer"), p("horns_ram"))),
            Map.entry("minecraft:goat", List.of(p("horns_ram"), p("leg_jumper"), p("chin_barbels"))),
            Map.entry("minecraft:pig", List.of(p("snout_barb"), p("ears_round"), p("leg_stout"))),
            Map.entry("minecraft:hoglin", List.of(p("mouth_tusks"), p("torso_hump"), p("leg_stout"))),
            Map.entry("minecraft:chicken", List.of(p("mouth_beak"), p("wing_stub"), p("detail_crest"))),
            Map.entry("minecraft:parrot", List.of(p("mouth_beak"), p("wing_feather"), p("detail_crest"))),
            Map.entry("minecraft:rabbit", List.of(p("ears_long"), p("leg_jumper"))),
            Map.entry("minecraft:fox", List.of(p("ears_pointed"), p("body_fur"), p("leg_fast"))),
            Map.entry("minecraft:wolf", List.of(p("mouth_fangs"), p("ears_pointed"), p("leg_fast"))),
            Map.entry("minecraft:cat", List.of(p("eyes_slit"), p("ears_pointed"), p("leg_padded"))),
            Map.entry("minecraft:ocelot", List.of(p("eyes_slit"), p("leg_padded"), p("leg_fast"))),
            Map.entry("minecraft:horse", List.of(p("leg_fast"), p("torso_ruff"), p("mouth_grazer"))),
            Map.entry("minecraft:donkey", List.of(p("ears_long"), p("leg_stout"))),
            Map.entry("minecraft:llama", List.of(p("mouth_spitter"), p("body_fur"), p("ears_long"))),
            Map.entry("minecraft:camel", List.of(p("torso_hump"), p("leg_strider"))),
            Map.entry("minecraft:polar_bear", List.of(p("body_fur"), p("arm_claw"), p("leg_padded"))),
            Map.entry("minecraft:panda", List.of(p("mouth_crusher"), p("body_fur"), p("ears_round"))),
            Map.entry("minecraft:turtle", List.of(p("body_shell"), p("leg_paddle"), p("mouth_beak"))),
            Map.entry("minecraft:armadillo", List.of(p("body_plates"), p("torso_shell"), p("arm_claw"))),
            Map.entry("minecraft:frog", List.of(p("leg_jumper"), p("eyes_stalk"))),
            Map.entry("minecraft:axolotl", List.of(p("detail_frill"), p("fin_tail"), p("leg_paddle"))),
            Map.entry("minecraft:cod", List.of(p("fin_side"), p("fin_tail"))),
            Map.entry("minecraft:salmon", List.of(p("fin_tail"), p("fin_dorsal"))),
            Map.entry("minecraft:tropical_fish", List.of(p("fin_dorsal"), p("fin_side"))),
            Map.entry("minecraft:pufferfish", List.of(p("detail_quills"), p("fin_side"))),
            Map.entry("minecraft:squid", List.of(p("fin_jet"), p("eyes_basic"))),
            Map.entry("minecraft:glow_squid", List.of(p("fin_jet"), p("eyes_glow"))),
            Map.entry("minecraft:dolphin", List.of(p("fin_dorsal"), p("fin_tail"), p("mouth_beak"))),
            Map.entry("minecraft:guardian", List.of(p("eyes_turret"), p("spikes_back"), p("fin_tail"))),
            Map.entry("minecraft:elder_guardian", List.of(p("eyes_turret"), p("spikes_back"), p("body_plates"))),
            Map.entry("minecraft:bat", List.of(p("wing_membrane"), p("ears_pointed"))),
            Map.entry("minecraft:phantom", List.of(p("wing_membrane"), p("eyes_glow"), p("tail_fins"))),
            Map.entry("minecraft:bee", List.of(p("mouth_proboscis"), p("wing_stub"), p("eyes_compound"))),
            Map.entry("minecraft:spider", List.of(p("leg_insect"), p("eyes_cluster"), p("mouth_mandibles"))),
            Map.entry("minecraft:cave_spider", List.of(p("leg_insect"), p("eyes_cluster"), p("mouth_fangs"))),
            Map.entry("minecraft:silverfish", List.of(p("torso_segments"), p("antennae"))),
            Map.entry("minecraft:endermite", List.of(p("torso_segments"), p("detail_antennae"))),
            Map.entry("minecraft:slime", List.of(p("acid_sac"))),
            Map.entry("minecraft:stray", List.of(p("quill_back"), p("hollow_bones"))),
            Map.entry("minecraft:creeper", List.of(p("leg_stout"), p("eyes_basic"))),
            Map.entry("minecraft:zombie", List.of(p("arm_grasper"), p("mouth_basic"))),
            Map.entry("minecraft:skeleton", List.of(p("hollow_bones"), p("arm_grasper"))),
            Map.entry("minecraft:enderman", List.of(p("leg_strider"), p("eyes_glow"), p("warp_gland"))),
            Map.entry("minecraft:blaze", List.of(p("eyes_glow"), p("spikes_back"))),
            Map.entry("minecraft:magma_cube", List.of(p("magma_treads"), p("cinder_hide"))),
            Map.entry("minecraft:strider", List.of(p("leg_strider"), p("magma_treads"))),
            Map.entry("minecraft:ghast", List.of(p("mouth_spitter"), p("eyes_basic"))),
            Map.entry("minecraft:ravager", List.of(p("horn_single"), p("head_jowls"), p("leg_armored"))),
            Map.entry("minecraft:sniffer", List.of(p("snout_barb"), p("torso_ruff"), p("arm_claw"))),
            Map.entry("minecraft:warden", List.of(p("ear_plates"), p("torso_ruff"), p("head_dome"))));

    /** The parts this mob is known for (empty for mobs with none). */
    public static List<String> of(String entityId) {
        return BY_MOB.getOrDefault(entityId, List.of());
    }

    /** Every mob that has parts, for tests and the journal. */
    public static java.util.Set<String> mobs() {
        return BY_MOB.keySet();
    }

    /** The part to drop, or null: on a roll under {@link #SAMPLE_CHANCE}, the first of {@code missing} by {@code pick}. */
    public static String pick(List<String> missing, double roll, int pick) {
        if (missing.isEmpty() || roll >= SAMPLE_CHANCE) return null;
        return missing.get(Math.floorMod(pick, missing.size()));
    }
}
