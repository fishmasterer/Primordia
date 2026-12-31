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

/** A hulk alongside: claim it for the hangar, strip it for what it teaches, or sell it if it was taken by boarding. */
public class HulkScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 250, H = 172, PICTURE = 62;
    private final VoyagePayloads.Hulk msg;
    private final ShipLayout ship;
    private final long opened = net.minecraft.Util.getMillis();

    public HulkScreen(VoyagePayloads.Hulk msg) {
        super(Component.literal(Tidepool.tr("voyage.hulk.title")));
        this.msg = msg;
        ship = ShipLayout.decode(msg.design()).orElseGet(() -> ShipLayout.empty("?"));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, msg.price() > 0 ? H + 26 : H);
    }

    private void choice(String key, net.minecraft.network.protocol.common.custom.CustomPacketPayload what, int x, int w, boolean on) {
        var b = TidepoolButton.tide(Component.literal(Tidepool.tr(key)), q -> {
            PacketDistributor.sendToServer(what);
            onClose();
        }).bounds(x, frame().bottom() - 28, w, 18).theme(T).build();
        b.active = on;
        addRenderableWidget(b);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        boolean sells = msg.price() > 0;
        int n = sells ? 4 : 3, w = (f.w() - 24 - 4 * (n - 1)) / n, x = f.x() + 12;
        if (sells) {
            choice("voyage.hulk.sell", new dev.primordia.neoforge.voyage.DoorPayloads.Sell(msg.hulk()), x, w, true);
            x += w + 4;
        }
        choice("voyage.hulk.claim", new VoyagePayloads.Salvage(msg.hulk(), true), x, w, msg.claim());
        choice("voyage.hulk.strip", new VoyagePayloads.Salvage(msg.hulk(), false), x + w + 4, w, true);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.hulk.leave")), b -> onClose())
                .bounds(x + 2 * (w + 4), f.bottom() - 28, w, 18).theme(T).build());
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
                ship.trimPaint(), ship.hullPaint());
        int left = (int) Math.max(0, msg.seconds() - (net.minecraft.Util.getMillis() - opened) / 1000);
        String gone = Tidepool.tr("voyage.hulk.left", "%d:%02d".formatted(left / 60, left % 60));
        g.drawString(font, gone, x + w - 5 - font.width(gone), y + 5, left < 60 ? T.text() : T.muted(), false);
        y += PICTURE + 6;
        if (msg.price() > 0) {
            String money = dev.primordia.neoforge.money.Money.text(msg.price()).getString();
            y = line(g, msg.buyer().isEmpty() ? Tidepool.tr("voyage.hulk.sell_scrap", money) : Tidepool.tr("voyage.hulk.sell_line", money, msg.buyer()), x, y, w, true) + 3;
        }
        y = line(g, Tidepool.tr(msg.claim() ? "voyage.hulk.claim_line" : "voyage.hulk.claim_full"), x, y, w, msg.claim());
        line(g, msg.teaches().isEmpty() ? Tidepool.tr(msg.price() > 0 ? "voyage.hulk.strip_known" : "voyage.hulk.strip_none")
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
