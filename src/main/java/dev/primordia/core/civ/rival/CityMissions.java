package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What rival cities ask of a town, as Spore's cities do: a delivery, a trader seen safely to the town, a festival, or a
 * war on a third city. What a city asks is drawn from its id, the town's and the days, so every member hears the same and
 * it needs no saving until someone answers. A town whose own citizens are unhappy gets a mission of its own, for the
 * thing they miss most. Every day here is an online day of the town. See {@code docs/city-missions.md}.
 */
public final class CityMissions {
    private CityMissions() {}

    /** {@code SPIRITS} is a town's own citizens asking. The others come from a city's chief. */
    public enum Kind { DELIVER, ESCORT, FESTIVAL, SIEGE, SPIRITS }

    /** {@code CLOSED} is a mission that ended through nobody's fault. */
    public enum State { ACTIVE, DONE, FAILED, REFUSED, CLOSED }

    /** What is asked: the item of a delivery, or the id of the city to take. */
    public record Ask(Kind kind, String target) {}

    /**
     * One answered ask.
     *
     * @param giver  the city that asked; the town itself for {@code SPIRITS}
     * @param target the item, the city to take, or the mood line to put right
     * @param window which draw of the giver's it was, so that it isn't asked again
     * @param due    the last online day it can be done on
     * @param from   for {@code SPIRITS}, what the mood line gave when it opened
     * @param at     for {@code ESCORT}, where the trader stands, as a packed block position
     * @param sprung for {@code ESCORT}, whether robbers have already come
     */
    public record Mission(Kind kind, UUID giver, String target, long window, long due, int from, State state, long at, boolean sprung) {
        public static Mission taken(Ask ask, UUID giver, long window, long online, long at) {
            return new Mission(ask.kind, giver, ask.target, window, online + now().whole("days_" + id(ask.kind)), 0, State.ACTIVE, at, false);
        }

        public static Mission refused(Ask ask, UUID giver, long window) {
            return new Mission(ask.kind, giver, ask.target, window, 0, 0, State.REFUSED, 0, false);
        }

        /** The town's own: it stays open until the line rises or the mood does. */
        public static Mission spirits(UUID town, String line, int value, long window) {
            return new Mission(Kind.SPIRITS, town, line, window, Long.MAX_VALUE, value, State.ACTIVE, 0, false);
        }

        public boolean active() {
            return state == State.ACTIVE;
        }

        /** Whether its last day has gone by. */
        public boolean late(long online) {
            return active() && online > due;
        }

        /** Online days left after today. */
        public int left(long online) {
            return (int) Math.max(0, Math.min(999, due - online));
        }

        /** An ended mission stays as it ended. */
        public Mission ended(State as) {
            return active() ? new Mission(kind, giver, target, window, due, from, as, at, sprung) : this;
        }

        public Mission at(long pos) {
            return new Mission(kind, giver, target, window, due, from, state, pos, sprung);
        }

        public Mission spring() {
            return new Mission(kind, giver, target, window, due, from, state, at, true);
        }
    }

    /**
     * How a city stands with a town, for what it may ask.
     *
     * @param held    the town holds it
     * @param need    what an unhappy city lacks, as an item, or empty while it is content
     * @param wants   its wanted goods
     * @param targets cities it could be set against, nearest first
     * @param festive the town can hold a festival
     * @param near    a trader could walk from it to the town's Hall
     */
    public record Standing(UUID city, boolean held, Optional<String> need, int relation, List<String> wants, List<String> targets, boolean festive, boolean near) {}

    public static String id(Kind k) {
        return k.name().toLowerCase(java.util.Locale.ROOT);
    }

    public static long window(long online) {
        return Math.floorDiv(online, Math.max(1, now().whole("every_days")));
    }

    /** What the city asks of the town in this window, if anything. The same answer every time it is asked. */
    public static Optional<Ask> offer(Standing s, UUID town, long window) {
        if (s.held) return s.need.map(item -> new Ask(Kind.DELIVER, item));
        Tuning t = now();
        if (s.relation < t.get("ask_from")) return Optional.empty();
        long roll = roll(s.city, town, window);
        if (Math.floorMod(roll, 1000L) >= t.get("chance") * 1000) return Optional.empty();
        List<Ask> may = new ArrayList<>();
        if (!s.wants.isEmpty()) may.add(new Ask(Kind.DELIVER, s.wants.get((int) Math.floorMod(roll >>> 12, (long) s.wants.size()))));
        if (s.near) may.add(new Ask(Kind.ESCORT, ""));
        if (s.festive) may.add(new Ask(Kind.FESTIVAL, ""));
        if (!s.targets.isEmpty() && s.relation >= t.get("siege_from")) may.add(new Ask(Kind.SIEGE, s.targets.get(0)));
        return may.isEmpty() ? Optional.empty() : Optional.of(may.get((int) Math.floorMod(roll >>> 24, (long) may.size())));
    }

