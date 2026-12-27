package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.ClientState;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What bodies give off by themselves, and the ground a heavy blow is about to hit. */
final class BodyEffects {
    private BodyEffects() {}

    /** Ticks between breaths, and between the bubbles of a sleeper. */
    private static final int BREATH = 44, BUBBLE = 50;
    /** Blows are marked this far off. */
    private static final double MARKS = 32;
    /** A blow that can be blocked, and one to get away from: as the glints before them. */
    private static final int BLOCKABLE = 0xFFF1C8, DODGE = 0xFF4A3A;

    /** DNA the player had a tick ago; less than 0: not known yet. */
    private static int dna = -1;

    static void tick(ClientLevel level, LivingEntity e, long now) {
        if (e.isDeadOrDying() || FieldLevel.is(level.dimension())) return;
        RandomSource r = level.random;
        double wide = e.getBbWidth();
        CreatureEntity c = e instanceof CreatureEntity x ? x : null;
        boolean rests = c != null && c.activity() == Activity.REST, wet = e.isUnderWater();
        Vec3 way = Vec3.directionFromRotation(e.getXRot(), e.getYHeadRot()), mouth = e.getEyePosition().add(way.scale(wide * 0.55)).add(0, -0.08 * wide, 0);
        long own = now + e.getId() * 13L;
        if (!wet && own % BREATH < 3 && level.getBiome(e.blockPosition()).value().coldEnoughToSnow(e.blockPosition()))
            MoteParticle.ambient(Motes.BREATH, mouth.x, mouth.y, mouth.z, way.x * 0.05, way.y * 0.03 + 0.01, way.z * 0.05, -1);
        if (rests && !wet && own % BUBBLE == 0) MoteParticle.ambient(Motes.SLEEP, mouth.x, mouth.y + 0.15, mouth.z, 0.01, 0.02, 0, -1);
        if (c == null || wet) return;
        if (c.isAggressive() && c.diet() == Diet.CARNIVORE && r.nextInt(14) == 0) MoteParticle.ambient(Motes.DROOL, mouth.x, mouth.y - 0.1, mouth.z, 0, 0, 0, -1);
        if (e.getHealth() < e.getMaxHealth() * 0.35 && !level.isRaining() && r.nextInt(24) == 0)
            MoteParticle.ambient(Motes.FLY, e.getX() + r.nextGaussian() * wide * 0.3, e.getY() + e.getBbHeight() * 1.05, e.getZ() + r.nextGaussian() * wide * 0.3, 0, 0, 0, -1);
    }

    /** DNA that was just won flies in from round about. */
    static void dna(LocalPlayer me) {
        int has = ClientState.dna(), won = has - dna;
        boolean known = dna >= 0;
        dna = has;
        if (!known || won <= 0 || me.tickCount < 100) return;
        RandomSource r = me.getRandom();
        for (int i = 0; i < Math.min(10, 2 + won / 4); i++) {
            double a = r.nextDouble() * Math.PI * 2, far = 1.6 + r.nextDouble();
            MoteParticle.add(Motes.DNA, me.getX() + Math.cos(a) * far, me.getY(0.4) + r.nextDouble(), me.getZ() + Math.sin(a) * far, -Math.sin(a) * 0.08, 0.05, Math.cos(a) * 0.08, -1);
        }
    }

    static void forget() { dna = -1; }

    /** Marks where wild creatures' heavy blows will land: an edge at once, filling up until the blow comes. */
    static void marks(ClientLevel level, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        if (FieldLevel.is(level.dimension())) return;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof CreatureEntity c) || c.isTame() || !c.isWindingUp() || c.combatKind().weight == MoveRules.Weight.LIGHT) continue;
            if (c.distanceToSqr(cam) > MARKS * MARKS || Grounding.hidden(c) || !c.onGround()) continue;
            MoveRules.Shape s = MoveRules.shape(c.combatKind());
            // A charge goes further than any mark could show, and what does no harm needs none.
            if (s.area() == MoveRules.Area.LINE || s.damage() <= 0) continue;
            double full = c.combatCue().progress(), r = s.reach() + c.getBbWidth() / 2;
            int rgb = s.blockable() ? BLOCKABLE : DODGE, angle = s.area() == MoveRules.Area.RING ? 360 : (int) s.angle();
            float yaw = Mth.rotLerp(partial, c.yBodyRotO, c.yBodyRot) + (s.area() == MoveRules.Area.REAR_ARC ? 180 : 0);
            Vec3 at = c.getPosition(partial);
            mark(level, buffers, GroundTypes.warning(angle, false), cam, at, yaw, r, (int) (200 * Math.min(1, full * 4 + 0.2)) << 24 | rgb);
            mark(level, buffers, GroundTypes.warning(angle, true), cam, at, yaw, r * full, 90 << 24 | rgb);
        }
    }

    private static void mark(ClientLevel level, MultiBufferSource.BufferSource buffers, net.minecraft.resources.ResourceLocation picture, Vec3 cam, Vec3 at, float yaw, double r, int argb) {
        if (r < 0.1) return;
        RenderType type = RenderType.entityShadow(picture);
        VertexConsumer vc = buffers.getBuffer(type);
        double a = Math.toRadians(yaw), fx = -Math.sin(a), fz = Math.cos(a), room = 2 * r * GroundTypes.WARN_ROOM;
        BlockPos.MutableBlockPos on = new BlockPos.MutableBlockPos();
        for (int bx = Mth.floor(at.x - r); bx <= Mth.floor(at.x + r); bx++) for (int bz = Mth.floor(at.z - r); bz <= Mth.floor(at.z + r); bz++) {
            double top = Surface.top(level, on, bx, at.y, bz, 1);
            if (Double.isNaN(top)) continue;
            double x0 = Math.max(bx, at.x - r), x1 = Math.min(bx + 1, at.x + r), z0 = Math.max(bz, at.z - r), z1 = Math.min(bz + 1, at.z + r);
            for (int k = 0; k < 4; k++) {
                double x = (k < 2 ? x0 : x1), z = (k == 1 || k == 2 ? z1 : z0), dx = x - at.x, dz = z - at.z;
                // Straight ahead is up in the picture, and the body's right is right.
                float u = (float) (0.5 + (dz * fx - dx * fz) / room), v = (float) (0.5 - (dx * fx + dz * fz) / room);
                vc.addVertex((float) (x - cam.x), (float) (top - cam.y + 0.008), (float) (z - cam.z)).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
            }
        }
        buffers.endBatch(type);
    }
}
