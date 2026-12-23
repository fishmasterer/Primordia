package dev.primordia.core.galaxy.people;

/**
 * One thing a camp remembers a team did (docs/planet-peoples.md), Spore's relationship events ({@code eRelationshipEvents}).
 * P5-a keeps the three a ship brings; P5-b adds the ten a visitor on foot can cause, and reads them as a mood.
 *
 * @param kind   what happened, one of the constants here
 * @param weight how good (above 0) or bad it was
 * @param day    the world day it happened
 */
public record Memory(String kind, int weight, long day) {
    /** A ship came down and they met it in awe. */
    public static final String FROM_SKY = "from_sky";
    /** A ship came down and their guards threw spears at it. */
    public static final String SPEARS = "spears";
    /** A ship's beam lifted one of them away (Spore's abduction). */
    public static final String STOLE_ONE = "stole_one";
    /** One that was lifted was set down at its camp again. */
    public static final String RETURNED = "returned";
}
