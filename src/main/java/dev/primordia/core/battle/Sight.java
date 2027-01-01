package dev.primordia.core.battle;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What one side can see of the other, each with its own eyes at the hour it is. Its commander and groups know nothing else, so a wood or a ridge hides a march from them. */
final class Sight {
    /** How far a group is seen over open land, through a wood, and standing in one. */
    static final double OPEN = 96, THROUGH = 48, INSIDE = 16;
    /** How far off a digger feels another under the ground. */
    private static final double FEELS = 24;
    /** Ticks a group is remembered where it was last seen. */
    static final int REMEMBER = 400;

    /** Where an enemy group is, as far as this side knows. */
    static final class Seen {
        final Group group;
        private double x, z, faceX, faceZ;
        /** How strong it was when last seen; at first, what is known to have come. */
        double strength;
        /** How many stood when last seen. */
        private int count;
        int at = -100_000;
        /** Since when it has been in sight without a break. */
        int since = -100_000;
        boolean now;

        Seen(Group group) {
            this.group = group;
            strength = group.strength();
            saw();
        }

        private void saw() {
            x = group.x;
            z = group.z;
            faceX = group.faceX;
            faceZ = group.faceZ;
            count = group.count();
        }

        int count() {
            return now ? group.count() : count;
        }

        double x() {
            return now ? group.x : x;
        }

        double z() {
            return now ? group.z : z;
        }

        double faceX() {
            return now ? group.faceX : faceX;
        }

        double faceZ() {
            return now ? group.faceZ : faceZ;
        }

        boolean known(int tick) {
            return tick - at <= REMEMBER;
        }
    }

    private final Army army;
    private final Ground ground;
    private final Map<Group, Seen> seen = new HashMap<>();

    private final Battle battle;

    Sight(Army army, Ground ground, Battle battle) {
        this.battle = battle;
        this.army = army;
        this.ground = ground;
    }

    /** Looks round again. Any two members do: one near the middle of each group, and one more. */
    void look(int tick) {
        for (Group e : army.enemy.groups) {
            Seen s = seen.computeIfAbsent(e, Seen::new);
            boolean was = s.now;
            s.now = false;
            List<Fighter> left = e.left();
            if (left.isEmpty()) continue;
            Fighter a = near(e), b = left.get(tick / 10 % left.size());
            for (Group g : army.groups) if (!g.standing.isEmpty() && (sees(near(g), a) || sees(g.standing.get(tick / 10 % g.count()), b))) {
                s.now = true;
                break;
            }
            for (Fighter l : army.leaders) if (!s.now && l.up()) s.now = sees(l, a);
            if (s.now) {
                if (!was) s.since = tick;
                s.at = tick;
                s.saw();
                s.strength = e.strength() * (0.5 + e.nerve() / 200);
            }
        }
    }

    private static Fighter near(Group g) {
        Fighter best = null;
        double least = Double.MAX_VALUE;
        for (Fighter f : g.left()) if (f.off(g.x, g.z) < least) {
            least = f.off(g.x, g.z);
            best = f;
        }
        return best;
    }

    private boolean sees(Fighter by, Fighter to) {
        double d = by.off(to);
        if (to.under) return d < FEELS && (by.has(dev.primordia.core.civ.war.Troop.Trait.DIGS) || by.breed.is(dev.primordia.core.people.WayOfLife.BURROWER)); // who digs feels others dig
        if (to.has(dev.primordia.core.civ.war.Troop.Trait.SWIMS) && ground.deep(to.x, to.z)) return d <= BreedTuning.now(BreedTuning.Key.SWIM_SEEN);
        double eyes = battle.sight(by);
        if (d > OPEN * eyes) return false;
        boolean wooded = ground.wooded(to.x, to.z);
        if (d <= INSIDE * eyes * (wooded && to.breed.known() && to.bulk() <= BreedTuning.now(BreedTuning.Key.SMALL) ? BreedTuning.now(BreedTuning.Key.HIDES) : 1)) return true;
        if (wooded) return false;
        return (d <= THROUGH * eyes || !ground.throughWood(by.x, by.z, to.x, to.z)) && ground.over(by.x, by.z, to.x, to.z);
    }

    Seen of(Group enemy) {
        return seen.computeIfAbsent(enemy, Seen::new);
    }

    /** Their power still standing as far as this side can tell: each by its wage. That one has run is heard by all. */
    double power(java.util.function.Predicate<Group> sort) {
        double n = 0;
        for (Group e : army.enemy.groups) if (e.fights() && sort.test(e)) n += of(e).count() * e.worth();
        return n;
    }

    /** How much of their number is of this sort, as far as this side can tell. */
    double part(java.util.function.Predicate<Group> sort) {
        double n = 0, all = 0;
        for (Group e : army.enemy.groups) if (e.fights()) {
            all += of(e).count();
            if (sort.test(e)) n += of(e).count();
        }
        return all == 0 ? 0 : n / all;
    }

    /** Whether this side can do anything about a group: it is standing, and it is known where. */
    boolean knows(Group enemy, int tick) {
        return !enemy.standing.isEmpty() && of(enemy).known(tick);
    }
}
