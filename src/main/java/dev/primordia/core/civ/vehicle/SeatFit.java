package dev.primordia.core.civ.vehicle;

import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.voyage.ship.ShipFixes.Fix;
import dev.primordia.core.voyage.ship.ShipFixes.How;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Which of the vehicle editor's seats fits a body, and what the editor says of one that doesn't (docs/vehicles.md, "Built around your body"). */
public final class SeatFit {
    private SeatFit() {}

    private record Known(int version, Map<String, Optional<FrameStats.Place>> places) {}

    private static volatile Known known = new Known(-1, Map.of());

    /** The place a part has for one rider, or empty for one that seats nobody. */
    public static Optional<FrameStats.Place> place(String id) {
        Known k = known;
        if (k.version != VehicleParts.version()) {
            Map<String, Optional<FrameStats.Place>> all = new HashMap<>();
            for (String s : VehicleParts.ids()) if (VehicleParts.get(s).filter(p -> p.does().seats() > 0).isPresent())
                all.put(s, FrameStats.seats(new ShipLayout("", List.of(new Placed(s, 1, 1, 2)), List.of(), ShipLayout.STOCK, ShipLayout.STOCK)).stream().findFirst());
            known = k = new Known(VehicleParts.version(), all);
        }
        return k.places.getOrDefault(id, Optional.empty());
    }

    /** The lightest seat a body sits in properly; of two alike the one that seats fewer. Empty for a body none fits. */
    public static Optional<String> smallest(Rider r) {
        return fitting(r).stream().findFirst();
    }

    private static List<String> fitting(Rider r) {
        List<String> out = new ArrayList<>(VehicleParts.ids());
        out.removeIf(id -> place(id).filter(p -> !p.stands() && !CraftRules.cramped(r.share(p))).isEmpty());
        out.sort(Comparator.comparingInt((String id) -> VehicleParts.get(id).orElseThrow().look().mass()).thenComparingInt(id -> VehicleParts.get(id).orElseThrow().does().seats())
                .thenComparing(id -> VehicleParts.get(id).orElseThrow().look().cost().values().stream().mapToInt(Integer::intValue).sum()));
        return out;
    }

    /**
     * How well each seat of a vehicle fits whoever would have it, in the order they are taken ({@link FrameStats#seats}): the one who builds
     * it drives, and its crew have a worker's body.
     */
    public static List<Double> shares(ShipLayout l, Rider driver, Rider crew) {
        List<Double> out = new ArrayList<>();
        for (FrameStats.Place p : FrameStats.seats(l)) out.add((out.isEmpty() ? driver : crew).share(p));
        return out;
    }

    /** The part each place is on, in the same order. */
    private static List<Placed> parts(ShipLayout l) {
        Placed helm = VehicleParts.helm(l).orElse(null);
        List<Placed> out = new ArrayList<>();
        l.modules().stream().filter(p -> VehicleParts.spec(p).map(s -> s.seats() > 0).orElse(false))
                .sorted(Comparator.comparing((Placed p) -> p != helm).thenComparingInt(p -> -p.z()).thenComparingInt(Placed::y))
                .forEach(p -> { for (int i = 0; i < VehicleParts.spec(p).orElseThrow().seats(); i++) out.add(p); });
        return out;
    }

    /** What the editor says of seats too small for who would have them: at most one line for the driver and one for the crew. Neither stops a build. */
    static List<VehicleCheck.Issue> issues(ShipLayout l, Rider driver, Rider crew) {
        List<VehicleCheck.Issue> out = new ArrayList<>();
        List<Double> shares = shares(l, driver, crew);
        List<Placed> on = parts(l);
        if (shares.isEmpty()) return out;
        if (CraftRules.cramped(shares.get(0))) out.add(new VehicleCheck.Issue(VehicleCheck.Code.CRAMPED, "You sit hunched in this seat: it turns " + CraftRules.loses(shares.get(0)) + "% slower and you see less.", on.get(0)));
        int worst = 0, small = 0;
        for (int i = 1; i < shares.size(); i++) if (CraftRules.cramped(shares.get(i))) {
            small++;
            if (worst == 0 || shares.get(i) < shares.get(worst)) worst = i;
        }
        if (small > 0) out.add(new VehicleCheck.Issue(VehicleCheck.Code.CRAMPED_CREW, (small == 1 ? "A seat is" : small + " seats are") + " small for your Workers: they work " + CraftRules.loses(shares.get(worst)) + "% slower there.", on.get(worst)));
        return out;
    }

    /** The seat that would fit, put in the place of the small one where there is room, and else in the hand. */
    static Optional<Fix> fix(VehicleCheck.Issue i, ShipLayout l, Rider driver, Rider crew) {
        List<String> all = fitting(i.code() == VehicleCheck.Code.CRAMPED ? driver : crew);
        if (i.where() == null || all.isEmpty()) return Optional.empty();
        for (String id : all) {
            var next = VehicleParts.get(id).filter(p -> p.does().ways().allows(i.where().turn())).flatMap(p -> l.swap(i.where(), id)).filter(n -> whole(l, n));
            if (next.isPresent()) return Optional.of(new Fix(How.FIX, null, i.where(), next.get(), "Puts a " + name(id) + " in its place."));
        }
        return Optional.of(new Fix(How.ADD, all.get(0), null, null, "A " + name(all.get(0)) + " fits. Make room for it."));
    }

    /** Whether nothing is wrong with a vehicle that wasn't before. */
    private static boolean whole(ShipLayout was, ShipLayout now) {
        List<VehicleCheck.Code> had = VehicleCheck.of(was, true).stream().map(VehicleCheck.Issue::code).toList();
        return VehicleCheck.of(now, true).stream().allMatch(i -> !i.error() || had.contains(i.code()));
    }

    private static String name(String id) {
        return VehicleParts.get(id).orElseThrow().look().name().toLowerCase(java.util.Locale.ROOT);
    }
}
