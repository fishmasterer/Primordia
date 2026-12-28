package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A town of players in the service of a ruler ({@code docs/serving-a-ruler.md}), as a clan that has sworn to a king is in Bannerlord. The
 * town keeps what is its own; the ruler decides its wars and its peace, and pays it. None of the numbers is playtested.
 */
public final class OathRules {
    private OathRules() {}

    /** What the ruler must think of the town before he takes its oath. */
    public static final int STANDING = 10;
    /** Days nobody takes the oath of a town that has left a ruler. */
    public static final int WAIT = 10;
    /** Days of truce between a town and the ruler it left. */
    public static final int TRUCE = 5;
    /** What the ruler it left thinks less of it. */
    public static final int BROKEN = 30;
    /** The share of its troops' wages a town in service is paid at a dawn. */
    public static final double PAY = 0.5;
    /** What it is paid for each of the ruler's enemies its troops strike down, and the most of that in a day. */
    public static final int HEAD = 5, HEADS_A_DAY = 200;

    /**
     * A town in service.
     *
     * @param town   the town's side
     * @param ruler  the ruler's side, not his city
     * @param since  the day it swore
     * @param payDay the day {@code heads} was earned on
     * @param heads  what it has been paid for enemies struck down on that day
     */
    public record Oath(UUID town, UUID ruler, long since, long payDay, int heads) {
        public Oath paid(long day, int more) {
            return new Oath(town, ruler, since, day, (payDay == day ? heads : 0) + more);
        }
    }

    /** A town that left a ruler, and the day it did. */
    public record Left(UUID town, long day) {}

    /** Everything that is sworn. */
    public record Sworn(List<Oath> oaths, List<Left> left) {
        public static final Sworn NONE = new Sworn(List.of(), List.of());

        public Sworn {
            oaths = List.copyOf(oaths);
            left = List.copyOf(left);
        }

        public java.util.Optional<Oath> of(UUID town) {
            return oaths.stream().filter(o -> o.town().equals(town)).findFirst();
        }

        public Sworn with(Oath o) {
            List<Oath> next = new ArrayList<>(oaths);
            next.removeIf(x -> x.town().equals(o.town()));
            next.add(o);
            return new Sworn(next, left);
        }

        /** The oath is over. {@code day} is the day the town broke it, or -1 if it ended by nobody's doing. */
        public Sworn without(UUID town, long day) {
            List<Left> gone = new ArrayList<>(left);
            gone.removeIf(l -> l.town().equals(town));
            if (day >= 0) gone.add(new Left(town, day));
            return new Sworn(oaths.stream().filter(o -> !o.town().equals(town)).toList(), gone);
        }

        /** Days until a town that left may swear again, 0 if it may. */
        public long wait(UUID town, long day) {
            return left.stream().filter(l -> l.town().equals(town)).mapToLong(l -> Math.max(0, l.day() + WAIT - day)).max().orElse(0);
        }

        /** Without what no longer matters to anybody. */
        public Sworn tidy(long day) {
            return new Sworn(oaths, left.stream().filter(l -> day < l.day() + WAIT).toList());
        }

        /** A side goes by another id from now on. */
        public Sworn renamed(UUID was, UUID now) {
            return new Sworn(oaths.stream().map(o -> o.ruler().equals(was) ? new Oath(o.town(), now, o.since(), o.payDay(), o.heads()) : o).toList(), left);
        }
    }

    /** Why a ruler does not take a town's oath. */
    public enum No { NOT_RULER, SWORN, AT_WAR, ALLIES, WAIT, STANDING }

    /**
     * Whether a ruler takes a town's oath, and if not, the first reason.
     *
     * @param ruler    whether the one asked rules a side
     * @param sworn    whether the town serves somebody already
     * @param atWar    whether the town is at war with anybody, a town of players too
     * @param allies   whether the town has allies: an alliance swears as one or not at all, and for now not at all
     * @param wait     days until it may swear again after it left a ruler
     * @param standing what the ruler thinks of it
     */
    public static java.util.Optional<No> refusal(boolean ruler, boolean sworn, boolean atWar, boolean allies, long wait, int standing) {
        if (!ruler) return java.util.Optional.of(No.NOT_RULER);
        if (sworn) return java.util.Optional.of(No.SWORN);
        if (atWar) return java.util.Optional.of(No.AT_WAR);
        if (allies) return java.util.Optional.of(No.ALLIES);
        if (wait > 0) return java.util.Optional.of(No.WAIT);
        if (standing < STANDING) return java.util.Optional.of(No.STANDING);
        return java.util.Optional.empty();
    }

    /** What a town in service is paid at a dawn somebody of it was there for: a share of what it pays its own troops. */
    public static int pay(int wages) {
        return (int) Math.round(Math.max(0, wages) * PAY);
    }

    /** What it is paid now for enemies struck down, having been paid so much for them today already. */
    public static int heads(int fell, int today) {
        return Math.max(0, Math.min(Math.max(0, fell) * HEAD, HEADS_A_DAY - today));
    }

    /** What an oath changes in the wars there are: the wars a town joins, and the ones that are over for it. */
    public record Follow(List<Wars.War> join, List<UUID> leave) {}

    /**
     * A town in service is at war with whomever its ruler is, and with nobody else. It joins a war on the side its ruler is on, from
     * the day that war began or from today; a war of its own that its ruler does not have is over. It is never set against
     * another town of players: those fight by rules of their own.
     */
    public static Follow follow(Wars.State state, Oath oath, Predicate<UUID> players, long day) {
        List<Wars.War> join = new ArrayList<>();
        List<UUID> leave = new ArrayList<>();
        for (Wars.War w : state.of(oath.ruler())) {
            UUID foe = w.other(oath.ruler());
            if (foe.equals(oath.town()) || players.test(foe) || state.war(oath.town(), foe).isPresent()) continue;
            boolean first = w.a().equals(oath.ruler());
            join.add(new Wars.War(first ? oath.town() : foe, first ? foe : oath.town(), Math.max(day, w.began()), w.troops(), 0, 0, 0, 0, 0, 0));
        }
        for (Wars.War w : state.of(oath.town())) {
            UUID foe = w.other(oath.town());
            if (!players.test(foe) && (foe.equals(oath.ruler()) || state.war(oath.ruler(), foe).isEmpty())) leave.add(foe);
        }
        return new Follow(join, leave);
    }
}
