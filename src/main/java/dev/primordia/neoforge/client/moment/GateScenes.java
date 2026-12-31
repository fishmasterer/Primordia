package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.GatePoses;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.CityFront.Kind;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.GateFx;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.GatePayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
    private static final int SILENT = 160;
    /** How far off its things are drawn, its people are there, and it is heard. */
    private static final double SEEN = 112, PEOPLE = 64, HEARD = 40;
    private static final int FIRST_ID = -7_930_000;
    /** One who comes this near sees no eyes on a Hermit's wall any more. */
    private static final double SHY = 14;

    private static final class Gate {
        final ClientLevel level;
        final Map<Integer, CreatureEntity> bodies = new HashMap<>();
        GatePayload m;
        long heard;
        boolean night;

        Gate(ClientLevel level) { this.level = level; }

        Kind kind() { return Kind.values()[m.kind()]; }

        Kind extra() { return m.extra() < 0 ? null : Kind.values()[m.extra()]; }

        Vec3 at() { return Vec3.atBottomCenterOf(m.gate()); }

        /** A place of the gate's in the world. */
        Vec3 to(double x, double y, double z) { return at().add(x * m.outZ() + z * m.outX(), y, -x * m.outX() + z * m.outZ()); }

        /** How high one stands there over the gate's ground, or NaN over water and what isn't loaded. */
        double top(double x, double z) {
            Vec3 p = to(x, 0, z);
            int bx = (int) Math.floor(p.x), bz = (int) Math.floor(p.z), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            return y <= level.getMinBuildHeight() || Math.abs(y - m.gate().getY()) > 2 || !level.getFluidState(new BlockPos(bx, y - 1, bz)).isEmpty() ? Double.NaN : y - m.gate().getY();
        }

        void empty() {
            for (CreatureEntity c : bodies.values()) level.removeEntity(c.getId(), Entity.RemovalReason.DISCARDED);
            bodies.clear();
        }
    }

    private static final Map<UUID, Gate> gates = new HashMap<>();
    private static int nextId = FIRST_ID;

    /** The server says what stands there. */
    public static void told(GatePayload m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || m.kind() < 0 || m.kind() >= Kind.values().length || m.extra() >= Kind.values().length || Math.abs(m.outX()) + Math.abs(m.outZ()) != 1) return;
        Gate g = gates.get(m.city());
        if (g == null || g.level != level) {
            if (g != null) g.empty();
            gates.put(m.city(), g = new Gate(level));
        }
        if (g.m != null && !(g.m.kind() == m.kind() && g.m.gate().equals(m.gate()) && g.m.dress() == m.dress() && g.m.people().equals(m.people()))) g.empty();
        g.m = m;
        g.heard = level.getGameTime();
    }

    private static boolean few() { return Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL; }

    private static double seconds(ClientLevel level, float partial) { return (level.getGameTime() % 1_728_000 + partial) / 20; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (gates.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        gates.values().removeIf(g -> {
            boolean gone = g.level != mc.level || g.level.getGameTime() - g.heard > SILENT;
            if (gone) g.empty();
            return gone;
        });
        if (mc.isPaused() || mc.player == null) return;
        for (Gate g : gates.values()) {
            double away = mc.player.position().distanceTo(g.at());
            long time = g.level.getDayTime() % 24000;
            boolean night = time >= 13000 && time < 23000;
            if (night != g.night || away > PEOPLE + 8) g.empty();
            g.night = night;
            if (away < PEOPLE) people(g);
            if (away < HEARD && !CityMoment.on()) {
                sounds(g);
                bits(g);
            }
        }
    }

    private static void people(Gate g) {
        double t = seconds(g.level, 0);
        boolean looks = g.level.getGameTime() % 20 == 0;
        for (CityFront.Stand s : CityFront.people(g.kind(), g.night, few())) {
            CreatureEntity c = g.bodies.get(s.nth());
            if (looks && g.m.people().isPresent()) {
                double y = g.top(s.x(), s.z());
                if (Double.isNaN(y)) {
                    if (c != null) g.level.removeEntity(g.bodies.remove(s.nth()).getId(), Entity.RemovalReason.DISCARDED);
                    continue;
                }
                if (c == null) g.bodies.put(s.nth(), c = body(g, s, y));
                else if (Math.abs(c.getY() - g.m.gate().getY() - y) > 0.1) c.setPos(g.to(s.x(), y, s.z()));
            }
            if (c == null) continue;
            c.setOnGround(true);
            c.staged(GatePoses.of(g.kind(), s.nth(), t));
        }
    }

    private static CreatureEntity body(Gate g, CityFront.Stand s, double y) {
        CreatureEntity c = Primordia.CREATURE.get().create(g.level);
        c.setNoAi(true);
        c.setGenome(g.m.people().orElseThrow());
        c.setDress(g.m.dress());
        c.getAttribute(Attributes.SCALE).setBaseValue(s.size());
        c.setNoGravity(true);
        c.noPhysics = true;
        c.setSilent(true);
        c.setInvulnerable(true);
        c.scenery();
        if (nextId < FIRST_ID - 9_000) nextId = FIRST_ID;
        c.setId(nextId--);
        c.setUUID(UUID.randomUUID());
        Vec3 at = g.to(s.x(), y, s.z());
        float yaw = (float) -(s.turn() + Math.toDegrees(Math.atan2(g.m.outX(), g.m.outZ())));
        c.moveTo(at.x, at.y, at.z, yaw, 0);
        c.yRotO = c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = yaw;
        g.level.addEntity(c);
        return c;
    }

    /** Whether this body only stands before a gate. */
    public static boolean actor(Entity e) { return e.getId() <= FIRST_ID && e.getId() > FIRST_ID - 10_000; }

    // ---- heard ------------------------------------------------------------------------------------------------------------------

    private static void sounds(Gate g) {
        long now = g.level.getGameTime();
        RandomSource r = g.level.random;
        switch (g.kind()) {
            case RAIDER -> { if (now % (long) (GatePoses.STEP * 20) == 0) sound(g, -6, 5, PrimordiaSounds.SIEGE_DRUM.get(), 0.4f, 0.9f); }
            case PREACHER -> {
                if (g.night) return;
                if (now % 160 == 0) sound(g, 5, 7, PrimordiaSounds.TRIBE_FLUTE.get(), 0.5f, 0.9f);
                if (now % 160 == 80) sound(g, 0, 2, PrimordiaSounds.FESTIVAL_CHIME.get(), 0.5f, 1);
            }
            case TRADER -> {
                if (g.night) return;
                if (r.nextInt(130) == 0) sound(g, 5, 7, PrimordiaSounds.LIFE_DAY_CHATTER.get(), 0.5f, 1);
                if (r.nextInt(170) == 0) sound(g, 6, 5, SoundEvents.CHAIN_HIT, 0.35f, 1.7f);
            }
            case BUILDER -> { if (!g.night && now % 80 < 40 && now % 13 == 0) sound(g, -8, 5, now % 2 == 0 ? SoundEvents.STONE_HIT : SoundEvents.WOOD_HIT, 0.6f, 0.8f + r.nextFloat() * 0.2f); }
            case HERMIT -> { if (!g.m.open() && now % 240 == 0) sound(g, 0, 4, SoundEvents.ELYTRA_FLYING, 0.08f, 0.5f); }
        }
    }

    private static void sound(Gate g, double x, double z, SoundEvent s, float volume, float pitch) {
        Vec3 p = g.to(x, 1, z);
        g.level.playLocalSound(p.x, p.y, p.z, s, SoundSource.AMBIENT, volume, pitch, false);
    }

    /** Fire on the braziers. */
    private static void bits(Gate g) {
        RandomSource r = g.level.random;
        if (few() && r.nextInt(3) > 0) return;
        for (double[] f : fx(g, null, Vec3.ZERO, 0).flames(g.kind())) {
            Vec3 p = g.to(f[0], f[1], f[2]);
            if (r.nextInt(2) == 0) g.level.addParticle(ParticleTypes.FLAME, p.x + (r.nextDouble() - 0.5) * 0.5, p.y, p.z + (r.nextDouble() - 0.5) * 0.5, 0, 0.03 + r.nextDouble() * 0.03, 0);
            if (r.nextInt(8) == 0) g.level.addParticle(ParticleTypes.SMOKE, p.x, p.y + 0.6, p.z, 0, 0.05, 0);
        }
    }

    // ---- drawn ------------------------------------------------------------------------------------------------------------------

    public static boolean on() { return !gates.isEmpty(); }

    private static GateFx fx(Gate g, FxPen pen, Vec3 cam, double t) {
        Vec3 o = g.at().subtract(cam);
        return new GateFx(pen, o.x, o.y, o.z, g.m.outX(), g.m.outZ(), g::top, t);
    }

    private static boolean shown(Gate g, Vec3 cam) { return g.level == Minecraft.getInstance().level && cam.distanceTo(g.at()) < SEEN; }

    public static void props(FxPen pen, Vec3 cam, float partial, java.util.function.IntConsumer light) {
        for (Gate g : gates.values()) if (shown(g, cam)) {
            light.accept(LevelRenderer.getLightColor(g.level, BlockPos.containing(g.to(0, 3, 8))));
            fx(g, pen, cam, seconds(g.level, partial)).front(g.kind(), g.extra(), DyeColor.byName(g.m.dye(), DyeColor.WHITE).getName());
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
            double t = seconds(g.level, e.getPartialTick().getGameTimeDeltaPartialTick(false)), dark = g.night ? 1 : 0.35;
            GateFx fx = fx(g, null, cam, t);
            for (double[] f : fx.flames(g.kind())) GrantLight.glow(g.to(f[0], f[1] + 0.3, f[2]).subtract(cam), 1.8 + 0.12 * Math.sin(t * 9 + f[0]), 0xFF8A30, 0.5 * dark);
            for (double[] l : fx.lamps(g.kind())) GrantLight.glow(g.to(l[0], l[1], l[2]).subtract(cam), 1.2, 0xFFC860, 0.45 * dark);
            if (g.kind() == Kind.HERMIT && !g.m.open()) alone(g, cam, t);
        }
        GrantLight.end();
    }

    /** Low mist before a Hermit's gate, and a pair of eyes on its wall that look away from whoever comes close. */
    private static void alone(Gate g, Vec3 cam, double t) {
        for (int i = 0; i < (few() ? 8 : 24); i++) {
            double x = (i * 7.3 + t * 0.25) % 26 - 13, z = 1.5 + i * 5.1 % 11, y = g.top(x, z);
            if (!Double.isNaN(y)) GrantLight.glow(g.to(x, y + 0.5 + 0.2 * Math.sin(t * 0.5 + i), z).subtract(cam), 2.4, 0x8E9C98, 0.07 * Math.min(1, (13 - Math.abs(x)) / 3));
        }
        Vec3 wall = g.to(-7, 0, -CityFront.CLEAR);
        double y = g.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(wall.x), (int) Math.floor(wall.z)) - g.m.gate().getY();
        if (y < 3 || y > 12 || t % 7 < 0.18 || cam.distanceTo(wall) < SHY) return; // no wall, or it blinks
        for (int s = -1; s <= 1; s += 2) GrantLight.spark(g.to(-7 + s * 0.17, y + 0.45, -CityFront.CLEAR + 0.6).subtract(cam), 0.09, 0xFFF6C0, 0xE8C040, 0.9);
    }
}
