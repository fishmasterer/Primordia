package dev.primordia.core;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Dependency-free checks for the galaxy, drive range and charting. Run with {@code ./gradlew galaxyTests}. */
public final class GalaxyTests {
    private static int passed, failed;
    private static final int[] SIZES = {100, 300, 1000};

    public static void main(String[] args) throws Exception {
        sameSeedSameGalaxy();
        spacingAndCounts();
        blackHoles();
        homeCluster();
        clusterPlanetsAreAsReachableAsEver();
        rangeAndCost();
        empires();
        charting();
        hops();
        System.out.println("Galaxy tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void sameSeedSameGalaxy() {
        check("the same seed gives the same galaxy", Galaxy.generate(42, 300).stars().equals(Galaxy.generate(42, 300).stars()));
        check("another seed gives another", !Galaxy.generate(42, 300).stars().equals(Galaxy.generate(43, 300).stars()));
        // Charted stars are saved by address, so an update that moves this breaks every world's map. See Galaxy.
        long print = fingerprint(Galaxy.generate(42, 300));
        check("seed 42's galaxy hasn't moved since it shipped: " + print, print == FINGERPRINT);
        check("a size outside the limits is brought inside", Galaxy.generate(1, 5).size() == 100 && Galaxy.generate(1, 5000).size() == 1000);
    }

    private static final long FINGERPRINT = -2757988480539226109L;

    private static long fingerprint(Galaxy g) {
        long h = 17;
        for (Star s : g.stars()) {
            h = h * 31 + Math.round(s.x() * 1000);
            h = h * 31 + Math.round(s.y() * 1000);
            h = h * 31 + s.name().hashCode();
            h = h * 31 + s.kind().id.hashCode();
            h = h * 31 + s.link();
            for (Star.Stub p : s.planets()) h = h * 31 + p.seed() + p.orbit();
        }
        return h;
    }

    static void spacingAndCounts() {
        for (int size : SIZES) {
            for (long seed = 1; seed <= 5; seed++) {
                Galaxy g = Galaxy.generate(seed, size);
                String at = " (" + size + " stars, seed " + seed + ")";
                double closest = 1e9;
                boolean addresses = true, planets = true;
                Set<String> names = new HashSet<>();
                int inner = 0;
                for (int i = 0; i < g.stars().size(); i++) {
                    Star s = g.stars().get(i);
                    addresses &= s.address() == i;
                    names.add(s.name());
                    if (s.distance(g.centre()) < g.radius() / 2) inner++;
                    planets &= s.planets().size() <= 4;
                    for (int p = 1; p < s.planets().size(); p++) planets &= s.planets().get(p).orbit() > s.planets().get(p - 1).orbit();
                    if (s.kind() == Star.Kind.YOUNG || s.kind() == Star.Kind.BLACK_HOLE) planets &= s.planets().isEmpty();
                    for (int j = i + 1; j < g.stars().size(); j++) closest = Math.min(closest, s.distance(g.stars().get(j)));
                }
                check("as many stars as asked for" + at, g.stars().size() == size);
                check("an address is a star's place in the list" + at, addresses);
                check("no two share a name" + at, names.size() == size);
                check("none too close: " + closest + at, closest >= Galaxy.SPACING);
                check("0 to 4 planets, each further out than the last, none at young stars or black holes" + at, planets);
                // The inner half of the way out is a quarter of the disc.
                check("denser toward the centre: " + inner + at, inner > size * 0.3);
            }
        }
    }

    static void blackHoles() {
        for (int size : SIZES) {
            Galaxy g = Galaxy.generate(7, size);
            int holes = 0;
            boolean pairs = true;
            for (Star s : g.stars()) {
                if (s.kind() != Star.Kind.BLACK_HOLE) {
                    pairs &= s.link() == -1;
                    continue;
                }
                holes++;
                Star other = g.star(s.link()).orElse(s);
                pairs &= other != s && other.kind() == Star.Kind.BLACK_HOLE && other.link() == s.address();
            }
            check("black holes come in pairs that lead to each other (" + holes + " of " + size + ")", holes >= 4 && holes % 2 == 0 && pairs);
        }
    }

    static void homeCluster() {
        for (int size : SIZES) for (long seed = 1; seed <= 20; seed++) {
            Galaxy g = Galaxy.generate(seed, size);
            Star home = g.home(), near = g.role(Star.Role.NEAR), far = g.role(Star.Role.FAR);
            String at = " (" + size + " stars, seed " + seed + ")";
            check("home is two thirds of the way out" + at, Math.abs(home.distance(g.centre()) / g.radius() - 2 / 3.0) < 1e-6);
            List<Star> byDistance = g.stars().stream().sorted(java.util.Comparator.comparingDouble(home::distance)).toList();
            check("the cluster is home and its two nearest neighbours" + at, byDistance.get(1) == near && byDistance.get(2) == far);
            check("the centre is the centre" + at, g.centre().kind() == Star.Kind.CENTRE && g.centre().x() == 0 && g.centre().y() == 0);
            check("the Gloam hold stars round it, and not home" + at, g.stars().stream().filter(g::gloam).count() >= 3 && !g.gloam(home));
            // Past the cluster there is somewhere to go: from the first neighbour with drive two, and nearly everywhere with drive three.
            check("drive two reaches past the cluster" + at, g.stars().stream().anyMatch(s -> !s.role().cluster() && DriveRange.reaches(2, near.distance(s))));
            check("drive three reaches nearly every star, hop by hop: " + spread(g, 3) + at, spread(g, 3) >= size * 0.95);
            check("and drive five all of them" + at, spread(g, 5) == size);
        }
    }

    /** How many stars hops of this drive reach from home, given fuel enough. */
    private static int spread(Galaxy g, int drive) {
        Set<Integer> seen = new HashSet<>(Set.of(g.home().address()));
        List<Star> todo = new java.util.ArrayList<>(List.of(g.home()));
        while (!todo.isEmpty()) {
            Star s = todo.removeLast();
            for (Star o : g.stars()) if (DriveRange.reaches(drive, s.distance(o)) && seen.add(o.address())) todo.add(o);
        }
        return seen.size();
    }

    /** Reads the shipped planet files, so moving a planet to a star its drive can't reach fails here. */
    static void clusterPlanetsAreAsReachableAsEver() throws Exception {
        Galaxy g = Galaxy.generate(42, 300);
        int n = 0;
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/planets"))) {
            for (Path f : files.sorted().toList()) {
                String json = Files.readString(f), name = f.getFileName().toString();
                int ring = Integer.parseInt(field(json, "ring", "\\d+"));
                Star.Role role = Star.Role.of(field(json, "star", "\"\\w*\"").replace("\"", ""), ring);
                check(name + " is at its old ring's star", role.ring == ring && role != Star.Role.NONE);
                check(name + " has an orbit", Integer.parseInt(field(json, "orbit", "\\d+")) > 0);
                n++;
                if (ring == 0) continue; // the Kiln needs marks and no drive
                double d = g.home().distance(g.role(role));
                check(name + ": drive " + ring + " reaches it and the one before doesn't",
                        DriveRange.reaches(ring, d) && (ring == 1 || !DriveRange.reaches(ring - 1, d)));
                check(name + " costs from home what it always did", DriveRange.planetCost(ring, d, false) == ring);
                for (Star.Role from : Star.Role.values()) if (from != Star.Role.NONE) {
                    int cost = DriveRange.planetCost(ring, g.role(from).distance(g.role(role)), false);
                    check(name + " never costs more than it did, from " + from, cost >= 1 && cost <= ring);
                }
            }
        }
        check("all nine stops: " + n, n == 9);
        check("a planet file that names no star goes by its ring", Star.Role.of("", 2) == Star.Role.NEAR && Star.Role.of("", 0) == Star.Role.CENTRE);
        check("a file can name another", Star.Role.of("far", 1) == Star.Role.FAR);
    }

