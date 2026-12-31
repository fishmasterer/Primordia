package dev.primordia.core.companion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How moving on foot feels, from {@code data/primordia/movement_tuning.json}. Speeds are blocks a tick and times ticks.
 *
 * @param heaviest     the share of its speed the heaviest body keeps from tick to tick; Minecraft's player keeps 0.546
 * @param gallop       how much faster than a sprint a full gallop is
 * @param gallopBuilds how long a straight sprint takes to become one, and {@code gallopLasts} how long it lasts
 * @param slidePush    how much faster than it ran a slide begins, and {@code slideMost} the fastest it may
 * @param slideKeep    the share of its speed a slide keeps from tick to tick, and {@code slideBelly} for a body without legs
 * @param slideTurn    the most a slide turns in a tick, degrees
 * @param slideRest    how long before it can slide again
 * @param pounce       the speed of a pounce out of a crouch, and {@code pounceLift} how fast it goes up
 * @param pounceAdds   what a pounce out of a slide adds to the slide's speed if that is faster, and {@code pounceMost} the fastest of all
 * @param pounceReady  how long it crouches before it can pounce, and {@code pounceRest} how long before the next
 */
public record MoveTuning(double heaviest, double gallop, double gallopBuilds, double gallopLasts, double slidePush, double slideMost, double slideKeep, double slideBelly,
                         double slideTurn, double slideRest, double pounce, double pounceLift, double pounceAdds, double pounceMost, double pounceReady, double pounceRest) {
    public static final MoveTuning USUAL = new MoveTuning(0.82, 0.12, 40, 160, 1.25, 0.42, 0.93, 0.965, 5, 12, 0.7, 0.44, 0.4, 0.85, 6, 30);
    private static volatile MoveTuning now = USUAL;

    /** Reads the numbers by name. A name nobody knows goes into {@code problems}; what is left out keeps its usual value. */
    public static MoveTuning read(Map<String, Double> numbers, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(numbers);
        MoveTuning u = USUAL;
        MoveTuning t = new MoveTuning(of(left, "heaviest", u.heaviest, 0.9), of(left, "gallop", u.gallop, 1), of(left, "gallop_builds", u.gallopBuilds, 1e4), of(left, "gallop_lasts", u.gallopLasts, 1e6),
                of(left, "slide_push", u.slidePush, 3), of(left, "slide_most", u.slideMost, 1.5), of(left, "slide_keep", u.slideKeep, 0.99), of(left, "slide_belly", u.slideBelly, 0.99),
                of(left, "slide_turn", u.slideTurn, 45), of(left, "slide_rest", u.slideRest, 1e4), of(left, "pounce", u.pounce, 1.5), of(left, "pounce_lift", u.pounceLift, 1),
                of(left, "pounce_adds", u.pounceAdds, 1), of(left, "pounce_most", u.pounceMost, 1.5), of(left, "pounce_ready", u.pounceReady, 1e4), of(left, "pounce_rest", u.pounceRest, 1e4));
        for (String id : left.keySet()) problems.add("unknown number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(0, Math.min(most, n));
    }

    public static MoveTuning now() { return now; }

    public static void use(MoveTuning t) { now = t; }
}
