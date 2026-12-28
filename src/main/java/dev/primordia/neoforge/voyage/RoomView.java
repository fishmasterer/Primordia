package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.RoomTrim;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Side;
import dev.primordia.core.voyage.ship.Zone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** What is seen of a ship's plot, as {@link RoomTrim} asks for it. Read by the threads that draw chunks too. */
public record RoomView(BlockGetter level, Rooms.Corner from) implements RoomTrim.View {
    private BlockState state(int x, int y, int z) {
        return level.getBlockState(new BlockPos(from.x() + x, from.y() + y, from.z() + z));
    }

    @Override
    public RoomTrim.What at(int x, int y, int z) {
        BlockState s = state(x, y, z);
        if (s.isAir()) return RoomTrim.What.AIR;
        Block b = s.getBlock();
        if (b instanceof Interiors.WallBlock) return RoomTrim.What.WALL;
        if (b instanceof Interiors.DeckBlock) return RoomTrim.What.DECK;
        if (b instanceof Interiors.WindowBlock) return RoomTrim.What.WINDOW;
        if (b == Interiors.LADDER.get()) return RoomTrim.What.LADDER;
        if (b == Interiors.DOOR.get() || b == Interiors.HATCH.get()) return RoomTrim.What.SHUT;
        return b instanceof Interiors.PanelBlock ? RoomTrim.What.PANEL : RoomTrim.What.OPEN;
    }

    @Override
    public Zone zone(int x, int y, int z) {
        BlockState s = state(x, y, z);
        return s.getBlock() instanceof Interiors.DeckBlock ? s.getValue(Interiors.DeckBlock.ZONE) : Zone.NONE;
    }

    /** How the lamps are set over a place on a floor. */
    public dev.primordia.core.voyage.ship.Lamps lamps(int x, int floor, int z) {
        dev.primordia.core.voyage.ship.Rooms.Spot s = dev.primordia.core.voyage.ship.Lamps.over(x, floor, z);
        BlockState b = state(s.x(), s.y(), s.z());
        return b.getBlock() instanceof Interiors.LampBlock ? b.getValue(Interiors.LampBlock.LAMPS) : dev.primordia.core.voyage.ship.Lamps.ROOM;
    }

    @Override
    public boolean shows(int x, int y, int z, Side side) {
        BlockState s = state(x, y, z);
        return s.getBlock() instanceof Interiors.WallBlock && way(side) == s.getValue(Interiors.PanelBlock.FACING)
                && (s.getValue(Interiors.WallBlock.DETAIL).live() || s.getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.BURST);
    }

    @Override
    public boolean taken(int x, int y, int z, Side side) {
        BlockState s = state(x, y, z);
        return s.getBlock() instanceof Interiors.WallBlock && way(side) == s.getValue(Interiors.PanelBlock.FACING)
                && (s.getValue(Interiors.WallBlock.DETAIL).live() || s.getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.LOCKER);
    }

    @Override
    public boolean locker(int x, int y, int z, Side side) {
        BlockState s = state(x, y, z);
        return s.is(Interiors.WALL.get()) && s.getValue(Interiors.STYLE) == Inside.PLAIN && way(side) == s.getValue(Interiors.PanelBlock.FACING) && s.getValue(Interiors.WallBlock.DETAIL) == Inside.Detail.LOCKER;
    }

    @Override
    public GrowBeds.Bed bed(int x, int y, int z) {
        BlockState s = state(x, y, z);
        return !s.is(Interiors.PLANTER.get()) || s.getValue(Beds.HALF) == GrowBeds.Half.COVERED ? null
                : new GrowBeds.Bed(new dev.primordia.core.voyage.ship.Rooms.Spot(x, y, z), side(s.getValue(Interiors.PanelBlock.FACING)), s.getValue(Beds.HALF) == GrowBeds.Half.SHIFTED);
    }

    public static Direction way(Side s) {
        return Direction.getNearest(s.x, s.y, s.z);
    }

    public static Side side(Direction d) {
        return switch (d) {
            case NORTH -> Side.BACK;
            case SOUTH -> Side.FRONT;
            case EAST -> Side.RIGHT;
            case WEST -> Side.LEFT;
            case UP -> Side.UP;
            case DOWN -> Side.DOWN;
        };
    }
}
