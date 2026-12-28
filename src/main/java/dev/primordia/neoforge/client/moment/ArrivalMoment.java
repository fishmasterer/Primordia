package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.FieldSweep;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Arriving at a battlefield: the view goes once from behind your line across to theirs ({@link FieldSweep}). It sets out only when it can
 * go evenly. Until then the screen is black, and behind the black the view stands at a few places along the way, so that the land is built
 * and every kind of troop is painted before it is seen: each costs a frame or more the first time it is drawn.
 */
public final class ArrivalMoment implements Moment {
    /** Blocks behind the leader it sets out from, how far short of the enemy's leader it stops, and the least way worth going. */
    private static final double BEHIND = 13, SHORT = 26, LEAST = 40;
    /** Blocks between two looks at how high the ground is. */
    private static final double STEP = 5;
    /** Ticks it waits for the far side to load, and in all, and how many in a row nothing may be left to do at each place. */
    private static final int LOADS = 40, MOST = 100, STILL = 6;
    /** From where the whole field is seen while it waits: blocks behind the start and over the leader, how far down it looks, and how wide. */
    private static final double BACK = 30, OVER = 35, DOWN = 0.4, WIDE = 70;
    /** The seconds of the way whose views are drawn before it sets out, after the whole field: by the enemy, where it is halfway, and by your own line. */
    private static final double[] PLACES = {FieldSweep.ACROSS - 0.4, FieldSweep.ACROSS / 2, 0.4};

    private final double middle, high, out, wx, wz;
    private FieldSweep sweep;
    private boolean waits = true, drawn;
    private int waited, still, place = -1, troops;

    private ArrivalMoment(double middle, double px, double py, double pz) {
        this.middle = middle;
        high = py;
        boolean north = Math.abs(pz) >= Math.abs(px);
        out = north ? Math.abs(pz) : Math.abs(px);
        wx = north ? 0 : -Math.signum(px); // the way to the enemy
        wz = north ? -Math.signum(pz) : 0;
    }

    /**
     * Plays it for a player who has just been brought to their own side.
     *
     * @param middle the field's middle, along x
     */
    public static void play(double middle) {
        Minecraft mc = Minecraft.getInstance();
        ArrivalMoment m = new ArrivalMoment(middle, mc.player.getX() - middle, mc.player.getY(), mc.player.getZ());
        if (mc.options.hideGui) m.waited = MOST; // with the screen hidden nothing is black, and it sets out at once
        MomentPlayer.play(m, 0);
    }

    /** Where it goes, no further than there is ground to see, or null if that is too short a way. */
    private FieldSweep way(ClientLevel level) {
        double go = out + BEHIND, stop = out - SHORT;
        while (stop > LEAST - go && !loaded(level, stop)) stop -= 8;
        if (go + stop < LEAST) return null;
        double[] ground = new double[(int) Math.ceil((go + stop) / STEP) + 1];
        for (int i = 0; i < ground.length; i++) for (int side = 0; side < 3; side++) // on the straight line, and out to where it swings
            ground[i] = Math.max(side == 0 ? Double.NEGATIVE_INFINITY : ground[i], top(level, -go + (go + stop) * i / (ground.length - 1), side * FieldSweep.SWING / 2));
        double there = stop + SHORT, high = top(level, loaded(level, there) ? there : stop, 0) + 1;
        return new FieldSweep(new double[]{middle - wx * go, -wz * go}, new double[]{middle + wx * stop, wz * stop}, new double[]{middle + wx * there, high, wz * there}, ground);
    }

    /** How high the ground, or what stands on it, is so far past the field's middle, and so far to the side the view swings to. */
    private int top(ClientLevel level, double at, double side) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(middle + wx * at - wz * side), Mth.floor(wz * at + wx * side));
    }

    /** Whether the ground so far past the field's middle has come. */
    private boolean loaded(ClientLevel level, double at) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(middle + wx * at), SectionPos.blockToSectionCoord(wz * at));
    }

    @Override
    public void tick(double seconds) {
        if (!waits) return;
        MomentPlayer.seek(this, 0);
        Minecraft mc = Minecraft.getInstance();
        waited++;
        if (drawn) { // several ticks may pass in one slow frame, and only what was drawn is ready
            drawn = false;
            still = quiet(mc) ? still + 1 : 0;
        }
        if (still < STILL && waited < MOST) return;
        still = 0;
        if (sweep == null && (sweep = way(mc.level)) == null) {
            MomentPlayer.stop();
            return;
        }
        if (++place == PLACES.length || waited >= MOST) waits = false;
    }

    /** Whether nothing more comes: the land is there and built, and no troop has joined or still waits for its design. */
    private boolean quiet(Minecraft mc) {
        int were = troops;
        troops = 0;
        boolean all = true;
        for (Entity e : mc.level.entitiesForRendering()) if (e instanceof CreatureEntity c && c.squadMarks() != 0) {
            troops++;
            all &= c.genome().isPresent();
        }
        return all && troops > 0 && troops == were && (waited > LOADS || loaded(mc.level, out - SHORT)) && mc.levelRenderer.hasRenderedAllSections();
    }

    @Override
    public void overlay(GuiGraphics g, double seconds) { drawn = true; }

    @Override
    public double length() { return FieldSweep.LENGTH; }

    @Override
    public View view(double seconds, float partial) {
        if (waits) {
            double back = out + BEHIND + BACK;
            View v = place < 0 ? View.toward(new double[]{middle - wx * back, high + OVER, -wz * back}, new double[]{wx, -DOWN, wz}, WIDE) : sweep.view(PLACES[place]);
            return v.outside().faded(1, 0);
        }
        View v = sweep.view(seconds);
        return v.own() > 0 ? v : v.outside(); // you stand before your line
    }

    @Override
    public boolean holds() { return true; }

    @Override
    public boolean canSkip(double seconds) { return waits || seconds < FieldSweep.ACROSS - 0.5; }

    @Override
    public void skip() {
        if (waits) MomentPlayer.stop();
        else MomentPlayer.seek(this, FieldSweep.ACROSS);
    }
}
