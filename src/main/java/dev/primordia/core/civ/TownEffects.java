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

    /** One + or - a plot gets from a neighbour or its district (section 12's links): points of mood, money a day from trade, and money a day from a Works, which its workers must be there to earn. */
    public record Link(String text, int cheer, double trade, double credits) {
        public Link(String text, int cheer, double trade) {
            this(text, cheer, trade, 0);
        }

        public Link(String text, int cheer) {
            this(text, cheer, 0);
        }
    }

    /**
     * What a building of {@code kind} on {@code plot} would add to the links of the finished buildings already there, its
     * neighbours' part included: a Temple by a House +1, a Barracks or Workshop by one -1 (noise), a Workshop by a Barracks +1,
     * a Market by a House +1, and a House in a ward for craft or arms -1 ({@link WardPlan}). As in Spore a link carries money too: a Market by a
     * House and a Workshop by a Market earn a little every day, and a Temple by a Workshop is unhappy with it.
     * Spore's own three: a Works by a House earns money, a Playhouse by a House +1, a Works by a Playhouse -1.
     * As there, a Works earns money for every House beside it and for the Hall, gives an unhappy point by itself and one for
     * every building beside it that entertains, and a Playhouse gives a happy one for every House and for the Hall.
     * The others give theirs once, however many Houses are beside them. Shown before placing. What two neighbours
     * give never depends on which was built first.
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
        return new Links(placedInOrder, rings).adding(plots, kind, level);
    }

    /** What a building would give because of one neighbour, or because of the Hall for {@code by} null: money a day and points of mood. */
    public record Tie(TownBuilding.Placed by, double credits, int mood) {}

    /**
     * What each neighbour of a building on free plots would bring, for a line to each before it is placed. Only for those whose links count
     * for every neighbour, a Works and a Playhouse. What it gives by itself is not in it.
     */
    public static java.util.List<Tie> ties(java.util.List<TownBuilding.Placed> placed, java.util.List<CityPlan.Plot> plots, TownBuilding kind, int rings) {
        if (kind != TownBuilding.WORKS && kind != TownBuilding.PLAYHOUSE) return java.util.List.of();
        java.util.List<Tie> out = new java.util.ArrayList<>();
        for (TownBuilding.Placed n : new Links(placed, rings).beside(plots)) {
            double credits = 0;
            int mood = 0;
            for (Link l : links(java.util.List.of(n), plots, kind, rings)) { credits += l.credits(); mood += l.cheer(); }
            for (Link l : links(java.util.List.of(), plots, kind, rings)) { credits -= l.credits(); mood -= l.cheer(); }
            if (credits != 0 || mood != 0) out.add(new Tie(n, credits, mood));
        }
        for (Link l : links(java.util.List.of(), plots, kind, rings)) if (l.credits() > 0 || kind == TownBuilding.PLAYHOUSE && l.cheer() > 0) out.add(new Tie(null, l.credits(), l.cheer()));
        return out;
    }

    /** Every link of the town's finished buildings. */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        return links(placedInOrder, rings, WardPlan.NONE);
    }

    /** The same, with what the town's wards are for. */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, int rings, WardPlan wards) {
        Links town = new Links(placedInOrder, rings, wards);
        java.util.List<Link> out = new java.util.ArrayList<>();
        for (TownBuilding.Placed b : placedInOrder) if (b.done()) out.addAll(town.of(b));
        return out;
    }

    /**
     * The links of one town, looked up by plot, for whoever asks about many plots at once. Each pair of neighbours is told
     * by one of the two only, so the order they were built in changes nothing.
     */
    public static final class Links {
        private final Map<CityPlan.Plot, TownBuilding.Placed> at = new java.util.HashMap<>();
        private final WardPlan wards;
        private final int rings;

        public Links(java.util.List<TownBuilding.Placed> placed, int rings) {
            this(placed, rings, WardPlan.NONE);
        }

        /** With what the town's wards are for: nobody likes to live in a loud one. */
        public Links(java.util.List<TownBuilding.Placed> placedInOrder, int rings, WardPlan wards) {
            this.rings = rings;
            this.wards = wards;
            for (TownBuilding.Placed b : placedInOrder) if (b.done()) for (CityPlan.Plot p : b.plots()) at.put(p, b);
        }

        /** The finished buildings beside {@code plots}. */
        public java.util.Set<TownBuilding.Placed> beside(java.util.List<CityPlan.Plot> plots) {
            java.util.Set<TownBuilding.Placed> out = new java.util.LinkedHashSet<>();
            for (CityPlan.Plot plot : plots) for (CityPlan.Plot n : plot.neighbours(rings)) {
                TownBuilding.Placed b = at.get(n);
                if (b != null && !plots.contains(n)) out.add(b);
            }
            return out;
        }

        /** What a building would add on free plots: its own links, and what it changes in its neighbours'. A line that comes to nothing is left out. */
        public java.util.List<Link> adding(java.util.List<CityPlan.Plot> plots, TownBuilding kind, int level) {
            TownBuilding.Placed made = new TownBuilding.Placed(kind, plots.get(0), new java.util.UUID(0, 0), true, plots.size() > 1).atLevel(level);
            Map<String, double[]> sum = new java.util.LinkedHashMap<>();
            java.util.Set<TownBuilding.Placed> beside = beside(plots);
            for (TownBuilding.Placed b : beside) for (Link l : of(b)) count(sum, l, -1);
            for (CityPlan.Plot p : plots) at.put(p, made);
            try {
                for (Link l : of(made)) count(sum, l, 1);
                for (TownBuilding.Placed b : beside) for (Link l : of(b)) count(sum, l, 1);
            } finally {
                for (CityPlan.Plot p : plots) at.remove(p);
            }
            java.util.List<Link> out = new java.util.ArrayList<>();
            sum.forEach((text, n) -> {
                if (n[0] != 0 || Math.abs(n[1]) > 1e-6 || Math.abs(n[2]) > 1e-6) out.add(new Link(text, (int) n[0], n[1], n[2]));
            });
            return out;
        }

        private static void count(Map<String, double[]> sum, Link l, int sign) {
            double[] n = sum.computeIfAbsent(l.text(), k -> new double[3]);
            n[0] += sign * l.cheer();
            n[1] += sign * l.trade();
            n[2] += sign * l.credits();
        }

        /** The links one building tells of. */
        private java.util.List<Link> of(TownBuilding.Placed b) {
            java.util.List<Link> out = new java.util.ArrayList<>();
            java.util.Set<TownBuilding> near = java.util.EnumSet.noneOf(TownBuilding.class);
            int houses = 0, leisure = 0;
            for (TownBuilding.Placed n : beside(b.plots())) {
                near.add(n.kind());
                if (n.kind() == TownBuilding.HOUSE) houses++;
                if (n.kind().leisure()) leisure++;
            }
            int sales = MoodValue.LINK_MARKET_HOUSE_MONEY.whole(), wares = MoodValue.LINK_WORKSHOP_MARKET_MONEY.whole(),
                    din = MoodValue.LINK_TEMPLE_WORKSHOP_MOOD.whole(),
                    fun = MoodValue.LINK_PLAYHOUSE_HOUSE_MOOD.whole(), smoke = MoodValue.LINK_WORKS_PLAYHOUSE_MOOD.whole();
            double link = IncomeTuning.now().worksLink() * BuildingLevels.factor(b.level());
            boolean hall = b.plots().stream().anyMatch(CityPlan.Plot::besideHall);
            switch (b.kind()) {
                case HOUSE -> { if (wards.at(b.plot()).filter(w -> w.purpose().loud()).isPresent()) out.add(new Link("Homes in a loud ward", -1)); }
                case MARKET -> {
                    if (houses > 0) out.add(new Link("Homes by the Market", 1, sales));
                    if (near.contains(TownBuilding.WORKSHOP)) out.add(new Link("The Market sells the Workshop's wares", 0, wares));
                }
                case WORKSHOP -> {
                    if (near.contains(TownBuilding.BARRACKS)) out.add(new Link("The Workshop's forge by the Barracks", 1));
                    if (houses > 0) out.add(new Link("Homes hear the Workshop", -1));
                }
                case BARRACKS -> { if (houses > 0) out.add(new Link("Homes hear the Barracks", -1)); }
                case TEMPLE -> {
                    if (houses > 0) out.add(new Link("Homes by the Temple", 1));
                    if (near.contains(TownBuilding.WORKSHOP)) out.add(new Link("The Temple hears the Workshop", din));
                }
                case PLAYHOUSE -> {
                    if (houses > 0) out.add(new Link("Homes by the Playhouse", fun * houses));
                    if (hall) out.add(new Link("The Playhouse by the Hall", fun));
                }
                case WORKS -> {
                    if (houses > 0) out.add(new Link("Workers for the Works", 0, 0, link * houses));
                    if (hall) out.add(new Link("The Works by the Hall", 0, 0, link));
                    if (leisure > 0) out.add(new Link("Smoke over those having fun", smoke * leisure));
                    out.add(new Link("The Works' own smoke", MoodValue.WORKS_MOOD.whole()));
                }
                default -> {}
            }
            return out;
        }
    }

    /** The town's cheer: the sum of every finished building's links. */
    public static int cheer(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        return cheer(placedInOrder, rings, WardPlan.NONE);
    }

    public static int cheer(java.util.List<TownBuilding.Placed> placedInOrder, int rings, WardPlan wards) {
        return links(placedInOrder, rings, wards).stream().mapToInt(Link::cheer).sum();
    }

    /** The money a day the town's Markets and Workshops earn: by who they stand beside, and raised ones by themselves. {@link TownIncome#trade} is the sum. */
    static double trade(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        java.util.function.IntUnaryOperator raised = level -> LevelTuning.now().earns() * (level - 1);
        return links(placedInOrder, rings).stream().mapToDouble(Link::trade).sum()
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

    /** The same, where a complete Craft ward's Works need a citizen fewer each. */
    public static int jobs(Collection<TownBuilding.Placed> placed, WardPlan wards) {
        long spared = placed.stream().filter(b -> b.done() && b.kind() == TownBuilding.WORKS && wards.helped(b.plot(), WardPlan.Purpose.CRAFT, placed)).count();
        return jobs(placed) - (int) spared;
    }

    /** The town's finished civic objects, by kind, each as many as it pleases for. */
    public static int[] civic(Collection<TownBuilding.Placed> placed) {
        return java.util.Arrays.stream(TownBuilding.values()).filter(TownBuilding::civic).mapToInt(k -> count(placed, k) * k.pleases()).toArray();
    }
}
