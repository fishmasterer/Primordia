package dev.primordia.core.voyage.ship;

import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What is wrong with a ship before it flies, in plain words. An error stops a refit, on the server as in the Shipyard; a
 * warning only tells the pilot.
 */
public final class FlightCheck {
    private FlightCheck() {}

    /** What an issue is about. Errors come first, in the order the Shipyard shows them. DECK is about the pad, not the ship ({@link DeckRules}). */
    public enum Code {
        MISSING(true), TOO_MANY(true), CLASS(true), LOOSE(true), OUTSIDE(true), OVERLAP(true), GEAR(true), ENERGY(true), LOCKED(true), UNKNOWN(true), BELT(true), DECK(true),
        POWER(false), SEATS(false), BLOCKED(false), SHIELD(false), CARGO(false),
        /** A room that can't be walked to from a bay door, so does nothing ({@link RoomKind}). */
        ROOM(false),
        /** A cockpit too small for whoever flies it ({@link CockpitFit}): only the Shipyard says it, who knows the pilot. */
        CRAMPED(false);

        public final boolean error;

        Code(boolean error) {
            this.error = error;
        }
    }

    /**
     * One line of the check.
     *
     * @param kind  the kind of module it is about, or null
     * @param where the module to look at, or null when nothing on the ship is at fault
     */
    public record Issue(Code code, String text, ModuleKind kind, Placed where) {
        public boolean error() {
            return code.error;
        }
    }

    /**
     * Who and what is aboard now.
     *
     * @param crew      people in its seats
     * @param stacks    slots that hold items
     * @param creatures slots the specimens take
     */
    public record Aboard(int crew, int stacks, int creatures) {
        public static final Aboard NOTHING = new Aboard(0, 0, 0);

        /** Whether the cargo and the creatures all have a place on a ship with these numbers. */
        public boolean fits(ShipStats s) {
            return Math.max(0, creatures - s.pens()) + stacks <= s.rows() * 9;
        }
    }

    /** As {@link #of(ShipLayout, Set, ShipLayout, Aboard)} for a ship with nothing fitted before and nothing aboard. */
    public static List<Issue> of(ShipLayout l, Set<String> found) {
        return of(l, found, null, Aboard.NOTHING);
    }

