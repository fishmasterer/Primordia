package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Pace;
import dev.primordia.core.companion.Scramble;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Your body goes over ledges without stopping ({@link Scramble}). Your own game moves you, so the server needs no part in it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ScrambleFeel {
    private ScrambleFeel() {}

    private static final Scramble SCRAMBLE = new Scramble();
    private static final Pace PACE = new Pace();
    /** How fast it went before it met a wall. */
    private static double came;

    /** Whether your own body goes up a ledge just now. */
    static boolean on() { return SCRAMBLE.on(); }

    /** Whether a body goes up a ledge: anyone else's is seen to rise beside a wall without slowing, as no jump does. */
    static boolean goesUp(Player p) {
        if (p == Minecraft.getInstance().player) return on();
        double up = p.getY() - p.yo, dx = p.getX() - p.xo, dz = p.getZ() - p.zo, go = Math.hypot(dx, dz), far = go < 0.02 ? 0 : 1.2 / go;
        return !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isPassenger() && !p.isFallFlying() && up > 0.15 && up < 0.42 && go < Scramble.AHEAD + 0.02
                && !p.level().noCollision(p, p.getBoundingBox().inflate(0.12, -0.05, 0.12).expandTowards(dx * far, 0, dz * far));
    }

    /** After {@link MomentumFeel}, whose speed it takes over from. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void climb(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player) return;
        PACE.tick(p.getX(), p.getZ());
        if (!p.horizontalCollision) came = PACE.speed();
        var self = ClientForms.self().orElse(null);
        var in = e.getInput();
        double left = in.leftImpulse, ahead = in.forwardImpulse, much = Math.hypot(left, ahead);
        boolean able = self != null && !self.downed && PrimordiaConfig.get(PrimordiaClientConfig.SCRAMBLE) && much > 0.5 && ahead > 0 && !in.shiftKeyDown && !p.isUsingItem() && p.hurtTime == 0
                && !p.isInWater() && !p.isInLava() && !p.onClimbable() && !p.isPassenger() && !p.isFallFlying() && !p.isNoGravity() && !p.getAbilities().flying && !p.isSpectator()
                && !dev.primordia.neoforge.form.Movement.isGliding(p);
        double sin = Mth.sin(p.getYRot() * Mth.DEG_TO_RAD), cos = Mth.cos(p.getYRot() * Mth.DEG_TO_RAD);
        if (able && SCRAMBLE.ready() && p.horizontalCollision && !p.minorHorizontalCollision && p.getDeltaMovement().y > -Scramble.FALLS && (p.isSprinting() || !p.onGround())) {
            double dx = (left * cos - ahead * sin) / much, dz = (ahead * cos + left * sin) / much;
            double top = ledge(p, dx * 0.3, dz * 0.3);
            if (!Double.isNaN(top)) SCRAMBLE.takes(top, Math.max(came, p.getSpeed()), dx, dz, Scramble.climbs(self.rig().plan(), p.getBbHeight()), 0);
        } else if (able && SCRAMBLE.ready() && p.isSprinting() && p.onGround()) { // before its head is at the wall
            double dx = (left * cos - ahead * sin) / much, dz = (ahead * cos + left * sin) / much;
            boolean x = Math.abs(dx) > Math.abs(dz);
            double ux = x ? Math.signum(dx) : 0, uz = x ? 0 : Math.signum(dz);
            double before = ux * dx + uz * dz < Scramble.SQUARE ? 0 : Scramble.before(self.genome.spineLength() * self.drawScale(p), came);
            for (double d = 0.3; d <= before; d += 0.2) {
                double top = ledge(p, ux * d, uz * d);
                if (!Double.isNaN(top)) SCRAMBLE.takes(top, Math.max(came, p.getSpeed()), dx, dz, Scramble.climbs(self.rig().plan(), p.getBbHeight()), d - 0.1);
                if (!Double.isNaN(top) || !p.level().noCollision(p, p.getBoundingBox().move(ux * d, p.maxUpStep() + 0.01, uz * d))) break;
            }
        }
        double[] to = SCRAMBLE.tick(p.getY(), able && SCRAMBLE.along(left * cos - ahead * sin, ahead * cos + left * sin) > 0.5 * much);
        if (to != null) p.setDeltaMovement(to[0], to[1], to[2]);
    }

    /** The top of a ledge so far ahead that the body can get onto, or NaN. */
    private static double ledge(LocalPlayer p, double dx, double dz) {
        AABB at = p.getBoundingBox(), to = at.move(dx, 0, dz);
        double feet = p.getY(), most = Scramble.reach(p.getBbHeight(), p.onGround()), least = p.onGround() ? p.maxUpStep() : 0.05, top = Double.NaN;
        var level = p.level();
        for (var shape : level.getBlockCollisions(p, to.setMaxY(feet + most + 0.01))) for (AABB box : shape.toAabbs()) {
            // A step's own height is walked up. Fences, walls and gates are there to keep things in and out.
            if (box.maxY <= feet + least || box.maxY > feet + most || !box.intersects(to.setMaxY(feet + most + 0.01)) || keeps(level.getBlockState(BlockPos.containing(box.getCenter())))) continue;
            double up = box.maxY - feet + 0.01;
            if (!(top <= box.maxY) && level.noCollision(p, to.move(0, up, 0)) && level.noCollision(p, at.expandTowards(0, up, 0))) top = box.maxY;
        }
        return top;
    }

    private static boolean keeps(net.minecraft.world.level.block.state.BlockState s) {
        return s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCE_GATES) || s.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock;
    }
}
