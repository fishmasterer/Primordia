package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The Spawnling's growth meter, top left where the pack roster sits on land: the growth step as five pips, progress
 * through the current step, and the food log with the diet it points to.
 */
public final class TidePoolHud {
    private TidePoolHud() {}

    static final int X = 4, Y = 6, W = 118, H = 40;

    static void render(GuiGraphics g, Font font) {
        var s = ClientState.spawnling;
        int step = TidePoolRules.step(s.growth());
        boolean full = step >= TidePoolRules.STEPS;
        Tidepool.hudPanel(g, "pool", X, Y, W, H);
        g.drawString(font, full ? Tidepool.tr("hud.full_grown") : Tidepool.tr("hud.growth", step, TidePoolRules.STEPS), X + 6, Y + 4, Tidepool.SAND, false);
        for (int i = 0; i < TidePoolRules.STEPS; i++)
            Tidepool.gem(g, i < step ? "dna" : "sand", X + W - 6 - (TidePoolRules.STEPS - i) * 8, Y + 4);
        Tidepool.bar(g, X + 6, Y + 16, W - 12, TidePoolRules.stepProgress(s.growth()), Tidepool.DNA);
        FoodLog log = new FoodLog(s.plant(), s.meat());
        String diet = switch (log.diet()) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            default -> "diet_omni";
        };
        Tidepool.icon(g, diet, X + 6, Y + 26);
        g.drawString(font, Tidepool.tr("hud.ate", s.plant(), s.meat()), X + 18, Y + 27, Tidepool.TEXT, true);
        // Moisture: a droplet bar under the meter, shown only once it starts to drain; red when low.
        int below = Y + H + 3;
        if (s.moisture() < TidePoolRules.MOISTURE_MAX) {
            double f = (double) s.moisture() / TidePoolRules.MOISTURE_MAX;
            Tidepool.hudPanel(g, "pool", X, below, W, 14);
            g.drawString(font, Tidepool.tr("hud.moisture"), X + 6, below + 3, Tidepool.TEXT, false);
            Tidepool.bar(g, X + 52, below + 4, W - 58, f, s.moisture() < TidePoolRules.MOISTURE_LOW ? Tidepool.BAD : 0xFF5AB4E0);
            below += 17;
        }
        // Enough DNA to evolve: point at the mate call.
        if (ClientState.dna() >= TidePoolRules.MATE_CALL_DNA)
            g.drawString(font, Tidepool.tr("hud.call_mate", PlayerFormClient.STANCE.getTranslatedKeyMessage().getString()), X + 6, below, Tidepool.SAND, true);
    }
}
