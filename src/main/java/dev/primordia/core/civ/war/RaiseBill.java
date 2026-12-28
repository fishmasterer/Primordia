package dev.primordia.core.civ.war;

import java.util.Optional;

/**
 * What raising troops costs: the town's fund pays as far as it goes, and a planet's mineral pays for one of the highest ranks each where it
 * doesn't (docs/minerals.md). They buy no better troop than credits do. Pure; the screen and the server both reckon with it.
 *
 * @param fund     credits the fund has left, 0 for someone who may not spend them
 * @param minerals pieces left in the player's pack
 * @param cost     credits spent so far, and {@code gear} pieces
 */
public record RaiseBill(int fund, int minerals, int cost, int gear) {
    /** The rank from which a mineral makes a troop's gear. */
    public static final Squad.Rank FROM = Squad.Rank.ELITE;

    public static RaiseBill of(int fund, int minerals) { return new RaiseBill(Math.max(0, fund), Math.max(0, minerals), 0, 0); }

    public static boolean fits(Troop to) { return Squad.Rank.at(to.tier()).compareTo(FROM) >= 0; }

    /** How many could be raised to this for {@code price} each with what is left. */
    public int most(Troop to, int price) {
        return price <= 0 ? Integer.MAX_VALUE : fund / price + (fits(to) ? minerals : 0);
    }

    /** The bill with {@code n} more on it, or empty if there isn't enough. */
    public Optional<RaiseBill> with(Troop to, int price, int n) {
        if (price <= 0 || n <= 0) return Optional.of(this);
        if (n > most(to, price)) return Optional.empty();
        int paid = Math.min(n, fund / price), made = n - paid;
        return Optional.of(new RaiseBill(fund - paid * price, minerals - made, cost + paid * price, gear + made));
    }
}