    private static long roll(UUID city, UUID town, long window) {
        long h = city.getLeastSignificantBits() * 0x9E3779B97F4A7C15L ^ town.getMostSignificantBits() * 0xC2B2AE3D27D4EB4FL ^ (window + 1) * 0x165667B19E3779F9L;
        h = (h ^ h >>> 33) * 0xFF51AFD7ED558CCDL;
        h = (h ^ h >>> 33) * 0xC4CEB9FE1A85EC53L;
        return h ^ h >>> 33;
    }

    /** Whether the city's ask of this window was already answered, or an earlier one is still being done. */
    public static boolean answered(List<Mission> all, UUID city, long window) {
        return all.stream().anyMatch(m -> m.giver.equals(city) && (m.active() || m.window == window));
    }

    /** Whether the town has room for another city's mission. Its own citizens' doesn't count. */
    public static boolean room(List<Mission> all) {
        return all.stream().filter(m -> m.active() && m.kind != Kind.SPIRITS).count() < now().whole("most");
    }

    /** What is still worth keeping: open missions, and answers given in this window. */
    public static List<Mission> kept(List<Mission> all, long window) {
        return all.stream().filter(m -> m.active() || m.window >= window).toList();
    }

    /** What an unhappy city lacks, by the mood line that is lowest; empty if nothing sent could help. */
    public static Optional<String> remedy(dev.primordia.core.civ.mood.TownMood.Source line) {
        return switch (line) {
            case FOOD -> Optional.of("minecraft:bread");
            case HOMES -> Optional.of("minecraft:bricks");
            case LEISURE -> Optional.of("minecraft:pumpkin_pie");
            case SAFETY -> Optional.of("minecraft:arrow");
            default -> Optional.empty();
        };
    }

    // ---- the numbers ------------------------------------------------------------------------------------------------

    private static volatile Tuning now = Tuning.USUAL;

    public static Tuning now() {
        return now;
    }

    public static void use(Tuning t) {
        now = t;
    }

    public static int pay(Kind k) {
        return k == Kind.SPIRITS ? 0 : now().whole("pay_" + id(k));
    }

    /** The {@code missions} section of {@code data/primordia/civ_tuning.json}. */
    public record Tuning(Map<String, Double> numbers) {
        public static final Tuning USUAL = new Tuning(usual());

        private static Map<String, Double> usual() {
            Map<String, Double> m = new LinkedHashMap<>();
            m.put("every_days", 3.0);
            m.put("chance", 0.6);
            m.put("most", 3.0);
            m.put("ask_from", 0.0);
            m.put("siege_from", 25.0);
            m.put("days_deliver", 3.0);
            m.put("days_escort", 2.0);
            m.put("days_festival", 5.0);
            m.put("days_siege", 8.0);
            m.put("pay_deliver", 500.0);
            m.put("pay_escort", 1000.0);
            m.put("pay_festival", 500.0);
            m.put("pay_siege", 2000.0);
            m.put("relation_done", 5.0);
            m.put("relation_failed", -10.0);
            m.put("relation_refused", -1.0);
            m.put("escort_blocks", 1500.0);
            m.put("pay_voice", 250.0);
            m.put("pay_gang", 300.0);
            m.put("voice_lean", 10.0);
            m.put("voice_letter", 3.0);
            return m;
        }

        public Tuning {
            numbers = Map.copyOf(numbers);
        }

        /** Reads the section by name. A name nobody knows, or a wrong number, goes into {@code problems}; what is left out keeps its usual value. */
        public static Tuning read(Map<String, Double> section, List<String> problems) {
            Map<String, Double> m = new LinkedHashMap<>(USUAL.numbers);
            section.forEach((id, n) -> {
                if (!m.containsKey(id)) problems.add("unknown mission number " + id);
                else if (n == null || !Double.isFinite(n) || n < 0 && !id.startsWith("relation_") && !id.endsWith("_from")) problems.add("mission number " + id + " must be 0 or more");
                else m.put(id, n);
            });
            return new Tuning(m);
        }

        public double get(String id) {
            return numbers.get(id);
        }

        public int whole(String id) {
            return (int) Math.round(get(id));
        }
    }
}
