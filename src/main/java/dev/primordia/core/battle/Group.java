package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

/** Fighters who are ordered about together, under one banner. */
public final class Group {
    /** What an order makes of how each one fights. */
    enum Stance {
        /** In their places: strike only what comes in reach. */ HOLD,
        /** In their places, and a step out of them to strike. */ WALK,
        /** Out of shape, each at a foe. */ CHARGE,
        /** Away. */ RUN
    }

    public final int id;
    public final Army army;
    public final Troop.Group type;
    /** Everyone who came, in the order of their places in the shape; the fallen are taken out of {@link #standing}. */
    final List<Fighter> all = new ArrayList<>(), standing = new ArrayList<>();
    double strengthAtStart, wholeAtStart, body = 1, deep = 1;

    double nerve = 100;
    boolean broken, rallied;
    int brokeAt, lastBlow = -10_000, lastStruck = -10_000, lastLoosed = -10_000;
    /** The last blow it took hand to hand. */
    int lastHit = -10_000;

    /** What it does by itself, and since when. */
    Job job = Job.HOLD;
    int jobSince;
    /** What a player told it, until they hand it back; and what it does now, whoever said so. */
    Order told, order = Order.of(Order.Kind.HOLD, Shape.LINE, null);
    int orderSince;

    // ---- how it stands: kept by Drill
    Shape shape = Shape.LINE;
    Stance stance = Stance.HOLD;
    double x, z, faceX, faceZ;
    /** Where the shape's middle is, which the members follow. */
    double markX, markZ;
    double[][] way;
    int wayAt, wayMade = -10_000;
    double wayX, wayZ, wide;
    double[][] places;
    int placed = -10_000;
    double wide0;
    Shape placedShape;
    /** How far its members are from their places, on average. */
    double ragged;
    boolean moving;
    /** Whom it goes for. */
    Group foe;
    /** Its way round: 0 going out, 1 waiting for the moment, 2 in. */
    int round;
    int roundSince;
    /** For riders of tier III and up: until when they ride clear after a charge. */
    int clearUntil = -1, chargedAt = -1;
    /** The post its plan gives it. */
    double postX, postZ, postFaceX, postFaceZ;
    /** Which end of the army it stands at: -1 left, 1 right, 0 the middle. */
    int side;

    Group(int id, Army army, Troop.Group type) {
        this.id = id;
        this.army = army;
        this.type = type;
    }

    /** What one fighter counts for, a Guard being 1. */
    static double strength(Fighter f) {
        return f.leader() ? 4 : Squad.Rank.at(f.tier).strength() * (0.35 + 0.65 * f.health / f.whole);
    }

    public int count() {
        return standing.size();
    }

    public int came() {
        return all.size();
    }

    public List<Fighter> members() {
        return all;
    }

    public double strength() {
        double n = 0;
        for (Fighter f : standing) n += strength(f);
        return n;
    }

    /** 0 to 100. At nothing it breaks and runs. */
    public double nerve() {
        return nerve;
    }

    public boolean broken() {
        return broken;
    }

    public Job job() {
        return job;
    }

    /** Whether a player's order holds, rather than its own judgement. */
    public boolean told() {
        return told != null;
    }

    public Order order() {
        return order;
    }

    public Shape shape() {
        return shape;
    }

    public double x() {
        return x;
    }

    public double z() {
        return z;
    }

    public double faceX() {
        return faceX;
    }

    public double faceZ() {
        return faceZ;
    }

    public Group foe() {
        return foe;
    }

    public boolean led() {
        for (Fighter f : standing) if (f.captain) return true;
        return false;
    }

    /** Whether its captain, or the player who leads its side, stands close enough to steady one. */
    boolean captainNear(Fighter f) {
        Fighter l = army.leader;
        if (l != null && l.played && l.up() && l.off(f) < 8) return true;
        for (Fighter o : standing) if (o.captain) return o.off(f) < 8;
        return false;
    }

