package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

/**
 * One fighter in the ranks: keeps its place, strikes what its group's stance lets it, goes to a neighbour's help, and runs when they do.
 * When it winds up a blow, guards or waits for an opening is {@link Melee}'s, and whether it dares to stay is {@link Fear}'s.
 */
final class SoldierMind {
    /** The most who go for one foe at once. */
    static final int CROWD = 3;

    /** Blocks from its place within which one walks along with its group, how much of what is missing it makes up in a tick, and how near is near enough to stand. */
    private static final double ALONG = 3.5, CATCHES = 0.05, STANDS = 0.4;

    private final Battle battle;

    SoldierMind(Battle battle) {
        this.battle = battle;
    }

    void tick(Fighter f, int now) {
        double moved = f.off(f.lastX, f.lastZ);
        f.still = moved < f.speed * 0.3 ? f.still + 1 : 0;
        f.stuck = f.pace > 0 && moved < f.speed * 0.2 ? f.stuck + 1 : 0;
        if (f.stuck > 12) { // the other way round, then
            f.hand = -f.hand;
            f.stuck = 0;
        }
        boolean straight = f.pace > 1.2 && moved > f.speed * 0.9 && ((f.x - f.lastX) * f.goX + (f.z - f.lastZ) * f.goZ) > moved * 0.7;
        f.run = straight ? f.run + moved : Math.max(0, f.run - 1.5);
        f.lastX = f.x;
        f.lastZ = f.z;
        if (f.crosses) { // over or under them: nothing else matters till it is there
            f.shoots = false;
            f.foe = null;
            f.group.pass.move(f, now);
            return;
        }
        if (now - f.lookedAt >= 60) {
            // It walked for three seconds and is where it was: out of the corner it is in, and round the other way each time.
            if (f.pace > 0.5 && f.off(f.wasX, f.wasZ) < 1.5 && now - f.lookedAt < 80 && (f.foe == null || !f.reaches(f.foe)) && now >= f.downUntil) {
                f.hand = -f.hand;
                f.asideUntil = now + 50;
                f.asideX = (f.goZ * f.hand - f.goX * 0.5) * 8;
                f.asideZ = (-f.goX * f.hand - f.goZ * 0.5) * 8;
            }
            f.lookedAt = now;
            f.wasX = f.x;
            f.wasZ = f.z;
        }
        f.shoots = false;
        f.pace = 0;
        if (now < f.downUntil) {
            f.foe = null;
            f.run = 0;
            return;
        }
        if (f.foe != null && (!f.foe.up() || f.foe.out(f))) f.foe = null;
        if (f.pinned(now)) {
            if (f.foe != null) face(f, f.foe);
            return;
        }
        if (f.steps(now) && f.stepsFrom.up()) { // out of the way of a blow, with its face to it
            face(f, f.stepsFrom);
            go(f, f.x + f.stepX * 3, f.z + f.stepZ * 3, 1.6);
            return;
        }
        if (now < f.asideUntil && (f.foe == null || f.off(f.foe) > gap(f, f.foe) + 0.5)) {
            go(f, f.x + f.asideX, f.z + f.asideZ, 1.2);
            return;
        }
        if (f.army.mob) mob(f, now);
        else if (f.leader()) lead(f, now);
        else rank(f, now);
    }

    // ---- as creatures fought before ----------------------------------------------------------------------------

    /** Each at whoever is nearest, and nothing else. */
    private void mob(Fighter f, int now) {
        if (f.group == null ? !f.army.stands() : f.runs) {
            f.foe = null;
            go(f, f.x + f.army.home.x * 12, f.z + f.army.home.z * 12, 1.5);
            return;
        }
        if (f.foe == null || !f.foe.up() || now % 10 == f.thinkAt) {
            f.foe = null;
            double least = 1e9;
            for (Fighter e : f.army.enemy.fighters) if (e.up() && !e.out(f) && f.off(e) < least) {
                least = f.off(e);
                f.foe = e;
            }
        }
        if (f.foe == null) return;
        double d = f.off(f.foe), range = f.range();
        if (range > 0 && d < range && d > 3) {
            f.shoots = clear(f, f.foe);
            face(f, f.foe);
            if (!f.shoots) go(f, f.foe.x, f.foe.z, 1);
            return;
        }
        fight(f, 1.5);
    }

    // ---- in the ranks ------------------------------------------------------------------------------------------

