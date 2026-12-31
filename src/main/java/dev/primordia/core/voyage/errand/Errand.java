package dev.primordia.core.voyage.errand;

/**
 * One trip of an empire's freighter: a real load of one spice, on its way from a star of its own to a star that buys it.
 * Where it is follows from the errands' clock ({@link ErrandRules#leg}), so it is an entity only while someone is near.
 *
 * @param from    the star it loads at, by address
 * @param spice   what it carries, by the spice's id
 * @param lots    lots still aboard
 * @param leaves  when it leaves, on the errands' clock
 * @param trouble whether raiders find it while a pilot is at the same star
 */
public record Errand(long id, String empire, int from, int to, String spice, int lots, long leaves, boolean trouble) {
    /** The same trip, this much later. */
    public Errand later(long ticks) {
        return new Errand(id, empire, from, to, spice, lots, leaves + ticks, trouble);
    }

    public Errand with(int lots) {
        return new Errand(id, empire, from, to, spice, Math.max(0, lots), leaves, trouble);
    }

    /** The same trip with nobody after it any more. */
    public Errand calm() {
        return new Errand(id, empire, from, to, spice, lots, leaves, false);
    }

    /** When it lands, on the errands' clock. */
    public long lands() {
        return leaves + ErrandRules.TRIP;
    }
}
