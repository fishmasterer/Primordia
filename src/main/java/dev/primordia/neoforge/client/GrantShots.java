package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Grants;
import dev.primordia.neoforge.client.moment.GrantMoment;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.data.Evolution;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TimeSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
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
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Development only, {@code -Pshots=grants}: wins each land's arena in a real world and films how its apex's move is given, on a clock that
 * moves 1/24 s for each frame drawn, so a slow machine makes a smooth film. Needs ffmpeg. {@code FILM_OUT} is a folder. The scenes come from
 * its file {@code cmd}, a line each ({@code SWAMP friend}, {@code HILLS beaten}); it waits for more until a line says {@code quit}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GrantShots {
    private GrantShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    static final boolean ON = "grants".equals(System.getProperty("primordia.shots"));
    private static final int FPS = 24;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("FILM_OUT", "/tmp/film"));

    private enum Step { WAITS, ENTERS, FIGHTS, PLAYS, LEAVES }

    private static Step step = Step.WAITS;
    private static boolean asked, friend;
    private static int tick, since, done, frame = -1;
    private static String name;
    private static volatile boolean ready;
    private static volatile dev.primordia.neoforge.entity.CreatureEntity soul;
    private static volatile net.minecraft.world.phys.Vec3 home;
    private static volatile List<Genome> kin = List.of();
    private static TimeSource.NanoTimeSource real;
    private static final AtomicLong clock = new AtomicLong();
    private static Process ffmpeg;
    private static OutputStream pipe;
    private static ByteBuffer px;
    private static byte[] row;

    private static void to(Step s) {
        step = s;
        since = 0;
        LOG.info("Grants: {} {}", name, s);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (!asked) {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            if (!(mc.screen instanceof TitleScreen)) return;
            asked = true;
            mc.getWindow().setWindowed(1280, 720);
            mc.resizeDisplay();
            mc.options.renderDistance().set(8);
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            mc.options.pauseOnLostFocus = false;
            mc.options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            String world = "film-grants-" + System.currentTimeMillis();
            mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(918916, true, false), ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), null);
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null) return;
        tick++;
        since++;
        if (mc.screen != null && step != Step.PLAYS) mc.setScreen(null);
        var me = mc.player.getUUID();
        if (tick == 60) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            Forms.set(p, Optional.of(BefriendShots.body("starter", 7)));
            home = p.position();
            kin = List.of(PartyShots.people(server.overworld(), Biomes.DESERT, 11), PartyShots.people(server.overworld(), Biomes.SAVANNA, 23));
            ready = true;
        });
        if (!ready || tick < 140) return;
        switch (step) {
            case WAITS -> {
                if (since % 10 != 0) return;
                List<String> lines;
                try {
                    lines = Files.exists(OUT.resolve("cmd")) ? Files.readAllLines(OUT.resolve("cmd")) : List.of();
                } catch (IOException x) {
                    return;
                }
                if (done >= lines.size()) return;
                String line = lines.get(done++).trim();
                if (line.equals("quit")) {
                    mc.stop();
                    return;
                }
                String[] w = line.split(" ");
                friend = w[1].equals("friend");
                name = w[0].toLowerCase(Locale.ROOT) + "-" + w[1];
                boolean f = friend;
                if (w[0].equals("NETHER")) {
                    server.execute(() -> {
                        ServerPlayer p = server.getPlayerList().getPlayer(me);
                        var d = Evolution.get(p);
                        Evolution.set(p, d.withGoals(d.goals().withNether(dev.primordia.neoforge.stage.CreatureProgress.Goals.NetherLair.NONE)));
                        p.setHealth(p.getMaxHealth());
                        soul = Grants.forTestsNether(p);
                    });
                    to(Step.ENTERS);
                    return;
                }
                var land = ApexDesigns.Lair.valueOf(w[0]);
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(me);
                    var d = Evolution.get(p);
                    Evolution.set(p, d.withGoals(d.goals().withHunts(dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts.NONE)));
                    p.setHealth(p.getMaxHealth());
                    LOG.info("Grants: {}", Grants.forTestsBegin(List.of(p), land, ApexDesigns.load(server.overworld(), land.design), kin, f));
                });
                to(Step.ENTERS);
            }
            case ENTERS -> {
                if (name.startsWith("nether")) {
                    if (since > 160 && soul != null && mc.level.dimension() == net.minecraft.world.level.Level.NETHER) to(Step.FIGHTS);
                } else if (since % 10 == 0) server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(me);
                    if (Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT) mc.execute(() -> { if (step == Step.ENTERS) to(Step.FIGHTS); });
                });
                if (since > 1600) to(Step.LEAVES);
            }
            case FIGHTS -> {
                if (since == 50) {
                    boolean f = friend, nether = name.startsWith("nether");
                    server.execute(() -> {
                        ServerPlayer p = server.getPlayerList().getPlayer(me);
                        if (nether) Grants.forTestsNetherWin(p, soul, f);
                        else Grants.forTestsWin(List.of(p));
                    });
                }
                if (GrantMoment.on()) {
                    roll(mc);
                    to(Step.PLAYS);
                }
                if (since > 400) to(Step.LEAVES);
            }
            case PLAYS -> { if (!GrantMoment.on() && since > 10) { cut(); to(Step.LEAVES); } }
            case LEAVES -> {
                if (since == 5) server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(me);
                    if (soul == null) Arenas.leave(p);
                    else {
                        soul.discard();
                        soul = null;
                        p.teleportTo(server.overworld(), home.x, home.y, home.z, 0, 0);
                    }
                });
                if (since == 100) to(Step.WAITS);
            }
        }
    }

    private static void roll(Minecraft mc) {
        try {
            Files.createDirectories(OUT);
            int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
            px = BufferUtils.createByteBuffer(w * h * 4);
            row = new byte[w * h * 4];
            ffmpeg = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", w + "x" + h, "-r", "" + FPS, "-i", "-", "-vf", "vflip",
                    "-c:v", "libx264", "-preset", "ultrafast", "-crf", "12", "-pix_fmt", "yuv420p", OUT.resolve(name + ".mkv").toString()).redirectOutput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            pipe = ffmpeg.getOutputStream();
        } catch (IOException x) {
            throw new java.io.UncheckedIOException(x);
        }
        frame = 0;
        real = Util.timeSource;
        clock.set(real.getAsLong());
        Util.timeSource = clock::get;
    }

    private static void cut() {
        LOG.info("Grants: {} is {} frames", name, frame);
        frame = -1;
        Util.timeSource = real;
        try {
            pipe.close();
            ffmpeg.waitFor();
        } catch (IOException | InterruptedException x) {
            LOG.error("Grants", x);
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post e) {
        if (!ON || frame < 0) return;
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
        clock.addAndGet(1_000_000_000L / FPS);
    }
}
