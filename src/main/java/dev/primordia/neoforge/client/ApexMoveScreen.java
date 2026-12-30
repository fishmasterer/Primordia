package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** The ring of the apexes' moves a player has: point at one and let go, and it is the one that is ready. The last place opens the trophies. The game doesn't pause. */
public class ApexMoveScreen extends Screen implements PadWheel {
    private final List<ApexMove> moves = ApexMoveClient.earned();
    private final PadWheel.Aim aim = new PadWheel.Aim();
    /** Whether the key that opened it is held, and letting go of it chooses. */
    private final boolean byKey;
    private int hovered = -1;

    ApexMoveScreen(boolean byKey) {
        super(Component.translatable("primordia.ui.apex_move.title"));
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

    private String label(int i) { return i == moves.size() ? Tidepool.tr("trophies.title") : ApexMoveClient.name(moves.get(i)); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2;
        hovered = aim.wedge(mouseX, mouseY, cx, cy, moves.size() + 1, ActionWheelScreen.DEAD);
        String hint = hovered >= 0 && hovered < moves.size() ? ApexMoveClient.does(moves.get(hovered)) : Tidepool.tr(ApexMoveClient.mine.unlocked() || moves.isEmpty() ? "apex_move.hint" : "apex_move.waits");
        ActionWheelScreen.ring(g, font, width, height, moves.size() + 1, hovered, this::label,
                (i, x, y) -> Tidepool.glyph(g, i == moves.size() ? "trophy_skull" : ApexMoveClient.glyph(moves.get(i)), x, y), i -> i < moves.size() && moves.get(i) == ApexMoveClient.ready(), hint);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (byKey && PlayerFormClient.APEX_MOVE.matches(keyCode, scanCode)) {
            padConfirm();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (byKey && PlayerFormClient.APEX_MOVE.matchesMouse(button)) {
            padConfirm();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = dev.primordia.core.civ.war.WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, moves.size() + 1, ActionWheelScreen.DEAD);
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
        if (i == moves.size()) minecraft.setScreen(new TrophiesScreen(null));
        else if (i >= 0 && i < moves.size()) ApexMoveClient.choose(moves.get(i));
    }
}
