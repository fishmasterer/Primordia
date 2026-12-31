package dev.primordia.neoforge.client.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Whether Iris draws with a shader pack now, asked through its public API without needing it installed. */
public final class ShaderPack {
    private ShaderPack() {}

    private static final MethodHandle ON = find("isShaderPackInUse"), SHADOW = find("isRenderingShadowPass"), LEAN = find("getSunPathRotation");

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
    public static boolean shadowPass() { return ask(SHADOW); }

    /** How far the pack leans the sun's path, in degrees, 0 with none. */
    static float sunLean() {
        try {
            return LEAN != null && on() ? (float) LEAN.invoke() : 0;
        } catch (Throwable broken) {
            return 0;
        }
    }

    /** How well a thing in space can be seen, 0 to 1. */
    private static final float SPACE = 0.8f;

    /**
     * How much of night vision a pack is told of for whoever looks on. The Deep lights all in it evenly by its dimension's own ambient light, which
     * packs know nothing of: they would draw ships, stations and rocks black. What they do know is night vision, which is just such a light.
     *
     * @return 0 to 1, or less than 0 to leave it as it is
     */
    public static float evenLight(net.minecraft.world.entity.LivingEntity who) {
        return dev.primordia.neoforge.voyage.space.Deep.is(who.level()) && on() ? SPACE : -1;
    }

    private static boolean ask(MethodHandle what) {
        try {
            return what != null && (boolean) what.invoke();
        } catch (Throwable broken) {
            return false;
        }
    }
}
