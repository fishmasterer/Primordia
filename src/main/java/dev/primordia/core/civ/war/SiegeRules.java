package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;

/**
 * The siege's meters (civilization-win-routes.md 4.3 and 4.4), the same for a siege on a rival city and a raid on
 * yours. Times are in ticks. Pure: each tick the mod side reports who stands where and these rules move the meters.
 */
public final class SiegeRules {
    private SiegeRules() {}

    public static final int SECOND = 20, MINUTE = 60 * SECOND;

    // ---- the gate -------------------------------------------------------------------------------------------------

    /** Ticks for attackers on foot at a gate to fill its meter: 2 minutes for a palisade, 4 for stone, however many. */
    public static int gateOnFoot(boolean stone) {
        return (stone ? 4 : 2) * MINUTE;
    }

    /** With a ram at the gate: 30 s for a palisade, 60 for stone (the vehicles' SiegeHooks give the same rate). */
    public static int gateWithRam(boolean stone) {
        return (stone ? 60 : 30) * SECOND;
    }

    /** Holding the winch inside the gate opens it in 10 s. */
    public static final int WINCH = 10 * SECOND;

    /**
     * One tick at a gate: the meter (0 to 1) rises at the faster of foot and ram while attackers work it; it doesn't
     * fall back (walls and gates never break, but nor does progress on them).
     */
    public static double gateTick(double meter, boolean stone, boolean attackersAtGate, boolean ram) {
        return gateTick(meter, stone, attackersAtGate, ram, 1);
    }

    /** {@link #gateTick} over {@code ticks} ticks at once. */
    public static double gateTick(double meter, boolean stone, boolean attackersAtGate, boolean ram, int ticks) {
        return gateTick(meter, stone, attackersAtGate, ram, ticks, 0);
    }

    /** As above, with a ram that is driven so much {@code harder}, as a share of what it does. */
    public static double gateTick(double meter, boolean stone, boolean attackersAtGate, boolean ram, int ticks, double harder) {
        if (!attackersAtGate && !ram) return meter;
        int full = ram ? gateWithRam(stone) : gateOnFoot(stone);
        return Math.min(1, meter + ticks * (ram ? 1 + harder : 1) / full);
    }

    // ---- the square -------------------------------------------------------------------------------------------------

    /**
     * Ticks of clean holding a siege needs: 90 s for a village, 2 minutes for a town, 2 and a half for a city. Half of
     * spec 4.4's times: with a gate to break, the garrison to beat and the chief after it, a night was too short
     * (playtest 23 Dec).
     */
    public static int hold(CitySize size) {
        return switch (size) {
            case VILLAGE -> 90 * SECOND;
            case TOWN -> 120 * SECOND;
            case CITY, GREAT_CITY, CAPITAL, CASTLE -> 150 * SECOND;
        };
    }

    /** A large body fills the meter this much faster (4.4, section 9.2). More attackers don't. */
    public static final double LARGE_BODY = 1.5;

    /**
     * One tick of the siege meter: fills while an attacker stands in the square and no defender does; pauses while a
     * defender is there; drains at the fill rate when no attacker is, unless a crewed catapult sees the square.
     */
    public static double meterTick(double meter, CitySize size, boolean attackerInSquare, boolean defenderInSquare,
                                   boolean largeBody, boolean catapultWatching) {
        return meterTick(meter, size, attackerInSquare, defenderInSquare, largeBody, catapultWatching, 1);
    }

    /** {@link #meterTick} over {@code ticks} ticks at once. */
    public static double meterTick(double meter, CitySize size, boolean attackerInSquare, boolean defenderInSquare,
                                   boolean largeBody, boolean catapultWatching, int ticks) {
        double rate = (double) ticks / hold(size);
        if (attackerInSquare && !defenderInSquare) return Math.min(1, meter + rate * (largeBody ? LARGE_BODY : 1));
        if (attackerInSquare) return meter;
        if (catapultWatching) return meter;
        return Math.max(0, meter - rate);
    }

    /** What the defence does as the meter passes its marks (4.5 steps 5 and 6). */
    public enum Beat { NONE, RALLY, CAPTAIN }

    public static Beat beat(double before, double after) {
        if (before < 1 && after >= 1) return Beat.CAPTAIN;
        if (before < 0.5 && after >= 0.5) return Beat.RALLY;
        return Beat.NONE;
    }

    /** The chief yields at a quarter health; then the bell rope is held 5 s. */
    public static final double CHIEF_YIELDS = 0.25;
    public static final int BELL_HOLD = 5 * SECOND;

    // ---- the night --------------------------------------------------------------------------------------------------

