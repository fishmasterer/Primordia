package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** The ships empires, Corsairs and the Gloam fly and sell: plain ships with some of their modules from a maker's line. */
public final class Yards {
    private Yards() {}

    /** Ships a yard has for sale. */
    public static final int OFFERS = 3;
    /** What a licence and a ship cost, in money, for class A. Class B is twice that and class C three times. A licence stays an embassy's price, about one job's pay. */
    public static final int LICENCE = dev.primordia.core.voyage.EmpireRules.EMBASSY_PRICE, SHIP = dev.primordia.core.voyage.EmpireRules.STAR_PRICE;

    /** The tools some empires license to those they like before a pilot's rank opens them, and the temperaments that do. */
    public static final List<ShipPart> TOOLS = List.of(ShipPart.CLOUD_SEEDER, ShipPart.VAPORISER, ShipPart.EMBER_STRIKE, ShipPart.FROST_COMET,
            ShipPart.RAIN_BRINGER, ShipPart.DRY_WIND);
    private static final Set<String> TOOL_SELLERS = Set.of("builder", "warden");
    /** What a tool's licence costs, and the standing it takes. */
    public static final int TOOL_LICENCE = LICENCE, TOOL_STANDING = 20;

    /** The tools an empire of this temperament licenses. */
    public static List<ShipPart> tools(String temperament) {
        return TOOL_SELLERS.contains(temperament) ? TOOLS : List.of();
    }

    /** Every licence an empire of this temperament has for sale by itself: its tools, and the drives every empire sells. */
    public static List<ShipPart> goods(String temperament) {
        List<ShipPart> out = new ArrayList<>(tools(temperament));
        for (var l : dev.primordia.core.voyage.DriveLicences.ALL) out.add(l.drive());
        return out;
    }

    /** Whether a part is one some empire licenses by itself, and what the licence costs. */
    public static boolean licensed(ShipPart p) {
        return TOOLS.contains(p) || dev.primordia.core.voyage.DriveLicences.of(p).isPresent();
    }

    public static int licencePrice(ShipPart p) {
        return dev.primordia.core.voyage.DriveLicences.of(p).map(dev.primordia.core.voyage.DriveLicences.Licence::price).orElse(TOOL_LICENCE);
    }

    private static final int CORSAIR_HULL = 0x4A3A3A, CORSAIR_TRIM = 0xB02A22, GLOAM_TRIM = 0x9A3A4A;

