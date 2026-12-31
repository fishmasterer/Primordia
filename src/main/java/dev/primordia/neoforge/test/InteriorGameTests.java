package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Docking;
import dev.primordia.neoforge.voyage.Crates;
import dev.primordia.neoforge.voyage.Doorways;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Rides;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import java.util.List;
import java.util.Optional;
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
            Vec3 at = s.position().add(new Vec3(o[0] / 16 + (door.x() + 0.5) * ShipLayout.ACROSS, o[1] / 16 + (door.y() + 0.5) * ShipLayout.UP, o[2] / 16 + (door.z() + 0.5) * ShipLayout.ACROSS)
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
            for (int x = Rooms.LOW_X - 1; x <= Rooms.LOW_X + Rooms.WIDE; x++) for (int yy = -1; yy <= Rooms.HIGH; yy++) for (int z = Rooms.LOW_Z - 1; z <= Rooms.LOW_Z + Rooms.LONG; z++) {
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

            // Rooms from before they had decks, seats and screens are brought up to date, and what stood in the way is by the door.
            java.util.function.Function<Rooms.Spot, BlockPos> place = q -> new BlockPos(c.x() + q.x(), c.y() + q.y(), c.z() + q.z());
            java.util.function.Function<Rooms.Piece, BlockPos> one = piece -> place.apply(shell.pieces().entrySet().stream().filter(e -> e.getValue() == piece).findFirst().orElseThrow().getKey());
            BlockPos seat = one.apply(Rooms.Piece.SEAT), deck = one.apply(Rooms.Piece.DECK_COCKPIT);
            in.setBlockAndUpdate(seat, Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity) in.getBlockEntity(seat)).setItem(0, new ItemStack(Items.EMERALD, 7));
            in.setBlockAndUpdate(deck, Interiors.WALL.get().defaultBlockState());
            BlockPos floor = shell.all(Rooms.Piece.DECK_COCKPIT).stream().map(place).filter(q -> !q.equals(deck)).findFirst().orElseThrow();
            in.setBlockAndUpdate(floor, in.getBlockState(floor).setValue(Interiors.DeckBlock.ZONE, dev.primordia.core.voyage.ship.Zone.NONE)); // from before a floor told what its room is for
            s.setOnGround(true);
            helper.assertTrue(Interiors.leave(p, true) && Interiors.enter(p, s), "Out and in again");
            helper.assertTrue(in.getBlockState(seat).is(Interiors.SEAT.get()) && in.getBlockState(deck).is(Interiors.DECK_COCKPIT.get()), "The new pieces are there");
            helper.assertTrue(in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(6), e -> e.getItem().is(Items.EMERALD) && e.getItem().getCount() == 7).size() == 1, "And what the chest held is by the door");
            helper.assertTrue(shell.all(Rooms.Piece.LIGHT).stream().allMatch(q -> in.getBlockState(place.apply(q)).getLightEmission(in, place.apply(q)) == 15), "The lamps give what crops need, however soft they look");
            shell.facing().forEach((q, side) -> helper.assertTrue(in.getBlockState(place.apply(q)).getValue(Interiors.PanelBlock.FACING).getStepX() == side.x
                    && in.getBlockState(place.apply(q)).getValue(Interiors.PanelBlock.FACING).getStepZ() == side.z, "It looks " + side));
            shell.looks().forEach((q, look) -> {
                var as = in.getBlockState(place.apply(q));
                helper.assertTrue(!as.hasProperty(Interiors.STYLE) || as.getValue(Interiors.STYLE) == look.style(), "It is fitted out as " + look.style());
                helper.assertTrue(!as.hasProperty(Interiors.DeckBlock.ZONE) || as.getValue(Interiors.DeckBlock.ZONE) == look.zone(), "It is the floor of " + look.zone());
            });
            helper.assertTrue(in.getBlockEntity(one.apply(Rooms.Piece.HELM)) instanceof Interiors.PanelBlockEntity, "The helm has a screen");
            p.teleportTo(in, seat.getX() + 0.5, seat.getY() + 0.4, seat.getZ() + 0.5, 0, 0);
            Interiors.forTestsSecond(p);
            helper.assertTrue(p.blockPosition().equals(seat), "One can stand in a seat");

            s.setOnGround(true);
            helper.assertTrue(Interiors.leave(p, false) && p.level() == y.level && p.distanceTo(s) < 8 && !p.isPassenger(), "Out beside a ship that stands");

            s.setOnGround(false);
            helper.assertTrue(p.startRiding(s, true) && Interiors.enter(p, s) && inside(p, plot) && !p.isPassenger() && s.isAlive(), "In again from the seat, in flight");
            Rooms.Corner corner = Rooms.corner(plot);
            Rooms.Entry helm = Rooms.of(s.design()).posts().helm();
            double off = p.position().distanceTo(new Vec3(corner.x() + helm.x(), corner.y() + Math.floor(helm.y()), corner.z() + helm.z()));
            helper.assertTrue(off < 1.1 && rooms(p).noCollision(p), "They stand up behind the pilot's seat: " + off);
            helper.assertTrue(((ChestBlockEntity) in.getBlockEntity(spot(p, plot))).getItem(0).getCount() == 5, "To what was left there");
            // Low over the ground the door leads down to it, never to a seat.
            s.setPos(s.getX(), s.getY() + 4, s.getZ());
            s.setOnGround(false);
            helper.assertTrue(Interiors.leave(p, false) && p.level() == y.level, "And out");
            Jumps.forTestsRemountNow(p.server);
            helper.assertTrue(!p.isPassenger() && y.level.noCollision(p) && !y.level.noCollision(p, p.getBoundingBox().move(0, -0.1, 0)), "Standing on something, not in the air: " + (p.getY() - s.getY()));
            // High up it stays shut, and the helm still leads to the seat.
            s.setPos(s.getX(), s.getY() + 30, s.getZ());
            helper.assertTrue(p.startRiding(s, true) && Interiors.enter(p, s) && !Interiors.leave(p, false) && inside(p, plot), "Shut in the air");
            // The door is no doorway up here, the display beside it says so, and it is three blocks high in its wall.
            helper.assertTrue(Interiors.doorState(s) == dev.primordia.core.voyage.ShipDoor.State.FLYING && Interiors.doorState(p.server, plot) == dev.primordia.core.voyage.ShipDoor.State.FLYING, "The door is shut in flight: " + Interiors.doorState(s));
            Interiors.forTestsUse(p, Rooms.Piece.DISPLAY);
            long doors = shell.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.DOOR && in.getBlockState(place.apply(e.getKey())).is(Interiors.DOOR.get())).count();
            helper.assertTrue(doors == 2L * Rooms.DOOR_HIGH, "The bay door is two wide and three high: " + doors);
            Interiors.forTestsUse(p, Rooms.Piece.HELM);
            Jumps.forTestsRemountNow(p.server);
            helper.assertTrue(p.getVehicle() == s, "The helm is the way to the seat");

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

    private static <T> T again(net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, T> codec, T msg) {
        var b = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            codec.encode(b, msg);
            T out = codec.decode(b);
            if (b.isReadable()) throw new AssertionError("Left over: " + msg);
            return out;
        } finally {
            b.release();
        }
    }

    /** Everything a doorway sends arrives as it was sent. */
    @GameTest(template = "floor", batch = "inside_doorway_words", timeoutTicks = 20)
    public static void whatADoorwaySendsArrives(GameTestHelper helper) {
        ShipDoor.Frame a = ShipDoor.placed(new ShipDoor.Frame(3.35, 1, 0.5, 1, 0), 1234.5, 64, -4321.25, 37), b = ShipDoor.inWall(2000.5, 70, 3000.5, 90);
        var loc = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("primordia", "aboard");
        var here = again(dev.primordia.neoforge.voyage.DoorPayloads.Here.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Here(a, 4, 2));
        helper.assertTrue(here.state() == 4 && here.door().x() == a.x() && here.door().y() == a.y() && here.door().z() == a.z() && Math.abs(here.door().ox() - a.ox()) < 1e-6 && Math.abs(here.door().oz() - a.oz()) < 1e-6
                && Math.abs(Math.hypot(here.door().ox(), here.door().oz()) - 1) < 1e-12, "Where a door is");
        var view = again(dev.primordia.neoforge.voyage.DoorPayloads.View.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.View(7, true, a, b, loc, loc, -99L, 12345, true, 2, 1));
        helper.assertTrue(view.view() == 7 && view.inside() && view.there().z() == b.z() && view.far().equals(loc) && view.kind().equals(loc) && view.seed() == -99L && view.ship() == 12345 && view.fade(), "A view");
        helper.assertTrue(again(dev.primordia.neoforge.voyage.DoorPayloads.Shut.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Shut(300)).view() == 300, "Its end");
        helper.assertTrue(again(dev.primordia.neoforge.voyage.DoorPayloads.Stay.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Stay(301)).view() == 301, "A doorway that won't take them");
        byte[] data = new byte[70000];
        new java.util.Random(4).nextBytes(data);
        var far = again(dev.primordia.neoforge.voyage.DoorPayloads.Far.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Far(300, dev.primordia.neoforge.voyage.DoorPayloads.Far.LIGHT, data));
        helper.assertTrue(far.view() == 300 && far.kind() == dev.primordia.neoforge.voyage.DoorPayloads.Far.LIGHT && java.util.Arrays.equals(far.data(), data), "A piece of the far side");
        var id = java.util.UUID.randomUUID();
        var body = new dev.primordia.neoforge.voyage.DoorPayloads.Body(9, id, 77, "Somebody", 1.5, -2.25, 3e6, 10, -20, 30, true, new byte[]{1, 2, 3}, new byte[0]);
        var bodies = again(dev.primordia.neoforge.voyage.DoorPayloads.Bodies.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Bodies(5, List.of(body, body)));
        var got = bodies.all().get(1);
        helper.assertTrue(bodies.view() == 5 && bodies.all().size() == 2 && got.id() == 9 && got.uuid().equals(id) && got.kind() == 77 && got.name().equals("Somebody") && got.x() == 1.5 && got.y() == -2.25 && got.z() == 3e6
                && got.yaw() == 10 && got.pitch() == -20 && got.head() == 30 && got.ground() && java.util.Arrays.equals(got.data(), new byte[]{1, 2, 3}) && got.worn().length == 0, "Who is there");
        var go = again(dev.primordia.neoforge.voyage.DoorPayloads.Go.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Go(3, 300, loc));
        helper.assertTrue(go.step() == 3 && go.view() == 300 && go.to().equals(loc), "A step through");
        helper.assertTrue(again(dev.primordia.neoforge.voyage.DoorPayloads.Ask.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Ask(true, 4, false)).equals(new dev.primordia.neoforge.voyage.DoorPayloads.Ask(true, 4, false)), "What a client asks for");
        helper.assertTrue(again(dev.primordia.neoforge.voyage.DoorPayloads.Got.STREAM_CODEC, new dev.primordia.neoforge.voyage.DoorPayloads.Got(300, 2)).equals(new dev.primordia.neoforge.voyage.DoorPayloads.Got(300, 2)), "And what it has read");
        helper.succeed();
    }

    private static void put(ServerPlayer p, double[] at) {
        p.setPos(at[0], at[1], at[2]);
    }

    private static double off(ServerPlayer p, double[] at) {
        return p.position().distanceTo(new Vec3(at[0], at[1], at[2]));
    }

    /** The open doorway is watched from near, walked through both ways to the same place on its other side, and shut when the ship is. */
    @GameTest(template = "floor", batch = "inside_doorway", timeoutTicks = 100, skyAccess = true)
    public static void youWalkThroughAnOpenDoorway(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, stranger = TestPlayers.mock(helper);
        try {
            ShipEntity s = y.ship;
            var server = p.server;
            s.forTestsLanded();
            ShipDoor.Frame hull = Doorways.forTestsHull(s);
            // It opens beyond the test's own floor, where a building of an earlier test may still stand.
            BlockPos before = BlockPos.containing(hull.at(2, 0, 1)[0], hull.y() + 1, hull.at(2, 0, 1)[2]);
            for (BlockPos b : BlockPos.betweenClosed(before.offset(-3, -1, -3), before.offset(3, 4, 3)))
                if (!y.level.getBlockState(b).isAir()) y.level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            helper.assertTrue(Interiors.doorState(s).open(), "A ship that stands with its ramp down has an open door: " + Interiors.doorState(s));
            helper.assertTrue(Interiors.enter(p, s) && Interiors.leave(p, false), "Its rooms are there");
            int plot = record(p).plot();
            helper.assertTrue(Doorways.forTestsState(s, plot).open(), "And nothing stands in its doorway: " + Doorways.forTestsState(s, plot));

            // From near, whoever may board watches it; a stranger is sent nothing.
            put(p, hull.at(2, 0.3, 0));
            put(stranger, hull.at(2, -0.3, 0));
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsWatches(p).equals(Optional.of(false)), "The owner sees through from outside");
            helper.assertTrue(Doorways.forTestsWatches(stranger).isEmpty(), "A stranger does not");
            int[] sent = Doorways.forTestsSent(p);
            helper.assertTrue(sent[0] + sent[1] > 0, "The rooms are theirs to be sent");
            ShipDoor.Frame wall = Doorways.forTestsFar(p).orElseThrow();
            helper.assertTrue(Interiors.pieceAt(server, BlockPos.containing(wall.at(-0.5, 0.5, 0.5)[0], wall.y() + 0.5, wall.at(-0.5, 0.5, 0.5)[2])) == Rooms.Piece.DOOR
                    && Interiors.pieceAt(server, BlockPos.containing(wall.at(-0.5, -0.5, 2.5)[0], wall.y() + 2.5, wall.at(-0.5, -0.5, 2.5)[2])) == Rooms.Piece.DOOR, "The doorway inside lies in the far face of the door");

            // Past the doorway beside it is no way in.
            put(p, hull.at(0.2, 1.6, 0.1));
            Doorways.forTestsTick(server);
            put(p, hull.at(-0.2, 1.6, 0.1));
            Doorways.forTestsTick(server);
            helper.assertTrue(p.level() == y.level, "Beside the doorway is the hull");

            // Through it they are in the same place of the doorway inside, looking the same way.
            var pet = PackFightGameTests.companion(helper, p, 1, 1);
            pet.moveTo(hull.at(3, 0, 0)[0], hull.at(3, 0, 0)[1], hull.at(3, 0, 0)[2]);
            java.util.function.Function<ServerLevel, Long> pets = l -> l.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(24), c -> c.isAlive() && p.getUUID().equals(c.getOwnerUUID())).stream().count();
            put(p, hull.at(0.2, 0.3, 0.1));
            Doorways.forTestsTick(server);
            put(p, hull.at(-0.2, 0.3, 0.1));
            float yaw = p.getYRot();
            Doorways.forTestsTick(server);
            helper.assertTrue(inside(p, plot), "Walking in through the doorway leads inside");
            helper.assertTrue(off(p, wall.at(-0.2, 0.3, 0.1)) < 0.01, "To the same place in the doorway there: " + off(p, wall.at(-0.2, 0.3, 0.1)));
            helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - hull.yaw(wall, yaw))) < 0.01, "Looking the same way into the ship");
            helper.assertTrue(Doorways.forTestsWatches(p).equals(Optional.of(true)), "The way back is watched from the same tick");
            // The ship is what they look at: it is sent before any crowd round its door, and its hit boxes take nobody's place.
            var bodies = Doorways.forTestsBodies(p);
            helper.assertTrue(!bodies.isEmpty() && bodies.get(0) == s, "The ship itself is seen from its door");
            helper.assertTrue(bodies.stream().noneMatch(e -> e instanceof net.neoforged.neoforge.entity.PartEntity<?>), "Without the boxes it is hit by");
            helper.assertTrue(pets.apply(rooms(p)) == 1 && y.level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, s.getBoundingBox().inflate(24), c -> c.isAlive() && p.getUUID().equals(c.getOwnerUUID())).isEmpty(),
                    "Their companion came through in the same tick");
            helper.assertTrue(rooms(p).noCollision(p), "The door is no wall to them");
            Vec3 stood = p.position();
            Interiors.forTestsSecond(p);
            helper.assertTrue(p.position().equals(stood), "And they are not put back out of it");
            helper.assertTrue(!rooms(p).noCollision(stranger, p.getBoundingBox()), "To anyone else it is a wall");

            // Not back at once, then back to the same place outside.
            Doorways.forTestsTick(server);
            put(p, wall.at(0.2, 0.3, 0.1));
            Doorways.forTestsTick(server);
            helper.assertTrue(inside(p, plot), "Not straight back: each time is a change of world");
            // They stand past the doorway still, so they are taken once the wait is over, and to the same place outside.
            Doorways.forTestsRested(p);
            Doorways.forTestsTick(server);
            helper.assertTrue(p.level() == y.level && off(p, hull.at(0.2, 0.3, 0.1)) < 0.01, "Walking out leads to the same place on the ramp, also for who came too soon: " + off(p, hull.at(0.2, 0.3, 0.1)));
            helper.assertTrue(Doorways.forTestsWatches(p).equals(Optional.of(false)), "And the way in is watched again");
            helper.assertTrue(pets.apply(y.level) == 1 && rooms(p).getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, Interiors.forTestsBounds(plot), c -> c.isAlive()).isEmpty(), "And came out again with them");

            // A ship that flies has no doorway.
            s.setOnGround(false);
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsWatches(p).isEmpty(), "The door of a ship in flight is shut");
            Doorways.forTestsRested(p);
            put(p, hull.at(0.2, 0, 0.1));
            Doorways.forTestsTick(server);
            put(p, hull.at(-0.2, 0, 0.1));
            Doorways.forTestsTick(server);
            helper.assertTrue(p.level() == y.level, "And nobody walks through it");

            // Something in the doorway shuts it.
            s.forTestsLanded();
            BlockPos in = BlockPos.containing(wall.at(-1.5, 0.5, 0.5)[0], wall.y() + 0.5, wall.at(-1.5, 0.5, 0.5)[2]);
            rooms(p).setBlockAndUpdate(in, Blocks.CHEST.defaultBlockState());
            helper.assertTrue(Doorways.forTestsState(s, plot) == ShipDoor.State.BLOCKED, "A chest before the door shuts it: " + Doorways.forTestsState(s, plot));
            rooms(p).setBlockAndUpdate(in, Blocks.AIR.defaultBlockState());
            helper.assertTrue(Doorways.forTestsState(s, plot).open(), "Until it is gone");

            // Whoever asks for the simple door is sent nothing of the other side.
            Doorways.forTestsAsk(p, false, 2);
            put(p, hull.at(2, 0, 0));
            Doorways.forTestsTick(server);
            sent = Doorways.forTestsSent(p);
            helper.assertTrue(Doorways.forTestsWatches(p).isPresent() && sent[0] + sent[1] == 0, "The simple door sends nothing");
        } finally {
            for (ServerLevel l : new ServerLevel[]{y.level, rooms(p)}) l.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(64), c -> p.getUUID().equals(c.getOwnerUUID())).forEach(c -> c.discard());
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
            // The ship is beaten: everyone and everything inside stays.
            y.ship.hurt(y.level.damageSources().genericKill(), 10000);
            helper.assertTrue(y.ship.isAlive() && y.ship.crippled() && inside(p, plot), "Whoever was inside still is");
            helper.assertTrue(((ChestBlockEntity) in.getBlockEntity(spot)).getItem(0).getCount() == 5, "And what the chest held");
            ((ChestBlockEntity) in.getBlockEntity(spot)).clearContent();
            p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5, 0, 0);
            ShipEntity again = y.ship;
            helper.assertTrue(Interiors.enter(p, again) && inside(p, plot) && in.getBlockState(spot).is(Blocks.CHEST), "With its chest");

            // The body can't be found: the door waits, then goes to the pad.
            again.discard();
            Interiors.forTestsSecond(p);
            helper.assertTrue(inside(p, plot) && !Interiors.leave(p, false) && inside(p, plot), "It waits");
            Interiors.forTestsWaited(p);
            helper.assertTrue(p.level() == y.level && p.blockPosition().distManhattan(y.pad) < 5, "Then the pad");

            // A ship in the hangar with something inside isn't scrapped.
            d.putShip(record(p).away());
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
        dev.primordia.neoforge.team.Teams.offer(p, friend);
        dev.primordia.neoforge.team.Teams.offer(friend, p);
        helper.assertTrue(Interiors.enter(friend, y.ship) && p.startRiding(y.ship, true), "The friend inside, the owner at the helm");
        int plot = record(p).plot();
        helper.assertTrue(Jumps.carry(p, y.ship, end, new Vec3(0.5, 120, 0.5), 0, 0, 0).isPresent(), "Off to another world");
        helper.assertTrue(inside(friend, plot), "The friend is still inside");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(p.getVehicle() instanceof ShipEntity s && s.level() == end, "The owner sits there"))
                .thenExecute(() -> Interiors.forTestsUse(friend, Rooms.Piece.HELM))
                .thenWaitUntil(() -> helper.assertTrue(friend.getVehicle() != null && friend.getVehicle() == p.getVehicle(), "The friend sits down where the ship is"))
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

            // A refit is drawn round what they built. What loses its room is in a crate.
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
                ((net.minecraft.world.Container) in.getBlockEntity(chest[0])).setItem(4, new ItemStack(Items.EMERALD, 5));
                helper.assertTrue(Interiors.forTestsCrated(p.server, plot, dart), "Build says that the chest's room goes");
            }).thenWaitUntil(() -> helper.assertTrue(y.refit(dart), "Refitted over a chest")).thenExecute(() -> {
                try {
                    Interiors.enter(p, s);
                    helper.assertTrue(in.getBlockState(chest[0]).isAir() && Interiors.pieceAt(p.server, chest[0]) == null, "And the room is gone");
                    var held = Crates.forTestsHeld(p.server, plot);
                    helper.assertTrue(held.size() == 2 && held.stream().anyMatch(i -> i.is(Items.CHEST)) && held.stream().anyMatch(i -> i.is(Items.EMERALD) && i.getCount() == 5), "The chest and what it held are in the crate: " + held);
                    // What was put down where a wall now goes is found by the door.
                    Rooms.Spot wall = now.pieces().entrySet().stream().filter(e -> e.getValue() != Rooms.Piece.FREE && was.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) == Rooms.Piece.FREE)
                            .map(java.util.Map.Entry::getKey).findFirst().orElse(null);
                    if (wall != null) {
                        in.setBlockAndUpdate(new BlockPos(c.x() + wall.x(), c.y() + wall.y(), c.z() + wall.z()), Blocks.EMERALD_BLOCK.defaultBlockState());
                        var d = Voyage.Data.get(p.server);
                        d.putShip(record(p).withDesign(big));
                        Interiors.forTestsSecond(p);
                        helper.assertTrue(in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40), e -> e.getItem().is(Items.EMERALD_BLOCK)).size()
                                + Crates.forTestsHeld(p.server, plot).stream().filter(i -> i.is(Items.EMERALD_BLOCK)).count()
                                + now.all(Rooms.Piece.FREE).stream().filter(f -> in.getBlockState(new BlockPos(c.x() + f.x(), c.y() + f.y(), c.z() + f.z())).is(Blocks.EMERALD_BLOCK)).count() == 1, "Nothing is walled in");
                        var stand = new net.minecraft.world.entity.decoration.ArmorStand(in, p.getX(), p.getY() - 1, p.getZ());
                        in.addFreshEntity(stand);
                        Interiors.forTestsSecond(p);
                        helper.assertTrue(Interiors.pieceAt(p.server, stand.blockPosition()) == Rooms.Piece.FREE, "Nor is a thing");
                        stand.discard();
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

    /** Rooms nobody has been in for a while aren't loaded. Build works the first time all the same, and still sees what stands in them. */
    @GameTest(template = "floor", batch = "inside_asleep", timeoutTicks = 1600, skyAccess = true)
    public static void aShipNobodyIsInIsRefittedTheFirstTime(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        boolean handedOff = false;
        try {
            ShipLayout dart = y.ship.design(), big = ShipyardGameTests.wayfarer();
            y.pay(big);
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.Shell small = Rooms.of(dart), large = Rooms.of(big);
            Rooms.Spot gone = large.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE && small.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) == null)
                    .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
            BlockPos stand = new BlockPos(c.x() + gone.x(), c.y() + gone.y(), c.z() + gone.z());
            Runnable out = () -> {
                Interiors.leave(p, true);
                // Out of sight of the open doorway, which would keep the rooms awake for whoever stands by it.
                p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5 + ShipDoor.FAR * 2, 0, 0);
                y.ship.setOnGround(true);
            };
            Runnable asleep = () -> helper.assertTrue(!in.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(stand).toLong()), "Waiting for the rooms to unload");
            out.run();
            handedOff = true;
            helper.startSequence().thenWaitUntil(asleep).thenExecute(() -> {
                p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5, 0, 0);
                helper.assertTrue(y.refit(big) && y.ship.design().equals(big), "Built the first time");
                helper.assertTrue(Interiors.enter(p, y.ship), "In again");
                var thing = new net.minecraft.world.entity.decoration.ArmorStand(in, stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
                thing.setNoGravity(true);
                in.addFreshEntity(thing);
                out.run();
            }).thenWaitUntil(asleep).thenExecute(() -> {
                try {
                    p.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5, 0, 0);
                    helper.assertTrue(y.refit(dart), "Refitted while asleep");
                    Interiors.enter(p, y.ship);
                    var held = Crates.forTestsHeld(p.server, plot);
                    helper.assertTrue(held.size() == 1 && held.getFirst().is(Items.ARMOR_STAND), "What stood in a room that goes is seen the first time too: " + held);
                    helper.assertTrue(in.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, new AABB(stand).inflate(40)).isEmpty(), "And is nowhere else");
                    Interiors.leave(p, true);
                } finally {
                    y.cleanUp();
                }
            }).thenSucceed();
        } finally {
            if (!handedOff) y.cleanUp();
        }
    }

    @GameTest(template = "floor", batch = "inside_pilot", timeoutTicks = 200, skyAccess = true)
    public static void aShipStaysUpWhileItsPilotIsInside(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, friend = TestPlayers.mock(helper);
        dev.primordia.neoforge.team.Teams.offer(p, friend);
        dev.primordia.neoforge.team.Teams.offer(friend, p);
        ShipEntity s = y.ship;
        // The fireworks of a new stage go off first.
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            s.setHealth(s.getMaxHealth());
            s.teleportTo(s.getX(), y.pad.getY() + 7, s.getZ());
            s.setNoGravity(false);
            s.setOnGround(false);
            helper.assertTrue(p.startRiding(s, true), "At the helm");
        }).thenIdle(3).thenExecute(() -> {
            helper.assertTrue(Interiors.enter(p, s) && s.getPassengers().isEmpty(), "The pilot goes inside in flight");
        }).thenIdle(50).thenExecute(() -> {
            helper.assertTrue(Math.abs(s.getY() - y.pad.getY() - 7) < 0.1 && !s.onGround(), "It stays where it was left: " + (s.getY() - y.pad.getY()));
            helper.assertTrue(Interiors.enter(friend, s) && !Voyage.mayPilot(friend) && Interiors.leave(p, true), "The pilot goes home, a guest stays inside");
        }).thenWaitUntil(() -> helper.assertTrue(s.onGround(), "With only a guest inside it comes down"))
                .thenExecute(() -> {
                    helper.assertTrue(Interiors.leave(friend, true) && Interiors.enter(p, s), "The pilot is back inside");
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

    static ShipLayout collared() {
        return ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
    }

    /** Two pilots, side by side on the ground, each in a ship with a collar. */
    private static final class Pair {
        final ShipyardGameTests.Yard y;
        final ServerPlayer p, friend;
        final ShipEntity a, b;

        Pair(GameTestHelper helper) {
            y = new ShipyardGameTests.Yard(helper);
            p = y.p;
            friend = TestPlayers.mock(helper);
            y.ship.discard();
            a = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), collared().withName("Heron"));
            b = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(friend, y.level, y.pad.above().east(14), collared().withName("Teal"));
            for (ShipEntity s : new ShipEntity[]{a, b}) s.setOnGround(true);
            helper.assertTrue(p.startRiding(a, true), "At the helm");
        }

        /** The two join up, and the friend takes the other helm. */
        void befriend(GameTestHelper helper) {
            dev.primordia.neoforge.team.Teams.offer(p, friend);
            dev.primordia.neoforge.team.Teams.offer(friend, p);
            dev.primordia.neoforge.stage.Stages.markCompleted(friend, dev.primordia.core.stage.Stage.CIVILIZATION);
            dev.primordia.neoforge.entity.NestBlock.hatch(friend);
            helper.assertTrue(Voyage.mayPilot(friend) && friend.startRiding(b, true) && b.getControllingPassenger() == friend, "The friend at the other helm");
        }

        void dock(GameTestHelper helper) {
            Docking.press(p);
            helper.assertTrue(a.docked() == 0, "Asking isn't docking");
            Docking.press(friend);
            helper.assertTrue(a.docked() == b.getId() && b.docked() == a.getId(), "Agreed, they are docked");
        }

        void cleanUp() {
            for (ServerPlayer x : new ServerPlayer[]{p, friend}) {
                x.stopRiding();
                if (Interiors.is(x.level())) Interiors.leave(x, true);
            }
            dev.primordia.neoforge.team.Teams.leave(friend);
            a.discard();
            b.discard();
            Docking.forTestsSecond(p.server);
            Voyage.forTestsForget(p.server, java.util.UUID.randomUUID(), java.util.List.of(friend.getUUID()));
            friend.discard();
            y.cleanUp();
        }
    }

    @GameTest(template = "floor", batch = "inside_dock", timeoutTicks = 100, skyAccess = true)
    public static void twoShipsDockAndTheirCrewsCross(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p, friend = w.friend;
        try {
            Docking.press(p);
            helper.assertTrue(w.a.docked() == 0 && w.b.docked() == 0, "Not with a stranger's ship");
            w.befriend(helper);
            w.a.setDeltaMovement(0.3, 0, 0);
            Docking.press(p);
            w.a.setDeltaMovement(Vec3.ZERO);
            Docking.press(friend);
            helper.assertTrue(w.a.docked() == 0, "Not while one of them moves: the friend only asks");
            Docking.press(p);
            helper.assertTrue(w.a.docked() == w.b.getId(), "And the owner agrees to that");
            Docking.press(p);
            helper.assertTrue(w.a.docked() == 0 && w.b.docked() == 0, "Either lets go");
            w.dock(helper);
            Vec3 at = w.a.position();
            helper.assertTrue(Jumps.carry(p, w.a, w.y.level, at.add(0, 40, 0), 0, 0, 0).isEmpty() && w.a.isAlive(), "A docked ship goes nowhere");
            w.a.setDeltaMovement(1, 1, 1);
            w.a.travel(new Vec3(0, 0, 1));
            helper.assertTrue(w.a.position().equals(at), "Nor does it fly");

            helper.assertTrue(Interiors.enter(p, w.a), "Inside your own");
            int own = record(p).plot(), over = record(friend).plot();
            helper.assertTrue(own > 0 && over > 0 && own != over, "Each has its rooms");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            helper.assertTrue(inside(p, over), "Through the hatch, into the friend's");
            Rooms.Entry hatch = Rooms.of(collared()).hatch();
            Rooms.Corner c = Rooms.corner(over);
            helper.assertTrue(p.position().distanceTo(new Vec3(c.x() + hatch.x(), c.y() + hatch.y(), c.z() + hatch.z())) < 0.1, "In its collar");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            helper.assertTrue(inside(p, own), "And back");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            Docking.press(friend);
            helper.assertTrue(w.a.docked() == 0 && inside(p, own), "Undocked with a guest aboard: they are back in their own");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            helper.assertTrue(inside(p, own), "The hatch is shut");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    /** Walks a player through the doorway they stand by. */
    static void walk(GameTestHelper helper, ServerPlayer p, String what) {
        var server = p.server;
        Doorways.forTestsRested(p);
        Doorways.forTestsTick(server);
        ShipDoor.Frame door = Doorways.forTestsDoor(p).orElse(null), far = Doorways.forTestsFar(p).orElse(null);
        helper.assertTrue(door != null && far != null, "A doorway is open to them: " + what);
        double[] before = door.at(-0.3, 0.2, 0.1), past = door.at(0.2, 0.2, 0.1);
        p.moveTo(before[0], before[1], before[2], 0, 0);
        Doorways.forTestsTick(server);
        p.moveTo(past[0], past[1], past[2], 0, 0);
        Doorways.forTestsTick(server);
        helper.assertTrue(off(p, far.at(0.2, 0.2, 0.1)) < 0.01, "Walked to the same place in the doorway over there: " + what + ", off by " + off(p, far.at(0.2, 0.2, 0.1)));
    }

    /** The ship that asked is drawn in until the collars meet, and then the two hatches are one open doorway. */
    @GameTest(template = "floor", batch = "inside_dock_hatch", timeoutTicks = 100, skyAccess = true)
    public static void dockedShipsMeetAndTheirHatchesAreOneDoorway(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p, friend = w.friend;
        var server = p.server;
        try {
            w.befriend(helper);
            w.a.setPos(w.a.position().add(0, 24, 0));
            w.b.setPos(w.b.position().add(0, 24, 0));
            Vec3 still = w.b.position(), moves = w.a.position();
            Docking.dock(friend, w.b, w.a);
            Docking.forTestsPull(w.a, w.b);
            helper.assertTrue(w.a.docked() == w.b.getId(), "Docked");
            helper.assertTrue(Interiors.enter(p, w.a), "Inside");
            int own = record(p).plot(), over = record(friend).plot();
            Interiors.toHatchForTests(p, own);
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsDoor(p).isEmpty(), "The hatch is shut while the ship is drawn in");
            Docking.forTestsArrive(server);
            helper.assertTrue(w.b.position().equals(still) && !w.a.position().equals(moves), "The one that asked came to the other");
            double apart = w.a.collar().orElseThrow()[0].distanceTo(w.b.collar().orElseThrow()[0]);
            helper.assertTrue(apart < 2.5, "Their collars meet: " + apart);
            walk(helper, p, "into the friend's ship");
            helper.assertTrue(inside(p, over), "In the friend's ship");
            walk(helper, p, "back");
            helper.assertTrue(inside(p, own), "In their own again");
            walk(helper, p, "over again");
            Docking.press(friend);
            helper.assertTrue(w.a.docked() == 0 && inside(p, own), "Undocked with them over there: back in their own");
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsDoor(p).isEmpty(), "And the hatch is shut");
            // Once they are no friends any more, the hatch shows and lets through nothing.
            w.a.setOnGround(true);
            w.b.setOnGround(true);
            Docking.dock(friend, w.b, w.a);
            helper.assertTrue(w.a.docked() != 0, "Docked again");
            Docking.forTestsArrive(server);
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsDoor(p).isPresent(), "Open to a friend");
            dev.primordia.neoforge.team.Teams.leave(p);
            dev.primordia.neoforge.team.Teams.leave(friend);
            Doorways.forTestsTick(server);
            helper.assertTrue(Doorways.forTestsDoor(p).isEmpty(), "Shut to a stranger");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    /** A station's berth is docked to like a ship, and its doorway leads to and from the ship's rooms in another world. */
    @GameTest(template = "floor", batch = "inside_dock_berth", timeoutTicks = 100, skyAccess = true)
    public static void aBerthIsDockedToLikeAShip(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p;
        var server = p.server;
        try {
            w.b.discard();
            w.a.setPos(w.a.position().add(0, 24, 0));
            Vec3 by = w.a.position().add(10, 0, 0);
            boolean[] shut = {false};
            // The station's wall stands right behind its doorway, higher and wider than the ship.
            for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(by).offset(1, -6, -12), BlockPos.containing(by).offset(1, 8, 12)))
                if (b.getY() < by.y - 0.5 || b.getY() > by.y + 3 || Math.abs(b.getZ() + 0.5 - by.z) > 1.6) w.y.level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
            ShipDoor.Frame door = new ShipDoor.Frame(by.x, by.y, by.z, -1, 0);
            Docking.Berth berth = new Docking.Berth() {
                @Override public String id() { return "test:1"; }
                @Override public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> level() { return w.y.level.dimension(); }
                @Override public ShipDoor.Frame doorway() { return door; }
                @Override public java.util.Optional<String> refusal(ServerPlayer q) { return shut[0] ? java.util.Optional.of("voyage.dock.not_friends") : java.util.Optional.empty(); }
            };
            shut[0] = true;
            helper.assertTrue(Docking.dockAt(p, berth).isPresent() && !Docking.taken(berth), "Not where they may not");
            shut[0] = false;
            var no = Docking.dockAt(p, berth);
            helper.assertTrue(no.isEmpty() && Docking.taken(berth) && w.a.docked() != 0, "Docked at the berth: " + no.orElse(""));
            Docking.forTestsArrive(server);
            Docking.forTestsSecond(server);
            Vec3 collar = w.a.collar().orElseThrow()[0];
            helper.assertTrue(collar.distanceTo(new Vec3(by.x, by.y + ShipDoor.HIGH / 2, by.z)) < 1 && w.a.docked() != 0, "Its collar is at the doorway: " + collar);
            helper.assertTrue(Interiors.enter(p, w.a), "Inside");
            int own = record(p).plot();
            Interiors.toHatchForTests(p, own);
            walk(helper, p, "into the station");
            helper.assertTrue(p.level() == w.y.level, "In the station's world");
            walk(helper, p, "back aboard");
            helper.assertTrue(inside(p, own), "In the ship again");
            Docking.apart(w.a);
            Doorways.forTestsTick(server);
            for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(by).offset(1, -6, -12), BlockPos.containing(by).offset(1, 8, 12))) w.y.level.removeBlock(b, false);
            helper.assertTrue(!Docking.taken(berth) && w.a.docked() == 0 && Doorways.forTestsDoor(p).isEmpty(), "Away again, and the hatch shut");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "inside_dock_lost", timeoutTicks = 100, skyAccess = true)
    public static void nobodyIsLostWhenADockedShipGoes(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p, friend = w.friend;
        try {
            w.befriend(helper);
            w.dock(helper);
            Interiors.enter(p, w.a);
            Interiors.enter(friend, w.b);
            int own = record(p).plot(), over = record(friend).plot();
            // A mark that was lost with an unloaded body comes back.
            w.b.setDocked(0);
            Docking.forTestsSecond(p.server);
            helper.assertTrue(w.b.docked() == w.a.getId(), "Marked as docked again");
            // A recall takes them apart and the guest is home at once.
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            Vec3 spot = w.b.position();
            Voyage.recall(w.b, w.y.level, w.b.blockPosition().above(2));
            helper.assertTrue(inside(p, own) && w.a.docked() == 0 && w.b.docked() == 0, "A recalled ship is let go and its guest is home");
            w.b.setPos(spot);
            Docking.dock(p, w.a, w.b);
            helper.assertTrue(w.b.docked() == w.a.getId(), "Docked again");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            helper.assertTrue(inside(p, over) && inside(friend, over), "Both in the friend's ship");
            // The ship they are in is beaten: it is crippled, still docked, and both stay.
            w.b.hurt(w.y.level.damageSources().genericKill(), 1e9f);
            helper.assertTrue(w.b.isAlive() && w.b.crippled() && inside(p, over) && inside(friend, over) && w.a.docked() == w.b.getId(), "Nobody is thrown out");
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            helper.assertTrue(inside(p, own), "And the guest can walk home");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "inside_dock_guest", timeoutTicks = 100, skyAccess = true)
    public static void aGuestWhoseOwnShipIsCrippledStaysAGuest(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p;
        try {
            w.befriend(helper);
            w.dock(helper);
            Interiors.enter(p, w.a);
            Interiors.forTestsUse(p, Rooms.Piece.HATCH);
            int over = record(w.friend).plot();
            w.a.hurt(w.y.level.damageSources().genericKill(), 1e9f);
            helper.assertTrue(w.a.crippled() && inside(p, over) && w.b.docked() == w.a.getId(), "They stay where they are");
            helper.assertTrue(Interiors.leave(p, false) && p.level() == w.y.level, "And leave by its door like anyone");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    /** Those inside are told what the ship does, and nobody else is. */
    @GameTest(template = "floor", batch = "inside_ride", timeoutTicks = 100, skyAccess = true)
    public static void onlyThoseInsideAreToldOfTheRide(GameTestHelper helper) {
        Pair w = new Pair(helper);
        var server = w.p.server;
        try {
            helper.assertTrue(Rides.told(server).isEmpty(), "Nobody is inside");
            helper.assertTrue(Interiors.enter(w.p, w.a), "In");
            var told = Rides.told(server);
            helper.assertTrue(told.keySet().equals(java.util.Set.of(w.p)), "Only the one inside is told");
            var r = told.get(w.p);
            helper.assertTrue(r.dim().equals(w.a.level().dimension().location()) && r.x() == w.a.getX() && r.yaw() == w.a.getYRot() && r.hit() == 0
                    && r.warp() == 0 && !r.is(dev.primordia.neoforge.voyage.VoyagePayloads.Ride.PILOT), "Of the ship they are in: " + r);
            w.b.hurt(w.y.level.damageSources().generic(), 5);
            helper.assertTrue(Rides.told(server).get(w.p).hit() == 0, "Not of a hit on another");
            w.a.hurt(w.y.level.damageSources().generic(), 5);
            helper.assertTrue(Rides.told(server).get(w.p).hit() > 0, "But of one on theirs");
            helper.assertTrue(Interiors.leave(w.p, false) && Rides.told(server).isEmpty(), "Out again, nobody is told");
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    /** With the owner at the helm a friend can walk to the cockpit, sees them there, and gets the next seat to look out. */
    @GameTest(template = "floor", batch = "inside_crew", timeoutTicks = 100, skyAccess = true)
    public static void aFriendSitsBesideThePilot(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p, friend = w.friend;
        try {
            w.befriend(helper);
            helper.assertTrue(w.a.getControllingPassenger() == p, "The owner flies");
            friend.stopRiding();
            helper.assertTrue(Interiors.enter(friend, w.a), "The friend goes inside");
            int plot = record(p).plot();
            var crew = Rides.crew(w.a, plot);
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.Entry helm = Rooms.of(w.a.design()).posts().helm();
            helper.assertTrue(crew.size() == 1 && crew.get(0).id().equals(p.getUUID()) && crew.get(0).x() == c.x() + helm.x() && crew.get(0).z() == c.z() + helm.z(), "The owner is seen at the helm: " + crew);
            helper.assertTrue(Rides.told(p.server).get(friend).is(dev.primordia.neoforge.voyage.VoyagePayloads.Ride.PILOT) && Rides.inside(w.a).equals(java.util.List.of(friend)), "And the ship has a pilot");
            Interiors.forTestsUse(friend, Rooms.Piece.HELM);
        } catch (RuntimeException e) {
            w.cleanUp();
            throw e;
        }
        helper.runAfterDelay(20, () -> {
            try {
                helper.assertTrue(friend.getVehicle() == w.a && w.a.seatOf(friend) == 1 && w.a.getControllingPassenger() == p, "The friend has the next seat, and the owner still flies");
                var crew = Rides.crew(w.a, record(p).plot());
                helper.assertTrue(crew.size() == 2, "Both would be seen: " + crew);
            } finally {
                w.cleanUp();
            }
            helper.succeed();
        });
    }

    /** The land and the ships outside are made up only for those inside who want to see them, and load no chunk. */
    @GameTest(template = "floor", batch = "inside_land", timeoutTicks = 200, skyAccess = true)
    public static void theLandOutsideLoadsNoChunk(GameTestHelper helper) {
        Pair w = new Pair(helper);
        var in = w.y.level;
        var far = dev.primordia.core.voyage.ship.Land.round(w.a.getX(), w.a.getZ()).stream().filter(s -> s.ring() == 2 && !in.hasChunk(s.x0() >> 4, s.z0() >> 4)).toList();
        helper.assertTrue(far.size() > 20, "Land that isn't loaded: " + far.size());
        helper.assertTrue(dev.primordia.neoforge.voyage.Outlook.near(w.a).equals(java.util.List.of(w.b)) && dev.primordia.neoforge.voyage.Outlook.near(w.b).equals(java.util.List.of(w.a)), "Each sees the other ship and not its own");
        dev.primordia.neoforge.voyage.Outlook.forTestsAsk(w.p, true);
        helper.assertTrue(!dev.primordia.neoforge.voyage.Outlook.forTestsLooks(w.p), "Not from outside");
        helper.assertTrue(Interiors.enter(w.p, w.a), "In");
        helper.runAfterDelay(10, () -> {
            boolean before = dev.primordia.neoforge.voyage.Outlook.forTestsLooks(w.p);
            dev.primordia.neoforge.voyage.Outlook.forTestsAsk(w.p, true);
            helper.runAfterDelay(120, () -> {
                try {
                    helper.assertTrue(!before, "Nothing for a client that didn't ask");
                    long seen = far.stream().filter(s -> dev.primordia.neoforge.voyage.Outlook.forTestsTile(in, s).isPresent()).count();
                    helper.assertTrue(seen > 20, "The far land is known: " + seen);
                    helper.assertTrue(far.stream().noneMatch(s -> in.hasChunk(s.x0() >> 4, s.z0() >> 4)), "And none of it loaded");
                    dev.primordia.neoforge.voyage.Outlook.forTestsAsk(w.p, false);
                    helper.assertTrue(!dev.primordia.neoforge.voyage.Outlook.forTestsLooks(w.p), "Turned off, nothing more is sent");
                } finally {
                    w.cleanUp();
                }
                helper.succeed();
            });
        });
    }

    /** A door goes dark first, takes them once however often it is used, and they come out before it, looking away from the ship. */
    @GameTest(template = "floor", batch = "inside_airlock", timeoutTicks = 100, skyAccess = true)
    public static void aDoorTakesAMoment(GameTestHelper helper) {
        Pair w = new Pair(helper);
        ServerPlayer p = w.p;
        p.stopRiding();
        w.a.setYRot(90);
        Vec3 door = dev.primordia.core.voyage.ShipMesh.opening(w.a.design(), ModuleKind.BAY_DOOR).map(d -> new Vec3(d[1][0] - d[0][0], 0, d[1][2] - d[0][2]).normalize()).orElseThrow();
        Vec3 out = door.yRot(-w.a.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        // Facing the door, a little to one side.
        p.setYRot((float) Math.toDegrees(Math.atan2(out.x, -out.z)) + 20);
        helper.assertTrue(Interiors.enter(p, w.a), "In");
        float inside = Rooms.of(w.a.design()).entry().yaw();
        helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - inside - 20)) < 1, "They look on the way they did: " + p.getYRot() + " and " + inside);
        p.setYRot(inside + 180);
        Interiors.forTestsClick(p, Rooms.Piece.DOOR);
        Interiors.forTestsClick(p, Rooms.Piece.DOOR);
        helper.assertTrue(inside(p, record(p).plot()), "Not yet");
        helper.runAfterDelay(12, () -> {
            try {
                Vec3 from = p.position().subtract(w.a.position());
                helper.assertTrue(p.level() == w.y.level, "Out");
                helper.assertTrue(from.dot(out) > 0 && p.getLookAngle().dot(out) > 0.9, "Before the door and looking away from it: " + from + " " + p.getLookAngle());
            } finally {
                w.cleanUp();
            }
            helper.succeed();
        });
    }

    /** Players are creatures: the smallest body and the biggest both get from the bay door to every room, and up the ladder. */
    @GameTest(template = "floor", batch = "inside_bodies", timeoutTicks = 100, skyAccess = true)
    public static void everyBodyFitsThroughTheRooms(GameTestHelper helper) {
        Pair w = new Pair(helper);
        try {
            helper.assertTrue(Interiors.enter(w.p, w.a), "In");
            ServerLevel in = rooms(w.p);
            // One of every room there is.
            ShipLayout all = with(with(collared(), "engine_station", Rooms.Piece.CONSOLE), "hold", Rooms.Piece.BAY);
            for (String[] room : new String[][]{{"quarters", "NEST"}, {"galley", "LARDER"}, {"bunk_room", "BUNK"}, {"workshop", "BENCH"}}) all = with(all, room[0], Rooms.Piece.valueOf(room[1]));
            Interiors.forTestsRoom(w.p, record(w.p).plot(), all);
            Rooms.Shell shell = Rooms.of(all);
            Rooms.Corner c = Rooms.corner(record(w.p).plot());
            for (double[] body : new double[][]{{0.3, 0.5}, {0.9, 2.5}}) {
                java.util.Deque<BlockPos> next = new java.util.ArrayDeque<>();
                java.util.Set<BlockPos> been = new java.util.HashSet<>();
                next.add(BlockPos.containing(c.x() + shell.entry().x(), c.y() + shell.entry().y(), c.z() + shell.entry().z()));
                while (!next.isEmpty()) {
                    BlockPos at = next.poll();
                    if (!been.add(at)) continue;
                    boolean ladder = Interiors.pieceAt(w.p.server, at) == Rooms.Piece.LADDER;
                    for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                        BlockPos to = at.relative(d);
                        if (d == net.minecraft.core.Direction.UP && !ladder) continue;
                        // The whole way from the middle of one block to the middle of the next.
                        if (in.noBlockCollision(null, room(at, body).minmax(room(to, body)))) next.add(to);
                    }
                }
                String who = "A body " + body[1] + " high";
                for (Rooms.Piece piece : new Rooms.Piece[]{Rooms.Piece.HELM, Rooms.Piece.HATCH, Rooms.Piece.DOOR, Rooms.Piece.DISPLAY, Rooms.Piece.CONSOLE, Rooms.Piece.BAY,
                        Rooms.Piece.NEST, Rooms.Piece.BUNK, Rooms.Piece.LARDER, Rooms.Piece.STOVE, Rooms.Piece.BENCH}) {
                    helper.assertTrue(shell.pieces().entrySet().stream().filter(e -> e.getValue() == piece).anyMatch(e -> {
                        Vec3 mid = Vec3.atCenterOf(new BlockPos(c.x() + e.getKey().x(), c.y() + e.getKey().y(), c.z() + e.getKey().z()));
                        return been.stream().anyMatch(b -> Vec3.atBottomCenterOf(b).add(0, body[1] * 0.85, 0).distanceTo(mid) < 3);
                    }), who + " gets to the " + piece);
                }
                long floors = shell.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE && e.getKey().y() % Rooms.UP == 1).map(java.util.Map.Entry::getKey)
                        .filter(s -> !been.contains(new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z()))).count();
                helper.assertTrue(floors == 0, who + " can stand on every floor, but for " + floors + " places");
            }
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    /** Parts laid out one by one ({@link dev.primordia.core.voyage.ship.Fit}): all of each is drawn, and the smallest body and the biggest both get from the door to its helm, its seats and its decks. */
    @GameTest(template = "floor", batch = "inside_fits", timeoutTicks = 200, skyAccess = true)
    public static void everyBodyGetsAboutInEveryBridge(GameTestHelper helper) {
        Pair w = new Pair(helper);
        try {
            helper.assertTrue(Interiors.enter(w.p, w.a), "In");
            ServerLevel in = rooms(w.p);
            int plot = record(w.p).plot();
            Rooms.Corner c = Rooms.corner(plot);
            java.util.Set<Object> seen = new java.util.HashSet<>();
            for (String id : dev.primordia.core.voyage.ship.Modules.ids()) {
                var v = dev.primordia.core.voyage.ship.Modules.get(id).orElseThrow();
                boolean bay = v.kind() == ModuleKind.BAY_DOOR;
                if (v.kind() != ModuleKind.COCKPIT && !bay || v.fit().isEmpty() || !seen.add(java.util.List.of(v.fit(), v.inside()))) continue;
                ShipLayout l = bay ? ShipLayout.empty(id).place(new ShipLayout.Placed("cabin", 1, 1, 2)).place(new ShipLayout.Placed("cockpit", 1, 1, 3)).place(new ShipLayout.Placed(id, 1, 0, 2))
                        : ShipLayout.empty(id).place(new ShipLayout.Placed("cabin", 1, 1, 2)).place(new ShipLayout.Placed("bay_door", 2, 1, 2)).place(new ShipLayout.Placed(id, v.size().wide() > 2 ? 0 : 1, 1, 3));
                Interiors.forTestsRoom(w.p, plot, l);
                Rooms.Shell shell = Rooms.of(l);
                shell.pieces().forEach((at, piece) -> helper.assertTrue(in.getBlockState(new BlockPos(c.x() + at.x(), c.y() + at.y(), c.z() + at.z())).isAir() == (piece == Rooms.Piece.FREE), id + ": " + piece + " is drawn"));
                for (double[] body : new double[][]{{0.3, 0.5}, {0.9, 2.5}}) {
                    java.util.Deque<Vec3> next = new java.util.ArrayDeque<>();
                    java.util.Set<Vec3> been = new java.util.HashSet<>();
                    next.add(new Vec3(c.x() + Math.floor(shell.entry().x()) + 0.5, c.y() + shell.entry().y(), c.z() + Math.floor(shell.entry().z()) + 0.5));
                    while (!next.isEmpty()) {
                        Vec3 at = next.poll();
                        if (!been.add(at)) continue;
                        if (Interiors.pieceAt(w.p.server, BlockPos.containing(at)) == Rooms.Piece.LADDER && in.noBlockCollision(null, body(at, body).expandTowards(0, 1, 0))) next.add(at.add(0, 1, 0));
                        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (double lift : new double[]{0, 0.375, 0.6, 1.2}) { // walks, steps up, jumps
                            Vec3 over = at.add(0, lift, 0), to = over.relative(d, 0.5);
                            if (!in.noBlockCollision(null, body(at, body).minmax(body(over, body))) || !in.noBlockCollision(null, body(over, body).minmax(body(to, body)))) continue;
                            for (int i = 0; i < 64 && in.noBlockCollision(null, body(to.add(0, -1 / 16.0, 0), body)); i++) to = to.add(0, -1 / 16.0, 0);
                            next.add(new Vec3(to.x, Math.round(to.y * 16) / 16.0, to.z));
                            break;
                        }
                    }
                    String who = id + ": a body " + body[1] + " high";
                    for (Vec3 at : been) helper.assertTrue(Interiors.forTestsInRoom(w.p.server, at), who + " is left alone at " + at.subtract(c.x(), c.y(), c.z()));
                    shell.pieces().forEach((at, piece) -> {
                        if (piece != Rooms.Piece.HELM && piece != Rooms.Piece.SEAT) return;
                        Vec3 mid = new Vec3(c.x() + at.x() + 0.5, c.y() + at.y() + 0.5, c.z() + at.z() + 0.5);
                        helper.assertTrue(been.stream().anyMatch(b -> b.add(0, body[1] * 0.85, 0).distanceTo(mid) < 3 && Math.abs(b.y - mid.y) < 1.5), who + " gets to the " + piece + " at " + at + ", but only to " + been.stream().map(b -> b.subtract(c.x(), c.y(), c.z())).sorted(java.util.Comparator.comparingDouble(b -> -b.z)).limit(6).toList());
                    });
                    for (ShipLayout.Placed m : l.modules()) for (ShipLayout.Cell cell : m.cells()) helper.assertTrue(been.stream().anyMatch(b -> Math.floorDiv((int) Math.floor(b.x) - c.x(), Rooms.ACROSS) + Rooms.CELL_X == cell.x()
                            && Math.floorDiv((int) Math.floor(b.z) - c.z(), Rooms.ACROSS) + Rooms.CELL_Z == cell.z() && Math.floorDiv((int) Math.floor(b.y) - c.y(), Rooms.UP) == cell.y()), who + " gets to every part of it, but not to " + cell);
                }
            }
            helper.assertTrue(seen.size() >= 14, "Every layout was tried: " + seen.size());
        } finally {
            w.cleanUp();
        }
        helper.succeed();
    }

    private static AABB body(Vec3 v, double[] body) {
        return new AABB(v.x - body[0] / 2, v.y, v.z - body[0] / 2, v.x + body[0] / 2, v.y + body[1], v.z + body[0] / 2);
    }

    /** The rooms of a home aboard (interiors brief R1): the Galley feeds, the bench crafts, and the Workshop mends a little for iron. */
    @GameTest(template = "floor", batch = "inside_home", timeoutTicks = 100, skyAccess = true)
    public static void theRoomsOfAHomeAboardWork(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout home = with(with(with(collared(), "quarters", Rooms.Piece.NEST), "galley", Rooms.Piece.LARDER), "workshop", Rooms.Piece.BENCH);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), home.withName("Hearth"));
            s.setOnGround(true);
            helper.assertTrue(s.stats().has(dev.primordia.core.voyage.ship.RoomKind.GALLEY) && s.stats().bunks() == 2, "The rooms work");
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = record(p).plot();
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.Shell shell = Rooms.of(home);
            ServerLevel in = rooms(p);
            for (Rooms.Piece piece : new Rooms.Piece[]{Rooms.Piece.NEST, Rooms.Piece.BUNK, Rooms.Piece.LARDER, Rooms.Piece.STOVE, Rooms.Piece.BENCH})
                for (Rooms.Spot at : shell.all(piece)) helper.assertTrue(Interiors.pieceAt(p.server, new BlockPos(c.x() + at.x(), c.y() + at.y(), c.z() + at.z())) == piece
                        && !in.getBlockState(new BlockPos(c.x() + at.x(), c.y() + at.y(), c.z() + at.z())).isAir(), "The " + piece + " is drawn");

            // Food eaten aboard a ship with a Galley fills a fifth more.
            p.getFoodData().setFoodLevel(4);
            p.getFoodData().setSaturation(0);
            ItemStack bread = new ItemStack(Items.BREAD);
            float fills = bread.getFoodProperties(p).saturation();
            ItemStack left = bread.copy().finishUsingItem(in, p);
            net.neoforged.neoforge.event.EventHooks.onItemUseFinish(p, bread, 0, left);
            helper.assertTrue(Math.abs(p.getFoodData().getSaturationLevel() - fills * 1.2f) < 0.01f, "Bread fills " + fills * 1.2f + ", not " + p.getFoodData().getSaturationLevel());

            // The Fitter's bench is a crafting grid.
            Interiors.forTestsUse(p, Rooms.Piece.BENCH);
            helper.assertTrue(p.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu, "The bench opens a crafting grid");
            p.closeContainer();

            // It crafts, and the recipe book takes what the player doesn't carry from the hold: here two planks of theirs, and six of the ship's.
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.getInventory().setItem(3, new ItemStack(Items.OAK_PLANKS, 2));
            s.bay().setItem(1, new ItemStack(Items.OAK_PLANKS, 10));
            var chest = p.server.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.withDefaultNamespace("chest")).orElseThrow();
            p.awardRecipes(List.of(chest));
            Interiors.forTestsUse(p, Rooms.Piece.BENCH);
            var table = (net.minecraft.world.inventory.CraftingMenu) p.containerMenu;
            table.handlePlacement(false, chest, p);
            helper.assertTrue(table.getSlot(0).getItem().is(Items.CHEST), "A chest can be made: " + table.getSlot(0).getItem());
            helper.assertTrue(s.bay().getItem(1).getCount() == 4 && p.getInventory().countItem(Items.OAK_PLANKS) == 0, "Six planks came from the hold: " + s.bay().getItem(1));
            table.clicked(0, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p);
            helper.assertTrue(p.getInventory().countItem(Items.CHEST) == 1 && s.bay().getItem(1).getCount() == 4, "One chest, and nothing more is taken");
            for (int i = 46; i < table.slots.size(); i++) {
                table.clicked(i, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p);
                table.clicked(i, 0, net.minecraft.world.inventory.ClickType.PICKUP, p);
                table.clicked(i, 0, net.minecraft.world.inventory.ClickType.THROW, p);
                table.clicked(i, 5, net.minecraft.world.inventory.ClickType.SWAP, p);
            }
            helper.assertTrue(table.slots.size() > 46 && table.getCarried().isEmpty() && s.bay().getItem(1).getCount() == 4 && p.getInventory().countItem(Items.OAK_PLANKS) == 0, "The hold can't be emptied through the bench by hand");
            p.closeContainer();
            s.bay().clearContent();

            // Near the bench, out of a fight, the hull mends 1% for an ingot from the hold, every three seconds, up to 60%.
            Rooms.Spot b = shell.all(Rooms.Piece.BENCH).get(0);
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            BlockPos near = BlockPos.withinManhattanStream(new BlockPos(c.x() + b.x(), c.y() + b.y(), c.z() + b.z()), 2, 0, 2)
                    .filter(at -> Interiors.pieceAt(p.server, at) == Rooms.Piece.FREE && Interiors.pieceAt(p.server, at.above()) == Rooms.Piece.FREE).findFirst().orElseThrow().immutable();
            p.teleportTo(near.getX() + 0.5, near.getY(), near.getZ() + 0.5);
            s.bay().setItem(0, new ItemStack(Items.IRON_INGOT, 2));
            float max = s.getMaxHealth();
            s.setHealth(max * 0.3f);
            s.forTestsUnhit();
            Interiors.forTestsSecond(p);
            helper.assertTrue(Math.abs(s.getHealth() - max * 0.31f) < 0.01f && s.bay().getItem(0).getCount() == 1, "It mends 1% for an ingot: " + s.getHealth() / max);
            Interiors.forTestsSecond(p);
            helper.assertTrue(Math.abs(s.getHealth() - max * 0.31f) < 0.01f, "Not again for three seconds");
            s.forTestsUnhit();
            s.setHealth(max * 0.6f);
            Interiors.forTestsSecond(p);
            helper.assertTrue(s.getHealth() == max * 0.6f && s.bay().getItem(0).getCount() == 1, "Never past 60%, and nothing is paid");
            s.setHealth(max * 0.3f);
            s.forTestsUnhit();
            s.hurt(p.damageSources().generic(), 1);
            Interiors.forTestsSecond(p);
            helper.assertTrue(s.getHealth() <= max * 0.3f && s.bay().getItem(0).getCount() == 1, "Not just after a hit");
            Interiors.leave(p, true);
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The Gunnery (Gunner station): its desk seats whoever uses it in the gunner's seat. */
    @GameTest(template = "floor", batch = "inside_guns", timeoutTicks = 100, skyAccess = true)
    public static void theGunnersDeskSeatsYouAtTheGuns(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout armed = with(collared(), "gunnery", Rooms.Piece.GUN_DESK);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), armed.withName("Bastion"));
            s.setOnGround(true);
            helper.assertTrue(s.stats().has(dev.primordia.core.voyage.ship.RoomKind.GUNNERY) && s.stats().seats() >= 2, "The Gunnery works and gives a seat");
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = record(p).plot();
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.Spot d = Rooms.of(armed).all(Rooms.Piece.GUN_DESK).get(0);
            helper.assertTrue(Interiors.pieceAt(p.server, new BlockPos(c.x() + d.x(), c.y() + d.y(), c.z() + d.z())) == Rooms.Piece.GUN_DESK, "The desk is drawn");
            Interiors.forTestsUse(p, Rooms.Piece.GUN_DESK);
            Jumps.forTestsRemountNow(p.server);
            helper.assertTrue(p.getVehicle() == s && s.seatOf(p) == dev.primordia.core.voyage.BeltRules.GUNNER, "The desk seats you at the guns");
            helper.assertTrue(dev.primordia.neoforge.voyage.ShipTools.mayUse(p, s, dev.primordia.core.voyage.ShipPart.PULSE_CANNON), "Where a weapon may be fired");
        } finally {
            p.stopRiding();
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The add-ons of the Workshop, the Engine room and the Sick bay help while they stand anywhere aboard, and stop once they are taken down. */
    @GameTest(template = "floor", batch = "inside_addons", timeoutTicks = 100, skyAccess = true)
    public static void addOnsHelpTheirRooms(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout d = with(with(with(collared(), "sick_bay", Rooms.Piece.MEDIC), "workshop", Rooms.Piece.BENCH), "engine_room", Rooms.Piece.ENGINE_BOARD);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), d.withName("Tinker"));
            s.setOnGround(true);
            s.forTestsUnhit();
            helper.assertTrue(Interiors.enter(p, s), "In");
            int plot = record(p).plot();
            Rooms.Corner c = Rooms.corner(plot);
            List<BlockPos> free = Rooms.of(record(p).design()).all(Rooms.Piece.FREE).stream().map(f -> new BlockPos(c.x() + f.x(), c.y() + f.y(), c.z() + f.z())).toList();
            for (var a : dev.primordia.core.voyage.ship.AddOn.values()) helper.assertTrue(!dev.primordia.neoforge.voyage.AddOns.forTestsHas(s, a), "None yet: " + a);
            float max = s.getMaxHealth();
            s.bay().addItem(new ItemStack(Items.IRON_INGOT, 8));
            s.setHealth(max * 0.3f);
            Interiors.forTestsWorkshop(s);
            helper.assertTrue(Math.abs(s.getHealth() - max * 0.31f) < 0.01f, "One in a hundred for an ingot: " + s.getHealth() + " of " + max);
            int spool = dev.primordia.neoforge.voyage.space.Warps.forTestsSpoolOf(s);
            p.setHealth(10);
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 600));
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            dev.primordia.neoforge.voyage.SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() == 11 && p.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "The bay alone mends one and cures nothing");

            int slow = secondsToMend(s);
            int i = 0;
            for (var a : dev.primordia.core.voyage.ship.AddOn.values()) rooms(p).setBlockAndUpdate(free.get(i++), dev.primordia.neoforge.voyage.AddOns.BLOCKS.get(a).get().defaultBlockState());
            for (var a : dev.primordia.core.voyage.ship.AddOn.values())
                helper.assertTrue(dev.primordia.neoforge.voyage.AddOns.forTestsHas(s, a) == s.stats().has(a.room), "Each helps a room the ship has: " + a);
            s.setHealth(max * 0.7f);
            Interiors.forTestsWorkshop(s);
            helper.assertTrue(Math.abs(s.getHealth() - max * 0.72f) < 0.01f && s.bay().countItem(Items.IRON_INGOT) == 6, "Twice as much for an ingot, and past 60%: " + s.getHealth() + " of " + max);
            helper.assertTrue(dev.primordia.neoforge.voyage.space.Warps.forTestsSpoolOf(s) == spool * 80 / 100, "The drive charges a fifth quicker");
            int fast = secondsToMend(s);
            helper.assertTrue(fast * 2 == slow, "Systems come back sooner: " + fast + " and " + slow);
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            dev.primordia.neoforge.voyage.SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() == 13 && !p.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "Two mended, and the poison gone: " + p.getHealth());
            helper.assertTrue(dev.primordia.neoforge.voyage.SickBays.cradles(p.server, p.getUUID()), "The cradle is seen to");
            for (int k = 0; k < i; k++) rooms(p).removeBlock(free.get(k), false);
            for (var a : dev.primordia.core.voyage.ship.AddOn.values()) helper.assertTrue(!dev.primordia.neoforge.voyage.AddOns.forTestsHas(s, a), "Taken down: " + a);
        } finally {
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** How many times an Engine room's part of a second passes before a knocked-out system is back, with no time passing besides. */
    private static int secondsToMend(ShipEntity s) {
        var sys = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
        if (!s.knock(sys)) throw new AssertionError("Knocked out");
        int n = 0;
        while (s.knocked(sys) > 0 && n < 1000) {
            s.forTestsMendASecond();
            n++;
        }
        return n;
    }

    /** Whoever dies by their ship wakes up in its Quarters, and where they always did if another player killed them or there are none. */
    @GameTest(template = "floor", batch = "inside_wake", timeoutTicks = 100, skyAccess = true)
    public static void whoDiesByTheirShipWakesAboard(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), with(collared(), "quarters", Rooms.Piece.NEST).withName("Hearth"));
            s.setOnGround(true);
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            p.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, null, 0, false, false);
            p.teleportTo(y.level, s.getX() + 20, s.getY(), s.getZ(), 0, 0);
            p = dies(p, p.damageSources().fall());
            Rooms.Corner c = Rooms.corner(record(p).plot());
            Rooms.Spot n = Rooms.of(record(p).design()).all(Rooms.Piece.NEST).get(0);
            helper.assertTrue(inside(p, record(p).plot()) && p.distanceToSqr(c.x() + n.x() + 0.5, c.y() + n.y(), c.z() + n.z() + 0.5) < 9 && p.serverLevel().noCollision(p), "By the Ship's Nest, with room to stand: " + p.position() + ", the Nest at " + (c.x() + n.x()) + " " + (c.y() + n.y()) + " " + (c.z() + n.z()) + ", plot " + record(p).plot() + ", inside " + Interiors.plotOf(p) + ", free " + p.serverLevel().noCollision(p));
            helper.assertTrue(p.getHealth() == p.getMaxHealth() && p.getRespawnPosition() == null, "Well, and no place to wake up is set");
            p = dies(p, p.damageSources().starve());
            helper.assertTrue(inside(p, record(p).plot()), "A death inside does the same");

            p.teleportTo(y.level, s.getX() + 20, s.getY(), s.getZ(), 0, 0);
            ServerPlayer foe = TestPlayers.mock(helper);
            p = dies(p, p.damageSources().playerAttack(foe));
            foe.discard();
            helper.assertTrue(!Interiors.is(p.level()), "Not after another player's blow");
            p.teleportTo(y.level, s.getX() + 20, s.getY(), s.getZ(), 0, 0);
            p.setRespawnPosition(y.level.dimension(), p.blockPosition(), 0, true, false);
            p = dies(p, p.damageSources().fall());
            helper.assertTrue(!Interiors.is(p.level()), "Nor where their own place is nearer");
        } finally {
            if (p != y.p) p.server.getPlayerList().remove(p);
            y.cleanUp();
        }
        helper.succeed();
    }

    private static ServerPlayer dies(ServerPlayer p, net.minecraft.world.damagesource.DamageSource by) {
        p.setHealth(0);
        p.die(by);
        return p.server.getPlayerList().respawn(p, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
    }

    /** The Sick bay mends a player aboard out of a fight, slowly; its station is drawn and answers to Use. */
    @GameTest(template = "floor", batch = "inside_sick_bay", timeoutTicks = 100, skyAccess = true)
    public static void theSickBayMendsYouAtRest(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout cared = with(collared(), "sick_bay", Rooms.Piece.MEDIC);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), cared.withName("Mercy"));
            s.setOnGround(true);
            helper.assertTrue(s.stats().has(dev.primordia.core.voyage.ship.RoomKind.SICK_BAY), "The Sick bay works");
            helper.assertTrue(Interiors.enter(p, s), "In");
            Rooms.Corner c = Rooms.corner(record(p).plot());
            Rooms.Spot d = Rooms.of(cared).all(Rooms.Piece.MEDIC).get(0);
            helper.assertTrue(Interiors.pieceAt(p.server, new BlockPos(c.x() + d.x(), c.y() + d.y(), c.z() + d.z())) == Rooms.Piece.MEDIC, "The station is drawn");
            p.setHealth(10);
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            dev.primordia.neoforge.voyage.SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() == 11, "One health mended: " + p.getHealth());
            dev.primordia.neoforge.voyage.SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() == 11, "Not again within 2 seconds");
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            dev.primordia.neoforge.voyage.SickBays.forTestsHurtNow(p);
            dev.primordia.neoforge.voyage.SickBays.forTestsTend(s, p);
            helper.assertTrue(p.getHealth() == 11, "Not just after a hurt");
            Interiors.forTestsUse(p, Rooms.Piece.MEDIC); // says the rule, and nothing breaks
        } finally {
            dev.primordia.neoforge.voyage.SickBays.forTestsForget(p);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The Lab: the ship a player is in pays its surveys more; its bench answers to Use; cut off from the bay door it does nothing. */
    @GameTest(template = "floor", batch = "inside_lab", timeoutTicks = 100, skyAccess = true)
    public static void theLabHelpsTheSurveysOfItsShip(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout lab = with(collared(), "lab", Rooms.Piece.STUDY_BENCH);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), lab.withName("Curio"));
            s.setOnGround(true);
            helper.assertTrue(s.stats().has(dev.primordia.core.voyage.ship.RoomKind.LAB), "The Lab works");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Labs.forTestsHelps(p) || p.distanceTo(s) <= 64, "Only near or in it");
            helper.assertTrue(Interiors.enter(p, s), "In");
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsHelps(p), "Inside it, its Lab helps your surveys");
            Rooms.Corner c = Rooms.corner(record(p).plot());
            Rooms.Spot d = Rooms.of(lab).all(Rooms.Piece.STUDY_BENCH).get(0);
            helper.assertTrue(Interiors.pieceAt(p.server, new BlockPos(c.x() + d.x(), c.y() + d.y(), c.z() + d.z())) == Rooms.Piece.STUDY_BENCH, "The bench is drawn");
            Interiors.forTestsUse(p, Rooms.Piece.STUDY_BENCH); // nothing aboard: it says how to use it
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The Greenhouse: one plant from the hold becomes eight after a day, back into the hold; only plants grow; a ship with something growing isn't scrapped. */
    @GameTest(template = "floor", batch = "inside_greenhouse", timeoutTicks = 100, skyAccess = true)
    public static void theGreenhouseGrowsEightOfOne(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout green = with(collared(), "greenhouse", Rooms.Piece.PLANTER);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), green.withName("Verdant"));
            s.setOnGround(true);
            helper.assertTrue(Interiors.enter(p, s), "In");
            s.bay().setItem(0, new ItemStack(Items.SUNFLOWER, 2));
            s.bay().setItem(1, new ItemStack(Items.OAK_LOG, 5));
            s.bay().setItem(2, new ItemStack(Items.CHERRY_SAPLING));
            Rooms.Corner c = Rooms.corner(record(p).plot());
            Rooms.Shell shell = Rooms.of(green);
            List<dev.primordia.neoforge.voyage.Beds.BedEntity> beds = new java.util.ArrayList<>();
            for (Rooms.Spot d : shell.all(Rooms.Piece.PLANTER)) {
                BlockPos at = new BlockPos(c.x() + d.x(), c.y() + d.y(), c.z() + d.z());
                helper.assertTrue(Interiors.pieceAt(p.server, at) == Rooms.Piece.PLANTER, "The bed is drawn");
                helper.assertTrue(p.level().getBlockState(at).getValue(dev.primordia.neoforge.voyage.Beds.HALF) == dev.primordia.core.voyage.ship.GrowBeds.half(shell, d).orElseThrow(), "As much of a bed as it is");
                if (dev.primordia.core.voyage.ship.GrowBeds.bed(shell, d).orElseThrow().at().equals(d)) beds.add((dev.primordia.neoforge.voyage.Beds.BedEntity) p.level().getBlockEntity(at));
            }
            helper.assertTrue(beds.size() == 3, "Three beds: " + beds.size());
            var bed = beds.getFirst();
            BlockPos at = bed.getBlockPos();
            p.teleportTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
            var told = dev.primordia.neoforge.voyage.Beds.forTestsTell(p, s, at);
            helper.assertTrue(told.getList("Hold", net.minecraft.nbt.Tag.TAG_COMPOUND).size() == 2, "The sunflower and the sapling grow, a log doesn't: " + told);
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "minecraft:oak_log");
            helper.assertTrue(bed.item().isEmpty() && s.bay().countItem(Items.OAK_LOG) == 5, "No log is planted");
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "minecraft:sunflower");
            helper.assertTrue(bed.item().is(Items.SUNFLOWER) && s.bay().countItem(Items.SUNFLOWER) == 1, "One went from the hold to the bed");
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "minecraft:cherry_sapling");
            helper.assertTrue(bed.item().is(Items.SUNFLOWER) && s.bay().countItem(Items.CHERRY_SAPLING) == 1, "A full bed takes nothing else");
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "");
            helper.assertTrue(!bed.ripe() && bed.item().is(Items.SUNFLOWER), "Not ripe yet, so nothing is picked");
            dev.primordia.neoforge.voyage.Beds.forTestsDay(bed);
            var again = (dev.primordia.neoforge.voyage.Beds.BedEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(at, bed.getBlockState(), bed.saveWithFullMetadata(p.registryAccess()), p.registryAccess());
            again.setLevel(p.level());
            helper.assertTrue(again.ripe() && again.item().is(Items.SUNFLOWER), "It is saved with its day");
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "");
            helper.assertTrue(bed.item().isEmpty() && s.bay().countItem(Items.SUNFLOWER) == 9, "Eight came back: " + s.bay().countItem(Items.SUNFLOWER));
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "");
            helper.assertTrue(s.bay().countItem(Items.SUNFLOWER) == 9, "And only once");
            // From far off nobody picks what is ripe.
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "minecraft:cherry_sapling");
            p.teleportTo(at.getX() + 30.5, at.getY(), at.getZ() + 0.5);
            dev.primordia.neoforge.voyage.Beds.forTestsDay(bed);
            dev.primordia.neoforge.voyage.Beds.forTestsAct(p, at, "");
            helper.assertTrue(bed.item().is(Items.CHERRY_SAPLING), "Nobody picks from far off");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The Chart room: its table is drawn and opens the map to read; the table gives no course. */
    @GameTest(template = "floor", batch = "inside_chart_room", timeoutTicks = 100, skyAccess = true)
    public static void theChartTableOpensTheMapToRead(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout charted = with(collared(), "chart_room", Rooms.Piece.CHART_TABLE);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), charted.withName("Wayfinder"));
            s.setOnGround(true);
            helper.assertTrue(s.stats().has(dev.primordia.core.voyage.ship.RoomKind.CHART_ROOM), "The Chart room works");
            helper.assertTrue(Interiors.enter(p, s), "In");
            Rooms.Corner c = Rooms.corner(record(p).plot());
            Rooms.Spot d = Rooms.of(charted).all(Rooms.Piece.CHART_TABLE).get(0);
            helper.assertTrue(Interiors.pieceAt(p.server, new BlockPos(c.x() + d.x(), c.y() + d.y(), c.z() + d.z())) == Rooms.Piece.CHART_TABLE, "The table is drawn");
            Interiors.forTestsUse(p, Rooms.Piece.CHART_TABLE);
            helper.assertTrue(!dev.primordia.neoforge.voyage.space.Warps.choose(p, "star:1") || !dev.primordia.neoforge.voyage.space.Deep.on(), "Standing at the table, no course is set");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The Ledger: a post's screen opened there writes its line, a call from afar doesn't, and each player keeps their own. */
    @GameTest(template = "floor", batch = "inside_ledger", timeoutTicks = 100, skyAccess = true)
    public static void theLedgerIsWrittenOnlyByBeingThere(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        ServerPlayer other = dev.primordia.neoforge.test.TestPlayers.mock(helper);
        try {
            dev.primordia.neoforge.voyage.Ledgers.forTestsForget(p);
            dev.primordia.neoforge.voyage.Ledgers.forTestsForget(other);
            var realm = dev.primordia.neoforge.voyage.EmpireRealms.realms(p.server).entrySet().iterator().next();
            String place = dev.primordia.core.galaxy.EmpireLand.STAR + realm.getValue().home();
            dev.primordia.neoforge.voyage.Empires.screen(p, dev.primordia.neoforge.voyage.Talks.CALL + realm.getKey());
            helper.assertTrue(dev.primordia.neoforge.voyage.Ledgers.of(p).lines().isEmpty(), "A call from afar writes nothing");
            dev.primordia.neoforge.voyage.Empires.screen(p, place);
            var lines = dev.primordia.neoforge.voyage.Ledgers.of(p).lines();
            helper.assertTrue(lines.size() == 1 && lines.get(0).place().equals("post:" + place) && !lines.get(0).buys().isEmpty(), "Being there writes what it buys: " + lines);
            dev.primordia.neoforge.voyage.Empires.screen(p, place);
            helper.assertTrue(dev.primordia.neoforge.voyage.Ledgers.of(p).lines().size() == 1, "Once a place");
            helper.assertTrue(dev.primordia.neoforge.voyage.Ledgers.of(other).lines().isEmpty(), "Another player's Ledger is their own");
            var table = dev.primordia.neoforge.voyage.Ledgers.forTestsTable(p, y.ship);
            var places = table.getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND);
            helper.assertTrue(places.stream().map(x -> (net.minecraft.nbt.CompoundTag) x).filter(x -> x.getString("Id").equals(place) && x.contains("Line") && x.contains("Kind")).count() == 1, "The Chart table shows the post's star and its prices: " + places);
            helper.assertTrue(table.getCompound("Here").contains("Id"), "And where the ship is");
        } finally {
            dev.primordia.neoforge.voyage.Ledgers.forTestsForget(p);
            other.discard();
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A study at the Lab's bench marks the species' Journal page, and leaving the bench stops it. */
    @GameTest(template = "floor", batch = "inside_study", timeoutTicks = 100, skyAccess = true)
    public static void aLabStudyFillsTheJournalPage(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        String species = "primordia:test_studied";
        try {
            y.ship.discard();
            ShipLayout lab = with(collared(), "lab", Rooms.Piece.STUDY_BENCH);
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), lab.withName("Curio"));
            s.setOnGround(true);
            helper.assertTrue(Interiors.enter(p, s), "In");
            dev.primordia.neoforge.voyage.Labs.forTestsBegin(p, species, "Testy", "primordia:hush");
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "Studying");
            dev.primordia.neoforge.voyage.Labs.forTestsFinish(p);
            var rec = dev.primordia.neoforge.data.Journals.get(p).species().get(species);
            helper.assertTrue(rec != null && dev.primordia.core.progress.StudyLadder.aboard(rec.study()) && rec.befriended() == 0, "Its page is marked studied, and nothing else: " + rec);
            dev.primordia.neoforge.voyage.Labs.forTestsBegin(p, species + "_2", "Other", "primordia:hush");
            dev.primordia.neoforge.voyage.Labs.forTestsSecond(p, record(p).plot(), false);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "With the Lab cut off, the study stops");
            // The bench's screen: a wild creature of another world is new, its world hangs over it, and only one aboard can be studied.
            var planet = dev.primordia.neoforge.voyage.Planets.get("primordia:hush").orElseThrow();
            var wild = dev.primordia.neoforge.voyage.PlanetLife.species(y.level, planet).get(0);
            var creature = dev.primordia.neoforge.Primordia.CREATURE.get().create(y.level);
            creature.setGenome(wild);
            creature.setPos(s.position().add(0, 2, 0));
            dev.primordia.neoforge.voyage.Specimens.forTestsStow(s, creature, "primordia:hush");
            var t = dev.primordia.neoforge.voyage.Labs.forTestsTell(p, s);
            var row = t.getList("Aboard", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
            var world = t.getList("Worlds", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
            helper.assertTrue(row.getString("Species").equals(wild.id().toString()) && !row.getBoolean("Studied") && row.contains("Body"), "It is there, and new: " + row);
            helper.assertTrue(world.getString("Id").equals("primordia:hush") && world.getInt("Of") > 0 && !world.getList("Life", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty() && world.contains("Face"), "And its world");
            helper.assertTrue(world.getList("Life", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getBoolean("Known"), "One that is aboard is no shadow");
            var bench = Interiors.forTestsTable(p, Rooms.Piece.STUDY_BENCH).orElseThrow();
            helper.assertTrue(bench.getLongArray("Floor").length > 0, "The view knows the floor");
            p.setPos(net.minecraft.core.BlockPos.of(bench.getLong("At")).getBottomCenter());
            dev.primordia.neoforge.voyage.Labs.forTestsAsk(p, "primordia:not_aboard");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "What isn't aboard can't be studied");
            dev.primordia.neoforge.voyage.Labs.forTestsAsk(p, wild.id().toString());
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "What is aboard can");
            dev.primordia.neoforge.voyage.Labs.forTestsFinish(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsTell(p, s).getList("Aboard", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getBoolean("Studied"), "And then it is studied");
        } finally {
            dev.primordia.neoforge.voyage.Labs.forTestsForget(p);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** The add-ons of the Lab, the Chart room and the Gunnery: each does nothing before it stands aboard, and its one thing after. */
    @GameTest(template = "floor", batch = "inside_addons_more", timeoutTicks = 100, skyAccess = true)
    public static void addOnsHelpTheLabTheChartRoomAndTheGunnery(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        dev.primordia.neoforge.voyage.Voids.CorsairEntity foe = null;
        try {
            y.ship.discard();
            ShipLayout d = ShipToolsGameTests.withTurret(with(with(with(collared(), "lab", Rooms.Piece.STUDY_BENCH), "chart_room", Rooms.Piece.CHART_TABLE), "gunnery", Rooms.Piece.GUN_DESK));
            ShipEntity s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), d.withName("Gadget"));
            s.setOnGround(true);
            foe = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(y.level, s.blockPosition().offset(0, 6, 40));
            foe.setNoGravity(true);
            helper.assertTrue(p.startRiding(s, true), "At the helm");
            int plot = record(p).plot();
            dev.primordia.neoforge.voyage.Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(dev.primordia.neoforge.voyage.Berths.forTestsCalled(plot) == 0, "No bell, no word of it");
            p.stopRiding();

            helper.assertTrue(Interiors.enter(p, s), "In");
            plot = record(p).plot();
            var planet = dev.primordia.neoforge.voyage.Planets.get("primordia:hush").orElseThrow();
            var wild = dev.primordia.neoforge.voyage.PlanetLife.species(y.level, planet).get(0);
            var creature = dev.primordia.neoforge.Primordia.CREATURE.get().create(y.level);
            creature.setGenome(wild);
            creature.setPos(s.position().add(0, 2, 0));
            dev.primordia.neoforge.voyage.Specimens.forTestsStow(s, creature, "primordia:hush");
            var realm = dev.primordia.neoforge.voyage.EmpireRealms.realms(p.server).entrySet().iterator().next();
            String place = dev.primordia.core.galaxy.EmpireLand.STAR + realm.getValue().home();
            dev.primordia.neoforge.voyage.Ledgers.forTestsForget(p);
            dev.primordia.neoforge.voyage.Empires.screen(p, place);
            dev.primordia.neoforge.voyage.Ledgers.forTestsAge(p, 5);

            var galaxy = dev.primordia.neoforge.voyage.Galaxies.galaxy(p.server);
            var far = galaxy.stars().stream().filter(x -> x.role() == dev.primordia.core.galaxy.Star.Role.NONE).skip(40).limit(2).toList();
            int known = charted(p);
            dev.primordia.neoforge.voyage.Galaxies.chartStar(p, List.of(), far.get(0));
            helper.assertTrue(charted(p) == known + 1, "Only the star itself is charted");
            dev.primordia.neoforge.voyage.Labs.forTestsSecond(p, plot, true);
            var bench = dev.primordia.neoforge.voyage.Labs.forTestsTell(p, s);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Labs.forTestsStudying(p) && bench.getInt("Seconds") == 30 && !bench.getBoolean("Recorder"), "Nothing is studied by itself");
            helper.assertTrue(line(p, s, place).getLong("Ago") == 5 && line(p, s, place).getCompound("Buys").isEmpty(), "The table remembers what was");
            helper.assertTrue(dev.primordia.neoforge.voyage.Turrets.forTestsReach(s) == dev.primordia.core.voyage.ship.Combat.TURRET_RANGE, "The turret reaches as ever");

            List<BlockPos> free = Interiors.forTestsFree(p.server, plot).stream().filter(b -> rooms(p).getBlockState(b).isAir()).toList();
            int i = 0;
            for (var a : dev.primordia.core.voyage.ship.AddOn.values()) if (s.stats().has(a.room)) rooms(p).setBlockAndUpdate(free.get(i++), dev.primordia.neoforge.voyage.AddOns.BLOCKS.get(a).get().defaultBlockState());
            helper.assertTrue(i == 9, "Three for each of the three rooms: " + i);
            helper.assertTrue(line(p, s, place).getLong("Ago") == 0 && !line(p, s, place).getCompound("Buys").isEmpty(), "The radio has today's prices");
            helper.assertTrue(dev.primordia.core.voyage.Ledger.ago(dev.primordia.neoforge.voyage.Ledgers.of(p).lines().get(0).day() + 5, dev.primordia.neoforge.voyage.Ledgers.of(p).lines().get(0)) == 5
                    && dev.primordia.neoforge.voyage.Ledgers.of(p).lines().get(0).buys().isEmpty(), "And writes nothing down");
            dev.primordia.neoforge.voyage.Galaxies.chartStar(p, List.of(), far.get(1));
            helper.assertTrue(charted(p) == known + 3, "The glass charts the nearest one too: " + charted(p) + " after " + known);
            dev.primordia.neoforge.voyage.Galaxies.chartStar(p, List.of(), far.get(1));
            helper.assertTrue(charted(p) == known + 3, "Going there again charts nothing");
            helper.assertTrue(dev.primordia.neoforge.voyage.Turrets.forTestsReach(s) == 40, "The turret reaches a quarter farther");
            bench = dev.primordia.neoforge.voyage.Labs.forTestsTell(p, s);
            helper.assertTrue(bench.getInt("Seconds") == 10 && bench.getBoolean("Recorder"), "The lens makes a study short");
            // Nowhere near the bench.
            p.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(free.stream().max(java.util.Comparator.comparingDouble(b -> b.distSqr(BlockPos.of(Interiors.forTestsTable(p, Rooms.Piece.STUDY_BENCH).orElseThrow().getLong("At"))))).orElseThrow()));
            dev.primordia.neoforge.voyage.Labs.forTestsSecond(p, plot, true);
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "The recorder begins by itself");
            dev.primordia.neoforge.voyage.Labs.forTestsSecond(p, plot, true);
            helper.assertTrue(dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "And goes on with nobody at the bench");
            dev.primordia.neoforge.voyage.Labs.forTestsFinish(p);
            dev.primordia.neoforge.voyage.Labs.forTestsSecond(p, plot, true);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Labs.forTestsStudying(p), "Nothing twice");

            Interiors.leave(p, true);
            helper.assertTrue(p.startRiding(s, true), "At the helm again");
            dev.primordia.neoforge.voyage.Berths.forTestsSecond(p.server, plot);
            helper.assertTrue(dev.primordia.neoforge.voyage.Berths.forTestsCalled(plot) == 1, "The bell rings for the ship " + foe.distanceTo(s) + " off");
        } finally {
            dev.primordia.neoforge.voyage.Labs.forTestsForget(p);
            dev.primordia.neoforge.voyage.Ledgers.forTestsForget(p);
            if (foe != null) foe.discard();
            y.cleanUp();
        }
        helper.succeed();
    }

    /** How many stars a player's map has charted. */
    private static int charted(ServerPlayer p) {
        return (int) dev.primordia.neoforge.voyage.Galaxies.forTestsStars(p).values().stream().filter(dev.primordia.core.galaxy.StarChart.Row::charted).count();
    }

    /** What the Chart table shows of a place's prices. */
    private static net.minecraft.nbt.CompoundTag line(ServerPlayer p, ShipEntity s, String place) {
        return dev.primordia.neoforge.voyage.Ledgers.forTestsTable(p, s).getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().map(x -> (net.minecraft.nbt.CompoundTag) x)
                .filter(x -> x.getString("Id").equals(place)).findFirst().orElseThrow().getCompound("Line");
    }

    /** The Engine room: a knocked-out system comes back twice as fast. */
    @GameTest(template = "floor", batch = "inside_engine_room", timeoutTicks = 100, skyAccess = true)
    public static void theEngineRoomMendsSystemsTwiceAsFast(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            y.ship.discard();
            ShipLayout plain = collared(), roomed = with(plain, "engine_room", Rooms.Piece.ENGINE_BOARD);
            ShipEntity a = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(), plain.withName("Plain"));
            ShipEntity b = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, y.level, y.pad.above(2), roomed.withName("Roomed"));
            helper.assertTrue(b.stats().has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM) && !a.stats().has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM), "Only one has the room");
            var sys = dev.primordia.core.voyage.ship.PowerSystem.ENGINES;
            helper.assertTrue(a.knock(sys) && b.knock(sys), "Both knocked");
            int knock = dev.primordia.core.voyage.ship.Combat.knockTicks(b.stats().mend()) / 20;
            // No game time passes here, so only the room's extra second each second counts: over a knock's length of seconds
            // it brings the pip back by itself, which in play is half the time, with the clock giving the other half.
            for (int i = 0; i < knock; i++) {
                a.forTestsMendASecond();
                b.forTestsMendASecond();
            }
            helper.assertTrue(b.knocked(sys) == 0, "The Engine room adds a second of mending each second");
            helper.assertTrue(a.knocked(sys) == 1, "Still out without it");
            a.discard();
            b.discard();
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Ship goods (spice, freight, relics) travel in the hold or in pockets: a chest aboard hands them back as it is closed. */
    @GameTest(template = "floor", batch = "inside_goods", timeoutTicks = 100, skyAccess = true)
    public static void shipGoodsStayOutOfChestsAboard(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            BlockPos at = spot(p, plot);
            ServerLevel in = rooms(p);
            in.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) in.getBlockEntity(at);
            var spice = dev.primordia.neoforge.voyage.Empires.item(dev.primordia.core.voyage.Spice.MOONSALT);
            chest.setItem(0, new ItemStack(spice, 8));
            chest.setItem(1, new ItemStack(Items.BREAD, 3));
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.openMenu(chest);
            p.closeContainer();
            helper.assertTrue(chest.getItem(0).isEmpty() && p.getInventory().countItem(spice) == 8, "The spice comes back to the pocket");
            helper.assertTrue(chest.getItem(1).is(Items.BREAD), "Bread stays in the chest");
            in.removeBlock(at, false);
            Interiors.leave(p, true);
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /**
     * Furnishing is a right (interiors brief R1): a guest can't place, break or open a chest aboard; once named, they can.
     * Each player's locker is their own, the same in every locker of the ship; a full locker keeps the ship from being
     * scrapped; a right taken back returns the locker, to the pockets aboard or as a bundle only they can take.
     */
    @GameTest(template = "floor", batch = "inside_rights", timeoutTicks = 200, skyAccess = true)
    public static void furnishingIsARightAndLockersAreYourOwn(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p, guest = TestPlayers.mock(helper);
        try {
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            java.util.List<BlockPos> free = new java.util.ArrayList<>();
            Rooms.Corner c = Rooms.corner(plot);
            Rooms.of(record(p).design()).pieces().forEach((q, piece) -> {
                BlockPos at = new BlockPos(c.x() + q.x(), c.y() + q.y(), c.z() + q.z());
                if (piece == Rooms.Piece.FREE && Interiors.pieceAt(p.server, at.below()) != Rooms.Piece.FREE && Interiors.pieceAt(p.server, at.below()) != null) free.add(at);
            });
            helper.assertTrue(free.size() >= 5, "Room for five things: " + free.size());
            BlockPos chestAt = free.get(0), stoneAt = free.get(1), lockerAt = free.get(2), placeAt = free.get(3);
            in.setBlockAndUpdate(chestAt, Blocks.CHEST.defaultBlockState());
            in.setBlockAndUpdate(stoneAt, Blocks.STONE.defaultBlockState());
            in.setBlockAndUpdate(lockerAt, dev.primordia.neoforge.voyage.Lockers.LOCKER.get().defaultBlockState());
            guest.teleportTo(in, free.get(4).getX() + 0.5, free.get(4).getY(), free.get(4).getZ() + 0.5, 0, 0);
            guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            helper.assertTrue(Interiors.plotOf(guest) == plot, "The guest stands aboard");
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            java.util.function.BiFunction<ServerPlayer, BlockPos, Boolean> use = (who, at) -> {
                who.closeContainer();
                who.gameMode.useItemOn(who, in, who.getItemInHand(hand), hand, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at), net.minecraft.core.Direction.UP, at, false));
                return who.containerMenu != who.inventoryMenu;
            };

            helper.assertTrue(!guest.gameMode.destroyBlock(stoneAt) && in.getBlockState(stoneAt).is(Blocks.STONE), "A guest breaks nothing");
            guest.setItemInHand(hand, new ItemStack(Items.OAK_PLANKS, 4));
            guest.gameMode.useItemOn(guest, in, guest.getItemInHand(hand), hand, new net.minecraft.world.phys.BlockHitResult(Vec3.atBottomCenterOf(placeAt), net.minecraft.core.Direction.UP, placeAt.below(), false));
            helper.assertTrue(in.getBlockState(placeAt).isAir() || !in.getBlockState(placeAt).is(Blocks.OAK_PLANKS), "A guest places nothing");
            guest.setItemInHand(hand, ItemStack.EMPTY);
            helper.assertTrue(!use.apply(guest, chestAt), "A guest opens no chest aboard");
            helper.assertTrue(!use.apply(guest, lockerAt), "Nor a locker");

            helper.assertTrue(p.gameMode.destroyBlock(stoneAt) && in.getBlockState(stoneAt).isAir(), "The owner breaks what they like");
            var log = Voyage.Data.get(p.server).rooms(plot).log();
            helper.assertTrue(!log.isEmpty() && log.get(log.size() - 1).who().equals(p.getUUID()) && !log.get(log.size() - 1).placed()
                    && log.get(log.size() - 1).block().equals("minecraft:stone"), "And it is written down: " + log);

            Hangars.setCrew(p, dev.primordia.core.voyage.ship.CrewRights.MINE.withFurnish(dev.primordia.core.voyage.ship.CrewRights.Access.NAMED).with(guest.getUUID(), "guest"));
            helper.assertTrue(use.apply(guest, chestAt), "Named, the guest opens the chest");
            helper.assertTrue(use.apply(p, lockerAt) && p.containerMenu.slots.get(0).container.getContainerSize() == 18, "The owner's locker has 18 slots");
            p.containerMenu.slots.get(0).set(new ItemStack(Items.BREAD, 7));
            p.closeContainer();
            helper.assertTrue(use.apply(guest, lockerAt) && guest.containerMenu.slots.get(0).getItem().isEmpty(), "The guest sees their own locker, not the owner's");
            guest.containerMenu.slots.get(1).set(new ItemStack(Items.IRON_INGOT, 3));
            guest.closeContainer();
            helper.assertTrue(use.apply(p, lockerAt) && p.containerMenu.slots.get(0).getItem().is(Items.BREAD) && p.containerMenu.slots.get(1).getItem().isEmpty(), "Each keeps their own");
            p.closeContainer();
            Voyage.Data again = Voyage.forTestsReload(p.server);
            helper.assertTrue(again.rooms(plot).locker(guest.getUUID()).get(1).is(Items.IRON_INGOT) && again.rooms(plot).locker(p.getUUID()).get(0).getCount() == 7
                    && again.rooms(plot).log().size() == log.size(), "Lockers and the log are saved");

            guest.getInventory().clearContent();
            helper.assertTrue(use.apply(guest, lockerAt), "The guest has their locker open");
            Hangars.setCrew(p, dev.primordia.core.voyage.ship.CrewRights.MINE);
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "A right taken back shuts the open locker");
            helper.assertTrue(guest.getInventory().countItem(Items.IRON_INGOT) == 3, "And returns it to the pockets, once");
            helper.assertTrue(Voyage.Data.get(p.server).rooms(plot).locker(guest.getUUID()).stream().allMatch(ItemStack::isEmpty), "Leaving it empty");

            java.util.UUID away = new java.util.UUID(77, 78);
            Hangars.setCrew(p, dev.primordia.core.voyage.ship.CrewRights.MINE.withFurnish(dev.primordia.core.voyage.ship.CrewRights.Access.NAMED).with(away, "away"));
            Voyage.Data.get(p.server).rooms(plot).locker(away).set(0, new ItemStack(Items.DIAMOND, 2));
            Hangars.setCrew(p, dev.primordia.core.voyage.ship.CrewRights.MINE);
            helper.assertTrue(p.serverLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4), e -> e.getItem().is(Items.DIAMOND)).isEmpty()
                    && p.getInventory().countItem(Items.DIAMOND) == 0, "Someone away has nothing left lying where others could take it");
            helper.assertTrue(Voyage.forTestsReload(p.server).returns(away).stream().anyMatch(st -> st.is(Items.DIAMOND) && st.getCount() == 2), "It waits for them, saved");
            Voyage.Data.get(p.server).returns(away).clear();

            Voyage.Data.get(p.server).rooms(plot).larder().set(0, new ItemStack(Items.BREAD));
            helper.assertTrue(Interiors.forTestsCrated(p.server, plot, ShipLayout.starter(Hull.DART)), "A refit without a Galley packs the larder");
            Voyage.Data.get(p.server).rooms(plot).larder().set(0, ItemStack.EMPTY);

            helper.assertTrue(Voyage.Data.get(p.server).rooms(plot).lockersHoldAnything(), "The owner's bread is still in the locker");
            Interiors.leave(p, true);
            guest.teleportTo(y.level, y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 6.5, 0, 0);
            helper.assertTrue(Interiors.forTestsLeftInside(p.server, plot).filter("voyage.inside.lockers_full"::equals).isPresent(), "A ship with a full locker isn't scrapped");
            Voyage.Data.get(p.server).rooms(plot).locker(p.getUUID()).set(0, ItemStack.EMPTY);

            // A room that an update took away: what stood in it is no longer behind a wall for good.
            for (BlockPos at : java.util.List.of(chestAt, lockerAt)) in.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            Rooms.Corner low = Rooms.low(plot);
            BlockPos lost = new BlockPos(low.x(), low.y(), low.z());
            helper.assertTrue(Interiors.pieceAt(p.server, lost) == null, "The far corner of a plot is in no room of a Dart");
            in.setBlockAndUpdate(lost, Blocks.CHEST.defaultBlockState());
            ((net.minecraft.world.Container) in.getBlockEntity(lost)).setItem(0, new ItemStack(Items.EMERALD, 5));
            Interiors.forTestsRestarted(plot);
            helper.assertTrue(Interiors.forTestsLeftInside(p.server, plot).filter("voyage.inside.not_empty"::equals).isPresent(), "A ship with a chest in a room it no longer has isn't scrapped");
            helper.assertTrue(Interiors.enter(p, y.ship), "In once more");
            helper.assertTrue(in.getBlockState(lost).isAir() && in.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6), e -> e.getItem().is(Items.EMERALD) && e.getItem().getCount() == 5).size() == 1,
                    "Going in brings what it held to the door");
            in.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6)).forEach(net.minecraft.world.entity.Entity::discard);
            Interiors.leave(p, true);
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Every module with a room can be gone into: a cargo hall whose file turned its bay kept its owner out of the whole ship (0.39.0). */
    @GameTest(template = "floor", batch = "inside_modules", timeoutTicks = 400, skyAccess = true)
    public static void everyModuleWithARoomLetsYouIn(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            var d = Voyage.Data.get(p.server);
            for (String id : dev.primordia.core.voyage.ship.Modules.BUNDLED) {
                if (!dev.primordia.core.voyage.ship.Modules.get(id).orElseThrow().kind().room()) continue;
                ShipLayout l = ShipLayout.empty(id).place(new ShipLayout.Placed("bay_door", 1, 1, 0, 2, false)).place(new ShipLayout.Placed(id, 1, 1, 1));
                if (l.of(ModuleKind.BAY_DOOR).isEmpty()) continue;
                d.putShip(record(p).withDesign(l));
                boolean in;
                try {
                    in = Interiors.enter(p, y.ship) && inside(p, record(p).plot());
                } catch (RuntimeException x) {
                    throw new IllegalStateException("Going into a ship with " + id, x);
                }
                helper.assertTrue(in, "Into a ship with " + id);
                Interiors.leave(p, true);
            }
        } finally {
            Interiors.leave(p, true);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Each cargo hall alone on a class C ship: its owner and an ally, who both joined somebody else's game, go in by the door and are still inside seconds later. */
    @GameTest(template = "floor", batch = "inside_halls", timeoutTicks = 600, skyAccess = true)
    public static void everyCargoHallLetsAnOwnerAndAnAllyStay(GameTestHelper helper) {
        Pair w = new Pair(helper);
        w.befriend(helper);
        w.p.stopRiding();
        w.friend.stopRiding();
        ShipLayout bare = ShipyardGameTests.HAVEN;
        for (ModuleKind k : new ModuleKind[]{ModuleKind.HOLD, ModuleKind.PEN}) for (var m : bare.of(k)) bare = bare.remove(m);
        String[] halls = {"iron_cargo_hall", "dome_cargo_hall", "parlour_cargo_hall", "lantern_cargo_hall", "works_cargo_hall"};
        for (int i = 0; i < halls.length; i++) {
            String id = halls[i];
            ShipLayout l = with(bare, id, Rooms.Piece.BAY);
            helper.runAfterDelay(1 + i * 80, () -> {
                Voyage.Data.get(w.p.server).putShip(record(w.p).withDesign(l));
                for (ServerPlayer who : new ServerPlayer[]{w.p, w.friend}) {
                    helper.assertTrue(who.level() == w.y.level, "Outside before " + id);
                    Interiors.forTestsGoIn(who, w.a);
                }
            });
            helper.runAfterDelay(70 + i * 80, () -> {
                for (ServerPlayer who : new ServerPlayer[]{w.p, w.friend}) {
                    helper.assertTrue(inside(who, record(w.p).plot()) && rooms(who).noCollision(who), (who == w.p ? "The owner" : "An ally") + " stays inside with " + id);
                    Interiors.leave(who, true);
                }
            });
        }
        helper.runAfterDelay(5 + halls.length * 80, () -> {
            w.cleanUp();
            helper.succeed();
        });
    }

    /** Off a big ship you land beside it or on top, never in the middle of it, and whoever is in there already is brought out. */
    @GameTest(template = "floor", batch = "inside_hull", timeoutTicks = 200, skyAccess = true)
    public static void nobodyGetsOffIntoTheHull(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper, ShipyardGameTests.HAVEN);
        ServerPlayer p = y.p;
        try {
            ShipEntity s = y.ship;
            for (double up : new double[]{0, 1.5, 30}) for (boolean ground : new boolean[]{true, false}) {
                s.setPos(s.getX(), y.pad.getY() + 1 + up, s.getZ());
                s.setOnGround(ground);
                helper.assertTrue(p.startRiding(s, true), "Seated");
                p.stopRiding();
                helper.assertTrue(p.level() == y.level && !shut(s, p), "Off it clear of the hull, " + up + " up: " + p.position().subtract(s.position()));
            }
            s.setPos(s.getX(), y.pad.getY() + 1, s.getZ());
            var cabin = s.design().of(ModuleKind.CABIN).get(1);
            float[] o = ShipMesh.model(s.design()).origin();
            Vec3 in = s.position().add(new Vec3(o[0] / 16 + (cabin.x() + 0.5) * ShipLayout.ACROSS, o[1] / 16 + cabin.y() * ShipLayout.UP + 0.3, o[2] / 16 + (cabin.z() + 0.5) * ShipLayout.ACROSS)
                    .yRot(-s.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
            p.teleportTo(in.x, in.y, in.z);
            helper.assertTrue(shut(s, p), "In the middle of a cabin");
            s.setDeltaMovement(Vec3.ZERO);
            s.forTestsFreeWalledIn();
            helper.assertTrue(shut(s, p), "Not at the first look");
            s.forTestsFreeWalledIn();
            // A hair smaller: right against a block, the last digits of a place this far out decide whether the two touch.
            helper.assertTrue(!shut(s, p) && y.level.noBlockCollision(p, p.getBoundingBox().deflate(1e-6)), "Brought out: shut " + shut(s, p) + ", " + p.position().subtract(s.position()) + " from the ship, in the way "
                    + BlockPos.betweenClosedStream(p.getBoundingBox()).filter(b -> !y.level.getBlockState(b).isAir()).map(b -> b.subtract(s.blockPosition()).toShortString() + " " + y.level.getBlockState(b)).toList());
            Vec3 stood = p.position();
            s.forTestsFreeWalledIn();
            s.forTestsFreeWalledIn();
            helper.assertTrue(p.position().equals(stood), "And then left alone");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    private static boolean shut(ShipEntity s, ServerPlayer p) {
        Vec3 at = p.position().subtract(s.position()).yRot(s.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        return dev.primordia.core.voyage.ship.HullWalk.shut(s.hull(), new double[]{at.x, at.y, at.z}, p.getBbHeight());
    }

    /** A class C ship grown to the ends of its build space keeps what stands in its rooms where it stands, and its new rooms are drawn before the plot's corner. */
    @GameTest(template = "floor", batch = "inside_flagship", timeoutTicks = 200, skyAccess = true)
    public static void aShipThatGrowsKeepsItsRoomsWhereTheyWere(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            ShipLayout haven = ShipyardGameTests.HAVEN, grown = haven;
            for (int z = ShipClass.C.z0; z < ShipClass.C.z0 + ShipClass.C.length; z++) if (grown.at(2, 2, z).isEmpty()) grown = grown.place(new ShipLayout.Placed("hold", 2, 2, z));
            for (int x = ShipClass.C.x0; x < ShipClass.C.x0 + ShipClass.C.wide; x++) if (grown.at(x, 2, -4).isEmpty()) grown = grown.place(new ShipLayout.Placed("hold", x, 2, -4));
            var d = Voyage.Data.get(p.server);
            d.putShip(record(p).withDesign(haven));
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            Rooms.Corner c = Rooms.corner(plot);
            BlockPos chest = spot(p, plot);
            in.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            d.putShip(record(p).withDesign(grown));
            Interiors.forTestsSecond(p);
            Rooms.Shell now = Rooms.of(grown);
            helper.assertTrue(in.getBlockState(chest).is(Blocks.CHEST) && Interiors.pieceAt(p.server, chest) == Rooms.Piece.FREE, "The chest is where it was");
            helper.assertTrue(now.pieces().keySet().stream().anyMatch(s -> s.x() < 0) && now.pieces().keySet().stream().anyMatch(s -> s.z() < 0), "Rooms before the corner");
            now.pieces().forEach((at, piece) -> {
                BlockPos b = new BlockPos(c.x() + at.x(), c.y() + at.y(), c.z() + at.z());
                helper.assertTrue(b.equals(chest) || in.getBlockState(b).isAir() == (piece == Rooms.Piece.FREE), "Drawn: " + piece + " at " + at);
            });
            Rooms.Spot far = now.pieces().entrySet().stream().filter(e -> e.getValue() == Rooms.Piece.FREE && e.getKey().x() < 0 && e.getKey().z() < 0).map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
            p.teleportTo(in, c.x() + far.x() + 0.5, c.y() + far.y(), c.z() + far.z() + 0.5, 0, 0);
            helper.assertTrue(Interiors.plotOf(p) == plot, "Still in this ship at its far corner");
            in.removeBlock(chest, false);
            d.putShip(record(p).withDesign(haven));
            Interiors.forTestsSecond(p);
            helper.assertTrue(in.getBlockState(new BlockPos(c.x() + far.x(), c.y() + far.y() - 1, c.z() + far.z())).isAir(), "Made smaller, nothing is left out there");
            helper.assertTrue(Interiors.pieceAt(p.server, BlockPos.containing(p.position())) != null, "And they are brought in");
        } finally {
            Interiors.leave(p, true);
            y.cleanUp();
        }
        helper.succeed();
    }

    /** A design with one more module, put in the first place where its room can be walked to. */
    private static ShipLayout with(ShipLayout d, String module, Rooms.Piece piece) {
        for (int y = 0; y < ShipClass.C.high; y++) for (int z = 0; z < ShipClass.C.length; z++) for (int x = 0; x < ShipClass.C.wide; x++) {
            if (d.at(x, y, z).isPresent()) continue;
            ShipLayout more = d.place(new ShipLayout.Placed(module, x, y, z));
            if (Rooms.of(more).pieces().containsValue(piece) && more.modules().size() > d.modules().size()) return more;
        }
        throw new IllegalStateException("Nowhere for a " + module);
    }

    private static AABB room(BlockPos at, double[] body) {
        Vec3 v = Vec3.atBottomCenterOf(at);
        return new AABB(v.x - body[0] / 2, v.y, v.z - body[0] / 2, v.x + body[0] / 2, v.y + body[1], v.z + body[0] / 2);
    }

    /** The shelf of finds has a globe of home from the first, one more for each landing, and stands clear of what a player puts there. */
    @GameTest(template = "floor", batch = "interiors_shelf", timeoutTicks = 200, skyAccess = true)
    public static void theShelfFillsWithTheWorldsYouLandOn(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper, ShipmateGameTests.with(ShipToolsGameTests.dart(), "quarters", Rooms.Piece.NEST));
        ServerPlayer p = y.p;
        java.util.function.Supplier<dev.primordia.core.voyage.ship.FindShelf> shelf = () -> dev.primordia.neoforge.voyage.Shelves.of(p.server, p.getUUID(), record(p).plot());
        try {
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
        } catch (RuntimeException | AssertionError e) {
            y.cleanUp();
            throw e;
        }
        int[] step = {0};
        BlockPos[] put = new BlockPos[1];
        helper.succeedWhen(() -> {
            var now = shelf.get();
            if (step[0] == 0) {
                helper.assertTrue(now.worlds().size() == 1 && now.worlds().getFirst().id().equals("home") && now.niches().size() == 1, "Home stands there: " + now.worlds().size() + " in " + now.niches().size());
                for (String w : List.of("hush", "scald", "brumal", "loft")) dev.primordia.neoforge.voyage.Shelves.forTestsLanded(p.server, p.getUUID(), "primordia:" + w);
                step[0] = 1;
            }
            now = shelf.get();
            helper.assertTrue(now.worlds().stream().map(dev.primordia.core.voyage.ship.FindShelf.World::id).toList().equals(List.of("home", "primordia:hush", "primordia:scald", "primordia:brumal", "primordia:loft")), "The worlds in the order they were reached");
            helper.assertTrue(now.worlds().get(1).name().equals("Hush") && !now.worlds().get(1).paint().equals(now.worlds().get(2).paint()), "Each its own");
            var wire = io.netty.buffer.Unpooled.buffer();
            var sent = new dev.primordia.neoforge.voyage.VoyagePayloads.Shelf(3, now);
            dev.primordia.neoforge.voyage.VoyagePayloads.Shelf.STREAM_CODEC.encode(wire, sent);
            helper.assertTrue(dev.primordia.neoforge.voyage.VoyagePayloads.Shelf.STREAM_CODEC.decode(wire).equals(sent) && !wire.isReadable(), "The same after the network");
            var first = now.niches().getFirst();
            Rooms.Corner c = Rooms.corner(record(p).plot());
            // The upper left globe is home's, as one looks at the wall; the edge of the wall beside it is no other's.
            var way = dev.primordia.neoforge.voyage.RoomView.way(first.side());
            BlockPos in = new BlockPos(c.x() + first.at().x(), c.y() + first.at().y(), c.z() + first.at().z());
            Vec3 on = Vec3.atCenterOf(in).add(Vec3.atLowerCornerOf(way.getNormal()).scale(0.5)).add(Vec3.atLowerCornerOf(way.getClockWise().getNormal()).scale(0.2)).add(0, 0.25, 0);
            helper.assertTrue(dev.primordia.neoforge.voyage.Shelves.slot(first.side(), new net.minecraft.world.phys.BlockHitResult(on, way, in, false)) == 0
                    && dev.primordia.neoforge.voyage.Shelves.slot(first.side(), new net.minecraft.world.phys.BlockHitResult(on, way.getOpposite(), in, false)) == -1, "Home is the first from the left");
            put[0] = new BlockPos(c.x() + first.at().x() + first.side().x, c.y() + first.at().y(), c.z() + first.at().z() + first.side().z);
            helper.assertTrue(rooms(p).getBlockState(put[0]).isAir(), "Nothing before it");
            rooms(p).setBlockAndUpdate(put[0], Blocks.CHEST.defaultBlockState());
            boolean moved = !shelf.get().niches().contains(first);
            rooms(p).removeBlock(put[0], false);
            helper.assertTrue(moved, "It is never behind what a player put there");
            helper.assertTrue(shelf.get().niches().contains(first), "And comes back");
            y.cleanUp();
        });
    }

    /** An ally's pennant and a plate for each of the last twelve ships beaten hang on the walls, are saved, and stand clear of what a player puts there. */
    @GameTest(template = "floor", batch = "interiors_trophies", timeoutTicks = 200, skyAccess = true)
    public static void theWallsShowAlliesAndBeatenShips(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        var server = p.server;
        var empire = dev.primordia.neoforge.voyage.EmpireRealms.everyone(server).entrySet().stream().filter(e -> !e.getValue().name().isEmpty()).findFirst().orElseThrow();
        var town = dev.primordia.core.faction.Side.town(y.town.id());
        var them = dev.primordia.core.voyage.Empire.side(empire.getKey());
        try {
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            java.util.function.Supplier<dev.primordia.core.voyage.ship.Trophies> walls = () -> dev.primordia.neoforge.voyage.Shelves.trophies(server, p.getUUID(), plot);
            helper.assertTrue(walls.get().hung().isEmpty(), "Bare at first");
            dev.primordia.neoforge.faction.Relations.restore(server, town, them, new dev.primordia.core.faction.Relation(80, dev.primordia.core.faction.Stance.ALLIED, 1, 0, 0));
            var one = walls.get().hung();
            helper.assertTrue(one.size() == 1 && one.getFirst().pennant() && one.getFirst().things().getFirst().name().equals(empire.getValue().name()), "The ally's pennant: " + one);
            for (int i = 0; i < 14; i++) dev.primordia.neoforge.voyage.Shelves.forTestsBeat(p, y.ship, i == 13 ? "" : empire.getKey());
            var saved = dev.primordia.neoforge.voyage.Shelves.forTestsSavedPlates(server, p.getUUID());
            helper.assertTrue(saved.size() == 12 && saved.getLast().colour() != saved.getFirst().colour() && saved.getLast().name().equals(y.ship.design().name()), "The last twelve are saved: " + saved);
            var all = walls.get();
            helper.assertTrue(all.hung().stream().filter(h -> !h.pennant()).mapToInt(h -> h.things().size()).sum() == Math.min(12, 4 * (int) all.hung().stream().filter(h -> !h.pennant()).count())
                    && all.hung().size() > 1, "On boards of four: " + all);
            var wire = io.netty.buffer.Unpooled.buffer();
            var sent = new dev.primordia.neoforge.voyage.VoyagePayloads.Trophies(3, all);
            dev.primordia.neoforge.voyage.VoyagePayloads.Trophies.STREAM_CODEC.encode(wire, sent);
            helper.assertTrue(dev.primordia.neoforge.voyage.VoyagePayloads.Trophies.STREAM_CODEC.decode(wire).equals(sent) && !wire.isReadable(), "The same after the network");
            var first = all.hung().getFirst();
            Rooms.Corner c = Rooms.corner(plot);
            BlockPos before = new BlockPos(c.x() + first.at().x() + first.side().x, c.y() + first.at().y(), c.z() + first.at().z() + first.side().z);
            helper.assertTrue(rooms(p).getBlockState(before).isAir(), "Nothing before it");
            rooms(p).setBlockAndUpdate(before, Blocks.CHEST.defaultBlockState());
            boolean moved = walls.get().hung().stream().noneMatch(h -> h.at().equals(first.at()) && h.side() == first.side());
            rooms(p).removeBlock(before, false);
            helper.assertTrue(moved && walls.get().equals(all), "It is never behind what a player put there, and comes back");
            dev.primordia.neoforge.faction.Relations.restore(server, town, them, new dev.primordia.core.faction.Relation(0, dev.primordia.core.faction.Stance.NEUTRAL, 1, 0, 0));
            helper.assertTrue(walls.get().hung().stream().noneMatch(dev.primordia.core.voyage.ship.Trophies.Hung::pennant), "Taken down with the alliance");
            helper.succeed();
        } finally {
            y.cleanUp();
        }
    }

    /** Using a lamp sets all of its room's, and only those. They stay so when the rooms are mended, and go with their room in a refit. */
    @GameTest(template = "floor", batch = "interiors_lamps", timeoutTicks = 200, skyAccess = true)
    public static void theLampsOfARoomAreSetByHand(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            ShipLayout dart = y.ship.design(), big = ShipyardGameTests.wayfarer();
            helper.assertTrue(Interiors.enter(p, y.ship), "In");
            int plot = record(p).plot();
            ServerLevel in = rooms(p);
            Rooms.Corner c = Rooms.corner(plot);
            java.util.function.Function<ShipLayout, java.util.Map<BlockPos, dev.primordia.core.voyage.ship.Lamps>> lamps = l -> {
                java.util.Map<BlockPos, dev.primordia.core.voyage.ship.Lamps> all = new java.util.HashMap<>();
                for (Rooms.Spot s : Rooms.of(l).all(Rooms.Piece.LIGHT)) {
                    BlockPos at = new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z());
                    all.put(at, in.getBlockState(at).getValue(Interiors.LampBlock.LAMPS));
                }
                return all;
            };
            java.util.function.Function<BlockPos, dev.primordia.core.voyage.ship.Zone> room = at -> in.getBlockState(at.below(Rooms.UP)).getValue(Interiors.DeckBlock.ZONE);
            var ROOM = dev.primordia.core.voyage.ship.Lamps.ROOM;
            var LOW = dev.primordia.core.voyage.ship.Lamps.LOW;
            helper.assertTrue(lamps.apply(dart).values().stream().allMatch(l -> l == ROOM), "As the rooms are at first");
            BlockPos one = lamps.apply(dart).keySet().stream().filter(at -> room.apply(at) == dev.primordia.core.voyage.ship.Zone.BRIDGE).findFirst().orElseThrow();
            var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(one).add(0, -0.5, 0), net.minecraft.core.Direction.DOWN, one, false);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
            in.getBlockState(one).useWithoutItem(in, p, hit);
            helper.assertTrue(lamps.apply(dart).get(one) == ROOM, "With something in hand it is only a ceiling");
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            for (int i = 0; i < LOW.ordinal(); i++) in.getBlockState(one).useWithoutItem(in, p, hit);
            var set = lamps.apply(dart);
            helper.assertTrue(set.get(one) == LOW && in.getBlockState(one).getLightEmission(in, one) == 11, "Turned low: " + set);
            // It is drawn over the middle of the room, on four blocks, and each of them is it.
            for (int dx = -2; dx <= 1; dx++) for (int dz = -1; dz <= 2; dz++) {
                BlockPos by = one.offset(dx, 0, dz);
                boolean lit = dx >= -1 && dx <= 0 && dz >= 0 && dz <= 1;
                helper.assertTrue(one.equals(Interiors.LampBlock.at(in, by)) == lit, "The lamp is drawn on it: " + dx + " " + dz);
                if (!(in.getBlockState(by).getBlock() instanceof Interiors.DeckBlock)) continue;
                var was = lamps.apply(dart).get(one);
                in.getBlockState(by).useWithoutItem(in, p, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(by).add(0, -0.5, 0), net.minecraft.core.Direction.DOWN, by, false));
                helper.assertTrue(lamps.apply(dart).get(one) == (lit ? was.next() : was), "Using the ceiling there sets it if it is: " + dx + " " + dz);
            }
            helper.assertTrue(lamps.apply(dart).equals(set), "Four times round, and as it was");
            set.forEach((at, l) -> helper.assertTrue(l == ROOM || room.apply(at) == dev.primordia.core.voyage.ship.Zone.BRIDGE, "And no other room's: " + room.apply(at)));
            Interiors.forTestsRedraw(p.server, plot, dart);
            helper.assertTrue(lamps.apply(dart).equals(set), "Mending the rooms leaves them");
            Interiors.forTestsRedraw(p.server, plot, big);
            var after = lamps.apply(big);
            helper.assertTrue(after.entrySet().stream().allMatch(e -> e.getValue() == ROOM || room.apply(e.getKey()) == dev.primordia.core.voyage.ship.Zone.BRIDGE), "A refit gives them to no other room: " + after);
            boolean same = dev.primordia.core.voyage.ship.Moves.of(dart, big).keySet().stream().anyMatch(m -> dev.primordia.core.voyage.ship.Moves.kind(m.id()).orElse("").equals("cockpit"));
            helper.assertTrue(after.containsValue(LOW) == same, "They go with their room: " + after);
            helper.succeed();
        } finally {
            y.cleanUp();
        }
    }
}
