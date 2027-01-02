package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;

/**
 * One body on the field. Whoever moves the bodies (the game, or a simulation) keeps its place, facing and health up to date before
 * each {@link Battle#tick}, and afterwards does what it wants: go there, look there, strike that one.
 */
public final class Fighter {
    public final int id;
    public final Army army;
    /** What it does in a fight; null for a leader, who is in no group. */
    public final Troop.Role role;
    public final int tier;
    /** Health when whole, what one blow does, blocks a tick at a walk, how far it strikes, how wide it is and how long. */
    public final double whole, damage, speed, reach, body, deep;
    Group group;
    boolean captain;

    // ---- what it is like now: set from outside
    public double x, z, faceX, faceZ, health;
    /** What its people and its body make of hour and ground. A player's own body has one too, for how far it sees and whom its roar frightens. */
    public Breed breed = Breed.NONE;
    /** Knocked down until this tick. */
    public int downUntil;
    /** How big a player is as drawn, width times length, for shoves and charges: their hitbox is slim. 0 to go by the body. */
    public double bulk;
    /** A player's own body: it moves, strikes and guards as they like. */
    public boolean played;
    /** What a player does by sides: the blow they draw and the guard they hold. Of no use to anyone else. */
    public final Hand own = new Hand();

    // ---- what it wants: read from outside
    /** Where to walk, as a direction, and how fast beside its walk; 0 to stand. */
    public double goX, goZ, pace;
    /** How far the others press it aside this tick, in blocks, so that nobody stands in another. */
    public double pushX, pushZ;
    /** Which way to look. */
    public double lookX, lookZ;
    /** Whom to strike when it can reach them, or to shoot at when {@link #shoots}; null for nobody. */
    public Fighter foe;
    public boolean shoots;
    /** Its blow lands on {@link #foe} this tick: see {@link Battle#land}. */
    public boolean lands;

    /** It has just run onto stakes: it goes down, and is hurt by this much of its health. Told for one tick. */
    public double staked;

    /** The kind of blow it winds up, or made last; null for the plain one at the end of a run. */
    public BlowKind blow;
    /** The side that blow comes from, as it has it itself; null for one that comes straight in. Between two who aren't players it is only looks. */
    public Side side;
    /** The side it holds its guard to, as it has it itself, or null; and until when it holds one up to the wrong side, which stops nothing. */
    public Side guardSide;
    int fooledFrom, fooledUntil;
    /** Blocks a shove throws it this tick. Whoever moves the bodies does that, and sets it back to 0. */
    public double thrownX, thrownZ;

