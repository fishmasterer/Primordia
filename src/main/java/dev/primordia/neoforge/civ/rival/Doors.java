package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.DoorShape;
import dev.primordia.core.civ.HomeShape;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.DoorRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The doors of the two cities below (docs/doors.md): a stall on the landing stage and one before the gatehouse, where a keeper trades for the
 * city without anybody going down. The town that holds the city takes the toll and pays none. A door counts the crates that pass and grows.
 */
public final class Doors {
    private Doors() {}

    static final String KEEPER = "door_keeper", GUARD = "door_guard";
    private static final int SHOW = 64, HIDE = 88, FILL = 12;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static final ServerScoped<Map<UUID, List<UUID>>> FOLK = ServerScoped.of(HashMap::new); // memory-only: door folk are never saved, and come again when somebody is near
    private static final ServerScoped<Map<UUID, BlockPos>> PLACES = ServerScoped.of(HashMap::new); // memory-only: worked out again from the land

    public static void register() {
        WorldClock.every(20, Doors::tick);
    }

    // ---- where -----------------------------------------------------------------------------------------------------------

    /** The middle of a city's way, on the floor of its landing stage or gatehouse. */
    private static BlockPos place(ServerLevel level, RivalCity c) {
        BlockPos at = PLACES.get().get(c.id());
        int[] way = LowGround.way(c.ground());
        if (at == null || at.getX() != c.x() + way[0] || at.getZ() != c.z() + way[1])
            PLACES.get().put(c.id(), at = new BlockPos(c.x() + way[0], c.y() + LowCityWorld.top(level, c), c.z() + way[1]));
        return at;
    }

    private static BlockPos at(BlockPos place, int[] o) {
        return place.offset(o[0], o[1], o[2]);
    }

    /** Where its keeper stands. */
    public static BlockPos keeper(ServerLevel level, RivalCity c) {
        return at(place(level, c), DoorShape.keeper(c.dwelling()));
    }

    /** Where one who comes to trade stands. */
    public static BlockPos customer(ServerLevel level, RivalCity c) {
        return at(place(level, c), DoorShape.customer(c.dwelling()));
    }

    private static boolean stands(MinecraftServer server, RivalCity c) {
        return LowCities.is(c) && c.placed() && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isPresent();
    }

    /** Whether a player trades with this city at its door, not in its streets. */
    static boolean at(ServerPlayer p, RivalCity c) {
        if (!LowCities.is(c) || !c.placed() || !p.level().dimension().location().toString().equals(c.dim())) return false;
        BlockPos k = keeper(p.serverLevel(), c);
        return Math.hypot(p.getX() - k.getX(), p.getZ() - k.getZ()) <= DoorRules.REACH && p.getY() >= k.getY() - DoorRules.UNDER;
    }

    /** A land city's market away from its streets, and the ground its middle stands on ({@link HomeMarkets}). */
    public record Home(HomeShape shape, BlockPos at) {}

    @Nullable
    static Home home(MinecraftServer server, UUID city) {
        Door d = Data.get(server).doors.get(city);
        return d == null ? null : d.home;
    }

    static void home(MinecraftServer server, UUID city, @Nullable Home h) {
        Data data = Data.get(server);
        data.doors.computeIfAbsent(city, k -> new Door()).home = h;
        data.setDirty();
    }

    // ---- toll and traffic ------------------------------------------------------------------------------------------------

    /** The toll a town pays at a city's door: none if it holds the city. */
    static double toll(MinecraftServer server, RivalCity c, UUID town) {
        return !LowCities.is(c) || FreeCities.holder(server, c.id()).filter(town::equals).isPresent() ? 0 : DoorRules.TOLL;
    }

    /** What a player who stands where they do pays on top for their town: at a low city's door, or in a land city away from its home market. */
    static double due(ServerPlayer p, RivalCity c, UUID town) {
        return at(p, c) ? toll(p.server, c, town) : HomeMarkets.toll(p, c, town);
    }

    public static DoorRules.Stage stage(MinecraftServer server, UUID city) {
        return DoorRules.stage(crates(server, city));
    }

    public static int crates(MinecraftServer server, UUID city) {
        Door d = Data.get(server).doors.get(city);
        return d == null ? 0 : d.crates;
    }

    /** Crates a day a city's door adds to every route there. */
    static int more(MinecraftServer server, UUID city) {
        return stage(server, city).more();
    }

