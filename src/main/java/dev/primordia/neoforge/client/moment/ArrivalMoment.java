package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.FieldSweep;
import dev.primordia.core.moment.View;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;

/** Arriving at a battlefield: the view goes once from behind your line across to theirs ({@link FieldSweep}). */
public final class ArrivalMoment implements Moment {
    /** Blocks behind the leader it sets out from, how far short of the enemy's leader it stops, and the least way worth going. */
    private static final double BEHIND = 13, SHORT = 26, LEAST = 40;
    private static final int STEPS = 14;

    private final FieldSweep sweep;

    private ArrivalMoment(FieldSweep sweep) {
        this.sweep = sweep;
    }

    /**
     * Plays it for a player who has just been brought to their own side.
     *
     * @param middle the field's middle, along x
     * @param wait   whether to put it off while the far side is still loading
     * @return false when it was put off
     */
    public static boolean play(double middle, boolean wait) {
        Minecraft mc = Minecraft.getInstance();
        double px = mc.player.getX() - middle, pz = mc.player.getZ();
        boolean north = Math.abs(pz) >= Math.abs(px);
        double out = north ? Math.abs(pz) : Math.abs(px), wx = north ? 0 : -Math.signum(px), wz = north ? -Math.signum(pz) : 0; // the way to the enemy
        double go = out + BEHIND, stop = out - SHORT;
        while (stop > LEAST - go && !loaded(mc.level, middle + wx * stop, wz * stop)) {
            if (wait) return false;
            stop -= 8; // no further than there is ground to see
        }
        if (go + stop < LEAST) return true;
        double[] ground = new double[STEPS];
        for (int i = 0; i < STEPS; i++) {
            double at = -go + (go + stop) * i / (STEPS - 1);
            ground[i] = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(middle + wx * at), Mth.floor(wz * at));
        }
        MomentPlayer.play(new ArrivalMoment(new FieldSweep(new double[]{middle - wx * go, -wz * go}, new double[]{middle + wx * stop, wz * stop}, ground)), 0);
        return true;
    }

    private static boolean loaded(ClientLevel level, double x, double z) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
    }

    @Override
    public double length() { return FieldSweep.LENGTH; }

    @Override
    public View view(double seconds, float partial) {
        View v = sweep.view(seconds);
        return v.own() > 0 ? v : new View(v.x(), v.y(), v.z(), v.yaw(), v.pitch(), v.roll(), v.fov(), v.own(), v.look(), true, v.shake(), v.bars(), v.black(), v.white()); // you stand before your line
    }

    @Override
    public boolean holds() { return true; }

    @Override
    public boolean canSkip(double seconds) { return seconds < FieldSweep.ACROSS - 0.5; }

    @Override
    public void skip() { MomentPlayer.seek(this, FieldSweep.ACROSS); }
}