    /** A last stand that has begun goes on this long after dawn, so the clock can't take the chief from under a party that got that far. */
    public static final int OVERTIME = 5 * MINUTE;

    /** Whether dawn waits: the chief is out or has yielded, somebody of the party is still there, and there is time left. */
    public static boolean dawnWaits(Phase phase, boolean party, int overtime) {
        return (phase == Phase.CAPTAIN || phase == Phase.BELL) && party && overtime < OVERTIME;
    }

    /** If dawn comes first: half the meter is kept for the next night if the War Banner still stands, else nothing. */
    public static double kept(double meter, boolean bannerStands) {
        return bannerStands ? meter / 2 : 0;
    }

    /** A War Banner must stand this close to the gate (4.1). */
    public static final int BANNER_RANGE = 64;

    /** Relation changes on declaring: with the city, with every other rival, and its enemies' gain with you (4.1). */
    public static final int DECLARE_CITY = -40, DECLARE_PARTNERS = -20, DECLARE_ENEMIES = 15;

    /** The share of a city's stockpile the winner takes, the same share a lost raid costs (4.6, section 9.4). */
    public static final double LOOT = 0.2;

    public static long loot(long stock, boolean hermit) {
        return hermit ? 0 : (long) Math.floor(stock * LOOT);
    }

    /** Online days after any siege during which other cities send the besieger no visitors (4.6). */
    public static final int NO_VISITORS_DAYS = 3;
    /** Loyalty an Occupied city joins at (4.6). */
    public static final int OCCUPIED_JOINS_AT = 50;

    /** An attacker at least this tall counts as a large body (section 9.2). */
    public static final double LARGE_HEIGHT = 2.5;

    /** Online days an Occupied city works at half output (4.6). */
    public static final int UNREST_DAYS = 3;

    /**
     * A Builder city's old inner wall (city-design spec section 5) has gates of its own: the square's meter only rises
     * for attackers once one of them is open.
     */
    public static boolean innerHolds(RivalTrait trait, boolean walled, boolean anyInnerOpen) {
        return trait == RivalTrait.BUILDER && walled && !anyInnerOpen;
    }

    /** Attackers this close to a gate's outer face work it; this close to its winch or its lever, they work those. */
    public static final double AT_GATE = 4, AT_WINCH = 3, AT_BELL = 2.5;

    /** The stages of a siege. */
    public enum Phase {
        /** The banner stands: the besiegers are in camp until they sound the assault, or until dusk in a war between towns. */
        DECLARED,
        /** The assault, or the night: breach the gate and take the square. */
        OPEN,
        /** The meter is full: the chief stands by the bell with two honour guards. */
        CAPTAIN,
        /** The chief has yielded: hold the bell rope. */
        BELL
    }

    /** The four sides of a city, each with a gate where its avenue meets the wall. A castle has a gate on one of them ({@link #of(CitySize)}). */
    public enum Gate {
        NORTH(0, -1), SOUTH(0, 1), WEST(-1, 0), EAST(1, 0);

        public final int dx, dz;

        private static final java.util.List<Gate> ALL = java.util.List.of(values()), CASTLE = java.util.List.of(SOUTH);

        /** The gates a place of this size has: a castle has one, to the south. */
        public static java.util.List<Gate> of(CitySize size) {
            return size == CitySize.CASTLE ? CASTLE : ALL;
        }

        Gate(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        /** The gate a wall-ring cell of radius {@code ring} belongs to (gates are never on a corner). */
        public static Gate of(int dx, int dz, int ring) {
            if (dz == -ring) return NORTH;
            if (dz == ring) return SOUTH;
            return dx < 0 ? WEST : EAST;
        }

        /** The middle of the gateway, {@code out} blocks outside the ring (negative: inside). */
        public int[] face(int ring, int out) {
            return new int[]{dx * (ring + out), dz * (ring + out)};
        }

        /** This gate's number in {@link dev.primordia.core.civ.CityBuilder}'s order: 0 south, 1 east, 2 north, 3 west. */
        public int dir() {
            return switch (this) {
                case SOUTH -> 0;
                case EAST -> 1;
                case NORTH -> 2;
                case WEST -> 3;
            };
        }

        /** Where this gate's winch stands, inside the passage on the left as you face out (offset from the centre). */
        public int[] winch(int ring) {
            return dev.primordia.core.civ.CityBuilder.winch(dir(), ring);
        }

        /** Where this gate's portcullis lever is, in the room over the passage: x and z offsets, then its height. */
        public int[] lever(int ring) {
            return dev.primordia.core.civ.CityBuilder.lever(dir(), ring);
        }
    }

