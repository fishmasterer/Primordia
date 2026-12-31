package dev.primordia.core;

import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.CrossingRules;
import dev.primordia.core.voyage.CrossingRules.Fighter;
import dev.primordia.core.voyage.CrossingRules.Foes;
import dev.primordia.core.voyage.CrossingRules.Gloam;
import dev.primordia.core.voyage.CrossingRules.Id;
import dev.primordia.core.voyage.CrossingRules.Trip;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.VoyageGuide.Rift;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.ShipClass;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for the Crossing board. Run with {@code ./gradlew crossingTests}. */
public final class CrossingTests {
    private static int passed, failed;
    private static final int REACH = (int) DriveRange.of(4);

    public static void main(String[] args) throws Exception {
        trips();
        fights();
        lines();
        System.out.println("Crossing tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Trip trip(Galaxy g, int tank, Set<Integer> colonies) {
        return CrossingRules.trip(g, g.home(), REACH, 4, tank, 10, colonies, CrossingRules.Depots.NONE, a -> false).orElseThrow();
    }

    static void trips() {
        int helped = 0, galaxies = 12, least = 99, most = 0;
        boolean ends = true, never = true, same = true;
        for (int seed = 0; seed < galaxies; seed++) {
            Galaxy g = Galaxy.generate(seed * 977L + 5, 300);
            Trip bare = trip(g, 4, Set.of());
            least = Math.min(least, bare.warps());
            most = Math.max(most, bare.warps());
            ends &= bare.stars().get(bare.warps() - 1) == g.centre().address() && bare.stations() == 0 && bare.waits() > 0;
            // One colony at any star by the way never makes the trip longer to wait for, and somewhere it makes it shorter.
            boolean better = false;
            for (Star s : g.stars()) {
                if (s.address() % 9 != 0 || g.gloam(s) || s.address() == g.home().address()) continue;
                Trip t = trip(g, 4, Set.of(s.address()));
                never &= t.seconds() <= bare.seconds();
                better |= t.seconds() < bare.seconds() && t.stations() == 1;
            }
            if (better) helped++;
            // A weak drive is told of the trip a Rift drive makes.
            same &= CrossingRules.trip(g, g.home(), 26, 2, 4, 10, Set.of(), CrossingRules.Depots.NONE, a -> false).orElseThrow().equals(bare);
        }
        check("the Kiln is reached in every galaxy, in " + least + " to " + most + " warps", ends && least >= 4 && most <= 12);
        check("a colony never makes it worse", never);
        check("and in most galaxies one by the way saves a wait: " + helped + " of " + galaxies, helped * 2 > galaxies);
        check("a weaker drive sees the trip it is saving for", same);

        Galaxy g = Galaxy.generate(42, 300);
        Trip t = trip(g, 4, Set.of());
        Set<Integer> all = new HashSet<>(t.stars());
        Trip full = trip(g, 4, all);
        check("colonies all along it end the waits", full.waits() == 0 && full.seconds() == 0 && full.stations() > 0);
        check("a big enough tank needs none", trip(g, 40, Set.of()).waits() == 0);
        check("a better reactor waits less", CrossingRules.trip(g, g.home(), REACH, 4, 4, 30, Set.of(), CrossingRules.Depots.NONE, a -> false).orElseThrow().seconds() < t.seconds());
        java.util.function.IntPredicate theirs = a -> g.star(a).filter(g::gloam).isPresent();
        Trip large = CrossingRules.trip(g, g.home(), REACH, 4, 60, 10, Set.of(), CrossingRules.Depots.NONE, theirs).orElseThrow();
        check("a large tank lasts through the Gloam's space at war", !large.stuck() && large.waits() == 0 && !t.stuck());
        Trip filled = CrossingRules.fly(9, List.of(1, 2, 3), List.of(1, 2, 2), 4, 10, Set.of(), CrossingRules.Depots.NONE, a -> a == 2);
        check("the tank is filled before the border, where nothing fills it inside", filled.waits() == 1 && filled.dry() == 1 && filled.stations() == 0 && !filled.stuck());
        check("too small a one runs dry there, unless a colony fills it", CrossingRules.fly(9, List.of(1, 2, 3), List.of(1, 2, 2), 3, 10, Set.of(), CrossingRules.Depots.NONE, a -> a == 2).stuck() && !CrossingRules.fly(9, List.of(1, 2, 3), List.of(1, 2, 2), 3, 10, Set.of(2), CrossingRules.Depots.NONE, a -> a == 2).stuck());
        int low = 0, enough = 0;
        for (int seed = 0; seed < galaxies; seed++) {
            Galaxy at = Galaxy.generate(seed * 977L + 5, 300);
            java.util.function.IntPredicate held = a -> at.star(a).filter(at::gloam).isPresent();
            if (CrossingRules.trip(at, at.home(), REACH, 4, 4, 10, Set.of(), CrossingRules.Depots.NONE, held).orElseThrow().stuck()) low++;
            if (!CrossingRules.trip(at, at.home(), REACH, 4, 8, 10, Set.of(), CrossingRules.Depots.NONE, held).orElseThrow().stuck()) enough++;
        }
        check("at war the least tank runs dry in " + low + " galaxies and twice that lasts in " + enough, low > galaxies / 2 && enough == galaxies);
        check("a ship too heavy to hop has no way", CrossingRules.trip(g, g.home(), 3, 4, 4, 10, Set.of(), CrossingRules.Depots.NONE, a -> false).isEmpty());
        check("at the Kiln there is nowhere to go", CrossingRules.trip(g, g.centre(), REACH, 4, 4, 10, Set.of(), CrossingRules.Depots.NONE, a -> false).orElseThrow().warps() == 0);
        Galaxy reaching = Galaxy.reaching(42, 300, 0, Galaxy.SPORE);
        long before = System.nanoTime();
        Set<Integer> many = new HashSet<>();
        for (int i = 1; i < 300; i += 10) many.add(i);
        Trip big = trip(reaching, 4, many);
        long ms = (System.nanoTime() - before) / 1_000_000;
        check("thirty colonies in a galaxy of Spore's size take " + ms + " ms", big.waits() <= t.waits() && ms < 1000);
    }

    private static CrossingRules.Gun gun(ShipPart p) {
        return new CrossingRules.Gun(BeltRules.tool(p), Combat.kind(p));
    }

    private static Fighter ship(double hull, ShipClass size, boolean pack, ShipPart... guns) {
        return new Fighter(hull, hull / 2, java.util.Arrays.stream(guns).map(CrossingTests::gun).toList(), size, false, pack, false, false);
    }

    static final Foes WAR = new Foes(2, 3, 3, 5, 0);

    static void fights() {
        int bare = CrossingRules.holds(ship(60, ShipClass.A, false, ShipPart.PULSE_CANNON), 0), big = CrossingRules.holds(ship(600, ShipClass.C, false, ShipPart.PULSE_CANNON), 0);
        check("a bare ship can't hold off a whole stop: " + bare, bare < 3);
        check("the toughest can: " + big, big >= 3);
        int last = 0;
        boolean up = true;
        for (int hull = 60; hull <= 600; hull += 60) {
            int n = CrossingRules.holds(ship(hull, ShipClass.B, false, ShipPart.PULSE_CANNON), 0);
            up &= n >= last;
            last = n;
        }
        check("more hull never holds off fewer", up);
        check("tougher foes are harder", CrossingRules.holds(ship(300, ShipClass.C, false, ShipPart.PULSE_CANNON), 5) < CrossingRules.holds(ship(300, ShipClass.C, false, ShipPart.PULSE_CANNON), 0));
        check("a bomb is no gun against ships", !ship(600, ShipClass.C, true, ShipPart.GROUND_BOMB).armed());
        check("nor is a lance that only knocks out systems", !ship(600, ShipClass.C, true, ShipPart.STATIC_LANCE).armed());
        List<CrossingRules.Gun> one = List.of(gun(ShipPart.PULSE_CANNON));
        check("a big ship is strong with a Repair pack only", ship(120, ShipClass.C, true, ShipPart.PULSE_CANNON).strong() && !ship(120, ShipClass.C, false, ShipPart.PULSE_CANNON).strong());
        check("a pair of guns does for a small one", new Fighter(60, 30, one, ShipClass.A, true, true, false, false).strong() && !ship(60, ShipClass.A, true, ShipPart.PULSE_CANNON).strong());
        check("a fighting crew is worth one class, not two", new Fighter(90, 45, one, ShipClass.B, false, false, true, false).strong() && !new Fighter(60, 30, one, ShipClass.A, false, false, true, false).strong());
        check("nothing crippled or unarmed is strong", !new Fighter(120, 60, one, ShipClass.C, true, true, true, true).strong() && !ship(120, ShipClass.C, true).strong());
    }

    static void lines() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        Optional<Trip> waits = Optional.of(new Trip(List.of(1, 2, 0), 9, 0, 2, 170, 1, false, -1)), some = Optional.of(new Trip(List.of(1, 2, 0), 9, 1, 1, 80, 2, false, -1)),
                none = Optional.of(new Trip(List.of(1, 0), 4, 0, 0, 0, -1, false, -1)), enough = Optional.of(new Trip(List.of(1, 0), 4, 1, 0, 0, -1, false, -1));
        var depots = List.of(Optional.of(new Trip(List.of(1, 2, 0), 9, 1, 1, 80, 2, false, 1)), Optional.of(new Trip(List.of(1, 0), 4, 1, 0, 0, -1, false, 1)));
        Set<String> said = new HashSet<>();
        boolean four = true, worded = true;
        check("The stop where the tank runs dry, or a free one before it", waits.get().station(a -> true).equals(Optional.of(1)) && some.get().station(a -> a == 1).equals(Optional.of(1)));
        check("None after it, and none without a wait", waits.get().station(a -> a == 2).isEmpty() && none.get().station(a -> true).isEmpty());
        for (Rift rift : Rift.values()) for (var trip : List.of(waits, some, none, enough, depots.get(0), depots.get(1), Optional.<Trip>empty())) for (Gloam gloam : Gloam.values())
            for (int n = 0; n < 3; n++) for (Fighter f : List.of(ship(60, ShipClass.A, false), ship(10, ShipClass.A, false, ShipPart.PULSE_CANNON), ship(30, ShipClass.A, false, ShipPart.PULSE_CANNON), ship(60, ShipClass.A, false, ShipPart.PULSE_CANNON), ship(600, ShipClass.C, true, ShipPart.PULSE_CANNON),
                        new Fighter(60, 0, List.of(), ShipClass.A, false, false, false, true)))
                for (Foes foes : List.of(WAR, new Foes(0, 3, 3, 5, 0))) {
                    var b = CrossingRules.board(rift, 7, 25, trip, List.of("a", "b").subList(0, n), f, gloam, foes);
                    four &= b.lines().stream().map(CrossingRules.Line::id).toList().equals(List.of(Id.values()));
                    worded &= worded(lang, b.drive(), b.driveArgs().size()) && lang.contains("crossing.odds." + b.odds().id + "\"");
                    for (var l : b.lines()) {
                        worded &= worded(lang, l.says(), l.args().size()) && lang.contains("crossing.line." + l.id().id + "\"");
                        said.add(l.says());
                    }
                }
        check("there are always the same four lines", four);
        check("and words for all they can say: " + said, worded && said.size() == 21);

        List<Integer> stops = List.of(1, 2, 3, 0), costs = List.of(3, 3, 3, 3);
        Trip both = CrossingRules.fly(9, stops, costs, 4, 10, Set.of(1), new CrossingRules.Depots(Set.of(1), Set.of(2, 3)), a -> false);
        check("an ally's Depot fills the ship once, a colony of your own by landing: " + both, both.stations() == 2 && both.depot() == 2 && both.waits() == 1);
        Trip own = CrossingRules.fly(9, stops, costs, 4, 10, Set.of(1, 2, 3), new CrossingRules.Depots(Set.of(2, 3, 0), Set.of()), a -> false);
        check("with none of an ally's, the first of your own serves: " + own, own.stations() == 3 && own.depot() == 2 && own.waits() == 0);
        check("no Depot serves where the Gloam rise, nor at the Kiln", CrossingRules.fly(9, stops, costs, 60, 10, Set.of(), new CrossingRules.Depots(Set.of(), Set.of(3, 0)), a -> a == 3).depot() == -1);

        var bare = CrossingRules.board(Rift.FITTED, 0, 25, waits, List.of(), ship(60, ShipClass.A, false, ShipPart.PULSE_CANNON), Gloam.WAR, WAR);
        check("a bare ship at war has no strong line, and may still go", bare.odds() == CrossingRules.Odds.BARE && bare.lines().stream().noneMatch(CrossingRules.Line::strong) && bare.open());
        var ready = CrossingRules.board(Rift.FITTED, 0, 25, enough, List.of("a", "b"), ship(120, ShipClass.C, true, ShipPart.PULSE_CANNON), Gloam.WAR, WAR);
        check("stations, a fleet and a good ship make a war a parade", ready.odds() == CrossingRules.Odds.PARADE && ready.lines().stream().filter(CrossingRules.Line::strong).count() == 3);
        var peace = CrossingRules.board(Rift.FAR, 7, 25, enough, List.of("a", "b"), ship(60, ShipClass.A, false), Gloam.PEACE, WAR);
        check("the drive is the only lock", peace.odds() == CrossingRules.Odds.CALM && !peace.open() && peace.driveArgs().equals(List.of("25", "7")));
    }

    /** Whether the lang file has this text, and it asks for no more than it is given. */
    private static boolean worded(String lang, String key, int args) {
        int at = lang.indexOf("\"primordia.ui.voyage.crossing." + key + "\": \"");
        if (at < 0) return false;
        String text = lang.substring(at, lang.indexOf('\n', at));
        return text.replace("%%", "").split("%", -1).length - 1 <= args;
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
