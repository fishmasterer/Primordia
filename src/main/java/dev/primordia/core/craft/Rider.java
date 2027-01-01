package dev.primordia.core.craft;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Seated;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;

import java.util.Set;

/**
 * What a body is to the machine it sits in ({@link CraftRules}).
 *
 * @param rig        its shape, or null for somebody with no creature's body, who fits wherever a person does
 * @param raw        how high it stands in its own units
 * @param own        how high it is drawn on its own feet as a player, in blocks
 * @param arms       its arms, and how many of them reach far
 * @param perception how well it sees
 */
public record Rider(CreatureRig rig, double raw, double own, int arms, int longArms, double perception, Set<String> abilities) {
    /** Somebody with no creature's body. */
    public static final Rider PERSON = new Rider(null, 1.8, 1.8, 2, 0, CraftRules.PLAIN_EYES, Set.of());

    public static Rider of(Genome g, PartLookup parts) {
        CreatureRig rig = new CreatureRig(g, parts);
        BodyFit fit = BodyFit.of(g, rig);
        CreatureProfile p = StatCalculator.profile(g, parts);
        int arms = 0, far = 0;
        for (PartPlacement x : g.parts()) {
            PartDefinition d = parts.get(x.partId()).orElse(null);
            if (d == null || !d.slot().is(PartSlot.ARM)) continue;
            arms += x.instances();
            if (x.partId().contains("tentacle") || d.reach() * x.scale() >= CraftRules.LONG_REACH) far += x.instances();
        }
        return new Rider(rig, fit.height() / fit.scale(), fit.height(), arms, far, p.stats().perception(), Set.copyOf(p.abilities()));
    }

    /** The same body drawn this high. */
    public Rider tall(double height) {
        return new Rider(rig, raw, height, arms, longArms, perception, abilities);
    }

    public boolean armed() {
        return arms > 0;
    }

    public int jobs() {
        return CraftRules.jobs(arms, longArms);
    }

    /** The share of its size it sits at here, drawn this high: 1 where all of it fits. A perch to stand on holds anybody. */
    public double share(FrameStats.Place at, double height) {
        return rig == null || at.stands() ? 1 : Seated.share(rig, at.seat(), height / raw);
    }

    public double share(FrameStats.Place at) {
        return share(at, own);
    }
}
