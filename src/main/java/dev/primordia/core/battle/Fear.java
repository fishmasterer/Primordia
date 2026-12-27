package dev.primordia.core.battle;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Each soldier's own nerve, beside its group's: it goes when they are hit, when friends close by fall, and when friends close by run. So
 * a few run first, one end of a line gives way before the other, and those who get clear may steady themselves and come back, once.
 */
final class Fear {
    /** How far one sees a friend or a foe fall, or a friend run. */
    private static final double SEEN = 7;
    /** What the whole of its health in one blow costs, by how much more from where it isn't looking, and what the rest cost at arm's length. */
    private static final double HIT = 92, BEHIND = 1.3, FALLS = 12, RUNS = 6, WINS = 8;
    /** So many friends falling or running count in so many ticks: a deep crowd sees more of them, and is no more afraid for it. */
    private static final int COUNTS = 4, WITHIN = 40;
    /** What it is worth to have somebody in front. */
    private static final double SECOND = 0.5;
    /** What one who runs costs its group, of a hundred shared among all who came. */
    private static final double COST = 15;
    /** The nerve at which one who got clear comes back. */
    private static final double STEADY = 45;

    private final Battle battle;
    private final SplittableRandom luck;

    Fear(Battle battle, SplittableRandom luck) {
        this.battle = battle;
        this.luck = luck;
    }

    /** Nobody is quite as brave as the next. */
    double start(Fighter f) {
        return 35 + 5 * f.tier + 50 * luck.nextDouble() + (f.captain ? 40 : 0);
    }

    void hit(Fighter by, Fighter f, double damage) {
        shake(f, HIT * Math.min(1, damage / f.whole) * (Blows.front(f, by.x, by.z) ? 1 : BEHIND));
    }

    void fell(Fighter f) {
        near(f, f.army, FALLS);
        near(f, f.army.enemy, -WINS);
    }

    /** Everyone who sees it, the nearest most; and with a captain by, half. */
    private void near(Fighter at, Army who, double n) {
        if (who.timed || who.mob) return;
        for (Group g : who.groups) for (Fighter o : List.copyOf(g.standing)) {
            double d = o.off(at);
            if (o != at && d < SEEN && (n < 0 || counts(o))) shake(o, n * (1 - 0.6 * d / SEEN) * (n > 0 && o.group.captainNear(o) ? 0.5 : 1) * (n > 0 && !o.group.front(o) ? SECOND : 1));
        }
    }

    private boolean counts(Fighter f) {
        int now = battle.now();
        if (now - f.sawFrom > WITHIN) {
            f.sawFrom = now;
            f.saw = 0;
        }
        return f.saw++ < COUNTS;
    }

    private void shake(Fighter f, double n) {
        if (f.group == null || f.army.timed || f.army.mob || f.runs || f.group.broken || !f.up()) return;
        f.nerve = Math.min(100, f.nerve - n);
        if (f.nerve <= 0 && f.group.stance != Group.Stance.RUN) f.breaking = true; // it turns at the next tick, and its neighbours after it
    }

    /** A player's roar: their own who hear it take heart, those who have begun to run too. */
    void roar(Fighter by, double far, double heart) {
        for (Group g : by.army.groups) if (!g.broken) for (Fighter f : g.all) if (f.up() && f.off(by) < far) f.nerve = Math.min(100, f.nerve + heart);
    }

    /** Five times a second: who turns to run, and who comes back. */
    void tick() {
        for (Army a : battle.armies) if (!a.timed && !a.mob) for (Group g : a.groups) for (Fighter f : g.all) {
            if (!f.up() || g.broken) continue;
            if (f.breaking) {
                f.breaking = false;
                f.runs = true;
                f.ranAt = battle.now();
                f.landsAt = -1;
                g.leaves(f);
                near(f, a, RUNS);
                battle.ran(g, COST / g.came());
                continue;
            }
            boolean clear = clear(f);
            if (clear) f.nerve = Math.min(100, f.nerve + (f.runs ? 1.6 : 0.6));
            if (f.runs && clear && !f.ran && battle.now() - f.ranAt > 60 && f.nerve >= STEADY && f.off(g.x, g.z) < 60) {
                f.runs = false;
                f.ran = true;
                g.standing.add(f);
            }
        }
    }

    private static boolean clear(Fighter f) {
        for (Group e : f.army.enemy.groups) if (e.fights() && e.off(f.x, f.z) < 30) for (Fighter o : e.standing) if (o.off(f) < 9) return false;
        return true;
    }
}
