package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;

/** The dry dock at work: the ship being built, how far it has got, what it is short of, and Stop. */
public class DryDockScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 220, H = 176, ROWS = 3;
    private VoyagePayloads.Dock msg;
    private ShipLayout ship;

    public DryDockScreen(VoyagePayloads.Dock msg) {
        super(Component.literal(Tidepool.tr("voyage.dock.title")));
        show(msg);
    }

    /** Whether this screen is about that ship. */
    boolean about(VoyagePayloads.Dock other) {
        return msg.owner().equals(other.owner());
    }

    void show(VoyagePayloads.Dock next) {
        msg = next;
        ship = ShipLayout.decode(next.design()).orElseGet(() -> ShipLayout.empty("?"));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int half = (f.w() - 28) / 2;
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.dock.stop")), b -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Yard(msg.pos(), msg.owner(), "stop", "", 0));
            onClose();
        }).bounds(f.x() + 12, f.bottom() - 28, half, 18).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.dock.stop.tip")))).build());
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.dock.close")), b -> onClose())
                .bounds(f.right() - 12 - half, f.bottom() - 28, half, 18).theme(T).primary().build());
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
        int x = f.x() + 14, w = f.w() - 28, y = f.y() + 24;
        T.titlePlate(g, font, Tidepool.fit(font, ship.name(), w - 30), f.cx(), f.y() + 4);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.dock.progress", msg.done(), msg.steps()), w), x, y, T.text(), false);
        y += 12;
        g.fill(x, y, x + w, y + 8, 0xFF12363F);
        if (msg.steps() > 0) g.fill(x + 1, y + 1, x + 1 + (w - 2) * msg.done() / msg.steps(), y + 7, 0xFFFFD65A);
        y += 16;
        T.heading(g, font, Tidepool.tr(msg.missing().isEmpty() ? "voyage.dock.working" : "voyage.dock.missing"), x, y, w);
        y += 14;
        int row = 0;
        for (Map.Entry<String, Integer> e : msg.missing().entrySet()) {
            if (++row > ROWS) break;
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()))), x, y - 2);
            g.drawString(font, Tidepool.fit(font, e.getValue() + " " + Vehicles.itemWords(e.getKey()), w - 20), x + 20, y + 3, Tidepool.BAD_LIGHT, false);
            y += 17;
        }
        for (var line : font.split(Component.literal(Tidepool.tr(msg.missing().isEmpty() ? "voyage.dock.working.tip" : "voyage.dock.missing.tip")), w)) {
            if (y + 9 > f.bottom() - 30) break;
            g.drawString(font, line, x, y, T.muted(), false);
            y += 10;
        }
    }
}
