package dev.primordia.core;

import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.headquarters.FestivalPlan;
import dev.primordia.core.voyage.headquarters.GrovePlan;
import dev.primordia.core.voyage.headquarters.CapitalSites;
import dev.primordia.core.voyage.headquarters.CommissionRules;
import dev.primordia.core.voyage.headquarters.ExchangeRules;
import dev.primordia.core.voyage.headquarters.HomeRules;
import dev.primordia.core.voyage.headquarters.HqFight;
import dev.primordia.core.voyage.headquarters.HqFolk;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqShops;
import dev.primordia.core.voyage.headquarters.HqSites;
import dev.primordia.core.voyage.headquarters.OwnRules;
import dev.primordia.core.voyage.headquarters.KeepPlan;
import dev.primordia.core.voyage.headquarters.Livery;
import dev.primordia.core.voyage.headquarters.SanctuaryPlan;
import dev.primordia.core.voyage.headquarters.HqState;
import dev.primordia.core.voyage.headquarters.station.FarStation;
import dev.primordia.core.voyage.headquarters.station.StationMoves;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for empires' headquarters. Run with {@code ./gradlew headquartersTests}. */
public final class HeadquartersTests {
    private static int passed, failed;

    public static void main(String[] args) {
        kinds();
        models();
        broken();
        capital("the Keep", KeepPlan::plan, KeepPlan::seatAlone, KeepPlan.SEAT_GROUND);
        capital("the Sanctuary", SanctuaryPlan::plan, SanctuaryPlan::seatAlone, SanctuaryPlan.SEAT_GROUND);
        capital("the Grove", GrovePlan::plan, GrovePlan::seatAlone, GrovePlan.SEAT_GROUND);
        capital("the Festival", FestivalPlan::plan, FestivalPlan::seatAlone, FestivalPlan.SEAT_GROUND);
        far();
        standing();
        sites();
        turned();
        doors();
        commissions();
        exchange();
        homes();
        fights();
        capitals();
        System.out.println("Headquarters tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void kinds() {
        check("a trader has a station and the warlike a city", HqKind.of("trader").orElseThrow().form == HqKind.Form.STATION && HqKind.of("warlike").orElseThrow().form == HqKind.Form.CITY);
        check("the power round the Kiln has none", HqKind.of("hoarder").isEmpty());
        check("a data pack's own temperament has one too, always the same", HqKind.of("bakers").isPresent() && HqKind.of("bakers").equals(HqKind.of("bakers")));
    }

    static void models() {
        for (HqKind k : HqKind.values()) {
            HqModels.Dress dress = new HqModels.Dress("red", 7);
            HqPlan p = HqModels.plan(k, dress);
            List<String> wrong = p.problems();
            check("the model for " + k + " has what the rules need: " + wrong, wrong.isEmpty() && p.form() == k.form);
            StringBuilder a = new StringBuilder(), b = new StringBuilder();
            p.blocks().forEach((x, y, z, id) -> a.append(x).append(y).append(z).append(id));
            HqModels.plan(k, dress).blocks().forEach((x, y, z, id) -> b.append(x).append(y).append(z).append(id));
            check("and comes out the same each time", a.compareTo(b) == 0);
            java.util.Map<HqFolk.Job, Integer> jobs = new java.util.EnumMap<>(HqFolk.Job.class);
            for (int i = 0; i < p.spots().size(); i++) HqFolk.at(p, i).ifPresent(x -> jobs.merge(x.job(), 1, Integer::sum));
            check("its people keep two shops, and one is a pilot: " + k + jobs, jobs.getOrDefault(HqFolk.Job.SELLER, 0) == HqShops.EACH && jobs.getOrDefault(HqFolk.Job.PILOT, 0) == 1 && jobs.containsKey(HqFolk.Job.COURTIER) && jobs.containsKey(HqFolk.Job.LOCAL));
            boolean sells = HqShops.of(k).size() == HqShops.EACH;
            for (HqShops.Shop s : HqShops.of(k)) sells &= (k == HqKind.TRADER) == s.wares().isEmpty() && s.wares().stream().allMatch(w -> w.price() > 0 && w.count() > 0 && w.price() <= 4_000);
            check("each sells something of its own", sells && HqShops.deals(3, 5).size() == HqShops.DEALS && !HqShops.deals(3, 5).equals(HqShops.deals(3, 6)));
        }
    }

    /** What a model gets wrong is said. */
    static void broken() {
        HqPlan p = HqModels.plan(HqKind.TRADER, new HqModels.Dress("red", 7));
        HqPlan.Spot leader = p.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
        p.blocks().set((int) Math.floor(leader.x()), (int) leader.y(), (int) Math.floor(leader.z()), "minecraft:stone");
        check("a leader in a wall is found", p.problems().stream().anyMatch(s -> s.contains("LEADER")));
        HqPlan q = HqModels.plan(HqKind.TRADER, new HqModels.Dress("red", 7));
        HqPlan airless = new HqPlan(q.form(), q.blocks(), q.spots(), q.places(), q.air().subList(0, 1));
        check("a way with no air is no way", !airless.problems().isEmpty());
        check("a place that is missing is named", new HqPlan(q.form(), q.blocks(), q.spots(), q.places().stream().filter(r -> r.place() != HqPlace.YARD).toList(), q.air()).problems().contains("needs one box for YARD"));
    }

    interface City {
        HqPlan plan(HqModels.Dress dress, String other, HqState state, Set<Integer> gunsOut);
    }

    interface Seat {
        dev.primordia.core.civ.CityBuilder.Plan plan(HqModels.Dress dress, String other, HqState state);
    }

    /** A capital is the same place however things stand with it, and cheap to have near; and its Seat can stand alone. */
    static void capital(String name, City city, Seat seat, HqPlan.Box ground) {
        HqModels.Dress dress = new HqModels.Dress("red", 7);
        HqPlan busy = city.plan(dress, "red", HqState.BUSY, Set.of());
        for (HqState state : HqState.values()) {
            HqPlan p = city.plan(dress, "light_blue", state, state == HqState.ATTACKED ? Set.of(0, 1, 2, 3) : Set.of());
            check(name + " keeps its spots and places when " + state, p.spots().equals(busy.spots()) && p.places().equals(busy.places()));
            // Its gate is shut in an attack, so there one lands, but walks in only once it is over.
            if (state != HqState.ATTACKED) check("everyone can be reached at " + name + " when " + state + ": " + p.problems(), p.problems().isEmpty());
        }
        int[] data = {0};
        busy.blocks().forEach((x, y, z, b) -> {
            for (String with : new String[]{"campfire", "barrel", "furnace", "smoker", "_bed[", "skull", "_banner", "chest", "lectern", "hopper"}) if (!b.startsWith("primordia:") && b.contains(with)) data[0]++;
        });
        // The room a city has in the world, as the thread that lays it gives it.
        Set<String> strange = new java.util.TreeSet<>();
        busy.blocks().forEach((x, y, z, b) -> {
            if (!b.startsWith("primordia:")) return;
            String id = b.substring(10).split("\\[")[0];
            if (!id.startsWith("capital_") && Livery.SETS.values().stream().noneMatch(set -> id.startsWith(set + "_") && Livery.PIECES.contains(id.substring(set.length() + 1)))) strange.add(id);
        });
        check(name + " is built of blocks there are: " + strange, strange.isEmpty());
        int[] over = {0};
        busy.blocks().forEach((x, y, z, b) -> {
            if (Math.abs(x) > 88 || y < -16 || y > 96 || z < -88 || z > 148) over[0]++;
        });
        check(name + " keeps to the room a city has: " + over[0] + " outside", over[0] == 0);
        check(name + " has few blocks that hold data: " + data[0], data[0] <= 600);
        int[] out = {0};
        seat.plan(dress, "red", HqState.BUSY).forEach((x, y, z, b) -> {
            if (!ground.holds(x, y, z)) out[0]++;
        });
        check("the Seat of " + name + " keeps to its ground by itself: " + out[0] + " outside", out[0] == 0);
    }

    /** What is drawn of the Trader's station from far off, and what moves on it. */
    /** What is drawn of each station from far off, what moves on it, and what stands on what. */
    static void far() {
        for (HqKind k : HqKind.values()) if (k.form == HqKind.Form.STATION) far(k);
    }

    private static void far(HqKind k) {
        HqPlan p = HqModels.plan(k, new HqModels.Dress("red", 7));
        var far = FarStation.of(p, 5, 11, b -> b.contains("lamp") ? 0xFFFFFF | FarStation.LIT : b.equals("minecraft:air") || b.startsWith("primordia:station_field") ? FarStation.NOTHING : 0x808080);
        int faces = far.values().stream().mapToInt(List::size).sum();
        check("a phone can draw " + k + ": " + faces + " faces", faces > 2000 && faces < 40000);
        boolean in = far.entrySet().stream().allMatch(e -> e.getValue().stream().allMatch(f -> {
            double x = (f.at()[0] + f.at()[6]) / 2 + 5, z = (f.at()[2] + f.at()[8]) / 2 + 11;
            return x >= e.getKey().x() * 16 && x <= e.getKey().x() * 16 + 16 && z >= e.getKey().z() * 16 && z <= e.getKey().z() * 16 + 16;
        }));
        check("each face is in its own column", in);
        HqPlan.Spot leader = p.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
        check("nothing of its rooms is drawn", far.values().stream().flatMap(List::stream).noneMatch(f ->
                Math.abs(f.at()[0] - leader.x()) < 4 && Math.abs(f.at()[1] - leader.y() - 2) < 4 && Math.abs(f.at()[2] - leader.z()) < 4));
        var parts = StationMoves.of(k, p);
        check("four guns turn on it", parts.stream().filter(m -> m.id().startsWith("gun/")).count() == 4);
        // A rail knows its neighbours: laid a block at a time, only half of them would.
        boolean[] bare = {false};
        p.blocks().forEach((x, y, z, b) -> bare[0] |= b.equals("primordia:station_railing"));
        check("every rail is joined", !bare[0]);
        check(k + " has nothing loose: " + loose(p), loose(p).isEmpty());
    }

    /** What has nothing under it falls off as an item the moment it is laid, and then the station isn't what was planned. */
    private static List<String> loose(HqPlan p) {
        List<String> loose = new java.util.ArrayList<>();
        p.blocks().forEach((x, y, z, b) -> {
            String under = p.blocks().get(x, y - 1, z);
            boolean none = under == null || under.equals("minecraft:air");
            if (b.matches(".*(tulip|daisy|bluet|:fern|short_grass|azalea).*") && !b.contains("potted") && !b.contains("leaves") && (none || !under.matches(".*(moss_block|dirt|grass_block).*"))
                    || b.matches(".*(_carpet|candle|pressure_plate|potted_|:cake|_powder|anvil).*") && none || b.equals("minecraft:lantern") && none) loose.add(b + " at " + x + " " + y + " " + z);
        });
        return loose;
    }

    /** A station attacked, given up, taken and shared is the same place, dressed otherwise. */
    static void standing() {
        for (HqKind k : HqKind.values()) if (k.form == HqKind.Form.STATION) {
            HqModels.Dress dress = new HqModels.Dress("red", 7);
            HqPlan calm = HqModels.plan(k, dress), shut = HqModels.plan(k, dress, "lime", HqState.ATTACKED, Set.of(1)), beaten = HqModels.plan(k, dress, "lime", HqState.ATTACKED, Set.of(0, 1, 2, 3)),
                    won = HqModels.plan(k, dress, "lime", HqState.CONQUERED, Set.of()), shared = HqModels.plan(k, dress, "lime", HqState.PARTNERED, Set.of());
            for (HqPlan p : List.of(shut, beaten, won, shared)) check(k + " keeps its spots and boxes, and nothing comes loose: " + loose(p), p.spots().equals(calm.spots()) && p.air().equals(calm.air()) && loose(p).isEmpty());
            check(k + " can't be walked to its leader while a gun stands", shut.problems().stream().anyMatch(s -> s.contains("LEADER")));
            check(k + " opens when the last gun is out: " + beaten.problems(), beaten.problems().isEmpty());
            check(k + " can be walked through once won: " + won.problems() + shared.problems(), won.problems().isEmpty() && shared.problems().isEmpty());
            check(k + " burns red when attacked and wears the winner's colour when won", count(shut, "station_alarm") > 100 && count(calm, "station_alarm") == 0 && count(won, "lime_") > count(calm, "lime_") + 20 && count(won, "station_band") == 0);
            check(k + " shows both when shared", count(shared, "lime_wool") > count(calm, "lime_wool") && count(shared, "station_band") > 0);
            for (HqPlan p : List.of(calm, shut, beaten, won, shared)) check(k + " has a field on every open edge, and none across a berth: " + ways(p), ways(p).isEmpty());
            var parts = StationMoves.of(k, shut, HqState.ATTACKED, Set.of(1));
            check(k + " has a gun that hangs dark", parts.stream().filter(m -> m.id().equals("gun/2")).allMatch(m -> m.turn() == 0 && m.boxes().stream().noneMatch(StationMoves.Box::lit)) && parts.stream().filter(m -> m.id().startsWith("gun/")).count() == 4);
        }
    }

    /** Where somebody inside a station could get out of its air but by a berth's doorway, and the berths nobody could leave by. */
    private static List<String> ways(HqPlan p) {
        List<String> wrong = new java.util.ArrayList<>();
        java.util.ArrayDeque<int[]> next = new java.util.ArrayDeque<>();
        Set<List<Integer>> been = new java.util.HashSet<>();
        for (HqPlan.Spot s : p.spots()) if (s.use().stands()) next.add(new int[]{(int) Math.floor(s.x()), (int) Math.floor(s.y()), (int) Math.floor(s.z())});
        Set<HqPlan.Spot> left = new java.util.HashSet<>();
        while (!next.isEmpty()) {
            int[] at = next.poll();
            String b = p.blocks().get(at[0], at[1], at[2]);
            if (!p.open(at[0], at[1], at[2]) || b != null && b.startsWith("primordia:station_field") || !been.add(List.of(at[0], at[1], at[2]))) continue;
            var by = p.all(HqPlan.Use.BERTH).filter(s -> {
                double a = Math.toRadians(s.yaw()), dx = at[0] + 0.5 - s.x(), dz = at[2] + 0.5 - s.z();
                return Math.hypot(dx, dz) < 1.6 && -Math.sin(a) * dx + Math.cos(a) * dz > 0 && at[1] >= Math.floor(s.y()) && at[1] < s.y() + 3;
            }).findFirst();
            if (by.isPresent()) {
                left.add(by.get());
                continue;
            }
            if (!p.airAt(at[0] + 0.5, at[1] + 0.5, at[2] + 0.5)) {
                wrong.add(at[0] + " " + at[1] + " " + at[2]);
                if (wrong.size() > 5) return wrong;
                continue;
            }
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) next.add(new int[]{at[0] + d[0], at[1] + d[1], at[2] + d[2]});
        }
        p.all(HqPlan.Use.BERTH).filter(s -> !left.contains(s)).forEach(s -> wrong.add("no way out by " + s));
        return wrong;
    }

