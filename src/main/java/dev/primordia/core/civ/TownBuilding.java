package dev.primordia.core.civ;

import java.util.Optional;

/**
 * The town's buildings, with their price and effect at level 1; {@link BuildingLevels} has levels 2 and 3 (civilization-stage-research.md section 9.4 for costs and effects, section 12 for
 * districts). Each fills one 7x7 plot of the {@link CityPlan} and is built by the town's builders from its blueprint
 * in {@code data/primordia/blueprints/town_<id>.json}. Playhouse, Works, House and Watchtower keep Spore's order of cost
 * in materials (2 to 3 to 4 to 5 for entertainment, factory, house and turret), as the Temple and Workshop do; money is
 * our own. A civic object costs next to nothing, as in Spore: its price is the plot. It is paid up front from the stockpile. The
 * Monument comes later with the Influence route.
 *
 * @param district the district a building of this kind names when it is the first in its quarter; null for a civic object,
 *                 which names none
 */
public enum TownBuilding {
    HOUSE("house", "House", District.HEARTH, 30, 0, "+4 citizens, beds to sleep in"),
    GRANARY("granary", "Granary", District.HEARTH, 40, 0, "Doubles the food store, dawn meals that heal"),
    WATCHTOWER("watchtower", "Watchtower", District.WORKS, 40, 0, "Shoots at raiders, raids seen a dusk earlier"),
    MARKET("market", "Market", District.MARKET, 50, 500, "Trade routes and villager traders"),
    BARRACKS("barracks", "Barracks", District.WORKS, 60, 500, "4 guard posts"),
    WORKSHOP("workshop", "Workshop", District.WORKS, 24, 1000, "Builds vehicles"),
    TEMPLE("temple", "Temple", District.TEMPLE, 16, 1500, "Festivals"),
    /** Spore's entertainment building. */
    PLAYHOUSE("playhouse", "Playhouse", District.TEMPLE, 16, 0, "Entertains 10 citizens. Best beside a House, never beside a Works"),
    /** Spore's factory. It names a Market district, not a Works one, which would make the Houses that belong beside it unhappy. */
    WORKS("works", "Works", District.MARKET, 24, 0, "Jobs for 5 citizens. Earns money every day for each House beside it and for the Hall"),
    FOUNTAIN("fountain", "Fountain", null, 1, 0, "A decoration: keeps 5 citizens content"),
    STATUE("statue", "Statue", null, 1, 0, "A decoration: keeps 5 citizens content"),
    GARDEN("garden", "Garden", null, 1, 0, "A decoration: keeps 5 citizens content"),
    /** Raised from a Great Bone carried to the Hall (docs/home-finds.md): the bone is its price, so it costs no materials. */
    BONE_ARCH("bone_arch", "Bone Arch", null, 0, 0, "A decoration raised from a Great Bone: keeps 5 citizens content. One a town"),
    /** Raised from one piece of each of the planets' eight minerals (docs/minerals.md), which are its price. */
    WORLD_GARDEN("world_garden", "World Garden", null, 0, 0, "A decoration raised from one of each planet mineral: keeps 25 citizens content. One a town"),
    /** The Shaper's Hall ({@link dev.primordia.core.civ.road.ShapeRules}): earthwork orders and road tunnels. */
    SHAPER("shaper", "Shaper's Hall", District.WORKS, 120, 2000, "Orders earthworks on your land, and road tunnels. Needs Town size"),
    /** The Unity Spire (unity-spire-design.md): one per town, a hook for each city on the Atlas. */
    SPIRE("spire", "Unity Spire", District.TEMPLE, 160, 3000, "Hangs a banner for each city that joins you"),
    /** A colony's, never a town's ({@link dev.primordia.core.voyage.DepotRules}). */
    DEPOT("depot", "Depot", District.WORKS, 40, 1500, "Only at a colony: fills and mends ships from orbit");

    /** The four districts (section 12): each quarter is named by the first building placed in it. */
    public enum District {
        HEARTH("Hearth"), MARKET("Market"), WORKS("Works"), TEMPLE("Temple");

        public final String displayName;

        District(String displayName) {
            this.displayName = displayName;
        }
    }

    public final String id, displayName, effect;
    public final District district;
    public final int materials;
    private final int money;

    TownBuilding(String id, String displayName, District district, int materials, int money, String effect) {
        this.id = id;
        this.displayName = displayName;
        this.district = district;
        this.materials = materials;
        this.money = money;
        this.effect = effect;
    }

    /** What it costs the town in money, besides its materials. */
    public int money() {
        return CivTuning.money(money);
    }

    /** The blueprint id: {@code primordia:town_<id>}. */
    public String blueprint() {
        return "primordia:town_" + id;
    }

    public static Optional<TownBuilding> byId(String id) {
        for (TownBuilding b : values()) if (b.id.equals(id)) return Optional.of(b);
        return Optional.empty();
    }

    /** The next kind in the list a town may build, wrapping, for cycling on the blueprint. */
    public TownBuilding next(int step) {
        TownBuilding[] all = values();
        TownBuilding to = this;
        do to = all[Math.floorMod(to.ordinal() + step, all.length)]; while (to.colonyOnly() && to != this);
        return to;
    }

