package dev.primordia.neoforge.nest;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.Tending;
import dev.primordia.core.part.PartTiers;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The world side of chores at vanilla blocks (rules and numbers in {@link Tending}): which chores a body's parts give,
 * lighting a furnace or campfire, wetting farmland, and one craft at a Crafter. Shared by a Nest's residents
 * ({@link NestChores}) and kin ({@code tribe/CampChores}).
 */
public final class Chores {
    private Chores() {}

    // ---- what a body can do --------------------------------------------------------------------------------------

    /** The chores a body's parts give, from the {@code "chores"} lists in their part files (tiers share their base's). */
    public static Set<Tending.Chore> of(Optional<Genome> body) {
        if (body.isEmpty()) return Set.of();
        List<List<String>> lists = new ArrayList<>();
        var raw = PartDataLoader.INSTANCE.rawParts();
        for (var p : body.get().parts()) {
            var json = raw.get(p.partId());
            if (json == null) json = raw.get(PartTiers.baseOf(p.partId()));
            if (json != null && !json.chores().isEmpty()) lists.add(json.chores());
        }
        return Tending.chores(lists);
    }

    // ---- fire ----------------------------------------------------------------------------------------------------

    /** A furnace, smoker, blast furnace or campfire: something a heat part can keep lit. */
    public static final Predicate<BlockState> FIRE = s -> s.getBlock() instanceof AbstractFurnaceBlock || s.getBlock() instanceof CampfireBlock;

    /** The cooking recipe a furnace would use for what is in its input slot, if any. */
    @SuppressWarnings("unchecked")
    public static Optional<RecipeHolder<AbstractCookingRecipe>> recipe(ServerLevel level, AbstractFurnaceBlockEntity f, ItemStack in) {
        if (in.isEmpty()) return Optional.empty();
        RecipeType<AbstractCookingRecipe> type = (RecipeType<AbstractCookingRecipe>) f.recipeType;
        return level.getRecipeManager().getRecipeFor(type, new SingleRecipeInput(in), level);
    }

    /** Whether a furnace has something it could cook now: an input with a recipe, and room for what comes out. */
    public static boolean canCook(ServerLevel level, AbstractFurnaceBlockEntity f) {
        ItemStack in = f.getItem(0);
        Optional<RecipeHolder<AbstractCookingRecipe>> r = recipe(level, f, in);
        if (r.isEmpty()) return false;
        ItemStack made = r.get().value().assemble(new SingleRecipeInput(in), level.registryAccess());
        if (made.isEmpty()) return false;
        ItemStack out = f.getItem(2);
        return out.isEmpty() || ItemStack.isSameItemSameComponents(out, made) && out.getCount() + made.getCount() <= Math.min(out.getMaxStackSize(), f.getMaxStackSize());
    }

