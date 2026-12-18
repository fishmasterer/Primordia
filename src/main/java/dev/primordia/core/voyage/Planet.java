package dev.primordia.core.voyage;

import java.util.List;

/**
 * A stop on the star chart, read from {@code data/<ns>/planets/<id>.json} (space-stage-plan.md section 5). Datapacks
 * add planets the same way. Names are placeholders.
 *
 * @param name      shown on the chart
 * @param ring      1 to 3 counting out from home; 0 for the Kiln at the centre
 * @param angle     where on its ring the chart draws it, degrees clockwise from the top
 * @param dimension the dimension you land in ("primordia:hush"), or "" for one not built yet
 * @param open      whether it can be reached in this version (planets ship in batches)
 * @param gravity   1 is the overworld's
 * @param hazards   hazard ids ({@link Hazard})
 * @param zones     landing zones as x, z pairs
 * @param edge      half the width of the charted area; 0 for none (the End keeps its own shape)
 * @param blurb     one line for the chart
 */
public record Planet(String name, int ring, int angle, String dimension, boolean open, double gravity,
                     List<String> hazards, List<List<Integer>> zones, int edge, String blurb) {
    public Planet {
        hazards = List.copyOf(hazards);
        zones = List.copyOf(zones);
    }

    public List<Hazard> hazardList() {
        return hazards.stream().flatMap(h -> Hazard.byId(h).stream()).toList();
    }

    /** Whether a jump can take you there now: built, open and with a dimension. */
    public boolean reachable() {
        return open && !dimension.isEmpty();
    }
}
