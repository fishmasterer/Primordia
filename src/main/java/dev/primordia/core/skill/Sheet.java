package dev.primordia.core.skill;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * What a player or a hero has learnt: one record for both, and the only one (docs/skills.md). Immutable.
 *
 * <p>A skill is kept as how far it has come, from 0 to {@link Skill#TOP} with the way to the next point as the fraction, and not as
 * the experience that took: so the pace of learning can change without changing what anybody knows.
 *
 * @param skills only those above 0
 * @param today  what one day taught, for no day teaches more than so much
 */
public record Sheet(Map<Skill, Double> skills, Today today) {
    public static final Sheet NONE = new Sheet(Map.of(), Today.NONE);

    /** What was learnt on one day of the world, by skill. */
    public record Today(long day, Map<Skill, Integer> learnt) {
        public static final Today NONE = new Today(-1, Map.of());

        public Today {
            learnt = learnt.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(learnt));
        }

        public int of(Skill s, long on) {
            return on == day ? learnt.getOrDefault(s, 0) : 0;
        }

        private Today with(Skill s, int n, long on) {
            Map<Skill, Integer> now = new EnumMap<>(Skill.class);
            if (on == day) now.putAll(learnt);
            now.merge(s, n, Integer::sum);
            return new Today(on, now);
        }
    }

    public Sheet {
        EnumMap<Skill, Double> m = new EnumMap<>(Skill.class);
        skills.forEach((s, v) -> { if (v > 0) m.put(s, Math.min(v, Skill.TOP)); }); // what isn't a number is dropped too
        skills = Collections.unmodifiableMap(m);
    }

    /** How far a skill has come, with the way to the next point as the fraction. */
    public double value(Skill s) {
        return skills.getOrDefault(s, 0.0);
    }

    /** The points of a skill, 0 to {@link Skill#TOP}. */
    public int level(Skill s) {
        return level(value(s));
    }

    public static int level(double value) {
        return (int) (value + 1e-6); // so that a sum that should come to a whole number does
    }

    public Sheet with(Skill s, double value) {
        if (value == value(s)) return this;
        Map<Skill, Double> m = new EnumMap<>(Skill.class);
        m.putAll(skills);
        m.put(s, value);
        return new Sheet(m, today);
    }

    /** After something brought a skill to {@code value} and counted for {@code n} of what this day may teach. */
    public Sheet learnt(Skill s, double value, int n, long day) {
        return new Sheet(with(s, value).skills, today.with(s, n, day));
    }

    /** The better of the two in each skill. */
    public Sheet best(Sheet other) {
        Sheet out = this;
        for (Skill s : Skill.values()) out = out.with(s, Math.max(out.value(s), other.value(s)));
        return out;
    }
}
