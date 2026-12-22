package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Going inside a ship, and every way the ship can go from round you (Shipyard step 5). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class InteriorGameTests {
    private InteriorGameTests() {}

    private static ShipRecord record(ServerPlayer p) {
        return Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow();
    }

    private static boolean inside(ServerPlayer p, int plot) {
        return plot > 0 && Interiors.plotOf(p) == plot;
    }

    /** A free place in a plot's room, on its floor. */
    private static BlockPos spot(int plot) {
        Rooms.Corner c = Rooms.corner(plot);
        return new BlockPos(c.x() + 1, c.y() + 1, c.z() + 4);
    }

    private static ServerLevel rooms(ServerPlayer p) {
        return p.server.getLevel(Interiors.KEY);
    }

    @GameTest(template = "floor", batch = "inside_door", timeoutTicks = 100, skyAccess = true)
    public static void youGoInsideAShipAndOutAgain(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, stranger = TestPlayers.mock(helper);
        try {
            ShipEntity s = y.ship;
            var door = s.design().of(ModuleKind.BAY_DOOR).get(0);
            float[] o = ShipMesh.model(s.design()).origin();
            double cell = ShipLayout.PIXELS / 16.0;
            Vec3 at = s.position().add(new Vec3(o[0] / 16 + (door.x() + 0.5) * cell, o[1] / 16 + (door.y() + 0.5) * cell, o[2] / 16 + (door.z() + 0.5) * cell)
                    .yRot(-s.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
            Vec3 way = at.subtract(s.position()).multiply(1, 0, 1).normalize();
            p.teleportTo(at.x + way.x * 4, at.y - p.getEyeHeight(), at.z + way.z * 4);
            helper.assertTrue(Interiors.forTestsDoor(p, s, at.add(way)), "Looking at the bay door");
            helper.assertTrue(!Interiors.forTestsDoor(p, s, at.add(way).add(0, 6, 0)), "Not above it");

            helper.assertTrue(!Interiors.enter(stranger, s) && stranger.level() == y.level, "A stranger stays out");
            helper.assertTrue(record(p).plot() == 0 && Interiors.enter(p, s), "The owner goes in");
            int plot = record(p).plot();
            helper.assertTrue(inside(p, plot), "Into the ship's own plot");
            helper.assertTrue(Voyage.forTestsReload(p.server).ship(p.getUUID()).orElseThrow().plot() == plot, "Which is saved");
            ServerLevel in = rooms(p);
            Rooms.Corner c = Rooms.corner(plot);
            for (int x = -1; x <= Rooms.WIDE; x++) for (int yy = -1; yy <= Rooms.HIGH; yy++) for (int z = -1; z <= Rooms.LONG; z++) {
                Rooms.Piece piece = Rooms.piece(x, yy, z);
                helper.assertTrue(in.getBlockState(new BlockPos(c.x() + x, c.y() + yy, c.z() + z)).isAir() == (piece == null || piece == Rooms.Piece.FREE), "The shell is whole");
            }
            helper.assertTrue(in.noCollision(p), "With room to stand");
            BlockPos wall = new BlockPos(c.x(), c.y() + 2, c.z() + 2);
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            helper.assertTrue(!p.gameMode.destroyBlock(wall) && !in.getBlockState(wall).isAir(), "Nobody breaks it");
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var was = p.getRespawnPosition();
            p.setRespawnPosition(Interiors.KEY, spot(plot), 0, true, false);
            helper.assertTrue(java.util.Objects.equals(was, p.getRespawnPosition()), "Nobody wakes up in there");

            in.setBlockAndUpdate(spot(plot), Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) in.getBlockEntity(spot(plot))).setItem(0, new ItemStack(Items.DIAMOND, 5));
            p.teleportTo(in, c.x() - 5, c.y() + 40, c.z(), 0, 0);
            Interiors.forTestsSecond(p);
            helper.assertTrue(inside(p, plot) && Rooms.pieceAt(p.getBlockX(), p.getBlockY(), p.getBlockZ()) == Rooms.Piece.FREE, "Outside the walls is back by the door");

            s.setOnGround(true);
            helper.assertTrue(Interiors.leave(p, false) && p.level() == y.level && p.distanceTo(s) < 8 && !p.isPassenger(), "Out beside a ship that stands");

            s.setOnGround(false);
            helper.assertTrue(p.startRiding(s, true) && Interiors.enter(p, s) && inside(p, plot) && !p.isPassenger() && s.isAlive(), "In again from the seat, in flight");
            helper.assertTrue(((ChestBlockEntity) in.getBlockEntity(spot(plot))).getItem(0).getCount() == 5, "To what was left there");
            helper.assertTrue(Interiors.leave(p, false), "And out");
            Jumps.forTestsRemountNow(p.server);
            helper.assertTrue(p.getVehicle() == s, "Into a seat");

            Interiors.enter(p, s);
            for (int i = 0; i < s.stats().seats(); i++) helper.assertTrue(TestPlayers.mock(helper).startRiding(s, true), "Every seat is taken");
            helper.assertTrue(!Interiors.leave(p, false) && inside(p, plot), "Then you wait");
            helper.assertTrue(Interiors.leave(p, true) && p.level() == y.level && p.blockPosition().distManhattan(y.pad) < 5, "Or go to the pad");
        } finally {
            stranger.discard();
            y.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "inside_gone", timeoutTicks = 200, skyAccess = true)
    public static void nobodyIsLostInsideAShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        boolean handedOff = false;
        try {
            var d = Voyage.Data.get(p.server);
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            in.setBlockAndUpdate(spot(plot), Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) in.getBlockEntity(spot(plot))).setItem(0, new ItemStack(Items.DIAMOND, 5));

            helper.assertTrue(Hangars.forTestsStuck(p, y.pad).equals(java.util.Optional.of("voyage.inside.someone")), "A ship with someone inside isn't put away");
            // The ship is destroyed.
            y.ship.hurt(y.level.damageSources().genericKill(), 10000);
            helper.assertTrue(!y.ship.isAlive() && p.level() == y.level && p.distanceTo(y.ship) < 3, "Whoever was inside is at the wreck");
            var fell = y.level.getEntitiesOfClass(ItemEntity.class, new AABB(y.pad).inflate(8), e -> e.getItem().is(Items.DIAMOND));
            helper.assertTrue(fell.stream().mapToInt(e -> e.getItem().getCount()).sum() == 5, "With what the chest held");
            helper.assertTrue(in.getBlockState(spot(plot)).is(Blocks.CHEST) && ((ChestBlockEntity) in.getBlockEntity(spot(plot))).isEmpty(), "The chest stays, empty");
            fell.forEach(ItemEntity::discard);

            // Someone who logs in inside a wreck comes out.
            p.teleportTo(in, spot(plot).getX() + 1.5, spot(plot).getY(), spot(plot).getZ() + 0.5, 0, 0);
            Interiors.forTestsSecond(p);
            helper.assertTrue(p.level() == y.level && p.blockPosition().distManhattan(y.pad) < 5, "At the pad");

            // Made again, it has the same inside.
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            p.getInventory().clearContent();
            TownGameTests.give(p, ShipCost.rebuild(record(p).design()));
            helper.assertTrue(Voyage.build(p, y.pad, p.getUUID(), record(p).design().encode(), false), "Made again");
            ShipEntity again = Voyage.forTestsBody(p).orElseThrow();
            helper.assertTrue(Interiors.enter(p, again) && inside(p, plot) && in.getBlockState(spot(plot)).is(Blocks.CHEST), "With its chest");

            // The body can't be found: the door waits, then goes to the pad.
            again.discard();
            Interiors.forTestsSecond(p);
            helper.assertTrue(inside(p, plot) && !Interiors.leave(p, false) && inside(p, plot), "It waits");
            Interiors.forTestsWaited(p);
            helper.assertTrue(p.level() == y.level && p.blockPosition().distManhattan(y.pad) < 5, "Then the pad");

            // A ship in the hangar with something inside isn't scrapped.
            d.putShip(record(p).wreck());
            String dart = ShipLayout.starter(Hull.DART).encode();
            TownGameTests.give(p, ShipCost.of(ShipLayout.starter(Hull.DART)));
            helper.assertTrue(Voyage.build(p, y.pad, p.getUUID(), dart, true) && record(p).plot() == 0, "A new ship has no inside yet");
            helper.assertTrue(!Hangars.scrap(p, y.pad, 0, dart), "The chest is still in there");
            in.removeBlock(spot(plot), false);
            handedOff = true;
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Hangars.scrap(p, y.pad, 0, dart), "Cleared, it goes")).thenExecute(() -> {
                Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
                y.cleanUp();
            }).thenSucceed();
        } finally {
            if (!handedOff) y.cleanUp();
        }
    }

    @GameTest(template = "floor", batch = "inside_travel", timeoutTicks = 400, skyAccess = true)
    public static void whoeverIsInsideTravelsWithTheShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, friend = TestPlayers.mock(helper);
        ServerLevel end = p.server.getLevel(Level.END);
        dev.primordia.neoforge.team.Teams.useCharm(p, friend);
        dev.primordia.neoforge.team.Teams.useCharm(friend, p);
        helper.assertTrue(Interiors.enter(friend, y.ship) && p.startRiding(y.ship, true), "The friend inside, the owner at the helm");
        int plot = record(p).plot();
        helper.assertTrue(Jumps.carry(p, y.ship, end, new Vec3(0.5, 120, 0.5), 0, 0, 0).isPresent(), "Off to another world");
        helper.assertTrue(inside(friend, plot), "The friend is still inside");
        boolean[] asked = {false};
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(p.getVehicle() instanceof ShipEntity s && s.level() == end, "The owner sits there"))
                .thenExecute(() -> asked[0] = Interiors.leave(friend, false))
                .thenWaitUntil(() -> helper.assertTrue(friend.getVehicle() != null && friend.getVehicle() == p.getVehicle(), "The friend comes out where the ship is"))
                .thenExecute(() -> {
                    var s = (ShipEntity) p.getVehicle();
                    s.ejectPassengers();
                    s.discard();
                    dev.primordia.neoforge.team.Teams.leave(friend);
                    friend.discard();
                    p.teleportTo(y.level, y.pad.getX(), y.pad.getY() + 1, y.pad.getZ(), 0, 0);
                    y.cleanUp();
                }).thenSucceed();
    }
}
