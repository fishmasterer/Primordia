package dev.primordia.neoforge.client;

import dev.primordia.neoforge.form.Movement;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The view from behind a small body. Minecraft puts it level with the eyes, which for a body one block tall is down in the grass.
 * Here it stands higher the lower the eyes are, so that it looks over the body's back at what is ahead, and no higher than there
 * is room for. The way it looks is not changed, so the body sits lower in the picture and the land ahead fills it.
 */
public final class SmallView {
    private SmallView() {}

    /** Eyes this high or higher have the game's own view, and the lowest eyes have one this much higher than theirs. */
    static final double TALL = 1.5, MOST = 1.0;
    /** Kept between the view and a block over it. */
    private static final double CLEAR = 0.2;

    /** How much higher the view stands for eyes so high over the feet. */
    public static double lift(double eyes) {
        return Math.max(0, Math.min(MOST, (TALL - eyes) * 0.9));
    }

    /** Where the view goes, or null to leave it. */
    public static Vec3 place(Camera camera, BlockGetter level, Entity entity, boolean detached, boolean mirrored) {
        Minecraft mc = Minecraft.getInstance();
        if (!detached || entity != mc.player || mc.player == null || ClientForms.self().isEmpty() || entity.isPassenger() || entity.isSpectator()
                || mc.player.isSleeping() || Movement.isGliding(mc.player) || entity.isInWater()) return null;
        double lift = lift(entity.getEyeHeight());
        if (lift < 0.02) return null;
        Vec3 from = camera.getPosition(), to = from.add(0, lift + CLEAR, 0);
        var hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        double room = hit.getType() == HitResult.Type.MISS ? lift : Math.max(0, hit.getLocation().y - from.y - CLEAR);
        return room < 0.02 ? null : from.add(0, room, 0);
    }
}
