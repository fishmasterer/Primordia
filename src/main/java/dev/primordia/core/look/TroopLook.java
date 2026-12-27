package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a troop looks at each tier (docs/squads.md): the same animal, from a calf at tier I to the biggest of its herd. A foot
 * soldier is its species at its plainest, with the same body, legs, mouth, eyes, hands and coat and nothing else on it. A line
 * with parts of its own then grows those, better ones at each tier, and the others show more of their species' own. Only a
 * look: what a troop is and how strong it is come from its species' whole body and its tier, so no part that is left off here
 * changes either. Pure, and the same every time for the same species.
 */
public final class TroopLook {
    private TroopLook() {}

    /**
     * What to draw.
     *
     * @param genome the body with its parts, some of them {@link TroopParts}
     * @param body   what a sculpted body's art is to be drawn with besides
     */
    public record Look(Genome genome, TroopBody body) {}

    /**
     * How old a body of a tier looks, each number beside its species' grown one.
     *
     * @param size   the whole animal's, on top of all the rest
     * @param eyes   on top of the head's
     * @param radii  how thick the body is, and {@code front} and {@code rear} its two halves on top of that
     * @param spine  how long it is, which everything but the head and the legs goes by
     * @param legs   how long they are, and {@code thick} how thick
     * @param colour how much of its coat's second and third colours shows, or past 1 how much stronger all of them are
     * @param droop  degrees the head hangs, and {@code level} how much of its own tilt is taken out
     */
    private record Age(double size, double head, double eyes, double radii, double front, double rear, double spine, double legs, double thick, double colour, double droop, double level) {
        Age with(Map<String, Double> o) {
            return new Age(size, o.getOrDefault("head", head), o.getOrDefault("eyes", eyes), o.getOrDefault("radii", radii), o.getOrDefault("front", front), o.getOrDefault("rear", rear), o.getOrDefault("spine", spine),
                    o.getOrDefault("legs", legs), o.getOrDefault("thick", thick), o.getOrDefault("colour", colour), o.getOrDefault("droop", droop), o.getOrDefault("level", level));
        }
    }

    private static final List<Age> AGES = List.of(
            new Age(0.8, 1.2, 1.3, 0.85, 1, 1, 0.9, 0.85, 0.9, 0.6, 10, 0),
            new Age(0.9, 1.1, 1.15, 0.92, 1, 1, 0.95, 0.92, 0.95, 0.8, 0, 0),
            new Age(1, 1, 1, 1, 1.05, 1, 1, 1, 1, 1, 0, 0),
            new Age(1.12, 1, 0.95, 1.05, 1.15, 1, 1.02, 1, 1.12, 1.1, 0, 0),
            new Age(1.25, 1, 0.9, 1.1, 1.25, 1, 1.05, 1, 1.25, 1.2, 0, 0),
            new Age(1.35, 1, 0.9, 1.05, 1.15, 1, 1.05, 1.1, 1.1, 1.2, 0, 0));
    /** A citizen in no squad: grown, but as plain as a foot soldier. */
    private static final Age CITIZEN = new Age(0.9, 0.92, 1, 0.92, 1, 1, 0.92, 0.92, 0.92, 0.45, 0, 0);
    /** Where along the spine the front half begins. */
    private static final double FRONT = 0.42;

    /** Extras of its own that a tier II troop wears. Tier III wears them all. */
    private static final int OWN_AT_TWO = 1;
    /** Extras too small to show a tier by themselves. */
    private static final Set<String> SMALL = Set.of("primordia:chin_barbels", "primordia:brow_ridges", "primordia:cheek_spines", "primordia:head_jowls", "primordia:ink_sac",
            "primordia:spark_gland", "primordia:warp_gland", "primordia:cilia");

    /** A body this thick wears what it gains at full size, and a smaller one a smaller one. */
    private static final double FULL_GROWN = 0.42;
    /** Where along the spine a line's own parts sit. */
    private static final Map<TroopBody.Fit, Double> SEAT = Map.of(TroopBody.Fit.SHIELD, 0.84, TroopBody.Fit.HEAD, 0.86, TroopBody.Fit.CHEST, 0.62, TroopBody.Fit.HIPS, 0.22, TroopBody.Fit.TAIL, 0.0, TroopBody.Fit.NOSE, 1.0);

