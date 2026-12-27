package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;

import java.util.SplittableRandom;

/**
 * Hand to hand: each blow is wound up before it lands, so that whoever it is meant for may see it coming and guard. A blow that is
 * turned aside leaves the striker open, and that is when a good soldier hits back. In a held line they wait for such an opening; in a
 * charge they don't. Better tiers see blows and openings sooner.
 */
final class Melee {
    /** Ticks a blow is wound up for, when hitting back after a guard, and when running in with a charge. */
    static final int WIND = 12, BACK = 7, CHARGE = 8;
    /** Ticks before one who struck can wind up again, and how long one is open whose blow was turned aside or met nobody. */
    private static final int REST = 34, OPEN = 16;
    /** How long a guard is held after the blow it was raised for was due. */
    private static final int LINGER = 3;
    /** The chance to see a blow coming, what each tier and a steady stance add. */
    private static final double SEES = 0.70, TIER = 0.04, HELD = 0.15, WALKING = 0.08;
    /** Nobody sees every blow. */
    private static final double MOST = 0.90;
    /** Ticks from one blow to the next, waiting included, as they come out. */
    static final int EVEN = 50;

    private final Battle battle;
    private final SplittableRandom luck;

    Melee(Battle battle, SplittableRandom luck) {
        this.battle = battle;
        this.luck = luck;
    }

    /** After it has made up its mind: whether it winds up, waits, or lands its blow this tick. */
    void tick(Fighter f, int now) {
        f.lands = false;
        if (now < f.downUntil) {
            f.landsAt = -1;
            f.guardUntil = 0;
            return;
        }
        Fighter e = f.foe;
        if (f.landsAt >= 0) {
            if (e == null || !e.up() || f.shoots) { // nobody there any more
                f.landsAt = -1;
                f.readyAt = Math.max(f.readyAt, now + 4);
            } else if (now >= f.landsAt) {
                f.landsAt = -1;
                f.readyAt = now + REST + luck.nextInt(8);
                f.lands = f.reaches(e);
                if (!f.lands) f.openUntil = now + OPEN / 2; // it stepped out of the way
            }
            return;
        }
        if (e == null || f.shoots || now < f.readyAt || now < f.openUntil || now < f.guardUntil) return;
        if (f.army.timed) {
            if (!f.reaches(e)) return;
            f.lands = true;
            f.readyAt = now + f.army.timer + luck.nextInt(8);
            return;
        }
        boolean runs = f.run >= 2;
        int wind = now < f.answerUntil ? BACK : runs ? CHARGE : WIND;
        // Whoever runs in winds up on the way, and strikes as it arrives.
        if (f.off(e) > SoldierMind.gap(f, e) + 0.1 + (runs ? f.pace * f.speed * wind : 0)) {
            f.waits = 0;
            return;
        }
        if (now >= f.answerUntil && !runs && !opening(f, e, now, wind) && f.waits++ < patience(f)) return;
        f.waits = 0;
        f.answerUntil = 0;
        f.landsAt = now + wind;
        f.windFrom = now;
        warn(f, e, now);
    }

    /** Ticks it waits for a foe to open up before it tries its luck. */
    private int patience(Fighter f) {
        if (f.group == null) return 4;
        return switch (f.group.stance) {
            case CHARGE, RUN -> 0;
            case WALK -> 14;
            case HOLD -> 24;
        };
    }

    /** Whether a foe can't well guard now, and this one has noticed. */
    private static boolean opening(Fighter f, Fighter e, int now, int wind) {
        if (now < e.downUntil || !Blows.front(e, f.x, f.z)) return true;
        int slow = 9 - 2 * Math.min(4, f.tier); // ticks to notice
        return now < e.openUntil && now >= e.openUntil - OPEN + slow || e.landsAt > now + wind - 4 && e.foe != f;
    }

    /** The one a blow is meant for may see it, and then guards in time, or doesn't. */
    private void warn(Fighter by, Fighter to, int now) {
        if (to.played || to.army.timed || now < to.downUntil || !Blows.front(to, by.x, by.z)) return;
        double sees = Math.min(MOST, SEES + TIER * to.tier + (to.group == null ? 0 : switch (to.group.stance) {
            case HOLD -> HELD;
            case WALK -> WALKING;
            default -> 0;
        }));
        if (now < to.openUntil) sees *= 0.35;
        if (now < to.guardUntil && to.guardFor != by) sees *= 0.5; // busy with another
        if (to.landsAt >= 0) { // in the middle of its own: it goes through with one that lands first, and only the better let go of one that won't
            if (to.landsAt <= by.landsAt || luck.nextDouble() > 0.15 * to.tier) return;
        }
        if (luck.nextDouble() >= sees) return;
        to.landsAt = -1;
        to.guardFrom = now + Math.max(1, 9 - 2 * to.tier);
        to.guardUntil = by.landsAt + LINGER;
        to.guardFor = by;
    }

    /** Its blow was turned aside, or met nobody: it is off its balance for a moment. */
    void open(Fighter f, int now) {
        f.openUntil = now + OPEN;
    }

    /** What comes of a blow that lands now. */
    Battle.Blow land(Fighter by, Fighter to, int now) {
        double run = by.run;
        boolean front = Blows.front(to, by.x, by.z), charge = by.has(Troop.Trait.FAST) && run >= Blows.RUN_LEAST;
        by.run = 0;
        if (charge && Blows.stops(to, by)) return new Battle.Blow(Battle.Met.STOPPED, 1.5, false);
        if (front && now >= to.downUntil && !to.played && guarded(by, to, now)) {
            if (!by.army.timed) open(by, now);
            to.guardUntil = 0; // one guard, one blow: two at once get through
            if (!to.army.timed) {
                to.readyAt = Math.min(to.readyAt, now + 2);
                to.answerUntil = now + OPEN;
            }
            return new Battle.Blow(Battle.Met.GUARDED, 0, false);
        }
        return new Battle.Blow(Battle.Met.HIT, Blows.blow(by, to, run) * (0.8 + 0.4 * luck.nextDouble()), charge && Blows.knocks(by, run));
    }

    private boolean guarded(Fighter by, Fighter to, int now) {
        if (!to.army.timed && !by.army.timed) return to.guards(now);
        Group.Stance s = to.group == null ? Group.Stance.CHARGE : to.group.stance;
        return luck.nextDouble() < 0.25 + 0.05 * to.tier + (s == Group.Stance.HOLD ? 0.15 : s == Group.Stance.WALK ? 0.1 : 0);
    }
}
