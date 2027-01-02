package dev.primordia.core.contest;

import dev.primordia.core.contest.RaceRules.Medium;
import dev.primordia.core.people.Contest;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A hero who enters a championship in the player's place (docs/championships.md, "A hero in your place"): who can, and how their body suits the contest. */
public final class StandIns {
    private StandIns() {}

    /** A hero beside the player. @param skill how well they fight, 0 to 300 */
    public record Hero(UUID id, int skill, Build body) {}

    private static final Comparator<Hero> FIGHTS = Comparator.comparingInt((Hero h) -> -h.skill).thenComparing(Hero::id);

    /** Those who can be sent: in a race the fastest, else the best fighters. */
    public static List<Hero> offered(List<Hero> beside, Contest how, Medium in) {
        Comparator<Hero> by = TrialRules.race(how) ? Comparator.comparingDouble((Hero h) -> RaceRules.takes(h.body, in, RaceCourse.ROUND, 1)).thenComparing(FIGHTS) : FIGHTS;
        return beside.stream().sorted(by).limit(ColosseumRules.HEROES).toList();
    }

    /** Those who take soldiers' places: the best fighters, and one fewer if somebody stands in for the player. */
    public static List<Hero> beside(List<Hero> beside, Optional<UUID> standsIn) {
        return beside.stream().filter(h -> !standsIn.equals(Optional.of(h.id))).sorted(FIGHTS).limit(ColosseumRules.HEROES - (standsIn.isPresent() ? 1 : 0)).toList();
    }

    /** What of a body counts here. Its id is the key of its words. */
    public enum Suits { FIGHTS, STANDS, RUNS, FLIES, UNDER, SWIMS;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** One plain line on how a body suits a contest: its health and attack, its size and defence, or the blocks it goes in a second. */
    public record Fit(Suits what, List<Double> numbers) {}

    public static Fit fit(Contest how, Medium in, Build b) {
        if (!TrialRules.race(how)) return how == Contest.STAND ? new Fit(Suits.STANDS, List.of(b.size(), b.defence())) : new Fit(Suits.FIGHTS, List.of(b.health(), b.attack()));
        Suits what = switch (in) {
            case GROUND -> Suits.RUNS;
            case WATER -> Suits.SWIMS;
            case AIR -> b.air() > 0 ? Suits.FLIES : Suits.UNDER;
        };
        return new Fit(what, List.of(b.pace(in) * 20));
    }
}