    /**
     * @param species the species' whole body
     * @param troop   which it is; null for a citizen
     */
    public static Look of(Genome species, Troop troop, PartLookup parts) {
        int tier = troop == null ? 1 : troop.tier(), t = Math.max(1, Math.min(PartTiers.MAX, tier));
        boolean line = troop != null && !troop.lands().isEmpty();
        List<PartPlacement> on = new ArrayList<>();
        int own = 0;
        boolean shows = false;
        for (PartPlacement p : species.parts()) {
            PartDefinition d = parts.get(p.partId()).orElse(null);
            if (d == null) continue;
            if (!needed(d)) {
                if (++own > (t == 1 || line ? 0 : t == 2 ? OWN_AT_TWO : Integer.MAX_VALUE)) continue;
                shows |= !SMALL.contains(PartTiers.baseOf(d.id()));
            }
            on.add(tiered(p, t, parts));
        }
        Age age = troop == null ? CITIZEN : AGES.get(Math.min(AGES.size(), tier) - 1).with(troop.build());
        Genome g = aged(species.withParts(on), age, parts);
        Map<String, TroopBody.Fit> worn = new LinkedHashMap<>();
        if (line) {
            List<PartPlacement> grown = new ArrayList<>(g.parts());
            String style = TroopParts.style(species);
            troop.parts().forEach((name, fit) -> {
                String id = TroopParts.id(name, style);
                grown.add(new PartPlacement(id, SEAT.get(fit), 0, Vec3.ZERO, 1, false));
                worn.put(id, fit);
            });
            g = g.withParts(grown);
        }
        else if (t == 2 && !shows) g = gain(g, troop.gains(), 1, t, parts);
        else if (t >= 3) g = gain(g, troop.gains(), t - 2, t, parts);
        // The art of a sculpted body is drawn at the spine's size, and its pieces beside that.
        return new Look(g, new TroopBody(age.size, age.head / age.spine, age.eyes, age.radii * age.front / age.spine, age.radii * age.rear / age.spine, age.level, age.droop, worn, -1));
    }

    /** The body of a lord or a ruler: the biggest and strongest of its kind, with nothing on it that would hide what they wear. */
    public static Genome lord(Genome species, PartLookup parts) {
        List<PartPlacement> on = species.parts().stream().filter(p -> parts.get(p.partId()).filter(TroopLook::needed).isPresent()).toList();
        return aged(species.withParts(on), AGES.get(4), parts);
    }

    /** The body of the lord or ruler who wears this: their own build, and horns if they grew any. */
    public static Genome lord(Genome species, Dress who, PartLookup parts) {
        Genome g = lord(species, parts);
        if (who.build() != 0) {
            double thick = who.build() == 1 ? 1.18 : 0.84, spine = who.build() == 1 ? 0.95 : 1.08;
            g = new Genome(g.format(), g.id(), g.name(), g.author(), g.segments().stream().map(s -> s.withRadius(s.radius() * thick)).toList(), g.spineLength() * spine, g.parts(), g.paint(), g.generation(), g.dnaSpent(),
                    new BodyBuild(g.build().depth(), g.build().headWide() / thick, g.build().headTall() / thick));
        }
        return who.horns() == 0 ? g : wearing(g, "primordia:detail_horns", (who.horns() == 1 ? 0.6 : 1) * Math.min(1, g.maxRadius() / FULL_GROWN), 1, parts);
    }

