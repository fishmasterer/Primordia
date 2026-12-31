package dev.primordia.core.civ;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A small staged scene of two to six citizens, as Spore's cities and camps have them: who stands where, what each does in
 * turn, and when it may be seen. Shipped ones are in {@code data/primordia/scenes}; see {@code docs/scenes.md}.
 *
 * @param where     one of {@link #WHERE}, or {@code building:<kind>}
 * @param places    a place for each actor: blocks east and south of the middle
 * @param steps     what each does, one after the other; {@code actor} -1 is all of them
 * @param prop      a block shown in the middle, or empty
 * @param circle    everyone faces the middle, and a player may stand in; otherwise they face south, in a row
 * @param joy       joining it pleases the people in it
 */
public record Scene(String where, List<Place> places, List<Step> steps, String prop, boolean circle, boolean joy, When when, int weight) {
    public static final int FEWEST = 2, MOST = 6;
    /** A scene lasts this long at least and at most, in ticks. */
    public static final int SHORTEST = 60, LONGEST = 1200;
    /** Places are this near the middle. */
    public static final int REACH = 5;
    public static final Set<String> WHERE = Set.of("square", "street", "gate", "firepit", "fire", "rubble");
    /** What an actor can do. */
    public static final Set<String> MOVES = Set.of("cheer", "dance", "work", "sit", "eat", "bow", "talk", "argue", "sing", "look_out", "watch", "wait", "put_out", "drum");
    /** The move for "work": what is in hand says which. */
    public static dev.primordia.core.anim.Activity work(String holds) {
        return switch (holds) {
            case "tribe_mallet" -> dev.primordia.core.anim.Activity.HAMMER;
            case "tribe_spear" -> dev.primordia.core.anim.Activity.DRILL;
            case "tribe_basket" -> dev.primordia.core.anim.Activity.LIFT;
            case "protest_sign" -> dev.primordia.core.anim.Activity.WAVE;
            default -> dev.primordia.core.anim.Activity.CRAFT;
        };
    }
    /** What an actor can hold: the mod's own tools, or a bucket. */
    public static final Set<String> TOOLS = Set.of("", "tribe_mallet", "tribe_spear", "tribe_shield", "tribe_basket", "protest_sign", "water_bucket");
    public static final Set<String> TIMES = Set.of("any", "dawn", "day", "dusk", "night"), ATTITUDES = Set.of("any", "friendly", "neutral", "hostile"),
            SPECIALITIES = Set.of("any", "trade", "craft", "war", "faith", "farm"),
            AFTER = Set.of("none", "taken", "won", "festival", "siege", "raid", "birth", "protest", "request", "ruins", "fire", "captured"), STAGES = Set.of("both", "tribe", "civ");

    /** @param holds a tool this actor has in hand, or empty; {@code young} asks for a young one if there is one */
    public record Place(double x, double z, String holds, boolean young) {}

    /** @param ticks how long it lasts; the next step starts after it */
    public record Step(int actor, String move, int ticks) {}

    /**
     * When it may be seen.
     *
     * @param least    the mood it needs, 0 to 100, and {@code most} the highest it is still seen at
     * @param greets   {@code attitude} is of the nearest player's town, not of the place's own side
     * @param after    something that happened here lately, or "none"
     * @param needs    buildings that must stand
     */
    public record When(double least, double most, String time, String speciality, String attitude, boolean greets, String after, List<String> needs, String stage) {
        public static final When ALWAYS = new When(0, 100, "any", "any", "any", false, "none", List.of(), "both");

        /** Set by something that marks this place or this hour out from any other. */
        boolean notable() {
            return !after.equals("none");
        }

        boolean particular() {
            return !speciality.equals("any") || !attitude.equals("any");
        }
    }

    public Scene {
        places = List.copyOf(places);
        steps = List.copyOf(steps);
    }

    /** Whether it is only played when something calls for it at once, a fire or the city's capture, and never by chance or at a stand. */
    public boolean urgent() {
        return when.after.equals("fire") || when.after.equals("captured");
    }

    /** Whether a Scene Stand can play it: it needs nothing but room and people. */
    public boolean staged() {
        return !urgent() && !where.equals("fire") && !where.equals("rubble");
    }

    public int lasts() {
        return steps.stream().mapToInt(Step::ticks).sum();
    }

    /** The step on at this tick of the scene, or the last one. */
    public Step at(int tick) {
        int t = 0;
        for (Step s : steps) if (tick < (t += s.ticks)) return s;
        return steps.get(steps.size() - 1);
    }

    /** What is wrong with it, so that a bad data pack can't stall anybody. */
    public void check(Consumer<String> problem) {
        if (places.size() < FEWEST || places.size() > MOST) problem.accept("needs " + FEWEST + " to " + MOST + " places, has " + places.size());
        for (Place p : places) {
            if (!Double.isFinite(p.x) || !Double.isFinite(p.z) || Math.hypot(p.x, p.z) > REACH) problem.accept("a place is over " + REACH + " blocks from the middle");
            if (!TOOLS.contains(p.holds)) problem.accept("unknown tool " + p.holds);
        }
        for (int i = 0; i < places.size(); i++)
            for (int j = 0; j < i; j++)
                if (Math.hypot(places.get(i).x - places.get(j).x, places.get(i).z - places.get(j).z) < 1) problem.accept("places " + j + " and " + i + " are the same spot");
        if (steps.isEmpty()) problem.accept("has no steps");
        for (Step s : steps) {
            if (s.actor < -1 || s.actor >= places.size()) problem.accept("a step names actor " + s.actor);
            if (!MOVES.contains(s.move)) problem.accept("unknown move " + s.move);
            if (s.ticks < 1) problem.accept("a step lasts " + s.ticks);
        }
        if (lasts() < SHORTEST || lasts() > LONGEST) problem.accept("lasts " + lasts() + " ticks, not " + SHORTEST + " to " + LONGEST);
        if (!WHERE.contains(where) && !where.startsWith("building:")) problem.accept("unknown place " + where);
        if (where.equals("fire") && !when.after.equals("fire")) problem.accept("a scene at a fire is after \"fire\"");
        if (where.equals("rubble") && !when.after.equals("ruins")) problem.accept("a scene at rubble is after \"ruins\"");
        if (when.least > when.most) problem.accept("its mood range is empty");
        known(when.time, TIMES, "time", problem);
        known(when.speciality, SPECIALITIES, "speciality", problem);
        known(when.attitude, ATTITUDES, "attitude", problem);
        known(when.after, AFTER, "after", problem);
        known(when.stage, STAGES, "stage", problem);
        if (weight < 1) problem.accept("weight " + weight);
    }

    private static void known(String v, Set<String> all, String what, Consumer<String> problem) {
        if (!all.contains(v)) problem.accept("unknown " + what + " " + v);
    }
}
