package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Allied towns at war together (civilizations design, "Allied towns"): pacts that name who holds a city before the siege
 * starts and how the spoils are split, calls to arms, and gifts of cities. A city always has one holder. Only cities no
 * town holds are fought for together: a war between towns stays between the two that are in it (docs/player-wars.md).
 */
public final class PactRules {
    private PactRules() {}

    /** The helper's part of the spoils a pact may name, in percent. The holder takes the rest, and the city. */
    public static final List<Integer> SHARES = List.of(25, 50);
    /** What a city thinks less of a town for being its besieger's ally, and gives back to one that stays out. */
    public static final int ENEMYS_ALLY = -10;
    /** Online days before the same city minds that again, so banners put up and taken down don't wear an ally's name away. */
    public static final int ALLY_MINDED_DAYS = 7;
    /** The loyalty a given city starts at, and the least it may have to be given. */
    public static final int GIFT_LOYALTY = 50;
    /** The receiver's online days before a given city may be given again. */
    public static final int GIFT_HOLD_DAYS = 7;
    /** How long a town that leaves an alliance stays in it (ticks): a day. */
    public static final long NOTICE_TICKS = 24000;

    /** The places in the war party a joining ally is always left: a quarter, as 8 of 32 on a battlefield. */
    public static int allyPlaces(int cap) {
        return Math.max(1, cap / 4);
    }

    /**
     * How many of the {@code cap} companion places each side fills. The town whose banner stands comes first, but leaves
     * each ally {@link #allyPlaces} if it brings that many; what nobody else needs goes to whoever has more.
     */
    public static List<Integer> places(int cap, List<Integer> brought) {
        List<Integer> out = new ArrayList<>();
        int kept = 0;
        for (int i = 0; i < brought.size(); i++) {
            int n = i == 0 ? 0 : Math.min(Math.min(allyPlaces(cap), brought.get(i)), cap - kept);
            out.add(n);
            kept += n;
        }
        for (int i = 0; i < brought.size(); i++) {
            int more = Math.min(cap - kept, brought.get(i) - out.get(i));
            out.set(i, out.get(i) + more);
            kept += more;
        }
        return out;
    }

    /** Splits {@code n} by weight; what doesn't divide goes to the first. Nobody with a weight: all to the first. */
    public static Map<UUID, Long> split(long n, Map<UUID, Integer> weights) {
        long all = weights.values().stream().mapToLong(w -> Math.max(0, w)).sum(), left = n;
        Map<UUID, Long> out = new LinkedHashMap<>();
        UUID first = null;
        for (var e : weights.entrySet()) {
            if (first == null) first = e.getKey();
            long part = all == 0 ? 0 : n * Math.max(0, e.getValue()) / all;
            out.put(e.getKey(), part);
            left -= part;
        }
        if (first != null) out.merge(first, left, Long::sum);
        return out;
    }

    /** Whose loot is whose under a pact: the holder first, then the helper. */
    public static Map<UUID, Integer> weights(UUID holder, UUID helper, int share) {
        Map<UUID, Integer> out = new LinkedHashMap<>();
        out.put(holder, 100 - share);
        out.put(helper, share);
        return out;
    }

    /** Why two towns can't sign for a city now, or empty. Asked again when the offer is accepted. */
    public static Optional<String> pactRefusal(boolean allied, boolean bothMet, boolean held, boolean fought, boolean treaty, boolean signed) {
        if (!allied) return Optional.of("Only towns in an alliance sign a war pact.");
        if (!bothMet) return Optional.of("Both towns must have met that city first.");
        if (held) return Optional.of("A town holds that city already. A pact is for cities nobody holds.");
        if (fought) return Optional.of("That city is under siege already.");
        if (treaty) return Optional.of("One of your towns has a treaty with that city.");
        if (signed) return Optional.of("One of your towns has a war pact for that city already.");
        return Optional.empty();
    }

    /** Why a town can't be called to a siege, or can't answer one, now; or empty. */
    public static Optional<String> callRefusal(boolean allied, boolean cityHeld, boolean fighting) {
        if (!allied) return Optional.of("Only an ally can be called to arms.");
        if (cityHeld) return Optional.of("A war between towns is fought by those two alone.");
        if (fighting) return Optional.of("The fight is on. Allies join before it starts.");
        return Optional.empty();
    }

    /**
     * Why a holder can't give a city to an ally now, or empty. A city below {@link #GIFT_LOYALTY}, one a rival is winning
     * over, and one a war is fought for stay where they are: a gift must not be a way out of any of the three.
     */
    public static Optional<String> giftRefusal(boolean allied, boolean charter, int loyalty, boolean fought, boolean contested, boolean shared, long heldDays) {
        if (!allied) return Optional.of("A city can only be given to a town in an alliance with yours.");
        if (charter) return Optional.of("A Charter city is your town's own. It can't be given away.");
        if (fought) return Optional.of("Not while the city is besieged or fought for.");
        if (contested) return Optional.of("Another town is winning that city over. Settle that first.");
        if (shared) return Optional.of("Another ally has a share in that city's tribute.");
        if (heldDays >= 0 && heldDays < GIFT_HOLD_DAYS)
            return Optional.of("That city was given to you lately. It stays yours for " + (GIFT_HOLD_DAYS - heldDays) + " more days.");
        if (loyalty < GIFT_LOYALTY) return Optional.of("Only a city at " + GIFT_LOYALTY + " loyalty or more can be given (it is at " + loyalty + ").");
        return Optional.empty();
    }
}
