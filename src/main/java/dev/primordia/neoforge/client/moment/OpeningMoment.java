package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Spots;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.moment.OpeningClient.Show;
import dev.primordia.neoforge.network.SkipOpeningPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.network.PacketDistributor;

/** The ship's opening as the player it takes sees it. Where everything is comes from {@link Opening}. */
final class OpeningMoment implements Moment {
    private static final ResourceLocation STONE = art("fallen_stone_view"), CRACKS = art("fallen_stone_cracks");
    /** The hole in the stone's picture, from its middle, of the picture's height; and how much wider it breaks open. */
    private static final double HOLE = 0.46, OPENS = 1.1;

    static ResourceLocation art(String name) { return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/moment/" + name + ".png"); }

    private static OpeningMoment playing;

    private final Show show;
    private final Spots spots;
    private final boolean seenBefore = PrimordiaConfig.get(PrimordiaClientConfig.OPENING_SEEN);

    private OpeningMoment(Show show, Spots spots) {
        this.show = show;
        this.spots = spots;
    }

    static void begin(Show show) {
        Minecraft mc = Minecraft.getInstance();
        OpeningMoment m = new OpeningMoment(show, spots(mc.level, show.place));
        if (!MomentPlayer.play(m, show.ticks / 20.0)) return;
        playing = m;
        mc.getMusicManager().stopPlaying();
    }

    static void seek(double seconds) {
        if (playing != null) MomentPlayer.seek(playing, seconds);
    }

    private static Spots spots(ClientLevel level, Place p) { return Spots.find(p, ground(level)); }

    /** The world as {@link Spots} needs to know it. */
    static Spots.Ground ground(ClientLevel level) {
        return new Spots.Ground() {
            @Override
            public double top(double x, double z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)); }

            @Override
            public boolean clear(double[] a, double[] b) {
                return level.clip(new ClipContext(new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
            }
        };
    }

    /** A sound in the player's own ears. */
    static void sound(SoundEvent s, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(s.getLocation(), SoundSource.AMBIENT, volume, pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    @Override
    public double length() { return show.cut.length(); }

    @Override
    public boolean holds() { return true; }

    @Override
    public View view(double seconds, float partial) {
        var p = Minecraft.getInstance().player;
        Vec3 eye = p == null ? Vec3.ZERO : p.getEyePosition(partial);
        return Opening.view(show.cut.film(seconds), show.place, spots, new double[]{eye.x, eye.y, eye.z}, show.open);
    }

    @Override
    public boolean canSkip(double seconds) { return show.cut.film(seconds) < Opening.SPLASH - 0.5; }

    @Override
    public void skip() { PacketDistributor.sendToServer(new SkipOpeningPayload()); }

    @Override
    public boolean hintAtOnce() { return seenBefore; }

    @Override
    public void ended() {
        playing = null;
        if (seenBefore) return;
        PrimordiaClientConfig.OPENING_SEEN.set(true);
        PrimordiaClientConfig.OPENING_SEEN.save();
    }

    @Override
    public void overlay(GuiGraphics g, double seconds) {
        double t = show.cut.film(seconds);
        int w = g.guiWidth(), h = g.guiHeight();
        Opening.Shell shell = Opening.shell(t);
        if (shell != null && shell.k() > 0.01) {
            float wide = (float) (Math.max(w, h * 16 / 9.0) * (HOLE + OPENS * shell.open()) / HOLE), high = wide * 9 / 16;
            double[] c = Opening.ship(t, show.place, 250).rgb();
            RenderSystem.enableBlend();
            draw(g, STONE, w, h, wide, high, 1, 1, 1, (float) shell.k());
            draw(g, CRACKS, w, h, wide, high, (float) c[0], (float) c[1], (float) c[2], (float) Math.min(1, shell.cracks() * shell.k()));
            g.setColor(1, 1, 1, 1);
        }
        title(g, show.world, Opening.title(t));
    }

    /** The world's name, large and in the middle. */
    static void title(GuiGraphics g, String world, double shown) {
        if (shown < 0.02 || world.isBlank()) return;
        int w = g.guiWidth(), h = g.guiHeight();
        var font = Minecraft.getInstance().font;
        int wide = font.width(world);
        float k = Math.min(2.5f, (w - 40f) / Math.max(1, wide));
        g.pose().pushPose();
        g.pose().translate(w / 2f, h * 0.42f, 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, world, -wide / 2, -4, Math.max(5, (int) (255 * shown)) << 24 | 0xFFFFFF, true);
        g.pose().popPose();
    }

    private static void draw(GuiGraphics g, ResourceLocation tex, int w, int h, float wide, float high, float r, float gr, float b, float a) {
        g.setColor(r, gr, b, a);
        g.pose().pushPose();
        g.pose().translate((w - wide) / 2, (h - high) / 2, 0);
        g.pose().scale(wide / 320, high / 180, 1);
        g.blit(tex, 0, 0, 0, 0, 320, 180, 320, 180);
        g.pose().popPose();
    }
}
