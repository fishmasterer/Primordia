package dev.primordia.core.civ.sheet;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.CityDefence;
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

    /** A town's Defenders and what makes them. They are counted from what stands, so nothing is said of tomorrow. */
    public static SheetRow defenders(CityDefence d) {
        CityDefence.Weights w = CivTuning.now().bars().defenders();
        int iron = Math.min(d.iron(), w.ironMost()), snow = Math.min(d.snow(), w.snowMost());
        List<Cause> out = new ArrayList<>();
        if (d.soldiers() > 0) out.add(Cause.of("defenders.soldiers", d.soldiers(), d.soldiers()));
        if (d.citizens() > 0) out.add(Cause.of("defenders.citizens", d.citizens() * w.citizen(), d.citizens()));
        if (d.towers() > 0) out.add(Cause.of("defenders.towers", d.towers() * w.tower(), d.towers()));
        if (d.engines() > 0) out.add(Cause.of("defenders.engines", d.engines() * w.engine(), d.engines()));
        if (iron + snow > 0) out.add(Cause.of("defenders.golems", iron * w.iron() + snow * w.snow(), iron + snow));
        double machines = dev.primordia.core.civ.war.MachineRules.atHome(d.machines());
        if (machines > 0) out.add(Cause.of("defenders.machines", machines, d.machines()));
        double wall = d.sum() - out.stream().mapToDouble(Cause::n).sum();
        if (d.wall() != RivalCityLayout.Wall.NONE) out.add(Cause.of("defenders.wall", wall));
        return new SheetRow(Kind.DEFENDERS, d.sum(), 0, SheetRow.NOWHERE, out);
    }

    /**
     * Citizens who arm when the bell rings.
     *
     * @param free    citizens who aren't guards: never more than those
     * @param drilled what the builders' drill adds
     */
    public static int militia(int citizens, int free, double loyalty, int drilled) {
        return Math.min(Math.max(0, free), SquadRules.militia(citizens, (int) Math.round(loyalty)) + Math.max(0, drilled));
    }
}
