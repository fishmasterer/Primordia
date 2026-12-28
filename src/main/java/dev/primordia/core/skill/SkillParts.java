package dev.primordia.core.skill;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartLookup;

import java.util.Optional;

/** Which skills a body has the parts for. */
public final class SkillParts {
    private SkillParts() {}

    /** The Heavy moves that are Tail and horns; all others are made with claws, jaws or legs. */
    public static final java.util.Set<MoveRules.Kind> TAIL = java.util.Set.of(MoveRules.Kind.TAIL_SLAM, MoveRules.Kind.CHARGE, MoveRules.Kind.GORE_SWEEP);

    /** Whether a body has what a skill is used with. Without it the skill stays, but gives and learns nothing. */
    public static boolean has(Skill s, MoveRules.Body body) {
        return switch (s) {
            case TAIL -> body.moves().stream().anyMatch(TAIL::contains);
            case SHOOTING -> Shot.isRanged(body.abilities());
            default -> true;
        };
    }

    /** The fighting skill a body uses most: that of the move it is known for. A body nobody knows yet fights with claws and jaws, as every body can. */
    public static Skill fights(Optional<Genome> body, PartLookup parts) {
        return body.map(g -> fights(MoveRules.Body.of(g, parts))).orElse(Skill.CLAWS);
    }

    static Skill fights(MoveRules.Body body) {
        return switch (SignatureMoves.of(body)) {
            case GORE_SWEEP, CHARGE, TAIL_SLAM -> Skill.TAIL;
            default -> Shot.isRanged(body.abilities()) ? Skill.SHOOTING : Skill.CLAWS;
        };
    }
}