    /**
     * Everything wrong with a layout, errors first.
     *
     * @param found what the pilot has found, their rank's {@code rank<n>} finds with it
     * @param now   the ship as it is, or null: what it already has is never locked, so nobody is stuck with a ship they can't refit
     */
    public static List<Issue> of(ShipLayout l, Set<String> found, ShipLayout now, Aboard aboard) {
        List<Issue> out = new ArrayList<>();
        ShipStats s = ShipStats.of(l);
        for (ModuleKind k : ModuleKind.values()) {
            List<Placed> all = l.of(k);
            if (k.needed && all.isEmpty()) out.add(new Issue(Code.MISSING, "No " + k.title.toLowerCase() + ".", k, null));
            if (k.single && all.size() > 1) out.add(new Issue(Code.TOO_MANY, "One " + k.title.toLowerCase() + " a ship.", k, all.get(1)));
        }
        for (RoomKind r : RoomKind.values()) {
            List<Placed> all = l.modules().stream().filter(p -> p.variant().map(v -> v.room() == r).orElse(false)).toList();
            if (all.size() > r.cap) out.add(new Issue(Code.TOO_MANY, (r.cap == 1 ? "One " + r.title.toLowerCase() : r.cap + " of the " + r.title.toLowerCase()) + " a ship.",
                    ModuleKind.CABIN, all.get(r.cap)));
        }
        Set<String> seen = new LinkedHashSet<>();
        for (Placed p : l.modules()) {
            ModuleVariant v = p.variant().orElse(null);
            if (v != null && v.limit() > 0 && !v.kind().single && l.countAll(Modules.base(p.id())) > v.limit() && seen.add(Modules.base(p.id())))
                out.add(new Issue(Code.TOO_MANY, (v.limit() == 1 ? "One " : v.limit() + " of the ") + v.name() + " a ship.", v.kind(), p));
        }
        List<Placed> turrets = l.of(ModuleKind.HARDPOINT).stream().filter(p -> p.variant().orElseThrow().gives().turret() > 0).toList();
        if (turrets.size() > Combat.MOST_TURRETS && out.stream().noneMatch(i -> i.code() == Code.TOO_MANY && i.kind() == ModuleKind.HARDPOINT))
            out.add(new Issue(Code.TOO_MANY, Combat.MOST_TURRETS + " turrets a ship.", ModuleKind.HARDPOINT, turrets.get(Combat.MOST_TURRETS)));
        // Guns of one kind come alone or as a pair, and a pair is the same gun twice.
        for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT)) {
            List<Placed> guns = l.guns(t);
            if (guns.size() > Combat.MOST_ALIKE) out.add(new Issue(Code.TOO_MANY, "One pair of guns of a kind a ship: " + guns.get(0).variant().orElseThrow().name() + ".", ModuleKind.HARDPOINT, guns.get(Combat.MOST_ALIKE)));
            else guns.stream().filter(p -> !p.id().equals(guns.get(0).id())).findFirst().ifPresent(p -> out.add(new Issue(Code.TOO_MANY,
                    "The " + p.variant().orElseThrow().name() + " and the " + guns.get(0).variant().orElseThrow().name() + " don't match.", ModuleKind.HARDPOINT, p)));
        }
        if (!l.of(ModuleKind.REACTOR).isEmpty()) {
            seen.clear();
            for (Placed p : l.modules()) {
                ModuleVariant v = p.variant().orElse(null);
                if (v == null || v.shipClass().compareTo(l.shipClass()) <= 0 || !seen.add(p.id())) continue;
                if (now != null && now.shipClass() == l.shipClass() && l.count(p.id()) <= now.count(p.id())) continue;
                out.add(new Issue(Code.CLASS, "The " + v.name() + " needs a class " + v.shipClass() + " reactor.", ModuleKind.REACTOR, p));
            }
        }
        // Whatever the ship had: no ship ever had one of these.
        l.modules().stream().filter(p -> VehicleParts.named(p.id())).findFirst().ifPresent(p ->
                out.add(new Issue(Code.UNKNOWN, p.variant().map(v -> "The " + v.name() + " is for vehicles, not ships.").orElse("Vehicle parts don't go on ships."), null, p)));
        List<Placed> loose = loose(l);
        if (!loose.isEmpty()) out.add(new Issue(Code.LOOSE, loose.size() == 1 ? "1 module isn't joined." : loose.size() + " modules aren't joined.", null, loose.get(0)));
        // Only by hand, or when a file makes a module bigger than it was.
        List<Placed> had = now == null ? List.of() : now.modules();
        l.modules().stream().filter(p -> p.size().cells() > 1).filter(p -> l.modules().stream().anyMatch(q -> !q.equals(p) && q.over(p) && !(had.contains(p) && had.contains(q)))).findFirst().ifPresent(p ->
                out.add(new Issue(Code.OVERLAP, "The " + p.variant().orElseThrow().name() + " is in the way of another module.", null, p)));
        ShipClass c = l.shipClass();
        // What the ship had in this class already is let be, as with locks.
        boolean same = now != null && now.shipClass() == c;
        l.modules().stream().filter(p -> !p.cells().stream().allMatch(q -> c.holds(q.x(), q.y(), q.z())) && !(same && now.modules().contains(p))).findFirst().ifPresent(p ->
                out.add(new Issue(Code.OUTSIDE, "Bigger than class " + c + " allows: " + c.wide + " wide, " + c.high + " high, " + c.length + " long.", null, p)));
        if (s.carry() < s.mass()) out.add(new Issue(Code.GEAR, "Gear carries " + s.carry() + " of " + s.mass() + " mass.", ModuleKind.GEAR,
                l.of(ModuleKind.GEAR).stream().findFirst().orElse(null)));
        // Anti-grind rule: full cells always make the drive's longest hop (going home is free).
        int energy = l.modules().stream().flatMap(p -> p.variant().stream()).mapToInt(v -> v.gives().energy()).sum();
        if (energy < s.ring() && !l.of(ModuleKind.CELL).isEmpty()) out.add(new Issue(Code.ENERGY, "It holds " + Math.max(0, energy) + " energy and the drive's longest hop needs "
                + s.ring() + ".", ModuleKind.CELL, l.of(ModuleKind.CELL).get(0)));
        seen.clear();
        for (Placed p : l.modules()) {
            Optional<ModuleVariant> v = p.variant();
            if (now != null && l.count(p.id()) <= now.count(p.id()) || !seen.add(p.id())) continue;
            if (v.isEmpty()) out.add(new Issue(Code.UNKNOWN, "Nobody here can build \"" + p.id() + "\".", null, p));
            else if (!available(v.get(), found)) out.add(new Issue(Code.LOCKED, "The " + v.get().name() + " isn't yours yet. " + ShipRules.howFound(v.get().missing(found)), v.get().kind(), p));
        }
        for (ShipPart t : l.carried())
            if (!ShipRules.available(t, found) && (now == null || !now.belt().contains(t)))
                out.add(new Issue(Code.LOCKED, "The " + t.title + " isn't yours yet. " + ShipRules.howFound(t), null, null));
        if (l.belt().size() > s.belt()) out.add(new Issue(Code.BELT, "The belt has " + s.belt() + " slots for " + l.belt().size() + " tools. Add a hardpoint or a tool mount.",
                ModuleKind.HARDPOINT, null));
        if (new HashSet<>(l.belt()).size() < l.belt().size()) out.add(new Issue(Code.BELT, "One of each tool a ship.", null, null));

        if (s.powerWanted() > s.powerMade() && !l.of(ModuleKind.REACTOR).isEmpty())
            out.add(new Issue(Code.POWER, "Short " + (s.powerWanted() - s.powerMade()) + " power to run it all.", ModuleKind.REACTOR, l.of(ModuleKind.REACTOR).get(0)));
        if (aboard.crew() > s.seats()) out.add(new Issue(Code.SEATS, s.seats() + " seats for a crew of " + aboard.crew() + ".", ModuleKind.CABIN, null));
        for (Placed p : blocked(l)) {
            ModuleKind k = p.variant().orElseThrow().kind();
            out.add(new Issue(Code.BLOCKED, (k == ModuleKind.ENGINE ? "An " : "A ") + k.title.toLowerCase() + " is blocked.", k, p));
        }
        if (s.shield() == 0) out.add(new Issue(Code.SHIELD, "No shield.", ModuleKind.SHIELD, null));
        if (!aboard.fits(s)) out.add(new Issue(Code.CARGO, "What is aboard won't fit the holds.", ModuleKind.HOLD, null));
        if (!l.of(ModuleKind.BAY_DOOR).isEmpty()) {
            Set<Placed> walked = new HashSet<>(Rooms.walked(l, true));
            for (Placed p : l.modules()) {
                RoomKind r = p.variant().map(ModuleVariant::room).orElse(null);
                if (r != null && !walked.contains(p)) out.add(new Issue(Code.ROOM, "The " + r.title + " does nothing until it is joined.", ModuleKind.CABIN, p));
                else if (p.variant().filter(v -> v.kind() == ModuleKind.COLLAR).isPresent() && !walked.contains(p))
                    out.add(new Issue(Code.ROOM, "The docking collar does nothing until it is joined.", ModuleKind.COLLAR, p));
            }
        }
        return out;
    }

    /** The first thing that stops this layout from being built, if anything does. */
    public static Optional<Issue> error(List<Issue> issues) {
        return issues.stream().filter(Issue::error).findFirst();
    }

    public static boolean flies(ShipLayout l, Set<String> found) {
        return error(of(l, found)).isEmpty();
    }

    public static boolean available(ModuleVariant v, Set<String> found) {
        return v.missing(found).isEmpty();
    }

    /** The modules with something against the side that must stay clear. */
    public static List<Placed> blocked(ShipLayout l) {
        return l.modules().stream().filter(p -> p.open().map(o -> l.touching(p).stream().anyMatch(t -> t.side() == o)).orElse(false)).toList();
    }

    /** The modules no chain of joined faces leads to from the cockpit, or a vehicle's driving bench (or, with neither, from the first module). */
    public static List<Placed> loose(ShipLayout l) {
        if (l.modules().isEmpty()) return List.of();
        Set<Placed> reached = new HashSet<>();
        Deque<Placed> next = new ArrayDeque<>();
        Placed start = l.of(ModuleKind.COCKPIT).stream().findFirst().or(() -> VehicleParts.helm(l)).orElse(l.modules().get(0));
        reached.add(start);
        next.add(start);
        while (!next.isEmpty()) {
            Placed p = next.remove();
            for (ShipLayout.Touch t : l.touching(p)) if (t.joined(p) && reached.add(t.other())) next.add(t.other());
        }
        return l.modules().stream().filter(p -> !reached.contains(p)).toList();
    }
}
