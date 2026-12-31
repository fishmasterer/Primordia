package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What empires' stations are built of. Nobody makes these or takes them away, so they have no items. Their pictures come from
 * {@code tools/art/make_station.py}.
 */
public final class StationBlocks {
    private StationBlocks() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);

    /** Cloth and paint in the empire's own colour, which the client gives it. */
    public static final DeferredBlock<Block> BAND = BLOCKS.register("station_band", () -> new Block(shell(MapColor.SNOW).sound(SoundType.WOOL)));

    static {
        for (String id : new String[]{"hull", "panel"}) plain(id, MapColor.QUARTZ, 0);
        plain("trim", MapColor.GOLD, 0);
        plain("deck", MapColor.STONE, 0);
        plain("deck_dark", MapColor.DEEPSLATE, 0);
        plain("skirting", MapColor.PODZOL, 0);
        plain("prices", MapColor.COLOR_BROWN, 9);
        plain("lamp", MapColor.SAND, 15);
        plain("alarm", MapColor.FIRE, 11);
        BLOCKS.register("station_rib", () -> new RotatedPillarBlock(shell(MapColor.DEEPSLATE)));
        BLOCKS.register("station_deck_lit", () -> new Lines(shell(MapColor.DEEPSLATE).lightLevel(s -> 9)));
        BLOCKS.register("station_strip", () -> new Strip(shell(MapColor.QUARTZ).lightLevel(s -> 13)));
        BLOCKS.register("station_strip_cool", () -> new Strip(shell(MapColor.ICE).lightLevel(s -> 10)));
        BLOCKS.register("station_glass", () -> new TransparentBlock(open(MapColor.NONE).sound(SoundType.GLASS)));
        BLOCKS.register("station_truss", () -> new TransparentBlock(open(MapColor.DEEPSLATE)));
        BLOCKS.register("station_grate", () -> new TransparentBlock(open(MapColor.DEEPSLATE)));
        BLOCKS.register("station_field", () -> new Field(open(MapColor.NONE).sound(SoundType.GLASS).dynamicShape().forceSolidOff()));
        BLOCKS.register("station_railing", () -> new Railing(open(MapColor.GOLD)));
    }

    private static void plain(String id, MapColor colour, int light) {
        BLOCKS.register("station_" + id, () -> new Block(shell(colour).lightLevel(s -> light)));
    }

    private static BlockBehaviour.Properties shell(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable().pushReaction(PushReaction.BLOCK)
                .isValidSpawn((s, l, p, t) -> false);
    }

    private static BlockBehaviour.Properties open(MapColor colour) {
        return shell(colour).noOcclusion().isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false).isRedstoneConductor((s, l, p) -> false);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    /** A dark floor with a line of light along it. */
    private static final class Lines extends Block {
        static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

        Lines(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(AXIS);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis());
        }
    }

    /** A wall with a line of light along it, or up it. */
    private static final class Strip extends Block {
        static final BooleanProperty UPRIGHT = BooleanProperty.create("upright");

        Strip(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(UPRIGHT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(UPRIGHT);
        }
    }

    /**
     * What holds a station's air in. Each of its sides that is set has the air on it: whoever is on that side, a player, a companion or a
     * thing dropped, is held back, and from the other side everyone comes in. Ships, shots and looks go through both ways.
     */
    private static final class Field extends Block {
        static final BooleanProperty SEEN = BooleanProperty.create("seen");
        private static final double GIVE = 1e-4;

        Field(Properties p) {
            super(p);
            BlockState s = defaultBlockState().setValue(SEEN, false);
            for (BooleanProperty side : PipeBlock.PROPERTY_BY_DIRECTION.values()) s = s.setValue(side, false);
            registerDefaultState(s);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(SEEN);
            PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(b::add);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos at, CollisionContext c) {
            return Shapes.empty();
        }

        @Override
        protected VoxelShape getVisualShape(BlockState s, BlockGetter l, BlockPos at, CollisionContext c) {
            return Shapes.empty();
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos at, CollisionContext c) {
            if (!(c instanceof EntityCollisionContext e) || !holds(e.getEntity())) return Shapes.empty();
            AABB b = e.getEntity().getBoundingBox();
            for (Direction side : Direction.values()) {
                if (!s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
                boolean in = switch (side) {
                    case EAST -> b.minX >= at.getX() + 1 - GIVE;
                    case WEST -> b.maxX <= at.getX() + GIVE;
                    case UP -> b.minY >= at.getY() + 1 - GIVE;
                    case DOWN -> b.maxY <= at.getY() + GIVE;
                    case SOUTH -> b.minZ >= at.getZ() + 1 - GIVE;
                    case NORTH -> b.maxZ <= at.getZ() + GIVE;
                };
                if (in) return Shapes.block();
            }
            return Shapes.empty();
        }

        private static boolean holds(@javax.annotation.Nullable Entity e) {
            return e instanceof Player p && !p.isSpectator() || e instanceof ItemEntity || e instanceof CreatureEntity c && c.isTame();
        }

        @Override
        protected RenderShape getRenderShape(BlockState s) {
            return s.getValue(SEEN) ? RenderShape.MODEL : RenderShape.INVISIBLE;
        }

        @Override
        protected float getShadeBrightness(BlockState s, BlockGetter l, BlockPos at) {
            return 1;
        }

        @Override
        protected boolean propagatesSkylightDown(BlockState s, BlockGetter l, BlockPos at) {
            return true;
        }
    }

    private static final class Railing extends IronBarsBlock {
        Railing(Properties p) {
            super(p);
        }
    }
}
