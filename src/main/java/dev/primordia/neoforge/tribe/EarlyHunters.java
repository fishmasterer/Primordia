package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CreatureDeeds;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Mights;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Wild hunters that come for a free tribe's camp or a cart on the road while a player at the Creature stage is by
 * (docs/early-peoples.md). Whoever strikes them has a share when the last one falls. They are never saved, and go home
 * after two minutes or when nobody is near.
 */
public final class EarlyHunters {
    private EarlyHunters() {}

    private static final String TAG = "PrimordiaEarlyHunter";
    private static final int NEAR = 64;

    /**
     * @param thanks called once all are down, for each creature who struck them, with where they fell
     * @param beaten called once all are down
     */
    private record Hunt(ServerLevel level, List<CreatureEntity> hunters, Set<UUID> helpers, long ends, Supplier<? extends List<? extends LivingEntity>> prey, BiConsumer<ServerPlayer, Vec3> thanks,
                        Runnable beaten) {}

    private static final ServerScoped<Map<UUID, Hunt>> hunts = ServerScoped.of(HashMap::new); // memory-only: hunters out now, never saved
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: hunters spawned this session

    static void register() {
        WorldClock.every(20, EarlyHunters::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().getBoolean(TAG) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (hunts.get().isEmpty()) return;
            Entity who = e.getSource().getEntity();
            if (who instanceof TamableAnimal pet && pet.getOwner() instanceof ServerPlayer owner) who = owner;
            if (!(who instanceof ServerPlayer p)) return;
            for (Hunt h : hunts.get().values()) if (h.hunters().contains(e.getEntity())) h.helpers().add(p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (UUID id : List.copyOf(hunts.get().keySet())) drop(id);
            ours.get().clear();
        });
    }

    /** A camp is out: on some days hunters come for it while a creature it has nothing against is by. */
    static void camp(ServerLevel level, RivalTribe r, Vec3 at) {
        if (!due(level.getServer(), r.id())) return;
        for (ServerPlayer p : level.players())
            if (p.position().distanceTo(at) <= RivalCamps.SHOW_RANGE && EarlyDeeds.creature(p) && !EarlyDeeds.camp(p.server, p.getUUID(), r.id()).thief()) {
                come(level, r, at, p);
                return;
            }
    }

    /** Hunters come for this camp now. */
    public static boolean come(ServerLevel level, RivalTribe r, Vec3 at, ServerPlayer p) {
        boolean out = start(level, r.id(), at, p, () -> RivalCamps.guards(level.getServer(), r.id()), (by, fell) -> EarlyDeeds.helped(by, r, fell));
        if (out) Notify.bar(p, Notify.Tone.DANGER, "tribe.free.hunters", r.name());
        return out;
    }

    /** Whether this is a day hunters come for a people, and they haven't yet. */
    public static boolean due(MinecraftServer server, UUID people) {
        long today = WorldClock.day(server);
        return !hunts.get().containsKey(people) && !EarlyDeeds.hunted(server, people) && CreatureDeeds.hunted(people, today)
                && PrimordiaConfig.hostileAllowed(server);
    }

    /** Sends hunters after {@code prey}, as many and as strong as suits the player by. */
    public static boolean start(ServerLevel level, UUID people, Vec3 at, ServerPlayer p, Supplier<List<CreatureEntity>> prey, BiConsumer<ServerPlayer, Vec3> thanks) {
        EarlyDeeds.huntedNow(level.getServer(), people); // not for a contract's, which has its own count
        return start(level, people, at, p, prey, thanks, () -> {});
    }

    /** The same for a tribe under contract: {@code beaten} once they are all down, whoever did it. */
    public static boolean start(ServerLevel level, UUID people, Vec3 at, ServerPlayer p, Supplier<? extends List<? extends LivingEntity>> prey, Runnable beaten) {
        return start(level, people, at, p, prey, (by, fell) -> {}, beaten);
    }

