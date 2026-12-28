package dev.primordia.core.skill;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What a player or a hero has learnt: one record for both, and the only one (docs/skills.md). Immutable.
 *
 * <p>A skill is kept as how far it has come, from 0 to {@link Skill#TOP} with the way to the next point as the fraction, and not as
 * the experience that took: so the pace of learning can change without changing what anybody knows.
 *
 * @param skills only those above 0
 * @param today  what one day taught, for no day teaches more than so much
 * @param growth their overall level, attributes and focus
 * @param talents what they chose, for good
 */
public record Sheet(Map<Skill, Double> skills, Today today, Growth growth, Set<Talent> talents) {
    public static final Sheet NONE = new Sheet(Map.of(), Today.NONE);

    /** The skills they are best at, the best first: at most so many, and none they know nothing of. */
    public java.util.List<Skill> best(int most) {
        return skills.keySet().stream().filter(s -> level(s) > 0).sorted(java.util.Comparator.comparingInt((Skill s) -> -level(s))).limit(most).toList();
    }

    /** Without any growth yet. */
    public Sheet(Map<Skill, Double> skills, Today today) { this(skills, today, Growth.NONE); }

    /** Without any talent. */
    public Sheet(Map<Skill, Double> skills, Today today, Growth growth) { this(skills, today, growth, Set.of()); }

    /** What was learnt on one day of the world, by skill, and how much of that by Minecraft's own ways, which may teach less. */
    public record Today(long day, Map<Skill, Integer> learnt, Map<Skill, Integer> minecraft) {
        public static final Today NONE = new Today(-1, Map.of(), Map.of());

        public Today {
            learnt = learnt.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(learnt));
            minecraft = minecraft.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(minecraft));
        }

        public int of(Skill s, long on) {
            return on == day ? learnt.getOrDefault(s, 0) : 0;
        }

        public int minecraft(Skill s, long on) {
            return on == day ? minecraft.getOrDefault(s, 0) : 0;
        }

        private Today with(Skill s, int n, int ofMinecraft, long on) {
            Map<Skill, Integer> now = new EnumMap<>(Skill.class), vanilla = new EnumMap<>(Skill.class);
            if (on == day) {
                now.putAll(learnt);
                vanilla.putAll(minecraft);
            }
            now.merge(s, n, Integer::sum);
            if (ofMinecraft > 0) vanilla.merge(s, ofMinecraft, Integer::sum);
            return new Today(on, now, vanilla);
        }
    }

    public Sheet {
        EnumMap<Skill, Double> m = new EnumMap<>(Skill.class);
        skills.forEach((s, v) -> { if (v > 0) m.put(s, Math.min(v, Skill.TOP)); }); // what isn't a number is dropped too
        skills = Collections.unmodifiableMap(m);
        EnumSet<Talent> t = EnumSet.noneOf(Talent.class);
        t.addAll(talents);
        talents = Collections.unmodifiableSet(t);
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
        return new Sheet(m, today, growth, talents);
    }

    /** After something brought a skill to {@code value} and counted for {@code n} of what this day may teach. */
    public Sheet learnt(Skill s, double value, int n, long day) {
        return learnt(s, value, n, 0, day);
    }

    /** The same, with {@code ofMinecraft} of it learnt in one of Minecraft's own ways. */
    public Sheet learnt(Skill s, double value, int n, int ofMinecraft, long day) {
        return new Sheet(with(s, value).skills, today.with(s, n, ofMinecraft, day), growth, talents);
    }

    public Sheet with(Growth g) {
        return g.equals(growth) ? this : new Sheet(skills, today, g, talents);
    }

    public Sheet with(Talent t) {
        return with(Set.of(t));
    }

    /** With these talents too. */
    public Sheet with(Set<Talent> more) {
        if (talents.containsAll(more)) return this;
        Set<Talent> all = EnumSet.copyOf(more);
        all.addAll(talents);
        return new Sheet(skills, today, growth, all);
    }

    /**
     * With the experience behind what they know already, for a sheet from before that counted: what older versions kept, and somebody
     * who comes for hire with skills of their own.
     */
    public Sheet begun() {
        if (growth.raw() > 0 || skills.isEmpty()) return this;
        return with(growth.withRaw(skills.values().stream().mapToDouble(SkillRules::experience).sum() / SkillRules.BEFORE));
    }

    /** The better of the two in each skill. */
    public Sheet best(Sheet other) {
        Sheet out = this;
        for (Skill s : Skill.values()) out = out.with(s, Math.max(out.value(s), other.value(s)));
        return out;
    }
}
