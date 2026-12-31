package dev.primordia.core;

import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Ranks;
import dev.primordia.core.voyage.SpaceTuning;
import dev.primordia.core.voyage.StarBars;

/** The comm screen's deals (brief H): prices, the alliance roll, the bar, star and peace offers, the pact cap. Dependency-free. */
public final class DealTests {
    private static int passed, failed;

    public static void main(String[] args) {
        tiers();
        gifts();
        alliance();
        bar();
        ways();
        stars();
        twoTowns();
        peace();
        pacts();
        tribute();
        strikes();
        purses();
        System.out.println("DealTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tiers() {
        int[][] table = {{0, 1}, {1, 1}, {2, 2}, {3, 2}, {4, 3}, {6, 3}, {7, 4}, {20, 4}};
        for (int[] row : table) check("tier of " + row[0] + " stars", Deals.tier(row[0], false) == row[1]);
        check("a core empire is tier 4", Deals.tier(0, true) == 4);
        boolean rising = true;
        for (int t = 2; t <= 4; t++) {
            Deals.Prices a = Deals.prices(t - 1), b = Deals.prices(t);
            rising &= b.giftSmall() >= a.giftSmall() && b.starBase() >= a.starBase() && b.peaceBase() >= a.peaceBase();
        }
        check("every price rises with the tier", rising);
        check("tiers past the table clamp", Deals.prices(0) == Deals.prices(1) && Deals.prices(9) == Deals.prices(4));
    }

    static void gifts() {
        Deals.Prices p = Deals.prices(2);
        check("three gift sizes, small to generous", p.gift(0) < p.gift(1) && p.gift(1) < p.gift(2));
        check("sizes are 1, 2.5 and 6", Deals.GIFT_SIZE[0] == 1 && Deals.GIFT_SIZE[1] == 2.5 && Deals.GIFT_SIZE[2] == 6);
        check("room for two more", Deals.giftsLeft(9, 4) == 2);
        check("no room, none left", Deals.giftsLeft(0, 4) == 0 && Deals.giftsLeft(-3, 4) == 0);
        check("exact fit counts", Deals.giftsLeft(8, 4) == 2);
    }

    static void alliance() {
        check("never below 40", Deals.allyChance(39) == 0 && Deals.allyChance(-100) == 0);
        check("60% at 70", Math.abs(Deals.allyChance(RelationRules.ALLY_MIN) - 0.6) < 1e-9);
        check("95% at 90 and up", Deals.allyChance(90) == 0.95 && Deals.allyChance(100) == 0.95);
        boolean monotone = true;
        for (int m = -100; m < 100; m++) monotone &= Deals.allyChance(m + 1) >= Deals.allyChance(m);
        check("the chance never falls as standing rises", monotone);
        check("words, never numbers", Deals.allyWord(0).equals("none") && Deals.allyWord(0.1).equals("unlikely")
                && Deals.allyWord(0.5).equals("even") && Deals.allyWord(0.7).equals("likely") && Deals.allyWord(0.95).equals("near_certain"));
        long seed = Deals.seed("town", "empire", 12);
        check("the same day gives the same answer", Deals.allyYes(60, seed) == Deals.allyYes(60, seed));
        check("seeds are stable", Deals.seed("a", "b", 1) == Deals.seed("a", "b", 1) && Deals.seed("a", "b", 1) != Deals.seed("a", "b", 2));
        int yes = 0;
        for (int d = 0; d < 2000; d++) if (Deals.allyYes(80, Deals.seed("t", "e", d))) yes++;
        check("at 80 about three in four say yes: " + yes, yes > 1400 && yes < 1700);
        boolean never = true;
        for (int d = 0; d < 500; d++) never &= !Deals.allyYes(39, Deals.seed("t", "e", d));
        check("below the floor, never", never);
    }

    static void bar() {
        check("a near route fills in 10 days", Deals.barRate(0) == 10);
        check("a far one in at most 60", Math.abs(Deals.barRate(1000) - 100.0 / 60) < 1e-9);
        boolean slower = true;
        for (int j = 0; j < 50; j++) slower &= Deals.barRate(j + 1) <= Deals.barRate(j);
        check("each jump slows it", slower);
        check("negative jumps clamp", Deals.barRate(-5) == 10);
    }

    /** The three ways to win a star, and their doors. */
    static void ways() {
        double lot = StarBars.lot(false, 0, 4);
        check("a lot adds Civilization's sum: " + lot, Math.abs(lot - 0.8) < 1e-9);
        check("what they crave counts half as much again, and so does a standing of 50", Math.abs(StarBars.lot(true, 0, 4) - 1.2) < 1e-9 && Math.abs(StarBars.lot(false, 50, 4) - 1.2) < 1e-9);
        check("the more stars, the slower", StarBars.lot(false, 0, 8) < lot);
        check("a mission is six lots", Math.abs(StarBars.mission(20, 4) - 6 * StarBars.lot(false, 20, 4)) < 1e-9);
        double near = StarBars.dawn(java.util.OptionalDouble.of(4), 10), none = StarBars.dawn(java.util.OptionalDouble.empty(), 10);
        check("a route is measured from its colony, and with none a pact fills half as fast as from home: " + near + ", " + none, near == Deals.barRate(4) && none == Deals.barRate(10) / 2);
        check("a far route is never worse than none", StarBars.dawn(java.util.OptionalDouble.of(500), 0) == Deals.barRate(0) / 2);
        check("Trade is open with a pact at 20, half open below, shut in the red and at war", StarBars.trade(Stance.NEUTRAL, 20, true) == StarBars.Door.OPEN && StarBars.trade(Stance.NEUTRAL, 19, true) == StarBars.Door.HALF
                && StarBars.trade(Stance.NEUTRAL, 60, false) == StarBars.Door.HALF && StarBars.trade(Stance.NEUTRAL, -1, true) == StarBars.Door.SHUT && StarBars.trade(Stance.WAR, 60, true) == StarBars.Door.SHUT);
        check("Force is open to three ships, half open to two", StarBars.force(StarBars.ships(true, 1)) == StarBars.Door.OPEN && StarBars.force(StarBars.ships(false, 2)) == StarBars.Door.OPEN
                && StarBars.force(StarBars.ships(true, 0)) == StarBars.Door.HALF && StarBars.force(StarBars.ships(false, 0)) == StarBars.Door.SHUT);
        check("a class C, a pair of guns or a class B with a good crew is strong", StarBars.strong(dev.primordia.core.voyage.ship.ShipClass.C, false, 0, 0) && StarBars.strong(dev.primordia.core.voyage.ship.ShipClass.A, true, 0, 0) && StarBars.strong(dev.primordia.core.voyage.ship.ShipClass.B, false, 2, 2)
                && !StarBars.strong(dev.primordia.core.voyage.ship.ShipClass.B, false, 2, 1) && !StarBars.strong(dev.primordia.core.voyage.ship.ShipClass.A, false, 3, 3));
        check("Influence is open to allies, half open at 40", StarBars.influence(Stance.ALLIED, 0) == StarBars.Door.OPEN && StarBars.influence(Stance.NEUTRAL, 40) == StarBars.Door.HALF
                && StarBars.influence(Stance.NEUTRAL, 39) == StarBars.Door.SHUT && StarBars.influence(Stance.WAR, 90) == StarBars.Door.SHUT);
        check("each city is its share, and a star with none has no bar", StarBars.cities(1, 2) == 50 && StarBars.cities(2, 2) == 100 && StarBars.cities(0, 0) == 0);
        check("ten days as allies fill it, five for a generous one, and old alliances keep their days", StarBars.soFar(10, 1) == 100 && StarBars.soFar(5, 2) == 100 && StarBars.soFar(3, 1) == 30 && StarBars.soFar(40, 1) == 100);
    }

    static void stars() {
        int worth = Deals.starWorth(2, 3, 1);
        check("a star's worth: base, planets and level", worth == SpaceTuning.price(1_700_000) + 3 * SpaceTuning.price(250_000) + SpaceTuning.price(150_000));
        check("five fixed offers, 1 : 2 : 6 : 10 : 20, from 4,000", inRatio(Deals.STAR_OFFERS, 1, 2, 6, 10, 20) && Deals.STAR_OFFERS[0] == 4_000 && EmpireRules.fromSpore(500_000) == 4_000);
        check("what follows the scale and what doesn't", EmpireRules.UBER_TURRET == 6_000 && EmpireRules.MONOLITH_PRICE == 30_000 && EmpireRules.EMBASSY_PRICE == 1_600
                && EmpireRules.starPrice(3) == 18_000 && dev.primordia.core.voyage.ship.Yards.LICENCE == 1_600 && dev.primordia.core.voyage.ship.Yards.SHIP == 12_000);
        int price = 100;
        check("well over is sold gladly", Deals.starAnswer(120, price, false) == Deals.StarAnswer.SOLD_GLADLY);
        check("at the price is sold", Deals.starAnswer(100, price, false) == Deals.StarAnswer.SOLD);
        check("a little under is refused politely", Deals.starAnswer(85, price, false) == Deals.StarAnswer.REFUSED);
        check("well under is an insult", Deals.starAnswer(50, price, false) == Deals.StarAnswer.INSULTED);
        check("the top offer is always sold", Deals.starAnswer(10, price, true).sold);
        boolean steady = true, near = true;
        for (int s = 0; s < 300; s++) {
            int a = Deals.starPrice(200, s);
            steady &= a == Deals.starPrice(200, s);
            near &= a >= 170 && a <= 240;
        }
        check("an empire's price is its own and steady", steady);
        check("and near the worth", near);
        int top = Deals.STAR_OFFERS[4];
        boolean topSells = true;
        for (int s = 0; s < 300; s++) topSells &= Deals.starAnswer(top, Deals.starPrice(worth, s), true).sold;
        check("the top offer sells whatever the empire's price", topSells);
        boolean guess = true;
        for (int tier = 1; tier <= 4; tier++) for (int planets = 1; planets <= 8; planets++) {
            int w = Deals.starWorth(tier, planets, 0);
            guess &= Deals.STAR_OFFERS[0] < 0.8 * Deals.starPrice(w, 1) && Deals.STAR_OFFERS[4] >= Deals.starPrice(w, 1);
        }
        check("the lowest offer is always an insult and the top one always covers the price", guess);
    }

    static void twoTowns() {
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2);
        java.util.function.Function<java.util.List<dev.primordia.core.galaxy.StarClaim>, java.util.UUID> who = l -> dev.primordia.core.galaxy.StarClaim.holder(l).orElse(null);
        check("a star with no colony is nobody's", who.apply(java.util.List.of()) == null);
        check("the highest level first, whatever else", who.apply(java.util.List.of(claim(a, 1, 9, 0), claim(a, 1, 9, 0), claim(b, 2, 0, 50))).equals(b));
        check("then most buildings, all its colonies' together", who.apply(java.util.List.of(claim(a, 2, 5, 0), claim(b, 2, 3, 50), claim(b, 0, 3, 60))).equals(b));
        check("then who founded first", who.apply(java.util.List.of(claim(a, 2, 5, 9), claim(b, 2, 5, 8))).equals(b));
        check("the same day still goes to one, whichever comes first in the list", who.apply(java.util.List.of(claim(a, 2, 5, 8), claim(b, 2, 5, 8))).equals(who.apply(java.util.List.of(claim(b, 2, 5, 8), claim(a, 2, 5, 8)))));
    }

