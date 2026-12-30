package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.ApexMoveAskPayload;
import dev.primordia.neoforge.network.ApexMovesPayload;
import dev.primordia.neoforge.network.ApexMovesPayload.Won;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Every apex this player has dealt with: a skull for one defeated, a garland for one befriended, and the move it taught. It chooses no
 * move (the ring does); only an apex from an old save, whose end nobody wrote down, is asked about here, once.
 */
public final class TrophiesScreen extends Screen {
    private static final int W = 420, H = 232, ROW = 25, ROWS = 7;

    @Nullable private final Screen parent;
    private Tidepool.Rect f;

    TrophiesScreen(@Nullable Screen parent) {
        super(Component.translatable("primordia.ui.trophies.title"));
        this.parent = parent;
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("trophies." + key, args); }

    private static List<Won> won() { return ApexMoveClient.mine.won(); }

    @Override
    protected void init() {
        font = Tidepool.font();
        f = Tidepool.frame(width, height, W, H);
        for (int i = 0; i < won().size(); i++) {
            Won w = won().get(i);
            if (w.way() != ApexMovesPayload.UNKNOWN) continue;
            int right = x(i) + wide() - 6, y = y(i) + 5;
            addRenderableWidget(ask(w, false)).at(right - 58, y).wide(58);
            addRenderableWidget(ask(w, true)).at(right - 120, y).wide(58);
        }
        addRenderableWidget(Hide.button(tr("done"), this::onClose).at(f.right() - 12 - 70, f.bottom() - 21).wide(70));
    }

    private Hide.Press ask(Won w, boolean befriended) {
        var b = Hide.button(tr(befriended ? "befriended" : "defeated"), () -> PacketDistributor.sendToServer(new ApexMoveAskPayload(befriended ? ApexMoveAskPayload.FRIEND : ApexMoveAskPayload.BEATEN, w.land())));
        ApexMove m = ApexMove.of(w.land(), befriended);
        if (m != null) b.setTooltip(Tooltip.create(Component.literal(tr("teaches", ApexMoveClient.name(m), ApexMoveClient.does(m)))));
        return b;
    }

    void told() { rebuildWidgets(); }

    private int wide() { return (f.w() - 30) / 2; }

    private int x(int i) { return f.x() + 12 + i / ROWS * (wide() + 6); }

    private int y(int i) { return f.y() + 27 + i % ROWS * ROW; }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { Tidepool.scrim(g, width, height); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Hide.patch(g, f.x(), f.y(), f.w(), f.h());
        g.drawString(font, Tidepool.title(tr("title")), f.x() + 14, f.y() + 10, Hide.CREAM, true);
        if (won().isEmpty()) Tidepool.centred(g, font, tr("none"), f.cx(), f.y() + f.h() / 2 - 10, Hide.DIM, false);
        String foot = won().stream().anyMatch(w -> w.way() == ApexMovesPayload.UNKNOWN) ? tr("ask") : !ApexMoveClient.mine.unlocked() ? Tidepool.tr("apex_move.waits") : "";
        for (int i = 0; i < won().size(); i++) {
            Won w = won().get(i);
            int x = x(i), y = y(i), wide = wide();
            Hide.strip(g, x, y, wide, ROW - 2);
            boolean known = w.way() != ApexMovesPayload.UNKNOWN;
            if (known) Tidepool.glyph(g, w.way() == ApexMovesPayload.FRIEND ? "trophy_garland" : "trophy_skull", x + 5, y + 3);
            ApexMove m = known ? ApexMove.of(w.land(), w.way() == ApexMovesPayload.FRIEND) : null;
            String name = tr("apex." + w.land().toLowerCase(Locale.ROOT));
            g.drawString(font, Tidepool.fit(font, name, wide - (known ? 48 : 132)), x + (known ? 26 : 8), y + (known ? 3 : 8), Hide.CREAM, false);
            if (!known) continue;
            g.drawString(font, Tidepool.fit(font, m == null ? tr("no_move") : ApexMoveClient.name(m), wide - 48), x + 26, y + 13, m == null ? Hide.FAINT : m == ApexMoveClient.ready() ? Hide.GOLD : Hide.DIM, false);
            if (m == null) continue;
            Tidepool.glyph(g, ApexMoveClient.glyph(m), x + wide - 21, y + 3);
            if (mx >= x && mx < x + wide && my >= y && my < y + ROW - 2) foot = ApexMoveClient.does(m);
        }
        if (!foot.isEmpty()) g.drawString(font, Tidepool.fit(font, foot, f.w() - 100), f.x() + 14, f.bottom() - 17, Hide.DIM, false);
        for (var r : renderables) r.render(g, mx, my, pt);
    }
}
