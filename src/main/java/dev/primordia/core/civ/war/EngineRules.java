package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A city's own siege engines, and what knocks engines and vehicles out (boss fight design, "Vehicle sieges"). An
 * engine never works without its crew, warns before it hits, and is knocked out and repaired, never lost. Pure: times
 * are in ticks, places are offsets from the city's centre. Every number is a starting point.
 */
public final class EngineRules {
    private EngineRules() {}

    public enum Kind {
        /** On a gatehouse roof or a tower: one bolt at one vehicle. */
        BALLISTA("ballista", "Ballista", 24, 4 * 20, 20, 4, 0),
        /** On the ground behind the wall: a stone at a spot, over the wall. */
        WALL_CATAPULT("wall_catapult", "Wall Catapult", 32, 8 * 20, 40, 6, 2.5),
        /** On a gatehouse, worked by the ballista's crew there: fire on whoever works the shut gate below. */
        FIRE_POTS("fire_pots", "Fire Pots", 4, 8 * 20, 40, 6, 2.5);

        public final String id, title;
        /** Blocks it reaches (across), ticks between shots, ticks of warning before a shot goes. */
        public final int range, reload, warning;
        /** What a hit takes from a vehicle's hull, before plating. */
        public final double damage;
        /** How far from where it lands it hurts; 0 hits only what it was aimed at. */
        public final double splash;

        Kind(String id, String title, int range, int reload, int warning, double damage, double splash) {
            this.id = id;
            this.title = title;
            this.range = range;
            this.reload = reload;
            this.warning = warning;
            this.damage = damage;
            this.splash = splash;
        }
    }

    /** What a bolt, a stone and a pot do to someone on foot; a pot also sets them alight this many seconds. */
    public static final double BOLT_ON_FOOT = 3, STONE_ON_FOOT = 4, POT_ON_FOOT = 2;
    public static final int POT_BURNS = 3;
    /** A bolt that comes down within this of a vehicle's box hits it, so one at full speed on a road outruns it. */
    public static final double BOLT_NEAR = 0.5;

    public static double onFoot(Kind k) {
        return switch (k) {
            case BALLISTA -> BOLT_ON_FOOT;
            case WALL_CATAPULT -> STONE_ON_FOOT;
            case FIRE_POTS -> POT_ON_FOOT;
        };
    }

    /** Ticks a shot is in the air. */
    public static int flight(Kind k) {
        return switch (k) {
            case BALLISTA -> 8;
            case WALL_CATAPULT -> 20;
            case FIRE_POTS -> 10;
        };
    }

    /**
     * Ticks from the first warning to the shot leaving. A bolt follows its target for the whole warning; a stone or a
     * pot has its spot marked at the start of it and is in the air for the end of it.
     */
    public static int release(Kind k) {
        return k.splash > 0 ? k.warning - flight(k) : k.warning;
    }

    /** No more engines than this are busy with one person on foot at a time. */
    public static final int ON_ONE_PERSON = 2;

    /** Whether one more engine may aim at someone on foot that {@code busy} others are already busy with. */
    public static boolean mayAim(int busy) {
        return busy < ON_ONE_PERSON;
    }

    /** City engines shoot outward: only at what stands outside the wall ring (offsets from the centre). */
    public static boolean outside(double dx, double dz, int ring) {
        return Math.max(Math.abs(dx), Math.abs(dz)) >= ring;
    }

    // ---- how many ----------------------------------------------------------------------------------------------

    /** The engines of a kind a walled city of this size and trait has; a village has none. */
    public static int count(Kind kind, CitySize size, RivalTrait trait) {
        if (size == CitySize.VILLAGE) return 0;
        boolean city = size.atLeast(CitySize.CITY);
        int more = trait == RivalTrait.MARTIAL ? 1 : 0;
        return switch (kind) {
            case BALLISTA -> (city ? 4 : 2) + more;
            case WALL_CATAPULT -> (city ? 2 : 0) + more;
            case FIRE_POTS -> Math.min(4, (city ? 4 : 0) + more); // one over each gate at most
        };
    }

