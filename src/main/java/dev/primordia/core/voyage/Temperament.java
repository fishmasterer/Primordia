package dev.primordia.core.voyage;

import dev.primordia.core.content.ContentRegistry;

import java.util.List;
import java.util.Map;

/**
 * How an empire behaves, read from {@code data/<ns>/temperaments/<id>.json}. Datapacks add or change them the same way,
 * and empires made from the world seed draw from every one marked {@code common}.
 *
 * @param name       shown on the hail screen ("Trader")
 * @param common     whether empires made from the seed can have it
 * @param start      where its meter with a town starts when they first meet
 * @param gifts      how much a gift moves it
 * @param drift      how its meter with every other empire moves each dawn before chance
 * @param warAt      the meter at which it goes to war with another empire
 * @param declaresAt the meter at which it declares war on a town
 * @param fights     whether it is the one to declare a war and the likelier to win it
 * @param brokers    whether wars between its neighbours end sooner
 * @param demands    whether it demands tribute of a town before it declares war on it, rather than only warning
 * @param boredAfter no longer read: every good memory fades now ({@code talk.Memories}). Kept so older data packs load
 * @param cools      temperaments it drifts away from
 * @param likes      philosophies it takes to, or doesn't, on top of what the philosophy itself likes: points of fit.
 *                   How it feels each kind of deed is in {@link DeedKind}, by its id
 * @param titles     what an empire of this kind calls itself ("Exchange")
 * @param blurb      one line about an empire of this kind that has none of its own
 */
public record Temperament(String name, boolean common, int start, double gifts, int drift, int warAt, int declaresAt, boolean fights,
                          boolean brokers, boolean demands, int boredAfter, List<String> cools, Map<String, Integer> likes, List<String> titles, String blurb) {
    public static final ContentRegistry<Temperament> REGISTRY = new ContentRegistry<>("temperaments");

    /** An empire whose temperament a datapack took away behaves like this. */
    public static final Temperament PLAIN = new Temperament("Plain", false, 0, 1, 0, -60, -60, false, false, false, 0, List.of(), Map.of(), List.of(), "");

    public Temperament {
        cools = List.copyOf(cools);
        likes = Map.copyOf(likes);
        titles = List.copyOf(titles);
    }

    public static Temperament of(String id) {
        return REGISTRY.all().getOrDefault(id, PLAIN);
    }
}
