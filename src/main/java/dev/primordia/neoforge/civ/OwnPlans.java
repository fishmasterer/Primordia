package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.OwnPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.WorkData;
import io.netty.buffer.ByteBuf;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A town's own buildings ({@link OwnPlan}). Somebody builds one by hand on a plot of the town, stands on it and has the
 * Town Blueprint's card copy it; from then on the citizens raise that kind of building to it. What already stands stays
 * as it is. The plan can be dropped again for the town's look.
 *
 * <p>A copied building is free but for the kind's price, so what is worth taking apart is left out of a plan: blocks of
 * metal and gems, ores, machines, and anything that falls, moves or holds something. A few fittings are let through by
 * the block tag {@code primordia:own_plan_fittings}, and {@code primordia:own_plan_never} keeps out what no rule catches.
 */
public final class OwnPlans {
    private OwnPlans() {}

    private static final TagKey<Block> FITTINGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "own_plan_fittings"));
    private static final TagKey<Block> NEVER = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "own_plan_never"));

    // ---- what is kept ---------------------------------------------------------------------------------------------

    /**
     * @param plans every plan still in use, by blueprint id
     * @param towns each town's plan for each kind, by {@link OwnPlan#slot}
     */
    record Kept(Map<String, OwnPlan> plans, Map<UUID, Map<String, String>> towns) {
        static final Codec<OwnPlan> PLAN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(OwnPlan::name),
                WorldCodecs.field(Codec.INT, "Size", CityPlan.PLOT).forGetter(OwnPlan::size),
                WorldCodecs.field(Codec.STRING.listOf(), "Palette", List.<String>of()).forGetter(OwnPlan::palette),
                WorldCodecs.field(Codec.STRING.listOf().listOf(), "Layers", List.<List<String>>of()).forGetter(OwnPlan::layers)
        ).apply(i, OwnPlan::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, PLAN), "Plans", Map.<String, OwnPlan>of()).forGetter(Kept::plans),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.map(Codec.STRING, Codec.STRING)), "Towns", Map.<UUID, Map<String, String>>of()).forGetter(Kept::towns)
        ).apply(i, Kept::new));
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_own_plans";
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.OWN_PLANS, Kept.CODEC, () -> new Kept(Map.of(), Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** A town's own plans: blueprint ids by {@link OwnPlan#slot}. */
    public static Map<String, String> of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, Map.of());
    }

    private static void set(MinecraftServer server, UUID town, Map<String, String> own) {
        Data.get(server).update(k -> new Kept(k.plans(), own.isEmpty() ? WorldCodecs.without(k.towns(), town) : WorldCodecs.with(k.towns(), town, own)));
    }

    /** Forgets plans no town uses and nothing stands in, and towns that are gone. */
    static void prune(MinecraftServer server) {
        TownSavedData towns = TownSavedData.get(server);
        Data data = Data.get(server);
        for (UUID t : List.copyOf(data.get().towns().keySet())) if (towns.get(t).isEmpty()) set(server, t, Map.of());
        Set<String> used = new HashSet<>();
        data.get().towns().values().forEach(m -> used.addAll(m.values()));
        for (WorkOrder o : WorkData.get(server).board().all()) {
            used.add(BuildingLevels.baseOf(o.blueprint()));
            towns.refitFrom(o.id()).map(BuildingLevels::baseOf).ifPresent(used::add);
        }
        List<String> gone = data.get().plans().keySet().stream().filter(id -> !used.contains(id)).toList();
        if (gone.isEmpty()) return;
        for (String id : gone) data.update(k -> new Kept(WorldCodecs.without(k.plans(), id), k.towns()));
        Blueprints.forgetOwn(gone);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Net.send(p, new Forget(gone));
    }

    // ---- clients ----------------------------------------------------------------------------------------------------

    /** Server to client: a plan, so ghosts and pictures of it can be drawn. */
    public record Show(OwnPlan plan) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "own_plan"));
        public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = ByteBufCodecs.fromCodec(Kept.PLAN).map(Show::new, Show::plan);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to client: plans nothing uses any more. */
    public record Forget(List<String> ids) implements CustomPacketPayload {
        public static final Type<Forget> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "own_plan_forget"));
        public static final StreamCodec<ByteBuf, Forget> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).map(Forget::new, Forget::ids);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The least ticks between two asks of one player: a copy reads a whole plot and goes to everyone. */
    private static final int WAIT = 40;
    private static final ServerScoped<Map<UUID, Long>> asked = ServerScoped.of(HashMap::new); // memory-only: a wait of two seconds

    /** Client to server, from the Town Blueprint's card: copy the building the player stands at as the plan for this kind, or drop the plan. */
    public record Ask(String kind, boolean copy) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "own_plan_ask"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(32), Ask::kind, ByteBufCodecs.BOOL, Ask::copy, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void payloads(PayloadRegistrar r) {
        r.playToClient(Show.TYPE, Show.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> Blueprints.own(msg.plan())));
        r.playToClient(Forget.TYPE, Forget.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> Blueprints.forgetOwn(msg.ids())));
        r.playToServer(Ask.TYPE, Ask.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            Optional<TownBuilding> kind = TownBuilding.byId(msg.kind());
            if (kind.isEmpty()) return;
            long now = p.server.getTickCount();
            Long last = asked.get().get(p.getUUID());
            if (last != null && now - last < WAIT) return;
            asked.get().put(p.getUUID(), now);
            if (msg.copy()) copy(p, kind.get());
            else drop(p, kind.get());
        }));
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            prune(e.getServer());
            Data.get(e.getServer()).get().plans().values().forEach(Blueprints::own);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Data.get(p.server).get().plans().values().forEach(plan -> Net.send(p, new Show(plan)));
        });
    }

    // ---- copying ----------------------------------------------------------------------------------------------------

    /** Copies what stands on the plot the player is on as their town's plan for a kind, and says how it went. Returns the plan. */
    public static Optional<OwnPlan> copy(ServerPlayer p, TownBuilding kind) {
        Optional<Town> led = Roles.townFor(p, TownRoles.Act.BUILD);
        if (led.isEmpty()) return no(p, "civ.own_plan.not_yours");
        if (!OwnPlan.may(kind)) return no(p, "civ.own_plan.spire", kind.displayName);
        Town town = led.get();
        // On a planet with the town's colony the plots are the colony's, one building to each.
        Optional<Outpost> colony = Outposts.here(p, p.serverLevel()).filter(o -> o.town().equals(town.id()));
        BlockPos hall = colony.map(Outposts::pos).orElseGet(() -> Towns.hallOf(town));
        int rings = colony.isPresent() ? ColonyRules.RINGS : Towns.size(p.server, town).rings;
        Optional<CityPlan.Plot> on = colony.isPresent() || p.serverLevel().dimension().location().toString().equals(town.hall().dim())
                ? TownBuildings.plotAt(hall, p.blockPosition(), rings) : Optional.empty();
        if (on.isEmpty()) return no(p, "civ.own_plan.no_plot");
        CityPlan.Plot plot = on.get();
        ServerLevel level = p.serverLevel();
        Map<Block, Integer> form = form(kind);

        boolean ward = colony.isEmpty() && TownForms.wardSized(kind) && plot.ward().isPresent() && plot.ward().get().stream().allMatch(q -> q.ex() < rings && q.ez() < rings)
                && plot.ward().get().stream().filter(q -> read(level, hall, q, false, kind, form).map(Read::plan).isPresent()).count() > 1;
        Optional<Read> read = read(level, hall, plot, ward, kind, form);
        if (read.isEmpty()) return no(p, "civ.own_plan.no_plot");
        if (read.get().plan() == null) return no(p, "civ.own_plan.nothing", OwnPlan.least(kind));
        if (kind == TownBuilding.HOUSE && read.get().plan().palette().stream().noneMatch(b -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(Blueprint.blockId(b))) instanceof BedBlock))
            return no(p, "civ.own_plan.bed");

        OwnPlan plan = read.get().plan();
        plan = new OwnPlan(town.name() + " " + kind.displayName, plan.size(), plan.palette(), plan.layers());
        String id = plan.id();
        OwnPlan kept = plan;
        Blueprints.own(kept);
        Data.get(p.server).update(k -> new Kept(WorldCodecs.with(k.plans(), id, kept), k.towns()));
        set(p.server, town.id(), WorldCodecs.with(of(p.server, town.id()), OwnPlan.slot(kind, ward), id));
        prune(p.server);
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) Net.send(o, new Show(kept));
        level.playSound(null, p.blockPosition(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, ward ? "civ.own_plan.copied_ward" : "civ.own_plan.copied", kind.displayName);
        if (!read.get().left().isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "civ.own_plan.left_out", names(read.get().left()));
        return Optional.of(kept);
    }

    /** Keeps a plan that a standing building was copied from ({@link HandBuilts}) without making it the town's plan for its kind. */
    static void keep(MinecraftServer server, OwnPlan plan) {
        String id = plan.id();
        Blueprints.own(plan);
        Data.get(server).update(k -> new Kept(WorldCodecs.with(k.plans(), id, plan), k.towns()));
        for (ServerPlayer o : server.getPlayerList().getPlayers()) Net.send(o, new Show(plan));
    }

    /** Goes back to the town's look for a kind. */
    public static boolean drop(ServerPlayer p, TownBuilding kind) {
        Optional<Town> led = Roles.townFor(p, TownRoles.Act.BUILD);
        if (led.isEmpty()) {
            no(p, "civ.own_plan.not_yours");
            return false;
        }
        Map<String, String> own = of(p.server, led.get().id());
        Map<String, String> next = WorldCodecs.without(WorldCodecs.without(own, OwnPlan.slot(kind, false)), OwnPlan.slot(kind, true));
        if (next.size() == own.size()) return false;
        set(p.server, led.get().id(), next);
        prune(p.server);
        Notify.news(p, Notify.Tone.NEWS, "civ.own_plan.dropped", kind.displayName);
        return true;
    }

    /** The most of each block one of the kind's own forms has: what citizens put up for nothing in a copy. */
    static Map<Block, Integer> form(TownBuilding kind) {
        Map<Block, Integer> form = new HashMap<>();
        for (String id : List.of(kind.blueprint(), TownForms.id(kind, "oak", false), TownForms.id(kind, "oak", true)))
            Blueprints.get(id).ifPresent(bp -> {
                Map<Block, Integer> has = new HashMap<>();
                bp.cells().forEach(c -> has.merge(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(c.id())), 1, Integer::sum));
                has.forEach((b, n) -> form.merge(b, n, Math::max));
            });
        return form;
    }

    /**
     * What stands on one plot ({@link HandBuilt}): the copy (null for too little), the blocks left out of it, and where the
     * plot's floor and lowest corner are. Empty while the plot isn't loaded.
     */
    static Optional<Read> standing(ServerLevel level, BlockPos hall, CityPlan.Plot plot, TownBuilding kind) {
        return read(level, hall, plot, false, kind, form(kind));
    }

    private static Optional<OwnPlan> no(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.DANGER, key, args);
        return Optional.empty();
    }

    private static Component names(Set<Block> blocks) {
        var out = Component.empty();
        int n = 0;
        for (Block b : blocks) {
            if (n == 3) {
                out.append(Component.literal(", ..."));
                break;
            }
            if (n++ > 0) out.append(Component.literal(", "));
            out.append(b.getName());
        }
        return out;
    }

    /** What stands on a plot: the plan, or null where too little does, the blocks left out of it, and its floor and lowest corner. */
    record Read(OwnPlan plan, Set<Block> left, int base, int x0, int z0) {}

    private static Optional<Read> read(ServerLevel level, BlockPos hall, CityPlan.Plot plot, boolean ward, TownBuilding kind, Map<Block, Integer> form) {
        int size = ward ? CityGrid.WARD : CityPlan.PLOT;
        int[] low = ward ? plot.ward().orElseThrow().get(0).wardMin() : new int[]{plot.minX(), plot.minZ()};
        int x0 = hall.getX() + low[0], z0 = hall.getZ() + low[1];
        if (!level.hasChunksAt(x0 - 1, z0 - 1, x0 + size, z0 + size)) return Optional.empty();
        int ground = ground(level, x0, z0, size);
        // A floor laid into the ground is the building's lowest layer; one laid on it is already.
        int floor = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) if (built(level.getBlockState(at.set(x0 + x, ground - 1, z0 + z)), false)) floor++;
        int base = floor * 4 >= size * size ? ground - 1 : ground;
        Set<Block> left = new java.util.LinkedHashSet<>();
        Map<Block, Integer> took = new HashMap<>();
        Optional<OwnPlan> plan = OwnPlan.copy(kind.displayName, size, TownBuildings.facing(plot, ward), OwnPlan.least(kind), (x, y, z) -> {
            at.set(x0 + x, base + y, z0 + z);
            if (level.isOutsideBuildHeight(at)) return null;
            BlockState s = level.getBlockState(at);
            if (s.isAir()) return Blueprint.AIR;
            if (!built(s, base + y >= ground)) return null;
            // What citizens don't build for nothing goes in only as often as in the kind's own form: a Temple's one gold block, not a Temple of gold.
            if (!allowed(level, at, s) && took.merge(s.getBlock(), 1, Integer::sum) > form.getOrDefault(s.getBlock(), 0)) {
                left.add(s.getBlock());
                return null;
            }
            return BlockStateParser.serialize(s);
        });
        return Optional.of(new Read(plan.orElse(null), left, base, x0, z0));
    }

    /** The ground's height round a plot, as the first free block over it: a low one of those round its edge, so a tree or a wall beside it doesn't count. */
    private static int ground(ServerLevel level, int x0, int z0, int size) {
        int[] h = new int[4 * size + 4];
        int n = 0;
        for (int x = -1; x <= size; x++) for (int z = -1; z <= size; z++)
            if (x < 0 || z < 0 || x == size || z == size) h[n++] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + x, z0 + z);
        Arrays.sort(h);
        return h[n / 4];
    }

    /** Whether somebody put this here, as far as can be told. In the ground only what builders would never clear counts; over it, all but earth and wild plants. */
    private static boolean built(BlockState s, boolean over) {
        if (s.isAir() || s.canBeReplaced() || s.getBlock() instanceof LiquidBlock) return false;
        if (!over) return !TribeHuts.clearable(s);
        if (s.is(BlockTags.LEAVES)) return s.getOptionalValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT).orElse(true);
        return !s.is(BlockTags.DIRT) && !s.is(BlockTags.FLOWERS) && !s.is(BlockTags.SAPLINGS) && !s.is(BlockTags.CROPS) && !s.is(BlockTags.SNOW);
    }

    /** Whether citizens may put up a block for nothing: the fittings and plain building blocks. */
    static boolean allowed(ServerLevel level, BlockPos pos, BlockState s) {
        Block b = s.getBlock();
        if (s.is(FITTINGS) || b instanceof BedBlock) return true;
        if (s.is(NEVER) || s.is(Tags.Blocks.STORAGE_BLOCKS) || s.is(Tags.Blocks.ORES)) return false;
        if (b instanceof EntityBlock || b instanceof Fallable || b instanceof PistonBaseBlock || b instanceof TntBlock || b instanceof BaseFireBlock
                || b instanceof MultifaceBlock || b instanceof VineBlock || s.getDestroySpeed(level, pos) < 0) return false;
        if (BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(Primordia.MODID)) return false;
        if (b instanceof FlowerPotBlock) return true;
        return b.asItem() != Items.AIR && b.asItem().getDefaultInstance().getRarity() == Rarity.COMMON;
    }
}
