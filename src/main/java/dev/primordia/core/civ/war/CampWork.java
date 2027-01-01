package dev.primordia.core.civ.war;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What a siege camp makes on one of its plots by order: a plain engine of the parts the Vehicle Workshop uses. Ladders and rams are no longer made,
 * since creatures climb and ram by themselves; their names stay for the sieges saved with them. Pure.
 */
public enum CampWork {
    LADDERS("ladders", "Ladders", null, null),
    RAM("ram", "Ram", VehiclePart.CART, VehiclePart.RAM),
    TOWER("tower", "Siege tower", VehiclePart.WAGON, VehiclePart.SIEGE_TOWER),
    CATAPULT("catapult", "Catapult", VehiclePart.CART, VehiclePart.CATAPULT);

    public final String id, title;
    private final VehiclePart chassis, part;

    CampWork(String id, String title, VehiclePart chassis, VehiclePart part) {
        this.id = id;
        this.title = title;
        this.chassis = chassis;
        this.part = part;
    }

    /** What a camp makes today. */
    public static List<CampWork> offered() {
        return List.of(TOWER, CATAPULT);
    }

    /** Whether it is something a camp made once. */
    public boolean old() {
        return this == LADDERS || this == RAM;
    }

    public static Optional<CampWork> of(String id) {
        for (CampWork w : values()) if (w.id.equals(id)) return Optional.of(w);
        return Optional.empty();
    }

    /** The vehicle it is, in a town's colours; ladders are none. */
    public Optional<VehicleDesign> design(VehicleLooks looks) {
        return chassis == null ? Optional.empty() : Optional.of(VehicleDesign.of(title, chassis, List.of(VehiclePart.WHEELS, part), looks));
    }

    public int ticks() {
        SiegeTuning t = SiegeTuning.now();
        return SiegeRules.SECOND * switch (this) {
            case LADDERS -> 60;
            case RAM -> 180;
            case TOWER -> t.towerSeconds();
            case CATAPULT -> t.catapultSeconds();
        };
    }

    /** The wood in an engine comes out of the town's stockpile. */
    static final Map<String, Integer> FROM_STOCK = dev.primordia.core.civ.vehicle.VehiclePay.FROM_STOCK;

    /** What it takes from the town's stockpile, in materials. */
    public int materials() {
        if (this == LADDERS) return 10;
        int n = 0;
        for (var e : cost().entrySet()) n += FROM_STOCK.getOrDefault(e.getKey(), 0) * e.getValue();
        return n;
    }

    /** What whoever orders it hands over besides, as at a Vehicle Workshop: its iron, sticks, redstone and the like. */
    public Map<String, Integer> items() {
        Map<String, Integer> out = new LinkedHashMap<>(cost());
        out.keySet().removeAll(FROM_STOCK.keySet());
        return out;
    }

    private Map<String, Integer> cost() {
        return design(VehicleLooks.DEFAULT).map(VehicleRules::cost).orElse(Map.of());
    }
}
