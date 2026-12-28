package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A city part way from one look to another. A city that changes hands flies its new owner's colour at once, and its
 * buildings are rebuilt in the owner's look one a day. So a city is cut into {@link #PIECES} pieces, each in a palette
 * of its own ({@link TownForms#palette}): the ten frame lots, the twelve wards, the Hall, the streets and the wall, in
 * the order they are rebuilt. Every column belongs to one piece, and a city whose pieces all share a palette is
 * exactly the one {@link CityBuilder#build} makes.
 */
public final class CityDress {
    private CityDress() {}

    public static final int LOTS = 0, WARDS = LOTS + CityGrid.LOTS.size(), HALL = WARDS + CityGrid.WARDS.size(), STREETS = HALL + 1, WALL = STREETS + 1;
    public static final int PIECES = WALL + 1;
    /** Where the wall's piece starts: its towers' roofs hang one block over the wall street. */
    private static final int WALL_FROM = CityGrid.WALL_STREET;

    /** The piece a column belongs to in a place of this size: a castle has its court's lots, its wall with both its gates, and all the rest in one. */
    public static int pieceAt(int dx, int dz, CitySize size) {
        if (size != CitySize.CASTLE) return pieceAt(dx, dz);
        if (CastlePlan.wallAt(dx, dz)) return WALL;
        if (CastlePlan.keepAt(dx, dz)) return HALL;
        return Math.max(Math.abs(dx), Math.abs(dz)) <= CityGrid.WARDS_OUT - 1 ? pieceAt(dx, dz) : STREETS;
    }

    /** The piece a column of a city belongs to. */
    public static int pieceAt(int dx, int dz) {
        if (Math.max(Math.abs(dx), Math.abs(dz)) >= WALL_FROM) return WALL;
        if (TownDress.onHall(dx, dz)) return HALL;
        for (int i = 0; i < CityGrid.LOTS.size(); i++) if (CityGrid.LOTS.get(i).contains(dx, dz)) return LOTS + i;
        for (int i = 0; i < CityGrid.WARDS.size(); i++) if (CityGrid.WARDS.get(i).contains(dx, dz)) return WARDS + i;
        return STREETS;
    }

    /** The piece a ward is. */
    public static int pieceOf(CityGrid.Ward w) {
        return WARDS + CityGrid.WARDS.indexOf(w);
    }

    /** Every piece in one palette. */
    public static List<String> whole(String palette) {
        return Collections.nCopies(PIECES, palette);
    }

    /** Whether anything stands on a piece at a size, in a look: a village has no wards, and some lots are left as gardens. */
    public static boolean built(CityKit.Look look, CitySize size, int piece) {
        if (piece < WARDS) return !CityBuilder.emptyLots(look, size).contains(CityGrid.LOTS.get(piece).index());
        if (piece < HALL) return size != CitySize.VILLAGE && size != CitySize.CASTLE;
        return true;
    }

    /** Whether a ward's piece holds the city's market. */
    public static boolean market(CityKit.Look look, CitySize size, int piece) {
        if (piece < WARDS || piece >= HALL || size == CitySize.VILLAGE || size == CitySize.CASTLE) return false;
        CityWards.Kind kind = CityWards.kindOf(look, size, CityGrid.WARDS.get(piece - WARDS));
        return kind == CityWards.Kind.MARKET_HALL || kind == CityWards.Kind.MARKET_YARD;
    }

    /** The city with each piece in its own palette. */
    public static CityBuilder.Plan plan(List<String> pieces, CitySize size, int seed) {
        return plan(pieces, size, seed, Map.of());
    }

    /** As above, with what its holder has had put in some of its wards. */
    public static CityBuilder.Plan plan(List<String> pieces, CitySize size, int seed, Map<Integer, CityWards.Kind> placed) {
        return plan(pieces, k -> CityBuilder.build(k, size, seed, placed), size);
    }

    /** The same as it was built when the version of its plan was {@code as}, before {@link PlanTidy} or, for a castle, before its great hall: only for mending those that stand. */
    public static CityBuilder.Plan before(List<String> pieces, CitySize size, int seed, Map<Integer, CityWards.Kind> placed, int as) {
        return plan(pieces, k -> size == CitySize.CASTLE ? CityBuilder.castle(k, seed, as) : as < 3 ? CityBuilder.untidy(k, size, seed, placed) : CityBuilder.build(k, size, seed, placed), size);
    }

    private static CityBuilder.Plan plan(List<String> pieces, java.util.function.Function<CityKit, CityBuilder.Plan> build, CitySize size) {
        Map<String, CityBuilder.Plan> whole = new HashMap<>();
        for (String p : pieces) whole.computeIfAbsent(p, k -> build.apply(TownForms.kit(k)));
        if (whole.size() == 1) return whole.values().iterator().next();
        CityBuilder.Plan out = new CityBuilder.Plan(whole.values().iterator().next().half);
        whole.forEach((palette, plan) -> plan.forEach((x, y, z, b) -> {
            if (pieces.get(pieceAt(x, z, size)).equals(palette)) out.set(x, y, z, b);
        }));
        return out;
    }

    /** Every piece in its own look and wood, but in one colour: what a city flies the moment it changes hands. */
    public static List<String> recoloured(List<String> pieces, String colour) {
        return pieces.stream().map(p -> TownForms.recoloured(p, colour)).toList();
    }

    /**
     * The next day's work: {@code now} with the first building that isn't as {@code want} has it rebuilt. Pieces with
     * nothing on them at this size cost no day. The same list back when there is nothing left to do.
     */
    public static List<String> next(List<String> now, List<String> want, CitySize size) {
        List<String> out = new ArrayList<>(now);
        for (int i = 0; i < PIECES; i++) {
            if (now.get(i).equals(want.get(i))) continue;
            out.set(i, want.get(i));
            if (built(TownForms.look(now.get(i)), size, i) || built(TownForms.look(want.get(i)), size, i)) break;
        }
        return List.copyOf(out);
    }

    /** Where each house is entered from, in lot order, each lot in its own look ({@link CityBuilder#doors}). */
    public static List<int[]> doors(List<String> pieces, CitySize size) {
        List<int[]> out = new ArrayList<>();
        for (int i = LOTS; i < WARDS; i++) {
            CityGrid.Lot l = CityGrid.LOTS.get(i);
            if (built(TownForms.look(pieces.get(i)), size, i)) out.add(CityBuilder.doorOf(l));
        }
        return out;
    }

    /** One block that differs between two plans: what stood there and what will (null for nothing). */
    public record Change(int x, int y, int z, String was, String now) {}

    /** What turns one plan into another, from the top down where things go and from the ground up where they come. */
    public static List<Change> changes(CityBuilder.Plan was, CityBuilder.Plan now) {
        List<Change> down = new ArrayList<>(), up = new ArrayList<>();
        was.forEach((x, y, z, b) -> { if (now.get(x, y, z) == null) down.add(new Change(x, y, z, b, null)); });
        now.forEach((x, y, z, b) -> { if (!b.equals(was.get(x, y, z))) up.add(new Change(x, y, z, was.get(x, y, z), b)); });
        down.sort(java.util.Comparator.comparingInt((Change c) -> -c.y()));
        up.sort(java.util.Comparator.comparingInt(Change::y));
        down.addAll(up);
        return down;
    }
}
