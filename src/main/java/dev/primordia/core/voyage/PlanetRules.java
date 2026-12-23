package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.DriveRange;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The chart, jumps, exposure and the soft edge (space-stage-plan.md sections 4 to 6). Pure.
 */
public final class PlanetRules {
    private PlanetRules() {}

    /** The id the chart uses for home (the Launch Pad). */
    public static final String HOME = "home";
    /** The chart opens when the pilot climbs to this height, above the clouds. */
    public static final int CHART_ALTITUDE = 200;
    /** Arriving, the ship appears this far above the ground. */
    public static final int ARRIVE_ABOVE = 24;

    /** Why a jump can't happen. */
    public enum JumpRefusal { NOT_PILOT, TOO_LOW, UNKNOWN, CLOSED, RING_LOCKED, TOO_HEAVY, NO_FUEL, ALREADY_THERE, KILN_SHUT }

    /** Fuel for a jump: one unit per ring crossed from home; going home is always free (anti-grind rule 2). */
    public static int fuel(String target, Planet p) {
        if (HOME.equals(target) || p == null) return 0;
        return Math.max(1, p.ring());
    }

    /** The outermost ring a ship's drive reaches. Ring 2 and 3 drives are found on planets (plan step 4). */
    public static int driveRing(Set<String> drives) {
        if (drives.contains("ring3")) return 3;
        if (drives.contains("ring2")) return 2;
        return 1;
    }

    /** How a first landing is remembered among the drive parts ({@link #driveRing} ignores these). */
    public static String landedMark(String planetId) {
        return "landed:" + planetId;
    }

    /** DNA for the first landing on a planet (anti-grind rule 1: only firsts pay). */
    public static int firstLandingDna(Planet p) {
        return 100 * Math.max(1, p.ring());
    }

    /**
     * The drive a set of landings has earned, if it's new: landing on two different planets of a ring tunes the
     * drive for the next ring out. Until each planet's Waymark exists, this is how the rings open.
     *
     * @param marks   the player's drive parts and landing marks
     * @param planets every planet, by id
     */
    public static Optional<String> earnedDrive(Set<String> marks, java.util.Map<String, Planet> planets) {
        int drive = driveRing(marks);
        if (drive >= 3) return Optional.empty();
        long landed = planets.entrySet().stream()
                .filter(e -> e.getValue().ring() == drive && marks.contains(landedMark(e.getKey()))).count();
        return landed >= 2 ? Optional.of("ring" + (drive + 1)) : Optional.empty();
    }

    /**
     * Whether the pilot may jump.
     *
     * @param target    the planet id, or {@link #HOME}
     * @param planet    the planet, or null for home or an unknown id
     * @param here      the dimension the ship is in now
     * @param homeDim   the dimension of the Launch Pad
     */
    public static Optional<JumpRefusal> jumpRefusal(boolean pilot, double altitude, String target, Planet planet,
                                                    String here, String homeDim, int drive, int fuel) {
        return jumpRefusal(pilot, altitude, target, planet, here, homeDim, drive, fuel, false);
    }

    /**
     * @param kilnOpen the pilot's team holds the Waymarks that open the centre ({@link SurveyRules#kilnOpen}); the
     *                 Kiln (ring 0) needs those and no drive
     */
    public static Optional<JumpRefusal> jumpRefusal(boolean pilot, double altitude, String target, Planet planet,
                                                    String here, String homeDim, int drive, int fuel, boolean kilnOpen) {
        return jumpRefusal(pilot, altitude, target, planet, here, homeDim, drive, fuel, kilnOpen, fuel(target, planet));
    }

    /** As below, for a ship its drive throws the whole of its range. */
    public static Optional<JumpRefusal> jumpRefusal(boolean pilot, double altitude, String target, Planet planet,
                                                    String here, String homeDim, int drive, int fuel, boolean kilnOpen, int cost) {
        return jumpRefusal(pilot, altitude, target, planet, here, homeDim, drive, DriveRange.of(drive), fuel, kilnOpen, cost);
    }

