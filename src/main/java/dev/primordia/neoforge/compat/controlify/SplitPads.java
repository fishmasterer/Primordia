package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.controller.input.GamepadInputs;
import dev.isxander.controlify.utils.ToastUtils;
import dev.primordia.core.pad.PadSeats;
import dev.primordia.core.pad.PadShare;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Splitscreen: several games side by side on one computer, each with its own controller. Controlify alone lets every window
 * turn to whichever controller was pressed last. While another window is open, this one keeps the controller first used in it
 * and goes on reading it when it isn't in front. {@link PadShare} has the rules; {@code ControlifyMixin} asks.
 */
public final class SplitPads {
    private SplitPads() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static PadShare share;
    private static boolean broken;
    private static final Map<ControllerEntity, String> IDS = new WeakHashMap<>();
    /** The player's own out of focus setting, put back when the other windows are gone; null while it is as they left it. */
    private static Boolean unfocused;
    private static String told;

    private static PadShare share() {
        if (share == null && !broken) try {
            PadSeats seats = new PadSeats(Path.of(System.getProperty("java.io.tmpdir"), "primordia-controllers"));
            Runtime.getRuntime().addShutdownHook(new Thread(seats::close));
            share = new PadShare(seats);
        } catch (java.io.IOException | RuntimeException e) {
            broken = true;
            LOG.warn("Splitscreen windows can't share out controllers", e);
        }
        return PrimordiaConfig.get(PrimordiaClientConfig.OWN_CONTROLLER) ? share : null;
    }

    /**
     * What a controller is called in every window. Two alike have the same id in Controlify but for the order each game found
     * them in, so the place it is plugged in at goes first.
     */
    private static String id(ControllerEntity c) {
        return IDS.computeIfAbsent(c, k -> {
            try {
                // SDL comes inside Controlify's jar, out of the compiler's sight. GLFW's controllers have no jid.
                Object jid = k.info().ucid().getClass().getMethod("jid").invoke(k.info().ucid());
                Object path = Class.forName("dev.isxander.sdl3java.api.joystick.SdlJoystick", true, Controlify.class.getClassLoader())
                        .getMethod("SDL_GetJoystickPathForID", jid.getClass()).invoke(null, jid);
                if (path != null && !path.toString().isEmpty()) return path.toString();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOG.debug("No path for controller {}", k.uid(), e);
            }
            return k.uid();
        });
    }

    private static boolean pressed(ControllerEntity c) {
        return c.input().map(i -> i.stateNow().isGivingInput()).orElse(false);
    }

    private static List<ControllerEntity> connected(Controlify controlify) {
        return controlify.getControllerManager().map(m -> m.getConnectedControllers()).orElse(List.of());
    }

    /** The controller Controlify turns to when it wants this one: that, the one it had, or none. */
    public static ControllerEntity choose(Controlify controlify, ControllerEntity wanted) {
        PadShare s = share();
        if (wanted == null || s == null) return wanted;
        List<ControllerEntity> here = connected(controlify);
        boolean mineHere = here.stream().anyMatch(c -> id(c).equals(s.mine()));
        if (s.mayUse(id(wanted), pressed(wanted), mineHere, Minecraft.getInstance().isWindowActive())) return wanted;
        return controlify.getCurrentController().filter(here::contains).filter(c -> id(c).equals(s.mine())).orElse(null);
    }

    /** At the start of each tick. */
    static void tick() {
        Controlify controlify = Controlify.instance();
        if (controlify.getControllerManager().isEmpty()) return;
        PadShare s = share();
        ControllerEntity now = controlify.getCurrentController().orElse(null);
        boolean uses = now != null && controlify.currentInputMode().isController();
        if (s != null) {
            boolean may = s.tick(uses ? id(now) : null);
            // One this window never used was only the first Controlify found: it may be for another window.
            if (now != null && s.split() && (!may || !id(now).equals(s.mine()))) controlify.setCurrentController(null, true);
            // Plugged in again, it is this window's still, whichever is in front.
            if (s.split() && s.mine() != null && controlify.getCurrentController().isEmpty())
                connected(controlify).stream().filter(c -> id(c).equals(s.mine())).findFirst().ifPresent(c -> controlify.setCurrentController(c, true));
            if (now != null && s.letGo(bothSticks(now), Minecraft.getInstance().isWindowActive())) controlify.setCurrentController(null, true);
        }
        boolean split = s != null && s.split();
        var settings = controlify.config().getSettings().globalSettings();
        if (split && unfocused == null) {
            unfocused = settings.outOfFocusInput;
            settings.outOfFocusInput = true;
        } else if (!split && unfocused != null) {
            settings.outOfFocusInput = unfocused;
            unfocused = null;
        }
        String mine = split ? s.mine() : null;
        if (mine != null && !mine.equals(told)) ToastUtils.sendToast(Component.translatable("primordia.ui.pad.own.title"), Component.translatable("primordia.ui.pad.own"), true);
        told = mine;
    }

    private static boolean bothSticks(ControllerEntity c) {
        return c.input().map(i -> i.stateNow().isButtonDown(GamepadInputs.LEFT_STICK_BUTTON) && i.stateNow().isButtonDown(GamepadInputs.RIGHT_STICK_BUTTON)).orElse(false);
    }
}
