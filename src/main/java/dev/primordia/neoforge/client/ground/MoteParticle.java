package dev.primordia.neoforge.client.ground;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Hide;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;

/** One of the mod's own particles ({@link Motes}). */
public final class MoteParticle extends TextureSheetParticle {
    /** The most of them alive at once; past it no more are made. */
    static final int MOST = 400;
    /** How many there are: those that ticked last, and the ones made since. The game drops particles without a word, so they can't be counted out. */
    private static int alive, ticked;

    private final Motes kind;
    private final float size, seen;
    private final double homeX, homeY, homeZ;

    MoteParticle(Motes kind, ClientLevel level, SpriteSet sprites, double x, double y, double z, double vx, double vy, double vz) {
        super(level, x, y, z);
        alive++;
        this.kind = kind;
        homeX = x;
        homeY = y;
        homeZ = z;
        xd = vx;
        yd = vy;
        zd = vz;
        float r = random.nextFloat();
        switch (kind) {
            case DUST -> set(16 + (int) (r * 16), 0.16f + r * 0.12f, 0.75f, -0.004f, 0.88f);
            case SILT -> set(40 + (int) (r * 30), 0.18f + r * 0.14f, 0.6f, 0.002f, 0.86f);
            case SNOW_PUFF -> set(12 + (int) (r * 10), 0.07f + r * 0.05f, 1, 0.25f, 0.94f);
            case MUD, GRIT -> set(14 + (int) (r * 10), 0.08f + r * 0.05f, 1, 0.6f, 0.97f);
            case DRIP -> set(24, 0.06f + r * 0.03f, 0.9f, 0.7f, 0.98f);
            case BOND, KIN -> set(22 + (int) (r * 10), 0.13f + r * 0.04f, 1, -0.02f, 0.86f);
            case NOTE -> set(26 + (int) (r * 8), 0.13f + r * 0.04f, 1, -0.03f, 0.9f);
            case ANGRY -> set(14, 0.15f + r * 0.05f, 1, -0.01f, 0.8f);
            case HIT -> set(5 + (int) (r * 3), 0.2f + r * 0.16f, 1, 0, 0.6f);
            case CLAW -> set(6, 0.75f, 1, 0, 0.6f);
            case CHARGE -> set(16 + (int) (r * 12), 0.2f + r * 0.14f, 0.8f, -0.004f, 0.86f);
            case SHELL -> set(30 + (int) (r * 16), 0.08f + r * 0.05f, 1, 0.6f, 0.96f);
            case SCENT -> set(50 + (int) (r * 20), 0.11f + r * 0.05f, 0.8f, -0.002f, 0.9f);
            case LEVEL -> set(20, 0.2f, 1, 0, 0.93f);
            case BREATH -> set(22 + (int) (r * 10), 0.09f + r * 0.04f, 0.5f, -0.01f, 0.9f);
            case DROOL -> set(26, 0.07f, 0.9f, 0.4f, 0.98f);
            case FLY -> set(40 + (int) (r * 20), 0.07f, 1, 0, 0.9f);
            case SLEEP -> set(44, 0.12f, 0.85f, -0.012f, 0.9f);
            case FUR, FEATHER -> set(34 + (int) (r * 16), 0.1f + r * 0.05f, 1, 0.1f, 0.88f);
            case SCALE, PLATE -> set(18 + (int) (r * 10), 0.08f + r * 0.05f, 1, 0.7f, 0.97f);
            case INSECT -> set(80 + (int) (r * 60), 0.05f, 1, 0, 0.9f);
            case FIREFLY -> set(120 + (int) (r * 80), 0.07f, 1, 0, 0.9f);
            case EMBER -> set(30 + (int) (r * 40), 0.05f + r * 0.04f, 1, -0.02f, 0.95f);
            case SEED -> set(160 + (int) (r * 80), 0.08f + r * 0.03f, 0.9f, 0.008f, 0.96f);
            case STREAK -> set(24 + (int) (r * 16), 0.14f + r * 0.08f, 0.45f, 0, 1);
            case BUBBLE -> set(50 + (int) (r * 40), 0.04f + r * 0.05f, 0.7f, -0.05f, 0.9f);
            case PLANKTON -> set(120 + (int) (r * 80), 0.03f + r * 0.03f, 0.6f, 0, 0.96f);
            case SPORE -> set(140 + (int) (r * 80), 0.04f + r * 0.03f, 0.8f, 0.004f, 0.95f);
            case GLOWDUST -> set(120 + (int) (r * 80), 0.04f + r * 0.02f, 0.9f, -0.001f, 0.95f);
            case DNA -> set(60, 0.12f + r * 0.04f, 1, 0, 0.86f);
        }
        if (kind == Motes.FUR || kind == Motes.FEATHER || kind == Motes.SCALE || kind == Motes.PLATE || kind == Motes.SHELL || kind == Motes.CLAW) oRoll = roll = r * 6.28f;
        size = quadSize;
        seen = alpha;
        hasPhysics = gravity > 0;
        pickSprite(sprites);
    }

