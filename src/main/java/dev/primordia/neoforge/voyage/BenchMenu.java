package dev.primordia.neoforge.voyage;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.chat.Component;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

/**
 * The Fitter's Bench: a crafting table whose recipe book counts what is in the ship's hold too, and takes from it what the player
 * doesn't carry. It is open for as long as its user is in the ship. For someone who may not open the hold it is a plain crafting table.
 *
 * <p>The hold's slots are in the menu after the table's own, so the game keeps the client's book up to date by itself. They are never
 * drawn, and nothing can be put in or taken out through them by hand.
 */
public final class BenchMenu extends CraftingMenu {
    /** The table's own slots: the result, the grid and the player's; and the most a hold has ({@link ShipEntity#bay}). */
    private static final int OWN = 46, MOST = 54;

    final int plot;
    /** The ship round it, or null on the client. */
    @Nullable
    private final ShipEntity ship;
    /** The hold. Someone who may not open it has none of its slots. */
    private final Container hold;

    private BenchMenu(int id, Inventory inv, ContainerLevelAccess access, int plot, @Nullable ShipEntity ship, Container hold, int slots) {
        super(id, inv, access);
        this.plot = plot;
        this.ship = ship;
        this.hold = hold;
        for (int i = 0; i < slots; i++) addSlot(new Kept(hold, i));
    }

    private BenchMenu(int id, Inventory inv, ContainerLevelAccess access, int plot, ShipEntity ship, int slots) {
        this(id, inv, access, plot, ship, ship.bay(), slots);
    }

    /** On the client, with a slot for each of the largest hold: the game says what is in those there are. */
    public BenchMenu(int id, Inventory inv) {
        this(id, inv, new SimpleContainer(MOST));
    }

    private BenchMenu(int id, Inventory inv, SimpleContainer told) {
        this(id, inv, ContainerLevelAccess.NULL, 0, null, told, told.getContainerSize());
        told.addListener(c -> inv.setChanged()); // the book looks again at what can be made
    }

    static void open(ServerPlayer p, ShipEntity ship, int plot) {
        int slots = Hangars.mayHold(p, ship) ? Math.min(ship.itemSlots(), ship.bay().getContainerSize()) : 0;
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new BenchMenu(id, inv, ContainerLevelAccess.create(p.level(), p.blockPosition()), plot, ship, slots),
                Component.translatable("primordia.ui.voyage.inside.bench")));
    }

    @Override
    public MenuType<?> getType() {
        return Primordia.BENCH_MENU.get();
    }

    @Override
    public boolean stillValid(Player player) {
        if (ship == null) return true; // on the client
        return Interiors.plotOf(player) == plot && (slots.size() == OWN || ship.isAlive() && OWN + ship.itemSlots() >= slots.size() && player instanceof ServerPlayer p && Hangars.mayHold(p, ship));
    }

    @Override
    public void fillCraftSlotsStackedContents(StackedContents all) {
        super.fillCraftSlotsStackedContents(all);
        for (int i = OWN; i < slots.size(); i++) all.accountSimpleStack(slots.get(i).getItem());
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack st, Slot slot) {
        return !(slot instanceof Kept) && super.canTakeItemForPickAll(st, slot);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void handlePlacement(boolean most, RecipeHolder<?> recipe, ServerPlayer p) {
        beginPlacingRecipe();
        try {
            new FromHold().recipeClicked(p, (RecipeHolder<CraftingRecipe>) recipe, most);
        } finally {
            finishPlacingRecipe((RecipeHolder<CraftingRecipe>) recipe);
        }
    }

    /** One of the hold's slots: known to the client, and never seen or used by hand. */
    private static final class Kept extends Slot {
        Kept(Container hold, int i) {
            super(hold, i, -2000, -2000);
        }

        @Override
        public boolean isActive() {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack st) {
            return false;
        }

        @Override
        public boolean mayPickup(Player who) {
            return false;
        }
    }

    /** Lays out a recipe with what the player carries first, and the rest from the hold. */
    private final class FromHold extends ServerPlaceRecipe<CraftingInput, CraftingRecipe> {
        FromHold() {
            super(BenchMenu.this);
        }

        @Override
        protected int moveItemToGrid(Slot to, ItemStack of, int n) {
            int left = super.moveItemToGrid(to, of, n);
            if (left != -1) return left;
            for (int i = OWN; i < slots.size(); i++) {
                ItemStack there = slots.get(i).getItem();
                // The same as may be taken from the player's own: nothing worn, enchanted or named.
                if (there.isEmpty() || !ItemStack.isSameItemSameComponents(of, there) || there.isDamaged() || there.isEnchanted()) continue;
                ItemStack got = hold.removeItem(slots.get(i).getContainerSlot(), n);
                if (to.getItem().isEmpty()) to.set(got);
                else to.getItem().grow(got.getCount());
                return n - got.getCount();
            }
            return -1;
        }
    }
}
