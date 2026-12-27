package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ground.Grounding;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Giants;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code -Pshots=ground}: wild creatures walking over each kind of ground, with what ties them to it (docs/creature-graphics.md).
 * Each scene is held still and taken twice, with the {@code creatureGraphics} setting at PLAIN and at RICH. {@code SHOT_ONLY=snow,mud}:
 * only those scenes.
 */
final class GroundShots {
    private GroundShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int Y = -60, EACH = 240, HALF = 26;

    /**
     * One scene, on a floor of its own.
     *
     * @param ground the floor's top
     * @param plants what grows on it
     * @param herd   how many walk
     * @param far, up where the camera stands: how far from the path, and how high
     */
    private record Scene(String name, String biome, BlockState ground, BlockState plants, int herd, int time, String weather, double far, double up, boolean giant) {}

    private static final List<Scene> SCENES = java.util.stream.Stream.of(
            new Scene("grass", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState(), 4, 9500, "clear", 5, 2.2, false),
            new Scene("sand", "desert", Blocks.SAND.defaultBlockState(), null, 5, 10200, "clear", 6, 3, false),
            new Scene("snow", "snowy_plains", Blocks.SNOW_BLOCK.defaultBlockState(), null, 4, 3000, "rain", 5, 2.6, false),
            new Scene("mud", "mangrove_swamp", Blocks.MUD.defaultBlockState(), null, 3, 8500, "clear", 4.2, 1.8, false),
            new Scene("night", "warm_ocean", Blocks.STONE.defaultBlockState(), null, 4, 18000, "clear", 5, 2.4, false),
            new Scene("giant", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState(), 0, 9800, "clear", 9, 2.6, true),
            new Scene("eyes", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), null, 3, 9500, "clear", 2.4, 1.3, false),
            new Scene("eyes_night", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), null, 3, 13500, "clear", 4.5, 1.2, false),
            new Scene("effects", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), null, 4, 5000, "clear", 5.5, 3, false),
            new Scene("worn", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), null, 3, 8000, "clear", 12, 9, false),
            new Scene("crowd", "savanna", Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState(), 40, 9500, "clear", 13, 6, false))
            .filter(s -> System.getenv("SHOT_ONLY") == null || List.of(System.getenv("SHOT_ONLY").split(",")).contains(s.name())).toList();

    private static final List<CreatureEntity> walkers = new ArrayList<>();

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        int n = (tick - 40) / EACH, t = (tick - 40) % EACH;
        if (tick < 40) return;
        if (n >= SCENES.size()) {
            mc.stop();
            return;
        }
        Scene s = SCENES.get(n);
        int x = n * 200;
        if (t == 0) {
            mc.options.hideGui = true;
            mc.options.renderDistance().set(8);
            mc.getWindow().setWindowed(1280, 720);
            graphics(PrimordiaClientConfig.CreatureGraphics.RICH);
            server.execute(() -> build(server.getPlayerList().getPlayer(mc.player.getUUID()), s, x));
        }
        if (t == 50) server.execute(() -> herd(server.overworld(), s, x));
        if (t >= 55 && t < 195 && t % 5 == 0) server.execute(() -> {
            for (int i = 0; i < walkers.size(); i++) {
                CreatureEntity w = walkers.get(i);
                w.setTarget(null);
                w.getNavigation().moveTo(x + (i % 2 == 0 ? 20 : 18), w.getY(), row(s, i), s.giant ? 0.8 : 1.15);
            }
        });
        if (t == 194) server.execute(() -> {
            var level = server.overworld();
            var p = server.getPlayerList().getPlayer(mc.player.getUUID());
            double mx = s.herd > 10 ? walkers.stream().mapToDouble(w -> w.getX()).average().orElse(x) : walkers.get(0).getX(), mz = s.herd > 10 ? walkers.stream().mapToDouble(w -> w.getZ()).average().orElse(0) : walkers.get(0).getZ();
            boolean faces = s.name.startsWith("eyes"); // from ahead of them
            CivShotsWorld.view(p, mx + s.far * (faces ? 1 : 0.55), Y + s.up, mz + s.far * (faces ? 0.35 : 1), mx - 0.2, Y + (s.giant ? 3.5 : 0.5), mz);
        });
        if (s.name.equals("effects") && t == 186) server.execute(() -> walkers.get(1).syncCombat(dev.primordia.core.companion.MoveRules.Kind.STOMP, dev.primordia.core.companion.MoveRules.Phase.TELL, 20));
        if (s.name.equals("effects") && t == 184) server.execute(() -> walkers.get(0).syncCombat(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, dev.primordia.core.companion.MoveRules.Phase.TELL, 20));
        if (s.name.equals("effects") && (t == 192 || t == 197)) server.execute(() -> {
            Motes[] each = {Motes.HIT, Motes.CLAW, Motes.NOTE, Motes.BOND};
            for (int i = 0; i < Math.min(4, walkers.size()); i++) {
                CreatureEntity w = walkers.get(i);
                server.overworld().sendParticles(each[i].type(), w.getX(), w.getY(i < 2 ? 0.6 : 1.3), w.getZ(), i == 0 ? 14 : i == 1 ? 1 : 3, 0.3, 0.2, 0.3, 0);
            }
        });
        if (s.name.equals("worn") && t == 80) server.execute(() -> walkers.get(2).kill());
        if (s.name.equals("worn") && t == 196) server.execute(() -> CivShotsWorld.view(server.getPlayerList().getPlayer(mc.player.getUUID()), x + 1, Y + 3.5, 7, x - 4, Y, 0));
        if (t == 199) server.execute(() -> server.tickRateManager().setFrozen(true));
        if (t == 206) {
            LOG.info("Shots: ground {} rich, {} microseconds a frame for {} bodies, {} frames a second", s.name, java.util.Arrays.toString(Grounding.cost()), walkers.size(), mc.getFps());
            DevShots.shot(mc, "ground-" + s.name + "-rich");
        }
        if (t == 208) graphics(PrimordiaClientConfig.CreatureGraphics.PLAIN);
        if (t == 226) DevShots.shot(mc, "ground-" + s.name + "-plain");
        if (t == 230) server.execute(() -> {
            server.tickRateManager().setFrozen(false);
            walkers.forEach(w -> w.discard());
            walkers.clear();
        });
    }

    private static void graphics(PrimordiaClientConfig.CreatureGraphics to) { PrimordiaClientConfig.CREATURE_GRAPHICS.set(to); }

    private static double row(Scene s, int i) { return s.herd > 10 ? (i % 8) * 2.2 - 14 : (i % 3) * 2.2 - 3; }

    private static void build(ServerPlayer p, Scene s, int x) {
        ServerLevel level = p.serverLevel();
        p.setGameMode(GameType.SPECTATOR);
        CivShotsWorld.view(p, x + 6, Y + 3, 9, x, Y, 0);
        level.setDayTime(s.time);
        var random = new java.util.Random(5);
        for (int dx = -HALF; dx <= HALF; dx++) for (int dz = -HALF; dz <= HALF; dz++) {
            BlockPos at = new BlockPos(x + dx, Y - 1, dz);
            level.setBlock(at, s.ground, 2);
            // A step here and there, for shadows and prints to go over, and a shallow pool in the mud.
            boolean step = dz < -5 && dz > -9 && dx % 9 > 2, pool = s.name.equals("mud") && dx > -3 && dx < 12;
            if (step) level.setBlock(at.above(), s.ground, 2);
            if (pool) level.setBlock(at, Blocks.WATER.defaultBlockState(), 2);
            if (pool) level.setBlock(at.below(), s.ground, 2);
            if (s.plants != null && random.nextInt(100) < 55) level.setBlock(at.above(step ? 2 : 1), s.plants, 2);
        }
        if (s.name.equals("worn")) {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) if (dx * dx + dz * dz < 26) level.setBlock(new BlockPos(x + 15 + dx, Y - 1, 8 + dz), Blocks.WATER.defaultBlockState(), 2);
            for (int[] tree : new int[][]{{-3, 5}, {-14, 8}, {-20, 1}}) for (int y = 0; y < 5; y++) level.setBlock(new BlockPos(x + tree[0], Y + y, tree[1]), Blocks.OAK_LOG.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x - 11, Y, -1), dev.primordia.neoforge.wild.HerdNests.HERD_NEST.get().defaultBlockState(), 2);
        }
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "weather " + s.weather);
        commands.performPrefixedCommand(source, "fillbiome " + (x - HALF) + " " + (Y - 4) + " " + -HALF + " " + (x + HALF) + " " + (Y + 6) + " " + HALF + " minecraft:" + s.biome);
    }

    private static void herd(ServerLevel level, Scene s, int x) {
        if (s.giant) {
            CreatureEntity g = Giants.spawnAt(level, new BlockPos(x - 14, Y, 0));
            if (g != null) walkers.add(g);
            return;
        }
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(net.minecraft.resources.ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(s.biome)));
        for (int i = 0; i < s.herd; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(WildSpawns.designFor(level, "minecraft:" + s.biome, biome, i % 4));
            c.moveTo(x - 9 - i / 3 * 2.5, Y, row(s, i), -90, 0);
            level.addFreshEntity(c);
            c.setPersistenceRequired();
            if (i % 4 == 1 || s.name.equals("mud")) c.setHealth(c.getMaxHealth() * 0.4f);
            walkers.add(c);
        }
    }
}
