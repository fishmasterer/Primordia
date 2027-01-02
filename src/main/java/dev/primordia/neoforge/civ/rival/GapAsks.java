package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Ask;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Build;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.civ.rival.CityNeeds.Suit;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.social.SocialRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import dev.primordia.neoforge.voyage.Adventures;
import dev.primordia.neoforge.wild.Settled;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import dev.primordia.neoforge.wild.spawn.WildMark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * What a city asks because its own people can't do it ({@link CityNeeds}), in the world: the thing to fetch, one of theirs who is lost and the hunter
 * after them (docs/city-missions.md). Where each is and how far it has come is saved with its mission ({@link CityAsks}); what stands in the world is
 * put there when a member comes near and taken away when they leave. Two towns with the same ask have each their own.
 * What is public here is the work of an ask whoever asked, for the camps of other planets ({@code CampAsks}) and Minecraft's villagers ({@code VillagerAsks}).
 */
public final class GapAsks {
    private GapAsks() {}

    private static final String TAG = "PrimordiaAsked";
    public static final int STEP = 10, A_SECOND = 20 / STEP;
    /** Shown while a member is this near, and put away past the second. A hunter is there from further off. */
    public static final int SHOW = 48, HIDE = 72;
    private static final int HUNTS = 72, GONE = 104;
    /** How far a hunter prowls round its den, how many places are looked at for each ask, and how far a spot may shift when its land has loaded. */
    private static final int PROWL = 20, LOOKS = 48, SHIFT = 16;
    /** Steps of a crouch that takes somebody up. */
    public static final int CROUCH = 4;
    /** Steps a frightened hunter runs before it is gone. */
    private static final int RUNS = 16;
    private static final int COLOUR = 0xE8C547;

    /** What stands in the world now for a mission. */
    private static final class Live {
        @Nullable Entity thing;
        @Nullable TraderEscort.Walk walk;
        /** How long it has been seen to, in seconds of an ordinary body, or how long the lost one has been guarded. */
        double work = -1;
        int steps;
        boolean settled, sensed, wooed;
        final Map<UUID, Integer> crouch = new HashMap<>();

        @Nullable CreatureEntity creature() {
            return thing instanceof CreatureEntity c && !c.isRemoved() ? c : null;
        }
    }

    /** A hunter that was frightened off, and the way it runs. */
    private static final class Runs {
        final CreatureEntity who;
        final Vec3 way;
        int left = RUNS;

        Runs(CreatureEntity who, Vec3 way) {
            this.who = who;
            this.way = way;
        }
    }

    private record Key(UUID town, UUID city) {}

    private record Look(UUID city, UUID town, long window, Kind kind, String reach) {}

    private static final ServerScoped<Map<Key, Live>> live = ServerScoped.of(HashMap::new); // memory-only: what stands in the world, put back from the saved missions
    private static final ServerScoped<List<Runs>> running = ServerScoped.of(ArrayList::new); // memory-only: a few seconds
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session, so stray saved copies are dropped
    private static final ServerScoped<Map<Look, Optional<BlockPos>>> looked = ServerScoped.of(HashMap::new); // memory-only: reading land from noise is slow, and gives the same again

