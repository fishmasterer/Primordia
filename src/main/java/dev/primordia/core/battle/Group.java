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
    /** Those of a later wave who are still on their way to it, and the way they take. */
    final List<Fighter> coming = new ArrayList<>();
    /** Hidden hunters who have slipped away and will come back. */
    final List<Fighter> slipped = new ArrayList<>();
    /** Hidden hunters': until when they have surprise, -1 before their first blows. */
    int surprises = -1;
    double[][] comeWay;
    int comeMade = -10_000;
    double body = 1, deep = 1;

    /** Whether most of those who are left have run. Those who haven't fight on. */
    boolean broken;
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
    /** How far the shape's middle goes in a tick, and since when it has been asked to face another way. */
    double stepX, stepZ;
    int turnSince = -1;
    /** The tick it last set off from standing. */
    int setOff = -1000;
    /** Whom it goes for. */
    Group foe;
    /** Its way round: 0 going out, 1 waiting for the moment, 2 in. */
    int round;
    int roundSince;
    /** How it crosses over or under the enemy, if it has wings or digging claws. */
    Passage pass;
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

    /** How much of the courage they came with those who haven't fallen still have, of 100. Whoever ran has none. */
    public double nerve() {
        double has = 0, had = 0;
        for (Fighter f : all) if (!f.fallen) {
            had += f.heart;
            if (f.up() && !f.runs) has += Math.max(0, f.nerve);
        }
        return had <= 0 ? 0 : Math.min(100, 100 * has / had);
    }

    /** Those who hold, or the ones who still run when nobody does. */
    List<Fighter> left() {
        if (!standing.isEmpty()) return standing;
        List<Fighter> run = new ArrayList<>();
        for (Fighter f : all) if (f.up()) run.add(f);
        return run;
    }

    /** What the morale of the party it came with adds to everyone's courage at the start. */
    double morale;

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

    /** Whether the player who leads its side stands close enough to steady one. */
    boolean steadied(Fighter f) {
        for (Fighter l : army.leaders) if (l.played && l.up() && l.off(f) < 8) return true;
        return false;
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
        return !standing.isEmpty();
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

    /** What one of them counts for, in Levies. */
    double worth() {
        return BattleTuning.now().holds(tier());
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

    /** What they are, as the first who came is. */
    Breed breed() {
        return all.isEmpty() ? Breed.NONE : all.getFirst().breed;
    }

    /** Works out its middle again. */
    void middle() {
        List<Fighter> standing = left();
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
