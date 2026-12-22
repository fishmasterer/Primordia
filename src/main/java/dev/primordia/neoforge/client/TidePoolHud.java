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
        // The water keys: a two-slot strip for the spark gland and the ink sac, only for a body that has one.
        below = powers(g, font, below);
        // Enough DNA to evolve: point at the mate call.
        if (ClientState.dna() >= TidePoolRules.MATE_CALL_DNA)
            g.drawString(font, Tidepool.tr("hud.call_mate", PlayerFormClient.STANCE.getTranslatedKeyMessage().getString()), X + 6, below, Tidepool.SAND, true);
    }

    /** When this client last used each water power (game time), by power ordinal; the server has the final say. */
    static final long[] waterUsed = {-100000, -100000};

    /** A Spawnling pressed ability key {@code i}: start the strip's recharge if the power is there and ready. */
    static void pressed(int i) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        var power = dev.primordia.core.tidepool.TidePoolLife.Power.onKey(i);
        var self = ClientForms.self().orElse(null);
        if (mc.level == null || power == null || self == null || !dev.primordia.core.tidepool.TidePoolLife.powers(self.genome).contains(power)) return;
        long now = mc.level.getGameTime();
        if (dev.primordia.core.tidepool.TidePoolLife.rechargeLeft(power, waterUsed[power.ordinal()], now) == 0 && mc.player != null && mc.player.isInWater()) waterUsed[power.ordinal()] = now;
    }

    private static int powers(GuiGraphics g, Font font, int below) {
        var self = ClientForms.self().orElse(null);
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (self == null || mc.level == null) return below;
        var powers = dev.primordia.core.tidepool.TidePoolLife.powers(self.genome);
        if (powers.isEmpty()) return below;
        Tidepool.hudPanel(g, "pool", X, below, W, 20);
        int slot = (W - 12) / dev.primordia.core.tidepool.TidePoolLife.MAX_KEYS;
        long now = mc.level.getGameTime();
        for (int i = 0; i < powers.size(); i++) {
            var p = powers.get(i);
            int x = X + 6 + i * slot;
            int left = dev.primordia.core.tidepool.TidePoolLife.rechargeLeft(p, waterUsed[p.ordinal()], now);
            String key = PlayerFormClient.ABILITY[p.key].getTranslatedKeyMessage().getString();
            g.drawString(font, Tidepool.tr("hud.power." + p.name().toLowerCase(java.util.Locale.ROOT), key), x, below + 3, left == 0 ? Tidepool.SAND : Tidepool.MUTED, false);
            Tidepool.bar(g, x, below + 13, slot - 6, 1 - (double) left / p.recharge, left == 0 ? Tidepool.DNA : Tidepool.FAINT);
        }
        return below + 23;
    }
}
