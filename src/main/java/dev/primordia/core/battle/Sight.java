package dev.primordia.core.battle;

import java.util.HashMap;
import java.util.Map;

/** What one side can see of the other. Its commander and groups know nothing else, so a wood or a ridge hides a march from them. */
final class Sight {
    /** How far a group is seen over open land, through a wood, and standing in one. */
    static final double OPEN = 96, THROUGH = 48, INSIDE = 16;
    /** Ticks a group is remembered where it was last seen. */
    static final int REMEMBER = 400;

    /** Where an enemy group is, as far as this side knows. */
    static final class Seen {
        final Group group;
        double x, z;
        int at = -100_000;
        boolean now;

        Seen(Group group) {
            this.group = group;
        }

        boolean known(int tick) {
            return tick - at <= REMEMBER;
        }
    }

    private final Army army;
    private final Ground ground;
    private final Map<Group, Seen> seen = new HashMap<>();

    Sight(Army army, Ground ground) {
        this.army = army;
        this.ground = ground;
    }

    /** Looks round again. Any two members do: one near the middle of each group, and one more. */
    void look(int tick) {
        for (Group e : army.enemy.groups) {
            Seen s = seen.computeIfAbsent(e, Seen::new);
            s.now = false;
            if (e.standing.isEmpty()) continue;
            Fighter a = near(e), b = e.standing.get(tick / 10 % e.count());
            for (Group g : army.groups) if (!g.standing.isEmpty() && (sees(near(g), a) || sees(g.standing.get(tick / 10 % g.count()), b))) {
                s.now = true;
                break;
            }
            if (!s.now && army.leader != null && army.leader.up()) s.now = sees(army.leader, a);
            if (s.now) {
                s.at = tick;
                s.x = e.x;
                s.z = e.z;
            }
        }
    }

    private static Fighter near(Group g) {
        Fighter best = null;
        double least = Double.MAX_VALUE;
        for (Fighter f : g.standing) if (f.off(g.x, g.z) < least) {
            least = f.off(g.x, g.z);
            best = f;
        }
        return best;
    }

    private boolean sees(Fighter by, Fighter to) {
        double d = by.off(to);
        if (d > OPEN) return false;
        if (d <= INSIDE) return true;
        if (ground.wooded(to.x, to.z)) return false;
        return (d <= THROUGH || !ground.throughWood(by.x, by.z, to.x, to.z)) && ground.over(by.x, by.z, to.x, to.z);
    }

    Seen of(Group enemy) {
        return seen.computeIfAbsent(enemy, Seen::new);
    }

    /** Whether this side can do anything about a group: it is standing, and it is known where. */
    boolean knows(Group enemy, int tick) {
        return !enemy.standing.isEmpty() && of(enemy).known(tick);
    }
}
