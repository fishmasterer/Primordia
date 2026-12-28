package dev.primordia.neoforge.test;

import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.home.HomeFindWork;
import dev.primordia.neoforge.home.HomeFindsWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * In-game checks for home finds (docs/home-finds.md). Finds are wider than a test floor and each test resets every
 * find's state, so each runs in a batch of its own and puts its find down with the test command's placing.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HomeFindGameTests {
    private HomeFindGameTests() {}

    private static ServerPlayer evolved(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        return p;
    }

    private static List<HomeFindsWorld.At> works(HomeFindsWorld.Placed f, HomeFindShapes.Look look) {
        return HomeFindsWorld.works(f).stream().filter(a -> a.work().look() == look).toList();
    }

    /** A bone field's skull is shut until its four ribs are dug; its share is had once per player, and a second player has their own. */
    @GameTest(template = "floor", batch = "home_finds_share", timeoutTicks = 100)
    public static void eachPlayerHasTheirOwnShare(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.BONE_FIELD, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        ServerPlayer one = evolved(helper, 2.5, 2.5), two = evolved(helper, 2.5, 3.5);
        BlockPos skull = works(f, HomeFindShapes.Look.SKULL).get(0).pos();
        List<HomeFindsWorld.At> ribs = works(f, HomeFindShapes.Look.RIB);
        helper.assertTrue(ribs.size() == HomeFinds.RIBS, "A bone field has " + HomeFinds.RIBS + " ribs, not " + ribs.size());

        int parts = Evolution.get(one).unlockedParts().size(), dna = Evolution.get(one).lifetimeDna();
        HomeFindWork.forTestsDig(one, skull);
        helper.assertTrue(Evolution.get(one).unlockedParts().size() == parts, "The skull gives nothing before the ribs are dug");
        for (var r : ribs) HomeFindWork.forTestsDig(one, r.pos());
        helper.assertTrue(Evolution.get(one).lifetimeDna() == dna + HomeFinds.RIBS * HomeFinds.RIB, "Each rib pays " + HomeFinds.RIB);
        for (var r : ribs) helper.assertTrue(!HomeFindsWorld.forTestsOpen(one, r.pos()), "A dug rib shows dug");

        int dnaBefore = Evolution.get(one).lifetimeDna();
        HomeFindWork.forTestsDig(one, skull);
        boolean got = Evolution.get(one).unlockedParts().size() > parts || Evolution.get(one).lifetimeDna() > dnaBefore;
        helper.assertTrue(got, "The skull gives a part, or DNA when there is nothing new");
        helper.assertTrue(!HomeFindsWorld.forTestsOpen(one, skull), "The skull shows dug to the one who dug it");

        int after = Evolution.get(one).lifetimeDna(), partsAfter = Evolution.get(one).unlockedParts().size();
        HomeFindWork.forTestsDig(one, skull);
        for (var r : ribs) HomeFindWork.forTestsDig(one, r.pos());
        helper.assertTrue(Evolution.get(one).lifetimeDna() == after && Evolution.get(one).unlockedParts().size() == partsAfter, "A share is had once");

        helper.assertTrue(HomeFindsWorld.forTestsOpen(two, skull), "A second player still has their own share of the skull");
        for (var r : ribs) helper.assertTrue(HomeFindsWorld.forTestsOpen(two, r.pos()), "A second player still has their own ribs");
        int twoDna = Evolution.get(two).lifetimeDna();
        HomeFindWork.forTestsDig(two, ribs.get(0).pos());
        helper.assertTrue(Evolution.get(two).lifetimeDna() == twoDna + HomeFinds.RIB, "The second player's rib pays them");
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        helper.succeed();
    }

    /** A find's guard that loads with no encounter behind it (the server stopped mid-fight) is not let back in. */
    @GameTest(template = "floor", batch = "home_finds_stray")
    public static void strayGuardsDoNotLoad(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.moveTo(helper.absoluteVec(new Vec3(2.5, 1, 2.5)));
        c.getPersistentData().putString("PrimordiaHomeGuard", "test:bone_field@nowhere#0,0,0");
        helper.getLevel().addFreshEntity(c);
        helper.assertTrue(!c.isAddedToLevel(), "A stray guard is refused");
        CreatureEntity plain = Primordia.CREATURE.get().create(helper.getLevel());
        plain.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
        helper.getLevel().addFreshEntity(plain);
        helper.assertTrue(plain.isAddedToLevel(), "A creature that guards nothing loads as ever");
        plain.discard();
        helper.succeed();
    }

    /** No Nest, Totem, Town Hall or Claim Post is founded within 48 blocks of a find. */
    @GameTest(template = "floor", batch = "home_finds_founding")
    public static void noFoundingNearAFind(GameTestHelper helper) {
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.EMPTY_NEST, at, 0);
        int edge = f.kind().radius + HomeFinds.NO_FOUNDING;
        helper.assertTrue(HomeFindWork.forTestsRefusesFounding(helper.getLevel(), at.east(edge - 4)), "Founding just inside the edge is refused");
        helper.assertTrue(!HomeFindWork.forTestsRefusesFounding(helper.getLevel(), at.east(edge + 8)), "Founding past the edge is let be");
        HomeFindWork.forTestsReset(helper.getLevel().getServer());
        helper.succeed();
    }

    /** A tribe led by {@code chief}, its Totem by the test floor, with food in store. */
    private static dev.primordia.core.tribe.Tribe tribe(GameTestHelper helper, UUID chief, int food) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var t = dev.primordia.core.tribe.Tribe.found(UUID.randomUUID(), chief, "Camp Test Tribe",
                new dev.primordia.core.tribe.Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, Set.of(), dev.primordia.core.progress.StageGoals.Style.KINDRED), food, 0, 0);
        dev.primordia.neoforge.tribe.TribeSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static int tribeBits(GameTestHelper helper, String key, UUID tribe) {
        return dev.primordia.neoforge.home.HomeFindsData.get(helper.getLevel().getServer()).get().find(key).tribe(tribe);
    }

    /**
     * An old camp's band is won over with 20 of the tribe's food, and one outcast joins; the cache is the tribe's once:
     * food from a larder, or a rack from an armoury.
     */
    @GameTest(template = "floor", batch = "home_finds_camp_won", timeoutTicks = 100)
    public static void oldCampWonOverWithFood(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        HomeFindWork.forTestsReset(server);
        dev.primordia.neoforge.home.HomeCamps.forTestsReset();
        ServerPlayer chief = evolved(helper, 2.5, 4.5);
        var t = tribe(helper, chief.getUUID(), 60);
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.OLD_CAMP, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        BlockPos cache = works(f, HomeFindShapes.Look.CACHE).get(0).pos();
        dev.primordia.neoforge.home.HomeCamps.forTestsWake(helper.getLevel(), f, t.id());
        helper.assertTrue(HomeFindWork.forTestsGuards(f.key()).size() == HomeFinds.OUTCAST_COUNT, "Three outcasts sit at the fire");
        dev.primordia.neoforge.home.HomeCamps.forTestsCache(chief, cache);
        var after = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id()).orElseThrow();
        helper.assertTrue(HomeFinds.has(tribeBits(helper, f.key(), t.id()), HomeFinds.SETTLED_BIT | HomeFinds.WON_BIT), "The tribe settled the camp by winning it over");
        helper.assertTrue(after.food() == 60 - HomeFinds.CAMP_GIFT, "The gift cost 20 food, had " + after.food());
        helper.assertTrue(after.population() == 1, "One outcast joined, the tribe has " + after.population());
        helper.assertTrue(HomeFindWork.forTestsEncounter(f.key()).isEmpty(), "The band is gone");

        int food = after.food();
        var racks = dev.primordia.neoforge.home.HomeCamps.freeRacks(server, t.id()).size();
        dev.primordia.neoforge.home.HomeCamps.forTestsCache(chief, cache);
        int food2 = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id()).orElseThrow().food();
        int racks2 = dev.primordia.neoforge.home.HomeCamps.freeRacks(server, t.id()).size();
        helper.assertTrue(food2 > food || racks2 == racks + 1, "The cache gave food or a rack");
        dev.primordia.neoforge.home.HomeCamps.forTestsCache(chief, cache);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id()).orElseThrow().food() == food2
                && dev.primordia.neoforge.home.HomeCamps.freeRacks(server, t.id()).size() == racks2, "The cache is the tribe's once");
        HomeFindWork.forTestsReset(server);
        helper.succeed();
    }

    /** Outcasts struck down to a quarter of their health run instead of dying; when all three have run, the camp is settled. */
    @GameTest(template = "floor", batch = "home_finds_camp_driven", timeoutTicks = 200)
    public static void oldCampDrivenOff(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        HomeFindWork.forTestsReset(server);
        dev.primordia.neoforge.home.HomeCamps.forTestsReset();
        ServerPlayer chief = evolved(helper, 2.5, 4.5);
        var t = tribe(helper, chief.getUUID(), 0);
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.OLD_CAMP, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        dev.primordia.neoforge.home.HomeCamps.forTestsWake(helper.getLevel(), f, t.id());
        List<CreatureEntity> band = HomeFindWork.forTestsGuards(f.key());
        for (CreatureEntity c : band) c.hurt(helper.getLevel().damageSources().playerAttack(chief), 1000f);
        for (CreatureEntity c : band) helper.assertTrue(c.isAlive() && c.getHealth() < c.getMaxHealth() * 0.3f, "Nobody dies at an old camp: they run at a quarter of their health, " + c.getHealth() + "/" + c.getMaxHealth());
        helper.runAfterDelay(120, () -> {
            int bits = tribeBits(helper, f.key(), t.id());
            helper.assertTrue(HomeFinds.has(bits, HomeFinds.SETTLED_BIT) && !HomeFinds.has(bits, HomeFinds.WON_BIT), "Driven off: settled, not won, bits " + bits);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id()).orElseThrow().food() == HomeFinds.SETTLED_FOOD,
                    "Driving them off leaves 15 food");
            HomeFindWork.forTestsReset(server);
            helper.succeed();
        });
    }

    /** A spice wellspring's vent mound: terracotta round a glowing mouth, only where the ground was open. */
    @GameTest(template = "floor", batch = "home_finds_spice")
    public static void spiceVentMound(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        dev.primordia.neoforge.home.SpiceVents.draw(helper.getLevel(), at.getX(), at.getZ());
        int top = helper.getLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - 1;
        helper.assertTrue(helper.getLevel().getBlockState(new BlockPos(at.getX(), top, at.getZ())).is(net.minecraft.world.level.block.Blocks.SHROOMLIGHT),
                "The vent's mouth glows at the top of the mound");
        boolean ring = false;
        for (int y = top - 3; y <= top; y++)
            ring |= helper.getLevel().getBlockState(new BlockPos(at.getX() + 2, y, at.getZ())).is(net.minecraft.world.level.block.Blocks.YELLOW_TERRACOTTA);
        helper.assertTrue(ring, "Terracotta rings the mouth");
        helper.succeed();
    }

    /** A held empty nest is a place its holder may arrive at by Nest travel; one not held is not. */
    @GameTest(template = "floor", batch = "home_finds_nest_travel")
    public static void heldNestIsATravelSpot(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        HomeFindWork.forTestsReset(server);
        ServerPlayer holder = evolved(helper, 2.5, 4.5), other = evolved(helper, 3.5, 4.5);
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.EMPTY_NEST, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        dev.primordia.neoforge.home.HomeFindsData.get(server).update(b -> b.mark(f.key(), holder.getUUID(), HomeFinds.SETTLED_BIT));
        var spot = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), f.centre());
        helper.assertTrue(dev.primordia.neoforge.home.HomeNests.travelSpots(holder).contains(spot), "The holder may travel to the nest");
        helper.assertTrue(!dev.primordia.neoforge.home.HomeNests.travelSpots(other).contains(spot), "Someone who never held it may not");
        HomeFindWork.forTestsReset(server);
        helper.succeed();
    }

    /**
     * A chief lifts a Great Bone from a skull they settled; a blow drops it. Set at the Totem, weapon racks cost 10 less
     * food, and a tribe has only one.
     */
    @GameTest(template = "floor", batch = "home_finds_great_bone")
    public static void greatBoneAtTheTotem(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        HomeFindWork.forTestsReset(server);
        ServerPlayer chief = evolved(helper, 2.5, 4.5);
        var t = tribe(helper, chief.getUUID(), 60);
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.BONE_FIELD, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        BlockPos skull = works(f, HomeFindShapes.Look.SKULL).get(0).pos();
        var rack = dev.primordia.core.tribe.Weapon.values()[0].rack();
        int full = dev.primordia.neoforge.tribe.TribeHuts.food(server, t.id(), rack);
        helper.assertTrue(!dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(chief, skull), "Not before the field is settled");
        dev.primordia.neoforge.home.HomeFindsData.get(server).update(b -> b.mark(f.key(), chief.getUUID(), HomeFinds.SETTLED_BIT));
        helper.assertTrue(dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(chief, skull)
                && dev.primordia.neoforge.home.HomeGreatBone.forTestsCarrying(chief), "The chief lifts the Great Bone");
        dev.primordia.neoforge.home.HomeGreatBone.forTestsDrop(chief);
        helper.assertTrue(!dev.primordia.neoforge.home.HomeGreatBone.forTestsCarrying(chief), "A blow drops it");
        dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(chief, skull);
        dev.primordia.neoforge.home.HomeGreatBone.forTestsSet(chief);
        helper.assertTrue(dev.primordia.neoforge.home.HomeGreatBone.has(server, t.id()), "It stands at the Totem");
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.food(server, t.id(), rack) == full - HomeFinds.GREAT_BONE_RACKS, "Racks cost 10 less food");
        helper.assertTrue(!dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(chief, skull), "One a tribe");
        HomeFindWork.forTestsReset(server);
        helper.succeed();
    }

    /**
     * A town's leader carries a second Great Bone, from another field, to the Hall; only then may the town raise a Bone
     * Arch, which costs nothing, counts as a decoration and is one a town.
     */
    @GameTest(template = "floor", batch = "home_finds_bone_arch", timeoutTicks = 200)
    public static void greatBoneAtTheHallRaisesABoneArch(GameTestHelper helper) {
        var arch = dev.primordia.core.civ.TownBuilding.BONE_ARCH;
        var at = TownLookGameTests.place(helper, 12600); // clean ground, away from the other tests' walls
        var server = at.server();
        HomeFindWork.forTestsReset(server);
        ServerPlayer p = at.leader();
        var data = dev.primordia.neoforge.civ.TownSavedData.get(server);
        var id = at.town().id();
        at.level().setBlockAndUpdate(at.hall(), Primordia.TOWN_HALL.get().defaultBlockState());
        BlockPos plot = at.hall().offset(14, 0, 7), other = at.hall().offset(14, 0, -7);
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), arch, plot).isEmpty(), "No Bone Arch without a Great Bone");

        var one = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.BONE_FIELD, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        BlockPos skull = works(one, HomeFindShapes.Look.SKULL).get(0).pos();
        var finds = dev.primordia.neoforge.home.HomeFindsData.get(server);
        finds.update(b -> b.mark(one.key(), p.getUUID(), HomeFinds.SETTLED_BIT).markTribe(one.key(), id, HomeFinds.GREAT_BONE_BIT));
        dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(p, skull);
        helper.assertTrue(!dev.primordia.neoforge.home.HomeGreatBone.forTestsCarrying(p), "The Totem's bone came from this skull: it has no other");

        var two = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.BONE_FIELD, helper.absolutePos(new BlockPos(2, 1, 2)).east(200), 0);
        finds.update(b -> b.mark(two.key(), p.getUUID(), HomeFinds.SETTLED_BIT));
        dev.primordia.neoforge.home.HomeGreatBone.forTestsLift(p, works(two, HomeFindShapes.Look.SKULL).get(0).pos());
        helper.assertTrue(dev.primordia.neoforge.home.HomeGreatBone.forTestsCarrying(p), "Another field's skull has one");
        helper.assertTrue(dev.primordia.neoforge.home.HomeGreatBone.forTestsUse(p, at.hall()), "Using the Hall sets it there");
        helper.assertTrue(!dev.primordia.neoforge.home.HomeGreatBone.forTestsCarrying(p)
                && dev.primordia.neoforge.home.HomeGreatBone.atHall(server, id), "It lies at the Hall");

        long before = data.ledger(id).amount(dev.primordia.core.sim.Resource.MATERIALS);
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), arch, plot);
        helper.assertTrue(order.isPresent(), "Now the town may raise its Bone Arch");
        helper.assertTrue(data.ledger(id).amount(dev.primordia.core.sim.Resource.MATERIALS) == before, "It costs no materials");
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), arch, other).isEmpty(), "One a town");
        var o = order.get();
        var bp = dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(at.level(), bp, new BlockPos(o.x(), o.y(), o.z()), o.turns());
        for (var c : dev.primordia.neoforge.work.Building.steps(bp, o.turns()))
            if (!c.isAir()) helper.assertTrue(!at.level().getBlockState(dev.primordia.neoforge.work.Building.posOf(o, c)).isAir(), "It stands whole: " + c.id());
        data.putBuilding(id, data.buildings(id).get(0).finished());
        helper.assertTrue(java.util.Arrays.stream(dev.primordia.core.civ.TownEffects.civic(data.buildings(id))).sum() == 1, "It counts as a decoration");
        HomeFindWork.forTestsReset(server);
        TownLookGameTests.done(helper, at); // retires the order too, or a second run in the same world finds it in the way
    }

    /** A World Garden takes one of each mineral from whoever orders it, gives them back if it is called off, and pleases like five decorations. */
    @GameTest(template = "floor", batch = "world_garden", timeoutTicks = 200)
    public static void eightMineralsRaiseAWorldGarden(GameTestHelper helper) {
        var garden = dev.primordia.core.civ.TownBuilding.WORLD_GARDEN;
        var at = TownLookGameTests.place(helper, 12800);
        var server = at.server();
        ServerPlayer p = at.leader();
        p.getAbilities().instabuild = false; // creative pays nothing
        var data = dev.primordia.neoforge.civ.TownSavedData.get(server);
        var id = at.town().id();
        BlockPos plot = at.hall().offset(14, 0, 7), other = at.hall().offset(14, 0, -7);
        var kinds = dev.primordia.core.galaxy.PlanetMinerals.Mineral.values();
        for (int i = 1; i < kinds.length; i++) p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.voyage.Minerals.set(kinds[i]).piece().get(), 1));
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), garden, plot).isEmpty(), "Seven kinds are not enough");
        helper.assertTrue(dev.primordia.neoforge.voyage.Minerals.count(p) == 7, "and none is taken");
        p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.voyage.Minerals.set(kinds[0]).piece().get(), 2));
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), garden, plot);
        helper.assertTrue(order.isPresent() && dev.primordia.neoforge.voyage.Minerals.count(p) == 1, "One of each raises it: " + order + ", " + dev.primordia.neoforge.voyage.Minerals.count(p));
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), garden, other).isEmpty(), "One a town");
        dev.primordia.neoforge.civ.TownBuildings.cancel(p, at.level(), plot, net.minecraft.world.item.ItemStack.EMPTY);
        helper.assertTrue(dev.primordia.neoforge.voyage.Minerals.count(p) == 9 && data.buildings(id).isEmpty(), "Called off, all eight come back: " + dev.primordia.neoforge.voyage.Minerals.count(p));
        var o = dev.primordia.neoforge.civ.TownBuildings.place(p, at.level(), garden, plot).orElseThrow();
        var bp = dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(at.level(), bp, new BlockPos(o.x(), o.y(), o.z()), o.turns());
        for (var c : dev.primordia.neoforge.work.Building.steps(bp, o.turns()))
            if (!c.isAir()) helper.assertTrue(!at.level().getBlockState(dev.primordia.neoforge.work.Building.posOf(o, c)).isAir(), "It stands whole: " + c.id());
        data.putBuilding(id, data.buildings(id).get(0).finished());
        helper.assertTrue(java.util.Arrays.stream(dev.primordia.core.civ.TownEffects.civic(data.buildings(id))).sum() == 5, "It counts as five decorations");
        TownLookGameTests.done(helper, at);
    }

    /** A waystation raised on an old camp the tribe settled starts as a rest stop. */
    @GameTest(template = "floor", batch = "home_finds_rest_stop")
    public static void settledCampMakesARestStop(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        HomeFindWork.forTestsReset(server);
        ServerPlayer chief = evolved(helper, 2.5, 4.5), other = evolved(helper, 3.5, 4.5);
        var f = HomeFindsWorld.placeForTest(helper.getLevel(), HomeFinds.Kind.OLD_CAMP, helper.absolutePos(new BlockPos(2, 1, 2)), 0);
        dev.primordia.neoforge.home.HomeFindsData.get(server).update(b -> b.mark(f.key(), chief.getUUID(), HomeFinds.SETTLED_BIT));
        helper.assertTrue(dev.primordia.neoforge.home.HomeCamps.settledCampAt(helper.getLevel(), f.centre(), List.of(chief.getUUID())), "The settler's camp makes a rest stop");
        helper.assertTrue(!dev.primordia.neoforge.home.HomeCamps.settledCampAt(helper.getLevel(), f.centre(), List.of(other.getUUID())), "Not for someone else");
        helper.assertTrue(!dev.primordia.neoforge.home.HomeCamps.settledCampAt(helper.getLevel(), f.centre().offset(200, 0, 0), List.of(chief.getUUID())), "Not away from the camp");
        HomeFindWork.forTestsReset(server);
        helper.succeed();
    }
}
