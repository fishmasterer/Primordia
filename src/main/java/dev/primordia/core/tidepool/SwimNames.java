package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

/**
 * A species-style name for a micro-swimmer, read off its design, so the pool is full of different little species
 * instead of one name on everything: a colour word from its paint, a root from its most striking part (or its body
 * shape), and an ending for what it is (grazers end in -fry or -let, hunters in -maw or -jaw). The same design
 * always gets the same name, so look-alikes read as one species.
 */
public final class SwimNames {
    private SwimNames() {}

    private static final String[] COLOURS = {"Crimson", "Amber", "Golden", "Moss", "Jade", "Teal", "Azure", "Indigo", "Violet", "Rose"};

    public static String of(Genome g) {
        // The kinds that arrive with growth keep their kind name, so the chat line that announces one matches what
        // you then meet: a colour and the name ("Amber Stingbell"). The Gulper is one of a kind and has no colour.
        for (MicroSwimmers.Kind k : MicroSwimmers.Kind.values())
            if (k.fromStep > 0 && k.name.equals(g.name())) return k.role == MicroSwimmers.Role.APEX ? k.name : colour(g.paint().base()) + " " + k.name;
        boolean hunter = has(g, "mouth_fangs");
        String root = has(g, "eyes_stalk") ? "Stalk" : has(g, "eyes_compound") ? "Gem" : has(g, "mouth_filter") ? "Sieve"
                : has(g, "spikes_back") ? "Spine" : has(g, "fin_dorsal") ? (hunter ? "Sail" : "Crest") : has(g, "fin_side") ? "Wing"
                : g.segments().size() >= 4 ? "Ribbon" : g.maxRadius() >= 0.22 ? "Puff" : "Dart";
        int salt = (int) (Math.abs(g.id().getLeastSignificantBits()) % 2);
        String end = hunter ? (salt == 0 ? "maw" : "jaw") : (salt == 0 ? "fry" : "let");
        return colour(g.paint().base()) + " " + root + end;
    }

    static boolean has(Genome g, String part) {
        for (PartPlacement p : g.parts()) if (p.partId().equals("primordia:" + part)) return true;
        return false;
    }

    /** A colour word for an RGB colour, by hue; greys and near-blacks are "Pale" or "Dusk". */
    static String colour(int rgb) {
        float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
        if (hsb[1] < 0.15f) return hsb[2] > 0.6f ? "Pale" : "Dusk";
        return COLOURS[Math.min(COLOURS.length - 1, (int) (hsb[0] * COLOURS.length))];
    }
}
