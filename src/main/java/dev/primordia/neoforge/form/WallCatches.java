package dev.primordia.neoforge.form;

import dev.primordia.core.skill.Talent;
import dev.primordia.neoforge.skill.Techniques;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The wall beside a body that hangs on it ({@link Talent#WALL_CATCH}), and the little the server has to do with it: a player's own game moves them
 * ({@code client/WallFeel}), and the server forgets how far they had fallen.
 */
public final class WallCatches {
    private WallCatches() {}

    /** How far from a wall a player may be for the server, which sees them a little late, and how often it forgets a fall, ticks. */
    private static final double NEAR = 0.5;
    private static final int EVERY = 20;

    private static final ServerScoped<Map<UUID, Long>> CAUGHT = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long

    /** Which way the wall is that a body stands against, no further off than this: solid all the way from its feet to its head. Null if there is none. */
    @Nullable
    public static Direction wall(Player p, double off) {
        AABB box = p.getBoundingBox();
        Direction best = null;
        double least = Double.MAX_VALUE;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int x = Mth.floor(p.getX() + d.getStepX() * (box.getXsize() / 2 + off)), z = Mth.floor(p.getZ() + d.getStepZ() * (box.getZsize() / 2 + off));
            if (x == Mth.floor(p.getX()) && z == Mth.floor(p.getZ()) || !solid(p, d, x, z, box)) continue;
            double face = d.getStepX() != 0 ? Math.abs(x + (d.getStepX() > 0 ? 0 : 1) - p.getX()) : Math.abs(z + (d.getStepZ() > 0 ? 0 : 1) - p.getZ());
            if (face >= least) continue;
            least = face;
            best = d;
        }
        return best;
    }

    private static boolean solid(Player p, Direction d, int x, int z, AABB box) {
        var at = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(box.minY + 0.01); y <= Mth.floor(box.maxY - 0.01); y++) {
            at.set(x, y, z);
            if (!p.level().getBlockState(at).isFaceSturdy(p.level(), at, d.getOpposite())) return false;
        }
        return true;
    }

    /** A player's game says that they caught a wall: their fall is over, if that can be so. Returns whether it was. */
    public static boolean caught(ServerPlayer p) {
        long now = p.level().getGameTime();
        Long last = CAUGHT.get().get(p.getUUID());
        if (last != null && now - last < EVERY || p.onGround() || !p.isAlive() || p.isSpectator() || p.isPassenger() || Forms.isDowned(p) || !Techniques.has(p, Talent.WALL_CATCH)) return false;
        Direction d = wall(p, NEAR);
        if (d == null) return false;
        CAUGHT.get().put(p.getUUID(), now);
        p.resetFallDistance();
        var on = BlockPos.containing(p.getX() + d.getStepX() * (p.getBbWidth() / 2 + NEAR), p.getY() + p.getBbHeight() / 2, p.getZ() + d.getStepZ() * (p.getBbWidth() / 2 + NEAR));
        var sound = p.level().getBlockState(on).getSoundType();
        p.level().playSound(p, p.getX(), p.getY(), p.getZ(), sound.getHitSound(), p.getSoundSource(), 0.6f, sound.getPitch() * 0.8f); // theirs is played by their own game
        return true;
    }
}
