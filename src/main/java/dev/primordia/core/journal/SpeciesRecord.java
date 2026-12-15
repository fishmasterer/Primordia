package dev.primordia.core.journal;

/**
 * What one player knows about one wild species.
 *
 * @param name       the species' display name when first met, e.g. "Grazer"
 * @param firstMetDay the world day it was first met
 * @param befriended creatures of this species the player has befriended
 * @param hunted     creatures of this species the player (or their pack) has killed
 */
public record SpeciesRecord(String name, long firstMetDay, int befriended, int hunted) {
    public SpeciesRecord {
        if (name == null) name = "";
        befriended = Math.max(0, befriended);
        hunted = Math.max(0, hunted);
    }

    public SpeciesRecord withBefriended(int n) { return new SpeciesRecord(name, firstMetDay, n, hunted); }

    public SpeciesRecord withHunted(int n) { return new SpeciesRecord(name, firstMetDay, befriended, n); }
}
