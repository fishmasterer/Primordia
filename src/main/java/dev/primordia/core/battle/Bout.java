package dev.primordia.core.battle;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * A few against a few, or each against all, hand to hand in a ring: {@link Melee}'s blows and guards without the ranks of a {@link Battle}.
 * {@link Footwork} moves them. As in a battle, whoever moves the bodies says how each stands before every {@link #tick}, and does what they
 * want after it.
 */
public final class Bout {
    /** The least ticks a blow at a player is wound up for, up to tier III and above: they have to see its side, and answer it. */
    static final int SHOWN = 14, SHOWN_BETTER = 12;
    /** The least ticks between two blows that land on one player. */
    static final int APART = 10;
    /** What a blow's damage is multiplied by in a bout: there are fewer than there were of a plain one a second, and many come to nothing. */
    public static final double TELLS = 1.5;
    /** The most who strike at one foe in turn; the others wait around them. */
    static final int AT_ONCE = 2;

    /** Blocks from the middle that a fighter's own middle keeps within, along x and along z. */
    private final double wide, deep;
    private final List<Fighter> all = new ArrayList<>();
    /** A side as those on it have it, whose enemy is everyone who is on another. */
    private final Map<Integer, Army> sides = new HashMap<>();
    private final Melee melee;
    private final Footwork feet;
    private final Map<Fighter, Integer> landsOn = new HashMap<>();
    private int now;

    public Bout(double wide, double deep, long seed) {
        this.wide = wide;
        this.deep = deep;
        melee = new Melee(Melee.Pace.BOUT, new SplittableRandom(seed ^ 0x3e1ee));
        feet = new Footwork(this, new SplittableRandom(seed ^ 0xf007));
    }

    /** Whether a spot is past the edge of the ring. */
    boolean outside(double x, double z) {
        return (x / wide) * (x / wide) + (z / deep) * (z / deep) > 1;
    }

    /** The way straight out over the edge nearest to a spot. */
    double[] outward(double x, double z) {
        double nx = x / (wide * wide), nz = z / (deep * deep), l = Math.max(1e-9, Math.hypot(nx, nz));
        return new double[] {nx / l, nz / l};
    }

    public int now() {
        return now;
    }

    public List<Fighter> fighters() {
        return all;
    }

    /**
     * Somebody comes in.
     *
     * @param side  who is on the same one doesn't fight each other
     * @param tier  how well they fight, 1 to 6: see {@link Skill}
     * @param knows the kinds of blow their body can make
     * @param arms  what they fight with: {@code body} is without it
     */
    public Fighter add(int side, int tier, Battle.Body body, Set<BlowKind> knows, Arms arms) {
        Army a = sides.get(side);
        if (a == null) {
            sides.put(side, a = new Army(side, null, false, null, false));
            a.enemy = new Army(-1, null, false, null, false);
            for (Fighter f : all) a.enemy.fighters.add(f);
        }
        Fighter f = new Fighter(all.size(), a, null, tier, body.health(), body.damage(), body.speed(), body.reach() + arms.reach(), body.wide(), body.deep());
        Set<BlowKind> can = EnumSet.of(BlowKind.QUICK);
        can.addAll(knows);
        can.remove(BlowKind.HOLD); // it is for a friend to strike, and there may be none
        f.knows = can;
        f.arms = arms;
        f.hand = all.size() % 2 == 0 ? 1 : -1;
        a.fighters.add(f);
        for (Army o : sides.values()) if (o != a) o.enemy.fighters.add(f);
        all.add(f);
        return f;
    }

    /** Whether two are on different sides. */
    public static boolean foes(Fighter a, Fighter b) {
        return a.army != b.army;
    }

    /** One tick: afterwards everyone who is up says what they want. */
    public void tick() {
        now++;
        if (now % 5 == 1) {
            for (Fighter f : all) f.foes = 0;
            for (Fighter f : all) if (f.up() && f.foe != null) f.foe.foes++;
        }
        feet.turns(now);
        for (Fighter f : all) if (f.up() && !f.played) {
            feet.tick(f, now);
            boolean wound = f.landsAt >= 0;
            if (f.waiting) f.readyAt = Math.max(f.readyAt, now + 1);
            melee.tick(f, now);
            if (!wound && f.landsAt >= 0) shows(f);
            if (f.lands) f.turnBlows++;
        }
        for (Fighter f : all) if (f.up() && f.played) melee.hand(f, now);
        List<Fighter> up = new ArrayList<>(all.size());
        for (Fighter f : all) {
            f.pushX = f.pushZ = 0;
            if (f.up()) up.add(f);
        }
        Battle.apart(up);
    }

    /** A blow at a player is wound up for long enough to be answered, and not in the same moment as another's. */
    private void shows(Fighter f) {
        if (f.foe == null || !f.foe.played) return;
        int at = Math.max(f.landsAt, now + (f.tier <= 3 ? SHOWN : SHOWN_BETTER));
        at = Math.max(at, landsOn.getOrDefault(f.foe, -APART) + APART);
        f.landsAt = at;
        landsOn.put(f.foe, at);
    }

    /** See {@link Battle#land}. */
    public Battle.Blow land(Fighter by) {
        return melee.land(by, by.foe, now);
    }

    /** See {@link Battle#swept}. */
    public List<Fighter> swept(Fighter by) {
        return by.blow == BlowKind.SWEEP && by.foe != null ? melee.arc(by, by.foe, Melee.SWEPT - 1) : List.of();
    }

    /** See {@link Battle#sweeps}. */
    public Battle.Blow sweeps(Fighter by, Fighter to) {
        return melee.sweeps(by, to, now);
    }

    /** See {@link Battle#played}. */
    public Battle.Blow played(Fighter by, Fighter to) {
        return melee.played(by, to, now);
    }

    /** See {@link Battle#mayStrike}. */
    public boolean mayStrike(Fighter player) {
        return now <= player.turnedAt || now >= player.turnedAt + Melee.TURNED;
    }

    /** See {@link Battle#foiled}. */
    public void foiled(Fighter by) {
        melee.open(by, now);
    }

    /** Whether a player holds a brace up now, and to which side if it is to one: whoever strikes at them goes by that. */
    public void guarding(Fighter player, boolean braces, Side side) {
        player.guardSide = side;
        if (!braces) return;
        if (!player.guards(now)) player.guardFrom = now;
        player.guardUntil = now + 2;
    }

    /** A player stopped its blow: at the last moment, or on their guard. A thrust that was stopped is stuck for longer. */
    public void stopped(Fighter by, boolean inTime) {
        by.openUntil = now + Math.max(inTime ? Melee.IN_TIME : Melee.ON_GUARD, by.arms.wards() ? Melee.STUCK : 0);
    }

    /** Whether its blow, which lands now, meets one from the same side that a player has let go, so that neither gets through. */
    public boolean crossed(Fighter by, Fighter player) {
        return melee.crossed(by, player, now);
    }

    /** Someone was hit for so much of their health. */
    public void struck(Fighter by, Fighter to, double damage) {
        to.by = by;
        melee.felt(by, to, damage, now);
    }

    /** Someone yields, or is gone: they are out of it. */
    public void out(Fighter f) {
        if (!f.up()) return;
        f.fallen = true;
        f.own.away();
        f.lands = false;
        f.landsAt = -1;
        f.foe = null;
    }
}
