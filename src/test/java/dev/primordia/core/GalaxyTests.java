package dev.primordia.core;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.EmpireSpace;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.MapLight;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetLives;
import dev.primordia.core.galaxy.PlanetOres;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.planetgen.RolledPlanet.Climate;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.SurveyRules;

import dev.primordia.core.wild.GroundTints;
import dev.primordia.core.wild.PlanetNatives;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.ArrayList;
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
        mapLight();
        empireSpace();
        sameSeedSameGalaxy();
        spacingAndCounts();
        blackHoles();
        reach();
        chart();
        check("a small server opens six planets", dev.primordia.core.galaxy.PlanetRoom.most(6, 2048, 10) == 6 && dev.primordia.core.galaxy.PlanetRoom.most(6, 1024, 10) == 6);
        check("one with memory opens more, sixteen at most", dev.primordia.core.galaxy.PlanetRoom.most(6, 3072, 10) == 8 && dev.primordia.core.galaxy.PlanetRoom.most(6, 4096, 10) == 16 && dev.primordia.core.galaxy.PlanetRoom.most(6, 65536, 4) == 16);
        check("fewer where players see far", dev.primordia.core.galaxy.PlanetRoom.most(6, 4096, 32) == 6);
        check("and what a server sets is kept to", dev.primordia.core.galaxy.PlanetRoom.most(2, 65536, 10) == 2 && dev.primordia.core.galaxy.PlanetRoom.most(40, 2048, 10) == 40);
        reachKeepsTheCore();
        lookups();
        homeCluster();
        clusterPlanetsAreAsReachableAsEver();
        rangeAndCost();
        empires();
        charting();
        hops();
        camera();
        starPlanets();
        lives();
        natives();
        sites();
        System.out.println("Galaxy tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** What is left on planets to be found: where it lies, and that each kind can be built and walked into. */
    static void sites() {
        int planets = 0, several = 0, dead = 0, one = 0, many = 0;
        boolean same = true, dry = true, clear = true, apart = true, inside = true, own = true, counted = true, deep = true;
        Set<Site.Kind> kinds = new HashSet<>();
        Galaxy g = Galaxy.generate(99, 100);
        for (int i = 0; i < 12; i++) {
            Star star = g.stars().get(i * 7 + 3);
            List<PlanetRecipe> rolled = StarPlanets.roll(star).subList(0, star.planets().size());
            for (int k = 0; k < rolled.size(); k++) {
                PlanetRecipe r = rolled.get(k);
                planets++;
                var sites = r.sites();
                same &= sites.equals(PlanetSites.roll(r, star.turn() + k));
                counted &= sites.stream().filter(x -> !x.kind().sunk()).count() <= PlanetSites.MOST && sites.stream().filter(x -> x.kind().sunk()).count() <= (r.sea() ? 1 : 0);
                long onLand = sites.stream().filter(x -> !x.kind().sunk()).count();
                if (onLand == 1) one++;
                if (onLand > 1) many++;
                if (r.life().isNone() && !sites.isEmpty()) dead++;
                var ground = new Ground(r.script());
                var dress = new DressingField(ground.field());
                Set<Integer> regions = new HashSet<>();
                for (Site s : sites) {
                    if (!s.kind().sunk()) kinds.add(s.kind());
                    regions.add(dress.region(s.x(), s.z(), ground.height(s.x(), s.z())));
                    if (s.kind().sunk()) deep &= ground.height(s.x(), s.z()) < r.seaLevel() - 10;
                    else dry &= r.fluid().equals("minecraft:air") || ground.height(s.x(), s.z()) > r.seaLevel();
                    inside &= Math.max(Math.abs(s.x()), Math.abs(s.z())) + s.kind().radius < PlanetRecipe.EDGE;
                    for (var pad : r.script().pads()) clear &= Math.hypot(pad.x() - s.x(), pad.z() - s.z()) > pad.radius() + s.kind().radius + 20;
                    for (Site t : sites) apart &= s == t || s.kind() != t.kind() && Math.hypot(s.x() - t.x(), s.z() - t.z()) > 100;
                    if (!s.kind().sunk()) check(s.kind() + " is one of the cards its planet was dealt", PlanetSites.cards(star.turn() + k).contains(s.kind()));
                }
                if (regions.size() > 1) several++;
                own &= !r.script().groundBlocks().contains(PlanetSites.builders(r).wall());
            }
        }
        check("a planet's sites are the same every time", same);
        check("no planet has more than " + PlanetSites.MOST, counted);
        check("about half the planets have one, and many have more: " + one + " and " + many + " of " + planets, one * 10 >= planets * 3 && many * 10 >= planets * 3);
        check("a dead world has them too", dead > 0);
        check("they stand on dry ground", dry);
        check("or well under the sea, if that is where they belong", deep);
        check("they keep clear of the landing pads", clear);
        check("they are inside the edge", inside);
        check("they are apart, and no two on a planet are of a kind", apart);
        check("they are not built of the ground's own blocks", own);

        // The deal: any five planets in a row are dealt fifteen different cards, and every kind is in the deck once.
        int onLand = Site.Kind.values().length - PlanetSites.SUNK.size();
        check("the deck holds every kind on land once", new HashSet<>(PlanetSites.DECK).size() == onLand && PlanetSites.DECK.size() == onLand);
        boolean fresh = true;
        int ones = 0;
        for (long place = 0; place < 3000; place++) {
            List<Site.Kind> run = new java.util.ArrayList<>();
            for (long k = place; run.size() < PlanetSites.FRESH; k++) run.addAll(PlanetSites.cards(k));
            fresh &= new HashSet<>(run.subList(0, PlanetSites.FRESH)).size() == PlanetSites.FRESH;
            if (PlanetSites.cards(place).size() == 1) ones++;
            fresh &= PlanetSites.cards(place).size() == PlanetSites.wanted(place);
        }
        check("any " + PlanetSites.FRESH + " cards dealt in a row are of different kinds", fresh);
        check("half the planets are dealt one: " + ones + " of 3000", ones > 1350 && ones < 1650);
        Set<List<Site.Kind>> hands = new HashSet<>();
        int threes = 0;
        for (long place = 0; place < 400; place++) if (PlanetSites.cards(place).size() == 3) {
            threes++;
            hands.add(List.copyOf(new java.util.TreeSet<>(PlanetSites.cards(place))));
        }
        check("the same three don't keep coming back together: " + hands.size() + " hands of three in " + threes, hands.size() * 10 >= threes * 9);

        // Walking out from home, as a pilot does: the planets met one after another don't repeat their finds.
        List<Site.Kind> sunk = new java.util.ArrayList<>();
        for (long seed : new long[]{42, 99}) {
            Galaxy walk = Galaxy.generate(seed, 300);
            Star home = walk.home();
            List<Star> near = walk.stars().stream().sorted(java.util.Comparator.comparingDouble((Star s) -> s.distance(home)).thenComparingInt(Star::address))
                    .filter(s -> !s.planets().isEmpty()).limit(40).toList();
            List<List<Site.Kind>> met = new java.util.ArrayList<>();
            List<List<Site.Kind>> byStar = new java.util.ArrayList<>();
            for (Star s : near) {
                List<Site.Kind> here = new java.util.ArrayList<>();
                for (PlanetRecipe r : StarPlanets.roll(s).subList(0, s.planets().size())) {
                    sunk.addAll(r.sites().stream().map(Site::kind).filter(Site.Kind::sunk).toList());
                    List<Site.Kind> k = r.sites().stream().map(Site::kind).filter(x -> !x.sunk()).toList(); // the deal on land
                    met.add(k);
                    here.addAll(k);
                    kinds.addAll(k);
                }
                byStar.add(here);
            }
            int worst = 0;
            for (int i = 0; i + 5 <= met.size(); i++) {
                Map<Site.Kind, Integer> n = new java.util.EnumMap<>(Site.Kind.class);
                for (int k = i; k < i + 5; k++) for (Site.Kind kind : met.get(k)) n.merge(kind, 1, Integer::sum);
                worst = Math.max(worst, n.values().stream().mapToInt(Integer::intValue).max().orElse(0));
            }
            // The deal counts out from home by Star.turn; these are the hands and finds it gave when it moved there.
            String dealt = Integer.toHexString(near.stream().map(s -> PlanetSites.cards(s.turn())).toList().toString().hashCode());
            String found = Integer.toHexString(met.toString().hashCode());
            check("seed " + seed + ": the dealt hands did not move: " + dealt, dealt.equals(seed == 42 ? "2afa1b5c" : "69307030"));
            check("seed " + seed + ": the dealt finds did not move: " + found, found.equals(seed == 42 ? "98d975b9" : "58250e18"));
            check("seed " + seed + ": no kind is found more than twice in any five planets in a row: at most " + worst, worst <= 2);
            // Five neighbouring stars hold anything from a planet to a dozen; those with room for nine kinds show nine.
            int fewest = Integer.MAX_VALUE, runs = 0, nine = 0;
            for (int i = 0; i + 5 <= byStar.size(); i++) {
                Set<Site.Kind> seen = new HashSet<>();
                int finds = 0;
                for (int k = i; k < i + 5; k++) {
                    seen.addAll(byStar.get(k));
                    finds += byStar.get(k).size();
                }
                if (finds < 9) continue;
                runs++;
                if (seen.size() >= 9) nine++;
                fewest = Math.min(fewest, seen.size());
            }
            check("seed " + seed + ": five neighbouring stars with nine finds or more show nine kinds or more: " + nine + " of " + runs + ", fewest " + fewest, nine == runs);
        }
        check("every kind turns up: " + kinds, kinds.size() == onLand);
        check("so does every kind under a sea: " + sunk, sunk.containsAll(PlanetSites.SUNK));

        for (Site.Kind kind : Site.Kind.values()) for (int turn = 0; turn < 4; turn++) for (long seed = 0; seed < 8; seed++) {
            java.util.Map<List<Integer>, SiteShapes.Role> built = new java.util.HashMap<>();
            double[] far = {0};
            SiteShapes.build(new Site(kind, 0, 0, turn, seed), (x, y, z, role) -> {
                built.put(List.of(x, y, z), role);
                far[0] = Math.max(far[0], Math.max(Math.abs(x), Math.abs(z)));
            });
            var chests = built.entrySet().stream().filter(e -> e.getValue() == SiteShapes.Role.CHEST).map(java.util.Map.Entry::getKey).toList();
            String what = kind + " turned " + turn + ", seed " + seed;
            check(what + " keeps to its reach: " + far[0], far[0] <= kind.radius + 2);
            check(what + " has one chest", chests.size() == 1);
            if (chests.size() != 1) continue;
            var c = chests.get(0);
            var lid = built.get(List.of(c.get(0), c.get(1) + 1, c.get(2)));
            check(what + "'s chest opens: " + lid, lid == null || lid == SiteShapes.Role.AIR || lid == SiteShapes.Role.SEA);
            if (kind.wide > 0) {
                int t = turn;
                double across = built.keySet().stream().mapToInt(k -> t % 2 == 0 ? Math.abs(k.get(2)) : Math.abs(k.get(0))).max().orElse(0);
                check(what + " keeps to its width: " + across, across <= kind.wide);
            }
            var uses = built.entrySet().stream().filter(e -> e.getValue() == SiteShapes.Role.USE).map(java.util.Map.Entry::getKey).toList();
            int[] use = SiteShapes.use(kind);
            check(what + " has a working block where it should, if it works: " + uses, use == null ? uses.isEmpty()
                    : uses.size() == 1 && uses.get(0).equals(turned(use, turn)));
            check(what + "'s working block is one a find that works has", (use != null) == dev.primordia.core.voyage.FindRules.byBlock(kind));
        }

        List<Site> two = List.of(new Site(Site.Kind.HALL, 100, 0, 0, 1), new Site(Site.Kind.TOWER, -300, 0, 0, 1));
        check("you find a site by standing at it", SurveyRules.siteAt(two, 112, 3) == 0 && SurveyRules.siteAt(two, 0, 0) == -1);
        check("the lens points to the nearest you haven't found", SurveyRules.nextSite(two, Set.of(), 0, 0) == 0
                && SurveyRules.nextSite(two, Set.of(SurveyRules.SITE + 0), 0, 0) == 1 && SurveyRules.nextSite(two, Set.of(SurveyRules.SITE + 0, SurveyRules.SITE + 1), 0, 0) == -1);
        check("each pays once found", SurveyRules.dna(SurveyRules.SITE + 1) == SurveyRules.SITE_DNA && SurveyRules.dna(SurveyRules.ALL_SITES) == SurveyRules.ALL_SITES_DNA);
    }

    private static List<Integer> turned(int[] at, int turn) {
        return switch (turn) {
            case 0 -> List.of(at[0], at[1], at[2]);
            case 1 -> List.of(-at[2], at[1], at[0]);
            case 2 -> List.of(-at[0], at[1], -at[2]);
            default -> List.of(at[2], at[1], -at[0]);
        };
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

    /** Spore's own number of stars. */
    private static final int SPORE = 42_010;

    /** The stars past the core: as many as asked for, laid out by the core's rules, and never moved by there being more. */
    static void reach() {
        Galaxy g = Galaxy.reaching(42, 300, 0, SPORE);
        check("at least as many stars as asked for, and not many more: " + g.size(), g.size() >= SPORE && g.size() < SPORE + 1500 && g.stars().size() == g.size());
        long print = fingerprint(Galaxy.generate(42, 300, 3));
        check("seed 42's first shells haven't moved since they shipped: " + print, print == REACH_FINGERPRINT);
        Galaxy less = Galaxy.generate(42, 300, 12), more = Galaxy.generate(42, 300, 20);
        check("more shells move no star", more.size() > less.size() && more.stars().subList(0, less.size()).equals(less.stars()));
        check("shells asked for by number or by stars are the same", Galaxy.generate(42, 300, g.shells()).stars().equals(g.stars()));
        check("a world never loses shells to a smaller number of stars", Galaxy.reaching(42, 300, 12, 0).stars().equals(less.stars()));

        Set<String> names = new HashSet<>();
        boolean addresses = true, outside = true, pairs = true, turns = true, spaced = true;
        int holes = 0, turn = 0;
        for (int i = 0; i < g.size(); i++) {
            Star s = g.stars().get(i);
            addresses &= s.address() == i;
            names.add(s.name());
            spaced &= g.near(s, Galaxy.SPACING - 1e-9).size() == 1;
            if (i < 300) {
                turn += s.planets().size();
                continue;
            }
            outside &= s.distance(g.centre()) >= g.radius() && !g.gloam(s) && s.role() == Star.Role.NONE;
            if (s.kind() == Star.Kind.BLACK_HOLE) {
                holes++;
                pairs &= g.star(s.link()).filter(o -> o != s && o.kind() == Star.Kind.BLACK_HOLE && o.link() == s.address()).isPresent();
            } else pairs &= s.link() == -1;
            turns &= s.turn() == (s.planets().isEmpty() ? -1 : turn);
            turn += s.planets().size();
        }
        check("an address is a star's place in the list, in the Reach too", addresses);
        check("no two share a name, in the Reach too", names.size() == g.size());
        check("none too close, in the Reach too", spaced);
        check("the Reach is all outside the core, and none of it the Gloam's", outside);
        check("its black holes come in pairs: " + holes, pairs && holes > g.size() / 60 && holes < g.size() / 20);
        check("its planets go on with the deal", turns);
        double share = g.size() / Math.PI / g.extent() / g.extent() / (300 / Math.PI / 200 / 200);
        check("it is about as dense as the core: " + share, share > 0.75 && share < 1.25);
        int three = spreadNear(g, 3);
        check("drive three reaches nearly every star of it: " + three + " of " + g.size(), three >= g.size() * 0.95);
        check("and drive five all of them", spreadNear(g, 5) == g.size());
    }

    private static final long REACH_FINGERPRINT = 2479300226448757220L;

    private static int spreadNear(Galaxy g, int drive) {
        boolean[] seen = new boolean[g.size()];
        java.util.ArrayDeque<Star> todo = new java.util.ArrayDeque<>(List.of(g.home()));
        seen[g.home().address()] = true;
        int n = 1;
        while (!todo.isEmpty()) for (Star o : g.near(todo.remove(), DriveRange.of(drive))) if (!seen[o.address()]) {
            seen[o.address()] = true;
            n++;
            todo.add(o);
        }
        return n;
    }

    /** The map's stars arrive as they were sent, few bytes each however many there are. */
    static void chart() {
        Galaxy g = Galaxy.reaching(42, 300, 0, SPORE);
        List<dev.primordia.core.galaxy.StarChart.Row> rows = new ArrayList<>();
        for (Star s : g.stars()) {
            boolean been = s.address() % 10 < 3;
            rows.add(new dev.primordia.core.galaxy.StarChart.Row(s.address(), s.x(), s.y(), s.kind(), s.role().id, been ? s.name() : "", s.address() % 3 == 0 ? "primordia:realm_r" + s.address() : "",
                    been ? s.link() : -1, been ? dev.primordia.core.galaxy.StarSystem.of(s).packWorlds() : new int[0], been ? dev.primordia.core.galaxy.StarSystem.of(s).packGiants() : new int[0], been && s.address() % 2 == 0 ? "Alex" : "", been ? 41 : 0, been && s.address() % 7 == 0, been && s.address() % 11 == 0 ? "Rot" : "", been && s.address() % 5 == 0 ? new int[]{0, 2} : new int[0]));
        }
        byte[] sent = dev.primordia.core.galaxy.StarChart.write(rows);
        var back = dev.primordia.core.galaxy.StarChart.read(sent);
        boolean same = back.size() == rows.size();
        for (int i = 0; same && i < rows.size(); i++) {
            var a = rows.get(i);
            var b = back.get(i);
            same = a.address() == b.address() && a.x() == b.x() && a.y() == b.y() && a.kind() == b.kind() && a.role().equals(b.role()) && a.name().equals(b.name()) && a.holder().equals(b.holder())
                    && a.link() == b.link() && java.util.Arrays.equals(a.worlds(), b.worlds()) && java.util.Arrays.equals(a.giants(), b.giants()) && a.by().equals(b.by()) && (!a.charted() || a.day() == b.day()) && a.people() == b.people() && a.sick().equals(b.sick())
                    && java.util.Arrays.equals(a.gone(), b.gone());
        }
        check("the whole galaxy arrives on the map as it was sent", same);
        check("in few bytes a star (" + sent.length / rows.size() + ")", sent.length < 64 * rows.size());
        check("an empty map too", dev.primordia.core.galaxy.StarChart.read(dev.primordia.core.galaxy.StarChart.write(List.of())).isEmpty());

        // An archive names people near by, or a star near by, never one across the galaxy.
        java.util.Set<Integer> none = java.util.Set.of();
        Star rim = g.stars().get(g.stars().size() - 1), near = g.near(g.home(), 60).stream().filter(s -> s.address() != g.home().address()).findFirst().orElseThrow();
        check("an archive names the people near by", dev.primordia.core.voyage.FindRules.clue(g, g.home(), java.util.Map.of(near.address(), "x", rim.address(), "y"), none).orElse(-1) == near.address());
        int other = dev.primordia.core.voyage.FindRules.clue(g, g.home(), java.util.Map.of(rim.address(), "y"), none).orElse(-1);
        check("and not those of the rim", other >= 0 && other != rim.address() && g.star(other).orElseThrow().distance(g.home()) < 150);

        // A route among every star of it, quickly.
        java.util.Map<Integer, dev.primordia.core.galaxy.Charting.State> all = new java.util.HashMap<>();
        for (Star s : g.stars()) all.put(s.address(), dev.primordia.core.galaxy.Charting.State.SEEN);
        Star far = g.stars().stream().filter(s -> s.distance(g.home()) > 900).findFirst().orElseThrow();
        long t = System.nanoTime();
        var route = dev.primordia.core.galaxy.Routes.plot(g, g.home(), far, all, DriveRange.of(5), 5);
        long ms = (System.nanoTime() - t) / 1_000_000;
        check("a route far into the Reach, among every star known, in " + ms + " ms", route.isPresent() && route.get().stars().get(route.get().hops() - 1) == far.address() && ms < 2000);
    }

    /** What a world stands on without saving it is the same with a Reach as without. */
    static void reachKeepsTheCore() {
        Map<String, Integer> bearings = Map.of("korrund", 125, "lumen", 215, "tessellate", 305, "vashti", 35);
        for (int size : SIZES) for (long seed = 1; seed <= 3; seed++) {
            Galaxy core = Galaxy.generate(seed, size), g = Galaxy.reaching(seed, size, 0, 6000);
            String at = " (" + size + " stars, seed " + seed + ")";
            check("the core's stars don't move" + at, g.size() >= 6000 && g.stars().subList(0, size).equals(core.stars()) && g.core().stars().equals(core.stars()));
            check("nor the Gloam's border" + at, g.radius() == core.radius() && core.stars().stream().allMatch(s -> core.gloam(s) == g.gloam(s)));
            check("nor the written empires" + at, g.empireStars(bearings).equals(core.empireStars(bearings)));
            check("nor the rest of the empires" + at, dev.primordia.core.galaxy.EmpireGen.generate(g, seed, Map.of()).equals(dev.primordia.core.galaxy.EmpireGen.generate(core, seed, Map.of())));
            check("nor the hidden home" + at, dev.primordia.core.galaxy.HiddenHome.star(g) == dev.primordia.core.galaxy.HiddenHome.star(core));
        }
    }

    /** Looking stars up by place gives what looking at every star does. */
    static void lookups() {
        for (Galaxy g : List.of(Galaxy.generate(5, 100), Galaxy.generate(5, 300, 6))) {
            boolean near = true, reach = true;
            for (int i = 0; i < g.size(); i += 7) for (double far : new double[]{0, 7, 26, 44, 90, 700}) {
                Star s = g.stars().get(i);
                near &= g.near(s, far).equals(g.stars().stream().filter(o -> o.distance(s) <= far).toList());
            }
            for (int i = 0; i < g.size(); i += 11) {
                Star s = g.stars().get(i);
                reach &= java.util.Arrays.equals(dev.primordia.core.voyage.mind.StarReach.near(g, i), g.stars().stream()
                        .filter(o -> o != s && o.distance(s) <= dev.primordia.core.galaxy.EmpireLand.REACH).mapToInt(Star::address).toArray());
            }
            check("the stars near a place, in order of address (" + g.size() + ")", near && g.near(9e5, 9e5, 10).isEmpty());
            check("an empire's neighbours (" + g.size() + ")", reach);
            Set<Integer> charted = Set.of(1, 5, 60, g.size() - 1, 1_000_000);
            Map<Integer, Charting.State> slow = new java.util.HashMap<>();
            for (Star s : g.stars()) {
                if (charted.contains(s.address())) slow.put(s.address(), Charting.State.CHARTED);
                else if (s.role() != Star.Role.NONE || charted.stream().flatMap(a -> g.star(a).stream()).anyMatch(o -> o.distance(s) <= 44)) slow.put(s.address(), Charting.State.SEEN);
            }
            check("what a team knows (" + g.size() + ")", Charting.known(g, charted, 44).equals(slow));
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
                if (ring == 0) continue; // the Kiln needs a level 4 drive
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
        check("five levels of drive", DriveRange.MAX_LEVEL == 5);
        for (ShipPart p : ShipPart.values()) {
            if (p.slot != ShipPart.Slot.DRIVE) continue;
            boolean paid = true;
            for (double d = 0; d <= DriveRange.of(p.ring); d += 0.5) paid &= DriveRange.cost(d) <= p.ring;
            check("no hop a " + p.title + " can make costs more than its level", paid);
        }
        // The flight check won't pass a ship whose cells hold less than its drive's level, so the two make the promise.
        var small = dev.primordia.core.voyage.ship.ShipStats.of(dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART));
        check("a full tank makes any hop its drive can", small.tank() >= DriveRange.cost(DriveRange.of(small.ring())) && small.reach() == (int) DriveRange.of(small.ring()));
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
    }

    static void hops() {
        Galaxy g = Galaxy.generate(42, 300);
        Star home = g.home(), near = g.role(Star.Role.NEAR), far = g.role(Star.Role.FAR);
        var seen = Charting.State.SEEN;
        check("a hop in range", Charting.refusal(true, true, home, near, seen, DriveRange.of(2), 2).isEmpty());
        check("only the pilot", Charting.refusal(false, true, home, near, seen, DriveRange.of(2), 2).equals(Optional.of(Charting.Refusal.NOT_PILOT)));
        check("not from the ground", Charting.refusal(true, false, home, near, seen, DriveRange.of(2), 2).equals(Optional.of(Charting.Refusal.TOO_LOW)));
        check("not past the drive's range", Charting.refusal(true, true, home, far, seen, DriveRange.of(2), 9).equals(Optional.of(Charting.Refusal.OUT_OF_RANGE)));
        check("not without fuel", Charting.refusal(true, true, home, near, seen, DriveRange.of(2), 1).equals(Optional.of(Charting.Refusal.NO_FUEL)));
        check("not to a star nobody has seen", Charting.refusal(true, true, home, near, Charting.State.UNKNOWN, DriveRange.of(2), 2).equals(Optional.of(Charting.Refusal.UNKNOWN)));
        check("not to nowhere", Charting.refusal(true, true, home, null, seen, DriveRange.of(2), 2).equals(Optional.of(Charting.Refusal.UNKNOWN)));
        check("not to where you are", Charting.refusal(true, true, near, near, seen, DriveRange.of(2), 2).equals(Optional.of(Charting.Refusal.ALREADY_THERE)));

        // Going down to a planet with the price worked out for where the ship is.
        Planet scald = new Planet("Scald", 2, 0, "primordia:scald", true, 1, List.of(), List.of(), 0, "");
        String earth = "minecraft:overworld";
        check("in orbit with an empty tank you can still land", PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 2, 0, 0).isEmpty());
        check("a heavy ship falls short of a planet its drive would reach, and is let down once it is beside it",
                PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 2, 19, 9, 2).equals(Optional.of(PlanetRules.JumpRefusal.TOO_HEAVY))
                        && PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 2, 20, 9, 2).isEmpty()
                        && PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 2, 5, 9, 0).isEmpty());
        check("the drive still gates its planets", PlanetRules.jumpRefusal(true, 210, "scald", scald, earth, earth, 1, 9, 0)
                .equals(Optional.of(PlanetRules.JumpRefusal.RING_LOCKED)));
    }

    static void camera() {
        MapCamera c = new MapCamera(5, 500, 200);
        c.lens(280);
        c.fly(40, -30, 1, 8);
        c.settle();
        MapCamera.Spot mid = c.spot(40, -30, 1);
        check("what it looks at is in the middle, as far off as it stands", Math.hypot(mid.x(), mid.y()) < 1e-9 && Math.abs(mid.depth() - 8) < 1e-9);
        check("x runs right and y towards the viewer", c.spot(41, -30, 1).x() > 0 && c.spot(40, -29, 1).y() > 0 && c.spot(40, -29, 1).depth() < 8);
        check("higher is further up the screen", c.spot(40, -30, 2).y() < 0);
        check("headings: right is a quarter turn, away from the viewer none", Math.abs(c.bearing(1, 0) - 90) < 1e-9 && Math.abs(c.bearing(0, -1)) < 1e-9);
        c.face(0.6, 0.8);
        c.settle();
        check("turned to face a heading, it is straight away", Math.abs(c.bearing(0.6, 0.8)) < 1e-6);
        c.face(0, -1);
        c.settle();
        check("and back", Math.abs(c.bearing(0, -1)) < 1e-6 && Math.abs(c.turned()) < 1e-9);
        double[] eye = c.eye();
        double[][] axes = c.axes();
        boolean lens = true;
        for (double[] p : new double[][]{{0.3, 0.4, 0}, {-0.5, 0.2, 0.1}, {0, -0.6, -0.1}}) {
            p[0] += c.lookX();
            p[1] += c.lookY();
            double[] to = {p[0] - eye[0], p[2] - eye[1], p[1] - eye[2]}, seen = new double[3];
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) seen[i] += axes[i][k] * to[k];
            MapCamera.Spot at = c.spot(p[0], p[1], p[2]);
            lens &= Math.abs(at.depth() - seen[2]) < 1e-6 && Math.abs(at.x() - c.focal() * seen[0] / seen[2]) < 1e-6 && Math.abs(at.y() + c.focal() * seen[1] / seen[2]) < 1e-6;
        }
        check("what is drawn through the map's lens is where the map says it is", lens);
        check("behind the eye isn't shown", !c.spot(40, 0, 1).shown());

        boolean back = true, level = true;
        for (double d : new double[]{6, 30, 120, 450}) for (double turn : new double[]{0, 0.7, -2}) {
            c.turn(turn, 0.1);
            c.fly(20, 10, 0, d);
            c.settle();
            double lastTip = c.tipDegrees();
            level &= lastTip > 10 && lastTip < 88;
            for (double[] p : new double[][]{{20, 10}, {20 + d / 5, 10 - d / 6}, {20 - d / 4, 10 + d / 7}}) {
                MapCamera.Spot s = c.spot(p[0], p[1], 0);
                double[] on = c.onDisc(s.x(), s.y());
                back &= on != null && Math.hypot(on[0] - p[0], on[1] - p[1]) < 1e-6 * d;
            }
        }
        check("a screen place leads back to the same spot on the disc", back);
        check("it never tips past level or straight down", level);

        c = new MapCamera(5, 500, 200);
        c.lens(280);
        c.fly(0, 0, 0, 100);
        c.settle();
        MapCamera.Spot was = c.spot(15, 5, 0);
        c.drag(was.x(), was.y(), 30, -12);
        c.step(0);
        MapCamera.Spot now = c.spot(15, 5, 0);
        check("a drag carries the disc with the hand", Math.hypot(now.x() - was.x() - 30, now.y() - was.y() + 12) < 1e-6);
        c.look(900, 0, 0);
        c.settle();
        check("it can't be dragged off the galaxy", c.goalX() == 200);

        c.fly(0, 0, 0, 100);
        c.settle();
        c.zoom(0.5, 20, 0);
        check("zooming in goes towards the spot under the pointer", c.goal() == 50 && c.goalX() == 10);
        double last = c.distance();
        boolean smooth = true;
        for (int i = 0; i < 120; i++) {
            c.step(1 / 60.0);
            smooth &= c.distance() < last && c.distance() > 50 && last / c.distance() < 1.1;
            last = c.distance();
        }
        check("it eases there, never past it and never in a jump", smooth && last < 50.01);
        for (int i = 0; i < 40; i++) c.zoom(0.5, 0, 0);
        check("no closer than its closest", c.goal() == 5);
        for (int i = 0; i < 40; i++) c.zoom(2, 0, 0);
        check("and no further than its furthest", c.goal() == 500);
        double[] f = c.facing(0, 0, 1);
        check("directions keep their length", Math.abs(f[0] * f[0] + f[1] * f[1] + f[2] * f[2] - 1) < 1e-9 && f[1] > 0 && f[2] > 0);
    }

    // ---- the planets of ordinary stars ------------------------------------------------------------------------

    private static void starPlanets() {
        Galaxy g = Galaxy.generate(42, 300);
        List<Star> some = g.stars().stream().filter(s -> s.role() == Star.Role.NONE && !s.planets().isEmpty()).limit(8).toList();
        boolean same = true, named = true, fits = true;
        for (Star s : some) {
            List<PlanetRecipe> a = StarPlanets.roll(s);
            same &= a.equals(StarPlanets.roll(s)) && a.size() == dev.primordia.core.galaxy.StarSystem.of(s).worlds().size();
            for (int i = 0; i < a.size(); i++) {
                PlanetRecipe r = a.get(i);
                named &= r.id().equals(StarPlanets.id(s.address(), i)) && StarPlanets.star(r.id()).orElse(-1) == s.address()
                        && r.name().startsWith(s.name() + " ") && !r.kind().isEmpty();
                fits &= r.archetype().equals(r.life().isNone() ? PlanetFamily.BARREN : PlanetFamily.byId(r.life().family()).orElseThrow().archetype())
                        && r.planet().life().isNone() == r.life().isNone() && !r.planet().life().hasWaymark()
                        && r.planet().life().hasApex() == r.life().apex();
                var ores = PlanetOres.of(r);
                fits &= ores.equals(PlanetOres.of(r)) && ores.size() >= 4 && ores.size() <= 5 && ores.stream().map(PlanetOres.Ore::block).distinct().count() == ores.size();
            }
        }
        check("a star's planets are the same every time, one to a world", same);
        check("each has its star's name, its own id and a kind", named);
        check("each is made of the biome its life goes with, and has no Waymark", fits);
        check("the test planet circles no star", StarPlanets.star(TestPlanets.MOON.id()).isEmpty() && StarPlanets.star(new PlanetId("057", 1)).isEmpty());
        for (Star.Kind k : Star.Kind.values()) {
            int last = 0;
            boolean cools = true;
            for (int orbit = 0; orbit < 8; orbit++) {
                int c = StarPlanets.climate(k, new Star.Stub(0, orbit, 1)).ordinal();
                cools &= c >= last;
                last = c;
            }
            check("planets of a " + k + " star get colder further out", cools);
        }
        PlanetRecipe moon = TestPlanets.MOON;
        check("water on a planet with no air is plain", PlanetSky.of(moon).water() == 0x3F76E4 && PlanetSky.of(moon).sky() == moon.skyColor());
    }

    private static void lives() {
        int dead = 0, apex = 0, alive = 0, n = 4000;
        boolean few = true, inside = true;
        for (long seed = 0; seed < n; seed++) {
            var life = PlanetLives.roll(seed * 7919, Climate.MILD, List.of(), false);
            if (life.isNone()) { dead++; continue; }
            alive++;
            if (life.apex()) apex++;
            few &= life.species() >= 2 && life.species() <= 4;
            inside &= Math.hypot(life.lairX(), life.lairZ()) < PlanetRecipe.EDGE / 2.0;
        }
        check("about four planets in ten are dead: " + dead + " of " + n, Math.abs(dead / (double) n - 0.4) < 0.03);
        check("one in four with life has an apex: " + apex + " of " + alive, Math.abs(apex / (double) alive - 0.25) < 0.03);
        check("two to four species, and a lair well inside the edge", few && inside);
        for (PlanetFamily f : PlanetFamily.values()) if (f.covers != null)
            for (Climate c : Climate.values())
                check(f + " lives where its parts cover the hazard, " + c, PlanetLives.families(c, List.of(f.covers.id), true).equals(List.of(f)));
        for (Climate c : Climate.values()) check("something can live where it is " + c, !PlanetLives.families(c, List.of(), false).isEmpty());
        check("sea life needs a sea", !PlanetLives.families(Climate.MILD, List.of(), false).contains(PlanetFamily.ABYSSAL)
                && PlanetLives.families(Climate.MILD, List.of(), true).contains(PlanetFamily.ABYSSAL));
    }

    /** Every region of a living planet that is neither poor nor odd has a plant eater and a hunter ({@code PlanetLifeTests} has the rest), a sea has a swimmer, and gravity picks their bodies. */
    private static void natives() {
        boolean fed = true, told = true, apart = true, tinted = true, bodies = true;
        int several = 0, alive = 0;
        Galaxy g = Galaxy.generate(42, 300);
        List<Star> some = g.stars().stream().filter(s -> s.role() == Star.Role.NONE).limit(25).toList();
        for (Star s : some) for (PlanetRecipe r : StarPlanets.roll(s)) {
            for (String b : r.script().groundBlocks()) tinted &= GroundTints.known(b);
            tinted &= GroundTints.known(r.palette().rock()) && GroundTints.known(r.palette().surface());
            if (r.life().isNone()) { told &= r.life().homes().isEmpty(); continue; }
            alive++;
            var all = PlanetNatives.of(r);
            told &= all.size() == r.life().species() && all.equals(PlanetNatives.of(r)) && (r.sea() || !r.life().homes().contains(PlanetNatives.SEA)) && r.life().homes().get(0) >= 0;
            if (r.life().homes().stream().filter(h -> h >= 0).count() > 1) several++;
            boolean usual = r.character().grade() != dev.primordia.core.galaxy.PlanetCharacter.Grade.POOR && Set.of(dev.primordia.core.galaxy.PlanetCharacter.Ecology.PLAIN,
                    dev.primordia.core.galaxy.PlanetCharacter.Ecology.NIGHT).contains(PlanetNatives.ecology(r));
            for (int region = 0; usual && region <= r.script().regions().size(); region++) {
                var here = PlanetNatives.on(r, region);
                fed &= here.stream().anyMatch(n -> n.role() == PlanetNatives.Role.PREY) && here.stream().anyMatch(n -> n.role() == PlanetNatives.Role.HUNTER);
            }
            var prey = all.stream().filter(n -> n.role() == PlanetNatives.Role.PREY).map(PlanetNatives.Native::plan).toList();
            apart &= new HashSet<>(prey).size() == prey.size();
            for (var n : all) bodies &= !(r.gravity() < 0.5 && Set.of("ape", "hauler").contains(n.plan())) && !(r.gravity() > 1.1 && Set.of("walker", "harvester").contains(n.plan()));
        }
        check("every region has something to eat plants and something to eat it", fed);
        check("a recipe says how many species it has, has a home on land, and a swimmer only where there is a sea", told);
        check("no two plant eaters of a planet have one body plan", apart);
        check("light worlds have no heavyweights and heavy ones no stilts", bodies);
        check("most planets have several homes: " + several + " of " + alive, several > alive * 0.8);
        check("the colour of every block a planet's ground is made of is known", tinted);
    }

    /** What each word on the galaxy map lights, and the squares of a town's stars. */
    private static void mapLight() {
        var yours = new MapLight.Star(true, true, false, false, false, false);
        var ally = new MapLight.Star(false, true, true, false, false, false);
        var foe = new MapLight.Star(false, false, true, true, false, false);
        var gloam = new MapLight.Star(false, false, true, true, true, false);
        var empty = new MapLight.Star(false, false, false, false, false, false);
        var raided = new MapLight.Star(false, false, false, false, false, true);
        check("all is all", java.util.stream.Stream.of(yours, ally, foe, gloam, empty, raided).allMatch(MapLight.ALL::lit));
        check("yours is what counts as yours", MapLight.YOURS.lit(yours) && MapLight.YOURS.lit(ally) && !MapLight.YOURS.lit(foe) && !MapLight.YOURS.lit(empty));
        check("trade is whoever may be sold to", MapLight.TRADE.lit(yours) && MapLight.TRADE.lit(ally) && !MapLight.TRADE.lit(foe) && !MapLight.TRADE.lit(gloam) && !MapLight.TRADE.lit(empty));
        check("war is whoever fights you", MapLight.WAR.lit(yours) && !MapLight.WAR.lit(ally) && MapLight.WAR.lit(foe) && MapLight.WAR.lit(gloam) && MapLight.WAR.lit(raided));
        check("two of your own, an ally's and an empty square", MapLight.squares(2, 1, List.of(7), 4, 0).equals(List.of(1, 1, 7, 0)));
        check("more than four are all shown", MapLight.squares(5, 1, List.of(7), 4, 0).size() == 6);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    /** Whose space is where on the map: round each star, joined where stars are near, and halved where empires meet. */
    static void empireSpace() {
        EmpireSpace e = new EmpireSpace(List.of(new EmpireSpace.Held(0, 0, 0), new EmpireSpace.Held(9, 0, 0), new EmpireSpace.Held(0, 10, 1), new EmpireSpace.Held(60, 0, 1)));
        check("a star's space is its holder's", e.at(0, 0) == 0 && e.at(0, 10) == 1 && e.at(60, 1) == 1);
        check("two of an empire's stars share the space between them", e.at(4.5, 0) == 0 && e.at(30, 0) == -1);
        check("a lone star's space goes as far as it should", e.at(60, EmpireSpace.REACH - 0.1) == 1 && e.at(60, EmpireSpace.REACH + 0.1) == -1);
        check("two empires meet about midway, and never overlap", e.at(0, 4.4) == 0 && e.at(0, 5.6) == 1 && e.inside(0, 0, 5.6) < 0 && e.inside(1, 0, 4.4) < 0);
        EmpireSpace.Lines l = e.borders(30, 0, 50, 200);
        boolean on = l.size() > 100, both = false;
        for (int i = 0; i < l.size(); i++) {
            on &= Math.abs(e.inside(l.who()[i], l.at()[i * 4], l.at()[i * 4 + 1])) < 0.35;
            both |= l.who()[i] == 1;
        }
        check("borders are drawn along the edge of each empire's space", on && both);
        int[] paint = e.paint(30, 0, 50, 100, new int[]{0xFF0000, 0x00FF00});
        check("the space is painted in its holder's colour, and nothing outside it", (paint[50 * 100 + 20] & 0xFFFFFF) == 0xFF0000 && paint[50 * 100 + 20] >>> 24 > 20 && paint[50 * 100 + 60] == 0);
        check("no empires, no borders", new EmpireSpace(List.of()).borders(0, 0, 50, 50).size() == 0);
    }
}