    /** The extra ballista a city rushes up between the declaration and the assault. */
    public static final int RUSHED = 1;

    /** Where an engine stands: its cell, and the gate it covers. */
    public record Place(Kind kind, SiegeRules.Gate gate, int dx, int dz) {
        /** What its state is saved under. */
        public String key() {
            return kind.id + "/" + dx + "/" + dz;
        }

        /** On a gatehouse roof rather than a tower or the ground. */
        public boolean onGatehouse() {
            return kind != Kind.WALL_CATAPULT && (dx == 0 || dz == 0 || kind == Kind.FIRE_POTS);
        }

        /** On the harbour's docks, outside the wall. */
        public boolean onDocks() {
            return Math.max(Math.abs(dx), Math.abs(dz)) > CityGrid.WALL;
        }
    }

    /** How far inside the wall ring a wall catapult stands, how far along from its gate, and how far aside pots hang. */
    public static final int BEHIND_WALL = 2, ASIDE = 9, POTS_ASIDE = 2;

    /**
     * Every engine a city has up, given which side the War Banner stands on: gatehouses first, the one nearest the
     * banner before the rest, then the corner towers by the same rule; catapults and pots at the nearest gates.
     */
    public static List<Place> places(CitySize size, RivalTrait trait, boolean rushed, double bannerDx, double bannerDz) {
        List<Place> out = new ArrayList<>();
        if (size == CitySize.VILLAGE) return out;
        int r = dev.primordia.core.civ.rival.RivalCityLayout.wallRing(size);
        List<SiegeRules.Gate> gates = new ArrayList<>(SiegeRules.Gate.of(size));
        gates.sort(Comparator.comparingDouble(g -> Math.hypot(g.dx * r - bannerDx, g.dz * r - bannerDz)));
        List<int[]> posts = new ArrayList<>();
        for (SiegeRules.Gate g : gates) posts.add(new int[]{g.dx * r, g.dz * r});
        List<int[]> corners = new ArrayList<>();
        for (int[] p : SiegeHooks.wallPosts(size)) if (size == CitySize.CASTLE ? p[1] == r && p[0] != 0 : Math.abs(p[0]) == r && Math.abs(p[1]) == r) corners.add(p); // a castle's on the side that is attacked
        corners.sort(Comparator.comparingDouble(p -> Math.hypot(p[0] - bannerDx, p[1] - bannerDz)));
        posts.addAll(corners);
        int ballistae = count(Kind.BALLISTA, size, trait) + (rushed ? RUSHED : 0);
        for (int i = 0; i < Math.min(ballistae, posts.size()); i++) {
            int[] p = posts.get(i);
            out.add(new Place(Kind.BALLISTA, SiegeRules.gateToward(p[0], p[1]), p[0], p[1]));
        }
        for (int i = 0; i < count(Kind.WALL_CATAPULT, size, trait); i++) {
            SiegeRules.Gate g = gates.get(i / 2 % gates.size());
            int in = r - BEHIND_WALL, side = i % 2 == 0 ? ASIDE : -ASIDE;
            out.add(new Place(Kind.WALL_CATAPULT, g, g.dx * in + (g.dx == 0 ? side : 0), g.dz * in + (g.dz == 0 ? side : 0)));
        }
        for (int i = 0; i < Math.min(gates.size(), count(Kind.FIRE_POTS, size, trait)); i++) {
            SiegeRules.Gate g = gates.get(i);
            out.add(new Place(Kind.FIRE_POTS, g, g.dx * r + (g.dx == 0 ? POTS_ASIDE : 0), g.dz * r + (g.dz == 0 ? POTS_ASIDE : 0)));
        }
        return out;
    }

