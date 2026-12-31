package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.Livery;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What the capital cities are built of (docs/headquarters.md, "A capital's own blocks"): the same pieces for each city in its
 * own materials, and cloth, banners and painted boards in any dye for all of them. {@link Livery} says which goes where. Their
 * pictures, models and names come from {@code tools/art/make_capitals.py}.
 */
public final class CapitalBlocks {
    private CapitalBlocks() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    private static final EnumProperty<DyeColor> DYE = EnumProperty.create("dye", DyeColor.class);

    /** What wears a dye, which the client paints it with. Only a city has these: anyone else has wool and banners of their own. */
    public static final DeferredBlock<Block> CLOTH = BLOCKS.register("capital_cloth", () -> new Dyed(dyed(SoundType.WOOL)));
    public static final DeferredBlock<Block> PANEL = BLOCKS.register("capital_panel", () -> new Dyed(dyed(SoundType.WOOD)));
    public static final DeferredBlock<Block> BANNER = BLOCKS.register("capital_banner", () -> new Banner(dyed(SoundType.WOOL).noOcclusion().noCollission()));

    private static final Map<HqKind, List<DeferredItem<BlockItem>>> SETS = sets();

    private static Map<HqKind, List<DeferredItem<BlockItem>>> sets() {
        Map<HqKind, List<DeferredItem<BlockItem>>> all = new EnumMap<>(HqKind.class);
        Livery.SETS.forEach((kind, set) -> all.put(kind, set(kind, set)));
        return Collections.unmodifiableMap(all);
    }

    private static BlockBehaviour.Properties dyed(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(s -> s.getValue(DYE).getMapColor()).strength(.8f).sound(sound).noLootTable();
    }

