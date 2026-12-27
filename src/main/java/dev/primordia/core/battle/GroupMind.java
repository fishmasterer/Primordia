package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

/**
 * What a group does by itself: every second it scores the {@link Job}s its army's plan has for it by what is round it, does the best, and
 * turns that into an {@link Order}, the same as a player would give. A group with a captain also takes openings its plan didn't foresee.
 */
final class GroupMind {
    /** What the job it is at counts for beside a new one, and ticks it stays at one unless there is danger. */
    private static final double KEEP = 0.15;
    private static final int SETTLE = 60;

    private final Battle battle;
    private final Group g;
    private final Army army;
    // What it sees, worked out once a second.
    private Group near, nearFast, prey, broken;
    private double gap, fastGap, odds;
    private boolean shotAt, led, line, met;

    GroupMind(Battle battle, Group g) {
        this.battle = battle;
        this.g = g;
        this.army = g.army;
    }

    void tick(int now) {
        if (g.standing.isEmpty() || now % 20 != g.id % 20) return;
        if (g.broken) {
            g.job = Job.RUN;
            give(Order.of(Order.Kind.RETREAT, null, null), now);
            return;
        }
        look(now);
        if (g.told != null) {
            give(g.told, now);
            return;
        }
        Job best = g.job;
        double most = -1;
        for (Job j : Job.values()) {
            double s = score(j, now);
            if (s <= 0) continue;
            if (j == g.job) s += KEEP;
            if (s > most) {
                most = s;
                best = j;
            }
        }
        boolean danger = best == Job.PULL_BACK || best == Job.REGROUP || best == Job.CHARGE || best == Job.HELP || best == Job.SHOOT_BEHIND;
        if (best != g.job && (now - g.jobSince >= SETTLE || danger || g.job == Job.HOLD)) {
            g.job = best;
            g.jobSince = now;
            g.round = 0;
        }
        give(order(now), now);
    }

    private void give(Order o, int now) {
        if (!o.like(g.order)) g.orderSince = now;
        g.order = o;
        if (o.shape() != null) g.shape = o.shape() == Shape.RING && g.count() < Shape.RING_LEAST ? Shape.TIGHT : o.shape();
    }

