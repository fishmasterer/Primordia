package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * What the market keeper, the captain and the priest of a rival city ask of a town, each for themselves (docs/city-folk.md), as
 * Bannerlord's notables do. Whoever helps one is remembered by that one: their {@link Voice#lean} rises, and with it the troops they
 * offer. A job is drawn from the city, who asks and the days, so every member hears the same and only what became of it is saved.
 */
public final class VoiceJobs {
    private VoiceJobs() {}

    /** {@code BRING}: some of an item. {@code WORD}: a message to the market keeper of another city. */
    public enum Kind { BRING, WORD }

    /** What is asked: the item and how many, or nothing for a message. */
    public record Job(Kind kind, String item, int count) {}

    private static final Map<Voice.Role, List<RequestRules.Ask>> BRINGS = Map.of(
            Voice.Role.CAPTAIN, List.of(ask("iron_ingot", 12), ask("arrow", 48), ask("leather", 12), ask("bread", 24)),
            Voice.Role.SPEAKER, List.of(ask("candle", 6), ask("book", 6), ask("honey_bottle", 6), ask("gold_ingot", 6)));

    /** One job in so many is a message, where there is another city to take it to. */
    static final int WORDS = 3;
    /** A lean goes no further than this from the city's own view of a town, so that a city that hates the town is not won by one friend in it. */
    public static final int MOST_LEAN = 60;
    /** Where a town's standing keeps them ({@link CityStanding#progress}): the window of the last one done, plus one; the city a message goes to, by its place on the Atlas, plus one; and how many were done. */
    public static final String ROUTE = "voice_jobs";

    public static String done(Voice.Role r) { return r.id(); }

    public static String to(Voice.Role r) { return r.id() + "_to"; }

    public static String times(Voice.Role r) { return r.id() + "_times"; }

    private static RequestRules.Ask ask(String item, int count) {
        return new RequestRules.Ask("minecraft:" + item, count);
    }

    /** Whether this one asks anything of a town themselves. A governor has asks of their own ({@link CityMissions}). */
    public static boolean asks(Voice.Role r) {
        return r != Voice.Role.CHIEF;
    }

    /**
     * What somebody asks in a window of days.
     *
     * @param wants  what their city is short of, which its market keeper asks for
     * @param cities whether there is another city to take a message to
     */
    public static Optional<Job> job(UUID city, Voice.Role role, long window, List<String> wants, boolean cities) {
        if (!asks(role)) return Optional.empty();
        SplittableRandom r = new SplittableRandom(city.getLeastSignificantBits() * 31 + role.ordinal() + window * 0x9E3779B97F4A7C15L);
        if (cities && r.nextInt(WORDS) == 0) return Optional.of(new Job(Kind.WORD, "", 0));
        if (role == Voice.Role.KEEPER) return wants.isEmpty() ? Optional.empty() : Optional.of(new Job(Kind.BRING, wants.get(r.nextInt(wants.size())), TradeRoute.CRATE));
        List<RequestRules.Ask> all = BRINGS.get(role);
        RequestRules.Ask a = all.get(r.nextInt(all.size()));
        return Optional.of(new Job(Kind.BRING, a.item(), a.count()));
    }

    /** A lean after it moved by {@code by}. */
    public static int leaned(int lean, int by) {
        return Math.max(-MOST_LEAN, Math.min(MOST_LEAN, lean + by));
    }

    /**
     * Which of a city's workers speak for it, by their place in {@code trades}: a soldier is its captain and a shrine keeper its priest,
     * and where there is none, the first who is free.
     */
    public static Map<Integer, Voice.Role> seats(List<String> trades) {
        Map<Integer, Voice.Role> out = new java.util.HashMap<>();
        int captain = trades.indexOf(FolkTalk.Folk.SOLDIER.job), speaker = trades.indexOf(FolkTalk.Folk.SHRINE.job);
        for (int i = 0; i < trades.size() && captain < 0; i++) if (i != speaker && !apart(trades, i)) captain = i;
        for (int i = 0; i < trades.size() && speaker < 0; i++) if (i != captain && !apart(trades, i)) speaker = i;
        if (captain >= 0) out.put(captain, Voice.Role.CAPTAIN);
        if (speaker >= 0) out.put(speaker, Voice.Role.SPEAKER);
        return out;
    }

    /** A tavern keeper, a gang's leader and a jailer have a page of their own, and speak for nobody. */
    private static boolean apart(List<String> trades, int i) {
        return FolkTalk.Folk.of(trades.get(i)).filter(FolkTalk.Folk::apart).isPresent();
    }
}
