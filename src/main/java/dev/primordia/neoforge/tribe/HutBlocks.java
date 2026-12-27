package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.Motes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * What the tribe's sculpted huts are made of: roofs, lashed posts, painted hide walls, the emblem over each door and the
 * things inside. Builders make them on the spot, so none is an item and none drops anything. The client tints them with
 * the tribe's colours like the rest of its camp. Art and blueprints: {@code tools/art/make_huts.py}.
 */
public final class HutBlocks {
    private HutBlocks() {}

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape HALF = Block.box(0, 0, 0, 16, 8, 16);

    /** What a roof is covered with. */
    public enum Cover implements StringRepresentable {
        THATCH, MOSS, HIDE, BARK;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Which hut an emblem stands for. */
    public enum Emblem implements StringRepresentable {
        DEN, LARDER, WATCH, MENDER, DRUMS, ARMOURY;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    /** What a bay of the Armoury's wall is for. */
    public enum Arm implements StringRepresentable {
        CLUB, AXE, SPEAR;

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    private static final EnumProperty<Cover> COVER = EnumProperty.create("look", Cover.class);
    private static final EnumProperty<Emblem> EMBLEM = EnumProperty.create("kind", Emblem.class);
    private static final EnumProperty<Arm> ARM = EnumProperty.create("kind", Arm.class);
    /** Whether the tribe has made this weapon, so that it hangs there. */
    public static final BooleanProperty MADE = BooleanProperty.create("made");
    private static final IntegerProperty FOUR = IntegerProperty.create("look", 0, 3), THREE = IntegerProperty.create("look", 0, 2);

    /** Part of a sculpted hut's roof. */
    static boolean isRoof(BlockState s) {
        return s.is(ROOF.get()) || s.is(CORNER.get()) || s.is(TOP.get()) || s.is(PEAK.get());
    }

    /** How a part of a hut looks while the tribe has this much food in its baskets (0 to 3) and has made these weapons. */
    static BlockState showing(BlockState s, int fill, Set<Weapon> made) {
        if (s.getBlock() instanceof CampBlocks.Basket) return s.setValue(CampBlocks.Basket.FILL, fill);
        if (s.is(WEAPONS.get())) return s.setValue(MADE, made.contains(Weapon.valueOf(s.getValue(ARM).name())));
        return s;
    }

    private static BlockBehaviour.Properties of(MapColor colour, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(1.2f, 3).sound(sound).noOcclusion().noLootTable().ignitedByLava();
    }

    public static final DeferredBlock<Piece> ROOF = piece("hut_roof", MapColor.COLOR_YELLOW, SoundType.GRASS, HALF, true, FACING, COVER);
    public static final DeferredBlock<Piece> CORNER = piece("hut_roof_corner", MapColor.COLOR_YELLOW, SoundType.GRASS, HALF, true, FACING, COVER);
    public static final DeferredBlock<Piece> TOP = piece("hut_roof_top", MapColor.COLOR_YELLOW, SoundType.GRASS, HALF, true, COVER);
    public static final DeferredBlock<Piece> PEAK = piece("hut_peak", MapColor.COLOR_YELLOW, SoundType.GRASS, Shapes.block(), true, COVER);
    public static final DeferredBlock<Piece> POST = piece("hut_post", MapColor.PODZOL, SoundType.WOOD, Shapes.block(), true);
    public static final DeferredBlock<Piece> FLOOR = piece("hut_floor", MapColor.WOOD, SoundType.WOOD, Shapes.block(), true);
    /** A fence of the land's own wood. */
    public static final DeferredBlock<Rail> RAIL = CampBlocks.BLOCKS.register("hut_rail", () -> new Rail(of(MapColor.WOOD, SoundType.WOOD)));
    public static final DeferredBlock<Piece> WALL = piece("hut_wall", MapColor.COLOR_BROWN, SoundType.WOOL, Shapes.block(), true, FACING, FOUR);
    public static final DeferredBlock<Piece> SIGN = piece("hut_emblem", MapColor.WOOD, SoundType.WOOD, Shapes.block(), true, FACING, EMBLEM);
    public static final DeferredBlock<Piece> HANGING = piece("hut_hanging", MapColor.WOOD, SoundType.WOOL, Block.box(0, 6, 6, 16, 16, 10), false, FACING, FOUR);
    public static final DeferredBlock<Piece> DRUM = piece("hut_drum", MapColor.WOOD, SoundType.WOOD, Shapes.block(), true, FACING, THREE);
    public static final DeferredBlock<Piece> WEAPONS = piece("weapon_wall", MapColor.WOOD, SoundType.WOOD, Shapes.block(), true, FACING, ARM, MADE);
    public static final DeferredBlock<Piece> SMOKER = piece("hut_smoker", MapColor.PODZOL, SoundType.WOOD, Shapes.block(), false, FACING);
    /** The Watch Post's beacon. A campfire in all it does. */
    public static final DeferredBlock<Brazier> BRAZIER = CampBlocks.BLOCKS.register("hut_brazier", () -> new Brazier(BlockBehaviour.Properties.ofFullCopy(Blocks.CAMPFIRE)
            .noLootTable().lightLevel(s -> s.getValue(CampfireBlock.LIT) ? 15 : 0)));