    private void rank(Fighter f, int now) {
        Group g = f.group;
        if (f.runs || f.slips || g.stance == Group.Stance.RUN) {
            f.foe = null;
            flee(f, g);
            return;
        }
        if (g.coming.contains(f)) {
            come(f, g, now);
            return;
        }
        boolean think = now % (f.tier >= 4 ? 5 : f.tier >= 2 ? 10 : 20) == f.thinkAt % (f.tier >= 4 ? 5 : 10);
        if (f.foe != null && (!f.foe.up() || f.foe.runs && g.order.target() != f.foe.group && f.off(f.foe) > 5)) f.foe = null;
        double range = g.order.shoot() ? f.range() : 0;
        if (think || f.foe == null && now % 5 == f.thinkAt % 5) f.foe = pick(f, g, range);
        f.lookX = g.faceX;
        f.lookZ = g.faceZ;
        double d = f.foe == null ? 1e9 : f.off(f.foe), off = f.off(f.placeX, f.placeZ);
        if (range > 0 && g.stance == Group.Stance.CHARGE && d > 6 && f.foe != null) { // sent in, they shoot as they go, and strike from close to
            if (d <= reach(f, range) && clear(f, f.foe)) {
                f.shoots = true;
                face(f, f.foe);
            } else go(f, f.foe.x, f.foe.z, 1.4);
            return;
        }
        if (range > 0 && d > 3.5 && g.stance != Group.Stance.CHARGE) {
            // Shooters keep their places, and loose whenever the way is clear.
            boolean steady = f.has(Troop.Trait.FAST) || off < 2.5;
            if (f.foe != null && d <= reach(f, range) && steady && clear(f, f.foe)) {
                f.shoots = true;
                face(f, f.foe);
            }
            keep(f, g, off);
            return;
        }
        if (f.foe == null) {
            if (g.stance == Group.Stance.CHARGE && g.order.target() != null && !g.order.target().standing.isEmpty() && g.off(g.order.target()) < 30) go(f, g.order.target().x, g.order.target().z, 1.6);
            else keep(f, g, off);
            return;
        }
        if (!f.army.timed && gives(f, g, now)) {
            // Back a step at a time, face to the foe. Whoever is at arm's length still gets a blow.
            face(f, f.foe);
            double away = Math.max(0.1, d);
            go(f, f.x + (f.x - f.foe.x) / away * 3 - g.faceX, f.z + (f.z - f.foe.z) / away * 3 - g.faceZ, f.landsAt >= 0 ? 0.3 : 0.8);
            return;
        }
        if (now < f.restUntil && d > gap(f, f.foe) + 1) { // changing places with one behind
            keep(f, g, off);
            return;
        }
        switch (g.stance) {
            case CHARGE -> fight(f, 1.7);
            case WALK -> {
                if (f.foe.off(f.placeX, f.placeZ) < 5 + f.strikes()) fight(f, 1);
                else keep(f, g, off);
            }
            default -> {
                // Held to its place: a step out of it at most, and a better soldier's place includes its neighbour's.
                if (d <= gap(f, f.foe)) {
                    face(f, f.foe);
                    if (off > 1.6) go(f, f.placeX, f.placeZ, 0.5);
                } else if (f.foe.off(f.placeX, f.placeZ) < 2.6 + f.strikes() && !g.moving) fight(f, 0.9);
                else keep(f, g, off);
            }
        }
    }

    /** Whether it steps back: badly hurt, or nearly surrounded, with friends to step back to. The greenest don't know when to. */
    private static boolean gives(Fighter f, Group g, int now) {
        if (f.stuck > 6 || g.standing.size() < 3 || f.off(f.foe) > 3.5 + f.strikes()) return false;
        if (f.tier >= 2 && f.foes >= CROWD && g.stance != Group.Stance.CHARGE) return f.off(f.placeX, f.placeZ) < 2.5;
        return f.hurt() && f.foes > 0 && (g.stance == Group.Stance.CHARGE ? f.off(g.x, g.z) < 12 : f.off(f.placeX, f.placeZ) < 3.5);
    }

    /** To its group from the edge of the field, with a blow for whoever stands in its way. */
    private void come(Fighter f, Group g, int now) {
        if (f.foe != null && (f.foe.runs || f.off(f.foe) > 6 + f.strikes())) f.foe = null;
        if (f.foe == null && now % 5 == f.thinkAt % 5) for (Fighter e : f.army.enemy.fighters) if (e.up() && !e.runs && f.off(e) < (f.foe == null ? 4 + f.strikes() : f.off(f.foe))) f.foe = e;
        if (f.foe != null) {
            fight(f, 1.3);
            return;
        }
        if (g.comeWay != null) while (f.comeAt < g.comeWay.length - 1 && f.off(g.comeWay[f.comeAt][0], g.comeWay[f.comeAt][1]) < 6) f.comeAt++;
        double[] to = g.comeWay == null || f.comeAt >= g.comeWay.length - 1 ? new double[] {g.x, g.z} : g.comeWay[f.comeAt];
        go(f, to[0], to[1], 1.5);
    }

