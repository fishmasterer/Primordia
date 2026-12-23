package dev.primordia.core;

import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Ranks;

/** The comm screen's deals (brief H): prices, the alliance roll, the bar, star and peace offers, the pact cap. Dependency-free. */
public final class DealTests {
    private static int passed, failed;

    public static void main(String[] args) {
        tiers();
        gifts();
        alliance();
        bar();
        stars();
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

    static void stars() {
        int worth = Deals.starWorth(2, 3, 1);
        check("a star's worth: base, planets and level", worth == 110 + 3 * 16 + 10);
        check("offers round to fives", Deals.offer(worth, 0.75) % 5 == 0 && Deals.offer(101, 1.0) == 100);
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
        int top = Deals.offer(worth, Deals.STAR_OFFERS[4]);
        boolean topSells = true;
        for (int s = 0; s < 300; s++) topSells &= Deals.starAnswer(top, Deals.starPrice(worth, s), true).sold;
        check("the top offer sells whatever the empire's price", topSells);
    }

    static void peace() {
        check("rank 1 pays the base", Deals.rankFactor(1) == 1 && Deals.warWorth(1, 1) == 40);
        boolean rising = true;
        for (int r = 1; r < Ranks.MAX; r++) rising &= Deals.warWorth(3, r + 1) >= Deals.warWorth(3, r);
        check("the war costs more with rank", rising);
        int price = 100;
        check("150% is honoured", Deals.peaceAnswer(150, price, false, -50) == Deals.PeaceAnswer.HONOURED);
        check("100% is accepted", Deals.peaceAnswer(100, price, false, -50) == Deals.PeaceAnswer.ACCEPTED);
        check("under 100% leaves them unmoved", Deals.peaceAnswer(60, price, false, -50) == Deals.PeaceAnswer.UNMOVED);
        check("under 50% insults them", Deals.peaceAnswer(30, price, false, -50) == Deals.PeaceAnswer.INSULTED);
        check("the top offer is always taken", Deals.peaceAnswer(1, price, true, -50).peace);
        check("just stop works out of the cold", Deals.peaceAnswer(0, price, false, RelationRules.PEACE_MIN) == Deals.PeaceAnswer.ACCEPTED);
        check("but not in it", !Deals.peaceAnswer(0, price, false, RelationRules.PEACE_MIN - 1).peace);
        check("beaten parties lower the price", Deals.warPrice(100, 3, 5) < Deals.warPrice(100, 0, 5));
        check("to half at most", Deals.warPrice(100, 30, 5) * 2 >= Deals.warPrice(100, 0, 5) - 1);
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
        for (int[] row : table) check("tribute of tier " + row[0], Deals.tribute(row[0]) == row[1]);
        var warlike = new dev.primordia.core.voyage.Temperament("W", true, 0, 1, 0, -35, -35, true, false, true, 0, java.util.List.of(), java.util.Map.of(), java.util.List.of(), "");
        check("a demanding temperament demands once", Deals.demands(warlike, false) && !Deals.demands(warlike, true));
        check("any other only warns", !Deals.demands(dev.primordia.core.voyage.Temperament.PLAIN, false));
        check("a day passes only with someone on", Deals.tributeLeft(3, true) == 2 && Deals.tributeLeft(3, false) == 3);
        check("never below none", Deals.tributeLeft(0, true) == 0);
    }

    static void strikes() {
        check("four targets at most", Deals.STRIKE_TARGETS == 4);
        check("a bare post costs the peace base", Deals.strikePrice(1, 0, 0) == 40);
        check("turrets and buildings add", Deals.strikePrice(1, 2, 0) == 60 && Deals.strikePrice(1, 0, 4) == 50 && Deals.strikePrice(4, 5, 2) == 280);
        boolean rising = true;
        for (int t = 0; t < 5; t++) rising &= Deals.strikePrice(2, t + 1, 1) > Deals.strikePrice(2, t, 1);
        check("each turret level costs more", rising);
    }

    static void purses() {
        check("none at war", Deals.purseChance(true, 100, true) == 0);
        check("none under 50", Deals.purseChance(true, 49, false) == 0);
        check("generous from 50, others from 70", Deals.purseChance(true, 50, false) == 0.25 && Deals.purseChance(false, 69, false) == 0 && Deals.purseChance(false, 70, false) == 0.1);
        check("a fair gift, by the quirk", Deals.purse(1, 1) == 25 && Deals.purse(1, 1.25) == 30 && Deals.purse(4, 0.75) == 55);
        check("never under five", Deals.purse(1, 0) == 5);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
