package dev.primordia.core.skill;

import dev.primordia.core.lineage.Path;
import dev.primordia.core.skill.Skill.Attribute;
import dev.primordia.core.stage.Stage;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * How somebody with a {@link Sheet} has grown beyond their skills (docs/skills.md, "Growing"): their overall level, and the points of
 * attributes and focus that it and their past gave them. The sums are Bannerlord's; how many points there are is ours. Immutable.
 *
 * <p>What is still to place is never kept, only worked out from the level and the gifts, so it can't come apart from them.
 *
 * @param raw        the experience of everything ever done, before anything makes it count for more
 * @param attributes points put into each, over the {@link #START} everybody has
 * @param focus      points put into each skill
 * @param gifts      what of their past has given them its points: a stage's id, or for a hero what they were before
 * @param byHand     for a hero: whether their player places their points, and not they themselves
 */
public record Growth(double raw, Map<Attribute, Integer> attributes, Map<Skill, Integer> focus, Set<String> gifts, boolean byHand) {
    public static final Growth NONE = new Growth(0, Map.of(), Map.of(), Set.of(), false);

    /** What everybody has in each attribute, and the most of an attribute and of focus. */
    public static final int START = 2, MOST = 10, MOST_FOCUS = 5;
    /** Nobody gets past this level, and every so many of them bring an attribute point. Each brings a point of focus. */
    public static final int TOP = 50, ATTRIBUTE_EACH = 4;
    /** Focus to place before the first level. */
    private static final int FREE_FOCUS = 1;
    /** How often raw experience counts toward the level, for the levels to come as fast as the plan has them: ours. */
    public static final int COUNTS = 15;
    /** How much each raw experience is worth at least. Bannerlord has 1.25; ours is set so that two or three skills come near 200 by the end of Civilization. */
    public static final double PACE = 3.5;

    public Growth {
        raw = raw > 0 && Double.isFinite(raw) ? raw : 0;
        EnumMap<Attribute, Integer> a = new EnumMap<>(Attribute.class);
        attributes.forEach((k, n) -> { if (n > 0) a.put(k, Math.min(n, MOST - START)); });
        attributes = Collections.unmodifiableMap(a);
        EnumMap<Skill, Integer> f = new EnumMap<>(Skill.class);
        focus.forEach((k, n) -> { if (n > 0) f.put(k, Math.min(n, MOST_FOCUS)); });
        focus = Collections.unmodifiableMap(f);
        gifts = Set.copyOf(gifts);
    }

    // ---- the level ---------------------------------------------------------------------------------------------------

    private static final double[] AT = new double[TOP + 1];
    static {
        double step = 1_000;
        for (int l = 2; l <= TOP; l++) {
            AT[l] = AT[l - 1] + step;
            step += 1_000 + Math.floor(step / 5);
        }
    }

    /** The raw experience it takes in all to come to a level. */
    public static double needs(int level) { return AT[Math.clamp(level, 1, TOP)] / COUNTS; }

    /** 1 to {@link #TOP}. */
    public int level() {
        int l = 1;
        while (l < TOP && raw >= needs(l + 1)) l++;
        return l;
    }

    /** How far they are on the way to the next level, 0 to 1. */
    public double next() {
        int l = level();
        return l == TOP ? 1 : (raw - needs(l)) / (needs(l + 1) - needs(l));
    }

    // ---- points ------------------------------------------------------------------------------------------------------

    public int attribute(Attribute a) { return START + attributes.getOrDefault(a, 0); }

    public int focus(Skill s) { return focus.getOrDefault(s, 0); }

    /** Points still to place. */
    public int spareAttributes() { return Math.max(0, level() / ATTRIBUTE_EACH + gifts.size() - sum(attributes.values())); }

    public int spareFocus() { return Math.max(0, FREE_FOCUS + level() - 1 + gifts.size() - sum(focus.values())); }

    private static int sum(Collection<Integer> n) { return n.stream().mapToInt(i -> i).sum(); }

    /** With a point of theirs in an attribute, or the same if there is none to place or it is full. */
    public Growth place(Attribute a) { return spareAttributes() == 0 || attribute(a) >= MOST ? this : put(a); }

    public Growth place(Skill s) { return spareFocus() == 0 || focus(s) >= MOST_FOCUS ? this : put(s); }

    private Growth put(Attribute a) {
        Map<Attribute, Integer> now = new EnumMap<>(Attribute.class);
        now.putAll(attributes);
        now.merge(a, 1, Integer::sum);
        return new Growth(raw, now, focus, gifts, byHand);
    }

    private Growth put(Skill s) {
        Map<Skill, Integer> now = new EnumMap<>(Skill.class);
        now.putAll(focus);
        now.merge(s, 1, Integer::sum);
        return new Growth(raw, attributes, now, gifts, byHand);
    }

    public Growth withRaw(double experience) { return new Growth(experience, attributes, focus, gifts, byHand); }

    public Growth withByHand(boolean on) { return on == byHand ? this : new Growth(raw, attributes, focus, gifts, on); }

    // ---- learning ----------------------------------------------------------------------------------------------------

    /** Up to where a skill is learnt at full speed. */
    public int limit(Skill s) { return 10 * (attribute(s.attribute) - 1) + 30 * focus(s); }

    /** Where it stops for good. */
    public int stops(Skill s) { return Math.min(Skill.TOP, limit(s) + 4 * attribute(s.attribute) + 10 * focus(s)); }

    /** How much of a skill each raw experience is, for somebody who has come so far in it. */
    public double rate(Skill s, int level) {
        int tenths = 4 * attribute(s.attribute) + 10 * focus(s), over = level - limit(s);
        return PACE * Math.max(0, over > 0 ? tenths - over : 10 + tenths) / 10;
    }

    // ---- the past ----------------------------------------------------------------------------------------------------

    /** One point of an attribute and one of focus. */
    public record Gift(Attribute attribute, Skill focus) {}

    /**
     * What a stage gives for the path somebody took through it, or nothing in particular for a stage they skipped: its two points are
     * theirs to place then. {@code fights} is the way of fighting their body is made for.
     */
    public static Optional<Gift> past(String stage, Path path, Skill fights) {
        if (path == Path.NONE) return Optional.empty();
        int i = path.ordinal();
        return Optional.ofNullable(switch (stage) {
            case Stage.TIDE_POOL -> of(i, Attribute.WITS, Skill.PROVIDING, Attribute.CUNNING, Skill.SCOUTING, Attribute.STRENGTH, Skill.CLAWS);
            case Stage.CREATURE -> of(i, Attribute.CHARM, Skill.BEFRIENDING, Attribute.TOUGHNESS, Skill.RUNNING, Attribute.STRENGTH, fights);
            case Stage.TRIBE -> of(i, Attribute.WITS, Skill.HEALING, Attribute.TOUGHNESS, Skill.CARVING, Attribute.CHARM, Skill.LEADING);
            case Stage.CIVILIZATION -> of(i, Attribute.CHARM, Skill.BEFRIENDING, Attribute.CHARM, Skill.TRADING, Attribute.CUNNING, Skill.TACTICS);
            default -> null;
        });
    }

    private static Gift of(int path, Attribute a, Skill s, Attribute b, Skill t, Attribute c, Skill u) {
        return path == 0 ? new Gift(a, s) : path == 1 ? new Gift(b, t) : new Gift(c, u);
    }

    /** With the points that {@code from} gives, once. Without a gift, or where it is full, they are to place. */
    public Growth given(String from, Optional<Gift> gift) {
        if (gifts.contains(from)) return this;
        Set<String> all = new HashSet<>(gifts);
        all.add(from);
        Growth now = new Growth(raw, attributes, focus, all, byHand);
        return gift.map(g -> now.place(g.attribute).place(g.focus)).orElse(now);
    }

    // ---- by themselves -----------------------------------------------------------------------------------------------

    /**
     * With all points placed where they do the most good: toward the skills, out of {@code among}, that {@code value} says they are
     * best at, but not all in one.
     */
    public Growth placed(Collection<Skill> among, ToDoubleFunction<Skill> value) {
        Growth g = this;
        for (int n = g.spareFocus(); n > 0; n--) {
            Skill best = null;
            double most = 0;
            for (Skill s : among) {
                double w = (value.applyAsDouble(s) + 20) / (g.focus(s) + 1);
                if (g.focus(s) < MOST_FOCUS && w > most) {
                    best = s;
                    most = w;
                }
            }
            if (best == null) break;
            g = g.put(best);
        }
        for (int n = g.spareAttributes(); n > 0; n--) {
            Attribute best = null;
            double most = 0;
            for (Skill s : among) {
                double w = (value.applyAsDouble(s) + 20) / (g.attribute(s.attribute) + 1);
                if (g.attribute(s.attribute) < MOST && w > most) {
                    best = s.attribute;
                    most = w;
                }
            }
            if (best == null) break;
            g = g.put(best);
        }
        return g;
    }
}
