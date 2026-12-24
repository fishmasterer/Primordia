package dev.primordia.core.civ;

import dev.primordia.core.civ.mood.MoodValue;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * What a town's finished buildings do (civilization-stage-research.md section 9.4) and which districts they name
 * (section 12). Only finished buildings count; one in progress does nothing yet.
 */
public final class TownEffects {
    private TownEffects() {}

    /** Citizens each finished House adds above the tribe's 14. */
    public static final int CITIZENS_PER_HOUSE = 4;
    /** A finished Granary multiplies the food store's cap by this (more Granaries don't stack). */
    public static final int GRANARY_FOOD_FACTOR = 2;
    /** Guard posts per finished Barracks. */
    public static final int GUARDS_PER_BARRACKS = 4;

    public static int count(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        int n = 0;
        for (TownBuilding.Placed b : placed) if (b.done() && b.kind() == kind) n++;
        return n;
    }

    public static boolean has(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        return count(placed, kind) > 0;
    }

    /** The highest level a finished building of a kind has, 0 with none. */
    public static int best(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        int best = 0;
        for (TownBuilding.Placed b : placed) if (b.done() && b.kind() == kind) best = Math.max(best, b.level());
        return best;
    }

    private static int sum(Collection<TownBuilding.Placed> placed, TownBuilding kind, java.util.function.IntUnaryOperator ofLevel) {
        int n = 0;
        for (TownBuilding.Placed b : placed) if (b.done() && b.kind() == kind) n += ofLevel.applyAsInt(b.level());
        return n;
    }

    /** Citizens a House of a level makes room for. */
    public static int citizens(int level) {
        return (int) (CITIZENS_PER_HOUSE * BuildingLevels.factor(level));
    }

    /** Guard posts a Barracks of a level gives. */
    public static int guards(int level) {
        return (int) (GUARDS_PER_BARRACKS * BuildingLevels.factor(level));
    }

    /** How far a Watchtower shoots at level 1, in blocks. */
    public static final int TOWER_RANGE = 24;

    /** How far a Watchtower of a level sees and shoots. */
    public static int towerRange(int level) {
        return TOWER_RANGE + LevelTuning.now().sight() * (level - 1);
    }

    /** Citizens the town's Houses add to the tribe's population cap. */
    public static int extraCitizens(Collection<TownBuilding.Placed> placed) {
        return sum(placed, TownBuilding.HOUSE, TownEffects::citizens);
    }

    /** How many times its size the food store is, by the town's best Granary: 1 with none, 2, 2.5 and 3 by its level. */
    public static double foodFactor(Collection<TownBuilding.Placed> placed) {
        int best = best(placed, TownBuilding.GRANARY);
        return best == 0 ? 1 : 1 + (GRANARY_FOOD_FACTOR - 1) * BuildingLevels.factor(best);
    }

    /** The food store's cap with the town's Granary. */
    public static int foodCap(int tribeCap, Collection<TownBuilding.Placed> placed) {
        return (int) (tribeCap * foodFactor(placed));
    }

    public static int guardPosts(Collection<TownBuilding.Placed> placed) {
        return sum(placed, TownBuilding.BARRACKS, TownEffects::guards);
    }

    /** Raids are warned of one dusk earlier with a Watchtower, two with one at the highest level. */
    public static int raidWarningDusks(Collection<TownBuilding.Placed> placed) {
        int best = best(placed, TownBuilding.WATCHTOWER);
        return best == 0 ? 0 : best < BuildingLevels.MAX ? 1 : 2;
    }

    /**
     * Each quarter's district: named by the first building placed in it (finished or not, so the name shows as soon as
     * the plan is down). A quarter with no building has no district.
     */
    public static Map<CityPlan.Quarter, TownBuilding.District> districts(Iterable<TownBuilding.Placed> placedInOrder) {
        Map<CityPlan.Quarter, TownBuilding.District> out = new EnumMap<>(CityPlan.Quarter.class);
        for (TownBuilding.Placed b : placedInOrder) if (!b.kind().civic()) out.putIfAbsent(b.plot().quarter(), b.kind().district);
        return out;
    }

    /** Districts with at least one finished building, for the size gate. */
    public static int namedDistricts(java.util.List<TownBuilding.Placed> placedInOrder) {
        Map<CityPlan.Quarter, TownBuilding.District> d = districts(placedInOrder);
        int n = 0;
        for (var e : d.entrySet()) {
            boolean built = false;
            for (TownBuilding.Placed b : placedInOrder) built |= b.done() && !b.kind().civic() && b.plot().quarter() == e.getKey();
            if (built) n++;
        }
        return n;
    }

