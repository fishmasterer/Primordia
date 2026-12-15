package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.HatchChoicePayload;
import dev.primordia.neoforge.network.OpenHatchChoicePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The first use of a Nest: begin in the sea as a tiny Spawnling (the Tide Pool) or on land as a starter creature.
 * The sea card is greyed out, with the reason, when the stage isn't available or there is no water by the Nest.
 */
public class HatchChoiceScreen extends Screen {
    private final OpenHatchChoicePayload msg;
    private static final Theme T = Theme.POOL;

    public HatchChoiceScreen(OpenHatchChoicePayload msg) {
        super(Component.literal("Hatch"));
        this.msg = msg;
    }

    static void open(OpenHatchChoicePayload msg) {
        Minecraft.getInstance().setScreen(new HatchChoiceScreen(msg));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 300, 150);
    }

    private Tidepool.Rect card(Tidepool.Rect f, int i) {
        int cw = 128, ch = 92;
        int x = i == 0 ? f.x() + 14 : f.right() - 14 - cw;
        return new Tidepool.Rect(x, f.y() + 30, cw, ch);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("hatch.title"), f.cx(), f.y() + 4);
        List<String> tip = null;
        for (int i = 0; i < 2; i++) {
            boolean sea = i == 0;
            boolean enabled = !sea || msg.sea();
            Tidepool.Rect r = card(f, i);
            boolean hot = enabled && r.contains(mouseX, mouseY);
            if (hot) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            if (!enabled) g.setColor(0.55f, 0.6f, 0.6f, 0.7f);
            Tidepool.glyphLarge(g, sea ? "nest_food" : "nest_home", r.x() + r.w() / 2 - 16, r.y() + 6);
            g.setColor(1, 1, 1, 1);
            String title = Tidepool.tr(sea ? "hatch.sea" : "hatch.land");
            var heading = Tidepool.title(title);
            g.drawString(font, heading, r.cx() - font.width(heading) / 2, r.y() + 42, enabled ? 0xFF6A2410 : T.cardMuted(), false);
            String line = sea && !enabled ? Tidepool.tr(msg.seaReason()) : Tidepool.tr(sea ? "hatch.sea.line" : "hatch.land.line");
            int y = r.y() + 56;
            for (var part : font.split(Component.literal(line), r.w() - 10)) {
                g.drawString(font, part, r.cx() - font.width(part) / 2, y, T.cardMuted(), false);
                y += 10;
            }
            if (r.contains(mouseX, mouseY)) tip = List.of(title, Tidepool.tr(sea ? "hatch.sea.tip" : "hatch.land.tip"));
        }
        Tidepool.centred(g, font, Tidepool.tr("hatch.foot"), f.cx(), f.bottom() - 18, T.text(), false);
        if (tip != null) T.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            Tidepool.Rect f = frame();
            for (int i = 0; i < 2; i++) {
                boolean sea = i == 0;
                if ((!sea || msg.sea()) && card(f, i).contains(mx, my)) {
                    Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    PacketDistributor.sendToServer(new HatchChoicePayload(msg.pos(), sea));
                    onClose();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
