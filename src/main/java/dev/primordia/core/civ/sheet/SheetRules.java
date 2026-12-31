package dev.primordia.core.civ.sheet;

import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.tribe.TribeRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A town's five numbers for the town sheet (docs/town-sheet.md), each with what the next dawn does to it and why. They are worked out
 * with the rules that move them, so the sheet can't say one thing and the dawn do another.
 */
public final class SheetRules {
    private SheetRules() {}

    /**
     * Its people.
     *
     * @param coming  on their way already
     * @param stop    what keeps others away, empty when they come
     * @param places  empty places newcomers may take
     * @param hungry  whether somebody leaves at dusk because the store is empty again
     */
    public static SheetRow people(int now, int coming, Optional<Newcomers.Stop> stop, int places, TownMood.Band mood, boolean comfortable, boolean hungry) {
        List<Cause> out = new ArrayList<>();
        if (coming > 0) out.add(Cause.of("people.coming", coming));
        if (stop.isPresent()) out.add(Cause.of("people.stop." + stop.get().id(), 0));
        else {
            int room = mood.atLeast(TownMood.Band.CONTENT) ? places / Newcomers.FOR_PLACES : 0, joy = mood == TownMood.Band.JOYFUL ? Newcomers.JOYFUL : 0;
            int comfort = comfortable ? Newcomers.COMFORTABLE : 0, all = 1 + room + joy + comfort;
            out.add(Cause.of("people.fed", 1));
            if (room > 0) out.add(Cause.of("people.places", room, places));
            if (joy > 0) out.add(Cause.of("people.joyful", joy));
            if (comfort > 0) out.add(Cause.of("people.comfortable", comfort));
            int come = Newcomers.coming(places, mood, comfortable);
            if (come < all) out.add(Cause.of("people.few_places", come - all, places));
        }
        if (hungry) out.add(Cause.of("people.hungry", -1));
        return SheetRow.count(Kind.PEOPLE, now, out);
    }

    /**
     * Its food store.
     *
     * @param cap    the most it holds
     * @param in     what comes in a day, by the end of its line's key
     * @param people who eat from it, those a Granary's own cooks feed left out
     * @param troops the garrison's
     * @param captives those in its Jail, who eat with the troops
     * @param away   its troops on the road, who are not among {@code troops} and are counted first among those who eat nothing
     */
    public static SheetRow food(int now, int cap, Map<String, Integer> in, int people, int troops, int captives, int away) {
        List<Cause> out = new ArrayList<>();
        in.forEach((from, n) -> { if (n > 0) out.add(Cause.of("food." + from, n)); });
        int eat = TribeRules.upkeep(people), march = RosterRules.eatsHome(troops, 0, away), held = RosterRules.eatsHome(troops, captives, away) - march;
        if (eat > 0) out.add(Cause.of("food.people", -eat, people));
        if (march > 0) out.add(Cause.of("food.troops", -march, troops));
        else if (troops > 0) out.add(Cause.of("food.troops.free", 0, troops)); // the first few cost the town nothing
        if (held > 0) out.add(Cause.of("food.captives", -held, captives));
        double sum = out.stream().mapToDouble(Cause::n).sum(), to = Math.max(0, Math.min(Math.max(cap, now), now + sum));
        // The store can't go below nothing or above what it holds.
        if (now + sum > to) out.add(Cause.of("food.full", to - now - sum, cap));
        return new SheetRow(Kind.FOOD, now, to - now, SheetRow.NOWHERE, out);
    }

    /** Whether a store runs dry at the next dusk. */
    public static boolean dry(int now, int people) {
        return now < TribeRules.upkeep(people);
    }

    /** How its people feel: the lines of its mood that count for something, and what it is after the next dawn. */
    public static SheetRow loyalty(double now, double next, List<TownMood.Row> rows) {
        List<Cause> out = new ArrayList<>();
        out.add(Cause.of("loyalty.always", dev.primordia.core.civ.mood.MoodValue.NEUTRAL.get()));
        for (TownMood.Row r : rows) if (r.value() != 0) out.add(Cause.of("loyalty." + r.source().id(), r.value(), r.have(), r.need()));
        return new SheetRow(Kind.LOYALTY, now, next - now, TownMood.target(rows), out);
    }

    /** How safe it is. */
    public static SheetRow security(double now, int posted, int others, int citizens) {
        double to = Security.target(posted, others, citizens), each = 100.0 / Security.needed(citizens);
        List<Cause> out = new ArrayList<>();
        if (posted > 0) out.add(Cause.of("security.posted", posted * each, posted));
        if (others > 0) out.add(Cause.of("security.others", others * each * Security.NO_POST, others));
        if (out.isEmpty()) out.add(Cause.of("security.nobody", 0));
        double sum = out.stream().mapToDouble(Cause::n).sum();
        if (sum > to) out.add(Cause.of("security.enough", to - sum));
        return new SheetRow(Kind.SECURITY, now, Security.dawn(now, to) - now, to, out);
    }

    /**
     * Citizens who arm when the bell rings. Its causes are what makes the number, as nothing is added to it day by day.
     *
     * @param free    citizens who aren't guards: never more than those
     * @param drilled what the builders' drill adds
     */
    public static int militia(int citizens, int free, double loyalty, int drilled) {
        return Math.min(Math.max(0, free), SquadRules.militia(citizens, (int) Math.round(loyalty)) + Math.max(0, drilled));
    }

    /** The same as a row: {@code next} are tomorrow's citizens, and {@code then} tomorrow's loyalty. */
    public static SheetRow militia(int citizens, int next, int free, double loyalty, double then, int drilled) {
        int now = militia(citizens, free, loyalty, drilled), usual = SquadRules.militia(citizens, 50), all = SquadRules.militia(citizens, (int) Math.round(loyalty));
        List<Cause> out = new ArrayList<>();
        out.add(Cause.of("militia.people", usual, citizens));
        if (all != usual) out.add(Cause.of("militia.loyalty", all - usual, (int) Math.round(loyalty)));
        if (drilled > 0) out.add(Cause.of("militia.drill", drilled));
        if (now < all + drilled) out.add(Cause.of("militia.free", now - all - drilled, free));
        return new SheetRow(Kind.MILITIA, now, militia(next, free + next - citizens, then, drilled) - now, SheetRow.NOWHERE, out);
    }
}
