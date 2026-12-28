package dev.primordia.core.battle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * How those in a {@link Bout} move: whom each goes for, whose turn it is to strike, and where their feet go. Whoever may strike steps in
 * with the blow, and out of reach again after it; the rest wait around the foe, a little way off, for one of those to make room.
 */
final class Footwork {
    /** Blocks outside both their reaches at which one gets its breath back, and at which one waits its turn. */
    private static final double BREATHER = 0.8, WAITS = 1.9;
    /** Paces beside a walk: at a run, with a blow, closing in, and round a foe. Sideways and backwards nobody is as quick as forwards. */
    private static final double RUNS = 1.5, LUNGES = 1.7, CLOSES = 1.05, ROUND = 0.65, SIDEWAYS = 0.8, BACKWARDS = 0.7;
    /** Blocks still to go from which one runs. */
    private static final double FAR = 3.5;
    /** The most ticks one gives ground before it must strike again. */
    private static final int GIVES = 40;
    /** Blows one makes before it lets the next one in, and the most ticks it takes over them. */
    private static final int BLOWS = 2, TURN = 160;
    /** Ticks without coming any nearer after which one leaves a foe it can't get at to others, and for how long. */
    private static final int STUCK = 80, SHUNS = 100;
    /** The tier from which one steps out of reach after its blow; the greener ones stand and pant. */
    private static final int STEPS_OUT = 2;
    /** The cosine of the least angle between two who go at one foe. */
    private static final double SPREAD = 0.35;

    /** Blocks further than its foe one must strike to make a point of keeping them at that. */
    private static final double LONGER = 0.35;

    private final Bout bout;
    private final SplittableRandom luck;

    Footwork(Bout bout, SplittableRandom luck) {
        this.bout = bout;
        this.luck = luck;
    }

    // ---- whose turn it is -----------------------------------------------------------------------------------------

    /** Two at once strike at a foe, and make room for the next when they have had their blows. */
    void turns(int now) {
        if (now % 5 != 1) return;
        for (Fighter foe : bout.fighters()) {
            List<Fighter> at = new ArrayList<>();
            for (Fighter f : bout.fighters()) if (f.up() && !f.played && f.foe == foe) at.add(f);
            if (at.size() <= Bout.AT_ONCE) {
                for (Fighter f : at) if (f.waiting || f.turnFrom == 0) turn(f, now);
                continue;
            }
            int had = 0;
            for (Fighter f : at) if (!f.waiting) {
                if (f.landsAt < 0 && (f.turnFrom == 0 || f.turnBlows >= BLOWS || now - f.turnFrom > TURN) || had >= Bout.AT_ONCE) {
                    f.waiting = true;
                    f.turnFrom = now;
                } else had++;
            }
            // Whoever has waited longest is next, and of those the nearest.
            at.removeIf(f -> !f.waiting);
            at.sort(Comparator.<Fighter>comparingInt(f -> f.turnFrom / 20).thenComparingDouble(f -> f.off(foe)));
            for (int i = 0; i < at.size() && had < Bout.AT_ONCE; i++, had++) turn(at.get(i), now);
        }
    }

    private static void turn(Fighter f, int now) {
        f.waiting = false;
        f.turnFrom = now;
        f.turnBlows = 0;
        f.gaveGround = 0;
    }

    // ---- where to -------------------------------------------------------------------------------------------------

    void tick(Fighter f, int now) {
        double moved = f.off(f.lastX, f.lastZ);
        f.stuck = f.pace > 0.3 && moved < f.speed * 0.15 ? f.stuck + 1 : 0;
        if (f.stuck > 12) { // the other way round, then
            f.hand = -f.hand;
            f.stuck = 0;
        }
        f.lastX = f.x;
        f.lastZ = f.z;
        f.pace = f.goX = f.goZ = 0;
        if (now < f.downUntil) return;
        if (f.landsAt < 0 && (f.foe == null || !f.foe.up() || (now + f.id * 3) % 10 == 0)) pick(f, now);
        Fighter e = f.foe;
        if (e == null) return;
        f.lookX = e.x - f.x;
        f.lookZ = e.z - f.z;
        if (f.pinned(now)) return;
        if (f.steps(now) && f.stepsFrom.up()) {
            f.lookX = f.stepsFrom.x - f.x;
            f.lookZ = f.stepsFrom.z - f.z;
            go(f, f.stepX, f.stepZ, RUNS);
            return;
        }
        double d = Math.max(1e-6, f.off(e)), inX = (e.x - f.x) / d, inZ = (e.z - f.z) / d, mine = SoldierMind.gap(f, e), out = Math.max(mine, SoldierMind.gap(e, f));
        if (f.landsAt >= 0) { // in with the blow
            f.gaveGround = 0;
            if (d > mine * 0.92) go(f, inX, inZ, LUNGES);
            return;
        }
        if (now >= f.circleUntil) { // now and then the other way round
            f.circleUntil = now + 40 + luck.nextInt(60);
            if (luck.nextInt(3) == 0) f.hand = -f.hand;
        }
        double[] room = room(f, e, inX, inZ);
        double theirs = SoldierMind.gap(e, f);
        if (f.waiting) {
            keeps(f, d, out + WAITS, inX, inZ, room);
            return;
        }
        if (f.guards(now) || f.fooled(now) || f.braces(now)) return;
        if (f.open(now)) return; // off its balance
        boolean breath = f.readyAt > now + 6;
        if (breath && f.tier >= STEPS_OUT && f.gaveGround < GIVES) {
            f.gaveGround++;
            keeps(f, d, out + BREATHER, inX, inZ, room);
            return;
        }
        if (!breath) nearer(f, e, d, now);
        if (mine > theirs + LONGER && d < mine - LONGER && now < f.readyAt && f.gaveGround < GIVES) { // back to where it can strike and they can't
            f.gaveGround++;
            go(f, -inX + room[0] * 0.4, -inZ + room[1] * 0.4, 1);
        } else if (d > mine * 0.97) {
            double left = d - mine, side = left < FAR ? 0.45 : 0.15;
            go(f, inX + room[0] * side, inZ + room[1] * side, left > FAR ? RUNS : CLOSES);
        } else go(f, room[0], room[1], ROUND * 0.6);
    }

