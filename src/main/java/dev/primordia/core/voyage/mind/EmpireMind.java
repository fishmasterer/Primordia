package dev.primordia.core.voyage.mind;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.voyage.SpiceRules;

import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * An empire's turn, as Spore's growth sim scores it ({@code SPEmpireGrowthSim::TakeTurn}): for every star within reach
 * of its own and every act that can be done there, a base plus weights times ten inputs ({@link MindWeights}); the
 * best wins if it scores above the floor, one act a turn. If the winning star belongs to an aggressive empire the
 * whole turn is given up, which is how such empires are left alone. Pure; the turn's results are {@link EmpireTurns}.
 */
public final class EmpireMind {
    private EmpireMind() {}

    /** Spore's five acts: colonise, terraform, raid, be nice (toward alliance) and be nasty (toward war). */
    public enum Act {
        SETTLE, DEVELOP, RAID, ALLY, WAR;

        public final String id = name().toLowerCase(Locale.ROOT);

        public static Optional<Act> byId(String id) {
            for (Act a : values()) if (a.id.equals(id)) return Optional.of(a);
            return Optional.empty();
        }
    }

    /**
     * The ten inputs for one star, as Spore's scorer reads them.
     *
     * @param own       the empire's own stars around it, 0.5 a star, at most 1
     * @param allies    its allies' stars around it, the same
     * @param neutral   stars of holders it is neither allied to nor at war with, the same
     * @param enemies   its enemies' stars around it, the same
     * @param atWar     1 if the star's holder is at war with it
     * @param ally      1 if the star's holder is its ally
     * @param player    1 if the star's holder is a players' town
     * @param opinion   its opinion of the holder, -1 to 1
     * @param stars     stars it holds, in tens
     * @param developed of those, the developed ones, in tens
     */
    public record Inputs(double own, double allies, double neutral, double enemies, double atWar, double ally, double player,
                         double opinion, double stars, double developed) {}

    /** What the scorer needs to know of the galaxy. The game reads it from the world; tests build their own. */
    public interface View {
        Galaxy galaxy();

        /** Who holds a star: an empire's id, {@link EmpireLand#TOWN} and a town's, or null. */
        String holder(int star);

        /** Whether an empire's star is a raw colony, not yet developed. */
        boolean raw(int star);

        /** Whether nobody may settle a star (a town has a colony there). */
        boolean closed(int star);

        /** Whether a player is at a star now: nobody settles or develops there. */
        boolean playerAt(int star);

        /** An empire's opinion of a holder, -100 to 100. */
        int opinion(String self, String holder);

        Stance stance(String self, String holder);

        /** Whether an empire may act toward a town at all (it is not shielded, and someone of it is on). */
        boolean open(String self, String town);

        /** Whether an empire is aggressive: its temperament fights. */
        boolean aggressive(String empire);

        /** The stars an empire holds, in order. */
        List<Integer> starsOf(String empire);

        long treasury(String empire);
    }

    /** A choice: an act at a star, toward its holder (the empire itself for settling and developing), and its score. */
    public record Choice(Act act, int star, String target, double score) {}

    /** What a turn came to: a choice, nothing over the floor, or a turn given up for an aggressive neighbour. */
    public record Decision(Optional<Choice> choice, boolean gaveUp, Optional<Choice> best) {
        public static final Decision NOTHING = new Decision(Optional.empty(), false, Optional.empty());
    }

    /** Whether a holder is a players' town. */
    public static boolean town(String holder) {
        return holder != null && holder.startsWith(EmpireLand.TOWN);
    }

    /** Whether a star may be settled at all: an empire may hold it and it has a planet to live on. */
    public static boolean settleable(Galaxy g, int star) {
        return StarReach.settleable(g, star);
    }

    // ---- inputs -----------------------------------------------------------------------------------------------

    public static Inputs inputs(View v, String self, int star, int held, int developed) {
        return inputs(v, self, star, held, developed, new Looked(v, self));
    }

