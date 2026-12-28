package dev.primordia.neoforge.wild;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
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
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/** What grows on a reef that the game has none of ({@link dev.primordia.core.wild.Reefs}): anemones, which light the water round them, and sponges. */
public final class ReefLife {
    private ReefLife() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    /** The light of an anemone in water. By day the sky drowns it. */
    private static final int GLOW = 9;

    public static final DeferredBlock<Growth> TEAL_ANEMONE = grow("teal_anemone", MapColor.COLOR_CYAN, true), ROSE_ANEMONE = grow("rose_anemone", MapColor.COLOR_PINK, true),
            AMBER_ANEMONE = grow("amber_anemone", MapColor.COLOR_ORANGE, true), VIOLET_ANEMONE = grow("violet_anemone", MapColor.COLOR_PURPLE, true),
            GOLD_TUBE_SPONGE = grow("gold_tube_sponge", MapColor.COLOR_YELLOW, false), VIOLET_TUBE_SPONGE = grow("violet_tube_sponge", MapColor.COLOR_MAGENTA, false);

    public static final List<DeferredBlock<Growth>> ALL = List.of(TEAL_ANEMONE, ROSE_ANEMONE, AMBER_ANEMONE, VIOLET_ANEMONE, GOLD_TUBE_SPONGE, VIOLET_TUBE_SPONGE);

    private static DeferredBlock<Growth> grow(String name, MapColor color, boolean glows) {
        var block = BLOCKS.register(name, () -> new Growth(BlockBehaviour.Properties.of().mapColor(color).strength(0.2f).sound(SoundType.WET_SPONGE).noOcclusion().noCollission()
                .pushReaction(PushReaction.DESTROY).lightLevel(s -> glows && s.getValue(Growth.WATERLOGGED) ? GLOW : 0), glows));
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) ALL.forEach(b -> e.accept(b.get()));
        });
    }

    /** Something soft that stands on the seabed. */
    public static final class Growth extends Block implements SimpleWaterloggedBlock {
        private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
        private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 13, 14);
        private final boolean glows;

        Growth(Properties p, boolean glows) {
            super(p);
            this.glows = glows;
            registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(WATERLOGGED); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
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

        /** A spark drifts off it now and then after dark. */
        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
            long hour = level.getDayTime() % 24000;
            if (!glows || !s.getValue(WATERLOGGED) || hour < 13000 || hour > 23000 || r.nextInt(6) != 0) return;
            level.addParticle(ParticleTypes.GLOW, pos.getX() + 0.2 + r.nextDouble() * 0.6, pos.getY() + 0.9, pos.getZ() + 0.2 + r.nextDouble() * 0.6, 0, 0.02, 0);
        }
    }
}