    /** Crates went through a city's door, and paid this much toll. */
    static void passed(MinecraftServer server, RivalCity c, int crates, int toll) {
        if (toll > 0 && !LowCities.is(c)) RivalCities.holder(server, c.id()).ifPresent(t -> Money.earnFund(server, t, toll, MoneyRules.TOLLS));
        if (crates <= 0 || !LowCities.is(c)) return;
        Data data = Data.get(server);
        Door d = data.doors.computeIfAbsent(c.id(), k -> new Door());
        DoorRules.Stage was = DoorRules.stage(d.crates);
        d.crates = (int) Math.min(1_000_000, (long) d.crates + crates);
        data.setDirty();
        if (toll > 0) FreeCities.holder(server, c.id()).ifPresent(t -> Money.earnFund(server, t, toll, MoneyRules.TOLLS));
        DoorRules.Stage now = DoorRules.stage(d.crates);
        if (now != was) for (Town t : TownSavedData.get(server).all())
            if (RivalCityData.get(server).atlas(t.id()).contains(c.id()))
                Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.doors.grew_" + now.name().toLowerCase(java.util.Locale.ROOT), DoorRules.name(c.dwelling()), c.name(), now.more());
    }

    /** What a door is, in a line for the city's card and its keeper. */
    static Component line(MinecraftServer server, RivalCity c, UUID town) {
        int n = crates(server, c.id());
        DoorRules.Stage s = DoorRules.stage(n);
        String key = "civ.doors.line_" + s.name().toLowerCase(java.util.Locale.ROOT);
        var out = s == s.next() ? Notify.text(key, DoorRules.name(c.dwelling()), n) : Notify.text(key, DoorRules.name(c.dwelling()), n, s.next().crates);
        return out.append(" ").append(Notify.text(toll(server, c, town) == 0 ? "civ.doors.toll_yours" : "civ.doors.toll"));
    }

    /** The day: each low city sends a load to the nearest land cities, and gets one from each. */
    static void dawn(MinecraftServer server) {
        if (dev.primordia.neoforge.util.SharedTestWorld.is(server)) return;
        for (UUID id : FreeCities.all(server)) RivalCityData.get(server).get(id).filter(c -> stands(server, c)).ifPresent(c -> trade(server, c));
    }

    private static void trade(MinecraftServer server, RivalCity c) {
        RivalCityData data = RivalCityData.get(server);
        data.all().stream().filter(o -> o.placed() && o.dim().equals(c.dim()) && o.dwelling().buildable() && data.onMap(o) && !EarlyCities.asleep(server, o.id()))
                .sorted(Comparator.comparingDouble((RivalCity o) -> RivalActs.distance(c, o)).thenComparing(RivalCity::id)).limit(DoorRules.PARTNERS).toList().forEach(o -> trade(server, c, o));
    }

    private static void trade(MinecraftServer server, RivalCity c, RivalCity other) {
        for (RivalCity from : List.of(c, other)) {
            RivalCity to = from == c ? other : c;
            Markets.send(server, from, to).ifPresent(l -> passed(server, c, l.crates(), DoorRules.toll((double) l.crates() * CityMarket.of(server, to, null).pays(l.item()))));
        }
    }

