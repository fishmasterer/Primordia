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
 * </ul>
 *
 * @param npc whether the body thinks for itself (creatures): only they get self-driven idles such as grazing, so a
 *            player's own head never moves without them
 */
public record Life(double hurt, double eat, double work, double celebrate, double rest, double shake, double health,
                   double happy, boolean npc) {
    public static final Life NONE = new Life(0, 0, 0, 0, 0, 0, 1, 0, false);

    /** How busy the body is with anything that should hold idle fidgets back. */
    public double busy() {
        return Math.min(1, eat + work + celebrate + rest + hurt);
    }
}
