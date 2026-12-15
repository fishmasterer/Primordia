package dev.primordia.core.companion;

/** Ability ids that parts grant (the "abilities" list in a part file) and that M4 gives an effect. */
public final class Abilities {
    private Abilities() {}

    public static final String BITE = "primordia:bite";
    public static final String SPRINT = "primordia:sprint";
    public static final String GLIDE = "primordia:glide";
    public static final String SWIM = "primordia:swim";
    public static final String INTIMIDATE = "primordia:intimidate";
    /** Claws: bare-handed digging of soft blocks at shovel speed. */
    public static final String DIG = "primordia:dig";
    /** Quills: whoever hits it up close gets pricked. */
    public static final String THORNS = "primordia:thorns";
    /** Tail club: hit it from behind and it swipes you away. */
    public static final String TAIL_SWIPE = "primordia:tail_swipe";
    /** Jumper legs: crouches, then leaps at a target a few blocks off. */
    public static final String POUNCE = "primordia:pounce";
    /** Glowing eyes: notices you from further away at night (and lets a player see in the dark). */
    public static final String NIGHT_EYES = "primordia:night_eyes";
}
