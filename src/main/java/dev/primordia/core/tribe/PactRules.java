package dev.primordia.core.tribe;

/**
 * The trade pact (Dec 2026): a full trade route no longer wins a rival by itself. It earns a meeting with the chief,
 * who names a price in loads of the goods it is asking for, and the rival joins once the pact is paid (after Spore's
 * Civilization stage, where enough trade lets you buy a city outright). The price can be haggled down: the chief has
 * a lowest price it keeps to itself, and every offer under it costs a try. Out of tries, it won't talk terms again
 * until tomorrow.
 *
 * <p>The haggling happens on the chief talk screen, in the chief's own voice ({@link RivalChiefTalk#pact}). Paying
 * the asking price at the rival's Totem seals the pact without any.
 */
public final class PactRules {
    private PactRules() {}

    /** Offers under the lowest price a chief hears in one day before it ends the talk. */
    public static final int TRIES_PER_DAY = 3;
    /** The price before mood and temper, in loads ({@link RivalRules#handLoad} items each). */
    public static final int BASE_LOADS = 3;
    /** From this meter up the chief asks a load less, and gives a load more ground when haggled. */
    public static final int WARM_METER = 40;

    /** The price the chief names first, in loads: 3, one less when warm, one more when wary, one more when greedy. */
    public static int asking(int meter, RivalPersonality personality) {
        int loads = BASE_LOADS;
        if (meter >= WARM_METER) loads--;
        else if (meter < RivalRules.FRIEND_METER) loads++;
        if (personality.has(RivalPersonality.Trait.GREEDY)) loads++;
        return loads;
    }

    /**
     * The lowest price the chief will take, never shown: a load under its asking price, two when warm, never under 1.
     * A Forgiving chief gives a load more ground and a Stubborn one a load less, so a Stubborn one that isn't warm
     * won't move at all.
     */
    public static int lowest(int meter, RivalPersonality personality) {
        int room = 1 + (meter >= WARM_METER ? 1 : 0);
        if (personality.has(RivalPersonality.Trait.FORGIVING)) room++;
        if (personality.has(RivalPersonality.Trait.STUBBORN)) room--;
        return Math.max(1, asking(meter, personality) - room);
    }

    /** What the chief says to an offer. */
    public enum Answer { AGREED, COUNTER, ENDS_TALK }

    /**
     * The chief's reply to {@code offer} loads. {@code counter} is the price it now asks (the agreed price when
     * {@link Answer#AGREED}); {@code triesLeft} the offers under its lowest it will still hear today.
     */
    public record Reply(Answer answer, int counter, int triesLeft) {}

    /**
     * An offer of {@code offer} loads, with {@code triesLeft} tries left today. At or over the lowest price it is agreed
     * (never above the asking price); under it costs a try, and the chief meets the offer halfway back to its asking
     * price, or ends the talk when that was the last try.
     */
    public static Reply reply(int offer, int asking, int lowest, int triesLeft) {
        if (triesLeft <= 0) return new Reply(Answer.ENDS_TALK, asking, 0);
        if (offer >= lowest) return new Reply(Answer.AGREED, Math.min(offer, asking), triesLeft);
        int left = triesLeft - 1;
        if (left == 0) return new Reply(Answer.ENDS_TALK, asking, 0);
        return new Reply(Answer.COUNTER, Math.max(lowest, (Math.max(0, offer) + asking + 1) / 2), left);
    }
}
