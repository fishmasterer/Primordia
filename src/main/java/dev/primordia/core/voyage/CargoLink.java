package dev.primordia.core.voyage;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A colony's cargo link, after Starfield's outposts: what players put in the barrels by one colony's Outpost block goes to
 * the chests of another colony of the town, or home, with the route each dawn. It rides on Spore's route and adds nothing
 * to it: a load of cargo takes the place of one lot of the colony's own goods, so Markets and a parked ship carry both.
 * Cargo goes first, and the goods left behind wait in the store as they always did.
 *
 * <p>A colony's land is seldom loaded at dawn, so what is to go is packed out of the barrels while it is, and what came
 * waits until its chests are. Pure.
 *
 * @param to  the key of the colony it goes to ({@link Outpost#key}), {@link #HOME}, or "" for no link
 * @param out what is packed and waits for a dawn, by item id
 * @param in  what has come and waits for a chest, by item id
 */
public record CargoLink(String to, Map<String, Integer> out, Map<String, Integer> in) {
    /** The town's Launch Pad. No planet's id looks like this. */
    public static final String HOME = "@home";
    public static final CargoLink NONE = new CargoLink("", Map.of(), Map.of());
    /** Items in one load, which takes one lot's place on the route. A lot is made from nothing and is 4; these are the players' own. */
    public static final int LOAD = 16;
    /** The most that waits for a chest before the links to a colony rest. */
    public static final int ARRIVALS = 256;

    public CargoLink {
        out = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(out));
        in = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(in));
    }

    /** How much a colony can have packed: a load for each lot its store holds, so a Granary helps here too. */
    public static int hold(Outpost o) {
        return LOAD * ColonyRules.store(o);
    }

    /** Loads a dawn that home sends to the one colony chosen: by itself, for each city the town holds, and at most. */
    public static final int HOME_LOADS = 2, CITY_LOADS = 1, HOME_MOST = 8;

    public static int homeLoads(int cities) {
        return Math.min(HOME_MOST, HOME_LOADS + CITY_LOADS * Math.max(0, cities));
    }

    public static int count(Map<String, Integer> items) {
        return items.values().stream().mapToInt(Integer::intValue).sum();
    }

    public boolean linked() {
        return !to.isEmpty();
    }

    public boolean empty() {
        return !linked() && out.isEmpty() && in.isEmpty();
    }

    /** Points the link somewhere else, or nowhere: then what was packed goes back to the chests here. */
    public CargoLink withTo(String next) {
        return next.isEmpty() ? new CargoLink("", Map.of(), plus(in, out)) : new CargoLink(next, out, in);
    }

    public CargoLink pack(String item, int n) {
        return new CargoLink(to, plus(out, Map.of(item, n)), in);
    }

    public CargoLink arrive(Map<String, Integer> items) {
        return new CargoLink(to, out, plus(in, items));
    }

    /** Takes up to {@code n} of an item off what waits for a chest. */
    public CargoLink unload(String item, int n) {
        Map<String, Integer> left = new LinkedHashMap<>(in);
        left.computeIfPresent(item, (k, had) -> had > n ? had - n : null);
        return new CargoLink(to, out, left);
    }

    /** What one dawn's route takes: the items, the lots of the route they fill, and the link after. */
    public record Sent(Map<String, Integer> items, int lots, CargoLink left) {}

    /**
     * @param lots what the route can carry today
     * @param room items there is room for at the other end
     */
    public Sent send(int lots, int room) {
        int n = linked() ? Math.max(0, Math.min(lots * LOAD, room)) : 0;
        Map<String, Integer> go = new LinkedHashMap<>(), stay = new LinkedHashMap<>();
        int sent = 0;
        for (var e : out.entrySet()) {
            int k = Math.min(n - sent, e.getValue());
            if (k > 0) go.put(e.getKey(), k);
            if (e.getValue() > k) stay.put(e.getKey(), e.getValue() - k);
            sent += k;
        }
        return new Sent(go, (sent + LOAD - 1) / LOAD, new CargoLink(to, stay, in));
    }

    private static Map<String, Integer> plus(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> sum = new LinkedHashMap<>(a);
        b.forEach((k, n) -> { if (n > 0) sum.merge(k, n, Integer::sum); });
        return sum;
    }
}