    private static int count(HqPlan p, String what) {
        int[] n = {0};
        p.blocks().forEach((x, y, z, b) -> n[0] += b.contains(what) ? 1 : 0);
        return n[0];
    }

    /** Every empire of a few galaxies has somewhere to put a station, whatever kind it is. */
    static void sites() {
        int none = 0, met = 0, count = 0;
        for (long seed : new long[]{1, 42, 2026}) {
            Galaxy g = Galaxy.generate(seed, Galaxy.DEFAULT_SIZE);
            for (EmpireGen.Realm r : EmpireGen.generate(g, seed, java.util.Map.of()).values()) {
                Star star = g.stars().get(r.home());
                SystemLayout s = SystemLayout.of(star, List.of());
                int index = EmpireLand.raisedPlanet(star);
                String home = index < 0 ? "" : StarPlanets.id(star.address(), index).dimension();
                List<HqSites.Site> at = HqSites.of(s, home);
                count++;
                if (at.isEmpty()) {
                    none++;
                    continue;
                }
                Optional<SystemLayout.Body> world = s.body(home);
                for (HqSites.Site x : at) if (s.bodies().stream().anyMatch(b -> b.distance(x.x(), x.y(), x.z()) < b.air() + 130)) met++;
                if (world.isPresent() && world.get().distance(at.get(0).x(), at.get(0).y(), at.get(0).z()) > world.get().radius() + 600) met++;
            }
        }
        check("every empire has room for a station: " + none + " of " + count + " have none", none == 0 && count > 40);
        check("beside its world and clear of the rest", met == 0);
    }

