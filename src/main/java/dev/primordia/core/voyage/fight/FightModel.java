package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.ShipClass;

import java.util.List;

/**
 * A plain model of a ship fight, to hold the boarding design's bands (4.6 and 4.7): how long a party of AI ships takes
 * an average pilot, and how much of the pilot's hull is left. Pure, in expected values.
 *
 * <p>The pilot flies a ship of the party's class with a plain loadout, a Pulse cannon and a Ward shield, and keeps each
 * kind under fire for its share of the time ({@link #onTarget}). They bring the ships down one at a time, in the order
 * given (escorts and fighters first). Every AI ship still flying fires at its own rate and accuracy. Shields take hits
 * first, at the weapon's rate against shields, and a fight is too busy for either side's to refill.
 */
public final class FightModel {
    private FightModel() {}

    /** The design's bands, in seconds, and the share of hull an average pilot ends a fight with. */
    public record Band(String name, ShipClass playerClass, List<ShipKind> party, int least, int most) {}

    public static final List<Band> BANDS = List.of(
            new Band("fighter pair", ShipClass.A, List.of(ShipKind.FIGHTER, ShipKind.FIGHTER), 40, 70),
            new Band("merchant and two interceptors", ShipClass.B, List.of(ShipKind.INTERCEPTOR, ShipKind.INTERCEPTOR, ShipKind.MERCHANT), 60, 100),
            new Band("gunship party", ShipClass.B, List.of(ShipKind.FIGHTER, ShipKind.FIGHTER, ShipKind.GUNSHIP), 120, 180),
            new Band("flagship party", ShipClass.C, List.of(ShipKind.GUNSHIP, ShipKind.FLAGSHIP), 240, 300));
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

    /** A Ward shield's share of the hull. */
    public static final int PLAYER_WARD = 50;

    /** Seconds the pilot takes to bring one ship down. */
    public static double secondsToDown(NpcShip s, int step) {
        BeltRules.Tool gun = BeltRules.tool(ShipPart.PULSE_CANNON);
        Combat.Kind k = Combat.kind(ShipPart.PULSE_CANNON);
        double raw = s.shieldAt(step) / k.vsShield + s.hullAt(step) / k.vsHull; // the cannon's damage it takes, all told
        double shots = raw / gun.damage();
        return shots * gun.cooldown() / 20.0 / onTarget(s.kind());
    }

    /** What one AI ship deals a second, before the player's shield and hull. */
    public static double perSecond(NpcShip s) {
        return s.damage() * s.accuracy() * 20.0 / s.fireTicks();
    }

    /** One fight's outcome: how long, and the share of the pilot's hull left. */
    public record Outcome(double seconds, double hullLeft) {}

    public static Outcome fight(List<NpcShip> party, ShipClass playerClass, int step) {
        Combat.Kind k = Combat.kind(ShipPart.PULSE_CANNON); // AI ships fire pulses (VoidRules' Corsair pulse)
        double hull = playerHull(playerClass), pool = Combat.capacity(PLAYER_WARD, (float) hull), seconds = 0;
        for (int i = 0; i < party.size(); i++) {
            double t = secondsToDown(party.get(i), step), raw = 0;
            for (int j = i; j < party.size(); j++) raw += perSecond(party.get(j)) * t;
            seconds += t;
            double onPool = raw * k.vsShield;
            if (onPool <= pool) pool -= onPool;
            else {
                hull -= (onPool - pool) / k.vsShield * k.vsHull;
                pool = 0;
            }
        }
        return new Outcome(seconds, Math.max(0, hull) / playerHull(playerClass));
    }

    /** A band's fight, with the kinds' data. */
    public static Outcome fight(Band b) {
        return fight(b.party().stream().map(NpcShips::of).toList(), b.playerClass(), 1);
    }

    /** A Corsair met today (a fighter at the ring's step) against a Dart: for the docs and the jobs' pay. */
    public static double corsairSeconds(int ring) {
        return secondsToDown(NpcShips.of(ShipKind.FIGHTER), ring);
    }
}
