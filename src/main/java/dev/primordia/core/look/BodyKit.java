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
 * @param troop   how much younger or older than its species' grown animal it is drawn
 */
public record BodyKit(int index, PartArt art, double size, double wide, Set<String> visible, List<GeoModel.Bone> eyes, TroopBody troop) {
    public static final String PREFIX = "kit_";

    /** Whether a part id names a sculpted body. */
    public static boolean is(String partId) {
        return partId != null && partId.substring(partId.indexOf(':') + 1).startsWith(PREFIX);
    }

    /** The sculpted body a genome wears, or null. Only the first counts, and only if its art is there. */
    static BodyKit of(Genome g, PartLookup parts, Map<String, PartArt> arts, long seed, TroopBody troop) {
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
            return new BodyKit(i, art, size, p.shape() == null ? 1 : p.shape().width(), Set.copyOf(visible), List.copyOf(eyes), troop);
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
        Vec3 p = bone.pivot(), k = scale(groupOf(bone), 1);
        return group.at(p.x() * side * k.x(), p.y() * k.y(), p.z() * k.z());
    }

    /** How big the head is drawn. */
    double headSize() {
        return size * troop.head();
    }

    /** What the pieces of a group are stretched by; the body's also {@code longer} along the spine. */
    Vec3 scale(String group, double longer) {
        if (group.equals("head")) return new Vec3(headSize(), headSize(), headSize());
        double girth = size * wide * troop.girth(group);
        return new Vec3(girth, girth, size * longer);
    }

    /**
     * How far the cubes of one bone of the model reach along the body, in model pixels: {front, back} (-Z is toward
     * the head). {0, 0} if it has none.
     */
    public double[] reach(String bone) {
        double front = Double.MAX_VALUE, back = -Double.MAX_VALUE;
        for (GeoModel.Cube c : art.geo().bone(bone).map(GeoModel.Bone::cubes).orElse(List.of())) {
            front = Math.min(front, c.origin().z());
            back = Math.max(back, c.origin().z() + c.size().z());
        }
        return front > back ? new double[]{0, 0} : new double[]{front, back};
    }

    /** Whether the model has this bone to draw. */
    boolean has(String bone) {
        return visible.contains(bone);
    }
}
