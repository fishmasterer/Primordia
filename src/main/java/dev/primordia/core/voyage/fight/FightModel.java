package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.ShipClass;

import java.util.List;

/**
 * A plain model of a ship fight, to hold the boarding design's bands (4.6 and 4.7): how long a party of AI ships takes
 * an average pilot, and how much of the pilot's hull is left. Pure, in expected values.
 *
 * <p>The pilot flies a ship of the party's class with a plain loadout, a Pulse cannon and a Ward shield, and keeps each
 * kind under fire for its share of the time ({@link #onTarget}). They bring the ships down one at a time, in the order
 * given (escorts and fighters first). Every AI ship still flying fires at its own rate and accuracy. Shields take hits
 * first, at the weapon's rate against shields. The pilot breaks away once for each full {@link #BREAK_EVERY} seconds
 * under fire, which costs {@link #BREAK_SECONDS} and fills their pool, as P4's refill allows (design 4.8).
 */
public final class FightModel {
    private FightModel() {}

    /**
     * The design's bands, in seconds, and the share of hull an average pilot ends a fight with. A pair of guns does twice
     * the damage, so it has a band of its own; heavy ships are tough enough that it doesn't halve what these fights were.
     */
    public record Band(String name, ShipClass playerClass, List<ShipKind> party, int least, int most, int pairLeast, int pairMost) {}

    public static final List<Band> BANDS = List.of(
            new Band("fighter pair", ShipClass.A, List.of(ShipKind.FIGHTER, ShipKind.FIGHTER), 40, 70, 25, 40),
            new Band("merchant and two interceptors", ShipClass.B, List.of(ShipKind.INTERCEPTOR, ShipKind.INTERCEPTOR, ShipKind.MERCHANT), 110, 160, 60, 90),
            new Band("gunship party", ShipClass.B, List.of(ShipKind.FIGHTER, ShipKind.FIGHTER, ShipKind.GUNSHIP), 120, 200, 80, 120),
            new Band("flagship party", ShipClass.C, List.of(ShipKind.GUNSHIP, ShipKind.FLAGSHIP), 240, 340, 140, 200));
    public static final double HULL_LEFT_LEAST = 0.4, HULL_LEFT_MOST = 0.7;

    /** The share of the time an average pilot keeps a ship of this kind under fire (design 4.7). */
    public static double onTarget(ShipKind k) {
        return switch (k) {
            case FIGHTER, RAIDER, INTERCEPTOR -> 0.40;
            case BOMBER, MERCHANT -> 0.65;
            case GUNSHIP -> 0.60;
            case FLAGSHIP -> 0.70;
        };
    }

    /** A plain player ship's hull by class: the Dart's, the Hauler's, the Ark's. */
    public static float playerHull(ShipClass c) {
        return switch (c) {
            case A -> 60;
            case B -> 90;
            case C -> 120;
        };
    }

    /** The pilot breaks away once each this many seconds under fire, which takes this long and fills their pool. */
    public static final int BREAK_EVERY = 60, BREAK_SECONDS = 10;
    /** A heavy ship's hit is at least this many times a fighter's (design 4.8). */
    public static final double GUNSHIP_HITS = 2, FLAGSHIP_HITS = 3;
    /** And it fires no faster than this, in ticks. */
    public static final int HEAVY_FIRE_TICKS = 100;

    /** A Ward shield's share of the hull. */
    public static final int PLAYER_WARD = 50;

    /** Seconds the pilot takes to bring one ship down with one gun. */
    public static double secondsToDown(NpcShip s, int step) {
        return secondsToDown(s, step, 1);
    }

    /** As above with this many guns that fire together: 1, or 2 for a pair. */
    public static double secondsToDown(NpcShip s, int step, int guns) {
        BeltRules.Tool gun = BeltRules.tool(ShipPart.PULSE_CANNON);
        Combat.Kind k = Combat.kind(ShipPart.PULSE_CANNON);
        double raw = s.shieldAt(step) / k.vsShield + s.hullAt(step) / k.vsHull; // the cannon's damage it takes, all told
        double shots = raw / (gun.damage() * guns);
        return shots * gun.cooldown() / 20.0 / onTarget(s.kind());
    }

    /** Stopping a ship takes between this many times and that many times as long as sinking it, with any plain set of guns. */
    public static final double STOPS_LEAST = 1.2, STOPS_MOST = 1.75;

    /**
     * Seconds the pilot takes to stop one ship: its shield down with a Pulse cannon or a pair, then aimed fire at its engines, with
     * this many Static lances beside it.
     */
    public static double secondsToStop(NpcShip s, int step, int guns, int lances) {
        return s.shieldAt(step) / Combat.kind(ShipPart.PULSE_CANNON).vsShield / (BeltRules.tool(ShipPart.PULSE_CANNON).damage() * guns)
                * BeltRules.tool(ShipPart.PULSE_CANNON).cooldown() / 20.0 / onTarget(s.kind()) + engineSeconds(s, step, guns, lances);
    }

    private static double engineSeconds(NpcShip s, int step, int guns, int lances) {
        return s.hullAt(step) * AimRules.ENGINE_TOUGHNESS / (aimedPerSecond(guns) + lances * AimRules.LANCE_STRAIN * 20.0 / BeltRules.tool(ShipPart.STATIC_LANCE).cooldown()) / onTarget(s.kind());
    }

    /** What a pilot's aimed cannons wear at the engines a second. */
    private static double aimedPerSecond(int guns) {
        BeltRules.Tool gun = BeltRules.tool(ShipPart.PULSE_CANNON);
        return gun.damage() * guns * Combat.kind(ShipPart.PULSE_CANNON).vsHull * 20.0 / AimRules.cooldown(gun.cooldown(), AimRules.Aim.ENGINES);
    }

