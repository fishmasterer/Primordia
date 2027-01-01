package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static dev.primordia.core.battle.BlowKind.*;

/**
 * Hand to hand: each blow is of a {@link BlowKind} that its striker picks for the moment, and is wound up before it lands, so that whoever
 * it is meant for may see it coming and answer it: guard, step out of its way, brace, or strike first. A blow that comes to nothing
 * leaves the striker open, and that is when a good soldier hits back. In a held line they wait for such an opening; in a charge they
 * don't. Better tiers see blows and openings sooner, pick better, and know more of the answers.
 */
final class Melee {
    /** The least ticks any blow is wound up for, hitting back after a guard, and those of the plain one at the end of a run. */
    static final int BACK = 7, CHARGE = 8;
    /** How long one is open whose blow was turned aside. */
    private static final int OPEN = 16;
    /** How long a guard is held after the blow it was raised for was due. */
    private static final int LINGER = 3;
    /** How much harder a quick blow is to see. */
    private static final double HARD = 0.7;
    /** Ticks from one blow to the next, waiting included, as they come out. */
    static final int EVEN = 50;
    /** The chance that one picks its blow for the moment and not by whim: at tier 0, and more for each. */
    private static final double READS = 0.50, READS_TIER = 0.05;
    /** The tiers from which one steps back from a sweep, steps aside from a heavy blow and braces against a shove, and strikes first at a slow one. */
    static final int STEPS_BACK = 2, STEPS_ASIDE = 3, STRIKES_FIRST = 4;
    /** The chance that one who could strike first at a slow blow does. */
    private static final double FIRST = 0.75;
    /** Whom a sweep hits at most, and the cosine of half its arc. */
    static final int SWEPT = 3;
    private static final double ARC = 0.35;
    /** Blocks a shove throws one of the same size, how much bigger a striker knocks it down, and ticks it is off its balance. */
    static final double SHOVES = 1.5;
    private static final double TOPPLES = 1.35;
    private static final int SHAKEN = 14;
    /** Ticks a hold lasts. */
    private static final int HOLDS = 30;
    /** Ticks one is open for whose blow was broken off. */
    private static final int BROKEN = 8;
    /** So many tiers above its striker, a quick blow alone doesn't break off its slow one. */
    private static final int UNSHAKEN = 3;

    /** Blocks a player has to sprint for a charge, how much more their blow does on one who can't answer it, and ticks they can't strike after a guard. */
    static final double PLAYER_RUN = 8, OPENING = 1.5;
    static final int TURNED = 12;
    /** The least ticks a blow at a player is wound up for, up to tier III and above: they have to see its side, and answer it. */
    static final int SHOWN = 14, SHOWN_BETTER = 12;
    /** The least ticks between two blows that land on one player. */
    static final int APART = 10;
    /** How many ticks ahead blows at one player may be on their way before no other is begun. */
    private static final int QUEUED = 24;
    /** Ticks one is open for whose blow a player stopped: on their guard, at the last moment, or with a blow of their own from the same side. */
    static final int ON_GUARD = 8, IN_TIME = 11, CROSSED = 13;
    /** And whose thrust it was. */
    static final int STUCK = 16;
    /** The chance that one goes along when a player brings a drawn blow over to another side, at tier 0, and more for each. */
    private static final double FOLLOWS = 0.10, FOLLOWS_TIER = 0.15;
    /** Ticks one keeps its guard up against a blow that a player only holds back. */
    private static final int TIRES = 30;
    /** Ticks more than it takes in which a blow still lands on one who was open when it was begun. */
    private static final int LATE = 4;
    /** Ticks of bracing after which a player is struck with what goes through it. */
    private static final int SITS = 40;
    /** Blocks further than a player reaches from which one minds the blow they draw. */
    private static final double MINDS = 1.5;

