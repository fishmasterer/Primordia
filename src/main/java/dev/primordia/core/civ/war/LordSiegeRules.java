package dev.primordia.core.civ.war;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * How a rival city's lord besieges an enemy city where nobody plays it (docs/sieges.md, "Lords who besiege"), as in Bannerlord: whether they
 * dare, how they get ready, when they storm and when they give up, how such an assault goes, what they do with the city, and what they
 * leave in a weak garrison. Pure. A siege there takes about eight days and here about two, so what grows with time grows {@link #SHORT}
 * times as fast.
 */
public final class LordSiegeRules {
    private LordSiegeRules() {}

    static final int SHORT = 4;

    // ---- whether to besiege ----------------------------------------------------------------------------------------

    /** How many times what stands against them a lord must be worth to begin a siege, and to stay at one. */
    public static final double BEGINS = 2, STAYS = 1.5;
    /** What a city as good as any other is worth to besiege: a little less than defending one's own, 3.5, and more than keeping a road, 3 at the most ({@link dev.primordia.core.civ.roam.RoamRules}). */
    static final double WORTH = 3;
    /** Going to help a city that is besieged counts this many times what standing at one that is threatened does. */
    public static final double RELIEF = 6.5 / 3.5;
    /** The city they are on their way to counts this much more, and the one they besiege this much. */
    static final double HEADED = 1.3, THERE = 4;

    /**
     * What a besieger has against them.
     *
     * @param inside what the garrison is worth, {@code wall} 0 for none, 1 for a palisade and 2 for stone
     * @param fed    how much of its food the city still has, 0 to 1: a hungry one gets less from its walls
     * @param field  what enemies near the city are worth
     */
    public static double against(double inside, int wall, double fed, double field) {
        return inside * (1 + 0.33 * wall * Math.max(0, Math.min(1, fed))) + field;
    }

    /**
     * What besieging a city is worth to a lord, among everything else they could do; 0 if they don't dare.
     *
     * @param own    their strength, with friends beside them, and {@code against} what stands against them
     * @param near   what the way there takes off, 1 at its gate
     * @param full   how many of the troops they set out with they still have, 0 to 1
     * @param fed    how much of the food they can carry they have, 0 to 1
     */
    public static double worth(double own, double against, int level, double near, boolean headed, boolean there, double full, double fed) {
        double odds = own / Math.max(0.5, against);
        if (odds < (there ? STAYS : BEGINS)) return 0;
        return WORTH * Math.min(2, odds) * Math.cbrt(Math.max(1, level) / 3.0) * (there ? 1 : near) * (there ? THERE : headed ? HEADED : 1)
                * Math.max(0, Math.min(1, full)) * Math.max(0.1, Math.min(1, fed));
    }

    /** Ticks before a side that gave up a siege of a city begins another there: a day. */
    public static final long AGAIN = 24_000;

    /** The most cities one side may hold for its lords to take another: half of all there are, so that no side ever has them all. */
    public static int most(int cities) {
        return Math.max(2, cities / 2);
    }

    // ---- getting ready ---------------------------------------------------------------------------------------------

    /** What a lord's camp builds, one after another, and with nobody who rams a catapult more. */
    public static final List<CampWork> OVER = List.of(CampWork.TOWER, CampWork.CATAPULT), THROUGH = List.of(CampWork.CATAPULT, CampWork.CATAPULT);

    public static List<CampWork> plan(double roll, boolean rams) {
        List<CampWork> plan = new java.util.ArrayList<>(roll < 0.5 ? OVER : THROUGH);
        if (!rams) plan.add(CampWork.CATAPULT);
        return List.copyOf(plan);
    }

    /** Ticks of work a lord's camp takes to stand, and an engine: longer than yours, for nobody waits for it. */
    public static int camp() {
        return SHORT * AssaultRules.wait(0, 0);
    }

    public static int takes(CampWork work) {
        return SHORT * work.ticks();
    }

    // ---- when to storm ---------------------------------------------------------------------------------------------

    /** What a party of climbers takes off a wall's help. */
    static final double CLIMBS = 0.12;

    /**
     * By how much a city's walls help whoever defends them, against what the besiegers bring. Broken walls count for little.
     *
     * @param bodies who of them climb and ram: a squad that rams counts as a ram did
     */
    public static double advantage(int wall, boolean broken, SiegeBodies bodies, int towers, int shooters) {
        double walls = Math.max(0, wall - 1) * (broken ? 0.25 : 1);
        return (5 + walls) / (1 + (bodies.squads() + bodies.parties() + towers > 0 ? 0.25 : 0) + 0.16 * bodies.squads() + CLIMBS * bodies.parties() + (towers == 0 ? 0 : towers == 1 ? 0.16 : 0.24) + 0.08 * shooters);
    }

    /** The besiegers' strength over the defenders', walls and all. They grow bolder the longer the siege, and less bold with nobody who rams, or with no way over. */
    public static double odds(double own, double inside, double advantage, double days, boolean through, boolean over) {
        double fear = Math.max(0, 0.8 - 0.02 * 24 * Math.max(0, days * SHORT - 4)) * (through ? 1 : 1.25) * (over ? 1 : 1.25);
        return own / Math.max(0.01, inside * Math.pow(advantage, fear));
    }

    /**
     * The chance that they storm at this look, one every ten seconds. Never without the better odds or without an engine; hardly while the next engine
     * is nearly done; at once if nobody defends the city.
     *
     * @param engines how many are built, squads that ram and parties that climb among them, and {@code next} how far the one being built is, 0 to 1
     */
    public static double storms(double odds, int engines, double next, boolean defended) {
        if (!defended) return 1;
        if (odds <= 1 || engines <= 0) return 0;
        double p = Math.max(0, Math.min(1, next + 0.25 * (5 - engines)));
        return Math.min(1, 0.1 * odds * Math.min(3, engines) / 3 * (1 - 0.85 * p * p));
    }

    // ---- an assault that nobody sees -------------------------------------------------------------------------------

    /** How one ended: whether the city fell, and how many fell on each side. */
    public record Assault(boolean taken, int attackers, int defenders) {}

    /** What is left of the besiegers' strength over the defenders', against what it was, at which they give up. */
    static final double GIVES_UP = 0.4;
    static final int ROUNDS = 100;

    /**
     * Fights one out. Only a few can fight at the walls at once, so numbers count for less than on a field, and the walls give the defenders
     * more blows. Whoever is struck falls by how strong the two are.
     *
     * @param a         how many attack, each worth {@code as}, and {@code d} how many defend, each worth {@code ds}
     * @param advantage {@link #advantage}
     */
    public static Assault assault(int a, double as, int d, double ds, double advantage, RandomGenerator luck) {
        return assault(a, as, d, ds, advantage, BLOWS, luck);
    }

    /** How many of the defenders' blows the walls make, and fewer against troops a player sends, or nobody would send any. Not playtested. */
    static final double BLOWS = 0.7, BLOWS_SENT = 0.4;

    private static Assault assault(int a, double as, int d, double ds, double advantage, double blows, RandomGenerator luck) {
        int as0 = a, ds0 = d;
        double first = ratio(a, as, d, ds);
        for (int i = 0; i < ROUNDS && a > 0 && d > 0 && !givesUp(first, a, as, d, ds); i++) {
            Round r = round(a, as, d, ds, advantage, blows, luck);
            d -= r.defenders();
            a -= r.attackers();
        }
        return new Assault(d == 0 && a > 0, as0 - a, ds0 - d);
    }

    /** How many fell on each side in one round of an assault. */
    public record Round(int attackers, int defenders) {}

    /** One round of a lord's assault, for one that is fought out while the world goes on. */
    public static Round round(int a, double as, int d, double ds, double advantage, RandomGenerator luck) {
        return round(a, as, d, ds, advantage, BLOWS, luck);
    }

    private static Round round(int a, double as, int d, double ds, double advantage, double blows, RandomGenerator luck) {
        double many = Math.pow(d, 0.3);
        int ours = 2 * (int) Math.round(1.5 + many), theirs = 2 * (int) Math.round(0.5 + Math.max(1 + blows * many * advantage, (d + 1.0) / (a + 1)));
        int fell = 0, lost = 0;
        for (int k = 0; k < ours; k++) if (luck.nextDouble() < 0.9 * falls(as, ds, luck)) fell++;
        for (int k = 0; k < theirs; k++) if (luck.nextDouble() < falls(ds, as, luck)) lost++;
        return new Round(Math.min(a, lost), Math.min(d, fell));
    }

    /** The besiegers' strength over the defenders'. */
    public static double ratio(int a, double as, int d, double ds) {
        return a * as / Math.max(0.01, d * ds);
    }

    /** Whether the besiegers have lost too much of what they had over the defenders as they went in ({@code first}, {@link #ratio}). */
    public static boolean givesUp(double first, int a, double as, int d, double ds) {
        return ratio(a, as, d, ds) < first * GIVES_UP;
    }

    /** In the place of {@link #advantage}: there is no wall. */
    public static final double OPEN = 0;

    /** An assault by troops a player sends in. A place that is {@link #OPEN} is fought for as on a field that nobody sees ({@link UnseenFight}). */
    public static Assault sent(int a, double as, int d, double ds, double advantage, RandomGenerator luck) {
        if (advantage > OPEN) return assault(a, as, d, ds, advantage, BLOWS_SENT, luck);
        UnseenFight f = UnseenFight.of(a * as, d * ds, a, d, luck.nextDouble());
        return new Assault(f.won(), f.own(), f.foes());
    }

    private static final int TRIES = 40;

    /** How an assault looks beforehand: the chance that the city falls, 0 to 1, and about how many of the attackers would fall. */
    public record Forecast(double wins, int fall) {
        /** 0 for hopeless to 4 for easy, as {@link BlockadeRules#outlook} has it. */
        public int outlook() {
            return wins < 0.05 ? 0 : wins < 0.35 ? 1 : wins < 0.65 ? 2 : wins < 0.95 ? 3 : 4;
        }
    }

    /** {@link #sent} fought a few times over. The same sides always look the same. */
    public static Forecast forecast(int a, double as, int d, double ds, double advantage) {
        java.util.Random luck = new java.util.Random(7);
        int won = 0, fell = 0;
        for (int i = 0; i < TRIES; i++) {
            Assault x = sent(a, as, d, ds, advantage, luck);
            if (x.taken()) won++;
            fell += x.attackers();
        }
        return new Forecast((double) won / TRIES, Math.round((float) fell / TRIES));
    }

    /** The chance that whoever is struck by one of this strength falls. */
    private static double falls(double by, double of, RandomGenerator luck) {
        return Math.min(1, 0.4 * Math.pow(by / Math.max(0.01, of), 0.7) * (0.5 + 0.5 * luck.nextDouble()));
    }

    // ---- the city is theirs ----------------------------------------------------------------------------------------

    /**
     * What a lord does with a city they took: their own kind they spare, and otherwise most pillage.
     *
     * @param mercy how merciful they are, from -2 for cruel to 2
     * @param roll  0 to 1
     */
    public static HeldRules.Spoils spoils(boolean ownKind, int mercy, double roll) {
        if (ownKind) return HeldRules.Spoils.MERCY;
        double spare = Math.max(0, 0.2 + 0.2 * mercy), raze = Math.max(0, 0.2 - 0.2 * mercy);
        return roll < spare ? HeldRules.Spoils.MERCY : roll >= 1 - raze ? HeldRules.Spoils.DEVASTATE : HeldRules.Spoils.PILLAGE;
    }

    // ---- troops for a weak garrison --------------------------------------------------------------------------------

    /** A lord keeps so many at least, and only one with more than half of their troops leaves any. */
    static final int KEEPS = 8;

    /** What going to a city of their ruler's to leave troops there is worth: a great deal where hardly anybody is left, and hardly anything where a few are missing. */
    public static double leave(int garrison, int ideal, int troops, int full, double near) {
        if (ideal <= 0 || garrison >= ideal || troops * 2 <= full || troops <= KEEPS) return 0;
        double lacks = 1 - (double) garrison / ideal;
        return 8 * lacks * lacks * lacks * near;
    }

    /** How many a lord leaves there: both together are shared out by how many each should have, and nobody is taken out of a garrison. They keep half of what they should have, as they pay for new ones. */
    public static int leaves(int garrison, int ideal, int troops, int full) {
        if (ideal <= 0 || full <= 0) return 0;
        int fair = (int) Math.round((double) (garrison + troops) * ideal / (ideal + full));
        return Math.max(0, Math.min(Math.min(fair, ideal) - garrison, troops - Math.max(KEEPS, full / 2)));
    }
}
