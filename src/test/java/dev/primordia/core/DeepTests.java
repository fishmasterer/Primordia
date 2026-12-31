package dev.primordia.core;

import dev.primordia.core.galaxy.Asteroids;
import dev.primordia.core.galaxy.AutoRoute;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.Backdrop;
import dev.primordia.core.galaxy.deep.BallGround;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallLooks;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.core.galaxy.deep.BallMesh;
import dev.primordia.core.galaxy.deep.Descent;
import dev.primordia.core.galaxy.deep.BallSurvey;
import dev.primordia.core.galaxy.deep.CubeBall;
import dev.primordia.core.galaxy.deep.DeepScene;
import dev.primordia.core.galaxy.deep.GalaxyPaint;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.fight.WorldBreaking;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Dependency-free checks for the Deep: where each star's sun, planets and belt are, and how ships move among them. Run with {@code ./gradlew deepTests}. */
public final class DeepTests {
    private static int passed, failed;
    /** The story planets as their files place them round the home star. */
    private static final List<SystemLayout.Place> HOME = List.of(
            new SystemLayout.Place("primordia:hush", "Hush", 2, 40, 0.4), new SystemLayout.Place("primordia:selke", "Selke", 3, 160, 1),
            new SystemLayout.Place("primordia:the_end", "The End", 4, 280, 1));

    public static void main(String[] args) {
        grid();
        shapesOnTheScreen();
        everySystemFits();
        starSystems();
        homeSystem();
        orbitsAreShared();
        groundAndBack();
        upAndArrivals();
        steering();
        autopilot();
        speeds();
        worldBreaking();
        moons();
        asteroids();
        starsDrift();
        fromSpace();
        onTheMap();
        pins();
        realGround();
        survey();
        descent();
        cityLights();
        System.out.println("Deep tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** Your places are marked where they are: the spot you would fly down to, on the side it is on. */
    static void pins() {
        double half = SystemLayout.half(PlanetRecipe.EDGE), worst = 0;
        SystemLayout.Body ball = new SystemLayout.Body(SystemLayout.Kind.GENERATED, "x", 0, "", 100, 5, -40, 60, 1);
        List<GlobePin> pins = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) pins.add(GlobePin.at(GlobePin.Kind.values()[i % 4], Math.sin(i) * half * 0.98, Math.cos(i * 3) * half * 0.9, half).orElseThrow());
        List<GlobePin> back = GlobePin.unpack(GlobePin.pack(pins));
        boolean kinds = back.size() == pins.size();
        for (int i = 0; i < back.size(); i++) {
            kinds &= back.get(i).kind() == pins.get(i).kind();
            double[] u = back.get(i).up(), g = SystemLayout.ground(ball, ball.x() + u[0] * 60, ball.y() + u[1] * 60, ball.z() + u[2] * 60, half);
            worst = Math.max(worst, Math.hypot(g[0] - Math.sin(i) * half * 0.98, g[1] - Math.cos(i * 3) * half * 0.9));
        }
        check("pins come through the network as they went in", kinds);
        check("and each is over the land it stands on, within a block (" + worst + ")", worst < 1);
        check("a place past the land has none", GlobePin.at(GlobePin.Kind.TOWN, half + 1, 0, half).isEmpty());
        double[] up = pins.get(3).up();
        check("a pin shows from its own side and not from the other", pins.get(3).faces(up[0] * 3, up[1] * 3, up[2] * 3) && !pins.get(3).faces(-up[0] * 3, -up[1] * 3, -up[2] * 3));
        check("nothing that isn't a pin is one", GlobePin.unpack(new int[]{-1}).isEmpty());
    }

    /** The same bodies on the galaxy map: each planet by the seed its ball has in the Deep, made once, and a belt that is a ring. */
    static void onTheMap() {
        Galaxy g = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);
        boolean seeds = true, rings = false, plain = false;
        for (Star s : g.stars()) {
            if (s.address() % 6 != 0) continue;
            StarSystem y = StarSystem.of(s);
            for (SystemLayout.Body b : SystemLayout.of(s, List.of()).bodies()) if (b.kind() == SystemLayout.Kind.GENERATED) seeds &= StarSystem.ball(s, b.index()) == b.seed();
            for (StarSystem.Giant b : y.giants()) {
                rings |= StarSystem.ring(b.seed()) != 0;
                plain |= StarSystem.ring(b.seed()) == 0;
            }
        }
        check("a planet's scan gives the map the seed its ball has in the Deep", seeds);
        check("some giants have rings and some have none", rings && plain);

        int[] balls = {0}, glows = {0};
        BallMesh[] last = {null};
        Pen pen = new Pen() {
            @Override public void ink(Ink ink, boolean depth) {}
            @Override public void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd) {}
            @Override public void glow(double x, double y, double z, double r, int rgb, double k) { glows[0]++; }
            @Override public void ball(BallMesh mesh, double x, double y, double z, double r) { balls[0]++; last[0] = mesh; }
            @Override public void fresh() { throw new IllegalStateException("the map keeps one depth for all its bodies"); }
        };
        MapBodies map = new MapBodies(Runnable::run);
        double[] on = {0, 0, -1}, light = {0.8, 0.7, 0.4};
        MapBodies.Looks home = MapBodies.Looks.planet(BallLook.HOME, 5), giant = MapBodies.Looks.giant(1, 3, 9);
        for (int i = 0; i < 3; i++) {
            map.begin(pen, on, i);
            map.star(Star.Kind.YELLOW, 0, 0, -60, 5, 3);
            map.planet("home", home, 10, 0, -50, 3, light, 0xFFFFFF, false);
        }
        BallMesh kept = last[0];
        map.begin(pen, on, 3);
        map.planet("home", home, 12, 0, -50, 3, light, 0xFFFFFF, false);
        check("a planet on the map is made once and kept as the view moves", last[0] == kept && kept.size() > 6 * 64 * 64);
        map.planet("giant", giant, 12, 0, -50, 3, light, 0xFFFFFF, false);
        map.planet("bare", MapBodies.Looks.planet(MapBodies.UNREAD, 4), 12, 0, -50, 3, light, 0xFFFFFF, true);
        check("a sun, a giant with a ring and an unread planet can all be drawn", balls[0] == 6 && glows[0] > 0);
        int before = glows[0];
        map.begin(pen, on, 4, 1);
        map.star(Star.Kind.YELLOW, 0, 0, -60, 5, 3);
        check("a picture in a frame leaves out the widest light", glows[0] == before);
        boolean round = true;
        for (BallMesh m : MapBodies.belt(2.5, 0.13, 7, 0xFFFFFF)) for (int i = 0; i < m.size() * 12; i += 3) round &= Math.abs(Math.hypot(m.at[i], m.at[i + 2]) - 2.5) < 0.3 && Math.abs(m.at[i + 1]) < 0.1;
        check("a belt on the map is a flat ring", round);

