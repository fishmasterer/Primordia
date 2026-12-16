package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.MaterialStore;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Tribe huts on the server (Tribe spec, "Huts"). The chief plans a hut on the Totem screen and gets a Hut Stake;
 * staking it checks the claim and the ground, takes the food and places a work order owned by the tribe. The tribe's
 * builders raise it block by block with the existing building jobs, paying from the Totem's stores (its own inventory
 * when it has one, and chests and barrels beside it). A finished hut raises the caps, grows the claim from the second
 * hut, stocks its role tools and pays the chief {@link HutRules#FINISHED_HUT_DNA} DNA.
 *
 * <p>The Totem screen calls {@link #cards}, {@link #progress}, {@link #plan} and {@link #cancel}.
 */
public final class TribeHuts {
    private TribeHuts() {}

    /** Natural terrain a hut may be built over (dirt, grass, stone, sand, gravel and the like). */
    public static final TagKey<Block> HUT_CLEARABLE = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hut_clearable"));
    /** How close to the Totem chests and barrels count as its stores. */
    public static final int STORE_RADIUS = 6;
    /** Plans can't start closer than this to another open plan (as Building Plans). */
    static final int MIN_SPACING = 3;

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);

    /** What a Hut Stake is for: the hut, the tribe and how far it is turned. */
    public record Stake(String hut, UUID tribe, int turns) {
        public static final com.mojang.serialization.Codec<Stake> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                com.mojang.serialization.Codec.STRING.fieldOf("hut").forGetter(Stake::hut),
                UUIDUtil.CODEC.fieldOf("tribe").forGetter(Stake::tribe),
                com.mojang.serialization.Codec.INT.fieldOf("turns").forGetter(Stake::turns)
        ).apply(i, Stake::new));
        public static final StreamCodec<io.netty.buffer.ByteBuf, Stake> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Stake::hut, UUIDUtil.STREAM_CODEC, Stake::tribe, ByteBufCodecs.VAR_INT, Stake::turns, Stake::new);

        public Optional<HutKind> kind() { return HutKind.parse(hut); }

        public Stake turned() { return new Stake(hut, tribe, (turns + 1) % 4); }
    }

    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<Stake>> STAKE =
            COMPONENTS.registerComponentType("hut_stake", b -> b.persistent(Stake.CODEC).networkSynchronized(Stake.STREAM_CODEC));

    public static final DeferredItem<HutStakeItem> HUT_STAKE = ITEMS.registerItem("hut_stake", HutStakeItem::new,
            new net.minecraft.world.item.Item.Properties().stacksTo(1));

    /** The role tools, visual only: drawn on members, never given to players (design list, "Tribal tools and items"). */
    static {
        for (String tool : List.of("tribe_basket", "tribe_mallet", "tribe_spear", "tribe_shield", "tribe_pack"))
            ITEMS.registerSimpleItem(tool, new net.minecraft.world.item.Item.Properties().stacksTo(1));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(HUT_STAKE.get());
        });
        WorldClock.every(40, TribeHuts::checkDone);
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    public static Optional<Blueprint> blueprint(HutKind k) {
        return Blueprints.get(k.blueprint());
    }

    /** One card of the Huts tab. */
    public record HutCard(String hut, String title, String effect, int built, int limit, int food,
                          Map<String, Integer> need, Map<String, Integer> missing, Optional<String> refusal) {}

    /** The hut being built, for the strip under the cards. */
    public record HutProgress(String hut, UUID order, int placed, int total, int builders, String waitingFor) {}

    public static List<HutCard> cards(MinecraftServer server, UUID tribe) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return List.of();
        TribeWork w = TribeRoles.work(server, t.get());
        ServerLevel level = Tribes.levelOf(server, t.get());
        Map<String, Integer> have = level == null ? Map.of() : stock(level, t.get());
        List<HutCard> out = new ArrayList<>();
        for (HutKind k : HutKind.values()) {
            Map<String, Integer> need = blueprint(k).map(Blueprint::cost).map(TreeMap::new).orElse(new TreeMap<>());
            out.add(new HutCard(k.id(), k.title(), k.effect(), w.built(k), k.limit(), k.food(), need,
                    HutRules.missing(need, have), HutRules.planRefusal(w.huts(), k, t.get().food()).map(TribeHuts::describe)));
        }
        return out;
    }

    public static Optional<HutProgress> progress(MinecraftServer server, UUID tribe) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return Optional.empty();
        Optional<HutPlan> p = HutRules.building(TribeRoles.work(server, t.get()).huts());
        if (p.isEmpty()) return Optional.empty();
        var board = WorkData.get(server).board();
        Optional<WorkOrder> o = board.get(p.get().order());
        int total = blueprint(p.get().kind()).map(bp -> bp.cells().size()).orElse(0);
        return Optional.of(new HutProgress(p.get().kind().id(), p.get().order(), o.map(WorkOrder::placed).orElse(0), total,
                board.workersOn(p.get().order()), o.map(WorkOrder::waitingFor).orElse("")));
    }

    /** Items in the Totem's stores, by id. */
    public static Map<String, Integer> stock(ServerLevel level, Tribe t) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Container c : stores(level, t))
            for (int s = 0; s < c.getContainerSize(); s++) {
                ItemStack st = c.getItem(s);
                if (!st.isEmpty()) out.merge(Building.itemId(st.getItem()), st.getCount(), Integer::sum);
            }
        return out;
    }

    /** The Totem's own inventory when it has one, then chests and barrels beside it. */
    static List<Container> stores(ServerLevel level, Tribe t) {
        List<Container> out = new ArrayList<>();
        BlockPos totem = Tribes.totemPos(t);
        if (level.isLoaded(totem) && level.getBlockEntity(totem) instanceof Container c) out.add(c);
        out.addAll(Building.containers(level, totem, STORE_RADIUS));
        return out;
    }

    static String describe(HutRules.Refusal r) {
        return switch (r) {
            case AT_LIMIT -> "Built as many as the tribe may have";
            case NO_FOOD -> "Not enough food at the Totem";
            case OUTSIDE_CLAIM -> "A hut must stand inside the tribe's land";
            case BLOCKED -> "Something built is in the way: huts only clear natural ground";
            case ONE_AT_A_TIME -> "Builders raise one hut at a time";
        };
    }

    // ---- materials ----------------------------------------------------------------------------------------------

    /** Is this order a tribe's hut? */
    public static Optional<Tribe> tribeOf(MinecraftServer server, WorkOrder o) {
        if (o.owner().kind() != Owner.Kind.SETTLEMENT) return Optional.empty();
        return TribeSavedData.get(server).get(o.owner().id());
    }

    /**
     * Where a tribe hut's builders take materials: the Totem's stores, where a slab or fence may be cut from planks of
     * the same wood. Empty for any other order.
     */
    public static MaterialStore storeFor(ServerLevel level, WorkOrder o) {
        Optional<Tribe> t = tribeOf(level.getServer(), o);
        if (t.isEmpty()) return MaterialStore.chain(List.of());
        MaterialStore exact = Building.storeOf(stores(level, t.get()));
        return new MaterialStore() {
            @Override
            public int count(String itemId) {
                String sub = HutRules.substitute(itemId);
                return exact.count(itemId) + (sub == null ? 0 : exact.count(sub));
            }

            @Override
            public int take(String itemId, int n) {
                int got = exact.take(itemId, n);
                String sub = HutRules.substitute(itemId);
                if (got < n && sub != null) got += exact.take(sub, n - got);
                return got;
            }
        };
    }

    // ---- the ground ---------------------------------------------------------------------------------------------

    /** Ground a hut may replace: air, plants, snow, fluids and natural terrain. Player-built blocks never are. */
    public static boolean clearable(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(HUT_CLEARABLE) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)
                || s.is(BlockTags.LEAVES) || s.is(BlockTags.SNOW);
    }

    /** May a tribe hut's builder replace this block? The block the plan wants there already counts as settled. */
    public static boolean mayReplace(ServerLevel level, BlockPos pos) {
        return clearable(level.getBlockState(pos));
    }

    static boolean inClaim(MinecraftServer server, Tribe t, ServerLevel level, BlockPos pos) {
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), pos);
        return owner.isPresent() && (owner.get().equals(land) || Tribes.friendly(server, t.chief(), owner.get()));
    }

    /** Every block the hut covers, in the world, for the given origin and turns. */
    public static List<BlockPos> footprint(Blueprint bp, BlockPos origin, int turns) {
        WorkOrder tmp = new WorkOrder(UUID.randomUUID(), Owner.player(new UUID(0, 0)), "", "",
                origin.getX(), origin.getY(), origin.getZ(), turns, true);
        List<BlockPos> out = new ArrayList<>();
        for (Blueprint.Placement p : Building.steps(bp, turns)) out.add(Building.posOf(tmp, p));
        return out;
    }

    public static Optional<HutRules.Refusal> siteRefusal(ServerLevel level, Tribe t, Blueprint bp, BlockPos origin, int turns) {
        List<int[]> cells = new ArrayList<>();
        for (BlockPos p : footprint(bp, origin, turns)) cells.add(new int[]{p.getX(), p.getY(), p.getZ()});
        MinecraftServer server = level.getServer();
        return HutRules.siteRefusal(cells,
                c -> inClaim(server, t, level, new BlockPos(c[0], c[1], c[2])),
                c -> clearable(level.getBlockState(new BlockPos(c[0], c[1], c[2]))));
    }

    // ---- planning -----------------------------------------------------------------------------------------------

    /** Only the chief plans huts (spec, "Teams"). */
    static boolean mayPlan(ServerPlayer p, Tribe t) {
        return t.chief().equals(p.getUUID());
    }

    /**
     * "Plan" on the Huts tab: hands the chief a Hut Stake for this hut. Returns false, with a chat line, if the hut
     * can't be planned now.
     */
    public static boolean plan(ServerPlayer p, UUID tribe, String hutId) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribe);
        Optional<HutKind> k = HutKind.parse(hutId);
        if (t.isEmpty() || k.isEmpty() || !mayPlan(p, t.get()) || blueprint(k.get()).isEmpty()) return false;
        Optional<HutRules.Refusal> no = HutRules.planRefusal(TribeRoles.work(p.server, t.get()).huts(), k.get(), t.get().food());
        if (no.isPresent()) {
            p.sendSystemMessage(Component.literal(describe(no.get())).withStyle(ChatFormatting.RED));
            return false;
        }
        ItemStack stake = new ItemStack(HUT_STAKE.get());
        stake.set(STAKE.get(), new Stake(k.get().id(), tribe, 0));
        if (!p.getInventory().add(stake)) p.drop(stake, false);
        p.sendSystemMessage(Component.literal("Hut Stake: " + k.get().title() + ". Sneak-use to turn, use on the ground to confirm.")
                .withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** Staking: the checks again, the food, the work order and the plan. Returns the order if the hut went down. */
    public static Optional<WorkOrder> stake(ServerPlayer p, Stake s, BlockPos origin) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(s.tribe());
        Optional<HutKind> k = s.kind();
        if (t.isEmpty() || k.isEmpty()) return Optional.empty();
        if (!mayPlan(p, t.get())) {
            p.displayClientMessage(Component.literal("Only the chief plans huts").withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        Optional<Blueprint> bp = blueprint(k.get());
        if (bp.isEmpty()) return Optional.empty();
        ServerLevel level = p.serverLevel();
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t.get());
        Optional<HutRules.Refusal> no = HutRules.planRefusal(w.huts(), k.get(), t.get().food());
        if (no.isEmpty()) no = siteRefusal(level, t.get(), bp.get(), origin, s.turns());
        if (no.isPresent()) {
            p.displayClientMessage(Component.literal(describe(no.get())).withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(t.get().id()), k.get().blueprint(), level.dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ(), s.turns(), false);
        if (WorkData.get(p.server).board().add(o, MIN_SPACING).isPresent()) {
            p.displayClientMessage(Component.literal("Another plan starts right here").withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        WorkData.get(p.server).setDirty();
        TribeSavedData.get(p.server).put(t.get().spendFood(k.get().food()));
        data.put(w.withHut(new HutPlan(k.get(), o.id(), false)));
        level.playSound(null, origin, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 1, 1);
        int total = bp.get().cost().values().stream().mapToInt(Integer::intValue).sum();
        p.sendSystemMessage(Component.literal(k.get().title() + " staked. Builders take its " + total
                + " blocks from the Totem's stores; planks also pay for slabs and fences.").withStyle(ChatFormatting.GOLD));
        return Optional.of(o);
    }

    /** Cancels the hut being built; its food comes back. Placed blocks stay. Only the chief may cancel. */
    public static boolean cancel(ServerPlayer p, UUID tribe, UUID order) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribe);
        if (t.isEmpty() || !mayPlan(p, t.get())) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t.get());
        Optional<HutPlan> plan = w.huts().stream().filter(h -> h.order().equals(order) && !h.done()).findFirst();
        if (plan.isEmpty()) return false;
        WorkData.get(p.server).board().get(order).ifPresent(WorkOrder::cancel);
        WorkData.get(p.server).setDirty();
        data.put(w.withoutHut(order));
        Tribes.storeFood(p.server, tribe, plan.get().kind().food());
        return true;
    }

    // ---- finishing ----------------------------------------------------------------------------------------------

    /** Finished huts are checked for damage every this many checks (40 ticks each). */
    static final int INTACT_EVERY = 5;
    /** Share of a hut's blocks gone before it stops working. Smaller damage is just patched by the builders. */
    public static final double WRECKED_SHARE = 0.25;
    private static int checks;

    static void checkDone(MinecraftServer server) {
        var board = WorkData.get(server).board();
        boolean intactCheck = ++checks % INTACT_EVERY == 0;
        for (Tribe t : TribeSavedData.get(server).all()) {
            TribeWork w = TribeRoles.work(server, t);
            for (HutPlan h : w.huts()) {
                if (h.done()) {
                    board.get(h.order()).ifPresent(o -> {
                        ServerLevel level = levelOf(server, o);
                        if (level == null) return;
                        douse(level, o);
                        if (intactCheck) checkIntact(server, level, t, h, o);
                    });
                    continue;
                }
                Optional<WorkOrder> o = board.get(h.order());
                if (o.isEmpty() || o.get().status() == WorkOrder.Status.CANCELLED) {
                    TribeWorkData.get(server).put(w.withoutHut(h.order()));
                } else if (o.get().status() == WorkOrder.Status.DONE) {
                    finish(server, t, h);
                }
            }
        }
    }

    static ServerLevel levelOf(MinecraftServer server, WorkOrder o) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(o.dimension())) return l;
        return null;
    }

    /** The blueprint's blocks in place for this order (air steps left out). */
    static List<BlockPos> hutBlocks(WorkOrder o) {
        List<BlockPos> out = new java.util.ArrayList<>();
        dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).ifPresent(bp -> {
            for (var p : dev.primordia.neoforge.work.Building.steps(bp, o.turns()))
                if (!p.isAir()) out.add(dev.primordia.neoforge.work.Building.posOf(o, p));
        });
        return out;
    }

    /**
     * Members put out fire on and around a finished hut (tribe land stops explosions, not fire, and huts are wood).
     * Like MineColonies' citizens and Banished's well, the settlement looks after its own buildings.
     */
    static void douse(ServerLevel level, WorkOrder o) {
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        if (!level.isLoaded(origin)) return;
        for (BlockPos p : hutBlocks(o)) {
            if (!level.isLoaded(p)) continue;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos n = p.relative(d);
                if (level.getBlockState(n).is(net.minecraft.tags.BlockTags.FIRE)) level.removeBlock(n, false);
            }
        }
    }

    /**
     * A finished hut that lost blocks (fire, a mob, a player with rights) goes back to the builders, who patch it from
     * the Totem's stores like MineColonies' repair jobs. With a quarter or more gone it stops working until repaired,
     * as a burnt-down building in Banished stops giving its benefit.
     */
    static void checkIntact(MinecraftServer server, ServerLevel level, Tribe t, HutPlan h, WorkOrder o) {
        List<BlockPos> blocks = hutBlocks(o);
        if (blocks.isEmpty()) return;
        int gone = 0;
        for (BlockPos p : blocks) {
            if (!level.isLoaded(p)) return;
            if (level.getBlockState(p).isAir() || level.getBlockState(p).is(net.minecraft.tags.BlockTags.FIRE)) gone++;
        }
        if (gone == 0) return;
        o.reopen();
        WorkData.get(server).setDirty();
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (gone < blocks.size() * WRECKED_SHARE) return;
        TribeSavedData.get(server).put(t.withHutLost(h.kind()));
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(t).withHut(h.damaged()));
        if (chief != null) chief.sendSystemMessage(Component.literal("The " + t.name() + "'s " + h.kind().title()
                + " is wrecked and stops working until your builders repair it.").withStyle(ChatFormatting.RED));
        TribeRoles.recheck(server, TribeSavedData.get(server).get(t.id()).orElse(t));
    }

    /** A hut is up: caps, the claim, the tools, the chief's DNA and a chat line. A repaired hut only gets its bonus back. */
    public static void finish(MinecraftServer server, Tribe t, HutPlan h) {
        Tribe done = t.withHutFinished(h.kind());
        if (h.repairing()) {
            TribeSavedData.get(server).put(done);
            TribeWorkData data = TribeWorkData.get(server);
            data.put(data.of(done).withHut(h.finished()));
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            if (chief != null) chief.sendSystemMessage(Component.literal("The " + t.name() + "'s " + h.kind().title()
                    + " is repaired.").withStyle(ChatFormatting.GREEN));
            TribeRoles.recheck(server, done);
            return;
        }
        TribeSavedData.get(server).put(done);
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(done).withHut(h.finished()));
        if (done.claimRadius() > t.claimRadius()) {
            Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
            for (ChunkRef c : TribeRules.claimChunks(t.totem().dim(), t.totem().x(), t.totem().z(), done.claimRadius()))
                Claims.claim(server, c, land, 0, t.chief());
        }
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null) {
            Progression.giveDna(chief, HutRules.FINISHED_HUT_DNA, "built a " + h.kind().title());
            String tools = String.join(" and ", h.kind().tools().stream().map(r -> r + "s").toList());
            chief.sendSystemMessage(Component.literal("The " + t.name() + " finished a " + h.kind().title() + ": " + h.kind().effect()
                    + ". Its tools help your " + tools + ".").withStyle(ChatFormatting.GOLD));
        }
        TribeRoles.recheck(server, done);
    }
}
