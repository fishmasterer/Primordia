package dev.primordia.core.civ.rival;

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

    /** The loyalty a town can reach with a city now, and why it stops there. */
    public record Cap(int value, String why) {}

    public static Cap loyaltyCap(int relation, boolean heldByAnotherNotAtWar) {
        if (relation <= RivalCityRules.HOSTILE)
            return new Cap(RivalCityRules.HOSTILE_LOYALTY_CAP, "hostile: capped at " + RivalCityRules.HOSTILE_LOYALTY_CAP + " until relation is above " + RivalCityRules.HOSTILE);
        if (heldByAnotherNotAtWar) return new Cap(ContestRules.CHALLENGE_CAP, "another town holds it: stay ahead of their loyalty for "
                + ContestRules.OVERTAKE_DAYS + " of their days and it comes over to you, unless it is one of their home cities");
        return new Cap(RivalCityRules.JOIN, "it joins you at " + RivalCityRules.JOIN);
    }

    /** The routes a card reports, with the progress keys each shows. */
    public static final List<String> ROUTES = List.of("trade", "influence", "force");

    /**
     * The card for a met city, one line each: who it is, where, the relation and every modifier, loyalty and its
     * cap, the board, and how far each route has come.
     */
    public static List<String> card(RivalCity c, CityStanding s, int hx, int hz, int meter, List<RivalCityRules.Modifier> standing,
                                    boolean heldByAnotherNotAtWar, Map<String, String> goodsNames) {
        List<String> out = new ArrayList<>();
        out.add(c.trait().displayName + ": " + c.trait().description);
        out.add("Level " + c.level() + " " + c.size().displayName.toLowerCase() + ", " + c.citizens() + " citizens, "
                + c.buildings().size() + " buildings");
        int dx = c.x() - hx, dz = c.z() - hz;
        out.add((int) Math.round(Math.hypot(dx, dz)) + " blocks " + direction(dx, dz) + " of your Hall");
        int relation = RivalCityRules.relation(meter, standing);
        out.add("Relation " + signed(relation) + (relation <= RivalCityRules.HOSTILE ? " (hostile)" : relation >= RivalCityRules.TREATY ? " (a treaty is offered)" : ""));
        for (RivalCityRules.Modifier m : standing) out.add("  " + signed(m.amount()) + " " + m.text());
        if (meter != 0) out.add("  " + signed(meter) + " gifts, deliveries and deeds (fades 1 a day)");
        Cap cap = loyaltyCap(relation, heldByAnotherNotAtWar);
        out.add("Your loyalty " + s.loyalty() + "/" + cap.value() + ": " + cap.why());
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

    /** The Force route's progress keys: a siege declared, the meter kept from a failed night (percent). */
    public static final String FORCE = "force", SIEGE = "siege", KEPT = "kept";

    /** The Force line: a siege under way, or how to declare one. */
    public static String forceLine(Map<String, Integer> p) {
        if (p.getOrDefault(SIEGE, 0) <= 0)
            return "Force: no siege (plant a War Banner by day within 64 blocks of its gate; it opens at dusk)";
        int kept = p.getOrDefault(KEPT, 0);
        return "Force: a siege is declared, it opens at dusk" + (kept > 0 ? " (" + kept + "% of the meter kept)" : "");
    }

    /** The Trade line: the route's grade and deliveries, or how to open one. */
    static String tradeLine(Map<String, Integer> p) {
        if (p.getOrDefault(TradeRoute.OPEN, 0) <= 0) return "Trade: no route yet (sneak-use its market keeper to open one)";
        TradeRoute.Grade g = TradeRoute.Grade.of(p.getOrDefault(TradeRoute.GRADE, 0));
        int done = Integer.bitCount(p.getOrDefault(TradeContracts.DONE, 0));
        String contract = p.getOrDefault(TradeContracts.TIER, 0) > 0 ? ", a contract on offer" : "";
        return "Trade: a " + g.displayName.toLowerCase() + " (" + g.perDay + " a day), " + p.getOrDefault(TradeRoute.DELIVERIES, 0)
                + " deliveries made, " + done + "/3 contracts kept" + contract + (done == 3 ? ", buyout on offer" : "");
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