    private static DeferredBlock<Piece> piece(String id, MapColor colour, SoundType sound, VoxelShape shape, boolean solid, Property<?>... states) {
        return CampBlocks.BLOCKS.register(id, () -> Piece.make(solid ? of(colour, sound) : of(colour, sound).noCollission(), shape, states));
    }

    /** Loads the class, so that its blocks are there when the camp's are registered. */
    static void init() {}

    /** Every piece that wears the tribe's colours. */
    public static Block[] tinted() {
        return List.<Supplier<? extends Block>>of(ROOF, CORNER, PEAK, POST, WALL, SIGN, HANGING, DRUM, WEAPONS, SMOKER).stream().map(Supplier::get).toArray(Block[]::new);
    }

    /** A piece of a hut: a shape and some states, and nothing it does. */
    public static final class Piece extends Block implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
        /** The states are asked for before a block's own fields are set, so they pass this way. */
        private static final ThreadLocal<Property<?>[]> MAKING = new ThreadLocal<>();
        private final VoxelShape shape;

        private Piece(Properties p, VoxelShape shape) {
            super(p);
            this.shape = shape;
            registerDefaultState(defaultBlockState().setValue(CampBlocks.WATERLOGGED, false));
            if (defaultBlockState().hasProperty(MADE)) registerDefaultState(defaultBlockState().setValue(MADE, false));
        }

        static Piece make(Properties p, VoxelShape shape, Property<?>... states) {
            MAKING.set(states);
            return new Piece(p, shape);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(MAKING.get()).add(Land.LAND, CampBlocks.WATERLOGGED); }

        @Override
        protected net.minecraft.world.level.material.FluidState getFluidState(BlockState s) { return CampBlocks.fluid(s, super.getFluidState(s)); }

        @Override
        protected BlockState updateShape(BlockState s, net.minecraft.core.Direction d, BlockState by, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos other) {
            CampBlocks.flow(s, level, pos);
            return super.updateShape(s, d, by, level, pos, other);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            boolean corner = s.is(CORNER.get());
            if (!corner && !s.is(ROOF.get())) return shape;
            return (corner ? OUTER : STEP)[s.getValue(FACING).get2DDataValue()];
        }

        /** A roof's shapes, south, west, north, east: a half block with a step on it, as a stair has. */
        private static final VoxelShape[] STEP = {Shapes.or(HALF, Block.box(0, 8, 0, 16, 16, 8)), Shapes.or(HALF, Block.box(8, 8, 0, 16, 16, 16)),
                Shapes.or(HALF, Block.box(0, 8, 8, 16, 16, 16)), Shapes.or(HALF, Block.box(0, 8, 0, 8, 16, 16))};
        private static final VoxelShape[] OUTER = {Shapes.or(HALF, Block.box(8, 8, 0, 16, 16, 8)), Shapes.or(HALF, Block.box(8, 8, 8, 16, 16, 16)),
                Shapes.or(HALF, Block.box(0, 8, 8, 8, 16, 16)), Shapes.or(HALF, Block.box(0, 8, 0, 8, 16, 8))};

        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
            if (s.is(SMOKER.get()) && r.nextInt(2) == 0) // seen from far off, so home is a thing to look for
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, pos.getX() + 0.5 + r.nextGaussian() * 0.2, pos.getY() + 1.4, pos.getZ() + 0.5 + r.nextGaussian() * 0.2, 0, 0.06, 0);
        }
    }

    public static final class Rail extends net.minecraft.world.level.block.FenceBlock {
        Rail(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Land.LAND, Land.PLAINS));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(Land.LAND);
        }
    }

    public static final class Brazier extends CampfireBlock {
        private static final VoxelShape BOWL = Block.box(2, 0, 2, 14, 11, 14);

        Brazier(Properties p) {
            super(false, 1, p);
            registerDefaultState(defaultBlockState().setValue(Land.LAND, Land.PLAINS));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(Land.LAND);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return BOWL; }

        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
            super.animateTick(s, level, pos, r);
            if (s.getValue(LIT)) level.addParticle(Motes.EMBER.type(), pos.getX() + 0.5 + r.nextGaussian() * 0.2, pos.getY() + 0.9, pos.getZ() + 0.5 + r.nextGaussian() * 0.2, 0, 0.03 + r.nextDouble() * 0.04, 0);
        }
    }
}
