package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.StreamSupport;

/**
 * Development only, {@code -Pshots=live}: one run of the real game that is led from outside, so that what is seen can decide what comes next. It reads
 * the file {@code LIVE_CMD} (default {@code /tmp/live/cmd}) as lines are added to it, and does one after another; the log says {@code Live: done n} for each.
 * <pre>
 * world flat|normal name [seed] [survival]   a new world        quit                     the end
 * /anything                                  a command          wait ticks
 * shot name                                  a picture          film name count every    that many pictures, so many ticks apart
 * size w h scale                             the window         cam first|back|front     the view
 * look yaw pitch, at x y z                   where to look      near type-or-name        look at the nearest such entity
 * hold|free|tap key.name                     a control          keys code                a key on the open screen (GLFW number)
 * click x y [button]                         the open screen, in parts of its size (0 to 1)
 * press words                                the button or spot of the open screen that has these words
 * hover x y, esc, gui on|off, info           the mouse, no screen, the HUD, where things stand
 * fov degrees, own words                     how wide it sees    the class Own in /tmp/live/own, loaded afresh
 * </pre>
 * Words and places go to the log, which makes it possible to tell a thing that failed from one that is not drawn.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class LiveShots {
    private LiveShots() {}

    static final boolean ON = "live".equals(System.getProperty("primordia.shots"));
    private static final Logger LOG = LogUtils.getLogger();
    private static final Path CMD = Path.of(System.getenv().getOrDefault("LIVE_CMD", "/tmp/live/cmd"));
    private static int done, wait, film, every, shot;
    private static String name = "";
    private static boolean set;
    private static final List<KeyMapping> tapped = new ArrayList<>();

    @SubscribeEvent
    static void chat(ClientChatReceivedEvent e) {
        if (ON) LOG.info("Live: chat {}", e.getMessage().getString());
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
        if (!set && mc.screen instanceof TitleScreen) {
            set = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            mc.options.renderDistance().set(8);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            LOG.info("Live: ready");
        }
        if (!set) return;
        tapped.forEach(k -> k.setDown(false));
        tapped.clear();
        if (film > 0) {
            if (shot % every == 0) {
                DevShots.shot(mc, name + "-" + String.format("%03d", shot / every));
                film--;
            }
            shot++;
            return;
        }
        if (wait-- > 0) return;
        wait = 0;
        List<String> lines;
        try {
            lines = Files.exists(CMD) ? Files.readAllLines(CMD) : List.of();
        } catch (IOException x) {
            return;
        }
        if (done >= lines.size()) return;
        String line = lines.get(done++).trim();
        try {
            act(mc, line);
        } catch (RuntimeException x) {
            LOG.error("Live: failed {}", line, x);
        }
        LOG.info("Live: done {} {}", done, line);
    }

    private static void act(Minecraft mc, String line) {
        if (line.isEmpty() || line.startsWith("#")) return;
        if (line.startsWith("/")) {
            mc.player.connection.sendCommand(line.substring(1));
            wait = 2;
            return;
        }
        String[] w = line.split(" ");
        String rest = line.substring(w[0].length()).trim();
        switch (w[0]) {
            case "world" -> world(mc, w);
            case "quit" -> mc.stop();
            case "wait" -> wait = Integer.parseInt(w[1]);
            case "shot" -> { DevShots.shot(mc, w[1]); wait = 1; }
            case "film" -> { name = w[1]; film = Integer.parseInt(w[2]); every = Integer.parseInt(w[3]); shot = 0; }
            case "size" -> {
                mc.getWindow().setWindowed(Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                mc.options.guiScale().set(Integer.parseInt(w[3]));
                mc.resizeDisplay();
                wait = 10;
            }
            case "cam" -> mc.options.setCameraType(switch (w[1]) { case "back" -> CameraType.THIRD_PERSON_BACK; case "front" -> CameraType.THIRD_PERSON_FRONT; default -> CameraType.FIRST_PERSON; });
            case "look" -> { mc.player.setYRot(Float.parseFloat(w[1])); mc.player.setXRot(Float.parseFloat(w[2])); wait = 1; }
            case "at" -> at(mc, new Vec3(Double.parseDouble(w[1]), Double.parseDouble(w[2]), Double.parseDouble(w[3])));
            case "near" -> StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).filter(n -> n != mc.player && says(n).contains(rest))
                    .min(Comparator.comparingDouble(n -> n.distanceTo(mc.player))).ifPresentOrElse(n -> { LOG.info("Live: at {}", says(n)); at(mc, n.getBoundingBox().getCenter()); }, () -> LOG.warn("Live: nobody is {}", rest));
            case "hold", "free", "tap" -> key(mc, w[0], w[1]);
            case "keys" -> { if (mc.screen != null) { mc.screen.keyPressed(Integer.parseInt(w[1]), 0, 0); mc.screen.keyReleased(Integer.parseInt(w[1]), 0, 0); } }
            case "click" -> click(mc, Double.parseDouble(w[1]) * mc.screen.width, Double.parseDouble(w[2]) * mc.screen.height, w.length > 3 ? Integer.parseInt(w[3]) : 0);
            case "press" -> {
                AbstractWidget b = mc.screen == null ? null : find(mc.screen, rest);
                if (b == null) LOG.warn("Live: no button says {}", rest);
                else click(mc, b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0, 0);
            }
            case "hover" -> mouse(mc, Double.parseDouble(w[1]) * mc.screen.width, Double.parseDouble(w[2]) * mc.screen.height);
            case "esc" -> mc.setScreen(null);
            case "gui" -> mc.options.hideGui = w[1].equals("off");
            case "fov" -> mc.options.fov().set(Integer.parseInt(w[1]));
            case "info" -> info(mc);
            case "own" -> own(mc, rest);
            default -> LOG.warn("Live: what is {}", line);
        }
    }

    /** For whatever the lines can't say: {@code public static void run(Minecraft, String)} of a class {@code Own} beside the file of lines, read afresh each time. */
    private static void own(Minecraft mc, String rest) {
        try {
            new java.net.URLClassLoader(new java.net.URL[]{CMD.resolveSibling("own").toUri().toURL()}, LiveShots.class.getClassLoader()).loadClass("Own").getMethod("run", Minecraft.class, String.class).invoke(null, mc, rest);
        } catch (ReflectiveOperationException | IOException x) {
            LOG.error("Live: own {}", rest, x);
        }
    }

    private static void world(Minecraft mc, String[] w) {
        if (mc.level != null) {
            mc.level.disconnect();
            mc.disconnect(new TitleScreen());
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(w[2], new LevelSettings(w[2], w.length > 4 ? GameType.SURVIVAL : GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(w.length > 3 ? Long.parseLong(w[3]) : 20261215L, w[1].equals("normal"), false),
                ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(w[1].equals("flat") ? WorldPresets.FLAT : WorldPresets.NORMAL).value().createWorldDimensions(), null);
    }

    private static String says(Entity n) {
        return n.getType().toShortString() + " \"" + n.getName().getString() + "\" " + n.getId() + " " + n.blockPosition().toShortString();
    }

    private static void at(Minecraft mc, Vec3 to) {
        mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, to);
        wait = 1;
    }

    private static void key(Minecraft mc, String how, String id) {
        for (KeyMapping k : mc.options.keyMappings) if (k.getName().equals(id)) {
            InputConstants.Key code = k.getKey();
            k.setDown(!how.equals("free"));
            if (!how.equals("free")) KeyMapping.click(code);
            if (how.equals("tap")) tapped.add(k);
            return;
        }
        LOG.warn("Live: no control {}", id);
    }

    private static void mouse(Minecraft mc, double x, double y) {
        double s = mc.getWindow().getGuiScale();
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * s, y * s);
        mc.screen.mouseMoved(x, y);
        wait = 2;
    }

    private static void click(Minecraft mc, double x, double y, int button) {
        mouse(mc, x, y);
        Screen s = mc.screen;
        LOG.info("Live: click {} {} on {}: {}", (int) x, (int) y, s.getClass().getSimpleName(), s.mouseClicked(x, y, button));
        s.mouseReleased(x, y, button);
        wait = 5;
    }

    private static AbstractWidget find(ContainerEventHandler in, String words) {
        for (GuiEventListener l : in.children()) {
            if (l instanceof AbstractWidget b && b.visible && b.getMessage().getString().contains(words)) return b;
            if (l instanceof ContainerEventHandler c && find(c, words) instanceof AbstractWidget b) return b;
        }
        return null;
    }

    private static void info(Minecraft mc) {
        var p = mc.player;
        LOG.info("Live: at {} looks {} {} health {} food {} day {} screen {}", p.position(), p.getYRot(), p.getXRot(), p.getHealth(), p.getFoodData().getFoodLevel(), mc.level.getDayTime(), mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
        if (mc.screen != null) for (GuiEventListener l : mc.screen.children()) if (l instanceof AbstractWidget b) LOG.info("Live: button \"{}\" {} {} {} {} {}", b.getMessage().getString(), b.getX(), b.getY(), b.getWidth(), b.getHeight(), b.active);
        StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).filter(n -> n != p && n.distanceTo(p) < 64).sorted(Comparator.comparingDouble(n -> n.distanceTo(p))).limit(25).forEach(n -> LOG.info("Live: near {}", says(n)));
    }
}
