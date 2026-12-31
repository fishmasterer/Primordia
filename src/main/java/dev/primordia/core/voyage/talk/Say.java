package dev.primordia.core.voyage.talk;

import java.util.Locale;

/**
 * Every occasion an empire's speaker has a line for. A case with a {@link Claim} says something about the town's
 * standing, so it is only ever spoken with a real change that way ({@link TalkRules#honest}).
 */
public enum Say {
    // A call opens and closes.
    GREET_FIRST, GREET, FAREWELL,
    // The same, to a town whose way of winning Civilization they have heard of.
    FIRST_WON_FORCE, FIRST_WON_INFLUENCE, FIRST_WON_TRADE, FIRST_WON_UNION,
    // The first words a town chooses, once.
    OPENING_WARM, OPENING_PROUD, OPENING_PLAIN,
    // A topic is turned to.
    TOPIC_TRADE, TOPIC_MISSIONS, TOPIC_DIPLOMACY, TOPIC_YARD, TOPIC_ASK,
    // Something was done.
    SOLD, BOUGHT, GIFT(Claim.UP), GIFT_CRAVED(Claim.UP), GIFT_SHRUG, PACT, EMBASSY, ALLIED(Claim.UP), ALLIANCE_ENDED(Claim.DOWN),
    WAR(Claim.DOWN), PEACE(Claim.UP), DEMAND_MET(Claim.DOWN), DEMAND_REFUSED(Claim.DOWN), SHIP_LENT, SHIP_HOME, STAR_SOLD,
    JOB_DONE(Claim.UP), JOB_FAILED(Claim.DOWN), YARD_SOLD, REFUSED,
    // Kind words and hard ones, from the Diplomacy topic.
    COMPLIMENT(Claim.UP), INSULT(Claim.DOWN),
    /** Something was done that moved nothing: what is said in place of a claim that would not be true. */
    DONE,
    /** Something was done that would have moved them, but that kind of deed has moved them as far as it can. */
    NO_EFFECT,
    // Something was asked about.
    ASK_SELF, ASK_NEIGHBOURS, ASK_WARS, ASK_CRAVES, ASK_STARS,
    // They call you.
    CALL_GREET, CALL_THANKS(Claim.UP), CALL_ANGER(Claim.DOWN), CALL_PLEA, CALL_WARNING, CALL_WAR(Claim.DOWN), CALL_PEACE(Claim.UP), CALL_GIFT, CALL_SUE, CALL_SALE,
    CALL_WELCOME, CALL_FRIENDLY, CALL_ALLIANCE, CALL_DEMAND, CALL_PURSE, CALL_SIEGE,
    // What you answer to a plea.
    PLEA_YES(Claim.UP), PLEA_NO,
    // What you answer to an offer of alliance: yes is spoken as ALLIED.
    OFFER_NO,
    // What you answer when they sue for peace.
    SUE_YES, SUE_NO,
    // What you answer to a demand for tribute, and to an offer of money.
    TRIBUTE_PAID(Claim.UP), TRIBUTE_WITHHELD(Claim.DOWN), PURSE_TAKEN(Claim.UP), PURSE_DECLINED,
    // The comm screen's deals (brief H): an alliance turned down, offers for a star and for peace.
    ALLY_NO, STAR_REFUSED, STAR_INSULTED(Claim.DOWN), PEACE_HONOURED, PEACE_ACCEPTED, PEACE_UNMOVED, PEACE_INSULTED(Claim.DOWN);

    /** What a line of this case says about the town's standing with the speaker. */
    public enum Claim { NONE, UP, DOWN }

    public final String id = name().toLowerCase(Locale.ROOT);
    public final Claim claim;

    Say() { this(Claim.NONE); }

    Say(Claim claim) { this.claim = claim; }

    public static java.util.Optional<Say> byId(String id) {
        for (Say s : values()) if (s.id.equals(id)) return java.util.Optional.of(s);
        return java.util.Optional.empty();
    }
}
