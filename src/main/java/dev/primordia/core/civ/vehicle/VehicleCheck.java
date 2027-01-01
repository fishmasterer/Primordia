package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.ShipFixes.Fix;
import dev.primordia.core.voyage.ship.ShipFixes.How;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What is wrong with a vehicle built from parts, in plain words, and what the editor offers for it. An error stops the build,
 * on the server as in the editor; a warning only tells the player.
 */
public final class VehicleCheck {
    private VehicleCheck() {}

    /** What an issue is about. Errors come first, in the order the editor shows them. */
    public enum Code {
        SHIP_PART(true), UNKNOWN(true), TOO_MANY(true), LIMIT(true), LOCKED(true), BENCH(true), OUTSIDE(true), OVERLAP(true), LOOSE(true), FACING(true),
        MIXED(true), WHEELS_AND_LEGS(true), RAIL_WHEELS(true), WINGS_AND_BAGS(true), WRONG_KIND(true), NO_MOVER(true), NO_OARS(true), OFF_GROUND(true), CARRY(true), FLOAT(true), ENGINE(true),
        BURNER(true), PROPELLER(true), TAIL(true), LANDING(true), LIFT(true), TAKE_OFF(true), ON_BED(true), ONE_SIEGE_JOB(true), TOWER(true), ONE_PURPOSE(true), ONE_WORK(true), BLOCKED(true),
        CRAMPED(false), CRAMPED_CREW(false), SLOW(false), LARGE_BODY(false), CRATES(false), RAILS(false), OARS_SEAT(false), NO_PURPOSE(false), PLATE(false), HORN(false);

        public final boolean error;

        Code(boolean error) {
            this.error = error;
        }
    }

    /**
     * One line of the check.
     *
     * @param where the part to look at, or null when no one part is at fault
     */
    public record Issue(Code code, String text, Placed where) {
        public boolean error() {
            return code.error;
        }
    }

    private static final String BENCH = "v_bench", WHEEL = "v_wheel", HULL = "v_hull", OARS = "v_oars", WING = "v_wing", BAG = "v_gas_bag", BED = "v_bed",
            BURNER = "v_burner", PROPELLER = "v_propeller", TAIL = "v_tail";
    /** The engines, the plainest first. */
    private static final List<String> ENGINES = List.of("v_boiler", "v_spring_engine", "v_blast_engine");

