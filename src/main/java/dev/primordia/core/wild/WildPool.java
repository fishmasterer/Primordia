package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parts wild species and empires' peoples are drawn from, by when the world was begun (WildLooks).
 *
 * <p>A species is drawn from its seed again each time, and a draw from a longer list comes out as another animal. So a part added to a
 * biome's fossils, to the starter parts or to any other would change the species of every world already being played. Once a release is
 * out its list here stays as it is: worlds begun in it keep their species, and players find a new part all the same. New parts come to
 * the species of new worlds with a list of their own and the next number of WildLooks. {@code WildPoolTests} holds each list's species
 * to what they were. What a Minecraft mob is known by is on none of them (MobParts).
 */
public enum WildPool {
    /** Every world begun before 0.49.0. */
    FIRST("abyssal_hide abyssal_jaws abyssal_paddles abyssal_ribbons acid_sac*3 aerial_beak aerial_plumes aerial_sails aerial_talons antennae "
            + "arm_ape arm_breaker*3 arm_claw*3 arm_edge*3 arm_grasper*3 arm_monkey arm_pincer*3 arm_raptor arm_scythe*3 arm_shock*3 arm_tentacle "
            + "arm_walker back_ridge*3 beam_organ*3 body_fur*3 body_plates*3 body_shell*3 brow_ridges*3 cheek_spines*3 chin_barbels cilia*3 "
            + "cinder_hide*3 detail_antennae detail_antlers*3 detail_crest*3 detail_frill*3 detail_horns*3 detail_quills*3 detail_sail*3 "
            + "detail_tail_club*3 detail_tail_spikes*3 ear_plates ears_long ears_pointed ears_round eyes_almond eyes_basic eyes_beads "
            + "eyes_cluster eyes_compound eyes_dot eyes_glow eyes_lantern eyes_lidded eyes_orb eyes_slit eyes_stalk eyes_turret fin_dorsal*3 "
            + "fin_flipper fin_jet*3 fin_side*3 fin_tail*3 fungal_maw*3 gill_slits head_casque head_cowl head_dome head_jowls hollow_bones*3 "
            + "horn_single*3 horns_ram*3 ink_sac*3 kit_ape kit_browser kit_brute kit_centaur kit_crawler kit_crownback kit_drifter kit_glider "
            + "kit_harvester kit_hauler kit_home_ant kit_home_ape kit_home_beetle kit_home_bounder kit_home_brute kit_home_crawler "
            + "kit_home_critter kit_home_glypto kit_home_grazer kit_home_hopper kit_home_longneck kit_home_moa kit_home_newt kit_home_otter "
            + "kit_home_runner kit_home_sabrecat kit_home_skitter kit_home_stalker kit_home_strider kit_home_swimmer kit_home_tallneck "
            + "kit_home_tank kit_home_walker kit_home_woolly kit_hopper kit_jetter kit_lurer kit_monkey kit_prowler kit_raptor kit_rearer "
            + "kit_serpent kit_strutter kit_train kit_walker leg_ape leg_armored*3 leg_browser leg_centaur leg_crawler leg_fast*3 leg_hopper "
            + "leg_insect*3 leg_jumper*3 leg_monkey leg_padded*3 leg_paddle*3 leg_peg leg_pillar leg_prowler leg_raptor leg_stilt leg_stout*3 "
            + "leg_strider*3 leg_talon*3 leg_tentacle leg_walker lithic_lantern lithic_maw lithic_shell lithic_stilts lung_sac lure_light "
            + "magma_treads*3 mammoth_horn mammoth_pelt mammoth_pillars mammoth_tusks mouth_basic*3 mouth_beak*3 mouth_crusher*3 mouth_fangs*3 "
            + "mouth_filter*3 mouth_grazer*3 mouth_grin mouth_mandibles*3 mouth_muzzle mouth_petals mouth_proboscis*3 mouth_ring mouth_siphon "
            + "mouth_small mouth_spitter*3 mouth_sucker*3 mouth_tendrils mouth_tusks*3 mycel_creepers mycel_lures mycel_mantle mycel_snare "
            + "old_ones_crest*3 quill_back*3 rail_spine*3 scoria_crust scoria_grinder scoria_striders scoria_vents shock_fan*3 shock_horn*3 "
            + "shoulder_spurs*3 side_line slag_plates*3 slime_skin snout_barb*3 soul_howl*3 spark_gland*3 spikes_back*3 stun_gland*3 tail_blade*3 "
            + "tail_fins*3 thermal_sails*3 torso_belly torso_hump torso_keel torso_ruff torso_segments torso_shell warp_gland*3 wing_feather*3 "
            + "wing_membrane*3 wing_stub*3"),
    /** Worlds begun in 0.49.0 or later: with the mouths, eyes and wings new in it. */
    SECOND(FIRST.names + " eyes_doe eyes_frog eyes_gecko eyes_goat eyes_hawk eyes_masked eyes_owl mouth_duck_bill*3 mouth_gape*3 mouth_horn_beak*3 mouth_long_bill*3 "
            + "mouth_river_jaws*3 mouth_stag_jaws*3 mouth_tube*3 wing_great*3 wing_insect*3"),
    /**
     * Worlds begun in 0.50.0 or later: with the eight bodies new in it, which are two body plans of their own (BodyPlan) and a third
     * body for three of the old ones (WildDesigns.kitsOf).
     */
    THIRD(SECOND.names + " kit_home_brushtail kit_home_coiltail kit_home_crane kit_home_frillneck kit_home_gillhead kit_home_mantis kit_home_owl kit_home_stinger");

