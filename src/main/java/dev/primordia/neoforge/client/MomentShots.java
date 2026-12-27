package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Creature stage's staged moments ({@code -Pshots=moments}), each begun as it is in play: a body saved in the editor, a species
 * looked at, an apex looked at, DNA for a new brain level, and lying downed. Pictures are named by the tick after each began.
 */
final class MomentShots {
    private MomentShots() {}

    private static final int Y = -60, CALM = 340;
    private static CreatureEntity met;
    private static int began = -1;
    private static boolean was;

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        UUID id = mc.player.getUUID();
        if (tick == 5) {
            mc.getWindow().setWindowed(1280, 720);
            PrimordiaClientConfig.MOMENTS_SEEN.set(java.util.List.of()); // an earlier run saw them
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                field(p.serverLevel());
                p.setGameMode(GameType.SURVIVAL);
                p.setInvulnerable(true);
                Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(id)));
                p.teleportTo(p.serverLevel(), 0.5, Y, 0.5, Set.of(), 180, 4);
            });
        }
        if (tick == 120) LogUtils.getLogger().info("Shots: stands at {} eye {} block {} light {} day {}", mc.player.position(), mc.player.getEyeY(), mc.level.getBlockState(mc.player.blockPosition()), mc.level.getMaxLocalRawBrightness(mc.player.blockPosition()), mc.level.getDayTime());
        // 1: a new body
        if (tick == 130) mc.setScreen(new EditorScreen(mc.player, Presets.ALL.get("starter").apply(id)));
        if (tick == 128) DevShots.shot(mc, "moment-before");
        if (tick == 150) {
            mc.setScreen(null);
            server.execute(() -> Forms.set(server.getPlayerList().getPlayer(id), Optional.of(Presets.ALL.get("hexapod").apply(id))));
        }
        // 2: a species, and 3: an apex
        if (tick == 260) server.execute(() -> met = stand(server.overworld(), 1, -9, StageGoals.Rank.NORMAL));
        if (tick == 260 + CALM) server.execute(() -> {
            met.discard();
            met = stand(server.overworld(), 0, -14, StageGoals.Rank.APEX);
        });
        // 4: a brain level
        if (tick == 400 + CALM) server.execute(() -> {
            met.discard();
            Progression.giveDna(server.getPlayerList().getPlayer(id), 1500, "a picture");
        });
        // 5: downed
        if (tick == 520 + CALM) Forms.localDowned = true;
        if (tick == 580 + CALM) DevShots.shot(mc, "moment-downed");
        if (tick == 585 + CALM) Forms.localDowned = false;
        if (tick == 625 + CALM) DevShots.shot(mc, "moment-up-again");

        boolean plays = MomentPlayer.playing();
        if (plays && !was) {
            began = tick;
            LogUtils.getLogger().info("Shots: a moment began at {}", tick);
        }
        if (!plays && was) LogUtils.getLogger().info("Shots: it ended at {}", tick);
        was = plays;
        int t = tick - began;
        if (began > 0 && plays && (t == 4 || t == 16 || t == 32 || t == 52)) DevShots.shot(mc, String.format("moment-%04d-%02d", began, t));
        return tick > 640 + CALM;
    }

    private static void field(ServerLevel level) {
        level.setDayTime(3000);
        var random = new java.util.Random(5);
        for (int x = -24; x <= 24; x++) for (int z = -30; z <= 12; z++) {
            level.setBlock(new BlockPos(x, Y - 1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            for (int y = Y + 12; y >= Y; y--) // a flat world has its villages
                level.setBlock(new BlockPos(x, y, z), y == Y && random.nextInt(100) < 45 ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static CreatureEntity stand(ServerLevel level, int slot, double z, StageGoals.Rank rank) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGenome(WildSpawns.designFor(level, "minecraft:savanna", level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SAVANNA), slot));
        c.setRank(rank);
        c.setNoAi(true);
        c.moveTo(3.5, Y, z, 0, 0);
        level.addFreshEntity(c);
        return c;
    }
}