    private void set(int life, float size, float alpha, float gravity, float friction) {
        lifetime = life;
        quadSize = size;
        this.alpha = alpha;
        this.gravity = gravity;
        this.friction = friction;
    }

    @Override
    public float getQuadSize(float partial) {
        float t = Math.min(1, (age + partial) / lifetime);
        return switch (kind) {
            case DUST, SILT, CHARGE, BREATH -> size * (0.7f + 0.9f * t);
            case SLEEP -> size * Math.min(1, 0.3f + t * 2);
            case CLAW, HIT -> size * (0.8f + 0.4f * t);
            default -> size;
        };
    }

    @Override
    public void tick() {
        ticked++;
        oRoll = roll;
        super.tick();
        float t = (float) age / lifetime;
        alpha = seen * Math.min(1, (1 - t) * (kind == Motes.DUST || kind == Motes.SILT || kind == Motes.CHARGE || kind == Motes.BREATH ? 1.4f : 4));
        switch (kind) {
            case DRIP, DROOL -> { if (onGround) remove(); }
            case NOTE, SLEEP, SCENT, EMBER -> xd += 0.004 * Math.sin(age * 0.35 + lifetime);
            case FUR, FEATHER -> {
                roll += onGround ? 0 : 0.08f;
                xd += 0.003 * Math.sin(age * 0.4 + lifetime);
            }
            case SCALE, PLATE, SHELL -> roll += onGround ? 0 : 0.3f;
            case FLY, INSECT, FIREFLY -> { // about the place it was made
                xd += (random.nextDouble() - 0.5) * 0.07 + (homeX - x) * 0.03;
                yd += (random.nextDouble() - 0.5) * 0.05 + (homeY - y) * 0.03;
                zd += (random.nextDouble() - 0.5) * 0.07 + (homeZ - z) * 0.03;
            }
            case DNA -> {
                var me = Minecraft.getInstance().player;
                if (me == null || age < 8) break;
                double dx = me.getX() - x, dy = me.getY(0.5) - y, dz = me.getZ() - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz), pull = 0.02 + 0.004 * age;
                if (d < 0.5) remove();
                xd += dx / d * pull;
                yd += dy / d * pull;
                zd += dz / d * pull;
            }
            case SEED, SPORE, PLANKTON, GLOWDUST -> { // borne by whatever moves there
                xd += 0.0012 * Math.sin(age * 0.05 + lifetime) + (kind == Motes.SEED ? 0.0012 : 0);
                zd += 0.0012 * Math.cos(age * 0.04 + lifetime);
                alpha = seen * Math.min(1, Math.min(age / 15f, (1 - t) * 4));
            }
            case BUBBLE -> { if (level.getFluidState(net.minecraft.core.BlockPos.containing(x, y + 0.1, z)).isEmpty()) remove(); }
            case STREAK -> alpha = seen * (float) Math.sin(Math.PI * t);
            default -> { }
        }
        if (kind == Motes.FIREFLY) alpha = Math.max(0, (float) Math.sin(age * 0.16 + lifetime)) * Math.min(1, (1 - t) * 4);
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    @Override
    protected int getLightColor(float partial) { return kind == Motes.HIT || kind == Motes.DNA || kind == Motes.BOND || kind == Motes.LEVEL || kind == Motes.FIREFLY || kind == Motes.EMBER || kind == Motes.GLOWDUST ? LightTexture.FULL_BRIGHT : super.getLightColor(partial); }

    /** Makes one that is only there for the air of a place. The first to go without when there are many. */
    static void ambient(Motes kind, double x, double y, double z, double vx, double vy, double vz, int rgb) {
        if (alive < MOST * 5 / 8) add(kind, x, y, z, vx, vy, vz, rgb);
    }

    private static final EnumMap<Motes, SpriteSet> SPRITES = new EnumMap<>(Motes.class);

    /** One the server or {@link #add} asked for. */
    @Nullable
    private static Particle make(Motes m, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        if (m.plain != null && !Grounding.on()) {
            Minecraft.getInstance().particleEngine.createParticle(m.plain, x, y, z, vx, vy, vz);
            return null;
        }
        if (alive >= MOST) return null;
        Motes kind = m;
        int rgb = -1;
        if (m == Motes.HIT || m == Motes.NOTE) {
            Genome of = near(level, x, y, z);
            if (m == Motes.HIT && of != null && level.random.nextInt(4) > 0) { // a flash for some, and bits of the body for the rest
                kind = chip(of);
                rgb = level.random.nextInt(3) == 0 ? of.paint().accent() : of.paint().base();
                double out = 0.06 + level.random.nextDouble() * 0.1, way = level.random.nextDouble() * Math.PI * 2;
                vx = Math.cos(way) * out;
                vy = 0.08 + level.random.nextDouble() * 0.12;
                vz = Math.sin(way) * out;
            } else if (m == Motes.NOTE) {
                rgb = of == null ? 0xFFE58A : bright(of.paint().detail());
                vx = vz = 0;
                vy = 0.03;
            }
        }
        MoteParticle p = new MoteParticle(kind, level, SPRITES.get(kind), x, y, z, vx, vy, vz);
        if (rgb != -1) p.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
        return p;
    }

