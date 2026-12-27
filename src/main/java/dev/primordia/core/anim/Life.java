package dev.primordia.core.anim;

/**
 * The "alive" layer of a body's motion: blends (0..1) for reactions and activities that play over walking and
 * standing. {@link RigAnimator} eases each one in and out; {@link CreatureRig} and the look read them.
 *
 * <p>Sources, so every cue has a precedent in another game:
 * <ul>
 *   <li>hurt: the flinch and head toss of Mowzie's Mobs and Alex's Mobs creatures, on top of Minecraft's red flash</li>
 *   <li>eat: Minecraft's sheep dropping its head to graze, and Spore's creatures dipping to eat from the ground</li>
 *   <li>work: the rhythmic tool swing of Minecraft villagers' job sites, played as a body-wide chop or peck</li>
 *   <li>celebrate: Spore's tribe members dancing and cheering around their hut after a win</li>
 *   <li>rest: Minecraft foxes and cats lying down to sleep, eyes closed</li>
 *   <li>shake: Minecraft wolves shaking water off after a swim</li>
 *   <li>health: Minecraft wolves carrying their tail lower the more hurt they are</li>
 *   <li>happy: Minecraft wolves wagging near their owner</li>
 *   <li>windup and spent: Mowzie's Mobs' readable wind-ups and the Wroughtnaut's open, exhausted recovery after a
 *       swing; the pose depends on the move ({@link dev.primordia.core.companion.MoveRules.Pose})</li>
 * </ul>
 *
 * @param npc     whether the body thinks for itself (creatures): only they get self-driven idles such as grazing, so a
 *                player's own head never moves without them
 * @param windup  how far into a move's tell the body is (0..1, peaks just before the strike)
 * @param pose    which tell pose {@code windup} shows
 * @param spent   the recovery after a move: head down, panting (0..1)
 * @param stunned dazed after charging into a wall (0..1), on top of spent
 * @param act      the idle act playing ({@link Personality.Act}), NONE between acts
 * @param actT     how far through the act (0..1)
 * @param actBlend how much the act shows (0..1): it eases in, and out if the body moves or gets busy
 * @param fight    how a troop holds itself in a fight ({@link FightMoves}), {@link FightPose#NONE} for any other body
 * @param kit      what it fights with, or null for no troop
 * @param seed     the body's own seed (its UUID), for its sleeping side and its dream twitches
 */
public record Life(double hurt, double eat, double work, double celebrate, double rest, double shake, double health,
                   double happy, boolean npc, double windup, dev.primordia.core.companion.MoveRules.Pose pose, double spent,
                   double stunned, Personality.Act act, double actT, double actBlend, long seed, FightPose fight, FightStyle.Kit kit) {
    public static final Life NONE = new Life(0, 0, 0, 0, 0, 0, 1, 0, false);

    public Life {
        if (act == null) act = Personality.Act.NONE;
        if (fight == null) fight = FightPose.NONE;
    }

    public Life(double hurt, double eat, double work, double celebrate, double rest, double shake, double health,
                double happy, boolean npc, double windup, dev.primordia.core.companion.MoveRules.Pose pose, double spent,
                double stunned, Personality.Act act, double actT, double actBlend, long seed) {
        this(hurt, eat, work, celebrate, rest, shake, health, happy, npc, windup, pose, spent, stunned, act, actT, actBlend, seed, FightPose.NONE, null);
    }

    /** The same body in a fight. */
    public Life fighting(FightPose p, FightStyle.Kit with) {
        return new Life(hurt, eat, work, celebrate, rest, shake, health, happy, npc, windup, pose, spent, stunned, act, actT, actBlend, seed, p, with);
    }

    /** How far one thing is moved for a fight. */
    public double fight(FightPose.Ch c) {
        return fight.get(c);
    }

    public Life(double hurt, double eat, double work, double celebrate, double rest, double shake, double health,
                double happy, boolean npc, double windup, dev.primordia.core.companion.MoveRules.Pose pose, double spent,
                double stunned) {
        this(hurt, eat, work, celebrate, rest, shake, health, happy, npc, windup, pose, spent, stunned, Personality.Act.NONE, 0, 0, 0);
    }

    /** How much an idle act shows (0 for the others). */
    public double act(Personality.Act a) {
        return act == a ? actBlend : 0;
    }

    /** An act's shape over its length: eases in over the first fifth and out over the last fifth. */
    public double actHold(Personality.Act a) {
        if (act != a) return 0;
        double k = Math.min(1, Math.min(actT, 1 - actT) / 0.2);
        return actBlend * k * k * (3 - 2 * k);
    }

    /** Which way the body curls in sleep: +1 to its right, -1 to its left. */
    public int sleepSide() {
        return Personality.sleepSide(seed);
    }

    public Life(double hurt, double eat, double work, double celebrate, double rest, double shake, double health,
                double happy, boolean npc) {
        this(hurt, eat, work, celebrate, rest, shake, health, happy, npc, 0, dev.primordia.core.companion.MoveRules.Pose.NONE, 0, 0);
    }

    /** How busy the body is with anything that should hold idle fidgets back. */
    public double busy() {
        return Math.min(1, eat + work + celebrate + rest + hurt + windup + spent + fight.get(FightPose.Ch.ON));
    }

    /** The tell's blend for one pose (0 for the others). */
    public double windup(dev.primordia.core.companion.MoveRules.Pose p) {
        return pose == p ? windup : 0;
    }
}
