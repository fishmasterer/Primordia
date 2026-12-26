package dev.primordia.core.civ.influence;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.social.Display;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The Influence route's numbers and pure rules (civilization-win-routes.md section 3): Renown, landmark pull, visitors,
 * the Feast and Song festivals, the Grand Festival and what a Kindred city sends home. All are starting values for the
 * economy sim, reasoned from the design, not playtested.
 */
public final class InfluenceRules {
    private InfluenceRules() {}

    // ---- Renown (3.1) -----------------------------------------------------------------------------------------

    /** Renown per landmark, district, finished building and town level. */
    public static final int RENOWN_LANDMARK = 10, RENOWN_DISTRICT = 4, RENOWN_BUILDING = 1, RENOWN_LEVEL = 3, RENOWN_CHEER = 2;

    /** What a city's Renown adds up, so the Town Hall ledger can show each part beside its number. */
    public record Renown(int landmarks, int districts, int buildings, int level, int cheer, int kindred, int mood) {
        public Renown(int landmarks, int districts, int buildings, int level, int cheer, int kindred) {
            this(landmarks, districts, buildings, level, cheer, kindred, 0);
        }

        /** With what the town's mood adds: a joyful town is spoken of, a riot too. */
        public Renown withMood(int m) {
            return new Renown(landmarks, districts, buildings, level, cheer, kindred, m);
        }

        public int total() {
            return Math.max(0, landmarks * RENOWN_LANDMARK + districts * RENOWN_DISTRICT + buildings * RENOWN_BUILDING
                    + level * RENOWN_LEVEL + cheer * RENOWN_CHEER + kindred + mood);
        }

        /** One line per part, for the ledger. */
        public List<String> lines() {
            List<String> out = new ArrayList<>();
            out.add("Your town's pull " + total());
            if (landmarks > 0) out.add("  +" + landmarks * RENOWN_LANDMARK + " " + landmarks + (landmarks == 1 ? " landmark" : " landmarks"));
            if (districts > 0) out.add("  +" + districts * RENOWN_DISTRICT + " " + districts + (districts == 1 ? " district" : " districts"));
            if (buildings > 0) out.add("  +" + buildings * RENOWN_BUILDING + " " + buildings + " finished buildings");
            if (level > 0) out.add("  +" + level * RENOWN_LEVEL + " town level " + level);
            if (cheer != 0) out.add("  " + (cheer > 0 ? "+" : "") + cheer * RENOWN_CHEER + " building links " + cheer);
            if (kindred > 0) out.add("  +" + kindred + " your Kindred cities");
            if (mood != 0) out.add("  " + (mood > 0 ? "+" : "") + mood + (mood > 0 ? " a joyful town" : " a riot"));
            return out;
        }
    }

    /**
     * A player town's Renown from its finished buildings: each Temple is a landmark, each district its buildings name
     * counts once, civic objects not at all, and the town's cheer (good district links) counts double. {@code kindred} is the summed Renown of
     * the Kindred cities it holds (3.7).
     */
    public static Renown town(Collection<TownBuilding> finished, int level, int cheer, int kindred) {
        Set<TownBuilding.District> d = EnumSet.noneOf(TownBuilding.District.class);
        int landmarks = 0, buildings = 0;
        for (TownBuilding b : finished) {
            if (b.civic()) continue;
            buildings++;
            d.add(b.district);
            if (b == TownBuilding.TEMPLE) landmarks++;
        }
        return new Renown(landmarks, d.size(), buildings, level, cheer, kindred);
    }

    /** A rival city's Renown, by the same sum. */
    public static Renown city(RivalCity c) {
        return new Renown(c.landmarks(), c.districts(), c.buildings().size(), c.level(), 0, 0);
    }

    // ---- landmarks and pushback (3.1) -------------------------------------------------------------------------

    /** A landmark pulls +6 a day at full strength to this range, falling to nothing at {@link #FAR}. */
    public static final int LANDMARK_PULL = 6, NEAR = 256, FAR = 768;
    /** At most this many landmarks count on any one city, so stacking monuments does nothing. */
    public static final int MAX_LANDMARKS = 2;
    /** A more renowned rival near one of your held cities pulls it away this much a day; a Kindred city resists at double strength. */
    public static final int PUSHBACK = -3, KINDRED_PUSHBACK = -1;

    /** The share of full strength at a distance: 1 to {@link #NEAR}, falling evenly to 0 at {@link #FAR}. */
    public static double falloff(double distance) {
        if (distance <= NEAR) return 1;
        if (distance >= FAR) return 0;
        return (FAR - distance) / (FAR - NEAR);
    }

