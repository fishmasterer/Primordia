package dev.primordia.neoforge.voyage.headquarters;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqSites;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Homes;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.DeepShips;
import dev.primordia.neoforge.work.Building;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Empires' headquarters that are stations ({@link HqKind}): real blocks in the Deep, beside their home world. A station's
 * place is chosen the first time anyone is at its star, where nobody has built or left a ship, and saved
 * ({@link HeadquartersData}). Its blocks are laid a chunk at a time as somebody comes near, in old worlds and new ones
 * alike, and each chunk remembers which version of the model it has, so a new model is laid over the old one. The
 * room it keeps is held: nobody builds or breaks there. In its air one breathes, and walks.
 */
public final class Stations {
    private Stations() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int PERIOD = 5;
    /** How far round a player chunks are laid, in chunks. */
    private static final int NEAR = 14;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Primordia.MODID);
    public static final Codec<Integer> CODEC = Versioned.codec(Codec.INT.fieldOf("laid").codec(), SaveFormats.STATION_CHUNK);
    /** Which version of a headquarters' model is laid in a chunk, of the Deep or of a home world; 0 for none. */
    private static final Supplier<AttachmentType<Integer>> LAID = ATTACHMENTS.register("station_chunk", () -> AttachmentType.builder(() -> 0).serialize(CODEC, v -> v != 0).build());
    private static final TicketType<ChunkPos> LOOK = TicketType.create("primordia_station", Comparator.comparingLong(ChunkPos::toLong), 100);

    /** A model ready to lay: its spots and boxes, and its blocks by the chunk they fall in. */
    private record Ready(HqPlan plan, Map<Long, List<Put>> chunks) {}

    private record Put(BlockPos at, String block) {}

    /**
     * A model being worked out, or done. Until it is, what was there before is still where everything stands: a new look has the
     * same spots and boxes.
     */
    private record Made(int look, CompletableFuture<Ready> next, @Nullable Ready before) {
        @Nullable
        Ready now() {
            return next.getNow(before);
        }
    }

    /** The empire whose home a star is, by address; of the realms it was made from. */
    private record HomeStars(Map<String, EmpireGen.Realm> from, Map<Integer, String> by) {}

    private static final ServerScoped<Map<String, HomeStars>> homes = ServerScoped.of(HashMap::new); // memory-only: worked out from the realms (one entry)
    private static final ServerScoped<Map<String, Made>> models = ServerScoped.of(HashMap::new); // memory-only: worked out from the empire
    /** How far down its list of places the search for a station's has come, by empire. */
    private static final ServerScoped<Map<String, Integer>> looking = ServerScoped.of(HashMap::new); // memory-only: begun again after a restart

    /** Empires for whose station a place was passed over only because somebody was in it at the time. */
    private static final ServerScoped<Set<String>> passed = ServerScoped.of(HashSet::new); // memory-only: goes with the search

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        WorldClock.every(PERIOD, Stations::tick);
        HqVisits.register();
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof Level l && refused(e.getPlayer(), l, e.getPos())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getLevel() instanceof Level l && refused(e.getEntity(), l, e.getPos())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e) -> {
            var item = e.getItemStack().getItem();
            if ((item instanceof BucketItem || item instanceof FlintAndSteelItem || item instanceof BoneMealItem) && refused(e.getEntity(), e.getLevel(), e.getPos())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate e) -> {
            if (Deep.is(e.getLevel())) e.getAffectedBlocks().removeIf(at -> held(e.getLevel(), at));
        });
        NeoForge.EVENT_BUS.addListener(Stations::piston);
    }

    // ---- which there are --------------------------------------------------------------------------------------

    /**
     * A station as it stands.
     *
     * @param at   the middle of its plan
     * @param room what it keeps, counted from its middle
     */
    public record Station(String empire, HqKind kind, BlockPos at, HqPlan.Box room) {
        /** The room it keeps, in the Deep. */
        HqPlan.Box kept() {
            return room.moved(at.getX(), at.getY(), at.getZ());
        }

        /** A place counted from its middle, as its plan counts. */
        Vec3 within(Vec3 p) {
            return p.subtract(at.getX(), at.getY(), at.getZ());
        }

        boolean keeps(BlockPos p) {
            return room.holds(p.getX() - at.getX(), p.getY() - at.getY(), p.getZ() - at.getZ());
        }
    }

    /** The empire that has its headquarters at a star as a station, and of what kind. */
    static Optional<Map.Entry<String, HqKind>> due(MinecraftServer server, int star) {
        return due(server, star, HqKind.Form.STATION);
    }

    /** The empire that has its headquarters at a star in this form, and of what kind. One that began in this world keeps to its planet's city. */
    public static Optional<Map.Entry<String, HqKind>> due(MinecraftServer server, int star, HqKind.Form form) {
        Map<String, EmpireGen.Realm> realms = EmpireRealms.realms(server);
        HomeStars h = homes.get().get("");
        if (h == null || h.from() != realms) {
            Map<Integer, String> by = new HashMap<>();
            realms.forEach((id, r) -> { if (!YoungEmpire.is(id)) by.put(r.home(), id); });
            homes.get().put("", h = new HomeStars(realms, by));
        }
        String id = h.by().get(star);
        return id == null ? Optional.empty() : HqKind.of(realms.get(id).empire().trait()).filter(k -> k.form == form).map(k -> Map.entry(id, k));
    }

    /** The station at a star, once it has its place. */
    public static Optional<Station> of(MinecraftServer server, int star) {
        return HeadquartersData.get(server).station(star);
    }

    /** The station whose kept room a place in the Deep is in. */
    public static Optional<Station> at(Level level, BlockPos p) {
        if (!Deep.is(level) || level.getServer() == null) return Optional.empty();
        return of(level.getServer(), dev.primordia.core.galaxy.SystemLayout.starAt(p.getX(), p.getZ())).filter(s -> s.keeps(p));
    }

    /** The station a player is in, while its empire holds the star and its model is ready. */
    static Optional<HqVisits.Here> here(ServerPlayer p) {
        Station s = at(p.level(), p.blockPosition()).orElse(null);
        if (s == null) return Optional.empty();
        int star = dev.primordia.core.galaxy.SystemLayout.starAt(p.getBlockX(), p.getBlockZ());
        boolean taken = Homes.conqueror(p.server, s.empire()).isPresent();
        Ready m = !taken && !holds(p, star, s.empire()) ? null : model(p.server, s);
        return m == null ? Optional.empty() : Optional.of(new HqVisits.Here(s.empire(), s.kind(), star, m.plan(), s.at(), taken));
    }

    /** The station at a star as it stands there, whoever holds the star, once its model is ready. */
    public static Optional<HqVisits.Here> standing(MinecraftServer server, int star) {
        return of(server, star).flatMap(s -> Optional.ofNullable(plan(server, s)).map(plan -> new HqVisits.Here(s.empire(), s.kind(), star, plan, s.at(), dev.primordia.neoforge.voyage.Homes.conqueror(server, s.empire()).isPresent())));
    }

    /** In blocks: how far past a station's room a ship at a berth may lie, half the longest ship. */
    private static final int LIES = 48;

    /** The empire at whose station a ship lies docked. */
    static Optional<String> port(ServerLevel level, ShipEntity ship) {
        int star = dev.primordia.core.galaxy.SystemLayout.starAt(ship.getBlockX(), ship.getBlockZ());
        return lies(level, ship).filter(e -> EmpireRealms.empireAt(level.getServer(), star, null).filter(e::equals).isPresent());
    }

    /** Whose station a ship lies at a berth of, whoever holds it now. */
    static Optional<String> lies(ServerLevel level, ShipEntity ship) {
        if (ship.docked() == 0 || ship.docked() != ship.getId() || !Deep.is(level)) return Optional.empty(); // docked to a berth, a ship is marked with itself
        // A berth may be at the very edge of the room it keeps, and the ship then lies beyond that.
        return of(level.getServer(), dev.primordia.core.galaxy.SystemLayout.starAt(ship.getBlockX(), ship.getBlockZ()))
                .filter(s -> s.kept().wider(LIES).holds(ship.getX(), ship.getY(), ship.getZ())).map(Station::empire);
    }

    /** Whether an empire has its station at its star, or will: a place for it may still have to be found. */
    public static boolean comes(MinecraftServer server, int star, String empire) {
        return due(server, star).filter(d -> d.getKey().equals(empire)).isPresent() && (of(server, star).isPresent() || !HeadquartersData.get(server).none(empire));
    }

    /** Whether a station's empire still holds its star, as this player's town sees it. */
    static boolean holds(ServerPlayer p, int star, String empire) {
        return EmpireRealms.empireAt(p.server, star, dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).map(dev.primordia.core.civ.Town::id).orElse(null)).filter(empire::equals).isPresent();
    }

    /** A station's plan, without its blocks; null until it is worked out. */
    @Nullable
    static HqPlan plan(MinecraftServer server, Station s) {
        Ready m = model(server, s);
        return m == null ? null : m.plan();
    }

    /** A station as a place to fight for: it has its place and its plan, and a world below it. */
    public static Optional<dev.primordia.neoforge.voyage.HqFights.Field> field(MinecraftServer server, int star) {
        Station s = of(server, star).orElse(null);
        HqPlan plan = s == null ? null : plan(server, s);
        return plan == null ? Optional.empty() : EmpireRealms.raisedPlanet(server, star).map(world -> new dev.primordia.neoforge.voyage.HqFights.Field(Deep.level(server), s.empire(), star, world, plan, s.at(), s.room(), false));
    }

    public static Optional<dev.primordia.neoforge.voyage.HqFights.Field> field(MinecraftServer server, String empire) {
        EmpireGen.Realm r = EmpireRealms.realms(server).get(empire);
        return r == null ? Optional.empty() : field(server, r.home());
    }

    /** Whether the blocks of a station's chunk are laid. */
    static boolean stands(ServerLevel deep, BlockPos at) {
        LevelChunk c = deep.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        return c != null && laid(c) != 0;
    }

    // ---- the clock --------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        ServerLevel deep = null;
        Set<Integer> stars = new HashSet<>();
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!Deep.is(p.level())) continue;
            deep = p.serverLevel();
            weigh(p);
            HqBerths.tell(p);
            Star star = Deep.systemOf(p).orElse(null);
            if (star == null) continue;
            Optional<Station> s = of(server, star.address());
            if (s.isPresent()) {
                free(p, s.get());
                overboard(p, s.get());
                lay(deep, s.get(), p);
            }
            else if (stars.add(star.address())) look(deep, star);
        }
    }

    // ---- choosing its place -----------------------------------------------------------------------------------

    /** The places a station may go, best first. With its home world broken it goes round the sun. */
    private static List<HqSites.Site> sites(MinecraftServer server, Star star) {
        int world = EmpireLand.raisedPlanet(star);
        return HqSites.of(Deep.layout(server, star), world < 0 ? "" : StarPlanets.id(star.address(), world).dimension());
    }

    /** Looks at the next place for a star's station, and takes it if nobody has anything there. It may take a few passes to load. */
    private static void look(ServerLevel deep, Star star) {
        MinecraftServer server = deep.getServer();
        var due = due(server, star.address()).orElse(null);
        if (due == null) return;
        int next = looking.get().getOrDefault(due.getKey(), 0);
        List<HqSites.Site> sites = next < 0 ? List.of() : sites(server, star);
        if (next < 0) return;
        if (next >= sites.size() && passed.get().remove(due.getKey())) {
            looking.get().remove(due.getKey()); // somebody was only passing through one of them: they are all looked at again
            return;
        }
        if (next >= sites.size()) {
            LOG.warn("Primordia: there is no free place for the station of {} at star {}", due.getKey(), star.address());
            looking.get().put(due.getKey(), -1);
            HeadquartersData.get(server).none(due.getKey(), true);
            return;
        }
        BlockPos at = new BlockPos(sites.get(next).x(), sites.get(next).y(), sites.get(next).z());
        HqPlan.Box room = HqPlan.STATION.moved(at.getX(), at.getY(), at.getZ());
        List<LevelChunk> chunks = new ArrayList<>();
        boolean all = true;
        for (int x = room.x0() >> 4; x <= room.x1() >> 4; x++) for (int z = room.z0() >> 4; z <= room.z1() >> 4; z++) {
            ChunkPos c = new ChunkPos(x, z);
            deep.getChunkSource().addRegionTicket(LOOK, c, 0, c);
            LevelChunk now = deep.getChunkSource().getChunkNow(x, z);
            if (now == null || !deep.areEntitiesLoaded(c.toLong())) all = false;
            else chunks.add(now);
        }
        if (!all) return;
        if (!passing(deep, room).isEmpty()) passed.get().add(due.getKey());
        if (!free(deep, room, chunks)) {
            looking.get().put(due.getKey(), next + 1);
            return;
        }
        looking.get().remove(due.getKey());
        passed.get().remove(due.getKey());
        HeadquartersData.get(server).put(star.address(), new Station(due.getKey(), due.getValue(), at, HqPlan.STATION));
        Deep.changed(server, star); // it is on everyone's strip from now on
    }

    /** Who and what floats in a room just now. */
    private static List<Entity> passing(ServerLevel deep, HqPlan.Box room) {
        AABB box = new AABB(room.x0(), room.y0(), room.z0(), room.x1() + 1, room.y1() + 1, room.z1() + 1);
        // Something its own laying dropped is nobody's.
        return deep.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof ItemEntity) || laid(deep.getChunkAt(e.blockPosition())) == 0);
    }

    /** Whether nobody has anything in a room: no block, no claim, no ship and nobody standing there. */
    private static boolean free(ServerLevel deep, HqPlan.Box room, List<LevelChunk> chunks) {
        if (DeepShips.get(deep.getServer()).any(b -> room.holds(b.getX(), b.getY(), b.getZ()))) return false;
        if (!passing(deep, room).isEmpty()) return false;
        for (LevelChunk c : chunks) {
            if (Claims.map(deep.getServer()).ownerAt(new ChunkRef(Deep.ID, c.getPos().x, c.getPos().z)).isPresent()) return false;
            if (c.getExistingData(LAID).orElse(0) != 0) continue; // its own blocks, from before a crash lost where it stands
            for (int i = 0; i < c.getSections().length; i++) {
                int y = c.getSectionYFromSectionIndex(i) << 4;
                if (y + 15 >= room.y0() && y <= room.y1() && !c.getSection(i).hasOnlyAir()) return false;
            }
        }
        return true;
    }

    // ---- laying it --------------------------------------------------------------------------------------------

    /** An empire's model, or null while it is being worked out. */
    @Nullable
    private static Ready model(MinecraftServer server, Station s) {
        if (Empires.get(s.empire()).isEmpty()) return null; // a data pack took the empire away: what stands stays
        Homes.Look look = Homes.look(server, s.empire(), s.kind());
        Made had = models.get().get(s.empire());
        if (had != null && had.look() == look.code()) return had.now();
        HqModels.Dress dress = dress(server, s.empire());
        CompletableFuture<Ready> f = CompletableFuture.supplyAsync(() -> ready(HqModels.plan(s.kind(), dress, look.other(), look.state(), Set.of()), s), Util.backgroundExecutor()).exceptionally(e -> {
            LOG.error("Primordia: the model of the station of {} could not be made", s.empire(), e);
            return null;
        });
        Made made = new Made(look.code(), f, had == null ? null : had.now());
        models.get().put(s.empire(), made);
        int star = EmpireRealms.realms(server).containsKey(s.empire()) ? EmpireRealms.realms(server).get(s.empire()).home() : -1;
        if (had != null) Galaxies.galaxy(server).star(star).ifPresent(x -> Deep.changed(server, x)); // everyone there is told of its new look
        return made.now();
    }

    /** What a station's chunks are laid from: the version of its model, and its look. */
    private static int version(MinecraftServer server, Station s) {
        return HqModels.version(s.kind()) + 1000 * Homes.look(server, s.empire(), s.kind()).code();
    }

    /** What an empire's headquarters is dressed in. */
    public static HqModels.Dress dress(MinecraftServer server, String empire) {
        return new HqModels.Dress(CityKit.nearestColour(Empires.get(empire).orElseThrow().colour()), empire.hashCode() * 0x9E3779B97F4A7C15L ^ Empires.seed(server));
    }

    /** Which version of a headquarters' model is laid in a chunk, 0 for none. */
    public static int laid(LevelChunk c) {
        return c.getExistingData(LAID).orElse(0);
    }

    public static void laid(LevelChunk c, int version) {
        c.setData(LAID, version);
        c.setUnsaved(true);
    }

    private static Ready ready(HqPlan p, Station s) {
        Map<Long, List<Put>> by = new HashMap<>();
        p.blocks().forEach((x, y, z, b) -> {
            if (!s.room().holds(x, y, z)) return;
            BlockPos to = s.at().offset(x, y, z);
            by.computeIfAbsent(ChunkPos.asLong(to), k -> new ArrayList<>()).add(new Put(to, b));
        });
        // The blocks are kept once, by chunk.
        return new Ready(new HqPlan(p.form(), new CityBuilder.Plan(p.blocks().half), p.spots(), p.places(), p.air()), by);
    }

    /** Lays the nearest chunk to a player that isn't laid yet. */
    private static void lay(ServerLevel deep, Station s, ServerPlayer near) {
        Ready m = model(deep.getServer(), s);
        if (m == null) return;
        int version = version(deep.getServer(), s), px = near.chunkPosition().x, pz = near.chunkPosition().z;
        HqPlan.Box room = s.kept();
        LevelChunk best = null;
        int far = Integer.MAX_VALUE;
        for (int x = Math.max(room.x0() >> 4, px - NEAR); x <= Math.min(room.x1() >> 4, px + NEAR); x++)
            for (int z = Math.max(room.z0() >> 4, pz - NEAR); z <= Math.min(room.z1() >> 4, pz + NEAR); z++) {
                int d = (x - px) * (x - px) + (z - pz) * (z - pz);
                LevelChunk c = d >= far ? null : deep.getChunkSource().getChunkNow(x, z);
                if (c == null || c.getExistingData(LAID).orElse(0) == version || !clear(deep, room, x, z)) continue;
                best = c;
                far = d;
            }
        if (best != null) lay(deep, room, m, best, version);
    }

    /** Whether a chunk can be laid now: those round it are loaded, as blocks look at their neighbours, and nobody and no ship would be walled in. */
    private static boolean clear(ServerLevel deep, HqPlan.Box room, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (deep.getChunkSource().getChunkNow(x + dx, z + dz) == null) return false;
        if (!deep.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false; // a ship left here may not be back yet
        AABB box = new AABB(x << 4, room.y0(), z << 4, (x << 4) + 16, room.y1() + 1, (z << 4) + 16);
        return deep.getEntitiesOfClass(Entity.class, box, e -> e instanceof ShipEntity || e instanceof Player p && !p.isSpectator()).isEmpty();
    }

    private static void lay(ServerLevel deep, HqPlan.Box room, Ready m, LevelChunk c, int version) {
        List<Put> blocks = m.chunks().getOrDefault(c.getPos().toLong(), List.of());
        if (c.getExistingData(LAID).orElse(0) != 0) { // an older model stands here
            Set<BlockPos> stays = new HashSet<>();
            for (Put b : blocks) stays.add(b.at());
            for (int i = 0; i < c.getSections().length; i++) {
                if (c.getSection(i).hasOnlyAir()) continue;
                int y0 = c.getSectionYFromSectionIndex(i) << 4;
                for (BlockPos at : BlockPos.betweenClosed(c.getPos().getMinBlockX(), y0, c.getPos().getMinBlockZ(), c.getPos().getMaxBlockX(), y0 + 15, c.getPos().getMaxBlockZ()))
                    if (room.holds(at.getX(), at.getY(), at.getZ()) && !c.getBlockState(at).isAir() && !stays.contains(at)) deep.setBlock(at.immutable(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        for (Put b : blocks) {
            BlockState st = Building.stateOf(b.block()).orElse(null);
            if (st != null && !c.getBlockState(b.at()).equals(st)) deep.setBlock(b.at(), st, Block.UPDATE_CLIENTS);
        }
        laid(c, version);
    }

    // ---- its air ----------------------------------------------------------------------------------------------

    /** Whether somewhere in the Deep is in a station's air, where one breathes and walks. Not before its walls are there. */
    public static boolean air(Level level, Vec3 p) {
        BlockPos b = BlockPos.containing(p);
        Station s = at(level, b).orElse(null);
        if (s == null || !(level instanceof ServerLevel deep)) return false;
        LevelChunk c = deep.getChunkSource().getChunkNow(b.getX() >> 4, b.getZ() >> 4);
        if (c == null || c.getExistingData(LAID).orElse(0) == 0) return false;
        Ready m = model(deep.getServer(), s);
        Vec3 in = s.within(p);
        return m != null && m.plan().airAt(in.x, in.y, in.z);
    }

    /** Gives someone their weight as they come into a station's air, and takes it as they leave. */
    private static void weigh(ServerPlayer p) {
        if (air(p.level(), p.position()) != p.getAttributeValue(Attributes.GRAVITY) > 0) Planets.applyGravity(p, p.level());
    }

    /** Someone who logs in where a newer model has a wall is set down inside a berth: they couldn't break their way out. */
    private static void free(ServerPlayer p, Station s) {
        if (p.isPassenger() || p.isSpectator() || p.noPhysics || !s.keeps(p.blockPosition()) || p.level().noBlockCollision(p, p.getBoundingBox().deflate(0.1))) return;
        Ready m = model(p.server, s);
        if (m == null) return;
        m.plan().all(HqPlan.Use.BERTH).findFirst().ifPresent(b -> {
            double a = Math.toRadians(b.yaw());
            p.teleportTo(s.at().getX() + b.x() + Math.sin(a) * 1.5, s.at().getY() + b.y(), s.at().getZ() + b.z() - Math.cos(a) * 1.5);
        });
    }

    /** How long somebody who went over an edge drifts before they are fetched, in ticks. */
    private static final int DRIFTS = 60;
    /** Who was last on foot in a station's air, and for how many ticks they have been out of it with nothing to keep them alive. */
    private static final ServerScoped<Map<UUID, Integer>> out = ServerScoped.perPlayer(HashMap::new); // memory-only: a few seconds

    /**
     * Whoever goes over an edge without gear for space is set down in the dock again after a moment, and their companions are
     * fetched while they are aboard themselves. Those who are dressed for it, or beside a ship, go where they like.
     */
    private static void overboard(ServerPlayer p, Station s) {
        UUID id = p.getUUID();
        if (p.isPassenger() || p.isSpectator() || p.isCreative() || p.isDeadOrDying()) {
            out.get().remove(id);
            return;
        }
        if (air(p.level(), p.position())) {
            out.get().put(id, 0);
            if (p.server.getTickCount() % 20 < PERIOD)
                for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(64), c -> c.isAlive() && id.equals(c.getOwnerUUID()) && c.travelsWithOwner() && !c.isPassenger()))
                    if (!air(p.level(), c.position())) CompanionRecall.bring(c, p.serverLevel(), p.blockPosition());
            return;
        }
        Integer been = out.get().get(id);
        if (been == null) return; // they came from elsewhere
        if (Planets.sheltered(p) || Planets.cover(p, Deep.around(p)) >= 1) out.get().put(id, 0);
        else if (been + PERIOD < DRIFTS) out.get().put(id, been + PERIOD);
        else {
            out.get().remove(id);
            HqPlan plan = plan(p.server, s);
            if (plan == null) return;
            p.setDeltaMovement(Vec3.ZERO);
            p.resetFallDistance();
            if (!HqVisits.open(p, s.empire(), HqPlace.DOCK)) Deep.comeBack(p);
            else plan.all(HqPlan.Use.BERTH).min(Comparator.comparingDouble(b -> s.within(p.position()).distanceToSqr(b.x(), b.y(), b.z()))).ifPresent(b -> {
                double a = Math.toRadians(b.yaw());
                p.teleportTo(p.serverLevel(), s.at().getX() + b.x() + Math.sin(a) * 1.5, s.at().getY() + b.y(), s.at().getZ() + b.z() - Math.cos(a) * 1.5, b.yaw() + 180, 0);
            });
            Notify.bar(p, Notify.Tone.NOTE, "voyage.headquarters.fetched");
        }
    }

    // ---- the room it keeps ------------------------------------------------------------------------------------

    public static boolean held(Level level, BlockPos p) {
        return at(level, p).isPresent();
    }

    private static boolean refused(@Nullable Entity who, Level level, BlockPos at) {
        if (!(who instanceof ServerPlayer p) || p.gameMode.isCreative()) return false;
        Station s = at(level, at).orElse(null);
        if (s == null) return false;
        Notify.bar(p, Notify.Tone.DANGER, "voyage.headquarters.held", name(s.empire()));
        return true;
    }

    /** A piston beside a station moves nothing into it, and none in it moves anything. */
    private static void piston(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof Level level) || !Deep.is(level)) return;
        boolean in = held(level, e.getPos()) || held(level, e.getFaceOffsetPos());
        var helper = e.getStructureHelper();
        if (!in && helper != null && helper.resolve()) {
            for (BlockPos b : helper.getToPush()) in |= held(level, b) || held(level, b.relative(helper.getPushDirection()));
            for (BlockPos b : helper.getToDestroy()) in |= held(level, b);
        }
        if (in) e.setCanceled(true);
    }

    static String name(String empire) {
        return Empires.get(empire).map(dev.primordia.core.voyage.Empire::name).orElse("?");
    }

    // ---- for who flies by -------------------------------------------------------------------------------------

    /** What a star's station looks like from afar, for everyone's strip; nothing where there is none. */
    public static Optional<CompoundTag> seen(MinecraftServer server, int star) {
        return of(server, star).map(s -> {
            CompoundTag t = new CompoundTag();
            t.putString("Empire", name(s.empire()));
            t.putString("Kind", s.kind().trait);
            t.putInt("Colour", Empires.get(s.empire()).map(dev.primordia.core.voyage.Empire::colour).orElse(0xFFFFFF));
            t.putInt("X", s.at().getX());
            t.putInt("Y", s.at().getY());
            t.putInt("Z", s.at().getZ());
            Homes.Look look = Homes.look(server, s.empire(), s.kind());
            t.putInt("State", look.state().ordinal());
            t.putString("Other", look.other());
            t.putIntArray("Out", dev.primordia.neoforge.voyage.HqFights.out(s.empire()));
            if (look.state() == dev.primordia.core.voyage.headquarters.HqState.BUSY && dev.primordia.neoforge.voyage.HqFights.fought(s.empire())) t.putInt("State", dev.primordia.core.voyage.headquarters.HqState.ATTACKED.ordinal());
            return t;
        });
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The places there are for a star's station, best first. */
    public static List<BlockPos> forTestsSites(MinecraftServer server, Star star) {
        return sites(server, star).stream().map(s -> new BlockPos(s.x(), s.y(), s.z())).toList();
    }

    public static boolean forTestsDue(MinecraftServer server, Star star) {
        return due(server, star.address()).isPresent();
    }

    /** One pass of looking for a place. */
    public static void forTestsLook(MinecraftServer server, Star star) {
        if (of(server, star.address()).isEmpty()) look(Deep.level(server), star);
    }

    /** As if nobody had ever come to a star. Blocks already laid stay. */
    public static void forTestsForget(MinecraftServer server, Star star) {
        due(server, star.address()).ifPresent(d -> {
            HeadquartersData.get(server).forget(star.address());
            looking.get().remove(d.getKey());
            models.get().remove(d.getKey());
        });
    }

    /** As if there were no free place for an empire's station, or, after that, as if nobody had looked. */
    public static void forTestsNone(MinecraftServer server, String empire, boolean none) {
        int star = EmpireRealms.realms(server).get(empire).home();
        HeadquartersData.get(server).forget(star);
        HeadquartersData.get(server).none(empire, none);
        looking.get().remove(empire);
    }

    /** The version laid in a chunk, set to another as if an older model stood there. */
    public static int forTestsLaid(LevelChunk c, int as) {
        int was = c.getExistingData(LAID).orElse(0);
        if (as >= 0) c.setData(LAID, as);
        return was;
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    @Nullable
    public static HqPlan forTestsPlan(MinecraftServer server, Station s) {
        return plan(server, s);
    }
}