    /** The ballistae on a harbour's docks, one either side of the way to its gate. */
    public static List<Place> docks(HarbourRules.Harbour h) {
        List<Place> out = new ArrayList<>();
        int r = CityGrid.WALL + h.docks();
        for (int i = 0; i < HarbourRules.BALLISTAE; i++) {
            int side = i % 2 == 0 ? -HarbourRules.ASIDE : HarbourRules.ASIDE;
            out.add(new Place(Kind.BALLISTA, h.gate(), h.gate().dx * r + (h.gate().dx == 0 ? side : 0), h.gate().dz * r + (h.gate().dz == 0 ? side : 0)));
        }
        return out;
    }

    /**
     * How many crew a city can put on its engines. They are its own people: the garrison's wall share first, then
     * citizens who are neither in the garrison nor kept for the militia. Nobody appears from nowhere.
     */
    public static int crews(int engines, int wallGuards, int citizens, int garrison) {
        int spare = Math.max(0, citizens - garrison - GuardRules.militia(garrison));
        return Math.max(0, Math.min(engines, wallGuards + spare));
    }

    // ---- knocked out and repaired ------------------------------------------------------------------------------

    /** A catapult hit silences an engine this long; this many knock it out. */
    public static final int SILENCE = GuardRules.DUCK_TICKS, HITS = 3;
    /** Before the assault (by day, in a war between towns) a crew mends a knocked-out engine in a minute, a Builder city's in half that. */
    public static final int REPAIR = 60 * 20;

    public static int repairTicks(RivalTrait trait) {
        return trait == RivalTrait.BUILDER ? REPAIR / 2 : REPAIR;
    }

    /** How an engine is: hits taken, when it speaks again, and how long its crew has mended it. */
    public record State(int hits, long silentUntil, int mended) {
        public static final State FRESH = new State(0, 0, 0);

        public boolean out() {
            return hits >= HITS;
        }

        public boolean ready(long now) {
            return !out() && now >= silentUntil;
        }

        /** A catapult hit. One on an engine already out undoes the mending so far. */
        public State hit(long now) {
            return new State(Math.min(HITS, hits + 1), now + SILENCE, 0);
        }

        /** {@code ticks} of its crew's work. Only by day, and not while stones are still landing on it. */
        public State mend(boolean byDay, long now, int ticks, RivalTrait trait) {
            if (!byDay || hits == 0 || now < silentUntil) return this;
            int done = mended + ticks;
            return done >= repairTicks(trait) ? FRESH : new State(hits, silentUntil, done);
        }
    }

    // ---- vehicles ----------------------------------------------------------------------------------------------

    /** Ticks a knocked-out vehicle lies where it fell, once the fighting there is over, before it is towed home. */
    public static final int TOW_AFTER = 10 * 20;

    /** What mending a knocked-out vehicle takes: a quarter of what it cost, each item rounded up. */
    public static Map<String, Integer> repairCost(VehicleDesign d) {
        Map<String, Integer> out = new LinkedHashMap<>();
        VehicleRules.cost(d).forEach((k, v) -> out.put(k, (v + 3) / 4));
        return out;
    }

    /** And how long: a quarter of what a siege camp takes to build it. */
    public static int vehicleRepairTicks(VehicleDesign d) {
        return VehicleRules.campTicks(d) / 4;
    }

    /** Seconds after its last hit before a damaged vehicle begins to mend at home. */
    public static final int MEND_AFTER = 10;

    /** A damaged vehicle's hull after a second at home. */
    public static float mended(float hull, float most) {
        return Math.min(most, hull + most / dev.primordia.core.civ.vehicle.FleetTuning.now().mendSeconds());
    }

    /**
     * Whether fire from above burns a vehicle: any plating turns it. (A ram takes the front mount itself, so a ram is
     * only ever plated on its sides.)
     */
    public static boolean burns(VehicleDesign d) {
        return d.parts().stream().noneMatch(p -> p.plating());
    }
}
