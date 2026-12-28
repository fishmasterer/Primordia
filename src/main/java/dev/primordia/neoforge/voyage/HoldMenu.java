package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.neoforge.Primordia;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * The hold, opened at its own block, at a locker or from outside. Its slots are the hold's own and hold nothing themselves, so two players at two lockers
 * never see a thing twice; the game keeps the client's up to date. The client shows one entry for each kind ({@code HoldScreen}), so what is
 * taken is asked for by a slot that has the kind, and gathered here from all of them.
 */
public final class HoldMenu extends AbstractContainerMenu {
    /** What is asked for: one, or as many as go in one stack. Beside these, {@link #PUT} and {@link #PUT_ONE} what the pointer carries. */
    public static final int ONE = 0, STACK = 1;
    public static final int PUT = 1000, PUT_ONE = 1001;

    /** The most a hold has. The menu always has a slot for each; those the ship has no room for are never there. */
    public static final int MOST = 54;

    private final Container hold;
    /** The ship, or null on the client. */
    @Nullable
    private final ShipEntity ship;
    /** How many of the slots are for things, how many more the creatures aboard take, and one more than the room it was opened in. The client hears them. */
    private final ContainerData about;

    private HoldMenu(int id, Inventory inv, Container hold, ContainerData about, @Nullable ShipEntity ship) {
        super(Primordia.HOLD_MENU.get(), id);
        this.hold = hold;
        this.about = about;
        this.ship = ship;
        for (int i = 0; i < MOST; i++) {
            int at = i;
            addSlot(new Slot(hold, i, 0, 0) {
                private boolean there() {
                    return HoldMenu.this.ship == null || at < open();
                }

                @Override
                public ItemStack getItem() {
                    return there() ? super.getItem() : ItemStack.EMPTY;
                }

                @Override
                public boolean mayPlace(ItemStack st) {
                    return there();
                }

                @Override
                public boolean mayPickup(Player who) {
                    return there();
                }
            });
        }
        for (int i = 9; i < 36; i++) addSlot(new Slot(inv, i, 0, 0));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, 0, 0));
        addDataSlots(about);
    }

    HoldMenu(int id, Inventory inv, ShipEntity ship, @Nullable RoomKind room) {
        this(id, inv, ship.bay(), about(ship, room), ship);
    }

    /** On the client, which hears the rest. */
    public HoldMenu(int id, Inventory inv) {
        this(id, inv, new SimpleContainer(MOST), new SimpleContainerData(3), null);
    }

    private static ContainerData about(ShipEntity ship, @Nullable RoomKind room) {
        ContainerData d = new SimpleContainerData(3);
        d.set(0, open(ship));
        d.set(1, ship.stats().rows() * 9 - open(ship));
        d.set(2, room == null ? 0 : room.ordinal() + 1);
        return d;
    }

    /** How many slots are for things; 0 on a client that hasn't heard yet. */
    public int open() {
        return about.get(0);
    }

    /** How many slots the creatures aboard take. */
    public int creatures() {
        return about.get(1);
    }

    /** The room it was opened in, if its lockers are for something, or null. */
    @Nullable
    public RoomKind room() {
        int i = about.get(2) - 1;
        return i < 0 || i >= RoomKind.values().length ? null : RoomKind.values()[i];
    }

    private static int open(ShipEntity ship) {
        return Math.clamp(ship.itemSlots(), 0, ship.bay().getContainerSize());
    }

    @Override
    public boolean stillValid(Player player) {
        return ship == null || ship.isAlive() && open(ship) == open() && (ship.distanceToHull(player.position()) < 64 || Interiors.within(player, ship))
                && player instanceof ServerPlayer p && Hangars.mayHold(p, ship);
    }

    /** Whether a slot is the hold's. */
    public boolean aboard(int slot) {
        return slot >= 0 && slot < MOST;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == PUT || id == PUT_ONE) {
            ItemStack carried = getCarried();
            if (carried.isEmpty()) return false;
            ItemStack in = id == PUT ? carried : carried.copyWithCount(1);
            int n = in.getCount();
            moveItemStackTo(in, 0, open(), false);
            if (id == PUT_ONE) carried.shrink(n - in.getCount());
            setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
            return true;
        }
        if (id < 0 || !aboard(id / 2)) return false;
        ItemStack kind = slots.get(id / 2).getItem().copy();
        if (kind.isEmpty()) return false;
        int left = id % 2 == ONE ? 1 : kind.getMaxStackSize();
        // From the last slot on, so that the front ones stay full. What the pack has no room for never leaves its slot.
        for (int i = open() - 1; i >= 0 && left > 0; i--) {
            ItemStack there = slots.get(i).getItem();
            if (!ItemStack.isSameItemSameComponents(there, kind)) continue;
            ItemStack out = there.copyWithCount(Math.min(left, there.getCount()));
            int n = out.getCount();
            moveItemStackTo(out, MOST, slots.size(), true);
            int moved = n - out.getCount();
            if (moved == 0) break;
            hold.removeItem(i, moved);
            left -= moved;
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), was = stack.copy();
        if (!moveItemStackTo(stack, aboard(index) ? MOST : 0, aboard(index) ? slots.size() : open(), aboard(index))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return was;
    }
}
