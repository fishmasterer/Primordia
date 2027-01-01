package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RobberyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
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
 * A city's trader on foot, seen to the town's Hall by its members ({@link CityAsks}). It walks after the nearest of them
 * and waits where it was left. Halfway, a city that dislikes the town sends robbers after it, as it does after caravans.
 * Where it stands is saved with the mission; the creature itself is put back when a member comes near.
 */
public final class TraderEscort {
    private TraderEscort() {}

    private static final String TAG = "PrimordiaTrader";
    private static final int STEP = 10;
    /** It follows a member this near, stands this close behind them, and is there once this near the Hall. */
    static final int FOLLOW = 24, CLOSE = 4, ARRIVED = 10;
    /** It is shown while a member is this near where it stands, and put away past the second. */
    private static final int SHOW = 48, HIDE = 72;
    /** Steps it may stand still far from the one it follows before it is brought up to them. */
    private static final int STUCK = 12;

    /** A trader in the world now. */
    static final class Walk extends Steps {
        final CreatureEntity trader;
        final List<CreatureEntity> robbers = new ArrayList<>();

        Walk(CreatureEntity trader) {
            super(trader, 1);
            this.trader = trader;
        }
    }

    /** Somebody who walks after a player. */
    public static class Steps {
        final Mob who;
        /** How fast it goes, as a share of what a creature does. */
        private final double pace;
        private Vec3 last;
        private int still;
        private boolean waiting;

        public Steps(Mob who, double pace) {
            this.who = who;
            this.pace = pace;
            this.last = who.position();
        }
    }

    private record Key(UUID town, UUID city) {}

    private static final ServerScoped<Map<Key, Walk>> walks = ServerScoped.of(HashMap::new); // memory-only: traders in the world now, put back from the saved mission
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session, so stray saved copies are dropped

