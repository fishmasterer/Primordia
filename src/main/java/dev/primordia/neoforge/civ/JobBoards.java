package dev.primordia.neoforge.civ;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.civ.JobBoardRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.tribe.TribeHuts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Job boards (whistle-orders-design.md, "Job boards"): hang a tool on a board on your town's land and a citizen takes
 * that job. Once a town has a board, its boards and guard posts set the tribe's job counts in place of the Totem's.
 */
public final class JobBoards {
    private JobBoards() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<JobBoardBlock> JOB_BOARD = BLOCKS.register("job_board",
            () -> new JobBoardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2f, 3f).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> JOB_BOARD_ITEM = ITEMS.register("job_board",
            () -> new BlockItem(JOB_BOARD.get(), new Item.Properties()));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(JOB_BOARD_ITEM.get());
        });
        // Guard posts come and go without telling the boards, so the counts are refreshed now and then too.
        WorldClock.every(600, JobBoards::applyAll);
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    /** A board: its town and what hangs on it (empty for nothing). */
    public record Board(UUID town, ItemStack hung) {}

    public static final class Data extends SavedData {
        static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<Spire.Stone, Board> boards = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_job_boards");
        }

        public List<Board> of(UUID town) {
            List<Board> out = new ArrayList<>();
            for (Board b : boards.values()) if (b.town().equals(town)) out.add(b);
            return out;
        }

        public void forgetTown(UUID town) {
            if (boards.values().removeIf(b -> b.town().equals(town))) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            boards.forEach((at, b) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Dim", at.dim());
                e.putLong("Pos", at.pos().asLong());
                e.putUUID("Town", b.town());
                if (!b.hung().isEmpty()) e.put("Hung", b.hung().save(reg));
                list.add(e);
            });
            tag.put("Boards", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.JOB_BOARDS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.JOB_BOARDS);
            Data d = new Data();
            for (Tag t : tag.getList("Boards", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                ItemStack hung = e.contains("Hung") ? ItemStack.parse(reg, e.get("Hung")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
                d.boards.put(new Spire.Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))), new Board(e.getUUID("Town"), hung));
            }
            return d;
        }
    }

    static Spire.Stone at(Level level, BlockPos pos) {
        return new Spire.Stone(level.dimension().location().toString(), pos.immutable());
    }

    // ---- the tool -----------------------------------------------------------------------------------------------

    /** What a tool stands for on a board, if anything. */
    public static Optional<JobBoardRules.Tool> tool(ItemStack s) {
        // The tribe's own role tools (0.23.0); Minecraft's tools still work.
        if (TribeHuts.isTool(s, "tribe_basket")) return Optional.of(JobBoardRules.Tool.HOE);
        if (TribeHuts.isTool(s, "tribe_spear")) return Optional.of(JobBoardRules.Tool.SWORD);
        if (TribeHuts.isTool(s, "tribe_mallet")) return Optional.of(JobBoardRules.Tool.AXE);
        if (TribeHuts.isTool(s, "trade_tally") || TribeHuts.isTool(s, "tribe_pack")) return Optional.of(JobBoardRules.Tool.EMERALD);
        if (s.is(ItemTags.HOES)) return Optional.of(JobBoardRules.Tool.HOE);
        if (s.is(ItemTags.SWORDS)) return Optional.of(JobBoardRules.Tool.SWORD);
        if (s.is(ItemTags.PICKAXES)) return Optional.of(JobBoardRules.Tool.PICKAXE);
        if (s.is(ItemTags.AXES)) return Optional.of(JobBoardRules.Tool.AXE);
        if (s.is(Items.EMERALD)) return Optional.of(JobBoardRules.Tool.EMERALD);
        return Optional.empty();
    }

    // ---- placing, hanging, taking -------------------------------------------------------------------------------

    static void placed(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || Claims.ownerAt(p.server, p.level().dimension(), pos).filter(new Claimant(Claimant.SETTLEMENT, t.get().id())::equals).isEmpty()) {
            p.sendSystemMessage(Component.literal("A job board works on your town's own land. This one sets no job.").withStyle(ChatFormatting.RED));
            return;
        }
        Data d = Data.get(p.server);
        d.boards.put(at(p.level(), pos), new Board(t.get().id(), ItemStack.EMPTY));
        d.setDirty();
        apply(p.server, t.get().id());
        p.sendSystemMessage(Component.literal("Job board set. Hang a Gatherer's Basket or hoe for a gatherer, a Hunter's Spear or sword for a hunter, "
                + "a Builder's Mallet, pickaxe or axe for a builder, or a Trade Tally or emerald for a trader. Your town's boards now set its jobs, and each guard post is a guard.").withStyle(ChatFormatting.YELLOW));
    }

    static boolean hang(ServerPlayer p, BlockPos pos, ItemStack stack) {
        Data d = Data.get(p.server);
        Board b = d.boards.get(at(p.level(), pos));
        if (b == null || !b.hung().isEmpty() || tool(stack).isEmpty()) return false;
        if (!Claims.may(p, p.level().dimension(), pos, dev.primordia.core.claim.ClaimAction.USE)) return false;
        ItemStack one = stack.copyWithCount(1);
        if (!p.getAbilities().instabuild) stack.shrink(1);
        d.boards.put(at(p.level(), pos), new Board(b.town(), one));
        d.setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.JOB_POSTED.get(), SoundSource.BLOCKS, 1, 1);
        apply(p.server, b.town());
        describe(p, pos);
        return true;
    }

    static void take(ServerPlayer p, BlockPos pos) {
        Data d = Data.get(p.server);
        Board b = d.boards.get(at(p.level(), pos));
        if (b == null || b.hung().isEmpty()) { describe(p, pos); return; }
        if (!Claims.may(p, p.level().dimension(), pos, dev.primordia.core.claim.ClaimAction.USE)) return;
        d.boards.put(at(p.level(), pos), new Board(b.town(), ItemStack.EMPTY));
        d.setDirty();
        if (!p.getInventory().add(b.hung().copy())) p.drop(b.hung().copy(), false);
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.JOB_TAKEN_DOWN.get(), SoundSource.BLOCKS, 1, 1);
        apply(p.server, b.town());
        describe(p, pos);
    }

    static void removed(Level level, BlockPos pos) {
        if (level.getServer() == null) return;
        Data d = Data.get(level.getServer());
        Board b = d.boards.remove(at(level, pos));
        if (b == null) return;
        d.setDirty();
        if (!b.hung().isEmpty()) Block.popResource(level, pos, b.hung().copy());
        apply(level.getServer(), b.town());
    }

    static void describe(ServerPlayer p, BlockPos pos) {
        Board b = Data.get(p.server).boards.get(at(p.level(), pos));
        if (b == null) {
            p.displayClientMessage(Component.literal("This board sets no job: it isn't on a town's land.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        String job = tool(b.hung()).map(t -> JobBoardRules.role(t)).map(r -> "One " + r + " (" + b.hung().getHoverName().getString() + ")")
                .orElse("Empty: hang a tribe tool (basket, spear, mallet or Trade Tally) or a hoe, sword, pickaxe, axe or emerald");
        p.displayClientMessage(Component.literal(job).withStyle(ChatFormatting.YELLOW), true);
    }

    // ---- the counts ---------------------------------------------------------------------------------------------

    /** Whether a tribe's jobs are set by its town's boards (the Totem's numbers are then read-only). */
    public static boolean governs(MinecraftServer server, UUID tribe) {
        return !Data.get(server).of(tribe).isEmpty();
    }

    /** Writes the boards' job counts into the tribe's targets, and lets the tribe re-pick its roles. */
    public static void apply(MinecraftServer server, UUID town) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town);
        if (tribe.isEmpty()) return;
        List<Board> boards = Data.get(server).of(town);
        List<JobBoardRules.Tool> hung = new ArrayList<>();
        for (Board b : boards) tool(b.hung()).ifPresent(hung::add);
        var targets = JobBoardRules.targets(boards.size(), hung, GuardPosts.Data.get(server).of(town).size());
        if (targets.isEmpty()) return;
        TribeWorkData data = TribeWorkData.get(server);
        var w = data.of(tribe.get());
        int max = Tribes.maxMembers(server, town);
        for (var e : targets.get().entrySet()) w = w.withTarget(e.getKey(), RoleAssignment.clampTarget(e.getValue(), max));
        if (!w.equals(data.of(tribe.get()))) {
            data.put(w);
            TribeRoles.recheck(server, tribe.get());
        }
    }

    static void applyAll(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) apply(server, t.id());
    }

    // ---- the block ----------------------------------------------------------------------------------------------

    public static class JobBoardBlock extends Block {
        public static final MapCodec<JobBoardBlock> CODEC = simpleCodec(JobBoardBlock::new);

        public JobBoardBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.job_board.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  InteractionHand hand, BlockHitResult hit) {
            if (tool(stack).isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && player instanceof ServerPlayer p && !hang(p, pos, stack)) describe(p, pos);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) take(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            if (!level.isClientSide && by instanceof ServerPlayer p) placed(p, pos);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && !level.isClientSide) removed(level, pos);
            super.onRemove(state, level, pos, now, moved);
        }
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    public static void forTestsPlaced(ServerPlayer p, BlockPos pos) { placed(p, pos); }

    public static boolean forTestsHang(ServerPlayer p, BlockPos pos, ItemStack stack) { return hang(p, pos, stack); }

    public static void forTestsTake(ServerPlayer p, BlockPos pos) { take(p, pos); }
}