    /** Home, each by its own line, and by a way round only where there is something in the way. */
    private void flee(Fighter f, Group g) {
        double hx = f.x + f.army.home.x * 12, hz = f.z + f.army.home.z * 12;
        if (!f.breed.swims() && battle.ground.wet(hx, hz) && g.way != null && !g.standing.isEmpty()) {
            double[] to = g.way[Math.min(g.wayAt, g.way.length - 1)];
            while (g.wayAt < g.way.length - 1 && g.off(to[0], to[1]) < 8) to = g.way[++g.wayAt];
            go(f, to[0], to[1], 1.5);
        } else go(f, hx, hz, 1.5);
    }

    private double reach(Fighter f, double range) {
        return battle.ground.height(f.x, f.z) >= battle.ground.height(f.foe.x, f.foe.z) + 3 ? range * 1.25 : range;
    }

    /** To its place, in a hurry if it has fallen behind. */
    private void keep(Fighter f, Group g, double off) {
        double own = 0.93 + 0.14 * Drill.own(f, 8), step = Math.hypot(g.stepX, g.stepZ);
        if (g.army.timed) {
            if (off > 0.35) go(f, f.placeX, f.placeZ, Math.min(1.7, off < 1 ? 0.6 : off < 2.5 ? 1.05 : 1.7));
        } else if (step > 1e-6 && off < ALONG && battle.now() >= f.heedsAt) {
            // Along with the others at its own pace: whoever is ahead of its place takes shorter steps, and whoever is behind longer ones.
            double x = g.stepX + (f.placeX - f.x) * CATCHES * own, z = g.stepZ + (f.placeZ - f.z) * CATCHES * own;
            go(f, f.x + x * 20, f.z + z * 20, Math.min(1.7, Math.hypot(x, z) / f.speed));
        } else if (off > STANDS) go(f, f.placeX, f.placeZ, own * Math.min(1.7, off < 1 ? 0.6 : off < 4 ? 1.05 : 1.5));
        if (!f.shoots && off < 2) {
            f.lookX = f.mindFaceX;
            f.lookZ = f.mindFaceZ;
            if (g.shape == Shape.RING) {
                f.lookX = f.x - g.markX;
                f.lookZ = f.z - g.markZ;
            }
        }
    }

    /** Whom to go for: near, not crowded already, and for a good soldier one who is hurt or looks elsewhere. */
    private Fighter pick(Fighter f, Group g, double range) {
        double far = range > 0 ? range * 1.25 : switch (g.stance) {
            case CHARGE -> 16;
            case WALK -> 7 + f.strikes();
            default -> 4 + f.strikes();
        };
        Group want = g.order.target();
        Fighter mark = marked(f), best = null;
        double least = 1e9;
        for (Group e : f.army.enemy.groups) {
            if (e.off(f.x, f.z) > far + 26) continue;
            if (range > 0 && !f.army.sight.of(e).now) continue;
            for (Fighter o : e.all) {
                if (!o.up() || o.out(f)) continue;
                double d = f.off(o);
                if (d > far) continue;
                double c = d;
                if (range > 0) {
                    if (d < 3.5) c -= 20;
                    c += o.runs ? 12 : 0;
                    c -= e == g.foe ? 5 : 0;
                } else {
                    if (o.foes >= CROWD && o != f.foe) c += 7;
                    if (o.runs) c += e == want ? 0 : 9;
                    if (e == want) c -= 1.5;
                    if (f.tier >= 3) c -= (Blows.front(o, f.x, f.z) ? 0 : 1.6) + 1.4 * (1 - o.health / o.whole);
                }
                if (o == f.sent && battle.now() < f.sentUntil) c -= SENT;
                else if (o == mark) c -= MARKED + (o.foes >= CROWD && range <= 0 ? 7 : 0);
                if (o == f.foe) c -= 1.2;
                if (c < least) {
                    least = c;
                    best = o;
                }
            }
        }
        for (Fighter l : f.army.enemy.leaders) if (l.up() && f.off(l) < Math.min(far, 8) && (l.foes < CROWD + 2 || l == f.foe) && f.off(l) < least + 1) {
            best = l;
            least = f.off(l) - 1; // another only if they are nearer still
        }
        return best;
    }

    /** How much nearer one seems whom the player who leads strikes at, for how many ticks, and from how near that player is followed. */
    private static final double MARKED = 5, FOLLOWED = 16;
    /** And one it was sent at: it goes for no other that is as near as it may leave its place for. */
    private static final double SENT = 24;
    private static final int MARKS = 120;

    /** Whom the player who leads its side has just struck, if it is one of those near them: a pack goes for what its alpha goes for. */
    private Fighter marked(Fighter f) {
        for (Fighter l : f.army.leaders) if (l.played && l.up() && l.marks != null && l.marks.up() && battle.now() - l.markedAt < MARKS && l.off(f) < FOLLOWED) return l.marks;
        return null;
    }

