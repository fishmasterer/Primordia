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
            Map.entry("minecraft:mooshroom", List.of(p("mooshroom_caps"), p("mouth_grazer"), p("fungal_maw"))),
            Map.entry("minecraft:sheep", List.of(p("woolly_fleece"), p("body_fur"), p("mouth_grazer"), p("horns_ram"))),
            Map.entry("minecraft:goat", List.of(p("horns_goat"), p("leg_jumper"), p("chin_barbels"), p("eyes_goat"))),
            Map.entry("minecraft:pig", List.of(p("snout_barb"), p("ears_round"), p("leg_stout"))),
            Map.entry("minecraft:hoglin", List.of(p("hoglin_mane"), p("mouth_tusks"), p("torso_hump"), p("leg_stout"))),
            Map.entry("minecraft:chicken", List.of(p("mouth_beak"), p("wing_stub"), p("detail_crest"))),
            Map.entry("minecraft:parrot", List.of(p("mouth_beak"), p("wing_feather"), p("detail_crest"))),
            Map.entry("minecraft:rabbit", List.of(p("ears_long"), p("leg_jumper"))),
            Map.entry("minecraft:fox", List.of(p("fox_brush"), p("ears_pointed"), p("body_fur"))),
            Map.entry("minecraft:wolf", List.of(p("mouth_fangs"), p("ears_pointed"), p("leg_fast"))),
            Map.entry("minecraft:cat", List.of(p("eyes_slit"), p("ears_pointed"), p("leg_padded"))),
            Map.entry("minecraft:ocelot", List.of(p("eyes_slit"), p("leg_padded"), p("leg_fast"))),
            Map.entry("minecraft:horse", List.of(p("leg_fast"), p("torso_ruff"), p("mouth_grazer"))),
            Map.entry("minecraft:donkey", List.of(p("ears_long"), p("leg_stout"))),
            Map.entry("minecraft:llama", List.of(p("mouth_spitter"), p("body_fur"), p("ears_long"))),
            Map.entry("minecraft:camel", List.of(p("torso_hump"), p("leg_strider"))),
            Map.entry("minecraft:polar_bear", List.of(p("body_fur"), p("arm_claw"), p("leg_padded"))),
            Map.entry("minecraft:panda", List.of(p("mouth_crusher"), p("body_fur"), p("ears_round"), p("eyes_masked"))),
            Map.entry("minecraft:turtle", List.of(p("body_shell"), p("leg_paddle"), p("mouth_beak"))),
            Map.entry("minecraft:armadillo", List.of(p("body_plates"), p("torso_shell"), p("arm_claw"), p("mouth_tube"))),
            Map.entry("minecraft:frog", List.of(p("leg_jumper"), p("eyes_stalk"), p("eyes_frog"), p("mouth_gape"))),
            Map.entry("minecraft:axolotl", List.of(p("detail_frill"), p("fin_tail"), p("axolotl_gills"))),
            Map.entry("minecraft:cod", List.of(p("fin_side"), p("fin_tail"))),
            Map.entry("minecraft:salmon", List.of(p("fin_tail"), p("fin_dorsal"))),
            Map.entry("minecraft:tropical_fish", List.of(p("fin_dorsal"), p("fin_side"))),
            Map.entry("minecraft:pufferfish", List.of(p("puffer_spines"), p("detail_quills"), p("fin_side"))),
            Map.entry("minecraft:squid", List.of(p("squid_arms"), p("fin_jet"), p("eyes_basic"), p("eyes_cuttle"))),
            Map.entry("minecraft:glow_squid", List.of(p("squid_arms"), p("fin_jet"), p("eyes_glow"))),
            Map.entry("minecraft:dolphin", List.of(p("fin_dorsal"), p("fin_tail"), p("mouth_beak"))),
            Map.entry("minecraft:guardian", List.of(p("guardian_spikes"), p("eyes_turret"), p("fin_tail"))),
            Map.entry("minecraft:elder_guardian", List.of(p("eyes_turret"), p("spikes_back"), p("body_plates"))),
            Map.entry("minecraft:bat", List.of(p("wing_membrane"), p("ears_pointed"))),
            Map.entry("minecraft:phantom", List.of(p("phantom_wings"), p("eyes_glow"), p("tail_fins"))),
            Map.entry("minecraft:bee", List.of(p("bee_stinger"), p("mouth_proboscis"), p("wing_insect"), p("eyes_compound"))),
            Map.entry("minecraft:spider", List.of(p("leg_insect"), p("eyes_cluster"), p("mouth_mandibles"))),
            Map.entry("minecraft:cave_spider", List.of(p("leg_insect"), p("eyes_cluster"), p("mouth_fangs"))),
            Map.entry("minecraft:silverfish", List.of(p("torso_segments"), p("antennae"))),
            Map.entry("minecraft:endermite", List.of(p("torso_segments"), p("detail_antennae"))),
            Map.entry("minecraft:slime", List.of(p("acid_sac"))),
            Map.entry("minecraft:stray", List.of(p("quill_back"), p("hollow_bones"))),
            Map.entry("minecraft:creeper", List.of(p("creeper_pods"), p("leg_stout"), p("eyes_basic"))),
            Map.entry("minecraft:zombie", List.of(p("arm_grasper"), p("mouth_basic"))),
            Map.entry("minecraft:skeleton", List.of(p("hollow_bones"), p("arm_grasper"))),
            Map.entry("minecraft:enderman", List.of(p("ender_arms"), p("leg_strider"), p("eyes_glow"), p("warp_gland"))),
            Map.entry("minecraft:blaze", List.of(p("blaze_rods"), p("eyes_glow"))),
            Map.entry("minecraft:magma_cube", List.of(p("magma_treads"), p("cinder_hide"))),
            Map.entry("minecraft:strider", List.of(p("strider_bristles"), p("leg_strider"), p("magma_treads"))),
            Map.entry("minecraft:ghast", List.of(p("mouth_spitter"), p("eyes_basic"))),
            Map.entry("minecraft:ravager", List.of(p("ravager_horns"), p("horn_single"), p("head_jowls"), p("leg_armored"))),
            Map.entry("minecraft:sniffer", List.of(p("mouth_snuffler"), p("snout_barb"), p("torso_ruff"), p("arm_claw"))),
            Map.entry("minecraft:warden", List.of(p("warden_horns"), p("warden_chest"), p("ear_plates"))),
            // Newer and other-dimension mobs (second vanilla audit, finding 2).
            Map.entry("minecraft:breeze", List.of(p("breeze_coil"), p("fin_jet"), p("hollow_bones"))),
            Map.entry("minecraft:shulker", List.of(p("shulker_lid"), p("torso_shell"), p("body_shell"))),
            Map.entry("minecraft:piglin", List.of(p("snout_barb"), p("brow_ridges"))),
            Map.entry("minecraft:piglin_brute", List.of(p("mouth_tusks"), p("snout_barb"), p("brow_ridges"))),
            Map.entry("minecraft:zombified_piglin", List.of(p("snout_barb"), p("head_jowls"))),
            Map.entry("minecraft:zoglin", List.of(p("hoglin_mane"), p("mouth_tusks"), p("torso_hump"))),
            Map.entry("minecraft:wither_skeleton", List.of(p("hollow_bones"), p("spikes_back"))),
            Map.entry("minecraft:bogged", List.of(p("hollow_bones"))),
            Map.entry("minecraft:drowned", List.of(p("fin_side"), p("arm_grasper"))),
            Map.entry("minecraft:husk", List.of(p("arm_grasper"), p("head_jowls"))),
            Map.entry("minecraft:witch", List.of(p("brow_ridges"))),
            Map.entry("minecraft:pillager", List.of(p("brow_ridges"), p("arm_grasper"))),
            Map.entry("minecraft:vindicator", List.of(p("brow_ridges"), p("head_jowls"))),
            Map.entry("minecraft:evoker", List.of(p("brow_ridges"), p("head_dome"))),
            Map.entry("minecraft:vex", List.of(p("wing_membrane"), p("wing_feather"))),
            Map.entry("minecraft:iron_golem", List.of(p("golem_fists"), p("brow_ridges"), p("arm_grasper"))),
            Map.entry("minecraft:snow_golem", List.of(p("head_dome"))),
            Map.entry("minecraft:tadpole", List.of(p("fin_tail"))),
            Map.entry("minecraft:mule", List.of(p("torso_hump"), p("leg_fast"))),
            Map.entry("minecraft:skeleton_horse", List.of(p("hollow_bones"), p("leg_fast"))),
            Map.entry("minecraft:zombie_horse", List.of(p("leg_fast"))),
            Map.entry("minecraft:trader_llama", List.of(p("mouth_spitter"), p("body_fur"))),
            Map.entry("minecraft:ender_dragon", List.of(p("wing_dragon"), p("horn_single"), p("tail_blade"), p("spikes_back"))),
            Map.entry("minecraft:wither", List.of(p("wither_heads"), p("hollow_bones"), p("spikes_back"))));

    /**
     * The two vanilla bosses, and the warden, as hard to bring down as either: the first one a player brings down always leaves a sample of a part they lack, once per
     * boss per player (balance guard: one sure sample, never more). That one is the first of its
     * parts they lack: the dragon's wings, the warden's horns.
     */
    public static final java.util.Set<String> BOSSES = java.util.Set.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden");

    /** The journal tally that remembers a boss already gave its sure sample. */
    public static String bossTally(String entityId) {
        return "boss_sample:" + entityId.substring(entityId.indexOf(':') + 1);
    }

    /** The chance a kill leaves a sample: sure for a boss not yet taken from, else {@link #SAMPLE_CHANCE}. */
    public static double chance(String entityId, boolean bossTaken) {
        return BOSSES.contains(entityId) && !bossTaken ? 1.0 : SAMPLE_CHANCE;
    }

    /**
     * Parts that are one Minecraft mob's own though fossils or chests hold them too: the Sniffer's snout and the Ender Dragon's wings. Plain
     * insect, feathered and skin wings aren't here: a beetle or a bird of any world has those.
     */
    private static final java.util.Set<String> ALSO_MOBS = java.util.Set.of(p("mouth_snuffler"), p("wing_dragon"));

    /**
     * Whether a part, of any tier, is a Minecraft mob's own. No wild creature wears one, on any world, and no creature or species that
     * wears one teaches it, a player's included: each player earns it from the mob.
     */
    public static boolean isMobs(String partId, dev.primordia.core.part.PartLookup parts) {
        String base = dev.primordia.core.part.PartTiers.baseOf(partId);
        return ALSO_MOBS.contains(base) || parts.get(base).filter(d -> d.unlock().type() == UnlockRule.Type.MOB).isPresent();
    }

    /** A body without the parts that are a Minecraft mob's own: what a kept creature goes wild with. The same body if it wears none. */
    public static dev.primordia.core.genome.Genome without(dev.primordia.core.genome.Genome body, dev.primordia.core.part.PartLookup parts) {
        for (int i = body.parts().size() - 1; i >= 0; i--)
            if (isMobs(body.parts().get(i).partId(), parts)) body = dev.primordia.core.genome.GenomeEdits.removePart(body, i);
        return body;
    }

    /** The parts this mob is known for (empty for mobs with none). */
    public static List<String> of(String entityId) {
        return BY_MOB.getOrDefault(entityId, List.of());
    }

    /** What breeding two of a kind teaches the first time: gentle beasts nobody should have to kill for it. */
    private static final Map<String, String> BRED = Map.ofEntries(
            Map.entry("minecraft:goat", p("horns_goat")), Map.entry("minecraft:axolotl", p("axolotl_gills")), Map.entry("minecraft:mooshroom", p("mooshroom_caps")),
            Map.entry("minecraft:bee", p("bee_stinger")), Map.entry("minecraft:fox", p("fox_brush")),
            Map.entry("minecraft:sniffer", p("mouth_snuffler")), Map.entry("minecraft:sheep", p("woolly_fleece")),
            Map.entry("minecraft:strider", p("strider_bristles")), Map.entry("minecraft:hoglin", p("hoglin_mane")));

    /** What mending a hurt one teaches the first time: nobody should have to kill a village's guard for it. */
    private static final Map<String, String> MENDED = Map.of("minecraft:iron_golem", p("golem_fists"));

    /** The part that mending this mob teaches a player who lacks it, or null. */
    public static String mended(String entityId) { return MENDED.get(entityId); }

    public static final String VILLAGER = "minecraft:villager", PILLAGER = "minecraft:pillager";
    private static final Map<String, String> ALLIED = Map.of(VILLAGER, p("arm_grasper"), PILLAGER, p("ravager_horns"));

    /** The part that being Allied with those of this kind teaches a player who lacks it, or null. */
    public static String allied(String entityId) { return ALLIED.get(entityId); }

    /** The part that breeding two of this mob teaches a player who lacks it, or null. */
    public static String bred(String entityId) { return BRED.get(entityId); }

    /** Where a part comes from, in words: its own rule's hint, and the breeding that teaches it, if any does. */
    public static String hint(dev.primordia.core.part.PartDefinition part) {
        for (var e : BRED.entrySet()) if (e.getValue().equals(part.id())) {
            String mob = e.getKey().substring(e.getKey().indexOf(':') + 1).replace('_', ' ');
            return "Breed two " + mob + (mob.equals("sheep") ? "" : mob.endsWith("x") ? "es" : "s") + ". " + part.unlock().hint();
        }
        for (var e : ALLIED.entrySet()) if (e.getValue().equals(part.id())) return "Be Allied with " + e.getKey().substring(e.getKey().indexOf(':') + 1) + "s. " + part.unlock().hint();
        return (MENDED.containsValue(part.id()) ? "Mend a hurt iron golem with an iron ingot. " : "") + part.unlock().hint();
    }

    /** Of the parts a player lacks, the ones to draw from: a mob's own part goes before the ones it shares with others, until the player has it. */
    public static List<String> ownFirst(List<String> missing, java.util.function.Predicate<String> own) {
        List<String> first = missing.stream().filter(own).toList();
        return first.isEmpty() ? missing : first;
    }

    /** Every mob that has parts, for tests and the journal. */
    public static java.util.Set<String> mobs() {
        return BY_MOB.keySet();
    }

    /** The part to drop, or null: on a roll under {@link #SAMPLE_CHANCE}, the first of {@code missing} by {@code pick}. */
    public static String pick(List<String> missing, double roll, int pick) {
        return pick(missing, roll, pick, SAMPLE_CHANCE);
    }

    /** As {@link #pick(List, double, int)} with its own chance (see {@link #chance}). */
    public static String pick(List<String> missing, double roll, int pick, double chance) {
        if (missing.isEmpty() || roll >= chance) return null;
        return missing.get(Math.floorMod(pick, missing.size()));
    }
}