    private static dev.primordia.core.galaxy.StarClaim claim(java.util.UUID town, int level, int buildings, long founded) {
        return new dev.primordia.core.galaxy.StarClaim(town, level, buildings, founded);
    }

    static void peace() {
        int base = Deals.peacePrice(0, 1, 4, 0, -60, 1);
        check("rank 1 pays the base", Deals.rankFactor(1) == 1 && base == SpaceTuning.small(4_000 + 32_000 + 36_000));
        boolean rising = true, offers = true;
        for (int r = 1; r < Ranks.MAX; r++) rising &= Deals.peacePrice(0, 1, 4, 0, -60, r + 1) > Deals.peacePrice(0, 1, 4, 0, -60, r);
        for (int r = 1; r <= Ranks.MAX; r++) for (int i = 1; i < Deals.PEACE_OFFERS.length; i++) offers &= Deals.peaceOffer(i, r) > Deals.peaceOffer(i - 1, r);
        check("the war costs more with rank", rising);
        check("five offers, each more than the last at every rank", offers && inRatio(Deals.PEACE_OFFERS, 4, 5, 6, 7, 8) && Deals.PEACE_OFFERS[0] == SpaceTuning.small(40_000));
        boolean even = true;
        for (int r = 1; r <= Ranks.MAX; r++) for (int i = 2; i < 5; i++) even &= Deals.peaceOffer(i, r) - Deals.peaceOffer(i - 1, r) == Deals.peaceOffer(1, r) - Deals.peaceOffer(0, r);
        check("in even steps at every rank", even);
        check("a long war costs less to end, more stars on either side cost more, and so does ill will", Deals.peacePrice(9, 1, 4, 0, -60, 1) < base
                && Deals.peacePrice(0, 2, 4, 0, -60, 1) > base && Deals.peacePrice(0, 1, 5, 0, -60, 1) > base && Deals.peacePrice(0, 1, 4, 0, -90, 1) > base);
        check("an empire that is losing stars asks less for peace", Deals.peacePrice(0, 1, 4, 2, -60, 1) < base);
        check("peace is never free", Deals.peacePrice(1000, 0, 0, 0, 0, 1) == SpaceTuning.small(Deals.PEACE_LEAST));
        int price = SpaceTuning.small(100_000);
        check("10,000 over is honoured", Deals.peaceAnswer(SpaceTuning.small(110_000), price, false, 1) == Deals.PeaceAnswer.HONOURED && Deals.peaceAnswer(SpaceTuning.small(109_000), price, false, 1) == Deals.PeaceAnswer.ACCEPTED);
        check("near the price is accepted, even a little under", Deals.peaceAnswer(SpaceTuning.small(100_000), price, false, 1) == Deals.PeaceAnswer.ACCEPTED && Deals.peaceAnswer(SpaceTuning.small(96_000), price, false, 1) == Deals.PeaceAnswer.ACCEPTED);
        check("5,000 under leaves them unmoved", Deals.peaceAnswer(SpaceTuning.small(95_000), price, false, 1) == Deals.PeaceAnswer.UNMOVED && Deals.peaceAnswer(SpaceTuning.small(90_000), price, false, 1) == Deals.PeaceAnswer.UNMOVED);
        check("11,000 under insults them, and the distances grow with rank", Deals.peaceAnswer(SpaceTuning.small(89_000), price, false, 1) == Deals.PeaceAnswer.INSULTED && Deals.peaceAnswer(SpaceTuning.small(89_000), price, false, 10) == Deals.PeaceAnswer.ACCEPTED);
        check("the top offer is always taken", Deals.peaceAnswer(1, price, true, 1).peace);
        check("the Gloam ask 60,000, a lot of spice takes off 1,000, and 30,000 is the least", Deals.gloamPeace(0) == 60_000 && Deals.gloamPeace(1) == 59_000
                && Deals.gloamPeace(30) == 30_000 && Deals.gloamPeace(31) == 30_000 && Deals.gloamPeace(Long.MAX_VALUE) == 30_000);
        Deals.Sue a = Deals.sue(2, true, 9), b = Deals.sue(2, false, 9);
        check("a fighter sues less often", a.chance() < b.chance());
        check("each empire's sum is its own", Deals.sue(2, false, 9).equals(b) && a.sum() > 0);
        check("no suing before the third party", !Deals.sues(b, EmpireRules.PARTIES_TO_PEACE - 1, 1));
        check("always by the fifth", Deals.sues(a, EmpireRules.PARTIES_TO_PEACE + 2, 1));
    }

