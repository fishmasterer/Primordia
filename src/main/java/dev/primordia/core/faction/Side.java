package dev.primordia.core.faction;

import java.util.Optional;
import java.util.UUID;

/**
 * One party in the relations ledger: a player, a players' team, a species, and later a wild tribe, a town or an
 * empire. Saved and compared as {@code kind:id} (for example {@code species:2f0c…}). Kinds are plain strings so a
 * later stage or an add-on can bring its own without a save change.
 */
public record Side(String kind, String id) implements Comparable<Side> {
    public static final String PLAYER = "player", TEAM = "team", SPECIES = "species", TRIBE = "tribe", TOWN = "town", CITY = "city", NATION = "nation";

    public Side {
        if (kind == null || kind.isEmpty() || kind.indexOf(':') >= 0) throw new IllegalArgumentException("Bad side kind: " + kind);
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("A side needs an id");
    }

    public static Side player(UUID id) { return new Side(PLAYER, id.toString()); }

    public static Side team(UUID id) { return new Side(TEAM, id.toString()); }

    /** A species by the string id the rest of the mod uses (the founder genome's UUID). */
    public static Side species(String id) { return new Side(SPECIES, id); }

    public static Side tribe(UUID id) { return new Side(TRIBE, id.toString()); }

    public static Side town(UUID id) { return new Side(TOWN, id.toString()); }

    /** A rival city, as saves had it before each nation had one mind. */
    public static Side city(UUID id) { return new Side(CITY, id.toString()); }

    /** A rival civilization by its id, or a city that is in none by its own. */
    public static Side nation(UUID id) { return new Side(NATION, id.toString()); }

    public boolean is(String k) { return kind.equals(k); }

    public String key() { return kind + ":" + id; }

    /** Reads {@link #key()} back; empty for anything that isn't {@code kind:id}. */
    public static Optional<Side> parse(String key) {
        int c = key == null ? -1 : key.indexOf(':');
        if (c <= 0 || c == key.length() - 1) return Optional.empty();
        return Optional.of(new Side(key.substring(0, c), key.substring(c + 1)));
    }

    /** The order of their {@link #key()}s, without putting those together: a ledger looks a side up thousands of times. */
    @Override
    public int compareTo(Side o) {
        if (kind.equals(o.kind)) return id.compareTo(o.id);
        int n = Math.min(kind.length(), o.kind.length());
        for (int i = 0; i < n; i++) if (kind.charAt(i) != o.kind.charAt(i)) return kind.charAt(i) - o.kind.charAt(i);
        return kind.length() < o.kind.length() ? ':' - o.kind.charAt(n) : kind.charAt(n) - ':'; // one kind begins with the other
    }

    @Override
    public String toString() { return key(); }
}
