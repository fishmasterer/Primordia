package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownIncome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Planning a city you hold. As in Spore, whoever holds a city chooses what stands in it: Houses, Works, Playhouses and, for
 * Spore's turrets, Barracks. Each goes in one of the city's twelve wards, in place of what stood there, and is linked to the
 * buildings beside it by the town's own rules ({@link TownEffects#links}). A ward left alone keeps what its people built.
 */
public final class CityPlans {
    private CityPlans() {}

    /** What can be placed, in the order the screen lists it. */
    public static final List<TownBuilding> BUILDS = List.of(TownBuilding.HOUSE, TownBuilding.WORKS, TownBuilding.PLAYHOUSE, TownBuilding.BARRACKS);
    public static final int WARDS = CityGrid.WARDS.size();
    /** The most a plan's links move a city's loyalty a day, either way (ours). */
    public static final int MOST_MOOD = 3;

    /** What a town's or city's own people put up besides its tavern, by the name each is saved under, the first to choose its ward first. */
    public static final Map<String, CityWards.Kind> OWN = own();
    private static final List<CityWards.Kind> GIVES_WAY = List.of(CityWards.Kind.HOMES, CityWards.Kind.HOMES_GARDEN, CityWards.Kind.SHOPS, CityWards.Kind.GARDENS);

    private static Map<String, CityWards.Kind> own() {
        Map<String, CityWards.Kind> out = new LinkedHashMap<>();
        out.put("back_street", CityWards.Kind.BACK_STREET);
        out.put("jail", CityWards.Kind.JAIL);
        return out;
    }

    /**
     * The ward for one of {@link #OWN}: the last of the city's houses, or of what else can give way. None if there is nothing left that can.
     *
     * @param built what the city's own people build in each ward
     * @param taken the wards that have something else put in them, the tavern among them
     */
    public static Optional<Integer> spare(List<CityWards.Kind> built, Map<Integer, CityWards.Kind> taken) {
        for (CityWards.Kind k : GIVES_WAY) for (int i = built.size() - 1; i >= 0; i--) if (built.get(i) == k && !taken.containsKey(i)) return Optional.of(i);
        return Optional.empty();
    }

    /** The ward building a kind goes up as. */
    public static CityWards.Kind ward(TownBuilding kind) {
        return switch (kind) {
            case WORKS -> CityWards.Kind.WORKS;
            case PLAYHOUSE -> CityWards.Kind.TAVERN;
            case BARRACKS -> CityWards.Kind.BARRACKS;
            default -> CityWards.Kind.HOMES;
        };
    }

    /** The wards of a plan as the city's builders take them. */
    public static Map<Integer, CityWards.Kind> wards(Map<Integer, TownBuilding> placed) {
        Map<Integer, CityWards.Kind> out = new LinkedHashMap<>();
        placed.forEach((i, k) -> out.put(i, ward(k)));
        return out;
    }

    /** What a ward its own people built counts as; empty for gardens, sites and stores, which link to nothing. */
    static Optional<TownBuilding> counts(CityWards.Kind kind) {
        return Optional.ofNullable(switch (kind) {
            case HOMES, HOMES_GARDEN -> TownBuilding.HOUSE;
            case MARKET_HALL, MARKET_YARD, SHOPS -> TownBuilding.MARKET;
            case TEMPLE, CHAPEL, CLOISTER -> TownBuilding.TEMPLE;
            case BARRACKS, DRILL -> TownBuilding.BARRACKS;
            case GRANARY -> TownBuilding.GRANARY;
            case WORKSHOP -> TownBuilding.WORKSHOP;
            case PLAYHOUSE, TAVERN -> TownBuilding.PLAYHOUSE;
            case WORKS -> TownBuilding.WORKS;
            default -> null;
        });
    }

    /** One building of a city on the town's grid. {@code ward} is its index, or -1 for a house on the square. */
    public record Stands(TownBuilding.Placed building, int ward) {}

    /** The plot a ward's building is filed under. */
    public static CityPlan.Plot plot(int ward) {
        CityGrid.Ward w = CityGrid.WARDS.get(ward);
        CityPlan.Plot p = CityPlan.plotAt(w.x0() + 3, w.z0() + 3, CitySize.CITY.rings).orElseThrow();
        return p.ward().orElseThrow().get(0);
    }

    /**
     * Everything that stands in a city, houses first.
     *
     * @param looks  the look of each {@link CityDress} piece
     * @param placed what has been put in a ward, by its index
     */
    public static List<Stands> layout(List<CityKit.Look> looks, CitySize size, Map<Integer, TownBuilding> placed) {
        List<Stands> homes = new ArrayList<>(), rest = new ArrayList<>();
        for (int i = CityDress.LOTS; i < CityDress.WARDS; i++) {
            if (!CityDress.built(looks.get(i), size, i)) continue;
            CityGrid.Lot l = CityGrid.LOTS.get(i);
            CityPlan.plotAt(l.x0() + 3, l.z0() + 3, CitySize.CITY.rings)
                    .ifPresent(p -> homes.add(new Stands(new TownBuilding.Placed(TownBuilding.HOUSE, p, new UUID(0, homes.size()), true), -1)));
        }
        if (size != CitySize.VILLAGE)
            for (int i = 0; i < WARDS; i++) {
                TownBuilding kind = placed.containsKey(i) ? placed.get(i)
                        : counts(CityWards.kindOf(looks.get(CityDress.WARDS + i), size, CityGrid.WARDS.get(i))).orElse(null);
                if (kind == null) continue;
                (kind == TownBuilding.HOUSE ? homes : rest).add(new Stands(new TownBuilding.Placed(kind, plot(i), new UUID(1, i), true, true), i));
            }
        homes.addAll(rest);
        return homes;
    }

