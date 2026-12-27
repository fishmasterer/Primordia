package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The blocks of a ship's add-ons ({@link AddOn}). They are looked for when a room is used, so nothing has to be told when one is put up. */
public final class AddOns {
    private AddOns() {}

    public static final Map<AddOn, DeferredBlock<AddOnBlock>> BLOCKS = Arrays.stream(AddOn.values()).collect(Collectors.toUnmodifiableMap(a -> a, a -> Voyage.BLOCKS.register(a.id, () -> new AddOnBlock(a))));
    public static final Map<AddOn, DeferredItem<BlockItem>> ITEMS = Arrays.stream(AddOn.values()).collect(Collectors.toUnmodifiableMap(a -> a, a -> Voyage.ITEMS.register(a.id, () -> new BlockItem(BLOCKS.get(a).get(), new Item.Properties()))));

    static void register() {
        // Loads this class, so the blocks and their items are registered with the rest.
    }

    /** What stands in the rooms of the ship with this plot. */
    static Set<AddOn> in(MinecraftServer server, int plot) {
        ServerLevel level = Interiors.level(server);
        Set<AddOn> out = EnumSet.noneOf(AddOn.class);
        for (Rooms.Spot s : Interiors.free(server, plot)) if (level.getBlockState(Interiors.place(plot, s)).getBlock() instanceof AddOnBlock b) out.add(b.what);
        return out;
    }

    public static final class AddOnBlock extends HorizontalDirectionalBlock {
        public final AddOn what;
        private final VoxelShape across, along;

        AddOnBlock(AddOn what) {
            super(properties(what));
            this.what = what;
            // As it faces north or south, and east or west.
            across = switch (what) {
                case SPICE_RACK -> box(1, 0, 4, 15, 15, 12);
                case COLD_BOX -> box(1, 0, 2, 15, 14, 14);
                case STOCK_POT -> box(2, 0, 2, 14, 12, 14);
            };
            along = what == AddOn.SPICE_RACK ? box(4, 0, 1, 12, 15, 15) : what == AddOn.COLD_BOX ? box(2, 0, 1, 14, 14, 15) : across;
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        private static Properties properties(AddOn what) {
            Properties p = BlockBehaviour.Properties.of().strength(2, 6).noOcclusion();
            return switch (what) {
                case SPICE_RACK -> p.mapColor(MapColor.WOOD).sound(SoundType.WOOD);
                case COLD_BOX -> p.mapColor(MapColor.ICE).sound(SoundType.METAL);
                case STOCK_POT -> p.mapColor(MapColor.COLOR_ORANGE).sound(SoundType.COPPER);
            };
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos at, CollisionContext who) {
            return s.getValue(FACING).getAxis() == Direction.Axis.Z ? across : along;
        }
    }
}
