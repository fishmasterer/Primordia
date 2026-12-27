package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code -Pshots=glide}: a glide off a high place in natural land, flown with the game's own keys, with a winged companion: {@link #SHARE} pictures of every
 * tick ({@code glide-0001} on, 60 to a second) for a film, and the flight's numbers in the log. The game waits for each picture.
 */
final class GlideShots {
    private GlideShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int BEGIN = 420, LONGEST = 560;
    private static float heading;
    private static boolean placed;
    private static int landed;
    /** Pictures of a tick; the tick being filmed, and which picture of it comes next. */
    private static final int SHARE = 3;
    private static int filmed = -1, share;

    /** Draws a tick at its beginning, a third and two thirds, whatever the time each picture takes, and only then lets the next tick come. */
    private static void film() {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre e) -> {
            if (filmed >= 0 && share < SHARE) timer().deltaTickResidual = share / (float) SHARE;
        });
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post e) -> {
            if (filmed < 0 || share >= SHARE) return;
            DevShots.shot(Minecraft.getInstance(), String.format(Locale.ROOT, "glide-%04d", filmed * SHARE + share + 1));
            timer().deltaTickResidual = ++share < SHARE ? 0 : 1;
        });
    }

    private static DeltaTracker.Timer timer() { return (DeltaTracker.Timer) Minecraft.getInstance().getTimer(); }

    private static Genome flier(UUID by) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(7, 8), "Flier", by,
                List.of(new SpineSegment(0, 0.18, 8), new SpineSegment(0.5, 0.3, 0), new SpineSegment(1, 0.22, 6)), 1.4,
                List.of(p("leg_talon", 0.3, 90, true), p("leg_talon", 0.68, 90, true), p("wing_membrane_2", 0.62, 80, true), p("mouth_beak", 1, 0, false),
                        p("eyes_basic", 0.95, 30, true), p("detail_horns", 0.93, 25, true), p("detail_crest", 0.15, 0, false)),
                new Paint(0x5B3A7A, 0xE0B45A, 0x2E2440, "stripes"), 1, 0);
    }

    private static PartPlacement p(String id, double seg, double angle, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, 1, mirror);
    }

    /** The spot, and the way, with the longest drop over dry land. */
    private static double[] cliff(ServerLevel level) {
        var gen = level.getChunkSource().getGenerator();
        var state = level.getChunkSource().randomState();
        int n = 65, step = 24;
        int[][] h = new int[n][n];
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++)
            h[i][k] = gen.getBaseHeight((i - n / 2) * step, (k - n / 2) * step, Heightmap.Types.WORLD_SURFACE_WG, level, state);
        double best = -1e9;
        double[] at = {0, 0, 0};
        for (int i = 0; i < n; i++) for (int k = 0; k < n; k++) for (int d = 0; d < 8; d++) {
            double a = d * Math.PI / 4, score = 0;
            boolean in = true;
            for (int s = 1; s <= 10 && in; s++) {
                int x = i + (int) Math.round(Math.sin(a) * s), z = k + (int) Math.round(Math.cos(a) * s);
                in = x >= 0 && z >= 0 && x < n && z < n;
                if (in) score += h[i][k] - h[x][z] - (h[x][z] < 64 ? 12 : 0);
            }
            if (in && score > best) {
                best = score;
                at = new double[]{(i - n / 2) * step + 0.5, (k - n / 2) * step + 0.5, -Math.toDegrees(a)};
            }
        }
        LOG.info("Shots: glide from {}, a mean drop of {}", at, best / 10);
        return at;
    }

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        var me = mc.player.getUUID();
        if (tick == 5) {
            mc.options.renderDistance().set(12);
            mc.options.guiScale().set(2);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.resizeDisplay();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(me);
                ServerLevel level = p.serverLevel();
                level.setDayTime(3000);
                double[] at = cliff(level);
                heading = (float) at[2];
                BlockPos col = BlockPos.containing(at[0], 0, at[1]);
                level.getChunk(col);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, col.getX(), col.getZ());
                Forms.set(p, Optional.of(flier(me)));
                p.setGameMode(GameType.SURVIVAL);
                p.teleportTo(level, at[0], y, at[1], heading, 8);
                var c = Primordia.CREATURE.get().create(level);
                if (c != null) {
                    c.setGenome(flier(UUID.randomUUID()));
                    c.moveTo(at[0] + 1.5, y, at[1] + 1.5);
                    c.tame(p);
                    level.addFreshEntity(c);
                }
                placed = true;
            });
        }
        if (!placed) return false;
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        if (tick == BEGIN - 10) film();
        if (tick == BEGIN - 10) mc.player.connection.sendCommand("tick rate 5");
        int t = tick - BEGIN;
        if (t == 300 || t == 370) mc.options.setCameraType(t == 300 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        if (t < 0) return false;
        var p = mc.player;
        int ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
        double high = p.getY() - ground;
        float pitch = 8, turn = 0;
        if (t > 50) turn = 55;
        if (t > 95) turn = -35;
        if (t > 140) turn = 0;
        if (t > 150 && t <= 185) pitch = high > 16 ? 48 : -20;
        if (t > 185 && t <= 225) pitch = -38;
        if (t > 260 && high < 9) pitch = 2;
        p.setYRot(p.getYRot() + Mth.clamp(Mth.wrapDegrees(heading + turn - p.getYRot()) * 0.15f, -5, 5));
        p.setXRot(p.getXRot() + Mth.clamp((pitch - p.getXRot()) * 0.18f, -6, 6));
        mc.options.keyUp.setDown(t < 20);
        mc.options.keyJump.setDown(t >= 8 && t < 10 || t >= 14 && t < 16 || t >= 228 && t < 230 || t >= 246 && t < 248);
        mc.options.keyDown.setDown(t > 260 && high < 5 && !p.onGround());
        filmed = t;
        share = 0;
        if (t % 10 == 0) LOG.info("Shots: glide {}: {}, {} over the ground, companion {}", t, WingsClient.devState(), String.format("%.1f", high),
                mc.level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(60)).stream().map(c -> String.format("%.1f off, gliding %s", c.distanceTo(p), c.isGliding())).toList());
        landed = t > 60 && p.onGround() ? landed + 1 : 0;
        return landed > 25 || t > LONGEST;
    }
}