    private void look(int now) {
        near = nearFast = prey = broken = null;
        gap = fastGap = 1e9;
        led = g.led();
        line = army.line(g);
        met = army.commander.met;
        shotAt = now - g.lastStruck < 200 && battle.shotAt(g);
        double best = -1e9, runs = 60, them = 0, us = 0;
        for (Group e : army.enemy.groups) {
            if (!army.sight.knows(e, now)) continue;
            Sight.Seen s = army.sight.of(e);
            double d = Math.max(0, Math.hypot(s.x() - g.x, s.z() - g.z) - 3);
            if (e.broken) {
                if (d < runs) {
                    runs = d;
                    broken = e;
                }
                continue;
            }
            if (d < (g.fast() ? 36 : 26)) them += s.strength;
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
        for (Group o : army.groups) if (o.fights() && o.off(g) < 26) us += o.strength();
        odds = them == 0 ? 9 : us / them;
        // In shape, whoever is in front is whom it fights.
        if (near != null && !g.fast() && gap < 12) prey = near;
        g.foe = prey;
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

    /** Whether some of its own side has the enemy's line busy. */
    private boolean busy(Group e) {
        return e.engaged(battle.now()) && battle.now() - e.lastBlow < 60;
    }

    private double score(Job j, int now) {
        Plan plan = army.commander.plan();
        boolean wears = plan == Plan.WEAR_THEM_DOWN && !army.commander.joined; // its second stage is as any attack's
        boolean waits = plan.waits(), reserve = army.commander.reserve == g, leaving = plan == Plan.LEAVE_TOGETHER, shoots = g.range() > 0;
        boolean spent = g.shooters() && !shoots; // out of shots: they fight as anyone
        return switch (j) {
            case HOLD -> line && (waits || leaving || wears) ? 1 : !g.fast() && !shoots && !reserve && (waits || leaving || wears) ? 0.9 : 0;
            case WALK_UP -> waits || leaving || g.fast() || shoots || reserve || wears ? 0 : plan == Plan.ALL_FORWARD && gap < 45 ? 0.6 : 0.95;
            case HELP -> !line || plan == Plan.ALL_FORWARD || plan == Plan.RING || leaving || pressing(now, waits ? 24 : 34) == null ? 0 : 1.2;
            case CHARGE -> charge(waits, leaving, plan, reserve, shoots, now);
            case SCREEN -> !shoots || g.fast() || plan == Plan.WEAR_THEM_DOWN ? 0 : gap < (g.type == Troop.Group.SKIRMISHERS ? 13 : 17) || met || plan == Plan.RING || leaving ? 0 : near == null || gap > 60 ? 0.6 : 0.95;
            case SHOOT_BEHIND -> !shoots || g.fast() ? 0 : plan == Plan.WEAR_THEM_DOWN ? gap < 13 ? 1.2 : 0 : gap < 15 && !met ? 1.3 : 0.8;
            case SKIRMISH -> shoots && !g.fast() && plan == Plan.WEAR_THEM_DOWN ? 1 : 0;
            case HARRY -> shoots && g.fast() && prey != null && (met || gap > 9 && prey.off(army.commander.frontX, army.commander.frontZ) < 45) ? leaving ? 0.8 : 1 : 0;
            case GUARD_SIDE -> !g.fast() ? 0 : plan == Plan.TAKE_THE_HILL || waits || leaving ? 0.9 : 0.7;
            case GO_ROUND -> !g.fast() || shoots || prey == null || leaving ? 0 : g.job == Job.GO_ROUND && g.round < 3 ? 1.05
                    : army.commander.joined && hammer() && plan != Plan.ALL_FORWARD && plan != Plan.RING && plan != Plan.HOLD_THE_CROSSING ? 1 : 0;
            case VANGUARD -> plan == Plan.TAKE_THE_HILL && g.fast() && !g.engaged(now) && lineOff() > 22 && army.commander.gap > 60 && !(near != null && gap < 25 && odds < 0.9) ? 1.1 : 0;
            case RESERVE -> reserve || spent && !line && gap > 14 ? 0.85 : 0;
            case PULL_BACK -> pullBack(shoots, now);
            case REGROUP -> now - g.lastStruck > 80 && gap > 20 && (g.nerve < 40 || g.job == Job.REGROUP && g.nerve < 62) ? 1.45 : 0;
            case CHASE -> broken == null || gap < 24 || line && !army.enemyMostlyBroken() ? 0 : g.fast() ? 1.25 : shoots ? 0 : army.enemyMostlyBroken() ? 1 : 0.4;
            case RUN -> leaving && army.commander.nearHome ? 9 : 0;
        };
    }

    /** How far the line is from the ground it is going to. */
    private double lineOff() {
        Group m = army.commander.middle();
        return m == null ? 0 : m.off(army.commander.frontX, army.commander.frontZ);
    }

    /** Its side's strength beside theirs round an enemy group, were it there too: riders who go into the thick of them alone don't come back. */
    private double oddsAt(Group e, double reach) {
        double us = g.strength(), them = 0;
        for (Group o : army.groups) if (o != g && o.fights() && !o.shooters() && away(o, e) < reach + 8) us += o.strength();
        for (Group o : army.enemy.groups) if (o.fights() && army.sight.knows(o, battle.now()) && away(o, e) < reach) them += o.strength() * (o.shooters() ? 0.6 : 1);
        return us / Math.max(0.1, them);
    }

    /** Whether it is one of those that go round: no more than a third of the army, or the anvil is too thin to hold. */
    private boolean hammer() {
        double all = army.strength(), gone = g.strength();
        for (Group o : army.groups) if (o != g && o.fights() && o.job == Job.GO_ROUND) gone += o.strength();
        return gone <= all * 0.34;
    }

    /** How far the middle of its own line is from an enemy. */
    private double lineTo(Group e) {
        Group m = army.commander.middle();
        return m == null || m == g ? 0 : away(m, e);
    }

    private double charge(boolean waits, boolean leaving, Plan plan, boolean reserve, boolean shoots, int now) {
        if (prey == null) return 0;
        double d = away(g, prey);
        boolean open = behind(prey) || busy(prey) || prey.shooters() && prey.type != Troop.Group.RUNNING_SHOTS;
        if (shoots) // cornered, or no use where they are: they have teeth too
            return gap < 5 && !friendsBehind() || met && gap < 24 && now - Math.max(g.lastLoosed, battle.metAt()) > 100 && !(prey.fast() && g.fast()) ? 1.4 : 0;
        if (g.fast()) {
            if (g.job == Job.CHARGE && g.foe != null && g.foe.fights() && (g.engaged(now) || now < g.clearUntil + 40)) return odds > 0.5 ? 1.2 : 0;
            // First, but not alone: when the line is near enough to come in behind them.
            if (plan == Plan.RIDERS_FIRST && lineTo(prey) < 48 || plan == Plan.ALL_FORWARD && (met || lineTo(prey) < 45)) return 1.1;
            // Riders of theirs that come for the side it guards, or an opening within a gallop.
            if (nearFast != null && fastGap < 42 && nearFast.type != Troop.Group.RUNNING_SHOTS && Math.hypot(x(nearFast) - g.postX, z(nearFast) - g.postZ) < 48 && oddsAt(nearFast, 24) > 0.9) {
                prey = g.foe = nearFast;
                return g.job == Job.GO_ROUND && fastGap > 20 ? 0 : 1.15;
            }
            // The line is in it: whoever holds it is held too, and their side is open.
            Group held = met && !leaving && g.job != Job.GO_ROUND ? pressing(now, 70) : null;
            if (held != null && oddsAt(held, 24) > 0.6) {
                prey = g.foe = held;
                return 1.12;
            }
            return led && open && d < 38 && oddsAt(prey, 24) > 0.8 && !leaving && g.job != Job.GO_ROUND ? 1.05 : 0;
        }
        if (plan == Plan.ALL_FORWARD) return d < 45 ? 1.1 : 0.9;
        if (plan == Plan.RING || leaving) return 0;
        Group at = pressing(now, reserve ? 60 : 36);
        if (at != null && !line) {
            prey = g.foe = at;
            return 1.2;
        }
        if (reserve) return met && now - battle.metAt() > 500 || gap < 10 ? 1.2 : 0;
        if (g.has(Troop.Trait.SHOCK) && !line) return d < 20 && (met || gap < 9 || open) && (!waits || met && d < 14) ? 1.15 : 0;
        // The line leaves its shape only to finish what is as good as won.
        return met && gap < 12 && (odds > (waits ? 4 : 2.2) || g.has(Troop.Trait.SHOCK) && !waits) ? 1.3 : 0;
    }

    /** Whom to fall on because they press a friend near by, when nobody else is coming for these: no group is left to fight alone while its neighbours look on. */
    private Group pressing(int now, double far) {
        Group best = null;
        double most = 0;
        for (Group o : army.groups) {
            if (o == g || !o.fights() || o.fast() || !o.engaged(now) || o.off(g) > far) continue;
            for (Group e : army.enemy.groups) if (e.fights() && away(o, e) < 12 && army.sight.knows(e, now)) {
                if (near != e && gap < 12 && near.fights()) continue;
                double w = 1.2 + 0.5 * (1 - o.nerve / 100) - away(g, e) / 60 + (e == g.foe ? 0.2 : 0);
                if (w > most) {
                    most = w;
                    best = e;
                }
            }
        }
        return best;
    }

    private double pullBack(boolean shoots, int now) {
        if (g.job == Job.PULL_BACK && now - g.jobSince < 100) return 1.35;
        if (now - g.jobSince < 100 || !led || g.army.enemyMostlyBroken()) return 0;
        if (g.fast()) return g.engaged(now) && odds < 0.7 && friendsBehind() ? 1.3 : 0;
        if (shoots) return 0;
        return g.engaged(now) && odds < 0.4 && g.nerve > 25 && friendsBehind() && army.commander.plan() != Plan.ALL_FORWARD ? 1.25 : 0;
    }

    private boolean friendsBehind() {
        for (Group o : army.groups) if (o != g && o.fights() && !o.shooters() && o.off(g) < 45 && (near == null || away(o, near) > gap - 6)) return true;
        return false;
    }

    // ---- what the job comes to ---------------------------------------------------------------------------------

    private Order order(int now) {
        Commander c = army.commander;
        return switch (g.job) {
            case HOLD -> Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, standing());
            case WALK_UP -> prey != null && gap < 13 && line ? Order.of(Order.Kind.ADVANCE, standing(), prey) : Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, walking());
            case HELP -> {
                Group e = pressing(now, 34);
                yield Order.of(Order.Kind.ADVANCE, standing(), e == null ? prey : e);
            }
            case CHARGE -> Order.of(Order.Kind.CHARGE, g.fast() || g.has(Troop.Trait.SHOCK) ? Shape.WEDGE : Shape.LINE, prey);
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
            case GUARD_SIDE -> Order.goTo(g.postX, g.postZ, g.postFaceX, g.postFaceZ, Shape.LINE);
            case GO_ROUND -> Order.of(g.side >= 0 ? Order.Kind.GO_ROUND_LEFT : Order.Kind.GO_ROUND_RIGHT, Shape.WEDGE, roundFor());
            case VANGUARD -> Order.goTo(c.frontX, c.frontZ, c.faceX, c.faceZ, Shape.LINE);
            case RESERVE -> Order.of(Order.Kind.RESERVE, Shape.LINE, null);
            case PULL_BACK -> Order.of(Order.Kind.FALL_BACK, Shape.LINE, near);
            case REGROUP -> Order.goTo(c.frontX - c.faceX * 22, c.frontZ - c.faceZ * 22, c.faceX, c.faceZ, Shape.LINE);
            case CHASE -> Order.of(Order.Kind.CHARGE, Shape.LINE, broken);
            case RUN -> Order.of(Order.Kind.RETREAT, null, null);
        };
    }

    /** Whose back it goes for: their shooters if they have any that stand, or the line that is held. It keeps its mind on the way. */
    private Group roundFor() {
        Group now = g.order.target();
        if (g.round > 0 && now != null && now.fights()) return now;
        if (now != null && now.fights() && (g.order.kind() == Order.Kind.GO_ROUND_LEFT || g.order.kind() == Order.Kind.GO_ROUND_RIGHT)) return now;
        Group best = prey;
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