    // ---- what stands there -----------------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        for (UUID id : FreeCities.all(server)) {
            RivalCity c = RivalCityData.get(server).get(id).orElse(null);
            ServerLevel level = c == null || !stands(server, c) ? null : RivalCities.level(server, c.dim()).orElse(null);
            if (level == null) { hide(server, id); continue; }
            BlockPos k = keeper(level, c);
            double far = Double.MAX_VALUE;
            for (ServerPlayer p : level.players()) if (!p.isSpectator()) far = Math.min(far, p.position().distanceTo(Vec3.atBottomCenterOf(k)));
            if (far > HIDE || far > SHOW && !FOLK.get().containsKey(id)) hide(server, id);
            else tend(level, c);
        }
    }

    /** Puts up what isn't there yet, and shows the door's people. */
    static void tend(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        BlockPos place = place(level, c);
        int r = DoorShape.YARD_TO + 1;
        if (!level.hasChunksAt(place.offset(-r, 0, -r), place.offset(r, 0, r))) return;
        Data data = Data.get(server);
        Door d = data.doors.computeIfAbsent(c.id(), k -> new Door());
        DoorRules.Stage stage = DoorRules.stage(d.crates);
        if (d.laid <= stage.ordinal() || !blockAt(level, place, DoorShape.mark(c.dwelling()))) {
            if (dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS)) lay(level, c, place, stage, d.laid == 0);
            d.laid = stage.ordinal() + 1;
            data.setDirty();
        }
        if (!level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at(place, DoorShape.keeper(c.dwelling()))))) return;
        List<UUID> folk = folk(server, c.id());
        folk.removeIf(id -> !(level.getEntity(id) instanceof CreatureEntity e) || !e.isAlive());
        stand(level, c, folk, KEEPER, 0, at(place, DoorShape.keeper(c.dwelling())));
        if (stage != DoorRules.Stage.DOOR_TOWN) return;
        int n = 0;
        for (int[] o : DoorShape.guards(c.dwelling())) stand(level, c, folk, GUARD, n++, at(place, o));
    }

    /** Those of a city's people who are out at its door or its home market. */
    static List<UUID> folk(MinecraftServer server, UUID city) {
        return FOLK.get().computeIfAbsent(city, k -> new ArrayList<>());
    }

    private static void stand(ServerLevel level, RivalCity c, List<UUID> folk, String role, int n, BlockPos post) {
        stand(level, c, folk, role, n, post, post.offset(0, 0, c.dwelling() == Dwelling.WATER ? 4 : -4), Notify.text(role.equals(KEEPER) ? "civ.doors.keeper" : "civ.doors.guard", c.name(), DoorRules.name(c.dwelling())));
    }

    /** One of its people at its post: called there if it isn't out yet, and put back if it strayed. */
    static void stand(ServerLevel level, RivalCity c, List<UUID> folk, String role, int n, BlockPos post, BlockPos towards, Component name) {
        for (UUID id : folk)
            if (level.getEntity(id) instanceof CreatureEntity e && role.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE)) && n-- == 0) {
                if (e.position().distanceTo(Vec3.atBottomCenterOf(post)) > 1.5) {
                    e.getNavigation().stop();
                    e.teleportTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5);
                }
                return;
            }
        CreatureEntity e = RivalCityWorld.apart(level, c, role, post, Vec3.atCenterOf(towards));
        if (e == null) return;
        e.setCustomName(name);
        folk.add(e.getUUID());
    }

    static void hide(MinecraftServer server, UUID city) {
        List<UUID> folk = FOLK.get().remove(city);
        if (folk != null) for (UUID id : folk) for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof CreatureEntity e) RivalCityWorld.leave(e);
    }

    private static boolean blockAt(ServerLevel level, BlockPos place, DoorShape.Block b) {
        return Building.stateOf(b.state()).filter(s -> level.getBlockState(place.offset(b.x(), b.y(), b.z())).is(s.getBlock())).isPresent();
    }

    /** Lays a door, without touching what somebody built or another's land. The yard before a gatehouse is levelled the first time. */
    private static void lay(ServerLevel level, RivalCity c, BlockPos place, DoorRules.Stage stage, boolean first) {
        boolean sea = c.dwelling() == Dwelling.WATER;
        Claimant me = RivalCityWorld.claimant(c.id());
        if (!sea && first) for (int x = -DoorShape.YARD; x <= DoorShape.YARD; x++) for (int z = DoorShape.YARD_FROM; z <= DoorShape.YARD_TO; z++) {
            if (foreign(level, me, place.offset(x, 0, z))) continue;
            for (int y = DoorShape.CLEAR; y >= 1; y--) {
                BlockPos at = place.offset(x, y, z);
                if (natural(level, at) && !level.getBlockState(at).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
            }
            for (int y = -1; y >= -FILL; y--) {
                BlockPos at = place.offset(x, y, z);
                BlockState is = level.getBlockState(at);
                if (!is.canBeReplaced()) break;
                level.setBlock(at, Blocks.STONE.defaultBlockState(), QUIET);
            }
        }
        for (DoorShape.Block b : DoorShape.of(c.dwelling(), stage)) {
            BlockPos at = place.offset(b.x(), b.y(), b.z());
            Optional<BlockState> st = Building.stateOf(b.state());
            if (st.isEmpty() || foreign(level, me, at) || !natural(level, at)) continue;
            BlockState is = level.getBlockState(at);
            // On the water it takes only what is open, but for the pool, which is let into the landing stage.
            if (sea && b.y() != 0 && b.y() != -1 && !is.canBeReplaced() || sea && Math.max(Math.abs(b.x()), Math.abs(b.z())) > LowGround.STAGE && !is.canBeReplaced()) continue;
            BlockState want = sea ? LowCityWorld.wet(level, at, st.get()) : st.get();
            if (is != want) level.setBlock(at, want, QUIET);
        }
    }

    static boolean foreign(ServerLevel level, Claimant me, BlockPos at) {
        return Claims.ownerAt(level.getServer(), level.dimension(), at).filter(o -> !o.equals(me)).isPresent();
    }

    /** Whether nobody built this block: neither by its kind nor by what it holds. */
    static boolean natural(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return !RivalCityWorld.made(s) && !s.hasBlockEntity() && s.getDestroySpeed(level, at) >= 0 || s.isAir() || s.liquid();
    }

    // ---- saved -----------------------------------------------------------------------------------------------------------

    static void forget(MinecraftServer server, UUID city) {
        hide(server, city);
        PLACES.get().remove(city);
        HomeMarkets.forget(city);
        Data d = Data.get(server);
        if (d.doors.remove(city) != null) d.setDirty();
    }

    private static final class Door {
        /** Crates that passed, and one more than the stage that was put up last (0 for nothing yet). */
        int crates, laid;
        /** A land city's home market, once it stands. */
        @Nullable Home home;
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_doors";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<UUID, Door> doors = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            doors.forEach((city, d) -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("City", city);
                t.putInt("Crates", d.crates);
                t.putInt("Laid", d.laid);
                if (d.home != null) {
                    t.putString("Home", d.home.shape().name());
                    t.putLong("HomeAt", d.home.at().asLong());
                }
                list.add(t);
            });
            tag.put("Doors", list);
            return Versioned.stamp(tag, SaveFormats.DOORS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.DOORS);
            Data out = new Data();
            for (Tag x : tag.getList("Doors", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (!t.hasUUID("City")) continue;
                Door d = new Door();
                d.crates = Math.max(0, t.getInt("Crates"));
                d.laid = Math.max(0, Math.min(DoorRules.Stage.values().length, t.getInt("Laid")));
                HomeShape.byName(t.getString("Home")).ifPresent(s -> d.home = new Home(s, BlockPos.of(t.getLong("HomeAt"))));
                out.doors.put(t.getUUID("City"), d);
            }
            return out;
        }
    }

    // ---- tests -----------------------------------------------------------------------------------------------------------

    /** Test tools: crates pass a city's door by themselves, and what it grows to is put up at once. */
    public static void passNow(MinecraftServer server, RivalCity c, int crates, int toll) {
        passed(server, c, crates, toll);
        RivalCities.level(server, c.dim()).filter(l -> stands(server, c)).ifPresent(l -> {
            RivalCityWorld.make(l, place(l, c), DoorShape.YARD_TO + 1);
            tend(l, c);
        });
    }

    /** Test hook: one day's loads between a low city and a city on the land. */
    public static void forTestsTrade(MinecraftServer server, RivalCity c, RivalCity other) {
        trade(server, c, other);
    }

    /** A city on the land at a place, on record only. */
    public static RivalCity forTestsLand(ServerLevel level, BlockPos at, long seed) {
        RivalCity c = RivalCities.create(level, seed, new int[] {at.getX(), at.getZ()}, 3, WorldClock.day(level.getServer())).at(at.getX(), at.getY(), at.getZ());
        RivalCityData.get(level.getServer()).put(c);
        return c;
    }

    public static void forTestsTend(ServerLevel level, RivalCity c) {
        tend(level, c);
    }

    public static List<CreatureEntity> forTestsFolk(ServerLevel level, UUID city) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : FOLK.get().getOrDefault(city, List.of())) if (level.getEntity(id) instanceof CreatureEntity e) out.add(e);
        return out;
    }

    public static Data forTestsAgain(MinecraftServer server) {
        return Data.load(Data.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
    }

    @Nullable
    public static Home forTestsHome(Data d, UUID city) {
        return d.doors.containsKey(city) ? d.doors.get(city).home : null;
    }

    public static int forTestsCrates(Data d, UUID city) {
        return d.doors.containsKey(city) ? d.doors.get(city).crates : 0;
    }
}
