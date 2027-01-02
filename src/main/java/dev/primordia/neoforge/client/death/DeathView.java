package dev.primordia.neoforge.client.death;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.death.LastScene;
import dev.primordia.core.moment.Ease;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.OldBonesClient;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.death.Deaths;
import dev.primordia.neoforge.remains.BonesEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Set;

/**
 * A creature's last scene in the world (docs/death-scene.md): the view rises out of its eyes and looks down on it, the colour goes out of
 * the land, its hide goes and its bones stay; and when its player hatches again, the shell that breaks before their eyes. The words
 * and the buttons are {@link FellScreen}'s. Somebody who has not hatched dies as in Minecraft.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DeathView {
    private DeathView() {}

    private static final ResourceLocation GREY = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shaders/post/last_scene.json");
    /** Seconds the hide is still seen as it goes: then the dust is thickest, and hides that it is gone. */
    private static final double SWAP = 0.5;

    @Nullable private static LocalPlayer who;
    @Nullable private static LastScene cut;
    @Nullable private static Deaths.Life life;
    private static long began, lastDeath = Long.MIN_VALUE / 2;
    private static int bits;
    @Nullable private static Vec3 from, eye;
    private static double way, far, high;
    private static float fromYaw, fromPitch;
    private static boolean tookView, asked;
    @Nullable private static PostChain grey;

    /** When the shell before the player's eyes began to break, or 0. */
    private static long hatching;
    private static int cracks;

    public static void told(Deaths.Life msg) { life = msg; }

    @Nullable static Deaths.Life life() { return life; }

    /** Whether a creature's last scene plays. */
    public static boolean on() {
        LocalPlayer p = Minecraft.getInstance().player;
        return who != null && who == p && p.isDeadOrDying();
    }

    /** Whether the view must not tip over with the body. */
    public static boolean stands() { return on(); }

    static double seconds() { return (Util.getMillis() - began) / 1000.0; }

    static LastScene cut() { return cut == null ? LastScene.STILL : cut; }

    /** The player wants to go on: the shell breaks when they are back. */
    static void hatch() { asked = life == null || life.home() != Deaths.Home.BED; }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void instead(ScreenEvent.Opening e) {
        if (e.getNewScreen() == null || e.getNewScreen().getClass() != DeathScreen.class || ClientForms.self().isEmpty()) return;
        begin();
        var mc = Minecraft.getInstance();
        e.setNewScreen(new FellScreen(mc.level != null && mc.level.getLevelData().isHardcore()));
    }

    private static void begin() {
        Minecraft mc = Minecraft.getInstance();
        if (who == mc.player && who != null) return;
        who = mc.player;
        began = Util.getMillis();
        cut = LastScene.of(MomentPlayer.length(), (began - lastDeath) / 1000.0);
        lastDeath = began;
        bits = 0;
        tookView = asked = false;
        from = eye = null;
        hatching = 0;
    }

    private static void end() {
        Minecraft mc = Minecraft.getInstance();
        if (grey != null && mc.gameRenderer.currentEffect() == grey) mc.gameRenderer.shutdownEffect();
        grey = null;
        who = null;
        life = null;
    }

    private static boolean once(int bit) {
        if ((bits & 1 << bit) != 0) return false;
        bits |= 1 << bit;
        return true;
    }

    private static void sound(SoundEvent s, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (who != null && !on()) {
            boolean back = mc.player != null && mc.level != null && asked;
            boolean slow = cut != LastScene.STILL;
            end();
            if (back && slow) {
                hatching = -1;
                cracks = 0;
            }
        }
        if (hatching < 0 && mc.screen == null && mc.player != null) hatching = Util.getMillis(); // not behind the picture of a world that loads
        if (hatching > 0) {
            int now = LastScene.shell(broken());
            if (now > cracks) sound(PrimordiaSounds.SLEEP_CRACK.get(), 0.9f, 0.9f + 0.12f * now);
            cracks = now;
            if (broken() > 1.4 && cracks < 3) {
                cracks = 3;
                sound(PrimordiaSounds.EGG_HATCH.get(), 0.8f, 0.9f);
            }
            if (broken() >= LastScene.HATCHED) hatching = 0;
        }
        if (!on() || mc.level == null) return;
        double t = seconds();
        if (grey == null && once(0)) {
            if (mc.gameRenderer.currentEffect() == null) {
                mc.gameRenderer.loadEffect(GREY);
                grey = mc.gameRenderer.currentEffect();
            }
            sound(PrimordiaSounds.BONE_CRACK.get(), 0.5f, 0.55f);
        }
        if (t > cut.goes() && once(1)) sound(PrimordiaSounds.REMAINS_PICK.get(), 0.7f, 0.5f);
        if (t > cut.goes() && t < cut.gone() && !nothing()) dust(mc, t);
    }

    /** Its hide blows off it in its own colours. */
    private static void dust(Minecraft mc, double t) {
        var form = ClientForms.self().orElse(null);
        if (form == null) return;
        var paint = form.genome.paint();
        var random = mc.level.random;
        double size = length(form) / 2, turn = Math.toRadians(who.yBodyRot), thick = form.genome.maxRadius() * form.drawScale(who);
        double strong = Math.sin(Math.PI * cut.left(t));
        Vec3 at = who.position().add(over(form, 1));
        for (int i = 0; i < 5 + 22 * strong; i++) {
            double along = (random.nextDouble() * 2 - 1) * size, aside = random.nextGaussian() * thick * 0.7;
            int c = i % 4 == 0 ? paint.accent() : i % 7 == 0 ? paint.detail() : paint.base();
            mc.level.addParticle(new DustParticleOptions(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), (float) Mth.clamp(0.7 + thick, 0.8, 2.2)),
                    at.x - Math.sin(turn) * along + Math.cos(turn) * aside, at.y + random.nextDouble() * thick * 2, at.z + Math.cos(turn) * along + Math.sin(turn) * aside,
                    0.02, 0.05 + 0.05 * random.nextDouble(), 0.01);
            if (i % 5 == 0) mc.level.addParticle(ParticleTypes.WHITE_ASH, at.x + random.nextGaussian() * size, at.y + 0.3 + random.nextDouble(), at.z + random.nextGaussian() * size, 0, 0.02, 0);
        }
    }

    private static boolean nothing() {
        return life != null && life.fate().leavesNothing() || who != null && who.level() != null && (who.isInLava() || who.getY() < who.level().getMinBuildHeight());
    }

    private static double length(ClientForms.Form f) { return (f.genome.spineLength() + 2 * f.genome.maxRadius()) * f.drawScale(who); }

    // ---- the view ---------------------------------------------------------------------------------------------------

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place(Camera camera, BlockGetter level, float partial) {
        if (!on() || cut.moves() <= 0) return null;
        var form = ClientForms.self().orElse(null);
        if (form == null) return null;
        Vec3 body = middle(form, partial);
        if (from == null) {
            from = camera.getPosition();
            far = LastScene.far(Math.max(length(form), 1.1 * form.rig().bodyHeight() * form.drawScale(who)));
            way = open(level, body);
        }
        if (nothing()) return eye = from;
        double t = seconds(), k = Ease.soft(0, cut.moves(), t);
        var o = LastScene.orbit(t, way, far * (1.4 - 0.4 * cut.left(t))); // a whole body is taller than its bones
        eye = from.lerp(clear(level, body, body.add(o.x(), o.y(), o.z())), k);
        return eye;
    }

    /** Whether the view is far enough out of the eyes for the body to be seen. */
    public static boolean outside() { return on() && eye != null && from != null && !nothing() && Ease.soft(0, cut.moves(), seconds()) > 0.12; }

    private static Vec3 middle(ClientForms.Form f, float partial) {
        return who.getPosition(partial).add(over(f, partial)).add(0, Math.max(0.2, f.genome.maxRadius() * f.drawScale(who)), 0);
    }

    /** How far to its right the body lies from where it stood: it goes over about its feet. Its bones lie where it stood, and the view comes back to them as the hide goes. */
    private static Vec3 over(ClientForms.Form f, float partial) {
        double far = Math.sin(Math.toRadians(CreatureRig.keel(f.animator.motion(partial)))) * f.rig().bodyHeight() * f.drawScale(who) * (1 - Ease.soft(cut.goes(), cut.gone(), seconds()));
        double turn = Math.toRadians(who.yBodyRot);
        return new Vec3(-Math.cos(turn) * far, 0, -Math.sin(turn) * far);
    }

    /** As far out as nothing stands between. */
    private static Vec3 clear(BlockGetter level, Vec3 body, Vec3 to) {
        Vec3 start = body.add(0, 0.25, 0);
        var hit = level.clip(new ClipContext(start, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who));
        if (hit.getType() == HitResult.Type.MISS) return to;
        double d = Math.max(0.5, hit.getLocation().distanceTo(start) - 0.35);
        return start.add(to.subtract(start).normalize().scale(d));
    }

    /** The side with the most room, and if it can be with whoever did it in the picture, behind the body. */
    private static double open(BlockGetter level, Vec3 body) {
        Entity by = life == null || life.killer() < 0 || who.level() == null ? null : who.level().getEntity(life.killer());
        Vec3 off = by == null || by.distanceToSqr(who) > 14 * 14 ? null : by.position().subtract(who.position()).multiply(1, 0, 1).normalize();
        double best = 0, most = -1;
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * i / 8;
            var o = LastScene.orbit(2, a, far);
            double room = clear(level, body, body.add(o.x(), o.y(), o.z())).distanceTo(body) / far;
            // The body lies along its own way: from the side it is seen whole.
            double side = Math.abs(Math.cos(a) * Math.cos(Math.toRadians(who.yBodyRot)) + Math.sin(a) * Math.sin(Math.toRadians(who.yBodyRot)));
            double score = room * 2 + 0.5 * side + (off == null ? 0 : -0.8 * (off.x * Math.cos(a) + off.z * Math.sin(a)));
            if (score > most) {
                most = score;
                best = a;
            }
        }
        return best;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!on() || cut.moves() <= 0 || eye == null || from == null) return;
        if (!tookView) {
            tookView = true;
            fromYaw = e.getYaw();
            fromPitch = e.getPitch();
        }
        e.setRoll(0);
        if (nothing()) return;
        var form = ClientForms.self().orElse(null);
        if (form == null) return;
        Vec3 at = middle(form, (float) e.getPartialTick()).add(0, -LastScene.UNDER * far * (1.4 - 0.4 * cut.left(seconds())), 0);
        double[] to = LastScene.look(new dev.primordia.core.anim.Vec3(eye.x, eye.y, eye.z), new dev.primordia.core.anim.Vec3(at.x, at.y, at.z));
        double k = Ease.soft(0, cut.moves() * 0.8, seconds());
        e.setYaw((float) LastScene.turn(fromYaw, to[0], k));
        e.setPitch((float) Mth.lerp(k, fromPitch, to[1]));
    }

    @SubscribeEvent
    public static void noHand(RenderHandEvent e) { if (on()) e.setCanceled(true); }

    // ---- the body and its bones --------------------------------------------------------------------------------------

    /** Whether this player's body is not drawn: only bones are left of it. */
    public static boolean hides(Player p) { return p == who && on() && cut.left(seconds()) >= SWAP; }

    /** Whether these bones are not drawn yet: they are still in the body. */
    public static boolean hides(BonesEntity b) { return on() && fresh(b) && cut.left(seconds()) < SWAP; }

    private static boolean fresh(BonesEntity b) { return b.isOf(who) && b.tickCount < 20 + 20 * (seconds() + 1); }

    /** The game takes a dead player's body out of the world after a second; it lies here until it has gone. What carried nothing leaves no bones in the world, so they are drawn here too. */
    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !on() || !outside()) return;
        Minecraft mc = Minecraft.getInstance();
        var form = ClientForms.self().orElse(null);
        if (form == null || mc.level == null) return;
        Vec3 cam = e.getCamera().getPosition(), at = who.position();
        double left = cut.left(seconds());
        var buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.x, at.y + 0.5, at.z));
        PoseStack ps = new PoseStack();
        ps.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        if (left < SWAP) {
            if (!who.isRemoved()) return;
            float scale = form.drawScale(who);
            ps.translate(0, -0.5 * left * form.genome.maxRadius() * scale, 0); // it falls in on itself
            var shown = form.shown();
            CreatureRenderer.renderBody(who, shown.genome(), shown.rig(), form.animator.motion(1), 0, form.animator.pitch(1), who.yBodyRot, false, scale, at.x, at.y, at.z, cam, false,
                    ps, buffers, light, OverlayTexture.NO_OVERLAY);
            buffers.endBatch();
            return;
        }
        for (Entity b : mc.level.entitiesForRendering()) if (b instanceof BonesEntity bones && fresh(bones) && bones.distanceToSqr(at) < 48 * 48) return;
        OldBonesClient.Renderer.skeleton(form.genome, form.drawScale(who), who.yBodyRot, 0, ps, buffers, light);
        buffers.endBatch();
    }

    // ---- over the picture -------------------------------------------------------------------------------------------

    private static final Set<ResourceLocation> STAYS = Set.of(VanillaGuiLayers.TAB_LIST, VanillaGuiLayers.DEBUG_OVERLAY, VanillaGuiLayers.SUBTITLE_OVERLAY);

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void bare(RenderGuiLayerEvent.Pre e) {
        if (on() && !STAYS.contains(e.getName())) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void colour(RenderGuiEvent.Pre e) {
        if (grey != null && Minecraft.getInstance().gameRenderer.currentEffect() == grey) grey.setUniform("Saturation", (float) (1 - cut().grey(seconds())));
    }

    private static double broken() { return (Util.getMillis() - hatching) / 1000.0 * (cut == LastScene.SHORT ? 1.7 : 1.15); }

    private static final ResourceLocation[] WALL = {art("sleep_wall_0"), art("sleep_wall_1"), art("sleep_wall_2")}, CRACKS = {null, art("sleep_cracks_1"), art("sleep_cracks_2")};
    private static final int W = 384, H = 216;

    private static ResourceLocation art(String name) { return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/moment/" + name + ".png"); }

    /** The shell the player hatches from, from inside: the same one the first life on land began in. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shell(RenderGuiEvent.Post e) {
        if (hatching == 0) return;
        GuiGraphics g = e.getGuiGraphics();
        double t = hatching < 0 ? 0 : broken();
        if (t >= LastScene.HATCHED) return;
        int n = LastScene.shell(t);
        float w = g.guiWidth(), h = g.guiHeight(), wide = (float) (Math.max(w, h * 16 / 9.0) * LastScene.near(t)), high = wide * 9 / 16, shown = (float) LastScene.shown(t);
        g.pose().pushPose();
        g.pose().translate((w - wide) / 2, (h - high) / 2, 900);
        g.pose().scale(wide / W, high / H, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float k = (float) (0.85 + 0.15 * Math.sin(t * 7));
        g.setColor(k, k, k, shown);
        g.blit(WALL[n], 0, 0, 0, 0, W, H, W, H);
        if (CRACKS[n] != null) {
            g.setColor(1, 1, 1, shown);
            g.blit(CRACKS[n], 0, 0, 0, 0, W, H, W, H);
        }
        g.setColor(1, 1, 1, 1);
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        end();
        hatching = 0;
        lastDeath = Long.MIN_VALUE / 2;
    }
}
