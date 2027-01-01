package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

/**
 * What a group does by itself: twice a second it weighs the {@link Job}s its army's plan offers it, does the best, and turns that into an
 * {@link Order}, the same as a player would give. The sums are Mount & Blade II: Bannerlord's, in our own words (docs/battle-ai.md).
 */
final class GroupMind {
    /** Ticks between two looks. */
    private static final int LOOK = 10;
    /** Nothing else is worth as much: what everyone does when all go forward, or runs for home. */
    private static final double ABOVE_ALL = 9;
    /** What leaving its place for a friend, or after whoever runs, is worth. They are ours: just enough to beat a job it has settled in. */
    private static final double FRIEND = 1.3;
    /** Blocks from its foe within which the line has to be before riders go in. */
    private static final double BACKED = 30;
    /** Riders on guard ride at a foe within so many blocks of their post, turn back so many from it, and are on guard again so near to it. */
    private static final double GUARD_COMES = 36, GUARD_LEAVES = 43, GUARD_POST = 20;

    private final Battle battle;
    private final Group g;
    private final Army army;
    // What it sees, worked out at each look.
    private Group near, nearFast, prey, broken;
    private double gap, fastGap, fastWas = 1e9;
    private boolean shotAt, line, met, braces, out;

    GroupMind(Battle battle, Group g) {
        this.battle = battle;
        this.g = g;
        this.army = g.army;
    }

    void tick(int now) {
        if (g.standing.isEmpty() || now % LOOK != g.id % LOOK) return;
        look(now);
        if (g.told != null) {
            give(g.told, now);
            return;
        }
        Job best = g.job;
        double most = 0;
        for (Job j : Job.values()) {
            double s = weight(j, now) * (j == g.job ? keeps(now) : 1);
            if (s > most) {
                most = s;
                best = j;
            }
        }
        if (best != g.job) {
            g.job = best;
            g.jobSince = now;
            g.round = 0;
        }
        give(order(now), now);
    }

    /** How many times its weight the job it is at counts: most just after a change, so it doesn't dither. */
    private double keeps(int now) {
        BattleTuning t = BattleTuning.now();
        return line(now - g.jobSince, 100, t.jobKeepsNew(), 200, t.jobKeeps());
    }

    /** From one value to another as something goes from here to there, and no further. */
    static double line(double at, double from, double first, double to, double last) {
        return first + (last - first) * Math.max(0, Math.min(1, (at - from) / (to - from)));
    }

    private void give(Order o, int now) {
        if (!o.like(g.order)) g.orderSince = now;
        g.order = o;
        if (o.shape() != null) g.shape = o.shape() == Shape.RING && g.count() < Shape.RING_LEAST ? Shape.TIGHT : o.shape();
    }

    private void look(int now) {
        near = nearFast = prey = broken = null;
        gap = fastGap = 1e9;
        line = army.line(g);
        met = army.commander.met;
        shotAt = now - g.lastStruck < 200 && battle.shotAt(g);
        double best = -1e9, runs = 60;
        for (Group e : army.enemy.groups) {
            if (!army.sight.knows(e, now)) continue;
            Sight.Seen s = army.sight.of(e);
            double d = Math.max(0, Math.hypot(s.x() - g.x, s.z() - g.z) - 3);
            if (!e.fights()) {
                if (e.left().isEmpty()) continue;
                if (d < runs) {
                    runs = d;
                    broken = e;
                }
                continue;
            }
            if (d < gap) {
                gap = d;
                near = e;
            }
            if (e.fast() && d < fastGap) {
                fastGap = d;
                nearFast = e;
            }
            double w = likes(e) - d / 28 - 0.45 * others(e) + (e == g.foe ? 0.25 : 0);
            if (w > best) {
                best = w;
                prey = e;
            }
        }
        // In shape, whoever is in front is whom it fights.
        if (near != null && !g.fast() && gap < 12) prey = near;
        g.foe = prey;
        // Riders who come at a line are met standing.
        double time = nearFast == null ? 1e9 : fastGap / top(nearFast);
        braces = g.foot() && nearFast != null && nearFast.type != Troop.Group.RUNNING_SHOTS && time < (braces ? 8 : 6) && (braces || fastGap < fastWas - 0.5) && comes(nearFast);
        fastWas = fastGap;
    }

