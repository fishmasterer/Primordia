package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.vehicle.GiantCharm;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeGiantRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.vehicle.GiantSongs;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Giants and a tribe that has no town yet ({@link TribeGiantRules}, docs/tribe-giants.md). Felled, a giant fills the store and makes the
 * next dusk feast a great one. Played to, it follows the player for a while; led home it stays by the Totem until morning, and
 * raiders who come that night turn back. Then it wanders off, wild again. With a town, vehicles do the charming ({@link GiantSongs}).
 */
public final class TribeGiants {
    private TribeGiants() {}

    /** Whose guest a giant is, the day time of the morning it stays until, and the game time it is wild at the latest once it has set off: saved with it. */
    private static final String GUEST = "PrimordiaGiantGuest", UNTIL = "PrimordiaGiantUntil", LEAVES = "PrimordiaGiantLeaves";

    private static final ServerScoped<Map<UUID, GiantCharm>> CHARMS = ServerScoped.of(HashMap::new); // memory-only: a charm lasts 90 seconds
    private static final ServerScoped<Map<UUID, UUID>> LEADERS = ServerScoped.of(HashMap::new); // memory-only: whom each giant follows
    private static final ServerScoped<Map<UUID, Long>> SUNG = ServerScoped.of(HashMap::new); // memory-only: seconds long

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            // A blow from the tribe itself breaks the charm. Anybody else who strikes it has a giant to deal with.
            if (e.getEntity() instanceof CreatureEntity g && g.isGiant() && e.getSource().getEntity() instanceof LivingEntity by && spares(g, by)) end(g, true);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() instanceof CreatureEntity g && g.isGiant() && g != e.getEntity() && spares(g, e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity g) || !g.isGiant()) return;
            CHARMS.get().remove(g.getUUID());
            LEADERS.get().remove(g.getUUID());
        });
    }

    /** Cleared between game tests. */
    public static void reset() {
        CHARMS.get().clear();
        LEADERS.get().clear();
        SUNG.get().clear();
    }

    // ---- whose it is ------------------------------------------------------------------------------------------

    /** The tribe a giant follows or is the guest of now, or null. */
    @Nullable
    public static UUID tribe(Entity giant) {
        if (giant.level().isClientSide) return null;
        CompoundTag d = giant.getPersistentData();
        if (d.hasUUID(GUEST)) return d.getUUID(GUEST);
        GiantCharm c = CHARMS.get().isEmpty() ? null : CHARMS.get().get(giant.getUUID());
        return c != null && c.holds(WorldClock.now(giant.getServer())) ? c.whose() : null;
    }

    /** Whether a giant is charmed by anybody, a tribe or a town, and goes for nobody by itself. */
    public static boolean charmed(Entity giant) {
        return tribe(giant) != null || GiantSongs.town(giant) != null;
    }

    /** Whether a tribe's giant leaves someone be: the tribe's players, their companions and its kin. */
    private static boolean spares(CreatureEntity giant, Entity other) {
        UUID id = tribe(giant);
        if (id == null) return false;
        Tribe t = TribeSavedData.get(giant.getServer()).get(id).orElse(null);
        if (t == null) return false;
        if (t.has(other.getUUID())) return true;
        UUID who = other instanceof ServerPlayer ? other.getUUID() : other instanceof TamableAnimal a ? a.getOwnerUUID() : null;
        return who != null && (who.equals(t.chief()) || dev.primordia.neoforge.team.Teams.allied(giant.getServer(), t.chief(), who));
    }

    private static boolean guest(CreatureEntity g) { return g.getPersistentData().hasUUID(GUEST); }

    /** The giant that is staying at this tribe's camp, if one is; not one that has set off. */
    public static Optional<CreatureEntity> guestOf(ServerLevel level, Tribe t) {
        Vec3 totem = Vec3.atBottomCenterOf(Tribes.totemPos(t));
        return level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(totem, totem).inflate(TribeGiantRules.BERTH),
                g -> g.isGiant() && g.isAlive() && guest(g) && t.id().equals(g.getPersistentData().getUUID(GUEST)) && !g.getPersistentData().contains(LEAVES)).stream().findFirst();
    }

    private static Optional<Tribe> townless(MinecraftServer server, Optional<Tribe> t) {
        return t.filter(x -> TownSavedData.get(server).get(x.id()).isEmpty());
    }

    // ---- keeping clear of camps -------------------------------------------------------------------------------

    /** Whether a wild giant may walk this way without coming by a camp. */
    public static boolean clear(ServerLevel level, double fromX, double fromZ, double toX, double toZ) {
        String dim = level.dimension().location().toString();
        for (Tribe t : TribeSavedData.get(level.getServer()).all()) {
            if (!t.totem().dim().equals(dim)) continue;
            double x = t.totem().x() + 0.5, z = t.totem().z() + 0.5;
            if (!TribeGiantRules.clear(fromX - x, fromZ - z, toX - x, toZ - z) && townless(level.getServer(), Optional.of(t)).isPresent()) return false;
        }
        return true;
    }

    /** Whether this spot is by a camp: no giant comes up there, breaks its bushes or goes for the animals in its pens. */
    public static boolean byCamp(ServerLevel level, double x, double z) { return !clear(level, x, z, x, z); }

    // ---- the song ---------------------------------------------------------------------------------------------

    /** The giant of the land nearest to {@code p} that hears them play. */
    @Nullable
    private static CreatureEntity hears(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(TribeGiantRules.HEARS),
                c -> c.isGiant() && c.isAlive() && !c.isAquatic() && !c.burrows() && !c.roams() && !c.isTame() && !c.isAsleep() && !dev.primordia.neoforge.home.HomeFindWork.keeps(c)
                        && !c.getPersistentData().contains(LEAVES) && GiantSongs.town(c) == null && c.distanceTo(p) <= TribeGiantRules.HEARS)
                .stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(p))).orElse(null);
    }

    /** A player played an instrument: a giant in earshot listens, and is charmed once it has heard enough. Whether one did. */
    static boolean sing(ServerPlayer p) {
        MinecraftServer server = p.server;
        Tribe t = townless(server, Tribes.teamTribe(p)).orElse(null);
        CreatureEntity g = t == null ? null : hears(p);
        if (g == null) return false;
        UUID had = tribe(g);
        if (had != null && !had.equals(t.id())) return false; // another tribe's
        if (guest(g)) return true; // it hears you, and is staying already
        long now = WorldClock.now(server);
        if (now - SUNG.get().getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < TribeGiantRules.EVERY) return true;
        SUNG.get().put(p.getUUID(), now);
        int band = 0;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(TribeGiantRules.BAND_NEAR), c -> t.has(c.getUUID()) && c.isAlive() && !c.isDowned())) {
            if (band++ >= dev.primordia.core.tribe.MusicRules.BAND_FULL) break;
            p.serverLevel().sendParticles(ParticleTypes.NOTE, c.getX(), c.getY() + c.getBbHeight() + 0.4, c.getZ(), 1, 0.2, 0.1, 0.2, 1);
        }
        GiantCharm next = GiantCharm.sung(CHARMS.get().get(g.getUUID()), t.id(), TribeGiantRules.song(band), now);
        CHARMS.get().put(g.getUUID(), next);
        if (!next.holds(t.id(), now)) Notify.bar(p, Notify.Tone.HINT, "civ.giant_songs.listens", g.getName().getString(), Math.round(100 * next.points() / GiantCharm.NEEDED));
        else {
            LEADERS.get().put(g.getUUID(), p.getUUID());
            if (had == null) {
                calm(g);
                tell(g, t, Notify.Tone.NEWS, "tribe.giants.charmed", g.getName().getString(), GiantCharm.SECONDS);
            }
        }
        return true;
    }

    private static void calm(CreatureEntity g) {
        g.setTarget(null);
        g.setLastHurtByMob(null);
        g.getNavigation().stop();
    }

    /** It is wild again, where it stands. */
    private static void end(CreatureEntity g, boolean struck) {
        UUID id = tribe(g);
        CHARMS.get().remove(g.getUUID());
        LEADERS.get().remove(g.getUUID());
        CompoundTag d = g.getPersistentData();
        d.remove(GUEST);
        d.remove(UNTIL);
        d.remove(LEAVES);
        if (!struck) calm(g);
        if (id != null) TribeSavedData.get(g.getServer()).get(id).ifPresent(t -> tell(g, t, struck ? Notify.Tone.DANGER : Notify.Tone.NEWS, "civ.giant_songs.over", g.getName().getString()));
    }

    // ---- a giant, each second ---------------------------------------------------------------------------------

    /** Every second for a giant of the land. Whether it is a tribe's, so nothing else tells it what to do. */
    public static boolean second(CreatureEntity g, ServerLevel level) {
        MinecraftServer server = level.getServer();
        GiantCharm c = CHARMS.get().get(g.getUUID());
        if (!guest(g) && c != null && c.whose() != null && !c.holds(WorldClock.now(server))) {
            CHARMS.get().remove(g.getUUID());
            LEADERS.get().remove(g.getUUID());
            calm(g);
            TribeSavedData.get(server).get(c.whose()).ifPresent(t -> tell(g, t, Notify.Tone.NEWS, "civ.giant_songs.over", g.getName().getString()));
        }
        UUID id = tribe(g);
        if (id == null) return false;
        Tribe t = TribeSavedData.get(server).get(id).orElse(null);
        if (t == null || !t.totem().dim().equals(level.dimension().location().toString())) {
            end(g, false);
            return false;
        }
        if (g.getTarget() != null && (!g.getTarget().isAlive() || spares(g, g.getTarget()))) g.setTarget(null);
        BlockPos totem = Tribes.totemPos(t);
        if (guest(g)) stay(g, level, t, totem);
        else follow(g, level, t, totem);
        return true;
    }

    private static void follow(CreatureEntity g, ServerLevel level, Tribe t, BlockPos totem) {
        level.sendParticles(ParticleTypes.NOTE, g.getX(), g.getY() + g.getBbHeight() + 0.5, g.getZ(), 3, 0.8, 0.2, 0.8, 1);
        if (off(g, totem) <= TribeGiantRules.HOME) {
            CompoundTag d = g.getPersistentData();
            d.putUUID(GUEST, t.id());
            d.putLong(UNTIL, TribeGiantRules.morning(level.getDayTime()));
            CHARMS.get().remove(g.getUUID());
            LEADERS.get().remove(g.getUUID());
            g.getNavigation().stop();
            tell(g, t, Notify.Tone.NEWS, "tribe.giants.home", g.getName().getString());
            return;
        }
        UUID who = LEADERS.get().get(g.getUUID());
        ServerPlayer p = who == null ? null : level.getServer().getPlayerList().getPlayer(who);
        if (p == null || p.serverLevel() != level || p.isSpectator() || g.getTarget() != null) return;
        if (g.distanceTo(p) > TribeGiantRules.KEEPS) g.getNavigation().moveTo(p, 1.1);
        else g.getNavigation().stop();
    }

    private static void stay(CreatureEntity g, ServerLevel level, Tribe t, BlockPos totem) {
        CompoundTag d = g.getPersistentData();
        long now = WorldClock.now(level.getServer());
        if (!d.contains(LEAVES)) {
            if (!TribeGiantRules.leaves(level.getDayTime(), d.getLong(UNTIL))) {
                // It fought somebody off, or was pushed about: back to its place.
                if (g.getTarget() == null && off(g, totem) > TribeGiantRules.HOME + 4) g.getNavigation().moveTo(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5, 0.8);
                else if (g.getTarget() == null && off(g, totem) <= TribeGiantRules.HOME) g.getNavigation().stop();
                return;
            }
            d.putLong(LEAVES, now + TribeGiantRules.LEAVES_WITHIN);
            tell(g, t, Notify.Tone.NEWS, "tribe.giants.leaves", g.getName().getString());
        }
        if (off(g, totem) >= TribeGiantRules.GONE || now >= d.getLong(LEAVES)) {
            d.remove(GUEST);
            d.remove(UNTIL);
            d.remove(LEAVES);
            calm(g);
            return;
        }
        if (g.getTarget() != null || !g.getNavigation().isDone()) return;
        // Straight away from the Totem, or as near to that as there is a way.
        double away = Math.atan2(g.getZ() - totem.getZ(), g.getX() - totem.getX());
        for (int i = 0; i < 6; i++) {
            double a = away + (g.getRandom().nextDouble() - 0.5) * i * 0.6;
            int x = (int) Math.floor(g.getX() + Math.cos(a) * 24), z = (int) Math.floor(g.getZ() + Math.sin(a) * 24);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() && g.getNavigation().moveTo(x + 0.5, y, z + 0.5, 0.9)) return;
        }
    }

    private static double off(CreatureEntity g, BlockPos totem) { return Math.hypot(g.getX() - totem.getX() - 0.5, g.getZ() - totem.getZ() - 0.5); }

    // ---- the great feast --------------------------------------------------------------------------------------

    /** A giant fell to {@code by}'s side: its meat fills their tribe's store, and the next dusk feast is a great one. */
    public static void felled(ServerPlayer by, CreatureEntity giant) {
        Tribe t = townless(by.server, Tribes.teamTribe(by)).orElse(null);
        if (t == null) return;
        int stored = Tribes.storeFood(by.server, t.id(), Tribes.foodCap(by.server, t));
        TribeWorkData.get(by.server).of(t); // the feast is saved with the tribe's work
        TribeWorkData.get(by.server).greatFeast(t.id(), true);
        ServerLevel home = Tribes.levelOf(by.server, t);
        if (home != null && home.isLoaded(Tribes.totemPos(t))) TribeSavedData.get(by.server).get(t.id()).ifPresent(after -> FoodPile.show(by.server, home, after));
        for (ServerPlayer p : TribeTools.side(by.server, t)) Notify.event(p, "tribe", stored > 0 ? "tribe.giants.meat" : "tribe.giants.meat_full", giant.getName().getString(), stored);
    }

    private static void tell(CreatureEntity g, Tribe t, Notify.Tone tone, String key, Object... args) {
        for (ServerPlayer p : TribeTools.side(g.getServer(), t)) if (p.level() == g.level() && p.distanceToSqr(g) <= 64 * 64) Notify.bar(p, tone, key, args);
    }

}
