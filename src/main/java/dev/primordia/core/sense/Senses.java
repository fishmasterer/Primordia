package dev.primordia.core.sense;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;

import java.util.EnumSet;
import java.util.Set;

/**
 * What a body brings to scouting, worked out from its parts each time and never saved. What is made of it is in
 * {@link dev.primordia.core.skill.ScoutRules}.
 *
 * @param perception how well its eyes see: the body's stat, or 0 without eyes
 * @param has        the senses it has
 * @param size       how large it is, in blocks: the cube root of its width, height and length
 */
public record Senses(double perception, Set<Sense> has, boolean nightEyes, boolean echo, boolean stealth, double size) {
    public Senses {
        has = Set.copyOf(has);
    }

    public static Senses of(Genome g, PartLookup parts) {
        CreatureProfile p = StatCalculator.profile(g, parts);
        Set<Sense> has = EnumSet.noneOf(Sense.class);
        for (PartPlacement x : g.parts()) parts.get(x.partId()).ifPresent(d -> has.addAll(Sense.of(d)));
        double[] s = GenomeValidator.size(g, parts);
        return new Senses(has.contains(Sense.EYES) ? p.stats().perception() : 0, has, p.abilities().contains(Abilities.NIGHT_EYES),
                p.abilities().contains(Abilities.ECHO), p.abilities().contains(Abilities.STEALTH), Math.cbrt(s[0] * s[1] * s[2]));
    }

    public boolean has(Sense s) { return has.contains(s); }

    /** These and another's beside them: the best of each. How easily they are seen stays the first one's, who leads. */
    public Senses and(Senses o) {
        Set<Sense> all = EnumSet.noneOf(Sense.class);
        all.addAll(has);
        all.addAll(o.has);
        return new Senses(Math.max(perception, o.perception), all, nightEyes || o.nightEyes, echo || o.echo, stealth, size);
    }
}
