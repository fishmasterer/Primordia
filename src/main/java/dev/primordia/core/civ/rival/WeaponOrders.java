package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Weapons a city's market asks for by name (docs/weapon-parts.md). It posts one every few days, keeps the last few open to anyone, and
 * pays far more for one than for any other weapon, out of money it has set aside. The orders follow from the city and the day, so only
 * those that were filled are saved. The screen and the server both price a sale with {@link #sell}.
 */
public final class WeaponOrders {
    private WeaponOrders() {}

    /** Days between two orders, and how many stay open. */
    public static final int EVERY = 3, OPEN = 3;

    /** The share of a weapon's worth that an order pays. */
    public static final double PAYS = 1.5;

    /**
     * @param round which of the city's orders it is, counted from the first day of the world
     * @param blade what the weapon must have for its blade, whatever else it is made of
     * @param days  days it stays open, 1 for the last
     */
    public record Order(int round, Piece blade, int days) {
        /** Any weapon with that blade that didn't come out worse than plain. */
        public boolean fits(Design d, Quality q) { return d.blade() == blade && q.compareTo(Quality.PLAIN) >= 0; }

        /** What it pays for a weapon that fits. Pieces better than its blade count as no better, so that a cheap order can't buy a dear weapon. */
        public int pays(Design d, Quality q) { return Math.max(1, CivTuning.money(Weapon.worth(d.heldTo(blade.tier), q) * PAYS)); }

        /** A weapon it might be filled with, all of one tier: for its picture, and for what it pays, more or less. */
        public Design likely() { return Design.of(blade); }
    }

    /** The orders a city has open, the oldest first, without the rounds that were {@code filled}. */
    public static List<Order> open(UUID city, int level, long day, Set<Integer> filled) {
        long at = day + Math.floorMod(city.getLeastSignificantBits(), (long) EVERY); // not every city on the same morning
        int now = (int) Math.floorDiv(at, (long) EVERY);
        List<Order> out = new ArrayList<>();
        for (int round = now - OPEN + 1; round <= now; round++)
            if (!filled.contains(round)) out.add(new Order(round, blade(city, level, round), (int) ((long) (round + OPEN) * EVERY - at)));
        return List.copyOf(out);
    }

    /** Whether a round is over for good, so that nobody needs to remember that it was filled. */
    public static boolean over(int round, long day) { return round < Math.floorDiv(day, (long) EVERY) - OPEN; }

    /** A village asks for what a tribe can make, and a large city mostly for tier III. Tier IV is never asked for. */
    private static Piece blade(UUID city, int level, int round) {
        SplittableRandom random = new SplittableRandom(city.getMostSignificantBits() ^ city.getLeastSignificantBits() * 31 ^ round * 0x9E3779B97F4A7C15L);
        Family family = Family.values()[random.nextInt(Family.values().length)];
        int roll = random.nextInt(10), tier = level <= 1 ? roll < 5 ? 1 : 2 : roll < (level == 2 ? 7 : 4) ? 2 : 3;
        List<Piece> blades = Piece.of(family, Slot.BLADE).stream().filter(p -> p.tier == tier).toList();
        return blades.get(random.nextInt(blades.size()));
    }

    /**
     * What a market gives for some weapons together.
     *
     * @param prices by weapon, what it brings
     * @param filled by weapon, the round of the order it fills
     */
    public record Sale(Map<UUID, Integer> prices, Map<UUID, Integer> filled) {
        public int total() { return prices.values().stream().mapToInt(Integer::intValue).sum(); }

        /** The part of {@link #total} that orders pay, which the keeper's purse doesn't. */
        public int ordered() { return filled.keySet().stream().mapToInt(prices::get).sum(); }
    }

    /** Each order takes the weapon it pays the most for, the order that ends first before the others, and the market buys the rest. */
    public static Sale sell(List<Order> orders, Collection<Weapon> weapons) {
        Map<UUID, Integer> prices = new HashMap<>(), filled = new HashMap<>();
        for (Order o : orders)
            weapons.stream().filter(w -> !filled.containsKey(w.id()) && o.fits(w.design(), w.quality()))
                    .max(Comparator.<Weapon>comparingInt(w -> o.pays(w.design(), w.quality())).thenComparing(Weapon::id))
                    .ifPresent(w -> {
                        filled.put(w.id(), o.round());
                        prices.put(w.id(), o.pays(w.design(), w.quality()));
                    });
        for (Weapon w : weapons) prices.putIfAbsent(w.id(), MarketRules.weapon(w.design(), w.quality()));
        return new Sale(Map.copyOf(prices), Map.copyOf(filled));
    }
}
