package dev.primordia.core.battle;

import dev.primordia.core.battle.BreedTuning.Key;
import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

/**
 * How fliers cross over a line and diggers go under it (docs/battle-ai.md, "Fliers, diggers and swimmers"). A group of either kind that is told
 * to go round does this in place of marching wide, where sky or earth lets it: they get ready, cross, and come down or up behind whom they are after.
 * Whoever is in the air is out of reach of blows but not of shots; whoever is underground is out of reach and out of sight.
 */
final class Passage {
    /** Blocks fliers go past the middle of whom they are after, and diggers, who come up right behind the last rank; and how near either may come to another of the enemy's groups that fights hand to hand. */
    private static final double[] PAST = {6, 9, 13}, UNDER = {2.5, 4, 6};
    private static final double CLEAR = 9;
    /** Which share of diggers must have a place to go down and to come up at, and of fliers, whom trees ground. */
    private static final double ROOM = 0.7, SKY = 0.95;
    /** Ticks it may take at most, before they come down or up wherever they are. */
    private static final int LONGEST = 400;
    /** Ticks between two looks for a place. */
    private static final int LOOK = 20;

    private final Battle battle;
    private final Group g;
    final boolean over;
    private Group after;
    private int since = -1, again, lookedAt = -10_000;
    private Group lookedFor;
    private double[] found;

    private Passage(Battle battle, Group g, boolean over) {
        this.battle = battle;
        this.g = g;
        this.over = over;
    }

    /** What a group of this troop has of it: null for the many who have neither wings nor digging claws. */
    static Passage of(Battle battle, Group g, Troop.Role role) {
        return role.has(Troop.Trait.FLIES) || role.has(Troop.Trait.DIGS) ? new Passage(battle, g, role.has(Troop.Trait.FLIES)) : null;
    }

    boolean going() {
        return since >= 0;
    }

    /** How far off it can start. */
    double far() {
        return BreedTuning.now(over ? Key.FLY_FAR : Key.DIG_FAR);
    }

    /** Whether it could cross to behind a group, if it were near enough: rested, and with sky or earth that lets it. */
    boolean open(int now, Group t) {
        return !going() && now >= again && t != null && t.fights() && !(over && battle.rains()) && behind(now, t) != null;
    }

    /** Whether it can now. */
    boolean may(int now, Group t) {
        return open(now, t) && off(t) <= far() && earthUnder();
    }

    double off(Group t) {
        Sight.Seen s = g.army.sight.of(t);
        return g.off(s.x(), s.z());
    }

    /** Fliers need open sky over them, and diggers earth under them. */
    private boolean earthUnder() {
        int n = 0;
        for (Fighter f : g.standing) if (starts(f.x, f.z)) n++;
        return n >= (over ? SKY : ROOM) * g.count();
    }

    private boolean starts(double x, double z) {
        return over ? !battle.ground.wooded(x, z) : battle.ground.diggable(x, z);
    }

    /** Whether one can come down or up here. */
    private boolean ends(double x, double z) {
        Ground a = battle.ground;
        double most = battle.size.half() - 3;
        if (Math.max(Math.abs(x), Math.abs(z)) > most || a.solid(x, z) || a.staked(x, z)) return false;
        return over ? !a.wooded(x, z) && !a.deep(x, z) : a.diggable(x, z);
    }

    /** The best place behind a group as it stands now: x, z. Null where there is none. */
    private double[] behind(int now, Group t) {
        if (t == lookedFor && now - lookedAt < LOOK) return found;
        lookedFor = t;
        lookedAt = now;
        found = null;
        Sight.Seen s = g.army.sight.of(t);
        double face = Math.hypot(s.faceX(), s.faceZ()), bx = face < 1e-6 ? -g.army.home.x : -s.faceX() / face, bz = face < 1e-6 ? -g.army.home.z : -s.faceZ() / face, most = -1e9;
        for (double past : over ? PAST : UNDER) for (int turn = -2; turn <= 2; turn++) {
            double a = Math.toRadians(turn * 35), x = s.x() + (bx * Math.cos(a) - bz * Math.sin(a)) * past, z = s.z() + (bx * Math.sin(a) + bz * Math.cos(a)) * past;
            double worth = -Math.abs(turn) * 0.5 - past * 0.1;
            for (Group e : g.army.enemy.groups) if (e != t && e.fights() && !e.shooters() && g.army.sight.knows(e, now)) {
                Sight.Seen o = g.army.sight.of(e);
                if (Math.hypot(o.x() - x, o.z() - z) < CLEAR) worth -= 2;
            }
            if (worth <= most || !over && !dug(x, z)) continue;
            int n = 0;
            List<double[]> spots = spots(x, z, s.x(), s.z());
            for (double[] p : spots) if (ends(p[0], p[1])) n++;
            if (n < (over ? SKY : ROOM) * spots.size()) continue;
            most = worth;
            found = new double[]{x, z};
        }
        return found;
    }

