package dev.primordia.core.voyage.ship;

import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.voyage.ship.ShipFixes.Fix;
import dev.primordia.core.voyage.ship.ShipFixes.How;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** How a body fits the cockpit of a ship (docs/shipyard.md, "Built around your body"). Whoever is too tall for it flies all the same, and turns slower. */
public final class CockpitFit {
    private CockpitFit() {}

    /** How tall a body this cockpit holds, in blocks. */
    public static double tall(ModuleVariant v) {
        if (v.gives().fits() > 0) return v.gives().fits() / 10.0;
        return v.size().cells() > 1 || v.shipClass() != ShipClass.A ? CraftRules.ROOMY : CraftRules.PLAIN;
    }

    /** The same of a ship's own cockpit. One without is said to hold anybody: it doesn't fly. */
    public static double tall(ShipLayout l) {
        return l.of(ModuleKind.COCKPIT).stream().findFirst().flatMap(Placed::variant).map(CockpitFit::tall).orElse(CraftRules.ROOMY);
    }

    /** How much more room there is under its glass than under a plain cockpit's. Only one made for a size of body has more or less. */
    public static double room(ShipLayout l) {
        return l.of(ModuleKind.COCKPIT).stream().findFirst().flatMap(Placed::variant).filter(v -> v.gives().fits() > 0).map(v -> tall(v) / CraftRules.PLAIN).orElse(1.0);
    }

    /** How whoever stands this high sits at its helm, as a share of their size. */
    public static double share(ShipLayout l, double height) {
        return CraftRules.inCockpit(height, tall(l));
    }

    /** What the Shipyard says to a pilot who stands this high, or empty for one that fits. */
    public static Optional<FlightCheck.Issue> issue(ShipLayout l, double height) {
        double share = share(l, height);
        return CraftRules.cramped(share) ? l.of(ModuleKind.COCKPIT).stream().findFirst().map(p -> new FlightCheck.Issue(FlightCheck.Code.CRAMPED,
                "You sit hunched in this cockpit: the ship turns " + CraftRules.loses(share) + "% slower and you see less.", ModuleKind.COCKPIT, p)) : Optional.empty();
    }

    /** The lightest cockpit that holds them, in the place of this one where there is room, and else in the hand. */
    public static Optional<Fix> fix(FlightCheck.Issue i, ShipLayout l, double height, Set<String> found, ShipLayout now) {
        List<String> all = roomy(height).filter(id -> {
            String unlock = Modules.get(id).orElseThrow().unlock();
            return unlock.isEmpty() || found.contains(unlock);
        }).toList();
        if (i.where() == null || all.isEmpty()) return Optional.empty();
        for (String id : all) {
            Optional<ShipLayout> next = swapped(l, i.where(), id).filter(n -> FlightCheck.of(n, found, now, FlightCheck.Aboard.NOTHING).stream().noneMatch(FlightCheck.Issue::error));
            if (next.isPresent()) return Optional.of(new Fix(How.FIX, null, i.where(), next.get(), "Puts a " + name(id) + " in its place."));
        }
        return Optional.of(new Fix(How.ADD, all.get(0), null, null, "A " + name(all.get(0)) + " fits. Make room for it."));
    }

    private static java.util.stream.Stream<String> roomy(double height) {
        return Modules.BUNDLED.stream().filter(id -> Modules.get(id).filter(v -> v.kind() == ModuleKind.COCKPIT && v.shipClass() == ShipClass.A && v.maker().isEmpty()
                && !CraftRules.cramped(CraftRules.inCockpit(height, tall(v)))).isPresent()).sorted(Comparator.comparingInt((String id) -> Modules.get(id).orElseThrow().mass()));
    }

    /** With another cockpit where this one is: a longer one may reach out ahead, or back into what is free there. */
    private static Optional<ShipLayout> swapped(ShipLayout l, Placed old, String id) {
        return l.swap(old, id).filter(n -> n.modules().stream().allMatch(ShipLayout.Space.of(n.shipClass())::holds));
    }

    /** A ship as a people builds it that stands this high: with a cockpit for them, where it still flies. */
    public static ShipLayout built(ShipLayout l, double height) {
        Placed at = l.of(ModuleKind.COCKPIT).stream().findFirst().orElse(null);
        if (at == null) return l;
        boolean small = height <= CraftRules.SNUG, big = CraftRules.cramped(share(l, height)) || height > CraftRules.PLAIN;
        if (!small && !big) return l;
        for (String id : small ? List.of("pod_cockpit") : List.of("great_cockpit")) {
            Optional<ShipLayout> next = swapped(l, at, id).filter(Yards::sound);
            if (next.isPresent()) return next.get();
        }
        return l;
    }

    private static String name(String id) {
        return Modules.get(id).orElseThrow().name().toLowerCase(java.util.Locale.ROOT);
    }
}
