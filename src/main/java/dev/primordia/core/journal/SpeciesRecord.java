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
 * @param pieces     parts of its body you know, by base part id: the stamp of the first piece of that part (creature loot, step 2)
 * @param seen       where and when one of them was last seen near the player ({@link Sighting#NONE} before the first)
 */
public record SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond, int study,
                            java.util.Map<String, String> pieces, Sighting seen) {
    /** Blocks a herd must be from the last sighting to write a new one on the same day. */
    public static final int SIGHTING_STEP = 48;

    /**
     * The last sighting of a species.
     *
     * @param day       the world day, or -1 for never
     * @param dimension the level's id, e.g. "minecraft:overworld"
     * @param days      on how many days it has been seen
     */
    public record Sighting(long day, int x, int z, String dimension, int days) {
        public static final Sighting NONE = new Sighting(-1, 0, 0, "", 0);

        public Sighting {
            if (dimension == null) dimension = "";
            days = Math.max(0, days);
        }

        public boolean known() { return day >= 0; }
    }

    public SpeciesRecord {
        if (seen == null) seen = Sighting.NONE;
        pieces = pieces == null ? java.util.Map.of() : java.util.Map.copyOf(pieces);
        if (name == null) name = "";
        if (bond == null) bond = "";
        befriended = Math.max(0, befriended);
        hunted = Math.max(0, hunted);
        if (study < 0) study = StudyLadder.fromOldRecord(befriended, hunted, !bond.isEmpty());
        study &= StudyLadder.FULL | StudyLadder.ABOARD; // the rungs, and the Lab's mark beside them
    }

    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond, int study,
                         java.util.Map<String, String> pieces) {
        this(name, firstMetDay, befriended, hunted, bond, study, pieces, Sighting.NONE);
    }

    /**
     * One of them seen at a place. The same day, level and place (within {@link #SIGHTING_STEP} blocks) changes
     * nothing, so standing among a herd does not rewrite the record every tick.
     */
    public SpeciesRecord seenAt(long day, int x, int z, String dimension) {
        if (dimension == null) dimension = "";
        boolean sameDay = seen.known() && seen.day() == day;
        if (sameDay && seen.dimension().equals(dimension) && Math.hypot(x - seen.x(), z - seen.z()) < SIGHTING_STEP) return this;
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, bond, study, pieces,
                new Sighting(day, x, z, dimension, seen.days() + (sameDay ? 0 : 1)));
    }

    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond, int study) {
        this(name, firstMetDay, befriended, hunted, bond, study, java.util.Map.of());
    }

    /** A record from before the study ladder: the rungs it had reached count as paid. */
    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted, String bond) {
        this(name, firstMetDay, befriended, hunted, bond, -1);
    }

    /** A species just met: no rung paid yet. */
    public SpeciesRecord(String name, long firstMetDay, int befriended, int hunted) {
        this(name, firstMetDay, befriended, hunted, "", 0);
    }

    public SpeciesRecord withName(String n) { return new SpeciesRecord(n, firstMetDay, befriended, hunted, bond, study, pieces, seen); }

    public SpeciesRecord withBefriended(int n) { return new SpeciesRecord(name, firstMetDay, n, hunted, bond, study, pieces, seen); }

    public SpeciesRecord withHunted(int n) { return new SpeciesRecord(name, firstMetDay, befriended, n, bond, study, pieces, seen); }

    /** Records that you know this part. The first piece's stamp is kept. */
    public SpeciesRecord withPiece(String basePart, String stamp) {
        if (basePart == null || basePart.isEmpty() || pieces.containsKey(basePart)) return this;
        java.util.Map<String, String> m = new java.util.HashMap<>(pieces);
        m.put(basePart, stamp == null ? "" : stamp);
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, bond, study, m, seen);
    }

    public SpeciesRecord withBond(dev.primordia.core.progress.CreatureGoals.Bond b) {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, b == null ? "" : b.name(), study, pieces, seen);
    }

    public SpeciesRecord withStudied(StudyLadder.Rung r) {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, bond, study | r.bit(), pieces, seen);
    }

    /** The same, studied at a ship's Lab ({@link StudyLadder#ABOARD}). */
    public SpeciesRecord withStudiedAboard() {
        return new SpeciesRecord(name, firstMetDay, befriended, hunted, bond, study | StudyLadder.ABOARD, pieces, seen);
    }

    public boolean studied(StudyLadder.Rung r) {
        return StudyLadder.has(study, r);
    }

    public dev.primordia.core.progress.CreatureGoals.Bond parsedBond() {
        return dev.primordia.core.progress.CreatureGoals.Bond.parse(bond);
    }
}
