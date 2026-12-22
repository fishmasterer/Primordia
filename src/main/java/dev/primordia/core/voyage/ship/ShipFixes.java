package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.FlightCheck.Code;
import dev.primordia.core.voyage.ship.FlightCheck.Issue;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What the Shipyard offers beside each line of the flight check: to make the one change that clears it, to put what is
 * missing in the hand, or to show the module at fault. Only ever things the pilot can build. Nothing changes until the
 * pilot clicks the ship.
 */
public final class ShipFixes {
    private ShipFixes() {}

    public enum How {
        /** There is one clear fix: {@link Fix#ship} is the ship with it made. */
        FIX,
        /** A module goes in the hand, for the player to place. */
        ADD,
        /** The view turns to {@link Fix#where}. */
        GO
    }

    /**
     * @param module the module to add or to swap in, or null
     * @param where  the module it is about, or null
     * @param ship   the ship once mended, for {@link How#FIX}
     * @param says   what it does, or what to do there
     */
    public record Fix(How how, String module, Placed where, ShipLayout ship, String says) {}

    /** What to offer for an issue of this layout. Empty when there is nothing to offer but the list it belongs to. */
    public static Optional<Fix> of(Issue i, ShipLayout l, Set<String> found, ShipLayout now) {
        return switch (i.code()) {
            case MISSING, SEATS, SHIELD, CARGO, ENERGY -> add(l, i.kind(), found, 0);
            case GEAR -> {
                ShipStats s = ShipStats.of(l);
                yield add(l, ModuleKind.GEAR, found, s.mass() - s.carry());
            }
            case BELT -> l.belt().size() > ShipStats.of(l).belt() ? add(l, ModuleKind.TOOL_MOUNT, found, 0).or(() -> add(l, ModuleKind.HARDPOINT, found, 0)) : Optional.empty();
            case TOO_MANY -> Optional.of(new Fix(How.FIX, null, i.where(), l.remove(i.where()), "Takes the extra " + title(i.where()) + " off."));
            case CLASS -> reactor(i, l, found, now, i.where().variant().map(ModuleVariant::shipClass).orElse(ShipClass.A)).or(() -> go(i, "Needs a bigger reactor than you can build yet."));
            case POWER -> reactor(i, l, found, now, ShipClass.A).or(() -> lighter(l).map(p -> new Fix(How.GO, null, p, null,
                    "Take off the " + title(p) + ": it wants " + p.variant().map(ModuleVariant::power).orElse(0) + " power.")));
            case LOOSE -> go(i, "Move it so that its gold faces meet the ship's, or take it off.");
            case OUTSIDE -> go(i, "Move it closer in, or take it off.");
            case BLOCKED -> go(i, "Clear the space at its open side.");
            case DECK -> Optional.empty(); // the Shipyard has its own button for it
            case LOCKED, UNKNOWN -> i.where() == null ? Optional.empty() : go(i, "Take it off, or put another in its place.");
        };
    }

    private static Optional<Fix> go(Issue i, String says) {
        return i.where() == null ? Optional.empty() : Optional.of(new Fix(How.GO, null, i.where(), null, says));
    }

    private static String title(Placed p) {
        return p.variant().map(ModuleVariant::name).orElse(p.id());
    }

    /** What a module takes to build, in items: which of two is the cheaper. */
    private static int price(String id) {
        return Modules.get(id).orElseThrow().cost().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** The modules of a kind the pilot can build for a ship of at most this class, cheapest first. */
    private static List<String> yours(ModuleKind k, ShipClass most, Set<String> found) {
        List<String> out = new ArrayList<>();
        for (String id : Modules.ids()) Modules.get(id).filter(v -> v.kind() == k && v.shipClass().compareTo(most) <= 0 && FlightCheck.available(v, found)).ifPresent(v -> out.add(id));
        out.sort(Comparator.comparingInt(ShipFixes::price).thenComparingInt(id -> Modules.get(id).orElseThrow().mass()).thenComparing(id -> id));
        return out;
    }

    /** One more of a kind: the cheapest, or the cheapest that carries what is asked, or else the one that carries most. */
    private static Optional<Fix> add(ShipLayout l, ModuleKind k, Set<String> found, int carry) {
        List<String> all = yours(k, l.of(ModuleKind.REACTOR).isEmpty() ? ShipClass.C : l.shipClass(), found);
        if (k == ModuleKind.REACTOR) all = all.stream().filter(id -> Modules.get(id).orElseThrow().gives().make() >= ShipStats.of(l).powerWanted()).findFirst().map(List::of).orElse(all);
        return all.stream().filter(id -> lift(id) >= carry).findFirst().or(() -> k == ModuleKind.GEAR ? yours(k, l.shipClass(), found).stream().max(Comparator.comparingInt(ShipFixes::lift)) : Optional.empty())
                .map(id -> new Fix(How.ADD, id, null, null, "Puts the " + Modules.get(id).orElseThrow().name() + " in your hand."));
    }

    /** How much more mass a ship may have with one of these: what it carries, less its own. */
    private static int lift(String id) {
        ModuleVariant v = Modules.get(id).orElseThrow();
        return v.kind() == ModuleKind.GEAR ? v.gives().carry() - v.mass() : 0;
    }

    /** The smallest other reactor, of at least a class, that clears an issue and brings no new error. */
    private static Optional<Fix> reactor(Issue i, ShipLayout l, Set<String> found, ShipLayout now, ShipClass least) {
        Placed old = l.of(ModuleKind.REACTOR).get(0);
        Set<Code> errors = codes(l, found, now);
        for (String id : yours(ModuleKind.REACTOR, ShipClass.C, found)) {
            if (id.equals(old.id()) || Modules.get(id).orElseThrow().shipClass().compareTo(least) < 0) continue;
            ShipLayout next = l.place(new Placed(id, old.x(), old.y(), old.z(), old.turn(), old.flip()));
            if (FlightCheck.of(next, found, now, FlightCheck.Aboard.NOTHING).stream().anyMatch(o -> o.code() == i.code() || o.error() && !errors.contains(o.code()))) continue;
            return Optional.of(new Fix(How.FIX, id, old, next, "Puts the " + Modules.get(id).orElseThrow().name() + " in place of the " + title(old) + "."));
        }
        return Optional.empty();
    }

    private static Set<Code> codes(ShipLayout l, Set<String> found, ShipLayout now) {
        Set<Code> out = new HashSet<>();
        for (Issue i : FlightCheck.of(l, found, now, FlightCheck.Aboard.NOTHING)) if (i.error()) out.add(i.code());
        return out;
    }

    /** What to take off for power: the cheapest module that frees enough and that the ship flies without, or the one that frees most. */
    private static Optional<Placed> lighter(ShipLayout l) {
        ShipStats s = ShipStats.of(l);
        int need = s.powerWanted() - s.powerMade();
        List<Placed> may = l.modules().stream().filter(p -> p.variant().map(v -> v.power() > 0 && (!v.kind().needed || l.of(v.kind()).size() > 1)).orElse(false)).toList();
        return may.stream().filter(p -> p.variant().orElseThrow().power() >= need).min(Comparator.comparingInt((Placed p) -> price(p.id())))
                .or(() -> may.stream().max(Comparator.comparingInt(p -> p.variant().orElseThrow().power())));
    }
}
