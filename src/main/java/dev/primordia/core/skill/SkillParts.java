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
