package dev.primordia.core.journal;

/**
 * What one player knows about one wild species.
 *
 * @param name       the species' display name when first met, e.g. "Grazer"
 * @param firstMetDay the world day it was first met
 * @param befriended creatures of this species the player has befriended
 * @param hunted     creatures of this species the player (or their pack) has killed
 * @param bond       Allied or Dominated once a milestone is reached ({@link dev.primordia.core.progress.CreatureGoals.Bond}
 *                   name, empty before)
 */
public record SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond) {
    public SpeciesRecord {
        if (name == null) name = "";
        if (bond == null) bond = "";
        befriended = Math.max(0, befriended);
        hunted = Math.max(0, hunted);
    }

    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted) {
        this(name, firstMetDay, befriended, hunted, "");
    }

    public SpeciesRecord withBefriended(int n) { return new SpeciesRecord(name, firstMetDay, n, hunted, bond); }

    public SpeciesRecord withHunted(int n) { return new SpeciesRecord(name, firstMetDay, befriended, n, bond); }

    public SpeciesRecord withBond(dev.primordia.core.progress.CreatureGoals.Bond b) {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, b == null ? "" : b.name());
    }

    public dev.primordia.core.progress.CreatureGoals.Bond parsedBond() {
        return dev.primordia.core.progress.CreatureGoals.Bond.parse(bond);
    }
}
