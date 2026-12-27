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
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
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
    private static final ServerScoped<Map<String, Design>> DESIGNS = ServerScoped.of(HashMap::new);
    /** What each player was told last, for as long as their client keeps it. */
    private static final ServerScoped<Map<UUID, List<FarHerdsPayload.Herd>>> TOLD = ServerScoped.perPlayer(HashMap::new);

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || Math.floorMod(p.server.getTickCount() + p.getId() * 7, EVERY) != 0) return;
        List<FarHerdsPayload.Herd> now = near(p), was = TOLD.get().getOrDefault(p.getUUID(), List.of());
        if (now.equals(was)) return;
        for (FarHerdsPayload.Herd h : now) for (Design d : DESIGNS.get().values()) if (d.key == h.key()) GenomeSync.ensureSent(p, d.key, d.tag);
        if (Net.send(p, new FarHerdsPayload(now))) TOLD.get().put(p.getUUID(), now);
    }

    /** The herds a player may see now. */
    public static List<FarHerdsPayload.Herd> near(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (level.dimension() != Level.OVERWORLD || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) || WildSpawner.config().density() <= 0) return List.of();
        int sees = Math.min(p.requestedViewDistance(), p.server.getPlayerList().getViewDistance()) * 16;
        List<FarHerdsPayload.Herd> out = new ArrayList<>();
        // From a little nearer than they are drawn, so that a step back doesn't wait for news.
        for (FarHerds.Spot s : FarHerds.around(level.getSeed(), p.getX(), p.getZ(), FarHerds.NEAREST - 24, sees + 16, level.getGameTime())) {
            if (out.size() >= FarHerds.MOST) break;
            if (!level.hasChunk(s.x() >> 4, s.z() >> 4)) continue;
            BlockPos at = new BlockPos(s.x(), level.getHeight(Heightmap.Types.WORLD_SURFACE, s.x(), s.z()), s.z());
            Holder<Biome> biome = level.getBiome(at);
            if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER) || !level.getFluidState(at.below()).isEmpty()) continue;
            Design d = design(level, biome, s.slot());
            if (d.key != 0) out.add(new FarHerdsPayload.Herd(d.key, s));
        }
        return out;
    }

    private static Design design(ServerLevel level, Holder<Biome> biome, int slot) {
        String id = SpawnProbe.biomeId(biome);
        return DESIGNS.get().computeIfAbsent(id + "/" + slot, k -> {
            Genome g = java.util.stream.IntStream.range(0, WildSpawns.SPECIES_PER_BIOME).mapToObj(i -> WildSpawns.designFor(level, id, biome, i))
                    .sorted(java.util.Comparator.comparingDouble(d -> -d.spineLength() * d.maxRadius())).toList().get(slot);
            return GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().map(t -> new Design(GenomeSync.key((CompoundTag) t), (CompoundTag) t)).orElse(new Design(0, null));
        });
    }

    /** A client forgets them with the world it is in. */
    private static void forget(PlayerEvent e) { TOLD.get().remove(e.getEntity().getUUID()); }

    @SubscribeEvent
    static void moved(PlayerEvent.PlayerChangedDimensionEvent e) { forget(e); }

    @SubscribeEvent
    static void back(PlayerEvent.PlayerRespawnEvent e) { forget(e); }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent e) { forget(e); }
}
