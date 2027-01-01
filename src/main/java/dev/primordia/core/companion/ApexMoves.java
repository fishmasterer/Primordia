package dev.primordia.core.companion;

import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.MoveRules.Kind;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The moves an apex has that no part gives, so no two apexes fight alike. They take the place of the part moves another
 * apex is known for. Their shapes are in {@link MoveRules#shape} and when each is made is in {@link BossMoves}; {@code
 * neoforge.entity.ApexKit} runs them. Pure rules.
 *
 * <p>Redcrag Ravager: {@link Kind#FURROW}, {@link Kind#WHIRL} and {@link Kind#DUST_KICK}, and a pillar it charges into
 * drops {@link #rubble} to hide behind.
 *
 * <p>Vinefang Stalker: {@link Kind#DROP}, {@link Kind#SNARE} and {@link Kind#RAKE}, and {@link Kind#FADE} before it ambushes.
 *
 * <p>Frostmane Colossus: {@link Kind#AVALANCHE}, {@link Kind#BOULDER} and {@link Kind#HUG}, and {@link Kind#WHITEOUT} at the end.
 *
 * <p>Ashen Ribwalker: {@link Kind#REAP}, {@link Kind#GRASP} and {@link Kind#SHROUD}.
 *
 * <p>Stillwarden: {@link Kind#STILTS}, {@link Kind#LANTERN} and {@link Kind#DUST_STEP}, and {@link Kind#BLACKOUT} at the end.
 * Hush has no air, so its warnings are light and never a sound.
 *
 * <p>Undertow: {@link Kind#TAIL_WAVE} and {@link Kind#DEATH_ROLL}, and its surge ({@link WaterAndAir}) starts under water.
 *
 * <p>Tidecrown Elder: {@link Kind#RIPTIDE}, {@link Kind#CROWN_DIVE} and {@link Kind#TIDE_RING}, each of which is got out of by
 * swimming up or down as well as aside, and the Old One's pull, sweep and surge at the end.
 *
 * <p>Cinderback: {@link Kind#EMBERS}, {@link Kind#LAVA_TRAIL} and {@link Kind#SHELL_DROP}, and {@link Kind#ERUPT} at the end.
 *
 * <p>Old Rime: {@link Kind#PLOUGH}, {@link Kind#BLAST} and {@link Kind#HEAVY_STOMP}, and {@link Kind#HERD} at the end.
 *
 * <p>Gloamjaw: {@link Kind#LURE}, {@link Kind#SPORES} and {@link Kind#HOOD}, and {@link Kind#FALSE_LIGHTS} at the end.
 *
 * <p>Highwing: {@link Kind#GALE} and {@link Kind#FEATHERS}, and its dive ({@link WaterAndAir}), three times over at the end.
 *
 * <p>The Keeper: {@link Kind#HAMMERS}, {@link Kind#FORGE_LINE} and {@link Kind#QUENCH}, and after {@link Kind#REFORGE} one
 * move each of three other apexes.
 *
 * <p>Dunesting Tyrant: {@link Kind#STING}, {@link Kind#CLAMP}, {@link Kind#SAND_SWIM} and {@link Kind#SAND_SCYTHE}, and {@link Kind#SINKHOLE} at the end.
 *
 * <p>Rootcrown Hart: {@link Kind#TOSS}, {@link Kind#ROOT_ROWS} and {@link Kind#LEAF_FALL}, and {@link Kind#OLD_GROWTH} at the end.
 *
 * <p>Miremother: {@link Kind#TONGUE}, {@link Kind#FLOP} and {@link Kind#BUBBLES}, and {@link Kind#CROAK} at the end.
 *
 * <p>Goldenreap: {@link Kind#SCYTHE}, {@link Kind#MOW} and {@link Kind#HUSK}, and {@link Kind#STILLNESS} at the end.
 *
 * <p>Nightbellow: {@link Kind#RAKE} and {@link Kind#EMBERS}, which are stones off the roof here, and {@link Kind#SNUFF} at the end.
 * <p>Sunmane Sovereign: {@link Kind#SWAT}, {@link Kind#PRIDE} and {@link Kind#GRASS_FIRE}, and {@link Kind#HIGH_NOON} at the end.
 *
 * <p>Wreckback: {@link Kind#DOOR_SHUT}, {@link Kind#ANCHOR} and {@link Kind#BROADSIDE}, and {@link Kind#ABANDON} at the end, from which it
 * comes at you out of its shell ({@link Kind#SCUTTLE}) until it goes back for it ({@link Kind#HOMEWARD}).
 *
 * <p>Screeback: {@link Kind#ROLL_UP}, {@link Kind#SLATES} and {@link Kind#DIG}, and {@link Kind#LANDSLIDE} at the end.
 */
public final class ApexMoves {
    private ApexMoves() {}

    /** How far a furrow runs past its tusks, and half its width, blocks. */
    public static final double FURROW_REACH = 9, FURROW_HALF_WIDTH = 0.8;
    /** Blocks a furrow runs a tick. */
    public static final double FURROW_SPEED = 0.9;
    /** How long a kicked-up cloud hangs: through the wind-up of the charge that follows it, ticks. */
    public static final int DUST_TICKS = 70;
    /** How far from its middle the cloud reaches, blocks. */
    public static final double DUST_RADIUS = 2.5;

    // ---- Vinefang Stalker -----------------------------------------------------------------------------------

    /** How far off its target may be for it to drop on them, blocks. */
    public static final double DROP_MIN = 3, DROP_MAX = 14;
    /** A drop, in ticks from the leap: out of sight, the spot chosen, and down it comes; it lands a few ticks later. */
    public static final int DROP_HIDDEN = 6, DROP_AIMED = 14, DROP_FALLS = 22, DROP_LASTS = 26;
    /** How high it leaps, and from how high it falls, blocks. */
    public static final double DROP_HEIGHT = 8;
    /** How long a snare holds, ticks. */
    public static final int SNARE_TICKS = 30;
    /** Its slashes, and the ticks between two of them: no fewer, or one still protects whoever it hit from the next. */
    public static final int RAKES = 3, RAKE_GAP_TICKS = 10;
    /** How far it may turn between two slashes, degrees. */
    public static final double RAKE_TURN = 70;
    /** How far off an ambush may start, how wide it goes round, blocks, and for how long, ticks. */
    public static final double AMBUSH_FROM = 12, AMBUSH_ROUND = 6;
    public static final int FADE_TICKS = 32;
    /** Found while hidden, it is stunned this long, ticks. */
    public static final int FOUND_TICKS = 50;

    // ---- Frostmane Colossus ---------------------------------------------------------------------------------

    /** How far the snow rolls past its body, blocks, and how far a tick. */
    public static final double AVALANCHE_REACH = 6, AVALANCHE_SPEED = 0.45;
    public static final double BOULDER_MIN = 5;
    /** A boulder that comes back stuns it this long, ticks. */
    public static final int BOULDER_STUN_TICKS = 40;
    /** How long it holds on, ticks; it squeezes every so many, each for this share of its attack. */
    public static final int HUG_TICKS = 34, SQUEEZE_TICKS = 10;
    public static final double SQUEEZE = 0.25;
    /** It lets go once it has lost this share of its health; blows from whoever it holds count half. */
    public static final double HUG_BREAKS = 0.03, HELD_SHARE = 0.5;
    /** Broken free of, it is stunned this long, ticks. */
    public static final int HUG_STUN_TICKS = 40;
    /** How long the blizzard blows: through both slams, ticks. How far it reaches, blocks. */
    public static final int BLIZZARD_TICKS = 190;
    public static final double BLIZZARD_RANGE = 24;

    // ---- Ashen Ribwalker ------------------------------------------------------------------------------------

    /** Closer to its body than this the long sweep passes over, blocks. */
    public static final double REAP_INSIDE = 1.2;
    /** How many hands come up, the ticks between two of them, and from the first glow to the grab. */
    public static final int HANDS = 4, HAND_EVERY_TICKS = 9, HAND_RISES_TICKS = 16;
    /** How wide one of them grabs, and how far off it calls them up, blocks. */
    public static final double GRASP_RADIUS = 1.1, GRASP_RANGE = 16;
    /** How long shots slide off it, ticks. */
    public static final int SHROUD_TICKS = 100;

    // ---- Stillwarden ----------------------------------------------------------------------------------------

    /** How many legs come down, the ticks between two of them, and how long before one lands its spot is chosen. */
    public static final int STILT_STABS = 3, STILT_GAP_TICKS = 11, STILT_LIT_TICKS = 9;
    /** How far past its body a leg reaches, and how wide it hits, blocks. */
    public static final double STILT_RANGE = 5, STILT_RADIUS = 1.2;
    /** How far its light reaches past its body, blocks, how wide it sweeps, degrees, and how long that takes, ticks. */
    public static final double BEAM_REACH = 10, BEAM_SWEEP = 110;
    public static final int BEAM_TICKS = 24;
    /** How far to each side of its middle the light burns, blocks, and for how long whoever it touched burns, ticks. */
    public static final double BEAM_HALF_WIDTH = 0.4;
    public static final int BURN_TICKS = 40;
    /** How far off a step may carry it, how high it floats, blocks, and how long it is in the air, ticks. */
    public static final double STEP_MIN = 4, STEP_MAX = 14, STEP_HEIGHT = 4;
    public static final int STEP_TICKS = 24;
    /** How long its lantern stays out: through both rounds of legs, ticks. How far off that is dark, blocks. */
    public static final int DARK_TICKS = 120;
    public static final double DARK_RANGE = 24;

    // ---- Undertow -------------------------------------------------------------------------------------------

    /** How far the wave rolls past its body, blocks, and how far a tick. */
    public static final double WAVE_REACH = 11, WAVE_SPEED = 0.45;
    /** In its second phase a Drifting Giant's sweep sends out two, this far apart: room to dash through one and meet the gap, blocks. */
    public static final double SECOND_WAVE_BEHIND = 5.4;
    /** How long it rolls with someone in its jaws, ticks. It bites down as often, and lets go as soon, as a {@link Kind#HUG}. */
    public static final int ROLL_TICKS = 32;

    // ---- Cinderback -----------------------------------------------------------------------------------------

    /** How many rocks it coughs up, the ticks between two of them, and how long a spot glows before one lands. */
    public static final int EMBERS = 7, EMBER_EVERY_TICKS = 4, EMBER_FALLS_TICKS = 26;
    /** How wide a rock hits, how far round its target the others come down, and how far off it may be, blocks. */
    public static final double EMBER_RADIUS = 1.3, EMBER_SCATTER = 4, EMBER_RANGE = 16;
    /** How fast it walks its line, blocks a tick, and for how long, ticks. */
    public static final double TRAIL_SPEED = 0.35;
    public static final int TRAIL_TICKS = 24;
    /** How long the line stays hot, and how often it burns whoever stands in it, ticks; for this share of its attack. */
    public static final int HOT_TICKS = 100, HOT_EVERY_TICKS = 10;
    public static final double HOT_HALF_WIDTH = 0.9, HOT = 0.3;
    /** How far from its middle each ring of fire bursts, half its width, blocks, and the ticks between two of them. */
    public static final double[] ERUPT_RINGS = {3, 7, 11};
    public static final double ERUPT_HALF_WIDTH = 0.9;
    public static final int ERUPT_GAP_TICKS = 10;

    // ---- Old Rime -------------------------------------------------------------------------------------------

    /** How fast it pushes the snow, blocks a tick, for how long, ticks, and how far to each side the wall stands, blocks. */
    public static final double PLOUGH_SPEED = 0.4, PLOUGH_HALF_WIDTH = 2.2;
    public static final int PLOUGH_TICKS = 24;
    /** How long it breathes, how often that slows and how often it hurts, ticks. Each time slows one step more, up to this. */
    public static final int BLAST_TICKS = 30, CHILL_EVERY_TICKS = 5, FROST_EVERY_TICKS = 10, CHILL_MOST = 4;
    /** How far its stomp rolls past its body, blocks, and how far a tick. */
    public static final double HEAVY_REACH = 5, HEAVY_SPEED = 0.6;
    /** The lanes its herd runs in, to its right of where it faces, half the width of one, how far they run, and how far a tick, blocks. */
    public static final double[] HERD_LANES = {-4.5, 0, 4.5};
    public static final double HERD_HALF_WIDTH = 1.2, HERD_REACH = 18, HERD_SPEED = 0.8;

    // ---- Gloamjaw -------------------------------------------------------------------------------------------

    /** How far off its light draws people in, blocks, for how long and how often, ticks, and how hard, blocks a tick. */
    public static final double LURE_REACH = 12, LURE_PULL = 0.32;
    public static final int LURE_TICKS = 32, LURE_EVERY_TICKS = 4;
    /** Whoever looks this close to its light is drawn in, degrees to each side. */
    public static final double LURE_LOOK = 50;
    /** How many caps it spits, the ticks between two of them, and how long one flies. */
    public static final int CAPS = 6, CAP_EVERY_TICKS = 3, CAP_FLIES_TICKS = 14;
    /** How long one lies before a step sets it off, and before it withers, ticks. */
    public static final int CAP_ARMS_TICKS = 12, CAP_LASTS_TICKS = 160;
    /** How close a foot must come, how wide it bursts, how far round its target they land and how far off, blocks. */
    public static final double CAP_TREAD = 0.5, CAP_RADIUS = 1.3, CAP_SCATTER = 3.5, CAP_RANGE = 14;
    /** How far past its body it strikes, blocks. */
    public static final double HOOD_REACH = 5;
    /** How many lights hang round its target, how far off, blocks, for how long, ticks, and how far the real one sways, blocks. */
    public static final int LIGHTS = 3, LIGHTS_TICKS = 34;
    public static final double LIGHTS_ROUND = 5, LIGHT_SWAYS = 0.7;

    // ---- Highwing -------------------------------------------------------------------------------------------

    /** How many beats, the ticks between two of them, how far a gust reaches, and how far it throws, blocks; less if braced. */
    public static final int GUSTS = 3, GUST_GAP_TICKS = 11;
    public static final double GALE_REACH = 9, GUST_PUSH = 3, GUST_STEADY = 1;
    /** How many feathers, how wide the fan, degrees, how far they fly, how far a tick, and how close one must pass, blocks. */
    public static final int FEATHERS = 7;
    public static final double FEATHER_FAN = 78, FEATHER_REACH = 10, FEATHER_SPEED = 1, FEATHER_WIDE = 0.35;
    /** How long they stick in the ground, ticks. */
    public static final int FEATHER_STICKS_TICKS = 13;

    // ---- the Keeper -----------------------------------------------------------------------------------------

    /** Its blows, and the ticks between two of them: a steady beat, and a quicker one in its last phase. */
    public static final int HAMMERS = 3, BEAT_TICKS = 14, LAST_BEAT_TICKS = 11;
    /** How far it may turn between two blows, degrees. */
    public static final double HAMMER_TURN = 40;
    /** How far a crack runs past its body, where it bends, how far ahead of the fire that shows, half its width, and how far a tick, blocks. */
    public static final double CRACK_REACH = 13, CRACK_BENDS = 6, CRACK_SHOWS = 5, CRACK_HALF_WIDTH = 0.8, CRACK_SPEED = 0.55;
    /** How far it bends at most, degrees. */
    public static final double CRACK_TURN = 70;
    /** How long the steam hangs, ticks, and how far it spreads, blocks. */
    public static final int STEAM_TICKS = 100;
    public static final double STEAM_RADIUS = 9;

    // ---- the Dunesting Tyrant -------------------------------------------------------------------------------

    /** How far past its body the sting comes down, how wide it hits, blocks, and how long it hangs over its spot, ticks. */
    public static final double STING_REACH = 5, STING_RADIUS = 0.9;
    public static final int STING_HANGS = 12;
    /** Its shadow follows whoever it is after this far a tick, until this many ticks before it stabs. */
    public static final double STING_FOLLOW = 0.3;
    public static final int STING_LOCKS = MoveRules.AIM_LOCK_HEAVY;
    /** It lunges after the spot for the last few of those ticks, this far a tick, until its body is this near, blocks. */
    public static final int STING_LUNGES = 4;
    public static final double STING_LUNGE = 0.3, STING_NEAR = 1;
    /** How long it is stuck when it hit nobody: in rock, and in sand, which lets go sooner; and how long a parry jams its jaws, ticks. */
    public static final int STUCK_TICKS = 50, STUCK_LOOSE_TICKS = 26, JAMMED_TICKS = 50;
    /** The ticks between its two snaps, how far it may turn meanwhile, degrees, and how much harder the second is. */
    public static final int CLAMP_GAP_TICKS = 13;
    public static final double CLAMP_TURN = 50, CLAMP_HARDER = 2;
    /** How far past its body its jaws reach, how far a tick it comes on between its two snaps, until its body is this near, blocks. */
    public static final double CLAMP_REACH = 3, CLAMP_LUNGE = 0.35, CLAMP_NEAR = 1.2;
    /** Under the sand: the ticks it takes to sink, the most it swims, and how long the ground shakes before it comes up. */
    public static final int SWIM_SINKS = 5, SWIM_TICKS = 22, SWIM_WAITS = 8;
    /** How far a tick, from how far off it dives, and how far past its body the sand it throws up reaches, blocks. */
    public static final double SWIM_SPEED = 0.8, SWIM_MIN = 3.5, SWIM_MAX = 17, SWIM_BURST = 2.2;
    /** Its tail blade's wave of sand: from how far off, how far past its body it runs, blocks a tick, and how wide, degrees. */
    public static final double SCYTHE_MIN = 3, SCYTHE_REACH = 13, SCYTHE_SPEED = 0.65, SCYTHE_ANGLE = 100;
    /** Its sinkhole: how far past its body the ground slides, how hard, blocks a tick, for how long and how often, ticks. */
    public static final double SINK_REACH = 11, SINK_PULL = 0.36;
    public static final int SINK_TICKS = 32, SINK_EVERY_TICKS = 4;

    // ---- the Rootcrown Hart ---------------------------------------------------------------------------------

    /** Its rows of roots: how many, how long each is marked before the first comes up, and the ticks between two. */
    public static final int ROWS = 4, ROW_WARNS = 10, ROW_EVERY_TICKS = 8;
    /** How far past its body the first is and how far apart they are, half their length and half their depth, blocks. */
    public static final double ROW_FIRST = 1.4, ROW_APART = 2.4, ROW_HALF_LONG = 4.5, ROW_HALF_WIDE = 0.5;
    /** How wide the gap in each is, and how far from the middle it may be, blocks. */
    public static final double ROW_GAP = 2.6, ROW_GAP_OUT = 2.4;
    public static final double ROOT_REACH = ROW_FIRST + (ROWS - 1) * ROW_APART + ROW_HALF_WIDE;
    /** Its leaves: how many times they cut, how often, ticks, and between how far past its body, blocks. */
    public static final int LEAF_CUTS = 3, LEAF_EVERY_TICKS = 11;
    public static final double LEAF_FROM = 1.1, LEAF_REACH = 6;
    /** Its saplings: how many, how far past its body, how long they stand, how often each heals it and what share of its health. */
    public static final int SAPLINGS = 3, SAPLING_TICKS = 160, SAPLING_HEALS_EVERY = 20;
    public static final double SAPLING_ROUND = 4, SAPLING_HEALS = 0.005;

    // ---- the Miremother -------------------------------------------------------------------------------------

    /** Its tongue: how far past its body it reaches, how fast it draws in, blocks a tick, and how long it holds at most. */
    public static final double TONGUE_REACH = 7, TONGUE_PULL = 0.38;
    public static final int TONGUE_TICKS = 28;
    /** What it does to one it has drawn all the way in, as a share of its attack, and how long it reels when made to let go. */
    public static final double GULP = 1.2;
    public static final int TONGUE_STUN_TICKS = 40;
    /** Its leap: how near and how far, how high, how long, how wide it lands past its body, and how far past that the mud flies. */
    public static final double FLOP_MIN = 3, FLOP_MAX = 11, FLOP_HEIGHT = 5, FLOP_RADIUS = 1.6, MUD_REACH = 2.5;
    public static final int FLOP_TICKS = 24, MUD_TICKS = 60;
    /** Its bubbles: how many, how fast they drift, how near one bursts, how wide, how long they last, and from how near a blow bursts one. */
    public static final int BUBBLE_COUNT = 4, BUBBLE_TICKS = 140, BUBBLE_ARMS_TICKS = 10;
    public static final double BUBBLE_SPEED = 0.11, BUBBLE_TOUCH = 0.7, BUBBLE_RADIUS = 1.5, BUBBLE_POPS = 2.8, BUBBLE_RANGE = 14;
    /** Its croaks: how many, ticks between two, how far past its body the first and the last reach, and how high up is out of it. */
    public static final int CROAKS = 3, CROAK_EVERY_TICKS = 11;
    public static final double CROAK_FIRST = 3, CROAK_REACH = 10, CROAK_DRY = 0.8;

    /** Its water, and the Wreckback's: how fast each swims after somebody, blocks a second, and how far round it and how long after it those it fights wade, ticks. */
    public static final double MIRE_SWIMS = 5, WRECK_SWIMS = 4.5, WADE_RANGE = 40;
    public static final int WADE_TICKS = 60;

    /** How far past its body its {@code n}th croak reaches, from 0. */
    public static double croakReach(int n) { return CROAK_FIRST + n * (CROAK_REACH - CROAK_FIRST) / (CROAKS - 1); }

    // ---- the Tidecrown Elder --------------------------------------------------------------------------------

    /** Its riptide: how far it reaches and half how wide, how fast it draws in, blocks a tick, how long, and how near its mouth it bites. */
    public static final double RIP_REACH = 14, RIP_WIDE = 1.8, RIP_PULL = 0.3, RIP_BITE = 2.2;
    public static final int RIP_TICKS = 30;
    /** Its dive: how near and far, how high it rises first and how fast, how long it takes down, how wide it lands past its body and how far over and under, and how long it lies stunned if that was dry ground. */
    public static final double DIVE_MIN = 3, DIVE_MAX = 13, DIVE_RISE = 5, DIVE_RISES = 0.2, DIVE_RADIUS = 1.4, DIVE_TALL = 2.5;
    public static final int DIVE_TICKS = 24, DIVE_BEACHED_TICKS = 50;
    /** Its rings: how many, ticks between two, how far past its body the first and the last reach, and how far over and under its middle they are felt. */
    public static final int RINGS = 3, RING_EVERY_TICKS = 11;
    public static final double RING_FIRST = 4, RING_REACH = 11, RING_TALL = 1.6;

    /** How far past its body its {@code n}th ring reaches, from 0. */
    public static double ringReach(int n) { return RING_FIRST + n * (RING_REACH - RING_FIRST) / (RINGS - 1); }

    // ---- Goldenreap -----------------------------------------------------------------------------------------

    /** Its mowing: how many cuts, ticks between two, and how fast it steps forward, blocks a tick. */
    public static final int CUTS = 3, CUT_EVERY_TICKS = 11;
    public static final double MOW_SPEED = 0.15;
    /** Its hop: how near and far, how long and high it flies, how far past them it lands, and how long the chaff hangs before it cuts. */
    public static final double HOP_MIN = 0, HOP_MAX = 9, HOP_HEIGHT = 3.2, HOP_PAST = 1.8;
    public static final int HOP_TICKS = 16, CHAFF_TICKS = 11;
    /** Its stillness: how far it watches, how long you have to stop, how long it waits, how far counts as moving, and how long it is open if nobody does. */
    public static final double STILL_REACH = 12, STILL_MOVED = 0.4;
    public static final int STILL_GRACE_TICKS = 8, STILL_TICKS = 34, STILL_STUN_TICKS = 70;

    // ---- Nightbellow, and the Burrowing Giant ---------------------------------------------------------------

    /** How long its roar keeps everything dark, ticks, and how far it carries, blocks. */
    public static final int SNUFF_TICKS = 100;
    public static final double SNUFF_RANGE = 24;
    /** The giant's way under the ground: as far as a shooter it answers may be, and the shaking gives them longer to walk off it, ticks. */
    public static final int HEAVE_TICKS = 34, HEAVE_WAITS = 16;
    /** So often in a row it may find what people laid in its way: then it stays above ground until it has struck someone. */
    public static final int HEAVE_DENIED = 2;
    public static final double HEAVE_SPEED = 0.6, HEAVE_MIN = 4;
    // ---- Sunmane Sovereign ----------------------------------------------------------------------------------

    /** Ticks from its first paw to its second, and how far that one throws, blocks. */
    public static final int SWAT_GAP_TICKS = 13;
    public static final double SWAT_THROWS = 5;
    /** Its leap: how near and far, how high, how long it is in the air, how wide it lands, and how far from the rest is alone. */
    public static final double PRIDE_MIN = 4, PRIDE_MAX = 15, PRIDE_HEIGHT = 3, PRIDE_RADIUS = 2.4, PRIDE_ALONE = 4;
    public static final int PRIDE_TICKS = 16;
    /** Its run through the grass: blocks a tick, for how long, how far off whom it runs round, and how long, how wide and how hard what it lit burns. */
    public static final double FIRE_SPEED = 0.62, FIRE_MIN = 4, FIRE_MAX = 6, FIRE_HALF_WIDTH = 0.8, FIRE_BURNS = 0.25;
    public static final int FIRE_TICKS = 34, FIRE_LASTS = 120;
    /** Its blaze: how far it dazzles, how much of the way towards it counts as looking (a cosine), and for how long. */
    public static final double NOON_REACH = 24, NOON_LOOKS = 0.4;
    public static final int DAZZLE_TICKS = 70;

    /**
     * Which of these stands furthest from the nearest other, or -1 if each has one within {@link #PRIDE_ALONE} or there is only one.
     * @param at x and z of each
     */
    public static int alone(double[][] at) {
        int most = -1;
        double far = PRIDE_ALONE;
        for (int i = 0; i < at.length && at.length > 1; i++) {
            double near = Double.MAX_VALUE;
            for (int j = 0; j < at.length; j++) if (j != i) near = Math.min(near, Math.hypot(at[i][0] - at[j][0], at[i][1] - at[j][1]));
            if (near <= far) continue;
            far = near;
            most = i;
        }
        return most;
    }

    // ---- Wreckback ------------------------------------------------------------------------------------------

    /** How long it stays shut, and how far it can turn meanwhile, degrees a tick: less than you walk round it. */
    public static final int DOOR_TICKS = 28;
    public static final double DOOR_TURNS = 2;
    /** Its anchor: how wide it swings, how far, how near it is too near to be hit, and how long it takes. */
    public static final double ANCHOR_ANGLE = 190, ANCHOR_REACH = 5.5, ANCHOR_INSIDE = 2.2;
    public static final int ANCHOR_TICKS = 11;
    /** Its barrels: how many, how far apart (degrees), blocks a tick, how far, how wide, and how near one has to be to hit it back. */
    public static final int BARRELS = 3, BARREL_STUN_TICKS = 70;
    public static final double BARREL_FAN = 26, BARREL_SPEED = 0.36, BARREL_RANGE = 13, BARREL_RADIUS = 0.6, BARREL_HIT = 2.8, BARREL_BACK = 0.8;
    /** How far from its shell it jumps, and how long that takes. */
    public static final double ABANDON_LEAPS = 5;
    public static final int ABANDON_TICKS = 9;
    /** Out of its shell: blocks a tick, and for how long. */
    public static final double SCUTTLE_SPEED = 0.75;
    public static final int SCUTTLE_TICKS = 13;
    /** On its way back: blocks a tick, for how long before it gives up, how near whoever stops it has to stand, and how long it then lies open. */
    public static final double HOME_SPEED = 0.4, HOME_STOPS = 2.2, HOME_LANE = 1.2;
    public static final int HOME_TICKS = 34, HOME_STUN_TICKS = 80;

    /**
     * Whether whoever stands at ({@code x}, {@code z}) is in its way, for a body {@code half} wide to each side.
     * @param toX with toZ: from it to its shell
     */
    public static boolean inTheWay(double x, double z, double toX, double toZ, double half) {
        double far = Math.hypot(toX, toZ);
        if (far < 1e-3) return false;
        double along = (x * toX + z * toZ) / far, aside = Math.abs(x * toZ - z * toX) / far;
        return along > 0 && along < Math.min(far, half + HOME_STOPS) && aside < HOME_LANE;
    }

    // ---- Screeback ------------------------------------------------------------------------------------------

    /** Its roll: blocks a tick, how long each way at most, and how long it takes to come round again. */
    public static final double BALL_SPEED = 0.95;
    public static final int BALL_TICKS = 14, BALL_TURNS_TICKS = 5;
    /** How long a boulder stuns it, and how long its shell stays cracked, or gaps where its slates were. */
    public static final int CRACK_STUN_TICKS = 80, GAPS_TICKS = 120;
    /** Its slates: how many, over how wide a fan (degrees), how far, blocks a tick, and how wide each cuts. */
    public static final int SLATE_COUNT = 5;
    public static final double SLATE_FAN = 110, SLATE_REACH = 9, SLATE_SPEED = 0.8, SLATE_RADIUS = 0.5;
    /** How long its claws stick in the ground when they are turned aside. */
    public static final int DIG_STUCK_TICKS = 60;
    /** Its landslide: how far, and blocks a tick. */
    public static final double SLIDE_REACH = 13, SLIDE_SPEED = 0.7;

    /** The part moves an apex goes without, because another is known for them or its own take their place. */
    private static final Set<Kind> NOT_RAVAGER = EnumSet.of(Kind.STOMP),
            NOT_STALKER = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.ROAR, Kind.STOMP, Kind.TAIL_SLAM),
            NOT_COLOSSUS = EnumSet.of(Kind.CHARGE, Kind.POUNCE, Kind.STOMP, Kind.TAIL_SLAM, Kind.GORE_SWEEP, Kind.ROAR),
            NOT_RIBWALKER = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.STOMP, Kind.TAIL_SLAM),
            NOT_STILLWARDEN = EnumSet.of(Kind.CHARGE, Kind.CRUNCH, Kind.STOMP, Kind.ROAR),
            NOT_ELDER = EnumSet.of(Kind.LUNGE, Kind.ROAR, Kind.STOMP, Kind.TAIL_SLAM, Kind.POUNCE),
            NOT_UNDERTOW = EnumSet.of(Kind.LUNGE, Kind.STOMP, Kind.TAIL_SLAM),
            NOT_CINDERBACK = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.ROAR),
            NOT_OLD_RIME = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.GORE_SWEEP, Kind.ROAR),
            NOT_GLOAMJAW = EnumSet.of(Kind.CHARGE, Kind.LUNGE, Kind.TAIL_SLAM, Kind.ROAR),
            NOT_HIGHWING = EnumSet.of(Kind.DOUBLE_SWIPE, Kind.POUNCE, Kind.ROAR),
            NOT_KEEPER = EnumSet.of(Kind.CHARGE, Kind.CRUNCH, Kind.STOMP, Kind.DOUBLE_SWIPE, Kind.ROAR),
            NOT_TYRANT = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.ROAR),
            NOT_HART = EnumSet.of(Kind.CHARGE, Kind.GORE_SWEEP, Kind.ROAR),
            NOT_MIREMOTHER = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.ROAR),
            NOT_NIGHTBELLOW = EnumSet.of(Kind.DOUBLE_SWIPE, Kind.ROAR, Kind.POUNCE, Kind.LUNGE, Kind.STOMP),
            NOT_GOLDENREAP = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.ROAR),
            NOT_SOVEREIGN = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.POUNCE, Kind.ROAR),
            NOT_WRECKBACK = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.ROAR),
            NOT_SCREEBACK = EnumSet.of(Kind.CHARGE, Kind.STOMP, Kind.DOUBLE_SWIPE, Kind.ROAR);

    /** What an apex with this signature can do, given what its body can. */
    public static List<Kind> moves(Signature apex, List<Kind> body) {
        return switch (apex) {
            case CHARGES -> with(body, NOT_RAVAGER, Kind.WHIRL, Kind.FURROW, Kind.DUST_KICK);
            case AMBUSH -> with(body, NOT_STALKER, Kind.SNARE, Kind.RAKE, Kind.DROP);
            case WHITEOUT -> with(body, NOT_COLOSSUS, Kind.HUG, Kind.AVALANCHE, Kind.BOULDER);
            case DEATH_GLIDE -> with(body, NOT_RIBWALKER, Kind.REAP, Kind.GRASP, Kind.SHROUD);
            case LIGHTS_OUT -> with(body, NOT_STILLWARDEN, Kind.STILTS, Kind.LANTERN, Kind.DUST_STEP);
            case PULL_BITE -> with(body, NOT_UNDERTOW, Kind.DEATH_ROLL, Kind.TAIL_WAVE);
            case OLD_TIDE -> with(body, NOT_ELDER, Kind.RIPTIDE, Kind.CROWN_DIVE, Kind.TIDE_RING);
            case ERUPTION -> with(body, NOT_CINDERBACK, Kind.SHELL_DROP, Kind.LAVA_TRAIL, Kind.EMBERS);
            case HERD_MEMORY -> with(body, NOT_OLD_RIME, Kind.HEAVY_STOMP, Kind.PLOUGH, Kind.BLAST);
            case FALSE_LIGHTS -> with(body, NOT_GLOAMJAW, Kind.HOOD, Kind.SPORES, Kind.LURE);
            case STORMCIRCLE -> with(body, NOT_HIGHWING, Kind.FEATHERS, Kind.GALE);
            case REFORGED -> with(body, NOT_KEEPER, Kind.HAMMERS, Kind.FORGE_LINE, Kind.QUENCH);
            case SINKHOLE -> with(body, NOT_TYRANT, Kind.STING, Kind.CLAMP, Kind.SAND_SWIM, Kind.SAND_SCYTHE);
            case OLD_GROWTH -> with(body, NOT_HART, Kind.TOSS, Kind.ROOT_ROWS, Kind.LEAF_FALL);
            case DEEP_CROAK -> with(body, NOT_MIREMOTHER, Kind.TONGUE, Kind.FLOP, Kind.BUBBLES);
            case HARVEST -> with(body, NOT_GOLDENREAP, Kind.MOW, Kind.HUSK, Kind.SCYTHE);
            case NIGHTFALL -> with(body, NOT_NIGHTBELLOW, Kind.RAKE, Kind.EMBERS);
            case HIGH_NOON -> with(body, NOT_SOVEREIGN, Kind.SWAT, Kind.PRIDE, Kind.GRASS_FIRE);
            case ABANDON_SHIP -> with(body, NOT_WRECKBACK, Kind.ANCHOR, Kind.DOOR_SHUT, Kind.BROADSIDE);
            case LANDSLIDE -> with(body, NOT_SCREEBACK, Kind.SLATES, Kind.DIG, Kind.ROLL_UP);
            default -> body;
        };
    }

    /** The blows that go into the ground, which are felt round them. */
    private static final Set<Kind> SHAKES = EnumSet.of(Kind.STOMP, Kind.QUAKE, Kind.HEAVY_STOMP, Kind.TAIL_SLAM, Kind.AVALANCHE, Kind.DROP, Kind.ROOT_ROWS, Kind.FLOP, Kind.CROAK,
            Kind.PRIDE, Kind.SHELL_DROP, Kind.STILTS, Kind.HAMMERS, Kind.EMBERS, Kind.ERUPT, Kind.LANDSLIDE, Kind.ANCHOR);

    /** Whether the ground shakes where this lands: loose stone, ice and snow come down (docs/arenas.md). */
    public static boolean shakes(Kind k) { return SHAKES.contains(k); }

    private static List<Kind> with(List<Kind> body, Set<Kind> not, Kind... own) {
        List<Kind> all = new ArrayList<>(List.of(own));
        for (Kind k : body) if (!not.contains(k)) all.add(k);
        return all;
    }

    /** Whether an apex has the charge its rank gives it. */
    public static boolean charges(Signature apex) {
        return switch (apex) {
            case AMBUSH, WHITEOUT, DEATH_GLIDE, LIGHTS_OUT, ERUPTION, HERD_MEMORY, FALSE_LIGHTS, REFORGED, SINKHOLE, OLD_GROWTH, DEEP_CROAK, HARVEST, HIGH_NOON, ABANDON_SHIP, LANDSLIDE -> false;
            default -> true;
        };
    }

    /** Whether one of these does nobody any harm by itself. */
    public static boolean harmless(Kind k) { return k == Kind.DUST_KICK || k == Kind.FADE || k == Kind.WHITEOUT || k == Kind.SHROUD || k == Kind.BLACKOUT || k == Kind.FALSE_LIGHTS || k == Kind.REFORGE || k == Kind.SINKHOLE || k == Kind.OLD_GROWTH || k == Kind.SNUFF || k == Kind.HIGH_NOON || k == Kind.ABANDON || k == Kind.HOMEWARD; }

    /** A strike of this move that has not reported back after this long counts as over, ticks. Only the giant's long way under the ground gets more than a leap does. */
    public static int strikeLimit(Kind k) { return Math.max(MoveRules.LEAP_TIMEOUT_TICKS, lasts(k) + 5); }

    /** About how long the strike of one of these goes on, ticks. */
    public static int lasts(Kind k) {
        return switch (k) {
            case FURROW -> (int) Math.ceil(FURROW_REACH / FURROW_SPEED);
            case DROP -> DROP_LASTS;
            case RAKE -> (RAKES - 1) * RAKE_GAP_TICKS;
            case FADE -> FADE_TICKS;
            case AVALANCHE -> (int) Math.ceil(AVALANCHE_REACH / AVALANCHE_SPEED);
            case HUG -> HUG_TICKS;
            case STILTS -> (STILT_STABS - 1) * STILT_GAP_TICKS;
            case LANTERN -> BEAM_TICKS;
            case DUST_STEP -> STEP_TICKS;
            case TAIL_WAVE -> (int) Math.ceil(WAVE_REACH / WAVE_SPEED);
            case DEATH_ROLL -> ROLL_TICKS;
            case LAVA_TRAIL -> TRAIL_TICKS;
            case ERUPT -> (ERUPT_RINGS.length - 1) * ERUPT_GAP_TICKS;
            case PLOUGH -> PLOUGH_TICKS;
            case BLAST -> BLAST_TICKS;
            case HEAVY_STOMP -> (int) Math.ceil(HEAVY_REACH / HEAVY_SPEED);
            case HERD -> (int) Math.ceil(HERD_REACH / HERD_SPEED);
            case LURE -> LURE_TICKS;
            case FALSE_LIGHTS -> LIGHTS_TICKS;
            case GALE -> (GUSTS - 1) * GUST_GAP_TICKS;
            case FEATHERS -> 2 * (int) Math.ceil(FEATHER_REACH / FEATHER_SPEED) + FEATHER_STICKS_TICKS;
            case HAMMERS -> (HAMMERS - 1) * BEAT_TICKS;
            case FORGE_LINE -> (int) Math.ceil(CRACK_REACH / CRACK_SPEED);
            case STING -> STING_HANGS;
            case CLAMP -> CLAMP_GAP_TICKS;
            case SAND_SWIM -> SWIM_SINKS + SWIM_TICKS + SWIM_WAITS;
            case SINKHOLE -> SINK_TICKS;
            case SAND_SCYTHE -> (int) Math.ceil(SCYTHE_REACH / SCYTHE_SPEED);
            case UPHEAVAL -> SWIM_SINKS + HEAVE_TICKS + HEAVE_WAITS;
            case ROOT_ROWS -> ROW_WARNS + (ROWS - 1) * ROW_EVERY_TICKS;
            case LEAF_FALL -> LEAF_CUTS * LEAF_EVERY_TICKS;
            case TONGUE -> TONGUE_TICKS;
            case FLOP -> FLOP_TICKS;
            case MOW -> (CUTS - 1) * CUT_EVERY_TICKS;
            case HUSK -> HOP_TICKS + CHAFF_TICKS;
            case STILLNESS -> STILL_TICKS;
            case SWAT -> SWAT_GAP_TICKS;
            case PRIDE -> PRIDE_TICKS;
            case GRASS_FIRE -> FIRE_TICKS;
            case DOOR_SHUT -> DOOR_TICKS;
            case ANCHOR -> ANCHOR_TICKS;
            case ABANDON -> ABANDON_TICKS;
            case SCUTTLE -> SCUTTLE_TICKS;
            case HOMEWARD -> HOME_TICKS;
            case ROLL_UP -> 2 * BALL_TICKS + BALL_TURNS_TICKS;
            case SLATES -> (int) Math.ceil(SLATE_REACH / SLATE_SPEED);
            case LANDSLIDE -> (int) Math.ceil(SLIDE_REACH / SLIDE_SPEED);
            case CROAK -> CROAKS * CROAK_EVERY_TICKS;
            case RIPTIDE -> RIP_TICKS;
            case CROWN_DIVE -> DIVE_TICKS;
            case TIDE_RING -> RINGS * RING_EVERY_TICKS;
            default -> 1;
        };
    }

    /** Ticks before a part move or one of these can be made again. */
    public static int cooldown(Kind k) {
        return switch (k) {
            case WHIRL -> 200;
            case FURROW -> 160;
            case DUST_KICK -> 400;
            case DROP, BOULDER, LANTERN, EMBERS, LAVA_TRAIL, PLOUGH, SPORES, GALE, UPHEAVAL, LEAF_FALL, BUBBLES, HUSK, PRIDE, DOOR_SHUT, BROADSIDE, ROLL_UP, RIPTIDE -> 200;
            case SNARE, AVALANCHE, GRASP, DUST_STEP, TAIL_WAVE, SHELL_DROP, BLAST, FEATHERS, FORGE_LINE, STING, ROOT_ROWS, TONGUE, FLOP, SLATES, SAND_SWIM, CROWN_DIVE, TIDE_RING -> 160;
            case SAND_SCYTHE -> 140;
            case REAP, STILTS, HEAVY_STOMP, HOOD, HAMMERS, CLAMP, TOSS, MOW, SWAT, ANCHOR, DIG -> 120;
            case SCYTHE -> 60;
            case GRASS_FIRE -> 320;
            case SHROUD -> 300;
            case HUG, DEATH_ROLL, LURE -> 260;
            case QUENCH -> 400;
            default -> MoveRules.PART_MOVE_COOLDOWN;
        };
    }

    // ---- rockfall -------------------------------------------------------------------------------------------

    /** The sides of a pillar its top can fall on. */
    public static final int SIDES = 4;

    /**
     * Where the four blocks of a pillar's top layer come to lie beside it: a heap two wide and two high, which a charge
     * can't step over. The pillar still stands tall enough to crash into.
     *
     * @return {x, y, z} from the pillar's low corner at floor height
     */
    public static int[][] rubble(int side) {
        int[][] out = new int[4][];
        for (int i = 0; i < 4; i++) {
            int along = i % 2, up = i / 2;
            out[i] = switch (side) {
                case 0 -> new int[] {2, up, along};
                case 1 -> new int[] {-1, up, along};
                case 2 -> new int[] {along, up, 2};
                default -> new int[] {along, up, -1};
            };
        }
        return out;
    }
}
