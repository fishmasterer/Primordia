package dev.primordia.neoforge.civ.war;

import dev.primordia.core.util.Ids;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.HideoutRules;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Robbers' hideouts (docs/roaming-parties.md, "Hideouts", rules in {@link HideoutRules}): where the bands of {@link Roamers} come from and
 * bring what they take, until somebody clears one out ({@code civ/field/HideoutRaid}). They are records in a file of their own. While a
 * player is near, a camp of block displays and a few of the robbers stand for one; no block is placed, and nothing of it is saved.
 */
public final class Hideouts {
    private Hideouts() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /** @param quiet the last day robbers keep off a road where a hideout fell, by {@link Roamers#road} */
    public record Kept(List<Hideout> all, Map<String, Long> quiet, long day) {
        static final Kept NONE = new Kept(List.of(), Map.of(), -1);

        public Kept {
            all = List.copyOf(all);
            quiet = Map.copyOf(quiet);
        }
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_hideouts";
        private static final Codec<Squad> SQUAD = CompoundTag.CODEC.comapFlatMap(t -> SquadNbt.read(t).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Not a stack: " + t)), SquadNbt::write);
        private static final Codec<Hideout> HIDEOUT = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Hideout::id),
                WorldCodecs.UUID.fieldOf("A").forGetter(Hideout::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Hideout::b),
                Codec.STRING.fieldOf("Dim").forGetter(Hideout::dim),
                Codec.DOUBLE.fieldOf("X").forGetter(Hideout::x),
                Codec.DOUBLE.fieldOf("Z").forGetter(Hideout::z),
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Hideout::name),
                WorldCodecs.field(Codec.INT, "Level", 1).forGetter(Hideout::level),
                WorldCodecs.field(WorldCodecs.list(SQUAD).xmap(Roster::new, Roster::stacks), "Stacks", Roster.NONE).forGetter(Hideout::roster),
                WorldCodecs.UUID.fieldOf("Chief").forGetter(Hideout::chief),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Stash", Map.<String, Integer>of()).forGetter(Hideout::stash),
                Codec.LONG.fieldOf("Until").forGetter(Hideout::until),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID).<Set<UUID>>xmap(HashSet::new, List::copyOf), "Known", Set.<UUID>of()).forGetter(Hideout::known)
        ).apply(i, Hideout::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(HIDEOUT, () -> SaveBackups.unreadable(NAME)), "All", List.<Hideout>of()).forGetter(Kept::all),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "Quiet", Map.<String, Long>of()).forGetter(Kept::quiet),
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Kept::day)
        ).apply(i, Kept::new));
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.HIDEOUTS, CODEC, () -> Kept.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static List<Hideout> all(MinecraftServer server) {
        return Data.get(server).get().all();
    }

    public static Optional<Hideout> get(MinecraftServer server, UUID id) {
        return all(server).stream().filter(h -> h.id().equals(id)).findFirst();
    }

    /** The one by the road between two cities. */
    static Optional<Hideout> on(MinecraftServer server, UUID a, UUID b) {
        return all(server).stream().filter(h -> h.on(a, b)).findFirst();
    }

    /** Whether robbers may come to a road: they live there already, or there is room for one more hideout and none fell there lately. */
    static boolean open(MinecraftServer server, UUID a, UUID b, int most) {
        if (on(server, a, b).isPresent()) return true;
        return all(server).size() < most && Data.get(server).get().quiet().getOrDefault(Roamers.road(a, b), -1L) < WorldClock.day(server);
    }

    /** The band out from a hideout. */
    public static Optional<Roamer> band(MinecraftServer server, Hideout h) {
        return Roamers.all(server).stream().filter(r -> of(h, r)).findFirst();
    }

    /** What a hideout has to fight with now: with the band's robbers, if they are back. */
    public static Hideout withBand(MinecraftServer server, Hideout h) {
        return Roamers.all(server).stream().filter(r -> home(h, r)).reduce(h, (x, r) -> x.with(x.roster().with(r.roster().stacks())), (x, y) -> y);
    }

    private static boolean home(Hideout h, Roamer r) {
        return of(h, r) && h.from(r.x(), r.z()) <= RoamRules.THERE * 2;
    }

    private static boolean of(Hideout h, Roamer r) {
        return r.band() && r.dim().equals(h.dim()) && h.from(r.hx(), r.hz()) < 1;
    }

    public static Component name(Hideout h) {
        return Notify.text("civ.hideout.title", h.name());
    }

    // ---- changing ---------------------------------------------------------------------------------------------------

    private static void change(MinecraftServer server, UnaryOperator<Kept> how) {
        Data.get(server).update(how);
    }

    static void put(MinecraftServer server, Hideout h) {
        change(server, k -> new Kept(java.util.stream.Stream.concat(k.all().stream().filter(o -> !o.id().equals(h.id())), java.util.stream.Stream.of(h)).toList(), k.quiet(), k.day()));
    }

    public static void change(MinecraftServer server, UUID id, UnaryOperator<Hideout> how) {
        get(server, id).ifPresent(h -> put(server, how.apply(h)));
    }

    private static void remove(MinecraftServer server, UUID id) {
        putAway(id);
        change(server, k -> new Kept(k.all().stream().filter(h -> !h.id().equals(id)).toList(), k.quiet(), k.day()));
    }

    /** Robbers have come to a road. If they have no hideout there yet they make one where they hide. */
    static Hideout settle(MinecraftServer server, UUID a, UUID b, Roamer band) {
        Hideout had = on(server, a, b).orElse(null);
        if (had != null) return had;
        int level = Math.max(1, Math.min(5, RivalCityData.get(server).get(a).map(RivalCity::level).orElse(1)));
        Squad one = band.roster().stacks().getFirst();
        UUID chief = Ids.next();
        Hideout h = new Hideout(Ids.next(), a, b, band.dim(), band.hx(), band.hz(), band.name(), level, home(level, chief, one.species(), one.home()), chief, Map.of(), WorldClock.day(server) + HideoutRules.LASTS, Set.of());
        put(server, h);
        return h;
    }

    /** All who stay at home, with their chief. */
    private static Roster home(int level, UUID chief, UUID species, Claimant from) {
        List<Squad> out = new ArrayList<>();
        int[] tiers = HideoutRules.tiers(level);
        for (int t = 0; t < tiers.length; t++) out.add(Squad.trained(Ids.next(), Squad.Rank.at(t + 1), Optional.empty(), tiers[t], species, from));
        out.add(Squad.trained(chief, HideoutRules.chief(level), Optional.empty(), 1, species, from));
        return new Roster(out);
    }

    /** A band is home with what it took. */
    static void stash(MinecraftServer server, Roamer band) {
        if (band.loot().isEmpty()) return;
        for (Hideout h : all(server)) if (of(h, band)) put(server, h.stashed(band.loot().get().item(), band.loot().get().crates()));
    }

    /** Somebody comes to clear one out: a band that is there fights beside those at home. */
    public static Optional<Hideout> attacked(MinecraftServer server, UUID id) {
        Hideout h = get(server, id).orElse(null);
        if (h == null) return Optional.empty();
        for (Roamer r : Roamers.takeBands(server, x -> home(h, x))) {
            stash(server, r);
            change(server, id, x -> x.with(x.roster().with(r.roster().stacks())));
        }
        BUSY.get().add(id);
        putAway(id);
        return get(server, id);
    }

    /** Whether somebody fights there now. */
    public static boolean busy(UUID id) {
        return BUSY.get().contains(id);
    }

    /** The fight there is over, and they have kept it. */
    public static void kept(UUID id) {
        BUSY.get().remove(id);
    }

    /** It has fallen: they are gone, those who are out too, and none come to that road for a while. Returns what it was. */
    public static Optional<Hideout> fallen(MinecraftServer server, UUID id) {
        BUSY.get().remove(id);
        Hideout h = get(server, id).orElse(null);
        if (h == null) return Optional.empty();
        // Whatever those out on the road have taken is lost with them.
        Roamers.takeBands(server, x -> of(h, x));
        remove(server, id);
        change(server, k -> new Kept(k.all(), WorldCodecs.with(k.quiet(), Roamers.road(h.a(), h.b()), WorldClock.day(server) + HideoutRules.QUIET), k.day()));
        dev.primordia.neoforge.civ.rival.Safety.cleared(server, h.a(), h.b());
        return Optional.of(h);
    }

    /** A player has spotted one. False if they knew it. */
    public static boolean spot(ServerPlayer p, Hideout h) {
        if (h.known().contains(p.getUUID())) return false;
        change(p.server, h.id(), x -> x.knownTo(p.getUUID()));
        Notify.event(p, "town", "skill.hideout", Notify.text("civ.roam.band", h.name()));
        return true;
    }

    // ---- each look --------------------------------------------------------------------------------------------------

    public static void register() {
        WorldClock.every(PartyRules.STEP, Hideouts::tick);
    }

    private static void tick(MinecraftServer server) {
        if (!Roamers.enabled() || server.getPlayerList().getPlayerCount() == 0) {
            for (UUID id : List.copyOf(SHOWN.get().keySet())) putAway(id);
            return;
        }
        long day = WorldClock.day(server);
        if (Data.get(server).get().day() != day) dawn(server, day);
        for (UUID id : List.copyOf(SHOWN.get().keySet())) if (get(server, id).isEmpty()) putAway(id);
        for (Hideout h : all(server)) {
            ServerLevel level = RivalCities.level(server, h.dim()).orElse(null);
            if (level == null) continue;
            double near = Double.MAX_VALUE;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator()) continue;
                double far = h.from(p.getX(), p.getZ());
                near = Math.min(near, far);
                if (far <= HideoutRules.SEEN && RivalCities.townOf(server, p.getUUID()).isPresent()) spot(p, h);
            }
            show(server, level, get(server, h.id()).orElse(h), near);
        }
    }

    /** A new day: those who fell are made up for, and a hideout nobody needs any more is left. */
    static void dawn(MinecraftServer server, long day) {
        boolean first = Data.get(server).get().day() < 0;
        change(server, k -> new Kept(k.all(), k.quiet(), day));
        if (first) return;
        RivalCityData cities = RivalCityData.get(server);
        for (Hideout h : all(server)) {
            if (busy(h.id())) continue;
            boolean road = cities.get(h.a()).filter(c -> Roamers.stands(server, c)).isPresent() && cities.get(h.b()).filter(cities::onMap).isPresent();
            if (!road || day > h.until() && band(server, h).isEmpty()) remove(server, h.id());
            else put(server, joined(h));
        }
    }

    /** With those who come to make up for the fallen, and a new chief for one who fell. */
    static Hideout joined(Hideout h) {
        Squad like = h.roster().stacks().stream().findFirst().orElse(null);
        if (like == null) return h;
        Roster r = h.roster();
        if (r.stack(h.chief()).isEmpty()) r = r.with(Squad.trained(h.chief(), HideoutRules.chief(h.level()), Optional.empty(), 1, like.species(), like.home()));
        int more = Math.min(HideoutRules.JOIN, HideoutRules.guards(h.level()) + 1 - r.size());
        return h.with(more <= 0 ? r : r.with(Squad.trained(Ids.next(), Squad.Rank.LEVY, Optional.empty(), more, like.species(), like.home())));
    }

    // ---- what is seen of it -----------------------------------------------------------------------------------------

    private record Shown(List<Display.BlockDisplay> camp, List<CreatureEntity> robbers, List<ArmyWalk> walks, int crates) {}

    /** How many of them are seen about the fire, their chief among them. */
    private static final int ABOUT = 4;
    /** Crates one barrel stands for. */
    private static final int BARREL = 3;

    private static final ServerScoped<Map<UUID, Shown>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: set up again from the record
    private static final ServerScoped<Set<UUID>> BUSY = ServerScoped.of(HashSet::new); // memory-only: a restart ends the fight; who fell is written down already

    /** The hideout a creature stands for. */
    public static Optional<UUID> standsFor(Entity e) {
        for (var s : SHOWN.get().entrySet()) if (s.getValue().robbers.contains(e)) return Optional.of(s.getKey());
        return Optional.empty();
    }

    /** Their chief at the fire. */
    public static Optional<CreatureEntity> chief(UUID id) {
        return Optional.ofNullable(SHOWN.get().get(id)).filter(s -> !s.robbers.isEmpty()).map(s -> s.robbers.getFirst()).filter(c -> !c.isRemoved());
    }

    /** The middle of the camp on the ground. */
    public static BlockPos middle(ServerLevel level, Hideout h) {
        return Grounds.stand(level, h.x(), h.z(), h.x() + 1, h.z());
    }

    private static void show(MinecraftServer server, ServerLevel level, Hideout h, double near) {
        Shown s = SHOWN.get().get(h.id());
        boolean busy = busy(h.id());
        if (s != null && (near > Armies.HIDE || s.crates != h.crates() || s.camp.stream().anyMatch(Entity::isRemoved) || !busy && s.robbers.stream().anyMatch(Entity::isRemoved) || busy == !s.robbers.isEmpty())) {
            putAway(h.id());
            s = null;
        }
        if (s != null) {
            for (ArmyWalk w : s.walks) w.to(null, false, 1); // they keep to the fire
            return;
        }
        if (near > Armies.SHOW || !level.isPositionEntityTicking(BlockPos.containing(h.x(), 0, h.z()))) return;
        BlockPos at = middle(level, h);
        List<CreatureEntity> robbers = busy ? List.of() : robbers(server, level, h, at);
        SHOWN.get().put(h.id(), new Shown(camp(level, at, h.crates()), robbers, robbers.stream().map(c -> new ArmyWalk(c, false, List::of)).toList(), h.crates()));
    }

    /** Their chief and a few of the others, whom nobody can hurt before the fight begins. */
    private static List<CreatureEntity> robbers(MinecraftServer server, ServerLevel level, Hideout h, BlockPos at) {
        Genome body = h.roster().stacks().stream().findFirst().flatMap(s -> SpeciesRegistry.get(server).find(s.species())).map(s -> s.body()).orElse(null);
        if (body == null) return List.of();
        List<Squad> who = new ArrayList<>();
        h.roster().stack(h.chief()).ifPresent(who::add);
        for (Squad s : h.roster().stacks()) if (!s.id().equals(h.chief())) for (int i = 0; i < s.size() && who.size() < ABOUT; i++) who.add(s);
        List<CreatureEntity> out = new ArrayList<>();
        for (int i = 0; i < who.size(); i++) {
            CreatureEntity c = Armies.fighter(level, h.id(), who.get(i), body, 0x3A3A3A).orElse(null);
            if (c == null) break;
            c.setInvulnerable(true);
            double turn = i * Math.PI * 2 / ABOUT + Math.PI / 4;
            Armies.set(level, c, ground(level, at, (int) Math.round(Math.cos(turn) * 3), (int) Math.round(Math.sin(turn) * 3)).below());
            c.setYRot((float) Math.toDegrees(Math.atan2(c.getX() - at.getX() - 0.5, at.getZ() + 0.5 - c.getZ())));
            if (!level.addFreshEntity(c)) {
                Armies.unmake(c);
                break;
            }
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            if (i == 0) {
                c.setArmyFlag(h.roster().fit(WorldClock.day(server)));
                c.setCustomName(name(h).copy().withStyle(ChatFormatting.DARK_RED));
                c.setCustomNameVisible(true);
            }
            out.add(c);
        }
        return out;
    }

    /** The ground so far from a camp's middle, no more than a few steps up or down from it. */
    private static BlockPos ground(ServerLevel level, BlockPos at, int x, int z) {
        BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.offset(x, 0, z));
        return Math.abs(p.getY() - at.getY()) <= 4 ? p : at.offset(x, 0, z);
    }

    /** A fire with logs to sit on, three tents round it, and a barrel for every few crates they have. */
    private static List<Display.BlockDisplay> camp(ServerLevel level, BlockPos at, int crates) {
        List<Display.BlockDisplay> out = new ArrayList<>();
        fire(level, out, at);
        tent(level, out, ground(level, at, -7, 0), Direction.EAST);
        tent(level, out, ground(level, at, 0, -7), Direction.SOUTH);
        tent(level, out, ground(level, at, 7, 3), Direction.WEST);
        for (int i = 0; i < (crates + BARREL - 1) / BARREL; i++)
            add(level, out, ground(level, at, -4, -4 - i % 2).above(i / 2), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        return out;
    }

    /** A fire with two logs to sit on. */
    static void fire(ServerLevel level, List<Display.BlockDisplay> out, BlockPos at) {
        add(level, out, at, Blocks.CAMPFIRE.defaultBlockState());
        BlockState log = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        add(level, out, ground(level, at, 2, 0), log.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z));
        add(level, out, ground(level, at, 0, 2), log.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
    }

    /** Three blocks wide and three deep, its open end this way. */
    static void tent(ServerLevel level, List<Display.BlockDisplay> out, BlockPos at, Direction open) {
        Direction side = open.getClockWise();
        for (int d = -1; d <= 1; d++) {
            BlockPos row = at.relative(open, d);
            BlockState roof = Blocks.DARK_OAK_STAIRS.defaultBlockState();
            add(level, out, row.relative(side), roof.setValue(StairBlock.FACING, side.getOpposite()));
            add(level, out, row.relative(side.getOpposite()), roof.setValue(StairBlock.FACING, side));
            add(level, out, row.above(), Blocks.DARK_OAK_SLAB.defaultBlockState());
        }
        add(level, out, at.relative(open.getOpposite()), Blocks.BROWN_WOOL.defaultBlockState());
    }

    private static void add(ServerLevel level, List<Display.BlockDisplay> out, BlockPos at, BlockState block) {
        Display.BlockDisplay d = Vehicles.missile(level, Vec3.atCenterOf(at), block, new Vec3(1, 1, 1), null);
        if (d == null) return;
        d.addTag(CampFrames.TAG); // one that a crash left in the save is refused when its chunk loads
        out.add(d);
    }

    private static void putAway(UUID id) {
        Shown s = SHOWN.get().remove(id);
        if (s == null) return;
        s.camp.forEach(Entity::discard);
        s.robbers.forEach(Armies::unmake);
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** Robbers settle at a place by the road from the city nearest a player to its neighbour, with some crates. Empty where no city is near enough. */
    public static Optional<Hideout> forTestsNear(ServerPlayer p, double x, double z) {
        return Roamers.forTestsNear(p, false).map(r -> {
            Roamers.takeBands(p.server, o -> o.id().equals(r.id()));
            on(p.server, r.city(), r.purpose().target()).ifPresent(h -> remove(p.server, h.id()));
            Roamer there = new Roamer(r.id(), r.kind(), r.city(), r.name(), r.roster(), r.purpose(), r.dim(), x, z, x, z, r.food(), r.setOut(), r.inside(), r.until(), r.loot());
            Hideout h = settle(p.server, r.city(), r.purpose().target(), there).stashed("minecraft:leather", 4);
            put(p.server, h);
            return h;
        });
    }

    /** Robbers settle by a road where a test's band hides. */
    public static Hideout forTestsSettle(MinecraftServer server, UUID a, UUID b, Roamer band) {
        return settle(server, a, b, band);
    }

    public static void forTestsDawn(MinecraftServer server, long day) {
        dawn(server, day);
    }

    public static boolean forTestsOpen(MinecraftServer server, UUID a, UUID b, int most) {
        return open(server, a, b, most);
    }

    /** Everything is gone and nothing is remembered. */
    public static int forTestsClear(MinecraftServer server) {
        int n = all(server).size();
        for (UUID id : List.copyOf(SHOWN.get().keySet())) putAway(id);
        change(server, k -> Kept.NONE);
        return n;
    }

    public static void forTestsForget(MinecraftServer server, UUID id) {
        remove(server, id);
    }

    /** Whether everything kept reads back as it was written. */
    public static boolean forTestsReadsBack(MinecraftServer server) {
        Kept k = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, k).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(k::equals).isPresent();
    }
}
