package dev.primordia.core.journal;

import dev.primordia.core.progress.StudyLadder;

/**
 * What one player knows about one wild species.
 *
 * @param name       the species' display name when first met, e.g. "Grazer"
 * @param firstMetDay the world day it was first met
 * @param befriended creatures of this species the player has befriended
 * @param hunted     creatures of this species the player (or their pack) has killed
 * @param bond       Allied or Dominated once a milestone is reached ({@link dev.primordia.core.progress.CreatureGoals.Bond}
 *                   name, empty before)
 * @param study      study-ladder rungs already paid ({@link StudyLadder.Rung} bits, 0.18). A negative value, as in
 *                   saves from before the ladder, counts every rung already reached as paid.
 */
public record SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond, int study) {
    public SpeciesRecord {
        if (name == null) name = "";
        if (bond == null) bond = "";
        befriended = Math.max(0, befriended);
        hunted = Math.max(0, hunted);
        if (study < 0) study = StudyLadder.fromOldRecord(befriended, hunted, !bond.isEmpty());
        study &= StudyLadder.FULL;
    }

    /** A record from before the study ladder: the rungs it had reached count as paid. */
    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond) {
        this(name, firstMetDay, befriended, hunted, bond, -1);
    }

    /** A species just met: no rung paid yet. */
    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted) {
        this(name, firstMetDay, befriended, hunted, "", 0);
    }

    public SpeciesRecord withBefriended(int n) { return new SpeciesRecord(name, firstMetDay, n, hunted, bond, study); }

    public SpeciesRecord withHunted(int n) { return new SpeciesRecord(name, firstMetDay, befriended, n, bond, study); }

    public SpeciesRecord withBond(dev.primordia.core.progress.CreatureGoals.Bond b) {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, b == null ? "" : b.name(), study);
    }

    public SpeciesRecord withStudied(StudyLadder.Rung r) {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, bond, study | r.bit());
    }

    public boolean studied(StudyLadder.Rung r) {
        return StudyLadder.has(study, r);
    }

    public dev.primordia.core.progress.CreatureGoals.Bond parsedBond() {
        return dev.primordia.core.progress.CreatureGoals.Bond.parse(bond);
    }
}
