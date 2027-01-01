package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.core.voyage.ship.ShipGoals;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.voyage.Decks;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipHitBox;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The Shipyard on the server: refits to a ship of one's own, what is refused, what it costs, and ships from old saves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ShipyardGameTests {
    private ShipyardGameTests() {}

    /** A pilot with a town, a pad and a Dart standing on it. */
    static final class Yard {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer p;
        final Tribe tribe;
        final Town town;
        final BlockPos pad;
        final ShipEntity ship;

        Yard(GameTestHelper helper) {
            this(helper, ShipLayout.starter(Hull.DART));
        }

        Yard(GameTestHelper helper, ShipLayout design) {
            this.helper = helper;
            level = helper.getLevel();
            noStorage(level, helper.absolutePos(new BlockPos(3, 1, 3)));
            p = TestPlayers.mock(helper);
            tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            town = Towns.found(p, TownGameTests.hall(helper, p), "Slipway").orElseThrow();
            Stages.completeCurrent(p);
            p.setGameMode(GameType.SURVIVAL);
            pad = helper.absolutePos(new BlockPos(3, 1, 3));
            Voyage.forTestsSetPad(level, town.id(), pad);
            ship = ShipTools.forTestsShip(p, level, pad.above(), design);
            ship.setNoGravity(true);
            p.teleportTo(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 2.5);
            p.getInventory().clearContent();
        }

        /**
         * Takes away the chests an earlier test left round the pad. The dry dock pays from them and gives back to them, well
         * beyond the test's own floor, so what it gives back would never reach the pilot.
         */
        private static void noStorage(ServerLevel level, BlockPos pad) {
            int r = dev.primordia.core.voyage.ship.DeckRules.reach(ShipClass.C) + 2; // DryDock.CHESTS
            for (int cx = pad.getX() - r >> 4; cx <= pad.getX() + r >> 4; cx++) for (int cz = pad.getZ() - r >> 4; cz <= pad.getZ() + r >> 4; cz++)
                for (BlockPos b : List.copyOf(level.getChunk(cx, cz).getBlockEntities().keySet())) {
                    if (!(level.getBlockEntity(b) instanceof net.minecraft.world.Container) || Math.abs(b.getY() - pad.getY()) > r) continue;
                    level.removeBlockEntity(b); // first, so that nothing spills out of it
                    level.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
        }

        boolean refit(ShipLayout to) {
            return Voyage.refit(p, pad, to.encode());
        }

        void pay(ShipLayout to) {
            TownGameTests.give(p, ShipCost.refit(ship.design(), to).pay());
        }

        boolean has(Map<String, Integer> items) {
            return items.entrySet().stream().allMatch(e -> p.getInventory().countItem(item(e.getKey())) == e.getValue());
        }

        void cleanUp() {
            p.stopRiding();
            ship.ejectPassengers();
            ship.discard();
            Voyage.forTestsForget(p.server, town.id(), List.of(p.getUUID()));
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** A Dart with a second storey: a third engine, a cabin and another cell. */
    static ShipLayout wayfarer() {
        return ShipLayout.starter(Hull.DART).withName("Wayfarer").place(new Placed("ember_engine", 2, 2, 1)).place(new Placed("cabin", 2, 2, 2))
                .place(new Placed("tank", 2, 2, 3)).place(new Placed("landing_gear", 1, 0, 1)).withBelt(0, ShipPart.LIFT_BEAM);
    }

    /** Under water in a seat, letting go of it in flight, mending at a dock, and the panel beside it. */
    @GameTest(template = "floor", batch = "shipyard_care", timeoutTicks = 200, skyAccess = true)
    public static void aShipLooksAfterItsCrew(GameTestHelper helper) {
        Yard y = new Yard(helper);
        ServerPlayer p = y.p;
        ShipEntity s = y.ship;
        BlockPos panel = y.pad.offset(4, 0, 0);
        boolean on = false;
        try {
            // Water over their heads: they keep their seat and their breath.
            helper.assertTrue(p.startRiding(s, true), "Aboard");
            BlockPos eyes = BlockPos.containing(p.getEyePosition());
            for (BlockPos b : BlockPos.betweenClosed(eyes.offset(-1, -1, -1), eyes.offset(1, 1, 1))) y.level.setBlock(b, Blocks.WATER.defaultBlockState(), 2 | 16);
            for (int i = 0; i < 40; i++) p.baseTick();
            helper.assertTrue(p.isUnderWater() && p.getVehicle() == s, "Under water, still in their seat");
            helper.assertTrue(p.getAirSupply() == p.getMaxAirSupply(), "With all their air: " + p.getAirSupply());
            for (BlockPos b : BlockPos.betweenClosed(eyes.offset(-1, -1, -1), eyes.offset(1, 1, 1))) y.level.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);

            // High up, letting go of the seat never puts them out.
            s.setPos(s.getX(), s.getY() + 40, s.getZ());
            s.setOnGround(false);
            p.setShiftKeyDown(true);
            s.tick();
            helper.assertTrue(!p.isShiftKeyDown() && s.isAlive(), "The ship holds them");
            handed(helper, y, p, s, panel);
            on = true;
        } finally {
            if (!on) y.cleanUp();
        }
    }

    /** A ship with no hull left: what it can't do, what can't be done to it, and the ways it is made whole. */
    @GameTest(template = "floor", batch = "shipyard_crippled", timeoutTicks = 200, skyAccess = true)
    public static void aBeatenShipIsCrippledUntilADockMendsIt(GameTestHelper helper) {
        Yard y = new Yard(helper, ShipLayout.starter(Hull.DART).with(ShipPart.PULSE_CANNON).with(ShipPart.REPAIR_PACK));
        ServerPlayer p = y.p, stranger = TestPlayers.mock(helper);
        boolean on = false;
        try {
            ShipEntity s = y.ship;
            var d = Voyage.Data.get(p.server);
            d.putShip(d.ship(p.getUUID()).orElseThrow().withEnergy(3));
            double fast = s.fullSpeed(false);
            s.bay().setItem(0, new ItemStack(Items.DIAMOND, 5));
            s.setPos(s.getX() + 60, s.getY() + 40, s.getZ());
            helper.assertTrue(p.startRiding(s, true), "Aboard");

            // The Repair pack mends a quarter, but nothing on a ship that is whole.
            int pack = s.design().belt().indexOf(ShipPart.REPAIR_PACK), gun = s.design().belt().indexOf(ShipPart.PULSE_CANNON), full = ShipTools.energy(s);
            ShipTools.press(p, pack, false);
            helper.assertTrue(ShipTools.energy(s) == full, "Nothing to patch, nothing spent");
            s.setHealth(s.getMaxHealth() * 0.5f);
            ShipTools.press(p, pack, false);
            helper.assertTrue(Math.abs(s.getHealth() - s.getMaxHealth() * 0.75f) < 0.01 && ShipTools.energy(s) == full - 90, "A quarter for a unit: " + s.getHealth());
            ShipTools.forTestsReady(s);

            helper.assertTrue(s.hurt(y.level.damageSources().playerAttack(stranger), 100000), "Shot down");
            helper.assertTrue(s.isAlive() && s.crippled() && p.getVehicle() == s && s.bay().getItem(0).getCount() == 5, "Crippled, with its pilot and its cargo");
            helper.assertTrue(d.ship(p.getUUID()).orElseThrow().crippled(), "Its record knows");
            helper.assertTrue(!s.hurt(y.level.damageSources().playerAttack(stranger), 100) && s.crippled() && !s.canBeSeenAsEnemy(), "Nothing more happens to it");
            helper.assertTrue(Voyage.forTestsBoardRefusal(stranger, s).isPresent(), "A stranger can't board it");
            helper.assertTrue(Math.abs(s.fullSpeed(false) - 0.4 * fast) < 1e-6, "It limps: " + s.fullSpeed(false) + " of " + fast);
            int had = ShipTools.energy(s);
            ShipTools.press(p, gun, true);
            ShipTools.press(p, pack, false);
            helper.assertTrue(ShipTools.energy(s) == had && s.getHealth() < 2, "No gun fires and no pack helps");
            Voyage.forTestsSecond(y.level, s);
            helper.assertTrue(s.getHealth() < 2, "Nothing mends it out here");

            // A tow: called off, asked for again, and there after a minute with everyone aboard.
            dev.primordia.neoforge.voyage.ShipPowers.use(p);
            dev.primordia.neoforge.voyage.ShipPowers.use(p);
            for (int i = 0; i < 61; i++) Voyage.forTestsSecond(y.level, s);
            helper.assertTrue(s.isAlive() && s.distanceToSqr(y.pad.getCenter()) > 40 * 40, "Called off, it stays");
            dev.primordia.neoforge.voyage.ShipPowers.use(p);
            for (int i = 0; i < 60; i++) Voyage.forTestsSecond(y.level, s);
            ShipEntity home = Voyage.forTestsBody(p).orElseThrow();
            helper.assertTrue(home != s && home.crippled() && home.getHealth() < 2 && home.distanceToSqr(y.pad.getCenter()) < 26 * 26, "On the deck, as crippled as before: " + home.position());
            helper.assertTrue(home.bay().getItem(0).getCount() == 5, "With its cargo");
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(p.getVehicle() == home, "And its pilot")).thenExecute(() -> {
                try {
                    mended(helper, y, p, home, fast);
                } finally {
                    p.stopRiding();
                    home.bay().clearContent();
                    home.discard();
                    y.cleanUp();
                }
            }).thenSucceed();
            on = true;
        } finally {
            if (!on) y.cleanUp();
        }
    }

    private static void mended(GameTestHelper helper, Yard y, ServerPlayer p, ShipEntity s, double fast) {
        s.setHealth(1); // the deck has been mending it while the pilot got on
        for (int i = 0; i < 11; i++) Voyage.forTestsSecond(y.level, s);
        helper.assertTrue(s.crippled(), "A fifth isn't enough: " + s.getHealth() + " of " + s.getMaxHealth());
        for (int i = 0; i < 3; i++) Voyage.forTestsSecond(y.level, s);
        helper.assertTrue(!s.crippled() && !Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().crippled(), "A quarter is: " + s.getHealth());
        helper.assertTrue(Math.abs(s.fullSpeed(false) - fast) < 1e-6, "At full speed");
        s.hurt(y.level.damageSources().generic(), 100000);
        dev.primordia.neoforge.voyage.ShipPowers.use(p);
        for (int i = 0; i < 61; i++) Voyage.forTestsSecond(y.level, s);
        helper.assertTrue(Voyage.forTestsBody(p).orElseThrow() == s, "One tow a day");
        // Under the world it is brought home all the same.
        s.setPos(s.getX(), y.level.getMinBuildHeight() - 20, s.getZ());
        Voyage.forTestsSecond(y.level, s);
        ShipEntity up = Voyage.forTestsBody(p).orElseThrow();
        helper.assertTrue(up != s && up.distanceToSqr(y.pad.getCenter()) < 26 * 26, "Out of the void: " + up.position());
        // In the hangar and out again it is as it was.
        var r = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow();
        helper.assertTrue(r.towed() >= 0 && Voyage.forTestsReload(p.server).ship(p.getUUID()).orElseThrow().equals(r), "All of it is saved: " + r);
    }

    /** The consoles know a player's own places, and the scanner adds the camps round the ship. */
    @GameTest(template = "floor", batch = "shipyard_places", timeoutTicks = 100, skyAccess = true)
    public static void theScannerPutsPlacesOnTheConsoles(GameTestHelper helper) {
        Yard y = new Yard(helper);
        try {
            var kinds = new java.util.ArrayList<dev.primordia.core.voyage.ship.Places.Kind>();
            dev.primordia.neoforge.voyage.Charted.seen(y.p, y.ship).forEach(x -> kinds.add(x.kind()));
            helper.assertTrue(kinds.contains(dev.primordia.core.voyage.ship.Places.Kind.PAD) && kinds.contains(dev.primordia.core.voyage.ship.Places.Kind.TOWN)
                    && !kinds.contains(dev.primordia.core.voyage.ship.Places.Kind.CAMP), "Its own places, and no camp nobody has found: " + kinds);
            BlockPos at = y.pad.offset(12, 0, 0); // nearer than the camps of other tests: the consoles show only the nearest places
            dev.primordia.neoforge.tribe.RivalSavedData.get(y.p.server).put(new dev.primordia.core.tribe.RivalTribe(UUID.randomUUID(), y.tribe.id(), 0, "Rookers", 5, UUID.randomUUID(),
                    dev.primordia.core.progress.Diet.HERBIVORE, 0xFFFFFF, new Tribe.Totem(y.level.dimension().location().toString(), at.getX(), at.getY(), at.getZ()), 3, 3, 10, true, 0, 0, null, null, null, null));
            helper.assertTrue(dev.primordia.neoforge.voyage.Charted.seen(y.p, y.ship).stream().noneMatch(x -> x.name().equals("Rookers")), "Not before a scan");
            helper.assertTrue(dev.primordia.neoforge.voyage.Charted.scan(y.p, y.ship) > 0, "The scanner finds it");
            // Camps that earlier tests left standing take some of a scan too.
            for (int i = 0; i < 20 && dev.primordia.neoforge.voyage.Charted.scan(y.p, y.ship) > 0; i++);
            helper.assertTrue(dev.primordia.neoforge.voyage.Charted.scan(y.p, y.ship) == 0, "Until there is nothing new");
            var all = dev.primordia.neoforge.voyage.Charted.seen(y.p, y.ship);
            helper.assertTrue(all.stream().filter(x -> x.name().equals("Rookers")).count() == 1, "And it stays, found once: " + all);
        } finally {
            dev.primordia.neoforge.tribe.Rivals.forget(y.p.server, y.tribe.id());
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A parked ship can't be hurt by another player while nobody of its owner's town is online, and can once somebody is. */
    @GameTest(template = "floor", batch = "shipyard_crippled_away", timeoutTicks = 100, skyAccess = true)
    public static void anEmptyShipIsSafeWhileItsTownIsAway(GameTestHelper helper) {
        Yard y = new Yard(helper);
        ServerPlayer stranger = TestPlayers.mock(helper);
        try {
            ShipEntity s = y.ship;
            var hit = y.level.damageSources().playerAttack(stranger);
            float full = s.getHealth();
            var tag = s.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            tag.putUUID("Owner", UUID.randomUUID()); // someone who isn't there
            s.load(tag);
            helper.assertTrue(!s.hurt(hit, 1000) && s.getHealth() == full && !s.crippled(), "Nobody is there to answer");
            tag.putUUID("Owner", y.p.getUUID());
            s.load(tag);
            helper.assertTrue(s.hurt(hit, 1000) && s.crippled(), "Its owner is");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** An ally's post mends for nothing, one that only trades for pay, and one at war not at all. */
    @GameTest(template = "floor", batch = "shipyard_crippled_post", timeoutTicks = 100, skyAccess = true)
    public static void anEmpiresPostMendsForPay(GameTestHelper helper) {
        Yard y = new Yard(helper);
        ServerPlayer p = y.p;
        String planet = "primordia:hush";
        BlockPos post = y.pad.offset(40, 0, 0);
        try {
            String empire = dev.primordia.neoforge.voyage.Empires.postEmpire(p.server, planet).orElseThrow();
            dev.primordia.neoforge.voyage.Empires.forTestsPost(y.level, planet, post);
            y.ship.setPos(post.getX() + 0.5, post.getY() + 1, post.getZ() + 0.5);
            p.teleportTo(post.getX() + 0.5, post.getY() + 1, post.getZ() + 2.5);
            y.ship.hurt(y.level.damageSources().generic(), 100000);

            stand(p, y, empire, 80, dev.primordia.core.faction.Stance.ALLIED);
            Voyage.forTestsSecond(y.level, y.ship);
            helper.assertTrue(y.ship.getHealth() > 1.5, "An ally mends it for nothing");
            y.ship.setHealth(1);

            stand(p, y, empire, 10, dev.primordia.core.faction.Stance.WAR);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, planet, "mend", "", false), "Not at war");
            stand(p, y, empire, 60, dev.primordia.core.faction.Stance.NEUTRAL);
            Voyage.forTestsSecond(y.level, y.ship);
            helper.assertTrue(y.ship.getHealth() == 1, "A post that only trades does nothing unasked");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, planet, "mend", "", false), "Nor for nothing");
            int price = dev.primordia.core.voyage.ship.Yards.mendPrice(y.ship.design(), 1);
            dev.primordia.neoforge.money.Money.earn(p, price, "debug");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, planet, "mend", "", false) && dev.primordia.neoforge.money.Money.balance(p) == 0, "Paid, by what is missing: " + price);
            for (int i = 0; i < 51; i++) Voyage.forTestsSecond(y.level, y.ship);
            helper.assertTrue(!y.ship.crippled() && y.ship.getHealth() == y.ship.getMaxHealth(), "All of it: " + y.ship.getHealth());
            y.ship.setHealth(5);
            Voyage.forTestsSecond(y.level, y.ship);
            helper.assertTrue(y.ship.getHealth() == 5, "The next time costs again");
        } finally {
            dev.primordia.neoforge.voyage.Empires.forTestsRemovePost(y.level, planet, post);
            dev.primordia.neoforge.money.Money.forget(p.server, p.getUUID(), y.town.id());
            y.cleanUp();
        }
        helper.succeed();
    }

    private static void stand(ServerPlayer p, Yard y, String empire, int meter, dev.primordia.core.faction.Stance stance) {
        dev.primordia.neoforge.faction.Relations.restore(p.server, dev.primordia.core.faction.Side.town(y.town.id()), dev.primordia.core.voyage.Empire.side(empire),
                new dev.primordia.core.faction.Relation(meter, stance, 0, 0, 0));
    }

    private static void handed(GameTestHelper helper, Yard y, ServerPlayer p, ShipEntity s, BlockPos panel) {
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Interiors.plotOf(p) > 0, "They go inside")).thenExecute(() -> {
            try {
                // On the ground it is the way off, as ever.
                s.setPos(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 0.5);
                s.setOnGround(true);
                p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 4.5, 0, 0);
                helper.assertTrue(p.startRiding(s, true), "Back in the seat");
                p.setShiftKeyDown(true);
                s.tick();
                helper.assertTrue(p.isShiftKeyDown(), "On the ground nothing holds them");
                p.setShiftKeyDown(false);
                p.stopRiding();

                s.setHealth(s.getMaxHealth() * 0.5f);
                Voyage.forTestsSecond(y.level, s);
                float each = s.getHealth() - s.getMaxHealth() * 0.5f;
                helper.assertTrue(Math.abs(each - s.getMaxHealth() * dev.primordia.core.voyage.ShipRules.DOCK_MENDS) < 0.01, "The pad mends it: " + each);
                s.setPos(s.getX() + 60, s.getY(), s.getZ());
                float was = s.getHealth();
                Voyage.forTestsSecond(y.level, s);
                helper.assertTrue(s.getHealth() <= was + 1, "Nothing like that away from it");

                // The panel is the pad: used twelve blocks off at most, it calls the ship back.
                y.level.setBlockAndUpdate(y.pad, Voyage.LAUNCH_PAD.get().defaultBlockState());
                Voyage.forTestsSetPad(y.level, y.town.id(), y.pad);
                y.level.setBlockAndUpdate(panel, dev.primordia.neoforge.voyage.DockPanel.BLOCK.get().defaultBlockState());
                dev.primordia.neoforge.voyage.DockPanel.forTestsUse(p, y.level, panel);
                helper.assertTrue(s.distanceToSqr(y.pad.getCenter()) < 24 * 24, "The ship comes to the pad: " + s.position());
                y.level.setBlockAndUpdate(panel, Blocks.AIR.defaultBlockState());
                y.level.setBlockAndUpdate(y.pad, Blocks.AIR.defaultBlockState());
            } finally {
                y.cleanUp();
            }
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "shipyard_refit", timeoutTicks = 100, skyAccess = true)
    public static void aShipOfYourOwnFliesWithAPassenger(GameTestHelper helper) {
        Yard y = new Yard(helper);
        ServerPlayer friend = TestPlayers.mock(helper);
        try {
            ShipLayout to = wayfarer();
            helper.assertTrue(FlightCheck.error(FlightCheck.of(to, Set.of())).isEmpty(), "It passes its check: " + FlightCheck.of(to, Set.of()));
            helper.assertTrue(!y.refit(to) && y.ship.design().equals(ShipLayout.starter(Hull.DART)), "Not without paying");
            y.pay(to);
            helper.assertTrue(y.refit(to), "Paid, it is built");
            helper.assertTrue(y.p.getInventory().isEmpty(), "For exactly what is new");
            ShipStats s = ShipStats.of(to);
            helper.assertTrue(y.ship.design().equals(to) && y.ship.getMaxHealth() == s.hull() && s.seats() == 4, "The same body, with the new ship's numbers: " + s);
            helper.assertTrue(Voyage.Data.get(y.p.server).ship(y.p.getUUID()).orElseThrow().design().equals(to), "And saved");
            helper.assertTrue(y.p.startRiding(y.ship, true) && friend.startRiding(y.ship, true), "Two get on");
            y.ship.positionRider(y.p);
            y.ship.positionRider(friend);
            helper.assertTrue(y.ship.getControllingPassenger() == y.p && y.p.position().distanceTo(friend.position()) > 0.3, "The pilot at the helm and the passenger in a seat of their own");
            double[] seat = ShipMesh.model(to).seats()[1];
            helper.assertTrue(friend.position().distanceTo(y.ship.position()) < 6 && seat.length == 3, "Aboard");
            // The seat goes with the ship.
            y.ship.setPos(y.ship.getX(), y.ship.getY() + 5, y.ship.getZ());
            y.ship.positionRider(friend);
            helper.assertTrue(friend.getY() > y.ship.getY() - 1.5, "Up with it");
        } finally {
            friend.stopRiding();
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_refused", timeoutTicks = 100, skyAccess = true)
    public static void aShipThatFailsItsFlightCheckIsRefused(GameTestHelper helper) {
        Yard y = new Yard(helper);
        try {
            ShipLayout dart = y.ship.design();
            for (int i = 0; i < 6; i++) y.p.getInventory().add(new ItemStack(Items.IRON_INGOT, 64));
            int iron = y.p.getInventory().countItem(Items.IRON_INGOT);
            Placed reactor = dart.of(ModuleKind.REACTOR).get(0);
            for (ShipLayout bad : List.of(dart.remove(reactor), dart.place(new Placed("plate", 0, 2, 6)), dart.place(new Placed("wing", 9, 9, 9)),
                    dart.place(new Placed("plating", 1, 2, 2)).place(new Placed("plating", 3, 2, 2)), dart.with(ShipPart.FAR_DRIVE),
                    dart.place(new Placed("nobody:knows", 2, 2, 4)), ShipLayout.empty("Nothing"))) {
                helper.assertTrue(FlightCheck.error(FlightCheck.of(bad, Set.of())).isPresent(), "It has an error: " + bad.encode());
                helper.assertTrue(!y.refit(bad), "Refused by the server: " + bad.encode());
            }
            helper.assertTrue(y.ship.design().equals(dart) && y.p.getInventory().countItem(Items.IRON_INGOT) == iron, "The ship is as it was and nothing was paid");

            // Everyone and everything aboard keeps a place.
            ShipLayout big = dart.place(new Placed("hold", 2, 2, 3));
            y.pay(big);
            helper.assertTrue(y.refit(big), "A second hold: " + FlightCheck.of(big, Set.of()));
            for (int i = 0; i < 12; i++) y.ship.bay().setItem(i, new ItemStack(Items.DIAMOND, i + 1));
            helper.assertTrue(!y.refit(dart), "Twelve stacks don't fit nine slots");
            for (int i = 0; i < 6; i++) y.ship.bay().setItem(i, ItemStack.EMPTY);
            helper.assertTrue(y.refit(dart), "Six do");
            int kept = 0;
            for (int i = 0; i < y.ship.stats().rows() * 9; i++) kept += y.ship.bay().getItem(i).getCount();
            helper.assertTrue(kept == 7 + 8 + 9 + 10 + 11 + 12, "And all of them moved up into the hold that is left: " + kept);
            helper.assertTrue(y.level.getEntitiesOfClass(ItemEntity.class, y.ship.getBoundingBox().inflate(6), e -> e.getItem().is(Items.DIAMOND)).isEmpty(), "None fell out");
            y.ship.bay().clearContent();

            ShipLayout bus = wayfarer();
            y.pay(bus);
            helper.assertTrue(y.refit(bus), "Four seats");
            for (int i = 0; i < 3; i++) helper.assertTrue(helper.spawn(EntityType.PIG, new BlockPos(3, 3, 3)).startRiding(y.ship, true), "Three ride");
            helper.assertTrue(!y.refit(dart), "Three riders don't fit two seats");
            List.copyOf(y.ship.getPassengers()).forEach(net.minecraft.world.entity.Entity::discard);
            helper.assertTrue(y.refit(dart), "With them off it goes through");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_cost", timeoutTicks = 100, skyAccess = true)
    public static void whatComesOffComesBackInFull(GameTestHelper helper) {
        Yard y = new Yard(helper);
        try {
            ShipLayout dart = y.ship.design(), to = wayfarer();
            Map<String, Integer> cost = ShipCost.refit(dart, to).pay();
            TownGameTests.give(y.p, cost);
            helper.assertTrue(y.refit(to) && y.p.getInventory().isEmpty(), "Paid");
            helper.assertTrue(y.refit(to.withPaint(0x102030, 0xFFD65A).withName("Repainted")) && y.p.getInventory().isEmpty(), "Paint and a name are free");
            // A section painted its own way, and glow: free, and the ship keeps them.
            Placed nose = y.ship.design().of(ModuleKind.COCKPIT).get(0);
            ShipLayout coated = y.ship.design().withPaint(0x102030, 0xFFD65A, 0x40C0FF)
                    .withCoats(List.of(new ShipLayout.Coat(nose.x(), nose.y(), nose.z(), 0xB02A22, -1, -1)));
            helper.assertTrue(y.refit(coated) && y.p.getInventory().isEmpty(), "Sections and glow are free");
            helper.assertTrue(y.ship.design().equals(coated) && Voyage.Data.get(y.p.server).ship(y.p.getUUID()).orElseThrow().design().equals(coated),
                    "The body and the record keep the sections: " + y.ship.design().encode());
            helper.assertTrue(y.refit(dart) && y.has(cost), "All of it back: " + cost);
            y.p.getInventory().clearContent();
            // A full inventory: what has no room falls at the pilot's feet, and nothing is lost.
            TownGameTests.give(y.p, cost);
            helper.assertTrue(y.refit(to), "Again");
            for (int i = 0; i < y.p.getInventory().items.size(); i++) y.p.getInventory().items.set(i, new ItemStack(Items.DIRT, 64));
            helper.assertTrue(y.refit(dart), "Off again with no room for it");
            var fallen = y.level.getEntitiesOfClass(ItemEntity.class, y.p.getBoundingBox().inflate(6));
            for (var e : cost.entrySet()) {
                int n = fallen.stream().filter(f -> f.getItem().is(item(e.getKey()))).mapToInt(f -> f.getItem().getCount()).sum();
                helper.assertTrue(n == e.getValue(), e.getKey() + " at the pilot's feet: " + n);
            }
            fallen.forEach(net.minecraft.world.entity.Entity::discard);
            y.p.getInventory().clearContent();
            // A ship made again at half price owes the other half, and a save keeps count of it.
            Voyage.Data d = Voyage.Data.get(y.p.server);
            var rec = d.ship(y.p.getUUID()).orElseThrow();
            d.putShip(rec.withOwed(cost));
            Voyage.Data read = Voyage.Data.FACTORY.deserializer().apply(d.save(new net.minecraft.nbt.CompoundTag(), y.level.registryAccess()), y.level.registryAccess());
            helper.assertTrue(read.ship(y.p.getUUID()).orElseThrow().owed().equals(cost), "What it owes is saved");
            TownGameTests.give(y.p, cost);
            helper.assertTrue(y.refit(to) && y.refit(dart) && y.p.getInventory().isEmpty(), "What it owes is not given back");
            helper.assertTrue(d.ship(y.p.getUUID()).orElseThrow().owed().isEmpty(), "And is then settled");
            y.p.setGameMode(GameType.CREATIVE);
            helper.assertTrue(y.refit(to) && y.refit(dart) && y.p.getInventory().isEmpty(), "In creative nothing is taken and nothing is given");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_two", timeoutTicks = 100, skyAccess = true)
    public static void twoPlayersShipsAreTheirOwn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer a = TestPlayers.mock(helper), b = TestPlayers.mock(helper);
        ShipEntity one = ShipTools.forTestsShip(a, level, helper.absolutePos(new BlockPos(1, 2, 1)), wayfarer());
        ShipEntity two = ShipTools.forTestsShip(b, level, helper.absolutePos(new BlockPos(5, 2, 5)), ShipLayout.starter(Hull.ARK));
        try {
            // What a client is sent about each body is that player's layout, and the model it draws comes from that alone.
            for (var e : Map.of(one, a, two, b).entrySet()) {
                ShipLayout own = Voyage.Data.get(level.getServer()).ship(e.getValue().getUUID()).orElseThrow().design();
                var sent = e.getKey().getEntityData().getNonDefaultValues();
                helper.assertTrue(sent != null && sent.stream().anyMatch(v -> own.encode().equals(v.value())), "The client is told the layout on the record");
                helper.assertTrue(ShipMesh.model(ShipLayout.decode(own.encode()).orElseThrow()) == e.getKey().model(), "And draws that ship");
            }
            helper.assertTrue(one.model() != two.model() && one.model().faces().size() != two.model().faces().size(), "Two different ships");
        } finally {
            one.discard();
            two.discard();
            var d = Voyage.Data.get(level.getServer());
            Voyage.forTestsForget(level.getServer(), new UUID(0, 0), List.of(a.getUUID(), b.getUUID()));
            helper.assertTrue(d.ship(a.getUUID()).isEmpty(), "Forgotten");
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_save")
    public static void anOldSaveLoadsWithItsShipsIntact(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.27.0-modules").resolve("world").resolve("primordia_voyage.snbt"));
        CompoundTag up = SaveFormats.VOYAGE.upgrade(old.getInt("DataVersion"), old.copy());
        helper.assertTrue(up.toString().equals(SaveFormats.VOYAGE.upgrade(old.getInt("DataVersion"), old.copy()).toString()), "The same twice");
        Voyage.Data d = Voyage.Data.FACTORY.deserializer().apply(old.copy(), helper.getLevel().registryAccess());
        UUID owner = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{1009357959, 401689706, -1154886747, -26795535});
        var ark = d.ship(owner).orElseThrow();
        ShipLayout expected = ShipLayout.from(ShipDesign.decode("s3|Long walk|ark|far_drive|long_tank|deep_hold|plating,fuel_scoop|seeker,ward_shield,lift_beam|2e3440,d8a23a").orElseThrow());
        helper.assertTrue(ark.design().equals(expected) && ark.design().name().equals("Long walk"), "The Ark, as modules");
        helper.assertTrue(ark.design().belt().equals(List.of(ShipPart.SEEKER, ShipPart.WARD_SHIELD, ShipPart.LIFT_BEAM)), "Its belt in the same order");
        helper.assertTrue(ark.energy() == 5 && ark.charge() == 45 && ark.generation() == 7 && !ark.crippled(), "Its energy to the hundredth, and its body");
        helper.assertTrue(d.specimens(owner).size() == 1 && d.specimens(owner).get(0).name().equals("Pig"), "The pig is still aboard");
        ShipStats s = ark.stats();
        helper.assertTrue(s.seats() == 6 && s.cargo() == 36 && s.hull() == 150 && s.tank() == 6 && s.speed() == 13 - 2 - 2 - 1 && s.ring() == 2, "The numbers it had: " + s);
        var scout = d.ship(net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{21, 22, 23, 24})).orElseThrow();
        helper.assertTrue(scout.crippled() && scout.owed().isEmpty() && scout.stats().seats() == 4 && scout.stats().speed() == 26, "A wrecked Dart is a crippled one: " + scout.stats());
        helper.assertTrue(d.ship(net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{31, 32, 33, 34})).orElseThrow().design().equals(ShipLayout.starter(Hull.HAULER)),
                "One with no design is its hull's starter");

        // The body in the world, saved by 0.27.0 with cargo in its bay.
        ShipEntity body = Voyage.SHIP.get().create(helper.getLevel());
        CompoundTag tag = new CompoundTag();
        body.bay().setItem(4, new ItemStack(Items.DIAMOND, 5));
        body.saveWithoutId(tag);
        tag.putString("Hull", "ark");
        tag.putString("Design", "s3|Long walk|ark|far_drive|long_tank|deep_hold|plating,fuel_scoop|seeker,ward_shield,lift_beam|2e3440,d8a23a");
        ShipEntity again = Voyage.SHIP.get().create(helper.getLevel());
        again.load(tag);
        helper.assertTrue(again.design().equals(expected) && again.bay().countItem(Items.DIAMOND) == 5 && again.getMaxHealth() == 150, "The body too, its cargo with it");
        tag.remove("Design");
        ShipEntity older = Voyage.SHIP.get().create(helper.getLevel());
        older.load(tag);
        helper.assertTrue(older.design().equals(ShipLayout.starter(Hull.ARK)), "And one from before the Ship Editor");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_content")
    public static void modulesLoadAndSyncAsContent(GameTestHelper helper) {
        var report = ContentPipeline.INSTANCE.report("ship_modules").orElseThrow();
        helper.assertTrue(report.problems().isEmpty() && report.loaded() == Modules.BUNDLED.size(), "Every module file loads: " + report.summary());
        helper.assertTrue(ContentPipeline.INSTANCE.syncPayload().content().get("ship_modules").isEmpty(), "A client has the mod's own modules, so none are sent");
        for (var e : Modules.all().entrySet()) for (String id : e.getValue().cost().keySet())
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)),
                    e.getKey() + " costs an item there is: " + id);
        helper.succeed();
    }

    // ---- bigger ships -----------------------------------------------------------------------------------------

    private static final ShipLayout GUNSHIP = ShipLayout.decode("m1|Gunship|-,-|ward_shield,pulse_cannon|heavy_gear=201,205;tool_mount=203;far_drive=210;gale_engine=111,311,221;twin_reactor=211;"
            + "truss=112,312,113,213;tank=212;wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
    static final ShipLayout HAVEN = ShipLayout.decode("m1|Haven|-,-|ward_shield|heavy_gear=101,301,206;tool_mount=204;nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;"
            + "great_reactor=211;wing=9124,512;great_hold=112,312;cabin=212,213,214,215,216;pen=114;bay_door=314;hardpoint=116,316;bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144").orElseThrow();

    private static void unlockFinds(ServerPlayer p) {
        for (String find : List.of("ring2", "outpost", dev.primordia.core.voyage.VoidRules.CORSAIR_FIND)) Voyage.Data.get(p.server).addDrive(p.getUUID(), find);
    }

    @GameTest(template = "floor", batch = "shipyard_classes", timeoutTicks = 100, skyAccess = true)
    public static void biggerClassesOpenWithRank(GameTestHelper helper) {
        Yard y = new Yard(helper);
        try {
            unlockFinds(y.p);
            Deeds.forTestsRank(y.p, 3);
            y.pay(GUNSHIP);
            helper.assertTrue(Deeds.rank(y.p) == 3 && !y.refit(GUNSHIP), "No class B ship below rank 4");
            Deeds.forTestsRank(y.p, 4);
            helper.assertTrue(y.refit(GUNSHIP) && y.ship.design().shipClass() == ShipClass.B && y.ship.stats().seats() == 9, "At rank 4 it is built");
            y.p.getInventory().clearContent();
            y.pay(HAVEN);
            helper.assertTrue(!y.refit(HAVEN) && y.ship.design().equals(GUNSHIP), "No class C ship at rank 4");
            Deeds.forTestsRank(y.p, 7);
            helper.assertTrue(y.refit(HAVEN) && y.ship.design().shipClass() == ShipClass.C && y.ship.stats().seats() == 12, "At rank 7 it is built");
            helper.assertTrue(y.ship.getBbWidth() == 7 && y.ship.getBbHeight() == 5, "Its body is as big as one gets: " + y.ship.getBbWidth() + " by " + y.ship.getBbHeight());
        } finally {
            Deeds.forTestsForget(y.p.server, y.p.getUUID(), y.town.id());
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The First ship guide played to its end with what the Shipyard offers at each step, left and taken up again, then the build. */
    @GameTest(template = "floor", batch = "shipyard_first", timeoutTicks = 100, skyAccess = true)
    public static void theFirstShipGuideEndsInAShip(GameTestHelper helper) {
        Yard y = new Yard(helper);
        try {
            var found = Voyage.found(y.p);
            ShipLayout was = y.ship.design(), now = was;
            helper.assertTrue(Voyage.forTestsLearnt(y.p).getList("Steps", 8).isEmpty() && Voyage.forTestsLearnt(y.p).getList("New", 8).isEmpty(), "Nothing done, and nothing new the first time");
            Voyage.forTestsLearn(y.p, "nonsense");
            for (FirstShip.Step step : FirstShip.Step.values()) {
                helper.assertTrue(FirstShip.next(steps(y.p)).orElseThrow() == step, "Next is " + step + ": " + steps(y.p));
                switch (step) {
                    case SNAP -> {
                        ShipGoals.Help best = ShipGoals.of(ShipGoals.Goal.FASTER, now).stream().filter(h -> h.needs().isEmpty() && h.swaps().isEmpty()
                                && FlightCheck.available(Modules.get(h.id()).orElseThrow(), found)).findFirst().orElseThrow();
                        now = now.place(Snap.points(now, best.id(), 0, false).get(0));
                        helper.assertTrue(ShipStats.of(now).speed() > ShipStats.of(was).speed(), "Faster with the " + best.id());
                    }
                    case BREAK -> {
                        now = now.remove(now.of(ModuleKind.GEAR).get(0));
                        helper.assertTrue(!FlightCheck.flies(now, found), "The flight check objects");
                    }
                    case FIX -> {
                        var issue = FlightCheck.error(FlightCheck.of(now, found)).orElseThrow();
                        String add = dev.primordia.core.voyage.ship.ShipFixes.of(issue, now, found, was).orElseThrow().module();
                        now = now.place(Snap.points(now, add, 0, false).get(0));
                        helper.assertTrue(FlightCheck.flies(now, found), "Put right: " + FlightCheck.of(now, found));
                    }
                    case PAINT -> now = now.withPaint(0x3A5AA8, now.trimPaint());
                    case BUILD -> {
                        y.pay(now);
                        helper.assertTrue(y.refit(now) && y.ship.design().equals(now), "Built");
                    }
                    default -> { }
                }
                Voyage.forTestsLearn(y.p, step.id());
                if (step == FirstShip.Step.FIX) {
                    Voyage.forTestsLearn(y.p, "off");
                    helper.assertTrue(Voyage.forTestsLearnt(y.p).getBoolean("Off"), "Put away");
                    Voyage.forTestsLearn(y.p, "on");
                    helper.assertTrue(!Voyage.forTestsLearnt(y.p).getBoolean("Off") && steps(y.p).size() == 5, "And taken up where it was left");
                }
            }
            helper.assertTrue(FirstShip.next(steps(y.p)).isEmpty(), "All done");
            Voyage.forTestsLearn(y.p, "again");
            helper.assertTrue(steps(y.p).isEmpty(), "The Journal starts it over");

            // A find opens modules: they are new once, until looked at.
            Voyage.Data.get(y.p.server).addDrive(y.p.getUUID(), "ring2");
            var fresh = Voyage.forTestsLearnt(y.p).getList("New", 8);
            helper.assertTrue(fresh.toString().contains("far_drive"), "The Far drive is new: " + fresh);
            Voyage.forTestsLearn(y.p, "looked:far_drive");
            helper.assertTrue(!Voyage.forTestsLearnt(y.p).getList("New", 8).toString().contains("\"far_drive\""), "Until it was looked at");

            // Eight palettes kept with the player's ships; nonsense keeps nothing.
            Voyage.forTestsLearn(y.p, "palette:2=203040,-,40c0ff");
            Voyage.forTestsLearn(y.p, "palette:9=203040,-,-");
            Voyage.forTestsLearn(y.p, "palette:4=zz,-,-");
            var pals = Voyage.forTestsLearnt(y.p).getList("Palettes", 8);
            helper.assertTrue(pals.size() == 8 && pals.getString(2).equals("203040,-,40c0ff") && pals.stream().filter(t -> !t.getAsString().isEmpty()).count() == 1, "One palette kept: " + pals);
            Voyage.forTestsLearn(y.p, "palette:2=");
            helper.assertTrue(Voyage.forTestsLearnt(y.p).getList("Palettes", 8).getString(2).isEmpty(), "And emptied again");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    private static List<String> steps(net.minecraft.server.level.ServerPlayer p) {
        return Voyage.forTestsLearnt(p).getList("Steps", 8).stream().map(net.minecraft.nbt.Tag::getAsString).toList();
    }

    /** A pilot's game that says the ship has turned right round in a tick, over and over, is held to what the ship can do. */
    @GameTest(template = "floor", batch = "shipyard_turn", timeoutTicks = 200, skyAccess = true)
    public static void aShipIsNotSpunByItsPilotsGame(GameTestHelper helper) {
        Yard y = new Yard(helper);
        double cap = ShipStats.of(y.ship.design()).turn() / 20;
        double[] turned = {0, 0};
        int[] ticks = {0};
        Voyage.board(y.p, y.pad);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(y.ship.getControllingPassenger() == y.p, "At the helm"))
                .thenIdle(3)
                .thenExecuteFor(40, () -> {
                    double yaw = y.ship.getYRot();
                    if (ticks[0]++ > 0) turned[0] += Math.abs(dev.primordia.core.voyage.ship.SteerRules.wrap(yaw - turned[1]));
                    turned[1] = yaw;
                    y.ship.setYRot((float) yaw + 179);
                })
                .thenExecute(() -> {
                    try {
                        // A second's worth saved up, and then one and a half times its rate.
                        helper.assertTrue(turned[0] > 10 && turned[0] <= cap * 1.5 * 61, "Held: " + turned[0] + " at " + cap + " a tick");
                    } finally {
                        y.p.stopRiding();
                        y.cleanUp();
                    }
                })
                .thenSucceed();
    }

    /** Messages that come together after a pause may carry a ship as far as it could have flown, and no farther. */
    @GameTest(template = "floor", batch = "shipyard_reach", timeoutTicks = 200, skyAccess = true)
    public static void aShipIsNotThrownBackByAPause(GameTestHelper helper) {
        Yard y = new Yard(helper);
        Voyage.board(y.p, y.pad);
        double[] from = new double[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(y.ship.getControllingPassenger() == y.p, "At the helm"))
                .thenExecute(() -> y.ship.setPos(y.ship.position().add(0, 30, 0)))
                .thenIdle(45)
                .thenExecute(() -> {
                    try {
                        double full = y.ship.fullSpeed(false), reach = y.ship.reach();
                        helper.assertTrue(reach > 10 && reach <= full * 1.2 * 40 + 1e-6, "Two seconds' flight saved up: " + reach + " at " + full);
                        // Nobody's game answered the teleports that brought them here, and until then nothing they send counts.
                        for (int i = 0; i < 200; i++) y.p.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(i));
                        y.p.connection.resetPosition();
                        y.p.connection.tick();
                        from[0] = y.ship.getZ();
                        fly(y, reach - 1);
                        helper.assertTrue(Math.abs(y.ship.getZ() - from[0] - reach + 1) < 0.01, "Let through: " + (y.ship.getZ() - from[0]) + " of " + (reach - 1));
                        y.ship.setPos(y.ship.getX(), y.ship.getY(), from[0]);
                        y.p.connection.tick();
                        fly(y, reach + 8);
                        helper.assertTrue(Math.abs(y.ship.getZ() - from[0]) < 0.01, "Not that far: " + (y.ship.getZ() - from[0]));
                    } finally {
                        y.p.stopRiding();
                        y.cleanUp();
                    }
                })
                .thenSucceed();
    }

    /** A boost is the pilot's, in the air, for a little energy, and not twice in a row. */
    @GameTest(template = "floor", batch = "shipyard_boost", timeoutTicks = 200, skyAccess = true)
    public static void aPilotBoosts(GameTestHelper helper) {
        Yard y = new Yard(helper);
        Voyage.board(y.p, y.pad);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(y.ship.getControllingPassenger() == y.p, "At the helm"))
                .thenExecute(() -> {
                    try {
                        y.ship.setOnGround(true);
                        helper.assertTrue(!y.ship.boost(y.p), "Not on the ground");
                        y.ship.setPos(y.ship.position().add(0, 30, 0));
                        y.ship.setOnGround(false);
                        int had = dev.primordia.neoforge.voyage.ShipTools.energy(y.ship);
                        helper.assertTrue(had >= 10 && y.ship.boost(y.p) && y.ship.boosting(), "Boosts, with " + had);
                        helper.assertTrue(dev.primordia.neoforge.voyage.ShipTools.energy(y.ship) == had - 10, "For a tenth of a unit");
                        helper.assertTrue(!y.ship.boost(y.p) && y.ship.boostReady() == 0, "Not again yet");
                    } finally {
                        y.p.stopRiding();
                        y.cleanUp();
                    }
                })
                .thenSucceed();
    }

    /** What the pilot's game would send for a ship this much farther along. */
    private static void fly(Yard y, double along) {
        double z = y.ship.getZ();
        y.ship.setPos(y.ship.getX(), y.ship.getY(), z + along);
        var msg = new net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket(y.ship);
        y.ship.setPos(y.ship.getX(), y.ship.getY(), z);
        y.p.connection.handleMoveVehicle(msg);
    }

    /** The deck round a real pad: the first one free, then what stops a build on it, the button that lays it, and a ship with no room. */
    @GameTest(template = "floor", batch = "shipyard_deck", timeoutTicks = 100, skyAccess = true)
    public static void aShipIsBuiltOnAClearDeck(GameTestHelper helper) {
        Yard y = new Yard(helper);
        // High over the town, on its land: plates hang in the air.
        BlockPos pad = y.pad.above(20), tree = pad.offset(2, 1, 0);
        var town = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, y.town.id());
        ShipClass a = ShipClass.A, b = ShipClass.B;
        try {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                var chunk = new net.minecraft.world.level.ChunkPos((pad.getX() >> 4) + x, (pad.getZ() >> 4) + z);
                if (dev.primordia.neoforge.claim.Claims.ownerAt(y.p.server, y.level.dimension(), chunk.getMiddleBlockPosition(0)).isEmpty())
                    dev.primordia.neoforge.claim.Claims.claim(y.p.server, dev.primordia.neoforge.claim.Claims.chunk(y.level.dimension(), chunk.getMiddleBlockPosition(0)), town, 0, null);
            }
            // Up here is outside the test's floor, so nothing clears it between runs: a deck an earlier run left would join this one.
            int most = dev.primordia.core.voyage.ship.DeckRules.reach(ShipClass.C);
            for (BlockPos old : BlockPos.betweenClosed(pad.offset(-most, 0, -most), pad.offset(most, 0, most))) y.level.removeBlock(old, false);
            y.level.setBlockAndUpdate(pad, Voyage.LAUNCH_PAD.get().defaultBlockState());
            Voyage.forTestsSetPad(y.level, y.town.id(), pad);
            y.p.teleportTo(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 2.5);
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).missing() == 48 && Decks.forTestsState(y.p, pad, b).missing() == 120, "All of it is missing: " + Decks.forTestsState(y.p, pad, a));
            // A pad from before there were decks gets its first one when it is used. The ship is called to it.
            Voyage.forTestsUsePad(y.p, y.level, pad);
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).ready(), "The first deck is laid for nothing: " + Decks.forTestsState(y.p, pad, a));
            helper.assertTrue(y.ship.distanceToSqr(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 0.5) < 1 && y.ship.beside() == null, "The ship is on it");
            helper.assertTrue(y.level.getBlockState(pad.offset(3, 0, 3)).getValue(Decks.PlateBlock.PAINT) == Decks.PlateBlock.Paint.CORNER
                    && y.level.getBlockState(pad.offset(0, 0, 3)).getValue(Decks.PlateBlock.PAINT) == Decks.PlateBlock.Paint.RAMP, "Painted, with its way on where the player stood: " + y.level.getBlockState(pad.offset(3, 0, 3)) + " " + y.level.getBlockState(pad.offset(0, 0, 3)) + " player " + y.p.position().subtract(pad.getCenter()));

            // One plate gone: nothing happens to the ship, but nothing is built until it is back. It isn't free twice.
            y.level.removeBlock(pad.offset(1, 0, 1), false);
            y.pay(wayfarer());
            helper.assertTrue(!Voyage.refit(y.p, pad, wayfarer().encode()) && y.ship.design().equals(ShipLayout.starter(Hull.DART)), "Not on a deck with a hole");
            Voyage.forTestsUsePad(y.p, y.level, pad);
            Decks.forTestsPress(y.p, pad, a);
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).missing() == 1, "The free ones are used up");
            y.p.getInventory().add(new ItemStack(Decks.PLATE_ITEM.get(), 30));
            Decks.forTestsPress(y.p, pad, a);
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).ready() && y.p.getInventory().countItem(Decks.PLATE_ITEM.get()) == 29, "One plate laid from the pocket");
            Decks.forTestsPress(y.p, pad, b);
            helper.assertTrue(Decks.forTestsState(y.p, pad, b).missing() == 72 - 29 && y.p.getInventory().countItem(Decks.PLATE_ITEM.get()) == 0, "As many as there are toward a bigger one: " + Decks.forTestsState(y.p, pad, b));

            // A ship that reaches out over a class C deck wants clear air there; one from before class C grew doesn't.
            BlockPos beyond = pad.offset(3, 2, 12);
            int free = Decks.forTestsFar(y.p, pad).blocked();
            y.level.setBlockAndUpdate(beyond, Blocks.STONE.defaultBlockState());
            helper.assertTrue(Decks.forTestsFar(y.p, pad).blocked() == free + 1 && Decks.forTestsState(y.p, pad, ShipClass.C).blocked() == 0, "Only in the way of the biggest");
            y.level.removeBlock(beyond, false);

            // A tree on it is in the way, and nobody cuts it but the player.
            for (int i = 0; i < 5; i++) y.level.setBlockAndUpdate(tree.above(i), Blocks.OAK_LOG.defaultBlockState());
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).blocked() == 5 && !Voyage.refit(y.p, pad, wayfarer().encode()), "Not under a tree");
            // Called back all the same, the ship stands beside it, on ground, and still counts as here.
            y.ship.teleportTo(pad.getX() + 300, pad.getY(), pad.getZ());
            Voyage.recall(y.ship, y.level, pad);
            helper.assertTrue(y.level.getBlockState(tree).is(Blocks.OAK_LOG) && y.level.noBlockCollision(y.ship, y.ship.getBoundingBox()), "The tree stays, and the ship isn't in it");
            boolean found = pad.equals(y.ship.beside());
            if (found) {
                helper.assertTrue(!y.level.noBlockCollision(y.ship, y.ship.getBoundingBox().move(0, -0.2, 0)), "On the ground: " + y.ship.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(pad)));
                var saved = new net.minecraft.nbt.CompoundTag();
                y.ship.addAdditionalSaveData(saved);
                var copy = Voyage.SHIP.get().create(y.level);
                copy.readAdditionalSaveData(saved);
                helper.assertTrue(pad.equals(copy.beside()), "And it is still so after a restart");
                Voyage.board(y.p, pad);
                helper.assertTrue(y.p.getVehicle() == y.ship, "Board still leads to it");
                y.p.stopRiding();
                y.p.teleportTo(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 2.5);
            }
            // Water where a plate goes is in the way too: a deck drains nothing.
            y.level.setBlockAndUpdate(pad.offset(-1, 0, -1), Blocks.WATER.defaultBlockState());
            helper.assertTrue(Decks.forTestsState(y.p, pad, a).blocked() == 6 && Decks.forTestsState(y.p, pad, a).missing() == 0, "Water is in the way: " + Decks.forTestsState(y.p, pad, a));
            y.level.setBlockAndUpdate(pad.offset(-1, 0, -1), Decks.PLATE.get().defaultBlockState());
            // The tree gone, it is built, on the deck.
            for (int i = 0; i < 5; i++) y.level.removeBlock(tree.above(i), false);
            helper.assertTrue(found && Voyage.refit(y.p, pad, wayfarer().encode()) && y.ship.design().equals(wayfarer()), "Cleared, it is built: " + found);
            helper.assertTrue(y.ship.beside() == null && y.ship.distanceToSqr(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 0.5) < 1, "Back on the pad");
        } finally {
            for (BlockPos q : BlockPos.betweenClosed(pad.offset(-7, 0, -7), pad.offset(7, 6, 7))) y.level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A ship from before every ship needed a docking collar: it is flown as ever, and its next refit has to bring one. */
    @GameTest(template = "floor", batch = "shipyard_collar", timeoutTicks = 100, skyAccess = true)
    public static void aShipWithNoCollarFliesOnUntilItIsRefitted(GameTestHelper helper) {
        ShipLayout was = ShipLayout.from(dev.primordia.core.voyage.ShipDesign.starter(Hull.DART));
        Yard y = new Yard(helper, was);
        try {
            helper.assertTrue(was.of(dev.primordia.core.voyage.ship.ModuleKind.COLLAR).isEmpty() && y.ship.design().equals(was), "It has none");
            helper.assertTrue(y.p.startRiding(y.ship, true) && y.ship.getControllingPassenger() == y.p, "Its pilot flies it");
            y.p.stopRiding();
            ShipLayout named = was.withName("Same as ever"), docks = named.place(new Placed("docking_collar", 3, 1, 4));
            y.pay(docks);
            helper.assertTrue(!y.refit(named) && y.ship.design().equals(was), "No refit without one");
            helper.assertTrue(y.refit(docks) && y.ship.design().equals(docks), "With one it is built");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_roof", timeoutTicks = 100, skyAccess = true)
    public static void aShipWithNoRoomIsLiftedAndLosesNothing(GameTestHelper helper) {
        Yard y = new Yard(helper);
        List<BlockPos> roof = new java.util.ArrayList<>();
        try {
            unlockFinds(y.p);
            Deeds.forTestsRank(y.p, 4);
            // High enough that nothing of the town is in the way, with no pad under it and a roof four blocks over it: room for a low ship, and for nothing higher.
            BlockPos over = y.pad.above(14);
            ShipLayout low = new ShipLayout("Low", y.ship.design().modules().stream().filter(m -> m.y() < 2).toList(), List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
            low = low.place(dev.primordia.core.voyage.ship.Snap.points(low, "light_tank", 0, false).stream().filter(m -> m.y() == 1).findFirst().orElseThrow());
            y.pay(low);
            helper.assertTrue(y.refit(low), "A Dart with nothing on top: " + FlightCheck.of(low, Set.of()));
            y.p.getInventory().clearContent();
            y.ship.teleportTo(over.getX() + 0.5, over.getY(), over.getZ() + 0.5);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) roof.add(over.offset(x, 4, z));
            roof.forEach(b -> y.level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
            y.ship.bay().setItem(3, new ItemStack(Items.DIAMOND, 7));
            helper.assertTrue(!y.ship.settle(), "The low ship has room under it: " + y.ship.getBbHeight() + " at " + (y.ship.getY() - over.getY()));
            y.pay(GUNSHIP);
            // The refit is made as the pad makes it; the pad itself is too far down.
            y.ship.setNoGravity(true);
            Voyage.forTestsSetPad(y.level, y.town.id(), over.below());
            y.p.teleportTo(over.getX() + 0.5, over.getY(), over.getZ() + 2.5);
            helper.assertTrue(Voyage.refit(y.p, over.below(), GUNSHIP.encode()), "Refitted under the roof");
            helper.assertTrue(y.ship.settle(), "It has to move");
            helper.assertTrue(y.level.noBlockCollision(y.ship, y.ship.getBoundingBox()) && y.ship.getY() >= over.getY() + 5 && y.ship.getY() <= over.getY() + ShipEntity.LIFT, "Up over the roof: " + (y.ship.getY() - over.getY()));
            helper.assertTrue(y.ship.isAlive() && y.ship.bay().countItem(Items.DIAMOND) == 7 && y.ship.design().equals(GUNSHIP), "With everything aboard");
            helper.assertTrue(!y.ship.settle(), "And there it stays");
            y.pay(GUNSHIP.withName("Again"));
            helper.assertTrue(Voyage.refit(y.p, over.below(), GUNSHIP.withName("Again").encode()), "It still counts as on the pad");
            y.p.teleportTo(over.getX() + 0.5, over.getY(), over.getZ() + 40.5);
            Voyage.board(y.p, over.below());
            helper.assertTrue(!y.p.isPassenger(), "Nobody boards from far away");
            y.p.teleportTo(over.getX() + 0.5, over.getY(), over.getZ() + 2.5);
            Voyage.board(y.p, over.below());
            helper.assertTrue(y.p.getVehicle() == y.ship, "From the pad under the roof, Board takes its pilot up to it");
        } finally {
            roof.forEach(b -> y.level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
            Deeds.forTestsForget(y.p.server, y.p.getUUID(), y.town.id());
            y.cleanUp();
        }
        helper.succeed();
    }

    /**
     * A ship that comes down on a small deck over lower ground stands dead still, with nobody aboard, with its pilot aboard and
     * after they got off. Its ramp opens once, stays open, lies on that ground and holds a player.
     */
    @GameTest(template = "floor", batch = "shipyard_ramp", timeoutTicks = 300, skyAccess = true)
    public static void aLandedShipsRampOpensOnceAndHoldsAPlayer(GameTestHelper helper) {
        Yard y = new Yard(helper);
        // Clear of the town: a deck five blocks wide, a block over the ground round it, which has a slab here and there.
        BlockPos deck = y.pad.above(20);
        List<BlockPos> laid = new java.util.ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(deck.offset(-9, -1, -9), deck.offset(9, -1, 9))) laid.add(b.immutable());
        for (BlockPos b : BlockPos.betweenClosed(deck.offset(-2, 0, -2), deck.offset(2, 0, 2))) laid.add(b.immutable());
        laid.forEach(b -> y.level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
        // The same slabs wherever in the world this runs: with one halfway along it, a ramp rightly rests on that, its foot in the air.
        for (BlockPos b : BlockPos.betweenClosed(deck.offset(-9, 0, -9), deck.offset(9, 0, 9))) if (y.level.getBlockState(b).isAir() && Math.floorMod(b.getX() - deck.getX() + 2 * (b.getZ() - deck.getZ()), 5) == 0) {
            y.level.setBlockAndUpdate(b, Blocks.STONE_SLAB.defaultBlockState());
            laid.add(b.immutable());
        }
        Runnable end = () -> {
            laid.forEach(b -> y.level.setBlock(b, Blocks.AIR.defaultBlockState(), 2));
            y.cleanUp();
        };
        y.ship.teleportTo(deck.getX() + 0.5, deck.getY() + 3, deck.getZ() + 0.5);
        y.ship.setOnGround(false);
        int[] ticks = {0, 0};
        float[] was = {-1};
        net.minecraft.world.phys.Vec3[] stood = {null};
        helper.onEachTick(() -> {
            if (ticks[0] < 0) return;
            try {
                if (++ticks[0] > 260) helper.fail("Its ramp never opened: " + y.ship.ramp(1) + ", " + y.ship.position().subtract(deck.getCenter()));
                if (was[0] < 0) {
                    // It is shut on the way down, and starts to open as the ship lands.
                    if (y.ship.landed() && y.ship.getY() < deck.getY() + 1.01) {
                        was[0] = 1;
                        stood[0] = y.ship.position();
                    }
                    return;
                }
                float now = y.ship.ramp(1);
                helper.assertTrue(y.ship.onGround() && y.ship.landed() && now <= was[0], "It stands, and its ramp only opens: " + was[0] + " to " + now);
                was[0] = now;
                helper.assertTrue(y.ship.position().equals(stood[0]) && y.ship.getYRot() == 0, "It stands still: " + y.ship.position().subtract(stood[0]) + ", turned " + y.ship.getYRot());
                if (now > 0) return;
                int t = ++ticks[1]; // and then it stays open
                if (t == 40) {
                    helper.assertTrue(y.p.startRiding(y.ship, true) && y.ship.getControllingPassenger() == y.p, "Its pilot gets in");
                    y.p.connection.resetPosition();
                }
                if (t >= 40 && t < 80) {
                    // As their game does: every tick it says where the ship is.
                    y.p.connection.tick();
                    fly(y, 0);
                }
                if (t == 80) y.p.stopRiding();
                if (t < 110) return;
                var ramps = y.ship.model().ramps();
                var lies = y.ship.lies();
                helper.assertTrue(!ramps.isEmpty() && lies.size() == ramps.size(), "It has a ramp, and it lies somewhere");
                for (int i = 0; i < ramps.size(); i++) {
                    var lie = lies.get(i);
                    helper.assertTrue(lie.gap() <= 0.3, "Its foot is on the ground: " + lie);
                    helper.assertTrue(ramps.get(i).hinge()[1] - lie.length() * Math.sin(Math.toRadians(lie.angle())) < 0.3, "Which is under the deck it stands on: " + lie);
                    double[] mid = ramps.get(i).spot(lie.reach() / 2, 0.5);
                    var step = dev.primordia.core.voyage.ship.HullWalk.walk(y.ship.footing(), new double[]{mid[0], mid[1] + 0.2, mid[2]}, new double[]{0, -3, 0}, 0.3, 1.8, 0.6, false);
                    helper.assertTrue(step.ground() && step.at()[1] < mid[1], "A player dropped on it stands on it: " + step.at()[1]);
                    var at = y.ship.position().add(new net.minecraft.world.phys.Vec3(step.at()[0], step.at()[1], step.at()[2]).yRot(-y.ship.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
                    helper.assertTrue(y.ship.distanceToHull(at) < 0.1, "The server knows they are on the ship: " + y.ship.distanceToHull(at));
                }
                helper.assertTrue(y.ship.footing().size() > y.ship.hull().size(), "It is part of what is walked on");
                // Off the ground it shuts, and holds nobody.
                y.ship.teleportTo(y.ship.getX(), y.ship.getY() + 30, y.ship.getZ());
                y.ship.setOnGround(false);
                ticks[0] = -1;
                helper.runAfterDelay(10, () -> {
                    try {
                        helper.assertTrue(!y.ship.landed() && y.ship.ramp(1) > 0 && y.ship.footing().size() == y.ship.hull().size(), "In the air it shuts: " + y.ship.ramp(1));
                    } finally {
                        end.run();
                    }
                    helper.succeed();
                });
            } catch (RuntimeException e) {
                ticks[0] = -1;
                end.run();
                throw e;
            }
        });
    }

    /** Fable's rule: only the pilot's view goes with the ship. */
    @GameTest(template = "floor", batch = "shipyard_views", timeoutTicks = 100, skyAccess = true)
    public static void aTurnNeverDragsARidersView(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), friend = TestPlayers.mock(helper);
        ShipEntity ship = ShipTools.forTestsShip(p, level, helper.absolutePos(new BlockPos(3, 20, 3)), GUNSHIP);
        try {
            for (ServerPlayer who : List.of(p, friend)) {
                NestBlock.hatch(who);
                dev.primordia.neoforge.stage.Stages.markCompleted(who, dev.primordia.core.stage.Stage.CIVILIZATION);
                who.startRiding(ship, true);
            }
            helper.assertTrue(ship.getControllingPassenger() == p && friend.getVehicle() == ship, "One flies and one rides");
            friend.setYRot(33);
            friend.setYHeadRot(33);
            for (int i = 0; i < 10; i++) {
                ship.tick();
                ship.setYRot(ship.getYRot() + 6);
                for (ServerPlayer who : List.of(p, friend)) ship.positionRider(who);
            }
            helper.assertTrue(friend.getYRot() == 33 && friend.getYHeadRot() == 33, "They still look where they did: " + friend.getYRot());
            helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(friend.yBodyRot - ship.getYRot())) < 0.01, "And sit the way the ship points");
        } finally {
            p.stopRiding();
            friend.stopRiding();
            ship.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_boxes", timeoutTicks = 100, skyAccess = true)
    public static void aShipIsHitAndBoardedByItsParts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        ShipEntity ship = ShipTools.forTestsShip(p, level, helper.absolutePos(new BlockPos(3, 20, 3)), GUNSHIP);
        try {
            NestBlock.hatch(p);
            List<ShipHitBox> used = java.util.Arrays.stream(ship.getParts()).filter(ShipHitBox::used).toList();
            helper.assertTrue(!used.isEmpty() && used.size() == ship.body().parts().size() && !ship.isPickable(), "It is hit by its parts: " + used.size());
            for (ShipHitBox b : ship.getParts()) helper.assertTrue(level.getEntityOrPart(b.getId()) == b, "A click finds each by its number");
            double far = used.stream().mapToDouble(b -> b.position().distanceTo(ship.position())).max().orElse(0);
            helper.assertTrue(far > 4, "They reach along the ship, past the box it moves as: " + far);
            // They go round with it.
            ShipHitBox end = used.stream().max(java.util.Comparator.comparingDouble(b -> b.position().distanceTo(ship.position()))).orElseThrow();
            var was = end.position().subtract(ship.position());
            ship.setYRot(ship.getYRot() + 180);
            ship.tick();
            var now = end.position().subtract(ship.position());
            helper.assertTrue(Math.abs(was.x + now.x) < 0.01 && Math.abs(was.z + now.z) < 0.01, "A turn takes them round: " + was + " " + now);
            float hull = ship.getHealth();
            helper.assertTrue(end.hurt(level.damageSources().magic(), 5) && ship.getHealth() < hull, "A hit on a part is one on the ship");
            helper.assertTrue(p.interactOn(end, InteractionHand.MAIN_HAND).consumesAction() && p.getVehicle() == ship, "And a click on one boards it");
            helper.assertTrue(end.getRootVehicle() == ship && end.isPassengerOfSameVehicle(p), "The crew's own shots pass it by");
        } finally {
            p.stopRiding();
            ship.discard();
            Voyage.forTestsForget(level.getServer(), new UUID(0, 0), List.of(p.getUUID()));
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "shipyard_power", timeoutTicks = 100, skyAccess = true)
    public static void pilotAndEngineerShareOutThePower(GameTestHelper helper) {
        Yard y = new Yard(helper);
        ServerPlayer friend = TestPlayers.mock(helper);
        int engines = PowerSystem.ENGINES.ordinal(), weapons = PowerSystem.WEAPONS.ordinal();
        try {
            ShipLayout to = wayfarer().place(new Placed("engine_station", 2, 2, 4)).withBelt(1, ShipPart.PULSE_CANNON);
            y.pay(to);
            helper.assertTrue(y.refit(to), "An engine station needs no rank: " + FlightCheck.of(to, Set.of()));
            ShipEntity s = y.ship;
            helper.assertTrue(y.p.startRiding(s, true) && friend.startRiding(s, true) && s.getControllingPassenger() == y.p, "Two aboard");
            double full = s.fullSpeed(false);
            helper.assertTrue(s.power().equals(s.powerWanted()) && full == s.stats().perTick(), "Every system has what it wants, and it flies as its numbers say");
            helper.assertTrue(ShipTools.shiftPower(y.p, engines, false) && s.fullSpeed(false) < full, "The pilot takes a pip from the engines");
            helper.assertTrue(ShipTools.shiftPower(y.p, engines, true) && ShipTools.shiftPower(y.p, engines, true) && s.fullSpeed(false) > full, "And pushes them past full");

            PowerRules.Sharing shared = s.power();
            helper.assertTrue(s.seatOf(friend) == 1 && !s.engineer(friend) && !ShipTools.shiftPower(friend, engines, false) && s.power().equals(shared), "A gunner can't");
            for (int i = 0; i < 9 && s.seatOf(friend) != s.stationSeat(); i++) helper.assertTrue(ShipTools.nextSeat(friend), "On to the next seat");
            helper.assertTrue(s.engineer(friend) && ShipTools.shiftPower(friend, engines, false), "At the engine station they can");
            helper.assertTrue(!ShipTools.nextSeat(y.p) && s.seatOf(y.p) == 0, "The helm stays the owner's");
            helper.assertTrue(!ShipTools.shiftPower(friend, 9, true) && !ShipTools.shiftPower(friend, -1, true), "There are five systems");
            for (int i = 0; i < 40; i++) ShipTools.shiftPower(friend, i % 5, true);
            helper.assertTrue(s.power().sum() <= s.stats().powerMade(), "Never more than the reactor makes: " + s.power());
            while (ShipTools.shiftPower(friend, weapons, false)) ;
            helper.assertTrue(s.power().weapons() == 0 && s.powered().cooldown() <= 2, "With none, the guns are slow and not dead");

            shared = s.power();
            CompoundTag saved = new CompoundTag();
            s.saveWithoutId(saved);
            ShipEntity again = Voyage.SHIP.get().create(y.level);
            again.load(saved);
            helper.assertTrue(again.power().equals(shared), "Saved with the body");
            friend.stopRiding();
            helper.assertTrue(!ShipTools.shiftPower(friend, weapons, true), "Off the ship they can't");
            helper.assertTrue(friend.startRiding(s, true) && s.seatOf(friend) == 1, "The first free seat again");
        } finally {
            friend.stopRiding();
            y.cleanUp();
        }
        helper.succeed();
    }

    /** docs/shipyard.md, "Built around your body": a pilot too tall for the cockpit flies all the same, and a bigger cockpit holds them. */
    @GameTest(template = "floor", batch = "shipyard_cockpits", timeoutTicks = 100, skyAccess = true)
    public static void aCockpitIsBuiltForABody(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        ShipEntity ship = ShipTools.forTestsShip(p, helper.getLevel(), helper.absolutePos(new BlockPos(3, 20, 3)), ShipLayout.starter(dev.primordia.core.voyage.Hull.DART));
        try {
            NestBlock.hatch(p);
            dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
            p.startRiding(ship, true);
            helper.assertTrue(ship.getControllingPassenger() == p && !dev.primordia.core.craft.CraftRules.cramped(ship.pilotFit()), "A small body fits a plain cockpit: " + ship.pilotFit());
            dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.core.genome.GenomeEdits.reshape(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()), 2.6, 0.6).withParts(List.of(
                    new dev.primordia.core.genome.PartPlacement("primordia:leg_fast", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 3, true)))));
            double high = dev.primordia.neoforge.form.Movement.drawnHeight(p);
            helper.assertTrue(ship.getControllingPassenger() == p && dev.primordia.core.craft.CraftRules.cramped(ship.pilotFit()), "One " + high + " tall is hunched in it, and still flies: " + ship.pilotFit());
            ship.forTestsDress(dev.primordia.core.voyage.ship.CockpitFit.built(ship.design(), high));
            helper.assertTrue(!dev.primordia.core.craft.CraftRules.cramped(ship.pilotFit()), "One built for them holds them: " + ship.pilotFit() + " " + ship.design().encode());
        } finally {
            p.stopRiding();
            ship.discard();
        }
        helper.succeed();
    }
}