    /** Blocks a second at a run. */
    private static double top(Group e) {
        return e.speed() * Commander.TOP * 20;
    }

    /** Whether an enemy group faces this one, more or less. */
    private boolean comes(Group e) {
        Sight.Seen s = army.sight.of(e);
        double dx = g.x - s.x(), dz = g.z - s.z();
        return dx * s.faceX() + dz * s.faceZ() > 0.5 * Math.hypot(dx, dz);
    }

    /** How good it would be against a group, as both stand. */
    private double likes(Group e) {
        double w = 0;
        boolean behind = behind(e);
        if (behind) w += 0.8;
        if (g.fast()) {
            w += e.shooters() ? 1.1 : 0;
            w -= !behind && (e.has(Troop.Trait.BRACED) || e.has(Troop.Trait.SHIELDED)) ? 1.0 : 0;
            w -= e.fast() && g.type == Troop.Group.RUNNING_SHOTS ? 0.6 : 0;
        }
        if (g.has(Troop.Trait.SHOCK)) w += e.has(Troop.Trait.SHIELDED) || e.has(Troop.Trait.BRACED) ? 0.5 : 0;
        if (g.has(Troop.Trait.BRACED)) w += e.fast() ? 0.5 : 0;
        if (g.shooters()) w += e.has(Troop.Trait.SHIELDED) ? -0.5 : 0.3;
        return army.sight.of(e).now && e.engaged(battle.now()) ? w + 0.3 : w;
    }

    private double x(Group e) {
        return army.sight.of(e).x();
    }

    private double z(Group e) {
        return army.sight.of(e).z();
    }

    /** How far one of its own groups is from an enemy's, as far as is known. */
    private double away(Group own, Group e) {
        return own.off(x(e), z(e));
    }

    /** Whether it stands beside or behind a group. */
    private boolean behind(Group e) {
        Sight.Seen s = army.sight.of(e);
        double dx = g.x - s.x(), dz = g.z - s.z(), d = Math.max(1e-6, Math.hypot(dx, dz));
        return e.shape != Shape.RING && (dx * s.faceX() + dz * s.faceZ()) / d < 0.1;
    }

    private int others(Group e) {
        int n = 0;
        for (Group o : army.groups) if (o != g && o.fights() && o.foe == e && !o.shooters()) n++;
        return n;
    }

    /** Which of its own side an enemy group has nearest. */
    private Group facing(Group e) {
        Group best = g;
        for (Group o : army.groups) if (o.fights() && away(o, e) < away(best, e)) best = o;
        return best;
    }

    // ---- what each job is worth --------------------------------------------------------------------------------

