package dev.primordia.neoforge.wild;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What a player finds to eat in the sea with an empty hand: a plant-eater bites off kelp, seagrass and sea pickles where
 * they grow, and a mouth that bites cracks the shell beds on the floor, which fill again after a day (numbers in {@link SeaLife}).
 */
public final class SeaMeals {
    private SeaMeals() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<ShellBed> SHELL_BED = BLOCKS.register("shell_bed", () -> new ShellBed(
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(0.8f).sound(SoundType.BONE_BLOCK).noOcclusion()));
    /** What is in the shells, as a Nest's Gatherers bring it. */
    public static final DeferredItem<Item> SHELL_MEAT = ITEMS.registerSimpleItem("shell_meat",
            new Item.Properties().food(new FoodProperties.Builder().nutrition(SeaLife.SHELL_MEAL).saturationModifier(0.4f).build()));

    static { ITEMS.registerSimpleBlockItem(SHELL_BED); }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) e.accept(SHELL_BED.get());
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.FOOD_AND_DRINKS) e.accept(SHELL_MEAT.get());
        });
        NeoForge.EVENT_BUS.addListener(SeaMeals::click);
    }

    private static void click(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !e.getItemStack().isEmpty() || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (!eat(p, e.getPos())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        p.swing(InteractionHand.MAIN_HAND, true);
    }

    /** {@code p} takes a bite of what grows at {@code pos}. False if that is nothing for it, or it isn't hungry. */
    public static boolean eat(ServerPlayer p, BlockPos pos) {
        if (!Forms.isEvolved(p) || p.isSpectator() || !(p.level() instanceof ServerLevel level) || !level.mayInteract(p, pos)) return false;
        BlockState s = level.getBlockState(pos);
        boolean shells = s.is(SHELL_BED.get());
        if (!shells && !plant(s)) return false;
        Diet diet = Forms.diet(p);
        if (shells) {
            if (!ShellBed.full(s) || !diet.eatsMeat() || !Forms.has(p, Abilities.BITE)) {
                Notify.bar(p, Notify.Tone.NOTE, ShellBed.full(s) ? "wild.sea_meals.shut" : "wild.sea_meals.empty");
                return false;
            }
        } else if (!diet.eatsPlants()) return false;
        if (!p.getFoodData().needsFood()) return false;
        if (!shells && !dev.primordia.neoforge.claim.Claims.may(p, level.dimension(), pos, dev.primordia.core.claim.ClaimAction.BREAK)) return false; // someone else's garden
        int food = shells ? SeaLife.SHELL_MEAL : SeaLife.PLANT_MEAL;
        ItemStack looks = new ItemStack(shells ? SHELL_MEAT.get() : s.getBlock().asItem().getDefaultInstance().isEmpty() ? net.minecraft.world.item.Items.KELP : s.getBlock());
        if (shells) ShellBed.open(level, pos);
        else if (s.is(Blocks.SEA_PICKLE) && s.getValue(SeaPickleBlock.PICKLES) > 1) level.setBlockAndUpdate(pos, s.setValue(SeaPickleBlock.PICKLES, s.getValue(SeaPickleBlock.PICKLES) - 1));
        else level.destroyBlock(top(level, pos, s), false, p);
        swallow(level, p, pos, food, looks, shells ? SoundEvents.TURTLE_EGG_CRACK : SoundEvents.GENERIC_EAT);
        return true;
    }

    /** What every meal off the ground does to whoever eats it. */
    static void swallow(ServerLevel level, ServerPlayer p, BlockPos pos, int food, ItemStack looks, net.minecraft.sounds.SoundEvent sound) {
        p.getFoodData().eat(food, 0.4f);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, looks), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0.02);
        level.playSound(null, pos, sound, SoundSource.PLAYERS, 0.7f, 1f);
        Forms.ate(p, food);
    }

    private static boolean plant(BlockState s) {
        return s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.SEA_PICKLE);
    }

    /** A bite of kelp takes its tip, so the rest grows on. */
    private static BlockPos top(ServerLevel level, BlockPos pos, BlockState s) {
        BlockPos p = pos;
        while (level.getBlockState(p).is(Blocks.KELP_PLANT)) p = p.above();
        return level.getBlockState(p).is(Blocks.KELP) ? p : pos;
    }

    /** A cluster of shells on the seabed, full or eaten out. */
    public static final class ShellBed extends Block implements SimpleWaterloggedBlock {
        public static final BooleanProperty FULL = BooleanProperty.create("full");
        private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
        private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 4, 15);

        ShellBed(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FULL, true).setValue(WATERLOGGED, false));
        }

        public static boolean full(BlockState s) { return s.getValue(FULL); }

        /** Takes what is in it. It fills again after a day. */
        public static void open(ServerLevel level, BlockPos p) {
            level.setBlockAndUpdate(p, level.getBlockState(p).setValue(FULL, false));
            level.scheduleTick(p, SHELL_BED.get(), SeaLife.SHELLS_GROW);
        }

        @Override
        protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
            if (!full(s) && s.getValue(WATERLOGGED)) level.setBlockAndUpdate(pos, s.setValue(FULL, true));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FULL, WATERLOGGED); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

        /** One set down is empty, so that carrying a bed about feeds nobody. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FULL, false).setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
        }

        @Override
        protected void onPlace(BlockState s, net.minecraft.world.level.Level level, BlockPos pos, BlockState was, boolean moved) {
            if (!full(s) && !was.is(this)) level.scheduleTick(pos, this, SeaLife.SHELLS_GROW);
        }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) { return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP); }

        @Override
        protected FluidState getFluidState(BlockState s) { return s.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(s); }

        @Override
        protected BlockState updateShape(BlockState s, Direction d, BlockState by, LevelAccessor level, BlockPos pos, BlockPos other) {
            if (s.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            return d == Direction.DOWN && !s.canSurvive(level, pos) ? s.getFluidState().createLegacyBlock() : super.updateShape(s, d, by, level, pos, other);
        }
    }
}