    /**
     * How fast and how touchy a fight is.
     *
     * @param rest    ticks before one who struck can wind up again
     * @param dither  the most ticks it waits besides, by whim, for an opening
     * @param breaks  the share of its health that breaks off a blow it winds up, and {@code shrugs} what each tier shrugs off
     * @param lunges  blocks out of reach from which a blow is begun, and carried in with a step
     */
    record Pace(int rest, int dither, double breaks, double shrugs, double lunges) {
        /** In the ranks of a battle. */
        static final Pace FIELD = new Pace(34, 0, 0.13, 0.02, 0.1);
        /** A few against a few, with room to move: more blows, and hardly one that doesn't tell on whoever winds up. */
        static final Pace BOUT = new Pace(12, 8, 0.035, 0.004, 0.55);
    }

    private final Pace pace;
    private final SplittableRandom luck;
    /** For the sides of blows, so that they change nothing else. */
    private final SplittableRandom sides = new SplittableRandom(0x51DE);

    Melee(Pace pace, SplittableRandom luck) {
        this.pace = pace;
        this.luck = luck;
    }

    /** After it has made up its mind: whether it winds up, waits, or lands its blow this tick. */
    void tick(Fighter f, int now) {
        f.lands = false;
        if (now >= f.holdUntil || f.holds != null && !f.holds.up() || f.heldBy != null && !f.heldBy.up()) f.holds = f.heldBy = null;
        if (now < f.downUntil || f.pinned(now)) {
            if (now < f.downUntil) letGo(f, now);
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
                f.readyAt = now + f.arms.ticks(pace.rest + (f.blow == null ? 0 : f.blow.rests)) + luck.nextInt(8);
                if (pace.dither > 0) f.waits = -luck.nextInt(pace.dither);
                f.lands = f.reaches(e);
                if (!f.lands) f.openUntil = now + (f.blow == null ? OPEN / 2 : f.blow.open); // it stepped out of the way
            }
            return;
        }
        if (e == null || f.shoots || now < f.readyAt || now < f.openUntil || now < f.guardUntil || f.steps(now)) return;
        if (f.army.timed) {
            if (!f.reaches(e)) return;
            f.blow = null;
            f.lands = true;
            f.readyAt = now + f.army.timer + luck.nextInt(8);
            return;
        }
        if (e.played && e.struckNext > now + QUEUED) return; // enough are at them already
        boolean runs = f.run >= 2, back = now < f.answerUntil;
        // Whoever runs in winds up on the way, and strikes as it arrives.
        if (f.off(e) > SoldierMind.gap(f, e) + pace.lunges + (runs ? f.pace * f.speed * CHARGE : 0)) {
            f.waits = Math.min(f.waits, 0);
            return;
        }
        if (!back && !runs && !opening(f, e, now) && f.waits++ < patience(f)) return;
        f.waits = 0;
        f.answerUntil = 0;
        f.blow = runs && !back ? null : pick(f, e, now);
        winds(f, e, now, f.blow == null ? CHARGE : back ? Math.max(BACK, f.blow.wind * 6 / 10) : f.arms.ticks(f.blow.wind));
    }

    private void winds(Fighter f, Fighter e, int now, int wind) {
        f.landsAt = now + wind;
        f.windFrom = now;
        f.side = side(f, f.blow);
        if (e.played && e.guards(now) && e.guardSide != null && e.guardSide.meets(f.side) && luck.nextDouble() < Skill.changes(f)) f.side = side(f, f.blow); // round the guard they hold up
        if (e.played && !f.army.timed) shows(f, e, now);
        warn(f, e, now);
    }

    /** Ticks it waits for a foe to open up before it tries its luck. */
    private int patience(Fighter f) {
        if (f.group == null) return 4;
        return switch (f.group.stance) {
            case CHARGE, RUN -> 0;
            case WALK -> SquadTuning.now().fieldWaitsAdvance();
            case HOLD -> SquadTuning.now().fieldWaitsHeld();
        };
    }

    /** Whether a foe can't well guard now, and this one has noticed. */
    private static boolean opening(Fighter f, Fighter e, int now) {
        if (now < e.downUntil || e.heldBy != null && now < e.holdUntil || !Blows.front(e, f.x, f.z)) return true;
        int slow = 9 - 2 * Math.min(4, f.tier); // ticks to notice
        return now < e.openUntil && now >= e.openUntil - OPEN + slow || e.landsAt > now + 8 && e.foe != f;
    }

    // ---- which blow ---------------------------------------------------------------------------------------------

    /** The kind of blow for the moment. The greener it is, the oftener it just strikes. */
    private BlowKind pick(Fighter f, Fighter e, int now) {
        boolean reads = luck.nextDouble() < READS + READS_TIER * f.tier;
        double[] likes = new double[BlowKind.values().length];
        double all = 0;
        for (BlowKind k : f.knows) all += likes[k.ordinal()] = reads ? suits(k, f, e, now) : whim(k);
        double at = luck.nextDouble() * all;
        for (BlowKind k : f.knows) if ((at -= likes[k.ordinal()]) < 0) return k;
        return QUICK;
    }

    private static double whim(BlowKind k) {
        return switch (k) {
            case QUICK -> 1;
            case HEAVY -> 0.7;
            case SWEEP -> 0.5;
            case SHOVE, HOLD -> 0.25;
        };
    }

    private double suits(BlowKind k, Fighter f, Fighter e, int now) {
        double n = whim(k);
        int helpless = Math.max(now < e.openUntil ? e.openUntil - now : 0, Math.max(e.downUntil - now, e.heldBy != null ? e.holdUntil - now : 0));
        return switch (k) {
            // It lands before a slow one, and is enough for one nearly down.
            case QUICK -> e.landsAt > now + k.wind && e.foe == f ? n * 6 : e.health <= f.damage * k.times ? n * 5 : n;
            case SWEEP -> switch (arc(f, e, SWEPT - 1).size()) {
                case 0 -> 0.05;
                case 1 -> n * 4;
                default -> n * 9;
            };
            // Through a guard, or on one who can't step aside.
            case HEAVY -> helpless < k.wind * 6 / 10 && stops(e, f) ? n * 0.2 : helpless >= k.wind * 6 / 10 || e.guards(now) ? sits(e, now) ? n * 12 : n * 7 : e.landsAt >= 0 && e.foe == f ? n * 0.2 : e.group != null && e.group.stance == Group.Stance.HOLD ? n * 1.5 : n;
            case SHOVE -> Blows.braced(e) || size(e) > size(f) * TOPPLES * TOPPLES ? 0.02 : helpless > 0 ? n * 0.2 : f.foes >= SoldierMind.CROWD ? n * 9 : sits(e, now) ? n * 4 : e.group != null && e.group.shape == Shape.TIGHT && f.group != null && f.group.stance != Group.Stance.HOLD ? n * 3 : n;
            // For a friend to strike.
            case HOLD -> e.pinned(now) || e.leader() || e.played || size(e) > size(f) * TOPPLES * TOPPLES ? 0 : e.foes >= 2 && f.foes < 2 ? n * 7 : 0.05;
        };
    }

    /** Whether a player has done nothing but brace for a while: that is for the blows which go through it. */
    private static boolean sits(Fighter e, int now) {
        return e.played && e.guards(now) && now - e.guardFrom > SITS;
    }

    /** Enemies beside its foe whom its sweep would hit too, the nearest first. */
    List<Fighter> arc(Fighter f, Fighter e, int most) {
        double dx = e.x - f.x, dz = e.z - f.z, d = Math.max(1e-6, Math.hypot(dx, dz));
        List<Fighter> out = new ArrayList<>(2);
        for (Fighter o : f.army.enemy.fighters) {
            if (o == e || !o.up() || o.aloft || o.under) continue;
            double ox = o.x - f.x, oz = o.z - f.z;
            if (Math.abs(ox) > 6 || Math.abs(oz) > 6) continue;
            double far = Math.hypot(ox, oz);
            if (far > SoldierMind.gap(f, o) + 0.15 || (ox * dx + oz * dz) < ARC * d * far) continue;
            out.add(o);
        }
        if (out.size() > 1) out.sort(java.util.Comparator.comparingDouble(f::off));
        return out.size() > most ? out.subList(0, most) : out;
    }

    // ---- the answer ---------------------------------------------------------------------------------------------

    /** The one a blow is meant for may see it, and then answers it as well as it knows how, or doesn't. */
    private void warn(Fighter by, Fighter to, int now) {
        if (to.played || to.army.timed || now < to.downUntil || to.pinned(now) || !Blows.front(to, by.x, by.z)) return;
        double sees = Skill.sees(to) * (to.shielded() ? Arms.SHIELDS : 1);
        if (by.blow == QUICK) sees *= HARD;
        if (now < to.openUntil) sees *= 0.35;
        if (now < to.guardUntil && to.guardFor != by || to.steps(now)) sees *= 0.5; // busy with another
        if (to.landsAt >= 0) { // in the middle of its own: it goes through with one that lands first, and only the better let go of one that won't
            if (to.landsAt <= by.landsAt || luck.nextDouble() > 0.15 * to.tier) return;
        }
        if (luck.nextDouble() >= sees) return;
        if (luck.nextDouble() >= Skill.answers(to)) {
            fools(by, to, now);
            return;
        }
        int from = now + Math.max(1, 9 - 2 * to.tier);
        boolean room = to.group == null || to.group.shape != Shape.TIGHT && to.group.shape != Shape.RING;
        if (by.blow == SHOVE) {
            if (to.tier < STEPS_ASIDE) return; // there is no guard against it
            to.landsAt = -1;
            to.bracedFor = by;
            to.guardSide = null;
            to.bracedUntil = by.landsAt + 1;
            return;
        }
        if (by.blow != null && by.blow.slow && to.tier >= STRIKES_FIRST && to.landsAt < 0 && now >= to.guardUntil && now >= to.readyAt && now >= to.openUntil && from + QUICK.wind < by.landsAt && to.reaches(by) && luck.nextDouble() < FIRST) {
            to.foe = by;
            to.blow = QUICK;
            to.waits = 0;
            to.side = side(to, QUICK);
            to.windFrom = from;
            to.landsAt = from + QUICK.wind;
            return;
        }
        if (room && (by.blow == SWEEP && to.tier >= STEPS_BACK || by.blow == HEAVY && to.tier >= STEPS_ASIDE)) {
            double dx = to.x - by.x, dz = to.z - by.z, d = Math.max(1e-6, Math.hypot(dx, dz));
            to.stepX = by.blow == SWEEP ? dx / d : -dz / d * to.hand;
            to.stepZ = by.blow == SWEEP ? dz / d : dx / d * to.hand;
            to.landsAt = -1;
            to.stepsFrom = by;
            to.stepAt = Math.max(from, by.landsAt - 7);
            to.stepUntil = by.landsAt + 2;
            to.readyAt = Math.min(Math.max(to.readyAt, by.landsAt + 2), by.landsAt + 8); // and then it is its turn
            to.answerUntil = by.landsAt + 2 + OPEN;
            return;
        }
        to.landsAt = -1;
        to.guardFrom = from;
        to.guardUntil = by.landsAt + LINGER;
        to.guardFor = by;
        to.guardSide = by.side == null ? null : by.side.across();
        // A good one sees that and changes its blow for one that goes through a guard.
        if (by.blow != null && by.blow.guarded() && by.knows.contains(HEAVY) && !stops(to, by) && luck.nextDouble() < Skill.changes(by)) {
            by.blow = HEAVY;
            by.side = to.guardSide = Side.HIGH;
            by.landsAt = Math.max(by.landsAt, now + HEAVY.wind);
            to.guardUntil = by.landsAt + LINGER;
        }
    }

    /** One who saw it coming and got it wrong guards the wrong side. Only looks. */
    private void fools(Fighter by, Fighter to, int now) {
        if (by.side == null || to.landsAt >= 0 || now < to.guardUntil || to.steps(now)) return;
        to.guardSide = other(by.side.across());
        to.fooledFrom = now + Math.max(1, 9 - 2 * to.tier);
        to.fooledUntil = by.landsAt + 1;
    }

    /** The side its next blow comes from: any that suits it, and seldom the last one again. Null for one that comes straight in. */
    private Side side(Fighter f, BlowKind kind) {
        if (kind == null || kind == SHOVE || kind == HOLD) return null;
        if (kind == HEAVY) return Side.HIGH;
        Side is = null;
        for (int i = 0; i < 2 && (is == null || is == f.side); i++) do is = Side.values()[sides.nextInt(4)]; while (!is.suits(kind));
        return is;
    }

    // ---- what comes of it ---------------------------------------------------------------------------------------

    /** Its blow was turned aside, or met nobody: it is off its balance for a moment. */
    void open(Fighter f, int now) {
        f.openUntil = now + (f.blow == null ? OPEN : Math.max(OPEN, f.blow.open));
    }

    private static double size(Fighter f) {
        return f.bulk > 0 ? f.bulk : f.body * f.deep;
    }

    /** What comes of a blow that lands now. */
    Battle.Blow land(Fighter by, Fighter to, int now) {
        double run = by.run;
        BlowKind kind = by.blow;
        boolean charge = by.has(Troop.Trait.FAST) && run >= Blows.RUN_LEAST && kind == null;
        by.run = 0;
        if (charge && Blows.stops(to, by)) return new Battle.Blow(Battle.Met.STOPPED, 1.5, false);
        double times = Blows.blow(by, to, run) * (0.8 + 0.4 * luck.nextDouble()) * (kind == null ? 1 : kind.times) * hits(by, to) * by.vigour;
        if (to.steps(now) && to.stepsFrom == by) {
            open(by, now);
            return new Battle.Blow(Battle.Met.DODGED, 0, false);
        }
        if (guards(by, to, now)) {
            if (kind == null || kind.guarded()) return turned(by, to, now);
            if (kind == HEAVY) {
                if (to.shielded()) {
                    if (stops(to, by)) return turned(by, to, now);
                    wears(by, to, kind);
                    to.guardUntil = 0;
                    return new Battle.Blow(Battle.Met.BROKEN, times * Arms.THROUGH_SHIELD, false);
                }
                to.guardUntil = 0;
                to.openUntil = now + OPEN;
                return new Battle.Blow(Battle.Met.BROKEN, times * Arms.THROUGH_GUARD, false);
            }
        }
        if (kind == SHOVE) return shoved(by, to, times, now);
        if (by.arms.wards() && kind == QUICK && !to.played && !to.pinned(now) && by.off(to) > SoldierMind.gap(to, by) && size(to) <= size(by) * TOPPLES * TOPPLES) { // it ran onto the point
            double dx = to.x - by.x, dz = to.z - by.z, d = Math.max(1e-6, Math.hypot(dx, dz));
            to.thrownX += dx / d * Arms.WARDS;
            to.thrownZ += dz / d * Arms.WARDS;
        }
        if (kind == HOLD && !to.played && !to.pinned(now) && !by.pinned(now) && size(to) <= size(by) * TOPPLES * TOPPLES) { // a much bigger one shakes it off
            by.holds = to;
            to.heldBy = by;
            by.holdUntil = to.holdUntil = now + HOLDS;
            by.readyAt = Math.max(by.readyAt, now + HOLDS);
            to.landsAt = -1;
            to.guardUntil = to.stepUntil = 0;
        }
        return new Battle.Blow(Battle.Met.HIT, times, charge && Blows.knocks(by, run));
    }

    /** What comes of a sweep to those beside the one it was meant for: they can only guard it, and only if their guard is up. */
    Battle.Blow sweeps(Fighter by, Fighter to, int now) {
        if (guards(by, to, now)) return new Battle.Blow(Battle.Met.GUARDED, 0, false);
        return new Battle.Blow(Battle.Met.HIT, Blows.blow(by, to, 0) * (0.8 + 0.4 * luck.nextDouble()) * SWEEP.times * hits(by, to) * by.vigour, false);
    }

    /** What comes of a player's blow, which nobody sees wound up: whoever faces them and has a hand free may still turn it aside, and then hits back. */
    Battle.Blow played(Fighter by, Fighter to, int now) {
        boolean charge = by.run >= PLAYER_RUN;
        by.run = 0;
        if (charge) return Blows.stops(to, by) ? new Battle.Blow(Battle.Met.STOPPED, 1.5, false) : new Battle.Blow(Battle.Met.HIT, OPENING, size(to) <= size(by) * TOPPLES * TOPPLES);
        Side side = by.own.side();
        if (now < to.downUntil || now < to.openUntil || by.own.caught == to && now <= by.own.caughtUntil && side != null || to.pinned(now) || !Blows.front(to, by.x, by.z)) return new Battle.Blow(Battle.Met.HIT, OPENING, false);
        if (side != null) { // one they drew back, for all to see
            if (!to.guards(now) && (by.own.watcher != to || by.own.answer == null && by.own.answersAt >= now) && turns(to, now)) { // it had no time to watch, and has to trust to luck
                by.turnedAt = now;
                return turned(by, to, now);
            }
            if (!to.guards(now) || !to.shielded() && to.guardSide != null && !to.guardSide.meets(side)) return new Battle.Blow(Battle.Met.HIT, 1, false);
            by.turnedAt = now;
            if (!to.shoots) to.foe = by;
            return turned(by, to, now);
        }
        if (guards(by, to, now) || turns(to, now)) {
            by.turnedAt = now;
            if (!to.shoots) to.foe = by;
            return turned(by, to, now);
        }
        return new Battle.Blow(Battle.Met.HIT, 1, false);
    }

    /** Whether one turns aside a blow it didn't see coming. */
    private boolean turns(Fighter to, int now) {
        return to.landsAt < 0 && now >= to.guardUntil && !to.steps(now) && luck.nextDouble() < Skill.sees(to) * Skill.answers(to) * HARD;
    }

    /** A tick of a player's own hands, and of whoever has the blow they draw coming. Afterwards {@code lands} says whether it lands now. */
    void hand(Fighter p, int now) {
        Hand own = p.own;
        p.lands = own.tick(now);
        if (own.side() == null) return;
        if (own.watcher == null || !own.watcher.up()) {
            Fighter near = null;
            for (Fighter o : p.army.enemy.fighters) if (o.up() && Blows.front(p, o.x, o.z) && p.off(o) <= SoldierMind.gap(p, o) + MINDS && (near == null || p.off(o) < p.off(near))) near = o;
            if (near == null) return;
            watches(p, near, now);
        }
        Fighter to = own.watcher;
        if (own.caught != null && now > own.caughtUntil) { // it is back on its feet
            own.caught = null;
            watches(p, to, now);
        }
        if (own.side() != own.sees) { // over to another side
            own.sees = own.side();
            if (own.follows) own.answersAt = now + slow(to);
        }
        if (!own.minds || to.landsAt >= 0 || now < to.downUntil || now < to.openUntil || to.pinned(now) || to.steps(now) || !Blows.front(to, p.x, p.z) || to.guards(now) && to.guardFor != p) return;
        if (now == own.answersAt || own.answer == null && now > own.answersAt) {
            own.answer = own.reads ? own.side().across() : other(own.side().across());
            if (own.tiresAt < 0) own.tiresAt = now + TIRES;
        }
        if (own.answer == null) return;
        if (now > own.tiresAt && !(own.lands() && slow(to) <= Hand.LANDS)) { // then it strikes itself
            if (now == own.tiresAt + 1) {
                to.guardUntil = 0;
                to.readyAt = Math.min(to.readyAt, now);
            }
            return;
        }
        if (!to.guards(now)) to.guardFrom = now;
        to.guardFor = p;
        to.guardUntil = now + 2; // for as long as it is there
        to.guardSide = own.answer;
    }

    /** One of them sees it drawn, and makes up its mind. */
    private void watches(Fighter p, Fighter to, int now) {
        Hand own = p.own;
        own.watcher = to;
        own.sees = own.side();
        if (now < to.openUntil || now < to.downUntil) {
            own.caught = to;
            own.caughtUntil = now + own.least() + Hand.LANDS + LATE;
        }
        own.minds = own.caught != to && !to.army.timed && luck.nextDouble() < Skill.sees(to) * HARD * (to.shielded() ? Arms.SHIELDS : 1);
        own.reads = luck.nextDouble() < Skill.answers(to);
        own.follows = luck.nextDouble() < FOLLOWS + FOLLOWS_TIER * to.tier;
        own.answersAt = now + slow(to);
        own.answer = null;
        if (own.tired != to || now > own.tiresAt + TIRES) own.tiresAt = -1; // one put away and drawn again doesn't start it afresh
        own.tired = to;
    }

    /** Ticks one takes to do something about what it sees a player do. */
    private static int slow(Fighter f) {
        return 9 - Math.max(1, Math.min(6, f.tier));
    }

    private Side other(Side than) {
        Side wrong = Side.values()[sides.nextInt(3)];
        return wrong.ordinal() < than.ordinal() ? wrong : Side.values()[wrong.ordinal() + 1];
    }

    /** Whether a player holds a brace up now, and to which side if it is to one: whoever strikes at them goes by that. */
    void guarding(Fighter player, boolean braces, Side side, int now) {
        player.guardSide = side;
        if (!braces) return;
        if (!player.guards(now)) player.guardFrom = now;
        player.guardUntil = now + 2;
    }

    /** A player stopped its blow: at the last moment, or on their guard. A thrust that was stopped is stuck for longer. */
    void stopped(Fighter by, boolean inTime, int now) {
        by.openUntil = now + Math.max(inTime ? IN_TIME : ON_GUARD, by.arms.wards() ? STUCK : 0);
    }

    /** A blow at a player is wound up for long enough to be answered, and not in the same moment as another's. */
    private static void shows(Fighter f, Fighter player, int now) {
        f.landsAt = Math.max(Math.max(f.landsAt, now + (f.tier <= 3 ? SHOWN : SHOWN_BETTER)), player.struckNext + APART);
        player.struckNext = f.landsAt;
    }

    /** Whether a blow meets one that a player has let go from the same side: neither gets through, and its striker is thrown off its balance. */
    boolean crossed(Fighter by, Fighter p, int now) {
        if (!p.own.lands() || by.side == null || by.blow == null || !by.blow.guarded() || p.own.side() != by.side.across() || !Blows.front(p, by.x, by.z)) return false;
        p.own.done();
        by.openUntil = now + CROSSED;
        return true;
    }

    /** What its weapon does to a blow at that one: by what gets through their hide, and by whether it has room for it. */
    private static double hits(Fighter by, Fighter to) {
        Arms a = by.arms;
        if (by.army.timed || to.army.timed) return a.hits();
        double n = a.hits() * (to.played ? 1 : Arms.through(a.kind(), Arms.armour(to))); // a player's armour is the game's own
        return a.wards() && by.off(to) < SoldierMind.gap(by, to) - a.reach() - Arms.INSIDE ? n * Arms.INSIDE_HITS : n;
    }

    /** Whether one's shield stops even the heavy blows of the other. */
    private static boolean stops(Fighter to, Fighter by) {
        return to.shielded() && !by.arms.crushes();
    }

    /** A shield took a blow. */
    private static void wears(Fighter by, Fighter to, BlowKind kind) {
        to.shieldWorn += (kind == null ? 1 : kind.times) * (by.arms.crushes() ? 2 : 1) * (by.played || to.damage <= 0 ? 1 : by.damage / to.damage) / Arms.SHIELD_LASTS; // a player's strength is on another scale
    }

    private Battle.Blow turned(Fighter by, Fighter to, int now) {
        if (!by.army.timed) {
            open(by, now);
            if (by.played) by.own.stopped(now, Hand.SHAKEN);
            if (by.arms.wards()) by.openUntil += Arms.THRUST_STUCK;
        }
        if (to.shielded()) wears(by, to, by.blow);
        to.guardUntil = 0; // one guard, one blow: two at once get through
        if (!to.army.timed) {
            to.readyAt = Math.min(to.readyAt, now + 2);
            to.answerUntil = now + OPEN;
        }
        return new Battle.Blow(Battle.Met.GUARDED, 0, false);
    }

    private Battle.Blow shoved(Fighter by, Fighter to, double times, int now) {
        double bigger = Math.sqrt(size(by) / size(to));
        boolean stands = Blows.braced(to) || now < to.bracedUntil && to.bracedFor == by;
        if (stands || bigger < 1 / TOPPLES) return new Battle.Blow(Battle.Met.HIT, times, false);
        letGo(to, now);
        to.landsAt = -1;
        to.guardUntil = to.stepUntil = 0;
        to.openUntil = now + SHAKEN;
        double far = SHOVES * Math.min(1.3, bigger), dx = to.x - by.x, dz = to.z - by.z, d = Math.max(1e-6, Math.hypot(dx, dz));
        if (!to.played) {
            to.thrownX += dx / d * far;
            to.thrownZ += dz / d * far;
        }
        return new Battle.Blow(Battle.Met.HIT, times, bigger >= TOPPLES, far);
    }

    /** It was struck: hard enough, that breaks off the blow it winds up; and whoever holds somebody lets go when anyone else strikes it. */
    void felt(Fighter by, Fighter to, double damage, int now) {
        if (to.army.timed) return;
        if (to.played) {
            if (to.own.felt(damage / to.whole, now)) to.brokenAt = now;
            return;
        }
        if (to.holds != null && to.holds != by) letGo(to, now);
        if (to.landsAt < 0 || now >= to.landsAt && to.lands) return;
        boolean hard = damage * (pace == Pace.FIELD ? SquadTuning.now().fieldHealth() : 1) >= (pace.breaks + pace.shrugs * to.tier) * to.whole || by.has(Troop.Trait.SHOCK) || by.blow == QUICK && to.blow != null && to.blow.slow && to.tier - by.tier < UNSHAKEN; // a quick one is the answer to a slow one
        if (!hard) return;
        to.landsAt = -1;
        to.openUntil = Math.max(to.openUntil, now + BROKEN);
        to.brokenAt = now;
    }

    private static void letGo(Fighter f, int now) {
        Fighter o = f.holds != null ? f.holds : f.heldBy;
        if (o == null) return;
        f.holds = f.heldBy = o.holds = o.heldBy = null;
        f.holdUntil = o.holdUntil = now;
    }

    private boolean guards(Fighter by, Fighter to, int now) {
        return Blows.front(to, by.x, by.z) && now >= to.downUntil && !to.played && !to.pinned(now) && guarded(by, to, now);
    }

    private boolean guarded(Fighter by, Fighter to, int now) {
        if (!to.army.timed && !by.army.timed) return to.guards(now);
        Group.Stance s = to.group == null ? Group.Stance.CHARGE : to.group.stance;
        return luck.nextDouble() < 0.25 + 0.05 * to.tier + (s == Group.Stance.HOLD ? 0.15 : s == Group.Stance.WALK ? 0.1 : 0);
    }
}
