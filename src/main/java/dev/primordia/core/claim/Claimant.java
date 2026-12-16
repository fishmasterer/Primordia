package dev.primordia.core.claim;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Who owns a claimed chunk: a kind of owner and its id. The built-in kinds match the creature owners in
 * {@code core.ownership.Owner} ({@link #PLAYER}, {@link #SPECIES}, {@link #SETTLEMENT}) plus {@link #TEAM}.
 * Later stages can add their own kinds (a colony, a faction) without touching the claim map: the map only stores
 * the pair, and whoever adds the kind tells the mod who counts as a member or an ally.
 */
public record Claimant(String kind, UUID id) {
    public static final String PLAYER = "player";
    public static final String TEAM = "team";
    public static final String SPECIES = "species";
    /** A tribe camp or town (both are settlements in the ownership model). */
    public static final String SETTLEMENT = "settlement";
    /** A rival city's own land (rival cities foundation design): nobody may break or build there. */
    public static final String CITY = "city";

    public Claimant {
        if (kind == null || kind.isBlank() || kind.indexOf('/') >= 0) throw new IllegalArgumentException("bad claimant kind: " + kind);
        kind = kind.toLowerCase(Locale.ROOT);
        if (id == null) throw new IllegalArgumentException("claimant needs an id");
    }

    public static Claimant player(UUID player) {
        return new Claimant(PLAYER, player);
    }

    public static Claimant team(UUID team) {
        return new Claimant(TEAM, team);
    }

    /** {@code kind/uuid}, the form saved to disk. */
    public String key() {
        return kind + "/" + id;
    }

    public static Optional<Claimant> parse(String key) {
        int slash = key == null ? -1 : key.indexOf('/');
        if (slash <= 0) return Optional.empty();
        try {
            return Optional.of(new Claimant(key.substring(0, slash), UUID.fromString(key.substring(slash + 1))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return key();
    }
}
