package dev.primordia.neoforge.client.moment;

import com.mojang.logging.LogUtils;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.start.StartWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TimeSource;
import net.minecraft.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Development only, {@code -Pshots=film}: films both openings in a real start valley. The game's clock moves 1/24 s for each frame
 * drawn, so a slow machine makes a smooth film. Needs ffmpeg. Beside each film is a list of every frame and every sound the
 * game asked for, to lay the sound from. {@code FILM_SEED}, {@code FILM_OUT} and {@code FILM_SCENES} (land,sea) change what it does.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class FilmShots {
    private static final Logger LOG = LogUtils.getLogger();
    public static final boolean ON = "film".equals(System.getProperty("primordia.shots"));
    private static final int FPS = 24, WAIT = 500;
    private static final long SEED = Long.parseLong(System.getenv().getOrDefault("FILM_SEED", "918916"));
    private static final Path OUT = Path.of(System.getenv().getOrDefault("FILM_OUT", "/tmp/film"));
    private static final String[] SCENES = System.getenv().getOrDefault("FILM_SCENES", "land,sea").split(",");

    private static int scene, tick, frame = -1, after, leaving;
    private static boolean asked, seen;
    private static BlockPos nest;
    private static TimeSource.NanoTimeSource real;
    private static final AtomicLong clock = new AtomicLong();
    private static Process ffmpeg;
    private static OutputStream pipe;
    private static PrintWriter log;
    private static ByteBuffer px;
    private static byte[] row;
    private static final Map<SoundInstance, Integer> live = new IdentityHashMap<>();
    private static int sounds;
    private static boolean listening;

    private static boolean land() { return SCENES[scene].equals("land"); }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (leaving > 0) {
            if (--leaving == 0) {
                mc.level.disconnect();
                mc.disconnect();
                mc.setScreen(new TitleScreen());
                asked = false;
            }
            return;
        }
        if (scene >= SCENES.length) {
            mc.stop();
            return;
        }
        if (!asked) {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            if (!(mc.screen instanceof TitleScreen)) return;
            asked = true;
            tick = 0;
            mc.getWindow().setWindowed(1280, 720);
            mc.resizeDisplay();
            mc.options.renderDistance().set(14);
            mc.options.pauseOnLostFocus = false;
            mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            String name = "film-" + SCENES[scene];
            mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(SEED, true, false), ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), null);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null) return;
        if (!listening) {
            listening = true;
            mc.getSoundManager().addListener(new Ears());
        }
        tick++;
        if (mc.screen != null && tick < WAIT) mc.setScreen(null);
        var me = mc.player.getUUID();
        if (tick == 20) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            ServerLevel level = p.serverLevel();
            var v = StartWorld.valley(level).orElseThrow();
            level.getChunk(v.nest().x() >> 4, v.nest().z() >> 4);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, v.nest().x(), v.nest().z());
            nest = new BlockPos(v.nest().x(), y, v.nest().z());
            level.setBlock(nest, Primordia.NEST.get().defaultBlockState(), 3);
            level.setDayTime(land() ? 23600 : 22700);
            if (!land()) for (var i : new net.minecraft.world.item.Item[]{Items.WOODEN_PICKAXE, Items.BREAD, Items.OAK_BOAT, Items.LEATHER, Items.APPLE, Items.WOODEN_AXE}) p.getInventory().add(new ItemStack(i));
            // Beside the Nest on ground as high, with the great bones behind it if that can be.
            double ax = nest.getX() - v.site().x(), az = nest.getZ() - v.site().z(), a = Math.atan2(az, ax);
            double bx = nest.getX() + 0.5, bz = nest.getZ() + 3, best = 1e9;
            for (int i = 0; i < 16; i++) {
                double b = a + Math.PI * 2 * i / 16, x = nest.getX() + 0.5 + Math.cos(b) * 2.6, z = nest.getZ() + 0.5 + Math.sin(b) * 2.6;
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
                double bad = Math.abs(h - y) * 10 + Math.min(i, 16 - i);
                if (bad < best) { best = bad; bx = x; bz = z; }
            }
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(bx), (int) Math.floor(bz));
            float yaw = (float) Math.toDegrees(Math.atan2(-(nest.getX() + 0.5 - bx), nest.getZ() + 0.5 - bz));
            p.teleportTo(level, bx, h, bz, Set.of(), yaw, 10);
            LOG.info("Film: {} nest {} site {} beach {} stood {} {} {} sea '{}'", SCENES[scene], nest, v.site(), v.beach(), bx, h, bz, dev.primordia.neoforge.tidepool.TidePool.seaBlocked(level, nest));
        });
        if (tick == WAIT) {
            PrimordiaClientConfig.OPENING_SEEN.set(false);
            start(mc);
        }
        if (tick == WAIT + 12) server.execute(() -> NestBlock.chooseHatch(server.getPlayerList().getPlayer(me), nest, !land(), Opening.Length.FULL));
    }

    private static double playing() { return land() ? SleepClient.playing() : OpeningClient.playing(); }

    private static void start(Minecraft mc) {
        try {
            Files.createDirectories(OUT);
            int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
            px = BufferUtils.createByteBuffer(w * h * 4);
            row = new byte[w * h * 4];
            ffmpeg = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", w + "x" + h, "-r", "" + FPS, "-i", "-", "-vf", "vflip",
                    "-c:v", "libx264", "-preset", "ultrafast", "-crf", "10", "-pix_fmt", "yuv420p", OUT.resolve(SCENES[scene] + "-raw.mkv").toString()).redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            pipe = ffmpeg.getOutputStream();
            log = new PrintWriter(Files.newBufferedWriter(OUT.resolve(SCENES[scene] + ".tsv")));
        } catch (IOException x) {
            throw new java.io.UncheckedIOException(x);
        }
        frame = 0;
        after = 0;
        seen = false;
        live.clear();
        real = Util.timeSource;
        clock.set(real.getAsLong());
        Util.timeSource = clock::get;
        LOG.info("Film: rolling {}", SCENES[scene]);
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post e) {
        if (!ON || frame < 0) return;
        Minecraft mc = Minecraft.getInstance();
        double t = playing();
        if (t >= 0 && !seen) {
            seen = true;
            if (land()) LOG.info("Film: giant {} share {} hand {}", SleepMoment.stage().walk() != null, SleepMoment.stage().share(), SleepMoment.stage().hand());
        }
        com.mojang.blaze3d.systems.RenderSystem.bindTexture(mc.getMainRenderTarget().getColorTextureId());
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        px.clear();
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
        px.get(0, row);
        try {
            pipe.write(row);
        } catch (IOException x) {
            throw new java.io.UncheckedIOException(x);
        }
        var cam = mc.gameRenderer.getMainCamera();
        var at = cam.getPosition();
        log.printf(Locale.ROOT, "F\t%d\t%.3f\t%.2f\t%.2f\t%.2f\t%.1f%n", frame, t, at.x, at.y, at.z, cam.getYRot());
        for (var s : List.copyOf(live.keySet())) {
            boolean on = mc.getSoundManager().isActive(s) && !(s instanceof TickableSoundInstance k && k.isStopped());
            log.printf(Locale.ROOT, "V\t%d\t%d\t%.4f\t%.4f\t%.2f\t%.2f\t%.2f%n", frame, live.get(s), on ? s.getVolume() : 0, s.getPitch(), s.getX(), s.getY(), s.getZ());
            if (!on) live.remove(s);
        }
        if (frame % 100 == 0) LOG.info("Film: frame {} at {}", frame, t);
        frame++;
        clock.addAndGet(1_000_000_000L / FPS);
        if (seen && t < 0) after++;
        if (after > FPS * 2 || frame > FPS * 95) stop();
    }

    private static void stop() {
        LOG.info("Film: cut after {} frames, scene seen {}", frame, seen);
        frame = -1;
        Util.timeSource = real;
        log.close();
        try {
            pipe.close();
            ffmpeg.waitFor();
        } catch (IOException | InterruptedException x) {
            LOG.error("Film", x);
        }
        scene++;
        leaving = 20;
    }

    private static final class Ears implements SoundEventListener {
        @Override
        public void onPlaySound(SoundInstance s, WeighedSoundEvents w, float range) {
            if (frame < 0) return;
            int id = ++sounds;
            log.printf(Locale.ROOT, "S\t%d\t%d\t%s\t%s\t%.4f\t%.4f\t%.2f\t%.2f\t%.2f\t%s\t%s\t%.1f%n", frame, id, s.getLocation(), s.getSound().getPath(), s.getVolume(), s.getPitch(),
                    s.getX(), s.getY(), s.getZ(), s.isRelative(), s.isLooping(), Float.isInfinite(range) ? 0 : range);
            if (s instanceof TickableSoundInstance) live.put(s, id);
        }
    }
}