    /** The share of its hull a ship has left once it is stopped so. */
    public static double hullStopped(NpcShip s, int step, int guns, int lances) {
        return 1 - engineSeconds(s, step, guns, lances) * onTarget(s.kind()) * aimedPerSecond(guns) * AimRules.HULL_SHARE / s.hullAt(step);
    }

    /**
     * Those aboard besides the pilot, as a fight has them.
     *
     * @param turrets plain turrets
     * @param gunner  the pips of the creature that fires them
     * @param engineer whether someone aboard is good enough for {@link Combat#calmSeconds}
     */
    public record Crew(int turrets, int gunner, boolean engineer) {
        /** The pilot by themselves. */
        public static final Crew ALONE = new Crew(0, 0, false);

        /** How many times what the pilot's guns do the ship does with these. */
        double fire(int guns) {
            if (turrets == 0 || gunner == 0) return 1;
            BeltRules.Tool gun = BeltRules.tool(ShipPart.PULSE_CANNON);
            return 1 + Combat.volley(turrets) / (Combat.TURRET_COOLDOWN * CrewWork.volley(gunner)) / (gun.damage() * guns / gun.cooldown());
        }

        /** The share of its pool a shield puts back a second in the lulls between hits, with this many a second coming in. */
        double refill(double hits) {
            return Combat.SHIELD_REFILL * Math.exp(-hits * Combat.calmSeconds(engineer));
        }
    }

    /** What one AI ship deals a second, before the player's shield and hull. */
    public static double perSecond(NpcShip s) {
        return s.damage() * s.accuracy() * 20.0 / s.fireTicks();
    }

    /**
     * One fight's outcome.
     *
     * @param seconds  seconds under fire
     * @param breaks   times the pilot broke away to fill their shield
     * @param hullLeft the share of the pilot's hull left
     */
    public record Outcome(double seconds, int breaks, double hullLeft) {
        /** The whole fight, breaks and all. */
        public double total() {
            return seconds + breaks * BREAK_SECONDS;
        }
    }

    public static Outcome fight(List<NpcShip> party, ShipClass playerClass, int step) {
        return fight(party, playerClass, step, 1);
    }

    /** @param guns 1, or 2 for a pilot with a pair */
    public static Outcome fight(List<NpcShip> party, ShipClass playerClass, int step, int guns) {
        return fight(party, playerClass, step, guns, null);
    }

    /**
     * As above with a crew, and with what the shield puts back in the lulls between hits, which the bands leave out (a null crew does
     * too). So a crewed ship is held only against another counted the same way.
     */
    public static Outcome fight(List<NpcShip> party, ShipClass playerClass, int step, int guns, Crew crew) {
        double whole = playerHull(playerClass);
        double[] down = new double[party.size()], fire = new double[party.size()], refill = new double[party.size()];
        double hits = 0;
        for (int i = down.length - 1; i >= 0; i--) {
            NpcShip s = party.get(i);
            down[i] = secondsToDown(s, step, guns) / (crew == null ? 1 : crew.fire(guns));
            fire[i] = perSecond(s);
            hits += s.accuracy() * 20 / s.fireTicks();
            refill[i] = crew == null ? 0 : crew.refill(hits);
        }
        After a = fight(down, fire, refill, whole, Combat.capacity(PLAYER_WARD, playerHull(playerClass)));
        return new Outcome(a.seconds(), a.breaks(), a.hull() / whole);
    }

    /** How a fight leaves any ship: seconds under fire, times it broke away, and its hull. */
    public record After(double seconds, int breaks, double hull) {}

    /**
     * One fight for any ship, whatever brings the foes down.
     *
     * @param down seconds until each foe is down, once those before it are
     * @param fire what each deals a second while it flies
     * @param hull the ship's hull when it begins
     * @param full what its shield's pool holds, 0 with none
     */
    public static After fight(double[] down, double[] fire, double hull, double full) {
        return fight(down, fire, new double[down.length], hull, full);
    }

    /** @param refill the share of the pool that comes back a second, while each foe is the one under fire */
    private static After fight(double[] down, double[] fire, double[] refill, double hull, double full) {
        Combat.Kind k = Combat.kind(ShipPart.PULSE_CANNON); // AI ships fire pulses (VoidRules' Corsair pulse)
        double pool = full, clock = 0, dt = 0.05;
        int breaks = 0;
        for (int i = 0; i < down.length; i++) {
            double t = down[i], perSecond = 0;
            for (int j = i; j < down.length; j++) perSecond += fire[j];
            for (double x = 0; x < t - 1e-9; ) {
                double step2 = Math.min(dt, t - x);
                x += step2;
                clock += step2;
                pool = Math.min(full, pool + full * refill[i] * step2);
                double onPool = perSecond * step2 * k.vsShield;
                if (onPool <= pool) pool -= onPool;
                else {
                    hull -= (onPool - pool) / k.vsShield * k.vsHull;
                    pool = 0;
                }
                boolean over = i == down.length - 1 && x >= t - 1e-9;
                if (!over && clock >= BREAK_EVERY * (breaks + 1)) {
                    breaks++;
                    pool = full;
                }
            }
        }
        return new After(clock, breaks, Math.max(0, hull));
    }

    /** A band's fight, with the kinds' data. */
    public static Outcome fight(Band b, int guns) {
        return fight(b.party().stream().map(NpcShips::of).toList(), b.playerClass(), 0, guns);
    }

    /** A Corsair (a fighter) at a strength step against a Dart: for the docs and the jobs' pay. */
    public static double corsairSeconds(int step) {
        return secondsToDown(NpcShips.of(ShipKind.FIGHTER), step);
    }
}
