package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.TownFounding;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * The Town Hall (Civilization stage entry). Crafted from iron, a bell and a banner. It goes down unfounded after the
 * checks in {@link TownFounding#placeRefusal}; its placer uses it to open "Found a town", which founds the town and
 * marks the block founded. Afterwards using it shows the town's summary; the full Town Hall screen (stockpile, level,
 * "ring the bell") comes with the Town Chest.
 */
public class TownHallBlock extends BaseEntityBlock {
    public static final MapCodec<TownHallBlock> CODEC = simpleCodec(TownHallBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FOUNDED = BooleanProperty.create("founded");

    public TownHallBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(FOUNDED, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, FOUNDED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TownHallBlockEntity(pos, state);
    }

    /** The founding checks run on the server; a refusal is one line and nothing is placed. Rough ground is warned of once ({@link TownSites}). */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (ctx.getPlayer() instanceof ServerPlayer p && ctx.getLevel() instanceof ServerLevel level) {
            Optional<TownFounding.Refusal> r = Towns.placeRefusal(p, level, ctx.getClickedPos());
            if (r.isPresent()) {
                dev.primordia.neoforge.util.Notify.bar(p, Towns.refusal(r.get()));
                dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
                return null;
            }
            if (!TownSites.accepted(p, level, ctx.getClickedPos(), Towns.ledBy(p).isPresent())) {
                dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!(placer instanceof ServerPlayer p) || !(level.getBlockEntity(pos) instanceof TownHallBlockEntity hall)) return;
        hall.setPlacer(p.getUUID());
        if (Towns.ledBy(p).isPresent()) {
            // A leader raising a new Hall moves the town's Hall here.
            Towns.moveHall(p, hall);
            return;
        }
        Notify.news(p, Notify.Tone.NEWS, "civ.town_hall_block.use_town_hall_when");
    }

    /** Only the town's leader may break a founded Hall; the town itself is kept. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (state.getValue(FOUNDED) && player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof TownHallBlockEntity h
                && h.town().isPresent() && Towns.ledBy(p).map(t -> !t.id().equals(h.town().get())).orElse(true)) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }

    /**
     * In the world, beside the Hall's screen (feel audit, finding 2): using a founded Hall with the next level's item
     * (logs, then copper, iron, redstone, diamonds) raises the town, as the Level page's bell does; with paper it hands
     * the leader or a steward a Town Blueprint, as the town's sheet does. Anything else opens the screen as before.
     */
    private static net.minecraft.world.ItemInteractionResult runByHand(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player) {
        if (!state.getValue(FOUNDED) || stack.isEmpty() || !(level.getBlockEntity(pos) instanceof TownHallBlockEntity hall) || hall.town().isEmpty())
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(player instanceof ServerPlayer p)) return net.minecraft.world.ItemInteractionResult.SUCCESS;
        if (stack.is(net.minecraft.world.item.Items.PAPER)) {
            Towns.action(p, pos, dev.primordia.neoforge.network.TownHallActionPayload.BLUEPRINT, "");
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        var town = TownSavedData.get(p.server).get(hall.town().get());
        var next = town.flatMap(t -> dev.primordia.core.civ.TownLevel.next(t.level()));
        if (next.isPresent() && Towns.matcher(next.get().item()).test(stack)) {
            // Only someone who may build for this town rings it; anyone else, or a ring that falls short, gets the screen as before.
            boolean mayRing = Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).filter(t -> t.id().equals(hall.town().get())).isPresent();
            if (!mayRing || !Towns.ring(p, hall)) Towns.use(p, hall);
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                              net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (stack.is(net.minecraft.world.item.Items.FILLED_MAP) && player instanceof ServerPlayer mp && level.getBlockEntity(pos) instanceof TownHallBlockEntity mh
                && mh.town().isPresent() && isMember(mp, mh.town().get())) {
            // A map used on your Town Hall marks it and the rival cities you have met (second vanilla audit, finding 13).
            var t = TownSavedData.get(mp.server).get(mh.town().get()).orElse(null);
            if (t == null) return net.minecraft.world.ItemInteractionResult.SUCCESS;
            var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(mp.server);
            java.util.List<BlockPos> cities = new java.util.ArrayList<>();
            for (java.util.UUID id : data.atlas(t.id()))
                data.get(id).filter(c -> c.met() && c.dim().equals(level.dimension().location().toString())).ifPresent(c -> cities.add(new BlockPos(c.x(), c.y(), c.z())));
            dev.primordia.neoforge.vanilla.VanillaGameplay.markMap(stack, "primordia_town", pos, TownLooks.now(mp.server, t).colour(), java.util.List.of(), cities);
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
            return net.minecraft.world.ItemInteractionResult.SUCCESS;
        }
        if (!(stack.getItem() instanceof net.minecraft.world.item.BannerItem)) return runByHand(stack, state, level, pos, player);
        if (level.isClientSide) return net.minecraft.world.ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer p && dev.primordia.neoforge.vanilla.TownTies.banner(p, stack)
                ? net.minecraft.world.ItemInteractionResult.SUCCESS : net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    private static boolean isMember(ServerPlayer p, java.util.UUID town) {
        return TownSavedData.get(p.server).get(town).map(t -> dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t).contains(p.getUUID())).orElse(false);
    }

    /** A comparator beside the Hall reads the town's mood (second vanilla audit, finding 11). */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getServer() == null || !(level.getBlockEntity(pos) instanceof TownHallBlockEntity hall) || hall.town().isEmpty()) return 0;
        return dev.primordia.neoforge.vanilla.TownTies.hallSignal(level.getServer(), hall.town().get());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof TownHallBlockEntity hall) Towns.use(p, hall);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx,
                                java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.primordia.town_hall.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
