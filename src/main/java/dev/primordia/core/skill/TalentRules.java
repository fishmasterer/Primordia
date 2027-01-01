package dev.primordia.core.skill;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;

/** Who may choose which talent, and what somebody's talents add up to: the same for a player and a hero. Pure. */
public final class TalentRules {
    private TalentRules() {}

    /**
     * Whether what a skill offers at a level was chosen from. A hero has one way of fighting where a player has three ({@code one}), so what
     * they chose of another way, before their body changed, stands for this one's.
     */
    public static boolean chosen(Skill s, int at, boolean one, Collection<Talent> has) {
        return has.stream().anyMatch(t -> t.at == at && (t.skill == s || one && s.fights() && t.skill.fights()));
    }

    /** What of a skill's is waiting to be chosen, the lowest level first: each entry the talents of which one can be had. {@code one}: of a hero's. */
    public static List<List<Talent>> open(Skill s, int level, boolean one, Collection<Talent> has) {
        List<List<Talent>> out = new ArrayList<>();
        for (int at : Talent.LEVELS) {
            List<Talent> offered = Talent.offers(s, at, one);
            if (level >= at && !offered.isEmpty() && !chosen(s, at, one, has)) out.add(offered);
        }
        return out;
    }

    /** The same for all of these skills, the lowest level first. */
    public static List<List<Talent>> open(Collection<Skill> skills, ToIntFunction<Skill> level, boolean one, Collection<Talent> has) {
        return skills.stream().flatMap(s -> open(s, level.applyAsInt(s), one, has).stream()).sorted(java.util.Comparator.comparingInt(o -> o.getFirst().at)).toList();
    }

    /** The sheet with a talent, or empty if it isn't theirs to choose. */
    public static Optional<Sheet> choose(Sheet of, Collection<Skill> skills, ToIntFunction<Skill> level, boolean one, Talent t) {
        return open(skills, level, one, of.talents()).stream().anyMatch(o -> o.contains(t)) ? Optional.of(of.with(t)) : Optional.empty();
    }

    /** What somebody's talents add to something. */
    public static double gives(Collection<Talent> has, Boon b) {
        double n = 0;
        for (Talent t : has) if (t.gives == b) n += t.amount;
        return Math.min(b.most, n);
    }

    /** Whether going from one level to another opens a choice in a skill, for a player or a hero. */
    public static boolean opens(Skill s, int was, int now, boolean hero) {
        return Talent.LEVELS.stream().anyMatch(at -> was < at && now >= at && !Talent.offers(s, at, hero).isEmpty());
    }
}
