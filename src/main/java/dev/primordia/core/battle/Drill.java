package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

/** Carries out a group's {@link Order}, whoever gave it: moves its shape over the ground, finds its way, and gives each member a place. */
final class Drill {
    /** How fast each kind of moving is, beside a walk. */
    private static final double RUN = 1.6, BACK = 0.75;
    /** Degrees off the way it should face at which a group faces about anew: standing, and on the march, where a bend in the way is no reason to. */
    private static final double TURNS = 10, TURNS_MARCHING = 30;
    /** Ticks it has to be so, and the degrees from which everyone takes the nearest new place and not the one they had. */
    private static final int MEANT = 8;
    /** The cosine from which a side that fights the old way turns about at once. */
    private static final double ABOUT = -0.35;
    private static final double DEALS = 45;
    /** The most ticks anyone takes to see that the others have turned or set off, what each rank further back takes more, and the share of both in a tight shape. */
    private static final int SEES = 11, RANK = 4;
    private static final double DRILLED = 0.35;
    /** How far from the middle of their place one stands, of the room between two, and how far they drift about it on the march. */
    private static final double OFF = 0.3, DRIFTS = 0.35;

    private final Battle battle;
    private final Group g;
    private Order at;
    private double toX, toZ;

    Drill(Battle battle, Group g) {
        this.battle = battle;
        this.g = g;
    }

    /** Where everyone stands before the horn. */
    void form(double x, double z, double fx, double fz) {
        g.markX = g.x = x;
        g.markZ = g.z = z;
        g.faceX = fx;
        g.faceZ = fz;
        g.postX = x;
        g.postZ = z;
        g.postFaceX = fx;
        g.postFaceZ = fz;
        place(0, true);
        spots(0);
        for (Fighter f : g.standing) {
            f.x = f.lastX = f.placeX;
            f.z = f.lastZ = f.placeZ;
            f.faceX = fx;
            f.faceZ = fz;
        }
    }

    /** Everyone sees in their own time that the group has turned or set off: the ranks in front first. One who hasn't seen the last yet isn't put off by the next. */
    private void heed(int now) {
        if (g.army.timed) return;
        for (int i = 0; i < g.count(); i++) {
            Fighter f = g.standing.get(i);
            double rank = g.places == null || i >= g.places.length || g.shape == Shape.RING ? 0 : Math.min(3, -g.places[i][1] / Math.max(1, g.deep));
            if (f.heedsAt <= now) f.heedsAt = now + (int) ((own(f, 1) * SEES + rank * RANK) * (g.shape == Shape.TIGHT ? DRILLED : 1));
        }
    }

    /** A number that is always the same for the same fighter and thing, 0 to 1. */
    static double own(Fighter f, int salt) {
        long h = (f.id * 31L + salt) * 0x9E3779B97F4A7C15L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        return ((h ^ h >>> 27) >>> 11) / (double) (1L << 53);
    }

