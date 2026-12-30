package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.debug.PoolScenes;
import dev.primordia.neoforge.debug.PoolScenes.Reward;
import dev.primordia.neoforge.tidepool.DriftFood;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.TimeSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * {@code -Pshots=joy}: films a Spawnling's rewards and the zoom-out test, on and off, times frames with it on and off, then takes the pictures of
 * the small creature's view and the Creatures screen. The clock moves 1/30 s for each frame drawn, so a slow machine films smoothly.
 * Needs ffmpeg. {@code JOY_OUT} is where films go, with a list of the sounds beside each; {@code JOY_PARTS} (rewards,zoom,small,arena,creatures,bossbars,bodies) what to do.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class JoyShots {
    private JoyShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    static final boolean ON = "joy".equals(System.getProperty("primordia.shots"));
    private static final Path OUT = Path.of(System.getenv().getOrDefault("JOY_OUT", "/tmp/joy"));
    private static final List<String> PARTS = List.of(System.getenv().getOrDefault("JOY_PARTS", "rewards,small,arena,creatures,bodies").split(","));
    private static final int FPS = 30;
    private static int part, from;

    static void tick(Minecraft mc, int tick) {
        if (mc.getSingleplayerServer() == null) return;
        if (part >= PARTS.size()) {
            mc.stop();
            return;
        }
        int t = tick - from;
        boolean over;
        try {
            over = t > 3000 || switch (PARTS.get(part)) {
                case "rewards" -> rewards(mc, t);
                case "zoom" -> zoom(mc, t);
                case "small" -> small(mc, t);
                case "arena" -> arena(mc, t);
                case "creatures" -> CreaturesShots.run(mc, t);
                case "bodies" -> JobBodyShots.run(mc, t);
                case "bossbars" -> BossBarShots.run(mc, t);
                default -> true;
            };
        } catch (RuntimeException broken) { // the rest is still worth seeing
            LOG.error("Joy: {} failed at tick {}", PARTS.get(part), t, broken);
            if (frame >= 0) cut();
            over = true;
        }
        if (!over) return;
        LOG.info("Joy: {} done", PARTS.get(part));
        part++;
        from = tick + 1;
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException x) {
                LOG.error("Joy: a scene", x);
            }
        });
    }

    /** Digs the pool and puts a hatchling in it. True once the eyes are used to the water. */
    private static boolean pool(Minecraft mc, int t) {
        if (t == 10) {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getWindow().setWindowed(1280, 720);
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            mc.options.pauseOnLostFocus = false;
            mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
            server(mc, p -> {
                p.serverLevel().setDayTime(6000);
                p.setGameMode(GameType.CREATIVE);
                p.teleportTo(p.serverLevel(), PoolShots.AT.getX(), PoolShots.AT.getY() + 3, PoolShots.AT.getZ(), Set.of(), 0, 30);
            });
        }
        if (t == 50) server(mc, p -> PoolShots.dig(p.serverLevel()));
        if (t == 90) server(mc, p -> {
            if (!TidePool.startInSea(p, PoolShots.AT)) LOG.warn("Joy: no pool to start in");
            PoolShots.grow(p, 0);
        });
        return t >= 330;
    }

    // ---- the rewards --------------------------------------------------------------------------------------------------

    private static Entity goal;

    /** Swims this client's own body at the nearest thing worth eating, with the game's own keys. */
    private static void swim(Minecraft mc, boolean on) {
        LocalPlayer p = mc.player;
        goal = null;
        if (on) {
            double most = 14;
            for (Entity e : mc.level.entitiesForRendering()) {
                boolean food = e instanceof DriftMorsel, prey = e instanceof MicroSwimmer m && !m.isMate() && m.isAlive() && m.kind() == Kind.GRAZER;
                double far = e.distanceTo(p) + (prey ? 3 : 0);
                if (!food && !prey || far > most) continue;
                most = far;
                goal = e;
            }
        }
        mc.options.keyUp.setDown(goal != null);
        mc.options.keySprint.setDown(goal != null);
        if (goal == null) return;
        Vec3 to = goal.getBoundingBox().getCenter().subtract(p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z)), pitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        p.setYRot(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) * 0.3f);
        p.setXRot(Mth.clamp(p.getXRot() + (pitch - p.getXRot()) * 0.3f, -70, 70));
        if (goal instanceof MicroSwimmer && to.length() < 1.6 && p.getAttackStrengthScale(0) >= 1) {
            mc.gameMode.attack(p, goal);
            p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
    }

    private static void scene(Minecraft mc, Reward scene) {
        server(mc, p -> PoolScenes.set(p, scene));
    }

    private static boolean rewards(Minecraft mc, int t) {
        if (!pool(mc, t)) return false;
        int s = t - 330;
        if (s == 0) scene(mc, Reward.BITES);
        if (s == 10) film(mc, "rewards");
        if (s >= 10) swim(mc, true);
        if (s >= 10 && s < 230 && TidePoolRules.step(ClientState.spawnling.growth()) == 1 && first++ == 7) shot(mc, "joy-1-first-step");
        if (s == 229) LOG.info("Joy: {} growth after the bites", ClientState.spawnling.growth());
        // Bigger, with spikes: a school to hunt, and a hunter that thinks better of it.
        if (s == 230) scene(mc, Reward.SCHOOL);
        if (s == 400) scene(mc, Reward.HUNTER);
        if (s == 440) server(mc, p -> p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(12), m -> m.kind() == Kind.HUNTER).forEach(m -> m.drivenOff(p)));
        if (s == 446) shot(mc, "joy-2-driven-off");
        if (s == 560) scene(mc, Reward.WEEDS);
        if (s == 584) server(mc, p -> DriftFood.shake(p, PoolScenes.WEED));
        // The light of a glowing morsel, from afar and then eaten.
        if (s == 680) scene(mc, Reward.GLOW);
        if (s == 700) shot(mc, "joy-3-glow-from-afar");
        // The last bite before a step.
        if (s == 830) scene(mc, Reward.STEP);
        if (s > 840 && s < 940 && TidePoolRules.step(ClientState.spawnling.growth()) == 4 && stepped++ == 7) shot(mc, "joy-4-growth-step");
        if (s < 960) return false;
        cut();
        swim(mc, false);
        server(mc, PoolScenes::empty);
        return true;
    }

    private static int first, stepped;

    // ---- the zoom-out test --------------------------------------------------------------------------------------------

    /** The same growth step from the same place, with the test off and then on; then how long frames take either way. */
    private static boolean zoom(Minecraft mc, int t) {
        if (part == 0 && !pool(mc, t)) return false;
        int s = part == 0 ? t - 330 : t, take = s / 260, u = s % 260;
        if (take < 2) {
            if (u == 0) {
                PrimordiaClientConfig.POOL_ZOOM.set(take == 1);
                mc.options.hideGui = true;
                server(mc, p -> {
                    PoolScenes.empty(p);
                    p.setGameMode(GameType.CREATIVE);
                    PoolShots.grow(p, 0);
                });
            }
            if (u == 90) {
                shot(mc, "zoom-" + (take == 0 ? "off" : "on") + "-1-hatchling");
                film(mc, take == 0 ? "zoom-off" : "zoom-on");
            }
            if (u == 130) server(mc, p -> {
                var at = p.position();
                TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(1) - 6));
                DriftFood.eat(p, false);
                p.teleportTo(at.x, at.y, at.z);
            });
            if (u == 225) {
                shot(mc, "zoom-" + (take == 0 ? "off" : "on") + "-2-grown");
                cut();
            }
            return false;
        }
        // Frames against the real clock, on this machine: off, on, off, on.
        int v = s - 520, turn = v / 160, w = v % 160;
        if (turn < 4) {
            if (w == 0) {
                PrimordiaClientConfig.POOL_ZOOM.set(turn % 2 == 1);
                server(mc, p -> PoolShots.grow(p, 0));
            }
            if (w == 60) {
                frames = 0;
                began = System.nanoTime();
            }
            if (w == 159) LOG.info("Joy: zoom {}: {} frames, {} ms each", turn % 2 == 1 ? "on" : "off", frames, String.format("%.2f", (System.nanoTime() - began) / 1e6 / Math.max(1, frames)));
            return false;
        }
        PrimordiaClientConfig.POOL_ZOOM.set(false);
        mc.options.hideGui = false;
        server(mc, p -> {
            p.setInvulnerable(false);
            p.teleportTo(p.serverLevel(), 0, -60, 0, Set.of(), 180, 8);
        });
        return true;
    }

    private static int frames;
    private static long began;

    // ---- a small creature on land -------------------------------------------------------------------------------------

    /** The view of a small body among ferns and tall grass: through its eyes, reared up, and from behind. */
    private static boolean small(Minecraft mc, int t) {
        switch (t) {
            case 5 -> {
                mc.getWindow().setWindowed(1708, 960);
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                mc.player.connection.sendCommand("time set 2000");
                server(mc, p -> {
                    if (!PoolScenes.smallCreature(p, new BlockPos(40, -60, 40))) LOG.warn("Joy: no creature");
                });
            }
            case 90 -> LOG.info("Joy: the small body's eyes are {} up", mc.player.getEyeHeight());
            case 100 -> shot(mc, "small-1-through-ferns");
            case 105 -> LookoutClient.LOOKOUT.setDown(true);
            case 135 -> shot(mc, "small-2-reared-up");
            case 136 -> LookoutClient.LOOKOUT.setDown(false);
            case 140 -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            case 170 -> shot(mc, "small-3-from-behind");
            case 171 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                return true;
            }
            default -> { }
        }
        return false;
    }

    // ---- the compass in an arena ---------------------------------------------------------------------------------------

    private static int there = -1;

    /** Apexes' bars on a phone, and the compass that makes room for them in an arena: before, going, gone, and back. */
    private static boolean arena(Minecraft mc, int t) {
        if (t == 5) {
            mc.getWindow().setWindowed(1600, 720); // a phone held sideways
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
            Touch.shown = true;
            mc.options.keyUp.setDown(false);
            server(mc, p -> LOG.info("Joy: to an arena: {}", dev.primordia.neoforge.arena.Arenas.visit(p, dev.primordia.core.arena.ArenaLand.GROVE)));
        }
        if (there < 0 && mc.screen == null && dev.primordia.neoforge.arena.ArenaLevel.is(mc.level)) there = t;
        if (there < 0) {
            if (t < 900) return false;
            LOG.warn("Joy: no arena");
            Touch.shown = false;
            return true;
        }
        int s = t - there;
        if (s == 100) shot(mc, "arena-1-compass");
        if (s == 101) film(mc, "arena");
        if (s == 125) BossBarShots.two(mc);
        if (s == 128) shot(mc, "arena-2-going");
        if (s == 165) shot(mc, "arena-3-bars-phone");
        if (s == 170) mc.gui.getBossOverlay().reset();
        if (s == 200) shot(mc, "arena-4-back");
        if (s == 201) {
            cut();
            server(mc, dev.primordia.neoforge.arena.Arenas::leaves);
        }
        if (s < 202 || dev.primordia.neoforge.arena.ArenaLevel.is(mc.level) && s < 400) return false;
        Touch.shown = false;
        return true;
    }

    private static void shot(Minecraft mc, String name) {
        DevShots.shot(mc, name);
    }

    // ---- the film -----------------------------------------------------------------------------------------------------

    private static int frame = -1;
    private static TimeSource.NanoTimeSource real;
    private static volatile long clock;
    private static Process ffmpeg;
    private static OutputStream pipe;
    private static PrintWriter log;
    private static ByteBuffer px;
    private static byte[] row;
    private static boolean listening;

    private static void film(Minecraft mc, String name) {
        try {
            Files.createDirectories(OUT);
            int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
            px = BufferUtils.createByteBuffer(w * h * 4);
            row = new byte[w * h * 4];
            ffmpeg = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", w + "x" + h, "-r", "" + FPS, "-i", "-", "-vf", "vflip",
                    "-c:v", "libx264", "-preset", "veryfast", "-crf", "16", "-pix_fmt", "yuv420p", OUT.resolve(name + ".mp4").toString()).redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            pipe = ffmpeg.getOutputStream();
            log = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")));
        } catch (IOException x) {
            throw new java.io.UncheckedIOException(x);
        }
        if (!listening) mc.getSoundManager().addListener(new Ears());
        listening = true;
        frame = 0;
        real = Util.timeSource;
        clock = real.getAsLong();
        Util.timeSource = () -> clock;
        LOG.info("Joy: rolling {}", name);
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post e) {
        if (!ON) return;
        frames++;
        if (frame < 0) return;
        Minecraft mc = Minecraft.getInstance();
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
        frame++;
        clock += 1_000_000_000L / FPS;
    }

    private static void cut() {
        LOG.info("Joy: cut after {} frames", frame);
        frame = -1;
        Util.timeSource = real;
        log.close();
        try {
            pipe.close();
            ffmpeg.waitFor();
        } catch (IOException | InterruptedException x) {
            LOG.error("Joy: the film", x);
        }
    }

    private static final class Ears implements SoundEventListener {
        @Override
        public void onPlaySound(SoundInstance s, WeighedSoundEvents w, float range) {
            if (frame < 0) return;
            LocalPlayer p = Minecraft.getInstance().player;
            double far = s.isRelative() || p == null ? 0 : Math.sqrt(p.distanceToSqr(s.getX(), s.getY(), s.getZ()));
            log.println(frame + "\t" + s.getSound().getPath() + "\t" + s.getVolume() * (Float.isInfinite(range) || range <= 0 ? 1 : Math.max(0, 1 - far / range)) + "\t" + s.getPitch() + "\t" + s.isLooping());
        }
    }
}
