package dev.primordia.core.voyage.ship;

import java.util.Locale;

/**
 * What players craft from the goods of other worlds and put up aboard to make a working room better. It counts wherever it stands in the
 * ship, once however many there are, as long as the ship has the room.
 */
public enum AddOn {
    /** Two meals against two hazards count together. */
    SPICE_RACK(RoomKind.GALLEY),
    /** A meal eaten with it aboard lasts for two landings. */
    COLD_BOX(RoomKind.GALLEY),
    /** A meal takes half as much out of the hold. */
    STOCK_POT(RoomKind.GALLEY),
    /** The hull mends from the hold's iron with nobody at the bench. */
    MENDER(RoomKind.WORKSHOP),
    /** An iron ingot mends twice as much. */
    PARTS_BIN(RoomKind.WORKSHOP),
    /** The bench mends up to {@link Workshop#MOST_WELDED}. */
    WELDING_ARM(RoomKind.WORKSHOP),
    /** Knocked-out systems come back {@link RoomKind#COOLED_MENDS} times as fast. */
    COOLANT_TANK(RoomKind.ENGINE_ROOM),
    /** Fixing a burst panel by hand takes no iron. */
    FUSE_BOX(RoomKind.ENGINE_ROOM),
    /** The star drive charges in {@link StarTravel#FLYWHEEL_PERCENT} of the time. */
    FLYWHEEL(RoomKind.ENGINE_ROOM),
    /** Everyone aboard mends twice as much at a time. */
    HEALING_LAMP(RoomKind.SICK_BAY),
    /** What milk would cure fades aboard, out of a fight. */
    HERB_CABINET(RoomKind.SICK_BAY),
    /** Its owner's fainted creatures get well in a third of the time. */
    TIDE_CRADLE(RoomKind.SICK_BAY);

    public final RoomKind room;
    public final String id = name().toLowerCase(Locale.ROOT);

    AddOn(RoomKind room) {
        this.room = room;
    }
}
