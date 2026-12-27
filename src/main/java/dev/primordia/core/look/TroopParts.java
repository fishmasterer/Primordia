package dev.primordia.core.look;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The parts only a troop grows (docs/squads.md): the shield, horn, jaws, club, throat sac or trunk of its line. They are art and nothing else. No
 * creature can be made with one, so they are in no list of parts: only what draws troops looks them up, through {@link #with}.
 * Their art is in {@code assets/primordia/parts/troop_<name>}, the best of it in each of the {@link #STYLES}.
 */
public final class TroopParts {
    private TroopParts() {}

    public static final String PREFIX = "primordia:troop_";
    /** What a tribe's people wear begins with this ({@link KinWear}): art only too, and seated on a body the same way. */
    public static final String KIN = "primordia:kin_";
    /** The shapes a species' bone takes, the same for all its troops. */
    public static final List<String> STYLES = List.of("horned", "crested", "spined");

    /** The parts that are the same for every species: hair and hide have no bone to take a style, and tusks have one shape so far. */
    private static final List<String> SOFT = List.of("man", "sac", "tube", "gland", "stack", "crest", "tusk", "hump", "pincer", "hackle", "rump", "quill");

    public static boolean is(String partId) {
        return partId != null && (partId.startsWith(PREFIX) || partId.startsWith(KIN));
    }

    /** The part of a name in the list of troops, as a species of a style grows it: the plain ones, manes and mantles are the same for all. */
    public static String id(String name, String style) {
        int tier = name.charAt(name.length() - 1) - '0';
        return PREFIX + name + (tier < 4 || SOFT.stream().anyMatch(name::startsWith) ? "" : "_" + style);
    }

    /** A species' style: the one its own parts are of, or else any, always the same. */
    public static String style(Genome species) {
        for (var p : species.parts()) {
            if (p.partId().contains("horn") || p.partId().contains("antler") || p.partId().contains("tusk")) return "horned";
            if (p.partId().contains("crest") || p.partId().contains("frill") || p.partId().contains("sail")) return "crested";
            if (p.partId().contains("spike") || p.partId().contains("quill") || p.partId().contains("spine")) return "spined";
        }
        return STYLES.get(Math.floorMod(species.id().hashCode(), STYLES.size()));
    }

    /** Whether it is drawn as part of the mouth, so that blades on the jaw open with the bite. */
    static boolean onMouth(String partId) {
        return partId != null && partId.startsWith(PREFIX) && (List.of("horn", "jaws", "sac", "tube", "tusk", "pincer").stream().anyMatch(n -> partId.startsWith(n, PREFIX.length())));
    }

    /** Whether it is a helm or a crown, which is as wide as the head it is on. */
    static boolean crown(String partId) {
        return partId.equals(KIN + "lord_helm") || partId.equals(KIN + "ruler_crown");
    }

    /** How much smaller than it was drawn a part is worn: a blade no longer than the head it grows on. */
    static double trim(String partId) {
        return partId.startsWith("jaws_5", PREFIX.length()) ? 0.85 : 1;
    }

    /** How wide and how high a shield is at least, in widths and heights of the head it frames. The first is only a flap. */
    static double[] frame(String partId) {
        return switch (partId.charAt(PREFIX.length() + "shield_".length())) {
            case '2' -> new double[]{1.2, 1};
            case '3' -> new double[]{1.6, 1.5};
            case '4' -> new double[]{1.65, 1.5};
            default -> new double[]{1.8, 1.6};
        };
    }

    /** Whether a mantle's horn begins at this bone: {@code up1_0} or {@code up-1_0}, and the rest of it is numbered on from there. */
    static boolean hornRoot(String bone) {
        return bone.equals("up1_0") || bone.equals("up-1_0");
    }

    /** Whether a part is part of the jaw, and so keeps its place whatever it hides: it may only be drawn smaller. */
    static boolean onJaw(String partId) {
        return onMouth(partId) && !partId.startsWith("horn", PREFIX.length());
    }

    /** How big a part is at least, in sizes of the chest: tusks on a small head must still say what the troop is. */
    static double least(String partId) {
        return partId.startsWith("tusk", PREFIX.length()) ? 0.7 : 0;
    }

    /** How far over the back a part may rise, in heights of the shoulder: more for a better one, and so that the body still carries it. */
    static double rise(String partId) {
        if (partId.startsWith("club", PREFIX.length())) return 0.3;
        return partId.endsWith("_6") ? 1 : partId.endsWith("_5") ? 0.8 : 0.5;
    }

    /** The same parts, and the troops' as well. */
    public static PartLookup with(PartLookup parts) {
        return id -> is(id) ? Optional.of(new PartDefinition(id, PartSlot.DETAIL, 0, 0, new Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.5)) : parts.get(id);
    }

    /** The colour their tips are painted in the art, light to darkest: whoever's the troop is has its own there. */
    private static final int LIGHT = 0x8CE3BC, PLAIN = 0x3CBF92, DARK = 0x1F9C78, DARKEST = 0x166F61;

    /** The art with a side's colour on its tips. */
    static PartArt side(PartArt art, int rgb) {
        Img t = new Img(art.texture().w(), art.texture().h(), art.texture().argb().clone());
        for (int i = 0; i < t.argb().length; i++) {
            int c = t.argb()[i], to = switch (c & 0xFFFFFF) {
                case LIGHT -> mix(rgb, 0xFFFFFF, 0.4);
                case PLAIN -> rgb;
                case DARK -> mix(rgb, 0, 0.25);
                case DARKEST -> mix(rgb, 0, 0.45);
                default -> -1;
            };
            if (to >= 0) t.argb()[i] = c & 0xFF000000 | to;
        }
        return new PartArt(art.partId(), art.geo(), t, art.mask(), art.glow(), art.anim());
    }

    private static int mix(int a, int b, double share) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) Math.round((a >> s & 255) * (1 - share) + (b >> s & 255) * share) << s;
        return out;
    }
}
