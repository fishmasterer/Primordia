package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.Moves;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipBoards;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Boards;
import dev.primordia.neoforge.voyage.BurstPanels;
import dev.primordia.neoforge.voyage.Crates;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.HoldMenu;
import dev.primordia.neoforge.voyage.Holds;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Perch;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Tops;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

/** What a ship's rooms are for: lockers that open the hold, benches to sit on, tables that hold things, and what the screens tell. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class LivedInGameTests {
    private LivedInGameTests() {}

    /** A ship with these modules added to a Dart, and its owner inside. */
    private static final class Home {
        final ShipyardGameTests.Yard y;
        final ServerPlayer p;
        final ShipEntity ship;
        final int plot;
        final Rooms.Shell shell;
        final ServerLevel in;

        Home(GameTestHelper helper, String... modules) {
            y = new ShipyardGameTests.Yard(helper);
            p = y.p;
            y.ship.discard();
            ShipLayout l = ShipLayout.starter(Hull.DART);
            for (String m : modules) l = with(l, m);
            ship = ShipTools.forTestsShip(p, y.level, y.pad.above(), l.withName("Curlew"));
            ship.setOnGround(true);
            helper.assertTrue(Interiors.enter(p, ship), "In");
            plot = record().plot();
            shell = Rooms.of(ship.design());
            in = p.serverLevel();
        }

        ShipRecord record() {
            return Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow();
        }

        BlockPos at(Rooms.Spot s) {
            Rooms.Corner c = Rooms.corner(plot);
            return new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z());
        }

        BlockPos piece(Rooms.Piece piece) {
            return at(shell.all(piece).stream().min(java.util.Comparator.comparing(Rooms.Spot::toString)).orElseThrow(() -> new AssertionError("No " + piece)));
        }

        /** Right-clicks a block from the room, with what is in hand. */
        void use(ServerPlayer who, BlockPos at, Direction face) {
            who.closeContainer();
            who.gameMode.useItemOn(who, in, who.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), face, at, false));
        }

        void cleanUp() {
            p.closeContainer();
            p.stopRiding();
            if (Interiors.plotOf(p) > 0) Interiors.leave(p, true);
            ship.bay().clearContent();
            ship.discard();
            y.cleanUp();
        }
    }

    private static ShipLayout with(ShipLayout d, String module) {
        int rooms = Rooms.of(d).rooms();
        for (int y = 0; y < ShipClass.C.high; y++) for (int z = 0; z < ShipClass.C.length; z++) for (int x = 0; x < ShipClass.C.wide; x++) {
            if (d.at(x, y, z).isPresent()) continue;
            ShipLayout more = d.place(new ShipLayout.Placed(module, x, y, z));
            if (more.modules().size() > d.modules().size() && Rooms.of(more).rooms() > rooms) return more;
        }
        throw new IllegalStateException("Nowhere for a " + module);
    }

    /** A plain room's locker is two blocks high, and either opens the hold. The wall beside it is only a wall. */
    @GameTest(template = "floor", batch = "lived_plain_lockers", timeoutTicks = 100, skyAccess = true)
    public static void plainRoomsHaveLockersToo(GameTestHelper helper) {
        Home h = new Home(helper, "hold", "bunk_room");
        ServerPlayer p = h.p;
        try {
            h.ship.bay().setItem(0, new ItemStack(Items.IRON_INGOT, 30));
            int whole = 0;
            for (var e : h.shell.looks().entrySet()) {
                BlockPos at = h.at(e.getKey());
                var s = h.in.getBlockState(at);
                if (!s.is(Interiors.WALL.get()) || s.getValue(Interiors.STYLE) != Inside.PLAIN || !h.in.getBlockState(at.below()).is(Interiors.WALL_LOW.get())) continue;
                Direction face = s.getValue(Interiors.PanelBlock.FACING);
                boolean locker = s.getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.LOCKER;
                if (!locker && s.getValue(Interiors.WallBlock.DETAIL) != Inside.Detail.NONE) continue;
                for (BlockPos b : new BlockPos[]{at, at.below()}) {
                    h.use(p, b, face);
                    helper.assertTrue(p.containerMenu != p.inventoryMenu == locker, "The wall at " + e.getKey() + " opens the hold if it has a locker: " + locker);
                    if (locker) helper.assertTrue(p.containerMenu.slots.get(0).getItem().is(Items.IRON_INGOT), "All of the hold");
                    p.closeContainer();
                }
                if (locker) whole++;
            }
            helper.assertTrue(whole > 0, "There is a locker in the rooms of a plain ship");
        } finally {
            h.cleanUp();
        }
        helper.succeed();
    }

    /** Every locker is a door to the one hold: the Galley's shows its food, others all of it, and it is the owner's to share. */
    @GameTest(template = "floor", batch = "lived_lockers", timeoutTicks = 100, skyAccess = true)
    public static void lockersOpenTheHoldAsTheirRoomSeesIt(GameTestHelper helper) {
        Home h = new Home(helper, "hold", "dome_galley");
        ServerPlayer p = h.p, guest = TestPlayers.mock(helper);
        try {
            var bay = h.ship.bay();
            bay.setItem(0, new ItemStack(Items.IRON_INGOT, 30));
            bay.setItem(4, new ItemStack(Items.BREAD, 9));
            // A locker in the Galley's wall, clicked from the Galley.
            Rooms.Spot wall = h.shell.looks().entrySet().stream().filter(e -> e.getValue().detail() == Inside.Detail.LOCKER && e.getValue().style() != Inside.PLAIN && h.shell.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) instanceof Rooms.Piece q
                            && (q == Rooms.Piece.WALL || q == Rooms.Piece.WALL_LOW)).map(java.util.Map.Entry::getKey)
                    .filter(s -> {
                        Side f = h.shell.looks().get(s).facing();
                        return h.shell.kind(s.x() + f.x, s.y(), s.z() + f.z).filter(k -> k == dev.primordia.core.voyage.ship.RoomKind.GALLEY).isPresent();
                    }).findFirst().orElseThrow(() -> new AssertionError("The Galley has a locker"));
            Side f = h.shell.looks().get(wall).facing();
            Direction face = Direction.getNearest(f.x, 0, f.z);
            h.use(p, h.at(wall), face);
            helper.assertTrue(p.containerMenu instanceof HoldMenu m && m.room() == dev.primordia.core.voyage.ship.RoomKind.GALLEY, "The Galley's locker opens the hold on its food");
            helper.assertTrue(Holds.uses(dev.primordia.core.voyage.ship.RoomKind.GALLEY, new ItemStack(Items.APPLE)) && !Holds.uses(dev.primordia.core.voyage.ship.RoomKind.GALLEY, new ItemStack(Items.IRON_INGOT)), "Which is not iron");
            var menu = (HoldMenu) p.containerMenu;
            helper.assertTrue(menu.slots.get(0).getItem().is(Items.IRON_INGOT) && menu.slots.get(4).getItem().is(Items.BREAD), "All of the hold is behind it");
            menu.slots.get(4).remove(4);
            helper.assertTrue(bay.getItem(4).getCount() == 5, "What is taken is taken from the hold");
            p.getInventory().clearContent();
            menu.clicked(4, 0, ClickType.QUICK_MOVE, p);
            helper.assertTrue(bay.countItem(Items.BREAD) == 0 && p.getInventory().countItem(Items.BREAD) == 5, "A stack moves over once");
            bay.setItem(4, new ItemStack(Items.DIAMOND, 2));
            p.closeContainer();
            helper.assertTrue(bay.countItem(Items.DIAMOND) == 2 && bay.countItem(Items.IRON_INGOT) == 30, "Closing it leaves the hold as it was");
            h.use(p, h.at(wall), face.getOpposite());
            helper.assertTrue(p.containerMenu == p.inventoryMenu, "From behind, a wall is only a wall");

            guest.teleportTo(h.in, p.getX(), p.getY(), p.getZ(), 0, 0);
            guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            h.use(guest, h.at(wall), face);
            helper.assertTrue(guest.containerMenu == guest.inventoryMenu, "A guest opens no locker");
            Hangars.setCrew(p, CrewRights.MINE.withHold(CrewRights.Access.NAMED).with(guest.getUUID(), "guest"));
            h.use(guest, h.at(wall), face);
            helper.assertTrue(guest.containerMenu != guest.inventoryMenu && guest.containerMenu.stillValid(guest), "Once the owner lets them, they do");
            helper.assertTrue(Hangars.mayHold(guest, h.ship) && Voyage.forTestsReload(p.server).ship(p.getUUID()).orElseThrow().crew().hold() == CrewRights.Access.NAMED, "And that is saved");
            Hangars.setCrew(p, CrewRights.MINE);
            helper.assertTrue(!guest.containerMenu.stillValid(guest), "A right taken back shuts it");
            guest.closeContainer();
            Interiors.forTestsUse(p, Rooms.Piece.BAY);
            helper.assertTrue(p.containerMenu.slots.get(0).getItem().is(Items.IRON_INGOT), "The hold itself shows everything");
        } finally {
            guest.teleportTo(h.y.level, h.y.pad.getX() + 0.5, h.y.pad.getY() + 1, h.y.pad.getZ() + 6.5, 0, 0);
            h.cleanUp();
        }
        helper.succeed();
    }

    /** Taking by kind and putting away, by two players at once, with a full pack and a full hold: whatever is asked for, there is as much of everything after as before. */
    @GameTest(template = "floor", batch = "lived_hold_menu", timeoutTicks = 100, skyAccess = true)
    public static void theHoldLosesNothing(GameTestHelper helper) {
        Home h = new Home(helper, "hold", "hold");
        ServerPlayer p = h.p, guest = TestPlayers.mock(helper);
        try {
            var bay = h.ship.bay();
            guest.teleportTo(h.in, p.getX(), p.getY(), p.getZ(), 0, 0);
            guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            p.getInventory().clearContent();
            guest.getInventory().clearContent();
            Hangars.setCrew(p, CrewRights.MINE.withHold(CrewRights.Access.NAMED).with(guest.getUUID(), "guest"));
            bay.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
            bay.setItem(1, new ItemStack(Items.COAL, 9));
            bay.setItem(3, new ItemStack(Items.IRON_INGOT, 40));
            bay.setItem(5, new ItemStack(Items.IRON_INGOT, 7));
            ItemStack named = new ItemStack(Items.IRON_INGOT, 3);
            named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Lucky"));
            bay.setItem(6, named);
            Interiors.forTestsUse(p, Rooms.Piece.BAY);
            Interiors.forTestsUse(guest, Rooms.Piece.BAY);
            HoldMenu mine = (HoldMenu) p.containerMenu, theirs = (HoldMenu) guest.containerMenu;
            mine.clickMenuButton(p, HoldMenu.STACK);
            helper.assertTrue(p.getInventory().countItem(Items.IRON_INGOT) == 64 && bay.getItem(0).getCount() == 47 && bay.getItem(3).isEmpty() && bay.getItem(5).isEmpty(), "A stack comes together from the last places first");
            helper.assertTrue(bay.getItem(6).getCount() == 3, "One with a name is another kind");
            theirs.clickMenuButton(guest, 3 * 2 + HoldMenu.STACK);
            helper.assertTrue(guest.getInventory().isEmpty(), "What someone else has taken is not there to take");
            theirs.clickMenuButton(guest, HoldMenu.ONE);
            helper.assertTrue(guest.getInventory().countItem(Items.IRON_INGOT) == 1 && bay.getItem(0).getCount() == 46, "And one is one");
            for (int id : new int[]{-1, -7, mine.open() * 2, 999, 1002, Integer.MAX_VALUE, Integer.MIN_VALUE}) helper.assertTrue(!mine.clickMenuButton(p, id), "Nothing answers to " + id);

            // A pack with room for five more.
            for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(i == 8 ? Items.COAL : Items.DIRT, i == 8 ? 59 : 64));
            mine.clickMenuButton(p, 2 + HoldMenu.STACK);
            helper.assertTrue(p.getInventory().countItem(Items.COAL) == 64 && bay.getItem(1).getCount() == 4, "What the pack has no room for stays aboard");
            mine.clickMenuButton(p, HoldMenu.STACK);
            helper.assertTrue(bay.countItem(Items.IRON_INGOT) == 49, "And all of it if there is none");

            // Putting away what the pointer carries.
            mine.setCarried(new ItemStack(Items.IRON_INGOT, 20));
            mine.clickMenuButton(p, HoldMenu.PUT_ONE);
            helper.assertTrue(mine.getCarried().getCount() == 19 && bay.getItem(0).getCount() == 47, "One goes in");
            mine.clickMenuButton(p, HoldMenu.PUT);
            helper.assertTrue(mine.getCarried().isEmpty() && bay.countItem(Items.IRON_INGOT) == 69, "And the rest, to its own kind first");
            for (int i = 0; i < mine.open(); i++) if (bay.getItem(i).isEmpty()) bay.setItem(i, new ItemStack(Items.STONE, 64));
            mine.setCarried(new ItemStack(Items.EMERALD, 5));
            mine.clickMenuButton(p, HoldMenu.PUT);
            mine.clickMenuButton(p, HoldMenu.PUT_ONE);
            helper.assertTrue(mine.getCarried().getCount() == 5 && bay.countItem(Items.EMERALD) == 0, "A full hold takes nothing");
            mine.quickMoveStack(p, HoldMenu.MOST);
            helper.assertTrue(p.getInventory().countItem(Items.DIRT) == 35 * 64, "By no way in");
            p.getInventory().setItem(20, ItemStack.EMPTY);
            p.closeContainer();
            helper.assertTrue(p.getInventory().countItem(Items.EMERALD) == 5, "Shut, what was carried is back in the pack");
        } finally {
            guest.teleportTo(h.y.level, h.y.pad.getX() + 0.5, h.y.pad.getY() + 1, h.y.pad.getZ() + 6.5, 0, 0);
            h.cleanUp();
        }
        helper.succeed();
    }

    /** A bench seats one at a time and nobody is taken for lost while they sit; getting up leaves nothing behind. */
    @GameTest(template = "floor", batch = "lived_bench", timeoutTicks = 100, skyAccess = true)
    public static void aBenchIsSatOn(GameTestHelper helper) {
        Home h = new Home(helper, MODULE_COUCH);
        ServerPlayer p = h.p;
        BlockPos couch = h.piece(Rooms.Piece.COUCH);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.use(p, couch, Direction.UP);
        helper.assertTrue(p.getVehicle() instanceof Perch, "Sitting on the bench");
        Perch perch = (Perch) p.getVehicle();
        Interiors.forTestsSecond(p);
        helper.assertTrue(p.getVehicle() == perch && perch.blockPosition().equals(couch), "And left there");
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(p.getVehicle() == perch, "Still sitting");
                p.stopRiding();
                helper.assertTrue(Interiors.forTestsInRoom(p.server, p.position()), "Up again, in the room: " + p.position());
            } catch (Throwable t) {
                h.cleanUp();
                throw t;
            }
        });
        helper.runAfterDelay(10, () -> {
            try {
                if (!perch.isRemoved()) perch.tick(); // a mock player keeps no chunk ticking
                helper.assertTrue(perch.isRemoved(), "Nothing is left of the seat");
            } finally {
                h.cleanUp();
            }
            helper.succeed();
        });
    }

    /** A Greenhouse over another room once had a bed on top of the ladder: the way up is clear again, and what grew in that bed goes on growing in another. */
    @GameTest(template = "floor", batch = "lived_ladder", timeoutTicks = 100, skyAccess = true)
    public static void aLadderLeadsUpIntoTheGreenhouse(GameTestHelper helper) {
        Home h = new Home(helper);
        ServerPlayer p = h.p;
        try {
            ShipLayout l = ShipLayout.empty("Verdant").place(new ShipLayout.Placed("cabin", 1, 1, 2)).place(new ShipLayout.Placed("bay_door", 2, 1, 2)).place(new ShipLayout.Placed("greenhouse", 1, 2, 2));
            Rooms.Shell shell = Rooms.of(l);
            Interiors.forTestsRoom(p, h.plot, l);
            Rooms.Spot top = shell.all(Rooms.Piece.LADDER).stream().max(java.util.Comparator.comparingInt(Rooms.Spot::y)).orElseThrow();
            BlockPos over = h.at(top).above();
            java.util.function.Supplier<List<dev.primordia.neoforge.voyage.Beds.BedEntity>> full = () -> shell.all(Rooms.Piece.PLANTER).stream().map(s -> h.in.getBlockEntity(h.at(s)))
                    .map(e -> (dev.primordia.neoforge.voyage.Beds.BedEntity) e).filter(e -> !e.item().isEmpty()).toList();
            // As 0.43.0 drew it, with a poppy halfway grown.
            net.minecraft.world.level.block.state.BlockState bed = h.in.getBlockState(h.at(shell.all(Rooms.Piece.PLANTER).getFirst()));
            for (boolean room : new boolean[]{true, false}) {
                h.in.setBlockAndUpdate(over, bed);
                var tag = new net.minecraft.nbt.CompoundTag();
                tag.put("Item", new ItemStack(room ? Items.POPPY : Items.POTATO).save(p.registryAccess()));
                tag.putLong("Planted", h.in.getGameTime() - 12000);
                h.in.getBlockEntity(over).loadWithComponents(tag, p.registryAccess());
                if (!room) shell.all(Rooms.Piece.PLANTER).forEach(s -> {
                    if (h.in.getBlockEntity(h.at(s)) instanceof dev.primordia.neoforge.voyage.Beds.BedEntity e && e.item().isEmpty()) e.loadWithComponents(tag, p.registryAccess());
                });
                helper.assertTrue(Interiors.forTestsLeftInside(p.server, h.plot).isPresent(), "A ship with something in the old bed isn't scrapped");
                Interiors.forTestsRedraw(p.server, h.plot, l);
                helper.assertTrue(h.in.getBlockState(over).isAir(), "Nothing stands on the ladder");
                if (room) helper.assertTrue(full.get().size() == 1 && full.get().getFirst().item().is(Items.POPPY) && Math.abs(full.get().getFirst().grown() - 0.5) < 0.01, "The poppy goes on growing in another bed: " + full.get().stream().map(e -> e.item() + " " + e.grown()).toList());
                else helper.assertTrue(full.get().size() == 3 && h.in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40)).stream().anyMatch(i -> i.getItem().is(Items.POTATO)), "With no bed free it lies by the door");
            }
            // The biggest body climbs from the lower floor until it stands on the upper one, and steps off.
            Vec3 foot = Vec3.atBottomCenterOf(over.below(Rooms.UP));
            AABB body = new AABB(foot.x - 0.45, foot.y, foot.z - 0.45, foot.x + 0.45, foot.y + 2.5, foot.z + 0.45);
            helper.assertTrue(h.in.noBlockCollision(null, body.expandTowards(0, Rooms.UP, 0)), "Nothing is in the way up");
            AABB up = body.move(0, Rooms.UP, 0);
            helper.assertTrue(Direction.Plane.HORIZONTAL.stream().anyMatch(d -> h.in.noBlockCollision(null, up.minmax(up.move(d.getStepX(), 0, d.getStepZ())))), "There is a side to step off to");
            h.in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            h.cleanUp();
        }
        helper.succeed();
    }

    /** What grows aboard: a plant in hand goes into the bed, a ship with one isn't scrapped, and a refit without the Greenhouse leaves one that grew and eight that were ripe in its crate. */
    @GameTest(template = "floor", batch = "lived_beds", timeoutTicks = 100, skyAccess = true)
    public static void whatGrowsOutlivesARefit(GameTestHelper helper) {
        Home h = new Home(helper, "greenhouse");
        ServerPlayer p = h.p;
        try {
            List<dev.primordia.neoforge.voyage.Beds.BedEntity> beds = h.shell.all(Rooms.Piece.PLANTER).stream().map(s -> dev.primordia.core.voyage.ship.GrowBeds.bed(h.shell, s).orElseThrow().at()).distinct()
                    .map(s -> (dev.primordia.neoforge.voyage.Beds.BedEntity) h.in.getBlockEntity(h.at(s))).toList();
            for (int i = 0; i < 2; i++) {
                BlockPos at = beds.get(i).getBlockPos();
                p.teleportTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(i == 0 ? Items.POPPY : Items.POTATO, 1));
                h.use(p, at, Direction.UP);
                helper.assertTrue(beds.get(i).item().is(i == 0 ? Items.POPPY : Items.POTATO) && p.getMainHandItem().isEmpty(), "Out of the hand, into the bed");
            }
            dev.primordia.neoforge.voyage.Beds.forTestsDay(beds.get(0));
            p.getInventory().clearContent();
            Interiors.leave(p, true);
            helper.assertTrue(Interiors.forTestsLeftInside(p.server, h.plot).filter("voyage.inside.not_empty"::equals).isPresent(), "A ship with something growing isn't scrapped");
            Interiors.forTestsRoom(p, h.plot, h.ship.design());
            helper.assertTrue(beds.get(0).item().is(Items.POPPY) && beds.get(0).ripe() && !beds.get(1).ripe(), "Drawn again, it still grows there");
            Interiors.forTestsRedraw(p.server, h.plot, ShipLayout.starter(Hull.DART).withName("Curlew"));
            var held = Crates.forTestsHeld(p.server, h.plot);
            helper.assertTrue(held.stream().filter(i -> i.is(Items.POPPY)).mapToInt(ItemStack::getCount).sum() == 8 && held.stream().filter(i -> i.is(Items.POTATO)).mapToInt(ItemStack::getCount).sum() == 1, "Eight poppies and one potato are in a crate: " + held);
            h.in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            h.cleanUp();
        }
        helper.succeed();
    }

    /** A table holds one thing, saved with it, kept from guests; the ship isn't scrapped under it, and a refit brings it to the door. */
    @GameTest(template = "floor", batch = "lived_table", timeoutTicks = 100, skyAccess = true)
    public static void aTableHoldsWhatIsPutOnIt(GameTestHelper helper) {
        Home h = new Home(helper, "dome_galley");
        ServerPlayer p = h.p, guest = TestPlayers.mock(helper);
        try {
            BlockPos top = h.piece(h.shell.all(Rooms.Piece.TABLE).isEmpty() ? Rooms.Piece.COUNTER : Rooms.Piece.TABLE);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CAKE, 1));
            h.use(p, top, Direction.UP);
            var be = (Tops.TopEntity) h.in.getBlockEntity(top);
            helper.assertTrue(be.item().is(Items.CAKE) && p.getMainHandItem().isEmpty(), "The cake is on the table");
            var again = new Tops.TopEntity[]{(Tops.TopEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(top, h.in.getBlockState(top), be.saveWithFullMetadata(p.server.registryAccess()), p.server.registryAccess())};
            helper.assertTrue(again[0] != null && again[0].item().is(Items.CAKE), "And saved there");
            guest.teleportTo(h.in, p.getX(), p.getY(), p.getZ(), 0, 0);
            guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            guest.getInventory().clearContent();
            h.use(guest, top, Direction.UP);
            helper.assertTrue(be.item().is(Items.CAKE) && guest.getInventory().isEmpty(), "A guest doesn't take it");
            h.use(p, top, Direction.UP);
            helper.assertTrue(be.item().isEmpty() && p.getInventory().countItem(Items.CAKE) == 1, "Its owner does, once");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(dev.primordia.neoforge.voyage.Empires.item(dev.primordia.core.voyage.Spice.MOONSALT), 2));
            h.use(p, top, Direction.UP);
            helper.assertTrue(be.item().isEmpty() && p.getMainHandItem().getCount() == 2, "Spice stays in the hold or in pockets");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 3));
            h.use(p, top, Direction.UP);
            helper.assertTrue(be.item().getCount() == 1 && p.getMainHandItem().getCount() == 2, "One of a stack is put down");
            guest.teleportTo(h.y.level, h.y.pad.getX() + 0.5, h.y.pad.getY() + 1, h.y.pad.getZ() + 6.5, 0, 0);
            p.getInventory().clearContent();
            Interiors.leave(p, true);
            helper.assertTrue(Interiors.forTestsLeftInside(p.server, h.plot).filter("voyage.inside.not_empty"::equals).isPresent(), "A ship with something on a table isn't scrapped");
            // A refit without the Galley: what lay there is in its crate.
            Voyage.Data d = Voyage.Data.get(p.server);
            ShipLayout less = ShipLayout.starter(Hull.DART).withName("Curlew");
            Interiors.forTestsRoom(p, h.plot, h.ship.design());
            ((Tops.TopEntity) h.in.getBlockEntity(top)).getLevel();
            helper.assertTrue(((Tops.TopEntity) h.in.getBlockEntity(top)).item().is(Items.DIAMOND), "Drawn again, it still lies there");
            Interiors.forTestsRedraw(p.server, h.plot, less);
            helper.assertTrue(Crates.forTestsHeld(p.server, h.plot).stream().filter(i -> i.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum() == 1
                    && h.in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40), e -> e.getItem().is(Items.DIAMOND)).isEmpty(), "The diamond is in a crate, once");
            h.in.getEntitiesOfClass(ItemEntity.class, new AABB(p.blockPosition()).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            h.cleanUp();
        }
        helper.succeed();
    }

    /** A room that is turned and moved takes all of its furniture along; one that goes has it in a crate, which puts it back once. */
    @GameTest(template = "floor", batch = "lived_furniture", timeoutTicks = 200, skyAccess = true)
    public static void furnitureGoesWithItsRoom(GameTestHelper helper) {
        carried(helper, "galley");
        helper.succeed();
    }

    /** The same with a maker's own room, whose inside turns with it. */
    @GameTest(template = "floor", batch = "lived_furniture_turned", timeoutTicks = 200, skyAccess = true)
    public static void furnitureGoesRoundWithItsRoom(GameTestHelper helper) {
        carried(helper, "dome_galley");
        helper.succeed();
    }

    private static void carried(GameTestHelper helper, String room) {
        Home h = new Home(helper, room);
        ServerPlayer p = h.p;
        try {
            ShipLayout one = h.ship.design();
            ShipLayout.Placed was = one.modules().stream().filter(m -> m.id().equals(room)).findFirst().orElseThrow();
            // Every way it can be turned in its place, and one deck up.
            ShipLayout bare = one.remove(was);
            List<ShipLayout> ways = new java.util.ArrayList<>();
            for (int turn = 0; turn < 4; turn++) for (boolean flip : new boolean[]{false, true}) {
                ShipLayout.Placed to = new ShipLayout.Placed(room, was.x(), was.y(), was.z(), turn, flip);
                ways.add(bare.place(to));
            }
            ShipLayout up = bare.place(new ShipLayout.Placed("truss", was.x(), was.y(), was.z())).place(new ShipLayout.Placed(room, was.x(), was.y() + 1, was.z(), 1, true));
            ways.add(up);
            // Fill it: by a wall, a torch over a chest that faces from the wall, and a stand before it.
            Map<Rooms.Spot, ShipLayout.Placed> owners = Moves.owners(one, h.shell, Map.of());
            BlockPos chest = null, torch = null;
            Direction out = null;
            // In a set order: a shell's own differs from one start of the game to the next, and some places by a wall are a way through once the room is turned.
            for (Rooms.Spot s : h.shell.all(Rooms.Piece.FREE).stream().sorted(java.util.Comparator.comparingInt(Rooms.Spot::y).thenComparingInt(Rooms.Spot::x).thenComparingInt(Rooms.Spot::z)).toList()) {
                if (Math.floorMod(s.y(), Rooms.UP) != 1 || !was.equals(owners.get(s)) || Math.floorMod(s.x(), 5) == 0 || Math.floorMod(s.z(), 5) == 0) continue;
                BlockPos at = h.at(s);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (chest != null || !h.in.getBlockState(at.above()).isAir() || !h.in.getBlockState(at.above().relative(d.getOpposite())).isFaceSturdy(h.in, at.above().relative(d.getOpposite()), d)) continue;
                    chest = at;
                    torch = at.above();
                    out = d;
                }
            }
            helper.assertTrue(chest != null, "The Galley has a place by a wall");
            h.in.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, out));
            ((net.minecraft.world.Container) h.in.getBlockEntity(chest)).setItem(3, new ItemStack(Items.EMERALD, 5));
            h.in.setBlockAndUpdate(torch, Blocks.WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, out));
            var stand = new net.minecraft.world.entity.decoration.ArmorStand(h.in, chest.getX() + 0.5 + out.getStepX(), chest.getY(), chest.getZ() + 0.5 + out.getStepZ());
            stand.setNoGravity(true);
            stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            h.in.addFreshEntity(stand);
            // A table of the Galley's own, or the floor of a plain one, which has none.
            BlockPos top = h.shell.pieces().entrySet().stream().filter(e -> (e.getValue() == Rooms.Piece.TABLE || e.getValue() == Rooms.Piece.COUNTER) && was.equals(owners.get(e.getKey()))
                    && h.in.getBlockState(h.at(e.getKey()).above()).isAir()).map(e -> h.at(e.getKey())).max(java.util.Comparator.naturalOrder()).orElse(null);
            boolean table = top != null;
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CAKE));
            if (table) h.use(p, top, Direction.UP);
            p.getInventory().clearContent();
            Voyage.Data.get(p.server).rooms(h.plot).larder().set(2, new ItemStack(Items.BREAD, 7));

            int whole = 0;
            for (ShipLayout to : ways) {
                Interiors.forTestsRedraw(p.server, h.plot, to);
                String way = "" + to.modules().stream().filter(m -> m.id().equals(room)).findFirst().orElseThrow();
                count(helper, h, way, table);
                Rooms.Spot[] at = {null};
                Rooms.Shell now = Rooms.of(to);
                for (Rooms.Spot s : now.all(Rooms.Piece.FREE)) if (h.in.getBlockState(h.at(s)).is(Blocks.CHEST)) at[0] = s;
                // Turned, a way through to the next room can be where something stood. That is in a crate then, and comes back with a use.
                if (at[0] == null || !Crates.forTestsWhere(p.server, h.plot).isEmpty()) {
                    Interiors.forTestsRedraw(p.server, h.plot, one);
                    Interiors.forTestsRoom(p, h.plot, one);
                    p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    for (BlockPos crate : Crates.forTestsWhere(p.server, h.plot)) h.use(p, crate, Direction.UP);
                    count(helper, h, "back from " + way, table);
                    helper.assertTrue(Crates.forTestsWhere(p.server, h.plot).isEmpty() && h.in.getBlockState(chest).is(Blocks.CHEST), "All of it fits where it was: " + way + " " + Crates.forTestsHeld(p.server, h.plot));
                    continue;
                }
                whole++;
                BlockPos c = h.at(at[0]);
                Direction faces = h.in.getBlockState(c).getValue(net.minecraft.world.level.block.ChestBlock.FACING);
                helper.assertTrue(h.in.getBlockState(c.above()).is(Blocks.WALL_TORCH) && h.in.getBlockState(c.above()).getValue(net.minecraft.world.level.block.WallTorchBlock.FACING) == faces
                        && now.at(at[0].x() - faces.getStepX(), at[0].y() + 1, at[0].z() - faces.getStepZ()) != Rooms.Piece.FREE, "The chest and its torch face from the wall: " + way);
                helper.assertTrue(!h.in.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, new AABB(c.relative(faces)).deflate(0.2)).isEmpty(), "The stand is before the chest: " + way);
            }

            helper.assertTrue(whole >= (table ? 2 : ways.size()), "It mostly goes along whole: " + whole + " of " + ways.size());
            Interiors.forTestsRedraw(p.server, h.plot, one);

            // The room goes, and all of it is in one crate.
            Interiors.forTestsRedraw(p.server, h.plot, bare);
            count(helper, h, "no Galley", table);
            helper.assertTrue(Crates.forTestsWhere(p.server, h.plot).size() == 1, "One crate for one room");
            BlockPos crate = Crates.forTestsWhere(p.server, h.plot).getFirst();
            helper.assertTrue(Voyage.Data.get(p.server).rooms(h.plot).larder().stream().allMatch(ItemStack::isEmpty), "The larder is in it too");
            Interiors.forTestsRoom(p, h.plot, bare);
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            h.use(p, crate, Direction.UP);
            helper.assertTrue(h.in.getBlockEntity(crate) != null, "With no Galley it stays packed");
            count(helper, h, "used with no Galley", table);

            // And back again by itself.
            Interiors.forTestsRedraw(p.server, h.plot, one);
            count(helper, h, "a Galley again", table);
            helper.assertTrue(Crates.forTestsWhere(p.server, h.plot).isEmpty() && h.in.getBlockState(chest).is(Blocks.CHEST) && h.in.getBlockState(torch).is(Blocks.WALL_TORCH)
                    && Voyage.Data.get(p.server).rooms(h.plot).larder().stream().anyMatch(i -> i.is(Items.BREAD) && i.getCount() == 7), "The new Galley is as the old one was");

            // Broken instead, it gives everything as items.
            Interiors.forTestsRedraw(p.server, h.plot, bare);
            h.in.destroyBlock(Crates.forTestsWhere(p.server, h.plot).getFirst(), true);
            count(helper, h, "broken", table);
            helper.assertTrue(h.in.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(40)).size() == (table ? 7 : 6), "Each thing lies about: " + h.in.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(40)));
            h.in.getEntitiesOfClass(ItemEntity.class, new AABB(chest).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            h.cleanUp();
        }
    }

    /** A broken crate gives back what was put in the room, not the pieces of it. */
    @GameTest(template = "floor", batch = "lived_crate", timeoutTicks = 100, skyAccess = true)
    public static void aCrateGivesBackWhole(GameTestHelper helper) {
        Home h = new Home(helper, "galley");
        ServerPlayer p = h.p;
        try {
            ShipLayout one = h.ship.design();
            ShipLayout.Placed room = one.modules().stream().filter(m -> m.id().equals("galley")).findFirst().orElseThrow();
            var owners = Moves.owners(one, h.shell, Map.of());
            List<BlockPos> floor = h.shell.all(Rooms.Piece.FREE).stream().filter(s -> room.equals(owners.get(s)) && Math.floorMod(s.y(), Rooms.UP) == 1 && Math.floorMod(s.x(), 5) != 0 && Math.floorMod(s.z(), 5) != 0).map(h::at).toList();
            h.in.setBlockAndUpdate(floor.get(0), Blocks.GLASS.defaultBlockState());
            h.in.setBlockAndUpdate(floor.get(1), Blocks.ENDER_CHEST.defaultBlockState());
            h.in.setBlockAndUpdate(floor.get(2), Blocks.LECTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LecternBlock.HAS_BOOK, true));
            ((net.minecraft.world.level.block.entity.LecternBlockEntity) h.in.getBlockEntity(floor.get(2))).setBook(new ItemStack(Items.WRITTEN_BOOK));
            Interiors.forTestsRedraw(p.server, h.plot, one.remove(room));
            h.in.destroyBlock(Crates.forTestsWhere(p.server, h.plot).getFirst(), true);
            List<net.minecraft.world.item.Item> got = h.in.getEntitiesOfClass(ItemEntity.class, new AABB(floor.get(0)).inflate(40)).stream().map(e -> e.getItem().getItem()).toList();
            helper.assertTrue(got.size() == 4 && got.containsAll(List.of(Items.GLASS, Items.ENDER_CHEST, Items.LECTERN, Items.WRITTEN_BOOK)), "All of it, whole: " + got);
            h.in.getEntitiesOfClass(ItemEntity.class, new AABB(floor.get(0)).inflate(40)).forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            h.cleanUp();
        }
        helper.succeed();
    }

    /** Each thing of {@link #furnitureGoesWithItsRoom} is somewhere, and only once. */
    private static void count(GameTestHelper helper, Home h, String when, boolean table) {
        ServerPlayer p = h.p;
        List<ItemStack> all = new java.util.ArrayList<>(Crates.forTestsHeld(p.server, h.plot));
        all.addAll(Voyage.Data.get(p.server).rooms(h.plot).larder());
        AABB about = new AABB(h.at(new Rooms.Spot(0, 0, 0))).inflate(60);
        for (ItemEntity e : h.in.getEntitiesOfClass(ItemEntity.class, about)) all.add(e.getItem());
        for (var e : h.in.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class, about)) {
            all.add(new ItemStack(Items.ARMOR_STAND));
            all.add(e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
        }
        Rooms.Corner low = Rooms.low(h.plot);
        for (BlockPos at : BlockPos.betweenClosed(low.x(), low.y(), low.z(), low.x() + Rooms.WIDE - 1, low.y() + Rooms.HIGH - 1, low.z() + Rooms.LONG - 1)) {
            var s = h.in.getBlockState(at);
            if (s.is(Blocks.CHEST) || s.is(Blocks.WALL_TORCH)) all.add(new ItemStack(s.getBlock()));
            if (h.in.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c) for (int i = 0; i < c.getContainerSize(); i++) all.add(c.getItem(i));
            if (h.in.getBlockEntity(at) instanceof Tops.TopEntity t) all.add(t.item());
        }
        Map<net.minecraft.world.item.Item, Integer> n = new java.util.HashMap<>();
        for (ItemStack i : all) if (!i.isEmpty()) n.merge(i.getItem(), i.getCount(), Integer::sum);
        Map<net.minecraft.world.item.Item, Integer> want = new java.util.HashMap<>(Map.of(Items.CHEST, 1, Items.TORCH, 1, Items.EMERALD, 5, Items.ARMOR_STAND, 1, Items.GOLDEN_HELMET, 1, Items.BREAD, 7));
        if (table) want.put(Items.CAKE, 1);
        helper.assertTrue(n.equals(want), "Everything once, " + when + ": " + n);
    }

    /** What the screens tell of this ship: its hold, its place, who is hurt and which system is out; and only what its rooms are for. */
    @GameTest(template = "floor", batch = "lived_boards", timeoutTicks = 100, skyAccess = true)
    public static void theScreensTellWhatIsSo(GameTestHelper helper) {
        Home h = new Home(helper, "hold", "sick_bay", "engine_room");
        ServerPlayer p = h.p;
        try {
            h.ship.bay().setItem(2, new ItemStack(Items.BREAD, 9));
            h.ship.bay().setItem(3, new ItemStack(Items.BREAD, 2));
            p.setHealth(p.getMaxHealth() / 2);
            ShipBoards b = Boards.of(p, h.ship, h.plot);
            helper.assertTrue(b.cargo().used() == 2 && b.cargo().rows().size() == 1 && b.cargo().rows().get(0).count() == 11, "The hold's screen adds up what is in it: " + b.cargo());
            helper.assertTrue(!b.space() && b.dangers().isEmpty() && b.world().isEmpty(), "At home nothing outside hurts");
            helper.assertTrue(!b.bound(), "And it is bound for nowhere");
            helper.assertTrue(b.crew().stream().anyMatch(c -> c.name().equals(p.getName().getString()) && c.share() == 50), "Who is hurt: " + b.crew());
            helper.assertTrue(b.out().isEmpty() && !b.plan().isEmpty(), "All systems have power");
            h.ship.forTestsMendASecond();
            helper.assertTrue(h.ship.knock(dev.primordia.core.voyage.ship.PowerSystem.ENGINES), "A hit takes power from the engines");
            helper.assertTrue(Boards.of(p, h.ship, h.plot).out().filter(k -> k == dev.primordia.core.voyage.ship.PowerSystem.ENGINES).isPresent(), "And the Engine room says which");

            var store = Voyage.Data.get(p.server).rooms(h.plot);
            int had = store.journey().size();
            helper.assertTrue(store.arrived("Hush", 0x112233, 7) && !store.arrived("Hush", 0x112233, 8), "A world is written down once for each time there");
            var kept = Voyage.forTestsReload(p.server).rooms(h.plot);
            helper.assertTrue(kept.journey().equals(store.journey()) && kept.journey().getLast().world().equals("Hush") && kept.since() == store.since() && store.journey().size() == Math.min(ShipBoards.STOPS, had + 1), "And saved: " + kept.journey());

            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var msg = new dev.primordia.neoforge.voyage.VoyagePayloads.Boards(Boards.of(p, h.ship, h.plot));
            dev.primordia.neoforge.voyage.VoyagePayloads.Boards.STREAM_CODEC.encode(buf, msg);
            helper.assertTrue(dev.primordia.neoforge.voyage.VoyagePayloads.Boards.STREAM_CODEC.decode(buf).equals(msg) && buf.readableBytes() == 0, "It arrives as it was sent");
        } finally {
            p.setHealth(p.getMaxHealth());
            h.cleanUp();
        }
        helper.succeed();
    }

    private static final String MODULE_COUCH = "dome_galley";

    /** A system a hit knocked out bursts a panel; held Use with an ingot of the hold's brings all of its power back, and nothing less does. */
    @GameTest(template = "floor", batch = "lived_burst", timeoutTicks = 200, skyAccess = true)
    public static void aBurstPanelIsFixedByHand(GameTestHelper helper) {
        Home h = new Home(helper, "hold");
        PowerSystem sys = PowerSystem.ENGINES;
        helper.assertTrue(h.ship.knock(sys), "Knocked out");
        h.ship.knock(sys);
        int out = h.ship.knocked(sys);
        BlockPos at = BurstPanels.forTestsAt(h.p.server, h.plot, sys).orElseThrow(() -> new AssertionError("A panel burst"));
        Direction face = h.in.getBlockState(at).getValue(Interiors.PanelBlock.FACING);
        helper.assertTrue(h.in.getBlockState(at).getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.BURST, "It looks it");
        h.p.getInventory().clearContent();
        h.ship.bay().clearContent();
        for (int i = 0; i < 20; i++) helper.runAfterDelay(1 + i * 4, () -> h.use(h.p, at, face));
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(h.ship.knocked(sys) == out, "Not without iron");
            h.ship.bay().setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        });
        for (int i = 0; i < 8; i++) helper.runAfterDelay(84 + i * 4, () -> h.use(h.p, at, face));
        helper.runAfterDelay(113, () -> helper.assertTrue(h.ship.knocked(sys) == out && h.ship.bay().getItem(0).getCount() == 3, "Not in half the time, and nothing is spent yet"));
        for (int i = 0; i < 17; i++) helper.runAfterDelay(130 + i * 4, () -> h.use(h.p, at, face)); // let go for a while: it starts again
        helper.runAfterDelay(196, () -> {
            helper.assertTrue(h.ship.knocked(sys) == 0, "The power is back, all of it");
            helper.assertTrue(h.ship.bay().getItem(0).getCount() == 2, "For one ingot");
            helper.assertTrue(h.in.getBlockState(at).getValue(Interiors.WallBlock.DETAIL) == Rooms.of(h.ship.design()).looks().get(new Rooms.Spot(at.getX() - Rooms.corner(h.plot).x(), at.getY() - Rooms.corner(h.plot).y(), at.getZ() - Rooms.corner(h.plot).z())).detail(), "The wall is as it was");
            h.cleanUp();
            helper.succeed();
        });
    }

    /** With a Fuse Box aboard, and an Engine room for it to help, the same takes no iron. */
    @GameTest(template = "floor", batch = "lived_burst_fuses", timeoutTicks = 200, skyAccess = true)
    public static void aFuseBoxSavesTheIron(GameTestHelper helper) {
        Home h = new Home(helper, "engine_room");
        PowerSystem sys = PowerSystem.ENGINES;
        helper.assertTrue(h.ship.knock(sys), "Knocked out");
        BlockPos at = BurstPanels.forTestsAt(h.p.server, h.plot, sys).orElseThrow(() -> new AssertionError("A panel burst"));
        Direction face = h.in.getBlockState(at).getValue(Interiors.PanelBlock.FACING);
        h.in.setBlockAndUpdate(h.at(h.shell.all(Rooms.Piece.FREE).get(0)), dev.primordia.neoforge.voyage.AddOns.BLOCKS.get(dev.primordia.core.voyage.ship.AddOn.FUSE_BOX).get().defaultBlockState());
        h.p.getInventory().clearContent();
        h.ship.bay().clearContent();
        for (int i = 0; i < 18; i++) helper.runAfterDelay(1 + i * 4, () -> h.use(h.p, at, face));
        helper.runAfterDelay(74, () -> {
            helper.assertTrue(h.ship.knocked(sys) == 0, "The power is back, for nothing");
            h.cleanUp();
            helper.succeed();
        });
    }

    /** Nobody has to: the power comes back in its own time as ever, and then the panel closes. */
    @GameTest(template = "floor", batch = "lived_burst_mends", timeoutTicks = 100, skyAccess = true)
    public static void aBurstPanelClosesByItself(GameTestHelper helper) {
        Home h = new Home(helper, "hold");
        PowerSystem sys = PowerSystem.ENGINES;
        h.ship.knock(sys);
        BlockPos at = BurstPanels.forTestsAt(h.p.server, h.plot, sys).orElseThrow(() -> new AssertionError("A panel burst"));
        Interiors.forTestsRedraw(h.p.server, h.plot, h.ship.design());
        BurstPanels.forTestsAt(h.p.server, h.plot, sys);
        helper.assertTrue(h.in.getBlockState(at).getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.BURST, "Someone else coming in doesn't close it");
        h.ship.forTestsMendKnocks();
        helper.assertTrue(BurstPanels.forTestsAt(h.p.server, h.plot, sys).isEmpty() && h.in.getBlockState(at).getValue(Interiors.WallBlock.DETAIL) != Inside.Detail.BURST, "It closes");
        h.cleanUp();
        helper.succeed();
    }
}
