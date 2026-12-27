package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.NightRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Night prowlers ({@link NightRules}): at nightfall wild creatures of the land come for a tribe's food, fewer for each
 * lit campfire by its Totem. They make for the Totem; members fight them (TribeGoals targets {@link #TAG}), and one
 * that reaches it steals food and runs. Whatever is left slinks off at dawn.
 */
public final class NightProwlers {
    private NightProwlers() {}

    /** Marks a prowler, so members know to fight it. */
    public static final String TAG = "PrimordiaProwler";
    /** Prowler → the tribe it came for. Not saved: a restart sends them off (they don't persist either). */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> PROWLERS = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: prowlers don't persist either

    public static void register() {
        // Nightfall's roll runs on the wild events director's clock and switch (its night_prowlers event).
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.DayBroke e) -> dawn(e.getServer()));
        WorldClock.every(20, NightProwlers::check);
    }

    public static boolean isProwler(Entity e) {
        return e.getPersistentData().getBoolean(TAG);
    }

    /** Lit campfires near the Totem. */
    public static int fires(ServerLevel level, BlockPos totem) {
        int n = 0, r = NightRules.FIRE_RANGE;
        for (BlockPos p : BlockPos.betweenClosed(totem.offset(-r, -3, -r), totem.offset(r, 3, r))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) n++;
        }
        return n;
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, long[]>> FIRE_CACHE = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a cache

    /** Lit campfires by a tribe's Totem, counted at most every 5 seconds (the tracker asks often). */
    public static int firesAt(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null || !level.isLoaded(Tribes.totemPos(t))) return 0;
        long now = level.getGameTime();
        long[] c = FIRE_CACHE.get().get(t.id());
        if (c != null && now - c[0] < 100) return (int) c[1];
        int n = fires(level, Tribes.totemPos(t));
        FIRE_CACHE.get().put(t.id(), new long[]{now, n});
        return n;
    }

    /** At nightfall, from the wild events director: each camp rolls for prowlers, {@code chance} in 100. */
    public static void nightfall(MinecraftServer server, int chance) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            ServerLevel level = Tribes.levelOf(server, t);
            if (chief == null || level == null || !level.isLoaded(Tribes.totemPos(t)) || !Tribes.totemStands(level, t)) continue;
            // A tribe that has become a town is past the camp's nights: Civilization has its own dangers.
            if (dev.primordia.neoforge.civ.TownSavedData.get(server).get(t.id()).isPresent()) continue;
            if (SeaCamp.at(level, t)) continue; // they walk
            Random rng = new Random(t.id().getLeastSignificantBits() ^ level.getGameTime());
            int roll = rng.nextInt(100), fires = fires(level, Tribes.totemPos(t));
            if (NightRules.firesHeld(t.population(), fires, roll, chance)) {
                Notify.news(chief, Notify.Tone.NOTE, "tribe.night_prowlers.eyes_shine_past_firelight");
                continue;
            }
            int n = dev.primordia.core.tribe.RitualRules.warded(NightRules.prowlers(t.population(), fires, roll, chance), DuskRitual.heldToday(server, t.id()));
            if (n == 0) continue;
            int spawned = spawn(level, t, n, rng);
            if (spawned == 0) continue;
            boolean watched = TribeRoles.work(server, t).built(HutKind.WATCH_POST) > 0;
            Notify.alert(chief, java.util.Collections.nCopies(Math.min(3, spawned), lastBody), "tribe.night_prowlers.coming_for_totem_food", (spawned == 1 ? "A prowler is" : spawned + " prowlers are"), (watched ? " from the " + lastFrom + ", the Watch Post calls" : ""));
        }
    }

    private static String lastFrom = "";
    private static Genome lastBody;

    /** Spawns {@code n} prowlers together out past the camp. Returns how many came. */
    public static int spawn(ServerLevel level, Tribe t, int n, Random rng) {
        BlockPos totem = Tribes.totemPos(t);
        double angle = rng.nextDouble() * Math.PI * 2;
        int x = totem.getX() + (int) Math.round(Math.cos(angle) * NightRules.SPAWN_DISTANCE);
        int z = totem.getZ() + (int) Math.round(Math.sin(angle) * NightRules.SPAWN_DISTANCE);
        if (!level.isLoaded(new BlockPos(x, 0, z))) return 0;
        // A camp under a mountain or a roof is come at from its way in.
        boolean covered = CampGround.covered(level, totem);
        BlockPos at = covered ? CampWay.arrival(level, totem, angle, NightRules.SPAWN_DISTANCE, List.of()) : new BlockPos(x, 0, z);
        lastFrom = covered ? compass(Math.atan2(at.getZ() - totem.getZ(), at.getX() - totem.getX())) : compass(angle);
        var biome = level.getBiome(at);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        Genome body = null;
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME && body == null; i++) {
            Genome g = WildSpawns.designFor(level, biomeId, biome, Math.floorMod(rng.nextInt(), WildSpawns.SPECIES_PER_BIOME));
            if (t.copy().body() == null || !g.id().equals(t.copy().body().id())) body = g;
        }
        if (body == null) return 0;
        lastBody = body;
        int made = 0;
        for (int i = 0; i < n; i++) {
            int px = covered ? at.getX() : x + rng.nextInt(5) - 2, pz = covered ? at.getZ() : z + rng.nextInt(5) - 2;
            int y = covered ? at.getY() : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz);
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.moveTo(px + 0.5, y, pz + 0.5, rng.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(c.blockPosition()), MobSpawnType.EVENT, null);
            c.setGenome(body);
            c.setCustomName(Component.literal("Prowler").withStyle(ChatFormatting.DARK_RED));
            level.addFreshEntity(c);
            track(c, t);
            made++;
        }
        if (made > 0) level.playSound(null, at, dev.primordia.neoforge.sound.PrimordiaSounds.PROWLER_HOWL.get(), SoundSource.HOSTILE, 2.0f, 0.8f);
        return made;
    }

    /** Makes {@code c} a prowler after {@code t}'s food: it heads for the Totem whenever it isn't fighting. */
    public static void track(CreatureEntity c, Tribe t) {
        c.getPersistentData().putBoolean(TAG, true);
        c.restrictTo(Tribes.totemPos(t), 1);
        PROWLERS.get().put(c.getUUID(), t.id());
    }

    static String compass(double angle) {
        String[] dirs = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        int i = (int) Math.round(angle / (Math.PI / 4));
        return dirs[Math.floorMod(i, 8)];
    }

    /** Every second: a prowler at the Totem steals and runs; one whose tribe is gone leaves. */
    public static void check(MinecraftServer server) {
        if (PROWLERS.get().isEmpty()) return;
        Iterator<Map.Entry<UUID, UUID>> it = PROWLERS.get().entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Optional<Tribe> t = TribeSavedData.get(server).get(e.getValue());
            ServerLevel level = t.map(x -> Tribes.levelOf(server, x)).orElse(null);
            Entity found = level == null ? null : level.getEntity(e.getKey());
            if (!(found instanceof CreatureEntity c) || !c.isAlive()) {
                it.remove();
                continue;
            }
            BlockPos totem = Tribes.totemPos(t.get());
            if (c.getTarget() != null && !CampWay.meets(level, totem, c, c.getTarget())) c.setTarget(null);
            // Go for whoever stands in the way; otherwise the restriction walks it to the Totem.
            if (c.getTarget() == null) {
                level.getEntitiesOfClass(CreatureEntity.class, new AABB(c.blockPosition()).inflate(8),
                        m -> t.get().has(m.getUUID()) && !m.isDowned() && CampWay.meets(level, totem, c, m)).stream().findFirst().ifPresent(c::setTarget);
            }
            if (c.getTarget() == null && CampGround.covered(level, totem)) CampWay.approach(level, c, totem, 1.0);
            if (c.distanceToSqr(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5) <= NightRules.STEAL_REACH * NightRules.STEAL_REACH) {
                int taken = Tribes.takeFood(server, t.get().id(), NightRules.STEAL_FOOD);
                level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
                level.playSound(null, totem, dev.primordia.neoforge.sound.PrimordiaSounds.PROWLER_RAID.get(), SoundSource.HOSTILE, 1.0f, 0.8f);
                c.discard();
                it.remove();
                ServerPlayer chief = server.getPlayerList().getPlayer(t.get().chief());
                if (chief != null && taken > 0)
                    Notify.alert(chief, "tribe.night_prowlers.prowler_reached_totem_ran", taken);
            }
        }
    }

    /** Dawn: the prowlers still out slink off. */
    public static void dawn(MinecraftServer server) {
        for (UUID id : PROWLERS.get().keySet())
            for (ServerLevel level : server.getAllLevels())
                if (level.getEntity(id) instanceof CreatureEntity c) c.discard();
        PROWLERS.get().clear();
    }

    /** Cleared between game tests. */
    public static void reset() {
        PROWLERS.get().clear();
        FIRE_CACHE.get().clear();
    }
}
