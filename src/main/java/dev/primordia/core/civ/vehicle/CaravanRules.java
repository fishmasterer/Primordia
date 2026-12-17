package dev.primordia.core.civ.vehicle;

/**
 * Crewed vehicle routes (caravan-design.md): a cargo vehicle you have driven to a city knows the road. Parked at your
 * Market, its crew runs it each dawn, carrying crates from its hold on top of what the road's grade allows.
 */
public final class CaravanRules {
    private CaravanRules() {}

    /** A vehicle parks this close to a finished Market plot's centre to be crewed. */
    public static final int PARK = 8;
    /** Cargo at or above this is a big hauler (a wagon or barge with a crate): two extra crates a day. */
    public static final int BIG = 24;

    /**
     * Extra crew deliveries a day a parked vehicle adds to its route: none unless it is a cargo vehicle (fitted with a
     * cargo crate, which also caps its speed), 1 for a cart or skiff, 2 for a wagon or barge.
     */
    public static int extra(int cargo, boolean crate) {
        if (!crate || cargo <= 0) return 0;
        return cargo >= BIG ? 2 : 1;
    }
}
