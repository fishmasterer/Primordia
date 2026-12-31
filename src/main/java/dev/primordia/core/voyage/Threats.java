package dev.primordia.core.voyage;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What can go wrong at a colony (the anti-grind contract: nothing bad happens while you can't answer it). At most once
 * a day for a whole town, however many colonies it has, with a calm day after each, and never while the whole team is offline, a colony may be raided or its land fall sick. With one of the team
 * online who has a ship it is a fight they can go to; if nobody comes the colony's turrets settle it, and the most it
 * can cost is a quarter of the spice in the store. Pure.
 */
public final class Threats {
    private Threats() {}

    /** Dawns between threats, on average, for a town with one colony. */
    public static final int ONE_IN = 8;
    /** Colonies past this many bring no more threats: a town is raided at most as often as one with this many. */
    public static final int COUNTED = 3;
    /** Turrets, or what counts as them, with which a colony loses nothing to a threat that nobody answers. */
    public static final int HOLDS = 2;
    /** Whole days a town is left alone after a threat, or after a planet in its reach fell sick. */
    public static final int CALM = 1;
    /** Days after its last trouble before an empire at war with a town raids one of its colonies. */
    public static final int WAR_CALM = 3;
    /** Dawns a new colony is left alone. */
    public static final int PEACE = 3;
    /** Ticks the team has to reach a colony in their system before its turrets settle it. */
    public static final int ANSWER_WITHIN = 20 * 60 * 5;
    /** The same when nobody is flying in that system: they are at home with a ship to fetch, or at another star. */
    public static final int ANSWER_FROM_HOME = 2 * ANSWER_WITHIN;

    public enum Kind {
        RAID("raid"), BLIGHT("blight"),
        /** The Gloam's own, near their border ({@link GloamRules}). */
        GLOAM("gloam");

        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    /** What comes today, and to which colony. */
    public record Coming(String colony, Kind kind) {}

    /** Whether a town is still being left alone after its last trouble. */
    public static boolean calm(long day, long lastTrouble) {
        return day - lastTrouble <= CALM;
    }

    /** Whether an empire at war with a town still holds off: its raids come on top of the dawn's own. */
    public static boolean warCalm(long day, long lastTrouble) {
        return day - lastTrouble <= WAR_CALM;
    }

    /**
     * What happens to a town's colonies today, the same however often it is asked: at most one thing, to one of them.
     * More colonies draw more of it, up to {@link #COUNTED}, so a town that settles many worlds isn't called away all day.
     *
     * @param founded     the day each colony was founded, by its key; one younger than {@link #PEACE} is left alone
     * @param lastTrouble the day of the town's last threat or sickness, or a very small number if never
     * @param raidsRarer  raids come that many times more rarely (Pirates-B-Gone's 3); blights come as often
     */
    public static Optional<Coming> today(long seed, String town, long day, Map<String, Long> founded, long lastTrouble, int raidsRarer) {
        if (calm(day, lastTrouble)) return Optional.empty();
        List<String> open = founded.entrySet().stream().filter(e -> day - e.getValue() >= PEACE).map(Map.Entry::getKey).sorted().toList();
        if (open.isEmpty()) return Optional.empty();
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(town.hashCode() * 31L + day));
        if (Math.floorMod(h, (long) ONE_IN) >= Math.min(COUNTED, open.size())) return Optional.empty();
        Kind k = ((h >> 20) & 1) == 0 ? Kind.RAID : Kind.BLIGHT;
        if (k == Kind.RAID && Math.floorMod(h >> 24, (long) Math.max(1, raidsRarer)) != 0) return Optional.empty();
        return Optional.of(new Coming(open.get((int) Math.floorMod(SpiceRules.mix(h), (long) open.size())), k));
    }

    /**
     * Spice lost when nobody answered: one at least from a store that holds any. A turret halves it and two stop it.
     *
     * @param rank the town's highest rank among those on, which sets the share, as in Spore: up to a quarter
     * @param full the server plays for full stakes: the whole store is at risk
     */
    public static int loss(int stored, int turrets, boolean full, int rank) {
        if (turrets >= HOLDS) return 0;
        int most = full ? stored : Math.min(stored, Math.max(1, (int) (stored * dev.primordia.core.voyage.fight.RankScale.taken(rank))));
        return turrets == 1 ? most / 2 : most;
    }

    /** What comes to land at this level: pirates leave Living land alone, and it is a blight that comes there. The Gloam raid a colony on any. */
    public static Kind at(Kind kind, TerraRules.Stage stage) {
        return stage == TerraRules.Stage.LIVING && kind == Kind.RAID ? Kind.BLIGHT : kind;
    }

    /**
     * Whether it comes at all: raiders always do, but land whose food rows are full keeps well, by the same rule as a planet's sickness
     * ({@link Sickness#keepsWell}). With one row or none it comes as often as ever, with two half as often, with three never.
     */
    public static boolean comes(Kind kind, TerraRules.Stage stage, long seed, String planet, long day, int rows) {
        return at(kind, stage) != Kind.BLIGHT || !Sickness.keepsWell(seed, planet, day, rows);
    }

    /** How many come when it is a fight. */
    public static int party(TerraRules.Stage stage) {
        return 3 + stage.ordinal();
    }
}