    private static List<TownBuilding.Placed> buildings(List<Stands> layout) {
        return layout.stream().map(Stands::building).toList();
    }

    /** Works a city of a level has room for: one at level 2, three at level 5 (ours). */
    public static int mostWorks(int level) {
        return Math.max(1, (level + 1) / 2);
    }

    /** What a city's Works earn a day by their links, as far as it has citizens to work them; before the money scale. */
    public static double earns(List<Stands> layout, int citizens) {
        List<TownBuilding.Placed> all = buildings(layout);
        return TownEffects.links(all, CitySize.CITY.rings).stream().mapToDouble(TownEffects.Link::credits).sum() * TownIncome.staffed(all, citizens);
    }

    /** What a planned city makes a day before how it was won counts: what its Works earn, and never less than it makes by itself. */
    public static double base(List<Stands> layout, int level, int citizens) {
        return Math.max(IncomeTuning.now().cityLevel() * level, earns(layout, citizens));
    }

    /** What a plan does to the city's loyalty a day: its links' cheer over what the city had by itself. */
    public static int mood(List<Stands> own, List<Stands> planned) {
        int d = TownEffects.cheer(buildings(planned), CitySize.CITY.rings) - TownEffects.cheer(buildings(own), CitySize.CITY.rings);
        return Math.max(-MOST_MOOD, Math.min(MOST_MOOD, d));
    }

    /** The houses a plan adds to a city, or takes from it. */
    public static int homes(List<Stands> own, List<Stands> planned) {
        return count(planned, TownBuilding.HOUSE) - count(own, TownBuilding.HOUSE);
    }

    static int count(List<Stands> layout, TownBuilding kind) {
        return (int) layout.stream().filter(s -> s.building().kind() == kind).count();
    }

    // ---- placing ----------------------------------------------------------------------------------------------------

    /** Why nothing can be placed in a ward now. */
    public enum Refusal { NOT_YOURS, NOT_YOU, SIEGE, VILLAGE, RUINS, BUSY, SAME, WORKS_FULL, COST }

    /**
     * @param holds   the town decides for this city
     * @param may     this player may build for the town
     * @param ruined  the ward lies in ruins
     * @param pending something is already going up there
     * @param now     what has been placed, finished or not
     * @param afford  the town can pay
     */
    public static Optional<Refusal> refusal(boolean holds, boolean may, boolean siege, CitySize size, boolean ruined, boolean pending,
                                            Map<Integer, TownBuilding> now, int ward, TownBuilding kind, int level, boolean afford) {
        if (!holds) return Optional.of(Refusal.NOT_YOURS);
        if (!may) return Optional.of(Refusal.NOT_YOU);
        if (siege) return Optional.of(Refusal.SIEGE);
        if (size == CitySize.VILLAGE) return Optional.of(Refusal.VILLAGE);
        if (ruined) return Optional.of(Refusal.RUINS);
        if (pending) return Optional.of(Refusal.BUSY);
        if (now.get(ward) == kind) return Optional.of(Refusal.SAME);
        if (kind == TownBuilding.WORKS && now.values().stream().filter(k -> k == TownBuilding.WORKS).count() >= mostWorks(level)) return Optional.of(Refusal.WORKS_FULL);
        return afford ? Optional.empty() : Optional.of(Refusal.COST);
    }

    /** The day something ordered today is finished: the city's citizens put up one building a day, in turn. */
    public static long ready(long today, java.util.Collection<Long> waiting) {
        long last = today;
        for (long w : waiting) last = Math.max(last, w);
        return last + 1;
    }

    // ---- the governor -----------------------------------------------------------------------------------------------

    public record Pick(int ward, TownBuilding kind) {}

    /** Wards a governor fills by itself, so that the city keeps some of its own (ours). */
    public static int governorFills(int level) {
        return level + 1;
    }

    /**
     * What a governor would place next by its focus: Grow wants homes, Trade a Works and then homes beside it, Defend a
     * Barracks. A Playhouse comes first when the links have made the city glum. It takes the ward where the building
     * earns and cheers most, and only one nobody has placed anything in.
     */
    public static Optional<Pick> suggest(List<CityKit.Look> looks, CitySize size, Map<Integer, TownBuilding> placed, GovernorRules.Focus focus,
                                         int level, int citizens) {
        if (size == CitySize.VILLAGE || placed.size() >= governorFills(level)) return Optional.empty();
        List<Stands> own = layout(looks, size, Map.of()), now = layout(looks, size, placed);
        long works = placed.values().stream().filter(k -> k == TownBuilding.WORKS).count();
        TownBuilding kind;
        if (mood(own, now) < 0) kind = TownBuilding.PLAYHOUSE;
        else kind = switch (focus) {
            case TRADE -> works < mostWorks(level) ? TownBuilding.WORKS : TownBuilding.HOUSE;
            case DEFEND -> placed.containsValue(TownBuilding.BARRACKS) ? TownBuilding.PLAYHOUSE : TownBuilding.BARRACKS;
            case GROW -> TownBuilding.HOUSE;
        };
        Pick best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < WARDS; i++) {
            if (placed.containsKey(i)) continue;
            Map<Integer, TownBuilding> then = new LinkedHashMap<>(placed);
            then.put(i, kind);
            List<Stands> all = layout(looks, size, then);
            double worth = earns(all, citizens) / Math.max(1, IncomeTuning.now().worksLink()) + 0.5 * TownEffects.cheer(buildings(all), CitySize.CITY.rings)
                    + 0.1 * homes(now, all);
            if (worth > most) { most = worth; best = new Pick(i, kind); }
        }
        return Optional.ofNullable(best);
    }
}
