package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.moment.Logo;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Spots;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.moment.OpeningClient.Show;
import dev.primordia.neoforge.client.ui.Tidepool;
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
        title(g, t - Opening.TITLE, Opening.title(t));
    }

    private static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/title/logo.png");

    /** The logo {@code x} seconds into putting itself together, with the main menu's line under it. */
    static void title(GuiGraphics g, double x, double shown) {
        if (shown < 0.02 || x <= 0) return;
        int w = g.guiWidth(), h = g.guiHeight(), k = Math.max(1, Math.min(Math.min((int) (w * 0.6), 440) / Logo.WIDE, h / 3 / Logo.HIGH));
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.pose().pushPose();
        g.pose().translate((w - Logo.WIDE * k) / 2f, h * 0.36f - Logo.STAR_Y * k, 0);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        for (Logo.Piece p : Logo.PIECES) {
            Logo.Pose at = Logo.pose(p, x);
            if (at.shown() <= 0 || at.size() <= 0) continue;
            boolean star = p.kind() == Logo.Kind.STAR;
            double mx = star ? Logo.STAR_X : p.u() + p.w() / 2.0, my = star ? Logo.STAR_Y : p.v() + p.h() / 2.0;
            g.setColor(1, 1, 1, (float) (shown * at.shown()));
            g.pose().pushPose();
            g.pose().translate(mx + at.dx(), my + at.dy(), 0);
            g.pose().scale((float) at.size(), (float) at.size(), 1);
            g.pose().translate(-mx, -my, 0);
            g.blit(LOGO, p.u(), p.v(), p.u(), p.v(), p.w(), p.h(), Logo.WIDE, Logo.HIGH);
            g.pose().popPose();
        }
        // The shine: the picture's own dots once more, a column at a time, added on.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        for (int c = 0; c < Logo.WIDE; c++) {
            float s = (float) (Logo.shine(c, x) * shown);
            if (s <= 0) continue;
            g.setColor(1, 1, 1, s * 0.7f);
            g.blit(LOGO, c, 0, c, 0, 1, Logo.HIGH, Logo.WIDE, Logo.HIGH);
        }
        RenderSystem.defaultBlendFunc();
        g.setColor(1, 1, 1, 1);
        g.pose().popPose();
        g.pose().popPose();
        int a = (int) (255 * shown * Logo.line(x));
        if (a < 5) return;
        var font = Minecraft.getInstance().font;
        String line = Tidepool.tr("title.tagline");
        g.drawString(font, line, (w - font.width(line)) / 2, (int) (h * 0.36f + (22 - Logo.STAR_Y) * k) + 5, a << 24 | 0xF4EAD0, true);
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
