package dev.primordia.neoforge.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.wild.FarHerds;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.network.FarHerdsPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.species.GenomeSync;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import dev.primordia.neoforge.wild.spawn.WildSpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells each player of the home world which herds they may see far off ({@link FarHerds}). Looks every two seconds at chunks that are
 * loaded anyway, sends only what changed, makes no creatures, and saves nothing.
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class FarHerdSender {
    private FarHerdSender() {}

    private static final int EVERY = 40;

    /** A design as clients get it. */
    private record Design(long key, CompoundTag tag) {}

    /** The designs of each biome's species, by biome and slot: the same all through a world. */
    private static final ServerScoped<Map<String, Design>> DESIGNS = ServerScoped.of(HashMap::new); // memory-only: worked out again from the world
    /** What each player was told last, for as long as their client keeps it. */
    private static final ServerScoped<Map<UUID, List<FarHerdsPayload.Herd>>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: only changes are sent

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || Math.floorMod(p.server.getTickCount() + p.getId() * 7, EVERY) != 0
                || !p.connection.hasChannel(FarHerdsPayload.TYPE)) return;
        List<FarHerdsPayload.Herd> now = near(p), was = TOLD.get().getOrDefault(p.getUUID(), List.of());
        if (new HashSet<>(now).equals(new HashSet<>(was))) return; // walking only changes which is nearest
        for (FarHerdsPayload.Herd h : now) for (Design d : DESIGNS.get().values()) if (d.key == h.key()) GenomeSync.ensureSent(p, d.key, d.tag);
        if (Net.send(p, new FarHerdsPayload(now))) TOLD.get().put(p.getUUID(), now);
    }

    /** The herds a player may see now. */
    public static List<FarHerdsPayload.Herd> near(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (level.dimension() != Level.OVERWORLD || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) || WildSpawner.config().density() <= 0) return List.of();
        int sees = Math.min(p.requestedViewDistance(), p.server.getPlayerList().getViewDistance()) * 16;
        List<FarHerdsPayload.Herd> out = new ArrayList<>();
        // The hashed seed clients have anyway: the real one could be worked back from what is sent.
        long world = BiomeManager.obfuscateSeed(level.getSeed());
        // From a little nearer than they are drawn, so that a step back doesn't wait for news.
        for (FarHerds.Spot s : FarHerds.around(world, p.getX(), p.getZ(), FarHerds.NEAREST - 24, sees + 16, level.getGameTime())) {
            if (out.size() >= FarHerds.MOST) break;
            if (!shows(level, s)) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(s.x() >> 4, s.z() >> 4); // never waits for land to be made
            if (chunk == null) continue;
            BlockPos at = new BlockPos(s.x(), chunk.getHeight(Heightmap.Types.WORLD_SURFACE, s.x() & 15, s.z() & 15) + 1, s.z());
            Holder<Biome> biome = level.getBiome(at);
            if (biome.is(BiomeTags.IS_OCEAN) && level.getFluidState(at.below()).is(net.minecraft.tags.FluidTags.WATER)) {
                Design shoal = shoal(level, TerraChunks.nativeBiome(level, at), s.seed());
                if (shoal.key != 0) out.add(new FarHerdsPayload.Herd(shoal.key, new FarHerds.Spot(s.x(), s.z(), FarHerds.SHOAL, s.count(), s.seed())));
                continue;
            }
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER) || !chunk.getFluidState(at.below()).isEmpty()) continue;
            Design d = design(level, TerraChunks.nativeBiome(level, at), s.slot());
            if (d.key != 0) out.add(new FarHerdsPayload.Herd(d.key, s));
        }
        return out;
    }

    /** Whether a herd has open country round it: figures stand on whatever is highest, which in a city is the roofs. */
    public static boolean shows(ServerLevel level, FarHerds.Spot s) {
        return !Settled.near(level, s.x(), s.z(), FarHerds.REACH);
    }

    private static Design design(ServerLevel level, Holder<Biome> biome, int slot) {
        String id = SpawnProbe.biomeId(biome);
        return DESIGNS.get().computeIfAbsent(id + "/" + slot, k -> {
            Genome g = java.util.stream.IntStream.range(0, WildSpawns.SPECIES_PER_BIOME).mapToObj(i -> WildSpawns.designFor(level, id, biome, i))
                    .sorted(java.util.Comparator.comparingDouble(d -> -d.spineLength() * d.maxRadius())).toList().get(slot);
            return GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().map(t -> new Design(GenomeSync.key((CompoundTag) t), (CompoundTag) t)).orElse(new Design(0, null));
        });
    }

    /** One of the kinds that school in a sea. */
    private static Design shoal(ServerLevel level, Holder<Biome> biome, int seed) {
        String id = SpawnProbe.biomeId(biome);
        var kinds = dev.primordia.core.wild.spawn.Habitats.resolve(id, SpawnProbe.biomeTags(biome)).niches().stream()
                .filter(n -> n.slot() < 0 && !n.newcomer() && n.context() != dev.primordia.core.wild.spawn.Niche.Context.LAND && n.context() != dev.primordia.core.wild.spawn.Niche.Context.CAVE && n.herdMin() >= 3
                        && (dev.primordia.core.wild.SeaLife.of(n.id()) == dev.primordia.core.wild.SeaLife.Way.GRAZE || dev.primordia.core.wild.SeaLife.of(n.id()) == dev.primordia.core.wild.SeaLife.Way.SCHOOL)).toList();
        if (kinds.isEmpty()) return new Design(0, null);
        var niche = kinds.get(Math.floorMod(seed, kinds.size()));
        return DESIGNS.get().computeIfAbsent(id + "/" + niche.id(), k -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, WildSpawns.designForNiche(level, id, biome, niche)).result()
                .map(t -> new Design(GenomeSync.key((CompoundTag) t), (CompoundTag) t)).orElse(new Design(0, null)));
    }

    /** New data may bring new parts, and with them other species. */
    @SubscribeEvent
    static void reloaded(OnDatapackSyncEvent e) { if (e.getPlayer() == null) DESIGNS.get().clear(); }

    /** A client forgets them with the world it is in. */
    private static void forget(PlayerEvent e) { TOLD.get().remove(e.getEntity().getUUID()); }

    @SubscribeEvent
    static void moved(PlayerEvent.PlayerChangedDimensionEvent e) { forget(e); }

    @SubscribeEvent
    static void back(PlayerEvent.PlayerRespawnEvent e) { forget(e); }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent e) { forget(e); }
}
