package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ShipDoor;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.ShipBoards;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Ship Display's full view (docs/ship-interiors.md, "Wall screens"): the ship itself as it stands or flies now, under its own sky,
 * with where it is, where it is bound, its hull and energy, and how its door is. All of it stays live while it is open.
 */
public class ShipStatusScreen extends Screen implements Slides {
    private final ShipLayout ship;
    private final ShipDoor.State door;
    private final long opened = Util.getMillis();
    private float yaw = 215, pitch = 14;

    public ShipStatusScreen(CompoundTag t) {
        super(Component.translatable("block.primordia.ship_display"));
        ship = ShipLayout.decode(t.getString("Design")).orElseGet(() -> ShipLayout.empty("?"));
        ShipDoor.State is = ShipDoor.State.NONE;
        for (ShipDoor.State s : ShipDoor.State.values()) if (s.name().equals(t.getString("Door"))) is = s;
        door = is;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        FinePress box = addRenderableWidget(FinePress.word(Tidepool.tr("nest.tab.creatures"), () -> PacketDistributor.sendToServer(new VoyagePayloads.MateAct("box", new java.util.UUID(0, 0), "", 0))));
        box.at(Fine.from(width) - YardDraw.EDGE - box.wide(), Fine.from(height) - 24);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int mix(int rgb, double by) {
        return 0xFF000000 | (int) ((rgb >> 16 & 255) * by) << 16 | (int) ((rgb >> 8 & 255) * by) << 8 | (int) ((rgb & 255) * by);
    }

    /** The sky the ship is under, and the ground where it stands on some. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        VoyagePayloads.Ride r = RideClient.now();
        if (r != null && !r.is(VoyagePayloads.Ride.SPACE)) {
            long hour = Math.floorMod(r.time(), 24000L);
            double light = hour < 12000 ? 0.75 : hour < 13800 || hour > 22200 ? 0.45 : 0.2;
            g.fillGradient(0, 0, width, height, mix(r.sky(), light * 0.6), mix(r.fog(), light));
            if (r.is(VoyagePayloads.Ride.GROUND)) g.fillGradient(0, ground(), width, height, mix(r.fog(), light * 0.55), mix(r.fog(), light * 0.2));
            return;
        }
        g.fillGradient(0, 0, width, height, 0xFF05070F, 0xFF0C1322);
        double t = (Util.getMillis() - opened) / 1000.0;
        for (int i = 0; i < 140; i++) {
            int x = (int) Math.floorMod((long) (i * 7919 - t * (2 + i % 5) * 3), (long) width), y = (int) (i * 6007L % height);
            g.fill(x, y, x + 1, y + 1, (90 + i * 31 % 150) << 24 | 0xDDE8F4);
        }
    }

    /** Where the ground begins, behind the ship. */
    private int ground() {
        return height * 58 / 100;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        VoyagePayloads.Ride r = RideClient.now();
        RideRules.Place at = RideClient.place(partialTick);
        boolean flies = r != null && !r.is(VoyagePayloads.Ride.GROUND) && !r.is(VoyagePayloads.Ride.DOCKED);
        int bob = flies ? (int) Math.round(3 * Math.sin((Util.getMillis() - opened) / 800.0)) : 0;
        ShipPreview.draw(g, ship, 0, height * 14 / 100 + bob, width, height * 80 / 100 + bob, yaw, pitch, ShipClient.speciesPaint(Minecraft.getInstance().player));
        g.pose().pushPose();
        g.pose().translate(0, 0, 400); // over the ship
        try (Fine f = Fine.open(g)) {
            YardDraw.shades(f, f.h - 50);
            if (r == null || at == null) YardDraw.name(f, Tidepool.tr("voyage.panel.lost.0"), YardDraw.EDGE, 8, f.w * 0.6);
            else words(f, r, at, RideClient.boards());
        }
        for (var b : renderables) b.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    private void words(Fine f, VoyagePayloads.Ride r, RideRules.Place at, ShipBoards b) {
        double x = YardDraw.EDGE, y = 24, room = f.w * 0.45;
        String name = r.at().isEmpty() ? Tidepool.tr(r.is(VoyagePayloads.Ride.SPACE) ? "voyage.panel.deep" : "voyage.panel.home") : r.at();
        YardDraw.name(f, name, x, 8, f.w * 0.6);
        y = YardDraw.lines(f, PanelRenderer.bound(r, at, b).getString(), x, y, room, b.bound() || r.warping() > 0 ? YardDraw.GOLD : YardDraw.GOOD) + 1;
        if (!r.is(VoyagePayloads.Ride.SPACE)) y = YardDraw.lines(f, Tidepool.tr("voyage.panel.at", (int) Math.floor(at.x()), (int) Math.floor(at.y()), (int) Math.floor(at.z())), x, y, room, YardDraw.SOFT) + 1;
        if (!r.is(VoyagePayloads.Ride.GROUND)) YardDraw.lines(f, Tidepool.tr("voyage.panel.pace", Math.round(RideClient.speed())), x, y, room, YardDraw.SOFT);
        f.say(Component.literal(Tidepool.fit(font, ship.name(), (int) (f.w * 0.35))), f.w - YardDraw.EDGE, 9, YardDraw.WHITE, 1);
        y = f.h - 36;
        if (door != ShipDoor.State.NONE) YardDraw.lines(f, Notify.text(door.key()).getString(), x, y - 14, f.w - 2 * YardDraw.EDGE, door.open() ? YardDraw.GOOD : YardDraw.SOFT);
        bar(f, "hull", r.hull(), y, r.hull() < 0.3 ? Fine.THEM : Fine.US);
        bar(f, "energy", r.tank(), y + 14, r.tank() < 0.15 ? Fine.THEM : Fine.YOU);
    }

    private void bar(Fine f, String key, double share, double y, String colour) {
        int wide = (int) Math.min(200, f.w - 110);
        f.say(Component.literal(Tidepool.tr("voyage.panel." + key)), YardDraw.EDGE, y, YardDraw.SOFT, 0);
        f.bar(9, YardDraw.EDGE + 40, y + 1, wide, colour, Math.clamp(share, 0, 1));
        f.say(Component.literal(Math.round(share * 100) + "%"), YardDraw.EDGE + 48 + wide, y, YardDraw.WHITE, 0);
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return Slides.covered(this, x, y) ? dev.primordia.core.phone.Finger.Slide.WHEEL : dev.primordia.core.phone.Finger.Slide.DRAG;
    }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        yaw += (float) dx * 0.6f;
        pitch = Math.clamp(pitch + (float) dy * 0.4f, 4, 80);
        return true;
    }

    /** Use closes it as it opened it, like Escape. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 1) return super.mouseClicked(mx, my, button);
        onClose();
        return true;
    }
}