    /** Whether a city is in the town's range for visitors, festivals and landmarks. */
    public static boolean inRange(double distance) {
        return distance < FAR;
    }

    /** A day's landmark pull on a city {@code distance} from the Hall, halved when a more renowned rival outshines you there. */
    public static int landmarkPull(int landmarks, double distance, boolean outshone) {
        double v = LANDMARK_PULL * Math.min(MAX_LANDMARKS, landmarks) * falloff(distance);
        if (outshone) v /= 2;
        return (int) Math.round(v);
    }

    /** Halves a gain when the town is outshone near the city (3.1: your pull on its neighbours is halved). */
    public static int outshine(int gain, boolean outshone) {
        return outshone ? gain / 2 : gain;
    }

    // ---- visitors (3.2) ---------------------------------------------------------------------------------------

    public static final int MIN_VISITORS = 1, MAX_VISITORS = 3;
    /** An impressed visitor is worth this at home; a greeting it liked doubles it. */
    public static final int VISITOR_VALUE = 2;
    /** Visitors walking a town at once, whatever the number queued (Fable: the visible-citizens cap applies). */
    public static final int MAX_VISITORS_SHOWN = 6;
    /** A visitor stays this long (ticks) and then goes home. */
    public static final int VISIT_TICKS = 20 * 150;

    /** How many visitors a city sends today: 1 to 3, the same for a city on a day. */
    public static int visitors(long citySeed, long day) {
        Random r = new Random(citySeed * 31 + day * 0x9E3779B97F4A7C15L);
        return MIN_VISITORS + r.nextInt(MAX_VISITORS - MIN_VISITORS + 1);
    }

    /** What a visitor did on its walk. */
    public record Visit(boolean ate, boolean sawLandmark, boolean hurt, boolean greeted) {
        public boolean impressed() {
            return ate && sawLandmark && !hurt;
        }

        /** The loyalty it carries home (before the trait and the outshone halving). */
        public int value() {
            return impressed() ? VISITOR_VALUE * (greeted ? 2 : 1) : 0;
        }

        /** Why it went home unimpressed, or empty. */
        public String why() {
            if (hurt) return "it was hurt in your town";
            if (!ate) return "it found nowhere to eat (build a Granary or Market)";
            if (!sawLandmark) return "it saw no landmark (build a Temple)";
            return "";
        }
    }

    /** What a greeting display does to a visitor of this taste: liked doubles its value, disliked does nothing. */
    public static boolean greets(List<Display> likes, Display shown) {
        return likes.contains(shown);
    }

    // ---- festivals (3.3) --------------------------------------------------------------------------------------

    /** The kinds a first release holds (Fable: Feast and Song first; Games and Fair later). */
    public enum Kind {
        FEAST("Feast", "Food variety is worth double. No performance."),
        SONG("Song", "The crowd asks for displays and you answer them."),
        GAMES("Games", "Spar three of their champions in the ring. Nobody is hurt: the loser yields."),
        FAIR("Fair", "Stock the stalls by the stage. Buyers come one by one for goods, and pay the town.");

        public final String displayName, description;

        Kind(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }
    }

    /** The feast table: food from the town's store (the tribe's food points) and money from its fund. */
    public static final int FESTIVAL_MONEY = 500;
    public static final int BASE = 10, PER_STAR = 4, EXTRA = 2, VARIETY_FREE = 3, MAX_VARIETY = 4, MAX_GUESTS = 2;
    /** Online days between festivals. */
    public static final int COOLDOWN_DAYS = 2;
    /** A festival starts at dusk: the day time window, in ticks of a 24000-tick day. */
    public static final int DUSK_FROM = 11000, DUSK_TO = 14000;
    /** A body with a Call part adds this to a Song (3.6). */
    public static final int CALL_BONUS = 2;

    public static boolean dusk(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= DUSK_FROM && t <= DUSK_TO;
    }

    /** Different foods on the table past the third add +1 each, up to +4. */
    public static int variety(int distinctFoods) {
        return Math.max(0, Math.min(MAX_VARIETY, distinctFoods - VARIETY_FREE));
    }

    /** Music, fireworks and banners each add {@link #EXTRA}. */
    public record Extras(boolean music, boolean fireworks, boolean banners) {
        public int value() {
            return ((music ? 1 : 0) + (fireworks ? 1 : 0) + (banners ? 1 : 0)) * EXTRA;
        }
    }

