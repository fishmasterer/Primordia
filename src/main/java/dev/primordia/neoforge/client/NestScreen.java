package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenNestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The Nest screen: a hub of four large action cards around your creature. Evolve opens the editor; Call Out brings a
 * waiting creature into your pack; Food Store and Home explain what the Nest does for you.
 */
public class NestScreen extends Screen {
    private OpenNestPayload nest;

    private record Card(String icon, String title, String line, boolean action, boolean enabled) {}

    public NestScreen(OpenNestPayload nest) {
        super(Component.literal("Nest"));
        this.nest = nest;
    }

    static void open(OpenNestPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestScreen s && s.nest.pos().equals(msg.pos())) s.nest = msg;
        else mc.setScreen(new NestScreen(msg));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    private Card[] cards() {
        boolean room = nest.pack() < nest.packLimit();
        return new Card[]{
                new Card("nest_evolve", "Evolve", "Spend DNA on your body", true, true),
                new Card("nest_call", "Call Out", nest.herd() == 0 ? "No one is waiting" : room ? nest.herd() + " waiting here" : "Your pack is full",
                        true, nest.herd() > 0 && room),
                new Card("nest_food", "Food Store", nest.food() + " / " + nest.foodCapacity(), false, true),
                new Card("nest_home", "Home", "You respawn here", false, true)};
    }

    private Tidepool.Rect cardRect(Tidepool.Rect f, int i) {
        int cw = 104, ch = 54;
        int x = i % 2 == 0 ? f.x() + 10 : f.right() - 10 - cw;
        int y = f.y() + 30 + (i / 2) * (ch + 8);
        return new Tidepool.Rect(x, y, cw, ch);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = Tidepool.frame(width, height, 340, 186);
        Tidepool.panel(g, f);
        String title = nest.owner().isEmpty() ? "Nest" : nest.owner() + "'s Nest";
        int bw = Math.min(f.w() - 60, font.width(title) + 80);
        Tidepool.banner(g, f.cx() - bw / 2, f.y() - 5, bw, 22);
        Tidepool.glowText(g, font, title, f.cx() - font.width(title) / 2, f.y() + 2, Tidepool.GILT, Tidepool.GILT_SHADOW);

        // Your creature in the middle, on a floor disc.
        int px0 = f.cx() - 52, py0 = f.y() + 26, px1 = f.cx() + 52, py1 = f.bottom() - 30;
        Tidepool.card(g, px0, py0, px1 - px0, py1 - py0);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, px0 + 4, py0 + 4, px1 - 4, py1 - 4,
                (float) (-35 + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, true,
                new FaceInput(0, 0, form.genome.name().hashCode(), false, true)));

        List<String> tip = null;
        Card[] cards = cards();
        for (int i = 0; i < cards.length; i++) {
            Card c = cards[i];
            Tidepool.Rect r = cardRect(f, i);
            boolean hot = c.action && c.enabled && r.contains(mouseX, mouseY);
            if (hot) Tidepool.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else Tidepool.card(g, r.x(), r.y(), r.w(), r.h());
            if (!c.enabled) g.setColor(0.55f, 0.6f, 0.6f, 0.7f);
            Tidepool.glyphLarge(g, c.icon, r.x() + 5, r.y() + 5);
            g.setColor(1, 1, 1, 1);
            g.drawString(font, c.title, r.x() + 41, r.y() + 9, hot ? Tidepool.GILT : c.enabled ? Tidepool.SAND : Tidepool.FAINT, false);
            g.drawString(font, Tidepool.fit(font, c.line, r.w() - 46), r.x() + 41, r.y() + 21, c.enabled ? Tidepool.TEXT : Tidepool.FAINT, false);
            if (i == 2) Tidepool.gauge(g, r.x() + 40, r.y() + 34, r.w() - 46, nest.food() / (double) Math.max(1, nest.foodCapacity()), Tidepool.ATTACK, 4);
            if (i == 1) {
                for (int k = 0; k < Math.min(8, nest.herdCapacity()); k++) {
                    Tidepool.gem(g, k < nest.herd() ? "dna" : "sand", r.x() + 40 + k * 8, r.y() + 34);
                }
            }
            if (c.action) {
                String hint = c.enabled ? "Click" : "";
                g.drawString(font, hint, r.right() - 5 - font.width(hint), r.bottom() - 11, Tidepool.MUTED, false);
            }
            if (r.contains(mouseX, mouseY)) {
                tip = switch (i) {
                    case 0 -> List.of("Evolve", "Open the body editor and spend DNA on parts.");
                    case 1 -> List.of("Call Out", "Creatures you impress while your pack is full", "wait here. Pack " + nest.pack() + "/" + nest.packLimit()
                            + ", waiting " + nest.herd() + "/" + nest.herdCapacity() + ".");
                    case 2 -> List.of("Food Store", "Right-click the Nest with food to stock it.", "It feeds you and heals your pack nearby.");
                    default -> List.of("Home", "Sleeping or dying brings you back here.", "Sneak and right-click to check on the Nest.");
                };
            }
        }
        String foot = "Pack " + nest.pack() + "/" + nest.packLimit();
        Tidepool.icon(g, "parts", f.cx() - (font.width(foot) + 12) / 2, f.bottom() - 21);
        g.drawString(font, foot, f.cx() - (font.width(foot) + 12) / 2 + 12, f.bottom() - 20, Tidepool.MUTED, false);
        if (tip != null) Tidepool.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            Tidepool.Rect f = Tidepool.frame(width, height, 340, 186);
            Card[] cards = cards();
            for (int i = 0; i < 2; i++) {
                if (cards[i].enabled && cardRect(f, i).contains(mx, my)) {
                    Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), i == 0 ? NestActionPayload.EVOLVE : NestActionPayload.CALL_OUT));
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
