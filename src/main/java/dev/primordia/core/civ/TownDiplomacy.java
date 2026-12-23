package dev.primordia.core.civ;

import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Stance;

import java.util.Optional;

/**
 * Diplomacy between player towns (rival-multiplayer design, step 2). Two towns share the same meter and stance the
 * ledger keeps for any two sides; on top sit a lighter Rival step (one leader denounces the other, as Civ VI's
 * denunciation must stand before a formal war) and each town's Peaceful or Open setting (as Towny's peaceful towns,
 * immune to sieges). War (step 8) is behind the server's {@code townWar} switch; with it off, Rival is only a warning
 * and Open only a promise.
 */
public final class TownDiplomacy {
    private TownDiplomacy() {}

    /** Whether a town takes part in fighting between players. New towns start Peaceful. */
    public enum Mode {
        PEACEFUL("Peaceful", "Cannot be warred on, and cannot war."),
        OPEN("Open", "May be warred on by an Open town that has stood as its rival for a full day, and may war likewise.");

        public final String displayName, description;

        Mode(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }
    }

    /** Online days a Peaceful or Open switch takes, so it can't be used to dodge a war already coming. */
    public static final int MODE_DELAY_DAYS = 3;
    /** Online days after peace in which neither town can denounce the other. */
    public static final int TRUCE_DAYS = 3;
    /** Days a denunciation must stand before war. */
    public static final int RIVAL_BEFORE_WAR = 1;

    /** Meter changes between two towns. */
    public static final int FESTIVAL_GUEST = 5, RAID_HELP = 10, COURTED_CITY = -10;

    /** Why a leader can't switch Peaceful or Open now, or empty. */
    public static Optional<String> modeRefusal(Mode now, Optional<Mode> pending, Mode to, boolean rivals, Stance worst) {
        if (now == to && pending.isEmpty()) return Optional.of("Your town is " + to.displayName + " already.");
        if (pending.filter(to::equals).isPresent()) return Optional.of("Your town turns " + to.displayName + " soon already.");
        if (worst == Stance.WAR) return Optional.of("Not while your town is at war.");
        if (rivals) return Optional.of("Not while your town has a rival, or is one.");
        return Optional.empty();
    }

    /** The online day a switch asked for on {@code today} takes effect. */
    public static long modeTakesEffect(long today) {
        return today + MODE_DELAY_DAYS;
    }

    /** Why one leader can't denounce another town now, or empty. */
    public static Optional<String> denounceRefusal(boolean met, boolean already, Stance stance, boolean inTruce) {
        if (!met) return Optional.of("Meet that town first.");
        if (already) return Optional.of("You stand as their rival already.");
        if (stance == Stance.ALLIED) return Optional.of("End the alliance first.");
        if (stance == Stance.WAR) return Optional.of("You are at war already.");
        if (inTruce) return Optional.of("A truce holds between you for now.");
        return Optional.empty();
    }

    /** Why a leader can't offer (or accept) an alliance now, or empty. Both leaders must agree. */
    public static Optional<String> allianceRefusal(boolean met, Stance stance, int meter, boolean rivalsEitherWay) {
        if (!met) return Optional.of("Meet that town first.");
        if (stance == Stance.ALLIED) return Optional.of("You are allies already.");
        if (stance == Stance.WAR) return Optional.of("Make peace first.");
        if (rivalsEitherWay) return Optional.of("Withdraw the rivalry first.");
        if (meter < RelationRules.ALLY_MIN) return Optional.of("An alliance needs the meter at " + RelationRules.ALLY_MIN + " (it is " + meter + ").");
        return Optional.empty();
    }

    /** Whether a denunciation made on {@code since} stands long enough on {@code today} for war. */
    public static boolean rivalLongEnough(long since, long today) {
        return today - since >= RIVAL_BEFORE_WAR;
    }

    /** One word for how two towns stand, for lists. */
    public static String label(Stance stance, boolean weDenounced, boolean theyDenounced) {
        if (stance == Stance.ALLIED) return "Alliance";
        if (stance == Stance.WAR) return "At war";
        if (weDenounced && theyDenounced) return "Rivals";
        if (weDenounced) return "Your rival";
        if (theyDenounced) return "Calls you rival";
        return "Neutral";
    }

    // ---- war between towns (rival multiplayer design, step 8) ---------------------------------------------------

    /** What a war is for: the one thing a siege win can take. */
    public enum Aim {
        TRIBUTE("Tribute", "a fifth of the defender's ledger"),
        CITY("A won city", "one of the defender's won cities");

        public final String displayName, description;

        Aim(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }
    }

    /** A town may declare on a town at most this many levels below its own. */
    public static final int LEVEL_GAP = 1;
    /** A war with no siege for this many days ends by itself, and its attacker pays as if beaten off. */
    public static final int QUIET_WAR_DAYS = 5;

    /** Whether the attacker's level lets it declare on the defender. */
    public static boolean levelAllows(int attackerLevel, int defenderLevel) {
        return defenderLevel >= attackerLevel - LEVEL_GAP;
    }

    /**
     * Why one leader can't declare war now, or empty. The server's switch, met, not at war or allied already, no
     * truce, both towns Open, the attacker named the defender rival a full day ago, and the level rule.
     */
    public static Optional<String> warRefusal(boolean switchOn, boolean met, Stance stance, boolean inTruce, boolean bothOpen,
                                              Optional<Long> rivalSince, long today, int attackerLevel, int defenderLevel) {
        if (!switchOn) return Optional.of("War between towns is off on this server.");
        if (!met) return Optional.of("Meet that town first.");
        if (stance == Stance.WAR) return Optional.of("You are at war already.");
        if (stance == Stance.ALLIED) return Optional.of("End the alliance first.");
        if (inTruce) return Optional.of("A truce holds between you for now.");
        if (!bothOpen) return Optional.of("Both towns must be Open. A Peaceful town can't be at war.");
        if (rivalSince.isEmpty()) return Optional.of("Name them your rival first, and wait a day.");
        if (!rivalLongEnough(rivalSince.get(), today)) return Optional.of("They must stand as your rival for a full day first.");
        if (!levelAllows(attackerLevel, defenderLevel))
            return Optional.of("Their town is more than " + LEVEL_GAP + " level below yours. Pick on someone your own size.");
        return Optional.empty();
    }

    /** Whether a war whose last siege (or start) was on {@code last} has gone quiet long enough to end. */
    public static boolean quietEnough(long last, long today) {
        return today - last >= QUIET_WAR_DAYS;
    }

    /** The meter peace leaves: at least the peace floor. */
    public static int peaceMeter(int meter) {
        return Math.max(meter, RelationRules.PEACE_MIN);
    }
}
