package dev.primordia.core.tribe;

import java.util.Optional;

/**
 * Rivalry between two players' tribes (rival multiplayer design, step 9). Lighter than Civilization: tribes meet at a
 * Totem, trade and gift, become friends at {@link #FRIEND_MIN}, and test each other with a challenge bout where nobody
 * is hurt. There are no player raids on tribes. Pure rules.
 */
public final class TribeRivalryRules {
    private TribeRivalryRules() {}

    /** The meter two chiefs need to become friends. */
    public static final int FRIEND_MIN = 70;
    /** A chief challenges, and the bout is fought, within this many blocks of the challenged tribe's Totem. */
    public static final int CHALLENGE_RANGE = 32;
    /** The loser's tribe gives this share of its food store. */
    public static final double FOOD_SHARE = 0.10;

    /** Food the losing tribe gives. */
    public static int foodGiven(int store) {
        return (int) Math.max(0, Math.floor(store * FOOD_SHARE));
    }

    /** Why a chief can't offer friendship now, or empty. */
    public static Optional<String> friendRefusal(boolean met, boolean already, int meter) {
        if (!met) return Optional.of("Meet that tribe at its Totem first.");
        if (already) return Optional.of("Your tribes are friends already.");
        if (meter < FRIEND_MIN) return Optional.of("Friendship needs the meter at " + FRIEND_MIN + " (it is " + meter + "). Gifts and barter raise it.");
        return Optional.empty();
    }

    /** Why a chief can't challenge now, or empty. */
    public static Optional<String> challengeRefusal(boolean met, double distanceToTheirTotem, boolean eitherBusy) {
        if (!met) return Optional.of("Meet that tribe at its Totem first.");
        if (distanceToTheirTotem > CHALLENGE_RANGE) return Optional.of("Challenge them at their Totem, within " + CHALLENGE_RANGE + " blocks.");
        if (eitherBusy) return Optional.of("One of you has a challenge open already.");
        return Optional.empty();
    }

    /**
     * The note on a met player tribe's card on the Totem's Rivals tab: how things stand and the next step, most
     * pressing first (a challenge, then an offer either way, then friends, then how far to friendship). Short, as it
     * shares a line with the tribe's size.
     */
    public static String cardNote(int meter, boolean friends, boolean theyOffered, boolean weOffered,
                                  boolean challengeToUs, boolean challengeFromUs) {
        if (challengeToUs) return "Challenged you";
        if (challengeFromUs) return "Your challenge waits";
        if (friends) return "Friends";
        if (theyOffered) return "Offers friendship";
        if (weOffered) return "Your offer waits";
        if (meter >= FRIEND_MIN) return "Can be friends";
        return "Friends at " + FRIEND_MIN;
    }

    /**
     * The buttons a chief gets on that card, in order: {@code accept} and {@code decline} for a challenge to answer,
     * else {@code friend} once the meter allows it and {@code challenge} while neither tribe has one open. They stand
     * in for the {@code /tribe} commands (multiplayer audit, problem 10).
     */
    public static java.util.List<String> cardActs(int meter, boolean friends, boolean weOffered, boolean challengeToUs, boolean eitherBusy) {
        if (challengeToUs) return java.util.List.of("accept", "decline");
        java.util.List<String> out = new java.util.ArrayList<>();
        if (!friends && !weOffered && meter >= FRIEND_MIN) out.add("friend");
        if (!eitherBusy) out.add("challenge");
        return out;
    }
}