    /** Why a town may not declare on a city now, or empty. */
    public static java.util.Optional<String> declareRefusal(boolean inTown, boolean byDay, double fromGate, boolean holdsIt,
                                                            boolean heldByAnother, boolean alreadyBesieged, boolean castle) {
        String place = castle ? "castle" : "city";
        if (!inTown) return java.util.Optional.of("Only a town can declare a siege. Found or join one first.");
        if (holdsIt) return java.util.Optional.of("This " + place + " is already yours.");
        if (heldByAnother) return java.util.Optional.of("Another town holds this " + place + ". Only a war declared for it lets you besiege it.");
        if (alreadyBesieged) return java.util.Optional.of("This " + place + " is already under siege.");
        if (!byDay) return java.util.Optional.of("Plant a War Banner by day.");
        if (fromGate > BANNER_RANGE) return java.util.Optional.of("Plant the banner within " + BANNER_RANGE + " blocks of the " + place + "'s gate.");
        return java.util.Optional.empty();
    }

    /**
     * The guards who stand by whoever makes the last stand. In a castle more of them: it stands for Bannerlord's second fight, in the
     * lord's hall.
     */
    public static int honourGuards(boolean castle) {
        return castle ? 5 : 2;
    }

    /** The guards that fight: the garrison less one per 25 loyalty the town has there (4.5). */
    public static int defending(int garrison, int loyalty) {
        return Math.max(0, garrison - GuardRules.standingDown(loyalty, garrison));
    }

    // ---- the traits' defences (4.5) ----------------------------------------------------------------------------------

    /** A Merchant city hires this many more guards if it has the wealth, or a fifth of a large garrison, at this much each. */
    public static final int MERCHANT_HIRES = 2, HIRE_COST = 10;

    /** Guards a Merchant city can hire from its wealth. */
    public static int hires(long wealth, int garrison) {
        return (int) Math.min(Math.max(MERCHANT_HIRES, garrison / 5), Math.max(0, wealth) / HIRE_COST);
    }

    /** At half meter a Merchant city offers to pay you to leave: the same fifth of its wealth that winning would take. */
    public static long payoff(long wealth) {
        return loot(wealth, false);
    }

    /** A Devout city rings its second bell once, when the meter passes this: every downed guard gets up. */
    public static final double SECOND_BELL_AT = 0.75;

    public static boolean secondBell(double before, double after) {
        return before < SECOND_BELL_AT && after >= SECOND_BELL_AT;
    }

    /** A Martial city sallies as the siege opens: this many guards go for the War Banner; standing by it this long knocks it down. */
    public static final int SALLY = 2, SALLY_TICKS = 5 * SECOND;
    public static final double AT_BANNER = 2.5;

    /** The most companions a war party brings: 6 guards, 7 for a Martial town (4.2, 4.7). */
    public static int warParty(boolean martialTown) {
        return martialTown ? GuardRules.WAR_PARTY_MARTIAL : GuardRules.WAR_PARTY;
    }

    // ---- relief (win-routes 4.5; after Total War and Mount & Blade reinforcements) ----------------------------------------

    /** Relief reaches the besieged city's gate this long after its alarm. */
    public static final int RELIEF_DELAY = 4 * MINUTE;
    /** Allies within this many blocks of the besieged city send relief; never more than {@link #RELIEF_CAP} in all. */
    public static final int RELIEF_RANGE = 256, RELIEF_CAP = 6;

    /** Half an ally's guards come, at least one. */
    public static int relief(int allyGuards) {
        return allyGuards <= 0 ? 0 : Math.max(1, allyGuards / 2);
    }

    /**
     * Whether a neighbour counts as the besieged city's ally: its trade partner either way, the city that absorbed it
     * or one it absorbed, or a city of the same species.
     */
    public static boolean allied(boolean tradePartners, boolean absorbedEitherWay, boolean sameSpecies) {
        return tradePartners || absorbedEitherWay || sameSpecies;
    }

    /**
     * Whether an ally sends relief tonight: free (no town holds it), not under siege itself, not at peace with the
     * besiegers (a treaty, or the besiegers hold it), and with guards to spare.
     */
    public static boolean sends(boolean heldByATown, boolean besiegedItself, boolean treatyWithBesiegers, int guardsUp, double distance) {
        return !heldByATown && !besiegedItself && !treatyWithBesiegers && guardsUp > 0 && distance <= RELIEF_RANGE;
    }

    /** The gate an ally's relief comes to: the one facing it. */
    public static Gate gateToward(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? Gate.EAST : Gate.WEST;
        return dz >= 0 ? Gate.SOUTH : Gate.NORTH;
    }
}
