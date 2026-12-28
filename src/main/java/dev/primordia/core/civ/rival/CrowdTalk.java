package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.mood.TownMood;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What the people of a rival city say when somebody uses them: always something true about their city, each the same thing all
 * day and the next person something else. Ask {@link #PEOPLE} of them in a day and the town knows the city's sheet for a
 * while ({@link CitySheet#known}). In a city that is hungry or unhappy, somebody may ask to come home with you, and bring others.
 */
public final class CrowdTalk {
    private CrowdTalk() {}

    /** People to ask in a day to know the city, and online days its numbers are then remembered. */
    public static final int PEOPLE = 3, KNOWN_DAYS = 10;
    /** What a city thinks less of a town that takes some of its people home, and online days until another asks. */
    public static final int LEFT = 5, ASKS_EVERY = 3;
    /** Where a town's standing keeps this ({@link CityStanding#progress}). */
    public static final String ROUTE = "crowd", UNTIL = "until", NEXT = "next";

    /** One thing said: its lang line under {@code primordia.msg.civ.crowd.}, and a number or an item's id in it, or "". */
    public record Line(String key, String arg) {}

    /** Everything a citizen could say about the city now, to somebody of a town it stands so with. */
    public static List<Line> lines(RivalCity c, CitySheet sheet, CitySafety.Parts safety, CityTroubles.City troubles, long day, int relation) {
        List<Line> out = new ArrayList<>();
        out.add(new Line("food." + sheet.food().replace(' ', '_'), ""));
        if (sheet.order() >= 0) out.add(new Line("order." + TownMood.band(sheet.order()).name().toLowerCase(Locale.ROOT), ""));
        out.add(new Line("guards." + sheet.strength(), String.valueOf(sheet.garrison())));
        if (sheet.hurt() > 0) out.add(new Line("hurt", String.valueOf(sheet.hurt())));
        if (safety.siege() == 0 && troubles.of(CityTroubles.Kind.ROBBERS).isEmpty()) roads(safety).ifPresent(k -> out.add(new Line("roads." + k, "")));
        for (CityTroubles.Trouble t : troubles.open()) out.add(new Line("trouble." + t.kind().id(), ""));
        troubles.thanks(day).ifPresent(s -> out.add(new Line("helped." + s.kind().id(), s.by())));
        out.add(new Line("trait." + c.trait().name().toLowerCase(Locale.ROOT), ""));
        for (String want : c.wants()) out.add(new Line("wants", want));
        if (!c.speciality().isEmpty()) out.add(new Line("sells", c.speciality()));
        out.add(new Line("you." + (relation <= RivalCityRules.HOSTILE ? "hostile" : relation >= CitySheet.TOLD ? "friendly" : "wary"), ""));
        return out;
    }

    /** What they say of their roads, if there is anything to say. */
    private static Optional<String> roads(CitySafety.Parts safety) {
        double now = safety.robbed() + safety.beaten();
        if (now <= -CitySafety.ROBBED / 2) return Optional.of(now <= -CitySafety.ROBBED_MOST / 2 ? "afraid" : "robbed");
        return safety.beaten() >= CitySafety.BEATEN / 2 ? Optional.of("cleared") : Optional.empty();
    }

    /** What citizen number {@code who} says today: neighbours in number never say the same. */
    public static Line pick(List<Line> lines, int who, long day) {
        return lines.get((int) Math.floorMod(who + day * 3, (long) lines.size()));
    }

    /** Whether life there is bad enough that people would leave. */
    public static boolean needy(CitySheet sheet) {
        return sheet.food().equals("starving") || sheet.food().equals("hungry")
                || sheet.order() >= 0 && !TownMood.band(sheet.order()).atLeast(TownMood.Band.RESTLESS);
    }
}
