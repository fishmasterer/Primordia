package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Weight;
import dev.primordia.core.progress.StageGoals;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * How a boss fights harder as it is worn down. Giants have two phases and apexes three; each new one starts with a
 * roar that throws everyone back. An alpha has one, and calls its herd at half health. From its second phase an apex
 * chains two moves with one longer rest after them, and in its third it has a {@link Signature}. No wind-up ever gets
 * shorter. Pure rules; {@code neoforge.entity.BossPhase} and {@code BossBrain} run them.
 */
public final class BossPhases {
    private BossPhases() {}

    /** How a boss's fight is divided. */
    public enum Plan {
        /** The same from start to end. */
        PLAIN,
        /** One phase, and a call to the herd. */
        ALPHA, GIANT, APEX,
        /** The chief of a rival tribe: one phase, and a call to its guards ({@link ChampionRules}). */
        TRIBE_CHAMPION,
        /** The chief of a rival city: two phases, with chains in the second. */
        CITY_CHAMPION
    }

    /** Health at which a giant's second phase starts, and an apex's second and third. */
    public static final double GIANT_SECOND = 0.5, APEX_SECOND = 0.66, APEX_THIRD = 0.33;
    /** Health at which an alpha calls its herd, and how far off it is heard. */
    public static final double ALPHA_CALLS = 0.5, CALL_RANGE = 16;

    /** The phase a boss with this share of its health is in, from 1. */
    public static int phase(Plan plan, double health) {
        return switch (plan) {
            case GIANT -> health <= GIANT_SECOND ? 2 : 1;
            case CITY_CHAMPION -> health <= ChampionRules.CITY_SECOND ? 2 : 1;
            case APEX -> health <= APEX_THIRD ? 3 : health <= APEX_SECOND ? 2 : 1;
            default -> 1;
        };
    }

    // ---- the roar between phases ----------------------------------------------------------------------------

    /** Its wind-up (1.5 s), how far it carries past the body, and how far it throws whoever hears it, blocks. */
    public static final int ROAR_TELL_TICKS = 30;
    public static final double ROAR_REACH = 8, ROAR_PUSH = 6;
    /** The upward part of that throw, blocks per tick. */
    public static final double ROAR_LIFT = 0.3;

    // ---- a giant's second phase -----------------------------------------------------------------------------

    /** Its stomp lands a second ring this long after the first. */
    public static final int SECOND_RING_TICKS = 10;
    /** The earth it throws hits everyone this close to where it lands, blocks. */
    public static final double EARTH_RADIUS = 1.5;

    // ---- chains ---------------------------------------------------------------------------------------------

    /** A chain ends in the longer of its two rests, longer by half. */
    public static final double CHAIN_REST = 1.5;
    /** In its last phase an apex rests this share of the usual. */
    public static final double LAST_REST = 0.75;
    /** The shortest rest a heavy move can end in, which still counts as an opening. */
    public static final int SHORTEST_OPENING_TICKS = (int) Math.round(Weight.HEAVY.recovery * LAST_REST);

    public static boolean chains(Plan plan, int phase) { return (plan == Plan.APEX || plan == Plan.CITY_CHAMPION) && phase >= 2; }

    /**
     * How an apex fights beyond its strength. No wind-up is ever shorter for it.
     *
     * @param chain      how many moves it makes in a row at most
     * @param chainsFrom the phase it starts to
     * @param signsFrom  the phase it has its {@link Signature} from
     * @param rest       its rests, times the usual
     * @param holds      ticks it may hold a heavy swing back for, which catches whoever steps aside too early; 0 for never
     * @param comesOn    how fast it comes on after whoever backs away while it winds up a close blow ({@link #comesOn(Kind)}), blocks a tick; 0 for
     *                   one that stands where it is. A walk is {@link #WALK} and a sprint {@link #SPRINT}, and nobody sprints backwards
     */
    public record Temper(int chain, int chainsFrom, int signsFrom, double rest, int holds, double comesOn) {
        /** Every apex outside the arenas. */
        public static final Temper USUAL = new Temper(2, 2, 3, 1, 0, 0);
    }

    // ---- coming on ------------------------------------------------------------------------------------------

    /** How fast a player walks and sprints, blocks a tick. */
    public static final double WALK = 0.216, SPRINT = 0.281;
    /** It comes no nearer than this to the one it aims at, blocks between their bodies. */
    public static final double COMES_NEAR = 0.5;

    private static final java.util.Set<Kind> COMES_ON = java.util.EnumSet.of(Kind.SNAP, Kind.CRUNCH, Kind.BREAK_CRUNCH, Kind.SHOVE, Kind.GORE_SWEEP, Kind.DOUBLE_SWIPE,
            Kind.CLEAVE, Kind.HAMMER, Kind.WHIRL, Kind.SNARE, Kind.RAKE);

