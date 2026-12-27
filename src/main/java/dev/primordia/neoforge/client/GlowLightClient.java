package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.dwell.GlowLamps;
import dev.primordia.core.dwell.GlowLight;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.TidePool;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bodies that glow, and raiders with torches, light up the dark around them ({@link GlowLight}). The light is only drawn, by mixins that ask here
 * for the light at a block, at an entity and at the edge of the view; the level's own light is left alone. The blocks
 * round a light are drawn again when it moves, which it does a whole block at a time.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GlowLightClient {
    private GlowLightClient() {}

    private static final int EVERY = 4;
    /** Where a body's lights are on it, as last drawn: from its feet, with it facing south. */
    private record Lamps(long when, List<GlowLamps.Lamp> all) {}

    private static final Map<Integer, Lamps> LAMPS = new HashMap<>();
    /** The lights of your own body standing still, for first person, where it isn't drawn. */
    private static Genome own;
    private static List<GlowLamps.Lamp> ownLamps = List.of();

    /** Each light, by its body's entity id times {@link GlowLamps#MOST} and its number on it. */
    private static final Map<Integer, GlowLight.Spot> lit = new HashMap<>();
    /** The same for the threads that draw chunks, which read it while the game goes on. */
    private static volatile List<GlowLight.Spot> spots = List.of();

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
    }

    /** Another world is drawn anew anyway. */
    @SubscribeEvent
    public static void moved(ClientPlayerNetworkEvent.Clone e) {
        clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused() || mc.player.tickCount % EVERY != 0) return;
        Map<Integer, GlowLight.Spot> now = new HashMap<>();
        if (PrimordiaConfig.get(PrimordiaClientConfig.GLOW_LIGHT)) {
            var eye = mc.gameRenderer.getMainCamera().getPosition();
            Map<LivingEntity, List<GlowLight.Spot>> bodies = new HashMap<>();
            for (LivingEntity o : mc.level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye, GlowLight.SEEN * 2, GlowLight.SEEN * 2, GlowLight.SEEN * 2))) {
                if (o.position().distanceTo(eye) > GlowLight.SEEN) continue;
                List<GlowLight.Spot> of = lights(mc, o);
                if (!of.isEmpty()) bodies.put(o, of);
            }
            bodies.entrySet().stream()
                    .sorted(Comparator.comparingDouble(b -> b.getKey().position().distanceTo(eye) - (lit.containsKey(b.getKey().getId() * GlowLamps.MOST) ? GlowLight.KEEPS : 0)))
                    .limit(GlowLight.MOST).forEach(b -> {
                        for (int i = 0; i < b.getValue().size() && now.size() < GlowLight.MOST_LIGHTS; i++) {
                            int key = b.getKey().getId() * GlowLamps.MOST + i;
                            var was = lit.get(key);
                            now.put(key, was == null ? b.getValue().get(i) : was.follow(b.getValue().get(i)));
                        }
                    });
        }
        if (mc.player.tickCount % 200 == 0) LAMPS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        if (now.equals(lit)) return;
        Set<GlowLight.Section> changed = new HashSet<>();
        lit.forEach((id, was) -> { if (!was.equals(now.get(id))) GlowLight.touched(was, changed); });
        now.forEach((id, is) -> { if (!is.equals(lit.get(id))) GlowLight.touched(is, changed); });
        lit.clear();
        lit.putAll(now);
        spots = List.copyOf(now.values());
        for (GlowLight.Section s : changed) mc.levelRenderer.setSectionDirty(s.x(), s.y(), s.z());
    }

    private static void clear() {
        lit.clear();
        LAMPS.clear();
        spots = List.of();
    }

    /**
     * A body as it was just drawn: notes where its glowing parts are, a few times a second.
     *
     * @param last where its boxes were drawn, from the camera
     */
    static void drawn(Entity e, List<OrientedBox> boxes, CreatureLooks.Entry look, PoseStack.Pose last, float scale, float bodyYaw,
                      double x, double y, double z, net.minecraft.world.phys.Vec3 cam) {
        if (!(e instanceof LivingEntity) || look == null || look.look() == null || look.glow() == null && !LAMPS.containsKey(e.getId())) return;
        long now = e.level().getGameTime();
        Lamps was = LAMPS.get(e.getId());
        if (was != null && now - was.when < EVERY && now >= was.when) return;
        var m = last.pose();
        // A picture of a body in a menu is drawn by the same code, but not at its place in the world.
        if (Math.abs(m.m30() - (x - cam.x)) + Math.abs(m.m31() - (y - cam.y)) + Math.abs(m.m32() - (z - cam.z)) > 6 + 2 * scale) return;
        List<GlowLamps.Lamp> all = new ArrayList<>();
        double c = Math.cos(Math.toRadians(bodyYaw)), s = Math.sin(Math.toRadians(bodyYaw));
        if (look.glow() != null) for (GlowLamps.Lamp l : GlowLamps.of(boxes, look.look().glow(), scale)) {
            var p = m.transformPosition(new org.joml.Vector3f((float) l.at().x(), (float) l.at().y(), (float) l.at().z()));
            double dx = p.x + cam.x - x, dy = p.y + cam.y - y, dz = p.z + cam.z - z;
            all.add(new GlowLamps.Lamp(new Vec3(dx * c + dz * s, dy, dz * c - dx * s), l.power()));
        }
        LAMPS.put(e.getId(), new Lamps(now, all));
    }

    /** The lights of your own body as it stands, worked out once for each design. */
    private static List<GlowLamps.Lamp> own(Player me) {
        var form = ClientForms.get(me).orElse(null);
        if (form == null) return List.of();
        if (form.genome.equals(own)) return ownLamps;
        own = form.genome;
        ownLamps = List.of();
        var look = CreatureLooks.get(form.genome, form.rig());
        if (look == null || look.look() == null || look.look().glow() == null) return ownLamps;
        var still = new CreatureRig.Motion(0, 0, 0, 0);
        double scale = form.drawScale(me);
        var boxes = look.look().mesh(PartDataLoader.INSTANCE, form.rig(), form.rig().pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE).boxes();
        // The rig's right is the world's left when it faces south, as in CreatureRenderer.
        return ownLamps = GlowLamps.of(boxes, look.look().glow(), scale).stream()
                .map(l -> new GlowLamps.Lamp(new Vec3(-l.at().x() * scale, l.at().y() * scale, l.at().z() * scale), l.power())).toList();
    }

    /** A body's lights where they would show: not by day, nor of one whose light would give a hidden player away. */
    private static List<GlowLight.Spot> lights(Minecraft mc, LivingEntity o) {
        Player me = mc.player;
        if (!o.isAlive() || o.isSpectator() || o != me && o.isInvisible() || o instanceof Player p && Stages.isSpawnling(p)) return List.of();
        if (o instanceof CreatureEntity r && r.tribeTool().equals("raid_torch")) { // raiders by night
            BlockPos at = BlockPos.containing(o.getX(), o.getEyeY(), o.getZ());
            return o.level().getMaxLocalRawBrightness(at) < GlowLight.AT_BODY ? List.of(new GlowLight.Spot(o.getX(), o.getEyeY(), o.getZ(), GlowLight.AT_BODY)) : List.of();
        }
        boolean organ = PrimordiaConfig.get(PrimordiaConfig.ELEMENTS)
                && (o instanceof CreatureEntity c ? c.has(Abilities.GLOW) : o instanceof Player p && Forms.has(p, Abilities.GLOW))
                || dev.primordia.neoforge.dwell.LowGear.litBy(o); // a Glow Jar in the hand is as bright
        if (!organ && o instanceof CreatureEntity c && TidePool.isMicroSwimmer(c)) return List.of();
        Lamps drawn = LAMPS.get(o.getId());
        List<GlowLamps.Lamp> lamps = o == me && mc.options.getCameraType().isFirstPerson() ? own(me) : drawn == null ? List.of() : drawn.all;
        // The organ that keeps the Dark away is as strong on any body, and shines even from one that hasn't been drawn yet.
        if (organ) lamps = lamps.isEmpty() ? List.of(new GlowLamps.Lamp(new Vec3(0, o.getBbHeight() * 0.5, 0), GlowLight.AT_BODY)) : strongest(lamps);
        List<GlowLight.Spot> out = new ArrayList<>();
        double c = Math.cos(Math.toRadians(o.yBodyRot)), s = Math.sin(Math.toRadians(o.yBodyRot));
        for (GlowLamps.Lamp l : lamps) {
            double x = o.getX() + l.at().x() * c - l.at().z() * s, y = o.getY() + l.at().y(), z = o.getZ() + l.at().x() * s + l.at().z() * c;
            if (o.level().getMaxLocalRawBrightness(BlockPos.containing(x, y, z)) < l.power()) out.add(new GlowLight.Spot(x, y, z, l.power()));
        }
        return out;
    }

    private static List<GlowLamps.Lamp> strongest(List<GlowLamps.Lamp> lamps) {
        List<GlowLamps.Lamp> out = new ArrayList<>(lamps);
        out.set(0, new GlowLamps.Lamp(lamps.get(0).at(), GlowLight.AT_BODY));
        return out;
    }

    /** Minecraft's packed light for a block, with the glow round it. Its low half is the block light, in sixteenths. */
    public static int blocks(BlockAndTintGetter in, BlockPos at, int packed) {
        List<GlowLight.Spot> now = spots;
        // Only the world: the scenes of screens are drawn from small worlds of their own.
        if (now.isEmpty() || !(in instanceof RenderChunkRegion || in instanceof Level)) return packed;
        int glow = (int) (light(now, at) * 16);
        return glow <= (packed & 0xFFFF) ? packed : packed & 0xFFFF0000 | glow;
    }

    /** The block light at a place, 0 to 15, with the glow round it. */
    public static int level(BlockPos at, int light) {
        List<GlowLight.Spot> now = spots;
        return now.isEmpty() ? light : Math.max(light, (int) Math.round(light(now, at)));
    }

    private static double light(List<GlowLight.Spot> now, BlockPos at) {
        return GlowLight.at(now, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
    }
}
