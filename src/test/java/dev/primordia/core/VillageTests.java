package dev.primordia.core;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.PledgeRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.sim.Resource;
import java.util.List;
import java.util.UUID;

/** The tribes that belong to a city ({@link VillageRules}): part of {@code ./gradlew civTests}. */
final class VillageTests {
    private VillageTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("tribes of a city: " + name, ok);
    }

    static void run() {
        int all = 0;
        int[] quota = RivalCityRules.quota(RivalCityRules.count(1));
        for (int b = 0; b < quota.length; b++) all += quota[b] * VillageRules.count(RivalCityRules.BANDS.get(b).level());
        check("the 7 cities round a first town have 16", all == 16);
        spots();
        food();
        days();
        pledges();
    }

    private static void spots() {
        List<int[]> none = List.of();
        boolean ring = true, sides = true;
        for (long seed = 1; seed < 60; seed++) {
            for (int n = 0; n < VillageRules.TRIES; n++) for (int place = 0; place < 3; place++) {
                int[] at = VillageRules.spot(seed * 7919, place, 3, n, 1000, -400);
                ring &= VillageRules.fits(at[0], at[1], 1000, -400, List.of(new int[]{1000, -400}), none, none, none);
            }
            int[] a = VillageRules.spot(seed, 0, 2, 0, 0, 0), b = VillageRules.spot(seed, 1, 2, 0, 0, 0);
            sides &= Math.hypot(a[0] - b[0], a[1] - b[1]) >= 2 * VillageRules.FROM;
        }
        check("every spot is 120 to 220 blocks from the city", ring);
        check("the first spots of two lie on opposite sides", sides);
        check("one belongs to the nearest city", !VillageRules.fits(200, 0, 0, 0, List.of(new int[]{0, 0}, new int[]{300, 0}), none, none, none)
                && VillageRules.fits(140, 0, 0, 0, List.of(new int[]{0, 0}, new int[]{300, 0}), none, none, none));
        check("and keeps away from camps, Halls and Totems", !VillageRules.fits(150, 0, 0, 0, none, List.of(new int[]{250, 0}), none, none)
                && !VillageRules.fits(150, 0, 0, 0, none, none, List.of(new int[]{400, 0}), none) && !VillageRules.fits(150, 0, 0, 0, none, none, none, List.of(new int[]{540, 0}))
                && VillageRules.fits(150, 0, 0, 0, none, List.of(new int[]{271, 0}), List.of(new int[]{407, 0}), List.of(new int[]{551, 0})));
    }

    private static void pledges() {
        UUID town = new UUID(1, 1), other = new UUID(1, 2), a = new UUID(2, 1), b = new UUID(2, 2);
        PledgeRules.State s = PledgeRules.State.NONE.change(a, town, PledgeRules.Pledge::sang).change(a, town, PledgeRules.Pledge::brought);
        check("a song and a load don't win one", !s.of(a, town).won() && s.of(a, town).songs() == 1 && s.of(a, town).loads() == 1);
        s = s.change(a, town, PledgeRules.Pledge::sang);
        check("two songs do, for Influence", s.of(a, town).way().equals(java.util.Optional.of(Bar.SWAY)));
        check("once", s.change(a, town, PledgeRules.Pledge::brought).equals(s) && s.change(a, town, PledgeRules.Pledge::beaten).equals(s));
        s = s.change(b, town, PledgeRules.Pledge::beaten).change(a, other, PledgeRules.Pledge::brought).change(a, other, PledgeRules.Pledge::brought);
        check("each town wins its own", s.won(town, List.of(a, b)).equals(java.util.Map.of(Bar.SWAY, 1, Bar.FORCE, 1)) && s.won(other, List.of(a, b)).equals(java.util.Map.of(Bar.TRADE, 1)));
        check("a town or a tribe that is gone takes its own with it", s.without(town).pledges().size() == 1 && s.without(a).pledges().size() == 1);
        check("they lack what they don't make", PledgeRules.lacks(List.of("a", "b"), "a").equals(java.util.Optional.of("b")) && PledgeRules.lacks(List.of("a"), "a").isEmpty());
    }

    private static RivalCity city() {
        RivalCityRules.Start s = RivalCityRules.start(2);
        return new RivalCity(new UUID(1, 2), "Test", new UUID(3, 4), 0, RivalTrait.DEVOUT, "minecraft:overworld", 0, 64, 0, 2, 2, s.citizens(), s.buildings(), s.stock(), 0, -1,
                List.of(), "minecraft:wheat", 0, 0, true);
    }

    private static void food() {
        RivalCity c = city();
        long eats = RivalCityRules.upkeep(c);
        check("a city with all its tribes gets what it always got", RivalCityRules.income(c).equals(RivalCityRules.income(c, 1)) && RivalCityRules.income(c).get(Resource.FOOD) == (long) Math.ceil(eats * 1.1));
        check("with one of two it gets three quarters of what it eats, with neither two fifths",
                RivalCityRules.income(c, VillageRules.share(2, 2, 1)).get(Resource.FOOD) == Math.ceil(eats * 0.75) && RivalCityRules.income(c, VillageRules.share(2, 2, 0)).get(Resource.FOOD) == Math.ceil(eats * 0.4));
        check("a place with no land for a tribe is made up for", VillageRules.share(2, 0, 0) == 1 && VillageRules.share(0, 0, 0) == 1 && VillageRules.share(2, 1, 0) == 0.5);
        int[] lasts = new int[2];
        for (int gives = 0; gives < 2; gives++) {
            RivalCity now = c;
            while (now.citizens() == c.citizens() && lasts[gives] < 100) now = RivalCityRules.day(now, ++lasts[gives], false, VillageRules.share(2, 2, gives)).city();
        }
        check("its 3 days of stores last 6 days with neither and 13 with one: " + lasts[0] + ", " + lasts[1], lasts[0] == 6 && lasts[1] == 13);

        // Its market: whole down to half of what it settles at, then in a straight line to nothing.
        java.util.Set<String> foods = java.util.Set.of("minecraft:wheat", "minecraft:cod"), land = java.util.Set.of("minecraft:cod");
        double enough = CityGoods.enoughFood(c, foods, land);
        check("half of the food a market settles at is enough", enough > 0 && CityGoods.shelved(enough * 2, enough) == 1 && CityGoods.shelved(enough, enough) == 1
                && Math.abs(CityGoods.shelved(enough / 4, enough) - 0.25) < 1e-9 && CityGoods.shelved(0, enough) == 0 && CityGoods.shelved(0, 0) == 1);
        check("a full market changes nothing", RivalCityRules.income(c, 1, 1).equals(RivalCityRules.income(c, 1)) && VillageRules.fed(0.5, 1) == VillageRules.fed(0.5));
        check("an empty one takes 0.35 of what it eats, a half empty one half of that", Math.abs(RivalCityRules.income(c, 1, 0).get(Resource.FOOD) - eats * 0.75) <= 1
                && Math.abs(VillageRules.fed(1, 0.5) - 0.925) < 1e-9 && VillageRules.fed(0, 0) >= 0);
        check("and no other income", RivalCityRules.income(c, 1, 0).entrySet().stream().allMatch(e -> e.getKey() == Resource.FOOD || e.getValue().equals(RivalCityRules.income(c).get(e.getKey()))));
        RivalCity now = c;
        int days = 0;
        while (now.citizens() >= c.citizens() && days < 100) now = RivalCityRules.day(now, ++days, false, 1, 0).city();
        check("so with its shelves kept empty its people begin to leave after " + days + " days", days == 13);
    }

    private static void days() {
        int grown = 0, members = 4;
        int large = 0;
        for (long d = 0; d < 60; d++) if (VillageRules.grows(members, members, 77, d)) {
            members++;
            grown++;
            if (members == VillageRules.LARGE) large = (int) d;
        }
        check("one grows every 3 days up to 8, then every 6 up to 12: large on day " + large, large >= 18 && large <= 26 && members == VillageRules.MOST && grown == 8 && !VillageRules.grows(3, 4, 77, 0) && !VillageRules.grows(3, 4, 77, 1) && !VillageRules.grows(3, 4, 77, 2));
        check("half its people and a Totem are enough to give", VillageRules.gives(true, 3, 6) && !VillageRules.gives(true, 2, 6) && !VillageRules.gives(false, 6, 6));
        check("a cart comes every 2 days", !VillageRules.cartDue(5, 6) && VillageRules.cartDue(5, 7));
        boolean sizes = true;
        for (long s = 0; s < 5000; s += 37) for (int level : new int[]{1, 2, 4}) sizes &= VillageRules.size(level, s) >= 4 && VillageRules.size(level, s) <= 8;
        check("they start with 4 to 8", sizes);

        UUID city = new UUID(9, 9), tribe = new UUID(8, 8);
        int[] at = new int[200];
        for (int i = 0; i < at.length; i++) at[i] = VillageRules.leaves(new UUID(i * 31L, i * 0x9E3779B97F4A7C15L));
        check("carts set out by day, spread over the hours", java.util.Arrays.stream(at).allMatch(t -> t >= 0 && t < VillageRules.SETS_OUT) && java.util.Arrays.stream(at).map(t -> t / 1000).distinct().count() >= 8);
        check("each cart stopped soon after another costs twice as much, up to a caravan's", VillageRules.stopped(0) == -10 && VillageRules.stopped(1) == -20 && VillageRules.stopped(2) == -40 && VillageRules.stopped(9) == -40);
        VillageRules.State s = VillageRules.State.NONE.settled(city, 2, List.of(new VillageRules.Village(tribe, city, "minecraft:wheat", 1, -1)));
        check("a tribe is found by its city and by itself", s.in(city).size() == 1 && s.of(tribe).orElseThrow().city().equals(city) && s.with(s.of(tribe).get().cartedOn(5)).of(tribe).get().carted() == 5);
        VillageRules.Village v = s.of(tribe).get();
        check("a raided tribe mends in 8 days", v.mends(4) == 0 && v.raidedOn(4).mends(4) == 8 && v.raidedOn(4).mends(11) == 1 && v.raidedOn(4).mends(12) == 0 && v.raidedOn(4).cartedOn(6).raided() == 4);
        check("and makes its city less safe each day until then", VillageRules.unsafe(8) == 2 && VillageRules.unsafe(1) == 16 && VillageRules.unsafe(0) == 0);
        check("a raid takes 7.5 minutes alone, 5 with 16 and about 3.5 with 64", VillageRules.raids(0) == 0 && Math.round(1 / VillageRules.raids(1)) == 9000 && Math.round(1 / VillageRules.raids(16)) == 6000
                && Math.abs(1 / VillageRules.raids(64) / 1200 - 3.46) < 0.01);
        check("a raid drives two fifths of a tribe away for good, but never the last two", VillageRules.raided(12) == 7 && VillageRules.raided(10) == 6 && VillageRules.raided(8) == 4 && VillageRules.raided(6) == 3 && VillageRules.raided(5) == 3
                && VillageRules.raided(4) == 2 && VillageRules.raided(2) == 2 && VillageRules.raided(1) == 1);
        check("they start as ordinary tribes, whose carts and food are as they always were", VillageRules.level(4) == 1 && VillageRules.level(8) == 1 && VillageRules.crates(4) == VillageRules.CRATES && VillageRules.food(8) == 1);
        check("a small one sends half, a large one half as much food again and no more goods", VillageRules.crates(3) == 1 && VillageRules.food(3) == 0.5 && VillageRules.crates(9) == 2 && VillageRules.crates(10) == 2 && VillageRules.food(12) == 1.5);
        check("a large one makes up for half of another, and no city gets more than all", VillageRules.share(2, 2, 1.5) == 0.75 && VillageRules.share(2, 2, 3) == 1);
        check("a city that is gone lets its tribes go", s.without(city).equals(VillageRules.State.NONE));
    }
}
