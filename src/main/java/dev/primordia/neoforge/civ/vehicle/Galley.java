package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/** The furnace in a vehicle's galley. It works as one that stands on the ground does, wherever the vehicle goes, and is saved with it. */
public final class Galley {
    private static final int IN = 0, FUEL = 1, OUT = 2;

    private final SimpleContainer slots = new SimpleContainer(3) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack s) {
            return slot == IN || slot == FUEL && s.getBurnTime(RecipeType.SMELTING) > 0;
        }
    };
    /** As the game's furnace screen reads them: ticks it still burns, of how many, and ticks this item has cooked, of how many. */
    private int burns, burnt, cooked, cooks;
    /** Experience for what has cooked and is not taken yet. */
    private float learnt;
    private ItemStack was = ItemStack.EMPTY;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> burns;
                case 1 -> burnt;
                case 2 -> cooked;
                default -> cooks;
            };
        }

        @Override
        public void set(int i, int to) {
            switch (i) {
                case 0 -> burns = to;
                case 1 -> burnt = to;
                case 2 -> cooked = to;
                default -> cooks = to;
            }
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public SimpleContainer slots() {
        return slots;
    }

    boolean idle() {
        return burns <= 0 && slots.isEmpty();
    }

    void tick(ServerLevel level, VehicleEntity v) {
        if (burns > 0) burns--;
        ItemStack in = slots.getItem(IN);
        // Something else in the pan starts anew.
        if (!ItemStack.isSameItemSameComponents(in, was)) {
            was = in.copy();
            cooked = 0;
        }
        SmeltingRecipe r = in.isEmpty() ? null : level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(in), level).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null);
        ItemStack out = r == null ? ItemStack.EMPTY : r.assemble(new SingleRecipeInput(in), level.registryAccess());
        if (out.isEmpty() || !room(out)) {
            cooked = 0;
            return;
        }
        cooks = r.getCookingTime();
        if (burns <= 0) {
            ItemStack fuel = slots.getItem(FUEL);
            int lasts = fuel.getBurnTime(RecipeType.SMELTING);
            if (lasts <= 0) {
                cooked = Mth.clamp(cooked - 2, 0, cooks);
                return;
            }
            burns = burnt = lasts;
            ItemStack left = fuel.getCraftingRemainingItem();
            fuel.shrink(1);
            if (fuel.isEmpty()) slots.setItem(FUEL, left);
        }
        if (v.tickCount % 60 == 0) level.playSound(null, v.blockPosition(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.NEUTRAL, 0.6f, 1f);
        if (++cooked < cooks) return;
        cooked = 0;
        learnt += r.getExperience();
        ItemStack has = slots.getItem(OUT);
        if (has.isEmpty()) slots.setItem(OUT, out.copy());
        else has.grow(out.getCount());
        if (in.is(net.minecraft.world.level.block.Blocks.WET_SPONGE.asItem()) && slots.getItem(FUEL).is(Items.BUCKET)) slots.setItem(FUEL, new ItemStack(Items.WATER_BUCKET));
        in.shrink(1);
        slots.setChanged();
    }

    private boolean room(ItemStack out) {
        ItemStack has = slots.getItem(OUT);
        return has.isEmpty() || ItemStack.isSameItemSameComponents(has, out) && has.getCount() + out.getCount() <= has.getMaxStackSize();
    }

    void open(ServerPlayer p, VehicleEntity v) {
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new FurnaceMenu(id, inv, slots, data) {
            @Override
            public boolean stillValid(Player x) {
                return v.isAlive() && v.comforts().contains(dev.primordia.core.civ.vehicle.Comfort.GALLEY) && x.getVehicle() == v;
            }

            @Override
            public void clicked(int slot, int button, ClickType how, Player x) {
                int before = Galley.this.slots.getItem(OUT).getCount();
                super.clicked(slot, button, how, x);
                int left = Galley.this.slots.getItem(OUT).getCount();
                if (x instanceof ServerPlayer s && left < before) learn(s, before - left, before);
            }
        }, Notify.text("civ.aboard.galley", v.design().name())));
    }

    /** Whoever takes some of what is cooked gets as much of its experience. */
    private void learn(ServerPlayer p, int taken, int of) {
        float now = learnt * taken / of;
        learnt = Math.max(0, learnt - now);
        int whole = (int) now + (p.getRandom().nextFloat() < now - (int) now ? 1 : 0);
        if (whole > 0) ExperienceOrb.award(p.serverLevel(), p.position(), whole);
    }

    /** Takes out all that is in it. */
    List<ItemStack> empty() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < slots.getContainerSize(); i++) {
            ItemStack s = slots.removeItemNoUpdate(i);
            if (!s.isEmpty()) out.add(s);
        }
        burns = cooked = 0;
        learnt = 0;
        return out;
    }

    CompoundTag save(HolderLookup.Provider with) {
        CompoundTag tag = new CompoundTag();
        NonNullList<ItemStack> all = NonNullList.withSize(slots.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < all.size(); i++) all.set(i, slots.getItem(i));
        ContainerHelper.saveAllItems(tag, all, with);
        tag.putIntArray("Fire", new int[]{burns, burnt, cooked, cooks});
        tag.putFloat("Learnt", learnt);
        return tag;
    }

    void load(CompoundTag tag, HolderLookup.Provider with) {
        NonNullList<ItemStack> all = NonNullList.withSize(slots.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, all, with);
        for (int i = 0; i < all.size(); i++) slots.setItem(i, all.get(i));
        int[] fire = tag.getIntArray("Fire");
        for (int i = 0; i < 4; i++) data.set(i, fire.length == 4 ? fire[i] : 0);
        learnt = tag.getFloat("Learnt");
        was = slots.getItem(IN).copy();
    }
}
