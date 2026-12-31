package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.CrossBeats;
import dev.primordia.core.moment.CrossBeats.Part;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.GreetBeats.Ship;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The way to the Kiln, over play ({@link CrossBeats}): allies beside a pilot, or the Gloam's ships that let them by. They are only a picture: nothing
 * can hit them and they hit nothing. The ships that fight at a stop are the server's own.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CrossingScene {
    private CrossingScene() {}

    /** Moving this far in a tick is a jump: whoever flew beside the pilot is left behind. */
    private static final double JUMP = 200;

    private static Part part;
    private static List<ShipLayout> ships = List.of();
    private static ClientLevel level;
    private static Vec3 from, was;
    private static double yaw, yawBefore;
    private static int ticks, over;
    private static boolean broken;

    static void told(VoyageMomentPayload m) {
        Part now = Part.values()[Math.clamp(m.level(), 0, Part.values().length - 1)];
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return;
        if (now == Part.BROKEN) {
            if (part != Part.LANE || broken) return;
            broken = true;
            over = ticks + (int) (CrossBeats.WARNING * 20);
            return;
        }
        List<ShipLayout> all = new ArrayList<>();
        for (Tag t : m.extra().getList("Ships", Tag.TAG_STRING)) StarWonView.ship(t.getAsString()).ifPresent(all::add);
        if (all.isEmpty()) return;
        part = now;
        ships = all;
        level = Minecraft.getInstance().level;
        from = was = me.position();
        yaw = yawBefore = heading(me);
        ticks = 0;
        over = -1;
        broken = false;
        if (part == Part.FLEET) VoyageMoment.sound(PrimordiaSounds.VOYAGE_CROSSING_FLEET.get(), 0.5f + 0.1f * Math.min(5, ships.size()));
        else if (part == Part.LANE) VoyageMoment.sound(PrimordiaSounds.VOYAGE_CROSSING_ALONE.get(), 0.9f);
    }

    private static double heading(LocalPlayer me) { return me.getVehicle() == null ? me.getYRot() : me.getVehicle().getYRot(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (part == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level != level || me.position().distanceTo(was) > JUMP) {
            part = null;
            return;
        }
        if (mc.isPaused()) return;
        was = me.position();
        ticks++;
        double t = ticks / 20.0;
        switch (part) {
            case LANE -> {
                Vec3 d = was.subtract(from);
                double a = Math.toRadians(yaw);
                if (over < 0 && CrossBeats.laneOver(-Math.sin(a) * d.x + Math.cos(a) * d.z, d.length(), t, VoyageMoment.few())) over = ticks;
                if (over >= 0 && ticks > over + CrossBeats.LANE_GOES * 20) part = null;
            }
            default -> {
                yawBefore = yaw;
                yaw += Mth.wrapDegrees(heading(me) - yaw) * 0.12; // they turn with the pilot, a little after
                if (t > (part == Part.BACK ? CrossBeats.backLength(ships.size()) : CrossBeats.LENGTH)) part = null;
            }
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (part == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || mc.player == null) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double t = (ticks + partial) / 20;
        Vec3 cam = e.getCamera().getPosition(), me = mc.player.getPosition(partial);
        var buffers = mc.renderBuffers().bufferSource();
        if (part == Part.LANE) {
            lane(e, t, cam, me, buffers);
            return;
        }
        double facing = Mth.lerp(partial, yawBefore, yaw);
        List<Ship> all = part == Part.BACK ? CrossBeats.back(ships.size(), t) : CrossBeats.fleet(ships.size(), t);
        for (int i = 0; i < all.size(); i++) {
            Ship s = all.get(i);
            Vec3 p = me.subtract(cam).add(turned(facing, s.right(), s.up(), s.ahead()));
            StarWonView.hover(ships.get(i), p.x, p.y, p.z, facing + s.turn(), s.dip(), -1, buffers, LightTexture.FULL_BRIGHT);
        }
    }

    private static void lane(RenderLevelStageEvent e, double t, Vec3 cam, Vec3 me, net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers) {
        List<double[]> places = CrossBeats.lane(VoyageMoment.few());
        double gone = over < 0 ? 0 : Ease.in(over / 20.0, over / 20.0 + CrossBeats.LANE_GOES, t), eyes = CrossBeats.eyes(t, broken);
        List<Vec3> at = new ArrayList<>(), nose = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            double[] o = places.get(i);
            Vec3 p = from.add(turned(yaw, o[0] * (1 + 3 * gone), o[1] - 60 * gone, o[2])), to = me.subtract(p);
            double turn = Math.toDegrees(Math.atan2(-to.x, to.z)); // its nose follows the pilot
            at.add(p.subtract(cam));
            nose.add(new Vec3(to.x, 0, to.z).normalize());
            StarWonView.hover(ships.get(i % ships.size()), p.x - cam.x, p.y - cam.y, p.z - cam.z, turn, 0, -1, buffers, LightTexture.pack(broken ? 12 : 6, broken ? 12 : 6));
        }
        GrantLight.begin(buffers, e.getCamera());
        for (int i = 0; i < at.size(); i++) for (int s = -1; s <= 1; s += 2) {
            Vec3 n = nose.get(i), eye = at.get(i).add(n.scale(4)).add(-n.z * 0.9 * s, 1.6, n.x * 0.9 * s);
            GrantLight.spark(eye, broken ? 0.6 : 0.4, 0xFFB0A0, 0xFF3020, eyes * (1 - gone));
        }
        GrantLight.end();
    }

    private static Vec3 turned(double yaw, double right, double up, double ahead) {
        double a = Math.toRadians(yaw), s = Math.sin(a), c = Math.cos(a);
        return new Vec3(-c * right - s * ahead, up, -s * right + c * ahead);
    }
}
