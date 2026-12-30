package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.SocialRules;

import java.util.List;

/**
 * The Space stage's weapon parts, after Starfield's guns, blades and electromagnetic stunners (Sky, 23 Dec 2026): four
 * shots ({@link Shot#fromSpace}) and four blows ({@link #MELEE}), half of which only stun. Spore's Space stage has no
 * weapon parts, so all of this is our own beside it.
 *
 * <p>A stunning hit never takes the last point of health from anything. A wild creature it would have killed is
 * <b>knocked out</b> instead: it lies at 1 health until it comes round, and can be befriended meanwhile with the usual
 * displays and food. Pure rules; {@code neoforge.entity.Stuns} runs them.
 */
public final class WeaponRules {
    private WeaponRules() {}

    /** The four blows, in the order a body with several makes them. */
    public static final List<Kind> MELEE = List.of(Kind.CLEAVE, Kind.HAMMER, Kind.STUN_JAB, Kind.STUN_SWEEP);

    /**
     * The most one player's Space weapons do to another player within {@link #CAP_TICKS}, all bonuses counted: every spark
     * and bolt of a burst, blows held back, and the pack's. An iron sword's hit.
     */
    public static final float PLAYER_CAP = 6;
    /** Five seconds: firing fast doesn't get round the limit. */
    public static final int CAP_TICKS = 100;
    /** A bolt gets nothing for an opening from further off than this, blocks; nor does any bolt of a burst after the first. */
    public static final double OPENING_RANGE = 20;

    // ---- stunning ------------------------------------------------------------------------------------------------

    /** Giants, apexes and champions take this share of a stunning hit, and are never knocked out. */
    public static final float BOSS_SHARE = 0.5f;
    /** With a stunning part on and the social stance up, bare blows and the pack's do this share and never kill. */
    public static final float HELD_BACK = 0.5f;
    /** What a stunning hit leaves. */
    public static final float LEAVES = 1;

    /** What a stunning hit of {@code damage} may take from something with this much health and absorption. */
    public static float takes(float damage, float health, float absorption) {
        return Math.min(damage, absorption + Math.max(0, health - LEAVES));
    }

    /** Whether it would have killed. */
    public static boolean fells(float damage, float health, float absorption) {
        return damage > 0 && damage >= health + absorption - LEAVES;
    }

    /** Stunned players and other people's creatures are slowed this long, at most once in this long, ticks. */
    public static final int SLOW_TICKS = 40, SLOW_EVERY_TICKS = 200;
    /** An animal or monster that isn't one of our creatures can't be knocked out: it reels this long. */
    public static final int REEL_TICKS = 100;

    // ---- knocked out ---------------------------------------------------------------------------------------------

    /** How long it lies there; the clock stops while someone is befriending it. */
    public static final int OUT_TICKS = 1200;
    /** For this long only whoever knocked it out, and their team, may befriend it. */
    public static final int CLAIM_TICKS = 400;
    /** Its health when it comes round by itself, and when it joins someone, as shares of its full health. */
    public static final float WAKES_AT = 0.25f, JOINS_AT = 0.5f;
    /** Rapport it takes to win over a kind that hates you while it lies there: this many times the usual. An alpha takes what it always does. */
    public static final double HARD_GOAL = 1.5;

    /** The rapport a knocked-out creature must be brought to. */
    public static int goal(Reputation.Band band, boolean alpha) {
        return alpha ? SocialRules.goal(true) : (int) Math.round(SocialRules.RAPPORT_GOAL * (band == Reputation.Band.HOSTILE ? HARD_GOAL : 1));
    }

    // ---- finding them --------------------------------------------------------------------------------------------

    /** The chance that a ship shot down after it fired teaches one of these parts. Stripping a hulk always does. */
    public static final double SHIP_CHANCE = 1.0 / 3;
}
