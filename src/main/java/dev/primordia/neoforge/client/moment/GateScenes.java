package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.GatePoses;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.CityFront.Kind;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.GateFx;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.GatePayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.Heightmap;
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

/**
 * What stands before the gates of rival cities near this player ({@link CityFront}, docs/city-moments.md). The people are this client's own and
 * nobody can touch them.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GateScenes {
    private GateScenes() {}

    /** Ticks without word from the server after which it is gone. */
    static final int SILENT = 160;
    /** How far off its things are drawn, its people are there, and it is heard. */
    static final double SEEN = 112, PEOPLE = 64, HEARD = 40;
    /** One who comes this near sees no eyes on a Hermit's wall any more. */
    private static final double SHY = 14;

    private record Gate(GatePayload m, Ground on, long[] heard) {
        Kind kind() { return Kind.values()[m.kind()]; }

        Kind extra() { return m.extra() < 0 ? null : Kind.values()[m.extra()]; }

        /** How high the wall stands beside the gate, or 0 where there is none. */
        double wall() {
            Vec3 p = on.to(-7, 0, -CityFront.CLEAR);
            double y = on.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(p.x), (int) Math.floor(p.z)) - m.gate().getY();
            return y < 3 || y > 12 ? 0 : y;
        }
    }

    private static final Map<UUID, Gate> gates = new HashMap<>();

    /** The server says what stands there. */
    public static void told(GatePayload m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || m.kind() < 0 || m.kind() >= Kind.values().length || m.extra() >= Kind.values().length || Math.abs(m.outX()) + Math.abs(m.outZ()) != 1) return;
        Gate g = gates.get(m.city());
        if (g == null || g.on.level != level || !g.m.equals(m)) {
            if (g != null) g.on.empty();
            gates.put(m.city(), g = new Gate(m, new Ground(level, m.gate(), m.outX(), m.outZ()), new long[1]));
        }
        g.heard[0] = level.getGameTime();
    }

    static double seconds(ClientLevel level, float partial) { return (level.getGameTime() % 1_728_000 + partial) / 20; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (gates.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        gates.values().removeIf(g -> {
            boolean gone = g.on.level != mc.level || g.on.level.getGameTime() - g.heard[0] > SILENT;
            if (gone) g.on.empty();
            return gone;
        });
        if (mc.isPaused() || mc.player == null) return;
        for (Gate g : gates.values()) {
            double away = mc.player.position().distanceTo(g.on.middle()), t = seconds(g.on.level, 0);
            if (away < PEOPLE) for (CityFront.Stand s : CityFront.people(g.kind(), Ground.night(g.on.level), Ground.few()))
                g.on.stands(s.nth(), g.m.people(), g.m.dress(), s.x(), s.z(), s.turn(), s.size(), GatePoses.of(g.kind(), s.nth(), t));
            g.on.others();
            if (away < HEARD && !CityMoment.on()) {
                sounds(g.on, g.kind(), g.m.open());
                bits(g);
            }
        }
    }

    // ---- heard ------------------------------------------------------------------------------------------------------------------

    static void sounds(Ground g, Kind kind, boolean open) {
        long now = g.level.getGameTime();
        RandomSource r = g.level.random;
        boolean night = Ground.night(g.level);
        switch (kind) {
            case RAIDER -> { if (now % (long) (GatePoses.STEP * 20) == 0) g.sound(-6, 5, PrimordiaSounds.SIEGE_DRUM.get(), 0.4f, 0.9f); }
            case PREACHER -> {
                if (night) return;
                if (now % 160 == 0) g.sound(5, 7, PrimordiaSounds.TRIBE_FLUTE.get(), 0.5f, 0.9f);
                if (now % 160 == 80) g.sound(0, 2, PrimordiaSounds.FESTIVAL_CHIME.get(), 0.5f, 1);
            }
            case TRADER -> {
                if (night) return;
                if (r.nextInt(130) == 0) g.sound(5, 7, PrimordiaSounds.LIFE_DAY_CHATTER.get(), 0.5f, 1);
                if (r.nextInt(170) == 0) g.sound(6, 5, SoundEvents.CHAIN_HIT, 0.35f, 1.7f);
            }
            case BUILDER -> { if (!night && now % 80 < 40 && now % 13 == 0) g.sound(-8, 5, now % 2 == 0 ? SoundEvents.STONE_HIT : SoundEvents.WOOD_HIT, 0.6f, 0.8f + r.nextFloat() * 0.2f); }
            case HERMIT -> { if (!open && now % 240 == 0) g.sound(0, 4, SoundEvents.ELYTRA_FLYING, 0.08f, 0.5f); }
        }
    }

    /** Fire on the braziers. */
    private static void bits(Gate g) {
        RandomSource r = g.on.level.random;
        if (Ground.few() && r.nextInt(3) > 0) return;
        for (double[] f : fx(g, null, Vec3.ZERO, 0).flames(g.kind())) {
            Vec3 p = g.on.to(f[0], f[1], f[2]);
            if (r.nextInt(2) == 0) g.on.level.addParticle(ParticleTypes.FLAME, p.x + (r.nextDouble() - 0.5) * 0.5, p.y, p.z + (r.nextDouble() - 0.5) * 0.5, 0, 0.03 + r.nextDouble() * 0.03, 0);
            if (r.nextInt(8) == 0) g.on.level.addParticle(ParticleTypes.SMOKE, p.x, p.y + 0.6, p.z, 0, 0.05, 0);
        }
    }

    // ---- drawn ------------------------------------------------------------------------------------------------------------------

    public static boolean on() { return !gates.isEmpty(); }

    private static GateFx fx(Gate g, FxPen pen, Vec3 cam, double t) {
        Vec3 o = g.on.middle().subtract(cam);
        return new GateFx(pen, o.x, o.y, o.z, g.m.outX(), g.m.outZ(), g.on::top, t);
    }

    private static boolean shown(Gate g, Vec3 cam) { return g.on.level == Minecraft.getInstance().level && cam.distanceTo(g.on.middle()) < SEEN; }

    static String dye(String s) { return DyeColor.byName(s, DyeColor.WHITE).getName(); }

    public static void props(FxPen pen, Vec3 cam, float partial, java.util.function.IntConsumer light) {
        for (Gate g : gates.values()) if (shown(g, cam)) {
            light.accept(LevelRenderer.getLightColor(g.on.level, BlockPos.containing(g.on.to(0, 3, 8))));
            GateFx fx = fx(g, pen, cam, seconds(g.on.level, partial));
            fx.front(g.kind(), g.extra(), dye(g.m.dye()));
            if (g.kind() == Kind.HERMIT && g.wall() > 0) fx.leaves(g.m.open());
        }
    }

    @SubscribeEvent
    public static void lights(RenderLevelStageEvent e) {
        if (gates.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Vec3 cam = e.getCamera().getPosition();
        List<Gate> all = gates.values().stream().filter(g -> shown(g, cam)).toList();
        if (all.isEmpty()) return;
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        for (Gate g : all) {
            double t = seconds(g.on.level, e.getPartialTick().getGameTimeDeltaPartialTick(false)), dark = Ground.night(g.on.level) ? 1 : 0.35;
            GateFx fx = fx(g, null, cam, t);
            for (double[] f : fx.flames(g.kind())) GrantLight.glow(g.on.to(f[0], f[1] + 0.3, f[2]).subtract(cam), 1.8 + 0.12 * Math.sin(t * 9 + f[0]), 0xFF8A30, 0.5 * dark);
            for (double[] l : fx.lamps(g.kind())) GrantLight.glow(g.on.to(l[0], l[1], l[2]).subtract(cam), 1.2, 0xFFC860, 0.45 * dark);
            if (g.kind() == Kind.HERMIT && !g.m.open()) alone(g, cam, t);
        }
        GrantLight.end();
    }

    /** Low mist before a Hermit's gate, and a pair of eyes on its wall that look away from whoever comes close. */
    private static void alone(Gate g, Vec3 cam, double t) {
        for (int i = 0; i < (Ground.few() ? 8 : 24); i++) {
            double x = (i * 7.3 + t * 0.25) % 26 - 13, z = 1.5 + i * 5.1 % 11, y = g.on.top(x, z);
            if (!Double.isNaN(y)) GrantLight.glow(g.on.to(x, y + 0.5 + 0.2 * Math.sin(t * 0.5 + i), z).subtract(cam), 2.4, 0x8E9C98, 0.07 * Math.min(1, (13 - Math.abs(x)) / 3));
        }
        double y = g.wall();
        if (y == 0 || t % 7 < 0.18 || cam.distanceTo(g.on.to(-7, 0, -CityFront.CLEAR)) < SHY) return; // no wall, or it blinks
        for (int s = -1; s <= 1; s += 2) GrantLight.spark(g.on.to(-7 + s * 0.17, y + 0.45, -CityFront.CLEAR + 0.6).subtract(cam), 0.09, 0xFFF6C0, 0xE8C040, 0.9);
    }
}
