package dev.primordia.core.anim;

/**
 * The per-body animation state that turns movement into leg phase, stride, spine bend, the walk/idle blend,
 * air, water and sneak poses, landing squash and stair smoothing. One per animated body: a creature entity, or
 * a player who plays as their creature. Advance it once per game tick, then read an interpolated
 * {@link CreatureRig.Motion} each frame.
 */
public final class RigAnimator {
    /**
     * One tick of movement, in world units.
     *
     * @param dx          horizontal movement this tick, x
     * @param dz          horizontal movement this tick, z
     * @param dy          vertical movement this tick
     * @param onGround    whether the body stands on something
     * @param yawDeltaDeg body yaw change this tick, degrees, already wrapped to [-180, 180]
     * @param scale       how much bigger the body is drawn than its rig (1 for creature entities)
     * @param inWater     the body is in water
     * @param sneaking    the player is sneaking
     * @param gliding     the glide ability is holding the body up
     * @param ahead       how much of the movement goes the way the body faces, below 0 for backwards
     * @param climbing    the body hangs on a ladder or a vine
     */
    public record Move(double dx, double dz, double dy, boolean onGround, double yawDeltaDeg, double scale,
                       boolean inWater, boolean sneaking, boolean gliding, double ahead, boolean climbing) {
        /** A body that goes the way it faces. */
        public Move(double dx, double dz, double dy, boolean onGround, double yawDeltaDeg, double scale,
                    boolean inWater, boolean sneaking, boolean gliding) {
            this(dx, dz, dy, onGround, yawDeltaDeg, scale, inWater, sneaking, gliding, Math.hypot(dx, dz), false);
        }

        /** How much of a movement goes the way a body faces, by the game's yaw. */
        public static double ahead(double dx, double dz, double yawDeg) {
            return dz * Math.cos(Math.toRadians(yawDeg)) - dx * Math.sin(Math.toRadians(yawDeg));
        }

        public static Move walking(double dx, double dz, double dy, boolean onGround, double yawDeltaDeg) {
            return new Move(dx, dz, dy, onGround, yawDeltaDeg, 1, false, false, false);
        }
    }

    /**
     * What the game says about the body this tick, beyond movement: the inputs of the {@link Life} layer.
     *
     * @param hurtTime    vanilla's hurt countdown (10 on the hit, then down to 0)
     * @param activity    what the body is busy with
     * @param eating      eating right now (a player using food, a creature just fed)
     * @param celebrating a short celebration is playing (befriended, revived)
     * @param health      health as a fraction of max
     * @param happy       content: near its owner, being fed
     * @param mayRest     a still body may lie down on its own after a while (creatures at night)
     * @param npc         the body thinks for itself (creatures, not players)
     * @param combat      the move it is making, if any
     */
    public record Cues(int hurtTime, Activity activity, boolean eating, boolean celebrating, double health, boolean happy,
                       boolean mayRest, boolean npc, Combat combat) {
        public static final Cues NONE = new Cues(0, Activity.NONE, false, false, 1, false, false, false);

        public Cues(int hurtTime, Activity activity, boolean eating, boolean celebrating, double health, boolean happy,
                    boolean mayRest, boolean npc) {
            this(hurtTime, activity, eating, celebrating, health, happy, mayRest, npc, Combat.NONE);
        }
    }

