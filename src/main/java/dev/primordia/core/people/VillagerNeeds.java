package dev.primordia.core.people;

import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Build;
import dev.primordia.core.civ.rival.CityNeeds.Folk;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.civ.rival.CityNeeds.Suit;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.sense.Sense;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What Minecraft's villagers ask of a player ({@code docs/villagers.md}): what a body with nothing but hands can't do. What they can't reach and that
 * they lose each other is {@link CityNeeds}' answer for a body like theirs, as for a city's people; that they sleep and are slow is their own. Pure
 * rules; {@code neoforge/vanilla/VillagerAsks} acts on them.
 */
public final class VillagerNeeds {
    private VillagerNeeds() {}

    /** Villagers as {@link CityNeeds} sees a people: they have eyes, and nothing that helps them in the deep, in the dark or on a trail. */
    public static final Folk FOLK = new Folk(Dwelling.LAND, Villagers.PEOPLE.way(), Villagers.BODY.diet(), Villagers.BODY.abilities(), Set.of(Sense.EYES));

    /** What they can ask for, by what they lack: a night's watch, a thing from where they can't go, a parcel's way, and one of theirs who is lost. */
    public enum Kind {
        WATCH(15, 4), FETCH(10, 3), PARCEL(10, 3), FIND(15, 5);

        /** What it is worth: minor positive gossip with each villager of the place, and emeralds. */
        public final int gossip, emeralds;

        Kind(int gossip, int emeralds) {
            this.gossip = gossip;
            this.emeralds = emeralds;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        /** The journal tally that remembers a player has done one of these for villagers, whoever they were. */
        public String tally() { return "villager_ask:" + id(); }
    }

    /** What is asked. {@code target} is the ground and the item of a {@link Kind#FETCH}, as a city's ask has it, and empty for the others. */
    public record Ask(Kind kind, String target) {}

    // ---- who asks for what ------------------------------------------------------------------------------------------

    /** How many played days a place keeps to one ask, and how often it has one at all. */
    public static final int DAYS = 2;
    public static final double CHANCE = 0.75;

    public static long window(long playedDay) { return Math.floorDiv(playedDay, DAYS); }

    /** Nobody is asked in particular: each player hears the same. */
    private static final UUID ANYONE = new UUID(0, 0);

    /**
     * What a place would ask for in this window, best first: the first that its land has a place for is the one. Empty if it asks for nothing. Goes by
     * the place and the window alone, and leaving one out doesn't change the order of the rest.
     */
    public static List<Ask> draw(UUID place, long window) {
        long roll = CityMissions.roll(place, ANYONE, window);
        List<Ask> out = new ArrayList<>();
        if (Math.floorMod(roll, 1000L) >= CHANCE * 1000) return out;
        List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
        kinds.sort(Comparator.comparingLong(k -> CityMissions.roll(place, new UUID(k.ordinal() + 1, 0), window)));
        for (Kind k : kinds) {
            if (k != Kind.FETCH) {
                out.add(new Ask(k, ""));
                continue;
            }
            List<Reach> grounds = new ArrayList<>(CityNeeds.reaches(FOLK));
            if ((roll >>> 20 & 1) == 1) java.util.Collections.reverse(grounds);
            for (Reach r : grounds) out.add(new Ask(k, r.id() + "|" + r.things.get((int) Math.floorMod(roll >>> 24, (long) r.things.size()))));
        }
        return out;
    }

    /** Where their thing or who they lost is, drawn anew for each place, window and kind. */
    public static long seed(UUID place, long window, Kind k) { return CityMissions.roll(place, ANYONE, window) * 31 + k.ordinal(); }

    /** Whether a place asks a player for anything: never the Wary or the Hostile, and no fewer than {@link Villagers#A_FEW} of them. */
    public static boolean asks(double standing, int villagers) { return standing >= 0 && villagers >= Villagers.A_FEW; }

    // ---- who it suits -----------------------------------------------------------------------------------------------

    /** What of a body makes an ask quicker or easier. Nobody needs any of it. */
    public static List<Suit> suits(Ask a) {
        return switch (a.kind()) {
            case WATCH -> List.of(Suit.NIGHT_EYES, Suit.EARS, Suit.HEAT);
            case FETCH -> CityNeeds.reach(a.target()) == Reach.DARK ? List.of(Suit.NIGHT_EYES, Suit.ECHO, Suit.GLOW, Suit.DIG) : CityNeeds.suits(CityNeeds.reach(a.target()));
            case PARCEL -> List.of(Suit.SPRINT, Suit.WINGS);
            case FIND -> List.of(Suit.NOSE, Suit.EARS, Suit.HEAT);
        };
    }

    public static boolean suits(Ask a, Build b) { return suits(a).stream().anyMatch(s -> s.of(b)); }

    // ---- time -------------------------------------------------------------------------------------------------------

    private static final long DAY = 24_000;
    /** How long there is for all but a parcel, by the world's own clock while the player is there. It holds a whole night, whenever it is taken on. */
    public static final long TIME = 2 * DAY;

    /** How far off the next villagers may be for a parcel, in blocks. */
    public static final int NEXT = (int) (2 * Villagers.PLACE), REACH = 1_200;
    /** Blocks a second that leave anybody time enough on foot: a human walks 4.3. */
    public static final double SLOW = 2.5;

    /** How long there is for a parcel: to dusk, or to the next one if this leaves too little for a slow body. */
    public static long parcelTime(long dayTime, double distance) {
        long to = Math.floorMod(Villagers.DUSK - dayTime, DAY);
        return to >= distance / SLOW * 20 ? to : to + DAY;
    }

    // ---- keeping watch ----------------------------------------------------------------------------------------------

    /** How near a monster has to be to the watcher and to a villager for a body made for the night to make it out, and every how many seconds. */
    public static final int MAKES_OUT = 48, COMES = 24, WARNS = 5;

    // ---- how it ends ------------------------------------------------------------------------------------------------

    /** What failing costs with each villager of the place (minor negative gossip). */
    public static final int LATE = 10;

    /** What failing costs with a villager who stands so with the player: never so much that a golem strikes for it. */
    public static int costs(int standing) { return Math.max(0, Math.min(LATE, standing - Villagers.HOSTILE - 1)); }

    /** What one who was only guarded until their own came is worth, of a number: two thirds. */
    public static int guarded(int of) { return Math.round(of * 2 / 3f); }

    /** Whether doing this kind teaches a player a step to what hands are for: the first time only, for any villagers. */
    public static boolean teaches(int doneBefore) { return doneBefore == 0; }
}
