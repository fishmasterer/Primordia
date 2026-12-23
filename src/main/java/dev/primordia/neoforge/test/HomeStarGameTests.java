package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.HomeStar;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.TerraRules.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyDesk;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.Terraform;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import dev.primordia.core.galaxy.TestPlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Room for newcomers at the home star ({@link HomeStar}), in The End: of the home star's planets, the one a game test server has. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HomeStarGameTests {
    private HomeStarGameTests() {}

    private static final String END = "primordia:the_end", HUSH = "primordia:hush", SCALD = "primordia:scald";
    private static final Set<String> PLANETS = Set.of(HUSH, "primordia:selke", END);
    /** High over the ground, so nothing there is touched. */
    private static final BlockPos AT = new BlockPos(-712, 200, 712);

    private static FoodWeb.Census oneRow(int cows) {
        Map<FoodWeb.Size, List<FoodWeb.Count>> plants = new java.util.EnumMap<>(FoodWeb.Size.class);
        for (FoodWeb.Size s : FoodWeb.Size.values()) plants.put(s, List.of(new FoodWeb.Count(s.name(), s.name(), FoodWeb.GROWING)));
        return new FoodWeb.Census(plants, List.of(new FoodWeb.Count("minecraft:cow", "Cow", cows), new FoodWeb.Count("minecraft:sheep", "Sheep", FoodWeb.HERD)),
                List.of(new FoodWeb.Count("minecraft:wolf", "Wolf", FoodWeb.HERD)), 0, 0);
    }

    private static boolean breaks(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), p)).isCanceled();
    }

    /**
     * The first town in space has filled a planet of the home star. A later one still founds its colony there, both work, and neither can take
     * the planet's level from the other. At another star the first town's colony keeps the later one out, as before.
     */
    @GameTest(template = "floor", batch = "home_star_room", timeoutTicks = 200, skyAccess = true)
    public static void aLaterTownHasRoomBesideTheFirst(GameTestHelper helper) {
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        ServerLevel end = server.getLevel(Level.END);
        PlanetRecipe elsewhere = TestPlanets.moon(new PlanetId("gametest-newcomers", 0), 61);
        String moon = elsewhere.id().dimension();
        ServerLevel far = RuntimePlanets.make(server, elsewhere);
        ServerPlayer q = TestPlayers.mock(helper);
        Town first = new Town(UUID.randomUUID(), q.getUUID(), "Firstcome", new Town.Hall(r.town.hall().dim(), r.town.hall().x() + 400, r.town.hall().y(), r.town.hall().z()), TownStyle.MARTIAL, 1, 0);
        TownSavedData.get(server).put(first);
        Voyage.Data d = Voyage.Data.get(server);
        BlockPos theirDevice = AT.offset(110, 0, 0), ourDevice = AT.offset(-6, 0, 0);
        BlockState air = Blocks.AIR.defaultBlockState();
        try {
            Climates.forTestsForget(server, END);
            Outpost theirs = Outpost.found(first.id(), END, "minecraft:the_end", AT.getX() + 100, AT.getY(), AT.getZ(), 0);
            d.putOutpost(theirs);
            d.putOutpost(Outpost.found(first.id(), moon, moon, 900, 100, 900, 0));
            r.flyTo(end, AT.above(8));

            helper.assertTrue(Outposts.found(r.p, end, AT.offset(10, 0, 0)).equals(Optional.of(ColonyRules.Refusal.TOWN_TOO_CLOSE)), "Not within 96 blocks of theirs");
            helper.assertTrue(Outposts.found(r.p, end, AT).isEmpty(), "The first town's colony doesn't fill the planet for the next");
            helper.assertTrue(Outposts.found(r.p, end, AT.offset(-300, 0, 0)).equals(Optional.of(ColonyRules.Refusal.TOWN_FULL)), "One each while it is Barren");
            helper.assertTrue(Outposts.found(r.p, far, new BlockPos(0, 200, 0)).equals(Optional.of(ColonyRules.Refusal.FULL)), "At another star it is first come, first served");
            Outpost ours = Outposts.here(r.p, end).orElseThrow();
            helper.assertTrue(Climates.forTestsAwake(server, theirs) && Climates.forTestsAwake(server, ours), "Both work");

            // The devices: each town takes away its own.
            end.setBlockAndUpdate(theirDevice, Terraform.HEATER.get().defaultBlockState());
            end.setBlockAndUpdate(ourDevice, Terraform.HEATER.get().defaultBlockState());
            q.teleportTo(end, theirDevice.getX(), theirDevice.getY() + 1, theirDevice.getZ(), 0, 0);
            helper.assertTrue(Terraform.placed(q, end, theirDevice, Climate.Device.HEATER) && Terraform.placed(r.p, end, ourDevice, Climate.Device.HEATER), "Both join the planet");
            helper.assertTrue(!breaks(r.p, end, theirDevice) && breaks(r.p, end, ourDevice), "We break ours and not theirs");
            helper.assertTrue(breaks(q, end, theirDevice) && !breaks(q, end, ourDevice), "And they theirs and not ours");

            // The herd the level stands on stays, whoever's beam it is; one to spare may go.
            Climates.forTestsSet(server, END, 50, 50, 0);
            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD));
            helper.assertTrue(Climates.stage(server, END) == Stage.SHELTERED, "One row holds the first level");
            Cow cow = EntityType.COW.create(end);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.moveTo(r.ship.getX(), r.ship.getY() - 5, r.ship.getZ(), 0, 0);
            end.addFreshEntity(cow);
            r.made.add(cow);
            helper.assertTrue(Climates.forTestsHoldsLevel(r.p, cow) && Climates.forTestsHoldsLevel(q, cow), "The last cow the row needs stays");
            helper.assertTrue(Specimens.mayLift(r.p, r.ship, cow) && Specimens.forTestsUnder(r.p, r.ship) == null, "So the beam finds nothing to take");
            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD + 1));
            helper.assertTrue(Specimens.forTestsUnder(r.p, r.ship) == cow, "With a cow to spare it may go");

            // Hunting it by hand empties the row, and the shared planet holds all the same.
            Climates.forTestsCensus(server, ours, oneRow(0));
            for (int i = 0; i < 20; i++) Climates.forTestsDawn(server, END, true);
            helper.assertTrue(Climates.stage(server, END) == Stage.SHELTERED && Climates.climate(server, END).air() == 50 && Climates.climate(server, END).unfilled() == 0,
                    "A planet towns share never slips: " + Climates.climate(server, END));
            helper.assertTrue(ColonyDesk.screen(server, ours).getBoolean("Steady") && !ColonyDesk.screen(server, ours).getBoolean("Slipping"), "And the Outpost block says so");

            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD));
            Outposts.forTestsForget(server, first.id());
            helper.assertTrue(Specimens.forTestsUnder(r.p, r.ship) == cow, "Alone on a planet, a town does as it likes with it");
            Climates.forTestsCensus(server, ours, oneRow(0));
            for (int i = 0; i < 3; i++) Climates.forTestsDawn(server, END, true);
            helper.assertTrue(Climates.climate(server, END).air() == 50, "Three dawns' grace, counted from when it was left alone");
            for (int i = 0; i < 17; i++) Climates.forTestsDawn(server, END, true);
            helper.assertTrue(Climates.stage(server, END) == Stage.BARREN, "And it slips like any other: " + Climates.climate(server, END));
            helper.succeed();
        } finally {
            end.setBlockAndUpdate(theirDevice, air);
            end.setBlockAndUpdate(ourDevice, air);
            Outposts.forTestsForget(server, first.id());
            Outposts.forTestsForget(server, r.town.id());
            end.setBlockAndUpdate(AT, air);
            Climates.forTestsForget(server, END);
            RuntimePlanets.drop(server, elsewhere.id());
            TownSavedData.get(server).remove(first.id());
            q.teleportTo(helper.getLevel(), r.p.getX(), 100, r.p.getZ(), 0, 0);
            r.cleanUp();
        }
    }

    /** The town's jobs always include one a first drive can do, on an old board too, and what it pays buys a Far drive's parts. */
    @GameTest(template = "floor", batch = "home_star_jobs", timeoutTicks = 200, skyAccess = true)
    public static void theFirstDriveAlwaysHasWorkThatPaysItsWayOut(GameTestHelper helper) {
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        UUID town = r.town.id();
        try {
            EmpireJob begun = new EmpireJob(EmpireJob.Kind.CORSAIRS, "near", 3, 24, 6).counted(2);
            Jobs.forTestsPut(server, town, Jobs.TOWN, List.of(begun, new EmpireJob(EmpireJob.Kind.DELIVER, "skyanise", 8, 32, 5), new EmpireJob(EmpireJob.Kind.SURVEY, SCALD, 2, 24, 6)));
            var open = Jobs.forTestsOpen(server, town, Jobs.TOWN);
            helper.assertTrue(open.size() == EmpireJob.OPEN && open.contains(begun) && near(open) >= 0, "A board from an older save makes room for one, and keeps what was begun: " + open);
            int delivered = 0;
            for (int i = 0; i < 40 && delivered < 5; i++) {
                open = Jobs.forTestsOpen(server, town, Jobs.TOWN);
                int at = near(open);
                helper.assertTrue(open.size() == EmpireJob.OPEN && at >= 0, "Always one: " + open);
                EmpireJob j = open.get(at);
                helper.assertTrue(j.pay() >= HomeStar.JOB_PAY, "It pays: " + j);
                if (j.kind() != EmpireJob.Kind.DELIVER) { // a survey needs its planet: draw again
                    Jobs.forTestsPut(server, town, Jobs.TOWN, List.of());
                    continue;
                }
                r.p.getInventory().add(new ItemStack(Empires.item(Spice.byId(j.target()).orElseThrow()), j.need()));
                int had = Money.balance(r.p);
                helper.assertTrue(Empires.act(r.p, Jobs.TOWN, "job", String.valueOf(at), false) && Money.balance(r.p) == had + j.pay(), "Handed in at home");
                delivered++;
            }
            helper.assertTrue(delivered == 5, "Spice is always wanted: " + delivered);

            // With all the home star's life surveyed, spice is still there to bring.
            helper.assertTrue(Jobs.forTestsSurveyHome(r.p) > 0, "There was life to survey");
            for (int i = 0; i < 12; i++) {
                Jobs.forTestsPut(server, town, Jobs.TOWN, List.of());
                open = Jobs.forTestsOpen(server, town, Jobs.TOWN);
                helper.assertTrue(near(open) >= 0 && open.get(near(open)).kind() == EmpireJob.Kind.DELIVER, "Always a delivery: " + open);
            }

            r.p.getInventory().clearContent();
            int had = Money.balance(r.p);
            helper.assertTrue(!Empires.act(r.p, SCALD, "drive_parts", "", false) && Money.balance(r.p) == had, "Only the home star's posts sell them");
            helper.assertTrue(Empires.screen(r.p, HUSH).getCompound("Yard").contains("DriveParts") && !Empires.screen(r.p, SCALD).getCompound("Yard").contains("DriveParts"), "And show them");
            Side post = Empire.side(Empires.postEmpire(server, HUSH).orElseThrow());
            var before = Relations.get(server, Side.town(town), post);
            Relations.restore(server, Side.town(town), post, new Relation(before.meter(), Stance.WAR, 0, 0, 0));
            helper.assertTrue(!Empires.act(r.p, HUSH, "drive_parts", "", false) && Money.balance(r.p) == had, "Not to an enemy");
            Relations.restore(server, Side.town(town), post, before);
            helper.assertTrue(Empires.act(r.p, HUSH, "drive_parts", "", false) && Money.balance(r.p) == had - HomeStar.FAR_DRIVE_PARTS, "Five jobs are enough");
            helper.assertTrue(r.p.getInventory().countItem(Items.ENDER_PEARL) == 4 && r.p.getInventory().countItem(Items.DIAMOND) == 2, "The drive's own cost, item by item");
            Money.earn(r.p, HomeStar.FAR_DRIVE_PARTS, "test");
            helper.assertTrue(!Empires.act(r.p, HUSH, "drive_parts", "", false) && r.p.getInventory().countItem(Items.DIAMOND) == 2
                    && !Empires.screen(r.p, HUSH).getCompound("Yard").contains("DriveParts"), "Once for each pilot, ever");
            helper.succeed();
        } finally {
            r.p.getInventory().clearContent();
            if (Money.balance(r.p) > 0) Money.pay(r.p, Money.balance(r.p), "test");
            r.cleanUp();
        }
    }

    private static int near(List<EmpireJob> open) {
        for (int i = 0; i < open.size(); i++) if (HomeStar.near(open.get(i), PLANETS)) return i;
        return -1;
    }
}