        int[] core = GalaxyPaint.sheet(0, 0, GalaxyPaint.CORE, 64, 1, 0), wide = GalaxyPaint.sheet(0, 0, 4.2, 64, 4, 0), alone = GalaxyPaint.sheet(0, 0, 4.2, 64, 1, 0);
        check("the spiral is brightest in its middle and dark at its corners", (core[32 * 64 + 32] >> 16 & 255) > 200 && core[0] == 0xFF000000 && core[63] == 0xFF000000);
        check("a galaxy with a Reach has light out there, and one without has none", light(wide) > light(alone) * 1.5);
    }

    private static long light(int[] rgb) {
        long sum = 0;
        for (int c : rgb) sum += (c >> 16 & 255) + (c >> 8 & 255) + (c & 255);
        return sum;
    }

    /** Home and the story's planets are looked over column by column: the land, the sea or the open sky, and the ground come out where they are. */
    static void survey() {
        BallSurvey.World hills = new BallSurvey.World() {
            @Override public double height(int x, int z) { return 60 + 50 * Math.sin((x - 5000) / 260.0) * Math.cos((z + 300) / 260.0); }

            @Override public int colour(int x, int z, double height) { return z < -300 ? 0xFFFFFF : 0x40A040; }
        };
        BallMap map = look(new BallSurvey(hills, 5000, -300, 1380, 50));
        int right = 0, all = 0;
        for (int x = -1000; x <= 1000; x += 50) for (int z = -1000; z <= 1000; z += 50) {
            double h = hills.height(5000 + x, -300 + z);
            if (Math.abs(h - 50) < 12) continue; // too near the shore to say
            all++;
            if (map.wet(SystemLayout.up(x, z, 1380)) == h < 50) right++;
        }
        check("a looked over world's seas are where they are (" + 100 * right / all + "% of " + all + ")", all > 800 && right > all * 0.95);
        BallGround ground = new BallGround(BallLook.HOME.surveyed(map), 5);
        int white = 0, green = 0;
        for (int x = -900; x <= 900; x += 60) {
            int n = ground.at(SystemLayout.up(x, -700, 1380)).rgb(), s = ground.at(SystemLayout.up(x, 700, 1380)).rgb();
            if ((n >> 16 & 255) > 180 && (n & 255) > 180) white++;
            if ((s >> 8 & 255) > (s & 255) + 40 && (s >> 8 & 255) > (s >> 16 & 255) + 30) green++;
        }
        check("and its lands, each in its own colour (" + white + " white in the north, " + green + " green in the south)", white > 5 && green > 5);
        BallMap isles = look(new BallSurvey(new BallSurvey.World() {
            @Override public double height(int x, int z) { return Math.hypot(x, z) < 500 ? 90 : Double.NaN; }

            @Override public int colour(int x, int z, double height) { return 0xDDE0A5; }
        }, 0, 0, 1380, Double.NaN));
        check("past a floating island is open sky", !isles.wet(SystemLayout.up(0, 0, 1380)) && !isles.wet(SystemLayout.up(300, 200, 1380)) && isles.wet(SystemLayout.up(800, 0, 1380)) && isles.wet(SystemLayout.up(0, -900, 1380)));
        BallMap flat = look(new BallSurvey(new BallSurvey.World() {
            @Override public double height(int x, int z) { return Double.NaN; }

            @Override public int colour(int x, int z, double height) { return 0; }
        }, 0, 0, 1380, 63));
        check("a world of nothing at all has a map too", flat.wet(new double[]{1, 0, 0}) && flat.pack().length > 0);
        BallMap told = BallMap.unpack(map.pack()).orElseThrow(), twice = BallMap.unpack(map.pack()).orElseThrow();
        check("the same ground told of twice is the same, so its ball isn't made again", told.equals(twice) && told.hashCode() == twice.hashCode() && !told.equals(isles)
                && BallLook.HOME.surveyed(told).equals(BallLook.HOME.surveyed(twice)));
    }

    private static BallMap look(BallSurvey s) {
        for (int j = 0; j < BallSurvey.ROWS; j++) s.row(j);
        return s.map();
    }

    /** The mark on a planet is where the ship comes down, and the air between hides all of the screen only once there is no turning back. */
    static void descent() {
        Star star = Galaxy.generate(42, Galaxy.DEFAULT_SIZE).stars().stream().filter(s -> s.role() == Star.Role.NONE && s.planets().size() >= 2).findFirst().orElseThrow();
        SystemLayout l = SystemLayout.of(star, List.of());
        SystemLayout.Body b = l.bodies().stream().filter(o -> o.kind() == SystemLayout.Kind.GENERATED).findFirst().orElseThrow();
        double sx = b.x() - l.sun().x(), sz = b.z() - l.sun().z(), len = Math.hypot(sx, sz), x = b.x() + sx / len * b.radius() * 4, y = b.y() + 30, z = b.z() + sz / len * b.radius() * 4;
        double[] v = {b.x() + 9 - x, b.y() + 20 - y, b.z() - 14 - z}, on = {0, 1, 0};
        Descent.Aim aim = Descent.aim(l, x, y, z, v, on).orElseThrow();
        // Fly it, a tenth of a block at a time, and see where it goes in.
        double far = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]), px = x, py = y, pz = z, flown = 0;
        while (!b.holds(px, py, pz)) {
            px += v[0] / far * 0.1;
            py += v[1] / far * 0.1;
            pz += v[2] / far * 0.1;
            flown += 0.1;
        }
        double[] at = SystemLayout.ground(b, px, py, pz, 920), said = SystemLayout.ground(b, b.x() + aim.way()[0], b.y() + aim.way()[1], b.z() + aim.way()[2], 920);
        check("the mark is on the spot the ship comes down over", aim.body() == b && Math.hypot(at[0] - said[0], at[1] - said[1]) < 3 && Math.abs(aim.far() - flown) < 0.3);
        check("there is none for a ship that will miss, or is far off", Descent.aim(l, x, y, z, new double[]{-v[0], 40, -v[2]}, on).isEmpty()
                && Descent.aim(l, b.x() + sx / len * b.radius() * 12, b.y(), b.z() + sz / len * b.radius() * 12, new double[]{-sx, 0, -sz}, on).isEmpty());
        check("a ship that hangs still is taken to go where it points", Descent.aim(l, x, y, z, new double[3], v).isPresent() && Descent.aim(l, x, y, z, new double[3], on).isEmpty());
        check("the air thickens on the way in and not for a ship that hangs there", Descent.down(aim, 60) < 0.01 && Descent.down(new Descent.Aim(b, aim.way(), 10), 60) > 0.4
                && Descent.down(new Descent.Aim(b, aim.way(), 0), 60) == Descent.MOST && Descent.down(new Descent.Aim(b, aim.way(), 0), 1) == 0);
        check("and on the way up", Descent.up(200, 20) == 0 && Descent.up(DeepRules.LEAVE, 20) == Descent.MOST && Descent.up(300, -20) == 0);
        check("it clears once the new sky is there", Descent.after(0) == 1 && Descent.after(0.5) < 1 && Descent.after(9) == 0);
        double[] covered = new double[4];
        double[] ks = {0.2, 0.45, Descent.MOST, 1};
        int[] tiles = {0};
        for (int i = 0; i < ks.length; i++) {
            int n = i;
            tiles[0] = 0;
            Descent.paint((x0, y0, x1, y1, c) -> {
                covered[n] += (x1 - x0) * (double) (y1 - y0) * (c >>> 24) / 255 / (960 * 540);
                tiles[0]++;
            }, 960, 540, ks[i], 3, new Descent.Air(0x9CC8FF, true));
        }
        check("it covers more as it thickens, all of the screen at the change and no more than most of it before (" + java.util.Arrays.stream(covered).mapToLong(c -> Math.round(c * 100)).boxed().toList() + "%, " + tiles[0] + " blocks)",
                covered[0] < covered[1] && covered[1] < covered[2] && covered[2] < 0.8 && covered[3] > 0.999 && tiles[0] < 2200);
    }

    /** A made planet's globe has the land that is there: the same seas, heights and canyons at the same places. */
    static void realGround() {
        Galaxy g = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);
        double half = SystemLayout.half(PlanetRecipe.EDGE);
        java.util.Set<LandForm.Kind> forms = java.util.EnumSet.noneOf(LandForm.Kind.class);
        int planets = 0, wet = 0, spots = 0, right = 0;
        double worst = 1, share = 0, seam = 0;
        boolean same = true;
        long time = 0;
        for (Star s : g.stars()) for (PlanetRecipe r : (forms.size() < LandForm.Kind.values().length || wet < 3) && s.address() % 13 == 0 ? StarPlanets.roll(s) : List.<PlanetRecipe>of()) {
            if (!forms.add(r.script().land().form().kind()) && !(r.sea() && wet < 3)) continue;
            planets++;
            long from = System.nanoTime();
            BallMap map = BallLooks.map(r, DeepPreview::block).orElseThrow();
            time += System.nanoTime() - from;
            byte[] sent = map.pack();
            same &= java.util.Arrays.equals(BallMap.unpack(sent).orElseThrow().pack(), sent) && sent.length < 13_000;
            BallLook look = BallLooks.of(r, DeepPreview::block).on(map);
            BallGround globe = new BallGround(look, 9);
            Ground land = new Ground(r.script());
            // Higher land is higher on the globe: how well the two agree, over its middle.
            double n = 0, a = 0, b = 0, aa = 0, bb = 0, ab = 0;
            for (int x = -780; x <= 780; x += 60) for (int z = -780; z <= 780; z += 60) {
                double real = land.height(x, z);
                BallGround.Spot seen = globe.at(SystemLayout.up(x, z, half));
                boolean sea = !r.fluid().isEmpty() && !r.fluid().equals("minecraft:air") && real < r.seaLevel();
                if (look.seaShare() > 0.1 && look.ice() < 0.2 && Math.abs(z) < 480) { // clear of the ice
                    spots++;
                    if (seen.height() == 0 == sea) right++;
                }
                if (sea) continue;
                n++;
                a += real;
                b += seen.rise();
                aa += real * real;
                bb += seen.rise() * seen.rise();
                ab += real * seen.rise();
            }
            double spread = Math.sqrt((aa / n - a / n * a / n) * (bb / n - b / n * b / n));
            LandForm.Kind kind = r.script().land().form().kind();
            // Towers, pits and slots are narrower than what a globe shows, so they are only as thick on it as they are.
            if (n > 200 && kind != LandForm.Kind.NEEDLES && kind != LandForm.Kind.SINKS && kind != LandForm.Kind.MAZE) worst = Math.min(worst, (ab / n - a / n * b / n) / spread);
            if (look.seaShare() > 0.1 && look.ice() < 0.2) wet++;
            for (double z = -700; z < 700; z += 50) seam = Math.max(seam, Math.abs(globe.at(SystemLayout.up(-half, z, half)).rise() - globe.at(SystemLayout.up(half, z, half)).rise()));
        }
        check("a globe's hills are the planet's own hills (" + planets + " planets, " + forms.size() + " land forms, at worst " + Math.round(worst * 100) + "% alike)", planets >= 9 && forms.size() == LandForm.Kind.values().length && worst > 0.75);
        check("and its seas are where they are (" + 100 * right / Math.max(1, spots) + "% of spots on " + wet + " planets)", spots > 400 && right > spots * 0.88);
        check("its two ends meet (" + seam + ")", seam < 1e-6);
        check("a planet's ground comes through the network as it went in, small", same);
        check("ground that isn't is refused", BallMap.unpack(new byte[0]).isEmpty() && BallMap.unpack(new byte[13_000]).isEmpty());
        System.out.println("a planet's ground takes " + time / planets / 1_000_000 + " ms to work out");
    }

    /** Cities shine where they stand, at night only, more as they grow, and each in its owner's colour. */
    static void cityLights() {
        CityLight town = CityLight.at(-400, 100, 920, 0.3, CityLight.Who.YOURS), city = CityLight.at(300, -200, 920, 0.9, CityLight.Who.EMPIRE);
        List<CityLight> back = CityLight.unpack(CityLight.pack(List.of(town, city)));
        boolean same = back.size() == 2 && back.get(0).who() == town.who() && back.get(1).who() == city.who() && Math.abs(back.get(1).size() - city.size()) < 0.002;
        for (int k = 0; k < 3; k++) same &= Math.abs(back.get(0).way()[k] - town.way()[k]) < 1e-3;
        check("cities come through the network as they went in", same && CityLight.unpack(new int[]{1, 2}).isEmpty() && CityLight.unpack(new int[]{0, 0, -1}).size() == 1);
        BallLook dry = BallLook.story("primordia:fallow").orElseThrow(), look = dry.lit(List.of(town, city));
        BallGround bare = new BallGround(dry, 5), built = new BallGround(look, 5);
        int[] lamps = new int[2];
        int far = 0;
        for (int f = 0; f < 6; f++) for (int j = 0; j < 96; j++) for (int i = 0; i < 96; i++) {
            double[] w = CubeBall.way(f, i + 0.5, j + 0.5, 96);
            if (built.at(w).lamps() < 0) continue;
            double a = Math.acos(w[0] * town.way()[0] + w[1] * town.way()[1] + w[2] * town.way()[2]), b = Math.acos(w[0] * city.way()[0] + w[1] * city.way()[1] + w[2] * city.way()[2]);
            lamps[a < b ? 0 : 1]++;
            if (Math.min(a / town.size(), b / city.size()) > 1.6) far++;
        }
        check("a city's windows are round where it stands, more of a great one's (" + lamps[0] + ", " + lamps[1] + ")", far == 0 && lamps[0] > 10 && lamps[1] > 2 * lamps[0]);
        double[] away = {-city.way()[0], -city.way()[1], -city.way()[2]};
        long night = shine(BallMesh.planet(built, 64, away, 0xFFFFFF, -1)) - shine(BallMesh.planet(bare, 64, away, 0xFFFFFF, -1));
        long day = shine(BallMesh.planet(built, 64, city.way(), 0xFFFFFF, -1)) - shine(BallMesh.planet(bare, 64, city.way(), 0xFFFFFF, -1));
        check("it lights the night side, and is only roofs by day (" + night + ", " + day + ")", night > 20_000 && day < night / 2);
        check("nobody builds on the sea", new BallGround(BallLook.story("primordia:selke").orElseThrow().lit(List.of(city)), 78).at(city.way()).lamps() < 0
                || new BallGround(BallLook.story("primordia:selke").orElseThrow(), 78).at(city.way()).height() > 0);
    }

    private static long shine(BallMesh m) {
        long all = 0;
        for (int c : m.rgb) all += (c >> 16 & 255) + (c >> 8 & 255) + (c & 255);
        return all;
    }

    /** Planets from space: each its own ground's colours, the same coasts however finely it is cut, and seas as wide as its look says. */
    static void fromSpace() {
        Galaxy g = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);
        int planets = 0, airless = 0, cloudless = 0;
        boolean same = true, bounded = true;
        java.util.Set<Integer> grounds = new java.util.HashSet<>();
        for (Star s : g.stars()) for (PlanetRecipe r : s.address() % 6 == 0 ? StarPlanets.roll(s) : List.<PlanetRecipe>of()) {
            BallLook l = BallLooks.of(r, DeepPreview::block);
            planets++;
            grounds.add(l.grounds().get(0));
            if (r.airless()) {
                airless++;
                if (l.cloud() == 0 && l.air() == -1) cloudless++;
            }
            BallLook back = BallLook.unpack(l.pack()).orElseThrow();
            same &= back.grounds().equals(l.grounds()) && back.sea() == l.sea() && back.air() == l.air() && back.molten() == l.molten() && back.craters() == l.craters()
                    && Math.abs(back.seaShare() - l.seaShare()) < 0.01 && Math.abs(back.cloud() - l.cloud()) < 0.01 && Math.abs(back.ice() - l.ice()) < 0.01;
            bounded &= l.cloud() <= 0.7 && l.seaShare() <= 0.95 && l.grounds().size() >= 2;
        }
        check("planets of many colours have a look from space (" + planets + ", " + grounds.size() + " grounds)", planets > 30 && grounds.size() > 12 && bounded);
        check("an airless planet has no cloud and no air round it", airless > 0 && airless == cloudless);
        check("a look comes through the network as it went in", same);
        check("a look that isn't one is refused", BallLook.unpack(new int[0]).isEmpty() && BallLook.unpack(new int[]{1, 2, 3, 4, 5, 9, 7}).isEmpty() && BallLook.unpack(new int[]{1, 2, 3, 4, 5, 3, 7}).isEmpty());

        BallGround ground = new BallGround(BallLook.HOME, 77);
        BallLook wet = BallLook.story("primordia:selke").orElseThrow(); // no ice to hide its sea
        BallGround selke = new BallGround(wet, 78);
        int sea = 0, cloud = 0, all = 0;
        for (int f = 0; f < 6; f++) for (int j = 0; j < 40; j++) for (int i = 0; i < 40; i++) {
            double[] w = CubeBall.way(f, i + 0.5, j + 0.5, 40);
            all++;
            if (selke.at(w).height() == 0) sea++;
            if (selke.cloudy(w)) cloud++;
        }
        check("as much of a ball is sea and cloud as its look says (" + 100 * sea / all + "%, " + 100 * cloud / all + "%)", Math.abs(sea / (double) all - wet.seaShare()) < 0.05 && Math.abs(cloud / (double) all - wet.cloud()) < 0.05);
        check("the poles of home are ice", ground.at(new double[]{0, 1, 0}).rgb() >> 16 > 200 && ground.at(new double[]{0, -1, 0}).rgb() >> 16 > 200);
        check("a wetter planet has more sea and a drier one less", BallLook.HOME.watered(80, 40).seaShare() > BallLook.HOME.seaShare() && BallLook.HOME.watered(10, 50).seaShare() < BallLook.HOME.seaShare());

        double[] light = {1, 0, 0};
        BallMesh fine = BallMesh.planet(ground, 64, light, 0xFFFFFF, 0x9CC8FF), rough = BallMesh.planet(ground, 12, light, 0xFFFFFF, 0x9CC8FF);
        float most = 0, least = 9;
        long day = 0, night = 0;
        for (int i = 0; i < fine.size(); i++) {
            int bright = (fine.rgb[i] >> 16 & 255) + (fine.rgb[i] >> 8 & 255) + (fine.rgb[i] & 255);
            if (fine.at[i * 12] > 0.5) day += bright;
            if (fine.at[i * 12] < -0.5) night += bright;
        }
        for (int i = 0; i < fine.at.length; i += 3) {
            float r = (float) Math.sqrt(fine.at[i] * fine.at[i] + fine.at[i + 1] * fine.at[i + 1] + fine.at[i + 2] * fine.at[i + 2]);
            most = Math.max(most, r);
            least = Math.min(least, r);
        }
        check("its mountains stay well inside its air (" + most + ")", least > 0.999 && most < 1 + (SystemLayout.AIR - 1) * 0.6);
        check("its day side is far brighter than its night side", day > 4 * night && night > 0);
        check("a far ball is cut coarsely, with no sides to its cells", rough.size() == 6 * 12 * 12 && fine.size() > 6 * 64 * 64);

        // No face of the backdrop's box may show where it meets the next.
        int[][] faces = new int[6][];
        for (int f = 0; f < 6; f++) faces[f] = Backdrop.face(5, f);
        int step = 0, inside = 0, brightest = 0;
        for (int j = 4; j < Backdrop.SIDE - 4; j++) {
            double b = (j + 0.5) / Backdrop.SIDE * 2 - 1, e = 1 - 1.0 / Backdrop.SIDE;
            step = Math.max(step, apart(Backdrop.look(faces, new double[]{1, b, e}), Backdrop.look(faces, new double[]{e, b, 1})));
            inside = Math.max(inside, apart(Backdrop.look(faces, new double[]{1, b, e}), Backdrop.look(faces, new double[]{1, b, e - 2.0 / Backdrop.SIDE})));
        }
        for (int[] f : faces) for (int c : f) brightest = Math.max(brightest, Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)));
        check("the backdrop has no seams (" + step + " across an edge, " + inside + " beside it)", step <= Math.max(24, inside * 2));
        check("the backdrop stays darker than what is in front of it (" + brightest + ")", brightest > 40 && brightest < 210);

        // Every star's sky can be drawn from its edge, from by its sun and from inside a planet's air, with no bad number.
        CountingPen pen = new CountingPen();
        DeepScene scene = new DeepScene(Runnable::run);
        for (Star.Kind kind : Star.Kind.values()) {
            Star s = g.stars().stream().filter(x -> x.kind() == kind).findFirst().orElseThrow();
            SystemLayout l = SystemLayout.of(s, List.of());
            DeepScene.Place place = new DeepScene.Place(l, kind, dev.primordia.core.galaxy.StarPairs.of(s).orElse(null), new int[]{0, 0xFF00, 1 << 30, 0x8001}, new int[Star.Kind.values().length],
                    b -> BallLook.HOME, b -> null);
            List<double[]> eyes = new ArrayList<>(List.of(l.arrival(1, 0), new double[]{l.sun().x() + l.sun().radius() * 1.05, 0, l.sun().z()}, new double[]{l.sun().x(), l.sun().radius() * 1.2, l.sun().z()}));
            for (SystemLayout.Body b : l.bodies()) if (b.planet()) eyes.add(new double[]{b.x(), b.y() + b.radius() * SystemLayout.AIR, b.z()});
            for (double[] e : eyes) for (double bend : new double[]{0, 0.5}) for (double[] look : new double[][]{{1, 0, 0}, {0, -1, 0}, {-0.6, 0, 0.8}})
                scene.draw(pen, new DeepScene.Eye(e[0], e[1], e[2], 33, look, new double[]{60, 3, 0}, 128, bend, new double[]{1, 0, 0}, bend > 0), place);
        }
        check("every kind of star's sky is drawn with whole numbers (" + pen.patches + " patches)", pen.patches > 10_000 && pen.balls > 0 && pen.bad == 0);
    }

    private static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }

    /** Draws nothing, and counts numbers that are none. */
    private static final class CountingPen implements Pen {
        int patches, balls, bad;

        @Override public void ink(Ink ink, boolean depth) {}

        @Override public void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd) {
            patches++;
            for (double[] v : new double[][]{a, b, c, d}) for (double k : v) if (!Double.isFinite(k)) bad++;
        }

        @Override public void glow(double x, double y, double z, double r, int rgb, double k) {
            if (!Double.isFinite(x + y + z + r + k)) bad++;
        }

        @Override public void ball(BallMesh mesh, double x, double y, double z, double r) {
            balls++;
            if (!Double.isFinite(x + y + z + r)) bad++;
        }

        @Override public void fresh() {}
    }

    /** The faint stars near a ship move as it flies, near ones faster, and none jumps or pops. */
    static void starsDrift() {
        double[] a = new double[4], b = new double[4];
        double before = 1e9;
        for (int layer = 0; layer < dev.primordia.core.galaxy.StarDrift.WIDE.length; layer++) {
            double moved = 0, most = 0, pop = 0;
            int shown = 0;
            for (int i = 0; i < dev.primordia.core.galaxy.StarDrift.EACH; i++) {
                boolean was = dev.primordia.core.galaxy.StarDrift.seen(layer, i, 4_000_000, 10, -900_000, a), is = dev.primordia.core.galaxy.StarDrift.seen(layer, i, 4_000_002, 10, -900_000, b);
                pop = Math.max(pop, Math.abs((was ? a[3] : 0) - (is ? b[3] : 0)));
                if (!was || !is) continue;
                shown++;
                double turn = Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
                moved += turn;
                most = Math.max(most, turn);
            }
            check("about half of a layer shows: " + shown, shown > 120 && shown < 220);
            check("a nearer layer drifts faster", moved / shown > 0 && moved / shown < before / 2);
            check("no star jumps or pops: " + most + ", " + pop, most < 0.1 && pop < 0.1);
            before = moved / shown;
        }
    }

    /** What a shader pack's sky and a doorway are cut out by. */
    private static void shapesOnTheScreen() {
        var before = List.of(new float[]{-2, -2, 0, 4}, new float[]{2, -2, 0, 4}, new float[]{2, 2, 0, 4}, new float[]{-2, 2, 0, 4});
        var flat = dev.primordia.core.look.ScreenShape.of(before);
        check("a shape before the eye keeps its corners", flat.size() == 4 && flat.get(0)[0] == -0.5f && flat.get(2)[1] == 0.5f && flat.get(1)[2] == 0);
        var behind = before.stream().map(c -> new float[]{c[0], c[1], c[2], -4}).toList();
        check("one behind it is not seen", dev.primordia.core.look.ScreenShape.of(behind).isEmpty());
        var across = List.of(new float[]{-2, -2, 3, 4}, new float[]{2, -2, 3, 4}, new float[]{2, 2, -5, 1}, new float[]{-2, 2, -5, 1});
        var cut = dev.primordia.core.look.ScreenShape.of(across);
        check("one that reaches past the eye is cut there", cut.size() == 4 && cut.stream().allMatch(c -> c[2] >= -1 && c[2] <= 1 && Float.isFinite(c[0]) && Float.isFinite(c[1])));
    }

    static void grid() {
        boolean ok = true;
        for (int star = 0; star < Galaxy.MOST + 2000; star++) {
            double x = SystemLayout.middleX(star), z = SystemLayout.middleZ(star), r = SystemLayout.CELL / 2.0 - 1;
            ok &= SystemLayout.starAt(x, z) == star && SystemLayout.starAt(x - r, z + r) == star && SystemLayout.starAt(x + r, z - r) == star;
        }
        check("every star has a cell of its own", ok);
        check("off the grid is no star's", SystemLayout.starAt(-1, 5) == -1 && SystemLayout.starAt(5, -1) == -1 && SystemLayout.starAt(SystemLayout.CELL * 40.0 + 1, 5) == -1
                && SystemLayout.starAt(5, SystemLayout.CELL * 25.0 + 1) == -1 && SystemLayout.starAt(SystemLayout.CELL * 256.0 + 1, 5) == -1);
        // Ships are parked by these numbers: the first thousand stars' cells never move.
        check("the old cells are where they were", SystemLayout.middleX(41) == 1.5 * 8192 && SystemLayout.middleZ(41) == 1.5 * 8192
                && SystemLayout.middleX(999) == 39.5 * 8192 && SystemLayout.middleZ(999) == 24.5 * 8192);
        check("the furthest is well inside the world: " + SystemLayout.middleZ(Galaxy.MOST), SystemLayout.middleZ(Galaxy.MOST) < 5_000_000);
    }

    static void everySystemFits() {
        for (long seed = 1; seed <= 3; seed++) {
            Galaxy g = Galaxy.generate(seed, 1000);
            boolean same = true, inside = true, apart = true, clear = true, counts = true;
            int belts = 0;
            for (Star s : g.stars()) {
                SystemLayout l = SystemLayout.of(s, List.of());
                same &= l.equals(SystemLayout.of(s, List.of()));
                counts &= l.bodies().size() == 1 + StarSystem.of(s).worlds().size() + StarSystem.of(s).giants().size() + (s.role() == Star.Role.HOME ? 1 : 0);
                counts &= (l.sun().kind() == SystemLayout.Kind.BLACK_HOLE) == (s.kind() == Star.Kind.BLACK_HOLE);
                for (SystemLayout.Body a : l.bodies()) {
                    double out = Math.hypot(a.x() - l.sun().x(), a.z() - l.sun().z());
                    inside &= out + a.air() < SystemLayout.EDGE && Math.abs(a.y()) + a.air() < SystemLayout.HEIGHT || a == l.sun();
                    for (SystemLayout.Body b : l.bodies()) if (a != b) apart &= a.distance(b.x(), b.y(), b.z()) > a.radius() + b.air();
                    if ((a.planet() || a.kind() == SystemLayout.Kind.GIANT) && l.belt().isPresent()) clear &= Math.abs(out - l.belt().get().radius()) > a.air() + l.belt().get().half();
                }
                for (Star.Stub p : s.planets()) {
                    var b = l.body(new PlanetId(Integer.toString(s.address()), p.index()).dimension());
                    counts &= b.isPresent() && b.get().index() == p.index();
                }
                if (l.belt().isPresent()) belts++;
            }
            check("the same star gives the same layout, seed " + seed, same);
            check("each planet of a star is there, and its sun or black hole, seed " + seed, counts);
            check("planets and their air are inside the cell, seed " + seed, inside);
            check("no two bodies touch, seed " + seed, apart);
            check("belts are clear of every planet's air, seed " + seed, clear);
            check("some stars have a belt and some don't: " + belts, belts > 250 && belts < 650);
        }
    }

    /** All 42,010 stars' worlds as they were first released. It must not change: a moon someone has built on would go. */
    private static final int PRINT = 645613769;

    /** Gas giants, moons and the planets added beside the first ones (docs/star-systems.md). */
    static void starSystems() {
        Galaxy g = Galaxy.reaching(42, 300, 0, Galaxy.SPORE);
        int worlds = 0, moons = 0, giants = 0, print = 0;
        boolean first = true, few = true, near = true, bare = true, packed = true;
        for (Star s : g.stars()) {
            StarSystem y = StarSystem.of(s);
            worlds += y.worlds().size();
            giants += y.giants().size();
            for (StarSystem.World w : y.worlds()) print = print * 31 + Long.hashCode(w.stub().seed() * 31 + Math.round(w.x()) * 7 + Math.round(w.z()) + w.giant());
            few &= y.worlds().size() <= StarSystem.WORLDS && y.giants().size() <= StarSystem.GIANTS;
            if (s.kind() == Star.Kind.BLACK_HOLE || s.kind() == Star.Kind.YOUNG) bare &= y.worlds().size() == s.planets().size() && y.giants().isEmpty();
            int[] small = y.packWorlds();
            for (int i = 0; i < y.worlds().size(); i++) {
                StarSystem.World w = y.worlds().get(i);
                packed &= StarSystem.orbit(small[i]) == w.stub().orbit() && StarSystem.giant(small[i]) == w.giant() && StarSystem.moon(small[i]) == w.moon()
                        && StarSystem.bearing(small[i]) < 360 && StarSystem.packedLabel(small, i).equals(y.label(i));
                if (i < s.planets().size()) { // as it was before there was anything else
                    double a = Math.toRadians(SystemLayout.angle(s.address(), i) - 90), far = SystemLayout.orbit(s.planets().get(i).orbit());
                    first &= w.stub().equals(s.planets().get(i)) && !w.moon() && Math.abs(w.x() - Math.cos(a) * far) < 1e-6 && Math.abs(w.z() - Math.sin(a) * far) < 1e-6
                            && y.label(i).equals(List.of("I", "II", "III", "IV").get(i));
                }
                if (w.moon()) moons++;
                if (w.giant() >= 0) {
                    StarSystem.Giant of = y.giants().get(w.giant());
                    near &= Math.sqrt(Math.pow(w.x() - of.x(), 2) + Math.pow(w.y() - of.y(), 2) + Math.pow(w.z() - of.z(), 2)) < 620;
                }
            }
            int[] big = y.packGiants();
            for (int i = 0; i < big.length; i++) packed &= StarSystem.orbit(big[i]) == y.giants().get(i).orbit() && StarSystem.packedLook(big[i]) == y.giants().get(i).look()
                    && StarSystem.bearing(big[i]) >= 0 && StarSystem.bearing(big[i]) < 360 && StarSystem.packedRing(big[i]) == StarSystem.ring(y.giants().get(i).seed());
        }
        check("the worlds people may have built on are where they were: " + print, print == PRINT);
        check("about Spore's 120,000 worlds: " + worlds, worlds > 110_000 && worlds < 135_000);
        check("and its 30,000 gas giants: " + giants, giants > 27_000 && giants < 34_000);
        check("with moons to land on: " + moons, moons > 20_000);
        check("a star's first planets are where and what they were", first);
        check("five worlds and three giants a star at most", few);
        check("black holes and young stars have none", bare);
        check("a moon is beside its giant", near);
        check("the map is told the same", packed);
        check("a moon is named after its giant", StarSystem.label(new int[]{-1, 0, -1, 0, 1}, 3).equals("A2") && StarSystem.label(new int[]{-1, 0, -1, 0, 1}, 2).equals("II"));
        check("home has a gas giant and no moon of its", StarSystem.of(g.home()).giants().size() == 1 && StarSystem.of(g.home()).worlds().isEmpty());

        // A moon's own planet: its giant is in its sky, in the colours it has in space.
        Star with = g.stars().stream().filter(s -> StarSystem.of(s).worlds().stream().anyMatch(StarSystem.World::moon) && !s.planets().isEmpty()).findFirst().orElseThrow();
        StarSystem y = StarSystem.of(with);
        List<PlanetRecipe> rolled = StarPlanets.roll(g, with);
        boolean sky = rolled.size() == y.worlds().size();
        for (int i = 0; sky && i < rolled.size(); i++) {
            var giant = rolled.get(i).character().sky().giant();
            int over = y.worlds().get(i).giant();
            sky = giant.isPresent() == over >= 0 && (over < 0 || giant.get().colour() == StarSystem.colours(y.giants().get(over).look())[0]) && rolled.get(i).name().equals(with.name() + " " + y.label(i));
        }
        check("a giant's worlds have it in their sky", sky);
    }

    static void homeSystem() {
        Star home = Galaxy.generate(42, 300).home();
        SystemLayout l = SystemLayout.of(home, HOME);
        check("the home world, its three neighbours and a gas giant", l.bodies().size() == 6 && l.body("home").isPresent() && l.body("primordia:hush").orElseThrow().name().equals("Hush"));
        SystemLayout.Body hush = l.body("primordia:hush").orElseThrow();
        check("Hush is on the second orbit", Math.abs(Math.hypot(hush.x() - l.sun().x(), hush.z() - l.sun().z()) - SystemLayout.orbit(2)) < 1e-6);
        // Bearing 40 on the map is up and to the right; the Deep has east to the right and south down.
        check("at the bearing the map shows", hush.x() > l.sun().x() && hush.z() < l.sun().z());
        check("a light world is a small ball", hush.radius() < l.body("primordia:selke").orElseThrow().radius());
        check("no body has an empty id but the sun", l.body("").isEmpty());
    }

    static void orbitsAreShared() {
        List<SystemLayout.Place> many = new ArrayList<>();
        for (int i = 0; i < 6; i++) many.add(new SystemLayout.Place("a:p" + i, "P" + i, i < 4 ? 2 : 0, i * 50, 1));
        SystemLayout l = SystemLayout.of(Galaxy.generate(42, 300).home(), many);
        long orbits = l.bodies().stream().filter(SystemLayout.Body::planet).map(b -> Math.round(Math.hypot(b.x() - l.sun().x(), b.z() - l.sun().z()))).distinct().count();
        check("planets asking for one orbit are given one each: " + orbits, orbits == 7);
    }

    static void groundAndBack() {
        SystemLayout.Body b = SystemLayout.of(Galaxy.generate(42, 300).home(), HOME).body("primordia:selke").orElseThrow();
        boolean ok = true, within = true;
        for (int x = -1400; x <= 1400; x += 100) for (int z = -1400; z <= 1400; z += 100) {
            double[] up = SystemLayout.up(x, z, 1500);
            double[] at = SystemLayout.ground(b, b.x() + up[0] * 200, b.y() + up[1] * 200, b.z() + up[2] * 200, 1500);
            ok &= Math.abs(at[0] - x) < 1e-6 && Math.abs(at[1] - z) < 1e-6;
        }
        for (int i = 0; i < 500; i++) {
            double[] at = SystemLayout.ground(b, b.x() + Math.sin(i) * 9, b.y() + Math.cos(i * 1.7) * 9, b.z() + Math.sin(i * 2.3) * 9, 1500);
            within &= Math.abs(at[0]) <= 1500 && Math.abs(at[1]) <= 1500;
        }
        check("going up and straight back down is the same spot", ok);
        check("every side of a ball is on its land", within);
        check("the north of a ball is north on its land", SystemLayout.ground(b, b.x(), b.y() + 50, b.z() + 1, 1500)[1] < -1300);
        check("a spot off the land is taken from its edge", SystemLayout.up(99999, 0, 1500)[0] <= -0.999);
    }

    static void upAndArrivals() {
        Galaxy g = Galaxy.generate(7, 300);
        boolean clear = true, outward = true, edge = true, faces = true;
        for (Star s : g.stars()) {
            SystemLayout l = SystemLayout.of(s, s.role() == Star.Role.HOME ? HOME : List.of());
            for (SystemLayout.Body b : l.bodies()) if (b.kind() != SystemLayout.Kind.SUN) for (int i = 0; i < 24; i++) {
                double[] at = l.above(b, SystemLayout.up(Math.sin(i) * 1500, Math.cos(i * 3) * 1500, 1500));
                clear &= l.holding(at[0], at[1], at[2]).isEmpty() && !DeepRules.hot(l, at[0], at[1], at[2]) && !DeepRules.out(at[1]);
                double lx = -Math.sin(Math.toRadians(at[3])), lz = Math.cos(Math.toRadians(at[3]));
                outward &= lx * (at[0] - b.x()) + lz * (at[2] - b.z()) >= -1e-6;
            }
            for (int i = 0; i < 12; i++) {
                double[] at = l.arrival(Math.cos(i), Math.sin(i));
                edge &= l.holding(at[0], at[1], at[2]).isEmpty() && Math.hypot(at[0] - l.sun().x(), at[2] - l.sun().z()) < SystemLayout.EDGE;
                double lx = -Math.sin(Math.toRadians(at[3])), lz = Math.cos(Math.toRadians(at[3]));
                faces &= lx * (l.sun().x() - at[0]) + lz * (l.sun().z() - at[2]) > 0;
            }
        }
        check("leaving a planet, a ship comes out in clear, cool space", clear);
        check("and looks away from it", outward);
        check("a warp comes out at the edge, clear of every body", edge);
        check("and looks at the star", faces);
        double[] here = SystemLayout.of(g.home(), HOME).arrival(0, 0);
        check("an arrival from nowhere is still a place", Double.isFinite(here[0]) && Double.isFinite(here[3]));
    }

    /** The autopilot takes a light and a heavy ship from anywhere to every planet, and never into anything on its way. */
    static void autopilot() {
        ShipStats[] ships = {ShipStats.of(ShipLayout.starter(Hull.DART)), ShipStats.of(ShipLayout.starter(Hull.values()[Hull.values().length - 1]))};
        int trips = 0, late = 0, hot = 0, air = 0, rock = 0, off = 0;
        String worst = "";
        Galaxy g = Galaxy.generate(7, 300);
        java.util.Random r = new java.util.Random(5);
        for (Star star : g.stars()) {
            SystemLayout l = SystemLayout.of(star, star.role() == Star.Role.HOME ? HOME : List.of());
            for (SystemLayout.Body b : l.bodies()) if (b.planet()) for (ShipStats stats : ships) {
                double top = DeepRules.perTick(stats.speed()), gap = DeepRules.gap(9), cap = stats.turn() / 20.0, a = r.nextDouble() * Math.PI * 2;
                double[] at = trips % 2 == 0 ? l.arrival(Math.cos(a), Math.sin(a))
                        : l.above(l.bodies().get(r.nextInt(l.bodies().size())), SystemLayout.up(r.nextDouble() * 200 - 100, r.nextDouble() * 200 - 100, 100));
                if (l.holding(at[0], at[1], at[2]).isPresent() || DeepRules.hot(l, at[0], at[1], at[2])) continue;
                trips++;
                AutoRoute.Goal goal = AutoRoute.to(l, b.id(), gap).orElseThrow();
                AutoRoute.Nose n = new AutoRoute.Nose(at[3], 0, 0, 0);
                double[] v = new double[3];
                var c = dev.primordia.core.voyage.ship.FlightRules.craft(stats, top, false);
                double x = at[0], y = at[1], z = at[2];
                int t = 0, most = (int) (goal.left(x, y, z) / top * 2.2) + 600;
                boolean burnt = false, dived = false, hit = false;
                for (; t < most && goal.left(x, y, z) > 2; t++) {
                    AutoRoute.Step s = AutoRoute.fly(n, v, AutoRoute.way(l, Optional.empty(), goal, x, y, z, gap, 5), c, cap, goal.left(x, y, z));
                    n = s.nose();
                    v = DeepRules.steer(l, x, y, z, s.velocity(), gap);
                    x += v[0];
                    y += v[1];
                    z += v[2];
                    burnt |= DeepRules.hot(l, x, y, z);
                    dived |= l.holding(x, y, z).isPresent();
                    double out = Math.hypot(x - l.sun().x(), z - l.sun().z());
                    hit |= t > 200 && l.belt().filter(q -> Math.abs(out - q.radius()) < q.half() + 8).isPresent() && Math.abs(y) < l.belt().get().tall() + 8;
                }
                if (t >= most) {
                    late++;
                    worst = "star " + star.address() + " to " + b + " from " + java.util.Arrays.toString(at) + ", " + goal.left(x, y, z) + " left";
                }
                if (burnt) hot++;
                if (dived) air++;
                if (hit) rock++;
                if (b.distance(x, y, z) > b.air() + 80) off++;
            }
        }
        check("autopilot: enough trips to go by: " + trips, trips > 500);
        check("autopilot: every trip ends in good time: " + late + " of " + trips + " don't, as " + worst, late == 0);
        check("autopilot: never through the sun's heat: " + hot, hot == 0);
        check("autopilot: never into a planet's air: " + air, air == 0);
        check("autopilot: over the belts, not through them: " + rock, rock == 0);
        check("autopilot: it stops beside the planet: " + off, off == 0);

        SystemLayout l = SystemLayout.of(g.home(), HOME);
        double mx = l.sun().x(), mz = l.sun().z();
        check("autopilot: not to the sun, nor to nowhere", AutoRoute.to(l, "", 6).isEmpty() && AutoRoute.to(l, "primordia:nowhere", 6).isEmpty());
        AutoRoute.Goal on = AutoRoute.ahead(l, Optional.empty(), mx + 3000, 20, mz + 3000, 0, 6).orElseThrow();
        check("autopilot: straight on ends short of the edge: " + on, on.z() < mz + SystemLayout.EDGE - 100 && on.z() > mz + 3000 && Math.abs(on.x() - mx - 3000) < 1);
        AutoRoute.Goal sun = AutoRoute.ahead(l, Optional.empty(), mx, 0, mz + 3800, 180, 6).orElseThrow();
        check("autopilot: straight on stops before what is in the way: " + sun, sun.z() > mz && l.holding(sun.x(), 0, sun.z()).isEmpty() && !DeepRules.hot(l, sun.x(), 0, sun.z()));
        AutoRoute.Station st = new AutoRoute.Station(mx + 3000, 0, mz + 3000, 140);
        double[] round = AutoRoute.way(l, Optional.of(st), new AutoRoute.Goal(mx + 3600, 0, mz + 3000, 4, ""), mx + 2600, 0, mz + 3000, 6, 5);
        check("autopilot: round a station: " + java.util.Arrays.toString(round), Math.abs(round[2]) > 0.3);
        double[] in = AutoRoute.way(l, Optional.of(st), AutoRoute.to(st, 6), mx + 2600, 0, mz + 3000, 6, 5);
        check("autopilot: straight to the station it was sent to: " + java.util.Arrays.toString(in), in[0] > 0.99);
    }

    static void steering() {
        SystemLayout l = SystemLayout.of(Galaxy.generate(42, 300).home(), HOME);
        SystemLayout.Body b = l.body("primordia:hush").orElseThrow();
        double[] p = {b.x() + b.air() + 60, b.y() + 5, b.z()};
        boolean landed = false, never = true;
        for (int i = 0; i < 400; i++) {
            double[] v = DeepRules.steer(l, p[0], p[1], p[2], new double[]{-3.75, 0, 0}, DeepRules.gap(7));
            for (int k = 0; k < 3; k++) p[k] += v[k];
            landed |= b.holds(p[0], p[1], p[2]);
            never &= b.distance(p[0], p[1], p[2]) >= b.radius() + DeepRules.gap(7) - 0.01;
        }
        check("flying at a planet passes through its air", landed);
        check("but never into the rock", never);
        double mx = l.sun().x(), mz = l.sun().z();
        double[] q = {mx + 3900, 0, mz};
        for (int i = 0; i < 400; i++) q[0] += DeepRules.steer(l, q[0], q[1], q[2], new double[]{3, 0, 0}, 4)[0];
        check("a ship can fly up to its cell's edge and not out of it: " + (q[0] - mx), q[0] - mx > 3950 && q[0] - mx < SystemLayout.CELL / 2.0);
        check("nor up out of the plane", DeepRules.steer(l, mx + 3000, SystemLayout.HEIGHT + 1, mz, new double[]{0, 3, 0}, 4)[1] == 0
                && DeepRules.steer(l, mx + 3000, SystemLayout.HEIGHT + 1, mz, new double[]{0, -3, 0}, 4)[1] == -3);
        check("the sun is hot near and not far", DeepRules.hot(l, mx + 320, 0, mz) && !DeepRules.hot(l, mx + 480, 0, mz));
        SystemLayout hole = SystemLayout.of(Galaxy.generate(42, 300).stars().stream().filter(s -> s.kind() == Star.Kind.BLACK_HOLE).findFirst().orElseThrow(), List.of());
        check("a black hole isn't", !DeepRules.hot(hole, hole.sun().x() + 121, 0, hole.sun().z()));
    }

    static void speeds() {
        ShipLayout dart = ShipLayout.starter(Hull.DART);
        check("a Dart cruises at 60 blocks a second", speed(dart) == 60);
        check("an afterburner adds to it", speed(dart.with(ShipPart.AFTERBURNER)) == 69);
        check("a slower ship is slower there too, never under 40", speed(ShipLayout.starter(Hull.ARK)) < 60 && DeepRules.perTick(1) == 2);
    }

    static double speed(ShipLayout l) {
        return DeepRules.perTick(ShipStats.of(l).speed()) * 20;
    }

    /** The World breaker: what it may not be used on, aiming, and a system with a planet gone. */
    static void worldBreaking() {
        var ok = new WorldBreaking.Target(true, true, false, false, false, false, false, true, Optional.empty());
        check("an empty world may be broken", WorldBreaking.refusal(ok).isEmpty());
        check("not on a server that turned it off", WorldBreaking.refusal(new WorldBreaking.Target(false, true, false, false, false, false, false, true, Optional.empty())).equals(Optional.of("off")));
        check("nor a story's planet", WorldBreaking.refusal(new WorldBreaking.Target(true, false, false, false, false, false, false, true, Optional.empty())).equals(Optional.of("story")));
        check("nor one with a colony, a claim, a block or somebody on it",
                WorldBreaking.refusal(new WorldBreaking.Target(true, true, true, false, false, false, false, true, Optional.empty())).equals(Optional.of("colony"))
                        && WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, true, false, false, false, true, Optional.empty())).equals(Optional.of("claimed"))
                        && WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, false, true, false, false, true, Optional.empty())).equals(Optional.of("built"))
                        && WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, false, false, true, false, true, Optional.empty())).equals(Optional.of("someone")));
        check("nor at another town's star, in peace, or where another town has a stake",
                WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, false, false, false, true, true, Optional.empty())).equals(Optional.of("anothers_star"))
                        && WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, false, false, false, false, false, Optional.of("pact"))).equals(Optional.of("no_war"))
                        && WorldBreaking.refusal(new WorldBreaking.Target(true, true, false, false, false, false, false, true, Optional.of("pact"))).equals(Optional.of("pact")));
        check("a charge is Spore's 5,000,000", WorldBreaking.PRICE == 40_000);
        check("a look meets a ball at its near side", Math.abs(WorldBreaking.meets(0, 0, 0, 1, 0, 0, 100, 0, 0, 20) - 80) < 1e-9);
        check("not beside it, behind or from inside", WorldBreaking.meets(0, 0, 0, 1, 0, 0, 100, 30, 0, 20) < 0 && WorldBreaking.meets(0, 0, 0, -1, 0, 0, 100, 0, 0, 20) < 0 && WorldBreaking.meets(100, 0, 0, 1, 0, 0, 100, 0, 0, 20) < 0);
        check("the rubble is always the same and stays where the planet was", WorldBreaking.rubble(24, 5).equals(WorldBreaking.rubble(24, 5)) && WorldBreaking.rubble(24, 5).stream().allMatch(l -> Math.hypot(l.x(), l.z()) <= 25 && Math.abs(l.y()) <= 7));
        boolean kept = true, belts = true, clear = true;
        int bare = 0, none = 0, moons = 0;
        for (Star s : Galaxy.generate(42, 300).stars()) for (var broken : dev.primordia.core.galaxy.StarSystem.of(s).worlds()) {
            Star.Stub gone = broken.stub();
            SystemLayout was = SystemLayout.of(s, List.of()), now = SystemLayout.of(s, List.of(), java.util.Set.of(gone.index()));
            kept &= now.bodies().equals(was.bodies().stream().filter(b -> b.index() != gone.index() || b.kind() != SystemLayout.Kind.GENERATED).toList());
            if (was.belt().isPresent()) {
                belts &= now.belt().equals(was.belt());
                continue;
            }
            if (broken.giant() >= 0) {
                moons++;
                belts &= now.belt().isEmpty();
                continue;
            }
            bare++;
            if (now.belt().isEmpty()) none++;
            else for (SystemLayout.Body b : now.bodies()) if (b.kind() == SystemLayout.Kind.GENERATED || b.kind() == SystemLayout.Kind.GIANT)
                clear &= Math.abs(Math.hypot(b.x() - now.sun().x(), b.z() - now.sun().z()) - now.belt().get().radius()) > b.radius() + now.belt().get().half();
        }
        check("with a planet gone the others are where they were", kept);
        check("and its rubble makes a belt where there was none and there is room (" + (bare - none) + " of " + bare + ")", belts && bare > 0 && none * 10 <= bare);
        check("which runs into nothing", clear);
        check("what goes round a giant leaves none (" + moons + ")", moons > 0);
    }

    /** A gas giant's moons are mostly bare rock, as Spore's are; its planets are not. */
    static void moons() {
        int moons = 0, bare = 0;
        boolean agree = true, light = true;
        for (Star s : Galaxy.generate(42, 300).stars().stream().filter(s -> dev.primordia.core.galaxy.StarSystem.of(s).worlds().stream().anyMatch(dev.primordia.core.galaxy.StarSystem.World::moon)).limit(80).toList()) {
            var worlds = dev.primordia.core.galaxy.StarSystem.of(s).worlds();
            var recipes = dev.primordia.core.galaxy.StarPlanets.roll(s);
            for (int i = 0; i < worlds.size(); i++) if (worlds.get(i).moon()) {
                var r = recipes.get(i);
                moons++;
                if (r.airless()) bare++;
                agree &= r.airless() == r.life().isNone();
                light &= r.gravity() <= (r.airless() ? 0.5 : 0.85);
            }
        }
        check("about four moons in five are bare (" + bare + " of " + moons + ")", moons > 60 && Math.abs(bare / (double) moons - 0.8) < 0.12);
        check("a moon with air has life and one without has none", agree);
        check("moons are light", light);
    }

    static void asteroids() {
        Galaxy g = Galaxy.generate(42, 300);
        SystemLayout l = g.stars().stream().map(s -> SystemLayout.of(s, List.of())).filter(s -> s.belt().isPresent()).findFirst().orElseThrow();
        int cx = (int) Math.floor(l.sun().x() / 16), cz = (int) Math.floor(l.sun().z() / 16), lumps = 0, blocks = 0;
        boolean inChunk = true, inBelt = true, same = true, sized = true;
        for (int x = cx - 250; x <= cx + 250; x++) for (int z = cz - 250; z <= cz + 250; z++) {
            var in = Asteroids.in(l, x, z);
            same &= in.equals(Asteroids.in(l, x, z));
            if (in.isEmpty()) continue;
            lumps++;
            var a = in.get();
            int n = 0, r = (int) Math.ceil(a.radius()) + 2;
            int[] lo = {99999999, 99999999, 99999999}, hi = {-99999999, -99999999, -99999999};
            for (int bx = a.x() - r; bx <= a.x() + r; bx++) for (int by = a.y() - r; by <= a.y() + r; by++) for (int bz = a.z() - r; bz <= a.z() + r; bz++)
                if (a.fills(bx, by, bz)) {
                    n++;
                    inChunk &= bx >> 4 == x && bz >> 4 == z;
                    int[] at = {bx, by, bz};
                    for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], at[k]); hi[k] = Math.max(hi[k], at[k]); }
                }
            blocks += n;
            for (int k = 0; k < 3; k++) sized &= n > 0 && hi[k] - lo[k] < 13;
            double out = Math.hypot(a.x() - l.sun().x(), a.z() - l.sun().z());
            inBelt &= Math.abs(out - l.belt().get().radius()) < l.belt().get().half() + 12 && Math.abs(a.y()) <= l.belt().get().tall();
        }
        check("a belt has a good many lumps: " + lumps + " of " + blocks + " blocks", lumps > 60 && blocks > lumps * 10);
        check("each is whole in its own chunk", inChunk);
        check("each is in the belt", inBelt);
        check("none is wider than 12 blocks, and none is empty", sized);
        check("and always the same", same);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
