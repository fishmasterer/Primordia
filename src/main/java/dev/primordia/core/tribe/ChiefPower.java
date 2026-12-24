package dev.primordia.core.tribe;

import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;

import java.util.Locale;
import java.util.Optional;

/**
 * The chief's two powers in the Tribe stage, from what they were before it, as in Spore: one from how they ate in the
 * Tide Pool, one from how they played the Creature stage. Each is used from the order wheel, once a day. What each one
 * does in the world is in {@code neoforge.tribe.ChiefPowers}; the numbers here are ours.
 */
public enum ChiefPower {
    /** Grazer: crops, berries and vines round the Totem ripen at once. */
    RIPENING_RAIN(Kind.DIET),
    /** Forager: the sea throws fish ashore, and food goes into the store. */
    SEAS_BOUNTY(Kind.DIET),
    /** Stalker: a hidden snare holds and hurts the wild creatures that step into it. */
    PIT_SNARE(Kind.DIET),
    /** Kindred: fireworks over a rival's Totem warm them to the tribe. */
    SKY_BLOSSOMS(Kind.PATH),
    /** Adaptive: wild creatures near the chief help for a while. */
    WILD_KIN(Kind.PATH),
    /** Hunter: fire on a rival's camp and its Totem. */
    EMBER_POTS(Kind.PATH);

    /** Which of the two a power is; each kind has its own once a day. */
    public enum Kind { DIET, PATH }

    /** How far from the Totem the chief may be to call the rain or the sea; and to lay a snare. */
    public static final int HOME_RANGE = 48, SNARE_HOME_RANGE = 128;
    /** The rain and the sea reach this far round the Totem, and this far up and down. */
    public static final int LAND_RANGE = 24, LAND_HEIGHT = 8;
    public static final int RAIN_PLANTS = 32, RAIN_TICKS = 200;
    /** Water sources open to the sky the sea needs, the fish it throws and the food it brings. */
    public static final int SEA_WATER = 12, SEA_FISH = 8, SEA_FOOD = 40;
    public static final int SNARE_RADIUS = 6, SNARE_TICKS = 1200, SNARE_CATCH = 6, SNARE_HOLD_TICKS = 160;
    public static final float SNARE_DAMAGE = 40;
    public static final int BLOSSOM_RANGE = 16, BLOSSOM_METER = 20;
    public static final int KIN_RANGE = 32, KIN_COUNT = 4, KIN_TICKS = 1800;
    public static final int EMBER_REACH = 16, EMBER_RADIUS = 8, EMBER_BURN_SECONDS = 5;
    public static final float EMBER_DAMAGE = 12, EMBER_CHIEF_DAMAGE = 6;
    /** What a rival's Totem takes of its {@link TribeCombatRules#CHOP_HP}, the food its store loses, and how badly it takes it. */
    public static final int EMBER_TOTEM = 8, EMBER_FOOD = 20, EMBER_METER = -10;

    public final Kind kind;

    ChiefPower(Kind kind) { this.kind = kind; }

    /** The end of its lang keys ({@code primordia.ui.chief_power.<id>}), and what the client is sent. */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<ChiefPower> byId(String id) {
        for (ChiefPower p : values()) if (p.id().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    /**
     * The diet power: the chief's own Tide Pool mark. A chief that hatched on land, or from before marks were kept,
     * goes by what the tribe's body eats, so everyone has one.
     */
    public static ChiefPower diet(Optional<Mark> tidePool, Diet body) {
        Mark m = tidePool.orElse(Mark.LANDBORN);
        return switch (m) {
            case GRAZER -> RIPENING_RAIN;
            case STALKER -> PIT_SNARE;
            case FORAGER -> SEAS_BOUNTY;
            default -> switch (body) {
                case HERBIVORE -> RIPENING_RAIN;
                case CARNIVORE -> PIT_SNARE;
                default -> SEAS_BOUNTY;
            };
        };
    }

    /** The path power, by the tribe's own copy of how its chief played. No style counts as Adaptive. */
    public static ChiefPower path(Style style) {
        return switch (style) {
            case KINDRED -> SKY_BLOSSOMS;
            case HUNTER -> EMBER_POTS;
            default -> WILD_KIN;
        };
    }

    /** The days a player last used each kind. It is the player's, not the tribe's: founding again refreshes nothing. */
    public record Used(long dietDay, long pathDay) {
        public static final Used NEVER = new Used(-1, -1);

        public boolean mayUse(Kind kind, long day) { return (kind == Kind.DIET ? dietDay : pathDay) != day; }

        public Used used(Kind kind, long day) {
            return kind == Kind.DIET ? new Used(day, pathDay) : new Used(dietDay, day);
        }
    }
}
