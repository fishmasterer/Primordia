package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.Weapon;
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

    /**
     * What a Hut Stake is for: the hut, the tribe, how it is set ({@code turns}: quarter turns plus
     * {@link Blueprint#MIRROR} when flipped) and which of the hut's styles. Stakes from before styles read as style 0.
     */
    public record Stake(String hut, UUID tribe, int turns, int style, boolean paid) {
        public static final com.mojang.serialization.Codec<Stake> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                com.mojang.serialization.Codec.STRING.fieldOf("hut").forGetter(Stake::hut),
                UUIDUtil.CODEC.fieldOf("tribe").forGetter(Stake::tribe),
                com.mojang.serialization.Codec.INT.fieldOf("turns").forGetter(Stake::turns),
                com.mojang.serialization.Codec.INT.optionalFieldOf("style", 0).forGetter(Stake::style),
                com.mojang.serialization.Codec.BOOL.optionalFieldOf("paid", false).forGetter(Stake::paid)
        ).apply(i, Stake::new));
        public static final StreamCodec<io.netty.buffer.ByteBuf, Stake> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Stake::hut, UUIDUtil.STREAM_CODEC, Stake::tribe, ByteBufCodecs.VAR_INT, Stake::turns,
                ByteBufCodecs.VAR_INT, Stake::style, ByteBufCodecs.BOOL, Stake::paid, Stake::new);

        public Stake(String hut, UUID tribe, int turns) { this(hut, tribe, turns, 0, false); }

        /** A stake from the Totem's Plan button: staking it takes the hut's food. {@code paid} is a packed-up hut's. */
        public Stake(String hut, UUID tribe, int turns, int style) { this(hut, tribe, turns, style, false); }

        public Optional<HutKind> kind() { return HutKind.parse(hut); }

        /** The blueprint of the chosen style. */
        public Optional<Blueprint> blueprint() { return kind().flatMap(k -> Blueprints.get(k.style(style).blueprint())); }

        /** This stake for the camp it is used at: every hut in the sea is of coral and shell, and none on land. */
        Stake in(boolean sea) { return sea == (style == HutKind.REEF) ? this : new Stake(hut, tribe, turns, sea ? HutKind.REEF : 0, paid); }

        /** A quarter turn clockwise; a flip stays flipped. */
        public Stake turned() { return new Stake(hut, tribe, (Blueprint.quarterTurns(turns) + 1) % 4 | turns & Blueprint.MIRROR, style, paid); }

        /** Flipped left to right, or back. */
        public Stake flipped() { return new Stake(hut, tribe, turns ^ Blueprint.MIRROR, style, paid); }
    }

    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>, net.minecraft.core.component.DataComponentType<Stake>> STAKE =
            COMPONENTS.registerComponentType("hut_stake", b -> b.persistent(Stake.CODEC).networkSynchronized(Stake.STREAM_CODEC));

    public static final DeferredItem<HutStakeItem> HUT_STAKE = ITEMS.registerItem("hut_stake", HutStakeItem::new,
            new net.minecraft.world.item.Item.Properties().stacksTo(1));

    /**
     * The role tools members carry (design list, "Tribal tools and items"). Members draw them; they have no use of
     * their own, and sit in the creative Tools tab so they can be looked at and held.
     */
    static final List<DeferredItem<net.minecraft.world.item.Item>> TOOLS = new ArrayList<>();

    static {
        // 0.23.0: the Tribe Bow (a Watcher's, on a Guard Post) and the Trade Tally (a trader's, on a Job Board).
        // The club and axe come from their racks (brief T1); the spear rack stocks the old spear.
        for (String tool : List.of("tribe_basket", "tribe_mallet", "tribe_spear", "tribe_shield", "tribe_pack", "tribe_bow", "trade_tally",
                "tribe_club", "tribe_axe", "tribe_war_spear", "tribe_fishing_spear", "protest_sign"))
            TOOLS.add(ITEMS.registerSimpleItem(tool, new net.minecraft.world.item.Item.Properties().stacksTo(1)));
    }

    /** The role tool with this id ("tribe_spear"). */
    public static net.minecraft.world.item.Item tool(String id) {
        for (DeferredItem<net.minecraft.world.item.Item> t : TOOLS) if (t.getId().getPath().equals(id)) return t.get();
        throw new IllegalArgumentException("No tribe tool " + id);
    }

    /** Whether {@code s} is the role tool with this id. */
    public static boolean isTool(net.minecraft.world.item.ItemStack s, String id) {
        return s.is(tool(id));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() != net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            e.accept(HUT_STAKE.get());
            TOOLS.forEach(t -> e.accept(t.get()));
        });
        WorldClock.every(40, TribeHuts::checkDone);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(TribeHuts::packUpClick);
        HutRooms.register();
    }

    // ---- a camp left behind -------------------------------------------------------------------------------------

    /** A hut this many chunks from the Totem is of an old camp, even if a teammate's land lies round it now. More than a Capital reaches. */
    static final int OLD_CAMP = 9;

    /**
     * Whether a hut stands at a camp the tribe has left: its Totem was raised on another Nest, and the hut is off its land.
     * Worked out from where things stand, so it holds in worlds from before this was known, and ends if the Totem goes back.
     * Such a hut keeps what it gave the tribe, takes up none of the limit, and goes up again by the Totem for no food.
     */
    public static boolean leftBehind(MinecraftServer server, Tribe t, HutPlan h) {
        WorkOrder o = WorkData.get(server).board().get(h.order()).orElse(null);
        if (o == null) return false;
        if (!o.dimension().equals(t.totem().dim())) return true;
        ServerLevel level = levelOf(server, o);
        if (level == null) return true;
        int out = Math.max(Math.abs((o.x() >> 4) - (t.totem().x() >> 4)), Math.abs((o.z() >> 4) - (t.totem().z() >> 4)));
        if (out <= t.claimRadius()) return false; // by the Totem, whoever has taken the chunk since
        return out >= OLD_CAMP || !inClaim(server, t, level, new BlockPos(o.x(), o.y(), o.z()));
    }

    /** The tribe's huts at its camp of now, whatever state they are in. */
    static List<HutPlan> here(MinecraftServer server, Tribe t) {
        return TribeRoles.work(server, t).huts().stream().filter(h -> !leftBehind(server, t, h)).toList();
    }

    /** A hut of this kind left at an old camp, one that stood before one that was never finished. */
    static Optional<HutPlan> waiting(MinecraftServer server, Tribe t, HutKind k) {
        return TribeRoles.work(server, t).huts().stream().filter(h -> h.kind() == k && leftBehind(server, t, h))
                .min(java.util.Comparator.comparing(h -> !h.done() && !h.repairing()));
    }

    /** Whether an open order is for a hut at a camp its tribe has left: no builder walks back to it. */
    public static boolean abandoned(MinecraftServer server, WorkOrder o) {
        return tribeOf(server, o).filter(t -> TribeMove.underway(server, t.id())).isPresent() || tribeOf(server, o).flatMap(t -> TribeRoles.work(server, t).huts().stream().filter(h -> h.order().equals(o.id())).findFirst()
                .filter(h -> leftBehind(server, t, h))).isPresent();
    }

    /**
     * Lets go of a hut at an old camp as its like is raised by the Totem. What stands there stays, all of it. The tribe has
     * the hut's effect back when the new one stands.
     */
    static Tribe letGo(MinecraftServer server, Tribe t, HutPlan h) {
        WorkData.get(server).board().get(h.order()).ifPresent(WorkOrder::retire);
        WorkData.get(server).setDirty();
        Tribe now = h.done() ? t.withHutLost(h.kind()) : t;
        TribeSavedData.get(server).put(now);
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(now).withoutHut(h.order()));
        return now;
    }

    /** Has the builders raise a hut left at an old camp again at {@code origin}, for no food. False if another plan starts there. */
    static boolean raise(MinecraftServer server, ServerLevel level, Tribe t, HutPlan h, BlockPos origin) {
        WorkOrder was = WorkData.get(server).board().get(h.order()).orElseThrow();
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(t.id()), was.blueprint(), level.dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ(), was.turns(), true);
        if (WorkData.get(server).board().add(o, MIN_SPACING).isPresent()) return false;
        Tribe now = letGo(server, t, h);
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(now).withHut(new HutPlan(h.kind(), o.id(), false, h.done() || h.repairing(), h.helped())));
        Blueprints.get(o.blueprint()).ifPresent(bp -> Building.clearTrees(level, bp, origin, o.turns()));
        TribeRoles.recheck(server, now);
        return true;
    }

    /** A packed hut whose Totem came back to the same land goes up again where it stood. */
    static void backUp(MinecraftServer server, UUID tribe, HutPlan h) {
        WorkData.get(server).board().get(h.order()).ifPresent(WorkOrder::reopen);
        WorkData.get(server).setDirty();
        if (!h.done()) return;
        Tribe now = TribeSavedData.get(server).get(tribe).orElseThrow().withHutLost(h.kind());
        TribeSavedData.get(server).put(now);
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(now).withHut(h.damaged()));
        TribeRoles.recheck(server, now);
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    public static Optional<Blueprint> blueprint(HutKind k) {
        return Blueprints.get(k.blueprint());
    }

    /** One card of the Huts tab. {@code food} is what it costs now, with the {@code helped} wood and stone there is enough of. {@code need} and {@code missing} are the first style's; each style has its own list. */
    public record HutCard(String hut, String title, String effect, int built, int limit, int food, int helped,
                          Map<String, Integer> need, Map<String, Integer> missing, Optional<String> refusal, List<StyleCard> styles) {}

    /**
     * One style of a hut: its name and materials as the stores pay for them (hut paint counted as oak planks), with how
     * many of each the stores hold now.
     */
    public record StyleCard(String name, Map<String, Integer> need, Map<String, Integer> have, Map<String, Integer> missing) {}

    /** The hut being built, for the strip under the cards. */
    public record HutProgress(String hut, UUID order, int placed, int total, int builders, String waitingFor) {}

    /** What a hut costs this tribe in food: the Armoury costs less with a Great Bone at the Totem (docs/home-finds.md). */
    public static int food(MinecraftServer server, UUID tribe, HutKind k) {
        return k.food() - discount(server, tribe, k);
    }

    /** Food off a hut's price, so a check against the full price can be made with the tribe's food plus this. */
    static int discount(MinecraftServer server, UUID tribe, HutKind k) {
        return (k == HutKind.ARMOURY || k.rack()) && dev.primordia.neoforge.home.HomeGreatBone.has(server, tribe) ? dev.primordia.core.home.HomeFinds.GREAT_BONE_RACKS : 0;
    }

    public static List<HutCard> cards(MinecraftServer server, UUID tribe) { return cards(server, tribe, null); }

    /** The cards as {@code p} sees them: the wood and stone they carry count towards a hut. */
    public static List<HutCard> cards(MinecraftServer server, UUID tribe, @org.jetbrains.annotations.Nullable ServerPlayer p) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return List.of();
        ServerLevel level = Tribes.levelOf(server, t.get());
        Map<String, Integer> have = level == null ? Map.of() : stock(level, t.get());
        List<HutCard> out = new ArrayList<>();
        boolean sea = level != null && SeaCamp.at(level, t.get());
        List<HutPlan> here = here(server, t.get());
        // A kind no longer planned still has its card while one from an old camp waits.
        for (HutKind k : HutKind.values()) {
            if (!HutKind.PLANNED.contains(k) && waiting(server, t.get(), k).isEmpty()) continue;
            if (sea && !dev.primordia.core.tribe.ReefHut.may(k)) continue;
            List<StyleCard> styles = new ArrayList<>();
            for (HutKind.Style st : sea ? List.of(k.style(HutKind.REEF)) : k.styles()) {
                Optional<Blueprint> bp = Blueprints.get(st.blueprint());
                if (bp.isEmpty()) continue;
                Map<String, Integer> need = new TreeMap<>(); // food is the Tribe's only price: no blocks to bring
                Map<String, Integer> held = new TreeMap<>();
                for (String id : need.keySet()) {
                    String sub = HutRules.substitute(id);
                    held.put(id, have.getOrDefault(id, 0) + (sub == null ? 0 : have.getOrDefault(sub, 0)));
                }
                styles.add(new StyleCard(st.name(), need, held, HutRules.missing(need, have)));
            }
            Map<String, Integer> need = styles.isEmpty() ? new TreeMap<>() : styles.get(0).need();
            boolean free = waiting(server, t.get(), k).isPresent();
            int helped = free || p == null ? 0 : HutHelp.ready(p, t.get(), k);
            out.add(new HutCard(k.id(), k.title(), sea ? k.effectAtSea() : k.effect(), HutRules.built(here, k), k.limit(), free ? 0 : food(server, tribe, k) - HutRules.off(k, helped), helped, need,
                    HutRules.missing(need, have), HutRules.planRefusal(here, k, free ? Integer.MAX_VALUE : t.get().food() + discount(server, tribe, k) + HutRules.off(k, helped)).map(TribeHuts::describe), styles));
        }
        return out;
    }

    public static Optional<HutProgress> progress(MinecraftServer server, UUID tribe) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return Optional.empty();
        Optional<HutPlan> p = HutRules.building(here(server, t.get()));
        if (p.isEmpty()) return Optional.empty();
        var board = WorkData.get(server).board();
        Optional<WorkOrder> o = board.get(p.get().order());
        int total = o.flatMap(x -> Blueprints.get(x.blueprint())).or(() -> blueprint(p.get().kind())).map(bp -> bp.cells().size()).orElse(0);
        // Repairs and re-placed blocks count as work too, so the count can pass the hut's size: never show 76/75.
        return Optional.of(new HutProgress(p.get().kind().id(), p.get().order(), Math.min(total, o.map(WorkOrder::placed).orElse(0)), total,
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

    // ---- suggested spots ----------------------------------------------------------------------------------------

    /** Suggested spots sit on rings this far from the Totem, eight to a ring. */
    static final int[] RINGS = {7, 9, 11};
    /** At most this many suggestions show. */
    public static final int MAX_SUGGESTIONS = 4;
    /** Aiming this close (blocks, flat) to a suggestion snaps the stake onto it. */
    public static final double SNAP = 2.5;

    /**
     * Good spots for a hut around the Totem, as Spore's tribes set their huts around the chief's: on rings around
     * the Totem, where every block of the hut is clear natural ground and most of its floor stands on solid ground,
     * away from the Totem, from {@code taken} (other plans' origins) and from each other. Same answer on the client
     * (the gold markers) and the server (the snap), as both only read the blocks.
     */
    public static List<BlockPos> suggestions(net.minecraft.world.level.Level level, BlockPos totem, Blueprint bp, int turns, List<BlockPos> taken) {
        List<BlockPos> out = new ArrayList<>();
        int reach = Math.max(bp.sizeX(), bp.sizeZ()) + 1;
        // Under a roof or a mountain the highest block is not the camp's floor: the rooms round the Totem are.
        if (CampGround.covered(level, totem)) return inside(level, totem, bp, turns, taken, reach);
        for (int r : RINGS) {
            for (int a = 0; a < 8 && out.size() < MAX_SUGGESTIONS; a++) {
                double ang = Math.PI / 4 * a + (r == RINGS[1] ? Math.PI / 8 : 0);
                int x = totem.getX() + (int) Math.round(r * Math.cos(ang)), z = totem.getZ() + (int) Math.round(r * Math.sin(ang));
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
                if (Math.abs(y - totem.getY()) > 4) continue;
                BlockPos at = new BlockPos(x, y, z);
                if (near(at, out, reach) || near(at, taken, reach) || onHallGround(totem, bp, at, turns)) continue;
                if (fits(level, bp, at, turns)) out.add(at);
            }
        }
        return out;
    }

    /** Whether a hut would stand where the town's Hall goes up one day, with the Hall block anywhere beside the Totem. */
    public static boolean onHallGround(BlockPos totem, Blueprint bp, BlockPos origin, int turns) {
        int by = dev.primordia.neoforge.civ.Towns.HALL_BY_TOTEM;
        for (BlockPos c : footprint(bp, origin, turns)) {
            int x = c.getX() - totem.getX(), z = c.getZ() - totem.getZ();
            if (x >= dev.primordia.core.civ.CityGrid.HALL_X0 - by && x <= dev.primordia.core.civ.CityGrid.HALL_X1 + by
                    && z >= dev.primordia.core.civ.CityGrid.HALL_Z0 - by && z <= dev.primordia.core.civ.CityGrid.HALL_Z1 + by) return true;
        }
        return false;
    }

    /** How far above or below the Totem a room may lie for its floor to be suggested. */
    static final int ROOM_RISE = 12;

    /**
     * Suggested spots for a camp under cover: on the floors that can be walked to from the Totem, or carved into the
     * rock beside them, and always with the hut's doorway on such a floor.
     */
    private static List<BlockPos> inside(net.minecraft.world.level.Level level, BlockPos totem, Blueprint bp, int turns, List<BlockPos> taken, int apart) {
        List<BlockPos> out = new ArrayList<>();
        CampGround.Reach rooms = CampGround.look(level, totem, RINGS[RINGS.length - 1] + apart);
        for (int r : RINGS) {
            for (int a = 0; a < 16 && out.size() < MAX_SUGGESTIONS; a++) {
                double ang = Math.PI / 8 * a;
                BlockPos cell = new BlockPos(totem.getX() + (int) Math.round(r * Math.cos(ang)), totem.getY(), totem.getZ() + (int) Math.round(r * Math.sin(ang)));
                BlockPos at = rooms.level(cell, ROOM_RISE).orElse(cell);
                if (near(at, out, apart) || near(at, taken, apart)) continue;
                if (fits(level, bp, at, turns) && wayIn(rooms, bp, at, turns)) out.add(at);
            }
        }
        return out;
    }

    /**
     * Whether the hut's doorway opens on a floor that can be walked to. Its doorways are the open floor cells at its
     * edge; a hut with none (a rack, a stand) only needs such a floor beside it.
     */
    static boolean wayIn(CampGround.Reach rooms, Blueprint bp, BlockPos origin, int turns) {
        java.util.Set<BlockPos> floor = new java.util.HashSet<>();
        List<BlockPos> doors = new ArrayList<>(), edge = new ArrayList<>();
        for (Blueprint.Placement p : Building.steps(bp, turns)) if (p.y() == 0) floor.add(origin.offset(p.x(), 0, p.z()));
        for (Blueprint.Placement p : Building.steps(bp, turns)) {
            if (p.y() != 0) continue;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos out = origin.offset(p.x(), 0, p.z()).relative(d);
                if (floor.contains(out)) continue;
                edge.add(out);
                if (p.isAir()) doors.add(out);
            }
        }
        for (BlockPos out : doors.isEmpty() ? edge : doors) if (rooms.level(out, 1).isPresent()) return true;
        return false;
    }

    private static boolean near(BlockPos p, List<BlockPos> others, int d) {
        for (BlockPos o : others) if (Math.abs(o.getX() - p.getX()) < d && Math.abs(o.getZ() - p.getZ()) < d) return true;
        return false;
    }

    /** Whether this is a hut of the sea floor, which stands in water as others stand in air. */
    static boolean reef(Blueprint bp) { return bp.cells().stream().anyMatch(c -> c.id().equals("minecraft:water")); }

    /** What keeps a hut off a place that is pointed at, by the key of the words that say so. */
    public enum Trouble { OUTSIDE, BUILT, WATER, STEEP;
        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /**
     * What is wrong with a place for a hut, or nothing: a cell off the land, something built in the way, water (or none, for a hut of the sea), or less than three in four
     * floor cells on solid ground. Both sides ask this, the screen for its words and the server before it builds.
     */
    public static Optional<Trouble> trouble(net.minecraft.world.level.Level level, Blueprint bp, BlockPos origin, int turns, java.util.function.Predicate<BlockPos> land) {
        int floor = 0, solid = 0;
        boolean built = false, wet = false, reef = reef(bp);
        for (BlockPos p : footprint(bp, origin, turns)) {
            if (!level.isLoaded(p) || !land.test(p)) return Optional.of(Trouble.OUTSIDE);
            BlockState s = level.getBlockState(p);
            built |= !clearable(s);
            wet |= s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) != reef || !s.getFluidState().isEmpty() && !reef;
            if (p.getY() == origin.getY()) {
                floor++;
                BlockState under = level.getBlockState(p.below());
                if (under.isSolid() && under.getFluidState().isEmpty()) solid++;
            }
        }
        if (built) return Optional.of(Trouble.BUILT);
        if (wet) return Optional.of(Trouble.WATER);
        return floor > 0 && solid * 4 >= floor * 3 ? Optional.empty() : Optional.of(Trouble.STEEP);
    }

    /** Every cell clear, none of it over liquid, and at least three in four floor cells on solid ground. */
    public static boolean fits(net.minecraft.world.level.Level level, Blueprint bp, BlockPos origin, int turns) {
        return trouble(level, bp, origin, turns, p -> true).isEmpty();
    }

    /** How far down the ground is looked for under a tree or a building. */
    private static final int DEEP = 32;

    /**
     * Where a hut's anchor goes for its middle to be over a block that is pointed at: on the natural ground there, under any tree, and under
     * anything built, so that what is built shows as in the way. A hut of the sea goes to the bottom.
     */
    public static BlockPos under(net.minecraft.world.level.Level level, Blueprint bp, BlockPos pointed, int turns) {
        BlockPos.MutableBlockPos at = pointed.mutable();
        boolean sea = reef(bp);
        for (int i = 0; i < DEEP; i++, at.move(0, -1, 0)) {
            BlockState s = level.getBlockState(at);
            boolean ground = s.is(HUT_CLEARABLE) && s.isSolidRender(level, at) || s.is(net.minecraft.world.level.block.Blocks.DIRT_PATH) || s.is(net.minecraft.world.level.block.Blocks.FARMLAND);
            if (ground || !s.getFluidState().isEmpty() && !(sea && s.getFluidState().is(net.minecraft.tags.FluidTags.WATER))) break;
        }
        int y = at.getY() <= pointed.getY() - DEEP ? pointed.getY() + 1 : level.getFluidState(at).isEmpty() ? at.getY() + 1 : at.getY();
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1;
        for (BlockPos p : footprint(bp, BlockPos.ZERO, turns)) {
            x0 = Math.min(x0, p.getX());
            x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ());
            z1 = Math.max(z1, p.getZ());
        }
        return new BlockPos(pointed.getX() - Math.floorDiv(x0 + x1, 2), y, pointed.getZ() - Math.floorDiv(z0 + z1, 2));
    }

    /** The suggestion the player aims at, if one is within {@link #SNAP} blocks of the aimed origin. */
    public static Optional<BlockPos> snap(BlockPos aimed, List<BlockPos> suggestions) {
        BlockPos best = null;
        double bestD = SNAP * SNAP;
        for (BlockPos s : suggestions) {
            double dx = s.getX() - aimed.getX(), dz = s.getZ() - aimed.getZ();
            if (dx * dx + dz * dz <= bestD && Math.abs(s.getY() - aimed.getY()) <= 2) {
                best = s;
                bestD = dx * dx + dz * dz;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Server side: the suggestions for a stake, other open plans of the world counted as taken. */
    public static List<BlockPos> suggestions(ServerLevel level, Stake s) {
        Optional<Tribe> t = TribeSavedData.get(level.getServer()).get(s.tribe());
        Optional<Blueprint> bp = s.blueprint();
        if (t.isEmpty() || bp.isEmpty() || !level.dimension().location().toString().equals(t.get().totem().dim())) return List.of();
        List<BlockPos> taken = new ArrayList<>();
        for (WorkOrder o : WorkData.get(level.getServer()).board().all())
            if (o.status().open()) taken.add(new BlockPos(o.x(), o.y(), o.z()));
        return suggestions(level, Tribes.totemPos(t.get()), bp.get(), s.turns(), taken);
    }

    /** One hut being built, for the ghost that stays up over the site. */
    public record Site(String blueprint, BlockPos origin, int turns, int placed, int total, String waitingFor) {}

    /** A tribe's open hut orders. */
    public static List<Site> sites(MinecraftServer server, Tribe t) {
        List<Site> out = new ArrayList<>();
        var board = WorkData.get(server).board();
        for (HutPlan h : TribeRoles.work(server, t).huts()) {
            if (h.done()) continue;
            Optional<WorkOrder> o = board.get(h.order());
            if (o.isEmpty() || !o.get().status().open()) continue;
            int total = Blueprints.get(o.get().blueprint()).map(bp -> bp.cells().size()).orElse(0);
            out.add(new Site(o.get().blueprint(), new BlockPos(o.get().x(), o.get().y(), o.get().z()), o.get().turns(),
                    Math.min(total, o.get().placed()), total, o.get().waitingFor()));
        }
        return out;
    }

    // ---- planning -----------------------------------------------------------------------------------------------

    /** Only the chief plans huts (spec, "Teams"). */
    static boolean mayPlan(ServerPlayer p, Tribe t) {
        return t.chief().equals(p.getUUID());
    }

    /** Staking: the checks again, the food, the work order and the plan. Returns the order if the hut went down. */
    public static Optional<WorkOrder> stake(ServerPlayer p, Stake as, BlockPos origin) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(as.tribe());
        Stake s = t.map(x -> as.in(CampGround.wet(p.serverLevel(), Tribes.totemPos(x)))).orElse(as);
        Optional<HutKind> k = s.kind();
        if (t.isEmpty() || k.isEmpty()) return Optional.empty();
        if (!mayPlan(p, t.get())) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.tribe_huts.only_chief_plans_huts");
            return Optional.empty();
        }
        if (s.style() != HutKind.REEF && CampGround.wet(p.serverLevel(), Tribes.totemPos(t.get())) || s.style() == HutKind.REEF && !dev.primordia.core.tribe.ReefHut.may(k.get())) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.tribe_huts.not_in_the_sea", k.get().title());
            return Optional.empty();
        }
        Optional<Blueprint> bp = s.blueprint();
        if (bp.isEmpty()) return Optional.empty();
        ServerLevel level = p.serverLevel();
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t.get());
        // A packed-up hut, or one left at an old camp, was paid for when it was first staked: no food, only the limit and one hut at a time.
        Optional<HutPlan> left = s.paid() ? Optional.empty() : waiting(p.server, t.get(), k.get());
        boolean free = s.paid() || left.isPresent(), stood = s.paid() || left.filter(h -> h.done() || h.repairing()).isPresent();
        int helped = free ? 0 : HutHelp.ready(p, t.get(), k.get()), price = free ? 0 : food(p.server, t.get().id(), k.get()) - HutRules.off(k.get(), helped);
        Optional<HutRules.Refusal> no = HutRules.planRefusal(here(p.server, t.get()), k.get(), free ? Integer.MAX_VALUE : t.get().food() + k.get().food() - price);
        if (no.isEmpty()) no = siteRefusal(level, t.get(), bp.get(), origin, s.turns());
        if (no.isPresent()) {
            p.displayClientMessage(Component.literal(describe(no.get())).withStyle(ChatFormatting.RED), true);
            return Optional.empty();
        }
        BlockPos totem = Tribes.totemPos(t.get());
        boolean blind = CampGround.covered(level, origin) && !wayIn(CampGround.look(level, totem, HutRules.FAR_DOOR), bp.get(), origin, s.turns());
        // The stake pays the food, less for wood and stone the chief brings, and the builders gather the rest themselves (free order).
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(t.get().id()), k.get().style(s.style()).blueprint(), level.dimension().location().toString(),
                origin.getX(), origin.getY(), origin.getZ(), s.turns(), true);
        if (WorkData.get(p.server).board().add(o, MIN_SPACING).isPresent()) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.tribe_huts.another_plan_starts_right");
            return Optional.empty();
        }
        WorkData.get(p.server).setDirty();
        if (left.isPresent()) w = data.of(letGo(p.server, t.get(), left.get()));
        if (!free) {
            TribeSavedData.get(p.server).put(t.get().spendFood(price));
            HutHelp.take(p, t.get(), k.get(), helped);
        }
        // A moved hut goes up as a repair: it gets its effect back when it stands, with no second first-build reward.
        data.put(w.withHut(new HutPlan(k.get(), o.id(), false, stood, left.map(HutPlan::helped).orElse(helped))));
        Building.clearTrees(level, bp.get(), origin, s.turns()); // the tribe fells the trees on the site first
        level.playSound(null, origin, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        if (free) Notify.news(p, Notify.Tone.NEWS, "tribe.tribe_huts.moved_builders_raise", k.get().title());
        else if (helped == 0) Notify.news(p, Notify.Tone.NEWS, "tribe.tribe_huts.staked_for_food_builders", k.get().title(), price);
        else Notify.news(p, Notify.Tone.NEWS, "tribe.tribe_huts.staked_helped." + helped, k.get().title(), price, HutRules.helpItems(k.get()));
        // Dug into rock with its doorway at a wall: it still goes up, but nobody can walk in until the chief digs to it.
        if (blind) Notify.news(p, Notify.Tone.NOTE, "tribe.tribe_huts.doorway_blocked", k.get().title());
        dev.primordia.neoforge.progress.DailyInstincts.record(p, dev.primordia.core.progress.Instincts.Kind.STAKE_HUT);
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
        refund(p, tribe, plan.get());
        return true;
    }

    /**
     * Gives back what a hut that won't be finished cost: the food, and the wood and stone put towards it. One that stood
     * before gives back only the least food it can have cost, or wood and stone could be turned into food by moving it.
     */
    private static void refund(ServerPlayer p, UUID tribe, HutPlan h) {
        Tribes.storeFood(p.server, tribe, food(p.server, tribe, h.kind()) - HutRules.off(h.kind(), h.repairing() ? HutRules.LOGS | HutRules.STONE : h.helped()));
        if (!h.repairing()) HutHelp.giveBack(p, h.kind(), h.helped());
    }

    // ---- moving -------------------------------------------------------------------------------------------------

    /** A second sneak-use within this many ticks packs the hut up (the first only asks). */
    static final int CONFIRM_TICKS = 100;

    private record Asked(UUID order, long at) {}
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Asked>> ASKED =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new java.util.HashMap<>()); // memory-only: which hut each chief was just asked about

    /** The tribe's hut (being built, standing or under repair) that has a block at {@code pos}. */
    public static Optional<HutPlan> hutAt(MinecraftServer server, Tribe t, ServerLevel level, BlockPos pos) {
        var board = WorkData.get(server).board();
        String dim = level.dimension().location().toString();
        for (HutPlan h : TribeRoles.work(server, t).huts()) {
            Optional<WorkOrder> o = board.get(h.order());
            if (o.isEmpty() || !o.get().dimension().equals(dim) || o.get().distanceSq(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) > 32 * 32) continue;
            if (hutBlocks(o.get()).contains(pos)) return Optional.of(h);
        }
        return Optional.empty();
    }

    /** The chief sneak-uses an empty hand on one of the tribe's huts: the first time asks, the second packs it up. */
    static void packUpClick(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || !(e.getLevel() instanceof ServerLevel level)) return;
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty()) return;
        Optional<HutPlan> h = hutAt(p.server, t.get(), level, e.getPos());
        if (h.isEmpty()) return;
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        Asked asked = ASKED.get().get(p.getUUID());
        long now = level.getGameTime();
        if (asked == null || !asked.order().equals(h.get().order()) || now - asked.at() > CONFIRM_TICKS) {
            ASKED.get().put(p.getUUID(), new Asked(h.get().order(), now));
            Notify.bar(p, Notify.Tone.NEWS, "tribe.tribe_huts.pack_up_ask", h.get().kind().title());
            return;
        }
        ASKED.get().remove(p.getUUID());
        packUp(p, t.get().id(), h.get().order());
    }

    /**
     * Packs a hut up so it can be staked somewhere else: its blocks come down, the tribe loses its effect, and the
     * chief gets a Hut Stake for the same hut, style and facing that costs no food (a hut still being built for the
     * first time gives its food back instead). Builders raise it again where it is staked. Returns the stake, or empty
     * with the reason sent to the player.
     */
    public static Optional<ItemStack> packUp(ServerPlayer p, UUID tribe, UUID order) {
        Optional<Tribe> t = TribeSavedData.get(p.server).get(tribe);
        if (t.isEmpty()) return Optional.empty();
        if (!mayPlan(p, t.get())) {
            Notify.bar(p, Notify.Tone.DANGER, "tribe.tribe_huts.only_chief_plans_huts");
            return Optional.empty();
        }
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t.get());
        Optional<HutPlan> plan = w.huts().stream().filter(h -> h.order().equals(order)).findFirst();
        Optional<WorkOrder> o = WorkData.get(p.server).board().get(order);
        if (plan.isEmpty() || o.isEmpty()) return Optional.empty();
        ServerLevel level = levelOf(p.server, o.get());
        if (level == null) return Optional.empty();
        HutKind k = plan.get().kind();
        int style = dev.primordia.core.tribe.ReefHut.kind(o.get().blueprint()).isPresent() ? HutKind.REEF : 0;
        for (int i = 0; i < k.styles().size(); i++) if (k.styles().get(i).blueprint().equals(o.get().blueprint())) style = i;
        boolean room = HutRooms.isRoom(o.get());
        if (!room) Building.takeDown(level, o.get()); // a room dug by hand stays as it is
        o.get().retire();
        WorkData.get(p.server).setDirty();
        Tribe now = plan.get().done() ? t.get().withHutLost(k) : t.get();
        TribeSavedData.get(p.server).put(now);
        data.put(data.of(now).withoutHut(order));
        TribeRoles.recheck(p.server, now);
        // A hut that never stood gets its food back and an ordinary stake, so it still earns its first-build reward.
        boolean stood = plan.get().done() || plan.get().repairing();
        if (!stood) refund(p, tribe, plan.get());
        ItemStack stake = new ItemStack(HUT_STAKE.get());
        stake.set(STAKE.get(), new Stake(k.id(), tribe, o.get().turns(), style, stood));
        if (!p.getInventory().add(stake.copy())) p.drop(stake.copy(), false);
        level.playSound(null, new BlockPos(o.get().x(), o.get().y(), o.get().z()), PrimordiaSounds.STAKE.get(), SoundSource.PLAYERS, 1, 0.8f);
        Notify.news(p, Notify.Tone.NEWS, room ? "tribe.hut_rooms.left" : "tribe.tribe_huts.packed_up", k.title());
        return Optional.of(stake);
    }

    /**
     * Whether the tribe can move a standing hut by itself: it is whole, nothing else is being built, a builder is there to
     * raise it again, and no chest or barrel in it holds anything that would spill.
     */
    public static boolean movable(MinecraftServer server, ServerLevel level, Tribe t, HutPlan h) {
        Optional<WorkOrder> o = WorkData.get(server).board().get(h.order());
        if (!h.done() || o.isEmpty() || o.get().status().open() || HutRooms.isRoom(o.get()) || HutRules.building(here(server, t)).isPresent()) return false;
        if (t.members().stream().noneMatch(m -> dev.primordia.core.sim.Roles.BUILDER.equals(m.role()))) return false;
        for (BlockPos p : hutBlocks(o.get()))
            if (!level.isLoaded(p) || level.getBlockEntity(p) instanceof net.minecraft.world.Container c && !c.isEmpty()) return false;
        return true;
    }

    /** Takes a {@link #movable} hut down and has the builders raise the same one at {@code origin}, for no food, as {@link #packUp} and a stake would. */
    public static boolean move(MinecraftServer server, ServerLevel level, Tribe t, HutPlan h, BlockPos origin) {
        var board = WorkData.get(server).board();
        WorkOrder was = board.get(h.order()).orElseThrow();
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(t.id()), was.blueprint(), was.dimension(), origin.getX(), origin.getY(), origin.getZ(), was.turns(), true);
        if (board.add(o, MIN_SPACING).isPresent()) return false;
        Building.takeDown(level, was);
        was.retire();
        WorkData.get(server).setDirty();
        Tribe now = t.withHutLost(h.kind());
        TribeSavedData.get(server).put(now);
        TribeWorkData data = TribeWorkData.get(server);
        data.put(data.of(now).withoutHut(h.order()).withHut(new HutPlan(h.kind(), o.id(), false, true, h.helped())));
        Blueprints.get(o.blueprint()).ifPresent(bp -> Building.clearTrees(level, bp, origin, o.turns()));
        TribeRoles.recheck(server, now);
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
            if (TribeMove.underway(server, t.id())) continue; // its huts are packed
            TribeWork w = TribeRoles.work(server, t);
            for (HutPlan h : w.huts()) {
                if (h.done()) {
                    if (leftBehind(server, t, h)) continue; // whatever becomes of an old camp, nobody mends it
                    board.get(h.order()).ifPresent(o -> {
                        ServerLevel level = levelOf(server, o);
                        if (level == null) return;
                        douse(level, t.id(), o);
                        if (HutRooms.isRoom(o)) {
                            if (intactCheck) HutRooms.check(level, t, h, o);
                            return;
                        }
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

    public static ServerLevel levelOf(MinecraftServer server, WorkOrder o) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(o.dimension())) return l;
        return null;
    }

    /** The blueprint's blocks in place for this order (air steps left out). */
    public static List<BlockPos> hutBlocks(WorkOrder o) {
        List<BlockPos> out = new java.util.ArrayList<>();
        dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).ifPresent(bp -> {
            for (var p : dev.primordia.neoforge.work.Building.steps(bp, o.turns()))
                // A block no longer in the game (datapack or mod removed) can never be put back: not counted.
                if (!p.isAir() && dev.primordia.neoforge.work.Building.stateOf(p.block()).isPresent())
                    out.add(dev.primordia.neoforge.work.Building.posOf(o, p));
        });
        return out;
    }

    /**
     * Members put out fire on and around a finished hut (tribe land stops explosions, not fire, and huts are wood).
     * Like MineColonies' citizens and Banished's well, the settlement looks after its own buildings. It goes out at once, so that
     * it can't spread; the citizens seen putting it out ({@code TownScenes.burned}) are for show.
     */
    public static void douse(ServerLevel level, java.util.UUID settlement, WorkOrder o) {
        BlockPos origin = new BlockPos(o.x(), o.y(), o.z());
        if (!level.isLoaded(origin)) return;
        List<BlockPos> was = new java.util.ArrayList<>();
        for (BlockPos p : hutBlocks(o)) {
            if (!level.isLoaded(p)) continue;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos n = p.relative(d);
                if (!level.getBlockState(n).is(net.minecraft.tags.BlockTags.FIRE)) continue;
                level.removeBlock(n, false);
                was.add(n);
            }
        }
        dev.primordia.neoforge.civ.TownScenes.burned(level, settlement, was);
    }

    /**
     * Raiders set one of the tribe's finished huts alight: {@link dev.primordia.core.tribe.RivalRules#TORCH_SHARE} of
     * its blocks burn away at once, top first, with fire left on what stands (the members douse it, see {@link #douse}).
     * That is enough to wreck it, so it stops working until the builders repair it from the Totem's stores. Returns the
     * hut's name, or empty if no finished hut stands in loaded land.
     */
    public static Optional<String> torch(MinecraftServer server, Tribe t) {
        var board = WorkData.get(server).board();
        List<HutPlan> standing = new java.util.ArrayList<>();
        for (HutPlan h : here(server, t)) if (h.done() && !h.repairing()) standing.add(h);
        java.util.Collections.shuffle(standing, new java.util.Random(server.overworld().getGameTime()));
        for (HutPlan h : standing) {
            Optional<WorkOrder> found = board.get(h.order());
            if (found.isEmpty()) continue;
            WorkOrder o = found.get();
            ServerLevel level = levelOf(server, o);
            if (level == null || HutRooms.isRoom(o)) continue; // the room is the chief's own work: it doesn't burn
            List<BlockPos> blocks = new java.util.ArrayList<>(hutBlocks(o));
            blocks.removeIf(p -> !level.isLoaded(p) || level.getBlockState(p).isAir() || level.getBlockEntity(p) != null);
            if (blocks.isEmpty()) continue;
            blocks.sort(java.util.Comparator.comparingInt((BlockPos p) -> -p.getY())); // the roof goes first
            int burn = Math.max(1, (int) Math.ceil(hutBlocks(o).size() * dev.primordia.core.tribe.RivalRules.TORCH_SHARE));
            for (int i = 0; i < Math.min(burn, blocks.size()); i++) {
                BlockPos p = blocks.get(i);
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.01);
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0.01);
                BlockPos below = p.below();
                if (i % 4 == 0 && level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP))
                    level.setBlock(p, net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
            level.playSound(null, new BlockPos(o.x(), o.y(), o.z()), net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, net.minecraft.sounds.SoundSource.HOSTILE, 1.5f, 0.8f);
            checkIntact(server, level, t, h, o);
            return Optional.of(h.kind().title());
        }
        return Optional.empty();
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
        if (chief != null) Notify.alert(chief, "tribe.tribe_huts.wrecked_stops_working_until", t.name(), h.kind().title());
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
            if (chief != null) Notify.event(chief, "tribe", "tribe.tribe_huts.repaired", t.name(), h.kind().title());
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
            Notify.event(chief, "tribe", "tribe.tribe_huts.finished_tools_help", t.name(), h.kind().title(), h.kind().effect(), tools);
        }
        TribeRoles.recheck(server, done);
    }
}