    /**
     * Whether an apex whose {@link Temper} says so comes on while it winds this up: a close blow whose warning stays with its body.
     * Until its aim locks it comes after the one it aims at, and from then on straight ahead, so a step aside still clears it
     * and a step back no longer does.
     */
    public static boolean comesOn(Kind k) { return COMES_ON.contains(k); }

    /** How far it comes on in one tick of such a wind-up, with {@code gap} blocks between it and the one it aims at. */
    public static double comesOn(Temper t, Kind k, double gap) { return comesOn(k) ? Math.max(0, Math.min(t.comesOn, gap - COMES_NEAR)) : 0; }

    /** One in so many of the swings it can hold back is held. */
    public static final int HOLDS_ONE_IN = 3;

    /** Whether a swing can be held back: a plain one of its body's parts, which anyone can brace against. */
    public static boolean holds(Kind k) { return k.weight != Weight.LIGHT && MoveRules.MELEE_PART_MOVES.contains(k) && !red(k); }

    /** Whether it goes straight on after {@code made} moves in a row. */
    public static boolean chains(Plan plan, int phase, Temper t, int made) {
        return plan == Plan.APEX ? phase >= t.chainsFrom && made < t.chain : made < 2 && chains(plan, phase);
    }

    /** As {@link #rest(Plan, int, int, boolean)}, for this temper. A rest that was an opening stays one. */
    public static int rest(Plan plan, int phase, Temper t, int rest, boolean chain) {
        int usual = rest(plan, phase, rest, chain);
        return plan != Plan.APEX ? usual : Math.max(Math.min(usual, SHORTEST_OPENING_TICKS), (int) Math.round(usual * t.rest));
    }

    /** Whether {@code second} may follow {@code first} in a chain: another move, and no second red one. */
    public static boolean follows(Kind first, Kind second) { return first != second && !(red(first) && red(second)); }

    /** Whether a move glints red: it can't be braced or parried. */
    public static boolean red(Kind k) { return !MoveRules.shape(k).blockable(); }

    /** Ticks an apex rests after a move, or after a chain whose longer rest is {@code rest}. */
    public static int rest(Plan plan, int phase, int rest, boolean chain) {
        return (int) Math.round(rest * (chain ? CHAIN_REST : 1) * (plan == Plan.APEX && phase >= 3 ? LAST_REST : 1));
    }

    // ---- signatures -----------------------------------------------------------------------------------------

    /** The least time between the starts of two signatures (15 s). */
    public static final int SIGNATURE_EVERY_TICKS = 300;
    /** The rest after one (2 s): always the same, however few of its moves it got to make. */
    public static final int SIGNATURE_REST_TICKS = 40;
    /** With its target further off than this it breaks off its signature, blocks. */
    public static final double SIGNATURE_RANGE = 24;

