package dev.primordia.core.arena;

import dev.primordia.core.arena.ArenaThing.Kind;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * What a kind of {@link ArenaThing} does (docs/arenas.md). Numbers have not been played with yet. {@link ArenaWorks} runs them.
 *
 * @param by     what sets it off
 * @param hits   how many times that takes
 * @param warn   ticks from then until it strikes, for everyone to see it and get away
 * @param act    ticks it goes on for once it has struck
 * @param rest   ticks until it can be used again, or {@link #ONCE}
 * @param shape  whom it takes
 * @param apex   what it takes from the apex, in percent of the health it has for one player
 * @param others what it takes from anybody else, in percent of their own health
 * @param daze   ticks the apex can do nothing after it
 * @param hold   ticks everybody it takes is held in place
 * @param push   how hard it throws them, in blocks a tick
 * @param zone   what it does to those who are in it, or null
 * @param when   when that is
 */
public record ThingRule(Set<Touch> by, int hits, int warn, int act, int rest, Shape shape, double apex, double others, int daze, int hold, double push, Zone zone, When when) {
    /** It is spent for good. */
    public static final int ONCE = -1;

    public enum Touch {
        /** A bite, a claw or a blow. */ STRUCK,
        /** Somebody's hand, or the use key. */ USED,
        /** Something thrown, spat or shot. */ SHOT,
        /** Somebody running into it at a charge. */ RAMMED,
        /** A roar, a stamp or a slam near by. */ SHAKEN,
        /** Fire. */ BURNT,
        /** Somebody stepping into it. */ ENTERED,
        /** Somebody as heavy as an apex stepping into it. */ WEIGHT
    }

    public enum Shape {
        /** Nobody. */ NONE,
        /** Everybody within its reach. */ ROUND,
        /** Everybody under it, down to the floor. */ UNDER,
        /** Everybody along its turn, as far as {@link ArenaWorks#LINE}. */ LINE,
        /** Only whoever set it off. */ WHO,
        /** Only whoever is nearest. */ NEAREST,
        /** Only the apex, near by. */ APEX,
        /** Only an apex that is under the ground, wherever it is. */ DUG_IN
    }

    /** What a place does to those who are in it. */
    public enum Zone {
        /** Thaws. */ WARM, /** Carries up. */ LIFT, /** Drags down. */ SINK, /** Carries along its turn. */ CARRY,
        /** Throws up. */ BOUNCE, /** Hides whoever crouches. */ HIDE, /** Puts out a fire. */ QUENCH, /** Keeps the heat off. */ COOL,
        /** Gives air. */ BREATHE, /** Keeps what digs from coming up. */ FLOOR, /** Burns. */ BURN, /** Heals the apex. */ HEAL,
        /** Draws the apex to it. */ LURE, /** Takes riders round. */ RIDE, /** Gives the apex speed, and others water to wade in, deep only in the dips. */ FLOOD, /** Leaves no water to hide in. */ DRAIN
    }

    public enum When { /** Until it has been used up. */ READY, /** Only while it is acting. */ ACTING, /** From when it was used up. */ SPENT }

    private static final Map<Kind, ThingRule> ALL = new EnumMap<>(Kind.class);

    public static ThingRule of(Kind kind) { return ALL.get(kind); }

    /** Whether it comes by itself, over and over. */
    public boolean clock() { return by.isEmpty() && act > 0; }

    private static final class Make {
        private final Set<Touch> by = EnumSet.noneOf(Touch.class);
        private int hits = 1, warn, act, rest = ONCE, daze, hold;
        private Shape shape = Shape.NONE;
        private double apex, others, push;
        private Zone zone;
        private When when = When.READY;

        Make by(Touch... t) { by.addAll(Set.of(t)); return this; }
        Make hits(int n) { hits = n; return this; }
        Make time(int warn, int act, int rest) { this.warn = warn; this.act = act; this.rest = rest; return this; }
        Make takes(Shape s, double apex, double others) { shape = s; this.apex = apex; this.others = others; return this; }
        Make daze(int t) { daze = t; return this; }
        Make hold(int t) { hold = t; return this; }
        Make push(double p) { push = p; return this; }
        Make zone(Zone z, When w) { zone = z; when = w; return this; }
        void is(Kind k) { ALL.put(k, new ThingRule(Set.copyOf(by), hits, warn, act, rest, shape, apex, others, daze, hold, push, zone, when)); }
    }

    private static Make make() { return new Make(); }

    private static Make place(Zone z) { return make().zone(z, When.READY); }

    static {
        // The Strangler Grove
        make().by(Touch.STRUCK, Touch.SHOT, Touch.RAMMED).time(10, 0, 900).takes(Shape.LINE, 8, 30).daze(20).push(1.1).is(Kind.LOG);
        make().by(Touch.ENTERED).time(7, 0, 400).takes(Shape.ROUND, 4, 15).hold(40).is(Kind.SNAPJAW);
        // The Breaking Lake
        make().by(Touch.SHAKEN, Touch.RAMMED).time(14, 0, 1200).takes(Shape.ROUND, 6, 12).daze(40).is(Kind.THIN_ICE);
        make().by(Touch.SHAKEN, Touch.STRUCK, Touch.SHOT).time(25, 0, ONCE).takes(Shape.UNDER, 8, 30).hold(30).is(Kind.SHELF);
        make().by(Touch.STRUCK, Touch.SHOT, Touch.RAMMED).hits(2).time(16, 0, ONCE).takes(Shape.ROUND, 6, 15).daze(60).is(Kind.PILLAR);
        place(Zone.WARM).is(Kind.HOT_POOL);
        // The Hanging Dark
        make().by(Touch.SHOT, Touch.SHAKEN).time(16, 0, ONCE).takes(Shape.UNDER, 8, 30).daze(25).is(Kind.TOOTH);
        make().by(Touch.STRUCK, Touch.SHOT, Touch.RAMMED).time(4, 0, 700).takes(Shape.APEX, 2, 0).daze(60).is(Kind.CRYSTAL);
        place(Zone.LIFT).is(Kind.WIND);
        // The Broken Ship
        make().time(120, 500, 1100).zone(Zone.FLOOD, When.ACTING).is(Kind.TIDE);
        make().by(Touch.USED, Touch.BURNT).time(40, 0, 900).takes(Shape.LINE, 10, 40).daze(20).push(1.4).is(Kind.CANNON);
        make().by(Touch.STRUCK, Touch.RAMMED, Touch.SHOT, Touch.BURNT).time(25, 0, ONCE).takes(Shape.ROUND, 8, 35).push(1).is(Kind.BARREL);
        make().by(Touch.STRUCK, Touch.RAMMED).hits(3).time(30, 0, ONCE).takes(Shape.LINE, 10, 35).daze(40).is(Kind.MAST);
        // The Shaking Mesa
        make().by(Touch.RAMMED).time(12, 0, ONCE).takes(Shape.ROUND, 8, 25).daze(50).is(Kind.STACK);
        make().by(Touch.STRUCK, Touch.RAMMED, Touch.SHAKEN).time(15, 0, ONCE).takes(Shape.LINE, 8, 30).push(0.8).is(Kind.BOULDER);
        make().by(Touch.USED).time(10, 240, 100).zone(Zone.RIDE, When.ACTING).is(Kind.CART);
        // The Buried Temple
        place(Zone.FLOOR).is(Kind.STONE_FLOOR);
        make().by(Touch.USED, Touch.STRUCK, Touch.SHOT).time(6, 0, 700).takes(Shape.DUG_IN, 6, 0).daze(60).is(Kind.GONG);
        place(Zone.SINK).is(Kind.QUICKSAND);
        // The Old Wood
        make().by(Touch.STRUCK, Touch.RAMMED).hits(3).time(0, 0, 800).takes(Shape.WHO, 5, 0).daze(40).is(Kind.ROOT_WALL);
        make().by(Touch.SHOT, Touch.STRUCK, Touch.SHAKEN).time(20, 0, ONCE).takes(Shape.NEAREST, 6, 18).is(Kind.HIVE);
        place(Zone.BOUNCE).is(Kind.MUSHROOM);
        make().by(Touch.STRUCK, Touch.SHOT, Touch.RAMMED).hits(12).time(0, 0, ONCE).takes(Shape.APEX, 0, 0).daze(60).zone(Zone.HEAL, When.READY).is(Kind.HEART_ROOT);
        // The Endless Field
        place(Zone.HIDE).is(Kind.WHEAT);
        make().by(Touch.USED, Touch.STRUCK, Touch.SHOT).time(8, 160, 900).zone(Zone.LURE, When.ACTING).is(Kind.SCARECROW);
        make().by(Touch.WEIGHT, Touch.RAMMED).time(0, 0, 300).takes(Shape.APEX, 6, 0).daze(25).push(1).zone(Zone.RIDE, When.READY).is(Kind.WINDMILL);
        make().by(Touch.STRUCK, Touch.RAMMED).time(8, 0, 600).takes(Shape.LINE, 5, 15).push(0.8).is(Kind.BALE);
        // The Drowned Hollow
        make().by(Touch.WEIGHT).time(10, 0, 240).takes(Shape.ROUND, 2, 0).daze(30).is(Kind.LILY_PAD);
        make().by(Touch.BURNT, Touch.STRUCK, Touch.SHOT).time(10, 0, 500).takes(Shape.ROUND, 8, 30).push(1).zone(Zone.LIFT, When.READY).is(Kind.GAS);
        make().by(Touch.USED, Touch.RAMMED).time(40, 0, ONCE).takes(Shape.APEX, 0, 0).zone(Zone.DRAIN, When.SPENT).is(Kind.DAM);
        // The Burning Savanna
        make().by(Touch.BURNT, Touch.USED).time(15, 120, ONCE).zone(Zone.BURN, When.ACTING).is(Kind.DRY_GRASS);
        place(Zone.QUENCH).is(Kind.WATERHOLE);
        place(Zone.COOL).is(Kind.SHADE);
        // The Falling Mountain
        make().by(Touch.RAMMED).time(0, 0, 120).takes(Shape.WHO, 6, 5).daze(60).is(Kind.FIN);
        make().by(Touch.ENTERED, Touch.SHAKEN).time(15, 40, 200).zone(Zone.CARRY, When.ACTING).is(Kind.SCREE);
        make().by(Touch.STRUCK, Touch.SHOT, Touch.RAMMED).time(15, 0, ONCE).takes(Shape.LINE, 10, 35).daze(20).push(1).is(Kind.PEN);
        make().by(Touch.WEIGHT, Touch.STRUCK, Touch.SHOT).hits(2).time(12, 0, ONCE).takes(Shape.ROUND, 8, 15).daze(40).is(Kind.BRIDGE);
        // The Sunken City
        place(Zone.CARRY).is(Kind.CURRENT);
        place(Zone.BREATHE).is(Kind.AIR);
        make().by(Touch.ENTERED).time(8, 0, 400).takes(Shape.ROUND, 4, 12).hold(40).is(Kind.CLAM);
        make().by(Touch.RAMMED).time(14, 0, ONCE).takes(Shape.ROUND, 8, 25).daze(40).is(Kind.COLUMN);
    }
}
