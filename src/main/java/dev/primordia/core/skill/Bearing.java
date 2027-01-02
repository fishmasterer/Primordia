package dev.primordia.core.skill;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * How practised a body looks at one of its skills (docs/skills.md, "Practice shows"). It is looks only: no rule of the game asks for it.
 * The stages begin where the skill itself has something new: its first technique, its third, and the last one.
 */
public enum Bearing {
    CLUMSY(0), STEADY(50), PRACTISED(150), MASTERED(Skill.TOP);

    /** The skills that show on a body: those of the body itself. Their places are how {@link #pack} writes them, so more go at the end. */
    public static final List<Skill> SHOWN = List.of(Skill.CLAWS, Skill.TAIL, Skill.SHOOTING, Skill.RUNNING, Skill.EVADING);
    private static final int BITS = 3, MASK = (1 << BITS) - 1;

    /** The points it begins at. */
    public final int from;

    Bearing(int from) { this.from = from; }

    /** Its key in the lang file. */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Bearing of(double points) {
        Bearing out = CLUMSY;
        for (Bearing b : values()) if (points >= b.from) out = b;
        return out;
    }

    /** All stages of a body in one small number: 0 for a skill that is closed or that the body has no part for, else the stage and one. */
    public static int pack(Function<Skill, Optional<Bearing>> of) {
        int out = 0;
        for (int i = 0; i < SHOWN.size(); i++) out |= of.apply(SHOWN.get(i)).map(b -> b.ordinal() + 1).orElse(0) << i * BITS;
        return out;
    }

    /** The stage of a skill in such a number. Empty for a skill that doesn't show, and for a number no stage has. */
    public static Optional<Bearing> in(int packed, Skill s) {
        int i = SHOWN.indexOf(s), n = i < 0 ? 0 : packed >> i * BITS & MASK;
        return n == 0 || n > values().length ? Optional.empty() : Optional.of(values()[n - 1]);
    }
}