    /** The job's own weight, or 0 where its plan doesn't offer it to this sort of group at this stage. */
    private double weight(Job j, int now) {
        Commander c = army.commander;
        Plan plan = c.plan();
        boolean joined = c.joined, forward = plan == Plan.ALL_FORWARD, leaving = plan == Plan.LEAVE_TOGETHER, waits = plan.waits(), stands = plan == Plan.RING || plan == Plan.HOLD_THE_CROSSING;
        boolean shots = g.shotsOnFoot(), circles = g.type == Troop.Group.RUNNING_SHOTS, rides = g.riders() || circles && g.range() == 0;
        if (forward) return j == Job.CHARGE && prey != null || j == Job.CHASE && prey == null && broken != null ? ABOVE_ALL : j == Job.WALK_UP ? 1 : 0;
        double time = near == null ? 1e9 : gap / top(near);
        return switch (j) {
            case HOLD -> g.foot() && (waits || leaving) ? 1 : 0.01;
            case WALK_UP -> (g.foot() || rides && plan == Plan.RIDERS_FIRST && !joined) && !waits && !leaving ? 1 : 0;
            case CHARGE -> prey == null ? 0 : Math.max(charge(false), !stands && !leaving && (g.foot() && (joined || waits) || rides && joined && backed()) ? charge(true) : 0);
            case SCREEN -> shots && !leaving && (!joined || stands || plan == Plan.WEAR_THEM_DOWN) && plan != Plan.RING ? shoots() * trust(now) * line(time, 4, 0.5, 8, 1.2) : 0;
            case SHOOT_BEHIND -> shots && waits && !joined && c.over ? ABOVE_ALL : shots ? shoots() * (plan == Plan.RING ? 1 : trust(now) * squarely() * line(time, 4, 1.2, 8, 0.5)) : 0;
            case SKIRMISH -> shots && !leaving && plan != Plan.HOLD_THE_CROSSING && (joined || plan == Plan.PUSH_TOGETHER || plan == Plan.RIDERS_FIRST || plan == Plan.RING) ? shoots() : 0;
            case HARRY -> circles && g.range() > 0 && prey != null ? 1 : 0;
            case GUARD_SIDE -> rides && !(plan == Plan.RIDERS_FIRST && !joined) && !(joined && !stands && !leaving && backed()) ? 1.2 : circles ? 0.5 : 0;
            case GO_ROUND -> !rides || !joined || stands || leaving || prey == null ? 0 : g.job == Job.GO_ROUND && g.round < 3 || facing(prey) != g && behind(prey) ? 1.2 : 0;
            case FLY_OVER, DIG_UNDER -> g.pass == null || g.pass.over != (j == Job.FLY_OVER) || leaving || prey == null ? 0 : g.job == j && g.round == 2 && now - g.roundSince < 200 || crosses(now, joined) ? CROSSES : 0;
            case LIE_IN_WATER -> lies(now, leaving) ? CROSSES : 0;
            case VANGUARD -> rides && plan == Plan.RIDERS_FIRST && !joined ? 1.2 : 0;
            case PULL_BACK -> pullBack() * (leaving && !g.foot() ? 1.5 : 1);
            case RESERVE -> 0.04;
            case HELP -> line && !stands && !leaving && pressing(now, waits ? 24 : 34) != null ? FRIEND : 0;
            case CHASE -> broken == null || gap < 24 || line && !army.enemyMostlyBroken() ? 0 : g.fast() || army.enemyMostlyBroken() && g.range() == 0 ? FRIEND : 0;
            case RUN -> leaving && c.nearHome ? ABOVE_ALL : 0;
            case REGROUP -> 0;
        };
    }

    /** What crossing over or under them is worth to those who can, and lying in water to those who swim: more than anything else at the time. */
    private static final double CROSSES = 2.2;

    /** Whether now is the time to cross. Fliers go once the lines are about to meet. Diggers are long about it, so they go down as soon as they are near enough, but never out of a fight they are in, nor from a line that can't hold without them, nor to come up behind as many as they are: those would swallow them. */
    private boolean crosses(int now, boolean joined) {
        Group t = roundFor();
        if (g.pass.over) return joined && g.pass.open(now, t);
        return g.job == Job.DIG_UNDER ? g.pass.open(now, t) : !g.engaged(now) && t != null && g.count() > t.count() && holds() && g.pass.may(now, t);
    }

    /** Whether the line holds without this group: the rest who fight hand to hand on foot are at least half as many as the enemy's. */
    private boolean holds() {
        int own = 0, theirs = 0;
        for (Group o : army.groups) if (o != g && o.fights() && o.foot()) own += o.count();
        for (Group e : army.enemy.groups) if (e.fights() && e.foot()) theirs += e.count();
        return own * 2 >= theirs;
    }

