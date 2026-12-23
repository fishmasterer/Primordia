package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.ShipClass;

import java.util.Locale;
import java.util.Optional;

/**
 * The kinds of ship a player meets that are not players' own, after Spore's {@code eUFOType}: its raid fighter,
 * raid bomber, raid pirate (our Raider), interceptor and merchant, and two of ours, the Gunship and the Flagship.
 * Great guns, passers-by, special ships and the lent ally ship are not here: they never drop money and are never
 * disabled, so they need no row. Brief W's data files ({@code ships/npc/<kind>.json}) name their kind by {@link #id}.
 */
public enum ShipKind {
    /** Spore's raid fighter: goes for ships first, in pairs. Corsairs met while flying are fighters. */
    FIGHTER(ShipClass.A),
    /** Spore's raid bomber: slow and tough, goes for buildings. */
    BOMBER(ShipClass.A),
    /** Spore's raid pirate: goes for the spice store and runs with it. */
    RAIDER(ShipClass.A),
    /** Spore's interceptor: rises from an empire's world to meet or escort a ship, by standing. */
    INTERCEPTOR(ShipClass.A),
    /** Spore's merchant: flies an empire's trade lane with its spice. */
    MERCHANT(ShipClass.B),
    /** Ours: the heavy of a Corsair or empire war party, with turrets. */
    GUNSHIP(ShipClass.B),
    /** Ours: a named Corsair captain's ship, or an empire's war leader. One a party at most. */
    FLAGSHIP(ShipClass.C);

    /** The class of ship it flies, which sizes its strongbox. */
    public final ShipClass shipClass;
    public final String id;

    ShipKind(ShipClass shipClass) {
        this.shipClass = shipClass;
        this.id = name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ShipKind> byId(String id) {
        for (ShipKind k : values()) if (k.id.equals(id)) return Optional.of(k);
        return Optional.empty();
    }
}
