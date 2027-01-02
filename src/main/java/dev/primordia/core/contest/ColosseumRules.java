package dev.primordia.core.contest;

import dev.primordia.core.people.Contest;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/** What goes on in a city's colosseum (docs/championships.md): when a championship opens, who enters and for what, the bets on it, and the practice fights. */
public final class ColosseumRules {
    private ColosseumRules() {}

    // ---- the fights ------------------------------------------------------------------------------------------------

    /** How many fights a server runs at once, each in a colosseum of its own, unless its settings say otherwise. */
    public static final int USUAL_FIGHTS = 2, MOST_FIGHTS = 8;
    /** How many players may watch one, and how many of the city's people do. */
    public static final int WATCHERS = 8, CROWD = 80;
    /** Ticks everybody may stay to look round when it is over. */
    public static final int AFTER = 160;

    // ---- championships --------------------------------------------------------------------------------------------

    /** Days one stays open for somebody to enter it. */
    public static final int OPEN_DAYS = 15;
    /** The chance on a day with only the city's own lord in it, and what each lord more adds. */
    private static final double CHANCE = .15, EACH_LORD = .1, MOST_CHANCE = .6;
    /** Lords who enter at most, and how many the grand prize takes. */
    public static final int MOST_LORDS = 6, GRAND_LORDS = 3;
    /** Heroes of the player's who may enter with them. */
    public static final int HEROES = 3;
    /** Ticks a match may take before the sides with more health left go on. */
    public static final int MATCH = 120 * 20;
    /** A practice fight lasts no longer than this, and a champion to be may rest this long between two rounds. */
    public static final int LONGEST_PRACTICE = 600 * 20, REST = 300 * 20;

    /** The chance that a city opens one on a day, with so many lords in it. None where nobody rules at home. */
    public static double chance(int lords) { return lords <= 0 ? 0 : Math.min(MOST_CHANCE, CHANCE + EACH_LORD * (lords - 1)); }

    /** How good the soldiers are, the best first; the last places are the ones that lords, and then the player's heroes, take. */
    private static final int[] SOLDIERS = {4, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 1, 1};

    /**
     * One that opens: its lords by name, then soldiers of the garrison under names of their own.
     *
     * @param lords    those in the city now, as guests from their own cities; a lord's name is in {@code names} at the same place
     * @param soldiers who the garrison's soldiers are; never empty
     * @param contest  how it is held ({@link TrialRules#holds})
     */
    public static Championship open(UUID city, long day, List<ContestRules.Guest> lords, List<String> names, List<ContestRules.Guest> soldiers, Set<Piece.Family> fits, Set<Piece> known, long seed, Contest contest) {
        SplittableRandom random = new SplittableRandom(seed);
        int n = Math.min(MOST_LORDS, lords.size());
        List<Fighter> in = new ArrayList<>();
        List<String> taken = new ArrayList<>(names);
        for (int i = 0; i < n; i++) in.add(new Fighter(names.get(i), lords.get(i).from(), lords.get(i).species(), i == 0 && n >= GRAND_LORDS ? 6 : 5));
        for (int i = 0; in.size() < Championship.FIGHTERS - 1; i++) {
            ContestRules.Guest g = soldiers.get(i % soldiers.size());
            String name = dev.primordia.core.species.GivenNames.pick(g.speciesName(), random.nextLong(), taken);
            taken.add(name);
            in.add(new Fighter(name, g.from(), g.species(), SOLDIERS[i]));
        }
        return new Championship(city, day, prize(fits, n >= GRAND_LORDS ? CarvingRules.CITY_WON_TIER : CarvingRules.TOWN_TIER, known, random), n, in, seed, contest, Optional.empty());
    }

    /** One that is a fight. */
    public static Championship open(UUID city, long day, List<ContestRules.Guest> lords, List<String> names, List<ContestRules.Guest> soldiers, Set<Piece.Family> fits, Set<Piece> known, long seed) {
        return open(city, day, lords, names, soldiers, fits, known, seed, Contest.FIGHT);
    }

    private static Prize prize(Set<Piece.Family> fits, int tier, Set<Piece> known, SplittableRandom random) {
        Design d = CarvingRules.prize(fits, tier, known, random);
        Quality q = CarvingRules.prizeQuality(d, random);
        return new Prize(d, q.compareTo(Quality.PLAIN) < 0 ? Quality.PLAIN : q);
    }

    /** Whether it is over because nobody came. */
    public static boolean over(Championship c, long day) { return day >= c.day() + OPEN_DAYS; }

    /** The Influence with the city that its champion wins. */
    public static final int INFLUENCE = 12;

    // ---- bets ----------------------------------------------------------------------------------------------------

    /** The most money a player may bet on themselves in one round, and what one press of the button changes. */
    public static final int MOST_BET = 150, BET_STEP = 25;
    private static final double[] ODDS = {4, 3, 2.2, 1.6};

    /** What a bet made before {@code round} pays for each coin, if the player wins it all. It pays less to somebody who is known to win. */
    public static double odds(int round, int won) { return Math.max(1.1, ODDS[Math.max(0, Math.min(ODDS.length - 1, round))] - .3 * Math.max(0, won)); }

    public static int pays(int bet, int round, int won) { return (int) Math.floor(bet * odds(round, won) + 1e-9); }

    // ---- practice --------------------------------------------------------------------------------------------------

    /** Opponents in a practice fight in all, and in the ring at once. */
    public static final int PRACTICE = 30, AT_ONCE = 6;
    private static final int[][] PAY = {{30, 250}, {20, 60}, {10, 25}, {6, 10}, {3, 5}};

    /** Ticks until the next comes in while there is room: slowly at first. */
    public static int next(int beaten) { return Math.max(4, 14 - beaten / 2) * 20; }

    /** What somebody is paid who beat so many. */
    public static int pay(int beaten) {
        for (int[] p : PAY) if (beaten >= p[0]) return p[1];
        return 0;
    }

    /** How good the {@code n}th opponent is, from 0. */
    public static int practice(int n) { return n < 12 ? 1 : n < 24 ? 2 : 3; }
}
