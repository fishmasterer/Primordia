package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BattleBodiesPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws the dead and the knocked-out troops lying on a battlefield ({@code BattleBodies}). Each has a creature to draw it with that is never
 * put in the level, so it has no hitbox and no tick, and its mesh is built once.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleBodiesClient {
    private BattleBodiesClient() {}

    /** At most this many are drawn, the nearest. */
    private static final int DRAWN = 100;
    /** A slow blue swirl turns over those of the knocked out this near, in blocks. */
    private static final double SWIRL_NEAR = 24;
    private static final DustParticleOptions SWIRL = new DustParticleOptions(new Vector3f(0.42f, 0.70f, 1f), 0.6f);

    private static ClientLevel level;
    private static final List<CreatureEntity> bodies = new ArrayList<>();
    private static List<CreatureEntity> nearest = List.of();

    static void accept(BattleBodiesPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (level != mc.level) forget();
        level = mc.level;
        bodies.removeIf(c -> msg.gone().contains(c.getId()));
        for (BattleBodiesPayload.Body b : msg.lie()) {
            CreatureEntity c = body(mc.level, b);
            if (c != null) bodies.add(c);
        }
        sort(mc);
    }

    private static CreatureEntity body(ClientLevel level, BattleBodiesPayload.Body b) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.setId(b.id());
        c.getEntityData().assignValues(b.looks().packedItems());
        if (level.getEntity(b.id()) instanceof CreatureEntity was) { // it went down just now, in sight
            if (c.isDeadOrDying() && was.isDeadOrDying() && was.squadMarks() != 0) { // the dead lie just as they fell, each in its own way
                was.lieStill();
                place(was, b);
                return was;
            }
            c.fallsAs(was);
        }
        c.lieStill();
        if (c.isDeadOrDying()) c.liesDead();
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(b.scale());
        EquipmentSlot[] slots = EquipmentSlot.values();
        for (int i = 0; i < slots.length && i < b.worn().size(); i++) c.setItemSlot(slots[i], b.worn().get(i));
        place(c, b);
        return c;
    }

    private static void place(CreatureEntity c, BattleBodiesPayload.Body b) {
        c.moveTo(b.x(), b.y(), b.z(), b.yaw(), 0);
        c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = b.yaw();
    }

    private static void forget() {
        level = null;
        bodies.clear();
        nearest = List.of();
    }

    private static void sort(Minecraft mc) {
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        nearest = bodies.stream().sorted(Comparator.comparingDouble(c -> c.distanceToSqr(eye))).limit(DRAWN).toList();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (bodies.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            forget();
            return;
        }
        if (mc.isPaused()) return;
        long time = level.getGameTime();
        if (time % 10 == 0) sort(mc);
        if (time % 4 != 0) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (CreatureEntity c : nearest) {
            if (c.distanceToSqr(eye) > SWIRL_NEAR * SWIRL_NEAR) break; // nearest first
            if (c.isDeadOrDying()) continue;
            double turn = time / 9.0 + c.getId(), out = 0.2 + 0.3 * c.getBbWidth();
            level.addParticle(SWIRL, c.getX() + Math.cos(turn) * out, c.getY() + c.getBbWidth() + 0.35, c.getZ() + Math.sin(turn) * out, 0, 0, 0);
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.on() || nearest.isEmpty()) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) return;
        var entities = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        for (CreatureEntity c : nearest) {
            if (WonField.hides(c)) continue;
            if (c.genome().isEmpty()) c.resolveClientGenome(); // its design may come later than it does
            if (!entities.shouldRender(c, e.getFrustum(), cam.x, cam.y, cam.z)) continue;
            entities.render(c, c.getX() - cam.x, c.getY() - cam.y, c.getZ() - cam.z, c.getYRot(), 1, pose, buffers, entities.getPackedLightCoords(c, 1));
        }
        buffers.endBatch();
    }
}
