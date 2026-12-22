package dev.primordia.neoforge.test;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipJob;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.voyage.DryDock;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipPlans;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The dry dock, Ship Plans, the hangar, and who may fly a ship (Shipyard step 3). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class DryDockGameTests {
    private DryDockGameTests() {}

    private static final ShipLayout DART = ShipLayout.starter(Hull.DART);

    /** The Shipyard tests' yard, with a real pad, a barrel beside it, and a dry dock that takes its time. */
    private static final class Dock {
        final ShipyardGameTests.Yard y;
        final BlockPos chest;

        Dock(GameTestHelper helper) {
            y = new ShipyardGameTests.Yard(helper);
            y.level.setBlockAndUpdate(y.pad, Voyage.LAUNCH_PAD.get().defaultBlockState());
            Voyage.forTestsSetPad(y.level, y.town.id(), y.pad);
            dev.primordia.neoforge.voyage.Decks.forTestsLay(y.level, y.pad, dev.primordia.core.voyage.ship.ShipClass.A);
            chest = y.pad.offset(4, 1, 0); // beside the deck
            y.level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
            DryDock.forTestsSeconds = 3600; // it moves when the test says so
        }

        UUID me() {
            return y.p.getUUID();
        }

        BarrelBlockEntity barrel() {
            return (BarrelBlockEntity) y.level.getBlockEntity(chest);
        }

        void stock(Map<String, Integer> items) {
            items.forEach((id, n) -> {
                for (int left = n, i = 0; left > 0 && i < 27; i++) if (barrel().getItem(i).isEmpty()) {
                    barrel().setItem(i, new ItemStack(item(id), Math.min(64, left)));
                    left -= 64;
                }
            });
        }

        Optional<ShipJob> job() {
            return DryDock.forTestsJob(y.p.server, me());
        }

        void step() {
            DryDock.forTestsStep(y.p.server, me());
        }

        void finish() {
            for (int i = 0; i < 100 && job().isPresent(); i++) step();
        }

        ShipEntity ship() {
            return Voyage.forTestsBody(y.p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The ship is there"));
        }

        /** Everything a player could get at: the barrel, their inventory and what lies about. */
        Map<String, Integer> items() {
            Map<String, Integer> m = new HashMap<>();
            for (int i = 0; i < 27; i++) count(m, barrel().getItem(i));
            for (ItemStack s : y.p.getInventory().items) count(m, s);
            for (ItemEntity e : y.level.getEntitiesOfClass(ItemEntity.class, new AABB(y.pad).inflate(8))) count(m, e.getItem());
            return m;
        }

        private static void count(Map<String, Integer> m, ItemStack s) {
            if (!s.isEmpty()) m.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
        }

        /** This player's ships as they are written to disk. */
        CompoundTag saved(Voyage.Data d) {
            for (var o : d.save(new CompoundTag(), y.level.registryAccess()).getList("Ships", net.minecraft.nbt.Tag.TAG_COMPOUND))
                if (((CompoundTag) o).getUUID("Owner").equals(me())) return (CompoundTag) o;
            return new CompoundTag();
        }

        void cleanUp() {
            DryDock.forTestsSeconds = 0;
            Voyage.forTestsBody(y.p).ifPresent(s -> {
                s.ejectPassengers();
                s.discard();
            });
            y.level.getEntitiesOfClass(ItemEntity.class, new AABB(y.pad).inflate(8)).forEach(net.minecraft.world.entity.Entity::discard);
            y.level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            y.level.setBlockAndUpdate(y.pad, Blocks.AIR.defaultBlockState());
            y.cleanUp();
        }
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    private static Map<String, Integer> sum(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> m = new HashMap<>(a);
        b.forEach((k, n) -> m.merge(k, n, Integer::sum));
        m.values().removeIf(n -> n == 0);
        return m;
    }

    // ---- building ---------------------------------------------------------------------------------------------

    /** A chest just over the town's border is a neighbour's: nothing is taken from it or put in it. */
    @GameTest(template = "floor", batch = "dock_border", timeoutTicks = 100, skyAccess = true)
    public static void aNeighboursChestIsLeftAlone(GameTestHelper helper) {
        Dock t = new Dock(helper);
        var server = t.y.p.server;
        // The first place east of the pad in the next chunk, which goes to someone else.
        BlockPos theirs = new BlockPos((t.y.pad.getX() >> 4) + 1 << 4, t.y.pad.getY() + 1, t.y.pad.getZ());
        boolean near = theirs.getX() - t.y.pad.getX() <= 9;
        if (!near) theirs = new BlockPos((t.y.pad.getX() >> 4 << 4) - 1, theirs.getY(), theirs.getZ());
        var chunk = dev.primordia.neoforge.claim.Claims.chunk(t.y.level.dimension(), theirs);
        var before = dev.primordia.neoforge.claim.Claims.ownerAt(server, t.y.level.dimension(), theirs);
        var someone = dev.primordia.core.claim.Claimant.player(UUID.randomUUID());
        var was = t.y.level.getBlockState(theirs);
        try {
            t.y.level.removeBlock(t.chest, false);
            t.y.level.setBlockAndUpdate(theirs, Blocks.BARREL.defaultBlockState());
            var barrel = (BarrelBlockEntity) t.y.level.getBlockEntity(theirs);
            barrel.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
            t.y.p.getInventory().clearContent();
            helper.assertTrue(DryDock.forTestsCount(t.y.p, t.y.pad, "minecraft:iron_ingot") == 64, "On the town's land it is used");
            before.ifPresent(o -> dev.primordia.neoforge.claim.Claims.unclaim(server, chunk, o));
            dev.primordia.neoforge.claim.Claims.claim(server, chunk, someone, 0, null);
            helper.assertTrue(DryDock.forTestsCount(t.y.p, t.y.pad, "minecraft:iron_ingot") == 0, "On a neighbour's it isn't seen");
            helper.assertTrue(DryDock.forTestsTake(t.y.p, t.y.pad, Map.of("minecraft:iron_ingot", 10)).isEmpty() && barrel.countItem(Items.IRON_INGOT) == 64, "Or touched");
        } finally {
            t.y.level.setBlockAndUpdate(theirs, was);
            dev.primordia.neoforge.claim.Claims.unclaim(server, chunk, someone);
            before.ifPresent(o -> dev.primordia.neoforge.claim.Claims.claim(server, chunk, o, 0, null));
            t.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "dock_build", timeoutTicks = 100, skyAccess = true)
    public static void aShipIsBuiltFromAChestByThePad(GameTestHelper helper) {
        Dock t = new Dock(helper);
        try {
            ShipLayout to = DART.with(ShipPart.PLATING).with(ShipPart.SURVEY_SCANNER);
            t.stock(ShipCost.refit(DART, to).pay());
            helper.assertTrue(t.y.refit(to), "Started: " + FlightCheck.of(to, java.util.Set.of()));
            ShipEntity ship = t.ship();
            helper.assertTrue(t.job().isPresent() && ship.design().equals(DART) && ship.work() != null, "The ship is what it was until it is done");
            helper.assertTrue(!ship.isInvulnerableTo(t.y.level.damageSources().genericKill()) && ship.isInvulnerableTo(t.y.level.damageSources().generic()), "Nothing harms it meanwhile");
            t.y.p.startRiding(ship);
            helper.assertTrue(!t.y.p.isPassenger() && Voyage.forTestsBoardRefusal(t.y.p, ship).equals(Optional.of("voyage.ship.being_built")), "Nobody boards it");
            helper.assertTrue(!t.y.refit(DART.withName("Other")), "Or changes their mind without stopping it");
            t.step();
            helper.assertTrue(t.job().orElseThrow().done() == 1 && ship.work().done() == 1, "A step at a time, and the ship shows it");
            t.finish();
            helper.assertTrue(t.job().isEmpty() && t.ship().design().equals(to) && t.ship().work() == null, "Built");
            helper.assertTrue(t.items().isEmpty(), "For exactly what it costs: " + t.items());
            helper.assertTrue(t.y.refit(DART), "Back again");
            t.finish();
            helper.assertTrue(t.barrel().countItem(Items.IRON_INGOT) >= 10 && t.items().equals(ShipCost.refit(DART, to).pay()), "And all of it is in the barrel: " + t.items());
        } finally {
            t.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "dock_wait", timeoutTicks = 100, skyAccess = true)
    public static void aJobWaitsForWhatIsMissingAndSurvivesARestart(GameTestHelper helper) {
        Dock t = new Dock(helper);
        try {
            ShipLayout to = DART.with(ShipPart.PLATING);
            t.stock(Map.of("minecraft:iron_ingot", 4));
            ItemStack named = new ItemStack(Items.IRON_INGOT, 64);
            named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"));
            t.barrel().setItem(20, named);
            helper.assertTrue(t.y.refit(to), "It starts without everything");
            t.step();
            t.step();
            ShipJob waits = t.job().orElseThrow();
            helper.assertTrue(waits.done() == 0 && waits.missing().equals(Map.of("minecraft:iron_ingot", 6)), "It waits for 6 more: " + waits.missing());
            helper.assertTrue(t.barrel().getItem(20).getCount() == 64, "Someone's named iron is left alone");
            CompoundTag a = t.saved(Voyage.Data.get(t.y.p.server)), b = t.saved(Voyage.forTestsReload(t.y.p.server));
            helper.assertTrue(a.equals(b) && a.getCompound("Job").getCompound("Taken").getInt("minecraft:iron_ingot") == 4, "The job and what it took are saved: " + a + " and " + b);
            t.y.p.getInventory().add(new ItemStack(Items.IRON_INGOT, 6));
            t.finish();
            helper.assertTrue(t.ship().design().equals(to) && t.y.p.getInventory().isEmpty(), "Then it goes on by itself, from the builder's own pockets");
        } finally {
            t.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "dock_stop", timeoutTicks = 100, skyAccess = true)
    public static void aStoppedJobGivesEverythingBack(GameTestHelper helper) {
        Dock t = new Dock(helper);
        try {
            ShipLayout to = ShipLayout.starter(Hull.HAULER).with(ShipPart.PLATING).withName("Mule");
            t.stock(ShipCost.of(to));
            Map<String, Integer> had = t.items();
            helper.assertTrue(Voyage.build(t.y.p, t.y.pad, t.me(), DART.with(ShipPart.PLATING).withName("Two").encode(), true), "A second ship is begun");
            for (int i = 0; i < 5; i++) t.step();
            helper.assertTrue(!t.items().equals(had) && Hangars.forTestsAway(t.y.p.server, t.me()).equals(List.of(DART)), "The first one waits in the hangar");
            helper.assertTrue(DryDock.stop(t.y.p, t.me()), "Stopped");
            helper.assertTrue(t.items().equals(had), "Everything is back: " + t.items() + " of " + had);
            helper.assertTrue(t.ship().design().equals(DART) && Hangars.forTestsAway(t.y.p.server, t.me()).isEmpty() && t.job().isEmpty(), "And the first ship is on the pad again");

            // The same when the pad is broken under it.
            helper.assertTrue(t.y.refit(DART.with(ShipPart.PLATING).with(ShipPart.SURVEY_SCANNER)), "Another");
            Voyage.forTestsSetPad(t.y.level, t.y.town.id(), t.y.pad);
            t.step();
            t.y.level.setBlockAndUpdate(t.y.pad, Blocks.AIR.defaultBlockState());
            helper.assertTrue(t.job().isEmpty() && t.items().equals(had) && t.ship().design().equals(DART), "A broken pad stops it, and nothing is lost: " + t.items() + " of " + had);

            // A wreck costs half, and is a wreck again if it is stopped.
            t.y.level.setBlockAndUpdate(t.y.pad, Voyage.LAUNCH_PAD.get().defaultBlockState());
            Voyage.forTestsSetPad(t.y.level, t.y.town.id(), t.y.pad);
            t.ship().kill();
            helper.assertTrue(Voyage.Data.get(t.y.p.server).ship(t.me()).orElseThrow().wrecked(), "Wrecked");
            t.y.p.teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 2.5);
            Voyage.forTestsUsePad(t.y.p, t.y.level, t.y.pad);
            t.step();
            t.step();
            helper.assertTrue(t.job().orElseThrow().kind() == ShipJob.Kind.WRECK && DryDock.stop(t.y.p, t.me()) && t.items().equals(had), "Stopped, all of it back");
            helper.assertTrue(Voyage.Data.get(t.y.p.server).ship(t.me()).orElseThrow().wrecked() && Voyage.forTestsBody(t.y.p).isEmpty(), "A wreck again");
            Voyage.forTestsUsePad(t.y.p, t.y.level, t.y.pad);
            t.finish();
            helper.assertTrue(sum(t.items(), ShipCost.rebuild(DART)).equals(had) && t.ship().isAlive(), "Made again for half: " + t.items());
            helper.assertTrue(Voyage.Data.get(t.y.p.server).ship(t.me()).orElseThrow().owed().equals(ShipCost.owed(DART)), "And it owes the rest");
        } finally {
            t.cleanUp();
        }
        helper.succeed();
    }

    // ---- plans ------------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "dock_plans", timeoutTicks = 100, skyAccess = true)
    public static void aPlanWrittenByOneIsBuiltByAnother(GameTestHelper helper) {
        Dock t = new Dock(helper);
        ServerPlayer friend = TestPlayers.mock(helper);
        friend.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        try {
            DryDock.forTestsSeconds = 0;
            ShipLayout to = DART.with(ShipPart.PLATING).withName("Borrowed").withPaint(0x203040, 0xD8A23A);
            helper.assertTrue(!ShipPlans.write(friend, to.encode()), "Not without paper");
            friend.getInventory().add(new ItemStack(Items.PAPER));
            helper.assertTrue(ShipPlans.write(friend, to.encode()) && friend.getInventory().countItem(Items.PAPER) == 0, "On a sheet of paper");
            ItemStack plan = friend.getInventory().items.stream().filter(s -> s.is(ShipPlans.PLAN.get())).findFirst().orElseThrow();
            helper.assertTrue(ShipPlans.read(plan).equals(Optional.of(to)) && plan.get(ShipPlans.ON_PAPER.get()).author().equals(friend.getGameProfile().getName()), "With the ship and its author");
            CraftingInput in = CraftingInput.of(3, 1, List.of(plan, new ItemStack(Items.PAPER), new ItemStack(Items.PAPER)));
            var recipe = t.y.p.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, t.y.level).orElseThrow();
            ItemStack copies = recipe.value().assemble(in, t.y.level.registryAccess());
            helper.assertTrue(copies.getCount() == 3 && ShipPlans.read(copies).equals(Optional.of(to)), "Two more sheets make three plans");
            CompoundTag saved = (CompoundTag) copies.save(t.y.level.registryAccess());
            helper.assertTrue(ItemStack.matches(copies, ItemStack.parse(t.y.level.registryAccess(), saved).orElseThrow()), "Which last");

            helper.assertTrue(ShipPlans.usedOnPad(t.y.p, t.y.pad, copies) && t.ship().design().equals(DART), "Used on a pad it builds nothing by itself");
            t.y.pay(to);
            helper.assertTrue(t.y.refit(ShipPlans.read(copies).orElseThrow()) && t.ship().design().equals(to), "Then it is built as any other");

            ItemStack bad = new ItemStack(ShipPlans.PLAN.get());
            helper.assertTrue(!ShipPlans.usedOnPad(t.y.p, t.y.pad, bad), "A blank one is refused");
            for (String code : List.of("m1|x|-,-||cockpit=2", "rubbish", "m1|a|b", "m1|x|-,-||" + "a".repeat(2000))) {
                bad.set(ShipPlans.ON_PAPER.get(), new ShipPlans.Plan(code, "Nobody"));
                helper.assertTrue(ShipPlans.read(bad).isEmpty() && !ShipPlans.usedOnPad(t.y.p, t.y.pad, bad), "And one that makes no sense: " + code.substring(0, 6));
            }
            // A plan of a ship its reader hasn't earned loads, and is refused when it is built.
            ShipLayout far = DART.with(ShipPart.DEEP_DRIVE);
            helper.assertTrue(!t.y.refit(far), "Locks hold for a plan too");
        } finally {
            t.cleanUp();
        }
        helper.succeed();
    }

    // ---- the hangar -------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "dock_hangar", timeoutTicks = 100, skyAccess = true)
    public static void twoShipsSwapWithEverythingAboard(GameTestHelper helper) {
        Dock t = new Dock(helper);
        try {
            DryDock.forTestsSeconds = 0;
            var server = t.y.p.server;
            ShipLayout two = DART.with(ShipPart.PLATING).withName("Two");
            t.ship().bay().setItem(3, new ItemStack(Items.DIAMOND, 7));
            t.ship().setHealth(11);
            Hangars.forTestsAboard(server, t.me(), "Pig");
            Hangars.setCrew(t.y.p, CrewRights.MINE.withFly(CrewRights.Access.TEAM));
            helper.assertTrue(!Voyage.build(t.y.p, t.y.pad, t.me(), two.encode(), true) && t.ship().design().equals(DART), "Not without paying");
            TownGameTests.give(t.y.p, ShipCost.of(two));
            helper.assertTrue(Voyage.build(t.y.p, t.y.pad, t.me(), two.encode(), true), "A second ship");
            helper.assertTrue(t.y.p.getInventory().isEmpty() && t.ship().design().equals(two) && t.ship().bay().isEmpty(), "New, for its whole price");
            var d = Voyage.Data.get(server);
            helper.assertTrue(d.specimens(t.me()).isEmpty() && d.ship(t.me()).orElseThrow().energy() == d.ship(t.me()).orElseThrow().stats().tank(), "Nothing aboard but a full tank");
            helper.assertTrue(t.y.level.getEntitiesOfClass(ShipEntity.class, new AABB(t.y.pad).inflate(20), s -> t.me().equals(s.owner())).size() == 1, "One is out at a time");
            t.ship().bay().setItem(0, new ItemStack(Items.EMERALD, 5));

            helper.assertTrue(t.saved(Voyage.forTestsReload(server)).equals(t.saved(d)) && t.saved(d).toString().contains("diamond"), "Both are saved, with everything aboard");

            helper.assertTrue(!Hangars.scrap(t.y.p, t.y.pad, 0, DART.encode()), "One with cargo aboard isn't scrapped");
            helper.assertTrue(!Hangars.swap(t.y.p, t.y.pad, 0, two.encode()) && !Hangars.swap(t.y.p, t.y.pad, 1, DART.encode()), "Only a row that is what it says");
            t.ship().teleportTo(t.y.pad.getX() + 30, t.y.pad.getY() + 2, t.y.pad.getZ());
            helper.assertTrue(!Hangars.swap(t.y.p, t.y.pad, 0, DART.encode()), "The one that is out has to be on the pad");
            t.ship().teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 0.5);
            helper.assertTrue(Hangars.swap(t.y.p, t.y.pad, 0, DART.encode()), "Swapped");
            ShipEntity dart = t.ship();
            helper.assertTrue(dart.design().equals(DART) && dart.bay().getItem(3).is(Items.DIAMOND) && dart.bay().getItem(3).getCount() == 7 && dart.getHealth() == 11, "As it was put away");
            helper.assertTrue(d.specimens(t.me()).size() == 1 && d.ship(t.me()).orElseThrow().crew().fly() == CrewRights.Access.TEAM, "The pig and the crew's rights with it");
            helper.assertTrue(Hangars.swap(t.y.p, t.y.pad, 0, two.encode()) && t.ship().bay().getItem(0).getCount() == 5 && d.specimens(t.me()).isEmpty(), "And back");

            TownGameTests.give(t.y.p, sum(ShipCost.of(two), ShipCost.of(two)));
            helper.assertTrue(Voyage.build(t.y.p, t.y.pad, t.me(), two.withName("Three").encode(), true) && !Voyage.build(t.y.p, t.y.pad, t.me(), two.withName("Four").encode(), true), "Three at first, and no more");
            t.y.p.getInventory().clearContent();
            helper.assertTrue(Hangars.swap(t.y.p, t.y.pad, 1, two.encode()), "Two again");
            t.ship().bay().clearContent();
            helper.assertTrue(Hangars.swap(t.y.p, t.y.pad, 0, DART.encode()) && Hangars.scrap(t.y.p, t.y.pad, 0, two.encode()), "Empty, it can be scrapped");
            helper.assertTrue(t.items().equals(ShipCost.of(two)), "For what it cost: " + t.items());
        } finally {
            t.cleanUp();
        }
        helper.succeed();
    }

    // ---- the crew ---------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "dock_crew", timeoutTicks = 100, skyAccess = true)
    public static void aFriendWithTheRightFliesTheOwnersShip(GameTestHelper helper) {
        Dock t = new Dock(helper);
        ServerPlayer friend = TestPlayers.mock(helper), other = TestPlayers.mock(helper);
        try {
            DryDock.forTestsSeconds = 0;
            var server = t.y.p.server;
            var d = Voyage.Data.get(server);
            for (ServerPlayer p : List.of(friend, other)) {
                Teams.useCharm(t.y.p, p);
                Teams.useCharm(p, t.y.p);
                Stages.markCompleted(p, Stage.CIVILIZATION);
                NestBlock.hatch(p);
                helper.assertTrue(Teams.allied(t.y.p, p) && Voyage.mayPilot(p), "A pilot of the same town");
                p.teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 3.5);
            }
            ShipLayout to = ShipyardGameTests.wayfarer(), more = to.withBelt(1, ShipPart.SURVEY_SCANNER);
            t.y.pay(to);
            helper.assertTrue(t.y.refit(to), "A ship with four seats");
            d.putShip(d.ship(t.me()).orElseThrow().withFuel(2));
            ShipEntity ship = t.ship();
            Hangars.setCrew(t.y.p, CrewRights.MINE.withFly(CrewRights.Access.NAMED).withRebuild(CrewRights.Access.NAMED).with(friend.getUUID(), "Friend"));
            helper.assertTrue(other.startRiding(ship, true) && ship.getControllingPassenger() == null && ship.seatOf(other) == 1, "One without the right only rides");
            helper.assertTrue(friend.startRiding(ship, true) && ship.getControllingPassenger() == friend && Jumps.piloting(friend).isPresent(), "One with it has the helm");
            helper.assertTrue(Voyage.flown(friend).orElseThrow().owner().equals(t.me()) && Voyage.flown(friend).orElseThrow().fuel() == 2, "On the owner's energy");
            helper.assertTrue(t.y.p.startRiding(ship, true) && ship.getControllingPassenger() == friend && ship.seatOf(t.y.p) == 2, "The owner rides along behind");
            helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.enter(t.y.p, ship), "The owner goes inside");
            dev.primordia.neoforge.voyage.Interiors.forTestsUse(t.y.p, dev.primordia.core.voyage.ship.Rooms.Piece.HELM);
            Jumps.forTestsRemountNow(server);
            helper.assertTrue(t.y.p.getVehicle() == ship && ship.getControllingPassenger() == friend && ship.seatOf(t.y.p) == 2, "The helm in use puts them in a seat beside it");

            int was = d.ship(t.me()).orElseThrow().generation();
            var at = ship.position().add(0, 40, 0);
            ShipEntity next = Jumps.carry(friend, ship, t.y.level, at, 0, Float.NaN, 1).orElseThrow();
            Jumps.forTestsRemountNow(server);
            var rec = d.ship(t.me()).orElseThrow();
            helper.assertTrue(rec.fuel() == 1 && rec.generation() == was + 1 && rec.current(next.generation(), next.getUUID()) && next.owner().equals(t.me()), "A warp is paid from the owner's ship, and it stays theirs");
            helper.assertTrue(d.ship(friend.getUUID()).isEmpty(), "The friend's own hangar never changes");
            helper.assertTrue(next.getControllingPassenger() == friend && next.seatOf(t.y.p) == 2 && next.seatOf(other) == 1, "Everyone has the seat they had");

            t.y.p.stopRiding();
            t.y.p.teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 3.5);
            Voyage.forTestsUsePad(t.y.p, t.y.level, t.y.pad);
            helper.assertTrue(next.isAlive() && friend.getVehicle() == next && next.getY() > t.y.pad.getY() + 30, "The pad doesn't call it back from under them");
            t.y.p.startRiding(next, true);
            Hangars.setCrew(t.y.p, rec.crew().without(friend.getUUID()));
            helper.assertTrue(next.getControllingPassenger() == t.y.p && friend.getVehicle() == next, "The right taken back, the helm goes to the owner");
            next.ejectPassengers();
            helper.assertTrue(!Voyage.build(friend, t.y.pad, t.me(), more.encode(), false), "Nor may they rebuild it now");

            next.teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 0.5);
            Hangars.setCrew(t.y.p, rec.crew());
            friend.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            friend.teleportTo(t.y.pad.getX() + 0.5, t.y.pad.getY() + 1, t.y.pad.getZ() + 3.5);
            friend.getInventory().clearContent();
            TownGameTests.give(friend, ShipCost.refit(to, more).pay());
            helper.assertTrue(Voyage.build(friend, t.y.pad, t.me(), more.encode(), false) && friend.getInventory().isEmpty()
                    && t.ship().design().equals(more), "With the right they rebuild it, and pay for it");
            helper.assertTrue(!Voyage.build(friend, t.y.pad, t.me(), DART.encode(), true), "But never start a new one for the owner");

            ShipEntity left = t.ship();
            left.bay().setItem(0, new ItemStack(Items.DIAMOND, 3));
            helper.assertTrue(friend.startRiding(left, true), "Aboard once more");
            server.getPlayerList().remove(friend);
            helper.assertTrue(left.isAlive() && t.ship() == left && left.bay().getItem(0).getCount() == 3 && left.getPassengers().isEmpty(), "Leaving the server they leave the ship behind");
        } finally {
            t.cleanUp();
            Teams.leave(friend);
            Teams.leave(other);
        }
        helper.succeed();
    }
}