    /** How far from their post swimmers go for water, and how near the enemy comes before they look whether it comes for them. */
    private static final double WATER = 26, RISES = 15;
    private double[] water;
    private int waterAt = -10_000;

    /** Whether there is water by its post for swimmers to lie in, and no fight to go to. */
    private boolean lies(int now, boolean leaving) {
        if (!g.has(Troop.Trait.SWIMS) || leaving || near == null || !army.commander.plan().waits()) return false; // an army on the march takes them along
        if (now - waterAt > 200) {
            waterAt = now;
            water = null;
            double least = WATER, tx = x(near) - g.postX, tz = z(near) - g.postZ, t = Math.max(1, Math.hypot(tx, tz));
            for (int dz = -24; dz <= 24; dz += 4) for (int dx = -24; dx <= 24; dx += 4) {
                double x = g.postX + dx, z = g.postZ + dz;
                if (!battle.ground.wet(x, z) || !battle.ground.wet(x + 2, z + 2) || !battle.ground.wet(x - 2, z - 2)) continue;
                double far = Math.hypot(dx, dz) - (battle.ground.deep(x, z) ? 5 : 0) - 0.3 * (dx * tx + dz * tz) / t; // sooner deep water, and on their way here
                if (Math.hypot(x(near) - x, z(near) - z) < RISES || far >= least) continue;
                least = far;
                water = new double[]{x, z};
            }
        }
        if (water == null || now - g.lastStruck <= 100) return false;
        boolean comes = Math.hypot(x(near) - water[0], z(near) - water[1]) <= RISES;
        return comes ? near.foe == g : !army.commander.met; // they let whoever comes for them wade in, and rise for a fight that is elsewhere
    }

    /** How much of a group of shooters it still is: all of one while half have something left to shoot. */
    private double shoots() {
        int have = 0;
        for (Fighter f : g.standing) if (f.range() > 0) have++;
        return line(have / (double) g.count(), 0, 0.1, 0.5, 1);
    }

    /** What the shooters' line is worth to them: less once it leaves them, and less when it is being hit. */
    private double trust(int now) {
        Group m = army.commander.middle();
        if (m == null || !m.foot()) return 0.5;
        return (m.job == Job.CHARGE || m.job == Job.RUN || m.job == Job.PULL_BACK ? 0.5 : 1) * (now - m.lastHit < 60 ? 0.8 : 1);
    }

    /** How squarely the line stands between them and the enemy. */
    private double squarely() {
        if (near == null) return 1.1;
        Commander c = army.commander;
        double dx = x(near) - c.frontX, dz = z(near) - c.frontZ, d = Math.max(1, Math.hypot(dx, dz));
        return line((dx * c.faceX + dz * c.faceZ) / d, -1, 0.5, 1, 1.1);
    }

    /** Whether its own line is near enough to come in behind it. */
    private boolean backed() {
        Group m = army.commander.middle();
        return met || prey == null || m == null || m == g || !m.foot() || away(m, prey) < BACKED;
    }

    /** What going for its foe is worth. One that was sent in goes by the moment alone; one that wasn't asks whether it is strong enough there too. */
    private double charge(boolean sent) {
        double d = Math.max(0, away(g, prey) - 3), time = d / top(g);
        boolean fast = g.fast();
        double w = sent ? fast ? time < 4 ? line(time, 0, 0.8, 4, 1.2) : line(time, 4, 1.2, 10, 0.8) : line(time, 4, 1, 10, 0.8)
                : fast ? time < 4 ? line(time, 0, 0.1, 4, 1.4) : line(time, 4, 1.4, 10, 0.1) : line(time, 4, 1, 10, 0.1);
        if (time < 4) {
            double slope = (battle.ground.height(g.x, g.z) - battle.ground.height(x(prey), z(prey))) / Math.max(1, d);
            w *= line(slope, -0.58, 0.9, 0.58, 1.1);
            if (time > 1.5) w *= 1.2;
            if (facing(prey) != g) w *= 1.2;
        }
        w *= (fast ? 1.5 : 1) * (prey.fast() && !fast ? 0.5 : 1);
        return sent ? w : w * localStrength() * (fast && !backed() ? 0.3 : 1);
    }

