package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * "What do you want?" in the Shipyard: which modules make this ship faster, tougher and so on, best first, each with a line
 * on what it would do here. It only looks: the ship never changes.
 */
public final class ShipGoals {
    private ShipGoals() {}

    public enum Goal {
        FASTER, TOUGHER, CARGO, FARTHER, CREW, FIGHT,
        /** Rooms to live aboard, in the order they help most: a home, food, beds for crew, a bench. */
        LIVE;

        /** The rooms {@link #LIVE} offers, first the most wanted. */
        static final java.util.List<RoomKind> HOME = java.util.List.of(RoomKind.QUARTERS, RoomKind.GALLEY, RoomKind.BUNKS, RoomKind.WORKSHOP);

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One thing that helps.
     *
     * @param id    the module's id, or a belt tool's
     * @param tool  whether it is a belt tool
     * @param gain  how much it helps, to sort by
     * @param says  what it does on this ship: "+2 speed on this ship"
     * @param needs what has to come first, or ""
     * @param swaps the module it goes in place of, for what a ship has only one of, or ""
     */
    public record Help(String id, boolean tool, double gain, String says, String needs, String swaps) {}

    /** Everything that helps with a goal on this ship, the most helpful first. */
    public static List<Help> of(Goal goal, ShipLayout l) {
        List<Help> out = new ArrayList<>();
        ShipStats now = ShipStats.of(l);
        for (String id : Modules.ids()) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (v.room() != null && v.skin() != null) continue; // a house style: the plain room does the same, and fits where this may not
            if (v.withheld()) continue;
            ShipLayout with = fitted(l, id, v);
            if (with == null) continue;
            ShipStats then = ShipStats.of(with);
            double gain = gain(goal, v, now, then);
            if (gain > 0) out.add(new Help(id, false, gain, says(goal, now, then), needs(l, v, now, then),
                    swap(l, id).isEmpty() ? "" : l.of(v.kind()).get(0).variant().map(ModuleVariant::name).orElse("")));
        }
        if (goal == Goal.FIGHT) for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT)) if (t != ShipPart.WARD_SHIELD && BeltRules.tool(t).weapon() && !l.belt().contains(t)) {
            BeltRules.Tool w = BeltRules.tool(t);
            out.add(new Help(t.id, true, 100 + w.damage() * 20 / w.cooldown(), (int) w.damage() + " damage",
                    l.belt().size() < now.belt() ? "" : "A belt slot first", ""));
        }
        out.sort(Comparator.comparingDouble((Help h) -> -h.gain).thenComparing(Help::id));
        return out;
    }

    /** The ship with one more of a module, or with it in place of the one it can have one of. Null when it has it already or there is no room to try. */
    private static ShipLayout fitted(ShipLayout l, String id, ModuleVariant v) {
        if (v.kind().single && !l.of(v.kind()).isEmpty()) return swap(l, id).orElse(null);
        if (v.limit() > 0 && l.countAll(Modules.base(id)) >= v.limit()) return null;
        if (v.room() != null) {
            // A room works only where it can be walked to: beside one that can, and never past its cap.
            if (l.modules().stream().filter(p -> p.variant().map(o -> o.room() == v.room()).orElse(false)).count() >= v.room().cap) return null;
            for (Placed p : Rooms.walked(l, true)) for (ShipLayout.Cell of : p.cells()) for (Side s : Side.values()) {
                int x = of.x() + s.x, y = of.y() + s.y, z = of.z() + s.z;
                if (!p.joins(s) || !ShipClass.C.holds(x, y, z) || l.at(x, y, z).isPresent()) continue;
                Placed at = new Placed(id, x, y, z);
                if (!l.free(at, null)) continue;
                ShipLayout with = l.place(at);
                if (ShipStats.of(with).has(v.room())) return with;
            }
            return null;
        }
        // Its place changes none of the numbers, so any free cell does.
        ShipClass c = ShipClass.C;
        for (int y = 0; y < c.high; y++) for (int x = c.x0; x < c.x0 + c.wide; x++) for (int z = c.z0; z < c.z0 + c.length; z++)
            if (l.free(new Placed(id, x, y, z), null)) return l.place(new Placed(id, x, y, z));
        return null;
    }

    /** The ship with this in place of the one of its kind that it has, for a kind a ship has only one of. Empty when it has none, or this very one. */
    public static java.util.Optional<ShipLayout> swap(ShipLayout l, String id) {
        ModuleVariant v = Modules.get(id).orElseThrow();
        if (!v.kind().single || l.of(v.kind()).isEmpty()) return java.util.Optional.empty();
        Placed old = l.of(v.kind()).get(0);
        return old.id().equals(id) ? java.util.Optional.empty() : l.swap(old, id);
    }

    private static double gain(Goal goal, ModuleVariant v, ShipStats now, ShipStats then) {
        return switch (goal) {
            case FASTER -> then.speed() - now.speed() + (then.speed() < now.speed() ? 0 : (then.turn() - now.turn()) / 100.0);
            // Nearly every module has a little hull: only what is made to take hits is listed.
            case TOUGHER -> then.shield() > now.shield() ? 1000 + then.shield() - now.shield()
                    : v.kind() == ModuleKind.STRUCTURE || v.kind() == ModuleKind.FITTING ? then.hull() - now.hull() : 0;
            case CARGO -> then.cargo() - now.cargo() + (then.pens() - now.pens()) / 10.0;
            case FARTHER -> (then.reach() - now.reach()) * 10 + Math.max(0, then.tank() - now.tank());
            case CREW -> then.seats() - now.seats();
            case FIGHT -> then.belt() - now.belt();
            // Only a room the ship can still have: one that would be over its cap would never work.
            case LIVE -> v.room() != null && Goal.HOME.contains(v.room()) && then.has(v.room()) && (!now.has(v.room()) || then.bunks() > now.bunks())
                    ? Goal.HOME.size() - Goal.HOME.indexOf(v.room()) + (now.has(v.room()) ? 0.5 - Goal.HOME.size() : 0) : 0;
        };
    }

    private static String says(Goal goal, ShipStats a, ShipStats b) {
        List<String> out = new ArrayList<>();
        switch (goal) {
            case FASTER -> {
                add(out, b.speed() - a.speed(), "speed");
                add(out, b.turn() - a.turn(), "turning");
            }
            case TOUGHER -> {
                add(out, b.shield() - a.shield(), "% shield");
                add(out, b.hull() - a.hull(), "hull");
            }
            case CARGO -> {
                add(out, b.cargo() - a.cargo(), "cargo");
                add(out, b.pens() - a.pens(), "creatures");
            }
            case FARTHER -> {
                add(out, b.reach() - a.reach(), "reach");
                add(out, b.tank() - a.tank(), "energy");
            }
            case CREW -> add(out, b.seats() - a.seats(), b.seats() - a.seats() == 1 ? "seat" : "seats");
            case FIGHT -> add(out, b.belt() - a.belt(), b.belt() - a.belt() == 1 ? "belt slot" : "belt slots");
            case LIVE -> {
                for (RoomKind r : Goal.HOME) if (b.has(r) && !a.has(r)) out.add("a " + r.title + ": " + r.does);
                add(out, b.bunks() - a.bunks(), b.bunks() - a.bunks() == 1 ? "bunk" : "bunks");
            }
        }
        return String.join(", ", out);
    }

    private static void add(List<String> out, int by, String what) {
        if (by != 0) out.add((by > 0 ? "+" : "\u2212") + Math.abs(by) + (what.startsWith("%") ? "" : " ") + what);
    }

    private static String needs(ShipLayout l, ModuleVariant v, ShipStats now, ShipStats then) {
        if (v.shipClass().compareTo(l.shipClass()) > 0) return "Class " + v.shipClass() + " reactor";
        int shortOf = then.powerWanted() - then.powerMade();
        if (shortOf > 0 && shortOf > now.powerWanted() - now.powerMade()) return shortOf + " more power first";
        int over = then.mass() - then.carry();
        return over > 0 && then.mass() > now.mass() ? "More gear first" : "";
    }
}
