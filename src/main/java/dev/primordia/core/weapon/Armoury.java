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
 */
public record Armoury(Map<UUID, WeaponBook> books, Set<UUID> chiefs) {
    public static final Armoury EMPTY = new Armoury(Map.of(), Set.of());

    public Armoury {
        books = Map.copyOf(books);
        chiefs = Set.copyOf(chiefs);
    }

    public WeaponBook of(UUID player) { return books.getOrDefault(player, WeaponBook.EMPTY); }

    public Armoury with(UUID player, UnaryOperator<WeaponBook> change) {
        WeaponBook was = of(player), now = change.apply(was);
        if (now == was || now.equals(was)) return this;
        Map<UUID, WeaponBook> all = new HashMap<>(books);
        all.put(player, now);
        return new Armoury(all, chiefs);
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
        return new Armoury(books, now);
    }

    /** Off {@code who}, in every book but {@code owner}'s: someone else's weapon doesn't stay on a creature that changed hands. */
    public Armoury onlyFrom(UUID who, UUID owner) {
        Armoury now = this;
        for (UUID p : books.keySet()) if (!p.equals(owner)) now = now.with(p, b -> b.takeOff(who));
        return now;
    }
}
