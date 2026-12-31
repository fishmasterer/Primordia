package dev.primordia.core;

import dev.primordia.core.voyage.ship.ChartShots;
import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.core.voyage.ship.Racks;
import dev.primordia.core.voyage.ship.FindShelf;
import dev.primordia.core.voyage.ship.Trophies;
import dev.primordia.core.voyage.ship.FlightRules;
import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.core.voyage.ship.ShipGoals;
import dev.primordia.core.voyage.ship.DeckRules;
import com.google.gson.JsonParser;
import dev.primordia.core.civ.vehicle.PadCamera;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRamp;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.ship.Moves;
import dev.primordia.core.voyage.ship.RoomNoise;
import dev.primordia.core.voyage.ship.RoomTrim;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.CrewPaths;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.FlightCheck.Aboard;
import dev.primordia.core.voyage.ship.FlightCheck.Code;
import dev.primordia.core.voyage.ship.FlightCheck.Issue;
import dev.primordia.core.voyage.ship.HangarBay;
import dev.primordia.core.voyage.ship.HangarRules;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.ship.Lines;
import dev.primordia.core.voyage.ship.Maker;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.LandShape;
import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.ShipBody;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipFixes.How;
import dev.primordia.core.voyage.ship.ShipJob;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.ShipPalettes;
import dev.primordia.core.voyage.ship.WalkRules;
import dev.primordia.core.voyage.ship.ShipReasons;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.core.voyage.ship.Zone;
import dev.primordia.core.voyage.ship.SteerRules;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.core.voyage.ship.Yards;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the Shipyard: modules, layouts, numbers, the flight check, costs and old ships. Run with {@code ./gradlew shipyardTests}. */
public final class ShipyardTests {
    private static int passed, failed;
    private static final Set<String> ALL = Set.of(ShipRules.OUTPOST_FIND, "ring2", "ring3", "ring4", "ring5", VoidRules.CORSAIR_FIND, "rank3", "rank4", "rank6", "rank7");

    /** No argument runs every check. The build runs them as three tasks side by side, each naming its part: docks, joins or rest. */
    public static void main(String[] args) throws Exception {
        String part = args.length == 0 ? "all" : args[0];
        if (!Set.of("all", "docks", "joins", "rest").contains(part)) throw new IllegalArgumentException("No part of the Shipyard tests is called " + part);
        boolean all = part.equals("all");
        if (all || part.equals("rest")) {
            moduleFiles();
            crewStations();
            ledger();
            litTables();
            starters();
            oldDesigns();
            shareCodes();
            paint();
            walkMode();
            flightCheckErrors();
            flightCheckWarnings();
            classes();
            power();
            numbersMove();
            costs();
            copied();
            models();
            lines();
            makes();
            guns();
            balance();
            ranksOpenStronger();
            walking();
            moving();
            ramps();
            shown();
            records();
            rooms();
            furniture();
            shipmates();
            doorStates();
            doorways();
            livingRooms();
            insides();
            fits();
            ride();
            land();
            landShape();
            reasons();
            fixes();
            groups();
            onAController();
            inTheHangar();
            collars();
            bigModules();
            makersRooms();
            equipment();
            powerIsShort();
            bigShips();
        }
        if (all || part.equals("docks")) {
            dryDock();
            makers();
            snapping();
        }
        if (all || part.equals("joins")) {
            joins();
            counterparts();
        }
        System.out.println("Shipyard tests (" + part + "): " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void moduleFiles() throws Exception {
        Path dir = Path.of("src/main/resources/data/primordia/ship_modules");
        Set<String> files = new HashSet<>();
        try (var s = Files.list(dir)) {
            s.forEach(p -> files.add(p.getFileName().toString().replace(".json", "")));
        }
        check("every module file is listed, and no other", files.equals(new HashSet<>(Modules.BUNDLED)));
        for (ModuleKind k : ModuleKind.values()) {
            boolean any = Modules.all().values().stream().anyMatch(v -> v.kind() == k);
            check("there is a " + k.id(), any);
            if (k.needed) check("a " + k.id() + " comes with the pad", Modules.all().values().stream().anyMatch(v -> v.kind() == k && v.unlock().isEmpty()));
        }
        for (var e : Modules.all().entrySet()) {
            ModuleVariant v = e.getValue();
            // A ramp lies out of its door, where nothing can hit it.
            // A leg stands up to two cells under its pod, as far as one at a ship's side has to reach.
            boolean inCell = v.boxes().stream().filter(b -> b.moves() != ShipMesh.Moves.RAMP).allMatch(b -> Math.min(b.x0(), b.z0()) >= -1.5 && b.y0() >= (b.moves() == ShipMesh.Moves.GEAR ? -32 : -1.5)
                    && b.x1() <= 16 * v.size().wide() + 1.5 && b.y1() <= 16 * v.size().high() + 1.5 && b.z1() <= 16 * v.size().length() + 1.5);
            check(e.getKey() + " says what it does and keeps to its cell but for trimmings", !v.name().isBlank() && !v.description().isBlank() && inCell);
            check(e.getKey() + "'s open face isn't one that joins", v.open() == null || !v.joins().contains(v.open()));
        }
        for (ShipPart p : ShipPart.values())
            if (p.slot != ShipPart.Slot.BELT || p == ShipPart.WARD_SHIELD) {
                ModuleVariant v = Modules.get(p.id).orElseThrow();
                check(p.id + " is a module with the same unlock", v.unlock().equals(p.unlock));
                if (p.slot == ShipPart.Slot.DRIVE) check(p.id + " keeps its level", v.gives().ring() == p.ring);
            }
        String good = Files.readString(dir.resolve("hold.json"));
        check("a good file is read", reads(good));
        check("an unknown kind is refused", !reads(good.replace("\"hold\"", "\"sail\"")));
        check("a misspelt number is refused", !reads(good.replace("\"cargo\"", "\"crago\"")));
        check("an unknown side is refused", !reads(good.replace("\"back\"", "\"behind\"")));
        check("an unknown material is refused", !reads(good.replace("\"trim\"", "\"jam\"")));
        check("a missing field is refused, not thrown past", !reads("{\"kind\": \"hold\", \"mass\": 3}") && !reads("[]") && !reads(good.replace("\"mass\"", "\"m\"")));
    }

    private static boolean reads(String json) {
        try {
            ModuleVariant.read(JsonParser.parseString(json));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static void starters() {
        for (Hull h : Hull.values()) {
            ShipLayout l = ShipLayout.starter(h);
            ShipStats s = ShipStats.of(l);
            check("the " + h.title + "'s numbers are what they were: " + s, s.speed() == h.speed && s.seats() == h.seats && s.cargo() == h.cargo
                    && s.hull() == h.hull && s.tank() == h.tank && s.ring() == 1);
            check("the " + h.title + " turns as it did", s.turn() == 80);
            check("the " + h.title + "'s belt is as long as it was", s.belt() == 4 + 2 * h.ordinal());
            check("the " + h.title + " passes its flight check", FlightCheck.error(FlightCheck.of(l, ALL)).isEmpty());
            check("with only the missing shield to mention", FlightCheck.of(l, ALL).stream().allMatch(i -> i.code() == Code.SHIELD));
            check("the " + h.title + " costs what its hull says: " + ShipCost.of(l), ShipCost.of(l).equals(h.cost));
            check("the " + h.title + " is the same on both sides, but for its door and cells", sides(l) >= 0.8);
            check("the " + h.title + " is named for its hull", l.name().equals(h.title));
        }
        check("the Dart needs nothing found", FlightCheck.flies(ShipLayout.starter(Hull.DART), Set.of()));
        check("the Hauler comes with your first outpost", !FlightCheck.flies(ShipLayout.starter(Hull.HAULER), Set.of())
                && FlightCheck.flies(ShipLayout.starter(Hull.HAULER), Set.of(ShipRules.OUTPOST_FIND)));
        check("the Ark comes with the second ring", !FlightCheck.flies(ShipLayout.starter(Hull.ARK), Set.of(ShipRules.OUTPOST_FIND))
                && FlightCheck.flies(ShipLayout.starter(Hull.ARK), Set.of("ring2")));
    }

    private static double sides(ShipLayout l) {
        long same = l.modules().stream().filter(p -> l.at(4 - p.x(), p.y(), p.z())
                .flatMap(Placed::variant).map(v -> v.kind() == p.variant().orElseThrow().kind()).orElse(false)).count();
        return same / (double) l.modules().size();
    }

    // ---- old ships --------------------------------------------------------------------------------------------

    /** Every ship the old editor could build, but for what sits on the belt: hull, drive, tank, bay and any two fittings. */
    private static List<ShipDesign> everyOldDesign() {
        List<ShipDesign> out = new ArrayList<>();
        List<List<ShipPart>> fittings = new ArrayList<>(List.of(List.of()));
        List<ShipPart> tools = ShipPart.of(ShipPart.Slot.TOOL);
        for (ShipPart a : tools) {
            fittings.add(List.of(a));
            for (ShipPart b : tools) if (a != b) fittings.add(List.of(a, b));
        }
        for (Hull h : Hull.values()) for (ShipPart drive : ShipPart.of(ShipPart.Slot.DRIVE)) for (ShipPart tank : ShipPart.of(ShipPart.Slot.TANK))
            for (ShipPart bay : ShipPart.of(ShipPart.Slot.BAY)) for (List<ShipPart> f : fittings) {
                ShipDesign d = new ShipDesign("Old one", h, drive, tank, bay, f);
                out.add(d);
                out.add(d.with(ShipPart.PULSE_CANNON).with(ShipPart.WARD_SHIELD).withPaint(0x102030, ShipDesign.STOCK));
            }
        return out;
    }

    static void oldDesigns() {
        int numbers = 0, flying = 0, twice = 0, kept = 0, codes = 0, worth = 0, n = 0;
        String first = "";
        for (ShipDesign d : everyOldDesign()) {
            n++;
            ShipLayout l = ShipLayout.from(d);
            ShipStats s = ShipStats.of(l);
            // The numbers as they were worked out before modules: the hull's, and each part's on top.
            int speed = d.hull().speed, seats = d.hull().seats, cargo = d.hull().cargo, hull = d.hull().hull, tank = d.hull().tank;
            for (ShipPart p : d.parts()) {
                speed += p.speed;
                seats += p.seats;
                cargo += p.cargo;
                hull += p.hull;
                tank += p.tank;
            }
            boolean same = s.speed() == Math.max(6, speed) && s.seats() == Math.max(1, seats) && s.cargo() == Math.max(0, Math.min(54, cargo))
                    && s.hull() == Math.max(10, hull) && s.tank() == Math.max(1, tank) && s.ring() == d.drive().ring;
            if (same) numbers++;
            else if (first.isEmpty()) first = d.encode() + " -> " + s + ", was speed " + speed + " seats " + seats + " cargo " + cargo + " hull " + hull + " tank " + tank;
            // It could be built before when its tank reached its drive's level; nothing else could be wrong with these.
            // It has no docking collar, which came later: it flies as it is, and a refit asks for one.
            List<Issue> errors = FlightCheck.of(l, ALL).stream().filter(Issue::error).toList();
            if (errors.get(0).kind() == ModuleKind.COLLAR && errors.stream().skip(1).findAny().isEmpty() == (tank >= d.drive().ring)) flying++;
            else if (first.isEmpty()) first = d.encode() + " -> " + FlightCheck.of(l, ALL);
            if (l.equals(ShipLayout.from(d)) && l.encode().equals(ShipLayout.from(d).encode())) twice++;
            if (l.belt().equals(d.belt()) && l.name().equals(d.name()) && l.hullPaint() == d.hullPaint() && l.trimPaint() == d.trimPaint()
                    && d.parts().stream().allMatch(l::has)) kept++;
            if (ShipLayout.decode(d.encode()).orElseThrow().equals(l) && ShipLayout.decode(l.encode()).orElseThrow().equals(l)) codes++;
            // No more comes back from a converted ship's extra parts than they cost.
            Map<String, Integer> extra = ShipCost.refit(ShipLayout.from(ShipDesign.starter(d.hull())), l).pay();
            if (d.parts().stream().allMatch(p -> p.cost.entrySet().stream().allMatch(e -> extra.getOrDefault(e.getKey(), 0) <= sum(d, e.getKey())))) worth++;
        }
        check("every old ship keeps its numbers: " + numbers + " of " + n + " " + first, numbers == n);
        check("every old ship that flew only wants a collar, and no other: " + flying + " of " + n + " " + first, flying == n);
        check("each converts the same way twice", twice == n);
        check("each keeps its parts, belt, name and paint", kept == n);
        check("old codes become the same layout, and its new code reads back", codes == n);
        check("a converted ship's parts are worth no more than they cost", worth == n);
    }

    private static int sum(ShipDesign d, String item) {
        return d.parts().stream().mapToInt(p -> p.cost.getOrDefault(item, 0)).sum();
    }

    // ---- share codes ------------------------------------------------------------------------------------------

    static void shareCodes() {
        ShipLayout l = ShipLayout.starter(Hull.ARK).withName("Long walk").withPaint(0xB02A22, 0x00FF7F).withBelt(0, ShipPart.LIFT_BEAM)
                .place(new Placed("nose", 0, 2, 6, 3, true));
        check("a code round-trips", ShipLayout.decode(l.encode()).orElseThrow().equals(l) && l.encode().startsWith("m1|Long walk|b02a22,00ff7f|lift_beam|"));
        check("an empty ship round-trips", ShipLayout.decode(ShipLayout.empty("Bare").encode()).orElseThrow().equals(ShipLayout.empty("Bare")));
        List<Placed> mixed = new ArrayList<>(l.modules());
        Collections.shuffle(mixed, new Random(4));
        ShipLayout again = new ShipLayout(l.name(), mixed, l.belt(), l.hullPaint(), l.trimPaint());
        check("the order things were placed in doesn't matter", again.equals(l) && again.encode().equals(l.encode()));
        ShipLayout full = ShipLayout.empty("x".repeat(ShipDesign.MAX_NAME));
        int i = 0;
        for (int x = -1; x <= 5; x++) for (int y = 0; y < 5; y++) for (int z = -1; z <= 7; z++)
            full = full.place(new Placed(Modules.BUNDLED.get(i++ % Modules.BUNDLED.size()), x, y, z, 3, true));
        for (ShipPart p : ShipPart.of(ShipPart.Slot.BELT)) if (p != ShipPart.WARD_SHIELD && full.belt().size() < ShipStats.MAX_BELT) full = full.withBelt(99, p);
        check("a full build space fits a code: " + full.encode().length(), full.encode().length() <= ShipLayout.MAX_CODE && ShipLayout.decode(full.encode()).orElseThrow().equals(full));
        String code = l.encode();
        check("a module nobody knows is kept", ShipLayout.decode("m1|x|-,-||mod:odd=212").orElseThrow().modules().equals(List.of(new Placed("mod:odd", 2, 1, 2))));
        for (String bad : new String[]{"", "hello", "m1|x|-,-||", "m1|x|-,-", "m1|x|zz,-||cockpit=212", "m1|x|-,-|plating|cockpit=212", "m1|x|-,-||cockpit=21",
                "m1|x|-,-||cockpit=212,212", "m1|x|-,-||cockpit=212;tank=212", "m1|x|-,-||cockpit=2129", "m1|x|-,-||=212", "v2|Cart|cart|wheels@under|0|0|1|",
                "m1|" + "x".repeat(ShipLayout.MAX_CODE) + "|-,-||", code + "|"})
            check("refused or empty: " + bad.substring(0, Math.min(30, bad.length())), ShipLayout.decode(bad).map(d -> d.modules().isEmpty() && bad.equals("m1|x|-,-||")).orElse(true));
        check("a name can't carry the separator", !ShipLayout.empty("a|b").name().contains("|"));
        ShipLayout ward = ShipLayout.starter(Hull.DART).with(ShipPart.WARD_SHIELD);
        check("the Ward shield is a module and on the belt", ward.count("ward_shield") == 1 && ward.belt().equals(List.of(ShipPart.WARD_SHIELD))
                && ward.remove(ward.of(ModuleKind.SHIELD).get(0)).belt().isEmpty());
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    static void paint() {
        ShipLayout dart = ShipLayout.starter(Hull.DART).withPaint(0x203040, 0xD8A23A);
        check("a ship painted the old way still writes m1", dart.encode().startsWith("m1|") && !dart.paintedMore());
        Placed cockpit = dart.of(ModuleKind.COCKPIT).get(0), engine = dart.of(ModuleKind.ENGINE).get(0);
        ShipLayout glow = dart.withPaint(dart.hullPaint(), dart.trimPaint(), 0x40C0FF);
        check("glow paint makes an m2 code that reads back", glow.encode().startsWith("m2|") && ShipLayout.decode(glow.encode()).orElseThrow().equals(glow));
        ShipLayout sections = dart.withCoats(List.of(new ShipLayout.Coat(cockpit.x(), cockpit.y(), cockpit.z(), 0xB02A22, -1, -1),
                new ShipLayout.Coat(engine.x(), engine.y(), engine.z(), -1, 0x111111, 0xFF8800)));
        check("two sections painted their own way", sections.coats().size() == 2);
        ShipLayout back = ShipLayout.decode(sections.encode()).orElseThrow();
        check("sections round-trip in a code: " + sections.encode().substring(sections.encode().lastIndexOf('|')), back.equals(sections) && back.encode().equals(sections.encode()));
        ShipLayout.Colours c = sections.colours(cockpit), e = sections.colours(engine), rest = sections.colours(dart.of(ModuleKind.REACTOR).get(0));
        check("a section's own colour wins, the rest follow the ship", c.plates() == 0xB02A22 && c.trim() == 0xD8A23A && c.glow() == ShipLayout.STOCK
                && e.plates() == 0x203040 && e.trim() == 0x111111 && e.glow() == 0xFF8800 && rest.plates() == 0x203040 && rest.trim() == 0xD8A23A);
        check("painting a section is free", ShipCost.refit(dart, sections).pay().isEmpty() && ShipCost.refit(dart, sections).back().isEmpty());
        check("and needs no flight check of its own", FlightCheck.flies(sections, ALL) == FlightCheck.flies(dart, ALL));
        check("a section's paint never changes the model", ShipMesh.model(sections) == ShipMesh.model(dart));
        check("a coat that changes nothing takes a section's paint off", sections.withCoats(List.of(new ShipLayout.Coat(cockpit.x(), cockpit.y(), cockpit.z(), -1, -1, -1))).coats().size() == 1);
        check("a coat on an empty cell is dropped", dart.withCoats(List.of(new ShipLayout.Coat(0, 2, 0, 0x123456, -1, -1))).coats().isEmpty());
        check("taking a module off takes its section's paint", sections.remove(cockpit).coats().size() == 1);
        check("without coats is the plain ship", sections.withoutCoats().equals(dart));
        // A group moved keeps its paint.
        Set<Placed> eng = new HashSet<>(dart.of(ModuleKind.ENGINE));
        ShipLayout moved = null;
        for (int[] by : Snap.moves(sections, eng)) {
            moved = Snap.moved(sections, eng, by[0], by[1], by[2]).orElse(null);
            if (moved != null && (by[0] | by[1] | by[2]) != 0) {
                Placed to = engine.to(engine.x() + by[0], engine.y() + by[1], engine.z() + by[2], engine.turn(), engine.flip());
                check("a section moved as a group keeps its paint", moved.coat(to.x(), to.y(), to.z()).map(k -> k.trim() == 0x111111).orElse(false));
                break;
            }
        }
        // Old codes still read.
        check("an m1 code reads with no glow or sections", ShipLayout.decode("m1|x|-,-||cockpit=212").orElseThrow().coats().isEmpty());
        for (String bad : new String[]{"m2|x|-,-||cockpit=212|", "m2|x|-,-,-||cockpit=212", "m2|x|-,-,-||cockpit=212|zz,-,-=212",
                "m2|x|-,-,-||cockpit=212|-,-=212", "m2|x|-,-,-||cockpit=212|-,-,-=2122", "m2|x|-,-,-||cockpit=212|a00000,-,-=212;b00000,-,-=212"})
            check("refused: " + bad, ShipLayout.decode(bad).isEmpty());
        // A ship full of modules, every cell its own colour: never a code too long to read.
        ShipLayout full = ShipLayout.empty("x".repeat(ShipDesign.MAX_NAME));
        int i = 0;
        for (int x = -1; x <= 5; x++) for (int y = 0; y < 5; y++) for (int z = -1; z <= 7; z++)
            full = full.place(new Placed(Modules.BUNDLED.get(i++ % Modules.BUNDLED.size()), x, y, z, 3, true));
        i = 0;
        for (Placed p : full.modules()) full = full.withCoats(List.of(new ShipLayout.Coat(p.x(), p.y(), p.z(), 0x100000 + i++, 0x200000 + i, 0x300000 + i)));
        check("a full ship's sections stop at what a code holds: " + full.coats().size() + " sections, " + full.encode().length(),
                full.encode().length() <= ShipLayout.MAX_CODE && full.coats().size() <= ShipLayout.MAX_COATS && ShipLayout.decode(full.encode()).orElseThrow().equals(full));
        // Palettes.
        ShipPalettes.Palette pal = new ShipPalettes.Palette(0x203040, -1, 0x40C0FF);
        check("a palette round-trips", ShipPalettes.Palette.decode(pal.encode()).orElseThrow().equals(pal));
        check("a palette paints a ship's three colours and keeps its sections", pal.on(sections).hullPaint() == 0x203040 && pal.on(sections).trimPaint() == ShipLayout.STOCK
                && pal.on(sections).glowPaint() == 0x40C0FF && pal.on(sections).coats().equals(sections.coats()));
        var slots = ShipPalettes.read(List.of(ShipPalettes.line(3, pal), "step:x", "pal:9=-,-,-", "pal:2=bad"));
        check("eight slots, only good ones filled", slots.size() == ShipPalettes.SLOTS && slots.get(3).equals(java.util.Optional.of(pal))
                && slots.stream().filter(java.util.Optional::isPresent).count() == 1);
        check("keep reads a slot and a palette, or a slot to empty", ShipPalettes.keep("3=" + pal.encode()).orElseThrow().palette().equals(java.util.Optional.of(pal))
                && ShipPalettes.keep("5=").orElseThrow().palette().isEmpty() && ShipPalettes.keep("8=-,-,-").isEmpty() && ShipPalettes.keep("x").isEmpty());
    }

    // ---- Walk mode --------------------------------------------------------------------------------------------

    static void walkMode() {
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        Placed cockpit = dart.of(ModuleKind.COCKPIT).get(0);
        // Looking along z at the cockpit from far behind it, in its row: the first module in that row is hit by its back.
        double[] from = {cockpit.x() + 0.5, cockpit.y() + 0.5, -4.5}, ahead = {0, 0, 1};
        Placed first = dart.modules().stream().filter(p -> p.x() == cockpit.x() && p.y() == cockpit.y()).min(java.util.Comparator.comparingInt(Placed::z)).orElseThrow();
        var hit = WalkRules.look(dart, from, ahead, 20).orElseThrow();
        check("a look finds the first module in its way, by the face it meets", hit.x() == first.x() && hit.z() == first.z() && hit.face() == Side.BACK
                && hit.beyond()[2] == first.z() - 1);
        check("too short a look finds nothing", WalkRules.look(dart, from, ahead, 2).isEmpty());
        check("a look away finds nothing", WalkRules.look(dart, from, new double[]{0, 0, -1}, 20).isEmpty());
        check("from above, down onto the top", WalkRules.look(dart, new double[]{cockpit.x() + 0.5, 6.5, cockpit.z() + 0.5}, new double[]{0, -1, 0}, 20)
                .map(h -> h.face() == Side.UP && h.y() == dart.modules().stream().filter(p -> p.x() == cockpit.x() && p.z() == cockpit.z()).mapToInt(Placed::y).max().orElse(-9)).orElse(false));
        check("a slanted look walks the cells", WalkRules.look(dart, new double[]{-3.5, 1.3, -3.5}, new double[]{1, 0.02, 1.1}, 30).isPresent());

        Placed spot = Snap.points(dart, "plate", 0, false).get(0);
        var placed = WalkRules.place(dart, "plate", spot.x(), spot.y(), spot.z(), 0, false, false, ALL, dart).orElseThrow();
        check("a plate where it joins", placed.count("plate") == dart.count("plate") + 1);
        check("not on a module", WalkRules.place(dart, "plate", cockpit.x(), cockpit.y(), cockpit.z(), 0, false, false, ALL, dart).isEmpty());
        check("not floating where it joins nothing", WalkRules.place(dart, "plate", 0, 2, 0, 0, false, false, ALL, dart).isEmpty() || Snap.joins(dart, new Placed("plate", 0, 2, 0)));
        check("not a second of something a ship has one of", WalkRules.place(dart, "reactor", spot.x(), spot.y(), spot.z(), 0, false, false, ALL, dart).isEmpty());
        String locked = Modules.ids().stream().filter(id -> !Modules.get(id).orElseThrow().unlock().isEmpty() && !Modules.get(id).orElseThrow().kind().single).findFirst().orElseThrow();
        check("not what isn't found yet: " + locked, !WalkRules.mayUse(locked, Set.of(), dart) && WalkRules.place(dart, locked, spot.x(), spot.y(), spot.z(), 0, false, false, Set.of(), dart).isEmpty());
        check("what the ship has already is never locked", WalkRules.mayUse(cockpit.id(), Set.of(), dart));
        Placed side = Snap.points(dart, "plate", 0, false).stream().filter(p -> p.x() != ShipLayout.MIDDLE && Snap.placed(dart, p, true).size() == 2).findFirst().orElseThrow();
        var both = WalkRules.place(dart, "plate", side.x(), side.y(), side.z(), 0, false, true, ALL, dart).orElseThrow();
        check("with the mirror on, both sides", both.count("plate") == dart.count("plate") + 2);
        check("and taking one off with the mirror takes both", WalkRules.take(both, side.x(), side.y(), side.z(), true).orElseThrow().equals(dart));
        check("without it, one", WalkRules.take(both, side.x(), side.y(), side.z(), false).orElseThrow().count("plate") == dart.count("plate") + 1);
        check("nothing to take in an empty cell", WalkRules.take(dart, 0, 2, 0, false).isEmpty() || dart.at(0, 2, 0).isPresent());

        var c = WalkRules.changes(dart, placed.remove(cockpit));
        check("what a plan adds and takes off", c.added().size() == 1 && c.removed().equals(List.of(cockpit)) && c.count() == 2);
        check("the numbers that move", WalkRules.moved(dart, placed).containsKey("mass") && WalkRules.moved(dart, dart).isEmpty());
        List<String> bar = WalkRules.hotbar(ALL, dart);
        check("nine slots, the ship's kinds first", bar.size() == WalkRules.SLOTS && bar.stream().filter(id -> !id.isEmpty()).allMatch(id -> WalkRules.mayUse(id, ALL, dart))
                && Modules.get(bar.get(0)).map(v -> v.kind() == ModuleKind.STRUCTURE).orElse(false));
        String engine = WalkRules.ofKind(ModuleKind.ENGINE, ALL, dart).get(0), second = WalkRules.next(engine, ALL, dart);
        check("the next of a kind goes round", Modules.get(second).orElseThrow().kind() == ModuleKind.ENGINE
                && (WalkRules.ofKind(ModuleKind.ENGINE, ALL, dart).size() == 1 || !second.equals(engine)));
        check("in range near the pad, out of it far off or deep below", WalkRules.inRange(10, 5, 10) && !WalkRules.inRange(25, 0, 0) && !WalkRules.inRange(0, -10, 0));
    }

    // ---- the flight check -------------------------------------------------------------------------------------

    private static final ShipLayout DART = ShipLayout.starter(Hull.DART);

    private static Set<Code> codes(List<Issue> issues) {
        Set<Code> out = new HashSet<>();
        issues.forEach(i -> out.add(i.code()));
        return out;
    }

    private static boolean says(ShipLayout l, Set<String> found, Code code) {
        List<Issue> issues = FlightCheck.of(l, found);
        return codes(issues).contains(code) && code.error != FlightCheck.flies(l, found) && issues.stream().noneMatch(i -> i.text().isBlank());
    }

    private static ShipLayout without(ShipLayout l, ModuleKind k) {
        for (Placed p : l.of(k)) l = l.remove(p);
        return l;
    }

    static void flightCheckErrors() {
        for (ModuleKind k : ModuleKind.values()) if (k.needed) {
            List<Issue> issues = FlightCheck.of(without(DART, k), ALL);
            check("no " + k.id() + " is an error that names it", issues.stream().anyMatch(i -> i.code() == Code.MISSING && i.kind() == k && i.where() == null));
        }
        check("a second cockpit is one too many", says(DART.place(new Placed("cockpit", 2, 2, 4)), ALL, Code.TOO_MANY));
        ShipLayout plated = DART.with(ShipPart.PLATING);
        check("a second plating is too", says(plated.place(new Placed("plating", 1, 2, 2)), ALL, Code.TOO_MANY) && FlightCheck.flies(plated, Set.of()));
        ShipLayout far = DART.place(new Placed("plate", 0, 2, 6));
        check("a module that touches nothing isn't joined", says(far, ALL, Code.LOOSE)
                && FlightCheck.of(far, ALL).stream().anyMatch(i -> i.code() == Code.LOOSE && i.where().id().equals("plate") && i.text().startsWith("1 module")));
        check("one that touches with a face that doesn't join isn't either", says(DART.place(new Placed("wing", 4, 1, 1, 2, false)), ALL, Code.LOOSE));
        check("a module outside the build space is an error", says(new ShipLayout("x", List.of(new Placed("cockpit", 2, 5, 4)), List.of(), -1, -1), ALL, Code.OUTSIDE));
        ShipLayout heavy = DART.place(new Placed("deep_hold", 2, 2, 4)).place(new Placed("deep_hold", 1, 2, 2)).place(new Placed("deep_hold", 3, 2, 2)).place(new Placed("long_tank", 1, 2, 1));
        check("too much mass for the gear is an error at the gear", ShipStats.of(heavy).mass() > 320 && says(heavy, ALL, Code.GEAR)
                && FlightCheck.of(heavy, ALL).stream().anyMatch(i -> i.code() == Code.GEAR && i.where().id().equals("landing_gear")));
        check("cells too small for the drive's longest hop are an error", says(DART.with(ShipPart.DEEP_DRIVE).with(ShipPart.LIGHT_TANK), ALL, Code.ENERGY)
                && FlightCheck.flies(DART.with(ShipPart.DEEP_DRIVE), ALL));
        ShipLayout deep = DART.with(ShipPart.FAR_DRIVE);
        check("a drive not found yet is locked", says(deep, Set.of(), Code.LOCKED) && FlightCheck.flies(deep, Set.of("ring2")));
        check("but not when it is aboard already", FlightCheck.error(FlightCheck.of(deep.withName("Again"), Set.of(), deep, Aboard.NOTHING)).isEmpty());
        ShipLayout gale = DART.place(new Placed("twin_reactor", DART.of(ModuleKind.REACTOR).get(0).x(), DART.of(ModuleKind.REACTOR).get(0).y(), DART.of(ModuleKind.REACTOR).get(0).z()))
                .place(new Placed("gale_engine", 1, 1, 1));
        check("a second locked one still is", FlightCheck.error(FlightCheck.of(gale.place(new Placed("gale_engine", 3, 1, 1)), Set.of(), gale, Aboard.NOTHING))
                .map(i -> i.code() == Code.LOCKED).orElse(false));
        check("a tool not opened yet is locked", says(DART.with(ShipPart.BEAM), Set.of(), Code.LOCKED) && FlightCheck.flies(DART.with(ShipPart.BEAM), Set.of("rank3")));
        check("a module nobody knows is an error", says(DART.place(new Placed("mod:odd", 2, 2, 4)), ALL, Code.UNKNOWN));
        ShipLayout four = DART.with(ShipPart.PULSE_CANNON).with(ShipPart.BEAM).with(ShipPart.SEEKER).with(ShipPart.GROUND_BOMB), five = four.with(ShipPart.LIFT_BEAM);
        check("four tools fit a Dart, five don't", FlightCheck.flies(four, ALL) && says(five, ALL, Code.BELT));
        check("a hardpoint makes room for the fifth", FlightCheck.flies(five.place(new Placed("hardpoint", 1, 2, 2)).place(new Placed("plate", 1, 2, 1)), ALL)
                || FlightCheck.flies(five.place(Snap.best(five, "tool_mount").orElseThrow()), ALL));
        check("a belt holds one of each", says(DART.with(ShipPart.LIFT_BEAM).with(ShipPart.LIFT_BEAM), ALL, Code.BELT));
        List<Issue> many = FlightCheck.of(without(heavy, ModuleKind.DRIVE).place(new Placed("mod:odd", 0, 2, 6)), Set.of());
        boolean warned = false, sorted = true;
        for (Issue i : many) {
            sorted &= !(i.error() && warned);
            warned |= !i.error();
        }
        check("errors come before warnings", sorted && warned);
        check("an empty build space is only missing things", FlightCheck.of(ShipLayout.empty("x"), ALL).stream().filter(Issue::error).allMatch(i -> i.code() == Code.MISSING));
    }

    static void flightCheckWarnings() {
        ShipLayout hungry = DART.place(new Placed("twin_ember", 1, 1, 1)).place(new Placed("twin_ember", 3, 1, 1)).place(new Placed("twin_ember", 2, 2, 1)).with(ShipPart.DEEP_DRIVE).with(ShipPart.WARD_SHIELD);
        check("more wanted than the reactor makes is a warning", says(hungry, ALL, Code.POWER));
        ShipLayout blocked = DART.place(new Placed("truss", 2, 1, 0)).place(new Placed("truss", 1, 1, 0));
        check("something behind an engine blocks it", says(blocked, ALL, Code.BLOCKED)
                && FlightCheck.of(blocked, ALL).stream().anyMatch(i -> i.code() == Code.BLOCKED && i.where().id().equals("ember_engine")));
        check("something in front of a hardpoint blocks it", says(DART.place(new Placed("truss", 1, 1, 4)), ALL, Code.BLOCKED));
        check("so does something outside a bay door", says(DART.place(new Placed("truss", 4, 1, 3)).place(new Placed("truss", 3, 2, 3)).place(new Placed("truss", 4, 2, 3)), ALL, Code.BLOCKED));
        check("no shield is a warning, and a Ward shield ends it", says(DART, ALL, Code.SHIELD) && !codes(FlightCheck.of(DART.with(ShipPart.WARD_SHIELD), ALL)).contains(Code.SHIELD));
        check("too few seats for the crew is a warning", codes(FlightCheck.of(DART, ALL, DART, new Aboard(3, 0, 0))).contains(Code.SEATS)
                && !codes(FlightCheck.of(DART, ALL, DART, new Aboard(2, 0, 0))).contains(Code.SEATS));
        check("cargo that won't fit is a warning", codes(FlightCheck.of(DART, ALL, DART, new Aboard(0, 10, 0))).contains(Code.CARGO)
                && !codes(FlightCheck.of(DART, ALL, DART, new Aboard(0, 3, 6))).contains(Code.CARGO));
        ShipLayout pens = DART.place(Snap.best(DART, "pen").orElseThrow());
        check("a pen holds creatures, not items", new Aboard(0, 9, 9).fits(ShipStats.of(pens)) && !new Aboard(0, 10, 0).fits(ShipStats.of(pens))
                && ShipStats.of(pens).room() == 18);
    }

    // ---- classes ----------------------------------------------------------------------------------------------

    /** A crew's gunship: class B, eight seats with the engineer's. */
    static ShipLayout classB() {
        ShipLayout l = ShipLayout.empty("Gunship");
        for (Object[] m : new Object[][]{{"twin_reactor", 2, 1, 1}, {"far_drive", 2, 1, 0}, {"tank", 2, 1, 2}, {"truss", 2, 1, 3}, {"cabin", 2, 1, 4}, {"cabin", 2, 1, 5},
                {"cockpit", 2, 1, 6}, {"truss", 1, 1, 3}, {"hold", 3, 1, 3}, {"bay_door", 3, 1, 4}, {"cabin", 1, 1, 4}, {"engine_station", 2, 2, 4}, {"gale_engine", 1, 1, 1},
                {"gale_engine", 3, 1, 1}, {"gale_engine", 2, 2, 1}, {"truss", 1, 1, 2}, {"truss", 3, 1, 2}, {"hardpoint", 1, 1, 5}, {"hardpoint", 3, 1, 5}, {"wing", 4, 1, 3},
                {"ward_shield", 2, 2, 3}, {"tool_mount", 2, 0, 3}, {"heavy_gear", 2, 0, 5}, {"heavy_gear", 2, 0, 1}, {"fin", 2, 3, 1}})
            l = l.place(new Placed((String) m[0], (int) m[1], (int) m[2], (int) m[3]));
        return l.place(new Placed("wing", 4, 1, 3).mirrored()).place(new Placed("docking_collar", 0, 1, 4, 0, true));
    }

    /** An ark for a team: class C, over the whole of its build space. */
    static ShipLayout classC() {
        ShipLayout l = ShipLayout.empty("Haven");
        for (Object[] m : new Object[][]{{"great_reactor", 2, 1, 1}, {"far_drive", 2, 1, 0}, {"long_tank", 2, 2, 1}, {"nova_engine", 1, 1, 0}, {"nova_engine", 3, 1, 0},
                {"nova_engine", 1, 2, 0}, {"nova_engine", 3, 2, 0}, {"truss", 1, 1, 1}, {"truss", 3, 1, 1}, {"truss", 1, 2, 1}, {"truss", 3, 2, 1}, {"cabin", 2, 1, 2}, {"great_hold", 1, 1, 2},
                {"great_hold", 3, 1, 2}, {"cabin", 2, 1, 3}, {"cabin", 2, 1, 4}, {"cabin", 2, 1, 5}, {"cabin", 2, 1, 6}, {"bridge", 2, 1, 7}, {"bay_door", 3, 1, 4}, {"pen", 1, 1, 4},
                {"engine_station", 2, 2, 4}, {"ward_shield", 2, 3, 4}, {"hardpoint", 1, 1, 6}, {"hardpoint", 3, 1, 6}, {"tool_mount", 2, 0, 4}, {"truss", 4, 1, 2}, {"truss", 0, 1, 2},
                {"wing", 5, 1, 2}, {"heavy_gear", 2, 0, 6}, {"heavy_gear", 1, 0, 1}, {"heavy_gear", 3, 0, 1}, {"truss", 2, 2, 2}, {"fin", 2, 3, 2}, {"plating", 2, 2, 3}})
            l = l.place(new Placed((String) m[0], (int) m[1], (int) m[2], (int) m[3]));
        return l.place(new Placed("wing", 5, 1, 2).mirrored()).place(new Placed("docking_collar", 0, 1, 4, 0, true));
    }

    /**
     * A ship laid out cell for cell as one from another game, to see that its parts have counterparts that join the same way: fifty-odd
     * parts over five cells by five by eight, with a wing on either flank, a gun over and under each and a missile on its back. The guns
     * are pairs.
     */
    static final String COPIED = "m1|Greywake|-,-||kestrel_cockpit_1=216;stormjar_reactor_1=211;iron_stair=213;works_workshop=214;iron_store=223;lantern_bunk_room=221;iron_slab=113,114,115,313,314,315,212,203;"
            + "stilt_gear_3=103,104,303,304,202;long_tongue_bay_door=204;iron_skid=105,305;pearl_engine_13=1024,302;iron_retro=116,316;iron_wing_1=0144,414;dome_window=0134,413,1214,321;"
            + "slipstone_drive_5=224;iron_cowl=225;flask_cell_3=1224,322;iron_spine_1=125,325,124,324,1232,3232,232;iron_tail=220;iron_fins=231;handclasp_slim_collar=233;palisade_ward_shield_7=2101;"
            + "farlight_lance_3=0044,404;hammerfall_cannon_1=134,334;longwing_launcher_3=242";

    /** Five more, small and middling, each of another maker's parts and painted by the section. */
    static final List<String> MORE_COPIED = List.of(
            "m2|Homestead|-,-,-||curlew_cockpit_3=113;dome_bunk_room=111;pulseheart_reactor_1=110;dome_high_cowl=122;handclasp_collar=121;"
                    + "farstep_drive_1=120;drawbridge_bay_door=101;sandpiper_gear_1=212,211,0124,0114;pearl_engine_4=210,0104;gourd_cell_1=221;"
                    + "longwing_launcher_1=222;longthorn_repeater_1=0224;cinder_lance_1=213;pannier_hold_1=100;glance_ward_shield_1=0214|e8eaec,96302c,"
                    + "-=113;eceef0,4c535c,-=111,122,121,101,212,211,012,011,100,021;8a9098,4a5058,-=110,022;6a7078,3a3e46,-=120;cfd3d6,96302c,-=210,010;"
                    + "d8a42c,5a6068,-=221;b4b8bd,4a5058,-=222;b4b8bd,6a4038,-=213",
            "m2|Nightjar|-,-,-||kestrel_cockpit_1=113;iron_stair=112;iron_slab=111;pulseheart_reactor_5=110;iron_cowl=122;"
                    + "handclasp_slim_collar=121;slipstone_drive_1=120;long_tongue_bay_door=101;stilt_gear_2=202,201,0024,0014;marlin_engine_1=200,0004;"
                    + "glance_ward_shield_1=211;cinder_lance_1=123,104;longwing_launcher_1=0224;gourd_cell_1=0114|5a616c,9aa0a8,-=113,112,111,110,122,"
                    + "121,120,101;8c94a0,5a626e,-=202,201,002,001;c6cad0,4a5058,-=200,000;b8bec6,5a6068,-=211;a4a8ae,7a5a38,-=123,104;b0b4b8,4a5058,"
                    + "-=022;9aa2ac,4a5058,-=011",
            "m2|Wagtail|-,-,-||mantis_cockpit_1=114;lantern_bunk_room=112;iron_stair=103;pulseheart_reactor_3=111;slipstone_drive_1=110;"
                    + "lantern_retro=104;broad_step_bay_door=1012;pin_gear_1=203,202,201,0034,0024,0014;creel_hold_3=211,0114;marlin_engine_1=210,0104;"
                    + "palisade_ward_shield_1=021;barb_launcher_1=123;crossing_hatch=122;riptide_beam_1=212,0124;waterskin_cell_1=102|8e949c,4a5058,"
                    + "-=114,112,103,111,101,122;5a5f68,3a3e46,-=110,104;9aa0a8,3a6078,-=203,202,201,003,002,001;9cc4cc,4a5a60,-=211,011;c6cad0,4a5058,"
                    + "-=210,010;d0d4d8,5a6068,-=021,102;34373d,8a5a30,-=123;a03630,c8ccd0,-=212,012",
            "m2|Greatcoat|-,-,-||puffin_cockpit_1=214;parlour_nose_5=314,1144;parlour_nose_4=304,1044;parlour_retro=205;dome_bunk_room=212;"
                    + "parlour_cowl_2=313,1134,311;parlour_stair=111;parlour_store=211,204,301;parlour_engine_room=201;cat_paw_gear=303,103,101;velvet_bay_door=302;"
                    + "parlour_engine_brace_1=312;glance_ward_shield_1=412;crossing_hatch=221;dayfly_engine_4=310,300,1104,1004;slipstone_drive_1=210;"
                    + "pinlock_reactor_3=200;gourd_cell_4=112;longwing_launcher_1=224;undertow_beam_1=324,1244|eceff2,5a616a,-=214,314,114,304,104,205,"
                    + "212,313,113,204,203,202,303,103,302,200;b02a2c,7c2022,-=311,111,211,201,301,101,221;8a9098,4a5058,-=312,210;30b0a4,e4e6e6,-=412;"
                    + "dfe2e6,5a6068,-=310,300,110,100;b4b8bd,4a5058,-=112;c0c4c8,4a5058,-=224;4a4e56,b07a30,-=324,124",
            "m2|Moorhound|-,-,-||finch_cockpit_1=123;works_workshop=112;iron_stair=122;anvil_collar=1143;foreman_bay_door=102;"
                    + "pulseheart_reactor_5=120;slipstone_drive_1=111;barrow_hold_2=121;truss=110;pearl_engine_1=220,210,0204,0104;"
                    + "glance_ward_shield_1=221;creel_hold_3=211,0114;waterskin_cell_1=131;longwing_launcher_1=132;riptide_beam_1=222,0224;"
                    + "anvil_walker_gear=212,0124;cat_paw_gear=101|6b7179,b06a2a,-=123;62686f,8f7a48,-=112,122,102,120,121,110,101;8a9098,4a5058,-=114;"
                    + "6a7078,4a5058,-=111;b0a285,5a5648,-=220,210,020,010;b8bec6,5a6068,-=221;9aa0a8,4a5058,-=211,011;4c5058,a07038,-=131;b4b8bd,4a5058,"
                    + "-=132;a03630,c8ccd0,-=222,022;70767e,8f8450,-=212,012");

    static void copied() {
        copied(COPIED, ShipClass.B, 52);
        for (String code : MORE_COPIED) {
            ShipLayout l = ShipLayout.decode(code).orElseThrow();
            copied(code, l.name().equals("Greatcoat") ? ShipClass.B : ShipClass.A, l.modules().size());
            check(l.name() + " has all it needs: " + FlightCheck.of(l, ALL), FlightCheck.of(l, ALL).stream().allMatch(i -> i.code() == Code.LOCKED && !i.text().contains("No Shipyard")));
            check(l.name() + " reads back the same", ShipLayout.decode(l.encode()).orElseThrow().equals(l));
        }
    }

    static void copied(String code, ShipClass class_, int parts) {
        ShipLayout l = ShipLayout.decode(code).orElseThrow();
        List<FlightCheck.Issue> wrong = FlightCheck.of(l, ALL).stream().filter(i -> i.error() && i.code() != Code.LOCKED).toList();
        check("a ship laid out as another game's flies, " + l.name() + ": " + wrong, wrong.isEmpty() && l.shipClass() == class_ && l.modules().size() == parts && (l.paired() || !code.equals(COPIED)));
        // Nothing on the hull hangs over it on a post: every gun and shield lies right against what it is fitted to.
        for (Placed p : l.modules()) if (Set.of(ModuleKind.HARDPOINT, ModuleKind.SHIELD).contains(p.variant().orElseThrow().kind()))
            check(l.name() + ": the " + p.variant().orElseThrow().name() + " sits on the hull", l.touching(p).stream().filter(t -> t.joined(p)).anyMatch(t -> ShipMesh.rests(l, p, t.other())));
        // It stands a cell off the ground on its legs, and its ramp comes down to where they stand; in flight nothing hangs below the hull.
        ShipMesh.Model m = ShipMesh.model(l);
        ShipAnim.Moment down = ShipAnim.Moment.still(0, 0), up = ShipAnim.Moment.still(1, 1);
        float lift = m.origin()[1], ramp = 1e9f, low = 1e9f;
        for (ShipMesh.Face f : m.faces()) for (float[] c : f.corners()) {
            float[] open = c.clone(), shut = c.clone();
            down.place(f.motions(), open);
            up.place(f.motions(), shut);
            if (f.box().moves() == ShipMesh.Moves.RAMP) ramp = Math.min(ramp, open[1]);
            if (f.box().moves() != ShipMesh.Moves.STILL) low = Math.min(low, shut[1]);
        }
        check(l.name() + ": real legs lift it about a cell: " + lift, Math.abs(lift - ShipLayout.HIGH) < 2);
        check(l.name() + ": its ramp reaches the ground: " + ramp, Math.abs(ramp) < 3);
        check(l.name() + ": its gear and ramp fold away in flight: " + low + " of " + lift, low > lift - 1);
    }

    static void classes() {
        for (ShipDesign d : everyOldDesign()) if (ShipLayout.from(d).shipClass() != ShipClass.A || FlightCheck.of(ShipLayout.from(d), ALL).stream().anyMatch(i -> i.error() && i.code() != Code.ENERGY && i.kind() != ModuleKind.COLLAR)) {
            check("an old ship is class A and still flies: " + d.encode(), false);
            break;
        }
        ShipLayout b = classB(), c = classC();
        ShipStats bs = ShipStats.of(b), cs = ShipStats.of(c);
        check("a class B ship flies: " + FlightCheck.of(b, ALL), b.shipClass() == ShipClass.B && FlightCheck.of(b, ALL).isEmpty());
        check("at 12 to 15: " + bs, bs.speed() >= 12 && bs.speed() <= 15 && bs.seats() == 9);
        check("a class C ship flies: " + FlightCheck.of(c, ALL), c.shipClass() == ShipClass.C && FlightCheck.error(FlightCheck.of(c, ALL)).isEmpty());
        check("at 8 to 11: " + cs, cs.speed() >= 8 && cs.speed() <= 11 && cs.hull() > 100);
        Set<String> rank4 = Set.of("ring2", "outpost", VoidRules.CORSAIR_FIND, "rank1", "rank2", "rank3", "rank4");
        check("class B opens at rank 4, class C at rank 7", FlightCheck.flies(b, rank4) && says(b, Set.of("ring2", "outpost", VoidRules.CORSAIR_FIND), Code.LOCKED) && says(c, rank4, Code.LOCKED));
        ShipLayout small = b.place(new Placed("reactor", 2, 1, 1));
        check("a module above the reactor's class is an error at that module", says(small, ALL, Code.CLASS)
                && FlightCheck.of(small, ALL).stream().anyMatch(i -> i.code() == Code.CLASS && i.where().id().equals("gale_engine") && i.text().contains("class B")));
        check("but not for a ship that has it already", !codes(FlightCheck.of(small.withName("Again"), ALL, small, Aboard.NOTHING)).contains(Code.CLASS));
        ShipLayout tall = DART.place(new Placed("truss", 2, 2, 2)).place(new Placed("truss", 2, 3, 2)).place(new Placed("truss", 2, 4, 2)).place(new Placed("truss", 2, 5, 2));
        check("a class A ship five cells high is as high as it goes", says(tall, ALL, Code.OUTSIDE) && !codes(FlightCheck.of(tall.place(new Placed("twin_reactor", 2, 1, 2)), ALL)).contains(Code.OUTSIDE));
        check("what it has outside already is let be", !codes(FlightCheck.of(tall.withName("Again"), ALL, tall, Aboard.NOTHING)).contains(Code.OUTSIDE));
        check("a bigger reactor opens more points", Snap.points(DART.place(new Placed("twin_reactor", 2, 1, 2)), "truss", 0, false).stream().anyMatch(p -> p.z() < 0 || p.y() == 3 || p.z() == 7));
        check("cells before the first go into a code and back", ShipLayout.decode(c.encode()).orElseThrow().equals(c) && c.modules().stream().anyMatch(p -> p.x() == -1) && c.encode().contains("912"));
        for (ShipLayout l : List.of(DART, b, c)) {
            ShipBody body = ShipBody.of(l);
            check(l.name() + "'s body: " + body.width() + " by " + body.high() + ", " + body.parts().size() + " parts", body.width() >= 3 && body.width() <= 7 && body.high() >= 1.2 && body.high() <= 5
                    && !body.parts().isEmpty() && body.parts().size() <= ShipBody.MOST);
            var seats = ShipMesh.model(l).seats();
            check("everyone aboard the " + l.name() + " has a seat", seats.length == ShipStats.of(l).seats());
            boolean covered = true;
            // The frame of a bay door stands out before its way in and up past its deck: a click on the door in it lands, one on a jamb need not.
            java.util.Set<Integer> doors = new java.util.HashSet<>();
            for (Placed door : l.of(ModuleKind.BAY_DOOR)) for (ShipLayout.Cell cell : door.cells()) doors.add(ShipMesh.cellKey(cell.x(), cell.y(), cell.z()));
            for (ShipMesh.Face f : ShipMesh.model(l).faces()) if (f.box().mat() != ShipMesh.Mat.FLAME && f.box().moves() != ShipMesh.Moves.RAMP) {
                double out = doors.contains(f.cell()) ? 0.65 : 0.4, over = doors.contains(f.cell()) ? 1.5 : 0.3;
                for (float[] at : f.corners()) covered &= body.parts().stream().anyMatch(p -> Math.abs(at[0] / 16 - p.x()) <= p.width() / 2 + out
                        && Math.abs(at[2] / 16 - p.z()) <= p.width() / 2 + out && at[1] / 16 >= p.y() - 0.3 && at[1] / 16 <= p.y() + p.high() + over);
            }
            check("a click on any of its modules lands", covered);
        }
        Placed station = b.of(ModuleKind.STATION).get(0);
        double[] last = ShipMesh.model(b).seats()[ShipStats.of(b).seats() - 1];
        float[] o = ShipMesh.model(b).origin();
        check("the engine station's seat is the last", Math.abs(last[0] - (o[0] / 16 + (station.x() + 0.5) * ShipLayout.ACROSS)) < ShipLayout.ACROSS / 2 && Math.abs(last[2] - (o[2] / 16 + (station.z() + 0.5) * ShipLayout.ACROSS)) < ShipLayout.ACROSS / 2);
        check("one engine station a ship", says(b.place(new Placed("engine_station", 2, 2, 5)), ALL, Code.TOO_MANY));
    }

    // ---- power ------------------------------------------------------------------------------------------------

    static void power() {
        boolean enough = true, plain = true;
        for (ShipDesign d : everyOldDesign()) {
            ShipLayout l = ShipLayout.from(d);
            var wants = PowerRules.wants(l);
            var now = PowerRules.standard(wants, ShipStats.of(l).powerMade());
            enough &= wants.sum() <= ShipStats.of(l).powerMade() && wants.sum() == ShipStats.of(l).powerWanted();
            plain &= now.equals(wants) && PowerRules.effect(now, wants).equals(PowerRules.Effect.PLAIN);
        }
        check("no old ship wants more power than it makes", enough);
        check("so with power shared as it comes, every one flies as it did", plain);
        Random rnd = new Random(3);
        boolean legal = true, never = true, packs = true;
        for (int n = 0; n < 300; n++) {
            var wants = new PowerRules.Sharing(rnd.nextInt(9), rnd.nextInt(3), rnd.nextInt(6), rnd.nextInt(5), rnd.nextInt(3));
            int made = 8 + rnd.nextInt(15);
            var now = PowerRules.standard(wants, made);
            for (int k = 0; k < 60; k++) {
                now = PowerRules.move(now, wants, made, PowerSystem.values()[rnd.nextInt(5)], rnd.nextInt(5) < 3);
                legal &= now.sum() <= made && PowerRules.allowed(now, wants, made);
                var e = PowerRules.effect(now, wants);
                never &= e.speed() >= 0.5 && e.speed() <= 1.17 && e.warp() >= 0.59 && e.warp() <= 2 && e.mending() >= 0.5 && e.cooldown() > 0.79 && e.cooldown() <= 2 && e.range() >= 0.5 && e.range() <= 1.21;
                packs &= PowerRules.Sharing.unpack(now.pack()).orElseThrow().equals(now) && now.pack() != 0;
            }
        }
        check("the pips never pass what the reactor makes, or two past full", legal);
        check("no system ever stops, and none runs away", never);
        check("a sharing packs into one number and back", packs && PowerRules.Sharing.unpack(0).isEmpty());
        var wants = new PowerRules.Sharing(4, 2, 2, 0, 1);
        check("short of power, the engines and the drive come first", PowerRules.standard(wants, 6).equals(new PowerRules.Sharing(4, 1, 0, 0, 1)));
        for (PowerSystem s : PowerSystem.values()) {
            var all = PowerRules.all(s, wants, 6);
            check("everything to " + s + ", as much as it holds", all.sum() == all.of(s) && all.of(s) == Math.min(6, wants.of(s) + PowerRules.BOOST) && PowerRules.allowed(all, wants, 6));
        }
        ShipLayout breaker = ShipLayout.starter(Hull.DART).with(ShipPart.PULSE_CANNON).with(ShipPart.WORLD_BREAKER);
        check("the World breaker takes the hardpoint before a gun does", ShipMesh.onHardpoint(breaker, ShipPart.WORLD_BREAKER) && breaker.of(ModuleKind.HARDPOINT).size() == 1 && !ShipMesh.onHardpoint(breaker, ShipPart.PULSE_CANNON));
        Placed only = breaker.of(ModuleKind.HARDPOINT).get(0);
        check("and without one it isn't on any", !ShipMesh.onHardpoint(breaker.remove(only), ShipPart.WORLD_BREAKER));
        var none = PowerRules.effect(new PowerRules.Sharing(0, 0, 0, 0, 0), wants);
        check("with nothing given: half speed, twice the waits", none.speed() == 0.5 && none.warp() == 2 && none.mending() == 0.5 && none.cooldown() == 2);
        check("two pips past full make a warp six seconds", Math.round(dev.primordia.core.galaxy.DeepRules.WARP * PowerRules.effect(new PowerRules.Sharing(4, 2, 2, 0, 3), wants).warp()) == 120);
        check("every module's draw counts somewhere", Modules.all().values().stream().allMatch(v -> v.power() == 0 || PowerSystem.of(v).isPresent()));
    }

    // ---- numbers ----------------------------------------------------------------------------------------------

    static void numbersMove() {
        Random rnd = new Random(11);
        boolean mass = true, more = true, bounded = true;
        for (int n = 0; n < 400; n++) {
            ShipLayout l = ShipLayout.starter(Hull.values()[rnd.nextInt(3)]);
            for (int k = rnd.nextInt(6); k > 0; k--) {
                List<Placed> at = Snap.points(l, Modules.BUNDLED.get(rnd.nextInt(Modules.BUNDLED.size())), rnd.nextInt(4), rnd.nextBoolean());
                if (!at.isEmpty()) l = l.place(at.get(rnd.nextInt(at.size())));
            }
            ShipStats s = ShipStats.of(l);
            // Dead weight: structure adds mass and hull and nothing else.
            for (String dead : List.of("plate", "nose", "truss")) {
                List<Placed> at = Snap.points(l, dead, 0, false);
                if (at.isEmpty()) continue;
                ShipStats t = ShipStats.of(l.place(at.get(0)));
                mass &= t.mass() > s.mass() && t.speed() <= s.speed() && t.turn() <= s.turn() && t.reach() <= s.reach() && t.hull() >= s.hull();
            }
            ShipLayout engines = l;
            for (Placed p : Snap.points(l, "ember_engine", 0, false).stream().limit(1).toList()) engines = l.place(p);
            more &= ShipStats.of(engines).speed() >= s.speed() && ShipStats.of(engines).turn() >= s.turn();
            bounded &= s.speed() >= ShipStats.MIN_SPEED && s.speed() <= ShipStats.MAX_SPEED && s.turn() >= ShipStats.MIN_TURN && s.turn() <= ShipStats.MAX_TURN
                    && s.cargo() <= ShipStats.MAX_CARGO && s.seats() <= ShipStats.MAX_SEATS && s.belt() <= ShipStats.MAX_BELT;
        }
        check("mass never makes a ship faster, quicker to turn or longer in reach", mass);
        check("an engine never makes one slower to fly or to turn", more);
        check("no ship leaves the bounds", bounded);
        int reach = 0;
        boolean longer = true;
        for (ShipPart d : List.of(ShipPart.STAR_DRIVE, ShipPart.FAR_DRIVE, ShipPart.DEEP_DRIVE)) {
            int r = ShipStats.of(DART.with(d)).reach();
            longer &= r > reach;
            reach = r;
        }
        check("a better drive reaches further", longer);
        check("a ship with nothing aboard still has numbers", ShipStats.of(ShipLayout.empty("x")).seats() == 1 && ShipStats.of(ShipLayout.empty("x")).rows() == 0);
    }

    static void costs() {
        ShipLayout plated = DART.with(ShipPart.PLATING);
        check("a refit costs the modules added", ShipCost.refit(DART, plated).equals(new ShipCost.Change(Map.of("minecraft:iron_ingot", 10), Map.of(), Map.of())));
        check("and gives them back in full when they come off", ShipCost.refit(plated, DART).equals(new ShipCost.Change(Map.of(), Map.of("minecraft:iron_ingot", 10), Map.of())));
        Placed p = plated.modules().stream().filter(m -> m.id().equals("plating")).findFirst().orElseThrow();
        ShipLayout moved = plated.remove(p).place(new Placed("plating", 2, 2, 4));
        ShipCost.Change free = new ShipCost.Change(Map.of(), Map.of(), Map.of());
        check("moving a module, a name and paint are free", ShipCost.refit(plated, moved.withName("New").withPaint(1, 2)).equals(free));
        check("a tool on the belt is paid for too", ShipCost.refit(DART, DART.with(ShipPart.SURVEY_SCANNER)).pay().equals(ShipPart.SURVEY_SCANNER.cost));
        check("the Ward shield is paid for once", ShipCost.refit(DART, DART.with(ShipPart.WARD_SHIELD)).pay().equals(ShipPart.WARD_SHIELD.cost));
        // There and back through any ships leaves a player with exactly what they had.
        Random rnd = new Random(5);
        List<ShipDesign> old = everyOldDesign();
        Map<String, Integer> purse = new HashMap<>();
        ShipLayout at = DART;
        for (int i = 0; i < 200; i++) {
            ShipLayout to = i == 199 ? DART : ShipLayout.from(old.get(rnd.nextInt(old.size())));
            ShipCost.Change c = ShipCost.refit(at, to);
            c.pay().forEach((k, n) -> purse.merge(k, -n, Integer::sum));
            c.back().forEach((k, n) -> purse.merge(k, n, Integer::sum));
            at = to;
        }
        check("two hundred refits and home again make and lose nothing", purse.values().stream().allMatch(n -> n == 0));

        // What nobody paid for in items never comes back as items, however often it is refitted.
        purse.clear();
        ShipRecord r = ShipRecord.fresh(new UUID(1, 1), plated).withOwed(ShipCost.of(plated));
        boolean never = true;
        for (int i = 0; i < 2000; i++) {
            ShipLayout to = rnd.nextInt(3) == 0 ? ShipLayout.empty("Stripped") : ShipLayout.from(old.get(rnd.nextInt(old.size())));
            ShipCost.Change c = ShipCost.refit(r.design(), to, r.owed());
            c.pay().forEach((k, n) -> purse.merge(k, -n, Integer::sum));
            c.back().forEach((k, n) -> purse.merge(k, n, Integer::sum));
            r = r.withDesign(to).withOwed(c.owed());
            never &= purse.values().stream().allMatch(n -> n <= 0);
        }
        check("a claimed ship never makes items", never);
        ShipLayout more = plated.with(ShipPart.SURVEY_SCANNER);
        check("what is added to one comes back in full", ShipCost.refit(more, ShipLayout.empty("x"), ShipCost.of(plated)).back().equals(ShipPart.SURVEY_SCANNER.cost));
        check("mending costs by what is missing and by class", Yards.mendPrice(DART, 1) == Yards.MEND && Yards.mendPrice(DART, 0.5) == Yards.MEND / 2 && Yards.mendPrice(DART, 0) == 0);
    }

    // ---- the dry dock and the hangar --------------------------------------------------------------------------

    /** Any ship: a starter with modules put on at random, and tools. */
    private static ShipLayout anyShip(Random rnd) {
        ShipLayout l = rnd.nextInt(8) == 0 ? ShipLayout.empty("Bare") : ShipLayout.starter(Hull.values()[rnd.nextInt(3)]);
        for (int k = rnd.nextInt(8); k > 0; k--) {
            List<Placed> at = Snap.points(l, Modules.BUNDLED.get(rnd.nextInt(Modules.BUNDLED.size())), rnd.nextInt(4), rnd.nextBoolean());
            if (!at.isEmpty()) l = l.place(at.get(rnd.nextInt(at.size())));
        }
        for (ShipPart tool : ShipPart.of(ShipPart.Slot.BELT)) if (tool != ShipPart.WARD_SHIELD && l.belt().size() < ShipStats.MAX_BELT - 1 && rnd.nextInt(5) == 0) l = l.withBelt(l.belt().size(), tool);
        return l;
    }

    static void makers() throws Exception {
        try (var s = Files.list(Path.of("src/main/resources/data/primordia/ship_makers"))) {
            check("every maker's file is listed, and no other", s.map(p -> p.getFileName().toString().replace(".json", "")).collect(java.util.stream.Collectors.toSet()).equals(new HashSet<>(Makers.BUNDLED)));
        }
        Set<String> named = new HashSet<>();
        try (var s = Files.list(Path.of("src/main/resources/data/primordia/temperaments"))) {
            for (Path p : s.toList()) {
                String t = p.getFileName().toString().replace(".json", "");
                List<String> by = Makers.ids().stream().filter(id -> Makers.get(id).orElseThrow().temperaments().contains(t)).toList();
                check(t + " has one line: " + by, by.size() == 1 && Makers.of(t).equals(by.get(0)));
                named.addAll(by);
            }
        }
        check("and every line has an empire: " + named, named.equals(new HashSet<>(Makers.ids())));
        check("a temperament nobody thought of has one too", Makers.get(Makers.of("moody")).orElseThrow().sold());
        for (String m : Makers.ids()) {
            List<String> line = Makers.line(m);
            check(m + " makes 5 or 6 modules: " + line, line.size() == 5 || line.size() == 6);
            for (String id : line) {
                ModuleVariant v = Modules.get(id).orElseThrow(), b = Modules.get(v.base()).orElseThrow();
                check(id + " is that module with its licence", id.equals(m + "_" + v.base()) && b.maker().isEmpty() && v.kind() == b.kind() && v.shipClass() == b.shipClass()
                        && v.boxes().equals(b.boxes()) && v.joins().equals(b.joins()) && v.open() == b.open() && v.limit() == b.limit() && v.unlock().equals("maker:" + m + ":" + v.base()));
                int[] now = v.gives().values(), was = b.gives().values();
                boolean better = false, worse = v.mass() > b.mass() || v.power() > b.power();
                for (int i = 0; i < now.length; i++) {
                    better |= now[i] > was[i];
                    worse |= now[i] < was[i];
                }
                check(id + " is better at something and worse at something", better && worse);
            }
        }
        ShipLayout two = DART.with(ShipPart.PLATING).place(new Placed("ascendancy_plating", 4, 1, 4));
        check("a limit counts every maker's version", codes(FlightCheck.of(two, Yards.everything())).contains(Code.TOO_MANY));
        ShipLayout choir = DART.with(ShipPart.WARD_SHIELD);
        Placed ward = choir.of(ModuleKind.SHIELD).get(0);
        choir = choir.place(new Placed("choir_ward_shield", ward.x(), ward.y(), ward.z()));
        check("a maker's Ward shield is one on the belt too", choir.belt().contains(ShipPart.WARD_SHIELD) && choir.has(ShipPart.WARD_SHIELD) && ShipStats.of(choir).shield() == 58);
        check("without its licence it is locked", codes(FlightCheck.of(choir, Set.of("corsair"))).contains(Code.LOCKED));

        boolean flies = true, lined = true, classes = true;
        for (long seed = 0; seed < 60; seed++) for (String m : Makers.ids()) {
            List<ShipLayout> a = Yards.offers(seed, "primordia:realm_3", m, 0x336699);
            check("the same yard for the same seed", a.equals(Yards.offers(seed, "primordia:realm_3", m, 0x336699)));
            classes &= a.size() == 3 && a.get(0).shipClass() == ShipClass.A && a.get(1).shipClass() == ShipClass.A && a.get(2).shipClass() == ShipClass.B;
            List<ShipLayout> all = new ArrayList<>(a);
            all.add(m.equals(Makers.GLOAM) ? Yards.gloam(new Random(seed)) : Yards.corsair(new Random(seed)));
            for (ShipLayout l : all) {
                flies &= FlightCheck.flies(l, Yards.everything()) && ShipLayout.decode(l.encode()).equals(java.util.Optional.of(l));
                lined &= !Yards.licences(l).isEmpty() && (l == all.get(3) || Yards.licences(l).stream().allMatch(x -> x.startsWith("maker:" + m + ":")));
            }
        }
        check("yards sell two ships of class A and one of class B", classes);
        check("every ship of a yard, a Corsair and the Gloam passes the flight check", flies);
        check("and has something of the line in it", lined);
        ShipLayout g = Yards.gloam(new Random(1));
        String first = Yards.teaches(g, Set.of()).orElseThrow();
        check("a wreck teaches what isn't known yet", first.startsWith("gloam_") && !Yards.teaches(g, Set.of(Modules.get(first).orElseThrow().unlock())).equals(java.util.Optional.of(first))
                && Yards.teaches(g, Yards.everything()).isEmpty());
        check("no licence goes round a rank", Yards.rank("tessellate_twin_reactor").equals("rank4") && Yards.rank("exchange_hold").isEmpty());
        check("yards ask for standing", Makers.get("choir").orElseThrow().refusal(Stance.NEUTRAL, 19).isPresent() && Makers.get("choir").orElseThrow().refusal(Stance.NEUTRAL, 20).isEmpty()
                && Makers.get("exchange").orElseThrow().refusal(Stance.NEUTRAL, -9).isEmpty() && Makers.get("exchange").orElseThrow().refusal(Stance.WAR, 90).isPresent()
                && Makers.get("tessellate").orElseThrow().refusal(Stance.NEUTRAL, 90).isPresent() && Makers.get("tessellate").orElseThrow().refusal(Stance.ALLIED, 70).isEmpty()
                && Makers.get("gloam").orElseThrow().refusal(Stance.ALLIED, 100).isPresent());
    }

    static void dryDock() {
        UUID me = new UUID(1, 1);
        ShipLayout plated = DART.with(ShipPart.PLATING);
        ShipJob job = ShipJob.refit(DART, plated, me);
        check("one module more is one step", job.steps().size() == 1 && job.steps().get(0).on() && job.missing().equals(Map.of("minecraft:iron_ingot", 10)));
        check("half of what it needs leaves the rest missing", job.with(Map.of("minecraft:iron_ingot", 4)).missing().equals(Map.of("minecraft:iron_ingot", 6)));
        check("a name or paint is nothing to build", ShipJob.refit(DART, DART.withName("Other").withPaint(1, 2), me).finished());
        ShipJob back = ShipJob.refit(plated, DART, me);
        check("taking off needs nothing", back.missing().isEmpty() && back.next().end(Map.of()).back().equals(Map.of("minecraft:iron_ingot", 10)));

        Random rnd = new Random(21);
        boolean order = true, shows = true;
        for (int n = 0; n < 200; n++) {
            ShipJob j = ShipJob.refit(anyShip(rnd), anyShip(rnd), me);
            boolean on = false;
            Placed last = null;
            for (ShipJob.Step s : j.steps()) {
                order &= !on || s.on();
                if (s.on() && s.module() != null) {
                    if (last != null) order &= s.module().y() > last.y() || s.module().y() == last.y() && (s.module().z() > last.z()
                            || s.module().z() == last.z() && Math.abs(s.module().x() - 2) >= Math.abs(last.x() - 2));
                    last = s.module();
                }
                on |= s.on();
            }
            shows &= j.shown().modules().equals(j.from().modules());
            for (int k = j.steps().size(); k > 0; k--) {
                int was = j.shown().modules().size() + j.shown().belt().size();
                ShipJob.Step s = j.steps().get(j.done());
                j = j.next();
                int now = j.shown().modules().size() + j.shown().belt().size();
                // The Ward shield's module brings its tool with it.
                shows &= s.on() ? now > was : now < was;
            }
            shows &= j.finished() && j.shown().modules().equals(j.to().modules()) && ShipCost.of(j.shown()).equals(ShipCost.of(j.to()));
        }
        check("what comes off comes off first, then it goes up from the bottom, the back and the middle", order);
        check("the ship shown goes one step at a time from the old one to the new", shows);

        // Jobs of every kind, finished, stopped halfway, and short of items: the purse always agrees with ShipCost.
        boolean exact = true, stopped = true, never = true;
        Map<String, Integer> purse = new HashMap<>();
        ShipRecord r = null;
        for (int i = 0; i < 1500; i++) {
            Map<String, Integer> before = new HashMap<>(purse), want = new HashMap<>();
            ShipLayout to = anyShip(rnd);
            ShipJob j = r == null ? ShipJob.fresh(to, me) : ShipJob.refit(r.design(), to, me);
            Map<String, Integer> owed = r == null ? Map.of() : r.owed();
            boolean stop = rnd.nextInt(4) == 0;
            int until = stop ? rnd.nextInt(j.steps().size() + 1) : Integer.MAX_VALUE;
            while (!j.finished() && j.done() < until) {
                Map<String, Integer> found = new HashMap<>();
                j.missing().forEach((k, n) -> found.put(k, rnd.nextInt(3) == 0 ? rnd.nextInt(n + 1) : n)); // a chest that doesn't always have it all
                found.forEach((k, n) -> purse.merge(k, -n, Integer::sum));
                j = j.with(found);
                if (j.missing().isEmpty()) j = j.next();
                else if (rnd.nextInt(50) == 0) until = j.done(); // given up on while it waits
            }
            if (j.finished() && !stop) {
                ShipJob.End e = j.end(owed);
                e.back().forEach((k, n) -> purse.merge(k, n, Integer::sum));
                ShipCost.Change c = r == null ? new ShipCost.Change(ShipCost.of(to), Map.of(), Map.of())
                        : ShipCost.refit(r.design(), to, owed);
                c.pay().forEach((k, n) -> want.merge(k, -n, Integer::sum));
                c.back().forEach((k, n) -> want.merge(k, n, Integer::sum));
                exact &= e.owed().equals(c.owed());
                r = (r == null ? ShipRecord.fresh(me, to) : r).withBody(new UUID(2, i)).withDesign(to).withOwed(e.owed());
            } else {
                j.taken().forEach((k, n) -> purse.merge(k, n, Integer::sum));
                stopped &= sameItems(before, purse);
            }
            before.forEach((k, n) -> want.merge(k, n, Integer::sum));
            exact &= sameItems(want, purse);
            if (r != null && rnd.nextInt(10) == 0) {
                HangarRules.scrap(r).forEach((k, n) -> purse.merge(k, n, Integer::sum));
                r = null;
            }
            never &= purse.values().stream().allMatch(n -> n <= 0);
        }
        check("a finished job takes and gives what the refit costs, to the item", exact);
        check("a stopped one gives back everything it took", stopped);
        check("jobs and scrapping never make items", never);
        check("a ship nobody paid for scraps for nothing", HangarRules.scrap(ShipRecord.fresh(me, plated).withOwed(ShipCost.of(plated))).isEmpty());
        check("a ship scraps for what it cost", HangarRules.scrap(ShipRecord.fresh(me, plated)).equals(ShipCost.of(plated)));
        check("three ships, four at rank 5, five at rank 8", HangarRules.slots(1) == 3 && HangarRules.slots(4) == 3 && HangarRules.slots(5) == 4 && HangarRules.slots(8) == 5 && HangarRules.slots(12) == 5);

        UUID friend = new UUID(1, 2), other = new UUID(1, 3);
        CrewRights c = CrewRights.MINE;
        check("a ship is only its owner's at first", c.mayFly(me, me, true) && c.mayRebuild(me, me, true) && !c.mayFly(friend, me, true) && !c.mayRebuild(friend, me, true));
        c = c.withFly(CrewRights.Access.TEAM).withRebuild(CrewRights.Access.NAMED).with(other, "Other");
        check("the team may fly, and the named may rebuild", c.mayFly(friend, me, true) && !c.mayFly(friend, me, false) && !c.mayRebuild(friend, me, true) && c.mayRebuild(other, me, false));
        check("a name taken off is gone", !c.without(other).mayRebuild(other, me, true));
        CrewRights m = CrewRights.MINE;
        check("the team furnishes and berths crew at first, old ships too", m.mayFurnish(friend, me, true) && !m.mayFurnish(friend, me, false) && m.mayCrew(friend, me, true)
                && new CrewRights(CrewRights.Access.ME, CrewRights.Access.ME, java.util.Map.of()).equals(m));
        CrewRights shut = m.withFurnish(CrewRights.Access.NAMED).with(other, "Other");
        check("furnishing can go to the named alone", shut.mayFurnish(other, me, false) && !shut.mayFurnish(friend, me, true));
        check("lock furnishing leaves only the owner, whatever else is set", !shut.withLocked(true).mayFurnish(other, me, true) && shut.withLocked(true).mayFurnish(me, me, false)
                && shut.withLocked(true).mayCrew(friend, me, true));
        check("the hold is only its owner's at first, old ships too, and can go to the team", !m.mayHold(friend, me, true) && m.mayHold(me, me, false) && m.withHold(CrewRights.Access.TEAM).mayHold(friend, me, true)
                && !m.withHold(CrewRights.Access.TEAM).mayHold(friend, me, false) && m.withHold(CrewRights.Access.TEAM).withLocked(true).mayHold(friend, me, true)
                && m.withHold(CrewRights.Access.TEAM).withFly(CrewRights.Access.TEAM).with(other, "O").without(other).hold() == CrewRights.Access.TEAM);
        check("every right survives a name added or taken off", shut.withLocked(true).withCrew(CrewRights.Access.ME).with(friend, "F").without(friend).equals(shut.withLocked(true).withCrew(CrewRights.Access.ME)));
    }

    private static boolean sameItems(Map<String, Integer> a, Map<String, Integer> b) {
        java.util.Set<String> all = new java.util.HashSet<>(a.keySet());
        all.addAll(b.keySet());
        return all.stream().allMatch(k -> a.getOrDefault(k, 0).equals(b.getOrDefault(k, 0)));
    }

    // ---- building ---------------------------------------------------------------------------------------------

    static void snapping() {
        check("an empty build space takes the first module anywhere", Snap.points(ShipLayout.empty("x"), "cockpit", 0, false).size() == 5 * 5 * 7);
        boolean good = true;
        for (String id : Modules.BUNDLED) for (Placed p : Snap.points(DART, id, 1, false))
            good &= ShipClass.A.holds(p.x(), p.y(), p.z()) && DART.at(p.x(), p.y(), p.z()).isEmpty() && !codes(FlightCheck.of(DART.place(p), ALL)).contains(Code.LOOSE);
        check("every gold point is free, in the box and joins the ship", good);
        ShipLayout haven = classC();
        for (String id : Modules.BUNDLED) check("a " + id + " has somewhere to go on a Dart, or on a ship of its class", !Snap.points(DART, id, 0, false).isEmpty()
                || Modules.get(id).orElseThrow().shipClass() == ShipClass.C && !Snap.points(without(haven, ModuleKind.COCKPIT), id, 0, false).isEmpty());
        Placed right = Snap.at(DART, "wing", 4, 1, 1, 0, false).orElseThrow();
        List<Placed> pair = Snap.placed(DART, right, true);
        check("the mirror places both sides", pair.size() == 2 && pair.get(1).x() == 0 && pair.get(1).flip() != right.flip() && !codes(FlightCheck.of(DART.place(pair.get(0)).place(pair.get(1)), ALL)).contains(Code.LOOSE));
        check("and only one with it off, on the centre line, or of a thing a ship has one of", Snap.placed(DART, right, false).size() == 1
                && Snap.placed(DART, new Placed("plate", 2, 2, 4), true).size() == 1 && Snap.placed(DART, new Placed("plating", 1, 2, 2), true).size() == 1);
        for (Placed p : ShipLayout.starter(Hull.ARK).modules()) if (!p.mirrored().mirrored().equals(p)) good = false;
        check("a mirror image of a mirror image is the module itself", good);
        Placed gun = new Placed("hardpoint", 2, 1, 2, 1, false);
        check("a quarter turn to the right points the front to the right", gun.open().orElseThrow() == Side.RIGHT
                && gun.to(2, 1, 2, 2, false).open().orElseThrow() == Side.BACK && gun.to(2, 1, 2, 1, true).open().orElseThrow() == Side.RIGHT);
    }

    /** On foot on a ship: its decks hold, its walls stop, a low step is taken, and one that is inside a box gets out. */
    static void walking() {
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        Placed helm = dart.modules().stream().filter(p -> p.variant().orElseThrow().kind() == ModuleKind.COCKPIT).findFirst().orElseThrow();
        check("the glass has a painted frame for those inside", !ShipMesh.windows(dart, ShipMesh.oneRoom(dart, helm)).isEmpty());
        List<double[]> hull = List.of(new double[]{-2, 0, -4, 2, 2, 4}, new double[]{-2, 2, 2, 2, 4, 4}, new double[]{-2, 2, -4, 2, 2.4, -2});
        double half = 0.3, high = 1.8, up = 0.6;
        List<double[]> closed = List.of(new double[]{-3, 0, -3, 3, 4, -2}, new double[]{-3, 0, 2, 3, 4, 3}, new double[]{-3, 0, -3, -2, 4, 3}, new double[]{2, 0, -3, 3, 4, 3}, new double[]{-3, 4, -3, 3, 5, 3});
        check("walled in, or in a wall, is shut in", HullWalk.shut(closed, new double[]{0, 0, 0}, 1.8) && HullWalk.shut(closed, new double[]{2.5, 1, 0}, 1.8));
        check("on the roof, beside it, in an open pit or with one side open is not", !HullWalk.shut(closed, new double[]{0, 5, 0}, 1.8) && !HullWalk.shut(closed, new double[]{4, 0, 0}, 1.8)
                && !HullWalk.shut(closed.subList(0, 4), new double[]{0, 0, 0}, 1.8) && !HullWalk.shut(closed.subList(1, 5), new double[]{0, 0, 0}, 1.8));
        HullWalk.Step fall = HullWalk.walk(hull, new double[]{0, 2.5, 0}, new double[]{0, -1, 0}, half, high, up, false);
        check("you land on a deck", fall.ground() && fall.touch() && Math.abs(fall.at()[1] - 2) < 1e-9);
        HullWalk.Step stand = HullWalk.walk(hull, new double[]{0, 1.98, 0}, new double[]{0.1, -0.08, 0}, half, high, up, true);
        check("and stay on it, a hair too low or not", stand.ground() && Math.abs(stand.at()[1] - 2) < 1e-9 && Math.abs(stand.at()[0] - 0.1) < 1e-9);
        HullWalk.Step still = HullWalk.walk(hull, new double[]{0, 2, 0}, new double[]{0, 0, 0}, half, high, up, true);
        check("standing still is standing", still.ground() && Math.abs(still.at()[1] - 2) < 1e-9);
        HullWalk.Step wall = HullWalk.walk(hull, new double[]{0, 2, 1.5}, new double[]{0.2, -0.08, 0.5}, half, high, up, true);
        check("a module stops you: " + wall.at()[2], Math.abs(wall.at()[2] - 1.7) < 1e-9 && Math.abs(wall.at()[0] - 0.2) < 1e-9 && wall.ground());
        HullWalk.Step step = HullWalk.walk(hull, new double[]{0, 2, -1.6}, new double[]{0, -0.08, -0.3}, half, high, up, true);
        check("a low one is stepped onto: " + step.at()[1], Math.abs(step.at()[1] - 2.4) < 1e-9 && Math.abs(step.at()[2] + 1.9) < 1e-9 && step.ground());
        HullWalk.Step jump = HullWalk.walk(hull, new double[]{0, 2, 0}, new double[]{0, 0.4, 0}, half, high, up, true);
        check("you jump off it", !jump.ground() && Math.abs(jump.at()[1] - 2.4) < 1e-9 && HullWalk.over(hull, jump.at()));
        HullWalk.Step edge = HullWalk.walk(hull, new double[]{2.5, 2, 0}, new double[]{0.2, -0.3, 0}, half, high, up, true);
        check("and walk off its edge", !edge.ground() && edge.at()[1] < 1.8);
        HullWalk.Step out = HullWalk.walk(hull, new double[]{0, 0.5, 0}, new double[]{0.5, -0.2, 0}, half, high, up, false);
        check("one that a ship came down round walks out", !out.touch() && Math.abs(out.at()[0] - 0.5) < 1e-9);
        HullWalk.Step far = HullWalk.walk(hull, new double[]{9, 1, 0}, new double[]{0.1, -0.2, 0}, half, high, up, false);
        check("far from it nothing changes", !far.touch() && !far.ground());
        for (Hull h : Hull.values()) {
            List<double[]> real = HullWalk.boxes(ShipLayout.starter(h));
            double top = real.stream().mapToDouble(b -> b[4]).max().orElseThrow();
            double[] roof = real.stream().filter(b -> b[4] == top).findFirst().orElseThrow();
            HullWalk.Step on = HullWalk.walk(real, new double[]{(roof[0] + roof[3]) / 2, top + 1, (roof[2] + roof[5]) / 2}, new double[]{0, -2, 0}, half, high, up, false);
            check("you can stand on top of the " + h.id, on.ground() && Math.abs(on.at()[1] - top) < 1e-6 && Math.abs(top - ShipMesh.model(ShipLayout.starter(h)).frame().high()) < 0.6);
        }
        for (ShipLayout l : List.of(ShipLayout.starter(Hull.DART), ShipLayout.starter(Hull.ARK))) {
            Placed c = l.of(ModuleKind.COCKPIT).get(0);
            List<Placed> room = ShipMesh.oneRoom(l, c);
            check("a room is modules of one kind", room.contains(c) && room.stream().allMatch(p -> p.variant().orElseThrow().kind() == ModuleKind.COCKPIT));
            check("what is seen from it is the rest", ShipMesh.without(l, room).faces().size() < ShipMesh.model(l).faces().size());
        }
    }

    /** Every made part that does something shows it: cells their charge, reactors their load, brakes and turrets what they do. */
    static void shown() {
        Modules.all().forEach((id, v) -> {
            ShipAnim.On on = v.gives().turret() > 0 ? ShipAnim.On.AIM : v.kind() == ModuleKind.CELL ? ShipAnim.On.ENERGY
                    : v.kind() == ModuleKind.REACTOR ? ShipAnim.On.LOAD : id.endsWith("_retro") ? ShipAnim.On.BRAKE : null;
            if (on != null) check(id + " shows its " + on, java.util.stream.Stream.concat(v.boxes().stream(), v.joints().stream().flatMap(j -> j.boxes().stream()))
                    .anyMatch(b -> b.anims().stream().anyMatch(a -> a.on() == on)));
        });
    }

    /** A ramp comes down onto the ground there is, bumps, holes and a deck's edge too, and holds whoever walks up it from there. */
    static void ramps() {
        record Ground(String name, java.util.function.DoubleUnaryOperator high) {}
        List<Ground> grounds = List.of(new Ground("flat ground", d -> 0), new Ground("ground a block down", d -> -1), new Ground("a slab up", d -> 0.5),
                new Ground("a deck's edge", d -> d < 1.6 ? 0 : -1), new Ground("a bank", d -> d < 1.6 ? 0 : 1), new Ground("a bump", d -> d > 0.9 && d < 1.9 ? 0.5 : 0));
        java.util.Map<String, ShipLayout> ships = new java.util.TreeMap<>();
        for (Hull h : Hull.values()) ships.put(h.id, ShipLayout.starter(h));
        for (String code : List.of(COPIED, MORE_COPIED.get(0))) ships.put(ShipLayout.decode(code).orElseThrow().name(), ShipLayout.decode(code).orElseThrow());
        ships.forEach((name, l) -> {
            ShipMesh.Model m = ShipMesh.model(l);
            check("the " + name + " has a ramp for each bay door", m.ramps().size() == l.of(ModuleKind.BAY_DOOR).size() && !m.ramps().isEmpty());
            for (Ground g : grounds) for (ShipRamp r : m.ramps()) {
                ShipRamp.Lie lie = r.on(g.high());
                String what = "the " + name + "'s ramp on " + g.name() + ", " + lie;
                // One without leaves can't run out past an edge: it rests on that, its foot a small step over the ground.
                check(what + ": its foot is on it", lie.gap() <= (r.most() > r.shut() ? ShipRamp.REST : 0.3) && lie.gap() > -0.3);
                // It is drawn where it is walked on.
                float low = 1e9f;
                for (ShipMesh.Face f : ShipMesh.laid(m, m.ramps().stream().map(x -> x.on(g.high())).toList()).faces()) if (f.box().moves() == ShipMesh.Moves.RAMP) for (float[] c : f.corners()) {
                    float[] at = c.clone();
                    ShipAnim.Moment.STILL.place(f.motions(), at);
                    low = Math.min(low, at[1] / 16);
                }
                check(what + ": it is drawn there: " + low, Math.abs(low - Math.min(r.hinge()[1], g.high().applyAsDouble(lie.reach()))) < 0.45);
                // Up it from the ground before it, a tick's walk at a time, and at rest on it.
                List<double[]> steps = r.steps(lie);
                double[] at = r.spot(lie.reach() + 0.6, 0.5);
                at[1] = g.high().applyAsDouble(lie.reach() + 0.6);
                boolean on = false, held = true;
                for (int i = 0; i < 60 && (at[0] - r.hinge()[0]) * r.out()[0] + (at[2] - r.hinge()[2]) * r.out()[2] > 0.4; i++) {
                    HullWalk.Step s = HullWalk.walk(steps, at, new double[]{-0.2 * r.out()[0], on ? -0.08 : 0, -0.2 * r.out()[2]}, 0.3, 1.8, 0.6, true);
                    on |= s.ground();
                    held &= !on || s.ground();
                    at = s.at();
                }
                check(what + ": you walk up it to the door: " + java.util.Arrays.toString(at), on && held && Math.abs(at[1] - r.hinge()[1]) < 0.75);
                HullWalk.Step rest = HullWalk.walk(steps, at, new double[]{0, -0.08, 0}, 0.3, 1.8, 0.6, true);
                check(what + ": and stand there", rest.ground() && Math.abs(rest.at()[1] - at[1]) < 0.05);
            }
        });
    }

    /** What moves on a ship, and that a still one looks as it always did. */
    static void moving() {
        for (Hull h : Hull.values()) {
            ShipLayout l = ShipLayout.starter(h).with(ShipPart.PULSE_CANNON);
            ShipMesh.Model m = ShipMesh.model(l);
            boolean same = true, flames = false;
            for (var f : m.faces()) {
                if (f.box().mat() == ShipMesh.Mat.FLAME) flames |= !ShipAnim.Moment.STILL.gone(f.motions());
                // An open ramp leans down to the ground.
                else if (f.box().moves() != ShipMesh.Moves.RAMP) for (float[] c : f.corners()) {
                    float[] at = c.clone();
                    ShipAnim.Moment.STILL.place(f.motions(), at);
                    same &= java.util.Arrays.equals(at, c) && ShipAnim.Moment.STILL.bright(f.motions()) == 1;
                }
            }
            check(h.id + " standing still looks as it is built", same && !flames);
            ShipAnim.Running r = new ShipAnim.Running();
            r.tell(ShipAnim.On.THROTTLE, 1);
            r.tell(ShipAnim.On.TURN, 1);
            r.tell(ShipAnim.On.ENERGY, 1);
            for (int i = 0; i < 30; i++) r.tick();
            ShipAnim.Moment now = r.at(1);
            double tail = m.faces().stream().filter(f -> f.box().mat() != ShipMesh.Mat.FLAME).flatMap(f -> java.util.Arrays.stream(f.corners())).mapToDouble(c -> c[2]).min().orElseThrow();
            double back = 1e9, sides = 0;
            for (var f : m.faces()) for (float[] c : f.corners()) {
                float[] at = c.clone();
                now.place(f.motions(), at);
                if (f.box().mat() == ShipMesh.Mat.FLAME && !now.gone(f.motions())) back = Math.min(back, at[2]);
                if (f.motions().stream().anyMatch(x -> x.on() == ShipAnim.On.TURN)) sides += at[0] - c[0];
            }
            check(h.id + "'s flames reach out behind it: " + back + ", " + tail, back < tail - 5);
            check(h.id + "'s vanes all swing one way: " + sides, Math.abs(sides) > 5);
            check(h.id + " has jets on both sides, below and at its nose", m.jets().size() == 8 && m.jets().get(0).at()[0] > 0 && m.jets().get(0).at()[2] > m.jets().get(1).at()[2]
                    && m.jets().get(2).at()[0] < 0 && m.jets().get(4).way()[1] < 0 && m.jets().get(6).way()[2] > 0);
            r.fire(ShipPart.PULSE_CANNON);
            float[] c = m.tools().get(0).corners()[0], at = c.clone();
            r.at(0).place(m.tools().get(0).motions(), at);
            r.tick();
            float[] kick = c.clone();
            r.at(0).place(m.tools().get(0).motions(), kick);
            check("a gun jumps back as it fires: " + (kick[2] - c[2]), java.util.Arrays.equals(at, c) && kick[2] < c[2] - 1);
            for (int i = 0; i < 20; i++) r.tick();
            float[] rest = c.clone();
            r.at(1).place(m.tools().get(0).motions(), rest);
            check("and comes back", java.util.Arrays.equals(rest, c));
            r.tell(ShipAnim.On.AIM, 0.25);
            r.tell(ShipAnim.On.TILT, 0.2);
            for (int i = 0; i < 40; i++) r.tick();
            double[] was = middle(m.tools(), null), looks = middle(m.tools(), r.at(1));
            check(h.id + "'s gun follows its pilot's eye, right and down: " + (looks[0] - was[0]) + ", " + (looks[1] - was[1]), looks[0] < was[0] - 0.3 && looks[1] < was[1] - 0.1);
            gear(h, m);
        }
        ShipAnim.Running r = new ShipAnim.Running();
        r.tick();
        check("a ship that lands gives on its legs and stands up again", r.at(1).dip == 0);
        r.land(1);
        float most = 0;
        for (int i = 0; i < ShipAnim.Running.SETTLE + 2; i++) {
            r.tick();
            most = Math.max(most, r.at(0.5f).dip);
        }
        check("it sinks a little: " + most, most > 0.1 && most < 0.25 && r.at(1).dip == 0);
        check("a box that does nothing sensible is turned away", throwsBad("[1, 1, 1, 2, 2, 2, \"glow\", {\"do\": \"dance\", \"on\": \"boost\", \"to\": 1}]")
                && throwsBad("[1, 1, 1, 2, 2, 2, \"glow\", {\"do\": \"glow\", \"on\": \"tuesday\", \"to\": 1}]") && throwsBad("[1, 1, 1, 2, 2, 2, \"glow\", {\"do\": \"glow\", \"on\": \"boost\"}]")
                && !throwsBad("[1, 1, 1, 2, 2, 2, \"glow\", {\"do\": \"glow\", \"on\": \"boost\", \"to\": 1}]")
                && throwsBad("[1, 1, 1, 2, 2, 2, \"glow\", {\"do\": \"glow\", \"on\": \"gear\", \"to\": 1, \"span\": [0.8, 0.2]}]"));
        ShipAnim.Motion waits = new ShipAnim.Motion(ShipAnim.Does.SWING, ShipAnim.On.GEAR, 0, 90, new float[3], new float[]{1, 0, 0}, null, new float[]{0.2f, 0.6f}, true);
        check("a part that waits for another moves only in its span, eased", waits.share(0.1f) == 0 && Math.abs(waits.share(0.4f) - 0.5f) < 1e-4 && waits.share(0.25f) < 0.125f && waits.share(0.9f) == 1);
    }

    /** The middle of some faces' corners, where they are at a moment, or as built. */
    private static double[] middle(List<ShipMesh.Face> faces, ShipAnim.Moment now) {
        double[] sum = new double[3];
        int n = 0;
        for (var f : faces) for (float[] c : f.corners()) {
            float[] at = c.clone();
            if (now != null) now.place(f.motions(), at);
            for (int k = 0; k < 3; k++) sum[k] += at[k];
            n++;
        }
        return new double[]{sum[0] / n, sum[1] / n, sum[2] / n};
    }

    /** Landing gear opens its doors, folds its legs up behind them and shuts them, in that order. */
    private static void gear(Hull h, ShipMesh.Model m) {
        List<ShipMesh.Face> doors = m.faces().stream().filter(f -> f.box().mat() == ShipMesh.Mat.HULL && f.motions().stream().anyMatch(x -> x.on() == ShipAnim.On.GEAR)).toList(),
                legs = m.faces().stream().filter(f -> f.motions().stream().anyMatch(x -> x.on() == ShipAnim.On.GEAR && x.does() == ShipAnim.Does.SLIDE)).toList();
        if (legs.isEmpty()) return;
        ShipAnim.Moment down = ShipAnim.Moment.still(0, 0), half = ShipAnim.Moment.still(0.5f, 0), up = ShipAnim.Moment.still(1, 0);
        double[] doorsDown = middle(doors, down), doorsHalf = middle(doors, half), doorsUp = middle(doors, up), legsDown = middle(legs, down), legsHalf = middle(legs, half);
        check(h.id + "'s gear doors stay open while its legs fold", !doors.isEmpty() && java.util.Arrays.equals(doorsDown, doorsHalf) && legsHalf[1] > legsDown[1] + 1);
        double lowestLeg = legs.stream().flatMap(f -> java.util.Arrays.stream(f.corners()).map(c -> {
            float[] at = c.clone();
            up.place(f.motions(), at);
            return at[1];
        })).mapToDouble(v -> v).min().orElseThrow();
        double lowestDoor = doors.stream().flatMap(f -> java.util.Arrays.stream(f.corners()).map(c -> {
            float[] at = c.clone();
            up.place(f.motions(), at);
            return at[1];
        })).mapToDouble(v -> v).min().orElseThrow();
        check(h.id + "'s legs fold away above the shut doors: " + lowestLeg + " over " + lowestDoor, doorsUp[1] > doorsDown[1] + 1 && lowestLeg >= lowestDoor);
    }

    /**
     * Seen from outside, the pilot is under the glass: the biggest body drawn in the seat, from a player's feet below it, has
     * the cockpit's hull or glass over it all along its length, and none of it is out of the cell.
     */
    private static void pilotsUnderGlass() {
        for (var e : Modules.all().entrySet()) {
            ModuleVariant v = e.getValue();
            if (v.kind() != ModuleKind.COCKPIT) continue;
            ShipLayout l = ShipLayout.empty("Seat").place(new ShipLayout.Placed(e.getKey(), 0, 0, 0));
            ShipMesh.Model m = ShipMesh.model(l);
            double[] seat = m.seats()[0];
            double x = seat[0] * 16 - m.origin()[0], feet = (seat[1] - 0.6) * 16 - m.origin()[1], z = seat[2] * 16 - m.origin()[2];
            double top = feet + SteerRules.HIGH * 16, half = SteerRules.LONG * 8, side = SteerRules.WIDE * 8;
            double cell = new Placed(e.getKey(), 0, 0, 0).heart().z() * ShipLayout.WIDE;
            boolean covered = z - half >= cell - 2 && z + half <= cell + ShipLayout.WIDE + 2;
            String gap = "";
            for (double at = z - half; at <= z + half; at += 1) for (double across : new double[]{x - side * 0.5, x, x + side * 0.5}) {
                double over = 0;
                for (ShipMesh.Box small : v.boxes()) {
                    ShipMesh.Box b = small.inCell();
                    if (b.mat() == ShipMesh.Mat.FLAME || b.moves() != ShipMesh.Moves.STILL) continue;
                    if (across >= b.x0() && across <= b.x1() && at >= b.z0() && at <= b.z1()) over = Math.max(over, b.y1());
                }
                if (over < top) {
                    covered = false;
                    gap = "at " + at + ", " + across + ": " + over + " under " + top;
                }
            }
            check(e.getKey() + "'s pilot is under its glass " + gap, covered);
        }
    }

    /**
     * In first person everyone in a cockpit or at an engine station looks out over the middle of the dash, inside the cell their
     * room is drawn in, however big a cell is and wherever the module is on the ship.
     */
    private static void eyesInTheCockpit() {
        for (var e : Modules.all().entrySet()) {
            ModuleKind kind = e.getValue().kind();
            if (kind != ModuleKind.COCKPIT && kind != ModuleKind.STATION) continue;
            for (int x = 0; x < 3; x += 2) {
                Placed p = new Placed(e.getKey(), x, 1, 1);
                ShipLayout l = ShipLayout.empty("Eyes").place(p).place(new Placed("plate", 4, 0, 0));
                double[] c = ShipMesh.corner(l, p), cell = ShipMesh.middle(l, p);
                check(e.getKey() + "'s room is drawn in the cell of its seats", Math.abs(c[0] + ShipLayout.ACROSS / 2 - cell[0]) < 1e-3 && Math.abs(c[2] + ShipLayout.ACROSS / 2 - cell[2]) < 1e-3);
                for (int seat = 0; seat < e.getValue().gives().seats(); seat++) {
                    double[] eye = ShipMesh.eye(l, seat);
                    double off = Math.abs(eye[0] - cell[0]), up = eye[1] - c[1], ahead = c[2] + ShipMesh.dashAlong() - eye[2];
                    check(e.getKey() + "'s seat " + seat + " looks out over the dash: " + off + ", " + up + ", " + ahead,
                            off < (seat == 0 ? 1e-3 : 0.5) && up > 1 && up < ShipLayout.UP - 0.2 && ahead > 0.4 && ahead < 0.7 && eye[2] > c[2]);
                }
            }
        }
    }

    private static boolean throwsBad(String box) {
        try {
            ModuleVariant.read(com.google.gson.JsonParser.parseString("{\"kind\": \"cell\", \"mass\": 1, \"join\": [\"up\"], \"boxes\": [" + box + "]}"));
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    /** Lines of marks: three marks of a test line, one in each class. */
    static void lines() {
        Map<String, ModuleVariant> marks = new HashMap<>();
        for (int i = 0; i < 3; i++) marks.put("test:jar_" + (i + 1), ModuleVariant.read(JsonParser.parseString("{\"kind\": \"cell\", \"name\": \"Jar " + (i + 1) + "\", \"line\": \"jar\", \"class\": \""
                + "ABC".charAt(i) + "\", \"mass\": 1, \"unlock\": \"" + (i == 0 ? "" : "rank4") + "\", \"join\": [\"up\"], \"boxes\": [[1, 1, 1, 9, 9, 9, \"glow\"]]}")));
        try {
            Modules.REGISTRY.load(marks, List.of());
            List<String> all = List.of("test:jar_1", "test:jar_2", "test:jar_3");
            check("a line's marks are found from any of them, in order", all.stream().allMatch(id -> Lines.marks(id).equals(all)) && Lines.marks("tank").equals(List.of("tank")));
            check("stepping along a line stops at its ends", Lines.step("test:jar_1", 1).equals("test:jar_2") && Lines.step("test:jar_1", -1).equals("test:jar_1")
                    && Lines.step("test:jar_2", 5).equals("test:jar_3") && Lines.step("tank", 1).equals("tank"));
            check("a line opens on the best mark the ship takes", Lines.best(all, id -> true, ShipClass.B).equals("test:jar_2") && Lines.best(all, id -> true, ShipClass.C).equals("test:jar_3"));
            check("or the best one found, or its first", Lines.best(all, id -> id.endsWith("3"), ShipClass.A).equals("test:jar_3") && Lines.best(all, id -> false, ShipClass.C).equals("test:jar_1"));
            List<String> mixed = List.of("tank", "test:jar_1", "test:jar_2", "test:jar_3", "hold");
            check("a list has one row for a line", Lines.folded(mixed, Map.of(), id -> true, ShipClass.A).equals(List.of("tank", "test:jar_1", "hold")));
            check("on the mark it was turned to", Lines.folded(mixed, Map.of("jar", "test:jar_3"), id -> true, ShipClass.A).equals(List.of("tank", "test:jar_3", "hold")));
            ShipLayout dart = ShipLayout.starter(Hull.DART);
            check("walk mode turns only to marks the builder has found", WalkRules.mark("test:jar_1", 1, Set.of(), dart).equals("test:jar_1")
                    && WalkRules.rows(ModuleKind.CELL, Set.of(), dart, Map.of()).stream().filter(id -> id.startsWith("test:")).count() == 1);
        } finally {
            Modules.REGISTRY.load(Map.of(), List.of());
        }
        check("a client isn't sent the mod's own modules, but is sent a changed one", Modules.BUNDLED.stream().allMatch(id -> Modules.isBundled("primordia:" + id, ownText(id)))
                && !Modules.isBundled("primordia:tank", ownText("tank").replace("\"mass\":", "\"mass\":1")) && !Modules.isBundled("test:tank", ownText("tank")));
    }

    /** What the reactors, drives and shields that come in lines change, and that a part another of its class beats at everything costs less or opens sooner. */
    static void makes() {
        ModuleVariant deep = Modules.get("tortoise_ward_shield_11").orElseThrow();
        check("a module can need two finds", deep.needs().equals(List.of("corsair", "rank10")) && deep.missing(Set.of("rank10")).equals("corsair") && deep.missing(Set.of("corsair")).equals("rank10")
                && !FlightCheck.available(deep, Set.of("corsair")) && FlightCheck.available(deep, Set.of("corsair", "rank10")));
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        ShipStats plain = ShipStats.of(dart);
        check("a plain ship mends, charges and refills at the plain pace", plain.mend() == 100 && plain.spool() == 100 && plain.refill() == 100);
        ShipStats knot = ShipStats.of(swapped(dart, ModuleKind.REACTOR, "knot_reactor_4"));
        check("a Knot reactor mends knocked-out systems sooner", knot.mend() == 146 && Combat.knockTicks(knot.mend()) < Combat.knockTicks(100) && Combat.knockTicks(100) == Combat.KNOCK_TICKS);
        ShipStats slip = ShipStats.of(swapped(dart, ModuleKind.DRIVE, "slipstone_drive_1"));
        check("a Slipstone drive charges faster", slip.spool() == 88 && slip.thrown() == 480 && slip.ring() == 1);
        ShipLayout warded = dart.with(ShipPart.WARD_SHIELD);
        ShipLayout glance = swapped(warded, ModuleKind.SHIELD, "glance_ward_shield_1");
        check("any make of shield puts the Ward shield on the belt", glance.belt().contains(ShipPart.WARD_SHIELD) && glance.has(ShipPart.WARD_SHIELD));
        check("a Glance ward refills faster", ShipStats.of(glance).refill() == 126 && Combat.refill(40, 1, 0, 126) > Combat.refill(40, 1, 0) && ShipReasons.why(ShipReasons.Number.SHIELD, glance).contains("26% faster"));
        for (String id : List.of("bellows_drive_7", "slipstone_drive_10")) {
            ShipLayout l = swapped(dart, ModuleKind.DRIVE, id);
            check(id + " says why it reaches as it does", ShipReasons.why(ShipReasons.Number.REACH, l).contains(ShipStats.of(l).thrown() + " mass") && ShipReasons.why(ShipReasons.Number.REACH, l).contains("less to charge"));
        }
        Set<ModuleKind> kinds = Set.of(ModuleKind.REACTOR, ModuleKind.ENGINE, ModuleKind.DRIVE, ModuleKind.SHIELD, ModuleKind.CELL, ModuleKind.HOLD, ModuleKind.HARDPOINT);
        for (String id : Modules.BUNDLED) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (!kinds.contains(v.kind()) || !v.maker().isEmpty()) continue;
            check(id + " keeps within what a shield may hold", v.gives().shield() <= 65);
            for (String o : Modules.BUNDLED) {
                ModuleVariant w = Modules.get(o).orElseThrow();
                if (w.kind() == v.kind() && w.shipClass() == v.shipClass() && !w.line().isEmpty()) check("nothing about " + id + " makes " + o + " pointless", !beats(v, w));
            }
        }
    }

    /** Whether {@code a} opens no later than {@code b}, costs no more and is as good at everything, and better at something. */
    private static boolean beats(ModuleVariant a, ModuleVariant b) {
        int[] x = a.gives().values(), y = b.gives().values();
        List<String> keys = ModuleVariant.Gives.KEYS;
        // Guns of two kinds, or a gun and an empty mount, are for different work.
        var g = a.gives().turret() > 0 ? Combat.turretGun(a) : a.gun();
        var h = b.gives().turret() > 0 ? Combat.turretGun(b) : b.gun();
        if ((g == null) != (h == null) || g != null && g.tool() != h.tool()) return false;
        if (g != null) {
            var s = g.numbers();
            var t = h.numbers();
            if (s.range() < t.range() || perTick(s) < perTick(t) || s.damage() < t.damage() || s.cooldown() > t.cooldown() // quicker shots miss less
                    || (double) s.energy() / s.cooldown() > (double) t.energy() / t.cooldown()) return false;
        }
        boolean better = g != null && (g.numbers().range() > h.numbers().range() || perTick(g.numbers()) > perTick(h.numbers())) || a.mass() < b.mass() || a.power() < b.power() || price(a) < price(b);
        if (a.shipClass().compareTo(b.shipClass()) > 0 || rank(a) > rank(b) || a.mass() > b.mass() || a.power() > b.power() || price(a) > price(b)) return false;
        for (int i = 0; i < x.length; i++) {
            int plain = Set.of("mend", "spool", "refill").contains(keys.get(i)) ? 100 : keys.get(i).equals("throw") ? 480 : 0, sign = keys.get(i).equals("spool") ? -1 : 1;
            int m = sign * (x[i] == 0 ? plain : x[i]), n = sign * (y[i] == 0 ? plain : y[i]);
            if (m < n) return false;
            better |= m > n;
        }
        return better;
    }

    private static double perTick(BeltRules.Tool t) {
        return (double) t.damage() / t.cooldown();
    }

    private static List<ModuleVariant> weapons() {
        return Modules.BUNDLED.stream().map(id -> Modules.get(id).orElseThrow()).filter(v -> v.gun() != null).toList();
    }

    private static ShipLayout attach(ShipLayout l, String id) {
        return l.place(Snap.best(l, id).orElseThrow());
    }

    static void guns() {
        ShipLayout bare = ShipLayout.starter(Hull.DART);
        ShipLayout l = attach(bare, "longthorn_cannon_1");
        ModuleVariant v = Modules.get("longthorn_cannon_1").orElseThrow();
        check("a gun puts its weapon on the belt", v.fired() && l.belt().equals(List.of(ShipPart.PULSE_CANNON)) && l.has(ShipPart.PULSE_CANNON) && l.carried().isEmpty());
        check("with its own numbers and name", l.tool(ShipPart.PULSE_CANNON).equals(v.gun().numbers()) && l.tool(ShipPart.PULSE_CANNON).range() == 48 && l.called(ShipPart.PULSE_CANNON).equals(v.name())
                && bare.tool(ShipPart.PULSE_CANNON).equals(BeltRules.tool(ShipPart.PULSE_CANNON)) && bare.called(ShipPart.PULSE_CANNON).equals(ShipPart.PULSE_CANNON.title));
        check("it is weighed and paid for once", ShipStats.of(l).mass() == ShipStats.of(bare).mass() + v.mass());
        Placed at = l.gun(ShipPart.PULSE_CANNON).orElseThrow();
        ShipLayout off = l.remove(at);
        check("the weapon goes with its gun", off.belt().isEmpty() && off.equals(bare));
        ShipLayout cannon = bare.with(ShipPart.PULSE_CANNON);
        check("a tool of the belt's own stays when another module goes", cannon.remove(cannon.of(ModuleKind.HOLD).get(0)).belt().contains(ShipPart.PULSE_CANNON));
        check("a gun isn't short of a find its weapon would need", !codes(FlightCheck.of(attach(bare, "cinder_lance_1"), Set.of("rank3"))).contains(Code.LOCKED));
        ShipLayout big = classC().place(new Placed("longthorn_cannon_1", 1, 1, 6)), two = big.place(new Placed("burr_cannon_2", 3, 1, 6));
        check("guns of a kind that aren't the same gun are no pair", codes(FlightCheck.of(two, ALL)).contains(Code.TOO_MANY) && !codes(FlightCheck.of(big, ALL)).contains(Code.TOO_MANY)
                && !codes(FlightCheck.of(big.place(new Placed("wasp_launcher_2", 3, 1, 6)), ALL)).contains(Code.TOO_MANY));
        ShipLayout pair = big.place(new Placed("longthorn_cannon_1", 3, 1, 6));
        BeltRules.Tool one = big.tool(ShipPart.PULSE_CANNON), both2 = pair.tool(ShipPart.PULSE_CANNON);
        check("a pair may be fitted, and no third", !codes(FlightCheck.of(pair, ALL)).contains(Code.TOO_MANY) && codes(FlightCheck.of(attach(pair, "longthorn_cannon_1"), ALL)).contains(Code.TOO_MANY));
        check("a pair fires as one, with the damage and the energy of both", both2.damage() == 2 * one.damage() && both2.energy() == 2 * one.energy() && both2.cooldown() == one.cooldown()
                && both2.range() == one.range() && pair.belt().equals(big.belt()) && pair.paired() && !big.paired());
        List<double[]> mouths = ShipMesh.muzzles(pair, ShipPart.PULSE_CANNON);
        check("from both barrels", mouths.size() == 2 && Math.abs(mouths.get(0)[0] - mouths.get(1)[0]) > ShipLayout.ACROSS && ShipMesh.muzzles(big, ShipPart.PULSE_CANNON).size() == 1);
        ShipStats second = ShipStats.of(pair), without = ShipStats.of(big.remove(big.at(3, 1, 6).orElseThrow()));
        check("and the second weighs and wants power as the first does", second.mass() - without.mass() == v.mass() && second.powerWanted() - without.powerWanted() == v.power());
        check("an EM pair takes two pips", Combat.pips(1) == 1 && Combat.pips(2) == 2);
        ShipLayout many = classC();
        List<ShipPart> held = many.belt();
        for (String id : List.of("turret", "turret", "longthorn_turret", "cinder_turret_1")) many = attach(many, id);
        ShipLayout both = big.with(ShipPart.BEAM).with(ShipPart.SEEKER);
        check("a ship's guns share a trigger", both.waits(ShipPart.PULSE_CANNON, ShipPart.BEAM) && both.waits(ShipPart.BEAM, ShipPart.PULSE_CANNON) && !both.waits(ShipPart.PULSE_CANNON, ShipPart.SEEKER)
                && !bare.waits(ShipPart.PULSE_CANNON, ShipPart.BEAM) && !both.waits(ShipPart.PULSE_CANNON, ShipPart.PULSE_CANNON));
        check("four turrets of any make, and they leave the belt alone", !codes(FlightCheck.of(many, ALL)).contains(Code.TOO_MANY) && many.belt().equals(held)
                && codes(FlightCheck.of(attach(many, "undertow_turret_1"), ALL)).contains(Code.TOO_MANY));
        check("a gun survives its share code", ShipLayout.decode(l.encode()).orElseThrow().equals(l));
        ShipMesh.Model m = ShipMesh.model(l);
        check("a gun is its own picture, and turns and jumps back as it fires", m.tools().isEmpty() && m.faces().stream().anyMatch(f -> f.motions().stream().anyMatch(x -> x.on() == ShipAnim.On.FIRE && x.tool() == ShipPart.PULSE_CANNON))
                && m.faces().stream().anyMatch(f -> f.motions().stream().anyMatch(x -> x.on() == ShipAnim.On.AIM)));
        double[] mouth = ShipMesh.muzzle(l, ShipPart.PULSE_CANNON), middle = ShipMesh.middle(l, at);
        check("it fires from its own barrel", Math.hypot(mouth[0] - middle[0], mouth[2] - middle[2]) < ShipLayout.ACROSS / 2 && !Arrays.equals(mouth, middle));
        ShipJob on = new ShipJob(ShipJob.Kind.REFIT, bare, l, 0, Map.of(), new UUID(0, 1)), away = new ShipJob(ShipJob.Kind.REFIT, l, bare, 0, Map.of(), new UUID(0, 1));
        check("a refit has no step of its own for a gun's weapon", on.steps().stream().noneMatch(x -> x.tool() != null) && away.steps().stream().noneMatch(x -> x.tool() != null));
        ShipJob swap = new ShipJob(ShipJob.Kind.REFIT, l, cannon, 0, Map.of(), new UUID(0, 1));
        check("a gun can be changed for the plain weapon", swap.steps().stream().filter(x -> x.tool() == ShipPart.PULSE_CANNON && x.on()).count() == 1);
        for (String bad : List.of("\"tool\": \"lift_beam\"", "\"tool\": \"beam\", \"cooldown\": 9", "\"tool\": \"beam\", \"range\": 65", "\"tool\": \"ground_bomb\"")) {
            boolean thrown = false;
            try {
                ModuleVariant.read(JsonParser.parseString(ownText("longthorn_cannon_1").replaceAll("\"gun\":\\{[^}]*}", "\"gun\":{" + bad + "}")));
            } catch (IllegalArgumentException e) {
                thrown = true;
            }
            check("no gun with " + bad, thrown);
        }
        for (String id : Modules.BUNDLED) {
            ModuleVariant w = Modules.get(id).orElseThrow();
            if (w.gun() == null) continue;
            ShipLayout with = attach(bare, id);
            check(w.name() + " fits a ship", w.fired() == with.belt().contains(w.gun().tool()) && ShipMesh.model(with).tools().isEmpty());
        }
    }

    // ---- how strong a whole belt is ----

    /** How much more a new belt may do than the best plain one: a fight never ends sooner than four fifths of its time. */
    private static final double BELT_MOST = 1.25;
    /** And with pairs of its guns: a pair is twice a gun, and no more. */
    private static final double PAIRS_MOST = 2 * BELT_MOST;

    private static ModuleVariant.Gun pair(ModuleVariant.Gun g) {
        BeltRules.Tool t = g.numbers();
        return new ModuleVariant.Gun(g.tool(), new BeltRules.Tool(t.weapon(), t.held(), t.energy() * 2, t.cooldown(), t.range(), t.damage() * 2));
    }

    /**
     * Damage a second of a belt with every weapon fired as soon as it is ready and would hurt, the hardest first, and four of one ballistic turret.
     * A struck ship can't be hurt again for {@link Combat#HURT_TICKS} but for what a harder hit does beyond the last.
     */
    private static double perSecond(List<ModuleVariant.Gun> belt, BeltRules.Tool turret, boolean shield) {
        int n = belt.size() + 1, ticks = 2400, open = 0;
        double[] hits = new double[n], ready = new double[n];
        int[] every = new int[n];
        for (int i = 0; i < n; i++) {
            Combat.Kind k = Combat.kind(i < n - 1 ? belt.get(i).tool() : ShipPart.PULSE_CANNON);
            double raw = i < n - 1 ? belt.get(i).numbers().damage() : turret.damage() * Combat.MOST_TURRETS;
            hits[i] = raw * (shield ? k.vsShield : k.vsHull);
            every[i] = i < n - 1 ? belt.get(i).numbers().cooldown() : turret.cooldown();
        }
        double all = 0;
        for (int t = 0; t < ticks; t++) {
            if (t < open) continue;
            int best = -1;
            for (int i = 0; i < n; i++) if (ready[i] <= t && (best < 0 || hits[i] > hits[best])) best = i;
            if (best < 0) continue;
            all += hits[best];
            ready[best] = t + every[best];
            open = t + Combat.HURT_TICKS;
        }
        return all * 20 / ticks;
    }

    private static ModuleVariant.Gun plain(ShipPart t) {
        return new ModuleVariant.Gun(t, BeltRules.tool(t));
    }

    static void balance() {
        Map<ShipPart, Integer> opens = new java.util.LinkedHashMap<>(Map.of(ShipPart.PULSE_CANNON, 1, ShipPart.BEAM, 3, ShipPart.SEEKER, 3, ShipPart.PARTICLE_BEAM, 6));
        BeltRules.Tool usual = Combat.turretGun(Modules.get("turret").orElseThrow()).numbers(), heavy = Combat.turretGun(Modules.get("hammerfall_turret_2").orElseThrow()).numbers();
        for (int rank : new int[]{3, 6, 10}) for (ShipClass c : ShipClass.values()) for (boolean shield : new boolean[]{true, false}) {
            List<ModuleVariant.Gun> old = new ArrayList<>();
            for (var e : opens.entrySet()) if (e.getValue() <= rank) old.add(plain(e.getKey()));
            double was = perSecond(old, usual, shield), is = was, two = 0;
            // Its guns share a trigger, so one is held; a launcher and the turrets have their own.
            List<ModuleVariant> open = weapons().stream().filter(v -> v.fired() && rank(v) <= rank && v.shipClass().compareTo(c) <= 0).toList();
            for (ModuleVariant held : open) for (ModuleVariant launcher : open) {
                if (!held.gun().numbers().held() || launcher.gun().tool() != ShipPart.SEEKER) continue;
                double then = Math.max(perSecond(List.of(held.gun(), launcher.gun()), usual, shield), perSecond(List.of(held.gun(), launcher.gun()), heavy, shield));
                is = Math.max(is, then);
                two = Math.max(two, perSecond(List.of(pair(held.gun()), pair(launcher.gun())), usual, shield));
            }
            check("the best belt of class " + c + " at rank " + rank + " on a " + (shield ? "shield" : "hull") + " does " + is + ", at most a quarter more than the best plain one's " + was, is <= was * BELT_MOST);
            check("and with pairs " + two + ", at most twice that", two > is && two <= was * PAIRS_MOST);
        }
        for (ShipClass c : ShipClass.values()) for (ShipPart t : opens.keySet()) {
            List<ModuleVariant> some = weapons().stream().filter(v -> v.fired() && v.shipClass() == c && v.gun().tool() == t && t != ShipPart.SEEKER).toList();
            if (some.size() < 2) continue;
            ModuleVariant far = some.stream().max(java.util.Comparator.comparingDouble(v -> v.gun().numbers().range())).orElseThrow();
            check("the " + far.name() + " reaches farthest of class " + c + " and isn't the hardest", some.stream().anyMatch(v -> perTick(v.gun().numbers()) > perTick(far.gun().numbers())));
        }
        check("no turret does more than the plain one", weapons().stream().filter(v -> !v.fired()).allMatch(v -> perTick(v.gun().numbers()) <= perTick(usual)));
        check("mixed turrets take turns, never inside the time a hit protects", Combat.volleyTicks(30, 1) == 30 && Combat.volleyTicks(30, 2) == 15 && Combat.volleyTicks(30, 4) == Combat.HURT_TICKS);
    }

    /** A ship grows stronger by its parts: in every line of weapons a mark that opens later is stronger, and every rank from 3 opens some. */
    static void ranksOpenStronger() {
        Map<String, List<ModuleVariant>> lines = new java.util.TreeMap<>();
        for (ModuleVariant v : weapons()) if (!v.line().isEmpty()) lines.computeIfAbsent(v.line(), l -> new ArrayList<>()).add(v);
        for (List<ModuleVariant> marks : lines.values()) for (ModuleVariant a : marks) for (ModuleVariant b : marks)
            if (rank(a) < rank(b)) check(b.name() + " opens after " + a.name() + " and is no weaker", strength(b) >= strength(a));
        for (int rank = 3; rank <= dev.primordia.core.voyage.Ranks.MAX; rank++) {
            int r = rank;
            check("rank " + r + " opens a weapon", weapons().stream().anyMatch(v -> rank(v) == r));
        }
    }

    /** Damage a tick, or for a weapon that only stuns, how often it does. */
    private static double strength(ModuleVariant v) {
        BeltRules.Tool t = Combat.turretGun(v).numbers();
        return (t.damage() > 0 ? t.damage() : 1) / t.cooldown();
    }

    /** What a module's items are worth, in iron ingots: as {@code WORTH} in tools/ship-parts/make.py. */
    private static double price(ModuleVariant v) {
        Map<String, Double> worth = Map.of("copper_ingot", 0.4, "iron_block", 9.0, "copper_block", 3.6, "diamond", 12.0, "blaze_rod", 4.0, "ender_pearl", 5.0, "ender_eye", 8.0, "glass", 0.25, "chest", 2.0);
        return v.cost().entrySet().stream().mapToDouble(e -> e.getValue() * worth.getOrDefault(e.getKey().replace("minecraft:", ""), 1.0)).sum();
    }

    private static int rank(ModuleVariant v) {
        return v.needs().stream().mapToInt(n -> n.startsWith("rank") ? Integer.parseInt(n.substring(4)) : 0).max().orElse(0);
    }

    private static ShipLayout swapped(ShipLayout l, ModuleKind k, String id) {
        Placed old = l.of(k).get(0);
        return l.place(new Placed(id, old.x(), old.y(), old.z(), old.turn(), old.flip()));
    }

    /** A module file's text as the content pipeline has it. */
    private static String ownText(String id) {
        try {
            return JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/primordia/ship_modules/" + id + ".json"))).toString();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void models() {
        for (Hull h : Hull.values()) {
            ShipLayout l = ShipLayout.starter(h).with(ShipPart.PULSE_CANNON).with(ShipPart.LIFT_BEAM).with(ShipPart.WARD_SHIELD);
            ShipMesh.Model m = ShipMesh.model(l);
            boolean ground = true;
            for (var f : m.faces()) for (float[] c : f.corners()) ground &= c[1] >= -0.001;
            check(h.id + " stands on the ground", ground && Math.abs(m.faces().stream().flatMap(f -> java.util.Arrays.stream(f.corners())).mapToDouble(c -> c[1]).min().orElse(9)) < 0.01);
            check(h.id + " is made of every material a ship has", java.util.Arrays.stream(ShipMesh.Mat.values()).filter(x -> x != ShipMesh.Mat.WOOD && x != ShipMesh.Mat.CLOTH).allMatch(x -> m.faces().stream().anyMatch(f -> f.box().mat() == x)));
            check(h.id + " shows its tools", !m.tools().isEmpty());
            check(h.id + " has its seats aboard", m.seats().length == h.seats && java.util.Arrays.stream(m.seats()).allMatch(s ->
                    Math.abs(s[0]) <= m.frame().hw() && Math.abs(s[2]) <= m.frame().hl()));
            check(h.id + "'s model is worked out once", ShipMesh.model(l.withName("Other").withPaint(3, 4)) == m);
            check("another layout has another model", ShipMesh.model(l.with(ShipPart.PLATING)) != m);
        }
        check("a turned module faces the way it is turned", ShipMesh.cells(new Placed("wing", 2, 1, 2, 0, false)).stream().anyMatch(b -> b[3] > 2.9f)
                && ShipMesh.cells(new Placed("wing", 2, 1, 2, 0, true)).stream().anyMatch(b -> b[0] < 2.1f));
        ModuleSkin skin = ModuleSkin.current();
        // A ship's blocks are cut from one sheet for each material and side, a pixel a texel; the sheets keep clear of each other.
        record Sheet(Maker.Skin skin, ShipMesh.Mat mat, char side) {}
        java.util.Map<Sheet, int[]> sheets = new java.util.HashMap<>();
        boolean aligned = true;
        for (String id : Modules.BUNDLED) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            Maker.Skin metal = v.skin() != null ? v.skin() : v.maker().isEmpty() ? null : Makers.get(v.maker()).orElseThrow().skin();
            check(id + " has six faces a box", skin.faces(id).size() == v.boxes().size() * 6);
            for (var f : skin.faces(id)) {
                boolean worn = f.box().mat() == ShipMesh.Mat.HULL || f.box().mat() == ShipMesh.Mat.TRIM;
                int[] at = sheets.computeIfAbsent(new Sheet(worn ? null : metal, f.box().mat(), "ud".indexOf(f.side()) >= 0 ? f.side() : 's'), k -> new int[]{f.u(), f.v(), 0, 0, f.u(), f.v(), f.side(), Math.round(f.corners()[0][0]), Math.round(f.corners()[0][2])});
                at[0] = Math.min(at[0], f.u());
                at[1] = Math.min(at[1], f.v());
                at[2] = Math.max(at[2], f.u() + f.w());
                at[3] = Math.max(at[3], f.v() + f.h());
                // Seen from above, two faces a block apart are cut a block apart.
                if (f.side() == 'u' && at[6] == 'u') aligned &= Math.floorMod(f.u() - at[4] - Math.round(f.corners()[0][0]) + at[7], 16) == 0 && Math.floorMod(f.v() - at[5] - Math.round(f.corners()[0][2]) + at[8], 16) == 0;
            }
        }
        check("the blocks' edges meet from one box to the next", aligned);
        boolean[][] used = new boolean[skin.height][ModuleSkin.WIDTH];
        boolean apart = true;
        for (int[] f : sheets.values()) for (int y = f[1]; y < f[3]; y++) for (int x = f[0]; x < f[2]; x++) {
            apart &= !used[y][x];
            used[y][x] = true;
        }
        var dyed = skin.faces("iron_quarters").stream().filter(f -> f.box().mat() == ShipMesh.Mat.HULL).findFirst().orElseThrow().box();
        List<ShipMesh.Face> lit = ShipMesh.model(ShipLayout.decode(MORE_COPIED.get(0)).orElseThrow()).faces();
        check("a ship shades itself: open plates are bright, corners and gaps darker", lit.stream().allMatch(f -> f.open() != null || f.box().mat().lit())
                && lit.stream().anyMatch(f -> f.open() != null && f.open()[0] == 1) && lit.stream().anyMatch(f -> f.open() != null && f.open()[0] < 0.8));
        check("a coat gives a part its colour whatever it is made of, and without one it keeps its maker's", dyed.tone(0xFFFFFF) == 0xFFFFFF
                && dyed.tone(-1) == ModuleSkin.metal("iron_quarters").hull() && dyed.tone(-1) != ModuleSkin.metal(null).hull());
        check("only faces painted alike share a spot on the modules' texture", apart);
        check("the modules' texture fits any graphics card: " + skin.height, skin.height <= 4096);
        int[] paint = skin.paint();
        boolean painted = paint.length == skin.height * ModuleSkin.WIDTH;
        for (int y = 0; y < skin.height; y++) for (int x = 0; x < ModuleSkin.WIDTH; x++) painted &= !used[y][x] || paint[y * ModuleSkin.WIDTH + x] >>> 24 == 0xFF;
        check("every face is painted", painted);
    }

    static void records() {
        ShipLayout scout = DART.with(ShipPart.SPRINT_DRIVE).with(ShipPart.LIGHT_TANK);
        ShipRecord r = ShipRecord.fresh(UUID.randomUUID(), Hull.DART).withFuel(3).withDesign(scout);
        check("a refit to smaller cells lets the extra energy go", r.fuel() == 1 && r.design().equals(scout));
        check("the layout rides through a new body and a beating", r.withBody(UUID.randomUUID()).withCrippled(true).design().equals(scout));
        check("a ship with a hold works a colony route", ShipRules.routeLots(ShipStats.of(DART)) == 1);
        check("a deep hold works it twice over, and a cabin instead not at all", ShipRules.routeLots(ShipStats.of(DART.with(ShipPart.DEEP_HOLD))) == 2
                && ShipRules.routeLots(ShipStats.of(DART.with(ShipPart.CABIN))) == 0);
    }

    private static boolean free(Rooms.Shell r, Rooms.Entry e) {
        return e != null && r.at((int) Math.floor(e.x()), (int) e.y(), (int) Math.floor(e.z())) instanceof Rooms.Piece p && p.open();
    }

    private static boolean near(Rooms.Spot s, Rooms.Entry e, double far) {
        return Math.hypot(s.x() + 0.5 - e.x(), s.z() + 0.5 - e.z()) <= far && s.y() == (int) e.y();
    }

    /** The sky in a ship's windows turns evenly, though the server's messages come every few ticks and some come late. */
    static void track() {
        java.util.Random r = new java.util.Random(5);
        RideRules.Place first = new RideRules.Place(0, 100, 0, 350);
        var t = new dev.primordia.core.voyage.ship.RideTrack(first);
        RideRules.Place from = first, to = first;
        int age = 0, due = RideRules.EVERY;
        double turned = 0, straight = 0, jerk = 0, jerkOld = 0, lastOld = 350, last = 350;
        for (int tick = 1; tick <= 300; tick++) {
            // Turning at 2 degrees a tick; each message is up to two ticks late.
            if (tick >= due + r.nextInt(3)) {
                RideRules.Place next = new RideRules.Place(due, 100, 0, (350 + 2 * due) % 360);
                from = RideRules.between(from, to, age / (double) RideRules.EVERY);
                to = next;
                age = 0;
                t.tell(next);
                due += RideRules.EVERY;
            }
            age++;
            t.tick();
            double old = RideRules.between(from, to, age / (double) RideRules.EVERY).yaw();
            double stepOld = Math.IEEEremainder(old - lastOld, 360), step = Math.IEEEremainder(t.is().yaw() - last, 360);
            if (tick > 60) {
                jerkOld = Math.max(jerkOld, Math.abs(stepOld - straight));
                jerk = Math.max(jerk, Math.abs(step - turned));
            }
            straight = stepOld;
            turned = step;
            lastOld = old;
            last = t.is().yaw();
        }
        check("the view turns evenly: " + jerk + " against " + jerkOld, jerk < jerkOld / 2.5);
        check("and keeps up", Math.abs(t.is().x() - 300) < 14);
        check("between two ticks it is between them", Math.abs(t.place(0.5f).x() - (t.was().x() + t.is().x()) / 2) < 1e-6);
        t.tell(new RideRules.Place(9000, 0, 0, 0));
        check("a jump isn't smoothed", t.place(0).x() == 9000 && t.place(1).x() == 9000);
    }

    /** What is heard, felt and seen inside of the ship's flight. */
    static void ride() {
        steering();
        decks();
        goals();
        firstShip();
        RideRules.Place a = new RideRules.Place(0, 100, 0, 350), b = new RideRules.Place(4, 100, 8, 10), mid = RideRules.between(a, b, 0.5);
        check("half way is half way", mid.x() == 2 && mid.y() == 100 && mid.z() == 4);
        check("and turns the short way round", Math.abs(mid.yaw() - 360) < 1e-3);
        check("it never runs past the end", RideRules.between(a, b, 1.7).equals(b) && RideRules.between(a, b, -1).x() == 0);
        check("a ship that goes straight on is level", RideRules.lean(0, 0, 1).equals(RideRules.Lean.NONE));
        check("one that climbs has its nose up", RideRules.lean(0, 0.5, 1).nose() > 3 && RideRules.lean(0, -0.5, 1).nose() < -3);
        check("a turn to the right dips the right side", RideRules.lean(3, 0, 1).bank() > 3 && RideRules.lean(-3, 0, 1).bank() < -3);
        check("never far", Math.abs(RideRules.lean(180, 9, 0).nose()) <= 12 && Math.abs(RideRules.lean(180, 9, 0).bank()) <= 14);
        check("it gets there bit by bit", RideRules.Lean.NONE.toward(new RideRules.Lean(10, -10), 0.5).equals(new RideRules.Lean(5, -5)));
        check("a jump isn't smoothed", RideRules.between(a, new RideRules.Place(0, 100, 5000, 0), 0.1).z() == 5000);
        track();
        double loud = -1, high = -1;
        for (double t = 0; t <= 1.5; t += 0.05) {
            check("engines are heard, and more so the harder they push: " + t, RideRules.hum(t) >= loud && RideRules.hum(t) > 0 && RideRules.hum(t) <= 1);
            check("and higher: " + t, RideRules.pitch(t, false, 0) >= high && RideRules.pitch(t, true, 1) <= 2 && RideRules.pitch(t, false, 0) >= 0.5);
            loud = RideRules.hum(t);
            high = RideRules.pitch(t, false, 0);
        }
        check("no wind in space, nor standing", RideRules.wind(40, false) == 0 && RideRules.wind(0, true) == 0 && RideRules.wind(40, true) > 0.5);
        check("a parked ship is still", RideRules.rumble(false, 0, 0) == 0 && RideRules.rumble(true, 0, 0) == 0);
        check("a warp shakes more as it charges, and more than a boost", RideRules.rumble(false, 0, 1) > RideRules.rumble(false, 0, 0.2) && RideRules.rumble(false, 0, 1) > RideRules.rumble(true, 1, 0) && RideRules.rumble(true, 1, 0) > 0);
        check("a bigger hit is felt harder", RideRules.jolt(0) == 0 && RideRules.jolt(0.02) > 0.2 && RideRules.jolt(0.2) > RideRules.jolt(0.02) && RideRules.jolt(1) == 1);
        check("flying itself never shakes as hard as a hit", RideRules.rumble(true, 1, 1) <= RideRules.jolt(0.001));
        double most = 0;
        for (double t = -2; t < 20; t += 0.25) most = Math.max(most, RideRules.dark(t, 1));
        check("lamps blink and come back", most > 0.3 && most <= 0.5 && RideRules.dark(RideRules.FLICKER, 1) == 0 && RideRules.dark(3, 0) == 0);
        check("a door goes dark and clears", RideRules.shade(0, -1) == 0 && RideRules.shade(RideRules.FADE, -1) == 1 && RideRules.shade(100, -1) == 1
                && RideRules.shade(100, 0) == 1 && RideRules.shade(100, RideRules.FADE) == 0 && RideRules.shade(3, -1) == 0.5);
    }

    /** The land seen from a ship: tiles all round it, sent whole and small, within what it may cost. */
    static void land() {
        for (double[] at : new double[][]{{0, 0}, {-1031.5, 77}, {29_000_000, -29_000_000}}) {
            List<Land.Spot> round = Land.round(at[0], at[1]);
            check("every tile once", round.size() == Land.RINGS * Land.ACROSS * Land.ACROSS && new HashSet<>(round).size() == round.size());
            for (int ring = 0; ring < Land.RINGS; ring++) {
                int r = ring, reach = Land.wide(ring) * 5 / 2;
                check("ring " + ring + " reaches as far each way", round.stream().filter(s -> s.ring() == r).allMatch(s -> s.near(at[0], at[1], 0))
                        && covers(round, r, at[0] - reach, at[1] - reach) && covers(round, r, at[0] + reach, at[1] + reach));
            }
            check("the nearest first", round.get(0).ring() == 0 && Math.abs(round.get(0).x0() + Land.wide(0) / 2.0 - at[0]) <= Land.wide(0) && round.get(round.size() - 1).ring() == Land.RINGS - 1);
        }
        check("the haze hides where it ends", Land.END <= Land.wide(Land.RINGS - 1) * 5 / 2f && Land.HAZE < Land.END);

        Random rnd = new Random(5);
        int[] high = new int[Land.ALL], water = new int[Land.ALL], tall = new int[Land.ALL];
        Land.Look[] look = new Land.Look[Land.ALL], leaf = new Land.Look[Land.ALL];
        for (int i = 0; i < Land.ALL; i++) {
            high[i] = rnd.nextInt(5) == 0 ? Land.NOTHING : rnd.nextInt(384) - 64;
            water[i] = rnd.nextInt(3) == 0 ? Land.NOTHING : rnd.nextInt(384) - 64;
            look[i] = new Land.Look(rnd.nextInt(60_000), rnd.nextInt(60_000), rnd.nextInt(60_000), rnd.nextInt(300), rnd.nextInt(0x1000000), rnd.nextInt(0x1000000));
            tall[i] = rnd.nextInt(Land.MOST_TALL + 1);
            leaf[i] = look[rnd.nextInt(i + 1)];
        }
        Land.Tile there = Land.Tile.of(high, water, look, tall, leaf);
        byte[] worst = there.encode();
        Land.Tile back = Land.Tile.decode(worst);
        check("a tile comes back whole", Arrays.equals(back.high(), high) && Arrays.equals(back.water(), water) && Arrays.equals(back.look(), there.look())
                && Arrays.equals(back.tall(), there.tall()) && Arrays.equals(back.leaf(), there.leaf()) && back.looks().equals(there.looks()));
        check("and the worst of them fits in a message and in a second's share: " + worst.length, worst.length <= 4096 && worst.length < Land.BYTES);
        check("the open sea is next to nothing", landTile((x, z) -> 40, 63, 0).encode().length < 330);
        int refused = 0;
        for (int i = 0; i < 300; i++) {
            byte[] bad = i < 100 ? Arrays.copyOf(worst, rnd.nextInt(worst.length)) : new byte[rnd.nextInt(600)];
            if (i >= 100) rnd.nextBytes(bad);
            try {
                Land.Tile.decode(bad);
            } catch (IllegalArgumentException e) {
                refused++;
            }
        }
        check("half a tile or noise is refused, and nothing worse: " + refused, refused >= 295);

        // What it may cost: bytes for each player, and the server's time.
        Land.Purse purse = new Land.Purse(Land.BYTES);
        int[] sent = new int[400];
        for (int tick = 0; tick < sent.length; tick++) {
            purse.tick();
            while (purse.spend(300 + rnd.nextInt(2000))) sent[tick] += 300;
        }
        for (int i = 0; i + 20 <= sent.length; i++) {
            int second = 0;
            for (int k = i; k < i + 20; k++) second += sent[k];
            check("a second's worth at most, but for what was saved up", second <= Land.BYTES * 2);
        }
        Land.Purse slow = new Land.Purse(Land.BYTES);
        int all = 0;
        for (int tick = 0; tick < 2000; tick++) {
            slow.tick();
            while (slow.spend(700)) all += 700;
        }
        check("and no more than its share in the long run: " + all, all <= Land.BYTES * 101 && all > Land.BYTES * 95);
        long[] now = {0};
        Land.Turn turn = new Land.Turn(Land.NANOS, () -> now[0]);
        for (int tick = 0; tick < 5; tick++) {
            now[0] += 50_000_000;
            turn.begin();
            long began = now[0];
            while (turn.more()) now[0] += 90_000;
            check("the server's time runs out, give or take one tile", now[0] - began >= Land.NANOS && now[0] - began < Land.NANOS + 90_000);
        }

        // An eye in the rooms looks out from the same place on the hull.
        ShipLayout ship = ShipLayout.starter(Hull.DART);
        for (Placed p : ship.modules()) for (Placed q : ship.modules()) {
            double[] at = Land.Frame.of(p, ShipMesh.middle(ship, p)).at((q.x() - Rooms.CELL_X) * Rooms.ACROSS + 3, q.y() * Rooms.UP + 2.5, (q.z() - Rooms.CELL_Z) * Rooms.ACROSS + 3), is = ShipMesh.middle(ship, q);
            check("the middle of a room is the middle of its module", Math.abs(at[0] - is[0]) + Math.abs(at[1] - is[1]) + Math.abs(at[2] - is[2]) < 1e-4);
        }
    }

    /** A tile of the innermost ring at the middle of the world, with a sea and a tree on every so many samples. */
    private static Land.Tile landTile(java.util.function.IntBinaryOperator ground, int sea, int trees) {
        Land.Look grass = new Land.Look(1, 2, 3, 0, -1, -1), wet = new Land.Look(4, 4, 4, 0, -1, -1), leaves = new Land.Look(5, 6, 5, 0, -1, -1);
        int[] high = new int[Land.ALL], water = new int[Land.ALL], tall = new int[Land.ALL];
        Land.Look[] look = new Land.Look[Land.ALL], leaf = new Land.Look[Land.ALL];
        for (int n = 0; n < Land.ALL; n++) {
            high[n] = ground.applyAsInt(n % Land.POINTS * Land.STEP, n / Land.POINTS * Land.STEP);
            boolean sunk = high[n] < sea;
            water[n] = sunk ? sea : Land.NOTHING;
            look[n] = sunk ? wet : grass;
            if (trees > 0 && n % trees == 0 && !sunk) {
                tall[n] = 7;
                leaf[n] = leaves;
            }
        }
        return Land.Tile.of(high, water, look, tall, leaf);
    }

    /** Far land is made of blocks again: whole steps, level water, and no hole between two columns. */
    static void landShape() {
        java.util.function.IntBinaryOperator hills = (x, z) -> (int) (66 + 14 * Math.sin(x / 11.0) * Math.cos(z / 17.0));
        Land.Tile tile = landTile(hills, 63, 5);
        for (int ring = 0; ring < Land.RINGS; ring++) {
            Land.Spot at = new Land.Spot(ring, 0, 0);
            int wide = LandShape.wide(ring), n = Land.SIDE * LandShape.split(ring);
            int[] top = new int[n * n], covered = new int[n * n];
            int[] faces = {0, 0, 0};
            java.util.Map<LandShape.Way, java.util.BitSet> walls = new java.util.EnumMap<>(LandShape.Way.class);
            for (LandShape.Way way : LandShape.Way.values()) walls.put(way, new java.util.BitSet());
            boolean[] ok = {true, true};
            LandShape.of(at, tile, (i, k) -> 0, (way, part, look, x0, y0, z0, x1, y1, z1) -> {
                faces[0]++;
                if (part == LandShape.Part.LEAVES || part == LandShape.Part.TRUNK) {
                    faces[2]++;
                    return;
                }
                boolean sea = part == LandShape.Part.WATER;
                if (sea && Math.abs(y1 - (63 - LandShape.DIP)) > 1e-4) ok[0] = false;
                if (!sea && (y0 != Math.rint(y0) || y1 != Math.rint(y1))) ok[1] = false;
                int from = (int) x0 / wide, back = (int) z0 / wide, to = (int) x1 / wide, front = (int) z1 / wide;
                if (way == LandShape.Way.UP) for (int k = back; k < front; k++) for (int i = from; i < to; i++) {
                    covered[k * n + i]++;
                    top[k * n + i] = sea ? 63 : (int) y1;
                }
                else for (int k = back; k < Math.max(front, back + 1); k++) for (int i = from; i < Math.max(to, from + 1); i++)
                    for (int y = (int) Math.floor(y0); y < Math.ceil(y1); y++) walls.get(way).set((k * (n + 1) + i) * 512 + y + 100);
            });
            check("ring " + ring + ": water is level, and ground stands in whole blocks", ok[0] && ok[1]);
            check("ring " + ring + ": every column has one top", Arrays.stream(covered).allMatch(c -> c == 1));
            check("ring " + ring + ": trees stand on it", faces[2] > 20);
            check("ring " + ring + ": far fewer faces than columns have: " + faces[0], faces[0] < n * n * 1.6);
            int shore = 0;
            for (int n1 = 0; n1 < top.length; n1++) if (top[n1] < 63) shore++;
            check("ring " + ring + ": no ground lies below the sea's level beside it: " + shore, shore == 0);
            int holes = 0;
            for (int k = 0; k < n; k++) for (int i = 1; i < n; i++) {
                int a = top[k * n + i - 1], b = top[k * n + i];
                for (int y = Math.min(a, b); y < Math.max(a, b); y++) if (!walls.get(a > b ? LandShape.Way.EAST : LandShape.Way.WEST).get((k * (n + 1) + i) * 512 + y + 100)) holes++;
                a = top[(i - 1) * n + k];
                b = top[i * n + k];
                for (int y = Math.min(a, b); y < Math.max(a, b); y++) if (!walls.get(a > b ? LandShape.Way.SOUTH : LandShape.Way.NORTH).get((i * (n + 1) + k) * 512 + y + 100)) holes++;
            }
            check("ring " + ring + ": no hole between two columns: " + holes, holes == 0);
        }
        // The nearest ring has the ground exactly where it was sampled, and nothing where a finer tile or a chunk is.
        int[] off = {0, 0};
        LandShape.of(new Land.Spot(0, 0, 0), landTile(hills, 0, 0), (i, k) -> i < 8 ? 1 : 0, (way, part, look, x0, y0, z0, x1, y1, z1) -> {
            if (x1 < 32) off[0]++;
            if (way != LandShape.Way.UP) return;
            for (int z = (int) z0; z < z1; z++) for (int x = (int) x0; x < x1; x++) if (x % 4 == 0 && z % 4 == 0 && y1 != hills.applyAsInt(x, z)) off[1]++;
        });
        check("nothing is drawn where something finer is: " + off[0], off[0] == 0);
        check("the ground is where it was sampled: " + off[1], off[1] == 0);
        // A spring on a slope is not a sheet of water in the air.
        Land.Look grass = new Land.Look(1, 2, 3, 0, -1, -1), wet = new Land.Look(4, 4, 4, 0, -1, -1);
        int[] high = new int[Land.ALL], water = new int[Land.ALL], hung = {0};
        Land.Look[] look = new Land.Look[Land.ALL];
        for (int n = 0; n < Land.ALL; n++) {
            high[n] = 100 - n % Land.POINTS * 3;
            water[n] = n == 5 * Land.POINTS + 5 ? high[n] + 1 : Land.NOTHING;
            look[n] = n == 5 * Land.POINTS + 5 ? wet : grass;
        }
        LandShape.of(new Land.Spot(1, 0, 0), Land.Tile.of(high, water, look, new int[Land.ALL], new Land.Look[Land.ALL]), (i, k) -> 0, (way, part, l, x0, y0, z0, x1, y1, z1) -> {
            if (part == LandShape.Part.WATER) hung[0]++;
        });
        check("no water hangs in the air: " + hung[0], hung[0] == 0);
    }

    private static boolean covers(List<Land.Spot> round, int ring, double x, double z) {
        return round.stream().anyMatch(s -> s.ring() == ring && x >= s.x0() && x <= s.x0() + Land.wide(ring) && z >= s.z0() && z <= s.z0() + Land.wide(ring));
    }

    /** Plots are numbered one way and far apart, and the rooms of every ship are whole: nothing leaks and all can be walked to. */
    /** Where furniture goes in a refit: every place in a room is the same place again, however the room is turned. */
    static void shipmates() {
        var few = java.util.Arrays.asList(dev.primordia.core.voyage.ship.Comfort.Kind.values()).subList(0, 2);
        check("comfort by kinds", dev.primordia.core.voyage.ship.Comfort.level(2) == 0 && dev.primordia.core.voyage.ship.Comfort.level(3) == 1 && dev.primordia.core.voyage.ship.Comfort.level(6) == 2
                && dev.primordia.core.voyage.ship.Comfort.level(dev.primordia.core.voyage.ship.Comfort.Kind.values().length) == 3 && dev.primordia.core.voyage.ship.Comfort.heals(0) == 1 && dev.primordia.core.voyage.ship.Comfort.hungers(0) == 1);
        check("what is missing is suggested", dev.primordia.core.voyage.ship.Comfort.missing(few, 1).equals(List.of(dev.primordia.core.voyage.ship.Comfort.Kind.values()[2])));
        check("two, four and six by class, one to a bunk", CrewWork.places(ShipClass.A, 2) == 2 && CrewWork.places(ShipClass.A, 6) == 2 && CrewWork.places(ShipClass.B, 6) == 4
                && CrewWork.places(ShipClass.C, 6) == 6 && CrewWork.places(ShipClass.C, 2) == 2 && CrewWork.places(ShipClass.C, 0) == 0);
        check("jobs by what the ship has", CrewWork.open(List.of(), 0).equals(List.of(CrewWork.Job.ENGINEER, CrewWork.Job.LOADER, CrewWork.Job.LOOKOUT))
                && CrewWork.open(List.of(RoomKind.GALLEY, RoomKind.SICK_BAY), 1).size() == CrewWork.Job.values().length);
        java.util.Map<String, dev.primordia.core.nest.NestRoles.Rating> r = new java.util.HashMap<>();
        for (String role : dev.primordia.core.nest.NestRoles.ALL) r.put(role, new dev.primordia.core.nest.NestRoles.Rating(role, 0.6, 1));
        r.put(dev.primordia.core.sim.Roles.HUNTER, new dev.primordia.core.nest.NestRoles.Rating(dev.primordia.core.sim.Roles.HUNTER, 1, 3));
        r.put(dev.primordia.core.sim.Roles.BUILDER, new dev.primordia.core.nest.NestRoles.Rating(dev.primordia.core.sim.Roles.BUILDER, 1, 0));
        List<CrewWork.Job> all = List.of(CrewWork.Job.values());
        check("the better of a guard and a hunter is the gunner's", CrewWork.pips(CrewWork.Job.GUNNER, r) == 3 && CrewWork.best(all, r).orElseThrow() == CrewWork.Job.GUNNER);
        check("what its body can't do is never offered", CrewWork.pips(CrewWork.Job.ENGINEER, r) == 0);
        java.util.Optional<CrewWork.Job> none0 = java.util.Optional.empty(), cook = java.util.Optional.of(CrewWork.Job.COOK), engineer = java.util.Optional.of(CrewWork.Job.ENGINEER), medic = java.util.Optional.of(CrewWork.Job.MEDIC);
        List<CrewWork.Hand> crew = List.of(new CrewWork.Hand("a", cook, r), new CrewWork.Hand("b", medic, r), new CrewWork.Hand("c", engineer, r), new CrewWork.Hand("d", none0, r));
        check("a job changes hands", CrewWork.change(crew, 4, CrewWork.Job.COOK, "b") == CrewWork.Change.SWAPS && CrewWork.change(crew, 4, CrewWork.Job.COOK, "c") == CrewWork.Change.RESTS
                && CrewWork.change(crew, 4, CrewWork.Job.COOK, "d") == CrewWork.Change.RESTS && CrewWork.change(crew, 4, CrewWork.Job.LOADER, "d") == CrewWork.Change.TAKES
                && CrewWork.change(crew, 4, CrewWork.Job.LOADER, "a") == CrewWork.Change.MOVES);
        check("one from ashore needs a bunk", CrewWork.change(crew, 4, CrewWork.Job.COOK, "z") == CrewWork.Change.REPLACES && CrewWork.change(crew, 4, CrewWork.Job.LOADER, "z") == CrewWork.Change.FULL
                && CrewWork.change(crew, 6, CrewWork.Job.COOK, "z") == CrewWork.Change.COMES_RESTS && CrewWork.change(crew, 6, CrewWork.Job.LOADER, "z") == CrewWork.Change.COMES);
        check("a leader keeps a hungry crew at it, and drills one that has eaten", CrewWork.works(3, false, 99) == 1 && CrewWork.works(3, false, 100) == 2 && CrewWork.works(1, false, 300) == 1
                && CrewWork.works(2, true, 199) == 2 && CrewWork.works(2, true, 200) == 3 && CrewWork.works(3, true, 300) == 3 && CrewWork.works(0, true, 300) == 0 && CrewWork.works(2, false, 200) == 1);
        check("hungry is one pip, never none", CrewWork.works(3, false) == 1 && CrewWork.works(3, true) == 3 && CrewWork.works(0, false) == 0);
        boolean more = true, none = CrewWork.mends(0) == 0 && CrewWork.volley(0) == 1 && CrewWork.carries(0) == 0 && CrewWork.fills(0) == 0 && CrewWork.sees(0) == 1 && CrewWork.calls(0) == 0 && CrewWork.heals(0) == 1;
        for (int p = 1; p < 3; p++) more &= CrewWork.mends(p + 1) > CrewWork.mends(p) && CrewWork.volley(p + 1) < CrewWork.volley(p) && CrewWork.carries(p + 1) > CrewWork.carries(p)
                && CrewWork.fills(p + 1) > CrewWork.fills(p) && CrewWork.sees(p + 1) > CrewWork.sees(p) && CrewWork.calls(p + 1) > CrewWork.calls(p) && CrewWork.heals(p + 1) > CrewWork.heals(p);
        check("nobody changes nothing, and every pip helps", none && more);
        check("the best gunner fires as fast as a player, and a player at the engines mends faster than any creature", CrewWork.volley(3) == 1 && CrewWork.mends(3) < Combat.STATION_MENDS * 20 - 20);
        check("the day aboard", CrewWork.hour(0) == CrewWork.Hour.EAT && CrewWork.hour(6000) == CrewWork.Hour.WORK && CrewWork.hour(12500) == CrewWork.Hour.REST && CrewWork.hour(18000) == CrewWork.Hour.SLEEP
                && CrewWork.hour(23900) == CrewWork.Hour.EAT && CrewWork.hour(24000L * 7 + 6000) == CrewWork.Hour.WORK);
        boolean cleared = true;
        for (long t = 24000L * 3; t < 24000L * 4; t += 250) {
            long until = CrewWork.morning(t);
            cleared &= until > t && until - t <= 24000 && CrewWork.hour(until) == CrewWork.Hour.EAT && CrewWork.hour(until - 1) == CrewWork.Hour.SLEEP
                    && CrewWork.laid(until, t) && CrewWork.laid(until, until - 1) && !CrewWork.laid(until, until) && !CrewWork.laid(until, t - 24000 * 2);
        }
        check("what a meal left stands till the next breakfast, and never longer than a day", cleared && !CrewWork.laid(0, 6000));
        // Everywhere a player can stand in a ship, a shipmate can walk to: every job, bunk and stove of every starter with rooms to live in.
        for (Hull h : Hull.values()) {
            ShipLayout l = ShipLayout.starter(h);
            for (String room : List.of("quarters", "dome_galley", "sick_bay", "iron_engine_room", "chart_room", "gunnery", "greenhouse")) l = withRoom(l, room);
            Rooms.Shell shell = Rooms.of(l);
            if (shell.entry() == null) continue;
            Rooms.Spot door = new Rooms.Spot((int) Math.floor(shell.entry().x()), (int) Math.floor(shell.entry().y()), (int) Math.floor(shell.entry().z()));
            var reach = CrewPaths.from(shell, door, s -> true);
            List<String> far = new java.util.ArrayList<>();
            for (Rooms.Piece p : List.of(Rooms.Piece.HELM, Rooms.Piece.CONSOLE, Rooms.Piece.BAY, Rooms.Piece.STOVE, Rooms.Piece.BUNK, Rooms.Piece.MEDIC, Rooms.Piece.ENGINE_BOARD, Rooms.Piece.CHART_TABLE, Rooms.Piece.GUN_DESK, Rooms.Piece.NEST))
                for (Rooms.Spot s : shell.all(p)) {
                    var by = CrewPaths.beside(shell, reach.keySet(), s, List.of());
                    if (by.isEmpty() || Math.abs(by.get().x() - s.x()) + Math.abs(by.get().z() - s.z()) > 3 || Math.abs(by.get().y() - s.y()) > 3) far.add(p + " " + s + " from " + by);
                }
            check("a shipmate gets to every station of a " + h + ": " + far, far.isEmpty() && reach.size() > 20);
            boolean steps = true;
            for (Rooms.Spot s : reach.keySet()) {
                Rooms.Spot was = door;
                for (Rooms.Spot n : CrewPaths.way(reach, s)) {
                    steps &= Math.abs(n.x() - was.x()) + Math.abs(n.z() - was.z()) <= 1 && Math.abs(n.y() - was.y()) <= 1 && CrewPaths.stands(shell, n, x -> true);
                    was = n;
                }
                steps &= was.equals(s);
            }
            check("one step at a time, never through a wall, in a " + h, steps);
            // The view of the crew screen: inside the rooms, with the whole crew or whoever works in plain sight.
            List<Rooms.Spot> floor = reach.keySet().stream().filter(s -> CrewPaths.floor(shell, s)).sorted(CrewPaths.ORDER).toList();
            dev.primordia.core.voyage.ship.CrewShots.Sight sight = (a, b) -> {
                for (int i = 0; i <= 60; i++) {
                    Rooms.Piece in = shell.pieces().get(new Rooms.Spot((int) Math.floor(a[0] + (b[0] - a[0]) * i / 60), (int) Math.floor(a[1] + (b[1] - a[1]) * i / 60), (int) Math.floor(a[2] + (b[2] - a[2]) * i / 60)));
                    if (in != Rooms.Piece.FREE && in != Rooms.Piece.LADDER) return false;
                }
                return true;
            };
            // The cooking screen: every dish in sight, from a place somebody could stand.
            for (Rooms.Spot stove : shell.all(Rooms.Piece.STOVE)) {
                var larder = dev.primordia.core.voyage.ship.MealShots.beside(stove, shell.all(Rooms.Piece.LARDER));
                var look = dev.primordia.core.voyage.ship.MealShots.look(floor, stove, larder.orElse(null), 5, sight);
                check("the stove of a " + h + " is seen with every dish" + (larder.isPresent() ? ", beside its Larder: " : ": ") + look, look.isPresent() && look.get().dishes().size() == 5
                        && look.get().dishes().stream().allMatch(d -> sight.clear(look.get().eye(), new double[]{d[0], stove.y() + 1.15, d[2]})));
            }
            int many = CrewWork.most(l.shipClass());
            var group = dev.primordia.core.voyage.ship.CrewShots.gather(floor, shell.all(Rooms.Piece.TABLE)).flatMap(m -> dev.primordia.core.voyage.ship.CrewShots.group(floor, m, many, null, dev.primordia.core.voyage.ship.CrewShots.side(4 / 3.0), sight));
            check("the whole crew of a " + h + " is in one picture: " + group.map(g -> g.stands().size()) + " of " + many, group.isPresent() && group.get().stands().size() == many);
            for (CrewWork.Job j : CrewWork.Job.values()) {
                var piece = CrewPaths.station(shell, j);
                if (piece.isEmpty()) continue;
                var work = CrewPaths.beside(shell, floor, piece.get(), List.of()).flatMap(at0 -> dev.primordia.core.voyage.ship.CrewShots.work(floor, at0, piece.get(), sight));
                check("the " + j + " of a " + h + " is seen at work", work.isPresent());
            }
        }
    }

    static void furniture() {
        for (int turn = 0; turn < 4; turn++) for (boolean flip : new boolean[]{false, true}) {
            Placed p = new Placed("galley", 3, 1, 5, turn, flip), q = new Placed("dome_galley", 3, 1, 5, turn, flip);
            boolean back = true, near = true;
            for (int x = 0; x <= Rooms.ACROSS; x++) for (int z = 0; z <= Rooms.ACROSS; z++) {
                Rooms.Spot s = new Rooms.Spot(x, 2, z);
                back &= Moves.local(p, Moves.placed(p, s)).equals(s) && Moves.local(q, Moves.placed(q, s)).equals(s);
                Rooms.Spot low = Moves.placed(new Placed("dome_galley", Rooms.CELL_X, 0, Rooms.CELL_Z, turn, flip), s);
                near &= low.x() >= 0 && low.x() <= Rooms.ACROSS && low.z() >= 0 && low.z() <= Rooms.ACROSS && low.y() == 2;
            }
            check("there and back, turned " + turn + (flip ? " and flipped" : ""), back && near);
            // A maker's own room turns with its module, and what is in its file is where the moves say.
            boolean same = true;
            for (String own : List.of("dome_berth", "dome_galley", "iron_galley")) {
                Placed o = new Placed(own, 3, 1, 5, turn, flip);
                for (var f : o.variant().orElseThrow().fit()) same &= f.in(o).equals(Moves.placed(o, new Rooms.Spot(f.x(), f.y(), f.z())));
            }
            check("a maker's room and its furniture turn alike, turned " + turn + (flip ? " and flipped" : ""), same);
            check("a plain room is only carried", Moves.placed(p, new Rooms.Spot(1, 1, 2)).equals(Moves.placed(new Placed("galley", 3, 1, 5), new Rooms.Spot(1, 1, 2))));
        }
        ShipLayout dart = ShipLayout.starter(Hull.DART), home = withRoom(withRoom(dart, "galley"), "quarters");
        check("a ship that stays as it is keeps every room", Moves.of(home, home).entrySet().stream().allMatch(e -> e.getKey().equals(e.getValue())) && Moves.of(home, home).size() == Rooms.walked(home, false).size());
        ShipLayout trussed = new ShipLayout("Trussed", dart.modules().stream().filter(m -> !m.id().equals("cockpit")).toList(), dart.belt(), ShipLayout.STOCK, ShipLayout.STOCK)
                .place(new Placed("truss", 2, 1, 4)).place(new Placed("cockpit", 2, 1, 5));
        check("a passage stays too, for things stand in it", Moves.of(trussed, trussed.withName("Again")).keySet().stream().anyMatch(p -> p.id().equals("truss")));
        check("a room that goes has no place", Moves.of(home, dart).keySet().stream().noneMatch(p -> p.id().equals("galley")));
        for (ShipLayout l : List.of(dart, home, ShipLayout.starter(Hull.HAULER))) {
            Rooms.Shell shell = Rooms.of(l);
            List<Rooms.Spot> nooks = Moves.nooks(shell);
            check("a crate has a floor to stand on in " + l.name(), !nooks.isEmpty() && nooks.stream().allMatch(s -> shell.pieces().get(s) == Rooms.Piece.FREE
                    && (Math.abs(s.y() - shell.entry().y()) > 1 || Math.hypot(s.x() + 0.5 - shell.entry().x(), s.z() + 0.5 - shell.entry().z()) >= 2.4)));
        }
    }

    static void rooms() {
        Set<Rooms.Corner> seen = new HashSet<>();
        for (int plot : new int[]{1, 2, 999, 1000, 1001, 2500, 1_000_000}) {
            Rooms.Corner c = Rooms.corner(plot);
            check("plot " + plot + " is its own", seen.add(c));
            for (int d : new int[]{0, Rooms.LOW_X, Rooms.LOW_Z, Rooms.LONG, -400, 400}) check("near plot " + plot + " is plot " + plot, Rooms.plotAt(c.x() + d, c.z() - d) == plot);
        }
        check("nowhere is no plot", Rooms.plotAt(-600, 0) == 0 && Rooms.plotAt(0, -600) == 0 && Rooms.plotAt(1000 * Rooms.APART, 0) == 0);
        List<ShipLayout> ships = new java.util.ArrayList<>();
        for (Hull h : Hull.values()) ships.add(ShipLayout.starter(h));
        for (String m : dev.primordia.core.voyage.ship.Makers.ids()) for (int seed = 0; seed < 8; seed++)
            if (dev.primordia.core.voyage.ship.Makers.get(m).orElseThrow().sold()) ships.addAll(dev.primordia.core.voyage.ship.Yards.offers(seed, "e" + seed, m, 0x336699));
        ShipLayout collared = ShipLayout.starter(Hull.DART).withName("Collared");
        ships.add(collared);
        // A cockpit at the end of a truss, and a cabin over a tank: ships whose rooms only meet through other parts.
        ShipLayout dart0 = ShipLayout.starter(Hull.DART);
        ShipLayout apart = new ShipLayout("Apart", dart0.modules().stream().filter(m -> !m.id().equals("cockpit")).toList(), dart0.belt(), ShipLayout.STOCK, ShipLayout.STOCK)
                .place(new Placed("truss", 2, 1, 4)).place(new Placed("truss", 2, 1, 5)).place(new Placed("cockpit", 2, 1, 6));
        ships.add(apart);
        ShipLayout over = dart0.withName("Over").place(new Placed("truss", 2, 2, 3)).place(new Placed("cabin", 2, 3, 3));
        ships.add(over);
        // Every room of the Live aboard list, on each starter: their pieces must leave every place walkable.
        for (Hull h : Hull.values()) {
            ShipLayout home = ShipLayout.starter(h).withName(h + " home");
            for (String id : List.of("quarters", "galley", "bunk_room", "bunk_room", "workshop")) home = withRoom(home, id);
            ships.add(home);
        }
        check("a cockpit past a truss has its room, and two passages", Rooms.of(apart).rooms() == Rooms.of(dart0).rooms() + 2 && Rooms.of(apart).posts().helm() != null);
        check("a cabin over a truss is climbed to", Rooms.of(over).rooms() == Rooms.of(dart0).rooms() + 2);
        check("a truss that leads nowhere is no passage", Rooms.of(dart0.place(new Placed("truss", 2, 2, 3))).rooms() == Rooms.of(dart0).rooms());
        ships.forEach(ShipyardTests::wholeInside);
        Rooms.Shell c = Rooms.of(collared);
        check("a collar has a hatch, and you come in beside it", c.pieces().containsValue(Rooms.Piece.HATCH) && c.at((int) Math.floor(c.hatch().x()), (int) c.hatch().y(), (int) Math.floor(c.hatch().z())) == Rooms.Piece.FREE);
        ShipLayout bare = without(ShipLayout.starter(Hull.DART), ModuleKind.COLLAR);
        check("no collar, no hatch", Rooms.of(bare).hatch() == null);
        check("one past an engine has a passage to it", Rooms.of(bare.place(new Placed("docking_collar", 1, 2, 1))).hatch() != null);
        check("nor with one that nothing joins", Rooms.of(bare.place(new Placed("docking_collar", 0, 4, 0))).hatch() == null);
        double[][] mouth = dev.primordia.core.voyage.ShipMesh.collar(collared).orElseThrow();
        check("the collar opens to the side", Math.abs(mouth[1][0]) > Math.abs(mouth[0][0]) && mouth[0][1] == mouth[1][1] && mouth[0][2] == mouth[1][2]);
        check("no door, no inside", Rooms.of(ShipLayout.empty("x")).none());
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        var door = dart.of(ModuleKind.BAY_DOOR).get(0);
        float[] o = dev.primordia.core.voyage.ShipMesh.model(dart).origin();
        double cell = ShipLayout.ACROSS, x = o[0] / 16 + (door.x() + 0.5) * cell, y = o[1] / 16 + (door.y() + 0.5) * ShipLayout.UP, z = o[2] / 16 + (door.z() + 0.5) * cell;
        check("the bay door is seen from its own side", ShipBody.seen(dart, x + (x < 0 ? -5 : 5), y, z, x, y, z).equals(java.util.Optional.of(door)));
        check("and nothing past the ship", ShipBody.seen(dart, 0, 30, 0, 0, 40, 0).isEmpty());
    }

    /** Nothing leaks out of a ship's rooms, all of them can be walked to, and those who work in them are seen where they do. */
    private static void wholeInside(ShipLayout s) {
        Rooms.Shell r = Rooms.of(s);
        if (Boolean.getBoolean("rooms")) System.out.println(s.name() + " " + r.rooms() + " rooms of " + s.modules().size() + " " + s.encode());
        check(s.name() + ": the same ship has the same inside", r.equals(Rooms.of(ShipLayout.decode(s.encode()).orElseThrow())));
        check(s.name() + ": it has rooms", !r.none() && r.rooms() >= 1);
        if (r.pieces().containsValue(Rooms.Piece.HELM)) {
            check(s.name() + ": the pilot is seen at the helm", free(r, r.posts().helm()) && r.pieces().entrySet().stream().anyMatch(x -> x.getValue() == Rooms.Piece.HELM && near(x.getKey(), r.posts().helm(), 1.1)));
            check(s.name() + ": and the others beside them", r.posts().beside().size() >= 1 && r.posts().beside().stream().allMatch(b -> free(r, b)));
            check(s.name() + ": the pilot has a seat, that looks at the helm", r.pieces().entrySet().stream().filter(x -> x.getValue() == Rooms.Piece.SEAT).allMatch(x -> {
                dev.primordia.core.voyage.ship.Side to = r.facing().get(x.getKey());
                Rooms.Piece before = r.at(x.getKey().x() + to.x, x.getKey().y(), x.getKey().z() + to.z);
                return before == Rooms.Piece.HELM || before == Rooms.Piece.DASH || before == Rooms.Piece.CONSOLE || s.modules().stream().anyMatch(m -> !m.variant().orElseThrow().fit().isEmpty());
            }) && r.pieces().containsValue(Rooms.Piece.SEAT));
            check(s.name() + ": the smallest body sees out", r.pieces().entrySet().stream().anyMatch(x -> x.getValue() == Rooms.Piece.WINDOW && x.getKey().y() % Rooms.UP == 1));
        }
        check(s.name() + ": the engineer is seen where there is a station", r.pieces().containsValue(Rooms.Piece.CONSOLE) == (r.posts().console() != null));
        Rooms.Entry e = r.entry();
        // Walk, climb and jump from the door: every free place is reached, and nothing free touches the outside.
        java.util.Deque<Rooms.Spot> next = new java.util.ArrayDeque<>();
        Set<Rooms.Spot> been = new HashSet<>();
        next.add(new Rooms.Spot((int) Math.floor(e.x()), (int) e.y(), (int) Math.floor(e.z())));
        boolean leak = false;
        while (!next.isEmpty()) {
            Rooms.Spot at = next.poll();
            Rooms.Piece piece = r.pieces().get(at);
            if (piece == null) leak = true;
            if (piece != Rooms.Piece.FREE && piece != Rooms.Piece.LADDER || !been.add(at)) continue;
            for (dev.primordia.core.voyage.ship.Side side : dev.primordia.core.voyage.ship.Side.values()) next.add(new Rooms.Spot(at.x() + side.x, at.y() + side.y, at.z() + side.z));
        }
        check(s.name() + ": the shell has no holes", !leak);
        check(s.name() + ": every room is reached", r.pieces().keySet().containsAll(r.facing().keySet()) && been.size() == r.pieces().values().stream().filter(p -> p == Rooms.Piece.FREE || p == Rooms.Piece.LADDER).count());
        check(s.name() + ": it fits its plot", r.pieces().keySet().stream().allMatch(p -> p.x() >= Rooms.LOW_X && p.y() >= 0 && p.z() >= Rooms.LOW_Z && p.x() < Rooms.LOW_X + Rooms.WIDE && p.y() < Rooms.HIGH && p.z() < Rooms.LOW_Z + Rooms.LONG));
        for (Rooms.Piece p : new Rooms.Piece[]{Rooms.Piece.DOOR, Rooms.Piece.DISPLAY}) check(s.name() + ": has a " + p, r.pieces().containsValue(p));
            check(s.name() + ": its door is two wide and three high for each bay door", r.pieces().values().stream().filter(x -> x == Rooms.Piece.DOOR).count() == 2L * Rooms.DOOR_HIGH * s.of(ModuleKind.BAY_DOOR).size());
    }

    /** When a bay door stands open to walk through, and what it says when it doesn't: the first reason that holds. */
    static void doorStates() {
        var S = dev.primordia.core.voyage.ShipDoor.State.class.getEnumConstants();
        java.util.function.Function<boolean[], dev.primordia.core.voyage.ShipDoor.State> of = b -> dev.primordia.core.voyage.ShipDoor.state(b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7] ? 0.2 : 0);
        //                              door   space  docked work   crippled ground still  ramp up
        check("landed, at rest, ramp down: open", of.apply(new boolean[]{true, false, false, false, false, true, true, false}).open());
        String[] why = {"NONE", "SPACE", "DOCKED", "WORK", "CRIPPLED", "FLYING", "MOVING", "RAMP"};
        for (int k = 0; k < why.length; k++) {
            boolean[] b = {true, false, false, false, false, true, true, false};
            b[k] = k == 0 || k == 5 || k == 6 ? false : true;
            check("shut: " + why[k], of.apply(b).name().equals(why[k]) && !of.apply(b).open());
            // Whatever else is so as well, an earlier reason is the one given.
            for (int later = k + 1; later < why.length; later++) b[later] = later == 5 || later == 6 ? false : true;
            check("the first reason is given: " + why[k], of.apply(b).name().equals(why[k]));
        }
        check("each has its own line", java.util.Arrays.stream(S).map(dev.primordia.core.voyage.ShipDoor.State::key).distinct().count() == S.length);
        String lang, beam;
        try {
            lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            beam = Files.readString(Path.of("src/main/resources/assets/primordia/models/block/ship_door_lintel.json"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (var st : S) if (st != dev.primordia.core.voyage.ShipDoor.State.NONE) check("the display can say " + st, lang.contains("\"primordia.msg." + st.key() + "\""));
        var lintel = java.util.regex.Pattern.compile("\"from\": \\[0, ([0-9.]+), 0]").matcher(beam);
        check("the open door's lintel begins where the doorway ends", lintel.find()
                && Math.abs(dev.primordia.core.voyage.ship.Rooms.DOOR_HIGH - 1 + Double.parseDouble(lintel.group(1)) / 16 - dev.primordia.core.voyage.ShipDoor.HIGH) < 1e-6);
    }

    /** A doorway on a hull and the one in the wall of its rooms are the same place: through one is the same spot, look and speed at the other. */
    static void doorways() {
        var D = dev.primordia.core.voyage.ShipDoor.class;
        double eps = 1e-9;
        for (float shipYaw : new float[]{0, 37, 90, 180, -120}) for (float roomYaw : new float[]{0, 90, 180, 270}) {
            String on = " (ship " + shipYaw + ", rooms " + roomYaw + ")";
            var hull = dev.primordia.core.voyage.ShipDoor.placed(new dev.primordia.core.voyage.ShipDoor.Frame(3.35, 1, 0.5, 1, 0), 100, 64, -40, shipYaw);
            var wall = dev.primordia.core.voyage.ShipDoor.inWall(2000.5, 70, 3000.5, roomYaw);
            check("out of the ship is a length of one" + on, Math.abs(Math.hypot(hull.ox(), hull.oz()) - 1) < eps && Math.abs(Math.hypot(wall.ox(), wall.oz()) - 1) < eps);
            double[] p = hull.at(0.7, 0.4, 1.2), q = hull.through(wall, p[0], p[1], p[2]), back = wall.through(hull, q[0], q[1], q[2]);
            check("the same place there: as far out, across and up" + on, Math.abs(wall.out(q[0], q[2]) - 0.7) < eps && Math.abs(wall.across(q[0], q[2]) - 0.4) < eps && Math.abs(q[1] - wall.y() - 1.2) < eps);
            check("and back is where one came from" + on, Math.abs(back[0] - p[0]) < 1e-6 && Math.abs(back[1] - p[1]) < 1e-6 && Math.abs(back[2] - p[2]) < 1e-6);
            // Whoever looks into the ship outside looks into it inside, and walks on the same way.
            double in = Math.toDegrees(Math.atan2(hull.ox(), -hull.oz())), inThere = Math.toDegrees(Math.atan2(wall.ox(), -wall.oz()));
            double turned = hull.yaw(wall, (float) in) - inThere;
            turned -= 360 * Math.rint(turned / 360);
            check("a look into the ship stays one" + on, Math.abs(turned) < 1e-3);
            double[] v = hull.turned(wall, -hull.ox() * 0.2, -0.1, -hull.oz() * 0.2);
            check("and so does a speed" + on, Math.abs(v[0] + wall.ox() * 0.2) < 1e-6 && Math.abs(v[1] + 0.1) < eps && Math.abs(v[2] + wall.oz() * 0.2) < 1e-6);
            check("a step in through the doorway is one" + on, hull.crossed(hull.at(0.2, 0.3, 0.1), hull.at(-0.2, 0.5, 0.1), false));
            check("not out through it, the same way" + on, !hull.crossed(hull.at(0.2, 0.3, 0.1), hull.at(-0.2, 0.5, 0.1), true));
            check("a step out is one" + on, wall.crossed(wall.at(-0.1, -0.9, 0), wall.at(0.1, -0.9, 0), true));
            check("not one that never reaches it" + on, !hull.crossed(hull.at(0.5, 0, 0), hull.at(0.1, 0, 0), false));
            check("nor past its side" + on, !hull.crossed(hull.at(0.2, 1.3, 0.1), hull.at(-0.2, 1.3, 0.1), false));
            // Someone on the roof behind the doorway, as high as its upper half, walks on over it: no way in, and no look into the rooms.
            check("nor off the roof behind it" + on, !hull.crossed(hull.at(-0.2, 0, 1.8), hull.at(0.2, 0, 1.8), false));
            check("the roof behind it shows the roof" + on, hull.holds(hull.at(-0.5, 0, 0)[0], hull.y() + 1.8, hull.at(-0.5, 0, 0)[2], 0.1)
                    && !dev.primordia.core.voyage.ShipDoor.fills(-0.5, false, true));
            check("nor over its top" + on, !hull.crossed(hull.at(0.2, 0, 2.6), hull.at(-0.2, 0, 2.6), false));
            double[] l = hull.lands(wall, hull.at(-0.1, 0.95, -0.4)[0], hull.y() - 0.4, hull.at(-0.1, 0.95, -0.4)[2]);
            check("nobody lands in a jamb or under the sill" + on, Math.abs(wall.across(l[0], l[2]) - (dev.primordia.core.voyage.ShipDoor.WIDE / 2 - dev.primordia.core.voyage.ShipDoor.JAMB)) < eps
                    && Math.abs(l[1] - wall.y()) < eps && Math.abs(wall.out(l[0], l[2]) + 0.1) < eps);
            double[] far = wall.at(4, 0.2, -3), h = wall.held(far[0], far[1], far[2], true);
            check("on the way through nobody walks off or falls" + on, Math.abs(wall.out(h[0], h[2]) - dev.primordia.core.voyage.ShipDoor.ON) < eps && Math.abs(h[1] - wall.y()) < eps);
        }
        check("the other side fills the picture for an eye in the doorway, and for one that went through and waits",
                dev.primordia.core.voyage.ShipDoor.fills(0.05, false, true) && dev.primordia.core.voyage.ShipDoor.fills(-0.5, true, true));
        check("and for no one before it, beside it or long past it", !dev.primordia.core.voyage.ShipDoor.fills(0.2, true, true)
                && !dev.primordia.core.voyage.ShipDoor.fills(-0.5, true, false) && !dev.primordia.core.voyage.ShipDoor.fills(-3, true, true));
        // Someone who comes in by the door stands a block in from the wall, facing the room: the doorway is the far face of that wall.
        var w = dev.primordia.core.voyage.ShipDoor.inWall(10.5, 5, 20.5, 0);
        check("a door in a north wall", Math.abs(w.x() - 10.5) < eps && Math.abs(w.z() - 19) < eps && w.oz() == -1 && Math.abs(w.ox()) < eps && w.y() == 5);
        var ramps = ShipMesh.model(ShipLayout.starter(Hull.DART)).ramps();
        var f = dev.primordia.core.voyage.ShipDoor.onHull(ramps.get(0));
        check("the doorway of a hull stands before its ramp's hinge, as high", Math.abs(f.y() - ramps.get(0).hinge()[1]) < eps && Math.abs(Math.hypot(f.ox(), f.oz()) - 1) < eps
                && Math.abs(Math.abs((f.x() - ramps.get(0).hinge()[0]) * f.ox() + (f.z() - ramps.get(0).hinge()[2]) * f.oz()) - dev.primordia.core.voyage.ShipDoor.OUT) < eps);
        check("someone is through the doorway of a hull before the hull behind it stops them", dev.primordia.core.voyage.ShipDoor.OUT > 0.05 + 0.3 + 0.05);
        check(D.getSimpleName() + ": a doorway is watched from nearer than it is dropped at", dev.primordia.core.voyage.ShipDoor.NEAR < dev.primordia.core.voyage.ShipDoor.FAR);
    }

    /** The ship with this room joined where it can be walked to, or as it was if there is no such place. */
    /** The Greenhouse: three beds in every ship, the middle one half a block along, and what grows is ripe after a day of the clock. */
    private static void greenhouse() {
        ModuleVariant v = Modules.get("greenhouse").orElseThrow();
        var kind = dev.primordia.core.voyage.ship.RoomKind.GREENHOUSE;
        check("the Greenhouse is a cabin room at rank 4 that gives no seat", v.kind() == ModuleKind.CABIN && v.room() == kind && v.gives().seats() == 0 && v.unlock().equals("rank4"));
        boolean rows = false, corners = false;
        for (Hull h : Hull.values()) {
            ShipLayout with = withRoom(ShipLayout.starter(h), "greenhouse");
            check(h + ": a Greenhouse works", ShipStats.of(with).has(kind));
            check(h + ": one is the most", FlightCheck.of(withRoom(with, "greenhouse"), Set.of("rank4")).stream().anyMatch(i -> i.code() == Code.TOO_MANY));
            // Boxed in on every side but one, and with a room to every side.
            ShipLayout open = with;
            Placed at = with.modules().stream().filter(p -> p.id().equals("greenhouse")).findFirst().orElseThrow();
            for (Side s : new Side[]{Side.FRONT, Side.BACK, Side.LEFT, Side.RIGHT})
                if (open.shipClass().holds(at.x() + s.x, at.y(), at.z() + s.z) && open.at(at.x() + s.x, at.y(), at.z() + s.z).isEmpty()) open = open.place(new Placed("cabin", at.x() + s.x, at.y(), at.z() + s.z));
            for (ShipLayout l : List.of(with, open)) {
                Rooms.Shell sh = Rooms.of(l);
                Set<GrowBeds.Bed> beds = new HashSet<>();
                for (Rooms.Spot s : sh.all(Rooms.Piece.PLANTER)) {
                    GrowBeds.Bed b = GrowBeds.bed(sh, s).orElseThrow();
                    beds.add(b);
                    check(h + ": a bed's own block says the same", GrowBeds.bed(sh, b.at()).orElseThrow().equals(b));
                    check(h + ": it has its back to a wall and room over it", sh.at(s.x(), s.y() + 1, s.z()) == Rooms.Piece.FREE && sh.at(s.x() + b.wall().x, s.y(), s.z() + b.wall().z) != Rooms.Piece.FREE);
                    check(h + ": it is in its own row", GrowBeds.row(sh, b).contains(b));
                }
                check(h + " has three beds: " + beds, beds.size() == 3);
                List<GrowBeds.Bed> row = GrowBeds.row(sh, beds.iterator().next());
                if (row.size() == 3) {
                    rows = true;
                    // Where a ladder or the like takes one end of the wall, three stand side by side instead.
                    boolean four = row.get(1).shifted();
                    check(h + ": the outer two stand over one block each " + row, !row.get(0).shifted() && !row.get(2).shifted());
                    for (int i = 0; i < 2; i++) {
                        double[] a = row.get(i).middle(), b = row.get(i + 1).middle();
                        Side right = GrowBeds.right(row.get(i).wall());
                        check(h + ": evenly, from the left", Math.abs((b[0] - a[0]) * right.x + (b[2] - a[2]) * right.z - (four ? 1.5 : 1)) < 1e-9);
                    }
                } else corners = true;
                Set<Rooms.Spot> floor = new HashSet<>();
                sh.pieces().forEach((s, p) -> { if (p == Rooms.Piece.FREE && Math.floorMod(s.y(), Rooms.UP) == 1) floor.add(s); });
                for (GrowBeds.Bed b : beds) {
                    var look = dev.primordia.core.voyage.ship.ChartShots.beds(floor, GrowBeds.row(sh, b)).orElseThrow();
                    check(h + ": its screen looks at the wall from the room", look.ahead()[0] == b.wall().x && look.ahead()[1] == b.wall().z && look.fov() >= 64 && look.fov() <= 84
                            && sh.at((int) Math.floor(look.eye()[0]), (int) Math.floor(look.eye()[1]), (int) Math.floor(look.eye()[2])) != null);
                }
            }
        }
        check("in a row where there is a wall, else in corners: " + rows + " " + corners, rows && corners);
        check("right of whoever looks", GrowBeds.right(Side.BACK) == Side.RIGHT && GrowBeds.right(Side.RIGHT) == Side.FRONT && GrowBeds.right(Side.FRONT) == Side.LEFT && GrowBeds.right(Side.LEFT) == Side.BACK);
        check("ripe after a day and not before", !GrowBeds.ripe(100, 100 + GrowBeds.DAY - 1) && GrowBeds.ripe(100, 100 + GrowBeds.DAY) && GrowBeds.grown(100, 100 + GrowBeds.DAY / 2) == 0.5);
        check("a clock set back harms nothing", GrowBeds.grown(500, 100) == 0 && !GrowBeds.ripe(500, 100));
        check("a harvest is what a world asks for", GrowBeds.HARVEST == dev.primordia.core.voyage.FoodWeb.GROWING);
        check("how long yet", GrowBeds.left(0).equals("day") && GrowBeds.left(0.5).equals("half") && GrowBeds.left(0.8).equals("hours") && GrowBeds.left(0.95).equals("soon") && GrowBeds.left(1).equals("ripe"));
    }

    /**
     * Every ladder between two modules leads somewhere: whatever room is over it or under it, however it is turned and wherever
     * other rooms join it, the biggest body can climb up into it and step off.
     */
    static void ladders() {
        Side[] flat = {Side.FRONT, Side.BACK, Side.LEFT, Side.RIGHT};
        Set<String> shut = new java.util.TreeSet<>();
        Set<String> climbed = new HashSet<>(), holes = new java.util.TreeSet<>();
        for (String id : Modules.ids()) for (int turn = 0; turn < 4; turn++) for (int mask = 0; mask < 16; mask++) for (boolean over : new boolean[]{true, false}) {
            ShipLayout l = ShipLayout.empty(id).place(new Placed("cabin", 1, over ? 1 : 3, 2));
            Placed room = new Placed(id, 1, 2, 2, turn, false);
            if (!room.joins(over ? Side.DOWN : Side.UP) || l.at(1, 2, 2).isPresent()) continue;
            l = l.place(room);
            // The way in is on the plain cabin's own deck.
            l = l.place(new Placed("bay_door", 2, over ? 1 : 3, 2));
            for (int i = 0; i < 4; i++) if ((mask & 1 << i) != 0 && l.at(1 + flat[i].x, 2, 2 + flat[i].z).isEmpty()) l = l.place(new Placed("cabin", 1 + flat[i].x, 2, 2 + flat[i].z));
            Rooms.Shell r = Rooms.of(l);
            Set<Rooms.Spot> on = walkable(r);
            for (Rooms.Spot s : r.all(Rooms.Piece.LIGHT)) for (int dx = -1; dx <= 0; dx++) for (int dz = 0; dz <= 1; dz++)
                if (!r.at(s.x() + dx, s.y(), s.z() + dz).name().startsWith("DECK") && dx - dz != 0) holes.add(id + " " + r.at(s.x() + dx, s.y(), s.z() + dz));
            for (Rooms.Spot s : r.all(Rooms.Piece.LADDER)) {
                Rooms.Spot up = new Rooms.Spot(s.x(), s.y() + 1, s.z());
                if (Math.floorMod(s.y(), Rooms.UP) != 0 || r.at(up.x(), up.y(), up.z()) == Rooms.Piece.LADDER) continue;
                climbed.add(id);
                boolean clear = true, off = false;
                for (int h = 0; h < 3; h++) clear &= r.at(up.x(), up.y() + h, up.z()) == Rooms.Piece.FREE;
                for (Side o : flat) {
                    boolean free = true;
                    for (int h = 0; h < 3; h++) free &= r.at(up.x() + o.x, up.y() + h, up.z() + o.z) == Rooms.Piece.FREE;
                    off |= free;
                }
                if (!clear || !off || !on.contains(up)) shut.add(id + (over ? " over" : " under") + " a ladder: clear " + clear + ", off " + off + ", reached " + on.contains(up) + " at " + up + " of " + room + " mask " + mask);
            }
        }
        check("only by the Curlews' stairs is a lamp not over the middle: " + holes, holes.stream().allMatch(x -> x.startsWith("curlew_bridge_")));
        for (var k : dev.primordia.core.voyage.ship.RoomKind.values()) check(k + " is climbed to and from", climbed.contains(k.id()) || climbed.stream().anyMatch(c -> Modules.get(c).orElseThrow().room() == k));
        check("nothing stands on top of a ladder: " + shut, shut.isEmpty());
        // A Greenhouse over a ladder still has its three beds.
        Rooms.Shell green = Rooms.of(ShipLayout.empty("Green").place(new Placed("cabin", 1, 1, 2)).place(new Placed("bay_door", 2, 1, 2)).place(new Placed("greenhouse", 1, 2, 2)));
        check("three beds beside a ladder", green.all(Rooms.Piece.PLANTER).stream().map(s -> GrowBeds.bed(green, s).orElseThrow()).distinct().count() == 3);
    }

    static ShipLayout withRoom(ShipLayout l, String id) {
        for (Placed p : Rooms.walked(l, true)) for (Side s : Side.values()) {
            int x = p.x() + s.x, y = p.y() + s.y, z = p.z() + s.z;
            if (!p.joins(s) || !l.shipClass().holds(x, y, z) || l.at(x, y, z).isPresent()) continue;
            ShipLayout with = l.place(new Placed(id, x, y, z));
            if (Rooms.walked(with, true).size() > Rooms.walked(l, true).size()) return with;
        }
        return l;
    }

    /** Rooms are fitted out as their maker does, each side of a wall as its own room's, and every look has its models. */
    static void insides() throws Exception {
        Set<Inside.Look> looks = new HashSet<>();
        Set<String> used = new HashSet<>();
        for (String[] m : new String[][]{{"kestrel_cockpit_1", "iron_quarters", "iron"}, {"curlew_cockpit_1", "dome_quarters", "dome"}, {"puffin_cockpit_1", "parlour_quarters", "parlour"},
                {"mantis_cockpit_1", "lantern_bunk_room", "lantern"}, {"finch_cockpit_1", "works_workshop", "works"}}) {
            Inside own = Inside.byId(m[2]).orElseThrow();
            check(m[0] + " and " + m[1] + " are by " + own, Modules.get(m[0]).orElseThrow().inside() == own && Modules.get(m[1]).orElseThrow().inside() == own);
            int back = Modules.get(m[1]).orElseThrow().size().length();
            ShipLayout l = ShipLayout.empty(own.id).place(new Placed("bay_door", 3, 1, 4)).place(new Placed("cabin", 2, 1, 4)).place(new Placed(m[1], 2, 1, 4 - back)).place(new Placed(m[0], 2, 1, 5));
            Rooms.Shell s = Rooms.of(l);
            check("every room of a ship by " + own + " is fitted out so, and all of its shell", s.looks().values().stream().allMatch(k -> k.style() == own && k.other() == own)
                    && s.pieces().entrySet().stream().allMatch(e -> (e.getValue() == Rooms.Piece.FREE) != s.looks().containsKey(e.getKey())));
            looks.addAll(s.looks().values());
            screens(l);
            screens(l.place(new Placed("hold", 1, 1, 4)));
            RoomKind room = Modules.get(m[1]).orElseThrow().room();
            check("the places in " + m[1] + " know what room they are in", s.kinds().containsValue(room) && s.pieces().keySet().stream().filter(k -> s.kind(k.x(), k.y(), k.z()).isPresent()).allMatch(k -> s.kind(k.x(), k.y(), k.z()).get() == room));
            // Beside a cabin of another maker: the wall between is by each on its own side.
            String other = own == Inside.IRON ? "dome_store" : "iron_store";
            Inside next = own == Inside.IRON ? Inside.DOME : Inside.IRON;
            Rooms.Shell two = Rooms.of(l.place(new Placed(other, 1, 1, 4)));
            check("a wall between " + own + " and " + next + " is each on its side", two.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.WALL)
                    .map(e -> two.looks().get(e.getKey())).anyMatch(k -> k.style() != k.other() && Set.of(k.style(), k.other()).equals(Set.of(own, next))));
            check("and has the same rooms as if it were plain", two.pieces().equals(Rooms.of(l.place(new Placed("hold", 1, 1, 4))).pieces()));
            looks.addAll(two.looks().values());
        }
        for (Hull h : Hull.values()) screens(ShipLayout.starter(h));
        racks();
        trim();
        noises();
        Rooms.Shell plain = Rooms.of(ShipLayout.starter(Hull.DART));
        check("a ship of plain parts looks as it always did", plain.looks().values().stream().allMatch(k -> k.style() == Inside.PLAIN && k.other() == Inside.PLAIN));
        for (Inside.Detail d : Inside.Detail.values()) if (d != Inside.Detail.BURST) check("some wall has " + d, looks.stream().anyMatch(k -> k.detail() == d));
        var assets = java.nio.file.Path.of("src/main/resources/assets/primordia");
        for (String b : List.of("ship_wall", "ship_wall_low", "ship_wall_high", "ship_deck", "ship_deck_cockpit", "ship_deck_cabin", "ship_deck_hold", "ship_deck_engine", "ship_lamp", "ship_window", "ship_helm",
                "ship_dash", "ship_seat", "ship_console", "ship_nest", "ship_bunk", "ship_larder", "ship_stove", "ship_bench", "ship_gun_desk", "ship_medic", "ship_engine_board", "ship_study_bench", "ship_chart_table",
                "ship_step", "ship_screens", "ship_overhead", "ship_pillar", "ship_rail", "ship_counter", "ship_cabinet", "ship_table", "ship_couch")) {
            String t = java.nio.file.Files.readString(assets.resolve("blockstates/" + b + ".json"));
            for (Inside i : Inside.values()) check(b + " has a look for " + i, i == Inside.PLAIN && b.equals("ship_window") || t.contains("\"style\": \"" + i.id + "\"") || t.contains("style=" + i.id));
            var model = java.util.regex.Pattern.compile("\"model\": \"primordia:block/([a-z0-9_]+)\"").matcher(t);
            while (model.find()) used.add(model.group(1));
        }
        for (String m : used) {
            var at = assets.resolve("models/block/" + m + ".json");
            check("there is a model " + m, java.nio.file.Files.exists(at));
            var texture = java.util.regex.Pattern.compile("\"primordia:block/([a-z0-9_]+)\"").matcher(java.nio.file.Files.readString(at));
            while (texture.find()) check("and its texture " + texture.group(1), java.nio.file.Files.exists(assets.resolve("textures/block/" + texture.group(1) + ".png")));
        }
    }

    /** What the rooms sound like: each its own, now and then the hull, and a file for all of it. */
    private static void noises() throws java.io.IOException {
        var assets = java.nio.file.Path.of("src/main/resources/assets/primordia");
        var events = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(assets.resolve("sounds.json"))).getAsJsonObject();
        for (RoomNoise n : RoomNoise.values()) {
            var event = events.getAsJsonObject(n.sound());
            check("a sound " + n.sound(), event != null && event.getAsJsonArray("sounds").size() == 3);
            for (var s : event.getAsJsonArray("sounds")) check("and its file", java.nio.file.Files.exists(assets.resolve("sounds/" + s.getAsJsonObject().get("name").getAsString().replace("primordia:", "") + ".ogg")));
        }
        for (Zone z : Zone.values()) {
            var r = new java.util.SplittableRandom(z.ordinal());
            RoomNoise last = null;
            boolean twice = false;
            var heard = java.util.EnumSet.noneOf(RoomNoise.class);
            for (int i = 0; i < 200; i++) {
                RoomNoise n = RoomNoise.next(z, last, r);
                twice |= n == RoomNoise.HULL && last == n;
                if (n != null) heard.add(n);
                last = n;
            }
            boolean bare = z.look == Zone.Look.HALL || z.look == Zone.Look.STORES;
            check("what is heard in " + z + ": " + heard, !twice && heard.size() == (z == Zone.NONE ? 0 : bare ? 1 : 2));
        }
    }

    /** The open locker the hold is shown in: at every size of screen all of it is seen, and what is drawn at a place is what is pressed there. */
    private static void racks() {
        double[][] sizes = {{854, 480}, {427, 240}, {320, 240}, {640, 360}, {480, 540}, {960, 270}, {1280, 540}, {512, 384}};
        for (double[] z : sizes) {
            Racks.View v = Racks.View.of(z[0], z[1]);
            String on = "racks at " + (int) z[0] + " by " + (int) z[1];
            boolean seen = true, same = true, clear = true;
            for (int i = 0; i < Racks.PLACES; i++) for (boolean chosen : new boolean[]{false, true}) {
                double[] foot = Racks.thing(i, chosen), p = v.on(new double[]{foot[0], foot[1] + Racks.THING / 2, foot[2]});
                seen &= p[0] > 0.02 && p[0] < 0.98 && p[1] > 0.05 && p[1] < 0.75;
                same &= Racks.under(v, p[0], p[1]) == i;
                double[] n = Racks.number(v, i, chosen);
                clear &= n[1] > p[1] && Math.abs(n[0] - p[0]) < 0.02 / Math.min(1, v.aspect());
            }
            for (int i = 0; i < Racks.DRAWER; i++) {
                double[] p = v.on(Racks.carried(i));
                seen &= p[0] > 0.02 && p[0] < 0.98 && p[1] < 0.99;
                same &= Racks.under(v, p[0], p[1]) == Racks.PLACES + i;
                clear &= Racks.count(v, i)[0] > p[0] && Racks.count(v, i)[1] > p[1];
            }
            check(on + ": all of it is on the screen", seen);
            check(on + ": what is pressed is what is drawn there", same);
            check(on + ": each number is by its own thing", clear);
            check(on + ": beside it is nothing", Racks.under(v, 0.001, 0.5) == -1 && Racks.under(v, 0.5, 0.01) == -1);
            if (!v.cramped()) check(on + ": the words have room beside it", v.on(new double[]{-1.38, 0.5, 2.55})[0] * z[0] > 80);
        }
        for (double open : new double[]{0, 0.5, 1}) check("racks: the doors never cover the boards", Racks.doors(open).stream().allMatch(q -> {
            for (int i = 0; i < 12; i += 3) if (Math.abs(q.at()[i]) < 1.28) return false;
            return true;
        }));
        check("racks: no paint is stretched", java.util.stream.Stream.concat(Racks.built().stream(), Racks.doors(1).stream()).allMatch(q -> {
            for (float u : q.uv()) if (u < 0 || u > 1.0001) return false;
            return true;
        }));
    }

    /** What dresses the rooms: every wall a room sees by what the room is for, a word over every doorway, and nothing for what isn't a room's. */
    private static void trim() throws java.io.IOException {
        var assets = java.nio.file.Path.of("src/main/resources/assets/primordia");
        for (String m : RoomTrim.models()) {
            var at = assets.resolve("models/block/ship_trim_" + m + ".json");
            check("there is a model for the trim " + m, java.nio.file.Files.exists(at));
            var texture = java.util.regex.Pattern.compile("\"primordia:block/([a-z0-9_]+)\"").matcher(java.nio.file.Files.readString(at));
            while (texture.find()) check("and its texture " + texture.group(1), java.nio.file.Files.exists(assets.resolve("textures/block/" + texture.group(1) + ".png")));
        }
        for (String m : List.of("pot", "plate", "mug", "rug", "book")) check("there is a model lived_" + m, java.nio.file.Files.exists(assets.resolve("models/block/lived_" + m + ".json")));
        // The game doesn't load a model that reaches further than a block out of its own, and shows the missing one.
        var end = java.util.regex.Pattern.compile("\"(?:from|to)\"\\s*:\\s*\\[([^\\]]*)]");
        try (var all = java.nio.file.Files.walk(assets.resolve("models"))) {
            for (var at : all.filter(f -> f.toString().endsWith(".json")).toList()) {
                var corner = end.matcher(java.nio.file.Files.readString(at));
                boolean fits = true;
                while (corner.find()) for (String n : corner.group(1).split(",")) fits &= Double.parseDouble(n.trim()) >= -16 && Double.parseDouble(n.trim()) <= 32;
                check(at.getFileName() + " is small enough for the game to load", fits);
            }
        }
        globes();
        Set<Zone> seen = java.util.EnumSet.noneOf(Zone.class);
        Set<String> used = new java.util.HashSet<>();
        for (Hull h : Hull.values()) {
            Rooms.Shell shell = Rooms.of(ShipLayout.starter(h));
            RoomTrim.View v = new RoomTrim.View() {
                @Override
                public RoomTrim.What at(int x, int y, int z) {
                    Rooms.Piece p = shell.at(x, y, z);
                    return p == null ? RoomTrim.What.AIR : switch (p) {
                        case FREE -> RoomTrim.What.AIR;
                        case WALL, WALL_LOW, WALL_HIGH -> RoomTrim.What.WALL;
                        case DECK, DECK_COCKPIT, DECK_CABIN, DECK_HOLD, DECK_ENGINE, LIGHT -> RoomTrim.What.DECK;
                        case WINDOW -> RoomTrim.What.WINDOW;
                        case LADDER -> RoomTrim.What.LADDER;
                        case DOOR, HATCH -> RoomTrim.What.SHUT;
                        case HELM, DASH, CONSOLE -> RoomTrim.What.PANEL;
                        default -> RoomTrim.What.OPEN;
                    };
                }

                @Override
                public Zone zone(int x, int y, int z) {
                    return shell.looks().get(new Rooms.Spot(x, y, z)) instanceof Inside.Look k ? k.zone() : Zone.NONE;
                }

                @Override
                public boolean shows(int x, int y, int z, Side side) {
                    return shell.looks().get(new Rooms.Spot(x, y, z)) instanceof Inside.Look k && k.facing() == side && k.detail().live();
                }

                @Override
                public boolean taken(int x, int y, int z, Side side) {
                    return shows(x, y, z, side) || locker(x, y, z, side);
                }

                @Override
                public boolean locker(int x, int y, int z, Side side) {
                    Rooms.Spot s = new Rooms.Spot(x, y, z);
                    return shell.at(x, y, z) == Rooms.Piece.WALL && shell.looks().get(s) instanceof Inside.Look k && k.facing() == side && k.detail() == Inside.Detail.LOCKER;
                }
            };
            shelf(h, shell, v);
            trophies(h, shell, v);
            lamps(h, shell);
            centres(h, shell, v, seen);
            for (var e : shell.pieces().entrySet()) {
                Rooms.Spot s = e.getKey();
                int up = Math.floorMod(s.y(), Rooms.UP);
                boolean wall = v.at(s.x(), s.y(), s.z()) == RoomTrim.What.WALL;
                List<RoomTrim.Part> on = wall ? RoomTrim.wall(v, s.x(), s.y(), s.z(), up, side -> true)
                        : e.getValue() == Rooms.Piece.WINDOW ? RoomTrim.window(v, s.x(), s.y(), s.z(), up) : up == 0 ? java.util.stream.Stream.concat(RoomTrim.under(v, s.x(), s.y(), s.z()).stream(), RoomTrim.over(v, s.x(), s.y(), s.z()).stream()).toList() : List.of();
                if (on.stream().anyMatch(p -> p.model().equals("plant"))) check(h + "'s plant stands where nothing does", shell.at(s.x(), s.y() + 1, s.z()) == Rooms.Piece.FREE);
                for (RoomTrim.Part p : on) {
                    check(h + " uses a part there is: " + p.model(), RoomTrim.models().contains(p.model()));
                    seen.add(p.zone());
                    used.add(p.model());
                }
                if (wall) for (Side side : new Side[]{Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT})
                    if (shell.at(s.x() + side.x, s.y(), s.z() + side.z) == Rooms.Piece.FREE)
                        check(h + "'s wall at " + s + " has a panel to the " + side, on.stream().anyMatch(p -> p.side() == side && p.model().startsWith("panel_")));
                // A locker is two blocks high, and has its wall to itself.
                for (RoomTrim.Part p : on) if (p.model().startsWith("locker_")) {
                    boolean low = p.model().startsWith("locker_low_");
                    String other = p.model().replace(low ? "_low_" : "_mid_", low ? "_mid_" : "_low_");
                    int dy = low ? 1 : -1;
                    check(h + "'s locker at " + s + " is whole", up == (low ? RoomTrim.LOW : RoomTrim.MID) && (shell.at(s.x() + p.side().x, s.y() + dy, s.z() + p.side().z) != Rooms.Piece.FREE
                            || RoomTrim.wall(v, s.x(), s.y() + dy, s.z(), up + dy, side -> true).stream().anyMatch(o -> o.side() == p.side() && o.model().equals(other))));
                    check(h + "'s locker has nothing hung on it", on.stream().noneMatch(o -> o.side() == p.side() && (RoomTrim.KEPT.contains(o.model()) || o.model().equals("foot") || o.model().equals("kerb"))));
                }
                // A doorway's two halves each say their half of the word, one to each side.
                for (RoomTrim.Part p : on) if (p.model().startsWith("sign_")) {
                    boolean left = p.model().endsWith("_left");
                    Side to = RoomTrim.turned(p.side(), left ? -1 : 1);
                    String other = p.model().replace(left ? "_left" : "_right", left ? "_right" : "_left");
                    check(h + "'s word " + p.model() + " goes on beside it", RoomTrim.under(v, s.x() + to.x, s.y(), s.z() + to.z).stream().anyMatch(o -> o.side() == p.side() && o.model().equals(other)));
                    int from = s.y() - Rooms.UP;
                    check("and is of the room beyond", v.zone(s.x() - p.side().x, from, s.z() - p.side().z) == p.zone());
                }
            }
        }
        check("the starters' rooms are told apart: " + seen, seen.size() >= 4 && !seen.contains(Zone.NONE));
        check("with signs, posts and lights: " + used, used.stream().anyMatch(m -> m.startsWith("sign_")) && used.containsAll(Set.of("post_left", "post_right", "strip", "lintel", "kerb", "plant")));
        check("and with lockers: " + used, used.stream().anyMatch(m -> m.startsWith("locker_low_")) && used.stream().anyMatch(m -> m.startsWith("locker_mid_")));
    }

    /** The centrepieces: one to a room, round its first lamp, and only where nothing is built under the ceiling. */
    private static void centres(Hull h, Rooms.Shell shell, RoomTrim.View v, Set<Zone> seen) {
        for (Rooms.Spot s : shell.all(Rooms.Piece.LIGHT)) {
            int floor = s.y() - Rooms.UP;
            Zone zone = v.zone(s.x(), floor, s.z());
            boolean first = v.zone(s.x() - Rooms.ACROSS, floor, s.z()) != zone && v.zone(s.x(), floor, s.z() - Rooms.ACROSS) != zone, free = true;
            // The lamp is drawn as far from one wall as from the other, whatever the room.
            double mx = s.x() + 0.5 + dev.primordia.core.voyage.ship.Lamps.OFF_X, mz = s.z() + 0.5 + dev.primordia.core.voyage.ship.Lamps.OFF_Z;
            double wx = Math.floorDiv(s.x(), Rooms.ACROSS) * Rooms.ACROSS, wz = Math.floorDiv(s.z(), Rooms.ACROSS) * Rooms.ACROSS;
            check(h + "'s lamp is over the middle", mx - (wx + 1) == wx + Rooms.ACROSS - mx && mz - (wz + 1) == wz + Rooms.ACROSS - mz);
            boolean tight = false, walled = false;
            for (int x = 1; x < Rooms.ACROSS; x++) for (int z = 1; z < Rooms.ACROSS; z++) {
                Rooms.Piece under = shell.at((int) wx + x, s.y() - 1, (int) wz + z);
                boolean middle = Math.abs(wx + x + 0.5 - mx) < 1 && Math.abs(wz + z + 0.5 - mz) < 1;
                check("its four blocks are part of it", middle == dev.primordia.core.voyage.ship.Lamps.lit((int) wx + x, (int) wz + z));
                walled |= v.at((int) wx + x, s.y() - 1, (int) wz + z) == RoomTrim.What.WALL;
                if (middle) free &= under == Rooms.Piece.FREE;
                else tight |= under != Rooms.Piece.FREE;
            }
            List<RoomTrim.Part> on = RoomTrim.centre(v, s.x(), s.y(), s.z());
            check(h + "'s " + zone + " at " + s + " has its centrepiece if it should: " + on, on.equals(RoomTrim.CENTRES.contains(zone) && first && free && !walled
                    ? List.of(new RoomTrim.Part("centre_" + zone.id, Side.BACK, zone, tight)) : List.of()));
            for (RoomTrim.Part p : on) {
                check("there is such a part: " + p.model(), RoomTrim.models().contains(p.model()));
                seen.add(p.zone());
            }
        }
        check("the bridge and the Quarters have their own", !RoomTrim.CENTRES.contains(Zone.BRIDGE) && !RoomTrim.CENTRES.contains(Zone.QUARTERS));
    }

    /** The shelf of finds: in the Quarters' wall with nothing before it, larger with more worlds and never elsewhere. */
    private static void shelf(Hull h, Rooms.Shell shell, RoomTrim.View v) {
        boolean quarters = shell.looks().values().stream().anyMatch(k -> k.zone() == Zone.QUARTERS);
        List<FindShelf.Niche> one = FindShelf.niches(v, shell.all(Rooms.Piece.WALL), 1), all = FindShelf.niches(v, shell.all(Rooms.Piece.WALL), 99);
        check(h + " has a shelf if it has Quarters", one.size() == (quarters ? 1 : 0) && all.size() >= one.size() && all.size() <= FindShelf.NICHES);
        check(h + "'s shelf grows from the same end", all.subList(0, one.size()).equals(one));
        for (int i = 0; i < all.size(); i++) {
            Rooms.Spot s = all.get(i).at();
            Side side = all.get(i).side();
            int up = Math.floorMod(s.y(), Rooms.UP);
            check(h + "'s shelf is in reach and seen", (up == RoomTrim.LOW || up == RoomTrim.MID) && shell.at(s.x() + side.x, s.y(), s.z() + side.z) == Rooms.Piece.FREE && v.zone(s.x() + side.x, s.y() - up, s.z() + side.z) == Zone.QUARTERS);
            if (up == RoomTrim.LOW) check(h + "'s low shelf is under another", all.subList(0, i).contains(new FindShelf.Niche(new Rooms.Spot(s.x(), s.y() + 1, s.z()), side)));
            check(h + "'s shelf holds each niche once", all.indexOf(all.get(i)) == i);
        }
    }

    /** The lamps' settings come round again, every one leaves enough light, and the night comes and goes slowly. */
    private static void lamps(Hull h, Rooms.Shell shell) {
        for (Rooms.Spot s : shell.all(Rooms.Piece.LIGHT)) for (int x = 1; x < Rooms.ACROSS; x++) for (int z = 1; z < Rooms.ACROSS; z++)
            check(h + "'s lamp is over its cell", dev.primordia.core.voyage.ship.Lamps.over(s.x() - 3 + x, s.y() - Rooms.UP, s.z() - 2 + z).equals(s));
        var l = dev.primordia.core.voyage.ship.Lamps.ROOM;
        for (int i = 0; i < 4; i++) {
            check(l + " is light enough for crops", l.light >= 9);
            l = l.next();
        }
        check("the lamps' settings come round", l == dev.primordia.core.voyage.ship.Lamps.ROOM);
        float was = 0;
        for (long t = 0; t <= 24000; t += 50) {
            float now = dev.primordia.core.voyage.ship.Lamps.night(t);
            check("the lamps go down slowly at " + t, now >= 0 && now <= 1 && Math.abs(now - was) < 0.05);
            was = now;
        }
        check("day is bright and night is not", dev.primordia.core.voyage.ship.Lamps.night(6000) == 0 && dev.primordia.core.voyage.ship.Lamps.night(18000) == 1 && dev.primordia.core.voyage.ship.Lamps.night(42000) == 1);
    }

    /** Pennants and plates: on bare walls at eye height, each wall once, never the shelf's, and the newest plates of many. */
    private static void trophies(Hull h, Rooms.Shell shell, RoomTrim.View v) {
        List<Trophies.Thing> allies = new ArrayList<>(), beaten = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            allies.add(new Trophies.Thing(true, "ally " + i, i, 0));
            beaten.add(new Trophies.Thing(false, "ship " + i, i, i));
        }
        List<Trophies.Hung> all = Trophies.of(v, shell.all(Rooms.Piece.WALL), allies, beaten).hung();
        check(h + " has nothing to show at first", Trophies.of(v, shell.all(Rooms.Piece.WALL), List.of(), List.of()) == Trophies.NONE);
        check(h + " shows some, and not too many: " + all.size(), !all.isEmpty() && all.size() <= Trophies.MOST);
        check(h + " shows the newest plates first of all", all.getFirst().things().equals(beaten.subList(20 - Trophies.PLATES, 20 - Trophies.PLATES + Trophies.EACH)));
        check(h + "'s walls hold one each", all.stream().map(t -> t.at() + " " + t.side()).distinct().count() == all.size());
        List<FindShelf.Niche> shelf = FindShelf.niches(v, shell.all(Rooms.Piece.WALL), 99);
        for (Trophies.Hung t : all) {
            Rooms.Spot s = t.at();
            check(h + "'s trophies are at eye height and seen", Math.floorMod(s.y(), Rooms.UP) == RoomTrim.MID && shell.at(s.x(), s.y(), s.z()) == Rooms.Piece.WALL
                    && shell.at(s.x() + t.side().x, s.y(), s.z() + t.side().z) == Rooms.Piece.FREE && !v.shows(s.x(), s.y(), s.z(), t.side()));
            check(h + "'s trophies leave the shelf alone", !shelf.contains(new FindShelf.Niche(s, t.side())));
        }
        check("the top plate is the first", Trophies.plate(0.9) == 0 && Trophies.plate(0.1) == 3 && Trophies.plate(1) == 0 && Trophies.plate(0) == 3);
    }

    /** The globes: each spot of a niche's face is one's, and home is blue and green in front. */
    private static void globes() {
        for (int slot = 0; slot < FindShelf.EACH; slot++) {
            double[] m = FindShelf.middle(slot);
            check("the globe at " + slot + " is the one looked at there", FindShelf.slot(1 - m[0] / 16, m[1] / 16) == slot);
            double r = FindShelf.ACROSS * FindShelf.SPECK / 2;
            check("and it is inside its niche", m[0] - r >= 1 && m[0] + r <= 15 && m[2] - r >= 0 && m[2] + r <= 7.5);
        }
        List<Integer> home = FindShelf.paint(new dev.primordia.core.galaxy.deep.BallGround(dev.primordia.core.galaxy.deep.BallLook.HOME, 7));
        check("a globe has a colour for each speck", home.size() == FindShelf.SPECKS.size());
        long sea = home.stream().filter(c -> (c & 255) > (c >> 16 & 255) + 40).count();
        check("home is part sea, part land: " + sea, sea > home.size() / 5 && sea < home.size() * 9 / 10);
        int faces = FindShelf.SPECKS.stream().mapToInt(s -> (s.north() ? 1 : 0) + (s.east() ? 1 : 0) + (s.west() ? 1 : 0) + (s.up() ? 1 : 0) + (s.down() ? 1 : 0)).sum();
        check("a globe is cheap to draw: " + faces, faces < 420);
    }

    /** A ship's wall screens: each once, two blocks side by side on a wall of the room it is about, with nothing before them; the door's always. */
    private static void screens(ShipLayout l) {
        Rooms.Shell r = Rooms.of(l);
        for (Inside.Detail d : Inside.Detail.values()) {
            if (!d.live()) continue;
            List<Map.Entry<Rooms.Spot, Inside.Look>> on = r.looks().entrySet().stream().filter(e -> e.getValue().detail() == d).toList();
            check(l.name() + ": " + d + " is there once or not at all", on.isEmpty() || on.size() == 2);
            if (d == Inside.Detail.OUTSIDE) check(l.name() + ": the bay door's room says what is outside", on.size() == 2);
            if (on.size() != 2) continue;
            Rooms.Spot a = on.get(0).getKey(), b = on.get(1).getKey();
            Side out = on.get(0).getValue().facing();
            check(l.name() + ": " + d + " is two blocks side by side on one wall", a.y() == b.y() && out == on.get(1).getValue().facing() && Math.abs(a.x() - b.x()) == (out.x == 0 ? 1 : 0) && Math.abs(a.z() - b.z()) == (out.z == 0 ? 1 : 0));
            for (Rooms.Spot s : List.of(a, b)) check(l.name() + ": nothing stands before " + d, r.at(s.x() + out.x, s.y(), s.z() + out.z) == Rooms.Piece.FREE);
        }
        check(l.name() + ": no room is drawn with a burst panel", r.looks().values().stream().noneMatch(x -> x.detail() == Inside.Detail.BURST));
        Set<Rooms.Spot> burst = new java.util.HashSet<>();
        for (PowerSystem s : PowerSystem.values()) {
            var at = dev.primordia.core.voyage.ship.Bursts.panel(l, r, s, burst, x -> true);
            check(l.name() + ": a panel of its own can burst for " + s, at.isPresent() && burst.add(at.get()));
            if (at.isEmpty()) continue;
            Inside.Look x = r.looks().get(at.get());
            check(l.name() + ": it is seen from a room and hides no screen", !x.detail().live() && r.pieces().get(at.get()) == Rooms.Piece.WALL
                    && r.pieces().get(dev.primordia.core.voyage.ship.Bursts.before(at.get(), x.facing())) == Rooms.Piece.FREE);
        }
        check(l.name() + ": with no wall free none bursts", dev.primordia.core.voyage.ship.Bursts.panel(l, r, PowerSystem.ENGINES, Set.of(), x -> false).isEmpty());
        List<dev.primordia.core.voyage.ship.ShipBoards.Block> plan = dev.primordia.core.voyage.ship.ShipBoards.plan(l);
        check(l.name() + ": seen from above it has its nose first and its left at 0", plan.stream().mapToInt(c -> c.along()).min().orElse(-1) == 0 && plan.stream().mapToInt(c -> c.across()).min().orElse(-1) == 0
                && plan.stream().map(c -> List.of(c.along(), c.across())).distinct().count() == plan.size());
    }

    /** Parts laid out one by one: whichever way they are turned and whatever joins them, all in them is there to use and can be walked to. */
    static void fits() {
        Map<List<dev.primordia.core.voyage.ship.Fit>, String> seen = new java.util.HashMap<>();
        int made = 0;
        for (String id : Modules.ids()) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            boolean ours = v.kind() == ModuleKind.COCKPIT && v.inside() != null;
            check(id + ": a maker's cockpit has a room of its own", !ours || !v.fit().isEmpty());
            if (v.fit().isEmpty()) continue;
            made++;
            if (seen.putIfAbsent(v.fit(), id) instanceof String same && Modules.get(same).orElseThrow().size().equals(v.size()) && Modules.get(same).orElseThrow().joins().equals(v.joins())) continue;
            Set<Rooms.Piece> must = java.util.EnumSet.noneOf(Rooms.Piece.class);
            if (v.kind() == ModuleKind.COCKPIT) must.add(Rooms.Piece.HELM);
            if (v.room() != null) must.addAll(v.room().pieces);
            for (int turn = 0; turn < 4; turn++) for (boolean flip : new boolean[]{false, true}) for (boolean crowded : new boolean[]{false, true}) {
                Placed p = new Placed(id, 0, 2, 0, turn, flip);
                ShipLayout l = ShipLayout.empty(id + " " + turn + flip + crowded).place(p);
                int cabins = 0;
                for (ShipLayout.Cell c : p.cells()) for (Side side : Side.values()) {
                    if (!p.joins(side) || l.at(c.x() + side.x, c.y() + side.y, c.z() + side.z).isPresent() || cabins > 0 && !crowded) continue;
                    l = l.place(new Placed("cabin", c.x() + side.x, c.y() + side.y, c.z() + side.z));
                    if (cabins++ > 0) continue;
                    for (Side out : Side.values()) if (out.y == 0 && l.at(c.x() + side.x + out.x, c.y() + side.y, c.z() + side.z + out.z).isEmpty()) {
                        for (int t = 0; t < 4; t++) {
                            Placed door = new Placed("bay_door", c.x() + side.x + out.x, c.y() + side.y, c.z() + side.z + out.z, t, false);
                            if (door.joins(out.opposite()) && door.open().orElseThrow() == out) l = l.place(door);
                        }
                        break;
                    }
                }
                Rooms.Shell r = Rooms.of(l);
                String what = l.name();
                check(what + ": has rooms", !r.none());
                if (r.none()) continue;
                Set<Rooms.Spot> on = walkable(r);
                for (Rooms.Piece m : must) check(what + ": still has its " + m, r.pieces().containsValue(m));
                if (v.room() != null) check(what + ": has all its bunks", r.all(Rooms.Piece.BUNK).size() == v.room().bunks);
                r.pieces().forEach((at, piece) -> {
                    if (piece == Rooms.Piece.SEAT) check(what + ": the seat at " + at + " can be walked to", on.contains(at));
                    if (must.contains(piece) && piece != Rooms.Piece.BUNK) check(what + ": one can stand by the " + piece, java.util.Arrays.stream(Side.values()).anyMatch(o -> on.contains(new Rooms.Spot(at.x() + o.x, at.y(), at.z() + o.z))));
                });
                // Every floor of every room of the ship is reached.
                check(what + ": all of it can be walked to", l.modules().stream().allMatch(m -> m.cells().stream().allMatch(c -> on.stream().anyMatch(o -> Math.floorDiv(o.x(), Rooms.ACROSS) + Rooms.CELL_X == c.x()
                        && Math.floorDiv(o.z(), Rooms.ACROSS) + Rooms.CELL_Z == c.z() && o.y() / Rooms.UP == c.y()))));
                if (v.kind() == ModuleKind.COCKPIT) {
                    check(what + ": the pilot is at the helm", r.posts().helm() != null && r.pieces().entrySet().stream().anyMatch(e -> e.getValue() == Rooms.Piece.HELM && near(e.getKey(), r.posts().helm(), 1.1)));
                    if (l.modules().stream().allMatch(m -> m.cells().stream().allMatch(c -> ShipClass.C.holds(c.x(), c.y(), c.z())))) wholeInside(l);
                }
            }
        }
        check("there are parts laid out one by one: " + made + ", " + seen.size() + " ways", made >= 49 && seen.size() >= 16);
        String cab = "{\"kind\":\"cockpit\",\"mass\":5,\"join\":[\"back\"],\"open\":\"front\",\"boxes\":[[0,0,0,16,16,16,\"hull\"]],\"fit\":[%s]}";
        for (String bad : List.of("[\"seat\",2,1,3,\"front\"]", "[\"helm\",5,1,4,\"front\"]", "[\"helm\",2,1,4,\"up\"]", "[\"throne\",2,1,4,\"front\"]", "[\"helm\",2,1,4,\"front\"],[\"seat\",2,1,4,\"front\"]", "[\"door\",2,1,4,\"front\"]")) {
            boolean refused = false;
            try {
                ModuleVariant.read(JsonParser.parseString(String.format(cab, bad)));
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            check("a fit of " + bad + " is refused", refused);
        }
        check("and one with a helm is not", ModuleVariant.read(JsonParser.parseString(String.format(cab, "[\"helm\",2,1,4,\"front\"]"))).fit().size() == 1);
    }

    /** Where someone two blocks tall can stand who came in by the door: on floors and seats, up steps and ladders. */
    private static Set<Rooms.Spot> walkable(Rooms.Shell r) {
        java.util.function.Predicate<Rooms.Spot> open = s -> r.pieces().get(s) instanceof Rooms.Piece p && (p.open() || p == Rooms.Piece.SCREENS || p == Rooms.Piece.OVERHEAD);
        java.util.function.Predicate<Rooms.Spot> stands = s -> open.test(s) && open.test(new Rooms.Spot(s.x(), s.y() + 1, s.z())) && (r.at(s.x(), s.y(), s.z()) == Rooms.Piece.LADDER || !open.test(new Rooms.Spot(s.x(), s.y() - 1, s.z()))
                || r.at(s.x(), s.y() - 1, s.z()) == Rooms.Piece.LADDER);
        Set<Rooms.Spot> on = new HashSet<>();
        java.util.Deque<Rooms.Spot> next = new java.util.ArrayDeque<>();
        next.add(new Rooms.Spot((int) Math.floor(r.entry().x()), (int) r.entry().y(), (int) Math.floor(r.entry().z())));
        while (!next.isEmpty()) {
            Rooms.Spot s = next.poll();
            if (!stands.test(s) || !on.add(s)) continue;
            boolean step = r.at(s.x(), s.y() - 1, s.z()) == Rooms.Piece.STEP;
            for (Side o : Side.values()) {
                Rooms.Spot n = new Rooms.Spot(s.x() + o.x, s.y() + o.y, s.z() + o.z);
                if (o.y != 0) {
                    if (r.at(s.x(), s.y(), s.z()) == Rooms.Piece.LADDER || r.pieces().get(n) == Rooms.Piece.LADDER) next.add(n);
                    continue;
                }
                next.add(n);
                Rooms.Spot down = new Rooms.Spot(n.x(), n.y() - 1, n.z());
                if (step) next.add(down);
                if (r.pieces().get(n) == Rooms.Piece.STEP) next.add(new Rooms.Spot(n.x(), n.y() + 1, n.z()));
            }
        }
        return on;
    }

    /** The rooms that make a ship a home (interiors brief R1): caps, the walked path, pieces, bunks, the Workshop's mending. */
    static void livingRooms() {
        for (String id : List.of("quarters", "bunk_room", "galley", "workshop")) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            check(id + " is a cabin that is a room", v.kind() == ModuleKind.CABIN && v.room() != null);
            check(id + " is a plain module: class A, light, no seats, no more hull than a cabin", v.shipClass() == ShipClass.A && v.mass() >= 15 && v.mass() <= 25
                    && v.power() <= 1 && v.gives().seats() == 0 && v.gives().hull() <= 4);
        }
        check("Quarters and the Workshop open at rank 2, the others with the pad", Modules.get("quarters").orElseThrow().unlock().equals("rank2")
                && Modules.get("workshop").orElseThrow().unlock().equals("rank2") && Modules.get("galley").orElseThrow().unlock().isEmpty() && Modules.get("bunk_room").orElseThrow().unlock().isEmpty());
        check("a plain cabin is no room", Modules.get("cabin").orElseThrow().room() == null);
        String cabin = "{\"kind\":\"%s\",\"mass\":5,\"room\":\"%s\",\"join\":[\"up\"],\"boxes\":[[0,0,0,16,16,16,\"hull\"]]}";
        for (String[] bad : new String[][]{{"cabin", "ballroom"}, {"hold", "galley"}}) {
            boolean refused;
            try {
                ModuleVariant.read(JsonParser.parseString(String.format(cabin, bad[0], bad[1])));
                refused = false;
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            check("a " + bad[0] + " can't be a " + bad[1], refused);
        }
        Set<String> all = Set.of("rank2");
        for (Hull h : Hull.values()) {
            ShipLayout old = ShipLayout.starter(h);
            ShipStats was = ShipStats.of(old);
            check(h + ": an old ship has no rooms and no bunks", was.rooms().isEmpty() && was.bunks() == 0);
            ShipLayout home = old;
            for (String id : List.of("quarters", "galley", "bunk_room", "bunk_room", "workshop")) home = withRoom(home, id);
            ShipStats now = ShipStats.of(home);
            check(h + ": all four rooms work, with 6 bunks", now.rooms().size() == 4 && now.bunks() == 6);
            check(h + ": more mass is never faster", now.mass() > was.mass() && now.speed() <= was.speed() && now.turn() <= was.turn() && now.reach() <= was.reach());
            check(h + ": no error but the gear, and nothing warns of a room", FlightCheck.of(home, all, old, Aboard.NOTHING).stream().noneMatch(i -> i.code() == Code.ROOM || i.error() && i.code() != Code.GEAR));
            Rooms.Shell shell = Rooms.of(home);
            check(h + ": each room has its pieces", shell.all(Rooms.Piece.NEST).size() == 1 && shell.all(Rooms.Piece.BUNK).size() == 6 && shell.all(Rooms.Piece.LARDER).size() == 1
                    && shell.all(Rooms.Piece.STOVE).size() == 1 && shell.all(Rooms.Piece.BENCH).size() == 1);
            check(h + ": each piece faces into its room", shell.all(Rooms.Piece.BENCH).stream().allMatch(b -> shell.facing().containsKey(b)));
            check(h + ": a bunk is over a bunk, or under one", shell.all(Rooms.Piece.BUNK).stream().allMatch(b -> shell.at(b.x(), b.y() + 1, b.z()) == Rooms.Piece.BUNK
                    || shell.at(b.x(), b.y() - 1, b.z()) == Rooms.Piece.BUNK));
            check(h + ": nothing but a bunk stands on another piece", shell.pieces().entrySet().stream().filter(e -> e.getValue() != Rooms.Piece.BUNK && e.getValue() != Rooms.Piece.LADDER
                    && List.of(Rooms.Piece.NEST, Rooms.Piece.LARDER, Rooms.Piece.STOVE, Rooms.Piece.BENCH).contains(e.getValue())).allMatch(e -> shell.at(e.getKey().x(), e.getKey().y() + 1, e.getKey().z()) == Rooms.Piece.FREE));
            ShipLayout two = withRoom(home, "galley");
            List<Issue> over = FlightCheck.of(two, all);
            check(h + ": two galleys is too many", over.stream().anyMatch(i -> i.code() == Code.TOO_MANY && i.text().contains("galley")));
            Issue extra = over.stream().filter(i -> i.code() == Code.TOO_MANY && i.text().contains("galley")).findFirst().orElseThrow();
            check(h + ": and the fix takes the extra off", ShipFixes.of(extra, two, all, null).map(f -> f.how() == How.FIX && FlightCheck.of(f.ship(), all).stream().noneMatch(i -> i.code() == Code.TOO_MANY)).orElse(false));
            check(h + ": a third bunk room is too many", FlightCheck.of(withRoom(home, "bunk_room"), all).stream().anyMatch(i -> i.code() == Code.TOO_MANY && i.text().contains("bunk room")));
            check(h + ": the crew's numbers say what each room does", ShipReasons.why(ShipReasons.Number.SEATS, home).contains("Galley") && ShipReasons.why(ShipReasons.Number.SEATS, home).contains("6 crew"));
        }
        // The Gunnery: a room with the gunner's seat in it.
        ModuleVariant gun = Modules.get("gunnery").orElseThrow();
        check("the Gunnery is a cabin room that adds one seat, at rank 3", gun.kind() == ModuleKind.CABIN && gun.room() == dev.primordia.core.voyage.ship.RoomKind.GUNNERY
                && gun.gives().seats() == 1 && gun.unlock().equals("rank3") && gun.shipClass() == ShipClass.A);
        for (Hull h : Hull.values()) {
            ShipLayout old = ShipLayout.starter(h), armed = withRoom(old, "gunnery");
            ShipStats a = ShipStats.of(armed);
            check(h + ": a Gunnery works and adds its seat", a.has(dev.primordia.core.voyage.ship.RoomKind.GUNNERY) && a.seats() == ShipStats.of(old).seats() + 1);
            Rooms.Shell gs = Rooms.of(armed);
            check(h + ": its desk faces in, with room over it", gs.all(Rooms.Piece.GUN_DESK).size() == 1 && gs.all(Rooms.Piece.GUN_DESK).stream()
                    .allMatch(d -> gs.facing().containsKey(d) && gs.at(d.x(), d.y() + 1, d.z()) == Rooms.Piece.FREE));
            check(h + ": one Gunnery is the most", FlightCheck.of(withRoom(armed, "gunnery"), Set.of("rank3")).stream().anyMatch(i -> i.code() == Code.TOO_MANY));
        }

        // The Sick bay and the Engine room: each one piece facing in, one a ship.
        for (String[] r : new String[][]{{"sick_bay", "SICK_BAY", "MEDIC", "rank3"}, {"engine_room", "ENGINE_ROOM", "ENGINE_BOARD", "rank3"}, {"lab", "LAB", "STUDY_BENCH", "rank4"}, {"chart_room", "CHART_ROOM", "CHART_TABLE", "rank4"}}) {
            ModuleVariant v = Modules.get(r[0]).orElseThrow();
            var kind = dev.primordia.core.voyage.ship.RoomKind.valueOf(r[1]);
            Rooms.Piece piece = Rooms.Piece.valueOf(r[2]);
            check(r[0] + " is a cabin room at " + r[3] + " that gives no seat", v.kind() == ModuleKind.CABIN && v.room() == kind && v.gives().seats() == 0 && v.unlock().equals(r[3]));
            for (Hull h : Hull.values()) {
                ShipLayout with = withRoom(ShipLayout.starter(h), r[0]);
                check(h + ": " + r[0] + " works", ShipStats.of(with).has(kind));
                Rooms.Shell sh = Rooms.of(with);
                check(h + ": its " + piece + " faces in, with room over it", sh.all(piece).size() == 1 && sh.all(piece).stream()
                        .allMatch(d -> sh.facing().containsKey(d) && sh.at(d.x(), d.y() + 1, d.z()) == Rooms.Piece.FREE));
                check(h + ": one " + r[0] + " is the most", FlightCheck.of(withRoom(with, r[0]), Set.of(r[3])).stream().anyMatch(i -> i.code() == Code.TOO_MANY));
            }
        }
        greenhouse();
        ladders();
        // The Lab pays a quarter more for what the lens records, and nothing more for what is fought or made.
        check("a Lab pays a quarter more, rounded down", dev.primordia.core.voyage.SurveyRules.labMore(25, false) == 6 && dev.primordia.core.voyage.SurveyRules.labMore(60, false) == 15 && dev.primordia.core.voyage.SurveyRules.labMore(60, true) == 21);
        check("for surveys", dev.primordia.core.voyage.SurveyRules.scan("species:x") && dev.primordia.core.voyage.SurveyRules.scan("site:3") && dev.primordia.core.voyage.SurveyRules.scan("apex_seen"));
        check("not for the apex, the Waymark or a world made living", !dev.primordia.core.voyage.SurveyRules.scan("apex") && !dev.primordia.core.voyage.SurveyRules.scan("waymark") && !dev.primordia.core.voyage.SurveyRules.scan("living"));
        // The Sick bay mends only out of a fight, slowly, and never past whole.
        check("the sick bay mends one at rest", dev.primordia.core.voyage.ship.SickBay.mends(10, 20, 10, 30, 2));
        check("not soon after a hurt", !dev.primordia.core.voyage.ship.SickBay.mends(10, 20, 9, 30, 2));
        check("not while the ship is under fire", !dev.primordia.core.voyage.ship.SickBay.mends(10, 20, 60, 29, 2));
        check("not faster than every 2 seconds", !dev.primordia.core.voyage.ship.SickBay.mends(10, 20, 60, 60, 1));
        check("not past whole, nor the dead", !dev.primordia.core.voyage.ship.SickBay.mends(20, 20, 60, 60, 9) && !dev.primordia.core.voyage.ship.SickBay.mends(0, 20, 60, 60, 9));

        // A room nobody can walk to does nothing, and the check says so.
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        ShipLayout cut = null;
        ShipClass c = dart.shipClass();
        for (int y = 0; y < c.high && cut == null; y++) for (int x = c.x0; x < c.x0 + c.wide && cut == null; x++) for (int z = c.z0; z < c.z0 + c.length && cut == null; z++) {
            if (dart.at(x, y, z).isPresent()) continue;
            ShipLayout t = dart.place(new Placed("galley", x, y, z));
            if (!ShipStats.of(t).has(dev.primordia.core.voyage.ship.RoomKind.GALLEY)) cut = t;
        }
        check("a galley nobody can walk to is found", cut != null);
        if (cut != null) {
            check("it gives nothing", ShipStats.of(cut).rooms().isEmpty() && !Rooms.of(cut).pieces().containsValue(Rooms.Piece.LARDER));
            check("and the check warns of it", FlightCheck.of(cut, all).stream().anyMatch(i -> i.code() == Code.ROOM && !i.error()));
            check("and the reasons say so", ShipReasons.why(ShipReasons.Number.SEATS, cut).contains("does nothing until"));
        }
        // A ship short of seats is offered a plain cabin, never a room with none.
        ShipLayout crowded = dart;
        for (Issue i : FlightCheck.of(crowded, all, null, new Aboard(9, 0, 0)))
            if (i.code() == Code.SEATS) check("seats are mended with seats", ShipFixes.of(i, crowded, all, null).map(f -> Modules.get(f.module()).orElseThrow().room() == null).orElse(true));
        List<ShipGoals.Help> live = ShipGoals.of(ShipGoals.Goal.LIVE, dart);
        check("Live aboard offers Quarters, then the Galley, the Bunk room and the Workshop", live.size() >= 4 && live.get(0).id().equals("quarters") && live.get(1).id().equals("galley")
                && live.get(2).id().equals("bunk_room") && live.get(3).id().equals("workshop"));
        check("and says what each does", live.get(1).says().contains("food"));
        ShipLayout lived = withRoom(withRoom(dart, "quarters"), "galley");
        check("Live aboard offers no second Quarters or Galley", ShipGoals.of(ShipGoals.Goal.LIVE, lived).stream().noneMatch(hp -> hp.id().equals("quarters") || hp.id().equals("galley")));

        // The Workshop mends a little, slowly, out of a fight, and never past 60% or a crippled ship.
        check("the workshop mends 1% for an ingot", dev.primordia.core.voyage.ship.Workshop.mend(30, 100, false, 31, true, false, false).orElse(-1) == 31);
        check("not without iron", dev.primordia.core.voyage.ship.Workshop.mend(30, 100, false, 31, false, false, false).isEmpty());
        check("not in a fight", dev.primordia.core.voyage.ship.Workshop.mend(30, 100, false, 29, true, false, false).isEmpty());
        check("not a crippled ship", dev.primordia.core.voyage.ship.Workshop.mend(30, 100, true, 31, true, false, false).isEmpty());
        check("not past 60%", dev.primordia.core.voyage.ship.Workshop.mend(60, 100, false, 99, true, false, false).isEmpty()
                && dev.primordia.core.voyage.ship.Workshop.mend(59.5, 100, false, 99, true, false, false).orElse(-1) == 60);
        check("a Parts Bin doubles it and a Welding Arm takes it to 80%", dev.primordia.core.voyage.ship.Workshop.mend(30, 100, false, 31, true, true, false).orElse(-1) == 32
                && dev.primordia.core.voyage.ship.Workshop.mend(60, 100, false, 31, true, false, true).orElse(-1) == 61 && dev.primordia.core.voyage.ship.Workshop.mend(80, 100, false, 31, true, true, true).isEmpty());
        check("every three seconds, near the bench", dev.primordia.core.voyage.ship.Workshop.EVERY_SECONDS == 3 && dev.primordia.core.voyage.ship.Workshop.NEAR == 3);
    }

    // ---- the ship builder's help ------------------------------------------------------------------------------

    static void reasons() {
        List<ShipLayout> ships = new ArrayList<>(List.of(DART, classB(), classC(), ShipLayout.empty("x"), without(DART, ModuleKind.DRIVE), without(DART, ModuleKind.ENGINE)));
        Random rnd = new Random(6);
        for (int i = 0; i < 60; i++) ships.add(anyShip(rnd));
        boolean right = true, plain = true, shares = true;
        for (ShipLayout l : ships) for (ShipReasons.Number n : ShipReasons.Number.values()) {
            String why = ShipReasons.why(n, l);
            int v = n.of(ShipStats.of(l));
            // A number that is there is named in its reason; one that is missing says what would give it.
            right &= v == 0 ? !why.isBlank() : why.contains(String.valueOf(v));
            plain &= why.endsWith(".") && !why.contains("null") && !why.contains("..") && !why.contains("  ") && !why.contains("\u2014");
            double share = n.share(ShipStats.of(l));
            shares &= share >= 0 && share <= 1;
        }
        check("every number says where it comes from", right);
        check("in whole plain sentences", plain);
        check("and its bar stays in its frame", shares);
        ShipLayout heavy = DART;
        for (int i = 0; i < 4; i++) heavy = heavy.place(Snap.best(heavy, "deep_hold").orElseThrow());
        ShipStats s = ShipStats.of(heavy);
        check("too heavy a ship says by how much", s.mass() > s.carry() && ShipReasons.why(ShipReasons.Number.MASS, heavy).contains("take " + (s.mass() - s.carry()) + " mass off"));
        check("no drive, no reach, and it says so", ShipReasons.why(ShipReasons.Number.REACH, without(DART, ModuleKind.DRIVE)).contains("No star drive"));
        check("only mass is better small", ShipReasons.Number.MASS.better(1, 2) > 0 && ShipReasons.Number.SPEED.better(1, 2) < 0 && ShipReasons.Number.HULL.better(2, 2) == 0);
    }

    private static java.util.Optional<ShipFixes.Fix> fix(ShipLayout l, Set<String> found, Code code) {
        return FlightCheck.of(l, found).stream().filter(i -> i.code() == code).findFirst().flatMap(i -> ShipFixes.of(i, l, found, ShipLayout.empty("x")));
    }

    static void fixes() {
        for (ModuleKind k : ModuleKind.values()) if (k.needed) {
            ShipLayout l = without(DART, k);
            var f = fix(l, Set.of(), Code.MISSING);
            check("a missing " + k.id() + " is put in the hand, one the pilot can build", f.isPresent() && f.get().how() == How.ADD && f.get().says().endsWith(".")
                    && Modules.get(f.get().module()).filter(v -> v.kind() == k && v.unlock().isEmpty()).isPresent());
        }
        var two = DART.place(new Placed("cockpit", 2, 2, 4));
        var f = fix(two, ALL, Code.TOO_MANY);
        check("one too many comes off", f.isPresent() && f.get().how() == How.FIX && f.get().ship().of(ModuleKind.COCKPIT).size() == 1);
        Placed r = DART.of(ModuleKind.REACTOR).get(0);
        ShipLayout big = DART.place(new Placed("gale_engine", 1, 1, 1));
        f = fix(big, ALL, Code.CLASS);
        check("a module of a bigger class gets a bigger reactor in the same cell", f.isPresent() && f.get().how() == How.FIX && f.get().where().equals(r)
                && !codes(FlightCheck.of(f.get().ship(), ALL)).contains(Code.CLASS) && f.get().ship().at(r.x(), r.y(), r.z()).orElseThrow().id().equals(f.get().module()));
        f = fix(big, Set.of("rank3"), Code.CLASS);
        check("with none to be had it shows the module instead", f.isPresent() && f.get().how() == How.GO && f.get().where().id().equals("gale_engine"));
        f = fix(DART.place(new Placed("plate", 0, 2, 6)), ALL, Code.LOOSE);
        check("a loose module is shown", f.isPresent() && f.get().how() == How.GO && f.get().where().id().equals("plate"));
        // Never worse: over random ships a fix is always one the pilot can build, and clears what it is for.
        Random rnd = new Random(12);
        boolean builds = true, clears = true, kept = true;
        for (int i = 0; i < 150; i++) {
            ShipLayout l = anyShip(rnd);
            Set<String> found = i % 2 == 0 ? Set.of() : ALL;
            String before = l.toString();
            for (Issue issue : FlightCheck.of(l, found)) {
                var o = ShipFixes.of(issue, l, found, ShipLayout.empty("x"));
                if (o.isEmpty()) continue;
                if (o.get().module() != null) builds &= FlightCheck.available(Modules.get(o.get().module()).orElseThrow(), found);
                if (o.get().how() == How.FIX) clears &= issue.code() == Code.TOO_MANY ? o.get().ship().modules().size() == l.modules().size() - 1 :  FlightCheck.of(o.get().ship(), found).stream().filter(x -> x.code() == issue.code()).count() < FlightCheck.of(l, found).stream().filter(x -> x.code() == issue.code()).count();
                if (o.get().how() == How.GO) builds &= o.get().where() != null;
            }
            kept &= before.equals(l.toString());
        }
        check("a fix only uses what the pilot can build", builds);
        check("a fix clears its line", clears);
        check("offering one changes nothing", kept);
    }

    /** Every new ship docks. A ship from before that rule flies on, and has to have a collar before it can be changed. */
    static void collars() {
        ShipLayout old = without(DART, ModuleKind.COLLAR);
        check("a refit without a collar is refused, whatever the ship had", FlightCheck.error(FlightCheck.of(old.withPaint(1, 2), Set.of(), old, Aboard.NOTHING))
                .filter(i -> i.code() == Code.MISSING && i.kind() == ModuleKind.COLLAR && i.text().equals("No docking collar.")).isPresent());
        var f = ShipFixes.of(FlightCheck.error(FlightCheck.of(old, Set.of())).orElseThrow(), old, Set.of(), old).orElseThrow();
        check("one is offered that needs nothing found", f.how() == How.ADD && FlightCheck.available(Modules.get(f.module()).orElseThrow(), Set.of()));
        boolean room = true, light = true, met = true;
        for (Hull h : Hull.values()) {
            ShipLayout was = ShipLayout.from(ShipDesign.starter(h));
            Placed at = Snap.best(was, "docking_collar").orElse(null);
            ShipLayout now = at == null ? was : was.place(at);
            room &= at != null && FlightCheck.error(FlightCheck.of(now, Set.of(), was, Aboard.NOTHING)).isEmpty();
            light &= ShipStats.of(now).speed() == ShipStats.of(was).speed();
            met &= Rooms.of(ShipLayout.starter(h)).hatch() != null && FlightCheck.of(ShipLayout.starter(h), ALL).stream().noneMatch(i -> i.code() == Code.BLOCKED);
        }
        check("every old ship has room for one and can carry it", room);
        check("and is as fast with it", light);
        check("a starter's collar has a hatch to walk to, and a clear face", met);
        ShipLayout shut = old.place(new Placed("docking_collar", 0, 2, 2));
        check("one that no room leads to is a warning", FlightCheck.of(shut, ALL).stream().anyMatch(i -> i.code() == Code.ROOM && i.kind() == ModuleKind.COLLAR)
                && FlightCheck.of(DART, ALL).stream().noneMatch(i -> i.code() == Code.ROOM));
    }

    /** Once a ship can have every sort of gun, no reactor runs the best of everything: at most four fifths of it, so its pilot chooses. */
    static void powerIsShort() {
        for (int rank = 4; rank <= 10; rank++) for (ShipClass c : ShipClass.values()) {
            int made = 0, other = 0, turret = 0, engine = 0;
            Map<String, Integer> guns = new HashMap<>();
            Map<ModuleKind, Integer> one = new HashMap<>();
            for (String id : Modules.BUNDLED) {
                ModuleVariant v = Modules.get(id).orElseThrow();
                int opens = java.util.Arrays.stream(v.unlock().split("\\+")).filter(u -> u.startsWith("rank")).mapToInt(u -> Integer.parseInt(u.substring(4))).max().orElse(1);
                if (opens > rank || v.shipClass().compareTo(c) > 0) continue;
                if (v.kind() == ModuleKind.REACTOR) made = Math.max(made, v.gives().make());
                else if (v.gives().turret() > 0) turret = Math.max(turret, v.power());
                else if (v.gun() != null) guns.merge(v.gun().tool().id, v.power(), Math::max);
                else if (v.kind() == ModuleKind.ENGINE) engine = Math.max(engine, v.power());
                else if (v.kind().single) one.merge(v.kind(), v.power(), Math::max);
            }
            for (int p : guns.values()) other += p;
            for (int p : one.values()) other += p;
            int wants = other + 4 * turret + (2 + c.ordinal()) * engine;
            check("rank " + rank + ", class " + c + ": the best reactor makes " + made + " of the " + wants + " the best parts want", made <= wants * 0.8);
        }
    }

    /** Class C grew to 9 across and 15 along: a warship and a flagship fit, and nothing about a ship from before is any different. */
    static void bigShips() {
        check("class C is 9 by 8 by 15 about the same middle", ShipClass.C.wide == 9 && ShipClass.C.high == 8 && ShipClass.C.length == 15 && ShipClass.C.x0 == -2 && ShipClass.C.z0 == -4);
        check("a plot's corner is where it always was", Rooms.CELL_X == -1 && Rooms.CELL_Z == -1 && Rooms.corner(1).equals(new Rooms.Corner(4, 64, 4)));
        // Every cell of the build space has a sign of its own, and the ones there were are written as they were.
        boolean good = true;
        Set<String> seen = new HashSet<>();
        for (int x = ShipClass.C.x0; x < ShipClass.C.x0 + 9; x++) for (int z = ShipClass.C.z0; z < ShipClass.C.z0 + 15; z++) {
            ShipLayout one = ShipLayout.empty("x").place(new Placed("hold", x, 1, z, 1, true));
            String code = one.encode();
            good &= seen.add(code) && ShipLayout.decode(code).orElseThrow().equals(one) && code.startsWith(x < -1 || z < -1 || z > 8 ? "m3|" : "m1|");
            ShipLayout coat = one.withCoats(List.of(new ShipLayout.Coat(x, 1, z, 0x102030, -1, -1)));
            good &= coat.coats().size() == 1 && ShipLayout.decode(coat.encode()).orElseThrow().equals(coat);
        }
        check("every cell reads back", good);
        check("the last cells are a and b, the first z, y and x", ShipLayout.empty("x").place(new Placed("hold", -2, 0, 10)).encode().equals("m3|x|-,-,-||hold=z0b|")
                && ShipLayout.decode("m3|x|-,-,-||hold=30x,309|").orElseThrow().modules().stream().map(Placed::z).sorted().toList().equals(List.of(-4, -1)));
        ShipLayout high = ShipLayout.decode("m3|x|-,-,-||hold=0a0|").orElseThrow();
        check("a cell too high still reads back, for the flight check to refuse", ShipLayout.decode(high.encode()).orElseThrow().equals(high));
        for (String bad : new String[]{"m1|x|-,-||hold=z0b", "m2|x|-,-,-||hold=z0b|", "m3|x|-,-,-||hold=c0b|", "m3|x|-,-||hold=z0b", "m3|x|-,-,-||hold=z0b,z0b|"})
            check("refused: " + bad, ShipLayout.decode(bad).isEmpty());
        // A flagship from end to end: a line of holds down the middle, a wing of them to each side.
        ShipLayout flag = classC();
        String before = flag.encode();
        Rooms.Shell was = Rooms.of(flag);
        for (int z = ShipClass.C.z0; z < ShipClass.C.z0 + 15; z++) if (flag.at(2, 2, z).isEmpty()) flag = flag.place(new Placed("hold", 2, 2, z));
        for (int x = ShipClass.C.x0; x < ShipClass.C.x0 + 9; x++) if (flag.at(x, 2, -4).isEmpty()) flag = flag.place(new Placed("hold", x, 2, -4));
        check("it is all inside class C: " + FlightCheck.of(flag, ALL), !codes(FlightCheck.of(flag, ALL)).contains(Code.OUTSIDE) && !codes(FlightCheck.of(flag, ALL)).contains(Code.LOOSE));
        wholeInside(flag.withName("Flagship"));
        check("its code is read back", ShipLayout.decode(flag.encode()).orElseThrow().equals(flag) && flag.encode().startsWith("m3|"));
        Rooms.Shell now = Rooms.of(flag);
        check("adding on doesn't move the rooms there were", now.entry().equals(was.entry()) && now.posts().helm().equals(was.posts().helm())
                && was.pieces().keySet().stream().allMatch(q -> now.at(q.x(), q.y(), q.z()) != null) && !before.startsWith("m3|"));
        check("a ship that reaches out over its deck wants room, and one from before doesn't", dev.primordia.core.voyage.ship.DeckRules.far(flag) && !dev.primordia.core.voyage.ship.DeckRules.far(classC())
                && dev.primordia.core.voyage.ship.DeckRules.FAR == 31);
        ShipLayout outside = classC().place(new Placed("hold", 2, 2, 11));
        check("a cell further is outside", codes(FlightCheck.of(outside, ALL)).contains(Code.OUTSIDE));
    }

    /** What the vaults and the small equipment do, and that two of a sort don't add up. */
    static void equipment() {
        ShipStats plain = ShipStats.of(DART);
        check("a ship without them is the plain one", plain.found() == 100 && plain.em() == 100 && plain.lock() == 100 && plain.refill() == 100);
        java.util.function.Function<String[], ShipStats> with = ids -> {
            ShipLayout l = DART;
            for (String id : ids) l = l.place(Snap.points(l, id, 0, false).get(0));
            return ShipStats.of(l);
        };
        check("a Baffle hides a ship", with.apply(new String[]{"baffle_2"}).found() == 70);
        check("a vault with it hides it no better", with.apply(new String[]{"baffle_2", "barrow_vault"}).found() == 70 && with.apply(new String[]{"barrow_vault"}).found() == 90);
        check("Corsairs find it as much less", Math.abs(VoidRules.corsairChance(2, 70) - 0.07) < 1e-9 && VoidRules.corsairChance(2, 100) == VoidRules.corsairChance(2));
        ShipStats net = with.apply(new String[]{"grounding_mesh"});
        check("a Grounding mesh halves an EM stun, and helps any shield", net.em() == 50 && net.refill() == 110 && Combat.knockTicks(100, net.em()) == Combat.KNOCK_TICKS / 2
                && Combat.knockTicks(100, 100) == Combat.KNOCK_TICKS);
        check("Chaff pods slow a lock", Combat.lockTicks(with.apply(new String[]{"chaff_pods"}).lock(), 100) == Combat.LOCK_TICKS * 3 / 2 && Combat.lockTicks(100, plain.aim()) == Combat.LOCK_TICKS);
        ShipStats keen = with.apply(new String[]{"hunch"});
        check("an Aiming Scope takes a quarter off any lock", Combat.lockTicks(100, 100, true) == 30 && Combat.lockTicks(100, 50, true) == 15 && Combat.lockTicks(150, 100, true) == 45 && Combat.lockTicks(100, 100, false) == Combat.LOCK_TICKS);
        check("a Range Finder reaches a quarter farther, and never past the farthest", Combat.turretRange(Combat.TURRET_RANGE, true) == 40 && Combat.turretRange(60, true) == Combat.FARTHEST && Combat.turretRange(70, true) == 70 && Combat.turretRange(32, false) == 32);
        check("a Shell Hoist halves what a volley costs, rounded up", Combat.volleyEnergy(4, true) == 2 && Combat.volleyEnergy(5, true) == 3 && Combat.volleyEnergy(5, false) == 5);
        check("a Watch Bell hears as far as a lookout of one pip, and a better lookout farther", CrewWork.calls(0, true) == 96 && CrewWork.calls(2, true) == 128 && CrewWork.calls(0, false) == 0 && CrewWork.calls(1, false) == CrewWork.BELL);
        check("a Hunch locks on in three quarters of the time", keen.aim() == 75 && keen.lock() == 100 && Combat.lockTicks(100, keen.aim()) == Combat.LOCK_TICKS * 3 / 4);
        check("a better Baffle hides a ship better", with.apply(new String[]{"baffle_1"}).found() == 85 && with.apply(new String[]{"baffle_3"}).found() == 50);
        check("the great Outrigger mount is one more slot", with.apply(new String[]{"outrigger_mount_2"}).belt() == plain.belt() + 1);
        check("a Seed reactor makes 2 beside the reactor", with.apply(new String[]{"seed_reactor"}).powerMade() == plain.powerMade() + 2);
        check("an Outrigger mount is a belt slot", with.apply(new String[]{"outrigger_mount_1"}).belt() == plain.belt() + 1);
        ShipLayout two = DART;
        for (int i = 0; i < 2; i++) two = two.place(Snap.points(two, "seed_reactor", 0, false).get(0));
        java.util.Set<String> all = new java.util.HashSet<>(Yards.everything());
        all.remove(dev.primordia.core.voyage.ship.ModuleVariant.WITHHELD);
        List<String> held = Modules.ids().stream().filter(id -> Modules.get(id).orElseThrow().withheld()).toList();
        check("eight parts are held back: " + held, held.size() == 8);
        for (String id : held) check(id + " can't be built, by anyone", !FlightCheck.available(Modules.get(id).orElseThrow(), all));
        ShipLayout has = DART.place(Snap.points(DART, "seed_reactor", 0, false).get(0));
        check("a held back part can't be added", FlightCheck.of(has, all).stream().anyMatch(i -> i.code() == Code.LOCKED));
        check("but a ship that has it keeps it", FlightCheck.of(has, all, has, FlightCheck.Aboard.NOTHING).stream().noneMatch(i -> i.code() == Code.LOCKED));
        check("the marks beside it leave it out", !Lines.marks("puffin_bridge_1").contains("puffin_bridge_3") && Lines.marks("puffin_bridge_3").contains("puffin_bridge_3"));
        check("one Seed reactor a ship", FlightCheck.of(two, Yards.everything()).stream().anyMatch(i -> i.code() == Code.TOO_MANY));
    }

    /** Every maker makes every sort of room, in its own size, and each does the work of its plain one. */
    static void makersRooms() {
        Object[][] sorts = {{"berth", "quarters", 1, 2}, {"quarters", "quarters", 1, 2}, {"bunk_room", "bunk_room", 1, 2}, {"galley", "galley", 2, 3}, {"workshop", "workshop", 1, 2}, {"lab", "lab", 1, 2},
                {"sick_bay", "sick_bay", 1, 2}, {"engine_room", "engine_room", 1, 3}, {"chart_room", "chart_room", 1, 2}, {"helm_room", "engine_station", 1, 2}, {"gunnery_room", "gunnery", 2, 2},
                {"pen", "pen", 2, 2}, {"store", "hold", 1, 1}, {"cargo_hall", "deep_hold", 2, 2}, {"armoury", null, 1, 2}, {"stair", null, 1, 1}};
        for (Inside maker : Inside.values()) if (maker != Inside.PLAIN) for (Object[] sort : sorts) {
            String id = maker.id + "_" + sort[0];
            ModuleVariant v = Modules.get(id).orElseThrow(() -> new AssertionError("no " + id));
            check(id + " is as big as it should be", v.size().wide() == (int) sort[2] && v.size().length() == (int) sort[3] && v.size().high() == 1 && v.inside() == maker && !v.withheld());
            ModuleVariant plain = Modules.get(sort[1] == null ? "cabin" : (String) sort[1]).orElseThrow();
            check(id + " does what the plain one does", v.kind() == plain.kind() && v.room() == plain.room() && (sort[1] == null || v.gives().equals(plain.gives()) && v.power() == plain.power() && v.needs().equals(plain.needs())));
            ShipLayout l = ShipLayout.empty(id).place(new Placed(id, 1, 1, 1)).place(new Placed("bay_door", 1, 1, 0, 2, false)).place(new Placed("cabin", 1, 2, 1));
            Rooms.Shell r = Rooms.of(l);
            check(id + " has all its cells, and a ladder up", r.rooms() == v.size().cells() + 2 && r.pieces().containsValue(Rooms.Piece.LADDER));
            if (v.kind() == ModuleKind.HOLD) check(id + " opens the ship's hold", r.pieces().containsValue(Rooms.Piece.BAY));
            if (v.kind() == ModuleKind.STATION) check(id + " has its console", r.pieces().containsValue(Rooms.Piece.CONSOLE) && r.posts().console() != null);
        }
        check("an armoury holds nine", Modules.get("iron_armoury").orElseThrow().gives().cargo() == 9);
    }

    /** The parts sized after another game's build a ship laid out cell for cell like that game's first one, and it can be walked through. */
    static void counterparts() {
        ShipLayout l = ShipLayout.empty("Wayfarer");
        for (Object[] m : new Object[][]{{"finch_cockpit_1", 2, 1, 6}, {"dome_bunk_room", 2, 1, 4}, {"dome_bunk_room", 2, 1, 2}, {"pulseheart_reactor_1", 2, 1, 1}, {"slipstone_drive_1", 2, 1, 0},
                {"gourd_cell_2", 3, 1, 2}, {"pearl_engine_5", 3, 1, 1}, {"drawbridge_bay_door", 2, 0, 5},
                {"handclasp_collar", 2, 2, 4}, {"glance_ward_shield_1", 2, 2, 2}, {"dome_top_fins", 2, 2, 1}, {"dome_window", 2, 2, 5}, {"pannier_hold_1", 2, 0, 3}, {"pannier_hold_1", 2, 0, 2},
                {"longthorn_cannon_1", 2, 2, 3}, {"stilt_gear_1", 2, 0, 0}, {"stilt_gear_1", 2, 0, 1}, {"stilt_gear_1", 2, 0, 4}})
            l = l.place(new Placed((String) m[0], (int) m[1], (int) m[2], (int) m[3]));
        l = l.place(new Placed("pearl_engine_5", 3, 1, 1).mirrored()).place(new Placed("gourd_cell_2", 3, 1, 2).mirrored());
        check("a ship of sized parts, part for part: " + FlightCheck.of(l, Yards.everything()), l.modules().size() == 20 && FlightCheck.flies(l, Yards.everything()));
        check("its collar on the roof has a hatch", Rooms.of(l).hatch() != null);
        wholeInside(l);
        // Hull shapes over it: a cowl on the front of the roof, a cap behind it, and a flank plate on each side. They hang together and it still flies.
        ShipLayout dressed = l.remove(l.at(2, 2, 5).orElseThrow());
        for (Placed p : List.of(new Placed("dome_low_cowl", 2, 2, 5), new Placed("dome_low_side_run", 3, 1, 4), new Placed("dome_low_side_run", 3, 1, 4).mirrored(), new Placed("dome_low_side_cowl", 3, 1, 5), new Placed("dome_low_side_cowl", 3, 1, 5).mirrored()))
            dressed = dressed.place(p);
        check("hull shapes close it in: " + FlightCheck.of(dressed, Yards.everything()), dressed.modules().size() == 24 && FlightCheck.flies(dressed, Yards.everything()));
        ShipLayout big = classC();
        for (String id : Modules.BUNDLED) if (Modules.get(id).orElseThrow().kind() == ModuleKind.STRUCTURE) check(id + " goes on a ship", Snap.best(big, id).isPresent());
        // Every big part with an inside, on a ship big enough for it.
        for (String id : Modules.BUNDLED) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (v.size().cells() == 1 || !v.kind().room()) continue;
            ShipLayout of = Set.of(ModuleKind.COCKPIT, ModuleKind.REACTOR, ModuleKind.BAY_DOOR).contains(v.kind()) ? without(classC(), v.kind()) : classC();
            boolean any = false;
            for (Placed p : Snap.points(of, id, 0, false)) {
                ShipLayout with = of.place(p).withName(id);
                if (Rooms.walked(with, true).stream().noneMatch(p::equals)) continue;
                any = true;
                wholeInside(with);
                if (v.kind() == ModuleKind.COCKPIT) check(id + " has one helm", Rooms.of(with).pieces().values().stream().filter(x -> x == Rooms.Piece.HELM).count() == 1);
                break;
            }
            check(id + " can be walked into somewhere", any);
        }
    }

    private static ModuleVariant module(String json) {
        return ModuleVariant.read(JsonParser.parseString(json));
    }

    private static final String ALL_SIDES = "\"join\": [\"back\", \"front\", \"left\", \"right\", \"up\", \"down\"]";

    /** Modules of several cells: one piece to place, join, turn, mirror, move, take off and save. */
    static void bigModules() {
        String end = ", \"class\": \"A\", \"mass\": 10, \"cost\": {\"minecraft:iron_ingot\": 1}, \"boxes\": [[0, 0, 0, 16, 16, 16, \"hull\"]]}";
        for (String size : List.of("[0, 1, 1]", "[1, 8, 1]", "[1, 1]")) check("not a size: " + size, !reads("{\"kind\": \"structure\", \"name\": \"x\", \"size\": " + size + ", " + ALL_SIDES + end));
        Modules.REGISTRY.load(Map.of(
                "test:beam", module("{\"kind\": \"structure\", \"name\": \"Beam\", \"size\": [1, 1, 3], " + ALL_SIDES + end),
                "test:slab", module("{\"kind\": \"structure\", \"name\": \"Slab\", \"size\": [2, 1, 2], " + ALL_SIDES + end),
                "test:deck", module("{\"kind\": \"cabin\", \"name\": \"Deck\", \"size\": [3, 1, 2], " + ALL_SIDES + end),
                "test:tower", module("{\"kind\": \"cabin\", \"name\": \"Tower\", \"size\": [1, 2, 1], " + ALL_SIDES + end),
                "test:bridge", module("{\"kind\": \"cockpit\", \"name\": \"Bridge\", \"size\": [3, 1, 2], \"open\": \"front\", \"gives\": {\"seats\": 2, \"belt\": 2}, \"join\": [\"back\", \"down\"]" + end),
                "test:engine", module("{\"kind\": \"engine\", \"name\": \"Long engine\", \"size\": [1, 1, 2], \"open\": \"back\", \"gives\": {\"thrust\": 6}, \"join\": [\"front\"]" + end)));
        try {
            Placed beam = new Placed("test:beam", 2, 1, 2);
            check("a beam fills three cells along", beam.cells().equals(List.of(new ShipLayout.Cell(2, 1, 2), new ShipLayout.Cell(2, 1, 3), new ShipLayout.Cell(2, 1, 4))));
            boolean same = true, twice = true, first = true;
            for (String id : List.of("test:beam", "test:slab", "test:bridge", "test:tower")) for (int turn = 0; turn < 4; turn++) for (boolean flip : new boolean[]{false, true}) {
                Placed p = new Placed(id, 2, 1, 3, turn, flip);
                int in = 0;
                for (int x = -4; x < 9; x++) for (int y = -2; y < 5; y++) for (int z = -4; z < 11; z++) if (p.at(x, y, z)) in++;
                same &= in == p.size().cells() && new HashSet<>(p.cells()).size() == in && p.cells().stream().allMatch(c -> p.at(c.x(), c.y(), c.z()));
                first &= p.cells().get(0).equals(new ShipLayout.Cell(2, 1, 3));
                Placed m = p.mirrored();
                twice &= m.mirrored().equals(p) && p.cells().stream().allMatch(c -> m.at(2 * ShipLayout.MIDDLE - c.x(), c.y(), c.z()));
            }
            check("its cells and whether it fills one agree, any way round", same);
            check("its first cell is where it was put", first);
            check("the mirror image fills the mirrored cells", twice);

            // Placing and joining.
            ShipLayout l = ShipLayout.empty("Long").place(beam);
            check("it is found at each of its cells", l.at(2, 1, 4).equals(l.at(2, 1, 2)) && l.at(2, 1, 5).isEmpty() && l.modules().size() == 1);
            ShipLayout two = l.place(new Placed("truss", 3, 1, 4));
            check("what lies against its far end is joined to it", !codes(FlightCheck.of(two, ALL)).contains(Code.LOOSE) && l.touching(beam).isEmpty() && two.touching(beam).size() == 1);
            check("another in one of its cells takes its place", two.place(new Placed("truss", 2, 1, 3)).modules().size() == 2 && two.place(new Placed("truss", 2, 1, 3)).at(2, 1, 2).isEmpty());
            boolean good = true;
            for (String id : List.of("test:beam", "test:slab", "test:deck", "test:tower", "test:engine")) for (int turn = 0; turn < 4; turn++) for (Placed p : Snap.points(DART, id, turn, false))
                good &= DART.free(p, null) && p.cells().stream().allMatch(c -> ShipClass.A.holds(c.x(), c.y(), c.z())) && !codes(FlightCheck.of(DART.place(p), ALL)).contains(Code.LOOSE)
                        && DART.place(p).modules().size() == DART.modules().size() + 1;
            check("every gold point has room for all of it", good);
            check("it goes in by whichever cell fits", Snap.at(l, "test:beam", 2, 1, 1, 0, false).filter(p -> p.at(2, 1, 1)).isPresent());
            check("and not where nothing does", Snap.at(l.place(new Placed("plate", 2, 2, 2)), "test:beam", 2, 1, 3, 0, false).isEmpty());
            Placed over = new Placed("test:deck", 1, 1, 5), side = new Placed("test:slab", 3, 1, 2);
            check("one over the centre line is its own twin", Snap.placed(l, over, true).equals(List.of(over)));
            List<Placed> pair = Snap.placed(l, side, true);
            check("one beside it has a twin", pair.size() == 2 && pair.get(1).at(1, 1, 2) && pair.get(1).at(0, 1, 3) && !pair.get(1).over(beam));

            // The flight check.
            ShipLayout crossed = new ShipLayout("x", List.of(beam, new Placed("truss", 2, 1, 4)), List.of(), -1, -1);
            check("two in one cell are an error", codes(FlightCheck.of(crossed, ALL)).contains(Code.OVERLAP) && !codes(FlightCheck.of(l, ALL)).contains(Code.OVERLAP));
            check("but let be on a ship that has them already", !codes(FlightCheck.of(crossed.withName("y"), ALL, crossed, Aboard.NOTHING)).contains(Code.OVERLAP));
            check("nothing new goes inside one that is there already", codes(FlightCheck.of(crossed, ALL, l, Aboard.NOTHING)).contains(Code.OVERLAP));
            check("one with its end out of the box is outside", codes(FlightCheck.of(ShipLayout.empty("x").place(new Placed("test:beam", 2, 1, 5)), ALL)).contains(Code.OUTSIDE));
            ShipLayout burn = ShipLayout.empty("x").place(new Placed("test:engine", 2, 1, 1));
            check("an engine is blocked at its back end only", codes(FlightCheck.of(burn.place(new Placed("truss", 2, 1, 0)), ALL)).contains(Code.BLOCKED)
                    && !codes(FlightCheck.of(burn.place(new Placed("truss", 3, 1, 2)), ALL)).contains(Code.BLOCKED));

            // Moving, swapping, taking off, saving.
            ShipLayout moved = Snap.moved(two, Set.of(two.at(2, 1, 2).orElseThrow()), 0, 0, 1).orElseThrow();
            check("it moves as one", moved.at(2, 1, 5).isPresent() && moved.at(2, 1, 2).isEmpty() && Snap.moved(two, Set.of(two.at(2, 1, 2).orElseThrow()), 1, 0, 0).isEmpty());
            check("a bigger one swaps in only where it fits", two.swap(two.at(3, 1, 4).orElseThrow(), "test:beam").isPresent()
                    && two.place(new Placed("truss", 3, 1, 5)).swap(two.at(3, 1, 4).orElseThrow(), "test:beam").isEmpty());
            check("taking any cell off takes it off", WalkRules.take(two, 2, 1, 3, false).orElseThrow().modules().size() == 1);
            for (int turn = 0; turn < 4; turn++) {
                ShipLayout t = DART.place(new Placed("test:slab", 2, 2, 4, turn, turn > 1)).withCoats(List.of(new ShipLayout.Coat(2, 2, 4, 0x123456, -1, -1)));
                check("a code brings it back, paint and all, turned " + turn, ShipLayout.decode(t.encode()).orElseThrow().equals(t) && t.coats().size() == 1);
            }

            // Inside and out.
            ShipLayout ship = new ShipLayout("Wide", DART.modules().stream().filter(p -> !p.id().equals("cockpit") && !p.id().equals("docking_collar")).toList(), DART.belt(), -1, -1)
                    .place(new Placed("test:deck", 1, 1, 4)).place(new Placed("test:bridge", 1, 1, 6)).place(new Placed("test:tower", 2, 2, 4));
            Rooms.Shell in = Rooms.of(ship);
            wholeInside(ship);
            wholeInside(ship.place(new Placed("docking_collar", 0, 1, 4, 0, true)));
            check("one helm, in the middle of the bridge", in.pieces().values().stream().filter(p -> p == Rooms.Piece.HELM).count() == 1
                    && (int) ((in.posts().helm().x()) / Rooms.ACROSS) == 2 - Rooms.CELL_X);
            check("a room for every cell", in.rooms() >= 3 + 6 + 2 + 6);
            for (Placed p : ship.modules()) for (Placed q : ship.modules()) {
                Placed h = q.heart();
                double[] at = Land.Frame.of(p, ShipMesh.middle(ship, p)).at((h.x() - Rooms.CELL_X) * Rooms.ACROSS + 3, h.y() * Rooms.UP + 2.5, (h.z() - Rooms.CELL_Z) * Rooms.ACROSS + 3), is = ShipMesh.middle(ship, q);
                if (Math.abs(at[0] - is[0]) + Math.abs(at[1] - is[1]) + Math.abs(at[2] - is[2]) > 1e-4) check("the middle of " + q + " is where its room is", false);
            }
            check("it has a model", ShipMesh.model(ship).faces().size() > ShipMesh.model(DART).faces().size() / 2);
        } finally {
            Modules.REGISTRY.load(Map.of());
        }
        check("the mod's own modules are back", Modules.get("test:beam").isEmpty() && Modules.get("cockpit").isPresent());
    }

    /** Every two modules that are joined look joined: no light between them. */
    static void joins() {
        List<ShipLayout> ships = new ArrayList<>(List.of(DART, classB(), classC()));
        for (Hull h : Hull.values()) ships.add(ShipLayout.starter(h));
        Random rnd = new Random(31);
        for (int i = 0; i < 60; i++) ships.add(anyShip(rnd));
        for (int i = 0; i < ships.size(); i++) {
            ShipLayout l = ships.get(i);
            int pairs = 0, apart = 0;
            for (Placed p : l.modules()) for (Side s : new Side[]{Side.RIGHT, Side.UP, Side.FRONT}) {
                Placed q = l.at(p.x() + s.x, p.y() + s.y, p.z() + s.z).orElse(null);
                if (q == null || !p.joins(s) || !q.joins(s.opposite()) || ShipMesh.cells(p).isEmpty() || ShipMesh.cells(q).isEmpty()) continue;
                pairs++;
                if (!ShipMesh.meet(l, p, q)) apart++;
            }
            check("ship " + i + " has no gaps: " + apart + " of " + pairs, apart == 0);
        }
        // Alone, a module shows its own boxes and none of the ones that join it to others; only what they hide of each other goes.
        for (String id : List.of("cockpit", "cabin", "hold", "wing", "ember_engine", "star_drive")) {
            int own = ModuleSkin.current().faces(id).size(), seen = ShipMesh.model(new ShipLayout("x", List.of(new Placed(id, 2, 1, 4)), List.of(), -1, -1)).faces().size();
            check(id + " alone looks as it did: " + seen + " of " + own, seen <= own && seen > own * 0.6);
        }
        flush(ships);
        for (ShipLayout l : ships.subList(0, 12)) {
            List<Placed> turned = new ArrayList<>(l.modules());
            java.util.Collections.reverse(turned);
            check("the order of a ship's modules doesn't change its look", look(l).equals(look(new ShipLayout(l.name(), turned, l.belt(), -1, -1))));
        }
        for (String id : Modules.ids()) for (ModuleVariant.Joint j : Modules.joints(id)) {
            int n = Modules.get(id).orElseThrow().boxes().size();
            check(id + "'s joints hide what it has", j.hide().stream().allMatch(i -> i >= 0 && i < n));
            for (ShipMesh.Box b : j.boxes()) if (b.mat() != ShipMesh.Mat.FLAME) {
                // A mast, a probe, an engine's nozzle or the ends of a row of leg pods stand further out, and only while nothing is there.
                ModuleVariant.Size z = Modules.get(id).orElseThrow().size();
                double up = j.with().equals("open") && j.sides().equals(Set.of(Side.UP)) ? 9 : 1.5, on = j.with().equals("open") && j.sides().equals(Set.of(Side.FRONT)) ? 7 : 1.5;
                double back = j.with().equals("open") && j.sides().equals(Set.of(Side.BACK)) ? Modules.get(id).orElseThrow().kind() == ModuleKind.GEAR ? 7 : 3 : 1.5;
                // A cockpit's belly and flanks may bulge out of its cells too: a wide head is broader than the neck it sits on.
                boolean bulges = Modules.get(id).orElseThrow().kind() == ModuleKind.COCKPIT && j.with().equals("open");
                double down = bulges && j.sides().equals(Set.of(Side.DOWN)) ? 5.5 : 1.5, left = bulges && j.sides().equals(Set.of(Side.LEFT)) ? 5.5 : 1.5, right = bulges && j.sides().equals(Set.of(Side.RIGHT)) ? 5.5 : 1.5;
                // A bay door's frame stands before its way out, which is always clear, and up past its cell: the doorway is taller than a deck.
                if (Modules.get(id).orElseThrow().kind() == ModuleKind.BAY_DOOR && j.with().equals("open") && j.sides().equals(Set.of(Modules.get(id).orElseThrow().open()))) {
                    up = 11.5;
                    right = Math.max(right, 2.5);
                }
                check(id + "'s joints stay by its cell", b.x0() >= -left && b.y0() >= -down && b.z0() >= -back && b.x1() <= 16 * z.wide() + right && b.y1() <= 16 * z.high() + up && b.z1() <= 16 * z.length() + on);
            }
        }
        // Every bay door has a doorway to walk through upright: a frame round it, and nothing of the module in it before the hinge.
        for (String id : Modules.ids()) {
            ModuleVariant v = Modules.get(id).orElseThrow();
            if (v.kind() != ModuleKind.BAY_DOOR) continue;
            ShipAnim.Anim hinge = v.boxes().stream().flatMap(x -> x.anims().stream()).filter(x -> x.on() == ShipAnim.On.RAMP && x.does() == ShipAnim.Does.SWING).findFirst().orElseThrow();
            boolean front = v.open() == Side.FRONT;
            float mid = hinge.at()[front ? 0 : 2], sill = hinge.at()[1], out = hinge.at()[front ? 2 : 0];
            float wide = (float) (dev.primordia.core.voyage.ShipDoor.WIDE * 4), high = (float) (dev.primordia.core.voyage.ShipDoor.HIGH * 8); // sixteenths of a cell 4 blocks wide and 2 high
            check(id + " opens to the front or the right", front || v.open() == Side.RIGHT);
            boolean clear = true, jambs = false, lintel = false, backed = false;
            for (ShipMesh.Box x : v.boxes()) {
                if (x.moves() != ShipMesh.Moves.STILL) continue;
                float a0 = front ? x.x0() : x.z0(), a1 = front ? x.x1() : x.z1(), o1 = front ? x.z1() : x.x1();
                clear &= !(o1 > out + 0.2f && a1 > mid - wide / 2 + 0.01f && a0 < mid + wide / 2 - 0.01f && x.y1() > sill + 0.01f && x.y0() < sill + high - 0.01f);
            }
            check(id + " has nothing of its own in its doorway", clear);
            for (ModuleVariant.Joint j : Modules.joints(id)) if (j.with().equals("open") && j.sides().equals(Set.of(v.open()))) for (ShipMesh.Box x : j.boxes()) {
                float a0 = front ? x.x0() : x.z0(), a1 = front ? x.x1() : x.z1(), o0 = front ? x.z0() : x.x0();
                jambs |= a1 <= mid - wide / 2 + 0.01f && x.y1() >= sill + high - 0.01f && x.y0() <= sill && o0 >= out - 0.01f;
                backed |= a0 <= mid - wide / 2 + 0.01f && a1 >= mid + wide / 2 - 0.01f && x.y0() <= sill + 0.01f && x.y1() >= sill + high - 0.01f;
                lintel |= a0 <= mid - wide / 2 && a1 >= mid + wide / 2 && Math.abs(x.y0() - (sill + high)) < 0.01f;
            }
            check(id + "'s frame is closed behind from sill to lintel, so nobody sees through it from the roof", backed);
            check(id + " has a frame round a doorway two blocks wide and 2.6 high", jambs && lintel);
            // Its ramp is no wider than the doorway, or it would fold up through the jambs.
            check(id + "'s ramp fits between its jambs", v.boxes().stream().filter(x -> x.moves() == ShipMesh.Moves.RAMP).allMatch(x -> (front ? x.x0() : x.z0()) >= mid - wide / 2 - 0.05f && (front ? x.x1() : x.z1()) <= mid + wide / 2 + 0.05f)); // pieces that slide past each other lie a hair apart
        }
        check("the frame doesn't change", ShipMesh.model(DART).seats().length == ShipStats.of(DART).seats());
    }

    /** Nothing on a hull flickers: no two faces lie in one plane over each other, on any part, any two parts together, or a whole ship. */
    private static void flush(List<ShipLayout> ships) {
        List<ShipLayout> all = new ArrayList<>(ships);
        List<String> ids = new ArrayList<>(Modules.ids());
        java.util.Collections.sort(ids);
        Random rnd = new Random(77);
        int pairs = 0;
        for (int i = 0; i < ids.size(); i++) {
            Placed one = new Placed(ids.get(i), 2, 1, 3);
            all.add(new ShipLayout(one.id(), List.of(one), List.of(), -1, -1));
            // Beside, over and before it in turn, with a part that joins it there: a new part is tried without being named here.
            ModuleVariant.Size z = one.size();
            for (int t = 0; t < 40; t++) {
                int d = (i + t) % 3;
                Placed two = new Placed(ids.get(rnd.nextInt(ids.size())), 2 + (d == 0 ? z.wide() : 0), 1 + (d == 1 ? z.high() : 0), 3 + (d == 2 ? z.length() : 0), rnd.nextInt(4), rnd.nextBoolean());
                ShipLayout l = new ShipLayout(one.id() + " and " + two.id(), List.of(one, two), List.of(), -1, -1);
                if (one.over(two) || l.touching(one).isEmpty()) continue;
                all.add(l);
                pairs++;
                break;
            }
        }
        check("most parts were tried with another: " + pairs + " of " + ids.size(), pairs > ids.size() * 0.8);
        List<String> bad = all.parallelStream().flatMap(l -> HullFlush.of(ShipMesh.model(l)).stream().limit(1).map(f -> l.name() + ": " + f)).toList();
        check("no surfaces flicker through each other: " + bad.size() + " of " + all.size() + ", such as " + bad.stream().limit(3).toList(), bad.isEmpty());

        // A strip made to lie a hair out from its plate still does.
        Modules.REGISTRY.load(Map.of("test:strip", module("{\"kind\": \"structure\", \"name\": \"Strip\", " + ALL_SIDES
                + ", \"class\": \"A\", \"mass\": 10, \"cost\": {\"minecraft:iron_ingot\": 1}, \"boxes\": [[0, 0, 0, 16, 16, 16, \"hull\"], [4, 1, 4, 8, 16.01, 8, \"trim\"]]}")));
        try {
            float plate = -1000, strip = -1000;
            for (ShipMesh.Face f : ShipMesh.model(new ShipLayout("x", List.of(new Placed("test:strip", 2, 1, 3)), List.of(), -1, -1)).faces()) if (f.side() == 'u') {
                if (f.box().mat() == ShipMesh.Mat.HULL) plate = Math.max(plate, f.corners()[0][1]);
                if (f.box().mat() == ShipMesh.Mat.TRIM) strip = Math.max(strip, f.corners()[0][1]);
            }
            check("a strip a hair out from its plate stays in front: " + strip + " over " + plate, plate > -1000 && strip - plate >= 0.05f);
        } finally {
            Modules.REGISTRY.load(Map.of());
        }
    }

    private static java.util.Set<String> look(ShipLayout l) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (ShipMesh.Face f : ShipMesh.model(l).faces()) out.add(f.side() + java.util.Arrays.deepToString(f.corners()));
        return out;
    }

    /** Engines against mass, a throttle that stays, a drift in the Deep, and never a tick that jumps. */
    /** Speed you can feel: wind, a wider view, bent light and the engines' sound all follow the ship, within their limits. */
    static void feels() {
        // The burn is a cone, not a box: from the nozzle, narrowing to a point, brightest at the nozzle.
        java.util.List<float[]> box = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) box.add(new float[]{(i & 1) * 4 - 2, (i >> 1 & 1) * 4 - 2, (i >> 2 & 1) * -20});
        var plume = dev.primordia.core.voyage.ship.Plume.of(box, new float[]{0, 0, 0}, new float[]{0, 0, -1});
        check("a flame box burns as a plume from its nozzle: " + plume, Math.abs(plume.length() - 20) < 1e-4 && Math.abs(plume.base()[2]) < 1e-4
                && Math.abs(plume.base()[0]) < 1e-4 && Math.abs(plume.radius() - 2) < 1e-3);
        check("it narrows to nothing and fades at its tail", dev.primordia.core.voyage.ship.Plume.width(1, 0, 3, 1) < 1e-6 && dev.primordia.core.voyage.ship.Plume.light(1, 0) < 1e-6
                && dev.primordia.core.voyage.ship.Plume.light(0, 0) == 1 && dev.primordia.core.voyage.ship.Plume.width(0.2, 1, 3, 1) > 0);
        check("no wind past a slow ship, and most at top speed", dev.primordia.core.voyage.ship.SpeedFeel.wind(0.3, false) == 0
                && dev.primordia.core.voyage.ship.SpeedFeel.wind(1, false) > dev.primordia.core.voyage.ship.SpeedFeel.wind(0.7, false)
                && dev.primordia.core.voyage.ship.SpeedFeel.wind(1, true) <= 1);
        boolean wider = true;
        for (double v = 0; v <= 1.4; v += 0.05) for (boolean b : new boolean[]{false, true})
            wider &= dev.primordia.core.voyage.ship.SpeedFeel.wider(v, b) <= dev.primordia.core.voyage.ship.SpeedFeel.MOST_WIDER + 1e-9 && dev.primordia.core.voyage.ship.SpeedFeel.wider(v, b) >= 0;
        check("the view never widens past eight degrees", wider && dev.primordia.core.voyage.ship.SpeedFeel.wider(1.35, true) > 7.9);
        check("the stars keep still under 60% of top speed", dev.primordia.core.voyage.ship.SpeedFeel.bend(0.59, false, 0) == 0
                && dev.primordia.core.voyage.ship.SpeedFeel.bend(1, true, 1) < 0.7);
        double ahead = dev.primordia.core.voyage.ship.SpeedFeel.seen(0.5, 0.4), behind = dev.primordia.core.voyage.ship.SpeedFeel.seen(-0.5, 0.4);
        check("stars ahead bunch toward the nose, and behind spread out", ahead > 0.5 && behind > -0.5 && dev.primordia.core.voyage.ship.SpeedFeel.seen(1, 0.4) == 1
                && Math.abs(dev.primordia.core.voyage.ship.SpeedFeel.seen(-1, 0.4) + 1) < 1e-9 && dev.primordia.core.voyage.ship.SpeedFeel.seen(0.3, 0) == 0.3);
        int blue = dev.primordia.core.voyage.ship.SpeedFeel.tint(0xC8C8C8, dev.primordia.core.voyage.ship.SpeedFeel.shift(1, 0.4)),
                red = dev.primordia.core.voyage.ship.SpeedFeel.tint(0xC8C8C8, dev.primordia.core.voyage.ship.SpeedFeel.shift(-1, 0.4));
        check("ahead is bluer and behind redder", (blue & 255) > (blue >> 16 & 255) && (red >> 16 & 255) > (red & 255));
        check("a ship coming sounds higher than one going", dev.primordia.core.voyage.ship.SpeedFeel.passing(-20) > 1 && dev.primordia.core.voyage.ship.SpeedFeel.passing(20) < 1
                && dev.primordia.core.voyage.ship.SpeedFeel.passing(0) == 1 && dev.primordia.core.voyage.ship.SpeedFeel.passing(-1e9) <= 2);
        check("the burn rises with the throttle, and there is no wind in the Deep", dev.primordia.core.voyage.ship.SpeedFeel.thrustPitch(1, 1) > dev.primordia.core.voyage.ship.SpeedFeel.thrustPitch(0.2, 0.2)
                && dev.primordia.core.voyage.ship.SpeedFeel.windSound(1, false, true) == 0 && dev.primordia.core.voyage.ship.SpeedFeel.windSound(1, true, true) >= dev.primordia.core.voyage.ship.SpeedFeel.windSound(1, true, false)
                && dev.primordia.core.voyage.ship.SpeedFeel.deepPitch(1) < dev.primordia.core.voyage.ship.SpeedFeel.deepPitch(0));
        int drone = 0;
        for (int i = 0; i < 200; i++) drone = dev.primordia.core.voyage.ship.SpeedFeel.droned(drone, true);
        double tenSeconds = dev.primordia.core.voyage.ship.SpeedFeel.heard(drone);
        for (int i = 0; i < 50; i++) drone = dev.primordia.core.voyage.ship.SpeedFeel.droned(drone, true);
        double between = dev.primordia.core.voyage.ship.SpeedFeel.heard(drone);
        for (int i = 0; i < 10000; i++) drone = dev.primordia.core.voyage.ship.SpeedFeel.droned(drone, true);
        double longest = dev.primordia.core.voyage.ship.SpeedFeel.heard(drone);
        for (int i = 0; i < 60; i++) drone = dev.primordia.core.voyage.ship.SpeedFeel.droned(drone, false);
        check("a long burn fades to nothing for those aboard, and three seconds' rest brings it back",
                tenSeconds == 1 && between > 0 && between < 1 && longest == 0 && drone == 0 && dev.primordia.core.voyage.ship.SpeedFeel.heard(drone) == 1);
    }

    static void flies() {
        List<ShipLayout> ships = new ArrayList<>(List.of(DART, classB(), classC()));
        for (Hull h : Hull.values()) ships.add(ShipLayout.starter(h));
        for (ShipLayout l : ships) {
            ShipStats s = ShipStats.of(l);
            for (boolean air : new boolean[]{true, false}) {
                FlightRules.Craft c = FlightRules.craft(s, s.perTick(), air);
                double[] v = new double[3];
                double secs = FlightRules.seconds(s), jump = 0;
                int there = -1;
                for (int i = 0; i < 400; i++) {
                    double[] next = FlightRules.fly(v, new FlightRules.Stick(1, 0, 0, 0, 0), c, false);
                    jump = Math.max(jump, off(next, v));
                    v = next;
                    if (there < 0 && v[2] > s.perTick() * 0.95) there = i + 1;
                }
                check("top speed is its number: " + v[2] * 20 + " of " + s.speed(), Math.abs(v[2] * 20 - s.speed()) < 0.01);
                check("there in the time it says: " + there / 20.0 + " of " + secs, Math.abs(there / 20.0 - secs) < 0.2 && secs >= FlightRules.QUICK && secs <= FlightRules.SLOW);
                check("no tick adds more than an eighth of it", jump <= s.perTick() / 8 + 1e-9);
                double[] still = v.clone();
                int stop = 0;
                while (Math.hypot(still[0], still[2]) > s.perTick() * 0.05 && stop < 400) {
                    still = FlightRules.fly(still, new FlightRules.Stick(0, 0, 0, 0, 0), c, false);
                    stop++;
                }
                check("it stops by itself: " + stop, stop > 15 && stop < 90);
                // Everything at once, on a boost, stays under what the server lets through.
                double[] wild = v.clone();
                double most = 0;
                for (int i = 0; i < 90; i++) {
                    wild = FlightRules.fly(wild, new FlightRules.Stick(1, 1, 1, i * 3, -30), c, true);
                    most = Math.max(most, Math.sqrt(wild[0] * wild[0] + wild[1] * wild[1] + wild[2] * wild[2]));
                }
                check("a boost is faster and has an end: " + most / s.perTick(), most > s.perTick() && most <= s.perTick() * FlightRules.BOOST_TOP + 1e-9);
            }
            // Turned a quarter in the Deep it goes on the old way for a while; in air it comes round sooner.
            double[] deep = {0, 0, s.perTick()}, air = deep.clone();
            for (int i = 0; i < 10; i++) {
                deep = FlightRules.fly(deep, new FlightRules.Stick(1, 0, 0, 90, 0), FlightRules.craft(s, s.perTick(), false), false);
                air = FlightRules.fly(air, new FlightRules.Stick(1, 0, 0, 90, 0), FlightRules.craft(s, s.perTick(), true), false);
            }
            check("it drifts in the Deep: " + deep[2] + ", " + air[2], deep[2] > air[2] && deep[2] > s.perTick() * 0.3);
        }
        for (int mass = 60; mass < 1200; mass += 7) {
            ShipStats a = with(mass, 24, 80), b = with(mass + 7, 24, 80);
            check("more mass is never quicker", FlightRules.seconds(b) >= FlightRules.seconds(a));
        }
        check("an ordinary ship swings as before, a hauler slower and a racer quicker", FlightRules.swing(80) == 14 && FlightRules.swing(40) > 20 && FlightRules.swing(120) < 10);
        double at = 0;
        for (int i = 0; i < 40; i++) at = FlightRules.throttle(at, 1);
        check("the throttle goes to all of it and stays", at == 1 && FlightRules.throttle(at, 0) == 1);
        for (int i = 0; i < 40 && at > 0; i++) at = FlightRules.throttle(at, -1);
        check("it stops at nothing on its way back", at == 0 && FlightRules.throttle(at, -1) < 0);
        check("a ship turns best at a middling speed", FlightRules.turning(0.5) == 1 && Math.abs(FlightRules.turning(1) - FlightRules.FLAT_OUT) < 1e-9 && FlightRules.turning(0) < 1);
        double high = 30, down = 0;
        while (high > 0) {
            down = Math.min(0.9, down + 0.05);
            if (high < FlightRules.LOW) down = Math.min(down, FlightRules.sink(high));
            high -= down;
        }
        check("coming down by its jets it lands softly: " + down, FlightRules.rough(down) == 0 && FlightRules.rough(1) > 0 && FlightRules.rough(9) <= 0.05);
        double left = 0;
        for (int i = 0; i < 500; i++) left = FlightRules.refill(left, 1);
        check("two seconds' flight is saved up, no more: " + left, Math.abs(left - 48) < 1e-9);
        double went = 0;
        for (int i = 0; i < 2000; i++) {
            double go = Math.min(3, left);
            went += go;
            left = FlightRules.refill(left - go, 1);
        }
        check("messages can't fly it faster than a fifth over: " + went / 2000, went <= 2000 * 1.2 + 48);
    }

    /** The Chart room's Ledger: written only by a visit, one line a place, newest first; and the Lab's study mark. */
    static void ledger() {
        dev.primordia.core.voyage.Ledger l = dev.primordia.core.voyage.Ledger.EMPTY;
        var a = new dev.primordia.core.voyage.Ledger.Line("post:p1", "Ashfall", 3, false, java.util.Map.of("moonsalt", 40, "emberleaf", 22), "glowcap", 30, 5);
        var b = new dev.primordia.core.voyage.Ledger.Line("post:p2", "Brine", 5, false, java.util.Map.of("moonsalt", 55), "", 0, 0);
        var c = new dev.primordia.core.voyage.Ledger.Line("colony:t#1", "Cinder", 6, true, java.util.Map.of(), "moonsalt", 0, 12);
        l = l.seen(a).seen(b).seen(c);
        check("newest first", l.lines().get(0) == c && l.lines().get(2) == a);
        var a2 = new dev.primordia.core.voyage.Ledger.Line("post:p1", "Ashfall", 9, false, java.util.Map.of("moonsalt", 31), "glowcap", 34, 2);
        var again = l.seen(a2);
        check("a visit replaces that place's line and nothing else", again.lines().size() == 3 && again.lines().get(0) == a2 && again.lines().get(1) == c && again.lines().get(2) == b);
        check("the old ledger is unchanged", l.lines().get(2) == a);
        check("days ago", dev.primordia.core.voyage.Ledger.ago(12, a2) == 3 && dev.primordia.core.voyage.Ledger.ago(1, a2) == 0);
        var bySalt = again.by("moonsalt");
        check("sorted by a spice: who buys it best first, then who has it", bySalt.get(0) == b && bySalt.get(1) == a2 && bySalt.get(2) == c);
        check("no spice: as it was", again.by("") == again.lines());
        dev.primordia.core.voyage.Ledger full = dev.primordia.core.voyage.Ledger.EMPTY;
        for (int i = 0; i < dev.primordia.core.voyage.Ledger.KEPT + 5; i++)
            full = full.seen(new dev.primordia.core.voyage.Ledger.Line("post:" + i, "P" + i, i, false, java.util.Map.of(), "", 0, 0));
        check("it keeps the newest " + dev.primordia.core.voyage.Ledger.KEPT, full.lines().size() == dev.primordia.core.voyage.Ledger.KEPT && full.lines().get(0).place().equals("post:" + (dev.primordia.core.voyage.Ledger.KEPT + 4)));
        int mask = dev.primordia.core.progress.StudyLadder.Rung.MEET.bit() | dev.primordia.core.progress.StudyLadder.ABOARD;
        check("a Lab study is marked, and the ladder neither counts nor pays it", dev.primordia.core.progress.StudyLadder.aboard(mask)
                && dev.primordia.core.progress.StudyLadder.count(mask) == 1 && dev.primordia.core.progress.StudyLadder.pay(mask, dev.primordia.core.progress.StudyLadder.Rung.IMPRESS) == dev.primordia.core.progress.StudyLadder.Rung.IMPRESS.dna);
    }

    /** The view of the Chart table and the Lab's bench, and what hangs and stands in it, in large rooms and small ones. */
    static void litTables() {
        for (var from : java.util.List.of(ChartShots.CHART, ChartShots.LAB)) for (int deep = 1; deep <= 5; deep++) {
            java.util.Set<Rooms.Spot> floor = new java.util.HashSet<>();
            for (int x = 1; x <= deep; x++) for (int z = -2; z <= 2; z++) floor.add(new Rooms.Spot(x, 1, z));
            Rooms.Spot piece = new Rooms.Spot(0, 1, 0);
            var l = ChartShots.look(floor, piece, from).orElseThrow();
            check("the viewer stands over the floor", floor.contains(new Rooms.Spot((int) Math.floor(l.eye()[0]), 1, (int) Math.floor(l.eye()[2]))));
            check("it is as large as laid out with room enough, and smaller without: " + l.size(), deep >= 4 ? l.size() == 1 : l.size() <= 1 && l.size() > 0.3);
            for (var s : ChartShots.OTHERS) check("what hangs there is before the viewer", ahead(l, l.place(s.on(), s.right(), s.up())) > 0.2);
            check("and the picked one too", ahead(l, l.place(ChartShots.CHOSEN.on(), 0, 0)) > 0.2);
            var stands = ChartShots.stands(floor, piece, l, 9);
            check("never more stand there than there are places", stands.size() <= ChartShots.STANDING);
            for (var a : stands) {
                check("each stands on floor", floor.contains(new Rooms.Spot((int) Math.floor(a[0]), 1, (int) Math.floor(a[2]))));
                check("and before the viewer", ahead(l, a) >= 1.2);
                check("and apart", stands.stream().allMatch(b -> a == b || Math.hypot(a[0] - b[0], a[2] - b[2]) >= 0.8));
            }
            if (deep >= 4) check("a large room takes all three", stands.size() == ChartShots.STANDING);
        }
        check("no view without floor", ChartShots.look(java.util.Set.of(), new Rooms.Spot(0, 1, 0), ChartShots.LAB).isEmpty());
        check("one place has none beside it", ChartShots.beside(1, 0, java.util.List.of()).stream().allMatch(java.util.Objects::isNull));
        java.util.List<Integer> before = java.util.List.of();
        for (int i = 0; i < 12; i++) {
            var now = ChartShots.beside(6, i % 6, before);
            check("three others, none twice", new java.util.HashSet<>(now).size() == 3 && !now.contains(null) && !now.contains(i % 6));
            for (int k = 0; k < before.size(); k++) if (now.contains(before.get(k))) check("one that stays keeps its place", now.get(k).equals(before.get(k)));
            before = now;
        }
        double[] a = {0, 1, 0}, b = {2, 1, 0};
        check("the way goes from one to the other in a bow", ChartShots.way(a, b, 0, 1)[0] == 0 && ChartShots.way(a, b, 1, 1)[0] == 2 && ChartShots.way(a, b, 0.5, 1)[1] == 1.5);
        var d = dev.primordia.core.galaxy.deep.ChartGlow.disc();
        check("the disc is light enough to draw every frame: " + d.rgb().length, d.rgb().length > 500 && d.rgb().length < 9000);
    }

    /** How far before the viewer a place is. */
    private static double ahead(ChartShots.Look l, double[] at) {
        return (at[0] - l.eye()[0]) * l.ahead()[0] + (at[2] - l.eye()[2]) * l.ahead()[1];
    }

    /** A cockpit's stations: the pilot and the first {@code stations - 1} of gunner, operator and engine station work. */
    static void crewStations() {
        java.util.function.BiFunction<Integer, Integer, ShipStats> ship = (seats, stations) ->
                new ShipStats(10, 60, 0, 9, 0, seats, 3, 1, 5, 16, 60, 10, 6, 2, 400, 10, 0, 100, 480, 100, 100, 100, 100, 100, 100, java.util.Set.of(), stations);
        ShipStats open = ship.apply(5, 0), two = ship.apply(5, 2), three = ship.apply(5, 3), five = ship.apply(5, 5);
        check("no limit: every seat works", open.works(0, 4) && open.works(1, 4) && open.works(2, 4) && open.works(4, 4) && open.works(3, 4));
        check("the pilot always flies", two.works(0, 4));
        check("two: the pilot and the gunner", two.works(1, 4) && !two.works(2, 4) && !two.works(4, 4));
        check("three: gunner and operator, not the engine station", three.works(1, 4) && three.works(2, 4) && !three.works(4, 4));
        check("five: all three", five.works(1, 4) && five.works(2, 4) && five.works(4, 4));
        ShipStats small = ship.apply(3, 2);
        check("where the station seat is the operator's, it comes after the gunner", small.works(1, 2) && !small.works(2, 2));
        check("a seat the ship hasn't works nothing", !open.works(7, -1));
    }

    private static ShipStats with(int mass, int thrust, int turn) {
        return new ShipStats(mass, 60, 0, 9, 0, 2, 3, 1, 5, 16, turn, 10, 6, 2, 400, thrust, 0, 100, 480, 100, 100, 100, 100, 100, 100, java.util.Set.of(), 0);
    }

    private static double off(double[] a, double[] b) {
        double d = 0;
        for (int i = 0; i < 3; i++) d += (a[i] - b[i]) * (a[i] - b[i]);
        return Math.sqrt(d);
    }

    /** A ship someone else flies, over a line whose messages come late and in pairs: the game's own way, and ours. */
    static void glides() {
        double[] rough = new double[2], even = new double[2];
        for (int way = 0; way < 2; way++) {
            var glide = new dev.primordia.core.voyage.ship.Glide();
            Random rnd = new Random(9);
            double at = 0, yaw = 350, goal = 0, turned = 350, was = 0, most = 0, least = 1e9, behind = 0;
            int left = 0;
            for (int i = 0; i < 400; i++) {
                double x = 0.8 * i, h = 350 + 3 * i;
                // One tick in three brings nothing, and the next brings where it is by then. Headings come in 256ths of a circle.
                if (rnd.nextInt(3) > 0) {
                    goal = x;
                    turned = Math.floor(SteerRules.wrap(h) * 256 / 360) * 360 / 256;
                    left = 3;
                    glide.to(new double[]{at, 0, 0, yaw}, goal, 0, 0, turned);
                }
                double next = at, to = yaw;
                if (way == 0 && left > 0) {
                    next += (goal - at) / left;
                    to += SteerRules.wrap(turned - yaw) / left--;
                } else if (way == 1) {
                    double[] g = glide.step();
                    next = g[0];
                    to = yaw + SteerRules.wrap(g[3] - yaw);
                }
                if (i > 40) {
                    double step = next - at;
                    rough[way] = Math.max(rough[way], Math.abs(step - was));
                    even[way] = Math.max(even[way], Math.abs(to - yaw - 3));
                    behind = Math.max(behind, x - next);
                    least = Math.min(least, step);
                }
                was = next - at;
                at = next;
                yaw = to;
            }
            if (way == 1) check("a ship someone else flies never stops or goes back, and is not far behind: " + least + ", " + behind, least > 0.3 && behind < 0.8 * 6);
        }
        check("and goes far more evenly than the game's own way: " + rough[1] + " for " + rough[0], rough[1] < rough[0] * 0.4);
        check("and turns more evenly: " + even[1] + " for " + even[0], even[1] < even[0] * 0.6);
        var g = new dev.primordia.core.voyage.ship.Glide();
        g.to(new double[]{0, 60, 0, 170}, 10, 60, 0, -170);
        boolean past = false;
        double[] end = {};
        for (int i = 0; i < 60; i++) {
            end = g.step();
            past |= end[0] > 10.001 || end[3] > 190.01 || end[3] < 169.9;
        }
        check("it comes to rest where it was told, the short way round, and never swings past", !past && Math.abs(end[0] - 10) < 1e-3 && Math.abs(end[3] - 190) < 1e-3 && end[1] == 60);
        g.to(end, 500, 90, 3, 20);
        check("one that was moved far is just there", g.step()[0] == 500 && g.step()[3] == 20);
        g.letGo();
        g.to(new double[]{1, 2, 3, 4}, 1, 2, 3, 4);
        check("and one let go starts again from where it is", g.step()[0] == 1);
    }

    static void groups() {
        Set<Placed> all = new HashSet<>(DART.modules());
        List<int[]> ways = Snap.moves(DART, all);
        check("every way offered is one it can go", !ways.isEmpty() && ways.stream().allMatch(o -> Snap.moved(DART, all, o[0], o[1], o[2]).isPresent()));
        int[] w = ways.get(0);
        ShipLayout next = Snap.moved(DART, all, w[0], w[1], w[2]).orElseThrow();
        check("a whole ship moves as one", FlightCheck.flies(next, Set.of()) && next.modules().size() == all.size()
                && all.stream().allMatch(p -> next.modules().contains(p.to(p.x() + w[0], p.y() + w[1], p.z() + w[2], p.turn(), p.flip()))));
        check("and back again", new HashSet<>(Snap.moved(next, new HashSet<>(next.modules()), -w[0], -w[1], -w[2]).orElseThrow().modules()).equals(all));
        check("not out of the build space", Snap.moved(DART, all, 0, 0, 90).isEmpty() && Snap.moved(DART, all, 0, -9, 0).isEmpty());
        check("not onto another module", Snap.moved(DART, Set.of(DART.of(ModuleKind.COCKPIT).get(0)), 0, 0, -1).isEmpty());
        check("not off the ship", Snap.moved(DART, Set.of(DART.of(ModuleKind.COCKPIT).get(0)), 0, 2, 2).isEmpty());
        check("nothing picked moves nothing, nor does what isn't aboard", Snap.moved(DART, Set.of(), 0, 1, 0).isEmpty() && Snap.moved(DART, Set.of(new Placed("plate", 0, 2, 6)), 0, 1, 0).isEmpty());
        double[][] at = {{0, 0}, {10, 0}, {30, 1}, {0, 20}, {12, 11}};
        check("the stick goes to the next place that way", Snap.toward(at, 0, 0, 1, 0) == 1 && Snap.toward(at, 10, 0, 1, 0) == 2 && Snap.toward(at, 0, 0, 0, 1) == 3
                && Snap.toward(at, 30, 1, -1, 0) == 1);
        check("and stays where there is none", Snap.toward(at, 0, 0, -1, 0) == -1 && Snap.toward(at, 0, 0, 0, 0) == -1 && Snap.toward(new double[0][], 0, 0, 1, 0) == -1);
        List<Placed> places = Snap.points(DART, "ember_engine", 0, false);
        var faces = Snap.faces(DART, places);
        check("every place lights at least one face of the ship", places.stream().allMatch(p -> faces.stream().anyMatch(c -> c.x() == p.x() && c.y() == p.y() && c.z() == p.z()))
                && faces.stream().allMatch(c -> DART.at(c.x() + c.side().x, c.y() + c.side().y, c.z() + c.side().z).isPresent()) && new HashSet<>(faces).size() == faces.size());
    }

    /** The hall the Shipyard's screen shows a ship in: it can be seen from where the eye stands, and the ship keeps clear of whatever panel is open. */
    static void inTheHangar() {
        for (ShipClass c : ShipClass.values()) {
            var all = HangarBay.of(c);
            double a = HangarBay.across(c), b = HangarBay.along(c);
            check("a class " + c + " hall has room for the whole build space on its painted floor", a * 2 >= c.wide * ShipLayout.ACROSS && b * 2 >= c.length * ShipLayout.ACROSS);
            check("and a floor under all of it", floored(all, a, b));
            check("each of its faces has its four corners, a picture and colours", all.stream().allMatch(q -> q.at().length == 12 && q.uv().length == 8 && q.tint().length == 4 && !q.block().isEmpty()));
        }
        double[] none = HangarBay.shift(new HangarBay.Free(0, 0, 1, 1)), panel = HangarBay.shift(new HangarBay.Free(0, 0, 0.8, 1));
        check("the ship stands in the middle, and moves left for a panel at the right", none[0] == 0 && none[1] == 0 && panel[0] < 0 && panel[1] == 0);
        for (ShipLayout l : List.of(DART, ShipLayout.starter(Hull.ARK))) for (double[] f : new double[][]{{0, 0.05, 1, 0.9}, {0, 0.05, 0.78, 0.9}, {0.2, 0.05, 1, 0.9}, {0, 0.1, 0.45, 0.8}}) for (double aspect : new double[]{16 / 9.0, 4 / 3.0, 1.0}) {
            var free = new HangarBay.Free(f[0], f[1], f[2], f[3]);
            check(l.name() + " fits the free part of a screen " + aspect + " from every side", fitsFree(l, free, aspect));
        }
    }

    private static float up(HangarBay.Quad q) {
        float[] p = q.at();
        return (p[5] - p[2]) * (p[6] - p[3]) - (p[3] - p[0]) * (p[8] - p[5]);
    }

    private static boolean spans(HangarBay.Quad q, double x, double z) {
        float[] p = q.at();
        return Math.min(p[0], p[6]) <= x && Math.max(p[0], p[6]) >= x && Math.min(p[2], p[8]) <= z && Math.max(p[2], p[8]) >= z;
    }

    private static boolean floored(List<HangarBay.Quad> all, double a, double b) {
        var floor = all.stream().filter(q -> up(q) > 0 && q.at()[1] == 0 && q.at()[4] == 0 && q.at()[7] == 0).toList();
        for (double x = 0.5 - a; x < a; x++) for (double z = 0.5 - b; z < b; z++) {
            double px = x, pz = z;
            if (floor.stream().noneMatch(q -> spans(q, px, pz))) return false;
        }
        return true;
    }

    private static boolean fitsFree(ShipLayout l, HangarBay.Free f, double aspect) {
        ShipMesh.Frame m = ShipMesh.model(l).frame();
        double half = Math.max(4, Math.hypot(m.hl(), m.hw())), tall = m.high(), t = Math.tan(Math.toRadians(HangarBay.FOV / 2));
        double away = HangarBay.away(half, tall, aspect, f, 1);
        double[] over = HangarBay.shift(f);
        for (int yaw = 0; yaw < 360; yaw += 15) {
            double[] out = new PadCamera(0, 0, 0, 0).out(yaw, 20);
            double n = Math.hypot(out[0], out[2]);
            double[] right = {out[2] / n, 0, -out[0] / n}, up = {out[1] * right[2] - out[2] * right[1], out[2] * right[0] - out[0] * right[2], out[0] * right[1] - out[1] * right[0]};
            for (int i = 0; i < 8; i++) {
                double[] p = {(i & 1) == 0 ? -m.hw() : m.hw(), (i & 2) == 0 ? -tall / 2 : tall / 2, (i & 4) == 0 ? -m.hl() : m.hl()};
                double depth = away - (p[0] * out[0] + p[1] * out[1] + p[2] * out[2]);
                double x = (p[0] * right[0] + p[2] * right[2]) / (depth * t * aspect) + over[0], y = (p[0] * up[0] + p[1] * up[1] + p[2] * up[2]) / (depth * t) + over[1];
                double sx = (x + 1) / 2, sy = (1 - y) / 2;
                if (sx < f.left() - 0.02 || sx > f.right() + 0.02 || sy < f.top() - 0.04 || sy > f.bottom() + 0.04) return false;
            }
        }
        return true;
    }

    /** The Shipyard needs no pointer on a controller: what each button does stays wired. */
    static void onAController() throws Exception {
        String pad = Files.readString(Path.of("src/main/resources/assets/controlify/controllers/default_bind/default.json")), at = "src/main/java/dev/primordia/neoforge/";
        String bridge = Files.readString(Path.of(at + "compat/controlify/PrimordiaControlify.java")), does = Files.readString(Path.of(at + "compat/controlify/ShipEditorScreenProcessor.java"));
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        check("the d-pad goes up and down the decks", pad.contains("\"primordia:ship_deck_up\": { \"button\": \"controlify:button/dpad_up\"") && pad.contains("\"primordia:ship_deck_down\": { \"button\": \"controlify:button/dpad_down\""));
        check("each is named in the settings", lang.contains("\"controlify.binding.primordia.ship_deck_up\"") && lang.contains("\"controlify.binding.primordia.ship_deck_down\""));
        check("the Shipyard has its own controls", bridge.contains("registerProvider(ShipBuilderScreen.class, ShipEditorScreenProcessor::new)"));
        for (String call : new String[]{"padMove", "padPlace", "padLetGo", "padOrbit", "padZoom", "padGroup", "padMark", "padDeck", "padUndo"}) check("a button is wired to " + call, does.contains("screen." + call + "("));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }

    /** "What do you want?": what helps is listed, the best first, and says what it does and what it needs. */
    private static void goals() {
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        ShipStats now = ShipStats.of(dart);
        for (ShipGoals.Goal g : ShipGoals.Goal.values()) for (Hull h : Hull.values()) {
            List<ShipGoals.Help> all = ShipGoals.of(g, ShipLayout.starter(h));
            check("goal " + g + " on a " + h + ": something helps", !all.isEmpty());
            for (int i = 1; i < all.size(); i++) check("goal " + g + ": the best first", all.get(i - 1).gain() >= all.get(i).gain());
            for (ShipGoals.Help x : all) check("goal " + g + ": " + x.id() + " says what it does: " + x.says(), !x.says().isEmpty() && x.gain() > 0);
        }
        List<ShipGoals.Help> fast = ShipGoals.of(ShipGoals.Goal.FASTER, dart);
        check("goal: a drive says what it goes in place of", fast.stream().filter(x -> x.id().equals("sprint_drive")).findFirst().orElseThrow().swaps().equals("Star drive"));
        ShipGoals.Help add = fast.stream().filter(x -> x.needs().isEmpty() && x.swaps().isEmpty()).findFirst().orElseThrow();
        check("goal: an engine is the best thing to add: " + add, Modules.get(add.id()).orElseThrow().kind() == ModuleKind.ENGINE);
        ShipGoals.Help nova = fast.stream().filter(x -> x.id().equals("nova_engine")).findFirst().orElseThrow();
        check("goal: a big engine needs its class: " + nova.needs(), nova.needs().equals("Class C reactor"));
        ShipGoals.Help shield = ShipGoals.of(ShipGoals.Goal.TOUGHER, dart).get(0);
        check("goal: a shield is the toughest thing: " + shield, shield.says().contains("% shield") && now.shield() == 0);
        check("goal: guns before mounts", ShipGoals.of(ShipGoals.Goal.FIGHT, dart).get(0).tool());
        check("goal: a drive like the ship's own is no help", ShipGoals.of(ShipGoals.Goal.FARTHER, dart).stream().noneMatch(x -> x.id().equals("star_drive")));
        check("goal: the ship is as it was", dart.equals(ShipLayout.starter(Hull.DART)));
        for (FlightCheck.Code c : FlightCheck.Code.values()) for (ModuleKind k : ModuleKind.values()) {
            String why = ShipFixes.why(new FlightCheck.Issue(c, "", k, null));
            check("check " + c + ": says why, shortly", !why.isEmpty() && why.length() <= 64);
        }
    }

    /** The First ship guide: its steps in order, resumed where it was left, and never stuck when a step is undone. */
    private static void firstShip() {
        java.util.Set<String> done = new java.util.HashSet<>();
        FirstShip.Sight idle = new FirstShip.Sight(false, false, false, false, false, false, false, false);
        for (FirstShip.Step s : FirstShip.Step.values()) {
            check("first ship: " + s + " is next", FirstShip.next(done).orElseThrow() == s && FirstShip.Step.byId(s.id()).orElseThrow() == s);
            check("first ship: " + s + " isn't done by waiting", s == FirstShip.Step.FIX || !FirstShip.done(s, idle));
            done.add(s.id());
        }
        check("first ship: and then it is over", FirstShip.next(done).isEmpty());
        check("first ship: a module let go is taken again", FirstShip.shown(FirstShip.Step.SNAP, new FirstShip.Sight(true, false, false, false, false, false, true, false)) == FirstShip.Step.TAKE);
        // On a Dart: an engine more flies, and without its gear the check objects, with a button that puts it right.
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        ShipLayout bare = dart.remove(dart.of(ModuleKind.GEAR).get(0));
        FlightCheck.Issue i = FlightCheck.error(FlightCheck.of(bare, java.util.Set.of())).orElseThrow();
        check("first ship: gear off is an error with an Add: " + i, i.code() == FlightCheck.Code.GEAR && ShipFixes.of(i, bare, java.util.Set.of(), dart).orElseThrow().how() == ShipFixes.How.ADD);
    }

    /** The landing deck: its sizes, what is painted where, and what the Shipyard says of it. */
    private static void decks() {
        check("deck: plates round the pad", DeckRules.FREE == 48 && DeckRules.plates(ShipClass.B) == 120 && DeckRules.plates(ShipClass.C) == 224);
        check("deck: which one a place is on", DeckRules.around(3, -3) == ShipClass.A && DeckRules.around(-4, 0) == ShipClass.B && DeckRules.around(2, 7) == ShipClass.C && DeckRules.around(8, 0) == null);
        for (ShipClass c : ShipClass.values()) {
            int r = DeckRules.reach(c), ramps = 0, corners = 0;
            for (int ramp = 0; ramp < 4; ramp++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                DeckRules.Paint p = DeckRules.paint(c, x, z, ramp), q = DeckRules.paint(c, -z, x, ramp + 1);
                check("deck: turned, it is painted the same", q.look() == p.look() && (p.look() == DeckRules.Look.PLAIN || q.turn() == (p.turn() + 1) % 4));
                if (p.look() == DeckRules.Look.RAMP) ramps++;
                if (p.look() == DeckRules.Look.CORNER) corners++;
            }
            check("deck: one way on, four corners", ramps == 12 && corners == 16);
        }
        check("deck: nothing to say when it is ready", DeckRules.says(ShipClass.A, DeckRules.State.READY).isEmpty());
        check("deck: what is missing", DeckRules.says(ShipClass.B, new DeckRules.State(72, 0, 0)).equals("Landing deck: 72 plates missing."));
        check("deck: what is in the way comes first", DeckRules.says(ShipClass.A, new DeckRules.State(3, 1, 0)).equals("Landing deck: 1 block in the way."));
    }

    /** A ship comes round to where its pilot looks: the short way, never faster than it can, and without swinging past. */
    private static void steering() {
        double yaw = 350, was = 0, most = 0, over = 0, look = 80, cap = 4, veer = 0, lean = 0, leans = 0, leant = 0, rolls = 0;
        int there = -1;
        for (int i = 0; i < 200; i++) {
            double before = was;
            was = dev.primordia.core.voyage.ship.SteerRules.turn(was, look - yaw, cap);
            veer = Math.max(veer, Math.abs(was - before));
            double[] roll = SteerRules.roll(lean, leans, SteerRules.lean(was));
            rolls = Math.max(rolls, Math.abs(roll[1] - leans));
            lean = roll[0];
            leans = roll[1];
            leant = Math.max(leant, lean);
            yaw += was;
            most = Math.max(most, Math.abs(was));
            double off = dev.primordia.core.voyage.ship.SteerRules.wrap(yaw - look);
            over = Math.max(over, off);
            if (there < 0 && Math.abs(off) < 1) there = i;
        }
        check("the short way round to the look", Math.abs(dev.primordia.core.voyage.ship.SteerRules.wrap(yaw - look)) < 0.05 && yaw > 400);
        check("it eases into a turn and out of it: " + veer, veer <= cap / 10);
        check("and rolls into it and out, level again after: " + leant + ", " + rolls + ", " + lean, leant > 15 && leant <= SteerRules.LEAN && rolls < 1 && Math.abs(lean) < 0.1);
        check("no faster than the ship turns: " + most, most <= cap + 1e-9);
        check("hardly past it: " + over, over < 3);
        check("within three seconds: " + there, there > 20 && there < 60);
        check("keys turn it at its rate", Math.abs(dev.primordia.core.voyage.ship.SteerRules.keys(cap, 1, cap) - cap) < 1e-9 && dev.primordia.core.voyage.ship.SteerRules.keys(0, 0, cap) == 0);
        double left = 0, turned = 0;
        for (int i = 0; i < 100; i++) left = dev.primordia.core.voyage.ship.SteerRules.refill(left, cap);
        check("a pause saves a second of turning, no more: " + left, Math.abs(left - 120) < 1e-9);
        for (int i = 0; i < 20; i++) {
            left = dev.primordia.core.voyage.ship.SteerRules.refill(left, cap);
            double got = dev.primordia.core.voyage.ship.SteerRules.allow(180, left);
            left -= Math.abs(got);
            turned += Math.abs(got);
        }
        check("a ship can't be spun by its messages: " + turned, turned <= 240 + 1e-9);
        check("an honest pilot is never held back", dev.primordia.core.voyage.ship.SteerRules.allow(cap, dev.primordia.core.voyage.ship.SteerRules.refill(0, cap)) == cap);
        glides();
        double[] flat = {dev.primordia.core.voyage.ship.SteerRules.over(5, 4, 4, 1, 0, 0, 12), dev.primordia.core.voyage.ship.SteerRules.over(5, 4, 4, 0, 1, 0, 12), dev.primordia.core.voyage.ship.SteerRules.over(40, 4, 4, 0, 1, 0, 12)};
        check("the view behind stands over the ship: all of it under the crosshair, and still in the picture", flat[0] > 2 && flat[0] < 12 * 0.3 && flat[1] >= flat[0] && flat[2] == 12 * 0.3);
        ShipLayout big = ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
        check("whoever shares the cockpit isn't in the way of either view", ShipMesh.inTheWay(big, 1, 0) && ShipMesh.inTheWay(big, 0, 1));
        var pois = new ArrayList<dev.primordia.core.voyage.ship.Places.Poi>();
        for (int i = 1; i <= 12; i++) pois.add(new dev.primordia.core.voyage.ship.Places.Poi(dev.primordia.core.voyage.ship.Places.Kind.CAMP, "c" + i, 0, 64, 1300 - i * 100));
        pois.add(new dev.primordia.core.voyage.ship.Places.Poi(dev.primordia.core.voyage.ship.Places.Kind.CITY, "far", 9000, 64, 0));
        var shown = dev.primordia.core.voyage.ship.Places.near(pois, 0, 200, 0);
        check("the consoles show the nearest places first, and none too far off", shown.size() == 8 && shown.get(0).name().equals("c12") && shown.get(0).from(0, 200, 0) == 100);
        check("the way home is shown however far", dev.primordia.core.voyage.ship.Places.near(List.of(new dev.primordia.core.voyage.ship.Places.Poi(dev.primordia.core.voyage.ship.Places.Kind.PAD, "", 90000, 64, 0)), 0, 64, 0).size() == 1);
        // Facing south (0), what is to the west lies to the right.
        var west = new dev.primordia.core.voyage.ship.Places.Poi(dev.primordia.core.voyage.ship.Places.Kind.PAD, "", -100, 64, 0);
        check("an arrow points from the nose", (dev.primordia.core.voyage.ship.Places.off(0, 0, 0, west)) == 90
                && (dev.primordia.core.voyage.ship.Places.off(0, 0, 90, west)) == 0 && (dev.primordia.core.voyage.ship.Places.off(0, 0, 180, west)) == -90);
        check("distances fit a small screen", dev.primordia.core.voyage.ship.Places.far(340.4).equals("340") && dev.primordia.core.voyage.ship.Places.far(1234).equals("1.2k"));
        flies();
        feels();
        check("the view stands clear of the hull", dev.primordia.core.voyage.ship.SteerRules.behind(14, 14, 8) > Math.sqrt(14 * 14 * 2 + 16) + 2);
        for (double body : new double[]{0.5, 1, 1.8, 2.5}) {
            double k = dev.primordia.core.voyage.ship.SteerRules.seated(body * 0.6, body, body * 1.5);
            check("a body of " + body + " fits its seat", k <= 1 && body * k <= SteerRules.HIGH + 1e-9 && body * 1.5 * k <= SteerRules.LONG + 1e-9);
        }
        pilotsUnderGlass();
        eyesInTheCockpit();
        for (Hull h : Hull.values()) {
            ShipLayout l = ShipLayout.starter(h);
            ShipLayout.Placed room = ShipMesh.room(l, 0).orElseThrow();
            ShipMesh.Model all = ShipMesh.model(l), rest = ShipMesh.without(l, room);
            check(h + ": the pilot sits in the cockpit", room.variant().orElseThrow().kind() == ModuleKind.COCKPIT);
            java.util.Set<String> places = new java.util.HashSet<>();
            for (ShipMesh.Face f : all.faces()) places.add(f.side() + java.util.Arrays.deepToString(f.corners()));
            // What is new was hidden by the cockpit, so it lies against its cell.
            float[] low = {room.x() * ShipLayout.WIDE, room.y() * ShipLayout.HIGH, room.z() * ShipLayout.WIDE};
            long moved = rest.faces().stream().filter(f -> !places.contains(f.side() + java.util.Arrays.deepToString(f.corners()))).filter(f -> {
                for (int k = 0; k < 3; k++) {
                    float a = 1e9f, b = -1e9f;
                    for (float[] c : f.corners()) {
                        a = Math.min(a, c[k] - all.origin()[k] - low[k]);
                        b = Math.max(b, c[k] - all.origin()[k] - low[k]);
                    }
                    if (a > ShipLayout.side(k) + 3 || b < -3) return true;
                }
                return false;
            }).count();
            check(h + ": without it the rest stays put", rest.faces().size() < all.faces().size() && moved == 0);
        }
    }
}