    static void register() {
        WorldClock.every(STEP, TraderEscort::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && isTrader(e.getEntity()) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        // No player may hurt it: a mission is not failed by a stray swing.
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (isTrader(e.getEntity()) && e.getSource().getEntity() instanceof ServerPlayer) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity().getServer() != null && isTrader(e.getEntity())) died(e.getEntity().getServer(), e.getEntity());
        });
    }

    public static boolean isTrader(Entity e) {
        return e.getPersistentData().getBoolean(TAG);
    }

    /** The trader of this town's mission for the city, if it is in the world now. */
    public static Optional<CreatureEntity> trader(UUID town, UUID city) {
        return Optional.ofNullable(walks.get().get(new Key(town, city))).map(w -> w.trader);
    }

    /** Robbers after that trader now. */
    public static List<CreatureEntity> robbers(UUID town, UUID city) {
        Walk w = walks.get().get(new Key(town, city));
        return w == null ? List.of() : List.copyOf(w.robbers);
    }

    /** Puts the trader in the world where its mission says it stands. */
    @Nullable
    static Walk setOut(ServerLevel level, Town t, Mission m) {
        Optional<RivalCity> c = RivalCityData.get(level.getServer()).get(m.giver());
        BlockPos at = BlockPos.of(m.at());
        if (c.isEmpty() || !level.isLoaded(at)) return null;
        CreatureEntity e = person(level, c.get(), at, Notify.text("civ.missions.trader", c.get().name()));
        if (e == null) return null;
        Walk w = new Walk(e);
        walks.get().put(new Key(t.id(), m.giver()), w);
        return w;
    }

    /** One of a city's people out on the road, whom no player can hurt: a trader, or one who was lost ({@link GapAsks}). */
    @Nullable
    static CreatureEntity person(ServerLevel level, RivalCity c, BlockPos at, net.minecraft.network.chat.MutableComponent name) {
        CreatureEntity e = Robbery.creature(level, c.species(), c.id(), at.getX(), at.getY(), at.getZ());
        if (e == null) return null;
        e.getPersistentData().putBoolean(TAG, true);
        e.setCustomName(name.withStyle(ChatFormatting.YELLOW));
        ours.get().add(e.getUUID());
        if (!level.addFreshEntity(e)) {
            ours.get().remove(e.getUUID());
            return null;
        }
        e.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
        return e;
    }

    static void gone(CreatureEntity e) {
        ours.get().remove(e.getUUID());
        if (e.isAlive()) e.discard();
    }

    private static void tick(MinecraftServer server) {
        Set<Key> seen = new HashSet<>();
        if (CityAsks.enabled())
            for (Town t : TownSavedData.get(server).all())
                for (Mission m : CityAsks.all(server, t.id())) {
                    if (!m.active() || m.kind() != Kind.ESCORT) continue;
                    seen.add(new Key(t.id(), m.giver()));
                    step(server, t, m);
                }
        for (Key k : List.copyOf(walks.get().keySet())) if (!seen.contains(k)) away(k); // its mission ended
    }

    private static void away(Key k) {
        Walk w = walks.get().remove(k);
        if (w == null) return;
        gone(w.trader);
        for (CreatureEntity r : w.robbers) if (r.isAlive()) r.discard();
    }

    static ServerPlayer nearest(MinecraftServer server, ServerLevel level, Town t, double x, double z) {
        ServerPlayer best = null;
        for (UUID id : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || !p.isAlive() || p.isSpectator()) continue;
            if (best == null || Math.hypot(p.getX() - x, p.getZ() - z) < Math.hypot(best.getX() - x, best.getZ() - z)) best = p;
        }
        return best;
    }

    /** One step of a trader's walk: shown or put away, robbed, brought along or waiting, and there. Public for tests. */
    public static void step(MinecraftServer server, Town t, Mission m) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim())));
        if (level == null) return;
        Key key = new Key(t.id(), m.giver());
        Walk w = walks.get().get(key);
        BlockPos saved = BlockPos.of(m.at());
        if (w != null && w.trader.isRemoved()) { // unloaded with its chunk: it comes back from the mission
            away(key);
            w = null;
        }
        double x = w == null ? saved.getX() : w.trader.getX(), z = w == null ? saved.getZ() : w.trader.getZ();
        ServerPlayer lead = nearest(server, level, t, x, z);
        double far = lead == null ? Double.MAX_VALUE : Math.hypot(lead.getX() - x, lead.getZ() - z);
        if (w == null) {
            if (far <= SHOW) setOut(level, t, m);
            return;
        }
        CreatureEntity e = w.trader;
        if (e.blockPosition().distSqr(saved) > 16) {
            Mission moved = m.at(e.blockPosition().asLong());
            if (CityAsks.swap(server, t.id(), m, moved)) m = moved;
        }
        if (far > HIDE) {
            away(key);
            return;
        }
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        double home = Math.hypot(hall.getX() - x, hall.getZ() - z);
        if (home <= ARRIVED) {
            level.playSound(null, e.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
            CityAsks.done(server, t, m, lead != null && far <= SHOW ? lead.getGameProfile().getName() : "");
            away(key);
            return;
        }
        rob(server, level, t, m, w, home);
        follow(w, lead, far, false);
    }

    /** One step after who leads, or a wait for them. {@code afloat} is whether it is also brought up to somebody who swims. */
    public static void follow(Steps w, ServerPlayer lead, double far, boolean afloat) {
        Mob e = w.who;
        if (lead == null || far > FOLLOW) {
            e.getNavigation().stop();
            e.restrictTo(e.blockPosition(), 2);
            if (!w.waiting && lead != null) Notify.bar(lead, Notify.Tone.NOTE, "civ.missions.trader_waits", e.getCustomName());
            w.waiting = true;
            w.still = 0;
            return;
        }
        w.waiting = false;
        e.restrictTo(lead.blockPosition(), CLOSE);
        if (far <= CLOSE) {
            e.getNavigation().stop();
            w.still = 0;
        } else {
            e.getNavigation().moveTo(lead, (far > 10 ? 1.4 : 1.1) * w.pace);
            w.still = e.position().distanceToSqr(w.last) < 0.25 ? w.still + 1 : 0;
            // Water, a wall or a ravine: it finds its own way round, as a companion does.
            if (w.still >= STUCK && (lead.onGround() || afloat && lead.isInWater())) {
                e.teleportTo(lead.getX(), lead.getY(), lead.getZ());
                w.still = 0;
            }
        }
        w.last = e.position();
    }

    /** Past halfway, a city hostile to the town sends robbers once. They go for the trader, and for whoever stands by it. */
    private static void rob(MinecraftServer server, ServerLevel level, Town t, Mission m, Walk w, double home) {
        CreatureEntity e = w.trader;
        w.robbers.removeIf(r -> !r.isAlive() || r.isRemoved());
        for (CreatureEntity r : w.robbers) if (r.getTarget() == null || !r.getTarget().isAlive()) r.setTarget(e);
        if (m.sprung()) return;
        Optional<RivalCity> from = RivalCityData.get(server).get(m.giver());
        if (from.isEmpty() || home > Math.hypot(from.get().x() - t.hall().x(), from.get().z() - t.hall().z()) / 2) return;
        if (!CityAsks.swap(server, t.id(), m, m.spring())) return;
        if (!TownRaids.enabled(server)) return;
        TownRaids.raider(server, t).filter(r -> !r.id().equals(m.giver()) && !dev.primordia.neoforge.civ.hero.Captains.sees(server, t, m.giver(), e.blockPosition())).ifPresent(r -> ambush(level, t, r, w));
    }

    /** Robbers of a city spring from a little way off. */
    private static void ambush(ServerLevel level, Town t, RivalCity by, Walk w) {
        var rng = level.getRandom();
        int n = Math.max(2, RobberyRules.raiders(rng.nextDouble()) - 1);
        for (int i = 0; i < n; i++) {
            double angle = rng.nextDouble() * Math.PI * 2;
            int x = (int) Math.floor(w.trader.getX() + Math.cos(angle) * 14), z = (int) Math.floor(w.trader.getZ() + Math.sin(angle) * 14);
            if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
            BlockPos at = dev.primordia.neoforge.civ.road.Grounds.ground(level, x, z);
            CreatureEntity r = Robbery.robber(level, by.species(), by.id(), by.name(), at.getX(), at.getY(), at.getZ());
            if (r == null) continue;
            r.setTarget(w.trader);
            w.robbers.add(r);
        }
        if (w.robbers.isEmpty()) return;
        level.playSound(null, w.trader.blockPosition(), PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 2, 1.3f);
        CityAsks.tell(level.getServer(), t, "ambush", by.name(), w.trader.getCustomName());
    }

    private static void died(MinecraftServer server, LivingEntity e) {
        for (var walk : Map.copyOf(walks.get()).entrySet()) {
            if (walk.getValue().trader != e) continue;
            Key k = walk.getKey();
            TownSavedData.get(server).get(k.town()).ifPresent(t -> CityAsks.all(server, t.id()).stream()
                    .filter(m -> m.active() && m.kind() == Kind.ESCORT && m.giver().equals(k.city())).findFirst()
                    .ifPresent(m -> CityAsks.failed(server, t, m, "trader_lost")));
            walks.get().remove(k);
            for (CreatureEntity r : walk.getValue().robbers) if (r.isAlive()) r.discard();
        }
    }

    /** Sends a city's robbers after the trader at once. */
    public static void forTestsAmbush(ServerLevel level, Town t, UUID city, RivalCity by) {
        Walk w = walks.get().get(new Key(t.id(), city));
        if (w != null) ambush(level, t, by, w);
    }
}
