package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the tribe tells about one of its own: up to {@link #KEPT} deeds, each with the day it was done. A greater deed takes the place
 * of a lesser one, so a story grows better and not longer. Kept by the creature's id alone, so it stays with someone who becomes
 * a hero or moves into the town. It changes no number.
 */
public record KinStory(List<Deed> deeds) {
    public static final int KEPT = 3;
    public static final KinStory NONE = new KinStory(List.of());

    /** Everything worth telling, the least first. {@code greatness} decides which three are kept. */
    public enum Kind {
        HATCHED(0), JOINED(0), WON_OVER(1), NAMED_WEAPON(2), CAUGHT_THIEF(2), HELD_CAMP(3), MASTER(3), BEAT_RAIDER(3), BECAME_HERO(3), GIANT_WEAPON(4), WON_BATTLE(4), GOVERNED(4), BEAT_CHIEF(5);

        public final int greatness;

        Kind(int greatness) {
            this.greatness = greatness;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }

    /**
     * @param about whom or what it was about: a rival tribe's name, a weapon's or a town's, or the id of a job; or ""
     * @param day   the world's day, counted from 1
     */
    public record Deed(Kind kind, String about, long day) {}

    public KinStory {
        deeds = List.copyOf(deeds);
    }

    /** The story with one more deed. The same thing done to the same tribe again is not told twice. */
    public KinStory with(Deed d) {
        if (deeds.stream().anyMatch(o -> o.kind == d.kind && o.about.equals(d.about))) return this;
        List<Deed> all = new ArrayList<>(deeds);
        all.add(d);
        while (all.size() > KEPT) all.remove(least(all));
        all.sort(Comparator.comparingLong(Deed::day));
        return all.equals(deeds) ? this : new KinStory(all);
    }

    /** The least deed, and of equals the oldest. */
    private static Deed least(List<Deed> all) {
        return all.stream().min(Comparator.<Deed>comparingInt(d -> d.kind.greatness).thenComparingLong(Deed::day)).orElseThrow();
    }

    /** Every story of a world. Immutable. */
    public record Book(Map<UUID, KinStory> stories) {
        public static final Book EMPTY = new Book(Map.of());

        public Book {
            stories = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(stories));
        }

        public KinStory of(UUID id) {
            return stories.getOrDefault(id, NONE);
        }

        public Book add(UUID id, Deed d) {
            KinStory was = of(id), now = was.with(d);
            if (now == was) return this;
            Map<UUID, KinStory> m = new LinkedHashMap<>(stories);
            m.put(id, now);
            return new Book(m);
        }

        public Book without(UUID id) {
            if (!stories.containsKey(id)) return this;
            Map<UUID, KinStory> m = new LinkedHashMap<>(stories);
            m.remove(id);
            return new Book(m);
        }
    }
}
