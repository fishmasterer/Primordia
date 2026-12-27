package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a rival city's chief does for a town beyond words (playtest 24 Dec: "the chiefs of other towns are practically
 * useless other than greeting"). A chief that likes the town grants a favour in its city's own way, and any chief that
 * isn't hostile tells the town what it hears of the other cities. A city the town holds grants its favour at full
 * strength and for nothing. Pure rules; the world side is {@code neoforge/civ/rival/ChiefFavours}.
 *
 * <p>What is kept is the town's online day of the last favour, plus one, in its {@link CityStanding} as progress under
 * {@link CityDealings#ROUTE} and {@link #DAY}, and the soldiers a Martial chief lent under {@link #SOLDIERS}.
 */
public final class ChiefFavours {
    private ChiefFavours() {}

    /** Progress kept for a town and a city: the day of the last favour; soldiers lent against the next raid, and the day they go home. */
    public static final String DAY = "favourDay", SOLDIERS = "soldiers", SOLDIERS_UNTIL = "soldiersUntil";
    /** Online days between two favours from the same city. */
    public static final int REST_DAYS = 3;
    /** What asking costs in relation: a favour spends goodwill. A held city's chief asks nothing. */
    public static final int COST = 5;
    /** How long lent soldiers wait for a raid before they go home, in online days. */
    public static final int SOLDIER_DAYS = 5;
    /** A Devout blessing, in seconds: a warm chief's and a close one's. */
    public static final int BLESSING = 600, BLESSING_CLOSE = 1200;

    /** The favour each trait grants, in its own way. */
    public enum Kind {
        /** Soldiers who meet the next raid on the town on the road. */
        SOLDIERS("Lend soldiers", "Its soldiers meet the next raid on your town on the road: %d fewer raiders. They wait %d days."),
        /** Money into the town's fund. */
        PURSE("Ask for a loan of coin", "It pays %s into your town's fund, and never asks for it back."),
        /** A blessing on every member who is on. */
        BLESSING("Ask for a blessing", "Everyone in your town who is on is blessed for %d minutes: they heal, and traders give them better prices."),
        /** Materials into the town's stockpile. */
        MASONS("Ask for stone and timber", "It sends %d materials to your town's stockpile."),
        /** The places of cities the town hasn't found. */
        SECRET("Ask what it knows", "It tells you where %d city you haven't found is, and puts it on your Atlas.");

        public final String label, effect;

        Kind(String label, String effect) {
            this.label = label;
            this.effect = effect;
        }
    }

    public static Kind kind(RivalTrait trait) {
        return switch (trait) {
            case MARTIAL -> Kind.SOLDIERS;
            case MERCHANT -> Kind.PURSE;
            case DEVOUT -> Kind.BLESSING;
            case BUILDER -> Kind.MASONS;
            case HERMIT -> Kind.SECRET;
        };
    }

    /** Why a chief grants no favour now, if anything. */
    public enum Refusal { NOT_WARM, RESTING, NOTHING_TO_TELL }

    /**
     * Whether a chief grants a favour. {@code held}: the town holds the city. {@code last}: the kept day of the last favour
     * (0 for never). {@code onlineDay}: the town's online day now.
     */
    public static Optional<Refusal> refusal(ChiefTalk.Mood mood, boolean held, int last, long onlineDay) {
        if (!held && mood != ChiefTalk.Mood.WARM && mood != ChiefTalk.Mood.CLOSE) return Optional.of(Refusal.NOT_WARM);
        if (rest(last, onlineDay) > 0) return Optional.of(Refusal.RESTING);
        return Optional.empty();
    }

    /** Online days until the next favour, 0 if one may be asked now. */
    public static long rest(int last, long onlineDay) {
        if (last <= 0) return 0;
        return Math.max(0, (last - 1) + REST_DAYS - onlineDay);
    }

    /** Whether the favour is the large one: a close chief's, or a held city's. */
    public static boolean large(ChiefTalk.Mood mood, boolean held) {
        return held || mood == ChiefTalk.Mood.CLOSE;
    }

    /** Raiders a Martial chief's soldiers stop. */
    public static int soldiers(boolean large) {
        return large ? 4 : 2;
    }

    /** What a Merchant chief pays: half a city's tribute, all of it when large. */
    public static int purse(int level, boolean large) {
        int t = CityDealings.tribute(level);
        return large ? t : Math.max(1, t / 2);
    }

    /** What a Builder chief sends: a Market's worth of materials when large, half when not. */
    public static int masons(boolean large) {
        return large ? 48 : 24;
    }

    /** How many cities a Hermit chief tells of. */
    public static int secrets(boolean large) {
        return large ? 2 : 1;
    }

    public static int blessingSeconds(boolean large) {
        return large ? BLESSING_CLOSE : BLESSING;
    }

    /** The raiders left after lent soldiers meet a raid: never fewer than one. */
    public static int raidersLeft(int raiders, int stopped) {
        return Math.max(1, raiders - Math.max(0, stopped));
    }

    /** The favour's line on the button: what it does, with its numbers. {@code money} is a formatted sum for a Merchant's. */
    public static String effect(Kind k, boolean large, String money) {
        return switch (k) {
            case SOLDIERS -> String.format(k.effect, soldiers(large), SOLDIER_DAYS);
            case PURSE -> String.format(k.effect, money);
            case BLESSING -> String.format(k.effect, blessingSeconds(large) / 60);
            case MASONS -> String.format(k.effect, masons(large));
            case SECRET -> large ? "It tells you where 2 cities you haven't found are, and puts them on your Atlas." : String.format(k.effect, 1);
        };
    }

    // ---- what the chief says --------------------------------------------------------------------------------------

    /** The chief's words as it grants its favour, in its city's voice. {@code {t}} is the town. */
    public static String granted(RivalTrait trait, String city, String town) {
        return ChiefTalk.fill(GRANTED[trait.ordinal()], city, town, "");
    }

    /** The chief's words when it has nothing to give yet. */
    public static String resting(RivalTrait trait, String city, String town) {
        return ChiefTalk.fill(RESTING_LINES[trait.ordinal()], city, town, "");
    }

    static final String[] GRANTED = {
            "Take twenty spears. If anyone marches on {t}, they meet {c} first.",
            "Here, from the strongbox. Consider it an investment in {t}.",
            "Kneel, friend. The temple's light goes with {t}'s people.",
            "The carts are loaded. Good stone, square timber. Build something worth seeing.",
            "There are others out there you haven't met. I'll tell you where. Don't say who told you."};

    static final String[] RESTING_LINES = {
            "My soldiers came back only lately. Ask again in a few days.",
            "The strongbox needs time to fill again, friend.",
            "The priests are still at their prayers for you. In a few days, perhaps.",
            "The yards are empty. Give my masons a few days.",
            "I've said enough for now."};

    // ---- news -------------------------------------------------------------------------------------------------------

    /** Something a chief has heard of another city, or of the town. */
    public record Rumour(Topic topic, String city, String other) {
        public Rumour(Topic topic, String city) {
            this(topic, city, "");
        }
    }

    public enum Topic {
        /** This chief's own city has the town as its target. */
        US_AGAINST_YOU,
        /** Another city has the town as its target. */
        AGAINST_YOU,
        /** A raid on the town is announced. */
        RAID_COMING,
        /** Another city has some other city as its target. */
        AT_ODDS,
        /** The weakest city in reach of the town that nobody holds. */
        WEAKEST,
        /** Nothing to report. */
        QUIET
    }

    /** The same, and after it a line of price news if the chief has one ({@link CityPrices#news}). */
    public static List<String> news(RivalTrait trait, String town, List<Rumour> heard, int max, Optional<String> prices) {
        List<String> out = heard.isEmpty() && prices.isPresent() ? new ArrayList<>() : news(trait, town, heard, max);
        prices.ifPresent(out::add);
        return out;
    }

    /** What the chief tells the town, most urgent first and at most {@code max}; a quiet line if it heard nothing. */
    public static List<String> news(RivalTrait trait, String town, List<Rumour> heard, int max) {
        List<String> out = new ArrayList<>();
        List<Rumour> sorted = new ArrayList<>(heard);
        sorted.sort(java.util.Comparator.comparingInt(r -> r.topic().ordinal()));
        for (Rumour r : sorted) {
            if (out.size() >= max) break;
            out.add(line(r, town));
        }
        if (out.isEmpty()) out.add(QUIET_LINES[trait.ordinal()]);
        return out;
    }

    static String line(Rumour r, String town) {
        return switch (r.topic()) {
            case US_AGAINST_YOU -> "I'll be plain: " + r.city() + " has had enough of " + town + ". Mend it, or ready your walls.";
            case AGAINST_YOU -> r.city() + " has " + town + " in its sights. Its governor speaks of little else.";
            case RAID_COMING -> "Raiders from " + r.city() + " are on their way to " + town + ".";
            case AT_ODDS -> r.city() + " has its eye on " + r.other() + ". There may be a fight worth watching.";
            case WEAKEST -> r.city() + " is the weakest city near you. Its walls won't hold long.";
            case QUIET -> "";
        };
    }

    /** The chief's opening words when it shares news, in its city's voice. */
    public static String newsOpening(RivalTrait trait) {
        return NEWS_OPENING[trait.ordinal()];
    }

    static final String[] NEWS_OPENING = {
            "My scouts see a long way. Listen.",
            "Traders hear everything. Here's what's on the road.",
            "Pilgrims bring more than prayers. This is what they say.",
            "Masons talk while they work. Here's what they say.",
            "We hear things, even if we don't go out. Fine."};

    static final String[] QUIET_LINES = {
            "All quiet. Too quiet for my liking.",
            "Nothing worth paying for. The roads are calm.",
            "The pilgrims bring only peace this season.",
            "Nothing new. Everyone is busy building, as they should be.",
            "Nothing. Good."};
}