    void tick(int now) {
        if (g.standing.isEmpty()) return;
        Order o = g.order;
        boolean fresh = at == null || at.kind() != o.kind() || at.target() != o.target();
        at = o;
        double pace = 1;
        double fx = g.postFaceX, fz = g.postFaceZ;
        boolean free = false;
        Group t = o.target() != null && !o.target().standing.isEmpty() ? o.target() : null;
        switch (o.kind()) {
            case GO_TO -> {
                aim(o.x(), o.z());
                fx = o.faceX();
                fz = o.faceZ();
                g.stance = g.stance == Group.Stance.WALK && g.engaged(now) ? Group.Stance.WALK : Group.Stance.HOLD;
                // Riders out on their own and anyone far behind their post hurry.
                double far = g.off(toX, toZ);
                pace = g.fast() || g.shooters() && far > 8 || far > 24 && g.job != Job.WALK_UP ? RUN : far > 9 ? 1.25 : 1;
            }
            case HOLD, USE_MOVE, YOUR_CALL -> {
                if (fresh) aim(g.x, g.z);
                if (o.faceX() != 0 || o.faceZ() != 0) {
                    fx = o.faceX();
                    fz = o.faceZ();
                }
                g.stance = Group.Stance.HOLD;
            }
            case FOLLOW -> {
                Fighter l = o.leader();
                if (l != null && l.up()) {
                    aim(l.x - l.faceX * 6, l.z - l.faceZ * 6);
                    fx = l.faceX;
                    fz = l.faceZ;
                }
                g.stance = Group.Stance.HOLD;
                pace = 1.4;
            }
            case RESERVE -> {
                if (o.x() != 0 || o.z() != 0) {
                    aim(o.x(), o.z());
                    fx = o.faceX();
                    fz = o.faceZ();
                } else aim(g.postX, g.postZ);
                g.stance = Group.Stance.HOLD;
            }
            case ADVANCE -> {
                if (t != null) {
                    double d = Math.max(0.1, g.off(x(t), z(t)));
                    fx = (x(t) - g.x) / d;
                    fz = (z(t) - g.z) / d;
                    double range = g.range(), touch = touching();
                    if (range > 0 && d < range * 0.85 || touch < 2.6) aim(g.markX, g.markZ);
                    else aim(x(t), z(t));
                }
                g.stance = Group.Stance.WALK;
            }
            case CHARGE -> {
                if (t != null) {
                    double d = Math.max(0.1, g.off(x(t), z(t)));
                    fx = (x(t) - g.x) / d;
                    fz = (z(t) - g.z) / d;
                    free = clear(now, t, d);
                    if (!free && now >= g.clearUntil) aim(x(t), z(t));
                    pace = d < 40 || g.fast() ? RUN : 1.2;
                }
                g.stance = now < g.clearUntil ? Group.Stance.HOLD : Group.Stance.CHARGE;
            }
            case GO_ROUND_LEFT, GO_ROUND_RIGHT -> {
                if (t == null) break;
                int hand = o.kind() == Order.Kind.GO_ROUND_LEFT ? 1 : -1;
                if (fresh) {
                    g.round = 0;
                    g.roundSince = now;
                }
                if (g.round == 0 && g.pass != null && g.pass.open(now, t)) { // straight up to them, and over or under
                    double d = Math.max(0.1, g.off(x(t), z(t))), stands = g.pass.far() * 0.85;
                    fx = (x(t) - g.x) / d;
                    fz = (z(t) - g.z) / d;
                    if (g.pass.may(now, t) && (!g.pass.over || g.told != null || g.army.commander.met || t.engaged(now) || t.shooters() && d < stands)) {
                        g.pass.start(now, t);
                        return;
                    }
                    if (d > stands) aim(x(t) - fx * stands * 0.95, z(t) - fz * stands * 0.95);
                    g.stance = Group.Stance.HOLD;
                    pace = 1.35;
                    break;
                }
                round(now, t, hand);
                double d = Math.max(0.1, g.off(x(t), z(t)));
                fx = (x(t) - g.x) / d;
                fz = (z(t) - g.z) / d;
                free = g.round == 2 && clear(now, t, d);
                if (g.round == 2 && !free && now >= g.clearUntil) aim(x(t), z(t));
                g.stance = g.round == 2 && now >= g.clearUntil ? Group.Stance.CHARGE : Group.Stance.HOLD;
                pace = g.round == 1 ? 1 : g.round == 0 && !g.army.commander.met ? 1.35 : RUN;
            }
            case FALL_BACK -> {
                if (fresh) aim(g.x + g.army.home.x * 26, g.z + g.army.home.z * 26);
                Group near = t != null ? t : g.foe;
                if (near != null) {
                    double d = Math.max(0.1, g.off(x(near), z(near)));
                    fx = (x(near) - g.x) / d;
                    fz = (z(near) - g.z) / d;
                }
                g.stance = Group.Stance.WALK;
                pace = g.fast() ? RUN : near != null && g.off(x(near), z(near)) < 14 ? BACK : 1.1;
            }
            case RETREAT -> {
                double out = battle.size.half() + 3;
                aim(g.army.home.x != 0 ? g.army.home.x * out : g.x, g.army.home.z != 0 ? g.army.home.z * out : g.z);
                g.stance = Group.Stance.RUN;
                pace = RUN;
                free = true;
            }
        }
        if (free) { // each for itself: the shape's middle goes with them
            g.markX = g.x;
            g.markZ = g.z;
            double d = Math.hypot(fx, fz);
            if (d > 0) {
                g.faceX = fx / d;
                g.faceZ = fz / d;
            }
            if (g.stance == Group.Stance.RUN && now - g.wayMade > 60) find(now);
            g.placed = -10_000;
            g.ragged = 0;
            return;
        }
        march(now, pace, fx, fz);
        if (now % 10 == g.id % 10) place(now, false);
        if (now % 10 == g.id % 10 && !g.army.timed) relieve(now);
        spots(now);
    }

