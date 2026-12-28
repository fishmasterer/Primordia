package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityWards;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * The gang of a rival city's back street (docs/city-folk.md). As Bannerlord's gang leaders do, its leader has work for anybody, whatever
 * the city thinks of them: something to bring, or thugs of another gang to see off. There is no crime and no smuggling.
 */
public final class GangRules {
    private GangRules() {}

    /** {@code BRING}: some of an item. {@code TROUBLE}: a fight in the back street. */
    public enum Kind { BRING, TROUBLE }

    public record Job(Kind kind, String item, int count) {}

    /** How a ward of this kind is saved among those a city shows. */
    public static final String ID = "back_street";
    /** Where a town's standing keeps it ({@link CityStanding#progress}): the window of the last job done, plus one, and how many were done. */
    public static final String ROUTE = "gang", DONE = "done", TIMES = "times";
    /** The thugs that come: these, and one more for each member of the town there, up to the most. */
    public static final int THUGS = 2, MOST_THUGS = 5;
    /** What the captain thinks less of a town for a fight in the street. */
    public static final int GRUDGE = 3;
    /** A leader pays this part more for each job done before, up to so many. */
    public static final double MORE = 0.1;
    public static final int MOST_KNOWN = 5;
    /** One job in so many is trouble. */
    private static final int TROUBLES = 2;

    private static final List<RequestRules.Ask> BRINGS = List.of(ask("leather", 12), ask("gunpowder", 8), ask("cooked_beef", 16), ask("iron_ingot", 12), ask("emerald", 4));
    private static final List<CityWards.Kind> GIVES_WAY = List.of(CityWards.Kind.HOMES, CityWards.Kind.HOMES_GARDEN, CityWards.Kind.SHOPS, CityWards.Kind.GARDENS);

    private static RequestRules.Ask ask(String item, int count) {
        return new RequestRules.Ask("minecraft:" + item, count);
    }

    /**
     * The ward with a city's back street: the last of its houses, or of what else can give way. None if there is nothing left that can.
     *
     * @param own   what the city's own people build in each ward
     * @param taken the wards that have something else put in them, the tavern among them
     */
    public static Optional<Integer> ward(List<CityWards.Kind> own, Map<Integer, CityWards.Kind> taken) {
        for (CityWards.Kind k : GIVES_WAY) for (int i = own.size() - 1; i >= 0; i--) if (own.get(i) == k && !taken.containsKey(i)) return Optional.of(i);
        return Optional.empty();
    }

    /** What a leader wants in a window of days, the same for everybody who asks. {@code fights}: whether anybody can be fought. */
    public static Job job(UUID city, long window, boolean fights) {
        SplittableRandom r = new SplittableRandom(city.getMostSignificantBits() * 31 + window * 0x9E3779B97F4A7C15L);
        boolean trouble = r.nextInt(TROUBLES) == 0;
        RequestRules.Ask a = BRINGS.get(r.nextInt(BRINGS.size()));
        return trouble && fights ? new Job(Kind.TROUBLE, "", 0) : new Job(Kind.BRING, a.item(), a.count());
    }

    public static int thugs(int members) {
        return Math.min(MOST_THUGS, THUGS + Math.max(1, members));
    }

    /** What a job pays somebody who has done {@code times} of them. */
    public static double pay(double base, int times) {
        return base * (1 + MORE * Math.min(MOST_KNOWN, times));
    }
}