    /** What a group is worth hand to hand. */
    private static double bite(Group o, int count) {
        return count * o.worth() * (o.shooters() ? 0.5 : 1);
    }

    /** Its side's strength against its foe there, beside how the whole battle goes: who is losing is less choosy. */
    private double localStrength() {
        double us = 1 + bite(g, g.count()), them = 1 + bite(prey, army.sight.of(prey).count()), reach = 4;
        for (Group o : army.groups) if (o != g && o.fights() && o.foe == prey && away(o, prey) / top(o) < reach) us += bite(o, o.count());
        for (Group e : army.enemy.groups) if (e != prey && e.fights() && army.sight.knows(e, battle.now()) && away(g, e) / top(e) < reach) {
            boolean held = false;
            for (Group o : army.groups) held |= o != g && o.fights() && o.foe == e && away(o, e) < 12;
            if (!held) them += bite(e, army.sight.of(e).count());
        }
        double r = us / them / Math.max(0.2, Math.min(3, army.commander.balance));
        return Math.max(0.1, Math.min(1.25, r > 1 ? 1 + (r - 1) / 3 : r));
    }

    /** Back from a foe that has this one nearest and is too strong for it, if it can be got away from. */
    private double pullBack() {
        if (near == null || facing(near) != g || top(near) > top(g) + 2 || army.enemyMostlyBroken()) return 0;
        double us = 1 + bite(g, g.count()), them = 1 + bite(near, army.sight.of(near).count());
        for (Group o : army.groups) if (o != g && o.fights() && o.foe == near && away(o, near) / top(o) < 4) us += bite(o, o.count());
        for (Group e : army.enemy.groups) if (e != near && e.fights() && army.sight.knows(e, battle.now()) && away(g, e) / top(e) < 4 && facing(e) == g) them += bite(e, army.sight.of(e).count());
        return Math.max(0.1, Math.min(1.21, them / us * army.commander.balance / 3)) * line(gap / top(near), 4, 1, 10, 0.1);
    }

    /** Whom to fall on because they press a friend near by, when nobody else is coming for these: no group is left to fight alone while its neighbours look on. */
    private Group pressing(int now, double far) {
        Group best = null;
        double most = 0;
        for (Group o : army.groups) {
            if (o == g || !o.fights() || o.fast() || !o.engaged(now) || o.off(g) > far) continue;
            for (Group e : army.enemy.groups) if (e.fights() && away(o, e) < 12 && army.sight.knows(e, now)) {
                if (near != e && gap < 12 && near.fights()) continue;
                double w = 1.2 + 0.5 * (1 - o.nerve() / 100) - away(g, e) / 60 + (e == g.foe ? 0.2 : 0);
                if (w > most) {
                    most = w;
                    best = e;
                }
            }
        }
        return best;
    }

    // ---- what the job comes to ---------------------------------------------------------------------------------

