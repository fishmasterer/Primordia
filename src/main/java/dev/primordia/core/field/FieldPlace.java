package dev.primordia.core.field;

/**
 * What a battlefield is made from: the land where two parties met. The same place always gives the same ground, so
 * this is what a world keeps of a battlefield.
 *
 * @param land  the kind of land
 * @param hills how hilly it is round there, 0 for flat to 1 for ridged
 * @param water whether there is water near
 * @param woods how wooded it is, 0 to 1
 * @param seed  the place's own number
 */
public record FieldPlace(FieldLand land, double hills, boolean water, double woods, long seed) {
    public FieldPlace {
        if (!(hills >= 0 && hills <= 1 && woods >= 0 && woods <= 1)) throw new IllegalArgumentException("Hills and woods are shares: " + hills + ", " + woods);
    }
}
