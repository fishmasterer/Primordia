package dev.primordia.core.companion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Deeper combat, step 1 (see research/combat-depth-design.md): every attack a wild creature makes is a <b>move</b>
 * with three phases.
 *
 * <ol>
 *   <li><b>Tell:</b> the body takes the move's pose and makes its sound. For the last few ticks ({@link #aimLock})
 *       the creature stops turning, so a late sidestep always works, and its head glints: white for a hit that can
 *       be braced or parried, red for one that can't ({@link Shape#blockable}).</li>
 *   <li><b>Strike:</b> hits whatever is in the move's shape at that moment (a cone for a snap, a line for a lunge
 *       or charge).</li>
 *   <li><b>Recovery:</b> the creature is <i>spent</i>: it can't turn, move or start a move, and every hit on it
 *       does {@link #OPEN_MULTIPLIER}x. That is the punish window. A charge into a wall stuns it for longer.</li>
 * </ol>
 *
 * <p>Fairness rules (extending 0.12.0's "no frustration"): nothing that hits a player comes without a tell, and a
 * heavier hit always means a longer tell and a longer opening ({@link Weight}).
 *
 * <p>Which moves a body has comes from its parts, through the abilities those parts give
 * ({@link #movesFor}), never from a model or a part id, so new or redesigned parts get moves by carrying the
 * ability. Pure rules; the entity runs the phases.
 */
public final class MoveRules {
    private MoveRules() {}

    /** Bigger hit, longer warning, longer opening: always. */
    public enum Weight {
        LIGHT(8, 10, 14, 8),
        HEAVY(16, 20, 24, 24),
        SIGNATURE(24, 30, 36, 40);

        /** Ticks of warning before a pack creature's signature move, before an ordinary wild one's, and before a boss's. */
        private final int tame, wild, boss;
        /** Ticks the creature stays spent and open after the strike. */
        public final int recovery;

        Weight(int tame, int wild, int boss, int recovery) {
            this.tame = tame;
            this.wild = wild;
            this.boss = boss;
            this.recovery = recovery;
        }

        /** Ticks of warning before the strike. */
        public int tell(Tempo t) {
            return switch (t) {
                case TAME -> tame;
                case WILD -> wild;
                case BOSS -> boss;
            };
        }
    }

    /**
     * How long a creature winds up: a boss (a wild alpha, giant or apex, or a champion) warns longest, because its hits cost most.
     * Only the warning differs, never the recovery.
     */
    public enum Tempo {
        TAME, WILD, BOSS;

        /** @param boss it fights as a boss: not a member of a tribe or town who is a fighter among others */
        public static Tempo of(boolean tame, boolean boss) {
            if (tame) return TAME;
            return boss ? BOSS : WILD;
        }
    }

    /** The world setting "Relaxed fights" makes wild wind-ups this much longer. */
    public static final double RELAXED_TELL = 1.25;

    /** What the body shows during the tell, one pose per move family (read by the animator). */
    public enum Pose { NONE, REAR_BACK, CROUCH, HEAD_LOW, SWIPE, TAIL_HIGH, REAR_UP }

    public enum Phase {
        NONE, TELL, STRIKE, RECOVERY, STUNNED,
        /** Its guard is up, as a troop's is in a battle: only seen. The last, since the place in the list is synced. */
        GUARD
    }

    /**
     * Every move. Step 1 made snap, lunge, pounce, spit, roar and the charge; step 2 added the part moves (crunch,
     * gore sweep, double swipe, tail slam, stomp) and gave the charge to horned bodies. New kinds go at the end: the
     * ordinal is synced to clients.
     */
    public enum Kind {
        /** Any mouth: a quick bite in a narrow cone in front. */
        SNAP(Weight.LIGHT, Pose.REAR_BACK),
        /** Bite parts: a leap in a line that bites the first thing touched, then lands spent. */
        LUNGE(Weight.HEAVY, Pose.REAR_BACK),
        /** Jumper legs: crouch, then a leap; lands spent. */
        POUNCE(Weight.HEAVY, Pose.CROUCH),
        /** Spit gland: a glob from range. */
        SPIT(Weight.LIGHT, Pose.REAR_BACK),
        /** Frills and spikes: a roar that slows and pushes. */
        ROAR(Weight.LIGHT, Pose.REAR_BACK),
        /** Horns and the apex: paws the ground, runs a straight line, stuns itself on a wall. */
        CHARGE(Weight.SIGNATURE, Pose.HEAD_LOW),
        /** Crusher jaws: a narrow cone for 1.75x that knocks a raised shield aside like an axe. Don't block it. */
        CRUNCH(Weight.HEAVY, Pose.REAR_BACK),
        /** Tusks: a wide 150 degree arc in front that throws you up and back. Be at its side or behind it. */
        GORE_SWEEP(Weight.HEAVY, Pose.HEAD_LOW),
        /** Claws: two 120 degree swipes ten ticks apart, a short step forward on the second. Back off twice. */
        DOUBLE_SWIPE(Weight.LIGHT, Pose.SWIPE),
        /** Tail club, blade or spikes: the tail lifts, then slams a 180 degree arc behind. Its rear is soft after. */
        TAIL_SLAM(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Stout or armoured legs: rears up, then a ring along the ground. Jump as it lands, or be outside it. */
        STOMP(Weight.HEAVY, Pose.REAR_UP),
        /** Pincers (an ally's signature): holds the target so it can't turn or move. */
        PIN(Weight.LIGHT, Pose.SWIPE),
        /** Shell, plates or armoured legs (an ally's signature): bellows so the target turns on it. */
        GUARD(Weight.LIGHT, Pose.REAR_BACK),
        /** Any body (an ally's signature when it has nothing else): a light bite that pulls attention. */
        NIP(Weight.LIGHT, Pose.REAR_BACK),
        /** Fangs, crusher or claws (an ally's signature): a bite that pays on soft or open targets. */
        MAUL(Weight.LIGHT, Pose.REAR_BACK),
        /** Quill back: head down, then three quills in a fan. Up close all three land. */
        QUILL_FAN(Weight.HEAVY, Pose.HEAD_LOW),
        /** Acid sac: rears, then a glob in a high arc that leaves a pool. Walk out from under it. */
        ACID_LOB(Weight.HEAVY, Pose.REAR_BACK),
        /** A giant's, or a stout-legged apex's, stomp at someone on a narrow column: it shakes them off. Jump as it lands. */
        QUAKE(Weight.HEAVY, Pose.REAR_UP),
        /** A boss's shield breakers, for someone who won't stop bracing: a crunch that glints red, or a shove without the jaws for it. */
        BREAK_CRUNCH(Weight.HEAVY, Pose.REAR_BACK),
        SHOVE(Weight.HEAVY, Pose.HEAD_LOW),
        /** A giant or apex starting a new phase ({@link BossPhases}): a roar that harms nobody and throws everyone back. */
        FURY(Weight.LIGHT, Pose.REAR_UP),
        /** A worn-down giant's answer to a shooter: a clod of earth in a high arc. Walk out from under it. */
        EARTH(Weight.HEAVY, Pose.REAR_UP),
        /** Undertow's signature ({@link WaterAndAir}): draws in everyone near, ready to be bitten. Be out of its reach. */
        PULL(Weight.SIGNATURE, Pose.REAR_BACK),
        /** Beam organ (Space weapon parts, {@link WeaponRules}): one fast bolt. */
        BEAM(Weight.LIGHT, Pose.HEAD_LOW),
        /** Rail spine: the longest wind-up of any shot, and the hardest. Hit it first. */
        RAIL(Weight.SIGNATURE, Pose.HEAD_LOW),
        /** Stun gland: a charge that stuns and never kills. */
        STUN_BOLT(Weight.HEAVY, Pose.REAR_BACK),
        /** Shock fan: three stunning sparks. */
        STUN_FAN(Weight.HEAVY, Pose.HEAD_LOW),
        /** Edge arm: one long cut across the front. */
        CLEAVE(Weight.HEAVY, Pose.SWIPE),
        /** Breaker arm: a narrow blow that knocks a shield aside and its holder back. */
        HAMMER(Weight.HEAVY, Pose.REAR_UP),
        /** Shock arm: a stunning jab. */
        STUN_JAB(Weight.HEAVY, Pose.SWIPE),
        /** Shock horn: a wide sweep that stuns whatever it touches. */
        STUN_SWEEP(Weight.HEAVY, Pose.HEAD_LOW),
        /** Redcrag Ravager ({@link ApexMoves}): its tusks plough a line of broken clay that runs at you. Step sideways. */
        FURROW(Weight.HEAVY, Pose.HEAD_LOW),
        /** Redcrag Ravager: front feet planted, its tail club goes all the way round. Back off or brace. */
        WHIRL(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Redcrag Ravager: its back legs throw up a cloud that hides it, and a charge comes out. Harms nobody. */
        DUST_KICK(Weight.LIGHT, Pose.HEAD_LOW),
        /** Vinefang Stalker: springs up out of sight, and falls on where you were a moment ago. Walk out from under the leaves. */
        DROP(Weight.HEAVY, Pose.CROUCH),
        /** Vinefang Stalker: its tail whips round low and roots whoever it touches. Jump it. */
        SNARE(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Vinefang Stalker: three slashes, each from another side. Back off, or parry one to end it. */
        RAKE(Weight.LIGHT, Pose.SWIPE),
        /** Vinefang Stalker: only its eyes are left to see as it goes round you, ready to pounce. A hit finds it. */
        FADE(Weight.LIGHT, Pose.CROUCH),
        /** Frostmane Colossus: both fists, and a ring of snow that rolls outwards. Jump as it comes. */
        AVALANCHE(Weight.HEAVY, Pose.REAR_UP),
        /** Frostmane Colossus: a lump of ice, thrown. A parry sends it back. */
        BOULDER(Weight.HEAVY, Pose.REAR_UP),
        /** Frostmane Colossus: catches one in front and squeezes until it is hurt enough to let go. */
        HUG(Weight.HEAVY, Pose.SWIPE),
        /** Frostmane Colossus: beats its chest, and a blizzard comes down. Harms nobody. */
        WHITEOUT(Weight.LIGHT, Pose.REAR_UP),
        /** Ashen Ribwalker: one long slow sweep of an arm. Only the far end of it cuts: step in close. */
        REAP(Weight.HEAVY, Pose.SWIPE),
        /** Ashen Ribwalker: hands of soul fire come up where you stand, one after another. Keep moving. */
        GRASP(Weight.HEAVY, Pose.REAR_UP),
        /** Ashen Ribwalker: wraps itself in its rags, and shots slide off for a while. Harms nobody. */
        SHROUD(Weight.LIGHT, Pose.REAR_BACK),
        /** Stillwarden: three legs come down one after another, each on a spot it lights first. Keep moving, or brace. */
        STILTS(Weight.HEAVY, Pose.REAR_UP),
        /** Stillwarden: its lantern sweeps a line of burning light from one side to the other. Be behind it, or behind a stone. */
        LANTERN(Weight.HEAVY, Pose.HEAD_LOW),
        /** Stillwarden: one long weightless step that ends in a ring of dust. Walk out from under it, or jump. */
        DUST_STEP(Weight.HEAVY, Pose.CROUCH),
        /** Stillwarden: its lantern goes out, and only flashes show where its legs land. Harms nobody. */
        BLACKOUT(Weight.LIGHT, Pose.HEAD_LOW),
        /** Undertow: its tail slaps up a wave that rolls out ahead. Stand on dry land, or jump it where there is no water. */
        TAIL_WAVE(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Undertow: a bite that holds on and rolls until it is hurt enough to let go. */
        DEATH_ROLL(Weight.HEAVY, Pose.REAR_BACK),
        /** Cinderback: its vents cough up burning rocks. Each spot glows before one lands on it. */
        EMBERS(Weight.HEAVY, Pose.REAR_UP),
        /** Cinderback: walks a line that stays hot behind it for a while. Brace it, or step aside; don't cross. */
        LAVA_TRAIL(Weight.HEAVY, Pose.HEAD_LOW),
        /** Cinderback: pulls in its legs and drops flat, and the ground jumps. So should you. */
        SHELL_DROP(Weight.HEAVY, Pose.REAR_UP),
        /** Cinderback: seals its vents, swells, and bursts in three rings of fire. Stand between two of them. */
        ERUPT(Weight.SIGNATURE, Pose.CROUCH),
        /** Old Rime: pushes a wall of snow ahead of it as it walks. Go round it, not back. */
        PLOUGH(Weight.HEAVY, Pose.HEAD_LOW),
        /** Old Rime: freezing breath that slows whoever stands in it more and more. Get out of its cone. */
        BLAST(Weight.HEAVY, Pose.REAR_BACK),
        /** Old Rime: a stomp so heavy that nobody can jump once it has landed. Jump early. */
        HEAVY_STOMP(Weight.HEAVY, Pose.REAR_UP),
        /** Old Rime: trumpets, and three mammoths of ice run past it in lanes. Stand between two of them. */
        HERD(Weight.SIGNATURE, Pose.REAR_UP),
        /** Gloamjaw ({@link ApexMoves}): its light draws in whoever looks at it, and then it bites. Look away. */
        LURE(Weight.HEAVY, Pose.REAR_UP),
        /** Gloamjaw: spits glowing caps that lie about and burst under whoever treads on them. */
        SPORES(Weight.HEAVY, Pose.REAR_BACK),
        /** Gloamjaw: its hood opens, and it strikes far ahead in a narrow line. One step aside is enough. */
        HOOD(Weight.HEAVY, Pose.REAR_BACK),
        /** Gloamjaw: gone, and three lights hang round you. The one that sways is on its head: hit that. Harms nobody. */
        FALSE_LIGHTS(Weight.LIGHT, Pose.HEAD_LOW),
        /** Highwing: three beats of its wings, each a gust that throws you back. Brace, or stand behind an arch. */
        GALE(Weight.HEAVY, Pose.REAR_UP),
        /** Highwing: a fan of feathers that stick in the ground, and then fly back to it. Dodge them twice. */
        FEATHERS(Weight.HEAVY, Pose.REAR_BACK),
        /** The Keeper: three hammer blows to a steady beat. Back off, or parry one to end it. */
        HAMMERS(Weight.HEAVY, Pose.REAR_UP),
        /** The Keeper: fire runs along a crack in the floor, and the crack bends once, towards you. */
        FORGE_LINE(Weight.HEAVY, Pose.REAR_UP),
        /** The Keeper: plunges its hot hammers into the ground, and steam hides everything for a while. */
        QUENCH(Weight.HEAVY, Pose.HEAD_LOW),
        /** The Keeper: beats its hammers white hot, to fight as three other apexes do. Harms nobody. */
        REFORGE(Weight.LIGHT, Pose.REAR_UP),
        /** Dunesting Tyrant ({@link ApexMoves}): its sting hangs over you, follows you, and stabs. Get out from under it as it glints, and it sticks in the ground: in rock for longest. */
        STING(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Dunesting Tyrant: a quick snap, and then it comes after you with the real one. Parry that and its jaws stay open. */
        CLAMP(Weight.HEAVY, Pose.HEAD_LOW),
        /** Dunesting Tyrant: sinks into the sand, and bursts up under whoever it was after. Stand on rock, or keep moving. */
        SAND_SWIM(Weight.HEAVY, Pose.CROUCH),
        /** Dunesting Tyrant: the ground slides towards its jaws. Climb onto a fallen pillar. Harms nobody by itself. */
        SINKHOLE(Weight.LIGHT, Pose.CROUCH),
        /** Rootcrown Hart ({@link ApexMoves}): hooks its antlers low and throws whoever stands before it. Brace, or be at its hind legs. */
        TOSS(Weight.HEAVY, Pose.HEAD_LOW),
        /** Rootcrown Hart: rows of roots come up one after another, each with a gap. Find the gap, or a trunk to stand behind. */
        ROOT_ROWS(Weight.HEAVY, Pose.REAR_UP),
        /** Rootcrown Hart: its leaves fall in a wide ring, and cut. Under its chin there are none. */
        LEAF_FALL(Weight.HEAVY, Pose.REAR_BACK),
        /** Rootcrown Hart: saplings spring up and heal it. Hit them or tread them down. Harms nobody. */
        OLD_GROWTH(Weight.LIGHT, Pose.REAR_UP),
        /** Miremother ({@link ApexMoves}): its tongue shoots out along a line and draws in whoever it hits. Hurt it, and it lets go. */
        TONGUE(Weight.HEAVY, Pose.REAR_BACK),
        /** Miremother: a high, slow leap that comes down in its shadow, and throws mud. */
        FLOP(Weight.HEAVY, Pose.CROUCH),
        /** Miremother: bubbles of gas that drift after you. Strike at one and it bursts early, harming nobody. */
        BUBBLES(Weight.HEAVY, Pose.HEAD_LOW),
        /** Miremother: three croaks, each reaching further. Up on a dry mound they do nothing. */
        CROAK(Weight.HEAVY, Pose.REAR_UP),
        /** Goldenreap ({@link ApexMoves}): one very quick snap of a scythe. Watch for the glint. */
        SCYTHE(Weight.LIGHT, Pose.REAR_BACK),
        /** Goldenreap: left, right, left, a step forward with each cut. Step in on the side it has just cut. */
        MOW(Weight.HEAVY, Pose.REAR_UP),
        /** Goldenreap: hops over you in a cloud of chaff, and cuts all round where it lands. */
        HUSK(Weight.HEAVY, Pose.CROUCH),
        /** Goldenreap: goes quite still, and strikes the first to move. If nobody does, it is left wide open. */
        STILLNESS(Weight.HEAVY, Pose.REAR_UP),
        /** Sunmane Sovereign ({@link ApexMoves}): one paw, then the other, and the second throws. Parry that one. */
        SWAT(Weight.HEAVY, Pose.REAR_BACK),
        /** Sunmane Sovereign: leaps at whoever stands furthest from the rest. Stay together, and off the mark where it lands. */
        PRIDE(Weight.HEAVY, Pose.CROUCH),
        /** Sunmane Sovereign: runs round you with its tail in the dry grass, and what it ran over burns. Go out where the ring is open. */
        GRASS_FIRE(Weight.HEAVY, Pose.HEAD_LOW),
        /** Sunmane Sovereign: its mane blazes like the sun. Whoever is looking at it can't see for a while. */
        HIGH_NOON(Weight.HEAVY, Pose.REAR_UP),
        /** Nightbellow ({@link ApexMoves}): a roar that puts out every glow and stills every Echo for a while. Harms nobody. */
        SNUFF(Weight.HEAVY, Pose.REAR_UP),
        /** A worn-down Burrowing Giant's answer to a shooter: it goes under and comes up beneath them. Walk off the shaking ground. */
        UPHEAVAL(Weight.HEAVY, Pose.CROUCH),
        /** Wreckback ({@link ApexMoves}): shuts its great claw in front of it. What hits that bounces off, so go round; then it slams open. */
        DOOR_SHUT(Weight.HEAVY, Pose.CROUCH),
        /** Wreckback: an anchor on its chain, in half a circle before it. Jump it, or stand inside. */
        ANCHOR(Weight.HEAVY, Pose.REAR_BACK),
        /** Wreckback: three barrels roll out. Hit one back at it. */
        BROADSIDE(Weight.HEAVY, Pose.HEAD_LOW),
        /** Wreckback: climbs out of its shell and leaves it there. */
        ABANDON(Weight.HEAVY, Pose.REAR_UP),
        /** Wreckback, out of its shell: runs at you sideways, fast and soft all round. */
        SCUTTLE(Weight.HEAVY, Pose.CROUCH),
        /** Wreckback: goes back for its shell. Stand in its way and it stays out, and open. */
        HOMEWARD(Weight.HEAVY, Pose.HEAD_LOW),
        /** Screeback ({@link ApexMoves}): rolls at you in a ball, and once more off the edge of its ring. A boulder cracks its shell. */
        ROLL_UP(Weight.HEAVY, Pose.CROUCH),
        /** Screeback: shakes loose a fan of slates. Where they were it is soft for a while. */
        SLATES(Weight.HEAVY, Pose.REAR_UP),
        /** Screeback: both long claws straight down. Slow, and easy to parry. */
        DIG(Weight.HEAVY, Pose.REAR_BACK),
        /** Screeback: a wave of rocks all round it. Hide behind a boulder. */
        LANDSLIDE(Weight.HEAVY, Pose.REAR_UP),
        /** Dunesting Tyrant: its tail blade cuts low and a wave of sand runs out from it. Jump it, brace, or get behind a pillar. */
        SAND_SCYTHE(Weight.HEAVY, Pose.TAIL_HIGH),
        /** Tidecrown Elder: it draws the water down a line into its mouth, and bites whoever comes with it. Swim out of the line, to either side or up or down. */
        RIPTIDE(Weight.HEAVY, Pose.HEAD_LOW),
        /** Tidecrown Elder: it rises over you and comes down where you were. Swim out from under it. */
        CROWN_DIVE(Weight.HEAVY, Pose.REAR_UP),
        /** Tidecrown Elder: three rings run out from it, each further, at its own depth. Swim over or under them. */
        TIDE_RING(Weight.HEAVY, Pose.TAIL_HIGH);

        public final Weight weight;
        public final Pose pose;

        Kind(Weight weight, Pose pose) {
            this.weight = weight;
            this.pose = pose;
        }

        /** It never takes the last point of health ({@link WeaponRules}). */
        public boolean stuns() { return this == STUN_BOLT || this == STUN_FAN || this == STUN_JAB || this == STUN_SWEEP; }

        /** The id parts use for this move in their JSON {@code "moves"} list, e.g. "primordia:gore_sweep". */
        public String id() {
            return "primordia:" + name().toLowerCase(java.util.Locale.ROOT);
        }

        public static java.util.Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return java.util.Optional.of(k);
            return java.util.Optional.empty();
        }

        public static Kind of(int ordinal) {
            Kind[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : SNAP;
        }
    }

    // ---- shapes -------------------------------------------------------------------------------------------

    public enum Area { CONE, REAR_ARC, RING, LINE }

    /**
     * Where a move hits and how hard.
     *
     * @param area        cone in front, arc behind, ring round the body, or a line ahead
     * @param angle       full width of a cone or arc, degrees
     * @param reach       how far past the edge of the attacker's body it reaches, blocks (the ring's radius)
     * @param damage      times the creature's attack
     * @param knockback   push away from the attacker (vanilla knockback units)
     * @param lift        upward throw, blocks per tick
     * @param breaksShield a raised shield doesn't stop it: the shield is knocked aside, as an axe does
     * @param blockable   a brace or parry can stop it (it glints white); false glints red: get out of its way
     */
    public record Shape(Area area, double angle, double reach, double damage, double knockback, double lift, boolean breaksShield,
                        boolean blockable) {
        Shape(Area area, double angle, double reach, double damage, double knockback, double lift, boolean breaksShield) {
            this(area, angle, reach, damage, knockback, lift, breaksShield, true);
        }
    }

    /** The shape of each part move (step 2). Step 1 moves keep their own handling. */
    public static Shape shape(Kind k) {
        return switch (k) {
            case CRUNCH -> new Shape(Area.CONE, 60, 1.5, 1.75, 0.4, 0, true);
            case GORE_SWEEP -> new Shape(Area.CONE, 150, 2.2, 1.5, 1.2, 0.45, false);
            case DOUBLE_SWIPE -> new Shape(Area.CONE, 120, 1.7, 0.55, 0.3, 0, false); // each of two swipes: armour takes more from two small hits than from one
            case TAIL_SLAM -> new Shape(Area.REAR_ARC, 180, 2.2, 1.5, 1.4, 0.2, false);
            case STOMP -> new Shape(Area.RING, 360, 3.0, 1.5, 0.8, 0.35, true, false);
            case BREAK_CRUNCH -> new Shape(Area.CONE, 60, 1.5, 1.75, 0.4, 0, true, false);
            case SHOVE -> new Shape(Area.CONE, 90, 1.7, 1.0, 1.8, 0.2, true, false);
            case QUAKE -> new Shape(Area.RING, 360, BossReach.QUAKE_RANGE, 0.5, 1.2, 0.4, true, false);
            case FURY -> new Shape(Area.RING, 360, BossPhases.ROAR_REACH, 0, 0, BossPhases.ROAR_LIFT, false, false);
            case PULL -> new Shape(Area.RING, 360, WaterAndAir.PULL_REACH, 0, 0, 0, false, false);
            case EARTH -> new Shape(Area.CONE, SNAP_CONE, 1.0, 0.8, 0.5, 0.1, false);
            case CHARGE -> new Shape(Area.LINE, 0, 1.5, 1.4, 2.0, 0, true, false);
            case CLEAVE -> new Shape(Area.CONE, 100, 2.4, 1.75, 0.4, 0, false);
            case HAMMER -> new Shape(Area.CONE, 70, 1.7, 2.0, 1.6, 0.1, true);
            case STUN_JAB -> new Shape(Area.CONE, 60, 1.7, 1.6, 0.2, 0, false);
            case STUN_SWEEP -> new Shape(Area.CONE, 150, 2.2, 1.2, 0.6, 0, false);
            case FURROW -> new Shape(Area.LINE, 0, ApexMoves.FURROW_REACH, 1.3, 0.5, 0.4, true, false);
            case WHIRL -> new Shape(Area.RING, 360, 2.4, 1.4, 1.5, 0.2, false);
            case DUST_KICK -> new Shape(Area.REAR_ARC, 180, 0, 0, 0, 0, false);
            case DROP -> new Shape(Area.RING, 360, 1.4, 1.5, 1.0, 0.25, true, false);
            case SNARE -> new Shape(Area.RING, 360, 2.8, 0.6, 0, 0, true, false);
            case RAKE -> new Shape(Area.CONE, 110, 1.8, 0.5, 0.2, 0, false); // each of three
            case AVALANCHE -> new Shape(Area.RING, 360, ApexMoves.AVALANCHE_REACH, 1.3, 0.6, 0.35, true, false);
            case BOULDER -> new Shape(Area.CONE, SNAP_CONE, 1.0, 1.1, 0.9, 0.1, false);
            case HUG -> new Shape(Area.CONE, 90, 1.5, 0.5, 0, 0, true, false);
            case REAP -> new Shape(Area.CONE, 200, 4.0, 1.7, 1.0, 0.1, true, false);
            case GRASP -> new Shape(Area.CONE, SNAP_CONE, ApexMoves.GRASP_RADIUS, 0.8, 0.2, 0.3, true, false);
            case SHROUD -> new Shape(Area.RING, 360, 0, 0, 0, 0, false);
            case STILTS -> new Shape(Area.CONE, 360, ApexMoves.STILT_RANGE, 0.7, 0.3, 0, false); // each of three
            case LANTERN -> new Shape(Area.CONE, ApexMoves.BEAM_SWEEP, ApexMoves.BEAM_REACH, 0.9, 0.2, 0, true, false);
            case DUST_STEP -> new Shape(Area.RING, 360, 3.0, 1.2, 0.8, 0.3, true, false);
            case TAIL_WAVE -> new Shape(Area.CONE, 140, ApexMoves.WAVE_REACH, 1.1, 1.5, 0.3, true, false);
            case DEATH_ROLL -> new Shape(Area.CONE, 80, 1.5, 0.5, 0, 0, true, false);
            case EMBERS -> new Shape(Area.CONE, SNAP_CONE, ApexMoves.EMBER_RADIUS, 0.8, 0.4, 0.15, true, false);
            case LAVA_TRAIL -> new Shape(Area.CONE, 100, 0.8, 0.9, 1.0, 0.1, false);
            case SHELL_DROP -> new Shape(Area.RING, 360, 4.0, 1.4, 1.0, 0.35, true, false);
            case ERUPT -> new Shape(Area.RING, 360, ApexMoves.ERUPT_RINGS[ApexMoves.ERUPT_RINGS.length - 1], 1.4, 0.4, 0.35, true, false);
            case PLOUGH -> new Shape(Area.CONE, 120, 1.6, 0.9, 0, 0, true, false);
            case BLAST -> new Shape(Area.CONE, 60, 7.0, 0.25, 0, 0, true, false); // three times to whoever stands in it all along
            case HEAVY_STOMP -> new Shape(Area.RING, 360, ApexMoves.HEAVY_REACH, 1.5, 0.8, 0.3, true, false);
            case HERD -> new Shape(Area.LINE, 0, ApexMoves.HERD_REACH, 1.3, 1.6, 0.3, true, false);
            case LURE -> new Shape(Area.CONE, 90, 1.6, 1.2, 0.4, 0, false);
            case SPORES -> new Shape(Area.CONE, SNAP_CONE, ApexMoves.CAP_RADIUS, 0.7, 0.4, 0.2, true, false);
            case HOOD -> new Shape(Area.CONE, 24, ApexMoves.HOOD_REACH, 1.6, 0.8, 0.1, true);
            case GALE -> new Shape(Area.CONE, 110, ApexMoves.GALE_REACH, 0.3, 0, 0, false); // each of three
            case FEATHERS -> new Shape(Area.CONE, ApexMoves.FEATHER_FAN, ApexMoves.FEATHER_REACH, 0.7, 0.2, 0, false); // out, and back
            case HAMMERS -> new Shape(Area.CONE, 90, 2.0, 0.7, 0.3, 0, false); // each of three
            case FORGE_LINE -> new Shape(Area.LINE, 0, ApexMoves.CRACK_REACH, 1.2, 0.4, 0.35, true, false);
            case QUENCH -> new Shape(Area.RING, 360, 3.0, 1.0, 1.2, 0.2, false);
            case STING -> new Shape(Area.CONE, 360, ApexMoves.STING_REACH, 1.5, 0.3, 0.1, true, false);
            case CLAMP -> new Shape(Area.CONE, 90, ApexMoves.CLAMP_REACH, 0.6, 0.3, 0, false); // the second does ApexMoves.CLAMP_HARDER times as much
            case SAND_SWIM -> new Shape(Area.RING, 360, ApexMoves.SWIM_BURST, 1.4, 0.8, 0.45, true, false);
            case SAND_SCYTHE -> new Shape(Area.CONE, ApexMoves.SCYTHE_ANGLE, ApexMoves.SCYTHE_REACH, 1.0, 0.9, 0.25, false);
            case UPHEAVAL -> new Shape(Area.RING, 360, 1.2, 1.3, 0.8, 0.6, true, false);
            case TOSS -> new Shape(Area.CONE, 110, 2.0, 1.4, 0.4, 0.75, false);
            case ROOT_ROWS -> new Shape(Area.CONE, 180, ApexMoves.ROOT_REACH, 1.0, 0.2, 0.45, true, false); // each row
            case LEAF_FALL -> new Shape(Area.RING, 360, ApexMoves.LEAF_REACH, 0.4, 0, 0, true, false); // each of three cuts
            case TONGUE -> new Shape(Area.CONE, 14, ApexMoves.TONGUE_REACH, 0.3, 0, 0, false);
            case FLOP -> new Shape(Area.RING, 360, ApexMoves.FLOP_RADIUS, 1.5, 0.9, 0.4, true, false);
            case BUBBLES -> new Shape(Area.RING, 360, ApexMoves.BUBBLE_RADIUS, 0.8, 0.5, 0.2, true, false);
            case CROAK -> new Shape(Area.RING, 360, ApexMoves.CROAK_REACH, 0.7, 0.7, 0.2, true, false); // each croak
            case SCYTHE -> new Shape(Area.CONE, 50, 2.6, 0.95, 0.3, 0, false);
            case MOW -> new Shape(Area.CONE, 200, 2.4, 0.9, 0.3, 0, false); // each cut, on its own side
            case HUSK -> new Shape(Area.RING, 360, 2.0, 1.0, 0.6, 0.2, true, false);
            case STILLNESS -> new Shape(Area.CONE, 360, ApexMoves.STILL_REACH, 1.8, 0.8, 0.2, true, false); // only the first to move
            case SWAT -> new Shape(Area.CONE, 120, 2.4, 0.8, 0.4, 0, false); // each paw
            case PRIDE -> new Shape(Area.RING, 360, ApexMoves.PRIDE_RADIUS, 1.4, 0.8, 0.3, true, false);
            case GRASS_FIRE -> new Shape(Area.CONE, 360, 0.5, 0.8, 0.8, 0.2, false); // being run into
            case DOOR_SHUT -> new Shape(Area.CONE, 120, 2.6, 1.3, 1.3, 0.2, false); // as it slams open
            case ANCHOR -> new Shape(Area.CONE, ApexMoves.ANCHOR_ANGLE, ApexMoves.ANCHOR_REACH, 1.4, 1.2, 0.2, true, false);
            case BROADSIDE -> new Shape(Area.RING, 360, ApexMoves.BARREL_RADIUS, 1.0, 0.8, 0.2, false); // each barrel
            case SCUTTLE -> new Shape(Area.CONE, 360, 0.5, 1.0, 0.6, 0, false); // being run into
            case ROLL_UP -> new Shape(Area.CONE, 360, 0.4, 1.3, 1.2, 0.35, true, false); // being rolled over
            case SLATES -> new Shape(Area.RING, 360, ApexMoves.SLATE_RADIUS, 0.9, 0.4, 0, false); // each slate
            case DIG -> new Shape(Area.CONE, 90, 2.6, 1.7, 0.6, 0, false);
            case LANDSLIDE -> new Shape(Area.RING, 360, ApexMoves.SLIDE_REACH, 1.6, 1.0, 0.4, true, false);
            case RIPTIDE -> new Shape(Area.CONE, 90, ApexMoves.RIP_BITE, 1.2, 0.4, 0, true, false);
            case CROWN_DIVE -> new Shape(Area.RING, 360, ApexMoves.DIVE_RADIUS, 1.5, 1.0, 0.3, true, false);
            case TIDE_RING -> new Shape(Area.RING, 360, ApexMoves.RING_REACH, 0.7, 0.8, 0, true, false); // each ring
            case BLACKOUT, FADE, WHITEOUT, FALSE_LIGHTS, REFORGE, SINKHOLE, OLD_GROWTH, HIGH_NOON, SNUFF, ABANDON, HOMEWARD -> new Shape(Area.RING, 360, 0, 0, 0, 0, false);
            case PIN -> new Shape(Area.CONE, 90, 1.2, 0.5, 0, 0, false);
            case GUARD -> new Shape(Area.CONE, 360, 6.0, 0, 0, 0, false);
            case NIP -> new Shape(Area.CONE, 90, 1.2, 0.6, 0.2, 0, false);
            case MAUL -> new Shape(Area.CONE, 90, 1.3, 1.0, 0.3, 0, false);
            default -> new Shape(Area.CONE, SNAP_CONE, 1.0, 1.0, 0.4, 0, false);
        };
    }

    /** Whether a move sweeps up whoever stands near, not only the one it is aimed at. */
    public static boolean wide(Kind k) {
        return switch (k) {
            case GORE_SWEEP, DOUBLE_SWIPE, TAIL_SLAM, STOMP, QUAKE, CHARGE, FURY, PULL, CLEAVE, STUN_SWEEP, FURROW, WHIRL, DROP, SNARE, RAKE, AVALANCHE, REAP,
                    STILTS, LANTERN, DUST_STEP, TAIL_WAVE, EMBERS, LAVA_TRAIL, SHELL_DROP, ERUPT, PLOUGH, BLAST, HEAVY_STOMP, HERD,
                    LURE, SPORES, GALE, FEATHERS, HAMMERS, FORGE_LINE, QUENCH, STING, CLAMP, SAND_SWIM, TOSS, ROOT_ROWS, LEAF_FALL, TONGUE, FLOP, BUBBLES, CROAK, MOW, HUSK, UPHEAVAL, SWAT, PRIDE, GRASS_FIRE,
                    DOOR_SHUT, ANCHOR, BROADSIDE, SCUTTLE, ROLL_UP, SLATES, DIG, LANDSLIDE, SAND_SCYTHE, RIPTIDE, CROWN_DIVE, TIDE_RING -> true;
            default -> false;
        };
    }

    /** Whether a move is meant for a raised guard: it goes through a brace and leaves whoever holds it Winded. */
    public static boolean breaksGuard(Kind k) { return k == Kind.BREAK_CRUNCH || k == Kind.SHOVE; }

    /** Ticks between the two swipes of a double swipe: no fewer, or the second lands while the first still protects whoever it hit. */
    public static final int SWIPE_GAP_TICKS = 10;
    /** How long a part move waits before it can be used again, ticks (the charge has its own). */
    public static final int PART_MOVE_COOLDOWN = 80;
    /** After a tail slam the creature's rear is soft for this long, ticks. */
    public static final int TAIL_SOFT_TICKS = 60;
    /** A stomp misses anyone this high off the ground as it lands (jumped). */
    public static final double STOMP_JUMP_CLEARANCE = 0.4;

    /**
     * True if a target is caught by a move. {@code (dx, dz)} is from the attacker's centre to the target's,
     * {@code dy} how far the target's feet are above the attacker's.
     */
    public static boolean hits(Kind k, double yawDeg, double dx, double dz, double dy, double attackerRadius, double targetRadius,
                               boolean targetOnGround) {
        return hits(shape(k), k, yawDeg, dx, dz, dy, attackerRadius, targetRadius, targetOnGround);
    }

    /** The same for a move whose shape isn't quite its kind's, such as a crafted tail's slam. */
    public static boolean hits(Shape s, Kind k, double yawDeg, double dx, double dz, double dy, double attackerRadius, double targetRadius,
                               boolean targetOnGround) {
        double dist = Math.hypot(dx, dz);
        if (dist - targetRadius > attackerRadius + s.reach()) return false;
        if (Math.abs(dy) > 2.5) return false;
        if (k == Kind.REAP && dist < attackerRadius + ApexMoves.REAP_INSIDE) return false;
        return switch (s.area()) {
            case CONE -> inCone(yawDeg, dx, dz, s.angle(), targetRadius, attackerRadius * 0.5);
            case REAR_ARC -> inCone(yawDeg + 180, dx, dz, s.angle(), targetRadius, attackerRadius * 0.5);
            case RING -> targetOnGround || dy < STOMP_JUMP_CLEARANCE;
            case LINE -> onLine(yawDeg, dx, dz, attackerRadius + s.reach() + 1, (k == Kind.FURROW ? ApexMoves.FURROW_HALF_WIDTH : attackerRadius) + targetRadius);
        };
    }

    /**
     * Picks the move to make on a target already in melee reach: the tail slam if the target is behind and the
     * body has one; otherwise a ready part move that isn't the heavy move it just made (never the same heavy move
     * twice in a row), else a plain snap. Moves keep their order in {@code moves}, which follows the parts.
     *
     * @param moves     what the body has ({@link #movesFor})
     * @param targetAt  where the target stands relative to the body's facing
     * @param last      the move it made last (SNAP when none)
     * @param ready     whether a move's recharge is over
     */
    public static Kind chooseMelee(List<Kind> moves, Zone targetAt, Kind last, java.util.function.Predicate<Kind> ready) {
        if (targetAt == Zone.REAR) {
            return moves.contains(Kind.TAIL_SLAM) && ready.test(Kind.TAIL_SLAM) ? Kind.TAIL_SLAM : Kind.SNAP;
        }
        for (Kind k : moves) {
            if (!MELEE_PART_MOVES.contains(k) || k == Kind.TAIL_SLAM || !ready.test(k)) continue;
            if (k == last && k.weight != Weight.LIGHT) continue;
            return k;
        }
        return Kind.SNAP;
    }

    /** Part moves made from melee range (the charge is made from further off). */
    public static final Set<Kind> MELEE_PART_MOVES = java.util.EnumSet.of(Kind.CRUNCH, Kind.GORE_SWEEP, Kind.DOUBLE_SWIPE,
            Kind.TAIL_SLAM, Kind.STOMP, Kind.CLEAVE, Kind.HAMMER, Kind.STUN_JAB, Kind.STUN_SWEEP, Kind.WHIRL, Kind.FURROW, Kind.SNARE, Kind.RAKE, Kind.AVALANCHE, Kind.HUG, Kind.REAP,
            Kind.STILTS, Kind.LANTERN, Kind.TAIL_WAVE, Kind.DEATH_ROLL, Kind.LAVA_TRAIL, Kind.SHELL_DROP, Kind.PLOUGH, Kind.BLAST, Kind.HEAVY_STOMP,
            Kind.HOOD, Kind.GALE, Kind.FEATHERS, Kind.HAMMERS, Kind.FORGE_LINE, Kind.QUENCH, Kind.STING, Kind.CLAMP, Kind.TOSS, Kind.ROOT_ROWS, Kind.LEAF_FALL, Kind.TONGUE, Kind.SCYTHE, Kind.MOW, Kind.HUSK, Kind.SWAT, Kind.DOOR_SHUT, Kind.ANCHOR, Kind.SLATES, Kind.DIG, Kind.TIDE_RING);

    /** The creature stops turning this many ticks before a light strike: its aim is locked. */
    public static final int AIM_LOCK_LIGHT = 4;
    /** The same before a wild creature's heavy or signature strike: bigger hits leave longer to step aside. */
    public static final int AIM_LOCK_HEAVY = 6;
    /** Hits on a spent or stunned creature: guards are off and everything does this much more. */
    public static final double OPEN_MULTIPLIER = 1.5;
    /** A charge that runs into a solid block stuns the charger this long (3 s), fully open. */
    public static final int WALL_STUN_TICKS = 60;
    /** A snap reaches this wide a cone in front (degrees, full angle). */
    public static final double SNAP_CONE = 60;
    /** A leap that is still in the air after this long counts as over (a safety net, ticks). */
    public static final int LEAP_TIMEOUT_TICKS = 40;
    /** The charge runs at this speed (blocks per tick) for its {@code CHARGE_TICKS}: about 11 blocks. */
    public static final double CHARGE_RUN_SPEED = 0.55;
    /** The charge only counts a wall after it has run this many ticks, so a creature starting by a wall isn't stunned. */
    public static final int CHARGE_WALL_GRACE = 3;
    /** A pounce that lands on its target bites for this times the creature's attack. */
    public static final double POUNCE_DAMAGE = 1.5;

    /**
     * The moves a wild body has, from its parts' abilities. Every body can snap; bite parts lunge; jumper legs
     * pounce instead of lunging; a spit gland spits; intimidating parts roar. The apex charge comes from its rank.
     */
    public static List<Kind> movesFor(Set<String> abilities) {
        return movesFor(abilities, List.of());
    }

    /**
     * As above, plus the moves the parts name in their JSON ({@code "moves": ["primordia:gore_sweep"]}), in part
     * order, each once. Unknown ids are skipped, so a datapack can name moves a later version adds.
     */
    public static List<Kind> movesFor(Set<String> abilities, List<String> partMoves) {
        List<Kind> out = new ArrayList<>();
        for (String id : partMoves) byId(id).filter(k -> !out.contains(k)).ifPresent(out::add);
        out.addAll(0, baseMoves(abilities));
        return List.copyOf(new java.util.LinkedHashSet<>(out));
    }

    private static Optional<Kind> byId(String id) { return Kind.byId(id); }

    private static List<Kind> baseMoves(Set<String> abilities) {
        List<Kind> out = new ArrayList<>();
        out.add(Kind.SNAP);
        if (abilities.contains(Abilities.POUNCE)) out.add(Kind.POUNCE);
        else if (abilities.contains(Abilities.BITE)) out.add(Kind.LUNGE);
        Shot.of(abilities).ifPresent(s -> out.add(s.kind));
        if (abilities.contains(Abilities.INTIMIDATE)) out.add(Kind.ROAR);
        return out;
    }

    /**
     * Ticks a phase lasts, for the entity and the animator; 0 for a phase the move itself ends (the strike).
     *
     * @param relaxed the world setting "Relaxed fights": wild wind-ups are {@link #RELAXED_TELL} times as long
     */
    public static int duration(Kind k, Phase p, Tempo tempo, boolean relaxed) {
        return switch (p) {
            case TELL -> {
                int ticks = k == Kind.FURY ? BossPhases.ROAR_TELL_TICKS : k.weight.tell(tempo);
                yield relaxed && tempo != Tempo.TAME ? (int) Math.ceil(ticks * RELAXED_TELL) : ticks;
            }
            case RECOVERY -> k.weight.recovery;
            case STUNNED -> WALL_STUN_TICKS;
            default -> 0;
        };
    }

    /** Ticks before the strike at which the aim locks and the head glints. */
    public static int aimLock(Weight w, Tempo tempo) {
        return w == Weight.LIGHT || tempo == Tempo.TAME ? AIM_LOCK_LIGHT : AIM_LOCK_HEAVY;
    }

    /** True once the tell is close enough to the strike that the creature no longer turns. */
    public static boolean aimLocked(Weight w, Tempo tempo, int tellTicksLeft) {
        return tellTicksLeft <= aimLock(w, tempo);
    }

    /** A spent or stunned body is open: hits on it do {@link #OPEN_MULTIPLIER}x. */
    public static boolean open(Phase p) {
        return p == Phase.RECOVERY || p == Phase.STUNNED;
    }

    // ---- where things are ---------------------------------------------------------------------------------

    /** Where an attacker stands relative to a body's facing. */
    public enum Zone { FRONT, SIDE, REAR }

    /**
     * Which zone a point {@code (dx, dz)} away from a body facing {@code yawDeg} (Minecraft yaw: 0 = +z, 90 = -x)
     * is in: within 60 degrees of its facing is the front, more than 110 degrees off is the rear (as
     * {@link CompanionRules#isBehind}), the rest is a side.
     */
    public static Zone zone(double yawDeg, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return Zone.FRONT;
        double cos = (-Math.sin(Math.toRadians(yawDeg)) * dx + Math.cos(Math.toRadians(yawDeg)) * dz) / len;
        if (cos < -0.35) return Zone.REAR;
        if (cos >= 0.5) return Zone.FRONT;
        return Zone.SIDE;
    }

    /** Yaw (Minecraft degrees) that faces along {@code (dx, dz)}. */
    public static double yawToward(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Turns {@code from} toward {@code to} by at most {@code maxStep} degrees, the short way round. */
    public static double turnToward(double from, double to, double maxStep) {
        double d = wrap(to - from);
        return from + Math.max(-maxStep, Math.min(maxStep, d));
    }

    /**
     * True if a target whose centre is {@code (dx, dz)} away, with a body {@code targetRadius} blocks across from
     * its centre, is inside a cone {@code coneDeg} wide in front of a body facing {@code yawDeg}. A target already
     * overlapping the attacker ({@code distance <= attackerRadius}) is always in.
     */
    public static boolean inCone(double yawDeg, double dx, double dz, double coneDeg, double targetRadius, double attackerRadius) {
        double dist = Math.hypot(dx, dz);
        if (dist <= attackerRadius) return true;
        double off = Math.abs(wrap(yawToward(dx, dz) - yawDeg));
        double widen = Math.toDegrees(Math.atan2(targetRadius, dist));
        return off <= coneDeg / 2 + widen;
    }

    /**
     * True if a point {@code (dx, dz)} from where a line move started is within {@code halfWidth} of the line
     * running along {@code yawDeg}, ahead of the start and no further than {@code length}.
     */
    public static boolean onLine(double yawDeg, double dx, double dz, double length, double halfWidth) {
        double fx = -Math.sin(Math.toRadians(yawDeg)), fz = Math.cos(Math.toRadians(yawDeg));
        double along = fx * dx + fz * dz;
        if (along < 0 || along > length) return false;
        double across = Math.abs(fx * dz - fz * dx);
        return across <= halfWidth;
    }

    // ---- guarded and soft sides (step 2) ------------------------------------------------------------------

    /** Which side of the body a part armours. Parts name it in their JSON: {@code "guard": "front"}. */
    public enum Guard {
        NONE, FRONT, REAR;

        public static Guard parse(String s) {
            for (Guard g : values()) if (g.name().equalsIgnoreCase(s)) return g;
            return NONE;
        }
    }

    /** How a hit landed, which sets its damage and its sound. */
    public enum HitKind {
        /** On an armoured side: clank and sparks. */
        GUARDED(0.7),
        PLAIN(1.0),
        /** On the soft side: a thud and a crit burst. */
        SOFT(1.25),
        /** On a spent or stunned body: guards are off. */
        OPEN(OPEN_MULTIPLIER);

        public final double multiplier;

        HitKind(double multiplier) { this.multiplier = multiplier; }
    }

    /**
     * A body's guarded and soft sides, from its parts. A plain body is soft at the rear. Plates and armoured legs
     * guard the front; a shell or back spikes guard the rear, and then the sides become the soft spot. The same
     * rule covers wild creatures and the body you play.
     */
    public record Sides(boolean front, boolean rear) {
        public static final Sides PLAIN = new Sides(false, false);

        public static Sides of(Collection<Guard> guards) {
            return new Sides(guards.contains(Guard.FRONT), guards.contains(Guard.REAR));
        }

        /** The soft zone: the rear, or the sides when the rear is armoured. */
        public Zone soft() {
            return rear ? Zone.SIDE : Zone.REAR;
        }

        /**
         * How a hit from {@code zone} lands. An open body takes everything as open; a tail that just slammed
         * leaves the rear soft even when it is armoured.
         */
        public HitKind hit(Zone zone, boolean open, boolean rearExposed) {
            if (open) return HitKind.OPEN;
            if (zone == Zone.REAR && rearExposed) return HitKind.SOFT;
            if ((zone == Zone.FRONT && front) || (zone == Zone.REAR && rear)) return HitKind.GUARDED;
            if (zone == soft()) return HitKind.SOFT;
            return HitKind.PLAIN;
        }
    }

    /**
     * What a body brings to a fight: its moves and its sides, from its parts.
     *
     * @param blunt the kinds of blow it lands with a blunt part ({@link KnockoutRules})
     */
    public record Body(List<Kind> moves, Sides sides, Set<String> abilities, Set<Kind> blunt) {
        public static final Body PLAIN = new Body(List.of(Kind.SNAP), Sides.PLAIN, Set.of());

        public Body(List<Kind> moves, Sides sides, Set<String> abilities) {
            this(moves, sides, abilities, Set.of());
        }

        public Body(List<Kind> moves, Sides sides) {
            this(moves, sides, Set.of());
        }

        public static Body of(dev.primordia.core.genome.Genome genome, dev.primordia.core.part.PartLookup parts) {
            Set<String> abilities = new java.util.HashSet<>();
            List<String> moves = new ArrayList<>();
            java.util.EnumSet<Guard> guards = java.util.EnumSet.noneOf(Guard.class);
            List<dev.primordia.core.part.PartDefinition> worn = new ArrayList<>();
            for (var p : genome.parts()) {
                var def = parts.get(p.partId()).orElse(null);
                if (def == null) continue;
                abilities.addAll(def.abilities());
                moves.addAll(def.moves());
                guards.add(def.guard());
                worn.add(def);
            }
            return new Body(movesFor(abilities, moves), Sides.of(guards), Set.copyOf(abilities), KnockoutRules.blunt(worn));
        }

        public boolean has(Kind k) { return moves.contains(k); }
    }

    // ---- skill-based bite ---------------------------------------------------------------------------------

    /** Bite parts (fangs, crusher) on a hit that lands on an open target or its soft side. */
    public static final double BITE_MULTIPLIER = CompanionRules.BITE_MULTIPLIER;

    /**
     * The bite bonus is earned, not rolled (decided 16 Dec 2026, replacing the 30% chance): a body with bite parts
     * does {@link #BITE_MULTIPLIER}x when the hit is soft or open. The same rule holds for creatures biting you, so
     * your own soft side is a weak spot too.
     */
    public static double biteMultiplier(boolean hasBite, HitKind hit) {
        if (!hasBite) return 1;
        return hit == HitKind.OPEN || hit == HitKind.SOFT ? BITE_MULTIPLIER : 1;
    }

    /** Step 1's form: open, or from behind a plain body. */
    public static double biteMultiplier(boolean hasBite, boolean targetOpen, Zone fromWhere) {
        return biteMultiplier(hasBite, Sides.PLAIN.hit(fromWhere, targetOpen, false));
    }

    static double wrap(double deg) {
        deg %= 360;
        if (deg >= 180) deg -= 360;
        if (deg < -180) deg += 360;
        return deg;
    }
}