    private Order order(int now) {
        Commander c = army.commander;
        if (braces && g.job == Job.CHARGE && !g.engaged(now)) return new Order(Order.Kind.HOLD, 0, 0, x(nearFast) - g.x, z(nearFast) - g.z, 0, standing(), null, null, true);
        return switch (g.job) {
            case HOLD -> Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, standing());
            case WALK_UP -> prey != null && gap < 13 && line ? Order.of(Order.Kind.ADVANCE, standing(), prey) : Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, walking());
            case HELP -> {
                Group e = pressing(now, 34);
                yield Order.of(Order.Kind.ADVANCE, standing(), e == null ? prey : e);
            }
            // A line that goes in keeps its shape: out of it each fights alone, and good troops lose what they are good for. Shock troops leave it for the last few steps.
            case CHARGE -> g.foot() && army.commander.plan() != Plan.ALL_FORWARD && (!g.has(Troop.Trait.SHOCK) || gap > 6 && !line) ? Order.of(Order.Kind.ADVANCE, standing(), prey) : Order.of(Order.Kind.CHARGE, g.fast() || g.has(Troop.Trait.SHOCK) ? Shape.WEDGE : Shape.LINE, prey);
            case SCREEN -> {
                // Out before the line, as far as their reach asks, and never past what the line can cover.
                double ahead = near == null ? 9 : Math.max(6, Math.min(16, gap - g.range() * 0.8 + (g.x - c.frontX) * c.faceX + (g.z - c.frontZ) * c.faceZ));
                double back = (g.postX - c.frontX) * c.faceX + (g.postZ - c.frontZ) * c.faceZ;
                yield Order.goTo(g.postX + c.faceX * (ahead - back), g.postZ + c.faceZ * (ahead - back), c.faceX, c.faceZ, Shape.LOOSE);
            }
            case SHOOT_BEHIND -> met && near != null && gap > g.range() * 0.75 // the fight has moved off: after it, no nearer than they have to be
                    ? Order.goTo(x(near) + (g.postX - x(near)) / Math.max(1, near.off(g.postX, g.postZ)) * g.range() * 0.7, z(near) + (g.postZ - z(near)) / Math.max(1, near.off(g.postX, g.postZ)) * g.range() * 0.7, x(near) - g.x, z(near) - g.z, Shape.LINE)
                    : gap < 13 && !line // beside the line while they can see past it, behind it when someone comes for them
                    ? Order.goTo(g.postX - c.faceX * 8, g.postZ - c.faceZ * 8, g.postFaceX, g.postFaceZ, Shape.LINE) : Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, Shape.LINE);
            case SKIRMISH -> {
                if (near == null) yield Order.goTo(c.frontX + c.faceX * 24, c.frontZ + c.faceZ * 24, c.faceX, c.faceZ, Shape.LOOSE);
                double keep = g.range() * 0.82, dx = g.x - x(near), dz = g.z - z(near), d = Math.max(1, Math.hypot(dx, dz));
                // Backward means toward the line, not into a corner.
                double bx = dx / d * 0.6 + (c.frontX - x(near)) / Math.max(1, Math.hypot(c.frontX - x(near), c.frontZ - z(near))) * 0.4, bz = dz / d * 0.6 + (c.frontZ - z(near)) / Math.max(1, Math.hypot(c.frontX - x(near), c.frontZ - z(near))) * 0.4, b = Math.max(0.1, Math.hypot(bx, bz));
                yield Order.goTo(x(near) + bx / b * (keep + 3), z(near) + bz / b * (keep + 3), -bx / b, -bz / b, Shape.LOOSE);
            }
            case HARRY -> {
                if (prey == null) yield Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, Shape.LOOSE);
                double w = Math.atan2(g.z - z(prey), g.x - x(prey)) + (g.side >= 0 ? 0.55 : -0.55), r = 13 + (gap < 7 ? 6 : 0);
                double x = x(prey) + Math.cos(w) * r, z = z(prey) + Math.sin(w) * r, most = battle.size.half() - 6;
                if (Math.max(Math.abs(x), Math.abs(z)) > most || battle.ground.deep(x, z)) g.side = g.side >= 0 ? -1 : 1;
                yield Order.goTo(Math.max(-most, Math.min(most, x)), Math.max(-most, Math.min(most, z)), x(prey) - x, z(prey) - z, Shape.LOOSE);
            }
            case GUARD_SIDE -> {
                Group e = guards();
                yield e == null ? Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, Shape.LINE) : Order.of(Order.Kind.CHARGE, Shape.WEDGE, e);
            }
            case GO_ROUND -> Order.of(g.side >= 0 ? Order.Kind.GO_ROUND_LEFT : Order.Kind.GO_ROUND_RIGHT, Shape.WEDGE, roundFor());
            case FLY_OVER, DIG_UNDER -> Order.of(g.side >= 0 ? Order.Kind.GO_ROUND_LEFT : Order.Kind.GO_ROUND_RIGHT, Shape.LINE, roundFor());
            case LIE_IN_WATER -> Order.goTo(water[0], water[1], near == null ? c.faceX : x(near) - water[0], near == null ? c.faceZ : z(near) - water[1], Shape.LINE);
            case VANGUARD -> { // all of them in one body before the line
                double all = 0, before = 0;
                for (Group o : army.groups) if (o.riders() && o.fights()) {
                    double w = Shape.LINE.width(o.count(), o.body) + 3;
                    if (o == g) before = all + w / 2;
                    all += w;
                }
                double left = all / 2 - before;
                yield Order.goTo(c.frontX + c.faceX * 20 + c.faceZ * left, c.frontZ + c.faceZ * 20 - c.faceX * left, c.faceX, c.faceZ, Shape.LINE);
            }
            case RESERVE -> Order.of(Order.Kind.RESERVE, Shape.LINE, null);
            case PULL_BACK -> Order.of(Order.Kind.FALL_BACK, Shape.LINE, near);
            case REGROUP -> Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, Shape.LINE);
            case CHASE -> Order.of(Order.Kind.CHARGE, Shape.LINE, broken);
            case RUN -> Order.of(Order.Kind.RETREAT, null, null);
        };
    }

    /** Whom riders who guard a side ride at: whoever comes nearest, once it is close to their post, until that takes them too far from it. */
    private Group guards() {
        if (!g.riders()) return null;
        double off = g.off(g.postX, g.postZ);
        out = near != null && off <= (out ? GUARD_LEAVES : GUARD_POST) && Math.hypot(x(near) - g.postX, z(near) - g.postZ) < (out ? GUARD_LEAVES : GUARD_COMES);
        return out ? near : null;
    }

    /** Whose back it goes for: their shooters if they have any that stand, or the line that is held. It keeps its mind on the way. */
    private Group roundFor() {
        Group now = g.order.target();
        if (g.round > 0 && now != null && now.fights()) return now;
        if (now != null && now.fights() && (g.order.kind() == Order.Kind.GO_ROUND_LEFT || g.order.kind() == Order.Kind.GO_ROUND_RIGHT)) return now;
        Group best = prey;
        if (g.pass != null && !g.pass.over) return best; // diggers come up behind whoever stands before them
        double most = -1e9;
        for (Group e : army.enemy.groups) if (e.fights() && !e.fast() && army.sight.knows(e, battle.now())) {
            double w = (e.shooters() ? 1.2 : 0.6) - 0.6 * others(e) + e.strength() * 0.01;
            if (w > most) {
                most = w;
                best = e;
            }
        }
        return best;
    }

    /** The shape to be attacked in. */
    private Shape standing() {
        if (army.commander.plan() == Plan.RING && g.count() >= Shape.RING_LEAST) return Shape.RING;
        boolean firm = g.has(Troop.Trait.SHIELDED) || g.has(Troop.Trait.BRACED);
        if (g.has(Troop.Trait.SHIELDED) && (shotAt || gap < 22)) return Shape.TIGHT;
        if (firm && fastGap < 30) return Shape.TIGHT;
        return shotAt && gap > 24 ? Shape.LOOSE : Shape.LINE;
    }

    private Shape walking() {
        return shotAt && gap > 16 ? g.has(Troop.Trait.SHIELDED) && g.tier() >= Blows.MOVE ? Shape.TIGHT : Shape.LOOSE : Shape.LINE;
    }
}
