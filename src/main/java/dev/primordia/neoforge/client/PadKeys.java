package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/** What keys are called on a controller, or on a phone ({@link Touch}). The Controlify bridge fills it in; without Controlify every key keeps its own name. */
public final class PadKeys {
    private PadKeys() {}

    /** The button a key is on, while a controller is in use; the Controlify bridge sets it. */
    public static Function<KeyMapping, Optional<String>> names = k -> Optional.empty();

    /** The buttons that stand in for Shift on a screen, that start typing in the Journal, and that press what is picked, while a controller is in use. */
    public static Supplier<Optional<String>> shift = Optional::empty, type = Optional::empty, press = Optional::empty;
    /** The bumpers and the top button, which turn what a wheel shows ({@link PadWheel}). */
    public static Supplier<Optional<String>> before = Optional::empty, next = Optional::empty, more = Optional::empty;

    /** A button's name, or the sign on it for one whose name is long. */
    static String sign(String button) {
        return switch (button) {
            case "Cross" -> "\u2715";
            case "Circle" -> "\u25CB";
            case "Square" -> "\u25A1";
            case "Triangle" -> "\u25B3";
            default -> button;
        };
    }

    /** For {@link HudShots}: as if Shift were held. */
    static boolean shown;

    /** Whether to show the details that Shift shows: on a controller, sneaking does. */
    static boolean details() {
        var p = Minecraft.getInstance().player;
        return shown || Screen.hasShiftDown() || p != null && p.isShiftKeyDown() && (Touch.on() || EvadeClient.onController.getAsBoolean());
    }

    /** The name of a key's button while a controller or a phone is in use. The key settings go on showing keys. */
    public static Optional<Component> button(KeyMapping k) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen instanceof KeyBindsScreen) return Optional.empty();
        if (names.apply(k).isEmpty() && Touch.on()) return Optional.of(Component.literal(Touch.label(k)));
        return names.apply(k).map(Component::literal);
    }

    /** A key's name for the corner of a slot: one or two letters, or a sign for a button with a long name. */
    static String cap(KeyMapping k) {
        if (Touch.on()) return ""; // the phone has its own button for it
        String s = k.getTranslatedKeyMessage().getString();
        if (names.apply(k).isPresent()) {
            s = sign(s);
            if (s.startsWith("D-pad ")) return s.substring(s.length() - 1);
            if (s.length() > 2) return ""; // on the action wheel, or on nothing: no letter to show
        }
        return s.length() > 2 ? s.substring(0, 1) : s;
    }

    /** The same, but where one button is asked for the phone's says which. */
    static String named(KeyMapping k) { return Touch.on() ? Touch.label(k) : cap(k); }

    /** Whether a press of a key came from a controller: it is down, but not on the keyboard or the mouse. */
    static boolean pressedOnPad(KeyMapping k) {
        if (names.apply(k).isEmpty()) return false;
        long window = Minecraft.getInstance().getWindow().getWindow();
        var key = k.getKey();
        return switch (key.getType()) {
            case MOUSE -> org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, key.getValue()) != org.lwjgl.glfw.GLFW.GLFW_PRESS;
            case KEYSYM -> key.equals(InputConstants.UNKNOWN) || !InputConstants.isKeyDown(window, key.getValue());
            default -> true;
        };
    }
}