    /** Whoever is badly hurt changes places with someone fresh from a rank behind. */
    private void relieve(int now) {
        if (g.places == null || g.places.length != g.count() || g.shape == Shape.RING) return;
        for (int i = 0; i < g.count(); i++) {
            Fighter f = g.standing.get(i);
            if (!f.hurt() || now < f.restUntil) continue;
            int best = -1;
            double least = 5.5;
            for (int j = i + 1; j < g.count(); j++) {
                Fighter o = g.standing.get(j);
                double d = f.off(o);
                if (g.places[i][1] - g.places[j][1] > 0.5 && o.health > o.whole * 0.65 && now >= o.restUntil && d < least) {
                    least = d;
                    best = j;
                }
            }
            if (best < 0) continue;
            g.standing.set(i, g.standing.get(best));
            g.standing.set(best, f);
            f.restUntil = now + 200;
        }
    }

    /** Whether they are near enough to break shape and run at their foe. Riders of tier III and up ride clear after a charge, and come again. */
    private boolean clear(int now, Group t, double d) {
        if (g.fast() && g.tier() >= Blows.MOVE) {
            if (now < g.clearUntil) {
                if (d > 24) g.clearUntil = Math.min(g.clearUntil, now + 40);
                return false;
            }
            if (g.engaged(now) && g.chargedAt < 0) g.chargedAt = now;
            if (g.chargedAt > 0 && now - g.chargedAt > 50 && t.count() > 2 && !t.shooters()) {
                g.chargedAt = -1;
                g.clearUntil = now + 140; // up to five seconds on, and two to form up again
                double ox = g.x - x(t), oz = g.z - z(t), o = Math.max(0.1, Math.hypot(ox, oz));
                if (o < 3) { // through them and out on the other side
                    ox = g.faceX;
                    oz = g.faceZ;
                    o = 1;
                }
                aim(x(t) + ox / o * 32, z(t) + oz / o * 32);
                return false;
            }
        }
        return d < (g.fast() ? 20 : 15) + g.count() * 0.25;
    }

    /** Out wide, wait for the lines to meet, then in. */
    private void round(int now, Group t, int hand) {
        Army a = g.army;
        double fx = a.commander.faceX, fz = a.commander.faceZ;
        // Beside and a little behind the one it is after, as its own army looks at it.
        double far = 28, x = x(t) + fz * hand * far + fx * 16, z = z(t) - fx * hand * far + fz * 16, most = battle.size.half() - 5;
        x = Math.max(-most, Math.min(most, x));
        z = Math.max(-most, Math.min(most, z));
        if (g.round == 0) {
            aim(x, z);
            if (g.off(x, z) < 12) {
                g.round = 1;
                g.roundSince = now;
            }
            // Those who are met on the way, or see their backs early, don't walk on past.
            // Nor do they ride on while the line they left is dying for want of them.
            if (a.commander.met && now - battle.metAt() > 80 && g.off(x(t), z(t)) < 70) g.round = 2;
            if (g.off(x(t), z(t)) < (a.commander.met ? 46 : 26) && (t.engaged(now) || t.shooters())) g.round = 2;
        } else if (g.round == 1) {
            aim(x, z);
            boolean held = t.engaged(now) || a.commander.met && now - battle.metAt() > 60;
            if (held || t.shooters() && a.commander.met || now - g.roundSince > 700 || g.off(x(t), z(t)) < 24) {
                g.round = 2;
                g.roundSince = now;
            }
        }
    }

    /** Where an enemy group is, as far as its side knows. */
    private double x(Group e) {
        return g.army.sight.of(e).x();
    }

    private double z(Group e) {
        return g.army.sight.of(e).z();
    }

    private void aim(double x, double z) {
        toX = x;
        toZ = z;
    }

    /** How near the nearest enemy of its foe is to its first rank. */
    private double touching() {
        double least = 1e9;
        for (Army a : battle.armies) if (a != g.army) for (Group e : a.groups) if (e.fights() && e.off(g) < 40)
            for (Fighter f : e.standing) {
                double ahead = (f.x - g.markX) * g.faceX + (f.z - g.markZ) * g.faceZ, side = Math.abs((f.x - g.markX) * g.faceZ - (f.z - g.markZ) * g.faceX);
                if (ahead > -2 && side < g.wide / 2 + 3) least = Math.min(least, ahead);
            }
        return least;
    }

