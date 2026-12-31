package dev.primordia.core.civ;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The town's larger systems, brought in one at a time (playtest, Dec 2026: "these feel like a lot of new mechanisms").
 * Each is told once, the first time it has something to act on, and never while the one before still waits for the player: it is
 * done with once they open its page, do what it is about, or its moment has passed ({@link #waits}). An old town that qualifies for all
 * of them still meets them one by one. None but a fight comes while a {@link CivLesson} is open. Until then its Journal page is marked "later" but can be read. A new system goes in here at its place in the order
 * (docs/guidance.md, "One system at a time"), with a page in the Town chapter of the same id.
 */
public enum CivTopics {
    /** A raid or siege is due. First in the order, as it can't wait for its turn. */
    WAR_MAP("war_map", Facts::warDue),
    /** The first building stands: the Work page and its crews. */
    CREWS("crews", f -> f.standing() >= 1),
    /** The first rival city is met: how its people live, on its Atlas card. */
    CITY_SHEET("city_sheet", f -> f.citiesMet() > 0),
    /** A second city is met: who rules whom begins to matter. */
    CIVILIZATIONS("civilizations", f -> f.citiesMet() > 1),
    /** A trade route is open: what a city pays follows what it has. */
    CITY_PRICES("city_prices", Facts::routeOpen),
    /** A House stands empty: who comes, and what keeps them away. */
    TOWNSFOLK("townsfolk", Facts::emptyHouse),
    /** A few buildings stand, so where the next one goes matters. */
    PLANNER("town_planner", f -> f.standing() >= 3),
    /** A leader is set, or the town has grown enough to want one. */
    CREW_GOALS("crew_goals", f -> f.crewLeader() || f.standing() >= 1 && f.level() >= 2),
    /** A Barracks stands: its squad. */
    SQUADS("squads", Facts::barracks),
    /** The next step after the first squad: taking it out into the world. */
    MARCH("march", Facts::barracks),
    /** A raid is on its way and there is an army to meet it with. */
    MEETING("meeting", f -> f.barracks() && f.warDue()),
    /** There are troops to take along, and a road between two cities to find robbers by. */
    HIDEOUTS("hideouts", f -> f.barracks() && f.citiesMet() > 1),
    /** A squad has learnt enough for the next rank. */
    SQUAD_UPGRADES("squad_upgrades", Facts::squadReady),
    /** A city is held, a Workshop stands and a walled city is met: what machines and people each do in a siege. Goes ahead once the camp stands. */
    SIEGE_VEHICLES("siege_vehicles", Facts::machines),
    /** Town size: the wards round the first plots open. */
    WARDS("wards", f -> f.size().atLeast(CitySize.TOWN)),
    /** Some ruler is weak enough to ask tribute of. */
    DEMANDS("demands", Facts::canDemand),
    /** More players than act as one: the leader may share out the leading. */
    OFFICES("offices", f -> f.players() > TownRoles.SMALL_TEAM),
    /** City size: what is left to grow into. */
    GREAT_CITY("great_city", f -> f.size().atLeast(CitySize.CITY));

    /**
     * What the moments look at.
     *
     * @param standing    finished buildings
     * @param emptyHouse  a finished House nobody lives in
     * @param citiesMet   rival cities a member has been to
     * @param routeOpen   a trade route to some city is open
     * @param warDue      a raid on the town is on its way, or it has declared a siege
     * @param crewLeader  some crew has a leader
     * @param barracks    a Barracks is finished
     * @param squadReady  a squad is ready for better parts
     * @param canDemand   the town could demand tribute of a city it has met
     * @param players     how many players live in the town
     * @param machines    it holds a city, has a Workshop and has met a city with a wall
     * @param camp        it besieges a city with a wall
     */
    public record Facts(int level, int standing, boolean emptyHouse, int citiesMet, boolean routeOpen, boolean warDue, boolean crewLeader, boolean barracks, boolean squadReady, boolean canDemand,
                        int players, CitySize size, boolean machines, boolean camp) {}

    /** Its Journal page, and the id of its hint ({@code primordia.msg.civ.hints.<page>}). */
    public final String page;
    private final Predicate<Facts> moment;

    CivTopics(String page, Predicate<Facts> moment) {
        this.page = page;
        this.moment = moment;
    }

    /** The one to bring in next: the first in order whose moment has come and that {@code known} doesn't say was told. Never before level 1. */
    public static Optional<CivTopics> next(Facts f, Predicate<String> known) {
        return next(f, known, false);
    }

    /** The same, or with {@code lesson} open only a fight, which can't wait. */
    public static Optional<CivTopics> next(Facts f, Predicate<String> known, boolean lesson) {
        if (f.level() < 1) return Optional.empty();
        return Arrays.stream(values()).filter(t -> (!lesson || t.fight(f)) && !known.test(t.page) && t.moment.test(f))
                .min(java.util.Comparator.comparing(t -> t != WAR_MAP && !t.camped(f))); // the first of equals
    }

    /** Whether it is about a fight that is on its way, and goes ahead of everything. */
    private boolean fight(Facts f) {
        return this == WAR_MAP || this == MEETING || camped(f);
    }

    /** Siege vehicles, while the town has a siege camp to use them in. */
    private boolean camped(Facts f) {
        return this == SIEGE_VEHICLES && f.camp();
    }

    /** The one the player was told of and hasn't got to: its page is {@code unread} and its moment still holds. */
    public static Optional<CivTopics> waits(Facts f, Predicate<String> unread) {
        return Arrays.stream(values()).filter(t -> unread.test(t.page) && t.moment.test(f) && !t.used(f)).findFirst();
    }

    /** Whether the player already does what it is about, as far as the facts show. */
    private boolean used(Facts f) {
        return this == CREWS && f.crewLeader();
    }

    /** The Journal's key for a page the player was told of and hasn't opened. */
    public static String key(String page) {
        return "page:" + page;
    }

    /** Every page brought in this way, in order. */
    public static List<String> pages() {
        return Arrays.stream(values()).map(t -> t.page).toList();
    }

    /** Whether a page belongs to a system the player hasn't been brought to yet ({@code met} holds the pages that are ticked). */
    public static boolean later(String page, java.util.Set<String> met) {
        return !met.contains(page) && (pages().contains(page) || Arrays.stream(CivLesson.values()).anyMatch(l -> l.page.equals(page)));
    }
}
