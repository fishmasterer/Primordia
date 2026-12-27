package dev.primordia.core;

import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dependency-free checks for the finds on the home world (docs/home-finds.md). Run with {@code ./gradlew homeFindTests}. */
public final class HomeFindTests {
    private static int passed, failed;

    static void deck() {
        long seed = 1234567L;
        boolean mix = true;
        for (int bx = -6; bx <= 6; bx++) for (int bz = -6; bz <= 6; bz++) {
            Map<Kind, Integer> n = new EnumMap<>(Kind.class);
            for (int i = 0; i < HomeFinds.DECK_W; i++) for (int j = 0; j < HomeFinds.DECK_H; j++)
                n.merge(HomeFinds.dealt(seed, bx * HomeFinds.DECK_W + i, bz * HomeFinds.DECK_H + j), 1, Integer::sum);
            mix &= n.getOrDefault(Kind.BONE_FIELD, 0) == 4 && n.getOrDefault(Kind.EMPTY_NEST, 0) == 3
                    && n.getOrDefault(Kind.CRASHED_SHIP, 0) == 2 && n.getOrDefault(Kind.BONE_HEAP, 0) == 1;
        }
        check("every 5 by 2 block of cells deals 4 bone fields, 3 nests, 2 ships and 1 heap", mix);
        check("the deal is the same for the same seed", HomeFinds.dealt(seed, 3, -7) == HomeFinds.dealt(seed, 3, -7));
        boolean differs = false;
        for (int i = 0; i < 20; i++) differs |= HomeFinds.dealt(seed, i, 0) != HomeFinds.dealt(seed + 1, i, 0);
        check("another seed deals another way", differs);
        boolean noOldCamp = true;
        for (int i = -40; i < 40; i++) noOldCamp &= HomeFinds.dealt(seed, i, i * 3).creature();
        check("the grid never deals an old camp", noOldCamp);
    }

