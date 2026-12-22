package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A sculpted body: a hand-built model drawn in place of the seven plain boxes of the body kit, so a creature can have
 * a head that is not a cube, a layered torso and skin painted for it. A genome wears one as a body part whose id
 * starts with {@code kit_} (tools/art/redesign/sculpt.py draws them). It rides the same posed frames as the boxes do,
 * so the spine, the head's look, the tail's sway, the bite and the blink all carry over.
 *
 * <p>The model's bones, each drawn about the middle of the box it replaces (-Z toward the head, +Y toward the back):
 * {@code tail3}, {@code tail2}, {@code tail1}, {@code hips}, {@code chest}, {@code neck} and {@code head}. Bones
 * under them follow. Some names mean something:
 * <ul>
 *   <li>{@code jaw} opens with the bite, a yawn and a chew; a clip named bite, idle or flare plays as on a part.</li>
 *   <li>{@code whip*} and {@code barbel*} sway by themselves, and {@code ear*} flick ({@link DetailMotion}).</li>
 *   <li>{@code at_eye*} hold no cubes: each is where an eye goes (and its mirror image, unless it is on the
 *       midline), facing the way the bone is turned. Without any, eyes sit where they would on a box head.</li>
 *   <li>{@code altA0_...}, {@code altA1_...}: only one of the bones of a letter is drawn, picked by the species, so
 *       two species on one body differ. {@code meat_...} is drawn on a meat eater only and {@code plant_...} on the
 *       rest.</li>
 * </ul>
 * The head's own mouth stands in for the mouth part's art, which is not drawn.
 *
 * @param index   which of the genome's placements it is
 * @param size    how big it is drawn (the placement's scale), and wide how much broader the torso is than that
 * @param visible the bones that are drawn on this creature
 * @param eyes    the eye places
 */
public record BodyKit(int index, PartArt art, double size, double wide, Set<String> visible, List<GeoModel.Bone> eyes) {
    public static final String PREFIX = "kit_";

    /** Whether a part id names a sculpted body. */
    public static boolean is(String partId) {
        return partId != null && partId.substring(partId.indexOf(':') + 1).startsWith(PREFIX);
    }

    /** The legs sculpted to go with the bodies of the home planet: which leg's drawing each body's legs take. */
    private static final Map<String, String> HOME_LEGS = Map.ofEntries(
            Map.entry("kit_home_grazer", "leg_browser"), Map.entry("kit_home_tank", "leg_pillar"), Map.entry("kit_home_stalker", "leg_prowler"),
            Map.entry("kit_home_crawler", "leg_prowler"), Map.entry("kit_home_runner", "leg_raptor"), Map.entry("kit_home_hopper", "leg_hopper"),
            Map.entry("kit_home_critter", "leg_monkey"), Map.entry("kit_home_longneck", "leg_pillar"), Map.entry("kit_home_brute", "leg_pillar"),
            Map.entry("kit_home_skitter", "leg_crawler"), Map.entry("kit_home_strider", "leg_browser"));

    /** The id of the leg whose drawing a leg takes on this genome's body: its own, unless the body has legs sculpted for it. */
    static String legOn(Genome g, String legId) {
        for (PartPlacement p : g.parts()) {
            if (!is(p.partId())) continue;
            String leg = HOME_LEGS.get(p.partId().substring(p.partId().indexOf(':') + 1));
            return leg == null ? legId : p.partId().substring(0, p.partId().indexOf(':') + 1) + leg;
        }
        return legId;
    }

    /** The id of the eyes whose drawing a pair of eyes takes on this genome's body: its own, unless the body is one of the home planet's, whose faces are sculpted for flat eyes. */
    static String eyesOn(Genome g, String eyesId) {
        for (PartPlacement p : g.parts()) {
            if (!is(p.partId())) continue;
            int colon = p.partId().indexOf(':');
            if (!HOME_LEGS.containsKey(p.partId().substring(colon + 1)) && !p.partId().substring(colon + 1).equals("kit_home_swimmer")) return eyesId;
            return p.partId().substring(0, colon + 1) + (Math.floorMod(g.id().hashCode(), 2) == 0 ? "eyes_orb" : "eyes_dot");
        }
        return eyesId;
    }

    /** The sculpted body a genome wears, or null. Only the first counts, and only if its art is there. */
    static BodyKit of(Genome g, PartLookup parts, Map<String, PartArt> arts, long seed) {
        Diet diet = Diet.NONE;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot().is(PartSlot.MOUTH)) diet = diet.combine(def.diet());
        }
        for (int i = 0; i < g.parts().size(); i++) {
            PartPlacement p = g.parts().get(i);
            PartArt art = arts.get(p.partId());
            if (art == null || !is(p.partId()) || art.geo().bone("chest").isEmpty()) continue;
            GeoModel geo = art.geo();
            // How many choices each letter has, then which one this species takes.
            Map<Character, Integer> count = new HashMap<>();
            for (GeoModel.Bone b : geo.bones()) {
                int[] alt = alt(b.name());
                if (alt != null) count.merge((char) alt[0], alt[1] + 1, Math::max);
            }
            Set<String> visible = new HashSet<>();
            List<GeoModel.Bone> eyes = new ArrayList<>();
            for (GeoModel.Bone b : geo.bones()) {
                boolean show = true;
                for (GeoModel.Bone k = b; k != null && show; k = k.parent() == null ? null : geo.bone(k.parent()).orElse(null)) {
                    String n = k.name();
                    int[] alt = alt(n);
                    if (alt != null) show = (int) (Quirks.hash(seed, 71, alt[0], 0) * count.get((char) alt[0])) % count.get((char) alt[0]) == alt[1];
                    else if (n.startsWith("meat_")) show = diet == Diet.CARNIVORE;
                    else if (n.startsWith("plant_")) show = diet != Diet.CARNIVORE;
                }
                if (!show) continue;
                visible.add(b.name());
                if (b.name().startsWith("at_eye")) eyes.add(b);
            }
            double size = Math.max(0.5, Math.min(1.5, p.scale()));
            return new BodyKit(i, art, size, p.shape() == null ? 1 : p.shape().width(), Set.copyOf(visible), List.copyOf(eyes));
        }
        return null;
    }

    /** {letter, choice} of a bone named like altB2_crest, or null. */
    private static int[] alt(String name) {
        if (name.length() < 5 || !name.startsWith("alt") || !Character.isUpperCase(name.charAt(3)) || !Character.isDigit(name.charAt(4))) return null;
        return new int[]{name.charAt(3), name.charAt(4) - '0'};
    }

    /** The group (hips, chest, head and so on) a bone is drawn with: the top of its line of parents. */
    String groupOf(GeoModel.Bone bone) {
        GeoModel.Bone b = bone;
        while (b.parent() != null && !b.parent().equals("socket") && art.geo().bone(b.parent()).isPresent()) b = art.geo().bone(b.parent()).get();
        return b.name();
    }

    /** Where a bone's pivot is on its group's frame, on the right ({@code side} 1) or mirrored to the left (-1). */
    Vec3 on(CreatureLook.Frame group, GeoModel.Bone bone, double side) {
        double girth = size * wide;
        Vec3 p = bone.pivot();
        boolean head = groupOf(bone).equals("head");
        return group.at(p.x() * side * (head ? size : girth), p.y() * (head ? size : girth), p.z() * size);
    }

    /** Whether the model has this bone to draw. */
    boolean has(String bone) {
        return visible.contains(bone);
    }
}