    /** A Feast has no performance; its stars come from the table's variety: 4 foods one star, 6 two, 7 three. */
    public static int feastStars(int distinctFoods) {
        if (distinctFoods >= 7) return 3;
        if (distinctFoods >= 6) return 2;
        if (distinctFoods >= 4) return 1;
        return 0;
    }

    /** A Song's stars from the asks answered in time: half one star, 70% two, 85% three. */
    public static int songStars(int hits, int asks) {
        if (asks <= 0) return 0;
        double r = (double) hits / asks;
        if (r >= 0.85) return 3;
        if (r >= 0.70) return 2;
        if (r >= 0.50) return 1;
        return 0;
    }

    /** The full value for a guest of honour: base, stars, extras, variety (doubled at a Feast), and a Call for a Song. */
    public static int value(Kind kind, int stars, Extras extras, int distinctFoods, boolean hasCall) {
        int v = BASE + PER_STAR * Math.max(0, Math.min(3, stars)) + extras.value();
        v += variety(distinctFoods) * (kind == Kind.FEAST ? 2 : 1);
        if (kind == Kind.SONG && hasCall) v += CALL_BONUS;
        return v;
    }

    /** Guests of honour get the full value; other cities in range get half. */
    public static int share(int full, boolean guestOfHonour) {
        return guestOfHonour ? full : full / 2;
    }

    // ---- the Song performance (3.3 step 3) ---------------------------------------------------------------------

    /** About three minutes: an ask every {@link #ASK_TICKS}. */
    public static final int ASKS = 12, ASK_TICKS = 300, LEAD_TICKS = 100;
    /** The answer window: a base, plus more for each point of the asked display's power in your body. */
    public static final int WINDOW_BASE = 60, WINDOW_PER_POWER = 20, WINDOW_MAX = 160;
    /** The share of asks drawn from the guests' liked displays. */
    public static final double LIKED_ASK = 0.7;

    /** How long you have to answer an ask, by your body's power for that display (your display parts set how forgiving). */
    public static int window(int power) {
        return Math.min(WINDOW_MAX, WINDOW_BASE + WINDOW_PER_POWER * Math.max(0, power));
    }

    /** The crowd's asks, mostly from the guests' liked displays; with no guests, any display. Deterministic per seed. */
    public static List<Display> asks(long seed, List<Display> guestLikes, int n) {
        Random r = new Random(seed ^ 0x5F35711DL);
        List<Display> out = new ArrayList<>();
        Display[] all = Display.values();
        for (int i = 0; i < n; i++) {
            if (!guestLikes.isEmpty() && r.nextDouble() < LIKED_ASK) out.add(guestLikes.get(r.nextInt(guestLikes.size())));
            else out.add(all[r.nextInt(all.length)]);
        }
        return out;
    }

    // ---- the Games (sparring, after Mount & Blade's arena and Crusader Kings' tournaments) ---------------------

    /** Three bouts, each up to a minute, a short pause between, after a lead-in. */
    public static final int BOUTS = 3, BOUT_TICKS = 60 * 20, BOUT_PAUSE = 60;
    /** A fighter yields at this share of their health, before any real harm. */
    public static final double YIELD = 0.3;

    /** A champion's body, scaled by the bout: the first is a warm-up, the last the city's best. */
    public record Champion(String title, double health, double damage) {}

    public static Champion champion(int bout) {
        return switch (Math.max(0, Math.min(BOUTS - 1, bout))) {
            case 0 -> new Champion("sparring partner", 0.8, 0.6);
            case 1 -> new Champion("veteran", 1.1, 0.8);
            default -> new Champion("champion", 1.5, 1.0);
        };
    }

    /** Whether a blow of {@code amount} brings a fighter at {@code health} of {@code max} to the yield line. */
    public static boolean yields(double health, double amount, double max) {
        return health - amount <= max * YIELD;
    }

    /** A bout that runs out of time goes on points: the fighter with more of their health left wins, the champion on a tie. */
    public static boolean hostWinsOnPoints(double hostHealth, double hostMax, double champHealth, double champMax) {
        return hostHealth / Math.max(1e-9, hostMax) > champHealth / Math.max(1e-9, champMax);
    }

    /** The Games' stars are the bouts won. */
    public static int gamesStars(int wins) {
        return Math.max(0, Math.min(BOUTS, wins));
    }

    // Teammates in the ring (rival-multiplayer step 4): any member at the stage can enter, two of them fight two
    // champions, and the crowd scores what it saw, so a lost bout fought well still counts for something.

    /** Blows landed on the champions in a lost bout that make it a good loss. */
    public static final int STYLE_HITS = 4;

