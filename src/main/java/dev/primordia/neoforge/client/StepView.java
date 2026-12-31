package dev.primordia.neoforge.client;

import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Walking up a step the game lifts a body, and the view with it, by the whole height at once. The body as drawn eases up after it
 * ({@code RigAnimator.stepOffset}); here the view does the same, from the eyes and from outside.
 */
public final class StepView {
    private StepView() {}

    /** The view stays this far over the ground the feet are on. */
    static final double CLEAR = 0.25;

    /** How far under the eyes the view is, for a body drawn {@code offset} (0 or less) from where it stands. */
    public static double drop(double offset, double eyes) {
        return Math.min(0, Math.max(offset, -Math.max(0, eyes - CLEAR)));
    }

    /** Where the view goes, or null to leave it. */
    public static Vec3 place(Camera camera, BlockGetter level, Entity entity, boolean detached, float partial) {
        if (entity != Minecraft.getInstance().player || entity.isPassenger() || entity.isSpectator() || !PrimordiaConfig.get(PrimordiaClientConfig.SMOOTH_STEPS)) return null;
        var form = ClientForms.self().orElse(null);
        double drop = form == null ? 0 : drop(form.animator.stepOffset(partial), entity.getEyeHeight());
        if (drop > -1e-3) return null;
        Vec3 from = camera.getPosition(), to = from.add(0, drop, 0);
        if (!detached) return to;
        // From outside there may be ground under the view.
        var hit = level.clip(new ClipContext(from, to.add(0, -0.1, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.MISS ? to : new Vec3(from.x, Math.max(to.y, Math.min(from.y, hit.getLocation().y + 0.1)), from.z);
    }
}
