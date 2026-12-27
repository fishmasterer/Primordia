package dev.primordia.neoforge.client.ground;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** One of the mod's own particles ({@link Motes}). */
public final class MoteParticle extends TextureSheetParticle {
    /** The most of them alive at once; past it no more are made. */
    static final int MOST = 400;
    /** How many there are: those that ticked last, and the ones made since. The game drops particles without a word, so they can't be counted out. */
    private static int alive, ticked;

    private final Motes kind;
    private final float size, seen;

    MoteParticle(Motes kind, ClientLevel level, SpriteSet sprites, double x, double y, double z, double vx, double vy, double vz) {
        super(level, x, y, z);
        alive++;
        this.kind = kind;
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
        }
        size = quadSize;
        seen = alpha;
        hasPhysics = kind != Motes.DUST;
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
        return kind == Motes.DUST || kind == Motes.SILT ? size * (0.7f + 0.9f * t) : size;
    }

    @Override
    public void tick() {
        ticked++;
        super.tick();
        float t = (float) age / lifetime;
        alpha = seen * Math.min(1, (1 - t) * (kind == Motes.DUST || kind == Motes.SILT ? 1.4f : 4));
        if (kind == Motes.DRIP && onGround) remove();
    }

    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    /** Makes one, in a colour (0xRRGGBB, white: as its picture is). */
    static void add(Motes kind, double x, double y, double z, double vx, double vy, double vz, int rgb) {
        ParticleStatus wanted = Minecraft.getInstance().options.particles().get();
        if (alive >= MOST || wanted == ParticleStatus.MINIMAL || wanted == ParticleStatus.DECREASED && Math.random() < 0.5) return;
        var p = Minecraft.getInstance().particleEngine.createParticle(kind.type(), x, y, z, vx, vy, vz);
        if (p != null) p.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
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
                e.registerSpriteSet(m.type(), sprites -> (type, level, x, y, z, vx, vy, vz) -> new MoteParticle(m, level, sprites, x, y, z, vx, vy, vz));
        }
    }
}
