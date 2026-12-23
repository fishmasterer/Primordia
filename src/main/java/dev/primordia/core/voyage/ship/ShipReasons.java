package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/** Where each of a ship's numbers comes from, and what would better it, in plain words: for whoever builds it. The sums are {@link ShipStats}'. */
public final class ShipReasons {
    private ShipReasons() {}

    /** The numbers the Shipyard shows, in its order. */
    public enum Number {
        MASS, HULL, SHIELD, CARGO, SEATS, TANK, REACH, SPEED, TURN;

        public int of(ShipStats s) {
            return switch (this) {
                case MASS -> s.mass();
                case HULL -> s.hull();
                case SHIELD -> s.shield();
                case CARGO -> s.cargo();
                case SEATS -> s.seats();
                case TANK -> s.tank();
                case REACH -> s.reach();
                case SPEED -> s.speed();
                case TURN -> s.turn();
            };
        }

        /** How full its bar is, 0 to 1: against the most a ship can have, or a big ship's where nothing caps it. */
        public double share(ShipStats s) {
            double most = switch (this) {
                case MASS -> Math.max(1, s.carry());
                case HULL -> ShipStats.MAX_HULL;
                case SHIELD -> 65;
                case CARGO -> ShipStats.MAX_CARGO;
                case SEATS -> ShipStats.MAX_SEATS;
                case TANK -> ShipStats.MAX_ENERGY;
                case REACH -> Math.max(1, dev.primordia.core.galaxy.DriveRange.of(6));
                case SPEED -> ShipStats.MAX_SPEED;
                case TURN -> ShipStats.MAX_TURN;
            };
            return Math.max(0, Math.min(1, of(s) / most));
        }

        /** Whether {@code a} is better than {@code b}: only mass is better small. Above 0 if so, below if worse. */
        public int better(int a, int b) {
            return Integer.compare(a, b) * (this == MASS ? -1 : 1);
        }
    }

    /** What makes a number what it is. Ends with what would raise it, where something would. */
    public static String why(Number n, ShipLayout l) {
        ShipStats s = ShipStats.of(l);
        int value = n.of(s);
        return switch (n) {
            case MASS -> {
                String gear = s.carry() >= value ? "The landing gear carries " + s.carry() + "." : "The landing gear carries only " + s.carry() + ": add gear, or take " + (value - s.carry()) + " mass off.";
                yield "Mass " + value + ": " + parts(l, ModuleVariant::mass) + tools(l) + ". " + gear;
            }
            case HULL -> "Hull " + value + ": " + parts(l, v -> v.gives().hull()) + "." + capped(sum(l, v -> v.gives().hull()), ShipStats.MIN_HULL, ShipStats.MAX_HULL);
            case SHIELD -> value > 0 ? "While it is up, the Ward shield's pool holds " + value + "% of the hull and takes hits first." + pace(s.refill(), " It refills %d%% %s than the plain one.", "faster", "slower") : "No Ward shield aboard. One holds a pool that takes hits before the hull.";
            case CARGO -> value > 0 ? "Cargo " + value + ": " + parts(l, v -> v.gives().cargo()) + "." + capped(sum(l, v -> v.gives().cargo()), 0, ShipStats.MAX_CARGO) : "No hold aboard. Add one to carry items.";
            case SEATS -> "Crew " + value + ": " + parts(l, v -> v.gives().seats()) + "." + capped(sum(l, v -> v.gives().seats()), 1, ShipStats.MAX_SEATS) + rooms(l, s);
            case TANK -> "Energy " + value + ": " + parts(l, v -> v.gives().energy()) + ". " + (s.ring() == 0 ? "There is no drive to use it."
                    : "The drive's longest hop uses " + s.ring() + ".") + capped(sum(l, v -> v.gives().energy()), 1, ShipStats.MAX_ENERGY);
            case REACH -> s.ring() == 0 ? "No star drive aboard, so it can't hop." : "Reach " + value + ": the level " + s.ring() + " drive throws " + s.thrown() + " mass "
                    + (int) dev.primordia.core.galaxy.DriveRange.of(s.ring()) + " far. " + (s.mass() <= s.thrown() ? "Mass " + s.mass() + " takes nothing off."
                    : "Mass " + s.mass() + " shortens it: take " + (s.mass() - s.thrown()) + " off for all of it.")
                    + pace(s.spool(), " It takes %d%% %s to charge than the plain one.", "longer", "less");
            case SPEED -> {
                int push = sum(l, v -> v.gives().thrust()), drag = s.mass() / ShipStats.MASS_A_SPEED, free = ShipStats.COAST + push - drag;
                yield "Speed " + value + ": any ship starts at " + ShipStats.COAST + ", " + (push > 0 ? "engines give " + push : "no engine pushes it") + ", mass " + s.mass() + " takes " + drag + "."
                        + (free < ShipStats.MIN_SPEED ? " No ship is slower: it lacks " + (ShipStats.MIN_SPEED - free) + " to go any faster." : capped(free, ShipStats.MIN_SPEED, ShipStats.MAX_SPEED)
                        + (value < ShipStats.MAX_SPEED ? " Another engine, or less mass, makes it faster." : ""));
            }
            case TURN -> {
                int more = sum(l, v -> v.gives().turn()), engines = l.of(ModuleKind.ENGINE).size(), swung = ShipStats.SWING + ShipStats.SWING_AN_ENGINE * engines,
                        off = ShipStats.stiffness(s.mass(), engines);
                yield "Turn " + value + ": any ship starts at " + ShipStats.TURN + (more != 0 ? ", " + parts(l, v -> v.gives().turn()) : "")
                        + (off > 0 ? ". The engines swing " + swung + " mass, and the rest takes " + off + ". Another engine or less mass helps." : ". The engines swing " + swung + " mass, which is enough.")
                        + capped(ShipStats.TURN + more - off, ShipStats.MIN_TURN, ShipStats.MAX_TURN);
            }
        };
    }