    /** Whether there is earth all the way to a place. */
    private boolean dug(double x, double z) {
        double d = g.off(x, z);
        for (double s = 2; s < d; s += 2) if (!battle.ground.diggable(g.x + (x - g.x) * s / d, g.z + (z - g.z) * s / d)) return false;
        return true;
    }

    /** A line round a place, facing whom they are after, with one spot for each. */
    private List<double[]> spots(double x, double z, double tx, double tz) {
        double fx = tx - x, fz = tz - z, d = Math.max(1e-6, Math.hypot(fx, fz));
        fx /= d;
        fz /= d;
        List<double[]> out = new ArrayList<>();
        for (double[] p : Shape.LINE.places(g.count(), g.body, g.deep, 0)) out.add(new double[]{x + fz * p[0] + fx * p[1], z - fx * p[0] + fz * p[1]});
        return out;
    }

    void start(int now, Group t) {
        double[] to = behind(now, t);
        if (to == null) return;
        after = t;
        since = now;
        boolean any = false;
        for (Fighter f : g.standing) if (!f.grounded && !f.runs && !f.slips && now >= f.downUntil && !f.pinned(now) && starts(f.x, f.z)) {
            f.crosses = any = true;
            f.crossAt = now + (int) (20 * BreedTuning.now(over ? Key.FLY_READY : Key.DIG_READY)) + f.id % 6;
            f.landsAt = -1;
            f.lands = f.shoots = false;
            f.foe = null;
        }
        if (!any) {
            since = -1;
            again = now + 100;
            return;
        }
        place(to);
    }

    /** Gives each who crosses its own spot. */
    private void place(double[] to) {
        Sight.Seen s = g.army.sight.of(after);
        List<double[]> spots = spots(to[0], to[1], s.x(), s.z());
        for (int i = 0; i < g.standing.size(); i++) {
            Fighter f = g.standing.get(i);
            if (!f.crosses) continue;
            double[] p = ends(spots.get(i)[0], spots.get(i)[1]) ? spots.get(i) : to;
            f.landX = p[0];
            f.landZ = p[1];
        }
    }

    /** Once a tick while it lasts. Their places follow whom they are after: fliers see them, and diggers feel their tread. */
    void tick(int now) {
        if (after.fights() && now % 10 == 0) {
            double[] to = behind(now, after);
            if (to != null) place(to);
        }
        boolean all = true, any = false;
        for (Fighter f : g.standing) if (f.crosses) {
            any = true;
            all &= f.off(f.landX, f.landZ) < 1.2 && now > f.crossAt;
        }
        if (any && now - since < LONGEST && (over || !all)) return;
        // Diggers come up together; fliers each came down by themselves.
        for (Fighter f : g.standing) if (f.crosses) ends(f, now);
        since = -1;
        again = now + (int) (20 * BreedTuning.now(over ? Key.FLY_REST : Key.DIG_REST));
        g.middle();
        g.markX = g.x;
        g.markZ = g.z;
        g.way = null;
        g.placed = -10_000;
        g.clearUntil = g.chargedAt = -1;
        g.round = 2;
        g.roundSince = now;
    }

    /** What one who crosses does this tick. */
    void move(Fighter f, int now) {
        double dx = f.landX - f.x, dz = f.landZ - f.z, d = Math.hypot(dx, dz);
        f.pace = 0;
        if (d > 0.1) {
            f.lookX = dx;
            f.lookZ = dz;
        }
        if (now < f.crossAt) return;
        f.aloft = over;
        f.under = !over;
        double pace = BreedTuning.now(over ? Key.FLY_PACE : Key.DIG_PACE);
        if (d > Math.max(0.6, pace * f.speed)) {
            f.goX = dx / d;
            f.goZ = dz / d;
            f.pace = pace;
        } else if (over) ends(f, now);
    }

    private void ends(Fighter f, int now) {
        boolean crossed = f.aloft || f.under;
        f.crosses = f.aloft = f.under = false;
        f.pace = 0;
        if (!crossed) return;
        if (over) f.run = Blows.RUN_FULL; // it comes down on them as from a charge
        for (Group e : g.army.enemy.groups) for (Fighter o : e.standing) if (o.off(f) < 4) battle.startled(o, f);
        Fighter best = null;
        double least = 6;
        for (Group e : g.army.enemy.groups) for (Fighter o : e.standing) if (!o.crosses && o.off(f) < least) {
            least = o.off(f);
            best = o;
        }
        f.foe = best;
    }
}