    /**
     * @param reach how far the ship hops ({@code ShipStats.reach}): a heavy one may have the drive for a planet and still not get there
     * @param cost  what this jump costs from where the ship is ({@link DriveRange#planetCost})
     */
    public static Optional<JumpRefusal> jumpRefusal(boolean pilot, double altitude, String target, Planet planet,
                                                    String here, String homeDim, int drive, double reach, int fuel, boolean kilnOpen, int cost) {
        if (!pilot) return Optional.of(JumpRefusal.NOT_PILOT);
        if (altitude < CHART_ALTITUDE - 16) return Optional.of(JumpRefusal.TOO_LOW);
        if (HOME.equals(target)) return here.equals(homeDim) ? Optional.of(JumpRefusal.ALREADY_THERE) : Optional.empty();
        if (planet == null) return Optional.of(JumpRefusal.UNKNOWN);
        if (!planet.reachable()) return Optional.of(JumpRefusal.CLOSED);
        if (planet.ring() == 0 && !kilnOpen) return Optional.of(JumpRefusal.KILN_SHUT);
        if (planet.ring() > drive) return Optional.of(JumpRefusal.RING_LOCKED);
        if (planet.dimension().equals(here)) return Optional.of(JumpRefusal.ALREADY_THERE);
        if (tooHeavy(planet, reach, cost)) return Optional.of(JumpRefusal.TOO_HEAVY);
        if (fuel < cost) return Optional.of(JumpRefusal.NO_FUEL);
        return Optional.empty();
    }

    /** Whether a ship's reach falls short of a planet its drive could otherwise make. One it is already beside costs nothing and is always open. */
    public static boolean tooHeavy(Planet planet, double reach, int cost) {
        return cost > 0 && reach < DriveRange.fromHome(planet.ring());
    }

    // ---- exposure --------------------------------------------------------------------------------------------

    /** Seconds from empty to full with no cover at all, in clear weather. A storm halves it. */
    public static final double FILL_SECONDS = 120;
    /** Shelter empties the meter this much a second: a ship or a Landing Beacon, and a cave or a room more slowly. */
    public static final double DRAIN = 0.2, ENCLOSED_DRAIN = 0.05;
    /** How much faster than {@link #FILL_SECONDS} space itself takes a body with no ship round it. */
    public static final double DEEP_PACE = 2;
    /** A full meter hurts this much every {@link #HURT_EVERY} seconds. */
    public static final float HURT = 1f;
    public static final int HURT_EVERY = 2;

    /** The worst hazard here for this body: the lowest resistance, or 1 if there's nothing to fear. */
    public static double cover(List<Hazard> hazards, Set<String> abilities, Set<Hazard> worn) {
        double worst = 1;
        for (Hazard h : hazards) worst = Math.min(worst, h.resist(abilities, worn));
        return worst;
    }

    /** The hazard this body covers least, if any gets through: what to put on next. */
    public static Optional<Hazard> lacks(List<Hazard> hazards, Set<String> abilities, Set<Hazard> worn) {
        return hazards.stream().filter(h -> h.resist(abilities, worn) < 1).min(java.util.Comparator.comparingDouble(h -> h.resist(abilities, worn)));
    }

    /** One second of exposure: fills by what cover doesn't keep off, empties under shelter. 0 to 1. */
    public static double expose(double meter, double cover, boolean sheltered) {
        return expose(meter, cover, sheltered, 1);
    }

    /** @param pace how fast the planet's hazards bite at its level ({@link TerraRules.Stage#exposure}); at 0 it is all shelter */
    public static double expose(double meter, double cover, boolean sheltered, double pace) {
        return expose(meter, cover, sheltered ? Shelter.FULL : Shelter.NONE, pace);
    }

    /** What keeps a hazard off besides the body. */
    public enum Shelter {
        NONE,
        /** A cave, a hole or a room: {@link Enclosure}. */
        ENCLOSED,
        /** A ship, a Landing Beacon, an outpost or a Living planet. */
        FULL
    }

    public static double expose(double meter, double cover, Shelter shelter, double pace) {
        double next = shelter == Shelter.FULL || pace <= 0 ? meter - DRAIN : shelter == Shelter.ENCLOSED ? meter - ENCLOSED_DRAIN
                : meter + (1 - cover) * pace / FILL_SECONDS;
        return Math.max(0, Math.min(1, next));
    }

    /** Whether a full meter hurts on this second. */
    public static boolean hurts(double meter, long second) {
        return meter >= 1 && second % HURT_EVERY == 0;
    }

    // ---- the soft edge ---------------------------------------------------------------------------------------

    /** Whether a spot is past the charted area (a square {@code edge} each way from the centre). */
    public static boolean pastEdge(Planet p, double x, double z) {
        return p.edge() > 0 && (Math.abs(x) > p.edge() || Math.abs(z) > p.edge());
    }

    /** The push back toward the centre for a ship past the edge, blocks a tick, as x and z. */
    public static double[] turnBack(Planet p, double x, double z) {
        double dx = Math.abs(x) > p.edge() ? -Math.signum(x) : 0, dz = Math.abs(z) > p.edge() ? -Math.signum(z) : 0;
        return new double[]{dx * 0.4, dz * 0.4};
    }
}