    static void pacts() {
        check("rank 1 holds one pact", Deals.pactCap(1) == 1);
        check("rank 10 holds six", Deals.pactCap(Ranks.MAX) == 6);
        check("full is refused", Deals.pactRoom(1, 1).isPresent() && Deals.pactRoom(0, 1).isEmpty());
        boolean rising = true;
        for (int r = 1; r < Ranks.MAX; r++) rising &= Deals.pactCap(r + 1) >= Deals.pactCap(r);
        check("the cap grows with rank", rising);
    }

    static void tribute() {
        int[][] table = {{1, 80}, {2, 120}, {3, 160}, {4, 240}};
        for (int[] row : table) check("tribute of tier " + row[0], Deals.tribute(row[0]) == SpaceTuning.small(row[1] * 1000));
        var warlike = new dev.primordia.core.voyage.Temperament("W", true, 0, 1, 0, -35, -35, true, false, true, 0, java.util.List.of(), java.util.Map.of(), java.util.List.of(), "");
        check("a demanding temperament demands once", Deals.demands(warlike, false) && !Deals.demands(warlike, true));
        check("any other only warns", !Deals.demands(dev.primordia.core.voyage.Temperament.PLAIN, false));
        check("a day passes only with someone on", Deals.tributeLeft(3, true) == 2 && Deals.tributeLeft(3, false) == 3);
        check("never below none", Deals.tributeLeft(0, true) == 0);
    }