    // ---- what the battle keeps of it
    boolean fallen, away;
    int shots, still, hand = 1, foes, thinkAt, stuck;
    /** Blocks it has run in one direction: what a charge gains from. */
    double run;
    /** A player's: when a guard last turned their blow aside, and when their roar last steadied anyone. */
    /** When the last of the blows that are on their way to them lands. */
    int struckNext = -10_000;
    int turnedAt = -10_000, roaredAt = -10_000;
    double lastX, lastZ, placeX, placeZ;
    /** Kept by {@link Melee}: when its blow lands (-1 for none), when it may begin another, until when it is open, guards, or may hit back at once. */
    int landsAt = -1, windFrom, readyAt, openUntil, guardFrom, guardUntil, answerUntil, waits;
    Fighter guardFor;
    /** What it fights with. Its {@link #reach} has that in it already. */
    public Arms arms = Arms.NONE;
    /** How much of its shield has been beaten down: at 1 it is of no more use in this fight. */
    double shieldWorn;
    /** The kinds of blow its body can make. */
    java.util.Set<BlowKind> knows = java.util.EnumSet.of(BlowKind.QUICK);
    /** Kept by {@link Melee}: out of whose way it steps, where to, from when until when; against whom it is braced until when; and who holds it, or whom it holds, until when. */
    Fighter stepsFrom, bracedFor, holds, heldBy;
    double stepX, stepZ;
    int stepAt, stepUntil, bracedUntil, holdUntil;
    /** When a hard blow last broke off its own. */
    int brokenAt = -1;
    /** Kept by {@link Drill}: the middle and the front of its group as it has them in mind, and when it next takes in how they are now. */
    double mindX, mindZ, mindFaceX, mindFaceZ;
    int heedsAt;
    /** Kept by {@link Footwork}: whether it leaves its foe to others for now, since when it may strike and how many blows it has made since; for how long it has given ground; and how long it hasn't come any nearer. */
    boolean waiting;
    int turnFrom, turnBlows, gaveGround, noNearer, shunUntil, circleUntil;
    double nearest;
    Fighter shuns;
    /** Kept by {@link Fear}: its courage, what it had of it at the start, and whether it has lost it and runs. */
    double nerve = 100, heart = 100;
    boolean breaking, runs;
    /** A hidden hunter's: whether it has slipped away, until when at the latest, and whether it has done so before. */
    boolean slips, slipped;
    int slipsUntil;
    /** A tank's that has no courage left: it doesn't run, but its blows are weaker. */
    boolean worn;
    /** Whether its body can't do what its line does, such as a hero without wings among fliers. */
    public boolean grounded;
    /** Kept by {@link Passage}: whether it is on its way over or under the enemy, from when, and where to; and whether it is in the air or underground now. */
    boolean crosses, aloft, under;
    int crossAt;
    double landX, landZ;
    /** Whether somebody who came from the sky or the ground has startled it before. */
    boolean startled;
    /** Whether a roar has frightened it before. */
    boolean frightened;
    /** What its blows are worth just now beside what they are on dry ground and in good heart. */
    double vigour = 1;
    /** A player's: whom they struck last, and when. Their troops go for that one. */
    Fighter marks;
    int markedAt = -10_000;
    /** Whom it was sent at by the player who leads it, or turned on by them, and until when. */
    Fighter sent;
    int sentUntil;
    /** Kept by {@link Lessons}: held fast by what its foes were taught until then, and from when on they may do that to it again. */
    int stuckUntil, sparedUntil;
    /** How far along its group's way for newcomers it is. */
    int comeAt;
    /** Who struck or shot it last. */
    Fighter by;
    /** Where it was when last looked at, and until when and which way it goes round what it is stuck on. */
    double wasX, wasZ, asideX, asideZ;
    int lookedAt = -10_000, asideUntil;
    /** When a shot last hit it, and whether that was the last thing that did. */
    int shotAt = -10_000;
    boolean byShot;
    /** Sent to the rear to get its breath back until then. */
    int restUntil;

    Fighter(int id, Army army, Troop.Role role, int tier, double whole, double damage, double speed, double reach, double body, double deep) {
        this.id = id;
        this.army = army;
        this.role = role;
        this.tier = tier;
        this.whole = this.health = whole;
        this.damage = damage;
        this.speed = speed;
        this.reach = reach;
        this.body = body;
        this.deep = Math.max(body, deep);
        shots = (int) Math.round((has(Troop.Trait.SHOOTER) ? 24 : has(Troop.Trait.THROWER) ? 6 : 0) * SquadTuning.now().fieldShots());
        thinkAt = id % 10;
    }

    public boolean has(Troop.Trait t) {
        return role != null && role.has(t);
    }

    /** How far it shoots or throws on a battlefield; 0 if it can't, or has nothing left. */
    public double range() {
        return shots <= 0 ? 0 : has(Troop.Trait.THROWER) ? 14 : has(Troop.Trait.FAST) ? 12 : 24;
    }

    /** Whether it still fights: neither fallen nor off the field. */
    public boolean up() {
        return !fallen && !away;
    }

    public boolean fallen() {
        return fallen;
    }

    /** Whether it got away over its own edge. */
    public boolean away() {
        return away;
    }

    /** How far it has wound up its blow, 0 to 1; 0 when it isn't. */
    public double winding(int now) {
        return landsAt < 0 ? 0 : Math.max(0.01, Math.min(1, (now - windFrom) / (double) Math.max(1, landsAt - windFrom)));
    }

