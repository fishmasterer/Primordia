package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The ship power each {@link Philosophy} gives: used from the pilot's seat, once a game day, for no fuel. A power that
 * finds nothing to act on says so and is kept.
 *
 * <p>Three of them sway creatures for a while: calm ones attack nobody, friendly ones leave players alone, and ones on
 * your side fight whatever fights you.
 */
public final class ShipPowers {
    private ShipPowers() {}

    enum Mood { CALM, FRIENDLY, ALLY }

    /** @param until the world clock's tick it ends at; {@code called} raiders leave then */
    record Sway(Mood mood, UUID by, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, long until, boolean called) {}

    private static final ServerScoped<Map<UUID, Sway>> swayed = ServerScoped.of(HashMap::new); // memory-only: a restart ends every power
    /** The tag on a Conqueror's raiders. One left over from a session that ended goes when its chunk loads. */
    static final String TAG_CALLED = "PrimordiaCalledRaider";
    /** How far one on your side looks for a fight, and how high over the ground raiders can still be called. */
    static final int FIGHT = 24, LOW = 48;
    /** A Wanderer this close to their pad is home already. */
    static final int HOME = 64;

    static void register() {
        WorldClock.every(20, ShipPowers::step);
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() != null && !e.getEntity().level().isClientSide && spares(e.getEntity(), e.getNewAboutToBeSetTarget())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() instanceof LivingEntity by && !by.level().isClientSide && spares(by, e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(TAG_CALLED)
                    && !swayed.get().containsKey(c.getUUID())) e.setCanceled(true);
        });
    }

    // ---- swayed creatures --------------------------------------------------------------------------------------

    private static Optional<Sway> sway(Entity e) {
        Sway s = swayed.get().get(e.getUUID());
        return s == null || e.getServer() == null || WorldClock.now(e.getServer()) >= s.until ? Optional.empty() : Optional.of(s);
    }

    /** Whether a Shepherd has calmed this: it hunts nobody for now. */
    public static boolean calm(Entity e) {
        return sway(e).filter(s -> s.mood == Mood.CALM).isPresent();
    }

    /** Whether a swayed creature leaves this target alone. */
    private static boolean spares(LivingEntity e, LivingEntity target) {
        Sway s = sway(e).orElse(null);
        if (s == null) return false;
        return switch (s.mood) {
            case CALM -> true;
            case FRIENDLY -> target instanceof Player || target instanceof ShipEntity;
            case ALLY -> !foe(s, target);
        };
    }

    private static boolean party(Entity e) {
        return e instanceof CreatureEntity && e.getPersistentData().contains(Empires.TAG_PARTY);
    }

    /** What one on your side fights: monsters, war parties, Corsairs, and anything hunting a player. */
    private static boolean foe(Sway s, LivingEntity e) {
        if (!e.isAlive() || e instanceof Player || sway(e).filter(o -> o.mood != Mood.FRIENDLY).isPresent()) return false;
        if (e instanceof Voids.CorsairEntity || e instanceof Enemy || party(e)) return true;
        if (e instanceof CreatureEntity c && c.isTame()) return false;
        return e instanceof Mob m && m.getTarget() instanceof Player;
    }

    private static void put(ServerPlayer p, LivingEntity e, Mood mood, long ticks, boolean called) {
        swayed.get().put(e.getUUID(), new Sway(mood, p.getUUID(), e.level().dimension(), WorldClock.now(p.server) + ticks, called));
        if (e instanceof Mob m) m.setTarget(null);
    }

    /** Once a second: those on your side pick their fights, and what has run out ends. */
    static void step(MinecraftServer server) {
        if (swayed.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (var en : List.copyOf(swayed.get().entrySet())) {
            Sway s = en.getValue();
            ServerLevel level = server.getLevel(s.dim);
            Entity e = level == null ? null : level.getEntity(en.getKey());
            if (now >= s.until || s.called && (e == null || !e.isAlive())) {
                swayed.get().remove(en.getKey());
                if (s.called && e != null && e.isAlive()) {
                    level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.5, e.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
                    e.discard();
                }
                continue;
            }
            if (s.mood != Mood.ALLY || !(e instanceof Mob m)) continue;
            if (m.getTarget() != null && m.getTarget().level() == level && foe(s, m.getTarget())) continue;
            LivingEntity best = null;
            for (LivingEntity x : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(FIGHT), x -> x != m && foe(s, x)))
                if (best == null || x.distanceToSqr(m) < best.distanceToSqr(m)) best = x;
            m.setTarget(best);
            ServerPlayer by = server.getPlayerList().getPlayer(s.by);
            if (best == null && by != null && by.level() == level && by.position().subtract(m.position()).horizontalDistance() > 12)
                m.getNavigation().moveTo(by.getX(), m.getY(), by.getZ(), 1.2);
        }
    }

    // ---- using a power -----------------------------------------------------------------------------------------

    /** The pilot uses their power. Returns whether it was spent. */
    public static boolean use(ServerPlayer p) {
        Philosophy f = Deeds.philosophy(p).orElse(null);
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        if (ship != null && ship.crippled()) { // the same key calls for help
            Tows.press(p, ship);
            return false;
        }
        if (f == null || ship == null) return refuse(p, f == null ? "voyage.power.none" : "voyage.power.not_pilot");
        Deeds.Data d = Deeds.Data.get(p.server);
        long day = WorldClock.day(p.server);
        if (!Philosophy.ready(d.of(p.getUUID()).powerDay, day)) return refuse(p, "voyage.power.used");
        ServerLevel level = p.serverLevel();
        boolean done = switch (f) {
            case SHEPHERD -> calmAll(p, level, ship);
            case WARDEN -> befriend(p, level, ship);
            case MERCHANT -> draw(p);
            case SCHOLAR -> chart(p, ship);
            case CONQUEROR -> callRaiders(p, level, ship);
            case ZEALOT -> turn(p, level, ship);
            case WANDERER -> goHome(p, ship);
        };
        if (!done) return false;
        d.of(p.getUUID()).powerDay = day;
        d.setDirty();
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        Deeds.send(p);
        return true;
    }

    private static boolean refuse(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return false;
    }

    private static boolean did(ServerPlayer p, String key, Object... args) {
        Notify.news(p, Notify.Tone.NEWS, key, args);
        return true;
    }

    private static <T extends LivingEntity> List<T> near(ServerLevel level, ShipEntity ship, Class<T> type, int range, java.util.function.Predicate<T> which) {
        return level.getEntitiesOfClass(type, ship.getBoundingBox().inflate(range), e -> e.isAlive() && e.distanceToSqr(ship) <= (double) range * range && which.test(e));
    }

    /** Shepherd: every monster, wild creature and Corsair near stops fighting. */
    private static boolean calmAll(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        var all = near(level, ship, LivingEntity.class, Philosophy.CALM_RANGE,
                e -> e instanceof Voids.CorsairEntity || e instanceof Mob && e instanceof Enemy || e instanceof CreatureEntity c && !c.isTame());
        if (all.isEmpty()) return refuse(p, "voyage.power.nobody");
        for (LivingEntity e : all) {
            put(p, e, Mood.CALM, Philosophy.CALM_SECONDS * 20L, false);
            if (e instanceof CreatureEntity c) c.calm(Philosophy.CALM_SECONDS * 20);
        }
        return did(p, "voyage.power.shepherd", all.size(), Philosophy.CALM_SECONDS);
    }

    /**
     * Warden: the wild creatures near are friendly to every player for a game day. The empires' people, apexes and
     * giants aren't swayed. Once the Lift Beam is here this becomes lifting the whole herd (design, phase 8).
     */
    private static boolean befriend(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        var all = near(level, ship, CreatureEntity.class, Philosophy.FRIEND_RANGE,
                c -> !c.isTame() && !c.isApex() && !c.isGiant() && !party(c) && !c.getPersistentData().contains(Empires.TAG_ENVOY));
        if (all.isEmpty()) return refuse(p, "voyage.power.nobody");
        for (CreatureEntity c : all) {
            put(p, c, Mood.FRIENDLY, 24000, false);
            c.calm(24000);
        }
        return did(p, "voyage.power.warden", all.size());
    }

    /** Merchant: money for every Trade Post they have sold at. */
    private static boolean draw(ServerPlayer p) {
        int n = Philosophy.merchantPays(Deeds.posts(p));
        if (n == 0) return refuse(p, "voyage.power.no_posts");
        Money.earn(p, n, MoneyRules.SHIP_POWER);
        return did(p, "voyage.power.merchant", Money.text(n));
    }

    /** Scholar: charts the stars around, without the credit or the badge that going there gives. */
    private static boolean chart(ServerPlayer p, ShipEntity ship) {
        Star at = Galaxies.at(p);
        int drive = Jumps.drive(p), n = 0;
        // The first drive never leaves its star, so it charts as far as every pilot sees.
        double range = Math.max(DriveRange.of(drive) * Philosophy.CHART_RANGE, Charting.sight(drive));
        for (Star s : Galaxies.galaxy(p.server).stars())
            if (s.role() != Star.Role.HOME && s.distance(at) <= range && Galaxies.Data.get(p.server).chart(Galaxies.team(p), s.address())) n++;
        if (n == 0) return refuse(p, "voyage.power.no_stars");
        Jumps.openChart(p); // only above the clouds
        return did(p, "voyage.power.scholar", n);
    }

    /** Conqueror: raiders of their own species drop in below the ship and fight for a minute. */
    private static boolean callRaiders(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        Genome body = Forms.genome(p).orElse(null);
        int made = 0;
        for (int i = 0; body != null && i < Philosophy.RAIDERS; i++) {
            double a = Math.PI * 2 * i / Philosophy.RAIDERS;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(ship.getX() + Math.cos(a) * 4, 0, ship.getZ() + Math.sin(a) * 4));
            if (at.getY() <= level.getMinBuildHeight() + 1 || ship.getY() - at.getY() > LOW) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0);
            c.setPersistenceRequired();
            c.getPersistentData().putBoolean(TAG_CALLED, true);
            c.setCustomName(Notify.text("voyage.power.raider_name", p.getName().getString()));
            c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, Philosophy.RAIDER_SECONDS * 20, 0));
            put(p, c, Mood.ALLY, Philosophy.RAIDER_SECONDS * 20L, true); // before it joins, or it would look left over
            if (level.addFreshEntity(c)) made++;
            else swayed.get().remove(c.getUUID());
        }
        if (made == 0) return refuse(p, "voyage.power.too_high");
        return did(p, "voyage.power.conqueror", made, Philosophy.RAIDER_SECONDS);
    }

    /** Zealot: the nearest empire's war party fights for them. */
    private static boolean turn(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        var all = near(level, ship, CreatureEntity.class, Philosophy.TURN_RANGE, ShipPowers::party);
        CreatureEntity first = null;
        for (CreatureEntity c : all) if (first == null || c.distanceToSqr(ship) < first.distanceToSqr(ship)) first = c;
        if (first == null) return refuse(p, "voyage.power.no_party");
        String empire = first.getPersistentData().getString(Empires.TAG_PARTY);
        int n = 0;
        for (CreatureEntity c : all) if (c.getPersistentData().getString(Empires.TAG_PARTY).equals(empire)) {
            put(p, c, Mood.ALLY, Philosophy.TURN_SECONDS * 20L, false);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 8, 0.4, 0.3, 0.4, 0);
            n++;
        }
        return did(p, "voyage.power.zealot", n, Philosophy.TURN_SECONDS);
    }

    /** Wanderer: home over their own pad from any world, any height and any orbit, with everyone aboard. */
    private static boolean goHome(ServerPlayer p, ShipEntity ship) {
        String home = Jumps.homeDim(p);
        if (!Planets.dim(ship.level()).equals(home)) {
            Vec3 was = ship.position();
            ship.setPos(was.x, Math.max(was.y, PlanetRules.CHART_ALTITUDE), was.z); // the jump asks for the height
            if (Jumps.jump(p, PlanetRules.HOME)) return true;
            ship.setPos(was);
            return false;
        }
        ServerLevel level = p.serverLevel();
        boolean orbit = Galaxies.leaveOrbit(p);
        BlockPos pad = Voyage.town(p).map(Town::id).flatMap(t -> Voyage.Data.get(p.server).pad(t)).map(Voyage.Site::pos).orElse(level.getSharedSpawnPos());
        if (pad.distSqr(ship.blockPosition().atY(pad.getY())) <= (double) HOME * HOME) return orbit ? did(p, "voyage.power.wanderer") : refuse(p, "voyage.power.home_already");
        Vec3 at = new Vec3(pad.getX() + 0.5, Math.min(pad.getY() + PlanetRules.ARRIVE_ABOVE, level.getMaxBuildHeight() - 16), pad.getZ() + 0.5);
        // As a jump does it: everyone off, moved, and seated again once the clients have caught up.
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        level.getChunkSource().addRegionTicket(Jumps.ARRIVAL, chunk, 2, chunk);
        level.getChunk(chunk.x, chunk.z);
        ship.ejectPassengers();
        ship.teleportTo(at.x, at.y, at.z);
        ship.setDeltaMovement(Vec3.ZERO);
        for (Entity e : riders) {
            if (e instanceof ServerPlayer sp) sp.teleportTo(level, at.x, at.y + 0.5, at.z, ship.getYRot(), sp.getXRot());
            else e.teleportTo(at.x, at.y + 0.5, at.z);
            e.resetFallDistance();
        }
        WorldClock.later(p.server, 3, () -> {
            if (!(level.getEntity(ship.getUUID()) instanceof ShipEntity s)) return;
            for (Entity e : riders) if (level.getEntity(e.getUUID()) == e) e.startRiding(s, true);
        });
        return did(p, "voyage.power.wanderer");
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Forgets a day's use, so a test can go again. */
    public static void forTestsRested(ServerPlayer p) {
        Deeds.Data.get(p.server).of(p.getUUID()).powerDay = -1;
    }

    /** The raiders called by this player that are still here. */
    public static List<CreatureEntity> forTestsRaiders(ServerPlayer p) {
        List<CreatureEntity> out = new ArrayList<>();
        swayed.get().forEach((id, s) -> {
            if (s.called && s.by.equals(p.getUUID()) && p.serverLevel().getEntity(id) instanceof CreatureEntity c) out.add(c);
        });
        return out;
    }

    /** Runs out every power this player has going, as time would. */
    public static void forTestsEnd(ServerPlayer p) {
        swayed.get().replaceAll((id, s) -> s.by.equals(p.getUUID()) ? new Sway(s.mood, s.by, s.dim, 0, s.called) : s);
        step(p.server);
    }

    public static void forTestsStep(MinecraftServer server) {
        step(server);
    }

    public static void forTestsForget(ServerPlayer p) {
        forTestsRaiders(p).forEach(Entity::discard);
        swayed.get().values().removeIf(s -> s.by.equals(p.getUUID()));
    }

    /** Marks a creature as one of an empire's war party. */
    public static void forTestsEnlist(CreatureEntity c, String empire) {
        c.getPersistentData().putString(Empires.TAG_PARTY, empire);
    }
}
