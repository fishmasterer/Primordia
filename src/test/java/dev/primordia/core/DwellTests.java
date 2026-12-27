package dev.primordia.core;

import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.DwellSites.Need;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;

import java.util.List;
import java.util.Map;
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
                List.of(), Stockpile.EMPTY, 0, 0, 0, -1, List.of(), "", 0, 0, false);
        RivalCity city = land.living(Dwelling.UNDERGROUND);
        check("so does a city", land.dwelling() == Dwelling.LAND && List.of(city.mustered(), city.withSpecies(new UUID(6, 6)), city.withTrait(RivalTrait.HERMIT), city.withStock(Stockpile.EMPTY),
                city.grown(3, 20, List.of(), Stockpile.EMPTY), city.withGuards(1, 0, 0, 1), city.withWants(List.of(), "", 1), city.withLastDay(4), city.inRing(4), city.metNow(),
                city.at(9, 20, 9), city.withArmy(null)).stream().allMatch(c -> c.dwelling() == Dwelling.UNDERGROUND));
        check("only land peoples can be built yet", Dwelling.LAND.buildable() && !Dwelling.WATER.buildable() && !Dwelling.UNDERGROUND.buildable() && !Dwelling.AIR.buildable());
    }
}
