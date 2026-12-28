package dev.primordia.core.weapon;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Every player's {@link WeaponBook} in a world, by player. A weapon is in one book, and is worn by one body at most.
 *
 * @param chiefs the rival tribes whose chief's weapon has been won, so that one who comes back has no other
 * @param carving how good each player was at carving in a world from before that was on their sheet, until the sheets have it for sure
 */
public record Armoury(Map<UUID, WeaponBook> books, Set<UUID> chiefs, Map<UUID, Double> carving) {
    public static final Armoury EMPTY = new Armoury(Map.of(), Set.of(), Map.of());

    public Armoury {
        books = Map.copyOf(books);
        chiefs = Set.copyOf(chiefs);
        carving = Map.copyOf(carving);
    }

    public WeaponBook of(UUID player) { return books.getOrDefault(player, WeaponBook.EMPTY); }

    public Armoury with(UUID player, UnaryOperator<WeaponBook> change) {
        WeaponBook was = of(player), now = change.apply(was);
        if (now == was || now.equals(was)) return this;
        Map<UUID, WeaponBook> all = new HashMap<>(books);
        all.put(player, now);
        return new Armoury(all, chiefs, carving);
    }

    /** One weapon goes from one player to another, off whoever wore it. Unchanged if {@code from} hasn't got it. */
    public Armoury handOver(UUID weapon, UUID from, UUID to) {
        Optional<Weapon> w = of(from).weapon(weapon);
        if (w.isEmpty() || from.equals(to)) return this;
        return with(from, b -> b.without(weapon)).with(to, b -> b.with(w.get().handedOver()));
    }

    /** The weapon of a rival tribe's chief has been won. */
    public Armoury chiefPaid(UUID rival) {
        Set<UUID> now = new HashSet<>(chiefs);
        now.add(rival);
        return new Armoury(books, now, carving);
    }

    public Armoury withoutCarving() { return carving.isEmpty() ? this : new Armoury(books, chiefs, Map.of()); }
}