    /** A city turned to fit the land is the same city: everyone can still walk everywhere, and four turns bring it back. */
    static void turned() {
        HqPlan p = HqModels.plan(HqKind.WARLIKE, new HqModels.Dress("red", 7));
        for (int t = 1; t < 4; t++) {
            HqPlan q = p.turned(t, b -> b);
            boolean same = q.blocks().size() == p.blocks().size() && q.ground().equals(p.ground().turned(t)) && HqPlan.CITY.turned(t).turned(4 - t).equals(HqPlan.CITY);
            // The room it has is drawn with the field to the south, so only that can be wrong with a turned plan.
            check("turned " + t + " times it still works: " + q.problems(), same && q.problems().stream().allMatch(s -> s.startsWith("reaches")));
            HqPlan back = q.turned(4 - t, b -> b);
            check("and turned back it is as it was", back.spots().equals(p.spots()) && back.places().equals(p.places()));
        }
    }

    /** Every empire's home world has ground for a capital, clear of its landing pads. */
    static void capitals() {
        int none = 0, near = 0, stays = 0, count = 0;
        Galaxy g = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);
        for (EmpireGen.Realm r : EmpireGen.generate(g, 42, java.util.Map.of()).values()) {
            Star star = g.stars().get(r.home());
            int index = EmpireLand.raisedPlanet(star);
            if (index < 0) continue;
            String home = StarPlanets.id(star.address(), index).dimension();
            PlanetRecipe planet = StarPlanets.roll(star).stream().filter(x -> x.id().dimension().equals(home)).findFirst().orElseThrow();
            count++;
            Optional<CapitalSites.Spot> at = CapitalSites.best(planet, 7);
            if (at.isEmpty()) {
                none++;
                continue;
            }
            CapitalSites.Spot s = at.get();
            HqPlan.Box b = HqPlan.CITY.turned(s.turn()).moved(s.x(), 0, s.z()).wider(20);
            if (planet.script().pads().stream().anyMatch(pad -> b.holds(pad.x(), 0, pad.z()))) near++;
            if (CapitalSites.at(planet, s.x(), s.z()).isEmpty()) stays++;
        }
        check("every home world has room for a capital: " + none + " of " + count + " have none", none == 0 && count > 15);
        check("away from where ships first land, and found again there", near == 0 && stays == 0);
    }

    /** Each place opens at its own Standing, war shuts all of them and an alliance opens all. */
    static void doors() {
        var n = dev.primordia.core.faction.Stance.NEUTRAL;
        java.util.function.IntFunction<Long> open = s -> java.util.Arrays.stream(dev.primordia.core.voyage.headquarters.HqPlace.values()).filter(p -> dev.primordia.core.voyage.headquarters.HqRules.open(p, s, n)).count();
        check("two places are open below 0, five from there and all from 40", open.apply(-100) == 2 && open.apply(-1) == 2 && open.apply(0) == 5 && open.apply(39) == 5 && open.apply(40) == 6);
        for (var p : dev.primordia.core.voyage.headquarters.HqPlace.values())
            check("war and alliance at " + p, !dev.primordia.core.voyage.headquarters.HqRules.open(p, 100, dev.primordia.core.faction.Stance.WAR) && dev.primordia.core.voyage.headquarters.HqRules.open(p, 0, dev.primordia.core.faction.Stance.ALLIED));
    }

    /** Which commission comes next, which bar it fills, and how long a leader waits after a failure. */
    private static void commissions() {
        java.util.function.BiFunction<String, List<dev.primordia.core.voyage.EmpireJob.Kind>, dev.primordia.core.voyage.JobChain> chain = (t, kinds) -> new dev.primordia.core.voyage.JobChain("T", t,
                kinds.stream().map(k -> new dev.primordia.core.voyage.JobChain.Step(k, "x")).toList(), 1, 1);
        var fight = List.of(dev.primordia.core.voyage.EmpireJob.Kind.ESCORT, dev.primordia.core.voyage.EmpireJob.Kind.CORSAIRS, dev.primordia.core.voyage.EmpireJob.Kind.STRIKE);
        check("a warlike empire respects a fight", CommissionRules.bar(chain.apply("warlike", fight)) == CommissionRules.Bar.FORCE);
        check("anyone else is grateful for it", CommissionRules.bar(chain.apply("trader", fight)) == CommissionRules.Bar.INFLUENCE);
        check("hauling is trade", CommissionRules.bar(chain.apply("trader", List.of(dev.primordia.core.voyage.EmpireJob.Kind.ESCORT, dev.primordia.core.voyage.EmpireJob.Kind.DELIVER, dev.primordia.core.voyage.EmpireJob.Kind.CORSAIRS))) == CommissionRules.Bar.TRADE);
        var all = java.util.Map.of("a", chain.apply("trader", fight), "b", chain.apply("trader", fight), "c", chain.apply("devout", fight));
        var done = new dev.primordia.core.voyage.JobChain.State(3, 0, true);
        check("only their own, the first first", CommissionRules.next(all, "trader", java.util.Map.of(), 0).equals(List.of("a", "b")));
        check("one done goes to the end", CommissionRules.next(all, "trader", java.util.Map.of("a", done), 2).equals(List.of("b", "a")));
        check("with all done they go round", !CommissionRules.next(all, "trader", java.util.Map.of("a", done, "b", done), 2).equals(CommissionRules.next(all, "trader", java.util.Map.of("a", done, "b", done), 3)));
        var failed = dev.primordia.core.voyage.JobChain.State.NEW.failed(10);
        check("three days after a failure", CommissionRules.rest(java.util.Map.of("a", failed), all, "trader", 11) == 2 && CommissionRules.rest(java.util.Map.of("a", failed), all, "trader", 13) == 0
                && CommissionRules.rest(java.util.Map.of(), all, "trader", 0) == 0);
    }

    /** The Exchange pays plain worth and tires as a post does; the Floor pays the best post's price, once in three days. */
    private static void exchange() {
        var salt = dev.primordia.core.voyage.Spice.MOONSALT;
        check("the first lot at its worth", ExchangeRules.pays(salt.base, 0) == salt.base);
        check("the next at less", ExchangeRules.pays(salt.base, 0, 2) < 2 * salt.base && ExchangeRules.pays(salt.base, 0, 2) == ExchangeRules.pays(salt.base, 0) + ExchangeRules.pays(salt.base, 1));
        check("a post's good day pays more", ExchangeRules.floor(salt, 3 * salt.base) == 3 * salt.base && ExchangeRules.floor(salt, 0) == salt.base);
        check("an own place rests three days", OwnRules.rest(HqKind.TRADER, -1, 5) == 0 && OwnRules.rest(HqKind.TRADER, 5, 5) == 3 && OwnRules.rest(HqKind.TRADER, 5, 8) == 0);
        check("a Council and a Shrine do it once", OwnRules.rest(HqKind.ENVOY, 5, 500) == -1 && OwnRules.rest(HqKind.DEVOUT, -1, 5) == 0);
        var sizes = dev.primordia.core.voyage.FoodWeb.Size.values();
        java.util.Set<String> plants = new java.util.HashSet<>();
        for (var set : OwnRules.SETS) for (int i = 0; i < sizes.length; i++) {
            var plant = dev.primordia.core.voyage.FoodWeb.plant(set.get(i)).orElse(null);
            check("a set has a small plant, a bush and a tree, all its own: " + set.get(i), plant != null && plant.size() == sizes[i] && plants.add(plant.species()));
        }
    }

    /** What a bond needs, one thing at a time, and that nobody can buy a home without having bought a star. */
    private static void homes() {
        var trade = HomeRules.Bond.PARTNERSHIP;
        var union = HomeRules.Bond.UNION;
        var neutral = dev.primordia.core.faction.Stance.NEUTRAL;
        var allied = dev.primordia.core.faction.Stance.ALLIED;
        check("not before a star is bought", HomeRules.lacks(trade, false, 100, 90, neutral).orElse("").equals("door"));
        check("nor with the bar half full", HomeRules.lacks(trade, true, 99, 90, neutral).orElse("").equals("bar"));
        check("nor below a pact's standing", HomeRules.lacks(trade, true, 100, HomeRules.STANDING - 1, neutral).orElse("").equals("standing"));
        check("then it can be signed", HomeRules.lacks(trade, true, 100, HomeRules.STANDING, neutral).isEmpty());
        check("a union is for allies", HomeRules.lacks(union, true, 100, 100, neutral).orElse("").equals("standing") && HomeRules.lacks(union, true, 100, 40, allied).isEmpty());
        check("neither in a war", HomeRules.lacks(union, true, 100, 100, dev.primordia.core.faction.Stance.WAR).orElse("").equals("war"));
        check("four commissions fill a bar", 4 * CommissionRules.WORTH == 100);
        check("ten lots a day alone take a week or more", HomeRules.lots(10, true, 100, 4) * 7 < 200 && HomeRules.lots(10, false, 20, 4) * 7 < 100);
    }

    /** Taking one by force: the guard, the guns, the hall. */
    private static void fights() {
        var beam = dev.primordia.core.voyage.ship.Combat.Kind.LASER;
        HqFight f = HqFight.station(0, 1);
        check("the shield takes it first", f.shot("a", 0, 100, beam) == HqFight.Hit.GUARD && f.gun(0) == 1 && f.guard() < 1);
        check("a lance does nothing to it", f.shot("a", 0, 1, dev.primordia.core.voyage.ship.Combat.Kind.EM) == HqFight.Hit.GUARD);
        check("it is one town's fight", f.shot("b", 0, 100, beam) == HqFight.Hit.ANOTHERS);
        while (f.guard() > 0) f.shot("a", 0, 100, beam);
        for (int i = 0; i < 3; i++) { while (f.stands(i)) f.shot("a", i, 100, beam); }
        check("three guns out are not enough", !f.flag() && f.gunsLeft() == 1);
        HqFight.Hit last = null;
        while (f.stands(3)) last = f.shot("a", 3, 100, beam);
        check("the fourth raises the flag", last == HqFight.Hit.FLAG && f.flag());
        for (int i = 0; i < 30; i++) check("not with a guard in the hall", !f.second(true, true, true));
        for (int i = 0; i < 9; i++) f.second(true, true, false);
        check("nine seconds are held", f.hall() == 9);
        f.second(true, false, false);
        check("and lost by leaving", f.hall() == 0);
        boolean won = false;
        for (int i = 0; i < 10; i++) won = f.second(true, true, false);
        check("ten win it", won);
        for (int i = 0; i < 59; i++) f.second(false, false, false);
        check("a minute alone", !f.mended());
        f.second(false, false, false);
        check("and it mends", f.mended());
        HqFight held = HqFight.city(0, 1);
        for (int i = 0; i < HqFight.FIGHT_SECONDS; i++) { if (i % 40 == 0) held.shot("a", 0, 0, beam); held.second(true, false, false); }
        check("a fight kept open only to keep others out ends", held.mended());
        HqFight few = HqFight.city(1, 2), many = HqFight.city(1, 3);
        check("a wall twice a city's", HqFight.wall(0) >= 2 * dev.primordia.core.voyage.fight.StarWar.bombs(dev.primordia.core.civ.CitySize.CITY, 0) && HqFight.wall(3) > HqFight.wall(0));
        few.bomb("a", 0); many.bomb("a", 0);
        check("guns twice as strong with many stars", few.bomb("a", 0) == HqFight.Hit.GUN_OUT && many.bomb("a", 0) == HqFight.Hit.GUN);
        for (int i = 0; i < 100; i++) few.bomb("a", -1);
        check("bombs on the wall alone never win", !few.flag() && few.guard() == 0);
        for (int g = 1; g < 4; g++) { few.bomb("a", g); few.bomb("a", g); }
        check("a city gives up with its guns out", few.flag());
        for (int i = 1; i < HqFight.RAZES; i++) few.bomb("a", -1);
        check("and is destroyed by more", few.bomb("a", -1) == HqFight.Hit.DESTROYED);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
