package dev.primordia.core.contest;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

/**
 * What of a body counts in a contest (docs/championships.md).
 *
 * @param size   as {@link dev.primordia.core.sense.Senses} has it: the cube root of its width, height and length, in blocks
 * @param ground blocks a tick at a run, as a player in this body runs
 * @param air    blocks a tick on its wings round the gates; 0 for one that can't fly
 * @param water  blocks a tick under water
 * @param complexity as the Creature editor counts it ({@link CreatureProfile#complexity}): what its class goes by
 */
public record Build(double health, double attack, double defence, double size, double ground, double air, double water, int complexity) {
    /** One to go by where nobody knows the body: it fights as its grade does. */
    public static final Build PLAIN = new Build(TrialTuning.USUAL.of(Key.USUAL_HEALTH), TrialTuning.USUAL.of(Key.USUAL_ATTACK), TrialTuning.USUAL.of(Key.USUAL_DEFENCE), 1.45, RaceRules.RUN, 0, RaceRules.ground(1) * .7, 0);

    public static Build of(Genome g, PartLookup parts) {
        CreatureProfile p = StatCalculator.profile(g, parts);
        Stats s = p.stats();
        double[] is = GenomeValidator.size(g, parts);
        double pace = s.speed() * BodyFit.of(g, parts).speedMultiplier() / .22;
        return new Build(s.health(), s.attack(), s.defence(), Math.cbrt(is[0] * is[1] * is[2]), RaceRules.ground(pace), p.abilities().contains(Abilities.GLIDE) ? RaceRules.air(new WingRules.Wings(p.level(Abilities.GLIDE), 0)) : 0,
                RaceRules.water(pace, p.abilities().contains(Abilities.SWIM)), p.complexity());
    }

    /** Blocks a tick on a course. Who can't fly runs under the gates of one in the air. */
    public double pace(RaceRules.Medium in) {
        return switch (in) {
            case GROUND -> ground;
            case AIR -> air > 0 ? air : ground;
            case WATER -> water;
        };
    }
}
