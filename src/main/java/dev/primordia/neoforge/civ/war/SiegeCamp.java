package dev.primordia.neoforge.civ.war;

import dev.primordia.api.event.VehicleEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The siege camp: the ground round a War Banner between declaring and dusk. Using the banner by day shows how the
 * siege stands and the town's blueprints of war vehicles; the crews put one together right there, for the materials
 * and the time a Vehicle Workshop takes. The war party has three places, those being assembled included.
 */
public final class SiegeCamp {
    private SiegeCamp() {}

    /** How near the banner you must be to give the camp work, and how far from it a finished vehicle stands. */
    static final double REACH = 8;
    private static final int BESIDE = 5;

    /** A vehicle being assembled: whose order, when it is done (the world clock), and whether materials were paid for it. */
    record Build(VehicleDesign design, UUID by, long done, boolean paid) {}

    // ---- saved with the siege ----------------------------------------------------------------------------------

    static ListTag save(List<Build> builds) {
        ListTag l = new ListTag();
        for (Build b : builds) {
            CompoundTag t = new CompoundTag();
            t.putString("Design", b.design().encode());
            t.putUUID("By", b.by());
            t.putLong("Done", b.done());
            t.putBoolean("Paid", b.paid());
            l.add(t);
        }
        return l;
    }

    static List<Build> load(ListTag l) {
        List<Build> out = new ArrayList<>();
        for (Tag x : l) {
            CompoundTag t = (CompoundTag) x;
            if (!t.hasUUID("By")) continue;
            VehicleDesign.decode(t.getString("Design")).ifPresent(d -> out.add(new Build(d, t.getUUID("By"), t.getLong("Done"), t.getBoolean("Paid"))));
        }
        return out;
    }

    // ---- giving work -------------------------------------------------------------------------------------------

    /** Whether a blueprint is something a camp assembles: a land vehicle built for war. */
    public static boolean assembles(VehicleDesign d) {
        return d.chassis().domain == VehiclePart.Domain.LAND && VehicleRules.warVehicle(d) && VehicleRules.valid(d);
    }

    static Optional<Sieges.Siege> at(ServerPlayer p, BlockPos banner) {
        String dim = p.level().dimension().location().toString();
        return Sieges.Data.get(p.server).all().stream().filter(s -> s.dim.equals(dim) && s.banner.equals(banner)).findFirst();
    }