    /** Ticks until its blow lands, or -1. */
    public int landsIn(int now) {
        return landsAt < 0 ? -1 : landsAt - now;
    }

    /** Whether its guard is up. */
    public boolean guards(int now) {
        return now >= guardFrom && now < guardUntil;
    }

    /** Whether it holds its guard up to the wrong side. Only looks: the blow lands as if there were none. */
    public boolean fooled(int now) {
        return now >= fooledFrom && now < fooledUntil;
    }

    /** Whether it is off its balance after a blow that came to nothing. */
    public boolean open(int now) {
        return now < openUntil;
    }

    /** Whether it is held fast, or holds somebody: either way it can do nothing else. */
    public boolean pinned(int now) {
        return now < stuckUntil || now < holdUntil && (holds != null || heldBy != null);
    }

    /** Whether somebody holds it fast. */
    public boolean held(int now) {
        return now < stuckUntil || heldBy != null && now < holdUntil;
    }

    /** Whether it holds somebody fast. */
    public boolean holding(int now) {
        return holds != null && now < holdUntil;
    }

    /** Whether it is in the air now, out of reach of blows. */
    public boolean aloft() {
        return aloft;
    }

    /** Whether it is underground now, where nobody reaches or sees it. */
    public boolean under() {
        return under;
    }

    /** Whether it gets ready to fly or to dig, or does. */
    public boolean crosses() {
        return crosses;
    }

    /** How many blocks it still has to go over or under the enemy. */
    public double left() {
        return off(landX, landZ);
    }

    /** Whether another can do nothing to it where it is. */
    boolean out(Fighter by) {
        return under || aloft && by.range() <= 0;
    }

    /** Whether it has set itself against a shove. */
    public boolean braces(int now) {
        return now < bracedUntil;
    }

    /** Whether a hard blow broke off its own in this tick. */
    public boolean broken(int now) {
        return brokenAt == now;
    }

    /** Whether it steps out of the way of a blow. */
    public boolean steps(int now) {
        return now >= stepAt && now < stepUntil;
    }

    /** Whether it lost its nerve, and is on its way off the field. */
    public boolean runs() {
        return runs;
    }

    /** How much room it takes, width times length. */
    double bulk() {
        return bulk > 0 ? bulk : body * deep;
    }

    boolean hurt() {
        return health < whole * 0.4;
    }

    public Group group() {
        return group;
    }

    public boolean captain() {
        return captain;
    }

    public boolean leader() {
        return role == null;
    }

    public int shots() {
        return shots;
    }

    /** Blocks it has run straight, for {@link Blows}. */
    public double run() {
        return run;
    }

    /** Whether it can strike someone from where it stands. */
    public boolean reaches(Fighter to) {
        return off(to) <= SoldierMind.gap(this, to) + 0.15;
    }

    /** Whether it is winding up a blow. */
    public boolean landsAt() {
        return landsAt >= 0;
    }

    /** Whether it has a shield that still holds. */
    boolean shielded() {
        return arms.shield() && shieldWorn < 1;
    }

    /** From its middle to its edge on the way to a point: a long body reaches further ahead than to its sides. */
    double half(double ox, double oz) {
        double dx = ox - x, dz = oz - z, d = Math.hypot(dx, dz), face = Math.hypot(faceX, faceZ);
        if (deep == body || d < 1e-6 || face < 1e-6) return body / 2;
        double along = (dx * faceX + dz * faceZ) / d / face;
        return Math.sqrt(along * along * deep * deep + (1 - along * along) * body * body) / 2;
    }

    /** How far it strikes from its middle when it faces its foe. */
    double strikes() {
        return reach + (deep - body) / 2;
    }

    double off(double ox, double oz) {
        return Math.hypot(x - ox, z - oz);
    }

    double off(Fighter o) {
        return Math.hypot(x - o.x, z - o.z);
    }
}
