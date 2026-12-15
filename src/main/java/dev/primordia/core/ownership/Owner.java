package dev.primordia.core.ownership;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Who a creature (and later a hut, building or vehicle) belongs to. A player owns their pet; a species owns its
 * members, so every player who shares the species can lead them; a settlement owns the creatures that live in
 * it. Group owners don't need anyone online.
 *
 * <p>Saved as text, e.g. {@code species:2f0c...}.
 */
public record Owner(Kind kind, UUID id) {
    public enum Kind {
        PLAYER, SPECIES, SETTLEMENT;

        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    public Owner {
        if (kind == null || id == null) throw new IllegalArgumentException("owner needs a kind and an id");
    }

    public static Owner player(UUID id) { return new Owner(Kind.PLAYER, id); }
    public static Owner species(UUID id) { return new Owner(Kind.SPECIES, id); }
    public static Owner settlement(UUID id) { return new Owner(Kind.SETTLEMENT, id); }

    public boolean isGroup() { return kind != Kind.PLAYER; }

    public String encode() { return kind.key() + ":" + id; }

    public static Optional<Owner> parse(String s) {
        if (s == null) return Optional.empty();
        int i = s.indexOf(':');
        if (i <= 0) return Optional.empty();
        try {
            Kind k = Kind.valueOf(s.substring(0, i).toUpperCase(Locale.ROOT));
            return Optional.of(new Owner(k, UUID.fromString(s.substring(i + 1))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override public String toString() { return encode(); }
}