    /** Opens the camp's screen for a member of the besieging town, by day. Returns whether it did. */
    static boolean open(ServerPlayer p, BlockPos banner) {
        Optional<Sieges.Siege> s = at(p, banner);
        if (s.isEmpty() || s.get().fighting() || RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.get().town)).isEmpty()) return false;
        PacketDistributor.sendToPlayer(p, view(p, s.get()));
        return true;
    }

    static Open view(ServerPlayer p, Sieges.Siege s) {
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElseThrow();
        Sieges.party(p.serverLevel(), s);
        List<String> party = new ArrayList<>();
        for (UUID id : s.party) if (p.serverLevel().getEntity(id) instanceof VehicleEntity v) party.add(v.design().name());
        List<String> builds = new ArrayList<>();
        List<Integer> left = new ArrayList<>();
        for (Build b : s.builds) {
            builds.add(b.design().name());
            left.add((int) Math.max(0, b.done() - WorldClock.now(p.server)));
        }
        var places = CityEngines.places(s, c, Sieges.Geo.of(p.server, c));
        int out = (int) places.stream().filter(x -> s.engine(x.key()).out()).count();
        List<String> book = VehicleSavedData.get(p.server).book(s.town).stream().filter(SiegeCamp::assembles).map(VehicleDesign::encode).toList();
        return new Open(s.banner, c.name(), party, builds, left, places.size() - out, places.size(), book);
    }

    /** Pays for a blueprint and sets the crews to it, or says why not. */
    static Optional<net.minecraft.network.chat.Component> start(ServerPlayer p, BlockPos banner, VehicleDesign d, boolean byDay) {
        Optional<Sieges.Siege> found = at(p, banner);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (found.isEmpty() || town.isEmpty() || !town.get().id().equals(found.get().town)) return Optional.of(Notify.text("civ.siege_camp.not_yours"));
        Sieges.Siege s = found.get();
        if (!byDay || s.fighting()) return Optional.of(Notify.text("civ.siege_camp.by_day"));
        Optional<String> no = Vehicles.refusal(p);
        if (no.isPresent()) return Optional.of(net.minecraft.network.chat.Component.literal(no.get()));
        if (!assembles(d)) return Optional.of(Notify.text("civ.siege_camp.not_for_war"));
        if (Sieges.party(p.serverLevel(), s) >= SiegeHooks.WAR_PARTY_VEHICLES) return Optional.of(Notify.text("civ.sieges.party_full", SiegeHooks.WAR_PARTY_VEHICLES));
        if (Vehicles.unpaidToday(p.server, s.town)) return Optional.of(Notify.text("civ.siege_camp.upkeep_short"));
        Optional<net.minecraft.network.chat.MutableComponent> full = Vehicles.full(p.server, s.town, d);
        if (full.isPresent()) return Optional.of(full.get());
        boolean free = p.getAbilities().instabuild;
        if (!free) {
            Map<String, Integer> cost = VehicleRules.cost(d);
            for (var e : cost.entrySet()) if (Vehicles.count(p, e.getKey()) < e.getValue())
                return Optional.of(Notify.text("civ.siege_camp.not_enough", Vehicles.itemWords(e.getKey()), Vehicles.count(p, e.getKey()), e.getValue()));
            for (var e : cost.entrySet()) Vehicles.take(p, e.getKey(), e.getValue());
        }
        s.builds.add(new Build(d, p.getUUID(), WorldClock.now(p.server) + VehicleRules.stats(d).buildTicks(), !free));
        Sieges.Data.get(p.server).setDirty();
        p.level().playSound(null, banner, PrimordiaSounds.WORKSHOP_DESIGN.get(), SoundSource.BLOCKS, 1f, 1f);
        return Optional.empty();
    }

    // ---- the work ----------------------------------------------------------------------------------------------

    /** One second of the camp: hammering, and each vehicle set down beside the banner when it is done. */
    static void tick(ServerLevel level, Sieges.Siege s) {
        if (s.builds.isEmpty() || !level.isLoaded(s.banner)) return;
        long now = WorldClock.now(level.getServer());
        for (Build b : List.copyOf(s.builds)) {
            if (now >= b.done()) {
                finish(level, s, b);
                continue;
            }
            BlockPos at = spot(level, s, s.builds.indexOf(b));
            level.sendParticles(ParticleTypes.CRIT, at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5, 5, 0.7, 0.4, 0.7, 0.05);
            if (now / Sieges.SECOND % 3 == 0) level.playSound(null, at, PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.BLOCKS, 0.4f, 1f);
        }
    }

    /** The ground beside the banner where the {@code i}th vehicle goes, on the side away from the others there. */
    private static BlockPos spot(ServerLevel level, Sieges.Siege s, int i) {
        double a = Math.PI * 2 / SiegeHooks.WAR_PARTY_VEHICLES * i;
        return CityGuards.ground(level, new net.minecraft.world.phys.Vec3(s.banner.getX() + 0.5 + Math.cos(a) * BESIDE, 0, s.banner.getZ() + 0.5 + Math.sin(a) * BESIDE));
    }

    private static void finish(ServerLevel level, Sieges.Siege s, Build b) {
        BlockPos at = spot(level, s, 0);
        for (int i = 0; i < SiegeHooks.WAR_PARTY_VEHICLES; i++) {
            BlockPos here = spot(level, s, i);
            if (level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(here).inflate(2)).isEmpty()) {
                at = here;
                break;
            }
        }
        RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
        float yaw = c == null ? 0 : dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(c.x() - at.getX(), c.z() - at.getZ());
        VehicleEntity v = Vehicles.spawn(level, at, b.design(), s.town, yaw);
        s.builds.remove(b);
        Sieges.Data.get(level.getServer()).setDirty();
        if (v == null) {
            if (b.paid()) drop(level, s.banner, b.design());
            return;
        }
        s.party.add(v.getUUID());
        VehicleSavedData.get(level.getServer()).addVehicle(s.town, v.getUUID(), b.design().name());
        level.playSound(null, at, PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(b.by());
        if (p != null) Notify.toast(p, "civ.toast.vehicle_ready", Notify.text("civ.siege_camp.ready", b.design().name()));
        NeoForge.EVENT_BUS.post(new VehicleEvent.Built(v, s.town));
    }

    /** The siege is over: what was half assembled is left by the banner as its materials. */
    static void abandon(MinecraftServer server, Sieges.Siege s) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level != null) for (Build b : s.builds) if (b.paid()) drop(level, s.banner, b.design());
        s.builds.clear();
    }

    private static void drop(ServerLevel level, BlockPos at, VehicleDesign d) {
        VehicleRules.cost(d).forEach((key, n) -> {
            var item = Vehicles.representative(key);
            if (item == Items.AIR) return;
            for (int left = n; left > 0; left -= item.getDefaultMaxStackSize())
                Block.popResource(level, at, new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
    }

    // ---- the wire ----------------------------------------------------------------------------------------------

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1");
            r.playToClient(Open.TYPE, Open.STREAM_CODEC, (msg, ctx) -> dev.primordia.neoforge.client.VehicleClient.open(msg));
            r.playToServer(Assemble.TYPE, Assemble.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) assemble(p, msg);
            }));
        });
    }

    private static void assemble(ServerPlayer p, Assemble msg) {
        if (p.distanceToSqr(msg.banner().getCenter()) > REACH * REACH) return;
        Optional<VehicleDesign> d = VehicleDesign.decode(msg.design());
        if (d.isEmpty()) return;
        var why = start(p, msg.banner(), d.get(), !WorldClock.isNight(p.server));
        if (why.isPresent()) Notify.bar(p, why.get().copy().withStyle(net.minecraft.ChatFormatting.RED));
        open(p, msg.banner());
    }

    private static final StreamCodec<ByteBuf, String> LINE = ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE);
    private static final StreamCodec<ByteBuf, List<String>> LINES = LINE.apply(ByteBufCodecs.list(64));
    private static final StreamCodec<ByteBuf, List<Integer>> NUMBERS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(64));

    /**
     * Server to client: the camp at a banner. {@code party} are the vehicles there, {@code builds} those being
     * assembled with the ticks each has left, then the city's engines still standing out of all, and the blueprints.
     */
    public record Open(BlockPos banner, String city, List<String> party, List<String> builds, List<Integer> left, int engines, int allEngines,
                       List<String> book) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_siege_camp"));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            BlockPos.STREAM_CODEC.encode(buf, m.banner());
            LINE.encode(buf, m.city());
            LINES.encode(buf, m.party());
            LINES.encode(buf, m.builds());
            NUMBERS.encode(buf, m.left());
            ByteBufCodecs.VAR_INT.encode(buf, m.engines());
            ByteBufCodecs.VAR_INT.encode(buf, m.allEngines());
            LINES.encode(buf, m.book());
        }, buf -> new Open(BlockPos.STREAM_CODEC.decode(buf), LINE.decode(buf), LINES.decode(buf), LINES.decode(buf), NUMBERS.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), LINES.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: assemble this blueprint at the banner. The server checks everything again. */
    public record Assemble(BlockPos banner, String design) implements CustomPacketPayload {
        public static final Type<Assemble> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_assemble"));
        public static final StreamCodec<ByteBuf, Assemble> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Assemble::banner, LINE, Assemble::design, Assemble::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Starts a build as if by day. Returns whether the camp took it. */
    public static boolean forTestsStart(ServerPlayer p, BlockPos banner, VehicleDesign d, boolean byDay) {
        return start(p, banner, d, byDay).isEmpty();
    }

    /** Finishes everything the camp is assembling. */
    public static void forTestsFinish(ServerLevel level, UUID city) {
        Sieges.on(level.getServer(), city).ifPresent(s -> {
            for (Build b : List.copyOf(s.builds)) finish(level, s, b);
        });
    }

    public static int forTestsBuilds(MinecraftServer server, UUID city) {
        return Sieges.on(server, city).map(s -> s.builds.size()).orElse(0);
    }

    public static Open forTestsView(ServerPlayer p, BlockPos banner) {
        return view(p, at(p, banner).orElseThrow());
    }
}
