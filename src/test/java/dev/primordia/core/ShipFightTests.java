package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.voyage.SpaceTuning;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.fight.Bounties;
import dev.primordia.core.voyage.fight.DropRules;
import dev.primordia.core.voyage.fight.FightModel;
import dev.primordia.core.voyage.fight.FoeState;
import dev.primordia.core.voyage.fight.ShipMind;
import dev.primordia.core.voyage.ship.HullWear;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.fight.NpcShips;
import dev.primordia.core.voyage.fight.RaidRules;
import dev.primordia.core.voyage.fight.PlaceStrength;
import dev.primordia.core.voyage.fight.RankScale;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.fight.SpacingRules;
import dev.primordia.core.voyage.fight.StarWar;
import dev.primordia.core.voyage.fight.PeaceLayout;
import dev.primordia.core.voyage.fight.PeaceRules;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.core.voyage.ship.ShipClass;

import java.util.List;
import java.util.Random;

/** Dependency-free checks for ship fights: Spore's money drop, and later the ship mind, aimed fire and adrift. Run with {@code ./gradlew shipFightTests}. */
public final class ShipFightTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        kinds();
        fleets();
        spacing();
        starWar();
        dropChances();
        dropSizes();
        dropGrowsWithStrengthOnly();
        dropBelowTakenWhole();
        raidKinds();
        targets();
        raidMix();
        placeStrength();
        stops();
        bounties();
        peace();
        peaceWords();
        flyingPack();
        towersAndCases();
        strength();
        minds();
        fightBands();
        stopping();
        crewed();
        aimedFire();
        adrift();
        boarding();
        advice();
        wear();
        System.out.println("Ship fight tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Marks where shots land, on every starter ship: on the side they came from, cut to the hull, gone once it is mended. */
    static void wear() {
        for (dev.primordia.core.voyage.Hull h : dev.primordia.core.voyage.Hull.values()) {
            var m = dev.primordia.core.voyage.ShipMesh.model(dev.primordia.core.voyage.ship.ShipLayout.starter(h));
            var quads = HullWear.quads(m);
            int missed = 0, wrong = 0, bare = 0, over = 0;
            for (float[] way : new float[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}, {0.6f, 0.5f, 0.62f}}) for (int i = 0; i < 20; i++) {
                HullWear.Spot at = HullWear.land(quads, way, new Random(i));
                if (at == null) {
                    missed++;
                    continue;
                }
                if (at.n()[0] * way[0] + at.n()[1] * way[1] + at.n()[2] * way[2] <= 0) wrong++;
                var laid = HullWear.lay(new HullWear.Scar(at, i % HullWear.LOOKS, i % 4, 0), quads);
                if (laid.isEmpty()) bare++;
                for (var q : laid) for (var c : q) if (c.u() < -1e-3 || c.u() > 1.001 || c.v() < -1e-3 || c.v() > 1.001) over++;
            }
            check(h + ": a shot lands on the side it came from, and its mark lies on the hull", missed == 0 && wrong == 0 && bare == 0 && over == 0);
            int most = HullWear.most(m.frame());
            HullWear w = new HullWear();
            w.tick(5, 1, 1, most, () -> quads);
            check(h + ": a whole ship has no marks and its lamps are steady", w.scars().isEmpty() && w.lamps(0) == 1);
            w.struck(new float[]{1, 0, 0});
            w.tick(5, 0.9f, 1, most, () -> quads);
            var hit = w.takeFresh();
            check(h + ": a hit is told once, with what it took", hit.size() == 1 && hit.get(0).spot() != null && Math.abs(hit.get(0).share() - 0.1f) < 1e-3 && w.takeFresh().isEmpty());
            w.warded(new float[]{0, 0, 1});
            w.tick(5, 0.9f, 0, most, () -> quads);
            hit = w.takeFresh();
            check(h + ": a shield that breaks says so, and marks nothing", hit.size() == 1 && hit.get(0).spot() == null && hit.get(0).broke());
            boolean dim = false;
            for (int i = 0; i < 200; i++) {
                w.tick(5, 0.1f, 0, most, () -> quads);
                dim |= w.lamps(0) < 0.6f;
            }
            check(h + ": nearly gone, it wears its marks and its lamps fail", w.scars().size() == HullWear.marks(0.1f, most) && dim);
            w.tick(5, 1, 1, most, () -> quads);
            check(h + ": mended, it is clean", w.scars().isEmpty());
        }
        for (int c : HullWear.soot()) if ((c >> 8 & 255) > 128) throw new AssertionError("Soot never brightens");
    }

    /** What a crew is told to do about the ship they fight: every line has its words. */
    static void advice() {
        var hull = dev.primordia.core.voyage.fight.AimRules.Aim.HULL;
        var engines = dev.primordia.core.voyage.fight.AimRules.Aim.ENGINES;
        check("shield first, then the choice, then the engines", FoeState.FIGHTING.advice(true, true, hull, true).equals("shield")
                && FoeState.FIGHTING.advice(false, true, hull, true).equals("open") && FoeState.FIGHTING.advice(false, true, engines, true).equals("engines"));
        check("a ship that can't be disabled is only shot down", FoeState.FIGHTING.advice(false, false, engines, true).equals("hull"));
        check("out of range comes before all but a beaten ship", FoeState.RUNNING.advice(false, true, hull, false).equals("out_of_range") && FoeState.ADRIFT.advice(false, true, hull, false).equals("adrift"));
        check("the most settled state wins", FoeState.of(false, true, false, true, true, true, true, true) == FoeState.ADRIFT && FoeState.of(false, false, false, false, false, true, true, true) == FoeState.COVERED && FoeState.of(false, false, false, false, false, false, false, false) == FoeState.FIGHTING);
        check("a mending ship stays in a plain cannon's range", ShipMind.MEND_RANGE < dev.primordia.core.voyage.BeltRules.tool(dev.primordia.core.voyage.ShipPart.PULSE_CANNON).range());
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (FoeState s : FoeState.values()) for (int i = 0; i < 16; i++) {
            String key = "primordia.ui.voyage.foe." + s.advice((i & 1) != 0, (i & 2) != 0, (i & 4) != 0 ? engines : hull, (i & 8) != 0);
            if (!lang.contains('"' + key + '"')) check("words for " + key, false);
        }
    }

    /** Taking a star: bombs, the white flag, sparing or destroying a city, and an empire that gives up. */
    static void starWar() {
        var town = dev.primordia.core.civ.CitySize.TOWN;
        var city = dev.primordia.core.civ.CitySize.CITY;
        StarWar.Siege s = new StarWar.Siege();
        int n = 0;
        while (s.bomb("a", town, 1, n) == StarWar.Hit.HURT) n++;
        check("a town gives up at its last bomb", n + 1 == StarWar.bombs(town, 1) && s.flag().equals("a"));
        check("a won star pays half for three days, or until four soldiers are there", StarWar.unrest(0, 0) == 3 && StarWar.unrest(2, 3) == 1 && StarWar.unrest(3, 0) == 0
                && StarWar.unrest(0, 4) == 0 && StarWar.half(7) == 4 && StarWar.half(1) == 1 && StarWar.half(0) == 0);
        check("not won while the smoke is fresh", !s.won(n + StarWar.HOLD_SECONDS - 1) && s.won(n + StarWar.HOLD_SECONDS));
        check("nobody else's bombs fall on it then", s.bomb("b", town, 1, n + 1) == StarWar.Hit.ANOTHERS && s.won(n + StarWar.HOLD_SECONDS));
        check("a bomb under the flag starts the wait again", s.bomb("a", town, 1, n + 5) == StarWar.Hit.UNDER_FLAG && !s.won(n + StarWar.HOLD_SECONDS) && s.won(n + 5 + StarWar.HOLD_SECONDS));
        for (int i = 2; i < StarWar.razes(town); i++) check("it stands yet", s.bomb("a", town, 1, n + 5 + i) == StarWar.Hit.UNDER_FLAG);
        check("and then it is destroyed", s.bomb("a", town, 1, n + 12) == StarWar.Hit.DESTROYED);

        StarWar.Siege two = new StarWar.Siege();
        for (int i = 0; i < 6; i++) { two.bomb("a", town, 1, i); two.bomb("b", town, 1, i); }
        check("two towns' bombs are counted apart", two.flag().isEmpty() && two.worn("a", town, 1) == 0.75);
        two.knock(2, 5);
        check("an engine is out for half a minute", !two.stands(2, 34) && two.stands(2, 35) && two.stands(1, 6));
        check("left alone, a city mends", !two.quiet(64) && two.quiet(65) && two.worn("a", town, 1) == 0);
        check("a walled city takes more, and more by rank", StarWar.bombs(city, 1) > StarWar.bombs(town, 1) && StarWar.bombs(city, 10) == 22 && StarWar.bombs(town, 10) == 13);
        check("half a bought star's cities stay", StarWar.kept(1) == 1 && StarWar.kept(2) == 1 && StarWar.kept(3) == 2);
        check("an empire gives up only when it has lost as much as it has left", StarWar.givesUp(2, 3) == 0 && StarWar.givesUp(3, 3) == 0.5 && StarWar.givesUp(9, 1) == 0.9 && StarWar.givesUp(4, 0) == 0);
    }

    /** The empires' own ships: who they fight, how many there are, and the merchants' timetable. */
    static void fleets() {
        var band = dev.primordia.core.social.Reputation.Band.HOSTILE;
        check("at war or hostile, they come", FleetRules.hostile(Stance.WAR, null) && FleetRules.hostile(Stance.NEUTRAL, band));
        check("nobody else", !FleetRules.hostile(Stance.ALLIED, band) && java.util.Arrays.stream(dev.primordia.core.social.Reputation.Band.values())
                .filter(b -> b != band).noneMatch(b -> FleetRules.hostile(Stance.NEUTRAL, b)));
        check("two ships circle a planet, and three where ships are tougher", PlaceStrength.guards(0) == 2 && PlaceStrength.guards(1) == 2 && PlaceStrength.guards(2) == 3 && PlaceStrength.guards(PlaceStrength.MOST) == 3);
        check("pilots share eight allied ships, one each at least", FleetRules.friends(1) == 8 && FleetRules.friends(3) == 2 && FleetRules.friends(20) == 1);
        check("a larger empire's ship is stronger", FleetRules.allyStrength(1) < FleetRules.allyStrength(2) && FleetRules.allyStrength(4) == 1.5);
        check("never more than eight about one place", FleetRules.room(3, 6) == 2 && FleetRules.room(3, 8) == 0 && FleetRules.room(3, 20) == 0 && FleetRules.room(3, 0) == 3);
        check("one lost ship is built again each half minute", FleetRules.rebuilt(29, 2) == 0 && FleetRules.rebuilt(30, 2) == 1 && FleetRules.rebuilt(600, 2) == 2);
        check("no merchant with one planet", FleetRules.merchant(5, 1, 0).isEmpty());
        long round = (FleetRules.LEG_TICKS + FleetRules.WAIT_TICKS) * 3;
        boolean smooth = true, same = true;
        java.util.Set<Integer> from = new java.util.HashSet<>();
        for (long t = 0; t < round; t += 20) {
            var a = FleetRules.merchant(77, 3, t);
            same &= a.equals(FleetRules.merchant(77, 3, t + round));
            a.ifPresent(l -> from.add(l.from()));
            var b = FleetRules.merchant(77, 3, t + 20);
            if (a.isPresent() && b.isPresent()) smooth &= a.get().to() == b.get().to() && b.get().along() > a.get().along();
        }
        check("a merchant calls at each planet in turn, on a timetable", smooth && same && from.size() == 3);
    }

    /** Ships that fly themselves never share a place: even places on a circle, and giving way when sent to one spot. */
    static void spacing() {
        double clear = SpacingRules.clear(7, 7), least = 1e9;
        for (int n = 2; n <= 8; n++) {
            double r = SpacingRules.ring(8, n, clear);
            for (int i = 0; i < n; i++) for (int j = 0; j < i; j++) {
                double a = SpacingRules.angle(1.7, i, n), b = SpacingRules.angle(1.7, j, n);
                least = Math.min(least, r * Math.hypot(Math.cos(a) - Math.cos(b), Math.sin(a) - Math.sin(b)));
            }
        }
        check("two to eight ships have room on their circle: " + least, least >= clear - 1e-6 && SpacingRules.ring(8, 1, clear) == 8);

        // Four ships start in one place and are all sent to the same spot.
        double[][] at = new double[4][2], v = new double[4][3];
        double shake = 0;
        for (int t = 0; t < 1200; t++) for (int i = 0; i < 4; i++) {
            double dx = 30 - at[i][0], dz = -at[i][1], d = Math.hypot(dx, dz), k = d < 1 ? 0 : Math.min(0.55, d * 0.1) / d;
            double[] want = {dx * k, 0, dz * k};
            for (int j = 0; j < i; j++) want = SpacingRules.giveWay(want, at[i][0] - at[j][0], at[i][1] - at[j][1], clear, 0.55, i * 17);
            for (int a = 0; a < 3; a++) v[i][a] += (want[a] - v[i][a]) * 0.1;
            at[i][0] += v[i][0];
            at[i][1] += v[i][2];
            if (t > 1000) shake = Math.max(shake, Math.hypot(v[i][0], v[i][2]));
        }
        double near = 1e9;
        for (int i = 0; i < 4; i++) for (int j = 0; j < i; j++) near = Math.min(near, Math.hypot(at[i][0] - at[j][0], at[i][1] - at[j][1]));
        check("sent to one spot, they stop beside each other: " + near, near >= clear * 0.8);
        check("the first of them gets there: " + at[0][0], Math.abs(at[0][0] - 30) < 2);
        check("and they hang still: " + shake, shake < 0.1);
        double[] free = {0.3, 0.1, 0};
        check("a ship with room flies as it would", SpacingRules.giveWay(free, clear, 0, clear, 0.55, 0) == free);
    }

    static void kinds() {
        boolean ok = true;
        for (ShipKind k : ShipKind.values()) ok &= ShipKind.byId(k.id).orElseThrow() == k;
        check("every kind is found by its id", ok && ShipKind.byId("great_gun").isEmpty());
        check("classes: merchant and gunship B, flagship C, the rest A", ShipKind.MERCHANT.shipClass == ShipClass.B && ShipKind.GUNSHIP.shipClass == ShipClass.B
                && ShipKind.FLAGSHIP.shipClass == ShipClass.C && ShipKind.FIGHTER.shipClass == ShipClass.A && ShipKind.RAIDER.shipClass == ShipClass.A);
    }

    static void dropChances() {
        check("chances by kind, as the design sets them", DropRules.chance(ShipKind.FIGHTER) == 0.25 && DropRules.chance(ShipKind.BOMBER) == 0.40
                && DropRules.chance(ShipKind.RAIDER) == 0.60 && DropRules.chance(ShipKind.INTERCEPTOR) == 0.30 && DropRules.chance(ShipKind.GUNSHIP) == 0.50
                && DropRules.chance(ShipKind.FLAGSHIP) == 1.0 && DropRules.chance(ShipKind.MERCHANT) == 0.0);
        for (ShipKind k : ShipKind.values()) {
            Random r = new Random(7);
            int hits = 0, n = 20000;
            for (int i = 0; i < n; i++) if (DropRules.roll(k, 0, r) > 0) hits++;
            check(k.id + " drops about as often as its chance", Math.abs(hits / (double) n - DropRules.chance(k)) < 0.015);
        }
        Random r = new Random(1);
        boolean never = true;
        for (int i = 0; i < 2000; i++) never &= DropRules.roll(ShipKind.MERCHANT, DropRules.MAX_STEP, r) == 0;
        check("a merchant never drops money (it drops cargo)", never);
        never = true;
        for (int i = 0; i < 200; i++) never &= DropRules.roll(ShipKind.FIGHTER, 2, 0.0, r) == 0;
        check("a chance of 0 drops nothing", never);
    }

    static void dropSizes() {
        int[] low = {1_000, 1_500, 2_500, 4_000, 6_000, 8_500}, high = {10_000, 12_000, 15_000, 20_000, 30_000, 50_000};
        for (int step = 0; step <= DropRules.MAX_STEP; step++) check("Spore's least and most at step " + step,
                DropRules.least(step) == Math.max(1, SpaceTuning.small(low[step])) && DropRules.most(step) == SpaceTuning.small(high[step]));
        check("a drop is 1,000 to 10,000 at the first step and 8,500 to 50,000 at the top", DropRules.least(0) == SpaceTuning.small(1_000) && DropRules.most(0) == SpaceTuning.small(10_000)
                && DropRules.least(DropRules.MAX_STEP) == SpaceTuning.small(8_500) && DropRules.most(DropRules.MAX_STEP) == SpaceTuning.small(50_000) && DropRules.MAX_STEP == 5);
        check("a drop is a third of a strongbox, a whole number, at least 1", DropRules.size(9) == 3 && DropRules.size(10) == 3 && DropRules.size(1) == 1 && DropRules.size(0) == 1);
        for (ShipKind k : ShipKind.values()) {
            if (DropRules.chance(k) == 0) continue;
            for (int step = 0; step <= DropRules.MAX_STEP; step++) {
                Random r = new Random(step * 31L + k.ordinal());
                boolean in = true;
                int lo = Integer.MAX_VALUE, hi = 0;
                for (int i = 0; i < 4000; i++) {
                    int n = DropRules.roll(k, step, 1.0, r);
                    in &= n >= DropRules.least(step) && n <= DropRules.most(step);
                    lo = Math.min(lo, n);
                    hi = Math.max(hi, n);
                }
                check(k.id + " step " + step + " drops stay in range and come near both ends", in && lo < DropRules.least(step) * 1.05 && hi > DropRules.most(step) * 0.98);
            }
        }
        check("steps out of range are brought in", DropRules.least(-3) == DropRules.least(0) && DropRules.most(99) == DropRules.most(DropRules.MAX_STEP));
    }

    /** The rule reads only the ship's kind and its owners' step: there is no input for the player, their ship or party. */
    static void dropGrowsWithStrengthOnly() {
        boolean grows = true;
        for (ShipKind k : ShipKind.values()) {
            if (DropRules.chance(k) == 0) continue;
            for (int step = 1; step <= DropRules.MAX_STEP; step++) {
                grows &= DropRules.least(step) >= DropRules.least(step - 1) && DropRules.most(step) >= DropRules.most(step - 1);
                grows &= mean(k, step) > mean(k, step - 1);
            }
        }
        check("the average drop grows with every strength step, and the ends never shrink", grows);
        Random a = new Random(5), b = new Random(5);
        boolean same = true;
        for (int i = 0; i < 500; i++) same &= DropRules.roll(ShipKind.GUNSHIP, 2, a) == DropRules.roll(ShipKind.GUNSHIP, 2, b);
        check("the same roll gives the same drop: nothing else goes in", same);
    }

    /** Destroying always pays less than the whole strongbox a taken ship gives (design 6.4, test 2, the drop's side). */
    static void dropBelowTakenWhole() {
        boolean below = true;
        for (int step = 0; step <= DropRules.MAX_STEP; step++) {
            Random a = new Random(step), b = new Random(step);
            for (int i = 0; i < 500; i++) below &= DropRules.size(DropRules.strongbox(step, a)) * DropRules.BOX_TIMES == DropRules.strongbox(step, b);
        }
        check("a ship shot down pays a third of what the same ship pays taken whole", below);
        // A Corsair's average worth a kill, beside a star: pocket change, as in Spore.
        double perKill = DropRules.chance(ShipKind.FIGHTER) * mean(ShipKind.FIGHTER, 0);
        check("a Corsair fighter pays about 1,400 of Spore's coins a kill on average (" + Math.round(perKill) + ")", perKill > SpaceTuning.small(100_000) / 80.0 && perKill < SpaceTuning.small(100_000) / 66.0);
    }

    /** Brief W1's three kinds, from their data files, beside a Corsair's numbers. */
    static void raidKinds() {
        NpcShip f = NpcShips.of(ShipKind.FIGHTER), b = NpcShips.of(ShipKind.BOMBER), r = NpcShips.of(ShipKind.RAIDER);
        check("each bundled file is its own kind", f.kind() == ShipKind.FIGHTER && b.kind() == ShipKind.BOMBER && r.kind() == ShipKind.RAIDER);
        check("hulls and pools at step 0 (design 4.7): fighter 90/40, bomber 160/120, raider 100/30", f.hull() == 90 && f.shield() == 40
                && b.hull() == 160 && b.shield() == 120 && r.hull() == 100 && r.shield() == 30);
        check("fighters are fast, bombers slow", f.speed() > r.speed() && r.speed() > b.speed());
        check("a fighter fires every 50 ticks", f.fireTicks() == 50 && f.accuracy() > 0 && f.accuracy() <= 1);
        check("bombers drop a charge every 6 seconds; nobody else does", b.chargeSeconds() == 6 && b.chargeHits() > 0 && f.chargeSeconds() == 0 && r.chargeSeconds() == 0);
        check("a raider holds over the store 20 seconds", r.holdSeconds() == 20 && f.holdSeconds() == 0 && b.holdSeconds() == 0);
        boolean all = true;
        for (ShipKind k : ShipKind.values()) all &= NpcShips.of(k).kind() == k;
        check("every kind has its own file", all);
        boolean refused = false;
        try {
            NpcShip.read(JsonParser.parseString("{\"kind\":\"fighter\",\"hull\":0,\"speed\":1,\"weapon\":{\"damage\":1,\"every\":10},\"targets\":[\"ships\"]}"));
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        boolean refused2 = false;
        try {
            NpcShip.read(JsonParser.parseString("{\"kind\":\"tank\",\"hull\":1,\"speed\":1,\"weapon\":{\"damage\":1,\"every\":10},\"targets\":[\"ships\"]}"));
        } catch (IllegalArgumentException e) {
            refused2 = true;
        }
        check("a file with no hull, or a kind that doesn't exist, is refused", refused && refused2);
    }

    static void targets() {
        NpcShip f = NpcShips.of(ShipKind.FIGHTER), b = NpcShips.of(ShipKind.BOMBER), r = NpcShips.of(ShipKind.RAIDER);
        check("fighters go for ships first, then turrets", f.first() == NpcShip.Target.SHIPS && f.goesFor(NpcShip.Target.TURRETS) && !f.goesFor(NpcShip.Target.STORE));
        check("bombers go for buildings, then turrets, never ships", b.first() == NpcShip.Target.BUILDINGS && b.goesFor(NpcShip.Target.TURRETS) && !b.goesFor(NpcShip.Target.SHIPS));
        check("raiders go for the store and nothing else", r.targets().equals(List.of(NpcShip.Target.STORE)));
    }

    static void raidMix() {
        java.util.Random r = new java.util.Random(5);
        boolean oneRaider = true, room = true, inRange = true;
        int[] least = new int[11], most = new int[11];
        java.util.Arrays.fill(least, 99);
        for (int rank = 1; rank <= 10; rank++) for (int i = 0; i < 300; i++) {
            List<ShipKind> raid = RankScale.colonyRaid(rank, r);
            long fighters = raid.stream().filter(k -> k == ShipKind.FIGHTER).count(), bombers = raid.stream().filter(k -> k == ShipKind.BOMBER).count();
            oneRaider &= raid.stream().filter(k -> k == ShipKind.RAIDER).count() == 1;
            room &= raid.size() <= FleetRules.MOST_SHIPS;
            inRange &= fighters >= RankScale.fighters(rank)[0] && fighters <= RankScale.fighters(rank)[1] && bombers >= RankScale.bombers(rank)[0] && bombers <= RankScale.bombers(rank)[1];
            least[rank] = Math.min(least[rank], raid.size());
            most[rank] = Math.max(most[rank], raid.size());
        }
        check("a raid has one raider, and never more ships than there is room for", oneRaider && room && inRange);
        boolean grows = true;
        for (int rank = 2; rank <= 10; rank++) grows &= least[rank] >= least[rank - 1] && most[rank] >= most[rank - 1];
        check("raids grow with rank, from a fighter or two and a raider (" + most[10] + " at the top)", grows && most[1] == 3 && least[1] == 2 && most[10] == 8);
        check("a beginner's raid has no bomber", RankScale.bombers(1)[1] == 0 && RankScale.bombers(3)[1] == 1);
        check("strength runs from the first step at rank 1 to the last at 10", RankScale.step(1) == 0 && RankScale.step(10) == DropRules.MAX_STEP && RankScale.step(0) == 0 && RankScale.step(99) == DropRules.MAX_STEP);
        check("a raid nobody met takes a quarter at most, and an eighth of that at first", Math.abs(RankScale.taken(1) - 0.25 / 8) < 1e-9 && RankScale.taken(10) == 0.25);
    }

    /** Ships are as tough as the place, and a captain who belongs there takes about as long over them as a beginner does near home. */
    static void placeStrength() {
        check("near home ships are at their plainest", PlaceStrength.step(0, 0) == 0 && PlaceStrength.step(20, 0) == 0);
        check("a level 3 drive's stars are a step up, and the far ones two", PlaceStrength.step(34, 0) == 1 && PlaceStrength.step(64, 0) == 1 && PlaceStrength.step(65, 0) == 2 && PlaceStrength.step(9999, 0) == 2);
        check("no empire is one win away from being tougher when it begins", dev.primordia.core.galaxy.EmpireGen.MAX_START + 1 < PlaceStrength.BIG_EMPIRE);
        check("a big empire's are a step more, to the top one", PlaceStrength.step(34, PlaceStrength.BIG_EMPIRE) == 2 && PlaceStrength.step(500, 90) == PlaceStrength.MOST && PlaceStrength.MOST < DropRules.MAX_STEP);
        List<NpcShip> pair = List.of(NpcShips.of(ShipKind.FIGHTER), NpcShips.of(ShipKind.FIGHTER)), three = List.of(NpcShips.of(ShipKind.INTERCEPTOR), NpcShips.of(ShipKind.INTERCEPTOR), NpcShips.of(ShipKind.INTERCEPTOR));
        FightModel.Crew alone = FightModel.Crew.ALONE, crew = new FightModel.Crew(4, 3, true);
        FightModel.Outcome first = FightModel.fight(pair, ShipClass.A, 0, 1, alone), mid = FightModel.fight(pair, ShipClass.B, 1, 2, alone), far = FightModel.fight(pair, ShipClass.C, 2, 2, crew);
        check("a starter ship beats a pair near home (" + first.hullLeft() + " of its hull left)", first.hullLeft() > 0.4 && FightModel.fight(pair, ShipClass.A, 0).hullLeft() > 0.4);
        check("a middling ship takes no longer over a pair in the middle ring (" + mid.total() + " s against " + first.total() + ")", mid.total() <= first.total() * 1.2 && mid.hullLeft() > 0.4);
        check("nor the best one far out (" + far.total() + " s)", far.total() <= first.total() * 1.2 && far.total() >= first.total() / 2 && far.hullLeft() > 0.4);
        check("a starter that goes there is outmatched", FightModel.fight(pair, ShipClass.A, 2, 1, alone).hullLeft() < 0.4);
        check("three of the Gloam's beat a class B ship that comes alone, and not the best there is", FightModel.fight(three, ShipClass.B, PlaceStrength.GLOAM, 2, alone).hullLeft() == 0 && FightModel.fight(three, ShipClass.C, PlaceStrength.GLOAM, 2, crew).hullLeft() > 0.4);
        check("with two allies that take one each, the last is any ship's to beat", java.util.Arrays.stream(ShipClass.values()).allMatch(c -> FightModel.fight(three.subList(0, 1), c, PlaceStrength.GLOAM, 1, alone).hullLeft() > 0.3));
    }

    /** The Crossing's stops. */
    static void stops() {
        check("three rise for one pilot, and one more for each friend, to five", StopRules.rise(1) == 3 && StopRules.rise(2) == 4 && StopRules.rise(3) == 5 && StopRules.rise(9) == StopRules.MOST);
        long ran = java.util.stream.LongStream.range(0, 800).filter(t -> !StopRules.held(t)).count();
        check("a plain drive takes 40 seconds near an interceptor", ran == 160 && StopRules.left(160, true) == 800 && StopRules.left(160, false) == 160);
        check("each ally takes one", StopRules.faced(3, 2) == 1 && StopRules.faced(3, 5) == 0);
        // Running: nobody shoots back for 40 seconds.
        double shot = 3 * FightModel.perSecond(NpcShips.of(ShipKind.INTERCEPTOR)) * 40;
        for (ShipClass c : ShipClass.values()) {
            double left = FightModel.fight(new double[]{40}, new double[]{shot / 40}, FightModel.playerHull(c), dev.primordia.core.voyage.ship.Combat.capacity(FightModel.PLAYER_WARD, FightModel.playerHull(c))).hull() / FightModel.playerHull(c);
            check("running from three leaves a plain class " + c + " " + left + " of its hull", c == ShipClass.A ? left < 0.2 : c == ShipClass.B ? left < 0.6 : left < 0.8);
        }
    }

    static void bounties() {
        java.util.Set<String> names = new java.util.HashSet<>();
        boolean near = true;
        for (int i = 0; i < 200; i++) {
            names.add(Bounties.captain(i, 7));
            near &= Bounties.pick(3, i, 1, 2) < 3 && Bounties.pick(50, i, 1, 2) < Bounties.NEAREST;
        }
        check("captains have names of their own, the same each time", names.size() > 60 && Bounties.captain(5, 7).equals(Bounties.captain(5, 7)));
        check("a bounty is at one of the nearest stars", near);
        check("a flagship party as the design has it", FightModel.BANDS.stream().anyMatch(b -> b.party().size() == Bounties.PARTY.size() && b.party().containsAll(Bounties.PARTY)));
    }

    static void peace() {
        int most = (Deals.GLOAM_PEACE - Deals.GLOAM_LEAST) / Deals.GLOAM_LOT;
        check("lots make peace cheaper until the floor", PeaceRules.cheaper(0) && PeaceRules.cheaper(most - 1) && !PeaceRules.cheaper(most));
        check("allies stay at home through the peace and the day it ends", PeaceRules.grounded(true, -1, 5) && PeaceRules.grounded(false, 5, 5) && !PeaceRules.grounded(false, 5, 6) && !PeaceRules.grounded(false, -1, 5));
    }

    /** The war or peace screen's words fit, in the smallest window and up. */
    static void peaceWords() throws Exception {
        UiFont font = new UiFont("body");
        for (int w : new int[]{427, 480, 639, 640, 854, 960}) {
            boolean narrow = PeaceLayout.narrow(w);
            String end = narrow ? ".short" : "", at = "voyage.peace.";
            double war = PeaceLayout.war(w), peace = PeaceLayout.peace(w), last = PeaceLayout.end(w);
            List<String> bad = new java.util.ArrayList<>();
            for (String k : List.of("allies", "stop", "tank", "others")) if (PeaceLayout.EDGE + font.width(font.tr(at + k + end)) + 4 > war) bad.add(k);
            for (String s : List.of(font.tr(at + "allies.war" + end, 5), font.tr(at + "allies.one" + end), font.tr(at + "allies.none" + end), font.tr(at + "stop.war" + end, 5),
                    font.tr(at + "tank.war" + end), font.tr(at + "others.war" + end))) if (war + font.width(s) + 4 > peace) bad.add(s);
            for (String s : List.of(font.tr(at + "allies.peace" + end), font.tr(at + "allies.nobody" + end), font.tr(at + "stop.peace" + end), font.tr(at + "tank.peace" + end),
                    font.tr(at + "others.peace" + end, -20))) if (peace + font.width(s) > last) bad.add(s);
            // "Leave" and "Trade and talk" stand beside the table's first row.
            double side = w - PeaceLayout.EDGE - font.width(font.tr(at + "leave")) - 14 - font.width(font.tr(at + "talk"));
            if (peace + font.width(font.tr(at + "peace")) + 4 > side) bad.add("leave");
            // The buttons at the end, and the lines before them.
            double x = w - PeaceLayout.EDGE - font.width(font.tr(at + "make")) - 15 - font.width(font.tr(at + "stay")) - PeaceLayout.GAP;
            if (!narrow) x -= font.width(font.tr(at + "give")) + PeaceLayout.GAP;
            String costs = font.tr(at + "peace") + font.tr(at + (narrow ? "costs.short" : "costs"), "60,000", "1,000", "30,000");
            if (PeaceLayout.EDGE + font.width(costs) + 7 > x - 8) bad.add(costs + " " + font.width(costs) + " of " + (x - 8));
            if (!narrow && PeaceLayout.EDGE + font.width(font.tr(at + "line.any_day")) > x - 8) bad.add("line.any_day");
            for (String s : List.of("war", "peace", "made", "ended", "gift")) if (font.width(font.tr(at + "say." + s)) + 22 > w - 2 * PeaceLayout.EDGE) bad.add("say." + s);
            check("the war or peace screen's words fit in " + w + ": " + bad, bad.isEmpty());
        }
    }

    static void flyingPack() {
        check("Corsairs met in flight are fighters", RaidRules.flyingPack(3, false).equals(List.of(ShipKind.FIGHTER, ShipKind.FIGHTER, ShipKind.FIGHTER)));
        check("with spice aboard one of them is a raider", RaidRules.flyingPack(3, true).equals(List.of(ShipKind.FIGHTER, ShipKind.FIGHTER, ShipKind.RAIDER))
                && RaidRules.flyingPack(1, true).equals(List.of(ShipKind.RAIDER)));
        check("a lone pilot's budget is two fighters, each more ship adds one, four at most", RaidRules.budget(1) == 2 * RaidRules.threat(ShipKind.FIGHTER)
                && RaidRules.budget(2) == 3 * RaidRules.threat(ShipKind.FIGHTER) && RaidRules.budget(9) == 4 * RaidRules.threat(ShipKind.FIGHTER));
        check("heavier kinds take more of the budget", RaidRules.withinBudget(List.of(ShipKind.INTERCEPTOR, ShipKind.FIGHTER, ShipKind.FIGHTER), 4)
                .equals(List.of(ShipKind.INTERCEPTOR)) && RaidRules.withinBudget(List.of(ShipKind.FIGHTER, ShipKind.RAIDER), 4).size() == 2
                && RaidRules.withinBudget(List.of(ShipKind.GUNSHIP), 4).isEmpty());
        check("the pack's size is the same, spice or not", RaidRules.flyingPack(2, true).size() == 2 && RaidRules.flyingPack(0, true).isEmpty());
    }

    static void towersAndCases() {
        check("a watchtower stands until its third charge", RaidRules.towerStands(0) && RaidRules.towerStands(2) && !RaidRules.towerStands(3));
        check("a dropped case: the robbed team at once, anyone after 5 minutes", RaidRules.mayOpen(true, 0) && !RaidRules.mayOpen(false, 0)
                && !RaidRules.mayOpen(false, 299) && RaidRules.mayOpen(false, 300));
        check("a case outlasts its team-only time", RaidRules.CASE_LASTS > RaidRules.CASE_TEAM_SECONDS);
    }

    static void strength() {
        NpcShip f = NpcShips.of(ShipKind.FIGHTER);
        double[] curve = {1, 1.5, 2.5, 4, 6, 8};
        boolean spores = true, grows = true;
        for (int st = 0; st <= DropRules.MAX_STEP; st++) spores &= Math.abs(SpaceTuning.curve(st) - curve[st]) < 1e-9;
        check("six levels, 1 to 8", spores && DropRules.MAX_STEP == 5);
        check("hull and pool are the file's at the first step, and eight times that at the top", f.hullAt(0) == 90 && f.hullAt(DropRules.MAX_STEP) == 720
                && f.shieldAt(DropRules.MAX_STEP) == 320);
        for (int st = 1; st <= DropRules.MAX_STEP; st++) grows &= f.hullAt(st) > f.hullAt(st - 1);
        check("hulls grow with every step, and steps out of range are brought in", grows && NpcShip.strength(99) == NpcShip.strength(DropRules.MAX_STEP) && NpcShip.strength(-1) == 1);
    }

    static void minds() {
        NpcShip fighter = NpcShips.of(ShipKind.FIGHTER), gun = NpcShips.of(ShipKind.GUNSHIP), flag = NpcShips.of(ShipKind.FLAGSHIP), merchant = NpcShips.of(ShipKind.MERCHANT);
        check("a fighter at full strength makes strafing runs", ShipMind.stance(fighter, seen(1, 1, true)) == ShipMind.Stance.PASS);
        check("a gunship presses", ShipMind.stance(gun, seen(1, 1, true)) == ShipMind.Stance.PRESS);
        check("under a third of its shield it mends", ShipMind.stance(gun, seen(0.9, 0.2, true)) == ShipMind.Stance.MEND);
        check("with its Weapons out it mends", ShipMind.stance(gun, new ShipMind.Seen(1, 1, true, true, false, true, true, false)) == ShipMind.Stance.MEND);
        check("a fighter runs at 30% hull", ShipMind.stance(fighter, new ShipMind.Seen(0.3, 0.5, true, false, false, true, true, false)) == ShipMind.Stance.RUN
                && ShipMind.stance(fighter, new ShipMind.Seen(0.31, 0.5, true, false, false, true, true, false)) != ShipMind.Stance.RUN);
        check("a merchant runs at 60%, a gunship at 20%, a flagship never", ShipMind.stance(merchant, new ShipMind.Seen(0.6, 1, true, false, false, true, true, false)) == ShipMind.Stance.RUN
                && ShipMind.stance(gun, new ShipMind.Seen(0.21, 1, true, false, false, true, true, false)) != ShipMind.Stance.RUN
                && ShipMind.stance(flag, new ShipMind.Seen(0.01, 1, true, false, false, true, true, false)) != ShipMind.Stance.RUN);
        check("with its Drive out it can't run", ShipMind.stance(fighter, new ShipMind.Seen(0.1, 0.5, true, false, true, true, true, false)) != ShipMind.Stance.RUN);
        check("beaten, shield down and alone, a fighter strikes its colours", ShipMind.stance(fighter, new ShipMind.Seen(0.35, 0, true, false, false, true, false, false)) == ShipMind.Stance.STRIKE);
        check("not with a friend near, nor with its shield up", ShipMind.stance(fighter, new ShipMind.Seen(0.35, 0, true, false, false, true, true, false)) != ShipMind.Stance.STRIKE
                && ShipMind.stance(fighter, new ShipMind.Seen(0.35, 0.5, true, false, false, true, false, false)) != ShipMind.Stance.STRIKE);
        check("warships never strike", ShipMind.stance(gun, new ShipMind.Seen(0.1, 0, true, false, true, true, false, false)) != ShipMind.Stance.STRIKE
                && ShipMind.stance(flag, new ShipMind.Seen(0.1, 0, true, false, true, true, false, false)) != ShipMind.Stance.STRIKE);
        check("a gunship near what it guards stays by it", ShipMind.stance(gun, new ShipMind.Seen(1, 1, true, false, false, true, true, true)) == ShipMind.Stance.GUARD);
        check("pips: to weapons to press, to the drive to run, to the shield to mend", ShipMind.favours(ShipMind.Stance.PRESS) == PowerSystem.WEAPONS
                && ShipMind.favours(ShipMind.Stance.RUN) == PowerSystem.DRIVE && ShipMind.favours(ShipMind.Stance.MEND) == PowerSystem.SHIELD);
        check("it fires only pressing, passing or guarding", ShipMind.fires(ShipMind.Stance.PASS) && !ShipMind.fires(ShipMind.Stance.RUN) && !ShipMind.fires(ShipMind.Stance.STRIKE)
                && !ShipMind.fires(ShipMind.Stance.MEND));
        check("an AI ship aims only at Weapons and Shield, never Engines or Drive", ShipMind.aims(PowerSystem.WEAPONS) && ShipMind.aims(PowerSystem.SHIELD)
                && !ShipMind.aims(PowerSystem.ENGINES) && !ShipMind.aims(PowerSystem.DRIVE) && !ShipMind.aims(PowerSystem.TOOLS));
        check("at a third of a player's aimed rate", Math.abs(ShipMind.AIM_CHANCE - 1.0 / 3) < 1e-9);
        Random rr = new Random(3);
        boolean only = true;
        java.util.Set<PowerSystem> got = java.util.EnumSet.noneOf(PowerSystem.class);
        for (int i = 0; i < 500; i++) {
            PowerSystem sys = ShipMind.aimAt(rr);
            only &= ShipMind.aims(sys);
            got.add(sys);
        }
        check("its aimed hits land on both, and only those", only && got.size() == 2);
        check("a hit sets a spool back by half", ShipMind.spoolAfterHit(7) == 3 && ShipMind.spoolAfterHit(0) == 0);
    }

    private static ShipMind.Seen seen(double hull, double shield, boolean foe) {
        return new ShipMind.Seen(hull, shield, true, false, false, foe, true, false);
    }

    /** The design's bands: each fight lasts as long as 4.6 asks, and an average pilot ends it with 40 to 70% of their hull. */
    static void fightBands() {
        for (FightModel.Band b : FightModel.BANDS) {
            FightModel.Outcome o = FightModel.fight(b, 1), pair = FightModel.fight(b, 2);
            System.out.printf("  with a pair: %.0f s, %.0f%% hull left%n", pair.seconds(), pair.hullLeft() * 100);
            check(b.name() + " lasts " + b.pairLeast() + " to " + b.pairMost() + " s with a pair of guns (" + Math.round(pair.seconds()) + ")", pair.seconds() >= b.pairLeast() && pair.seconds() <= b.pairMost());
            check(b.name() + " goes better with a pair", pair.hullLeft() > o.hullLeft());
            System.out.printf("  %s: %.0f s under fire, %d breaks (%.0f s in all), %.0f%% hull left%n", b.name(), o.seconds(), o.breaks(), o.total(), o.hullLeft() * 100);
            check(b.name() + " lasts " + b.least() + " to " + b.most() + " s (" + Math.round(o.seconds()) + ")", o.seconds() >= b.least() && o.seconds() <= b.most());
            check(b.name() + " leaves 40 to 70% hull (" + Math.round(o.hullLeft() * 100) + ")", o.hullLeft() >= FightModel.HULL_LEFT_LEAST && o.hullLeft() <= FightModel.HULL_LEFT_MOST);
        }
        FightModel.Outcome three = FightModel.fight(java.util.Collections.nCopies(3, NpcShips.of(ShipKind.FIGHTER)), ShipClass.A, 0, 2);
        check("a pilot with a pair, who meets one fighter more, comes out of it well (" + Math.round(three.hullLeft() * 100) + "%)", three.hullLeft() >= FightModel.HULL_LEFT_LEAST);
        NpcShip fighter = NpcShips.of(ShipKind.FIGHTER), gun = NpcShips.of(ShipKind.GUNSHIP), flag = NpcShips.of(ShipKind.FLAGSHIP), icpt = NpcShips.of(ShipKind.INTERCEPTOR);
        check("a gunship's hit is at least twice a fighter's, a flagship's three times (design 4.8)", gun.damage() >= FightModel.GUNSHIP_HITS * fighter.damage()
                && flag.damage() >= FightModel.FLAGSHIP_HITS * fighter.damage());
        check("heavy ships fire slowly", gun.fireTicks() >= FightModel.HEAVY_FIRE_TICKS && flag.fireTicks() >= FightModel.HEAVY_FIRE_TICKS);
        check("and charge where all can see first, the flagship for at least 30 ticks", gun.windupTicks() > 0 && flag.windupTicks() >= 30 && fighter.windupTicks() == 0);
        check("an interceptor is never weaker than a raid fighter", icpt.hull() >= fighter.hull() && icpt.shield() >= fighter.shield());
        FightModel.Outcome weak = FightModel.fight(List.of(NpcShips.of(ShipKind.FIGHTER)), ShipClass.A, 0), strong = FightModel.fight(List.of(NpcShips.of(ShipKind.FIGHTER)), ShipClass.A, DropRules.MAX_STEP);
        check("a stronger empire's ship takes longer", strong.seconds() > weak.seconds());
        double one = FightModel.secondsToDown(NpcShips.of(ShipKind.FIGHTER), 0);
        check("a Corsair fighter takes 20 to 40 s alone (" + Math.round(one) + ")", one >= 20 && one <= 40);
    }

    /** Stopping a ship takes about half again as long as sinking it, at every size and strength, and leaves it afloat. */
    static void stopping() {
        int[][] guns = {{1, 0}, {2, 0}, {1, 1}, {2, 2}};
        for (ShipKind k : ShipKind.values()) for (int step : new int[]{0, DropRules.MAX_STEP}) for (int[] g : guns) {
            NpcShip s = NpcShips.of(k);
            double times = FightModel.secondsToStop(s, step, g[0], g[1]) / FightModel.secondsToDown(s, step, g[0]), left = FightModel.hullStopped(s, step, g[0], g[1]);
            String how = k.id + " at step " + step + " with " + g[0] + " cannon and " + g[1] + " lance";
            check(how + " takes about half again as long to stop as to sink (" + times + ")", times >= FightModel.STOPS_LEAST && times <= FightModel.STOPS_MOST);
            check(how + " can be stopped twice more after its engines start again", 1 - (1 - left) * (1 + 2 * dev.primordia.core.voyage.fight.AimRules.PATCHED) > 0);
            check(how + " is stopped with hull left (" + left + "), above where its kind runs unless it is a merchant", left > 0.2 && (k == ShipKind.MERCHANT || k == ShipKind.RAIDER || left > s.runAt()));
        }
        var R = dev.primordia.core.voyage.fight.AdriftRules.class;
        check("a bigger ship stops at more pips", dev.primordia.core.voyage.fight.AdriftRules.stopPips(ShipClass.A) == 2 && dev.primordia.core.voyage.fight.AdriftRules.stopPips(ShipClass.B) == 4
                && dev.primordia.core.voyage.fight.AdriftRules.stopPips(ShipClass.C) == 6 && R != null);
        check("stopped at its class's pips, or at all it has", dev.primordia.core.voyage.fight.AdriftRules.stopped(ShipClass.B, 4, 4) && !dev.primordia.core.voyage.fight.AdriftRules.stopped(ShipClass.B, 4, 3)
                && dev.primordia.core.voyage.fight.AdriftRules.stopped(ShipClass.C, 1, 1) && !dev.primordia.core.voyage.fight.AdriftRules.stopped(ShipClass.A, 0, 0));
        check("covered engines start again after 10 seconds", !dev.primordia.core.voyage.fight.AdriftRules.restarts(199) && dev.primordia.core.voyage.fight.AdriftRules.restarts(200));
    }

    /** A fighting crew is worth one ship class, never two. */
    static void crewed() {
        var best = new FightModel.Crew(1, 3, true);
        for (ShipClass c : new ShipClass[]{ShipClass.A, ShipClass.B}) for (FightModel.Band b : FightModel.BANDS) {
            var party = b.party().stream().map(NpcShips::of).toList();
            double alone = left(party, c, FightModel.Crew.ALONE), crew = left(party, c, best);
            double next = left(party, ShipClass.values()[c.ordinal() + 1], FightModel.Crew.ALONE);
check(b.name() + ", class " + c + ": a crew helps, and never more than the next class would (" + Math.round(alone) + ", crewed " + Math.round(crew) + ", next class " + Math.round(next) + ")",
                    crew >= alone && crew <= next && (alone > FightModel.HULL_LEFT_MOST * FightModel.playerHull(c) || crew - alone >= (next - alone) / 2));
        }
    }

    private static double left(List<NpcShip> party, ShipClass c, FightModel.Crew crew) {
        return FightModel.fight(party, c, 0, 1, crew).hullLeft() * FightModel.playerHull(c);
    }

    static void aimedFire() {
        var A = dev.primordia.core.voyage.fight.AimRules.Aim.values();
        check("the mark key steps hull, engines, weapons, shield, drive, and round", A[0].next() == A[1] && A[4].next() == A[0] && A.length == 5
                && A[0].system().isEmpty() && A[1].system().orElseThrow() == PowerSystem.ENGINES && A[4].system().orElseThrow() == PowerSystem.DRIVE);
        check("a player's ship stays on its hull", dev.primordia.core.voyage.fight.AimRules.step(A[0], true) == A[0] && dev.primordia.core.voyage.fight.AimRules.step(A[2], true) == A[0]);
        check("aimed: half to the hull; plain: all of it", dev.primordia.core.voyage.fight.AimRules.hull(10, A[1]) == 5 && dev.primordia.core.voyage.fight.AimRules.hull(10, A[0]) == 10);
        check("aimed: 70% of the rate", dev.primordia.core.voyage.fight.AimRules.cooldown(12, A[3]) == 18 && dev.primordia.core.voyage.fight.AimRules.cooldown(12, A[0]) == 12);
        // Aimed fire kills slower than plain fire on the same ship: half the hull damage at 70% of the rate.
        double plain = 1.0, aimed = dev.primordia.core.voyage.fight.AimRules.HULL_SHARE * dev.primordia.core.voyage.fight.AimRules.RATE;
        check("aimed fire kills slower than plain fire (" + aimed + " of the hull damage a second)", aimed < plain);
    }

    static void adrift() {
        var R = dev.primordia.core.voyage.fight.AdriftRules.class;
        check("adrift needs the engines out and the shield empty", dev.primordia.core.voyage.fight.AdriftRules.adrift(true, true, 0, 50)
                && !dev.primordia.core.voyage.fight.AdriftRules.adrift(true, false, 0, 50) && !dev.primordia.core.voyage.fight.AdriftRules.adrift(true, true, 5, 50));
        check("a destroyed ship is never adrift", !dev.primordia.core.voyage.fight.AdriftRules.adrift(true, true, 0, 0));
        check("a ship that can't be disabled (a player's, a raid's) is never adrift", !dev.primordia.core.voyage.fight.AdriftRules.adrift(false, true, 0, 50));
        check("adrift lasts 3 minutes", !dev.primordia.core.voyage.fight.AdriftRules.over(180 * 20 - 1) && dev.primordia.core.voyage.fight.AdriftRules.over(180 * 20));
        check("struck: a striking kind under 40% with its shield down", dev.primordia.core.voyage.fight.AdriftRules.struck(true, 0.39, 0)
                && !dev.primordia.core.voyage.fight.AdriftRules.struck(false, 0.39, 0) && !dev.primordia.core.voyage.fight.AdriftRules.struck(true, 0.5, 0)
                && !dev.primordia.core.voyage.fight.AdriftRules.struck(true, 0.3, 4));
        check("half the cargo, at least 1 of any", dev.primordia.core.voyage.fight.AdriftRules.handed(5) == 2 && dev.primordia.core.voyage.fight.AdriftRules.handed(1) == 1
                && dev.primordia.core.voyage.fight.AdriftRules.handed(0) == 0);

        var c = new dev.primordia.core.voyage.fight.AdriftRules.Claim();
        check("nobody holds an unhit ship, and anyone may take its terms", c.holder(0).isEmpty() && c.mayTake("a", 0));
        c.hit("a", 2, 0);
        c.hit("b", 1, 20);
        check("the team with the most system damage holds the claim", c.holder(40).orElse("").equals("a") && !c.mayTake("b", 40) && c.mayTake("a", 40));
        c.hit("b", 2, 100);
        check("a team that does more takes it over", c.holder(100).orElse("").equals("b"));
        check("it holds 60 seconds after it last led", c.holder(100 + 30 * 20 + 60 * 20).orElse("").equals("b") && c.holder(100 + 30 * 20 + 60 * 20 + 20).isEmpty());
        c.hit("a", 1, 10000);
        check("old damage doesn't count once 30 seconds have passed", c.holder(10000).orElse("").equals("a"));

        int[] sh = dev.primordia.core.voyage.fight.AdriftRules.split(10, 3);
        check("the strongbox splits evenly, the rest to the first in line", sh.length == 3 && sh[0] == 4 && sh[1] == 3 && sh[2] == 3);
        check("one player takes it all", dev.primordia.core.voyage.fight.AdriftRules.split(7, 1)[0] == 7 && dev.primordia.core.voyage.fight.AdriftRules.split(7, 0)[0] == 7);
        var t = new dev.primordia.core.voyage.fight.AdriftRules.Terms();
        check("terms pay once", t.take() && !t.take() && t.taken());
        check("the claim and terms times are the design's", dev.primordia.core.voyage.fight.AdriftRules.CLAIM_WINDOW_SECONDS == 30
                && dev.primordia.core.voyage.fight.AdriftRules.CLAIM_HOLD_SECONDS == 60 && dev.primordia.core.voyage.fight.AdriftRules.PASSAGE_SECONDS == 30 && R != null);
    }

    static void boarding() {
        var B = dev.primordia.core.voyage.fight.BoardRules.class;
        check("the ways in hold 4, 8 and 6 seconds", dev.primordia.core.voyage.fight.BoardRules.Way.COLLAR.seconds == 4
                && dev.primordia.core.voyage.fight.BoardRules.Way.HAND.seconds == 8 && dev.primordia.core.voyage.fight.BoardRules.Way.BAY.seconds == 6);
        check("on the ground by the bay door, else by hand, a collar first", dev.primordia.core.voyage.fight.BoardRules.way(false, true) == dev.primordia.core.voyage.fight.BoardRules.Way.BAY
                && dev.primordia.core.voyage.fight.BoardRules.way(false, false) == dev.primordia.core.voyage.fight.BoardRules.Way.HAND
                && dev.primordia.core.voyage.fight.BoardRules.way(true, true) == dev.primordia.core.voyage.fight.BoardRules.Way.COLLAR);
        check("party: 4 in class A, 6 in B, 8 in C", dev.primordia.core.voyage.fight.BoardRules.party(ShipClass.A) == 4
                && dev.primordia.core.voyage.fight.BoardRules.party(ShipClass.B) == 6 && dev.primordia.core.voyage.fight.BoardRules.party(ShipClass.C) == 8);
        int held = 0;
        long last = -1;
        for (long t = 100; t <= 100 + 6 * 20; t += 4) {
            held = dev.primordia.core.voyage.fight.BoardRules.held(held, last, t);
            last = t;
        }
        check("a use held 6 seconds opens a bay door", dev.primordia.core.voyage.fight.BoardRules.opened(dev.primordia.core.voyage.fight.BoardRules.Way.BAY, held)
                && !dev.primordia.core.voyage.fight.BoardRules.opened(dev.primordia.core.voyage.fight.BoardRules.Way.HAND, held));
        check("letting go starts it again", dev.primordia.core.voyage.fight.BoardRules.held(held, last, last + 40) == 0);
        boolean apart = true;
        int plot = 0;
        for (int i = 0; i < 100000; i++) {
            plot = dev.primordia.core.voyage.fight.BoardRules.nextShipPlot(plot);
            if (dev.primordia.core.voyage.fight.BoardRules.hostilePlot(plot)) apart = false;
        }
        check("players' ships never take a boarding's plot", apart && !dev.primordia.core.voyage.fight.BoardRules.hostilePlot(
                dev.primordia.core.voyage.fight.BoardRules.nextShipPlot(dev.primordia.core.voyage.fight.BoardRules.FIRST_PLOT - 1)));
        check("a boarding's plots are hostile, and lie inside the world", dev.primordia.core.voyage.fight.BoardRules.hostilePlot(dev.primordia.core.voyage.fight.BoardRules.plot(3))
                && dev.primordia.core.voyage.ship.Rooms.corner(dev.primordia.core.voyage.fight.BoardRules.plot(63)).z() < 29_000_000
                && dev.primordia.core.voyage.ship.Rooms.plotAt(dev.primordia.core.voyage.ship.Rooms.corner(dev.primordia.core.voyage.fight.BoardRules.plot(5)).x() + 10,
                dev.primordia.core.voyage.ship.Rooms.corner(dev.primordia.core.voyage.fight.BoardRules.plot(5)).z() + 10) == dev.primordia.core.voyage.fight.BoardRules.plot(5) && B != null);
    }

    private static double mean(ShipKind k, int step) {
        Random r = new Random(11);
        long sum = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) sum += DropRules.roll(k, step, 1.0, r);
        return sum / (double) n;
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }
}
