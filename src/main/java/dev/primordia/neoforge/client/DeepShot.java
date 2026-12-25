package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * For development screenshots only ({@link DevShots}): a view in the Deep with no world open. The sky and the strip are
 * drawn by the code the game uses; the ship is its own model, placed where the third-person camera would show it.
 */
final class DeepShot extends Screen {
    static final List<String> NAMES = List.of("orbit", "approach", "system", "warp", "black-hole", "giant", "belt", "made");

    private final int shot;
    private double x, y, z, yaw, pitch;
    private int frames;

    DeepShot(int shot) {
        super(Component.empty());
        this.shot = shot;
        DeepClient.system(Deep.devSystem(s -> switch (shot) {
            case 2 -> s.role() == Star.Role.NONE && s.planets().size() >= 3;
            case 6, 7 -> s.role() == Star.Role.NONE && s.planets().size() >= 3 && SystemLayout.of(s, List.of()).belt().isPresent();
            case 4 -> s.kind() == Star.Kind.BLACK_HOLE;
            case 5 -> dev.primordia.core.galaxy.StarSystem.of(s).worlds().stream().filter(dev.primordia.core.galaxy.StarSystem.World::moon).count() >= 2;
            default -> s.role() == Star.Role.HOME;
        }));
        DeepClient.course(shot == 2 ? "" : "primordia:hush");
        DeepClient.devWarp(null, 0, "");
        SystemLayout l = DeepClient.layout();
        SystemLayout.Body sun = l.sun();
        switch (shot) {
            case 0 -> { // just up from home, which fills the left of the view
                SystemLayout.Body home = l.body(SystemLayout.HOME).orElseThrow();
                double a = Math.atan2(home.z() - sun.z(), home.x() - sun.x()) + 0.9;
                stand(home.x() + Math.cos(a) * 330, 40, home.z() + Math.sin(a) * 330);
                look(home.x(), home.y(), home.z());
                yaw += 24;
            }
            case 1 -> {
                SystemLayout.Body hush = l.body("primordia:hush").orElseThrow();
                double a = Math.atan2(sun.z() - hush.z(), sun.x() - hush.x()) + 0.8;
                stand(hush.x() + Math.cos(a) * 260, hush.y() + 30, hush.z() + Math.sin(a) * 260);
                look(hush.x(), hush.y(), hush.z());
            }
            case 2 -> {
                double[] at = l.arrival(1, 0.6);
                stand(at[0], 60, at[2]);
                look(sun.x(), 0, sun.z());
            }
            case 3 -> {
                stand(sun.x() + 2600, 0, sun.z() + 900);
                yaw = -60;
                DeepClient.devWarp(new double[]{-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw))}, 0.75, "Tolan");
            }
            case 5 -> { // over a giant's moon, the giant behind it
                SystemLayout.Body giant = l.bodies().stream().filter(b -> b.kind() == SystemLayout.Kind.GIANT).findFirst().orElseThrow();
                SystemLayout.Body moon = l.bodies().stream().filter(b -> b.kind() == SystemLayout.Kind.GENERATED)
                        .min(java.util.Comparator.comparingDouble(b -> b.distance(giant.x(), giant.y(), giant.z()))).orElseThrow();
                double a = Math.atan2(moon.z() - giant.z(), moon.x() - giant.x()) + 0.25;
                stand(giant.x() + Math.cos(a) * 760, giant.y() + 90, giant.z() + Math.sin(a) * 760);
                look(giant.x(), giant.y(), giant.z());
            }
            case 6 -> { // along a belt, toward its sun
                double ring = l.belt().orElseThrow().radius();
                stand(sun.x() + ring + 150, 70, sun.z());
                look(sun.x() + ring * 0.5, 0, sun.z() + ring * 0.8);
            }
            case 7 -> { // a made planet, by its own ground's colours
                SystemLayout.Body made = l.bodies().stream().filter(b -> b.kind() == SystemLayout.Kind.GENERATED).findFirst().orElseThrow();
                double a = Math.atan2(sun.z() - made.z(), sun.x() - made.x()) + 1.1;
                stand(made.x() + Math.cos(a) * 340, made.y() + 50, made.z() + Math.sin(a) * 340);
                look(made.x(), made.y(), made.z());
            }
            default -> {
                stand(sun.x() + 420, 110, sun.z() + 90);
                look(sun.x(), 0, sun.z());
            }
        }
    }

    private void stand(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    private void look(double tx, double ty, double tz) {
        yaw = Math.toDegrees(Math.atan2(-(tx - x), tz - z));
        pitch = -Math.toDegrees(Math.atan2(ty - y, Math.hypot(tx - x, tz - z)));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0xFF000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g, mouseX, mouseY, partial);
        g.flush();
        var window = Minecraft.getInstance().getWindow();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().perspective((float) Math.toRadians(70), (float) window.getWidth() / window.getHeight(), 0.05f, 768), VertexSorting.DISTANCE_TO_ORIGIN);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.identity();
        RenderSystem.applyModelViewMatrix();
        // As the game's camera turns the world.
        Matrix4f view = new Matrix4f().rotation(new Quaternionf().rotationYXZ((float) (Math.PI - Math.toRadians(yaw)), (float) -Math.toRadians(pitch), 0).conjugate());
        long from = System.nanoTime();
        DeepSky.draw(view, x, y, z, 12, 0);
        if (++frames % 60 == 0) com.mojang.logging.LogUtils.getLogger().info("Deep shot {}: the sky took {} ms to send", NAMES.get(shot), (System.nanoTime() - from) / 1000 / 1000.0);

        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        PoseStack pose = new PoseStack();
        pose.translate(0.4, -1.9, -7.5); // ahead of the camera and a little under it
        pose.scale(0.3f, 0.3f, 0.3f); // ships are built of whole blocks: this near, one at its true size fills the view
        pose.mulPose(Axis.XP.rotationDegrees(8));
        pose.mulPose(Axis.YP.rotationDegrees(180 + (shot == 3 ? 0 : 12)));
        Lighting.setupLevel();
        ShipClient.ShipRenderer.draw(ShipLayout.starter(Hull.DART), pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0x368CA0);
        g.flush();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        Lighting.setupFor3DItems();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        DeepClient.strip(g, Tidepool.font(), x, y, z, yaw, 6);
        if (shot == 3) DeepClient.warpLine(g, Tidepool.font());
    }
}
