package dev.primordia.core;

import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.dwell.DwellSites.Need;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.LowTribeRules;
import dev.primordia.core.tribe.RivalBonds;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalPersonality;
import dev.primordia.core.tribe.RivalWants;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.StoneTrade;
import dev.primordia.core.tribe.RivalRules.Mood;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.TradeDeals;
import dev.primordia.core.tribe.PactRules;
import dev.primordia.core.tribe.NetherCampRules;
import dev.primordia.core.tribe.RivalTribe.Route;
import dev.primordia.core.tribe.RivalView;
import dev.primordia.core.tribe.RivalsConfig;
import dev.primordia.core.tribe.Tribe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for rival tribes and their three win routes. Run with {@code ./gradlew rivalTests}. */
public final class RivalTests {
    private static int passed, failed;
    private static final RivalsConfig C = RivalsConfig.DEFAULT;

    public static void main(String[] args) {
        conquest();
        schedule();
        campLooks();
        chiefTalk();
        placement();
        mood();
        raidRoute();
        tradeRoute();
        trialsRoute();
        giftsAndRegrowth();
        sameDnaEveryRoute();
        boardAndGoal();
        safety();
        thieves();
        raidersHeldLess();
        spoils();
        raidsAndTrialRules();
        feudsAndAlliances();
        netherCamps();
        kindsOfCamp();
        playtestDec22();
        routines();
        earlyPeoples();
        lowTribes();
        meetingStones();
        System.out.println("Rival tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The tribes of the sea and the caves: where they are looked for, and camps whose blocks their builders can stand up. */
    static void lowTribes() {
        boolean near = true, far = true, same = true;
        for (Dwelling home : LowTribeRules.HOMES) for (long seed = 1; seed <= 100; seed++) for (int n = 0; n < 2 * LowTribeRules.tries(home); n++) {
            RivalRules.Spot s = LowTribeRules.spot(seed, home, n, 100, -60);
            double d = Math.hypot(s.x() - 100, s.z() + 60);
            if (n < LowTribeRules.tries(home)) near &= d >= LowTribeRules.FROM && d <= LowTribeRules.TO;
            else far &= d >= LowTribeRules.TO && d <= LowTribeRules.FAR;
            same &= s.equals(LowTribeRules.spot(seed, home, n, 100, -60));
        }
        check("low tribes are looked for near spawn, then further out, the same for the same seed", near && far && same);
        boolean ring = true;
        var c = dev.primordia.core.tribe.RivalsConfig.DEFAULT;
        for (long seed = 1; seed <= 50; seed++) for (int n = 0; n < 20; n++) {
            RivalRules.Spot s = LowTribeRules.rivalSpot(c, seed, n, 20, 40, -9);
            double d = Math.hypot(s.x() - 40, s.z() + 9);
            ring &= n < 10 ? d >= c.minDistance() && d <= c.maxDistance() : d >= c.maxDistance() && d <= 2 * c.maxDistance();
        }
        check("a rival below settles in the rivals' ring, or up to twice as far out", ring);
        check("people of the sea and of the land don't get at each other, those of the caves come up", LowTribeRules.meet(Dwelling.WATER, Dwelling.WATER) && LowTribeRules.meet(Dwelling.LAND, Dwelling.UNDERGROUND)
                && !LowTribeRules.meet(Dwelling.WATER, Dwelling.LAND) && !LowTribeRules.meet(Dwelling.UNDERGROUND, Dwelling.WATER));
        for (Dwelling home : LowTribeRules.HOMES) for (RivalKind kind : RivalKind.values()) {
            var plan = CampPlan.low(home, "cyan", 7, kind);
            String what = home + " " + kind + ": ";
            CampPlan.Pos totem = CampPlan.totem(0);
            check(what + "its Totem stands where every camp's does", plan.getOrDefault(totem, "").contains("half=lower") && plan.getOrDefault(new CampPlan.Pos(totem.x(), totem.y() + 1, totem.z()), "").contains("half=upper"));
            boolean way = true;
            for (int z = 4; z <= 14; z++) for (int y = 1; y <= 3; y++) way &= plan.getOrDefault(new CampPlan.Pos(0, y, z), "minecraft:air").equals("minecraft:air");
            check(what + "the way in is open", way);
            if (home == Dwelling.WATER) {
                check(what + "nothing that water washes away", plan.values().stream().noneMatch(b -> b.contains("carpet") || b.contains("torch") || b.contains("banner") || b.contains("campfire")));
                check(what + "it fits under the water kept over it", plan.keySet().stream().allMatch(p -> p.y() <= Need.CAMP.room()));
            } else {
                var out = plan.entrySet().stream().filter(e -> e.getKey().y() > 0 && !e.getValue().equals("minecraft:air") && !LowTribeRules.wall(e.getKey().x(), e.getKey().z()))
                        .filter(e -> e.getKey().y() > LowTribeRules.hall(e.getKey().x(), e.getKey().z())).findFirst();
                check(what + "all of it stands in the hall that is dug: " + out, out.isEmpty());
            }
        }
        check("the hall stops at its two walls", LowTribeRules.hall(0, -9) > 0 && LowTribeRules.hall(0, -10) == 0 && LowTribeRules.hall(11, 0) > 0 && LowTribeRules.hall(12, 0) == 0);
    }

    /** The Meeting Stones: a pool that holds its water, ways in on all four sides, and trades that make sense. */
    static void meetingStones() {
        for (Dwelling home : Dwelling.values()) {
            var offers = StoneTrade.of(home);
            if (home.buildable() || home == Dwelling.AIR) {
                check(home + " has no Meeting Stones", offers.isEmpty());
                continue;
            }
            check(home + " sells what helps you stay below, and never swaps a thing for itself", offers.stream().anyMatch(o -> o.good().startsWith("primordia:"))
                    && offers.stream().allMatch(o -> !o.cost().equals(o.good()) && o.asks() > 0 && o.gives() > 0 && o.times() > 0));
            check(home + " takes nothing it sells", offers.stream().noneMatch(o -> offers.stream().anyMatch(p -> p.good().equals(o.cost()))));
            var plan = CampPlan.stones(home, "cyan");
            check(home + ": the stone is in the middle", "primordia:meeting_stone".equals(plan.get(new CampPlan.Pos(0, 1, 0))));
            boolean holds = true, way = true, square = true;
            for (var e : plan.entrySet()) if (e.getValue().equals("minecraft:water")) for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}})
                holds &= plan.containsKey(new CampPlan.Pos(e.getKey().x() + d[0], e.getKey().y() + d[1], e.getKey().z() + d[2]));
            for (int out = 2; out <= 8; out++) for (int y = 1; y <= 3; y++)
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) way &= !plan.containsKey(new CampPlan.Pos(d[0] * out, y, d[1] * out));
            for (var p : plan.keySet()) if (p.y() > 0) square &= plan.containsKey(new CampPlan.Pos(-p.x(), p.y(), -p.z()));
            check(home + ": the pool holds its water", holds);
            check(home + ": every gate is open", way);
            check(home + ": it is the same from both sides", square);
        }
    }

    /** The young world: three free tribes round spawn, asleep until a tribe settles near one. */
    static void earlyPeoples() {
        boolean near = true, far = true, same = true, apart = true;
        for (long seed = 1; seed <= 200; seed++) {
            RivalRules.Spot[] first = new RivalRules.Spot[3];
            for (int i = 0; i < 3; i++)
                for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES; n++) {
                    RivalRules.Spot s = EarlyPeoplesRules.tribeSpot(seed, i, n, 100, -60);
                    double d = Math.hypot(s.x() - 100, s.z() + 60);
                    if (n < EarlyPeoplesRules.TRIES) near &= d >= 300 && d <= 700;
                    else far &= d >= 700 && d <= EarlyPeoplesRules.FAR;
                    same &= s.equals(EarlyPeoplesRules.tribeSpot(seed, i, n, 100, -60));
                    if (n == 0) first[i] = s;
                }
            for (int i = 0; i < 3; i++) apart &= !first[i].equals(first[(i + 1) % 3]);
        }
        check("early tribes are looked for 300 to 700 blocks from spawn", near);
        check("then as far as 2,400 in an explored world", far);
        check("the same seed gives the same places", same && apart);
        check("three tribes of 4 to 6", EarlyPeoplesRules.TRIBES.count() == 3 && EarlyPeoplesRules.TRIBES.sizes().equals(List.of(4, 5, 6)));
        check("nothing within 1,200 blocks of a player's place", !EarlyPeoplesRules.clearOf(0, 0, List.of(new int[]{1000, 600}), 1200)
                && EarlyPeoplesRules.clearOf(0, 0, List.of(new int[]{1000, 700}), 1200) && EarlyPeoplesRules.clearOf(0, 0, List.of(), 1200));
        check("a camp within a rival's distance is a neighbour, nearer ones too", EarlyPeoplesRules.neighbour(C, 60) && EarlyPeoplesRules.neighbour(C, 400)
                && !EarlyPeoplesRules.neighbour(C, 401));

        boolean ring = true, wide = true, walk = true, both = true;
        for (long seed = 1; seed <= 200; seed++) {
            boolean room = false;
            for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES; n++) {
                RivalRules.Spot s = EarlyPeoplesRules.citySpot(seed, n, 100, -60);
                double d = Math.hypot(s.x() - 100, s.z() + 60);
                boolean out = n >= EarlyPeoplesRules.TRIES;
                ring &= out || d >= 1000 && d <= 1600;
                wide &= !out || d >= 1600 && d <= 3000;
                for (int k = 0; k < EarlyPeoplesRules.TRIES / 2; k++) {
                    RivalRules.Spot t = EarlyPeoplesRules.sisterSpot(seed, k, s, dev.primordia.core.civ.rival.Rings.USUAL);
                    double apart2 = Math.hypot(t.x() - s.x(), t.z() - s.z());
                    walk &= apart2 >= 300 && apart2 <= 500;
                    room |= !out && EarlyPeoplesRules.cityReach(Math.hypot(t.x() - 100, t.z() + 60), false);
                }
            }
            both &= room;
        }
        check("the first village is 1,000 to 1,600 blocks from spawn", ring);
        check("or as far as 3,000 in an explored world", wide);
        check("the second is 300 to 500 blocks from the first", walk);
        check("a new world has room for both in the near ring", both);
        check("a Totem keeps 320 blocks from a village, where a town's ring of cities starts", EarlyPeoplesRules.TOTEM_FROM_CITY == 320);

        RivalTribe free = RivalTribe.free(UUID.randomUUID(), "Strider Tribe", 7, UUID.randomUUID(), Diet.HERBIVORE, 0,
                new Tribe.Totem("minecraft:overworld", 10, 64, 20), 4);
        check("a free tribe faces nobody and is not won", free.isFree() && !free.won() && free.members() == 4);
        RivalTribe hurt = free.freeMemberLost().freeMemberLost();
        check("it loses members but no raid is counted", hurt.members() == 2 && hurt.raid().equals(RivalTribe.Raid.NONE));
        check("it makes good one a dusk, up to its size", hurt.freeDusk().members() == 3 && hurt.freeDusk().freeDusk().freeDusk().members() == 4);
        RivalTribe headless = hurt.freeChiefLost(1000);
        check("its chief is back after a day", !headless.chiefHome(1000 + 23_999) && headless.chiefHome(1000 + 24_000));
        UUID tribe = UUID.randomUUID();
        RivalTribe bare = free.freeTotemLost();
        check("a fallen Totem stands again at dusk", !bare.totemStanding() && bare.freeDusk().totemStanding() && bare.freeDusk().members() == 4);
        check("softened before it is taken on, it is whole all the same", bare.freeMemberLost().freeMemberLost().freeMemberLost().adoptedBy(UUID.randomUUID(), 0, 6).totemStanding()
                && bare.freeMemberLost().adoptedBy(UUID.randomUUID(), 0, 6).members() == 6);
        RivalTribe rival = headless.gift(0).rival().adoptedBy(tribe, 2, 8);
        check("adopted, it takes the place it was given and is that place's size", !rival.isFree() && rival.tribe().equals(tribe)
                && rival.index() == 2 && rival.size() == 8 && rival.members() == 8);
        check("it starts clean, chief home, and is the same people in the same camp", rival.goodwill() == 0 && rival.chiefHome(1000)
                && rival.id().equals(free.id()) && rival.camp().equals(free.camp()) && rival.species().equals(free.species()));
        check("nobody else's rival is adopted", rival.adoptedBy(UUID.randomUUID(), 0, 6) == rival && free.adoptedBy(RivalTribe.NOBODY, 0, 6) == free);
        check("a rival's losses are never a free tribe's", rival.freeMemberLost() == rival && rival.freeDusk() == rival && rival.freeChiefLost(5) == rival);
        check("a big free tribe never shrinks", RivalTribe.free(free.id(), "A", 7, free.species(), Diet.NONE, 0, free.camp(), 9).adoptedBy(tribe, 0, 6).size() == 9);
    }

    /** Playtest, 22 Dec 2026: camp coordinates, whose a rival's creature is, and Nests on a rival's land. */
    static void playtestDec22() {
        // A camp chosen before its chunk loaded has no height yet: it shows without one, never as -2147483648.
        check("an unbuilt camp shows no height", dev.primordia.core.text.Coords.of(120, RivalTribe.UNPLACED, -136).equals("(120, -136)"));
        check("a built camp shows its height", dev.primordia.core.text.Coords.of(-40, 64, 135).equals("(-40, 64, 135)"));
        check("no raw unknown height", !dev.primordia.core.text.Coords.of(0, Integer.MIN_VALUE, 0).contains("2147483648"));
        // A rival's member is the rival's even though the rival keeps it as a settlement; kin are kin; the rest neither.
        check("a rival's member reads as the rival's", dev.primordia.core.tribe.Belonging.of(true, true) == dev.primordia.core.tribe.Belonging.RIVAL);
        check("a rival's fighter reads as the rival's", dev.primordia.core.tribe.Belonging.of(true, false) == dev.primordia.core.tribe.Belonging.RIVAL);
        check("a tribe's member reads as kin", dev.primordia.core.tribe.Belonging.of(false, true) == dev.primordia.core.tribe.Belonging.KIN);
        check("a wild creature is neither", dev.primordia.core.tribe.Belonging.of(false, false) == dev.primordia.core.tribe.Belonging.NONE);
        boolean round = true;
        for (var b : dev.primordia.core.tribe.Belonging.values()) round &= dev.primordia.core.tribe.Belonging.byId(b.ordinal()) == b;
        check("belonging survives the wire", round && dev.primordia.core.tribe.Belonging.byId(9) == dev.primordia.core.tribe.Belonging.NONE);
        // The camp's land: its chunk and the ring round it, negative coordinates included.
        check("the camp itself is its land", RivalRules.onCampLand(100, 100, 100, 100));
        check("the next chunk over is its land", RivalRules.onCampLand(100, 100, 120, 80));
        check("two chunks off is not", !RivalRules.onCampLand(100, 100, 100 + 40, 100));
        check("land works west and north of zero", RivalRules.onCampLand(-5, -5, -20, -20) && !RivalRules.onCampLand(-5, -5, -40, -5));
        // A Nest on a rival's land is refused first, whatever else; off it, the usual rules.
        check("no Nest on a rival's land", dev.primordia.core.nest.NestLevels.placeRefusal(0, 5, -1, true).equals("entity.nest_block.rival_land"));
        check("a Nest off it is fine", dev.primordia.core.nest.NestLevels.placeRefusal(0, 5, -1, false).isEmpty());
        check("the old rule still holds", dev.primordia.core.nest.NestLevels.placeRefusal(0, 5, -1).isEmpty());
    }

    /** Tribe plan, step 3: the five kinds of camp, in every land. */
    static void kindsOfCamp() {
        java.util.List<CampPlan.Biome> lands = new java.util.ArrayList<>(CampPlan.ALL);
        for (CampPlan.NetherKit k : CampPlan.NETHER) lands.add(k.kit());
        String bad = "";
        for (CampPlan.Biome b : lands) {
            java.util.Set<java.util.Map<CampPlan.Pos, String>> five = new java.util.HashSet<>();
            for (var kind : dev.primordia.core.tribe.RivalKind.values()) {
                String who = b.name() + " " + kind;
                var plan = CampPlan.camp(b, "lime", 4, CampPlan.Mood.CURIOUS, kind);
                five.add(plan);
                if (!CampPlan.totem(false, kind).equals(plan.get(CampPlan.totem(0))) || !plan.containsValue(CampPlan.totem(true, kind))) bad += who + ": no Totem with its own head; ";
                if (!plan.getOrDefault(new CampPlan.Pos(0, 1, 0), "").matches(".*(firepit|soul_campfire).*")) bad += who + ": no fire; ";
                if (!plan.getOrDefault(CampPlan.GUEST_FLAG, "").contains("wall_banner")) bad += who + ": no flag; ";
                if (plan.keySet().stream().anyMatch(p -> Math.abs(p.x()) > CampPlan.REACH + 1 || Math.abs(p.z()) > CampPlan.REACH + 1)) bad += who + ": out of reach; ";
                if (plan.values().stream().anyMatch(v -> v.startsWith("primordia:hut_") && !v.contains("land=" + b.name()))) bad += who + ": a hut of another land; ";
                if (plan.keySet().stream().noneMatch(p -> plan.get(p).startsWith("primordia:hut_roof") && Math.abs(p.x()) > 4)) bad += who + ": no huts; ";
                if (plan.values().stream().filter(v -> v.contains("lime_") || v.startsWith("primordia:hut_post")).count() < 8) bad += who + ": hardly any colour; ";
                if (CampPlan.netherKit(b) != null) {
                    for (String v : plan.values()) if (CampPlan.burnsOrOverworld(v) || v.endsWith(":water")) bad += who + ": " + v + "; ";
                }
                if (!walksIn(plan)) bad += who + ": no way in from the gap to the fire; ";
            }
            if (five.size() != 5) bad += b.name() + ": two camps alike; ";
        }
        check("five kinds of camp in every land: Totem, fire, flag, colour, a way in, and nothing that burns in the Nether" + (bad.isEmpty() ? "" : " (" + bad + ")"), bad.isEmpty());
        check("a planet's camps are as they were", CampPlan.camp(CampPlan.PLAINS, "red", 1, CampPlan.Mood.PLAIN).values().stream().noneMatch(v -> v.contains("skull")));
    }

    /** Whether something two blocks tall can walk on the flat from the gap in the fence to the fire's ring. */
    private static boolean walksIn(java.util.Map<CampPlan.Pos, String> plan) {
        java.util.ArrayDeque<int[]> next = new java.util.ArrayDeque<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        next.add(new int[]{0, 13});
        while (!next.isEmpty()) {
            int[] at = next.poll();
            if (Math.abs(at[0]) > 13 || Math.abs(at[1]) > 14 || !seen.add(at[0] * 100L + at[1])) continue;
            boolean free = !plan.getOrDefault(new CampPlan.Pos(at[0], 0, at[1]), "").endsWith(":water");
            for (int y = 1; y <= 2; y++) {
                String s = plan.getOrDefault(new CampPlan.Pos(at[0], y, at[1]), "minecraft:air");
                free &= s.endsWith(":air") || s.contains("banner") || s.contains("carpet") || s.contains("_roots") && !s.contains("mangrove");
            }
            if (!free) continue;
            if (Math.hypot(at[0], at[1]) < 3.7) return true;
            // Out through the gap and round the outside is no way in.
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (at[1] + d[1] <= 13 && (at[1] < 12 || Math.abs(at[0] + d[0]) <= 1)) next.add(new int[]{at[0] + d[0], at[1] + d[1]});
        }
        return false;
    }

    /** Nether integration, step 3: Nether rival camps. */
    static void netherCamps() {
        // The five hut kits: picked by biome, nothing that burns, no soul sand, the soul camp's fire is a soul fire.
        boolean kits = true, safe = true, soulFire = false, hasTotem = true;
        String bad = "";
        for (String b : java.util.List.of("nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas")) {
            CampPlan.Biome kit = CampPlan.biome("minecraft:" + b);
            kits &= CampPlan.netherKit(kit) != null && kit.name().equals(b);
            for (CampPlan.Mood m : CampPlan.Mood.values())
                for (int seed = 0; seed < 3; seed++) {
                    var plan = CampPlan.camp(kit, CampPlan.colour(seed), seed, m);
                    hasTotem &= plan.containsValue(CampPlan.TOTEM_LOWER);
                    for (String block : plan.values())
                        if (CampPlan.burnsOrOverworld(block)) { safe = false; bad = b + " " + m + ": " + block; }
                    if (kit == CampPlan.SOUL) soulFire |= plan.containsValue("minecraft:soul_campfire[lit=true]");
                }
        }
        check("each Nether biome has its own hut kit", kits && CampPlan.netherKit(CampPlan.PLAINS) == null);
        check("Nether camps have nothing that burns, no beds and no soul sand" + (bad.isEmpty() ? "" : " (" + bad + ")"), safe);
        check("the soul sand camp burns a soul fire", soulFire);
        check("every Nether camp has its Totem", hasTotem);
        boolean overworldBurns = false;
        for (String block : CampPlan.camp(CampPlan.PLAINS, "red", 1, CampPlan.Mood.PROUD).values()) overworldBurns |= CampPlan.burnsOrOverworld(block);
        check("the check would catch an Overworld camp", overworldBurns);
        // Warped huts are tall and narrow: the warped camp stands taller than the wastes camp.
        int warpedTop = CampPlan.camp(CampPlan.WARPED, "red", 1, CampPlan.Mood.PLAIN).keySet().stream().mapToInt(CampPlan.Pos::y).max().orElse(0);
        int wastesTop = CampPlan.camp(CampPlan.NETHER_WASTES, "red", 1, CampPlan.Mood.PLAIN).keySet().stream().mapToInt(CampPlan.Pos::y).max().orElse(0);
        check("warped huts stand taller (" + warpedTop + " over " + wastesTop + ")", warpedTop > wastesTop);
        check("tall huts fit the cleared head room", warpedTop <= NetherCampRules.CLEAR_ABOVE);

        // Placement: the 8 to 1 rule, and spots near the spot under the Totem.
        check("the spot under a Totem is an eighth", NetherCampRules.below(800) == 100 && NetherCampRules.below(-801) == -101);
        java.util.Random rng = new java.util.Random(5);
        boolean near = true;
        for (int i = 0; i < 50; i++) {
            var s = NetherCampRules.spot(i % 2, 100, -40, rng);
            double d = Math.hypot(s.x() - 100, s.z() + 40);
            near &= d >= NetherCampRules.MIN_DISTANCE - 1 && d <= NetherCampRules.MAX_DISTANCE + 1;
        }
        check("first spots are 24 to 56 blocks from the spot under the Totem", near);
        check("the search goes out to 112 blocks", NetherCampRules.candidates(0, 0).size() == 56);
        check("one Nether rival at first", NetherCampRules.due(0, 0) == 1 && NetherCampRules.due(1, 0) == 1);
        check("a second once the first is won, never a third", NetherCampRules.due(1, 1) == 2 && NetherCampRules.due(2, 2) == 2);

        // Asks: Overworld goods, never stone or bones; Overworld rivals never ask for water.
        RivalTribe nether = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 0, "Cinder Tribe", 7, UUID.randomUUID(), Diet.HERBIVORE,
                0, new Tribe.Totem(NetherCampRules.NETHER, 10, RivalTribe.UNPLACED, 10), 6);
        boolean wants = true, water = false, overWater = false;
        for (int n = 0; n < 20; n++) {
            var ask = TradeDeals.deal(nether.diet(), true, nether.seed(), n, 0).ask();
            wants &= ask != RivalRules.Ask.STONE && ask != RivalRules.Ask.BONES;
            water |= ask == RivalRules.Ask.WATER;
            for (Diet d : Diet.values()) overWater |= TradeDeals.deal(d, false, rival(d).seed(), n, 0).ask() == RivalRules.Ask.WATER;
        }
        check("a Nether rival's open deal is in Nether goods", nether.askToday(3) == nether.dealOn(3).ask());
        check("a Nether rival is in the Nether", nether.nether() && !rival(Diet.HERBIVORE).nether());
        check("Nether rivals ask for Overworld goods", wants && water);
        check("Overworld rivals never ask for water", !overWater);
        check("barter prices", NetherCampRules.price(RivalRules.Ask.WOOD, false) == 8 && NetherCampRules.price(RivalRules.Ask.CROPS, true) == 1
                && NetherCampRules.price(RivalRules.Ask.WATER, false) == 1 && NetherCampRules.price(RivalRules.Ask.MEAT, false) == 0);
        java.util.Set<String> goods = new java.util.HashSet<>();
        for (int n = 0; n < NetherCampRules.TRADES_PER_DAY; n++) goods.add(NetherCampRules.goodOn(3, 2, n).item());
        check("a day's trades offer every Nether good", goods.size() == NetherCampRules.GOODS.size());
    }

    /** A seed whose hidden trait leaves gifts alone, so goodwill numbers below are the plain ones. */
    static long plainSeed() {
        for (long s = 0; ; s++) {
            var h = RivalPersonality.of(Diet.HERBIVORE, s).hidden();
            if (h == RivalPersonality.Trait.GREEDY) return s;
        }
    }

    static RivalTribe rival(Diet diet) {
        return RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 0, "Thornback Tribe", plainSeed(), UUID.randomUUID(), diet, 0x88aa44,
                new Tribe.Totem("minecraft:overworld", 200, 64, 0), 6);
    }

    static void schedule() {
        check("no rival before founding", RivalRules.due(C, 0) == 0);
        check("all five at founding", RivalRules.due(C, 1) == 5 && RivalRules.due(C, 12) == 5);
        var late = new RivalsConfig(5, List.of(6), 8, 150, 400, 3);
        check("a pack with a release size still gets one first", RivalRules.due(late, 1) == 1 && RivalRules.due(late, 8) == 5);
        check("sizes 6, 8, 8, 10, 12", RivalRules.size(C, 0) == 6 && RivalRules.size(C, 1) == 8 && RivalRules.size(C, 2) == 8
                && RivalRules.size(C, 3) == 10 && RivalRules.size(C, 4) == 12);
        // Tribe playtest, Dec 2026: five rivals as in Spore, and all five to win (before that, three were enough).
        check("five rivals, five to win", C.count() == 5 && C.winsNeeded() == 5);
        check("an old pack without wins_needed must win them all", new RivalsConfig(4, List.of(5), 8, 10, 20).winsNeeded() == 4);
        check("wins needed never passes the count", new RivalsConfig(2, List.of(5), 8, 10, 20, 9).winsNeeded() == 2);
        RivalView.Board b = new RivalView.Board(List.of(), 3, 5, 3, 14);
        check("three of five won is enough for the town", b.rivalsWon() && b.readyForTown());
        check("two of five isn't", !new RivalView.Board(List.of(), 2, 5, 3, 14).rivalsWon());
        check("the old board needs every rival", !new RivalView.Board(List.of(), 2, 3, 14).rivalsWon() && new RivalView.Board(List.of(), 3, 3, 14).rivalsWon());
        java.util.Set<Integer> sectors = new java.util.HashSet<>();
        for (int i = 0; i < 5; i++) {
            var spot = RivalRules.campSpot(C, i, 0, 0, new java.util.Random(1));
            sectors.add((int) Math.floor((Math.atan2(spot.z(), spot.x()) + Math.PI) / (Math.PI * 2 / 5)) % 5);
        }
        check("five camps spread round the Totem (" + sectors.size() + " sectors)", sectors.size() >= 4);
        check("a short size list repeats its last", RivalRules.size(new RivalsConfig(4, List.of(5), 8, 10, 20), 3) == 5);
        check("bad config is cleaned", new RivalsConfig(-1, null, 0, 50, 10).maxDistance() == 50);
    }

    static void placement() {
        Random rng = new Random(7);
        boolean allIn = true;
        for (int i = 0; i < 200; i++) {
            var s = RivalRules.campSpot(C, i % 3, 1000, -500, rng);
            allIn &= RivalRules.inRing(C, 1000, -500, s.x(), s.z());
        }
        check("camps land 150 to 400 blocks away", allIn);
        check("a spot at 100 is too close", !RivalRules.inRing(C, 0, 0, 100, 0));
        check("three gifts in a row count", RivalRules.giftTaken(2, 0) == RivalRules.GiftTaken.COUNTS
                && RivalRules.giftTaken(RivalRules.GIFTS_IN_A_ROW, 0) == RivalRules.GiftTaken.TOO_MANY);
        check("gifts alone stop short of an alliance", RivalRules.GIFT_METER_CAP < dev.primordia.core.faction.RelationRules.ALLY_MIN
                && RivalRules.giftTaken(0, RivalRules.GIFT_METER_CAP) == RivalRules.GiftTaken.CAPPED
                && RivalRules.giftMeter(RivalRules.GIFT_METER_CAP - 1, 4) == 1 && RivalRules.giftMeter(80, 4) == 0);
        boolean edges = true;
        for (int i = 0; i < 3600; i++) {
            double a = i * Math.PI / 1800;
            var near = RivalRules.ringPoint(C, 7, -3, a, C.minDistance());
            var far = RivalRules.ringPoint(C, 7, -3, a, C.maxDistance());
            edges &= Math.hypot(near.x() - 7, near.z() + 3) >= C.minDistance() && Math.hypot(far.x() - 7, far.z() + 3) <= C.maxDistance();
        }
        check("spots at the ring's edges never round outside it", edges);
        boolean sized = true;
        for (int i = 0; i < 100; i++) { int n = RivalRules.raidSize(10, rng); sized &= n >= 4 && n <= 6; }
        check("raids of 4 to 6", sized);
        check("raid never bigger than the rival", RivalRules.raidSize(3, rng) == 3);
    }

    static void mood() {
        Set<Mood> starts = new HashSet<>();
        Set<RivalPersonality.Trait> hidden = new HashSet<>();
        for (long seed = 0; seed < 200; seed++) {
            starts.add(RivalRules.mood(RivalPersonality.of(Diet.OMNIVORE, seed).startMeter(seed)));
            hidden.add(RivalPersonality.of(Diet.OMNIVORE, seed).hidden());
        }
        check("past the fifth, starting moods are rolled, all three seen", starts.size() == 3);
        check("every hidden trait turns up", hidden.size() == 4);
        check("fixed trait comes from diet", RivalPersonality.of(Diet.CARNIVORE, 1).fixed() == RivalPersonality.Trait.PROUD
                && RivalPersonality.of(Diet.HERBIVORE, 1).fixed() == RivalPersonality.Trait.CAUTIOUS);
        check("same seed, same personality", RivalPersonality.of(Diet.NONE, 9).equals(RivalPersonality.of(Diet.NONE, 9)));
        var warlike = new RivalPersonality(RivalPersonality.Trait.AUSTERE, RivalPersonality.Trait.WARLIKE);
        check("warlike raids twice as often and starts colder", warlike.raidChanceScale() == 2.0
                && warlike.startMeter(5) < new RivalPersonality(RivalPersonality.Trait.AUSTERE, RivalPersonality.Trait.GREEDY).startMeter(5));
        check("forgiving halves attack stings", new RivalPersonality(RivalPersonality.Trait.AUSTERE, RivalPersonality.Trait.FORGIVING).attack(-24) == -12);
        check("stubborn halves gifts, curious adds", new RivalPersonality(RivalPersonality.Trait.AUSTERE, RivalPersonality.Trait.STUBBORN).giftGoodwill() == 5
                && new RivalPersonality(RivalPersonality.Trait.CURIOUS, RivalPersonality.Trait.GREEDY).giftGoodwill() == 15);
        RivalTribe fresh = rival(Diet.HERBIVORE);
        check("hidden trait unknown until dealt with", RivalView.of(fresh, 0).hidden().isEmpty()
                && RivalView.of(fresh.gift(0).rival(), 0).hidden().isPresent());
        check("friendly from 10", RivalRules.mood(10) == Mood.FRIENDLY && RivalRules.mood(9) == Mood.WARY);
        firstFive();
        check("only hostile rivals raid", RivalRules.raids(-60) && !RivalRules.raids(-20) && !RivalRules.raids(30));
    }

    /** A tribe's five rivals start as Spore's do: the first neutral, the last hostile, one more hostile between them. */
    static void firstFive() {
        Random rng = new Random(11);
        boolean shape = true, stable = true;
        Set<Integer> angry = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            UUID tribe = new UUID(rng.nextLong(), rng.nextLong());
            int hostile = 0;
            for (int k = 0; k < 5; k++) {
                long seed = rng.nextLong();
                Diet diet = Diet.values()[rng.nextInt(Diet.values().length)];
                int m = RivalPersonality.of(diet, seed).startMeter(k, tribe, seed);
                stable &= m == RivalPersonality.of(diet, seed).startMeter(k, tribe, seed);
                Mood mood = RivalRules.mood(m);
                shape &= mood != Mood.FRIENDLY && (k != 0 || mood == Mood.WARY) && (k != 4 || mood == Mood.HOSTILE);
                if (mood == Mood.HOSTILE) { hostile++; if (k < 4) angry.add(k); }
            }
            shape &= hostile == 1 || hostile == 2;
        }
        check("five rivals: the first never hostile, the last always, at most one more, whatever their traits", shape);
        check("only the fourth is hostile for some tribes and wary for others", angry.equals(Set.of(3)));
        check("and never changes for one tribe", stable);
        var plain = new RivalPersonality(RivalPersonality.Trait.AUSTERE, RivalPersonality.Trait.GREEDY);
        check("the numbers: 0, -30 and -60", plain.startMeter(0, new UUID(1, 2), 5) == 0 && plain.startMeter(4, new UUID(1, 2), 5) == -60
                && java.util.stream.IntStream.of(1, 2, 3).map(k -> plain.startMeter(k, new UUID(1, 2), 5)).allMatch(m -> m == -30 || m == -60) && plain.startMeter(1, new UUID(1, 2), 5) == -30);
        check("a sixth rolls as before", plain.startMeter(5, new UUID(1, 2), 5) == plain.startMeter(5));
    }

    /** Music wants food first, and a rival joins only once it is friendly. */
    static void foodThenMusic() {
        check("a friendly rival listens unfed", RivalRules.listens(Mood.FRIENDLY, false) && RivalRules.listens(Mood.FRIENDLY, true));
        check("so does a wary one, and a hostile one only when fed today", RivalRules.listens(Mood.WARY, false) && !RivalRules.listens(Mood.HOSTILE, false)
                && RivalRules.listens(Mood.HOSTILE, true));
    }

    private static RivalTribe kind(int index) { return kind(index, Diet.OMNIVORE, "minecraft:overworld"); }

    private static RivalTribe kind(int index, Diet diet, String dim) {
        return RivalTribe.appear(new UUID(5, index), new UUID(7, 7), index, "R", 3, new UUID(1, 1), diet, 0, new Tribe.Totem(dim, 0, 64, 0), 8);
    }

    /** The one meter (RivalWants): what each deed is worth, the five wants, and joining at 90. */
    static void meetings() {
        check("a song alone, with a band and with a full one", RivalWants.song(0, false) == 12 && RivalWants.song(1, false) == 20 && RivalWants.song(2, false) == 20 && RivalWants.song(3, false) == 30 && RivalWants.song(9, false) == 30);
        check("a third of it after the first in a row", RivalWants.song(0, true) == 4 && RivalWants.song(2, true) == 7 && RivalWants.song(3, true) == 10);
        RivalTribe r = kind(0);
        var one = r.trialPassed(0, 4, 3);
        check("the full worth comes back the next day", one.meterDelta() == 30 && one.rival().trialPassed(0, 4, 3).meterDelta() == 10 && one.rival().trialPassed(0, 5, 3).meterDelta() == 30);
        check("a proud temper takes a little more from a song", kind(0, Diet.CARNIVORE, "minecraft:overworld").trialPassed(0, 1, 0).meterDelta() == 14);
        var proud = kind(0, Diet.CARNIVORE, "minecraft:overworld");
        for (int i = 0; i < 3; i++) proud = proud.trialPassed(0, 4, 3).rival();
        check("nothing is nothing to a proud temper too", proud.trialPassed(0, 4, 3).meterDelta() == 0);
        RivalTribe fan = kind(1);
        int warmed = 0;
        for (int i = 0; i < 10; i++) {
            var again = fan.trialPassed(0, 4, 3);
            warmed += again.meterDelta();
            fan = again.rival();
            check("three good songs in a row, then it has heard enough: " + i, fan.heardEnough(4) == i >= 2);
        }
        check("ten full songs in a row warm it no more than three do: " + warmed, warmed == kind(1).personality().songMeter(30) + 2 * kind(1).personality().songMeter(10) && warmed < RivalWants.JOIN);
        check("and it listens again the next day, at full worth", !fan.heardEnough(5) && fan.trialPassed(0, 5, 3).meterDelta() == kind(1).personality().songMeter(30));
        RivalTribe bitten = fan.gift(4).rival();
        check("a bite of food and it listens again at once, at full worth", !bitten.heardEnough(4) && bitten.trialPassed(0, 4, 3).meterDelta() == kind(1).personality().songMeter(30));
        RivalTribe full = r.gift(4).rival().gift(4).rival().gift(4).rival();
        check("three gifts in a row, and a song or a new day makes room for more", full.giftsLeft(4) == 0 && full.trialPassed(0, 4, 0).rival().giftsLeft(4) == 3 && full.giftsLeft(5) == 3);
        check("a deal refreshes nothing", full.deliver(4, 0, true).rival().giftsLeft(4) == 0 && fan.deliver(4, 0, true).rival().heardEnough(4));
        RivalTribe musical = kind(2);
        for (int i = 0; i < 3; i++) musical = musical.trialPassed(0, 4, 3).rival();
        check("a Musical one hears more until its want is met, for that alone", !musical.heardEnough(4) && musical.trialPassed(0, 4, 3).meterDelta() == 0
                && musical.wantMet(4).meterDelta() == 50 && musical.wantMet(4).rival().heardEnough(4));
        // the five wants, by place
        check("five places, five wants", java.util.stream.IntStream.range(0, 5).mapToObj(k -> kind(k).kind()).toList().equals(List.of(RivalKind.values())));
        check("no raid comes out of the Nether, so none is wanted there", kind(4, Diet.OMNIVORE, NetherCampRules.NETHER).kind() == RivalKind.HUNGRY);
        for (int k = 0; k < 5; k++) {
            var met = kind(k).wantMet(9);
            check("a want is worth 50 once, nothing more at once and 15 on a later day: " + k, met.meterDelta() == 50 && met.rival().wantMet(9).meterDelta() == 0
                    && met.rival().wantMet(9).rival() == met.rival() && met.rival().wantMet(10).meterDelta() == 15 && met.rival().wantMet(10).rival().wantMet(11).meterDelta() == 15);
        }
        for (int k = 0; k < 5; k++) {
            RivalTribe met = kind(k).wantMet(9).rival(), fed = met.gift(9).rival(), sung = met.trialPassed(0, 9, 3).rival();
            boolean music = met.kind() == RivalKind.MUSICAL;
            check("a want counts again the same day after a song, and a Musical one's after a gift: " + k, sung.wantMet(9).meterDelta() == (music ? 0 : 15) && fed.wantMet(9).meterDelta() == (music ? 15 : 0));
            check("and once only for each: " + k, (music ? fed : sung).wantMet(9).rival().wantMet(9).meterDelta() == 0);
        }
        // Food alone, however much and in whatever order, never wins anybody.
        for (int k = 0; k < 5; k++) {
            RivalTribe eats = kind(k);
            int fat = 0;
            for (int i = 0; i < 60; i++) {
                if (eats.giftsLeft(3) > 0) { fat += RivalRules.giftMeter(fat, RivalRules.METER_GIFT); eats = eats.gift(3).rival(); }
                var l = eats.wantLoad(3);
                fat += l.meterDelta();
                eats = l.rival();
            }
            check("food alone wins nobody: " + k + " " + fat, fat < RivalWants.JOIN);
        }
        // Nor does losing.
        RivalTribe loser = kind(1);
        int pity = 0;
        for (int i = 0; i < 20; i++) { var l = loser.championWon(3); pity += l.meterDelta(); loser = l.rival().gift(3).rival(); }
        check("losing on purpose warms it once a day: " + pity, pity == RivalWants.GOOD_FIGHT);
        var load = r.wantLoad(2);
        check("the Hungry one wants two loads, the same day or not", load.meterDelta() == 0 && load.rival().wantLoad(2).meterDelta() == 50 && load.rival().wantLoad(3).meterDelta() == 50);
        check("and one is enough after that", load.rival().wantLoad(2).rival().wantLoad(3).meterDelta() == 15);
        check("nobody else counts loads", kind(1).wantLoad(2).rival().meeting().loads() == 0);
        for (Diet d : Diet.values()) check("it asks for food, unless it trades none: " + d, d == Diet.NONE || RivalRules.isFood(kind(0, d, "minecraft:overworld").wantAsk()));
        var lost = kind(1).championWon(6);
        check("a lost bout is worth 10 once a day, and can be fought again at once", lost.meterDelta() == 10 && lost.rival().fights(6) && lost.rival().championWon(7).meterDelta() == 10 && lost.rival().championWon(6).meterDelta() == 0);
        check("a won one is the want", kind(1).fights(6) && !kind(1).wantMet(6).rival().fights(6) && !kind(0).fights(6));
        check("an untrained kin has less than the champion, a trained one with its weapon more", 1 + TribeCombatRules.kinShareDelta(TribeUpgrades.State.NONE) < RivalWants.CHAMPION_ATTACK
                && 1 + TribeCombatRules.kinShareDelta(TribeUpgrades.State.NONE.trainKin()) + TribeCombatRules.attackDelta("hunter", 1.2, java.util.Optional.of(Weapon.CLUB)) > RivalWants.CHAMPION_ATTACK);
        check("flawless is a full band and no note missed", RivalWants.flawless(3, 0) && !RivalWants.flawless(3, 1) && !RivalWants.flawless(2, 0));
        check("on points the kin needs more health left", RivalWants.onPoints(.6, .5) && !RivalWants.onPoints(.5, .5));
        // joining
        check("it offers at 90, not at 89, and nothing is won by itself", !r.offers(89) && r.offers(90) && !r.join(89).won() && r.join(90).won());
        check("it joins once", !r.join(90).rival().join(100).won() && !r.join(90).rival().offers(100));
        check("by music after songs or a want, by trade after a pact or loads alone", one.rival().join(90).rival().wonBy().orElseThrow() == Route.TRIALS && r.join(90).rival().wonBy().orElseThrow() == Route.TRIALS
                && r.deliver(1, 0, true).rival().join(90).rival().wonBy().orElseThrow() == Route.TRADE && one.rival().deliver(1, 0, true).rival().join(90).rival().wonBy().orElseThrow() == Route.TRIALS);
        check("a win is heard of by the others", RivalWants.WORD_SPREADS == 10 && RivalWants.RIPPLES <= 30);
        // older saves
        check("old songs and route points are worth their share of the way", RivalWants.cameTo(0, 0) == 0 && RivalWants.cameTo(1, 0) == 30 && RivalWants.cameTo(3, 2) == 90
                && RivalWants.cameTo(9, 0) == 90 && RivalWants.cameTo(0, 12) == 60 && RivalWants.cameTo(1, 12) == 60 && RivalWants.cameTo(-1, -5) == 0);
        // trails
        check("two visits show a trail", !r.visited().hasTrail() && r.visited().visited().hasTrail());
        check("a trail runs between the camps, a few blocks wide", RivalWants.onTrail(0, 0, 200, 0, 100, 3) && !RivalWants.onTrail(0, 0, 200, 0, 100, 5) && !RivalWants.onTrail(0, 0, 200, 0, 205, 0) && !RivalWants.onTrail(0, 0, 0, 0, 0, 0));
        boolean inside = true;
        for (long seed = 0; seed < 50; seed++) {
            var path = new dev.primordia.core.ground.Trail(0, 0, 200, 0, seed);
            for (double x = 1; x < 199; x += 0.5) for (double z = -8; z <= 8; z += 0.5) if (path.wear(x, z) >= 0.35) inside &= RivalWants.onTrail(0, 0, 200, 0, x, z);
        }
        check("the path that shows never leaves the ground that is faster", inside);
        for (int k = 0; k < 5; k++) check("each says what it wants, and what else to do once it has it", !RivalWants.words(kind(k), 3).isEmpty() && RivalWants.words(kind(k).wantMet(3).rival(), 3).contains("play for them"));
        check("what is left of the loads is counted down", RivalWants.words(r, 2).contains("32") && RivalWants.words(load.rival(), 2).contains("16"));
        pacing();
    }

    /** What a good player gets out of each visit, one a day to each camp: how many visits win a rival. */
    static int visits(int k, int start, int won) {
        RivalTribe r = kind(k);
        int meter = start + won * RivalWants.WORD_SPREADS;
        for (int day = 1; day < 20; day++) {
            var want = r.wantMet(day);
            r = want.rival();
            meter += want.meterDelta();
            for (int g = 0; g < RivalRules.GIFTS_IN_A_ROW; g++) meter += RivalRules.giftMeter(meter, RivalRules.METER_GIFT);
            var song = r.trialPassed(0, day, 3);
            r = song.rival();
            meter += song.meterDelta();
            if (r.offers(meter)) return day;
        }
        return 99;
    }

    static void pacing() {
        int[] start = {0, -30, -30, -60, -60};
        int total = 0;
        for (int k = 0; k < 5; k++) {
            int n = visits(k, start[k], k);
            total += n;
            check("rival " + (k + 1) + " takes one or two good visits, or a third for the coldest: " + n, n >= 1 && n <= 3);
        }
        TribePaceSim.Run pace = TribePaceSim.middle(1001);
        System.out.printf("Tribe pace by peace (estimate): first rival %.0f min, all five %.0f min, longest walk %.0f s, %.0f min walked in %d trips%n",
                pace.first(), pace.all(), pace.longestWalk(), pace.walked(), pace.trips());
        check("the first rival joins early and the last not before an hour and a half " + pace, pace.first() <= 30 && pace.all() >= 80 && pace.all() <= 140);
        check("no walk to a rival is much over a minute and a half " + pace, pace.longestWalk() <= 95);
        check("about nine visits in all, where three songs at each camp took fifteen: " + total, total >= 7 && total <= 11);
    }

    static void raidRoute() {
        RivalTribe r = rival(Diet.CARNIVORE);
        var g = r.guardDefeated();
        check("a guard down lowers members and the relation", g.rival().members() == 5 && g.meterDelta() < 0);
        var c = g.rival().chiefDefeated(1000);
        check("chief down alone doesn't win", !c.won() && !c.rival().chiefHome(1000));
        RivalTribe back = c.rival().tick(1000 + RivalRules.CHIEF_RETURN_TICKS);
        check("chief returns while the Totem stands", back.chiefHome(1000 + RivalRules.CHIEF_RETURN_TICKS) && back.chiefDownUntil() == 0);
        var t = back.totemBroken(5000);
        check("Totem broken with the chief home doesn't win", !t.won() && !t.rival().totemStanding());
        check("a chief that came back no longer counts as beaten", back.raidSteps() == 0 && t.rival().raidSteps() == 1
                && c.rival().raidSteps() == 1);
        check("a guard costs 10, a theft 15", rival(Diet.CARNIVORE).guardDefeated().meterDelta() == -10 && rival(Diet.CARNIVORE).stealFood().meterDelta() == -15);
        var w = t.rival().chiefDefeated(6000);
        check("Totem gone and chief down wins by raid", w.won() && w.rival().wonBy().orElseThrow() == Route.RAID && w.dna() == 150);
        check("chief doesn't return without a Totem", !w.rival().tick(999_999).chiefHome(999_999));
        check("survivors join up to the room", w.rival().survivorsJoining(3) == 3 && w.rival().survivorsJoining(99) == 5);
        RivalTribe un = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 1, "x", 1, UUID.randomUUID(), Diet.NONE, 0,
                new Tribe.Totem("d", 5, RivalTribe.UNPLACED, 5), 8);
        check("a camp is unplaced until built", !un.placed() && un.placedAt(70).placed() && un.placedAt(70).camp().y() == 70);
        var ring = new RivalsConfig(5, java.util.List.of(6), 1, 150, 400);
        var spots = RivalRules.round(ring, 0, 0, 300, 0);
        check("a camp looks right round its own ring first, then the rest of it, then further out", spots.stream().limit(35).allMatch(s -> Math.abs(Math.hypot(s.x(), s.z()) - 300) < 2)
                && spots.stream().limit(35).anyMatch(s -> s.x() < -295) && spots.stream().anyMatch(s -> Math.hypot(s.x(), s.z()) < 160) && Math.hypot(spots.get(spots.size() - 1).x(), spots.get(spots.size() - 1).z()) > 790);
        check("and at no spot twice", spots.size() == new java.util.HashSet<>(spots).size());
        check("a won rival ignores more blows", w.rival().guardDefeated().rival() == w.rival());
        var order = rival(Diet.CARNIVORE).chiefDefeated(10).rival().totemBroken(20);
        check("chief first, then Totem, also wins", order.won());
        var steal = rival(Diet.HERBIVORE).stealFood();
        check("stealing takes from their store", steal.taken() == RivalRules.STEAL_FOOD && steal.rival().food() == RivalRules.REGROW_FOOD - RivalRules.STEAL_FOOD);
        check("a grab from their barrels is theft, scaled to the haul", RivalRules.storeTheftMeter(0) == 0
                && RivalRules.storeTheftMeter(1) == RivalRules.STORE_THEFT_MIN && RivalRules.storeTheftMeter(4) == -7
                && RivalRules.storeTheftMeter(RivalRules.STORE_FULL_THEFT) == RivalRules.METER_THEFT
                && RivalRules.storeTheftMeter(64) == RivalRules.METER_THEFT);
    }

    static void tradeRoute() {
        check("trade needs a Larder and a Trader", RivalTribe.canTrade(1, 1) && !RivalTribe.canTrade(0, 2) && !RivalTribe.canTrade(1, 0));
        RivalTribe r = rival(Diet.OMNIVORE);
        var d = r.deliver(1, 1000);
        check("a delivery counts and raises the relation", d.rival().trade().deliveries() == 1 && d.meterDelta() > 0);
        check("a second delivery within 5 minutes doesn't count", d.rival().deliver(1, 1000 + RivalRules.DELIVERY_GAP_TICKS - 1).rival() == d.rival());
        check("one 5 minutes later does", d.rival().deliver(1, 1000 + RivalRules.DELIVERY_GAP_TICKS).rival().trade().deliveries() == 2);
        check("the gap shows how long is left", d.rival().trade().waitTicks(1000 + 100) == RivalRules.DELIVERY_GAP_TICKS - 100);
        RivalTribe x = r;
        for (int i = 0; i < 20; i++) x = x.deliver(0, i * RivalRules.DELIVERY_GAP_TICKS).rival();
        check("Traders' runs go on counting, and win nothing", x.trade().deliveries() == 20 && !x.won());
        check("but alone they warm a rival no further than gifts do", RivalRules.giftMeter(52, 6) == 3 && RivalRules.giftMeter(55, 6) == 0 && RivalRules.giftMeter(80, 6) == 0);
        RivalTribe hand = r;
        for (int i = 0; i < 9 && !hand.pactReady(); i++) hand = hand.deliver(0, 1000, true).rival();
        check("a deal or two and the chief talks of a pact", hand.pactReady() && !hand.won() && !r.pactReady() && hand.trade().deal() <= 2);
        check("no other deal is open while the pact waits, but Traders still come", hand.deliver(0, 1000, true).rival() == hand
                && hand.tradeDayEnd(9).rival() == hand && hand.deliver(0, 1000).meterDelta() > 0);
        var sealed = hand.sealPact();
        check("the pact is worth 30, once, and deals go on after it", !sealed.won() && sealed.meterDelta() == 30 && !sealed.rival().pactReady()
                && sealed.rival().sealPact().rival() == sealed.rival() && sealed.rival().deliver(0, 1000, true).meterDelta() > 0);
        check("no pact before that", r.sealPact().rival() == r);
        x = sealed.rival().join(90).rival();
        check("a Trader still waits after a hand load", !d.rival().deliver(1, 1000, true).rival().trade().ready(1001));
        check("a hand load is a real errand", RivalRules.handLoad(RivalRules.Ask.WOOD) == 16 && RivalRules.handLoad(RivalRules.Ask.WATER) >= 1);
        check("a won route adds 15 food a day", x.routeFoodPerDay() == 15 && r.routeFoodPerDay() == 0);
        tradeDeals();
        pact();
    }

    static void tradeDeals() {
        Set<RivalRules.Ask> seen = new HashSet<>();
        boolean herbOk = true, neverTwice = true, sized = true;
        Set<TradeDeals.Kind> kinds = new HashSet<>();
        for (long seed = 0; seed < 8; seed++) {
            TradeDeals.Deal prev = null;
            for (int n = 0; n < 12; n++) {
                TradeDeals.Deal d = TradeDeals.deal(Diet.HERBIVORE, false, seed, n, 10);
                seen.add(d.ask());
                kinds.add(d.kind());
                herbOk &= d.ask() != RivalRules.Ask.MEAT;
                if (prev != null) neverTwice &= prev.ask() != d.ask();
                sized &= d.items() == RivalRules.handLoad(d.ask()) * d.kind().loads && d.lastDay() == 10 + d.kind().days;
                prev = d;
            }
            check("the first deal is a plain load", TradeDeals.deal(Diet.OMNIVORE, false, seed, 0, 0).kind() == TradeDeals.Kind.LOAD);
        }
        check("deals ask for many goods", seen.size() > 3);
        check("herbivores never ask for meat", herbOk);
        check("a deal never wants what the last one did", neverTwice);
        check("a deal's size and deadline follow its kind", sized && kinds.size() == 3);
        check("a big order pays more per load, a rush more for one", TradeDeals.Kind.BIG.worth > 2 * TradeDeals.Kind.LOAD.worth
                && TradeDeals.Kind.RUSH.worth > TradeDeals.Kind.LOAD.worth && TradeDeals.Kind.RUSH.days == 1);
        check("Nether rivals deal in Nether asks", TradeDeals.deal(Diet.HERBIVORE, true, 3, 0, 0).ask() != RivalRules.Ask.STONE);

        RivalTribe r = rival(Diet.OMNIVORE);
        TradeDeals.Deal first = r.dealOn(4);
        check("an unposted deal opens on the day it is looked at", first.lastDay() == 4 + first.kind().days && r.askToday(4) == first.ask());
        RivalTribe posted = r.tradeDayEnd(4).rival();
        check("dusk posts it", posted.trade().dealDay() == 4 && posted.dealOn(9).lastDay() == first.lastDay());
        var filled = posted.deliver(5, 0, true);
        check("a plain load warms as a Trader's run does, a rush and a big order by their worth", r.dealMeter(new TradeDeals.Deal(RivalRules.Ask.WOOD, TradeDeals.Kind.LOAD, 16, 2, 9)) == r.personality().deliveryMeter()
                && r.dealMeter(new TradeDeals.Deal(RivalRules.Ask.WOOD, TradeDeals.Kind.RUSH, 16, 3, 9)) == r.personality().deliveryMeter() * 3 / 2 && r.dealMeter(new TradeDeals.Deal(RivalRules.Ask.WOOD, TradeDeals.Kind.BIG, 32, 5, 9)) == r.personality().deliveryMeter() * 5 / 2);
        check("filling it counts its worth and posts the next", filled.rival().trade().deliveries() == first.worth()
                && filled.rival().trade().deal() == 1 && filled.rival().trade().dealDay() == 5 && filled.meterDelta() > 0);
        RivalTribe started = filled.rival();
        long last = started.dealOn(5).lastDay();
        check("an open deal doesn't lapse", started.tradeDayEnd(last - 1).rival().trade().deal() == 1 || started.dealOn(5).kind().days == 1);
        var lapse = started.tradeDayEnd(last);
        check("a lapsed deal costs nothing and posts the next for tomorrow", lapse.rival().trade().deliveries() == first.worth()
                && lapse.rival().trade().deal() == 2 && lapse.rival().trade().dealDay() == last + 1 && lapse.meterDelta() == 0
                && lapse.rival().trade().missedInARow() == 1);
        RivalTribe unstarted = posted.tradeDayEnd(first.lastDay()).rival();
        check("an unstarted route's deal lapses for free", unstarted.trade().deliveries() == 0 && unstarted.trade().deal() == 1);
    }

    static void pact() {
        RivalPersonality plain = new RivalPersonality(RivalPersonality.Trait.CAUTIOUS, RivalPersonality.Trait.WARLIKE);
        RivalPersonality greedy = new RivalPersonality(RivalPersonality.Trait.CAUTIOUS, RivalPersonality.Trait.GREEDY);
        check("the chief asks 3 loads, 2 when warm, 4 when wary", PactRules.asking(20, plain) == 3 && PactRules.asking(PactRules.WARM_METER, plain) == 2
                && PactRules.asking(0, plain) == 4);
        check("a greedy chief asks a load more", PactRules.asking(20, greedy) == 4);
        check("its lowest is a load under, two when warm, never under 1", PactRules.lowest(20, plain) == 2
                && PactRules.lowest(PactRules.WARM_METER, plain) == 1 && PactRules.lowest(80, plain) >= 1);
        RivalPersonality stubborn = new RivalPersonality(RivalPersonality.Trait.CAUTIOUS, RivalPersonality.Trait.STUBBORN);
        RivalPersonality forgiving = new RivalPersonality(RivalPersonality.Trait.CAUTIOUS, RivalPersonality.Trait.FORGIVING);
        check("a stubborn chief won't move until warm, a forgiving one gives more", PactRules.lowest(20, stubborn) == PactRules.asking(20, stubborn)
                && PactRules.lowest(PactRules.WARM_METER, stubborn) == 1 && PactRules.lowest(20, forgiving) == 1);
        var held = PactRules.reply(2, 3, 3, 3);
        check("a chief that won't move repeats its price", held.answer() == PactRules.Answer.COUNTER && held.counter() == 3 && held.triesLeft() == 2);
        var agreed = PactRules.reply(2, 3, 2, 3);
        check("an offer at its lowest is agreed", agreed.answer() == PactRules.Answer.AGREED && agreed.counter() == 2 && agreed.triesLeft() == 3);
        check("an offer over the asking price pays only the asking price", PactRules.reply(9, 3, 2, 3).counter() == 3);
        var low = PactRules.reply(1, 4, 3, 3);
        check("a low offer costs a try and meets it halfway", low.answer() == PactRules.Answer.COUNTER && low.counter() == 3 && low.triesLeft() == 2);
        check("the last try ends the talk", PactRules.reply(0, 4, 3, 1).answer() == PactRules.Answer.ENDS_TALK
                && PactRules.reply(9, 4, 3, 0).answer() == PactRules.Answer.ENDS_TALK);
    }

    static void trialsRoute() {
        RivalTribe r = rival(Diet.CARNIVORE);
        check("a new rival's trial is open", r.trialOpen(0));
        var p = r.trialPassed(0, 1, 0);
        check("a performance raises the relation", p.rival().trials().passed() == 1 && p.meterDelta() > 0);
        check("the next performance is open at once", p.rival().trialOpen(0));
        var f = p.rival().trialFailed(100);
        check("a failed one needs no wait", f.rival().trialOpen(100) && f.rival().trials().passed() == 1);
        check("nor does a rest from an older save hold it", new RivalTribe(r.id(), r.tribe(), 0, "R", 1, r.species(), r.diet(), 0, r.camp(), 6, 6, 40, true, 0, 0, null, null,
                new RivalTribe.Trials(1, 99_999), java.util.Optional.empty()).trialOpen(0));
        var w = p.rival().join(90);
        check("friends made by music bring food, others don't", w.rival().friendGiftFood() == RivalRules.FRIEND_GIFT_FOOD && r.friendGiftFood() == 0
                && RivalRules.FRIEND_GIFT_FOOD < RivalRules.ROUTE_FOOD_PER_DAY);
        var down = r.chiefDefeated(100).rival();
        check("no trial while the chief is down", !down.trialOpen(200));
        foodThenMusic();
        meetings();
        music();
    }

    /** Befriending by music (MusicRules): what a rival wants to hear, its calls, and how a performance ends. */
    static void music() {
        check("a small tribe wants the drum, a big one all three", MusicRules.wanted(6).equals(List.of(Instrument.DRUM))
                && MusicRules.wanted(8).equals(List.of(Instrument.DRUM, Instrument.FLUTE)) && MusicRules.wanted(12).size() == 3);
        check("the built-in rivals cover one, two and three kinds", RivalsConfig.DEFAULT.sizes().stream().map(MusicRules::kinds)
                .collect(java.util.stream.Collectors.toSet()).equals(Set.of(1, 2, 3)));
        check("what the chief still lacks", MusicRules.missing(MusicRules.wanted(12), List.of(Instrument.DRUM)).equals(List.of(Instrument.FLUTE, Instrument.HORN))
                && MusicRules.missing(MusicRules.wanted(6), List.of(Instrument.DRUM, Instrument.HORN)).isEmpty());
        for (long seed = 0; seed < 20; seed++)
            for (int size : new int[]{6, 8, 12}) {
                List<Instrument> calls = MusicRules.calls(MusicRules.wanted(size), seed, (int) (seed % 3));
                check("a performance has " + MusicRules.CALLS + " calls, each wanted kind at least once (" + size + ", " + seed + ")",
                        calls.size() == MusicRules.CALLS && new HashSet<>(calls).equals(new HashSet<>(MusicRules.wanted(size))));
                check("a retry is the same tune", calls.equals(MusicRules.calls(MusicRules.wanted(size), seed, (int) (seed % 3))));
            }
        RivalTribe r = rival(Diet.CARNIVORE);
        check("the rival's next calls are its own", r.nextCalls().equals(MusicRules.calls(r.wantedInstruments(), r.seed(), 0, r.personality().favourite())));
        var p = MusicRules.Performance.START;
        check("going until the last call", p.right().right().right().result() == MusicRules.Result.GOING);
        check("all right passes", p.right().right().right().right().result() == MusicRules.Result.PASSED);
        check("one miss is forgiven", p.miss().right().right().right().result() == MusicRules.Result.PASSED);
        check("two misses lose the audience at once", p.right().miss().miss().result() == MusicRules.Result.FAILED);
        check("kin playing along forgive one more miss", p.miss().miss().right().right().result(1) == MusicRules.Result.PASSED
                && p.miss().miss().miss().result(3) == MusicRules.Result.FAILED && MusicRules.missesAllowed(0) == MusicRules.MISSES_ALLOWED);
        check("the tribes left get tougher with each one won", RivalRules.tougher(0) == 0 && Math.abs(RivalRules.tougher(3) - 0.30) < 1e-9
                && RivalRules.extraRaiders(1) == 0 && RivalRules.extraRaiders(4) == 2);
        check("more raiders, never more than the rival has", RivalRules.raidSize(12, new Random(1), 4) == RivalRules.raidSize(12, new Random(1)) + 2
                && RivalRules.raidSize(4, new Random(1), 4) == 4);
        check("raiders carry fire from the second win", !RivalRules.torches(1) && RivalRules.torches(RivalRules.TORCH_WINS)
                && RivalRules.TORCH_SHARE > 0.25);
        check("instruments read as a list", MusicRules.words(MusicRules.wanted(12)).equals("the Hide Drum, the Reed Flute and the Tusk Horn")
                && MusicRules.words(MusicRules.wanted(8)).equals("the Hide Drum and the Reed Flute"));
    }

    static void giftsAndRegrowth() {
        RivalTribe r = rival(Diet.HERBIVORE);
        var g = r.gift(0).rival().gift(0);
        check("gifts bank goodwill", g.rival().goodwill() == 20 && g.meterDelta() > 0);
        check("goodwill is capped", r.gift(0).rival().gift(0).rival().gift(0).rival().gift(0).rival().gift(0).rival().goodwill() == RivalRules.GOODWILL_MAX);
        check("goodwill fades each dusk", g.rival().dusk().goodwill() == 15 && RivalRules.fade(1) == 0);
        var two = g.rival().guardDefeated();
        check("goodwill helps a raid once", two.rival().members() == 4 && two.rival().goodwill() == 0);
        RivalTribe hurt = r.guardDefeated().rival().guardDefeated().rival();
        check("regrows one member from food at dusk", hurt.dusk().members() == 5 && hurt.dusk().food() == 0);
        check("no regrowth without food", hurt.stealFood().rival().dusk().members() == 4);
        check("never above starting size", r.gather(500).dusk().members() == 6);
    }

    /** A rival won by trade: its deals filled until the pact opens, and the pact sealed. */
    static RivalTribe tradeWon(RivalTribe r) {
        for (int d = 0; d < 9 && !r.pactReady(); d++) r = r.deliver(d, 0, true).rival();
        return r.sealPact().rival().join(90).rival();
    }

    static void sameDnaEveryRoute() {
        int raid = rival(Diet.OMNIVORE).chiefDefeated(1).rival().totemBroken(2).dna();
        int trade = rival(Diet.OMNIVORE).deliver(0, 0, true).rival().join(90).dna(), trials = rival(Diet.OMNIVORE).trialPassed(0, 1, 0).rival().join(90).dna();
        check("every route pays 150 DNA", raid == 150 && trade == 150 && trials == 150);
    }

    static void boardAndGoal() {
        List<RivalTribe> rivals = new ArrayList<>();
        rivals.add(rival(Diet.OMNIVORE).deliver(1, 0).rival().deliver(2, RivalRules.DELIVERY_GAP_TICKS).rival());
        var b = RivalView.board(rivals, List.of(-20), C, 14);
        RivalView v = b.rivals().get(0);
        check("a cold rival shows no way yet, only its mood", v.route().isEmpty() && v.progress() == 0 && v.mood() == Mood.WARY);
        RivalView warm = RivalView.of(rivals.get(0), 35);
        check("a warming one shows its meter out of 90", warm.route().orElseThrow() == Route.TRADE && warm.progress() == 35 && warm.target() == 90);
        RivalView raided = RivalView.of(rival(Diet.OMNIVORE).totemBroken(5).rival(), 35);
        check("a raid under way shows its steps", raided.route().orElseThrow() == Route.RAID && raided.progress() == 1 && raided.target() == 2);
        check("not ready with one rival out", !b.readyForTown() && b.won() == 0 && b.total() == 5 && b.needed() == 5);
        RivalTribe a = rival(Diet.OMNIVORE).chiefDefeated(1).rival().totemBroken(2).rival();
        RivalTribe tr = rival(Diet.OMNIVORE);
        tr = tr.trialPassed(0, 1, 0).rival().join(90).rival();
        RivalTribe td = rival(Diet.OMNIVORE);
        td = tradeWon(td);
        RivalsConfig three = new RivalsConfig(5, List.of(6, 8, 8, 10, 12), 1, 150, 400, 3);
        var small = RivalView.board(List.of(a, tr, td), List.of(-80, 40, 60), three, 13);
        check("three won (a pack asking for three of five) but never 14 members: not ready", small.rivalsWon() && !small.readyForTown());
        var done = RivalView.board(List.of(a, tr, td), List.of(-80, 40, 60), three, 14);
        check("three of five won and 14 reached: ready to found a town", done.readyForTown() && done.won() == 3);
        check("the built-in settings want all five", !RivalView.board(List.of(a, tr, td), List.of(-80, 40, 60), C, 14).rivalsWon());
        var rec = RivalView.routesRecord(List.of(a, tr, td));
        check("a Mender's Hut doubles the healer", dev.primordia.core.tribe.TribeCombatRules.healAmount(true) == 2 * dev.primordia.core.tribe.TribeCombatRules.healAmount(false));
        check("seven huts to plan, all but the Den optional extras, and six old racks and stands", dev.primordia.core.tribe.HutKind.values().length == 13
                && dev.primordia.core.tribe.HutKind.MENDER.limit() == 1 && dev.primordia.core.tribe.HutKind.DRUM_CIRCLE.styles().size() == 3);
        check("routes record counts each route", rec.get(Route.RAID) == 1 && rec.get(Route.TRIALS) == 1 && rec.get(Route.TRADE) == 1);
        check("bearing east is 90", Math.abs(dev.primordia.core.tribe.RivalRaidView.bearing(0, 0, 10, 0) - 90) < 0.01);
        check("bearing north is 0", Math.abs(dev.primordia.core.tribe.RivalRaidView.bearing(0, 0, 0, -10)) < 0.01);
        check("an untouched rival has no route", RivalView.of(rival(Diet.HERBIVORE), 0).route().isEmpty());
    }

    /** A raider killed at the player's camp costs the rival a member, and half the relation a guard at home does. */
    private static void raidersHeldLess() {
        var R = rival(Diet.OMNIVORE);
        check("a raider's death is held less than a guard's", R.raiderDefeated().rival().members() == R.guardDefeated().rival().members()
                && R.raiderDefeated().meterDelta() == R.personality().attack(-5) && R.raiderDefeated().meterDelta() > R.guardDefeated().meterDelta());
    }

    /** A wary rival's daytime thief (ThiefRules): who sends one, when, and once a day. */
    static void thieves() {
        var R = rival(Diet.OMNIVORE);
        java.util.function.IntPredicate steals = m -> dev.primordia.core.tribe.ThiefRules.steals(R, m);
        check("thief: from a rival between -49 and -20, not a neutral, friendly or hostile one", steals.test(-20) && steals.test(-49)
                && !steals.test(-19) && !steals.test(0) && !steals.test(40) && !steals.test(-50));
        RivalTribe nether = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 5, "n", 1, UUID.randomUUID(), Diet.NONE, 0,
                new Tribe.Totem(dev.primordia.core.tribe.NetherCampRules.NETHER, 0, 64, 0), 6);
        RivalTribe unplaced = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 1, "u", 1, UUID.randomUUID(), Diet.NONE, 0,
                new Tribe.Totem("d", 0, RivalTribe.UNPLACED, 0), 6);
        RivalTribe won = rival(Diet.OMNIVORE).chiefDefeated(1).rival().totemBroken(2).rival();
        check("thief: never from the Nether, an unbuilt or empty camp or a won rival", List.of(nether, unplaced, won, R.withMembers(0)).stream()
                .noneMatch(r -> dev.primordia.core.tribe.ThiefRules.steals(r, -30)));
        RivalTribe cold = rival(Diet.OMNIVORE), colder = rival(Diet.OMNIVORE), hostile = rival(Diet.OMNIVORE);
        check("thief: the coldest wary one sends it", dev.primordia.core.tribe.ThiefRules.sender(List.of(cold, colder, hostile),
                r -> r == cold ? -25 : r == colder ? -40 : -70).orElseThrow() == colder);
        check("thief: by day from 2,000 to 9,000", dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 2_000, true, 3, 5, 1)
                && !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 1_999, true, 3, 5, 1) && !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 9_000, true, 3, 5, 1));
        check("thief: one a day", !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 5_000, true, 3, 5, 2));
        check("thief: not with the chief away, a tribe of two or an empty store", !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 5_000, false, 3, 5, 1)
                && !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 5_000, true, 2, 5, 1) && !dev.primordia.core.tribe.ThiefRules.mayCome(48_000 + 5_000, true, 3, 0, 1));
        int days = 0;
        boolean same = true;
        UUID tribe = new UUID(12, 34);
        for (long d = 0; d < 2000; d++) {
            boolean r = dev.primordia.core.tribe.ThiefRules.rolls(tribe, d, 0.5);
            same &= r == dev.primordia.core.tribe.ThiefRules.rolls(tribe, d, 0.5);
            if (r) days++;
        }
        check("thief: half the days, the same all day (" + days + " of 2000)", same && days > 900 && days < 1100);
    }

    /** What a won rival hands over (RivalSpoils), and the server's raid setting. */
    static void spoils() {
        java.util.function.Predicate<dev.primordia.core.tribe.HutKind> all = k -> true;
        for (Diet d : Diet.values()) {
            Set<dev.primordia.core.tribe.HutKind> seen = new HashSet<>();
            for (long s = -20; s < 20; s++) seen.add(dev.primordia.core.tribe.RivalSpoils.hut(d, s, all).orElseThrow());
            check("spoils: a " + d + " rival has two to four huts to give, never a Den", seen.size() >= 2 && !seen.contains(dev.primordia.core.tribe.HutKind.DEN));
        }
        var first = dev.primordia.core.tribe.RivalSpoils.hut(Diet.CARNIVORE, 0, all).orElseThrow();
        check("spoils: one the tribe has no room for is skipped", first == dev.primordia.core.tribe.HutKind.ARMOURY
                && dev.primordia.core.tribe.RivalSpoils.hut(Diet.CARNIVORE, 0, k -> k != first).orElseThrow() == dev.primordia.core.tribe.HutKind.WATCH_POST);
        check("spoils: with its own all built, any other but the Den", dev.primordia.core.tribe.RivalSpoils.hut(Diet.NONE, 0,
                k -> k == dev.primordia.core.tribe.HutKind.DEN || k == dev.primordia.core.tribe.HutKind.SMOKE_RACK).orElseThrow() == dev.primordia.core.tribe.HutKind.SMOKE_RACK);
        check("spoils: nothing left but Dens is food", dev.primordia.core.tribe.RivalSpoils.hut(Diet.NONE, 0, k -> k == dev.primordia.core.tribe.HutKind.DEN).isEmpty());
        check("spoils: four rivals make a set", java.util.stream.IntStream.range(0, 4).map(dev.primordia.core.tribe.RivalSpoils::piece).distinct().count() == 4
                && dev.primordia.core.tribe.RivalSpoils.piece(4) == 0);
        check("spoils: bead by diet", dev.primordia.core.tribe.RivalSpoils.bead(Diet.CARNIVORE) == dev.primordia.core.tribe.OutfitRules.Stat.PROWESS
                && dev.primordia.core.tribe.RivalSpoils.bead(Diet.HERBIVORE) == dev.primordia.core.tribe.OutfitRules.Stat.GATHERING
                && dev.primordia.core.tribe.RivalSpoils.bead(Diet.NONE) == dev.primordia.core.tribe.OutfitRules.Stat.CHARISMA);
        check("spoils: grade by size", dev.primordia.core.tribe.RivalSpoils.grade(6) == 1 && dev.primordia.core.tribe.RivalSpoils.grade(8) == 2 && dev.primordia.core.tribe.RivalSpoils.grade(12) == 3);
        var L = dev.primordia.core.tribe.RivalRaidRules.Level.class;
        double file = dev.primordia.core.tribe.RivalRaidRules.NIGHTLY_CHANCE;
        check("raid setting: a fifth, a third and a half of nights", Math.abs(L.getEnumConstants()[0].chance(file) - 0.20) < 1e-9
                && Math.abs(L.getEnumConstants()[1].chance(file) - 0.35) < 1e-9 && Math.abs(L.getEnumConstants()[2].chance(file) - 0.50) < 1e-9);
        check("raid setting: one fewer, as many, two more, never none", L.getEnumConstants()[0].size(5) == 4 && L.getEnumConstants()[1].size(5) == 5
                && L.getEnumConstants()[2].size(5) == 7 && L.getEnumConstants()[0].size(1) == 1);
    }

    static void safety() {
        check("Spawnlings are never targets", !RivalRules.mayTarget(true, true, true));
        check("a passing creature-stage player is left alone", !RivalRules.mayTarget(false, false, false));
        check("unless they strike first", RivalRules.mayTarget(false, false, true));
        check("the rival's tribe is fair game", RivalRules.mayTarget(false, true, false));
    }

    static void raidsAndTrialRules() {
        check("raids need the chief near and online", dev.primordia.core.tribe.RivalRaidRules.eligible(true, true, 50, 10, 5)
                && !dev.primordia.core.tribe.RivalRaidRules.eligible(true, false, 50, 10, 5)
                && !dev.primordia.core.tribe.RivalRaidRules.eligible(true, true, 200, 10, 5)
                && !dev.primordia.core.tribe.RivalRaidRules.eligible(false, true, 50, 10, 5));
        check("never two nights running", !dev.primordia.core.tribe.RivalRaidRules.eligible(true, true, 50, 10, 9)
                && dev.primordia.core.tribe.RivalRaidRules.eligible(true, true, 50, 10, 8));
        check("35% a night", dev.primordia.core.tribe.RivalRaidRules.rolls(0.34) && !dev.primordia.core.tribe.RivalRaidRules.rolls(0.36));
        check("a raider more for each teammate at home, three at most", dev.primordia.core.tribe.RivalRaidRules.teamRaiders(0) == 0
                && dev.primordia.core.tribe.RivalRaidRules.teamRaiders(1) == 0 && dev.primordia.core.tribe.RivalRaidRules.teamRaiders(2) == 1
                && dev.primordia.core.tribe.RivalRaidRules.teamRaiders(4) == 3 && dev.primordia.core.tribe.RivalRaidRules.teamRaiders(9) == 3);
        check("raiders take 15%", dev.primordia.core.tribe.RivalRaidRules.foodTaken(200) == 30 && dev.primordia.core.tribe.RivalRaidRules.foodTaken(0) == 0);
        RivalTribe placed = rival(Diet.CARNIVORE);
        RivalTribe unplaced = RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 1, "u", 1, UUID.randomUUID(), Diet.NONE, 0,
                new Tribe.Totem("d", 0, RivalTribe.UNPLACED, 0), 6);
        var pick = dev.primordia.core.tribe.RivalRaidRules.raider(List.of(placed, unplaced), r -> -80);
        check("only a placed hostile rival raids", pick.orElseThrow() == placed);
        check("no raid from wary rivals", dev.primordia.core.tribe.RivalRaidRules.raider(List.of(placed), r -> -20).isEmpty());
    }

    /** Rival feuds and living alliances (docs/rival-relations.md). */
    static void feudsAndAlliances() {
        // Dealing: three rivals always get exactly one feud, one wary pair and one friendship, stable for a seed.
        boolean dealt = true, stable = true;
        Set<Integer> firstPairs = new HashSet<>();
        for (long seed = 0; seed < 200; seed++) {
            List<Integer> v = new ArrayList<>(List.of(RivalBonds.pairStart(0, 1, seed), RivalBonds.pairStart(0, 2, seed), RivalBonds.pairStart(1, 2, seed)));
            v.sort(null);
            dealt &= v.equals(List.of(RivalBonds.FEUD_START, RivalBonds.WARY_START, RivalBonds.FRIENDS_START));
            stable &= RivalBonds.pairStart(1, 0, seed) == RivalBonds.pairStart(0, 1, seed);
            firstPairs.add(RivalBonds.pairStart(0, 1, seed));
        }
        check("Three rivals: one feud, one wary pair, one friendship", dealt);
        check("A pair's start does not depend on order", stable);
        check("Which pair feuds varies by world", firstPairs.size() == 3);
        check("Pair order (0,1) (0,2) (1,2) (0,3)", RivalBonds.pairIndex(0, 1) == 0 && RivalBonds.pairIndex(2, 0) == 1
                && RivalBonds.pairIndex(1, 2) == 2 && RivalBonds.pairIndex(0, 3) == 3);
        check("Bond bands", RivalBonds.bond(-60) == RivalBonds.Bond.FEUD && RivalBonds.bond(-20) == RivalBonds.Bond.NONE
                && RivalBonds.bond(30) == RivalBonds.Bond.FRIENDS && RivalBonds.bond(-50) == RivalBonds.Bond.FEUD && RivalBonds.bond(10) == RivalBonds.Bond.FRIENDS);

        // Ripples: half the opposite for a feud, a third the same for friends, rounding toward zero.
        check("Helping a rival cools its enemy", RivalBonds.ripple(-60, 15) == -7);
        check("Hurting a rival warms its enemy", RivalBonds.ripple(-60, -25) == 12);
        check("Helping a rival warms its friend", RivalBonds.ripple(30, 15) == 5);
        check("Hurting a rival cools its friend", RivalBonds.ripple(30, -25) == -8);
        check("A small gift to a friend's friend ripples nothing", RivalBonds.ripple(30, 2) == 0);
        check("Wary pairs don't ripple", RivalBonds.ripple(-20, 15) == 0);
        check("Win ripples", RivalBonds.winRipple(-60, Route.RAID) == 20 && RivalBonds.winRipple(30, Route.RAID) == -25
                && RivalBonds.winRipple(-60, Route.TRADE) == -15 && RivalBonds.winRipple(30, Route.TRIALS) == 15
                && RivalBonds.winRipple(-20, Route.RAID) == 0);

        // Who is an ally.
        RivalTribe traded = rival(Diet.HERBIVORE);
        traded = tradeWon(traded);
        RivalTribe raided = rival(Diet.CARNIVORE).totemBroken(0).rival().chiefDefeated(0).rival();
        check("A trade win makes an ally", RivalBonds.allyRoute(traded) && RivalBonds.isAlly(traded, dev.primordia.core.faction.Stance.ALLIED));
        check("A raid win never does", raided.won() && !RivalBonds.allyRoute(raided) && !RivalBonds.isAlly(raided, dev.primordia.core.faction.Stance.ALLIED));
        check("An unwon rival is no ally", !RivalBonds.allyRoute(rival(Diet.OMNIVORE)));
        check("A broken alliance re-forms at 70", RivalBonds.reforms(traded, dev.primordia.core.faction.Stance.NEUTRAL, 70)
                && !RivalBonds.reforms(traded, dev.primordia.core.faction.Stance.NEUTRAL, 69)
                && !RivalBonds.reforms(traded, dev.primordia.core.faction.Stance.ALLIED, 90));

        // a) helpers
        check("Two helpers, three when close", RivalBonds.helpers(70, 6, false) == 2 && RivalBonds.helpers(85, 6, false) == 3);
        check("Never more helpers than members", RivalBonds.helpers(90, 1, false) == 1 && RivalBonds.helpers(90, 0, false) == 0);
        check("No helpers against their friends", RivalBonds.helpers(100, 6, true) == 0);
        // b) war party
        check("War party sent", RivalBonds.warParty(70, 4, -1, 5) == RivalBonds.PartyAnswer.SENT);
        check("War party refused when not close", RivalBonds.warParty(69, 4, -1, 5) == RivalBonds.PartyAnswer.NOT_CLOSE_ENOUGH);
        check("One war party a day", RivalBonds.warParty(90, 4, 5, 5) == RivalBonds.PartyAnswer.ALREADY_TODAY
                && RivalBonds.warParty(90, 4, 4, 5) == RivalBonds.PartyAnswer.SENT);
        check("No war party from an empty camp", RivalBonds.warParty(90, 0, -1, 5) == RivalBonds.PartyAnswer.NO_MEMBERS);
        // c) calls for help
        check("A call can roll", RivalBonds.callEligible(true, false, -1, 4, true, false));
        check("Not while another is open, on a raid night, or with the chief away",
                !RivalBonds.callEligible(true, true, -1, 4, true, false) && !RivalBonds.callEligible(true, false, -1, 4, true, true)
                        && !RivalBonds.callEligible(true, false, -1, 4, false, false) && !RivalBonds.callEligible(false, false, -1, 4, true, false));
        check("At most once every three days", !RivalBonds.callEligible(true, false, 2, 4, true, false)
                && RivalBonds.callEligible(true, false, 1, 4, true, false));
        check("A quarter of eligible dawns", RivalBonds.callRolls(0.24) && !RivalBonds.callRolls(0.25));
        check("An ignored call costs a member, never the last", RivalBonds.afterIgnored(5) == 4 && RivalBonds.afterIgnored(1) == 1);
        // d) arms
        check("Arms levels every four weapons, up to three", RivalBonds.armsLevel(0) == 0 && RivalBonds.armsLevel(3) == 0
                && RivalBonds.armsLevel(4) == 1 && RivalBonds.armsLevel(12) == 3 && RivalBonds.armsLevel(40) == 3);
        check("Weapons stop counting at the top level", RivalBonds.takesWeapon(11) && !RivalBonds.takesWeapon(12));
        check("15% health and damage a level", Math.abs(RivalBonds.armsBonus(2) - 0.30) < 1e-9 && RivalBonds.armsBonus(5) == RivalBonds.armsBonus(3));

        // Guardrail: allying the feud partner by trials can push the other rival to Hostile, but it can always come back.
        long seed = 7;
        int feudA = -1, feudB = -1;
        for (int i = 0; i < 3 && feudA < 0; i++)
            for (int j = i + 1; j < 3; j++)
                if (RivalBonds.pairStart(i, j, seed) == RivalBonds.FEUD_START) { feudA = i; feudB = j; break; }
        int other = -50; // worst start: already on the Hostile line
        RivalTribe ally = rival(Diet.CARNIVORE);
        for (int day = 0; day < 3; day++) {
            RivalTribe.Outcome o = ally.trialPassed(0, day, 3);
            other += RivalBonds.ripple(RivalBonds.FEUD_START, Math.min(RivalWants.RIPPLES, o.meterDelta()));
            ally = o.rival();
        }
        other += RivalBonds.winRipple(RivalBonds.FEUD_START, Route.TRIALS) + RivalWants.WORD_SPREADS;
        check("The feud partner's enemy turns hostile", feudA >= 0 && RivalRules.mood(other) == Mood.HOSTILE);
        RivalTribe cold = rival(Diet.HERBIVORE);
        int steps = 0;
        for (long day = 0; RivalRules.mood(other) != Mood.FRIENDLY && steps < 60; day++, steps++) {
            RivalTribe.Outcome g = cold.gift(day);
            other = Math.min(100, other + g.meterDelta());
            cold = g.rival();
            RivalTribe.Outcome t = cold.trialPassed(day, day, 0);
            other += t.meterDelta();
            cold = t.rival();
        }
        check("...and gifts and trials still bring it back to Friendly", RivalRules.mood(other) == Mood.FRIENDLY);
    }

    static void campLooks() {
        check("five rivals, five colours", new java.util.HashSet<>(java.util.List.of(dev.primordia.core.tribe.CampPlan.colour(0),
                dev.primordia.core.tribe.CampPlan.colour(1), dev.primordia.core.tribe.CampPlan.colour(2), dev.primordia.core.tribe.CampPlan.colour(3),
                dev.primordia.core.tribe.CampPlan.colour(4))).size() == 5);
        check("biomes pick kits", dev.primordia.core.tribe.CampPlan.biome("minecraft:snowy_taiga") == dev.primordia.core.tribe.CampPlan.SNOW
                && dev.primordia.core.tribe.CampPlan.biome("minecraft:mangrove_swamp") == dev.primordia.core.tribe.CampPlan.SWAMP
                && dev.primordia.core.tribe.CampPlan.biome("minecraft:desert") == dev.primordia.core.tribe.CampPlan.DESERT
                && dev.primordia.core.tribe.CampPlan.biome("minecraft:bamboo_jungle") == dev.primordia.core.tribe.CampPlan.JUNGLE
                && dev.primordia.core.tribe.CampPlan.biome("minecraft:old_growth_pine_taiga") == dev.primordia.core.tribe.CampPlan.TAIGA
                && dev.primordia.core.tribe.CampPlan.biome("minecraft:savanna_plateau") == dev.primordia.core.tribe.CampPlan.SAVANNA
                && dev.primordia.core.tribe.CampPlan.biome("modded:weird") == dev.primordia.core.tribe.CampPlan.PLAINS);
        check("the hash matches the design's renders (values from parts.py)", dev.primordia.core.tribe.CampPlan.h(3, -2, 7, 0) == 0.1107025146484375
                && dev.primordia.core.tribe.CampPlan.h(-17, 9, -4, 0) == 0.118438720703125);
        for (var b : dev.primordia.core.tribe.CampPlan.ALL)
            for (var m : dev.primordia.core.tribe.CampPlan.Mood.values())
                for (int k = 0; k < 4; k++) {
                    var plan = dev.primordia.core.tribe.CampPlan.turned(dev.primordia.core.tribe.CampPlan.camp(b, "cyan", 7, m), k);
                    var t = dev.primordia.core.tribe.CampPlan.totem(k);
                    boolean totem = dev.primordia.core.tribe.CampPlan.TOTEM_LOWER.equals(plan.get(t))
                            && dev.primordia.core.tribe.CampPlan.TOTEM_UPPER.equals(plan.get(new dev.primordia.core.tribe.CampPlan.Pos(t.x(), t.y() + 1, t.z())));
                    boolean cityless = plan.values().stream().noneMatch(v -> v.contains("glass") || v.contains("door") || v.contains("lantern")
                            || v.contains("stairs") || v.contains("torch"));
                    long colour = plan.values().stream().filter(v -> v.startsWith("minecraft:cyan_")).count();
                    boolean inReach = plan.keySet().stream().allMatch(p -> Math.abs(p.x()) <= dev.primordia.core.tribe.CampPlan.REACH + 1
                            && Math.abs(p.z()) <= dev.primordia.core.tribe.CampPlan.REACH + 1);
                    if (!totem || !cityless || colour < 10 || !inReach)
                        check(b.name() + " " + m + " turn " + k + ": totem " + totem + ", no city blocks " + cityless + ", colour " + colour + ", in reach " + inReach, false);
                }
        check("every kit, mood and turn: Totem in place, colour shows, nothing from a city", true);
        var proud = dev.primordia.core.tribe.CampPlan.camp(dev.primordia.core.tribe.CampPlan.PLAINS, "red", 1, dev.primordia.core.tribe.CampPlan.Mood.PROUD);
        var calm = dev.primordia.core.tribe.CampPlan.camp(dev.primordia.core.tribe.CampPlan.PLAINS, "red", 1, dev.primordia.core.tribe.CampPlan.Mood.CAUTIOUS);
        check("a proud camp has skull posts and dummies", proud.values().stream().filter(v -> v.equals("minecraft:carved_pumpkin[facing=south]")).count() == 3);
        check("a cautious camp has flowers", calm.values().stream().anyMatch(v -> v.equals("minecraft:poppy")));
        check("swamp huts stand on stilts", dev.primordia.core.tribe.CampPlan.camp(dev.primordia.core.tribe.CampPlan.SWAMP, "red", 1,
                dev.primordia.core.tribe.CampPlan.Mood.PLAIN).values().stream().anyMatch(v -> v.startsWith("minecraft:ladder")));
        check("turning turns states", dev.primordia.core.tribe.CampPlan.turn("minecraft:red_wall_banner[facing=south]", 1).endsWith("facing=west]")
                && dev.primordia.core.tribe.CampPlan.turn("minecraft:oak_log[axis=x]", 1).endsWith("axis=z]"));
    }

    static void chiefTalk() {
        var friendly = dev.primordia.core.tribe.RivalChiefTalk.lines("Nimor Tribe", RivalRules.Mood.FRIENDLY, false, List.of("Hide Drum", "Reed Flute"), "fish", 0);
        check("chief talk: greeting, music, want " + friendly, friendly.size() == 3 && friendly.get(1).contains("Hide Drum, Reed Flute") && friendly.get(2).contains("fish"));
        for (long salt = 0; salt < 6; salt++) {
            var l = dev.primordia.core.tribe.RivalChiefTalk.lines("Nimor Tribe", RivalRules.Mood.WARY, false, List.of("Tusk Horn"), "wood", salt);
            check("chief talk names its instrument, salt " + salt, l.get(1).contains("Tusk Horn") && !String.join(" ", l).contains("%"));
        }
        check("a hostile chief only warns", dev.primordia.core.tribe.RivalChiefTalk.lines("Nimor Tribe", RivalRules.Mood.HOSTILE, false, List.of("Hide Drum"), "fish", 1).size() == 1);
        check("a won chief follows", dev.primordia.core.tribe.RivalChiefTalk.lines("Nimor Tribe", RivalRules.Mood.FRIENDLY, true, List.of(), "", 0).get(0).contains("Nimor walk with you"));
        // Each fixed trait has its own voice, every mood and variant fills in cleanly.
        var T = dev.primordia.core.tribe.RivalPersonality.Trait.class;
        java.util.Set<String> wary = new java.util.HashSet<>();
        for (var trait : T.getEnumConstants())
            for (var mood : RivalRules.Mood.values())
                for (long salt = 0; salt < 3; salt++) {
                    String g = dev.primordia.core.tribe.RivalChiefTalk.greet("Nimor Tribe", trait, mood, false, salt);
                    check("greeting fills in: " + trait + " " + mood + " " + salt, !g.isBlank() && !g.contains("%"));
                    if (mood == RivalRules.Mood.WARY && salt == 0) wary.add(g);
                }
        check("fixed traits greet differently " + wary, wary.size() >= 4);
        var proud = new dev.primordia.core.tribe.RivalPersonality(dev.primordia.core.tribe.RivalPersonality.Trait.PROUD, dev.primordia.core.tribe.RivalPersonality.Trait.FORGIVING);
        var greedy = new dev.primordia.core.tribe.RivalPersonality(dev.primordia.core.tribe.RivalPersonality.Trait.CURIOUS, dev.primordia.core.tribe.RivalPersonality.Trait.GREEDY);
        for (var deed : dev.primordia.core.tribe.RivalChiefTalk.Deed.values())
            for (long salt = 0; salt < 2; salt++) {
                String m = dev.primordia.core.tribe.RivalChiefTalk.remember("Nimor Tribe", greedy, deed, salt);
                check("memory fills in: " + deed + " " + salt, !m.isBlank() && !m.contains("%"));
            }
        check("a forgiving chief lets a theft go", dev.primordia.core.tribe.RivalChiefTalk.remember("Nimor Tribe", proud, dev.primordia.core.tribe.RivalChiefTalk.Deed.THEFT, 0).contains("fire still warm"));
        check("a greedy chief wants more", dev.primordia.core.tribe.RivalChiefTalk.remember("Nimor Tribe", greedy, dev.primordia.core.tribe.RivalChiefTalk.Deed.GIFT, 0).contains("More food"));
        var hidden = dev.primordia.core.tribe.RivalChiefTalk.who("Nimor Tribe", proud, false, 5, 0);
        check("who: its people, its size, a hidden trait kept back " + hidden, hidden.size() == 3 && hidden.get(1).contains("5") && hidden.get(2).contains("not know"));
        check("who: a learnt hidden trait shows", dev.primordia.core.tribe.RivalChiefTalk.who("Nimor Tribe", proud, true, 5, 0).get(2).contains("grudge"));
        for (var reply : dev.primordia.core.tribe.RivalChiefTalk.Reply.values())
            for (var trait : T.getEnumConstants()) {
                String r = dev.primordia.core.tribe.RivalChiefTalk.reply("Nimor Tribe", trait, reply, RivalRules.Mood.WARY);
                check("reply fills in: " + reply + " " + trait, !r.isBlank() && !r.contains("%"));
            }
        // The pact: every line in its own voice, and the price in every one that needs it.
        var P = dev.primordia.core.tribe.RivalChiefTalk.Pact.class;
        for (var about : P.getEnumConstants()) {
            java.util.Set<String> voices = new java.util.HashSet<>();
            for (Diet d : Diet.values()) {
                var who = new RivalPersonality(RivalPersonality.of(d, 0).fixed(), RivalPersonality.Trait.STUBBORN);
                String l = dev.primordia.core.tribe.RivalChiefTalk.pact("Nimor Tribe", who, about, 3, "fish");
                boolean ends = about.name().equals("ENDS_TALK"), priced = !ends && !about.name().equals("SEALED");
                check("pact line fills in: " + l, !l.contains("%") && l.contains("3 loads of fish") == priced);
                check("a chief done haggling says when to come back: " + l, !ends || l.toLowerCase(java.util.Locale.ROOT).contains("tomorrow"));
                voices.add(l);
            }
            check("each fixed trait haggles in its own voice: " + about, voices.size() == Diet.values().length);
        }
        java.util.Set<String> refusals = new java.util.HashSet<>();
        for (long seed = 0; seed < 64; seed++)
            refusals.add(dev.primordia.core.tribe.RivalChiefTalk.pact("Nimor Tribe", RivalPersonality.of(Diet.CARNIVORE, seed),
                    dev.primordia.core.tribe.RivalChiefTalk.Pact.COUNTER, 1, "fish"));
        check("each hidden trait colours a refusal " + refusals, refusals.size() == 4 && refusals.stream().allMatch(l -> l.contains("1 load of fish")));
        check("a hostile chief's goodbye", dev.primordia.core.tribe.RivalChiefTalk.reply("Nimor Tribe", dev.primordia.core.tribe.RivalPersonality.Trait.CURIOUS, dev.primordia.core.tribe.RivalChiefTalk.Reply.BYE, RivalRules.Mood.HOSTILE).contains("Not come back"));
        for (var mood : RivalRules.Mood.values()) check("a member speaks: " + mood, !dev.primordia.core.tribe.RivalChiefTalk.member(mood, false, 1).isBlank());
        check("a won member follows", dev.primordia.core.tribe.RivalChiefTalk.member(RivalRules.Mood.WARY, true, 0).contains("follow"));
    }

    /** Playtest, 25 Dec 2026: a rival camp's members keep a day with roles from their land. */
    static void routines() {
        for (String kit : List.of("plains", "taiga", "desert", "savanna", "snow", "swamp", "jungle", "crimson_forest", "nowhere")) {
            var pool = dev.primordia.core.tribe.RivalRoutineRules.pool(kit);
            check("six roles for " + kit, pool.size() == 6);
            check("slot 1 guards in " + kit, dev.primordia.core.tribe.RivalRoutineRules.roleOf(kit, 1) == dev.primordia.core.tribe.RivalRoutineRules.Role.GUARD);
            for (var role : pool) check(role + " stays in the camp's leash", role.range <= 16 && !role.tool.isEmpty());
        }
        check("snow camps fish", dev.primordia.core.tribe.RivalRoutineRules.roleOf("snow", 0) == dev.primordia.core.tribe.RivalRoutineRules.Role.FISHER);
        check("savanna camps hunt", dev.primordia.core.tribe.RivalRoutineRules.roleOf("savanna", 0) == dev.primordia.core.tribe.RivalRoutineRules.Role.HUNTER);
        check("jungle camps gather", dev.primordia.core.tribe.RivalRoutineRules.roleOf("jungle", 0) == dev.primordia.core.tribe.RivalRoutineRules.Role.GATHERER);
        check("unknown land fills like the plains", dev.primordia.core.tribe.RivalRoutineRules.pool("nowhere").equals(dev.primordia.core.tribe.RivalRoutineRules.pool("plains")));
        check("a fallen member's slot is filled first", dev.primordia.core.tribe.RivalRoutineRules.freeSlot(List.of(0, 2, 3)) == 1
                && dev.primordia.core.tribe.RivalRoutineRules.freeSlot(List.of()) == 0);
        check("morning works", dev.primordia.core.tribe.RivalRoutineRules.phase(6000, 0) == dev.primordia.core.tribe.RivalRoutineRules.Phase.WORK);
        check("dusk at the fire", dev.primordia.core.tribe.RivalRoutineRules.phase(12000, 0) == dev.primordia.core.tribe.RivalRoutineRules.Phase.GATHER);
        check("night sleeps", dev.primordia.core.tribe.RivalRoutineRules.phase(18000, 0) == dev.primordia.core.tribe.RivalRoutineRules.Phase.SLEEP);
        check("dawn wakes", dev.primordia.core.tribe.RivalRoutineRules.phase(24500, 0) == dev.primordia.core.tribe.RivalRoutineRules.Phase.WAKE);
        check("a late member still works at dusk's edge", dev.primordia.core.tribe.RivalRoutineRules.phase(11600, -300) == dev.primordia.core.tribe.RivalRoutineRules.Phase.WORK);
        boolean inBounds = true;
        for (long seed = -50; seed < 50; seed++) { int sh = dev.primordia.core.tribe.RivalRoutineRules.shift(seed * 7919); inBounds &= Math.abs(sh) <= dev.primordia.core.tribe.RivalRoutineRules.SHIFT; }
        check("shifts stay within bounds", inBounds);
        check("guards stay up at night", !dev.primordia.core.tribe.RivalRoutineRules.sleeps(dev.primordia.core.tribe.RivalRoutineRules.Role.GUARD)
                && dev.primordia.core.tribe.RivalRoutineRules.sleeps(dev.primordia.core.tribe.RivalRoutineRules.Role.HUNTER));
        java.util.Set<String> posts = new HashSet<>();
        for (int slot = 0; slot < 6; slot++) {
            int[] o = dev.primordia.core.tribe.RivalRoutineRules.post(slot, 0);
            check("a post is six out, slot " + slot, Math.abs(Math.hypot(o[0], o[1]) - 6) < 1.5);
            posts.add(o[0] + "," + o[1]);
            int[] f = dev.primordia.core.tribe.RivalRoutineRules.place(slot, dev.primordia.core.tribe.RivalRoutineRules.Phase.GATHER);
            check("a place at the fire is near it, slot " + slot, Math.hypot(f[0], f[1]) <= 4 && Math.hypot(f[0], f[1]) >= 2);
        }
        check("guards spread round the camp", posts.size() >= 5);
        check("work lasts 6 to 12 seconds", dev.primordia.core.tribe.RivalRoutineRules.workTicks(0) == 120 && dev.primordia.core.tribe.RivalRoutineRules.workTicks(-1) <= 240);
    }

    /** The conquest's record, its spots and its empires (docs/conquest.md). */
    static void conquest() {
        boolean far = true, spread = true;
        int[] quarters = new int[4];
        for (int k = 0; k < 400; k++) {
            int[] at = ConquestRules.spot(77, k, 1000, -500);
            double d = Math.hypot(at[0] - 1000, at[1] + 500);
            far &= d >= ConquestRules.FROM - 1 && d <= ConquestRules.TO + 1;
            quarters[(at[0] > 1000 ? 1 : 0) + (at[1] > -500 ? 2 : 0)]++;
        }
        for (int q : quarters) spread &= q > 80 && q < 120;
        for (int k = 0; k < ConquestRules.CASTLE_LOOKS; k++) {
            int[] at = ConquestRules.castleSpot(99, k, 300, 300, 400);
            double d = Math.hypot(at[0] - 300, at[1] - 300);
            far &= d >= 400 && d <= ConquestRules.CASTLE_REACH + 1;
        }
        check("a spot for a city of the conquest lies in the ring round the town", far);
        check("and its spots lie on every side", spread);
        Set<Long> seeds = new HashSet<>();
        for (int k = 0; k < 6000; k++) seeds.add(ConquestRules.seed(77, k));
        check("no two looks make the same place", seeds.size() == 6000);

        var c = ConquestRules.Conquest.plan(77, new UUID(1, 2), 0, 0, 5, 53, 67);
        for (int k = 0; k < 53; k++) {
            int[] at = ConquestRules.spot(77, k, 0, 0);
            c = c.with(new ConquestRules.Place(false, k, at[0], at[1], 2, 0, 0, ConquestRules.Status.PLANNED, ""));
        }
        c = c.with(new ConquestRules.Place(true, 1000, 0, 2000, 3, 17, 0, ConquestRules.Status.PLANNED, ""));
        check("it counts its cities and castles", c.count(false) == 53 && c.count(true) == 1 && c.enough() && !c.open());
        var shared = ConquestRules.share(c.places(), 0, 0, 8);
        int[] of = new int[8];
        for (var p : shared) if (!p.castle()) of[p.empire()]++;
        boolean even = true;
        for (int n : of) even &= n == 6 || n == 7;
        check("eight empires share 53 cities out evenly", even);
        check("a castle is founded in its lord's empire", shared.get(53).empire() == shared.get(17).empire());
        int borders = 0;
        var round = shared.stream().filter(p -> !p.castle()).sorted(java.util.Comparator.comparingDouble(p -> Math.atan2(p.z(), p.x()))).toList();
        for (int i = 0; i < 53; i++) if (round.get(i).empire() != round.get((i + 1) % 53).empire()) borders++;
        check("each empire lies in one piece", borders == 8);

        var fewer = c;
        for (int k = 0; k < 24; k++) fewer = fewer.change(k, p -> p.dropped("somebody was there first"));
        check("a dropped place stays on record, with the reason, and is not counted", fewer.places().size() == 54 && fewer.places().get(3).why().equals("somebody was there first") && fewer.count(false) == 29);
        check("with fewer than 30 cities it can't open", !fewer.enough());
        var m = new ConquestRules.Member(new UUID(3, 4), 1, List.of(), -1, -1, 5000);
        check("the last time a town was on never goes back", m.on(4000).lastOn() == 5000 && m.on(6000).lastOn() == 6000);
        check("a town outside the conquest touches none of it", ConquestRules.touch(true, false, false, false, false, false) == ConquestRules.Touch.NOT_IN);
        check("one in it leaves the stages of others alone, but not its own", ConquestRules.touch(false, true, false, true, false, false) == ConquestRules.Touch.STAGE
                && ConquestRules.touch(false, true, true, true, false, false) == ConquestRules.Touch.OK);
        check("what a town entered with is safe from everybody, on or away", ConquestRules.touch(false, false, true, true, true, false) == ConquestRules.Touch.HOME
                && ConquestRules.touch(false, true, true, false, true, true) == ConquestRules.Touch.HOME);
        check("a conquest is safe while its town is away", ConquestRules.touch(true, true, true, false, false, true) == ConquestRules.Touch.AWAY && ConquestRules.touch(true, true, true, false, false, false) == ConquestRules.Touch.OK);
        check("but not for more than a week", !m.gone(5000 + 7 * 86_400_000L) && m.gone(5001 + 7 * 86_400_000L));
        check("a town that left may come back after 10 days", !m.leaves(20).in() && m.leaves(20).again() == 30);
        check("half the cities is not too much, and more is", !ConquestRules.tooMuch(23, 46) && ConquestRules.tooMuch(24, 46));
        check("one city in nine is great", ConquestRules.level(0) == 4 && ConquestRules.level(3) == 3 && ConquestRules.level(4) == 2 && ConquestRules.level(9) == 4);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL: " + name); }
    }
}