    /** At about that distance, round the foe. */
    private void keeps(Fighter f, double d, double want, double inX, double inZ, double[] room) {
        double off = Math.max(-1, Math.min(1, (d - want) / 0.6));
        if (d > want + FAR) go(f, inX, inZ, RUNS);
        else go(f, room[0] * (1 - 0.5 * Math.abs(off)) + inX * off, room[1] * (1 - 0.5 * Math.abs(off)) + inZ * off, off < -0.3 ? 1 : ROUND + 0.4 * Math.abs(off));
    }

    /** Which way round its foe it goes: away from the others who are at them, or the way it likes. */
    private double[] room(Fighter f, Fighter e, double inX, double inZ) {
        double hand = f.hand;
        for (Fighter o : bout.fighters()) {
            if (o == f || !o.up() || o.foe != e) continue;
            double ox = e.x - o.x, oz = e.z - o.z, far = Math.hypot(ox, oz);
            if (far < 1e-6 || far > 7 || (ox * inX + oz * inZ) / far < SPREAD) continue;
            hand = (inX * oz - inZ * ox) >= 0 ? 1 : -1;
            break;
        }
        double x = inZ * hand, z = -inX * hand;
        // Not into the wall: along it the other way.
        if (Math.hypot(f.x + x * 1.5, f.z + z * 1.5) > bout.radius) {
            f.hand = (int) -hand;
            return new double[] {-x, -z};
        }
        return new double[] {x, z};
    }

    /** Gives up for a while on a foe it can't get any nearer to, if there is another. */
    private void nearer(Fighter f, Fighter e, double d, int now) {
        if (d < f.nearest - 0.3 || f.reaches(e)) {
            f.nearest = d;
            f.noNearer = 0;
        } else if (++f.noNearer > STUCK) {
            f.shuns = e;
            f.shunUntil = now + SHUNS;
            f.noNearer = 0;
            f.nearest = 1e9;
            pick(f, now);
        }
    }

    private void go(Fighter f, double x, double z, double pace) {
        double l = Math.hypot(x, z);
        if (l < 1e-6) return;
        x /= l;
        z /= l;
        double r = Math.hypot(f.x + x * 0.6, f.z + z * 0.6);
        if (r > bout.radius && f.x * x + f.z * z > 0) { // along the wall
            double at = Math.hypot(f.x, f.z), wx = f.x / at, wz = f.z / at, into = x * wx + z * wz;
            x -= wx * into;
            z -= wz * into;
        }
        double face = Math.hypot(f.faceX, f.faceZ), ahead = face < 1e-6 ? 1 : (x * f.faceX + z * f.faceZ) / face;
        f.goX = x;
        f.goZ = z;
        f.pace = pace * (ahead > 0.6 ? 1 : ahead > -0.5 ? SIDEWAYS : BACKWARDS);
    }

    // ---- whom to go for -------------------------------------------------------------------------------------------

    /** The nearest, rather one whom few are at yet and, for a good fighter, one who is hurt; and no change without a reason. */
    private void pick(Fighter f, int now) {
        Fighter best = null;
        double least = 1e9;
        for (Fighter o : bout.fighters()) {
            if (!o.up() || !Bout.foes(f, o)) continue;
            int others = o.foes - (o == f.foe ? 1 : 0);
            double c = f.off(o) + (others >= Bout.AT_ONCE ? 6 : others * 1.5) - (o == f.foe ? 2.5 : 0);
            if (f.tier >= 3) c -= 2 * (1 - o.health / o.whole);
            if (o == f.shuns && now < f.shunUntil) c += 40;
            if (c < least) {
                least = c;
                best = o;
            }
        }
        if (best == f.foe) return;
        f.foe = best;
        f.waiting = false;
        f.turnFrom = 0;
        f.nearest = 1e9;
        f.noNearer = 0;
    }
}
