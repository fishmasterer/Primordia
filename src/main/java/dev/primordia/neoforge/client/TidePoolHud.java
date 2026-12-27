package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The Spawnling's screen, in the thin style ({@link Fine}): its own face and one bar of growth at the bottom left, with
 * the name of the size it is and its DNA over it. At the top left stands what only matters now and then: what it ate,
 * its moisture while that drains, its water keys, and what to do next.
 */
public final class TidePoolHud {
    private TidePoolHud() {}

    private static final int X = 6, Y = 6, W = 110;

    static void render(GuiGraphics g) {
        var mc = Minecraft.getInstance();
        var s = ClientState.spawnling;
        int step = TidePoolRules.step(s.growth());
        boolean full = step >= TidePoolRules.STEPS;
        try (Fine f = Fine.open(g)) {
            growth(f, mc, step, full);
            FoodLog log = new FoodLog(s.plant(), s.meat());
            String diet = switch (log.diet()) {
                case HERBIVORE -> "diet_plant";
                case CARNIVORE -> "diet_meat";
                default -> "diet_omni";
            };
            double y = Y;
            f.icon(diet, X, y);
            f.say(Component.literal(Tidepool.tr("hud.ate", s.plant(), s.meat())), X + 11, y, 0xFFE8F4F0, 0);
            y += 13;
            // Shown only once it starts to drain; red when low.
            if (s.moisture() < TidePoolRules.MOISTURE_MAX) {
                f.say(Component.literal(Tidepool.tr("hud.moisture")), X, y, 0xFFE8F4F0, 0);
                f.bar(6, X + 48, y + 2, W - 48, s.moisture() < TidePoolRules.MOISTURE_LOW ? Fine.THEM : Fine.US, (double) s.moisture() / TidePoolRules.MOISTURE_MAX);
                y += 13;
            }
            y = powers(f, mc, y);
            if (full) y = hint(f, Tidepool.tr("hud.crawl"), y);
            // Enough DNA to evolve: point at the mate call.
            if (ClientState.dna() >= TidePoolRules.MATE_CALL_DNA) hint(f, Tidepool.tr("hud.call_mate", PlayerFormClient.STANCE.getTranslatedKeyMessage().getString()), y);
        }
    }

    private static double hint(Fine f, String text, double y) {
        f.say(Component.literal(text), X, y, Fine.NEWS, 0);
        return y + 11;
    }

    /** The face, and the bar with a notch at every step. It ends before the hotbar, and what the other hand holds. */
    private static void growth(Fine f, Minecraft mc, int step, boolean full) {
        double y = f.h - 24, end = f.w / 2 - (91 + 8 + (mc.player.getOffhandItem().isEmpty() ? 0 : 29)) / f.unit;
        int wide = (int) Math.max(44, Math.min(W, end - 22));
        double share = full ? 1 : (step + TidePoolRules.stepProgress(ClientState.spawnling.growth())) / TidePoolRules.STEPS;
        f.bar(9, 22, y + 7, wide, full ? Fine.GOLD : Fine.YOU, HudAnim.of("pool:growth", share).shown());
        for (int i = 1; i < TidePoolRules.STEPS; i++) f.box(22 + Math.round(wide * 2.0 * i / TidePoolRules.STEPS) / 2.0, y + 8, 0.5, 4, 0xB0140D0B);
        ClientForms.self().ifPresent(s -> f.medal(FaceStills.Who.of(s.genome), X, y, false));
        String dna = Tidepool.number(ClientState.dna());
        f.say(Component.literal(dna), 22 + wide, y - 4, 0xFF9FF5E4, 1);
        f.icon("dna", 22 + wide - Tidepool.font().width(dna) - 10, y - 4);
        // On a narrow screen a long name gives way to the number.
        String name = Tidepool.fit(Tidepool.font(), Tidepool.tr("hud.grown." + Math.min(step, TidePoolRules.STEPS)), wide - Tidepool.font().width(dna) - 14);
        f.say(Component.literal(name), 24, y - 4, full ? Fine.NEWS : 0xFFFFFFFF, 0);
    }

    /** When this client last used each water power (game time), by power ordinal; the server has the final say. */
    static final long[] waterUsed = {-100000, -100000};

    /** A Spawnling pressed ability key {@code i}: start the strip's recharge if the power is there and ready. */
    static void pressed(int i) {
        var mc = Minecraft.getInstance();
        var power = TidePoolLife.Power.onKey(i);
        var self = ClientForms.self().orElse(null);
        if (mc.level == null || power == null || self == null || !TidePoolLife.powers(self.genome).contains(power)) return;
        long now = mc.level.getGameTime();
        if (TidePoolLife.rechargeLeft(power, waterUsed[power.ordinal()], now) == 0 && mc.player != null && mc.player.isInWater()) waterUsed[power.ordinal()] = now;
    }

    private static double powers(Fine f, Minecraft mc, double y) {
        var self = ClientForms.self().orElse(null);
        if (self == null || mc.level == null) return y;
        var powers = TidePoolLife.powers(self.genome);
        if (powers.isEmpty()) return y;
        int slot = W / TidePoolLife.MAX_KEYS;
        long now = mc.level.getGameTime();
        for (int i = 0; i < powers.size(); i++) {
            var p = powers.get(i);
            double x = X + i * slot;
            int left = TidePoolLife.rechargeLeft(p, waterUsed[p.ordinal()], now);
            String key = PlayerFormClient.ABILITY[p.key].getTranslatedKeyMessage().getString();
            f.say(Component.literal(Tidepool.tr("hud.power." + p.name().toLowerCase(java.util.Locale.ROOT), key)), x, y, left == 0 ? Fine.NEWS : 0xFFA8B4B4, 0);
            f.bar(4, x, y + 10, slot - 8, Fine.YOU, 1 - (double) left / p.recharge);
        }
        return y + 17;
    }
}
