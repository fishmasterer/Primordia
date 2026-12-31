package dev.primordia.core.faction;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Every relationship in a world: one {@link Relation} for each pair of {@link Side}s that have dealt with each
 * other, plus each team's loyalty bars. A pair is unordered (a↔b is b↔a) and a side never relates to itself.
 * Pairs nobody has touched read as {@link Relation#NEUTRAL} and aren't stored.
 *
 * <p>Plain Java: the mod keeps one of these in world data ({@code RelationsData}) and tests use it directly.
 */
public final class RelationLedger {
    /** An unordered pair, smaller key first. */
    public record Pair(Side a, Side b) {
        public static Pair of(Side x, Side y) {
            if (x.equals(y)) throw new IllegalArgumentException("A side has no relation with itself: " + x);
            return x.compareTo(y) < 0 ? new Pair(x, y) : new Pair(y, x);
        }

        public Side other(Side s) { return s.equals(a) ? b : a; }

        public boolean has(Side s) { return a.equals(s) || b.equals(s); }
    }

    /** A meter change, with the relation before and after (for "they now see you as…" messages). */
    public record Change(Relation before, Relation after) {
        public boolean bandChanged() { return before.band() != after.band(); }

        public boolean stanceChanged() { return before.stance() != after.stance(); }

        public int delta() { return after.meter() - before.meter(); }
    }

    public enum StanceResult { CHANGED, ALREADY, TOO_SOON, NOT_FRIENDLY_ENOUGH, STILL_HOSTILE, SAME_SIDE }

    private final Map<Pair, Relation> relations = new TreeMap<>((p, q) -> {
        int c = p.a().compareTo(q.a());
        return c != 0 ? c : p.b().compareTo(q.b());
    });
    /** team side → member key → loyalty */
    private final Map<Side, Map<String, Integer>> loyalty = new LinkedHashMap<>(); // in order, so a save read back saves the same

    // ---- reading -------------------------------------------------------------------------------------------

    public Relation get(Side x, Side y) {
        if (x.equals(y)) return Relation.NEUTRAL;
        return relations.getOrDefault(Pair.of(x, y), Relation.NEUTRAL);
    }

    public int meter(Side x, Side y) { return get(x, y).meter(); }

    public Stance stance(Side x, Side y) { return get(x, y).stance(); }

    /** True once the two sides have had any dealings (even ones that left the meter at 0). */
    public boolean known(Side x, Side y) {
        return !x.equals(y) && relations.containsKey(Pair.of(x, y));
    }

    /** Every side {@code s} has a relation with, and that relation. */
    public Map<Side, Relation> relationsOf(Side s) {
        Map<Side, Relation> out = new LinkedHashMap<>();
        relations.forEach((p, r) -> { if (p.has(s)) out.put(p.other(s), r); });
        return out;
    }

    /** Like {@link #relationsOf} but only the other sides of one kind, keyed by their id. */
    public Map<String, Integer> metersOf(Side s, String kind) {
        Map<String, Integer> out = new LinkedHashMap<>();
        relationsOf(s).forEach((o, r) -> { if (o.is(kind)) out.put(o.id(), r.meter()); });
        return out;
    }

    public Map<Pair, Relation> all() { return Collections.unmodifiableMap(relations); }

    // ---- changing ------------------------------------------------------------------------------------------

    /**
     * Moves the meter by {@code delta} (clamped) and marks the pair as known. An alliance whose meter falls to
     * {@link RelationRules#ALLIANCE_BREAKS} ends here, back to neutral.
     */
    public Change change(Side x, Side y, int delta, long now) {
        Pair p = Pair.of(x, y);
        Relation before = relations.getOrDefault(p, Relation.NEUTRAL);
        Relation after = before.withMeter(before.meter() + delta);
        if (after.stance() == Stance.ALLIED && after.meter() <= RelationRules.ALLIANCE_BREAKS) after = after.withStance(Stance.NEUTRAL, now);
        relations.put(p, after);
        return new Change(before, after);
    }

    /** Marks two sides as having met without changing anything. Returns true if they hadn't before. */
    public boolean meet(Side x, Side y) {
        return relations.putIfAbsent(Pair.of(x, y), Relation.NEUTRAL) == null;
    }

    /**
     * Declares a stance. War can always be declared (it costs {@link RelationRules#DECLARE_WAR}); an alliance
     * needs the Allied band; peace needs the meter back to {@link RelationRules#PEACE_MIN}. Every change waits out
     * {@link RelationRules#STANCE_COOLDOWN_TICKS} after the last one.
     */
    public StanceResult setStance(Side x, Side y, Stance to, long now) {
        return setStance(x, y, to, now, false);
    }

    /**
     * As {@link #setStance(Side, Side, Stance, long)}; {@code agreed} means the other side has already said yes (an
     * empire's alliance roll, a peace it was paid for), so the meter's bands don't stand in the way. The cooldown does.
     * Only an empire's deals pass {@code true}: no path between two players' towns may, since neither side's yes is
     * rolled or paid for there.
     */
    public StanceResult setStance(Side x, Side y, Stance to, long now, boolean agreed) {
        if (x.equals(y)) return StanceResult.SAME_SIDE;
        Pair p = Pair.of(x, y);
        Relation r = relations.getOrDefault(p, Relation.NEUTRAL);
        if (r.stance() == to) return StanceResult.ALREADY;
        if (r.stanceSince() > 0 && now - r.stanceSince() < RelationRules.STANCE_COOLDOWN_TICKS) return StanceResult.TOO_SOON;
        int delta;
        switch (to) {
            case WAR -> delta = r.stance() == Stance.ALLIED ? RelationRules.DECLARE_WAR + RelationRules.BREAK_ALLIANCE : RelationRules.DECLARE_WAR;
            case ALLIED -> {
                if (r.stance() == Stance.WAR) return StanceResult.STILL_HOSTILE;
                if (!agreed && r.meter() < RelationRules.ALLY_MIN) return StanceResult.NOT_FRIENDLY_ENOUGH;
                delta = RelationRules.FORM_ALLIANCE;
            }
            default -> {
                if (r.stance() == Stance.WAR) {
                    if (!agreed && r.meter() < RelationRules.PEACE_MIN) return StanceResult.STILL_HOSTILE;
                    delta = RelationRules.MAKE_PEACE;
                } else {
                    delta = RelationRules.BREAK_ALLIANCE;
                }
            }
        }
        relations.put(p, r.withMeter(r.meter() + delta).withStance(to, Math.max(1, now)));
        return StanceResult.CHANGED;
    }

    /**
     * {@code from} hands {@code to} a gift worth {@code worth} (see {@link RelationRules#giftDelta}). Repeat gifts on
     * the same {@code day} count for less. Gifts don't end a war by themselves; they only raise the meter.
     */
    public Change gift(Side from, Side to, int worth, long day, long now) {
        Pair p = Pair.of(from, to);
        Relation r = relations.getOrDefault(p, Relation.NEUTRAL);
        int count = r.giftDay() == day ? r.giftsToday() : 0;
        relations.put(p, r.withGift(day, count + 1));
        Change c = change(from, to, RelationRules.giftDelta(worth, count), now);
        return new Change(r, c.after());
    }

    /** Restores a saved relation exactly. */
    public void restore(Side x, Side y, Relation r) {
        relations.put(Pair.of(x, y), r);
    }

    /**
     * Brings in a standing from older data (the 0.11/0.12 per-player species reputation). Only applies if the
     * ledger has nothing for the pair yet, so running it twice or after play has moved on changes nothing.
     */
    public boolean adopt(Side x, Side y, int meter) {
        return relations.putIfAbsent(Pair.of(x, y), Relation.NEUTRAL.withMeter(meter)) == null;
    }

    /**
     * {@code into} stands with everybody as {@code from} do: at the average of the meters of those that have dealt with them. What it
     * has already it keeps, unless {@code over}. The others keep theirs. Returns whether anything changed.
     */
    public boolean gather(Side into, List<Side> from, boolean over) {
        Map<Side, List<Relation>> all = new LinkedHashMap<>();
        for (Side f : from) if (!f.equals(into)) relationsOf(f).forEach((o, r) -> { if (!o.equals(into)) all.computeIfAbsent(o, k -> new java.util.ArrayList<>()).add(r); });
        boolean changed = false;
        for (Map.Entry<Side, List<Relation>> e : all.entrySet()) {
            if (!over && known(into, e.getKey())) continue;
            List<Relation> rs = e.getValue();
            relations.put(Pair.of(into, e.getKey()), rs.getFirst().withMeter((int) Math.round(rs.stream().mapToInt(Relation::meter).average().orElse(0))));
            changed = true;
        }
        return changed;
    }

    /** Drops every relation and loyalty bar of a side that no longer exists (a disbanded team, a destroyed town). */
    public boolean forget(Side s) {
        boolean changed = relations.keySet().removeIf(p -> p.has(s));
        changed |= loyalty.remove(s) != null;
        return changed;
    }

    // ---- loyalty -------------------------------------------------------------------------------------------

    /** One member's loyalty to a team (players by UUID, creatures or citizens by their own key). */
    public int loyalty(Side team, String member) {
        Map<String, Integer> m = loyalty.get(team);
        Integer v = m == null ? null : m.get(member);
        return v == null ? RelationRules.LOYALTY_START : v;
    }

    public Optional<Integer> loyaltyIfKnown(Side team, String member) {
        Map<String, Integer> m = loyalty.get(team);
        return Optional.ofNullable(m == null ? null : m.get(member));
    }

    /** Adds a member at the starting loyalty, unless they already have a bar. */
    public boolean join(Side team, String member) {
        return loyalty.computeIfAbsent(team, k -> new LinkedHashMap<>()).putIfAbsent(member, RelationRules.LOYALTY_START) == null;
    }

    public int changeLoyalty(Side team, String member, int delta) {
        int v = RelationRules.clampLoyalty(loyalty(team, member) + delta);
        loyalty.computeIfAbsent(team, k -> new LinkedHashMap<>()).put(member, v);
        return v;
    }

    public void setLoyalty(Side team, String member, int value) {
        loyalty.computeIfAbsent(team, k -> new LinkedHashMap<>()).put(member, RelationRules.clampLoyalty(value));
    }

    public boolean leave(Side team, String member) {
        Map<String, Integer> m = loyalty.get(team);
        if (m == null || m.remove(member) == null) return false;
        if (m.isEmpty()) loyalty.remove(team);
        return true;
    }

    /** Each member's loyalty, in the order they joined. */
    public Map<String, Integer> loyaltyOf(Side team) {
        Map<String, Integer> m = loyalty.get(team);
        return m == null ? Map.of() : Collections.unmodifiableMap(m);
    }

    public List<Side> teamsWithLoyalty() { return List.copyOf(loyalty.keySet()); }
}