    private static Genome aged(Genome g, Age a, PartLookup parts) {
        String kit = g.parts().stream().map(PartPlacement::partId).filter(BodyKit::is).findFirst().orElse("");
        List<PartPlacement> on = g.parts().stream().map(p -> {
            PartSlot s = parts.get(p.partId()).orElseThrow().slot();
            // A sculpted head sizes the eyes and the mouth itself, all but the eyes of one that keeps its species' own.
            if (s.is(PartSlot.EYES)) return GenomeEdits.withScale(p, p.scale() * (kit.isEmpty() ? a.head * a.eyes : kit.contains(":kit_home_") ? 1 : a.head));
            if (s.is(PartSlot.MOUTH)) return GenomeEdits.withScale(p, p.scale() * (kit.isEmpty() ? a.head : 1));
            if (s.isLocomotion() && !BodyKit.is(p.partId())) return GenomeEdits.withScale(p, p.scale() * a.legs).withShape(p.shape().withWidth(p.shape().width() * a.thick / a.legs));
            return GenomeEdits.withScale(p, p.scale() * a.spine);
        }).toList();
        // A plain head goes by the chest.
        BodyBuild b = g.build();
        double head = a.head / (a.radii * a.front);
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments().stream().map(s -> s.withRadius(s.radius() * a.radii * (s.t() > FRONT ? a.front : a.rear))).toList(), g.spineLength() * a.spine,
                on, coat(g.paint(), a.colour), g.generation(), g.dnaSpent(), new BodyBuild(b.depth(), b.headWide() * head, b.headTall() * head));
    }

    /** What even the plainest troop keeps: the body it stands, walks, sees and eats with, its hands, and a shooter's shot. */
    private static boolean needed(PartDefinition d) {
        PartSlot s = d.slot();
        return s.isLocomotion() || s.is(PartSlot.MOUTH) || s.is(PartSlot.EYES) || s.is(PartSlot.ARM) || BodyKit.is(d.id()) || d.id().contains(":ears_")
                || Shot.isRanged(d.abilities());
    }

    /** The part as it is at a tier: the nearest there is, down as well as up. */
    private static PartPlacement tiered(PartPlacement p, int tier, PartLookup parts) {
        String base = PartTiers.baseOf(p.partId());
        for (int t = tier; t >= 1; t--) {
            String id = PartTiers.id(base, t);
            if (parts.get(id).isPresent()) return new PartPlacement(id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape());
        }
        return p;
    }

    private static Genome gain(Genome g, List<String> from, int n, int tier, PartLookup parts) {
        for (String name : from) {
            if (n == 0) break;
            Genome more = wearing(g, "primordia:" + name, Math.min(1, g.maxRadius() / FULL_GROWN), tier, parts);
            if (more != g) n--;
            g = more;
        }
        return g;
    }

    /** The body with one more part, last, or as it is if it has one or there is none. */
    private static Genome wearing(Genome g, String id, double size, int tier, PartLookup parts) {
        PartDefinition d = parts.get(id).orElse(null);
        if (d == null || g.parts().stream().anyMatch(p -> PartTiers.baseOf(p.partId()).equals(id))) return g;
        if (d.slot().is(PartSlot.MOUTH)) g = g.withParts(g.parts().stream().filter(p -> parts.get(p.partId()).filter(o -> o.slot().is(PartSlot.MOUTH)).isEmpty()).toList()); // one mouth, not two
        Genome more = GenomeEdits.addPart(g, d);
        int last = more.parts().size() - 1;
        return GenomeEdits.setPart(more, last, tiered(GenomeEdits.withScale(more.parts().get(last), size), tier, parts));
    }

    /** The coat with its second and third colours drawn toward its first, or all of them stronger. */
    private static Paint coat(Paint p, double share) {
        return share > 1 ? new Paint(stronger(p.base(), share), stronger(p.accent(), share), stronger(p.detail(), share), p.pattern())
                : share == 1 ? p : new Paint(p.base(), mix(p.base(), p.accent(), share), mix(p.base(), p.detail(), share), p.pattern());
    }

    private static int stronger(int c, double by) {
        int grey = (int) Math.round(0.3 * (c >> 16 & 0xFF) + 0.59 * (c >> 8 & 0xFF) + 0.11 * (c & 0xFF));
        return mix(grey << 16 | grey << 8 | grey, c, by);
    }

    private static int mix(int a, int b, double t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) {
            int x = a >> s & 0xFF, y = b >> s & 0xFF;
            out |= (int) Math.max(0, Math.min(255, Math.round(x + (y - x) * t))) << s;
        }
        return out;
    }
}