    static void grid() {
        long seed = -99L;
        List<HomeFinds.Spot> all = new ArrayList<>();
        boolean inCell = true;
        for (int cx = -8; cx <= 8; cx++) for (int cz = -8; cz <= 8; cz++) {
            HomeFinds.Spot s = HomeFinds.spot(seed, cx, cz, 100000, 100000);
            all.add(s);
            inCell &= Math.floorDiv(s.chunkX(), HomeFinds.SPACING) == cx && Math.floorDiv(s.chunkZ(), HomeFinds.SPACING) == cz;
        }
        check("a find's middle lies in its own cell", inCell);
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < all.size(); i++) for (int j = i + 1; j < all.size(); j++)
            nearest = Math.min(nearest, Math.hypot(all.get(i).x() - all.get(j).x(), all.get(i).z() - all.get(j).z()));
        check("no two finds nearer than 128 blocks (" + (int) nearest + ")", nearest >= 128);
        HomeFinds.Spot one = all.get(40);
        check("a find is near itself", HomeFinds.near(seed, one.x(), one.z(), 0, 100000, 100000).stream().anyMatch(s -> s.key().equals(one.key())));
        check("and not near a place two cells off", HomeFinds.near(seed, one.x() + 700, one.z(), 0, 100000, 100000).stream().noneMatch(s -> s.key().equals(one.key())));
        boolean spawnSafe = true;
        for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 1; cz++) {
            HomeFinds.Spot s = HomeFinds.spot(seed, cx, cz, 0, 0);
            if (Math.hypot(s.x(), s.z()) <= HomeFinds.NEAR_SPAWN) spawnSafe &= s.kind() == Kind.BONE_FIELD || s.kind() == Kind.EMPTY_NEST;
        }
        check("near spawn a ship or a heap is dealt as a bone field", spawnSafe);
        check("flat ground passes, a slope of seven fails", HomeFinds.flat(new int[]{64, 66, 70}) && !HomeFinds.flat(new int[]{64, 71}));
        check("the site is sampled 25 times across its 33 blocks", HomeFinds.samples().size() == 25
                && HomeFinds.samples().stream().allMatch(p -> Math.abs(p[0]) <= HomeFinds.SITE / 2 && Math.abs(p[1]) <= HomeFinds.SITE / 2));
    }

    static void seaAndCaves() {
        long seed = 777L;
        boolean sea = true, caves = true, kinds = true, inCell = true, placed = true;
        for (int bx = -6; bx <= 6; bx++) for (int bz = -6; bz <= 6; bz++) {
            Map<Kind, Integer> s = new EnumMap<>(Kind.class), c = new EnumMap<>(Kind.class);
            for (int i = 0; i < HomeFinds.DECK_W; i++) for (int j = 0; j < HomeFinds.DECK_H; j++) {
                int cx = bx * HomeFinds.DECK_W + i, cz = bz * HomeFinds.DECK_H + j;
                HomeFinds.Spot land = HomeFinds.spot(seed, cx, cz, 100000, 100000), wet = HomeFinds.sea(seed, land), cave = HomeFinds.caveSpot(seed, cx, cz);
                s.merge(wet.kind(), 1, Integer::sum);
                c.merge(cave.kind(), 1, Integer::sum);
                kinds &= wet.kind().layer == HomeFinds.Layer.SEA && cave.kind().layer == HomeFinds.Layer.CAVE && land.kind().layer == HomeFinds.Layer.LAND;
                placed &= wet.key().equals(land.key()) && wet.x() == land.x() && wet.z() == land.z();
                inCell &= Math.floorDiv(cave.chunkX(), HomeFinds.CAVE_SPACING) == cx && Math.floorDiv(cave.chunkZ(), HomeFinds.CAVE_SPACING) == cz;
            }
            sea &= s.getOrDefault(Kind.SUNKEN_RIBS, 0) == 4 && s.getOrDefault(Kind.SHELL_FIELD, 0) == 3 && s.getOrDefault(Kind.CHIMNEY_RING, 0) == 3;
            caves &= c.getOrDefault(Kind.BONE_PIT, 0) == 4 && c.getOrDefault(Kind.CRYSTAL_CHAMBER, 0) == 3 && c.getOrDefault(Kind.PAINTED_WALL, 0) == 3;
        }
        check("the sea deals 4 sunken ribs, 3 shell fields and 3 chimney rings", sea);
        check("the caves deal 4 bone pits, 3 crystal chambers and 3 painted walls", caves);
        check("each grid deals its own layer's finds", kinds);
        check("a cell that is sea has its find in the same place", placed);
        check("a cave find's middle lies in its own cell", inCell);
        boolean under = true;
        for (int i = 0; i < 400; i++) for (int ground : new int[]{40, 63, 90, 160}) {
            HomeFinds.Spot s = HomeFinds.caveSpot(seed, i, -i);
            int y = HomeFinds.caveY(seed, s, ground).orElse(999);
            under &= y >= HomeFinds.CAVE_LOW && y <= ground - HomeFinds.CAVE_COVER;
        }
        check("a hollow lies well under the ground and above the lava", under);
        check("thin rock holds none", HomeFinds.caveY(seed, HomeFinds.caveSpot(seed, 0, 0), -10).isEmpty());
        HomeFinds.Spot one = HomeFinds.caveSpot(seed, 3, -4);
        check("a cave find is near itself", HomeFinds.nearCaves(seed, one.x(), one.z(), 0).stream().anyMatch(s -> s.key().equals(one.key())));
        check("you come upon a cave find at its own height only", HomeFinds.level(Kind.BONE_PIT, 5) && !HomeFinds.level(Kind.BONE_PIT, 40)
                && HomeFinds.level(Kind.BONE_FIELD, 40) && !HomeFinds.level(Kind.SHELL_FIELD, 30));
        double land = mean(HomeFinds.DECK), wet = mean(HomeFinds.SEA_DECK), deep = mean(HomeFinds.CAVE_DECK);
        check("unguarded finds pay less than the land's (" + land + ", " + wet + ", " + deep + ")", wet < land && deep < land && wet > land * 0.6 && deep > land * 0.6);
        check("a painted wall tells one of its tales", HomeFinds.tale(-5) >= 1 && HomeFinds.tale(-5) <= HomeFinds.TALES);
    }

    private static double mean(List<Kind> deck) {
        return deck.stream().mapToInt(HomeFinds::dna).average().orElse(0);
    }

    /** A hollow is whole: every working block has room beside it that joins its middle, and its ways in run out past its wall. */
    static void hollows() {
        for (Kind k : HomeFinds.Kind.values()) {
            if (k.layer != HomeFinds.Layer.CAVE) continue;
            boolean reached = true, out = true, within = true;
            for (long seed = 1; seed <= 40; seed++) {
                int turn = (int) (seed % 4);
                Map<List<Integer>, dev.primordia.core.galaxy.SiteShapes.Role> put = new java.util.HashMap<>();
                dev.primordia.core.home.HomeFindShapes.build(k, seed * 7919, turn, (x, y, z, role) -> put.put(List.of(x, y, z), role));
                var works = dev.primordia.core.home.HomeFindShapes.works(k, seed * 7919, "c0,0", turn);
                for (var w : works) put.put(List.of(w.x(), w.y(), w.z()), dev.primordia.core.galaxy.SiteShapes.Role.WALL);
                for (var at : put.keySet()) within &= Math.abs(at.get(0)) <= k.reach() + 1 && Math.abs(at.get(2)) <= k.reach() + 1;
                java.util.Set<List<Integer>> seen = new java.util.HashSet<>();
                java.util.ArrayDeque<List<Integer>> next = new java.util.ArrayDeque<>();
                List<Integer> from = List.of(0, 2, 0);
                for (int y = 1; y < 6 && put.get(from) != dev.primordia.core.galaxy.SiteShapes.Role.AIR; y++) from = List.of(0, y, 0);
                next.add(from);
                seen.add(from);
                int far = 0;
                while (!next.isEmpty()) {
                    List<Integer> a = next.poll();
                    if (put.get(a) == dev.primordia.core.galaxy.SiteShapes.Role.AIR) far = (int) Math.max(far, Math.hypot(a.get(0), a.get(2)));
                    for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                        List<Integer> n = List.of(a.get(0) + d[0], a.get(1) + d[1], a.get(2) + d[2]);
                        if (seen.contains(n)) continue;
                        for (var w : works) if (n.equals(List.of(w.x(), w.y(), w.z()))) seen.add(n);
                        if (put.get(n) == dev.primordia.core.galaxy.SiteShapes.Role.AIR && seen.add(n)) next.add(n);
                    }
                }
                for (var w : works) reached &= seen.contains(List.of(w.x(), w.y(), w.z()));
                out &= far >= k.radius + 6;
            }
            check(k.id() + ": every working block can be reached from its middle", reached);
            check(k.id() + ": its ways in run out past its wall", out);
            check(k.id() + ": its blocks lie within its reach", within);
        }
    }

    static void pay() {
        check("the bone field pays 45", HomeFinds.dna(Kind.BONE_FIELD) == 45);
        check("the empty nest pays 30", HomeFinds.dna(Kind.EMPTY_NEST) == 30);
        check("the crashed ship pays 40", HomeFinds.dna(Kind.CRASHED_SHIP) == 40);
        check("the heap pays 130 sneaking and 160 felling", HomeFinds.dna(Kind.BONE_HEAP) == 130 && HomeFinds.dnaFought(Kind.BONE_HEAP) == 160);
        double ratio = HomeFinds.heapRouteRatio();
        check("the heap's routes are within 0.8 to 1.25 (" + String.format("%.2f", ratio) + ")", ratio >= 0.8 && ratio <= 1.25);
        double stage = HomeFinds.stageDna();
        check("finds pay about 555 DNA over the stage (" + (int) stage + ")", stage >= 520 && stage <= 600);
        check("about 11% of the 4,950 to level 5", stage / 4950 >= 0.10 && stage / 4950 <= 0.12);
        double parts = HomeFinds.stageParts();
        check("about 10 parts over the stage (" + parts + ")", parts >= 8 && parts <= 12);
        check("every other kind pays the same either way", HomeFinds.dna(Kind.BONE_FIELD) == HomeFinds.dnaFought(Kind.BONE_FIELD)
                && HomeFinds.dna(Kind.CRASHED_SHIP) == HomeFinds.dnaFought(Kind.CRASHED_SHIP));
    }

    static void bits() {
        int b = 0;
        for (int i = 0; i < 3; i++) b |= HomeFinds.spotBit(i);
        check("the skull is shut with three ribs dug", !HomeFinds.skullOpen(b) && HomeFinds.spots(b) == 3);
        b |= HomeFinds.spotBit(3);
        check("and opens with the fourth", HomeFinds.skullOpen(b) && HomeFinds.spots(b) == 4);
        check("spot bits don't touch the others", !HomeFinds.has(b, HomeFinds.FOUND_BIT) && !HomeFinds.has(b, HomeFinds.SETTLED_BIT) && !HomeFinds.has(b, HomeFinds.SHARE_BIT));
        UUID a = new UUID(1, 2), c = new UUID(3, 4);
        check("a share is the same however often it is asked for", HomeFinds.shareSeed(7, "1,2", a) == HomeFinds.shareSeed(7, "1,2", a));
        check("and each player has their own", HomeFinds.shareSeed(7, "1,2", a) != HomeFinds.shareSeed(7, "1,2", c));
        check("a part you lack comes first", HomeFinds.part(List.of("primordia:b", "primordia:a"), List.of("primordia:c"), 5).map(p -> !p.equals("primordia:c")).orElse(false));
        check("then one to refine", HomeFinds.part(List.of(), List.of("primordia:c"), 5).orElse("").equals("primordia:c"));
        check("then none, and DNA instead", HomeFinds.part(List.of(), List.of(), 5).isEmpty() && HomeFinds.NOTHING_LEFT == 25);
        check("a settled player isn't paid again", !HomeFinds.paid(HomeFinds.SETTLED_BIT, true) && HomeFinds.paid(HomeFinds.FOUND_BIT, true) && !HomeFinds.paid(0, false));
        check("guards go only for the unsettled, or who struck", HomeFinds.goesFor(0, false) && !HomeFinds.goesFor(HomeFinds.SETTLED_BIT, false) && HomeFinds.goesFor(HomeFinds.SETTLED_BIT, true));
        check("a struck guard can't be impressed", !HomeFinds.mayImpress(true) && HomeFinds.mayImpress(false));
        check("guards are tougher by 0.8 for each extra player", HomeFinds.toughness(1) == 1 && Math.abs(HomeFinds.toughness(3) - 2.6) < 1e-9);
    }

    static void heap() {
        var sneak = new HomeFinds.Stealth(true, true, false, false, false, false, false);
        check("sneaking past while it sleeps wakes nothing", !HomeFinds.wakes(sneak, false, 4));
        check("moving near while it looks wakes it", HomeFinds.wakes(sneak, true, 10) && !HomeFinds.wakes(sneak, true, 13));
        var upright = new HomeFinds.Stealth(true, false, false, false, false, false, false);
        check("walking upright within 12 wakes it", HomeFinds.wakes(upright, false, 11) && !HomeFinds.wakes(upright, false, 13));
        var feet = new HomeFinds.Stealth(true, false, false, false, false, true, false);
        check("stealth feet make that 6", HomeFinds.wakes(feet, false, 5) && !HomeFinds.wakes(feet, false, 7));
        var allied = new HomeFinds.Stealth(true, false, true, true, true, false, true);
        check("it never wakes for one Allied with its species", !HomeFinds.wakes(allied, true, 1));
        check("a blow wakes it", HomeFinds.wakes(new HomeFinds.Stealth(false, true, false, false, true, false, false), false, 20));
        long next = HomeFinds.nextStir(1000, 77);
        check("it stirs every 20 to 30 seconds", next - 1000 >= HomeFinds.STIR_MIN && next - 1000 <= HomeFinds.STIR_MAX);
        check("and looks about for 3", HomeFinds.looking(100, 159) && !HomeFinds.looking(100, 160));
        check("felled, another sleeps there ten dawns later", HomeFinds.sleeps(-1, 3) && !HomeFinds.sleeps(5, 14) && HomeFinds.sleeps(5, 15));
        check("the heap pays one of its two ways", HomeFinds.heapPay(0, true) == 150 && HomeFinds.heapPay(0, false) == 120 && HomeFinds.heapPay(HomeFinds.SETTLED_BIT, true) == 0);
        check("its bones lie at 8, 5 and 2 from its head", HomeFinds.BONE_AT.length == 3 && HomeFinds.BONE_AT[0] == 8 && HomeFinds.BONE_AT[2] == 2);
    }

    static void nestAndShip() {
        List<String> roles = List.of("guard", "hauler", "gatherer");
        check("the scarce role is the one with fewest", HomeFinds.scarceRole(roles, Map.of("guard", 2, "hauler", 0, "gatherer", 1)).equals("hauler"));
        check("ties go to role order", HomeFinds.scarceRole(roles, Map.of()).equals("guard"));
        check("a straggler with two pips in the role is picked", HomeFinds.straggler(List.of(1, 2, 1, 0), 2, 9) == 1);
        check("a first nest wants three, else the best", HomeFinds.straggler(List.of(1, 2, 1, 0), 3, 9) == 1 && HomeFinds.straggler(List.of(1, 3, 1, 3), 3, 0) != 0);
        List<int[]> plates = HomeFinds.plates(5, "3,4");
        boolean out = plates.size() == 3;
        for (int[] p : plates) {
            double d = Math.hypot(p[0], p[1]) - (Kind.CRASHED_SHIP.radius - 8);
            out &= d >= HomeFinds.PLATE_MIN - 1 && d <= HomeFinds.PLATE_MAX + 1;
        }
        check("three plates lie 12 to 30 blocks out", out);
        check("plates lie the same for the same find", HomeFinds.plates(5, "3,4").get(1)[0] == plates.get(1)[0]);
        boolean lines = true;
        for (long s = -20; s < 20; s++) lines &= HomeFinds.consoleLine(s) >= 1 && HomeFinds.consoleLine(s) <= 3;
        check("the console writes one of three lines", lines);
    }

    static void camps() {
        check("a tribe's first camp is the armoury, its second the larder", HomeFinds.camp(0) == HomeFinds.Camp.ARMOURY && HomeFinds.camp(1) == HomeFinds.Camp.LARDER);
        check("a camp already near counts as one of the two", HomeFinds.campsNeeded(0) == 2 && HomeFinds.campsNeeded(1) == 1 && HomeFinds.campsNeeded(3) == 0);
        check("camps keep 120 blocks from everything", !HomeFinds.campClear(0, 0, List.of(new int[]{100, 0})) && HomeFinds.campClear(0, 0, List.of(new int[]{121, 0})));
        check("an armoury gives food only when every rack is built", HomeFinds.armouryFood(true) == 0 && HomeFinds.armouryFood(false) == 30);
        check("a won-over outcast joins if there is room, else 15 food", HomeFinds.settledFood(true, true) == 0 && HomeFinds.settledFood(true, false) == 15 && HomeFinds.settledFood(false, true) == 15);
    }

    /** Every working block lies within its kind's reach, or nothing would draw it or answer a click on it. */
    static void reach() {
        boolean inside = true;
        for (HomeFinds.Kind k : HomeFinds.Kind.values())
            for (int turn = 0; turn < 4; turn++)
                for (long seed = 1; seed < 400; seed++)
                    for (var w : dev.primordia.core.home.HomeFindShapes.works(k, seed * 0x9E3779B97F4A7C15L, "k" + seed, turn))
                        if (Math.abs(w.x()) > k.reach() || Math.abs(w.z()) > k.reach()) inside = false;
        check("every working block lies within its find's reach", inside);
    }

    static void campPlacing() {
        boolean inRing = true, same = true;
        for (int i = 0; i < 2; i++)
            for (int k = 0; k < HomeFinds.CAMP_TRIES; k++)
                for (long tribe = 1; tribe < 60; tribe++) {
                    int[] s = HomeFinds.campSpot(99L, tribe * 7919, i, k, 1000, -500);
                    double d = Math.hypot(s[0] - 1000, s[1] + 500);
                    if (d < HomeFinds.CAMP_MIN - 1 || d > HomeFinds.CAMP_MAX + 1) inRing = false;
                    if (!java.util.Arrays.equals(s, HomeFinds.campSpot(99L, tribe * 7919, i, k, 1000, -500))) same = false;
                }
        check("a tribe's camps lie 200 to 450 blocks from its Totem", inRing);
        check("a camp's spot is the same for the same tribe", same);
        check("a camp within 450 blocks counts as near", HomeFinds.campNear(450, 0, 0, 0) && !HomeFinds.campNear(451, 0, 0, 0));
        int won = HomeFinds.SETTLED_BIT | HomeFinds.WON_BIT, driven = HomeFinds.SETTLED_BIT;
        check("won camps lean Welcoming, driven-off ones Aggressive", HomeFinds.lean(List.of(won, won, driven)) == 1 && HomeFinds.lean(List.of(driven)) == -1
                && HomeFinds.lean(List.of(HomeFinds.WON_BIT)) == 0);
        java.util.Map<dev.primordia.core.tribe.RivalTribe.Route, Integer> tie = java.util.Map.of(dev.primordia.core.tribe.RivalTribe.Route.RAID, 2, dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 2);
        check("a tie with no camps is Industrious", dev.primordia.core.tribe.TribeCard.decide(tie, 0).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS);
        check("camps break a tie between raiding and the trials", dev.primordia.core.tribe.TribeCard.decide(tie, 1).orElseThrow() == dev.primordia.core.tribe.TribeCard.FRIENDLY
                && dev.primordia.core.tribe.TribeCard.decide(tie, -1).orElseThrow() == dev.primordia.core.tribe.TribeCard.AGGRESSIVE);
        java.util.Map<dev.primordia.core.tribe.RivalTribe.Route, Integer> clear = java.util.Map.of(dev.primordia.core.tribe.RivalTribe.Route.RAID, 3, dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 1);
        check("camps change nothing without a tie", dev.primordia.core.tribe.TribeCard.decide(clear, 1).orElseThrow() == dev.primordia.core.tribe.TribeCard.AGGRESSIVE);
    }

    static void spice() {
        check("a store up to 20 shows the low plume, up to 40 the middle, more the high", HomeFinds.plume(20) == 0 && HomeFinds.plume(21) == 1
                && HomeFinds.plume(40) == 1 && HomeFinds.plume(60) == 2);
        check("the plume's heights rise", HomeFinds.PLUME[0] < HomeFinds.PLUME[1] && HomeFinds.PLUME[1] < HomeFinds.PLUME[2]);
        check("the vent mound peaks at its middle and ends at its edge", HomeFinds.vent(0, 0) == HomeFinds.VENT_TOP && HomeFinds.vent(HomeFinds.VENT_REACH, 0) >= 1
                && HomeFinds.vent(HomeFinds.VENT_REACH + 1, 0) == 0 && HomeFinds.vent(4, 4) == 0);
        check("the Gold wellspring is the Spice wellspring now", dev.primordia.core.civ.Wellsprings.Kind.GOLD.displayName.equals("Spice wellspring")
                && dev.primordia.core.civ.Wellsprings.Kind.byId("gold") == dev.primordia.core.civ.Wellsprings.Kind.GOLD);
    }

    public static void main(String[] args) {
        spice();
        reach();
        campPlacing();
        deck();
        grid();
        seaAndCaves();
        hollows();
        pay();
        bits();
        heap();
        nestAndShip();
        camps();
        System.out.println("Home find tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
