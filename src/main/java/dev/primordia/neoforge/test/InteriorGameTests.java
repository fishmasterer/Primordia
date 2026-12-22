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
    private static BlockPos spot(ServerPlayer p, int plot) {
        Rooms.Corner c = Rooms.corner(plot);
        Rooms.Entry e = Rooms.of(record(p).design()).entry();
        for (BlockPos at : BlockPos.withinManhattan(BlockPos.containing(c.x() + e.x(), c.y() + e.y(), c.z() + e.z()), 3, 0, 3))
            if (Interiors.pieceAt(p.server, at) == Rooms.Piece.FREE && at.distToCenterSqr(c.x() + e.x(), c.y() + e.y() + 0.5, c.z() + e.z()) > 3) return at.immutable();
        throw new AssertionError("No room");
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
            Rooms.Shell shell = Rooms.of(s.design());
            for (int x = -1; x <= Rooms.WIDE; x++) for (int yy = -1; yy <= Rooms.HIGH; yy++) for (int z = -1; z <= Rooms.LONG; z++) {
                Rooms.Piece piece = shell.at(x, yy, z);
                helper.assertTrue(in.getBlockState(new BlockPos(c.x() + x, c.y() + yy, c.z() + z)).isAir() == (piece == null || piece == Rooms.Piece.FREE), "The shell is whole: " + piece + " at " + x + " " + yy + " " + z);
            }
            helper.assertTrue(in.noCollision(p), "With room to stand");
            Rooms.Spot w = shell.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.WALL).findFirst().orElseThrow().getKey();
            BlockPos wall = new BlockPos(c.x() + w.x(), c.y() + w.y(), c.z() + w.z());
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            helper.assertTrue(!p.gameMode.destroyBlock(wall) && !in.getBlockState(wall).isAir(), "Nobody breaks it");
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var was = p.getRespawnPosition();
            p.setRespawnPosition(Interiors.KEY, spot(p, plot), 0, true, false);
            helper.assertTrue(java.util.Objects.equals(was, p.getRespawnPosition()), "Nobody wakes up in there");

            in.setBlockAndUpdate(spot(p, plot), Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) in.getBlockEntity(spot(p, plot))).setItem(0, new ItemStack(Items.DIAMOND, 5));
            p.teleportTo(in, c.x() - 5, c.y() + 40, c.z(), 0, 0);
            Interiors.forTestsSecond(p);
            helper.assertTrue(inside(p, plot) && Interiors.pieceAt(p.server, p.blockPosition()) == Rooms.Piece.FREE, "Outside the walls is back by the door");

            s.setOnGround(true);
            helper.assertTrue(Interiors.leave(p, false) && p.level() == y.level && p.distanceTo(s) < 8 && !p.isPassenger(), "Out beside a ship that stands");

            s.setOnGround(false);
            helper.assertTrue(p.startRiding(s, true) && Interiors.enter(p, s) && inside(p, plot) && !p.isPassenger() && s.isAlive(), "In again from the seat, in flight");
            helper.assertTrue(((ChestBlockEntity) in.getBlockEntity(spot(p, plot))).getItem(0).getCount() == 5, "To what was left there");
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
            BlockPos spot = spot(p, plot);
            in.setBlockAndUpdate(spot, Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) in.getBlockEntity(spot)).setItem(0, new ItemStack(Items.DIAMOND, 5));

            helper.assertTrue(Hangars.forTestsStuck(p, y.pad).equals(java.util.Optional.of("voyage.inside.someone")), "A ship with someone inside isn't put away");
            // The ship is destroyed.
            y.ship.hurt(y.level.damageSources().genericKill(), 10000);
            helper.assertTrue(!y.ship.isAlive() && p.level() == y.level && p.distanceTo(y.ship) < 3, "Whoever was inside is at the wreck");
            var fell = y.level.getEntitiesOfClass(ItemEntity.class, new AABB(y.pad).inflate(8), e -> e.getItem().is(Items.DIAMOND));
            helper.assertTrue(fell.stream().mapToInt(e -> e.getItem().getCount()).sum() == 5, "With what the chest held");
            helper.assertTrue(in.getBlockState(spot).is(Blocks.CHEST) && ((ChestBlockEntity) in.getBlockEntity(spot)).isEmpty(), "The chest stays, empty");
            fell.forEach(ItemEntity::discard);

            // Someone who logs in inside a wreck comes out.
            p.teleportTo(in, spot.getX() + 1.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
            Interiors.forTestsSecond(p);
            helper.assertTrue(p.level() == y.level && p.blockPosition().distManhattan(y.pad) < 5, "At the pad");

            // Made again, it has the same inside.
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            p.getInventory().clearContent();
            TownGameTests.give(p, ShipCost.rebuild(record(p).design()));
            helper.assertTrue(Voyage.build(p, y.pad, p.getUUID(), record(p).design().encode(), false), "Made again");
            ShipEntity again = Voyage.forTestsBody(p).orElseThrow();
            helper.assertTrue(Interiors.enter(p, again) && inside(p, plot) && in.getBlockState(spot).is(Blocks.CHEST), "With its chest");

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
            in.removeBlock(spot, false);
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

    @GameTest(template = "floor", batch = "inside_rooms", timeoutTicks = 200, skyAccess = true)
    public static void theRoomsFollowTheShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        boolean handedOff = false;
        try {
            ShipEntity s = y.ship;
            ShipLayout dart = s.design(), big = ShipyardGameTests.wayfarer();
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            // The pieces that do something.
            s.setOnGround(false);
            Interiors.forTestsUse(p, Rooms.Piece.HELM);
            Jumps.forTestsRemountNow(p.server);
            helper.assertTrue(p.getVehicle() == s && s.seatOf(p) == 0, "The helm console seats the pilot at the helm");
            Interiors.enter(p, s);
            Interiors.forTestsUse(p, Rooms.Piece.CONSOLE);
            helper.assertTrue(inside(p, plot), "A ship with no engine station has no such seat");
            Rooms.Corner c = Rooms.corner(plot);

            // A refit is refused over what they built, and drawn where they didn't.
            Rooms.Shell was = Rooms.of(dart), now = Rooms.of(big);
            y.pay(big);
            Interiors.leave(p, true);
            s.setOnGround(true);
            BlockPos[] chest = {null};
            handedOff = true;
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(y.refit(big), "Refitted")).thenExecute(() -> {
                Interiors.enter(p, s);
                helper.assertTrue(now.rooms() > was.rooms(), "More rooms than before: " + was.rooms() + " and " + now.rooms());
                now.pieces().forEach((at, piece) -> helper.assertTrue(in.getBlockState(new BlockPos(c.x() + at.x(), c.y() + at.y(), c.z() + at.z())).isAir() == (piece == Rooms.Piece.FREE), "Drawn: " + piece));
                Rooms.Spot gone = now.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE && was.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) == null)
                        .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
                chest[0] = new BlockPos(c.x() + gone.x(), c.y() + gone.y(), c.z() + gone.z());
                in.setBlockAndUpdate(chest[0], Blocks.CHEST.defaultBlockState());
                helper.assertTrue(Interiors.forTestsSaved(p.server), "What is known of each ship's inside comes back from a save");
                Interiors.leave(p, true);
                helper.assertTrue(!y.refit(dart) && s.design().equals(big), "Not over a chest");
                in.removeBlock(chest[0], false);
            }).thenWaitUntil(() -> helper.assertTrue(y.refit(dart), "Cleared, it is refitted")).thenExecute(() -> {
                try {
                    Interiors.enter(p, s);
                    helper.assertTrue(in.getBlockState(chest[0]).isAir() && Interiors.pieceAt(p.server, chest[0]) == null, "And the room is gone");
                    // What was put down where a wall now goes is found by the door.
                    Rooms.Spot wall = now.pieces().entrySet().stream().filter(e -> e.getValue() != Rooms.Piece.FREE && was.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) == Rooms.Piece.FREE)
                            .map(java.util.Map.Entry::getKey).findFirst().orElse(null);
                    if (wall != null) {
                        in.setBlockAndUpdate(new BlockPos(c.x() + wall.x(), c.y() + wall.y(), c.z() + wall.z()), Blocks.EMERALD_BLOCK.defaultBlockState());
                        var d = Voyage.Data.get(p.server);
                        d.putShip(record(p).withDesign(big));
                        Interiors.forTestsSecond(p);
                        helper.assertTrue(in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40), e -> e.getItem().is(Items.EMERALD_BLOCK)).size() == 1, "Nothing is walled in");
                    }
                } finally {
                    Interiors.leave(p, true);
                    y.cleanUp();
                }
            }).thenSucceed();
        } finally {
            if (!handedOff) y.cleanUp();
        }
    }

    @GameTest(template = "floor", batch = "inside_pilot", timeoutTicks = 200, skyAccess = true)
    public static void aShipWithItsPilotInsideComesDownGently(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, friend = TestPlayers.mock(helper);
        dev.primordia.neoforge.team.Teams.useCharm(p, friend);
        dev.primordia.neoforge.team.Teams.useCharm(friend, p);
        ShipEntity s = y.ship;
        // The fireworks of a new stage go off first.
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            s.setHealth(s.getMaxHealth());
            s.teleportTo(s.getX(), y.pad.getY() + 7, s.getZ());
            s.setNoGravity(false);
            s.setOnGround(false);
            helper.assertTrue(p.startRiding(s, true) && Interiors.enter(p, s) && s.getPassengers().isEmpty(), "The pilot goes inside in flight");
        }).thenWaitUntil(() -> helper.assertTrue(s.onGround(), "It comes down"))
                .thenExecute(() -> {
                    int plot = record(p).plot();
                    try {
                        helper.assertTrue(s.isAlive() && s.getHealth() == s.getMaxHealth() && inside(p, plot), "Unharmed: " + s.getHealth() + "/" + s.getMaxHealth() + " " + p.level().dimension().location() + p.position());
                        // The owner leaves the server from the helm: with a friend inside, the ship stays.
                        helper.assertTrue(Interiors.enter(friend, s) && Interiors.leave(p, false) && p.startRiding(s, true), "The friend inside, the owner at the helm");
                        Hangars.forTestsLogout(p);
                        helper.assertTrue(!p.isPassenger(), "The owner gets off first");
                        Interiors.leave(friend, false);
                        helper.assertTrue(p.startRiding(s, true), "Aboard again");
                        Hangars.forTestsLogout(p);
                        helper.assertTrue(p.getVehicle() == s, "With nobody inside the ship goes with its owner");
                    } finally {
                        dev.primordia.neoforge.team.Teams.leave(friend);
                        friend.discard();
                        y.cleanUp();
                    }
                }).thenSucceed();
    }
}
