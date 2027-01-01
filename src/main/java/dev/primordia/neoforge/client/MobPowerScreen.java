package dev.primordia.neoforge.client;

import dev.primordia.core.companion.MobPower;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The ring of the mobs' powers a body has: point at one and let go, and it is the one that is ready. The game doesn't pause. */
public class MobPowerScreen extends Screen implements PadWheel {
    private final List<MobPower> powers = MobPowerClient.has();
    private final PadWheel.Aim aim = new PadWheel.Aim();
    /** Whether the key that opened it is held, and letting go of it chooses. */
    private final boolean byKey;
    private int hovered = -1;

    MobPowerScreen(boolean byKey) {
        super(Component.translatable("primordia.ui.mob_power.title"));
        this.byKey = byKey;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // No dimming, as on the order wheel.
    }

    @Override
    protected void init() { font = Tidepool.font(); }

    private String label(int i) { return MobPowerClient.name(powers.get(i)); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2;
        hovered = aim.wedge(mouseX, mouseY, cx, cy, powers.size(), ActionWheelScreen.DEAD);
        String hint = hovered >= 0 && hovered < powers.size() ? MobPowerClient.does(powers.get(hovered)) : Tidepool.tr("mob_power.hint");
        ActionWheelScreen.ring(g, font, width, height, powers.size(), hovered, this::label,
                (i, x, y) -> Tidepool.glyph(g, MobPowerClient.glyph(powers.get(i)), x, y), i -> i < powers.size() && powers.get(i) == MobPowerClient.ready(), hint);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (byKey && PlayerFormClient.MOB_POWER.matches(keyCode, scanCode)) {
            padConfirm();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (byKey && PlayerFormClient.MOB_POWER.matchesMouse(button)) {
            padConfirm();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = dev.primordia.core.civ.war.WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, powers.size(), ActionWheelScreen.DEAD);
        padConfirm();
        return true;
    }

    @Override
    public void padAim(float x, float y) { aim.stick(x, y); }

    @Override
    public boolean touchPoints() { return hovered >= 0; }

    @Override
    public void padConfirm() {
        int i = hovered;
        onClose();
        if (i >= 0 && i < powers.size()) MobPowerClient.choose(powers.get(i));
    }
}
