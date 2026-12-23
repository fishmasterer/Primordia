package dev.primordia.core.galaxy.people;

import dev.primordia.core.faction.DeedTuning;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a camp can remember of a team (docs/planet-peoples.md, "Mood"): Spore's ten relationship events
 * ({@code eRelationshipEvents}), the three a ship brings, meeting a need, taking sides and being uplifted. Each kind is
 * one memory per team that new events add to, as far as its row's caps let it, and that fades a little each dawn, by
 * brief G's engine ({@link dev.primordia.core.faction.Memories}). Every number is a starting value.
 */
public final class PeopleMemory {
    private PeopleMemory() {}

    // A ship's.
    /** A ship came down and they met it in awe. */
    public static final String FROM_SKY = "from_sky";
    /** A ship came down and their guards threw spears at it. */
    public static final String SPEARS = "spears";
    /** A ship's beam lifted one of them away (Spore's abduction). */
    public static final String STOLE_ONE = "stole_one";
    /** One that was lifted was set down at its camp again: half the grudge back. */
    public static final String RETURNED = "returned";
    // On foot: Spore's ten.
    /** Food dropped by the fire or handed to the chief; its size is the food's worth. */
    public static final String GIFT = "gift";
    /** A performance at their fire at night: an instrument played for them. */
    public static final String SOCIAL = "social";
    /** One of them joined the team's ship as crew. */
    public static final String RECRUIT = "recruit";
    /** All the planet's camps are Friendly with the team: they are its allies. */
    public static final String CONVERT = "convert";
    /** One of them was struck. */
    public static final String ATTACK = "attack";
    /** One of them was killed. */
    public static final String KILL = "kill";
    /** Their chief was beaten and their store taken. */
    public static final String RAID = "raid";
    /** A young one was lifted or carried off. */
    public static final String STEAL_BABY = "steal_baby";
    /** A hut, the totem or a tool rack was harmed. */
    public static final String HARM = "harm";
    /** A tool rack was broken. */
    public static final String DESTROY_TOOL = "destroy_tool";
    // Ours.
    /** The team met what the camp asked: the strongest good memory. */
    public static final String NEED_MET = "need_met";
    /** The team did good by a camp this one feuds with; its size is half that good. */
    public static final String TOOK_SIDES = "took_sides";
    /** The team raised the people toward cities (brief E2's hook). */
    public static final String UPLIFTED = "uplifted";

    // A city's.
    /** A ship frightened the city (Spore's "city panicked"). */
    public static final String PANICKED = "panicked";
    /** A ship or its people hurt the city. */
    public static final String CITY_HARMED = "harmed";
    /** A bomb burnt one of its buildings (Spore's "building destroyed"). */
    public static final String DESTROYED = "destroyed";
    /** Water or lava was let in toward it (Spore's "city flooded"). */
    public static final String FLOODED = "flooded";
    /** One of its citizens was lifted away (Spore's "citizen abducted"). */
    public static final String ABDUCTED = "abducted";
    /** Spice was taken from the vent it works (Spore's "spice stolen"). */
    public static final String SPICE_STOLEN = "spice_stolen";
    /** A climate tool near it pushed the planet toward a better level, or away from it (Spore's good and bad tool use). */
    public static final String GOOD_TOOL = "good_tool", BAD_TOOL = "bad_tool";
    /** A cheer ray or fireworks (Spore's friendly tools, with one cap between them). */
    public static final String CHEERED = "cheered";
    /** Ours: its market sold or bought a lot. */
    public static final String TRADE_DONE = "trade_done";
    /** Ours: a request of its chief done. */
    public static final String REQUEST_DONE = "request_done";
    /** Ours: the team fought beside its nation, or assaulted it. */
    public static final String FOUGHT_FOR = "fought_for", FOUGHT_AGAINST = "fought_against";
    /** Ours: terms of peace carried to the end. */
    public static final String PEACE_MADE = "peace_made";
    /** Ours: the team took it by assault; remembered when its tribute ends. */
    public static final String TAKEN = "taken";

