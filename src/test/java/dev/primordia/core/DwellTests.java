package dev.primordia.core;

import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.DwellSites.Need;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.dwell.GlowLight;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntBinaryOperator;

/** Dependency-free checks for where creatures and peoples live, and the places found for them. Run with {@code ./gradlew dwellTests}. */
public final class DwellTests {
    private static int passed, failed;

    public static void main(String[] args) {
        names();
        caps();
        seabed();
        rock();
        peoples();
        bodies();
        clocks();
        senses();
        glowLight();
        System.out.println("Dwelling tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    static Elements.Body body(Dwelling born, String... abilities) { return new Elements.Body(born, Set.of(abilities)); }

    /** What a body is born with, and what its parts add: a land creature with gills is at home in both. */
    static void bodies() {
        var land = body(Dwelling.LAND);
        var both = body(Dwelling.LAND, Abilities.GILLS);
        check("a land body lives on land", land.reach().equals(List.of(Dwelling.LAND)) && !land.canStay(Dwelling.WATER));
        check("with gills it lives on land and in the sea", both.reach().equals(List.of(Dwelling.LAND, Dwelling.WATER)));
        check("fins are not gills", !body(Dwelling.LAND, Abilities.SWIM).atHome(Dwelling.WATER));
        check("a sealed body keeps its own air", body(Dwelling.LAND, Abilities.SEALED).atHome(Dwelling.WATER));
        check("night eyes open the caves", body(Dwelling.LAND, Abilities.NIGHT_EYES).atHome(Dwelling.UNDERGROUND) && land.canStay(Dwelling.UNDERGROUND));
        var fish = body(Dwelling.WATER);
        check("a water body lives in the sea alone", fish.reach().equals(List.of(Dwelling.WATER)) && !fish.canStay(Dwelling.UNDERGROUND));
        check("with a lung sac it comes ashore", body(Dwelling.WATER, Abilities.LUNGS).reach().equals(List.of(Dwelling.LAND, Dwelling.WATER)));
        var cave = body(Dwelling.UNDERGROUND);
        check("a cave body lives in caves", cave.reach().equals(List.of(Dwelling.UNDERGROUND)) && cave.canStay(Dwelling.LAND));
        check("with lidded eyes on land too", body(Dwelling.UNDERGROUND, Abilities.LIDDED_EYES).atHome(Dwelling.LAND));
        check("all of them", body(Dwelling.LAND, Abilities.GILLS, Abilities.NIGHT_EYES).reach().size() == 3);
    }

    static void clocks() {
        check("half a minute of breath, two with fins, for ever with gills", body(Dwelling.LAND).breathSeconds(false) == 30
                && body(Dwelling.LAND, Abilities.SWIM).breathSeconds(false) == 120 && body(Dwelling.LAND, Abilities.SWIM, Abilities.GILLS).breathSeconds(false) == 0);
        check("relaxed, twice that", body(Dwelling.LAND).breathSeconds(true) == 60 && body(Dwelling.WATER).wetSeconds(true) == 60 && body(Dwelling.WATER).breathSeconds(true) == 0);
        check("Minecraft's 300 ticks of air are made to last", Elements.breathEvery(15) == 1 && Elements.breathEvery(30) == 2 && Elements.breathEvery(120) == 8 && Elements.breathEvery(240) == 16);
        for (var b : List.of(body(Dwelling.WATER), body(Dwelling.WATER, Abilities.SLIME_SKIN))) {
            double dry = 0;
            int s = 0;
            while (dry < 1 && s < 1000) { dry = Elements.dry(dry, b.wetSeconds(false), Elements.Footing.DRY); s++; }
            check("dry after " + b.wetSeconds(false) + " seconds, not " + s, s == b.wetSeconds(false));
        }
        check("slime skin lasts two minutes", body(Dwelling.WATER, Abilities.SLIME_SKIN).wetSeconds(false) == 120);
        double wet = 1;
        for (int i = 0; i < 3; i++) wet = Elements.dry(wet, 30, Elements.Footing.WATER);
        check("three seconds in water and it is wet through", wet == 0);
        check("rain keeps it as it is", Elements.dry(0.4, 30, Elements.Footing.RAIN) == 0.4);
        check("a body with lungs never dries", body(Dwelling.LAND).wetSeconds(false) == 0 && Elements.dry(0.7, 0, Elements.Footing.DRY) == 0);
    }

    static void senses() {
        var land = body(Dwelling.LAND);
        var cave = body(Dwelling.UNDERGROUND);
        check("under light 4 is dark", land.sense(3, false, false) == Elements.Sense.DARK && land.sense(4, false, false) == Elements.Sense.CLEAR);
        check("a glow near lifts it", land.sense(0, true, false) == Elements.Sense.CLEAR);
        check("eyes for the dark see", body(Dwelling.LAND, Abilities.NIGHT_EYES).sense(0, false, false) == Elements.Sense.CLEAR && cave.sense(0, false, false) == Elements.Sense.CLEAR
                && body(Dwelling.LAND, Abilities.GLOW).sense(0, false, false) == Elements.Sense.CLEAR);
        check("the sun dazzles only eyes born underground", cave.sense(15, false, true) == Elements.Sense.GLARE && land.sense(15, false, true) == Elements.Sense.CLEAR
                && body(Dwelling.UNDERGROUND, Abilities.LIDDED_EYES).sense(15, false, true) == Elements.Sense.CLEAR);
        check("what each hides", Elements.Sense.DARK.hides(7) && !Elements.Sense.DARK.hides(5) && !Elements.Sense.GLARE.hides(11) && Elements.Sense.GLARE.hides(13) && !Elements.Sense.CLEAR.hides(99));
        for (var s : Elements.Sense.values()) check(s + " reads back", Elements.Sense.byId(s.id()) == s);
    }

    /** The drawn light of a glowing body: it agrees with the Dark at 8 blocks, and only what it lights is drawn again. */
    static void glowLight() {
        check("dimmer than a torch, and the Dark ends where it says", GlowLight.at(0) == 11 && GlowLight.at(Elements.GLOW_RANGE) == Elements.DARK_BELOW
                && GlowLight.at(GlowLight.REACH) < 1e-9 && GlowLight.at(100) == 0 && GlowLight.REACH < 13);
        var a = new GlowLight.Spot(8, 8, 8);
        var b = new GlowLight.Spot(12, 8, 8);
        check("two lights don't add up", GlowLight.at(List.of(a, b), 8, 8, 8) == 11 && GlowLight.at(List.of(), 8, 8, 8) == 0);
        check("it moves a whole block at a time", a.follow(new GlowLight.Spot(8.9, 8, 8)) == a && a.follow(new GlowLight.Spot(9, 8, 8)).x() == 9);
        Set<GlowLight.Section> touched = new java.util.HashSet<>();
        GlowLight.touched(new GlowLight.Spot(-3, 70, 21), touched);
        boolean all = true;
        for (int x = -20; x <= 14; x++) for (int y = 53; y <= 87; y++) for (int z = 4; z <= 38; z++)
            if (GlowLight.at(new GlowLight.Spot(-3, 70, 21).distance(x + 0.5, y + 0.5, z + 0.5)) > 0)
                all &= touched.contains(new GlowLight.Section(x >> 4, y >> 4, z >> 4));
        check("every block it lights is drawn again", all);
        Set<GlowLight.Section> middle = new java.util.HashSet<>();
        GlowLight.touched(a, middle);
        check("and not the corners it doesn't reach: " + middle.size(), middle.size() == 19 && !middle.contains(new GlowLight.Section(1, 1, 1)));
    }

    static void names() {
        for (Dwelling d : Dwelling.values()) check(d + " reads back", Dwelling.byId(d.id()) == d);
        check("nothing saved is land, and so is what this version doesn't know", Dwelling.byId("") == Dwelling.LAND && Dwelling.byId("lava") == Dwelling.LAND);
        check("schools live in the water, cave herds under the ground", Dwelling.of(Niche.Context.SURFACE) == Dwelling.WATER
                && Dwelling.of(Niche.Context.WATER) == Dwelling.WATER && Dwelling.of(Niche.Context.CAVE) == Dwelling.UNDERGROUND);
    }

    static void caps() {
        var full = Map.of(Niche.Context.LAND, 9, Niche.Context.WATER, 9);
        check("herds above leave room for those in the caves", SpawnerRules.hasRoom(Niche.Context.CAVE, full, 0, 1, SpawnerRules.Config.DEFAULT)
                && !SpawnerRules.hasRoom(Niche.Context.LAND, full, 0, 1, SpawnerRules.Config.DEFAULT));
        check("caves fill up too", !SpawnerRules.hasRoom(Niche.Context.CAVE, Map.of(Niche.Context.CAVE, 2), 0, 1, SpawnerRules.Config.DEFAULT));
    }

    static CoastRules.Land land(IntBinaryOperator ground) {
        return new CoastRules.Land() {
            @Override public boolean sea(int x, int z) { return ground(x, z) < 63; }
            @Override public int ground(int x, int z) { return ground.applyAsInt(x, z); }
            @Override public int seaLevel() { return 63; }
        };
    }

    static void seabed() {
        check("a flat deep bed takes a camp and a city", DwellSites.seabed(land((x, z) -> 35), 0, 0, Need.CAMP).orElse(0) == 35
                && DwellSites.seabed(land((x, z) -> 35), 0, 0, Need.city(43)).orElse(0) == 35);
        check("a camp's bay is too shallow for a city", DwellSites.seabed(land((x, z) -> 48), 0, 0, Need.CAMP).isPresent()
                && DwellSites.seabed(land((x, z) -> 48), 0, 0, Need.city(43)).isEmpty());
        check("not on land, in the shallows or in the deepest dark", DwellSites.seabed(land((x, z) -> 70), 0, 0, Need.CAMP).isEmpty()
                && DwellSites.seabed(land((x, z) -> 58), 0, 0, Need.CAMP).isEmpty() && DwellSites.seabed(land((x, z) -> 5), 0, 0, Need.CAMP).isEmpty());
        check("not where the shore begins under its edge", DwellSites.seabed(land((x, z) -> x > 12 ? 64 : 40), 0, 0, Need.CAMP).isEmpty());
        check("not on a steep slope", DwellSites.seabed(land((x, z) -> 30 + Math.floorDiv(x, 2)), 0, 0, Need.CAMP).isEmpty());
        check("a gentle slope gives its middle height", DwellSites.seabed(land((x, z) -> 35 + Math.floorDiv(x, 6)), 0, 0, Need.CAMP).orElse(0) == 35);
    }

    static void rock() {
        var hills = land((x, z) -> 80);
        DwellSites.Rock solid = (x, y, z) -> true;
        int highest = 80 - DwellSites.ROOF - Need.CAMP.room();
        check("solid rock is dug out as near the top as its roof allows", DwellSites.inRock(hills, solid, 0, 0, -44, Need.CAMP).orElse(0) == highest);
        DwellSites.Rock cavern = (x, y, z) -> y < 10 || y > 30;
        int y = DwellSites.inRock(hills, cavern, 0, 0, -44, Need.CAMP).orElse(-99);
        check("a great cavern is taken before solid rock: " + y, y >= 9 && y <= 30);
        check("no roof over it, no place", DwellSites.inRock(land((x, z) -> -30), solid, 0, 0, -44, Need.CAMP).isEmpty()
                && DwellSites.inRock(land((x, z) -> x > 12 ? -40 : 80), solid, 0, 0, -44, Need.CAMP).isEmpty());
        check("under the sea its roof is the bed", DwellSites.inRock(land((x, z) -> 30), solid, 0, 0, -44, Need.CAMP).orElse(0) == 30 - DwellSites.ROOF - Need.CAMP.room());
    }

    static void peoples() {
        RivalTribe free = RivalTribe.free(new UUID(1, 1), "Reef", 5, new UUID(2, 2), Diet.OMNIVORE, 0, new Tribe.Totem("minecraft:overworld", 0, RivalTribe.UNPLACED, 0), 5);
        check("a tribe is of the land unless it says so", free.dwelling() == Dwelling.LAND);
        RivalTribe sea = free.living(Dwelling.WATER);
        check("it stays at home in the water through every change", List.of(sea.adoptedBy(new UUID(3, 3), 1, 8), sea.movedTo(5, 5), sea.placedAt(30), sea.dusk(), sea.gather(3),
                sea.withMembers(2), sea.freeTotemLost()).stream().allMatch(r -> r.dwelling() == Dwelling.WATER));
        check("a camp that stands doesn't change its dwelling", free.placedAt(64).living(Dwelling.WATER).dwelling() == Dwelling.LAND);
        RivalCity land = new RivalCity(new UUID(4, 4), "Deep", new UUID(5, 5), 0, RivalTrait.BUILDER, "minecraft:overworld", 0, RivalCity.UNPLACED, 0, 2, 2, 12,
                List.of(), Stockpile.EMPTY, 0, -1, List.of(), "", 0, 0, false);
        RivalCity city = land.living(Dwelling.UNDERGROUND);
        check("so does a city", land.dwelling() == Dwelling.LAND && List.of(city.mustered(), city.withSpecies(new UUID(6, 6)), city.withTrait(RivalTrait.HERMIT), city.withStock(Stockpile.EMPTY),
                city.grown(3, 20, List.of(), Stockpile.EMPTY), city.withGuardBonus(1), city.beaten(1), city.withHurt(1, 2, 1), city.withWants(List.of(), "", 1), city.withLastDay(4), city.inRing(4), city.metNow(),
                city.at(9, 20, 9), city.withArmy(null)).stream().allMatch(c -> c.dwelling() == Dwelling.UNDERGROUND));
        check("only land peoples can be built yet", Dwelling.LAND.buildable() && !Dwelling.WATER.buildable() && !Dwelling.UNDERGROUND.buildable() && !Dwelling.AIR.buildable());
    }
}
