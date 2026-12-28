package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.ship.AddOn;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The blocks of a ship's add-ons ({@link AddOn}). They are looked for when a room first asks, and again after any is put up or taken down. */
public final class AddOns {
    private AddOns() {}

    public static final Map<AddOn, DeferredBlock<AddOnBlock>> BLOCKS = Arrays.stream(AddOn.values()).collect(Collectors.toUnmodifiableMap(a -> a, a -> Voyage.BLOCKS.register(a.id, () -> new AddOnBlock(a))));
    public static final Map<AddOn, DeferredItem<BlockItem>> ITEMS = Arrays.stream(AddOn.values()).collect(Collectors.toUnmodifiableMap(a -> a, a -> Voyage.ITEMS.register(a.id, () -> new AddOnItem(a))));

    static void register() {
        // Loads this class, so the blocks and their items are registered with the rest.
    }

    /** What stands in each plot's rooms, looked for once and again after any add-on is put up or taken down. */
    private static final ServerScoped<Map<Integer, Set<AddOn>>> seen = ServerScoped.of(HashMap::new); // memory-only: read from the blocks

    /** What stands in the rooms of the ship with this plot. */
    static Set<AddOn> in(MinecraftServer server, int plot) {
        if (plot <= 0) return Set.of();
        Set<AddOn> was = seen.get().get(plot);
        if (was != null) return was;
        ServerLevel level = Interiors.level(server);
        Set<AddOn> out = EnumSet.noneOf(AddOn.class);
        for (Rooms.Spot s : Interiors.free(server, plot)) if (level.getBlockState(Interiors.place(plot, s)).getBlock() instanceof AddOnBlock b) out.add(b.what);
        seen.get().put(plot, out);
        return out;
    }

    /** Whether an add-on helps this ship: it stands aboard, and the room it is for works. */
    public static boolean has(ShipEntity ship, AddOn what) {
        return ship.owner() != null && ship.stats().has(what.room) && ShipTools.record(ship).filter(r -> has(ship.getServer(), r, what)).isPresent();
    }

    static boolean has(MinecraftServer server, ShipRecord r, AddOn what) {
        return r.stats().has(what.room) && in(server, r.plot()).contains(what);
    }

    public static boolean forTestsHas(ShipEntity ship, AddOn what) {
        return has(ship, what);
    }

    /** An add-on in the hand says what it does, as it does when looked at. */
    private static final class AddOnItem extends BlockItem {
        private final AddOn what;

        AddOnItem(AddOn what) {
            super(BLOCKS.get(what).get(), new Item.Properties());
            this.what = what;
        }

        @Override
        public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("primordia.ui.voyage.look.addon." + what.id).withStyle(ChatFormatting.GRAY));
        }
    }

    public static final class AddOnBlock extends HorizontalDirectionalBlock {
        public final AddOn what;
        private final Map<Direction, VoxelShape> shapes;

        AddOnBlock(AddOn what) {
            super(properties(what));
            this.what = what;
            // As it faces north: from, to and how high.
            int[] n = switch (what) {
                case SPICE_RACK -> new int[]{1, 4, 15, 12, 15};
                case COLD_BOX -> new int[]{1, 2, 15, 14, 14};
                case STOCK_POT -> new int[]{2, 2, 14, 14, 12};
                case MENDER -> new int[]{2, 3, 14, 14, 11};
                case PARTS_BIN -> new int[]{1, 3, 15, 12, 15};
                case WELDING_ARM -> new int[]{2, 1, 14, 15, 15};
                case COOLANT_TANK -> new int[]{2, 2, 14, 15, 15};
                case FUSE_BOX -> new int[]{2, 3, 14, 13, 15};
                case FLYWHEEL -> new int[]{1, 3, 15, 14, 15};
                case HEALING_LAMP -> new int[]{2, 1, 14, 14, 15};
                case HERB_CABINET -> new int[]{1, 5, 15, 13, 15};
                case TIDE_CRADLE -> new int[]{1, 1, 15, 15, 7};
                case RECORDER -> new int[]{1, 3, 15, 13, 14};
                case SAMPLE_FRIDGE -> new int[]{2, 3, 14, 13, 15};
                case STUDY_LENS -> new int[]{1, 4, 14, 14, 15};
                case WATCH_BELL -> new int[]{1, 4, 15, 12, 15};
                case STAR_GLASS -> new int[]{1, 4, 15, 13, 15};
                case PRICE_RADIO -> new int[]{1, 4, 15, 13, 12};
                case AIMING_SCOPE -> new int[]{2, 5, 14, 13, 15};
                case RANGE_FINDER -> new int[]{1, 5, 15, 13, 15};
                case SHELL_HOIST -> new int[]{1, 3, 15, 13, 16};
            };
            shapes = Map.of(Direction.NORTH, box(n[0], 0, n[1], n[2], n[4], n[3]), Direction.SOUTH, box(16 - n[2], 0, 16 - n[3], 16 - n[0], n[4], 16 - n[1]),
                    Direction.EAST, box(16 - n[3], 0, n[0], 16 - n[1], n[4], n[2]), Direction.WEST, box(n[1], 0, 16 - n[2], n[3], n[4], 16 - n[0]));
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        private static Properties properties(AddOn what) {
            Properties p = BlockBehaviour.Properties.of().strength(2, 6).noOcclusion();
            return switch (what) {
                case SPICE_RACK -> p.mapColor(MapColor.WOOD).sound(SoundType.WOOD);
                case COLD_BOX -> p.mapColor(MapColor.ICE).sound(SoundType.METAL);
                case STOCK_POT -> p.mapColor(MapColor.COLOR_ORANGE).sound(SoundType.COPPER);
                case MENDER, PARTS_BIN, FUSE_BOX, FLYWHEEL, HERB_CABINET -> p.mapColor(MapColor.METAL).sound(SoundType.METAL);
                case WELDING_ARM -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).lightLevel(s -> 5);
                case COOLANT_TANK, TIDE_CRADLE -> p.mapColor(MapColor.ICE).sound(SoundType.GLASS).lightLevel(s -> 7);
                case RECORDER, PRICE_RADIO -> p.mapColor(MapColor.WOOD).sound(SoundType.WOOD).lightLevel(s -> 5);
                case SAMPLE_FRIDGE -> p.mapColor(MapColor.QUARTZ).sound(SoundType.METAL).lightLevel(s -> 7);
                case STUDY_LENS, WATCH_BELL, STAR_GLASS -> p.mapColor(MapColor.GOLD).sound(SoundType.COPPER).lightLevel(s -> 5);
                case AIMING_SCOPE, RANGE_FINDER, SHELL_HOIST -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).lightLevel(s -> 6);
                case HEALING_LAMP -> p.mapColor(MapColor.QUARTZ).sound(SoundType.LANTERN).lightLevel(s -> 12);
            };
        }

        @Override
        protected void onPlace(BlockState s, Level level, BlockPos at, BlockState was, boolean moved) {
            super.onPlace(s, level, at, was, moved);
            if (!level.isClientSide()) seen.get().clear();
        }

        @Override
        protected void onRemove(BlockState s, Level level, BlockPos at, BlockState now, boolean moved) {
            super.onRemove(s, level, at, now, moved);
            if (!level.isClientSide()) seen.get().clear();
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
            return shapes.get(s.getValue(FACING));
        }
    }
}