    static void strikes() {
        check("four targets at most", Deals.STRIKE_TARGETS == 4);
        check("a bare post costs the flat sum", Deals.strikePrice(0, 0) == Deals.STRIKE_FLAT);
        check("turrets and buildings add", Deals.STRIKE_FLAT == SpaceTuning.small(2_000) && Deals.strikePrice(2, 0) == SpaceTuning.small(22_000) && Deals.strikePrice(0, 4) == SpaceTuning.small(10_000));
        boolean rising = true;
        for (int t = 0; t < 5; t++) rising &= Deals.strikePrice(t + 1, 1) > Deals.strikePrice(t, 1);
        check("each turret level costs more", rising);
        check("a strike that failed makes the next dearer, to a limit", Deals.strikeAfter(40, 0) == 40 && Deals.strikeAfter(40, 2) == 60 && Deals.strikeAfter(40, 99) == 120);
        check("traders and envoys never raid a colony", !EmpireRules.raidsColonies("trader") && !EmpireRules.raidsColonies("envoy") && EmpireRules.raidsColonies("warlike") && EmpireRules.raidsColonies("scholar"));
    }

    static void purses() {
        check("none at war", Deals.purseChance(true, 100, true) == 0);
        check("none under 50", Deals.purseChance(true, 49, false) == 0);
        check("generous from 50, others from 70", Deals.purseChance(true, 50, false) == 0.25 && Deals.purseChance(false, 69, false) == 0 && Deals.purseChance(false, 70, false) == 0.1);
        int fair = Deals.prices(1).giftFair();
        check("a fair gift, by the quirk, to 250s", Math.abs(Deals.purse(1, 1) - fair) <= 125 && Math.abs(Deals.purse(1, 1.25) - 1.25 * fair) <= 125 && Deals.purse(4, 1) > Deals.purse(1, 1));
        check("never under 250", Deals.purse(1, 0) == 250);
    }

    /** Whether these sums stand in this ratio, whatever the scale of the money. */
    private static boolean inRatio(int[] sums, int... ratio) {
        boolean ok = sums.length == ratio.length && sums[0] > 0;
        for (int k = 0; ok && k < sums.length; k++) ok = sums[k] * (long) ratio[0] == sums[0] * (long) ratio[k];
        return ok;
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
