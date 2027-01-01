package dev.primordia.core;

import dev.primordia.core.civ.vehicle.RailRules;
import dev.primordia.core.civ.vehicle.AirRules;
import dev.primordia.core.civ.vehicle.BoreRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.Handling;
import dev.primordia.core.civ.vehicle.LegacyVehicles;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.PartSection;
import dev.primordia.core.civ.vehicle.Terrain;
import dev.primordia.core.civ.vehicle.VehicleCheck;
import dev.primordia.core.civ.vehicle.VehicleCheck.Code;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleDesign.Fitted;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;
import dev.primordia.core.civ.vehicle.Comfort;
import dev.primordia.core.civ.vehicle.Work;
import dev.primordia.core.civ.vehicle.VehiclePartSpec.Group;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleRules.Ground;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.civ.vehicle.VehicleTuning;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static dev.primordia.core.civ.vehicle.VehiclePart.*;

/** Dependency-free checks for vehicles built from parts. Run with {@code ./gradlew vehicleFrameTests}. */
public final class VehicleFrameTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        parts();
        starters();
        works();
        editorStarters();
        stages();
        everyOldDesign();
        air();
        rules();
        designs();
        rails();
        bores();
        check();
        decks();
        flight();
        handling();
        seam();
        words();
        System.out.println("Vehicle frame tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    /** On the pad every starter grows by each stage and ends whole. */
    static void stages() {
        for (var s : dev.primordia.core.civ.vehicle.VehicleStarter.values()) {
            var whole = s.layout(VehicleLooks.DEFAULT);
            int had = 0, parts = 0;
            for (int stage = 1; stage <= 4; stage++) {
                var shown = dev.primordia.core.civ.vehicle.VehicleStages.shown(whole, stage);
                parts += dev.primordia.core.civ.vehicle.VehicleStages.parts(whole, stage).size();
                check(s + " grows at stage " + stage, shown.modules().size() >= had && shown.modules().size() == parts && (stage > 1 || !shown.modules().isEmpty()));
                had = shown.modules().size();
            }
            check(s + " ends whole and painted", dev.primordia.core.civ.vehicle.VehicleStages.shown(whole, 4).equals(whole));
        }
    }

    /** What the editor starts from can be built, holds together and is for what it says. */
    static void editorStarters() {
        Set<FrameStats.Purpose> for_ = new HashSet<>();
        for (VehicleStarter s : VehicleStarter.values()) {
            ShipLayout l = s.layout(VehicleLooks.DEFAULT);
            check(s.title + " builds: " + VehicleCheck.error(VehicleCheck.of(l, true)).map(VehicleCheck.Issue::text).orElse(""), VehicleCheck.builds(l, true) && VehicleCheck.builds(l, false) == !s.flies());
            check(s.title + " is painted and named", l.hullPaint() == VehicleLooks.DEFAULT.paint() && l.name().equals(s.title));
            check(s.title + " comes back from its code", VehicleDesign.decode(VehicleDesign.framed(l).encode()).map(VehicleDesign::layout).filter(l::equals).isPresent());
            for_.add(FrameStats.of(l).purpose());
            for (Placed low : l.modules()) if (VehicleParts.spec(low).filter(p -> p.group() == Group.BODY).isPresent())
                for (var t : l.touching(low)) if (t.side() == dev.primordia.core.voyage.ship.Side.UP && t.joined(low) && VehicleParts.spec(t.other()).filter(p -> !p.soft()).isPresent())
                    check(s.title + ": nothing shows between " + low.id() + " and " + t.other().id(), dev.primordia.core.voyage.ShipMesh.meet(l, low, t.other()));
        }
        ShipLayout balloon = VehicleStarter.BALLOON.layout(VehicleLooks.DEFAULT);
        for (Placed bench : balloon.modules()) if (VehicleParts.spec(bench).filter(p -> p.seats() > 0).isPresent()) for (Placed bag : balloon.modules())
            check("the balloon's rider sits clear of its gas bag", VehicleParts.spec(bag).filter(p -> p.bag() > 0).isEmpty()
                    || bag.cells().stream().noneMatch(c -> c.x() == bench.x() && Math.abs(c.z() - bench.z()) <= 1));
        check("there is a starter for every purpose", for_.size() == FrameStats.Purpose.values().length);
        ShipLayout wagon = VehicleStarter.WAGON_STARTER.layout(VehicleLooks.DEFAULT), cart = VehicleStarter.CART_STARTER.layout(VehicleLooks.DEFAULT);
        check("great wheels climb 2 and plain ones 1", Terrain.climbs(wagon) == 2 && Terrain.climbs(cart) == 1 && !Terrain.overloaded(cart));
        ShipLayout still = wagon.withModules(wagon.modules().stream().filter(p -> VehicleParts.spec(p).filter(s -> s.pull() > 0).isEmpty()).toList());
        check("with no engine it is too heavy to climb", Terrain.climbs(still) == 1 && Terrain.overloaded(still));
        ShipLayout sprung = cart.withModules(cart.modules().stream().map(p -> VehicleParts.spec(p).filter(s -> s.group() == Group.WHEELS).isPresent() ? new Placed("v_spring_leg", p.x(), p.y(), p.z(), p.turn(), p.flip()) : p)
                .filter(p -> VehicleParts.spec(p).filter(s -> s.group() == Group.TRADE).isEmpty()).toList());
        check("spring legs climb 3", Terrain.climbs(sprung) == 3);
        ShipLayout coach = VehicleStarter.CREW_WAGON.layout(VehicleLooks.DEFAULT);
        check("a long vehicle rolls over a wider gap, and speed helps", Terrain.spans(coach) == 5 && Terrain.leaps(coach) >= 5 && Terrain.leaps(cart) == 3 && Terrain.leap(8, true) < Terrain.leap(8, false));
        check("a short vehicle rolls over gaps as wide as its box", Terrain.spans(cart) == 2);
        check("the crew wagon seats six", FrameStats.of(VehicleStarter.CREW_WAGON.layout(VehicleLooks.DEFAULT)).seats() == 6);
    }

    /** The editor says the Shipyard's words, or its own where those are about ships. */
    static void words() throws Exception {
        String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (String file : new String[]{"VehicleEditorScreen", "YardScreen", "YardDraw"}) {
            String screen = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/dev/primordia/neoforge/client/" + file + ".java"));
            var key = java.util.regex.Pattern.compile("\"(vehicle\\.[a-z_.]*[a-z_])\"").matcher(screen);
            while (key.find()) check("words for " + key.group(1), lang.contains("\"primordia.ui." + key.group(1) + "\""));
            // What the Yard offers for a card is named by its last word, and what can't be taken back is asked about.
            var offer = java.util.regex.Pattern.compile("\\b(word|twice)\\(\"([a-z_]+)\"").matcher(screen);
            while (offer.find()) check("words for " + offer.group(2), lang.contains("ui.vehicle.yard." + offer.group(2) + "\"") && (offer.group(1).equals("word") || lang.contains("ui.vehicle.yard." + offer.group(2) + ".ask\"")));
        }
        for (String k : new String[]{"editor.do.change", "editor.do.again", "editor.do.build", "yard.change", "yard.tow", "yard.again", "yard.build", "yard.lock", "yard.unlock", "yard.sure",
                "yard.tab.vehicles", "yard.tab.designs", "yard.tab.lost", "yard.tab.starters", "yard.stands.change", "yard.stands.aboard", "yard.stands.in_work", "yard.stands.knocked_out", "yard.stands.flying", "yard.stands.away", "yard.stands.towed",
                "editor.bar.speed", "editor.bar.health", "editor.bar.power"}) check("words for " + k, lang.contains("ui.vehicle." + k + "\""));
        for (String k : new String[]{"weight", "speed", "airspeed", "holds", "hull", "cargo", "seats", "seconds"}) check("words for the number " + k, lang.contains("vehicle.editor.stat." + k + "\""));
        for (FrameStats.Purpose p : FrameStats.Purpose.values()) check("words for " + p, lang.contains("vehicle.yard.for." + p.name().toLowerCase(java.util.Locale.ROOT) + "\""));
        for (Group g : Group.values()) check("words for the list " + g, lang.contains("ui.vehicle.list." + g.name().toLowerCase(java.util.Locale.ROOT) + "\""));
        Set<PartSection> used = new HashSet<>();
        for (String id : VehicleParts.ids()) used.add(PartSection.of(id, VehicleParts.get(id).orElseThrow().does()));
        check("every section has parts", used.size() == PartSection.values().length);
        var own = java.util.regex.Pattern.compile("primordia\\.ui\\.vehicle\\.[a-z_.0-9]+\": \"((?:[^\"\\\\]|\\\\.)*)\"").matcher(lang);
        while (own.find()) check("no ship in " + own.group(1), !own.group(1).matches("(?i).*\\b(ship|module|shipyard|flight)s?\\b.*"));
    }

    static ShipLayout layout(Placed... all) {
        return new ShipLayout("Test", List.of(all), List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
    }

    static Placed at(String id, int x, int y, int z) {
        return new Placed(id, x, y, z);
    }

    static ShipLayout old(VehiclePart chassis, VehiclePart... parts) {
        return LegacyVehicles.convert(VehicleDesign.of("Test", chassis, List.of(parts), VehicleLooks.DEFAULT));
    }

    static ShipLayout with(ShipLayout l, Placed... more) {
        List<Placed> all = new ArrayList<>(l.modules());
        all.addAll(List.of(more));
        return l.withModules(all);
    }

    static Set<Code> codes(ShipLayout l) {
        Set<Code> out = EnumSet.noneOf(Code.class);
        VehicleCheck.of(l, true).forEach(i -> out.add(i.code()));
        return out;
    }

    static void parts() {
        // Spore's own count for each list of its land, sea and air vehicle editors, 304 in all: ours are never shorter.
        java.util.Map<Group, Integer> spore = new java.util.EnumMap<>(java.util.Map.of(Group.BODY, 60, Group.SEATS, 32, Group.WHEELS, 28, Group.BOAT, 20, Group.AIR, 32,
                Group.FIGHT, 20, Group.TRADE, 16, Group.SWAY, 16, Group.LIGHTS, 32, Group.LOOKS, 48));
        spore.forEach((g, n) -> {
            long ours = VehicleParts.REGISTRY.all().values().stream().filter(p -> p.does().group() == g).count();
            check(g.title + " has " + ours + " parts, Spore " + n, ours >= n);
        });
        check("every part is in the list the mod comes with", VehicleParts.BUNDLED.size() == VehicleParts.REGISTRY.all().size());
        check("no two parts share a name, or a look", VehicleParts.looks().values().stream().map(v -> v.name()).distinct().count() == VehicleParts.BUNDLED.size()
                && VehicleParts.looks().values().stream().map(v -> v.boxes() + " " + v.skin()).distinct().count() == VehicleParts.BUNDLED.size());
        for (Domain d : List.of(Domain.LAND, Domain.SEA, Domain.AIR))
            check(d + " has a way to move", VehicleParts.REGISTRY.all().values().stream().anyMatch(p -> p.does().moves() && p.does().on().contains(d)));
        for (String id : VehicleParts.BUNDLED) {
            var p = VehicleParts.get(id).orElseThrow();
            check(id + " is marked, named, told and paid for", VehicleParts.named(id) && !p.look().name().isEmpty() && p.look().description().endsWith(".") && !p.look().cost().isEmpty());
            check(id + " fits the build space", p.look().size().high() <= 4 && p.look().size().wide() <= 5 && p.look().size().length() <= 7);
            if (p.does().group() == Group.LOOKS || p.does().group() == Group.LIGHTS) check(id + " is looks only", p.look().mass() == 0 && p.does().hull() == 0 && p.does().power() == 0);
        }
        for (VehiclePart p : List.of(CARGO_CRATE, BANNER_MAST, RAM, CATAPULT, BOLT_THROWER, SIEGE_TOWER, SPRING_ENGINE))
            check(p.title + " costs what it did", VehicleParts.BUNDLED.stream().map(id -> VehicleParts.get(id).orElseThrow()).filter(x -> x.does().is().equals(p.id)).findFirst().stream().allMatch(x -> x.look().cost().equals(p.cost)));
        check("a part's file with a key nobody knows is refused", refused("{\"group\": \"body\", \"hul\": 3}") && refused("{\"group\": \"boddy\"}") && refused("{\"group\": \"body\", \"hull\": -3}") && !refused("{\"group\": \"body\"}"));
    }

    static boolean refused(String vehicle) {
        try {
            VehicleParts.read(com.google.gson.JsonParser.parseString("{\"kind\": \"structure\", \"mass\": 1, \"join\": [\"up\"], \"boxes\": [[0,0,0,1,1,1,\"wood\"]], \"vehicle\": " + vehicle + "}"));
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    static void starters() {
        starter("cart", old(CART, WHEELS, CARGO_CRATE), 20, 8, 8, 20, 16, 2);
        starter("wagon", old(WAGON, WHEELS, CARGO_CRATE), 40, 6, 6, 40, 32, 4);
        starter("skiff", old(SKIFF, SAIL), 16, 8, 10, 27, 8, 2); // a hull of 20, and a third more on the water
        starter("barge", old(BARGE, OARS, CARGO_CRATE), 60, 4, 4, 53, 40, 3);
        check("the bars run from empty to full", FrameStats.of(old(CART, WHEELS)).speedBar() == 8 / 12.0 && FrameStats.of(old(WAGON, WHEELS)).healthBar() == 40 / 120.0
                && FrameStats.of(old(WAGON, WHEELS, RAM)).powerBar() == 0.6);
    }

    static void starter(String name, ShipLayout l, int weight, double speed, double sea, int hull, int cargo, int seats) {
        FrameStats s = FrameStats.of(l);
        check("the " + name + " has today's numbers, not " + s, s.weight() == weight && s.speed() == speed && s.openSea() == sea && s.hull() == hull && s.cargo() == cargo && s.seats() == seats);
        check("the " + name + " builds: " + VehicleCheck.error(VehicleCheck.of(l, false)), VehicleCheck.builds(l, false));
    }

    /** Every design the old Workshop would build, put on every set of mounts it would take. */
    static List<VehicleDesign> oldDesigns() {
        List<VehicleDesign> out = new ArrayList<>();
        List<Fitted> options = new ArrayList<>();
        for (VehiclePart p : VehiclePart.values()) for (Mount m : p.mounts()) options.add(new Fitted(p, m));
        for (VehiclePart c : List.of(CART, WAGON, SKIFF, BARGE)) more(out, c, options, 0, new ArrayList<>());
        return out;
    }

    private static void more(List<VehicleDesign> out, VehiclePart c, List<Fitted> options, int from, List<Fitted> has) {
        VehicleDesign d = new VehicleDesign("Old", c, has, VehicleLooks.DEFAULT);
        if (VehicleRules.valid(d)) out.add(d);
        if (has.size() == VehicleRules.slots(c)) return;
        for (int i = from; i < options.size(); i++) {
            has.add(options.get(i));
            more(out, c, options, i, has); // the same one again: a wagon takes two crates on its deck
            has.remove(has.size() - 1);
        }
    }

    static void everyOldDesign() {
        List<VehicleDesign> all = oldDesigns();
        check("there are old designs of every chassis", all.size() > 100);
        double most = 0, both = 0;
        String worst = "", wrong = "";
        for (VehicleDesign d : all) {
            ShipLayout l = LegacyVehicles.convert(d);
            VehicleRules.Stats was = VehicleRules.stats(d);
            FrameStats is = FrameStats.of(l);
            var error = VehicleCheck.error(VehicleCheck.of(l, false));
            String of = d.encode();
            if (error.isPresent()) wrong = of + ": " + error.get();
            int hull = d.chassis().domain == dev.primordia.core.civ.vehicle.VehiclePart.Domain.SEA ? Math.min(VehicleTuning.MOST_HULL, (int) Math.round(was.hull() * VehicleTuning.SEA_HULL)) : was.hull(); // Spore's share for a sea vehicle
            if (hull != is.hull() || was.seats() != is.seats() || VehicleRules.holdSlots(was.cargo()) != VehicleRules.holdSlots(is.cargo())) wrong = of + ": " + is;
            if (d.chassis().heavy() != is.heavy() || was.needsPull() != is.needsPull() || was.buildTicks() != is.buildTicks() || (was.stepHeight() == 1) != is.steps()) wrong = of + ": " + is;
            if (is.domain() != d.chassis().domain || VehicleRules.warVehicle(d) != (is.purpose() == FrameStats.Purpose.MILITARY || armoured(l))) wrong = of + ": " + is;
            for (VehiclePart p : VehiclePart.values()) if (!p.chassis() && !p.plating() && d.has(p) != FrameStats.part(l, p).isPresent()) wrong = of + ": " + p;
            for (int deg : new int[]{0, 90, 180, 270}) if (Math.abs(VehicleRules.damageFactor(d, deg) - VehicleRules.facing(deg).map(m -> FrameStats.armour(l, m)).orElse(1.0)) > 1e-9) wrong = of + ": armour at " + deg;
            for (Ground g : Ground.values()) {
                double off = Math.abs(VehicleRules.speedOn(d, g) - is.on(g));
                if (d.has(SAIL) && d.has(OARS)) both = Math.max(both, off);
                else if (off > most) {
                    most = off;
                    worst = of + " on " + g + ": " + VehicleRules.speedOn(d, g) + " then, " + is.on(g) + " now";
                }
            }
            if (!ShipLayout.decode(l.encode()).map(l::equals).orElse(false) || l.encode().length() > VehicleTuning.MOST_CODE) wrong = of + ": code";
            // The rules that ask in the old terms get the same answers of the one built from parts.
            VehicleDesign f = VehicleDesign.framed(l);
            if (f.chassis() != d.chassis() || VehicleRules.warVehicle(f) != VehicleRules.warVehicle(d) || !VehicleRules.valid(f)) wrong = of + ": as " + f.chassis();
            for (VehiclePart p : VehiclePart.values()) if (!p.chassis() && (d.count(p) != f.count(p) || p.plating() && (d.hasOn(p, Mount.FRONT) != f.hasOn(p, Mount.FRONT) || d.hasOn(p, Mount.SIDES) != f.hasOn(p, Mount.SIDES)))) wrong = of + ": " + p + " x" + f.count(p);
            VehicleRules.Stats fs = VehicleRules.stats(f);
            if (fs.hull() != hull || fs.seats() != was.seats() || fs.ram() != was.ram() || fs.catapult() != was.catapult() || fs.boltThrower() != was.boltThrower()
                    || fs.siegeTower() != was.siegeTower() || fs.bannerMast() != was.bannerMast() || fs.voice() != 0 || VehicleRules.canDrive(f, 1) != VehicleRules.canDrive(d, 1)) wrong = of + ": " + fs;
            if (FrameStats.seats(l).size() < is.seats()) wrong = of + ": " + FrameStats.seats(l).size() + " places to sit";
            if (!VehicleDesign.decode(f.encode()).map(f::equals).orElse(false)) wrong = of + ": v3 code";
            if (!VehicleRules.refitProblems(d, f).equals(List.of("Nothing to change.")) || !VehicleRules.refitCost(d, f).isEmpty()) wrong = of + ": a refit to itself";
            if (!l.equals(LegacyVehicles.convert(d))) wrong = of + ": not the same twice";
        }
        check("every old design (" + all.size() + ") builds with the same seats, hold, armour and parts, and a third more hull at sea. " + wrong, wrong.isEmpty());
        check("and goes within half a block a second of its speed. " + worst, most <= 0.5 + 1e-9);
        check("a boat with a sail and oars both carries the two, and is within 0.7: " + both, both <= 0.7 + 1e-9);
        // Every trim on every anchor, on a bare vehicle and on a full one.
        int lost = 0;
        for (VehicleDesign d : List.of(VehicleDesign.of("a", CART, List.of(WHEELS), VehicleLooks.DEFAULT), VehicleDesign.of("a", SKIFF, List.of(SAIL, CARGO_CRATE), VehicleLooks.DEFAULT),
                VehicleDesign.of("a", WAGON, List.of(WHEELS, CARGO_CRATE, IRON_PLATING, RAM), VehicleLooks.DEFAULT), VehicleDesign.of("a", BARGE, List.of(SAIL, CARGO_CRATE, CARGO_CRATE, OARS), VehicleLooks.DEFAULT)))
            for (VehicleLooks.Trim t : VehicleLooks.Trim.values()) for (VehicleLooks.Anchor a : t.anchors) {
                ShipLayout l = LegacyVehicles.convert(d.withLooks(VehicleLooks.DEFAULT.with(a, t)));
                if (l.count("v_" + t.id) != 1 || !VehicleCheck.builds(l, false)) lost++;
            }
        check("every trim keeps a place, " + lost + " don't", lost == 0);
    }

    static boolean armoured(ShipLayout l) {
        return l.modules().stream().anyMatch(p -> VehicleParts.spec(p).orElseThrow().armour() > 0);
    }

    static ShipLayout plane() {
        return layout(at("v_beam", 2, 0, 3), at("v_beam", 2, 0, 4), at("v_bench", 2, 1, 4), at("v_boiler", 2, 1, 3), at("v_wheel", 3, 0, 3), new Placed("v_wheel", 1, 0, 3, 0, true),
                at("v_tail", 2, 0, 2), at("v_propeller", 2, 0, 5), at("v_wing", 3, 1, 4), new Placed("v_wing", 1, 1, 4, 0, true));
    }

    static ShipLayout balloon() {
        return layout(at("v_deck", 2, 0, 3), at("v_deck", 2, 0, 2), at("v_bench", 2, 0, 4), at("v_burner", 2, 1, 3), at("v_horn", 2, 1, 2), at("v_gas_bag", 2, 2, 3));
    }

    static void air() {
        FrameStats p = FrameStats.of(plane()), b = FrameStats.of(balloon());
        check("a plane flies at 12, " + p + VehicleCheck.error(VehicleCheck.of(plane(), true)), VehicleCheck.builds(plane(), true) && p.weight() == 35 && p.lift() == 40 && p.airSpeed() == 12 && p.speed() == 6 && p.turn() == 60);
        check("a balloon drifts at 4, " + b + VehicleCheck.error(VehicleCheck.of(balloon(), true)), VehicleCheck.builds(balloon(), true) && b.lift() == 30 && b.airSpeed() == 4 && b.turn() == 30 && b.voice() == 1);
        check("a balloon needs its burner to lift", FrameStats.of(balloon().remove(at("v_burner", 2, 1, 3))).lift() == 0);
        check("neither builds before its town holds enough cities", !VehicleCheck.builds(plane(), false) && !VehicleCheck.builds(balloon(), false));
        check("the parts it takes to fly are all it is locked for", VehicleCheck.of(plane(), false).stream().filter(VehicleCheck.Issue::error).allMatch(i -> i.code() == Code.LOCKED));
    }

    /** Vehicles from the editor as designs: their code, their seats, and refits. */
    static void designs() {
        VehicleDesign cart = VehicleDesign.framed(old(CART, WHEELS, CARGO_CRATE)), horned = VehicleDesign.framed(with(cart.layout(), at("v_horn", 2, 1, 2)));
        check("a name goes with the parts, cleaned", cart.withName(" A|b ").name().equals("Ab") && cart.withName(" A|b ").layout().name().equals("Ab") && cart.withName("").name().equals("Vehicle"));
        check("a code says it is of parts, and reads back whole", cart.encode().startsWith("v3|m1|") && VehicleDesign.decode("  " + horned.encode() + "\n").orElseThrow().equals(horned));
        check("old codes read as they did", VehicleDesign.decode("v1|Cart|cart|wheels,cargo_crate|9c6b3c|e8dcc0|1|none").orElseThrow().frame() == null
                && VehicleDesign.decode(VehicleDesign.starter(VehicleLooks.DEFAULT).encode()).orElseThrow().equals(VehicleDesign.starter(VehicleLooks.DEFAULT)));
        check("a ship's code is no vehicle's", VehicleDesign.decode("v3|" + ShipLayout.starter(Hull.values()[0]).encode()).isEmpty() && VehicleDesign.decode("v3|").isEmpty() && VehicleDesign.decode("v3|m1|x|-,-||").isEmpty());
        List<Placed> many = new ArrayList<>();
        for (int i = 0; i < 41; i++) many.add(at("v_beam", i % 5, i / 35, i / 5 % 7));
        VehicleDesign crowd = VehicleDesign.framed(layout(many.toArray(Placed[]::new)));
        check("41 parts are refused, and not even read from a code", VehicleRules.problems(crowd).contains("40 parts at most.") && VehicleDesign.decode(crowd.encode()).isEmpty());
        check("a vehicle of parts never becomes an old design", !VehicleRules.refitProblems(cart, VehicleDesign.of("Test", CART, List.of(WHEELS), VehicleLooks.DEFAULT)).isEmpty());
        check("air vehicles wait for their own release", !VehicleRules.valid(VehicleDesign.framed(plane())));
        check("a horn is heard, and costs only itself in a refit", VehicleRules.stats(horned).voice() == 1 && VehicleRules.refitProblems(cart, horned).isEmpty()
                && VehicleRules.refitCost(cart, horned).equals(VehicleParts.get("v_horn").orElseThrow().look().cost()) && VehicleRules.refitCost(horned, cart).isEmpty());
        check("so it does on a cart from before the editor", VehicleRules.refitCost(VehicleDesign.of("Test", CART, List.of(WHEELS, CARGO_CRATE), VehicleLooks.DEFAULT), horned).equals(VehicleParts.get("v_horn").orElseThrow().look().cost()));
        check("a cart is never refitted into a boat", VehicleRules.refitProblems(cart, VehicleDesign.framed(old(SKIFF, SAIL))).get(0).equals("A refit keeps it a land vehicle. Build a new one instead."));
        var seats = FrameStats.seats(old(WAGON, WHEELS));
        check("the driver sits in front, two on a bench side by side, and the back bench looks back", seats.size() == 4 && seats.get(0).z() > 0 && seats.get(0).z() == seats.get(1).z()
                && seats.get(0).x() == -seats.get(1).x() && seats.get(3).z() < 0 && seats.get(3).turn() == 2 && seats.stream().allMatch(x -> x.y() > 1.5 && x.y() < 3));
        check("a tap rig is one, a crate isn't", FrameStats.taps(with(old(CART, WHEELS), at("v_tap_rig", 2, 1, 3))) && !FrameStats.taps(cart.layout()));
        check("a rig adds a quarter, at least 1, and nothing to nothing", dev.primordia.core.civ.ClaimNodes.rigBonus(8) == 2 && dev.primordia.core.civ.ClaimNodes.rigBonus(3) == 1 && dev.primordia.core.civ.ClaimNodes.rigBonus(0) == 0);
    }

    static void rules() {
        ShipLayout wagon = old(WAGON, WHEELS);
        double last = 99;
        boolean never = true;
        for (int more = 0; more < 12; more++) {
            double v = FrameStats.of(wagon).speed();
            never &= v <= last;
            last = v;
            wagon = with(wagon, at("v_iron_frame", more % 2 == 0 ? 0 : 4, more % 4, more % 7));
        }
        check("more weight is never faster", never && last >= VehicleRules.MIN_SPEED);
        check("an engine makes a wagon faster, and anyone drives it", FrameStats.of(old(WAGON, WHEELS, SPRING_ENGINE)).pull() == 40 && !FrameStats.of(old(WAGON, WHEELS, SPRING_ENGINE)).needsPull() && FrameStats.of(old(WAGON, WHEELS)).needsPull());
        check("a weapon makes it Military, whatever else it has", FrameStats.of(old(WAGON, WHEELS, RAM, BANNER_MAST, CARGO_CRATE)).purpose() == FrameStats.Purpose.MILITARY);
        check("then a mast Missionary, a crate Trader, and nothing none", FrameStats.of(old(WAGON, WHEELS, BANNER_MAST, CARGO_CRATE)).purpose() == FrameStats.Purpose.MISSIONARY
                && FrameStats.of(old(CART, WHEELS, CARGO_CRATE)).purpose() == FrameStats.Purpose.TRADER && FrameStats.of(old(CART, WHEELS)).purpose() == FrameStats.Purpose.NONE);
        check("a tap rig makes it a Harvester", FrameStats.of(with(old(CART, WHEELS), at("v_tap_rig", 2, 1, 3))).purpose() == FrameStats.Purpose.HARVESTER);
        ShipLayout horn = with(old(WAGON, WHEELS), at("v_horn", 2, 1, 1));
        check("nobody listens to a horn on an armed vehicle", FrameStats.of(horn).voice() == 1 && FrameStats.of(with(horn, at("v_ram", 2, 0, 5))).voice() == 0);
        var cart = FrameStats.box(old(CART, WHEELS));
        var barge = FrameStats.box(old(BARGE, OARS));
        check("a vehicle's box is its body, never wider than a gate", cart.wide() == 1.4 && cart.tall() == 2.2 && barge.wide() == 2.8 && Math.abs(barge.tall() - 1.9) < 1e-9);
        check("the front bench drives", VehicleParts.helm(old(WAGON, WHEELS)).orElseThrow().z() == 4);
    }

    /** A layout, the line it gets, and what makes it good again when the editor's fix is taken. */
    static void check() {
        ShipLayout cart = old(CART, WHEELS), wagon = old(WAGON, WHEELS), skiff = old(SKIFF, SAIL);
        fires(Code.BENCH, layout(at("v_beam", 2, 0, 3), at("v_wheel", 3, 0, 3), new Placed("v_wheel", 1, 0, 3, 0, true)), true);
        fires(Code.NO_MOVER, layout(at("v_beam", 2, 0, 3), at("v_bench", 2, 1, 3)), true);
        fires(Code.CARRY, with(cart, at("v_iron_frame", 2, 1, 3), at("v_iron_frame", 2, 1, 2), at("v_keel", 2, 2, 2).to(2, 2, 2, 0, false)).remove(at("v_keel", 2, 2, 2)), false, "v_blast_engine", "v_iron_plate", "v_iron_plate");
        fires(Code.FLOAT, skiff, true, "v_spring_engine", "v_iron_plate", "v_iron_plate");
        fires(Code.NO_OARS, skiff.remove(at("v_sail", 2, 1, 3)), true);
        fires(Code.ENGINE, with(skiff, at("v_paddle", 3, 0, 3)), true);
        fires(Code.MIXED, with(skiff, at("v_wheel", 3, 0, 4)), true);
        fires(Code.WHEELS_AND_LEGS, with(wagon, at("v_leg", 3, 0, 2)), true);
        fires(Code.WINGS_AND_BAGS, with(plane(), at("v_gas_bag", 2, 2, 3)), false);
        fires(Code.LIFT, plane().remove(new Placed("v_wing", 1, 1, 4, 0, true)), true);
        fires(Code.BURNER, balloon().remove(at("v_burner", 2, 1, 3)), false);
        fires(Code.PROPELLER, plane().remove(at("v_propeller", 2, 0, 5)), true);
        fires(Code.TAIL, plane().remove(at("v_tail", 2, 0, 2)), true);
        fires(Code.LANDING, plane().remove(at("v_wheel", 3, 0, 3)).remove(new Placed("v_wheel", 1, 0, 3, 0, true)), true);
        fires(Code.TAKE_OFF, plane().remove(at("v_boiler", 2, 1, 3)), true, "v_iron_frame", "v_iron_frame", "v_iron_frame", "v_iron_frame");
        fires(Code.ON_BED, with(wagon, at("v_crate", 2, 1, 3)).swap(at("v_bed", 2, 0, 3), "v_beam").orElseThrow(), true);
        fires(Code.ONE_SIEGE_JOB, with(wagon, at("v_ram", 2, 0, 5), at("v_bolt_thrower", 2, 1, 3)), false);
        fires(Code.TOWER, with(cart, at("v_siege_tower", 2, 0, 5)), false);
        fires(Code.WRONG_KIND, with(cart, at("v_sail", 2, 1, 3)), true);
        fires(Code.WRONG_KIND, with(balloon(), at("v_ram", 2, 0, 5)), true);
        fires(Code.ONE_PURPOSE, with(balloon(), at("v_banner_mast", 2, 1, 4)), false);
        fires(Code.ONE_WORK, with(wagon, at("v_saw", 2, 0, 5), at("v_seed_drill", 1, 0, 0)), false);
        fires(Code.BLOCKED, with(wagon, at("v_ram", 3, 0, 4).to(2, 0, 5, 0, false)).place(at("v_bow", 2, 0, 4)), false);
        fires(Code.LIMIT, with(wagon, at("v_banner_mast", 2, 1, 2), at("v_banner_mast", 2, 1, 1)), true);
        fires(Code.LIMIT, with(wagon, at("v_ram", 2, 0, 5), at("v_log_ram", 2, 1, 5)), true);
        check("a stronger part of the same sort doesn't get round a limit", !codes(with(wagon, at("v_ram", 2, 0, 5))).contains(Code.LIMIT));
        fires(Code.LOOSE, with(cart, at("v_beam", 0, 3, 0)), false);
        fires(Code.OVERLAP, with(cart, at("v_banner_mast", 2, 1, 4)), false);
        fires(Code.OUTSIDE, with(cart, at("v_beam", 2, 0, 1), at("v_beam", 2, 0, 0), at("v_beam", 2, 0, -1)), false);
        fires(Code.FACING, with(cart, new Placed("v_catapult", 2, 1, 2, 2, false)), false);
        fires(Code.OFF_GROUND, with(cart, at("v_wheel", 3, 1, 4)), false);
        fires(Code.UNKNOWN, with(cart, at("v_nothing", 2, 0, 5)), true);
        fires(Code.SHIP_PART, with(cart, at("truss", 2, 0, 5)), true);
        List<Placed> many = new ArrayList<>(wagon.modules());
        for (int i = 0; many.size() <= VehicleTuning.MOST_PARTS; i++) many.add(at("v_beam", i % 2 * 4, i / 14 % 4, i / 2 % 7));
        fires(Code.TOO_MANY, wagon.withModules(many), false);
        fires(Code.SLOW, wagon, true);
        fires(Code.LARGE_BODY, wagon, true);
        fires(Code.CRATES, old(CART, WHEELS, CARGO_CRATE), false);
        fires(Code.OARS_SEAT, old(BARGE, OARS), false);
        fires(Code.NO_PURPOSE, cart, false);
        fires(Code.PLATE, with(cart, at("v_iron_plate", 2, 0, 5)), false);
        fires(Code.HORN, with(wagon, at("v_horn", 2, 1, 1), at("v_ram", 2, 0, 5)), false);
        Set<Code> all = EnumSet.allOf(Code.class);
        all.removeAll(fired);
        // The two of a body too big for its seat need a body: CraftTests.editor.
        check("every line of the check fires for something: " + all, all.equals(EnumSet.of(Code.LOCKED, Code.CRAMPED, Code.CRAMPED_CREW)));
    }

    private static final Set<Code> fired = EnumSet.noneOf(Code.class);

    /** @param clears whether what the editor offers, taken as often as it takes, clears the line */
    static void fires(Code c, ShipLayout l, boolean clears, String... more) {
        for (String id : more) l = Snap.best(l, id).map(l::place).orElseThrow();
        var issue = VehicleCheck.of(l, true).stream().filter(i -> i.code() == c).findFirst();
        fired.add(c);
        check(c + " fires, not " + codes(l), issue.isPresent());
        if (issue.isEmpty()) return;
        check(c + " reads as a sentence: " + issue.get().text(), issue.get().text().matches("[A-Z0-9].*\\."));
        if (!clears) return;
        for (int i = 0; i < 4 && codes(l).contains(c); i++) {
            Optional<ShipFixes.Fix> fix = VehicleCheck.fix(VehicleCheck.of(l, true).stream().filter(x -> x.code() == c).findFirst().orElseThrow(), l);
            if (fix.isEmpty()) break;
            ShipLayout at = l;
            if (fix.get().how() == ShipFixes.How.FIX) l = fix.get().ship();
            else if (fix.get().how() == ShipFixes.How.ADD) l = Snap.best(l, fix.get().module()).map(p -> {
                ShipLayout next = at;
                for (Placed q : Snap.placed(at, p, true)) next = next.place(q);
                return next;
            }).orElse(l);
        }
        check(c + " is cleared by its fix", !codes(l).contains(c));
    }

    /** Each part snaps on to something, the right way round, and is no fault of its own there. */
    /** The helm, sails, dives, and how a body lies. */
    static void handling() {
        double at = 0;
        int ticks = 0;
        while (at < 1 && ticks < 100) {
            double was = at;
            at = Handling.helm(at, 1, true);
            ticks++;
            if (at <= was) break;
        }
        check("the helm goes over in a second or two, " + ticks, at == 1 && ticks > 10 && ticks < 45);
        for (int i = 0; i < 20; i++) at = Handling.helm(at, 0, true);
        check("and comes back by itself", at == 0);
        for (Handling.Way w : Handling.Way.values())
            check(w + " turns best at speed, and always a little", Handling.bite(w, 0) == w.least && w.least >= 0.25 && Handling.bite(w, w.full) == 1 && Handling.bite(w, 99) == 1 && Handling.bite(w, -w.full) == 1);

        Handling.Sails s = new Handling.Sails();
        check("a tap sets one more sail", s.tick(1, false) == 1 && s.tick(0, false) == 1);
        for (int i = 0; i < 40; i++) s.tick(1, false);
        check("held, all of them, and they stay", s.set() == Handling.FULL_SAIL && s.tick(0, false) == Handling.FULL_SAIL);
        check("a tap back takes one in", s.tick(-1, false) == 3);
        s.tick(0, false);
        check("jump furls them once however long it is held", s.tick(0, true) == 0 && s.tick(0, true) == 0);
        s.tick(0, false);
        check("and raises them all", s.tick(0, true) == Handling.FULL_SAIL);
        check("full sail is full speed, and half is half", Handling.underSail(4, 0, false) == 1 && Handling.underSail(2, 0, false) == 0.5);
        check("furled, it can be rowed on and back, or lies still", Handling.underSail(0, 1, true) == Handling.ROW && Handling.underSail(0, 1, false) == Handling.PADDLE && Handling.underSail(0, -1, true) < 0 && Handling.underSail(0, 0, true) == 0);

        check("a dive is faster than a climb, and within what the server allows", Handling.pitched(12, 12, -1) > 12 && Handling.pitched(12, 12, 1) < 12 && Handling.DIVE < AirRules.SPARE);
        check("a climb never costs a slow plane its lift", Handling.pitched(5.2, 5.2, 1) >= VehicleTuning.TAKE_OFF);
        check("a dive carries an idle plane", Handling.pitched(6, 12, -1) > 6 && Handling.pitched(6, 12, 0) == 6);
        var right = Handling.air(AirRules.Kind.PLANE, 1, 12, 2, 0);
        check("a plane banks into its turn and lifts its nose to climb, " + right, right.lean() == Handling.BANK && right.nose() > 5 && Handling.air(AirRules.Kind.PLANE, -1, 12, -3, 0).nose() < -5);
        check("and flies level straight on", Handling.air(AirRules.Kind.PLANE, 0, 12, 0, 77).equals(new Handling.Lie(0, 0, 0)));
        double most = 0, storm = 0;
        for (int t = 0; t < 2000; t++) {
            most = Math.max(most, Math.abs(Handling.sea(5, 9, t, Handling.waves(true, false, false), false, 0, 0).lean()));
            storm = Math.max(storm, Math.abs(Handling.sea(5, 9, t, Handling.waves(true, true, true), false, 0, 0).lean()));
        }
        check("a boat rocks at rest, and more in a storm: " + most + ", " + storm, most > 2 && most < 5 && storm > most * 1.5 && storm < 10);
        check("it leans out of a turn, at speed", Handling.sea(0, 0, 0, 0, false, 1, 1).lean() < -5 && Handling.sea(0, 0, 0, 0, false, 0, 1).lean() == 0);
        double[] tail = Handling.tipped(new Handling.Lie(20, 0, 0), 0.5, 0, 0.5, -2), side = Handling.tipped(new Handling.Lie(0, 20, 0), 0.5, -2, 0.5, 0), flat = Handling.tipped(Handling.Lie.LEVEL, 0.5, 1, 2, 3);
        check("nose up, the tail goes down; leaning right, the right side does", tail[1] < 0 && side[1] < 0 && Math.abs(flat[0] - 1) + Math.abs(flat[1] - 2) + Math.abs(flat[2] - 3) < 1e-9);
        Handling.Body body = new Handling.Body();
        double far = 0;
        for (int i = 0; i < 80; i++) {
            body.tick(right);
            far = Math.max(far, body.at(1).lean());
        }
        check("a body rolls to its lean and not past it", far <= Handling.BANK + 1e-6 && far > Handling.BANK - 0.1);

        // A sail is taken in on the channel a ship folds its gear by, and is whole in the editor.
        for (String id : VehicleParts.BUNDLED) {
            var part = VehicleParts.get(id).orElseThrow();
            if (!part.does().kin().equals("sail")) continue;
            var gathers = part.look().boxes().stream().flatMap(b -> b.anims().stream()).filter(a -> a.on() == ShipAnim.On.GEAR && a.does() == ShipAnim.Does.STRETCH).toList();
            check(id + " can be furled", !gathers.isEmpty() && gathers.stream().allMatch(a -> a.from() == 1 && a.to() < 0.2));
        }
        double[] reach = FrameStats.length(plane());
        check("a plane reaches behind and ahead of its middle, " + reach[0] + " to " + reach[1], reach[0] < 0 && reach[1] > 0);
        var skiff = VehicleDesign.of("s", SKIFF, List.of(SAIL), VehicleLooks.DEFAULT);
        java.util.function.ToDoubleFunction<Double> cloth = set -> VehicleMesh.pieces(skiff, 0, false, 0, set).stream().filter(p -> p.role() == VehicleMesh.Role.CLOTH).mapToDouble(p -> 2 * p.hy()).sum();
        check("an old boat's sail furls too", cloth.applyAsDouble(0.0) < cloth.applyAsDouble(1.0) * 0.3 && VehicleMesh.pieces(skiff, 0, false, 0).equals(VehicleMesh.pieces(skiff, 0, false, 0, 1)));
    }

    /** Climbing, taking off, ceilings, landings and the skies that are shut. */
    /** The tunnel a boring wagon digs. */
    static void bores() {
        var W = BoreRules.Way.EAST;
        BoreRules.Slice s = BoreRules.next(null, 0.5, 0.5, 20, W, 0, 1.3, 3.2);
        check("it starts at the wall it stands at: " + s, s.x() == 2 && s.z() == 0 && s.floor() == 9 && s.air() == 10 && s.top() == 12 && s.open().size() == 9 && s.under().size() == 3);
        BoreRules.Slice two = BoreRules.next(s, 0.5, 0.5, 20, W, 0, 1.3, 3.2);
        check("and goes on as far as its head reaches", two.x() == 3 && BoreRules.next(two, 0.5, 0.5, 20, W, 0, 1.3, 3.2) == null && BoreRules.next(two, 1.5, 0.5, 20, W, 0, 1.3, 3.2).x() == 4);
        check("another way starts anew", BoreRules.next(two, 0.5, 0.5, 20, BoreRules.Way.SOUTH, 0, 1.3, 3.2).z() == 2);
        check("a wagon that is somewhere else does too", BoreRules.next(two, 50.5, 0.5, 20, W, 0, 1.3, 3.2).x() == 52);
        // Up two blocks, level, and down two again.
        int[] looks = {1, 1, 1, 0, 0, 0, -1, -1, 1, -1, 0};
        BoreRules.Slice at = s;
        boolean joined = true, high = true, whole = true;
        List<Integer> halves = new ArrayList<>();
        for (int look : looks) {
            BoreRules.Slice n = BoreRules.next(at, at.x() - 1, 0.5, at.half(), W, look, 1.3, 3.2);
            joined &= n.x() == at.x() + 1 && Math.abs(n.half() - at.half()) <= 1;
            high &= n.top() - n.air() + 1 >= (n.grade() == 0 ? 3 : 4);
            whole &= !(at.slab() && n.slab());
            halves.add(n.half());
            at = n;
        }
        check("half a block at a time, and it never turns or levels out on a slab: " + halves, joined && high && whole && halves.equals(List.of(21, 22, 23, 24, 24, 24, 23, 22, 23, 24, 24)));
        check("a rail climbs where the slab would be and lies flat on the whole block", BoreRules.climbs(s.next(1)) == 1 && BoreRules.railY(s.next(1)) == 10 && BoreRules.climbs(s.next(1).next(1)) == 0
                && BoreRules.railY(s.next(1).next(1)) == 11 && BoreRules.climbs(s.next(-1)) == -1 && BoreRules.railY(s.next(-1)) == 9 && BoreRules.railY(s.next(-1).next(-1)) == 9);
        check("four ways by the compass", BoreRules.Way.of(0) == BoreRules.Way.SOUTH && BoreRules.Way.of(91) == BoreRules.Way.WEST && BoreRules.Way.of(-179) == BoreRules.Way.NORTH && BoreRules.Way.of(-90) == W && W.yaw() == -90);
        check("looking up digs up", BoreRules.grade(-40) == 1 && BoreRules.grade(40) == -1 && BoreRules.grade(10) == 0);
        boolean behind = s.round(3).stream().anyMatch(c -> c.x() < s.x()), all = s.round(3).size() == 4 * 9 * 10;
        check("what is built is looked for all round but behind", !behind && all);
        ShipLayout wagon = VehicleStarter.BORING_WAGON.layout(VehicleLooks.DEFAULT);
        check("a boring wagon is a harvester that taps no post", FrameStats.of(wagon).bore() && FrameStats.of(wagon).purpose() == FrameStats.Purpose.HARVESTER && !FrameStats.taps(wagon) && FrameStats.of(wagon).cargo() > 0);
        fires(Code.ENGINE, wagon.withModules(wagon.modules().stream().filter(p -> !p.id().equals("v_boiler")).toList()), false);
    }

    /** The parts that work a field, a wood, a pasture and the sea. */
    static void works() {
        ShipLayout farm = VehicleStarter.FARM_WAGON.layout(VehicleLooks.DEFAULT), stock = VehicleStarter.STOCK_WAGON.layout(VehicleLooks.DEFAULT);
        check("a farm wagon reaps and sows, and taps no post", Work.of(farm).equals(EnumSet.of(Work.REAP, Work.SOW)) && Work.together(Work.of(farm)) && !FrameStats.taps(farm)
                && FrameStats.of(farm).purpose() == FrameStats.Purpose.HARVESTER && FrameStats.of(farm).cargo() >= 9);
        ShipLayout road = VehicleStarter.ROAD_WAGON.layout(VehicleLooks.DEFAULT), van = VehicleStarter.CARAVAN.layout(VehicleLooks.DEFAULT);
        check("a road wagon paves and carries plenty", Work.of(road).equals(EnumSet.of(Work.PAVE)) && FrameStats.of(road).cargo() >= 27 && !FrameStats.taps(road));
        check("a caravan has all the comforts", Comfort.of(van).equals(EnumSet.allOf(Comfort.class)) && Comfort.of(road).isEmpty() && FrameStats.of(van).cargo() >= 8);
        var bunks = FrameStats.bunks(van);
        check("a bunk has 2 places, one over the other", bunks.size() == Comfort.SLEEPERS && bunks.get(0)[0] == bunks.get(1)[0] && bunks.get(1)[1] - bunks.get(0)[1] > 0.8 && FrameStats.bunks(road).isEmpty());
        check("its cabin is closed, and a bench is not", FrameStats.seats(van).stream().allMatch(FrameStats.Place::closed) && FrameStats.seats(road).stream().noneMatch(FrameStats.Place::closed));
        check("a paver and a reaper don't go together", !Work.together(EnumSet.of(Work.PAVE, Work.REAP)));
        check("a saw and a pen don't go together", !Work.together(EnumSet.of(Work.SAW, Work.PEN)) && !Work.together(EnumSet.of(Work.REAP, Work.SOW, Work.SAW)) && Work.together(EnumSet.of(Work.PEN)));
        var stalls = FrameStats.stalls(stock);
        check("a pen has 4 places, over its wagon's middle and apart", stalls.size() == Work.PEN_ROOM && Math.abs(stalls.stream().mapToDouble(s -> s[0]).sum()) < 1e-6
                && Math.abs(stalls.get(0)[0] - stalls.get(1)[0]) > 1 && stalls.get(0)[1] > 0.9 && FrameStats.stalls(farm).isEmpty());
        for (double yaw = 0; yaw < 360; yaw += 15) {
            var strip = Work.strip(0.5, 0.5, yaw, 3);
            check("a strip is about 3 blocks across: " + strip, strip.size() >= 2 && strip.size() <= 5 && strip.stream().allMatch(c -> Math.hypot(c.x(), c.z()) < 4.5));
        }
        check("ahead is where it faces", Work.strip(0.5, 0.5, 0, 3).equals(List.of(new Work.Column(-1, 3), new Work.Column(0, 3), new Work.Column(1, 3)))
                && Work.strip(0.5, 0.5, 90, 3).stream().allMatch(c -> c.x() == -3) && Work.strip(0.5, 0.5, 0, -3).stream().allMatch(c -> c.z() == -3));
        // Drawn over a field at a slant, a little at a time, it leaves nothing between.
        java.util.Set<Work.Column> cut = new java.util.HashSet<>();
        for (double d = 0; d < 20; d += 0.2) cut.addAll(Work.strip(0.5 + d * Math.sin(0.5), 0.5 + d * Math.cos(0.5), -Math.toDegrees(0.5), 2));
        boolean whole = true;
        for (double d = 3; d < 20; d += 0.25) whole &= cut.contains(new Work.Column((int) Math.floor(0.5 + d * Math.sin(0.5)), (int) Math.floor(0.5 + d * Math.cos(0.5))));
        check("a field reaped at a slant has no gaps", whole);
    }

    /** A track from its rails by place, and a car that goes along it. */
    static void rails() {
        java.util.Map<List<Integer>, RailRules.Shape> at = new java.util.HashMap<>();
        RailRules.Track track = (x, y, z) -> at.get(List.of(x, y, z));
        // A ring: 0 to 9 along x, up one and down one on its north side.
        for (int i = 1; i < 9; i++) {
            at.put(List.of(i, 5, 9), RailRules.Shape.EAST_WEST);
            at.put(List.of(0, 5, i), RailRules.Shape.NORTH_SOUTH);
            at.put(List.of(9, 5, i), RailRules.Shape.NORTH_SOUTH);
            at.put(List.of(i, i == 4 || i == 5 ? 6 : 5, 0), i == 3 ? RailRules.Shape.ASCENDING_EAST : i == 6 ? RailRules.Shape.ASCENDING_WEST : RailRules.Shape.EAST_WEST);
        }
        at.put(List.of(0, 5, 0), RailRules.Shape.SOUTH_EAST);
        at.put(List.of(9, 5, 0), RailRules.Shape.SOUTH_WEST);
        at.put(List.of(9, 5, 9), RailRules.Shape.NORTH_WEST);
        at.put(List.of(0, 5, 9), RailRules.Shape.NORTH_EAST);
        double round = 30 + 2 * Math.sqrt(2) + 4 * Math.sqrt(0.5);
        for (boolean way : new boolean[]{true, false}) {
            RailRules.Spot s = RailRules.on(track, 1.5, 5, 0.6).orElseThrow();
            boolean on = way, over = false, ends = false;
            double jump = 0;
            double[] was = {s.x(), s.y(), s.z()};
            int steps = 1000;
            for (int i = 0; i < steps; i++) {
                RailRules.Go g = RailRules.go(track, RailRules.on(track, was[0], was[1], was[2]).orElseThrow(), on, round / steps);
                jump = Math.max(jump, Math.sqrt(Math.pow(g.at().x() - was[0], 2) + Math.pow(g.at().y() - was[1], 2) + Math.pow(g.at().z() - was[2], 2)));
                was = new double[]{g.at().x(), g.at().y(), g.at().z()};
                on = g.on();
                over |= was[1] > 5.99;
                ends |= g.end();
            }
            check("round the ring and over its hill, back where it was: " + was[0] + " " + was[1] + " " + was[2], over && !ends && Math.abs(was[0] - 1.5) < 0.02 && Math.abs(was[2] - 0.5) < 0.02 && on == way);
            check("with never a jump: " + jump, jump < round / steps + 1e-3);
        }
        at.remove(List.of(9, 5, 4));
        RailRules.Go end = RailRules.go(track, RailRules.on(track, 9.5, 5, 2.5).orElseThrow(), true, 50);
        check("a track that stops, stops it: " + end.at().z(), end.end() && end.at().bz() == 3 && end.at().z() < 4);
        check("off the rails it is on none", RailRules.on(track, 4.5, 5, 4.5).isEmpty() && RailRules.on(track, 1.5, 8, 0.5).isEmpty());
        check("one that lies across them drives over", RailRules.along(RailRules.on(track, 1.5, 5, 0.5).orElseThrow(), 0, 1).isEmpty());
        RailRules.Spot from = RailRules.on(track, 5.5, 5, 9.5).orElseThrow();
        double[] west = RailRules.way(track, from, 9.5, Double.NaN, 0.5).orElseThrow(), east = RailRules.way(track, from, 9.5, Double.NaN, 6.5).orElseThrow();
        check("a crew finds the way round a gap", west[0] < 0 && east[0] > 0);
        check("and leaves the track where it leads no nearer", RailRules.way(track, from, 5.5, Double.NaN, 12).isEmpty());

        ShipLayout car = VehicleStarter.RAIL_CAR.layout(VehicleLooks.DEFAULT);
        FrameStats f = FrameStats.of(car);
        check("a rail car goes 9 on rails with crates aboard, and crawls elsewhere: " + f.speed(), f.on(VehicleRules.Ground.RAIL) == 9 && f.on(VehicleRules.Ground.ROAD) == 2 && f.on(VehicleRules.Ground.ROUGH) == 2);
        check("it harvests", f.purpose() == FrameStats.Purpose.HARVESTER && f.cargo() > 0);
        fires(Code.RAIL_WHEELS, with(car, at("v_wheel", 3, 0, 1)), true);
        fires(Code.RAILS, car, false);
        check("rail wheels alone are fine", !codes(car).contains(Code.RAIL_WHEELS) && codes(car).contains(Code.RAILS) && !codes(car).contains(Code.CRATES));
        check("other wheels are no faster on rails", FrameStats.of(old(CART, WHEELS)).on(VehicleRules.Ground.RAIL) == FrameStats.of(old(CART, WHEELS)).on(VehicleRules.Ground.ROAD));
    }

    static void flight() {
        AirRules.Kind up = AirRules.Kind.BALLOON, wing = AirRules.Kind.PLANE;
        check("wings make a plane, a bag a balloon, wheels neither", AirRules.kind(plane()).orElseThrow() == wing && AirRules.kind(balloon()).orElseThrow() == up && AirRules.kind(old(CART, WHEELS)).isEmpty());
        FrameStats p = FrameStats.of(plane());
        check("a plane takes off from a road and not from rough ground", AirRules.lifts(wing, p.on(VehicleRules.Ground.ROAD), false, false) && !AirRules.lifts(wing, p.on(VehicleRules.Ground.ROUGH), false, false));
        check("a balloon lifts from anywhere, but not in a storm or under a shut sky", AirRules.lifts(up, 0, false, false) && !AirRules.lifts(up, 0, true, false) && !AirRules.lifts(up, 0, false, true));
        check("it creeps on water without floats", p.on(VehicleRules.Ground.RIVER) >= 1 && FrameStats.of(balloon()).on(VehicleRules.Ground.RIVER) == 1);
        check("a balloon hovers, climbs and sinks", AirRules.climb(up, 0, 10, 0, true, false, false) == 0 && AirRules.climb(up, 0, 10, 1, true, false, false) == 1.5 && AirRules.climb(up, 0, 10, -1, true, false, false) == -1.5);
        check("each has its ceiling", AirRules.climb(up, 0, 40, 1, true, false, false) == 0 && AirRules.climb(wing, 12, 63, 1, true, false, false) == 2 && AirRules.climb(wing, 12, 64, 1, true, false, false) == 0);
        check("a slow plane sinks whatever it is told", AirRules.climb(wing, 4, 20, 1, true, false, false) == -2 && AirRules.climb(wing, 5, 20, 0, true, false, false) == 0);
        check("a storm brings a balloon down", AirRules.climb(up, 4, 20, 1, true, true, false) == -2);
        check("with nobody at the helm both come down slowly, too slowly for harm", AirRules.climb(up, 0, 20, 1, false, false, false) == -1 && AirRules.climb(wing, 12, 20, 1, false, false, false) == -2
                && AirRules.landed(20, 20, AirRules.ahead(wing, 12, 1, false, 12), false) == 20);
        check("a rough landing costs a tenth, a smooth or slow one nothing", AirRules.landed(40, 40, 6, false) == 36 && AirRules.landed(40, 40, 6, true) == 40 && AirRules.landed(40, 40, 4, false) == 40);
        check("and never the last tenth", AirRules.landed(5, 40, 12, false) == 4 && AirRules.landed(3, 40, 12, false) == 3);

        List<AirRules.Shut> sky = List.of(AirRules.over(0, 0, 44, false));
        check("a city's sky is shut to 20 blocks outside its wall, and to the wall for who besieges it", AirRules.shut(sky, 63, 0) && !AirRules.shut(sky, 64, 0) && !AirRules.shut(List.of(AirRules.over(0, 0, 40, true)), 41, 0));
        double[] by = AirRules.slide(sky, 64.2, 10, -0.6, 0.3);
        check("it slides along the edge", Math.abs(64.2 + by[0] - 64) < 1e-9 && by[1] == 0.3);
        by = AirRules.slide(sky, -10, -64.1, 0.2, 0.5);
        check("on every side", by[0] == 0.2 && Math.abs(-64.1 + by[1] + 64) < 1e-9);
        double x = 90, z = 80;
        boolean kept = true;
        for (int i = 0; i < 400; i++) {
            double far = Math.hypot(x, z);
            by = AirRules.slide(sky, x, z, -0.6 * x / far, -0.6 * z / far);
            x += by[0];
            z += by[1];
            kept &= !AirRules.shut(sky, x, z);
        }
        check("nobody gets in, however they fly", kept);
        by = AirRules.slide(sky, 30, 5, 0.6, 0.1);
        check("who is in it may leave, and go no deeper", by[0] == 0.6 && AirRules.slide(sky, 30, 5, -0.6, 0.1)[0] == 0 && !AirRules.trespasses(sky, 30, 5, 30, 5, 0));
        check("between two shut skies nothing goes into either", !AirRules.trespasses(List.of(sky.get(0), new AirRules.Shut(100, 0, 36)), 64, 0, 64 + AirRules.slide(List.of(sky.get(0), new AirRules.Shut(100, 0, 36)), 64, 0, 0.5, 0)[0], 0, 0));
        check("the pilot's game hears of it", AirRules.decode(AirRules.encode(sky)).equals(sky) && AirRules.decode("").isEmpty() && AirRules.decode("a,b;1,2,3").equals(List.of(new AirRules.Shut(1, 2, 3))));
        double saved = 0;
        for (int i = 0; i < 100; i++) saved = AirRules.refill(saved, 12);
        check("a pilot saves up two seconds of flight", Math.abs(saved - 40 * 12 / 20.0 * 1.2) < 1e-9);
        AirRules.Purse purse = new AirRules.Purse();
        double level = 0, rise = 0;
        for (int i = 0; i < 2000; i++) {
            purse.tick(up, 4);
            while (purse.spend(0.1, 0, true)) level += 0.1;
            while (purse.spend(0, 0.06, true)) rise += 0.06;
        }
        check("over 100 seconds a balloon is held to 1.2 times its speed and its climb, " + level + ", " + rise, level > 470 && level < 482 && rise > 175 && rise < 182);
        purse.tick(up, 4);
        check("steps on the ground are no climb, but only so many", purse.spend(0, 1, false) && purse.spend(0, 1, false) && !purse.spend(0, 1, false));
    }

    /** Every vehicle is one to walk on, a block to a cell; soft parts let you through. */
    static void decks() {
        ShipLayout cart = layout(at("v_beam", 2, 0, 3));
        ShipLayout three = with(cart, at("v_deck", 1, 1, 2), at("v_deck", 2, 1, 2), at("v_deck", 3, 1, 2)), four = with(three, at("v_iron_deck", 2, 1, 3));
        List<double[]> hull = FrameStats.solid(four);
        check("a deck is walked on", !hull.isEmpty());
        for (VehicleStarter s : VehicleStarter.values()) {
            List<double[]> on = FrameStats.solid(s.layout(VehicleLooks.DEFAULT));
            double[] b = on.stream().max(java.util.Comparator.comparingDouble(q -> (q[3] - q[0]) * (q[5] - q[2]))).orElseThrow();
            check(s.title + " can be stood on", HullWalk.walk(on, new double[]{(b[0] + b[3]) / 2, 5, (b[2] + b[5]) / 2}, new double[]{0, -5, 0}, 0.3, 1.8, 0.6, false).ground());
        }
        for (VehiclePart c : List.of(CART, WAGON, SKIFF, BARGE)) {
            List<double[]> on = FrameStats.solid(VehicleDesign.of("old", c, List.of(), VehicleLooks.DEFAULT));
            HullWalk.Step end = HullWalk.walk(on, new double[]{0, 3, 0}, new double[]{0, -3, 0}, 0.3, 1.8, 0.6, false);
            check("an old " + c.title + " can be stood on, on its deck", end.ground() && Math.abs(end.at()[1] - VehicleTuning.BIG * VehicleMesh.frame(c).deck()) < 1e-6);
        }
        // Under the bench of the same place, so that the boxes stand where the riders and the picture do.
        FrameStats.Place seat = FrameStats.seats(with(four, at("v_bench", 1, 2, 2))).get(0);
        double x = seat.x(), z = seat.z(), top = hull.stream().mapToDouble(b -> b[4]).max().orElseThrow();
        check("it stands on the ground, a block and a half to a cell: " + top, top > 2.25 && top <= 3 && hull.stream().mapToDouble(b -> b[1]).min().orElseThrow() == 0);
        HullWalk.Step on = HullWalk.walk(hull, new double[]{x, 4, z}, new double[]{0, -2, 0}, 0.3, 1.8, 0.6, false);
        check("you land on it on top: " + on.at()[1], on.ground() && Math.abs(on.at()[1] - top) < 1e-6);
        double[] at = on.at();
        for (int i = 0; i < 30; i++) at = HullWalk.walk(hull, at, new double[]{0.1, -0.08, 0}, 0.3, 1.8, 0.6, true).at();
        check("and cross all three of them: " + at[0], Math.abs(at[1] - top) < 1e-6 && Math.abs(at[0] - x - 3) < 1e-6);
        for (int i = 0; i < 30; i++) at = HullWalk.walk(hull, at, new double[]{0.1, -0.08, 0}, 0.3, 1.8, 0.6, true).at();
        check("then off the end", at[1] < top - 0.1 && !HullWalk.over(hull, new double[]{x + 5, top, z}));
        check("how far it is, squared", HullWalk.apart(hull, new double[]{x, top, z}) == 0 && Math.abs(HullWalk.apart(hull, new double[]{x, top + 3, z}) - 9) < 1e-6);
        String soft = VehicleParts.BUNDLED.stream().filter(id -> VehicleParts.spec(at(id, 0, 0, 0)).orElseThrow().soft()).findFirst().orElseThrow();
        ShipLayout car = VehicleStarter.RAIL_CAR.layout(VehicleLooks.DEFAULT), bore = VehicleStarter.BORING_WAGON.layout(VehicleLooks.DEFAULT);
        check("what fits rails and tunnels stays the size of blocks", FrameStats.size(car) == 1 && FrameStats.size(bore) == 1 && FrameStats.size(cart) == 1.5
                && FrameStats.box(car).tall() <= 1.5 && FrameStats.box(bore).wide() < 3);
        for (VehicleStarter s : VehicleStarter.values()) {
            ShipLayout l = s.layout(VehicleLooks.DEFAULT);
            check(s.title + " gets through a gate 3 wide", FrameStats.box(l).wide() < 3 && FrameStats.box(l).tall() < 3);
            check(s.title + " needs no large body", !FrameStats.of(l).needsPull());
        }
        check("soft parts are never solid", FrameStats.solid(with(four, at(soft, 2, 2, 5))).size() == hull.size());
    }

    static void everyPartGoesOn() {
        String wrong = "";
        ShipLayout body = layout(at("v_bed", 2, 0, 3), at("v_beam", 2, 0, 2));
        for (String id : VehicleParts.BUNDLED) {
            Optional<Placed> p = Snap.best(body, id);
            if (p.isEmpty() || !VehicleParts.faces(p.get())) wrong += " " + id;
            else if (codes(body.place(p.get())).stream().anyMatch(c -> Set.of(Code.BLOCKED, Code.LOOSE, Code.OUTSIDE, Code.OVERLAP, Code.FACING, Code.LIMIT, Code.ON_BED).contains(c))) wrong += " " + id + codes(body.place(p.get()));
        }
        check("every part goes on a plain body:" + wrong, wrong.isEmpty());
    }

    static void seam() {
        ShipLayout ship = ShipLayout.starter(Hull.values()[0]);
        check("no list of ship modules has a vehicle part", Modules.ids().stream().noneMatch(VehicleParts::named) && Modules.all().keySet().stream().noneMatch(VehicleParts::named));
        check("a ship with a vehicle part is refused", FlightCheck.flies(ship, Set.of()) && FlightCheck.of(with(ship, at("v_beam", 0, 0, 0)), Set.of()).stream().anyMatch(i -> i.code() == FlightCheck.Code.UNKNOWN && i.error()));
        check("even where the ship is said to have had it", FlightCheck.of(with(ship, at("v_beam", 0, 0, 0)), Set.of(), with(ship, at("v_beam", 0, 0, 0)), FlightCheck.Aboard.NOTHING).stream().anyMatch(i -> i.code() == FlightCheck.Code.UNKNOWN));
        check("a ship builds in its class's space, a vehicle in its own", ship.space().equals(ShipLayout.Space.of(ship.shipClass())) && old(CART, WHEELS).space().equals(ShipLayout.Space.VEHICLE));
        ShipLayout none = ShipLayout.empty("");
        check("a vehicle's first part stands on the ground, up to the fourth row", Snap.best(none, "v_beam").orElseThrow().y() == 0 && Snap.at(none, "v_beam", 2, 3, 3, 0, false).isPresent() && Snap.at(none, "truss", 2, ShipClass.A.high, 3, 0, false).isEmpty());
        ShipLayout beam = layout(at("v_beam", 2, 0, 3));
        Placed left = Snap.at(beam, "v_wheel", 1, 0, 3, 0, false).orElseThrow();
        check("a wheel on the left is flipped, never turned round", left.flip() && left.turn() == 0 && Snap.at(beam, "v_wheel", 2, 0, 4, 0, false).isEmpty());
        // Drawn twice as high as its cells, a wheel's slanted boards reach as far from the hub as its straight ones.
        float straight = 0, slanted = 0;
        for (var f : dev.primordia.core.voyage.ShipMesh.model(with(beam, at("v_wheel", 3, 0, 4))).faces()) {
            if (f.motions().isEmpty()) continue;
            float[] hub = f.motions().get(0).at();
            for (float[] corner : f.corners()) {
                float[] c = corner.clone();
                dev.primordia.core.voyage.ship.ShipAnim.Moment.STILL.place(f.motions(), c, ShipLayout.VEHICLE_TALL);
                float far = (float) Math.hypot((c[1] - hub[1]) * ShipLayout.VEHICLE_TALL, c[2] - hub[2]);
                if (f.motions().size() > 1) slanted = Math.max(slanted, far);
                else straight = Math.max(straight, far);
            }
        }
        check("a wheel is round, " + straight + " and " + slanted, straight > 0 && Math.abs(straight - slanted) < 0.01f);
        everyPartGoesOn();
        check("with the mirror a wheel brings its twin", Snap.placed(beam, left, true).size() == 2);
        // A part is drawn where it is stood on: its picture fills what its boxes do.
        float[] lo = {99, 99, 99}, hi = {-99, -99, -99};
        for (var f : dev.primordia.core.voyage.ShipMesh.model(beam).faces()) for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k] / ShipLayout.side(k));
            hi[k] = Math.max(hi[k], c[k] / ShipLayout.side(k));
        }
        float[] all = {99, 99, 99, -99, -99, -99};
        for (float[] b : dev.primordia.core.voyage.ShipMesh.cells(beam.modules().get(0))) for (int k = 0; k < 3; k++) {
            all[k] = Math.min(all[k], b[k]);
            all[k + 3] = Math.max(all[k + 3], b[k + 3]);
        }
        for (int k = 0; k < 3; k++) check("a vehicle's part is drawn as large as it is: " + (hi[k] - lo[k]) + " and " + (all[k + 3] - all[k]), Math.abs(hi[k] - lo[k] - all[k + 3] + all[k]) < 0.01);
        var skin = dev.primordia.core.voyage.ship.ModuleSkin.current();
        check("every part has its faces on the texture, " + skin.height + " high", VehicleParts.BUNDLED.stream().noneMatch(id -> skin.faces(id).isEmpty()) && skin.height <= 8192);
    }
}
