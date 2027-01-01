package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.CityNeeds.Build;
import dev.primordia.core.civ.rival.CityNeeds.Reach;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.social.SocialRules;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Adventures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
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
import net.minecraft.world.entity.Mob;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The work of an ask, whoever asked: finding a place for it in the land, gathering what lies there, and seeing to somebody who is lost. The rules are
 * {@link CityNeeds}'. What a city asks is {@link GapAsks}', and what Minecraft's villagers ask is {@code neoforge/vanilla/VillagerAsks}'.
 */
public final class AskWork {
    private AskWork() {}

    static final String TAG = "PrimordiaAsked";
    /** How often an ask has its step, in ticks, and how many steps a second has. */
    public static final int STEP = 10, A_SECOND = 20 / STEP;
    /** Shown while somebody is this near, and put away past the second. */
    public static final int SHOW = 48, HIDE = 72;
    /** How many places are looked at for each ask, and how far a spot may shift when its land has loaded. */
    private static final int LOOKS = 48, SHIFT = 16;
    /** Steps of a crouch that takes somebody up. */
    private static final int CROUCH = 4;

    /** What stands in the world now for an ask. */
    public static final class Live {
        @Nullable public Entity thing;
        @Nullable TraderEscort.Steps walk;
        /** How long it has been seen to, in seconds of an ordinary body, or how long the lost one has been guarded. */
        public double work = -1;
        public int steps;
        public boolean settled, sensed;
        boolean wooed;
        final Map<UUID, Integer> crouch = new HashMap<>();

