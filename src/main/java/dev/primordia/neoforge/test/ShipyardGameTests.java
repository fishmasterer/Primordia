package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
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
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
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
import net.minecraft.world.level.GameType;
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
    private static final class Yard {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer p;
        final Tribe tribe;
        final Town town;
        final BlockPos pad;
        final ShipEntity ship;

        Yard(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            p = TestPlayers.mock(helper);
            tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            town = Towns.found(p, TownGameTests.hall(helper, p), "Slipway").orElseThrow();
            Stages.completeCurrent(p);
            p.setGameMode(GameType.SURVIVAL);
            pad = helper.absolutePos(new BlockPos(3, 1, 3));
            Voyage.forTestsSetPad(level, town.id(), pad);
            ship = ShipTools.forTestsShip(p, level, pad.above(), ShipLayout.starter(Hull.DART));
            ship.setNoGravity(true);
            p.teleportTo(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 2.5);
            p.getInventory().clearContent();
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
    private static ShipLayout wayfarer() {
        return ShipLayout.starter(Hull.DART).withName("Wayfarer").place(new Placed("ember_engine", 2, 2, 1)).place(new Placed("cabin", 2, 2, 2))
                .place(new Placed("tank", 2, 2, 3)).place(new Placed("landing_gear", 1, 0, 1)).withBelt(0, ShipPart.LIFT_BEAM);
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
            helper.assertTrue(friend.position().distanceTo(y.ship.position()) < 3 && seat.length == 3, "Aboard");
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
        helper.assertTrue(ark.energy() == 5 && ark.charge() == 45 && ark.generation() == 7 && !ark.wrecked(), "Its energy to the hundredth, and its body");
        helper.assertTrue(d.specimens(owner).size() == 1 && d.specimens(owner).get(0).name().equals("Pig"), "The pig is still aboard");
        ShipStats s = ark.stats();
        helper.assertTrue(s.seats() == 6 && s.cargo() == 36 && s.hull() == 150 && s.tank() == 6 && s.speed() == 13 - 2 - 2 - 1 && s.ring() == 2, "The numbers it had: " + s);
        var scout = d.ship(net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{21, 22, 23, 24})).orElseThrow();
        helper.assertTrue(scout.wrecked() && scout.stats().seats() == 4 && scout.stats().speed() == 26, "A wrecked Dart waits at its pad: " + scout.stats());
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
        helper.assertTrue(ContentPipeline.INSTANCE.syncPayload().content().get("ship_modules").size() == Modules.BUNDLED.size(), "And goes to clients");
        for (var e : Modules.all().entrySet()) for (String id : e.getValue().cost().keySet())
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)),
                    e.getKey() + " costs an item there is: " + id);
        helper.succeed();
    }
}