    /**
     * Everything wrong with a vehicle, errors first.
     *
     * @param air whether its town may build air vehicles yet
     */
    public static List<Issue> of(ShipLayout l, boolean air) {
        List<Issue> out = new ArrayList<>();
        FrameStats s = FrameStats.of(l);
        boolean flies = s.domain() == Domain.AIR, sails = s.domain() == Domain.SEA, land = s.domain() == Domain.LAND;
        for (Placed p : l.modules()) {
            if (!VehicleParts.named(p.id())) add(out, Code.SHIP_PART, "Ship modules don't go on vehicles.", p);
            else if (p.variant().isEmpty()) add(out, Code.UNKNOWN, "Nobody here can build \"" + p.id() + "\".", p);
        }
        if (!l.belt().isEmpty()) add(out, Code.SHIP_PART, "Ship modules don't go on vehicles.", null);

        if (l.modules().size() > VehicleTuning.MOST_PARTS || l.encode().length() > VehicleTuning.MOST_CODE)
            add(out, Code.TOO_MANY, VehicleTuning.MOST_PARTS + " parts at most.", l.modules().get(l.modules().size() - 1));
        Map<String, Integer> count = new HashMap<>();
        for (Placed p : l.modules()) {
            ModuleVariant v = p.variant().orElse(null);
            if (v == null || v.limit() == 0 || count.merge(VehicleParts.kin(p.id()), 1, Integer::sum) != v.limit() + 1) continue;
            out.add(new Issue(Code.LIMIT, v.limit() == 1 ? "One " + kin(p, v) + " per vehicle." : v.limit() + " " + kin(p, v) + "s per vehicle at most.", p));
        }
        if (!air) first(l, p -> p.on().equals(java.util.Set.of(Domain.AIR))).ifPresent(p -> add(out, Code.LOCKED, "Hold " + VehicleTuning.AIR_CITIES + " cities to build air vehicles.", p));

        if (VehicleParts.helm(l).isEmpty()) add(out, Code.BENCH, "Nobody can drive it.", null);
        l.modules().stream().filter(p -> !ShipLayout.Space.VEHICLE.holds(p)).findFirst().ifPresent(p -> add(out, Code.OUTSIDE, "A part sticks out of the build space.", p));
        l.modules().stream().filter(p -> l.modules().stream().anyMatch(q -> q != p && q.over(p))).findFirst().ifPresent(p -> add(out, Code.OVERLAP, "Two parts share a cell.", p));
        List<Placed> loose = FlightCheck.loose(l);
        if (!loose.isEmpty()) add(out, Code.LOOSE, loose.size() == 1 ? "A part isn't joined on." : loose.size() + " parts aren't joined on.", loose.get(0));
        l.modules().stream().filter(p -> !VehicleParts.faces(p)).findFirst().ifPresent(p -> add(out, Code.FACING, "The " + name(p) + " faces the wrong way.", p));

        // ---- how it moves
        Optional<Placed> wheel = first(l, p -> p.group() == Group.WHEELS), leg = first(l, VehiclePartSpec::step);
        if (sails) wheel.ifPresent(p -> add(out, Code.MIXED, "Wheels and a hull don't mix. Pick land or sea.", p));
        if (leg.isPresent() && first(l, p -> p.group() == Group.WHEELS && !p.step()).isPresent()) add(out, Code.WHEELS_AND_LEGS, "Use wheels or legs, not both.", leg.get());
        first(l, VehiclePartSpec::rail).ifPresent(p -> {
            if (flies) add(out, Code.RAIL_WHEELS, "Rail wheels only go on a land vehicle.", p);
            else if (first(l, q -> q.group() == Group.WHEELS && !q.rail()).isPresent()) add(out, Code.RAIL_WHEELS, "Rail wheels don't mix with other wheels or legs.", p);
        });
        boolean wings = first(l, p -> p.wing() > 0).isPresent(), bags = first(l, p -> p.bag() > 0).isPresent();
        if (wings && bags) add(out, Code.WINGS_AND_BAGS, "Wings or a gas bag, not both.", first(l, p -> p.bag() > 0).get());
        first(l, p -> !p.on().contains(s.domain()) && p.group() != Group.WHEELS).ifPresent(p ->
                add(out, Code.WRONG_KIND, "The " + name(p) + " doesn't go on " + (land ? "a land vehicle." : sails ? "a boat." : "an air vehicle."), p));
        if (land && wheel.isEmpty()) add(out, Code.NO_MOVER, "It can't move. Add wheels, a hull or wings.", null);
        if (sails && first(l, p -> p.group() == Group.BOAT && p.moves()).isEmpty()) add(out, Code.NO_OARS, "A boat needs oars, a sail or a paddle wheel.", null);
        int low = l.modules().stream().mapToInt(Placed::y).min().orElse(0);
        l.modules().stream().filter(p -> p.y() > low && VehicleParts.spec(p).map(x -> x.group() == Group.WHEELS).orElse(false)).findFirst().ifPresent(p ->
                add(out, Code.OFF_GROUND, "The " + name(p) + " doesn't touch the ground.", p));
        if (wheel.isPresent() && !sails && s.carry() < s.weight()) add(out, Code.CARRY, "Too heavy for its " + (leg.isPresent() ? "legs" : "wheels") + ": weight " + s.weight() + ", they carry " + s.carry() + ".", wheel.get());
        if ((sails || flies && wings && wheel.isEmpty() && s.floats() > 0) && s.floats() < s.weight())
            add(out, Code.FLOAT, "It would sink: weight " + s.weight() + ", it floats " + s.floats() + ".", first(l, p -> p.floats() > 0).orElse(null));
        if (!s.engine()) first(l, VehiclePartSpec::driven).ifPresent(p -> add(out, Code.ENGINE, "A " + name(p) + " needs an engine.", p));
        if (flies) {
            if (bags && first(l, VehiclePartSpec::burner).isEmpty()) add(out, Code.BURNER, "A gas bag needs a burner.", first(l, p -> p.bag() > 0).get());
            else if (s.lift() < s.weight()) add(out, Code.LIFT, "Too heavy to fly: weight " + s.weight() + ", lift " + s.lift() + ".", first(l, p -> p.wing() > 0 || p.bag() > 0).orElse(null));
        }
        if (flies && wings) {
            if (first(l, p -> p.group() == Group.AIR && p.driven()).isEmpty()) add(out, Code.PROPELLER, "A plane needs a propeller.", null);
            if (first(l, p -> p.turn() > 0).isEmpty()) add(out, Code.TAIL, "A plane needs a tail fin.", null);
            if (wheel.isEmpty() && s.floats() == 0) add(out, Code.LANDING, "A plane needs wheels or floats to land on.", null);
            else if (s.speed() < VehicleTuning.TAKE_OFF) add(out, Code.TAKE_OFF, "Too slow to take off: " + speed(s.speed()) + ", it needs " + speed(VehicleTuning.TAKE_OFF) + ".", wheel.orElse(null));
        }

        // ---- what it is for
        l.modules().stream().filter(p -> !VehicleParts.stands(l, p)).findFirst().ifPresent(p ->
                add(out, Code.ON_BED, "A " + name(p) + " stands on a cart bed.", p));
        List<Placed> jobs = all(l, p -> p.group() == Group.FIGHT);
        if (jobs.stream().map(p -> VehicleParts.spec(p).orElseThrow().is()).distinct().count() > 1) add(out, Code.ONE_SIEGE_JOB, "One siege job per vehicle: a ram, a catapult, a bolt thrower or a siege tower.", jobs.get(jobs.size() - 1));
        if (!s.heavy()) FrameStats.part(l, VehiclePart.SIEGE_TOWER).ifPresent(p -> add(out, Code.TOWER, "A siege tower needs a heavy vehicle (weight over " + VehicleTuning.HEAVY + ").", p));
        List<Placed> purposes = all(l, p -> p.group().purpose());
        if (flies && purposes.size() > 1) add(out, Code.ONE_PURPOSE, "An air vehicle carries one purpose part.", purposes.get(purposes.size() - 1));
        List<Placed> works = all(l, p -> p.work() != null || p.bore());
        boolean bores = first(l, VehiclePartSpec::bore).isPresent();
        if (works.size() > 1 && (bores || !Work.together(Work.of(l)))) add(out, Code.ONE_WORK, "One work part per vehicle. Only a reaper and a seed drill go together.", works.get(works.size() - 1));
        FlightCheck.blocked(l).stream().findFirst().ifPresent(p -> add(out, Code.BLOCKED, "The " + name(p) + " needs a clear front.", p));

        // ---- warnings
        double most = Math.max(s.speed(), s.airSpeed());
        boolean road = s.domain() == VehiclePart.Domain.LAND;
        int cap = road ? VehicleRules.CARGO_ROAD_CAP : VehicleRules.CARGO_SPEED_CAP;
        if (most > 0 && s.weight() > s.pull()) {
            double plain = most + (s.weight() - s.pull()) / VehicleTuning.OVER_A_SPEED * (s.steps() && !flies ? VehicleRules.LEGS_FACTOR : 1);
            // A block a second nobody misses, and the guide's own carts lose that much.
            if (plain - most > 1 && (first(l, VehiclePartSpec::onBed).isEmpty() || s.rail() || most < cap)) add(out, Code.SLOW, "Heavy for its pull: speed " + speed(most) + " of " + speed(plain) + ". Add an engine or take weight off.", null);
        }
        if (s.needsPull()) add(out, Code.LARGE_BODY, "Heavy: only a large body can drive it. Add an engine.", null);
        if (s.rail()) add(out, Code.RAILS, "On rails it goes " + speed(s.speed()) + ", crates or not. Off them it crawls at " + speed(RailRules.CRAWL) + ".", null);
        else first(l, VehiclePartSpec::onBed).ifPresent(p -> add(out, Code.CRATES, road ? "With crates it goes " + speed(s.speed()) + " on a road and " + speed(s.on(VehicleRules.Ground.ROUGH)) + " off one." : "Crates hold it to " + cap + " speed.", p));
        first(l, VehiclePartSpec::row).ifPresent(p -> add(out, Code.OARS_SEAT, "Oars take a seat: " + s.seats() + " left.", p));
        if (s.purpose() == FrameStats.Purpose.NONE) add(out, Code.NO_PURPOSE, "No purpose yet. Add a crate, a weapon, a horn or a tap rig.", null);
        first(l, p -> p.armour() > 0).filter(p -> FrameStats.armour(l, Mount.FRONT) == 1 && FrameStats.armour(l, Mount.SIDES) == 1).ifPresent(p ->
                add(out, Code.PLATE, "This plate shields no side. The front needs 2 plates, each side 1.", p));
        if (!jobs.isEmpty()) first(l, p -> p.voice() > 0).ifPresent(p -> add(out, Code.HORN, "With a weapon aboard, the " + name(p) + " sways no one.", p));
        out.sort(java.util.Comparator.comparing(Issue::code));
        return List.copyOf(out);
    }

