package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.Roster;

import java.util.Optional;
import java.util.UUID;

/**
 * A party on the roads that is no player's (docs/roaming-parties.md): a rival city's lord with their troops, a band of robbers, a city's caravan and its guards, the cart of one of its tribes, or a city's patrol.
 * It is a place and a list of numbers; bodies walk for it only while somebody is near. It is never out without a
 * {@link Purpose}. Immutable; its rules are {@link RoamRules}.
 *
 * @param city   the city its lord serves; for a band, the city whose traders it is after
 * @param name   its lord's own name; for a band or a cart its tribe's; for deserters the city their lord served; empty for a caravan or a patrol
 * @param roster its troops, who are not of the city's garrison; a patrol's are, and go back to it
 * @param hx     where a band hides, with {@code hz}; a lord's is their city
 * @param food   dawns it can still feed its troops
 * @param setOut the server day it set out
 * @param inside the tick until which it is within a city's walls, where nobody sees it; 0 on the road
 * @param until  the tick a band gives up at the latest; 0 for a lord
 * @param loot   what a band took and carries, or what a tribe's cart brings: from the tribe, to the city
 * @param pack   what a lord has with them; nothing for the others
 */
public record Roamer(UUID id, Kind kind, UUID city, String name, Roster roster, Purpose purpose, String dim, double x, double z, double hx, double hz,
                     int food, long setOut, long inside, long until, Optional<Loot> loot, Pack pack) {
    /** Saved by name: add at the end, never rename. */
    public enum Kind { LORD, BAND, CARAVAN, /** Two of a city's tribe with their goods for it. */ CART, /** Troops of a beaten lord who ran: robbers, but better ones ({@link Deserters}). */ DESERTERS, /** Troops of a large city's garrison who keep the land round it. */ GUARDS }

    /** Why a party is on the road. Saved by name: add at the end, never rename. */
    public enum Goal {
        /** A lord walks a road of their city to its end, to be seen on it. */
        PATROL,
        /** A lord walks beside their city's traders on a road that had trouble. */
        ESCORT,
        /** A lord is after robbers that somebody saw. */
        HUNT,
        /** A lord stands at a city of their ruler's, or a tribe of one, that raiders are coming to. */
        DEFEND,
        /** A lord goes to a city of their ruler's for new troops. */
        RECRUIT,
        /** A lord goes to the nearest city of their ruler's for food. */
        SUPPLY,
        /** A lord has been out long enough and goes home to rest. */
        HOME,
        /** Robbers wait by a road for traders nobody guards. */
        LURK,
        /** Robbers go for the traders they saw. */
        AMBUSH,
        /** Robbers carry what they took back to where they hide. */
        CARRY,
        /** Robbers run from a lord, or a lord runs for home from an enemy lord who would beat them. */
        FLEE,
        /** A caravan goes to a city to trade. */
        TRADE,
        /** A lord goes to raid a tribe of a city, or a city without any, of a side theirs is at war with. */
        RAID,
        /** A lord goes to besiege such a city, or stands before it. */
        BESIEGE,
        /** A lord takes troops to a city of their ruler's that has too few. */
        GARRISON,
        /** A lord who gathers an army waits at a city of their own for those they called. */
        MUSTER,
        /** A lord called to an army goes to whoever gathers it. */
        FOLLOW,
        /** A tribe's cart brings its goods to the city it belongs to. */
        DELIVER;

        public static Optional<Goal> byId(String id) {
            for (Goal g : values()) if (g.name().equalsIgnoreCase(id)) return Optional.of(g);
            return Optional.empty();
        }
    }

    /**
     * What a party is about now, and where that takes it.
     *
     * @param target the city it goes to or whose traders it is with, or the party it is after or runs from
     * @param since  the tick it took this up
     */
    public record Purpose(Goal goal, UUID target, double x, double z, long since) {
        public Purpose to(double nx, double nz) {
            return new Purpose(goal, target, nx, nz, since);
        }

        public boolean same(Goal g, UUID t) {
            return goal == g && target.equals(t);
        }
    }

    /** Goods taken from traders: whose, for whom, and how many crates of what. */
    public record Loot(UUID from, UUID to, String item, int crates) {}

    /** Without a pack. */
    public Roamer(UUID id, Kind kind, UUID city, String name, Roster roster, Purpose purpose, String dim, double x, double z, double hx, double hz,
                  int food, long setOut, long inside, long until, Optional<Loot> loot) {
        this(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, food, setOut, inside, until, loot, Pack.NONE);
    }

    public Roamer {
        food = Math.max(0, food);
    }

    /** The same party, of a lord who goes by another id now. */
    public Roamer by(UUID now) {
        return new Roamer(id, kind, now, name, roster, purpose, dim, x, z, hx, hz, food, setOut, inside, until, loot, pack);
    }

    public Roamer at(double nx, double nz) {
        return nx == x && nz == z ? this : new Roamer(id, kind, city, name, roster, purpose, dim, nx, nz, hx, hz, food, setOut, inside, until, loot, pack);
    }

    public Roamer with(Purpose p) {
        return new Roamer(id, kind, city, name, roster, p, dim, x, z, hx, hz, food, setOut, inside, until, loot, pack);
    }

    public Roamer with(Roster r) {
        return new Roamer(id, kind, city, name, r, purpose, dim, x, z, hx, hz, food, setOut, inside, until, loot, pack);
    }

    /** As if it had set out on another day. */
    public Roamer withSetOut(long day) {
        return new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, food, day, inside, until, loot, pack);
    }

    public Roamer withFood(int dawns) {
        return new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, dawns, setOut, inside, until, loot, pack);
    }

    public Roamer withInside(long tick) {
        return new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, food, setOut, tick, until, loot, pack);
    }

    public Roamer with(Optional<Loot> l) {
        return new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, food, setOut, inside, until, l, pack);
    }

    public Roamer with(Pack p) {
        return new Roamer(id, kind, city, name, roster, purpose, dim, x, z, hx, hz, food, setOut, inside, until, loot, p);
    }

    public boolean lord() {
        return kind == Kind.LORD;
    }

    /** Robbers of any kind, deserters among them. */
    public boolean band() {
        return kind == Kind.BAND || kind == Kind.DESERTERS;
    }

    public boolean deserters() {
        return kind == Kind.DESERTERS;
    }

    public boolean caravan() {
        return kind == Kind.CARAVAN;
    }

    public boolean cart() {
        return kind == Kind.CART;
    }

    public boolean guards() {
        return kind == Kind.GUARDS;
    }

    public boolean inside(long now) {
        return inside > now;
    }

    public double from(double ox, double oz) {
        return Math.hypot(ox - x, oz - z);
    }
}
