package dev.primordia.core.arena;

import dev.primordia.core.genome.Genome;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Those who gather at an apex's lair before they go into its arena, as one of them is told of it (docs/arenas.md). The server decides
 * all of it; the screen shows it and sends back {@link Answer}s. A reason is a key under {@code primordia.ui.gate.stop}, or "" for none.
 *
 * @param land     the arena it leads to
 * @param apex     who waits there
 * @param you      whose view this is: one of the {@code guests}
 * @param befriend whether they go to win its trust and not to fight it
 * @param strength what it has for this group
 * @param guests   everyone who is coming, whoever called the others first
 * @param yours    all your creatures that could come
 * @param friends  teammates near enough to be asked
 * @param crowns   how many apexes you have a crown for, of {@code all}
 * @param kin      the species it answers for, and with which of them you are Allied
 * @param needs    with how many of them you must be, to befriend it
 * @param worth    what your body and your gear are worth in there
 * @param stops    what can't be done now
 */
public record Gathering(ArenaLand land, Apex apex, UUID you, boolean befriend, Strength strength, List<Guest> guests, List<Beast> yours, List<Friend> friends,
                        int crowns, int all, List<Kin> kin, int needs, Worth worth, Stops stops) {
    /**
     * @param body   the one that stands at the lair, or null where none does
     * @param design what it looks like when that one can't be seen
     * @param size   how much larger than its design it is
     */
    public record Apex(@Nullable UUID body, String name, @Nullable Genome design, double size) {}

    /**
     * @param step   how hard it is, 1 to 4
     * @param health its health for this group, in percent of what it has for one
     * @param each   how many creatures each player may bring
     */
    public record Strength(int step, int health, int each) {}

    /** One player who is coming, and the creatures they bring. {@code design} is their body, for when they can't be seen from here. */
    public record Guest(UUID id, String name, @Nullable Genome design, boolean ready, List<Beast> pack) {}

    /** One creature. {@code stop} is why it can't come. */
    public record Beast(UUID id, String name, @Nullable Genome design, boolean coming, String stop) {}

    /** A teammate near by. {@code stop} is why they can't be asked. */
    public record Friend(UUID id, String name, boolean asked, String stop) {}

    /** A body's attack and defence, and what is worn and held adds to each. */
    public record Worth(double attack, double defence, double gearAttack, double gearDefence) {
        public static final Worth NONE = new Worth(0, 0, 0, 0);
    }

    public record Kin(String name, boolean allied) {}

    public record Stops(String fight, String befriend, String ready) {}

    public enum Act { FIGHT, BEFRIEND, BRING, LEAVE_BEHIND, ASK, READY, WAIT, LEAVE }

    /** @param who the creature or the teammate it is about, or null */
    public record Answer(Act act, @Nullable UUID who) {}

    /** You among the guests, or null when the server left you out. */
    @Nullable
    public Guest me() { return guests.stream().filter(g -> g.id().equals(you)).findFirst().orElse(null); }

    public boolean ready() { return me() != null && me().ready(); }

    public long readied() { return guests.stream().filter(Guest::ready).count(); }

    /** How many of your creatures are coming. */
    public long coming() { return yours.stream().filter(Beast::coming).count(); }

    /** What a click on one of your creatures asks for, or null when nothing can be. */
    @Nullable
    public Answer swap(Beast b) {
        if (b.coming()) return new Answer(Act.LEAVE_BEHIND, b.id());
        return b.stop().isEmpty() && coming() < strength.each() ? new Answer(Act.BRING, b.id()) : null;
    }
}