    /** What a turn has looked up already: each star's holder as this empire sees it, and its stance and opinion of each holder. */
    static final class Looked {
        static final byte UNSEEN = 0, NONE = 1, OWN = 2, ALLY = 3, NEUTRAL = 4, ENEMY = 5;
        final View v;
        final String self;
        final String[] holders;
        final byte[] kind;
        final Map<String, Stance> stances = new HashMap<>();
        final Map<String, Integer> opinions = new HashMap<>();

        Looked(View v, String self) {
            this.v = v;
            this.self = self;
            int n = v.galaxy().stars().size();
            holders = new String[n];
            kind = new byte[n];
        }

        byte kind(int star) {
            if (star < 0 || star >= kind.length) return NONE;
            byte k = kind[star];
            if (k != UNSEEN) return k;
            String h = v.holder(star);
            holders[star] = h;
            if (h == null) k = NONE;
            else if (h.equals(self)) k = OWN;
            else k = switch (stance(h)) {
                case ALLIED -> ALLY;
                case WAR -> ENEMY;
                default -> NEUTRAL;
            };
            kind[star] = k;
            return k;
        }

        String holder(int star) {
            if (star < 0 || star >= kind.length) return v.holder(star);
            kind(star);
            return holders[star];
        }

        Stance stance(String h) {
            Stance st = stances.get(h);
            if (st == null) stances.put(h, st = v.stance(self, h));
            return st;
        }

        int opinion(String h) {
            Integer o = opinions.get(h);
            if (o == null) opinions.put(h, o = v.opinion(self, h));
            return o;
        }
    }

    /** As above, with what this turn has looked up already. */
    static Inputs inputs(View v, String self, int star, int held, int developed, Looked looked) {
        int own = 0, allies = 0, neutral = 0, enemies = 0;
        for (int a : StarReach.near(v.galaxy(), star)) {
            switch (looked.kind(a)) {
                case Looked.OWN -> own++;
                case Looked.ALLY -> allies++;
                case Looked.NEUTRAL -> neutral++;
                case Looked.ENEMY -> enemies++;
                default -> { }
            }
        }
        byte k = looked.kind(star);
        boolean other = k == Looked.ALLY || k == Looked.NEUTRAL || k == Looked.ENEMY;
        String owner = looked.holder(star);
        return new Inputs(share(own), share(allies), share(neutral), share(enemies), k == Looked.ENEMY ? 1 : 0, k == Looked.ALLY ? 1 : 0,
                other && town(owner) ? 1 : 0, other ? looked.opinion(owner) / 100.0 : 0, held / 10.0, developed / 10.0);
    }

    private static double share(int n) {
        return Math.min(1, 0.5 * n);
    }

    /** One act's score at a star, before the day's chance. */
    public static double score(Act act, MindWeights w, int tier, Inputs x) {
        return w.row(act, tier).score(x);
    }

    // ---- the turn ---------------------------------------------------------------------------------------------

    /** The acts that can be done at a star by this empire, before cost. */
    static Set<Act> acts(View v, String self, int star, int held) {
        int mask = acts(v, star, held, new Looked(v, self));
        Set<Act> out = java.util.EnumSet.noneOf(Act.class);
        for (Act a : Act.values()) if ((mask & 1 << a.ordinal()) != 0) out.add(a);
        return out;
    }

