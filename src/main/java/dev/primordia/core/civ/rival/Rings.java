package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Optional;

/**
 * How far apart the places of a world lie. Big cities (docs/big-cities.md) need more room between them, so a world whose
 * cities are laid on plans has its rings, and all that is reckoned between two places, a quarter wider. A world keeps the
 * rings it began with for good: which it has is saved with its cities.
 */
public enum Rings {
    /** Every world from before there were plans. */
    USUAL(1, 1, RivalCityRules.BANDS),
    WIDE(1.25, 337 / 256.0, List.of(new RivalCityRules.Band(400, 700, 1, 3), new RivalCityRules.Band(700, 1050, 2, 2), new RivalCityRules.Band(1050, 1450, 4, 2)));

    private final double scale, neighbours;
    private final List<RivalCityRules.Band> bands;

    Rings(double scale, double neighbours, List<RivalCityRules.Band> bands) {
        this.scale = scale;
        this.neighbours = neighbours;
        this.bands = bands;
    }

    public List<RivalCityRules.Band> bands() {
        return bands;
    }

    public Optional<RivalCityRules.Band> at(double distance) {
        for (RivalCityRules.Band b : bands) if (distance >= b.from() && distance < b.to()) return Optional.of(b);
        return Optional.empty();
    }

    /** The land past the last band, where the far cities stand: more lords for every side, that no town needs for its stage. */
    public RivalCityRules.Band far() {
        return new RivalCityRules.Band(edge(), edge() + wide(480), 3, RivalCityRules.FAR_CITIES);
    }

    /** The outer edge of the last band. */
    public int edge() {
        return bands.get(bands.size() - 1).to();
    }

    /** What a rule's distance between two places is here. */
    public int wide(int blocks) {
        return (int) Math.round(blocks * scale);
    }

    /** The same the other way round: a distance measured here, as a rule reckons it, whose numbers are all for the usual rings. */
    public double usual(double blocks) {
        return blocks / scale;
    }

    /**
     * How far apart two cities are to the rules about neighbours ({@link RivalActRules#RANGE}, a siege's relief). Those go
     * from edge to edge: however wide the two are, 175 blocks between square cities of the usual rings is 256 between any here.
     */
    public double neighbours(RivalCity a, RivalCity b) {
        return Math.max(0, a.distanceTo(b.x(), b.z()) - a.wider() - b.wider()) / neighbours;
    }
}
