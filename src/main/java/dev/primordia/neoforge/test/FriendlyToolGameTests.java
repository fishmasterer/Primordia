package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.FriendlyTools;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.CreatureTools;
import dev.primordia.neoforge.voyage.Embassies;
import dev.primordia.neoforge.voyage.Sicknesses;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.people.PeopleTools;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The ship tools for people and creatures: cheer rays, fireworks, crop circles, mind wipes, the Enlarger and the Species ender. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FriendlyToolGameTests {
    private FriendlyToolGameTests() {}

    /** Over an empire's city: cheer comes out as far as the cap, a fright is felt and forgotten, and rings draw a crowd that runs. */
    @GameTest(template = "floor", batch = "friendly_tools", timeoutTicks = 60000)
    public static void anEmpiresCityIsCheeredAndForgets(GameTestHelper helper) {
        var v = new StarWarGameTests.War(helper, 4, ShipToolsGameTests.dart(ShipPart.GRAND_CHEER_RAY, ShipPart.FIREWORKS, ShipPart.MIND_WIPE));
        try {
            v.stand(0, Stance.NEUTRAL);
            var r = v.r;
            r.flyTo(v.level, new BlockPos(0, 200, 0));
            PlanetPeoples.forTestsTick(v.server);
            r.energy(300);
            r.press(r.p, ShipPart.GRAND_CHEER_RAY, false);
            helper.assertTrue(r.energy() == 300, "Nobody near: nothing is spent: " + r.energy());
            v.over(0);
            r.energy(300);
            r.press(r.p, ShipPart.GRAND_CHEER_RAY, false);
            helper.assertTrue(r.energy() < 300 && cheered(v) == FriendlyTools.cheer(ShipPart.GRAND_CHEER_RAY), "The empire likes the town more: " + cheered(v));
            r.press(r.p, ShipPart.FIREWORKS, false);
            helper.assertTrue(cheered(v) == 15, "Fireworks add to the same: " + cheered(v));
            r.energy(300);
            r.press(r.p, ShipPart.GRAND_CHEER_RAY, false);
            r.energy(300);
            r.press(r.p, ShipPart.GRAND_CHEER_RAY, false);
            helper.assertTrue(cheered(v) == 27 && r.energy() == 300, "Twice a day each, and a third spends nothing: " + cheered(v) + " " + r.energy());
            for (int i = 0; i < 3; i++) {
                PeopleTools.forTestsNewDay(v.server);
                r.energy(300);
                r.press(r.p, ShipPart.GRAND_CHEER_RAY, false);
            }
            helper.assertTrue(cheered(v) == 50, "As far as one cap: " + cheered(v));
            helper.assertTrue(!v.city(0).remembers(Side.town(r.town.id()).key(), PeopleMemory.PANICKED), "It frightens nobody");

            PlanetCities.toolUsed(r.ship); // at 50 blocks up, over the city
            helper.assertTrue(remembers(v, EmpireDeeds.CITY_PANICKED), "Another tool over it is a fright its empire hears of");
            r.energy(300);
            r.press(r.p, ShipPart.MIND_WIPE, false);
            helper.assertTrue(!remembers(v, EmpireDeeds.CITY_PANICKED) && !v.city(0).remembers(Side.town(r.town.id()).key(), PeopleMemory.PANICKED), "Forgotten");
            helper.assertTrue(cheered(v) == 50, "The cheer isn't");
            int left = r.energy();
            r.press(r.p, ShipPart.MIND_WIPE, false);
            helper.assertTrue(r.energy() == left, "With nothing to forget nothing is spent");

            // An Embassy stands outside the wall, not across the world; it is there after a restart and closes when it is taken up.
            var c = v.city(0);
            BlockPos far = new BlockPos(c.x() + 300, c.y() + 1, c.z()), by = new BlockPos(c.x() + CityRules.held(c) + 8, c.y() + 20, c.z());
            helper.assertTrue(Embassies.forTestsRefusal(r.p, far).endsWith("where") && Embassies.forTestsRefusal(r.p, by).isEmpty(), "By their city only: " + Embassies.forTestsRefusal(r.p, by));
            Embassies.forTestsPut(r.p, by);
            helper.assertTrue(Embassies.forTestsOpen(v.server, r.town.id(), v.empire) && Embassies.forTestsRefusal(r.p, by.above()).endsWith("have"), "Open, and one is enough");
            Standing.forTestsDawn(v.server);
            helper.assertTrue(remembers(v, EmpireDeeds.EMBASSY), "It warms them each dawn");
            v.level.removeBlock(by, false);
            helper.assertTrue(!Embassies.forTestsOpen(v.server, r.town.id(), v.empire), "Taken up, it is closed");

            helper.assertTrue(PeopleTools.circle(r.p, r.ship) && PeopleTools.forTestsRings() == 1, "Rings are drawn");
            helper.assertTrue(PlanetCities.forTestsGreet(v.level, 0, r.ship) == CityRules.Welcome.CROWD, "And no harm is done");
        } finally {
            v.end(2);
        }
        helper.succeed();
    }

    private static double cheered(StarWarGameTests.War w) {
        var m = Standing.forTestsMemories(w.server, w.r.town.id(), w.empire).get(EmpireDeeds.CHEERED);
        return m == null ? 0 : m.value();
    }

    private static boolean remembers(StarWarGameTests.War w, String kind) {
        return Standing.forTestsMemories(w.server, w.r.town.id(), w.empire).containsKey(kind);
    }

    /** One giant to a world, and a species ended for good; neither for a tame creature. */
    @GameTest(template = "floor", batch = "creature_tools", timeoutTicks = 200, skyAccess = true)
    public static void aCreatureIsEnlargedAndASpeciesEnded(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.ENLARGER, ShipPart.SPECIES_ENDER));
        SpaceJobGameTests.onPlanet(helper, r, "creature-tools", (level, planet) -> {
            CreatureEntity a = SpaceJobGameTests.wildOne(level, planet, r, 0), b = SpaceJobGameTests.wildOne(level, planet, r, 1), c = SpaceJobGameTests.wildOne(level, planet, r, 1);
            for (CreatureEntity e : java.util.List.of(a, b, c)) e.setNoAi(true);
            place(r, a, 0);
            place(r, b, 5);
            place(r, c, 10);
            float was = a.getMaxHealth();
            use(r, a, ShipPart.ENLARGER);
            helper.assertTrue(a.isGiant() && a.getMaxHealth() > was, "It is a giant");
            use(r, b, ShipPart.ENLARGER);
            helper.assertTrue(!b.isGiant() && r.energy() == 300, "One a world at a time: " + b.isGiant() + r.energy());
            a.hurt(r.p.damageSources().playerAttack(r.p), 100000);
            use(r, b, ShipPart.ENLARGER);
            helper.assertTrue(!b.isGiant(), "And one a day");
            String species = b.genome().orElseThrow().id().toString();
            CreatureTools.forTestsSetDown(level.getServer(), planet, species, java.util.UUID.randomUUID());
            use(r, b, ShipPart.SPECIES_ENDER);
            helper.assertTrue(!b.isRemoved() && r.energy() == 300, "Not a species another town set down there");
            CreatureTools.forTestsSetDown(level.getServer(), planet, species, null);
            CreatureTools.forTestsSetDown(level.getServer(), planet, species, r.town.id());
            use(r, b, ShipPart.SPECIES_ENDER);
            CreatureTools.forTestsSetDown(level.getServer(), planet, species, null);
            helper.assertTrue(b.isRemoved() && c.isRemoved(), "Every one of them there is gone");
            helper.assertTrue(Sicknesses.gone(level.getServer(), planet, species), "For good");
            CreatureTools.forTestsForget(level.getServer(), planet);
            helper.succeed();
        });
    }

    /** A new species made out of one that was met, or out of nothing: checked by the server, free, and five go to the hold. */
    @GameTest(template = "floor", batch = "species_tools", timeoutTicks = 200, skyAccess = true)
    public static void aSpeciesIsMadeAboard(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.SPECIES_SHAPER, ShipPart.SPECIES_MAKER));
        SpaceJobGameTests.onPlanet(helper, r, "species-tools", (level, planet) -> {
            CreatureEntity a = SpaceJobGameTests.wildOne(level, planet, r, 0);
            a.setNoAi(true);
            place(r, a, 0);
            var was = a.genome().orElseThrow();
            var wanted = renamed(was, "Newling");
            use(r, a, ShipPart.SPECIES_SHAPER);
            helper.assertTrue(!CreatureTools.make(r.p, r.ship, wanted), "Not of a species never met");
            dev.primordia.neoforge.data.Journals.met(r.p, was.id().toString(), was.name());
            use(r, a, ShipPart.SPECIES_SHAPER);
            helper.assertTrue(r.energy() == 300, "Opening the editor costs nothing");
            int dna = dev.primordia.neoforge.data.Evolution.get(r.p).dna();
            var larger = new dev.primordia.core.genome.Genome(was.format(), was.id(), "Hulk", was.author(), was.segments(), was.spineLength() + 5, was.parts(), was.paint(), 1, 0, was.build());
            helper.assertTrue(!CreatureTools.make(r.p, r.ship, larger), "Not larger than the wild one and the limits");
            helper.assertTrue(CreatureTools.make(r.p, r.ship, wanted), "It is made");
            var aboard = dev.primordia.neoforge.voyage.Specimens.aboard(r.ship);
            helper.assertTrue(!aboard.isEmpty() && aboard.size() <= dev.primordia.core.voyage.SpeciesMaking.MADE && aboard.stream().allMatch(s -> s.name().equals("Newling")), "In the hold: " + aboard.size());
            helper.assertTrue(r.energy() < 300 && dev.primordia.neoforge.data.Evolution.get(r.p).dna() == dna, "For energy, not DNA");
            helper.assertTrue(!CreatureTools.make(r.p, r.ship, wanted) && dev.primordia.neoforge.voyage.Specimens.aboard(r.ship).size() == aboard.size(), "Once a use");
            helper.assertTrue(a.genome().orElseThrow().equals(was), "The one it came from is as it was");
            for (var s : aboard) dev.primordia.neoforge.voyage.Specimens.forTestsForget(r.ship, s.id());
            use(r, a, ShipPart.SPECIES_MAKER);
            var bare = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(r.p.getUUID());
            var parts = new java.util.ArrayList<>(bare.parts());
            parts.add(new dev.primordia.core.genome.PartPlacement("primordia:no_such_part", 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false));
            var locked = new dev.primordia.core.genome.Genome(bare.format(), bare.id(), "Locked", bare.author(), bare.segments(), bare.spineLength(), parts, bare.paint(), 1, 0, bare.build());
            helper.assertTrue(!CreatureTools.make(r.p, r.ship, locked), "No part that isn't found");
            helper.assertTrue(CreatureTools.make(r.p, r.ship, renamed(bare, "Firstling")), "And one from nothing");
            helper.succeed();
        });
    }

    private static dev.primordia.core.genome.Genome renamed(dev.primordia.core.genome.Genome g, String name) {
        return new dev.primordia.core.genome.Genome(g.format(), g.id(), name, g.author(), g.segments(), g.spineLength(), g.parts(), g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    private static void place(ShipToolsGameTests.Rig r, CreatureEntity e, int side) {
        e.setNoGravity(true);
        e.moveTo(r.ship.getX() - 5 + side, r.ship.getY() + 4, r.ship.getZ() + 14, 0, 0);
    }

    private static void use(ShipToolsGameTests.Rig r, CreatureEntity at, ShipPart part) {
        r.energy(300);
        r.look(r.p, at);
        r.press(r.p, part, false);
    }
}
