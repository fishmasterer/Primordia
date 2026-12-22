package dev.primordia.core.voyage;

import java.util.List;

/**
 * A planet with a world of its own, on the galaxy map, read from {@code data/<ns>/planets/<id>.json} (space-stage-plan.md section 5). Datapacks
 * add planets the same way. Names are placeholders.
 *
 * @param name      shown on the chart
 * @param ring      the drive it takes, 1 to 3; 0 for the Kiln at the centre, which needs marks and no drive
 * @param angle     where on its orbit the map draws it, degrees clockwise from the top
 * @param dimension the dimension you land in ("primordia:hush"), or "" for one not built yet
 * @param open      whether it can be reached in this version (planets ship in batches)
 * @param gravity   1 is the overworld's
 * @param hazards   hazard ids ({@link Hazard})
 * @param zones     landing zones as x, z pairs
 * @param edge      half the width of the charted area; 0 for none (the End keeps its own shape)
 * @param blurb     one line for the chart
 * @param life      what lives there ({@link Life}), or {@link Life#NONE}
 * @param star      which star it circles: "home", "near", "far" or "centre"; "" goes by its ring
 *                  ({@link dev.primordia.core.galaxy.Star.Role#of})
 * @param orbit     its place counting out from the star, from 1; 0 for wherever there is room
 */
public record Planet(String name, int ring, int angle, String dimension, boolean open, double gravity,
                     List<String> hazards, List<List<Integer>> zones, int edge, String blurb, Life life, String star, int orbit) {
    public Planet {
        hazards = List.copyOf(hazards);
        zones = List.copyOf(zones);
        if (life == null) life = Life.NONE;
    }

    /** A planet at its ring's star. */
    public Planet(String name, int ring, int angle, String dimension, boolean open, double gravity,
                  List<String> hazards, List<List<Integer>> zones, int edge, String blurb, Life life) {
        this(name, ring, angle, dimension, open, gravity, hazards, zones, edge, blurb, life, "", 0);
    }

    /** A planet with nothing living on it. */
    public Planet(String name, int ring, int angle, String dimension, boolean open, double gravity,
                  List<String> hazards, List<List<Integer>> zones, int edge, String blurb) {
        this(name, ring, angle, dimension, open, gravity, hazards, zones, edge, blurb, Life.NONE);
    }

    /**
     * A planet's life (space-stage-plan.md step 3): its species are the four its biome's habitat makes, wearing the
     * planet's own part family; its apex guards the Waymark.
     *
     * @param family  the part family's name ("Lithic"); its parts are the ones whose unlock names {@code tag}
     * @param biome   the biome whose species are surveyed ("primordia:hush_plains")
     * @param tag     the biome tag the family's parts name in their unlock ("primordia:is_hush")
     * @param apex    the apex design file ("primordia:apex/hush.json")
     * @param waymark where the Waymark stands, as x, z
     */
    public record Life(String family, String biome, String tag, String apex, List<Integer> waymark) {
        public static final Life NONE = new Life("", "", "", "", List.of());

        public Life {
            waymark = List.copyOf(waymark);
        }

        public boolean isNone() {
            return biome.isEmpty();
        }

        public boolean hasWaymark() {
            return waymark.size() == 2;
        }

        /** Whether an apex guards the Waymark. A dead world's has none: it stays dark until the land round your outpost is Living. */
        public boolean hasApex() {
            return !apex.isEmpty();
        }
    }

    /**
     * Whether sound carries here. Without air only light displays reach anyone. The Kiln (ring 0) is the exception:
     * its makers' floor carries every voice, so the Keeper can be answered in all four.
     */
    public boolean silent() {
        return ring != 0 && hazards.contains(Hazard.NO_AIR.id);
    }

    /** The star it circles. */
    public dev.primordia.core.galaxy.Star.Role starRole() {
        return dev.primordia.core.galaxy.Star.Role.of(star, ring);
    }

    public List<Hazard> hazardList() {
        return hazards.stream().flatMap(h -> Hazard.byId(h).stream()).toList();
    }

    /** Whether a jump can take you there now: built, open and with a dimension. */
    public boolean reachable() {
        return open && !dimension.isEmpty();
    }
}