    private static List<DeferredItem<BlockItem>> set(HqKind kind, String set) {
        MapColor colour = switch (kind) {
            case WARLIKE -> MapColor.DEEPSLATE;
            case WARDEN -> MapColor.WOOD;
            case MINSTREL -> MapColor.SAND;
            default -> MapColor.QUARTZ;
        };
        SoundType sound = kind == HqKind.WARDEN ? SoundType.WOOD : SoundType.STONE;
        BlockBehaviour.Properties hard = BlockBehaviour.Properties.of().mapColor(colour).strength(1.5f, 6f).sound(sound);
        List<DeferredItem<BlockItem>> items = new ArrayList<>();
        for (String piece : Livery.PIECES) {
            DeferredBlock<Block> b = BLOCKS.register(set + "_" + piece, () -> switch (piece) {
                case "column" -> new RotatedPillarBlock(hard);
                case "roof_slope", "slope" -> new Slope(hard);
                case "steps" -> new StairBlock(BLOCKS.getRegistry().get().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, set + "_smooth")).defaultBlockState(), hard);
                case "floor" -> new Floor(hard);
                case "paving" -> new Paving(hard);
                case "lamp" -> new Block(BlockBehaviour.Properties.of().mapColor(colour).strength(.8f).sound(SoundType.GLASS).lightLevel(s -> 15));
                case "window" -> new TransparentBlock(BlockBehaviour.Properties.of().strength(.4f).sound(SoundType.GLASS).noOcclusion().isValidSpawn((s, l, p, t) -> false)
                        .isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false));
                case "finial" -> new Finial(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(1.5f, 6f).sound(SoundType.METAL).noOcclusion());
                default -> new Block(hard);
            });
            items.add(ITEMS.registerSimpleBlockItem(b));
        }
        return List.copyOf(items);
    }

    /** What the market of this kind of capital has to sell of what its city is built of, in the order it is shown. Empty for a kind that has a station. */
    public static List<Item> goods(HqKind kind) {
        return SETS.getOrDefault(kind, List.of()).stream().map(i -> (Item) i.get()).toList();
    }

    /** What the client paints: tint 0 is the dye in the block's state. */
    public static int tint(BlockState state) {
        return state.getValue(DYE).getTextureDiffuseColor();
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) SETS.values().forEach(s -> s.forEach(i -> e.accept(i.get())));
        });
    }

    private static class Dyed extends Block {
        Dyed(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(DYE, DyeColor.WHITE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(DYE);
        }
    }

    private enum Part implements StringRepresentable {
        ROD, MIDDLE, END;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Cloth that hangs: a rod, as many middles as it is long, and a fringe. It needs nothing to hold it, since a city is laid in any order. */
    private static final class Banner extends Dyed {
        static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
        static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
        static final VoxelShape X = box(0, 0, 7, 16, 16, 9), Z = box(7, 0, 0, 9, 16, 16);

        Banner(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X).setValue(PART, Part.MIDDLE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(AXIS, PART);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return s.getValue(AXIS) == Direction.Axis.X ? X : Z;
        }

        @Override
        protected BlockState rotate(BlockState s, Rotation r) {
            return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90
                    ? s.setValue(AXIS, s.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : s;
        }
    }

    /** Laid stone, or the same with the city's mark let into it: a player gets the mark by placing one while sneaking. */
    private static final class Floor extends Block {
        static final BooleanProperty INLAY = BooleanProperty.create("inlay");

        Floor(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(INLAY, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(INLAY);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(INLAY, c.isSecondaryUseActive());
        }
    }

    /** A piece of a flag as wide as its layer likes: plain, or with a joint through it one way or both. */
    private static final class Paving extends Block {
        static final BooleanProperty ALONG_X = BooleanProperty.create("along_x"), ALONG_Z = BooleanProperty.create("along_z");

        Paving(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(ALONG_X, false).setValue(ALONG_Z, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(ALONG_X, ALONG_Z);
        }

        @Override
        protected BlockState rotate(BlockState s, Rotation r) {
            return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? s.setValue(ALONG_X, s.getValue(ALONG_Z)).setValue(ALONG_Z, s.getValue(ALONG_X)) : s;
        }
    }

    private static final class Finial extends Block {
        static final VoxelShape SHAPE = Shapes.or(box(3, 0, 3, 13, 2, 13), box(5, 2, 5, 11, 11, 11), box(6.5, 11, 6.5, 9.5, 16, 9.5));

        Finial(Properties p) {
            super(p);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return SHAPE;
        }
    }

    private enum Form implements StringRepresentable {
        STRAIGHT, OUTER, INNER, RIDGE, PEAK;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * One block of a slope, in four courses. Its high side is where it faces; a corner's is there and to the right of it. Unlike
     * stairs it never changes with its neighbours: a player's takes its form from those round it as it is placed.
     */
    private static final class Slope extends Block {
        static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
        static final EnumProperty<Form> SHAPE = EnumProperty.create("shape", Form.class);
        private static final Map<Form, Map<Direction, VoxelShape>> SHAPES = shapes();

        private static Map<Form, Map<Direction, VoxelShape>> shapes() {
            Map<Form, Map<Direction, VoxelShape>> all = new EnumMap<>(Form.class);
            for (Form f : Form.values()) {
                Map<Direction, VoxelShape> turned = new EnumMap<>(Direction.class);
                for (Direction d : Direction.Plane.HORIZONTAL) turned.put(d, courses(f, d));
                all.put(f, Collections.unmodifiableMap(turned));
            }
            return Collections.unmodifiableMap(all);
        }

        Slope(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(SHAPE, Form.STRAIGHT));
        }

        private static VoxelShape courses(Form f, Direction d) {
            VoxelShape all = Shapes.empty();
            for (int k = 0; k < 4; k++) {
                int y = 4 * k, in = 4 * k;
                all = switch (f) {
                    case STRAIGHT -> Shapes.or(all, turned(d, 0, y, 0, 16, 16 - in));
                    case OUTER -> Shapes.or(all, turned(d, in, y, 0, 16, 16 - in));
                    case INNER -> Shapes.or(all, turned(d, 0, y, 0, 16, 16 - in), turned(d, in, y, 0, 16, 16));
                    case RIDGE -> Shapes.or(all, turned(d, 0, y, 2 * k, 16, 16 - 2 * k));
                    case PEAK -> Shapes.or(all, turned(d, 2 * k, y, 2 * k, 16 - 2 * k, 16 - 2 * k));
                };
            }
            return all.optimize();
        }

        /** A course 4 high whose corners are given as for a slope that faces north. */
        private static VoxelShape turned(Direction d, int x0, int y, int z0, int x1, int z1) {
            return switch (d) {
                case EAST -> box(16 - z1, y, x0, 16 - z0, y + 4, x1);
                case SOUTH -> box(16 - x1, y, 16 - z1, 16 - x0, y + 4, 16 - z0);
                case WEST -> box(z0, y, 16 - x1, z1, y + 4, 16 - x0);
                default -> box(x0, y, z0, x1, y + 4, z1);
            };
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, SHAPE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            Direction d = c.getHorizontalDirection();
            BlockState ahead = c.getLevel().getBlockState(c.getClickedPos().relative(d)), behind = c.getLevel().getBlockState(c.getClickedPos().relative(d.getOpposite()));
            BlockState s = defaultBlockState().setValue(FACING, d);
            // As stairs do: one that meets another turned to its side goes round the corner with it.
            if (ahead.getBlock() instanceof Slope && ahead.getValue(SHAPE) == Form.STRAIGHT) {
                if (ahead.getValue(FACING) == d.getClockWise()) return s.setValue(SHAPE, Form.OUTER);
                if (ahead.getValue(FACING) == d.getCounterClockWise()) return s.setValue(FACING, d.getCounterClockWise()).setValue(SHAPE, Form.OUTER);
            }
            if (behind.getBlock() instanceof Slope && behind.getValue(SHAPE) == Form.STRAIGHT) {
                if (behind.getValue(FACING) == d.getClockWise()) return s.setValue(SHAPE, Form.INNER);
                if (behind.getValue(FACING) == d.getCounterClockWise()) return s.setValue(FACING, d.getCounterClockWise()).setValue(SHAPE, Form.INNER);
            }
            // Between two that rise to it from both sides it is the ridge.
            BlockState left = c.getLevel().getBlockState(c.getClickedPos().relative(d).below()), right = c.getLevel().getBlockState(c.getClickedPos().relative(d.getOpposite()).below());
            if (left.getBlock() instanceof Slope && right.getBlock() instanceof Slope && left.getValue(FACING) == d.getOpposite() && right.getValue(FACING) == d) return s.setValue(SHAPE, Form.RIDGE);
            return s;
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
            return SHAPES.get(s.getValue(SHAPE)).get(s.getValue(FACING));
        }

        @Override
        protected boolean useShapeForLightOcclusion(BlockState s) {
            return true;
        }

        @Override
        protected BlockState rotate(BlockState s, Rotation r) {
            return s.setValue(FACING, r.rotate(s.getValue(FACING)));
        }

        @Override
        protected BlockState mirror(BlockState s, Mirror m) {
            if (m == Mirror.NONE) return s;
            Direction d = m.mirror(s.getValue(FACING));
            Form f = s.getValue(SHAPE);
            return s.setValue(FACING, f == Form.OUTER || f == Form.INNER ? d.getCounterClockWise() : d);
        }
    }
}
