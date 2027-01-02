package dev.primordia.core.contest;

import dev.primordia.core.genome.Genome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Other players' creatures in a championship (docs/championships.md, "Guests"): who is asked, which places they have, and what their town has of it. */
public final class GuestRules {
    private GuestRules() {}

    /** How many come at most, and how good they are, whatever their body. */
    public static final int MOST = 2, GRADE = 4;
    /** The Influence with the host city for the town of one who came to the last round, and of one who won. */
    public static final int FINAL = 2, WON = 5;

    /**
     * Somebody's creature that the game fights with.
     *
     * @param owner whose it is, and who is told how it did
     * @param told  false for a design off the shared shelf, whose maker hears nothing and gets nothing
     * @param id    what its body goes by, as a species does for the others
     * @param name  as the lists have it
     * @param from  the town it comes from, or the maker of a design
     */
    public record Guest(UUID owner, boolean told, UUID id, String name, String from, Genome body) {
        Fighter fighter() { return new Fighter(name, from, id, GRADE); }
    }

    /**
     * A player whose creature could come.
     *
     * @param met  whether their town has met the host city
     * @param away blocks from their town to it
     */
    public record Candidate(UUID player, boolean met, double away) {}

    /** Who is asked: those of the nearest towns first, and by lot among those who are as near. Never the one who enters, and nobody twice. */
    public static List<UUID> choose(Collection<Candidate> all, UUID enters, long seed) {
        List<Candidate> by = new ArrayList<>(all);
        by.sort(Comparator.comparing(Candidate::player)); // the same whatever order the world has them in
        Collections.shuffle(by, new Random(seed));
        by.sort(Comparator.comparingDouble(Candidate::away));
        Set<UUID> seen = new HashSet<>(Set.of(enters));
        return by.stream().filter(c -> c.met() && seen.add(c.player())).limit(MOST).map(Candidate::player).toList();
    }

    /** Some of the designs of the shelf, for a world where there is nobody to ask. */
    public static <T> List<T> draw(List<T> designs, long seed) {
        List<T> by = new ArrayList<>(designs);
        Collections.shuffle(by, new Random(seed));
        return List.copyOf(by.subList(0, Math.min(MOST, by.size())));
    }

    /** The number of the {@code i}th guest among the sixteen: the last places before those that the player's heroes may take. Lords have the first ones. */
    public static int place(int i) { return Championship.FIGHTERS - 1 - ColosseumRules.HEROES - i; }

    /** The Influence their owner's town has of it. @param reached the last round they came to, from 1, or one more for whoever won ({@link Championship#reached}) */
    public static int influence(int reached) { return reached > Championship.ROUNDS ? WON : reached == Championship.ROUNDS ? FINAL : 0; }
}