    /** The same as a mask of {@code 1 << act.ordinal()}. */
    static int acts(View v, int star, int held, Looked looked) {
        byte k = looked.kind(star);
        if (k == Looked.NONE)
            return held < EmpireLand.SETTLED_MAX && settleable(v.galaxy(), star) && !v.closed(star) && !v.playerAt(star) ? 1 << Act.SETTLE.ordinal() : 0;
        if (k == Looked.OWN) return v.raw(star) && !v.playerAt(star) ? 1 << Act.DEVELOP.ordinal() : 0;
        String h = looked.holder(star);
        if (town(h)) {
            if (!v.open(looked.self, h)) return 0;
            // Toward a town: friendly or hostile while at peace, and a raid only once at war (which comes after a warning or a demand).
            return k == Looked.NEUTRAL ? 1 << Act.ALLY.ordinal() | 1 << Act.WAR.ordinal() : k == Looked.ENEMY ? 1 << Act.RAID.ordinal() : 0;
        }
        int out = 1 << Act.ALLY.ordinal() | 1 << Act.WAR.ordinal();
        // A raid only at a developed world, and never at an ally's.
        if (k != Looked.ALLY && !v.raw(star)) out |= 1 << Act.RAID.ordinal();
        return out;
    }

    /** The day's chance for one act at one star, 0 to 1, the same however often asked. */
    static double chance(long seed, String self, long day, int star, Act act) {
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(self.hashCode() * 0x9E3779B97F4A7C15L + day * 1_000_003L + star * 7919L + act.ordinal()));
        return (h >>> 11) * 0x1.0p-53;
    }

    /** An empire weighs every act at every star within reach of its own and picks one, or none. */
    public static Decision decide(View v, String self, MindWeights w, long seed, long day) {
        List<Integer> mine = v.starsOf(self);
        if (mine.isEmpty()) return Decision.NOTHING;
        int held = mine.size(), developed = 0;
        for (int a : mine) if (!v.raw(a)) developed++;
        int tier = MindWeights.tier(held);
        long purse = v.treasury(self);
        Act[] all = Act.values();
        MindWeights.Row[] rows = new MindWeights.Row[all.length];
        boolean[] afford = new boolean[all.length];
        for (Act act : all) {
            rows[act.ordinal()] = w.row(act, tier);
            afford[act.ordinal()] = w.cost(act) <= purse;
        }
        Galaxy g = v.galaxy();
        boolean[] seen = new boolean[g.stars().size()];
        int[] around = new int[g.stars().size()];
        int n = 0;
        for (int a : mine) if (a >= 0 && a < seen.length && !seen[a]) { seen[a] = true; around[n++] = a; }
        for (int a : mine) for (int x : StarReach.near(g, a)) if (!seen[x]) { seen[x] = true; around[n++] = x; }
        Looked looked = new Looked(v, self);
        Act bestAct = null;
        int bestStar = -1;
        double bestScore = 0;
        for (int i = 0; i < n; i++) {
            int star = around[i];
            int mask = acts(v, star, held, looked);
            if (mask == 0) continue;
            Inputs x = inputs(v, self, star, held, developed, looked);
            for (Act act : all) {
                if ((mask & 1 << act.ordinal()) == 0 || !afford[act.ordinal()]) continue;
                double s = rows[act.ordinal()].score(x) + w.jitter() * chance(seed, self, day, star, act);
                if (bestAct == null || s > bestScore) { bestAct = act; bestStar = star; bestScore = s; }
            }
        }
        if (bestAct == null) return Decision.NOTHING;
        Choice best = new Choice(bestAct, bestStar, bestAct == Act.SETTLE || bestAct == Act.DEVELOP ? self : looked.holder(bestStar), bestScore);
        if (best.score <= w.floor()) return new Decision(Optional.empty(), false, Optional.of(best));
        if (!best.target.equals(self) && !town(best.target) && v.aggressive(best.target)) return new Decision(Optional.empty(), true, Optional.of(best));
        return new Decision(Optional.of(best), false, Optional.of(best));
    }

    /**
     * Spore's alliance curve on opinion, between two empires: 0 at 0 and below, 1 at 50; an alliance is made over one
     * half. A town's alliance keeps its own line ({@code RelationRules.ALLY_MIN}).
     */
    public static double allianceCurve(int opinion) {
        return Math.max(0, Math.min(1, opinion / 50.0));
    }
}
