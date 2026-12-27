package dev.primordia.neoforge.client;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.moment.Moment;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

/**
 * The view from the side while you answer a wild creature, so that you see both bodies: it swings out with your first display and
 * goes back the moment you walk or look about. The controls stay yours all the while.
 */
public final class BefriendView implements Moment {
    /** Seconds to swing out and back, and how long it stays with nothing happening. */
    private static final double SWING = 0.7, STAYS = 8;

    private static BefriendView current;

    private final CreatureEntity c;
    private double now, until = STAYS, leaves = -1;
    private int side;
    private float yaw, pitch;
    private double away;
    private boolean named;

    private BefriendView(CreatureEntity c) { this.c = c; }

    /** You showed it something. */
    static void show(CreatureEntity c) { play(c, STAYS); }

    /** It came to you: the view stays for the touch of heads. */
    static void touch(CreatureEntity c) { play(c, BodyTalk.TOUCH_TICKS / 20.0 + 1.5); }

    /** You are about to name it: the view stays until you have, since from your own eyes it is too near to see. */
    static void naming(CreatureEntity c) { play(c, STAYS); }

    public static boolean on() { return current != null && MomentPlayer.away(); }

    private static void play(CreatureEntity c, double stays) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || !PrimordiaConfig.get(PrimordiaClientConfig.BEFRIEND_VIEW)) return;
        if (current != null && current.c == c && current.leaves < 0) {
            current.until = current.now + stays;
            return;
        }
        if (moves(me) || MomentPlayer.playing() || me.isPassenger() || c.distanceTo(me) > 14) return;
        BefriendView v = new BefriendView(c);
        v.until = stays;
        v.yaw = me.getYRot();
        v.pitch = me.getXRot();
        v.side = v.room(me, 1) >= v.room(me, -1) ? 1 : -1;
        if (v.room(me, v.side) < 2) return; // walls on both sides: your own view is better
        v.away = v.room(me, v.side);
        if (MomentPlayer.play(v, 0)) current = v;
    }

    private static boolean moves(LocalPlayer me) {
        return me.input != null && (Math.abs(me.input.forwardImpulse) > 0.01 || Math.abs(me.input.leftImpulse) > 0.01 || me.input.jumping);
    }

    @Override
    public void tick(double seconds) {
        now = seconds;
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || leaves >= 0) return;
        if (Minecraft.getInstance().screen instanceof NameFriendScreen) {
            named = true;
            until = seconds + 1;
            yaw = me.getYRot();
            pitch = me.getXRot();
        } else if (named) {
            leaves = seconds;
            return;
        }
        if (moves(me) || Math.abs(me.getYRot() - yaw) + Math.abs(me.getXRot() - pitch) > 4 || seconds > until || c.distanceTo(me) > 14) leaves = seconds;
        else away += (room(me, side) - away) * 0.15;
    }

    @Override
    public double length() { return leaves < 0 ? 1e6 : leaves + SWING; }

    @Override
    public boolean alive() { return !c.isRemoved(); }

    @Override
    public boolean holds() { return false; }

    @Override
    public boolean goesOnBehind(Screen screen) { return screen instanceof NameFriendScreen; }

    @Override
    public void ended() { if (current == this) current = null; }

    private Vec3 middle(LocalPlayer me, float pt) {
        return me.getPosition(pt).add(0, me.getBbHeight() * 0.55, 0).add(c.getPosition(pt).add(0, c.getBbHeight() * 0.55, 0)).scale(0.5);
    }

    /** From the middle out to one side of the line between them, a little up. */
    private Vec3 out(LocalPlayer me, float pt, int which) {
        Vec3 line = c.getPosition(pt).subtract(me.getPosition(pt)).multiply(1, 0, 1);
        if (line.lengthSqr() < 1e-4) line = Vec3.directionFromRotation(0, me.getYRot());
        line = line.normalize();
        return new Vec3(-line.z * which, 0.28, line.x * which).normalize();
    }

    /** How far out the view can stand on that side: as far as takes both in, or as the blocks allow. */
    private double room(LocalPlayer me, int which) {
        Vec3 from = middle(me, 1), way = out(me, 1, which);
        double wants = 2.4 + 0.75 * (c.distanceTo(me) + c.getBbWidth() + me.getBbWidth());
        var hit = me.level().clip(new ClipContext(from, from.add(way.scale(wants + 0.4)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
        return Math.min(wants, hit.getLocation().distanceTo(from) - 0.4);
    }

    @Override
    public View view(double seconds, float partial) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return null;
        Vec3 to = middle(me, partial), eye = to.add(out(me, partial, side).scale(Math.max(1, away)));
        double own = leaves < 0 ? 1 - Ease.soft(0, SWING, seconds) : Ease.soft(leaves, leaves + SWING, seconds);
        View v = View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{to.x, to.y, to.z}, 0).bars(0).own(own);
        return own < 0.8 ? v.outside() : v;
    }
}
