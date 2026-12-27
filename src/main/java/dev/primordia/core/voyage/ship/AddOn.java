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
    STOCK_POT(RoomKind.GALLEY);

    public final RoomKind room;
    public final String id = name().toLowerCase(Locale.ROOT);

    AddOn(RoomKind room) {
        this.room = room;
    }
}