        @Nullable CreatureEntity creature() {
            return thing instanceof CreatureEntity c && !c.isRemoved() ? c : null;
        }
    }

    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session, so stray saved copies are dropped

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && isAsked(e.getEntity()) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
    }

    /** Whether it stands in the world only for an ask. */
    public static boolean isAsked(Entity e) { return e.getPersistentData().getBoolean(TAG); }

    /** It is no longer anything of an ask's: taken out of the world, or left in it for good. */
    public static void forget(Entity e) { ours.get().remove(e.getUUID()); }

    /** It stays in the world for good, as any other of its kind. */
    public static void release(Entity e) {
        e.getPersistentData().remove(TAG);
        forget(e);
    }

    // ---- bodies ------------------------------------------------------------------------------------------------------------

    public static Optional<Genome> genome(LivingEntity e) {
        return e instanceof ServerPlayer p ? Forms.genome(p) : e instanceof CreatureEntity c ? c.genome() : Optional.empty();
    }

    /** An ordinary body is that of a player who has none yet: it has legs, and nothing else counts. */
    public static Build build(LivingEntity e) {
        return genome(e).map(g -> build(g, Adventures.body(e).strong())).orElse(new Build(Set.of(), Set.of(Sense.EYES), true, false, false));
    }

    public static Build build(Genome g, boolean strong) {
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

    // ---- places ------------------------------------------------------------------------------------------------------------

    /** The land of a level, to {@link #look} at. */
    public static Land land(ServerLevel level) {
        return new Land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level, level.dimensionType().hasSkyLight());
    }

    public interface Free {
        boolean at(int x, int z);
    }

    public static Optional<BlockPos> look(Land land, Kind k, String target, boolean sea, int cx, int cz, long seed, int from, int to, Free free) {
        for (int n = 0; n < LOOKS; n++) {
            int[] d = CityNeeds.spot(seed, n, from, to);
            int x = cx + d[0], z = cz + d[1];
            if (!free.at(x, z)) continue;
            BlockPos at = k == Kind.FETCH ? land.ground(CityNeeds.reach(target), x, z) : k == Kind.DRIVE && sea ? land.water(x, z) : land.dry(x, z, 0);
            if (at != null) return Optional.of(at);
        }
        return Optional.empty();
    }

    public static int sea(ServerLevel level) { return level.getChunkSource().getGenerator().getSeaLevel(); }

    /** The land as the world's noise makes it, read without loading any of it. */
    public record Land(ChunkGenerator gen, RandomState noise, LevelHeightAccessor tall, boolean sky) {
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
            var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, gen.getSeaLevel() >> 2, z >> 2, noise.sampler());
            if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER)) return null;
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

    // ---- what stands in the world ------------------------------------------------------------------------------------------

    /** Takes what stands in the world for an ask out of it. */
    public static void putAway(Live l) {
        Entity e = l.thing;
        l.thing = null;
        l.walk = null;
        if (e == null) return;
        ours.get().remove(e.getUUID());
        Entity bearer = e.getVehicle();
        if (e instanceof CreatureEntity c && TraderEscort.isTrader(c)) TraderEscort.gone(c);
        else if (!e.isRemoved()) e.discard();
        if (bearer instanceof ServerPlayer p) p.connection.send(new ClientboundSetPassengersPacket(p)); // nobody tells a player of their own riders
    }

    /** The thing itself, hanging over its spot where it can be seen through water and rock. */
    @Nullable
    private static Entity show(ServerLevel level, Vec3 at, ItemStack what) {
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

    /** Puts something in the world that no save keeps: it comes back with its ask. */
    public static boolean join(ServerLevel level, Entity e) {
        e.getPersistentData().putBoolean(TAG, true);
        ours.get().add(e.getUUID());
        if (level.addFreshEntity(e)) return true;
        ours.get().remove(e.getUUID());
        return false;
    }

    // ---- gathering ---------------------------------------------------------------------------------------------------------

    /** When somebody is near for the first time, the place nearest to {@code at} that is what it should be, now that its land is loaded. */
    public static BlockPos settled(ServerLevel level, Live l, Reach r, BlockPos at, double near) {
        if (near > SHOW || l.settled) return at;
        l.settled = true;
        return settle(level, r, at);
    }

    /** Shows the thing over its spot while somebody is near. */
    public static void hang(ServerLevel level, Live l, Vec3 middle, ItemStack what, double near) {
        if (near <= SHOW && l.thing == null) l.thing = show(level, middle, what);
        if (l.thing != null) level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, middle.x, middle.y + 1.5, middle.z, 3, 0.15, 1, 0.15, 0.01);
    }

    /**
     * One step of gathering by those who stand at the thing. True once it is all gathered.
     *
     * @param hour  whether it can be taken now
     * @param pace  how fast the one it suits best is ({@link CityNeeds#pace})
     */
    public static boolean gather(ServerLevel level, Live l, BlockPos spot, List<ServerPlayer> by, boolean hour, int pace, ItemStack what) {
        if (!hour) {
            if (l.steps % (3 * A_SECOND) == 0) for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.NOTE, "civ.missions.fetch.by_day");
            return false;
        }
        // What is done stays done: one who has to come up for air goes on where they left it.
        l.work = Math.max(0, l.work) + (double) pace / A_SECOND;
        for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.HINT, "civ.missions.fetch.work", what.getHoverName(), (int) Math.min(100, 100 * l.work / CityNeeds.TAKES));
        if (l.work < CityNeeds.TAKES) return false;
        level.playSound(null, spot, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 1, 1.2f);
        return true;
    }

    // ---- somebody lost -----------------------------------------------------------------------------------------------------

    /** The stretches of a scent, for {@link #smell} and {@link Tracks#fade}. */
    public static List<UUID> scentIds(String of) {
        List<UUID> out = new ArrayList<>();
        for (int i = 0; i < 12; i++) out.add(UUID.nameUUIDFromBytes((of + "|" + i).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return out;
    }

    /** What the noses of a party find of somebody lost: each stretch of their scent they come near, by day or night, but never in the rain. */
    public static void smell(ServerLevel level, List<ServerPlayer> who, BlockPos at, List<UUID> ids, UUID species, Component scent) {
        for (ServerPlayer p : who) {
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

    /** Whether somebody sees the lost one now, and so has found them. */
    public static Optional<ServerPlayer> finds(List<ServerPlayer> who, LivingEntity e) {
        return who.stream().filter(p -> p.level() == e.level() && (p.distanceTo(e) <= 6 || p.distanceTo(e) <= CityNeeds.SEEN && p.hasLineOfSight(e))).findFirst();
    }

    /** What ears and a feel for heat tell of somebody nobody has seen yet. True when they have just called. */
    public static boolean sense(ServerLevel level, List<ServerPlayer> who, LivingEntity e, Live l) {
        boolean calls = l.steps % (CityNeeds.CALLS * A_SECOND) == 0, night = WorldClock.isNight(level.getServer());
        for (ServerPlayer p : who) {
            if (p.level() != level || p.distanceTo(e) > CityNeeds.HEARD) continue;
            Senses s = senses(p);
            Component way = compass(e.getX() - p.getX(), e.getZ() - p.getZ());
            if (night && s.has(Sense.HEAT)) {
                l.sensed = true;
                level.sendParticles(p, net.minecraft.core.particles.ParticleTypes.FLAME, true, e.getX(), e.getY() + e.getBbHeight() + 0.5, e.getZ(), 6, 0.2, 0.8, 0.2, 0);
                if (l.steps % (5 * A_SECOND) == 0) Notify.bar(p, Notify.Tone.HINT, "civ.missions.warm", way, round(p.distanceTo(e)));
            }
            if (calls && s.has(Sense.EARS)) {
                l.sensed = true;
                Notify.bar(p, Notify.Tone.HINT, "civ.missions.calls", way, round(p.distanceTo(e)));
            }
        }
        return calls;
    }

    /** One step of a found one after whoever leads them, or a wait for them. {@code pace} is how fast, as a share of what a creature goes. */
    public static void follow(Live l, Mob e, @Nullable ServerPlayer lead, double far, double pace) {
        if (e.isPassenger()) {
            e.getNavigation().stop();
            return;
        }
        if (l.walk == null || l.walk.who != e) l.walk = new TraderEscort.Steps(e, pace);
        TraderEscort.follow(l.walk, lead, far, true);
    }

    /** Keeping by a lost one where they were found. The whole seconds of it so far if another has just gone by, or -1. */
    public static int guard(Live l, @Nullable ServerPlayer lead, LivingEntity e, BlockPos was) {
        if (lead == null || lead.distanceTo(e) > CityNeeds.GUARDS || Math.hypot(e.getX() - was.getX(), e.getZ() - was.getZ()) > CityNeeds.GUARDS) return -1;
        int before = (int) l.work;
        l.work += 1.0 / A_SECOND;
        int now = (int) l.work;
        return now == before ? -1 : now;
    }

    /** Says how long they still have to be guarded, each minute. */
    public static void guarding(List<ServerPlayer> who, LivingEntity e, int now) {
        int left = CityNeeds.GUARD - now;
        if (left % 60 == 0) for (ServerPlayer p : who) if (p.level() == e.level() && p.distanceTo(e) <= CityNeeds.GUARDS) Notify.bar(p, Notify.Tone.HINT, "civ.missions.guarding", left / 60);
    }

    /** Their own people come for a guarded one. */
    public static void cameFor(ServerLevel level, LivingEntity e) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() + 1, e.getZ(), 16, 0.6, 0.6, 0.6, 0);
        level.playSound(null, e.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
    }

    /** Who crouches by them takes them on their back, if they are large enough, and crouches again to put them down. */
    public static void carry(ServerLevel level, List<ServerPlayer> who, LivingEntity e, Live l) {
        for (ServerPlayer p : who) {
            boolean bears = e.getVehicle() == p;
            if (p.level() != level || !p.isShiftKeyDown() || p.distanceTo(e) > 4 || !bears && (e.isPassenger() || p.isVehicle() || p.isPassenger())) {
                l.crouch.remove(p.getUUID());
                continue;
            }
            if (l.crouch.merge(p.getUUID(), 1, Integer::sum) != CROUCH) continue;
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

    public static Component compass(double dx, double dz) {
        return Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz));
    }

    public static int round(double d) {
        return (int) Math.round(d / 5) * 5;
    }
}
