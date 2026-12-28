package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.HullWear;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws what hits do to ships and vehicles ({@link HullWear}) over their parts, in place of the game's red tint: marks, a
 * flash and embers, a shield's ripple, sparks and smoke, and a jolt for whoever is aboard.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HurtLooks {
    private HurtLooks() {}

    private static final int SHIELD = 0x73E5FF;
    /** A mark's size on a vehicle built of boxes, which are to its own size where a ship's cells are four blocks. */
    private static final float SMALL = 0.3f;
    /** Ships further off than this, in blocks, don't smoke from single marks. */
    private static final double NEAR = 96;

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static ResourceLocation soot, glow;

    private static ResourceLocation paint(String name, int[] argb) {
        NativeImage image = new NativeImage(HullWear.TEXELS, argb.length / HullWear.TEXELS, false);
        for (int i = 0; i < argb.length; i++) image.setPixelRGBA(i % HullWear.TEXELS, i / HullWear.TEXELS, FastColor.ABGR32.fromArgb32(argb[i]));
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name);
        Minecraft.getInstance().getTextureManager().register(at, new DynamicTexture(image));
        return at;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** Over a ship just drawn as this model, in its pose. */
    static void draw(ShipEntity s, ShipMesh.Model m, float partial, PoseStack pose, MultiBufferSource buffers) {
        marks(s.wear, m, 1, () -> HullWear.quads(m), true, partial, pose, buffers);
        for (HullWear.Strike hit : s.wear.strikes()) {
            float age = s.wear.age(hit.born(), partial);
            var last = pose.last();
            if (hit.spot() == null) {
                VertexConsumer vc = buffers.getBuffer(RenderType.eyes(WHITE));
                HullWear.shield(s.model().frame(), hit, age, (c, bright) -> {
                    // Both ways round: those aboard see it from inside.
                    for (int i = 0; i < 8; i++) {
                        float[] p = c[i < 4 ? i : 7 - i];
                        lit(vc, last, p[0], p[1], p[2], 0.5f, 0.5f, dim(SHIELD, bright));
                    }
                });
            } else if (age < HullWear.FLASH) {
                VertexConsumer vc = buffers.getBuffer(RenderType.eyes(glow));
                int rgb = dim(0xFFFFFF, 1 - age / HullWear.FLASH);
                float top = HullWear.LOOKS / (HullWear.LOOKS + 1f);
                for (float[][] q : HullWear.star(hit.spot(), HullWear.flash(hit.share(), age) * 8)) for (int i = 0; i < 8; i++) {
                    int k = i < 4 ? i : 7 - i;
                    lit(vc, last, q[k][0] / 16, q[k][1] / 16, q[k][2] / 16, k == 1 || k == 2 ? 1 : 0, k < 2 ? top : 1, rgb);
                }
            }
        }
    }

    /** Over a vehicle just drawn, in its pose. */
    static void draw(VehicleEntity v, PoseStack pose, MultiBufferSource buffers) {
        VehicleDesign d = v.design();
        if (v.wear.scars().isEmpty()) return;
        pose.pushPose();
        if (d.frame() != null) pose.scale((float) (1 / ShipLayout.ACROSS), (float) (1 / ShipLayout.UP), (float) (1 / ShipLayout.ACROSS));
        marks(v.wear, d, d.frame() != null ? 1 : SMALL, () -> quads(d), false, 0, pose, buffers);
        pose.popPose();
    }

    private static void marks(HullWear w, Object model, float size, java.util.function.Supplier<List<HullWear.Quad>> quads, boolean hot, float partial, PoseStack pose, MultiBufferSource buffers) {
        if (soot == null) {
            soot = paint("hull_soot", HullWear.soot());
            glow = paint("hull_glow", HullWear.glow());
        }
        if (w.scars().isEmpty()) return;
        var last = pose.last();
        // As cracks in a block are drawn: multiplied into what is there, and pulled toward the eye.
        VertexConsumer vc = buffers.getBuffer(RenderType.crumbling(soot));
        for (HullWear.Scar s : w.scars()) for (HullWear.Corner[] q : w.laid(s, model, size, quads)) for (HullWear.Corner c : q)
            vc.addVertex(last, c.x() / 16, c.y() / 16, c.z() / 16).setColor(0xFFFFFFFF).setUv(c.u(), c.v()).setLight(LightTexture.FULL_BRIGHT).setNormal(last, 0, 1, 0);
        if (!hot) return;
        VertexConsumer embers = null;
        for (HullWear.Scar s : w.scars()) {
            float left = 1 - w.age(s.born(), partial) / HullWear.EMBERS;
            if (left <= 0) continue;
            if (embers == null) embers = buffers.getBuffer(RenderType.eyes(glow));
            float[] n = s.spot().n();
            for (HullWear.Corner[] q : w.laid(s, model, size, quads)) for (int i = 0; i < 8; i++) {
                HullWear.Corner c = q[i < 4 ? i : 7 - i];
                // Off the plate a little: this kind isn't pulled toward the eye.
                lit(embers, last, c.x() / 16 + n[0] * 0.03f, c.y() / 16 + n[1] * 0.03f, c.z() / 16 + n[2] * 0.03f, c.u(), c.v(), dim(0xFFFFFF, left));
            }
        }
    }

    private static void lit(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v, int rgb) {
        vc.addVertex(pose, x, y, z).setColor(0xFF000000 | rgb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }

    private static int dim(int rgb, float k) {
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    // ---- a vehicle's faces ------------------------------------------------------------------------------------

    /** The faces of a vehicle that can be marked, in pixels: none that moves as it goes or works, and no cloth, rope or lantern. */
    public static List<HullWear.Quad> quads(VehicleDesign d) {
        if (d.frame() != null) return HullWear.quads(ShipMesh.model(d.frame().layout()));
        List<HullWear.Quad> out = new ArrayList<>();
        var still = new java.util.HashSet<>(VehicleMesh.pieces(d, 7, true, 1));
        for (VehicleMesh.Piece p : VehicleMesh.pieces(d, 0, false, 0)) {
            switch (p.role()) {
                case CLOTH, BANNER, CREST, GLOW, WHEEL, GEAR, ROPE, SHIELD -> { continue; }
                default -> { if (!still.contains(p)) continue; }
            }
            Vec3[] ax = VehicleRenderer.axes(p);
            double[] h = {p.hx() * 16, p.hy() * 16, p.hz() * 16};
            Vec3 mid = new Vec3(p.x() * 16, p.y() * 16, p.z() * 16);
            for (int axis = 0; axis < 3; axis++) for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 n = ax[axis].scale(sign), c = mid.add(n.scale(h[axis])), u = ax[(axis + 1) % 3].scale(h[(axis + 1) % 3] * sign), v = ax[(axis + 2) % 3].scale(h[(axis + 2) % 3]);
                out.add(new HullWear.Quad(new float[][]{f(c.sub(u).sub(v)), f(c.add(u).sub(v)), f(c.add(u).add(v)), f(c.sub(u).add(v))}, f(n)));
            }
        }
        return out;
    }

    private static float[] f(Vec3 v) {
        return new float[]{(float) v.x(), (float) v.y(), (float) v.z()};
    }

    // ---- sparks, smoke, a jolt --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (en instanceof ShipEntity s) ship(mc, s);
            else if (en instanceof VehicleEntity v) vehicle(mc, v);
        }
    }

    private static void ship(Minecraft mc, ShipEntity s) {
        List<HullWear.Strike> fresh = s.wear.takeFresh();
        if (s.work() != null) return;
        RandomSource r = mc.level.random;
        boolean aboard = mc.player.getVehicle() == s;
        for (HullWear.Strike hit : fresh) {
            if (hit.spot() == null) {
                if (aboard) CameraShake.start(hit.broke() ? 0.5 : 0.15);
                if (!hit.broke()) mc.level.playLocalSound(s.getX(), s.getY(), s.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 1f, 0.7f, false);
                continue;
            }
            if (aboard) CameraShake.start(RideRules.jolt(hit.share()));
            int n = (int) Math.min(26, 8 + 90 * hit.share());
            for (int i = 0; i < n; i++) spray(mc, s, hit.spot(), i % 3 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.WAX_ON, i % 3 == 0 ? 0.8 : 18, r);
            for (int i = 0; i < n / 5; i++) spray(mc, s, hit.spot(), ParticleTypes.LAVA, 0, r);
            for (int i = 0; i < n / 2; i++) spray(mc, s, hit.spot(), new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), 0.4, r);
            for (int i = 0; i < 3; i++) spray(mc, s, hit.spot(), ParticleTypes.LARGE_SMOKE, 0.04, r);
        }
        boolean beaten = s.beaten();
        float hull = s.wear.hull();
        if (!beaten && hull >= HullWear.SMOKES || s.wear.scars().isEmpty() || s.distanceToSqr(mc.player) > NEAR * NEAR) return;
        var scar = s.wear.scars().get(r.nextInt(s.wear.scars().size()));
        // Smoke blows back: none before the eyes of those who sit in it.
        if (HelmClient.inside(s) && scar.spot().at()[2] / 16 > ShipCockpit.eye(s, mc.player)[2] - 1.5) return;
        if (beaten ? r.nextInt(2) == 0 : r.nextFloat() < 0.15f + 0.5f * (HullWear.SMOKES - hull) / HullWear.SMOKES)
            spray(mc, s, scar.spot(), beaten ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, 0.03, r);
        if (hull < HullWear.FAILS && r.nextInt(beaten ? 8 : 30) == 0) for (int i = 0; i < 5; i++) spray(mc, s, scar.spot(), ParticleTypes.ELECTRIC_SPARK, 0.4, r);
    }

    /** One particle off a place on the hull, outward. */
    private static void spray(Minecraft mc, ShipEntity s, HullWear.Spot at, ParticleOptions what, double speed, RandomSource r) {
        float[] p = at.at(), n = at.n();
        var from = HelmClient.onShip(s, new double[]{(p[0] + n[0] * 3) / 16, (p[1] + n[1] * 3) / 16, (p[2] + n[2] * 3) / 16}, 1);
        var out = HelmClient.onShip(s, new double[]{(p[0] + n[0] * 19) / 16, (p[1] + n[1] * 19) / 16, (p[2] + n[2] * 19) / 16}, 1).subtract(from);
        mc.level.addParticle(what, true, from.x + r.nextGaussian() * 0.15, from.y + r.nextGaussian() * 0.15, from.z + r.nextGaussian() * 0.15,
                (out.x + r.nextGaussian() * 0.6) * speed, (out.y + r.nextGaussian() * 0.6) * speed + (speed > 0 ? 0.02 : 0), (out.z + r.nextGaussian() * 0.6) * speed);
    }

    /** Splinters off a vehicle where it is hit, and a little smoke off one nearly done for. */
    private static void vehicle(Minecraft mc, VehicleEntity v) {
        List<HullWear.Strike> fresh = v.wear.takeFresh();
        boolean done = v.wear.hull() < 0.35f;
        if (fresh.isEmpty() && !done || v.distanceToSqr(mc.player) > 48 * 48) return;
        RandomSource r = mc.level.random;
        for (HullWear.Strike hit : fresh) {
            if (hit.spot() == null) continue;
            if (mc.player.getVehicle() == v) CameraShake.start(RideRules.jolt(hit.share()) * 0.6);
            var at = place(v, hit.spot());
            for (int i = 0; i < 8; i++) mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), at.x, at.y, at.z, r.nextGaussian() * 0.1, 0.1, r.nextGaussian() * 0.1);
            for (int i = 0; i < 3; i++) mc.level.addParticle(ParticleTypes.CRIT, at.x, at.y, at.z, r.nextGaussian() * 0.3, 0.2, r.nextGaussian() * 0.3);
        }
        if (done && !v.wear.scars().isEmpty() && r.nextInt(8) == 0) {
            var at = place(v, v.wear.scars().get(r.nextInt(v.wear.scars().size())).spot());
            mc.level.addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, 0, 0.03, 0);
        }
    }

    private static net.minecraft.world.phys.Vec3 place(VehicleEntity v, HullWear.Spot s) {
        boolean frame = v.design().frame() != null;
        double across = v.size() / 16 / (frame ? ShipLayout.ACROSS : 1), up = v.size() / 16 / (frame ? ShipLayout.UP : 1);
        return v.position().add(new net.minecraft.world.phys.Vec3(s.at()[0] * across, s.at()[1] * up, s.at()[2] * across).yRot(-v.getYRot() * Mth.DEG_TO_RAD));
    }
}
