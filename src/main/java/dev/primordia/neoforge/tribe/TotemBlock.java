package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tribe.Founding;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * The Totem: 1x1x2, a lower and an upper half like a door. It goes down uncarved after the founding checks; its placer
 * uses it to found the tribe, which carves it. The lower half holds the block entity.
 */
public class TotemBlock extends BaseEntityBlock implements net.minecraft.world.WorldlyContainerHolder {
    public static final MapCodec<TotemBlock> CODEC = simpleCodec(TotemBlock::new);
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty CARVED = BooleanProperty.create("carved");
    /**
     * Rival tribes this Totem's tribe has won, befriended or conquered: each adds a small carved head to the top of
     * the pole, painted in that rival's colour (Tribe playtest, Dec 2026: "their totem gets added to yours").
     */
    public static final int MAX_TROPHIES = 5;
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty TROPHIES =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("trophies", 0, MAX_TROPHIES);

    /** Set while the rivals won stand on the pole as whole carved heads ({@link CampBlocks.TotemHead}) instead of small ones round its top. */
    public static final BooleanProperty TALL = BooleanProperty.create("tall");
    /** Raiders are about: the pole's eyes burn. */
    public static final BooleanProperty ALERT = BooleanProperty.create("alert");

    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

    public TotemBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(CARVED, false).setValue(TROPHIES, 0).setValue(TALL, false).setValue(ALERT, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(HALF, CARVED, TROPHIES, TALL, ALERT);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new TotemBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                                                      net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, dev.primordia.neoforge.Primordia.TOTEM_ENTITY.get(), TotemBlockEntity::serverTick);
    }

    /** A comparator beside the Totem reads how full the tribe's food store is (second vanilla audit, finding 11). */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getServer() == null || !(level.getBlockEntity(pos) instanceof TotemBlockEntity t) || t.tribe().isEmpty()) return 0;
        return TribeSavedData.get(level.getServer()).get(t.tribe().get()).map(TotemBlock::foodSignal).orElse(0);
    }

    /** The tribe's food store as a comparator signal: 0 when empty, 15 when full, 1 for any food at all. */
    public static int foodSignal(dev.primordia.core.tribe.Tribe t) {
        if (t.food() <= 0 || t.foodCap() <= 0) return 0;
        return Math.max(1, Math.min(15, (int) Math.floor(t.food() * 15.0 / t.foodCap())));
    }

    /** Hoppers at either half reach the store in the lower half, so a hopper on top of the Totem feeds it. */
    @Override
    public net.minecraft.world.WorldlyContainer getContainer(BlockState state, LevelAccessor level, BlockPos pos) {
        return level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity t ? t : null;
    }

    /** The store's items drop when the Totem breaks; the tribe itself is kept. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof TotemBlockEntity t) {
            if (level instanceof ServerLevel server) CampLand.clear(server, t);
            net.minecraft.world.Containers.dropContents(level, pos, t);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    // ---- placing ----------------------------------------------------------------------------------------------

    /**
     * Room for both halves, and on the server the founding checks ({@link Founding#placeRefusal}). A new tribe's Totem
     * goes on one of the founder's own Nests, which becomes its camp (Nest levels design, step 4). A chief may place a
     * Totem again inside their tribe's land, or on another of their Nests, which moves the tribe's Totem there.
     */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s = placement(ctx);
        if (s == null && ctx.getPlayer() instanceof ServerPlayer p) dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
        return s;
    }

    @Nullable
    private BlockState placement(BlockPlaceContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(ctx)) return null;
        if (ctx.getPlayer() instanceof ServerPlayer p && level instanceof ServerLevel server) {
            Optional<Tribe> led = Tribes.ledBy(p);
            if (led.isPresent()) {
                if (!Founding.homePlanet(server.dimension().location().toString())) {
                    Notify.bar(p, Tribes.refusal(Founding.Refusal.OTHER_WORLD));
                    return null;
                }
                // A chief may raise a new Totem only once the old one is gone, whatever world it stood in, on the tribe's
                // land or near the old spot.
                ServerLevel oldLevel = Tribes.levelOf(server.getServer(), led.get());
                if (oldLevel != null && Tribes.totemStands(oldLevel, led.get())) {
                    Notify.bar(p, Notify.Tone.DANGER, "tribe.totem_block.tribe_totem_still_stands");
                    return null;
                }
                if (!inLand(server, led.get(), pos) && !TribeMove.byHall(p, led.get(), pos)) {
                    Notify.bar(p, Notify.Tone.DANGER, "tribe.totem_block.town_totem_stays");
                    return null;
                }
                boolean nearOld = server.dimension().location().toString().equals(led.get().totem().dim())
                        && pos.distSqr(Tribes.totemPos(led.get())) <= (double) TribeRules.NEST_RANGE * TribeRules.NEST_RANGE;
                if (!inLand(server, led.get(), pos) && !nearOld && !dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(led.get().id()).isPresent() && ownNestBelow(server, p, pos) == null) {
                    Notify.bar(p, Notify.Tone.DANGER, "tribe.totem_block.tribe_totem_must_stand");
                    return null;
                }
                if (!inLand(server, led.get(), pos) && !nearOld) { // somewhere new: as for a tribe founded there
                    Optional<Founding.Refusal> r = Tribes.moveRefusal(p, server, pos, led.get());
                    if (r.isPresent()) {
                        Notify.bar(p, Tribes.refusal(r.get(), dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(p.server)));
                        return null;
                    }
                }
            } else {
                if (ownNestBelow(server, p, pos) == null) {
                    Notify.bar(p, Notify.Tone.DANGER, "tribe.totem_block.goes_on_your_nest");
                    return null;
                }
                Optional<Founding.Refusal> r = Founding.placeRefusal(Tribes.site(p, server, pos),
                        server.dimension().location().toString(), pos.getX(), pos.getZ());
                if (r.isPresent()) {
                    dev.primordia.neoforge.util.Notify.bar(p, Tribes.refusal(r.get(), dev.primordia.neoforge.civ.rival.EarlyCities.totemFrom(p.server)));
                    return null;
                }
            }
        }
        return defaultBlockState();
    }

    /** The player's own Nest right under {@code pos} (the Totem would stand on it), or null. */
    @Nullable
    public static dev.primordia.neoforge.entity.NestBlockEntity ownNestBelow(Level level, ServerPlayer p, BlockPos pos) {
        return level.getBlockEntity(pos.below()) instanceof dev.primordia.neoforge.entity.NestBlockEntity n && n.isOwner(p) ? n : null;
    }

    static boolean inLand(ServerLevel level, Tribe t, BlockPos pos) {
        return Claims.ownerAt(level.getServer(), level.dimension(), pos).filter(new Claimant(Claimant.SETTLEMENT, t.id())::equals).isPresent();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        if (!(placer instanceof ServerPlayer p) || !(level.getBlockEntity(pos) instanceof TotemBlockEntity totem)) return;
        totem.setPlacer(p.getUUID());
        var nest = ownNestBelow(level, p, pos);
        if (nest != null) { // the Nest becomes the camp, and the camp is home
            dev.primordia.neoforge.entity.Nests.setHome(p, nest);
            // The pole stands where you got up: come back beside it instead.
            if (p.getRespawnPosition() != null && p.getRespawnPosition().equals(nest.getBlockPos().above()))
                dev.primordia.neoforge.entity.Nests.respawnAt(p, nest.getBlockPos());
            dev.primordia.neoforge.nest.NestLedger.record(nest);
        }
        Tribes.ledBy(p).ifPresent(t -> {
            boolean moved = !inLand(p.serverLevel(), t, pos);
            if (moved) TribeMove.land(p, t, pos); // raised on another Nest: the land comes along
            totem.setTribe(t.id());
            carve(level, pos);
            Tribe now = t.withTotem(new Tribe.Totem(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ()));
            TribeSavedData.get(p.server).put(now);
            Notify.event(p, "tribe", "tribe.totem_block.gathers_at_new_totem", t.name());
            TribeMove.arrived(p, now);
            if (moved) TribeMove.settle(p, p.serverLevel(), now);
        });
        if (Tribes.ledBy(p).isEmpty())
            Notify.news(p, Notify.Tone.NEWS, "tribe.totem_block.use_totem_when_are");
        dev.primordia.neoforge.civ.TownSites.warnCamp(p, p.serverLevel(), pos);
    }

    /** Carves both halves (the tribe was founded). */
    static void carve(Level level, BlockPos lower) {
        carve(level, lower, true);
    }

    /** Carves both halves, or with {@code carved} false wears them back to plain wood (a disbanded tribe's ruin). */
    static void carve(Level level, BlockPos lower, boolean carved) {
        if (!carved) grow(level, lower, java.util.List.of());
        BlockState s = level.getBlockState(lower);
        if (s.getBlock() instanceof TotemBlock) level.setBlock(lower, s.setValue(CARVED, carved), Block.UPDATE_ALL);
        BlockState u = level.getBlockState(lower.above());
        if (u.getBlock() instanceof TotemBlock) level.setBlock(lower.above(), u.setValue(CARVED, carved), Block.UPDATE_ALL);
    }

    /**
     * Shows the rivals won, in the order of their colours, each by its place among the tribe's rivals: a carved
     * head each on top of the pole, or where something stands in the way (a hopper, a roof), small ones round its top.
     * Both halves carry the count.
     */
    public static void setTrophies(Level level, BlockPos lower, java.util.List<Integer> won) {
        int n = Math.min(MAX_TROPHIES, won.size());
        grow(level, lower, won.subList(0, n));
        for (BlockPos pos : new BlockPos[]{lower, lower.above()}) {
            BlockState s = level.getBlockState(pos);
            if (s.getBlock() instanceof TotemBlock && s.getValue(TROPHIES) != n) level.setBlock(pos, s.setValue(TROPHIES, n), Block.UPDATE_ALL);
        }
    }

    private static void grow(Level level, BlockPos lower, java.util.List<Integer> won) {
        int n = won.size();
        if (!(level.getBlockState(lower.above()).getBlock() instanceof TotemBlock)) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean room = n > 0 && lower.getY() + 2 + n < level.getMaxBuildHeight();
        for (int i = 0; i < n && room; i++) {
            BlockState s = level.getBlockState(at.setWithOffset(lower, 0, 2 + i, 0));
            room = s.isAir() || s.getBlock() instanceof CampBlocks.TotemHead;
        }
        set(level, lower, TALL, room);
        for (int i = 0; i < MAX_TROPHIES; i++) {
            BlockState s = level.getBlockState(at.setWithOffset(lower, 0, 2 + i, 0));
            boolean head = s.getBlock() instanceof CampBlocks.TotemHead;
            if (!room || i >= n) {
                if (!head) break;
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                continue;
            }
            BlockState want = (head ? s : CampBlocks.TOTEM_HEAD.get().defaultBlockState()).setValue(CampBlocks.TotemHead.NUMBER, i).setValue(CampBlocks.TotemHead.CARVING, Math.floorMod(won.get(i), 5)).setValue(CampBlocks.TotemHead.TOP, i == n - 1);
            if (want != s) level.setBlock(at, want, Block.UPDATE_ALL);
        }
    }

    private static void set(Level level, BlockPos lower, BooleanProperty what, boolean to) {
        for (BlockPos pos : new BlockPos[]{lower, lower.above()}) {
            BlockState s = level.getBlockState(pos);
            if (s.getBlock() instanceof TotemBlock && s.getValue(what) != to) level.setBlock(pos, s.setValue(what, to), Block.UPDATE_ALL);
        }
    }

    /** Lights the eyes of the whole pole, or lets them go out. */
    public static void alert(Level level, BlockPos lower, boolean on) {
        set(level, lower, ALERT, on);
        for (int i = 0; i < MAX_TROPHIES; i++) {
            BlockState s = level.getBlockState(lower.above(2 + i));
            if (!(s.getBlock() instanceof CampBlocks.TotemHead)) return;
            if (s.getValue(ALERT) != on) level.setBlock(lower.above(2 + i), s.setValue(ALERT, on), Block.UPDATE_CLIENTS);
        }
    }

    // ---- the two halves ---------------------------------------------------------------------------------------

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        boolean towardOther = dir.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (dir == Direction.UP);
        if (towardOther && !(neighbour.is(this) && neighbour.getValue(HALF) != half)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
        }
        return super.canSurvive(state, level, pos);
    }

    static BlockPos lower(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    /** Breaking the upper half breaks the lower one with its drop, as a door does. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && state.getValue(HALF) == DoubleBlockHalf.UPPER && level.getBlockState(pos.below()).is(this))
            level.destroyBlock(pos.below(), !player.isCreative(), player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    /** Only the chief may break a founded Totem. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (state.getValue(CARVED) && player instanceof ServerPlayer p && level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity t
                && t.tribe().isPresent() && Tribes.ledBy(p).map(x -> !x.id().equals(t.tribe().get())).orElse(true)) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }

    // ---- using it ---------------------------------------------------------------------------------------------

    /** Items that hatch a member when the chief uses one on the Totem: a vanilla egg. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> HATCH_OFFERINGS = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "hatch_offerings"));

    /** Food on a founded Totem goes into the tribe's store, worth what Minecraft's hunger says ({@link Tribes#foodValue}). */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (stack.is(HATCH_OFFERINGS) && state.getValue(CARVED)) {
            // An egg laid on the Totem hatches a member, as the Hatch button does and at its price (feel audit, finding 2).
            if (!(player instanceof ServerPlayer p) || !(level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity t) || t.tribe().isEmpty())
                return ItemInteractionResult.SUCCESS;
            if (!Tribes.ledBy(p).map(x -> x.id().equals(t.tribe().get())).orElse(false)) {
                Notify.bar(p, Notify.Tone.NOTE, "tribe.totem_block.only_chief_hatches");
                return ItemInteractionResult.FAIL;
            }
            // The egg is only the sign: it stays in hand, so the price is the button's and nothing more.
            if (Tribes.hatchPaid(p, t.tribe().get())) Notify.bar(p, Notify.Tone.NEWS, "tribe.totem_block.egg_hatched");
            return ItemInteractionResult.SUCCESS;
        }
        if (stack.is(net.minecraft.world.item.Items.FILLED_MAP) && player instanceof ServerPlayer mp
                && level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity mt && mt.tribe().isPresent() && mayLive(mp, mt)) {
            // A map used on your Totem marks it and the rival camps (second vanilla audit, finding 13).
            java.util.List<BlockPos> camps = new java.util.ArrayList<>();
            for (var r : Rivals.of(mp.server, mt.tribe().get()))
                if (r.camp() != null && r.camp().dim().equals(level.dimension().location().toString())) camps.add(new BlockPos(r.camp().x(), r.camp().y(), r.camp().z()));
            dev.primordia.neoforge.vanilla.VanillaGameplay.markMap(stack, "primordia_tribe", lower(state, pos), "white", camps, java.util.List.of());
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
            return ItemInteractionResult.SUCCESS;
        }
        if (RivalMusic.instrumentOf(stack) != null && state.getValue(CARVED) && player instanceof ServerPlayer ip
                && level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity it && it.tribe().isPresent()) {
            // An instrument used on your own Totem: practice the songs (the rhythm game, with no stakes).
            var led = Tribes.ledBy(ip).filter(x -> x.id().equals(it.tribe().get()));
            if (led.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION; // which asks who is near
            if (SongMatches.invited(ip) ? SongMatches.join(ip) : SongMatches.ask(ip, true, null)) return ItemInteractionResult.SUCCESS;
            RivalMusic.practice(ip, led.get(), lower(state, pos));
            return ItemInteractionResult.SUCCESS;
        }
        FoodProperties food = stack.getFoodProperties(player);
        if (food == null || !state.getValue(CARVED)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(player instanceof ServerPlayer p) || !(level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity t) || t.tribe().isEmpty())
            return ItemInteractionResult.SUCCESS;
        if (!mayLive(p, t)) return ItemInteractionResult.FAIL;
        int value = Tribes.foodValue(stack);
        if (value <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (Tribes.intakeRoom(p.server, t.tribe().get()) < value) {
            p.displayClientMessage(Notify.text("tribe.totem_block.tribe_has_eaten_fill"), true);
            return ItemInteractionResult.FAIL;
        }
        int stored = Tribes.feedTotem(p.server, t.tribe().get(), value);
        if (stored <= 0) {
            p.displayClientMessage(Notify.text("tribe.totem_block.tribe_food_store_full"), true);
            return ItemInteractionResult.FAIL;
        }
        stack.consume(1, p);
        p.displayClientMessage(Notify.text("tribe.totem_block.food_for_tribe", stored), true);
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.OFFER);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer p) || !(level.getBlockEntity(lower(state, pos)) instanceof TotemBlockEntity t))
            return InteractionResult.SUCCESS;
        if (t.tribe().isEmpty()) {
            if (t.placer().filter(p.getUUID()::equals).isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "tribe.totem_block.only_creature_who_raised");
                return InteractionResult.SUCCESS;
            }
            dev.primordia.neoforge.progress.Crowns.send(p); // the screen warns whoever would give up the crown
            Tribes.openScreen(p, t);
            return InteractionResult.SUCCESS;
        }
        if (SongMatches.invited(p) && SongMatches.join(p)) return InteractionResult.SUCCESS;
        if (!mayLive(p, t)) {
            // Another player tribe's chief: the two tribes meet (rival multiplayer step 9).
            if (Tribes.leadsTribe(p) && TribeSavedData.get(p.server).get(t.tribe().get()).isPresent()) {
                TribeRivalry.visit(p, t.tribe().get());
                return InteractionResult.SUCCESS;
            }
            if (SongMatches.ask(p, false, null)) return InteractionResult.SUCCESS;
            Notify.bar(p, Notify.Tone.NOTE, "tribe.totem_block.this_totem_belongs_another");
            return InteractionResult.SUCCESS;
        }
        if (p.isShiftKeyDown() && state.getValue(CARVED)) {
            // Food goes both ways: sneak with an empty hand to take a meal back out of the store.
            Tribes.takeOut(p, t);
            return InteractionResult.SUCCESS;
        }
        // After founding the Totem is the town's monument and opens the Hall's pages (Town Hall design, the handover).
        var town = dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(t.tribe().get());
        if (town.isPresent() && dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).filter(x -> x.id().equals(town.get().id())).isPresent()
                && dev.primordia.neoforge.civ.HallDoors.fromTotem(p, town.get(), t.getBlockPos())) return InteractionResult.SUCCESS;
        Tribes.openScreen(p, t);
        return InteractionResult.SUCCESS;
    }

    /** The chief and their teammates may live in a tribe (open its Totem, add food and materials). */
    public static boolean mayLive(ServerPlayer p, TotemBlockEntity t) {
        if (t.tribe().isEmpty() || !Stages.allows(p, StageRules.Feature.TRIBE_LIVE)) return false;
        return Tribes.friendly(p.server, p.getUUID(), new Claimant(Claimant.SETTLEMENT, t.tribe().get()));
    }
}
