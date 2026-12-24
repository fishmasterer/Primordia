package dev.primordia.neoforge.civ;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Optional;

/**
 * The Hall Desk (Town Hall design, step 4): once the ground floor of the Hall building stands, the citizens set a desk in
 * its west room, and using it opens the same Hall screen as the bell in the square. A player anywhere inside the
 * building counts as being at the Hall, so every tab works from there. The desk keeps nothing: it finds its town by
 * where it stands, and a broken desk is set again on the citizens' next pass.
 */
public final class HallDesk {
    private HallDesk() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<DeskBlock> HALL_DESK = BLOCKS.register("hall_desk",
            () -> new DeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f, 3f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> HALL_DESK_ITEM = ITEMS.register("hall_desk",
            () -> new BlockItem(HALL_DESK.get(), new Item.Properties()));

    /** Where the citizens set the desk, from the bell: in the west room, beside the archive's lectern. */
    public static final int DESK_X = CityGrid.HALL_X0 + 5, DESK_Z = CityGrid.HALL_Z0 + 4;
    /** How far above the bell's floor a player still stands inside the Hall: three storeys and the roof. */
    static final int INSIDE_UP = 17, INSIDE_DOWN = 2;
    /** How much of the ground floor must stand before the desk goes in. */
    static final double GROUND_FLOOR = 0.9;

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(HALL_DESK_ITEM.get());
        });
    }

    /** Where the desk stands for the Hall (bell) at {@code hall}. */
    public static BlockPos deskAt(BlockPos hall) {
        return hall.offset(DESK_X, 0, DESK_Z);
    }

    /** Whether {@code at} is inside the Hall building of the bell at {@code hall}. */
    public static boolean inside(BlockPos hall, double x, double y, double z) {
        double dx = x - hall.getX(), dy = y - hall.getY(), dz = z - hall.getZ();
        return dx >= CityGrid.HALL_X0 && dx < CityGrid.HALL_X1 + 1 && dz >= CityGrid.HALL_Z0 && dz < CityGrid.HALL_Z1 + 1
                && dy >= -INSIDE_DOWN && dy <= INSIDE_UP;
    }

    /** Whether the player stands inside the Hall building of the bell at {@code hall}. */
    public static boolean inside(ServerPlayer p, BlockPos hall) {
        return inside(hall, p.getX(), p.getY(), p.getZ());
    }

    /** The town whose Hall building holds {@code pos}, if any. */
    static Optional<Town> townAt(MinecraftServer server, Level level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        for (Town t : TownSavedData.get(server).all())
            if (t.hall().dim().equals(dim) && inside(Towns.hallOf(t), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)) return Optional.of(t);
        return Optional.empty();
    }

    /**
     * Sets the desk once the Hall's ground floor stands, and tells the leader the first time. Called from the citizens'
     * pass over the Hall with how much of the ground floor stands. Returns whether a desk went in.
     * A desk set again after it was broken tells nobody.
     */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<java.util.UUID>> TOLD =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashSet::new); // memory-only: towns whose leader heard of the desk this run

    static boolean set(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, double groundFloor) {
        if (groundFloor < GROUND_FLOOR) return false;
        BlockPos at = deskAt(hall);
        if (!level.isLoaded(at)) return false;
        BlockState have = level.getBlockState(at);
        if (have.is(HALL_DESK.get()) || !have.canBeReplaced() || !level.getEntities((net.minecraft.world.entity.Entity) null,
                new net.minecraft.world.phys.AABB(at)).isEmpty()) return false;
        level.setBlock(at, HALL_DESK.get().defaultBlockState().setValue(DeskBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
        if (TOLD.get().add(town.id())) {
            ServerPlayer leader = server.getPlayerList().getPlayer(town.leader());
            if (leader != null) Notify.news(leader, Notify.Tone.NEWS, "civ.hall_desk.set", town.name());
        }
        return true;
    }

    /** Using the desk: the town's members get the Hall screen, others the visit, as at the bell. */
    static void use(ServerPlayer p, BlockPos pos) {
        Optional<Town> town = townAt(p.server, p.level(), pos);
        Optional<TownHallBlockEntity> hall = town.flatMap(t -> Optional.ofNullable(Towns.levelOf(p.server, t)))
                .map(l -> l.getBlockEntity(Towns.hallOf(town.get())))
                .filter(TownHallBlockEntity.class::isInstance).map(TownHallBlockEntity.class::cast);
        if (hall.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.hall_desk.no_town");
            return;
        }
        Towns.use(p, hall.get());
    }

    public static final class DeskBlock extends Block {
        public static final MapCodec<DeskBlock> CODEC = simpleCodec(DeskBlock::new);
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 12, 0, 16, 15, 16), Block.box(1, 0, 1, 4, 12, 4),
                Block.box(12, 0, 1, 15, 12, 4), Block.box(1, 0, 12, 4, 12, 15), Block.box(12, 0, 12, 15, 12, 15));

        public DeskBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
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
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) use(p, pos);
            return InteractionResult.SUCCESS;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.hall_desk.tip").withStyle(ChatFormatting.GRAY));
        }
    }
}
