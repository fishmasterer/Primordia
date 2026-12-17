package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.faction.Stance;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Trade routes between player towns (rival-multiplayer design, step 3). A route to another team's town works like a
 * route to a city, and pays both ends, as Civ's trade routes do: the sender is paid wealth for each crate, the
 * receiver gets the goods in its Market and a little wealth, and the two towns' meter rises. War closes a route.
 * Deliveries that count are capped per route and by the receiver's size, so two friends can't print wealth by
 * shuttling crates back and forth.
 */
public final class PlayerTrade {
    private PlayerTrade() {}

    /** Items in one crate, as for a city. */
    public static final int CRATE = 16;
    /** Crates a route counts a day. */
    public static final int PER_ROUTE_DAY = 3;
    /** Wealth to the sender for a crate, and the extra for a good the receiver wants. */
    public static final int SENDER_PAY = 2, WANT_PAY = 1;
    /** Wealth to the receiver for each crate it takes in. */
    public static final int RECEIVER_PAY = 1;
    /** Meter between the towns for each crate, up to a cap a day. */
    public static final int METER = 1, METER_DAY_CAP = 5;
    /** Each town's Market shows two wants; automatic ones rotate every few online days. */
    public static final int WANTS = 2, ROTATE_DAYS = 3;
    /** A town takes in at most this many crates a day from all routes: one per this many citizens, at least the floor. */
    public static final int CITIZENS_PER_CRATE = 5, MIN_RECEIVED = 2;

    public enum Refusal { SAME_TOWN, NOT_MET, AT_WAR, ALREADY_OPEN }

    public static Optional<Refusal> openRefusal(boolean sameTown, boolean met, Stance stance, boolean open) {
        if (sameTown) return Optional.of(Refusal.SAME_TOWN);
        if (!met) return Optional.of(Refusal.NOT_MET);
        if (stance == Stance.WAR) return Optional.of(Refusal.AT_WAR);
        if (open) return Optional.of(Refusal.ALREADY_OPEN);
        return Optional.empty();
    }

    /** Crates a town can take in a day from every route together. */
    public static int receiverCap(int citizens) {
        return Math.max(MIN_RECEIVED, citizens / CITIZENS_PER_CRATE);
    }

    /** Why a crate doesn't count today, or empty: the route's day and the receiver's day are both counted. */
    public enum Full { ROUTE, RECEIVER }

    public static Optional<Full> full(int routeToday, int receiverToday, int receiverCitizens) {
        if (routeToday >= PER_ROUTE_DAY) return Optional.of(Full.ROUTE);
        if (receiverToday >= receiverCap(receiverCitizens)) return Optional.of(Full.RECEIVER);
        return Optional.empty();
    }

    public static int senderPay(boolean wanted) {
        return SENDER_PAY + (wanted ? WANT_PAY : 0);
    }

    /** The meter a crate adds when {@code gainedToday} has already been added between the two towns today. */
    public static int meterGain(int gainedToday) {
        return Math.max(0, Math.min(METER, METER_DAY_CAP - gainedToday));
    }

    /** A town's automatic wants for a rotation: two market goods, deterministic per town. */
    public static List<String> autoWants(long seed, long rotation) {
        List<String> pool = new ArrayList<>(RivalCityRules.GOODS);
        java.util.Collections.shuffle(pool, new Random(seed ^ (rotation * 0x5851F42D4C957F2DL)));
        return List.copyOf(pool.subList(0, WANTS));
    }

    /** The wants shown: those set by the town (up to {@link #WANTS}), the rest filled from the automatic ones. */
    public static List<String> wants(List<String> set, List<String> auto) {
        List<String> out = new ArrayList<>();
        for (String s : set) if (out.size() < WANTS && !out.contains(s)) out.add(s);
        for (String a : auto) if (out.size() < WANTS && !out.contains(a)) out.add(a);
        return List.copyOf(out);
    }
}
