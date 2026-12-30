package dev.primordia.core;

import dev.primordia.core.companion.FieldSkills;
import dev.primordia.core.companion.Resting;
import dev.primordia.core.nest.NestHealing;
import dev.primordia.core.nest.NestRoles.Rating;
import dev.primordia.core.nest.NestScouting;
import dev.primordia.core.nest.NestScouting.Kind;
import dev.primordia.core.nest.NestScouting.Sight;
import dev.primordia.core.nest.NestService;
import dev.primordia.core.nest.NestTravel;
import dev.primordia.core.nest.NestTravel.Refusal;
import dev.primordia.core.nest.Recovery;
import dev.primordia.core.sim.Roles;

import java.util.List;
import java.util.Map;

/** A Nest's Scout and long service: run with {@code ./gradlew nestServiceTests}. */
public final class NestServiceTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static void travel() {
        var free = new NestTravel.Traveller(true, false, false, false, NestTravel.HIT_TICKS, false);
        var mine = new NestTravel.Target(false, true, true, true, true, false, false);
        check("to your own Nest, stood at or not", NestTravel.refusal(free, mine) == null);
        check("not from outside a ring", NestTravel.refusal(new NestTravel.Traveller(false, false, false, false, NestTravel.HIT_TICKS, false), mine) == Refusal.NO_NEST);
        check("never to another world", NestTravel.refusal(free, new NestTravel.Target(false, false, true, true, true, true, false)) == Refusal.OTHER_WORLD);
        check("a stranger's isn't one", NestTravel.refusal(free, new NestTravel.Target(false, true, false, false, true, true, false)) == Refusal.NO_NEST);
        check("a teammate's once stood at", NestTravel.refusal(free, new NestTravel.Target(false, true, false, true, true, false, false)) == Refusal.NOT_VISITED
                && NestTravel.refusal(free, new NestTravel.Target(false, true, false, true, true, true, false)) == null);
        check("while it is open", NestTravel.refusal(free, new NestTravel.Target(false, true, false, true, false, true, false)) == Refusal.CLOSED);
        check("no raid at either", NestTravel.refusal(free, new NestTravel.Target(false, true, true, true, true, true, true)) == Refusal.RAID
                && NestTravel.refusal(new NestTravel.Traveller(true, false, true, false, NestTravel.HIT_TICKS, false), mine) == Refusal.RAID);
        check("not migrating", NestTravel.refusal(new NestTravel.Traveller(true, true, false, false, NestTravel.HIT_TICKS, false), mine) == Refusal.MIGRATING);
        check("not in a boss fight", NestTravel.refusal(new NestTravel.Traveller(true, false, false, true, NestTravel.HIT_TICKS, false), mine) == Refusal.BOSS);
        check("not just hit", NestTravel.refusal(new NestTravel.Traveller(true, false, false, false, NestTravel.HIT_TICKS - 1, false), mine) == Refusal.HURT);
        check("not beside an enemy", NestTravel.refusal(new NestTravel.Traveller(true, false, false, false, NestTravel.HIT_TICKS, true), mine) == Refusal.ENEMY);
    }

    private static void recovery() {
        var one = Recovery.atNest(Recovery.TICKS, 0, 20, 100);
        check("the first food at once", one.took() == 1 && one.left() == Recovery.TICKS - 20 && !one.waits());
        check("nothing without food", Recovery.atNest(Recovery.TICKS, 0, 20, 0).equals(new Recovery.State(Recovery.TICKS, 0, 0, true)));
        var all = Recovery.atNest(Recovery.TICKS, 0, Recovery.TICKS * 2, 100);
        check("a day and 20 food: " + all, all.done() && all.took() == Recovery.FOOD);
        int left = Recovery.TICKS, eaten = 0, took = 0, steps = 0;
        while (left > 0) {
            var s = Recovery.atNest(left, eaten, 20, 100);
            left = s.left();
            eaten = s.eaten();
            took += s.took();
            steps++;
        }
        check("the same in small steps: " + took + " " + steps, took == Recovery.FOOD && steps == Recovery.TICKS / 20);
        var some = Recovery.atNest(Recovery.TICKS, 0, Recovery.TICKS, 5);
        check("stops where the food ends: " + some, some.waits() && some.took() == 5 && some.left() == Recovery.TICKS * 3 / 4);
        check("half the time with a Healer or a Sick bay, and no less with both", Recovery.speed(false, false, false) == 1 && Recovery.speed(true, false, false) == 2 && Recovery.speed(false, true, false) == 2 && Recovery.speed(true, true, false) == 2);
        check("a third of it with a Tide Cradle in the Sick bay, and nothing by the cradle alone", Recovery.speed(false, true, true) == 3 && Recovery.speed(false, false, true) == 1);
        check("twice as long in Storage", Recovery.intoStorage(Recovery.TICKS) == Recovery.STORAGE_TICKS && Recovery.intoStorage(10) == 20);
    }

    private static void fieldSkills() {
        var two = Map.of(Roles.GUARD, new Rating(Roles.GUARD, 1.0, 2), Roles.HUNTER, new Rating(Roles.HUNTER, 0.6, 1));
        check("two pips give a field skill", FieldSkills.of(two, List.of()).equals(new FieldSkills.Skill(Roles.GUARD, false)));
        check("Seasoned makes it strong", FieldSkills.of(two, List.of(Roles.GUARD)).strong() && !FieldSkills.of(two, List.of(Roles.HUNTER)).strong());
        check("three pips make it strong", FieldSkills.of(Map.of(Roles.HUNTER, new Rating(Roles.HUNTER, 0.8, 3)), List.of()).strong());
        check("one pip gives none", FieldSkills.of(Map.of(Roles.HUNTER, new Rating(Roles.HUNTER, 0.6, 1)), List.of()).none() && FieldSkills.of(Map.of(), List.of()).none());
        for (String role : dev.primordia.core.nest.NestRoles.ALL) for (boolean strong : new boolean[] {true, false}) {
            var s = new FieldSkills.Skill(role, strong);
            check("code reads back: " + s, FieldSkills.Skill.of(s.code()).equals(s));
        }
        check("no code, no skill", FieldSkills.Skill.NONE.code() == 0 && FieldSkills.Skill.of(0).none() && FieldSkills.Skill.of(99).none());
        check("no healing in a fight", !FieldSkills.rested(1000, 1000 - FieldSkills.REST_TICKS + 1, false) && !FieldSkills.rested(1000, 0, true) && FieldSkills.rested(1000, 1000 - FieldSkills.REST_TICKS, false));
        check("one pulse a pack", !FieldSkills.mends(1000, 1000 - FieldSkills.MEND_TICKS_STRONG + 1, true) && !FieldSkills.mends(1000, 1000 - FieldSkills.MEND_TICKS_STRONG, false)
                && FieldSkills.mends(1000, 1000 - FieldSkills.MEND_TICKS, false));
        check("less for one just hurt", NestHealing.mends(0) == NestHealing.MENDS_HURT && NestHealing.mends(NestHealing.HURT_TICKS) == NestHealing.MENDS);
        float paid = 0, mended = 0;
        int food = 0;
        while (mended < 20) {
            int f = NestHealing.food(paid, NestHealing.MENDS);
            food += f;
            paid += f * NestHealing.HEALTH_PER_FOOD - NestHealing.MENDS;
            mended += NestHealing.MENDS;
        }
        check("a food point per 4 health: " + food, food == 5);
    }

    /** Hurt companions get well by themselves: in Storage within a day, beside their owner more slowly and only after a fight. */
    private static void resting() {
        check("a day in Storage heals all of it", Resting.inBox(0, Resting.BOX_TICKS) == 1 && Resting.inBox(0.5f, Resting.BOX_TICKS) == 1);
        check("half a day heals half", Math.abs(Resting.inBox(0.25f, Resting.BOX_TICKS / 2) - 0.75f) < 1e-6);
        check("no time, or a clock put back, takes nothing away", Resting.inBox(0.4f, 0) == 0.4f && Resting.inBox(0.4f, -5000) == 0.4f);
        check("not in a fight, nor just after a blow", !Resting.mends(10_000, 0, true) && !Resting.mends(Resting.QUIET_TICKS - 1, 0, false)
                && Resting.mends(Resting.QUIET_TICKS, 0, false));
        float all = Resting.step(20) * Resting.WITH_YOU_TICKS / Resting.STEP;
        check("beside its owner it is slower than Storage, and gets there", Math.abs(all - 20) < 1e-3 && Resting.WITH_YOU_TICKS > Resting.BOX_TICKS);
    }

    /** The order of the box: newcomers, stars, then as chosen; plain ones of a kind in one bunch, and nobody who matters in it. */
    /** A new friend's pop-up: its time runs only while it is seen, runs out once, and its two buttons don't overlap. */
    private static void friendCall() {
        var call = new dev.primordia.core.nest.FriendCall();
        int frames = 0;
        while (!call.seen(16) && frames < 10_000) frames++;
        check("it stays about ten seconds", frames > 600 && frames < 640 && call.gone() == 1);
        check("its time runs out once", !call.seen(16));
        var late = new dev.primordia.core.nest.FriendCall();
        late.seen(60_000);
        check("a minute behind another screen costs it nothing", late.gone() < 0.02);
        double[][] places = {{0.7, 0.2, 0.1, 0.05}, {0.8, 0.2, 0.15, 0.05}};
        check("a finger finds Swap", dev.primordia.core.nest.FriendCall.at(places, 0.75, 0.22) == 0);
        check("and Send to box, from where Swap ends", dev.primordia.core.nest.FriendCall.at(places, 0.8, 0.22) == 1);
        check("and nothing beside them", dev.primordia.core.nest.FriendCall.at(places, 0.75, 0.26) == -1 && dev.primordia.core.nest.FriendCall.at(new double[0][], 0.75, 0.22) == -1);
    }

    private static void box() {
        record C(String name, dev.primordia.core.nest.Box.Card card) {}
        java.util.function.BiFunction<String, int[], C> c = (n, v) -> new C(n, new dev.primordia.core.nest.Box.Card(n.substring(0, 1), n, v[0], v[1], v[2], v[3] == 1, v[3] == 2, v[3] != 3));
        List<C> all = List.of(c.apply("A1", new int[] {10, 5, 0, 0}), c.apply("A2", new int[] {90, 1, 1, 0}), c.apply("A3", new int[] {0, 9, 2, 2}), c.apply("B1", new int[] {50, 7, 3, 0}),
                c.apply("A4", new int[] {0, 2, 4, 1}), c.apply("A5", new int[] {20, 3, 5, 3}), c.apply("A6", new int[] {30, 4, 6, 0}));
        java.util.function.BiFunction<dev.primordia.core.nest.Box.Sort, Boolean, String> said = (sort, bunched) -> dev.primordia.core.nest.Box.tiles(all, C::card, sort, x -> true, bunched).stream()
                .map(t -> t.of().stream().map(C::name).collect(java.util.stream.Collectors.joining("+"))).collect(java.util.stream.Collectors.joining(" "));
        check("the newest first, after newcomers and stars", said.apply(dev.primordia.core.nest.Box.Sort.NEWEST, false).equals("A4 A3 A6 A5 B1 A2 A1"));
        check("the closest first", said.apply(dev.primordia.core.nest.Box.Sort.BOND, false).equals("A4 A3 A2 B1 A6 A5 A1"));
        check("the strongest first", said.apply(dev.primordia.core.nest.Box.Sort.MIGHT, false).equals("A4 A3 B1 A1 A6 A5 A2"));
        check("by name", said.apply(dev.primordia.core.nest.Box.Sort.NAME, false).equals("A4 A3 A1 A2 A5 A6 B1"));
        check("a bunch holds only plain ones of a kind, and lies where its first would", said.apply(dev.primordia.core.nest.Box.Sort.BOND, true).equals("A4 A3 A2+A6+A1 B1 A5"));
        check("only those asked for", dev.primordia.core.nest.Box.tiles(all, C::card, dev.primordia.core.nest.Box.Sort.NEWEST, x -> x.name().startsWith("B"), true).size() == 1);
        check("a sort it doesn't know is the newest", dev.primordia.core.nest.Box.Sort.of("junk") == dev.primordia.core.nest.Box.Sort.NEWEST);
        for (var e : Map.of("plains", "plains", "snowy_taiga", "snow", "windswept_hills", "peaks", "warm_ocean", "sea", "bamboo_jungle", "jungle", "dark_forest", "forest", "lush_caves", "caves", "wooded_badlands", "badlands", "", "").entrySet())
            check("the land of " + e.getKey(), dev.primordia.core.nest.Box.land(e.getKey()).equals(e.getValue()));
    }

    public static void main(String[] args) {
        box();
        friendCall();
        check("ten days make it Seasoned", NestService.seasoned(Map.of(Roles.GUARD, NestService.DAYS, Roles.HUNTER, NestService.DAYS - 1)).equals(List.of(Roles.GUARD)));
        var body = Map.of(Roles.GUARD, new Rating(Roles.GUARD, 0.8, 1), Roles.HUNTER, new Rating(Roles.HUNTER, 0.5, 0), Roles.GATHERER, new Rating(Roles.GATHERER, 1, 3));
        var better = NestService.with(body, List.of(Roles.GUARD, Roles.HUNTER, Roles.GATHERER));
        check("one more pip and a little skill", better.get(Roles.GUARD).pips() == 2 && better.get(Roles.GUARD).skill() > 0.8);
        check("nothing for what the body can't do", better.get(Roles.HUNTER).pips() == 0);
        check("three become four", better.get(Roles.GATHERER).pips() == 4);
        check("others as they were", NestService.with(body, List.of()).equals(body));
        check("days add up", NestService.plus(Map.of(Roles.GUARD, 4), Map.of(Roles.GUARD, 2, Roles.HUNTER, 1)).equals(Map.of(Roles.GUARD, 6, Roles.HUNTER, 1)));

        Sight near = new Sight(Kind.FOSSIL, "", 60, 20, 0), far = new Sight(Kind.FOSSIL, "", 0, 20, 120), herd = new Sight(Kind.HERD, "Mossback", -30, 64, 30),
                fresh = new Sight(Kind.NEW_SPECIES, "Odd | Name", -90, 64, 0);
        check("a new species first", NestScouting.choose(List.of(near, far, herd, fresh), List.of(), 0, 0).orElseThrow().equals(fresh));
        check("then the nearest of a kind", NestScouting.choose(List.of(far, near, herd), List.of(), 0, 0).orElseThrow().equals(near));
        check("not the same kind twice running if there is another", NestScouting.choose(List.of(far, herd), List.of(near), 0, 0).orElseThrow().equals(herd));
        check("but better than nothing", NestScouting.choose(List.of(far), List.of(near), 0, 0).orElseThrow().equals(far));
        check("never a place it told of lately", NestScouting.choose(List.of(near), List.of(near, herd), 0, 0).isEmpty());
        check("nothing seen, nothing told", NestScouting.choose(List.of(), List.of(), 0, 0).isEmpty());
        for (Sight s : List.of(near, herd, fresh)) check("reads back: " + s, Sight.parse(s.line()).orElseThrow().equals(s));
        check("junk is no lead", Sight.parse("").isEmpty() && Sight.parse("CAKE|1|2|3|").isEmpty() && Sight.parse("FOSSIL|a|2|3|").isEmpty());
        check("a better Scout sees farther", NestScouting.range(1) == 64 && NestScouting.range(3) == 128 && NestScouting.range(4) > NestScouting.range(3));
        fieldSkills();
        recovery();
        resting();
        travel();
        System.out.println("Nest service tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
