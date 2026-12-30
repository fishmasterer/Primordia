package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.part.PartCategories.Category;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.JobBodyPayload;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.stage.SkipToTribe;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * The bodies for a tribe's jobs ({@code -Pshots=bodies}). It founds a tribe of its own beside a Nest, whatever state the player is in, and
 * asks the server for every screen as a click would: the Totem's Kin and Work pages, a worker, a fighter, the chief's own body, and a small window.
 */
final class JobBodyShots {
    private JobBodyShots() {}

    static boolean done;
    private static final int START = 260, STEP = 70;
    private static final String[] NAMES = {"1-worker", "2-fighter", "3-you", "4-worker-320x240", "5-fighter-320x240", "6-kin-page", "7-work-page", "8-kin-page-small", "9-work-page-small"};
    private static volatile BlockPos totem;

    /** {@code t}: ticks since this scene began. True once it is over. */
    static boolean run(Minecraft mc, int t) {
        if (t == 20) {
            mc.setScreen(null);
            server(mc, p -> {
                p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                if (p.level() != p.server.overworld()) {
                    BlockPos home = p.server.overworld().getSharedSpawnPos();
                    p.teleportTo(p.server.overworld(), home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5, 180, 0);
                }
                Tribes.ledBy(p).ifPresent(old -> Tribes.disband(p.server, old));
            });
        }
        if (t == 80) server(mc, JobBodyShots::found);
        if (t == 200) server(mc, p -> {
            // Most parts found, so that both a cost and a lock can be seen.
            int i = 0;
            for (String id : PartDataLoader.INSTANCE.all().keySet().stream().sorted().toList()) if (i++ % 7 != 3) Progression.unlockPart(p, id);
            Forms.set(p, Optional.of(EditorShots.sample()));
            Evolution.set(p, Evolution.get(p).withDna(4000));
            Tribes.refreshCopy(p);
        });
        if (t < START) return false;
        int n = (t - START) / STEP, at = (t - START) % STEP;
        if (n >= NAMES.length) {
            size(mc, 1708, 960, 4);
            mc.setScreen(null);
            done = true;
            return true;
        }
        boolean small = NAMES[n].contains("320x240") || NAMES[n].contains("small"), page = n >= 5;
        if (at == 0) {
            mc.setScreen(null);
            size(mc, small ? 640 : 1708, small ? 480 : 960, small || page ? 2 : 4);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getToasts().clear();
        }
        if (at == 5) {
            if (page) server(mc, p -> { if (totem != null && p.serverLevel().getBlockEntity(totem) instanceof TotemBlockEntity be) Tribes.openScreen(p, be); });
            else PacketDistributor.sendToServer(new JobBodyPayload(n == 2 ? "" : n == 0 || n == 3 ? "worker" : "fighter", Optional.empty()));
        }
        if (at == 25) {
            if (mc.screen instanceof EditorScreen s) s.forTestsList(Category.WEAPONS);
            else if (mc.screen instanceof CampScreen s) s.show(NAMES[n].contains("kin") ? CampShots.Page.KIN : CampShots.Page.WORK);
            else LogUtils.getLogger().error("Body shots: {} did not open, but {}", NAMES[n], mc.screen);
        }
        if (at == STEP - 2) DevShots.shot(mc, "bodies-" + NAMES[n]);
        return false;
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            try {
                if (p != null) job.accept(p);
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Body shots: a server job failed", e);
            }
        });
    }

    /** A Nest and a Totem side by side, and a tribe there: further off each time the ground is refused. */
    private static void found(ServerPlayer p) {
        SkipToTribe.prepare(p);
        if (!Stage.TRIBE.equals(Forms.get(p).stage()) && !Stage.CREATURE.equals(Forms.get(p).stage())) p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.CREATURE));
        var level = p.serverLevel();
        BlockPos from = p.blockPosition();
        for (int go = 0; go < 8; go++) {
            BlockPos here = from.offset(350 * go, 0, 120 * go);
            level.getChunk(here.getX() >> 4, here.getZ() >> 4);
            here = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here);
            p.teleportTo(level, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 180, 0);
            BlockPos nest = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(2, 0, -2));
            level.setBlockAndUpdate(nest, Primordia.NEST.get().defaultBlockState());
            if (level.getBlockEntity(nest) instanceof NestBlockEntity b) b.claim(p);
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(-2, 0, -2));
            level.setBlockAndUpdate(at, Primordia.TOTEM.get().defaultBlockState());
            level.setBlockAndUpdate(at.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
            if (level.getBlockEntity(at) instanceof TotemBlockEntity be) {
                be.setPlacer(p.getUUID());
                var no = Tribes.foundingRefusal(p, be);
                if (no.isEmpty() && Tribes.found(p, be, "Bramble Tribe").isPresent()) {
                    totem = at;
                    LogUtils.getLogger().info("Body shots: a tribe at {}", at);
                    return;
                }
                LogUtils.getLogger().info("Body shots: no tribe at {}: {}", at, no);
            }
            for (BlockPos b : new BlockPos[]{at.above(), at, nest}) level.removeBlock(b, false);
        }
        LogUtils.getLogger().error("Body shots: no ground for a tribe");
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }
}
