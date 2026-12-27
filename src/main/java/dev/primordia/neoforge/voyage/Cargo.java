package dev.primordia.neoforge.voyage;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Spore's cargo: spice is sold out of a ship's hold and what is bought goes into it (interiors brief R1, step 8; the decomp's
 * {@code SPSpaceTrading.cpp} checks the ship's cargo on every trade). Spice may still be carried in pockets, to load and
 * unload by hand; it just isn't sold from there.
 */
public final class Cargo {
    private Cargo() {}

    /** How near a post a trader's own ship must stand, out and in the same world, when they are not aboard one. */
    public static final double NEAR = 64;

    /**
     * The ship whose hold a player trades from: the one they ride or stand inside, else their own that is out within
     * {@link #NEAR} blocks. A friend flying the owner's ship trades from that ship's hold.
     */
    public static Optional<ShipEntity> shipOf(ServerPlayer p) {
        if (p.getVehicle() instanceof ShipEntity s && !(s instanceof Voids.CorsairEntity)) return Optional.of(s);
        Voyage.Data d = Voyage.Data.get(p.server);
        int plot = Interiors.plotOf(p);
        if (plot > 0) return Interiors.shipAt(p.server, plot);
        return d.ship(p.getUUID()).flatMap(r -> Voyage.findBody(p.server, r))
                .filter(s -> s.isAlive() && s.level() == p.level() && s.distanceTo(p) <= NEAR);
    }

    /** How many of an item the hold has. */
    public static int count(ShipEntity s, Item item) {
        int n = 0;
        for (int i = 0; i < slots(s); i++) if (s.bay().getItem(i).is(item)) n += s.bay().getItem(i).getCount();
        return n;
    }

    /** Takes so many of an item out of the hold; the caller has counted them. */
    public static void take(ShipEntity s, Item item, int n) {
        for (int i = 0; i < slots(s) && n > 0; i++) {
            ItemStack st = s.bay().getItem(i);
            if (!st.is(item)) continue;
            int k = Math.min(n, st.getCount());
            st.shrink(k);
            n -= k;
        }
        s.bay().setChanged();
    }

    /** Whether so many of an item fit the hold, each stack held to the game's own cap. */
    public static boolean fits(ShipEntity s, Item item, int n) {
        int max = item.getDefaultMaxStackSize();
        for (int i = 0; i < slots(s) && n > 0; i++) {
            ItemStack st = s.bay().getItem(i);
            if (st.isEmpty()) n -= max;
            else if (st.is(item) && st.getComponentsPatch().isEmpty()) n -= max - st.getCount();
        }
        return n <= 0;
    }

    /** Puts so many of an item in the hold, as far as they fit; what is left over is returned. */
    public static int put(ShipEntity s, Item item, int n) {
        int max = item.getDefaultMaxStackSize();
        for (int pass = 0; pass < 2; pass++) // first onto stacks there are, then into empty slots
            for (int i = 0; i < slots(s) && n > 0; i++) {
                ItemStack st = s.bay().getItem(i);
                if (pass == 0 && st.is(item) && st.getComponentsPatch().isEmpty() && st.getCount() < max) {
                    int k = Math.min(n, max - st.getCount());
                    st.grow(k);
                    n -= k;
                } else if (pass == 1 && st.isEmpty()) {
                    int k = Math.min(n, max);
                    s.bay().setItem(i, new ItemStack(item, k));
                    n -= k;
                }
            }
        s.bay().setChanged();
        return n;
    }

    /** Puts a stack in the hold as it is, as far as it fits; what is left over is returned. */
    static ItemStack put(ShipEntity s, ItemStack stack) {
        ItemStack left = stack.copy();
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < slots(s) && !left.isEmpty(); i++) {
                ItemStack st = s.bay().getItem(i);
                if (pass == 1 && st.isEmpty()) s.bay().setItem(i, left.split(left.getMaxStackSize()));
                else if (pass == 0 && ItemStack.isSameItemSameComponents(st, left)) {
                    int k = Math.min(left.getCount(), st.getMaxStackSize() - st.getCount());
                    if (k > 0) {
                        st.grow(k);
                        left.shrink(k);
                    }
                }
            }
        s.bay().setChanged();
        return left;
    }

    private static int slots(ShipEntity s) {
        return Math.min(s.bay().getContainerSize(), s.itemSlots());
    }
}
