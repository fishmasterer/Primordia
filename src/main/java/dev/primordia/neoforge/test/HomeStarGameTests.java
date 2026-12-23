package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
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
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.Terraform;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Room for newcomers at the home star ({@link HomeStar}), on Hush itself: only the story planets are the home star's. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HomeStarGameTests {
    private HomeStarGameTests() {}

    private static final String HUSH = "primordia:hush", SCALD = "primordia:scald";
    private static final Set<String> PLANETS = Set.of(HUSH, "primordia:selke", "minecraft:the_end", "primordia:the_end");
    /** High over the ground, so nothing there is touched. */
    private static final BlockPos AT = new BlockPos(-712, 200, 712);

    private static ServerLevel level(MinecraftServer server, String id) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)));
    }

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
     * The first town in space has filled Hush. A later one still founds its colony there, both work, and neither can take
     * the planet's level from the other. At another star the first town's colony keeps the later one out, as before.
     */
    @GameTest(template = "floor", batch = "home_star_room", timeoutTicks = 200, skyAccess = true)
    public static void aLaterTownHasRoomBesideTheFirst(GameTestHelper helper) {
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        ServerLevel hush = level(server, HUSH);
        ServerPlayer q = TestPlayers.mock(helper);
        Town first = new Town(UUID.randomUUID(), q.getUUID(), "Firstcome", new Town.Hall(r.town.hall().dim(), r.town.hall().x() + 400, r.town.hall().y(), r.town.hall().z()), TownStyle.MARTIAL, 1, 0);
        TownSavedData.get(server).put(first);
        Voyage.Data d = Voyage.Data.get(server);
        BlockPos theirDevice = AT.offset(110, 0, 0), ourDevice = AT.offset(-6, 0, 0);
        BlockState air = Blocks.AIR.defaultBlockState();
        try {
            Climates.forTestsForget(server, HUSH);
            Outpost theirs = Outpost.found(first.id(), HUSH, HUSH, AT.getX() + 100, AT.getY(), AT.getZ(), 0);
            d.putOutpost(theirs);
            d.putOutpost(Outpost.found(first.id(), SCALD, SCALD, 900, 100, 900, 0));
            r.flyTo(hush, AT.above(8));

            helper.assertTrue(Outposts.found(r.p, hush, AT.offset(10, 0, 0)).equals(Optional.of(ColonyRules.Refusal.TOWN_TOO_CLOSE)), "Not within 96 blocks of theirs");
            helper.assertTrue(Outposts.found(r.p, hush, AT).isEmpty(), "The first town's colony doesn't fill Hush for the next");
            helper.assertTrue(Outposts.found(r.p, hush, AT.offset(-300, 0, 0)).equals(Optional.of(ColonyRules.Refusal.TOWN_FULL)), "One each while it is Barren");
            helper.assertTrue(Outposts.found(r.p, level(server, SCALD), new BlockPos(0, 200, 0)).equals(Optional.of(ColonyRules.Refusal.FULL)), "At another star it is first come, first served");
            Outpost ours = Outposts.here(r.p, hush).orElseThrow();
            helper.assertTrue(Climates.forTestsAwake(server, theirs) && Climates.forTestsAwake(server, ours), "Both work");

            // The devices: each town takes away its own.
            hush.setBlockAndUpdate(theirDevice, Terraform.HEATER.get().defaultBlockState());
            hush.setBlockAndUpdate(ourDevice, Terraform.HEATER.get().defaultBlockState());
            helper.assertTrue(Terraform.placed(q, hush, theirDevice, Climate.Device.HEATER) || q.level() != hush, "Theirs joins the planet");
            q.teleportTo(hush, theirDevice.getX(), theirDevice.getY() + 1, theirDevice.getZ(), 0, 0);
            helper.assertTrue(Terraform.placed(q, hush, theirDevice, Climate.Device.HEATER) && Terraform.placed(r.p, hush, ourDevice, Climate.Device.HEATER), "Both join the planet");
            helper.assertTrue(!breaks(r.p, hush, theirDevice) && breaks(r.p, hush, ourDevice), "We break ours and not theirs");
            helper.assertTrue(breaks(q, hush, theirDevice) && !breaks(q, hush, ourDevice), "And they theirs and not ours");

            // The herd the level stands on stays, whoever's beam it is; one to spare may go.
            Climates.forTestsSet(server, HUSH, 50, 50, 0);
            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD));
            helper.assertTrue(Climates.stage(server, HUSH) == Stage.SHELTERED, "One row holds the first level");
            Cow cow = EntityType.COW.create(hush);
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.moveTo(r.ship.getX(), r.ship.getY() - 5, r.ship.getZ(), 0, 0);
            hush.addFreshEntity(cow);
            r.made.add(cow);
            helper.assertTrue(Climates.forTestsHoldsLevel(r.p, cow) && Climates.forTestsHoldsLevel(q, cow), "The last cow the row needs stays");
            helper.assertTrue(Specimens.mayLift(r.p, r.ship, cow) && Specimens.forTestsUnder(r.p, r.ship) == null, "So the beam finds nothing to take");
            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD + 1));
            helper.assertTrue(Specimens.forTestsUnder(r.p, r.ship) == cow, "With a cow to spare it may go");
            Climates.forTestsCensus(server, ours, oneRow(FoodWeb.HERD));
            Outposts.forTestsForget(server, first.id());
            helper.assertTrue(Specimens.forTestsUnder(r.p, r.ship) == cow, "Alone on a planet, a town does as it likes with it");
            helper.succeed();
        } finally {
            hush.setBlockAndUpdate(theirDevice, air);
            hush.setBlockAndUpdate(ourDevice, air);
            Outposts.forTestsForget(server, first.id());
            Outposts.forTestsForget(server, r.town.id());
            hush.setBlockAndUpdate(AT, air);
            Climates.forTestsForget(server, HUSH);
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
                if (j.kind() != EmpireJob.Kind.DELIVER) { // a survey needs its planet: put it aside
                    var rest = new ArrayList<>(open);
                    rest.remove(at);
                    Jobs.forTestsPut(server, town, Jobs.TOWN, rest);
                    continue;
                }
                r.p.getInventory().add(new ItemStack(Empires.item(Spice.byId(j.target()).orElseThrow()), j.need()));
                int had = Money.balance(r.p);
                helper.assertTrue(Empires.act(r.p, Jobs.TOWN, "job", String.valueOf(at), false) && Money.balance(r.p) == had + j.pay(), "Handed in at home");
                delivered++;
            }
            helper.assertTrue(delivered == 5, "Spice is always wanted: " + delivered);

            r.p.getInventory().clearContent();
            int had = Money.balance(r.p);
            helper.assertTrue(!Empires.act(r.p, SCALD, "drive_parts", "", false) && Money.balance(r.p) == had, "Only the home star's posts sell them");
            helper.assertTrue(Empires.screen(r.p, HUSH).getCompound("Yard").contains("DriveParts") && !Empires.screen(r.p, SCALD).getCompound("Yard").contains("DriveParts"), "And show them");
            helper.assertTrue(Empires.act(r.p, HUSH, "drive_parts", "", false) && Money.balance(r.p) == had - HomeStar.FAR_DRIVE_PARTS, "Five jobs are enough");
            helper.assertTrue(r.p.getInventory().countItem(Items.ENDER_PEARL) == 4 && r.p.getInventory().countItem(Items.DIAMOND) == 2, "The drive's own cost, item by item");
            Money.earn(r.p, HomeStar.FAR_DRIVE_PARTS, "test");
            Relations.setStance(server, Side.town(town), Empire.side(Empires.postEmpire(server, HUSH).orElseThrow()), Stance.WAR);
            helper.assertTrue(!Empires.act(r.p, HUSH, "drive_parts", "", false), "Not to an enemy");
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