    private static String field(String json, String key, String value) {
        var m = Pattern.compile("\"" + key + "\"\\s*:\\s*(" + value + ")").matcher(json);
        return m.find() ? m.group(1) : "0";
    }

    static void rangeAndCost() {
        for (int i = 2; i <= DriveRange.MAX_LEVEL; i++) check("each drive reaches further: " + i, DriveRange.of(i) > DriveRange.of(i - 1));
        check("drive one stays at its star", DriveRange.of(1) < Galaxy.SPACING);
        check("drives four and five have ranges for later", DriveRange.MAX_LEVEL == 5);
        for (ShipPart p : ShipPart.values()) {
            if (p.slot != ShipPart.Slot.DRIVE) continue;
            boolean paid = true;
            for (double d = 0; d <= DriveRange.of(p.ring); d += 0.5) paid &= DriveRange.cost(d) <= p.ring;
            check("no hop a " + p.title + " can make costs more than its level", paid);
        }
        // ShipRules won't build a ship whose tank is smaller than its drive's level, so the two make the promise.
        ShipDesign small = ShipDesign.starter(dev.primordia.core.voyage.Hull.DART);
        check("a full tank makes any hop its drive can", ShipRules.stats(small).tank() >= DriveRange.cost(DriveRange.of(small.drive().ring)));
        check("a longer hop costs more", DriveRange.cost(20) == 2 && DriveRange.cost(40) == 3 && DriveRange.cost(80) == 5);
        check("landing where you already orbit is paid for", DriveRange.planetCost(3, 0, true) == 0);
    }