    /** A lost bout is a good loss when the crowd saw enough of a fight. */
    public static boolean goodLoss(int hitsLanded) {
        return hitsLanded >= STYLE_HITS;
    }

    /** Stars from wins (two points each) and good losses (one each), halved, up to three. */
    public static int gamesStars(int wins, int goodLosses) {
        return Math.max(0, Math.min(BOUTS, (2 * Math.max(0, wins) + Math.max(0, goodLosses)) / 2));
    }

    /** Two against two once two members stand at the stage, otherwise one against one. */
    public static int sideSize(int entrants) {
        return entrants >= 2 ? 2 : 1;
    }

    /** Which entrants (by index) fight bout {@code bout}: the entrants take turns. */
    public static List<Integer> boutFighters(int entrants, int bout) {
        List<Integer> out = new ArrayList<>();
        if (entrants <= 0) return out;
        int size = sideSize(entrants);
        for (int i = 0; i < size; i++) out.add(Math.floorMod(bout * size + i, entrants));
        return out;
    }

    /** A timed-out bout between sides goes to the side with more health left in total (shares), the champions on a tie. */
    public static boolean sideWinsOnPoints(double[] ours, double[] theirs) {
        double a = 0, b = 0;
        for (double x : ours) a += x;
        for (double x : theirs) b += x;
        return a > b;
    }

    // ---- the Fair (after Stardew Valley's fair and Moonlighter's shop: stocked stalls, buyers with wants) ----------

    /** Six buyers, one at a time, each waiting this long at the stalls. */
    public static final int FAIR_BUYERS = 6, BUYER_TICKS = 400;
    /** The share of buyers after the guests' market wants; the rest want everyday goods. */
    public static final double WANTED_BUYER = 0.6;
    /** Money a sale pays into the town's fund, and the extra for a good the city's board wants. */
    public static final int FAIR_PAY = 100, FAIR_WANT_PAY = 50;

    /** A buyer's order: an item id, how many, and whether the city's board wants it. */
    public record Lot(String item, int count, boolean wanted) {
        public int pay() {
            return FAIR_PAY + (wanted ? FAIR_WANT_PAY : 0);
        }
    }