    private void find(int now) {
        if (g.way != null && !battle.mayFind()) return; // the next tick will do
        g.wayX = toX;
        g.wayZ = toZ;
        g.wayMade = now;
        g.wayAt = 0;
        boolean hide = g.order.kind() == Order.Kind.GO_ROUND_LEFT || g.order.kind() == Order.Kind.GO_ROUND_RIGHT;
        boolean wary = hide || g.shooters() && g.stance != Group.Stance.CHARGE;
        g.way = battle.ground.way(g.markX, g.markZ, toX, toZ, !wary ? null : (x, z) -> {
            double n = 0;
            for (Group e : g.army.enemy.groups) if (e.fights() && g.army.sight.knows(e, now)) {
                Sight.Seen s = g.army.sight.of(e);
                double d = Math.hypot(s.x() - x, s.z() - z), from = hide ? 48 : 20;
                if (e != g.order.target() && d < from || d < 30 && hide) n += 5 * (1 - d / from);
                else if (hide && d < Sight.OPEN && !battle.ground.wooded(x, z) && battle.ground.over(s.x(), s.z(), x, z)) n += 0.35;
            }
            return n;
        }, g.breed().swims());
    }

    /** The shape's middle along its way, waiting for whoever lags. */
    private void march(int now, double pace, double fx, double fz) {
        double left = Math.hypot(toX - g.markX, toZ - g.markZ);
        boolean backward = g.order.kind() == Order.Kind.FALL_BACK || g.order.kind() == Order.Kind.GO_TO && left < 30 && (toX - g.markX) * fx + (toZ - g.markZ) * fz < -0.3 * left;
        boolean stood = !g.moving;
        g.moving = left > 0.6;
        g.stepX = g.stepZ = 0;
        if (stood && left > 3) {
            g.setOff = now;
            heed(now);
        }
        double wx = 0, wz = 0;
        if (g.moving) {
            if (left < 5) { // the last steps need no way found
                g.way = null;
                wx = toX;
                wz = toZ;
            } else {
                if (g.way == null || Math.hypot(toX - g.wayX, toZ - g.wayZ) > Math.max(6, left * 0.2) && now - g.wayMade > 10 || now - g.wayMade > 160) find(now);
                while (g.wayAt < g.way.length - 1 && Math.hypot(g.way[g.wayAt][0] - g.markX, g.way[g.wayAt][1] - g.markZ) < 3) g.wayAt++;
                boolean last = g.wayAt == g.way.length - 1;
                wx = last ? toX : g.way[g.wayAt][0];
                wz = last ? toZ : g.way[g.wayAt][1];
            }
            double dx = wx - g.markX, dz = wz - g.markZ, d = Math.max(1e-6, Math.hypot(dx, dz));
            double step = g.speed() * pace * g.shape.pace * battle.ground.pace(g.markX, g.markZ, g.breed(), g.body * g.deep) * (g.ragged > 4.5 ? 0.15 : g.ragged > 2.5 ? 0.55 : 1);
            step = Math.min(step, d);
            g.markX += g.stepX = dx / d * step;
            g.markZ += g.stepZ = dz / d * step;
            if (left > 14 && !backward) { // on the march they look where they go
                fx = dx / d;
                fz = dz / d;
            }
        }
        double want = Math.hypot(fx, fz);
        if (want < 1e-6) return;
        fx /= want;
        fz /= want;
        double dot = fx * g.faceX + fz * g.faceZ, cross = g.faceX * fz - g.faceZ * fx;
        double off = Math.toDegrees(Math.abs(Math.atan2(cross, dot)));
        if (g.army.timed && dot < ABOUT && !g.engaged(now)) {
            g.faceX = fx;
            g.faceZ = fz;
            g.placed = -10_000;
            return;
        }
        if (!g.army.timed && !g.engaged(now)) { // the shape is there anew at once, and each walks to their place in it: nothing swings round like a gate
            if (off < (g.moving && left > 14 ? TURNS_MARCHING : TURNS)) g.turnSince = -1;
            else if (g.turnSince < 0) g.turnSince = now;
            else if (now - g.turnSince >= MEANT) {
                g.turnSince = -1;
                g.faceX = fx;
                g.faceZ = fz;
                if (off >= DEALS) {
                    g.placed = -10_000;
                    place(now, false);
                }
                heed(now);
            }
            return;
        }
        g.turnSince = -1;
        double turn = Math.toRadians(g.has(Troop.Trait.HEAVY) ? 1.6 : 2 + 0.4 * g.tier()), by = Math.max(-turn, Math.min(turn, Math.atan2(cross, dot)));
        double c = Math.cos(by), s = Math.sin(by), nx = g.faceX * c - g.faceZ * s;
        g.faceZ = g.faceX * s + g.faceZ * c;
        g.faceX = nx;
    }