    /** Whether it stands in the first rank, or there are no ranks now. */
    boolean front(Fighter f) {
        int i = standing.indexOf(f);
        return stance == Stance.CHARGE || shape == Shape.RING || places == null || i < 0 || i >= places.length || places[i][1] > places[0][1] - 0.5;
    }

    /** One leaves its place for good: the one behind steps up, and the next behind that one, so the front stays whole. */
    void leaves(Fighter f) {
        int hole = standing.indexOf(f);
        if (hole < 0) return;
        if (!army.timed && places != null && places.length == standing.size()) while (true) {
            int next = -1;
            double least = 1e9;
            for (int i = hole + 1; i < places.length; i++) {
                double back = places[hole][1] - places[i][1], side = Math.abs(places[hole][0] - places[i][0]);
                if (back > 0.5 && back * 0.5 + side < least) {
                    least = back * 0.5 + side;
                    next = i;
                }
            }
            if (next < 0) break;
            standing.set(hole, standing.get(next));
            hole = next;
        }
        standing.remove(hole);
    }

    /** Whether it still counts in the fight. */
    boolean fights() {
        return !broken && !standing.isEmpty();
    }

    boolean has(Troop.Trait t) {
        return !all.isEmpty() && all.getFirst().has(t);
    }

    int tier() {
        return all.isEmpty() ? 1 : all.getFirst().tier;
    }

    /** The four classes a commander counts by. */
    boolean foot() {
        return type == Troop.Group.LINE || type == Troop.Group.SHOCK;
    }

    boolean shotsOnFoot() {
        return type == Troop.Group.SHOTS || type == Troop.Group.SKIRMISHERS;
    }

    boolean riders() {
        return type == Troop.Group.RIDERS || type == Troop.Group.HEAVY_RIDERS;
    }

    /** What a soldier of each tier is worth on the field, in Levies: what our battles measure ({@code BattleTests}). Not its wage, which rises faster. */
    static final double[] WORTH = {1, 1.5, 2.25, 3, 3.75, 4.75};

    /** What one of them counts for. */
    double worth() {
        return WORTH[Squad.Rank.at(tier()).ordinal()];
    }

    boolean fast() {
        return type == Troop.Group.RIDERS || type == Troop.Group.HEAVY_RIDERS || type == Troop.Group.RUNNING_SHOTS;
    }

    boolean shooters() {
        return type == Troop.Group.SHOTS || type == Troop.Group.SKIRMISHERS || type == Troop.Group.RUNNING_SHOTS;
    }

    /** How far it can shoot now; 0 when it can't, or most have nothing left. */
    double range() {
        double best = 0;
        int have = 0;
        for (Fighter f : standing) if (f.range() > 0) {
            have++;
            best = Math.max(best, f.range());
        }
        return have * 3 >= standing.size() ? best : 0;
    }

    double off(Group o) {
        return Math.hypot(x - o.x, z - o.z);
    }

    double off(double ox, double oz) {
        return Math.hypot(x - ox, z - oz);
    }

    /** Whether it fought hand to hand in the last few seconds. Being shot at isn't that: an army under fire walks on. */
    boolean engaged(int now) {
        return now - Math.max(lastBlow, lastHit) < 60;
    }

    /** Its walk, as fast as its slowest. */
    double speed() {
        double s = Double.MAX_VALUE;
        for (Fighter f : standing) s = Math.min(s, f.speed);
        return standing.isEmpty() ? 0.1 : s;
    }

    /** Works out its middle again. */
    void middle() {
        if (standing.isEmpty()) return;
        double sx = 0, sz = 0;
        for (Fighter f : standing) {
            sx += f.x;
            sz += f.z;
        }
        sx /= standing.size();
        sz /= standing.size();
        // The middle of most of them: a straggler doesn't move the banner.
        double mx = 0, mz = 0, w = 0;
        for (Fighter f : standing) {
            double k = 1 / (4 + f.off(sx, sz));
            mx += f.x * k;
            mz += f.z * k;
            w += k;
        }
        x = mx / w;
        z = mz / w;
    }
}
