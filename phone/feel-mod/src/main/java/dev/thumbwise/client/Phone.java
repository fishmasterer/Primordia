package dev.thumbwise.client;

import dev.thumbwise.Settings;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/**
 * Whether somebody plays by touch. Primordia has the line to the phone for now, and it is only asked by name, so either mod works without the other.
 * Another mod with a line of its own can call {@link #connected(boolean)}.
 */
public final class Phone {
    private Phone() {}

    private static volatile boolean told;
    private static final MethodHandle LINE = line();
    private static final VarHandle FINGER = finger();

    public static void connected(boolean on) { told = on; }

    /** Whether the mod is to do anything now. */
    public static boolean on() {
        return switch (Settings.WHEN.get()) {
            case ALWAYS -> true;
            case NEVER -> false;
            case PHONE -> told || asked();
        };
    }
    private static boolean asked() {
        try {
            return LINE != null && (boolean) LINE.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }
    /** The game is looking for what is under a finger, and not under the crosshair. */
    public static boolean fingerLooks() { return FINGER != null && (boolean) FINGER.get(); }

    private static MethodHandle line() {
        try {
            var m = Class.forName("dev.primordia.neoforge.client.PhoneBridge").getDeclaredMethod("connected");
            m.setAccessible(true);
            return MethodHandles.lookup().unreflect(m);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }
    private static VarHandle finger() {
        try {
            Class<?> c = Class.forName("dev.primordia.neoforge.client.WorldTouch");
            return MethodHandles.privateLookupIn(c, MethodHandles.lookup()).findStaticVarHandle(c, "picking", boolean.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }
}
