package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Nine slots of food (and farm animal feed, which livestock in a tribe's Pen eat at dawn). Every {@link #FEED_EVERY} ticks each hurt, befriended creature on the keeper's side within
 * {@link #RADIUS} blocks eats one item its diet accepts and heals by its nutrition. Creatures eat from it whether
 * or not the keeper is online, so a teammate can keep a friend's pack fed. Hoppers may add food, never take it.
 */
public class FeedingTroughBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int SIZE = 9, FEED_EVERY = 100;
    public static final double RADIUS = 12;
    private static final int[] ALL = {0, 1, 2, 3, 4, 5, 6, 7, 8};

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final Keepers keepers = new Keepers();

    public FeedingTroughBlockEntity(BlockPos pos, BlockState state) {
        super(Goods.FEEDING_TROUGH_ENTITY.get(), pos, state);
    }

    public Keepers keepers() { return keepers; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FeedingTroughBlockEntity be) {
        if ((level.getGameTime() + pos.asLong()) % FEED_EVERY == 0) be.feed();
    }

    /** One round of feeding. Returns how many creatures ate. */
    public int feed() {
        if (level == null || isEmpty()) return 0;
        MinecraftServer server = level.getServer();
        UUID keeper = keepers.owner();
        int ate = 0;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(worldPosition).inflate(RADIUS),
                c -> c.isAlive() && c.isTame() && !c.isDowned() && c.getHealth() < c.getMaxHealth())) {
            UUID side = c.getOwnerUUID();
            if (keeper != null && (side == null || server == null || !(side.equals(keeper) || Teams.allied(server, side, keeper)))) continue;
            int slot = foodFor(c);
            if (slot < 0) continue;
            FoodProperties food = items.get(slot).get(DataComponents.FOOD);
            items.get(slot).shrink(1);
            c.heal(Math.max(1, food.nutrition()));
            level.broadcastEntityEvent(c, (byte) 7);
            ate++;
        }
        if (ate > 0) {
            level.playSound(null, worldPosition, PrimordiaSounds.EAT.get(), SoundSource.BLOCKS, 0.6f, 0.9f);
            setChanged();
        }
        return ate;
    }

    private int foodFor(CreatureEntity c) {
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = items.get(i);
            if (s.has(DataComponents.FOOD) && c.diet().accepts(CreatureEntity.isMeat(s))) return i;
        }
        return -1;
    }

    // ---- container plumbing --------------------------------------------------------------------------------

    @Override protected Component getDefaultName() { return Component.translatable("block.primordia.feeding_trough"); }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return new DispenserMenu(id, inv, this); }
    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean stillValid(Player player) { return keepers.mayUse(player) && super.stillValid(player); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return stack.has(DataComponents.FOOD) || isFeed(stack); }

    /** Farm animal feed (seeds, wheat and the like) for livestock in a tribe's Pen ({@code tribe.PenPostBlockEntity}). */
    public static boolean isFeed(ItemStack stack) {
        return stack.is(net.minecraft.tags.ItemTags.CHICKEN_FOOD) || stack.is(net.minecraft.tags.ItemTags.COW_FOOD)
                || stack.is(net.minecraft.tags.ItemTags.SHEEP_FOOD) || stack.is(net.minecraft.tags.ItemTags.PIG_FOOD)
                || stack.is(net.minecraft.tags.ItemTags.GOAT_FOOD) || stack.is(net.minecraft.tags.ItemTags.RABBIT_FOOD);
    }
    @Override public int[] getSlotsForFace(Direction side) { return ALL; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) { return canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) { return false; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        keepers.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        keepers.load(tag);
    }
}