    /** Deals out the places: whoever has one keeps it, the ranks behind fill gaps, and after a turn everyone takes the nearest. */
    private void place(int now, boolean first) {
        int n = g.count();
        double most = g.order.width() > 0 ? g.order.width() : 0;
        if (!first && g.moving && g.shape != Shape.RING) {
            double room = battle.ground.room(g.markX, g.markZ, g.faceZ, -g.faceX, 44, g.breed().swims());
            if (room < g.shape.width(n, g.body)) most = Math.max(2.5, most > 0 ? Math.min(most, room) : room);
        }
        boolean again = g.places == null || g.places.length != n || g.placed < 0 || Math.abs(most - g.wide0) > 2 || g.placedShape != g.shape;
        if (!again) return;
        boolean deal = g.placed < 0 || g.placedShape != g.shape || Math.abs(most - g.wide0) > 2;
        g.places = g.shape.places(n, g.body, g.deep, most);
        g.wide = most > 0 ? most : g.shape.width(n, g.body);
        g.wide0 = most;
        g.placed = now;
        g.placedShape = g.shape;
        if (!deal || first) return;
        // The nearest free one for each place, from the front: the best and the whole stand there.
        List<Fighter> left = new ArrayList<>(g.standing);
        g.standing.clear();
        for (double[] p : g.places) {
            double x = g.markX + g.faceZ * p[0] + g.faceX * p[1], z = g.markZ - g.faceX * p[0] + g.faceZ * p[1], least = 1e18;
            Fighter best = null;
            for (Fighter f : left) {
                double d = (f.x - x) * (f.x - x) + (f.z - z) * (f.z - z) + (f.health < f.whole * 0.35 ? 9 : 0);
                if (d < least) {
                    least = d;
                    best = f;
                }
            }
            left.remove(best);
            g.standing.add(best);
        }
        if (!g.army.timed) shorten();
    }

    /** Two whose ways would be shorter the other way round change places, so that nobody has to walk right through the rest. */
    private void shorten() {
        int n = g.count();
        double[][] at = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] p = g.places[i];
            at[i] = new double[] {g.markX + g.faceZ * p[0] + g.faceX * p[1], g.markZ - g.faceX * p[0] + g.faceZ * p[1]};
        }
        boolean better = true;
        for (int pass = 0; pass < 3 && better; pass++) {
            better = false;
            for (int i = 0; i < n; i++) for (int j = i + 1; j < n; j++) {
                Fighter a = g.standing.get(i), b = g.standing.get(j);
                if (far(a, at[j]) + far(b, at[i]) >= far(a, at[i]) + far(b, at[j]) - 0.5) continue;
                g.standing.set(i, b);
                g.standing.set(j, a);
                better = true;
            }
        }
    }

    private static double far(Fighter f, double[] to) {
        return (f.x - to[0]) * (f.x - to[0]) + (f.z - to[1]) * (f.z - to[1]);
    }

    /** Where each one's place is now, out of trees and off the river's bed. */
    private void spots(int now) {
        if (g.places == null || g.places.length != g.count()) place(now, false);
        double lag = 0;
        Ground ground = battle.ground;
        boolean dry = !ground.wet(g.markX, g.markZ);
        for (int i = 0; i < g.count(); i++) {
            Fighter f = g.standing.get(i);
            double[] p = g.places[i];
            if (now >= f.heedsAt) {
                f.mindX = g.markX;
                f.mindZ = g.markZ;
                f.mindFaceX = g.faceX;
                f.mindFaceZ = g.faceZ;
            } else if (now - g.setOff > SEES + 3 * RANK) { // it hasn't seen the turn yet, and walks on as it did
                f.mindX += g.stepX;
                f.mindZ += g.stepZ;
            }
            double left = p[0], front = p[1];
            if (!g.army.timed && now > 0) { // nobody stands on a line drawn with a ruler
                double room = g.shape == Shape.TIGHT || g.shape == Shape.RING ? 0.15 : Math.min(1.5, g.shape.apart - 0.7), drift = g.moving ? DRIFTS * room : 0;
                left += room * OFF * (2 * own(f, 2) - 1) + drift * Math.sin(now * (0.02 + 0.02 * own(f, 4)) + 6 * own(f, 5));
                front += room * OFF * (2 * own(f, 3) - 1) + drift * Math.sin(now * (0.02 + 0.02 * own(f, 6)) + 6 * own(f, 7));
            }
            double x = f.mindX + f.mindFaceZ * left + f.mindFaceX * front, z = f.mindZ - f.mindFaceX * left + f.mindFaceZ * front;
            for (int k = 0; k < 4 && (ground.solid(x, z) || dry && ground.wet(x, z)); k++) {
                x += (g.markX - x) * 0.3;
                z += (g.markZ - z) * 0.3;
            }
            f.placeX = x;
            f.placeZ = z;
            lag += Math.min(12, f.off(x, z));
        }
        g.ragged = lag / g.count();
    }
}