    /** Whether hunters sent for these are still about. */
    public static boolean out(UUID people) {
        return hunts.get().containsKey(people);
    }

    private static boolean start(ServerLevel level, UUID people, Vec3 at, ServerPlayer p, Supplier<? extends List<? extends LivingEntity>> prey,
                                 BiConsumer<ServerPlayer, Vec3> thanks, Runnable beaten) {
        drop(people);
        BlockPos centre = BlockPos.containing(at);
        Genome body = WildSpawns.designForEvent(level, centre, "runner", "early_hunt|" + people, false);
        List<Double> mights = new ArrayList<>();
        for (ServerPlayer o : level.players()) if (o.position().distanceTo(at) <= NEAR) mights.add(Mights.of(o));
        int n = EventCreatureRules.attackPack(Math.max(1, mights.size()), level.random.nextDouble());
        double might = EventCreatureRules.attackMight(Mights.of(p), mights), a = level.random.nextDouble() * Math.PI * 2;
        List<CreatureEntity> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int x = centre.getX() + (int) Math.round(Math.cos(a) * 20) + i * 2, z = centre.getZ() + (int) Math.round(Math.sin(a) * 20);
            BlockPos spot = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            CreatureEntity c = level.isLoaded(spot) ? Primordia.CREATURE.get().create(level) : null;
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(x + 0.5, spot.getY(), z + 0.5, level.random.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
            dev.primordia.neoforge.home.HomeFindWork.toughenTo(c, might);
            c.getPersistentData().putBoolean(TAG, true);
            ours.get().add(c.getUUID());
            if (level.addFreshEntity(c)) out.add(c);
        }
        if (out.isEmpty()) return false;
        hunts.get().put(people, new Hunt(level, out, new HashSet<>(), WorldClock.now(level.getServer()) + CreatureDeeds.HUNT_TICKS, prey, thanks, beaten));
        level.playSound(null, centre, SoundEvents.WOLF_HOWL, SoundSource.HOSTILE, 3f, 0.7f);
        return true;
    }

    /** They go. */
    public static void drop(UUID people) {
        Hunt h = hunts.get().remove(people);
        if (h == null) return;
        for (CreatureEntity c : h.hunters()) {
            ours.get().remove(c.getUUID());
            if (c.isAlive() && !c.isRemoved()) c.discard();
        }
    }

    private static void tick(MinecraftServer server) {
        long now = WorldClock.now(server);
        for (UUID id : List.copyOf(hunts.get().keySet())) {
            Hunt h = hunts.get().get(id);
            List<CreatureEntity> up = h.hunters().stream().filter(c -> c.isAlive() && !c.isDowned()).toList();
            if (up.isEmpty()) {
                Vec3 fell = h.hunters().get(0).position();
                hunts.get().remove(id);
                for (UUID by : h.helpers()) {
                    ServerPlayer p = server.getPlayerList().getPlayer(by);
                    if (p != null && p.level() == h.level() && EarlyDeeds.creature(p)) h.thanks().accept(p, fell);
                }
                h.hunters().forEach(c -> ours.get().remove(c.getUUID()));
                h.beaten().run();
                continue;
            }
            if (now >= h.ends() || h.level().players().stream().noneMatch(p -> p.distanceTo(up.get(0)) <= NEAR)) {
                drop(id);
                continue;
            }
            List<? extends LivingEntity> prey = h.prey().get().stream().filter(c -> c.isAlive() && !(c instanceof CreatureEntity e && e.isDowned())).toList();
            for (CreatureEntity c : up)
                if (c.getTarget() == null && !prey.isEmpty()) c.setTarget(prey.stream().min(java.util.Comparator.comparingDouble(c::distanceToSqr)).orElseThrow());
        }
    }

    public static List<CreatureEntity> forTestsHunters(UUID people) {
        Hunt h = hunts.get().get(people);
        return h == null ? List.of() : List.copyOf(h.hunters());
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }
}
