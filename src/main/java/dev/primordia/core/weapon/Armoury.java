package dev.primordia.core.weapon;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** Every player's {@link WeaponBook} in a world, by player. A weapon is in one book, and is worn by one body at most. */
public record Armoury(Map<UUID, WeaponBook> books) {
    public static final Armoury EMPTY = new Armoury(Map.of());

    public Armoury { books = Map.copyOf(books); }

    public WeaponBook of(UUID player) { return books.getOrDefault(player, WeaponBook.EMPTY); }

    public Armoury with(UUID player, UnaryOperator<WeaponBook> change) {
        WeaponBook was = of(player), now = change.apply(was);
        if (now.equals(was)) return this;
        Map<UUID, WeaponBook> all = new HashMap<>(books);
        all.put(player, now);
        return new Armoury(all);
    }

    /** One weapon goes from one player to another, off whoever wore it. Unchanged if {@code from} hasn't got it. */
    public Armoury handOver(UUID weapon, UUID from, UUID to) {
        Optional<Weapon> w = of(from).weapon(weapon);
        if (w.isEmpty() || from.equals(to)) return this;
        return with(from, b -> b.without(weapon)).with(to, b -> b.with(w.get().handedOver()));
    }
}
