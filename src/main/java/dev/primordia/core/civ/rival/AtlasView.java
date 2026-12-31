package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.social.Reputation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * What the Atlas shows (rival cities foundation design, "The Atlas"): it shows everything and orders nothing. A
 * rumoured city is a ring {@link #RUMOUR_WIDTH} blocks wide with its name; a met one its exact spot, its size, and
 * the card with every number's reason beside it. Pure: the mod side fills the payload from this.
 */
public final class AtlasView {
    private AtlasView() {}

    /** A rumoured city's ring is this wide and always holds the true spot. */
    public static final int RUMOUR_WIDTH = 64;
    /** The map never shows less than this far out from the Hall. */
    public static final int MIN_RADIUS = 256;

    /**
     * The centre a rumoured city's ring is drawn at: up to three quarters of its radius off the true spot, the same
     * for everyone every time, so the ring is honest and can't be read backwards to the exact spot.
     */
    public static int[] rumourCentre(UUID city, int x, int z) {
        Random r = new Random(city.getMostSignificantBits() ^ city.getLeastSignificantBits());
        double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * RUMOUR_WIDTH / 2.0 * 0.75;
        return new int[]{(int) Math.round(x + Math.cos(a) * d), (int) Math.round(z + Math.sin(a) * d)};
    }

    /** The map's radius: the farthest city's distance plus a margin, at least {@link #MIN_RADIUS}. */
    public static int radius(int hx, int hz, List<int[]> points) {
        double far = 0;
        for (int[] p : points) far = Math.max(far, Math.hypot(p[0] - hx, p[1] - hz));
        return Math.max(MIN_RADIUS, (int) Math.ceil((far + RUMOUR_WIDTH) / 64.0) * 64);
    }

    private static final String[] DIRS = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};

    /** One of eight compass words for an offset (north is -z, as on a Minecraft map). */
    public static String direction(int dx, int dz) {
        if (dx == 0 && dz == 0) return "here";
        double a = Math.atan2(dz, dx);
        int i = (int) Math.floorMod(Math.round(a / (Math.PI / 4)), 8L);
        return DIRS[i];
    }

    /** How far a town's bars at a city, or its loyalty there, can go now, and why they stop there. */
    public record Cap(int value, String why) {}

    public static Cap loyaltyCap(int relation, boolean heldByAnother) {
        if (relation <= RivalCityRules.HOSTILE)
            return new Cap(RivalCityRules.HOSTILE_LOYALTY_CAP, "it is Hostile, so its bar stops at " + RivalCityRules.HOSTILE_LOYALTY_CAP + " until gifts and deliveries mend that");
        if (heldByAnother) return new Cap(ContestRules.CHALLENGE_CAP, "another town holds it: get one bar above their loyalty and stay ahead for "
                + ContestRules.OVERTAKE_DAYS + " of their days and it comes over to you, unless it is one of their home cities");
        return new Cap(RivalCityRules.JOIN, "fill its bar any one way to win it. With Trade full, its market keeper hears your offer to buy it");
    }

    /** The routes a card reports, with the progress keys each shows. */
    public static final List<String> ROUTES = List.of("trade", "influence", "force");

    /**
     * How a city feels about the town, for the face's tooltip: the band and the number, then every reason. A line that
     * starts with + or - is coloured for it.
     */
    public static List<String> feeling(int relation, int meter, List<RivalCityRules.Modifier> standing) {
        List<String> out = new ArrayList<>();
        int own = RivalCityRules.relation(meter, standing);
        out.add("Standing: " + Reputation.band(relation).displayName + " (" + signed(relation) + ")");
        for (RivalCityRules.Modifier m : standing) out.add(signed(m.amount()) + " " + m.text());
        if (meter != 0) out.add(signed(meter) + " gifts, deliveries and deeds (fades 1 a day)");
        if (relation != own) out.add(signed(relation - own) + " a grand act, while it lasts");
        if (standing.isEmpty() && meter == 0) out.add("Nothing between you yet.");
        if (relation <= RivalCityRules.HOSTILE) out.add("It may raid you, and no bar there passes " + RivalCityRules.HOSTILE_LOYALTY_CAP + ".");
        else if (relation >= RivalCityRules.TREATY) out.add("It won't raid you.");
        return out;
    }

    /** What the one bar at a city stands for, for its tooltip: its loyalty if the town holds it, else each way of winning it. */
    public static List<String> progress(CityStanding s, int relation, boolean heldByAnother) {
        return progress(s, relation, heldByAnother, Map.of());
    }

    /** @param others who else leads which bar there, and how far: "Aurmark 12" */
    public static List<String> progress(CityStanding s, int relation, boolean heldByAnother, Map<Bar, String> others) {
        if (s.holds()) {
            List<String> mine = new ArrayList<>(List.of("Loyalty " + s.loyalty() + " of " + RivalCityRules.JOIN, "How firmly your town holds it."));
            for (Bar b : Bar.values()) if (others.containsKey(b)) mine.add("- " + b.displayName + ": " + others.get(b));
            return mine;
        }
        List<String> out = new ArrayList<>();
        out.add("Winning it");
        for (Bar b : Bar.values()) out.add(others.containsKey(b) ? "- " + b.displayName + ": " + others.get(b) + " leads" : b.displayName + " " + s.bars().get(b) + " of " + RivalCityRules.JOIN);
        if (!others.isEmpty()) out.add("Only one can lead each. What you do takes from theirs first.");
        Cap cap = loyaltyCap(relation, heldByAnother);
        out.add("They don't add up: fill any one to win it.");
        if (cap.value() < RivalCityRules.JOIN) out.add("- Stops at " + cap.value() + (heldByAnother && relation > RivalCityRules.HOSTILE
                ? " while another town holds it" : " while it is Hostile"));
        return out;
    }

    /** The one bar in words, for a line of text: "Trade 40 of 100". */
    public static String leading(Bars bars) {
        return bars.most() == 0 ? "Nothing won there yet" : bars.lead().displayName + " " + bars.most() + " of " + RivalCityRules.JOIN;
    }

    /** When a city that opens routes from this relation will open one, in words. */
    public static String opensWhen(int relation) {
        return relation <= 0 ? "once it no longer thinks ill of you" : "once it is nearly Friendly";
    }

    /**
     * The card for a met city, one line each: who it is, where, its {@code sheet} ({@link CitySheet}), what holds its bar back, the board, and how far each
     * route has come. Its feelings and its bar are drawn over it ({@link #feeling}, {@link #progress}).
     */
    public static List<String> card(RivalCity c, CityStanding s, int hx, int hz, int relation,
                                    boolean heldByAnother, Map<String, String> goodsNames, List<String> sheet) {
        List<String> out = new ArrayList<>();
        out.add(c.trait().displayName + ": " + c.trait().description);
        out.add("Level " + c.level() + " " + c.size().displayName.toLowerCase() + ", " + c.people() + " citizens, "
                + c.buildings().size() + " buildings");
        int dx = c.x() - hx, dz = c.z() - hz;
        out.add((int) Math.round(Math.hypot(dx, dz)) + " blocks " + direction(dx, dz) + " of your Hall");
        out.addAll(sheet);
        Cap cap = loyaltyCap(relation, heldByAnother);
        if (!s.holds()) out.add(cap(cap.why()));
        if (!s.holds() && s.progress(PreachRules.ROUTE, PreachRules.SWAYED) > 0)
            out.add("  " + PreachRules.citizens(s.bar(Bar.SWAY), c.people()) + " of its " + c.people() + " citizens lean to you, " + CityRoutine.people(s.progress(PreachRules.ROUTE, PreachRules.SWAYED)) / 100
                    + " by your preachers. Those drift back while nobody preaches");
        s.held().ifPresent(h -> out.add("Answers to you as " + h.kind().name().toLowerCase() + (h.seat() ? ", you hold its seat" : "")));
        for (CityStanding.Event e : s.events()) out.add("  " + signed(e.amount()) + " " + e.what());
        if (!c.wants().isEmpty()) {
            List<String> w = new ArrayList<>();
            for (String g : c.wants()) w.add(goodsNames.getOrDefault(g, g));
            out.add("Wants " + String.join(", ", w) + "; sells " + goodsNames.getOrDefault(c.speciality(), c.speciality()));
        }
        for (String route : ROUTES) {
            Map<String, Integer> p = s.progress().getOrDefault(route, Map.of());
            if (route.equals(TradeRoute.ROUTE)) out.add(tradeLine(p));
            else if (route.equals(FORCE)) out.add(forceLine(p));
            else out.add(cap(route) + ": " + (p.isEmpty() ? "not started" : summary(p)));
        }
        return out;
    }

    /**
     * The kinds of tribe the Atlas marks: one of the town's own, another chief's, and a rival camp near one of the
     * town's tribes, by its mood ("friendly", "wary", "hostile") or "won" once a town tribe has won it.
     */
    public static final String TRIBE_YOURS = "yours", TRIBE_OTHER = "other", TRIBE_WON = "won", TRIBE_VILLAGE = "village";

    /** A rival camp's Atlas kind: "won" once won, else its mood in lower case. */
    public static String rivalKind(boolean won, String mood) {
        return won ? TRIBE_WON : mood.toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * One line on a tribe for its Atlas tooltip. {@code owner} is the town tribe a rival camp belongs to (unused for
     * a player tribe); {@code size} its members; {@code standing} whether a rival's Totem still stands.
     */
    public static String tribeLine(String kind, String owner, int size, boolean standing) {
        String people = size + (size == 1 ? " member" : " members");
        return switch (kind) {
            case TRIBE_YOURS -> "Your town's tribe, " + people + ".";
            case TRIBE_OTHER -> "Another chief's tribe, " + people + ".";
            case TRIBE_WON -> "Rival camp won by " + owner + ".";
            default -> "Rival camp of " + owner + ": " + kind + ", " + people + (standing ? "." : ", its Totem broken.");
        };
    }

    /** The kind of mark a castle has among the tribes'. */
    public static final String CASTLE = "castle";

    /** One line on a castle, for its Atlas tooltip: {@code lord} is the city whose lord has it or "", and {@code side} the civilization that city is in or "". */
    public static String castleLine(boolean yours, String town, String lord, String side) {
        if (yours) return "Your town holds it.";
        if (!town.isEmpty()) return "Held by " + town + ".";
        return lord.isEmpty() ? "It stands alone." : "Held by the lord of " + lord + (side.isEmpty() || side.equals(lord) ? "." : ", for " + side + ".");
    }

    /** One line on a tribe that belongs to a rival city, for its Atlas tooltip: {@code gives} is what its cart brings, or "" while it has nothing to give. */
    public static String villageLine(String city, int size, String gives) {
        return "Belongs to " + city + ", " + size + (size == 1 ? " member." : " members.") + (gives.isEmpty() ? " It has nothing to give now." : " Brings it food and " + gives + ".");
    }

    // ---- close by a city ---------------------------------------------------------------------------------------------

    /** What a city is in one line: "A village of 24, under Aurmark". */
    public static String who(String size, int people, String under) {
        return "A " + size.toLowerCase(java.util.Locale.ROOT) + " of " + people + (under.isEmpty() ? "" : ", under " + under);
    }

    public static String guards(int many) { return many == 0 ? "No guards" : many + (many == 1 ? " guard" : " guards"); }

    /** Its garrison as it looks from outside. */
    public static String garrison(String strength) { return cap(strength) + " garrison"; }

    /** What fills a bar next, short enough to stand under it. */
    public static String next(Bar bar, CityStanding s, int people) {
        return switch (bar) {
            case TRADE -> s.progress(TradeRoute.ROUTE, TradeRoute.OPEN) <= 0 ? "Open a route at its market"
                    : s.progress(TradeRoute.ROUTE, TradeContracts.TIER) > 0 ? "A contract waits at its market" : "Deliver crates to its market";
            case SWAY -> s.bar(Bar.SWAY) <= 0 ? "Preach there, or hold a festival" : PreachRules.citizens(s.bar(Bar.SWAY), people) + " of its " + people + " lean to you";
            case FORCE -> s.progress(FORCE, SIEGE) > 0 ? "Your siege is declared" : "Plant a War Banner at its gate";
        };
    }

    /** Why its bars stop short. */
    public static String limit(int cap, int relation) {
        return "Stops at " + cap + (relation <= RivalCityRules.HOSTILE ? " while it is Hostile" : " while another town holds it");
    }

    /** The three bars in one line: "Trade 40, Influence 10, Force 0". */
    public static String bars(Bars bars) {
        List<String> parts = new ArrayList<>();
        for (Bar b : Bar.values()) parts.add(b.displayName + " " + bars.get(b));
        return String.join(", ", parts);
    }

    /** How the town stands with the city in a few words: "loyalty 60" of one it holds, else its fullest bar, "trade 40". */
    public static String footing(CityStanding s) {
        return (s.holds() ? "loyalty" : s.bars().lead().displayName.toLowerCase(java.util.Locale.ROOT)) + " " + s.footing();
    }

    /** The Force route's progress keys: a siege declared, the meter kept from a failed night (percent). */
    public static final String FORCE = "force", SIEGE = "siege", KEPT = "kept";

    /** The Force line: a siege under way, or how to declare one. */
    public static String forceLine(Map<String, Integer> p) {
        if (p.getOrDefault(SIEGE, 0) <= 0)
            return "Force: no siege (plant a War Banner by day within 64 blocks of its gate)";
        int kept = p.getOrDefault(KEPT, 0);
        return "Force: a siege is declared (see your War Banner there)" + (kept > 0 ? " (" + kept + "% of the meter kept)" : "");
    }

    /** The Trade line: the route's grade and deliveries, or how to open one. */
    static String tradeLine(Map<String, Integer> p) {
        if (p.getOrDefault(TradeRoute.OPEN, 0) <= 0) return "Trade: no route yet (talk to its market keeper to open one)";
        TradeRoute.Grade g = TradeRoute.Grade.of(p.getOrDefault(TradeRoute.GRADE, 0));
        int done = Integer.bitCount(p.getOrDefault(TradeContracts.DONE, 0));
        String contract = p.getOrDefault(TradeContracts.TIER, 0) > 0 ? ", a contract on offer" : "";
        return "Trade: a " + g.displayName.toLowerCase() + " (" + g.perDay + " a day), " + p.getOrDefault(TradeRoute.DELIVERIES, 0)
                + " deliveries made, " + done + "/3 contracts kept" + contract;
    }

    static String summary(Map<String, Integer> p) {
        List<String> parts = new ArrayList<>();
        new java.util.TreeMap<>(p).forEach((k, v) -> { if (!k.startsWith("last")) parts.add(k + " " + v); });
        if (parts.isEmpty()) return "begun";
        return String.join(", ", parts);
    }

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String signed(int n) {
        return n > 0 ? "+" + n : Integer.toString(n);
    }
}
