package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.voyage.talk.HailLayout;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.voyage.ShipHails;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A freighter in flight answers a hail ({@link ShipHails}): its captain at the window, what it carries and where to, and
 * what can be asked of it. The game goes on behind it. Each button sends one act, and the ship answers afresh.
 */
public class ShipHailScreen extends Screen implements Busy {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = HailLayout.SHIP_W, H = HailLayout.SHIP_H, LEFT = HailLayout.SHIP_LEFT, STAGE_H = 104;

    private ShipHails.Talk talk;
    @Nullable private Genome body;

    public ShipHailScreen(ShipHails.Talk talk) {
        super(talk.title());
        read(talk);
    }

    /** Opens the call, or goes on with it after a button. */
    public static void open(ShipHails.Talk talk) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ShipHailScreen s) {
            s.read(talk);
            s.rebuildWidgets();
        } else if (mc.screen == null) mc.setScreen(new ShipHailScreen(talk));
    }

    private void read(ShipHails.Talk next) {
        talk = next;
        body = next.look().contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, next.look().get("Body")).result().orElse(null) : null;
    }

    private Tidepool.Rect frame() { return Tidepool.frame(width, height, W, H); }

    private int right() { return frame().x() + 12 + LEFT + 10; }

    private int rightW() { return frame().right() - 12 - right(); }

    @Override
    protected void init() {
        font = Tidepool.font();
        Tidepool.Rect f = frame();
        List<CityTalkPayload.Action> all = talk.actions();
        int half = (rightW() - 4) / 2, top = f.y() + HailLayout.shipButtons(all.size());
        for (int i = 0; i < all.size(); i++) {
            CityTalkPayload.Action a = all.get(i);
            var b = TidepoolButton.tide(Component.literal(Tidepool.fit(font, a.label(), half - 6)), q -> {
                PacketDistributor.sendToServer(new ShipHails.Act(talk.ship(), a.id()));
                if (a.id().equals("demand")) onClose(); // it answers by opening again, unless it gave in
            }).bounds(right() + i % 2 * (half + 4), top + i / 2 * (Tidepool.BUTTON_H + 3), half, Tidepool.BUTTON_H).theme(T).build();
            b.active = a.enabled();
            b.setTooltip(Tooltip.create(Component.literal(a.hint())));
            addRenderableWidget(b);
        }
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.ship_hail.end")), q -> onClose())
                .bounds(f.x() + 12, f.bottom() - 10 - Tidepool.BUTTON_H, LEFT, Tidepool.BUTTON_H).theme(T).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // The ship it is about flies on behind it.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, talk.title().getString(), f.cx(), f.y() + 4);
        int x = f.x() + 12, y = f.y() + 26, colour = 0xFF000000 | talk.look().getInt("Colour");
        T.card(g, x - 1, y - 1, LEFT + 2, STAGE_H + 2);
        g.fillGradient(x, y, x + LEFT, y + STAGE_H, 0xFF040813, 0xFF0A1630);
        g.fill(x, y + STAGE_H - 3, x + LEFT, y + STAGE_H, colour);
        if (body != null) CreaturePortrait.draw(g, body, x + 4, y + 4, x + LEFT - 4, y + STAGE_H - 6, CreaturePortrait.FRONT, 6, false, FaceInput.NONE);
        int line = y, room = HailLayout.shipLines(talk.actions().size()) - talk.notes().size(); // what there is to know always has its lines
        for (FormattedCharSequence s : font.split(Component.literal("\u201C" + talk.said().getString() + "\u201D"), rightW()).stream().limit(room).toList()) {
            g.drawString(font, s, right(), line, T.text(), false);
            line += 11;
        }
        line += 5;
        for (Component note : talk.notes())
            for (FormattedCharSequence s : font.split(note, rightW()).stream().limit(1).toList()) {
                g.drawString(font, s, right(), line, T.muted(), false);
                line += 11;
            }
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public void busy(Places to) { to.gui(frame()); }

    @Override
    public boolean isPauseScreen() { return false; }
}
