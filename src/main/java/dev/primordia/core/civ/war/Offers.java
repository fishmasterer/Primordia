package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Function;

/**
 * The troops a city, village or tribe has on offer, as Bannerlord's notables have them: each of those who speak for the place
 * has three, one new one comes to each of them at dawn, and whoever isn't hired learns while they wait. The same troops are
 * there for everyone who comes. Pure and immutable.
 *
 * @param by     what each of them offers, by who they are: always {@link #SLOTS} places
 * @param day    the last dawn that was counted, or -1 if there was none
 * @param forced the last day somebody took them all by force, or -1
 */
public record Offers(Map<String, List<Slot>> by, long day, long forced) {
    /** A place for one recruit: the troop who waits there, or "" for nobody, and for how many days they have since they came or were last raised. */
    public record Slot(String troop, int age) {
        public static final Slot EMPTY = new Slot("", 0);

        public Slot {
            if (Troop.byId(troop).isEmpty()) troop = "";
            age = troop.isEmpty() ? 0 : Math.max(0, age);
        }

        public Optional<Troop> who() {
            return Troop.byId(troop);
        }

        int tier() {
            return who().map(Troop::tier).orElse(99);
        }
    }

    public static final int SLOTS = 3;
    /** How many of a troop wait in each place and are hired together. */
    public static final int BAND = 3;
    /** The standing that opens each place. The first is open to anyone but an enemy. */
    public static final List<Integer> NEEDS = List.of(0, 10, 30);
    /** Whoever waits this many days is a tier better, up to {@link #TOP}, or {@link #TOP_CAPITAL} where a ruler sits. */
    public static final int LEARNS = 3, TOP = 3, TOP_CAPITAL = 4;
    /** The dawns a place has behind it when somebody looks for the first time, and the most that are made up for later. */
    static final int BEFORE = 5, MOST_DAWNS = 12;
    /** One new recruit in so many is of a rare line, where the place's people have one. */
    static final int RARE = 10;
    /** What taking them by force costs: standing with the place, and with the city it belongs to. */
    public static final int FORCE = 15, FORCE_CITY = 5;
    /** For how many days after it was beaten a village or tribe lets them be taken. */
    public static final int FORCE_DAYS = 3;

    public static final Offers NONE = new Offers(Map.of(), -1, -1);

    public Offers {
        Map<String, List<Slot>> all = new LinkedHashMap<>();
        by.forEach((who, l) -> {
            List<Slot> three = new ArrayList<>(l.subList(0, Math.min(SLOTS, l.size())));
            while (three.size() < SLOTS) three.add(Slot.EMPTY);
            all.put(who, List.copyOf(three));
        });
        by = Collections.unmodifiableMap(all);
    }

    public List<Slot> of(String who) {
        return by.getOrDefault(who, Collections.nCopies(SLOTS, Slot.EMPTY));
    }

    /** The standing that a place of theirs still needs, or 0 if it is open to someone who stands so. */
    public static int needs(int slot, int standing) {
        int n = NEEDS.get(slot);
        return standing >= n ? 0 : n;
    }

    /**
     * As they are on {@code today}: every dawn since the last one brings whoever has room one recruit, and those who waited
     * long enough become a better troop. The same seed and days come to the same troops.
     *
     * @param who   those who offer them, by who they are
     * @param first the troops one of these people can start as
     * @param next  what one of them can become
     * @param top   the best tier that waits here
     */
    public Offers on(long today, long seed, Collection<String> who, List<Troop> first, Function<Troop, List<Troop>> next, int top) {
        if (day == today && by.keySet().containsAll(who)) return this;
        Map<String, List<Slot>> now = new LinkedHashMap<>();
        for (String w : who) {
            boolean fresh = !by.containsKey(w);
            long from = fresh ? today - BEFORE : Math.max(day, today - MOST_DAWNS);
            List<Slot> slots = new ArrayList<>(of(w));
            for (long d = from + 1; d <= today; d++) dawn(slots, new Random((seed * 31 + w.hashCode()) * 31 + d), first, next, top);
            now.put(w, slots);
        }
        return new Offers(now, Math.max(day, today), forced);
    }

    /** Only the rare lines of these, where there are any. */
    public static List<Troop> rare(List<Troop> first) {
        List<Troop> rare = first.stream().filter(Troop::elite).toList();
        return rare.isEmpty() ? first : rare;
    }

    private static void dawn(List<Slot> slots, Random r, List<Troop> first, Function<Troop, List<Troop>> next, int top) {
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            Troop t = s.who().orElse(null);
            if (t == null) continue;
            List<Troop> better = s.age() + 1 < LEARNS || t.tier() >= top ? List.of() : next.apply(t);
            slots.set(i, better.isEmpty() ? new Slot(s.troop(), s.age() + 1) : new Slot(better.get(r.nextInt(better.size())).id(), 0));
        }
        int free = slots.indexOf(Slot.EMPTY);
        List<Troop> rare = first.stream().filter(Troop::elite).toList(), common = first.stream().filter(t -> !t.elite()).toList();
        List<Troop> from = common.isEmpty() || !rare.isEmpty() && r.nextInt(RARE) == 0 ? rare : common;
        if (free >= 0 && !from.isEmpty()) slots.set(free, new Slot(from.get(r.nextInt(from.size())).id(), 0));
        // The better they are, the better one has to stand with the place to hire them.
        slots.sort(Comparator.comparingInt(Slot::tier));
    }

    /** Without the one who waited there. */
    public Offers without(String who, int slot) {
        Map<String, List<Slot>> now = new LinkedHashMap<>(by);
        List<Slot> slots = new ArrayList<>(of(who));
        slots.set(slot, Slot.EMPTY);
        now.put(who, slots);
        return new Offers(now, day, forced);
    }

    /** Whether a place beaten on day {@code beaten}, or never if that is -1, still lets its troops be taken on {@code today}. */
    public static boolean cowed(long beaten, long today) {
        return beaten >= 0 && today - beaten < FORCE_DAYS;
    }

    public Offers forcedOn(long day) {
        return new Offers(by, this.day, day);
    }

    /** What one costs to hire, before the money scale; friends of the place pay half. */
    public static double price(Troop t, boolean friend) {
        return SquadTuning.now().price(t.tier()) / (friend ? 2 : 1);
    }
}