    /** Each kind's row: base, repeat the same day, lowest, highest, fade a dawn, and a multiplier of the event's size. */
    public static final Map<String, DeedTuning> ROWS;

    static {
        Map<String, DeedTuning> m = new LinkedHashMap<>();
        m.put(FROM_SKY, new DeedTuning(10, 0, 0, 10, 0, 1));
        m.put(SPEARS, new DeedTuning(-5, 0, -5, 0, 0.25, 1));
        m.put(STOLE_ONE, new DeedTuning(-20, 1, -60, 0, 0.5, 1));
        m.put(RETURNED, new DeedTuning(10, 1, 0, 30, 0.5, 1));
        m.put(GIFT, new DeedTuning(1, 0.7, 0, 30, 1, 0.25));
        m.put(SOCIAL, new DeedTuning(8, 0.3, 0, 25, 1, 1));
        m.put(RECRUIT, new DeedTuning(5, 0, 0, 5, 0, 1));
        m.put(CONVERT, new DeedTuning(10, 0, 0, 10, 0, 1));
        m.put(ATTACK, new DeedTuning(-6, 0.8, -40, 0, 1, 1));
        m.put(KILL, new DeedTuning(-25, 1, -80, 0, 0.5, 1));
        m.put(RAID, new DeedTuning(-30, 1, -60, 0, 0.5, 1));
        m.put(STEAL_BABY, new DeedTuning(-35, 1, -70, 0, 0.3, 1));
        m.put(HARM, new DeedTuning(-3, 0.8, -30, 0, 1, 1));
        m.put(DESTROY_TOOL, new DeedTuning(-15, 1, -30, 0, 0.5, 1));
        m.put(NEED_MET, new DeedTuning(25, 1, 0, 60, 0.5, 1));
        m.put(TOOK_SIDES, new DeedTuning(-1, 1, -40, 0, 1, 1));
        m.put(UPLIFTED, new DeedTuning(30, 0, 0, 30, 0, 1));
        m.put(PANICKED, new DeedTuning(-10, 0, -30, 0, 1, 1));
        m.put(CITY_HARMED, new DeedTuning(-20, 0, -80, 0, 1, 1));
        m.put(DESTROYED, new DeedTuning(-15, 1, -60, 0, 0.5, 1));
        m.put(FLOODED, new DeedTuning(-20, 0, -40, 0, 0.5, 1));
        m.put(ABDUCTED, new DeedTuning(-20, 1, -60, 0, 0.5, 1));
        m.put(SPICE_STOLEN, new DeedTuning(-10, 0, -30, 0, 0.5, 1));
        m.put(GOOD_TOOL, new DeedTuning(5, 0, 0, 20, 0.5, 1));
        m.put(BAD_TOOL, new DeedTuning(-8, 0, -30, 0, 0.5, 1));
        m.put(CHEERED, new DeedTuning(1, 1, 0, 50, 0.5, 1));
        m.put(TRADE_DONE, new DeedTuning(3, 0.5, 0, 20, 0.5, 1));
        m.put(REQUEST_DONE, new DeedTuning(15, 1, 0, 45, 0.5, 1));
        m.put(FOUGHT_FOR, new DeedTuning(20, 1, 0, 40, 0.5, 1));
        m.put(FOUGHT_AGAINST, new DeedTuning(-30, 1, -60, 0, 0.5, 1));
        m.put(PEACE_MADE, new DeedTuning(20, 0, 0, 20, 0.25, 1));
        m.put(TAKEN, new DeedTuning(-40, 0, -60, 0, 0.25, 1));
        ROWS = java.util.Collections.unmodifiableMap(m);
    }

    /** A kind's row; nothing for a kind it doesn't know (a newer save's). */
    public static DeedTuning row(String kind) {
        return ROWS.getOrDefault(kind, DeedTuning.NONE);
    }
}