    /** The middles of two bodies when one can just strike the other. */
    static double gap(Fighter f, Fighter to) {
        return f.reach - f.body / 2 + f.half(to.x, to.z) + to.half(f.x, f.z);
    }

    private void fight(Fighter f, double pace) {
        Fighter e = f.foe;
        double d = f.off(e);
        face(f, e);
        if (d <= gap(f, e)) return;
        double x = e.x, z = e.z;
        if (d < 6 && f.breed.known() && e == marked(f) && Blows.front(e, f.x, f.z)) { // the leader has its face: round to its soft side
            x -= e.faceX * 1.6 + e.faceZ * f.hand * 1.2;
            z -= e.faceZ * 1.6 - e.faceX * f.hand * 1.2;
        } else if (e.foes > CROWD && d < 6) { // round to where there is room
            double dx = f.x - e.x, dz = f.z - e.z;
            x += -dz * f.hand * 0.9 + dx * 0.4;
            z += dx * f.hand * 0.9 + dz * 0.4;
        }
        go(f, x, z, pace);
    }

    private static void face(Fighter f, Fighter e) {
        f.lookX = e.x - f.x;
        f.lookZ = e.z - f.z;
    }

    private void go(Fighter f, double x, double z, double pace) {
        // Nobody leaves the field but over their own edge, and only to get away.
        double most = battle.size.half() - 1, hx = f.army.home.x * most, hz = f.army.home.z * most;
        boolean leaves = Battle.leaves(f);
        if (!leaves || hx == 0 || x * hx < 0) x = Math.max(-most, Math.min(most, x));
        if (!leaves || hz == 0 || z * hz < 0) z = Math.max(-most, Math.min(most, z));
        double[] s = battle.ground.step(f.x, f.z, x, z, f.hand, f.has(Troop.Trait.FAST) && f.tier >= Blows.MOVE); // the greener ones run onto stakes
        f.goX = s[0];
        f.goZ = s[1];
        f.pace = pace;
        if (f.lookX * f.lookX + f.lookZ * f.lookZ < 1e-9 || pace > 1.3 && f.foe == null) {
            f.lookX = s[0];
            f.lookZ = s[1];
        }
    }

    /** Whether no friend is in the way of a shot. From tier V, or from well above them, they shoot over their own line, though not out of a wood. */
    private boolean clear(Fighter f, Fighter to) {
        Ground g = battle.ground;
        double dx = to.x - f.x, dz = to.z - f.z, d = Math.max(0.1, Math.hypot(dx, dz));
        if (!g.over(f.x, f.z, to.x, to.z)) return false;
        dx /= d;
        dz /= d;
        for (double s = 2; s < d - 1.5; s += 1.5) if (g.solid(f.x + dx * s, f.z + dz * s) && !g.covers(f.x + dx * s, f.z + dz * s)) return false;
        if ((f.tier >= Blows.SECOND_MOVE || g.height(f.x, f.z) >= g.height(to.x, to.z) + 4) && !g.wooded(f.x, f.z)) return true;
        for (Fighter o : f.army.fighters) if (o != f && o.up()) {
            double along = (o.x - f.x) * dx + (o.z - f.z) * dz;
            if (along > 0.8 && along < d && Math.abs((o.x - f.x) * dz - (o.z - f.z) * dx) < 0.4 * o.body) return false;
        }
        return true;
    }

    // ---- the leader --------------------------------------------------------------------------------------------

    /** A rival leader: behind the line where all can see it, and a blow for whoever gets through. Players lead as they like. */
    private void lead(Fighter f, int now) {
        Commander c = f.army.commander;
        if (!f.army.stands()) {
            f.foe = null;
            go(f, f.x + f.army.home.x * 12, f.z + f.army.home.z * 12, 1.5);
            return;
        }
        if (now % 5 == 0 || f.foe != null && !f.foe.up()) {
            f.foe = null;
            double least = c.met && f.health > f.whole * 0.4 && !f.breed.is(dev.primordia.core.people.WayOfLife.HERD) ? 15 : 6; // into it when the lines meet, and out again when hurt. A herd needs its leader: that one stays back
            for (Fighter e : f.army.enemy.fighters) if (e.up() && !e.out(f) && f.off(e) < least) {
                least = f.off(e);
                f.foe = e;
            }
        }
        f.lookX = c.faceX;
        f.lookZ = c.faceZ;
        if (f.foe != null) {
            fight(f, 1.2);
            return;
        }
        Group mid = c.middle();
        double back = c.plan() == Plan.RING ? 0 : 13, x = mid == null ? c.frontX : mid.x, z = mid == null ? c.frontZ : mid.z;
        x -= c.faceX * back;
        z -= c.faceZ * back;
        double off = f.off(x, z);
        if (off > 2.5) go(f, x, z, off > 14 ? 1.5 : 1);
    }
}
