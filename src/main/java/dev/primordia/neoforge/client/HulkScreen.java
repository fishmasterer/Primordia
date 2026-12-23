package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** A hulk alongside: claim it for the hangar, or strip it for what it teaches. */
public class HulkScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 230, H = 172, PICTURE = 62;
    private final VoyagePayloads.Hulk msg;
    private final ShipLayout ship;
    private final long opened = net.minecraft.Util.getMillis();

    public HulkScreen(VoyagePayloads.Hulk msg) {
        super(Component.literal(Tidepool.tr("voyage.hulk.title")));
        this.msg = msg;
        ship = ShipLayout.decode(msg.design()).orElseGet(() -> ShipLayout.empty("?"));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private void choice(String key, boolean claim, int x, int w, boolean on) {
        var b = TidepoolButton.tide(Component.literal(Tidepool.tr(key)), q -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Salvage(msg.hulk(), claim));
            onClose();
        }).bounds(x, frame().bottom() - 28, w, 18).theme(T).build();
        b.active = on;
        addRenderableWidget(b);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int third = (f.w() - 32) / 3;
        choice("voyage.hulk.claim", true, f.x() + 12, third, msg.claim());
        choice("voyage.hulk.strip", false, f.x() + 16 + third, third, true);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.hulk.leave")), b -> onClose())
                .bounds(f.x() + 20 + 2 * third, f.bottom() - 28, third, 18).theme(T).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        T.panel(g, frame());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        int x = f.x() + 14, w = f.w() - 28, y = f.y() + 22;
        T.titlePlate(g, font, Tidepool.tr("voyage.hulk.of", ship.name()), f.cx(), f.y() + 4);
        T.card(g, x, y, w, PICTURE);
        BeltClient.thumb(g, ShipMesh.model(ship).faces(), ShipClient.ShipRenderer.modules(), ModuleSkin.current().sheet(), f.cx(), y + PICTURE / 2, PICTURE + 18,
                ship.trimPaint() >= 0 ? ship.trimPaint() : 0xFFFFFF, ship.hullPaint() >= 0 ? ship.hullPaint() : 0xFFFFFF);
        int left = (int) Math.max(0, msg.seconds() - (net.minecraft.Util.getMillis() - opened) / 1000);
        String gone = Tidepool.tr("voyage.hulk.left", "%d:%02d".formatted(left / 60, left % 60));
        g.drawString(font, gone, x + w - 5 - font.width(gone), y + 5, left < 60 ? T.text() : T.muted(), false);
        y += PICTURE + 6;
        y = line(g, Tidepool.tr(msg.claim() ? "voyage.hulk.claim_line" : "voyage.hulk.claim_full"), x, y, w, msg.claim());
        line(g, msg.teaches().isEmpty() ? Tidepool.tr("voyage.hulk.strip_none")
                : Tidepool.tr("voyage.hulk.strip_line", Modules.get(msg.teaches()).map(ModuleVariant::name).orElse(msg.teaches())), x, y + 3, w, true);
    }

    private int line(GuiGraphics g, String text, int x, int y, int w, boolean on) {
        for (var l : font.split(Component.literal(text), w)) {
            g.drawString(font, l, x, y, on ? T.text() : T.muted(), false);
            y += 10;
        }
        return y;
    }
}
