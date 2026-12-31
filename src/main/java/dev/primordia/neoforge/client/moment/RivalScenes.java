package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.GatePoses;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.RivalShow;
import dev.primordia.core.civ.rival.RivalShow.What;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.GateFx;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.client.CityTalkScreen;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.RivalShowPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;

/** Shows what a rival is up to at a town or a city near this player ({@link RivalShow}, docs/city-moments.md). The player keeps the controls. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RivalScenes {
    private RivalScenes() {}

    private static final class Show {
        final Ground on;
        final VehicleEntity[] carts = new VehicleEntity[RivalShow.STACKS];
        RivalShowPayload m;
        long heard, from;
        double before = -1;
        List<double[]> spots = List.of();
        /** The ruler who gives in: a real one, whom one can talk to. */
        CreatureEntity kneels;

        Show(Ground on) { this.on = on; }

        What what() { return What.values()[m.what()]; }

        Bar way() { return Bar.values()[m.way()]; }

        CityFront.Kind kind() { return CityFront.Kind.values()[m.kind()]; }

        double since(float partial) { return (on.level.getGameTime() - from + partial) / 20; }

        /** Seconds for whoever moves: since it began, or for ever. */
        double t(float partial) { return what().seconds > 0 ? since(partial) : GateScenes.seconds(on.level, partial); }

        void gone() {
            if (kneels != null) kneels.staged(null);
            on.empty();
            for (int i = 0; i < carts.length; i++) cart(i, null);
        }

        void cart(int i, RivalShow.Cart c) {
            double y = c == null ? Double.NaN : on.top(c.x(), c.z());
            if (Double.isNaN(y)) {
                if (carts[i] != null) on.level.removeEntity(carts[i].getId(), Entity.RemovalReason.DISCARDED);
                carts[i] = null;
                return;
            }
            Vec3 p = on.to(c.x(), y, c.z());
            float yaw = on.yaw(c.turn());
            if (carts[i] == null) carts[i] = CityMoment.vehicle(on.level, RoadParties.design(c.kind(), m.rgb()), p, yaw, Ground.id());
            if (carts[i].position().distanceToSqr(p) > 1e-4) carts[i].setPos(p);
            carts[i].setYRot(yaw);
            carts[i].yBodyRot = carts[i].yHeadRot = yaw;
        }
    }

    private static final Map<UUID, Show> shows = new HashMap<>();

    /** The server says so. */
    public static void told(RivalShowPayload m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !in(m.what(), What.values().length) || !in(m.way(), Bar.values().length) || !in(m.kind(), CityFront.Kind.values().length) || Math.abs(m.outX()) + Math.abs(m.outZ()) != 1) return;
        Show s = shows.get(m.id());
        if (s == null || s.on.level != level || s.m.what() != m.what() || !s.on.at.equals(m.at())) {
            if (s != null) s.gone();
            shows.put(m.id(), s = new Show(new Ground(level, m.at(), m.outX(), m.outZ())));
            s.from = level.getGameTime() - m.age();
            s.before = m.age() / 20.0 - 0.01;
        }
        s.m = m;
        s.heard = level.getGameTime();
    }

    private static boolean in(int i, int n) { return i >= 0 && i < n; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (shows.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        shows.values().removeIf(s -> {
            boolean gone = s.on.level != mc.level || s.on.level.getGameTime() - s.heard > GateScenes.SILENT;
            if (gone) s.gone();
            return gone;
        });
        if (mc.isPaused() || mc.player == null) return;
        for (Show s : shows.values()) {
            double away = mc.player.position().distanceTo(s.on.middle()), t = s.t(0);
            boolean night = Ground.night(s.on.level), few = Ground.few(), far = away > (s.what().frame(s.way()) == RivalShow.Frame.HILL ? GateScenes.SEEN : GateScenes.PEOPLE);
            if (s.on.level.getGameTime() % 40 == 0 || s.spots.isEmpty()) s.spots = s.what().frame(s.way()) == RivalShow.Frame.SQUARE ? RivalShow.spots(s.on::top) : List.of();
            CreatureEntity ruler = null;
            if (!far) for (RivalShow.Actor a : RivalShow.people(s.what(), s.way(), s.kind(), s.m.amount(), night, few, s.spots, t)) {
                CreatureEntity c = s.on.stands(a.nth(), a.ours() ? s.m.ours() : s.m.theirs(), a.ours() ? 0 : a.ruler() ? s.m.crown() : s.m.dress(), a.x(), a.z(), a.turn(), a.size(), a.pose());
                if (a.ruler()) ruler = c;
            }
            s.on.others();
            if (s.what() == What.GIVES_IN && !(mc.screen instanceof CityTalkScreen)) { // it gets up to talk
                if (s.kneels == null || s.kneels.isRemoved()) s.kneels = s.on.level.getEntitiesOfClass(CreatureEntity.class, new AABB(s.on.at).inflate(12), c -> !Ground.actor(c) && dev.primordia.core.look.Dress.unpack(c.dress(), 0).job() == dev.primordia.core.look.Dress.Job.RULER).stream().findFirst().orElse(null);
                if (s.kneels != null) s.kneels.staged(GatePoses.kneels(t));
            }
            for (int i = 0; i < s.carts.length; i++) s.cart(i, far ? null : RivalShow.cart(s.what(), s.way(), i, s.m.amount(), night, t));
            if (away < GateScenes.PEOPLE && !CityMoment.on()) heard(s, ruler, away);
            s.before = s.since(0);
        }
    }

    // ---- heard ------------------------------------------------------------------------------------------------------------------

    private static boolean comes(Show s, double second) { return s.before < second && s.since(0) >= second; }

    private static void heard(Show s, CreatureEntity ruler, double away) {
        Ground g = s.on;
        switch (s.what()) {
            case BEATEN -> {
                if (comes(s, 0)) g.sound(4, 11, PrimordiaSounds.BATTLE_HORN_BROKEN.get(), 1.2f, 1);
                if (comes(s, 1.2)) g.sound(0, 3, PrimordiaSounds.CHEER.get(), 1.2f, 1);
            }
            case NEMESIS -> {
                if (comes(s, 0.3)) g.sound(0, 20, PrimordiaSounds.BATTLE_HORN_THEIRS.get(), 1.5f, 1);
                if (comes(s, RivalShow.SNAPS)) g.sound(-1.6, 4, PrimordiaSounds.CITY_ANTHEM_BREAKS.get(), 1, 1);
                if (comes(s, RivalShow.PLANTS)) g.sound(3, 5, net.minecraft.sounds.SoundEvents.WOOD_PLACE, 1, 0.6f);
                if (!comes(s, RivalShow.ROARS)) return;
                if (s.kind() == CityFront.Kind.PREACHER) g.sound(0, 5, PrimordiaSounds.TRIBE_FLUTE.get(), 1.2f, 0.8f);
                else if (s.kind() == CityFront.Kind.TRADER) g.sound(0, 4, net.minecraft.sounds.SoundEvents.CHAIN_FALL, 1.2f, 1.6f);
                else if (ruler != null) for (Voice.Layer l : Voice.speak(Voices.profile(ruler), Voice.Utterance.ROAR, new java.util.Random())) {
                    SoundEvent v = Voices.sound(l.sound());
                    if (v != null) g.sound(0.6, 6, v, l.volume() * 1.3f, l.pitch());
                }
            }
            case GIVES_IN -> { if (comes(s, 0)) g.sound(0, 0, PrimordiaSounds.TOWN_BELL.get(), 1, 0.7f); }
            case LEADING, LAST_PUSH -> {
                if (away < GateScenes.HEARD) GateScenes.sounds(g, s.way() == Bar.FORCE ? CityFront.Kind.RAIDER : s.way() == Bar.TRADE ? CityFront.Kind.TRADER : CityFront.Kind.PREACHER, false);
                if (s.what() == What.LAST_PUSH && g.level.getDayTime() % 24000 == 0) RingLight.flat(PrimordiaSounds.TOWN_BELL.get(), 0.8f, 0.8f);
                if (s.way() == Bar.FORCE) for (double[] f : fx(s, null, Vec3.ZERO, 0).campfires(s.m.amount())) if (g.level.random.nextInt(Ground.few() ? 6 : 2) == 0) {
                    Vec3 p = g.to(f[0] + (g.level.random.nextDouble() - 0.5) * 0.5, f[1], f[2] + (g.level.random.nextDouble() - 0.5) * 0.5);
                    g.level.addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, 0, 0.04, 0);
                }
            }
            default -> {}
        }
    }

    // ---- drawn ------------------------------------------------------------------------------------------------------------------

    public static boolean on() { return !shows.isEmpty(); }

    private static GateFx fx(Show s, FxPen pen, Vec3 cam, double t) {
        Vec3 o = s.on.middle().subtract(cam);
        return new GateFx(pen, o.x, o.y, o.z, s.on.outX, s.on.outZ, s.on::top, t);
    }

    private static boolean shown(Show s, Vec3 cam, double more) { return s.on.level == Minecraft.getInstance().level && cam.distanceTo(s.on.middle()) < GateScenes.SEEN + more; }

    public static void props(FxPen pen, Vec3 cam, float partial, IntConsumer light) {
        for (Show s : shows.values()) if (shown(s, cam, 0)) {
            light.accept(LevelRenderer.getLightColor(s.on.level, BlockPos.containing(s.on.to(0, 3, 6))));
            fx(s, pen, cam, GateScenes.seconds(s.on.level, partial)).show(s.what(), s.way(), s.kind(), s.m.nth(), s.m.amount(), GateScenes.dye(s.m.dye()), GateScenes.dye(s.m.own()), s.spots, s.since(partial));
        }
    }

    @SubscribeEvent
    public static void lights(RenderLevelStageEvent e) {
        if (shows.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Vec3 cam = e.getCamera().getPosition();
        List<Show> all = shows.values().stream().filter(s -> shown(s, cam, s.what() == What.LAST_PUSH ? s.m.far() : 0)).toList();
        if (all.isEmpty()) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        for (Show s : all) {
            Ground g = s.on;
            double t = GateScenes.seconds(g.level, partial), dark = Ground.night(g.level) ? 1 : 0.35;
            LightRing.Light light = LightRing.Light.of(s.way());
            switch (s.what()) {
                case EYES -> { // sun on something bright, every few seconds
                    double k = Math.pow(Math.max(0, Math.sin(t * 1.3)), 40);
                    GrantLight.spark(g.to(-0.6, 1.8, -0.8).subtract(cam), 0.7 * k, 0xFFFFFF, 0xFFF0C0, k);
                    GrantLight.glow(g.to(-0.6, 1.8, -0.8).subtract(cam), 1.8, 0xFFF4D0, 0.6 * k);
                }
                case CHOSEN -> {
                    double[] w = GateFx.WARNS[s.m.nth() % GateFx.WARNS.length];
                    double y = g.top(w[0], w[1]);
                    if (!Double.isNaN(y)) GrantLight.glow(g.to(w[0], y + 1.4, w[1] + 0.3).subtract(cam), 1.6, light.mid, 0.16 + 0.1 * dark);
                }
                case LEADING, LAST_PUSH -> {
                    if (s.way() == Bar.FORCE) for (double[] f : fx(s, null, cam, t).campfires(s.m.amount())) GrantLight.glow(g.to(f[0], f[1] + 0.4, f[2]).subtract(cam), 2 + 0.12 * Math.sin(t * 9 + f[0]), 0xFF8A30, 0.5 * dark);
                    if (s.what() == What.LAST_PUSH) RingLight.still(g.level, Vec3.atBottomCenterOf(s.m.bell()), s.m.far(), light, RivalShow.breath(t) * Ease.soft(0, 2, s.since(partial)), t, cam);
                }
                case SHORED -> { if (s.way() == Bar.SWAY) for (int k = 0; k < Math.min(RivalShow.STACKS, s.m.amount()); k++) for (double[] l : fx(s, null, cam, t).shoredLamps(k)) GrantLight.glow(g.to(l[0], l[1], l[2]).subtract(cam), 1.2, 0xFFC860, 0.45 * dark); }
                default -> {}
            }
        }
        GrantLight.end();
    }
}