    /**
     * The night's buyers, half a market lot each: mostly the guests' board wants, the rest everyday goods
     * ({@code everyday} item → count). Deterministic per seed.
     */
    public static List<Lot> fairLots(long seed, List<String> wants, java.util.Map<String, Integer> everyday, int n) {
        Random r = new Random(seed ^ 0x6A1F_C0DEL);
        List<String> plain = new ArrayList<>(new java.util.TreeSet<>(everyday.keySet()));
        List<Lot> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!wants.isEmpty() && (plain.isEmpty() || r.nextDouble() < WANTED_BUYER)) {
                String w = wants.get(r.nextInt(wants.size()));
                out.add(new Lot(w, dev.primordia.core.civ.rival.MarketRules.lotSize(w) / 2, true));
            } else if (!plain.isEmpty()) {
                String it = plain.get(r.nextInt(plain.size()));
                out.add(new Lot(it, everyday.get(it), false));
            }
        }
        return out;
    }

    /** A Fair's stars from the buyers served: half one star, 70% two, 85% three (as a Song). */
    public static int fairStars(int sold, int buyers) {
        return songStars(sold, buyers);
    }

    // ---- the Grand Festival (3.5) ------------------------------------------------------------------------------

    public static final int GRAND_LOYALTY = 75, GRAND_HONOURED = 2, GRAND_STARS = 2;

    /** A city that has been guest of honour twice and whose Influence bar is at 75 or more sends an envoy. */
    public static boolean envoy(int influence, int honoured) {
        return influence >= GRAND_LOYALTY && honoured >= GRAND_HONOURED;
    }

    /** It joins that night if it was the only guest of honour and the festival scored two stars or more. */
    public static boolean grandWin(boolean envoySent, int guests, int stars) {
        return envoySent && guests == 1 && stars >= GRAND_STARS;
    }

    // ---- the Kindred city (3.7) --------------------------------------------------------------------------------

    /** A Kindred city sends a citizen every 2 online days, up to 6. */
    public static final int MIGRANT_DAYS = 2, MAX_MIGRANTS = 6;

    public static boolean migrantDue(long online, long lastMigrant, int sent) {
        return sent < MAX_MIGRANTS && online - lastMigrant >= MIGRANT_DAYS;
    }

    /** The pushback a held city takes from a more renowned rival nearby. */
    public static int pushback(boolean kindred) {
        return kindred ? KINDRED_PUSHBACK : PUSHBACK;
    }

    // ---- rival towns at the Games (rival multiplayer design, step 7) ---------------------------------------------

    /** Money each leader may put in the pot, at most. */
    public static final int MAX_STAKE = 1000;
    /** Players a guest town may send. */
    public static final int GUEST_PLAYERS = 4;

    /** A stake asked for, held to 0..{@link #MAX_STAKE}. */
    public static int stake(int asked) {
        return Math.max(0, Math.min(dev.primordia.core.civ.CivTuning.money(MAX_STAKE), asked));
    }

    /** The stake both towns actually put in: the asked stake if both can pay it, else nothing. */
    public static int stakePaid(int stake, long hostMoney, long guestMoney) {
        return hostMoney >= stake && guestMoney >= stake ? stake : 0;
    }

    /**
     * Between players nobody is hurt: each blow wears a fighter down by its damage over their health, and at
     * {@code 1 - YIELD} worn they yield, as a champion does at the yield line.
     */
    public static double wear(double worn, double amount, double maxHealth) {
        return worn + amount / Math.max(1e-9, maxHealth);
    }

    public static boolean wornOut(double worn) {
        return worn >= 1 - YIELD - 1e-9;
    }

    /**
     * The three events of rival Games (design: "a spar, a race around the square's posts on foot or by vehicle, and a
     * display round using the Song's Call, Dance, Flare and Glow"), one per bout in that order.
     */
    public enum Event {
        SPAR("spar"), RACE("race"), DISPLAY("display round");

        public final String displayName;

        Event(String displayName) {
            this.displayName = displayName;
        }
    }

    public static Event event(int bout) {
        return Event.values()[Math.max(0, Math.min(Event.values().length - 1, bout))];
    }

    /** The race: posts north, east, south and west of the stage, this far out, touched in order and back to the first. */
    public static final int RACE_RADIUS = 8, RACE_POSTS = 4;
    /** How near a racer must come to a post to touch it. */
    public static final double RACE_TOUCH = 2.5;

    /** Touches that finish the race: every post once and the first again. */
    public static int raceFinish() {
        return RACE_POSTS + 1;
    }

    /** The post a racer with {@code touched} touches makes for, as an offset from the stage: north first, then clockwise. */
    public static int[] racePost(int touched) {
        return switch (Math.floorMod(touched, RACE_POSTS)) {
            case 0 -> new int[] {0, -RACE_RADIUS};
            case 1 -> new int[] {RACE_RADIUS, 0};
            case 2 -> new int[] {0, RACE_RADIUS};
            default -> new int[] {-RACE_RADIUS, 0};
        };
    }

    /** Whether a racer at offset ({@code dx}, {@code dz}) from the stage touches the post it makes for. */
    public static boolean touches(int touched, double dx, double dz) {
        int[] p = racePost(touched);
        double x = dx - p[0], z = dz - p[1];
        return x * x + z * z <= RACE_TOUCH * RACE_TOUCH;
    }

    /**
     * A race or display round that runs out of time goes to the side whose best did best, then the side with more
     * in all; on a full tie the home crowd gives it to the host.
     */
    public static boolean hostWinsEvent(int[] ours, int[] theirs) {
        int a = 0, b = 0, sa = 0, sb = 0;
        for (int x : ours) { a = Math.max(a, x); sa += x; }
        for (int x : theirs) { b = Math.max(b, x); sb += x; }
        if (a != b) return a > b;
        return sa >= sb;
    }

    /** The display round: six asks, one every 5 seconds; each fighter answers each ask once. */
    public static final int DISPLAY_ASKS = 6, DISPLAY_ASK_TICKS = 100;

    /** The display round's asks: any of the four displays, deterministic per seed. */
    public static List<Display> displayAsks(long seed) {
        return asks(seed, List.of(), DISPLAY_ASKS);
    }

    /** The ask under way {@code t} ticks into a display round, or -1 once they are done. */
    public static int displayAsk(int t) {
        int i = Math.max(0, t) / DISPLAY_ASK_TICKS;
        return i < DISPLAY_ASKS ? i : -1;
    }

    /** Whether an answer {@code t} ticks into the round is still in the ask's window, by the answerer's power for it. */
    public static boolean inWindow(int t, int power) {
        return displayAsk(t) >= 0 && Math.floorMod(t, DISPLAY_ASK_TICKS) < Math.min(DISPLAY_ASK_TICKS, window(power));
    }

    /** Best of the bouts: +1 the host town wins, -1 the guests, 0 a draw (the stake goes back). */
    public static int rivalWinner(int hostWins, int guestWins) {
        return Integer.compare(hostWins, guestWins);
    }
}