    /** The district a quarter has, or would get from a building of {@code kind} placed now; empty for a civic object where there is none. */
    public static Optional<TownBuilding.District> districtFor(Iterable<TownBuilding.Placed> placedInOrder, CityPlan.Quarter quarter,
                                                    TownBuilding kind) {
        return Optional.ofNullable(districts(placedInOrder).get(quarter)).or(() -> Optional.ofNullable(kind.district));
    }

    /** One + or - a plot gets from a neighbour or its district (section 12's links): points of mood, wealth a day (a raised Works earns halves), and money a day. */
    public record Link(String text, int cheer, double wealth, double credits) {
        public Link(String text, int cheer, double wealth) {
            this(text, cheer, wealth, 0);
        }

        public Link(String text, int cheer) {
            this(text, cheer, 0);
        }
    }

    /**
     * The links a building of {@code kind} on {@code plot} would have with the buildings already placed: a House next
     * to a Temple +1, a House next to a Barracks or Workshop -1 (noise), a Workshop next to a Barracks +1, a Market next
     * to a House +1, and a House in a Works district -1. As in Spore a link carries wealth too: a Market next to a
     * House and a Workshop next to a Market earn a little every day, and a Temple next to a Workshop is unhappy with it.
     * Spore's own three: a Works next to a House earns wealth, a Playhouse next to a House +1, a Works next to a Playhouse -1.
     * As there, a Works earns money for every House beside it and for the Hall, gives an unhappy point by itself and one for
     * every building beside it that entertains, and a Playhouse gives a happy one for every House and for the Hall.
     * Shown on the ghost before placing.
     */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, CityPlan.Plot plot,
                                             TownBuilding kind, int rings) {
        return links(placedInOrder, java.util.List.of(plot), kind, rings);
    }

    /** The same for a building standing on all of {@code plots}, as one that fills its ward does: whatever touches any of them is next to it. */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, java.util.List<CityPlan.Plot> plots,
                                             TownBuilding kind, int rings) {
        return links(placedInOrder, plots, kind, 1, rings);
    }

    /** The same for a building of a level: a Works earns more beside a House with each. */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, java.util.List<CityPlan.Plot> plots,
                                             TownBuilding kind, int level, int rings) {
        java.util.List<Link> out = new java.util.ArrayList<>();
        java.util.Set<TownBuilding> near = java.util.EnumSet.noneOf(TownBuilding.class);
        int works = kind == TownBuilding.WORKS ? level : 1; // of the Works in the link: this one, or the best next door
        java.util.Set<TownBuilding.Placed> beside = new java.util.LinkedHashSet<>();
        for (CityPlan.Plot plot : plots) for (CityPlan.Plot n : plot.neighbours(rings))
            for (TownBuilding.Placed b : placedInOrder) if (b.plots().contains(n)) {
                near.add(b.kind());
                beside.add(b);
                if (b.kind() == TownBuilding.WORKS && kind != TownBuilding.WORKS) works = Math.max(works, b.level());
            }
        int sales = MoodValue.LINK_MARKET_HOUSE_WEALTH.whole(), wares = MoodValue.LINK_WORKSHOP_MARKET_WEALTH.whole(),
                din = MoodValue.LINK_TEMPLE_WORKSHOP_MOOD.whole(),
                fun = MoodValue.LINK_PLAYHOUSE_HOUSE_MOOD.whole(), smoke = MoodValue.LINK_WORKS_PLAYHOUSE_MOOD.whole();
        double made = MoodValue.LINK_WORKS_HOUSE_WEALTH.whole() * BuildingLevels.factor(works);
        double link = IncomeTuning.now().worksLink();
        int houses = 0, playhouses = 0, worksBeside = 0, leisure = 0;
        double worked = 0; // the Works next door, a raised one for more than one
        for (TownBuilding.Placed b : beside) {
            if (b.kind() == TownBuilding.HOUSE) houses++;
            if (b.kind() == TownBuilding.PLAYHOUSE) playhouses++;
            if (b.kind().leisure()) leisure++;
            if (b.kind() == TownBuilding.WORKS) {
                worksBeside++;
                worked += BuildingLevels.factor(b.level());
            }
        }
        boolean hall = plots.stream().anyMatch(CityPlan.Plot::besideHall);
        switch (kind) {
            case HOUSE -> {
                if (near.contains(TownBuilding.MARKET)) out.add(new Link("Customers for the Market", 0, sales));
                if (near.contains(TownBuilding.TEMPLE)) out.add(new Link("Next to the Temple", 1));
                if (near.contains(TownBuilding.PLAYHOUSE)) out.add(new Link("Next to the Playhouse", fun * playhouses));
                if (near.contains(TownBuilding.WORKS)) out.add(new Link("Workers for the Works", 0, made, link * worked));
                if (near.contains(TownBuilding.BARRACKS) || near.contains(TownBuilding.WORKSHOP)) out.add(new Link("Noise next door", -1));
                if (districtFor(placedInOrder, plots.get(0).quarter(), kind).filter(d -> d == TownBuilding.District.WORKS).isPresent()) out.add(new Link("In the Works district", -1));
            }
            case MARKET -> {
                if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Customers next door", 1, sales));
                if (near.contains(TownBuilding.WORKSHOP)) out.add(new Link("Sells the Workshop's wares", 0, wares));
            }
            case WORKSHOP -> {
                if (near.contains(TownBuilding.BARRACKS)) out.add(new Link("Next to the forge", 1));
                if (near.contains(TownBuilding.MARKET)) out.add(new Link("Sells at the Market", 0, wares));
                if (near.contains(TownBuilding.TEMPLE)) out.add(new Link("Noise for the Temple", din));
            }
            case TEMPLE -> {
                if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Homes next door", 1));
                if (near.contains(TownBuilding.WORKSHOP)) out.add(new Link("Noise from the Workshop", din));
                if (worksBeside > 0) out.add(new Link("Smoke from the Works", smoke * worksBeside));
            }
            case PLAYHOUSE -> {
                if (houses > 0) out.add(new Link("Homes next door", fun * houses));
                if (hall) out.add(new Link("Beside the Hall", fun));
                if (worksBeside > 0) out.add(new Link("Smoke from the Works", smoke * worksBeside));
            }
            case WORKS -> {
                if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Workers next door", 0, made, link * houses * BuildingLevels.factor(level)));
                if (hall) out.add(new Link("Beside the Hall", 0, 0, link * BuildingLevels.factor(level)));
                if (leisure > 0) out.add(new Link("Smoke over those having fun", smoke * leisure));
                out.add(new Link("Its own smoke", MoodValue.WORKS_MOOD.whole()));
            }
            case BARRACKS -> { if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Noise for the homes", -1)); }
            default -> {}
        }
        return out;
    }

    /** Every link of the town's finished buildings, each counted against what stood before it. */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        java.util.List<Link> out = new java.util.ArrayList<>();
        for (int i = 0; i < placedInOrder.size(); i++) {
            TownBuilding.Placed b = placedInOrder.get(i);
            if (b.done()) out.addAll(links(placedInOrder.subList(0, i), b.plots(), b.kind(), b.level(), rings));
        }
        return out;
    }

    /** The town's cheer: the sum of every finished building's links. */
    public static int cheer(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        return links(placedInOrder, rings).stream().mapToInt(Link::cheer).sum();
    }

    /** The wealth a day the town's links earn, and its raised Markets and Workshops by themselves. */
    public static int wealth(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        java.util.function.IntUnaryOperator raised = level -> LevelTuning.now().earns() * (level - 1);
        return (int) links(placedInOrder, rings).stream().mapToDouble(Link::wealth).sum()
                + sum(placedInOrder, TownBuilding.MARKET, raised) + sum(placedInOrder, TownBuilding.WORKSHOP, raised);
    }

    /** Finished buildings that entertain the town, a raised one counting for more. */
    public static double leisure(Collection<TownBuilding.Placed> placed) {
        double n = 0;
        for (TownBuilding.Placed b : placed) if (b.done() && b.kind().leisure()) n += BuildingLevels.factor(b.level());
        return n;
    }

    /** Citizens the town's finished Works give a job. */
    public static int jobs(Collection<TownBuilding.Placed> placed) {
        return sum(placed, TownBuilding.WORKS, level -> (int) (MoodValue.WORKS_WORKERS.whole() * BuildingLevels.factor(level)));
    }

    /** The town's finished civic objects, by kind. */
    public static int[] civic(Collection<TownBuilding.Placed> placed) {
        return java.util.Arrays.stream(TownBuilding.values()).filter(TownBuilding::civic).mapToInt(k -> count(placed, k)).toArray();
    }
}