    /**
     * A building on a plot: its kind, the plot, the work order raising it, and whether it is finished (and standing:
     * a wrecked building is not {@code done} until repaired).
     *
     * @param from the blueprint it is being rebuilt from, or "" when nothing is changing: while its citizens turn a
     *             finished building into another look, or raise it, it keeps counting
     * @param level 1 to 3 ({@link BuildingLevels}): what it does now. While it is raised it stays at the level it had
     */
    public record Placed(TownBuilding kind, CityPlan.Plot plot, java.util.UUID order, boolean done, boolean ward, boolean repairing, String from, int level) {
        public Placed {
            level = BuildingLevels.clamp(kind, level);
        }

        public Placed(TownBuilding kind, CityPlan.Plot plot, java.util.UUID order, boolean done, boolean ward, boolean repairing) {
            this(kind, plot, order, done, ward, repairing, "", 1);
        }

        public Placed(TownBuilding kind, CityPlan.Plot plot, java.util.UUID order, boolean done) {
            this(kind, plot, order, done, false, false);
        }

        public Placed(TownBuilding kind, CityPlan.Plot plot, java.util.UUID order, boolean done, boolean ward) {
            this(kind, plot, order, done, ward, false);
        }

        public Placed finished() {
            return finished(level);
        }

        /** Finished, and standing at {@code level}. */
        public Placed finished(int level) {
            return new Placed(kind, plot, order, true, ward, false, "", level);
        }

        public Placed atLevel(int level) {
            return new Placed(kind, plot, order, done, ward, repairing, from, level);
        }

        /** Being rebuilt by the work order {@code to} from the blueprint it stands in now. */
        public Placed refit(java.util.UUID to, String standing) {
            return new Placed(kind, plot, to, true, ward, false, standing, level);
        }

        public boolean refitting() {
            return !from.isEmpty();
        }

        /**
         * Badly damaged: it stops counting (its effect, town size, cheer) until the builders put it back. It keeps its
         * plot, and {@code repairing} marks it as a repair, not a new building.
         */
        public Placed damaged() {
            return new Placed(kind, plot, order, false, ward, true, "", level);
        }

        /** The plots it stands on: its ward's four when it fills one, else its own. */
        public java.util.List<CityPlan.Plot> plots() {
            return ward ? plot.ward().orElse(java.util.List.of(plot)) : java.util.List.of(plot);
        }
    }

    /** Why a building can't go on a plot, checked in this order. */
    public enum Refusal { NOT_LEADER, COLONY_ONLY, NO_PLOT, OUTSIDE_GRID, TAKEN, ONE_ONLY, SMALL, NO_BONE, NO_MINERALS, SHORT, BLOCKED }

    /** Whether it entertains the town's citizens: the Playhouse, and the Temple with its stage. */
    public boolean leisure() {
        return this == TEMPLE || this == PLAYHOUSE;
    }

    /**
     * Whether it is a civic object: a small decoration on a plot. It pleases citizens and does nothing else: it names no
     * district, adds no Renown, or a few of them would make a city.
     */
    public boolean civic() {
        return district == null;
    }

    /** How many plain decorations it counts for: the World Garden, which takes eight kinds of planet to make, for as many as may count of one kind. */
    public int pleases() {
        return this == WORLD_GARDEN ? 5 : 1;
    }

    /** Built only at a colony, on another world. */
    public boolean colonyOnly() {
        return this == DEPOT;
    }

    /** Only one of this kind per town. */
    public boolean unique() {
        return this == SPIRE || this == SHAPER || this == BONE_ARCH || this == WORLD_GARDEN;
    }

    /** Plot rings the town must have before it can build this: the Shaper's Hall waits for Town size. */
    public int minRings() {
        return this == SHAPER ? CitySize.TOWN.rings : 0;
    }

    /**
     * The checks that don't need the world: the plot exists and is inside the grid for the town's size, is free, and
     * the stockpile pays.
     */
    public static Optional<Refusal> refusal(TownBuilding kind, Optional<CityPlan.Plot> plot, int rings,
                                            java.util.Collection<Placed> placed, long materials, long money) {
        return refusal(kind, plot, false, rings, placed, materials, money);
    }

    /** The same, for a building filling the plot's whole ward when {@code ward}. */
    public static Optional<Refusal> refusal(TownBuilding kind, Optional<CityPlan.Plot> plot, boolean ward, int rings,
                                            java.util.Collection<Placed> placed, long materials, long money) {
        if (kind.colonyOnly()) return Optional.of(Refusal.COLONY_ONLY);
        if (plot.isEmpty()) return Optional.of(Refusal.NO_PLOT);
        java.util.List<CityPlan.Plot> need = ward ? plot.get().ward().orElse(java.util.List.of(plot.get())) : java.util.List.of(plot.get());
        for (CityPlan.Plot p : need) if (p.ex() >= rings || p.ez() >= rings) return Optional.of(Refusal.OUTSIDE_GRID);
        for (Placed b : placed) for (CityPlan.Plot p : need) if (b.plots().contains(p)) return Optional.of(Refusal.TAKEN);
        if (kind.unique()) for (Placed b : placed) if (b.kind() == kind) return Optional.of(Refusal.ONE_ONLY);
        if (rings < kind.minRings()) return Optional.of(Refusal.SMALL);
        if (materials < kind.materials || money < kind.money()) return Optional.of(Refusal.SHORT);
        return Optional.empty();
    }
}
