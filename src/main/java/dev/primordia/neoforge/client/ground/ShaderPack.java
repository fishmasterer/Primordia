package dev.primordia.neoforge.client.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Whether Iris draws with a shader pack now, asked through its public API without needing it installed. */
public final class ShaderPack {
    private ShaderPack() {}

    private static final MethodHandle ON = find("isShaderPackInUse"), SHADOW = find("isRenderingShadowPass");

    private static MethodHandle find(String name) {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return MethodHandles.publicLookup().unreflect(api.getMethod(name)).bindTo(api.getMethod("getInstance").invoke(null));
        } catch (ReflectiveOperationException | LinkageError none) {
            return null;
        }
    }

    public static boolean on() { return ask(ON); }

    /** Bodies are being drawn once more, as the sun sees them. */
    static boolean shadowPass() { return ask(SHADOW); }

    private static boolean ask(MethodHandle what) {
        try {
            return what != null && (boolean) what.invoke();
        } catch (Throwable broken) {
            return false;
        }
    }
}
