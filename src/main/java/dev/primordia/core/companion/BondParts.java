package dev.primordia.core.companion;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * What a companion grows as its bond grows (Sky, 29 Dec 2026: "tier increases give them parts"): at each tier above Wary its owner picks
 * one of three parts, for good. They take the place of the health and attack a bond used to add unseen. No legs, arms, wings or fins:
 * its speed, its jump and its height stay as they are. What the four of them make of its Might is capped, so that a friend
 * from the first day doesn't outgrow the Creature stage's bosses.
 */
public final class BondParts {
    private BondParts() {}

    public static final int CHOICES = 3;
    /** The most that all of a companion's grown parts make of the Might it was born with. A full bond's 20% more health and attack made 1.2 of it. */
    public static final double MOST_MIGHT = 1.3;

    /** The most after so many parts: a share of it at each tier, so that one strong pick doesn't leave the later tiers without a choice. */
    static double most(int grown) { return 1 + (MOST_MIGHT - 1) * Math.min(1, (grown + 1) / 5.0); }

    private static final Set<String> HORNS = Set.of("horn_single", "horns_ram", "detail_horns", "detail_antlers", "horns_goat", "warden_horns");
    private static final Set<String> TAILS = Set.of("tail_blade", "detail_tail_club");
    /** Where they grow: one of each is offered while there is one, so that the three differ at a glance. */
    private static final List<List<String>> GROUPS = List.of(
            List.of("horn_single", "horns_ram", "detail_horns", "detail_antlers", "detail_frill", "detail_crest", "ear_plates", "antennae", "cheek_spines", "chin_barbels"),
            List.of("detail_quills", "shoulder_spurs", "spikes_back", "back_ridge", "body_plates", "torso_ruff", "torso_hump"),
            List.of("tail_blade", "detail_tail_club"));

    /** How many parts it may still pick: one for each tier above Wary, less what it has grown. */
    public static int owed(Bond.Tier tier, int grown) { return Math.max(0, tier.ordinal() - grown); }

    /**
     * The parts to choose from now, up to {@link #CHOICES}: the same ones however often it is asked, and other ones after the next pick.
     *
     * @param grown the ids of those it has grown from its bond already
     */
    public static List<String> offer(Genome body, List<String> grown, PartLookup parts, long seed) {
        Random rng = new Random(seed * 31 + grown.size() * 7919L);
        List<List<String>> groups = new ArrayList<>();
        for (List<String> g : GROUPS) {
            List<String> all = new ArrayList<>(g);
            Collections.shuffle(all, rng); // before the sieve: editing its body doesn't deal other ones
            groups.add(new ArrayList<>(all.stream().map(id -> "primordia:" + id).filter(id -> fits(body, grown, id, parts)).toList()));
        }
        List<String> out = new ArrayList<>();
        for (int round = 0; out.size() < CHOICES && groups.stream().anyMatch(g -> !g.isEmpty()); round++)
            for (List<String> g : groups) if (!g.isEmpty() && out.size() < CHOICES) out.add(g.remove(0));
        return out;
    }

    /** Whether it can grow this one: not a second of its kind, nothing that changes how it moves, and not more than the cap. */
    static boolean fits(Genome body, List<String> grown, String id, PartLookup parts) {
        PartDefinition def = parts.get(id).orElse(null);
        if (def == null) return false;
        Set<String> worn = new HashSet<>();
        for (PartPlacement p : body.parts()) worn.add(dev.primordia.core.part.PartTiers.baseOf(p.partId()).replace("primordia:", ""));
        String plain = id.replace("primordia:", "");
        if (worn.contains(plain) || HORNS.contains(plain) && worn.stream().anyMatch(HORNS::contains)
                || TAILS.contains(plain) && (worn.stream().anyMatch(TAILS::contains) || worn.contains("tail_fins"))) return false;
        Genome with = GenomeEdits.addPart(body, def);
        Stats now = StatCalculator.profile(body, parts).stats(), then = StatCalculator.profile(with, parts).stats();
        return Math.abs(then.speed() - now.speed()) < 1e-6 && Math.abs(then.jump() - now.jump()) < 1e-6
                && Might.of(with, parts, 0) <= most(grown.size() + 1) * Might.of(without(body, grown), parts, 0);
    }

    /** The body as it was before its bond gave it anything: what its young are born with. */
    public static Genome without(Genome body, List<String> grown) {
        for (String id : grown) for (int i = body.parts().size() - 1; i >= 0; i--) if (body.parts().get(i).partId().equals(id)) {
            body = GenomeEdits.removePart(body, i);
            break;
        }
        return body;
    }
}