    private static final ShipLayout GUNSHIP = ShipLayout.decode("m1|Gunship|-,-|ward_shield,pulse_cannon|heavy_gear=201,205;tool_mount=203;far_drive=210;gale_engine=111,311,221;"
            + "twin_reactor=211;truss=112,312,113,213;tank=212;wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();

    public static int licencePrice(ModuleVariant v) {
        return LICENCE * (v.shipClass().ordinal() + 1);
    }

    /** What an empire that only trades with a town asks to mend a class A ship with no hull left. */
    public static final int MEND = 1_200;

    /** What mending this much of a ship's hull costs, 0 to 1: a base for its class, times what is missing. */
    public static int mendPrice(ShipLayout l, double missing) {
        return (int) Math.ceil(MEND * (l.shipClass().ordinal() + 1) * Math.max(0, Math.min(1, missing)));
    }

    public static int shipPrice(ShipLayout l) {
        return SHIP * (l.shipClass().ordinal() + 1);
    }

    /**
     * What an empire's yard has for sale: the same for the same world, empire and data. The first two are class A and the
     * last is class B, all in the empire's colour.
     */
    public static List<ShipLayout> offers(long seed, String empire, String maker, int colour) {
        return offers(seed, empire, maker, colour, dev.primordia.core.craft.CraftRules.PLAIN);
    }

    /** The same for an empire whose people stand this tall: the cockpits are theirs, so one you buy may be too small for you, or far too big. */
    public static List<ShipLayout> offers(long seed, String empire, String maker, int colour, double tall) {
        Random r = new Random(seed * 31 + empire.hashCode());
        List<String> names = new ArrayList<>(Makers.get(maker).map(Maker::ships).orElse(List.of()));
        java.util.Collections.shuffle(names, r);
        List<ShipLayout> plain = new ArrayList<>();
        List<Hull> hulls = new ArrayList<>(List.of(Hull.values()));
        java.util.Collections.shuffle(hulls, r);
        for (int i = 0; i < OFFERS - 1; i++) plain.add(fitted(ShipLayout.starter(hulls.get(i)), ShipPart.WARD_SHIELD, r.nextBoolean() ? ShipPart.PLATING : ShipPart.FUEL_SCOOP));
        plain.add(GUNSHIP);
        List<ShipLayout> out = new ArrayList<>();
        for (ShipLayout l : plain) out.add(CockpitFit.built(built(l, maker, r), tall).withName(names.isEmpty() ? l.name() : names.get(out.size() % names.size())).withPaint(plates(maker), colour));
        return out;
    }

    /** What a Corsair flies: a Dart with stolen parts of one line that is sold. */
    public static ShipLayout corsair(Random r) {
        List<String> sold = Makers.ids().stream().filter(id -> Makers.get(id).orElseThrow().sold()).toList();
        return built(fitted(ShipLayout.starter(Hull.DART), ShipPart.WARD_SHIELD), sold.get(r.nextInt(sold.size())), r).withName("Corsair").withPaint(CORSAIR_HULL, CORSAIR_TRIM);
    }

    /** What a ship of the Gloam's is called. */
    public static final String GLOAM_RAIDER = "Gloam raider";

    /** What the Gloam fly. */
    public static ShipLayout gloam(Random r) {
        return built(fitted(ShipLayout.starter(Hull.DART), ShipPart.WARD_SHIELD, ShipPart.PLATING), Makers.GLOAM, r).withName(GLOAM_RAIDER).withPaint(plates(Makers.GLOAM), GLOAM_TRIM);
    }

    /** The maker's own colour for the plain modules in its ships, half way to white: its own modules have it in their metal. */
    private static int plates(String maker) {
        int c = Makers.get(maker).map(m -> m.skin().hull()).orElse(0xFFFFFF);
        return (c >> 1 & 0x7F7F7F) + 0x7F7F7F - (maker.equals(Makers.GLOAM) ? 0x404040 : 0);
    }

    /** With each of these parts its landing gear and its reactor have room for. */
    private static ShipLayout fitted(ShipLayout l, ShipPart... parts) {
        for (ShipPart p : parts) if (sound(l.with(p))) l = l.with(p);
        return l;
    }

    /** A plain ship with as much of a maker's line in it as chance gives and the flight check lets: one module at least. */
    static ShipLayout built(ShipLayout plain, String maker, Random r) {
        List<String> line = new ArrayList<>(Makers.line(maker));
        java.util.Collections.shuffle(line, r);
        ShipLayout best = plain;
        for (String id : line) {
            if (best != plain && r.nextInt(3) == 0) continue;
            ShipLayout next = best;
            for (Placed p : of(best, id)) next = next.swap(p, id).orElse(next);
            if (!next.equals(best) && sound(next)) best = next;
        }
        // A ship with no power to spare gets one module all the same: a little short of power, it still flies.
        for (String id : line) {
            if (best != plain) break;
            for (Placed p : of(plain, id)) {
                ShipLayout next = plain.swap(p, id).orElse(plain);
                if (next != plain && FlightCheck.flies(next, everything())) return next;
            }
        }
        return best;
    }

    /** The modules a maker's one could stand in for. */
    private static List<Placed> of(ShipLayout l, String id) {
        String base = Modules.base(id);
        return l.modules().stream().filter(p -> p.id().equals(base)).toList();
    }

    /** Whether a ship passes its flight check for someone who has everything, with power enough. */
    static boolean sound(ShipLayout l) {
        return FlightCheck.flies(l, everything()) && FlightCheck.of(l, everything()).stream().noneMatch(i -> i.code() == FlightCheck.Code.POWER);
    }

    /** Every find a module or a tool asks for. */
    public static Set<String> everything() {
        Set<String> all = new HashSet<>();
        Modules.all().values().forEach(v -> all.addAll(v.needs()));
        for (ShipPart p : ShipPart.values()) all.add(p.unlock);
        return all;
    }

    /** The licences for a ship's maker modules, in the order they stand in it. */
    public static List<String> licences(ShipLayout l) {
        Set<String> out = new LinkedHashSet<>();
        for (Placed p : l.modules()) p.variant().filter(v -> !v.maker().isEmpty()).ifPresent(v -> out.add(v.unlock()));
        return List.copyOf(out);
    }

    /** The first maker module aboard that isn't licensed yet: what stripping the ship teaches. */
    public static java.util.Optional<String> teaches(ShipLayout l, Set<String> found) {
        return l.modules().stream().filter(p -> p.variant().filter(v -> !v.maker().isEmpty() && !found.contains(v.unlock())).isPresent()).map(Placed::id).findFirst();
    }

    /** The rank a module or a ship of this class needs before a yard sells it, as a find, or "": no licence goes round a rank. */
    public static String rank(String module) {
        return Modules.get(Modules.base(module)).stream().flatMap(v -> v.needs().stream()).filter(u -> u.startsWith("rank")).findFirst().orElse("");
    }

    /** As above for a whole ship: the ranks of everything in it that has one. */
    public static Set<String> ranks(ShipLayout l) {
        Set<String> out = new HashSet<>();
        for (Placed p : l.modules()) if (!rank(p.id()).isEmpty()) out.add(rank(p.id()));
        return out;
    }
}