    /** The names of the parts, and how many tiers each had where it had more than one. */
    private final String names;
    private final Set<String> ids;

    WildPool(String names) {
        this.names = names;
        Set<String> out = new HashSet<>();
        for (String s : names.split(" ")) {
            String[] w = s.split("\\*");
            // As PartTiers.expand: a part with all its found tiers has the last one too.
            int tiers = w.length == 1 ? 1 : Integer.parseInt(w[1]) >= PartTiers.FOUND_MAX ? PartTiers.MAX : Integer.parseInt(w[1]);
            for (int t = 1; t <= tiers; t++) out.add(PartTiers.id("primordia:" + w[0], t));
        }
        ids = Set.copyOf(out);
    }

    /** How many of the body plans, from the first, the species are drawn on. */
    public int plans() { return this == THIRD ? BodyPlan.ALL.size() : BodyPlan.FIRST; }

    /** Whether the draws know a part. One from a data pack is its author's to answer for. */
    public boolean has(String partId) { return !partId.startsWith("primordia:") || ids.contains(partId); }

    /** These parts without the ones younger than the species, in the same order. */
    public List<PartDefinition> of(Collection<PartDefinition> parts) { return parts.stream().filter(d -> has(d.id())).toList(); }

    /**
     * Where a part goes in the draw, as in 0.48.0: any fin at the tail, and a higher tier by its slot alone. A pair fills two places of its slot and a
     * fin at the tail leaves no room for a tail end, so where a part goes decides what else the draw gives.
     */
    private static PartPlacement then(PartDefinition def, Genome g) {
        return def.slot().is(PartSlot.FIN) || PartTiers.tierOf(def.id()) > 1 ? GenomeEdits.slotPlacement(def, g) : GenomeEdits.defaultPlacement(def, g);
    }

    /** As {@link GenomeEdits#addPart}, for a draw. {@link #placed} sets the parts right once it is over. */
    static Genome add(Genome g, PartDefinition def) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.add(then(def, g));
        return g.withParts(parts);
    }

    /** A drawn species with each part that still is where the draw put it moved to its place of today, if the body has room for it there. */
    static Genome placed(Genome g, PartLookup lookup) {
        for (int i = 0; i < g.parts().size(); i++) {
            PartPlacement p = g.parts().get(i);
            PartDefinition def = lookup.get(p.partId()).orElse(null);
            if (def == null || def.slot().is(PartSlot.LEG)) continue; // a leg's place is by the legs there are
            PartPlacement was = then(def, g), now = GenomeEdits.defaultPlacement(def, g);
            if (was.equals(now) || p.seg() != was.seg() || p.angleDeg() != was.angleDeg() || p.mirror() != was.mirror()) continue;
            Genome moved = GenomeEdits.setPart(g, i, new PartPlacement(p.partId(), now.seg(), now.angleDeg(), p.offset(), p.scale(), now.mirror(),
                    p.shape().withRoll(now.shape().roll())));
            if (WildDesigns.valid(moved, lookup)) g = moved;
        }
        return g;
    }
}
