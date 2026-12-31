package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.ship.Combat;

/**
 * Taking an empire's headquarters by force: first what guards it from outside, then its four great guns, then the
 * leader's hall on foot. The wall of a city is worn by bombs, and the shield of a station by any ship's weapon; a
 * station's guns can't be hurt while its shield holds. With the guard and all four guns gone the white flag goes up for
 * the town that did it, and whoever of that town stands in the leader's hall, with no guard left in it, for
 * {@link #HALL_SECONDS} has won. Left alone for {@link #MEND_SECONDS} everything mends. Pure, and never saved.
 *
 * <p>For many players: the fight is one town's at a time, the first to hurt the place, until it mends. How strong the
 * place is goes by where it is and by how many stars its empire holds, never by who comes.
 */
public final class HqFight {
    public static final int GUNS = 4, HALL_SECONDS = 10, MEND_SECONDS = 60;
    /** In blocks: how near its ground someone of the town must be for the white flag to stay up. */
    public static final double NEAR = 192;
    /** An empire that holds this many stars has guns twice as strong. */
    public static final int MANY_STARS = 3;

    /** A station's shield and one of its guns at strength step 0. A shield and four guns are as much as a flagship and a half. */
    public static final float SHIELD = 500, GUN = 250;
    /** Bombs that knock out one of a city's guns. */
    public static final int GUN_BOMBS = 2;
    /** What a station's gun does to a ship, how often it fires in ticks, how often it hits, how far it reaches, and how long it warns first. */
    public static final float GUN_DAMAGE = 8;
    public static final int GUN_EVERY = 100, GUN_WARNS = 160;
    public static final double GUN_HITS = 0.5, GUN_RANGE = 120;

    /** Bombs that bring a city's wall down: twice a walled city's at the least, and more in the outer rings. */
    public static int wall(int step) {
        return 24 + 4 * Math.max(0, step);
    }

    /** The longest a fight lasts before the white flag, and the longest the flag stays up, in seconds. */
    public static final int FIGHT_SECONDS = 1800, FLAG_SECONDS = 600;

    /** Bombs more, under the white flag, that destroy a city. */
    public static final int RAZES = 12;

    /** What a hit came to. */
    public enum Hit {
        /** The fight is another town's. */
        ANOTHERS,
        /** Its wall or shield is worn. */
        GUARD,
        /** Its wall or shield is down. */
        GUARD_DOWN,
        GUN,
        GUN_OUT,
        /** The white flag goes up. */
        FLAG,
        /** It has given up already. */
        UNDER_FLAG,
        DESTROYED
    }

    private final float guardMost, gunMost;
    private final float[] guns = new float[GUNS];
    private float guard;
    private String town = "";
    private boolean flag;
    private int over, hall, idle, hits, lasted;

    private HqFight(float guard, float gun) {
        guardMost = this.guard = guard;
        gunMost = gun;
        java.util.Arrays.fill(guns, gun);
    }

    public static HqFight city(int step, int stars) {
        return new HqFight(wall(step), GUN_BOMBS * (stars >= MANY_STARS ? 2 : 1));
    }

    public static HqFight station(int step, int stars) {
        float s = (float) NpcShip.strength(step);
        return new HqFight(SHIELD * s, GUN * s * (stars >= MANY_STARS ? 2 : 1));
    }

    /** The town whose fight it is, or empty. */
    public String town() {
        return town;
    }

    /** How often it has been hit. */
    public int hits() {
        return hits;
    }

    /** Whether its white flag is up, for {@link #town}. */
    public boolean flag() {
        return flag;
    }

    /** What is left of its wall or shield, 0 to 1. */
    public double guard() {
        return Math.max(0, guard / guardMost);
    }

    /** What is left of one of its guns, 0 to 1. */
    public double gun(int i) {
        return Math.max(0, guns[i] / gunMost);
    }

    public boolean stands(int i) {
        return i < 0 || i >= GUNS || guns[i] > 0;
    }

    public int gunsLeft() {
        int n = 0;
        for (float g : guns) if (g > 0) n++;
        return n;
    }

    /** How long somebody of the town has stood in the leader's hall, in seconds. */
    public int hall() {
        return hall;
    }

    private boolean anothers(String by) {
        if (!town.isEmpty() && !town.equals(by)) return true;
        town = by;
        idle = 0;
        hits++;
        return false;
    }

    private Hit after(Hit hit) {
        if (guard > 0 || gunsLeft() > 0) return hit;
        flag = true;
        lasted = 0;
        return Hit.FLAG;
    }

    /**
     * A bomb falls on a city.
     *
     * @param near the gun it fell by, or -1
     */
    public Hit bomb(String by, int near) {
        if (anothers(by)) return Hit.ANOTHERS;
        if (flag) return ++over >= RAZES ? Hit.DESTROYED : Hit.UNDER_FLAG;
        boolean held = guard > 0;
        guard = Math.max(0, guard - 1);
        Hit hit = guard > 0 ? Hit.GUARD : held ? Hit.GUARD_DOWN : Hit.GUARD;
        if (near >= 0 && guns[near] > 0) {
            guns[near] -= 1;
            hit = guns[near] > 0 ? Hit.GUN : Hit.GUN_OUT;
        }
        return after(hit);
    }

    /** A ship's weapon hits one of a station's guns: its shield takes it first, as a ship's does. */
    public Hit shot(String by, int gun, float amount, Combat.Kind kind) {
        if (anothers(by)) return Hit.ANOTHERS;
        if (flag) return Hit.UNDER_FLAG;
        if (guard > 0 && kind.vsShield <= 0) return Hit.GUARD; // a raised shield stops it
        Combat.Hit h = Combat.hit(amount, kind, guard);
        guard -= h.shield();
        if (h.broke()) guard = 0;
        boolean stood = guns[gun] > 0;
        guns[gun] -= h.hull();
        return after(stood && guns[gun] <= 0 ? Hit.GUN_OUT : h.broke() ? Hit.GUARD_DOWN : guard > 0 ? Hit.GUARD : Hit.GUN);
    }

    /**
     * A second goes by.
     *
     * @param near    whether anybody of the town is near
     * @param inHall  whether anybody of it stands in the leader's hall
     * @param guarded whether a guard stands there too
     * @return whether the headquarters is won
     */
    public boolean second(boolean near, boolean inHall, boolean guarded) {
        idle = flag && near ? 0 : idle + 1;
        lasted++;
        if (!flag) return false;
        if (inHall && !guarded) hall++;
        else if (!inHall) hall = 0;
        return hall >= HALL_SECONDS;
    }

    /** Whether it is as it was: it was left alone, or the fight went on so long that it only keeps other towns out. */
    public boolean mended() {
        return idle >= MEND_SECONDS || lasted >= (flag ? FLAG_SECONDS : FIGHT_SECONDS);
    }
}