    /**
     * A move in progress, for the attack poses.
     *
     * @param kind     the move
     * @param phase    tell, strike, recovery or stunned
     * @param progress how far through the phase (0..1)
     * @param length   the ticks it was sent with
     * @param blow     the kind of blow a troop makes, or null where nobody said
     * @param side     the side that blow comes from, or its guard is held to, as it has it itself; null for none
     */
    public record Combat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase,
                         double progress, int length, dev.primordia.core.battle.BlowKind blow, dev.primordia.core.battle.Side side) {
        public Combat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, double progress, int length, dev.primordia.core.battle.BlowKind blow) {
            this(kind, phase, progress, length, blow, null);
        }

        public Combat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, double progress, int length) {
            this(kind, phase, progress, length, null);
        }

        public Combat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, double progress) {
            this(kind, phase, progress, 0, null);
        }

        public static final Combat NONE = new Combat(dev.primordia.core.companion.MoveRules.Kind.SNAP,
                dev.primordia.core.companion.MoveRules.Phase.NONE, 0);
    }

    /** A creature that stands still this many ticks with rest allowed lies down. */
    static final int REST_AFTER = 300;
    /** A wet shake lasts this many ticks after leaving water. */
    static final int SHAKE_TICKS = 24;

    /** Strides lengthen up to this much at speed before the legs start stepping faster. */
    public static final double MAX_STRIDE = 1.7;
    /** Feet paddle at least this often (cycles per second) while swimming, even when holding still. */
    static final double IDLE_PADDLE = 0.8;
    /** Ticks off the ground before the legs tuck up, so walking off a stair edge doesn't twitch. */
    static final int AIR_DELAY = 3;
    /** For so many ticks after a swimmer's head and back come out of the water it still swims, unless it leaps out faster than this. */
    static final int BOBS = 8;
    static final double BREACH = 0.25;
    /** How fast a leap goes up or down, in blocks a tick, when its legs are stretched as far as they go. */
    private static final double LEAP_SPEED = 0.42;
    /** Faster up than any jump: the legs are flung out behind at once. */
    private static final double GREAT_LEAP = 0.45;

    private double cyclePhase, prevCyclePhase;
    private final SpineSpring spring = new SpineSpring();
    private double bend, prevBend, moving, prevMoving;
    private double stride = 1, prevStride = 1;
    private double rise = 1, prevRise = 1;
    private double airborne, prevAirborne, swim, prevSwim, crouch, prevCrouch, land, prevLand, glide, prevGlide;
    private double pitch, prevPitch;
    /** Falling fast enough to reach for the ground (0..1), and the countdown of the flare after touchdown (1..0). */
    private double descend, prevDescend, touchdown, prevTouchdown;
    /** Touchdown flare length, ticks. */
    static final int TOUCHDOWN_TICKS = 10;
    private int ticks, airTicks;
    private final Soar.Moves soar = new Soar.Moves();
    private final Carriage.Moves carriage = new Carriage.Moves();
    private final Flow.Moves flow = new Flow.Moves();
    private double ploughs;
    private boolean scrambles, slides;
    /** How much of a ladder the face of a ledge is: the body reaches up it and is over before it hangs there. */
    private static final double LEDGE = 0.6;
    /** Which way its legs step: 1 forward, -1 back. */
    private double way = 1;
    /** Ticks since it was in water off its feet. */
    private int dry = 1000;
    private boolean landing;
    private double lastAirDy;
    private double hurt, prevHurt, eat, prevEat, work, prevWork, celebrate, prevCelebrate, rest, prevRest, health = 1, prevHealth = 1,
            happy, prevHappy, windup, prevWindup, spent, prevSpent, stunned, prevStunned;
    private dev.primordia.core.companion.MoveRules.Pose pose = dev.primordia.core.companion.MoveRules.Pose.NONE;
    private int stillTicks, shakeTicks, wetTicks;
    private boolean npc;
    /** This body's seed and temperament, for its idle acts and sleeping side. */
    private long seed;
    /** How it fights if it is a troop, and what is told of that before each tick. */
    private final FightMoves fight = new FightMoves();
    private FightStyle.Kit kit;
    private boolean ready, swung, fallen;
    /** What it says with its body, for how long already, and the pose of that as it eases in and out. */
    private BodyTalk talk = BodyTalk.NONE;
    private double talked;
    private FightPose said = FightPose.NONE, prevSaid = FightPose.NONE;
    /** The work it does with a move of its own, for how many ticks, and the pose of that as it eases in and out. */
    private Activity toil = Activity.NONE;
    private int toiled;
    private FightPose toiling = FightPose.NONE, prevToiling = FightPose.NONE;
    /** The sculpted body it wears if it is an apex, or null, and where it is in a move that body makes its own way. */
    private String apex;
    /** It is out of its shell. */
    private boolean bare;
    private final ApexMotion.Clock apexMove = new ApexMotion.Clock();
    /** Ticks since it died, or -1; whether that is an apex's death; and how it held itself when it came. */
    private int dying = -1;
    private boolean greatDeath;
    private FightPose last = FightPose.NONE;
    private Personality personality = Personality.CURIOUS;
    private Personality.Act act = Personality.Act.NONE, queued = Personality.Act.NONE;
    private int actTick, actCount, idleTicks, nextActAt = 160;
    private double actBlend, prevActBlend;
    /** Visual-only offset that eases the body up after Minecraft's instant step-up onto stairs and slabs. */
    private double stepOffset, prevStepOffset;

    /** Sets this body's seed (its UUID bits), which picks its temperament. Cheap to call every tick. */
    public RigAnimator seed(long s) {
        if (s != seed) {
            seed = s;
            personality = Personality.of(s);
            nextActAt = (int) (20 * personality.pause(s, 0));
        }
        return this;
    }

    /** The temperament its body gives it ({@code core.companion.Nature}), in place of its seed's. Call it after {@link #seed}, every tick. */
    public RigAnimator temperament(Personality p) {
        personality = p;
        return this;
    }

    public Personality personality() { return personality; }

    /** Says which apex's sculpted body this is ({@link dev.primordia.core.look.ApexLook#of}), or null for any other. Call it before every tick. */
    public RigAnimator apex(String body) {
        apex = body;
        return this;
    }

    /** Says whether this body is out of its shell. Call it before every tick. */
    public RigAnimator bare(boolean on) {
        bare = on;
        return this;
    }

    /** Says how many ticks ago this body died, or -1 while it lives. Call it before every tick. */
    public RigAnimator dies(int ticks, boolean apex) {
        if (ticks >= 0 && dying < 0) last = life(0).fight();
        dying = ticks;
        greatDeath = apex;
        return this;
    }

    /**
     * Says how this body fights. Call it before every tick.
     *
     * @param kit   its troop's way of fighting, or null for no troop
     * @param ready whether there is a fight on
     * @param swung whether its arm began to swing this tick
     * @param fallen whether it is dead and falls down
     */
    public RigAnimator fights(FightStyle.Kit kit, boolean ready, boolean swung, boolean fallen) {
        this.kit = kit;
        this.ready = ready;
        this.swung = swung;
        this.fallen = fallen;
        return this;
    }

    /** A pose a staged moment puts it in, over all it would do of itself, or null for none. Told once a tick. */
    public RigAnimator staged(FightPose now) {
        prevStaged = staged == null ? now : staged;
        staged = now;
        return this;
    }

    private FightPose staged, prevStaged;

    /** Says what this body shows of itself, and for how many ticks already. Call it before every tick. */
    public RigAnimator talks(BodyTalk what, double ticks) {
        talk = what;
        talked = ticks;
        return this;
    }

    public BodyTalk talk() { return talk; }

    /** The work it does with a move of its own, and for how many ticks. */
    public Activity toil() { return toil; }

    public int toiled() { return toiled; }

    /** Whether the blow of its work landed this tick. */
    public boolean struck() { return WorkMoves.strikes(toil, toiled); }

    /** For previews and tests: which blow a troop makes next, by its name in {@link FightStyle}, and to which side. */
    public void nextBlow(String id, boolean right) { fight.next(id, right); }

    /** The blow a troop is making, or made last. */
    public String blow() { return fight.making(); }

    /** What it sounds like. */
    public Thud thud() { return fight.thud(); }

    /** A blow landed, its own or another's: a troop holds still for so many ticks. */
    public void hold(int ticks) { fight.hold(ticks); }

    /** Its blow was turned aside. */
    public void reel() { fight.reel(); }

    /** The names of the blows, or shots, a troop knows. */
    public static java.util.List<String> blows(FightStyle.Kit kit, boolean shoots) { return kit.knows(shoots).stream().map(FightBlow::id).toList(); }

    /** Older entry point: a creature walking on the ground at rig scale. */
    public void tick(GaitPlanner.GaitPlan plan, double dx, double dz, double dy, boolean onGround, double yawDeltaDeg) {
        tick(plan, 0, Move.walking(dx, dz, dy, onGround, yawDeltaDeg));
    }

    /**
     * @param plan       the body's gait plan (for step length and frequency)
     * @param bodyLength the spine length in rig units (sets the slither rate for legless bodies)
     * @param m          this tick's movement
     */
    public void tick(GaitPlanner.GaitPlan plan, double bodyLength, Move m) {
        tick(plan, bodyLength, m, Cues.NONE);
    }

    /**
     * @param cues hurt, activity and mood for the life layer
     */
    public void tick(GaitPlanner.GaitPlan plan, double bodyLength, Move m, Cues cues) {
        ticks++;
        double scale = m.scale() > 0 ? m.scale() : 1;
        // Gait runs in rig units, so a body drawn twice as big takes the same steps at half the rate.
        double speed = Math.sqrt(m.dx() * m.dx() + m.dz() * m.dz()) * 20.0 / scale;
        double turnRate = Math.toRadians(m.yawDeltaDeg()) * 20.0;

        // Turning on the spot shuffles the feet as if walking slowly.
        double turnSpeed = Math.abs(turnRate) * 0.25 * Math.max(plan.stepLength(), 0.2);
        double effective = Math.max(speed, Math.min(turnSpeed, 1.0));
        boolean climbs = m.climbing() && !m.onGround() && !m.inWater();
        if (climbs) effective = Math.abs(m.dy()) * 20.0 / scale; // hand over hand, as fast as it gets up or down

        // At the surface a swimmer bobs in and out of the water: it swims on.
        dry = m.onGround() || climbs ? 1000 : m.inWater() ? 0 : dry + 1;
        boolean water = !m.onGround() && (m.inWater() || dry <= BOBS && !m.gliding() && Math.abs(m.dy()) < BREACH);
        airTicks = m.onGround() || water || climbs ? 0 : airTicks + 1;
        boolean air = !m.onGround() && !water && !climbs && (airTicks >= AIR_DELAY || m.dy() > 0.05);

        prevStride = stride;
        flow.tick(climbs ? 0 : speed, plan.stepLength() / GaitPlanner.STEP, m.dy() / scale, turnRate, m.onGround(), m.inWater() || water, climbs, apex == null ? 1 : 0, m.gliding() ? ploughs : 0, slides && m.onGround(), Math.hypot(m.dx(), m.dz()));
        double duty = flow.next().duty(plan);
        stride += (Math.max(1 + 0.25 * flow.next().walk(), strideFor(plan, duty, effective)) - stride) * 0.2; // a walk is few long steps, not many short ones

        prevCyclePhase = cyclePhase;
        double freq;
        if (plan.legs().isEmpty()) freq = Math.min(3.0, effective / Math.max(0.2, 0.5 * bodyLength));
        else freq = plan.stepLength() <= 0 ? 0 : Math.min(4.0, effective * duty / (plan.stepLength() * stride));
        if (water) freq = Math.max(freq, IDLE_PADDLE + 0.8 * Math.min(effective, 2.0));
        // Backing up, the legs step backwards; coming down a ladder too.
        boolean back = climbs ? m.dy() < -0.01 : !water && speed > 0.2 && m.ahead() < -0.3 * Math.hypot(m.dx(), m.dz());
        way += ((back ? -1 : 1) - way) * 0.4;
        cyclePhase += freq / 20.0 * (1 - 0.8 * airborne) * (1 - flow.next().slide()) * way;
        // An apex's bearing is part of its sculpture and its fight.
        carriage.tick(apex == null && m.onGround() && !m.inWater() ? 1 : 0, m.ahead() * 20.0 / scale, turnRate, !climbs ? 0 : scrambles ? LEDGE : 1);

        prevMoving = moving;
        double movingTarget = smooth((effective - 0.05) / 0.5);
        moving += (movingTarget - moving) * 0.25;

        prevAirborne = airborne;
        // Legs tuck over a few ticks but reach for the ground at once on landing.
        airborne += ((air ? 1 : 0) - airborne) * (m.onGround() ? 0.7 : m.dy() > GREAT_LEAP || flow.next().pounce() > 0 ? 0.6 : 0.3);
        // Which way a leap goes: it begins with the push, however slowly the body gets away.
        prevRise = rise;
        rise = !air ? 1 : rise + (clamp(m.dy() / LEAP_SPEED, -1, 1) - rise) * 0.55;
        prevSwim = swim;
        swim += ((water ? 1 : 0) - swim) * 0.2;
        prevCrouch = crouch;
        crouch += ((m.sneaking() && m.onGround() ? 1 : 0) - crouch) * 0.3;
        prevGlide = glide;
        glide += ((m.gliding() && air ? 1 : 0) - glide) * (soar.flapping() ? 0.5 : 0.25);

        // Landing: the harder the fall, the deeper the squash; it springs back over a few ticks.
        prevLand = land;
        land *= 0.65;
        if (m.onGround() && lastAirDy < -0.25 && airTicks == 0 && prevAirborne > 0.5) land = Math.max(land, landSquash(lastAirDy));
        // Coming down out of the air: feet reach for the ground, then a flare (wings up, nose up) as they touch.
        prevDescend = descend;
        descend += ((air && (m.gliding() ? landing : m.dy() < -0.2) ? 1 : 0) - descend) * 0.25;
        prevTouchdown = touchdown;
        touchdown = Math.max(0, touchdown - 1.0 / TOUCHDOWN_TICKS);
        if (m.onGround() && prevAirborne > 0.5) touchdown = 1;
        lastAirDy = m.onGround() ? 0 : m.dy();

        // Swimmers and gliders tip their nose along their path.
        prevPitch = pitch;
        double horizontal = Math.sqrt(m.dx() * m.dx() + m.dz() * m.dz());
        double steepest = MAX_PITCH + (GLIDE_PITCH - MAX_PITCH) * glide * (1 - swim);
        double pitchTarget = Math.max(swim, glide) * clamp(Math.atan2(m.dy(), Math.max(horizontal, 0.05)), -steepest, steepest);
        // Wings carry a body with its nose a little above its path, except in a dive; and a wingbeat lifts it without standing it on its tail.
        pitchTarget = Math.min(pitchTarget + CARRIED * glide * (1 - swim) * (1 - smooth((-pitchTarget - 0.3) / 0.5)), MAX_PITCH);
        pitch += (pitchTarget - pitch) * 0.2;
        soar.tick(air, glide * (1 - swim), Math.atan2(m.dy(), Math.max(horizontal, 0.05)), turnRate, m.dy());

        // Turn rate drives the spine bend (degrees per tick -> radians per second).
        prevBend = bend;
        bend = spring.update(SpineSpring.targetForTurnRate(turnRate), 0.05);

        // Step-up smoothing: a sudden rise is cancelled visually, then eased out.
        prevStepOffset = stepOffset;
        if (m.dy() > 0.2 && m.dy() < 1.1 && m.onGround()) stepOffset -= m.dy();
        stepOffset *= 0.6;
        if (Math.abs(stepOffset) < 1e-3) stepOffset = 0;

        tickLife(cues == null ? Cues.NONE : cues, m, effective, plan, bodyLength);
    }

    private void tickLife(Cues c, Move m, double effective, GaitPlanner.GaitPlan plan, double bodyLength) {
        npc = c.npc();
        tickHands();
        prevHurt = hurt;
        // Snap into the flinch on the hit, ease out as the red flash fades.
        double hurtTarget = Math.max(0, Math.min(1, c.hurtTime() / 10.0));
        hurt += (hurtTarget - hurt) * (hurtTarget > hurt ? 0.8 : 0.3);
        prevEat = eat;
        eat += ((c.eating() ? 1 : 0) - eat) * 0.2;
        prevWork = work;
        work += ((c.activity() == Activity.WORK ? 1 : 0) - work) * 0.15;
        prevCelebrate = celebrate;
        celebrate += ((c.celebrating() || c.activity() == Activity.CELEBRATE ? 1 : 0) - celebrate) * 0.2;
        prevHealth = health;
        health += (Math.max(0, Math.min(1, c.health())) - health) * 0.1;
        prevHappy = happy;
        happy += ((c.happy() ? 1 : 0) - happy) * 0.05;

        prevSaid = said;
        FightPose says = talk.pose(talked, plan.legs().size());
        said = said.to(says, talk == BodyTalk.LOOKOUT ? Lookout.QUICK : talk == BodyTalk.DANCE || talk == BodyTalk.PLAYFUL ? 0.45 : 0.28);
        if (talk == BodyTalk.NONE && said.faint()) said = FightPose.NONE;

        Activity now = WorkMoves.has(c.activity()) ? c.activity() : Activity.NONE;
        toiled = now == toil ? toiled + 1 : 0;
        toil = now;
        prevToiling = toiling;
        toiling = toiling.to(WorkMoves.pose(toil, toiled), toil == Activity.NONE ? 0.25 : Math.min(0.9, 0.3 + 0.1 * toiled)); // eases into the first round, then keeps up
        if (toil == Activity.NONE && toiling.faint()) toiling = FightPose.NONE;

        // Moves: the tell builds up to the strike (eased, so it reads as a coil), snaps out on the strike; spent and
        // stunned ease in fast and out slowly as the body gets its breath back.
        Combat cb = c.combat() == null ? Combat.NONE : c.combat();
        var ph = cb.phase();
        boolean own = FightMoves.owns(kit, cb.kind(), ph); // a troop does it its own way
        fight.tick(kit, cb, cb.length(), new FightMoves.Tick(ready, swung, fallen, c.hurtTime(), c.celebrating(), moving * clamp((stride - 1) / 0.5, 0, 1), seed, plan, bodyLength));
        apexMove.tick(apex, cb);
        if (ph == dev.primordia.core.companion.MoveRules.Phase.TELL) pose = cb.kind().pose;
        double windTarget = !own && !apexMove.on() && ph == dev.primordia.core.companion.MoveRules.Phase.TELL ? smooth(0.35 + 0.65 * cb.progress()) : 0;
        prevWindup = windup;
        windup += (windTarget - windup) * (windTarget > windup ? 0.5 : 0.7);
        boolean open = dev.primordia.core.companion.MoveRules.open(ph);
        prevSpent = spent;
        spent += ((open ? own ? 0.4 : 1 : 0) - spent) * (open ? 0.5 : 0.15);
        boolean dazed = ph == dev.primordia.core.companion.MoveRules.Phase.STUNNED;
        prevStunned = stunned;
        stunned += ((dazed ? 1 : 0) - stunned) * (dazed ? 0.5 : 0.15);

        // Lie down after standing still a while (or when told to); any movement or hit gets the body up at once.
        boolean still = effective < 0.05 && m.onGround() && !m.inWater() && c.hurtTime() == 0 && c.activity() == Activity.NONE && !c.eating()
                && ph == dev.primordia.core.companion.MoveRules.Phase.NONE && !(kit != null && ready) && talk == BodyTalk.NONE;
        stillTicks = still ? stillTicks + 1 : 0;
        int restAfter = seed == 0 ? REST_AFTER : personality.restAfter;
        boolean aside = talk == BodyTalk.ASIDE && effective < 0.05 && m.onGround() && !m.inWater() && c.hurtTime() == 0;
        boolean resting = aside || c.activity() == Activity.REST || (c.mayRest() && stillTicks > restAfter);
        prevRest = rest;
        // Waking up slowly (not startled by a hit or by moving off) gets a stretch and a yawn.
        boolean calmWake = !resting && rest > 0.6 && still;
        rest += ((resting ? 1 : 0) - rest) * (aside ? 0.1 : resting ? 0.04 : calmWake ? 0.12 : 0.3);
        tickAct(c, still && !resting && rest < 0.3, calmWake);

        // Out of the water after a swim: shake it off.
        wetTicks = m.inWater() ? wetTicks + 1 : wetTicks;
        if (!m.inWater() && m.onGround() && wetTicks > 10) {
            shakeTicks = SHAKE_TICKS;
            wetTicks = 0;
        } else if (!m.inWater() && m.onGround()) {
            wetTicks = 0;
        }
        if (shakeTicks > 0) shakeTicks--;
    }

    /**
     * Idle acts: a creature that stands about plays one now and then, picked by its temperament. An act eases out
     * if the body moves or gets busy; the wait to the next starts when it ends.
     */
    private void tickAct(Cues c, boolean idle, boolean waking) {
        prevActBlend = actBlend;
        if (waking && npc && act != Personality.Act.STRETCH) {
            start(Personality.Act.STRETCH);
            queued = Personality.Act.YAWN;
        }
        if (act != Personality.Act.NONE) {
            boolean keep = idle || waking || act == Personality.Act.STRETCH && rest > 0.3;
            actBlend += ((keep ? 1 : 0) - actBlend) * (keep ? 0.35 : 0.3);
            actTick++;
            if (actTick >= act.seconds * 20 || (!keep && actBlend < 0.05)) {
                act = Personality.Act.NONE;
                actBlend = 0;
                idleTicks = 0;
                nextActAt = (int) (20 * personality.pause(seed, actCount));
                if (queued != Personality.Act.NONE && keep) start(queued);
                queued = Personality.Act.NONE;
            }
            return;
        }
        if (!npc || !idle) {
            idleTicks = 0;
            return;
        }
        if (++idleTicks >= nextActAt) start(personality.pick(seed, actCount++));
    }

    private void start(Personality.Act a) {
        act = a;
        actTick = 0;
        actBlend = Math.max(actBlend, 0.2);
    }

    /** An alpha's bearing: its head and tail high and its crest up, whatever it does that isn't a fight. */
    private static final FightPose PROUD = FightPose.of(FightPose.Ch.LEAN, 0.16, FightPose.Ch.HEAD, -0.22, FightPose.Ch.TAIL, 0.35, FightPose.Ch.FLARE, 0.6);
    private boolean proud;
    private int bearing;
    private FightPose poise = FightPose.NONE;

    /** How practised it is at each skill of the body ({@link dev.primordia.core.skill.Bearing#pack}); 0 for a body that moves as all do. */
    public void bears(int packed) {
        if (packed == bearing) return;
        bearing = packed;
        poise = Poise.of(packed);
    }

    public RigAnimator proud(boolean on) {
        proud = on;
        return this;
    }

    private double[] grips = {0, 0}, shut = {0, 0}, prevShut = {0, 0};

    /** Told before each tick: whether there is something in its right and its left hand. */
    public void holds(boolean right, boolean left) {
        grips = new double[]{right ? 1 : 0, left ? 1 : 0};
    }

    private Clip does, asked;
    private FightPose left = FightPose.NONE;
    private double age, prevAge, shown, prevShown, until;

    /**
     * Told before each tick: what it is doing, or null. A blow once begun is ended, and then the body settles; the same thing told again
     * goes round, and may be aimed elsewhere meanwhile.
     */
    public void does(Clip c) {
        asked = c;
    }

    private void tickClip() {
        prevAge = age;
        prevShown = shown;
        if (asked != null && does != null && asked.name.equals(does.name) && until == 0) does = asked;
        else if (asked != null && (does == null || !asked.name.equals(does.name) || shown < 0.7)) {
            left = clip(1);
            does = asked;
            age = prevAge = shown = prevShown = until = 0;
        }
        if (does == null) return;
        age++;
        if (asked == null && until == 0) until = does.leave == 0 ? age : age + (does.leave - does.phase(age) + (does.phase(age) > does.leave ? does.end - does.from : 0)) ;
        if (until > 0 && age >= until) {
            if (shown == 1) left = FightPose.NONE;
            shown = Math.max(0, shown - 0.17);
            if (prevShown == 0) does = null;
        } else shown = Math.min(1, shown + 0.34);
    }

    private FightPose clip(float pt) {
        if (does == null) return FightPose.NONE;
        double k = lerp(pt, prevShown, shown), t = prevAge + pt;
        return left.to(does.at(until > 0 && t > until ? does.phase(until) + Math.min(t - until, does.end - does.phase(until)) : does.phase(t)), k * k * (3 - 2 * k));
    }

    private void tickHands() {
        tickClip();
        prevShut = shut;
        shut = new double[]{shut[0] + (grips[0] - shut[0]) * 0.4, shut[1] + (grips[1] - shut[1]) * 0.4};
    }

    /** The life layer at a frame. */
    public Life life(float pt) {
        if (dying >= 0) {
            double t = dying + pt;
            FightPose p = DeathMotion.pose(apex, greatDeath, t);
            // The blow that did it still shows; everything else it was busy with stops.
            return new Life(lerp(pt, prevHurt, hurt), 0, 0, 0, 0, 0, 0, 0, false, 0, pose, 0, 0, Personality.Act.NONE, 0, 0, seed, t < 5 ? last.unwound().to(p, t / 5) : p, null);
        }
        // Whatever else is the matter with it waits: it neither limps nor lies down in the middle of a scene.
        if (staged != null) return new Life(0, 0, 0, 0, 0, 0, 1, 0, false, 0, pose, 0, 0, Personality.Act.NONE, 0, 0, seed, prevStaged.to(staged, pt), null);
        double shake = shakeTicks <= 0 ? 0 : Math.sin(Math.PI * Math.min(1, (shakeTicks - pt) / SHAKE_TICKS));
        // A dry shake to fluff up: the same twist, shorter.
        if (act == Personality.Act.SHAKE) shake = Math.max(shake, Math.sin(Math.PI * Math.min(1, (actTick + pt) / (act.seconds * 20))) * actBlend);
        FightPose body = apex != null ? apexMove.pose(pt) : fight.pose(pt);
        if (proud) body = body.plus(PROUD, (1 - body.get(FightPose.Ch.ON)) * (1 - Math.min(1, lerp(pt, prevRest, rest) + lerp(pt, prevEat, eat))));
        if (bare) body = body.with(FightPose.Ch.BARE, 1);
        if (said != FightPose.NONE || prevSaid != FightPose.NONE) body = body.plus(prevSaid.to(said, pt), 1 - body.get(FightPose.Ch.ON));
        if (does != null) body = body.plus(clip(pt), 1 - body.get(FightPose.Ch.ON));
        double right = lerp(pt, prevShut[0], shut[0]), left = lerp(pt, prevShut[1], shut[1]);
        if (right > 0.01) body = body.with(FightPose.Ch.GRIP, right);
        if (left > 0.01) body = body.with(FightPose.Ch.GRIP_LEFT, left);
        if (toiling != FightPose.NONE || prevToiling != FightPose.NONE) body = body.plus(prevToiling.to(toiling, pt), 1 - body.get(FightPose.Ch.ON));
        if (poise != FightPose.NONE) body = Poise.fights(body, poise).plus(poise, (1 - Math.min(1, body.get(FightPose.Ch.ON))) * (1 - Math.min(1, lerp(pt, prevRest, rest) + lerp(pt, prevEat, eat)))
                * (1 - lerp(pt, prevSwim, swim)) * (1 - lerp(pt, prevGlide, glide)) * (1 - Math.max(0, Math.min(1, body.get(FightPose.Ch.OWN)))));
        return new Life(lerp(pt, prevHurt, hurt), lerp(pt, prevEat, eat), lerp(pt, prevWork, work), lerp(pt, prevCelebrate, celebrate),
                lerp(pt, prevRest, rest), Math.max(0, shake), lerp(pt, prevHealth, health), lerp(pt, prevHappy, happy), npc && talk == BodyTalk.NONE && toil == Activity.NONE,
                lerp(pt, prevWindup, windup), pose, lerp(pt, prevSpent, spent), lerp(pt, prevStunned, stunned),
                act, act == Personality.Act.NONE ? 0 : Math.min(1, (actTick + pt) / (act.seconds * 20)), lerp(pt, prevActBlend, actBlend), seed, body, fight.kit());
    }

    /** Most a swimmer or glider tips nose up or down, radians. */
    public static final double MAX_PITCH = 0.6;
    /** The same on spread wings, which dive steeper. */
    public static final double GLIDE_PITCH = 1.0;
    /** How far above its path a gliding body holds its nose, radians. */
    static final double CARRIED = 0.17;

    /** One big wingbeat out of a glide, from now. */
    public void flap() { soar.flap(); }

    /** Told before each tick of a glide: how fast its feet plough water, blocks a tick, or 0. */
    public void ploughs(double speed) { ploughs = speed; }

    /** Whether what it climbs is a ledge it goes over ({@link dev.primordia.core.companion.Scramble}) and not a ladder. */
    public void scrambles(boolean on) { scrambles = on; }

    /** Whether it slides over the ground ({@link dev.primordia.core.companion.Pounce}). */
    public void slides(boolean on) { slides = on; }

    /** Whether a big wingbeat is still going. */
    public boolean flapping() { return soar.flapping(); }

    /** Told before each tick of a glide: whether the ground is near, so that the feet reach for it. */
    public void landing(boolean near) { landing = near; }

    /**
     * How much longer than its resting stride a body steps at a speed (rig blocks per second). Each body has a
     * natural cadence (small legs step quicker); above it, strides lengthen first, up to {@link #MAX_STRIDE}.
     */
    public static double strideFor(GaitPlanner.GaitPlan plan, double speed) { return strideFor(plan, plan.duty(), speed); }

    private static double strideFor(GaitPlanner.GaitPlan plan, double duty, double speed) {
        if (plan.stepLength() <= 0) return 1;
        double cadence = naturalCadence(plan.stepLength());
        return clamp(speed * duty / (plan.stepLength() * cadence), 1, MAX_STRIDE);
    }

    /** Steps per second a body prefers: about 1.4 for a player-sized stride, quicker for short legs. */
    public static double naturalCadence(double stepLength) {
        return clamp(1.4 * Math.sqrt(0.5 / Math.max(0.1, stepLength)), 1.0, 3.0);
    }

    /** Squash amount (0..1) for landing at a vertical speed in blocks per tick (negative = falling). */
    public static double landSquash(double dy) {
        return clamp((-dy - 0.25) * 1.2, 0, 1);
    }

    public CreatureRig.Motion motion(float pt) {
        // An apex whose fall is over neither breathes nor sways: it is as still as the remains it leaves, which are drawn at no time at all.
        double time = greatDeath && dying >= DeathMotion.ticks(apex, true) ? 0 : (ticks + pt) / 20.0;
        return new CreatureRig.Motion(cyclePhase(pt), time, lerp(pt, prevBend, bend), lerp(pt, prevMoving, moving),
                lerp(pt, prevStride, stride), lerp(pt, prevAirborne, airborne), lerp(pt, prevSwim, swim),
                lerp(pt, prevCrouch, crouch), lerp(pt, prevLand, land), lerp(pt, prevGlide, glide), life(pt),
                lerp(pt, prevDescend, descend), lerp(pt, prevTouchdown, touchdown), soar.at(pt), lerp(pt, prevRise, rise), carriage.at(pt), flow.at(pt));
    }

    public double cyclePhase(float partialTick) {
        return lerp(partialTick, prevCyclePhase, cyclePhase);
    }

    public double stepOffset(float partialTick) {
        return lerp(partialTick, prevStepOffset, stepOffset);
    }

    /** Body pitch for swimming and gliding, radians, nose up positive. */
    public double pitch(float partialTick) {
        return lerp(partialTick, prevPitch, pitch);
    }

    private static double lerp(double t, double a, double b) { return a + (b - a) * t; }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static double smooth(double t) {
        t = clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
