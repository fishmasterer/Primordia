package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ground.Grounding;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import java.util.List;

/**
 * {@code -Pshots=air}: the air, the birds and the small life of the home world, by land and hour (docs/creature-graphics.md), with the
 * {@code creatureGraphics} setting at RICH and at PLAIN. {@code SHOT_ONLY=savanna,fish}: only those scenes.
 */
final class AirShots {
    private AirShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int EACH = 420;

    /** @param show what is put before the camera: 1 birds, 2 fish, 3 turns to the nearest herds far off, 0 nothing */
    private record Scene(String name, String biome, int time, int up, float pitch, int show) {}

    private static final List<Scene> SCENES = java.util.stream.Stream.of(
            new Scene("savanna", "savanna", 23500, 7, 4, 1), new Scene("forest", "forest", 23700, 14, 10, 0), new Scene("desert", "desert", 6000, 9, 6, 0),
            new Scene("jungle", "jungle", 4000, 12, 8, 0), new Scene("birds", "plains", 5000, 2, 0, 1), new Scene("fish", "warm_ocean", 6000, 5, 50, 2),
            new Scene("herds", "savanna", 7000, 16, 6, 3), new Scene("fireflies", "plains", 13600, 2, 6, 0))
            .filter(s -> System.getenv("SHOT_ONLY") == null || List.of(System.getenv("SHOT_ONLY").split(",")).contains(s.name())).toList();

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null || tick < 40) return;
        int n = (tick - 40) / EACH, t = (tick - 40) % EACH;
        if (n >= SCENES.size()) {
            mc.stop();
            return;
        }
        Scene s = SCENES.get(n);
        if (t == 0) {
            mc.options.hideGui = true;
            mc.options.renderDistance().set(12);
            mc.getWindow().setWindowed(1280, 720);
            PrimordiaClientConfig.CREATURE_GRAPHICS.set(PrimordiaClientConfig.CreatureGraphics.RICH);
            server.execute(() -> {
                ServerLevel level = server.overworld();
                var p = server.getPlayerList().getPlayer(mc.player.getUUID());
                p.setGameMode(GameType.SPECTATOR);
                level.setDayTime(s.time);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(s.show == 3, server); // else no herds are told of
                level.setWeatherParameters(12000, 0, false, false);
                var found = level.findClosestBiome3d(b -> b.is(net.minecraft.resources.ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(s.biome))),
                        new BlockPos(0, 64, 0), 6400, 64, 64);
                if (found == null) {
                    LOG.info("Shots: air {}: there is no such land near", s.name);
                    return;
                }
                BlockPos at = found.getFirst();
                level.getChunk(at);
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
                p.teleportTo(level, at.getX() + 0.5, top + s.up, at.getZ() + 0.5, 90, s.pitch);
            });
        }
        if (t == 280 && s.show == 3) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(mc.player.getUUID());
            var herds = dev.primordia.neoforge.wild.FarHerdSender.near(p);
            LOG.info("Shots: air {} herds {}", s.name, herds);
            herds.stream().map(h -> h.spot()).filter(h -> Math.hypot(h.x() - p.getX(), h.z() - p.getZ()) > 116).findFirst().ifPresent(h -> {
                double dx = p.getX() - h.x(), dz = p.getZ() - h.z(), k = 122 / Math.hypot(dx, dz);
                int y = p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, h.x(), h.z());
                p.teleportTo(p.serverLevel(), h.x() + dx * k, y + 30, h.z() + dz * k, (float) Math.toDegrees(Math.atan2(dx, -dz)), 13);
            });
        });
        if (t == 300 && s.show > 0 && s.show < 3) LOG.info("Shots: air {} put {} groups there", s.name, Grounding.showFlocks(mc.level, mc.player, s.show == 2));
        if (t == 340) {
            LOG.info("Shots: air {} rich, {} frames a second, {} far figures", s.name, mc.getFps(), dev.primordia.neoforge.client.ground.FarHerdsClient.drawn());
            DevShots.shot(mc, "air-" + s.name + "-rich");
        }
        if (t == 342) PrimordiaClientConfig.CREATURE_GRAPHICS.set(PrimordiaClientConfig.CreatureGraphics.PLAIN);
        if (t == 380) DevShots.shot(mc, "air-" + s.name + "-plain");
    }
}