    static void register() {
        WorldClock.every(STEP, GapAsks::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && isAsked(e.getEntity()) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getServer() != null) died(c.getServer(), c, e.getSource().getEntity());
        });
    }

    // ---- what is asked ----------------------------------------------------------------------------------------------

    private static Optional<Genome> body(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> s.body());
    }

    private static List<Ask> needs(MinecraftServer server, RivalCity c, boolean hostile) {
        return body(server, c).map(g -> CityNeeds.asks(CityNeeds.Folk.of(g, PartDataLoader.INSTANCE, c.dwelling()), hostile)).orElse(List.of());
    }

    /** Draws what a city asks, leaving out what the land round it has no place for. */
    static Optional<Ask> offer(MinecraftServer server, RivalCity c, Town t, long window, Function<List<Ask>, Optional<Ask>> draw) {
        List<Ask> needs = c.dim().equals(t.hall().dim()) ? needs(server, c, PrimordiaConfig.hostileAllowed(server)) : List.of();
        while (true) {
            Optional<Ask> a = draw.apply(needs);
            if (a.isEmpty() || !a.get().kind().gap() || place(server, c, t, window, a.get()).isPresent()) return a;
            Ask no = a.get();
            needs = needs.stream().filter(x -> x.kind() != no.kind() || x.kind() == Kind.FETCH && CityNeeds.reach(x.target()) != CityNeeds.reach(no.target())).toList();
        }
    }

    /** The mission of an ask that was taken on, with its place. Empty if there is no such place any more. */
    static Optional<Mission> taken(MinecraftServer server, RivalCity c, Town t, Ask a, long window, long online) {
        Optional<BlockPos> at = place(server, c, t, window, a);
        Optional<ServerLevel> level = RivalCities.level(server, c.dim());
        if (at.isEmpty() || level.isEmpty()) return Optional.empty();
        String target = switch (a.kind()) {
            case FIND -> Long.toString(at.get().asLong());
            case DRIVE -> hunter(level.get(), c, at.get());
            default -> a.target();
        };
        int[] to = a.kind() == Kind.FIND ? CityNeeds.circle(at.get().getX(), at.get().getZ()) : new int[]{at.get().getX(), at.get().getZ()};
        CityAsks.tell(server, t, "where", c.name(), round(Math.hypot(to[0] - c.x(), to[1] - c.z())), compass(to[0] - c.x(), to[1] - c.z()));
        return Optional.of(Mission.taken(new Ask(a.kind(), target), c.id(), window, online, at.get().asLong()));
    }

    /** What the governor's words go by beside the kind: the ground they can't take, or where they live. */
    static String why(RivalCity c, Ask a) {
        return !a.kind().gap() ? "" : a.kind() == Kind.FETCH ? "." + CityNeeds.reach(a.target()).id() : c.dwelling() == Dwelling.WATER ? ".sea" : c.dwelling() == Dwelling.UNDERGROUND ? ".caves" : ".land";
    }

    /** What stands under the governor's words: whom it suits, what guarding pays, and what the first time teaches. */
    static List<Component> notes(ServerPlayer p, RivalCity c, Town t, Ask a) {
        List<Component> out = new ArrayList<>();
        if (!a.kind().gap()) return out;
        out.add(suits(p, a));
        if (a.kind() == Kind.FIND) out.add(Notify.text("civ.missions.terms.guarded", CityNeeds.GUARD / 60, Money.text(dev.primordia.neoforge.civ.SellBack.difficulty(p.server).pays(CityMissions.pay(Kind.FIND, true)))));
        if (teaches(p.server, c, t, a.kind())) body(p.server, c).flatMap(g -> Adventures.next(p, g)).ifPresent(part -> out.add(Notify.text("civ.missions.terms.part", Progression.prettyPart(part))));
        return out;
    }

    /** Whom an ask suits, with a tick for what this player or a creature of theirs beside them has. */
    public static Component suits(ServerPlayer p, Ask a) {
        return suits(p, CityNeeds.suits(a));
    }

    public static Component suits(ServerPlayer p, List<Suit> suits) {
        List<Build> here = new ArrayList<>();
        here.add(build(p));
        for (CreatureEntity f : friends(p.serverLevel(), List.of(p), p.position(), 16)) here.add(build(f));
        MutableComponent marks = Component.empty();
        for (Suit s : suits) {
            Component name = Notify.text("civ.missions.suit." + s.id());
            if (!marks.getSiblings().isEmpty()) marks.append(", ");
            marks.append(here.stream().anyMatch(s::of) ? Notify.text("civ.missions.suits.have", name) : name);
        }
        return Notify.text("civ.missions.suits", marks);
    }

    // ---- bodies -----------------------------------------------------------------------------------------------------

    private static Optional<Genome> genome(LivingEntity e) {
        return e instanceof ServerPlayer p ? Forms.genome(p) : e instanceof CreatureEntity c ? c.genome() : Optional.empty();
    }

    /** An ordinary body is that of a player who has none yet: it has legs, and nothing else counts. */
    public static Build build(LivingEntity e) {
        return genome(e).map(g -> build(g, Adventures.body(e).strong())).orElse(new Build(Set.of(), Set.of(Sense.EYES), true, false, false));
    }

    private static Build build(Genome g, boolean strong) {
        return new Build(StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities(), Senses.of(g, PartDataLoader.INSTANCE).has(), Build.legs(g, PartDataLoader.INSTANCE), strong,
                SocialRules.powers(g, PartDataLoader.INSTANCE).values().stream().anyMatch(n -> n > 0));
    }

    public static double size(LivingEntity e) {
        double own = genome(e).map(g -> Senses.of(g, PartDataLoader.INSTANCE).size()).orElse(dev.primordia.core.skill.ScoutRules.SIZE);
        return e instanceof CreatureEntity c ? own * c.rank().scale * c.getAgeScale() : own;
    }

    /** The members' own creatures near a place: companions, kin and heroes, whoever else is there. */
    public static List<CreatureEntity> friends(ServerLevel level, List<ServerPlayer> of, Vec3 at, double range) {
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(at, at).inflate(range), c -> c.isAlive() && !c.isDowned() && c.position().distanceTo(at) <= range && of.stream().anyMatch(c::isOwnedBy));
    }

    private static List<ServerPlayer> members(MinecraftServer server, Town t) {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p.isAlive() && !p.isSpectator()) out.add(p);
        }
        return out;
    }

    // ---- places -----------------------------------------------------------------------------------------------------

    /** Where an ask of this town's would be, or empty if the land has no such place. */
    private static Optional<BlockPos> place(MinecraftServer server, RivalCity c, Town t, long window, Ask a) {
        String reach = a.kind() == Kind.FETCH ? CityNeeds.reach(a.target()).id() : "";
        Map<Look, Optional<BlockPos>> all = looked.get();
        if (all.size() > 400) all.clear();
        return all.computeIfAbsent(new Look(c.id(), t.id(), window, a.kind(), reach), k -> find(server, c, t, a.kind(), a.target(), CityNeeds.seed(c.id(), t.id(), window, a.kind())));
    }

    private static Optional<BlockPos> find(MinecraftServer server, RivalCity c, Town t, Kind k, String target, long seed) {
        ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
        if (level == null) return Optional.empty();
        int[] ring = k == Kind.FETCH ? CityNeeds.FETCH : k == Kind.FIND ? CityNeeds.LOST : CityNeeds.HUNTER;
        // A great city covers the near part of a ring: then it is counted from its edge.
        int from = Math.max(ring[0], c.reach() + 24), to = Math.max(ring[1], from + ring[1] - ring[0]);
        Optional<BlockPos> at = find(level, c, t, k, target, seed, from, to);
        return at.isEmpty() && c.dwelling() == Dwelling.WATER && k != Kind.DRIVE ? find(level, c, t, k, target, seed + 1, to, CityNeeds.SEA_CITY) : at;
    }

    private static Optional<BlockPos> find(ServerLevel level, RivalCity c, Town t, Kind k, String target, long seed, int from, int to) {
        return look(level, k, target, c.dwelling() == Dwelling.WATER, c.x(), c.z(), seed, from, to, (x, z) -> free(level, t, new BlockPos(x, 0, z)));
    }

    /** A place for an ask of one kind between two distances of whoever asks, away from any settlement. */
    public static Optional<BlockPos> look(ServerLevel level, Kind k, String target, boolean sea, int cx, int cz, long seed, int from, int to, Free free) {
        Land land = new Land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level, level.dimensionType().hasSkyLight(), false);
        return look(land, k, target, sea, cx, cz, seed, from, to, (x, z) -> level.getWorldBorder().isWithinBounds(x, z) && free.at(x, z) && !Settled.near(level, x, z, 16));
    }

    /** Ground of one kind near a place on another planet, whose sea is no biome of its own but whatever lies low. */
    public static Optional<BlockPos> far(ServerLevel level, Reach r, int cx, int cz, long seed, Free free) {
        Land land = new Land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level, level.dimensionType().hasSkyLight(), true);
        return look(land, Kind.FETCH, r.id() + "|", false, cx, cz, seed, CityNeeds.FETCH[0], CityNeeds.FETCH[1], free);
    }

    public interface Free {
        boolean at(int x, int z);
    }

    private static Optional<BlockPos> look(Land land, Kind k, String target, boolean sea, int cx, int cz, long seed, int from, int to, Free free) {
        for (int n = 0; n < LOOKS; n++) {
            int[] d = CityNeeds.spot(seed, n, from, to);
            int x = cx + d[0], z = cz + d[1];
            if (!free.at(x, z)) continue;
            BlockPos at = k == Kind.FETCH ? land.ground(CityNeeds.reach(target), x, z) : k == Kind.DRIVE && sea ? land.water(x, z) : land.dry(x, z, 0);
            if (at != null) return Optional.of(at);
        }
        return Optional.empty();
    }

    /** Whether nobody but the town itself has claimed the land there. */
    private static boolean free(ServerLevel level, Town t, BlockPos at) {
        return Claims.ownerAt(level.getServer(), level.dimension(), at).filter(o -> !o.equals(new Claimant(Claimant.SETTLEMENT, t.id()))).isEmpty();
    }

    private static int sea(ServerLevel level) { return level.getChunkSource().getGenerator().getSeaLevel(); }

    /** The land as the world's noise makes it, read without loading any of it. */
    private record Land(ChunkGenerator gen, RandomState noise, LevelHeightAccessor tall, boolean sky, boolean anySea) {
        int height(Heightmap.Types type, int x, int z) {
            return gen.getBaseHeight(x, z, type, tall, noise);
        }

        /** Dry land so far above the sea; null if there is none there. */
        @Nullable
        BlockPos dry(int x, int z, int above) {
            int bed = height(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            return bed >= gen.getSeaLevel() + above && height(Heightmap.Types.WORLD_SURFACE_WG, x, z) == bed ? new BlockPos(x, bed, z) : null;
        }

        /** The floor under deep water. Only seas and rivers are looked at: their biome is quick to read, and hardly a lake is as deep. */
        @Nullable
        BlockPos deep(int x, int z) {
            var biome = anySea ? null : gen.getBiomeSource().getNoiseBiome(x >> 2, gen.getSeaLevel() >> 2, z >> 2, noise.sampler());
            if (biome != null && !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER)) return null;
            int bed = height(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            return bed <= gen.getSeaLevel() - CityNeeds.DEPTH ? new BlockPos(x, bed, z) : null;
        }

        @Nullable
        BlockPos water(int x, int z) {
            BlockPos bed = deep(x, z);
            return bed == null ? null : bed.above(3);
        }

        @Nullable
        BlockPos ground(Reach r, int x, int z) {
            return switch (r) {
                case HIGH -> dry(x, z, CityNeeds.HIGH);
                case SKY -> dry(x, z, 0);
                case DEEP -> deep(x, z);
                case DARK -> {
                    if (!sky) yield null;
                    var column = gen.getBaseColumn(x, z, tall, noise);
                    for (int y = CityNeeds.DARK_UNDER - 2; y > tall.getMinBuildHeight() + 8; y--)
                        if (column.getBlock(y).isAir() && column.getBlock(y + 1).isAir() && column.getBlock(y - 1).getFluidState().isEmpty() && !column.getBlock(y - 1).isAir()) yield new BlockPos(x, y, z);
                    yield null;
                }
            };
        }
    }

    /** Whether a spot is what it should be, now that its land is loaded. */
    private static boolean fits(ServerLevel level, Reach r, BlockPos at) {
        if (r == Reach.DEEP) {
            for (int i = 0; i < CityNeeds.DEPTH; i++) if (!level.getFluidState(at.above(i)).is(FluidTags.WATER)) return false;
            return true;
        }
        if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.getFluidState(at).isEmpty() || level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) return false;
        return switch (r) {
            case HIGH -> at.getY() >= sea(level) + CityNeeds.HIGH;
            case SKY -> level.canSeeSky(at);
            default -> at.getY() < CityNeeds.DARK_UNDER && level.getBrightness(LightLayer.SKY, at) == 0 && level.getBrightness(LightLayer.BLOCK, at) == 0;
        };
    }

    /** The nearest place to a spot that is what it should be, or the spot itself if there is none: caves, trees and builders come after the noise. */
    public static BlockPos settle(ServerLevel level, Reach r, BlockPos at) {
        if (fits(level, r, at)) return at;
        BlockPos best = null;
        for (int dx = -SHIFT; dx <= SHIFT; dx++) for (int dz = -SHIFT; dz <= SHIFT; dz++) {
            int x = at.getX() + dx, z = at.getZ() + dz;
            if (!level.isLoaded(new BlockPos(x, at.getY(), z))) continue;
            int low = r == Reach.DARK ? at.getY() - 12 : level.getHeight(r == Reach.DEEP ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), high = r == Reach.DARK ? at.getY() + 12 : low;
            for (int y = low; y <= high; y++) {
                BlockPos p = new BlockPos(x, y, z);
                if ((best == null || p.distSqr(at) < best.distSqr(at)) && fits(level, r, p)) best = p;
            }
        }
        return best == null ? at : best;
    }

    public static BlockPos surface(ServerLevel level, BlockPos at) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
    }

    // ---- once a step ------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        Set<Key> seen = new HashSet<>();
        if (CityAsks.enabled()) for (Town t : TownSavedData.get(server).all()) {
            for (Mission m : CityAsks.active(server, t.id())) {
                if (!m.kind().gap()) continue;
                seen.add(new Key(t.id(), m.giver()));
                step(server, t, m);
            }
        }
        for (Key k : List.copyOf(live.get().keySet())) if (!seen.contains(k)) away(server, k);
        for (Runs r : List.copyOf(running.get())) if (!run(r)) running.get().remove(r);
    }

    private static Live live(Key k) {
        return live.get().computeIfAbsent(k, x -> new Live());
    }

    /** Takes what stands in the world for a mission out of it. */
    private static void away(MinecraftServer server, Key k) {
        Live l = live.get().remove(k);
        if (l == null) return;
        putAway(l);
        Tracks.fade(server, scentIds(k));
    }

    private static void putAway(Live l) {
        Entity e = l.thing;
        l.thing = null;
        l.walk = null;
        if (e != null) unshow(e);
    }

    private static Mission put(MinecraftServer server, Town t, Mission from, Mission to) {
        return CityAsks.swap(server, t.id(), from, to) ? to : from;
    }

    /** One step of a mission of the three kinds. Public for tests. */
    public static void step(MinecraftServer server, Town t, Mission m) {
        RivalCity c = RivalCityData.get(server).get(m.giver()).orElse(null);
        ServerLevel level = RivalCities.level(server, t.hall().dim()).orElse(null);
        if (c == null || level == null || !m.active()) return;
        Live l = live(new Key(t.id(), m.giver()));
        l.steps++;
        if (l.thing != null && l.thing.isRemoved() && !(l.wooed && l.thing.getRemovalReason() == Entity.RemovalReason.DISCARDED)) putAway(l); // unloaded with its chunk: it comes back from the mission
        // Somebody has claimed the land: it is somewhere else, or nowhere any more.
        if (!m.sprung() && !(m.kind() == Kind.DRIVE && l.thing != null) && !free(level, t, BlockPos.of(m.at()))) {
            Optional<BlockPos> other = find(server, c, t, m.kind(), m.target(), CityNeeds.seed(c.id(), t.id(), m.window(), m.kind()) + 7 + m.at());
            if (other.isEmpty()) {
                CityAsks.closed(server, t, m);
                return;
            }
            away(server, new Key(t.id(), m.giver()));
            l = live(new Key(t.id(), m.giver()));
            Mission moved = m.at(other.get().asLong());
            if (m.kind() == Kind.FIND) moved = new Mission(m.kind(), m.giver(), Long.toString(other.get().asLong()), m.window(), m.due(), m.from(), m.state(), moved.at(), m.sprung());
            m = put(server, t, m, moved);
        }
        switch (m.kind()) {
            case FETCH -> fetch(server, level, t, c, m, l);
            case FIND -> find(server, level, t, c, m, l);
            case DRIVE -> drive(server, level, t, c, m, l);
            default -> {}
        }
    }

    // ---- fetching ---------------------------------------------------------------------------------------------------

    private static void fetch(MinecraftServer server, ServerLevel level, Town t, RivalCity c, Mission m, Live l) {
        if (m.sprung()) {
            putAway(l);
            return;
        }
        List<ServerPlayer> all = members(server, t);
        Reach r = CityNeeds.reach(m.target());
        boolean hour = CityNeeds.now(r, WorldClock.isNight(server));
        BlockPos at = BlockPos.of(m.at());
        // A hero sent there at the head of a party, whose body is made for the place: nobody need be near.
        if (hour && !all.isEmpty()) for (Party x : Armies.all(server)) {
            if (x.leader().kind() != Party.Leader.Kind.COMPANION || !x.town().equals(t.id()) || !x.dim().equals(t.hall().dim()) || Math.hypot(x.x() - at.getX(), x.z() - at.getZ()) > CityNeeds.SENT) continue;
            Hero h = Captains.of(server, x).filter(y -> suits(server, y, r)).orElse(null);
            if (h == null) continue;
            ServerPlayer gets = all.stream().filter(p -> p.getUUID().equals(h.owner())).findFirst().orElse(all.getFirst());
            fetched(server, t, c, m, gets, "fetched_by", h.name());
            putAway(l);
            return;
        }
        List<ServerPlayer> here = all.stream().filter(p -> p.level() == level).toList();
        double near = here.stream().mapToDouble(p -> Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ())).min().orElse(Double.MAX_VALUE);
        if (near > HIDE && l.thing != null) putAway(l);
        if (!level.isLoaded(at)) return;
        Mission now = m;
        if (near <= SHOW && !l.settled) {
            l.settled = true;
            BlockPos to = settle(level, r, at);
            if (!to.equals(at)) now = put(server, t, m, m.at(to.asLong()));
        }
        BlockPos spot = BlockPos.of(now.at());
        Vec3 middle = Vec3.atBottomCenterOf(spot);
        if (near <= SHOW && l.thing == null) l.thing = show(level, middle, item(m));
        if (l.thing != null) shines(level, middle);
        List<ServerPlayer> by = here.stream().filter(p -> p.position().distanceTo(middle) <= CityNeeds.NEAR).toList();
        List<CreatureEntity> friends = friends(level, all, middle, CityNeeds.NEAR);
        boolean friend = friends.stream().anyMatch(f -> CityNeeds.suits(r, build(f)));
        if (by.isEmpty() && !friend) return;
        if (!hour) {
            if (l.steps % (3 * A_SECOND) == 0) for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.NOTE, "civ.missions.fetch.by_day");
            return;
        }
        l.work = gathered(level, spot, l.work, pace(r, by, friend), item(m), by);
        if (l.work < CityNeeds.TAKES) return;
        ServerPlayer gets = !by.isEmpty() ? by.getFirst() : all.stream().filter(p -> friends.stream().anyMatch(f -> f.isOwnedBy(p))).findFirst().orElse(all.getFirst());
        fetched(server, t, c, now, gets, "fetched", by.isEmpty() ? friends.getFirst().getName().getString() : gets.getGameProfile().getName());
        putAway(l);
    }

    /** How far the gathering of a thing has come after one more step of it, and it is done at {@link CityNeeds#TAKES}. {@code pace} is that of a second. */
    public static double gathered(ServerLevel level, BlockPos spot, double work, int pace, ItemStack what, List<ServerPlayer> by) {
        // What is done stays done: one who has to come up for air goes on where they left it.
        double now = Math.max(0, work) + (double) pace / A_SECOND;
        for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.HINT, "civ.missions.fetch.work", what.getHoverName(), (int) Math.min(100, 100 * now / CityNeeds.TAKES));
        if (now >= CityNeeds.TAKES) level.playSound(null, spot, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1, 1.2f);
        return now;
    }

    /** The glitter over a thing that lies there. */
    public static void shines(ServerLevel level, Vec3 middle) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, middle.x, middle.y + 1.5, middle.z, 3, 0.15, 1, 0.15, 0.01);
    }

    /** How fast those who are there gather. {@code friend} is whether a creature of theirs is there whom it suits. */
    public static int pace(Reach r, List<ServerPlayer> by, boolean friend) {
        return by.stream().mapToInt(p -> CityNeeds.pace(CityNeeds.suits(r, build(p)), friend)).max().orElse(CityNeeds.pace(false, true));
    }

    private static boolean suits(MinecraftServer server, Hero h, Reach r) {
        return Heroes.body(server, h).filter(g -> CityNeeds.suits(r, build(g, false))).isPresent();
    }

    private static ItemStack item(Mission m) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(CityNeeds.item(m.target()))), CityNeeds.AMOUNT);
    }

    /** It is theirs, to take to the governor. */
    private static void fetched(MinecraftServer server, Town t, RivalCity c, Mission m, ServerPlayer gets, String says, String who) {
        if (!CityAsks.swap(server, t.id(), m, m.spring())) return;
        ItemStack s = item(m);
        Component name = s.getHoverName();
        if (!gets.getInventory().add(s) || !s.isEmpty()) gets.drop(s, false);
        CityAsks.tell(server, t, says, who, CityNeeds.AMOUNT, name, c.name(), gets.getGameProfile().getName());
    }

    /** The thing itself, hanging over its spot where it can be seen through water and rock. */
    @Nullable
    public static Entity show(ServerLevel level, Vec3 at, ItemStack what) {
        Display.ItemDisplay d = EntityType.ITEM_DISPLAY.create(level);
        if (d == null) return null;
        CompoundTag tag = d.saveWithoutId(new CompoundTag());
        tag.put("item", what.copyWithCount(1).save(level.registryAccess()));
        tag.putString("billboard", "center");
        d.load(tag);
        d.moveTo(at.x, at.y + 0.7, at.z);
        d.setGlowingTag(true);
        return join(level, d) ? d : null;
    }

    /** Takes what {@link #show} or {@link #join} put there away again. */
    public static void unshow(Entity e) {
        ours.get().remove(e.getUUID());
        Entity bearer = e.getVehicle();
        if (e instanceof CreatureEntity c && TraderEscort.isTrader(c)) TraderEscort.gone(c);
        else if (!e.isRemoved()) e.discard();
        if (bearer instanceof ServerPlayer p) p.connection.send(new ClientboundSetPassengersPacket(p)); // nobody tells a player of their own riders
    }

    /** Whether it stands in the world only for an ask. */
    public static boolean isAsked(Entity e) { return e.getPersistentData().getBoolean(TAG); }

    /** It is no longer anything of the ask's, and stays in the world as any other of its kind. */
    public static void release(Entity e) {
        e.getPersistentData().remove(TAG);
        ours.get().remove(e.getUUID());
    }

    /** Puts something in the world that no save keeps: it comes back with its ask. */
    public static boolean join(ServerLevel level, Entity e) {
        e.getPersistentData().putBoolean(TAG, true);
        ours.get().add(e.getUUID());
        if (level.addFreshEntity(e)) return true;
        ours.get().remove(e.getUUID());
        return false;
    }

    /** Where a hero could be sent to fetch what was asked for, by the city that did: only one whose body is made for the place. */
    public static Map<String, BlockPos> fetches(MinecraftServer server, Town t, Hero h) {
        Map<String, BlockPos> out = new LinkedHashMap<>();
        for (Mission m : CityAsks.active(server, t.id())) if (m.kind() == Kind.FETCH && !m.sprung() && suits(server, h, CityNeeds.reach(m.target())))
            RivalCityData.get(server).get(m.giver()).ifPresent(c -> out.put(c.name(), BlockPos.of(m.at())));
        return out;
    }

    // ---- finding ----------------------------------------------------------------------------------------------------

    private static BlockPos lostAt(Mission m) {
        try {
            return BlockPos.of(Long.parseLong(m.target()));
        } catch (NumberFormatException e) {
            return BlockPos.of(m.at());
        }
    }

    private static List<UUID> scentIds(Key k) {
        return scentIds(k.town() + "|" + k.city());
    }

    /** The stretches of one scent, by whose it is. */
    public static List<UUID> scentIds(String of) {
        List<UUID> out = new ArrayList<>();
        for (int i = 0; i < 12; i++) out.add(UUID.nameUUIDFromBytes((of + "|" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return out;
    }

    private static void find(MinecraftServer server, ServerLevel level, Town t, RivalCity c, Mission m, Live l) {
        CreatureEntity e = l.creature();
        BlockPos saved = BlockPos.of(m.at());
        double x = e == null ? saved.getX() + 0.5 : e.getX(), z = e == null ? saved.getZ() + 0.5 : e.getZ();
        ServerPlayer lead = TraderEscort.nearest(server, level, t, x, z);
        double far = lead == null ? Double.MAX_VALUE : Math.hypot(lead.getX() - x, lead.getZ() - z);
        if (l.work < 0) l.work = m.from();
        if (!m.sprung()) smell(level, members(server, t), lostAt(m), scentIds(new Key(t.id(), c.id())), c.species(), c.name());
        if (e == null) {
            if (far > SHOW || !level.isLoaded(saved)) return;
            e = TraderEscort.person(level, c, m.sprung() ? saved : surface(level, saved), Notify.text("civ.missions.lost_one", c.name()));
            if (e == null) return;
            l.thing = e;
            l.walk = new TraderEscort.Walk(e);
            e.setInvulnerable(!m.sprung()); // nothing takes them while nobody has found them
        }
        e.setAirSupply(e.getMaxAirSupply()); // out of their own element, and holding on
        if (!m.sprung()) {
            e.getNavigation().stop();
            e.restrictTo(e.blockPosition(), 2);
            ServerPlayer finds = finds(members(server, t), e).orElse(null);
            if (finds == null) {
                l.sensed |= sense(level, members(server, t), e, l.steps % (CityNeeds.CALLS * A_SECOND) == 0, l.steps % (5 * A_SECOND) == 0);
                if (far > HIDE) putAway(l);
                return;
            }
            m = put(server, t, m, m.spring().at(e.blockPosition().asLong()));
            e.setInvulnerable(false);
            e.clearRestriction();
            l.settled = true;
            Tracks.fade(server, scentIds(new Key(t.id(), c.id())));
            Voices.say(e, Voice.Utterance.CALL);
            CityAsks.tell(server, t, "found", finds.getGameProfile().getName(), c.name(), CityNeeds.GUARD / 60);
        }
        if (e.blockPosition().distSqr(saved) > 16) m = put(server, t, m, m.at(e.blockPosition().asLong()));
        if (far > HIDE && !e.isPassenger()) {
            putAway(l);
            return;
        }
        if (home(level, c, e)) {
            level.playSound(null, e.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
            finish(server, t, m, lead != null && far <= SHOW ? lead.getGameProfile().getName() : "", false, level, e.position());
            return;
        }
        if (guard(server, level, t, c, m, l, e, lead)) return;
        carry(level, members(server, t), e, l.crouch, CROUCH);
        if (e.isPassenger()) e.getNavigation().stop();
        else TraderEscort.follow(l.walk, lead, far, true);
    }

    /** Who sees a lost one now, and so has found them. */
    public static Optional<ServerPlayer> finds(List<ServerPlayer> party, LivingEntity e) {
        return party.stream().filter(p -> p.level() == e.level() && (p.distanceTo(e) <= 6 || p.distanceTo(e) <= CityNeeds.SEEN && p.hasLineOfSight(e))).findFirst();
    }

    /** Whether they stand before the governor, or by the city's bell. */
    private static boolean home(ServerLevel level, RivalCity c, CreatureEntity e) {
        if (e.position().distanceTo(new Vec3(c.x() + 0.5, c.y() + 1, c.z() + 0.5)) <= CityNeeds.HOME) return true;
        return !level.getEntitiesOfClass(CreatureEntity.class, e.getBoundingBox().inflate(CityNeeds.HOME), g -> g.getPersistentData().getString(RivalCityWorld.TAG_ROLE).equals(RivalCityWorld.CHIEF)
                && g.getPersistentData().hasUUID(RivalCityWorld.TAG_CITY) && g.getPersistentData().getUUID(RivalCityWorld.TAG_CITY).equals(c.id())).isEmpty();
    }

    /** What the noses of a party find of them: each stretch of their scent they come near, by day or night, but never in the rain. */
    public static void smell(ServerLevel level, List<ServerPlayer> party, BlockPos at, List<UUID> ids, UUID species, String whose) {
        smell(level, party, at, ids, species, Notify.text("civ.missions.scent", whose));
    }

    public static void smell(ServerLevel level, List<ServerPlayer> party, BlockPos at, List<UUID> ids, UUID species, MutableComponent scent) {
        for (ServerPlayer p : party) {
            if (p.level() != level || Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) > 3 * CityNeeds.CIRCLE || !senses(p).has(Sense.NOSE)) continue;
            List<CityNeeds.Stretch> way = CityNeeds.scent(at.getX(), at.getZ());
            boolean news = false;
            for (int i = 0; i < way.size() && i < ids.size(); i++) {
                CityNeeds.Stretch s = way.get(i);
                if (Math.hypot(p.getX() - s.x(), p.getZ() - s.z()) > CityNeeds.SMELT || Tracks.rains(level, s.x(), s.z())) continue;
                news |= Tracks.smell(p, ids.get(i), s.x(), s.z(), s.yaw(), species, scent.getString());
            }
            if (news) Notify.bar(p, scent.copy().withStyle(Notify.Tone.NOTE.colour));
        }
    }

    private static Senses senses(ServerPlayer p) {
        return PartySkills.senses(p.server, p, Heroes.with(p));
    }

    /** What ears and a feel for heat tell of somebody nobody has seen yet: whether anybody knows now. {@code calls} is whether they call just now. */
    public static boolean sense(ServerLevel level, List<ServerPlayer> party, LivingEntity e, boolean calls, boolean tells) {
        boolean night = level instanceof dev.primordia.neoforge.worldgen.PlanetLevel ? level.isNight() : WorldClock.isNight(level.getServer()), sensed = false;
        for (ServerPlayer p : party) {
            if (p.level() != level || p.distanceTo(e) > CityNeeds.HEARD) continue;
            Senses s = senses(p);
            Component way = compass(e.getX() - p.getX(), e.getZ() - p.getZ());
            if (night && s.has(Sense.HEAT)) {
                sensed = true;
                level.sendParticles(p, net.minecraft.core.particles.ParticleTypes.FLAME, true, e.getX(), e.getY() + e.getBbHeight() + 0.5, e.getZ(), 6, 0.2, 0.8, 0.2, 0);
                if (tells) Notify.bar(p, Notify.Tone.HINT, "civ.missions.warm", way, round(p.distanceTo(e)));
            }
            if (calls && s.has(Sense.EARS)) {
                sensed = true;
                Notify.bar(p, Notify.Tone.HINT, "civ.missions.calls", way, round(p.distanceTo(e)));
            }
        }
        if (calls && e instanceof CreatureEntity c) Voices.say(c, Voice.Utterance.CALL);
        return sensed;
    }

    /** Keeping by them where they were found, until their own people come. True once those are there. */
    private static boolean guard(MinecraftServer server, ServerLevel level, Town t, RivalCity c, Mission m, Live l, CreatureEntity e, @Nullable ServerPlayer lead) {
        if (!guards(lead, e, lostAt(m))) return false;
        int before = (int) l.work;
        l.work += 1.0 / A_SECOND;
        int now = (int) l.work;
        if (now == before) return false;
        if (guarded(level, members(server, t), e, now)) {
            CityAsks.tell(server, t, "came_for", c.name());
            finish(server, t, m, lead.getGameProfile().getName(), true, level, e.position());
            return true;
        }
        if (now % 10 == 0) put(server, t, m, m.from(now));
        return false;
    }

    /** Whether somebody keeps by a found one, where they were found. */
    public static boolean guards(@Nullable ServerPlayer lead, LivingEntity e, BlockPos was) {
        return lead != null && lead.distanceTo(e) <= CityNeeds.GUARDS && Math.hypot(e.getX() - was.getX(), e.getZ() - was.getZ()) <= CityNeeds.GUARDS;
    }

    /** Another whole second of guarding has gone by, {@code now} in all: whether their own people are there. Each minute the party hears how long it still is. */
    public static boolean guarded(ServerLevel level, List<ServerPlayer> party, LivingEntity e, int now) {
        int left = CityNeeds.GUARD - now;
        if (left <= 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() + 1, e.getZ(), 16, 0.6, 0.6, 0.6, 0);
            level.playSound(null, e.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
            return true;
        }
        if (left % 60 == 0) for (ServerPlayer p : party) if (p.level() == level && p.distanceTo(e) <= CityNeeds.GUARDS) Notify.bar(p, Notify.Tone.HINT, "civ.missions.guarding", left / 60);
        return false;
    }

    /** Who crouches by them takes them on their back, if they are large enough, and crouches again to put them down. */
    public static void carry(ServerLevel level, List<ServerPlayer> party, LivingEntity e, Map<UUID, Integer> crouch, int steps) {
        for (ServerPlayer p : party) {
            boolean bears = e.getVehicle() == p;
            if (p.level() != level || !p.isShiftKeyDown() || p.distanceTo(e) > 4 || !bears && (e.isPassenger() || p.isVehicle() || p.isPassenger())) {
                crouch.remove(p.getUUID());
                continue;
            }
            if (crouch.merge(p.getUUID(), 1, Integer::sum) != steps) continue;
            if (bears) e.stopRiding();
            else if (!CityNeeds.carries(size(p), size(e))) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.missions.too_small");
                continue;
            } else {
                if (!e.startRiding(p, true)) continue;
                Notify.bar(p, Notify.Tone.NEWS, "civ.missions.on_back");
            }
            p.connection.send(new ClientboundSetPassengersPacket(p)); // nobody tells a player of their own riders
            return;
        }
    }

    // ---- driving off ------------------------------------------------------------------------------------------------

    /** Which of the land's meat-eaters is after this people: one that takes on prey of their size if there is one. */
    private static String hunter(ServerLevel level, RivalCity c, BlockPos at) {
        if (c.dwelling() == Dwelling.WATER) return "sea";
        double prey = body(level.getServer(), c).map(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).stats().health()).orElse(0.0);
        String any = "event";
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) {
            Genome g = kind(level, at, i);
            if (Diet.of(g, PartDataLoader.INSTANCE) != Diet.CARNIVORE || g.id().equals(c.species())) continue;
            if (FoodChain.takesOn(StatCalculator.profile(g, PartDataLoader.INSTANCE).stats().health(), 1, prey)) return Integer.toString(i);
            if (any.equals("event")) any = Integer.toString(i);
        }
        return any;
    }

    private static Genome kind(ServerLevel level, BlockPos at, int i) {
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, at);
        return WildSpawns.designFor(level, SpawnProbe.biomeId(biome), biome, i);
    }

    /** Its body: one of the land's own species, or the meat-eater the wild's events take where none of those eats meat. */
    private static Genome hunterBody(ServerLevel level, Mission m) {
        BlockPos at = BlockPos.of(m.at());
        try {
            return kind(level, at, Integer.parseInt(m.target()));
        } catch (NumberFormatException e) {
            return WildSpawns.designForEvent(level, at, "runner", "city_ask", m.target().equals("sea"));
        }
    }

    private static void drive(MinecraftServer server, ServerLevel level, Town t, RivalCity c, Mission m, Live l) {
        BlockPos den = BlockPos.of(m.at());
        List<ServerPlayer> all = members(server, t);
        CreatureEntity e = l.creature();
        if (l.thing != null && e == null) { // won over, and gone to its new home already
            Vec3 was = l.thing.position();
            l.thing = null;
            finish(server, t, m, "", false, level, was);
            return;
        }
        double x = e == null ? den.getX() : e.getX(), z = e == null ? den.getZ() : e.getZ();
        ServerPlayer lead = TraderEscort.nearest(server, level, t, x, z);
        double far = lead == null ? Double.MAX_VALUE : Math.hypot(lead.getX() - x, lead.getZ() - z);
        if (e == null) {
            if (far > HUNTS || !level.isLoaded(den)) return;
            l.settled = true;
            boolean sea = m.target().equals("sea");
            BlockPos at = sea ? den : surface(level, den);
            e = Primordia.CREATURE.get().create(level);
            if (e == null) return;
            e.setGenome(hunterBody(level, m));
            e.makeAlpha(WildSpawns.nativeParts(level.getBiome(at)));
            e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
            if (sea) e.setWildMark(new WildMark(at.asLong(), "city_ask", Niche.Context.WATER, level.getGameTime()));
            e.setPersistenceRequired();
            if (!join(level, e)) return;
            e.restrictTo(at, PROWL);
            l.thing = e;
            return;
        }
        l.wooed = e.impress().active();
        CreatureEntity it = e;
        ServerPlayer friend = all.stream().filter(p -> it.wasImpressedBy(p.getUUID()) || it.isOwnedBy(p)).findFirst().orElse(null);
        if (friend != null || e.isTame()) {
            release(l, e);
            finish(server, t, m, friend == null ? "" : friend.getGameProfile().getName(), false, level, e.position());
            return;
        }
        if (far > GONE) {
            putAway(l);
            return;
        }
        if (e.getTarget() == null && !l.wooed && !e.isDowned() && e.blockPosition().distSqr(den) > PROWL * PROWL) e.getNavigation().moveTo(den.getX() + 0.5, den.getY(), den.getZ() + 0.5, 1);
    }

    /** It goes its own way, or a friend's, and is no longer anything of the ask's. */
    private static void release(Live l, CreatureEntity e) {
        release(e);
        e.clearRestriction();
        l.thing = null;
    }

    /** Somebody who intimidates has roared: a hunter near them may run for good. */
    public static void roared(LivingEntity by) {
        if (!(by.level() instanceof ServerLevel level)) return;
        dev.primordia.neoforge.voyage.people.CampAsks.roared(level, by);
        if (live.get().isEmpty()) return;
        MinecraftServer server = level.getServer();
        for (var x : Map.copyOf(live.get()).entrySet()) {
            CreatureEntity e = x.getValue().creature();
            if (e == null || e == by || TraderEscort.isTrader(e) || e.level() != level || !e.isAlive() || e.distanceTo(by) > CityNeeds.FRIGHT) continue;
            Town t = TownSavedData.get(server).get(x.getKey().town()).orElse(null);
            if (t == null || !build(by).abilities().contains(Abilities.INTIMIDATE) || members(server, t).stream().noneMatch(p -> p == by || by instanceof CreatureEntity c && c.isOwnedBy(p))) continue;
            if (!CityNeeds.frightens(e.getHealth() / e.getMaxHealth(), size(by), size(e))) {
                if (by instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.HINT, "civ.missions.stands");
                continue;
            }
            Mission m = mission(server, t, x.getKey().city(), Kind.DRIVE).orElse(null);
            if (m == null) continue;
            x.getValue().thing = null; // it runs, and is still ours to take away
            runs(level, e, by);
            finish(server, t, m, by.getName().getString(), false, level, e.position());
        }
    }

    /** It runs from somebody for good: a few seconds, and it is gone. */
    public static void runs(ServerLevel level, CreatureEntity e, LivingEntity from) {
        e.setTarget(null);
        e.clearRestriction();
        Vec3 way = e.position().subtract(from.position()).multiply(1, 0, 1);
        running.get().add(new Runs(e, way.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : way.normalize()));
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, e.getX(), e.getY() + e.getBbHeight(), e.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
    }

    /** One step of its flight. False once it is gone. */
    private static boolean run(Runs r) {
        CreatureEntity e = r.who;
        if (e.isRemoved() || !e.isAlive()) return false;
        if (--r.left <= 0) {
            ((ServerLevel) e.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, e.getX(), e.getY() + 0.5, e.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
            ours.get().remove(e.getUUID());
            e.discard();
            return false;
        }
        e.setTarget(null);
        e.setLastHurtByMob(null);
        Vec3 to = e.position().add(r.way.scale(16));
        BlockPos at = BlockPos.containing(to);
        e.getNavigation().moveTo(to.x, e.isAquatic() ? to.y : surface((ServerLevel) e.level(), at).getY(), to.z, 1.6);
        return true;
    }

    // ---- how it ends ------------------------------------------------------------------------------------------------

    private static Optional<Mission> mission(MinecraftServer server, Town t, UUID city, Kind k) {
        return CityAsks.active(server, t.id()).stream().filter(m -> m.kind() == k && m.giver().equals(city)).findFirst();
    }

    private static void died(MinecraftServer server, CreatureEntity e, @Nullable Entity by) {
        for (var x : Map.copyOf(live.get()).entrySet()) {
            if (x.getValue().thing != e) continue;
            x.getValue().thing = null;
            ours.get().remove(e.getUUID());
            Town t = TownSavedData.get(server).get(x.getKey().town()).orElse(null);
            if (t == null) return;
            mission(server, t, x.getKey().city(), Kind.FIND).ifPresent(m -> CityAsks.failed(server, t, m, "lost_died"));
            LivingEntity owner = by instanceof CreatureEntity c ? c.getOwner() : by instanceof LivingEntity l ? l : null;
            mission(server, t, x.getKey().city(), Kind.DRIVE).ifPresent(m -> finish(server, t, m, owner instanceof ServerPlayer p && members(server, t).contains(p) ? p.getGameProfile().getName() : "", false,
                    (ServerLevel) e.level(), e.position()));
            return;
        }
    }

    /** Done, as any ask is; and the first time of its kind for the city, whoever of the town is there learns a step to a part that its people wear. */
    static boolean finish(MinecraftServer server, Town t, Mission m, String who, boolean guarded, ServerLevel level, Vec3 at) {
        if (!CityAsks.done(server, t, m, who, guarded)) return false;
        away(server, new Key(t.id(), m.giver()));
        RivalCity c = RivalCityData.get(server).get(m.giver()).orElse(null);
        Genome body = c == null ? null : body(server, c).orElse(null);
        if (body == null || !teaches(server, c, t, m.kind())) return true;
        List<ServerPlayer> there = members(server, t).stream().filter(p -> p.level() == level && p.position().distanceTo(at) <= CityNeeds.LEARNS).toList();
        if (there.isEmpty()) return true; // nobody saw it: the next time is the first
        RivalCityData data = RivalCityData.get(server);
        data.put(CityNeeds.taught(data.standing(c.id(), t.id(), TownSavedData.get(server).onlineDays(t.id())), m.kind()));
        for (ServerPlayer p : there) Adventures.step(p, body, "civ.missions.part");
        return true;
    }

    private static boolean teaches(MinecraftServer server, RivalCity c, Town t, Kind k) {
        return RivalCityData.get(server).existing(c.id(), t.id()).map(s -> CityNeeds.teaches(s, k)).orElse(k.gap());
    }

    /** The part a city's people could still teach a player, by its name: for the city's sheet. */
    static Optional<String> teaches(ServerPlayer p, RivalCity c, Town t) {
        if (!CityAsks.enabled() || needs(p.server, c, PrimordiaConfig.hostileAllowed(p.server)).stream().noneMatch(a -> teaches(p.server, c, t, a.kind()))) return Optional.empty();
        return body(p.server, c).flatMap(g -> Adventures.next(p, g)).map(Progression::prettyPart);
    }

    // ---- the Atlas --------------------------------------------------------------------------------------------------

    /** What the town was asked for, on its Atlas: the spot, the circle or the hunter. */
    static List<WorldSight.Seen> marks(MinecraftServer server, Town t) {
        List<WorldSight.Seen> out = new ArrayList<>();
        for (Mission m : CityAsks.active(server, t.id())) {
            if (!m.kind().gap() || m.kind() == Kind.FETCH && m.sprung()) continue;
            Live l = live.get().get(new Key(t.id(), m.giver()));
            Entity e = l == null ? null : l.thing;
            BlockPos at = e == null ? BlockPos.of(m.at()) : e.blockPosition();
            String line = CityAsks.line(server, t, m).getString();
            if (m.kind() == Kind.FIND && !m.sprung()) {
                BlockPos lost = lostAt(m);
                int[] c = CityNeeds.circle(lost.getX(), lost.getZ());
                out.add(new WorldSight.Seen(WorldSight.Kind.CIRCLE, Notify.text("civ.missions.mark.circle").getString(), COLOUR, c[0], c[1], c[0] + CityNeeds.CIRCLE, c[1], 0, line));
                if (l == null || !l.sensed) continue;
            }
            out.add(new WorldSight.Seen(WorldSight.Kind.ASKED, Notify.text("civ.missions.mark." + CityMissions.id(m.kind())).getString(), COLOUR, at.getX(), at.getZ(), at.getX(), at.getZ(), 0, line));
        }
        return out;
    }

    public static Component compass(double dx, double dz) {
        return Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz));
    }

    public static int round(double d) {
        return (int) Math.round(d / 5) * 5;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Where a city at this place would find ground of one kind, in land that nobody has. */
    public static Optional<BlockPos> forTestsLook(ChunkGenerator gen, RandomState noise, LevelHeightAccessor tall, Reach r, int x, int z, long seed) {
        return look(new Land(gen, noise, tall, true, false), Kind.FETCH, r.id() + "|", false, x, z, seed, CityNeeds.FETCH[0], CityNeeds.FETCH[1], (a, b) -> true);
    }

    /** What stands in the world for a town's ask of a city. */
    public static Optional<Entity> forTestsThing(UUID town, UUID city) {
        return Optional.ofNullable(live.get().get(new Key(town, city))).map(l -> l.thing);
    }

    public static List<WorldSight.Seen> forTestsMarks(MinecraftServer server, Town t) { return marks(server, t); }

    public static Optional<String> forTestsTeaches(ServerPlayer p, RivalCity c, Town t) { return teaches(p, c, t); }

    /** What a restart leaves: the saved missions, and nothing in the world. */
    public static void forTestsRestart(MinecraftServer server) {
        for (Key k : List.copyOf(live.get().keySet())) away(server, k);
        looked.get().clear();
        CityAsks.forTestsAgain(server);
    }
}