    /** A colour as light as it gets without turning paler: a dark one could not be seen on the ground. */
    private static int bright(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, most = Math.max(1, Math.max(r, Math.max(g, b)));
        return r * 255 / most << 16 | g * 255 / most << 8 | b * 255 / most;
    }

    /** The body at a place, or null. */
    @Nullable
    private static Genome near(ClientLevel level, double x, double y, double z) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(x, y, z, x, y, z).inflate(1))) {
            Genome g = Grounding.design(e);
            if (g != null) return g;
        }
        return null;
    }

    /** What comes off a body: feathers with feathered wings, else by its hide. */
    private static Motes chip(Genome g) {
        for (var p : g.parts()) if (p.partId().contains("feather")) return Motes.FEATHER;
        return switch (Hide.of(g, CreatureLook.seedOf(g))) {
            case FUR -> Motes.FUR;
            case PLATES, FACETS -> Motes.PLATE;
            case SCALES, SMOOTH -> Motes.SCALE;
        };
    }

    /** Bits of a body that a blow knocks off, flying the way it went, a way of length 1. None where creatures are drawn plainly. */
    public static void chips(LivingEntity of, double x, double y, double z, double wayX, double wayZ, int n) {
        Genome g = Grounding.on() ? Grounding.design(of) : null;
        if (g == null) return;
        Motes kind = chip(g);
        var r = of.getRandom();
        for (int i = 0; i < n; i++) add(kind, x, y + r.nextGaussian() * 0.1, z, wayX * (0.06 + r.nextDouble() * 0.14) + r.nextGaussian() * 0.06, 0.08 + r.nextDouble() * 0.14,
                wayZ * (0.06 + r.nextDouble() * 0.14) + r.nextGaussian() * 0.06, r.nextInt(3) == 0 ? g.paint().accent() : g.paint().base());
    }

    /** Makes one, in a colour (0xRRGGBB, white: as its picture is). */
    static void add(Motes kind, double x, double y, double z, double vx, double vy, double vz, int rgb) {
        ParticleStatus wanted = Minecraft.getInstance().options.particles().get();
        if (alive >= MOST || wanted == ParticleStatus.MINIMAL || wanted == ParticleStatus.DECREASED && Math.random() < 0.5) return;
        var p = Minecraft.getInstance().particleEngine.createParticle(kind.type(), x, y, z, vx, vy, vz);
        if (p != null) p.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }

    /** Bits of the body somebody had fall off them, from all over and outward: many at once, or some that were left. */
    public static void shed(LivingEntity e, Genome old, int n, boolean burst) {
        if (!Grounding.on()) return;
        var r = e.getRandom();
        Motes kind = chip(old);
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, wide = e.getBbWidth() * (0.35 + 0.2 * r.nextDouble()), out = burst ? 0.05 + r.nextDouble() * 0.12 : 0.02;
            int rgb = r.nextInt(3) == 0 ? old.paint().accent() : r.nextInt(4) == 0 ? old.paint().detail() : old.paint().base();
            add(kind, e.getX() + Math.cos(a) * wide, e.getY(0.15 + 0.8 * r.nextDouble()), e.getZ() + Math.sin(a) * wide, Math.cos(a) * out, burst ? 0.05 + r.nextDouble() * 0.1 : 0, Math.sin(a) * out, rgb);
        }
    }

    /** Light drawn in to a head from round about. */
    public static void gather(LivingEntity e, int n) {
        if (!Grounding.on()) return;
        var r = e.getRandom();
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, up = r.nextDouble() * 1.6 - 0.5, far = 2.2 + r.nextDouble(), flat = Math.cos(up) * far, high = Math.sin(up) * far;
            // What one covers in its 20 ticks, slowing as it does, is about 11 times its first speed.
            add(Motes.LEVEL, e.getX() + Math.cos(a) * flat, e.getEyeY() + high, e.getZ() + Math.sin(a) * flat, -Math.cos(a) * flat / 11, -high / 11, -Math.sin(a) * flat / 11, -1);
        }
    }

    /** Counts them anew, once all have ticked. */
    static void counted() {
        alive = ticked;
        ticked = 0;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Register {
        @SubscribeEvent
        static void providers(RegisterParticleProvidersEvent e) {
            for (Motes m : Motes.values())
                e.registerSpriteSet(m.type(), sprites -> {
                    SPRITES.put(m, sprites);
                    return (type, level, x, y, z, vx, vy, vz) -> make(m, level, x, y, z, vx, vy, vz);
                });
        }
    }
}
