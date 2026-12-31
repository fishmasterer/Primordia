package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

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
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    /** A board: its town and the tools that hang on it, up to {@link JobBoardRules#MAX_TOOLS}. */
    public record Board(UUID town, List<ItemStack> tools) {
        public Board {
            tools = List.copyOf(tools);
        }

        Board with(List<ItemStack> next) {
            return new Board(town, next);
        }
    }

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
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
                ListTag tools = new ListTag();
                for (ItemStack s : b.tools()) if (!s.isEmpty()) tools.add(s.save(reg));
                e.put("Tools", tools);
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
                List<ItemStack> tools = new ArrayList<>();
                for (Tag s : e.getList("Tools", Tag.TAG_COMPOUND)) ItemStack.parse(reg, s).ifPresent(tools::add);
                d.boards.put(new Spire.Stone(e.getString("Dim"), BlockPos.of(e.getLong("Pos"))), new Board(e.getUUID("Town"), tools));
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
        if (s.is(Items.NOTE_BLOCK)) return Optional.of(JobBoardRules.Tool.NOTE_BLOCK);
        if (s.is(Items.CHEST)) return Optional.of(JobBoardRules.Tool.CHEST);
        if (s.is(Items.SPYGLASS)) return Optional.of(JobBoardRules.Tool.SPYGLASS);
        if (s.is(ItemTags.SHOVELS)) return Optional.of(JobBoardRules.Tool.SHOVEL);
        return Optional.empty();
    }

    // ---- placing, hanging, taking -------------------------------------------------------------------------------

    static void placed(ServerPlayer p, BlockPos pos) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || Claims.ownerAt(p.server, p.level().dimension(), pos).filter(new Claimant(Claimant.SETTLEMENT, t.get().id())::equals).isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.job_boards.job_board_works_on");
            return;
        }
        Data d = Data.get(p.server);
        d.boards.put(at(p.level(), pos), new Board(t.get().id(), List.of()));
        d.setDirty();
        Notify.news(p, Notify.Tone.HINT, "civ.job_boards.job_board_set_hang");
    }

    static boolean hang(ServerPlayer p, BlockPos pos, ItemStack stack) {
        Data d = Data.get(p.server);
        Board b = d.boards.get(at(p.level(), pos));
        if (b == null || b.tools().size() >= JobBoardRules.MAX_TOOLS || tool(stack).isEmpty()) return false;
        if (!Claims.may(p, p.level().dimension(), pos, dev.primordia.core.claim.ClaimAction.USE)) return false;
        ItemStack one = stack.copyWithCount(1);
        if (!p.getAbilities().instabuild) stack.shrink(1);
        List<ItemStack> next = new ArrayList<>(b.tools());
        next.add(one);
        d.boards.put(at(p.level(), pos), b.with(next));
        d.setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.JOB_POSTED.get(), SoundSource.BLOCKS, 1, 1);
        seat(p.server, b.town(), one, 1);
        describe(p, pos);
        return true;
    }

    static void take(ServerPlayer p, BlockPos pos) {
        Data d = Data.get(p.server);
        Board b = d.boards.get(at(p.level(), pos));
        if (b == null || b.tools().isEmpty()) { describe(p, pos); return; }
        if (!Claims.may(p, p.level().dimension(), pos, dev.primordia.core.claim.ClaimAction.USE)) return;
        List<ItemStack> next = new ArrayList<>(b.tools());
        ItemStack last = next.remove(next.size() - 1); // the last tool hung comes down first
        d.boards.put(at(p.level(), pos), b.with(next));
        d.setDirty();
        if (!p.getInventory().add(last.copy())) p.drop(last.copy(), false);
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.JOB_TAKEN_DOWN.get(), SoundSource.BLOCKS, 1, 1);
        seat(p.server, b.town(), last, -1);
        describe(p, pos);
    }

    static void removed(Level level, BlockPos pos) {
        if (level.getServer() == null) return;
        Data d = Data.get(level.getServer());
        Board b = d.boards.remove(at(level, pos));
        if (b == null) return;
        d.setDirty();
        for (ItemStack s : b.tools()) {
            Block.popResource(level, pos, s.copy());
            seat(level.getServer(), b.town(), s, -1);
        }
    }

    static void describe(ServerPlayer p, BlockPos pos) {
        Board b = Data.get(p.server).boards.get(at(p.level(), pos));
        if (b == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.job_boards.this_board_sets_no");
            return;
        }
        if (b.tools().isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.job_boards.empty", JobBoardRules.MAX_TOOLS);
            return;
        }
        java.util.Map<String, Integer> seats = new java.util.LinkedHashMap<>();
        for (ItemStack s : b.tools()) tool(s).map(JobBoardRules::role).ifPresent(r -> seats.merge(r, 1, Integer::sum));
        StringBuilder line = new StringBuilder();
        seats.forEach((r, n) -> line.append(line.isEmpty() ? "" : ", ").append(n).append(" ").append(r));
        Notify.bar(p, Notify.Tone.NOTE, "civ.job_boards.holds", line.toString(), b.tools().size(), JobBoardRules.MAX_TOOLS);
    }

    // ---- the Jobs screen ----------------------------------------------------------------------------------------

    /** Who opened a town's Jobs screen from which board, so its actions work from beside the board. */
    private record Opened(BlockPos board, BlockPos totem, boolean fresh) {}
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Opened>> OPENED =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: the board a player's open Jobs screen came from

    /** Opens the town's Jobs screen (the Totem screen on its Jobs tab), as the Totem itself would. */
    static void openJobs(ServerPlayer p, BlockPos pos) {
        Board b = Data.get(p.server).boards.get(at(p.level(), pos));
        if (b == null) {
            describe(p, pos);
            return;
        }
        Optional<Tribe> t = TribeSavedData.get(p.server).get(b.town());
        BlockPos totem = t.map(x -> Tribes.totemPos(x)).orElse(null);
        if (totem == null || !p.level().isLoaded(totem) || !(p.level().getBlockEntity(totem) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity te)) {
            describe(p, pos);
            return;
        }
        // A town with its Hall standing: the town's Jobs page, with the town's other tabs (Town Hall design).
        Optional<dev.primordia.core.civ.Town> town = TownSavedData.get(p.server).get(b.town());
        if (town.isPresent() && dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).filter(x -> x.id().equals(b.town())).isPresent()
                && HallDoors.fromBoard(p, town.get(), pos)) return;
        OPENED.get().put(p.getUUID(), new Opened(pos.immutable(), totem, true));
        Tribes.openScreen(p, te);
    }

    /** Once, for the screen just opened from a board: show the Jobs tab first. */
    public static boolean jobsFirst(ServerPlayer p) {
        Opened o = OPENED.get().get(p.getUUID());
        if (o == null || !o.fresh()) return false;
        OPENED.get().put(p.getUUID(), new Opened(o.board(), o.totem(), false));
        return true;
    }

    /** Whether the player stands by the board it opened this Totem's screen from. */
    public static boolean besideBoardFor(ServerPlayer p, BlockPos totem) {
        Opened o = OPENED.get().get(p.getUUID());
        return o != null && o.totem().equals(totem) && Data.get(p.server).boards.containsKey(at(p.level(), o.board()))
                && p.distanceToSqr(o.board().getX() + 0.5, o.board().getY() + 0.5, o.board().getZ() + 0.5) <= 64;
    }

    /** The town's boards in this dimension holding this kind of tool: a Miner works the rock face nearest its board. */
    public static List<BlockPos> boardsWith(MinecraftServer server, UUID town, String dim, JobBoardRules.Tool kind) {
        List<BlockPos> out = new ArrayList<>();
        Data.get(server).boards.forEach((at, b) -> {
            if (b.town().equals(town) && at.dim().equals(dim) && b.tools().stream().anyMatch(s -> tool(s).filter(kind::equals).isPresent()))
                out.add(at.pos());
        });
        return out;
    }

    // ---- the counts ---------------------------------------------------------------------------------------------

    /** The tools on a town's boards, by the job each asks for. */
    public static java.util.Map<String, Integer> tools(MinecraftServer server, UUID town) {
        java.util.Map<String, Integer> out = new java.util.HashMap<>();
        for (Board b : Data.get(server).of(town)) for (ItemStack s : b.tools()) tool(s).ifPresent(k -> out.merge(JobBoardRules.role(k), 1, Integer::sum));
        return out;
    }

    /** Whether a town has job boards (they add seats now; the Jobs tab always sets them too). */
    public static boolean governs(MinecraftServer server, UUID tribe) {
        return !Data.get(server).of(tribe).isEmpty();
    }

    /**
     * A tool on a board asks for one hand at its job, beside what the buildings ask for ({@link #tools}). Where the
     * player still holds that job at a number of their own, from before citizens chose, the number changes by one.
     */
    static void seat(MinecraftServer server, UUID town, ItemStack stack, int by) {
        Optional<JobBoardRules.Tool> kind = tool(stack);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town);
        if (kind.isEmpty() || tribe.isEmpty()) return;
        String role = JobBoardRules.role(kind.get());
        TribeWorkData data = TribeWorkData.get(server);
        var w = data.of(tribe.get());
        if (!dev.primordia.neoforge.civ.Crews.yours(server, town, w, role) && Crews.of(server, town).shares().isEmpty()) {
            TribeRoles.recheck(server, tribe.get());
            return;
        }
        int n = w.targets().getOrDefault(role, 0) + by;
        if (role.equals(dev.primordia.core.sim.Roles.EARTHWORKS)) n = Math.min(n, JobBoardRules.MAX_EARTHWORKS);
        data.put(w.withChiefTarget(role, RoleAssignment.clampTarget(Math.max(0, n), Tribes.maxMembers(server, town))));
        TribeRoles.recheck(server, tribe.get());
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

        /** Empty hand: open the town's Jobs screen; sneaking, take the last tool down. */
        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) {
                if (p.isShiftKeyDown()) take(p, pos);
                else openJobs(p, pos);
            }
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