    /** Whether this fire wants a heat part now: a furnace with something to cook and next to no heat left, or a campfire out with food on it. */
    public static boolean wantsHeat(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof AbstractFurnaceBlock && level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity f)
            return f.litTime < Tending.RELIGHT_BELOW && f.getItem(1).isEmpty() && canCook(level, f);
        if (s.getBlock() instanceof CampfireBlock && CampfireBlock.canLight(s) && level.getBlockEntity(p) instanceof CampfireBlockEntity c)
            return c.getItems().stream().anyMatch(i -> !i.isEmpty());
        return false;
    }

    /**
     * A heat part lights this fire: a furnace gets a coal's worth of heat with no fuel used (it cooks at vanilla speed),
     * a campfire is lit. True if it was.
     */
    public static boolean kindle(ServerLevel level, BlockPos p) {
        if (!wantsHeat(level, p)) return false;
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof AbstractFurnaceBlock && level.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity f) {
            int cook = recipe(level, f, f.getItem(0)).map(r -> r.value().getCookingTime()).orElse(200);
            f.litTime = Tending.heatTicks(cook);
            f.litDuration = f.litTime;
            // The furnace's own tick only sets LIT when it changes, and it was already "lit" by its next tick.
            if (!s.getValue(AbstractFurnaceBlock.LIT)) level.setBlock(p, s.setValue(AbstractFurnaceBlock.LIT, true), Block.UPDATE_ALL);
            f.setChanged();
        } else {
            level.setBlock(p, s.setValue(CampfireBlock.LIT, true), Block.UPDATE_ALL_IMMEDIATE);
        }
        level.playSound(null, p, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 1.2f);
        return true;
    }

    // ---- water ---------------------------------------------------------------------------------------------------

    public static final Predicate<BlockState> FARMLAND = s -> s.getBlock() instanceof FarmBlock;

    /** Whether the patch round {@code middle} has farmland drying out: none of it is near enough water to stay wet. */
    public static boolean dry(ServerLevel level, BlockPos middle) {
        for (BlockPos q : BlockPos.betweenClosed(middle.offset(-Tending.PATCH_REACH, 0, -Tending.PATCH_REACH), middle.offset(Tending.PATCH_REACH, 0, Tending.PATCH_REACH))) {
            BlockState s = level.getBlockState(q);
            if (s.getBlock() instanceof FarmBlock && s.getValue(FarmBlock.MOISTURE) <= Tending.DRY_AT) return true;
        }
        return false;
    }

    /** Wets the farmland of one patch to vanilla's wettest. Returns how many blocks it wet. */
    public static int water(ServerLevel level, BlockPos middle) {
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(middle.offset(-Tending.PATCH_REACH, 0, -Tending.PATCH_REACH), middle.offset(Tending.PATCH_REACH, 0, Tending.PATCH_REACH))) {
            BlockState s = level.getBlockState(q);
            if (!(s.getBlock() instanceof FarmBlock) || s.getValue(FarmBlock.MOISTURE) >= Tending.WET) continue;
            level.setBlock(q, s.setValue(FarmBlock.MOISTURE, Tending.WET), Block.UPDATE_CLIENTS);
            n++;
        }
        if (n > 0) {
            level.playSound(null, middle, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY, net.minecraft.sounds.SoundSource.BLOCKS, 0.4f, 1.3f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, middle.getX() + 0.5, middle.getY() + 1.1, middle.getZ() + 0.5, 12, 0.8, 0.1, 0.8, 0.1);
        }
        return n;
    }

    // ---- the Crafter ---------------------------------------------------------------------------------------------

    public static final Predicate<BlockState> CRAFTER = s -> s.getBlock() instanceof CrafterBlock;

    /** Whether a Crafter has a pattern set: at least one item in a slot that isn't turned off. */
    public static boolean patterned(CrafterBlockEntity c) {
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.isSlotDisabled(i) && !c.getItem(i).isEmpty()) return true;
        return false;
    }

    /** The recipe the Crafter's pattern makes, if any: vanilla crafting only, so only what a player could craft. */
    public static Optional<RecipeHolder<CraftingRecipe>> recipe(ServerLevel level, CrafterBlockEntity c) {
        if (!patterned(c)) return Optional.empty();
        return CrafterBlock.getPotentialResults(level, c.asCraftInput());
    }

    /** What one craft would make, or empty. */
    public static ItemStack result(ServerLevel level, CrafterBlockEntity c) {
        return recipe(level, c).map(r -> r.value().assemble(c.asCraftInput(), level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    /**
     * The first pattern item the stores can't top up: each set slot needs {@link Tending#PATTERN_KEEP} so the pattern
     * survives the craft. Empty when nothing is short.
     */
    public static Optional<ItemStack> short_(CrafterBlockEntity c, List<Container> stores) {
        java.util.Map<net.minecraft.world.item.Item, Integer> need = new java.util.LinkedHashMap<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (c.isSlotDisabled(i) || s.isEmpty() || s.getCount() >= Tending.PATTERN_KEEP) continue;
            need.merge(s.getItem(), Tending.PATTERN_KEEP - s.getCount(), Integer::sum);
        }
        for (var e : need.entrySet()) {
            int have = 0;
            for (Container x : stores) have += x.countItem(e.getKey());
            if (have < e.getValue()) return Optional.of(new ItemStack(e.getKey()));
        }
        return Optional.empty();
    }

    /** Tops every set slot up to {@link Tending#PATTERN_KEEP} from the stores. False if anything was short (nothing is taken then). */
    public static boolean topUp(CrafterBlockEntity c, List<Container> stores) {
        if (short_(c, stores).isPresent()) return false;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (c.isSlotDisabled(i) || s.isEmpty() || s.getCount() >= Tending.PATTERN_KEEP) continue;
            int want = Tending.PATTERN_KEEP - s.getCount();
            want -= take(stores, x -> ItemStack.isSameItemSameComponents(x, s), want).getCount();
            s.grow(Tending.PATTERN_KEEP - s.getCount() - want);
        }
        c.setChanged();
        return true;
    }

    /**
     * One craft by hand: the result and whatever the recipe hands back (a bucket, say), one of each set slot used, and
     * the Crafter's own flash and sound. Nothing is thrown out of its face. Empty if the pattern makes nothing.
     */
    public static List<ItemStack> craft(ServerLevel level, BlockPos at, CrafterBlockEntity c) {
        Optional<RecipeHolder<CraftingRecipe>> r = recipe(level, c);
        if (r.isEmpty()) return List.of();
        CraftingInput input = c.asCraftInput();
        ItemStack made = r.get().value().assemble(input, level.registryAccess());
        if (made.isEmpty()) return List.of();
        List<ItemStack> out = new ArrayList<>();
        made.onCraftedBySystem(level);
        out.add(made);
        for (ItemStack back : r.get().value().getRemainingItems(input)) if (!back.isEmpty()) out.add(back);
        for (ItemStack s : c.getItems()) if (!s.isEmpty()) s.shrink(1);
        c.setCraftingTicksRemaining(6);
        BlockState s = level.getBlockState(at);
        if (s.getBlock() instanceof CrafterBlock) level.setBlock(at, s.setValue(CrafterBlock.CRAFTING, true), Block.UPDATE_CLIENTS);
        level.levelEvent(1049, at, 0); // the Crafter's own craft sound
        c.setChanged();
        return out;
    }

    // ---- stores --------------------------------------------------------------------------------------------------

    /** Takes up to {@code max} of the first matching item from the stores, as one stack. */
    public static ItemStack take(List<Container> stores, Predicate<ItemStack> which, int max) {
        ItemStack got = ItemStack.EMPTY;
        for (Container x : stores)
            for (int i = 0; i < x.getContainerSize() && got.getCount() < max; i++) {
                ItemStack s = x.getItem(i);
                if (s.isEmpty() || !which.test(s) || !got.isEmpty() && !ItemStack.isSameItemSameComponents(got, s)) continue;
                int n = Math.min(max - got.getCount(), Math.min(s.getCount(), s.getMaxStackSize() - got.getCount()));
                if (n <= 0) continue;
                if (got.isEmpty()) got = s.copyWithCount(n);
                else got.grow(n);
                s.shrink(n);
                x.setChanged();
            }
        return got;
    }

    /** How many of the matching items the stores hold. */
    public static int count(List<Container> stores, Predicate<ItemStack> which) {
        int n = 0;
        for (Container x : stores)
            for (int i = 0; i < x.getContainerSize(); i++) if (which.test(x.getItem(i))) n += x.getItem(i).getCount();
        return n;
    }
}