    /** The same, with what is said of seats too small for the one who builds it or for its crew ({@link SeatFit}). */
    public static List<Issue> of(ShipLayout l, boolean air, dev.primordia.core.craft.Rider driver, dev.primordia.core.craft.Rider crew) {
        List<Issue> out = new ArrayList<>(of(l, air));
        out.addAll(SeatFit.issues(l, driver, crew));
        out.sort(java.util.Comparator.comparing(Issue::code));
        return List.copyOf(out);
    }

    /** What the editor offers for a line, with seats that fit these two. */
    public static Optional<Fix> fix(Issue i, ShipLayout l, dev.primordia.core.craft.Rider driver, dev.primordia.core.craft.Rider crew) {
        return i.code() == Code.CRAMPED || i.code() == Code.CRAMPED_CREW ? SeatFit.fix(i, l, driver, crew) : fix(i, l);
    }

    /** The first thing that stops this vehicle from being built, if anything does. */
    public static Optional<Issue> error(List<Issue> issues) {
        return issues.stream().filter(Issue::error).findFirst();
    }

    public static boolean builds(ShipLayout l, boolean air) {
        return error(of(l, air)).isEmpty();
    }

    /** What the editor offers for a line: to make the one change that clears it, to put what is missing in the hand, or to show the part at fault. */
    public static Optional<Fix> fix(Issue i, ShipLayout l) {
        return switch (i.code()) {
            case BENCH -> put(l, BENCH, "Put a bench here.");
            case OARS_SEAT -> put(l, BENCH, "Add a bench.");
            case NO_MOVER, LANDING -> put(l, WHEEL, "Add a pair of wheels.");
            case CARRY -> put(l, first(l, VehiclePartSpec::step).map(Placed::id).orElse(WHEEL), "Add another pair.");
            case FLOAT -> put(l, HULL, "Add a hull section.");
            case NO_OARS -> put(l, OARS, "Add oars.");
            case TAKE_OFF -> first(l, VehiclePartSpec::step).isPresent() ? go(i, "Put wheels on in place of the legs.") : engine(i, l);
            case ENGINE, SLOW, LARGE_BODY -> engine(i, l);
            case LIFT -> put(l, first(l, p -> p.bag() > 0).isPresent() ? BAG : WING, "Add more lift.").or(() -> go(i, "Take weight off."));
            case BURNER -> put(l, BURNER, "Add a burner.");
            case PROPELLER -> put(l, PROPELLER, "Add a propeller.");
            case TAIL -> put(l, TAIL, "Add a tail fin.");
            case MIXED -> fewer(l, p -> p.group() == Group.WHEELS, p -> p.floats() > 0);
            case WHEELS_AND_LEGS -> fewer(l, VehiclePartSpec::step, p -> p.group() == Group.WHEELS && !p.step());
            case RAIL_WHEELS -> first(l, p -> p.group() == Group.WHEELS && !p.rail()).isPresent() ? fewer(l, VehiclePartSpec::rail, p -> p.group() == Group.WHEELS && !p.rail()) : go(i, "Take it off.");
            case SHIP_PART, UNKNOWN, TOO_MANY, LIMIT, WRONG_KIND -> i.where() == null ? Optional.empty() : Optional.of(new Fix(How.FIX, null, i.where(), l.remove(i.where()), "Takes the " + name(i.where()) + " off."));
            case ON_BED -> l.at(i.where().x(), i.where().y() - 1, i.where().z()).filter(p -> p.size().cells() == 1 && VehicleParts.spec(p).map(s -> s.group() == Group.BODY && s.floats() == 0).orElse(false) && put(l, BED, "").isPresent())
                    .flatMap(p -> l.swap(p, BED)).map(next -> new Fix(How.FIX, null, i.where(), next, "Puts a cart bed under it.")).or(() -> go(i, "Move it on to a cart bed."));
            case OFF_GROUND -> go(i, "Move it down, level with the lowest part.");
            case FACING -> go(i, "Turn it to face ahead.");
            case OUTSIDE, LOOSE -> go(i, "Move it closer in, or take it off.");
            case OVERLAP -> go(i, "Move it, or take one of them off.");
            case BLOCKED -> go(i, "Clear the space ahead of it.");
            case WINGS_AND_BAGS, ONE_SIEGE_JOB, TOWER, ONE_PURPOSE, ONE_WORK, HORN -> go(i, "Take one of them off.");
            case PLATE -> go(i, "Add another beside it, or one on the other side.");
            case LOCKED, CRATES, RAILS, NO_PURPOSE, CRAMPED, CRAMPED_CREW -> Optional.empty();
        };
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    /** A part for the hand, unless there may be no more of it. */
    private static Optional<Fix> put(ShipLayout l, String id, String says) {
        return VehicleParts.get(id).filter(p -> p.look().limit() == 0 || VehicleParts.count(l, VehicleParts.kin(id)) < p.look().limit()).map(p -> new Fix(How.ADD, id, null, null, says));
    }

    private static Optional<Fix> engine(Issue i, ShipLayout l) {
        return ENGINES.stream().map(id -> put(l, id, "Add an engine.")).flatMap(Optional::stream).findFirst().or(() -> go(i, "Take weight off."));
    }

    private static Optional<Fix> go(Issue i, String says) {
        return i.where() == null ? Optional.empty() : Optional.of(new Fix(How.GO, null, i.where(), null, says));
    }

    /** Takes off whichever of two sorts there are fewer of. */
    private static Optional<Fix> fewer(ShipLayout l, Predicate<VehiclePartSpec> a, Predicate<VehiclePartSpec> b) {
        List<Placed> as = all(l, a), bs = all(l, b), off = as.size() <= bs.size() ? as : bs;
        List<Placed> left = new ArrayList<>(l.modules());
        left.removeAll(off);
        return Optional.of(new Fix(How.FIX, null, off.get(0), l.withModules(left), "Takes the " + name(off.get(0)) + (off.size() > 1 ? " parts off." : " off.")));
    }

    /** What a limit calls a part: the sort it counts, in words. */
    private static String kin(Placed p, ModuleVariant v) {
        String k = VehicleParts.spec(p).map(VehiclePartSpec::kin).orElse("");
        return switch (k) {
            case "" -> lower(v);
            case "driven_boat" -> "paddle wheel or screw";
            case "voice" -> "horn, drum, harp or stage";
            case "oars" -> "pair of oars";
            default -> k.replace('_', ' ');
        };
    }

    private static Optional<Placed> first(ShipLayout l, Predicate<VehiclePartSpec> is) {
        return l.modules().stream().filter(p -> VehicleParts.spec(p).filter(is).isPresent()).findFirst();
    }

    private static List<Placed> all(ShipLayout l, Predicate<VehiclePartSpec> is) {
        return l.modules().stream().filter(p -> VehicleParts.spec(p).filter(is).isPresent()).toList();
    }

    private static void add(List<Issue> out, Code c, String text, Placed where) {
        if (out.stream().noneMatch(i -> i.code() == c)) out.add(new Issue(c, text, where));
    }

    private static String name(Placed p) {
        return p.variant().map(VehicleCheck::lower).orElse("part");
    }

    private static String lower(ModuleVariant v) {
        return v.name().toLowerCase(Locale.ROOT);
    }

    /** A speed as the editor writes it: whole, or to one place. */
    public static String speed(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.rint(r) ? Integer.toString((int) r) : Double.toString(r);
    }
}