    /** An apex's own string of moves for its last phase. Each has its full wind-up and is aimed anew. */
    public enum Signature {
        /** Redcrag Ravager: up to three charges. A wall stuns it whichever it is making. */
        CHARGES(StageGoals.CHARGE_MAX, Kind.CHARGE, Kind.CHARGE, Kind.CHARGE),
        /** Vinefang Stalker: fades into the leaves, goes round you, and pounces twice out of them. */
        AMBUSH(ApexMoves.AMBUSH_FROM, Kind.FADE, Kind.POUNCE, Kind.POUNCE),
        /** Frostmane Colossus: calls down a blizzard, and slams twice inside it. */
        WHITEOUT(ApexMoves.AVALANCHE_REACH, Kind.WHITEOUT, Kind.AVALANCHE, Kind.AVALANCHE),
        /** Ashen Ribwalker: a howl that slows, then two gliding leaps. A hit in the air still brings it down. */
        DEATH_GLIDE(CreatureTactics.ROAR_RANGE, Kind.ROAR, Kind.POUNCE, Kind.POUNCE),
        /** Undertow: a pull that draws everyone in, then a bite. */
        PULL_BITE(WaterAndAir.PULL_REACH, Kind.PULL, Kind.SNAP),
        /** Tidecrown Elder: what the Old One did in the Tide Pool, one after another: it drinks the water in, sweeps its tail and comes. */
        OLD_TIDE(WaterAndAir.PULL_REACH, Kind.PULL, Kind.TAIL_WAVE, Kind.CHARGE),
        /** Highwing: three dives in a row, and then it lies worn out. An arch it hits ends it. */
        STORMCIRCLE(StageGoals.CHARGE_MAX, Kind.CHARGE, Kind.CHARGE, Kind.CHARGE),
        /** Stillwarden: its lantern goes dark, and flashes for each of the legs that come down, twice over. */
        LIGHTS_OUT(ApexMoves.STILT_RANGE, Kind.BLACKOUT, Kind.STILTS, Kind.STILTS),
        /** Cinderback: seals its vents and bursts, and lies open afterwards. */
        ERUPTION(ApexMoves.ERUPT_RINGS[2], Kind.ERUPT),
        /** Old Rime: its herd runs past in lanes, and then it does. */
        HERD_MEMORY(StageGoals.CHARGE_MAX, Kind.HERD, Kind.CHARGE),
        /** Gloamjaw: three lights in the dark, and it strikes from under the one that sways. */
        FALSE_LIGHTS(ApexMoves.LURE_REACH, Kind.FALSE_LIGHTS, Kind.HOOD),
        /** The Keeper: what Cinderback, the Stillwarden and Old Rime taught, one after another. */
        REFORGED(ApexMoves.CAP_RANGE, Kind.REFORGE, Kind.EMBERS, Kind.STILTS, Kind.HEAVY_STOMP),
        /** Dunesting Tyrant: the ground slides into its jaws, and its sting comes after whoever got away. */
        SINKHOLE(ApexMoves.SINK_REACH, Kind.SINKHOLE, Kind.CLAMP, Kind.STING),
        /** Rootcrown Hart: saplings that heal it, and roots and antlers to keep you off them. */
        OLD_GROWTH(ApexMoves.ROOT_REACH, Kind.OLD_GROWTH, Kind.ROOT_ROWS, Kind.TOSS),
        /** Miremother: three croaks, then it comes down on whoever they threw, and reaches for whoever got away. */
        DEEP_CROAK(ApexMoves.CROAK_REACH, Kind.CROAK, Kind.FLOP, Kind.TONGUE),
        /** Goldenreap: it waits for the first to move, then mows and snaps. Nobody moved: it stands there open instead. */
        HARVEST(ApexMoves.STILL_REACH, Kind.STILLNESS, Kind.MOW, Kind.SCYTHE),
        /** Nightbellow: every light goes out, and in the dark it charges and brings the roof down. A pillar stuns it all the same. */
        NIGHTFALL(StageGoals.CHARGE_MAX, Kind.SNUFF, Kind.CHARGE, Kind.EMBERS),
        /** Sunmane Sovereign: blazes at whoever looks, leaps at whoever is alone, and swats them. */
        HIGH_NOON(ApexMoves.PRIDE_MAX, Kind.HIGH_NOON, Kind.PRIDE, Kind.SWAT),
        /** Wreckback: out of its shell and at you three times, and then back for it, if you let it. */
        ABANDON_SHIP(ApexMoves.BARREL_RANGE, Kind.ABANDON, Kind.SCUTTLE, Kind.SCUTTLE, Kind.SCUTTLE, Kind.HOMEWARD),
        /** Screeback: a wave of rocks, and it comes rolling after them. The boulder you hid behind cracks its shell. */
        LANDSLIDE(ApexMoves.SLIDE_REACH, Kind.LANDSLIDE, Kind.ROLL_UP, Kind.DIG),
        /** Any other apex: the heaviest move its parts give it, twice. */
        HEAVIEST(0);

        /** How far off it may start, blocks; 0 for within reach. */
        private final double from;
        private final List<Kind> moves;

        Signature(double from, Kind... moves) {
            this.from = from;
            this.moves = List.of(moves);
        }

        /** Its moves, for a body with these. */
        public List<Kind> moves(List<Kind> body) { return this == HEAVIEST ? Collections.nCopies(2, heaviest(body)) : moves; }

        public boolean starts(List<Kind> body, boolean inReach, double distance) {
            double far = this == HEAVIEST && heaviest(body) == Kind.CHARGE ? StageGoals.CHARGE_MAX : from;
            return far == 0 ? inReach : distance <= far;
        }
    }

    /** The hardest close move a body's parts give it, or the charge every apex has. */
    public static Kind heaviest(List<Kind> body) {
        return body.stream().filter(k -> MoveRules.MELEE_PART_MOVES.contains(k) && k.weight != Weight.LIGHT)
                .max(Comparator.comparingDouble(k -> MoveRules.shape(k).damage())).orElse(Kind.CHARGE);
    }

    // ---- more players ---------------------------------------------------------------------------------------

    /** Each player after the first who takes a real part ({@link #COUNTS}) makes it this much tougher for that fight: max health, and with it the stagger bar. */
    public static final double PLAYER_ADDS = 0.8;

    /** The share of its health a player has to take from it in one fight to count for that, so that one stray blow of a passer-by makes nobody's fight longer. */
    public static final double COUNTS = 0.05;

    public static double toughness(int players) { return PLAYER_ADDS * Math.max(0, players - 1); }
}