    static void empires() {
        Map<String, Integer> bearings = Map.of("korrund", 125, "lumen", 215, "tessellate", 305, "vashti", 35);
        for (int size : SIZES) for (long seed = 1; seed <= 10; seed++) {
            Galaxy g = Galaxy.generate(seed, size);
            var at = g.empireStars(bearings);
            check("four empires, four stars", at.size() == 4 && new HashSet<>(at.values()).size() == 4);
            check("past the cluster, near it, and out of the Gloam's reach", at.keySet().stream().map(a -> g.star(a).orElseThrow())
                    .allMatch(s -> s.role() == Star.Role.NONE && !g.gloam(s) && g.home().distance(s) > DriveRange.FAR && g.home().distance(s) < 110));
            check("the same each time", at.equals(g.empireStars(bearings)));
        }
    }

    static void charting() {
        Galaxy g = Galaxy.generate(42, 300);
        Star home = g.home(), near = g.role(Star.Role.NEAR);
        var fresh = Charting.known(g, Set.of(), Charting.sight(1));
        check("home is charted from the start", fresh.get(home.address()) == Charting.State.CHARTED);
        check("the neighbours and the centre are seen, as they were on the old chart", fresh.get(near.address()) == Charting.State.SEEN
                && fresh.get(g.role(Star.Role.FAR).address()) == Charting.State.SEEN && fresh.get(g.centre().address()) == Charting.State.SEEN);
        check("the rest of the galaxy is dark", fresh.size() == 4);
        var more = Charting.known(g, Set.of(near.address()), Charting.sight(1));
        check("charting a star shows what is in range of it", more.get(near.address()) == Charting.State.CHARTED && more.size() > fresh.size()
                && more.entrySet().stream().filter(e -> !fresh.containsKey(e.getKey())).allMatch(e -> e.getValue() == Charting.State.SEEN
                && g.star(e.getKey()).orElseThrow().distance(near) <= Charting.sight(1)));
        check("seen stars don't show more themselves", more.size() < 60);
        check("a better drive sees further", Charting.known(g, Set.of(near.address()), Charting.sight(3)).size() > more.size());
        check("an address that isn't there does nothing", Charting.known(g, Set.of(9999, -4), Charting.sight(1)).equals(fresh));

        Set<Integer> paid = new HashSet<>();
        int times = 0;
        for (int star = 0; star < 30; star++) for (int visit = 0; visit < 2; visit++) if (Charting.pays(paid, star)) {
            paid.add(star);
            times++;
        }
        check("ten stars pay, once each", times == 10);
    }

    static void hops() {
        Galaxy g = Galaxy.generate(42, 300);
        Star home = g.home(), near = g.role(Star.Role.NEAR), far = g.role(Star.Role.FAR);
        var seen = Charting.State.SEEN;
        check("a hop in range", Charting.refusal(true, true, home, near, seen, 2, 2).isEmpty());
        check("only the pilot", Charting.refusal(false, true, home, near, seen, 2, 2).equals(Optional.of(Charting.Refusal.NOT_PILOT)));
        check("not from the ground", Charting.refusal(true, false, home, near, seen, 2, 2).equals(Optional.of(Charting.Refusal.TOO_LOW)));
        check("not past the drive's range", Charting.refusal(true, true, home, far, seen, 2, 9).equals(Optional.of(Charting.Refusal.OUT_OF_RANGE)));
        check("not without fuel", Charting.refusal(true, true, home, near, seen, 2, 1).equals(Optional.of(Charting.Refusal.NO_FUEL)));
        check("not to a star nobody has seen", Charting.refusal(true, true, home, near, Charting.State.UNKNOWN, 2, 2).equals(Optional.of(Charting.Refusal.UNKNOWN)));
        check("not to nowhere", Charting.refusal(true, true, home, null, seen, 2, 2).equals(Optional.of(Charting.Refusal.UNKNOWN)));
        check("not to where you are", Charting.refusal(true, true, near, near, seen, 2, 2).equals(Optional.of(Charting.Refusal.ALREADY_THERE)));

        // Going down to a planet with the price worked out for where the ship is.
        Planet scald = new Planet("Scald", 2, 0, "primordia:scald", true, 1, List.of(), List.of(), 0, "");
        String earth = "minecraft:overworld";
        check("in orbit with an empty tank you can still land", PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 2, 0, false, 0).isEmpty());
        check("the drive still gates its planets", PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 1, 9, false, 0)
                .equals(Optional.of(PlanetRules.JumpRefusal.RING_LOCKED)));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
