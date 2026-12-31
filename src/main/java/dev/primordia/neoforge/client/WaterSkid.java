package dev.primordia.neoforge.client;

import dev.primordia.core.companion.SkidRules;
import dev.primordia.neoforge.form.Movement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * The water under a glide ({@link SkidRules}): where its surface is, and the spray of whoever skids on it. Everyone's game sees for itself that
 * a player on spread wings has their feet on the water, so nothing is sent.
 */
public final class WaterSkid {
    private WaterSkid() {}

    /** The height of the open water's surface between two heights at a place, the upper one first, or NaN. */
    public static double surface(Level level, double x, double from, double to, double z) {
        var at = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(from); y >= Mth.floor(to); y--) {
            at.set(Mth.floor(x), y, Mth.floor(z));
            var fluid = level.getFluidState(at);
            if (!fluid.is(FluidTags.WATER)) continue;
            double top = y + fluid.getHeight(level, at);
            return top <= from && top >= to && !level.getFluidState(at.above()).is(FluidTags.WATER) ? top : Double.NaN;
        }
        return Double.NaN;
    }

    /** Whether a player skids on water just now. */
    static boolean skids(Player p) {
        return Movement.isGliding(p) && !Double.isNaN(surface(p.level(), p.getX(), p.getY() + 0.05, p.getY() - 0.12, p.getZ()));
    }

    /** One tick of spray and hiss. */
    static void spray(Player p) {
        double dx = p.getX() - p.xo, dz = p.getZ() - p.zo, speed = Math.hypot(dx, dz);
        if (speed < 0.08) return;
        double ax = dx / speed, az = dz / speed, wide = p.getBbWidth() * 0.45;
        var rnd = p.getRandom();
        for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 1 + (int) (speed * 5); i++) {
            // Out to both sides and up, from all along the way it came this tick.
            double back = rnd.nextDouble() * speed, out = speed * (0.15 + 0.25 * rnd.nextDouble());
            p.level().addParticle(ParticleTypes.SPLASH, p.getX() - ax * back - az * side * wide, p.getY() + 0.1, p.getZ() - az * back + ax * side * wide,
                    -az * side * out + dx * 0.3, 0.1 + speed * 0.2, ax * side * out + dz * 0.3);
        }
        p.level().addParticle(ParticleTypes.FISHING, p.getX() - dx, p.getY() + 0.05, p.getZ() - dz, dx * 0.1, 0, dz * 0.1); // the wake
        if (p.tickCount % 3 == 0) p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_SWIM, SoundSource.PLAYERS,
                (float) Math.min(0.6, speed * 0.6), (float) (1.1 + 0.4 * speed), false);
    }

    /** The first touch, as everyone near sees it. */
    static void splash(Player p, double speed) {
        p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, (float) Math.min(0.8, 0.2 + 0.5 * speed), 1.1f, false);
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI / 7;
            p.level().addParticle(ParticleTypes.SPLASH, p.getX() + Math.cos(a) * 0.4, p.getY() + 0.1, p.getZ() + Math.sin(a) * 0.4, Math.cos(a) * 0.2, 0.2, Math.sin(a) * 0.2);
        }
    }
}
