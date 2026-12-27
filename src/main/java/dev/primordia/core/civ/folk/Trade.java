package dev.primordia.core.civ.folk;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** What a town's work gets from the building it belongs to, once that stands at its highest level. */
public enum Trade {
    /** Some of those who bring food in eat nothing from the store: {@link #FEEDS} for each time the town has it. */
    FEED(TownBuilding.GRANARY, Roles.GATHERER, Roles.HUNTER, JobCatalogue.FISHER),
    /** Damaged buildings in its ward and beside it are mended for no materials. */
    MEND(TownBuilding.WORKSHOP, Roles.BUILDER),
    /** Miners bring coal and raw iron twice as often. */
    DIG(TownBuilding.WORKS, JobCatalogue.MINER),
    /** Its stalls earn the town money every day. */
    STALL(TownBuilding.MARKET, Roles.TRADER),
    /** The wounded mend faster. */
    HEAL(TownBuilding.TEMPLE, JobCatalogue.HEALER),
    /** It entertains more of the town. */
    CHEER(TownBuilding.PLAYHOUSE, JobCatalogue.CRIER);

    /** How many of those who bring food in feed themselves, for each building that gives it. */
    public static final int FEEDS = 4;
    /** Money a Market's stalls earn a day. */
    public static final int STALL_MONEY = 50;
    /** What a Playhouse counts for beyond what it is: a building that entertains counts 1 for its 10 citizens. */
    public static final double CHEER_LEISURE = 0.5;
    /** Only so many buildings of one kind give it. */
    public static final int MOST = 2;

    public final TownBuilding building;
    public final List<String> jobs;

    Trade(TownBuilding building, String... jobs) {
        this.building = building;
        this.jobs = List.of(jobs);
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<Trade> byId(String id) {
        return Stream.of(values()).filter(t -> t.id().equals(id)).findFirst();
    }

    /** What a building of this kind gives at its highest level. */
    public static Optional<Trade> of(TownBuilding kind) {
        return Stream.of(values()).filter(t -> t.building == kind).findFirst();
    }

    /** The finished buildings that give it. */
    public List<TownBuilding.Placed> from(Collection<TownBuilding.Placed> placed) {
        return placed.stream().filter(b -> b.kind() == building && b.done() && b.level() >= BuildingLevels.MAX).toList();
    }

    /** How many members feed themselves where so many bring food in, and the town has {@link #FEED} so many {@code times}. */
    public static int fed(int bringers, int times) {
        return Math.min(bringers, FEEDS * times);
    }

    /** How many times a town has it: once for each building that gives it, and once if it was {@code kept} from a family that took root there, before towns filled by themselves. */
    public int times(Collection<TownBuilding.Placed> placed, Set<Trade> kept) {
        return Math.min(MOST, from(placed).size() + (kept.contains(this) ? 1 : 0));
    }
}
