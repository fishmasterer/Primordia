package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Sleep;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.moment.SleepClient.Show;
import dev.primordia.neoforge.network.PushShellPayload;
import dev.primordia.neoforge.network.SkipOpeningPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** The long sleep as the sleeper sees it. Where everything is comes from {@link Sleep}. */
final class SleepMoment implements Moment {
    private static SleepMoment playing;

    private final Show show;
    /** Where the outside view stands, or null; and what of the land the scene dresses. */
    private final double[] spot;
    final SleepLand land;
    private final boolean seenBefore = PrimordiaConfig.get(PrimordiaClientConfig.OPENING_SEEN);
    private final double yaw, pitch;

    private SleepMoment(Show show, double[] spot, SleepLand land, double yaw, double pitch) {
        this.show = show;
        this.spot = spot;
        this.land = land;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    static void begin(Show show) {
        Minecraft mc = Minecraft.getInstance();
        double[] spot = show.open ? Sleep.spot(show.place, OpeningMoment.ground(mc.level)) : null;
        SleepLand land = show.open ? SleepLand.of(mc.level, show.place, spot) : SleepLand.NONE;
        SleepMoment m = new SleepMoment(show, spot, land, mc.player.getYRot(), mc.player.getXRot());
        if (!MomentPlayer.play(m, show.ticks / 20.0)) return;
        playing = m;
        mc.getMusicManager().stopPlaying();
    }

    static void seek(double seconds) {
        if (playing != null) MomentPlayer.seek(playing, seconds);
    }

    /** Whether the player's own sleep is what their screen shows. */
    static boolean shown() { return playing != null; }

    /** The land of the player's own sleep, or null. */
    static SleepLand dressed() { return playing == null ? null : playing.land; }

    @Override
    public double length() { return show.cut.length(); }

    @Override
    public boolean holds() { return true; }

    @Override
    public View view(double seconds, float partial) {
        var p = Minecraft.getInstance().player;
        Vec3 eye = p == null ? Vec3.ZERO : p.getEyePosition(partial);
        return Sleep.view(show.cut.film(seconds), show.place, spot, new double[]{eye.x, eye.y, eye.z}, yaw, pitch);
    }

    /** Once inside there is a push to give; holding the same key still skips the rest. */
    @Override
    public void pressed(double seconds) {
        double t = show.cut.film(seconds);
        if (!Sleep.canPush(t) || show.since < Sleep.PUSH_GAP * 20) return;
        show.pushes = Math.min(Sleep.PUSHES, show.broken(t) + 1);
        PacketDistributor.sendToServer(new PushShellPayload());
        SleepClient.pushed(Minecraft.getInstance(), show);
    }

    @Override
    public boolean canSkip(double seconds) { return show.cut.film(seconds) < Sleep.BREAKS - 0.5; }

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
        Minecraft mc = Minecraft.getInstance();
        if (Sleep.inside(t)) {
            SleepInside.draw(g, show, t, mc.getTimer().getGameTimeDeltaPartialTick(false));
            if (Sleep.canPush(t)) {
                Component line = Component.translatable("primordia.ui.moment.push", mc.options.keyJump.getTranslatedKeyMessage());
                g.drawCenteredString(mc.font, line, g.guiWidth() / 2, (int) (g.guiHeight() * 0.84), 0xFFFFF3DC);
            }
        }
        OpeningMoment.title(g, t - Sleep.TITLE, Sleep.title(t));
    }
}
