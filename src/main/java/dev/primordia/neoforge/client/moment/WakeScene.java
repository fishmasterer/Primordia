package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.View;
import dev.primordia.core.moment.WakeBeats;
import dev.primordia.neoforge.client.WorldWokenView;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

/** The Kindling wakes one of the Gloam's worlds ({@link WakeBeats}), all of it seen from space. */
final class WakeScene implements VoyageScene {
    private final VoyageMoment in;
    private final WorldWokenView over;
    private final Vec3 eye = Minecraft.getInstance().player.getEyePosition();

    private WakeScene(VoyageMoment in) {
        this.in = in;
        over = new WorldWokenView(in.m.extra(), in.whole, VoyageMoment.few());
    }

    static VoyageScene make(VoyageMoment in) { return new WakeScene(in); }

    @Override
    public View view(double t, float partial) { return View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{eye.x, eye.y, eye.z + 1}, 60); } // all of it is drawn over

    @Override
    public void tick(double t) {
        if (in.comes(in.whole ? WakeBeats.STRUCK - 0.2 : in.from)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_FIFTH_WORLD.get(), in.whole ? 1 : 0.5f);
        if (in.comes(in.kind.card) && in.whole) VoyageMoment.anthem(in.m);
    }

    @Override
    public void overlay(GuiGraphics g, double t) { over.draw(g, t); }

    @Override
    public void ended() { over.close(); }
}
