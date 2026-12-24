package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.PenRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.goods.FeedingTroughBlockEntity;
import dev.primordia.neoforge.goods.Keepers;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The heart of a tribe's Pen. Every {@link #SCAN_EVERY} ticks it walks the fence ({@link PenRules#enclose}) and takes
 * in livestock standing inside while there is room; every dawn it feeds them and sends their food to the tribe's
 * store ({@link #dawn}); in between it gathers what they drop (eggs, feathers, wool) into its nine slots, which a
 * hopper underneath can empty.
 */
public class PenPostBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int SIZE = 9, SCAN_EVERY = 40, GATHER_EVERY = 100;
    private static final int[] ALL = {0, 1, 2, 3, 4, 5, 6, 7, 8};

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private final Keepers keepers = new Keepers();
    @Nullable private UUID tribe;
    /** The last world day this post ran its dawn; -1 until its first scan. */
    private long lastDay = -1;
    /** What the last dawn gave, for the status line. */
    private int lastFood;

    // What the last scan found (memory-only, rebuilt every scan).
    private PenRules.Enclosure pen = new PenRules.Enclosure(false, java.util.Set.of(), Optional.empty());
    private int capacity, grass;
    private final List<Entity> inside = new ArrayList<>();
    private int strayed;

    public PenPostBlockEntity(BlockPos pos, BlockState state) {
        super(Pens.PEN_POST_ENTITY.get(), pos, state);
    }

    public Keepers keepers() { return keepers; }

    @Nullable public UUID tribe() { return tribe; }

    public void setTribe(@Nullable UUID t) {
        tribe = t;
        setChanged();
    }

    public PenRules.Enclosure enclosure() { return pen; }

    public int capacity() { return capacity; }

    /** Livestock inside the Pen at the last scan. */
    public List<Entity> livestock() { return List.copyOf(inside); }

    public int lastFood() { return lastFood; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PenPostBlockEntity be) {
        long t = level.getGameTime() + pos.asLong();
        if (t % SCAN_EVERY == 0) be.scan();
        if (t % GATHER_EVERY == 0) be.gather();
        if (t % SCAN_EVERY == 0 && level instanceof ServerLevel sl && be.tribe != null) {
            long day = WorldClock.day(sl.getServer());
            if (be.lastDay < 0) be.lastDay = day;
            else if (day > be.lastDay) {
                be.lastDay = day;
                be.dawn();
                be.setChanged();
            }
        }
    }

    // ---- the fence -------------------------------------------------------------------------------------------

    /** Whether an animal can't step into this column at the post's height: a fence, wall, shut gate or a 2-high block. */
    public boolean blocked(int dx, int dz) {
        if (level == null) return true;
        BlockPos feet = worldPosition.offset(dx, 0, dz), head = feet.above();
        BlockState a = level.getBlockState(feet), b = level.getBlockState(head);
        if (barrier(a) || barrier(b)) return true;
        return !a.getCollisionShape(level, feet).isEmpty() && !b.getCollisionShape(level, head).isEmpty();
    }

    private static boolean barrier(BlockState s) {
        if (s.getBlock() instanceof FenceGateBlock) return !s.getValue(FenceGateBlock.OPEN);
        return s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS);
    }

    private boolean inPen(Entity e) {
        BlockPos p = e.blockPosition();
        int dy = p.getY() - worldPosition.getY();
        return dy >= -1 && dy <= 2 && pen.contains(p.getX() - worldPosition.getX(), p.getZ() - worldPosition.getZ());
    }

    private AABB reach() {
        int r = PenRules.MAX_REACH;
        return new AABB(worldPosition).inflate(r, 3, r);
    }

    /** Walks the fence, counts the grass and takes in livestock standing inside while there is room. */
    public void scan() {
        if (!(level instanceof ServerLevel sl)) return;
        pen = PenRules.enclose(this::blocked);
        capacity = PenRules.capacity(pen.size());
        inside.clear();
        strayed = 0;
        grass = 0;
        if (!pen.closed()) return;
        for (long c : pen.cells()) {
            BlockPos floor = worldPosition.offset(PenRules.unpackX(c), -1, PenRules.unpackZ(c));
            if (level.getBlockState(floor).is(Blocks.GRASS_BLOCK)) grass++;
        }
        List<Entity> newcomers = new ArrayList<>();
        for (Entity e : sl.getEntitiesOfClass(Animal.class, reach(), Entity::isAlive)) {
            BlockPos post = Pens.postOf(e);
            if (worldPosition.equals(post)) {
                if (inPen(e)) inside.add(e);
                else strayed++;
            } else if (post == null && tribe != null && !Pens.leftHungry(e) && inPen(e) && Pens.kind(e).isPresent()) newcomers.add(e);
        }
        if (tribe == null) return;
        Optional<Tribe> owners = TribeSavedData.get(sl.getServer()).get(tribe);
        for (Entity e : newcomers) {
            if (inside.size() >= capacity) break;
            if (e instanceof CreatureEntity c && c.isTame()) {
                // Your own creature, led in by you: it shares the room with the animals (Palworld audit, idea 10).
                if (owners.isEmpty() || !Pens.mayLeadIn(c, owners.get())) continue;
                Pens.penTame(c, worldPosition, tribe);
            } else Pens.pen(e, worldPosition, tribe);
            inside.add(e);
            ServerPlayer chief = chief(sl);
            if (chief != null) Notify.bar(chief, Notify.Tone.NEWS, "tribe.pens.joined", e.getName().getString(), inside.size(), capacity);
        }
    }

    @Nullable
    private ServerPlayer chief(ServerLevel sl) {
        if (tribe == null) return null;
        Optional<Tribe> t = TribeSavedData.get(sl.getServer()).get(tribe);
        return t.map(x -> sl.getServer().getPlayerList().getPlayer(x.chief())).orElse(null);
    }

    // ---- dawn ------------------------------------------------------------------------------------------------

    /** Feeds the Pen, sends its food to the tribe's store, breeds a pair of each kind with room, and lets the starved go. */
    public PenRules.Dawn dawn() {
        scan();
        if (!(level instanceof ServerLevel sl) || tribe == null || !pen.closed()) return new PenRules.Dawn(0, Map.of(), Map.of(), List.of(), List.of());
        Map<String, Entity> byKey = new HashMap<>();
        List<PenRules.Animal> animals = new ArrayList<>();
        for (Entity e : inside) {
            Optional<PenRules.Kind> k = Pens.kind(e);
            if (k.isEmpty() || !(e instanceof Animal a)) continue;
            String key = e.getUUID().toString();
            byKey.put(key, e);
            animals.add(new PenRules.Animal(key, k.get(), !a.isBaby(), a.getAge() == 0 && a.canFallInLove(), Pens.hungryDays(e)));
        }
        List<FeedingTroughBlockEntity> troughs = troughs();
        PenRules.Dawn d = PenRules.dawn(animals, grass, capacity, a -> eatFromTrough(troughs, (Animal) byKey.get(a.key())));
        for (String key : d.fed().keySet()) Pens.setHungryDays(byKey.get(key), 0);
        d.hungry().forEach((key, days) -> Pens.setHungryDays(byKey.get(key), days));
        ServerPlayer chief = chief(sl);
        for (String key : d.leaving()) {
            Entity e = byKey.get(key);
            Pens.release(e, true);
            if (chief != null) Notify.event(chief, "tribe", "tribe.pens.left_hungry", e.getName().getString());
        }
        moult(sl, d);
        for (String[] pair : d.pairs()) {
            for (String key : pair) if (byKey.get(key) instanceof Animal a) a.setInLove(null);
        }
        lastFood = d.food() > 0 ? Tribes.storeFood(sl.getServer(), tribe, d.food()) : 0;
        if (chief != null && (lastFood > 0 || !d.hungry().isEmpty()))
            Notify.event(chief, "tribe", "tribe.pens.dawn", lastFood, d.fed().size(), d.hungry().size());
        return d;
    }

    /**
     * Each fed creature of the player's own moults one item at dawn (Palworld audit, idea 10): what a brush would give,
     * from {@code nest/Moults}, into the tribe's stores, else the post's own slots. Once a day with the brush's count.
     */
    private void moult(ServerLevel sl, PenRules.Dawn d) {
        long today = dev.primordia.neoforge.nest.Moults.today(sl);
        java.util.SplittableRandom rng = new java.util.SplittableRandom(sl.getRandom().nextLong());
        Optional<Tribe> t = TribeSavedData.get(sl.getServer()).get(tribe);
        List<net.minecraft.world.Container> stores = new ArrayList<>(t.map(x -> TribeHuts.stores(sl, x)).orElse(List.of()));
        for (Entity e : inside) {
            if (!(e instanceof CreatureEntity c) || Pens.kind(c).orElse(null) != PenRules.Kind.TAME || !d.fed().containsKey(c.getUUID().toString())) continue;
            if (!dev.primordia.neoforge.nest.Moults.ready(c, today) || c.genome().isEmpty()) continue;
            Optional<ItemStack> shed = dev.primordia.neoforge.nest.Moults.shed(c.genome().get(), rng);
            if (shed.isEmpty()) continue;
            c.setMoultedOn(today);
            ItemStack left = shed.get();
            for (net.minecraft.world.Container x : stores) {
                if (left.isEmpty()) break;
                left = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, x, left, null);
            }
            // The post's own slots take only what the Pen gathers by itself, so it is put there directly.
            for (int i = 0; i < SIZE && !left.isEmpty(); i++) {
                ItemStack in = items.get(i);
                if (in.isEmpty()) {
                    items.set(i, left);
                    left = ItemStack.EMPTY;
                } else if (ItemStack.isSameItemSameComponents(in, left) && in.getCount() < in.getMaxStackSize()) {
                    int n = Math.min(left.getCount(), in.getMaxStackSize() - in.getCount());
                    in.grow(n);
                    left.shrink(n);
                }
            }
            setChanged();
            if (!left.isEmpty()) c.spawnAtLocation(left);
        }
    }

    /** Feeding Troughs inside the Pen, or on its fence line. */
    private List<FeedingTroughBlockEntity> troughs() {
        List<FeedingTroughBlockEntity> out = new ArrayList<>();
        if (level == null) return out;
        for (long c : pen.cells())
            for (int dy = -1; dy <= 1; dy++)
                if (level.getBlockEntity(worldPosition.offset(PenRules.unpackX(c), dy, PenRules.unpackZ(c))) instanceof FeedingTroughBlockEntity t)
                    out.add(t);
        return out;
    }

    private static boolean eatFromTrough(List<FeedingTroughBlockEntity> troughs, @Nullable Animal a) {
        if (a == null) return false;
        for (FeedingTroughBlockEntity t : troughs) {
            for (int i = 0; i < t.getContainerSize(); i++) {
                ItemStack s = t.getItem(i);
                if (!s.isEmpty() && a.isFood(s)) {
                    t.removeItem(i, 1);
                    return true;
                }
            }
        }
        return false;
    }

    // ---- gathering -------------------------------------------------------------------------------------------

    /** Whether the post picks this up from the Pen's floor: what animals drop, not what players do. */
    static boolean produce(ItemStack s) {
        return s.is(Items.EGG) || s.is(Items.FEATHER) || s.is(ItemTags.WOOL) || s.is(Items.LEATHER) || s.is(Items.RABBIT_HIDE)
                || s.is(Items.RABBIT_FOOT);
    }

    /** Pulls animal produce lying in a closed Pen into the post's slots. */
    public int gather() {
        if (!(level instanceof ServerLevel sl) || tribe == null || !pen.closed()) return 0;
        int took = 0;
        for (ItemEntity drop : sl.getEntitiesOfClass(ItemEntity.class, reach(), d -> d.isAlive() && produce(d.getItem()) && inPen(d))) {
            ItemStack left = insert(drop.getItem().copy());
            int moved = drop.getItem().getCount() - left.getCount();
            if (moved <= 0) continue;
            took += moved;
            if (left.isEmpty()) drop.discard();
            else drop.setItem(left);
        }
        if (took > 0) {
            sl.playSound(null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1.2f);
            setChanged();
        }
        return took;
    }

    private ItemStack insert(ItemStack stack) {
        for (int i = 0; i < SIZE && !stack.isEmpty(); i++) {
            ItemStack in = items.get(i);
            if (in.isEmpty()) {
                items.set(i, stack.copy());
                return ItemStack.EMPTY;
            }
            if (ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
                int move = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                in.grow(move);
                stack.shrink(move);
            }
        }
        return stack;
    }

    // ---- what a player sees ----------------------------------------------------------------------------------

    /** One line on the Pen: not set up, not closed (and where), or how many animals, how many hungry, what dawn gave. */
    public Component status() {
        if (tribe == null) return Notify.text(Notify.Tone.NOTE, "tribe.pens.no_tribe");
        if (!pen.closed()) {
            int[] leak = pen.leak().orElse(new int[]{0, 0});
            return Notify.text(Notify.Tone.HINT, "tribe.pens.open", worldPosition.getX() + leak[0], worldPosition.getZ() + leak[1]);
        }
        int hungry = 0;
        for (Entity e : inside) if (Pens.hungryDays(e) > 0) hungry++;
        return Notify.text(Notify.Tone.PLAIN, "tribe.pens.status", inside.size(), capacity, hungry, strayed, lastFood);
    }

    /** Puffs smoke over the gap so the player can find it. */
    void showLeak(ServerLevel sl) {
        pen.leak().ifPresent(l -> sl.sendParticles(ParticleTypes.LARGE_SMOKE, worldPosition.getX() + l[0] + 0.5,
                worldPosition.getY() + 1.2, worldPosition.getZ() + l[1] + 0.5, 8, 0.2, 0.3, 0.2, 0.01));
    }

    /** The post was broken: its animals are no longer anyone's (another post may take them). */
    void releaseAll() {
        if (!(level instanceof ServerLevel sl)) return;
        for (Entity e : sl.getEntitiesOfClass(Animal.class, reach().inflate(16), x -> worldPosition.equals(Pens.postOf(x))))
            Pens.release(e, false);
    }

    // ---- container plumbing ----------------------------------------------------------------------------------

    /** The slots' title: how full the Pen is, or that it isn't closed. */
    @Override
    protected Component getDefaultName() {
        if (tribe == null) return Component.translatable("block.primordia.pen_post");
        if (!pen.closed()) return Component.translatable("primordia.ui.pen.title_open");
        return Component.translatable("primordia.ui.pen.title", inside.size(), capacity);
    }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory inv) { return new DispenserMenu(id, inv, this); }
    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean stillValid(Player player) { return keepers.mayUse(player) && super.stillValid(player); }
    @Override public int[] getSlotsForFace(Direction side) { return ALL; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) { return false; }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) { return dir == Direction.DOWN; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        keepers.save(tag);
        if (tribe != null) tag.putUUID("Tribe", tribe);
        tag.putLong("LastDay", lastDay);
        tag.putInt("LastFood", lastFood);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        keepers.load(tag);
        tribe = tag.hasUUID("Tribe") ? tag.getUUID("Tribe") : null;
        lastDay = tag.contains("LastDay") ? tag.getLong("LastDay") : -1;
        lastFood = tag.getInt("LastFood");
    }
}
