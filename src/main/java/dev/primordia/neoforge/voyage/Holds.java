package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The lockers and cabinets of a ship's rooms: every one is a door to the ship's one hold, and none stores anything itself. In a room
 * with a use it shows what that room uses: food in the Galley, materials in the Workshop, samples in the Lab. Anywhere else it is
 * the whole hold. Whoever may open the hold ({@link Hangars#mayHold}) may open any of them.
 */
public final class Holds {
    private Holds() {}

    /** What a room's lockers show. A room without a row shows the whole hold. */
    private static final Map<RoomKind, TagKey<Item>> USES = new EnumMap<>(Map.of(RoomKind.GALLEY, tag("galley"), RoomKind.WORKSHOP, tag("workshop"),
            RoomKind.LAB, tag("lab"), RoomKind.SICK_BAY, tag("sick_bay")));

    private static TagKey<Item> tag(String room) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "locker/" + room));
    }

    /** Whether a room's lockers show this. The Galley's show anything that can be eaten besides what is listed. */
    static boolean shows(RoomKind room, ItemStack st) {
        TagKey<Item> of = room == null ? null : USES.get(room);
        return of == null || st.is(of) || room == RoomKind.GALLEY && st.has(DataComponents.FOOD);
    }

    /** Opens a locker in a room of this kind, or in any other with null. */
    static void open(ServerPlayer p, ShipEntity ship, RoomKind room) {
        if (!Hangars.mayHold(p, ship)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.only_owner_bay");
            return;
        }
        if (room == null || !USES.containsKey(room) || ship.stats().rows() == 0) {
            ship.openBay(p); // which says so when there is no hold
            return;
        }
        View view = new View(ship, room);
        if (view.slots.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.locker_full");
            return;
        }
        int rows = view.getContainerSize() / 9;
        MenuType<ChestMenu> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new Menu(type, id, inv, view, rows), Notify.text("voyage.inside.locker." + room.name().toLowerCase(java.util.Locale.ROOT))));
    }

    /**
     * Some of the hold's own slots, those with what the room uses first and then the empty ones. It keeps nothing: what is seen, taken
     * and put in is the hold's, so two players at two lockers never see a thing twice.
     */
    static final class View implements Container {
        /** The hold's slot behind each of this one's. */
        final List<Integer> slots = new ArrayList<>();
        final ShipEntity ship;
        final RoomKind room;
        private final int open;

        View(ShipEntity ship, RoomKind room) {
            this.ship = ship;
            this.room = room;
            this.open = ship.itemSlots();
            SimpleContainer bay = ship.bay();
            int most = Math.min(open, bay.getContainerSize());
            for (int i = 0; i < most; i++) if (!bay.getItem(i).isEmpty() && shows(room, bay.getItem(i))) slots.add(i);
            for (int i = 0; i < most; i++) if (bay.getItem(i).isEmpty()) slots.add(i);
            while (slots.size() > 54) slots.removeLast();
        }

        /** Whether there is a slot of the hold behind one of these, holding nothing or something this room uses. */
        boolean mine(int i) {
            if (i < 0 || i >= slots.size()) return false;
            ItemStack there = ship.bay().getItem(slots.get(i));
            return there.isEmpty() || shows(room, there);
        }

        @Override
        public int getContainerSize() {
            return Math.max(1, (slots.size() + 8) / 9) * 9;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < slots.size(); i++) if (!getItem(i).isEmpty()) return false;
            return true;
        }

        @Override
        public ItemStack getItem(int i) {
            return mine(i) ? ship.bay().getItem(slots.get(i)) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int i, int n) {
            return mine(i) ? ship.bay().removeItem(slots.get(i), n) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItemNoUpdate(int i) {
            return mine(i) ? ship.bay().removeItemNoUpdate(slots.get(i)) : ItemStack.EMPTY;
        }

        @Override
        public void setItem(int i, ItemStack st) {
            if (mine(i)) ship.bay().setItem(slots.get(i), st);
        }

        @Override
        public void setChanged() {
            ship.bay().setChanged();
        }

        @Override
        public boolean stillValid(Player who) {
            return ship.isAlive() && ship.itemSlots() == open && Interiors.within(who, ship) && who instanceof ServerPlayer p && Hangars.mayHold(p, ship);
        }

        @Override
        public void clearContent() {
            throw new UnsupportedOperationException("A locker shows the hold and never clears it");
        }
    }

    /** The menu of a locker: only what its room uses goes in, for anything else would be gone from sight. */
    private static final class Menu extends ChestMenu {
        Menu(MenuType<?> type, int id, Inventory inv, View view, int rows) {
            super(type, id, inv, view, rows);
            for (int i = 0; i < view.getContainerSize(); i++) {
                Slot was = slots.get(i);
                int at = i;
                Slot only = new Slot(view, i, was.x, was.y) {
                    @Override
                    public boolean mayPlace(ItemStack st) {
                        return view.mine(at) && shows(view.room, st);
                    }

                    @Override
                    public boolean mayPickup(Player who) {
                        return view.mine(at);
                    }
                };
                only.index = i;
                slots.set(i, only);
            }
        }
    }
}
