package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.component.DataComponents;
import com.mojang.serialization.MapCodec;
import javax.annotation.Nullable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;

import java.util.Optional;

/**
 * Your home. The first right-click hatches you: you become your creature. After that, right-clicking it opens
 * the editor for your own body. Either way it becomes your respawn point, like a bed you can use by day.
 */
public class NestBlock extends BaseEntityBlock implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
    public static final MapCodec<NestBlock> CODEC = simpleCodec(NestBlock::new);

    /** How close to a Nest you must be to save edits to your body. */
    public static final int EDIT_RANGE = 6;

    /** A facing only so the Nest can be slept in (vanilla's wake-up code reads a bed's facing). */
    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

    /**
     * A Totem stands on this Nest: it has grown into the Totem's carved foot, so the camp reads as one pole rather
     * than a pole stacked on a bowl (tribe playtest, Dec 2026). Kept in step with the block above.
     */
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty CAMP =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("camp");

    /** The Nest's level, for its looks and the size of its ground: kept in step by the Nest itself. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty LEVEL =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("level", 1, dev.primordia.core.nest.NestLevels.MAX);

    /** What a Nest is grown of: straw on land, coral on the seabed, stone and fungus in the rock. */
    public enum Look implements net.minecraft.util.StringRepresentable {
        LAND, REEF, DEN;

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }

        public static Look of(dev.primordia.core.dwell.Dwelling place) {
            return switch (place) {
                case WATER -> REEF;
                case UNDERGROUND -> DEN;
                case LAND, AIR -> LAND;
            };
        }
    }

    /** The layer it stands in, only to be looked at: the Nest reads its place from the blocks round it and keeps this in step. */
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Look> LOOK =
            net.minecraft.world.level.block.state.properties.EnumProperty.create("look", Look.class);
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty WATERLOGGED =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

    public NestBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH).setValue(CAMP, false).setValue(LEVEL, 1)
                .setValue(LOOK, Look.LAND).setValue(WATERLOGGED, false));
    }

    @Override
    protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, CAMP, LEVEL, LOOK, WATERLOGGED);
    }

    /** True if a founded (carved) Totem stands right above {@code pos}: the Nest is its tribe's camp. */
    public static boolean foundedTotemAbove(BlockGetter level, BlockPos pos) {
        return totemAbove(level, pos) && level.getBlockState(pos.above()).getValue(dev.primordia.neoforge.tribe.TotemBlock.CARVED);
    }

    /** True if a Totem's lower half stands right above {@code pos}. */
    public static boolean totemAbove(BlockGetter level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.getBlock() instanceof dev.primordia.neoforge.tribe.TotemBlock
                && above.getValue(dev.primordia.neoforge.tribe.TotemBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.core.Direction dir, BlockState neighbour,
                                     net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER, net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
        if (dir == net.minecraft.core.Direction.UP) state = state.setValue(CAMP, totemAbove(level, pos));
        return super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    /** The woven bowl: a full block wide, 6 px tall, so the model and the outline you click agree. */
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);
    /** The Totem's foot: the woven ring round a carved stump, as tall as a block so the pole stands on it. */
    private static final VoxelShape CAMP_SHAPE = net.minecraft.world.phys.shapes.Shapes.or(Block.box(0.5, 0, 0.5, 15.5, 5, 15.5), Block.box(2, 0, 2, 14, 16, 14));

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(CAMP) ? CAMP_SHAPE : SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NestBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Primordia.NEST_ENTITY.get(), NestBlockEntity::serverTick);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof NestBlockEntity nest) {
            nest.leaving();
            nest.dropHerd();
            nest.dropFood(); // the store spills as bread (0.16.4), like a chest's contents when broken
            if (level instanceof ServerLevel sl) {
                dev.primordia.neoforge.nest.NestLedger.forget(sl, pos);
                Nests.nestBroken(sl, pos, nest.owner());
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    /** The Nest that drops keeps its level ({@link MovedNest}). */
    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
        var drops = super.getDrops(state, params);
        if (params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof NestBlockEntity nest) {
            if (!nest.isRemoved()) nest.leaving(); // some ways of breaking it ask for the drops first
            for (ItemStack s : drops) if (s.is(asItem())) MovedNest.mark(s, nest);
        }
        return drops;
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx, java.util.List<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, ctx, lines, flag);
        MovedNest moved = MovedNest.of(stack);
        if (moved == null) return;
        lines.add(Component.translatable("primordia.ui.nest.level.heading", moved.level()).withStyle(ChatFormatting.GREEN));
        lines.add(Component.translatable("primordia.ui.nest.moved.owner", moved.name()).withStyle(ChatFormatting.GRAY));
    }

    /** Your own Nests stand at least 32 blocks apart, and you own one plus one per evolution level. */
    @Nullable
    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
        if (ctx.getPlayer() instanceof ServerPlayer p && MovedNest.of(ctx.getItemInHand()) instanceof MovedNest moved && !moved.owner().equals(p.getUUID())) {
            Notify.bar(p, Notify.Tone.DANGER, "nest.moved.not_yours", moved.name());
            resyncHeld(p);
            return null;
        }
        if (ctx.getPlayer() instanceof ServerPlayer p && ctx.getLevel() instanceof ServerLevel level && refused(p, level, ctx.getClickedPos())) {
            resyncHeld(p);
            return null;
        }
        return defaultBlockState().setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == net.minecraft.world.level.material.Fluids.WATER);
    }

    /**
     * A placement the server refused: the client already took the item from its hand (it places first and asks after),
     * so the stack would look empty until the slot is touched (Dec 2026 playtest). Send the inventory again.
     */
    public static void resyncHeld(ServerPlayer p) {
        p.inventoryMenu.sendAllDataToRemote();
        if (p.containerMenu != p.inventoryMenu) p.containerMenu.sendAllDataToRemote();
    }

    private static boolean refused(ServerPlayer p, ServerLevel level, BlockPos pos) {
        String no = dev.primordia.neoforge.nest.NestLedger.placeRefusal(p, level, pos);
        if (no.isEmpty()) return false;
        int evo = dev.primordia.neoforge.data.Evolution.get(p).level();
        Notify.bar(p, Notify.Tone.DANGER, no, switch (no) {
            case "entity.nest_block.too_many" -> dev.primordia.core.nest.NestLevels.maxNests(evo);
            case "entity.nest_block.near_monument" -> dev.primordia.core.nest.NestPlace.MONUMENT;
            default -> dev.primordia.core.nest.NestLevels.MIN_SPACING;
        });
        return true;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof NestBlockEntity nest) {
            claim(sp, nest);
            if (MovedNest.of(stack) instanceof MovedNest moved) moved.settle(sp, nest);
        }
    }

    /**
     * Placing or claiming a Nest makes it where you respawn. It becomes your home only if you have none; after that
     * you choose your home with "Make this my home" on the Nest screen (Nest levels design, step 2).
     */
    private static void claim(ServerPlayer sp, NestBlockEntity nest) {
        nest.claim(sp);
        if (!Nests.hasHome(sp)) Nests.setHome(sp, nest);
        // Said now, while moving is cheap: a tribe can't be founded here.
        dev.primordia.neoforge.civ.rival.EarlyCities.tooNear(sp.serverLevel(), nest.getBlockPos()).ifPresent(c ->
                dev.primordia.neoforge.util.Notify.event(sp, "nest", "nest.near_village", c.name(), dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(sp.server)));
        // A Spawnling comes back in its pool; its respawn is set when it hatches.
        if (!dev.primordia.neoforge.stage.Stages.isSpawnling(sp)) Nests.respawnAt(sp, nest.getBlockPos());
    }

    /** Right-click with food: store it, so the Nest can feed you and heal your pack nearby. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        // The Nest is the Totem's foot now: everything it did is done from the Totem (its screen has the Nest tabs).
        if (state.getValue(CAMP) && foundedTotemAbove(level, pos))
            return level.getBlockState(pos.above()).useItemOn(stack, level, player, hand, hit.withPosition(pos.above()));
        // Holding the Totem: place it on the Nest (step 4) rather than opening the Nest screen.
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof dev.primordia.neoforge.tribe.TotemBlock)
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        // The Outpost Kit makes this Nest a colony; its own checks say why not.
        if (stack.is(dev.primordia.neoforge.voyage.Outposts.KIT.get())) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        var food = stack.get(DataComponents.FOOD);
        if (food == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof NestBlockEntity nest)) return ItemInteractionResult.SUCCESS;
        if (!nest.mayUse(sp)) {
            Notify.bar(sp, Notify.Tone.DANGER, "entity.nest_block.this_nest", nest.ownerName());
            return ItemInteractionResult.CONSUME;
        }
        if (nest.addFood(food.nutrition()) == 0) {
            sp.displayClientMessage(Notify.text("entity.nest_block.nest_food_store_full"), true);
            return ItemInteractionResult.CONSUME;
        }
        stack.consume(1, sp);
        dev.primordia.neoforge.progress.DailyInstincts.record(sp, dev.primordia.core.progress.Instincts.Kind.FEED_NEST);
        level.playSound(null, pos, PrimordiaSounds.EAT.get(), SoundSource.BLOCKS, 0.6f, 1.2f);
        sp.displayClientMessage(Notify.text("entity.nest_block.nest_food", nest.food(), NestBlockEntity.FOOD_CAPACITY), true);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(CAMP) && foundedTotemAbove(level, pos))
            return level.getBlockState(pos.above()).useWithoutItem(level, player, hit.withPosition(pos.above()));
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof NestBlockEntity nest)) return InteractionResult.PASS;
        if (!nest.mayUse(sp)) {
            Notify.bar(sp, Notify.Tone.DANGER, "entity.nest_block.this_nest", nest.ownerName());
            return InteractionResult.CONSUME;
        }
        if (nest.owner() == null) {
            if (refused(sp, server, pos)) return InteractionResult.CONSUME;
            claim(sp, nest);
        }
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(sp)) {
            sp.displayClientMessage(Notify.text("entity.nest_block.re_too_small_use"), true);
            return InteractionResult.CONSUME;
        }
        // Sneak: see the Nest at a glance.
        if (sp.isShiftKeyDown()) {
            sp.displayClientMessage(Notify.text("entity.nest_block.nest_food_waiting_living", nest.ownerName(), nest.food(), NestBlockEntity.FOOD_CAPACITY,
                    dev.primordia.neoforge.nest.CreatureStorage.get(sp.server).size(sp.getUUID()), dev.primordia.neoforge.nest.CreatureStorage.CAPACITY,
                    nest.residentCount(), nest.residentCapacity()), true);
            return InteractionResult.CONSUME;
        }
        if (!Forms.isEvolved(sp)) {
            // First use: choose to begin in the sea (the Tide Pool) or on land. Clients without the screen start on land.
            String blocked = dev.primordia.neoforge.tidepool.TidePool.seaBlocked(server, pos);
            if (!dev.primordia.neoforge.network.Net.send(sp, new dev.primordia.neoforge.network.OpenHatchChoicePayload(pos, blocked.isEmpty(), blocked,
                    dev.primordia.neoforge.moment.Watching.habit(sp).map(dev.primordia.core.start.Habit::id).orElse(""))))
                hatchOnLand(sp, pos);
            return InteractionResult.CONSUME;
        }
        dev.primordia.neoforge.moment.LeftThings.giveBack(sp, pos);
        Nests.respawnAt(sp, pos);
        if (!openScreen(sp, nest)) {
            Primordia.openSelfEditor(sp); // clients without the screen's channel go straight to the editor
        }
        return InteractionResult.CONSUME;
    }

    /** A creature may leave storage if the pack has room, or the caller's tribe does (it joins the tribe then). */
    static boolean canCallOut(ServerPlayer sp) {
        return CreatureEntity.packSize(sp) < CreatureEntity.packLimit(sp) || dev.primordia.neoforge.tribe.Tribes.hasRoom(sp);
    }

    /**
     * Calls the newest stored creature out beside this Nest. A chief's joins their tribe while it has room, so it
     * shows on the Totem's members list (tribe playtest, Dec 2026); otherwise it joins the pack.
     */
    static void callOut(ServerPlayer sp, NestBlockEntity nest) {
        java.util.UUID newest = dev.primordia.neoforge.nest.CreatureStorage.get(sp.server).newest(sp.getUUID());
        if (newest == null) return;
        CreatureEntity c = dev.primordia.neoforge.nest.CreatureStorage.release(sp, newest, sp.serverLevel(), nest.getBlockPos());
        if (c == null) return;
        if (dev.primordia.neoforge.tribe.Tribes.adopt(sp, c))
            sp.displayClientMessage(Notify.text("entity.nest_block.leaves_nest_joins_tribe", c.getName().getString()), true);
        else sp.displayClientMessage(Notify.text("entity.nest_block.leaves_nest_joins_pack", c.getName().getString()), true);
    }

    /** Sends the Nest screen with what this Nest holds. False if the client can't show it. */
    public static boolean openScreen(ServerPlayer sp, NestBlockEntity nest) {
        MovedNest.rise(sp, nest); // its owner evolved, or raised their home, since it was moved
        return dev.primordia.neoforge.network.Net.send(sp, new dev.primordia.neoforge.network.OpenNestPayload(nest.getBlockPos(),
                nest.ownerName(), nest.food(), NestBlockEntity.FOOD_CAPACITY,
                dev.primordia.neoforge.nest.CreatureStorage.get(sp.server).size(sp.getUUID()), nest.residentCount(),
                dev.primordia.neoforge.nest.CreatureMoves.nestCapacity(sp, nest),
                CreatureEntity.packSize(sp), CreatureEntity.packLimit(sp), dev.primordia.neoforge.tidepool.TidePool.newGenerationBlocked(sp, nest),
                nest.nestLevel(), nest.radius(), Nests.isHome(sp, nest), nest.isOwner(sp),
                dev.primordia.neoforge.nest.NestUpgrades.refusal(sp, nest),
                nest.nestLevel() >= dev.primordia.core.nest.NestLevels.MAX ? 0 : dev.primordia.core.nest.NestLevels.dna(nest.nestLevel() + 1),
                dev.primordia.neoforge.nest.NestUpgrades.costLines(sp, nest),
                dev.primordia.neoforge.data.Evolution.get(sp).level(), dev.primordia.neoforge.data.Evolution.get(sp).dna(),
                dev.primordia.neoforge.nest.CreatureMoves.nestRows(sp, nest), campTab(sp, nest),
                nest.isOwner(sp) ? nest.yard().morningLines() : java.util.List.of(),
                dev.primordia.neoforge.nest.NestCare.home(sp, nest)));
    }

    /** True if the Nest screen shows the Totem's style and a Tribe tab: a founded Totem stands on it and the player lives in its tribe. */
    static boolean campTab(ServerPlayer sp, NestBlockEntity nest) {
        return foundedTotemAbove(sp.level(), nest.getBlockPos())
                && sp.level().getBlockEntity(nest.getBlockPos().above()) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity t
                && dev.primordia.neoforge.tribe.TotemBlock.mayLive(sp, t);
    }

    /** An action from the Nest screen: evolve (open the editor), the Creatures tab, call a stored creature out, or start a new generation. */
    public static void action(ServerPlayer sp, BlockPos pos, int action) {
        if (sp.distanceToSqr(pos.getCenter()) > 8 * 8 && !dev.primordia.neoforge.civ.HallDoors.covers(sp, pos)) return;
        if (!(sp.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(sp)) return;
        // Going from Stores to another tab: that one is a container, and is closed first.
        if (sp.containerMenu instanceof dev.primordia.neoforge.nest.NestStoresMenu
                || sp.containerMenu != sp.inventoryMenu && sp.containerMenu.getClass() == net.minecraft.world.inventory.ChestMenu.class) sp.closeContainer();
        switch (action) {
            case dev.primordia.neoforge.network.NestActionPayload.EVOLVE -> Primordia.openSelfEditor(sp);
            case dev.primordia.neoforge.network.NestActionPayload.CALL_OUT -> {
                if (canCallOut(sp)) callOut(sp, nest);
                openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.CREATURES -> {
                if (!dev.primordia.neoforge.nest.CreatureMoves.open(sp, nest)) openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.NESTS -> {
                if (!dev.primordia.neoforge.nest.NestList.open(sp, nest)) openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.WORK -> {
                if (!dev.primordia.neoforge.nest.NestWorkTab.open(sp, nest)) openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.STORES -> {
                if (!dev.primordia.neoforge.nest.NestStoresMenu.open(sp, nest)) openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.BACK -> openScreen(sp, nest);
            case dev.primordia.neoforge.network.NestActionPayload.UPGRADE -> {
                String why = dev.primordia.neoforge.nest.NestUpgrades.upgrade(sp, nest);
                if (!why.isEmpty()) Notify.bar(sp, Notify.Tone.DANGER, "nest.upgrades.cant", net.minecraft.network.chat.Component.translatable("primordia.ui." + why));
                openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.MAKE_HOME -> {
                dev.primordia.neoforge.nest.NestUpgrades.makeHome(sp, nest);
                openScreen(sp, nest);
            }
            case dev.primordia.neoforge.network.NestActionPayload.SLEEP -> {
                if (sp.distanceToSqr(pos.getCenter()) <= 8 * 8) sleep(sp, pos); // not from the Town Hall's Nest tab
            }
            case dev.primordia.neoforge.network.NestActionPayload.TRIBE -> {
                if (sp.level().getBlockEntity(pos.above()) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity t
                        && dev.primordia.neoforge.tribe.TotemBlock.mayLive(sp, t)) dev.primordia.neoforge.tribe.Tribes.openScreen(sp, t);
            }
            case dev.primordia.neoforge.network.NestActionPayload.NEW_GENERATION -> {
                if (!dev.primordia.neoforge.tidepool.TidePool.startNewGeneration(sp, nest)) openScreen(sp, nest);
            }
            default -> { }
        }
    }

    /**
     * Sleep in your Nest like a bed (0.15.6): it skips the night by vanilla's rules (night or a storm, no monsters
     * close by) and keeps your respawn here. In Spore the nest is home: where you heal, save and come back.
     */
    public static void sleep(ServerPlayer sp, BlockPos pos) {
        if (!Forms.isEvolved(sp) || dev.primordia.neoforge.stage.Stages.isSpawnling(sp)) return;
        Nests.respawnAt(sp, pos);
        // Vanilla's bed checks read a bed's facing, which a Nest doesn't have, so the same rules are applied here.
        ServerLevel level = sp.serverLevel();
        if (!mayRest(sp, pos)) return;
        // At a camp the Nest is the Totem's foot: you sleep on a nest woven beside the pole (tribe playtest, Dec 2026).
        BlockPos bed = pos;
        if (totemAbove(level, pos)) {
            var spot = dev.primordia.neoforge.tribe.CampSleep.chiefSpot(level, pos);
            if (spot.isEmpty()) {
                Notify.bar(sp, Notify.Tone.NOTE, "entity.nest_block.no_room_to_sleep");
                return;
            }
            bed = spot.get();
        }
        // One sleeper per Nest, like a bed: a second player gets vanilla's "occupied" line.
        if (dev.primordia.neoforge.tribe.SleepingNestBlock.occupied(level, bed, sp)) {
            sp.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            return;
        }
        if (bed != pos) dev.primordia.neoforge.tribe.CampSleep.weave(level, bed, pos);
        // The woven nest fills the spot you'd get up on (the game can't respawn you inside it): get up beside it instead.
        if (bed.equals(sp.getRespawnPosition())) Nests.respawnAt(sp, pos);
        sp.startSleeping(bed);
        level.updateSleepingPlayerList();
    }

    /** Whether a player may lie down to sleep here by a bed's rules; one who may not is told why. */
    public static boolean mayRest(ServerPlayer sp, BlockPos pos) {
        ServerLevel level = sp.serverLevel();
        if (sp.isSleeping() || !sp.isAlive() || !level.dimensionType().natural()) return false;
        if (level.isDay() && !level.isThundering()) {
            sp.displayClientMessage(Component.translatable("block.minecraft.bed.no_sleep"), true);
            return false;
        }
        if (!sp.isCreative() && !level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class,
                new net.minecraft.world.phys.AABB(pos).inflate(8, 5, 8), m -> m.isPreventingPlayerRest(sp)).isEmpty()) {
            sp.displayClientMessage(Component.translatable("block.minecraft.bed.not_safe"), true);
            return false;
        }
        return true;
    }

    // A Nest works as a bed for sleeping, with no facing or occupied state of its own.
    @Override
    public boolean isBed(BlockState state, BlockGetter level, BlockPos pos, @Nullable LivingEntity sleeper) {
        return true;
    }

    @Override
    public net.minecraft.core.Direction getBedDirection(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
        return state.getValue(FACING);
    }

    @Override
    public void setBedOccupied(BlockState state, Level level, BlockPos pos, LivingEntity sleeper, boolean occupied) {
    }

    /** The answer from the hatch choice screen. The server checks range, ownership and the water again. */
    public static void chooseHatch(ServerPlayer sp, BlockPos pos, boolean sea, dev.primordia.core.moment.Opening.Length opening) {
        if (dev.primordia.neoforge.moment.Openings.taken(sp)) return;
        if (Forms.isEvolved(sp) || sp.distanceToSqr(pos.getCenter()) > 8 * 8) return;
        if (!(sp.level().getBlockEntity(pos) instanceof NestBlockEntity nest) || !nest.mayUse(sp)) return;
        if (sea) {
            if (!dev.primordia.neoforge.tidepool.TidePool.seaBlocked(sp.serverLevel(), pos).isEmpty()) return;
            if (!dev.primordia.neoforge.moment.Openings.begin(sp, pos, opening)) dev.primordia.neoforge.moment.Openings.without(sp, pos);
        } else {
            if (!dev.primordia.neoforge.moment.Sleeps.begin(sp, pos, opening)) hatchOnLand(sp, pos);
        }
    }

    /** Begin in the sea: hatch as a Spawnling in the pool by this Nest. False if the pool is gone. */
    public static boolean hatchInSea(ServerPlayer sp, BlockPos pos) {
        if (!dev.primordia.neoforge.tidepool.TidePool.startInSea(sp, pos)) return false;
        sp.setRespawnPosition(sp.serverLevel().dimension(), pos.above(), sp.getYRot(), true, false);
        giveJournal(sp);
        return true;
    }

    /** Begin on land: hatch as the starter body at this Nest, as before the Tide Pool existed. */
    public static void hatchOnLand(ServerPlayer sp, BlockPos pos) {
        landBody(sp, pos);
        sp.serverLevel().playSound(null, pos, PrimordiaSounds.EGG_HATCH.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        hatchedOnLand(sp);
    }

    /** The first half of it: the body, and the Nest as their home. */
    public static void landBody(ServerPlayer sp, BlockPos pos) {
        sp.setRespawnPosition(sp.serverLevel().dimension(), pos.above(), sp.getYRot(), true, false);
        hatch(sp);
    }

    /** The second: what it says to them, and the Journal. */
    public static void hatchedOnLand(ServerPlayer sp) {
        Notify.event(sp, "pack", "entity.nest_block.hatched_as_creature_right");
        dev.primordia.neoforge.moment.Watching.tell(sp);
        giveJournal(sp);
    }

    private static void giveJournal(ServerPlayer sp) {
        if (dev.primordia.neoforge.data.Journals.giveBookOnce(sp)) {
            Notify.news(sp, Notify.Tone.NOTE, "entity.nest_block.found_journal_use_learn");
        }
    }

    public static void hatch(ServerPlayer sp) {
        var g = dev.primordia.core.genome.GenomeEdits.withName(Presets.ALL.get("starter").apply(sp.getUUID()), sp.getName().getString());
        var habit = Forms.isEvolved(sp) ? Optional.<dev.primordia.core.start.Habit>empty() : dev.primordia.neoforge.moment.Watching.habit(sp);
        Forms.set(sp, Optional.of(habit.map(h -> dev.primordia.core.genome.GenomeEdits.withPaint(g, h.coat)).orElse(g)));
        habit.ifPresent(h -> dev.primordia.neoforge.progress.Progression.unlockPart(sp, h.part, dev.primordia.core.journal.PartFind.HUMAN));
    }

    /** True if a Nest is within {@link #EDIT_RANGE} blocks of {@code pos}. */
    public static boolean nestNear(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-EDIT_RANGE, -3, -EDIT_RANGE), pos.offset(EDIT_RANGE, 3, EDIT_RANGE))) {
            if (level.getBlockState(p).is(Primordia.NEST.get())) return true;
        }
        return false;
    }
}
