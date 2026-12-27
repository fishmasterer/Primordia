package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Blocks huts are painted with. They carry no colour of their own: the client tints them with the colours of the
 * tribe whose land they stand on ({@code ClientTribes}), so when the chief repaints the species at a Nest every hut,
 * pennant and the Totem change with it. Outside any tribe's land they show a plain hide colour.
 *
 * <p>Builders pay for them with oak planks ({@link dev.primordia.core.tribe.HutRules#substitute}).
 */
public final class TribePaint {
    private TribePaint() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    /** Painted wall planks: tint 0 is the species' base colour. */
    public static final DeferredBlock<Block> PAINTED_PLANKS = BLOCKS.register("painted_planks", () -> new Block(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 3.0f).sound(SoundType.WOOD).ignitedByLava()));

    /** A hide pennant on a short pole: tint 0 is the accent colour, tint 1 the base. Needs no support. */
    public static final DeferredBlock<Pennant> PENNANT = BLOCKS.register("tribe_pennant", () -> new Pennant(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.8f).sound(SoundType.WOOL).noOcclusion().noCollission()));

    /**
     * A straw bed: a low mat of straw a member sleeps on. Dens and the Mender's Hut are built with them; walk-through,
     * so it never blocks a doorway.
     */
    public static final DeferredBlock<StrawBed> STRAW_BED = BLOCKS.register("straw_bed", () -> new StrawBed(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(0.3f).sound(SoundType.GRASS).noOcclusion().noCollission().ignitedByLava()));

    /** A mat of kelp, for a Reef Nest: it stands in the water. */
    public static final DeferredBlock<WetBed> KELP_BED = BLOCKS.register("kelp_bed", () -> new WetBed(
            BlockBehaviour.Properties.of().mapColor(MapColor.WATER).strength(0.3f).sound(SoundType.WET_GRASS).noOcclusion().noCollission()));
    /** A cushion of moss, for a Den. */
    public static final DeferredBlock<StrawBed> MOSS_BED = BLOCKS.register("moss_bed", () -> new StrawBed(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(0.3f).sound(SoundType.MOSS).noOcclusion().noCollission()));

    /** Every bed a Nest's residents sleep in, whatever layer it stands in. */
    public static final net.minecraft.tags.TagKey<Block> NEST_BEDS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest_beds"));

    static {
        ITEMS.registerSimpleBlockItem(KELP_BED);
        ITEMS.registerSimpleBlockItem(MOSS_BED);
        ITEMS.registerSimpleBlockItem(PAINTED_PLANKS);
        ITEMS.registerSimpleBlockItem(PENNANT);
        ITEMS.registerSimpleBlockItem(STRAW_BED);
    }

    /** The straw bed: three pixels of straw on the floor. */
    public static class StrawBed extends Block {
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 3, 16);

        public StrawBed(Properties p) { super(p); }

        @Override
        protected VoxelShape getShape(net.minecraft.world.level.block.state.BlockState s, net.minecraft.world.level.BlockGetter l,
                                      net.minecraft.core.BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext c) {
            return SHAPE;
        }
    }

    /** The same low mat, which holds water. */
    public static final class WetBed extends StrawBed implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
        private static final net.minecraft.world.level.block.state.properties.BooleanProperty WATERLOGGED = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

        public WetBed(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) { b.add(WATERLOGGED); }

        @Override
        public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == net.minecraft.world.level.material.Fluids.WATER);
        }

        @Override
        protected net.minecraft.world.level.material.FluidState getFluidState(BlockState s) {
            return s.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(s);
        }

        @Override
        protected BlockState updateShape(BlockState s, net.minecraft.core.Direction d, BlockState by, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos other) {
            if (s.getValue(WATERLOGGED)) level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER, net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
            return super.updateShape(s, d, by, level, pos, other);
        }
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.BUILDING_BLOCKS) {
                e.accept(PAINTED_PLANKS.get());
                e.accept(PENNANT.get());
                e.accept(STRAW_BED.get());
                e.accept(KELP_BED.get());
                e.accept(MOSS_BED.get());
            }
        });
    }

    /** The pennant: a thin pole with a flag, walk-through. */
    public static final class Pennant extends Block {
        private static final VoxelShape SHAPE = Shapes.or(Block.box(7, 0, 7, 9, 16, 9), Block.box(9, 8, 7.5, 15, 15, 8.5));

        public Pennant(Properties p) { super(p); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }
    }
}