    /** A sentence on how far a pace in hundredths is from the plain one, or "". */
    private static String pace(int v, String says, String over, String under) {
        return v == 100 ? "" : String.format(java.util.Locale.ROOT, says, Math.abs(v - 100), v > 100 ? over : under);
    }

    /** What each room aboard does, and which do nothing yet because nobody can walk to them. */
    static String rooms(ShipLayout l, ShipStats s) {
        StringBuilder out = new StringBuilder();
        java.util.Set<RoomKind> cut = java.util.EnumSet.noneOf(RoomKind.class);
        for (Placed p : l.modules()) p.variant().map(ModuleVariant::room).filter(r -> !s.has(r)).ifPresent(cut::add);
        for (RoomKind r : RoomKind.values()) {
            if (s.has(r)) out.append(" The ").append(r.title).append(": ").append(r.does).append('.');
            else if (cut.contains(r)) out.append(" The ").append(r.title).append(" does nothing until it is joined to a room the bay door leads to.");
        }
        if (s.bunks() > 0) out.append(" Bunks for ").append(s.bunks()).append(" crew.");
        return out.toString();
    }

    private static int sum(ShipLayout l, ToIntFunction<ModuleVariant> of) {
        return l.modules().stream().flatMap(p -> p.variant().stream()).mapToInt(of).sum();
    }

    private static String capped(int raw, int least, int most) {
        return raw > most ? " No ship has more than " + most + "." : raw < least ? " No ship has less than " + least + "." : "";
    }

    /** What the belt's tools weigh: a Pulse cannon is heavy. */
    private static String tools(ShipLayout l) {
        int mass = 0;
        for (ShipPart t : l.carried()) mass -= t.speed * ShipStats.MASS_A_SPEED;
        return mass == 0 ? "" : ", tools " + mass;
    }

    /** What each kind of module gives, the most first: "engines 24, a cabin 4 and the rest 3". */
    private static String parts(ShipLayout l, ToIntFunction<ModuleVariant> of) {
        Map<ModuleKind, int[]> by = new EnumMap<>(ModuleKind.class);
        for (Placed p : l.modules()) p.variant().filter(v -> of.applyAsInt(v) != 0).ifPresent(v -> {
            int[] n = by.computeIfAbsent(v.kind(), k -> new int[2]);
            n[0] += of.applyAsInt(v);
            n[1]++;
        });
        List<Map.Entry<ModuleKind, int[]>> all = new ArrayList<>(by.entrySet());
        all.sort((a, b) -> Integer.compare(Math.abs(b.getValue()[0]), Math.abs(a.getValue()[0])));
        List<String> out = new ArrayList<>();
        int rest = 0;
        for (int i = 0; i < all.size(); i++) {
            int[] n = all.get(i).getValue();
            if (i < 3 || all.size() == 4) out.add(name(all.get(i).getKey(), n[1]) + " " + n[0]);
            else rest += n[0];
        }
        if (rest != 0) out.add("the rest " + rest);
        return out.isEmpty() ? "nothing aboard gives any" : String.join(", ", out);
    }

    private static String name(ModuleKind k, int n) {
        String one = k.title.toLowerCase();
        return n == 1 || k == ModuleKind.GEAR || k == ModuleKind.STRUCTURE ? one : n + " " + one + "s";
    }
}
