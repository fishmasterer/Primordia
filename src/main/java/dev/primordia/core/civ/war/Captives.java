package dev.primordia.core.civ.war;

import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Beaten foes somebody holds (docs/captives.md), in stacks like troops and never among them: they fight for nobody, are paid
 * nothing and learn nothing. Immutable; how many are taken and held and what they fetch is in {@link CaptiveRules}.
 *
 * @param held    those who want to go home
 * @param willing those who have offered to serve whoever holds them
 */
public record Captives(Roster held, Roster willing) {
    public static final Captives NONE = new Captives(Roster.NONE, Roster.NONE);

    /** What is left of some captives, and those who were taken from them. */
    public record Split(Captives left, Captives taken) {}

    public int size() {
        return held.size() + willing.size();
    }

    public boolean isEmpty() {
        return held.isEmpty() && willing.isEmpty();
    }

    /** All of them, those who would serve in one stack with the others of their kind. */
    public Roster all() {
        return held.with(willing.stacks());
    }

    /** How many of a kind would serve. */
    public int willing(UUID species, String kind) {
        return find(willing, species, kind).map(Squad::size).orElse(0);
    }

    /** With these taken captive: whatever they had learnt or were owed is behind them. */
    public Captives with(Squad s) {
        return new Captives(held.with(CaptiveRules.captive(s)), willing);
    }

    public Captives with(Captives more) {
        return new Captives(held.with(more.held.stacks()), willing.with(more.willing.stacks()));
    }

    /** Takes up to {@code n} of a kind: those who would serve first, or last. */
    public Split take(UUID species, String kind, int n, boolean willingFirst) {
        Split a = one(species, kind, n, willingFirst), b = a.left.one(species, kind, n - a.taken.size(), !willingFirst);
        return new Split(b.left, a.taken.with(b.taken));
    }

    /** The same of those only who would serve, or only of those who wouldn't. */
    public Split one(UUID species, String kind, int n, boolean ofWilling) {
        Roster from = ofWilling ? willing : held;
        Squad s = find(from, species, kind).orElse(null);
        if (s == null || n <= 0) return new Split(this, NONE);
        Roster.Split split = from.take(s.id(), n, 0);
        Roster taken = new Roster(split.taken().stream().toList());
        return ofWilling ? new Split(new Captives(held, split.left()), new Captives(Roster.NONE, taken)) : new Split(new Captives(split.left(), willing), new Captives(taken, Roster.NONE));
    }

    /** A dawn later: some of those who wouldn't serve have changed their minds, the more of them by {@code more} of the usual. */
    public Captives dawn(Random luck, double more) {
        Captives now = this;
        for (Squad s : held.stacks()) {
            int n = 0;
            for (int i = 0; i < s.size(); i++) if (luck.nextDouble() < CaptiveRules.agrees(s.rank()) * (1 + more)) n++;
            Split split = now.one(s.species(), PartyDraft.kind(s), n, false);
            now = new Captives(split.left.held, split.left.willing.with(split.taken.held.stacks()));
        }
        return now;
    }

    /** No more than {@code most} of them: the rest got away, those who wouldn't serve first and of them the best first. */
    public Captives atMost(int most) {
        Captives now = this;
        for (boolean willing : new boolean[] {false, true}) while (now.size() > most) {
            Squad s = (willing ? now.willing : now.held).stacks().stream().max(java.util.Comparator.comparing(Squad::rank)).orElse(null);
            if (s == null) break;
            now = now.one(s.species(), PartyDraft.kind(s), now.size() - most, willing).left;
        }
        return now;
    }

    private static Optional<Squad> find(Roster r, UUID species, String kind) {
        return r.stacks().stream().filter(s -> s.species().equals(species) && PartyDraft.kind(s).equals(kind)).findFirst();
    }
}
