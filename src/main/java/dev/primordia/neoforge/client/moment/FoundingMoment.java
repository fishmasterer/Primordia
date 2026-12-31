package dev.primordia.neoforge.client.moment;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Founding;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.FoundingPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/** A tribe becomes a city ({@link Founding}, docs/city-moments.md). Nobody is moved: the view goes to the Totem and the Hall, wherever the player stands. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class FoundingMoment implements Moment {
    private static final LightRing.Light GOLD = LightRing.Light.GOLD;
    private static final int STREET = 26;

    private static FoundingMoment now;

    private final ClientLevel level;
    private final Founding.Place place;
    private final double[] floor;
    private final LightRing ring;
    private final List<double[]> lines;
    private final MomentCard card;
    private final double from;
    private double heard;

    private FoundingMoment(ClientLevel level, FoundingPayload m, MomentCard card, double from) {
        this.level = level;
        this.card = card;
        this.from = from;
        heard = from - 0.01;
        double[] flame = {m.totem().getX() + 0.5, m.totem().getY() + 2.6, m.totem().getZ() + 0.5}, hall = {m.hall().getX() + 0.5, m.hall().getY() + 1.2, m.hall().getZ() + 0.5};
        double[] a = pick(flame, hall, true), b = pick(flame, hall, false);
        place = new Founding.Place(flame, hall, a[0], a[1], b[0], b[1]);
        floor = new double[]{m.hall().getX(), m.hall().getY() - 1, m.hall().getZ()}; // the plan's ground layer lies under the Hall's block
        ring = new LightRing(hall[0], m.hall().getY(), hall[2], Founding.RING, Founding.LANDS, 2.6);
        CityBuilder.Plan plan = TownDress.hall(TownWall.kit(m.palette()), m.stage(), m.tier());
        List<int[]> blocks = new ArrayList<>();
        plan.forEach((x, y, z, id) -> {
            if (y > 0 && !TownWall.isAir(id)) blocks.add(new int[]{x, y, z});
        });
        lines = Founding.outline(blocks, (x, y, z) -> y > 0 && plan.get(x, y, z) != null && !TownWall.isAir(plan.get(x, y, z)), Founding.LINES);
    }

    /** The first way of looking at it with the least in between. */
    private double[] pick(double[] flame, double[] hall, boolean first) {
        double[] best = null;
        int least = Integer.MAX_VALUE;
        for (double[] w : Founding.TRIES) {
            double[] at = first ? flame : hall;
            int bad = 0;
            for (double t : first ? new double[]{0, Founding.LEAPS} : new double[]{Founding.LANDS + 1, Founding.LENGTH}) {
                double[] e = first ? Founding.eyeA(flame, hall, w[0], w[1], t) : Founding.eyeB(flame, hall, w[0], w[1], t);
                Vec3 eye = new Vec3(e[0], e[1], e[2]);
                if (!level.getBlockState(net.minecraft.core.BlockPos.containing(eye)).isAir()) bad += 4;
                for (double up : first ? new double[]{0, 1} : new double[]{1, 5, 9}) bad += blocked(eye, new Vec3(at[0], at[1] + up, at[2])) ? 1 : 0;
            }
            if (bad < least) {
                least = bad;
                best = w;
            }
            if (bad == 0) break;
        }
        return best;
    }

    private boolean blocked(Vec3 eye, Vec3 to) {
        var hit = level.clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, Minecraft.getInstance().player));
        return hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(to) > 2.5;
    }

    /** The server says so. A player who turned staged moments off gets the card and the bell. */
    public static void told(FoundingPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        MomentCard card = new MomentCard(I18n.get("primordia.msg.civ.towns.welcome_civilization_stage"), m.name(), I18n.get("primordia.ui.moment.founding.line", m.citizens()), GOLD.mid);
        Opening.Length want = MomentPlayer.length();
        if (want != Opening.Length.OFF) {
            MomentPlayer.stop();
            if (mc.screen != null) mc.setScreen(null); // the Hall's own, where the button was
            double from = want == Opening.Length.FULL ? 0 : Founding.SHORT_FROM;
            FoundingMoment f = new FoundingMoment(mc.level, m, card, from);
            now = f;
            if (MomentPlayer.play(f, from)) return;
            f.ended();
        }
        MomentCard.show(card);
        RingLight.flat(PrimordiaSounds.TOWN_BELL.get(), 1, 1);
    }

    @Override
    public void tick(double t) {
        if (passes(0.05, t)) {
            RingLight.flat(PrimordiaSounds.HEARTH_LIGHT.get(), 1, 0.8f);
            RingLight.flat(PrimordiaSounds.TRIBE_DRUM.get(), 0.8f, 0.7f);
        }
        if (passes(Founding.LANDS - 1.95, t)) RingLight.flat(PrimordiaSounds.CITY_FLAME_LEAP.get(), 1, 1); // it lands at 1.95 s of the sound
        if (passes(Founding.LANDS, t)) RingLight.flat(PrimordiaSounds.TOWN_BELL.get(), 1, 1);
        if (passes(Founding.CARD, t)) RingLight.flat(PrimordiaSounds.TOWN_BELL.get(), 0.6f, 1);
        heard = t;
    }

    private boolean passes(double at, double t) { return heard < at && t >= at; }

    @Override
    public double length() { return Founding.LENGTH; }

    @Override
    public View view(double t, float partial) { return Founding.view(place, t, from); }

    @Override
    public boolean holds() { return true; }

    @Override
    public boolean alive() { return Minecraft.getInstance().level == level; }

    @Override
    public boolean canSkip(double t) { return t < Founding.CARD; }

    /** What it says is still said. */
    @Override
    public void skip() {
        MomentPlayer.stop();
        MomentCard.show(card);
    }

    @Override
    public boolean hintAtOnce() { return true; }

    @Override
    public void overlay(GuiGraphics g, double t) { card.draw(g, Founding.CARD, Founding.LENGTH, t); }

    @Override
    public void ended() { if (now == this) now = null; }

    // ---- what is drawn ------------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (now == null || now.level != Minecraft.getInstance().level || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        now.lights(now.heard + pt / 20, e.getCamera().getPosition());
        GrantLight.end();
    }

    private static double hash(int i, int k) {
        double v = Math.sin(i * 91.7 + k * 47.3) * 24634.6345;
        return v - Math.floor(v);
    }

    private void lights(double t, Vec3 cam) {
        double wakes = Ease.soft(0.2, Founding.LEAPS, t), goes = Ease.soft(Founding.LEAPS, Founding.LANDS, t), after = Math.max(0, t - Founding.LANDS), end = 1 - Ease.soft(Founding.CARD + 0.6, Founding.LENGTH - 0.5, t);
        Vec3 totem = less(place.flame(), cam), at = less(Founding.flame(place.flame(), place.hall(), t), cam);
        double beat = 1 + 0.12 * Math.sin(t * 13) + 0.06 * Math.sin(t * 31), big = (0.7 + 1.9 * wakes) * beat * (1 + 1.6 * Math.exp(-after * 3) * Ease.soft(0, 0.05, after));
        GrantLight.glow(at, big * 1.7, GOLD.mid, 0.55 * wakes * end);
        GrantLight.glow(at, big * 0.7, GOLD.hot, 0.8 * wakes * end);
        for (int i = 0; i < 40; i++) { // sparks climb from the Totem, and go on a little after the flame has left
            double life = 0.9 + hash(i, 1), u = (t / life + hash(i, 2)) % 1, an = 6.283 * hash(i, 3), r = 0.7 * hash(i, 4);
            GrantLight.spark(totem.add(Math.cos(an) * r, u * 3.4, Math.sin(an) * r), 0.07 + 0.08 * hash(i, 5), GOLD.hot, GOLD.mid, wakes * (1 - 0.8 * goes) * Math.sin(Math.PI * u));
        }
        if (t > Founding.LEAPS && t < Founding.LANDS + 0.8) for (int i = 1; i < 46; i++) { // its tail
            double back = t - i * 0.022;
            if (back < Founding.LEAPS || back > Founding.LANDS) continue;
            Vec3 p = less(Founding.flame(place.flame(), place.hall(), back), cam);
            GrantLight.spark(p.add(0.3 * (hash(i, 6) - 0.5), 0.3 * (hash(i, 7) - 0.5), 0.3 * (hash(i, 8) - 0.5)), 0.42 * (1 - i / 50.0), GOLD.hot, GOLD.mid, 0.9 * (1 - i / 46.0));
        }
        if (after <= 0) return;
        RingLight.draw(level, ring, GOLD, -1, t, cam);
        double k = Founding.lines(t);
        for (double[] l : lines) {
            double d = Founding.drawn(ring, l, floor[0], 1, floor[2], t);
            if (d <= 0) continue;
            Vec3 a = new Vec3(floor[0] + l[0] - cam.x, floor[1] + l[1] - cam.y, floor[2] + l[2] - cam.z), b = new Vec3(floor[0] + l[3] - cam.x, floor[1] + l[4] - cam.y, floor[2] + l[5] - cam.z);
            GrantLight.line(a, a.lerp(b, d), 0.07, GOLD.hot, k);
        }
        // The first street: a row of lights on both its sides, through the Hall and out.
        for (int side = -1; side <= 1; side += 2) for (int z = -STREET; z <= STREET; z += 2) {
            double x = floor[0] + 0.5 + side * (CityGrid.AVENUE + 0.5), wz = floor[2] + z + 0.5;
            if (ring.passed(x, wz, t)) GrantLight.spark(new Vec3(x - cam.x, RingLight.top(level, ring, x, wz) + 0.15 - cam.y, wz - cam.z), 0.22, GOLD.hot, GOLD.mid, k * (0.7 + 0.3 * Math.sin(t * 5 + z)));
        }
    }

    private static Vec3 less(double[] p, Vec3 cam) { return new Vec3(p[0] - cam.x, p[1] - cam.y, p[2] - cam.z); }
}
