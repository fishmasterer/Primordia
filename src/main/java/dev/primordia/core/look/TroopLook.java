package dev.primordia.core.look;

import dev.primordia.core.civ.war.GuardRules.Kit;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How a troop's body looks at each tier (docs/squads.md). A foot soldier is its species at its plainest: the same body, legs,
 * mouth, eyes, hands and coat, and nothing else on it. Each tier then adds to that, until tier IV wears more than the species
 * was born with. Only a look: what a troop is and how strong it is come from its species' whole body and its tier, so no part
 * that is left off here changes either. Pure, and the same every time for the same species.
 */
public final class TroopLook {
    private TroopLook() {}

    /** How big a troop of each tier stands beside its species. */
    private static final double[] SIZE = {1, 0.92, 0.96, 1, 1.08};
    /** How much of the coat's second and third colours a tier shows; the rest is its first colour. */
    private static final double[] COAT = {1, 0.45, 0.8, 1, 1};
    /** Extras of its own that a tier II troop wears. Tier III wears them all. */
    private static final int OWN_AT_TWO = 1;
    /** Extras too small to show a tier by themselves. */
    private static final Set<String> SMALL = Set.of("primordia:chin_barbels", "primordia:brow_ridges", "primordia:cheek_spines", "primordia:head_jowls", "primordia:ink_sac",
            "primordia:spark_gland", "primordia:warp_gland", "primordia:cilia");

    /** A body this thick wears what it gains at full size, and a smaller one a smaller one. */
    private static final double FULL_GROWN = 0.42;

    /** What troops of each kind gain at tier II, and with each branch at tiers III and IV: the first two of these that aren't on the body yet. */
    private static final Map<String, List<String>> GAINS = Map.ofEntries(
            Map.entry("WARDEN", List.of("back_ridge", "brow_ridges")),
            Map.entry("WARDEN1", List.of("shoulder_spurs", "spikes_back", "back_ridge", "head_casque")),
            Map.entry("WARDEN2", List.of("horns_ram", "shoulder_spurs", "back_ridge", "horn_single")),
            Map.entry("BRAWLER", List.of("shoulder_spurs", "cheek_spines")),
            Map.entry("BRAWLER1", List.of("detail_horns", "detail_tail_club", "horn_single", "spikes_back")),
            Map.entry("BRAWLER2", List.of("tail_blade", "detail_quills", "cheek_spines", "spikes_back")),
            Map.entry("WATCHER", List.of("ear_plates", "detail_crest")),
            Map.entry("WATCHER1", List.of("detail_frill", "detail_quills", "detail_crest", "ear_plates")),
            Map.entry("WATCHER2", List.of("antennae", "detail_quills", "detail_crest", "ear_plates")),
            Map.entry("RUNNER", List.of("back_ridge", "ear_plates")),
            Map.entry("RUNNER1", List.of("tail_blade", "spikes_back", "back_ridge", "cheek_spines")),
            Map.entry("RUNNER2", List.of("detail_antlers", "back_ridge", "detail_crest", "ear_plates")));

    /**
     * @param species the species' whole body
     * @param tier    1 to 4
     * @param branch  1 or 2 from tier III on, 0 below it
     */
    public static Genome of(Genome species, Kit kind, int tier, int branch, PartLookup parts) {
        int t = Math.max(1, Math.min(PartTiers.MAX, tier));
        List<PartPlacement> on = new ArrayList<>();
        int own = 0;
        boolean shows = false;
        for (PartPlacement p : species.parts()) {
            PartDefinition d = parts.get(p.partId()).orElse(null);
            if (d == null) continue;
            if (!needed(d)) {
                if (++own > (t == 1 ? 0 : t == 2 ? OWN_AT_TWO : Integer.MAX_VALUE)) continue;
                shows |= !SMALL.contains(PartTiers.baseOf(d.id()));
            }
            on.add(tiered(p, t, parts));
        }
        Genome g = species.withParts(on);
        if (t == 2 && !shows) g = gain(g, kind.name(), 1, t, parts);
        if (t >= 3) g = gain(g, kind.name() + Math.max(1, Math.min(2, branch)), t - 2, t, parts);
        return sized(g, t);
    }

    /**
     * The same for the player's own species, which they made: it keeps every part they gave it at every tier, no part goes below
     * its own tier, and only the parts, the coat and the size show how good a troop is.
     */
    public static Genome own(Genome species, int tier, PartLookup parts) {
        int t = Math.max(1, Math.min(PartTiers.MAX, tier));
        return sized(species.withParts(species.parts().stream().map(p -> tiered(p, Math.max(t, PartTiers.tierOf(p.partId())), parts)).toList()), t);
    }

    private static Genome sized(Genome g, int t) {
        double size = SIZE[t];
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments().stream().map(s -> s.withRadius(s.radius() * size)).toList(), g.spineLength() * size,
                g.parts().stream().map(p -> GenomeEdits.withScale(p, p.scale() * size)).toList(), coat(g.paint(), COAT[t]), g.generation(), g.dnaSpent(), g.build());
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

    private static Genome gain(Genome g, String who, int n, int tier, PartLookup parts) {
        for (String name : GAINS.get(who)) {
            String id = "primordia:" + name;
            PartDefinition d = parts.get(id).orElse(null);
            if (n == 0) break;
            if (d == null || g.parts().stream().anyMatch(p -> PartTiers.baseOf(p.partId()).equals(id))) continue;
            Genome more = GenomeEdits.addPart(g, d);
            PartPlacement p = more.parts().get(more.parts().size() - 1);
            g = GenomeEdits.setPart(more, more.parts().size() - 1, tiered(GenomeEdits.withScale(p, Math.min(1, g.maxRadius() / FULL_GROWN)), tier, parts));
            n--;
        }
        return g;
    }

    /** The coat with its second and third colours drawn toward its first. */
    private static Paint coat(Paint p, double share) {
        return share >= 1 ? p : new Paint(p.base(), mix(p.base(), p.accent(), share), mix(p.base(), p.detail(), share), p.pattern());
    }

    private static int mix(int a, int b, double t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) {
            int x = a >> s & 0xFF, y = b >> s & 0xFF;
            out |= (int) Math.round(x + (y - x) * t) << s;
        }
        return out;
    }
}
