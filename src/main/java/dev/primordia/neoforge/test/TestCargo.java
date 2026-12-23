package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.voyage.Cargo;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Spice trades through a ship's hold (Spore's cargo): a trader's ship parked beside them, and what is loaded into it. */
public final class TestCargo {
    private TestCargo() {}

    /** The ship a player trades from, parking a Hauler beside them first if they have none near. */
    public static ShipEntity ship(ServerPlayer p) {
        return Cargo.shipOf(p).orElseGet(() -> {
            ShipEntity s = ShipTools.forTestsShip(p, p.serverLevel(), p.blockPosition().east(4), ShipLayout.starter(Hull.HAULER));
            s.setOnGround(true);
            return s;
        });
    }

    /** Loads so many of an item into the hold of the ship the player trades from. */
    public static void load(ServerPlayer p, Item item, int n) {
        int left = Cargo.put(ship(p), item, n);
        if (left > 0) throw new AssertionError("The hold is full: " + left + " left over");
    }

    /** How many of an item the hold of the ship the player trades from has. */
    public static int held(ServerPlayer p, Item item) {
        return Cargo.shipOf(p).map(s -> Cargo.count(s, item)).orElse(0);
    }
}
